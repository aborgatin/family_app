-- Ideas through an Assistant (spec #189 "MCP tools", ticket #197). via: the Assistant an Idea was
-- suggested through, or a comment written through («Claude», «ChatGPT»), as pending_batch.via
-- (#175); NULL when the Member wrote it on their own device. Set once, when the row is written.
-- issue_url: the Idea's issue link, any https:// URL, set by any Member (an Assistant writing the
-- spec); NULL until set.
ALTER TABLE idea ADD COLUMN via TEXT;
ALTER TABLE idea ADD COLUMN issue_url TEXT;
ALTER TABLE idea_comment ADD COLUMN via TEXT;
