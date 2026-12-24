-- The downloader (spec #235, ticket #268). video_state: what became of getting the Link's video from
-- its source, for the Members to see: CHECKING (asked for, not known to be a video yet),
-- DOWNLOADING, LONG (over ten minutes: only by «Скачать»), TOO_LARGE, FAILED, NOT_VIDEO; checked in
-- Java. NULL: never tried, nothing known yet, or a video is there. Set only by the server.
ALTER TABLE link ADD COLUMN video_state TEXT;
ALTER TABLE link ADD CONSTRAINT link_video_or_state CHECK (video_id IS NULL OR video_state IS NULL);

-- The downloader's jobs, at most one per Link: written with the Link, so a restart forgets none.
-- any_length: a Member asked for it, so ten minutes are no limit. A job is taken by giving it a
-- take_id, under which its results come until lapses_at; one that lapsed can be taken again, under
-- another take_id, so a late result finds no job. takings: how many times it was taken; gives_up_at:
-- when it has failed if nobody finished it, NULL while it was never taken nor asked for. ended: there
-- is a result (video_state); the row stays to remember any_length. Server-only, hard-deleted.
CREATE TABLE video_download (
  link_id     UUID PRIMARY KEY REFERENCES link (id) ON DELETE CASCADE,
  address     TEXT NOT NULL,
  any_length  BOOLEAN NOT NULL DEFAULT FALSE,
  wanted_at   TIMESTAMPTZ NOT NULL,
  take_id     UUID UNIQUE,
  taken_at    TIMESTAMPTZ,
  lapses_at   TIMESTAMPTZ,
  takings     INT NOT NULL DEFAULT 0,
  gives_up_at TIMESTAMPTZ,
  ended       BOOLEAN NOT NULL DEFAULT FALSE,
  CHECK (num_nulls(take_id, taken_at, lapses_at) IN (0, 3)),
  CHECK (NOT ended OR take_id IS NULL)
);

CREATE INDEX video_download_wanted_at_idx ON video_download (wanted_at) WHERE NOT ended;
