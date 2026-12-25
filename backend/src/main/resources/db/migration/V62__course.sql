-- Lessons (spec #330, ticket #332; ADR-0017): Courses and the versions of their weekly schedule.
-- The Lessons themselves and the count of paid ones left are computed, never stored.

-- A Course belongs to exactly one Member or Child, for good; a Member's own is pulled only by that
-- Member, a Child's by every Member (family.Person). Its Package: package_lessons and, optionally,
-- package_sum in package_currency (which stays chosen while there is no sum). already_paid: Lessons
-- paid for before it was created, below zero when owed. first_day: the day it was created on, as
-- the device says it, fixed. due_at: the Lesson a Payment is due at. finished_day: set while it is
-- finished.
--
-- Syncable (S1): the client generates the id (S3); deletes are soft (S2). Everything that belongs
-- to a Course is seen and deleted with it (lessons.CourseTable).
CREATE TABLE course (
  id               UUID PRIMARY KEY,
  member_id        UUID REFERENCES member (id),
  child_id         UUID REFERENCES child (id),
  name             TEXT NOT NULL,
  icon             TEXT NOT NULL,
  icon_color       TEXT NOT NULL,
  package_lessons  INTEGER NOT NULL CHECK (package_lessons BETWEEN 1 AND 100),
  package_sum      NUMERIC(9, 2) CHECK (package_sum > 0 AND package_sum <= 1000000),
  package_currency TEXT NOT NULL CHECK (package_currency IN ('EUR', 'RUB')),
  already_paid     INTEGER NOT NULL CHECK (already_paid BETWEEN -100 AND 100),
  first_day        DATE NOT NULL,
  due_at           TEXT NOT NULL CHECK (due_at IN ('FIRST_UNPAID', 'LAST_PAID')),
  finished_day     DATE,
  version          BIGINT NOT NULL,
  updated_at       TIMESTAMPTZ NOT NULL,
  deleted          BOOLEAN NOT NULL DEFAULT FALSE,
  CONSTRAINT course_one_person CHECK ((member_id IS NULL) <> (child_id IS NULL))
);

-- Deleting a Child deletes their Courses.
CREATE INDEX course_child_id_idx ON course (child_id);

CREATE TRIGGER course_bump_version
  BEFORE INSERT OR UPDATE ON course
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- A Course's schedule from the day applies_from until the next version's: weekdays, a JSON array of
-- ISO numbers (1 is Monday) in order, may be empty. The id is the UUID v5 of the Course and the
-- day, so two devices writing the same day offline push one row; a deleted one written again comes
-- back.
CREATE TABLE course_schedule (
  id           UUID PRIMARY KEY,
  course_id    UUID NOT NULL REFERENCES course (id),
  applies_from DATE NOT NULL,
  weekdays     JSONB NOT NULL,
  version      BIGINT NOT NULL,
  updated_at   TIMESTAMPTZ NOT NULL,
  deleted      BOOLEAN NOT NULL DEFAULT FALSE,
  CONSTRAINT course_schedule_one_per_day UNIQUE (course_id, applies_from)
);

CREATE TRIGGER course_schedule_bump_version
  BEFORE INSERT OR UPDATE ON course_schedule
  FOR EACH ROW EXECUTE FUNCTION bump_version();
