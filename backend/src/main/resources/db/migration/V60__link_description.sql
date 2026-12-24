-- A Link's description (spec #279, ticket #281), split as its title is. page_description: what the
-- page or post says beyond its title, set only by the server with page_title; description: the
-- Members' own, which wins. Both NULL without one; a video from a phone has neither.
ALTER TABLE link ADD COLUMN page_description TEXT;
ALTER TABLE link ADD COLUMN description TEXT;
