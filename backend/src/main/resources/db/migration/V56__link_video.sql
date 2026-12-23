-- A Link's Kept video (spec #235, ticket #267, ADR-0015): the encrypted object links/<video_id> in
-- the videos' bucket. video_size and video_chunk_size are of the plain file, so that a byte range is
-- found without reading the object; video_type is its content type. All NULL without a video.
ALTER TABLE link ADD COLUMN video_id UUID;
ALTER TABLE link ADD COLUMN video_size BIGINT;
ALTER TABLE link ADD COLUMN video_chunk_size INT;
ALTER TABLE link ADD COLUMN video_type TEXT;
CREATE UNIQUE INDEX link_video_id ON link (video_id);
ALTER TABLE link ADD CONSTRAINT link_video_whole
  CHECK (num_nulls(video_id, video_size, video_chunk_size, video_type) IN (0, 4));

-- A Link made from a video file has no address; every other one does.
ALTER TABLE link ALTER COLUMN address DROP NOT NULL;
ALTER TABLE link ADD CONSTRAINT link_address_or_video
  CHECK (address IS NOT NULL OR video_id IS NOT NULL);

-- The videos no Link names: one being uploaded (due once it must be over), or taken from its Link
-- (due at once). Written in the same transaction as the Link, so that no crash and no failing store
-- leaves gigabytes behind: each is deleted from the bucket once due, tried until it succeeds.
-- Server-only, hard-deleted.
CREATE TABLE unused_video (
  video_id UUID PRIMARY KEY,
  due_at   TIMESTAMPTZ NOT NULL
);

CREATE INDEX unused_video_due_at_idx ON unused_video (due_at);
