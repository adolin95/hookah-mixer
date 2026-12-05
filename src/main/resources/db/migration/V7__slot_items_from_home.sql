-- Flavours copied from home follow the home shelf when the slot is updated; flavours added by hand stay.
ALTER TABLE experiment_slot_item ADD COLUMN from_home BOOLEAN NOT NULL DEFAULT false;
