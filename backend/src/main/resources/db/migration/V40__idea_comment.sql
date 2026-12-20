-- An Idea's Discussion (spec #189 "Data", ticket #192): the comments Members write on an Idea,
-- oldest first. text: non-blank, up to 4000 characters. asks_author: a Question to the author,
-- written by another Member; the Idea is awaiting an answer until its author writes after it
-- (computed by the client, not stored). declines: the reason the Idea is declined; applying it,
-- the server sets the Idea's status to declined. created_at is set by the server. Append-only:
-- a comment never changes and is never deleted by a push; it is deleted with its Idea. A deleted
-- Member's comments stay, under their name.
--
-- Syncable (S1): the client generates the id (S3); deletes are soft (S2).
CREATE TABLE idea_comment (
  id          UUID PRIMARY KEY,
  idea_id     UUID NOT NULL REFERENCES idea (id),
  author_id   UUID NOT NULL REFERENCES member (id),
  text        TEXT NOT NULL,
  asks_author BOOLEAN NOT NULL,
  declines    BOOLEAN NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL,
  version     BIGINT NOT NULL,
  updated_at  TIMESTAMPTZ NOT NULL,
  deleted     BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idea_comment_idea_id_idx ON idea_comment (idea_id);

CREATE TRIGGER idea_comment_bump_version
  BEFORE INSERT OR UPDATE ON idea_comment
  FOR EACH ROW EXECUTE FUNCTION bump_version();
