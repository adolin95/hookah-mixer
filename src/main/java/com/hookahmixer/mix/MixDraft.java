package com.hookahmixer.mix;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/** The answer format required from Claude. */
public record MixDraft(
        @JsonPropertyDescription("Мікси від найвдалішого до найризикованішого")
        List<Item> mixes) {

    public record Item(
            @JsonPropertyDescription("Впевненість, що мікс смачний, від 0 до 100")
            int confidence,
            List<Part> components) {
    }

    public record Part(
            @JsonPropertyDescription("id тютюну зі списку в наявності")
            long tobaccoId,
            @JsonPropertyDescription("Частка в чаші у відсотках, кратна 5. Сума часток у міксі дорівнює 100")
            int percent) {
    }
}
