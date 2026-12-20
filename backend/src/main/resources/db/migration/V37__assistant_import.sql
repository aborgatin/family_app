-- Assistant imports (spec #167 "Medical write", ticket #179): the records an Assistant added to
-- Medical cards with one importId, so that only that Member's import through that Assistant can be
-- undone, whole, within 7 days of each record's creation (undo_import, ticket #180). One row per
-- record: record_table and record_id name it (illness, illness_event; document from #180), kind is
-- what the log counts (illness, condition, medicine_dose, temperature, note). Server-only, never
-- synced: no sync columns. A Member's rows go with the Member.
CREATE TABLE assistant_import_record (
  record_id    UUID        NOT NULL PRIMARY KEY,
  member_id    UUID        NOT NULL REFERENCES member (id) ON DELETE CASCADE,
  assistant    VARCHAR(20) NOT NULL,
  import_id    VARCHAR(64) NOT NULL,
  record_table VARCHAR(30) NOT NULL,
  kind         VARCHAR(20) NOT NULL,
  created_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX assistant_import_record_import ON assistant_import_record (member_id, assistant, import_id);
