-- Links «Ссылки» (spec #235, ticket #262): Folders, the Links in them, each Member's Pins of
-- Folders and the Folder each Member used last.

-- A Folder, as a List without a kind (V5, V42): Private or Shared, with an Owner set by the server
-- and an icon from the set in icon.IconSet (NULL: the default picture or colour). starting: the
-- Folder «Моё» the server made for its Owner, whatever it is called now.
-- Syncable (S1): the client generates the id (S3), the server a starting Folder's.
CREATE TABLE folder (
  id         UUID PRIMARY KEY,
  name       VARCHAR(100) NOT NULL,
  -- PRIVATE / SHARED, checked in Java (S7).
  visibility VARCHAR(16) NOT NULL,
  owner_id   UUID NOT NULL REFERENCES member (id),
  starting   BOOLEAN NOT NULL DEFAULT FALSE,
  icon       TEXT,
  icon_color TEXT,
  created_at TIMESTAMPTZ NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TRIGGER folder_bump_version
  BEFORE INSERT OR UPDATE ON folder
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- A Link: a web address (http or https, checked in Java) in a Folder, with an optional title and
-- note. creator_id and created_at are set by the server on creation. Syncable (S1).
CREATE TABLE link (
  id         UUID PRIMARY KEY,
  folder_id  UUID NOT NULL REFERENCES folder (id),
  creator_id UUID NOT NULL REFERENCES member (id),
  address    TEXT NOT NULL,
  title      TEXT,
  note       TEXT,
  created_at TIMESTAMPTZ NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

-- A Folder's Links go with it, and are pulled again when its Visibility changes.
CREATE INDEX link_folder_id_idx ON link (folder_id);

CREATE TRIGGER link_bump_version
  BEFORE INSERT OR UPDATE ON link
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- A Member's Pin of a Folder («Закреплённые» on «Ссылки», not on Home), as a List's Pin (V43):
-- pulled only by its own Member, gone with its Folder, kept while the Folder is Private. Syncable.
CREATE TABLE folder_pin (
  id         UUID PRIMARY KEY,
  folder_id  UUID NOT NULL REFERENCES folder (id),
  member_id  UUID NOT NULL REFERENCES member (id),
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX folder_pin_folder_id_idx ON folder_pin (folder_id);

CREATE TRIGGER folder_pin_bump_version
  BEFORE INSERT OR UPDATE ON folder_pin
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- The Folder each Member last saved a Link into themselves, one row per Member, written only by the
-- server when it creates the Link. Syncable, pulled only by its own Member; never deleted, also when
-- the Folder is gone.
CREATE TABLE last_folder (
  id         UUID PRIMARY KEY,
  member_id  UUID NOT NULL UNIQUE REFERENCES member (id),
  folder_id  UUID NOT NULL REFERENCES folder (id),
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TRIGGER last_folder_bump_version
  BEFORE INSERT OR UPDATE ON last_folder
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- The starting Folder of the Members already there. links.StartingFolders makes the same one for a
-- Member who registers later.
INSERT INTO folder (id, name, visibility, owner_id, starting, created_at)
SELECT gen_random_uuid(), 'Моё', 'PRIVATE', id, TRUE, now()
FROM member
WHERE NOT deleted;
