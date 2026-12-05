package com.hookahmixer.catalog;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Reads a product page of aladinkyiv.com. */
final class AladinPageParser {

    private static final int IGNORE_CASE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern WEIGHT =
            Pattern.compile("[\\s,]*\\(?\\d+\\s*(грамм|гр|г|кг|р|gr|g|kg)\\.?\\)?(?=\\s|$)", IGNORE_CASE);
    private static final Pattern PRODUCT_TYPE =
            Pattern.compile("^(табак|тютюн)\\s+(для кальян[ау]\\s+)?", IGNORE_CASE);
    private static final Pattern NON_TOBACCO_TYPE = Pattern.compile(
            "^((безникотиновая|бестабачная|чайная) смесь|(безнікотинова|безтютюнова|чайна) суміш)\\s+", IGNORE_CASE);
    private static final Pattern NOT_A_FLAVOUR = Pattern.compile("^(усилитель|підсилювач)|\\bbox\\b", IGNORE_CASE);
    private static final Pattern DAMAGED_PACK = Pattern.compile("\\s*\\((пот[еёі]кш|прос?троч)[^)]*\\)", IGNORE_CASE);
    /** The shop has a Russian and a Ukrainian version of every page. */
    private static final Map<String, List<String>> LABELS = Map.of(
            "sweetness", List.of("Сладость", "Солодкість"),
            "sourness", List.of("Кислость", "Кислість"),
            "spiciness", List.of("Пряность", "Пряність"),
            "freshness", List.of("Свежесть", "Свіжість"),
            "notes", List.of("Вкус", "Смак"),
            "strength", List.of("Крепость", "Міцність"),
            "heatResistance", List.of("Жаростойкость", "Жаростійкість"),
            "smokiness", List.of("Дымность", "Димність"));
    private static final Set<String> OTHER_TOBACCOS = Set.of("Другие табаки", "Інші тютюни");
    /** "420 Light Line" is a line of the brand "420"; the line itself comes from the product name. */
    private static final Pattern LINE_SUFFIX = Pattern.compile("(?<=\\S)\\s+\\S+\\s+Line$");
    private static final int MAX_DESCRIPTION = 500;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private AladinPageParser() {
    }

    /** Empty when the page has no flavour profile (accessories, additives, gift boxes). */
    static Optional<ScrapedTobacco> parse(Document page) {
        Element title = page.selectFirst("h1");
        Map<String, String> traits = characteristics(page);
        if (title == null || traits.get("sweetness") == null && traits.get("notes") == null) {
            return Optional.empty();
        }
        if (NOT_A_FLAVOUR.matcher(title.text()).find()) {
            return Optional.empty();
        }
        Element image = page.selectFirst("img.img-prod-page");
        return Optional.of(new ScrapedTobacco(
                cleanName(title.text()),
                brand(page),
                page.location(),
                image == null ? null : image.absUrl("src"),
                level(traits.get("sweetness")),
                level(traits.get("sourness")),
                level(traits.get("spiciness")),
                level(traits.get("freshness")),
                traits.get("notes"),
                traits.get("strength"),
                traits.get("heatResistance"),
                traits.get("smokiness"),
                description(page)));
    }

    /** "Табак 420 Classic Line Frostbite (Фростбайт) 100 гр" becomes "420 Classic Line Frostbite (Фростбайт)". */
    static String cleanName(String title) {
        String name = WEIGHT.matcher(DAMAGED_PACK.matcher(title.trim()).replaceAll("")).replaceAll("");
        return PRODUCT_TYPE.matcher(name).replaceFirst("").replaceAll("\\s+", " ").trim();
    }

    /** Characteristics by field name ("sweetness"), whatever the language of the page. */
    private static Map<String, String> characteristics(Document page) {
        Map<String, String> byLabel = new HashMap<>();
        for (Element item : page.select(".product-characteristics__item")) {
            Element name = item.selectFirst(".product-characteristics__name");
            Element value = item.selectFirst(".product-characteristics__value");
            if (name != null && value != null && !value.text().isBlank()) {
                byLabel.put(name.text(), value.text());
            }
        }
        Map<String, String> result = new HashMap<>();
        LABELS.forEach((field, labels) -> labels.stream()
                .filter(byLabel::containsKey)
                .findFirst()
                .ifPresent(label -> result.put(field, byLabel.get(label))));
        return result;
    }

    /**
     * Breadcrumbs are: shop, "Тютюн для кальяну", [optional "Інші тютюни"], [brand, ...], product.
     * Without a brand category the brand is the first word of the product name.
     */
    private static String brand(Document page) {
        for (Element script : page.select("script[type=application/ld+json]")) {
            JsonNode data = readJson(script.data());
            if (data.path("@type").asText().equals("BreadcrumbList")) {
                JsonNode crumbs = data.path("itemListElement");
                int index = OTHER_TOBACCOS.contains(crumbs.path(2).path("name").asText()) ? 3 : 2;
                String name = cleanName(crumbs.path(index).path("name").asText());
                String brand = NON_TOBACCO_TYPE.matcher(name).replaceFirst("");
                return index < crumbs.size() - 1 ? baseBrand(brand) : brand.split(" ")[0];
            }
        }
        return "";
    }

    static String baseBrand(String brand) {
        return LINE_SUFFIX.matcher(brand).replaceFirst("");
    }

    private static JsonNode readJson(String json) {
        try {
            return JSON.readTree(json);
        } catch (JsonProcessingException e) {
            return MissingNode.getInstance(); // some pages contain a broken block next to the good ones
        }
    }

    /** The first paragraph; on older pages the text is not split into paragraphs. */
    private static String description(Document page) {
        Element block = page.selectFirst(".product-info__description");
        if (block == null) {
            return null;
        }
        String text = block.select("p").eachText().stream()
                .filter(paragraph -> !paragraph.isBlank())
                .findFirst()
                .orElse(block.text());
        return text.isBlank() ? null : text.substring(0, Math.min(text.length(), MAX_DESCRIPTION));
    }

    private static Integer level(String value) {
        if (value == null) {
            return null;
        }
        Matcher number = NUMBER.matcher(value);
        return number.find() ? Math.min(5, Integer.parseInt(number.group())) : null;
    }
}
