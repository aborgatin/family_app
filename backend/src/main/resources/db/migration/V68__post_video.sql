-- The videos of posts whose source gives the file itself (spec #305, ticket #314): so far Threads,
-- which the downloader doesn't know. At most one per Link, written with its Kept page or when a
-- Member asks. The row stays once the video is there or it failed: the page may be read again, and
-- then neither gets the video twice nor brings back one a Member deleted. video: which of the
-- source's videos it is (links.page.PageVideo), NULL until a page said so. file: its address
-- as a page named it last, good for some time: the first try gets it from there, the next ones read
-- the page again and use it only when that can't be read. due_at: when to try, NULL: nothing is to
-- be got. Server-only, hard-deleted.
CREATE TABLE post_video (
  link_id  UUID PRIMARY KEY REFERENCES link (id) ON DELETE CASCADE,
  video    TEXT,
  file     TEXT,
  due_at   TIMESTAMPTZ,
  attempts INT NOT NULL DEFAULT 0
);

CREATE INDEX post_video_due_at_idx ON post_video (due_at) WHERE due_at IS NOT NULL;

-- The downloader isn't asked for Threads any more, and what it said of those Links goes.
DELETE FROM video_download WHERE address ~* '^https?://(www\.)?threads\.(com|net)([/:?#]|$)';

UPDATE link SET video_state = NULL
WHERE video_state IS NOT NULL AND address ~* '^https?://(www\.)?threads\.(com|net)([/:?#]|$)';
