package com.hookahmixer.mix;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class ShopAdvisorTest {

    private static Offer offer(long id, String name) {
        return new Offer(id, name, null, List.of(new Offer.Pack("Тютюн " + name + " 100 гр", "https://shop/" + id, 180)));
    }

    @Test
    void keepsOnlyKnownOffersOnce() {
        List<Offer> offers = List.of(offer(1, "Unity Cola"), offer(2, "Darkside Supernova"));
        ShoppingDraft draft = new ShoppingDraft(List.of(
                new ShoppingDraft.Pick(2, "Холод", List.of("Darkside Supernova 10% + Unity Cola 90%")),
                new ShoppingDraft.Pick(7, "Немає в магазині", List.of()),
                new ShoppingDraft.Pick(2, "Повтор", List.of()),
                new ShoppingDraft.Pick(1, "Кола", null)));

        List<ShoppingPick> picks = ShopAdvisor.toPicks(draft, offers);

        assertThat(picks).extracting(pick -> pick.offer().id()).containsExactly(2L, 1L);
        assertThat(picks.get(1).mixes()).isEmpty();
    }

    @Test
    void describesOffersWithPacks() {
        assertThat(ShopAdvisor.describe(List.of(offer(5, "Unity Cola"))))
                .endsWith("id=5 | Unity Cola | профілю немає | фасовки: 100 гр 180 грн");
        assertThat(ShopAdvisor.weight("Тютюн Art X Apricot (Абрикос) 50 гр")).isEqualTo("50 гр");
    }
}
