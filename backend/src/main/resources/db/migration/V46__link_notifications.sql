-- Notifications about Links (spec #235, ticket #264): the pending Batches of Links added to a
-- Folder, and a Member's Mute of a Folder. As a List's (V17, V18, V36), in tables of their own.

-- A pending Batch of Links: those one Member added to one Folder, not yet sent as a Notification;
-- due as a List's Batch is. via: the Assistant any of them came through. Server-only, hard-deleted.
CREATE TABLE pending_link_batch (
  actor_id        UUID NOT NULL REFERENCES member (id),
  folder_id       UUID NOT NULL REFERENCES folder (id),
  first_change_at TIMESTAMPTZ NOT NULL,
  last_change_at  TIMESTAMPTZ NOT NULL,
  via             TEXT,
  PRIMARY KEY (actor_id, folder_id)
);

-- Its Links, in the order first added.
CREATE TABLE pending_link_batch_link (
  actor_id  UUID NOT NULL,
  folder_id UUID NOT NULL,
  link_id   UUID NOT NULL REFERENCES link (id),
  position  BIGINT GENERATED ALWAYS AS IDENTITY,
  PRIMARY KEY (actor_id, folder_id, link_id),
  FOREIGN KEY (actor_id, folder_id)
    REFERENCES pending_link_batch (actor_id, folder_id) ON DELETE CASCADE
);

-- A Member's «Без уведомлений» on one Shared Folder. Pulled only by its own Member. Syncable (S1):
-- the client generates the id (S3); member_id is the pushing Member. Two devices Muting offline may
-- both create a row for the same Folder: either one Mutes, and unmuting deletes every one of them.
CREATE TABLE folder_mute (
  id         UUID PRIMARY KEY,
  folder_id  UUID NOT NULL REFERENCES folder (id),
  member_id  UUID NOT NULL REFERENCES member (id),
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX folder_mute_folder_id_idx ON folder_mute (folder_id);

CREATE TRIGGER folder_mute_bump_version
  BEFORE INSERT OR UPDATE ON folder_mute
  FOR EACH ROW EXECUTE FUNCTION bump_version();
