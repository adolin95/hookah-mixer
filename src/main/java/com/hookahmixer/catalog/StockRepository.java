package com.hookahmixer.catalog;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class StockRepository {

    /** A pack in stock; tobaccoId is null when the catalogue does not know the flavour yet. */
    public record Pack(long id, String url, String name, Integer price, Long tobaccoId) {
    }

    public record Summary(long packs, long known, OffsetDateTime scannedAt) {
    }

    private final JdbcClient jdbc;

    public StockRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Replaces the whole stock. A pack is matched to its catalogue flavour by address (any pack of the flavour)
     * and, failing that, by name, the way the catalogue itself merges flavours.
     */
    @Transactional
    public void replace(List<StockCard> inStock) {
        Map<String, Long> bySlug = new HashMap<>();
        jdbc.sql("SELECT id, source_url FROM tobacco ORDER BY id DESC")
                .query((row, number) -> bySlug.put(CatalogSync.flavourSlug(row.getString("source_url")), row.getLong("id")))
                .list();
        jdbc.sql("DELETE FROM shop_stock").update();
        for (StockCard card : inStock) {
            String name = AladinPageParser.cleanName(card.name());
            jdbc.sql("""
                            INSERT INTO shop_stock (url, name, price, tobacco_id)
                            VALUES (:url, :name, :price,
                                    coalesce(:bySlug, (SELECT id FROM tobacco WHERE flavour_key = flavour_key_of(:flavour))))
                            ON CONFLICT (url) DO NOTHING
                            """)
                    .param("url", card.url())
                    .param("name", card.name())
                    .param("price", card.price(), java.sql.Types.INTEGER)
                    .param("bySlug", bySlug.get(CatalogSync.flavourSlug(card.url())), java.sql.Types.BIGINT)
                    .param("flavour", name)
                    .update();
        }
    }

    /** Ordered by id, so that the same scan always gives the same prompt (prompt caching). */
    public List<Pack> findAll() {
        return jdbc.sql("SELECT id, url, name, price, tobacco_id FROM shop_stock ORDER BY id")
                .query(Pack.class).list();
    }

    public Summary summary() {
        return jdbc.sql("SELECT count(*) AS packs, count(tobacco_id) AS known, max(scanned_at) AS scanned_at FROM shop_stock")
                .query(Summary.class).single();
    }
}
