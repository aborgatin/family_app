-- Pin (spec #13 "Pin", ticket #214): a Member's «Закрепить на главной» of one List they see. Home
-- («Закреплённые») shows the Member's pinned Lists. Pulled only by its own Member.

-- Syncable (S1): id (client-generated, S3), version, updated_at, deleted. member_id is set by the
-- server from the pushing Member. Two devices pinning offline may both create a row for the same
-- List: either one pins it, and unpinning deletes every one of them. Deleting a List deletes its
-- Pins; making it Private keeps them (the other Member's client hides them until Shared again).
CREATE TABLE pin (
  id         UUID PRIMARY KEY,
  list_id    UUID NOT NULL REFERENCES list (id),
  member_id  UUID NOT NULL REFERENCES member (id),
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

-- Deleting a List deletes its Pins.
CREATE INDEX pin_list_id_idx ON pin (list_id);

CREATE TRIGGER pin_bump_version
  BEFORE INSERT OR UPDATE ON pin
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- Starting Pins: every Member has every Shared shopping list with no Child pinned, as Home showed
-- them before this release. Ids are made here, on the server. PinService.onMemberJoined repeats
-- this rule for a Member who joins by Invite later.
INSERT INTO pin (id, list_id, member_id)
SELECT gen_random_uuid(), list.id, member.id
FROM member
CROSS JOIN list
WHERE list.kind = 'SHOPPING'
  AND list.visibility = 'SHARED'
  AND list.child_id IS NULL
  AND NOT list.deleted
  AND NOT member.deleted;
