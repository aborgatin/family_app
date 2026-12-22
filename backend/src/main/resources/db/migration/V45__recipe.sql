-- Recipes «Рецепты» (spec #218, ticket #252): dishes the Family saved. Everything but the name is
-- optional. favourite: a Member moved it from «Сохранённые» to «Избранные», for both. ingredients
-- is a JSON array of {"id", "name", "amount", "unit", "remark"}, all but the id and the name
-- nullable, and steps one of {"id", "text"}, both in their order: each is one field, so the last
-- write of it wins as a whole. source is a link or text (a book page). kcal and protein (grams) are
-- estimates per serving. The limits are checked in Java (recipes.RecipeFields). created_at, set by
-- the server, orders the Recipes.
--
-- Syncable (S1): the client generates the id (S3); deletes are soft (S2). Seen, changed and deleted
-- by every Member.
CREATE TABLE recipe (
  id          UUID PRIMARY KEY,
  name        TEXT NOT NULL,
  favourite   BOOLEAN NOT NULL DEFAULT FALSE,
  minutes     INTEGER,
  servings    INTEGER,
  ingredients JSONB NOT NULL DEFAULT '[]',
  steps       JSONB NOT NULL DEFAULT '[]',
  source      TEXT,
  note        TEXT,
  make_ahead  BOOLEAN NOT NULL DEFAULT FALSE,
  kcal        INTEGER,
  protein     INTEGER,
  created_at  TIMESTAMPTZ NOT NULL,
  version     BIGINT NOT NULL,
  updated_at  TIMESTAMPTZ NOT NULL,
  deleted     BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TRIGGER recipe_bump_version
  BEFORE INSERT OR UPDATE ON recipe
  FOR EACH ROW EXECUTE FUNCTION bump_version();
