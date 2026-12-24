-- A Link's preview (spec #235, ticket #263): what the server read of its page after it was saved.
-- page_title: shown without a title of the Members' own; picture_id: the encrypted object
-- link-pictures/<picture_id> in the Documents bucket. Both NULL until read, when the page gives
-- nothing, and again once the address changes. Set only by the server.
ALTER TABLE link ADD COLUMN page_title TEXT;
ALTER TABLE link ADD COLUMN picture_id UUID;
CREATE UNIQUE INDEX link_picture_id ON link (picture_id);

-- The Links whose page is still to be read, or read again after a failure. Written with the Link,
-- so none is forgotten by a restart. address: the one to read; attempts: those begun. Server-only,
-- hard-deleted.
CREATE TABLE pending_link_preview (
  link_id  UUID PRIMARY KEY REFERENCES link (id) ON DELETE CASCADE,
  address  TEXT NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  due_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX pending_link_preview_due_at_idx ON pending_link_preview (due_at);
