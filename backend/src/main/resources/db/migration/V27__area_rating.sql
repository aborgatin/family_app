-- Area ratings (spec #151 "Rating and the wheel", ticket #156): a Member's 1–10 for one Life area
-- in one calendar month, the month as written (`YYYY-MM`, like a Due date). Only the current and
-- the previous month can be rated (checked by the server, in its time zone, with a day's leeway).
-- One live rating per Life area and month: saving again replaces it. Syncable (S1): the client
-- generates the id (S3); deletes are soft (S2), and deleting a Life area deletes its ratings.
-- Seen only by its Member (goals.Owner).
CREATE TABLE area_rating (
  id           UUID PRIMARY KEY,
  member_id    UUID NOT NULL REFERENCES member (id),
  life_area_id UUID NOT NULL REFERENCES life_area (id),
  month        TEXT NOT NULL CHECK (month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
  value        INTEGER NOT NULL CHECK (value BETWEEN 1 AND 10),
  version      BIGINT NOT NULL,
  updated_at   TIMESTAMPTZ NOT NULL,
  deleted      BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX area_rating_life_area_month_idx
  ON area_rating (life_area_id, month) WHERE NOT deleted;

CREATE INDEX area_rating_member_id_idx ON area_rating (member_id);

CREATE TRIGGER area_rating_bump_version
  BEFORE INSERT OR UPDATE ON area_rating
  FOR EACH ROW EXECUTE FUNCTION bump_version();
