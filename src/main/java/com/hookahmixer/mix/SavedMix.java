package com.hookahmixer.mix;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * A liked or rejected mix with the guest's note. Its tobaccos carry their current shelf state,
 * so the page can say what is missing at home. confidence is null for a mix made or changed by hand;
 * slot is the name of the experiment slot the mix came from, see {@link Mix#slot()}; rating is the guest's own,
 * 1 to 5 stars, or null.
 */
public record SavedMix(long id, Integer confidence, Verdict verdict, String note, OffsetDateTime savedAt,
                       List<Mix.Component> components, String slot, BigDecimal rating) {

    public enum Verdict { LIKED, REJECTED }

    /** The same tobaccos in other proportions count as the same mix. */
    @JsonIgnore
    public Set<Long> tobaccoIds() {
        return components.stream().map(component -> component.tobacco().id()).collect(Collectors.toSet());
    }
}
