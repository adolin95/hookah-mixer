package com.hookahmixer.catalog;

/** A pack on a listing page of the shop. price is in hryvnias, null when the card shows none. */
public record StockCard(String url, String name, Integer price, boolean inStock) {
}
