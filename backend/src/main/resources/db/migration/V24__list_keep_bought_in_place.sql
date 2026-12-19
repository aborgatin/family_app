-- Keep bought in place (spec #145; ticket #147): a Shopping list's choice, the same for every
-- Member, to leave its Done items in their Category instead of moving them to «Куплено». Only a
-- Shopping list may have it true (checked in Java, `ListService`). Off for every existing List.
ALTER TABLE list ADD COLUMN keep_bought_in_place BOOLEAN NOT NULL DEFAULT false;
