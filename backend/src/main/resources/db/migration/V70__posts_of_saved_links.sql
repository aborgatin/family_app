-- The Links saved before Kept pages get theirs too, once and quietly (spec #305, ticket #318).
-- saved_at: when such a Link was saved, NULL for any other job. Jobs without it go first, then the
-- newest Link. It goes when a Member asks for the page: the job is as any other then.
ALTER TABLE pending_kept_page ADD COLUMN saved_at TIMESTAMPTZ;

-- Every Link with an address: which of them are of a known source is decided in Java, when its turn
-- comes. Due since they were saved. One whose Kept page a Member deleted is not kept again.
INSERT INTO pending_kept_page (link_id, address, due_at, saved_at)
SELECT id, address, created_at, created_at
FROM link
WHERE NOT deleted AND address IS NOT NULL AND page_state IS NULL
  AND NOT EXISTS (SELECT 1 FROM kept_page WHERE kept_page.link_id = link.id)
ON CONFLICT (link_id) DO NOTHING;

-- When the next of these may be begun, so that it is one a minute over a restart too: by the server,
-- and by the home downloader (for_home). No row: none was yet. Server-only.
CREATE TABLE saved_links_pace (
  for_home BOOLEAN PRIMARY KEY,
  next_at  TIMESTAMPTZ NOT NULL
);
