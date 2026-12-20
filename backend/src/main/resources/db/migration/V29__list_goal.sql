-- Goal lists (spec #151, ticket #158): a List may hold a Goal's steps («Задачи»), for good.
-- Nullable, no backfill: every existing List stays an ordinary one. The rules (TODO only, always
-- Private, owned by the Goal's Member, set on create only, no Repeat on its Items) are checked in
-- Java, like a Child list's.
ALTER TABLE list ADD COLUMN goal_id UUID REFERENCES goal (id);

-- Deleting a Goal soft-deletes its Goal list.
CREATE INDEX list_goal_id_idx ON list (goal_id) WHERE goal_id IS NOT NULL;
