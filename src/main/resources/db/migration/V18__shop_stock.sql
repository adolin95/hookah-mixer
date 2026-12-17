-- What aladinkyiv.com has in stock, from the last scan of its tobacco listing: one row per pack.
-- tobacco_id is the catalogue flavour of the pack, null for a flavour the catalogue does not know yet.
CREATE TABLE shop_stock (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    url        TEXT        NOT NULL UNIQUE,
    name       TEXT        NOT NULL,
    price      INT,
    tobacco_id BIGINT REFERENCES tobacco (id) ON DELETE SET NULL,
    scanned_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_shop_stock_tobacco ON shop_stock (tobacco_id);
