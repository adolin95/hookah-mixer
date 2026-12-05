-- Duplicates the flavour key cannot catch (different spelling of the same flavour) are hidden by hand.
-- A hidden row stays in the table, so a catalogue sync does not add it back.
ALTER TABLE tobacco ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT false;

-- "Арктическое Дыхание" is the same flavour as "Арктический Дыхание"
UPDATE tobacco SET hidden = true
WHERE name = 'Molfar Tobacco Chill Line Арктическое Дыхание'
  AND NOT EXISTS (SELECT 1 FROM shelf_item WHERE tobacco_id = tobacco.id);
