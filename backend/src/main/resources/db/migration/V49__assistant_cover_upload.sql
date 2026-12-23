-- An Assistant's upload of a Recipe's cover (spec #218, ticket #254), beside its Document uploads:
-- a one-time upload URL is bound either to a Medical card, as before (recipe_id NULL), or to the
-- Recipe recipe_id, whose cover the file becomes. A cover has no title, so no file name either.
ALTER TABLE assistant_upload ADD COLUMN recipe_id UUID;
ALTER TABLE assistant_upload ALTER COLUMN file_name DROP NOT NULL;
