-- A mix the guest made or changed by hand has no confidence from Claude.
ALTER TABLE saved_mix ALTER COLUMN confidence DROP NOT NULL;
