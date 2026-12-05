package com.hookahmixer.mix;

import java.util.List;

import com.hookahmixer.catalog.Tobacco;

/** slot: the name of the experiment slot the mix was suggested from, null when it was made from home only. */
public record Mix(int confidence, List<Component> components, String slot) {

    public Mix(int confidence, List<Component> components) {
        this(confidence, components, null);
    }

    public Mix withSlot(String slot) {
        return new Mix(confidence, components, slot);
    }

    public record Component(Tobacco tobacco, int percent) {
    }
}
