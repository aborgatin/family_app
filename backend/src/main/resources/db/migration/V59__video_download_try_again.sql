-- The downloader had no connection to the site (spec #235): nothing is known of the video, so the job
-- waits, taken by nobody, and may be taken again from tries_again_at on. NULL: at once.
ALTER TABLE video_download ADD COLUMN tries_again_at TIMESTAMPTZ;
