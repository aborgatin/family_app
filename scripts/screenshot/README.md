# Screenshots

`scripts/screenshot.sh` shoots the web app from this checkout at **390×844 touch** (2× scale) and
**1280×800 mouse**, each in **light and dark**: four PNGs per route. It is how a UI change shows
what jsdom can't check (layout, touch vs pointer, narrow vs wide, theme). It doesn't run in CI.

```sh
scripts/screenshot.sh --out <dir>                    # every route in screens.mjs
scripts/screenshot.sh --out <dir> --only home,child  # just these
scripts/screenshot.sh --out <dir> --changed          # the routes this branch adds or changes
scripts/screenshot.sh --out <dir> --gallery          # and <dir>/index.html to look through them
scripts/screenshot.sh --out <dir> --date 2027-11-05  # as if today were 5 November 2027
```

| Option | Default | Meaning |
|---|---|---|
| `--out <dir>` | required | where the PNGs, `previews/`, `sheets/`, `results.json` and `_logs/` go |
| `--only a,b` | all | route names to shoot |
| `--changed` | off | the routes this branch adds or changes (below), plus those in `--only` |
| `--config <file>` | `screens.mjs` | a `.mjs` (`export default {routes}`) or `.json` screens file |
| `--worktree <path>` | this checkout | the checkout to build and run |
| `--variants …` | all four | `mobile-light`, `mobile-dark`, `desktop-light`, `desktop-dark` |
| `--skip-build` | off | reuse `backend/build/libs/*.jar` instead of `./gradlew bootJar` |
| `--date YYYY-MM-DD` | today | shoot as if today were that day (below) |
| `--gallery` | off | write `<out>/index.html`, a page with every shot (below) |

Output is `<route>--<variant>.png`, and the same shot at half its width and height in
`previews/<route>--<variant>.png`. `results.json` has each shot's final URL, its `preview`, step
errors and console errors (and the `date` of a dated shot); the exit code is 1 if any step failed.
After the steps each shot is checked for two layout faults (`layout.mjs`), reported as step
errors: a page wider than the screen, and fixed elements (tab bar, toast, offline banner) covering
each other. While a dialog is open the second check is off: a sheet covers on purpose.
An agent first looks at the contact sheets, `sheets/<variant>-<n>.png`: up to 8 phone or 6 desktop
screens side by side, each under its route's name, a page longer than the screen cut there and
marked «(cut)». For one screen it views the preview with the Read tool (a quarter of the pixels, so far fewer tokens; a
phone shot is at the screen's own 390 px) and opens the full PNG only for a detail. Several runs
from different checkouts can run at once: every service gets a free port and its own container.

## `--changed`: the routes this branch changed

`--changed` shoots each route whose text in `screens.mjs` differs from the merge base with
`origin/main`, or that uses a constant or helper that does (`changed.mjs`), uncommitted edits
included. So a selector fixed in a shared step is tried in every route that takes that step. It
sees the screens file only: name a route whose screen changed while its steps didn't in `--only`,
and both are shot.

## `--date`: another day

`--date 2027-11-05` shoots as if the run started on that day at **10:00 Europe/Berlin** (mid-morning,
far from either midnight), the clocks running on from there. Both sides agree:

- the backend starts with the profile `screenshot` and `SCREENSHOT_CLOCK_START=2027-11-05T10:00:…`,
  which shift its one `Clock` bean, and with `TZ=Europe/Berlin` (backend.md "Configuration"). The
  scheduler step's minutes count by the same clock. Without `--date` neither is set;
- each browser context installs Playwright's clock (`context.clock.install`) at the same moment, so
  the device's date is that day too;
- the seed's relative days («due tomorrow», «done 6 days ago», the Temperatures and Documents) count
  from it.

PostgreSQL keeps the real clock: the `updated_at` the database stamps is today's.

A route can have a day of its own, `date: 'YYYY-MM-DD'`, for a state only some days show (from
November «Новая цель» offers next year: `goals-new-next-year`); it wins over `--date`, which is the
default for the others. The routes run grouped by day: the default day's first, then for each other
day the backend restarts with its clock there, on an emptied database that is seeded again. In a
step, read the day with `today()` from `helpers.mjs` (the run's now as a `Date`), never `new
Date()`; a value worked out at module load sees the `--date` day only.

## `--gallery`: one page with every shot

`--gallery` writes `<out>/index.html` after the run: every shot, grouped by the routes' `group`
(else the route name up to its first `-`: `list-todo` → `list`), in the routes' order, each labelled
with its route name, its `description` and its own `date` if it has them, and its step error if
one failed. Tabs switch the four variants (the choice is remembered); a click shows a shot full size.
It is plain HTML, CSS and a little JS with relative image paths, nothing from the network, readable
in light and dark: open it straight from disk, or keep the folder together to share it.

## What a run starts and seeds

A fresh `postgres:18` container, the backend jar, and Vite, all torn down at the end (also on
Ctrl-C). Then it seeds through the real API:

- **Анна** `anna@example.com` / `password123`, logged in for every route unless `auth` says
  otherwise; **Борис**, who joined through an Invite.
- Children **Маша** (coral, born 2019-04-12), **Петя** (blue, no birthday), **Соня** (green,
  2022-09-01). Child fields: the Defaults (Вес, Рост) plus «Размер обуви» (text) and «Последний
  визит к врачу» (date). Маша has a value for each of them («Размер обуви» saved twice); Петя and
  Соня have none.
- Lists: Анна's «Супермаркет» (Покупки, three open Items, «Хлеб бородинский» with a Description
  ending in a link, and two Done), «Аптека» (Покупки) — both the Default Shopping lists the
  bootstrap created, filled by the seed, with Супермаркет's Default Categories deleted so it stays
  a list without Categories — «Гипермаркет» (Покупки with Categories
  «Еда» (two open, «Молоко» with a Description, one Done), «Бытовая химия» (empty), then the
  Unnamed category with one Item; three more Items added and cleared, so its Item history has
  names no Item shows),
  «Ремонт» (TODO, Private), «Дела по дому» (TODO, six open: two without a Due date, one of them with the Assignee Борис, one due tomorrow at 15:00 with a Description, a weekly Repeat and the Assignee Борис, one due yesterday with a monthly Repeat and the Assignee Анна and one due today at 00:05, both overdue, one due in 12 days; and four Done: today (it has a Due date with a time and the Assignee Анна), 6, 8 and 40 days ago, so two are in «Выполненные ранее»), «Подарки»
  (Желания, one open and one Done), «Книги» (Желания); Борис's «Гараж» (TODO) and his
  Private «Подарок Анне», which Анна never sees. The Lists without Items show the empty states.
- Child lists, on Маша's Child page: «Школа» (TODO, two open Items and one Done) and «Желания»
  (Желания, one Item). Петя and Соня have none.
- Pins (#214): Анна has Супермаркет and Аптека pinned (the bootstrap's), «Гипермаркет», «Дела по
  дому», «Подарки» and Маша's «Школа»; Борис, who joined before the other Lists, Супермаркет and Аптека.
- Medical cards: Маша's has «ОРВИ» (a Description; four Temperatures two days ago and yesterday,
  one of them without a time; two Medicine doses; the Note «Сходили к доктору» yesterday, without
  a time) and «Отит» (one Temperature 400 days ago). Анна's own card is empty.
- Documents on Маша's card, uploaded through `POST /api/documents` into a folder store under
  `<out>/_logs/documents` (`DOCUMENTS_FOLDER`): «Заключение ЛОРа» (a photo, yesterday, with a
  Description), «Общий анализ крови» (a PDF, 12 days ago), and «Выписка из поликлиники» (400 days
  ago, its row only: the file is missing, so it opens as «Файл недоступен»).
- One active Invite.
- Four Assistant clients registered through `POST /oauth2/register` (the path tokens below).

Browser context: installed Google Chrome (`SHOOT_CHANNEL` to override), locale `ru-RU`,
`Europe/Berlin` (the backend's `TZ` too, so both count today alike), reduced motion, service
workers blocked, clipboard permissions granted.

## Routes

`screens.mjs` holds every screen and state of the app. When a change adds or alters a screen, add
or update its route there, so the next change shoots it too. A route has:

- `name`, `path`. In the path, `{inviteToken}` is the active Invite's token and `{resetToken}` a
  password reset token made with the backend's `reset-password` command; `{claudeClient}`,
  `{chatGptClient}`, `{claudeCodeClient}` and `{codexClient}` are OAuth clients the seed registers
  (claude.ai, chatgpt.com, and loopback Claude Code and Codex) for the consent screen. The backend
  runs with no registration limit (`ASSISTANTS_REGISTRATION_LIMIT_PER_IP`): every `isolate`
  variant seeds, and registers them, again.
- `group`: optional, the heading the gallery puts it under (the Goals routes have one: «Goals:
  hub», «Goals: a Goal», …); without it, the route name up to its first `-`.
- `description`: optional, a line the gallery shows under the name.
- `date`: optional, `YYYY-MM-DD`, the day this route is shot on, at 10:00 (see `--date`).
- `auth`: `member` (default), `loggedOut`, or `fresh` (before anything is seeded, for `/setup`;
  with `isolate: true` each variant starts from an empty database, so its steps may register the
  first Member, as `home-defaults` does).
- `isolate: true` for a route that changes data (creates, deletes, saves): each of its variants
  starts from a freshly seeded database, so the four shots match and later routes see the seed.
- `offline`: `start` (API requests fail from the first one) or `afterLoad` (the page loads, then
  they fail and the browser goes offline, then the steps run).
- `localStorage`: `{key: value}` set before the app starts, e.g. `{theme: 'dark'}`.
- `initScript`: JS run before the app's own code; `helpers.mjs` has `hang(part)` (a request that
  never answers), `noLists` (pulls answer without Lists: «Списки»'s empty state, and
  «Закреплённые»'s hint on Home), `onlyChildren(…names)`
  (pulls answer with only those Children; none: no Children), `noChildFields` (pulls answer
  without Child fields), `pushDevice({permission, subscribed, switchOn})` (a fake Push API in
  each state, for Settings «Уведомления»; `switchOn` also in Анна's saves, for «Новые идеи»), `answerFetch(part, body)` (a request that answers `200`
  with `body` as JSON: `answerFetch('/api/announcements', [])` for «Что нового» with none),
  `updateInstalling` (an installed app whose new version never arrives), `shortenTimer(ms)` (a wait
  of `ms` ends after a second), `failClipboard` and `failFetch(part)` (a request that fails like a lost network: a section's
  error state).
- `fullPage`: default `true`; `false` shoots the viewport only (sheets, dialogs, scrolled states).
- `steps`, run in order: `{click: sel}`, `{tap: sel}`, `{fill: sel, value}`, `{select: sel, value}` (a native `<select>`, by the option's label), `{press: 'Enter'}`,
  `{hover: sel}`, `{waitFor: sel}`, `{scroll: sel}`, `{wait: ms}`, `{eval: 'js'}`, or in a `.mjs`
  file `async (page, ctx) => {}` with `ctx.hasTouch` etc. and `ctx.sql(input)`, which runs psql on
  the database: only for data no screen can make, in an `isolate` route (`toLastYear` in
  `screens.mjs` moves Goals to last year, since next year takes new Goals only from November and
  the screens must shoot on any day). `helpers.mjs` has `editIn(section)`,
  `toSection(section, by)`, `rowActions(section)` (swipe on touch, right-click on mouse),
  `rowMenu(name, scope?)` (a List row's menu: a held finger on touch, right-click on mouse),
  `holdSwipeBack(selector, by, wanted)` (a finger swiping back and still down, the circle `ready` or
  `waiting`), `swipeBackTo(title,
  selector)` (one lifted, which must open that screen; the back link on mouse),
  `swipeToTab(label, selector)` (one to the left, which must choose that tab; a click on mouse),
  `scrollWithFinger(selector)` (a finger that must scroll and not go back),
  `closeRowWithFinger(section, selector)` (a row swiped open, which a swipe right must only close),
  `slowPut(prefix, ms)`, `connectAssistants(…{client, called})` (Анна's Assistant connections
  written in the database with each one's last call, minutes ago, for Settings «Ассистенты»; in an
  `isolate` route), `announcementsArrived(…{id, daysAgo})` (catalog Announcements recorded as
  arrived that many days ago, for «Что нового»; in an `isolate` route) and `today()` (the run's now, `--date` or the route's `date`). Interactions are real Playwright clicks, taps and keys,
  enforced by `scripts/check-screens.sh` (in `check.sh` and CI; its header lists what it rejects).

Selectors are Playwright's, by role and Russian name like the tests:
`role=button[name="Добавить ребёнка"]`, `role=region[name="Дети"] >> role=listitem >> nth=0`.

## Gotchas

- The app runs on `http://localhost:<port>`, not `127.0.0.1`: the backend's cookies are `Secure`,
  which browsers allow on `localhost` only.
- Offline blocks paths starting with `/api/` only. A glob like `**/api/**` also blocks Vite's
  source modules under `/src/shared/api/`, and the page comes out blank.
- A segmented control's radios are visually hidden: click the segment's visible label
  (`role=dialog >> text=Дата`), not the radio.
- Settings has several «Имя» fields: scope the selector to a section or a dialog.
- Native date inputs show the date in the Mac's own region format (`12/04/2019` on an English
  Mac), whatever the page's locale: Chrome on macOS takes it from the system, and neither
  `--lang` nor `LANG` changes it. A Russian iPhone shows `12.04.2019`; that isn't an app bug.
