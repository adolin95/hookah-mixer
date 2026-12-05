-- Not flavours: additives and gift boxes
DELETE FROM shelf_item WHERE tobacco_id IN (SELECT id FROM tobacco WHERE name ~* '(^усилитель|\mbox\M)');
DELETE FROM tobacco WHERE name ~* '(^усилитель|\mbox\M)';

-- The shop spells one flavour in several ways: "Ice Melon (Лед Дыня)", "Ice Melon (Дыня Лед)", or with Cyrillic letters
-- that look Latin. The key ignores the translation in brackets, case, spaces and look-alike letters.
-- Names that end with a line or strength keep the brackets: "Orwell x Embery Soft (Сливовый Джем)" has the flavour there.
ALTER TABLE tobacco ADD COLUMN flavour_key TEXT GENERATED ALWAYS AS (
    regexp_replace(
        translate(
            lower(CASE
                WHEN regexp_replace(name, '\s*\([^)]*\)', '', 'g') ~* '(soft|medium|strong|light|hard|line)\s*$' THEN name
                ELSE regexp_replace(name, '\s*\([^)]*\)', '', 'g')
            END),
            'асеорхукмтвнёі', 'aceopxykmtbhei'),
        '[[:space:][:punct:]]', '', 'g')
) STORED;

CREATE TEMPORARY TABLE duplicate ON COMMIT DROP AS
SELECT id, keep_id
FROM (SELECT id, first_value(id) OVER (PARTITION BY flavour_key ORDER BY notes IS NULL, id) AS keep_id FROM tobacco) t
WHERE id <> keep_id;

INSERT INTO shelf_item (tobacco_id, shelf, added_at)
SELECT d.keep_id, s.shelf, s.added_at FROM shelf_item s JOIN duplicate d ON d.id = s.tobacco_id
ON CONFLICT DO NOTHING;
DELETE FROM shelf_item WHERE tobacco_id IN (SELECT id FROM duplicate);
DELETE FROM tobacco WHERE id IN (SELECT id FROM duplicate);

ALTER TABLE tobacco DROP CONSTRAINT tobacco_name_key;
ALTER TABLE tobacco ADD CONSTRAINT tobacco_flavour_key_key UNIQUE (flavour_key);
