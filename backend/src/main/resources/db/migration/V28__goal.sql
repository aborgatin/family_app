-- Goals (spec #151 "Yearly Goals", ticket #157): a Member's Goal for one calendar year, optionally
-- in one of their Life areas (none is «Без сферы»; deleting the Life area clears it), with an
-- optional «Зачем» and a Goal status. achieved_on is the server's date the status became ACHIEVED,
-- cleared when it leaves it.
--
-- progress_kind is how its progress is counted, fixed when it is created (only the server changes
-- it: deleting a Habit turns its FROM_HABIT Goals into NUMBER, a later ticket). The column admits
-- all four kinds of the spec; the server accepts NUMBER and NONE until the tickets that add
-- FROM_HABIT (with a habit_id column, added with the habit table) and BY_TASKS. start, target and
-- current: a NUMBER Goal's numbers, either direction (target below start counts down), target
-- never equal to start; unit optional.
--
-- Syncable (S1): the client generates the id (S3); deletes are soft (S2). Seen only by its Member
-- (goals.Owner).
CREATE TABLE goal (
  id            UUID PRIMARY KEY,
  member_id     UUID NOT NULL REFERENCES member (id),
  year          INTEGER NOT NULL,
  name          TEXT NOT NULL,
  why           TEXT,
  life_area_id  UUID REFERENCES life_area (id),
  status        TEXT NOT NULL CHECK (status IN ('ACTIVE', 'PAUSED', 'ACHIEVED', 'DROPPED')),
  achieved_on   DATE,
  progress_kind TEXT NOT NULL
    CHECK (progress_kind IN ('NUMBER', 'FROM_HABIT', 'BY_TASKS', 'NONE')),
  start         NUMERIC,
  target        NUMERIC,
  current       NUMERIC,
  unit          TEXT,
  created_at    TIMESTAMPTZ NOT NULL,
  version       BIGINT NOT NULL,
  updated_at    TIMESTAMPTZ NOT NULL,
  deleted       BOOLEAN NOT NULL DEFAULT FALSE,
  CHECK ((status = 'ACHIEVED') = (achieved_on IS NOT NULL)),
  CHECK (progress_kind <> 'NUMBER'
    OR (start IS NOT NULL AND target IS NOT NULL AND current IS NOT NULL AND target <> start))
);

CREATE INDEX goal_member_id_idx ON goal (member_id);

CREATE INDEX goal_life_area_id_idx ON goal (life_area_id);

CREATE TRIGGER goal_bump_version
  BEFORE INSERT OR UPDATE ON goal
  FOR EACH ROW EXECUTE FUNCTION bump_version();
