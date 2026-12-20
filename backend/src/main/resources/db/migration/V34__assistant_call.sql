-- The last call of each Assistant authorization to /mcp (spec #167 "Settings «Ассистенты»", ticket
-- #172): Settings shows an Assistant's last call over all its authorizations. Kept beside Spring's
-- table, which has no column for it; one row per authorization that has called, updated on every
-- call, gone with its authorization (a disconnect, a Password reset). Server-only: no sync columns.
CREATE TABLE assistant_call (
  authorization_id VARCHAR(100) NOT NULL PRIMARY KEY
    REFERENCES oauth2_authorization (id) ON DELETE CASCADE,
  called_at        TIMESTAMPTZ NOT NULL
);
