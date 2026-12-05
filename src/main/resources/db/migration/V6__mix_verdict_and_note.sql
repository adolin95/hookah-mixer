-- A mix is either liked (saved) or rejected ("не підходить"); both can carry the guest's note.
ALTER TABLE saved_mix
    ADD COLUMN verdict TEXT NOT NULL DEFAULT 'LIKED' CHECK (verdict IN ('LIKED', 'REJECTED')),
    ADD COLUMN note    TEXT;
