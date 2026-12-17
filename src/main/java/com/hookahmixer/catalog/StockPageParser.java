package com.hookahmixer.catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Reads a listing page of aladinkyiv.com: the shop lists packs in stock first, then the sold-out ones. */
final class StockPageParser {

    private static final Pattern NUMBER = Pattern.compile("\\d{1,6}");

    private StockPageParser() {
    }

    static List<StockCard> parse(Document page) {
        List<StockCard> cards = new ArrayList<>();
        for (Element card : page.select(".product-slider-slide")) {
            Element link = card.selectFirst("a.product-name");
            Element name = card.selectFirst(".product-slider-slide__name");
            if (link == null || name == null) {
                continue;
            }
            Element price = card.selectFirst(".product-slider-slide__price");
            // a discounted card may show two prices; the first one is read
            Matcher number = NUMBER.matcher(price == null ? "" : price.text().replace(" ", ""));
            cards.add(new StockCard(
                    link.absUrl("href"),
                    name.text().trim(),
                    number.find() ? Integer.valueOf(number.group()) : null,
                    card.selectFirst(".quantityIsNull") == null));
        }
        return cards;
    }
}
