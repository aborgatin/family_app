-- Module choices (ticket #234): whether a Member's Home shows one Module («Разделы») and its place
-- there. Each is set only when the Member sets it: shown NULL, the Module's own default (a trial
-- Module is off, any other on); position NULL, after every Module that has one. So a Module moved
-- from trial to live shows for everyone who never chose, a Member who only reordered included.

-- Syncable (S1), pulled only by its own Member; member_id is set by the server from the pushing
-- Member. The id is the client's UUID v5 of the Module in the Member's id, so every device changes
-- a Module in one row. The Modules are the web app's (features/home/modules.ts): the server stores
-- any code, and the app ignores one it doesn't know. The app never deletes a row.
CREATE TABLE module_choice (
  id         UUID PRIMARY KEY,
  member_id  UUID NOT NULL REFERENCES member (id),
  module     TEXT NOT NULL,
  shown      BOOLEAN,
  position   DOUBLE PRECISION,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX module_choice_member_module_idx ON module_choice (member_id, module);

CREATE TRIGGER module_choice_bump_version
  BEFORE INSERT OR UPDATE ON module_choice
  FOR EACH ROW EXECUTE FUNCTION bump_version();
