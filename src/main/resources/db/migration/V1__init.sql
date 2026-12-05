CREATE TABLE tobacco (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- one row per flavour: 50/100/250 g packs of the same flavour share a name
    name            TEXT        NOT NULL UNIQUE,
    brand           TEXT        NOT NULL,
    source_url      TEXT        NOT NULL,
    image_url       TEXT,
    -- 0..5, as given by the shop
    sweetness       INT,
    sourness        INT,
    spiciness       INT,
    freshness       INT,
    notes           TEXT,
    strength        TEXT,
    heat_resistance TEXT,
    smokiness       TEXT,
    description     TEXT,
    scraped_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_tobacco_brand ON tobacco (brand);

CREATE TABLE shelf_item (
    tobacco_id BIGINT      NOT NULL REFERENCES tobacco (id),
    shelf      TEXT        NOT NULL CHECK (shelf IN ('MAIN', 'EXPERIMENT')),
    added_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tobacco_id, shelf)
);
