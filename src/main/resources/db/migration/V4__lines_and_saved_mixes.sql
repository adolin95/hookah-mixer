-- Some products are filed under their line instead of their brand ("420 Light Line" instead of "420").
UPDATE tobacco SET brand = regexp_replace(brand, '\s+\S+\s+Line$', '')
WHERE brand ~ '\S\s+\S+\s+Line$';

UPDATE tobacco SET name = regexp_replace(name, '^420Light', '420 Light') WHERE name ~ '^420Light';

-- "420 Light Line Леди Киллер" belongs to the line "420 Light Line"
ALTER TABLE tobacco ADD COLUMN line TEXT GENERATED ALWAYS AS (substring(name from '^(.*?\mLine)\M')) STORED;

CREATE TABLE saved_mix (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    confidence INT         NOT NULL,
    -- the components as "tobaccoId:percent" sorted by id, so the same mix is saved only once
    signature  TEXT        NOT NULL UNIQUE,
    saved_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE saved_mix_component (
    saved_mix_id BIGINT NOT NULL REFERENCES saved_mix ON DELETE CASCADE,
    tobacco_id   BIGINT NOT NULL REFERENCES tobacco ON DELETE CASCADE,
    percent      INT    NOT NULL CHECK (percent > 0),
    PRIMARY KEY (saved_mix_id, tobacco_id)
);
