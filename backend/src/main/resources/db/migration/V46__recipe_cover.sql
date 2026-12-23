-- A Recipe's cover (spec #218, ticket #253, ADR-0016): the id of its current picture, an encrypted
-- object recipe-covers/<cover_id> in the Documents bucket; NULL: none. A new cover is a new id: the
-- object under an id never changes. Set by the cover's upload, cleared by the push; a deleted Recipe
-- keeps the id of the object that was deleted with it.
ALTER TABLE recipe ADD COLUMN cover_id UUID;
CREATE UNIQUE INDEX recipe_cover_id ON recipe (cover_id);
