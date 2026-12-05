package com.hookahmixer.experiment;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class SlotRepository {

    private final JdbcClient jdbc;

    public SlotRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> findName(long id) {
        return jdbc.sql("SELECT name FROM experiment_slot WHERE id = :id").param("id", id).query(String.class).optional();
    }

    public List<Slot> findAll() {
        return jdbc.sql("""
                        SELECT s.id, s.name, count(i.tobacco_id) AS size
                        FROM experiment_slot s
                        LEFT JOIN experiment_slot_item i ON i.slot_id = s.id
                        GROUP BY s.id
                        ORDER BY s.id
                        """)
                .query(Slot.class).list();
    }

    public long create(String name) {
        return jdbc.sql("INSERT INTO experiment_slot (name) VALUES (:name) RETURNING id")
                .param("name", name).query(Long.class).single();
    }

    public record Item(long tobaccoId, boolean fromHome) {
    }

    /** Replaces the name and the whole set of flavours; false when there is no such slot. */
    @Transactional
    public boolean save(long id, String name, Collection<Item> items) {
        if (jdbc.sql("UPDATE experiment_slot SET name = :name WHERE id = :id").param("name", name).param("id", id).update() == 0) {
            return false;
        }
        jdbc.sql("DELETE FROM experiment_slot_item WHERE slot_id = :id").param("id", id).update();
        for (Item item : items) {
            jdbc.sql("""
                            INSERT INTO experiment_slot_item (slot_id, tobacco_id, from_home)
                            SELECT :slot, id, :fromHome FROM tobacco WHERE id = :tobacco
                            ON CONFLICT DO NOTHING
                            """)
                    .param("slot", id).param("tobacco", item.tobaccoId()).param("fromHome", item.fromHome()).update();
        }
        return true;
    }

    /** The ids of the slot's flavours that were copied from home. */
    public Set<Long> fromHome(long slotId) {
        return Set.copyOf(jdbc.sql("SELECT tobacco_id FROM experiment_slot_item WHERE slot_id = :id AND from_home")
                .param("id", slotId).query(Long.class).list());
    }

    public void delete(long id) {
        jdbc.sql("DELETE FROM experiment_slot WHERE id = :id").param("id", id).update();
    }
}
