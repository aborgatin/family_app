-- The Category a name last had in a Shopping list (spec #218, ticket #255), where a Recipe's
-- Ingredient lands; NULL, the Unnamed category. Kept by ItemHistoryService as Items are written.
ALTER TABLE item_history ADD COLUMN category_id UUID REFERENCES category (id);

CREATE INDEX item_history_category_id_idx ON item_history (category_id);

-- normalized_name is now ItemNames.key: ё is е in it too. This is the same rule, for the rows there
-- are. The ICU collation lower-cases Cyrillic whatever the database's own locale is.
CREATE FUNCTION pg_temp.item_key(name TEXT) RETURNS TEXT LANGUAGE sql AS $$
  SELECT replace(
    lower(btrim(normalize(name, NFC), E' \t\n\r\f\u000B\u00A0\u2007\u202F\uFEFF') COLLATE "und-x-icu"),
    'ё', 'е')
$$;

-- Names of one List that are one now («мёд» and «мед») become one row: the one that already has the
-- key if there is one (so no two rows ever hold it), with the latest use's spelling. The others are
-- soft-deleted (S2) and keep their old key, which nothing looks up any more.
WITH keyed AS (
  SELECT id, list_id, normalized_name, name, last_used_at, deleted,
         pg_temp.item_key(name) AS key
  FROM item_history
), ranked AS (
  SELECT id, key,
         row_number() OVER (
           PARTITION BY list_id, key ORDER BY (normalized_name = key) DESC, id) AS place,
         count(*) OVER same AS spellings,
         bool_and(deleted) OVER same AS all_deleted,
         first_value(name) OVER latest AS latest_name,
         first_value(last_used_at) OVER latest AS latest_use
  FROM keyed
  WINDOW same AS (PARTITION BY list_id, key),
         latest AS (PARTITION BY list_id, key ORDER BY deleted, last_used_at DESC, id)
)
UPDATE item_history
SET normalized_name = CASE WHEN place = 1 THEN key ELSE normalized_name END,
    name            = CASE WHEN place = 1 THEN latest_name ELSE name END,
    last_used_at    = CASE WHEN place = 1 THEN latest_use ELSE last_used_at END,
    deleted         = CASE WHEN place = 1 THEN all_deleted ELSE TRUE END
FROM ranked
WHERE item_history.id = ranked.id
  AND (spellings > 1 OR normalized_name <> key);

-- What the names there are had last: the Category of the List's newest Item with the name, deleted
-- Items included (bought and cleared).
UPDATE item_history
SET category_id = newest.category_id
FROM (
  SELECT DISTINCT ON (list_id, pg_temp.item_key(text))
         list_id, pg_temp.item_key(text) AS key, category_id
  FROM item
  ORDER BY list_id, pg_temp.item_key(text), created_at DESC, id DESC
) AS newest
JOIN category ON category.id = newest.category_id AND NOT category.deleted
WHERE item_history.list_id = newest.list_id
  AND item_history.normalized_name = newest.key
  AND NOT item_history.deleted;

DROP FUNCTION pg_temp.item_key(TEXT);
