-- Life areas (spec #151 "Life areas", ticket #155): a Member's own parts of life, rated monthly
-- on the wheel. Each has a required name, an optional Anchor (the Member's words for what a
-- rating means) and a position (the client orders by it, ties by id). No limit on their number.
-- Syncable (S1): the client generates the id (S3), except for the starter set, which the server
-- creates; deletes are soft (S2). Seen only by its Member (goals.Owner).
CREATE TABLE life_area (
  id         UUID PRIMARY KEY,
  member_id  UUID NOT NULL REFERENCES member (id),
  name       TEXT NOT NULL,
  anchor     TEXT,
  position   DOUBLE PRECISION NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX life_area_member_id_idx ON life_area (member_id);

CREATE TRIGGER life_area_bump_version
  BEFORE INSERT OR UPDATE ON life_area
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- Whether the Member's starter Life areas were created: set, in the same transaction, the first
-- time the switch goes on, so enabling again (or from two devices) creates no second set, and the
-- areas the Member deleted never come back.
ALTER TABLE goals_profile ADD COLUMN areas_seeded BOOLEAN NOT NULL DEFAULT FALSE;
