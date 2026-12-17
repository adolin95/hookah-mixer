package com.hookahmixer.mix;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The answer format required from Claude for shopping advice. */
public record ShoppingDraft(
        @JsonPropertyDescription("Що купити, у порядку від найкориснішого")
        List<Pick> picks) {

    public record Pick(
            @JsonPropertyDescription("id товару зі списку магазину")
            long offerId,
            @JsonPropertyDescription("Назва товару точно як у списку магазину")
            String name,
            @JsonPropertyDescription("Одне-два речення: навіщо цей смак гостю і що він додає до того, що вже є")
            String reason,
            @JsonPropertyDescription("1–3 мікси з цим смаком, кожен рядком у форматі «Назва 50% + Назва 30% + Назва 20%»;"
                    + " інші смаки міксу беруться з того, що вже є в гостя, або з інших покупок цього списку")
            List<String> mixes) {
    }
}
