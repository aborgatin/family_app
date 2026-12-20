# Backend

What exists in `/backend` after Spec #1 (M0 + M1), the M2 sync core (spec #3, tickets #52 and
#53), live updates (#54), Lists (#55, #56), Items (#57, Done #58) and, from M3 (spec #4),
Categories (#70) and Item history (#74). Vocabulary: [`GLOSSARY.md`](../../GLOSSARY.md).
Rules: [`CODING_STANDARDS.md`](../../CODING_STANDARDS.md). Sync specifics: [`sync.md`](sync.md).

## Contents

Read this index, then only the sections for your area (`scripts/check-doc-index.sh` keeps it in
step with the headings).

- [Stack](#stack): Spring Boot, Java 21, Error Prone, Spotless, what the build copies from the web app
- [Configuration](#configuration): the environment variables `application.yml` reads and their defaults, the screenshot clock
- [Modules](#modules): the Modulith modules (`family`, `sync`, `lists`, `notifications`, `medical`, `goals`, `ideas`, `mcp`, `command`, `webapp`), their public API and internals
- [API conventions](#api-conventions): JSON shape, timestamps and dates, which resources are REST and which go through sync
- [Errors](#errors): `ApiException`, `FieldErrors`, the error-code catalogue (I1, I3)
- [Security, sessions, CSRF](#security-sessions-csrf): the security chains (the OAuth server's and `/mcp`'s too), public endpoints, sessions, CSRF, login limits
- [Flyway](#flyway): every migration and what it creates; append-only (S5)
- [Adding a syncable table](#adding-a-syncable-table): the steps from migration to client store, with the tests to copy
- [Testing](#testing): the one `Clock`, the HTTP seam, shared test helpers and when to use each, running tests
- [Local development](#local-development): `scripts/dev.sh`, the dev database, `scripts/db.sh`

## Stack

- Spring Boot 3.5 (`backend/build.gradle.kts`), Java 21 toolchain, Gradle wrapper with Kotlin DSL.
- Spring Web, Security, Data JPA, Actuator (only `health` exposed), Spring Session JDBC, Spring
  Modulith 1.4 (BOM), Flyway pinned to 11.20.3 for PostgreSQL 18 support.
- javac runs with `-Xlint:all -Werror` plus Error Prone: every warning fails the build. A
  `@SuppressWarnings` needs a reason.
- Spotless: google-java-format for Java, ktfmt (Google style) for `*.gradle.kts`. Run
  `scripts/with-toolchain.sh ./gradlew spotlessApply` (from `backend/`) before committing; CI runs
  `spotlessCheck`.
- `processResources` copies `web/src/shared/palette/childColors.json` and `childAvatars.json` into
  the jar under `palette/` (the Child color palette and the Avatar set are defined once, in the web
  app; `ChildColorPalette`, `ChildAvatarSet`). `processTestResources` copies the Goals rules' case
  files, `web/src/features/goals/cases/*.json`, to `goals/cases/` on the test classpath (the Java
  ports run them, `goals` below).
- AWS SDK for Java v2, only its `s3` module, for Document files in Cloudflare R2 (#135): the
  S3-compatible client R2 documents, maintained by AWS and versioned by one BOM. It comes with the
  JDK's `URLConnection` HTTP client (`url-connection-client`); the Apache and Netty clients it would
  bring are excluded. MinIO's Java client was the alternative: it pulls OkHttp and Kotlin's
  standard library for the same three calls.
- Apache PDFBox 3 (#178), for an Assistant reading a PDF Document (`get_document`): a page's text
  layer as text, a scan's page rendered as an image. Its `commons-logging` jar is excluded (Spring's
  `spring-jcl` provides that API); `jbig2-imageio` decodes JBIG2 scans. JPEG 2000's decoder
  (`jai-imageio-jpeg2000`) has a licence of its own and is left out, so such a page renders blank:
  acceptable for v1.

## Configuration

`backend/src/main/resources/application.yml` reads environment variables only (A2):

| Variable                                                            | Default           | Used for                                                  |
| ------------------------------------------------------------------- | ----------------- | --------------------------------------------------------- |
| `DATASOURCE_URL`, `DATASOURCE_USERNAME`, `DATASOURCE_PASSWORD`      | none (required)   | PostgreSQL                                                |
| `SESSION_TIMEOUT`                                                   | `180d`            | session timeout and cookie `Max-Age`                      |
| `TRUSTED_PROXIES`                                                   | empty             | regex of proxy addresses whose `X-Forwarded-*` is trusted |
| `INVITE_TTL`                                                        | `7d`              | `InviteService`                                           |
| `PASSWORD_RESET_TTL`                                                | `1h`              | `PasswordResets`                                          |
| `DOMAIN`                                                            | `localhost`       | links `https://<DOMAIN>/invite/…` and `/reset-password/…` |
| `LOGIN_LIMIT_PER_EMAIL`, `LOGIN_LIMIT_PER_IP`, `LOGIN_LIMIT_WINDOW` | `10`, `20`, `15m` | `LoginLimits`                                             |
| `ASSISTANTS_REGISTRATION_LIMIT_PER_IP`, `ASSISTANTS_REGISTRATION_LIMIT_WINDOW` | `20`, `1h` | `mcp.oauth.RegistrationLimits`: client registrations per IP |
| `ASSISTANTS_ISSUER` (`assistants.issuer`)                           | `https://<DOMAIN>` | the OAuth issuer Assistants see; the MCP resource is `<issuer>/mcp`. Only `scripts/dev.sh` sets it (Vite's `http://localhost:5173`) |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`                             | none (required)   | Web Push key pair, P-256 in base64url (`WebPushGateway`)  |
| `VAPID_SUBJECT`                                                     | none (required)   | `mailto:` contact sent to the push services               |
| `REMINDER_MORNING_TIME`                                             | `09:00`           | when a Due date without a time is due, in `TZ`            |
| `DOCUMENTS_ENCRYPTION_KEY`                                          | none (required)   | AES-256 key of Document files, 32 bytes in base64 (`DocumentFiles`) |
| `DOCUMENTS_FOLDER`                                                  | empty             | keeps Document files in this folder (`FolderFileStore`; `scripts/dev.sh`) |
| `DOCUMENTS_S3_ENDPOINT`, `DOCUMENTS_S3_BUCKET`                      | none (required without `DOCUMENTS_FOLDER`) | the S3-compatible bucket of Document files: R2's `https://<account id>.r2.cloudflarestorage.com` and the bucket's name (`S3FileStore`) |
| `DOCUMENTS_S3_ACCESS_KEY_ID`, `DOCUMENTS_S3_SECRET_ACCESS_KEY`      | none (required without `DOCUMENTS_FOLDER`) | the bucket's API token (`S3FileStore`) |
| `SCREENSHOT_CLOCK_START` (`screenshot.clock-start`), with the profile `screenshot` | unset | `scripts/screenshot.sh --date` only: the local date-time the `Clock` reads at startup (`TimeConfig`) |

The `notifications.*` keys bind to `notifications.push.NotificationsProperties`. A missing or
blank VAPID variable, a subject that is not `mailto:`, or keys that are not one P-256 pair stop the
app at startup with a message naming the variable (`NotificationsConfigurationTest`). Tests get a
test-only pair from `src/test/resources/config/application.yml` (loaded on top of the main
`application.yml`); local runs and the image tests from `scripts/lib/dev-secrets.env`.

The `documents.*` keys bind to `medical.DocumentsProperties`. A missing or blank
`DOCUMENTS_ENCRYPTION_KEY`, or one that is not 32 bytes in base64, stops the app at startup with a
message naming it (`medical.DocumentsConfigurationTest`); tests and local runs get theirs from the
same files as the VAPID pair. `DOCUMENTS_FOLDER` selects the folder store; without it (production)
the bucket store, and a missing or blank `DOCUMENTS_S3_*` value stops the app at startup with a
message naming it. The app reaches the bucket only on an upload, a download or a delete, so it
starts while the bucket is down, and the image tests run with a bucket nothing serves
(`scripts/lib/dev-secrets.env`). Uploads (`spring.servlet.multipart`): a file over 20 MB is
refused while the body is read (`max-file-size`), and a body over 22 MB from its `Content-Length`
before it is read (`max-request-size`; the connection then closes); the body is read lazily
(`resolve-lazily`), when the controller's `file` argument is resolved, so `DocumentsController`'s
own handler answers `document.too_large`. Parts stay in memory up to 22 MB
(`file-size-threshold`): an uploaded file is never written in plaintext to the temporary folder.

**Clock for screenshots.** `scripts/screenshot.sh --date 2027-11-05` (and a screen's own `date`)
starts the backend with `SPRING_PROFILES_ACTIVE=screenshot` and
`SCREENSHOT_CLOCK_START=2027-11-05T10:00:00`, a local date-time in the installation's zone (`TZ`,
which the script sets to `Europe/Berlin`, the browser's). `TimeConfig` then makes the one `Clock`
read that at startup and run on from there (`Clock.offset`), so every service, and the scheduler
step's minutes (`SchedulerConfig` gives the task scheduler the same `Clock`), see that day; the
database's `now()` stays real. It takes both: the property without the profile stops the app at
startup (`TimeConfigTest`), so a stray variable never moves production's time. Neither goes in
`deploy/`, nor anywhere but the screenshot script.

The MCP server's settings are fixed in `application.yml` under `spring.ai.mcp.server` (spec #167
"Transport"): `protocol: STATELESS` (endpoint `/mcp`, JSON answers, no sessions), the name
`family-app`, resources, prompts and completions off, and `instructions`, the server instructions
sent at initialize (the spec's text, word for word). The profile `dev` (`scripts/dev.sh`) also lets
MCP Inspector register (`mcp`, below).

Durations use Spring's format (`180d`, `15m`, `1h`). `spring.jpa.hibernate.ddl-auto` is `validate`
and `open-in-view` is off. A new setting needs a line in `deploy/.env.example` and in the `app`
service's `environment:` in `deploy/docker-compose.yml` (see [`deployment.md`](deployment.md)).

## Modules

The application package is `io.github.aborgatin.familyapp` (main class `FamilyAppApplication`).
Each top-level sub-package is a Spring Modulith module; its root package is its public API and its
sub-packages are internal (M1). `ModularityTest` runs `ApplicationModules.verify()`.

| Module    | Public API (root package)                                                                              | Internal                                                                                  |
| --------- | ------------------------------------------------------------------------------------------------------ | ----------------------------------------------------------------------------------------- |
| `family`  | `Members`, `MemberSummary`, `PasswordResets`, `PasswordResetCompleted`, `Sessions`, `FamilyLock`, `Family`, `FirstMemberRegistered`, `Children` (with `ChildOverview`), `ChildDeleted` | `family.auth`, `family.member`, `family.child`, `family.childfield`    |
| `sync`    | `SyncableTable`, `SyncedRecord`, `Operation`, `Outcome`, `SyncRow`, `SyncLock`, `SyncableWriteStarted` | `sync.internal` (`SyncController`, `SyncService`, `LiveUpdates`, `LiveUpdatesController`) |
| `lists`   | `Lists` (with `ListSummary`, `ItemSummary`, `DueItem`, `SeenList`, `SeenItem`, `ListContents`), `ItemAdded`, `ItemAssigned`, `ListUnshared`, `ListKind`, `Visibility`, `GoalListGoals` (implemented by `goals`), `GoalDeleted` (published by `goals`) | `lists.list`                                                                              |
| `notifications` | `Pushes`, `PushGateway`, `PushSubscription`, `PushResult`, `PushMessage`, `Urgency`, `SchedulerStep`, `AnnouncementCatalog`, `Announcement`, `UnratedMonths` (implemented by `goals`) | `notifications.push`, `notifications.batch`, `notifications.reminder`, `notifications.schedule`, `notifications.announcement`, `notifications.dose`, `notifications.idea` |
| `medical` | `MedicineDoseLogged`, `MedicalCards`, `DocumentUploads`                                                                                  | `Person` (the card's visibility rule), `Illness`, `IllnessEvent`, `Medicine`, `Document`, their repositories, `IllnessService` (`illness`), `IllnessEventService` (`illness_event`), `MedicineService` (`medicine`), `DocumentService` (`document`, the upload and the file), `DocumentsController`, the file store (`FileStore`, `FolderFileStore`, `DocumentFiles`, `DocumentsConfig`, `DocumentsProperties`), `DocumentType` |
| `goals`   | `GoalsSwitch` (whether a Member's Goals switch is on; `requireOn` is `goals.disabled` otherwise), `InstallationDay` (today in the installation's time zone), `GoalsOverview` (a Member's Goals for an Assistant, #176), `GoalRowIds` (the name-based ids of Area ratings, Check-ins and Monthly reviews, #177) | `GoalsOverviewOfGoals` (`GoalsOverview`), `Progress`, `YearMarker`, `Streak` (the Java ports, #176), `Owner` (the module's visibility rule), `GoalsOfGoalLists` (`lists.GoalListGoals`), `UnratedMonthsOfGoals` (`notifications.UnratedMonths`), `GoalsProfile`, `GoalsProfileRepository`, `GoalsProfileService` (`goals_profile`, the Goals switch), `GoalsSwitchController`, `LifeArea`, `LifeAreaRepository`, `LifeAreaService` (`life_area`), `AreaRating`, `AreaRatingRepository`, `AreaRatingService` (`area_rating`), `Goal`, `GoalRepository`, `GoalService` (`goal`), `Habit`, `HabitRepository`, `HabitService` (`habit`), `CheckIn`, `CheckInRepository`, `CheckInService` (`check_in`), `MonthlyReview`, `MonthlyReviewRepository`, `MonthlyReviewService` (`monthly_review`), `ReviewableMonth` (the months a rating or review may be written for) |
| `ideas`   | `IdeaProposed`, `IdeaCommented`, `IdeaStatusChanged` (the events `notifications.idea` listens for, #196), `TextLimit` (`fits`: a text's length in code points, which `notifications.idea` cuts a push's text by; `idea.too_long` inside), `Ideas` (`all`, `byId`: every Idea not deleted with its Discussion and `awaitingAnswer`, for `mcp`'s reads, #197), `IdeaStatus` (its wire names) | `Idea`, `IdeaRepository`, `IdeaService` (`idea`), `IdeaComment`, `IdeaCommentRepository`, `IdeaCommentService` (`idea_comment`) |
| `mcp`     | none (nothing depends on it)                                                                           | `mcp.oauth` (the OAuth server for Assistants, client registration, the `/mcp` chain), `mcp.server` (the MCP tools and the scoped transport) |
| `error`   | `ApiException`, `ApiError`, `FieldErrors`                                                              | `error.internal.ApiExceptionHandler`                                                      |
| `command` | `Commands` (called from `FamilyAppApplication.main`)                                                   | `PasswordResetCommand` (package-private)                                                  |
| `webapp`  | none                                                                                                   | `WebBundleConfig`                                                                         |

Dependencies: `family → error`, `family → sync`, `lists → sync`, `lists → error`, `lists → family`,
`sync → error`, `command → family`, `notifications → family`, `notifications → lists`,
`notifications → sync` (the `mute` table), `notifications → medical` (`MedicineDoseLogged`),
`notifications → ideas` (its three events, `TextLimit`),
`notifications → error`, `medical → sync`, `medical → family`
(`Children`, `ChildDeleted`, `Members`, `FamilyLock`), `medical → error`, `ideas → sync`,
`ideas → error`, `goals → sync`,
`goals → family` (`Members`, `FamilyLock`), `goals → error`, `goals → lists` (it implements
`GoalListGoals` and publishes `GoalDeleted`, both owned by `lists`, #158), `goals → notifications`
(it implements `UnratedMonths`, owned by `notifications`, for the month Reminder, #163), never
`lists → goals` or `notifications → goals` (`ModularityTest` checks both directions);
`mcp → family` (`Members`, `Children`, `PasswordResetCompleted`), `mcp → lists` (`Lists`),
`mcp → goals` (`GoalsSwitch`, `GoalsOverview`), `mcp → ideas` (`Ideas`, `IdeaStatus`, #197),
`mcp → error`, and nothing → `mcp` (`ModularityTest`). (`lists` reaches Members through `Operation.memberId()`, and
`family` for the `FirstMemberRegistered` and `ChildDeleted` events, for `Children` (Child
lists, #90) and for `Members.byId` (an Item's Assignee must be a Member, #85); the spec also
allows `FamilyLock` when a ticket needs it.) The Version
sequence and trigger are database objects from `V1`; `sync` only reads `version_seq` for the push
answer (see [`sync.md`](sync.md)).

Spec #5 asks for one module, `family`. `error`, `command` and `webapp` go beyond that scope on
purpose, because none of them belongs to the Family domain and each is shared or stands apart:

- `error`: the `{code, params}` error shape (I1) and its single MVC mapping. Every module throws
  `ApiException` and `FieldErrors`; keeping them in `family` would make each later module depend on
  `family` just to report an error.
- `command`: operator commands start the application without a web server and call other modules
  through their public API only, as an outside caller would. A separate module lets Modulith check
  that it never reaches into `family`'s internals.
- `webapp`: serving the web bundle (SPA fallback, caching headers, its own public filter chain) is
  infrastructure with no domain code and no dependency on any other module.

### `family`

Owns Family, Member, Invite, Password reset, Child, Child field and Child field value, plus authentication, because
Members are the principals. Sub-packages:

- `family.auth`: everything web and security: `SecurityConfig`, `SessionLogin`,
  `SlidingSessionCookieFilter`, `SessionTransactionConfig`, `PasswordResetCompletion`,
  `LoginLimits`, `ApiErrorWriter`, `AuthenticatedMember` and the
  controllers `AuthController` (`/api/auth`), `InvitesController` (`/api/invites`),
  `MembersController` (`/api/members`), `PasswordResetController` (`/api/password-resets`).
- `family.member`: `Member`, `Invite`, `PasswordReset` entities and repositories; `BootstrapService`,
  `LoginService`, `MemberService`, `InviteService`; `RegistrationRequest` (registration body and the
  shared static checks `checkPassword`, `checkDisplayName`);
  `OneTimeTokens`; `PasswordEncoderConfig`; `MemberSyncTable` (the `member` table of the pull).
- `family.child`: `Child`, `ChildService` (the `child` `SyncableTable`), `ChildRequest`,
  `ChildColorPalette`. No REST endpoint: Children are written by the push and read by the pull.
  Deleting a Child publishes `ChildDeleted` (below).
- Child field values (#91, ADR-0007) are in `family.childfield` too: `ChildFieldValue` (`child_id`,
  `child_field_id`, `value`, `recorded_at`; no setters, an entry never changes),
  `ChildFieldValueRepository` (`markDeletedOfChild`, `markDeletedOfChildField`: bulk JPQL updates
  that flush and clear the persistence context), `ChildFieldValueRequest` (`validate()`: the two
  ids and the value required, the value trimmed → `Valid`, whose `valueOf(valueType)` checks it by
  the Value type) and `ChildFieldValueService`, the `child_field_value` `SyncableTable`:
  - `apply`: `Outcome.deleteWins`; an upsert of a known entry is `APPLIED` and writes nothing; of
    an unknown one: `validate()`, then the Child (`family.Children.known`) and the Child field must exist
    (`child.not_found` / `child_field.not_found`), a deleted one of either → `IGNORED`, then the
    value by the field's Value type, then the entry is inserted with `recordedAt` from the
    `Clock`. A delete soft-deletes the entry.
  - Cascades: `onChildDeleted` listens for `ChildDeleted` (a synchronous `@EventListener`, so
    inside the delete operation's savepoint) and soft-deletes the Child's entries in one bulk
    update (`markDeletedOfChild`); `ChildFieldService`'s delete calls
    `childFieldDeleted(id)` for the field's.
  - `changesSince`: `childId`, `childFieldId`, `value`, `recordedAt`; every Member sees every
    entry. The latest entry is the client's to pick: the highest Version ([`sync.md`](sync.md)).
- `family.childfield`: `ChildField`, `ChildFieldService` (the `child_field` `SyncableTable`),
  `ChildFieldRequest`, `ValueType` (`TEXT`, `DATE`). No REST endpoint: Child fields are written by
  the push and read by the pull.

The public API (root package) is what spec #5 asks for, plus password resets:

- `Members`: `current()` is the Member the request is logged in as (`401 auth.required` when it is
  not, or when that Member has been removed meanwhile); `byId(id)` is an `Optional`, empty for an
  unknown or removed Member. Both return the record `MemberSummary(id, displayName,
  grammaticalGender)` (the gender as its name, `MASCULINE` or `FEMININE`), never the
  internal `family.member.Member` entity. `current()` reads Spring Security's context, whose
  principal is named by the Member id; `MembersApiTest` checks it from a stand-in controller of
  another module.
- `PasswordResets` is public so the `command` module can create resets, and so a later
  «Сбросить пароль» action in Settings can reuse it: `createForEmail(email)` (returns the record
  `NewPasswordReset(url, expiresAt)`), `expiresAt(token)`, `complete(token, newPassword)` (returns
  the `MemberSummary`). It does not end sessions; `family.auth.PasswordResetCompletion` calls it
  and ends them in the same transaction.

Controllers inside `family` still take the Member id from
`@AuthenticationPrincipal AuthenticatedMember`, which is internal to `family.auth`.

Shared patterns inside `family`:

- **`FamilyLock`** (public, so `lists` can use it): one method, `lock()` (the `sync.SyncLock`),
  runs `SELECT id FROM family FOR UPDATE`. It needs a surrounding transaction. Code that needs the
  Family's id (a new Member, Child or Child field stores it) reads it from **`Family.id()`**
  (public; no lock). **Every write to a syncable table takes it
  first** (the push, bootstrap, Invite acceptance, `MemberService.updateProfile` and
  `changePassword`, `PasswordResets.complete`), so Versions commit
  in Version order (sync.md "Versions commit in order") and check-then-insert races run one after
  another. Taking it publishes `sync.SyncableWriteStarted`, which is what sends live updates after
  the commit (see `sync` below).
- **`ChildDeleted(childId)`** (public): `ChildService` publishes it inside the push operation that
  deletes a Child, right after the soft delete. Listeners are plain synchronous `@EventListener`s
  that soft-delete what belongs to the Child in the same operation (its Child field values); one
  that throws rejects the delete.
- **`FirstMemberRegistered(memberId)`** (public): `BootstrapService` publishes it after saving the
  first Member, inside the bootstrap transaction (which holds `FamilyLock`); Invite acceptance
  never does. Listeners are plain synchronous `@EventListener`s, so what they write commits or
  rolls back with the Member: `lists.list.ShoppingListDefaults` creates the Default Shopping lists
  (see `lists` below and "Defaults" under Flyway).
- **`Children`** (public): `known(id)` (a Child with this id was ever created, deleted or not)
  and `present(id)` (created and not deleted), for another module's rows that are about a Child,
  and `notFound(id)`, the `child.not_found` rejection. `lists` checks a new Child list's `childId` with it. For an Assistant (`mcp`, #173):
  `names()` (`whoami`) and `overview()` → `ChildOverview` per Child that is there, by name:
  birthday, age in full years today (the injected `Clock`, the JVM's zone; `null` without a
  birthday), Child color and Child avatar codes, and the Child profile, the latest value (highest
  Version) of each Child field that is there, in the fields' order, cleared values left out. It reads `child` with `JdbcTemplate`, like
  `Family`, so the `family.child` types stay internal.
- **`ChildDeleted(childId)`** (public): `ChildService` publishes it when a delete operation
  soft-deletes a Child, inside that push operation (its savepoint, under `FamilyLock`). Listeners
  are plain synchronous `@EventListener`s that soft-delete what their module keeps about the
  Child, each named `onChildDeleted`: `family.childfield.ChildFieldValueService` deletes the
  Child field values, `lists.list.ListService` the Child lists (see `lists` below),
  `medical.IllnessService` the Child's Illnesses and their events. A
  listener that throws rejects the delete operation.
- **One-time tokens** (`OneTimeTokens`): 32 random bytes, base64url without padding. Only the
  SHA-256 hash is stored (`token_hash BYTEA`). Used by Invites and Password resets.
- **Validation** collects every bad field in a `FieldErrors` and throws once. Body records read
  every field as a nullable `String`, so a missing or unknown enum value becomes a field code, not a
  parse error. Each body record validates itself: `RegistrationRequest.validate()`,
  `ChildFieldRequest.validate()` and `ChildRequest.validate(palette)` (a bean the check needs is
  passed in) return the normalized values or throw. Services call it before taking `FamilyLock`.
  Shared values are read one way, by `FieldErrors` (see Errors): an enum, a UUID, a
  `YYYY-MM-DD` day; optional text by `FieldErrors.trimmed` (trimmed, blank as `null`; a push
  operation's through `Operation.trimmedText`). An `HH:MM` time of day is `sync.TimeOfDay`
  (`parse`, read through `FieldErrors.parsed`, and `format`, which pulls write it with).

### `sync`

The push and the pull ([`sync.md`](sync.md) has the semantics). Public API:

- `SyncableTable`: what a module implements, as a Spring bean, per syncable table: `name()`
  (`child`), `apply(Operation)` → `Outcome.APPLIED` / `IGNORED` (throw an `ApiException` or
  `FieldErrors` to reject; the default rejects with `sync.read_only`, for pull-only tables), and
  `changesSince(version, memberId)` → `List<SyncRow>` (deleted rows as `SyncRow.tombstone`, rows
  the Member may not see as tombstones or left out). `SyncService` collects every bean; two with
  the same name fail start-up.
- `SyncedRecord` (`id()`, `version()`, `deleted()`): implemented by every syncable entity, so the
  two helpers every table uses work on any of them:
  - `Outcome.deleteWins(operation, existing, upsert, delete)`: the `apply` skeleton. A deleted
    record → `IGNORED`; a delete of an unknown one → `IGNORED`; else `delete(record)` or
    `upsert(operation, Optional<record>)` (empty: create it). Checks that come first, such as A1,
    run before it.
  - `Outcome.upsertRestores(operation, existing, upsert, delete)`: the skeleton of a table whose
    ids are name-based (sync.md "Client UUIDs"), not delete-wins: an upsert goes to `upsert`
    whether the record is deleted or not (restoring it), a delete of a live record to `delete`,
    deleting an unknown or deleted one → `IGNORED`.
  - `SyncRow.changes(records, visible?, (record, fields) -> fields.put(…))`: the `changesSince`
    rows, a tombstone for a deleted record or one `visible` refuses, else the fields in the order
    put.
- `Operation(memberId, id, type, fields, via, quiet)`: `type` `UPSERT` / `DELETE`; `via` the Assistant's
  name (`Claude`, `ChatGPT`) for a write through an Assistant (`Writes`), `null` from a device
  (spec #167 "Notifications through an Assistant" reads it); `quiet` (`Writes.pushQuietly`, #179)
  for writes that send no Notifications, which `illness_event` honours for the dose Notification
  (a device's push is never quiet; the five-argument constructor is not quiet); `has(field)`,
  `text(field)`, `number(field)`, `bool(field)` and `uuid(field)` (a value of another JSON type,
  or text that isn't a UUID, is `validation.failed` / `value.invalid`) read the raw JSON fields;
  `optionalNonNull(field, read)` reads a field an upsert may leave out but never send as `null`
  (`null` when absent, `value.invalid` when `null`), e.g. `hideDone` and `keepBoughtInPlace`.
- `SyncLock`: the lock the push takes; `family.FamilyLock` implements it, so `sync` doesn't depend
  on `family`.
- `Writes.push(memberId, via, List<Write>)` with `Write(table, id, op, fields)` (`Write.upsert`):
  the push for writes the server makes as a Member (an Assistant's tool calls, spec #167
  "Writes"), `sync.internal.SyncWrites` → `SyncService.pushAll`. The same lock and `apply` rules,
  so the events and live updates are a device's; but all or nothing, without savepoints: the first
  rejection throws its `ApiException` and the caller's transaction (which it joins) rolls back.
  Returns each write's `Outcome`. `Writes.pushQuietly` is the same push with every operation
  `quiet`: an Assistant import (#179).
- `SyncableWriteStarted`: the event the lock publishes inside every transaction that writes a
  syncable row; `sync` answers it with live updates after the commit.

`sync.internal.SyncService.push` runs in one transaction: `SyncLock.lock()`, then each operation
inside `SAVEPOINT sync_operation` (Hibernate's JPA dialect has no savepoints, so it is plain SQL
through `JdbcTemplate`, which joins the JPA transaction). A rejection rolls back to the savepoint
and clears the persistence context. Hence two rules for `apply`: validate before changing anything
and flush each write (`saveAndFlush`), and don't annotate it `@Transactional` (a participating
transaction that throws marks the whole push rollback-only). `pull` is
`@Transactional(readOnly = true, isolation = REPEATABLE_READ)`. `SyncController` takes the Member
id from the session principal's name (`AuthenticatedMember` is named by the Member id).

Live updates ([`sync.md`](sync.md#live-updates-sse)): `LiveUpdatesController`
(`GET /api/sync/events`, web-only) opens an `SseEmitter` (no timeout) in `LiveUpdates` with a check
of its Spring Session id (`SessionRepository.findById`). `LiveUpdates` (not web-only, so the
`command` context starts without it failing) keeps the open connections:

- `changed` with `SyncService.latestVersion()` on open, and after commit: its listener for
  `SyncableWriteStarted` registers one `TransactionSynchronization.afterCommit` per transaction
  (a marker resource keeps it to one however often the transaction takes the lock).
- A heartbeat thread (`sync.heartbeat`, default `25s`; a code default, only tests change it, so it
  is not an environment variable) sends a comment, or ends a connection whose session is gone.
- A failed write just forgets the connection (Spring MVC ends the request); `ApiExceptionHandler`
  ignores `AsyncRequestNotUsableException` (client gone) instead of logging an error.
- On `ContextClosedEvent` it ends every connection, so graceful shutdown doesn't wait for them.

### `lists`

Lists, Items and Categories: written only by the push, read only by the pull, no REST endpoints
(Item history: written by the server, read by the pull; the push may only delete a row). `lists.list`: `ListEntity` (named so it doesn't shadow `java.util.List`), `ListKind`
(`SHOPPING`, `TODO`, `WISH`) and `Visibility` (`PRIVATE`, `SHARED`), both code (S7);
`ListRepository`; `ListRequest` (merged fields → `validate()`: name 1–100 code points after trim,
the Child name limits; known kind and Visibility; `unnamedCategoryPosition` a finite number, 0 when
a create leaves it out) → `ListDetails`; `ListService`, the `list`
`SyncableTable`:

- `apply`: another Member's Private List (not deleted) → `list.not_found` (A1,
  `ListEntity.notFound(listId)`, the one factory `ItemService` uses too); then `Outcome.deleteWins`; upsert merges the carried fields over the stored ones, validates, then
  `list.kind_immutable` if the kind changed, `list.owner_only` if a Member other than the Owner
  changed the Visibility (the same value is no change), and `list.wish_shared_only` for a Private
  Wish list; a delete by a Member other than the Owner is `list.owner_only` too.
  A create sets the Owner (`operation.memberId()`) and `createdAt`; neither ever changes. A
  Visibility change also gives the List's Items, Categories and Item history a new Version
  (`bumpVersionsInList` on `ItemRepository`, `CategoryRepository` and `ItemHistoryRepository`: a
  no-op UPDATE the trigger stamps), so the pull sends them again with or without their fields. A
  change to `PRIVATE` first removes the Assignee from every Item of the List, Done ones included
  (#85; `ItemRepository.clearAssigneesInList`), in the same operation; a change back to `SHARED`
  restores nothing. A
  delete soft-deletes the List, its Items, its Categories and its Item history (`markDeletedInList`
  on the three). All are bulk
  JPQL updates that flush and clear the persistence context, so later operations of the same push
  see them.
- Child lists (#90; `list.child_id`, nullable, → `child`): a create may carry `childId`
  (`Operation.uuid`; a non-UUID is `validation.failed`), stored for good
  (`ListEntity.childId`, `updatable = false`). An upsert of a known List may only repeat the
  stored value, `null` for an ordinary List (`list.child_immutable` otherwise, so a repeated push
  stays applied, S3). With a Child, after the checks above: kind `SHOPPING` →
  `list.child_not_shopping`; Visibility `PRIVATE`, on create or later →
  `list.child_shared_only`; on create, a Child that never existed (`family.Children.known`) →
  `list.child_not_found` (`params.childId`), one deleted meanwhile (`Children.present`) →
  `IGNORED` (delete wins). Owner rules are those of any List. `onChildDeleted`
  (`@EventListener` for `family.ChildDeleted`) soft-deletes the Child's Lists
  (`ListRepository.findByChildIdAndDeletedFalse`) with their Items, Categories and Item history,
  whoever owns them, the same way a List delete does (`deleteWithContent`), inside the push
  operation that deletes the Child.
- Goal lists (#158; `list.goal_id`, nullable, → `goal`, `V29`): a Goal's steps. A create may carry
  `goalId`, stored for good (`ListEntity.goalId`) and pulled; an upsert of a known List may only
  repeat it (`list.goal_immutable`). With a Goal, after the checks above: a kind other than `TODO`
  → `list.goal_todo_only`; Visibility `SHARED`, on create or later → `list.goal_private_only`; on
  create, a Goal that never existed or is another Member's → `list.goal_not_found`
  (`params.goalId`), one deleted meanwhile → `IGNORED`. `lists` asks through
  `lists.GoalListGoals.presence(goalId, memberId)` (`PRESENT`, `DELETED`, `UNKNOWN`), an interface
  it owns and `goals.GoalsOfGoalLists` implements, so `lists` doesn't depend on `goals`
  (`ModularityTest`). The pusher, the Goal's Member, is the Owner. Visibility: another Member's Goal
  list is left out of their pull entirely, with its Items, Categories and Item history: no row
  and no tombstone (`ListEntity.leftOutFor`; `VisibleLists.changes` for the List's rows), unlike
  an ordinary Private List; their operations on it are `list.not_found`, as for any Private List.
  An Item of a Goal list never has a Repeat (`goal_list.repeat_not_allowed`, `params.listId`; a
  `repeat: null` is fine). `onGoalDeleted` (`@EventListener` for `lists.GoalDeleted`, which
  `goals.GoalService` publishes when it deletes a Goal; the event lives in `lists` for the same
  reason) soft-deletes the Goal's Goal list with its content (`deleteWithContent`), in the push
  operation that deletes the Goal.
- Hide done (#93; `list.done_hidden_at` and `list.done_hidden_press`, nullable, `V15`): an
  upsert may carry `hideDone`, only ever a UUID, the id of one press of «Скрыть» (anything else,
  `true` or `null` included, is `validation.failed`, `value.invalid`), and only on a Todo list
  (`list.hide_done_not_todo`, `params.listId`). After the other checks, the server calls
  `ListEntity.hideDone(press, clock.instant())`: its own time, as `ItemService` sets `doneAt`,
  and the press's id; a `doneHiddenAt` the push carries is ignored. The press that set the
  moment, pushed again, changes nothing, not even the Version (S3). Either Member may do it on a
  Shared List. `done_hidden_press` is never pulled.
- Keep bought in place (#147; `list.keep_bought_in_place`, not null, default `false`, `V24`): an
  upsert may carry `keepBoughtInPlace`, only ever a boolean (`null` or anything else is
  `validation.failed`, `value.invalid`), kept as it is when absent; `true` only on a Shopping list
  (409 `list.keep_bought_not_shopping`, `params.listId`, the pattern of
  `category.list_not_shopping`). Any Member who sees the List may change it; no event is published.
- `changesSince`: `name`, `kind`, `visibility`, `unnamedCategoryPosition`, `ownerId`, `childId`
  (`null` for an ordinary List), `createdAt`, `doneHiddenAt` (`null` until hidden),
  `keepBoughtInPlace`; a tombstone for a deleted List and for another Member's Private List
  (`ListEntity.visibleTo(memberId)`).

**Public API** (spec #104 "Events from lists", #109), for `notifications`:

- Events, published inside the push operation (`ItemService`, after the Item is saved), so a
  synchronous listener writes in its transaction and a rejected operation's savepoint rolls it
  back: `ItemAdded(listId, itemId, byMemberId, via)` for every created Item; `ItemAssigned(itemId,
  assigneeId, byMemberId, via)` (`via` the operation's Assistant, `null` from a device; #175) when an operation leaves an Item with a new Assignee (a create carrying
  one too), not for removing one nor for the one it already has (a repeated push stays silent,
  S3). The acting Member may be the Assignee; listeners decide. The next occurrence of a
  repeating Item (`ItemService.save`) publishes neither. `ListUnshared(listId)` (`ListService`,
  #111) when a Shared List is deleted (by its Owner, or with its Child) or made Private: the
  Mutes of it go.
- `Lists` (a bean, `lists.list.ListQueries`; read-only, as of the caller's transaction, deleted
  rows left out): `find(listId)` → `ListSummary` (name, `ListKind`, `Visibility`, Owner, `seenBy`:
  the Owner of a Private List, every Member (`family.Members.all`) for a Shared one, Child lists
  included; `isPrivate()`); `items(itemIds)` → the Items that still exist, open or
  Done, as `ItemSummary` (List, name, Assignee) by id; `dueBetween(after, until, morningTime)` →
  the open todo items whose due moment (the Due date at its time, or at `morningTime` without
  one, in the JVM's zone) is after `after` and at or before `until`, oldest first, as `DueItem`
  (List, Assignee, day, time); `deleted(listId)`: whether the List existed and was deleted (a
  Mute of it is then ignored). `ListKind` and `Visibility` are the module's public enums.
  Tested by `lists.ListsQueryTest`.
- Reads "as seen by" a Member, for an Assistant (`mcp`, spec #167, #173), with Visibility
  (`ListEntity.visibleTo`: another Member's Private List, Goal lists included, is unknown):
  `seenBy(memberId)` → `SeenList` per List not deleted (name, kind, Visibility, `childId`,
  `goalId` and the Goal's name through `GoalListGoals.name`, open and Done counts), by name with a
  `ru` `Collator`, Goal lists included; `contents(listId, memberId, includeDone)` →
  `ListContents` (the `SeenList`, a Shopping list's Categories by position with the Unnamed one at
  `unnamedCategoryPosition`, and `SeenItem`s in the List screen's order: open ones as added, on a
  Todo list by Due date first; then Done ones, most recently done first), or `list.not_found`
  (`ListEntity.notFound`); `openDueBetween(memberId, from, to)` → the open items whose Due date's
  **day** is from `from` (`null`: any day, overdue included) to `to`, as written, unlike the
  moment-based `dueBetween`; `search(memberId, text, kind, includeDone)` → Items whose text or
  Description contains `text` ignoring case (`Locale.ROOT`), open ones first. Tested through the
  MCP client by `mcp.McpReadToolsTest`.

`ShoppingListDefaults` listens for `family.FirstMemberRegistered` and creates the Default Shopping
lists with server-made ids: Супермаркет (Shared, Owner the new Member, `unnamedCategoryPosition` 0
so the untitled add field comes first, then Categories «Еда» position 1 and «Бытовая химия» 2) and
Аптека (Shared, `unnamedCategoryPosition` 0).
Afterwards they are ordinary Lists and Categories. Tested by `lists.ShoppingListDefaultsTest`; that
a failing Defaults listener rolls the registration back, by `lists.ShoppingListDefaultsRollbackTest`.

`VisibleLists` (a bean) is A1 for the tables whose rows belong to a List: `find(listId,
memberId)` (the List, deleted or not, or `list.not_found`), `rowsVisibleTo(memberId, rows,
listIdOfRow)` (the pull's `visible` predicate, loading the Lists once with `findAllById`).
Items, Categories and Item history use it. `RequestFields` holds the field checks Lists,
Categories and Items share: `name` (1–100 code points after trim), `position` (required, finite),
and `listId(operation)` / `sameList(operation, listId)` for the create-only `listId` field.
`ItemService` looks an Item's List up once per operation and passes it on.

Items are in the same package (an Item belongs to its List): `ItemEntity` (`list_id`, `text`,
`category_id`, `description`, `due_date`, `due_time`, `repeat`, `assignee_id`, `done`, `done_by_id`, `done_at`, `creator_id`, `created_at`),
`DueDate` (a record of the day and the optional time of day, `NONE` for no Due date), `Repeat` (enum `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`), `ItemRepository`,
`ItemRequest` (text 1–1000 code points after trim, description ≤ 10000 or blank = none) → `ItemDetails`;
`ItemService`, the `item` `SyncableTable`:

- `apply`: a known Item: deleted → `IGNORED`; its List not visible to the Member →
  `list.not_found`; upsert merges `text` / `description` over the stored ones and validates (`listId`
  naming another List → `validation.failed`), then sets Done when it carries `done`
  (`ItemEntity.markDone`), delete soft-deletes. An unknown Item: delete →
  `IGNORED`; upsert needs `listId` (`required` / `value.invalid`), whose List must exist and be
  visible (`list.not_found`, `params.listId`), deleted List → `IGNORED`; then `text` required. A
  create sets the Creator (`operation.memberId()`) and `createdAt`, and may carry `done`.
- Done (`done`, read with `Operation.bool`: a non-boolean is `value.invalid`, `null` is
  `required`): `ItemEntity.markDone(done, memberId, now)` sets `done_by_id` and `done_at` when it
  turns true and clears them when it turns false; the same value changes nothing, so Hibernate
  writes no UPDATE and the Version stays (S3). `done_by_id` / `done_at` are never written by an
  operation.
- Category (`categoryId`, when carried; `ItemEntity.moveTo`): `null` is the Unnamed category; a
  UUID must name a Category of the Item's own List, which must be `SHOPPING`, else
  `item.category_not_found` (`params.categoryId`); a deleted one is stored as `null`.
- Due date (#84; `dueDate`, `dueTime`, when either is carried; `ItemService.dueDate` →
  `ItemEntity.due(DueDate)`): columns `DATE` and `TIME`, mapped as `LocalDate` / `LocalTime`,
  wall-clock values that never pass through a time zone. The carried fields are merged over the
  stored `DueDate`; a `dueDate` of `null` drops the stored time. Then, in this order:
  `item.list_not_todo` (`params.listId`) unless the List is `TODO`; `validation.failed` /
  `value.invalid` for a day that isn't ISO `YYYY-MM-DD` (`FieldErrors.date`) or a time that isn't
  strict `HH:mm` (`sync.TimeOfDay`; the one `HH:mm` format, which the pull writes too);
  `item.due_time_without_due_date` when a time is left without a day. An upsert carrying neither
  field leaves the Due date alone on every kind of List.
- Repeat (#86; `repeat`, when carried; `ItemService.repeat` → `ItemEntity.repeat`): column
  `repeat` (`VARCHAR`, `@Enumerated(STRING)`), one of `Repeat` by its exact name or `null` for
  none, checked against the Due date the same operation leaves. In this order:
  `item.list_not_todo` (`params.listId`) unless the List is `TODO`, even for `null`;
  `validation.failed` / `value.invalid` for any other value (`HOURLY`, `weekly`, `""`, a number);
  `item.repeat_without_due_date` for a Repeat on an Item left without a Due date (none stored, or
  `dueDate: null` in the same upsert). An upsert not carrying the field keeps the Repeat, unless
  it leaves the Item without a Due date: then the Repeat goes too.
- Next occurrence (#87, ADR-0009; `ItemService.save` → `ItemEntity.nextOccurrence`): when an
  upsert turns Done true (a change from false to true, or a create carrying `done: true`) and
  leaves a Repeat, the same operation clears the Done
  Item's Repeat and saves a new open `ItemEntity` (id `UUID.randomUUID()`, the one Item id the
  server makes) with the same List, text, Description, Assignee, Repeat, time of day and Creator,
  created now. Its day is `Repeat.next(oldDay, today)`: one period on (`plusDays` / `plusWeeks` /
  `plusMonths` / `plusYears`, which clamp to the month's last day), repeated from the clamped day
  until after today. Today is `LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault())`: the
  JVM's default zone is the installation's, from the container's `TZ`
  ([`deployment.md`](deployment.md)); no new setting. Done set to its current value is no turn, so
  a second tick adds nothing. Tested by
  `lists.ItemRepeatCopySyncTest`, with today fixed by a `TestClock` (Testing) so the test and the
  server agree on it at any hour: the month-end cases start from a past 31 January or 29 February,
  whose next occurrence is the first 28th after today.
- Assignee (#85; `assigneeId`, when carried; `ItemService.assigneeId` → `ItemEntity.assignTo`):
  column `assignee_id` (→ `member`), a Member's id or `null` for nobody. In this order:
  `item.list_not_todo` (`params.listId`) unless the List is `TODO`, even for `null`;
  `validation.failed` / `value.invalid` for a value that isn't a UUID; `null` is then accepted on
  any Todo list (on a Private one it changes nothing, so the Owner's other device removing an
  Assignee while the List is made Private is not rejected); `item.assignee_on_private_list`
  (`params.listId`) for a Member on a `PRIVATE` List; `item.assignee_not_found`
  (`params.assigneeId`) when `family.Members.byId` finds no Member (none, or a removed one). An
  upsert not carrying the field leaves the Assignee alone. Making the List Private removes it
  (`ListService`, above).
- Item history: a create, a changed `text`, and Done → open each call `ItemHistoryService.used(list,
  text, now)` in the same operation (below). A delete never touches the history.
- `changesSince`: `listId`, `text`, `categoryId`, `description`, `dueDate` (`YYYY-MM-DD`),
  `dueTime` (`HH:MM`), `repeat`, `assigneeId`, `done`, `doneById`, `doneAt`, `creatorId`, `createdAt`; a tombstone for a deleted Item and for one whose List the Member may
  not see (`VisibleLists.rowsVisibleTo`).

Categories are in the same package too: `CategoryEntity` (`list_id`, `name`, `position`),
`CategoryRepository` (`markDeletedInList`, `bumpVersionsInList`), `CategoryRequest` (name 1–100
code points after trim, `position` a finite number, both required) → `CategoryDetails`;
`CategoryService`, the `category` `SyncableTable`:

- `apply`: a known Category: deleted → `IGNORED`; its List not visible → `list.not_found`; upsert
  merges `name` / `position` and validates (`listId` naming another List → `validation.failed`);
  delete soft-deletes it and moves its Items, Done ones included, to the Unnamed category in the
  same transaction (`ItemRepository.moveToUnnamedCategory`, a bulk UPDATE, so they get new
  Versions; #72). An unknown one: delete → `IGNORED`; upsert needs `listId`, whose List must
  be visible (`list.not_found`); a deleted List → `IGNORED`; then validation, then
  `category.list_not_shopping` (`params.listId`) unless the List is `SHOPPING`. Any Member who
  sees the List may write.
- `changesSince`: `listId`, `name`, `position`; a tombstone for a deleted Category and for one
  whose List the Member may not see.

Item history is in the same package: `ItemHistoryEntity` (`list_id`, `normalized_name`, `name`,
`last_used_at`; the server makes the id), `ItemHistoryRepository` (`findByListIdAndNormalizedName`,
`markDeletedInList`, `bumpVersionsInList`), `ItemHistoryService`, the `item_history`
`SyncableTable`:

- `apply` (#78): an upsert is `sync.read_only`. A delete: unknown or deleted row → `IGNORED`;
  its List not visible → `list.not_found`; else `ItemHistoryEntity.markDeleted()` (soft delete).
- `used(list, name, at)`: only for a `SHOPPING` List; upserts the row of the List and the name
  trimmed and lower-cased (`ItemHistoryEntity.normalize`), setting the latest spelling and
  `last_used_at`, and reviving a deleted row (`ItemHistoryEntity.used` clears `deleted`): a later
  use beats an earlier delete. Called by `ItemService` inside the push's operation, so it rolls
  back with it. (A List's deleted history is never revived: nothing is written in a deleted List.)
- `changesSince`: `listId`, `name`, `lastUsedAt`; a tombstone for a deleted row and for one whose
  List the Member may not see.

### `notifications`

Push messages (spec #104). Ticket #107 built the module's base: the Notifications switch's effect,
push subscriptions and the push gateway. #109 added Batches and the scheduler step, #110 Reminders,
#111 Mute, #121 Announcements (spec #120), #136 the dose Notification (spec #128), #196 Idea
Notifications (spec #189).

- **`Pushes.sendTo(memberId, payload, ttl, urgency)`** (public) is the one way out: if the
  Member's Notifications switch is on (`family.Members.notificationsEnabled`), it sends the payload
  to each of their live subscriptions, one push each, outside any transaction. `GONE` deletes the
  subscription; `FAILED` is logged and not retried. Turning the switch off keeps the
  subscriptions. Callers decide recipients and payloads. `Pushes.send(PushMessage)` sends one
  message that way and logs a failure that throws (a database call on the way out), so a caller
  sending several (the scheduler step, the dose Notification) loses only that one.
- **`PushGateway`** (public, the test seam): `send(subscription, payload, ttl, urgency)` →
  `DELIVERED | GONE | FAILED`, never throws. The real one, `notifications.push.WebPushGateway`, has
  `nl.martijndwars:web-push` build the request (VAPID `Authorization`, payload encrypted as
  `aes128gcm`, the encoding Safari accepts; `TTL`, `Urgency` headers) and sends it with the JDK's
  `HttpClient` (30 s timeouts), so neither of the library's HTTP clients is on the classpath. 404
  and 410 are `GONE`; any other non-2xx, a timeout or an error is `FAILED`. Its constructor checks
  that the two keys are one pair. `WebPushGatewayTest` drives it against a stand-in push service on
  a local port. Tests replace it with `FakePushGateway` (see Testing).
- **Subscriptions** (`notifications.push.PushSubscriptions`, `JdbcTemplate` on
  `push_subscription`): a row per endpoint with its keys, its Member and the key of the session
  that registered it (`session_primary_id`, a foreign key to `spring_session` with
  `ON DELETE CASCADE`). So logout, the expired-session cleanup and a password reset ending every
  session delete it with no code of their own. Sessions are `family`'s: `notifications` reads
  them only through `family.Sessions` (`keyOf(sessionId)`, `liveKeysOf(memberId)`), never by SQL
  (M2); the foreign key is the one schema link. A row counts for sending only while its session is
  unexpired by the app's `Clock` and still logged in as its Member: logging in as the other Member
  on the same device keeps the session's key.
- **`PushController`** (`/api/push`, `@ConditionalOnWebApplication`): `GET /vapid-public-key`;
  `POST /subscriptions` upserts by endpoint (`INSERT … ON CONFLICT`) for `Members.current()` and
  this request's session, so posting again is a no-op and posting an endpoint the other Member
  registered moves it; `DELETE /subscriptions` deletes the caller's own row with that endpoint
  (another Member's or an unknown one: no-op). `SubscriptionRequest` validates the body:
  `endpoint` an `https` URL with a host, at most 2048 characters (`required`, `too_long`,
  `value.invalid`); `keys.p256dh` base64url of a 65-byte uncompressed point and `keys.auth` of 16
  bytes (`required`, `value.invalid`). `expirationTime` is ignored.
- **`NotificationsProperties`** (`notifications.push`): the VAPID settings and
  `reminderMorningTime` (see Configuration).
- **Recording a Batch** (`notifications.batch.BatchRecorder`, `@EventListener`, synchronous): each
  `lists.ItemAdded` and `ItemAssigned` goes into the pending Batch of (actor, List) in the push
  operation's transaction, so a rejected or rolled-back operation records nothing.
  `PendingBatches` (`JdbcTemplate`, V17) upserts the `pending_batch` row (first and last change
  times; a new change moves only the last) and the `pending_batch_item` row: an Item keeps its
  first place, `added` only turns on, a later Assignee replaces an earlier one. Assigning yourself
  is never recorded (it neither adds to a Batch nor delays it). Both events carry the operation's
  `via` (spec #167 "Notifications through an Assistant", ticket #175), and V36's
  `pending_batch.via` keeps it: a change through an Assistant sets it, the last Assistant winning,
  and a change from a device leaves it (`COALESCE`), so a Batch with mixed origins is through an
  Assistant if any of its changes was. The assigned Item's List comes
  from `Lists.items`. V17's foreign keys to `member`, `list` and `item` are schema links only
  (Lists, Items and Members are soft-deleted, so they never block a delete): `notifications`
  reads those tables only through `lists.Lists` and `family.Members`, never by SQL (M2).
- **The scheduler step** (`SchedulerStep.run()`, public): one transaction stores the run's time
  (`notifications.schedule.StepRuns`, the single `scheduler_step` row, locked `FOR UPDATE`; it
  hands back the previous run's time, where the Reminders' window starts), finds the due Reminders,
  takes the due Batches out of the database (`PendingBatches.takeDue`, `FOR UPDATE SKIP LOCKED`,
  then deleted; due when the last change is `QUIET` = 2 minutes old or the first `LONGEST` = 10
  minutes old, constants; `Batches` turns them into Notifications) and records the catalog's new
  Announcements. All come back as `PushMessage`s (recipient, payload, urgency, TTL: each message
  carries its own, `PushMessage.notification` `NORMAL` 24 h, `reminder` `HIGH` 24 h,
  `announcement` `NORMAL` 7 days); after the commit each goes out through `Pushes.send` with its
  TTL and urgency, Notifications first, then Reminders, then Announcements in catalog order. A
  push that throws (a database call on the way out) is logged and costs only itself; the rest of
  the step is still sent. A crash between the commit and the sending loses those pushes rather
  than sending them twice.
  `notifications.schedule.SchedulerConfig` runs it at second 0 of every minute (`@Scheduled(cron
  = "0 * * * * *")`), in the web app only (`@ConditionalOnWebApplication`, so no operator
  command runs it) and unless `notifications.scheduler.enabled` is `false` (the tests' setting).
- **Sending a Batch** (`notifications.batch.Batches`), everything decided at send time: nothing
  when the List is gone or Private (a Child list is Shared). Recipients are `ListSummary.seenBy`
  but the actor; `Pushes.sendTo` leaves out those whose switch is off. Additions are the added
  Items that still exist (open or Done), in the order added; a recipient's assignments are the
  Items recorded as assigned to them that still exist and still have them as Assignee. A recipient
  with neither gets nothing. One push per recipient and Batch; several due Batches are separate
  pushes. The payload is the `notification` of the contract in `web/src/serviceWorker/pushPayload.ts`
  (frontend.md "PWA"): `actorName`, `actorGrammaticalGender` (`family.MemberSummary`; always
  sent, the column is `NOT NULL`),
  `listName`, `listKind`, `itemNames` (the first three, `Batches.NAMED_ITEMS`: the server alone
  decides how many are named), `addedCount`, `assignedCount`, `assignedItemName` (when exactly
  one), `via` (the Batch's Assistant; left out, `@JsonInclude(NON_NULL)`, when none), `url`
  `/lists/:id`. Each payload is a record whose constant `type` is a `@JsonProperty`
  method; `notifications.push.PushPayloads` writes it as JSON for both Notifications and
  Reminders, and builds both screen URLs (`listUrl`, `itemUrl`). Tested by
  `notifications.BatchesTest`, `BatchesSurviveRestartTest` and `SchedulerScheduleTest`; `via` end
  to end, an Assistant's `add_items` over `/mcp`, by `mcp.McpNotificationsTest`.
  A recipient who Muted the List (`notifications.mute.Mutes.mutedBy`, a live Mute at send time)
  gets no additions, only their assignments; a Batch pending when the List is Muted loses its
  additions for them, with nothing else to do.
- **Mute** (`notifications.mute`, V18, ticket #111): the syncable `mute` table, a Member's
  «Без уведомлений» on one Shared list, as in "Adding a syncable table": `Mute`,
  `MuteRepository`, `MuteService` (the `SyncableTable`; rules in [`sync.md`](sync.md), pulled only
  by its own Member). It listens for `lists.ListUnshared` and soft-deletes the List's Mutes in
  that push operation. `Mutes` (a bean) answers `Batches`. Tested by `notifications.MuteSyncTest`
  and `BatchesTest`.
- **Announcements** («Что нового», spec #120, ticket #121; `notifications.announcement`): the
  catalog is `AnnouncementCatalog` (public, the test seam): the entries `{id, title, body, url?}`
  in sending order. The real bean, `ResourceAnnouncementCatalog`, reads
  `src/main/resources/announcements.json` once at startup (deployment.md "Adding an Announcement
  to a release"); tests put a `@Primary` one of their own. `Announcements.takeNew(now)` runs
  in the step's transaction: for each entry `SentAnnouncements.recordIfNew` inserts an
  `announcement_sent` row (V19, `id` primary key, `ON CONFLICT DO NOTHING`), and an entry whose row
  is new becomes one `PushMessage.announcement` per Member (`family.Members.all()`; Children are not
  Members). `Pushes.sendTo` leaves out those whose switch is off, and they never get that one, even
  after turning it on. Mute does not apply. On the first step ever (`StepRuns` has no previous run,
  the Reminders' marker) `SchedulerStep` drops the pushes `takeNew` returns, so every entry is
  recorded and nothing is sent, and a new installation gets none
  of the old ones; the release that introduced Announcements shipped an empty catalog for the same
  reason on existing ones. A row is never deleted: a second step, a restart or a rollback and
  redeploy never sends an entry again, and a failed push still counts as sent. The payload is the
  `announcement` of the contract in `web/src/serviceWorker/pushPayload.ts`: `title`, `body` as
  written, `url` (`Announcements.HOME_URL`, `/`, when the entry has none), the one payload with
  texts (frontend.md "PWA"). Tested by `notifications.AnnouncementsTest`, which starts a second app
  on its database for the restart.

- **Reminders** (`notifications.reminder.Reminders`): a step sends a Reminder for each open todo
  item whose due moment is after the previous step and at or before now (`lists.Lists.dueBetween`:
  the Due date at its time, or at `REMINDER_MORNING_TIME` without one, in the installation's
  `TZ`). After downtime the window starts at the stored time, but never more than `CATCH_UP` = 24
  hours back; older Reminders are dropped. Before the first step ever ran (`last_run_at` null, a
  fresh database or the first start after V17) the window is empty, so an upgrade does not send a
  day's worth of old Reminders. There are no per-Item jobs and nothing records what was sent:
  each due moment falls into exactly one window, so a Due date reminds once, a Due date moved to a
  later moment reminds again then, one set to a moment already past never reminds, an item Done
  before its moment is not open, and the Repeat copy reminds at its own Due date. Recipients: the
  Assignee alone, otherwise `ListSummary.seenBy` (the Owner of a Private list, every Member for a
  Shared or Child one; a Private list's Items have no Assignee); `Pushes.sendTo` leaves out those
  whose switch is off. Mute does not apply. An Item of a Goal list (spec #151, #159) is left out
  by `dueBetween` unless `lists.GoalListGoals.checkpointsRemind(goalId)`: its Goal is ACTIVE and its
  Member's Goals switch is on (`goals.GoalsOfGoalLists`); its window passes meanwhile, so it is
  not sent later, even once the Goal is ACTIVE again (`notifications.GoalListRemindersTest`). The payload is the `reminder` of the contract in
  `web/src/serviceWorker/pushPayload.ts`: `itemName`, `listName`, `dueDate` (`YYYY-MM-DD`),
  `dueTime` (`HH:mm` or `null`), `url` `/lists/:id/items/:itemId`. Tested by
  `notifications.RemindersTest`, which runs with `REMINDER_MORNING_TIME=08:30` (so the setting is
  seen to be read) and switches the JVM's default zone for one test (so `TZ` is).
- **The month Reminder** (spec #151, #163; also `Reminders`): its moment is the 1st of every month
  at `REMINDER_MORNING_TIME` in the installation's `TZ`, and it is sent when that moment falls in
  the step's window, the same window as above: so once a month, caught up for 24 hours after
  downtime, and nothing records what was sent. Recipients: `notifications.UnratedMonths.membersToRemind(month)`
  for the month just ended, which `goals.UnratedMonthsOfGoals` answers with the Members whose Goals
  switch is on and who have no live Area rating for it; `Pushes.sendTo` leaves out those whose
  Notifications switch is off. The payload is the `monthReminder` of the contract: `month`
  (`YYYY-MM`) and `url` `/goals/reviews/YYYY-MM` (`PushPayloads.monthlyReviewUrl`); the worker writes
  «Итоги месяца» / «Пора оценить ноябрь». This departs from the spec, which had the server send
  `{title, body, url}` with the Russian text and no new push kind: CODING_STANDARDS I1 keeps
  natural-language text out of the backend, so the month travels as a code like every other
  Reminder, and its worker ships in the same release (deployment.md "Adding an Announcement to a
  release", the exception to "Empty catalog first"). Sent as a Reminder (`PushMessage.reminder`: high
  urgency, a day's TTL). Tested by `notifications.MonthReminderTest`.
- **The dose Notification** (spec #128 "Notification", ticket #136;
  `notifications.dose.DoseNotifications`): `medical` publishes `MedicineDoseLogged(childId,
  illnessId, byMemberId, via)` when a push operation creates a `MEDICINE_DOSE` on a Child's card (not
  for an edit, a Member's card, another kind, a dose ignored for a deleted Illness, a dose dated
  more than a day back, or a quiet operation: an Assistant import, #179). "More than a day back"
  is `IllnessEventService`'s rule for every push, a device's or an Assistant's: the dose's date
  and time as written (an untimed one at the end of its day) before now − 24 h in the
  installation's zone (`InstallationTime.now`; `DoseNotificationTest`). `via`
  (the Assistant, `null` from a device) goes into the payload as `via`, left out when `null`. A
  `@TransactionalEventListener` (after commit, so a rolled-back push sends nothing; once per
  commit, so sent once) reads the recipients and payload and hands the sends to the class's own
  single-thread executor (`dose-push`, a daemon, as `sync`'s `LiveUpdates` has for heartbeats), so
  a slow push service (the gateway's 30 s timeouts) never delays the sync answer. One thread sends
  them one at a time in the order the doses were logged. Not batched, not through the scheduler
  step (that would wait up to a minute), Mute does not apply. Recipients: `family.Members.all()`
  but the actor; `Pushes.sendTo` leaves out those whose switch is off. One
  `PushMessage.notification` (`NORMAL`, 24 h) per recipient and dose; a push that throws is logged
  and costs only itself (the sync push already succeeded). As with the step, a crash or stop
  before a queued push is sent loses it rather than sending it twice. Nothing is sent
  when the actor or the Child is gone by then (`family.Children.name`). The payload is the `dose`
  of the contract in `web/src/serviceWorker/pushPayload.ts`: `actorName`, `actorGrammaticalGender`,
  `childName`, `url` (`PushPayloads.childIllnessUrl`, `/children/:id/medical/illnesses/:illnessId`);
  never the Medicine or the amount. A dose logged offline notifies when its push reaches the
  server. Tested by `notifications.DoseNotificationTest`.
- **Idea Notifications** (spec #189 "Notifications", ticket #196;
  `notifications.idea.IdeaNotifications`): `ideas` publishes three events inside the push
  operation. `IdeaProposed(ideaId, ideaTitle, byMemberId, via)` when an Idea is created (not for an
  edit); `IdeaCommented(ideaId, ideaTitle, ideaAuthorId, participants, text, asksAuthor, declines,
  byMemberId, via)` for each new comment, `participants` the author and every Member who has
  commented, the writer included, each once; `IdeaStatusChanged(ideaId, ideaTitle, ideaAuthorId,
  status, byMemberId, via)` when a push moves an Idea to another status (not the same one again, and never
  for the `declined` a declining comment sets: its `IdeaCommented` tells that). `via` is the
  operation's Assistant, `null` from a device: the Ideas tools' writes (#197) carry it, so each
  of their pushes says «<Имя> через Claude» (`mcp.McpIdeasToolsTest`). Each is
  handled as the dose Notification is: a `@TransactionalEventListener` after the commit reads the
  actor (`family.Members.byId`; gone, nothing is sent) and hands the sends to the class's own
  single-thread executor (`idea-push`), in the order the changes were made. Sent at once, never
  batched, Mute does not apply, never to the actor; `Pushes.sendTo` leaves out those whose switch
  is off. Recipients: a new Idea, `family.Members.developers()` (the Developer switch on);
  a comment, every participant, where the Idea's author gets `question` for a Question to the
  author and `decline` for a declining comment (one push, the reason as its text) instead of
  `comment`; a status change, the author. One `PushMessage.notification` (`NORMAL`, 24 h) per
  recipient and event. The payload is the `idea` of the contract in
  `web/src/serviceWorker/pushPayload.ts`: `event` (`new`, `comment`, `question`, `decline`,
  `status`), `actorName`, `actorGrammaticalGender`, `ideaTitle`, `text` (the comment, cut by the
  server at 120 code points with «…», `IdeaNotifications.cut`, measured by `ideas.TextLimit.fits`: a 4000-character comment would not
  fit a push's 4 KB; left out for `new` and `status`), `status` (the wire name, for `status`
  only), `via` (left out when `null`), `url` (`PushPayloads.ideaUrl`, `/ideas/:id`). Tested by
  `notifications.IdeaNotificationsTest` (three Members, who gets each push and who does not).

### `medical`

Medical cards (spec #128, tickets #129, #130, #131, #132, #133, #136): everything goes through the
sync push and pull, except uploading and downloading a Document's file (`/api/documents`); the one
public API is the event `MedicineDoseLogged`, published by `IllnessEventService`
for a new dose on a Child's card, never for an edit, a move or a quiet operation (#179) (`notifications` sends the dose
Notification), and the read `MedicalCards` (below). A card is not a row: `illness` and `illness_event` rows name their person. The
Family's Medicines (`medicine`) belong to no card: every Member sees them.

- `Person(memberId, childId)`: exactly one is set. The one place of the visibility rule:
  `visibleTo(viewer)` (a Child's card: every Member; a Member's: that Member) and `notFound(…)`,
  the `medical.not_found` rejection.
- `IllnessService` (the `illness` `SyncableTable`): an operation on a row the pusher can't see is
  `medical.not_found`; creating checks the person (not another Member, a Child that exists) and
  stamps `createdAt` from the `Clock`; an edit renames and describes (#131), ends or resumes (`ended`) and moves (`position`)
  (#132), and refuses a different `kind` (`value.invalid`: the kind is fixed at creation); a delete also soft-deletes its events
  (`IllnessEventRepository.markDeletedOfIllness`); `onChildDeleted` (`ChildDeleted`) soft-deletes
  the Child's events and Illnesses in two bulk updates; `changesSince` leaves out, without
  tombstones, the rows of cards the Member can't see.
- `IllnessEventService` (`illness_event`): the event's card is its Illness's; validation by kind
  (sync.md, Push), one `details(operation, current, errors)` for a new event and an edit (the
  carried fields over the stored ones, read through `Carried`, #131); a move checks the target
  Illness has the same `Person` (a move to a deleted one is `ignored`); a Condition takes Note
  events only (`requireConditionTakesNote`: a dose or Temperature added or moved into one is
  `illness.condition_takes_notes_only`); only a new dose publishes
  `MedicineDoseLogged`; `changesSince` loads the changed events' Illnesses (`findByIdIn`, deleted
  ones included) and leaves out those the Member can't see. A dose's `medicineId` must name a
  Medicine that exists, deleted or not, else `medical.not_found` (`params.medicineId`,
  `Medicine.notFound`); `MedicineService.forDose` swaps a merged Medicine for its survivor.
- `MedicineService` (`medicine`, #130): an upsert creates or renames (`name` required, trimmed);
  a rename to a name another Medicine that isn't deleted has, ignoring case, is
  `medicine.duplicate` (`MedicineRepository.findNamed`; the partial unique index on `lower(name)`
  backs it up), while a create with such a name is stored deleted, merged into that Medicine
  (`Medicine.mergeInto`, column `merged_into`), and `ignored`: the doses naming it are applied
  naming the survivor ([sync.md](sync.md#push-the-only-write-path)). A
  delete soft-deletes it only. `changesSince` sends every changed Medicine as a row with `name` and
  `deleted`, **never a tombstone**, so past doses keep its name on every device.
- **Documents** (#133): `DocumentService` is the `document` `SyncableTable` and the upload and
  download behind `DocumentsController` (`/api/documents`, the one REST part of the module).
  `upload(uploader, Upload)` checks the fields (`FieldErrors`), a retry (an id already there
  answers that Document, stores nothing; a deleted one, or one on another Member's card, is
  `medical.not_found`), the card (`memberId` the uploader's own, `childId` a Child that is there,
  `illnessEventId` an event, not deleted, of an Illness on the same card that carries no Document
  but the one `replaces` names (#134: that one is soft-deleted in the same transaction, its file
  after the commit, so a sheet replaces an event's Document in one request), else
  `document.event_has_document` 409 (one the uploader didn't know of, e.g. just added on another
  device), so the partial unique index is never what refuses
  it), the size (the multipart `max-file-size`, 20 MB, `document.too_large`
  413) and the type by content (the enum `DocumentType.of`: `%PDF-`, JPEG, PNG,
  an ISO base media `ftyp` box with a HEIC or HEIF brand; else `document.unsupported_type` 415).
  It then stores the file and inserts the row in a `TransactionTemplate` under the `FamilyLock`
  (live updates go out), checking again; when that refuses it (the event deleted meanwhile, or
  given a Document), the stored object is deleted before the error answers, unless a Document
  with that id exists. `file(reader, id)` answers the decrypted bytes with the
  stored `contentType` and a name (the title and the `DocumentType` extension),
  sent as `Content-Disposition: attachment` (a browser opening the URL itself downloads it rather
  than showing it as a page of the site): a deleted or invisible Document is `medical.not_found`
  (`params.documentId`), a missing object `document.file_missing` (404). Through sync an upsert
  edits `title`, `date`, `description` (an unknown id is `medical.not_found`: only the upload
  creates); a delete, `deleteOfEvent` (called by `IllnessEventService` when it deletes an event,
  #134), `deleteOfIllness` (by `IllnessService` when it deletes an Illness: its events' Documents,
  `DocumentRepository.markDeletedOfIllness`) and `onChildDeleted`
  (`DocumentRepository.markDeletedOfChild`) register a
  `TransactionSynchronization` that deletes the files after the commit, each only when its row is
  then deleted (a rejected operation's savepoint may have undone it).
- **File store** (spec #128 "File store port", ADR-0010): `FileStore` is `put`, `get` (empty when
  missing) and `delete` by object key, holding bytes it never reads; `Document.objectKey(id)` is
  `documents/<id>`. `DocumentFiles` sits above it: AES-256-GCM with `DOCUMENTS_ENCRYPTION_KEY`, a
  random 12-byte nonce per file stored in front of the ciphertext, the object key as associated
  data; its `delete` logs a failure and never throws. Implementations: `FolderFileStore` (a file per
  object under `DOCUMENTS_FOLDER`, written to a temporary file and moved into place), the tests'
  `InMemoryFileStore`, and `S3FileStore` (production, #135: Cloudflare R2 through the S3 API, path-style
  addressing, region `auto`; a missing object is empty, any other failure throws). `DocumentsConfig`
  selects the folder when `DOCUMENTS_FOLDER` is set, otherwise the bucket.
- `DocumentUploads` (#180), implemented by `DocumentService`: the app's own upload for a file whose
  bytes arrived another way (an Assistant's PUT): the same checks, storage and row, on the
  uploader's own card or a Child's, on no Illness event, and only of `ASSISTANT_TYPES` (PDF, JPEG,
  PNG: a HEIC is `document.unsupported_type`); answers the id and
  Version. `maxSize()` is the multipart limit (20 MB). A sync upsert then puts the Document on an
  event once (`illnessEventId`, sync.md, Push).
- `MedicalCards` (#178), the public read for an Assistant (`mcp`), implemented by
  `MedicalCardReads`: for a viewer, their own card (`childId` `null`) or a Child's that is there
  (else `medical.not_found`, `params.person`, which is also what another Member's id gets): `history`
  (Illnesses by their latest event, newest first; Conditions by `position`; each with its events
  by date and time, a dose with its Medicine's name, an event with its Document's id; and the
  Family's Medicines that aren't deleted, by name), `documents` (newest first, each with its
  Illness event and that event's Illness) and `document` (one the viewer sees, with its decrypted
  file; `medical.not_found` or `document.file_missing` as the download), and `illness` (#179: an
  Illness or Condition the viewer sees and that isn't deleted, with its card's `childId`, kind, name
  and `ended`; else `medical.not_found`, `params.illnessId`), and `records` (#180: the state of
  records by id, each an Illness, an event or a Document on a card the viewer sees, deleted ones
  included: `table`, Version, `deleted`, `childId`, what it is `on` (an event's Illness, a Document's
  event) and what it `holds` that isn't deleted (an Illness's events, an event's Document), for
  `undo_import`). Kinds are lower-case codes
  (`illness`, `condition`, `medicine_dose`, `pdf`…); deleted rows are left out.
- Tested by `medical.MedicalCardSyncTest`, `medical.MedicineSyncTest`, `medical.DocumentsTest`
  (the upload and download, retries, limits, types, visibility, editing, deletion and the Child
  cascade removing files), `medical.DocumentUploadOverHttpTest` (on a real port: the multipart
  limit, no plaintext in the temporary folder), `medical.DocumentsConfigurationTest` (the key, the
  folder store, the required `DOCUMENTS_S3_*` values, the bucket store end to end against MinIO) and
  `medical.S3FileStoreTest` (put, get, delete, a missing key, a failing store, against MinIO).

### `goals`

«Цели и сферы» (spec #151; tickets #154, the Goals switch, #155, Life areas, #156, Area ratings,
#157, Goals, #158, Goal lists and By tasks, #160, Habits and Check-ins, and #161, From habit). Every row of the module belongs to one Member and
carries `memberId`. The Goal list itself lives in `lists` (see there); `goals → lists` only.

- `Owner(memberId)`: the one place of the visibility rule, as `medical.Person` for a Member's card:
  `visibleTo(viewer)` (only its Member) and `notFound(param, id)`, the `goals.not_found` (404)
  rejection. Every entity of the module is an `OwnedRow` (`owner()`), whose two static helpers
  every `SyncableTable` of the module applies: `OwnedRow.ofPusher(findById(id), operation,
  param)` rejects another Member's operation on a row, and `OwnedRow.visibleTo(rows, memberId)`
  filters the pull (another Member's rows are left out entirely, no tombstone).
- `ParentRows` is the lookup of a row other rows hang on, shared by `LiveLifeAreas` (a Life area:
  Area ratings, Goals, Habits) and `LiveHabits` (a Habit: Check-ins, From-habit Goals), both
  repository-backed, so no service depends on another for them: `visible(id, memberId)`, the
  Member's row, deleted or not, else `goals.not_found` with the parent's id; `deleted(id)`, whether
  a child row deleted with it stays deleted (an Area rating rated again, a Check-in checked in
  again: `ignored`). `CarriedOrKept` picks each field an upsert of a Goal or Habit writes (the
  operation's when it carries it or the row is new, else the kept one); `WholeNumbers.isWhole` is
  the whole-number check of a rating, a year and a count; `YearMonthConverter` stores a month
  (`area_rating.month`, `monthly_review.month`) as `YYYY-MM` text while entities and repositories
  use `YearMonth`.
- Delete handling: Life areas, Goals and Habits are delete-wins (`Outcome.deleteWins`); Area
  ratings, Check-ins and Monthly reviews have name-based ids (sync.md "Client UUIDs"), so the same
  id comes back when the Member rates, checks in or answers again, and they use
  `Outcome.upsertRestores` instead: an upsert restores a deleted one, unless its parent is deleted
  (`ParentRows.deleted`).
- The Goals switch: `PUT /api/goals/switch` `{enabled}` → `{enabled}` (`GoalsSwitchController`,
  online only, S4 exception, like the Notifications switch). `GoalsProfileService.turn` takes the
  `FamilyLock`; the first time on creates the Member's `goals_profile` row (its id the server's: no
  client creates one; a partial unique index on `member_id` backs "one per Member"); later calls
  switch `enabled`, and off with no row creates nothing. Idempotent; turning it off deletes nothing.
  It is not a `member` column, because `member` rows go to every Member. Turning it on while the
  profile's `areasSeeded` is not set creates the starter Life areas (`LifeAreaService.seed`: the
  nine of `STARTER_SET` at positions 1–9, server ids, no Anchors) and sets it, in the same
  transaction (#155): enabling again, or from two devices, creates nothing, and Life areas the
  Member deleted never come back.
- `GoalsProfileService` is also the pull-only `goals_profile` `SyncableTable` (`memberId`,
  `enabled`, `areasSeeded`): any push on it is `sync.read_only`, or `goals.not_found` on another
  Member's.
- `LifeAreaService` (`life_area`, #155): an upsert of an unknown id creates the pusher's Life area
  (`name` trimmed and `position` required, `anchor` optional; the Owner from `operation.memberId()`);
  of a known one changes the `name` (required), `anchor` (blank clears it) and `position` it
  carries; a delete soft-deletes it. Delete wins. No limit on their number. Another Member's is
  `goals.not_found` (`params.lifeAreaId`); `changesSince` leaves out another Member's, with no
  tombstone (`memberId`, `name`, `anchor`, `position`). Deleting a Life area soft-deletes its Area
  ratings of every month in the same operation (`AreaRatingService.deleteRatingsOf`, #156) and
  moves its Goals and Habits to «Без сферы» (`GoalService.leaveLifeArea`,
  `HabitService.leaveLifeArea`, #160). `LiveLifeAreas` looks a written Life area up for
  its Member: `visible(lifeAreaId, memberId)` (an Area rating's) is the Member's, deleted or not,
  else `goals.not_found`; `liveOrNone` is the one a Goal or Habit is put in, `null` for none or a
  deleted one. `InstallationDay.today(clock)` is the day the module's date checks use.
- `AreaRatingService` (`area_rating`, #156): the id is the client's UUID v5 of the Life area and
  the month (sync.md "Client UUIDs"), so every device writes a Life area's month as one row (a
  partial unique index on (`life_area_id`, `month`) among live rows backs it) and the last write
  wins. An upsert of an unknown id creates the pusher's rating (`lifeAreaId`, `month` `YYYY-MM`
  and `value` required); of a known one sets only `value` (required), restoring it if it was
  deleted (rated again after «—»), unless its Life area is deleted (`ignored`). Not delete-wins.
  A delete soft-deletes it. `value` a whole number 1–10, else `area_rating.value_out_of_range`;
  the month, also of a change or a delete, the current or the previous one by the injected
  `Clock` in the installation's zone with a day's leeway either way (allowed: the months of
  yesterday and of tomorrow and the month before each), else `area_rating.month_out_of_range`.
  A rating of a deleted Life area is `ignored`; of another Member's or an unknown one
  `goals.not_found` (`params.lifeAreaId`); any operation on another Member's rating
  `goals.not_found` (`params.areaRatingId`). Pull: `memberId`, `lifeAreaId`, `month`, `value`.
- `GoalService` (`goal`, #157): an upsert of an unknown id creates the pusher's Goal (`year`,
  `name`, `status`, `progressKind` required; `why`, `lifeAreaId` optional; `createdAt` from the
  `Clock`). `progressKind` is `NUMBER`, `FROM_HABIT` (#161), `BY_TASKS` (#158) or `NONE` (the
  client counts FROM_HABIT and BY_TASKS); another value is `value.invalid`. A NUMBER Goal needs
  `start` and `target` (`current` starts at `start`, `unit` optional). A FROM_HABIT Goal needs
  `habitId`, a live Habit of the pusher's (none or a deleted one is `goal.habit_required`; another
  Member's or an unknown one `goals.not_found`, `params.habitId`), checked on every upsert, and
  `target`, a whole number of Check-ins from 1 (else `value.invalid`); it stores no start,
  current or unit. A BY_TASKS or NONE Goal stores no numbers. An upsert of a known one changes the fields it carries; a past year's
  Goal stays editable. The year of a new Goal, or a changed one, is this year, or next year from 1
  November (decided after spec #151, frontend.md "Goals"), by the `Clock` in the installation's
  zone with a day's leeway either way (31 October takes next year's), else
  `goal.year_out_of_range`; a carry-over is a new Goal, so it is checked the same way. A NUMBER Goal's `target` ≠ `start` (either direction), else
  `goal.target_equals_start`; a different `progressKind` on a known Goal is
  `goal.progress_kind_immutable`. Becoming ACHIEVED stamps `achievedOn` with the day the device
  sent with it (`achievedOn`, `YYYY-MM-DD` as written, like a Check-in's day: any past day, today
  with a day's leeway, never later, else `value.invalid`; #162), so a Goal achieved offline near
  a month's end counts in the month it was achieved in; without one, the server's date. Staying
  ACHIEVED keeps the day whatever is sent, leaving it clears it (a check constraint keeps the two
  in step). A Life area of another Member's
  or an unknown one is `goals.not_found` (`params.lifeAreaId`); a deleted one leaves the Goal in
  none. Any operation on another Member's Goal is `goals.not_found` (`params.goalId`). A delete
  soft-deletes it (delete wins) and publishes `lists.GoalDeleted`, so its Goal list goes in the
  same operation. `GoalsOfGoalLists` answers `lists.GoalListGoals`: `presence`, the Member's own
  Goal, deleted or not, else unknown; `checkpointsRemind` (#159), whether the Goal is live and ACTIVE and its
  Member's Goals switch is on, for the Reminders of its checkpoints. Deleting a Life area clears `lifeAreaId` on its Goals of every
  year in the same operation (`GoalService.leaveLifeArea`). Pull: `memberId`, `year`, `name`,
  `why`, `lifeAreaId`, `status`, `achievedOn`, `progressKind`, `start`, `target`, `current`,
  `unit` (numbers as JSON numbers, `null` for a NONE Goal; a FROM_HABIT Goal's `target` only),
  `habitId` (`null` but for FROM_HABIT), `createdAt`.
- `HabitService` (`habit`, #160; ADR-0011): an upsert of an unknown id creates the pusher's Habit
  (`name` trimmed, `period` `DAY` | `WEEK` | `MONTH`, `timesPerPeriod` and `createdOn`, a day as
  written, required; `lifeAreaId`, `stopped` and `stoppedPeriods` optional, not stopped by
  default); of a known one changes the fields it carries, never `createdOn`; the server sets
  `createdAt`, the order they are listed in. `timesPerPeriod`, of a new Habit or after any change
  of it or of the period, is a whole number, 1 for DAY, 1–7 for WEEK, 1–28 for MONTH, else `habit.target_out_of_range` (a check constraint backs it). The client
  stops and resumes it: `stopped` and `stoppedPeriods`, a JSON list (`jsonb`) of `{from, to}`
  days, `to` on or after `from`, or `null` while it lasts (else `value.invalid`), which the
  client's Streak skips. A Life area as for a Goal (`liveOrNone`). Any operation on another
  Member's Habit is `goals.not_found` (`params.habitId`). A delete soft-deletes it (delete wins)
  with its Check-ins (`CheckInService.deleteCheckInsOf`, which returns their days) and turns
  every live FROM_HABIT Goal counting it, of every year, into a NUMBER Goal in the same operation
  (`GoalService.countManually`, #161): `start` 0, the same `target`, `current` its Check-ins dated
  in the Goal's year, no `unit` (a unit such as «отметок» would be natural-language text written by
  the server, which I1 rules out; the client writes it in the same push, after the Habit's delete,
  frontend.md "Goals"), `habitId` cleared. That is the only change of a Progress kind,
  made only by the server; the Goal reaches devices through the pull, and a client pushing
  another `progressKind` still gets `goal.progress_kind_immutable`. Pull: `memberId`, `name`,
  `lifeAreaId`, `period`, `timesPerPeriod`, `stopped`, `stoppedPeriods`, `createdOn`,
  `createdAt`.
- `CheckInService` (`check_in`, #160): the id is the client's UUID v5 of the Habit and the day
  (sync.md "Client UUIDs"), so two devices checking in the same day offline push one row (a
  partial unique index on (`habit_id`, `day`) among live rows backs it; a second id for a day
  already checked in is `ignored`). An upsert of an unknown id checks the pusher's Habit in
  (`habitId` and `day` required): any past day, before the Habit's creation too, and today with a
  day's leeway in the installation's zone by the `Clock`; a later day is
  `check_in.day_out_of_range`. An upsert of a known one restores it if unchecked (a live one stays
  as it is), unless its Habit is deleted (`ignored`); it never changes the Habit or day. Not
  delete-wins. A delete (unchecking) soft-deletes it. A Check-in of a deleted Habit is `ignored`;
  of another Member's or an unknown one `goals.not_found` (`params.habitId`); any operation on
  another Member's Check-in `goals.not_found` (`params.checkInId`). Pull: `memberId`, `habitId`,
  `day`.
- `MonthlyReviewService` (`monthly_review`, #162): the id is the client's UUID v5 of the month in
  the Member's id (sync.md "Client UUIDs"), so every device answers a month in one row (a partial
  unique index on (`member_id`, `month`) among live rows backs it; a second id for a month that
  has a live review is `ignored`). An upsert of an unknown id creates the pusher's review (`month`
  `YYYY-MM` required); of a known one sets the answers it carries (Last write wins per field; the
  month never changes), restoring a deleted one with only those answers (not delete-wins; `ignored` when the month
  has a live review under another id). Each
  answer, `worked`, `didnt` and `focus`, is optional, trimmed (blank is none) and at most 2000
  code points (`too_long`). The month, also for a change or a delete, is the current or the
  previous one with a day's leeway (`ReviewableMonth`, shared with `AreaRatingService`), else
  `area_rating.month_out_of_range`. Any operation on another Member's review is
  `goals.not_found` (`params.monthlyReviewId`). Pull: `memberId`, `month`, `worked`, `didnt`,
  `focus`.
- `GoalsOverview` (#176, spec #167), the module's read for other modules (an Assistant's
  `get_goals_overview` and `get_month_review`), implemented by `GoalsOverviewOfGoals`: only the
  Member's own rows, and only while their Goals switch is on, else `goals.disabled` (409, no
  params). `overview(memberId, year)` (`null`: this year): the Life areas in order with Anchors; the year's Goals in the
  hub's order (by Life area, «Без сферы» last, then active, paused, achieved, dropped, then by
  creation), each with its progress (`value` of `target`, `percent`, `ahead` of the Year marker or
  not; `null` for None), its Goal list's id (`listId`) and open steps; the Habits by creation with this
  period's Check-ins and the Streak. By tasks counts the Goal list's open and Done items from
  `lists.Lists.seenBy` (hidden Done items included, as on the web) and reads the open steps with
  `Lists.contents`. `review(memberId, month)`: the month's Area ratings in Life area order with the
  previous month's value, what changed (the web's «Как прошёл месяц»: Habits there by the month's
  end with their Check-ins in it, one stopped all month with none left out; Goals whose
  `achievedOn` is in it; Goal list items Done in it, by the installation's zone) and the three
  answers; a `null` month is the one the review screen opens on (the previous month in days 1–7
  while it has no Area rating, else the current one, web `defaultReviewMonth`). For the write
  tools (#177): `lifeAreas(memberId)`, `goal(memberId, goalId)` (any year, its progress against
  its own year's Year marker), `habit(memberId, habitId)` and `checkedIn(memberId, habitId, day)`;
  another Member's, a deleted or an unknown Goal or Habit is `goals.not_found` (`params.goalId` /
  `habitId`). "Today" is `InstallationDay.today`.
- **Java ports** (spec #167 "Java ports"): `Progress` (Number, By tasks, From habit, `checkInsIn`),
  `YearMarker` and `Streak` (the Streak and `thisPeriod`) are the web's `goalRules.ts` and
  `habitRules.ts` rules in Java, in doubles as the web computes them; `GoalRowIds` (#177) is
  `goalsRows.ts`'s `areaRatingId`, `checkInId` and `monthlyReviewId` over `nameBasedId` (UUID v5,
  SHA-1 of the namespace's 16 bytes and the name in UTF-8), so a server write and a phone's are one
  row. Both sides run the same case
  files, `web/src/features/goals/cases/{progress,yearMarker,streak,nameBasedId}.json` (the web's `it.each`,
  the server's `goals.GoalRuleCasesTest`); a rule change changes the cases, and both sides follow.
  The web stays the source of truth for the UI.
- Tested by `goals.GoalsSwitchTest`, `goals.LifeAreasSyncTest`, `goals.AreaRatingsSyncTest`,
  `goals.GoalsSyncTest`, `goals.HabitsSyncTest`, `goals.CheckInsSyncTest` and `goals.MonthlyReviewsSyncTest` (with a `TestClock`), `lists.GoalListsSyncTest` (the Goal list) and
  `goals.GoalsVisibilityTest`, a parameterized test with one case per module table (a table added
  to the module adds its case to `tables()`), plus the Goal list's `list` and `item` cases (their
  Member field `ownerId` / `creatorId`, the rejection `list.not_found`).

### `ideas`

Ideas «Идеи» (spec #189, ADR-0013): Members' suggestions for the app, written only by the push and
read only by the pull, no REST endpoints.

- `idea` (`IdeaService`, #191): every Member pulls every Idea, a deleted Member's included (its
  `authorId` still names them). An upsert of an unknown id creates it: `authorId` must be the
  pushing Member (else `idea.not_author`), `status` absent or `new` (else `idea.not_new`),
  `title` trimmed and non-blank (`idea.title_blank`), at most 120 code points, `details` trimmed
  (blank is none), at most 4000 (`idea.too_long`); the server sets `createdAt` and
  `lastActivityAt` from the `Clock`. An upsert of a known id carrying `authorId` (only a create
  does) whose `authorId` is the pusher and the stored author, and whose `title` and `details`
  (trimmed, absent is none) are the stored ones, is the create sent again after its answer was lost
  (S3): `APPLIED`, nothing changed, whatever the status has moved to since. Otherwise, an upsert of
  a known one carrying `title` or `details`
  changes them only when the pusher is the author (`idea.not_author`) and the stored status is
  `new` (`idea.not_new`), with the same checks. One carrying `status` (#194) moves the Idea, any
  Member, back too: `new`, `discussing`, `in_progress` or `done`; `declined` is
  `idea.decline_needs_reason` (only a declining comment sets it, #192), other text
  `validation.failed` (`value.invalid`). Title and details are checked against the stored
  status, before the move. A move to another status sets `lastActivityAt` from the `Clock`; the
  same status again changes nothing. One carrying `issueUrl` (#197) sets the issue link, any
  Member, any status, not an activity: an `https://` URL with a host, at most 2000 characters
  (else `validation.failed`, `value.invalid` on `issueUrl`); only an Assistant's `set_idea_status`
  sends it. Anything else an upsert carries is ignored. A create stores the push's `via` (the
  Assistant it came through, `null` from a device; #197). A delete follows
  the author and `new` rules; delete wins. Pull: `authorId`, `title`, `details`, `status`,
  `createdAt`, `lastActivityAt`, `via`, `issueUrl`.
- `idea_comment` (`IdeaCommentService`, #192): an Idea's Discussion, every Member pulls every
  comment. An upsert of an unknown id writes it: `ideaId` required and an Idea that exists
  (`validation.failed`, `value.invalid` otherwise; one of a deleted Idea is `IGNORED`), `text`
  trimmed, non-blank (`required`), at most 4000 code points (`idea.too_long`), `asksAuthor` and
  `declines` booleans (absent is false); the writer is the pushing Member (`authorId` in the
  fields is ignored) and `createdAt` the `Clock`'s. `asksAuthor` from the Idea's author is
  `idea.question_from_author`. Append-only: an upsert of a known id changes nothing (`APPLIED`), a
  delete is `sync.read_only`. Applying it, after saving the comment, the server sets the Idea's
  `lastActivityAt` and, when it `declines`, its status to `declined` (a move, any status), so the
  comment's Version is below the status's. Deleting an Idea (`IdeaService`) soft-deletes its
  comments first (`deleteCommentsOf`). The comment stores the push's `via` (#197). Pull: `ideaId`,
  `authorId`, `text`, `asksAuthor`, `declines`, `createdAt`, `via`. Tested by `ideas.IdeaCommentsSyncTest`.
- `IdeaStatus`: the status as an enum, stored and sent as its lowercase wire name
  (`IdeaStatus.Column`, a JPA converter).
- `Ideas` (#197), the module's read API for `mcp`: `all()` every Idea not deleted, newest
  `lastActivityAt` first, then id, and `byId(id)` (empty for none or deleted), each an `IdeaView`
  with its Discussion oldest first (`CommentView`s with `via`) and `awaitingAnswer()`, computed as
  the web computes it (the latest Question to the author with no later comment by the author).
- Tested by `ideas.IdeasSyncTest` (two Members, with a `TestClock`).
- The Developer switch (#195) is `member.developer` in `family`, not here: the Member's own
  profile field, off by default, changed by `PATCH /api/members/me` `{developer}` and returned in
  the session's `member`, like `notificationsEnabled`; no endpoint changes another Member's.
  Tested by `family.DeveloperSwitchTest`. `family.Members.developers()` lists the Members with it
  on, for the new-Idea push.
- Events (#196, the module's public API): `IdeaProposed` (`IdeaService`, a create),
  `IdeaStatusChanged` (`IdeaService`, a move to another status) and `IdeaCommented`
  (`IdeaCommentService`, a new comment, with the Discussion's participants), published inside the
  push operation after the write; `notifications.idea` sends the pushes (see `notifications`).

### `mcp`

Assistants (spec #167, ADR-0012; ticket #171): the app's own OAuth 2.1 server, through which an
Assistant (Claude, ChatGPT) connects as a Member, the stateless MCP server on `/mcp`, and the
Assistant actions log. It has no public API; nothing depends on it. It reads Medical cards through
`medical.MedicalCards` (#178) and writes them through `sync.Writes` (#179).

- `mcp.oauth`, the OAuth server (Spring Authorization Server 1.5.8, the line for Boot 3.5):
  - `AuthorizationServerConfig`: its `SecurityFilterChain` (Security, below) over Spring's
    endpoints (`/oauth2/authorize`, `/oauth2/token`, `/oauth2/revoke`,
    `/.well-known/oauth-authorization-server`) and the JDBC services. Spring's endpoints the app
    doesn't serve to Assistants (`/oauth2/device_authorization`, `/oauth2/device_verification`,
    `/oauth2/introspect`, `/oauth2/jwks`) answer `404` from a filter at the head of the chain
    (`UnservedEndpoints`: 1.5 has no switch for them; #182). What Spring lacks in 1.5 is added
    there: `iss` on every authorization response, success and error (RFC 9207; the metadata says
    `authorization_response_iss_parameter_supported`); a refresh-token generator and a client
    authentication for public clients (Spring issues none to a client without a secret, and every
    Assistant is one); the metadata's `scopes_supported` (`family`, `medical`, `medical_write`, `offline_access`;
    `Scopes`),
    `registration_endpoint`, `none` as the only method of the token and revocation endpoints (a
    public client revokes with its `client_id` alone), and only the code and refresh grants. The
    metadata keeps only the keys in `ADVERTISED_METADATA`: no device flow, introspection,
    `jwks_uri`, DPoP or mTLS entries (#182). The consent page is the web app's `/oauth/consent`.
    Authorize accepts a client's registered loopback redirect on any port, same scheme, host and
    path (RFC 8252 §7.3: Claude Code and Codex listen on a new port each run; Spring itself does
    this only for `127.0.0.1` and refuses `localhost`); every other redirect must match exactly.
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
  - `McpSecurityConfig`: the `/mcp` chain and its token check (Security, below). Every accepted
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
  - `ConnectionsEnd`: «Отключить» deletes the Member's authorizations and consents of every client
    of that Assistant (the next `/mcp` call is `401`, a refresh `invalid_grant`, and connecting again
    asks for consent again), and has `AssistantUploads.forgetUnused` delete the Member's upload
    URLs of that Assistant not used yet (#180: a PUT within their 10 minutes is `410`); other Assistants and the other Member keep theirs. On
    `family.PasswordResetCompleted`, published inside the reset's transaction, it deletes all the
    Member's authorizations, consents and unused upload URLs, so the reset and the revocation commit
    together. Logout revokes nothing. An authorization's `assistant_call` row goes with it (cascade).
- `mcp.server`, the MCP server (Spring AI 1.1.8's stateless WebMVC server, MCP Java SDK 0.18.3):
  - `Tools`: the tools as `SyncToolSpecification` beans, each result JSON text; an error
    (`ToolErrors`) is a result with `isError` and `{code, params, message}`: the app's code and
    params and a short Russian `message` for the Member. `ToolErrors` declares every code the MCP
    server answers itself. The message is the tool's own (`ToolErrors.MESSAGES`) where the
    Assistant needs more than the app says (which tool gives the right id, what to ask the Member)
    or for the MCP server's own codes; else the web app's (`WebErrorMessages`: the build copies
    `ru.json` and the code → i18n key maps `errorMessages.ts` and `saveRejection.ts` from `web/`
    to `web-errors/`, as it copies the Child color palette; `{{name}}` filled from the params);
    else, for a code the web shows only generically or not at all, a general «Не получилось…». `whoami` (`Whoami`): the Member's name, `today`
    (the installation's day, `TZ`), the family's Members and Children by name (`family.members`, `family.children`), `goalsEnabled` and
    `medicalPermissions` (`["read"]` with the token's `medical` scope, `["read", "write"]` with
    `medical_write` too, else `[]`).
  - The read tools (#173), all `family` scope, read-only, each reading its Member with
    `Members.current()` and seeing what they see: `get_family` (`FamilyRead`: `adults` from
    `Members.all`, `children` from `Children.overview` with `fields [{id, name, value}]` and `url`;
    `childFields [{id, name}]`, every Child field); `list_lists(kind?)`,
    `get_list(listId, includeDone?=false)`, `get_upcoming(days?=7)` and
    `search_items(text, kind?, includeDone?=true, limit?=30)` (`ListReads`, on `lists.Lists`). Kinds
    and Visibility are lower-case codes in and out (`shopping`, `todo`, `wish`; `private`,
    `shared`); dates `YYYY-MM-DD`, times `HH:mm`; an item has `description`, `dueDate`, `dueTime`,
    `assignee {id, name}`, `repeat`, `done {by, date, time}` (the done moment in the JVM's zone,
    `LocalMoment`, or `null` while open) and `url`. A Member in a read answer is `{id, name}`
    (`MemberNames`, shared with the Ideas tools). `list_lists` leaves Goal lists out, as Home does; `get_list` of a
    Shopping list answers `categories [{name, items}]` in its order, the Unnamed category as «Без
    категории», empty ones left out, other Lists `items`; another Member's Private List or Goal list
    is `list.not_found`, the app's own, and the Member's own Goal list is `goals.disabled` while
    their Goals switch is off (spec #167 story 22). `get_upcoming` answers `today`, `until` (today + days) and
    the open items due up to `until`, overdue ones marked `overdue`, each with `list {id, name}` and
    `goal` (the Goal's name on a Goal list, else `null`); Goal lists count in it and in
    `search_items` only while the Member's Goals switch is on (`GoalsSwitch`). Every list, item and
    Child has `url` (`AppUrls`: the web app's routes on the issuer's origin, `AssistantsIssuer`).
    `get_goals_overview(year?=current)` and `get_month_review(month?)` (`GoalReads`, #176, on
    `goals.GoalsOverview`): Goal statuses, Progress kinds and Habit periods as lower-case codes
    (`active`, `from_habit`, `week`, given so by `GoalsOverview`, as `list_lists` gives `kind`),
    `year` left out is this year by the installation's day (`GoalsOverview` picks it), a Number
    Goal's progress with `start` and `unit` too, percentages and the `yearMarker` to one decimal, `pace`
    `ahead` (at or past the Year marker) or `behind`, a Life area as `{id, name}` (`null` for
    «Без сферы»), every Goal, step and review with its `url` (`/goals/<id>`,
    `/goals/reviews/<YYYY-MM>`); a rating has `value`, `previous` and `change`. While the Member's
    Goals switch is off both answer `goals.disabled`, whose message is in `ToolErrors`.
    Arguments are read by `ToolArguments`: a missing or wrong one is `validation.failed` with the
    argument's name as the field.
  - The Medical read tools (#178), scope `medical`, read-only (`MedicalReads`, on
    `medical.MedicalCards`): `person` is `"me"` or a Child's id (`ToolArguments.person`; another
    Member's id is `medical.not_found`, the app's own). `get_medical_history(person)`: `illnesses`
    and `conditions` `[{id, name, description, ended, events, url}]`, an event `{id, kind, date,
    time}` plus what it has of `medicine {id, name}`, `amount`, `temperature`, `title`,
    `description`, `documentId`; `medicines [{id, name}]`; the card's `url`.
    `list_documents(person)`: `documents [{id, title, date, description, type, size, event, url}]`,
    `event` `{id, kind, date, illness {id, name}}` or `null`. `get_document(documentId, pages?)`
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
    `ImageIO` nor the Assistants read it. URLs: `/medical…` for the Member's own card,
    `/children/<id>/medical…` for a Child's (`AppUrls`). What the Assistants take (#178, as far as
    their docs say): Claude reads MCP image content (JPEG, PNG, GIF, WebP; up to 10 MB, downscaled
    above 1568 px, so 1500 px), and Claude Code shows it inline; OpenAI's Apps SDK docs name only
    text and "other MCP content", and developers report ChatGPT dropping image blocks, so a scan may
    reach ChatGPT as nothing but the JSON (unverified until the manual check).
  - `ToolCallLimits` (spec #167 "Limits"): 120 tool calls per Member per sliding minute, over all
    their Assistants, counted in memory like `RegistrationLimits`. `ScopedTransport` counts each
    `tools/call` (after the scope check); over the limit the call doesn't run and answers
    `mcp.rate_limited` with `params.retryAfterSeconds` and its message in `ToolErrors`. Like every
    tool error it is a tool error result (`isError`) in a JSON-RPC response over HTTP 200, not an
    HTTP 429: MCP clients show tool errors to the model, which can then wait and retry (the spec's
    "429" is the status the code would have in the app). Listing tools isn't counted.
  - `ScopedTransport`, `ToolScopes`: `tools/list` and `tools/call` by the token's scopes (`whoami`
    needs `family`). Each tool's definition in `Tools` (`define(scope, effect, name, …)`) carries
    the scope it needs, in its `_meta` under `familyapp/scope`, and its MCP annotations by what it
    does (`Effect`: read, write, append, upload, delete); `ToolScopes` reads the scopes from the
    registered tools, and a tool without one fails the context at start. Spring AI 1.1 and SDK 0.18 list every tool to every caller, with no
    per-request filter (ADR-0012), so the server's request handler is wrapped on the transport (a
    `@Primary` `McpStatelessServerTransport` around Spring AI's `WebMvcStatelessServerTransport`;
    the Medical read tools need `medical`, the Medical write tools `medical_write`):
    `tools/list` leaves out what the token can't use, and a call to such a tool answers
    `medical.scope_required` (`params.scope`; the `/mcp` chain already requires `family`, so the
    missing scope is a Medical one) without running it. A tool reads its Member with
    `Members.current()`: the stateless server runs tools on the request's thread.
  - The write tools (#174), `family` scope (`ListWrites`, `ChildFieldWrite`): each call is one
    `@Transactional` method that takes the `SyncLock` before it reads (so a retry running at the
    same time sees the first call's write), makes one `sync.Writes.push` as the Member `via` the
    calling Assistant, and, when it wrote something, one `AssistantActions.log` row in the same
    transaction; `AssistantWrites` does both for every tool (`push`, `log` with a `Target`). A rejection is the app's own code and params, and rolls the whole call back, so a
    failed call writes and logs nothing. New ids are random UUIDs. There is no delete.
    - `create_list(kind, name, visibility?, childId?)`: a List the Member sees (Goal lists left
      out) of that kind and name, ignoring case, is answered with `existing: true` and nothing is
      written. Visibility defaults to `private`, but `shared` for a Wish list or a Child list (which
      the app keeps Shared).
    - `add_items(listId, items[1–50])`, each `{name, category?, description?, dueDate?, dueTime?,
      assigneeId?}`: names open in the List, or twice in the call (trimmed, ignoring case), are
      `skipped`; `category` names a Category of a Shopping list ignoring case, an unknown one (or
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
    - The Goals writes (#177, `GoalWrites`, on `goals.GoalsOverview` and `goals.GoalRowIds`):
      each is `goals.disabled` while the Member's Goals switch is off, and none creates or changes a
      Goal, Habit or Life area beyond a Number Goal's value.
      - `check_in(habitId, day?=today)`: an upsert of `check_in` with the name-based id of the
        Habit and day, the phone's own, so both are one row and checking in a day the phone
        unchecked restores it. A day already checked in writes and logs nothing and answers
        `alreadyCheckedIn: true`; a day after tomorrow is the table's `check_in.day_out_of_range`.
        Answers `checkIn {id, day}` and the Habit as `get_goals_overview` gives it, with `url`.
      - `rate_month(month, ratings[{lifeAreaId, value}])`: the month is the table's rule
        (`ReviewableMonth`: the month just ended or the current one, with a day's leeway,
        else `area_rating.month_out_of_range`), not a stricter one in the tool; one `area_rating` upsert per Life area named, with
        the name-based id; a Life area not the Member's is `goals.not_found`, a value outside 1–10
        the table's `area_rating.value_out_of_range`. Answers the month as `get_month_review`.
      - `set_goal_value(goalId, current)`: an upsert of the Goal's `current` alone; a Goal whose
        Progress kind isn't Number is `goal.not_number` (409, `params.goalId`, an MCP-only code
        with its message in `ToolErrors`). Answers the Goal as `get_goals_overview` does.
      - `save_review_answers(month, worked?, didnt?, focus?)`: the same months, by the table; an upsert of
        `monthly_review` with the name-based id of the Member and month and only the answers the
        call carries (`null` clears). Answers the month as `get_month_review`.
      - `ToolErrors` has its own message for `check_in.day_out_of_range` («Отметить привычку
        можно не позже завтрашнего дня.», as `CheckInService` takes tomorrow too);
        `area_rating.month_out_of_range` gets the web app's.
      - Log targets `habit:<id>`, `goal:<id>`, `month:<YYYY-MM>`; the summaries «Отметил «Бег» за
        10 декабря», «Оценил декабрь: Спорт 8, Деньги 5», «Записал «Вес»: 84,5 кг», «Записал
        итоги декабря».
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
    - `NullArguments`: the SDK drops an argument sent as JSON `null` when it reads the call, so this
      filter reads a `POST /mcp` body first, keeps the names of the `tools/call` arguments that are
      `null` in a request attribute and hands the same bytes on; `ToolArguments` puts them back.
    - `Summaries`: the log's Russian sentence of each write («Добавил 12 товаров в «Mercadona», 2
      пропустил», «Создал список «Дом»», «Отметил «Молоко» в «Mercadona»», «Записал «Размер
      обуви»: 31 — Маша»), the verb always masculine.
  - The Medical write tools (#179), scope `medical_write` (`MedicalWrites`, on `medical.MedicalCards`
    for the reads and `sync.Writes` for the writes, `AssistantWrites` as the list tools do; each
    call `@Transactional`, the `SyncLock` taken before it reads). `person` and `medical.not_found`
    as the read tools; an `illnessId` must be on that card (else `medical.not_found`: the sync
    alone would take an Illness on any card the Member sees, so the tool checks it).
    `create_illness(person, name, ended?)`, `create_condition(person, name, description?)`;
    `log_dose(person, medicineId | medicineName, amount, at, temperature?, illnessId?)`:
    `medicineName` names the one Medicine of the Family's list (not deleted) whose name contains
    it, ignoring case; none or several, or an unknown `medicineId`, is `medical.medicine_not_found`
    with `params.medicines`; a Medicine is never created; `log_temperature(person, value, at,
    illnessId?)`; `add_note(illnessOrConditionId, date, time?, text, description?)` (`text` is the
    Note event's title; its card is the Illness's, `MedicalCards.illness`). `at` is `YYYY-MM-DD` or
    `YYYY-MM-DDTHH:mm`. Without `illnessId` a dose or Temperature joins the not-Ended Illness with
    the latest event when that is at or after now − 48 h (the web's `illnessToJoin`, now in the
    installation's zone by `InstallationTime.now`, an untimed event at 00:00), else starts one named «Болезнь 19 декабря
    2026» after the event's day (`Summaries.newIllnessName`, the web's `medical.newIllnessName`).
    Every one takes `importId?` and `dryRun?`:
    - `dryRun`: the same checks and the same push, then the transaction is marked rollback-only
      (`TransactionAspectSupport`): the answer is what would be created (`dryRun: true`, the
      Illness with `new`), and nothing is written, logged or notified. Advisory: the server doesn't
      check the Member confirmed.
    - `importId` (the Assistant's own text, up to 64 characters): an Assistant import. `illnessId`
      is required for a dose or Temperature (the 48-hour rule doesn't apply); the push is quiet
      (`Writes.pushQuietly`: no Notifications); each record is recorded in
      `assistant_import_record` (`AssistantImports.record`: Member, Assistant code, `importId` (the
      three an `ImportKey`), table, id, kind, created at, for the undo of #180), and the import is
      one log row (`AssistantActions.logImport`, target `import:<importId>`), its summary remade
      from `AssistantImports.counts` on every write: «Импорт: 1 наблюдение, 23 заметки». The kinds
      are `MedicalRecordKind`'s codes (`illness`, `condition`, `medicine_dose`, `temperature`,
      `note`), which also name the `kind` of the answers.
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
  - **`undo_import(importId)`** (#180; `ImportUndo`), scope `medical_write`, the only delete in MCP
    (`McpHasNoOtherDeleteTest`: no other class of `mcp` makes a delete `Write`; the only tool with
    `destructiveHint`): one `@Transactional` call under the `SyncLock`. The import is the Member's,
    through the calling Assistant (`ImportKey`): none such is `medical.not_found`
    (`params.importId`), whoever else has an import of that id. When every record is older than 7
    days (by the `Clock`) it is `medical.import_expired` (409). Otherwise each record is read
    through `MedicalCards.records`: one deleted meanwhile is forgotten; one whose Version differs
    from the recorded one is kept (`changed`), one past 7 days too (`expired`); of the rest, one
    that holds a record that stays (an Illness or Condition with another event, a note with another
    Document: `holds_other_records`) or a Document on a note that stays (`on_kept_record`) is kept,
    until nothing more moves. The rest are deleted in one quiet push (`Write.delete`: Documents,
    then events, then Illnesses), so devices get the tombstones and `changed`, and a deleted
    Document's file goes after the commit, by `medical`'s own rule. The deleted and the gone records
    are forgotten from the import. One log row, target `import_undo:<importId>` (apart from the
    import's own row): «Отмена импорта: удалено 45, оставлено 2». Answers `{importId, deleted,
    kept [{id, kind, reason, url}], url}`.
- `mcp.imports`, Assistant imports: `AssistantImports` (#179: an import's records, `record` and
  `counts`; #180: each with the Version its import left it at, `records`, `rerecord` and `forget`
  for the undo), keyed by `ImportKey` (Member, Assistant, `importId`).
- `mcp.actions`, the Assistant actions log (spec #167 "Assistant actions log", #174):
  - `AssistantActions`: `log(member, assistant, tool, summary, target, url)` inserts an
    `assistant_action` row (needs the caller's transaction: `MANDATORY`); `logImport(member,
    assistant, importId, tool, summary, url)` updates the import's one row (`import:<importId>`,
    new time, tool, summary and url) or inserts it (#179); `target` is `list:<id>`, `item:<id>`,
    `child:<id>`, `goal:<id>`, `habit:<id>`, `month:<YYYY-MM>`, `illness:<id>`,
    `illness_event:<id>`, `document:<id>`, `import:<importId>`, `import_undo:<importId>`; `prune()` deletes rows older than 180 days by the
    `Clock`.
  - `ActionsController`: `GET /api/assistants/actions?page=N` (session, online only), the signed-in
    Member's own rows newest first, 50 a page: `{actions: [{id, assistant, at, tool, summary,
    url}], more}`.
- `McpPruneSchedule` (in `mcp` itself, as it reaches `mcp.actions` and `mcp.server`): the module's
  own daily job (04:10, `@Scheduled`, web-only; `mcp.prune.enabled: false` turns it off), which
  calls `AssistantActions.prune()` and `AssistantUploads.prune()` (#180: deletes the upload URLs
  past their expiry, used or not). Tests call it, or `AssistantActions.prune()`, with `TestClock`;
  its cron never fires in a test.

### `command`

Operator commands run from the same image. `FamilyAppApplication.main` checks
`Commands.isCommand(args)`; if so, `Commands.run` starts the context with
`WebApplicationType.NONE` (no port, so it can run next to the live app), runs the command and exits
with its code (0 ok, 1 failed, 2 usage). Commands: `reset-password <email>`
(`PasswordResetCommand`; see [`deployment.md`](deployment.md#password-reset)) and
`generate-vapid-keys` (`GenerateVapidKeysCommand`), which prints a fresh P-256 pair as
`VAPID_PUBLIC_KEY=` / `VAPID_PRIVATE_KEY=` lines and runs before any context starts: it needs no
database or settings, being how the operator gets them (see
[`deployment.md`](deployment.md#push-keys-vapid)).

Because commands start without a web server, every web-only bean must be
`@ConditionalOnWebApplication`: `SecurityConfig`, `SessionLogin`, `SlidingSessionCookieFilter`,
`WebBundleConfig` and every controller are. A web component without it breaks the command, and
`PasswordResetCommandTest` catches that; a controller without it still starts there, so
`WebOnlyBeansTest` (ArchUnit) checks every controller carries it.

### `webapp`

`WebBundleConfig` serves the web bundle from `classpath:/static/` (the Dockerfile copies `web/dist`
there):

- Any `GET`/`HEAD` outside the server's paths (`/api`, `/actuator`, and for Assistants `/oauth2`,
  `/.well-known` and `/mcp`) is answered from the bundle: the file if it
  exists, else `index.html` (SPA fallback).
- `/assets/**` (hashed file names): `Cache-Control: max-age=31536000, public, immutable`; a missing
  asset is a plain 404.
- Every other bundle file (`index.html`, `sw.js`, `manifest.webmanifest`, icons): `no-cache`.
- It has its own `SecurityFilterChain` at `@Order(HIGHEST_PRECEDENCE)` matching only those bundle
  requests (`permitAll`, Security's cache headers disabled). Everything else falls to
  `SecurityConfig`'s chain.
- `server.mime-mappings` maps `webmanifest` to `application/manifest+json`.

## API conventions

- JSON under `/api`, camelCase fields, timestamps ISO-8601 UTC, dates `YYYY-MM-DD`, ids UUID strings.
- Syncable resources in REST answers (`Member`) always carry `id`, `version`, `updatedAt`. List
  endpoints return non-deleted rows only.
- Syncable tables are written through `POST /api/sync/push` and read by the client through
  `GET /api/sync/pull` ([`sync.md`](sync.md)). Children and Child fields have no REST endpoint any
  more.
- Endpoints (all need a session unless marked public):

| Endpoint                                                       | Notes                                                                              |
| -------------------------------------------------------------- | ---------------------------------------------------------------------------------- |
| `GET /api/auth/session` (public)                               | `{bootstrapRequired, member}`; issues the `XSRF-TOKEN` cookie                      |
| `POST /api/auth/bootstrap` (public)                            | first Member only; `201 Member`, logs in                                           |
| `POST /api/auth/login` (public)                                | `200 Member`, logs in                                                              |
| `POST /api/auth/logout`                                        | `204`; ends this device's session only                                             |
| `GET/POST /api/invites`, `DELETE /api/invites/{id}`            | list active / create (response has `url`) / revoke                                 |
| `GET /api/invites/by-token/{token}` (public)                   | `{expiresAt}` or the Invite's state error                                          |
| `POST /api/invites/by-token/{token}/accept` (public)           | `201 Member`, logs in                                                              |
| `GET /api/members`, `PATCH /api/members/me`                    | list (by display name, then email) / change own `displayName`, `grammaticalGender`, `notificationsEnabled`, `developer` (the Developer switch, #195) |
| `GET /api/push/vapid-public-key`                               | `{publicKey}`: the key the browser subscribes with                                 |
| `POST /api/push/subscriptions`                                 | `204`; body `{endpoint, keys: {p256dh, auth}}`: this device, this Member and session |
| `DELETE /api/push/subscriptions`                               | `204`; body `{endpoint}`: the caller's own; unknown is a no-op                     |
| `POST /api/members/me/password`                                | `204`; other sessions stay                                                         |
| `POST /api/sync/push`                                          | `{operations}` → `{results, version}`; see [`sync.md`](sync.md)                    |
| `GET /api/sync/pull?since=N`                                   | `{changes, version}`; see [`sync.md`](sync.md)                                     |
| `POST /api/documents`                                          | multipart: `id`, `memberId` or `childId`, `illnessEventId`?, `replaces`? (the id of the Document that event carries, which the new one replaces), `title`, `date`, `description`?, `file` (≤ 20 MB; PDF, JPEG, PNG, HEIC/HEIF by content) → `201` the Document (its pulled fields and `version`), also for a retry of the same `id` |
| `GET /api/documents/{id}/file`                                 | the decrypted file with its stored `Content-Type`, `Content-Disposition: attachment` (the title and extension), `Cache-Control: no-store`, `X-Content-Type-Options: nosniff` |
| `PUT /api/goals/switch`                                        | `{enabled}` → `{enabled}`: the Member's Goals switch, idempotent; the `goals_profile` row comes through the pull |
| `GET /api/sync/events`                                         | SSE: `changed` `{version}` on connect and after each syncable commit; heartbeats   |
| `GET /api/password-resets/by-token/{token}` (public)           | `{expiresAt}` or the reset's state error                                           |
| `POST /api/password-resets/by-token/{token}/complete` (public) | `200 Member`; ends all the Member's sessions (same transaction), then logs in      |
| `GET /actuator/health` (public)                                | container healthcheck                                                              |

The pull sends Children in Version order; the web app orders them (`useChildren`: oldest first, no
birthday last, then by name with `Intl.Collator('ru')`, «ё» with «е», then id), checked in
`children.test.tsx`. Child fields likewise: `useChildFields` orders them by `position`, then id
(`childFields.test.tsx`).

## Errors

Every error body is `{"code": "<stable.code>", "params": {…}}`, never natural-language text (I1).

- Throw `new ApiException(HttpStatus, code[, params])` from anywhere.
- For field validation, collect into `FieldErrors` (`add(field, code)`, then `throwIfAny()`), which
  throws `400 validation.failed` with `params.errors = [{field, code}, …]`. It is also the one way
  to read the values requests share, each adding its failure and returning `null`: an enum by its
  exact name (`choice`: `null` is none, other text `value.invalid`; `requiredChoice`: missing or
  blank is `required`), a UUID (`uuid` / `requiredUuid`, the same way), a `YYYY-MM-DD` day
  (`date`), a JSON boolean from a body map (`requiredBoolean`), and anything else through a parser
  (`parsed(field, value, parse)` / `requiredParsed`).
- `error.internal.ApiExceptionHandler` (`@RestControllerAdvice`) is the single mapping for MVC:
  `ApiException` as is; unreadable JSON and a path value of the wrong type (e.g. a non-UUID id) →
  `400 request.invalid`; Spring's own `ErrorResponse` exceptions → `not_found`,
  `method.not_allowed`, `request.invalid` or `internal.error` by status; anything else is logged and
  becomes `500 internal.error`.
- Security failures never reach a controller; `family.auth.ApiErrorWriter` writes the same shape
  from `SecurityConfig`'s entry point (`401 auth.required`) and access-denied handler
  (`403 auth.csrf_invalid`).

### Catalogue

| Status | Code                                              | When                                                                          |
| ------ | ------------------------------------------------- | ----------------------------------------------------------------------------- |
| 400    | `validation.failed`                               | field errors in `params.errors`                                               |
| 400    | `request.invalid`                                 | added: unreadable body, wrong path value type, other 4xx from Spring          |
| 400    | `auth.invalid_credentials`                        | wrong current password in `POST /api/members/me/password`                     |
| 401    | `auth.required`                                   | no session (also a session whose Member no longer exists, in `MemberService`) |
| 401    | `auth.invalid_credentials`                        | login: unknown email or wrong password (same answer)                          |
| 403    | `auth.csrf_invalid`                               | missing or wrong `X-XSRF-TOKEN`                                               |
| 404    | `not_found`                                       | added: no handler for the path                                                |
| 404    | `invite.not_found`                                | unknown Invite id or token                                                    |
| 404    | `password_reset.not_found`                        | unknown reset token                                                           |
| 404    | `assistant_client.not_found`                      | `GET /api/assistants/clients/{clientId}`: no such registered client (`params.clientId`) |
| 404    | `medical.not_found`                               | Documents API: a card the Member doesn't see, a Child or Illness event not there, a deleted or unknown Document (`params.memberId`, `childId`, `illnessEventId` or `documentId`) |
| 404    | `document.file_missing`                           | `GET /api/documents/{id}/file`: the Document is there, its object is gone (`params.documentId`) |
| 405    | `method.not_allowed`                              | added: wrong HTTP method                                                      |
| 409    | `auth.bootstrap_closed`                           | bootstrap after the first Member exists                                       |
| 409    | `document.event_has_document`                     | an upload to an Illness event that already carries a Document other than the one it `replaces` (`params.illnessEventId`) |
| 413    | `document.too_large`                              | a Document's file over 20 MB                                                  |
| 415    | `document.unsupported_type`                       | a Document's file that is not a PDF, JPEG, PNG or HEIC/HEIF by its content    |
| 409    | `member.email_taken`                              | Invite acceptance with an email any Member row has (removed ones included)    |
| 410    | `invite.used`, `invite.revoked`, `invite.expired` | Invite link no longer works (checked in that order)                           |
| 410    | `password_reset.used`, `password_reset.expired`   | reset link no longer works                                                    |
| 429    | `auth.too_many_attempts`                          | login limits; `params.retryAfterSeconds`, also `Retry-After` header           |
| 500    | `internal.error`                                  | added: unexpected exception (logged)                                          |

Push results (not HTTP statuses: the push answers `200` with one result per operation) carry the
same `{code, params}`: `validation.failed`, `sync.table_unknown` (`params.table`), `sync.read_only`,
`request.invalid` (no valid id or `op`), and per table `child_field.value_type_immutable` (an
upsert changing an existing Child field's `valueType`) and for Lists `list.not_found`
(`params.listId`; also for an Item or Category of such a List, or in an unknown one),
`list.kind_immutable`, `list.wish_shared_only`, `list.owner_only`, for Child lists
`list.child_not_shopping`, `list.child_shared_only`, `list.child_immutable` and
`list.child_not_found` (`params.childId`), for Goal lists (#158) `list.goal_todo_only`,
`list.goal_private_only`, `list.goal_immutable` and `list.goal_not_found` (`params.goalId`: a Goal
that never existed, or another Member's), `list.keep_bought_not_shopping` (`params.listId`:
`keepBoughtInPlace: true` on a Todo or Wish list), for Categories
`category.list_not_shopping` (`params.listId`), and for Items `item.category_not_found`
(`params.categoryId`), `item.list_not_todo` (`params.listId`: a todo field (a Due date, a Repeat or an Assignee) on an Item of a Shopping
or Wish list; its client message names no field), `item.due_time_without_due_date` (a time of day without a Due date), `item.repeat_without_due_date` (a Repeat without a Due date), `item.assignee_on_private_list` (`params.listId`: an Assignee on an Item of a Private list) and
`item.assignee_not_found` (`params.assigneeId`: an Assignee who is no Member), `goal_list.repeat_not_allowed` (409, `params.listId`: a Repeat on an Item of a Goal list, #158), and for Mutes `mute.private_list` (`params.listId`: Muting a Private list) and `mute.not_found` (`params.muteId`: another Member's Mute), and for Medical cards `medical.not_found` (404, `params.illnessId` or `params.illnessEventId`: a row on another Member's card, or an Illness that never existed; `params.medicineId`: a dose of a Medicine that never existed; `params.documentId`: another Member's Document, or an upsert of a Document no upload created), `medicine.duplicate` (409: a Medicine renamed to a name the list already has, ignoring case) and `illness.condition_takes_notes_only` (409: a Medicine dose or Temperature added to, or moved into, a Condition), and for «Цели и сферы» `goals.not_found` (404, `params.goalsProfileId`, `params.lifeAreaId`, `params.areaRatingId`, `params.goalId`, `params.habitId`, `params.checkInId` or `params.monthlyReviewId`: a row of another Member's), `area_rating.value_out_of_range` (400: not a whole number from 1 to 10), `area_rating.month_out_of_range` (400: a rating of a month other than the current or the previous one, ±1 day, in the installation's time zone; Monthly reviews use the same code for their month, as named by the spec), `goal.target_equals_start` (400: a NUMBER Goal's target equal to its start), `goal.year_out_of_range` (400: a new or moved Goal for a year other than this, or next from 1 November, ±1 day) `goal.progress_kind_immutable` (400: a known Goal pushed with another `progressKind`), `goal.habit_required` (400: a FROM_HABIT Goal without a Habit, or with a deleted one), a Goal's `achievedOn` after tomorrow (today ±1 day in the installation's time zone) being `value.invalid` in `validation.failed`, `habit.target_out_of_range` (400: times per period other than 1 a day, 1–7 a week or 1–28 a month) and `check_in.day_out_of_range` (400: a Check-in of a day after tomorrow, today ±1 day in the installation's time zone), and for Ideas `idea.not_author` (403: an Idea created for another Member, or changed or deleted by someone other than its author), `idea.not_new` (409: an Idea created in another status, or changed or deleted once it is no longer `new`), `idea.title_blank` (400), `idea.too_long` (400: a title over 120 or details over 4000 characters) and `idea.decline_needs_reason` (400: `declined` pushed as a status, #194). An operation on a deleted Child, Child field, List,
Item or Category, and creating an Item or Category in a deleted List, is `ignored`, not `409 child.deleted` / `child_field.deleted` any more.
For Child field values: `child.not_found` (`params.childId`) and `child_field.not_found`
(`params.childFieldId`) for an entry naming a Child or Child field that never existed; one naming a
deleted Child or Child field is `ignored`.

Rows marked "added" are not in spec #5's error catalogue. They cover failures Spring raises before
or outside an endpoint's own checks (a body that isn't JSON, an unknown path, a wrong method, an
unexpected exception), so that every error still has the `{code, params}` shape. A 403 is always
`auth.csrf_invalid`: no rule checks roles, so `SecurityConfig`'s access-denied handler has no other
case.

Field codes inside `validation.failed` (constants on `FieldErrors`): `required`, `email.invalid`,
`password.too_short`, `too_long`, `value.invalid` (enum value or date not allowed), `color.invalid`,
`avatar.invalid`.
Rules: email ≤ 254 chars and `x@y.z`-shaped, stored trimmed and lower-cased; password ≥ 8 code
points and ≤ 72 UTF-8 bytes (bcrypt's limit; longer is refused, not truncated); display name, Child
name and Child field name 1–100 code points after trim; `color` a palette code; `avatar` an Avatar
set code or `null`; `birthday`
`YYYY-MM-DD` or `null`; Child field `position` required.

MCP tool errors (`mcp.server.ToolErrors`, spec #167 "Tools") carry the same `{code, params}` and a
Russian `message`, as a tool result, not an HTTP status: the app's codes above pass through
unchanged, and five are the MCP server's own, listed as `SERVER_ONLY` in
`scripts/check-error-codes.sh`: `medical.scope_required` (`params.scope`: `medical` or
`medical_write`), `mcp.rate_limited`, `item.not_found`
(`params.itemId`: `update_item` of an Item that is not there, #174), `document.unreadable`
(`params.documentId`: `get_document` of a PDF that PDFBox can't open, broken or locked with a
password, #178), `medical.medicine_not_found` (`params.medicines [{id, name}]`, every Medicine of
the Family's list: `log_dose` naming none of them, or several, #179) and `medical.import_expired`
(409, `params.importId`: `undo_import` of an import whose records are all older than 7 days,
#180). `assistant_upload.gone` (410) is the answer to a used, expired or unknown upload URL's PUT
(#180), which only an Assistant's `curl -T` gets; also `SERVER_ONLY`.

A new code the user may see needs an entry in the web's `ERROR_KEYS` (see
[`frontend.md`](frontend.md#api-client-and-errors)); unmapped codes show the generic message.

## Security, sessions, CSRF

Four chains, in order: `webapp`'s (the bundle, `HIGHEST_PRECEDENCE`), the OAuth server's
(`mcp.oauth.AuthorizationServerConfig`, `+1`), `/mcp`'s (`mcp.oauth.McpSecurityConfig`, `+2`) and
the API chain. None of them sends `Strict-Transport-Security`: Caddy sets it (deployment.md,
Caddy), and Spring's own, added to any request that arrives as HTTPS through the proxy, made it
twice (#182). A new chain turns it off too (`StrictTransportSecurityTest`).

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

`family.auth.SecurityConfig` holds the API chain (no matcher, no `@Order`, so it runs last):

- Public: `/actuator/health`, `GET /api/auth/session`, `POST /api/auth/bootstrap`,
  `POST /api/auth/login`, `GET /api/invites/by-token/*`, `POST /api/invites/by-token/*/accept`,
  `GET /api/password-resets/by-token/*`, `POST /api/password-resets/by-token/*/complete`, and for
  Assistants the OAuth metadata (`/.well-known/oauth-authorization-server`,
  `/.well-known/oauth-protected-resource[/mcp]`), `POST /oauth2/register` (also exempt from CSRF:
  an Assistant's call, without a session), `POST /oauth2/token` and `/oauth2/authorize` (the last
  two answered by the OAuth server's chain first), and an Assistant's upload URLs
  `/api/assistants/uploads/*` (every method, so any but `PUT` is the controller's `405`; exempt
  from CSRF: the one-time URL is the credential, #180). A new public endpoint goes into this list.
- Authenticated: everything else under `/api/**` and `/actuator/**`. Failures return
  `401 auth.required`, never a redirect or HTML. Form login, HTTP Basic, Security's logout and the
  request cache are disabled.
- **CSRF**: `CookieCsrfTokenRepository.withHttpOnlyFalse()` (cookie `XSRF-TOKEN`, path `/`,
  `Secure` unless `COOKIES_SECURE=false`, which only `scripts/dev.sh` sets, `SameSite=Lax`) with a plain `CsrfTokenRequestAttributeHandler`, so the raw token comes
  back in the `X-XSRF-TOKEN` header on every non-GET request, login and bootstrap included.
  `GET /api/auth/session` loads the deferred token, which writes the cookie.

**Sessions** are server-side in PostgreSQL (Spring Session JDBC; tables `spring_session` and
`spring_session_attributes` from `V1`, `initialize-schema: never`), so they survive redeploys.

- Cookie `SESSION`: `HttpOnly`, `Secure` (as the CSRF cookie), `SameSite=Lax`, `Max-Age` = `SESSION_TIMEOUT`.
- Sliding expiry: Spring Session renews the session on each request but only writes the cookie when
  the id changes, so `SlidingSessionCookieFilter` (order `SessionRepositoryFilter.DEFAULT_ORDER + 1`)
  re-sends the cookie with a fresh `Max-Age` on every request with a valid session.
- `SessionLogin.logIn(memberId, request, response)` is the only way in (bootstrap, login, Invite
  acceptance, password reset). It changes the session id if a session exists (fixation protection)
  and stores an `AuthenticatedMember` whose `getName()` is the Member id. Spring Session indexes
  that as `principal_name`, so `FindByIndexNameSessionRepository.findByPrincipalName(memberId)`
  finds all of a Member's sessions. `PasswordResetCompletion` sets the new password, uses up the
  link and deletes them all in one transaction, publishing `family.PasswordResetCompleted` in it
  (the `mcp` module revokes the Member's Assistant connections there), so a failure changes nothing; then
  `PasswordResetController` logs in on the current device. For that, Spring Session's JDBC writes
  join a surrounding transaction (`SessionTransactionConfig` defines
  `springSessionTransactionOperations` with `PROPAGATION_REQUIRED`; Spring Session's default is
  `REQUIRES_NEW`). Writes made outside a transaction, as in the session filter, still get their own.
- Logout invalidates this device's session only. Changing the password in Settings leaves sessions
  alone.

**Passwords**: Spring Security's delegating encoder (bcrypt), bean in
`family.member.PasswordEncoderConfig`. `LoginService.authenticate` checks an unknown email against
a dummy hash so both failure cases take the same time. Emails are matched after
`LoginService.normalizeEmail` (trim, lower-case).

**Bootstrap** (`BootstrapService`) is allowed only while `member` has no rows, checked under
`FamilyLock`, so concurrent requests yield exactly one Member.

**Invite acceptance** (`InviteService.accept`) creates the Member and marks the Invite accepted in
one transaction under `FamilyLock`. `InvitesController` then logs the new Member in with
`SessionLogin`, so the session is saved after that transaction has committed, the way login and
bootstrap do it. This is a known deviation from all-or-nothing: if saving the session fails, the
Member and the used Invite stay, and the new Member logs in with their email and password instead
of being logged in automatically. It is left as is because nothing is lost: the account exists and
works, unlike a password reset, where a half-done change would leave old sessions alive (see
`PasswordResetCompletion` above).

**Login limits** (`LoginLimits`): in-memory sliding windows of failed logins per normalized email
and per client IP. Over either limit, login returns `429 auth.too_many_attempts` with
`retryAfterSeconds` before the password is checked. A successful login clears the email's counter,
not the IP's. Counters reset on restart (one app instance, ADR-0004); existing sessions are never
affected.

**Client IP**: `server.forward-headers-strategy: native` plus
`server.tomcat.remoteip.internal-proxies: ${TRUSTED_PROXIES:}`. Compose sets `TRUSTED_PROXIES` to
Caddy's fixed address, so `request.getRemoteAddr()` is the real client IP in production; unset, no
forwarded header is trusted.

## Flyway

Migrations are in `backend/src/main/resources/db/migration`:

| File                            | Creates                                                                                            |
| ------------------------------- | -------------------------------------------------------------------------------------------------- |
| `V1__family_member_session.sql` | `version_seq`, `bump_version()`, `family` (+ Default row «Семья»), `member`, Spring Session tables |
| `V2__password_reset.sql`        | `password_reset`                                                                                   |
| `V2_1__invite.sql`              | `invite` (numbered 2.1 because V3/V4 were reserved by parallel tickets)                            |
| `V3__child.sql`                 | `child`                                                                                            |
| `V4__child_field.sql`           | `child_field` + Default Child fields «Вес», «Рост» (`TEXT`, positions 1.0, 2.0)                    |
| `V5__list.sql`                  | `list` (Owner → `member`)                                                                          |
| `V6__item.sql`                  | `item` (→ `list`; Creator and done by → `member`), index on `list_id`                              |
| `V7__item_description.sql`      | renames `item.note` to `description` (the glossary's Description)                                  |
| `V8__category.sql`              | `category` (→ `list`), index on `list_id`; `list.unnamed_category_position`; `item.category_id`    |
| `V9__item_history.sql`          | `item_history` (→ `list`), unique on (`list_id`, `normalized_name`)                                |
| `V10__list_child.sql`           | `list.child_id` (→ `child`, nullable: a Child list), partial index on it                           |
| `V11__child_field_value.sql`    | `child_field_value` (→ `child`, `child_field`), indexes on `child_id` and `child_field_id`         |
| `V12__item_due_date.sql`        | `item.due_date` (`DATE`), `item.due_time` (`TIME`): a todo item's Due date, nullable, no backfill  |
| `V13__item_assignee.sql`        | `item.assignee_id` (→ `member`): a todo item's Assignee, nullable, no backfill                     |
| `V14__item_repeat.sql`          | `item.repeat` (`VARCHAR(16)`): a todo item's Repeat, nullable, no backfill                         |
| `V15__list_done_hidden_at.sql`  | `list.done_hidden_at`, `list.done_hidden_press`: Hide done on a Todo list, nullable                |
| `V16__push_subscription.sql`    | `member.notifications_enabled` default `FALSE` (existing Members set off); `push_subscription` (→ `member`, → `spring_session` cascading) |
| `V17__pending_batch.sql`        | `pending_batch` (key actor → `member`, List → `list`; first and last change), `pending_batch_item` (→ `pending_batch` cascading, → `item`, Assignee → `member`; `position` identity for the order), `scheduler_step` (one row, `last_run_at` `NULL` until the first step) |
| `V18__mute.sql`                 | `mute` (syncable; → `list`, Member → `member`; indexed by List): a Member's Mute of a Shared list |
| `V19__announcement_sent.sql`    | `announcement_sent` (`id` text primary key, `sent_at`): each catalog Announcement the scheduler step has handled |
| `V20__child_avatar.sql`         | `child.avatar` (nullable code of the Avatar set, checked in Java): a Child's Аватар (#124) |
| `V21__illness.sql`              | `illness` (syncable; person: `member_id` → `member` or `child_id` → `child`, exactly one; `kind`, `name`, `description`, `ended`, `position`, `created_at`; indexed by Child) and `illness_event` (syncable; → `illness`; `kind`, `date`, `time`, `medicine_id`, `amount`, `temperature NUMERIC(3,1)`, `title`, `description`; indexed by Illness): Medical cards (#129) |
| `V22__medicine.sql`             | `medicine` (syncable; `name`, unique ignoring case among rows not deleted: partial unique index on `lower(name)`), and the `illness_event.medicine_id` → `medicine` foreign key V21 left out: Medicines (#130) |
| `V23__document.sql`             | `document` (syncable; person: `member_id` → `member` or `child_id` → `child`, exactly one; `illness_event_id` → `illness_event`, unique among rows not deleted (#134); `title`, `date`, `description`, `content_type`, `size`; indexed by Child): Documents (#133), their files in the file store |
| `V24__list_keep_bought_in_place.sql` | `list.keep_bought_in_place` (not null, default `false`): Keep bought in place of a Shopping list (#147), checked in Java |
| `V25__goals_profile.sql`        | `goals_profile` (syncable; Member → `member`, unique among rows not deleted; `enabled`): the Goals switch (#154) |
| `V26__life_area.sql`            | `life_area` (syncable; Member → `member`; `name`, `anchor`, `position`): Life areas; `goals_profile.areas_seeded` (#155) |
| `V27__area_rating.sql`          | `area_rating` (syncable; Member → `member`, Life area → `life_area`; `month` `YYYY-MM`, `value` 1–10; unique (`life_area_id`, `month`) among live rows): Area ratings (#156) |
| `V28__goal.sql`                 | `goal` (syncable; Member → `member`, optional Life area → `life_area`; `year`, `name`, `why`, `status`, `achieved_on` (set exactly while ACHIEVED), `progress_kind` (`NUMBER`, `FROM_HABIT`, `BY_TASKS` or `NONE`, all four taken by the server; FROM_HABIT turns into NUMBER when its Habit is deleted, #161), `start`/`target`/`current` NUMERIC (required, target ≠ start, for NUMBER), `unit`, `created_at`): Goals (#157) |
| `V29__list_goal.sql`            | `list.goal_id` (→ `goal`, nullable: a Goal list, #158), partial index on it                         |
| `V30__habit_check_in.sql`       | `habit` (syncable; Member → `member`, Life area → `life_area`, nullable; `period`, `times_per_period` checked against it, `stopped`, `stopped_periods` `jsonb`, `created_on`, `created_at`) and `check_in` (syncable; Habit → `habit`, `day`; unique (`habit_id`, `day`) among live rows): Habits and Check-ins (#160) |
| `V31__goal_habit.sql`           | `goal.habit_id` (→ `habit`, set exactly for FROM_HABIT, whose `target` is 1 or more), index on it: Goals counted from a Habit (#161) |
| `V32__monthly_review.sql`       | `monthly_review` (syncable; Member → `member`; `month` `YYYY-MM`, `worked`, `didnt`, `focus` (nullable text, at most 2000 characters, checked by the server); unique (`member_id`, `month`) among live rows): Monthly reviews (#162) |
| `V33__oauth.sql`                | Spring Authorization Server's tables for PostgreSQL (`blob` → `text`, `timestamp` → `timestamptz`): `oauth2_registered_client` (`redirect_uris` widened to 4000), `oauth2_authorization` (indexes on `principal_name`, `state` and the code, access and refresh token values), `oauth2_authorization_consent`; and `assistant_client` (→ `oauth2_registered_client` cascading: the client's `assistant` and `loopback`): Assistants (#171) |
| `V34__assistant_call.sql`       | `assistant_call` (`authorization_id` → `oauth2_authorization` cascading, `called_at`): each authorization's last call to `/mcp`, for Settings «Ассистенты» (#172) |
| `V35__assistant_action.sql`     | `assistant_action` (`member_id` → `member` cascading, `assistant`, `at`, `tool`, `summary`, `target`, `url`; indexes on `(member_id, at)` and `at`): the Assistant actions log (#174) |
| `V36__pending_batch_via.sql`    | `pending_batch.via` (nullable text): the Assistant a pending Batch came through (#175) |
| `V37__assistant_import.sql`     | `assistant_import_record` (`record_id` key, `member_id` → `member` cascading, `assistant`, `import_id`, `record_table`, `kind`, `created_at`; index on `(member_id, assistant, import_id)`): the records of each Assistant import, for the log's counts and its undo (#179, #180) |
| `V38__assistant_upload.sql`     | `assistant_upload` (`token_hash` key: the SHA-256 of the upload URL's token; `member_id` → `member` cascading, `assistant`, `import_id`, `child_id`, `file_name`, `mime_type`, `declared_size`, `expires_at`, `used_at`, `document_id`; index on `expires_at`): an Assistant's one-time upload URLs (#180); `assistant_import_record.version` (bigint): a record's Version as its import left it, so `undo_import` keeps one changed since (#180) |
| `V39__idea.sql`                 | `idea` (syncable; author → `member`; `title`, `details` (nullable), `status` (`new`, `discussing`, `in_progress`, `done`, `declined`), `created_at`, `last_activity_at`): Ideas (#191); and `member.developer` (boolean, default false: the Developer switch, #195) |
| `V40__idea_comment.sql`         | `idea_comment` (syncable; `idea_id` → `idea`, `author_id` → `member`; `text`, `asks_author`, `declines`, `created_at`): an Idea's Discussion, append-only (#192) |

- **Append-only** (S5): never edit a migration merged to `main`; add a new one with a version higher
  than the highest on `main`. `scripts/check-migrations.sh` (CI job `migrations`, also part of
  `scripts/check.sh`) fails on a changed, deleted or renamed merged migration and on a new version
  that is not higher; its self-test is `scripts/check-migrations-test.sh`.
- **Defaults** are inserted by the same migration that creates their table, so they are written
  exactly once per installation and never come back after a Member edits or removes them. The
  exception is the Default Shopping lists: a List needs an Owner, so they come from the first
  Member's registration (`family.FirstMemberRegistered` → `lists.list.ShoppingListDefaults`), not
  a migration, which is just as once-only; installations from before them get no backfill. Russian
  strings are allowed there (I1, "seed data"). Default rows get Versions from the trigger like any
  write.
- Hibernate only validates the schema (`ddl-auto: validate`); the schema comes from Flyway alone.
- Server-only tables (`family`, `password_reset`, `invite`, Spring Session, `push_subscription`,
  `pending_batch`, `pending_batch_item`, `scheduler_step`, `announcement_sent`, the `oauth2_*`
  tables, `assistant_client`, `assistant_call`, `assistant_action`) have no sync columns
  and may be hard-deleted. `token_hash` columns are `BYTEA` with a 32-byte check.

## Adding a syncable table

Follow `child` (`V3__child.sql`, `family.child.ChildService`):

1. Migration: `id UUID PRIMARY KEY` (no default: the client generates it), the domain columns,
   and the sync columns and trigger below. Seed its Defaults in the same migration.

   ```sql
   version    BIGINT NOT NULL,
   updated_at TIMESTAMPTZ NOT NULL,
   deleted    BOOLEAN NOT NULL DEFAULT FALSE

   CREATE TRIGGER <table>_bump_version
     BEFORE INSERT OR UPDATE ON <table>
     FOR EACH ROW EXECUTE FUNCTION bump_version();
   ```

2. Entity: map `version` and `updatedAt` with `@Generated(event = {EventType.INSERT, EventType.UPDATE})`
   and `@Column(insertable = false, updatable = false)`, so Java never writes them and Hibernate
   reads them back. Give it a `markDeleted()` that sets `deleted = true`.
3. Repository: extend `Repository<E, UUID>` (not `JpaRepository`) and declare only what you need:
   `saveAndFlush`, `findById` (including deleted rows, so an operation can tell "deleted" from
   "new") and `findByVersionGreaterThan(long)` for the pull. No delete methods (S2).
4. Push: implement `sync.SyncableTable` in the owning module (a bean, not `@Transactional`):
   - `name()`: the table name the client uses;
   - `apply(operation)`: `return Outcome.deleteWins(operation, repository.findById(id),
     this::upsert, this::delete)` (the entity implements `sync.SyncedRecord`). It answers
     `IGNORED` for a deleted row and for deleting an unknown one (delete wins). A table with name-based
     ids uses `Outcome.upsertRestores` instead (Area ratings, Check-ins, Monthly reviews). `delete(entity)`:
     `markDeleted()`, `saveAndFlush` → `APPLIED`. `upsert(operation, existing)`: merge the carried
     fields (`operation.has/text`) over the stored ones, validate everything (unknown id: every
     required field must be there), throw `FieldErrors`/`ApiException` to reject, then create or
     change and `saveAndFlush` → `APPLIED`. Server-set fields (Owner, Creator…) come from
     `operation.memberId()`, never from `fields`; times from the injected `Clock`
     bean (a `Clock clock` constructor parameter; `ClockTest` fails on a bare `Instant.now()` or
     `Clock.system…()`, Testing). The push
     already holds `FamilyLock`; the Family id is `Family.id()`.
5. Pull: `changesSince(version, memberId)`: `SyncRow.changes(repository.findByVersionGreaterThan(version),
   visible, (row, fields) -> …)` putting what the client stores (no secrets; nullable values
   allowed); it sends a tombstone for deleted rows and for rows `visible` refuses for this Member
   (A1; leave `visible` out when every Member sees every row).
6. No REST write endpoint. A REST read endpoint only if something other than the client's local
   store needs it.
7. Any other code path writing the table takes `FamilyLock` first.
8. Add the table to the list in [`sync.md`](sync.md) in the same PR (S1), and on the client to
   `SYNCED_TABLES` with a new Dexie version ([`frontend.md`](frontend.md#local-store-and-sync)).
9. Tests through HTTP with two `Browser`s and the helpers in `SyncRequests` (`push`, `upsert`, `delete`,
   `pull`, `change`, `fields`, `version`, `memberId`) and `ListOperations`, as `ChildrenSyncTest`, `ChildFieldValuesSyncTest`, `lists.ListsSyncTest`, `lists.ChildListsSyncTest`, `lists.ItemsSyncTest`, `lists.CategoriesSyncTest`, `lists.ItemHistorySyncTest`, `lists.ItemDueDateSyncTest`, `lists.ItemRepeatSyncTest`, `lists.ItemRepeatCopySyncTest`, `lists.ItemAssigneeSyncTest` and `notifications.MuteSyncTest` (a per-Member table) do.

## Testing

- **Time**: there is one `Clock` bean (`TimeConfig`, `Clock.systemUTC()`; shifted only for
  screenshots, Configuration), and every class that needs the time takes it by constructor
  injection into a `Clock clock` field; main code never calls a bare `Instant.now()`,
  `LocalDate.now()` and the like, nor `Clock.system…()` outside `TimeConfig`. `ClockTest` (ArchUnit) enforces both. A test fixes the time with `TestClock`:
  `@Import({PostgresTestcontainer.class, TestClock.Config.class})`, `@Autowired TestClock clock`,
  then `clock.setToday(LocalDate.of(…))` (noon of that day in the JVM's zone, far from midnight)
  or `clock.set(instant)`; see `lists.ItemRepeatCopySyncTest`.
- **HTTP seam (T1)**: `@SpringBootTest @AutoConfigureMockMvc @Import(PostgresTestcontainer.class)`.
  `PostgresTestcontainer` provides PostgreSQL 18 through `@ServiceConnection`; Spring reuses one
  container per test context. Flyway runs as in production. Assertions go through HTTP only; JDBC is
  used for fixture set-up.
- Shared helpers at a glance: reach for these before writing a helper of your own (details below).

  | Helper | Use it when |
  | --- | --- |
  | `PostgresTestcontainer` | every `@SpringBootTest`: `@Import` it for PostgreSQL 18 |
  | `Browser` | any HTTP test: one device on MockMvc with cookies and CSRF |
  | `FreshInstallation` | `@BeforeEach` of a test that needs an empty Family, or adds Members by JDBC |
  | `SyncRequests` | any sync test: push/pull operations, read a pulled change, the two usual devices |
  | `ListOperations` | a `lists.*SyncTest`: the List and Item operations it pushes |
  | `MedicalOperations` | a test that pushes Illnesses, Illness events or Medicines |
  | `HttpDevice` | a real port: restarts, SSE streams |
  | `EventStream` | reading `/api/sync/events` on an `HttpDevice`: the next `changed` event, comments, the end |
  | `LockWaits` | proving a request waits on the Family lock |
  | `TestClock` | a test whose answer depends on today or now: fix the server's clock |
  | `FakePushGateway` | a test that checks push messages: records each push, answers `GONE`/`FAILED` on request |
  | `PushDevices` | a test outside `notifications` that needs a device subscribed and Notifications on |
  | `medical.InMemoryFileStore` | a test that uploads Documents: the file store in memory, to read what was stored, lose an object or fail deletes |
  | `medical.Minio` | a test of the bucket store: an S3-compatible server in a container |

- Shared helpers, public, in the root test package `src/test/java/io/github/aborgatin/familyapp/`
  (every module's tests import them):
  - `Browser`: one device on MockMvc. Keeps cookies, sends `X-XSRF-TOKEN` on writes, and has its own
    client IP (`new Browser(mvc)`; `new Browser(mvc, ip)` to share one; `Browser.newDeviceIp()`).
    Methods: `openApp()` (`GET /api/auth/session`), `get` (a `String` path is encoded; a `URI` is
    sent as is), `post(path)` (no body), `postForm(path, fields)` (form-encoded, a field once per
    value), `postJson`,
    `putJson`, `patchJson`, `delete`, `deleteJson`, `postMultipart(path, fields, file)` (a
    `FormData` upload). Login-limit counters live for the whole cached context, so
    tests that fail logins use unique emails.
  - `FreshInstallation`: `reset(jdbc)` in `@BeforeEach` truncates sessions, `child` and `member`
    (both cascading: Invites, resets, Lists, Items, Categories, Item history and Child field values) but keeps `child_field` Defaults; `removeChildFields(jdbc)` (with their values);
    `addMember(jdbc, email, password, name, gender)`; `neverRanTheSchedulerStep(jdbc)` (the
    scheduler step's last run time back to `NULL`, as on a new database).
  - `SyncRequests`: `upsert(table, id, fieldsJson)`, `delete(table, id)`, `push(device, ops…)`,
    `pull(device, since)`, `change(device, since, table, id)` (the pulled change or `null`),
    `fields(device, table, id)` (as a first pull returns them), `changes(device, table)` (every
    change of the table in a first pull), `version(result)`,
    `memberId(device)` (the logged-in Member's id), and the two devices most sync tests start
    from: `bootstrapAnna(mvc)`, `loginBoris(mvc, jdbc)`.
  - `FakePushGateway`: `@Import(FakePushGateway.Config.class)` puts it in place of the real
    gateway (`@Primary`). `pushes()` (subscription, payload, TTL, urgency), `endpoints()`,
    `answer(endpoint, GONE | FAILED)`, `reset()` (call it in `@BeforeEach`: the context is shared);
    `Push.payloadJson()` and the static `json(text)` parse a payload, or its expected value, to
    compare. For a push sent off the request's thread (the dose Notification):
    `awaitPush(predicate)` waits up to `PATIENCE` (10 s) for one, and `holdSends()` /
    `releaseSends()` make the gateway slow, as a push service can be; `DoseNotificationTest`'s
    `sentBefore()` waits for a marker push to prove that nothing else was sent.
    See `notifications.PushSubscriptionsTest`.
  - `PushDevices`: `subscribe(device, endpoint)` (a browser subscription with real keys,
    `subscription(endpoint)` as JSON), `switchNotifications(device, on)`; `notifications` tests
    reach them through `PushSubscriptionsTest`'s statics, `mcp.McpNotificationsTest` directly.
  - `ListOperations`: the Lists' operations most `lists.*SyncTest`s push, statically imported:
    `list(id, name, kind, visibility)`, `add(id, listId, text)` (an open Item), `done(id, done)`,
    `mute(id, listId)` (a Mute of the List, used by the `notifications` tests).
  - `medical.InMemoryFileStore` (package `medical`, as `FileStore` is package-private):
    `@Import(InMemoryFileStore.Config.class)` puts it in place of the configured store
    (`@Primary`); `keys()`, `object(key)`, `lose(key)`, `failDeletes()`, `reset()` (call it in
    `@BeforeEach`). See `medical.DocumentsTest`.
  - `medical.Minio`: `container()` is a new MinIO Testcontainer (`pgsty/minio`, pinned by
    release tag: neither `minio/minio` on Docker Hub nor `quay.io/minio/minio` can be pulled any
    more, checked 2026-11-17), `createBucket(container, name)` creates a
    bucket with the image's `mc`. See `medical.S3FileStoreTest`.
  - `MedicalOperations`: the Medical card operations the `medical` tests and
    `notifications.DoseNotificationTest` push, statically imported: `illnessOf(personField,
    person, id, name)`, `temperature(id, illness, date, time, value)`, `dose(id, illness,
    medicine, amount, temperature)`, `medicine(id, name)`. A helper one test class needs stays in it; one a second class needs moves here.
- Concurrency (`PullNeverSkipsASlowerWriteTest`, `MemberWritesTakeTheFamilyLockTest`): a raw JDBC
  connection holds a row lock, a request runs on another thread, and the test waits until it is
  blocked (`LockWaits.transactionsWaitingOnALock(jdbc)` reads `pg_stat_activity`,
  `wait_event_type = 'Lock'`; `LockWaits.waitUntil`). **The one exception to "through HTTP only"
  (T1)**: no HTTP answer can tell a request blocked on the Family lock from a slow one, so the
  ordering guarantee is proven by watching the database. Use `LockWaits` for any new such test.
- **Shared rule cases** (`goals.GoalRuleCasesTest`, #176): the Java ports of the Goals rules
  (`Progress`, `YearMarker`, `Streak`, `GoalRowIds`) are called directly on the web's case files, not through
  HTTP, because the cases are the contract both sides keep (spec #167 "Java ports"); what an
  Assistant reads of them is tested through `/mcp` (`mcp.McpGoalsToolsTest`).
- **Restart tests**: `HttpDevice` (real port, cookies survive restarts) with
  `HttpDevice.startApp(postgres, testConfigurations…)` against a test-owned static container (pass
  `FakePushGateway.Config.class`, `TestClock.Config.class` and get their beans from the context);
  see `SessionSurvivesRestartTest`, `ChildFieldDefaultsTest` and
  `notifications.BatchesSurviveRestartTest`.
- **The scheduler step** never runs by itself in tests (`notifications.scheduler.enabled: false`
  in the test `application.yml`): a test sets the `TestClock` and calls `SchedulerStep.run()`, as
  `notifications.BatchesTest` does (`later(duration)`). `notifications.AnnouncementsTest` also
  replaces the catalog (its nested `Catalog`, a static list, so an app started again on the same
  database reads the same entries).
- **Real-port tests**: `HttpDevice` (public) also works in a `RANDOM_PORT` `@SpringBootTest` via
  `new HttpDevice().at(context)`; `openLines(path)` streams a long response line
  by line. `sync.LiveUpdatesTest` reads `/api/sync/events` that way with `EventStream` (heartbeat
  set to `200ms`), and so does `mcp.McpWriteToolsTest` for a write through an Assistant. A test's
  real server listens on `127.0.0.1` only (`server.address` in the test config): on macOS a later
  bind of `127.0.0.1` to a port Tomcat holds on the wildcard address succeeds (another worktree's
  Docker publishing `127.0.0.1::80`) and takes every request to `localhost`, which failed
  `WebBundleServingTest` in full runs (`noOtherSocketCanTakeTheServersLoopbackPort` checks it).
- **Assistants** (`mcp` tests): `mcp.Assistants` registers a client, builds an `Attempt` (a PKCE
  pair, the authorize URL with `resource`, the code exchange and refresh forms), answers the
  consent screen as the web app does (`consent`), and `connect`s a logged-in Member to tokens.
  `McpServerTest` (`RANDOM_PORT`) calls `/mcp` through the MCP Java SDK's client
  (`HttpClientStreamableHttpTransport` with the bearer header), and posts raw requests for the 401s.
  `mcp.McpClients` wraps that client (`claudeOf`, `call`, `error`); the SDK's client drops
  arguments that are `null`, so a tool call that sends one goes through `McpClients.callRaw` (a
  plain JSON-RPC POST with `claudeTokenOf`'s token). Tests of the actions log call
  `AssistantActions.prune()` directly with `TestClock`.
- Other: `ModularityTest` (Modulith verify), `WebBundleServingTest` (RANDOM_PORT +
  `TestRestTemplate`; test bundle in `src/test/resources/static/`), `ForwardedHeadersTest`
  (`TRUSTED_PROXIES=127\.0\.0\.1` + `X-Forwarded-For`), `PasswordResetCommandTest` (runs the command
  entry point against Testcontainers), `HealthEndpointTest`, `ApiErrorsTest`,
  `notifications.announcement.AnnouncementCatalogFileTest` (plain JUnit on the real
  `announcements.json`: the limits in deployment.md "Adding an Announcement to a release").
- Run with `../scripts/with-toolchain.sh ./gradlew test` from `backend/` (Docker must be running;
  one class: `--tests '*ItemSyncTest'`). The wrapper finds JDK 21 and Node 22 as `check.sh` does,
  so no `JAVA_HOME` or `source` is needed. CI runs `spotlessCheck`,
  `compileJava compileTestJava` and `test`.
- **Heap**: the test JVM has Gradle's default 512 MB. Spring keeps each test context it starts
  (one per distinct test configuration: `@Import`s, `properties`, `@DynamicPropertySource`);
  `src/test/resources/spring.properties` caps that cache at the 8 most recently used
  (`spring.test.context.cache.maxSize`), so a new test configuration does not raise what the suite
  needs. Unbounded, the heap still live when `medical.DocumentUploadOverHttpTest` started was
  ~270 MB and its 20 MB upload (copied several times on its way to the file store) ran out (#176);
  capped, ~220 MB. Reuse an existing test configuration where a test can; a test that sends a
  large body streams it (`BodyPublishers.concat`) rather than copying it.
- A test that fails only sometimes is fixed test-first, as on the web:
  `scripts/repeat-test.sh <path to the test class .java> [n]` red (some runs fail), fix, then n/n.
- `scripts/check.sh` runs everything from any directory: the guards and the cheap web steps first
  (`format`, `lint`, `typecheck`), then `./gradlew spotlessApply build`, then the web `test` and
  `build` (`--image` adds the image build and smoke test).

## Local development

- `scripts/dev.sh` starts the dev PostgreSQL (`deploy/docker-compose.dev.yml`), the backend
  (`bootRun` against it, port 8080) and Vite (port 5173) with the toolchain, waits until both
  answer and prints the local and network URLs; Ctrl-C stops the backend and Vite (the database
  keeps running).
- `dev.sh` keeps Document files in `~/.cache/family-app/dev-documents` (`DOCUMENTS_FOLDER`),
  shared by every checkout as the dev database is; `--fresh-db` leaves them (rows that no longer
  exist just leave their files behind).
- `scripts/dev.sh --fresh-db` first backs up the dev database to a printed path
  (`~/.cache/family-app/dev-db-backups/`), then empties it, so the app starts as a fresh install.
- When the branch has a Flyway migration not on `origin/main`, `dev.sh` refuses to start (the dev
  database would then fit only this branch); `--allow-new-migrations` backs it up first, to a
  printed path, then starts and applies them.
- Restore a backup with `pg_restore` in the dev database container (the command is in the header
  of `dev.sh`).
- Inspect the dev database with `scripts/db.sh "<sql>"`; `-c <container>` targets another
  PostgreSQL container, e.g. a Testcontainers one from `docker ps`.
