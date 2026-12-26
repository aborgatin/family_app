# Backend: Assistants (MCP)

The `mcp` module (spec #167, ADR-0012; ticket #171): the app's own OAuth 2.1 server, through which
an Assistant (Claude, ChatGPT) connects as a Member, the stateless MCP server on `/mcp`, and the
Assistant actions log. It has no public API; nothing depends on it. It reads Medical cards through
`medical.MedicalCards` (#178) and writes them through `sync.Writes` (#179); Recipes it reads through
`recipes.Recipes` and gives covers through `recipes.RecipeCovers` (#254), Courses through
`lessons.Courses` (#340). The rest of the backend
(modules, errors, Flyway, testing): [`backend.md`](backend.md).

## Contents

Read this index, then only the sections for your area (`scripts/check-doc-index.sh` keeps it in
step with the headings).

- [Configuration](#configuration): the MCP server's settings in `application.yml`, MCP Inspector in
  `dev`
- [OAuth server](#oauth-server): `mcp.oauth`: metadata, client registration, consent, Settings
  connections
- [Security chains](#security-chains): the OAuth server's chain and the `/mcp` resource-server chain
- [MCP server and tools](#mcp-server-and-tools): `mcp.server`, by tool group:
  - [Tool errors, scopes, limits and writes](#tool-errors-scopes-limits-and-writes): for every tool:
    `Tools`, `ToolErrors`, `ToolArguments`, `NullArguments`, `ToolCallLimits` (`mcp.rate_limited`),
    `ScopedTransport`, `ToolScopes`, `AssistantWrites`, `Summaries`
  - [Family, List and Item tools](#family-list-and-item-tools): `whoami`, `get_family`,
    `list_lists`, `get_list`, `get_upcoming`, `search_items`, `create_list`, `add_items`,
    `update_item`, `set_child_field`; Goal lists
  - [Goals tools](#goals-tools): `get_goals_overview`, `get_month_review`, `check_in`, `rate_month`,
    `set_goal_value`, `save_review_answers`, `create_goal`, `update_goal`, `create_habit`,
    `update_habit`; `goals.disabled`
  - [Ideas tools](#ideas-tools): `list_ideas`, `get_idea`, `add_idea`, `comment_idea`,
    `set_idea_status`
  - [Links tools](#links-tools): `list_folders`, `get_folder`, `search_links`, `create_folder`,
    `add_links`, `update_link`
  - [Lessons tools](#lessons-tools): `list_courses`, `get_course`, `record_payment`,
    `change_lesson`, `add_lesson`
  - [Recipes tools](#recipes-tools): `list_recipes`, `get_recipe`, `create_recipe` (and its import),
    `update_recipe`, `add_recipe_to_shopping`
  - [Medical tools](#medical-tools): `get_medical_history`, `list_documents`, `get_document`,
    `create_illness`, `create_condition`, `log_dose`, `log_temperature`, `add_note`; `dryRun`,
    `importId` (`AssistantImports`)
  - [Uploads](#uploads): `start_upload`, `start_cover_upload`, the one-time `PUT` URL,
    `assistant_upload.gone`
  - [Undoing an import](#undoing-an-import): `undo_import` (`ImportUndo`), what it keeps,
    `assistant_import.not_found`, `assistant_import.expired`
- [Imports and actions log](#imports-and-actions-log): `mcp.imports`, `mcp.actions`, the daily prune
- [Testing](#testing): `mcp.Assistants`, `McpClients`, calling `/mcp` from a test

## Configuration

The MCP server's settings are fixed in `application.yml` under `spring.ai.mcp.server` (spec #167
"Transport"): `protocol: STATELESS` (endpoint `/mcp`, JSON answers, no sessions), the name
`family-app`, resources, prompts and completions off, and `instructions`, the server instructions
sent at initialize (the spec's text, shortened, and since #254, #265 and #340 parts on Recipes,
Links and Lessons; kept under 2 KB, past which Claude Code cuts them, as `McpServerTest` checks).
The profile `dev` (`scripts/dev.sh`) also lets MCP Inspector register ([OAuth
server](#oauth-server)).

## OAuth server

`mcp.oauth`, the OAuth server (Spring Authorization Server 1.5.8, the line for Boot 3.5):
- `AuthorizationServerConfig`: its `SecurityFilterChain` (Security chains, below) over Spring's
  endpoints (`/oauth2/authorize`, `/oauth2/token`, `/oauth2/revoke`,
  `/.well-known/oauth-authorization-server`) and the JDBC services. Spring's endpoints the app
  doesn't serve to Assistants (`/oauth2/device_authorization`, `/oauth2/device_verification`,
  `/oauth2/introspect`, `/oauth2/jwks`) answer `404` from a filter at the head of the chain
  (`UnservedEndpoints`: 1.5 has no switch for them; #182). What Spring lacks in 1.5 is added there:
  `iss` on every authorization response, success and error (RFC 9207; the metadata says
  `authorization_response_iss_parameter_supported`); a refresh-token generator and a client
  authentication for public clients (Spring issues none to a client without a secret, and every
  Assistant is one); the metadata's `scopes_supported` (`family`, `medical`, `medical_write`,
  `offline_access`; `Scopes`), `registration_endpoint`, `none` as the only method of the token and
  revocation endpoints (a public client revokes with its `client_id` alone), and only the code and
  refresh grants. The metadata keeps only the keys in `ADVERTISED_METADATA`: no device flow,
  introspection, `jwks_uri`, DPoP or mTLS entries (#182). The consent page is the web app's
  `/oauth/consent`. Authorize accepts a client's registered loopback redirect on any port, same
  scheme, host and path (RFC 8252 §7.3: Claude Code and Codex listen on a new port each run; Spring
  itself does this only for `127.0.0.1` and refuses `localhost`); every other redirect must match
  exactly.
- `Audience` (RFC 8707): an access token's audience is the `resource` of the token request, else
  of the authorization request, else the app's own `<issuer>/mcp`.
- `AssistantClients`: registered clients (`oauth2_registered_client`) with their Assistant
  (`assistant_client`). Every client is public, PKCE S256 only, asks for consent (once per client
  and scopes), and gets opaque access tokens for 1 hour and refresh tokens for 90 days, a new one
  on every use (the old one is then `invalid_grant`).
- `AnyScopeClients`, around the JDBC client repository: every registered client may ask for every
  scope in `Scopes.SUPPORTED`, whatever its stored row says, so a client registered before a
  scope existed (claude.ai before `medical`) can ask for it; the consent screen grants it.
- `ClientRegistrationController` (`POST /oauth2/register`, RFC 7591, open: Spring's own needs an
  initial access token): only redirect URIs of `RedirectTable`: claude.ai's callback;
  chatgpt.com's `connector_platform_oauth_redirect` and `connector/oauth/<id>`; loopback
  `http://localhost:<any port>/callback` and `127.0.0.1`, whose Assistant is the `client_name`'s
  («Claude» → Claude, «Codex» → ChatGPT, else `invalid_client_metadata`); MCP Inspector's
  `/oauth/callback` only in the profile `dev`. Others are `invalid_redirect_uri`.
  **Registration refuses `client_secret_basic`, `client_secret_post` and any
  `token_endpoint_auth_method` other than `none`** with `invalid_client_metadata`; left out, the
  client is registered as `none` all the same (#182). This is deliberate and breaks no
  Assistant: Claude, Claude Code, ChatGPT and Codex all register as `none`, and ChatGPT picks its
  method from the intersection with the metadata's `["none"]`. A client that can only send a
  secret can't connect, as the app issues none. Answers and errors are RFC 7591's JSON, not
  `{code, params}`. Every attempt's `client_name` and redirect URIs are logged (`Client
  registration: client_name="…"`). `RegistrationLimits` counts every attempt per client IP in
  memory, like `LoginLimits`: over the limit, `429` with `Retry-After`.
- `ProtectedResourceMetadataController`: RFC 9728 at `/.well-known/oauth-protected-resource` and
  `…/mcp`: `resource` `<issuer>/mcp`, the app as the authorization server, `scopes_supported`
  `family`, `medical` and `medical_write` (so an Assistant asks for all three and the Member
  decides on the consent screen).
- `OAuthRequestCache`, `OAuthContinueController` (`GET /api/assistants/oauth-continue`): the
  authorization request saved before login, handed to the web app once (`{url}`, a path on this
  origin), or `204`.
- `ConsentController` (`GET /api/assistants/clients/{clientId}`): the consent screen's
  `{assistant, loopback}`; an unknown client is `404 assistant_client.not_found`.
  The screen grants `medical` only with «Медкарты» «Чтение» on, and `medical_write` only with
  «Чтение» and «Запись» on (#179). `medical_write` counts only with `medical`
  (`Scopes.grantable`): the `/mcp` chain drops it from a token's authorities without `medical`, and
  Settings and `whoami` show no permission then (a consent customizer can't do this: SAS 1.5
  takes the authorization's scopes before the customizer runs); Spring asks for consent again
  when an authorization asks for a scope the stored consent lacks («other scopes than last
  time»), and a disconnect deletes the consent, so changing Medical permissions is disconnecting
  and connecting again (ADR-0012).
- `McpSecurityConfig`: the `/mcp` chain and its token check (Security chains, below). Every accepted
  token records the call on its authorization (`Connections.recordCall`, `assistant_call`) and
  carries its client's Assistant as the principal's `assistant` attribute, which
  `CallingAssistant.current()` reads (`code` `CLAUDE` for the log, `name` `Claude` for `via`).
- `Connections`, `ConnectionsController` (Settings «Ассистенты», #172, online only):
  `GET /api/assistants` is `{address, connections, hasActions}`: `address` is `<issuer>/mcp`,
  `hasActions` whether the Member's Assistant actions log has a row, `connections`
  the signed-in Member's own connected Assistants, `[{assistant, lastCall, medical}]` by Assistant
  code, `medical` `["read"]` when any of its authorizations has the `medical` scope (#178),
  `["read", "write"]` when one has both `medical` and `medical_write`, the write the `/mcp` chain
  honours (`Scopes.grantable`; #179), else `[]`.
  An Assistant is connected while one of its authorizations of the Member has an unexpired access
  or refresh token (by the `Clock`), so claude.ai and every Claude Code install are one `CLAUDE`;
  `lastCall` is the latest `assistant_call` over all of them (an instant, or `null` before the
  first call). `DELETE /api/assistants/connections/{assistant}` («Отключить», `204`, idempotent)
  is `ConnectionsEnd.disconnect`.
- `MemberAuthorizations`: stores an authorization's principal as just the Member id (Spring
  keeps the session's principal as JSON, and `family`'s type is internal).
- `ConnectionsEnd`: «Отключить» deletes the Member's authorizations and consents of every client of
  that Assistant (the next `/mcp` call is `401`, a refresh `invalid_grant`, and connecting again
  asks for consent again), and has `AssistantUploads.forgetUnused` delete the Member's upload URLs
  of that Assistant not used yet (#180: a PUT within their 10 minutes is `410`); other Assistants
  and the other Member keep theirs. On `family.PasswordResetCompleted`, published inside the reset's
  transaction, it deletes all the Member's authorizations, consents and unused upload URLs, so the
  reset and the revocation commit together. Logout revokes nothing. An authorization's
  `assistant_call` row goes with it (cascade).

## Security chains

The OAuth server's chain (`+1`) and `/mcp`'s (`+2`) run after `webapp`'s and before the API chain
([`backend.md`](backend.md#security-sessions-csrf), with the public endpoints Assistants call).

- **The OAuth server's chain** matches only Spring Authorization Server's endpoints. Authorize
  needs the Member's session from the app's login (both chains read the same `SecurityContext`
  from the session). Without one, it saves the `GET /oauth2/authorize` in its own request cache
  (`OAuthRequestCache`, a session attribute of its own) and redirects to `/login?continue=oauth`;
  the web app logs in, takes the saved request from `GET /api/assistants/oauth-continue` and loads
  it as a whole page, only on its own origin. The consent screen posts to `/oauth2/authorize`
  (Spring's chain ignores CSRF there; the session cookie is `SameSite=Lax`).
- **The `/mcp` chain** is a resource server: bearer token only, stateless, no CSRF, no request
  cache. A token is looked up in `oauth2_authorization` on every request (opaque, so a disconnect
  or a Password reset takes effect at once); it must be active, have this resource
  (`<issuer>/mcp`) in its audience, and its Member must still be there. Any failure, a missing
  token included, is `401` with `WWW-Authenticate: Bearer
  resource_metadata="<issuer>/.well-known/oauth-protected-resource"`, never a redirect. A valid
  token without `family` is `403` with `WWW-Authenticate: Bearer error="insufficient_scope",
  scope="family", resource_metadata="…"` (the MCP spec's scope challenge). The principal's name is
  the Member id, its authorities `SCOPE_<scope>`.

## MCP server and tools

`mcp.server`, the MCP server (Spring AI 1.1.8's stateless WebMVC server, MCP Java SDK 0.18.3).

### Tool errors, scopes, limits and writes

What holds for every tool:

- `Tools`: the tools as `SyncToolSpecification` beans, each result JSON text; an error
  (`ToolErrors`) is a result with `isError` and `{code, params, message}`: the app's code and params
  and a short Russian `message` for the Member. `ToolErrors` declares every code the MCP server
  answers itself. The message is the tool's own (`ToolErrors.MESSAGES`) where the Assistant needs
  more than the app says (which tool gives the right id, what to ask the Member) or for the MCP
  server's own codes; else the web app's (`WebErrorMessages`: the build copies `ru.errors.json`
  and the code → i18n key maps `errorMessages.ts` and `saveRejection.ts` from `web/` to
  `web-errors/`, as it copies the Child color palette; `{{name}}` filled from the params); else, for
  a code the web shows only generically or not at all, a general «Не получилось…».
- Arguments are read by `ToolArguments`: a missing or wrong one is `validation.failed` with the
  argument's name as the field.
- `NullArguments`: the SDK drops an argument sent as JSON `null` when it reads the call, so this
  filter reads a `POST /mcp` body first, keeps the names of the `tools/call` arguments that are
  `null` in a request attribute and hands the same bytes on; `ToolArguments` puts them back.
- `ToolCallLimits` (spec #167 "Limits"): 120 tool calls per Member per sliding minute, over all
  their Assistants, counted in memory like `RegistrationLimits`. `ScopedTransport` counts each
  `tools/call` (after the scope check); over the limit the call doesn't run and answers
  `mcp.rate_limited` with `params.retryAfterSeconds` and its message in `ToolErrors`. Like every
  tool error it is a tool error result (`isError`) in a JSON-RPC response over HTTP 200, not an
  HTTP 429: MCP clients show tool errors to the model, which can then wait and retry (the spec's
  "429" is the status the code would have in the app). Listing tools isn't counted.
- `ScopedTransport`, `ToolScopes`: `tools/list` and `tools/call` by the token's scopes (`whoami`
  needs `family`). Each tool's definition in `Tools` (`define(scope, effect, name, …)`) carries the
  scope it needs, in its `_meta` under `familyapp/scope`, and its MCP annotations by what it does
  (`Effect`: read, write, append, upload, delete); `ToolScopes` reads the scopes from the registered
  tools, and a tool without one fails the context at start. Spring AI 1.1 and SDK 0.18 list every
  tool to every caller, with no per-request filter (ADR-0012), so the server's request handler is
  wrapped on the transport (a `@Primary` `McpStatelessServerTransport` around Spring AI's
  `WebMvcStatelessServerTransport`; the Medical read tools need `medical`, the Medical write tools
  `medical_write`): `tools/list` leaves out what the token can't use, and a call to such a tool
  answers `medical.scope_required` (`params.scope`; the `/mcp` chain already requires `family`, so
  the missing scope is a Medical one) without running it. A tool reads its Member with
  `Members.current()`: the stateless server runs tools on the request's thread.
- The write tools (#174): each call is one `@Transactional` method that takes the `SyncLock` before
  it reads (so a retry running at the same time sees the first call's write), makes one
  `sync.Writes.push` as the Member `via` the calling Assistant, and, when it wrote something, one
  `AssistantActions.log` row in the same transaction; `AssistantWrites` does both for every tool
  (`push`, `log` with a `Target`). A rejection is the app's own code and params, and rolls the whole
  call back, so a failed call writes and logs nothing. New ids are random UUIDs. There is no delete
  but `undo_import`.
- `Summaries`: the log's Russian sentence of each write («Добавил 12 товаров в «Mercadona», 2
  пропустил», «Создал список «Дом»», «Отметил «Молоко» в «Mercadona»», «Записал «Размер
  обуви»: 31 — Маша»), the verb always masculine.

### Family, List and Item tools

- `whoami` (`Whoami`): the Member's name, `today` (the installation's day, `TZ`), the family's
  Members and Children by name (`family.members`, `family.children`), `goalsEnabled` and
  `medicalPermissions` (`["read"]` with the token's `medical` scope, `["read", "write"]` with
  `medical_write` too, else `[]`).
- The read tools (#173), all `family` scope, read-only, each reading its Member with
  `Members.current()` and seeing what they see: `get_family` (`FamilyRead`: `adults` from
  `Members.all`, `children` from `Children.overview` with `fields [{id, name, value}]` and `url`;
  `childFields [{id, name}]`, every Child field); `list_lists(kind?)`, `get_list(listId,
  includeDone?=false)`, `get_upcoming(days?=7)` and `search_items(text, kind?, includeDone?=true,
  limit?=30)` (`ListReads`, on `lists.Lists`). Kinds and Visibility are lower-case codes in and out
  (`shopping`, `todo`, `wish`; `private`, `shared`); dates `YYYY-MM-DD`, times `HH:mm`; an item has
  `description`, `dueDate`, `dueTime`, `assignee {id, name}`, `repeat`, `done {by, date, time}` (the
  done moment in the JVM's zone, `LocalMoment`, or `null` while open) and `url`. A Member in a read
  answer is `{id, name}` (`MemberNames`, shared with the Ideas tools). `list_lists` leaves Goal
  lists out, as Home does; `get_list` of a Shopping list answers `categories [{name, items}]` in its
  order, the Unnamed category as «Без категории», empty ones left out, other Lists `items`; another
  Member's Private List or Goal list is `list.not_found`, the app's own, and the Member's own Goal
  list is `goals.disabled` while their Goals switch is off (spec #167 story 22). `get_upcoming`
  answers `today`, `until` (today + days) and the open items due up to `until`, overdue ones marked
  `overdue`, each with `list {id, name}` and `goal` (the Goal's name on a Goal list, else `null`);
  Goal lists count in it and in `search_items` only while the Member's Goals switch is on
  (`GoalsSwitch`). Every list, item and Child has `url` (`AppUrls`: the web app's routes on the
  issuer's origin, `AssistantsIssuer`).
- The write tools (#174), `family` scope (`ListWrites`, `ChildFieldWrite`):
  - `create_list(kind, name, visibility?, childId?)`: a List the Member sees (Goal lists left
    out) of that kind and name, ignoring case, is answered with `existing: true` and nothing is
    written. Visibility defaults to `private`, but `shared` for a Wish list or a Child list (which
    the app keeps Shared).
  - `add_items(listId, items[1–50])`, each `{name, category?, description?, dueDate?, dueTime?,
    assigneeId?}`: names open in the List, or twice in the call (trimmed, ignoring case), are
    `skipped` (one open on a Shopping list becomes `typed`, so a Recipe's × leaves it, #256; no log
    row); `category` names a Category of a Shopping list ignoring case, an unknown one (or
    one on another kind) goes into `unknownCategories` and the Item into the Unnamed category.
    Answers `list`, `added [{id, name, url}]`, `skipped`, `unknownCategories`.
  - `update_item(itemId, done?, dueDate?, dueTime?, assigneeId?, description?)`: only the
    arguments the call carries go into the upsert, `null` too (it clears); Done on a Repeat item
    makes the next occurrence by the `item` table's own rule (ADR-0009). An unknown or deleted
    Item is `item.not_found` (an MCP-only code); one of a List the Member doesn't see
    `list.not_found`. Answers the item as
    `get_list` does.
  - **Goal lists** (#177): `add_items` and `update_item` also take the Member's own Goal lists
    (`lists.Lists.seenBy` holds only the Member's own; another Member's is `list.not_found`)
    while their Goals switch is on, else `goals.disabled`; neither tool sets a Repeat, so a Goal
    list's items never get one (ADR-0011). The log names a Goal list by its Goal. The list's id
    is the Goal's `listId` in `get_goals_overview`.
  - `set_child_field(childId, fieldId, value)`: a new `child_field_value` entry, unless the value
    (trimmed) is the latest one, which answers `unchanged: true` and writes nothing. `get_family`
    gives each field value's `id` and every field as `childFields [{id, name}]`.

### Goals tools

- The Goals reads (`GoalReads`, #176, on `goals.GoalsOverview`), `family` scope, read-only:
  `get_goals_overview(year?=current)` and `get_month_review(month?)`: Goal statuses, Progress
  kinds and Habit periods as lower-case codes (`active`, `from_habit`, `week`: `GoalStatus`,
  `ProgressKind`, `HabitPeriod`, the `goals` module's public enums, by their `code()`, as
  `list_lists` gives `kind`), `year` left out is this year by the installation's
  day (`GoalsOverview` picks it), a Number Goal's progress with `start` and `unit` too, percentages
  and the `yearMarker` to one decimal, `pace` `ahead` (at or past the Year marker) or `behind`, a
  Life area as `{id, name}` (`null` for «Без сферы»), every Goal, step and review with its `url`
  (`/goals/<id>`, `/goals/reviews/<YYYY-MM>`); a rating has `value`, `previous` and `change`. While
  the Member's Goals switch is off both answer `goals.disabled`, whose message is in `ToolErrors`,
  before their arguments are checked, as every Goals tool does: `McpGoalsSwitchFirstTest` calls
  each tool whose description says «goals.disabled while «Цели и сферы» is off» with no and with
  wrong arguments.
- The Goals writes (#177, #203; `GoalWrites`, on `goals.GoalsOverview` and `goals.GoalRowIds`),
  `family` scope: each is `goals.disabled` while the Member's Goals switch is off, before its
  arguments are checked. In and out, statuses, Progress kinds and periods are the lower-case codes
  the reads give (the tool schemas list them so); any case is taken. Goals and Habits are created
  and changed (#203 reversed spec #167's Q4) through the same sync rules as the app's writes; Life
  areas never (their ids come from `get_goals_overview`), and nothing is deleted.
  - `check_in(habitId, day?=today)`: an upsert of `check_in` with the name-based id of the
    Habit and day, the phone's own, so both are one row and checking in a day the phone
    unchecked restores it. A day already checked in writes and logs nothing and answers
    `alreadyCheckedIn: true`; a day after tomorrow is the table's `check_in.day_out_of_range`.
    Answers `checkIn {id, day}` and the Habit as `get_goals_overview` gives it, with `url`.
  - `rate_month(month, ratings[{lifeAreaId, value}])`: the month is the table's rule
    (`ReviewableMonth`: the month just ended or the current one, with a day's leeway, else
    `area_rating.month_out_of_range`), not a stricter one in the tool; one `area_rating` upsert
    per Life area named, with the name-based id; a Life area not the Member's is
    `goals.not_found`, a value outside 1–10 the table's `area_rating.value_out_of_range`. Answers
    the month as `get_month_review`.
  - `set_goal_value(goalId, current)`: an upsert of the Goal's `current` alone; a Goal whose
    Progress kind isn't Number is `goal.not_number` (409, `params.goalId`, an MCP-only code
    with its message in `ToolErrors`). Answers the Goal as `get_goals_overview` does.
  - `save_review_answers(month, worked?, didnt?, focus?)`: the same months, by the table; an
    upsert of `monthly_review` with the name-based id of the Member and month and only the answers
    the call carries (`null` clears). Answers the month as `get_month_review`.
  - `create_goal(year, name, why?, lifeAreaId?, progressKind, start?, target?, unit?, habitId?)`
    (#203): the Goal (ACTIVE, new random id) and its Goal list (`TODO`, `PRIVATE`, named
    «Задачи» as the web's `goalListWrite`, `goalId`) in **one** `sync.Writes` push, as the web's
    `upsertRows([newGoalWrite, goalListWrite])`, so a Goal never exists without its list.
    `number` needs `start` and `target` (`current` starts at `start`, `unit` optional);
    `from_habit` needs `target` and `habitId` (left out: the table's `goal.habit_required`);
    `by_tasks` and `none` take neither; an argument the kind doesn't take (`unit` on a
    `from_habit` Goal, `start` on a `by_tasks` one) is `validation.failed` with `value.invalid`
    on that argument, rather than dropped, and the tool's description says so. The year,
    `target` ≠ `start`, the Habit and the Life area are the table's rules
    (`goal.year_out_of_range`, `goal.target_equals_start`, `goal.habit_required`,
    `goals.not_found`). A Goal of that year with the same name (trimmed, ignoring case,
    `Names.same`) answers `existing: true` and writes nothing. No limit of its own (the
    tool-call limit applies). Answers `{existing, goal}`, the Goal as `get_goals_overview` gives
    it, with `listId` (for `add_items`: `create_goal` adds no steps) and `url`.
  - `update_goal(goalId, name?, why?, lifeAreaId?, status?, start?, target?, unit?)` (#203): an
    upsert of only the arguments carried; `null` clears `why`, `unit` and `lifeAreaId` («Без
    сферы»). Becoming ACHIEVED sends `achievedOn` = `InstallationDay.today`, as the web sends its
    day; leaving ACHIEVED the table clears it. `start`, `target`, `unit` on a Goal that isn't
    Number is `goal.not_number`. There is no `progressKind` or `year` argument: the Progress
    kind stays immutable, and moving a Goal to another year stays «Перенести».
  - `create_habit(name, period, timesPerPeriod, lifeAreaId?)` (#203): created today
    (`createdOn`), not stopped, `stoppedPeriods` `[]`, as `useHabits.create`; times per period
    by the table (`habit.target_out_of_range`). A Habit of the Member with the same name
    (trimmed, ignoring case) answers `existing: true`. Answers `{existing, habit}`.
  - `update_habit(habitId, name?, lifeAreaId?, stopped?)` (#203): `stopped: true` opens a
    stopped period today, `false` closes the open one today, as the web's «Остановить» and
    «Возобновить» (it reads them from `GoalsOverview.HabitSummary.stoppedPeriods`); the same
    state again writes nothing. Period and times per period change only in the app.
  - `ToolErrors` has its own message for `check_in.day_out_of_range` («Отметить привычку
    можно не позже завтрашнего дня.», as `CheckInService` takes tomorrow too);
    `area_rating.month_out_of_range` gets the web app's.
  - Log targets `habit:<id>`, `goal:<id>`, `month:<YYYY-MM>`; the summaries «Отметил «Бег» за
    10 декабря», «Оценил декабрь: Спорт 8, Деньги 5», «Записал «Вес»: 84,5 кг», «Записал
    итоги декабря», «Создал цель «80 силовых» (2027) и её список задач», «Изменил цель «Вес»»,
    «Отметил цель «Марафон» достигнутой», «Создал привычку «Зал», 2 раза в неделю», «Изменил
    привычку «Зал»», «Остановил привычку «Anki»», «Возобновил привычку «Anki»».

### Ideas tools

- The Ideas tools (#197, spec #189 "MCP tools"; `IdeaReads` on `ideas.Ideas`, `IdeaWrites`),
  `family` scope, so on every connection. Snake-case arguments as the spec names them
  (`ask_author`, `issue_url`). An Idea answers `{id, title, details, author {id, name}, via,
  created, status, issueUrl, awaitingAnswer, lastActivity, discussion, url}`, a comment
  `{writer {id, name}, via, date, time, text, question, declines}`; statuses are their wire
  names (`in_progress`, the schema's `enum` from `IdeaStatus`), moments `{date, time}`
  (`created`, `lastActivity`; flat on a comment) in the JVM's zone as `get_list`'s Done
  (`LocalMoment`), `url` `/ideas/<id>`; a removed Member's name is `null` (`MemberNames`). The
  writes read the Idea as `Ideas.IdeaView` (`IdeaReads.view`) and build the answer map only to
  return it. An unknown or deleted Idea is
  `idea.not_found` (404, `params.id`, an MCP-only code with its message in `ToolErrors`).
  - `list_ideas(status?)` (read): `ideas [{id, title, author, status, awaitingAnswer,
    lastActivity, url}]` of that status, else every one not `done` or `declined`, newest
    activity first. `get_idea(id)` (read): the Idea with its whole Discussion, oldest first.
  - `add_idea(title, details?)` (append: each call adds one): an `idea` upsert with a random
    id, `authorId` the Member, `status` `new`; the table's rules (`idea.title_blank`,
    `idea.too_long`). Log «Добавил идею «Подарки»».
  - `comment_idea(id, text, ask_author?=false)` (append): an `idea_comment` upsert; the author
    asking is the table's `idea.question_from_author`, whose message in `ToolErrors` tells the
    Assistant to write a plain comment. Log «Написал в идею «Подарки»», «Спросил автора идеи
    «Подарки»».
  - `set_idea_status(id, status?, issue_url?, reason?)` (write): neither `status` nor
    `issue_url` is `validation.failed` (`status` `required`); `reason` is `required` with
    `declined` and `value.invalid` without it. A move is an `idea` upsert of `status`, a link
    one of `issueUrl` (in the same upsert with a move), `declined` an `idea_comment` with
    `declines: true` and the reason as its text, as the app declines. What the Idea already
    has (its status, its link) writes and logs nothing, so a retry is safe. Log «Перевёл идею
    «Подарки» в «Обсуждаем»», «Отказался от идеи «Подарки»», «Добавил ссылку на issue к идее
    «Подарки»», a move with a link «…, добавил ссылку на issue».
  - Each write answers the Idea as `get_idea`; log target `idea:<id>`. Tested by
    `mcp.McpIdeasToolsTest` (as two Members, with the `FakePushGateway`).

### Links tools

- The Links tools (#265, spec #235; `LinkReads` on `links.Links`, `LinkWrites`), `family` scope,
  so on every connection, also while the Member has «Ссылки» off (that hides only its tile).
  A Folder answers `{id, name, visibility, pinned, links, url}` (`links`: how many), a Link
  `{id, title, description, note, address, creator {id, name}, added {date, time}, url}` without
  the keys of `title`, `description`, `note` and `address` it doesn't have (a video saved from a
  phone has no address, #267); `title` and `description` (#281) are those shown, the page's (#263)
  without one of the Member's. URLs: `/links/folders/<id>`, `/links/<id>`. A Folder the Member
  doesn't see is `folder.not_found`, a Link `link.not_found` (404, `params.linkId`); both messages
  are in `ToolErrors`.
  - `list_folders()`: `folders` in the order of «Ссылки». `get_folder(folderId)`: `folder` and
    all its `links`, newest first. `search_links(text, limit?=30)`: `links` by title,
    description, note and address, and by the Kept page's author and text, which it doesn't give
    (#316), newest first, each with `folder {id, name}`.
  - `create_folder(name, visibility?=private)`: a Folder the Member sees with that name
    (`Names.same`), whatever its Visibility, answers `existing: true` and nothing is written.
  - `add_links(folderId, links[1–50])`, each `{address, title?, note?}` (the description comes
    from the page): an address already in the Folder, or twice in the call, is skipped, compared
    trimmed but with its letter case. Answers `folder`, `added` and `skipped`, both `[{id,
    address, url}]` (a skipped one with the id of the Link that is there). A bad address is the
    table's `link.address_invalid` with `params.address`, a missing one or a text over its limit
    `validation.failed` on `links[2].address`; nothing is written then. The Member's last used
    Folder stays as it is.
  - `update_link(linkId, title?, description?, note?, folderId?)`: only the fields carried, `null`
    clears a text (the page's title or description then shows again, #282), another `folderId`
    moves it by the table's rules (`link.creator_only_to_private`). The address is fixed (#280):
    not offered, and another one from an Assistant that still sends it is the table's
    `link.address_immutable`. What the Link already shows, its page's title and description
    included, is left out of the write, so a call that changes nothing writes and logs nothing.
    Answers `link` with its `folder`.
  - Log targets `folder:<id>` (`create_folder`, `add_links`) and `link:<id>`; the summaries
    «Создал папку «Кино»», «Добавил 12 ссылок в «Кино», 2 пропустил», «Добавил ссылку «Дюна» в
    «Кино»», «Изменил ссылку «Дюна»», «Перенёс ссылку «Дюна» в «Кино»», «Изменил ссылку «Дюна» и
    перенёс в «Кино»», a Link named as its row was before the change (`SavedLink.shownName`).
    Tested by `mcp.McpLinksToolsTest`.

### Lessons tools

- The Lessons tools (#340, spec #330; `LessonReads` on `lessons.Courses`, `LessonWrites`),
  `family` scope: the Children's Courses and the Member's own. The other Member's own Course is
  `lessons.not_found` (404, `params.courseId`), as one that isn't there; its message is in
  `ToolErrors`. No tool creates, edits, finishes or deletes a Course, sets a Break, or corrects or
  deletes a Payment. A Course answers `{id, name, person {kind, id, name}, finished, left,
  paymentDue, package {lessons, sum, currency}, nextLessons, url}` (`kind`: `child`, or `me` for
  the Member's own; `finished` only once it is; `sum` and `currency` only when there is a sum), a
  Lesson `{id, day, movedFrom, added, cancelled, stillCounts}` without what it doesn't have. A
  Lesson's `id` is that of its `lesson_change`, stored or not (`Lesson.changeId`), so it stays the
  same wherever the Lesson is moved (but see `change_lesson`). URL: `/lessons/<id>`.
  - `list_courses()`: `courses` by name, `finishedCourses` apart. `get_course(courseId,
    historyLimit?=30)`: `course`, `history` (past Lessons and Payments, each with its `kind`,
    newest first, a Lesson above a Payment of its day; a Payment has `recordedBy {id, name}` and
    `via`) and `moreHistory`.
  - `record_payment(courseId, lessons?, sum?, currency?, day?=today)`: `lessons` left out is the
    Package's; so is `sum`, but only for the Package's number of Lessons (`null`: none);
    `currency` goes only with `sum`. A Payment of the same day, number and sum already there,
    whoever recorded it, answers `existing: true` and nothing is written, so a call repeated after
    a lost answer records it once. Answers `payment`, `existing` and `course`.
  - `change_lesson(courseId, lessonId, action, day?, stillCounts?)`: `cancel` (on the day it is
    on; `stillCounts` only here), `move` to `day`, `restore` to its day in the schedule, not
    cancelled (an added one stays on its day, and so does one moved from a day that has no
    Lesson any more, `CourseOverview.hasScheduledLesson`: put back there it would be gone, #330).
    Such a one moved again stays a move where the rule counts it (`keepsMove`); on a day where the
    rule would drop it, its own one too, it becomes an added one with a new id: its change is put
    back on the scheduled day, where the rule ignores it. Only a
    Lesson of `nextLessons` or of the history, as in the app; else `lessons.lesson_not_found`.
    Restoring is no delete, unlike the app's (ADR-0012): an upsert of the scheduled day, which the
    rule reads as an ordinary Lesson. What the Lesson already is writes and logs nothing. Answers
    `course`.
  - `add_lesson(courseId, day)`: one added on that day already and not cancelled answers
    `existing: true`. A finished Course is `lessons.course_finished` (409, `params.courseId`), as
    the app has no «Добавить урок» there. Answers `lesson`, `existing` and `course`.
  - The push gives days a leeway for a device in another time zone; the tools have the app's own
    limits instead (`CourseOverview.takesLessonOn`, `takesPaymentOn`): a Payment's day up to
    today, a Lesson's up to a year ahead, or to a finished Course's last day.
  - Log target `course:<id>`: «Записал оплату «Плавание»: 8 уроков — Маша», «Отменил урок
    «Плавание» 29 декабря — Маша» («…29 декабря, списав его — Маша» when it still counts),
    «Перенёс урок «Плавание» с 25 декабря на 29 декабря — Маша», «Вернул урок «Плавание» 25
    декабря — Маша», «Добавил урок «Плавание» 30 декабря — Маша»; no name for the Member's own.
    Tested by `mcp.McpLessonsToolsTest`.

### Recipes tools

- The Recipes tools (#254, spec #218; `RecipeReads` on `recipes.Recipes`, `RecipeWrites`),
  `family` scope, whatever the Member's Home shows (Recipes are a Trial Module there). A Recipe
  answers `{id, name, favourite, minutes, servings, ingredients [{name, amount, unit, remark}],
  steps [text], source, note, makeAhead, kcal, protein, hasCover, created {date, time}, url}`,
  `url` `/recipes/<id>`. The tools describe kcal and protein as estimates per serving, and an
  Ingredient's name as you would buy it; the limits in their schemas are `RecipeFields`'. An
  unknown or deleted Recipe is `recipe.not_found`, with its own message in `ToolErrors`.
  - `list_recipes(tab?, search?, quick?, makeAhead?)` (read): newest first, without `ingredients`,
    `steps` and `note`; `tab` `saved` or `favourites`, else both; search and the filters by the
    web's rules (`recipeSearch.ts`; both run `shared/cases/recipeSearch.json`).
    `get_recipe(recipeId)` (read): the whole Recipe.
  - `create_recipe(name, …, importId?, dryRun?)` (append): in «Сохранённые» always, there is no
    `favourite`. Answers `{dryRun, importId, existing, deleted, recipe}`. A dry run is the same
    push rolled back, and answers the Recipe with no `id` or `url`. Log «Добавил рецепт «Борщ»».
  - In an import (`importId`), a Recipe the same import created with the same name (trimmed,
    ignoring case) and source is answered with `existing: true` and nothing is written, so an
    import that stopped halfway can be run again. It compares with what the import created
    (`AssistantImports.CreatedAs`), not with the Recipe now: one a Member renamed since is
    answered as it is now, one deleted since with `deleted: true` and `recipe` `null`, and is not
    created again. `undo_import` forgets what it deleted and what was deleted before it, so a run
    after it creates those again. The import is one row, «Импорт:
    12 рецептов», which opens `/recipes`.
  - `update_recipe(recipeId, …, favourite?)` (write): only the fields the call carries, `null`
    clears; `ingredients` and `steps` each as a whole, with new entry ids. Answers as
    `get_recipe`. Log «Изменил рецепт «Борщ»»; only `favourite`: «Перенёс рецепт «Борщ» в
    «Избранные»», «Вернул рецепт «Борщ» в «Сохранённые»», or no row when it is there already.
  - `add_recipe_to_shopping(recipeId, listId, names?, dryRun?)` (write, #256): «В покупки», by the
    sheet's rules (`lists.ShoppingLists`). Takes each name of the Recipe that is not usually at
    home; `names` (one or more) takes exactly those of the Recipe's instead and teaches «Обычно
    есть дома» nothing. An open Item is only linked, a bought one opened again, and each lands in
    the Category its name last had there. Answers `{dryRun, recipe, list, added [{id, name,
    category, url}], alreadyOpen, usuallyAtHome, notInRecipe}`; a dry run writes nothing and has
    no `id` or `url`. A List that is no Shopping list is `validation.failed`. A second call finds
    all of it there, and writes and logs nothing. Log «Добавил 2 товара рецепта «Борщ» в
    «Супермаркет», 1 пропустил», or «Отметил, что товары в «Супермаркет» нужны и для рецепта
    «Борщ»»; target the List. The other Member's Notification is the one of `add_items`. Tested by
    `mcp.McpRecipeToShoppingTest`.
  - `start_cover_upload` is under Uploads, below; log target `recipe:<id>`. Tested by
    `mcp.McpRecipesToolsTest`, `McpRecipeCoverUploadTest` and `McpRecipeImportTest`.

### Medical tools

- The Medical read tools (#178), scope `medical`, read-only (`MedicalReads`, on
  `medical.MedicalCards`): `person` is `"me"` or a Child's id (`ToolArguments.person`; another
  Member's id is `medical.not_found`, the app's own). `get_medical_history(person)`: `illnesses`
  and `conditions` `[{id, name, description, ended, events, url}]`, an event `{id, kind, date,
  time}` plus what it has of `medicine {id, name}`, `amount`, `temperature`, `title`,
  `description`, `documentId`; `medicines [{id, name}]`; the card's `url`.
  `list_documents(person)`: `documents [{id, title, date, description, type, size, event, url}]`,
  `event` `{id, kind, date, illness {id, name}}` or `null`. URLs: `/medical…` for the Member's own
  card, `/children/<id>/medical…` for a Child's (`AppUrls`).
- `get_document(documentId, pages?)`, a Medical read tool too
  (`DocumentContents`, a `contentTool` in `Tools`; every result's and error's JSON goes through
  `JsonText`) answers several contents: first the Document's JSON with `content`
  (`image`, `pages` or `none`), then a JPEG or PNG photo as an MCP image (as stored, or scaled to
  1500 px on its long edge as a JPEG when larger); a PDF (PDFBox) page by page, a page with at
  least 20 letters or digits of text layer as its text («Page N:»), any other (a scan) rendered to
  1500 px on its long edge as a JPEG image, two renders at a time over the server. A call gives
  the pages of `pages` (distinct page numbers, else all of them) up to two caps: at most 100,000
  characters of text (`MAX_TEXT`; a page that would pass it is left out, a single page over it
  alone is cut, `cut: true`) and at most 10 scans (`MAX_PAGES`; later scans are left out). The
  JSON has `pageCount`, `pages [{page, as}]` shown, `truncated`, and when truncated `notShown`
  (the page numbers left out, to ask for with `pages`) and a `note`. So a text PDF comes whole in
  one call however many pages it has, and only scans are paged.
  A page past the end is `validation.failed` with `params.pageCount`; a PDF that doesn't open is
  `document.unreadable`. A HEIC photo has no content (`content` `none` and a note): neither
  `ImageIO` nor the Assistants read it. What the Assistants take (#178, as far as
  their docs say): Claude reads MCP image content (JPEG, PNG, GIF, WebP; up to 10 MB, downscaled
  above 1568 px, so 1500 px), and Claude Code shows it inline; OpenAI's Apps SDK docs name only
  text and "other MCP content", and developers report ChatGPT dropping image blocks, so a scan may
  reach ChatGPT as nothing but the JSON (unverified until the manual check).
- The Medical write tools (#179), scope `medical_write` (`MedicalWrites`, on `medical.MedicalCards`
  for the reads and `sync.Writes` for the writes, `AssistantWrites` as the list tools do; each call
  `@Transactional`, the `SyncLock` taken before it reads). `person` and `medical.not_found` as the
  read tools; an `illnessId` must be on that card (else `medical.not_found`: the sync alone would
  take an Illness on any card the Member sees, so the tool checks it). `create_illness(person, name,
  ended?)`, `create_condition(person, name, description?)`; `log_dose(person, medicineId |
  medicineName, amount, at, temperature?, illnessId?)`: `medicineName` names the one Medicine of the
  Family's list (not deleted) whose name contains it, ignoring case; none or several, or an unknown
  `medicineId`, is `medical.medicine_not_found` with `params.medicines`; a Medicine is never
  created; `log_temperature(person, value, at, illnessId?)`; `add_note(illnessOrConditionId, date,
  time?, text, description?)` (`text` is the Note event's title; its card is the Illness's,
  `MedicalCards.illness`). `at` is `YYYY-MM-DD` or `YYYY-MM-DDTHH:mm`. Without `illnessId` a dose or
  Temperature joins the not-Ended Illness with the latest event when that is at or after now − 48 h
  (the web's `illnessToJoin`, now in the installation's zone by `InstallationTime.now`, an untimed
  event at 00:00), else starts one named «Болезнь 19 декабря 2026» after the event's day
  (`Summaries.newIllnessName`, the web's `medical.newIllnessName`). Every one takes `importId?` and
  `dryRun?`:
  - `dryRun`: the same checks and the same push, then the transaction is marked rollback-only
    (`TransactionAspectSupport`): the answer is what would be created (`dryRun: true`, the
    Illness with `new`), and nothing is written, logged or notified. Advisory: the server doesn't
    check the Member confirmed.
  - `importId` (the Assistant's own text, up to 64 characters): an Assistant import. `illnessId`
    is required for a dose or Temperature (the 48-hour rule doesn't apply); the push is quiet
    (`Writes.pushQuietly`: no Notifications); each record is recorded in
    `assistant_import_record` (`AssistantImports.record`: Member, Assistant code, `importId` (the
    three an `ImportKey`), table, id, kind, created at, a Recipe's name and source then, for the
    undo of #180), and the import is one log row (`AssistantActions.logImport`, target
    `import:<importId>`), its summary remade from `AssistantImports.counts` on every write: «Импорт:
    1 наблюдение, 23 заметки». The kinds are `MedicalRecordKind`'s codes (`illness`, `condition`,
    `medicine_dose`, `temperature`, `note`), which also name the `kind` of the answers.
  - Outside an import the push is an ordinary one: a Child's dose now sends the dose
    Notification with `via`, and one dated more than a day back sends none, by the dose
    Notification's own rule (as from a device).
  - Answers `{dryRun, importId, illness {id, name, new} (create: {id, kind, name, description,
    ended}), event {id, kind, date, time, …} (not for create), url}`. Each write outside an import
    is a log row: «Создал болезнь «Отит» — Маша», «Создал наблюдение «Зрение»» (the Member's own
    card names no one), «Записал приём «Нурофен»: 5 мл — Маша», «Записал температуру 38,5 °C —
    Маша», «Добавил заметку «…» в «Отит» — Маша»; targets `illness:<id>`,
    `illness_event:<id>`. The tools are annotated not idempotent: a retry adds another record.
  - `add_note`'s `documentId?` (#180): the same push puts that Document (an upload's) on the new
    Note event, dated like it (`illnessEventId` and `date`: the sync's put-on-once rule, so a
    Document on another card is `medical.not_found`, on another event `validation.failed`); the
    answer's `event` has `documentId`. In an import, the Document's recorded Version moves on
    with this write (`AssistantImports.rerecord`), so it doesn't count as changed since.

### Uploads

- **Uploads** (#180, spec #167 "Upload in two steps"; `AssistantUploads`, `UploadController`):
  `start_upload(person, fileName, mimeType, size, importId?)`, scope `medical_write`: a card the
  Member sees, `mimeType` one of `application/pdf`, `image/jpeg`, `image/png` (else
  `document.unsupported_type`, `params.mimeType`), `size` 1 to 20 MB (else `document.too_large`,
  `params.maxSize`); answers `{uploadUrl, method: "PUT", expiresAt, maxSize, importId}`. The URL is
  `<issuer>/api/assistants/uploads/<token>`, a random 32-byte token (base64url) of which only the
  SHA-256 is kept in `assistant_upload` with the Member, the Assistant's code, the card, the file's
  name, type and declared size and the `importId`; valid 10 minutes by the `Clock` (the module's
  daily job deletes expired rows, `McpPruneSchedule`). `PUT` (only:
  any other method is `405`; no session, no CSRF token) uses the URL up first, in its own
  transaction (`UPDATE … WHERE used_at IS NULL AND expires_at > now`), whatever comes of the
  upload: a used, expired or unknown one is `410 assistant_upload.gone`, and so is one ended by a
  disconnect or a Password reset (`ConnectionsEnd`). A PUT that fails (too large, another type)
  has used its URL up all the same: the Assistant calls `start_upload` again for a new one, as the
  tool's description says. It then reads at most the
  declared size (one byte more is `413 document.too_large`) and stores the file through
  `medical.DocumentUploads` (the type by its signature, PDF, JPEG or PNG only, else `415
  document.unsupported_type`), titled after the file's name without its extension and dated
  today (the installation's day), on no Illness event; answers `201 {documentId, title, url}`.
  In an import the Document is one of its records (`document`, counted «…, 23 документа» in the
  import's row), else a log row of its own («Загрузил документ «Анализ крови» — Маша», target
  `document:<id>`), both written after the upload in a second transaction. Nothing logs the
  path (`McpUploadTest`; Caddy's error log redacts it, deployment.md).
  - **Covers** (#254): `start_cover_upload(recipeId, mimeType, size, importId?)`, scope `family`,
    makes the same kind of URL, bound to the Recipe (`assistant_upload.recipe_id`, no file name).
    JPEG or PNG (else `recipe.cover_unsupported_type`), at most 20 MB (else
    `recipe.cover_too_large`), a Recipe that is there (`recipe.not_found`, at the PUT too). The PUT
    hands the bytes to `recipes.RecipeCovers.set`, the app's own upload, and answers `201 {recipeId,
    coverId, url}`; the log is written in the transaction that gives the Recipe its cover. Outside
    an import: «Загрузил фото рецепта «Борщ»». In one (`importId`; the Recipe must be one that
    import made, else `validation.failed` on `importId`), the import's row stays the only one, and
    the Recipe's recorded Version moves on with the cover, but only when it was still as the import
    left it (`AssistantImports.moveOn`), so a change made before the cover came isn't lost sight of.

### Undoing an import

- **`undo_import(importId)`** (#180, #254; `ImportUndo`), scope `family`, the only delete in MCP
  (`McpHasNoOtherDeleteTest`: no other class of `mcp` makes a delete `Write`; the only tool with
  `destructiveHint`): one `@Transactional` call under the `SyncLock`. The import is the Member's,
  through the calling Assistant (`ImportKey`): none such is `assistant_import.not_found`
  (`params.importId`), whoever else has an import of that id. A connection without `medical_write`
  (`ToolScopes.granted`, checked in the tool) neither undoes nor learns of an import's Medical
  records: an import of only those is `assistant_import.not_found` too, and of a mixed one only the
  Recipes are undone, counted and answered; the rest stays the import's. When every record is older
  than 7 days (by the `Clock`) it is `assistant_import.expired` (409). Otherwise each record is read
  through `MedicalCards.records`, or `Recipes` for a Recipe (its cover goes with it, by `recipes`'
  own rule): one deleted meanwhile is forgotten; one whose Version differs from the recorded one is
  kept (`changed`), one past 7 days too (`expired`); of the rest, one that holds a record that stays
  (an Illness or Condition with another event, a note with another Document: `holds_other_records`)
  or a Document on a note that stays (`on_kept_record`) is kept, until nothing more moves. The rest
  are deleted in one quiet push (`Write.delete`: Documents, then events, Illnesses and Recipes), so
  devices get the tombstones and `changed`, and a deleted Document's file goes after the commit, by
  `medical`'s own rule. The deleted and the gone records are forgotten from the import. One log row,
  target `import_undo:<importId>` (apart from the import's own row): «Отмена импорта: удалено 45,
  оставлено 2». Answers `{importId, deleted, kept [{id, kind, name (a Recipe's), reason, url}],
  url}`, `url` the card, or `/recipes` when the import was only of Recipes.

## Imports and actions log

- `mcp.imports`, Assistant imports: `AssistantImports` (#179: an import's records, `record` and
  `counts`; #180: each with the Version its import left it at, `records`, `rerecord` and `forget`
  for the undo), keyed by `ImportKey` (Member, Assistant, `importId`).
- `mcp.actions`, the Assistant actions log (spec #167 "Assistant actions log", #174):
  - `AssistantActions`: `log(member, assistant, tool, summary, target, url)` inserts an
    `assistant_action` row (needs the caller's transaction: `MANDATORY`); `logImport(member,
    assistant, importId, tool, summary, url)` updates the import's one row (`import:<importId>`, new
    time, tool, summary and url) or inserts it (#179); `target` is `list:<id>`, `item:<id>`,
    `child:<id>`, `goal:<id>`, `habit:<id>`, `month:<YYYY-MM>`, `illness:<id>`,
    `illness_event:<id>`, `document:<id>`, `idea:<id>`, `folder:<id>`, `link:<id>`, `recipe:<id>`,
    `course:<id>`, `import:<importId>`, `import_undo:<importId>`; `prune()` deletes rows older than
    180 days by the `Clock`.
  - `ActionsController`: `GET /api/assistants/actions?page=N` (session, online only), the signed-in
    Member's own rows newest first, 50 a page: `{actions: [{id, assistant, at, tool, summary,
    url}], more}`.
- `McpPruneSchedule` (in `mcp` itself, as it reaches `mcp.actions` and `mcp.server`): the module's
  own daily job (04:10, `@Scheduled`, web-only; `mcp.prune.enabled: false` turns it off), which
  calls `AssistantActions.prune()` and `AssistantUploads.prune()` (#180: deletes the upload URLs
  past their expiry, used or not). Tests call it, or `AssistantActions.prune()`, with `TestClock`;
  its cron never fires in a test.

## Testing

`mcp.Assistants` registers a client, builds an `Attempt` (a PKCE
pair, the authorize URL with `resource`, the code exchange and refresh forms), answers the
consent screen as the web app does (`consent`), and `connect`s a logged-in Member to tokens.
`McpServerTest` (`RANDOM_PORT`) calls `/mcp` through the MCP Java SDK's client
(`HttpClientStreamableHttpTransport` with the bearer header), and posts raw requests for the 401s.
`mcp.McpClients` wraps that client (`assistantOf`, `call`, `error`, `code`); the SDK's client drops
arguments that are `null`, so a tool call that sends one goes through `McpClients.callRaw` (a
plain JSON-RPC POST with `claudeTokenOf`'s token). Tests of the actions log call
`AssistantActions.prune()` directly with `TestClock`.
