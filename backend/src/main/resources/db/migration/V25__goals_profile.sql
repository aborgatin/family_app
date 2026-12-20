-- The Goals switch (spec #151 "The Goals switch", ticket #154): a Member's own «Цели и сферы»,
-- off until they turn it on. One row per Member who ever turned it on, created by the server on
-- the first `PUT /api/goals/switch` (so the id is the server's: no client ever creates one).
-- Turning it off keeps the row with `enabled` false. A personal row, not a `member` column,
-- because `member` rows go to every Member while this one is pulled only by its own Member.

-- Syncable (S1): id, version, updated_at, deleted. Only the server writes it (pushes are
-- sync.read_only); never deleted for now.
CREATE TABLE goals_profile (
  id         UUID PRIMARY KEY,
  member_id  UUID NOT NULL REFERENCES member (id),
  enabled    BOOLEAN NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

-- One per Member: enabling twice, or from two devices, never makes a second one.
CREATE UNIQUE INDEX goals_profile_member_id_idx ON goals_profile (member_id) WHERE NOT deleted;

CREATE TRIGGER goals_profile_bump_version
  BEFORE INSERT OR UPDATE ON goals_profile
  FOR EACH ROW EXECUTE FUNCTION bump_version();
