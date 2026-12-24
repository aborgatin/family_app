-- The home downloader (spec #235, ticket #269). for_home: the server's downloader failed, so only the
-- one at home may take the job; its takings are counted anew, and gives_up_at is seven days after it
-- began to wait or was last taken there. Meanwhile the Link's video_state is WAITING_FOR_HOME, or DOWNLOADING once the home
-- downloader is at the video.
ALTER TABLE video_download ADD COLUMN for_home BOOLEAN NOT NULL DEFAULT FALSE;
