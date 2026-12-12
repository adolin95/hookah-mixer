package com.hookahmixer.mix;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.hookahmixer.catalog.Tobacco;
import com.hookahmixer.catalog.TobaccoRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SavedMixRepository {

    public record Part(long tobaccoId, int percent) {
    }

    private static final DataClassRowMapper<Tobacco> TOBACCO = new DataClassRowMapper<>(Tobacco.class);

    private final JdbcClient jdbc;

    public SavedMixRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Saving the same mix again keeps its id, note and slot and only changes the verdict. */
    @Transactional
    public long save(int confidence, List<Part> parts, SavedMix.Verdict verdict, String slot) {
        Long existing = jdbc.sql("SELECT id FROM saved_mix WHERE signature = :signature")
                .param("signature", signature(parts)).query(Long.class).optional().orElse(null);
        if (existing != null) {
            jdbc.sql("UPDATE saved_mix SET verdict = :verdict WHERE id = :id")
                    .param("verdict", verdict.name()).param("id", existing).update();
            return existing;
        }
        return insert(confidence, parts, verdict, slot);
    }

    /**
     * A mix made by hand, without Claude's confidence.
     *
     * @throws DuplicateKeyException when the same tobaccos in the same proportions are already saved or rejected
     */
    @Transactional
    public long create(List<Part> parts, SavedMix.Verdict verdict, String slot) {
        return insert(null, parts, verdict, slot);
    }

    /**
     * New tobaccos and proportions for a saved mix; verdict and note stay. A changed mix is no longer
     * Claude's, so its confidence is dropped.
     *
     * @return false when there is no such mix
     * @throws DuplicateKeyException when another saved or rejected mix already has these tobaccos and proportions
     */
    @Transactional
    public boolean replaceComponents(long id, List<Part> parts) {
        int updated = jdbc.sql("""
                        UPDATE saved_mix SET signature = :signature,
                            confidence = CASE WHEN signature = :signature THEN confidence END
                        WHERE id = :id
                        """)
                .param("signature", signature(parts)).param("id", id).update();
        if (updated == 0) {
            return false;
        }
        jdbc.sql("DELETE FROM saved_mix_component WHERE saved_mix_id = :id").param("id", id).update();
        insertComponents(id, parts);
        return true;
    }

    /** A new mix goes on top of the guest's order. */
    private long insert(Integer confidence, List<Part> parts, SavedMix.Verdict verdict, String slot) {
        long id = jdbc.sql("""
                        INSERT INTO saved_mix (confidence, signature, verdict, slot, position)
                        VALUES (:confidence, :signature, :verdict, :slot,
                                (SELECT coalesce(min(position), 1) - 1 FROM saved_mix))
                        RETURNING id
                        """)
                .param("confidence", confidence, java.sql.Types.INTEGER)
                .param("signature", signature(parts))
                .param("verdict", verdict.name())
                .param("slot", slot, java.sql.Types.VARCHAR)
                .query(Long.class).single();
        insertComponents(id, parts);
        return id;
    }

    private void insertComponents(long id, List<Part> parts) {
        for (Part part : parts) {
            jdbc.sql("INSERT INTO saved_mix_component (saved_mix_id, tobacco_id, percent) VALUES (:mix, :tobacco, :percent)")
                    .param("mix", id).param("tobacco", part.tobaccoId()).param("percent", part.percent())
                    .update();
        }
    }

    /** The components as "tobaccoId:percent" sorted by id, so the same mix is stored only once. */
    private static String signature(List<Part> parts) {
        return parts.stream()
                .sorted(Comparator.comparingLong(Part::tobaccoId))
                .map(part -> part.tobaccoId() + ":" + part.percent())
                .collect(Collectors.joining(","));
    }

    /** In the guest's order, a new mix on top; components with the biggest share first. */
    public List<SavedMix> findAll() {
        Map<Long, SavedMix> mixes = new LinkedHashMap<>();
        jdbc.sql("SELECT id, confidence, verdict, note, saved_at, slot, rating FROM saved_mix ORDER BY position, saved_at DESC, id DESC")
                .query((row, number) -> new SavedMix(row.getLong("id"), row.getObject("confidence", Integer.class),
                        SavedMix.Verdict.valueOf(row.getString("verdict")), row.getString("note"),
                        row.getObject("saved_at", OffsetDateTime.class), new ArrayList<>(), row.getString("slot"),
                        row.getBigDecimal("rating")))
                .list()
                .forEach(mix -> mixes.put(mix.id(), mix));
        jdbc.sql("""
                        SELECT %s, c.saved_mix_id, c.percent
                        FROM saved_mix_component c
                        JOIN tobacco t ON t.id = c.tobacco_id
                        ORDER BY c.percent DESC, t.name
                        """.formatted(TobaccoRepository.COLUMNS))
                .query((row, number) -> {
                    mixes.get(row.getLong("saved_mix_id")).components()
                            .add(new Mix.Component(TOBACCO.mapRow(row, number), row.getInt("percent")));
                    return null;
                })
                .list();
        return List.copyOf(mixes.values());
    }

    /** Null leaves the field as it is; a blank note removes it, and so does a rating of 0. */
    public void update(long id, String note, SavedMix.Verdict verdict, BigDecimal rating) {
        jdbc.sql("""
                        UPDATE saved_mix SET
                            note = CASE WHEN :setNote THEN nullif(btrim(:note), '') ELSE note END,
                            verdict = coalesce(:verdict, verdict),
                            rating = CASE WHEN :setRating THEN nullif(:rating, 0) ELSE rating END
                        WHERE id = :id
                        """)
                .param("setNote", note != null)
                .param("note", note == null ? "" : note)
                .param("verdict", verdict == null ? null : verdict.name(), java.sql.Types.VARCHAR)
                .param("setRating", rating != null)
                .param("rating", rating == null ? BigDecimal.ZERO : rating)
                .param("id", id)
                .update();
    }

    /** Puts the given mixes in this order; mixes left out keep their place relative to each other. */
    @Transactional
    public void reorder(List<Long> ids) {
        for (int i = 0; i < ids.size(); i++) {
            jdbc.sql("UPDATE saved_mix SET position = :position WHERE id = :id")
                    .param("position", i).param("id", ids.get(i)).update();
        }
    }

    public void delete(long id) {
        jdbc.sql("DELETE FROM saved_mix WHERE id = :id").param("id", id).update();
    }
}
