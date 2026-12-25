-- The pictures of Kept pages (spec #305, ticket #310): objects in the Documents bucket, under
-- post-pictures/. A part in kept_page.parts may now have its media, in order: links.page.KeptMedia.

-- picture_ids: every picture the parts name, the covers of videos too, to find the page of one, and
-- the objects of a page that goes. Not synced.
ALTER TABLE kept_page ADD COLUMN picture_ids UUID[] NOT NULL DEFAULT '{}';

CREATE INDEX kept_page_picture_ids ON kept_page USING GIN (picture_ids) WHERE NOT deleted;

-- The pictures in the bucket that no Kept page names, as unused_video: being got, or taken from
-- theirs. Written with the page, so neither a crash nor a failing store leaves one behind. due_at:
-- when the object may be deleted. Server-only, hard-deleted.
CREATE TABLE unused_post_picture (
  picture_id UUID PRIMARY KEY,
  due_at     TIMESTAMPTZ NOT NULL
);

CREATE INDEX unused_post_picture_due_at_idx ON unused_post_picture (due_at);
