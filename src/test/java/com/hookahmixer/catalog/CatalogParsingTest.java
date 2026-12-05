package com.hookahmixer.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CatalogParsingTest {

    private static final String URL = "https://aladinkyiv.com/tabak-dlya-kalyana/drugie-tabaki/tabak-lirra/x/lirra-50-gr.html";

    private static final String PAGE = """
            <script type="application/ld+json">{"@type":"BreadcrumbList","itemListElement":[
              {"name":"Магазин кальянов"},{"name":"Табак для кальяна"},{"name":"Другие табаки"},
              {"name":"Табак Lirra"},{"name":"Табак Lirra 50 гр"}]}</script>
            <h1>Табак Lirra Athena (Афина) 50 гр</h1>
            <ul>
              <li class="product-characteristics__item">
                <div class="product-characteristics__name">Сладость</div>
                <div class="product-characteristics__value"> 3 </div></li>
              <li class="product-characteristics__item">
                <div class="product-characteristics__name">Вкус</div>
                <div class="product-characteristics__value"> Вино, Мята </div></li>
            </ul>
            <div class="product-info__description">Текст без абзаца</div>
            """;

    @Test
    void readsProductPage() {
        ScrapedTobacco tobacco = AladinPageParser.parse(Jsoup.parse(PAGE, URL)).orElseThrow();

        assertThat(tobacco.name()).isEqualTo("Lirra Athena (Афина)");
        assertThat(tobacco.brand()).isEqualTo("Lirra");
        assertThat(tobacco.sweetness()).isEqualTo(3);
        assertThat(tobacco.sourness()).isNull();
        assertThat(tobacco.notes()).isEqualTo("Вино, Мята");
        assertThat(tobacco.description()).isEqualTo("Текст без абзаца");
    }

    @Test
    void readsUkrainianPage() {
        String page = PAGE.replace("Магазин кальянов", "Магазин кальянів")
                .replace("Табак для кальяна", "Тютюн для кальяну")
                .replace("Другие табаки", "Інші тютюни")
                .replace("Табак Lirra", "Тютюн Lirra")
                .replace("Сладость", "Солодкість")
                .replace("Вкус", "Смак")
                .replace("Вино, Мята", "Вино, М'ята");
        ScrapedTobacco tobacco = AladinPageParser.parse(Jsoup.parse(page, URL)).orElseThrow();

        assertThat(tobacco.name()).isEqualTo("Lirra Athena (Афина)");
        assertThat(tobacco.brand()).isEqualTo("Lirra");
        assertThat(tobacco.sweetness()).isEqualTo(3);
        assertThat(tobacco.notes()).isEqualTo("Вино, М'ята");
    }

    @Test
    void ukrainianAndRussianPagesOfAFlavourAreKnown() {
        assertThat(CatalogSync.inBothLanguages(List.of("https://aladinkyiv.com/ua/tabak-dlya-kalyana/a-50-gr.html")))
                .containsExactly("https://aladinkyiv.com/ua/tabak-dlya-kalyana/a-50-gr.html",
                        "https://aladinkyiv.com/tabak-dlya-kalyana/a-50-gr.html");
    }

    @Test
    void takesBrandFromTheNameWhenThereIsNoBrandCategory() {
        String page = """
                <script type="application/ld+json">{"@type":"BreadcrumbList","itemListElement":[
                  {"name":"Магазин кальянов"},{"name":"Табак для кальяна"},{"name":"Другие табаки"},
                  {"name":"Табак Starbuzz Rose (Роза) 250 гр"}]}</script>
                <h1>Табак Starbuzz Rose (Роза) 250 гр</h1>
                <li class="product-characteristics__item">
                  <div class="product-characteristics__name">Вкус</div>
                  <div class="product-characteristics__value">Роза</div></li>
                """;
        assertThat(AladinPageParser.parse(Jsoup.parse(page, URL)).orElseThrow().brand()).isEqualTo("Starbuzz");
    }

    @Test
    void skipsPagesWithoutFlavour() {
        assertThat(AladinPageParser.parse(Jsoup.parse("<h1>Набор</h1>", URL))).isEmpty();
        String giftBox = PAGE.replace("Табак Lirra Athena (Афина) 50 гр", "Чайная смесь Space Tea Home Box (Хоум Бокс)");
        assertThat(AladinPageParser.parse(Jsoup.parse(giftBox, URL))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "Табак 420 Classic Line Frostbite (Фростбайт) 100 гр, 420 Classic Line Frostbite (Фростбайт)",
            "Табак Serbetli Banana (Банан) 50гр, Serbetli Banana (Банан)",
            "Табак Al Fakher Banana (Банан) 1кг, Al Fakher Banana (Банан)",
            "Табак Balli Mango (Манго) 50 гр (потёкший), Balli Mango (Манго)",
            "Тютюн Balli Banana Milk (Банан Молоко) 50 гр (потікший), Balli Banana Milk (Банан Молоко)",
            "Тютюн для кальяну Lirra Athena (Афіна) 50 гр, Lirra Athena (Афіна)",
            "Табак Tangiers Noir Cocoa 27 (Какао) 50гр, Tangiers Noir Cocoa 27 (Какао)"})
    void packSizeIsNotPartOfTheName(String title, String expected) {
        assertThat(AladinPageParser.cleanName(title)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "420 Light Line, 420",
            "Molfar Tobacco Virginia Line, Molfar Tobacco",
            "Lagom Navy Line, Lagom",
            "Tangiers, Tangiers",
            "Darkside, Darkside"})
    void lineIsNotPartOfTheBrand(String brand, String expected) {
        assertThat(AladinPageParser.baseBrand(brand)).isEqualTo(expected);
    }

    @Test
    void groupsPacksOfTheSameFlavour() {
        String base = "https://aladinkyiv.com/tabak-dlya-kalyana/creepy/";
        assertThat(CatalogSync.packsByFlavour(List.of(
                base, base + "cola-250-gr.html", base + "cola-100-gr.html", base + "lime-50gr.html",
                "https://aladinkyiv.com/chashi/chasha-50-gr.html")))
                .containsExactly(List.of(base + "cola-250-gr.html", base + "cola-100-gr.html"), List.of(base + "lime-50gr.html"));
    }
}
