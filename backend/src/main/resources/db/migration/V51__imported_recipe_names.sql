-- The name and source an Assistant import created a Recipe with (spec #218), so running the import
-- again finds it although a Member renamed or deleted it since. NULL for a Medical record: those
-- are not looked up. A Recipe imported before gets what it has now, a deleted one too (its row
-- stays, S2): the nearest there is, and what its import would have been compared with till now.
ALTER TABLE assistant_import_record ADD COLUMN created_name TEXT;
ALTER TABLE assistant_import_record ADD COLUMN created_source TEXT;

UPDATE assistant_import_record
SET created_name = recipe.name, created_source = recipe.source
FROM recipe
WHERE record_table = 'recipe' AND record_id = recipe.id;
