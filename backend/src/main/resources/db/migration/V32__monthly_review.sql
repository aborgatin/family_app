-- Monthly reviews (spec #151 "Monthly review", ticket #162): a Member's three optional answers for
-- one calendar month, the month as written (`YYYY-MM`, like an Area rating's): what worked, what
-- didn't, the focus for next month, each at most 2000 characters (checked by the server). Only the
-- current and the previous month can be answered (area_rating.month_out_of_range). The id is the
-- client's UUID v5 of the Member and the month, so every device answers a month in one row; at most
-- one live review per Member and month. Syncable (S1): deletes are soft (S2). Seen only by its
-- Member (goals.Owner).
CREATE TABLE monthly_review (
  id         UUID PRIMARY KEY,
  member_id  UUID NOT NULL REFERENCES member (id),
  month      TEXT NOT NULL CHECK (month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
  worked     TEXT,
  didnt      TEXT,
  focus      TEXT,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX monthly_review_member_month_idx
  ON monthly_review (member_id, month) WHERE NOT deleted;

CREATE TRIGGER monthly_review_bump_version
  BEFORE INSERT OR UPDATE ON monthly_review
  FOR EACH ROW EXECUTE FUNCTION bump_version();
