# Frontend

What exists in `/web` after Spec #1 (M0 + M1), the M1.5 UI foundation (spec #35) and M2 so far
(spec #3: the sync core #52, Lists #55, #56, Items #57, Done #58). Rules:
[`CODING_STANDARDS.md`](../../CODING_STANDARDS.md) (M3, I2, I3, S4, T1, U1). Look, tokens and
component rules: [`design.md`](../design.md). Backend contract: [`backend.md`](backend.md).

## Contents

Read this index, then only the sections for your area (`scripts/check-doc-index.sh` keeps it in
step with the headings).

- [Stack](#stack): libraries and versions, npm scripts, running a script or test with the toolchain,
  local development
- [Folders and import rules](#folders-and-import-rules): the `src/` tree, feature folders, layer
  direction and the lint that enforces it (M3)
- [Routing and the auth guard](#routing-and-the-auth-guard): every route and screen, `AuthGuard`,
  session states, an unknown address, a screen that throws, logout and pending logout, an
  Assistant's login and consent screen
- [API client and errors](#api-client-and-errors): `@/shared/api`, CSRF, `ApiError`, mapping error
  codes to messages (I3)
- [Local store and sync](#local-store-and-sync): the Dexie store and its versions, the Outbox, the
  sync engine, pulls and SSE
- [Data access](#data-access): the rule, one hook per synced feature, and the hooks and screens of
  Children, Lists and Items
  - [Children and Child field hooks](#children-and-child-field-hooks): `useChildren`, `useChild`,
    `useChildFields`, `positionAfterMove`, `useChildFieldValues`
  - [Lists and the List menu](#lists-and-the-list-menu): `useLists`, `ListPage`, `useListMenu`,
    «Удалить» and its undo (`deleteList`, `DeletedListToast`)
  - [List settings and «Категории»](#list-settings-and-категории): `ListSettingsPage`, Visibility,
    `MuteSection`, «Переносить купленное вниз», `CategoriesPage`, `ListMissing`
  - [List icons and «Новый список»](#list-icons-and-новый-список): `listIcon`, `ICON_PICTURES`,
    `NewListSheet`, `KIND_TEXTS`, the Lists on «Списки»
  - [Child lists and Goal lists](#child-lists-and-goal-lists): `ListsSection` on the Child page,
    `useGoalHome`, where a List goes back to (`useListBack`)
  - [Pins and «Закреплённые»](#pins-and-закреплённые): `usePin`, `usePinnedListIds`,
    `PinnedSection` on Home
  - [Categories and Item history](#categories-and-item-history): `useCategories`, `categoryOrder`,
    `itemsByCategory`, the Unnamed category, `useItemHistory`
  - [Items: the useItems hook](#items-the-useitems-hook): the order of Items, `doneItems` and the
    Done window, repeating Items, adding a name the List has, what each write sends
  - [Items on the List screen](#items-on-the-list-screen): `ItemsSection`, `EditableRow`, `AddRow`,
    the Done section and «Очистить»
  - [Todo list rows and «Выполнено»](#todo-list-rows-and-выполнено): the Due date, ↻ and Assignee
    line (`itemCaption`), «Выполненные ранее» (`DoneEarlierPage`), «Скрыть» (`hideDone`)
  - [Shopping list Categories and bought Items](#shopping-list-categories-and-bought-items): the
    Items by Category (`ShoppingItems`), the Category chip, suggestions, bought kept in place
    (`keepBoughtInPlace`)
  - [The Item screen](#the-item-screen): `ItemPage`, `TodoFields` («Срок», «Время», «Повтор»,
    «Ответственный»), who added it and marked it Done, «Подробнее»
  - [Loads, Members and logout](#loads-members-and-logout): `useLoad`, `Load` and `LocalLoad`,
    `useFamilyMembers`, `useMembers`, `useLogout`, what stays online only
  - [«Что нового»](#что-нового): the Announcement list, `AnnouncementListPage`
  - [Invites](#invites): `useInvites`, `useInviteMember`, copying the link, «Отозвать»
  - [Child colors and Avatars](#child-colors-and-avatars): `childColors.json`, `childAvatars.json`,
    `@/shared/palette`
- [i18n](#i18n): the `ru` resource file, key naming, plurals and gendered verbs (I2)
- [Look and theme](#look-and-theme): Tailwind tokens, light and dark theme, where the UI kit is
  specified
- [Settings](#settings): the table of contents `/settings`, every screen with its route and
  component, auto-save, footer lines and edit-mode lists (`useFooterLines`, `useEditableList`)
  - [«Профиль», logout and the password](#профиль-logout-and-the-password): `ProfileSettings`,
    `LogoutSection` and its warning, `PasswordPage`
  - [«Уведомления» and this device's push](#уведомления-and-this-devices-push): the
    switch (`NotificationsSection`), `readPushState`, `subscribeThisDevice`, `resyncSubscription`,
    `forgetSubscription`
  - [«Ассистенты» and their actions](#ассистенты-and-their-actions): `AssistantsPage`, «Подключить
    ещё», «Отключить», the log `AssistantActionsPage`
  - [«Команда «В Семью»»](#команда-в-семью): `ShortcutKeysPage`, the Shortcut keys
  - [«Взрослые и дети»](#взрослые-и-дети): `FamilyPage`, its «+», `ChildrenSettings`,
    `NewChildSheet`
  - [«Поля профиля»](#поля-профиля): `ChildFieldsPage`, `NewChildFieldSheet`
  - [A Child's settings](#a-childs-settings): `ChildSettingsPage`, `ChildRows`, «Удалить ребёнка»
- [Home «Дети» and the Child page](#home-дети-and-the-child-page): Child cards, «Разделы» and
  «Сегодня» on Home, the screen «Главный экран» (Home block and Module choices), Trial Modules, the
  Child page, Child lists and fields
- [Medical cards](#medical-cards): «Медкарта» of a Member or a Child, whose card it is (`Person`)
  - [The card](#the-card): its entries on Home and the Child page, `MedicalCardPage`,
    «Диагнозы/наблюдения», «Болезни», «Завершённые»
  - [The Illness screen](#the-illness-screen): `IllnessPage`, of an Illness or a Condition: its
    event rows, «Завершить», «Удалить»
  - [Event sheets](#event-sheets): `EventSheet`, `EditEventSheet` («Перенести в…»),
    `NoteEventSheet`, `TemperatureSheet` and its wheel, `DoseSheet`
  - [Medicines in Settings](#medicines-in-settings): «Лекарства», `MedicinesPage`,
    `NewMedicineSheet`
  - [Medical card rules and data](#medical-card-rules-and-data): `illnessRules.ts`,
    `useMedicalCard`, `useMedicines`
  - [Documents](#documents): `DocumentsPage`, `DocumentSheet`, `DocumentPage` and why a PDF opens in
    its own window, `useDocuments`, `useDocumentFile`
  - [Documents on events](#documents-on-events): attaching a file in an event's sheet, 📎,
    `useEventDocuments`, an Illness's «Документы»
  - [Medical card store and tests](#medical-card-store-and-tests): dependent tables, test files
- [Goals](#goals): «Цели и сферы»: `features/goals`, the name-based ids and orders of its rows
  (`goalsRows.ts`)
  - [The Goals switch and the hub](#the-goals-switch-and-the-hub): `useGoalsSwitch`, the Home tile,
    `GoalsHubPage` (`/goals`), `TurnOnOffer`, «Выключить цели»
  - [Life areas](#life-areas): `useLifeAreas`, «Сферы» (`LifeAreasPage`), the Anchor, deleting one
  - [Area ratings and the Monthly review](#area-ratings-and-the-monthly-review): `useAreaRatings`,
    `WheelSection`, `MonthlyReviewPage`, `reviewSummary`, `useMonthlyReviews`, the archive «Итоги»
  - [Goals data and rules](#goals-data-and-rules): `useGoals`, `goalRules.ts` (years, Year marker,
    progress), `goalTexts.ts`, `useGoalCounts`
  - [The hub's Goals and «Новая цель»](#the-hubs-goals-and-новая-цель): `GoalsOfYear`, the year
    switcher, `NewGoalSheet`
  - [The Goal page](#the-goal-page): `GoalPage`, «Прогресс», the steps «Задачи», «Перенести в 2027»
    (`useCarryOver`)
  - [Habits and Check-ins](#habits-and-check-ins): `useHabits`, `useCheckIns`, the Streak
    (`habitRules.ts`), `HabitsToday`, `HabitsPage`, `NewHabitSheet`
  - [Departures from spec #151](#departures-from-spec-151): what differs from the spec on purpose
  - [Goals tests](#goals-tests): the test files, `@/test/goals`
- [Ideas](#ideas): «Идеи»: the Home tile and its count, the list `/ideas` and its segments, the
  sheet «Новая идея», an Idea's screen `/ideas/:ideaId` and its status steps, the Discussion and
  declining, the New Ideas switch «Новые идеи» on Settings «Уведомления»
- [Lessons](#lessons): «Занятия»: the Courses by person `/lessons`, the sheet «Новое занятие», a
  Course's screen and its form «Изменить», the count of paid Lessons left
- [Links](#links): «Ссылки»: `features/links` and its test files
  - [Links data and rules](#links-data-and-rules): `useLinks`, `useFolders`, the Folder offered
    first, `linkAddress.ts`, `findLinks`, `shownTitle`
  - [«Ссылки», a Folder and a Link](#ссылки-a-folder-and-a-link): `LinksPage` and its search,
    `FolderPage`, `LinkPage`, «Новая ссылка», descriptions, editing them, preview pictures
  - [Kept videos and downloads](#kept-videos-and-downloads): `VideoSection`, uploading,
    `VideoFields`, `VideoDownload`, `askForVideo`
  - [Kept pages](#kept-pages): `useKeptPage`, `KeptPageSection`, the «⋯» of a Link (`LinkMenu`),
    articles, `LinkReadingPage`, a post's pictures and those on the device (`usePostPictures`)
  - [Device copies](#device-copies): `deviceVideos`, `DeviceVideoKeeper`, the queue, playing
    offline, «Видео на устройстве»
- [Recipes](#recipes): «Рецепты»: the two tabs of `/recipes`, search and filters, a Recipe's screen
  and its servings stepper, «В покупки», its form, covers, the chips «Из рецептов» above a Shopping
  list, the rule for comparing Ingredient names
- [PWA](#pwa): manifest, icons, the service worker (precache, push, tap), the push payload contract,
  updates
- [iOS and macOS](#ios-and-macos): installed-app cookies, ITP, Safari quirks
- [Testing](#testing): where test helpers live, running one test file
  - [Test helpers for any screen](#test-helpers-for-any-screen): `renderApp`, `syncServer`,
    `network`, `fakePushDevice`, `upgradeStoreFrom`, `fakeTime`, `swipe`, the nav bar, sheets,
    `updatingApp`
  - [Test helpers by feature](#test-helpers-by-feature): rows to seed and what a screen shows:
    Lists, Home, Links, Lessons, Ideas, Recipes, Settings, Medical cards, Goals, covers
  - [The whole app against fake servers](#the-whole-app-against-fake-servers): MSW, what the fake
    sync server does, `fake-indexeddb`, `FakeEventSource`, mocks every test needs, fixtures
  - [Lists tests and store upgrades](#lists-tests-and-store-upgrades): the List test files,
    store-upgrade tests, `change(…, 'hidden')`
  - [Clock, time zone and flaky tests](#clock-time-zone-and-flaky-tests): `test:next-year`,
    `vi.useFakeTimers`, async lint rules, `scripts/repeat-test.sh`, a deep link's first render
  - [Queries and what jsdom can't do](#queries-and-what-jsdom-cant-do): roles and texts, copying,
    layout, right-click, long press, swipes, the update flow in a real browser
- [Screenshots](#screenshots): `scripts/screenshot.sh` and the routes in `screens.mjs`

## Stack

React 19, TypeScript 6 (`strict`, `noUncheckedIndexedAccess`), Vite 8, `vite-plugin-pwa` 2
(Workbox), React Router 8 (import from `react-router`; `RouterProvider` from `react-router/dom`),
i18next 27 + react-i18next, Tailwind CSS 4 (`@tailwindcss/vite`), Radix primitives
(`@radix-ui/react-popover`, `-dialog`, `-context-menu`, only inside `shared/ui`), `lucide-react`
(only inside `shared/ui/Icon.tsx`), Vitest 5 + Testing Library + MSW 3 + `fake-indexeddb`, Dexie 4
(local store), ESLint 10 flat config, Prettier 3. Prettier formats code only: the root
`.prettierrc.json` makes it skip every `*.md`, wherever it runs from, since it strips the indent of
a `code` span that wraps and re-pads tables. Node 22 or newer.

Scripts (`web/package.json`): `dev`, `build` (does not typecheck), `typecheck` (`tsc --noEmit`),
`lint` (`--max-warnings 0`), `format` / `format:check`, `test` (`vitest run`), `test:next-year` (the
clock a year ahead, see Testing). CI job `web` runs `npm ci`, `format:check`, `lint`, `typecheck`,
`test`, `test:next-year`, `build`. `scripts/check.sh` runs all but `test:next-year`, cheapest first:
`format` (writing in place), `lint`, `typecheck` before the backend build, `test`, `build` and
`scripts/update-flow-test.sh` (see Testing) after; and finds Node 22 by itself, including Homebrew's
keg-only `node@22` in `/opt/homebrew/opt/node@22/bin`. Run one script or test file the same way with
`scripts/with-toolchain.sh`, from `web/`: `../scripts/with-toolchain.sh npm run typecheck`,
`../scripts/with-toolchain.sh npx vitest run src/features/lists`.

Local development: `scripts/dev.sh` starts the dev PostgreSQL, the backend and Vite and prints the
URLs (header of that script). Vite proxies `/api` to `BACKEND_URL` (default
`http://localhost:8080`). Query that database with `scripts/db.sh "<sql>"`.

## Folders and import rules

```
web/src/
  main.tsx              createBrowserRouter(routes) inside <AppProviders>; imports shared/ui/theme.css
  app/                  what joins the features: the routes, the providers, the screens
                        for an unknown address and for a screen that threw
  features/
    auth/               session, guard, setup (bootstrap), login, logout, Invite acceptance, password
                        reset, «Пол» (GrammaticalGender), the login on to an Assistant's authorization
    assistants/         the consent screen, Settings «Ассистенты» and the log of their actions
    home/               Home: its blocks and Modules, and the screen «Главный экран» that arranges them
    lists/              Lists, Items, Categories, Item history, Pins, Mutes, Goal lists
    settings/           the table of contents, «Тема», and the pages made of other features' sections
    members/            the Members: «Взрослые», Invites, the Member's own profile and password
    children/           the Children: their cards on Home, the Child page, their settings
    notifications/      Settings «Уведомления», this device's push, the Announcement list
    child-fields/       the Child fields and a Child's values
    medical/            Medical cards: Illnesses, Conditions, Medicines, Documents
    goals/              Goals, Habits, Life areas, Monthly reviews, the Goals switch
    ideas/              Ideas and their Discussion
    lessons/            Lessons «Занятия»: the Courses, their schedules, the Lessons and
                        their count
    links/              Links «Ссылки»: the Folders, the Links in them, the search
    recipes/            Recipes: the two tabs, a Recipe, its form, search and filters, covers
  shared/
    api/                API client, error-code mapping, form error helpers
    i18n/               i18next set-up, typed keys, the texts
    load/               anything fetched once: load / failed / retry
    browser/            whole-page loads: leaving the app, reloading it (mocked in tests)
    codes/              a stored or synced string narrowed to a known code
    cases/              rule cases the server's tests run too: comparing Ingredient names, what
                        goes on a Shopping list, finding a Recipe
    deviceStorage/      a value kept on this device or in this window, blocked storage falling back to
                        the caller's default
    sync/               local store (Dexie), sync engine, reading and writing synced rows
    push/               this device and push: its permission and subscription
    pwa/                taking a new version (see PWA, Updates)
    files/              files kept on the device (Cache Storage): opened Documents, covers, posts' pictures,
                        videos in pieces; the largest file an upload takes
    palette/            Child color palette and Avatar set, read by the backend too
    text/               a typed text as saved (`trimmedOrNone`), its length as the server counts it
                        (`isTooLong`), a large first letter (`capitalized`)
    dates/              days written YYYY-MM-DD: parsing, comparing, counting from one (`addDays`,
                        `addYears`), their weekday (`weekdayOf`), showing them
    numbers/            numbers with a decimal comma: parsing, showing them; sums of money
    retry/              trying again later, with backoff
    links/              http(s) links in what the Member typed
    clock/              now, a new value at midnight and on return to the foreground
    ingredientNames.ts  the rule for comparing Ingredient names
    ui/                 the only place that draws (U1; docs/design.md): tokens, the kit's components,
                        auto-save hooks
  serviceWorker/        the service worker, its own bundle (see PWA); fixtures/ is the push payload
                        contract's examples, shared with the backend's tests
  test/                 shared test helpers (see Testing)
```

What a folder of `features/` or `shared/` exports is in its `index.ts`.

- Each feature's public surface is its `index.ts`. Other code imports a feature only as
  `@/features/<name>`, never `@/features/<name>/<file>`.
- Direction is `shared → features → app`: `shared` imports neither features nor `app`; a feature
  never imports `app`. `serviceWorker` imports only `shared` (no React screens in the worker).
- Leaving your own folder (a layer, or one feature) uses the `@/` alias (`@/shared/...`,
  `@/features/<name>`, `@/app/...`). A relative `../` may not climb out of it.
- All of this is enforced by `no-restricted-imports` blocks generated per file depth in
  `web/eslint.config.js` (`layerBlocks`). Tests and `src/test/**` are exempt.
- Screens are built only from `shared/ui` (CODING_STANDARDS U1, ADR-0008). The UI libraries
  (`@dnd-kit/*`, `lucide-react`, `@radix-ui/*`) are imported only in `shared/ui`; the same blocks
  forbid them in `features/**`. A separate block, `u1/features-only-shared-ui`
  (`no-restricted-syntax`, `src/features/**/*.{ts,tsx}`, tests exempt), forbids raw `button`,
  `input`, `select`, `textarea`, `form`, `a` elements and `className` / `style` props there. A look
  the kit lacks is added to `shared/ui` first, with its section in `design.md`.
- A feature keeps its components, hooks and API calls together; `*Api.ts` files hold the REST
  calls. Synced data goes through the feature's hook only ("Data access"); online-only screens
  (auth, Invites, Member account changes, S4) may call their own feature's `*Api.ts` directly.

## Routing and the auth guard

`web/src/app/routes.tsx`: every route is a child of the layout route `AuthGuard`
(`features/auth/AuthGuard.tsx`), which sits inside the layout route `AppShell` (`@/shared/ui`), the
frame around every screen.

| Path                     | Screen              | Reachable                      |
| ------------------------ | ------------------- | ------------------------------ |
| `/setup`                 | `SetupPage`         | only while `bootstrapRequired` |
| `/login`                 | `LoginPage`         | logged out                     |
| `/invite/:token`         | `InvitePage`        | always (public)                |
| `/reset-password/:token` | `ResetPasswordPage` | always (public)                |
| `/oauth/consent`         | `ConsentPage` (an Assistant's consent screen) | logged in |
| `/`                      | `HomePage`          | logged in                      |
| `/lists`                 | `ListsPage`         | logged in                      |
| `/lists/:id`             | `ListPage`          | logged in                      |
| `/lists/:id/settings`    | `ListSettingsPage`  | logged in                      |
| `/lists/:id/categories`  | `CategoriesPage`    | logged in                      |
| `/lists/:id/items/:itemId` | `ItemPage`        | logged in                      |
| `/lists/:id/done-earlier` | `DoneEarlierPage`  | logged in                      |
| `/settings`              | `SettingsPage` (the table of contents) | logged in   |
| `/settings/profile`      | `ProfilePage`       | logged in                      |
| `/settings/password`     | `PasswordPage`      | logged in                      |
| `/settings/notifications` | `NotificationsPage` | logged in                     |
| `/settings/assistants`   | `AssistantsPage`    | logged in                      |
| `/settings/assistants/actions` | `AssistantActionsPage` (the Assistant actions log) | logged in |
| `/settings/family`       | `FamilyPage` («Взрослые и дети») | logged in         |
| `/settings/family/fields` | `ChildFieldsPage` («Поля профиля») | logged in        |
| `/settings/children/:id` | `ChildSettingsPage` | logged in                      |
| `/settings/medicines`    | `MedicinesPage`     | logged in                      |
| `/settings/modules`      | `HomeChoicesPage` («Главный экран») | logged in      |
| `/children/:id`          | `ChildPage`         | logged in                      |
| `/medical`               | `MedicalCardPage` (the Member's own) | logged in     |
| `/children/:id/medical`  | `MedicalCardPage` (the Child's) | logged in          |
| `/medical/illnesses/:illnessId` | `IllnessPage` | logged in                    |
| `/children/:id/medical/illnesses/:illnessId` | `IllnessPage` | logged in       |
| `/medical/documents`, `/children/:id/medical/documents` | `DocumentsPage` | logged in |
| `/medical/documents/:documentId`, `/children/:id/medical/documents/:documentId` | `DocumentPage` (the file full screen) | logged in |
| `/goals`                 | `GoalsHubPage` (offers to turn Goals on while the switch is off) | logged in |
| `/goals/areas`           | `LifeAreasPage` (goes to Home while the Goals switch is off) | logged in |
| `/goals/habits`          | `HabitsPage` (goes to Home while the Goals switch is off) | logged in |
| `/goals/reviews`         | `ReviewsArchivePage` «Итоги» (to Home while the switch is off) | logged in |
| `/goals/reviews/:month`  | `MonthlyReviewPage` (to Home while the switch is off; a path that is no `YYYY-MM` goes to the hub) | logged in |
| `/goals/:goalId`         | `GoalPage` (to Home while the switch is off; an unknown Goal says «Такой цели нет») | logged in |
| `/ideas`                 | `IdeasPage` «Идеи» | logged in |
| `/ideas/:ideaId`         | `IdeaPage` (an unknown Idea says «Такой идеи нет») | logged in |
| `/lessons`               | `LessonsPage` «Занятия» | logged in |
| `/lessons/finished`      | `FinishedCoursesPage` «Завершённые» | logged in |
| `/lessons/:courseId`     | `CoursePage` (an unknown Course says «Такого занятия нет») | logged in |
| `/links`                 | `LinksPage` «Ссылки» (`?q=`: the search) | logged in |
| `/links/folders/:folderId` | `FolderPage` (an unknown Folder says so) | logged in |
| `/links/folders/:folderId/settings` | `FolderSettingsPage` «Настройки папки» | logged in |
| `/links/:linkId`         | `LinkPage` (an unknown Link says so) | logged in |
| `/links/:linkId/read`    | `LinkReadingPage` (an unknown Link, or one without a Kept page, says so) | logged in |
| `/recipes`               | `RecipesPage` «Рецепты» | logged in |
| `/recipes/:recipeId`     | `RecipePage` (an unknown Recipe says «Такого рецепта нет») | logged in |
| `/recipes/:recipeId/edit` | `RecipeEditPage` (as `RecipePage`) | logged in |
| `/whats-new`             | `AnnouncementListPage` «Что нового» (the Announcement list; back to «Семья») | logged in |
| `*` (any other address)  | `UnknownAddressPage` (updates the app, or «Такой страницы нет») | logged in |

**An unknown address** (`app/UnknownAddressPage`, #232) may be a screen of a newer version: a push
opens it, and the phone still runs the old one. So the screen says «Обновляем приложение…» and
takes a new version at once (`takeUpdate`, [PWA](#pwa) "Updates"), which reloads the page at the
same address. No new version, or a check that can't run: «Такой страницы нет» with «На главную».
Not there in 15 seconds: «Не удалось обновить» with «Попробовать ещё раз». `*` matches every
address, so a check that a path is a screen has to leave it out (`announcementRoutes.test.ts`).

**A screen that throws** shows `app/ScreenErrorPage`, the `errorElement` of the `AuthGuard` route:
«Что-то пошло не так» with «Обновить» (reloads the page) and «На главную». It never reloads by
itself.

**«Списки»** (`LISTS_PATH`, #213, a valid Announcement `url`) is a Module, opened from its tile on
Home and going back there; the app has no tab bar. It shows the Lists of one List kind, chosen
with the segments «Покупки» / «TODO» / «Желания» (the kind texts) and kept on the device in
`localStorage` (`family-app.lists-kind`, `listsKindChoice`; «Покупки» the first time). The segments
are tabs, swiped between on touch (`SegmentedControl` `tabs`, #324). It shows one group by
name, Shared and Private lists together, each List icon with its Visibility badge (a lock or two
people, `ListLinkRow` `showVisibility`, as in «Закреплённые»; the row's name says «Личный» / «Общий»
for VoiceOver); «Списков пока нет» for a kind with none; no Child lists or Goal lists. «+» in the
nav bar opens the new List sheet for the chosen kind. **Back from a List** (`useListBack`): a row of
Home's «Закреплённые» or «Сегодня» (an Item's) puts `OPENED_FROM_HOME` in the history state, and the
List screen then goes back to «Семья», a Child list's too (#214); without it (opened from «Списки»,
a push message, a typed URL) it goes back to «Списки». A List's screens (the List, its settings and
«Категории», an Item, «Выполненные ранее») sit under one layout route, `ListScreens`, a
`LinkStateScope` (design.md "Link") of the origin (`useListOrigin`) that `covers` `/lists/…`: every
link and back button among them passes it on, so the List still goes back to «Семья» after an inner
screen, and a new link can't forget it; a link leaving them (to Home, «Списки», a Child or Goal
page) takes nothing along.
A Child list not opened from Home keeps going back to its Child page, a Goal list's screen is its
Goal page (which goes back to «Семья» when opened from «Закреплённые», through the same
`useOpenedFromHomeBack` as `useListBack`, and to the Goals hub otherwise), and List settings goes
back to its List. Deleting a List goes where its back goes (`useListBack`).

The guard calls `GET /api/auth/session` once at start (and again only on «retry» after a failure,
or after an offline cold start, below;
meanwhile a `StatusScreen` shows «Загрузка…», or the failure with «Повторить»), then:

1. `bootstrapRequired` and not on `/setup` → `/setup`. Not required and on `/setup` → `/`.
2. No Member, not on `/login`, path not public (`isPublic()`: `/reset-password/…`, `/invite/…`) →
   `/login` with `state.from` = path + search + hash.
3. Member present and on `/login` → back to `state.from` (only same-app paths, never `/login`
   itself), else `/`. With `?continue=oauth` (the OAuth server sent a logged-out browser to log in,
   spec #167) it shows `OAuthContinue` instead: it asks `GET /api/assistants/oauth-continue` for
   the saved authorization request and loads it as a whole page (`leavePage`), only when the URL
   is on this origin; nothing saved, or another origin, → `/`.

**Consent screen** (`features/assistants/ConsentPage`, spec #167 "UI and Copy"). The OAuth server
redirects here with `client_id`, `scope` and `state`. The screen asks `GET
/api/assistants/clients/{clientId}` for the client's Assistant, whether it is loopback and the other
Members' names, then shows «Подключить <Assistant>?», «Вы вошли как <name> · запрос от claude.ai»
(chatgpt.com; for loopback «…запрос от программы на этом компьютере (Claude Code)» or «(Codex)»),
the body, and «Разрешить» / «Отмена». When the request's `scope` has `medical` (#178), a
`GroupedSection` «Медкарты» follows the body with the `SwitchRow` «Чтение», off by default, and the
footer «Ваша медкарта и медкарты детей, с документами. Медкарту другого взрослого <Assistant> не
увидит.» (always: no Member is named, as a name in Latin script can't be declined). When it also has
`medical_write` (#179), the group has a second `SwitchRow` «Запись», off by default and `disabled`
while «Чтение» is off (turning «Чтение» off turns «Запись» off too), with the footer «Приёмы,
температура, заметки, болезни, наблюдения и документы. Импорт можно отменить в течение 7 дней,
остальное <Assistant> не удаляет.». Both buttons post the form to `/oauth2/authorize` as a whole
page (`postPage`): «Разрешить» with the requested scopes, `medical` only with «Чтение» on,
`medical_write` only with both on, «Отмена» with none, which the OAuth server answers to the
Assistant as `access_denied`. Missing parameters or an unknown client: «Запрос на подключение не
найден…», no buttons; no connection: the failure with «Повторить». It is a logged-in route, so a
logged-out Member logs in and comes back to it.

**Offline cold start** (`sessionAtStart`): when the session request fails because the server
can't be reached (`network.unavailable`), there is no pending logout and the local store has an
owner, the guard starts as that Member from the copy kept on the device (`ownerCopy()`, saved by
`saveOwnerCopy(member)` whenever the server confirms the session or the Member changes; it is
wiped with the store) instead of showing the start-up error. Screens work from the local store,
writes go to the Outbox, and the offline indicator shows as usual. Such a session is marked
`fromDevice`: the engine does not start, and the guard asks for the session again on the browser's
`online` event, any API answer, the foreground, and with backoff (1 s doubling to 30 s) until the
server answers. The answer replaces the session and the rules above apply: the same Member starts
the engine (the answer has issued the CSRF cookie before any push), no Member → `/login` with the
store and Outbox kept for the same Member, `bootstrapRequired` → `/setup`. The device copy carries
the session's Member (with email) because the pulled `member` rows carry only id, display name and
Grammatical gender. With a pending logout or an ownerless store the start-up error shows as before.

It provides `SessionContext`; screens read it with `useSession()` (`@/features/auth`):
`session` (`{bootstrapRequired, member}`), `loggedIn(member)`, `memberChanged(member)`,
`loggedOut()`. Screens report what happened and let the guard redirect: `LoginPage` calls
`loggedIn()` and does not navigate itself. `ResetPasswordPage` and `InvitePage` navigate to `/`
after `loggedIn()`. `/setup` and `/invite/:token` share `RegistrationForm`.

**Pending logout** (`features/auth/logoutApi.ts`): logging out while the server can't be reached
logs the device out at once and sets a flag in `localStorage` (`family-app.logout-pending`).
While it is set the guard treats the session as having no Member, whatever the server answers (the
cookie may still be valid there), so sync never starts. The guard sends `POST /api/auth/logout`
at start, whenever the server becomes reachable and on the browser's `online` event, and clears
the flag on `204` or `auth.required`. Every way of logging in (`authApi.ts`: bootstrap, login,
Invite, password reset) goes through `loggingIn()`: it sends a pending logout first, holds it off
while the login request is under way (the login's answer makes the server reachable, which would
otherwise send it with the new session's cookie), and clears the flag once logged in.

The four auth screens are `CenteredPage`s (app icon, large title, no nav bar): one
`GroupedSection` of `InputRow`s (registration adds «Пол» as a `SegmentedControl`) inside a
`Form`, field and form errors in the group footer, and the full-width primary `Button`. The
Invite and reset screens go through `LinkScreen`, which shows the link check
(«Проверяем ссылку…»), a broken link («Ко входу») or an unreachable server («Повторить») as an
`EmptyState` in the same layout, and the form once the link works.

A new public screen needs a branch in `isPublic()`. Server deep links work because the backend
returns `index.html` for any non-API path ([`backend.md`](backend.md#webapp)).

## API client and errors

`@/shared/api` (`web/src/shared/api/`):

- `api.get/post/put/patch/delete<T>(path, body?)`: `fetch` with `credentials: 'same-origin'`, JSON
  in and out, `204` → `undefined`. Every non-GET sends the `XSRF-TOKEN` cookie's value as
  `X-XSRF-TOKEN`. `api.postForm<T>(path, formData)` sends `multipart/form-data` (a Document
  or cover upload), JSON back; `api.file(path)` answers the whole successful `Response` (`Accept:
  */*`), to read as a `Blob` or keep in Cache Storage. Both fail the same way.
- Every failure rejects with `ApiError` (`status`, `code`, `params`, `fieldErrors`).
  `asApiError(error)` turns whatever a `catch` got into an `ApiError` (`unknown`, status 0, when it
  isn't one already); use it instead of writing the check again. A fetch that
  throws (offline, server unreachable) becomes `ApiError(0, 'network.unavailable')`
  (`NETWORK_UNAVAILABLE`). A non-JSON error body becomes code `unknown`.
- Every request reports whether it reached the server (`serverReachable.ts`): one that throws
  marks the server unreachable, the next one that gets any HTTP answer (even an error status)
  marks it reachable. `useServerReachable()` reads that; the offline indicator is its only user.
  `navigator.onLine` is not used (unreliable on iOS, and says nothing about our server).
- `errorMessageKey(code)` maps an API code to an i18n key through `ERROR_KEYS` in
  `errorMessages.ts`; anything unmapped → `errors.generic` (I3). Add a line there for every new
  code the user may see. Never render `error.code`. A hook may throw an `ApiError` of a server
  code itself, to refuse a change before the Outbox (`useMedicines`: `medicine.duplicate`).
- `errorMessage(apiError)` returns `{key, values}` for `t(key, values)`; it fills params, e.g.
  minutes to wait for `auth.too_many_attempts` (plural keys `_one/_few/_many/_other`), or
  `errors.authTooManyAttemptsNoWait`.
- `fieldErrorMessageKey(code)` maps field codes inside `validation.failed`
  (`FIELD_ERROR_KEYS`, fallback `errors.field.invalid`). `fieldMessageKey(code, isChoice)` reads
  `required` on a radio choice as `errors.field.choiceRequired`.
- `failureMessages(error, fields, choiceFields)` splits a failed save into per-field messages for
  the form's own fields, or one form-level `ErrorMessage` when none applies.

## Local store and sync

`@/shared/sync` (`web/src/shared/sync/`; semantics in [`sync.md`](sync.md#client)) is the only
code that touches IndexedDB or the sync API:

- `localStore.ts`: the Dexie database `family-app`: a table per entry of `SYNCED_TABLES` (`member`,
  `child`, `child_field`, `child_field_value`, `list`, `item`, `category`, `item_history`, `mute`,
  `illness`, `illness_event`, `medicine`, `document`, `goals_profile`, `life_area`, `area_rating`,
  `goal`; `child_field` and `list` came with store version 2, `item`, indexed by `listId`, with
  version 3, `category`, indexed by `listId`, with version 4, `item_history`, indexed by `listId`,
  with version 5; version 6 indexes `list` by `childId`, for Child lists; `child_field_value`,
  indexed by `childId` and `childFieldId`, came with version 7; `mute`, indexed by `listId`, with
  version 8; the Medical card tables with version 9: `illness`, indexed by `childId`,
  `illness_event`, indexed by `illnessId`, `medicine`, and `document`, indexed by `childId` and
  `illnessEventId`; `goals_profile`, the Member's Goals switch, with version 10; `life_area`, the
  Member's Life areas, with version 11; `area_rating`, indexed by `lifeAreaId` (a dependent table of
  its Life area), with version 12; `goal`, the Member's Goals, with version 13: not a dependent
  table of its Life area, whose deletion only clears the Goal's `lifeAreaId` on the server; version
  14 indexes `list` by `goalId`, for Goal lists (#158), a dependent table of the Goal; version 15
  adds `habit`, the Member's Habits, not a dependent table of their Life area (as Goals), and
  `check_in`, indexed by `habitId`, a dependent table of its Habit, #160; version 16 adds
  `monthly_review`, the Member's Monthly reviews, #162; version 17 adds `idea`, every Member's
  Ideas, #191; version 18 adds `idea_comment`, indexed by `ideaId`, a dependent table of its Idea,
  #192; version 19 adds `pin`, the Member's Pins, indexed by `listId` but not a dependent table of
  its List, #214; version 20 adds `module_choice`, the Member's Module choices, #234; version 21
  adds `recipe`, the Family's Recipes, #252; version 22 adds `usually_at_home`, #255; version 23
  adds `item_recipe`, the Items' links to Recipes, indexed by `itemId`, a dependent table of its
  Item, #256; version 24 adds `folder`, `link`, indexed by `folderId`, a dependent table of its
  Folder, `folder_pin`, not one, and `last_folder`, #262; version 25 adds `folder_mute`, indexed by
  `folderId`, a dependent table of its Folder, #264; version 26 adds `course`, indexed by `childId`,
  a dependent table of its Child, and `course_schedule`, indexed by `courseId`, one of its Course,
  #332; version 27 adds `course_payment`, indexed by `courseId`, one of its Course too, #334;
  version 28 adds `lesson_change`, the same, #335; version 29 adds `course_break`, the same, #337;
  version 30 adds `kept_page`, indexed by `linkId`, a dependent table of its Link, #308). A row of
  `KEPT_WHEN_DELETED` (`medicine`) stays when deleted, here or on the server, marked `deleted: true`
  (sync.md, Client). A row holds the fields the pull sent and `version`, the Version it was pulled
  with (none on a row created here until the pull brings it back). Also there: `outbox` (`++seq`)
  and `meta` (the stored Version, the owner: the Member whose data it holds, and the owner copy the
  app starts from offline). Internal to the folder, except `claimLocalStore(memberId)` (below) and
  `saveOwnerCopy(owner)` / `ownerCopy()` (see "Offline cold start" above). `wipeLocalStore()` clears
  every table Dexie knows (`localStore.tables`), so a table added later is wiped without changes
  there.
- `nameBasedId.ts`: `nameBasedId(namespace, name)`, the UUID v5 of `name` in a namespace UUID
  (synchronous SHA-1, no Web Crypto), the id of a row that exists once per something on every
  device (sync.md "Client UUIDs"; tested against Python's `uuid.uuid5` over the case file
  `goals/cases/nameBasedId.json` in `goalsRows.test.ts`, which the server's `GoalRowIds` runs too).
- `engine.ts`: `startSync()` / `stopSync()` / `requestSync()`, `onSessionEnded(listener)`,
  `onPulled(listener)` (after each pull; internal to the folder). `onServer(request)` is for what
  only the server can do, a file or an errand: the Outbox first, the request, then a sync.
  `AuthGuard` first calls `claimLocalStore(memberId)` (keeps the store when it is that Member's or
  nobody's, wipes it when it is another Member's), shows «Загрузка…» until it is done, then starts
  the engine while the Member is logged in and the server has confirmed the session (keyed on the
  Member id; not while started offline from the device) and stops it otherwise. When a push or pull
  gets a `401` the engine stops and `onSessionEnded` listeners are told: `AuthGuard` then sets the
  session's Member to none, so `/login` shows with `state.from` = where the Member was, store and
  Outbox kept; logging in as the same Member goes back there and resumes. A stopped engine sends
  nothing more: a run in progress checks before each push and pull request that its start is still
  the current one (#153).
- Logout (`useLogout()` in `features/auth`, used by `LogoutSection`): `dropDeferredDelete()` first
  (a List whose delete can still be undone stays, `deferredDelete.ts`), then `flushOutbox()` sends
  the whole Outbox now (pausing the engine meanwhile; it resumes afterwards, except after a `401`)
  and rejects with the `ApiError` when it can't. Any failure, an unreachable server or a `401` (the
  session already gone), opens the unsent-changes warning; «Выйти» there goes on without them.
  After the server's logout (`auth.required` counts as logged out), or when the logout itself
  can't reach the server (then a pending logout, see the auth guard), `stopSyncAndWipe()` stops
  the engine and wipes the store: an explicit logout always wipes, owner copy included; then
  `clearKeptFiles()` (`@/shared/files`) deletes the opened Document files, the covers, the pictures
  of Kept pages and the Device copies; `onKeptFilesCleared` tells who is still fetching some.
- `liveUpdates.ts`: `openLiveUpdates(onNewerVersion)`, opened by `startSync` and closed by
  `stopSync`. One `EventSource` on `/api/sync/events`; a `changed` event whose Version is above
  the stored one calls `requestSync()`, any other causes no pull. When the browser gives up on the
  stream (`readyState` `CLOSED` after an error: an error answer such as `401` or `502`), it is
  reopened with backoff (1 s doubling to 30 s), and at once on `online`, on the server becoming
  reachable, or on the app returning to the foreground. Internal to the folder.
- `deferredDelete.ts` (#287): a delete the Member can undo for 7 seconds. The server's delete is
  final, so `deferDelete({table, id, name})` writes nothing, not even locally: it only holds the row
  in memory, one at a time (a second one finishes the first at once). `finishDelete()` (the time is
  up, or ⓧ) is the `deleteRow`; `undoDelete()` and `dropDeferredDelete()` (logout, or the message's
  component unmounting, as on a session's end) forget it, so the row stays. The time goes by the
  clock: on return to the foreground it is checked again, since a phone stops timers in the
  background. `useDeferredDelete()` is the one waiting; `useDeferredDeleteIds()` the ids a table's
  data hook leaves out: the waiting one, and one just deleted until the next pull, so no screen
  shows its old copy for a moment (after a rejection that pull brings the row back; when the delete
  can't be written on the device, the row is back at once). An update's own reload waits until the
  delete is undone, forgotten or in the Outbox (`holdUpdate`, [PWA](#pwa)). Deleting dismisses «Не
  удалось сохранить» like any change; finishing it later doesn't (`deleteRow`'s `madeEarlier`), and
  writes nothing when the row has gone meanwhile (deleted on another device or in another tab).
- `rows.ts`, what features use:
  - `usePulled()`: whether the store has had a pull (stored Version above 0), live, `undefined`
    until the first read: tells "not arrived yet" from "not there" (the Goals switch);
  - `useTablePulled(table)`: the same for one table: also `false` just after an update of the app
    adds it, until the full pull (the screen «Главный экран», #234);
  - `useRows(table, ifUnreadable?)`: every local row, live (Dexie `liveQuery`), `undefined` until
    the first read; unordered, untyped (`Row`): the feature sorts and casts (`as Child[]`);
    `ifUnreadable` is given when the first read fails, for a screen that can do without these rows
    (else they stay `undefined`);
  - `useRowsWith(table, key, value)`: the same, only the rows whose `key`, an index of the table, is
    `value`: for rows too large to read them all for one (a Link's Kept page, #308);
  - `useSyncedRows(table, inOrder)` → `{load, save(id, fields), remove(id)}`: a feature's whole
    table on the local store; `load` is a `LocalLoad` (`loading` until the first read, then
    `ready` with the rows sorted by `inOrder`; it never fails); `save` is `upsertRow`, `remove`
    `deleteRow`. `useChildren`, `useChildFields` and `useLists` are built on it;
  - `upsertRow(table, id, fields, local?, records?)`: create (all required fields) or set the given
    fields, of which only those that differ from the local row are written and sent (read in the
    same transaction; nothing differs, nothing written), so a screen passes just the changed field
    and a change the other Member made meanwhile stays; `local` fields go only into the local row
    and the Outbox entry, never to the server, until the server's copy replaces them (an Item's
    `doneHereAt`); `records` (`{table, fields}`) is what the server will record by itself with it in
    the Member's one row of another table (`ONE_ROW_TABLES`: `last_folder`), written to that local
    row, never sent, and again after a pull while the operation is pending; `upsertRows(writes)`:
    several upserts (each a `RowWrite`, with its own `local` fields) in one transaction, so their
    Outbox operations go together and in order (a new Illness, then its first event; a new Goal,
    then its Goal list); `writeRows(writes)`: the same with deletes among them (a `RowDelete`,
    `{table, id, delete: true}`, with `fields` the server asks about it (a schedule version's
    `changedOn`): a Habit's delete, then the unit of each Goal it turns into a Number
    one), or a `RowForget` (`{table, id, hereOnly: true}`: the row goes from this device and nothing
    is sent, as the server does the same or sends it again); `deleteRow(table, id, {records?})`,
    whose `records` name another row by its `id` (a Kept page's delete clears its Link's summary,
    #315). Both write the row and the Outbox in one transaction and resolve at once, online or not;
  - `setMarked(table, marks, fields, value)`: a Member's mark of something (a Pin, a Mute) on or
    off: adds a row unless `marks` has one, or deletes them all;
  - `useSaveRejection()` → `{message, dismiss}`: the message about the last operation the server
    rejected (`saveRejection.ts`, I3: `list.not_found`, `list.owner_only`, `list.kind_immutable`,
    `list.wish_shared_only`, `child_field.value_type_immutable`, `sync.read_only`,
    `item.list_not_todo`, `item.due_time_without_due_date`, `item.repeat_without_due_date`,
    `item.assignee_on_private_list`, `item.assignee_not_found`, `list.hide_done_not_todo`,
    `list.keep_bought_not_shopping`, `list.icon_invalid`, `list.icon_color_invalid`,
    `mute.private_list`, `medical.not_found`, `medicine.duplicate`,
    `illness.condition_takes_notes_only`, `idea.not_author`, `idea.not_new`, `idea.title_blank`,
    `idea.too_long`, `idea.decline_needs_reason`, `idea.question_from_author` map to
    `sync.rejected.*`, «Не удалось сохранить: …» with the reason; any other code to
    `sync.saveRejected`, plain «Не удалось сохранить»). It is recorded whatever screen is open and
    cleared by the Member's next change, `dismiss()` or a logout. Its one user is
    `app/SaveRejectedToast`, placed inside `AppShell` in `routes.tsx`, which shows it in a `Toast`
    once, wherever the Member is (not in a screen's footer: the screen that made the change may be
    gone).

**Adding a syncable table** on the client: add the name to `SYNCED_TABLES` and declare it in a new
entry at the end of `STORE_SCHEMA` in `localStore.ts` (one entry per Dexie version; keep the older
entries as they are, never drop `outbox`); the pull fills it, and the feature's hook reads and
writes it with `useSyncedRows` (or `useRows` and `upsertRow` / `deleteRow`). Rows that belong to a
row of another table (an Item to its List, a Child field value to its Child and to its Child field,
a Mute to its List) get an index on the parent's id and a line in `DEPENDENT_TABLES`, so they go
with it. A Pin is indexed by its List but is not in `DEPENDENT_TABLES`: a List the other Member
makes Private leaves as a tombstone while the Member's Pin of it stays, to show again once it is
Shared again (the server deletes a deleted List's Pins itself). The backend side is in
[`backend.md`](backend.md#adding-a-syncable-table).

If the feature writes something worked out from missing rows (a default, the first order), it waits
for `useTablePulled(table)` (CODING_STANDARDS S8). Test it with the rows on the server and the pull
held (`syncServer.holdPulls()`), both on a new login and in an app just updated from before the
table (`upgradeStoreFrom`): `home/moduleChoices.test.tsx` "waits for the first pull".

## Data access

`useMedicalCard(person)` and `useDocuments(person)` (`features/medical`) are described under
[Medical cards](#medical-cards).

Each synced data feature has one hook that is its only data access (Documents, read for several
screens, split it by use: `useDocuments`, `useDocumentCount` and `useEventDocuments`). Components
never call `api`, Dexie or `@/shared/sync`'s writers directly; ESLint enforces it
(`data-access/components-use-hooks` in `web/eslint.config.js`: no sync writers, `@/shared/sync/*`
internals or Dexie in a `.tsx`). Online-only screens (S4) call their feature's `*Api.ts` directly.

`crypto.randomUUID()` needs a secure context: HTTPS, or `localhost` in development.

### Children and Child field hooks

- `useChildren()` → `{load, save(id, fields), remove(id)}` (`useSyncedRows('child', …)`): `load`
  is `loading` until the first local read, then `ready` with the Children in order (birthday, then
  name by `compareNames` of `@/shared/text`, the Russian order, then id); it never fails.
  `useChild(id)` is the same with `child` picked out (`undefined` while loading, and for an unknown
  or deleted Child), for the screens about one Child. `save` resolves at once, offline too:
  the «Новый ребёнок» sheet passes every field, the Child screen only the field that changed, and
  only fields that differ from the local row are sent, so a change the other Member made meanwhile
  stays. `newChildId()` uses `crypto.randomUUID()`; the sheet gets its id once when it opens.
- `useChildFields()` → `{load, add(id, name, valueType), rename(field, name), move(field, to),
  remove(field)}` on the local store and the Outbox (`useSyncedRows`), like `useChildren()`: every
  write resolves at once, offline too, and sends only what it changes (`rename` the name, `move` the
  position, `add` all three fields). `newChildFieldId()` makes the id once when the «Новое поле»
  sheet opens. `move` takes the field's index after the move; `positionAfterMove(positions, from,
  to)` (`@/shared/ui`, shared with Categories and Conditions) gives it the midpoint between its new
  neighbours, or one past either end, so a reorder is a single-record change. A new field goes one
  past the last. Ordering is `position`, then id.
- `useChildFieldValues(childId)` → `{values, save(field, value)}` (#91; `child-fields`): the
  Child's values on the local store (`useRows('child_field_value')`). `values` is a `Map` from
  Child field id to the value of the **latest** entry of the timeline (ADR-0007), `undefined`
  until the first local read; a field with no entry is absent. Latest is the highest `version`
  (the Version the pull sent the row with, so server arrival, never `recordedAt`); an entry saved
  here and not pulled back yet has none and is later than every pulled one, the last saved first
  among them (device-only `savedHereAt`, `upsertRow`'s `local`). `save` trims the value and
  appends an entry with a new id (`childId`, `childFieldId`, `value`; `''` clears), resolving with
  the value as saved, offline too; a value equal to the latest one (or empty with no entry) writes
  nothing; a `TEXT` value over 1000 code points rejects with `validation.failed` / `too_long`
  without writing, as the server would.

### Lists and the List menu

- `useLists()` → `{load, save(id, fields)}` (`useSyncedRows('list', …)`), like `useChildren()`, but
  without the List whose delete can still be undone (`deleteList`, below), so whoever shows Lists or
  their Items goes by it, never by the `list` rows; `load` is `ready` with every List the pull
  brought (never the other Member's Private ones: the server filters them), by name with
  `compareNames`, then id. `save` creates (all of `name`, `kind`, `visibility`) or sends only
  the given fields that differ from the current local row (List settings pass only the changed one).
  `ownerId` and `createdAt` are set by the server and absent locally until the pull after the
  create. `newListId()` makes the id once when «Новый список» opens. Used by `ListsSection` (the
  Child page), `PinnedSection` (Home), `ListsPage`, `ListPage` and `ListSettingsPage`. The List
  screen (`ListPage`, `/lists/:id`) has the List's name as its title and only the Items
  (`ItemsSection`, see [Items on the List screen](#items-on-the-list-screen)); its nav bar has a «⋯»
  `NavMenu` («Ещё», #214) with the **List menu** (#286), whose entries, order and rules come from
  one place, `useListMenu(list, leave?)` → `{items, question}`: «Настройки», the Pin entry
  «Закрепить на главной» / «Открепить от главной» (`usePinMenuItem(listId)`, applied at once,
  offline too; left out until the Pins are read) and, only for the Owner (`useOwnsList(list)`: also
  while `ownerId` is still unset), «Удалить» in red. A Goal list gets only the Pin entry (the server
  would let the Owner delete it without its Goal); its Goal page takes it as
  `useGoalListMenuItems(goalId)`. «Удалить» opens `question`, an `ActionSheet` the screen places
  beside its menu: «Удалить „{{name}}“ со всем содержимым?», for a Shared List with «Список пропадёт
  у вас обоих.» after it; then `leave()` is awaited and the List is deleted (`deleteList(list)`),
  offline too. The List screen's `leave` goes where its back goes (`useListBack`), replacing the
  history entry, with `flushSync` (so `RouterProvider` is `react-router/dom`'s): the screen has gone
  before the List does, and never says «Такого списка нет» on the way. `deleteList` is a
  `deferDelete` (`deferredDelete.ts`, see [Local store and sync](#local-store-and-sync)): the List
  and its Items are gone everywhere at once, its address says «Такого списка нет», and
  `DeletedListToast`, placed in `routes.tsx` beside every screen while a Member is logged in, offers
  «Отменить» for 7 seconds (`useDeletedList()`; #287). Every List's row (`ListLinkRow`: «Списки»,
  «Закреплённые», the Child page) has the same menu (`useListMenu(list)` without `leave`: the Member
  stays on the screen), opened by a long press, a right-click or the keyboard (`ListRow`'s `menu`,
  design.md; #288); «Настройки» from «Закреплённые» takes `OPENED_FROM_HOME` along.

### List settings and «Категории»

- «Настройки» in the List menu opens
  `ListSettingsPage` (`/lists/:id/settings`, `listSettingsPath(id)`; the List's origin goes along,
  `ListScreens`), a `Page` «Настройки списка» back to the List (the back button shows its name): a
  `GroupedSection` with the auto-saved «Название», the row «Иконка» (#212: the List's `IconSquare`
  as its value, opening `IconChoice`; each pick is `save(id, {icon})` or `save(id, {iconColor})` at
  once, only the field picked, so the other stays `null` (the kind's) if it was, offline too, by
  either Member) and Visibility «Личный» / «Общий» only for the Owner (`useOwnsList`), and never for
  a Wish list: `hasVisibility(kind)`; the segments are `VISIBILITY_CHOICES`, both in `listTypes.ts`
  and shared with «Новый список»), then on a Shared list (Child lists included; none on a Private
  one) `MuteSection` (#111): a `GroupedSection` with the `SwitchRow` «Без уведомлений» and the
  footer «Не присылать уведомления о новых товарах / задачах / желаниях в этом списке. Напоминания и
  назначенные вам задачи придут.» (the noun by kind, `KIND_TEXTS[kind].muteAbout`). It reads and
  writes through `useMute(listId)` (`useRows('mute')`, `upsertRow` / `deleteRow`), so it switches at
  once, offline too: on creates a Mute (`listId`, a new `crypto.randomUUID()`), off deletes every
  Mute of the List (two devices Muting offline make two). The pull brings only the Member's own
  Mutes. Then on a Shopping list `CategoriesSection`: a `GroupedSection` with a «Категории» row and
  under it the `SwitchRow` «Переносить купленное вниз» (#147), the negation of the List's
  `keepBoughtInPlace` (on when it is `false` or absent), auto-saved with `useAutoSaveChoice()`
  through `useLists().save(id, {keepBoughtInPlace})`, so a flip is one List upsert, offline too; the
  footer reads «Выключите, чтобы купленное оставалось в своей категории — например, в списке
  подарков.» Todo and Wish lists have neither. The «Категории» row opens `CategoriesPage`
  (`/lists/:id/categories`, `listCategoriesPath(id)`, #72): a `Page` «Категории» back to the
  settings, one `GroupedSection` with `edit` whose `SortableList` has the Categories and the Unnamed
  category («Без категории», `muted`, no `confirm`: it can only be moved) in `categoryOrder()`, each
  Category renamed in place (auto-saved, «Категория „…“») and deleted after «Удалить „…“?» with «N
  товар останется / товара останутся / товаров останутся в списке без категории» (open and Done
  Items; no message when empty), and an `AddRow` «Новая категория» that adds at the end. Any Member
  who sees the List may do it all, offline too. The settings have no way to delete the List: that is
  in the List menu. A List that is unknown, or disappears while either screen is open (deleted, or
  made Private by its Owner: the pull's tombstone removes it), shows «Такого списка нет: возможно,
  его удалили.» with the back link to Home (`ListMissing`).

### List icons and «Новый список»

- **List icons** (#211): `listIcon(list)`
  (`lists/listIcon.ts`) gives the picture and colour a List row shows: the List's own `icon` and
  `iconColor` (#212), each its List kind's (`kindIcon(kind)`: Покупки `cart` on `green`, TODO
  `listChecks` on `blue`, Желания `gift` on `pink`; grey `listChecks` with no kind yet) while it is
  `null`, absent, or a code this build doesn't know. The pictures are `ICON_PICTURES`
  (`shared/ui/iconSet.ts`, shared with Folders: 30 codes, each its `Icon` name, the same as the
  backend's `IconSet`; names in `ui.iconPictures`), the colours `ICON_COLORS`; `iconSet.test.ts`
  reads `IconSet.java` and fails when either set differs. `NewListSheet` has a button «Иконка» at
  the right of «Название» (`InputRow` `trailing`) showing the icon the List will have, the kind's
  (grey `listChecks` while no kind is chosen) until the Member picks a picture or colour in
  `IconChoice`; only what was picked goes into the create, as `icon` and/or `iconColor`. Its switch
  «Закрепить на главной» (off; on when opened from Home) also pins the new List (`pinNewList`, after
  the List's own create). `useNewListSheet(save, {childId?, pinned?})` opens it with a new id
  (`open(kind?)`) for `ListsPage` and `ListsSection`; `ListsPage` keeps the `isFamilyList` Lists of
  the kind and splits them with `byVisibility` (`listGroups.ts`). Kind texts (segment, «Новый …»
  sheet title and its «+» on «Списки», the Child page's subtitle, empty state, Items header, «Новый
  товар», «Товар «…»», the Done label and the Done toggle's name) are in `KIND_TEXTS`. **Home**
  shows «Закреплённые» (`PinnedSection`, #214), see
  [Pins and «Закреплённые»](#pins-and-закреплённые).

### Child lists and Goal lists

- **Child lists** (#90): a List row
  may carry `childId` (`null` or absent for an ordinary List). `ListsSection` takes the `childId`:
  it is «Списки» on that Child's page (the routes pass it to `ChildPage` as `lists`): only that
  Child's lists by name, each row with the List's icon, the kind as subtitle and its open Items
  count (always Shared), «Списков пока нет» with none, and «Добавить список» opening `NewListSheet`
  with `childId`: «Вид» is TODO / Желания only (`CHILD_LIST_KINDS`), there is no Visibility, and the
  create carries `visibility: 'SHARED'` and `childId` (offline too). A Child list opens the same
  `ListPage` and `ListSettingsPage`. Goal lists (#158, a List with `goalId`) are left out of
  «Списки» and the Child page (Home shows one only when pinned): they show on their Goal page
  (`GoalListSection`, see Goals), and `ListPage` for one goes to the Goal page (`Navigate replace`).
  `ListPage`, `ItemPage` and `DoneEarlierPage` take `useGoalHome` from the app (`goals.useGoalHome`:
  the Goal page, titled with the Goal's name; lists never imports goals), the back link of a Goal
  list's screens. `useListBack(list, homePath)` is the List screen's back link, and where the List
  screen goes after «Удалить» in the List menu: «Семья» for a List opened from Home, a Child list
  included; otherwise the Child page, titled with the Child's name (`useChild(id)` and `childPath`
  from `features/children`), for a Child list, and «Списки» for any other (see Routing). The
  settings' own back link stays the List. Settings show no Visibility for a Child list (always
  Shared; the server enforces it). A missing List still goes back to Home (the row that knew its
  Child is gone).

### Pins and «Закреплённые»

- Pins (`usePins.ts`, spec #13, #214): `usePinnedListIds()` → the ids of the Lists the Member pinned
  (`useRows('pin')`; the pull brings only the Member's own), `undefined` until read;
  `usePin(listId)` → `{pinned, setPinned}`: on creates a Pin (`listId`, a new
  `crypto.randomUUID()`), off deletes every Pin of the List (two devices pinning offline make two),
  through the Outbox, so it works offline; `usePinMenuItem(listId)` is the List menu's entry
  «Закрепить на главной» / «Открепить от главной» (`useListMenu`, see
  [Lists and the List menu](#lists-and-the-list-menu)), the only one of a Goal's
  Goal list, in the Goal page's «⋯» (`useGoalListMenuItems(goalId)`; the page stands for the List
  screen). **Home «Закреплённые»** (`PinnedSection`, given the Goals switch and `useGoalHome` by
  `HomePage`): the pinned Lists the device has, ordered by kind in `LIST_KINDS` order, then by name
  (`useLists()`'s order), each a `ListLinkRow` (List icon with its Visibility badge,
  `showVisibility`; name; count of open Items) carrying `OPENED_FROM_HOME`; a Goal list's row is
  named after its Goal and opens its Goal page, and is left out while the Goals switch is off; a Pin
  of a List the device doesn't have (made Private by the other Member) is left out, and shows again
  when the List comes back. With none, the hint «Закрепите список через «⋯», чтобы он был здесь»
  under the header. The header's icons (`controls`) are «Новый список», the sheet with «Закрепить на
  главной» on, and «Все списки». Every List of a kind is on «Списки» (`ListsPage`); Home has no
  «Добавить …» rows.

### Categories and Item history

- `useCategories(list)` → `{categories, add(id, name), rename(category, name), move(category |
  undefined, to), remove(category)}` (#70, #72): the List's Categories on the local store, by
  position, ties by id, `undefined` until the first read. `add` puts the new one one past the
  largest position of its Categories and its Unnamed category (`list.unnamedCategoryPosition`, 0
  when absent), so it goes last; `newCategoryId()` makes its id once its title starts being
  typed. `move` takes a Category, or `undefined` for the Unnamed category, to index `to` of the
  Category order and writes only its position (the midpoint between its new neighbours, as
  `useChildFields().move`): the Category's `position`, or the List's `unnamedCategoryPosition`.
  `remove` deletes the Category only; the server moves its Items to the Unnamed category.
  `categoryOrder(list, categories)` is the Categories and the Unnamed category (`undefined`) by
  position (the Unnamed one first on a tie; `list.unnamedCategoryPosition`, 0 when absent);
  `itemsByCategory(list, categories, openItems)` gives each one's open Items in that order (the
  Shopping list screen's sections), in the order given; an Item whose Category isn't on the device
  is in the Unnamed category. `UNNAMED_CATEGORY_KEY` stands for the Unnamed category wherever
  Categories are keyed by id (a React key, a `SortableList` id).
- `useItemHistory(list)` → `{namesStarting(typed), remove(name)}` (#74, #78): autocomplete from
  the List's Item history on the local store (the server writes it). `remove` deletes the name's
  row through the Outbox (`deleteRow`), offline too, with no confirmation: the server revives it
  the next time an Item gets that name. `namesStarting` gives up to 5 names with a word
  (the start of the name, or after a space) that starts with the typed text, both trimmed and
  lower-cased, newest `lastUsedAt` first (fraction padded as for `createdAt`), ties by name. Only a
  Shopping list's screen uses it.

### Items: the useItems hook

- `useItems(list)` → `{itemsInCategories, doneItems, earlierDoneItems, add(text, categoryId?),
  rename(item, text), describe(item, description), move(item, categoryId), setDueDate(item, day |
  null), setDueTime(item, time | null), setRepeat(item, repeat | null), setAssignee(item, memberId |
  null), setDone(item, done), remove(item)}` on the local store, like `useLists()`:
  `itemsInCategories` / `doneItems` are `undefined` until the first local read. `itemsInCategories`
  are the Items shown in their Category (or the open section of a Todo or Wish list): the List's
  open Items in the order added: by the server's `createdAt`, ties by id; an Item not pulled back
  yet has no `createdAt` and goes after them, ordered by its id, which `newItemId()` makes
  time-ordered (UUID v7); an Item ticked back on returns to its place by the same rule. **On a Todo
  list** (#84) the open Items with a Due date come first, soonest on top: by `dueDate`, on one day
  those with a `dueTime` (by time) before those without, then in the order added; the ones without a
  Due date follow in the order added (`dueKey`: the two fields sort as text). Shopping and Wish
  lists keep the order added. `setDueDate` sends only `dueDate` (`YYYY-MM-DD`), or `dueDate: null`
  with `dueTime: null` and `repeat: null` to remove the Due date, its time and its Repeat;
  `setDueTime` only `dueTime` (`HH:MM` or `null`); `setRepeat` (#86) only `repeat` (`DAILY` …
  `YEARLY`, or `null`); `setAssignee` (#85) only `assigneeId` (a Member's id, or `null` for nobody).
  `doneItems` are the Done ones, most recently done first: by the server's `doneAt` (fraction padded
  as for `createdAt`), ties by id; one ticked off on this device and not pulled back yet has no
  `doneAt` and goes on top, the last ticked first, by its device-only `doneHereAt` (a monotonic ms
  time written with `upsertRow`'s `local`, never sent; `setDone` also clears the old `doneById` /
  `doneAt` locally the same way, so an Item ticked back on and off again goes on top). Device and
  server times are never compared: pending ticks are ordered among themselves, server-stamped ones
  by `doneAt`. The Outbox pushes ticks in order, so the server's copy keeps the Item where it was.
  **The Done window** (#88): on a Todo list `doneItems` are only those whose `doneAt` is today or in
  the six calendar days before, by the device clock and time zone (from local midnight six days ago;
  one ticked off here and not pulled back yet has no `doneAt` and counts as done now), and
  `earlierDoneItems` the older ones, in the same order; the day is read on every render, so the
  split follows midnight at the next render. On Shopping and Wish lists `doneItems` are all of them
  and `earlierDoneItems` is empty. **A repeating Item marked Done** (#87, ADR-0009): `setDone` sends
  only `done`, as for any Item; the device never makes the next occurrence. The Item goes to
  «Выполнено» at once (it holds its Repeat until the pull, but a Done row shows no ↻), and the
  server's next occurrence, a new open Item, arrives with the next pull or live update and takes its
  place in the order by its Due date (`features/lists/nextOccurrence.test.tsx`). `add` creates
  (`listId`, `text`, and `categoryId` when added in a Category, `description` when one was typed in
  the add row's «Описание» line, #79; all in one upsert). On a Shopping list `add` first looks among
  the List's Items for one with the same name, both trimmed and lower-cased (#75; an open one first,
  so there are never two open ones): an open one is left as it is, but for `typed: true`,
  always sent, and `add` resolves with it; with none open, the most recently created Done one (as
  `itemsInCategories` orders them) is set open in the add field's Category in one upsert (`done:
  false`, `typed: true`, `categoryId`, `null` for none, and the typed `description` only when one
  was typed; the Outbox sends only what changed), clearing `doneById` / `doneAt` locally like
  `setDone`, and the server touches its Item history. Todo and Wish lists may have two Items with
  one name. `rename` sends only `text`, `describe` only `description` (blank as `null`), `move` only
  `categoryId` (`null` for the Unnamed category), `setDone` only `done` (and `untick: true` for a
  Recipe's Item ticked back on, #256), `remove` deletes; all resolve at once, offline too.

### Items on the List screen

- `ItemsSection` on the List screen: a `GroupedSection` headed «Товары» / «Задачи» / «Желания» with
  edit mode («Изменить») while it has open Items; each Item an `EditableRow` with a `DoneToggle`
  (named «Куплено «Молоко»» / «Выполнено «…»» / «Исполнено «…»») as `leading`, its text renamed in
  place (`useAutoSaveText`, required, named «Товар «Молоко»»), its Description as the row's
  `secondary` line (`useAutoSaveText`, named «Описание «Молоко»», placeholder «Описание»), on a Todo
  list its Due date as the row's `caption`
  ([Todo list rows](#todo-list-rows-and-выполнено)), deleted from edit mode, a swipe or right-click
  after «Удалить „Молоко“?»; then an `AddRow` «Новый товар» / «Новая задача» / «Новое желание»
  (Enter adds and keeps the focus) with `descriptionLabel` «Описание» on every List kind (#79): its
  icon or ↓ opens the one-line Description under the name, and Enter passes both to the same `add`.
  Footer: «Товаров пока нет» (by kind) with no open Items (a rejected new Item leaves the List; «Не
  удалось сохранить» shows app-wide, see `useSaveRejection`). Under it, while there are Done Items,
  a second `GroupedSection` headed «Куплено» / «Выполнено» / «Исполнено» with edit mode: each an
  `EditableRow`, `muted`, with its ticked `DoneToggle` (untick puts it back among the open ones),
  deleted the same ways. A Shopping list's is headed by «Очистить» too (the `GroupedSection`
  `action`; Todo and Wish lists get none): an `ActionSheet` «Очистить 3 товара?»
  (`lists.confirmClearBought`, plural by `count`) / «Очистить» (destructive) / «Отменить», then
  `remove()` for every Done Item shown, so one Item delete each and no list-level operation (spec
  #67, ticket #71). An Item the other Member ticked off that no pull has brought yet isn't shown, so
  it stays.

### Todo list rows and «Выполнено»

- **A todo item's row line** (#84, `itemCaption` → `EditableRow` `caption`): under the
  name and the Description, the Due date in a small grey line, on open and Done rows, also while the
  row is edited: the day as «Сегодня» / «Завтра» / «Вчера», else «15 нояб.», with the year when it
  isn't this one («5 янв. 2027 г.»), and the time after a comma («15 нояб., 15:00»; `dueDates.ts`:
  `dueDateText`, i18n `lists.due.*`; the day is `dayText` from `@/shared/dates`, i18n `dates.*`,
  shared with Settings «Ассистенты»). On an open Item an overdue Due date is red (`tone:
  'destructive'`; `isOverdue`: without a time from the next day's midnight, with a time once the
  clock is past it); a Done Item's is never red. Everything is by the device's clock and time zone,
  read when the row renders, so a row turns red at its next render after the moment passes (as the
  Done window follows midnight). After the Due date comes the Assignee's name (#85): «15 нояб. ·
  Даша» (`lists.assignee.afterDueDate`, a part of its own, never red), or the name alone when there
  is no Due date; the name is the Member's `displayName` from `useFamilyMembers()`, read once per
  section and passed to the rows (`assigneeOf(list, item, members)` in `assignees.ts`, which the
  Item screen uses too). It shows on a Shared list only: on a List just made Private the Items may
  still hold an `assigneeId` until the server's copies arrive, and the row leaves it out at once.
  Between the two, an open Item with a Repeat (#86) has the mark ↻ (a Done one, ticked here and not
  pulled back yet, may still hold its Repeat until the server hands it on, #87; the row leaves the
  mark out) (`lists.repeat.mark`, a part of its own, never red), shown only with a Due date: «15
  нояб., 15:00 ↻ · Даша». Shopping and wish rows have no such line.
- **A Todo list's «Выполнено»**
  (#88) holds only `doneItems` (the last 7 days) and, while there are `earlierDoneItems`, ends with
  a chevron row «Выполненные ранее» (a `ListRow` as the section's `after`, so not part of the
  edit-mode list); with only older Done Items the section is that row alone, without «Изменить». The
  row opens `DoneEarlierPage` (`/lists/:id/done-earlier`, `listDoneEarlierPath(id)`): a `Page`
  «Выполненные ранее» back to the List (the back button shows its name) with one section of the same
  Done rows (`DoneItems`, shared with the List screen): most recent first, unticking puts the Item
  back among the List's open ones, deleting asks first (edit mode, swipe or right-click), no
  «Очистить». When the last one goes the section stays with the footer «Выполненных ранее задач
  нет». A List that is not a Todo list, is unknown or disappears shows `ListMissing`, as «Категории»
  does for a List that is not a Shopping list. Nothing is ever removed by the window: a Done todo
  item leaves both places only when a Member deletes it.
- **«Скрыть»** (#93) heads a Todo list's
  «Выполнено» while it has Items (the `GroupedSection` `action`, where a Shopping list has
  «Очистить»; never on «Выполненные ранее», a Wish or a Shopping list) and acts at once, with no
  question: `useItems().hideDone()` sends the List upsert `{hideDone: <a new UUID>}` through
  `upsertRow` (a new id each press, so every press is sent and the server applies each once) with
  the device-only `doneHiddenHereAt` (a `tickTime()`, the clock that also orders `doneHereAt`) as a
  `local` field. `doneItems` leave out the hidden ones and `earlierDoneItems` take them, most recent
  first with the older ones (`hidden()` in `useItems.ts`): with the server's `doneHiddenAt`, an Item
  whose `doneAt` is not after it; while a press made here is pending, every Item with a server
  `doneAt` (the server's moment will be later) and every one ticked here before the press
  (`doneHereAt` ≤ `doneHiddenHereAt`). An Item ticked here after the press, or after a moment the
  server already stamped, stays in «Выполнено». So it works offline at once and across a restart,
  and the split is the same once the server's copies arrive. Unticked in «Выполненные ранее», an
  Item is open again; ticked again, its new Done time is after the moment.

### Shopping list Categories and bought Items

- **A Shopping list**
  (`ShoppingItems`, #70) shows the same «Товары» section while it has no named Categories. With
  some, the open Items are in one section per `itemsByCategory()` entry: a Category's headed by its
  name (edit mode while it has Items), the Unnamed category's untitled (`GroupedSection` `label`
  «Без категории», with edit mode while it has Items all the same, its «Изменить» alone above the
  cell); every section shows even with no open Items, ends with its own «Новый товар» that adds into
  it, and has no «Товаров пока нет». Under them, on every Shopping list, a «Новая категория» row
  (`ListRow`, accent) in an untitled group: tapping it shows a new section at the end whose title is
  being typed (`headerField`, «Название категории»); Enter (or leaving it) with a name adds the
  Category and focuses its «Новый товар» (`AddRow` `focus`), an empty one or Esc adds nothing. The
  Done section stays one flat group; an Item ticked back on returns to its Category. Todo and Wish
  lists show no Categories. With named Categories, an open Item being edited has the Category chip
  (#73, `EditableRow` `chip`, a `MenuChip`) under its Description: its Category's name or «Без
  категории», named «Категория: Еда» (`lists.itemCategory`); the menu is `itemsByCategory()`'s
  entries, «Без категории» (grey) in the Unnamed category's place, the current one ticked, and
  picking another calls `move()`, so the Item goes to that section at once, offline too. Every
  «Новый товар» of a Shopping list has `AddRow` `suggest` from `useItemHistory().namesStarting`:
  while it is focused and has text, the suggestions show under it (`SuggestionRows`; its × calls
  `remove()` through `AddRow` `onRemoveSuggestion`, keeping the typed text and the focus), and
  tapping one calls the same `onAdd` as Enter, so the Item goes into that field's Category (none for
  the «Товары» or the untitled section), offline too. Todo and Wish lists get no suggestions. When
  `add` (Enter or a suggestion) resolves with an open Item of that name, `ItemsSection` highlights
  its row for 1.5 s (`EditableRow` `highlighted`: scrolled into view and tinted); the add field is
  emptied and keeps the focus as after any add.
- **A Shopping list that keeps bought in place**
  (#148, `keepBoughtInPlace` true, set in «Настройки списка», #147): `useItems()` puts its Done
  Items into `itemsInCategories` with the open ones, in the same order added (created at, ties by
  id), and leaves `doneItems` and `earlierDoneItems` empty, so there is no «Куплено» section and no
  «Очистить». Each section (a Category, the untitled «Без категории», or «Товары» with no named
  Categories) shows them where they are: a Done Item in place edits like an open one (#150), the
  same `ItemRow` with its `DoneToggle` ticked and `muted` (dimmed, no strike-through): its name in
  place and «Описание» auto-saved, the Category chip that moves it to another Category, where it
  shows in the order added, still Done, and «Подробнее» for the Item screen. Its saves go through
  the Outbox and its failures to the section's footer, as an open row's; it is deleted on its own
  the same ways. «Куплено» keeps `DoneItemRow` (its text a link to the Item screen, no Description
  line or Category chip). Ticking or unticking an Item changes only `done`, so it stays in place,
  offline too; a Category whose Items are all Done still shows them. Re-adding a Done Item's name
  reopens it as on any Shopping list: it keeps its created at, so in its own Category's field it
  reopens in place, and another field moves it there. The choice is read from the List in the local
  store, so the other Member's change, once pulled, switches the layout both ways; turned back off,
  every Done Item is in «Куплено» again, with «Очистить».

### The Item screen

- **The Item screen** (`ItemPage`,
  `/lists/:id/items/:itemId`, `listItemPath(listId, itemId)`,
  #83) is for an Item of every kind, back to its List (the back button shows the List's name; a
  Goal list's Item, back to its Goal page, named by the Goal, and with no «Повтор», #158), titled
  «Товар» / «Задача» / «Желание» (`KIND_TEXTS[kind].item`). It reads the List through `useLists()`
  and the Item through the same `useItems(list)` (open, Done and, on a Todo list, Done earlier), so
  it works offline and from a deep link. One `GroupedSection` with «Название» (`InputRow`, `rename`,
  required) and the large «Описание» (`TextAreaRow`, `describe`), both `useAutoSaveText` like the
  row's; one with the Done toggle (a `ListRow` titled by the kind's Done word with the `DoneToggle`
  as `leading`; `setDone`), whose footer says who added the Item and, when Done, who marked it Done:
  «Добавила Анна, 12 нояб.», «Купила / Выполнила / Исполнила Анна, 14 нояб.» (`lists.addedBy`,
  `KIND_TEXTS[kind].doneBy`, by the Member's Grammatical gender, see i18n; the day by the device's
  clock, with the year when it isn't this one); on a Todo list only, a section with the todo fields
  (`TodoFields`, #84): «Срок» (`DateRow`, `setDueDate`) and «Время» (`DateRow` `type="time"`,
  `setDueTime`; `disabled` while there is no «Срок»), each auto-saved with `useAutoSaveText` (blur,
  Enter, or its ⊗), offline too; a date without a time is fine, and clearing «Срок» clears «Время»
  with it. Then «Повтор» (#86): a `SelectRow` with «Нет», «Каждый день», «Каждую неделю», «Каждый
  месяц», «Каждый год» (`lists.repeat.*`), saved when chosen (`useAutoSaveChoice`, `setRepeat`),
  offline too, `disabled` while there is no «Срок»; clearing «Срок» removes the Repeat without
  asking. On a Shared list (`assignable(list)` in `assignees.ts`, so on every Child list) the
  section also has «Ответственный» (#85): a `SelectRow` with «Никто» and then each Member of
  `useFamilyMembers()` by name, saved when chosen (`useAutoSaveChoice`, `setAssignee`), offline too;
  a Private list has no such row. On a Done Item they are read-only (`DoneTodoFields`: plain
  `ListRow`s with the day as on the row, the time, the Repeat, and on a Shared list the Assignee's
  name; «Нет» / «Никто» for none) and editable again once it is ticked back on. Then «Удалить»
  (`ConfirmRow`, «Удалить „Молоко“?», `remove`, back to the List replacing the history entry). The
  Member comes from `useFamilyMembers()`; a line shows only once the server's `creatorId` /
  `createdAt` (`doneById` / `doneAt`) are on the device, so an Item added or ticked on this device
  gets it with the next pull. Name and Description stay editable on a Done Item. An Item that is
  unknown, belongs to another List, or disappears while the screen is open (deleted, also by the
  other Member) shows «Такого товара нет: возможно, его удалили.» (by kind,
  `KIND_TEXTS[kind].itemNotFound`) with the back link to the List; a missing List shows
  `ListMissing` as on its other screens. The screen is opened from the List screen: an open Item's
  row being edited ends with «Подробнее» (`EditableRow` `details`, which first saves what was typed
  in the row), and a Done row's text is a link to it (`EditableRow` `textTo`; plain text in edit
  mode). Out of editing, a row shows up to two lines of its Description.

### Loads, Members and logout

- `useFamilyMembers()` (`@/features/members`) → the Family's Members on the local store (the
  pulled `member` rows: `displayName`, `grammaticalGender`) as a `Map` by id, `undefined` until
  the first local read: for saying who did something, offline too. Read-only.
- `useMembers()` → `{load, retry, replaced}` (online REST).
- `useLogout()` → `{logOut({discardUnsent?}), pending, error, unsentWarning, dismissWarning}`:
  the only data access of `LogoutSection` (Outbox flush, logout request, pending logout, wipe;
  see "Local store and sync").
- REST-backed `load` (`Load<T>`) is `{status: 'loading'} | {status: 'failed', error} |
  {status: 'ready', value}`; a local-store `load` (`LocalLoad<T>`) has no `failed`.

The load / failed / retry part of REST-backed data is shared: `useLoad(fetch, key?)` from
`@/shared/load` returns `{load, retry, update}`. It fetches on mount and when `key` changes, drops
answers that arrive after unmounting, and `update(change)` edits the loaded value after a write.
`useMembers`, `InvitesSettings` and `AuthGuard` use it, and
`features/auth/useLinkCheck` builds the Invite and password reset link check on it.

Auth, Invites and Member account changes stay online-only REST permanently (S4 exception; logout
also works offline through a pending logout, see the auth guard).

### «Что нового»

«Что нового» (`notifications/AnnouncementListPage.tsx`; spec #219, ticket #220), the Announcement
list, is online only too: `useLoad(fetchAnnouncements)` asks `GET /api/announcements` when the
screen opens; nothing is synced or kept on the device. While loading, a `LoadingRow`;
`network.unavailable`: the `EmptyState` «Нужен интернет, чтобы показать, что нового»; any other
failure: the usual red footer line with «Повторить»; none: «Пока ничего нового». The Announcements
are grouped by the device's local day of `arrivedAt` (`dayOf`), newest day first, each day a
`GroupedSection` headed `longDay(day, now)` («21 декабря», «21 декабря 2025» in another year), the
API's (catalog) order within a day. A row is a `ListRow` with the title and the whole body
(`wrapTitle`, `wrapSubtitle="words"`); with a `url` it is a link with a chevron opening that path,
without one it is not tappable (a push without a url opens Home, but a link to Home here would mean
nothing). Back goes to «Семья»: the screen is mostly reached from the Update summary push. Tested by
`notifications/announcementList.test.tsx`.

### Invites

Invites (`members/InvitesSettings.tsx`, used by `useMembersSettings()`): `useInvites()` loads the
active Invites once for «Взрослые». `useInviteMember()` gives the «+» menu of «Взрослые и дети» its
«Пригласить взрослого» (`invite`, run in the menu's select): one tap sends `POST /api/invites` and,
in the same tick (Safari keeps the user activation only that long), calls
`navigator.clipboard.write([new ClipboardItem({'text/plain': blobPromise})])` with the link still
pending. Copied → «Ссылка скопирована» (`status`) in the «Взрослые» footer for `COPIED_MS` (3 s).
Not copied (refused, or no `ClipboardItem`) → a «Новая ссылка» row after the Invites with the full
link and «Скопировать» (`clipboard.writeText` on a fresh tap); if that fails too the footer asks to
copy by hand. `navigator.share` is not used. `useInviteRows()` lists the active Invites under the
Members as `EditableRow`s «Ссылка · до 14 ноября» (`askOnTap`, `confirm.action` «Отозвать»): a tap,
a swipe or a right-click asks «Отозвать приглашение?» / «Ссылка перестанет работать.» with the
`ActionSheet`, and «Отозвать» revokes; no edit mode, and no row at all when there are none (#226).
Confirmations are never `window.confirm`.

### Child colors and Avatars

Child color palette: `web/src/shared/palette/childColors.json` (`[{code, hex}]`) is the single
definition. `@/shared/palette` exports `CHILD_COLORS` and `childColor(code)`; the backend validates
against the same file (see [`backend.md`](backend.md#stack)). Each code's Russian name is
`childColors.<code>` in `ru.json`; `palette.test.ts` checks every code has one.

Avatar set: `web/src/shared/palette/childAvatars.json` (`[{code}]`), the same way: `CHILD_AVATARS`
and `childAvatar(code)` (the code, or `undefined` for none or a code this build doesn't know), names
under `childAvatars.<code>`; the figures are drawn by `ChildAvatar` in `shared/ui`. A Child row
pulled before ticket #124 has no `avatar`, which means none (no store upgrade).

## i18n

- The texts are in `web/src/shared/i18n/locales/ru.json`, except those of error codes (`errors.*`,
  `sync.*`), in `ru.errors.json` next to it: the backend reads that file for the Assistants' tool
  errors, so only a change of an error text runs the backend's checks. `i18n.ts` merges the two;
  `scripts/check-error-codes.sh` fails on a mapped key with no text in `ru.errors.json`. `lng` and
  `fallbackLng` are `ru`, no language switcher, `<html lang="ru">`. Set-up in `shared/i18n/i18n.ts`,
  provider in `app/AppProviders.tsx`.
- Keys are nested by feature or area (`login.title`, `children.age…`, `errors.field.required`,
  `childColors.coral`). `i18next.d.ts` types `t()` against both files, so an unknown key is a type
  error.
- `eslint-plugin-i18next` `no-literal-string` in `jsx-only` mode flags literal JSX text and the
  attributes `aria-label`, `aria-description`, `aria-placeholder`, `aria-roledescription`,
  `aria-valuetext`, `title`, `alt`, `placeholder`, `label` in `src/**/*.tsx`. Tests are exempt.
- **Plurals**: i18next suffixes `_one`, `_few`, `_many`, `_other` with `count` (see
  `errors.authTooManyAttempts_*`).
- **Grammatical gender**: a sentence about a Member's action uses i18next `context` with the
  Member's `grammaticalGender` lower-cased (`masculine` / `feminine`), i.e. keys `<key>_masculine`
  and `<key>_feminine`, plus the plain `<key>` as the neutral fallback when the value is missing.
  The Item screen's footer lines are the first (`lists.addedBy`, `lists.doneBy.<kind>`; their
  neutral form is «Добавлено: Анна, 12 нояб.»). The choice itself is asked
  as «Пол» with «Мужской» / «Женский» (keys `grammaticalGender.label`, `.masculine`,
  `.feminine`; nothing pre-selected): `GrammaticalGenderRow` (a `SegmentedControl`) from
  `features/auth`, at registration and in Settings «Профиль».
- The app name «Семья» is `app.name`; `vite.config.ts` puts it into the manifest and replaces
  `%APP_NAME%` in `index.html`.

## Look and theme

Everything visual is specified in [`design.md`](../design.md). In short:

- Tailwind CSS 4 via `@tailwindcss/vite`; tokens (colours, type scale, font) are CSS variables in
  `@theme` in `web/src/shared/ui/theme.css`, with Tailwind's default palette and type scale
  switched off. The dark theme redefines the variables under `:root[data-theme='dark']`.
- An inline script in `web/index.html` applies the theme before React starts: `localStorage`
  `theme` (`light` / `dark` / absent = follow the system) → `<html data-theme>` and the
  `theme-color` meta. It re-applies on a system change or a `storage` event.
  `src/app/themeScript.test.ts` runs that script in jsdom.
- Screens render as `Page` (large-title nav bar, 640px centred column, safe-area padding) inside
  `AppShell`; the auth screens as `CenteredPage` (app icon, title, 400px column centred both ways);
  the start-up states of `AuthGuard` as `StatusScreen` (message only).
- Offline indicator: a crossed globe in the `Page` nav bar's trailing slot while
  `useServerReachable()` is `false`. Each mounted `Page` registers its nav bar with `AppShell`;
  with none (auth screens, the start-up error in `AuthGuard`) `AppShell` shows the globe in the
  same top-right spot. `AppShell` also holds the `role="status"` message announcing «Нет связи с
  сервером» / «Связь с сервером восстановлена». Nothing is disabled offline; saves fail with their
  usual message, except synced data (Children), which saves locally: there the globe is the only
  sign that changes are waiting to be sent.
- Settings «Тема» (`features/settings/ThemeRow`, `themeChoice.ts`) writes the
  choice to `localStorage` `theme` (removes it for «Авто») and dispatches
  `new StorageEvent('storage', {key: 'theme'})`, so the theme script applies it at once.

## Settings

`/settings` (`SettingsPage`, spec #222) is a short table of contents, back to «Семья», that fits one
phone screen; each row but «Тема» and «Новогодний режим» opens a screen of its
own, and a value on the right only ever shows a state, never a count. Top to bottom: the profile
card (a `ListRow` with a large `Initials`, the Member's name and «Имя, пароль, выход», to
«Профиль»); an untitled group of «Уведомления» (value «Вкл.» / «Выкл.», the session's
`member.notificationsEnabled`, so offline too), «Ассистенты» (value the connected Assistants' names,
«Claude, ChatGPT», from `useConnectedAssistantNames()` of `features/assistants`, which loads `GET
/api/assistants`; no value while loading, offline, failed or with none), «Команда «В Семью»» (#266:
only while «Ссылки» is on, `useModuleOn` of `features/home` passed in by `app/routes.tsx`, or while
the Member has a Shortcut key, `useHasShortcutKey()` of `features/links`), «Главный экран» (what
Home shows and in what order, below), «Тема» (`ThemeRow`, a `SelectRow`), «Новогодний режим»
(`NewYearRow`, a `SwitchRow`, see "New Year" in
[Home](#home-дети-and-the-child-page)) and «Видео на устройстве» (#297: only with
videos saved on this device, value their size together, `useDeviceVideosSize()` of
`features/links`); «Общее для семьи» with «Взрослые и дети» and «Лекарства»; and last the group with
the one row «Что нового» (`AnnouncementListSection` from `features/notifications`, opening
`/whats-new`, see "Data access"). Every row starts with an `IconSquare`: bell red, sparkles teal,
link indigo, home green, sunMoon indigo, tree green, video indigo, shared blue, pill pink, gift
orange.

| Screen | Route | Built by | Back to |
| --- | --- | --- | --- |
| «Профиль» | `/settings/profile` | `ProfilePage` (`settings`): `ProfileSettings` (`members`), `LogoutSection` (`auth`) | «Настройки» |
| «Изменить пароль» | `/settings/password` | `PasswordPage` (`members`) | «Профиль» |
| «Уведомления» | `/settings/notifications` | `NotificationsPage` (`settings`): `NotificationsSection` (`notifications`), `NewIdeasSection` (`ideas`) | «Настройки» |
| «Ассистенты» | `/settings/assistants` | `AssistantsPage` (`assistants`) | «Настройки» |
| «Действия ассистентов» | `/settings/assistants/actions` | `AssistantActionsPage` (`assistants`) | «Ассистенты» |
| «Команда «В Семью»» | `/settings/shortcut` | `ShortcutKeysPage` (`links`) | «Настройки» |
| «Видео на устройстве» | `/settings/videos` | `DeviceVideosPage` (`links`) | «Настройки» |
| «Взрослые и дети» | `/settings/family` | `FamilyPage` (`settings`): `ChildrenSettings`, the «Поля профиля» row, `useMembersSettings()`; «+» `NavMenu` | «Настройки» |
| «Поля профиля» | `/settings/family/fields` | `ChildFieldsPage` (`child-fields`) | «Взрослые и дети» |
| a Child's settings | `/settings/children/:id` | `ChildSettingsPage` (`children`) | the Child page from its «Изменить», else «Взрослые и дети» |
| «Главный экран» | `/settings/modules` | `HomeChoicesPage` (`home`) | Home from its «Изменить», else «Настройки» |
| «Лекарства» | `/settings/medicines` | `MedicinesPage` (`medical`), «Изменить» in the nav bar | «Настройки» |

`app/routes.tsx` passes the paths a feature can't import (`homePath`, `homeChoicesPath`,
`settingsPath`, `profilePath`, `familyPath`), since `settings` imports the features whose sections
it shows and `home` imports `settings`.

Auto-save and its failure footer are the
`shared/ui` hooks `useAutoSaveText`, `useAutoSaveChoice` and `autoSaveMessages` (see `design.md`).
Other footer lines come from `useFooterLines()`: `failure(error, retry?)` for a failed delete or
load, `form({...})` for a form's field errors and its failure; a copy's line from `useCopy()`. The
edit-mode lists («Дети», «Поля профиля», «Лекарства») keep their edit mode, the row being deleted
and the failure in `useEditableList()`. «Лекарства» is
`MedicinesPage` (see [Medicines in Settings](#medicines-in-settings)), its list untitled and its
«Изменить» in the nav bar (`EditButton`, the section's `edit.inNavBar`).

### «Профиль», logout and the password

«Профиль»: «Имя» (an
auto-saved `InputRow`) and «Пол» (an auto-saved `SegmentedControl`), each change `PATCH`ing only its
own field and updating the session; then «Изменить пароль ›»; then the red «Выйти» row
(`LogoutSection`, a `ConfirmRow`, its footer «Вы вошли как anna@example.com»; after logging out the
guard shows `/login`). Logout sends the Outbox first; when that fails (other than `401`) a second
`ActionSheet` warns «Нет соединения с сервером. Несохранённые изменения будут потеряны» with a red
«Выйти» (log out, wipe) and «Отменить» (keep everything). A `401` there means the session already
ended: the guard shows `/login` and the store stays for the same Member. When `POST
/api/auth/logout` can't reach the server either, the device logs out on its own (wipe, `/login`) and
tells the server later (pending logout, see the auth guard); any other failure of it keeps the
device logged in and the footer says so.

The password screen `/settings/password` (`PasswordPage`, `PASSWORD_PATH` from `features/members`)
is a `Page` «Изменить пароль», back to «Профиль»: «Текущий пароль» and «Новый пароль» as
`InputRow`s in a `Form`, «Готово» in the nav bar's trailing slot, enabled once both are filled.
Enter does the same as «Готово»; Esc (the `Form`'s `onCancel`) and the back button go to «Профиль»
without saving. On success it navigates to «Профиль» with `state.passwordChanged`, replacing its own
history entry (browser-back doesn't reopen it), and the «Изменить пароль» group there shows «Пароль
изменён» in its footer (`usePasswordJustChanged()`, which then clears the flag from the history
entry so browser-back doesn't show it again); on failure the message goes in the footer under the
fields (a wrong current password empties that field). `app/routes.tsx` passes
`SETTINGS_PROFILE_PATH` in as `profilePath`, since `settings` already imports `members`.

### «Уведомления» and this device's push

«Уведомления» (`NotificationsSection`, `features/notifications`, spec #104) is the Notifications
switch and this device, an untitled group (`label`, no `header`): its first row already says
«Уведомления». The `SwitchRow` «Уведомления» shows the session's
`member.notificationsEnabled` and saves at once (`useAutoSaveChoice`, `PATCH /api/members/me`
with only `notificationsEnabled`, online only; `memberChanged` updates the session); its hint is
«Списки, которые меняет другой взрослый, напоминания о сроках задач и новое в приложении.»
(Announcements, spec #120, go to the same switch), replaced by the
auto-save failure while there is one. The group after it is the New Ideas switch «Новые идеи»
(`NewIdeasSection`, [Ideas](#ideas)), disabled with «Работает, когда включены уведомления.» while
this switch is off. Below the switch, by this device's state (`readPushState()` from
`@/shared/push`, read when the screen opens):

- `unavailable` (no `Notification`, `PushManager` or `serviceWorker`: Safari on iPhone outside
  the installed app has none): the footer «Чтобы получать уведомления на iPhone, добавьте
  приложение на экран «Домой»: …».
- `denied`: the footer «Уведомления запрещены. Разрешите их в Настройках iOS → Уведомления →
  Семья.», whether the switch is on or off.
- `notSubscribed` (permission not asked here yet, or granted with no subscription) while the
  switch is on: an accent row «Включить на этом устройстве».

Turning the switch on calls `subscribeThisDevice()` inside the tap, before the `PATCH` is awaited
(iOS shows its permission prompt only during a tap): `Notification.requestPermission()`, then
with `granted` the subscription the device holds or a new one
(`pushManager.subscribe({userVisibleOnly, applicationServerKey})` with the key from
`GET /api/push/vapid-public-key`), sent with `POST /api/push/subscriptions` (its `toJSON()`). A
refusal leaves the switch on (it is the Member's, not the device's) and shows the denied
footer. When the server can't be told, the footer says why (`useFooterLines().failure`) and the
row offers this device again. The row does the same as turning the switch on, without the
`PATCH`. Turning the switch off only `PATCH`es: the device keeps its subscription (the server
stops sending), so turning it back on asks nothing.

Outside Settings, `@/shared/push` is used twice by `features/auth`:

- **Launch re-sync**: `AuthGuard` calls `resyncSubscription()` once the server has confirmed a
  Member (at every launch, and after logging in) when their switch is on. With permission
  `granted` it reads `pushManager.getSubscription()` (subscribing again when iOS dropped it) and
  `POST`s it; idempotent on the server. A failure is silent, and the next launch tries again.
  `readPushState()` waits for a re-sync under way, so Settings opened at launch shows its result.
- **Logout**: `useLogout` calls `forgetSubscription()` before `POST /api/auth/logout`, while the
  session lasts: `DELETE /api/push/subscriptions` with the device's endpoint. Any failure is
  ignored; the server deletes a session's subscriptions when it ends. The device keeps its own
  subscription; the next login re-sends it (and the server moves it to that Member).

### «Ассистенты» and their actions

«Ассистенты» (`AssistantsPage`, `ASSISTANTS_SETTINGS_PATH`, `features/assistants`, spec #167,
#172; a screen since #222) is online only (S4 exception): it loads `GET /api/assistants`
(`fetchAssistants`) when it opens, a group with `LoadingRow` meanwhile, and without the server a
group with only the failure footer and «Повторить». Loaded: first an untitled group of the connected
Assistants, one `ListRow` each (`ASSISTANT_TEXTS` names it; every client of it is one row), its
value the last call: «Сегодня в 18:20», «Вчера в 09:05», else «12 дек. в 09:05» (`dayAndTime` from
`@/shared/dates`, the day by `dayText` as a Due date's). A connected Assistant that has not called
yet shows no value, by design. When the Member's Assistant actions log has a row (`hasActions` of
`GET /api/assistants`), the group's last row is «Действия ассистентов ›», opening
`/settings/assistants/actions` (#174). With no Assistant and no log the group is not shown. Then
«Подключить ещё» («Подключить» with none connected): the row «Адрес» with the address
(`<issuer>/mcp`, from the server) as its subtitle and a «Скопировать» `Button` (`useCopy()`; the
footer then says «Адрес скопирован» for 3 s, or «Не удалось скопировать адрес»), the footer
«Добавьте в Claude или ChatGPT коннектор с этим адресом…» (`assistants.settings.about`). Tapping an
Assistant's row opens the `ActionSheet` «Отключить Claude?» / «Он сразу потеряет доступ. Подключить
снова можно в самом Claude.» with the red «Отключить»: `DELETE
/api/assistants/connections/{assistant}` (`disconnectAssistant`), the row spinning meanwhile, then
the row goes; a failure keeps it and says why in the first group's footer. An Assistant whose
connection may read Medical cards (`medical` `["read"]`, #178) has the subtitle «Медкарты: чтение»;
one that may also write them (`["read", "write"]`, #179) «Медкарты: чтение и запись».

«Действия ассистентов» (`AssistantActionsPage`, `ACTIONS_PATH`, #174), back to «Ассистенты»,
online only like it: `GET /api/assistants/actions?page=N` (`fetchActions`), 50 rows a page,
newest first. Each row is one wrapped `ListRow` title «Сегодня, 18:20 · Claude · Добавил 12 товаров
в «Mercadona», 2 пропустил» (the day as in the section: «Сегодня», «Вчера», «12 дек.»; the
Assistant by `ASSISTANT_TEXTS`; the sentence is the server's, shown as it is), opening the path of
its `url` (what it changed: a List, an Item, a Child). «Показать ещё» (an accent row) appends the
next page while the server says `more`. Empty: `EmptyState` «Ассистенты пока ничего не меняли.»;
without the server, the failure footer with «Повторить». Both the section's and the log's moments
are `dayAndTime` (`@/shared/dates`) in their own message (`assistants.settings.lastCall`,
`assistants.actions.at`).

### «Команда «В Семью»»

«Команда «В Семью»» (`ShortcutKeysPage`, `SHORTCUT_SETTINGS_PATH`, `features/links`, #266), online
only like «Ассистенты»: «Ключи», the Member's Shortcut keys from `GET /api/shortcut-keys`, one per
phone, each with «Создан 12 дек. · использован вчера в 12:05» or «· ещё не использован»; a tap (a
swipe, a right-click) asks «Отозвать ключ „iPhone“?», and the last row is «Новый ключ». Its sheet
asks for «Устройство»; the key it creates shows in a group «Новый ключ» above the list, with
«Скопировать» and «Ключ виден только сейчас…», until the screen is left: it is only in the screen's
state, never stored. Building the Shortcut: [`shortcut.md`](../shortcut.md).

### «Взрослые и дети»

«Взрослые и дети»: «Дети» (below), a group with the row
«Поля профиля ›» and the footer «Что записываем о каждом ребёнке: вес, рост, размер обуви.» ([its
own screen](#поля-профиля), #227) and «Взрослые» (a row per Member: initial, name, email, «(вы)» on
the own one; not tappable; then the active Invites and «Новая ссылка», see [Invites](#invites)). Its
nav bar has «+» (`NavMenu` with `icon="add"`, named «Добавить», #226): «Добавить ребёнка»
(`useAddChild()`, `children`) and «Пригласить взрослого» (`useMembersSettings()`, `members`).

«Дети» (`ChildrenSettings`) is an edit-mode list of `EditableRow`s: the Child's `ChildAvatarOf`
(`row` size), name, age on the right («7 лет», «5 месяцев» under a year, «меньше месяца» under one,
nothing without a birthday or before it; `i18n` plurals `children.age.years_*` / `months_*`,
computed from the device's date) and a chevron to `/settings/children/:id`
(`childSettingsPath(id)`). Edit mode deletes only (Children have no order); a swipe and right-click
delete too; each asks first, «Удалить „Маша“?» with the message «Списки, профиль, медкарта и занятия
ребёнка тоже будут удалены.» (`children.deleteTakesAll`; the server deletes the Child lists, the
Medical card and the Courses with the Child, #90, #129, #332). «Добавить ребёнка» in the screen's
«+» menu (`useAddChild()`, #226) opens `NewChildSheet`: a `Sheet` «Новый ребёнок» with the same rows
as the Child screen (`ChildRows`), name and colour required, saved only with «Готово» (at once, also
offline); the Child appears in the list in order. With no Children the footer says «Детей пока нет».
A rejected new Child leaves the list (and «Не удалось сохранить» shows app-wide, as for every
rejected change).

### «Поля профиля»

«Поля профиля» (`ChildFieldsPage`, `/settings/family/fields`, `CHILD_FIELDS_SETTINGS_PATH`, back to
«Взрослые и дети», #227) is an untitled edit-mode list, its «Изменить» in the nav bar (`EditButton`,
the section's `edit.inNavBar`), of `EditableRow`s inside a `SortableList`: each row's name is a text
field (`input`, `useAutoSaveText`, named «Название поля «Вес»»; empty is refused without a request)
that renames the field in place on blur or Enter, with the value type («Текст» / «Дата») on the
right; it can't be changed (ADR-0007). Each row reports its save failure up to the section's footer
(`useRowFailures`). Edit mode shows ⊖ and a drag handle: dragging (mouse, touch or keyboard) calls
`move(field, to)`, which writes only that field's position. A swipe and right-click delete too;
every delete asks («Удалить поле „Вес“?»). «Добавить поле» opens `NewChildFieldSheet`: a `Sheet`
«Новое поле» with «Название» (`InputRow`) and «Тип» (`SegmentedControl` «Текст» / «Дата», «Текст»
chosen), saved only with «Готово» (at once, also offline); the field goes to the end. Every change
shows at once and goes out through the Outbox. With no fields the footer says «Полей пока нет»; a
rejected change shows «Не удалось сохранить» app-wide (a rejected new field leaves the list).

### A Child's settings

The Child screen `/settings/children/:id` (`ChildSettingsPage`, `CHILD_SETTINGS_PATH`;
`app/routes.tsx` passes `SETTINGS_FAMILY_PATH` as `familyPath`) is a `Page` titled with the Child's
name. Back goes where it was opened from (#227): «Изменить» on the Child page links with the history
state `openedFrom(…)` (`shared/ui`, as a Document from a paperclip), and back then reads the Child's
name and returns to the Child page; from «Взрослые и дети», or by its address, back is «Взрослые и
дети». It loads through `useChild(id)` like the list (so a deep link works) and shows `ChildRows`:
Имя (`InputRow`, `useAutoSaveText`; empty is refused without a request), Цвет (`ColorChoice`,
`useAutoSaveChoice`), Аватар (`PictureChoice`, `useAutoSaveChoice`: «Без аватара» — `NO_AVATAR`,
saved as `null` — then the Avatar set, each drawn in the chosen colour), День рождения (`DateRow`,
`useAutoSaveText` with `''` for none). Each change saves only that field through
`useChildren().save` (local store + Outbox), so it shows at once offline too; after a rejection («Не
удалось сохранить» app-wide) the rows show the server's value again. Then a red «Удалить ребёнка»
`ConfirmRow`: the `ActionSheet` «Удалить „Маша“?» with the same message «Списки, профиль, медкарта
и занятия ребёнка тоже будут удалены.», then back to «Взрослые и дети» (replacing the history
entry). An unknown id shows «Такого ребёнка нет: возможно, его удалили.».

## Home «Дети» and the Child page

Home (`HomePage`) is `Sections` of `ChildrenCards`, always on top, and the **Home blocks** (#237)
this Member shows, in their order: by default «Разделы», `TodaySection` («Сегодня») and
`PinnedSection` («Закреплённые», see [Data access](#data-access)). A way
to the Lists always stays (`useHomeLayout`, below). No block shows until the first local read, so a
hidden one never flashes.

«Разделы» (spec #208, tickets #215, #234) is a `TileGrid` of the Modules this Member shows, in their
order. `MODULES` (`features/home/modules.ts`) has each Module's id, label key, icon, colour and
`state`: `upcoming` with its `soon` toast key, or `trial` or `live` with its `path`. For a Member
who never chose, live, in order: «Списки» blue (`/lists`, see
[Routing and the auth guard](#routing-and-the-auth-guard)), «Медкарта» red (`/medical`, see
[Medical cards](#medical-cards)), «Цели» orange (`/goals`, whatever the Goals switch: with it off
the hub offers to turn it on, see [Goals](#goals)), «Идеи» purple (`/ideas`, with a `CountBadge` of
`useAwaitingIdeasCount()`, see [Ideas](#ideas)), «Занятия» pink (`/lessons`, see
[Lessons](#lessons)). Trial: «Ссылки» indigo (`/links`, see
[Links](#links)) and «Рецепты» green (`/recipes`, see [Recipes](#recipes)). Upcoming: «Поездки»
teal, greyed and named «…, скоро» (no visible caption), a tap showing «Поездки появятся скоро»
(`home.soon.*`) in the grid's `Toast`. «Изменить» at the right of the header opens the screen below.
With every Module hidden «Разделы» is not on Home at all, header and «Изменить» included, whatever
the block's own switch; Settings is the way back.

**The screen «Главный экран»** (`HomeChoicesPage`, `HOME_CHOICES_PATH`, #234, #237), from
«Изменить» on Home (back goes there, `openedFrom`) or Settings. Its path is `/settings/modules`,
from when it had only the Modules: a sent Announcement links to it. Two lists, always in edit mode
(`edit="always"`), of `SwitchRow`s, each with a switch, whether Home shows it, and a drag handle in
a `SortableList`: «Блоки», the three Home blocks, then «Разделы», every Module with its icon,
upcoming ones too. An upcoming Module's row has a «Скоро» `Badge`, a trial one's «Пробуем»
(`home.state.*`). Hiding takes a block or a tile off Home only; the footers say so. They also say
why «Разделы» isn't on Home (under «Блоки» while its switch is on but every Module is hidden, which
it doesn't change; under «Разделы» while the block is off) and why a switch is disabled (`locked`).

**The way to the Lists** (`useHomeLayout()`, what Home and this screen read): the tile «Списки»,
shown with the block «Разделы», or the block «Закреплённые», whose header has icons for a new List
and for every List. The last one left is `locked`, its switch on and disabled: «Закреплённые» while
the tile isn't on Home, «Списки» and «Разделы» while «Закреплённые» is off. Hidden both, on two
devices, «Закреплённые» shows.

Under it `useHomeBlocks()` and `useModules()` are the only data access, both `useHomeChoices(all)`
over a catalog of their own: `items` (every one with `shown` and `position`, in the Member's order),
`setShown` and `move`, over the synced table `module_choice` through the Outbox, so offline too. A
Module's choice is stored under its id, a block's under `block:` and its id (`block:today`), so the
two lists never mix. The rules, the same for both:

- `shown` is the Member's choice, else the default: on, a Trial Module off. A choice is stored only
  by its switch; a move stores places only.
- The first move gives every row of its list a place, a later one changes only the moved one's
  (`positionAfterMove`). A Module or block without a place (added to the app since) comes after
  those with one, in the app's order; two in one place (two devices offline) are in the app's order,
  and the next move sets them apart.
- A choice of a Module or block this app doesn't know is ignored.
- Until a pull has brought the choices (a new login, an app just updated from before them), Home
  shows the defaults and this screen a `LoadingRow` in each list (`pulled`, from `useTablePulled`):
  a first move places every row, so it would replace the order set on another device.

**Trial Modules** («Пробуем»: Recipes, #218, and Links, #235). Ship a Module being tried out with
`state: 'trial'`: no tile until the Member turns it on, and a «Пробуем» `Badge` on its row of the
screen «Главный экран», which both Members see. Making it `'live'` is the whole
switch-over: it shows for everyone who never chose, and stays hidden for a Member who turned it off.
Its `id` never changes, as the choices name it. While it is a trial it:

- adds no entry to the Announcement catalog (the entry comes in the release that makes it live);
- sends no Notifications to a Member who has it off. The server doesn't know which Modules are
  trials, so the sender must be told: only a stored `shown` of `true` counts as on
  (`home.ModuleChoices.turnedOn`; for Links in `notifications.batch.LinkBatches`). **Making the
  Module live must change that sender too**, or Members who never chose would see it and get no
  Notifications;
- shows a Member who has it off nothing on shared screens (Home, the Child page, a List). What it
  puts there asks `useModuleOn(id)` (`features/home`; `undefined` until a pull has brought the
  choices): `app/RecipesModule.tsx` does for Recipes and Settings for the Links' «Команда «В
  Семью»» (passed in by `app/routes.tsx`), since `home` imports the Modules' paths and a Module
  can't import `home`.

Tests: `home/homeBlocks.test.tsx` for the blocks, and `home/moduleChoices.test.tsx`, which puts
Modules of its own in place of `MODULES`.

**New Year**: while «Новогодний режим» is on, Home wraps its content in the kit's `NewYear` (falling
snow, snow on the tiles, hats on the Children) and its `Page` has a `subtitle`: «До Нового года 9
дней», from 1 to 14 January «С Новым годом!». The mode turns on by itself on 15 December and off on
15 January, every year by the device's calendar; its switch in Settings is always there and flips it
on any day, for this device only, until the season next starts or ends (`localStorage`
`family-app.new-year` holds the period it was flipped in). All of it is `useNewYearMode()`
(`features/settings/newYear.ts`, over `useNow()`). Test: `home/newYear.test.tsx`.

**«Сегодня»** (`TodaySection`, #209): what needs this Member's attention today, all from the local
store. It puts together three hooks and renders nothing until all have read what they need, or with
nothing to show. "Today" is `useNow()`'s day (`@/shared/clock`), so it moves on at midnight and on
return to the foreground.

- `useDueItems({memberId, today, activeGoalNames})` (`features/lists`) → `{items: {due, nextStep},
  setDone}`. `due`: the open todo items with a Due date up to `today`, assigned to the Member or to
  nobody (on a Private list the Assignee is ignored, as in its rows), from every Todo list, Child
  lists included, in a Todo list's order (`inListOrder`), so the oldest overdue one is first. A Goal
  list counts only while its Goal is in `activeGoalNames`, and goes by the Goal's name (`listName`).
  `nextStep`: the earliest step of those Goals due after `today`, so never one of `due` (on one day
  one without a time first).
- `setDone` writes what the List's toggle writes (`setItemDone`), and remembers the item until the
  screen closes or the day changes: a ticked one stays in its place, ticked, and can be unticked.
- `DueItemRow` shows one: the toggle, the text, «Вчера · Дом» (red while overdue); a tap opens the
  Item screen with `OPENED_FROM_HOME`, so its List goes back to Home.
- `useDueCourses()` (`features/lessons`, #338) → the Courses due a Payment today, `{child, course}`
  each, in the order of «Занятия»; `undefined` only until the first local read. `DueCourseRow` shows
  one, «Оплатить: Плавание», «Маша · осталось 0 уроков»; it opens the Course, whose back then goes
  to Home (see [Lessons](#lessons)).
- `useGoalsToday(now)` (`features/goals`) → `{activeGoalNames, habits: {done, all}, toRate}`, all
  empty while the Goals switch is off. A Habit is done for today (`doneForToday`) when checked in
  today or when its week or month already has its N Check-ins; `toRate` is `monthToRate`.

The rows: the Courses due a Payment, all of them; `due`, five at most, then «Ещё N», which opens the
rest in place («Свернуть» closes them again); «Привычки: 1 из 3» to the hub, until all are done;
«Оцените ноябрь» to that Monthly review; `nextStep`. Tests: `home/today.test.tsx`,
`home/todayGoals.test.tsx`, `home/todayLessons.test.tsx`.

`ChildrenCards` (`features/children`, tickets #89, #124) reads `useChildren()` and shows «Дети» as a
`CardGrid` above the pinned Lists: a `Card` per Child in the Children
order (oldest first), led by their `ChildAvatarOf` (the `ChildAvatar` from the stored codes:
`childColor(code)?.hex`, grey for an unknown colour; `childAvatar(code)`, the initial for none or an
unknown one), the name and under it the age as in Settings (`useAge()`; the name only without a
birthday or before it), each a link to the Child page. While the Children load, and with none, it
renders nothing, so Home has no «Дети» header at all.

The Child page `/children/:id` (`ChildPage`, `CHILD_PATH`; `app/routes.tsx` passes `homePath`) is a
`Page` titled with the Child's name, back to «Семья». Its nav bar action is the text `Link`
«Изменить» to the Child's screen in Settings (`childSettingsPath(id)`, which goes back to Settings
as before). «Профиль» is a `GroupedSection` with one plain `ListRow` «День рождения» whose value is
the date and the age, «12.04.2019 · 7 лет» (`children.birthdayWithAge`; the date alone before the
birthday; «Не указан» with none), read-only. Under it, in the same section (`ChildProfileSection`
from `features/child-fields`, which takes the birthday row as its children; #91), a row per Child
field in the Settings order (`useChildFields()`), labelled with the field's name, holding this
Child's latest value (`useChildFieldValues(child.id)`): an `InputRow` for `TEXT`, a `DateRow` (the
browser's date picker, with its clear button) for `DATE`, each auto-saved with `useAutoSaveText`
(text on blur or Enter, a date on blur, Enter or clear). Clearing a value saves an empty entry;
leaving a row as it was saves nothing. A text over 1000 characters is refused with «Слишком длинно»
in the footer about its row (`useRowFailures`). The rows appear once both the fields and the values
are read; with no Child fields the footer says «Полей профиля нет. Добавьте их в Настройках, в
разделе «Взрослые и дети».». Values and Child fields changed on the other Member's device show live.
Under the section come «Медкарта» ([Medical cards](#medical-cards)) and «Занятия», the Child's
Courses ([Lessons](#lessons)), both passed in by the routes. «Списки» has the Child lists (#90): the
`lists` component the routes pass in (`ListsSection` from `features/lists`, given the Child's id;
passed in because `lists` already imports `children` for a Child list's back link), described with
`useLists()` above. It loads through `useChild(id)`, so a deep link works, it follows live updates
(a rename, a new birthday), and it opens offline after a restart. An unknown id, or a Child deleted
while the page is open, shows «Такого ребёнка нет: возможно, его удалили.» under the title «Дети»,
with the back link to Home. Tests: `children/childCards.test.tsx`, `children/childPage.test.tsx`,
`children/childLists.test.tsx` (Child lists on the page and off Home, «Новый список» there, a Child
list's screen and settings, the delete warning, the store upgrade to version 6),
`child-fields/childFieldValues.test.tsx` (the profile's values, and the store upgrade to version 7).

## Medical cards

Spec #128, tickets #129, #130, #131, #132, #133, #134. A Medical card is every Member's and every
Child's; its rows name their person (`Person`: `{memberId}` or `{childId}`). The pull brings only
the cards the Member may see (their own and the Children's); the client still filters by person
(`isOn`).

### The card

- **Entries**: Home's «Медкарта» tile («Разделы») opens `/medical`, the Member's own card.
  `MedicalCardRow` is a `GroupedSection` with one `ListRow` «Медкарта» on the Child page, under
  «Профиль», to `/children/:id/medical` (the routes pass it into `ChildPage` as `medical`, like
  `lists`, since `medical` imports `children`).
- **Card** (`MedicalCardPage`, titled «Медкарта»): `useCardRoute(homePath)` picks the person (the
  session's Member without `:id`, back «Семья»; the Child of `:id`, back to the Child page, «Такого
  ребёнка нет» when missing). «Добавить приём лекарства» and «Записать температуру» (accent
  `ListRow`s of `AddEventSection`, which the Illness screen shares) open the dose and Temperature
  sheets. Then (#132) «Диагнозы/наблюдения»: the Conditions that aren't Ended, by `position`
  (`conditionsInOrder`), an edit-mode list of `EditableRow`s in a `SortableList` as Child fields (no
  delete: «Изменить» only shows the drag handles; a move writes only the `position`), each the name
  and «последнее: 3 марта» (`medical.lastEvent`, the latest event's date, the year only when not
  this year) or «Нет событий», opening its screen; an accent «+ Добавить» (`after`) opens
  `NewConditionSheet` («Диагноз/наблюдение», «Название» required, placeholder «Например: Зрение,
  Зубы»; the id made once when it opens, `newIllnessId()`), which adds it last. «Болезни» lists the
  Illnesses that aren't Ended, each a row with the name and «с 2 декабря · 4 события»
  (`medical.illnessSummary`, `medical.events_*` plurals; the year only when it isn't this year; «Нет
  событий» for an empty one), opening the Illness screen; «Болезней пока нет» with none. Its last
  row, always there, is an accent «+ Новая болезнь» (`medical.addIllness`): `NewIllnessSheet`
  («Новая болезнь», «Название» required, placeholder «Например: ОРВИ, Отит»; the id made once when
  it opens, `newIllnessId()`) adds an empty Illness (`addIllness`, offline too) and opens its
  screen. Last, while any is Ended, «Завершённые»: both kinds by latest event, newest first
  (`illnessesInOrder`), rows as above (`IllnessOrConditionRow` by kind), collapsed on every visit:
  the header's «Показать» / «Скрыть» (`action` with `expanded`) shows or hides them.

### The Illness screen

- **Illness screen** (`IllnessPage`, `…/illnesses/:illnessId`, back «Медкарта»), an Illness's or a
  Condition's, Ended or not (it looks one up in `all`): titled with the name; «Название»
  (`InputRow`, required) and «Описание» (`TextAreaRow`), auto-saved like an Item's (#131); for an
  Illness only, «с 2 декабря 2026» (the first event's date, its own section), «Приём лекарства»,
  «Температура» and «Заметка» (in «Записать»: the sheets, into this Illness, without «Добавить к»; a
  Condition only «Заметка»: it holds Note events only), then the events in one `GroupedSection` (no
  header; labelled «События» for assistive technology), newest first (`eventsInOrder`), or «Нет
  событий» with none. Each row's title is what happened, the parts joined by « · »
  (`medical.eventSeparator`; the title wraps, `wrapTitle`): «38,5 °C», a dose «Ибупрофен 20 мг/мл —
  5 мл · 38,5 °C» (`medical.doseValue`; the Medicine's name from `useMedicines().nameOf`, a deleted
  one's too), a Note its title («Сходили к доктору»); its subtitle (one line, cut with «…») the date
  «2 декабря, 22:00» (`medical.eventWhen`, `longDay` with the year only when not this year, no time
  when untimed), then « · » and the Description. Each row is a button opening the event's sheet
  (`EditEventSheet`); a 📎 accessory opens the Document it carries. Its kind is fixed (no switch);
  then «Завершить» or «Возобновить» (an accent `ListRow`, `end`). An Ended one keeps every row and
  sheet. Last, «Удалить» (`ConfirmRow`) asks «Удалить «ОРВИ»?» with «Вместе с ней удалятся 6
  событий.» (`medical.deleteIllnessEvents_*`; no message without events), goes back to the card and
  deletes the Illness (its events go with it). An Illness left without events stays. An unknown or
  deleted Illness: «Такой болезни нет: возможно, её удалили.».

### Event sheets

- **Event sheets** (`EventSheet`, a `Sheet` titled by the kind, its groups in `Sections`): the
  kind's own rows first, in their own group, then a group of «Дата» and «Время» (`DateRow`s)
  defaulting to when the sheet opened, the time may be cleared; «Описание» (`TextAreaRow`). From the
  card, «Добавить к» preselects `illnessToJoin` or «Новая болезнь» (never a Condition or an Ended
  Illness: the card passes only its Illnesses that aren't Ended); «Другая…» shows a second
  `SelectRow` «Болезнь» with the person's other Illnesses that aren't Ended (a Medicine dose or
  Temperature never goes into a Condition). «Готово» checks the kind's rows (`check`), then saves
  through `useMedicalCard`.
- **Editing an event** (`EditEventSheet`, #131): the sheet of its kind with `editing` (an
  `EventEditing`: the event, the person's Illnesses, `remove`): every row filled with its values
  (a dose: its Medicine's name, a deleted one's too, kept while the name is left as it is; its
  amount, no prefill), no «Добавить к». «Готово» saves through the same `save…`,
  the `EventPlace` carrying the event's id (`EventSheet` adds it), so only the changed fields are
  sent. «Перенести в…» (an accent `ListRow`) opens
  an `ActionSheet` of the person's other Illnesses that aren't Ended, and for a Note event their
  Conditions too (a Condition holds Note events only; never an Ended
  one, spec D15, so nothing is moved into one; an Ended one's own events can still be moved out)
  and «Новая болезнь» (named
  after the event's date); a choice checks and saves the sheet into that Illness (a new one in
  the same Outbox batch). «Удалить» asks «Удалить событие?», then deletes it.
- **Note sheet** (`NoteEventSheet`, «Заметка», #131; identifiers and i18n keys say «Note event»,
  `medical.noteEvent`, since GLOSSARY lists a bare «note» under Description's _Avoid_ and the lint
  guard rejects it): «Название» (required), then `EventSheet`'s rows with «Время» empty
  (`untimed`).
- **Temperature wheel** (`TemperatureRow`): «Температура» as a `SelectRow` (a native `<select>`:
  the iPhone's wheel, the Mac's menu) from 34,0 to 43,0 °C in 0,1 steps. `optional` adds «—»
  (`medical.noTemperature`, value `''`) right before 37,0, selected at first, so the wheel shows
  «—» until turned and then goes on from 37,0.
- **Temperature sheet** (`TemperatureSheet`, «Температура»): the wheel, default 37,0.
- **Dose sheet** (`DoseSheet`, «Приём лекарства», #130): «Лекарство» is an `InputRow` with
  `SuggestionRows` under it: the Medicines (not deleted) whose name has the typed text, ignoring
  case, then «+ <text>» (`medical.addMedicine`), told apart by its place (a Medicine may be named
  «+ …»); picking a row puts its name in the field. A name
  typed in any letter case picks that Medicine (`medicineNamed`) and closes the rows, as «+ …»
  does; otherwise «Готово» adds the typed name as a new Medicine in the same Outbox batch as the
  dose (and the new Illness). «Количество» (`InputRow`, placeholder «например, 5 мл», required)
  shows `lastAmountOf(medicine)` (no hint under it) until the Member types their
  own; empty the first time. «Температура» is the optional wheel. Both «Лекарство» and
  «Количество» are required («Заполните это поле»).

### Medicines in Settings

- **Medicines in Settings** (`MedicinesPage`, `/settings/medicines`, «Лекарства», built like «Поля
  профиля» without reordering, its «Изменить» in the nav bar): an edit-mode list of `EditableRow`s
  by name (`compareNames`), each renamed in place (auto-saved, «Название лекарства «…»»);
  every delete asks («Удалить лекарство „…“?»). «Добавить лекарство» opens `NewMedicineSheet`
  («Новое лекарство», «Название» with the placeholder «Ибупрофен 20 мг/мл»). A name the list already
  has, ignoring case, is refused before anything is written: «Такое лекарство уже есть» under the
  field (the sheet, or the renamed row's footer line). With none, the footer says «Лекарств пока
  нет».

### Medical card rules and data

- **Rules** (`illnessRules.ts`, pure): `eventMoment` (date at time, 00:00 without one; `localMoment`
  from `@/shared/dates`, which `isOverdue` uses too); `illnessToJoin` (the not-Ended ILLNESS with
  the latest event, if that is at or after now − 48 h); `illnessesInOrder` (latest event, newest
  first; an empty one by `createdAt`, or now before the pull brings it); `eventsInOrder` (date
  newest first, timed ones latest first, then untimed); `conditionsInOrder` (`position`, one without
  last, ties by id); `positionsOf`; `firstDay`, `lastDay`; `formatTemperature(t, value)` («38,5 °C»,
  `medical.temperatureValue`, the decimal comma from `Intl.NumberFormat('ru')`); `lastAmount(events,
  medicineId)`: the amount of the latest dose of it by its own date and time (00:00 without one),
  the higher `version` on a tie (one not pulled back yet counts as the newest), so a dose backfilled
  for an earlier time doesn't change it. The new Illness's name is «Болезнь » + the event's date as
  «2 декабря 2026» (`medical.newIllnessName`, `longDay` from `@/shared/dates`).
- **Data**: `useMedicalCard(person)` → `{all, conditions, illnesses, ended, addIllness(id, name),
  addCondition(id, name), moveCondition(condition, to), end(illness), resume(illness),
  eventsOf(illnessId), lastAmountOf(medicineId), saveTemperature(place, details), saveDose(…),
  saveNoteEvent(…), rename(illness, name), describe(illness, description), removeIllness(illness),
  removeEvent(event)}` on `useRows('illness')` and `useRows('illness_event')`; `all` (every row on
  the card), `conditions`, `illnesses` and `ended` (the sections) are `undefined` until both are
  read. `addIllness` writes an empty ILLNESS (its kind, like every row's, never changes later). A
  Condition added goes one past the largest `position` of the card's Conditions (1 for the first);
  `moveCondition` writes only the `position` (`positionAfterMove` over `positionsOf`, where one
  without a `position` counts as one past the one before it); `end` and `resume` write only `ended`;
  `lastAmountOf` looks at every event on the card (any Illness or Condition);
  `illnessOfEvent(eventId)` is the Illness or Condition on the card an event is in. The `save…` add
  the event to `{illnessId}`, or, for `{newIllnessName}` (an `IllnessChoice`), create the Illness
  (`memberId` or `childId`, `kind`, `name`) and the event in one Outbox batch (`upsertRows`); a dose
  of `{newMedicineName}` (a `MedicineChoice`) puts the Medicine first in that batch. They resolve at
  once, offline too, with the id of the event's Illness (a new one's too). `useMedicines()` → `{load
  (not deleted, by name), all, nameOf(id), add, rename, remove}` on `useSyncedRows('medicine')`;
  `add` and `rename` reject with `ApiError` `medicine.duplicate` for a name the list has (ignoring
  case), writing nothing.

### Documents

- **Documents** (#133): the card's row «Документы (n)» (its own `GroupedSection`, after «Болезни»)
  opens `DocumentsPage` (`…/medical/documents`, «Документы», back «Медкарта»): the card's Documents
  newest first by date (one day's by title), each a row with the title and the date («2 декабря»,
  the year only when not this year), opening the file; «Документов пока нет» with none; an accent «+
  Документ» (`after`) opens `DocumentSheet` for a new one, its id made once when it opens
  (`newDocumentId()`), so a retried upload repeats it. The sheet («Документ»): «Файл» (`FileRow`,
  PDFs and photos), «Название» (required; choosing a file fills it with the file's name without its
  extension, unless the Member typed their own), «Дата» (today), «Описание». «Готово» checks the
  file (none: «Выберите файл»; over 20 MB: «Файл больше 20 МБ», before uploading), then uploads;
  offline it says «Нужен интернет, чтобы прикрепить файл» and keeps the sheet; the server's
  `document.too_large` and `document.unsupported_type` show as «Файл больше 20 МБ» and «Можно
  прикрепить PDF или фото» (`ERROR_KEYS`); `document.event_has_document` (an Illness event that
  carries a Document this device didn't know of, e.g. one just attached on another device) as «К
  этой записи уже прикреплён документ». Each row's date is followed by the Illness or Condition the
  Document's event is in, when it is on one: «2 декабря · ОРВИ» (`medical.documentOfIllness`,
  `useMedicalCard().illnessOfEvent`). `DocumentPage` (`…/documents/:documentId`) shows the file in a
  `FileViewer`: a photo fitted full screen; a PDF behind «Открыть PDF», which opens its object URL
  with `window.open(url, '_blank')` in a window of its own. Why not embedded: Safari on an iPhone
  (and a Home Screen app) renders a PDF in an `iframe`, `object` or `embed` as its first page only,
  while a window of its own gets the full viewer (every page, zoom, share). The URL is a `blob:` of
  the decrypted download or the cached copy, so it opens offline too, and the tap is a real gesture,
  so no popup blocker stops it. Back «Документы», «Изменить» opening the same sheet with the file
  shown as «PDF, 47 КБ» (`fileSummary`) and its fields saved through sync on «Готово», and «Удалить
  документ» (asks «Удалить «…»?», goes back to the Documents, deletes it). A file the server lost:
  «Файл недоступен» (`document.file_missing`); an unknown Document: «Такого документа нет: возможно,
  его удалили.».
- **Documents data**: `useDocuments(person)` → `{documents, add(id, file, details), save(document,
  details), remove(document)}` on `useRows('document')`. `add` uploads
  (`documentsApi.uploadDocument`, `FormData` with `memberId` or `childId`) and then `requestSync()`:
  the row arrives with the pull, never written locally first; it rejects offline. `save` is
  `upsertRow` (only changed fields go), `remove` `deleteRow` and `openedDocuments.forget`. While it
  is mounted (the Documents and Document screens) it also forgets kept files of Documents no longer
  in the store (deleted elsewhere, or with their Child; `documentIdOf(url)` reads the id back from a
  kept URL). The card's row counts with `useDocumentCount(person)`, which reads only.
  `fileKind(document)` (`medicalTypes`) is `'pdf'` or `'photo'`, for the viewer and the sheet's
  summary. `useDocumentFile(document)` opens the file: the copy in `openedDocuments`
  (`@/shared/files`) (keyed by the file's URL, `/api/documents/<id>/file`), else `api.file`, keeping
  a copy, then an object URL (revoked on unmount); `{status: 'loading' | 'ready' | 'failed'}`.
  `titleOf(file)` is a file's name without its extension, a new Document's default title.

### Documents on events

- **Documents on events** (#134): the dose, Temperature and Note sheets (`EventSheet`) end with
  «Документ» (`FileRow`; the chosen file's name, else the title of the Document the event carries,
  else «Выбрать»). Editing an event that carries a Document, while no new file is chosen, the row
  opens it (`EventEditing.openDocument`: the Document's screen under the Illness, back to the
  Illness, as its row's 📎 does; the sheet goes with the Illness screen), and its 📎, «Заменить файл»,
  picks a file to replace it. «Готово» saves the event through the Outbox as before, then, with a
  file, attaches it (`useEventDocuments(person).attach`): `onServer`, the Outbox first, so the event
  is on the server, then the upload with `illnessEventId`, taking the event's date and the file's
  name (`titleOf`) as its title, which the Documents screen edits later like any Document's, and
  `replaces` the Document the event carried, which the server deletes in the same request. Offline
  (or any failure) the event stays saved and the sheet stays open with «Нужен интернет, чтобы
  прикрепить файл» (or the error); «Готово» again changes the same event (its id is made once when
  the sheet opens, and it stays in the Illness it was saved into, a new one included) and retries
  the upload with the same Document id. An event's row on the Illness screen shows a paperclip (📎,
  `Icon` `paperclip`) at its right end when it carries a Document (`ListRow`'s `accessory`, a link
  of its own beside the row's button, named «Открыть «…»»), opening it at
  `…/illnesses/:illnessId/documents/:documentId` (`DocumentPage`) with the Illness screen in the
  history state (`openedFrom`, `shared/ui`), so back (and «Удалить документ») returns to the
  Illness; opened from the Illness's Documents (no state, or a deep link) it goes back to them. The
  Illness screen's «Документы (n)» (after «с …») opens `DocumentsPage` under the Illness
  (`…/illnesses/:illnessId/documents`, back to the Illness): only its events' Documents, with no «+
  Документ» (they are added from the events). Its delete confirmation adds the Documents: «Вместе с
  ней удалятся 6 событий и 2 документа.» (`medical.deleteIllnessEventsAndDocuments` with
  `medical.documentCount`), the plain events line when there are none. Deleting an event or an
  Illness also deletes their events' Documents here at once (`removeOfEvents`, through the Outbox,
  files forgotten), so they are gone offline too; the server does the same in the same operation.
  «Перенести в…» needs nothing more: a Document names its event, which moves.
  `useEventDocuments(person)` → `{of(eventId), ofEvents(events) (newest first), attach(id, eventId,
  file, date), removeOfEvents(events)}`. `useDocumentCount`, `useDocuments` and `useEventDocuments`
  read the card's rows one way (`useDocumentRows`, over `useRows('document')`) and delete one way
  (`removeDocument`: `deleteRow`, then
  `openedDocuments.forget`); `uploadFailureMessages(error, fields, needsInternet)` (`@/shared/api`)
  is what both `DocumentSheet` and `EventSheet` show for a failed upload («Нужен интернет…» offline,
  else the server's message). Optional text is saved through `trimmedOrNone` (`@/shared/text`:
  trimmed, blank as `null`). `documentFileError(file)` is the check both sheets make before
  uploading (over 20 MB). `IllnessMissing` is the unknown-Illness screen both the Illness screen and
  its Documents show.

### Medical card store and tests

- Store: `illness` depends on `child` (`childId`), `illness_event` on `illness` (`illnessId`),
  `document` on `child` (`childId`) and on `illness_event` (`illnessEventId`, #134), in
  `DEPENDENT_TABLES` and in the fake sync server's `CASCADES`.
- Tests: `features/medical/medicalCard.test.tsx`, `medicines.test.tsx` (Settings, the store
  upgrade from version 8), `medicineDoses.test.tsx`, `illnessEditing.test.tsx` (#131),
  `endedConditions.test.tsx` (#132), `documents.test.tsx` (#133: adding, listing, opening,
  reopening offline from the cache, logout clearing it, editing, deleting, the messages, the store
  upgrade from version 8), `eventDocuments.test.tsx` (#134: attaching in each sheet, offline and
  again online, replacing, 📎, an Illness's Documents, the card's labels, the confirmation,
  deleting, moving, the store upgrade from version 8). `documentsServer()` (`@/test/medical`)
  checks an event upload as the server does: the event must be on the fake sync server, and carry
  no Document but the one it `replaces`, which it deletes.

## Goals

«Цели и сферы» (spec #151; tickets #154 to #161 so far), `features/goals`:

- **Rows** (`goalsRows.ts`): the name-based ids, each built in one place, `areaRatingId(lifeAreaId,
  month)`, `checkInId(habitId, day)` and `monthlyReviewId(memberId, month)` (sync.md "Client
  UUIDs"); `inIdOrder` (Area ratings, Check-ins, Monthly reviews) and `inCreationOrder` (Goals,
  Habits: `createdAt`, then id), the orders the hooks give `useSyncedRows`.

### The Goals switch and the hub

- **The Goals switch**: `useGoalsSwitch()` → `{enabled, turn}`. `enabled` comes from the local
  store's `goals_profile` (only the Member's own row is ever pulled): `undefined` until the first
  local read, `false` with `enabled: false`, or with no row (never turned on) once the store has
  had a pull (`usePulled()`; before it, `undefined`, so a screen opened by its address on a device
  that hasn't synced yet doesn't go to Home). `turn(enabled)` calls
  `PUT /api/goals/switch` (`goalsApi.turnGoals`; online only, S4 exception, like the
  Notifications switch), resolves with whether it is on, then `requestSync()`, so the row the
  server wrote arrives; the Member's other devices get it on their next pull (the live update).
- **Not in Settings** (since spec #222, ticket #223): the switch is turned on with the hub's offer
  and off with its «⋯» «Выключить цели» (below).
- **Home**: the «Цели» tile in «Разделы» opens `/goals`, whatever the switch (ticket #215; the
  row «Цели и сферы» with its «Оцените ноябрь» or nearest-checkpoint subtitle, #159 and #163, went
  with the module rows). Both, and the Habits left today, are rows of Home «Сегодня»
  (`useGoalsToday()`, #209; see [Home](#home-дети-and-the-child-page)).
- **Hub** `GoalsHubPage` (`/goals`, `GOALS_PATH`, back «Семья»): titled «Цели и сферы», with a
  `NavMenu` «⋯» («Ещё») in the nav bar with «Сферы» (`GOALS_AREAS_PATH`), «Все итоги»
  (`GOALS_REVIEWS_PATH`, #162) and the action «Выключить цели» (#224): the `ActionSheet`
  «Выключить цели и сферы?» / «Цели, привычки и итоги скроются, но не удалятся. Включить снова
  можно здесь же.» with the red «Выключить», which turns the switch off (`useAutoSaveAction` over
  `turn(false)`, online only); the hub stays on `/goals` and the pulled row makes it show the offer
  below. Without the server Goals stay on and the hub's `Toast` says «Нужен интернет, чтобы
  выключить цели» (`goals.turnOff.needsInternet`) until closed or tried again. Its body is the
  wheel card `WheelSection`, then «Привычки сегодня» (`HabitsToday`, #160), then «Цели <год>»
  (`GoalsOfYear`). While the switch is off (also when it goes off on another device while the hub
  is open) it offers to turn Goals on instead, with no
  «⋯» (`TurnOnOffer`): an `EmptyState` with the `target` icon, «Оценивайте сферы жизни раз в месяц,
  ставьте цели на год и отмечайте привычки. Это видно только вам.» (`goals.offer.text`) and the
  `primary` «Включить», which turns the switch on (`useAutoSaveAction` over
  `turn(true)`; offline, «Нужен интернет, чтобы включить» as the `EmptyState`'s `error`); the
  pulled row then shows the hub. The other Goals screens still go to Home while the switch is off.

### Life areas

- **Life areas** `useLifeAreas()` → `{load, add, rename, anchorTo, move, remove}` over `life_area`
  (`useSyncedRows`, by position then id); each write sends only what it changes. The starter set
  comes from the server with the first switch-on.
- **«Сферы»** `LifeAreasPage` (`/goals/areas`, `GOALS_AREAS_PATH`, back «Цели и сферы»; to Home
  while the switch is off, like the hub): a `GroupedSection` «Сферы» with «Изменить» and a
  `SortableList` of `EditableRow`s, the name renamed in place (`Название сферы «…»`) and the Anchor
  as its `secondary` line (placeholder «Подсказка», `Подсказка к сфере «…»`), both auto-saved;
  delete after «Удалить «Деньги»?», with «2 оценки будут удалены» as the message when it has Area
  ratings (`goals.areas.deleteRatings`, plural) and «2 цели перейдут в «Без сферы»» when it has
  Goals of any year (`goals.areas.deleteGoals`), «1 привычка перейдёт в «Без сферы»» when it has
  Habits, stopped ones too (`deleteHabits`), «2 цели и 1 привычка перейдут в «Без сферы»» when it
  has both (`deleteGoalsAndHabits` with `goalCount` and `habitCount`), joined to the ratings by a
  comma (`deleteParts`) and ending with a full stop (`deleteMessage`): «Удалить «Деньги»?» over
  «14 оценок будут удалены, 2 цели и 1 привычка перейдут в «Без сферы».»; «+
  Добавить» opens `NewLifeAreaSheet` «Новая сфера» («Название» required, «Подсказка»), adding it
  last. With none: «Сфер пока нет». No limit on their number.

### Area ratings and the Monthly review

- **Area ratings** `useAreaRatings()` → `{load, rate}` over `area_rating` (#156): `rate(area,
  month, value)` upserts the month's rating with the id every device gives it (the UUID v5 of
  the month in the Life area's id, `nameBasedId`; sync.md "Client UUIDs"): `lifeAreaId`, `month`
  and `value` when new or restored after «—», only the `value` of the one there; `null` («—»)
  deletes it. `valueOf(ratings, area,
  month)` reads one. Months are `YYYY-MM` strings (`@/shared/dates`: `isMonth`, `monthOf`,
  `previousMonth`, `monthName` «ноябрь», `monthAndYear` «ноябрь 2026»; `reviewMonth.ts`:
  `isReviewable` (the current or the previous month by the device's date) and
  `defaultReviewMonth(today, ratedMonths)`: in days 1–7 the previous month if it has no rating,
  otherwise the current month; unit-tested).
- **Wheel card** `WheelSection` on the hub: a `GroupedSection` «Колесо сфер» with the
  `RadarWheel` of the Life areas in order, the latest month with any rating solid over the month
  before it dashed (only when it has ratings), its `legend` the months beside samples of their
  lines («декабрь» solid, «ноябрь» dashed, or one month; with none the `caption` «Оценок пока
  нет»), and the accent row «Итоги месяца», which opens
  `reviewPath(defaultReviewMonth(new Date(), ratedMonths))`.
- **Monthly review** `MonthlyReviewPage` (`/goals/reviews/:month`, `GOALS_REVIEW_PATH`,
  `reviewPath(month)`, back «Цели и сферы»): titled «Итоги: ноябрь 2026», with «Оценки», a
  `SelectRow` per Life area in order («—», 1–10; `useAutoSaveChoice`, failures in the footer),
  the Anchor as the row's `subtitle` and «было 7» from the previous month as its `hint`. Unrated
  Life areas are fine. Then «Как прошёл месяц» (#162), a `GroupedSection` of `ListRow`s computed
  on the device by `reviewSummary(month, rows)` (`reviewSummary.ts`, unit-tested): each Life area
  rated in the month, in order, its value and change against the previous month («7 ↑2», «4 ↓1»,
  «6 =», `goals.review.up|down|same`; the value alone when the previous month has no rating); each
  Habit created by the month's end with its Check-ins dated in the month («2 отметки»,
  `goals.review.checkIns`, plural), except one stopped for the whole month (a stop still lasting
  covers it) with no Check-ins in it; each Goal whose `achievedOn` falls in the month
  («достигнута»); and «Выполнено задач: 5», the Goal list items Done in the month by the device's
  calendar (`useGoalStepsDoneAt()` from `features/lists`: each Done step's `doneAt`, or its
  `doneHereAt` until the server's copy arrives), left out when it is 0. A month with none of these
  has no «Как прошёл месяц» at all. Then the answers «Что получилось», «Что не
  получилось» and «Фокус на следующий месяц», a `GroupedSection` each, headed by the question,
  with a `TextAreaRow` (`useAutoSaveText`, saved when left): `useMonthlyReviews()` → `{load,
  answer}` over `monthly_review`; `answer(month, field, text)` upserts `month` and the one answer
  (trimmed, blank `null`) with the id every device gives it (the UUID v5 of the month in the
  Member's id, `useSession()`), and refuses over 2000 characters as the server would (`too_long`,
  «Слишком длинно» in the footer, nothing sent). Months other than the current and the previous
  one are read-only (the selects disabled, the `TextAreaRow`s `readOnly`, an answer left empty not
  shown). The client never deletes a review: a month's answers all cleared leave its row with
  three `null`s.
- **Archive «Итоги»** `ReviewsArchivePage` (`/goals/reviews`, `GOALS_REVIEWS_PATH`, back «Цели и
  сферы»; to Home while the switch is off; #162): a `GroupedSection` (labelled «Итоги») with a
  `ListRow` per month to its review, «Декабрь 2026», newest first: `archiveMonths(today,
  months)` (`reviewMonth.ts`), the current and the previous month and every month with an Area
  rating or a Monthly review.

### Goals data and rules

- **Goals** `useGoals()` → `{load, create, rename, setWhy, moveTo, setStatus, setCurrent, remove}`
  over `goal` (#157), by `createdAt` then id. `create(id, newGoal)` writes `year`, `name`, `why` and
  `lifeAreaId` when given, `status` ACTIVE, `progressKind`, and for a NUMBER Goal `start`, `target`,
  `current` = `start` and `unit` when given, with a local `createdAt` until the server's arrives,
  then its Goal list (`goalListWrite(goalId)` from `features/lists`: `name` «Задачи», never shown,
  `kind` TODO, `visibility` PRIVATE, `goalId`), after the Goal in one Outbox batch (`upsertRows`),
  so neither is written without the other and they go in one push; the server can then only reject
  the Goal list along with its Goal (`list.goal_not_found` after the Goal's own rejection), never on
  its own; `setStatus`, on becoming ACHIEVED, sends `achievedOn`, today by the device's date (#162),
  so a Goal achieved offline near a month's end counts in that month's summary whenever it is
  pushed; staying ACHIEVED keeps the day, leaving it clears it locally until the server's copy
  arrives. `setCurrent(goal, text)` parses the typed text (`parseDecimal`) and rejects one that is
  no number as a `value.invalid` field error. Each other write sends only its field. Rules
  (`goalRules.ts`, unit-tested; the Year marker and the progress rules over the case files
  `goals/cases/*.json`, which the server's Java ports run too, backend.md "`goals`"):
  `hubYear(today, years)` (in December next year if it has Goals, else this year),
  `newGoalYears(today)` (this year, and next year from 1 November by the device's date),
  `hubYears(today, years)`, `takesNewGoals(year, today)` (one of `newGoalYears`),
  `newGoalYear(shown, today)` and `canCarryOver(year, today)` (#159), `yearMarker(year, today)` (the
  current year: day of year / days in year by the device's date; past 100, next 0), `numberProgress`
  ((current − start) / (target − start), clamped 0–100, so it counts down too), `stepsProgress` (By
  tasks, #158: Done items / all items of the Goal list, hidden ones counted, 0 for none),
  `checkInsIn(year, days)` and `habitProgress({counted, target})` (From habit, #161: the Habit's
  Check-ins dated in the Goal's year / target, clamped to 100). Numbers are typed through
  `parseDecimal` (`@/shared/numbers`: a decimal comma or point, spaces between digits; else
  `undefined`). `goalTexts.ts` formats «34 из 80 км», «85,5 → 80 кг» (target below start),
  percentages rounded down («42 %»), «3 из 8 задач» (`stepsText`), «34 из 100 отметок · Бег»
  (`checkInsText`; without the Habit's name once it is gone here) and the progress bar's props;
  `progressOf(goal, counts)` counts a FROM_HABIT or BY_TASKS Goal by its `GoalCounts`, which
  `useGoalCounts()` gives each Goal, as the hub's rows and the Goal page do: its steps
  (`useGoalSteps()` from `features/lists`: each Goal's Done and all items, by Goal id), its Habit's
  Check-ins in its year (`useCheckIns().daysByHabit`) and the Habit. `isFromHabitGoal(goal)` narrows
  a Goal to FROM_HABIT (`habitId`, `target`).

### The hub's Goals and «Новая цель»

- **«Цели <год>»** `GoalsOfYear` on the hub: a `TitledSections` «Цели 2026», first the year switcher
  «Год» (#159, `goals.yearSwitcher`; a `SelectRow` of `hubYears(today, years)`: the years with Goals
  plus this year, and next year from 1 November, oldest first), on `hubYear` until another is chosen
  (kept while the hub is open), with a `GroupedSection` per Life area that has Goals that year, in
  the Life areas' order, then «Без сферы» (also a Goal whose Life area is gone here); within one,
  ACTIVE, PAUSED, ACHIEVED, DROPPED, each by creation. A Goal's row (to its page) shows its name,
  the `GoalProgressBar` under it, and its percentage, or its status for a Goal without progress.
  Then «+ Новая цель», with «Целей пока нет» in the footer while the year has none; its sheet starts
  on `newGoalYear`: the year shown, or the nearest year that takes new Goals (`newGoalYears`).
- **«Новая цель»** `NewGoalSheet`: «Название» (required), «Зачем» (`TextAreaRow`), «Сфера»
  (`SelectRow`, «Без сферы» first and default), «Год» (`SegmentedControl`, this year and next by the
  device's date, the hub's year chosen; only from 1 November: before it, hidden, and the Goal is
  this year's) and «Как считать» (a `SelectRow`, #161: four segments don't fit a phone; «Число» /
  «По привычке» / «По задачам» / «Без прогресса»); «По привычке» (#161) shows «Привычка»
  (`SelectRow` of the Member's Habits, stopped ones too, «Не выбрана» first and default; none
  chosen: «Выберите привычку») and «Сколько отметок» (a whole number from 1, else «Недопустимое
  значение»), written as `habitId` and `target`; «Число» shows «Старт» and «Цель» (required,
  `inputMode` decimal, read by `parseDecimal`; not a number: «Некорректное значение»; equal: «Цель
  должна отличаться от старта») and «Единица» (placeholder «км»). Saved only with «Готово». The
  server's codes, should another device's change hit them, show as rejections
  (`goal.target_equals_start`, `goal.year_out_of_range`, `goal.progress_kind_immutable`,
  `goal.habit_required`, `saveRejection.ts`).

### The Goal page

- **Goal page** `GoalPage` (`/goals/:goalId`, `GOAL_PATH`, `goalPath(id)`, back «Цели и сферы», or
  «Семья» when opened from a pinned Goal list in «Закреплённые» (`useOpenedFromHomeBack`, #208);
  to Home while the switch is off): titled with the name; while the Goal has a Goal list, a «⋯» in
  the nav bar with «Закрепить на главной» / «Открепить от главной» (`useGoalListMenuItems`, #214);
  «Название», «Зачем», «Сфера» and «Статус» («В работе» / «На паузе» / «Достигнута» / «Отменена»),
  each auto-saved; «Прогресс»: for a Number «34 из 80 км» with its percentage, the bar, «Текущее
  значение» (auto-saved, decimal comma; not a number is refused in the footer) and, at 100 % or more
  while not ACHIEVED, «Отметить достигнутой»; for From habit «34 из 100 отметок · Бег» and for By
  tasks «3 из 8 задач», each with its percentage (0 % with no steps), the bar and «Отметить
  достигнутой» the same way; for a Goal without progress the bar alone, for the year marker; then
  the steps «Задачи» (`GoalListSection` from `features/lists`: the Goal list's `ItemsSection`, its
  add field «+ Добавить»; each step opens on the item screen with its Due date and no «Повтор», back
  to the Goal page); then «Удалить» after «Удалить «Бег»?», with «Вместе с ней удалятся 5 задач.» as
  the message when it has steps (`goals.goal.deleteSteps`, plural), which goes back to the hub; the
  server deletes the Goal list with it, and the local one goes with the Goal's tombstone
  (`DEPENDENT_TABLES`). Before it, the accent row «Перенести в 2027» (#159; `goals.goal.carryOver`)
  while `canCarryOver(year, today)`: `year + 1` takes new Goals (`takesNewGoals`): last year's Goal
  always, this year's only from 1 November; never into a past year (the server refuses both,
  `goal.year_out_of_range`). The first tap disables it (busy) until the new page opens, so tapping
  twice quickly copies the Goal once. It writes, in one Outbox batch (`useCarryOver()(goal)`,
  resolving with the new id), a new ACTIVE Goal for `year + 1` with the same name, «Зачем», Life
  area, Progress kind, target and unit (a Number's `start` and `current` = the original's `current`;
  a From habit counting the same Habit), then `useGoalListCopy()(fromGoalId, toGoalId)` from
  `features/lists`: the new Goal list (`goalListWrite`) and copies of the original's open steps in
  the order added, text and Description only (no Due date, Assignee or Repeat); then opens the new
  Goal's page. The original is left as it is. A past year's Goal stays editable. An unknown Goal:
  «Такой цели нет».
- A Goal list has no settings: `/lists/:id/settings` for one (reachable only by its address) goes
  to its Goal page (`useGoalHome`, as its List screen does), so it never offers the Visibility the
  server refuses (`list.goal_private_only`).

### Habits and Check-ins

- **Habits** `useHabits()` → `{load, create, stop, resume, remove}` over `habit` (#160), by
  `createdAt` (the server's; this device's until its copy arrives), then id. `create(id, newHabit)`
  writes `name` (trimmed), `lifeAreaId` when given, `period`, `timesPerPeriod`, `stopped: false`,
  `stoppedPeriods: []` and `createdOn` (today by the device, for the Streak). `stop` sets `stopped`
  and opens a stopped period today (`{from: today, to: null}`); `resume` clears `stopped` and closes
  it today; the Streak skips the periods they touch. `remove` deletes it; the server deletes its
  Check-ins, and the local ones go with its tombstone (`DEPENDENT_TABLES`). A Habit whose Life area
  is gone is in none.
- **Check-ins** `useCheckIns()` → `{load, daysByHabit, checkIn}` over `check_in`: `checkIn(habit,
  day, checked)` upserts `{habitId, day}` with the id every device gives it (`checkInId(habitId,
  day)`, the UUID v5 of the day in the Habit's id; sync.md "Client UUIDs"), or deletes it; checking
  in again restores the same row. Rules (`habitRules.ts`, unit-tested; the Streak and
  `checkInsThisPeriod` over `goals/cases/streak.json`, shared with the server): `streak(habit, days,
  today)` (consecutive periods done N times, newest first; the current period counts once done and
  is otherwise skipped; a period stopped on any day counts neither way; from the period of the
  earliest Check-in or the creation, whichever is earlier; weeks from Monday, calendar months),
  `checkInsThisPeriod`, `weekOf(day)` (Monday to Sunday), `MOST_TIMES` (1, 7, 28). `habitTexts.ts`:
  «Серия: 5 дней» / «4 недели» / «2 месяца» (`goals.habits.streakDays|Weeks|Months`, plurals), «1 из
  2 на этой неделе» / «3 из 8 в этом месяце», «3 раза в неделю», and the week grid's days.
- **«Привычки сегодня»** `HabitsToday` on the hub: a `GroupedSection` with a `ListRow` per active
  Habit, its `leading` a `DoneToggle` «Сегодня «Бег»» that checks it in today (a second tap
  unchecks it, without asking), its subtitle «1 из 2 на этой неделе» / «3 из 8 в этом месяце»
  for a weekly or monthly Habit; then «Все привычки» to `/goals/habits`; with none, «Привычек пока
  нет» in the footer. Stopped Habits are left out.
- **«Привычки»** `HabitsPage` (`/goals/habits`, `GOALS_HABITS_PATH`, back «Цели и сферы»; to Home
  while the switch is off): each active Habit a `GroupedSection` of its own, named by the Habit,
  with its `ListRow` (the name, «Серия: 5 дней»), which opens an `ActionSheet` «Остановить» /
  «Удалить», and its `HabitWeekGrid` «Неделя «Бег»» (this week, Monday to Sunday; past days and
  today check in and out with a tap, days to come disabled); then «Остановленные», collapsed
  («Показать» / «Скрыть»), only while some Habit is stopped, its rows offering «Возобновить» /
  «Удалить»; then «+ Новая привычка», with «Привычек пока нет» in the footer while there are none.
  «Удалить» asks «Удалить «Бег»?» with the message «Отметки удалятся.», followed, when Goals of
  any year count the Habit (#161, `deleteHabitText`), by «Цель «Полумарафон» сохранит 34
  отметки и дальше будет считаться вручную.» (`goals.habits.deleteKeepsCheckIns`, plural: its
  Check-ins in its year) or «Цели «Полумарафон», «Бег 2027» сохранят набранное и дальше будут
  считаться вручную.» (`deleteKeepsCounted`); its buttons «Удалить», «Остановить» (an active
  Habit only: stops it instead) and «Отменить». The server turns those Goals into Number Goals
  without a unit (I1 keeps Russian off the server), and the pull brings them; `remove(habit,
  goals)` writes, in the same Outbox batch after the Habit's delete (`writeRows`), the unit
  «отметок» (`goals.habits.checkInsUnit`) for each Goal counting it, so it reads «34 из 100
  отметок». The «Новая привычка»
  sheet (`NewHabitSheet`): «Название» (required), «Сфера» («Без сферы» first and default), «Как
  часто» (`SegmentedControl` «Раз в день» / «В неделю» / «В месяц») and, for a week or a month,
  «Сколько раз» (`SelectRow`, «3 раза в неделю», 1–7 or 1–28; 3 and 4 at first). The server's
  `habit.target_out_of_range` and `check_in.day_out_of_range` show as rejections.

### Departures from spec #151

- **Departures from spec #151**, kept on purpose:
  - The Anchor is each rating row's second line (`subtitle`) in the Monthly review, not the
    section's footer (U13): with nine Life areas, one footer can't hold nine Anchors.
  - «Как часто» is the segments «Раз в день» / «В неделю» / «В месяц» plus «Сколько раз» for a
    week or a month, not «Раз в день» / «N раз в неделю» / «N раз в месяц».
  - A rating can be taken back with «—» (the select's first option), which deletes it.
  - «Как прошёл месяц» leaves out a Habit created after the month and one stopped for the whole
    month with no Check-ins in it.
  - Next year opens for Goals only from 1 November (decided after the spec, 2026-12-20; the spec
    says "this year or next" throughout): only then does the server take a Goal for it (with the
    usual day's leeway, so 31 October too), «Новая цель» offer «Год» (hidden before, the Goal is
    this year's), «Перенести в <год>» show on this year's Goals, and the hub's switcher offer it
    (earlier only once it has Goals). Last year's Goals carry over to this year all year.
  - The server accepts changing a Goal's year (to one a new Goal may have) and a From-habit Goal's
    Habit (another live Habit of the Member's); no screen offers either yet.

### Goals tests

- Tested in `features/goals/goalsSwitch.test.tsx` (with the store upgrade from version 9),
  `features/goals/lifeAreas.test.tsx` (with the store upgrade from version 10),
  `features/goals/areaRatings.test.tsx` (the review, the wheel card, the delete message, the store
  upgrade from version 11; the device date fixed), `features/goals/reviewMonth.test.ts` and
  `shared/ui/wheelGeometry.test.ts`, `features/goals/goals.test.tsx` (the hub's Goals, the sheet,
  the Goal page, a deleted Life area's Goals, the store upgrade from version 12),
  `features/goals/goalList.test.tsx` (the Goal list, By tasks, the delete message, the Home row's
  checkpoint and «Оцените» in the first week, the store upgrade from version 13),
  `features/goals/goalYears.test.tsx` (the year switcher, carry-over) and
  `features/goals/goalRules.test.ts`, `features/goals/habits.test.tsx` (the Habits page, the week
  grid, the sheet, stop, resume and delete, «Привычки сегодня», a deleted Life area's Habits, the
  store upgrade from version 14; the device date fixed) and `features/goals/habitRules.test.ts`,
  `features/goals/goalsFromHabit.test.tsx` (From habit on the Goal page and the hub, «По привычке»,
  carry-over, the Habit delete ActionSheet, the Goal turned into a Number one; #161),
  `features/goals/monthlyReview.test.tsx` (the answers, «Слишком длинно», read-only months, «Как
  прошёл месяц», the archive, the store upgrade from version 15;
  #162), `features/goals/reviewSummary.test.ts` and `features/goals/goalsRows.test.ts`;
  `@/test/goals` has `goalsProfileRow(enabled, areasSeeded?)`, `lifeAreaRow(n, name, more?)`,
  `areaRatingRow(area, month, value)` (its id the UUID v5 the app gives it), `goalRow(n, name, year,
  more?)`, `numberGoalRow(n, name, year, numbers, more?)`, `goalListRow(n, goal)`, `habitGoalRow(n,
  name, year, habit, target, more?)`, `habitRow(n, name, more?)`, `checkInRow(habit, day)` (its id
  the UUID v5 the app gives it), `monthlyReviewRow(month, answers?)` (its id the UUID v5 the app
  gives it), `STARTER_AREAS` and `goalsSwitchServer()` (which seeds the starter set the first time
  on).

## Ideas

«Идеи» (spec #189, tickets #191, #192, #194, #197 and #193), `features/ideas`:

- **Data**: `useIdeas()` → `{load, add(id, authorId, title, details), retitle(idea, title),
  describe(idea, details), move(idea, status), remove(idea)}` on the local store and the Outbox
  (`useSyncedRows('idea', …)`), offline too. `load` is every Idea, newest `lastActivityAt` first,
  then id. `add` sends `authorId` (the session's Member), the trimmed `title`, `details` when not
  blank and `status: 'new'`; until the pull brings the server's copy, `createdAt` and
  `lastActivityAt` are this device's now (`upsertRow`'s `local`), so the new Idea is on top with
  «сегодня». `retitle` and `describe` send only that field (blank details clear them).
  `canChange(idea, memberId)`: its author, while `status` is `new`; the server holds the same rule
  (backend.md "`ideas`"). `move` sends only `status` (an `IdeaStep`: any but `declined`), any
  Member; `lastActivityAt` is this device's now until the pull brings the server's.
  `segmentOf(idea)`: `new`, `active` (`discussing`, `in_progress`) or `closed` (`done`, `declined`);
  `hasStatusBadge(idea)`: `discussing` or `declined`; `stepsOf(idea)`: the four steps, `declined` in
  place of `done` once declined (one table of what each status means). `newIdeaId()` makes the id
  once when the sheet opens. An Idea pulled also has `via` (the Assistant it was suggested through,
  «Claude»; `null` from a device) and `issueUrl` (its issue link, which only an Assistant sets,
  #197); both are absent on an Idea this device made until the pull brings it.
- **Discussion data** (#192): `useIdeaComments()` → `{load, comment(idea, authorId, text,
  asksAuthor), decline(idea, authorId, reason)}` (`useSyncedRows('idea_comment', …)`), offline too.
  `load` is every comment, oldest `createdAt` first, then id; `discussionsByIdea(comments)` each
  Idea's, by its id. Both writers make a new id (`newIdeaCommentId()`) and send `ideaId`,
  `authorId`, the trimmed `text`, `asksAuthor` and `declines`; `createdAt` is this device's now
  until the pull brings the server's. A comment pulled also has `via`, as an Idea (#197). `decline`
  sends only a comment with `declines: true`, never a status: the server sets «Не будем» after it,
  and the Idea shows it once the push's pull brings it (offline: once back online).
  `awaitedQuestion(idea, discussion)`: the latest Question to the author while the author has
  written nothing after it (awaiting an answer, computed here, never stored); `canAskAuthor(idea,
  memberId)`: anyone but the author. Comments are never changed or deleted; deleting the Idea takes
  them (a dependent table).
- **Home**: the «Идеи» tile in «Разделы» opens `/ideas`; its `CountBadge` is
  `useAwaitingIdeasCount()`, this Member's own Ideas with an `awaitedQuestion`, hidden at 0
  (ticket #215).
- **The list** `IdeasPage` (`/ideas`, back to «Семья»): «+» in the nav bar (`Button` `icon="add"`,
  named «Предложить идею»); the Ideas as `ListRow`s (the author's `Initials`, the title wrapped,
  «Анна · вчера» as the subtitle: `ideaByline`, «сегодня», «вчера», «3 дня назад» within a week,
  else «12 нояб.»; just the day while the author's row isn't on the device; then
  `ideaRowByline`'s «· 2 комментария», комментарий / комментария / комментариев, nothing with
  none; the orange `Badge` «Ждёт ответа» while a question awaits an answer) opening the Idea;
  the footer about who sees them; then the `primary` «Предложить идею». Above them a
  `SegmentedControl` (`labelHidden`, in a `GroupedSection` of its own): «Новые · N», «В работе ·
  N», «Закрытые» (no count), «Новые» on every visit (component state, not remembered), swiped
  between on touch (`tabs`, #324; with no segments a swipe right goes back); a row of
  a `discussing` or `declined` Idea has the `Badge` «Обсуждаем» / «Не будем» (`ListRow`'s
  `badges`). An empty segment: the `EmptyState` «Новых идей нет» / «В работе ничего нет» /
  «Закрытых пока нет». None at all yet: the `EmptyState` «Идей пока нет. Что хочется улучшить в
  приложении?» with «Предложить идею», no segments. The footer about who sees them shows in both
  too, under the `EmptyState` (a `GroupedSection` with no rows, its footer alone).
- **«Новая идея»** `NewIdeaSheet`, opened through `useNewIdeaSheet(onSent?)` → `{open, sheet}`
  (the list's «+» and «Предложить идею»): `open` makes the id (`newIdeaId()`) once
  per opening, `sheet` is the open sheet to render; it adds the Idea as the signed-in Member, then
  calls `onSent`. A `Sheet` with `doneLabel` «Отправить», `doneDisabled` until
  «Коротко» (`InputRow`) has more than spaces; «Подробнее» (`TextAreaRow`) with the footer «Пишите
  как есть, в двух словах. Детали уточним в обсуждении.». «Отправить» writes and closes at once,
  offline too; «Отмена» drops what was typed. Under that footer (#197), to a Member with an
  Assistant connection, «Или голосом в Claude: «Добавь идею в семейное приложение: …» — она
  появится здесь же.» (the first connection's Assistant: `assistants.useConnectedAssistant()`, on
  `GET /api/assistants`, online only); to one without, a footer `SectionLink` «Подключить
  ассистента» to `ASSISTANTS_SETTINGS_PATH` (`/settings/assistants`, Settings «Ассистенты»);
  offline (unknown), neither. Going anywhere, Settings itself too, closes
  the sheet (`useNewIdeaSheet` keeps the location it was opened at).
- **An Idea** `IdeaPage` (`/ideas/:ideaId`, back to «Идеи»): the title as the large title, `Page`'s
  `subtitle` «Анна · вчера», «Анна через Claude · вчера» when an Assistant suggested it
  (`ideaByline`, the list's rows too; #197). In the nav bar a `NavMenu` «Ещё» with «Скопировать
  ссылку» (#193): `useCopy()` of the Idea's app link, this origin's `/ideas/<id>` (what
  `/grill-with-docs idea <link>` takes, `docs/agents/agentic-workflow.md`); «Статус»'s footer then
  says «Ссылка скопирована» for 3 s, or «Не удалось скопировать ссылку» in red. While
  `canChange`: «Коротко» and «Подробнее», auto-saved (`useAutoSaveText`, the title `required`),
  and the `ConfirmRow` «Удалить идею» asking «Удалить идею „Подарки“ вместе с обсуждением?», which
  leaves for `/ideas` first, then deletes.
  Otherwise the details, if any, as a `readOnly` `TextAreaRow`. «Статус», for every Member:
  `StatusSteps` «Новая», «Обсуждаем», «В работе», «Готово» («Не будем» in its place for a declined
  Idea), asking «Перевести в «В работе»?» / «Перевести», then `move`; the footer «Статус меняется
  тапом по шагу. Если решили не делать — вместо «Готово» шаг «Не будем».». Moved back to «Новая», it
  is its author's to fix and delete again. The sheet of «Готово» also offers the red «Не будем»
  (`StatusSteps`' `alternative`), which opens the `Sheet` «Почему не будем?» with the required
  `TextAreaRow` «Причина» («Готово» disabled while blank, «Отмена» drops it); «Готово» calls
  `decline` and closes at once. A declined Idea moves on by any other step, as any status. Under the
  steps, once an Assistant has set the issue link, the `ListRow` `href` «Issue #123» (`issueLabel`:
  the number after `/issues/` or `/pull/`, else «Issue»), opening it in a new tab (#197).
  «Обсуждение» (#192): a `GroupedSection` of `CommentRow`s, oldest first, each the writer's
  `Initials`, `commentByline` «Анна · сегодня 10:12» («Анна через Claude · …» for one an Assistant
  wrote, #197) («вчера 18:40», else «12 нояб. 09:05»), the text with its web addresses as links; the
  question awaiting an answer tinted with the `Badge` «Ждёт ответа». Under the cell (`below`) the
  `Composer` «Комментарий» / «Отправить», sending with `comment` and clearing, and for a Member
  other than the author the chip «Вопрос к автору», off again after sending; the footer «Пишут оба
  взрослых и Claude от имени подключившего. Вопрос к автору приходит ему уведомлением.».
- **Settings** `NewIdeasSection` (#195 as «Разработчик»; on «Уведомления» since #223, renamed by
  #225; «Предложить идею» left Settings for the «Идеи» tile): an untitled `GroupedSection` after
  the Notifications switch holding the `SwitchRow` «Новые идеи», the New Ideas switch, read and
  saved as the Notifications switch is: the session's `member.developer`, `useAutoSaveChoice` with
  `PATCH /api/members/me` `{developer}`, online only, `memberChanged` updating the session. Its
  footer «Приходит уведомление о каждой новой идее другого взрослого.», replaced while a save
  fails; offline «Нужен интернет, чтобы включить» (turning it off: «…выключить»). While the
  Member's `notificationsEnabled` is off it is `disabled`, keeping its position, with the footer
  «Работает, когда включены уведомления.», and comes back at once when they turn on.
- Tested by `ideas/ideas.test.tsx` (the Home row, the list and its order, the segments, their
  counts, badges and empty states, the sheet online and offline, editing and deleting by the author,
  read-only for the other Member and once not new, the status steps: asking, cancelling, pushing,
  moving back to «Новая», the other Member's move arriving; a rejection's message, the store upgrade
  from version 16), `ideas/ideaDiscussion.test.tsx` (#192: the Discussion in order, commenting
  online, offline and not while blank, the chip only for another Member, awaiting an answer and the
  author's reply clearing it, the other Member's comment arriving, the decline sheet sending one
  comment and no status, cancelling it, the list's counts in every plural form and «Ждёт ответа»,
  the store upgrade from version 17) and `ideas/ideasSettings.test.tsx` (the New Ideas switch on
  Settings «Уведомления», not on Settings itself: on, off, offline, unavailable while
  Notifications are off), and
  `ideas/ideasAssistant.test.tsx` (#197: «через Claude» on the Idea and its comments, «Issue #123»
  and «Issue», none without a link; #193: «Скопировать ссылку» copying the app link, and its
  failure; the sheet's hint with a connection, «Подключить ассистента» without one from the list
  and from Settings, neither offline).

## Lessons

«Занятия» (spec #330, tickets #332–#338 and #341, ADR-0017), `features/lessons`:

- **Data**: `useCourses()` → `{load, finished, due, create(id, course), save(id, changes),
  finish(course), resume(course), remove(id),
  recordPayment(id, courseId, details), correctPayment(id, details), deletePayment(id),
  changeLesson(course, lesson, outcome), addLesson(id, courseId, day), deleteLesson(id),
  saveBreak(id, courseId, days), deleteBreak(id)}`: `load`
  has the current Courses by person, the Children in Home's order, those without a Course left out,
  then the Member's own (`child` `undefined`), in each by name, every Course with the `weekdays` in
  force today and its `standing` today (`courseLessons`, below; `useNow`, so it moves on at
  midnight) and its `payments`. It stays `loading` while there are none and no pull has brought
  them. `create` writes the Course from today and the first version of its schedule in one step
  (`upsertRows`). `newCourseId()` makes the id once when the sheet opens, `newPaymentId()` a
  Payment's. A Payment recorded here is the Member's own until the server says so (`local` fields).
  `save` writes the changed `details` and what becomes of the schedule versions (`scheduleChange`),
  in one step; every version written or deleted is sent with `changedOn`, the device's day (sync.md
  "Courses"). `finished` has the finished Courses
  the same way, with the weekdays of their last day; they are never in `load`, so a screen that
  shows current Courses needs no filter (#337). `due` has the Courses due a Payment today, for Home
  (`useDueCourses`), and doesn't wait for a pull. `remove` deletes the Course; all that belongs to
  it goes on the server, then here with the pull. `changeLesson` takes the
  Lesson as `courseLessons` gave it and what the Member said of it: `held`, `moved` to a day or
  `cancelled`. A scheduled one that is held, or moved back to its own day, has its `lesson_change`
  deleted: only what differs from the schedule is stored. One moved from a day that has no Lesson
  any more (a Break, a new schedule; `hasScheduledLesson`) keeps its change when held: it takes
  place on the day it was moved to, since without the change it would be gone. Moved again,
  it stays a move where the rule counts it (`keepsMove`), so there is still one Lesson once the
  Break is removed; on a day where the rule would drop it, its own one too, it becomes an added
  Lesson in place of the change. Its own day is then checked as any other (`lessonDayError`).
- **The counting rule** (`courseLessons.ts`, pure: no React, store or clock; ADR-0017):
  `courseLessons(records, today)` → `{left, next, past}`: `left` is already paid plus the Lessons of
  every Payment, minus the Lessons that use one up (`usesUpOne`: not cancelled, or still counting)
  and whose day is before `today`, from the Course's first day on, below zero a debt; `next` the
  nearest three from today on, and after them every cancelled, moved or added one; `past` those that
  are over, newest first. A `Lesson` with only its `day` goes as scheduled; the others have
  `movedFrom`, `addedId`, `cancelled` or `stillCounts`. Two may share a day, so what names a Lesson
  is `lessonKey`, never its day. A change is applied to its scheduled day, however often the Lesson
  was moved, and ignored when the schedule has no Lesson there, except one of a Lesson moved away
  before that (#337): to a day before the schedule version, or the finishing, that took the
  scheduled day away, or out of the Break the day is in; cancelled after such a move, it stays too.
  A day of a Break has no Lesson from the schedule; an added Lesson, or one moved there from outside
  the Break, counts. The walk over the days ends at a last version without weekdays, a Break
  without an end or the day a Course was finished on. `scheduleOn(versions, day)` is the schedule
  version in force on a day, the latest that applies by then. Nothing of it is stored or synced. Its
  example cases, `lessons/cases/courseLessons.json` (run by `courseLessons.test.ts`), are run by
  the server's copy of the rule too (backend.md "`lessons`"); a new kind of record or answer is a
  new optional field there, as the file's `_about` says, and the older cases stay as they are.
  `courseLessonsRandom.test.ts` holds the rule beyond them, over random Courses that are the same in
  every run: the server gives the web's answers (`courseLessonsRandom.json`, rewritten with
  `vitest run -u` after a change to the rule), and what a Member says of a Lesson
  (`lessonChangeRows`) changes that one and loses or doubles none.
- **Due a Payment** (`isDue(records, lessons, today)` in `courseLessons.ts`, pure; #338): the latest
  day up to today with a Lesson that isn't cancelled decides. The count on its morning is at most
  `DUE_AT_LEFT` of the Course's `dueAt` (0, or 1 for `LAST_PAID`), no Payment is dated that day or
  later, and the day is after the last ended Break and not before `resumedDay`; never during a Break
  or once finished. So it stays due between Lessons until a Payment, and a later cancelled Lesson
  doesn't end it. The same example cases answer it as `due`.
- **Texts**: `courseRows.ts` has `scheduleText`, «пн, ср, пт» or «без расписания», and `courseIcon`,
  which falls back to the default icon (`study`, blue) for a code this build doesn't know;
  `lessonTexts.ts` has `countValue`, the value of a `ListRow` («6 уроков», orange at `DUE_AT_LEFT`
  or fewer unless the Course is finished, «долг 1» in red), `dueLine`, the second line of its row in
  «Сегодня», `countNumber`, the same beside «Осталось уроков» («6»), and a Lesson's day,
  `nextLessonDay` («Пн, 28 декабря») and `pastDay`, any entry's of the history (with the year when
  it isn't this one); `movedLine` («Перенесён со ср, 30 декабря»), `pastValue` («−1», «отменён»,
  «отменён, −1»); `paymentLine` («Отметил Саша через Claude · 120 €», the name by `throughAssistant`
  of `features/members`, as in Ideas) and `balanceLine` («Осталось 1, станет 9», «Долг 3, станет
  долг 1»). `lessonLimits.ts` has the limits the sheets check, each function given today, and the
  sum as typed (`parseSum`, `sumText`).
- **The list** `LessonsPage` (`/lessons`, back to «Семья»): a group per person, the Member's own
  under «Мои». A Course is a `CourseRow`: its icon, its name, cut on the second line, its weekdays
  and `countValue`; on a day of its Break «перерыв до 10 января» (`courseLine`) stands for the
  weekdays. The last row is «Завершённые» with their number, when there are any. «+» in the nav bar,
  and the button under the text while there is no Course, open «Новое занятие».
- **The form** `CourseFields`, shared by «Новое занятие» and «Изменить»: name, icon, weekdays,
  Package, «Напоминать»; each sheet passes its own rows (`person`, `appliesFrom`, `alreadyPaid`).
  `courseInput.ts` holds its values as typed (`CourseInput`), their check (`inputErrors`) and what
  is saved of them (`detailsOf`).
- **«Новое занятие»** `NewCourseSheet`: the name and «Кто занимается» are required, said under the
  group on «Готово»; the person can't be changed later, on any screen. By default 8 Lessons, no sum,
  €, 0 already paid (below zero: owed) and «на первом неоплаченном уроке». The screens open it
  through `useNewCourseSheet(create, {childId})`; with `childId` that Child is already chosen.
- **On the Child page** `ChildCoursesSection` (#341), «Занятия» between «Медкарта» and «Списки» (the
  routes pass it into `ChildPage` as `lessons`): that Child's Courses from the same `load`, as
  `CourseRow`s, then «Добавить занятие», the only row without Courses, which opens «Новое занятие»
  with the Child chosen. A Course opened here goes back to the Child page (`openedFrom`).
- **Finishing and resuming** (`finishing.ts`, pure; #337): `finishing(course, today)` sets
  `finishedDay`, writes a version without weekdays from the day after (`scheduleChange`), and
  removes the versions and the changes to Lessons after today. A Lesson of a past day moved past
  today becomes a cancelled one on its own day, or without its change it would count there.
  `resuming(course, finishedDay, today)` clears `finishedDay`, sets `resumedDay`, writes the last
  weekdays from today, and ends a Break today is in the day before (one that begins today goes);
  resumed on its last day, the Course keeps that Break. The other Member's device may write versions
  and changes for later days before it knows of the finishing: `courseLessons` gives a finished
  Course no Lesson after `finishedDay`, and `resuming` removes them as finishing does, the versions
  with that day as `changedOn`, or the server would keep those that have applied.
- **«Завершённые»** `FinishedCoursesPage` (`/lessons/finished`, back to «Занятия»): the finished
  Courses by person (`CourseGroups`, as in the list), with their count or debt.
- **«Перерыв»** `BreakSheet`, from its row on a Course: the first day, today at first, and the last
  one, blank while not known; «Удалить перерыв» asks. The row has the Break that isn't over
  (`currentBreak`); an ended one (`endedBreaks`, whose last day is before today) is a row of
  «История» instead, never in both, and opens the same sheet to change its days or delete it. Given
  days that aren't over yet, it moves to the row; beside another such Break the server refuses it
  (`course_break.exists`). `breakText` writes the row: «2–10 января», «с 2
  января», never with the year.
- **«Изменить»** `EditCourseSheet`, from the nav bar of a Course: only the fields changed there are
  saved, so the other Member's change made meanwhile to another stays. It shows the
  schedule's last version, one still to come with its day «Действует с». Weekdays other than those
  in force today show that day, today unless changed, up to a year ahead. `scheduleChange.ts` says
  what is written: the version from that day, none staying after it (a shown one still to come
  moves); the weekdays in force today chosen again only delete those still to come. A version that
  already applied always stays. A finished Course's form has no schedule. «Завершить занятие», or
  «Возобновить занятие», does so at once, without the other changes made in the form. «Удалить
  занятие» asks, then goes where the back link does.
- **A Course** `CoursePage` (`/lessons/:courseId`, back to «Занятия», or to the Child page it was
  opened from): the whole name, and under it whose it is and its weekdays; «Осталось уроков»; the
  primary «Добавить оплату»; `NextLessonsSection` «Ближайшие уроки», which ends with «Добавить
  урок», its only row without Lessons; «Перерыв»; `HistorySection` «История», the
  last 10 entries and «Показать все», which opens the rest in place. An empty history is not on
  the screen. A finished Course says «завершено» after its weekdays and has neither «Добавить урок»
  nor «Перерыв». The entries are `courseHistory(past, payments, endedBreaks)`
  (`courseHistory.ts`), a union by `kind`, newest day first, a Break by its last day: a past Lesson
  with `pastValue`, a Payment with «+8», who recorded it and the sum, if any, an ended Break
  «Перерыв, 2–10 января» (`endedBreakText`; a year that isn't this one is said, as in the other
  rows, once for two days of it) without a value, as it changes no count. On one day a Break stands
  above a Lesson and a Lesson above a Payment; two Breaks, or two Payments, go by id. A finished
  Course has its ended Breaks there too; its sheet takes a first day only up to the Course's last
  one, and any last day it takes otherwise. One given days that aren't over yet there is on no
  screen until the Course is resumed. A new kind of entry is a new member of the union and its row.
- **«Оплата»** `PaymentSheet` (#334): the number of Lessons and the sum from the Package, today;
  from a Payment in the history, the Payment's own, with «Удалить оплату», which asks. «Сумма» only
  when the Course has a usual one or the Payment has one; emptied, there is none. The day is from a
  year ago to today, but a Payment keeps the one it has. The line under the rows follows the number.
- **A Lesson** `LessonSheet` (#335), from a row of either section, titled with its day: «Состоится»
  («Прошёл» once the day is over), «Перенести» with «Новая дата», or «Отменить» with «Списать урок»,
  off at first. A Lesson cancelled on the day it was moved to stays there; «Перенести» with that day
  brings it back there, «Состоится» to its scheduled day, or there too once that one has no Lesson
  any more. An added one also has «Удалить урок»,
  which asks. `AddLessonSheet` «Добавить урок» has the day only, today at first. Both take a day
  from the Course's first to a year ahead, of a finished Course to its last (`isLessonDay`),
  as does the first day of a Break; `lessonDayError` says which of the two is wrong, also when the
  other Member finishes the Course while the sheet is open.
- Tested by `lessons/lessons.test.tsx`, `lessonsCount.test.tsx`, `payments.test.tsx`,
  `courseEditing.test.tsx`, `lessonChanges.test.tsx`, `breaks.test.tsx`, `finishing.test.tsx` and
  `childCourses.test.tsx` (the Child page); the rows to seed and the readers of a Course's screen
  come from `@/test/lessons`.

## Links

«Ссылки» (spec #235, ticket #262), `features/links`; a Trial Module on Home
([Trial Modules](#home-дети-and-the-child-page)).

Tested by `links/links.test.tsx`, `links/folders.test.tsx`, `links/folderMute.test.tsx`,
`links/linkPreviews.test.tsx`, `links/linkDownloads.test.tsx`, `links/linkSearch.test.tsx`,
`links/linkAddress.test.ts` and
`links/descriptionLine.test.ts`.

### Links data and rules

- **Data**: `useLinks()` → `{load, folders, offered, add, change, move, remove,
  addWithVideo, askForVideo, askForPage, downloads, removeVideo}` on the local store and the Outbox,
  offline too (but `addWithVideo`, `askForVideo` and `askForPage`); `folders` is `useFolders()` →
  `{load, create, change, remove, setPinned, setMuted}`, each Folder with `pinned` and `muted` (the
  Member's own `folder_pin` and `folder_mute` rows). `load` stays `loading` until a pull has brought
  the Folders (`useTablePulled`), so a device just updated doesn't say there are none. Folders come
  pinned first, then by name; Links newest first, each with its `folder`; one whose Folder isn't
  here is left out. `add` keeps `creatorId` and `createdAt` as local fields until the server's copy
  replaces them; until then (a row without a `version`) the Link is above the others.
- **The Folder offered** for a new Link (`offered`): the one last saved into, `last_folder`; if it
  is gone, the Member's starting Folder, else the first shown; `null` without any, `undefined` until
  read. `add` writes the local `last_folder` row itself (`upsertRow`'s `records`), so it holds
  offline and once that Link is deleted, as on the server. `links.Links.folderToOfferFirst` is the
  same rule on the server. A Folder's own «+» offers that Folder instead.
- **Rules kept on both sides**: `linkAddress.ts` (`addressProblem`; `fullAddress`, on the web only,
  adds the «https://» left out of «youtu.be/dune» before saving; `linkSource`: Instagram, YouTube,
  Telegram, Threads or any site by its host; `sourceName`, the host, but «Instagram», «Telegram» and
  «Threads» for every host of theirs), `foldersFor` (where a Link may go: the other Member's never
  from a Shared Folder into a Private one), `findLinks` (the title and description shown, note,
  address, and the Kept page's author and texts, ignoring case and ё/е; both sides run
  `shared/cases/linkSearch.json`), `shownTitle` (the Members', else the page's, else «Видео» without
  an address), `shownDescription` (the Members', else the page's, #281), `change` (a title or
  description equal to the page's, or empty, is saved as `null`, none of the Members' own, #282),
  `shownName` (the title shown, else note, else address).

### «Ссылки», a Folder and a Link

- **«Ссылки»** (`LinksPage`): a `SearchField` over every Link, «Закреплённые» and «Папки» with
  «Новая папка» last. What is found takes the Folders' place, each result naming its Folder; the
  text is in the address (`?q=`), so back from a Link finds it again. The Kept pages (#316) are
  read and made keys (`useKeptPageKeys`) once, when a search begins, not at every letter; «Ничего не
  нашлось» waits for them; if this device can't read them, the search goes by the Links alone. The
  results follow the field by `useDeferredValue`, so a letter that finds hundreds never holds up the
  next. With no Folder, an `EmptyState` offers to make one.
- **A Folder** (`FolderPage`): its Links; «+», and in «⋯» its Pin, on a Shared one
  «Без уведомлений» (its Mute; «Включить уведомления» once Muted, #264), and «Настройки папки»
  (`FolderSettingsPage`: name and icon for anyone who sees it, Visibility and deleting only for the
  Owner; the question counts the Links that go with it).
- **A Link** (`LinkPage`): «Открыть» opens the source in a new tab; title, description and note
  each auto-saved; the address is fixed, so it has no field (#280); «Папка» moves it, and back then
  leads to the new Folder; who added it (`memberByline`). One that is gone, or moved out of sight,
  says so (`LinksMissing`).
- **«Новая ссылка»** (`useNewLinkSheet`): only the address is required, or «Видео с телефона»
  instead. The Folder offered is the one from when it opened: a pull meanwhile doesn't switch it,
  and if it goes, «Папка» says «Выберите папку» and «Готово» waits for a choice, so a private Link
  never lands in a Shared Folder unseen. Without any Folder its row «Новая папка» makes one, and the
  Link goes into it.
- **Descriptions** (#281): a `LinkRow` shows one line of `rowDescription` (`ListRow`'s `excerpt`)
  between the name and the source, nothing without one. While title and description are both the
  page's, that is how the text goes on after the title (`descriptionLine.ts`, which knows the shapes
  the server's `PageTexts` makes; both run `shared/cases/pageTexts.json`), and nothing when the
  title says it all; with a Member's own title or description, and for «Автор: …», the description
  from its start. A Link's screen has all of it, «Описание», between «Название» and «Заметка», also
  empty, but never on a video from a phone; it and «Заметка» are one line high until filled
  (`TextAreaRow`'s `labelShown`, measured in Chrome by the screenshot `link-address-only`).
- **Editing the title and description** (#282): both fields hold the text shown, not a placeholder.
  Clearing one shows the page's again (`useLinks().change` resolves with the text then shown), also
  offline. The page's text arriving meanwhile shows in a field with nothing typed
  (`useAutoSaveText`). Only a phone's video has a placeholder in «Название», «Видео». Tested by
  `linkDescriptions.test.tsx`, the hook by `shared/ui/autoSave.test.tsx`.
- **Previews** (#263): `pageTitle`, `pageDescription` and `pictureId` come with the pull some time
  after the Link is saved. `LinkPicture` is the picture of a row and of
  «Открыть»: `GET /api/links/pictures/<id>` as a plain lazy image over the source's icon, never kept
  on the device, so offline the icon shows.

### Kept videos and downloads

- **Kept videos** (#267): a Link with `videoId` plays it at the top of its screen (`VideoSection`,
  the kit's `VideoPlayer`): a plain `<video>` on `/api/links/videos/<id>`, which asks for byte
  ranges itself; the service worker answers nothing under `/api`. Without a
  [Device copy](#device-copies)
  nothing is kept on the device.
  When the player fails, `api.checkFile` asks for one byte to tell «нужен интернет» (the player is
  back with the connection) from «Видео недоступно» and from a video this browser can't show (HEVC
  outside Apple's). A row says «· видео».
  - Uploading, only as a new Link (`videosApi.uploadVideo`, `useVideoUpload`): online only, by
    `api.upload`, the one `XMLHttpRequest` here, as `fetch` doesn't tell how much has gone out. The
    size and the first bytes are checked before sending. The Outbox goes first (`onServer`), the
    Link comes with the next pull. Closing the sheet stops it.
  - `VideoFields`, only on a Link with a video: its size and «Удалить видео», a push of `videoId:
    null`. A Link without an address (`address: null`, a video from the phone) has «Источник: С
    телефона» instead of «Открыть», is called «Видео» without a title, and only the Link itself is
    deleted.
  - Tested by `linkVideos.test.tsx` (`@/test/linkVideos` fakes the upload); playing and seeking for
    real, in Chrome by the screenshot `link-video` (`playAndSeek` in `screens.mjs` fails when either
    doesn't work).
- **Downloads** (#268, `useDownloads.ts`): the server gets a Link's video by itself and says how far
  it is by `videoState`, which comes with the pull. `VideoDownload` shows it where the video will
  be: «Скачиваем видео…», «Видео скачается позже» (`WAITING_FOR_HOME`, #269: the server was refused,
  the computer at home is next), «Не получилось скачать» with «Попробовать ещё раз», longer than 10
  minutes with «Скачать», too large; `LinkRow` says the same in short. **Nothing for the rest**
  (still looking, no video, a state a newer server has), but «Ищем видео…» for who has just asked.
  «Скачать» is in «⋯» (`LinkMenu`, see [Kept pages](#kept-pages)) of a Link the server never tried
  (`canAskForVideo`: saved before, or its video deleted).
  - Asking (`askForVideo`) is online only and sends the Outbox first; offline the screen says it
    needs a connection, and the last known state stays.
  - `downloads` (`useHasDownloader`) is `GET /api/links/videos`'s, kept on the device for offline.
    Without a downloader `load` leaves every `videoState` out, so nothing speaks of downloads; but
    a Threads Link's stays, as the server gets those videos itself (`canGetVideo`, #314). Its
    video comes with the post, so «Скачать» asks for it alone only once there is a Kept page
    whose video was deleted.
  - Tested by `linkDownloads.test.tsx` (`downloaderServer` in `@/test/linkVideos`).

### Kept pages

- **Kept pages** (spec #305, #308, `useKeptPage.ts`): what the server keeps of a Link's page. The
  Link's row has the summary (`pageState`, `keptPosts`, …), for lists: `keptPageMark` is a row's
  «25 постов», a single post's «16 фото» (nothing without pictures), «сохраняем пост», «пост позже»
  (it waits for the home downloader, #317) or «пост не скачался», before a video's mark. The text is
  a row of its own, read only where it is shown or searched: `useKeptPage(linkId)`, over
  `useRowsWith`, which reads by an index.
  - `KeptPageSection`, on the Link's screen under the video: the first post's pictures, the author
    and the first post, by the kit's `CutText` whole up to 8 lines; a longer one, and any thread,
    with «Читать полностью». «Сохранено не полностью» stands under it. While there is none:
    «Сохраняем пост…», «Пост сохранится позже», or «Не получилось скачать» with «Попробовать ещё
    раз» (`askForPage`, online only); nothing for a state it doesn't know.
  - **«⋯»** (#315) is `LinkMenu`, the one place for a Link's entries. «Скачать» gets the video, the
    post (`canAskForPage`: the server says `pageReadable`, and it was never tried or was deleted),
    or both; for a Threads Link without a Kept page only the post, which brings its video. With a
    Kept page: «Скачать заново», under which the old one stays, with «Сохраняем
    пост…», «Пост сохранится позже» or «Не получилось скачать. Осталась прежняя копия.»
    (`gettingAgainMessage`); and «Удалить сохранённое», which asks. `removePage` deletes it through
    the Outbox, so also offline, and clears the Link's summary here at once (the delete's
    `records`). Getting is online only (`useAskForPage`).
  - **An article** (#319, `isArticle`) is what a Link has or may have when its site is no source's
    nor YouTube's (`mayHaveArticle`); a kept one has no posts. «Сохранить текст» in «⋯»
    (`canAskForArticle`) is there only while the server has the trial on: `articles` of
    `useAskForPage`, from `GET /api/links/kept-pages`, kept on the device for offline as
    `useHasDownloader` is (`useServerOffer`). Without it «Скачать заново» and «Попробовать ещё раз»
    of an article aren't there either; reading, searching and deleting stay. The states have words
    of their own («Сохраняем текст…»), and a row says «статья», never its pictures.
    - «Не нашли здесь статью» (`noArticle` of `useAskForPage`) shows only for an answer that came
      while the Link's screen was open, so it is gone with the next visit.
    - The Link's screen has the start of its text, without the title and pictures, and always
      «Читать полностью»; the reading screen has it whole in the kit's `ArticleRow`, without lines
      between its parts.
    - Tested by `keptArticles.test.tsx` (`keptArticle`, `keepsArticles` in `@/test/links`) and
      `shared/ui/ArticleRow.test.tsx`.
  - `LinkReadingPage` has every post whole, from the local store, so also on a cold start offline.
    Back leads to the Link, which keeps where it was opened from (`LinkStateScope`).
  - **Pictures** (#310): a post's `media`, in the source's order, shown by `PostMedia` in the kit's
    `PictureStrip`: over the author on the Link's screen, the first post's only; under each post's
    text on the reading screen (`TextRow`'s `below`). A video shows its cover and opens the source.
    A picture opens full screen (#311), in the kit's `PictureViewer`, among the post's pictures
    without its videos. Which one is open is in the history's state (`useOpenPicture`), a step of
    its own at the same address, so the browser's back leaves only the picture. When it goes while
    open, as the post is got again or deleted, `useLeaveGonePicture` (once a screen) steps back.
    The Link's own video (`linkVideo`, #314), once kept, plays in place of its cover on the reading
    screen (`VideoSection`), alone or in the strip; on the Link's screen it is on top, so not here
    too.
  - **Pictures on the device** (#311, `postPictures.ts`): `usePostPictures()` → `{pictures, want}`
    reads a picture from this device, else from the server (`postPictureUrl`), and then keeps it, in
    a `KeptFiles` of its own, `postPictures` (`family-app-post-pictures`). `want` is called for the
    picture that shows and those beside it, in a strip near the window (`onNear`), so nothing is
    fetched ahead for later. Without Cache Storage it shows all the same.
    - Without a connection or a session, or while the server is being updated (502 to 504), one not
      here yet says «Фото появится, когда будет интернет». It is tried again when the server is
      reachable, and after 5 seconds doubling to 5 minutes. Any other failure: «Фото недоступно».
      Which failures only wait is in `connection.ts`, for Device copies too.
    - `PostPictureKeeper`, mounted beside every screen in `app/routes.tsx`, drops those no Kept page
      of the Member names, from `usePulledRows('kept_page')`, so none before a pull has brought
      them. A Link takes its Kept page along, here too. All go on logout and as another Member logs
      in, with every other kept file. The pictures of previews are never kept.
  - «Описание» is hidden while there is a Kept page, unless a Member wrote their own or is writing
    it.
  - The posts are shown as text only (`LinkedText`): markup in them is seen, never run.
  - Tested by `keptPages.test.tsx`, `keptPageMenu.test.tsx`, `postPictures.test.tsx` and
    `postVideo.test.tsx` (`keptPage`,
    `keptPicture`, `asksForPages` in `@/test/links`, `layOutLines` in `@/test/textLines`, and
    `layOutStrips` in `@/test/pictureStrip`, as jsdom has no layout), `shared/ui/CutText.test.tsx`
    and `shared/ui/PictureStrip.test.tsx`; swiping for real, in Chrome by the screenshot
    `link-post-video-cover`. Full screen: `pictureViewer.test.tsx`,
    `shared/ui/PictureViewer.test.tsx` and, swiped and zoomed in Chrome, the screenshot
    `link-picture-viewer`. On the device: `devicePictures.test.tsx` (`@/test/postPictures`,
    `@/test/nearWindow`).

### Device copies

- **Device copies** (spec #290, `deviceVideos.ts`): the videos a Member saved on this device, and
  the queue of those to be saved, one for the whole app. `DeviceVideoKeeper`, mounted beside every
  screen in `app/routes.tsx`, runs it. Never synced; the server isn't told.
  - **In pieces.** `deviceVideos` (`@/shared/files`, a `KeptFiles` of its own,
    `family-app-device-videos`) keeps pieces of 2 MB at most, each fetched as a byte range and
    stored as it arrives, under `/device-videos/<video id>/<first>-<last>-of-<size>`. The addresses
    alone say whether a copy is complete (`completeVideos`) and what is missing (`missingPieces`);
    there is no flag beside them, as iOS may drop the cache. `videoPieces.ts` has the rules, pure.
  - **The queue** is in `localStorage`, so it goes on after a restart. Without a connection (or a
    session, or while the server is being updated: 502 to 504) it is `paused` and tried again when
    the server is reachable or the app comes to the foreground, or after 5 seconds doubling to 5
    minutes. No room, or another failure, ends that video only; what is left of a failed save is
    kept for «Попробовать ещё раз» and dropped at the next start. One tab saves at a time (a Web
    Lock); the others follow the queue by its `storage` event, without the per cent.
  - **Playing**: `VideoSection` plays `/device-videos/<video id>` when the copy was there as the
    Link was opened; only the service worker answers that address (see PWA). A copy that fails is
    dropped and the server's plays. Without a service worker in control (`useCanKeepVideos`) nothing
    is offered for saving, and the server's plays.
  - **It goes with its video**: `keepOnly` drops what no Link of the Member names, from
    `usePulledRows('link')`, which is `undefined` until a pull has brought the Links, so none is
    dropped by mistake. Logout drops all, after a warning (`ProfilePage`), and so does another
    Member logging in on this device (`claimLocalStore`), with every other kept file.
  - **Where it shows**: `DeviceVideoRows` on the Link's screen, a mark on `LinkRow`, and Settings
    «Видео на устройстве» (`DeviceVideosPage`), whose row shows the size of all, only with any.
  - Tested by `deviceVideos.test.tsx`, `deviceVideosPlaces.test.tsx` (`@/test/deviceVideos`: a
    service worker in control, a server that gives ranges), `videoPieces.test.ts` and
    `deviceVideoPlayer.test.ts`. No test plays one on an iPhone: that is checked by hand.

## Recipes

«Рецепты» (spec #218, tickets #252, #253, #255, #256), `features/recipes`, a Trial Module:

- **Data**: `useRecipe(id)`, one Recipe with the ways to change it, over `useRecipes()` → `{load,
  add(id, name, source), setText, setNumber, setMakeAhead, setFavourite, setIngredients, setSteps,
  setCover, removeCover, remove}` on the local store and the Outbox (`useSyncedRows('recipe', …)`),
  offline too. `load` is newest `createdAt` first, then id; until the pull brings a new Recipe back
  its `createdAt` is this device's now and it is in «Сохранённые» (`upsertRow`'s `local`).
  `setIngredients` and `setSteps` send the whole list, and nothing when it is the same: a list is
  one field, so sending it needlessly would undo the other Member's change.
- **Limits** (`recipeLimits.ts`): what the server takes of each field (backend.md "`recipes`"),
  checked before saving and thrown as the `ApiError` it would answer, so the rows show the usual
  messages. An Ingredient's amount left as the sheet showed it stays exactly as stored.
- **Comparing Ingredient names** (`@/shared/ingredientNames`, as `lists` uses it too):
  `ingredientKey(name)` ignores case, spaces around and ё/е. It is the only rule: use it wherever
  two Ingredient names are compared, and in the search of Links (`findLinks`). The server's
  `ItemNames.key` runs the same cases (`shared/cases/ingredientNames.json`).
- **The list** `RecipesPage` (`/recipes`, back to «Семья»): a `SegmentedControl` «Сохранённые» /
  «Избранные», kept on the device (`recipesTab.ts`) and swiped between on touch (`tabs`, #324).
  «Сохранённые» are `ListRow`s with the minutes;
  those with nothing but a name and an http(s) link (`isOnlyLink`) are last under «Не разобраны».
  «Избранные» is a `PictureGrid`. Every picture, the rows' small ones too, is
  `RecipeCover`: the cover, else the kit's `DefaultCover` by the Recipe's id.
- **Search and filters** (`recipeSearch.ts`, `fits`; `list_recipes` follows the same rules, and both
  run `shared/cases/recipeSearch.json`): the text, by `ingredientKey`, in the name or
  an Ingredient's; «До 30 мин» (never one without minutes) and «Заготовка»; all together, the same
  for both tabs, not kept. A tab with no Recipes shows neither; nothing found says «Ничего не
  нашлось». Adding a Recipe goes to «Сохранённые» and clears them, so it is in sight.
- **A Recipe** `RecipePage`: the cover, «В избранные» / «Убрать из избранных», then only what it
  has; with only a name, «Заполнить рецепт ›». The servings stepper is this screen's own state,
  starting over when the stored servings change: `amountFor` (`amounts.ts`) rescales what is shown,
  never what is stored. Grams and millilitres go to whole numbers, kilograms and litres to
  hundredths, anything else to halves, never to zero; at the stored servings the amounts are as
  stored. No servings, no stepper; servings without Ingredients are a plain row.
- **«В покупки»** `ToShoppingSheet` (#255), offered with at least one Ingredient, over
  `useToShopping(recipe)`: each name once, in «Купить» or «Обычно есть дома» (collapsed), and the
  Shopping list, the one a Recipe last went to from this device (`recipeShoppingList.ts`, kept on
  adding), else the only one, else none: the Member chooses («Не выбран»), and until then «Добавить»
  is disabled while anything is ticked. A name open on the List is a plain row «уже в списке»; what
  the Member ticked stays when the List changes. «Добавить» makes one batch (`writeRows`): the names
  whose group changed, then the Items, each with its link to the Recipe; a name under «Купить» that
  is open there already gets only the link. A `Toast` on the Recipe confirms it. With nothing to add
  or link but a changed choice, the button is «Готово»: it only remembers the choice, with no
  `Toast`. With neither it is disabled; closing the sheet remembers nothing.
  - `useUsuallyAtHome()` reads and writes `usually_at_home`; `undefined` (the sheet says
    «Загрузка…») until `useTablePulled`, since without the Defaults everything looks like something
    to buy (S8).
  - `useShoppingLists()` (`features/lists`) → `{lists, isOpen(listId, name), isLinked(listId, name,
    recipeId), writes(listId, recipeId, names)}`: all a Recipe needs of the Shopping lists. `writes`
    skips open names, opens a bought one again, and gives each the Category the name last had in the
    List: the Item history's `categoryId`, or, later than that, the Item this device last added,
    renamed, moved or opened again and hasn't pulled back (`placedHereAt`, never sent). A Category
    that is gone is none. An Item changed and deleted before the device is back online is forgotten
    until the server's history arrives.
- **«Из рецептов»** `RecipeChips` (#256): above a Shopping list, a chip per Recipe with an open Item
  there, by name. `ListPage` takes it as `aboveShoppingList`, so `lists` knows nothing of Recipes;
  `app/RecipesModule.tsx` renders it only with the Module on. × works at once and offline, and a
  `Toast` offers «Отменить» until it is closed, or the next ×, or the screen is left.
  - `useRecipesOnList(listId, savedIds)` (`features/lists/itemRecipes.ts`) → `{recipeIds,
    takeBack(recipeId), restore(taken)}`. `takeBack` sends only the deletes of the links. Items that
    are not `typed` and have no other link to one of `savedIds` (the Recipes not deleted) go from
    this device (`RowForget`); the server takes them back too, or sends back one it knows another
    reason for (sync.md "Items' links to Recipes"). `restore` links an Item whose name was typed
    again meanwhile instead of adding a second one, unless the one taken back has a Description.
  - Typing the name of an open Item on a Shopping list sends `typed: true`, always (`RowWrite`'s
    `always`): this device may not know that it is a Recipe's.
- **Its form** `RecipeEditPage`: fields auto-saved one by one; `EntriesSection` for the Ingredients
  and the steps alike (a sheet to add or change, «Изменить» to reorder and remove, after asking);
  «Удалить рецепт» asks, leaves for `/recipes`, then deletes.
- **Covers** (#253, ADR-0016): the Recipe's `coverId` comes through sync, the picture doesn't.
  - `CoverKeeper` (over `useCoverIds()`), a child of `AuthGuard` in `routes.tsx`, runs while a
    Member is logged in and has the Module on (`on`, from `app/RecipesModule.tsx`), on any screen:
    turning it on starts the fetching, turning it off stops it and keeps the covers already here.
    `keepCovers()` fetches the covers Recipes name and the device hasn't got, one at a time, one on
    show first, and forgets those no Recipe names. A fetch that failed is tried again once the
    server is reachable, and after 5 s doubling to 5 min.
  - `recipeCovers` (`@/shared/files`, a `KeptFiles`) is their own cache, `family-app-recipe-covers`,
    beside `openedDocuments`: what one forgets never touches the other. A picture whose download
    ends after a logout isn't kept.
  - `useCoverPicture(coverId)` (`coverPictures.ts`) reads the kept picture into one object URL,
    shared by all screens until no Recipe names the cover. It never asks the network.
  - `CoverSection`, first on the form: «Фото» uploads the chosen photo at once (`setCover`:
    `onServer`, online only, S4), «Убрать фото» asks and clears
    `coverId` through the Outbox, offline too. `COVER_TYPES` names JPEG and PNG only, so an iPhone
    turns a HEIC photo into a JPEG as it is chosen.
- Tested by `covers.test.tsx` (all of covers), `recipes.test.tsx` (the Module, the tabs, adding,
  offline, the store upgrade), `recipe.test.tsx` (the screen, the stepper, the form, deleting, two
  devices), `toShopping.test.tsx` (the sheet, what it learns, the Category, offline, and the cases
  of `shared/cases/toShopping.json`), `recipeChips.test.tsx` (the chips, × in every mix,
  «Отменить»), `recipeSearch.test.tsx`, `amounts.test.ts` and `usuallyAtHome.test.ts`.

## PWA

All PWA configuration is in `web/vite.config.ts` (a second TS config file imported from it triggers
a Vite native-config-loader warning).

- **Manifest**: `name` / `short_name` from `app.name`, `lang: ru`, `start_url` and `scope` `/`,
  `display: standalone`, theme and background `#f2f2f7` (the light `background` token).
- **Icons**: generated at build time by `pwaAssets` (`@vite-pwa/assets-generator`, sharp) from the
  single source `web/public/icon.svg`: 64/192/512, maskable 512, `apple-touch-icon` 180, favicon.
  No PNGs are committed. The house is the accent `#0062cc`; maskable and Apple icons are padded on
  white. `injectThemeColor: false`: `index.html` has its own `theme-color`, switched by the theme
  script.
- **iOS meta tags** in `web/index.html`: `apple-mobile-web-app-capable`, `mobile-web-app-capable`,
  `apple-mobile-web-app-status-bar-style` (`default`: an opaque status bar above the page;
  `black-translucent` let iOS 26+ blur the nav bar's buttons), `apple-mobile-web-app-title`,
  `viewport-fit=cover`.
- **Service worker** (`sw.js`, registered by the injected `registerSW.js`): our own worker,
  `web/src/serviceWorker/sw.ts`, built by `vite-plugin-pwa` with `strategies: 'injectManifest'`
  (which injects the precache list into `self.__WB_MANIFEST`; Workbox modules `workbox-core`,
  `-precaching`, `-routing` are bundled in). It precaches the built shell
  (`**/*.{js,css,html,svg,png,ico}` + manifest), caches nothing while it runs, plays the Device
  copies of videos (`/device-videos/<video id>`, `deviceVideoPlayer.ts`: byte ranges answered from
  the pieces the app keeps, read one at a time; see [Links](#links)), and falls back to
  `index.html` for navigations except the server's own paths (`serverPaths.ts`: `/api`, `/actuator`,
  and for Assistants `/oauth2`, `/.well-known`, `/mcp`). So the shell opens offline, and the API is
  always fetched from the network. `sw.ts` is glue only; its logic is in pure functions next to it,
  unit-tested without a worker (`pushMessages.test.ts`, `notificationClick.test.ts`).
  `serviceWorker/` imports only `@/shared` (lint).
- **Push** (spec #104): a `push` event **always** shows a notification, since iOS revokes the
  subscription of a worker that shows none. `readPushMessage(data, now)` turns the push data into
  title, body and URL; data that can't be read (no data, not JSON, an unknown `type`, missing
  fields) gives «Семья» (`app.name`) with no body, opening `/`. The notification keeps
  `{ url }` as its `data`.
- **Payload contract**: its single source is the example payloads in `serviceWorker/fixtures/*.json`
  (#114), at least one per `type`, plus the cases the texts care about. `payloadExamples.test.ts`
  reads each through `readPushMessage` and checks the text shown; the backend's
  `PushPayloadExamplesTest` makes the server send each one, field for field, so either side drifting
  fails its own test. To change the contract, change the example first, then both sides.
  `pushPayload.ts` holds the worker's types and guards for it. The payload is codes and parameters,
  never texts, with one deliberate exception, the Announcement (below).
  What the examples don't show:
  - Any type: a missing or wrong-typed field gives «Семья»; a field the worker doesn't know is
    ignored, so a new optional field needs no release of its own first. `actorGrammaticalGender` is
    always sent, though the worker still reads `null` as the neutral wording («добавил(а)»).
  - `via` (spec #167): the Assistant a change came through, absent for changes made in the app. The
    worker writes «через <Assistant>» after the name (`push.via`), the verb still in the Member's
    Grammatical gender.
  - `notification`: `itemNames` are the first three added Items in order, and the server decides how
    many are named; `assignedCount` counts the Items assigned to the recipient.
  - `announcement` (spec #120, «Что нового»; the Update summary, spec #219, is this type too): the
    worker shows `title` and `body` exactly as they come, with nothing added (iOS already shows
    «Семья» above it). This consciously breaks spec #104's "codes, not texts": an Announcement is
    hand-written text with nothing to compose, and finished text keeps it readable by any worker
    that knows the type, whatever the text says.
  - `dose` (spec #128): no Medicine name or amount in the payload, so a lock screen shows nothing
    medical.
  - `monthReminder` (spec #151, #163): the worker writes the text from `month`, where the spec had
    the server send it (CODING_STANDARDS I1: no Russian in the backend). A worker from before #163
    shows «Семья» opening `/` for it, so the release is not installed on a 1st (deployment.md
    "Adding an Announcement to a release").
  - `courseReminder` (spec #330, #339): the worker writes the title from `day`, «Сегодня», or
    «Вчера» and the date when it comes late, and the body from the Package, with the debt first when
    `left` is below zero. `childName` is `null` for the recipient's own Course.
  - `idea` (spec #189): the server cuts `text` at 120 characters with «…».
  - `links` (ticket #264): Links added to a Shared Folder. `linkNames` are what the first three rows
    are called, cut the same way; the title counts them («Даша добавила 3 ссылки в «Кино»»,
    «ссылку» for one), the body names them, ending with «…» when there are more.
- **Push texts** come from the `push.*` keys of `ru.json` through the worker's own i18next instance
  (the app's `@/shared/i18n` also loads react-i18next). Added Items are named in quotes when
  `itemNames` holds them all (1–3); more are counted with the names sent («7 товаров: Молоко, Хлеб,
  Сыр…»); additions with assignments are counted («3 задачи, 1 — вам»); assignments alone name the
  one Item or count them. The count nouns are `push.count.<kind>_<plural>` in the accusative (товар
  / задачу / желание); the verbs follow the actor's Grammatical gender as i18n `context`, with
  «добавил(а)» / «назначил(а)» as the neutral form. A Reminder reads «Дом · сегодня в 18:00» (or
  without the time), «вчера» once the device's day has moved on, and the short date further back
  (`shortDay`, with the year when it is another one, as on Item rows).
- **Tap** (`notificationclick`): `notificationClickTarget(data, windows, origin)` picks the
  focused open app window, else the first, and the payload's URL (anything that isn't a path in
  this app becomes `/`). `openScreen(clients, data, origin)` carries it out against the worker's
  `clients` (tests pass fake windows). It navigates that window there (first, so a refused focus
  can't stop it) and focuses it; with no window open, or one it can't navigate (not yet
  controlled), it only opens a new window at the URL. A window already on the screen is only
  focused.
- **Updates**: `registerType: 'autoUpdate'`, and the worker calls `skipWaiting()` and
  `clientsClaim()` itself (the plugin doesn't add them to an `injectManifest` worker). A new worker
  installs in the background and takes over. iOS keeps an installed app suspended instead of closing
  it, so `startAppUpdates()` (`@/shared/pwa`, started in `main.tsx`, #126) brings the new code in
  without a force-close: each return to the foreground calls `registration.update()`, and when a new
  worker takes control of a page that already had one, the page reloads once, at once if it came
  back (or loaded) less than 10 s ago and nothing was touched or typed since, else at the next
  return to the foreground. It never reloads under the Member's hands; offline changes are safe
  anyway in the Outbox. What isn't there yet (a List's delete that can still be undone) holds the
  reload: `holdUpdate()` returns the function that releases it, and until then no update reloads the
  page, not at an unknown address either. Released, it reloads at once if it may by these rules,
  else at the next return. The Member's own reload isn't held. **At an unknown address** (#232)
  there is nothing to lose, so `takeUpdate(address, onNoUpdate)` doesn't wait for that moment: it
  checks for an update at once and reloads whenever the new worker takes over while the screen is
  open, or right away when one took over earlier: its reload is still pending, or it took over while
  the page was loading, before anything listened (`isOutdated`: the worker's `index.html` names
  another script). It reports `none` (no new version, no service worker, offline) or `late` (15 s,
  `UPDATE_WAIT_MS`, the check included). Before reloading, unless for a pending reload, it keeps the
  address in `sessionStorage` (`family-app.reloaded-at`); the page that loads there with the address
  still unknown says `none` without another check, so it can't reload in a loop.
  `scripts/update-flow-test.sh` checks this in a real browser ([Testing](#testing)).
  `cleanupOutdatedCaches` removes old precaches. The backend serves `sw.js`, `index.html` and the
  manifest with `no-cache` and `/assets/**` as immutable.
- Installability was checked with headless Chrome (`Page.getInstallabilityErrors`); Lighthouse no
  longer has a PWA audit.

## iOS and macOS

- An installed Home Screen app has its **own cookie jar**, separate from Safari. The Member logs
  in once inside the installed app even if already logged in in Safari, and logging out in one does
  not affect the other.
- ITP's 7-day cap applies to cookies written by script. The `SESSION` cookie is server-set and
  `HttpOnly`, so it lasts its `Max-Age` (180 days, sliding). If the script-readable `XSRF-TOKEN`
  cookie is gone, the `GET /api/auth/session` at the next launch issues a new one.
- Install on iPhone: open `https://<DOMAIN>` in Safari → Share → «На экран „Домой“» → Add. It
  opens full-screen with the name «Семья».
- Install on a Mac: Safari → File → Add to Dock.
- HTTPS is required for install, the service worker and `crypto.randomUUID()`. A phone on `dev.sh`'s
  network URL (`http://192.168…`) has none of them, nor `navigator.clipboard` or push:
  `vite.config.ts` fills in `randomUUID` there, the rest is tried on the real address.
- A gesture that has set out sideways cancels `touchmove` (a listener with `passive: false`), or
  Safari may start scrolling when the finger drifts down, take the touch over and send
  `touchcancel`. On an iPhone the swipe back worked about one time in five before `SwipeBack` did
  so, with every test and Chrome's touches green. The cause is inferred from the fix: no events were
  recorded on the phone.

## Testing

Shared test helpers (in `src/test/`): reach for these before writing a helper of your own; a
helper a second test file needs moves here.

Run one file with `../scripts/with-toolchain.sh npx vitest run <file>` from `web/`; a test that
fails only sometimes, with `scripts/repeat-test.sh <file> [n]`.

### Test helpers for any screen

| Helper | Use it when |
| --- | --- |
| `renderApp(path, { offline })` (`@/test/renderApp`) | any screen test: mounts the whole app at `path`; render twice for an app restart |
| `syncServer` (`@/test/syncServer`) | any synced data: `seed` rows, `change` as the other Member, read `row`/`pushes`, `goOffline`, `holdPulls` |
| `server` (`@/test/server`) | a non-sync endpoint: `server.use(http.get(…))` for that test |
| `network` (`@/test/network`) | a real loss of signal: every request fails, whatever handler would answer; `answered()` first, when a late answer would undo what the test shows |
| `FakeEventSource` (`@/test/eventSource`) | live updates: `latest().emit('changed', …)`, a dropped connection |
| `reconnect()` (`@/test/syncServer`) | the connection is back after `goOffline()`: the app notices (`online` event) and sends what is waiting |
| `announceChanges()` (`@/test/syncServer`) | the server announces its latest Version on that connection, as after the other Member's commit: the app pulls |
| `UUID_V4` (`@/test/fixtures`) | an id the client made |
| `liveUpdates()` (`@/test/eventSource`) | the live-update connection the app made, opened, to `emit` on |
| `fakePushDevice({permission, answer, subscribedAt})`, `pushServer()` (`@/test/pushDevice`) | a device that can receive push (jsdom has none: without it every test is a device without push): fake `Notification`, `PushManager`, `serviceWorker.ready`; the server's VAPID key and subscription endpoints, recording `posted` / `deleted` |
| `upgradeStoreFrom(version, seed)` (`@/test/olderStore`) | a store-upgrade test: an older store with rows or Outbox operations, then the current one opened over it (lint rejects store versions declared anywhere else) |
| `makeUnreadable(table)` (`@/test/unreadableTable`) | a screen on a device whose store can't read a table: every read of the whole table fails, until `vi.restoreAllMocks()` |
| `anna`, `boris`, `masha`, `petya`, `weight`, `height`, `sessionHandler`, `membersHandler`, `invitesHandler`, `fixtureId` (`@/test/fixtures`) | Members, Children, Child fields, the auth/settings handlers every test needs, and ids for seeded rows |
| `fakeTime(now?)`, `fakeTimeUser()`, `pass(ms)` (`@/test/fakeTime`) | a test with a fake `setTimeout` and `Date`, from `now`: `userEvent.setup()` that moves it on, and `ms` of it passing |
| `swipe(target, { from, by, ms })`, `LEFT`, `touch(target, point, options)`, `backIndicator()`, `revealedDelete()` (`@/test/swipe`) | a finger on the screen, with a fake `setTimeout` and `Date`: a whole swipe right, or left with `LEFT`; one led step by step (`move`, `wait`, `lift`, `cancel`), or a second finger, a mouse or a pen; the circle of a swipe back, «none», «grey» or «blue»; «Удалить» of the row swiped open, or `null` |
| `zoomPage(scale)` (`@/test/zoom`) | the page zoomed in with two fingers, `zoomTo(scale)` to change it; undone by `vi.unstubAllGlobals()` |
| `findMessage(text)` (`@/test/messages`) | the message at the bottom of the screen with this text, to press its buttons |
| `bringToForeground()` (`@/test/foreground`) | the app comes back to the foreground: `visibilityState` `visible` and its event |
| `sheetClosed()`, `press(user, sheet, name)` (`@/test/sheet`) | waiting until no sheet or question is open; pressing a button of the open one |
| `backLink()`, `findTitle(name)`, `navBarButton(name)`, `findNavBarButton(name)`, `openNavMenu(user, menu)`, `pickFromNavMenu(user, menu, entry)`, `openMoreMenu(user)`, `pickFromMoreMenu(user, entry)` (`@/test/navBar`) | the nav bar of the screen on show: its back link; the screen's large title, waited for; its button `name` (`find…` waits for it); its menu `menu` («Ещё» for «⋯», «Добавить» for «+») opened, or opened and `entry` picked; the same for «⋯» |
| `isAfter(later, earlier)`, `watchPage(look)` (`@/test/dom`) | an order on the screen: whether `later` comes after `earlier` in the document; `look` called on every change of the page, for what shows only for a moment |
| `sectionName(region)`, `sectionNames()` (`@/test/sections`) | a section's name, its `aria-label` or its header's text; the names of the sections on show, top to bottom |
| `type UserEvent` (`@testing-library/user-event`) | a test helper taking `userEvent.setup()`'s result: no local `ReturnType<…>` alias |
| `fakeCaches` (`@/test/cacheStorage`) | Cache Storage (jsdom has none), installed as `caches` and emptied for every test: `cacheNames()`, `urls(name)` |
| `updatingApp({ check, controlled, registered, outdated })` (`@/test/updatingApp`) | the app taking a new version: starts `startAppUpdates` on a `fakePage`, before `renderApp`; `stop()` after the test |
| `fakePage(…)`, the same options (`@/test/updatingApp`) | `startAppUpdates` alone: its `env` on a fake document and service worker (jsdom has none); `newWorkerTakesOver()`, `hide()`, `show()`, `touch()`, `type()`, `wait(ms)`, the recorded `reload` and `update` |
| `readMultipart(request)` (`@/test/multipart`) | an MSW handler reading a `multipart/form-data` upload; `network.ts` encodes a `FormData` body as a browser does (jsdom's `FormData` is not Node's) |
| `dayParts`, `localDay` (`@/shared/dates`, app code) | a `YYYY-MM-DD` day in a test or in code: lint rejects parsing one by hand elsewhere |

### Test helpers by feature

| Helper | Use it when |
| --- | --- |
| `listRow`, `categoryRow`, `itemRow`, `itemHistoryRow` (`@/test/fixtures`) | Lists, Categories, Items and names of the Item history to seed, as the pull sends them, every field at its default; `fields` changes some |
| `childListRow`, `pinRow`, `moduleChoiceRow(module, fields)`, `homeBlockRow(block, fields)` (`@/test/fixtures`) | a Child list of Маша's (`listRow` with her `childId`); a Pin of the Member's to seed; Anna's Module or Home block choice, under the id every device gives it |
| `listIconOf(row)`, `visibilityBadgeOf(row)` (`@/test/listIcon`) | the List icon a row or button shows, as «cart/green» («none» without one); the Visibility badge on it, «private» / «shared» («none» without one) |
| `layOutRows()`, `moveRow(user, name, keys)` (`@/test/sortable`) | a layout for jsdom, every list a column of 44px rows, so the keyboard moves rows of a `SortableList`; moving one with the keyboard |
| `moduleTiles()`, `moduleLabels()`, `moduleTile(name)`, `pinnedSection()`, `pinnedRows()`, `askToDeleteFromHome(user, name)` (`@/test/home`) | Home: the tiles of «Разделы» in order, or their labels, or one live tile's link by name; «Закреплённые»; each of its rows as «icon+badge · text»; a List opened from there and «Удалить» picked in its «⋯», up to the question |
| `expectHomeBlocks(headers)`, `homeChoiceRows(list)`, `homeChoiceSwitch(name)` (`@/test/home`) | Home's blocks by header, top to bottom; on «Главный экран» a list's rows, each «name on» or «name off», and a row's switch |
| `menuEntries()`, `listMenuEntries()`, `confirmDelete(user)` (`@/test/listMenu`) | the entries of the open menu; those of the List menu («⋯» or a List's row), once the Pins are read; «Удалить» in the question on show, also a Link's |
| `leaveHomeAndReturn(user)`, `expectNoToday(pinned)` (`@/test/home`) | Home left for «Списки» and opened again; no «Сегодня» once the List `pinned` shows |
| `todaySection()`, `todayRows()`, `expectToday(rows)`, `tickToday(user, text)` (`@/test/home`) | Home «Сегодня», or `null`; each of its rows as text, «○ » open or «● » ticked, «!» before a red Due date; waiting for exactly these rows; pressing a row's Done toggle |
| `folderRow`, `annasFolder`, `linkRow`, `folderPinRow`, `lastFolderRow`, `folderRows(name)`, `linkRows(name)` (`@/test/links`) | Folders, Links, Folder Pins and the Folder used last to seed; a section's Folder rows as «icon+badge · text», its Link rows as «source · title \| description, if any \| second line» |
| `keptPage(link, author, posts)`, `seedKeptPage(link, author, posts, fields)`, `keptPicture(id, fields)` (`@/test/links`) | a Link's Kept page to seed: its own row (`page`) and what the Link's row says of it (`summary`); both seeded, with more `fields` of the Link's row; a post is its text, or its text and `media`, each a `keptPicture` (by `kind` a video's cover) |
| `keptArticle(link, author, parts)`, `keepsArticles(articles)` (`@/test/links`) | `keptPage` of an article, each part a `kind`, its text and maybe `media`; the server has the trial of articles on (off in every test without it) |
| `takesAsking(path, change)`, `asksForPages()` (`@/test/links`) | the server takes what a Member asks it to get for a Link: the Links asked for, each changed by `change` for the next pull; the same for their pages, each `SAVING` since |
| `layOutLines(perLine)` (`@/test/textLines`) | a layout for jsdom of texts cut after some lines (`CutText`), `perLine` characters a line; `resize` gives them another width |
| `layOutStrips()`, `scrollStrip(strip, place)`, `scrollSlowly()` (`@/test/pictureStrip`) | a layout for jsdom of a `PictureStrip`; moving it as a finger does; from then on a key or a button only begins to move it |
| `postPicturesServer()`, `picturesIn(element)`, `keptPostPictures()` (`@/test/postPictures`) | the pictures of Kept pages for one test, each answered with its id: `requests`, `failWith(status)`, `work()`, `hold()`; the ids of those on show in an element; the ids of those kept on the device |
| `keepAway()` (`@/test/nearWindow`) | `IntersectionObserver` for jsdom, for which everything is near the window; what is watched from now on is far away, until the returned function is called |
| `courseRow(name, fields)`, `scheduleRow(courseId, weekdays, appliesFrom?)`, `paymentRow(courseId, lessons, paidDay, fields)`, `changeRow(courseId, scheduledDay, fields)`, `addedLessonRow(courseId, day, fields)`, `breakRow(courseId, firstDay, lastDay?)` (`@/test/lessons`) | Courses, their schedule versions, Payments, changed Lessons and Breaks to seed, as the pull sends them: Маша's, from 1 December 2026; Payments of Anna's without a sum |
| `setUpLessonsTests()`, `seedCourse(name, {weekdays, …fields})` (`@/test/lessons`) | a «Занятия» test file: before each test it is Friday 25 December 2026, Anna is logged in, with Boris, Петя and Маша; a Course on the server with its schedule from its first day |
| `loadingUnder(title)` (`@/test/lessons`) | «Загрузка…» under this title while the pull is held (`syncServer.holdPulls()`) |
| `openNewCourse(user)`, `choosePerson(user, sheet, who)`, `leftRow()`, `expectLeft(count)`, `expectRows(header, rows)`, `NEXT`, `HISTORY` (`@/test/lessons`) | «Новое занятие» opened, and who is taught chosen in it; a Course's screen: the row «Осталось уроков», waiting for its count, waiting for exactly these rows of «Ближайшие уроки» or «История», each «title \| second line \| value» |
| `ideaRow(title, fields)`, `commentRow(ideaId, authorId, text, fields)` (`@/test/ideas`) | Ideas and their comments to seed, as the pull sends them: Anna's «Новая» Idea, a comment of 20 December; `fields` sets the rest (`authorId`, `via`, `issueUrl`, `status`…) |
| `recipeRow(name, fields)`, `ingredient(name, fields)`, `step(text)`, `recipeRows(section)`, `onion`, `beef`, `salt`, `atHomeRow(name, atHome)`, `itemRecipeRow(itemId, recipeId)` (`@/test/recipes`) | Recipes to seed, as the pull sends them, only a name unless `fields` say otherwise, each newer than the one before; the rows of «Сохранённые» or «Не разобраны» as text; the Ingredients of the tests' «Борщ»; whether a name is usually at home, and an Item's link to a Recipe, each under the id every device gives it |
| `profileSaves(member?)` (`@/test/profile`) | Settings saving the Member's profile: `PATCH /api/members/me` answering with `member` (`anna` by default) and each save's body, kept across saves; returns the bodies received |
| `illnessRow`, `temperatureRow`, `doseRow`, `medicineRow`, `selectedText` (`@/test/medical`) | Medical card rows to seed (Illnesses, Temperatures, Medicine doses, Medicines), each with a fresh id; the chosen option of a wheel |
| `assistantsServer(connections, actions?)`, `MCP_ADDRESS` (`@/test/assistants`) | Settings «Ассистенты»: `GET /api/assistants` with these connections and `hasActions` (`server.ts` answers every test with none), `DELETE /api/assistants/connections/:assistant`, recording `disconnected` and `csrf`, and `GET /api/assistants/actions?page=N` paging `actions` by 50 |
| `goalsProfileRow(enabled)`, `goalsSwitchServer()` (`@/test/goals`) | Anna's Goals switch row to seed, and `PUT /api/goals/switch` writing it on `syncServer` as the server does; `received` lists the bodies |
| `documentRow`, `documentsServer()` (`@/test/medical`) | Documents to seed, and the document endpoints for one test: uploads add the row to `syncServer` and keep the file; `uploads`, `fileRequests`, `keep(document, bytes)`, `failUploadsWith(status, code)` |
| `coversServer()`, `pictureIn(element)`, `coverAddress(id)`, `COVER_CACHE` (`@/test/covers`) | the cover endpoints for one test: `keep(picture)` stores one and answers its id for `recipeRow`'s `coverId`; `uploads`, `requests`, `failUploadsWith(status, code)`, `holdReads()`; which picture shows inside an element (`'default'`, `'none'`) |

### The whole app against fake servers

- Tests sit next to the feature (`<feature>/*.test.tsx`) and render the **whole app**:
  `renderApp(path)` from `@/test/renderApp` mounts the real `routes` and `AppProviders` in a memory
  router and returns Testing Library's result plus `location()` (path + search + hash).
- The API is mocked at the network layer by MSW: `server` from `@/test/server`, handlers added per
  test with `server.use(...)`. `src/test/setup.ts` starts it with `onUnhandledFrame: 'error'`
  (MSW 3's name for `onUnhandledRequest`), which refuses a request without a handler; the app takes
  that for a lost connection, so `@/test/unhandledRequests` also fails the test that made it, naming
  the method and the address.
- The sync API is always answered by the fake sync server `syncServer` (`@/test/syncServer`,
  installed in `server.ts`, emptied after each test). It behaves like the real one (Versions,
  per-field Last write wins, delete wins, tombstones; a deleted row takes the rows that belong to
  it, in `CASCADES`, as the server does: a Child its Child lists, Child field values, Illnesses and
  Documents, a Child field its Child field values, a List its Items, Categories, Item history, Pins
  and Mutes, a Folder its Links, Pins and Mutes, an Illness its Illness events, a Life area its Area
  ratings; and a deleted Life area leaves its Goals in «Без сферы» (`DETACHES`: their `lifeAreaId`
  cleared); a deleted Habit first turns the FROM_HABIT Goals counting it into Number Goals
  (`countManually`, #161); a Child field value is stamped with `recordedAt`, never changes once
  recorded, and is `ignored` for a deleted or unknown Child or Child field; a List made Private
  loses its Items' Assignees; a repeating Item turned Done (created Done or changed), pushed or by
  `change`, loses its Repeat to a new open Item, its next occurrence, counted as the server does
  from the device's date, #87; a Medicine's name is unique ignoring case, `medicine.duplicate` on
  rename while a new one with a taken name is kept deleted and `ignored`, and a deleted one stays a
  row with `deleted: true`, never a tombstone,
  #130): `seed(table, rows)`, `change(table, id, fields | 'deleted')` (the other Member's change),
  `row(table, id)` (the server's copy), `operations(table)` / `pushes` (with `csrf`) / `pulls`,
  `goOffline()` / `goOnline()` (MSW network error), `rejectWhen(op => …)`, `holdPulls()` (returns
  `release`). Tests trigger a reconnect with `window.dispatchEvent(new Event('online'))` and the
  foreground with `bringToForeground()` (a `visibilitychange` after setting
  `document.visibilityState` to `visible`: jsdom says `prerender`).
- `fake-indexeddb/auto` gives jsdom IndexedDB, so the real Dexie store runs; `setup.ts` stops the
  engine and empties the store after each test. Rendering the app twice in one test is an app
  restart: the second render reads what the first left in the store.
- `FakeEventSource` (`@/test/eventSource`) is the global `EventSource` in every test:
  `FakeEventSource.latest()`, `.instances`, `.open()`, `.emit(type, data)`, `.fail()`, `.closed`.
  A live update is `sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }))`
  after changing the fake server; a drop the browser gives up on is `sse.readyState =
FakeEventSource.CLOSED; sse.fail()`. See `features/children/liveUpdates.test.tsx`.
- Every `renderApp` test must mock `GET /api/auth/session` (`sessionHandler({...}).handler`; its
  `calls` counts requests). Every test that renders `/settings/family` must also mock `/api/members`
  and `/api/invites`; `/api/assistants` is answered for every test (no connections).
- Fixtures in `@/test/fixtures`: Members `anna`, `boris`; Children `masha`, `petya` (sync rows, for
  `syncServer.seed('child', …)`); Child fields `weight`, `height` (sync rows, for
  `syncServer.seed('child_field', …)`); handlers `membersHandler`, `invitesHandler`,
  `sessionHandler`.

### Lists tests and store upgrades

- `lists/deletedListUndo.test.tsx`: «Отменить» after deleting a List, with `setTimeout` and `Date`
  faked, and an update of the app waiting for it (`updatingApp`). Other tests that delete a List
  press the message's ⓧ («Закрыть») to send it at once.
- Lists, Items, Categories and Item history tests (`lists/lists.test.tsx`, `lists/items.test.tsx`,
  `lists/categories.test.tsx`, `lists/categoriesScreen.test.tsx`, `lists/itemHistory.test.tsx`,
  `lists/reAdding.test.tsx`, `lists/doneEarlier.test.tsx`, `lists/itemScreen.test.tsx`: the Item
  screen, which also seeds `member` rows for its footer lines; `lists/dueDate.test.tsx`: a todo
  item's Due date on the Item screen and the row, overdue, the order, with the device clock fixed;
  `lists/assignee.test.tsx`: a todo item's Assignee on the Item screen and the row, and what making
  the List Private does to it; `lists/repeat.test.tsx`: a todo item's Repeat on the Item screen and
  the row, and that it goes with the Due date) build their rows inline and seed them with
  `syncServer.seed('list' | 'item' | 'category' | 'item_history', …)`; `items.test.tsx` and
  `categories.test.tsx` also guard the store upgrades to versions 3 and 4 (an unsent operation in a
  version 2 store is still sent), and `dueDate.test.tsx` that a version 5 store from before Due
  dates still sends its unsent operation and its Items take a Due date, and `assignee.test.tsx` and
  `repeat.test.tsx` the same for a version 7 store from before Assignees and Repeats (a new Item
  field needs no store version). A store-upgrade test builds the older store with
  `upgradeStoreFrom(version, async (older) => { … })` (`@/test/olderStore`: the first `version`
  entries of `STORE_SCHEMA`, seeded, then the current store opened over it); `lists/mute.test.tsx`
  (#111) the same for a version 7 store from before Mutes, and `lists/pins.test.tsx` (#214) for a
  version 18 store from before Pins, and `home/moduleChoices.test.tsx` (#234) for a version 19 one
  from before Module choices. The fake server doesn't filter by
  Visibility or check the Child list rules (backend concerns), but deleting a Child there deletes
  its Child lists and their Items, deleting a List its Mutes and Pins, and making a List Private
  there removes the Assignee from all its Items, as on the real server; `change(table, id,
  'hidden')` sends a row as a tombstone without touching the rows pointing at it, as a List the
  other Member makes Private, and a later `change` brings it back.

### Clock, time zone and flaky tests

- Every test runs in one time zone, `Europe/Moscow` (`test.env.TZ` in `vite.config.ts`), on every
  laptop and in CI. `npm run test:next-year` (`TEST_YEARS_AHEAD=1`, `src/test/yearsAhead.ts`)
  runs the suite with the real clock a year ahead; CI runs it too, so a fixture that only works
  before some real date fails a year early. `src/test/clock.test.ts` checks both.
- Async Testing Library rules are lint errors in tests (`eslint-plugin-testing-library`: an
  un-awaited `waitFor` or `findBy`, `waitFor` around a `getBy` instead of `findBy`, side effects
  or several assertions inside `waitFor`): they make a test pass or fail by timing.
- `findBy` and `waitFor` wait up to 3 s, not the default 1 s (`asyncUtilTimeout` in
  `test/setup.ts`): a file's first render with its first pull takes over 1 s on a loaded computer.
- A test that fails only sometimes is fixed test-first: `scripts/repeat-test.sh <file> [n]` red
  (some runs fail), fix, then n/n.
- The device clock: `vi.useFakeTimers({ toFake: ['Date'], now })` in `beforeEach` and
  `vi.useRealTimers()` after (`children.test.tsx` for ages, `doneEarlier.test.tsx` for the Done
  window, whose Done times are built from local dates so the tests pass in any time zone,
  `dueDate.test.tsx` for «Сегодня» and overdue).
- A deep link to a screen renders with an empty store first, so «Такого списка нет» may show for
  a moment before the pull. A test that expects it as the final state fills the store first
  (render the List, wait, `unmount()`, render the deep link: an app restart).

### Queries and what jsdom can't do

- Query by role and label; assert on the Russian text the user sees (T1). Set
  `document.cookie = 'XSRF-TOKEN=…'` to check the CSRF header.
- To test copying, stub `ClipboardItem` (`vi.stubGlobal`) and `navigator.clipboard` (`write`,
  `writeText`) after `userEvent.setup()`, which installs its own clipboard (`invites.test.tsx`).
- jsdom lays nothing out: `test/setup.ts` stubs `scrollIntoView` (a no-op) and `setPointerCapture`
  (`test/pointerCapture.ts`, which `touch` follows); a
  highlighted row is checked by its `data-highlighted` (`reAdding.test.tsx`), the tint by
  screenshots; an overdue Due date by its `data-tone="destructive"` (`dueDate.test.tsx`), the red by
  screenshots.
- Right-click: `user.pointer({keys: '[MouseRight]', target})`, then the `menuitem`. jsdom has no
  `matchMedia`, so `RowContextMenu` treats the pointer as fine there. A long press: `[TouchA>]` on
  the row, 500 ms of fake time, `[/TouchA]` (`rowMenu.test.tsx`); what the browser makes of a held
  finger (scrolling, its own menu, where the tap lands) needs a real one: `rowMenu` in the
  screenshots' `helpers.mjs`, and an iPhone.
- A swipe's own rules (which touches go back, the circle, what is off) are tested in jsdom, with
  `swipe` and `touch` and a fake clock (`app/swipeBack.test.tsx`; between tabs,
  `app/swipeTabs.test.tsx`). What jsdom can't show, the
  browser taking the touch over to scroll or to zoom, needs a real finger in Chrome:
  `holdSwipeBack`, `swipeBackTo`, `swipeToTab`, `scrollWithFinger`, `closeRowWithFinger` and
  `rowActions` in the screenshots' `helpers.mjs`, and an iPhone.
- **The update flow in a real browser**: jsdom has no service worker, so
  `scripts/update-flow-test.sh` builds an old and a new version of the app (the new one with one
  more route), installs the old one in Google Chrome and opens addresses it doesn't know. Run it
  after a change to `shared/pwa`, `serviceWorker/`, the `*` route or the PWA part of
  `vite.config.ts`; CI job `update-flow` and `check.sh` do too. The scenarios are in
  `scripts/update-flow/flow.mjs`.

## Screenshots

What jsdom can't check (layout, touch vs pointer, narrow vs wide, light vs dark, a real finger) is
checked by looking: `scripts/screenshot.sh --out <dir>` runs the app from this checkout and shoots
every route in `scripts/screenshot/screens.mjs` at 390px touch and 1280px mouse, in light and dark.
A change to a screen adds or updates its route there. `--gallery` adds `<out>/index.html` with every
shot; `--date YYYY-MM-DD` (or a route's `date`) shoots as if today were that day, on the device
and the server alike. Options, seed data and route format: `scripts/screenshot/README.md`.
