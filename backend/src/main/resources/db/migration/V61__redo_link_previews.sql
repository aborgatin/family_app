-- The Links saved before short titles take a title and a description by the rules of spec #279, once
-- (ticket #283). redo: the Link was there before this migration, so its page_title is the page's own,
-- whole or cut at 300 characters, and its texts are still to be made; which of them have their page
-- read again is decided in Java. The row goes in the transaction that writes the texts: made of
-- texts already made, they would lose the description.
ALTER TABLE pending_link_preview ADD COLUMN redo BOOLEAN NOT NULL DEFAULT FALSE;

-- One whose page is still to be read has nothing stored to redo: it stays as a new Link is, with all
-- its tries. Due since they were saved, the oldest first; new Links go before them.
INSERT INTO pending_link_preview (link_id, address, due_at, redo)
SELECT id, address, created_at, TRUE
FROM link
WHERE NOT deleted AND address IS NOT NULL
ON CONFLICT (link_id) DO UPDATE SET attempts = 0;
