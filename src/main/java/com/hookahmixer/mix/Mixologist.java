package com.hookahmixer.mix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.hookahmixer.catalog.Tobacco;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/** Asks Claude for mixes made only of the given tobaccos. */
@Service
public class Mixologist {

    private static final Logger log = LoggerFactory.getLogger(Mixologist.class);

    private static final String CHAT_FORMAT = """
            Відповідай звичайним текстом, без id і без пояснень. Формат кожного міксу:
            Мікс 1 (впевненість 90%)
            Марка і смак: 60%
            Марка і смак: 40%""";

    private final AnthropicClient client;
    private final String model;
    private final String skill;

    public Mixologist(@Lazy AnthropicClient client,
                      @Value("${mixologist.model}") String model,
                      @Value("classpath:prompts/mixologist.md") Resource skill) throws IOException {
        this.client = client;
        this.model = model;
        this.skill = skill.getContentAsString(StandardCharsets.UTF_8);
    }

    /** history: liked and rejected mixes, which must not be suggested again. */
    public List<Mix> suggest(List<Tobacco> inStock, List<SavedMix> history, String wish, int strength) {
        // Cached prefix: the skill, the stock, the history (changes less often than the stock is reused).
        // Only the strength and the wish change between requests.
        List<BetaContentBlockParam> content = new ArrayList<>();
        content.add(BetaContentBlockParam.ofText(cached(describe(inStock))));
        describe(history, inStock).ifPresent(text -> content.add(BetaContentBlockParam.ofText(cached(text))));
        content.add(BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(request(wish, strength)).build()));
        var params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(16000L)
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .systemOfBetaTextBlockParams(List.of(cached(skill)))
                .addUserMessageOfContentBlockParams(content)
                .outputConfig(MixDraft.class, BetaOutputConfig.Effort.LOW) // keeps the price down
                .build();

        var response = client.beta().messages().create(params);
        log.info("Claude usage: {}", response.usage());
        BetaStopReason stopReason = response.stopReason().orElse(null);
        if (!BetaStopReason.END_TURN.equals(stopReason)) {
            throw new IllegalStateException("Claude не закінчив відповідь: " + stopReason);
        }
        MixDraft draft = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Claude повернув порожню відповідь"));
        return toMixes(draft, inStock);
    }

    /** The same request as plain text, to paste into a chat. The API gets the answer format separately, a chat needs it in words. */
    public String promptForChat(List<Tobacco> inStock, List<SavedMix> history, String wish, int strength) {
        List<String> parts = new ArrayList<>(List.of(skill.strip(), describe(inStock)));
        describe(history, inStock).ifPresent(parts::add);
        parts.addAll(List.of(request(wish, strength), CHAT_FORMAT));
        return String.join("\n\n", parts);
    }

    /**
     * Liked and rejected mixes that could be made from the stock, so Claude does not repeat them,
     * plus every rejected mix with a note: the note says what the guest did not like.
     */
    static Optional<String> describe(List<SavedMix> history, List<Tobacco> inStock) {
        Set<Long> stock = inStock.stream().map(Tobacco::id).collect(Collectors.toSet());
        StringBuilder liked = new StringBuilder();
        StringBuilder rejected = new StringBuilder();
        for (SavedMix mix : history) {
            boolean possible = stock.containsAll(mix.tobaccoIds());
            boolean rejectedWithNote = mix.verdict() == SavedMix.Verdict.REJECTED && mix.note() != null;
            if (!possible && !rejectedWithNote) {
                continue;
            }
            String line = mix.components().stream()
                    .map(component -> component.tobacco().name() + " " + component.percent() + "%")
                    .collect(Collectors.joining(" + ", "- ", ""))
                    + (mix.rating() == null ? "" : " — оцінка гостя: " + mix.rating().stripTrailingZeros().toPlainString() + " з 5")
                    + (mix.note() == null ? "" : " — нотатка гостя: " + mix.note());
            (mix.verdict() == SavedMix.Verdict.LIKED ? liked : rejected).append(line).append('\n');
        }
        if (liked.isEmpty() && rejected.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder("Історія гостя. Не пропонуй ці поєднання тютюнів знову, навіть в інших пропорціях."
                + " Оцінки гостя показують, що йому смакує найбільше: на них орієнтуйся, складаючи нові.\n");
        if (!liked.isEmpty()) {
            text.append("Уже збережені:\n").append(liked);
        }
        if (!rejected.isEmpty()) {
            text.append("Не підійшли гостю:\n").append(rejected);
        }
        return Optional.of(text.toString().strip());
    }

    /** Not cached: the strength and the wish change from request to request. */
    private static String request(String wish, int strength) {
        String target = "Міцність міксу: " + strength + " зі 100.";
        return wish.isBlank() ? target + " Запропонуй найкращі мікси." : target + " Побажання: " + wish;
    }

    private static BetaTextBlockParam cached(String text) {
        return BetaTextBlockParam.builder()
                .text(text)
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .build();
    }

    private static String describe(List<Tobacco> inStock) {
        return inStock.stream()
                .map(t -> "id=%d | %s".formatted(t.id(), profile(t)))
                .collect(Collectors.joining("\n", "У наявності (смакові шкали від 0 до 5):\n", ""));
    }

    /** Name, notes and scales of a tobacco, as one line of a prompt. */
    static String profile(Tobacco t) {
        return "%s | ноти: %s | солодкість %s, кислотність %s, пряність %s, свіжість %s | міцність %s (%s) | жаростійкість: %s"
                .formatted(t.name(), orUnknown(t.notes()),
                        orUnknown(t.sweetness()), orUnknown(t.sourness()),
                        orUnknown(t.spiciness()), orUnknown(t.freshness()),
                        orUnknown(t.strengthLevel()), orUnknown(t.strength()), orUnknown(t.heatResistance()));
    }

    private static Object orUnknown(Object value) {
        return value == null ? "?" : value;
    }

    /** Drops mixes that use a tobacco not in stock or whose shares do not add up to 100. */
    static List<Mix> toMixes(MixDraft draft, List<Tobacco> inStock) {
        Map<Long, Tobacco> byId = inStock.stream().collect(Collectors.toMap(Tobacco::id, Function.identity()));
        return draft.mixes().stream()
                .filter(mix -> {
                    boolean valid = isValid(mix, byId.keySet());
                    if (!valid) {
                        log.warn("Dropped an invalid mix: {}", mix);
                    }
                    return valid;
                })
                .map(mix -> toMix(mix, byId))
                .sorted(Comparator.comparingInt(Mix::confidence).reversed())
                .toList();
    }

    private static Mix toMix(MixDraft.Item mix, Map<Long, Tobacco> byId) {
        List<Mix.Component> components = mix.components().stream()
                .map(part -> new Mix.Component(byId.get(part.tobaccoId()), part.percent()))
                .sorted(Comparator.comparingInt(Mix.Component::percent).reversed())
                .toList();
        return new Mix(Math.clamp(mix.confidence(), 0, 100), components);
    }

    private static boolean isValid(MixDraft.Item mix, Set<Long> stockIds) {
        Set<Long> used = new HashSet<>();
        int total = 0;
        for (MixDraft.Part part : mix.components()) {
            if (part.percent() <= 0 || !stockIds.contains(part.tobaccoId()) || !used.add(part.tobaccoId())) {
                return false;
            }
            total += part.percent();
        }
        return total == 100 && used.size() >= 2;
    }
}
