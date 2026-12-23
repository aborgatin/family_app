# 0012 — Assistants connect through OAuth served by the app and write through the sync push

- **Status:** Accepted
- **Date:** 2026-12-20

## Context
R1.5 (spec #167) lets an Assistant (Claude, ChatGPT) act as a Member through an MCP server built
into the app. Two Members must stay apart, as in the app, and each connects their own Assistant
account. claude.ai and ChatGPT custom connectors sign in with OAuth: they register themselves
(Dynamic Client Registration) and expect metadata, PKCE and refresh tokens.

Alternatives considered:
- **A static bearer token per Member**: custom connectors for individual accounts don't take one,
  and a header shared by one Assistant account can't tell two Members apart.
- **An external identity provider** (Auth0, Keycloak): one more service to run and back up for two
  users, with the Members' passwords split from the app.
- **OAuth served by the app** (chosen).

For writing, MCP could call each module's services or repositories directly, or go through the
sync push the devices use.

## Decision
- The app is its own OAuth 2.1 server (Spring Authorization Server): authorization code with PKCE
  S256, opaque access tokens for 1 hour, refresh tokens for 90 days rotated on every use, RFC 9207
  `iss` and RFC 8707 audience. The Member signs in with their usual login on the app's own consent
  screen.
- Registration is open (our own RFC 7591 endpoint, since Spring Authorization Server's needs an
  initial access token), but only for redirect URIs from a fixed list: claude.ai, chatgpt.com and
  loopback. The Assistant a client belongs to is decided by that list (loopback by `client_name`),
  never by what the client says about itself. A new Assistant is one more line in the list.
- Scopes: `family`, `medical` (read Medical cards), `medical_write` (only with `medical`),
  `offline_access`. Medical permissions are given only on the consent screen; changing them means
  disconnecting and connecting again.
- Every MCP write goes through a public `sync.Writes` over the sync push, so validation, Visibility,
  Notifications, Reminders and live updates are the app's own. Only the bytes of a file, a
  Document's or a Recipe's cover's (#254), take the app's upload path.
- MCP never deletes, except `undo_import`: an Assistant undoing its own Assistant import within 7
  days, keeping records changed since.

## Consequences
- Disconnecting and Password reset take effect within a request, because tokens are checked
  against the database.
- The OAuth tables, the registered clients and the consent page are the app's to maintain; a
  security fix in Spring Authorization Server is an app release.
- Writes carry their origin (`via`) through operations, events and Batches, so Notifications can
  say «через Claude».
- Another MCP client (Gemini, a new ChatGPT redirect) needs a code change to the redirect list.

## Finding: filtering `tools/list` by scope (#171)
Spring AI 1.1.8 and its MCP Java SDK 0.18.3 (the line for Spring Boot 3.5) have no per-request
filter: the stateless server's `tools/list` handler returns every registered tool, and neither
Spring AI nor the SDK offers a hook between the request and that list. The SDK's `ToolFilter`
arrives in 2.2, which needs Spring AI 2 and Boot 4. So the app wraps the server's request handler
on its transport (`mcp.server.ScopedTransport`, a `@Primary` `McpStatelessServerTransport` around
Spring AI's): `tools/list` leaves out the tools the token's scopes don't allow, and `tools/call`
of such a tool answers `medical.scope_required` without running it. It reads the token from Spring
Security's context, which works because the stateless WebMVC transport runs the handler on the
request's thread. On the move to Boot 4, replace it with the SDK's own filter.
