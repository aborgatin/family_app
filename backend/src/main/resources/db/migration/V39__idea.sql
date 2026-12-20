-- Ideas (spec #189 "Data", ticket #191): a Member's suggestion for the app, in a few words
-- (title, non-blank, up to 120 characters) and optional details (up to 4000), seen by every
-- Member. status: new, discussing, in_progress, done or declined; an Idea is created new, and its
-- author fixes or deletes it only while it is new. created_at and last_activity_at are set by the
-- server on creation; last_activity_at moves with each comment and status change (later tickets)
-- and orders the list. A deleted Member's Ideas stay, under their name (author_id still points at
-- the soft-deleted Member).
--
-- Syncable (S1): the client generates the id (S3); deletes are soft (S2).
CREATE TABLE idea (
  id               UUID PRIMARY KEY,
  author_id        UUID NOT NULL REFERENCES member (id),
  title            TEXT NOT NULL,
  details          TEXT,
  status           TEXT NOT NULL
    CHECK (status IN ('new', 'discussing', 'in_progress', 'done', 'declined')),
  created_at       TIMESTAMPTZ NOT NULL,
  last_activity_at TIMESTAMPTZ NOT NULL,
  version          BIGINT NOT NULL,
  updated_at       TIMESTAMPTZ NOT NULL,
  deleted          BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idea_author_id_idx ON idea (author_id);

CREATE TRIGGER idea_bump_version
  BEFORE INSERT OR UPDATE ON idea
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- The Developer switch (spec #189, ticket #195): a Member with it on hears of every new Idea. Off
-- until the Member turns it on in Settings.
ALTER TABLE member ADD COLUMN developer BOOLEAN NOT NULL DEFAULT FALSE;
