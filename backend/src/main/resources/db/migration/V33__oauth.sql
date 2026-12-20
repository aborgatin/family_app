-- Assistants connect through the app's own OAuth server (spec #167 "Auth", ADR-0012, ticket #171).
-- Spring Authorization Server 1.5's JDBC tables, from the schema files in its jar, with blob → text
-- and timestamp → timestamptz for PostgreSQL as their header says. Server-only tables: no sync
-- columns, rows hard-deleted (a disconnect or a Password reset deletes the authorizations).

-- Registered clients: open registration at /oauth2/register (one row per registration).
-- redirect_uris is wider than Spring's 1000: a client may register several.
CREATE TABLE oauth2_registered_client (
  id                            VARCHAR(100) NOT NULL PRIMARY KEY,
  client_id                     VARCHAR(100) NOT NULL UNIQUE,
  client_id_issued_at           TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP NOT NULL,
  client_secret                 VARCHAR(200) DEFAULT NULL,
  client_secret_expires_at      TIMESTAMPTZ DEFAULT NULL,
  client_name                   VARCHAR(200) NOT NULL,
  client_authentication_methods VARCHAR(1000) NOT NULL,
  authorization_grant_types     VARCHAR(1000) NOT NULL,
  redirect_uris                 VARCHAR(4000) DEFAULT NULL,
  post_logout_redirect_uris     VARCHAR(1000) DEFAULT NULL,
  scopes                        VARCHAR(1000) NOT NULL,
  client_settings               VARCHAR(2000) NOT NULL,
  token_settings                VARCHAR(2000) NOT NULL
);

-- The Assistant a registered client belongs to, decided by its redirect URIs at registration
-- (CLAUDE, CHATGPT; INSPECTOR only in the dev profile). Kept beside Spring's table, which has no
-- column for it.
CREATE TABLE assistant_client (
  registered_client_id VARCHAR(100) NOT NULL PRIMARY KEY
    REFERENCES oauth2_registered_client (id) ON DELETE CASCADE,
  assistant            VARCHAR(16) NOT NULL,
  -- A tool on the Member's own computer (a loopback redirect: Claude Code, Codex).
  loopback             BOOLEAN NOT NULL
);

-- One row per authorization: the code, then the access and refresh tokens, of one Member (the
-- principal name is the Member id) for one client. Tokens are opaque and looked up by value.
CREATE TABLE oauth2_authorization (
  id                            VARCHAR(100) NOT NULL PRIMARY KEY,
  registered_client_id          VARCHAR(100) NOT NULL,
  principal_name                VARCHAR(200) NOT NULL,
  authorization_grant_type      VARCHAR(100) NOT NULL,
  authorized_scopes             VARCHAR(1000) DEFAULT NULL,
  attributes                    TEXT DEFAULT NULL,
  state                         VARCHAR(500) DEFAULT NULL,
  authorization_code_value      TEXT DEFAULT NULL,
  authorization_code_issued_at  TIMESTAMPTZ DEFAULT NULL,
  authorization_code_expires_at TIMESTAMPTZ DEFAULT NULL,
  authorization_code_metadata   TEXT DEFAULT NULL,
  access_token_value            TEXT DEFAULT NULL,
  access_token_issued_at        TIMESTAMPTZ DEFAULT NULL,
  access_token_expires_at       TIMESTAMPTZ DEFAULT NULL,
  access_token_metadata         TEXT DEFAULT NULL,
  access_token_type             VARCHAR(100) DEFAULT NULL,
  access_token_scopes           VARCHAR(1000) DEFAULT NULL,
  oidc_id_token_value           TEXT DEFAULT NULL,
  oidc_id_token_issued_at       TIMESTAMPTZ DEFAULT NULL,
  oidc_id_token_expires_at      TIMESTAMPTZ DEFAULT NULL,
  oidc_id_token_metadata        TEXT DEFAULT NULL,
  refresh_token_value           TEXT DEFAULT NULL,
  refresh_token_issued_at       TIMESTAMPTZ DEFAULT NULL,
  refresh_token_expires_at      TIMESTAMPTZ DEFAULT NULL,
  refresh_token_metadata        TEXT DEFAULT NULL,
  user_code_value               TEXT DEFAULT NULL,
  user_code_issued_at           TIMESTAMPTZ DEFAULT NULL,
  user_code_expires_at          TIMESTAMPTZ DEFAULT NULL,
  user_code_metadata            TEXT DEFAULT NULL,
  device_code_value             TEXT DEFAULT NULL,
  device_code_issued_at         TIMESTAMPTZ DEFAULT NULL,
  device_code_expires_at        TIMESTAMPTZ DEFAULT NULL,
  device_code_metadata          TEXT DEFAULT NULL
);

CREATE INDEX oauth2_authorization_principal_name_idx ON oauth2_authorization (principal_name);
CREATE INDEX oauth2_authorization_state_idx ON oauth2_authorization (state);
CREATE INDEX oauth2_authorization_code_idx ON oauth2_authorization (authorization_code_value);
CREATE INDEX oauth2_authorization_access_token_idx ON oauth2_authorization (access_token_value);
CREATE INDEX oauth2_authorization_refresh_token_idx ON oauth2_authorization (refresh_token_value);

-- What a Member allowed a client (its scopes), so the same request isn't asked again.
CREATE TABLE oauth2_authorization_consent (
  registered_client_id VARCHAR(100) NOT NULL,
  principal_name       VARCHAR(200) NOT NULL,
  authorities          VARCHAR(1000) NOT NULL,
  PRIMARY KEY (registered_client_id, principal_name)
);
