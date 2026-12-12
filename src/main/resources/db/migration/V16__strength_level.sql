-- Strength as a 0 to 5 scale next to sweetness, sourness, spiciness and freshness.
-- No source rates hookah tobacco on a number scale, so it starts from the shop's category and splits
-- the wide ones by brand, after what reviews say of them: flavour-first blonde-leaf brands (Daim, Lirra,
-- Jibiar, Milano, Serbetli...) are the lightest of "Легкий"; Adalya and Al Fakher are called beginner
-- friendly, the light end of "Середній". Starbuzz, Adalya, Al Fakher and Serbetli flavours without a
-- category get their brand's usual one. Generated, so flavours a sync adds get it too.
ALTER TABLE tobacco ADD COLUMN strength_level SMALLINT GENERATED ALWAYS AS (
    CASE strength
        WHEN 'Без нікотину' THEN 0
        WHEN 'Легкий' THEN CASE WHEN brand IN ('Daim', 'Lirra', 'Jibiar', 'Milano', 'Serbetli', 'Balli', 'Yummy',
                                               'Art X', 'Atom', 'Whitesmok') THEN 1 ELSE 2 END
        WHEN 'Середній' THEN CASE WHEN brand IN ('Adalya', 'Al Fakher') THEN 2 ELSE 3 END
        WHEN 'Міцний' THEN 4
        WHEN 'Дуже міцний' THEN 5
        ELSE CASE WHEN brand = 'Serbetli' THEN 1
                  WHEN brand IN ('Starbuzz', 'Adalya', 'Al Fakher') THEN 2 END
    END) STORED;
