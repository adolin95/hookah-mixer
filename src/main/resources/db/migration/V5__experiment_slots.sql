-- Experiments are saved sets of flavours ("slots"): home flavours plus ones from the catalogue to try.
CREATE TABLE experiment_slot (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE experiment_slot_item (
    slot_id    BIGINT NOT NULL REFERENCES experiment_slot ON DELETE CASCADE,
    tobacco_id BIGINT NOT NULL REFERENCES tobacco ON DELETE CASCADE,
    PRIMARY KEY (slot_id, tobacco_id)
);

-- the old experiment shelf becomes the first slot
INSERT INTO experiment_slot (name) VALUES ('Слот 1');
INSERT INTO experiment_slot_item (slot_id, tobacco_id)
SELECT (SELECT id FROM experiment_slot), tobacco_id FROM shelf_item WHERE shelf = 'EXPERIMENT';
DELETE FROM shelf_item WHERE shelf = 'EXPERIMENT';
