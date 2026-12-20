-- Habits (spec #151 "Habits", ticket #160; ADR-0011): a Member's «N раз в день / неделю / месяц»,
-- optionally in one of their Life areas (none is «Без сферы»; deleting the Life area clears it).
-- times_per_period: 1 a day, 1–7 a week, 1–28 a month. A Habit can be stopped and resumed;
-- stopped_periods keeps the days it was stopped (a JSON array of {"from": day, "to": day or null
-- while it lasts}, both as written), so the Streak skips those periods. created_on is the day the
-- Member created it, as written; the Streak starts no later than its period. created_at, set by the
-- server, orders the Habits.
--
-- Syncable (S1): the client generates the id (S3); deletes are soft (S2), and deleting a Habit
-- deletes its Check-ins. Seen only by its Member (goals.Owner).
CREATE TABLE habit (
  id               UUID PRIMARY KEY,
  member_id        UUID NOT NULL REFERENCES member (id),
  name             TEXT NOT NULL,
  life_area_id     UUID REFERENCES life_area (id),
  period           TEXT NOT NULL CHECK (period IN ('DAY', 'WEEK', 'MONTH')),
  times_per_period INTEGER NOT NULL CHECK (
    (period = 'DAY' AND times_per_period = 1)
    OR (period = 'WEEK' AND times_per_period BETWEEN 1 AND 7)
    OR (period = 'MONTH' AND times_per_period BETWEEN 1 AND 28)),
  stopped          BOOLEAN NOT NULL DEFAULT FALSE,
  stopped_periods  JSONB NOT NULL DEFAULT '[]',
  created_on       DATE NOT NULL,
  created_at       TIMESTAMPTZ NOT NULL,
  version          BIGINT NOT NULL,
  updated_at       TIMESTAMPTZ NOT NULL,
  deleted          BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX habit_member_id_idx ON habit (member_id);

CREATE INDEX habit_life_area_id_idx ON habit (life_area_id);

CREATE TRIGGER habit_bump_version
  BEFORE INSERT OR UPDATE ON habit
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- Check-ins (ticket #160): a Habit done on one day, as written. The id is the client's UUID v5 of
-- the Habit and the day, so two devices checking in the same day offline push one row; unchecking
-- soft-deletes it, checking in again restores it. At most one live Check-in per Habit and day. Any
-- past day; no day after tomorrow in the installation's time zone.
CREATE TABLE check_in (
  id         UUID PRIMARY KEY,
  member_id  UUID NOT NULL REFERENCES member (id),
  habit_id   UUID NOT NULL REFERENCES habit (id),
  day        DATE NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX check_in_habit_day_idx ON check_in (habit_id, day) WHERE NOT deleted;

CREATE INDEX check_in_member_id_idx ON check_in (member_id);

CREATE TRIGGER check_in_bump_version
  BEFORE INSERT OR UPDATE ON check_in
  FOR EACH ROW EXECUTE FUNCTION bump_version();
