package com.hookahmixer.catalog;

public record Tobacco(
        long id,
        String name,
        String brand,
        String sourceUrl,
        String imageUrl,
        Integer sweetness,
        Integer sourness,
        Integer spiciness,
        Integer freshness,
        String notes,
        String strength,
        String heatResistance,
        String smokiness,
        String description,
        boolean onMain,
        Integer strengthLevel) {
}
