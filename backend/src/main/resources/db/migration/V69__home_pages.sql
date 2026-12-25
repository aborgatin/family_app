-- The pages the server's tries didn't get wait for the home downloader (spec #305, ticket #317).
-- for_home: only it may take the job, as video_download's: take_id is the taking's, until lapses_at;
-- takings: how many times it was taken; gives_up_at: when it has failed if nobody finished it, seven
-- days after it began to wait or was last taken. due_at is then from when it may be taken. Meanwhile
-- the Link's page_state is WAITING_FOR_HOME, unless it has a Kept page nobody asked to get again.
ALTER TABLE pending_kept_page ADD COLUMN for_home BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE pending_kept_page ADD COLUMN take_id UUID UNIQUE;
ALTER TABLE pending_kept_page ADD COLUMN taken_at TIMESTAMPTZ;
ALTER TABLE pending_kept_page ADD COLUMN lapses_at TIMESTAMPTZ;
ALTER TABLE pending_kept_page ADD COLUMN takings INT NOT NULL DEFAULT 0;
ALTER TABLE pending_kept_page ADD COLUMN gives_up_at TIMESTAMPTZ;
ALTER TABLE pending_kept_page ADD CONSTRAINT pending_kept_page_taking
  CHECK (num_nulls(take_id, taken_at, lapses_at) IN (0, 3) AND (for_home OR take_id IS NULL));
ALTER TABLE pending_kept_page ADD CONSTRAINT pending_kept_page_for_home
  CHECK (for_home = (gives_up_at IS NOT NULL));
