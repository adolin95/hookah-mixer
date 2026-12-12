-- The guest's rating goes in half stars: 0.5 to 5 in steps of 0.5.
ALTER TABLE saved_mix DROP CONSTRAINT saved_mix_rating_check;
ALTER TABLE saved_mix ALTER COLUMN rating TYPE NUMERIC(2, 1);
ALTER TABLE saved_mix ADD CONSTRAINT saved_mix_rating_check
    CHECK (rating BETWEEN 0.5 AND 5 AND rating * 2 = trunc(rating * 2));
