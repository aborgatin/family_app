-- The Assistant actions log (spec #167 "Assistant actions log", ticket #174): one row per tool call
-- that wrote something, in the same transaction as its push; failed calls are not logged. The
-- summary is the Russian sentence the tool made («Добавил 12 товаров в «Mercadona», 2
-- пропустил»); target names what it changed (list:<id>, item:<id>, child:<id>…), url opens it.
-- Kept 180 days by the mcp module's daily prune. Server-only, read online through
-- GET /api/assistants/actions: no sync columns.
CREATE TABLE assistant_action (
  id        UUID         NOT NULL PRIMARY KEY,
  member_id UUID         NOT NULL REFERENCES member (id) ON DELETE CASCADE,
  assistant VARCHAR(20)  NOT NULL,
  at        TIMESTAMPTZ  NOT NULL,
  tool      VARCHAR(50)  NOT NULL,
  summary   TEXT         NOT NULL,
  target    VARCHAR(100) NOT NULL,
  url       TEXT         NOT NULL
);

CREATE INDEX assistant_action_member_at ON assistant_action (member_id, at DESC);
CREATE INDEX assistant_action_at ON assistant_action (at);
