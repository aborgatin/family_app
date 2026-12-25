-- Kept pages (spec #305, ticket #308): what the page of a Link says, held by the app, in one form
-- for every source.

-- author: the account's or person's name as the source writes it. parts: an ordered JSON array, each
-- with its kind (POST: a post of a thread) and its text; links.page.KeptPart. Written only by the
-- server, which makes the id; a client's push can only delete it. Syncable (S1).
CREATE TABLE kept_page (
  id         UUID PRIMARY KEY,
  link_id    UUID NOT NULL REFERENCES link (id),
  author     TEXT NOT NULL,
  parts      JSONB NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX kept_page_link_id ON kept_page (link_id) WHERE NOT deleted;

CREATE TRIGGER kept_page_bump_version
  BEFORE INSERT OR UPDATE ON kept_page
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- What a Link's rows and screen say of it without reading its text. page_state: how getting it goes,
-- SAVING, FAILED or NOTHING (the page has nothing to keep); checked in Java, NULL when it was never
-- tried or is there. kept_*: the summary of the Kept page there is, all NULL without one. Set only by
-- the server.
ALTER TABLE link ADD COLUMN page_state TEXT;
ALTER TABLE link ADD COLUMN kept_posts INT;
ALTER TABLE link ADD COLUMN kept_pictures INT;
ALTER TABLE link ADD COLUMN kept_incomplete BOOLEAN;
ALTER TABLE link ADD CONSTRAINT link_kept_page
  CHECK (num_nulls(kept_posts, kept_pictures, kept_incomplete) IN (0, 3));

-- The Links whose page is still to be read for a Kept page, at most once each: written with the Link,
-- so a restart forgets none. attempts: those begun; due_at: when the next one is. The row goes with
-- the result, and with the Link. Server-only, hard-deleted.
CREATE TABLE pending_kept_page (
  link_id  UUID PRIMARY KEY REFERENCES link (id) ON DELETE CASCADE,
  address  TEXT NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  due_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX pending_kept_page_due_at_idx ON pending_kept_page (due_at);
