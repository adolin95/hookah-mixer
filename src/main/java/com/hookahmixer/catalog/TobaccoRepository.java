package com.hookahmixer.catalog;

import java.sql.Types;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class TobaccoRepository {

    /** The columns of Tobacco for a query where the tobacco table is aliased as t. */
    public static final String COLUMNS =
            "t.*, EXISTS (SELECT 1 FROM shelf_item s WHERE s.tobacco_id = t.id AND s.shelf = 'MAIN') AS on_main";

    private static final String SELECT = "SELECT " + COLUMNS + " FROM tobacco t ";

    private static final Logger log = LoggerFactory.getLogger(TobaccoRepository.class);

    private final JdbcClient jdbc;

    public TobaccoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Every word of the query must occur in the name or in the flavour notes; "ё" and "е" are the same. */
    public List<Tobacco> search(String query, String brand, String line, int limit, int offset) {
        String[] patterns = Arrays.stream(query.trim().replace('ё', 'е').replace('Ё', 'Е').split("\\s+"))
                .map(word -> "%" + word.replaceAll("([\\\\%_])", "\\\\$1") + "%")
                .toArray(String[]::new);
        return jdbc.sql(SELECT + """
                        WHERE NOT t.hidden
                          AND translate(concat_ws(' ', t.name, t.notes), 'ёЁ', 'еЕ') ILIKE ALL (:patterns)
                          AND (:brand = '' OR t.brand = :brand)
                          AND (:line = '' OR t.line = :line)
                        ORDER BY t.brand, t.name
                        LIMIT :limit OFFSET :offset
                        """)
                .param("patterns", patterns, Types.ARRAY)
                .param("brand", brand)
                .param("line", line)
                .param("limit", limit)
                .param("offset", offset)
                .query(Tobacco.class).list();
    }

    /** Ordered by id so that the same shelf always produces the same prompt (needed for prompt caching). */
    public List<Tobacco> findOnShelf(Shelf shelf) {
        return jdbc.sql(SELECT + """
                        WHERE t.id IN (SELECT tobacco_id FROM shelf_item WHERE shelf = :shelf)
                        ORDER BY t.id
                        """)
                .param("shelf", shelf.name())
                .query(Tobacco.class).list();
    }

    /** Ordered by id, like findOnShelf. */
    public List<Tobacco> findInSlot(long slotId) {
        return jdbc.sql(SELECT + """
                        WHERE t.id IN (SELECT tobacco_id FROM experiment_slot_item WHERE slot_id = :slot)
                        ORDER BY t.id
                        """)
                .param("slot", slotId)
                .query(Tobacco.class).list();
    }

    public List<Tobacco> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SELECT + "WHERE t.id IN (:ids) ORDER BY t.id").param("ids", ids).query(Tobacco.class).list();
    }

    public List<Brand> brands() {
        return jdbc.sql("""
                        SELECT brand AS name,
                               array_remove(array_agg(DISTINCT line ORDER BY line), NULL) AS lines
                        FROM tobacco
                        WHERE NOT hidden
                        GROUP BY brand
                        ORDER BY brand
                        """)
                .query((row, number) -> new Brand(row.getString("name"),
                        List.of((String[]) row.getArray("lines").getArray())))
                .list();
    }

    public long count() {
        return jdbc.sql("SELECT count(*) FROM tobacco WHERE NOT hidden").query(Long.class).single();
    }

    public void addToShelf(long tobaccoId, Shelf shelf) {
        jdbc.sql("""
                        INSERT INTO shelf_item (tobacco_id, shelf)
                        SELECT id, :shelf FROM tobacco WHERE id = :id
                        ON CONFLICT DO NOTHING
                        """)
                .param("id", tobaccoId).param("shelf", shelf.name()).update();
    }

    public void removeFromShelf(long tobaccoId, Shelf shelf) {
        jdbc.sql("DELETE FROM shelf_item WHERE tobacco_id = :id AND shelf = :shelf")
                .param("id", tobaccoId).param("shelf", shelf.name()).update();
    }

    public Set<String> urlsScrapedWithin(Duration age) {
        return new HashSet<>(jdbc.sql("SELECT source_url FROM tobacco WHERE scraped_at > :since")
                .param("since", OffsetDateTime.now().minus(age))
                .query(String.class).list());
    }

    /**
     * A row read from one of the pages in knownUrls (any pack, any language) is updated in place, name included,
     * so that switching the shop's language keeps the shelves, slots and saved mixes. Packs of one flavour can have
     * different addresses, so the same flavour may already have another row: that row is merged into this one.
     * Without a known row, see upsert.
     */
    @Transactional
    public void save(ScrapedTobacco tobacco, Collection<String> knownUrls) {
        List<Long> known = jdbc.sql("SELECT id FROM tobacco WHERE source_url IN (:urls) ORDER BY id")
                .param("urls", knownUrls).query(Long.class).list();
        if (known.isEmpty()) {
            upsert(tobacco);
            return;
        }
        long keep = known.getFirst();
        List<Long> sameFlavour = jdbc.sql("""
                        SELECT id FROM tobacco
                        WHERE (source_url IN (:urls) OR flavour_key = flavour_key_of(:name)) AND id <> :keep
                        """)
                .param("urls", knownUrls).param("name", tobacco.name()).param("keep", keep)
                .query(Long.class).list();
        sameFlavour.forEach(duplicate -> merge(duplicate, keep));
        update(keep, tobacco);
    }

    /** Moves everything that points at the duplicate to the row that is kept, then deletes the duplicate. */
    private void merge(long duplicate, long keep) {
        var ids = Map.of("duplicate", duplicate, "keep", keep);
        jdbc.sql("""
                        INSERT INTO shelf_item (tobacco_id, shelf, added_at)
                        SELECT :keep, shelf, added_at FROM shelf_item WHERE tobacco_id = :duplicate
                        ON CONFLICT DO NOTHING
                        """).params(ids).update();
        jdbc.sql("""
                        INSERT INTO experiment_slot_item (slot_id, tobacco_id, from_home)
                        SELECT slot_id, :keep, from_home FROM experiment_slot_item WHERE tobacco_id = :duplicate
                        ON CONFLICT DO NOTHING
                        """).params(ids).update();
        jdbc.sql("""
                        UPDATE saved_mix_component c SET tobacco_id = :keep
                        WHERE tobacco_id = :duplicate
                          AND NOT EXISTS (SELECT 1 FROM saved_mix_component o
                                          WHERE o.saved_mix_id = c.saved_mix_id AND o.tobacco_id = :keep)
                        """).params(ids).update();
        // a row the guest uses must stay visible
        jdbc.sql("UPDATE tobacco SET hidden = hidden AND (SELECT hidden FROM tobacco WHERE id = :duplicate) WHERE id = :keep")
                .params(ids).update();
        jdbc.sql("DELETE FROM tobacco WHERE id = :duplicate").params(ids).update();
        log.info("Merged tobacco {} into {}", duplicate, keep);
    }

    private void update(long id, ScrapedTobacco tobacco) {
        jdbc.sql("""
                        UPDATE tobacco SET
                            name = :name, brand = :brand,
                            source_url = :sourceUrl, image_url = :imageUrl,
                            sweetness = :sweetness, sourness = :sourness, spiciness = :spiciness, freshness = :freshness,
                            notes = coalesce(:notes, notes), strength = :strength, heat_resistance = :heatResistance,
                            smokiness = :smokiness, description = :description, scraped_at = now()
                        WHERE id = :id
                        """)
                .param("id", id)
                .param("name", tobacco.name())
                .param("brand", tobacco.brand())
                .param("sourceUrl", tobacco.sourceUrl())
                .param("imageUrl", tobacco.imageUrl())
                .param("sweetness", tobacco.sweetness(), Types.INTEGER)
                .param("sourness", tobacco.sourness(), Types.INTEGER)
                .param("spiciness", tobacco.spiciness(), Types.INTEGER)
                .param("freshness", tobacco.freshness(), Types.INTEGER)
                .param("notes", tobacco.notes(), Types.VARCHAR)
                .param("strength", tobacco.strength(), Types.VARCHAR)
                .param("heatResistance", tobacco.heatResistance(), Types.VARCHAR)
                .param("smokiness", tobacco.smokiness(), Types.VARCHAR)
                .param("description", tobacco.description(), Types.VARCHAR)
                .update();
    }

    /** The database decides which names mean the same flavour, see flavour_key. The first name and brand are kept. */
    private void upsert(ScrapedTobacco tobacco) {
        jdbc.sql("""
                        INSERT INTO tobacco (name, brand, source_url, image_url, sweetness, sourness, spiciness, freshness,
                                             notes, strength, heat_resistance, smokiness, description)
                        VALUES (:name, :brand, :sourceUrl, :imageUrl, :sweetness, :sourness, :spiciness, :freshness,
                                :notes, :strength, :heatResistance, :smokiness, :description)
                        ON CONFLICT (flavour_key) DO UPDATE SET
                            source_url = excluded.source_url, image_url = excluded.image_url,
                            sweetness = excluded.sweetness, sourness = excluded.sourness,
                            spiciness = excluded.spiciness, freshness = excluded.freshness,
                            notes = coalesce(excluded.notes, tobacco.notes), strength = excluded.strength,
                            heat_resistance = excluded.heat_resistance, smokiness = excluded.smokiness,
                            description = excluded.description, scraped_at = now()
                        """)
                .paramSource(tobacco).update();
    }
}
