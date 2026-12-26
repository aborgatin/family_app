# Coding Standards

Read by the `/code-review` agent. Apply **every rule** below to every changed file in the diff;
cite the rule ID (e.g. `B2`) in each finding. A rule with no violation needs no mention.

Stack and decisions: [`docs/PLAN.md`](docs/PLAN.md), [`docs/adr/`](docs/adr/). Vocabulary: [`GLOSSARY.md`](GLOSSARY.md).
UI look and component rules: [`docs/design.md`](docs/design.md).

## Baseline

These community guides are the default for anything this file does not cover. Flag a departure only
when it hurts readability or correctness; style nits the tooling below accepts are not findings.

- Java: [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html)
- TypeScript: [Google TypeScript Style Guide](https://google.github.io/styleguide/tsguide.html)
- React: [Rules of React](https://react.dev/reference/rules)
- Frontend structure: [Bulletproof React](https://github.com/alan2207/bulletproof-react) (feature folders)

## Enforced by tooling

M0 sets these up; CI runs all of them and fails the build on any violation. A review trusts a green
CI for everything they check and spends its attention on the judgement rules further down. If the
diff disables, weakens or bypasses one of them (config change, suppression comment, `@SuppressWarnings`,
`eslint-disable`, `// @ts-expect-error`), that **is** a finding unless the line carries a reason.

| Tool | Scope | Covers |
|---|---|---|
| Spotless + google-java-format | `/backend` | Java formatting, import order |
| Error Prone | `/backend` | common Java bug patterns at compile time |
| Spring Modulith `ApplicationModules.verify()` test | `/backend` | module cycles, access to another module's internal packages |
| `tsconfig` `strict: true` | `/web` | null safety, implicit `any` |
| typescript-eslint `strict-type-checked` | `/web` | unsafe `any`, floating promises, unnecessary conditions |
| eslint-plugin-react-hooks | `/web` | Rules of Hooks, exhaustive effect deps |
| Prettier | `/web` | TS/TSX/CSS/JSON/Markdown formatting |
| eslint-plugin-i18next `no-literal-string` | `/web` | literal text in JSX and user-visible attributes (I2) |
| i18next typed resources | `/web` | unknown i18n keys are type errors (I2) |
| ESLint `no-restricted-imports` (per-folder rules) | `/web` | imports into another feature only via its `index.ts`; `shared → features → app` direction (M3) |
| ESLint `no-restricted-syntax` (`u1/features-only-shared-ui`) | `/web/src/features` | raw `button`/`input`/`select`/`textarea`/`form`/`a` elements, `className`/`style` props and `createElement`/`cloneElement` (U1) |
| ESLint `no-restricted-imports` (feature blocks) | `/web/src/features` | `@dnd-kit/*`, `lucide-react`, `@radix-ui/*` outside `shared/ui` (U1) |
| ESLint `no-restricted-syntax` (`n1/glossary-names…`) | `/web/src` | glossary avoid-words as a word of an identifier: `user`, `adult`, `gender`, `task`, `completed`… (N1) |
| ESLint `no-restricted-syntax` (`design/colour-tokens-only`) | `/web/src` | colours written into code (hex, `rgb(…)`, `color-mix(…)`…) instead of a `theme.css` token (docs/design.md) |
| Vitest `shared/ui/theme.test.ts` | `/web` | WCAG AA (4.5:1) for every text/background token pair, light and dark |
| `scripts/check-migrations.sh` | Flyway migrations | changed/deleted migrations merged to `main`, new versions not above `main`'s highest (S5) |
| `scripts/check-error-codes.sh` | `/backend` + `/web` | a server error code with no client message, a client message for a code the server no longer sends, a mapped key with no text in `ru.errors.json` (I3) |
| `scripts/check-shell.sh` | tracked `*.sh` | a pipe into `grep -q` or `head` in a script with `set -o pipefail` (fails at random when the reader exits early) |
| ArchUnit `ClockTest` | `/backend` | a bare `Instant.now()`, `LocalDate.now()`… instead of the injected `Clock`; `Clock.system…()` outside the one `Clock` bean (`TimeConfig`); `ZoneId.systemDefault()` outside `InstallationTime` |
| ArchUnit `ObjectMapperTest` | `/backend` | a `new ObjectMapper()` or `JsonMapper.builder()` outside a `@Configuration` class (take Boot's bean) |
| `GlossaryNamesTest` | `/backend/src/main` | a class, field or method named with a glossary avoid-word, the web's `GLOSSARY_AVOID` list (N1) |
| `RussianCopyTest` | `/backend/src/main` | Russian in a Java string literal, or in another file, outside the files allowed to hold it (I1) |
| `scripts/check-error-codes.sh` (mcp) | `/backend` `mcp` | an error code written as a bare string in the `mcp` module instead of a `ToolErrors` constant |
| `scripts/check-doc-width.sh` | `docs/**/*.md` | a prose line over 100 characters |
| `scripts/check-doc-index.sh` | `docs/architecture/*.md`, `docs/design.md` | an index that differs from the headings, a part over 15 KB, a section over 15 KB whose subheadings aren't in the index |
| Vitest `src/test/unhandledRequests.ts` | `/web` tests | a request without an MSW handler |
| `WebBundleServingTest` | `/backend` tests | a test's real server listening beyond `127.0.0.1` (`server.address` in the test config, #180) |
| ArchUnit `WebOnlyBeansTest` | `/backend` | a `@RestController` or `@Controller` without `@ConditionalOnWebApplication` (operator commands start without a web server) |
| ArchUnit `ModulePublicApiTest` | `/backend` | a public type in a module's root package that the module's `package-info.java` does not name (M1) |
| ESLint `reuse/dates-from-shared-dates` | `/web/src` | a `YYYY-MM-DD` day parsed by hand (`split('-').map(Number)`, a `\d{4}-` pattern in a regex literal or a `RegExp` string) outside `@/shared/dates` |
| eslint-plugin-testing-library (async rules) | `/web` tests | an un-awaited async query or util, `waitFor` around a `getBy`, side effects or several assertions in `waitFor` |
| ESLint `reuse/store-versions-in-older-store` | `/web` tests | a test declaring the local store's versions instead of `upgradeStoreFrom` (`@/test/olderStore`) |
| ESLint `reuse/list-layout-from-sortable` | `/web` tests | a test faking `getBoundingClientRect` instead of `layOutRows` (`@/test/sortable`) |
| ESLint `reuse/sideways-scroll-has-own-swipes` | `/web/src` `.tsx` | a sideways scroller (`overflow-x-auto`, `overflow-x-scroll`, `snap-x`) in a file that spreads no `OWN_SWIPES`: a swipe right in it would also go back |
| ESLint `@typescript-eslint/no-restricted-imports` (`data-access/components-use-hooks`) | `/web/src` `.tsx` | components importing `@/shared/sync` writers or internals, or Dexie (frontend.md "Data access") |

## Modules and boundaries

**M1 — One backend module per feature.** Each feature (`family`, `lists`, `notifications`,
`links`, later `recipes`, `trips`) is a top-level package under the application package, which Spring
Modulith treats as a module. The module's root package holds its public API (services, events, DTOs
other modules may use); everything else lives in sub-packages and is internal. New code goes into
the module that owns the concept, not into a shared `util`/`common` dumping ground.

**M2 — Modules talk through public API or events.** Another module's repository, entity or internal
service is off limits even when the Modulith test would not catch it (e.g. reaching it by a shared
table in SQL). Cross-module side effects such as "item added → notify" go through Spring application
events published by the owning module. A type another module needs (an enum, a record) is made
public in the owning module's root package and used from there; a copy of its values in another
module breaks M2.

**M3 — One frontend feature folder per feature.** `web/src/features/<feature>/` holds that feature's
components, hooks, API calls and local-store access, and exposes what others may use via its
`index.ts`. Imports from another feature go through that `index.ts` only. Dependency direction is
`shared (components, lib, i18n) → features → app (routes, providers)`; a feature never imports from
`app`, and `shared` imports from neither.

## API and i18n

**I1 — The API returns codes, never human text.** Errors, validation messages, notification payloads
and enum-like values travel as stable machine codes plus parameters, e.g.
`{"code": "list.not_found", "params": {"listId": "…"}}`. Any Russian (or any natural-language) string
in backend code outside log messages and seed data is a finding. Push notification text is rendered
from a code + params via the same message files, with two deliberate exceptions: an Announcement
(spec #120) carries its hand-written `title` and `body` from the operator's catalog
(`announcements.json`), shown as written (frontend.md "PWA"), and the Update summary a release with
two or more Announcements sends instead carries the server's own Russian `title` and `body`
(«Приложение обновилось»; spec #219, `Announcements.UPDATE_SUMMARY`). The MCP server speaks to an Assistant, not
to the web app: its tool errors add a short Russian `message` to the code and params (spec #167
"Tools", `mcp.server.ToolErrors`), its results use the app's Russian names where the data has no
name of its own (the Unnamed category as «Без категории», spec #167 "Tools"), the Assistant actions
log stores the Russian sentence each write tool makes («Добавил 12 товаров в «Mercadona»», spec #167
"Assistant actions log", `mcp.server.Summaries`), which Settings shows as it is, the name of an
Illness an Assistant's dose or Temperature starts («Болезнь 19 декабря 2026», as the web app names
it; `Summaries.newIllnessName`), the name «Задачи» of the Goal list `create_goal` creates (as the
web's `goalListWrite` names it; `GoalWrites.GOAL_LIST_NAME`), and its tool descriptions and
`instructions` are English prose for the model (`backend-mcp.md`). The iOS Shortcut can't map codes
either: every answer under `/api/shortcut/` adds a short Russian `message` it shows as it is (spec
#235, `links.shortcut.ShortcutMessages`). The title and description a Link takes from a post's page are
stored texts, so the server's words in them are Russian too («Видео от …», «Публикация от …»,
«Автор: …»; spec #279, `links.preview.PageTexts`).

**I2 — Every UI string comes from the i18n files.** All user-visible text in `/web` (labels,
placeholders, `aria-label`, `title`, toasts, empty states) goes through the i18n function with a key
in the `ru` resource file. A literal string in JSX or in a user-visible prop is a finding. Plurals and
gendered verbs («добавил/добавила») use the i18n library's plural/context features, not string
concatenation.

**I3 — Error codes are mapped, not echoed.** The client maps each API error code to an i18n key; an
unknown code falls back to a generic message key. Displaying `error.code` or a server message raw is a
finding. `scripts/check-error-codes.sh` (CI and `scripts/check.sh`) fails when a server code has no
client mapping, the client maps a code the server no longer sends, or a mapped key has no text in
`ru.errors.json`, which the backend reads too (a text only the web can show, one with plural forms:
`WEB_ONLY_KEYS` there).

## UI (ADR-0008)

**U1 — Screens are built only from `shared/ui`.** Code in `web/src/features/**` composes the
components of `web/src/shared/ui` ([ADR-0008](docs/adr/0008-ios-style-ui-kit.md),
[`docs/design.md`](docs/design.md)): no raw `button`, `input`, `select`, `textarea`, `form` or `a`
elements, no `className` or `style` props, and no UI library (`@dnd-kit/*`, `lucide-react`,
`@radix-ui/*`) imported directly. A look the kit doesn't have yet is added to `shared/ui` first,
as a component or a prop, with its section in `docs/design.md`. Tests are exempt. Lint checks the
listed elements and props; other ways around the kit (an inline SVG, `dangerouslySetInnerHTML`,
a raw element styled from a stylesheet) are findings too.

## Sync and data (ADR-0003, ADR-0004, ADR-0005)

**S1 — Every syncable table has `id UUID`, `version`, `updated_at`, `deleted`.** "Syncable" means
any table whose rows the client stores locally and keeps up to date through sync: lists, items,
categories, members, children, child fields, and every future module's equivalent. The authoritative
list lives in `docs/architecture/sync.md`; a new syncable table is added there in the same PR.
Server-only tables are not syncable even if the client sees their rows through a REST call: invites,
sessions, push subscriptions. A new Flyway migration creating such a table without all four columns is
a finding.

**S2 — Every write bumps `version`; deletes are soft.** Any code path that changes a syncable row
sets a new version from the global monotonic sequence and updates `updated_at`. Removing a row means
`deleted = true`; an SQL `DELETE` or `repository.delete…` on a syncable table is a finding (purging
old soft-deleted rows in a dedicated, documented job is the only exception).

**S3 — Sync operations are idempotent.** IDs are generated on the client; applying the same outbox
operation twice must leave the same state. Server code that generates IDs for client-created rows,
or that would double-apply on retry (e.g. increments, appends), is a finding.

**S4 — Client mutations go through the outbox.** UI code writes to the local Dexie store and enqueues
an outbox operation; it never calls a mutating REST endpoint directly. Reads render from the local
store, refreshed by the sync pull (triggered by SSE). A delete that can be undone for a few seconds
(`deferDelete`, #287) is written to both only once it can't be: until then it is in memory.
_Exception_: auth, Invites, Member account changes and push subscriptions (bootstrap, login, logout,
creating/revoking/accepting an Invite, display name, password, the Notifications switch, the Goals switch, the New Ideas switch, this
device's push subscription, disconnecting an Assistant in Settings «Ассистенты», creating and revoking a Shortcut key) call their REST endpoints directly and are online-only by design,
because they need the server's answer immediately. So does a Document upload (`POST
/api/documents`) and a Recipe's cover (`POST /api/recipes/{id}/cover`) and a video as a new Link (`POST /api/links/videos`): the file never goes through sync, and the row arrives with the next pull. So does asking the server to get a Link's video from its source (`POST /api/links/videos/downloads`), and asking it to keep a Link's page, or get it again (`POST /api/links/kept-pages`). Logout alone also works offline: the device logs
out at once and tells the server when it can (pending logout, `frontend.md`).

**S5 — Migrations are append-only.** A change to a Flyway migration file already merged to `main` is a
finding; the fix is a new migration. A migration that exists only on a ticket's
branch may still be fixed in place; on an integration branch it is only renumbered, once `main` has a
version as high as its own (`scripts/merge-gate.sh` checks that).
`scripts/check-migrations.sh` enforces this in CI.

**S6 — One family, no tenancy.** Code assumes exactly one `Family` row (ADR-0004). Tenant-scoping
logic (`familyId` filters, per-family caches, multi-tenant config) is unneeded complexity.

**S7 — Family-specific data is data, not code** (ADR-0005). List names, categories, child fields and
other per-family values come from the database (seeded on first start), never from constants or
enums. List kinds, visibility values and repeat rules are code. One exception: the name «Задачи» of
the Goal list an Assistant's `create_goal` creates is a constant (`GoalWrites.GOAL_LIST_NAME`), as
the web's `goalListWrite` names it and the app never shows it (I1).

**S8 — A write worked out from missing rows waits for the pull.** On a new login, and just after an
update adds a table, the local store has no rows although the server may have them. A write that
reads "no rows" as "never chosen" (a default, the first placing of every entry, a "first" row) is
offered only once `useTablePulled(table)` is `true`: made earlier, it replaces what the Member set
on another device. A write of one field the Member just set doesn't depend on other rows and needs
no wait.

## Security

**A1 — The server enforces Visibility.** Every endpoint and sync pull that returns or changes a List
or Item checks that a Private list is accessed only by its Owner. Hiding it in the UI is not
enforcement. Missing check = finding, even if no current screen exposes the path.

**A2 — No secrets in git.** Credentials, VAPID keys and tokens come from environment/`.env`;
`.env.example` holds placeholders only. The one exception is fixed keys (a VAPID pair, a Document
encryption key) for local runs and tests only, marked as non-secret where they are committed
(`scripts/lib/dev-secrets.env`,
`backend/src/test/resources/config/application.yml`) and never used by an installation.

## Tests

**T1 — Tests hit the public seam.** Backend behaviour is tested through the HTTP API (MockMvc or a
real port) against PostgreSQL via Testcontainers, not H2. Frontend components are tested by
rendering and interacting as a user would (Testing Library queries by role/label text), asserting on
what the user sees. Tests that call private methods, assert on internal state, or mock the module
under test are findings.

**T2 — Changed behaviour has a test.** A behaviour change or bug fix without a test that would fail
without it is a finding. Pure refactors and config changes are exempt.

**T3 — After a write or a sync step, a web test awaits the screen.** A screen shows the local
store's copy, which re-renders when a push or pull lands, so the assertion that follows an action,
or a wait on the fake sync server, is an awaiting one (`findBy…`, or `waitFor` around the
expectation). A synchronous `getBy…` assertion on a value the write or sync changes, right after
awaiting the server, is a finding: it passes alone and fails under load (46f81fc, 2e005f1).

**T4 — A shared piece's behaviour is tested on the piece itself.** A diff that changes what a shared
hook, component or helper does has tests of that piece, not only of the screen that needed the
change; without them it is a finding. The other screens that use it have no reason to be in the
diff: a change to the auto-save hook made for one screen would have let one Member's text overwrite
the other's, unseen, on every screen (#279).

## Naming

**N1 — Use GLOSSARY.md terms.** Class, table, column, endpoint, variable, i18n key and test names use
the canonical English term (`Member`, `Child`, `Item`, `Done`, `Creator`, `Owner`, `Assignee`,
`Repeat`, `ShoppingList`…). A term from a glossary entry's _Avoid_ line (`User`, `Task`, `StoreType`,
`completed`, `recurrence`, `author`…) is a finding. In `/web`, lint already rejects the avoid-words
that have no other meaning in code (the list in `web/eslint.config.js`), and `GlossaryNamesTest`
rejects the same words in `/backend` class, field and method names; review the rest (avoid-words
that are also ordinary words, like section or entry, and local names in `/backend`), and a canonical
term used for something else (a `ChildPage` that isn't the glossary's Child page). A new domain
concept with no glossary entry is a finding asking for a GLOSSARY.md update in the same PR.
_Exception_: for Ideas, `author` and `details` are the canonical terms (GLOSSARY "Idea": an Idea's
or a comment's author, an Idea's details), not avoid-words: in the `ideas` module, its events as
`notifications.idea` reads them, the Ideas tools in `mcp.server` (`IdeaReads`, `IdeaWrites`, their
`Tools` definitions and `Summaries`; their answers and arguments: `author`, `details`,
`ask_author`), and `web/src/features/ideas`; the lint allows `author` in that
folder and in `links` only (`termIn` in `GLOSSARY_AVOID`, tested in
`web/src/test/lintRules.test.ts`). `author` is also who wrote a Kept page (GLOSSARY "Kept page"),
in the `links` module and `web/src/features/links`. Anywhere else they still are findings. Likewise `note` for a Recipe (GLOSSARY "Recipe": its note
«Заметка»), in the `recipes` module, the Recipes tools in `mcp.server` (`RecipeReads`,
`RecipeWrites`, their `Tools` definitions) and `web/src/features/recipes`, and for a Link
(GLOSSARY "Link"), in the `links` module, the Links tools in `mcp.server` (`LinkReads`,
`LinkWrites`, their `Tools` definitions) and `web/src/features/links`, only.
