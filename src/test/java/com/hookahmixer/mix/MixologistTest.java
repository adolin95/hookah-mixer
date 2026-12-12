package com.hookahmixer.mix;

import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hookahmixer.catalog.Tobacco;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** Runs the real SDK against a local stand-in for the Claude API. */
class MixologistTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String DRAFT = """
            {"mixes":[
              {"confidence":60,
               "components":[{"tobaccoId":1,"percent":50},{"tobaccoId":2,"percent":50}]},
              {"confidence":95,
               "components":[{"tobaccoId":2,"percent":10},{"tobaccoId":1,"percent":90}]},
              {"confidence":99,
               "components":[{"tobaccoId":1,"percent":50},{"tobaccoId":77,"percent":50}]},
              {"confidence":99,
               "components":[{"tobaccoId":1,"percent":50},{"tobaccoId":2,"percent":40}]}]}
            """;

    @Test
    void sendsCachedSkillAndStockAndReturnsValidMixesByConfidence() throws Exception {
        AtomicReference<JsonNode> request = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            request.set(JSON.readTree(exchange.getRequestBody()));
            byte[] body = JSON.writeValueAsBytes(JSON.readTree("""
                    {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                     "stop_reason":"end_turn","stop_sequence":null,
                     "usage":{"input_tokens":1,"output_tokens":1},
                     "content":[{"type":"text","text":%s}]}
                    """.formatted(JSON.writeValueAsString(DRAFT))));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var client = AnthropicOkHttpClient.builder()
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).apiKey("test").build();
            var mixologist = new Mixologist(client, "claude-opus-5-5", new ClassPathResource("prompts/mixologist.md"));

            List<Mix> mixes = mixologist.suggest(List.of(tobacco(1, "Малина"), tobacco(2, "Лёд")), List.of(), "покислее", 70);

            assertThat(mixes).extracting(Mix::confidence).containsExactly(95, 60);
            assertThat(mixes.getFirst().components()).extracting(Mix.Component::percent).containsExactly(90, 10);

            JsonNode sent = request.get();
            assertThat(sent.at("/system/0/cache_control/type").asText()).isEqualTo("ephemeral");
            assertThat(sent.at("/messages/0/content/0/cache_control/type").asText()).isEqualTo("ephemeral");
            assertThat(sent.at("/messages/0/content/0/text").asText()).contains("id=1 | Малина", "id=2 | Лёд");
            assertThat(sent.at("/messages/0/content/1/text").asText()).contains("покислее");
            assertThat(sent.at("/output_config/format/type").asText()).isEqualTo("json_schema");
            assertThat(sent.at("/output_config/effort").asText()).isEqualTo("low");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void historyListsPossibleMixesAndRejectedOnesWithNotes() {
        Tobacco raspberry = tobacco(1, "Малина");
        Tobacco ice = tobacco(2, "Лід");
        Tobacco mango = tobacco(3, "Манго");
        List<SavedMix> history = List.of(
                saved(SavedMix.Verdict.LIKED, null, new BigDecimal("4.5"), raspberry, ice),
                saved(SavedMix.Verdict.REJECTED, "занадто солодко", raspberry, mango),
                saved(SavedMix.Verdict.LIKED, null, mango, ice)); // mango is not in stock and there is no note

        String text = Mixologist.describe(history, List.of(raspberry, ice)).orElseThrow();

        assertThat(text).contains("Уже збережені:\n- Малина 50% + Лід 50% — оцінка гостя: 4.5 з 5");
        assertThat(text).contains("Не підійшли гостю:\n- Малина 50% + Манго 50% — нотатка гостя: занадто солодко");
        assertThat(text).doesNotContain("Манго 50% + Лід");
        assertThat(Mixologist.describe(List.of(), List.of(raspberry))).isEmpty();
    }

    @Test
    void dropsMixesThatAreAlreadySavedOrRejectedInAnyProportions() {
        Tobacco raspberry = tobacco(1, "Малина");
        Tobacco ice = tobacco(2, "Лід");
        Tobacco mango = tobacco(3, "Манго");
        Mix repeat = new Mix(90, List.of(new Mix.Component(raspberry, 80), new Mix.Component(ice, 20)));
        Mix fresh = new Mix(80, List.of(new Mix.Component(mango, 80), new Mix.Component(ice, 20)));

        assertThat(MixController.withoutRepeats(List.of(repeat, fresh),
                List.of(saved(SavedMix.Verdict.REJECTED, null, raspberry, ice)))).containsExactly(fresh);
    }

    private static SavedMix saved(SavedMix.Verdict verdict, String note, Tobacco first, Tobacco second) {
        return saved(verdict, note, null, first, second);
    }

    private static SavedMix saved(SavedMix.Verdict verdict, String note, BigDecimal rating, Tobacco first, Tobacco second) {
        return new SavedMix(1, 80, verdict, note, null,
                List.of(new Mix.Component(first, 50), new Mix.Component(second, 50)), null, rating);
    }

    private static Tobacco tobacco(long id, String name) {
        return new Tobacco(id, name, "Brand", "", null, 3, 1, 0, 0, name, null, null, null, null, true, null);
    }
}
