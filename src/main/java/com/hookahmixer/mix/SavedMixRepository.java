package com.hookahmixer.mix;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.hookahmixer.catalog.Tobacco;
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

    /** Saving the same mix again keeps its id and note and only changes the verdict. */
    @Transactional
    public long save(int confidence, List<Part> parts, SavedMix.Verdict verdict) {
        String signature = parts.stream()
                .sorted(Comparator.comparingLong(Part::tobaccoId))
                .map(part -> part.tobaccoId() + ":" + part.percent())
                .collect(Collectors.joining(","));
        Long existing = jdbc.sql("SELECT id FROM saved_mix WHERE signature = :signature")
                .param("signature", signature).query(Long.class).optional().orElse(null);
        if (existing != null) {
            jdbc.sql("UPDATE saved_mix SET verdict = :verdict WHERE id = :id")
                    .param("verdict", verdict.name()).param("id", existing).update();
            return existing;
        }
        long id = jdbc.sql("""
                        INSERT INTO saved_mix (confidence, signature, verdict) VALUES (:confidence, :signature, :verdict)
                        RETURNING id
                        """)
                .param("confidence", confidence).param("signature", signature).param("verdict", verdict.name())
                .query(Long.class).single();
        for (Part part : parts) {
            jdbc.sql("INSERT INTO saved_mix_component (saved_mix_id, tobacco_id, percent) VALUES (:mix, :tobacco, :percent)")
                    .param("mix", id).param("tobacco", part.tobaccoId()).param("percent", part.percent())
                    .update();
        }
        return id;
    }

    /** Newest first; components with the biggest share first. */
    public List<SavedMix> findAll() {
        Map<Long, SavedMix> mixes = new LinkedHashMap<>();
        jdbc.sql("SELECT id, confidence, verdict, note, saved_at FROM saved_mix ORDER BY saved_at DESC, id DESC")
                .query((row, number) -> new SavedMix(row.getLong("id"), row.getInt("confidence"),
                        SavedMix.Verdict.valueOf(row.getString("verdict")), row.getString("note"),
                        row.getObject("saved_at", OffsetDateTime.class), new ArrayList<>()))
                .list()
                .forEach(mix -> mixes.put(mix.id(), mix));
        jdbc.sql("""
                        SELECT t.*, c.saved_mix_id, c.percent,
                               EXISTS (SELECT 1 FROM shelf_item s WHERE s.tobacco_id = t.id AND s.shelf = 'MAIN') AS on_main,
                               EXISTS (SELECT 1 FROM shelf_item s WHERE s.tobacco_id = t.id AND s.shelf = 'EXPERIMENT') AS on_experiment
                        FROM saved_mix_component c
                        JOIN tobacco t ON t.id = c.tobacco_id
                        ORDER BY c.percent DESC, t.name
                        """)
                .query((row, number) -> {
                    mixes.get(row.getLong("saved_mix_id")).components()
                            .add(new Mix.Component(TOBACCO.mapRow(row, number), row.getInt("percent")));
                    return null;
                })
                .list();
        return List.copyOf(mixes.values());
    }

    /** Null leaves the field as it is; a blank note removes it. */
    public void update(long id, String note, SavedMix.Verdict verdict) {
        jdbc.sql("""
                        UPDATE saved_mix SET
                            note = CASE WHEN :setNote THEN nullif(btrim(:note), '') ELSE note END,
                            verdict = coalesce(:verdict, verdict)
                        WHERE id = :id
                        """)
                .param("setNote", note != null)
                .param("note", note == null ? "" : note)
                .param("verdict", verdict == null ? null : verdict.name(), java.sql.Types.VARCHAR)
                .param("id", id)
                .update();
    }

    public void delete(long id) {
        jdbc.sql("DELETE FROM saved_mix WHERE id = :id").param("id", id).update();
    }
}
