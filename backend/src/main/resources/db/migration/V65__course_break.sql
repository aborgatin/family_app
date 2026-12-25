-- Breaks of Courses, and resuming a finished Course (spec #330, ticket #337; ADR-0017).

-- The days first_day to last_day, both included, a Course has no Lessons from its schedule; last_day
-- is null while the end isn't known. At most one that isn't over at a time (lessons.CourseBreakService);
-- the ended ones stay, or the Lessons they took away would count.
--
-- Syncable (S1): the client generates the id (S3), a random one; deletes are soft (S2). Seen and
-- deleted with its Course (lessons.CourseTable).
CREATE TABLE course_break (
  id         UUID PRIMARY KEY,
  course_id  UUID NOT NULL REFERENCES course (id),
  first_day  DATE NOT NULL,
  last_day   DATE,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE,
  CONSTRAINT course_break_days_in_order CHECK (last_day >= first_day)
);

-- A Course's other Breaks are read with each one written, and all are deleted with it.
CREATE INDEX course_break_course_id_idx ON course_break (course_id);

CREATE TRIGGER course_break_bump_version
  BEFORE INSERT OR UPDATE ON course_break
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- The day a finished Course was last resumed on, kept from then on: it becomes due a Payment again
-- only at a Lesson from that day on. Null for one never resumed.
ALTER TABLE course ADD COLUMN resumed_day DATE;
