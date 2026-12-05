-- The guest's own rating of a saved mix, 1 to 5 stars, and the order the guest put saved mixes in.
ALTER TABLE saved_mix
    ADD COLUMN rating   SMALLINT CHECK (rating BETWEEN 1 AND 5),
    ADD COLUMN position INT;

-- keep the order the page showed so far: newest first
UPDATE saved_mix s SET position = o.n
FROM (SELECT id, row_number() OVER (ORDER BY saved_at DESC, id DESC) AS n FROM saved_mix) o
WHERE o.id = s.id;

ALTER TABLE saved_mix ALTER COLUMN position SET NOT NULL;
