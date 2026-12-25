-- Cancelled, moved and added Lessons (spec #330, ticket #335; ADR-0017).

-- scheduled_day: the day of the schedule whose Lesson it changes, fixed; null for a Lesson added
-- outside the schedule. day: the day the Lesson is on now. cancelled: it doesn't take place;
-- still_counts: it uses up a paid Lesson all the same (only a cancelled one). A row whose
-- scheduled day has no Lesson any more stays and is ignored where Lessons are computed.
--
-- Syncable (S1); deletes are soft (S2): one of a scheduled Lesson undoes the change, one of an added
-- Lesson deletes it. The id of a change to a scheduled Lesson is the UUID v5 of the Course and the
-- scheduled day, so two devices changing it offline push one row, and a deleted one written again
-- comes back; an added Lesson has a random one from the client (S3). Seen and deleted with its
-- Course (lessons.CourseTable).
CREATE TABLE lesson_change (
  id            UUID PRIMARY KEY,
  course_id     UUID NOT NULL REFERENCES course (id),
  scheduled_day DATE,
  day           DATE NOT NULL,
  cancelled     BOOLEAN NOT NULL,
  still_counts  BOOLEAN NOT NULL,
  version       BIGINT NOT NULL,
  updated_at    TIMESTAMPTZ NOT NULL,
  deleted       BOOLEAN NOT NULL DEFAULT FALSE,
  CONSTRAINT lesson_change_one_per_scheduled_day UNIQUE (course_id, scheduled_day),
  CONSTRAINT lesson_change_only_cancelled_still_counts CHECK (cancelled OR NOT still_counts)
);

CREATE TRIGGER lesson_change_bump_version
  BEFORE INSERT OR UPDATE ON lesson_change
  FOR EACH ROW EXECUTE FUNCTION bump_version();
