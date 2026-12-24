-- A Member's Shortcut keys (spec #235, ticket #266): the key the iOS Shortcut «В Семью» on one phone
-- sends. The key is random and shown once; only its SHA-256 is kept (key_hash). name is the phone's,
-- as the Member wrote it. A revoked key's row is deleted. Server-only, never synced: no sync columns.
CREATE TABLE shortcut_key (
  id           UUID         PRIMARY KEY,
  member_id    UUID         NOT NULL REFERENCES member (id) ON DELETE CASCADE,
  name         VARCHAR(100) NOT NULL,
  key_hash     BYTEA        NOT NULL UNIQUE CHECK (octet_length(key_hash) = 32),
  created_at   TIMESTAMPTZ  NOT NULL,
  last_used_at TIMESTAMPTZ
);

CREATE INDEX shortcut_key_member_id_idx ON shortcut_key (member_id);
