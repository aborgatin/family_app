-- An Assistant's Document uploads (spec #167 "Upload in two steps", ticket #180). start_upload makes
-- a row; its one-time upload URL carries a random token, of which only the SHA-256 is kept
-- (token_hash). The URL is bound to the Member, the Assistant (its code) and the importId, and to
-- the card (child_id NULL: the Member's own), the file's name, its expected type and its declared
-- size; it is valid until expires_at (10 minutes) and once: used_at is set by the first PUT, whatever
-- comes of it, and document_id when it stored the file. Server-only, never synced: no sync columns.
-- A Member's rows go with the Member.
CREATE TABLE assistant_upload (
  token_hash    BYTEA        NOT NULL PRIMARY KEY,
  member_id     UUID         NOT NULL REFERENCES member (id) ON DELETE CASCADE,
  assistant     VARCHAR(20)  NOT NULL,
  import_id     VARCHAR(64),
  child_id      UUID,
  file_name     VARCHAR(255) NOT NULL,
  mime_type     VARCHAR(50)  NOT NULL,
  declared_size BIGINT       NOT NULL,
  expires_at    TIMESTAMPTZ  NOT NULL,
  used_at       TIMESTAMPTZ,
  document_id   UUID
);

CREATE INDEX assistant_upload_expires_at ON assistant_upload (expires_at);

-- An import's record as the import left it (ticket #180): the record's Version after the import's
-- last write to it, so undo_import can tell a record changed since (a higher Version) and keep it.
ALTER TABLE assistant_import_record ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE assistant_import_record ALTER COLUMN version DROP DEFAULT;
