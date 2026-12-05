-- Experiments moved to slots in V5; the EXPERIMENT shelf is no longer used.
ALTER TABLE shelf_item
    DROP CONSTRAINT shelf_item_shelf_check,
    ADD CONSTRAINT shelf_item_shelf_check CHECK (shelf = 'MAIN');
