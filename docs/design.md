# Design

The design brief every screen follows (ADR-0008, spec #35). The look is iOS, in the style of the
iPhone Settings app; the Mac gets the same screens, adapted inside the components. Screens are
built only from `web/src/shared/ui`; a new look is added there first, with a section here.

Code: tokens and base styles in `web/src/shared/ui/theme.css`, the theme script in `web/index.html`,
components in `web/src/shared/ui/`. Architecture: [`frontend.md`](architecture/frontend.md).

## Contents

Read this index, then only the sections for your area (`scripts/check-doc-index.sh` keeps it in
step with the headings).

- [Tokens](#tokens): the colour tokens, light and dark, and how components use them
- [Type](#type): the system font and the iOS type scale
- [Theme](#theme): «Авто», light and dark, the stored choice and the theme script
- [Rules every component follows](#rules-every-component-follows): touch vs pointer, narrow vs wide,
  keyboard and focus, motion, text and names
- [Saving and deleting](#saving-and-deleting): auto-save, spinners, rejected changes, delete with
  undo or confirmation
- [Components](#components): one `###` per `shared/ui` component: AppShell, Page, Button,
  EditButton, Link, Icon, EmptyState, StatusScreen, OfflineIndicator, CenteredPage, Form,
  GroupedSection, ColorChoice, DateRow, FileRow, FileViewer, Sheet, Swatch, Sections, InputRow,
  TextAreaRow, SegmentedControl, TabContent, SwitchRow, CheckRow, SelectRow, ListRow, LoadingRow,
  EditableRow, AddRow, SuggestionRows, DoneToggle, SortableList, SwipeToDelete, MenuChip, NavMenu,
  RowContextMenu, SwipeBack, Initials, Badge, StatusSteps, CommentRow, Composer, IconSquare,
  IconChoice, ChildAvatar, PictureChoice, ConfirmRow, ActionSheet, CardGrid and Card, TileGrid and
  Tile, CountBadge, NewYear, RadarWheel, GoalProgressBar, HabitWeekGrid, TitledSections,
  SearchField, FilterChips, RemovableChips, PictureGrid and PictureCard, RowPicture, SourcePicture,
  CoverPicture, CoverHeader, DefaultCover, StepperRow, WeekdayRow, SumRow, TextRow, ArticleRow,
  CutText, ProgressRow, VideoPlayer, PictureStrip, PictureViewer, Toast, Spinner

## Tokens

Tailwind CSS v4 with the tokens as CSS variables (`@theme` in `theme.css`). Tailwind's own palette,
type scale and fonts are switched off, so only these exist: a colour is `bg-<token>` /
`text-<token>` / `border-<token>`, a size is `text-<size>`. Components never write `dark:`; the
dark theme redefines the same variables. A colour written into code instead (a hex, `rgb(…)` or
`color-mix(…)` in a class or style) is a lint error: it would have no dark value. A new colour is
a new token here, with its light and dark values.

| Token              | Light            | Dark             | Use                                        |
| ------------------ | ---------------- | ---------------- | ------------------------------------------ |
| `accent`           | `#0062CC`        | `#0A84FF`        | things you can act on; how far along something is (`GoalProgressBar`, `StatusSteps`) |
| `accent-fill`      | `#0062CC`        | `#0071E3`        | background of a filled (primary) button    |
| `on-accent`        | `#FFFFFF`        | `#FFFFFF`        | text on `accent-fill`                      |
| `background`       | `#F2F2F7`        | `#000000`        | grouped page background                    |
| `cell`             | `#FFFFFF`        | `#1C1C1E`        | grouped cells                              |
| `cell-pressed`     | `#D1D1D6`        | `#2C2C2E`        | a cell while pressed                       |
| `label`            | `#000000`        | `#FFFFFF`        | text                                       |
| `secondary-label`  | `#6D6D72`        | `#98989F`        | values, hints, section headers, footers    |
| `tertiary-label`   | `#C4C4C7`        | `#5A5A5F`        | chevrons and other non-text decoration     |
| `separator`        | `#C6C6C8`        | `#38383A`        | hairlines between cells, under the nav bar |
| `fill`             | `#E3E3E8`        | `#2C2C2E`        | segmented control track                    |
| `segment`          | `#FFFFFF`        | `#636366`        | the selected segment on `fill`             |
| `bar`              | `#F2F2F7` at 80% | `#161617` at 80% | the nav bar once content is under it       |
| `destructive`      | `#D70015`        | `#FF453A`        | delete, log out, errors                    |
| `destructive-fill` | `#D70015`        | `#E0262B`        | background of the swipe «Удалить» button   |
| `attention`        | `#B84D00`        | `#FF9F0A`        | an orange value (`ListRow`'s `valueTone`)  |
| `attention-fill`   | `#FF9500`        | `#FF9F0A`        | background of an orange `Badge`            |
| `on-attention`     | `#000000`        | `#000000`        | text on `attention-fill`                   |
| `attention-tint`   | `#FFF4E5`        | `#2E2618`        | a row waiting on someone (`CommentRow`)    |
| `overlay`          | black at 35%     | black at 55%     | the dimmed page behind an action sheet     |
| `picture-mark`     | black at 60%     | the same         | behind an `on-icon` mark on a picture      |
| `swatch-edge`      | black at 12%     | white at 18%     | hairline around a colour dot (`Swatch`)    |
| `check-shadow`     | black at 50%     | black at 50%     | keeps the white check on a colour readable |
| `icon-red` … `icon-grey` | see below  | see below        | the square under a white picture (`IconSquare`) |
| `on-icon`          | `#FFFFFF`        | `#FFFFFF`        | the picture on an `icon-*` square          |
| `child`            | the Child color  | the Child color  | a Child avatar's drawing (`ChildAvatar`)   |
| `child-tint`       | Child color 22% on `cell` | Child color 34% on `cell` | the circle under it |
| `child-face`       | Child color 38% on white | same           | the drawing's face                         |
| `hat`              | `#D9202E`        | `#D9202E`        | the New Year hat (`NewYear`)               |
| `new-year-white`   | `#FFFFFF`        | `#FFFFFF`        | the hat's fur, the snow on a `Tile`        |
| `new-year-edge`    | `#B9C7D9`        | `#B9C7D9`        | the line around that white                 |
| `snow`             | `#B4CBE6`        | `#6B7F99`        | the snowflakes (`NewYear`)                 |
| `cover-warm` | `#FFE3C2` to `#F9BD8E` | `#6B4327` to `#3D2415` | `DefaultCover`, decoration only: its warm ground (`-end`: where the gradient ends) |
| `cover-blue` | `#D6E8FA` to `#A3C8EC` | `#2D4A68` to `#18293C` | its blue ground (and `-end`) |
| `cover-green` | `#DCEFD0` to `#A9D2A0` | `#38553A` to `#1D301F` | its green ground (and `-end`) |
| `cover-shadow` | `rgb(60 40 20 / 0.14)` | `rgb(0 0 0 / 0.3)` | under the plate |
| `cover-plate` | `#FFFFFF` | `#ECE6DC` | the plate |
| `cover-plate-well` | `#F3EFE8` | `#DDD5C8` | its middle |
| `cover-cutlery` | `#FFFFFF` | `#CFC8BC` | the fork and knife |
| `cover-tomato` | `#C8402F` | `#B23A2B` | soup, tomatoes |
| `cover-tomato-light` | `#DF5A44` | `#C94F3B` | their lighter part |
| `cover-cream` | `#FFFAF0` | `#FAF3E6` | sour cream, egg white, seeds |
| `cover-yolk` | `#FFB52E` | `#F0A526` | the yolks |
| `cover-leaf` | `#4F9A4A` | `#44873F` | leaves |
| `cover-leaf-light` | `#83BD63` | `#73AA56` | lighter leaves |

Contrast is WCAG AA (4.5:1 for text) in both themes, checked by `shared/ui/theme.test.ts` for every
text/background pair; a new token that carries text or sits under it gets its pair there. The Child
colors are the same in both themes. The three `child*` tokens mix the Child color the element sets
in `--child-color` (`@theme inline`, so they mix where used); `label` (the initial) is checked on
the `child-tint` of every Child color in both themes. Four deliberate departures from the iOS
values: light destructive text is `#D70015` (iOS `#FF3B30` is 3.5:1 on white), light attention text
is `#B84D00` (iOS `#FF9500` is 2.2:1 on white), in dark the filled button is `#0071E3` (white on
`#0A84FF` is 3.7:1), and the swipe «Удалить» in dark is `#E0262B` (white on `#FF453A` is 3.4:1). The
accent is never used for decoration, so it doesn't compete with the Child colours; besides controls
it only marks progress (a Goal's bar, the steps reached in `StatusSteps`).

The nine icon colours colour a picture only (a List icon, `IconSquare`): decoration, so the accent
rule above stands. They are the iOS system colours darkened until the white picture (`on-icon`)
reaches 3:1 on each, WCAG's minimum for a graphic, checked in both themes by `theme.test.ts`:

| Colour   | Light     | Dark      |
| -------- | --------- | --------- |
| `red`    | `#E0302A` | `#E5352E` |
| `orange` | `#D96400` | `#DE6A00` |
| `green`  | `#248A3D` | `#2E9447` |
| `teal`   | `#00808F` | `#00899A` |
| `blue`   | `#1A6FD9` | `#2577E6` |
| `indigo` | `#5452CC` | `#5E5CE6` |
| `purple` | `#9A44C9` | `#A64FD6` |
| `pink`   | `#D6245A` | `#E02D63` |
| `grey`   | `#737378` | `#7C7C82` |

The app icon (`web/public/icon.svg`) is the house in `accent`; maskable and Apple icons are padded
on white. Manifest `theme_color` / `background_color` are the light `background`.

## Type

The system font stack (`-apple-system, system-ui, …`: SF on Apple devices), no web fonts, no
Dynamic Type. The iOS scale in `rem`:

| Token         | Size | Use                                                                                   |
| ------------- | ---- | ------------------------------------------------------------------------------------- |
| `large-title` | 34   | the screen title (bold)                                                               |
| `title3`      | 20   | rare emphasis                                                                         |
| `body`        | 17   | everything by default; `font-semibold` = iOS headline (nav bar title, primary button) |
| `subhead`     | 15   | secondary lines in a row (e.g. an email under a name)                                 |
| `footnote`    | 13   | section headers (uppercase) and footers                                               |
| `caption`     | 12   | badges                                                                                |

## Theme

Light and dark. The default, «Авто», follows the system. A per-device choice is stored in
`localStorage` under `theme`: `"light"`, `"dark"`, or absent / anything else for «Авто» (the
switch is «Тема» on Settings). The inline script in `web/index.html` runs before React
starts, so the wrong theme never flashes: it sets `<html data-theme="light|dark">` and the
`theme-color` meta (`#F2F2F7` / `#000000`), and re-applies when the system theme changes or on a
`storage` event. After changing the stored choice, dispatch
`new StorageEvent('storage', { key: 'theme' })` on `window` to apply it in the same window.

The status bar is `default`: opaque, above the page, not over it. The nav bar pads by
`safe-area-inset-top` (`pt-bar`), plus 1.5rem in the Home Screen app (`display-mode: standalone`):
iOS 26+ blurs the top of a Home Screen app's page over the nav bar's buttons, and neither status-bar
style nor a solid bar stopped it on iOS 27.2.1. The page bottom pads by `safe-area-inset-bottom`,
the sides by `safe-area-inset-left/right`. Components pad with the utilities in `theme.css`:
`px-safe-<n>` (the side inset, but at least spacing `n`), `pt-safe-<n>` / `pb-safe-<n>` (the inset
plus spacing `n`).

## Rules every component follows

- **Touch vs pointer.** With a coarse pointer (`pointer-coarse:`) every target is at least 44×44px.
  With a fine pointer (`pointer-fine:`) spacing is tighter (28px targets for text buttons). Hover
  styles exist only where the device can hover (Tailwind's `hover:` already checks
  `(hover: hover)`).
- **Narrow vs wide.** Content sits in a column at most 640px (`max-w-160`) centred in the window;
  on a phone that is the full width minus 16px margins. Overlays: an action sheet on narrow
  windows, a centred dialog on wide ones.
- **Keyboard.** Everything is reachable with Tab, in reading order. Focus is always visible
  (`focus-visible:` 2px accent outline, offset 2px). Enter saves or confirms, Esc cancels or
  closes.
- **Motion.** No slide between screens; sheets slide up. With `prefers-reduced-motion` all
  animations and transitions are off (global rule in `theme.css`).
- **Text and names.** Every string, including `aria-label`, comes from the i18n file (I2). Icon-only
  controls take a translated `label`, which is their accessible name.

## Saving and deleting

- **Auto-save** for editing what exists: text saves on blur or Enter, a choice saves on tap. Esc
  puts the saved value back. When the saved value changes from elsewhere (a pull, or the server's
  copy after a rejected change), a row the Member isn't editing shows it, also a text field they are
  in with nothing typed yet; what they typed stays. Typed back to what it was, a field saves nothing
  and shows the new value. A spinner appears at the right of the row only after ~400 ms. No success
  toast or checkmark.
- **On failure** the typed value stays; a red message goes in the group footer under the row («Не
  удалось сохранить. Проверьте соединение.») with «Повторить». A change the server rejected later,
  after the sync push, is not a footer line: the screen may be gone by then, so a `Toast` says «Не
  удалось сохранить» once, wherever the Member is. A validation error (an empty name, with
  `required` on `useAutoSaveText()`) shows there and sends nothing. A failed choice goes back to the
  previous value with the same message; a choice that saves online only may say what it needs
  instead when the server can't be reached (`useAutoSaveChoice`'s `offlineMessage`: «Нужен интернет,
  чтобы включить» for the Goals switch). Messages come from `errorMessage()` (I3).
- How: `useAutoSaveText()` / `useAutoSaveChoice()` from `shared/ui` hold all of this. A screen
  gives them the row's `name`, the saved value and a `save(value)` that resolves with the value
  as saved; spreads `input` onto an `InputRow` / `control` onto a `SegmentedControl`; and passes
  `messages={autoSaveMessages([a.failure, b.failure])}` to the `GroupedSection`. Those footer
  lines are about their rows, announced (`alert`), and carry «Повторить»; rows that failed for
  the same reason share one line, whose «Повторить» retries them all. When each row saves in
  its own component (an edit-mode list), the section takes `useRowFailures()` → `{messages,
  report}`, passes `messages` on, and each row calls `useReportFailure(report, name, failure)`
  for each of its auto-saved fields (cleared when the row goes). A one-tap action that saves at
  once without showing a value (the Goals hub's «Включить») takes `useAutoSaveAction({name, save,
  offlineMessage})` → `{run, busy, failure}`. No screen writes its own saving state.
- **Explicit confirm** only for: auth forms (full-width primary button), creating something
  (a «Новый …» sheet with «Отмена» / «Готово», so a half-filled item is never saved), an Illness
  event's sheet and a Payment's, which edit it with the same rows it was recorded with, a Lesson's
  sheet (cancelled or moved with «Готово»), a Course's «Изменить» (saved with «Готово»: a schedule
  change needs its day), a Course's «Перерыв» (its two days go together, #337), and the password
  screen («Готово» in the nav bar).
- **Deleting always asks**, with an action sheet («Удалить „Маша“?» / «Удалить» / «Отменить»),
  whether it starts from a swipe, edit mode ⊖, right-click, «Удалить» in a menu or a «Удалить …»
  row. A full swipe only reveals «Удалить». A List's delete asks too, and also offers «Отменить» for
  7 seconds afterwards, in a `Toast` (#287). Three exceptions: the × on a suggestion
  (`SuggestionRows`) removes the name from the Item history at once, since the name comes back as
  soon as it is used again (#78); the × of a `RemovableChips` chip, which takes Items off a List
  at once and offers «Отменить» (#256); and «Убрать» on a video kept on this device, which loses
  nothing (#290).

## Components

All in `web/src/shared/ui`, exported from its `index.ts` (except `OfflineIndicator`,
`Spinner`, `RowContextMenu` and `LinkedText`, which only other components place; `SuggestionRows`
is exported for the dose sheet's picker, #130). Text fields
share their focus sign (`FIELD_FOCUS`), controls drawn outside `Button` (Composer's chip and
send button, the close of Toast and OfflineIndicator, `CardGrid`'s cards) the one `Button` has
(`CONTROL_FOCUS`, beside it), and rows their hairline (`ROW_SEPARATOR`, part of
`ROW_FRAME`). Feature code uses nothing
else to draw: no raw `button` / `input` / `select` / `textarea` / `form` / `a`, no `className` or
`style`, no UI library (CODING_STANDARDS U1, enforced by lint). The auto-save hooks
`useAutoSaveText()`, `useAutoSaveChoice()`, `useAutoSaveAction()`, `autoSaveMessages()`,
`useRowFailures()` and
`useReportFailure()` are described under
[Saving and deleting](#saving-and-deleting).

Three more hooks keep screens from writing the same state twice:

- `useFooterLines()` gives `GroupedSection` footer lines from error messages, translated:
  `failure(error, retry?)` is a red line about the group (a failed delete; with `retry`, a list
  that couldn't load, with «Повторить»); `form({fields, fieldErrors, formError, hints})` is a red
  line under each field with an error (else its hint), then the form's own failure.
- `useCopy({copied, failed})` is a «Скопировать»: `copy(text)` writes the clipboard, and
  `message` is the footer line saying how it went, `copied` (`announce`) for 3 s or `failed` in
  red (Settings «Ассистенты», an Idea's «Скопировать ссылку»).
- `useEditableList()` holds an edit-mode list's state: spread `edit` onto the `GroupedSection`,
  mark the row `busy` while `deleting` is its id, show `error` with `failure()`.
  `remove(id, last, run)` runs a delete (and leaves edit mode with the last row);
  `attempt(run)` reports any other change (a move) the same way.

### AppShell

The layout route around every screen (`app/routes.tsx`): one content pane, as wide as the window,
on every device (spec #208 keeps the single pane: no sidebar, and no tab bar). Screens never use it
directly. Its `children` float over every screen (the app's `Toast`), and it holds the one stack
every `Toast` shows in and the one `SwipeBack`.

### Page

Every logged-in screen is one `Page`: `title`, optional `back` (`{to, title}` of the previous
screen) and `actions` (the nav bar's trailing slot), then the content. Optional `subtitle`: a
line in `subhead` `secondary-label` under the large title, scrolling away with it (an Idea's
«Анна · вчера»). The back button carries the `LinkStateScope`'s history state, as every link
(see Link).

- The nav bar is sticky. At the top it is transparent; once content scrolls under it, it turns
  translucent (`bar` + backdrop blur) with a hairline. The large title (`h1`) scrolls away with the
  content; when it has gone under the bar, the small centred title fades in.
- Back button: a chevron and the previous screen's title, left. Actions: icon `Button`s or `Link`s,
  right; or the one text `Button` that confirms a screen («Готово» on the password screen),
  disabled until the screen can be confirmed.
- Narrow: full width with 16px margins. Wide: the bar spans the window, its contents and the page
  sit in the 640px column.
- Touch: a screen with `back` can also be swiped back from anywhere, with no code of its own
  (`SwipeBack`; on a screen with tabs, from the first one). The button (`BackLink`, which
  `FileViewer` shares) is what the swipe presses.
- Keyboard: the bar comes first in tab order (back, then actions), then the content.

### Button

Does something. `variant`: `plain` (accent text, default), `destructive` (red text), `primary`
(filled, full width: the one confirm action of an auth form, or the one main action of a screen,
which may stand between its sections, outside any cell). Text, an icon before text (`icon`), or an
icon alone with a translated `label`. `type="submit"` inside a form. `size="small"`: footnote-sized,
for a section footer («Повторить»); it keeps its touch target without pushing the lines apart.
`expanded` marks a button that shows or hides something (`aria-expanded`). Touch: 44px target;
primary is 50px tall. Fine pointer: 28px (primary 36px). Hover dims it; disabled is 40% opacity.

### EditButton

«Изменить» / «Готово» (`ui.edit` / `ui.done`): `{editing, onEditingChange}` of an edit-mode list
(`useEditableList().edit`), a text `Button`. `size="small"` in a `GroupedSection`'s header (the
section draws it itself); the default size in a `Page`'s nav bar for a screen that is one list
(Settings «Лекарства», #223, and «Поля профиля», #227), whose section then has `edit.inNavBar`.

### Link

Goes to another screen (`to`; optional `state` goes into the history entry it opens). Looks like
the `Button` of the same `variant` and `size` (`small` in a section footer: «Подключить
ассистента»), and takes the same content (text, icon + text, or icon + `label`). Use `Button` when
it does anything besides navigating.

Every in-app link of the kit (`Link`, a `Page`'s back button, `ListRow`, `EditableRow`, `FileRow`,
`CardGrid`, `NavMenu`; `useScopedNavigate()` for a navigation in code) puts the history state of the
`LinkStateScope` around it into the entry it opens, unless it is given a `state` of its own, when
it goes to a path the scope `covers`: a group of screens that passes on where it was opened from (a
List's screens, from Home) wraps them once in a scope, so no link among them can forget it, and a
link leaving them (back to Home) takes nothing along.

### Icon

`<Icon name="settings" />`. Wraps `lucide-react`; features never import lucide. Names: `add` (+,
«Предложить идею» in the Ideas' nav bar), `back`, `cart`, `listChecks` and `gift` (List icons, on an
`IconSquare`), `private` (a lock) and `shared` (two people) (a List's Visibility badge on an
`IconSquare`), `check` (the chosen colour), `chevron`, `clear` (a circled ×), `description`
(left-aligned lines, `AddRow`'s «Добавить описание»), `home`, `minus` (edit mode's ⊖), `more` (⋯, a
`NavMenu`), `expand` (a small ⌄ on a `MenuChip`), `file` (a page with lines: a PDF in `FileViewer`),
`offline` (crossed globe), `onDevice` (an arrow down in a circle: a Link's video is on this device,
#296), `paperclip` (an Illness event's Document, 📎 in the spec), `reorder` (≡, a
drag handle), `settings`, `spinner`, and on Settings' `IconSquare`s (#223) `bell` («Уведомления»),
`sparkles` («Ассистенты»), `sunMoon` («Тема»), `shared` («Взрослые и дети»), `pill` («Лекарства»),
`gift` («Что нового»), `video` (a camera: a Link's video from the phone, #267), `play` (▶ on a
video's cover, #310); a new icon is added to the map in `Icon.tsx`. Decorative (`aria-hidden`)
unless given a `label`. Takes the current text colour, or `secondary-label` with `secondary`;
default size 22px.

### EmptyState

A centred quiet message where a screen or list has nothing yet: optional large `icon`, the text,
an optional `action` under it (e.g. «Повторить»), and an optional `error`, the action's failure,
in `destructive` `footnote` under it, announced (an `alert`). `compact` drops its vertical padding
inside a `CenteredPage`. Same on every device.

### StatusScreen

The whole window with only a message, centred both ways in a 400px column: while the app starts,
before any screen can be shown (`AuthGuard`: «Загрузка…» while the session loads, the failure
with «Повторить» when it couldn't be loaded), and in place of a screen that can't be shown: an
unknown address («Обновляем приложение…», «Такой страницы нет», «Не удалось обновить») and a
screen that threw («Что-то пошло не так»). `role` (`status` / `alert`), the text, an optional
`action` (or two side by side: «Обновить», «На главную»). No title, no nav bar; `AppShell` shows
the offline globe in the corner. Same on every device. A screen that has a title uses
`CenteredPage` or `Page` with an `EmptyState` instead.

### OfflineIndicator

A crossed globe (`secondary-label`) shown while the server can't be reached: after any request
fails with `network.unavailable`, until the next request gets an answer. Screens never place it:
`Page` puts it first in the nav bar's trailing slot, and on screens without a nav bar (auth
screens) `AppShell` shows it in the same top-right spot of the 640px column. It disables nothing.

- Tap (or click) toggles a small popover «Нет связи с сервером» under it; Esc or a tap elsewhere
  closes it. With a mouse, hovering shows it too.
- Touch: 44px target. Fine pointer: 28px.
- Its accessible name is «Нет связи с сервером»; a visually hidden `role="status"` in `AppShell`
  announces going offline and «Связь с сервером восстановлена».
- Keyboard: reachable with Tab after the back button; Enter/Space opens the popover, Esc closes
  it. Focus stays on the globe.

### CenteredPage

A screen outside the app's navigation: `/setup`, `/login`, `/invite/:token`,
`/reset-password/:token`. The app icon (`/icon.svg` on a `cell` tile), the large `title`
centred under it, an optional `intro` in `secondary-label`, then the content. No nav bar. The
column is at most 400px (`max-w-100`) and centred both ways in the window; on a phone it is the
full width minus 16px margins and the safe areas. A screen waiting for something or showing a
failure (the link check: «Проверяем ссылку…», a broken link, «Повторить») keeps the same layout
and shows a `compact` `EmptyState` with `role` instead of the form.

### Form

Wraps the fields and the primary `Button` (`type="submit"`) of a screen with an explicit confirm
(the auth forms). `onSubmit` runs on Enter in any field and on the button; the browser's own
validation bubbles are off, the screen puts its messages in the group footer. Sections and the
button are 24px apart. Not for auto-saved rows: they save themselves.

When the confirm is «Готово» in the nav bar (the password screen), the form holds only the fields:
Enter still calls `onSubmit` (the screen ignores it until it can be confirmed), and `onCancel`
makes Esc in a field leave the screen without saving. Same on every device.

### GroupedSection

A grouped inset list, as in the iPhone Settings app: optional `header` (footnote, uppercase,
`secondary-label`), the rows on one `cell` with rounded corners and inset hairlines between them,
and a footer. Rows share a two-column grid, so inline labels line up and values start at one
edge. The label column is as wide as the longest label, up to half the cell: a longer label of an
`InputRow` or a `DateRow` (a Child field's name, which the Family writes) wraps onto more lines,
so the value always keeps half the row. Use it for every group of rows; a screen is a stack of
them.

The footer is `messages`: lines top to bottom, each `{text, tone, row}`. `tone: 'error'` is red,
`hint` (default) is `secondary-label`. A line with `row` (a row's `name`) is that row's accessible
description; an error also marks the row invalid (`aria-invalid`, label in red). An error without
`row` is about the whole group (a failed submit) and is announced (`role="alert"`). Show a row's
error instead of its hint, not under it. Messages come from the error-code mapping (I3). Same on
every device. Further, optional: `row` may name several rows; `announce` makes a row's error an
`alert` too (a save that failed after the field was left), and a hint a `role="status"` (a result to
report, e.g. «Пароль изменён» under «Изменить пароль» after the password screen, «Ссылка
скопирована» for a few seconds); `action` adds a small text `Button` after the line («Повторить»). A
line can also be a `SectionLink` (`{link: {label, to}}`, no text): a small `Link` to another screen
alone on its line, its text lined up with the lines above («Подключить ассистента» under «Новая
идея»). A `header` also names the section (a region). `below` puts something under the cell and
above the footer, not on the cell (the `Composer` under an Idea's Discussion); with no rows the
header is followed by it directly.

**Untitled group**: with no `header`, the group is just the gap above its cell (the Unnamed category
on a Shopping list); `label` names it for assistive technology only, so it is still a region («Без
категории»). Also for a group whose first row already says its title (Settings «Уведомления», whose
first row is the switch «Уведомления»). **Header being typed**: `headerField` (`{label, value,
onChange, onCommit, onCancel}`) puts a text field in the header's place and look, focused when it
appears, with `label` as its placeholder and the group's name: for a group the Member has just asked
for (a new Category, «Название категории»). Enter or leaving it commits, Esc cancels; the screen
decides what an empty one means.

With `edit` (`{editing, onEditingChange}`) the group is an **edit-mode list**: «Изменить» /
«Готово» (a small `EditButton`) at the right of the header turns edit mode on and off, the cell is a
`list` named by the header, and its rows are `EditableRow`s. Leave edit mode when the last row
goes. Same on every device; on touch it is how you delete besides swiping, with a fine pointer
besides right-click, and with the keyboard the only way. An untitled group can be an edit-mode
list too: «Изменить» then sits alone at the right, where the header would be, and the `list` is
named by `label` (the Unnamed category's Items). With `edit.inNavBar` the header has no button:
the screen is that one list and its nav bar has the `EditButton` (`Page` `actions`), as Settings
«Лекарства» (#223) and «Поля профиля» (#227). `edit="always"` keeps edit mode on with no button
anywhere, for a list that is only there to be edited: the two lists of the
screen «Главный экран» (#234, #237).
`action` (`{label, onClick}`) puts one more small text `Button` at the right of the header,
before «Изменить»: «Очистить» on a Shopping list's «Куплено», which asks with an `ActionSheet`
first, and «Скрыть» on a Todo list's «Выполнено» while it has Items, which acts at once (it
deletes nothing: the Items move to «Выполненные ранее»). With `expanded` it shows or hides the
group's rows (`aria-expanded`): «Показать» / «Скрыть» on a Medical card's collapsed «Завершённые»,
which shows only its header until opened.
`after` puts rows on the same cell after the list but outside it (an accent «Добавить …» row):
they stay when the list is empty, and the «Изменить» button is left out then (pass no `edit`).

`controls`: small icon `Button`s and `Link`s at the right of the header, 44px targets on touch
(«Закреплённые» on Home: a new List, every List).

### ColorChoice

One colour of a few (the Child color palette, 8), as a row of a `GroupedSection` in the style of
the Reminders colour picker: `label` on top, the circles in one row of 8 under it, the chosen one
ringed in its own colour with a white check. `options` are `{value, label, color}`: `label` (from
i18n) names the circle, `color` draws it; the palette itself stays in `shared/palette`. `value` may
be `undefined` (nothing chosen yet, or a code this build doesn't know). Built from radios
(`radiogroup` named by the label): Tab reaches it, arrow keys move the focus, Space, Enter or a
click picks. Its `name` links it to footer messages. Auto-saved with `useAutoSaveChoice()`
(spread `control`): each pick saves (moving the focus with the arrows doesn't), `busy` shows the
`Spinner` at the right of the row, on the label's line. Touch: each circle's target is its
column, 44px tall (about 40px wide on a phone). Fine pointer: smaller circles, the 8 kept in a
288px strip at the left instead of spread across a wide cell.

### DateRow

An optional date as a row: `label` inline at the left, the browser's own date field at the right in
a grey pill (the wheel on the iPhone, a calendar popup on the Mac; the format follows the browser's
language), and a grey ⊗ «Очистить «<label>»» after it while there is a date. `value` is `YYYY-MM-DD`
or `''`. With `type="time"` (#84) it is an optional time of day, `HH:MM` or `''`, in the browser's
time field, the same in every other way (a todo item's «Время» under its «Срок»). `disabled` dims
the label and the field to 40% and takes the ⊗ away: a row that can't be set yet («Время» while
there is no «Срок»). Auto-saved like an `InputRow` (spread `input` of `useAutoSaveText()`): leaving
the field or Enter saves, Esc puts the saved date back, clearing saves at once; not on every change,
since typing a year digit by digit is a valid date at each step. Without `onCommit` (in a `Sheet`)
Enter submits. Touch: the ⊗ has a 44px target. Fine pointer: 28px.

### FileRow

A file field as a row (#133, «Файл» in the Document sheet): `label` at the left, `value` at the
right in the secondary colour (the chosen file's name, or «Выбрать»), the whole row a tap target
that opens the system's picker (`accept`: PDFs and photos, so the iPhone offers Files, Photos and
the camera). The `<input type="file">` itself is visually hidden and named by `label`; keyboard
focus on it outlines the row. Errors about it (`name`) show in the group footer, and the label
turns red. Like a `ListRow` in height and hover. «Документ» at the end of an Illness event's
sheet (#134) is one too, showing the chosen file's name, else the title of the Document the event
carries: there is no title or date to fill in, the upload takes the event's date and the file's
name (without its extension) as its title; both are edited later on the Documents screen, like
any Document's. With `open` (a file the field already holds, e.g. the event's Document while no
new file is chosen) the row is a link that opens that file, named «Открыть «…»», and a paperclip
at its right end, named `replaceLabel` («Заменить файл»), is the picker, as `ListRow`'s
accessory sits beside its button. `atOnce` is for a row whose file is uploaded as it is chosen
(a Recipe's «Фото», #253): the same file can be chosen again after a failure; `disabled` while the
upload runs.

### FileViewer

A file full screen (#133, a Document): a slim nav bar (back link, the title as the screen's `h1`
in the centre, `actions` such as «Изменить», the offline indicator), then the file filling the
rest of the window: a photo as an `img` fitted inside (`object-contain`). A PDF is not embedded
(an iPhone shows only the first page of an embedded PDF): an `EmptyState` with the `file` icon,
«PDF откроется в отдельном окне, со всеми страницами» and a `primary` «Открыть PDF», which opens
the file in a window of its own, where the browser's viewer zooms, scrolls, shares and prints every
page. Instead of the file, `message` shows a loading `status` or an `alert` («Файл недоступен») as
an `EmptyState`. No large title: the file gets the room. A swipe right goes back, as on a `Page`
(`SwipeBack`); a photo zoomed in moves under the finger instead.

### Sheet

Creates something with an explicit «Готово» (the «Новый ребёнок», «Новое поле» sheets): `title`
(names the dialog), `onDone`, `onOpenChange` (`false` on «Отмена» or Esc), `busy` (disables
«Готово» while saving), and the `GroupedSection`s as children. A header «Отмена» · title ·
«Готово» (semibold), the content on the grouped `background` under it. `doneLabel` names the
confirming button otherwise («Отправить» on «Новая идея»); `doneDisabled` keeps it disabled, and
Enter doing nothing, until what it needs is filled in («Коротко»). The sheet is a `form`:
Enter in a text field is «Готово». Narrow windows: slides up from the bottom and fills the
window but a strip at the top, rounded top corners. Wide windows: a centred dialog at most 540px
wide. Built on Radix Dialog: focus starts on the sheet itself, never in a field, so a phone's
keyboard stays closed until one is tapped, and
goes back to the trigger; Esc cancels; a click outside does nothing (it would lose what was typed).
The screen owns the field state, validates on «Готово» and shows messages in the group footer like
any form; it closes the sheet once saved. Mount it only while open (with a `key` per item being
created), so it starts empty each time. A sheet may open another from one of its rows (IconChoice
from «Новый список»): its submit stops there, so the inner «Готово» never confirms the outer sheet.

### Swatch

A small dot in a colour (`color`, a CSS colour such as a Child color's `hex`), as `leading` of a
row. Decorative: the row names what it marks.

### Sections

A screen made of `GroupedSection`s stacks them in `Sections`: 32px apart on touch, 24px with a
fine pointer.

### InputRow

A text field as a row of a `GroupedSection`: `label` inline at the left (wrapping when it would take
more than half the row), the field filling the rest (`type` text, email, password or url;
`autoComplete`). Its `name` links it to footer messages. Touch: 44px row, the caret is the only
focus sign, as on iOS. Fine pointer: 36px row, and the focused field gets the accent outline. Enter
submits the surrounding `Form`, unless the row auto-saves: with `onCommit` (from
`useAutoSaveText()`), leaving the field or Enter saves, Esc (`onRevert`) puts the saved value back,
and `busy` shows the `Spinner` at the right of the row. `placeholder` shows an example of what to
type in `tertiary-label` while the field is empty («Ибупрофен 20 мг/мл», «например, 5 мл»), or
what holds until something is typed («Видео», a phone's video without a title); the
label stays the field's name. `inputMode` `decimal` asks touch keyboards for digits and a decimal
separator (a Goal's numbers); the text stays as typed, a decimal comma included. `labelHidden`:
under a group header that already names the field («Коротко» on «Новая идея»), the label names it
for assistive technology only and the field takes the whole row. `trailing`: a control at the right
of the field, in the same row (an `IconSquareButton` in «Новый список»).

### TextAreaRow

A large multi-line text field as a row of a `GroupedSection` (ticket #83): an Item's «Описание»
on the Item screen, under the «Название» `InputRow`. Plain text, as many paragraphs as needed:
the row is at least five lines of `body` tall and grows with its text, never scrolling inside.
`label` is its accessible name and, in `secondary-label`, what the empty field shows; there is no
inline label. `labelShown` (a Link's «Описание» and «Заметка», #282): the label stays above the
text, `footnote` in `secondary-label` (`destructive` when the text is refused), and the empty field
shows nothing else; for texts under each other, which couldn't be told apart once filled. Such a
field is one line high while empty or short (#279), not five, and grows the same way; on touch the
field reaches down to the row's edge, at least 44px tall. While the field isn't being edited its
text shows with its line breaks and its http(s) addresses as links in `accent`, underlined, that
open in a new tab (`LinkedText`, also used by `EditableRow`'s secondary line; punctuation after an
address isn't part of it); a tap beside them starts editing the whole text with the caret at its
end, and the links come back when the field is left. Auto-saved like an `InputRow` (spread `input`
of `useAutoSaveText()`): leaving the field saves, Esc puts the saved text back, Enter starts a new
line; `busy` shows the `Spinner` at the top right, and its `name` links it to the footer messages.
Keyboard: Tab goes through the links, then into the field, which then shows for editing. Touch: the
caret is the focus sign; fine pointer: the accent outline around the field. Same on narrow and wide
windows. `readOnly` (a past month's Monthly review answers, #162): the text can be read, selected
and its links followed, not changed; an empty one shows no placeholder (the review leaves empty ones
out).

### SegmentedControl

One of two or three choices, as an iOS segmented control in a row of a `GroupedSection`: `label` at
the left, the segments at the right on the `fill` track, the chosen one on `segment`. `value` may be
`undefined`: nothing is selected (e.g. «Пол» at registration). Built from radios
(`role="radiogroup"` named by the label): Tab reaches it, arrow keys move the choice, Space picks.
Touch: 32px segments drawn in a 48px row, each segment's target reaching the row's top and bottom
edges (48px tall). Fine pointer: 24px segments. Its `name` links it to footer messages like an
`InputRow`. Auto-saved (`useAutoSaveChoice()`): each choice saves at once, so arrow keys save on
every move; `busy` shows the `Spinner` after the label. `labelHidden` keeps the label for screen
readers only and gives the segments the whole row, for a choice whose options say it all (Visibility
«Личный» / «Общий» in «Новый список», named «Видимость»); not for auto-saved rows yet, since the
spinner sits with the label.

`tabs` (#324): the segments are the screen's tabs, not a choice. On touch a swipe to the left or
right anywhere on the screen then moves one tab (`SwipeBack`), doing what a tap on the segment does.
A screen opts in, with one such control and a back button: «Списки», «Рецепты» and «Идеи» do.
Without it a sideways swipe never moves the choice (Visibility, a choice in a sheet): one to the
right that starts on it goes back.

### TabContent

What the chosen tab holds, on a screen whose `SegmentedControl` has `tabs`: inside `Sections`, right
under the segments, around everything that changes with the tab, with the same gaps as `Sections`. A
swipe between tabs moves it with the finger (see SwipeBack). What stays the same on every tab (a
search field, a button below) goes outside.

### SwitchRow

An on/off setting as a row of a `GroupedSection`, as an iOS switch (#108): `label` at the left, the
switch at the right; off is the `fill` track, on the `accent` track, with a white thumb
(`on-accent`) in both themes. Built from a checkbox with `role="switch"` named by the label: Tab
reaches it, Space flips it, a tap anywhere on the row flips it. Touch: the iOS 51×31 track in a 44px
row. Fine pointer: a smaller 38×22 track. Its `name` links it to footer messages like an `InputRow`.
Auto-saved with `useAutoSaveChoice()` (spread `control`): a flip saves at once, `busy` shows the
`Spinner` before the switch, and a failed save flips it back. Settings «Уведомления» is the first; a
Shopping list's «Переносить купленное вниз» (#147) is another. `disabled` (#179) is a switch that
depends on another one: the row is dimmed (40% opacity), the checkbox disabled (Tab skips it, a tap
does nothing); the consent screen's «Запись» while «Чтение» is off; or the
last way to the Lists on «Главный экран». `leading` puts an `IconSquare`
before the label, in a `ListRow`'s slot; `badge` a neutral `Badge` after it, which describes the
switch («Скоро», «Пробуем»). With `sortable` (from a `SortableList`) the row is an item of an
edit-mode list, its drag handle after the switch: a tap on the handle flips nothing. A Module's row
on the screen «Главный экран» (#234) has all three; a Home block's (#237) is only `sortable`.

### CheckRow

One of several things to pick in a sheet, as a row of a `GroupedSection` (the Ingredients in «В
покупки», #255): the circle of a `DoneToggle` in the leading slot, then `label`, wrapped in full. A
checkbox named by the label: a tap anywhere on the row ticks it, Tab reaches it, Space ticks it;
focus shows the accent outline around the circle. Touch: at least 44px tall; fine pointer: 36px.
Beside such rows, one with nothing to pick is a `ListRow`: `muted`, a grey `check` as `leading` and
the reason as `value` («уже в списке»).

### SelectRow

One of several choices as a row (#85), with an optional decorative `leading` before the label as a
`ListRow`'s (Settings «Тема»'s `IconSquare`, #223), for more choices than a `SegmentedControl` holds
or ones whose number and length aren't known (the Members' names): `label` inline at the left, the
current choice at the right in a grey pill with a small ⌄ (`Icon` `expand`), as an iOS pop-up
button. It is the browser's own `select`: a tap or click opens its menu (a pop-up menu with the
current choice ticked on the iPhone and the Mac); with the keyboard Tab reaches it, Space or the
arrows open and move, Enter picks. `options` are `{value, label}` in order, `value` is one of them;
a choice that stands for "none" («Никто») is simply the first option. Its `name` links it to footer
messages. Auto-saved with `useAutoSaveChoice()` (spread `control`): a pick saves at once, `busy`
shows the `Spinner` left of the pill, and a failed pick goes back to the previous choice. `disabled`
dims the label and the pill to 40%. Touch: the pill is 32px tall in a 44px row. Fine pointer:
tighter, like a `DateRow`'s pill; the focused pill gets the accent outline. A todo item's «Повтор»
(#86, disabled without a «Срок») and «Ответственный» are two. The Goals hub's year switcher «Год»
(#159) is one, not auto-saved: the years with Goals plus this year (and next from 1 November), of
unknown number. «Как считать» in «Новая цель» (#161) is one: four Progress kinds don't fit a phone's
segments. The **temperature wheel** of the Temperature sheet (#129) is one too: 91 options from
«34,0 °C» to «43,0 °C», so the iPhone shows its wheel and the Mac a menu; «Добавить к» there is
another. On a Medicine dose (#130) the wheel is optional: «—» sits right before «37,0 °C» and is
chosen at first, so the wheel shows «—» until turned and then goes on from 37,0. An Area rating
(#156) is one more: «—» then 1–10; there the row also has a `subtitle`, a second `subhead` line in
`secondary-label` under the label, wrapped in full and not part of the select's name (the Life
area's Anchor), and a `hint`, short `subhead` text in `secondary-label` right before the pill («было
7»). A disabled row dims the subtitle with the label. `stacked` puts the pill on a line of its own
under the label, at the left, at every width: for choices too long to stand beside the label on a
phone (a Course's «Напоминать»: «на первом неоплаченном уроке», #332).

### ListRow

A row of a `GroupedSection` that isn't a field: `title`, optional `subtitle` (second, smaller line),
`excerpt` (one line of a longer text between the two, as small and grey, cut with «…»: a Link's
description),
`leading` (an `Initials`, a `ChildAvatar`, an `IconSquare`, a colour dot; centred in an
`Initials`-wide slot, and the hairline above the row then starts at the text, as on iOS), `value`
(right-aligned, secondary colour, or coloured by `valueTone`, below), `busy` (spinner). What it does
decides what it is:

- `to`: opens another screen, chevron on the right (a link); `state` goes into the history entry
  (a List row on Home says it was opened from Home, so the List goes back there), else the
  `LinkStateScope`'s (see Link); with `toggle`, only the part beside that control is the link;
- `onClick`: a button row; with `destructive` red text («Выйти», «Удалить …»), with `accent`
  accent text for a row that adds something («Добавить лекарство», «Добавить поле») or does
  something that can be undone («Завершить занятие», «Возобновить занятие», #337);
- `href`: opens a page outside the app in a new tab, accent text, no chevron (an Idea's «Issue
  #123»);
- neither: shows something, not tappable (the «Взрослые» rows).

Touch: at least 44px tall, grey while pressed. Fine pointer: 36px, hover tint. Keyboard: tappable
rows take focus (accent outline inside the cell), Enter / Space activate them.

`wrapSubtitle` shows the whole subtitle instead of cutting it with «…»: `"anywhere"` wraps it at any
character (a link to copy by hand), `"words"` between words (an Announcement's text in «Что
нового»). `wrapTitle` does the same for the title, wrapping between words: an Illness event's title,
whose parts all count («Ибупрофен 20 мг/мл — 5 мл · 38,5 °C» on a phone), its date and Description
in the subtitle under it, cut with «…»; an ended Break with both its days (#330);
`wrapTitle="twoLines"` cuts the title with «…» at the end of its second line (a Course's name in
«Занятия», #332). A `Button` can go in `value` (the «Скопировать» of a link that wasn't copied).
`badges`: `Badge`s in a line of their own under the subtitle, 4px apart, wrapping (an Idea's
«Обсуждаем»). `spokenText` (translated): text VoiceOver reads after the title, «, Личный», but not
shown: what a picture in the row says (a List's Visibility badge).

`valueTone` colours the `value`: `attention` orange (`attention`: something is near: a Course has as
few paid Lessons left as make it due a Payment, none or, if it is set so, one, and isn't finished),
`danger` red (`destructive`: it has happened, a debt), `positive` green (it is settled: an upcoming
Lesson that is paid for, «оплачен»); without it the value is grey. The words say
it too («долг 1»), since a colour alone isn't read out.

`accessory` (with `onClick`): a second control in the same cell, a link at the right end beside the
row's button, with its own name and press tint, as wide as a touch target (44px; 36px with a fine
pointer), showing an `Icon` (`icon`, in `secondary-label`); `state` goes into the history entry it
opens, as for `to`. An Illness event's paperclip («Открыть «Анализ крови»») opens its Document
while a tap on the rest of the row opens the event's sheet. `null` where it may come later (the
event's Document arrives with a sync): the row's button stays the same element, so a tap under way
isn't lost.

`toggle` (with `to`, instead of `leading`): a control of its own at the left end of the cell, in the
leading slot (its 44px touch target overhangs the slot, so the text lines up with rows led by an
`IconSquare`) but outside the row's link: a todo item's `DoneToggle` on Home («Сегодня», #209) ticks
it, a tap anywhere else on the row opens the Item screen. `caption`: the small line under the title,
as an `EditableRow`'s (below): «Вчера · Дом», the overdue Due date red.

`menu` (with `to`, not with `toggle`): what can be done with the thing the row opens, without
opening it, as `NavMenu` entries, in a `RowContextMenu` (below) with its long press on. A held
finger, a right-click or the keyboard opens it; a short tap opens the row as ever. The row keeps the
pressed grey while its menu is open, and its `to` entries take the row's `state` along. Without
entries there is no menu. Used by every List's row (`ListLinkRow`: «Списки», «Закреплённые» on Home,
a Child page) for the List menu, the same as the List screen's «⋯» (#288).

**Home «Сегодня»** (#209) is a `GroupedSection`, by default between «Разделы» and «Закреплённые»
(each Member orders and hides the three, #237), not there with nothing to show. Its rows, top to
bottom: every Course due a Payment (#338), a link led by the Course's icon (`IconSquare`),
«Оплатить: Плавание» and under it «Маша · осталось 0 уроков» or «Маша · долг 1»; up to five todo
items (`toggle`, `caption`; one ticked there stays in its place, `muted`, until the Member leaves
Home); «Ещё N», an `accent` button row that opens the rest in place and then reads «Свернуть», back
to five; then links, «Привычки: 1 из 3» and «Оцените ноябрь», each led by an `IconSquare`; last the
nearest Goal step, a row like the todo items'.

### LoadingRow

«Загрузка…» as a plain `ListRow` (announced, `role="status"`) where a `GroupedSection`'s rows
will be while its list loads («Взрослые», «Дети», «Поля профиля»). Same on every device.

### EditableRow

A row that can be deleted, usually in an edit-mode list (`GroupedSection` with `edit`): `title` (a
string: it also names ⊖), `subtitle`, `leading`, `value`, `busy` as a `ListRow`, optional `to`
(opens a screen, chevron; not in edit mode), `confirm` (`{title, message}` of the action sheet) and
`onDelete`, which runs only after the action sheet's «Удалить». Every way in asks first (but see
`removeLabel`):

- **Edit mode**: a red ⊖ at the left, a button named «Удалить «<title>»» (Tab reaches it,
  Enter / Space presses it). In a `SortableList` (below) the row takes its `sortable` and shows
  the drag handle at the right. Swipe and right-click are off.
- **Touch**: `SwipeToDelete` (below).
- **Fine pointer**: `RowContextMenu` with «Удалить» (below).

`removeLabel` instead of `confirm` is for what loses nothing: every way in does it at once, under
that name (a video taken off this device, «Убрать», ⊖ «Убрать «<title>»», #297).

`confirm.action` names the sheet's red button, the swipe and the right-click entry when the
action isn't «Удалить» (an Invite's «Отозвать», #226). `askOnTap` makes a tap on the row ask too,
for a row with nothing else to open (an active Invite under «Взрослые»); not in edit mode.
`onOpen` makes the tap open the `Sheet` that edits the row instead (a Recipe's Ingredient, #252);
not in edit mode either.

Without `confirm` and `onDelete` the row can't be deleted: no ⊖ (its place stays empty, so the
title lines up with the other rows), no swipe and no right-click menu; in a `SortableList` it can
still be dragged. The Unnamed category's «Без категории» row on «Категории» is one (`muted`).

`input` renames in place: out of edit mode the title is a text field (spread `input` of
`useAutoSaveText()` and add a translated `label`, its accessible name, e.g. «Название поля
«Вес»»), auto-saved like an `InputRow`: blur or Enter saves, Esc puts the saved text back, `busy`
shows the spinner, and its `name` links it to the footer messages. It looks like the title; with
a fine pointer the focused field gets the accent outline. In edit mode the row shows `title`.

`secondary` (with `input`) adds a grey secondary line under the title, in `subhead`
`secondary-label` (an Item's Description). While the row is being edited (the focus is anywhere in
it but its `leading` control: pressing the Done circle doesn't open the row, which would move the
circle away before the release) it is a multi-line text field that grows with its text, with a
`placeholder` («Описание») in `tertiary-label`: Enter starts a new line, blur saves, Esc puts the
saved text back. Out of it a non-empty value is up to two lines cut with «…» (#83; line breaks read
as spaces, a long address wraps), its http(s) addresses links in `accent` that open in a new tab;
tapping the line beside them starts editing with the full text and the caret at the end. Leaving the
row with it empty hides it. Spread `useAutoSaveText()`'s `input` and add `label` and `placeholder`;
its `name` must differ from the title's, so a footer line about a failed save is tied to the field
that failed.

`chip` (with `secondary`) adds a `MenuChip` under the secondary line while the row is being edited
(an Item's Category); the row stays edited while the chip's menu is open, and the focus goes back
to the chip when it closes.

`details` (`{label, to}`, with `secondary`; #83) adds a small accent text link at the trailing end
of that same line under the secondary field, while the row is being edited: «Подробнее», which
opens the screen with everything about the row (the Item screen). It looks like a `small`
`Button` (footnote, semibold; 44px target on touch without making the row taller than the chip
does). Tapping it saves what was typed in the row first; pressing it doesn't take the focus from
the field. Tab reaches it after the chip.

`caption` (#84) is a small line under the title and the secondary line, in `footnote`
`secondary-label`, cut with «…»: facts about the row in a few words, shown in every state of the row
(being edited, edit mode, a `textTo` row). It takes parts (`{text, tone?}`), joined by spaces; a
part with `tone: 'destructive'` is in `destructive` (`data-tone="destructive"`). A todo item's Due
date is one: «Завтра, 15:00», red once overdue; then the repeat mark «↻» when it has a Repeat (#86),
never red, and never on a Done item (#87); its Assignee's name the next (#85): «· Даша» after a Due
date («15 нояб., 15:00 ↻ · Даша»), «Даша» alone without one, never red. No parts, no line.

`textTo` (#83) makes just the title a link to another screen, for a row whose `leading` is a
control of its own: a Done Item's text opens the Item screen while its `DoneToggle` still
unticks it. No chevron; the title keeps its look (`muted` included), dims while pressed, and its
target is the row's whole height beside the leading control. Not in edit mode, where the row
shows plain `title`, and not with `input`. `textTo` and `details` carry the `LinkStateScope`'s
history state (see Link).

`highlighted` points the row out (an open Item added again by name): while set the row is scrolled
into view (nearest edge, smooth) and covered by a 15% `accent` tint above its swipe layer
(`data-highlighted`); unset, the tint fades out over 0.7 s. The caller unsets it after a moment (1.5
s for Items).

Children use it for delete only (`to` their screen), Child fields and Categories with `input` and
`sortable`, Items with `input`, `secondary` (the Description), `details` («Подробнее»), on a Todo
list a `caption` (the Due date, the repeat mark and the Assignee), on a Shopping list with named
Categories a `chip` (the Category), and a `DoneToggle` as `leading` (Done Items `muted`: in a Done
section without `input`, with `textTo`; in their Category on a list that keeps bought in place with
`input`, `secondary`, `chip` and `details`, as the open ones), Invites under «Взрослые» (`askOnTap`,
«Отозвать», no edit mode), a Medical card's Conditions for reordering only (`to`, `subtitle`,
`sortable`), Life areas («Сферы», #155) with `input` (the name), `secondary` (the Anchor,
placeholder «Подсказка») and `sortable`.

`muted` (on `ListRow` and `EditableRow`) shows the title in `secondary-label`: something set
aside, like a Done Item. With `input` the text field is in `secondary-label` too (red while
invalid); never struck through.

### AddRow

The last row of a list that adds an entry by typing, as on paper (a List's «Новый товар»): an
empty text field showing `label` as its placeholder (secondary colour), which is also its
accessible name. Enter calls `onAdd(text)` with the trimmed text and empties the field, keeping
the focus for the next entry; leaving the field with text in it adds it too; blank text adds
nothing; Esc empties the field. Goes in a `GroupedSection`'s `after`, under an edit-mode list.
`focus` makes it take the focus when it appears (a new Category's field, once its title is
typed).
Touch: 44px row, the caret is the focus sign; fine pointer: 36px row, accent outline when focused.
Same on narrow and wide windows.
`suggest(typed)` gives names to suggest for the text typed so far: while the field is focused
and has text, they show right under it as `SuggestionRows`, and picking one adds it (`onAdd`)
instead of the typed text, empties the field and keeps the focus there. Tab moves from the field
to the suggestions without adding anything; leaving both adds the typed text as usual.
`descriptionLabel` (the line's placeholder and name, «Описание») lets the entry get a description
while added, without slowing down «type a name, Enter»: while the field has text, an icon button
(`description`, a lines glyph, `tertiary-label`, darker on hover; 44px target on touch, 36px with
a mouse; named «Добавить описание», `ui.addDescription`) sits at the trailing end, on touch and
mouse alike — an icon, not a word, because the phone field is narrow. Tapping it, or ↓ in the
field, opens a grey one-line field under the name in the same row (`subhead`, `secondary-label`,
placeholder `tertiary-label`) and moves the focus there; the icon hides while it is open. ↑ (or
Shift+Tab) goes back to the name. Enter in either field calls `onAdd(text, description)` (the
description trimmed, absent when blank), empties both, closes the line and focuses the name; Esc
in the line closes it, discarding its text, and returns to the name; Esc in the name empties
both. The icon is out of the Tab order, so Tab still goes from the field to the suggestions; the
suggestions hide while the line has the focus, and picking one adds just the name.

### SuggestionRows

Up to 5 plain rows directly under the focused `AddRow` (it places them; a List's autocomplete from
the Item history), or every choice under an `InputRow` that is a picker with search (the dose
sheet's «Лекарство», #130: the matching Medicines and «+ <typed text>», shown until one is picked):
each a name in `label`, a hairline above every row as in any group. Tapping or clicking a row picks
it (`onPick(name, index)`: the index tells two rows of one name apart, as a Medicine named «+
Нурофен» and the «+ Нурофен» that adds the typed text); pressing it with the mouse doesn't take the
focus from the field. With `onRemove` (`AddRow` `onRemoveSuggestion`), each row ends with a ×
(`clear` icon, `tertiary-label`, darker on hover; 44px target on touch, 36px with a mouse) named
«Удалить подсказку „Малоко“» (`ui.removeSuggestion`): it removes the name at once, with no action
sheet, and the field keeps its text and the focus, so the other suggestions update in place. A group
named «Подсказки» (`ui.suggestions`); each row is a button named by its name, so Tab reaches them
after the field, Enter or Space picks. Touch: 44px rows; fine pointer: 36px, hover tint. Same on
narrow and wide windows.

### DoneToggle

The circle at the left of a row that ticks it off, as in iOS Reminders; goes in a row's
`leading`. Open: an empty ring, 1.5px `secondary-label` (3:1 or more on `cell`, so it reads as a
control); Done: a filled `accent-fill` circle with an `on-accent` check. A checkbox
(`role="checkbox"`, `aria-checked`) whose accessible name is the translated `label`, saying what
it marks («Куплено «Молоко»»); `onChange(done)` gets the new state. Tap, click, Space or Enter
toggles it; focus shows the accent outline. Touch: 44×44 target around a 22px circle; fine
pointer: 28×28 around 20px. Same on narrow and wide windows. Used by the List screen's Items and
Home's «Сегодня» (a `ListRow`'s `toggle`).

### SortableList

The rows of an edit-mode list that can be reordered (Child fields, Categories, Life areas, a Medical
card's Conditions, which can't be deleted there: no ⊖; the Modules, `SwitchRow`s), on dnd-kit (used
nowhere else): `items` in order, `itemId`, `itemTitle` (names the handle «Переместить «<title>»» and
the announcements), `onMove(item, to)` with the index after the move, and a render function that
gets each item and its `sortable` for an `EditableRow` or a `SwitchRow`. Goes inside a
`GroupedSection` with `edit`, adding no element of its own. In edit mode each row has a grey ≡ drag
handle at the right; out of edit mode nothing moves. The dragged row lifts (shadow) and stays inside
the list; the others make room. After a drop the list shows the new order until the promise `onMove`
returns settles; if `items` didn't change by then (the save failed), the rows go back and the screen
shows the error in the footer.

- Touch: drag the handle (44px target); the rest of the row still swipes and scrolls. A touch that
  starts on the handle never goes back (`OWN_SWIPES`, see SwipeBack).
- Fine pointer: drag the handle (28px wide) with the mouse.
- Keyboard: Tab to the handle; Space or Enter picks the row up, ↑ / ↓ move it, Space or Enter puts
  it down, Esc puts it back. Screen readers get the instructions and each step in Russian
  (`ui.sortable.*`).
- Same on narrow and wide windows.

### SwipeToDelete

Inside `EditableRow`; use it directly only for a row that isn't one. Swipe a row left on a touch
screen and a red «Удалить» slides in from the right (88px). A full swipe only reveals it:
deleting is a separate tap, which then asks. Swiping right anywhere on the screen, tapping the row
or tapping anywhere else closes it; edit mode closes it too. A vertical move scrolls the page as
usual. Touch only (`pointerType === 'touch'`): mouse and pen never move the row. Not reachable by
keyboard (edit mode is). A closed row takes only a finger that sets out to the left, for the whole
touch: one to the right is the screen's, as anywhere else (`SwipeBack`: back, or the tab before). On
a screen with tabs a swipe left on the row stays the row's (`OWN_LEFT_SWIPES`). While «Удалить» is
revealed the row marks itself (`ROW_OPEN`), and a swipe right only closes it, on that row or
elsewhere, also a quick flick (what counts as one is the same as for `SwipeBack`); the next one is
the screen's again. The row follows the first finger only.

### MenuChip

A small pill in `fill` with `footnote` text and a ⌄ (`expand`) that opens a menu of choices, the
current one ticked (✓): the Category chip under a shopping Item being edited (`EditableRow`'s
`chip`, ticket #73), «Еда ⌄», named «Категория: Еда» (`accessibleLabel`). The menu opens under
the chip, aligned to its left edge, in `cell` with a hairline border, rows in `body`; a `muted`
choice is `secondary-label` («Без категории»), the highlighted one `accent` with white text.
Picking calls the choice's `onSelect`. Tap, click, Enter or Space opens it; arrows move, Enter
picks, Esc closes and the focus goes back to the chip. Touch: 28px chip, 44px menu rows; fine
pointer: compact rows. Built on Radix DropdownMenu (non-modal, a radio group).

### NavMenu

«⋯» in a `Page`'s nav bar (`actions`): an icon button (`more`, named by its translated `label`,
«Ещё», `ui.more`; with `icon="add"` a «+» named «Добавить», a menu of what the screen can add:
«Добавить ребёнка» and «Пригласить взрослого» on Settings «Взрослые и дети», #226) that looks like
an icon `Button` and opens a menu of the screen's less used places, each `{label, to}` (with the
`LinkStateScope`'s history state), opening that screen, or its actions, each `{label, onSelect}` (a
copy says it worked in a section footer, `useCopy()`), in red with `destructive` («Удалить» on the
List screen, #286), which asks with an `ActionSheet`. The menu opens under the button, aligned to
its right edge, in `cell` with a hairline border, rows in `body`, the highlighted one `accent` with
white text. With no entries the button is there but disabled. The Goals hub has «Сферы», «Все итоги»
and the action «Выключить цели» (#224); an Idea has «Скопировать ссылку» (#193); the List screen has
the List menu: «Настройки», «Закрепить на главной» (or «Открепить от главной») and, for the Owner,
«Удалить» (#286); a Folder its Pin, «Без уведомлений» (or «Включить уведомления», on a Shared one)
and «Настройки» (#262, #264), and a Goal page with a Goal list its Pin entry (#214); a Link
«Скачать», «Скачать заново» and «Удалить сохранённое» in red (#315). Tap, click,
Enter or Space opens it; arrows move, Enter opens, Esc closes and the focus goes back to the button.
Touch: 44px button and rows; fine pointer: compact. Built on Radix DropdownMenu (non-modal). A
screen whose «⋯» may have no entries leaves it out, `actions={has ? <NavMenu …/> : undefined}` (the
Goals hub, a Goal page), or has a component for it that gives `null` then (a Link); an entry that
may be missing goes in as `...(item === undefined ? [] : [item])` (the List menu's pin entry).

### RowContextMenu

Inside `EditableRow`, and `ListRow` with `menu`. Right-click on a row opens a small menu at the
pointer, looking like `NavMenu`'s and with the same entries (`{label, to}` or `{label, onSelect,
destructive}`): «Удалить» in red on an `EditableRow` (its `confirm.action`, «Отозвать» for an
Invite). Keyboard: the context-menu key or Shift+F10 opens it under the row (the row listens for the
keys itself, since browsers on the Mac don't), arrows move, Enter picks, Esc closes. The focus then
goes back to the row, also after «Отменить» in an action sheet that an entry opened: an entry runs
only once the menu has closed and the row has the focus. Without entries there is no menu.

**On touch** it is opt-in, `longPress`, for a row that isn't swiped: a `ListRow`'s `menu` has it, an
`EditableRow` doesn't, so there a long press does nothing. A finger held for 0.5 s opens the menu
under the row (above it when there is no room below), entries 44px tall, and the row stays grey
(`data-state="open"`). Moving the finger by 10px, a second finger on the row, or the browser
starting to scroll, before that cancels it, and lifting the finger afterwards doesn't open the row.
While the menu is open the rest of the page is out of reach (modal, with a clear layer over the page
that takes the whole tap): a tap or click outside closes the menu and does nothing else. The
browser's own long press is off on such a row: no iOS link preview (`-webkit-touch-callout`), no
text selection, no dragging the link.

Built on Radix Context Menu, whose own long press (0.7 s, not adjustable, cancelled by the slightest
tremble) isn't used: `useLongPress` times the finger and opens the menu.

### SwipeBack

Swiping back (spec #321), once in `AppShell` for every screen: on a touch screen a swipe to the
right that starts anywhere does exactly what the screen's back button does, by pressing it (its
path, its history state; never the browser's back). The field being edited loses the focus first, so
an auto-saved one saves. A screen without a back button (Home, login, the error screen) has no
gesture. Going back slides nothing: the screen changes at once. Mouse, trackpad and pen do nothing.

**Tabs** (#324): on a screen whose `SegmentedControl` has `tabs`, a swipe to the left goes to the
next tab and one to the right to the tab before, by pressing the segment, one tab a swipe, with no
circle. What the tab holds (`TabContent`, under the segments in `Sections`) follows the finger; once
letting go turns to the next tab, its segment lights up; then the old content leaves and the new one
follows it in (0.25 s), or the old one returns. With no tab on that side the content gives a fifth
of the way and returns. A tap on a segment, and any swipe with reduced motion, slides nothing. On
the first tab a swipe right goes back, with the circle; on the last one a swipe left does nothing.
While the screen shows no segments («Идеи» with no Ideas), a swipe right goes back. A swipe keeps to
the side it set out to, and to going back or changing the tab, whatever changes on the screen
meanwhile. The rules below are the same for both.

**The back indicator** is a 44px circle with the back chevron, 8px from the left edge, at the
height where the finger went down (it doesn't move up or down with it), over the screen, with a
shadow; it moves nothing. `fill` with a `secondary-label` chevron, it fills from the left with
`accent` and an `on-accent` chevron as the finger goes: full at 80px, when it also grows by a
quarter, the sign that letting go goes back. It is full whenever letting go goes back (a quick flick
too), and only then: 16px back calls it off, and it empties as the finger comes back, fills as it
goes on. It is hidden from screen readers: for them, and for a keyboard, there is the button.

**What counts as one** is decided as the finger is lifted; in the code these
numbers are in `sidewaysSwipe.ts` only:

| | |
| --- | --- |
| Not started by touches within | 24px of the left edge (the system's own gesture) |
| Direction decided after | 10px, until the finger is lifted |
| Nearly horizontal, to set out | sideways at least twice the vertical move; after that up and down don't count |
| Far enough | 80px |
| Called off | 16px back (a finger rolls back a little as it is lifted); going on as far as it came back counts again |
| Quick flick | from 40px, within 0.3 s |

A second finger, or the browser taking the touch over to scroll, cancels it. Once a swipe has set
out the page is kept from scrolling (its `touchmove` is prevented): on iOS a thumb that drifts down
would else start a scroll and end the swipe. What is under the
finger may leave the screen meanwhile (rows arrive): the swipe goes on. A click that follows a
swipe is swallowed, and no long-press menu opens.

**Off** (`swipeAreas.ts`): while a sheet, menu, question or the message «Нет связи с сервером» is
open; while a list is in edit mode (`GroupedSection` marks itself; not one that is `'always'` in it,
«Главный экран»); while text is selected; while the page is zoomed in, when a finger moves it; for a
touch that starts while a row's «Удалить» is revealed: a swipe right then only closes it
(`SwipeToDelete`); for a touch that starts on a video, in the field being edited, or in an area with
sideways swipes of its own. Such an area spreads `OWN_SWIPES` on its element: a drag handle and a
`PictureStrip` do. ESLint asks for it in a file with a sideways scroller
(`reuse/sideways-scroll-has-own-swipes`).

### Initials

The grey circle with a name's initial, as `leading` of a row about a Member. Decorative. (Not a
Child avatar: that is `ChildAvatar`.) `large`: 56px with the initial in `title3`, the profile card
at the top of Settings (#223); a row's `leading` slot is at least 32px (28px) and grows to fit it.

### Badge

A small rounded label (6px corners) in `caption` semibold, 6px in from the sides: something
about a row at a glance, read as part of its text. `tone`: `neutral` (the default, `label` on
`fill`: an Idea's «Обсуждаем», «Не будем») or `attention` (`on-attention` on the orange
`attention-fill`: what waits on the Member, «Ждёт ответа»). Never tappable; it doesn't wrap. In a
`ListRow` it goes in `badges`.

### StatusSteps

Where something stands, as a row of steps (an Idea's status, #194): a row of its own in a
`GroupedSection`, the steps in equal columns, each a dot over its label (`footnote`), the dots
joined by 2px lines. The steps before the current one: 12px `accent` dots, `accent` lines; the
current one: a 16px `accent` dot with a soft `accent` ring, its label semibold `label`; the steps
after it: 12px rings in `secondary-label` on `cell`, `separator` lines, labels in
`secondary-label`. `steps` (`{value, label}`), `value`, `label` (names the `group`), `confirm(step)`
→ `{title, action}` and `onChange`. A tap, click, Enter or Space on another step opens an
`ActionSheet` with `title` («Перевести в «В работе»?»), its one action (`action`, «Перевести»)
and «Отменить»; only the action calls `onChange`. The current step is `aria-current="step"` and
does nothing. `confirm` may add an `alternative` step (`{value, label}`) that isn't shown as a
step: a red second action in the same sheet, which calls `onChange` with its value (on an Idea's
«Готово»: «Не будем», #192). Touch: each column at least 44px tall, the whole column the target;
fine pointer: the same columns, tighter. Same on narrow and wide windows. Focus shows the accent
outline inside the column.

### CommentRow

One comment as a row of a `GroupedSection` (an Idea's Discussion, #192), an `article`: the
writer's `Initials` (`name`; the space kept empty while the writer isn't known), then a meta line
in `subhead` `secondary-label` (`meta`, «Анна · сегодня 10:12», and an optional orange `Badge`,
`badge`, «Ждёт ответа») and the `text` in `body` `label` under it, its line breaks kept, long words
broken, its http(s) addresses links that open in a new tab (`LinkedText`, as in `TextAreaRow`).
`tinted`: the row on `attention-tint`, for a question awaiting an answer. The hairline starts at the
text. The row itself is never tappable, only its links. Same on every device.

### Composer

Writes a message (a comment in an Idea's Discussion, #192), off the cell (a `GroupedSection`'s
`below`): a rounded field (`cell`, 22px corners, `body`, its `label` as placeholder and name,
«Комментарий») growing with its text up to 160px, then a round 44px send button in `accent-fill`
with an arrow (`sendLabel` its name, «Отправить»), dimmed and disabled while the text is blank.
Optional `toggle` (`{label, pressed, onPressedChange}`): a chip above the field, a toggle button
(`aria-pressed`), `fill` with `label` text when off, `accent-fill` with `on-accent` text when on
(«Вопрос к автору»); touch: the chip is 32px tall with a 44px target. Enter starts a new line;
Cmd/Ctrl+Enter sends. The screen clears the text after sending. Same on every device; focus shows
the accent outline (on the field with a fine pointer only, as every field; on the chip and the send
button always, as every button).

### IconSquare

A white picture on a coloured rounded square, iOS Settings style (ticket #211): `icon` (an `Icon`
name, drawn 18px in `on-icon`) and `color` (one of `ICON_COLORS`: red, orange, green, teal, blue,
indigo, purple, pink, grey, the `icon-*` tokens). Sized as a `ListRow` `leading`: 32px with 8px
corners, 28px with 6px with a fine pointer. A List row's leading shows its List icon
(`listIcon(list)`). Decorative (`aria-hidden`): the row's title names the List. With `large` it
is a `Tile`'s square: 52px with 12px corners, the picture 28px, on every pointer. `badge`
(`private` | `shared`): a List's Visibility as a 19px circle at the square's bottom-right corner,
overhanging it by 6px, with a 13px picture (`Icon` `private`, a lock; `shared`, two people) and a
2px ring in `cell` that cuts it from the square. Private stands out: a `label` circle, the picture
in `cell`; Shared, the usual case, is quieter: a `tertiary-label` circle, the picture in `label`
(both pairs in `theme.test.ts`). Shown in «Закреплённые» and «Списки» (`ListLinkRow`
`showVisibility`), not on a Child page, where every List is Shared; still decorative: the row's
`spokenText` says «Личный» or «Общий».
`IconSquareButton` (`label`, `onClick`): the square as a button that opens `IconChoice`, at the
right of «Название» in «Новый список»; a 44px target on touch, the accent ring on keyboard focus.

### IconChoice

The sheet «Иконка» that picks an icon square's picture and colour (a List icon, ticket #212): a
`Sheet` titled «Иконка», one `GroupedSection` with the `ColorChoice` «Цвет» of the nine icon colours
(named «Красный» … «Серый», drawn in their `icon-*` token), then the «Значок» `PictureChoice`
(`shape="square"`): the fixed pictures (`iconSet.ts`, the same for Lists and Folders) as
`IconSquare`s in the chosen colour, six to a row, the current one ringed in `accent` (offset 2px).
Picking saves at once (auto-save; `onChange` gets only what was picked, `{icon}` or `{color}`, so a
List saves only that field and the other can stay its kind's), so «Готово»,
«Отмена» and Esc only close it. Both are radios in a `radiogroup` named by its label: Tab reaches
it, the arrows move the focus, Space, Enter or a click picks. Touch: 44px targets; fine pointer:
36px. Opened from «Настройки списка» («Иконка», each pick a List upsert) and from «Новый список»
(kept with the sheet until its «Готово»).

### ChildAvatar

A Child's round picture (ticket #124): `name`, `color` (a Child color's `hex`; `undefined` draws in
`secondary-label`), `avatar` (a code of the Avatar set, or `undefined`) and `size`: `card` (46px,
Home), `row` (32px, 28px with a fine pointer; `leading` of a Settings row) or `fill` (its parent's
size, in `PictureChoice`). The circle is `child-tint`; the drawing is flat shapes, hair and clothes
in `child`, the face in `child-face`; without one the initial in `label` (drawn by CSS, so it isn't
part of the row's text). Decorative: the name is always next to it or names its control.

### PictureChoice

One round picture of a few (the Child avatars), as a row of a `GroupedSection`, like `ColorChoice`:
`label` on top, the pictures (`options` `{value, label, picture}`) wrapping under it, the chosen one
ringed in `accent` (offset 2px). Radios in a `radiogroup` named by the label: Tab reaches it, the
arrows move the focus, Space, Enter or a click picks (and saves, with `useAutoSaveChoice()`'s
`control`). Touch: 44px circles, 12px apart; fine pointer: 36px. `shape="square"` lays the
pictures out six to a row and rings each as a rounded square: IconChoice's «Значок».

### ConfirmRow

A red row that does something that can't be undone and isn't a list row («Удалить ребёнка»,
«Выйти»): `title`, `confirm` (`{title, message, action}` of the `ActionSheet`), `onConfirm`, which
runs only after the sheet's red action, `busy`, `disabled`. Looks like a `destructive` `ListRow`.
Same on every device.

### ActionSheet

Asks before something that can't be undone (or only for 7 seconds: a List's delete), or that hides a
whole part of the app at once («Выключить цели и сферы?» on the Goals hub, #224): `title` (the
question), optional `message`, `actions` (usually one `destructive`; a milder way out may follow it,
as «Остановить» when deleting an active Habit, #161), and «Отменить» added last. Narrow windows (<
640px): an iOS action sheet sliding up from the bottom, «Отменить» in its own block. Wide windows: a
centred dialog, «Отменить» its last line. Built on Radix Dialog: focus moves in and, once it closes,
back to what had it before (the row; «⋯» when an entry of a `NavMenu` opened it), Esc or a tap
outside cancels.

### CardGrid and Card

A section of compact cards: big targets for the few things a screen is mostly about (the Children
in «Дети» on Home, tickets #89 and #124). `CardGrid` takes a `header` (footnote, uppercase,
`secondary-label`, as a `GroupedSection`'s; it names the section, a region, and its `list`) and
`Card`s as children. A `Card` is a link (`to`) on `cell`, 68px tall: `leading` (a `ChildAvatar`),
then `title` (`body`, semibold, one line) and optional `subtitle` under it (`subhead`,
`secondary-label`, one line). Rounded corners (16px), a `swatch-edge` hairline, no chevron. The
cards sit on the page `background`.

- Narrow windows (< 640px): two per row, each half the row wide minus the 12px gap; an odd last one
  at the left.
- Wide windows: the cards keep that width (172px) and as many as fit go in a row, from the left.
- Touch: the whole card is the target, dimmed while pressed. Fine pointer: dimmed on hover.
- Keyboard: Tab reaches each card in order (accent outline, offset 2px), Enter opens it.

### TileGrid and Tile

A grouped cell of tiles, iOS home-screen style: one per Module the Member shows in «Разделы» on Home
(tickets #215, #234). `TileGrid` takes a `header` (as a `GroupedSection`'s; it names the section, a
region, and its `list`), an optional `action` (`{label, to, state}`: a small `Link` at the right of
the header, where a `GroupedSection` has «Изменить») and `Tile`s as children, on one `cell` with
rounded corners. **Each tile is a fixed 76px column** (the 52px square, and «Медкарта», the longest
label, in one line under it), and as many go in a row as fit, from the left (an auto-fill grid of
fixed columns), **12px apart on a row and 12px between rows** (from one row's labels to the next
row's squares); the list's 8px padding all round. Four to a row at a 390px phone, six on a desktop.
A tile is only its square and its label: no caption line under it, live or upcoming.

A `Tile` is a `large` `IconSquare` (`icon`, `color`) with its `label` under it (`caption`, one
line, cut with an ellipsis), centred in its column:

- **Live** (`to`): a link to the module's screen, dimmed while pressed, on hover with a fine
  pointer. Optional `badge` (`{count, label}`): a `CountBadge` at the square's top right corner,
  given only above 0; the link is then named «Идеи, ждут вашего ответа: 2» (the label, a comma, the
  badge's `label`).
- **Upcoming** (`soon`, the already translated toast text): a button at 45% opacity, nothing
  under the label, but named «Поездки, скоро» so a screen reader says it. A tap shows
  `soon` in the grid's own `Toast` (`info`), one at a time, the latest tap's; ⓧ closes it, and it
  goes with the screen.
- Keyboard: Tab reaches each tile in order (accent outline, offset 2px), Enter opens or shows it.

### CountBadge

A red circle with a white number, iOS app-badge style: how many things wait on the Member (the
«Идеи» tile's Ideas awaiting their answer). `count` (above 0: a `Tile` leaves the badge out at
0; «99+» over 99) and `label`, what it counts («ждут вашего ответа: 2»), read in place of the
bare number. 20px tall, at least as wide, `caption` semibold with tabular digits, in `on-accent`
on `destructive-fill` (a pair `theme.test.ts` checks at 4.5:1 in both themes), with a 2px `cell`
ring that keeps it apart from what it overlaps.

### NewYear

The New Year look of a screen (Home, while «Новогодний режим» is on): wraps its content, `on` or
not. On, sparse snowflakes (`snow`) fall slowly over the window, behind the content, snow
lies on the top edge of every `Tile` inside (under its `CountBadge`, clear of its picture), and
every `card` `ChildAvatar` wears a red hat in the middle, on the drawing's head or over the initial.
Off, or outside it, neither changes. Decorative: hidden from screen readers, and taps
go through. With reduced motion there is no falling snow, the rest stays.

### RadarWheel

The wheel of Life areas (spec #151, #156): a row of a `GroupedSection` the whole cell wide, an SVG
`img` named by its `label` («Колесо сфер») up to 448px wide, with its `legend` under it (`subhead`,
`secondary-label`): the months shown, each after a short sample of its line (solid «ноябрь», dashed
«октябрь»), centred and wrapping; with no month shown a `caption` instead («Оценок пока нет»).
Without spokes only the legend or caption. A spoke per name, the first straight up and the rest
clockwise; values 1–10 on the radius, with rings at 2, 4, 6, 8 and 10 and the spokes in `separator`
(hairlines, the rim a little heavier). The latest month is a 2px `accent` line, filled with `accent`
at 15% when it closes; the month before is a 1.5px dashed `secondary-label` line under it, not
filled. A spoke without a value breaks its month's line: the neighbours on either side are not
joined across it, and a value alone between two gaps is a dot (`wheelLines` in `wheelGeometry.ts`).
The names sit outside the rim in `secondary-label` at 12 units, anchored away from the centre; one
longer than 11 characters wraps at its middle space. Only theme tokens, so light and dark follow the
theme. It never takes input.

### GoalProgressBar

A Goal's progress bar (spec #151, #157): an 8px track in `fill`, fully rounded, the progress
filled from the left in `accent`; across it the year marker, a 2px × 12px upright line in
`label`, at how far through the Goal's year we are (the current year by the device's date, a
past one at the end, the next at the start), so the Member sees whether the Goal keeps pace with
the year. A `progressbar` named by its `label` (the Goal's name), 0–100, its `valueText` read
out («42 %, прошло 44 % года»); a Goal without progress leaves `progress` out: an empty track
with the marker, no value. Inside a row (the hub's Goal row, under the name) it is as wide as the
text; with `row` it is a row of its own in a `GroupedSection` (the Goal page).

### HabitWeekGrid

A Habit's week (spec #151, #160): a row of its own in a `GroupedSection`, seven equal columns,
Monday to Sunday, each the weekday in `caption` `secondary-label` («пн») over a circle with the
day of the month in `footnote`. Checked in: a filled `accent-fill` circle, the date semibold in
`on-accent`; not checked in: an empty ring, 1.5px `secondary-label` (3:1 or more on `cell`), the
date in `label`; a day to come: no ring, the date in `tertiary-label`, disabled. A `group` named
by its `label` («Неделя «Бег»») of checkboxes (`role="checkbox"`, `aria-checked`), each named
by the day in full («понедельник, 7 декабря»); `onChange(day, checked)` gets the day and its new
state. Tap, click, Space or Enter toggles a day; focus shows the accent outline. Touch: 44×44
targets around a 32px circle; fine pointer: 32×32 around 28px. Same on narrow and wide windows:
seven columns fit a phone.

### TitledSections

Several `GroupedSection`s under one title, as part of a `Sections` page (the hub's «Цели 2026»
over its Life area groups): the title in `title3` semibold `label`, 16px in, 12px above the
first group; the groups spaced as `Sections` spaces them. A region named by the title.

### SearchField

An iOS search field above the list or groups it narrows as the Member types (`label`, `value`,
`onChange`): rounded, on `fill`, a magnifier at the left and, while there is text, a ⊗ («Очистить
«Поиск»») that empties it and keeps the focus, as Esc does. Enter only puts the touch keyboard away.
`filters` takes a `FilterChips`, 12px under it; together they are a `search` landmark. Not shown
over a list with nothing in it.

### FilterChips

The row of filters over a list, usually in a `SearchField` («До 30 мин», «Заготовка»): pills in
`subhead`, `label` on `fill` while off, `on-accent` on `accent-fill` while on. Each is on its own,
any number at once, and wraps to a second line when they don't fit. 32px tall on touch with a 44px
target, 28px with a fine pointer. A group named by `label` of toggle buttons (`aria-pressed`): Tab
reaches each, Space or Enter flips it. For one choice out of several use `SegmentedControl`.

### RemovableChips

What a list below holds the things of, each with an × («Из рецептов» above a Shopping list): a
`header` as a `GroupedSection`'s, then pills in `subhead`, `label` on `fill`, the size of
`FilterChips`, wrapping. A pill never gets wider than the row: a long name is cut with «…». Only the
× (`clear` icon, `secondary-label`) is a button, named by `removeLabel`, with a 44px target on
touch. It acts at once, without asking, so the screen offers «Отменить» in a `Toast`.

### PictureGrid and PictureCard

Large pictures two to a row at every width, for things picked by their looks (the Recipes in
«Избранные»): 12px between columns, 20px between rows, a `list` named by `label`. A `PictureCard` is
a link (`to`): `picture` fills a square with 16px corners and a `swatch-edge` hairline, under it the
`title` (`body`, semibold, up to two lines) and an optional `subtitle` (`subhead`,
`secondary-label`, one line), both on the page `background`. Dimmed while pressed and on hover; Tab
reaches it, with the accent outline.

### RowPicture

The small `picture` of a `ListRow` (`leading`), for a dense list of things that have one (the
Recipes in «Сохранённые», Links): a 40px square with 8px corners and a `PictureCard`'s hairline; the
lines between the rows start at the text.

### SourcePicture

What fills a Link's `RowPicture`: its source's icon, white on `instagram` pink, `youtube` red,
`telegram` blue, `threads` purple (our own simple drawings, as lucide has no brand icons), or `web`,
a globe on grey, for any other site; `phone`, a camera on indigo, for a video saved without an
address (#267). With `picture`, the page's own covers the icon once it is loaded, cut to the square,
without moving the text; until then, and when it can't be, the icon shows. Decorative: the row names
the source.

### CoverPicture

A photo as the `picture` of a `PictureCard`, a `RowPicture` or a `CoverHeader`: it fills the frame,
cut to its shape. `fallback` (a `DefaultCover`) shows without a photo and when the browser can't
draw it; the frame stays empty while `src` is `undefined` (not known yet), so nothing flashes.
Hidden from screen readers.

### CoverHeader

The picture a screen is about, first in its `Sections`: `picture` across the whole column, 16:10 on
a narrow window and 2:1 on a wide one, with a `PictureCard`'s corners and hairline. The title stays
in the `Page`'s large title above it, never on the picture.

### DefaultCover

The picture of a Recipe without a cover, for a `PictureCard`, a `RowPicture` or a `CoverHeader`: a
plate from above between a fork and a knife, on a warm, blue or green gradient, with a soup, fried
eggs or a salad. `seed` (the Recipe's id) picks one of the three, the same on every device. An SVG
in the `cover-*` tokens, deeper in dark, hidden from screen readers.

### StepperRow

A small whole number changed one at a time, as a row of a `GroupedSection` («Порции»): the label at
the left, − the number + at the right, the buttons round on `fill` with an accent sign, 44px targets
on touch. − stops at `min`, + at `max`. A group named by `label`; `lessLabel` and `moreLabel` name
the buttons, and the new number is read out.

### WeekdayRow

Any number of weekdays, none included, as a row of a `GroupedSection` (a Course's «Расписание»):
seven equal columns, «Пн» to «Вс», each in a circle: chosen, `accent-fill` with semibold `on-accent`
text; not chosen, `fill` with `label` text. A `group` named by its `label`, which is for assistive
technology only, as the group's header says what the days are for; its `name` links it to footer
messages. Each day is a toggle button (`aria-pressed`) named in full («Понедельник»): a tap, a
click, Space or Enter chooses it or takes it back, Tab goes from day to day, focus shows the accent
outline. `value` and `onChange` hold the chosen days as ISO numbers (`Weekday`, 1 is Monday), Monday
first. Touch: targets 44px tall and a seventh of the row wide (46px on a 375px phone) around a 36px
circle; fine pointer: 32px around 28px. Weekdays read as text are `weekdaysText(t, days)`: «пн, ср,
пт».

### SumRow

An optional sum of money as a row of a `GroupedSection` (a Course's «Сумма»): an `InputRow` with the
decimal keyboard, reading «необязательно» while empty. Once something is typed, the currency, € or
₽, shows at the right of the field in a `SelectRow`'s pill, named «Валюта»; clearing the field hides
it and keeps the choice. The text stays as typed, with a comma or a point: the screen reads it with
`parseDecimal` and checks the limits, and an error about it goes to the group's footer by the row's
`name`. A sum is shown with `formatMoney(sum, currency)` (`@/shared/numbers`): «120 €», «12 500 ₽»,
cents only when there are any («99,50 €»).

### TextRow

Text to read as a row of a `GroupedSection`: whole, selectable, with its line breaks, its http(s)
addresses links as in `TextAreaRow` (a Recipe's «Заметка»). `number` puts its place in the list
before it, semibold in `secondary-label` (a Recipe's steps). `below` is what belongs to it, 10px
under it in the same row, without a line between (a post's `PictureStrip`); an empty text takes no
room.

### ArticleRow

An article to read, whole in one row of a `GroupedSection`, so without lines between its parts (a
Link's kept article, #319), 12px apart: headings (`h2`) semibold, 20px under what is before them;
paragraphs as in `TextRow`; a picture (a `PictureStrip` of one) with its caption under it, 13px in
`secondary-label`.

### CutText

The start of a text to be read on a screen of its own, as rows of a `GroupedSection` (a Link's Kept
page, #308): an optional `heading` in `secondary-label`, 15px (who wrote it), then the text as in
`TextRow`, cut after `lines` lines with «…». Only when it is cut, or `more.always` says there is
more than this text, a `ListRow` under it leads to the whole («Читать полностью»). Whether it is cut
is measured, again when its width changes.

### ProgressRow

How far something the Member waits for is, as a row of a `GroupedSection` («Загружаем видео»,
#267): the `label`, the per cent in `secondary-label` at the right, and under them a 6px track in
`fill`, filled in `accent`. A `progressbar` named by the label. Its way out («Отменить» while a
video is saved on the device) is a `destructive` `ListRow` under it.

### VideoPlayer

A video a screen is about, first in its `Sections` (a Link's kept video, #267), or at its place in a
post, alone or in a `PictureStrip` (#314): a `<video>` with the
browser's own controls (play, seek, sound, full screen, on a phone inside the page until then),
across the column with 16px corners on `fill`, in its own shape and no taller than 70% of the
window. Only its beginning is read before it is played. `onError` leaves saying why to the screen,
which shows a `GroupedSection` instead: a message and «Попробовать ещё раз».

### PictureStrip

Pictures that belong together, one at a time (the pictures of a post, #310): across the column or a
row, 16px corners on `fill`, each picture whole. It is as high as its tallest picture needs, at most
70% of the window, known from the sizes given: nothing jumps while they load or as it moves.

- **Moving.** Swiped sideways, it stops at each picture. Focused by Tab, ← and →, Home and End. With
  a fine pointer also by round buttons at its sides, each only where there is another picture. It
  goes no further than its ends, and a swipe past them has no meaning here: with more than one
  picture it keeps every sideways touch (`OWN_SWIPES`), so a swipe on it never goes back (#325 will
  let one on the first picture).
- **Place.** «1/16» at the bottom right, `on-icon` on `picture-mark`. VoiceOver reads each picture
  as «Фото 1 из 16»; keys and buttons read out the new one.
- **Opening.** With `onOpen` a tap on a picture opens it (a Link's: `PictureViewer`), and so does
  Enter on the strip, the one that shows.
- **A picture that isn't there** has its `message` in its place, 15px in `secondary-label` («Фото
  появится, когда будет интернет»), and doesn't open. While it is on its way, plain `fill`.
- **A single picture** has no number and no buttons, and is no stop for Tab unless it opens; it is
  «Фото».
- **A video** has its place by its cover, under a ▶ on `picture-mark` (on plain `fill` without a
  cover); a tap opens its source in a new tab. One the app has kept plays in its place instead, by
  a `VideoPlayer` (`player`, «Видео 2 из 16»); while it shows, «2/16» is at the top right, off the
  player's controls, and the arrow keys are the player's when it has the focus. It pauses once it is
  out of view.

### PictureViewer

Pictures that belong together full screen (a post's, #311), over the screen they were opened from,
which stays as it was: `background` to every edge, a slim bar with «‹ Назад» and «2/16» in the
centre, then the picture whole in the rest of the window. Pictures only: a video has no place here,
so the number may differ from the strip's.

- **Moving** as in `PictureStrip`: swiped, by ← → Home End from anywhere in it, by the round buttons
  with a fine pointer. A swipe past the first or the last does nothing.
- **Zoom** is the browser's own, by two fingers. While zoomed in, the finger moves the picture; the
  next one comes only once it is whole again.
- **Leaving**: «Назад», Esc, or the browser's back, when the screen makes it a step in the history
  (`useOpenPicture` of a Link). The page under it neither scrolls nor moves, and the focus goes back
  to what opened it.
- **VoiceOver** reads it as a dialog named by the picture on show, «Фото 2 из 16», and each picture
  by the same name; keys and buttons read out the new one.
- A picture that isn't there has its `message`, as in the strip.

### Toast

A short message about something that happened away from the screen the Member is on, floating
above the bottom of the window in the 640px column (16px margins on a phone, above the home
indicator): `cell` with a hairline border and shadow, the text in `destructive` (`tone: 'error'`,
the default) or `label` (`info`), and an ⓧ (`clear` icon, named «Закрыть») that closes it.
Announced as an `alert`; it disables nothing. An optional `action` (`{label, onClick}`) is a text
button before the ⓧ. Two at once stand one above the other, 8px apart, in the stack `AppShell`
holds, whichever screen placed them: the later one on top, so the earlier doesn't move under a
finger. Six uses:
«Не удалось сохранить» (with the reason) after the server rejected a change, placed once by the app
(`app/SaveRejectedToast`, inside `AppShell`), shown once, until closed or the Member's next change;
`info`, what an upcoming `Tile` will be, placed by its `TileGrid`; and the Goals hub's failure to
turn Goals off («Нужен интернет, чтобы выключить цели», #224), placed by the hub, since the
`ActionSheet` that asked has closed and the hub has no footer; and `info`, what «В
покупки» added to which List, placed by the Recipe, since the List is another screen (#255); and
`info` with «Отменить», what the × of a «Из рецептов» chip took off the List, placed by the chips
(#256); and `info` with «Отменить» for 7 seconds, «Список „Продукты“ удалён», placed once by the app
(`DeletedListToast`), since it stays while the Member moves between screens (#287). No other screen
places one.

### Spinner

«Сохраняем…» at the right of a row while it saves; rows show it through `busy`, which the
auto-save hooks set only after ~400 ms.
