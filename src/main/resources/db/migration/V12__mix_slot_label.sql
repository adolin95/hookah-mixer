-- The name of the experiment slot a mix was suggested from, as it was then: the label stays when the slot
-- is renamed or deleted. Null for mixes from home only and for mixes made by hand.
ALTER TABLE saved_mix ADD COLUMN slot TEXT;
