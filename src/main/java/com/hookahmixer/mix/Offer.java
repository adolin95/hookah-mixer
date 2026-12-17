package com.hookahmixer.mix;

import java.util.List;

import com.hookahmixer.catalog.Tobacco;

/**
 * A flavour the shop has in stock, with all its packs. id is the id of its first pack.
 * tobacco is the catalogue flavour, null when the catalogue does not know it yet (then name is the shop's name).
 */
public record Offer(long id, String name, Tobacco tobacco, List<Pack> packs) {

    public record Pack(String name, String url, Integer price) {
    }
}
