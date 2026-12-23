-- Which Recipes an Item of a Shopping list was added for (spec #218, ticket #256), for the chips
-- «Из рецептов» above the List. recipe_id has no foreign key: Items know nothing of Recipes
-- (lists doesn't depend on recipes), and a link outlives its Recipe, whose Items stay.
--
-- Syncable (S1). The id is the UUID v5 of the Recipe's id in the Item's id (ItemRecipeEntity.idOf),
-- so two devices linking them offline write one row, and a deleted link can come back. Seen and
-- changed by the Members who see the List; list_id is the Item's, which never changes.
CREATE TABLE item_recipe (
  id         UUID PRIMARY KEY,
  item_id    UUID NOT NULL REFERENCES item (id),
  recipe_id  UUID NOT NULL,
  list_id    UUID NOT NULL REFERENCES list (id),
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE,
  UNIQUE (item_id, recipe_id)
);

CREATE INDEX item_recipe_list_id_idx ON item_recipe (list_id);

CREATE TRIGGER item_recipe_bump_version
  BEFORE INSERT OR UPDATE ON item_recipe
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- typed: a Member, or an Assistant's add_items, asked for the Item by its name, before a Recipe did
-- or since; FALSE: it is there only for its Recipes. It is the Item's, not a link's, so it holds for
-- a link another device adds without having seen it.
ALTER TABLE item ADD COLUMN typed BOOLEAN NOT NULL DEFAULT TRUE;

-- taken_back: deleted by × on its last Recipe's chip, not by a Member, so whatever shows that it is
-- there for another reason (a change made on another device before it saw the ×) brings it back.
ALTER TABLE item ADD COLUMN taken_back BOOLEAN NOT NULL DEFAULT FALSE;
