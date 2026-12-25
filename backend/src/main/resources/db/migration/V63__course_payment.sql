-- Payments of Courses (spec #330, ticket #334; ADR-0017).

-- lessons: how many Lessons were paid for; they add to the paid ones left, which is computed. sum:
-- optional, in currency (which stays chosen while there is no sum), kept when the Course's Package
-- changes. paid_day: the day it was paid. recorded_by_id: the Member who recorded it, set by the
-- server; via: the Assistant it was recorded through («Claude»), null for none, as idea.via.
--
-- Syncable (S1): the client generates the id (S3), a random one, so two Payments recorded offline
-- on two devices are both kept; deletes are soft (S2). Seen and deleted with its Course
-- (lessons.CourseTable).
CREATE TABLE course_payment (
  id             UUID PRIMARY KEY,
  course_id      UUID NOT NULL REFERENCES course (id),
  lessons        INTEGER NOT NULL CHECK (lessons BETWEEN 1 AND 100),
  sum            NUMERIC(9, 2) CHECK (sum > 0 AND sum <= 1000000),
  currency       TEXT NOT NULL CHECK (currency IN ('EUR', 'RUB')),
  paid_day       DATE NOT NULL,
  recorded_by_id UUID NOT NULL REFERENCES member (id),
  via            TEXT,
  version        BIGINT NOT NULL,
  updated_at     TIMESTAMPTZ NOT NULL,
  deleted        BOOLEAN NOT NULL DEFAULT FALSE
);

-- Deleting a Course deletes its Payments.
CREATE INDEX course_payment_course_id_idx ON course_payment (course_id);

CREATE TRIGGER course_payment_bump_version
  BEFORE INSERT OR UPDATE ON course_payment
  FOR EACH ROW EXECUTE FUNCTION bump_version();
