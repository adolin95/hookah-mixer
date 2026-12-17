package com.hookahmixer.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

class StockParsingTest {

    private static final String PAGE = """
            <div class="product-slider-slide">
              <a href="/ua/tabak-dlya-kalyana/tyutyun-art-x/tyutyun-art-x-apricot-abrikos-50-gr.html" class="product-slider-slide__picture "></a>
              <a class="product-name" href="/ua/tabak-dlya-kalyana/tyutyun-art-x/tyutyun-art-x-apricot-abrikos-50-gr.html">
                <div class="product-slider-slide__name">Тютюн Art X Apricot (Абрикос) 50 гр</div></a>
              <div class="product-slider-slide__price">95 грн</div>
            </div>
            <div class="product-slider-slide">
              <a href="/ua/tabak-dlya-kalyana/x/tyutyun-molfar-diki-yagodi-40-gr.html" class="product-slider-slide__picture opacity ">
                <div class="quantityIsNull"><div class="quantityText"> Немає в наявності </div></div></a>
              <a class="product-name" href="/ua/tabak-dlya-kalyana/x/tyutyun-molfar-diki-yagodi-40-gr.html">
                <div class="product-slider-slide__name">Тютюн Molfar Tobacco Virginia Line Дикі Ягоди 40 гр</div></a>
              <div class="product-slider-slide__price product-slider-slide__price--not">1 150 грн</div>
            </div>
            """;

    @Test
    void readsCardsAndStock() {
        List<StockCard> cards = StockPageParser.parse(Jsoup.parse(PAGE, "https://aladinkyiv.com/ua/tabak-dlya-kalyana/?page=2"));

        assertThat(cards).containsExactly(
                new StockCard("https://aladinkyiv.com/ua/tabak-dlya-kalyana/tyutyun-art-x/tyutyun-art-x-apricot-abrikos-50-gr.html",
                        "Тютюн Art X Apricot (Абрикос) 50 гр", 95, true),
                new StockCard("https://aladinkyiv.com/ua/tabak-dlya-kalyana/x/tyutyun-molfar-diki-yagodi-40-gr.html",
                        "Тютюн Molfar Tobacco Virginia Line Дикі Ягоди 40 гр", 1150, false));
    }

    @Test
    void packsOfOneFlavourShareASlug() {
        assertThat(CatalogSync.flavourSlug("https://aladinkyiv.com/ua/tabak-dlya-kalyana/a/tyutyun-art-x-apricot-abrikos-50-gr.html"))
                .isEqualTo(CatalogSync.flavourSlug("https://aladinkyiv.com/ua/tabak-dlya-kalyana/b/tyutyun-art-x-apricot-abrikos-200-gr.html"))
                .isEqualTo("tyutyun-art-x-apricot-abrikos");
    }
}
