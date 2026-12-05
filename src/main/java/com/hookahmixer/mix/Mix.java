package com.hookahmixer.mix;

import java.util.List;

import com.hookahmixer.catalog.Tobacco;

public record Mix(int confidence, List<Component> components) {

    public record Component(Tobacco tobacco, int percent) {
    }
}
