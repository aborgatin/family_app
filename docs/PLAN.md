# Family App — Initial Plan

A private app for our family: two adults (members) and two daughters (children: profiles, no login).
Vocabulary: see [`GLOSSARY.md`](../GLOSSARY.md).
Goal: **working and supportable** first, easy to extend, cheap to host, reusable by other families.

> This file is the initial plan only. What is actually built is described in
> [`docs/architecture/`](architecture/): [`backend.md`](architecture/backend.md),
> [`backend-mcp.md`](architecture/backend-mcp.md),
> [`frontend.md`](architecture/frontend.md), [`sync.md`](architecture/sync.md),
> [`deployment.md`](architecture/deployment.md).
> Key decisions and their reasoning live in [`docs/adr/`](adr/).

## 1. Product

- **Members:** husband and wife (the adults who log in). **Children** are profiles (no login); the
  model allows giving them accounts later.
- **UI language:** Russian only, not switchable. All UI strings in i18n resource files from day one;
  backend returns codes, not texts → adding a language = adding a file.
- **Deployment model:** one installation per family
  ([ADR-0004](adr/0004-single-family-deployment.md)). Public repo, MIT license.

### Release 1 — MVP

1. **Shopping lists**
   - Several shopping lists, named after where you buy (Супермаркет, Аптека, Хозтовары, Онлайн, …)
     ([ADR-0006](adr/0006-shopping-lists-replace-store-types.md)), each with optional **ordered
     categories** (e.g. Супермаркет: vegetables → dairy → bread …).
   - Item: name, optional description (details, a link), category, creator (who added it). No
     quantity.
   - Every shopping list has an unnamed category for ungrouped items, ordered among its categories;
     each category has its own add field.
   - Autocomplete from item history per list (names only; no auto-categorisation).
   - Done items move to the "bought" section (Куплено) that can be cleared.
2. **Todos**
   - Lists are **private** (owner only) or **shared** (both adults).
   - Item: name, Description, optional due date (a day, optionally a time) with reminder, optional
     assignee (a member, on shared lists), simple repeat (daily / weekly / monthly / yearly).
     Marking a repeating item done keeps it and adds the next occurrence
     ([ADR-0009](adr/0009-repeat-by-server-made-copy.md)).
   - Every item of every kind has its own screen: name, a large Description (plain text, links), who
     added it, who marked it done.
   - No subtasks, no location reminders.
3. **Children pages** (one per daughter)
   - Opened from tiles on Home («Дети», above the lists).
   - Any number of todo lists and wish lists per child, created on the child's page (always shared
     between members); none to start with.
   - Child profile with **user-defined child fields** (clothes size, shoe size, allergies, teacher's
     phone, …).
4. **Wish lists** for adults too — plain shared lists, no special "reserved/hidden" logic.
5. **Settings (admin) screen**, available to any adult: members, children, child fields. Categories
   and their order are edited on each shopping list. Fresh install is seeded with sensible defaults
   ([ADR-0005](adr/0005-configuration-vs-code.md)).
6. **Notifications**
   - Global on/off per member; mute per list (mutes notifications about added items, not reminders
     or items assigned to you).
   - Never notify about own changes.
   - Batching: "Даша добавила 7 товаров в Супермаркет" instead of 7 pushes.
   - Reminders (todo due dates) always fire unless notifications are globally off.
7. **Auth:** email + password, long-lived session per device, invite link to add the second adult.
   Passkeys later.
8. **Medical card** (M5.5, after M5; grilled 2026-11-16): one per Member and per Child. A Member's
   card is seen only by that Member; a Child's card by both Members. A Member reaches their own card
   from a «Медкарта» row on Home; a Child's card only from their Child page. Terms are in
   `GLOSSARY.md` (§ Medical).
   - Illnesses (bouts, created automatically by a Medicine dose or Temperature, joined within 48 h)
     and Conditions «Диагноз/наблюдение» (long-running: vision, teeth, chronic illnesses), both
     holding Illness events: Medicine dose, Temperature, Note event. Either can be Ended and
     resumed; Ended ones stay editable.
   - Medicines: one line of text each («Ибупрофен 20 мг/мл») in a Family list. No dose calculation:
     the amount is prefilled from that person's latest dose of that Medicine.
   - Documents: one file each (PDF or photo), on the card or on an event; stored in object storage,
     encrypted, not backed up ([ADR-0010](adr/0010-files-in-object-storage-without-backup.md));
     opened on demand, not synced to devices.
   - Out of M5.5: dose calculation and weight, next-dose timing, combining photos into a PDF, static
     facts (blood type, allergies), vaccinations.

### Later releases (outline only — to be brainstormed when we get there)

- **R1.4 — Goals and life areas** «Цели и сферы» (spec #151, grilled 2026-12-19, wanted by January
  2027): a personal module each Member turns on in Settings (off by default), seen only by that
  Member, like their own Medical card. Life areas rated 1–10 once a month and drawn as a wheel;
  yearly Goals with a Progress kind (Number, From habit, By tasks, None) and a Goal list whose dated
  items are the checkpoints; Habits with Check-ins and a Streak
  ([ADR-0011](adr/0011-habits-are-their-own-model.md)); a Monthly review with a Reminder on the 1st.
  Terms are in `GLOSSARY.md` (§ Goals). Out of it: shared or Child Goals, Assistant access (R1.5), a
  wide Mac layout.
- **R1.5 — Assistants (MCP)** «Ассистенты» (spec #167, grilled 2026-12-20): a remote MCP server
  built into the app, so Claude (claude.ai, Claude Code) and ChatGPT (chatgpt.com, Codex) act as the
  Member who connected them, through OAuth served by the app
  ([ADR-0012](adr/0012-assistants-connect-through-app-oauth.md)). Read: the family, lists, what is
  due, search, Goals; with the Medical permissions given on the consent screen, Medical cards and
  Documents. Write, through the sync push: lists and items (Goal lists included), Child field
  values, Check-ins, Area ratings, Number Goals, review answers, Goals and Habits (created and
  changed, #203); Medical records and an Assistant import of Documents. Never deletes, except
  undoing its own Assistant import within 7 days. Settings «Ассистенты» shows each Assistant,
  disconnects it and lists Assistant actions; Notifications say «через Claude». Terms are in
  `GLOSSARY.md` (§ Assistants). Out of it: Life areas edited by an Assistant, Members and Settings,
  uploads from a plain chat. Q4 of the grill (no Goals or Habits by an Assistant in v1) is reversed
  by #203 (2026-12-20): a plan worked out with an Assistant becomes Goals and Habits; still no
  delete, and Life areas stay app-only.
- **R2 — Recipes** «Рецепты» (spec #218, grilled 2026-12-22; before Links since 2026-12-21): the
  Family's recipes in two tabs, «Сохранённые» (everything lands there) and «Избранные». Added by
  hand or by an Assistant, which also moves the Telegram export in one import that can be undone.
  «В покупки» adds only what has to be bought, names without amounts, and remembers what is usually
  at home; chips above the Shopping list take a recipe's Items back. Covers work offline and are
  backed up ([ADR-0016](adr/0016-recipe-covers-beside-documents.md)). Ships as a trial Module
  (#234), off by default. Terms are in `GLOSSARY.md` (§ Recipes). Out of it: a menu by days, amounts
  in shopping, import from a website URL; cooking step by step, «Что едим» and the freezer are
  looked at again once recipes have been in use for some weeks.
- **R3 — Links** «Ссылки» (spec #235, grilled 2026-12-22): Links in Private or Shared Folders, saved
  from the iPhone's share sheet (an iOS Shortcut with a key per device), in the app or by an
  Assistant. The video archive is part of it: the app tries to keep a video's file, so it plays
  without the source's app and survives there being deleted
  ([ADR-0015](adr/0015-videos-encrypted-in-chunks.md)). A downloader (yt-dlp) pulls the jobs, first
  on the server, then on a laptop at home; no logins, cookies or proxies, and a refused video stays
  a Link. Ships as a trial Module (#234), off by default. Terms are in `GLOSSARY.md` (§ Links). Out
  of it: a "read" state, tags, transcripts; «Сделать рецептом» comes with it or after.
- **R4 — Travel planning:** trip page, itinerary, bookings, packing list (reuses lists), links
  (reuses R3).
- **Handover (was M6):** an install README so other families can run their own copy, and a hardening
  pass (security headers, login rate limits, what an outsider sees in the repo). The backup/restore
  drill (#29) is done and the repo is already public.

### Backlog (ideas, not committed)

- Medical card: combine several photos into one PDF Document; back up Document files
  ([ADR-0010](adr/0010-files-in-object-storage-without-backup.md)).
- Child field history: a per-field «Хранить историю» switch showing past values (e.g. a growth chart
  for «Рост»/«Вес»), built on the M4 value timeline
  ([ADR-0007](adr/0007-typed-child-fields-timeline-values.md)).
- Google Calendar integration — purpose TBD.
- Documents vault — first evaluate ready solutions (Paperless-ngx for scanned documents, Vaultwarden
  for secrets); drop from backlog if one fits.
- Move an Item to another List.
- Migrate the net-worth tracker from Google Sheets into the app.
- Native SwiftUI app (iPhone + Mac) on the same API, if PWA limitations become annoying.
- Release image tags: pushing a git tag `vX.Y.Z` on `main` makes CI retag the already-built SHA
  image with that name (`docker buildx imagetools create`, no rebuild); production pins
  `APP_IMAGE_TAG` to the release, so rolling back a buggy release is one `.env` line, and any future
  GHCR retention keeps release images. Caveat: migrations only go forward, so take a backup before
  each deploy (see `deployment.md` "Deploy and rollback").

### Explicitly out of scope

Chores/rewards, shared expenses, "reserved by" on wish lists, in-app calendar.

## 2. Architecture

```
 iPhone / Mac (PWA, installed to Home Screen / Dock)
   React + TypeScript + Vite, IndexedDB (Dexie) local store + outbox
        │  HTTPS REST  +  SSE (live updates)  +  Web Push (app closed)
        ▼
 Caddy (auto TLS, own domain)
        ▼
 Spring Boot 3 / Java 21 — modular monolith (serves API + built web app)
        ▼
 PostgreSQL (Flyway migrations)  ──nightly pg_dump──▶  Backblaze B2 + Cloudflare R2 (encrypted)
```

- **Client:** PWA first, native later if needed ([ADR-0001](adr/0001-pwa-first-client.md)).
  Share-to-app on iOS via a Shortcut that POSTs to the API.
- **Backend:** Spring Boot 3, Java 21, Spring Security (session auth), one deployable split into
  feature packages (`family`, `lists`, `notifications`, later `mcp`, `recipes`, `links`, `trips`).
- **UI:** iOS-style (large titles, grouped lists), iPhone first and Mac-ready; Tailwind + Radix +
  our own `shared/ui` kit, which feature screens are built from exclusively; light and dark theme
  ([ADR-0008](adr/0008-ios-style-ui-kit.md); design brief `docs/design.md` arrives with M1.5).
- **Database:** PostgreSQL ([ADR-0002](adr/0002-postgresql.md)).
- **Sync:** offline-first with outbox + per-record versions, last-write-wins per field
  ([ADR-0003](adr/0003-sync-model.md)).
- **Hosting:** one Hetzner VPS (~€5–10/month) with Docker Compose: `app`, `postgres`, `caddy` (+
  the optional video downloader from R3). Own domain (~€10/year), required for HTTPS / Web Push.
- **CI/CD:** GitHub Actions → tests → one Docker image (web bundle inside) → GHCR. Deploy: `docker
  compose pull && docker compose up -d`.

### Core data model

| Entity | Key fields |
|---|---|
| `Family` | id, name (exactly one row per installation) |
| `Member` | id, family, email, password hash, display name, notifications_enabled |
| `Child` | id, family, name, color, birthday |
| `ChildField` / `ChildFieldValue` | user-defined profile fields with a value type (`TEXT`/`DATE`), and a timeline of values per child ([ADR-0007](adr/0007-typed-child-fields-timeline-values.md)) |
| `Category` | id, list (shopping only), name, sort order |
| `List` | id, kind (`SHOPPING`/`TODO`/`WISH`), visibility (`PRIVATE`/`SHARED`), owner, child?, name, Unnamed category position (shopping) |
| `Item` | id, list, text, description, category? (none = the Unnamed category), done, due date?, due time?, repeat?, assignee? (member), created_by, done_by |
| `ItemHistory` | list + name, last used (autocomplete; names only) |
| `ListMute` | member, list |
| `PushSubscription` | member, endpoint, keys |

All mutable rows carry `version` (monotonic, for sync), `updated_at`, `deleted` (soft delete for
sync). Later modules (recipes, links, trips) get their own tables and **reuse** `List`/`Item` where
they hold a list (e.g. trip packing list).

## 3. Repository layout

```
/backend   Spring Boot app (Gradle)
/web       React PWA
/deploy    docker-compose.yml, Caddyfile, backup scripts, .env.example
/docs      PLAN.md, adr/, architecture/ (what is built: backend, frontend, sync, deployment)
```

Secrets only in the server's `.env`, never in git.

## 4. MVP task breakdown

**M0 — Skeleton & deploy pipeline**
- [ ] Gradle Spring Boot project, Postgres via Docker Compose locally, Flyway baseline.
- [ ] Vite + React + TS PWA skeleton (manifest, service worker, i18n with `ru` only).
- [ ] Single Docker image (backend serves web bundle); GitHub Actions build + push to GHCR.
- [ ] Hetzner VPS, domain, Caddy, `.env.example`, nightly backup + documented restore.
- [ ] Create `docs/architecture/` (backend, frontend, sync, deployment).

**M1 — Family & auth**
- [ ] Member registration of first adult (bootstrap), login, long-lived session, invite link.
- [ ] Settings screen: members, children, child fields.
- [ ] Default seed data on first start.

**M1.5 — UI foundation**
- [ ] ADR-0008, design brief `docs/design.md`, standards rule U1; Tailwind, the `shared/ui` kit with
  its Mac behaviour, the app shell, light/dark theme.
- [ ] Restyle the auth screens (`/setup`, `/login`, `/invite/:token`, `/reset-password/:token`).
- [ ] Restyle Home and Settings: edit mode, swipe-to-delete, auto-save, Child screen, password
  screen, theme switch.

**M2 — Lists core + sync**
- [ ] `List`/`Item` CRUD API with versions and soft deletes.
- [ ] Sync endpoints: push outbox ops, pull changes since version N.
- [ ] Client local store (Dexie), outbox, offline handling, SSE live refresh.
- [ ] Minimal generic List screen to exercise sync on real phones: «Списки» on Home, «Новый список»
  (name, kind, Visibility), and a List screen to add Items, edit their text, mark them Done and
  delete them. M3 and M4 build their kind-specific screens on it. Children and Child fields move
  onto the local store + outbox too.
- [ ] Faster CI: on a pull request, run the `backend` job only when `backend/` changed and the `web`
  job only when `web/` changed (plus the workflow file itself). Skip per job (e.g. a changes job
  with `dorny/paths-filter`, then `if:`), not with workflow-level `paths:`: once `main` requires
  these checks (#17), a skipped workflow leaves them pending forever, while a skipped job counts as
  passed. The `image` job still runs whenever either changed, and every job still runs on pushes to
  `main`.

**M3 — Shopping**
- [ ] Spec [#67](https://github.com/aborgatin/family_app/issues/67).
- [ ] Ordered Categories per Shopping list, the Unnamed category, an add field per Category, the
  «Категории» screen.
- [ ] Description on Items of every kind, written inline under the name.
- [ ] Bought section + Clear.
- [ ] Autocomplete from `ItemHistory` (names only); a name can be removed from it (#78).
- [ ] Default Shopping lists, created at first-Member registration, not by a migration, since a List
  needs an Owner (that Member is Owner, Visibility Shared; no backfill for existing installations):
  Супермаркет («Еда» → «Бытовая химия») and Аптека ([ADR-0005](adr/0005-configuration-vs-code.md)).

**M4 — Todos & children**
- [ ] Spec [#81](https://github.com/aborgatin/family_app/issues/81).
- [ ] Due date (a day, optionally a time), Assignee and Repeat on todo items; Repeat by a
  server-made copy ([ADR-0009](adr/0009-repeat-by-server-made-copy.md)); open todo items ordered by
  Due date; «Выполнено» shows the last 7 days, the rest behind «Выполненные ранее», where «Скрыть»
  moves them all at once.
- [ ] Item screen for every kind: name, large Description, Done, Creator, and the todo fields.
- [ ] «Дети» tiles on Home; Child page with the Child profile and Child lists (Todo and Wish lists
  created there, always Shared, deleted with the Child). Member wish lists stay plain Shared Wish
  lists: nothing to build.
- [ ] Child field values stored as a timeline of entries; the Child profile shows the latest entry,
  edited in place, and the birthday ([ADR-0007](adr/0007-typed-child-fields-timeline-values.md)).

**M5 — Notifications**
- [ ] Spec [#104](https://github.com/aborgatin/family_app/issues/104).
- [ ] Web Push subscription (iOS 16.4+ installed PWA), global toggle, per-list mute.
- [ ] Change notifications with batching (skip own changes); due-date reminder scheduler.

**M5.5 — Medical card** (spec now, implementation after M5)
- [x] Grill (2026-11-16); decisions in §1, item 8.
- [x] Spec [#128](https://github.com/aborgatin/family_app/issues/128) and tickets #129–#137.
- [ ] Member and Child cards, Illnesses and Conditions with events, Medicines, Documents in object
  storage.
- [ ] A Notification to the other Member when a Medicine dose is logged on a Child's card (no
  medicine details on the lock screen).
