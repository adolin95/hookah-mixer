package com.hookahmixer.mix;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.hookahmixer.catalog.StockRepository;
import com.hookahmixer.catalog.Tobacco;
import com.hookahmixer.catalog.TobaccoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/** Asks Claude what to buy from the shop's stock to go with the tobaccos the guest already has. */
@Service
public class ShopAdvisor {

    private static final Logger log = LoggerFactory.getLogger(ShopAdvisor.class);
    private static final Pattern PACK_WEIGHT = Pattern.compile("(\\d+)\\s*(гр|г|кг|gr|g)\\.?\\s*$");

    private static final String CHAT_FORMAT = """
            Відповідай звичайним текстом, без id. Для кожної покупки: назва, ціна, одне-два речення навіщо,
            і 1–3 мікси з нею рядками «Назва 50% + Назва 30% + Назва 20%».""";

    private final AnthropicClient client;
    private final String model;
    private final String skill;
    private final StockRepository stock;
    private final TobaccoRepository tobaccos;

    public ShopAdvisor(@Lazy AnthropicClient client,
                       @Value("${mixologist.model}") String model,
                       @Value("classpath:prompts/shopper.md") Resource skill,
                       StockRepository stock, TobaccoRepository tobaccos) throws IOException {
        this.client = client;
        this.model = model;
        this.skill = skill.getContentAsString(StandardCharsets.UTF_8);
        this.stock = stock;
        this.tobaccos = tobaccos;
    }

    /** What the shop has that the guest does not: the packs of one flavour are one offer. */
    public List<Offer> offers(List<Tobacco> owned) {
        List<StockRepository.Pack> packs = stock.findAll();
        Map<Long, Tobacco> known = tobaccos.findByIds(packs.stream()
                        .map(StockRepository.Pack::tobaccoId).filter(Objects::nonNull).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Tobacco::id, Function.identity()));
        Set<Long> ownedIds = owned.stream().map(Tobacco::id).collect(Collectors.toSet());
        Map<Object, List<StockRepository.Pack>> byFlavour = new LinkedHashMap<>();
        for (StockRepository.Pack pack : packs) {
            if (pack.tobaccoId() == null || !ownedIds.contains(pack.tobaccoId())) {
                byFlavour.computeIfAbsent(pack.tobaccoId() == null ? pack.url() : pack.tobaccoId(), key -> new ArrayList<>())
                        .add(pack);
            }
        }
        return byFlavour.values().stream().map(flavour -> {
            StockRepository.Pack first = flavour.getFirst();
            Tobacco tobacco = first.tobaccoId() == null ? null : known.get(first.tobaccoId());
            return new Offer(first.id(), tobacco == null ? first.name() : tobacco.name(), tobacco,
                    flavour.stream().map(pack -> new Offer.Pack(pack.name(), pack.url(), pack.price())).toList());
        }).toList();
    }

    public List<ShoppingPick> advise(List<Offer> offers, List<Tobacco> owned, List<SavedMix> history, String wish) {
        // Cached prefix: the skill and the shop (the same until the next scan), then what the guest has and the history.
        List<BetaContentBlockParam> content = new ArrayList<>();
        content.add(BetaContentBlockParam.ofText(cached(describe(offers))));
        content.add(BetaContentBlockParam.ofText(cached(describeOwned(owned, history))));
        content.add(BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(request(wish)).build()));
        var params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(16000L)
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .systemOfBetaTextBlockParams(List.of(cached(skill)))
                .addUserMessageOfContentBlockParams(content)
                .outputConfig(ShoppingDraft.class, BetaOutputConfig.Effort.LOW)
                .build();

        var response = client.beta().messages().create(params);
        log.info("Claude usage (shopping): {}", response.usage());
        BetaStopReason stopReason = response.stopReason().orElse(null);
        if (!BetaStopReason.END_TURN.equals(stopReason)) {
            throw new IllegalStateException("Claude не закінчив відповідь: " + stopReason);
        }
        ShoppingDraft draft = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Claude повернув порожню відповідь"));
        return toPicks(draft, offers);
    }

    public String promptForChat(List<Offer> offers, List<Tobacco> owned, List<SavedMix> history, String wish) {
        return String.join("\n\n", skill.strip(), describe(offers), describeOwned(owned, history), request(wish), CHAT_FORMAT);
    }

    /**
     * Finds the offer of each pick by id, or by name when Claude got the id wrong (it once answered 0).
     * Drops picks it cannot find and repeated picks.
     */
    static List<ShoppingPick> toPicks(ShoppingDraft draft, List<Offer> offers) {
        Map<Long, Offer> byId = offers.stream().collect(Collectors.toMap(Offer::id, Function.identity()));
        Map<String, Offer> byName = offers.stream()
                .collect(Collectors.toMap(offer -> nameKey(offer.name()), Function.identity(), (first, second) -> first));
        Set<Long> seen = new HashSet<>();
        List<ShoppingPick> picks = new ArrayList<>();
        for (ShoppingDraft.Pick pick : draft.picks()) {
            Offer offer = byId.get(pick.offerId());
            if (offer == null && pick.name() != null) {
                offer = byName.get(nameKey(pick.name()));
                if (offer != null) {
                    log.info("Pick {} found by name: {}", pick.offerId(), offer.name());
                }
            }
            if (offer == null || !seen.add(offer.id())) {
                log.warn("Dropped an invalid pick: {}", pick);
                continue;
            }
            picks.add(new ShoppingPick(offer, pick.reason(), pick.mixes() == null ? List.of() : pick.mixes()));
        }
        return picks;
    }

    /** Case, spaces and punctuation do not count when a name is compared. */
    private static String nameKey(String name) {
        return name.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("[\\s\\p{Punct}«»’ʼ]", "");
    }

    static String describe(List<Offer> offers) {
        return offers.stream()
                .map(offer -> "id=%d | %s | %s".formatted(offer.id(),
                        offer.tobacco() == null ? offer.name() + " | профілю немає" : Mixologist.profile(offer.tobacco()),
                        offer.packs().stream()
                                .map(pack -> weight(pack.name()) + (pack.price() == null ? "" : " " + pack.price() + " грн"))
                                .collect(Collectors.joining(", ", "фасовки: ", ""))))
                .collect(Collectors.joining("\n", "У магазині в наявності (смакові шкали від 0 до 5):\n", ""));
    }

    private static String describeOwned(List<Tobacco> owned, List<SavedMix> history) {
        String text = owned.stream()
                .map(Mixologist::profile)
                .collect(Collectors.joining("\n", "Уже є в гостя:\n", ""));
        return Mixologist.describe(history, owned).map(h -> text + "\n\n" + h).orElse(text);
    }

    private static String request(String wish) {
        return wish.isBlank() ? "Побажань немає: запропонуй найкорисніші покупки." : "Побажання до покупок: " + wish;
    }

    /** "Тютюн Art X Apricot (Абрикос) 50 гр" gives "50 гр"; the name itself when it has no weight. */
    static String weight(String packName) {
        Matcher matcher = PACK_WEIGHT.matcher(packName);
        return matcher.find() ? matcher.group(1) + " " + matcher.group(2) : "пачка";
    }

    private static BetaTextBlockParam cached(String text) {
        return BetaTextBlockParam.builder()
                .text(text)
                .cacheControl(BetaCacheControlEphemeral.builder().build())
                .build();
    }
}
