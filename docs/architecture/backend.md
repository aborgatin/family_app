# Backend

What exists in `/backend` after Spec #1 (M0 + M1), the M2 sync core (spec #3, tickets #52 and
#53), live updates (#54), Lists (#55, #56), Items (#57, Done #58) and, from M3 (spec #4),
Categories (#70) and Item history (#74). Vocabulary: [`GLOSSARY.md`](../../GLOSSARY.md).
Rules: [`CODING_STANDARDS.md`](../../CODING_STANDARDS.md). Sync specifics: [`sync.md`](sync.md).

## Contents

Read this index, then only the sections for your area (`scripts/check-doc-index.sh` keeps it in
step with the headings). The `mcp` module (Assistants: the OAuth server, `/mcp`, its tools) has
its own file, [`backend-mcp.md`](backend-mcp.md), with its own index.

- [Stack](#stack): Spring Boot, Java 21, Error Prone, Spotless, what the build copies from the web
  app
- [Configuration](#configuration): the environment variables `application.yml` reads and their
  defaults, the screenshot clock
- [Modules](#modules): the Modulith modules, the internals of each, the dependencies allowed between
  them, `package-info.java`; the small `error`, `icon`, `time`, `text`
  - [`family`](#family): Members, Invites, Password resets, Children, Child fields and their values;
    `FamilyLock`, `Person`, `Members`, `Children`, `ChildDeleted`, `MemberJoined`, `OneTimeTokens`
  - [`sync`](#sync): `SyncableTable`, `Outcome`, `SyncRow`, `Operation`, `Writes`, `SyncLock`,
    `SyncService`'s savepoints, `LiveUpdates` (`/api/sync/events`)
  - [`lists`](#lists): what its tables share: `VisibleLists`, `RequestFields`
    - [`ListService`](#listservice): the `list` table: `ListEntity`, `ListRequest`, Owner and
      Visibility rules, deleting a List, what the pull sends
    - [Child lists and Goal lists](#child-lists-and-goal-lists): `childId`, `goalId`,
      `GoalListGoals`, `onChildDeleted`, `onGoalDeleted`
    - [Hide done, Keep bought, List icon](#hide-done-keep-bought-list-icon): `hideDone`,
      `keepBoughtInPlace`, `icon`, `iconColor`
    - [Pins and the Default Shopping lists](#pins-and-the-default-shopping-lists): `PinService`
      (`pin`), starting Pins, `ShoppingListDefaults`
    - [Public API of `lists`](#public-api-of-lists): `ItemAdded`, `ItemAssigned`, `ListUnshared`,
      `Lists`, `ShoppingLists`, `RecipesOfItems`, `ItemNames`, the reads for an Assistant
    - [Items](#items): `ItemService` (`item`): Done, Category, Due date, Repeat and the next
      occurrence, Assignee
    - [Categories, Item history, `item_recipe`](#categories-item-history-item_recipe): the
      `CategoryService`, `ItemHistoryService`, `ItemRecipeService` (Items' links to Recipes)
  - [`notifications`](#notifications): push messages; the tickets that built it
    - [Sending a push](#sending-a-push): `Pushes`, `PushGateway`, `PushSubscriptions`,
      `/api/push`, the payload contract and its example files
    - [The scheduler step](#the-scheduler-step): `SchedulerStep`, `StepRuns`, `PushMessage`, when
      Batches are due, `SchedulerConfig`
    - [Batches and Mutes](#batches-and-mutes): `BatchRecorder`, `PendingBatches`, `Batches`,
      `LinkBatches` (Links), `MuteService` (`mute`), `FolderMuteService` (`folder_mute`)
    - [Announcements](#announcements): `AnnouncementCatalog`, `announcement_sent`, the Update
      summary, `GET /api/announcements`
    - [Reminders](#reminders): Due dates, the month Reminder (`UnratedMonths`), a Course due a
      Payment
    - [Dose and Idea Notifications](#dose-and-idea-notifications): `DoseNotifications`
      (`MedicineDoseLogged`), `IdeaNotifications`; sent at once, after the commit
  - [`medical`](#medical): Medical cards: `IllnessService`, `IllnessEventService`,
    `MedicineService`, `DocumentService` (`/api/documents`), `DocumentUploads`, `MedicalCards`
  - [`goals`](#goals): what its tables share: `Owner`, `ParentRows`, `CarriedOrKept`, deletes; tests
    - [The Goals switch and Life areas](#the-goals-switch-and-life-areas): `/api/goals/switch`,
      `GoalsProfileService` (`goals_profile`), `LifeAreaService` (`life_area`), `LiveLifeAreas`
    - [Area ratings and Monthly reviews](#area-ratings-and-monthly-reviews): `AreaRatingService`
      (`area_rating`), `MonthlyReviewService` (`monthly_review`), the months allowed
    - [`GoalService`](#goalservice): the `goal` table: Progress kinds, the year, `achievedOn`,
      `GoalsOfGoalLists`
    - [Habits and Check-ins](#habits-and-check-ins): `HabitService` (`habit`), `CheckInService`
      (`check_in`), a Habit's delete turning its Goals into NUMBER
    - [`GoalsOverview` and the Java ports](#goalsoverview-and-the-java-ports): the read for an
      Assistant; `Progress`, `YearMarker`, `Streak`, `GoalRowIds` and their case files
  - [`ideas`](#ideas): `IdeaService` (`idea`), `IdeaCommentService` (`idea_comment`), `IdeaStatus`,
    the `Ideas` read, the New Ideas switch, events
  - [`lessons`](#lessons): `Courses`, `LessonsRule`, `CourseTable` and its tables: schedules,
    Payments, changed Lessons, Breaks
  - [`links`](#links): `FolderService`, `LinkService`, `FolderPinService`, `LastFolderService`,
    `StartingFolders`
    - [Events and the `Links` read](#events-and-the-links-read): `LinkAdded`, `FolderUnshared`,
      `Links`, `SavedLink`, searching
    - [Previews](#previews): `LinkPreviews`, `PagePreviews`, `PageTexts`, `SafeFetch` (the only way
      out to the internet), `LinkPictures`
    - [Kept pages](#kept-pages): `kept_page`, `PageState`, `KeptSummary`, `KeptPages`; tests
    - [Sources and their readers](#sources-and-their-readers): `Sources`, `SourceReader`,
      `ThreadsReader`, `TelegramReader`, `InstagramReader`, the limits (`KeptContent`)
    - [The queue of Kept pages](#the-queue-of-kept-pages): `PendingKeptPages`, `KeptPageReading`,
      tries, asking (`POST /api/links/kept-pages`), Links saved before (`SavedLinksPace`)
    - [Articles](#articles): the trial `links.articles.enabled`: `ArticleReader`, `ArticleText`
    - [Pages from home](#pages-from-home): `HomePages`, `HomePageReading`, the contract of
      `/api/downloader/pages`
    - [Pictures and videos in Kept pages](#pictures-and-videos-in-kept-pages): `PostPictures`,
      `PictureFetch`, `unused_post_picture`, `linkVideo`
    - [Kept videos](#kept-videos): `KeptVideos`, `CheckedVideo`, `VideoForm`, `/api/links/videos`,
      `UnusedFilesCleaner`
    - [Downloads of videos](#downloads-of-videos): `VideoDownloads`, `VideoState`, the two
      downloaders, `/api/downloader/jobs`, `PostVideos` (videos the app gets itself)
    - [The downloader program](#the-downloader-program): `downloader/`: yt-dlp, `pages.py`,
      `guarded.py`, the limits it must keep, its tests
    - [The iOS Shortcut](#the-ios-shortcut): `ShortcutKeys`, `/api/shortcut/**`, `FolderLabels`,
      `ShortcutMessages`, call limits
  - [`recipes`](#recipes): `RecipeService` (`recipe`), `RecipeFields`, covers (`RecipeCovers`,
    `CoverImage`), `UsuallyAtHomeService` (`usually_at_home`)
  - [`picture`](#picture): `SmallPictures`: a small safe JPEG out of anybody's file
  - [`files`](#files): `EncryptedFiles`, `LargeEncryptedFiles`, the folder and S3 stores below them
  - [`home`](#home): `module_choice`, `ModuleChoices.turnedOn` (Trial Modules)
  - [`mcp`](#mcp): the link to `backend-mcp.md`
  - [`command`](#command): `reset-password`, `generate-vapid-keys`; `@ConditionalOnWebApplication`
  - [`webapp`](#webapp): `WebBundleConfig`: the SPA fallback, caching headers, its own chain
- [API conventions](#api-conventions): JSON shape, timestamps and dates, which resources are REST
  and which go through sync
- [Errors](#errors): `ApiException`, `FieldErrors`, `ApiExceptionHandler` (I1, I3)
  - [Catalogue](#catalogue): every HTTP error code with its status; a new code's `ERROR_KEYS` entry
    - [Push result codes](#push-result-codes): the codes a push operation is rejected with, by table
    - [Field codes and `SERVER_ONLY` codes](#field-codes-and-server_only-codes): the codes inside
      `validation.failed` and their rules; the codes of MCP tools, the Shortcut, the downloader
- [Security, sessions, CSRF](#security-sessions-csrf): the security chains, public endpoints,
  sessions, CSRF, login limits
- [Flyway](#flyway): append-only (S5), Defaults, the server-only tables
  - [Migrations V1 to V32](#migrations-v1-to-v32): family, lists, notifications, medical, goals
  - [Migrations V33 to V51](#migrations-v33-to-v51): Assistants, Ideas, Pins, Module choices,
    Recipes
  - [Migrations from V52](#migrations-from-v52): Links, videos, Courses, Kept pages; the newest
- [Adding a syncable table](#adding-a-syncable-table): the steps from migration to client store,
  with the tests to copy
- [Testing](#testing): the one `Clock` and `TestClock`, the HTTP seam (T1)
  - [Shared helpers at a glance](#shared-helpers-at-a-glance): a table: which helper to use when
  - [Shared helpers in detail](#shared-helpers-in-detail): the methods of `Browser`, `SyncRequests`,
    `FreshInstallation`, `FakePushGateway`, `ListOperations`, `InMemoryFileStore` and others
  - [Kinds of tests](#kinds-of-tests): concurrency, shared rule cases, restarts, the scheduler step,
    real ports, rules as tests
  - [Running the tests](#running-the-tests): Gradle, `check.sh`, heap and context cache, parallel
    JVMs, a test that fails only sometimes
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
  ports run them, `goals` below), those of the Lessons rule,
  `web/src/features/lessons/cases/*.json`, to `lessons/cases/` (`lessons` below), and the push
  payload examples, `web/src/serviceWorker/fixtures/*.json`, to `push/fixtures/` (`notifications`
  below).
- AWS SDK for Java v2, only its `s3` module, for stored files (Documents, covers) in Cloudflare R2
  (#135): the S3-compatible client R2 documents, maintained by AWS and versioned by one BOM. It
  comes with the JDK's `URLConnection` HTTP client (`url-connection-client`); the Apache and Netty
  clients it would bring are excluded. MinIO's Java client was the alternative: it pulls OkHttp and
  Kotlin's standard library for the same three calls.
- metadata-extractor (#253), only to read which way up a photo is (EXIF) before it becomes a
  Recipe's cover; the JDK's `ImageIO` does the rest.
- Apache HttpClient 5 (#263; newer than Spring Boot 3.5's, whose core reads headers without a
  limit, CVE-2026-54399), only for reading the page of a saved Link:
  it connects to the very addresses its `DnsResolver` answers, so what was checked is what is
  connected to; the JDK's client looks the name up itself. jsoup, only to parse that page.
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
| `DOCUMENTS_ENCRYPTION_KEY`                                          | none (required)   | AES-256 key of stored files (Documents, Recipes' covers, Links' pictures), 32 bytes in base64 (`EncryptedFiles`) |
| `DOCUMENTS_FOLDER`                                                  | empty             | keeps the stored files in this folder (`FolderFileStore`; `scripts/dev.sh`) |
| `DOCUMENTS_S3_ENDPOINT`, `DOCUMENTS_S3_BUCKET`                      | none (required without `DOCUMENTS_FOLDER`) | the S3-compatible bucket of stored files: R2's `https://<account id>.r2.cloudflarestorage.com` and the bucket's name (`S3FileStore`) |
| `DOCUMENTS_S3_ACCESS_KEY_ID`, `DOCUMENTS_S3_SECRET_ACCESS_KEY`      | none (required without `DOCUMENTS_FOLDER`) | the bucket's API token (`S3FileStore`) |
| `VIDEOS_ENCRYPTION_KEY`, `VIDEOS_FOLDER`, `VIDEOS_S3_ENDPOINT`, `VIDEOS_S3_BUCKET`, `VIDEOS_S3_ACCESS_KEY_ID`, `VIDEOS_S3_SECRET_ACCESS_KEY` | as `DOCUMENTS_*` | the kept videos of Links: a key and a bucket (or folder) of their own, with the same rules (`VideosProperties`, `LargeEncryptedFiles`) |
| `VIDEOS_MAX_SIZE` (`links.videos.max-size`)                         | `1GB`             | the largest video taken (`KeptVideos`). The multipart limit of 20 MB stays for every other upload |
| `DOWNLOADER_SERVER_KEY` (`links.downloader.server-key`)             | none: no downloads | the key of the downloader on the server (`DownloaderKeys`), at least 32 characters, or the app doesn't start |
| `DOWNLOADER_HOME_KEY` (`links.downloader.home-key`)                 | none: the server's refusal is final | the key of the home downloader (#269), as long, and another one than the server's; alone it turns nothing on |
| `ARTICLES_ENABLED` (`links.articles.enabled`)                       | `false`           | the trial of keeping articles, «Сохранить текст» (`ArticleReader`, #319) |
| `SCREENSHOT_CLOCK_START` (`screenshot.clock-start`), with the profile `screenshot` | unset | `scripts/screenshot.sh --date` only: the local date-time the `Clock` reads at startup (`TimeConfig`) |

The `notifications.*` keys bind to `notifications.push.NotificationsProperties`. A missing or
blank VAPID variable, a subject that is not `mailto:`, or keys that are not one P-256 pair stop the
app at startup with a message naming the variable (`NotificationsConfigurationTest`). Tests get a
test-only pair from `src/test/resources/config/application.yml` (loaded on top of the main
`application.yml`); local runs and the image tests from `scripts/lib/dev-secrets.env`.

The `documents.*` keys bind to `files.FilesProperties` (named after
Documents, the first files stored; covers use the same bucket and key). A missing or blank
`DOCUMENTS_ENCRYPTION_KEY`, or one that is not 32 bytes in base64, stops the app at startup with a
message naming it (`files.FilesConfigurationTest`); tests and local runs get theirs from the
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

The MCP server's settings: [`backend-mcp.md`](backend-mcp.md#configuration).

Durations use Spring's format (`180d`, `15m`, `1h`). `spring.jpa.hibernate.ddl-auto` is `validate`
and `open-in-view` is off. A new setting needs a line in `deploy/.env.example` and in the `app`
service's `environment:` in `deploy/docker-compose.yml` (see [`deployment.md`](deployment.md)).

## Modules

The application package is `io.github.aborgatin.familyapp` (main class `FamilyAppApplication`).
Each top-level sub-package is a Spring Modulith module; its root package is its public API and its
sub-packages are internal (M1). `ModularityTest` runs `ApplicationModules.verify()`. A module's
public API is listed in its `package-info.java`: the Javadoc names every public top-level type of
the root package, as `{@link X}` or `{@code X}`, or `ModulePublicApiTest` (ArchUnit) fails with the
module and the type. `mcp` and `webapp` have none. The table lists what is internal.

| Module          | Internal |
| --------------- | -------- |
| `family`        | `family.auth`, `family.member`, `family.child`, `family.childfield` |
| `sync`          | `sync.internal` (`SyncController`, `SyncService`, `LiveUpdates`, `LiveUpdatesController`) |
| `lists`         | `lists.list` |
| `notifications` | `notifications.push`, `notifications.batch`, `notifications.reminder`, `notifications.schedule`, `notifications.announcement`, `notifications.dose`, `notifications.idea` |
| `medical`       | `MedicalNotFound` (the `medical.not_found` rejection), `Illness`, `IllnessEvent`, `Medicine`, `Document`, their repositories, `IllnessService` (`illness`), `IllnessEventService` (`illness_event`), `MedicineService` (`medicine`), `DocumentService` (`document`, the upload and the file), `DocumentsController`, `DocumentType` |
| `goals`         | `GoalsOverviewOfGoals` (`GoalsOverview`), `Progress`, `YearMarker`, `Streak` (the Java ports, #176), `Owner` (the module's visibility rule), `GoalsOfGoalLists` (`lists.GoalListGoals`), `UnratedMonthsOfGoals` (`notifications.UnratedMonths`), `GoalsProfile`, `GoalsProfileRepository`, `GoalsProfileService` (`goals_profile`, the Goals switch), `GoalsSwitchController`, `LifeArea`, `LifeAreaRepository`, `LifeAreaService` (`life_area`), `AreaRating`, `AreaRatingRepository`, `AreaRatingService` (`area_rating`), `Goal`, `GoalRepository`, `GoalService` (`goal`), `Habit`, `HabitRepository`, `HabitService` (`habit`), `CheckIn`, `CheckInRepository`, `CheckInService` (`check_in`), `MonthlyReview`, `MonthlyReviewRepository`, `MonthlyReviewService` (`monthly_review`), `ReviewableMonth` (the months a rating or review may be written for) |
| `ideas`         | `Idea`, `IdeaRepository`, `IdeaService` (`idea`), `IdeaComment`, `IdeaCommentRepository`, `IdeaCommentService` (`idea_comment`) |
| `links`         | `Folder`, `FolderRepository`, `FolderService` (`folder`), `VisibleFolders`, `StartingFolders`, `Link`, `LinkRepository`, `LinkDetails`, `LinkService` (`link`), `FolderPin`, `FolderPinRepository`, `FolderPinService` (`folder_pin`), `LastFolder`, `LastFolderRepository`, `LastFolderService` (`last_folder`), `LinkQueries` (`Links`), `PendingPreviews`, `LinkPreviews`, `LinkPictures`, `LinkPicturesController` (previews, #263; it serves posts' pictures too), `SeenPictures` (a picture only for who sees its Link); `KeptPage`, `KeptPageRepository`, `KeptPages` (`kept_page`), `KeptSummary`, `PageState`, `PendingKeptPages`, `KeptPageReading`, `PageTries` (when a page is asked for again, also for previews), `KeptPagesController` (Kept pages, #308), `KeptDraft`, `PostPictures`, `UnusedPostPictures` (their pictures, #310), `PostVideos`, `PostVideoGetting` (the videos the app gets itself, #314), `HomePages`, `HomePageReading`, `DownloaderPagesController` (pages from the home downloader, #317), `SavedLinksPace` (how often a post of a Link saved before is got, #318), `links.page` (the sources and their readers); `links.preview` (reading a page, #263); `links.shortcut` (the iOS Shortcut: its keys, chain, endpoints and texts, #266); `KeptVideos`, `KeptVideo`, `UnusedVideos`, `UnusedFiles`, `UnusedFilesCleaner` (what is still to be deleted from the buckets, #310), `LinkVideosController` (kept videos, #267), `links.video` (checking a video's file); `VideoDownloads`, `VideoState`, `LostDownloads`, `DownloaderController` (the downloader's jobs, #268), `Takings` (how long a downloader has a job), `links.downloader` (its key and chain); `links.access` (what the two chains with keys share), `BackgroundLoop` (the module's daemon threads), `LockedChanges` (what they write, under the `SyncLock`) |
| `lessons`       | `Course`, `CourseRepository`, `CourseService` (`course`), `VisibleCourses`, `CourseTable`, `CourseRow`, `CourseRowRepository` (what belongs to a Course), `CourseSchedule`, `CourseScheduleRepository`, `CourseScheduleService` (`course_schedule`), `CoursePayment`, `CoursePaymentRepository`, `CoursePaymentService` (`course_payment`), `LessonChange`, `LessonChangeRepository`, `LessonChangeService` (`lesson_change`), `CourseBreak`, `CourseBreakRepository`, `CourseBreakService` (`course_break`), `LessonFields`, `LessonsRule`, `CourseRecords` (what the rule reads); public: `Courses`, `CourseOverview`, `CourseStanding`, `Lesson` (#339), `Currency` |
| `recipes`       | `Recipe`, `RecipeRepository`, `RecipeService` (`recipe`), `CoverImage` (the cover's limits and error codes), `RecipeCoversController`, `UsuallyAtHome`, `UsuallyAtHomeRepository`, `UsuallyAtHomeService` (`usually_at_home`), `DeletedRecipes` (`lists.RecipesOfItems`); public: `Recipes` (reading them, #254, and what is usually at home, #256), `RecipeCovers` (storing, reading and deleting a cover), `RecipeFields` (what a push may set, checked: its limits) |
| `picture`       | none; public: `SmallPictures`, `UnusablePictureException` |
| `files`         | `FileStore`, `FolderFileStore`, `S3FileStore`, `FilesConfig`, `FilesProperties`, `LargeFileStore`, `FolderLargeFileStore`, `S3LargeFileStore`, `VideosProperties`, `Bucket`, `StoreSettings`; public: `EncryptedFiles`, `LargeEncryptedFiles` |
| `home`          | `ModuleChoice`, `ModuleChoiceRepository`, `ModuleChoiceService` (`module_choice`), `ModuleChoiceQueries` (`ModuleChoices`) |
| `mcp`           | `mcp.oauth` (the OAuth server for Assistants, client registration, the `/mcp` chain), `mcp.server` (the MCP tools and the scoped transport) |
| `error`         | `error.internal.ApiExceptionHandler` |
| `command`       | `PasswordResetCommand` (package-private) |
| `webapp`        | `WebBundleConfig` |
| `icon`          | none |
| `time`          | none |
| `text`          | none |

Dependencies: `family → error`, `family → sync`, `lists → sync`, `lists → error`, `lists → icon`,
`lists → text`, `icon → error`, `lists → family`, `sync → error`, `command → family`, `notifications
→ family`, `notifications → lists`, `notifications → sync` (the `mute` and `folder_mute` tables),
`notifications → lessons` (`Courses`, #339), `notifications → links` (`LinkAdded`, `FolderUnshared`,
`Links`), `notifications → home` (`ModuleChoices`), `notifications → medical`
(`MedicineDoseLogged`), `notifications → ideas` (its three events), `notifications → error`,
`medical → sync`, `medical → family` (`Person`, `Children`, `ChildDeleted`, `Members`,
`FamilyLock`), `medical → error`, `medical → files`, `ideas → sync`, `ideas → error`, `lessons →
sync`, `lessons → family` (`Person`, `Children`, `ChildDeleted`), `lessons → icon`, `lessons →
time`, `lessons → text`, `lessons → error`, `recipes → sync`, `recipes → error`, `recipes → files`,
`recipes → picture`, `recipes → lists` (`ItemNames`, `RecipesOfItems`), `links → sync`, `links →
error`, `links → icon`, `links → text`, `links → files`, `links → picture`, `links → lists`
(`Visibility`, `ItemNames`), `links → family` (`Members`, `FirstMemberRegistered`, `MemberJoined`,
`PasswordResetCompleted`), `home → sync`, `home → error`, `goals → sync`, `goals → family`
(`Members`, `FamilyLock`), `goals → error`, `goals → lists` (it implements `GoalListGoals` and
publishes `GoalDeleted`, both owned by `lists`, #158), `goals → notifications` (it implements
`UnratedMonths`, owned by `notifications`, for the month Reminder, #163), never `lists → goals` or
`notifications → goals` (`ModularityTest` checks both directions); `mcp → family` (`Members`,
`Children`, `PasswordResetCompleted`), `mcp → lists` (`Lists`, `ShoppingLists`, `ItemNames`), `mcp →
goals` (`GoalsSwitch`, `GoalsOverview`), `mcp → ideas` (`Ideas`, `IdeaStatus`, #197), `mcp →
lessons` (`Courses`, #340), `mcp → links` (`Links`, #265), `mcp → recipes` (`Recipes`,
`RecipeCovers`, `RecipeFields`, #254), `mcp → error`, and nothing → `mcp` (`ModularityTest`).
(`lists` reaches Members through `Operation.memberId()`, and `family` for the
`FirstMemberRegistered`, `MemberJoined` and `ChildDeleted` events, for `Children` (Child lists, #90)
and for `Members.byId` (an Item's Assignee must be a Member, #85); the spec also allows `FamilyLock`
when a ticket needs it.) The Version sequence and trigger are database objects from `V1`; `sync`
only reads `version_seq` for the push answer (see [`sync.md`](sync.md)).

Spec #5 asks for one module, `family`. `error`, `icon`, `command`, `webapp`, `time` and `text` go
beyond that scope on purpose, because none of them belongs to the Family domain and each is shared
or stands apart:

- `error`: the `{code, params}` error shape (I1) and its single MVC mapping. Every module throws
  `ApiException` and `FieldErrors`; keeping them in `family` would make each later module depend on
  `family` just to report an error.
- `icon`: `IconSet`, the pictures and colours the icon of a List or a Folder is chosen from
  (`picture` / `color` check a pushed code and throw the caller's error code). Neither feature owns
  it (#262).
- `command`: operator commands start the application without a web server and call other modules
  through their public API only, as an outside caller would. A separate module lets Modulith check
  that it never reaches into `family`'s internals.
- `time`: `InstallationTime`, the one reader of the JVM's default zone (`ClockTest`). In the root
  package, `family` using it made a cycle (root → `command` → `family` → root); a module that
  depends on nothing can be used by every module.
- `text`: `RussianNames.IN_ORDER`, names in the Russian order, as the web's `compareNames` sorts
  them. Lists, Folders and Courses are sorted by it, and none of them owns it.
- `webapp`: serving the web bundle (SPA fallback, caching headers, its own public filter chain) is
  infrastructure with no domain code and no dependency on any other module.

### `family`

Owns Family, Member, Invite, Password reset, Child, Child field and Child field value, plus
authentication, because Members are the principals. Sub-packages:

- `family.auth`: everything web and security: `SecurityConfig`, `SessionLogin`,
  `SlidingSessionCookieFilter`, `SessionTransactionConfig`, `PasswordResetCompletion`,
  `LoginLimits`, `ApiErrorWriter`, `AuthenticatedMember` and the
  controllers `AuthController` (`/api/auth`), `InvitesController` (`/api/invites`),
  `MembersController` (`/api/members`), `PasswordResetController` (`/api/password-resets`).
- `family.member`: `Member`, `Invite`, `PasswordReset` entities and repositories;
  `BootstrapService`, `LoginService`, `MemberService`, `InviteService`; `RegistrationRequest`
  (registration body and the shared static checks `checkPassword`, `checkDisplayName`);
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
  - `apply`: `Outcome.deleteWins`; an upsert of a known entry is `APPLIED` and writes nothing; of an
    unknown one: `validate()`, then the Child (`family.Children.known`) and the Child field must
    exist (`child.not_found` / `child_field.not_found`), a deleted one of either → `IGNORED`, then
    the value by the field's Value type, then the entry is inserted with `recordedAt` from the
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
- **`Person(memberId, childId)`** (public): whose a row is that belongs to one Member or one Child;
  exactly one is set (`Person.of` checks a pushed pair). The one place of the visibility rule:
  `visibleTo(viewer)` (a Child's: every Member; a Member's: that Member). `medical` (a card's rows)
  and `lessons` (a Course) use it, each with its own `*.not_found` rejection.
- **`ChildDeleted(childId)`** (public): `ChildService` publishes it inside the push operation that
  deletes a Child, right after the soft delete. Listeners are plain synchronous `@EventListener`s
  that soft-delete what belongs to the Child in the same operation (its Child field values); one
  that throws rejects the delete.
- **`FirstMemberRegistered(memberId)`** (public): `BootstrapService` publishes it after saving the
  first Member, inside the bootstrap transaction (which holds `FamilyLock`); Invite acceptance
  never does. Listeners are plain synchronous `@EventListener`s, so what they write commits or
  rolls back with the Member: `lists.list.ShoppingListDefaults` creates the Default Shopping lists
  and pins them for the Member (see `lists` below and "Defaults" under Flyway), and
  `links.StartingFolders` their Folder «Моё» (#262).
- **`MemberJoined(memberId)`** (public, #214): `InviteService.accept` publishes it after saving the
  Member and using up the Invite, inside the registration transaction (which holds `FamilyLock`);
  bootstrap never does. Listeners are plain synchronous `@EventListener`s, so what they write
  commits or rolls back with the Member: `lists.list.PinService` pins the Shared shopping lists with
  no Child for the new Member (their starting Pins), and `links.StartingFolders` creates their
  Folder «Моё» (#262).
- **`Children`** (public): `deletedMeanwhile(person, viewer, notSeen)` (the checks of a new sync row
  for a `Person`, an Illness's and a Course's: `true` when its Child was deleted meanwhile, so the
  row is stored deleted and `ignored`; throws when the viewer can't see it or the Child never
  existed), `known(id)` (a Child with this id was ever created, deleted or not) and
  `present(id)` (created and not deleted), for another module's rows that are about a Child, and
  `notFound(id)`, the `child.not_found` rejection. `lists` checks a new Child list's `childId` with
  it. For an Assistant (`mcp`, #173): `names()` (`whoami`) and `overview()` → `ChildOverview` per
  Child that is there, by name: birthday, age in full years today (the injected `Clock`, the JVM's
  zone; `null` without a birthday), Child color and Child avatar codes, and the Child profile, the
  latest value (highest Version) of each Child field that is there, in the fields' order, cleared
  values left out. It reads `child` with `JdbcTemplate`, like `Family`, so the `family.child` types
  stay internal.
- **`ChildDeleted(childId)`** (public): `ChildService` publishes it when a delete operation
  soft-deletes a Child, inside that push operation (its savepoint, under `FamilyLock`). Listeners
  are plain synchronous `@EventListener`s that soft-delete what their module keeps about the
  Child, each named `onChildDeleted`: `family.childfield.ChildFieldValueService` deletes the
  Child field values, `lists.list.ListService` the Child lists (see `lists` below),
  `medical.IllnessService` the Child's Illnesses and their events, `lessons.CourseService` the
  Child's Courses with all that belongs to them. A
  listener that throws rejects the delete operation.
- **One-time tokens** (`OneTimeTokens`): 32 random bytes, base64url without padding. Only the
  SHA-256 hash is stored (`token_hash BYTEA`). Used by Invites and Password resets.
- **Validation** collects every bad field in a `FieldErrors` and throws once. Body records read
  every field as a nullable `String`, so a missing or unknown enum value becomes a field code, not a
  parse error. Each body record validates itself: `RegistrationRequest.validate()`,
  `ChildFieldRequest.validate()` and `ChildRequest.validate(palette)` (a bean the check needs is
  passed in) return the normalized values or throw. Services call it before taking `FamilyLock`.
  Shared values are read one way, by `FieldErrors` (see Errors): an enum, a UUID, a
  `YYYY-MM-DD` day; a text's length by `FieldErrors.fits` (code points); optional text by
  `FieldErrors.trimmed` (trimmed, blank as `null`; a push operation's through
  `Operation.trimmedText`). An `HH:MM` time of day is `sync.TimeOfDay` (`parse`, read through
  `FieldErrors.parsed`, and `format`, which pulls write it with).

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
- `Operation(memberId, id, type, fields, via, quiet)`: `type` `UPSERT` / `DELETE`; `via` the
  Assistant's name (`Claude`, `ChatGPT`) for a write through an Assistant (`Writes`), `null` from a
  device (spec #167 "Notifications through an Assistant" reads it); `quiet` (`Writes.pushQuietly`,
  #179) for writes that send no Notifications, which `illness_event` honours for the dose
  Notification (a device's push is never quiet; the five-argument constructor is not quiet);
  `has(field)`, `text(field)`, `number(field)`, `bool(field)` and `uuid(field)` (a value of another
  JSON type, or text that isn't a UUID, is `validation.failed` / `value.invalid`) read the raw JSON
  fields; `optionalNonNull(field, read)` reads a field an upsert may leave out but never send as
  `null` (`null` when absent, `value.invalid` when `null`), e.g. `hideDone` and `keepBoughtInPlace`;
  `fixed(field, read, stored, refusal)` is a known record's field that never changes once created:
  the upsert may only repeat it (a Link's `address`, a List's `childId` and `goalId`, a Goal's
  `progressKind`).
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
(Item history: written by the server, read by the pull; the push may only delete a row).

`VisibleLists` (a bean) is A1 for the tables whose rows belong to a List: `find(listId,
memberId)` (the List, deleted or not, or `list.not_found`), `rowsVisibleTo(memberId, rows,
listIdOfRow)` (the pull's `visible` predicate, loading the Lists once with `findAllById`).
Items, Categories and Item history use it. `RequestFields` holds the field checks Lists,
Categories and Items share: `name` (1–100 code points after trim), `position` (required, finite),
and `listId(operation)` / `sameList(operation, listId)` for the create-only `listId` field.
`ItemService` looks an Item's List up once per operation and passes it on.

#### `ListService`

`lists.list`: `ListEntity` (named so it doesn't shadow `java.util.List`), `ListKind` (`SHOPPING`,
`TODO`, `WISH`) and `Visibility` (`PRIVATE`, `SHARED`), both code (S7); `ListRepository`;
`ListRequest` (merged fields → `validate()`: name 1–100 code points after trim, the Child name
limits; known kind and Visibility; `unnamedCategoryPosition` a finite number, 0 when a create leaves
it out) → `ListDetails`; `ListService`, the `list` `SyncableTable`:

- `apply`: another Member's Private List (not deleted) → `list.not_found` (A1,
  `ListEntity.notFound(listId)`, the one factory `ItemService` uses too); then `Outcome.deleteWins`;
  upsert merges the carried fields over the stored ones, validates, then `list.kind_immutable` if
  the kind changed, `list.owner_only` if a Member other than the Owner changed the Visibility (the
  same value is no change), and `list.wish_shared_only` for a Private Wish list; a delete by a
  Member other than the Owner is `list.owner_only` too. A create sets the Owner
  (`operation.memberId()`) and `createdAt`; neither ever changes. A Visibility change also gives the
  List's Items, Categories and Item history a new Version (`bumpVersionsInList` on `ItemRepository`,
  `CategoryRepository` and `ItemHistoryRepository`: a no-op UPDATE the trigger stamps), so the pull
  sends them again with or without their fields. A change to `PRIVATE` first removes the Assignee
  from every Item of the List, Done ones included (#85; `ItemRepository.clearAssigneesInList`), in
  the same operation; a change back to `SHARED` restores nothing. A delete soft-deletes the List,
  its Items, its Categories and its Item history (`markDeletedInList` on the three). All are bulk
  JPQL updates that flush and clear the persistence context, so later operations of the same push
  see them.
- `changesSince`: `name`, `kind`, `visibility`, `unnamedCategoryPosition`, `ownerId`, `childId`
  (`null` for an ordinary List), `createdAt`, `doneHiddenAt` (`null` until hidden),
  `keepBoughtInPlace`, `icon` and `iconColor` (`null`: the kind's); a tombstone for a deleted List
  and for another Member's Private List
  (`ListEntity.visibleTo(memberId)`).

#### Child lists and Goal lists

- Child lists (#90; `list.child_id`, nullable, → `child`): a create may carry `childId`
  (`Operation.uuid`; a non-UUID is `validation.failed`), stored for good
  (`ListEntity.childId`, `updatable = false`). An upsert of a known List may only repeat the
  stored value, `null` for an ordinary List (`list.child_immutable` otherwise, so a repeated push
  stays applied, S3). With a Child, after the checks of `apply`: kind `SHOPPING` →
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
  repeat it (`list.goal_immutable`). With a Goal, after the checks of `apply`: a kind other than
  `TODO` → `list.goal_todo_only`; Visibility `SHARED`, on create or later →
  `list.goal_private_only`; on create, a Goal that never existed or is another Member's →
  `list.goal_not_found` (`params.goalId`), one deleted meanwhile → `IGNORED`. `lists` asks through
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

#### Hide done, Keep bought, List icon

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
- List icon (#212; `list.icon` and `list.icon_color`, nullable, `V42`): an upsert may carry `icon`
  and `iconColor`, each a code from `icon.IconSet` (the pictures and the nine icon colours, the same
  codes as the web app's `shared/ui/iconSet.ts`) or `null` (back to the List kind's icon); each is
  kept as it is when absent, so an older client never wipes a chosen icon. An unknown code is 400
  `list.icon_invalid` / `list.icon_color_invalid` with `params.field` (`icon` / `iconColor`); a
  value that is not text is `validation.failed`. Any Member who sees the List may change it, as its
  name. `ShoppingListDefaults` gives Аптека `pill` / `pink`.

#### Pins and the Default Shopping lists

- **Pin** (`lists.list`, `V43`, #214; spec #13 "Pin"): the syncable `pin` table, a Member's
  «Закрепить на главной» of one List, as in "Adding a syncable table": `PinEntity`,
  `PinRepository`, `PinService` (the `SyncableTable`; rules in [`sync.md`](sync.md), pulled only by
  its own Member). Deleting a List soft-deletes its Pins, everyone's, in `deleteWithContent`
  (`PinService.listDeleted`), so a Child or Goal deleted takes them too; making it Private does
  not (no `ListUnshared` listener): the other Member's client hides such a Pin. Starting Pins: the
  migration pins every Shared, non-deleted shopping list with no Child for every Member;
  `ShoppingListDefaults` pins Супермаркет and Аптека for the first Member
  (`PinService.pinForFirstMember`); `PinService` listens for `family.MemberJoined` and pins the
  Shared shopping lists with no Child for the new Member. Tested by `lists.PinSyncTest`, and the
  migration by `lists.PinMigrationTest` (Flyway into a schema of its own up to `V42`, rows written
  there, then `V43`).

`ShoppingListDefaults` listens for `family.FirstMemberRegistered` and creates the Default Shopping
lists with server-made ids: Супермаркет (Shared, Owner the new Member, `unnamedCategoryPosition` 0
so the untitled add field comes first, then Categories «Еда» position 1 and «Бытовая химия» 2) and
Аптека (Shared, `unnamedCategoryPosition` 0), both pinned for the first Member (#214). Afterwards
they are ordinary Lists and Categories.
Tested by `lists.ShoppingListDefaultsTest`; that a failing Defaults listener rolls the registration
back, by `lists.ShoppingListDefaultsRollbackTest`.

#### Public API of `lists`

**Public API** (spec #104 "Events from lists", #109), for `notifications`:

- Events, published inside the push operation (`ItemService`, after the Item is saved), so a
  synchronous listener writes in its transaction and a rejected operation's savepoint rolls it back:
  `ItemAdded(listId, itemId, byMemberId, via)` for every created Item; `ItemAssigned(itemId,
  assigneeId, byMemberId, via)` (`via` the operation's Assistant, `null` from a device; #175) when
  an operation leaves an Item with a new Assignee (a create carrying one too), not for removing one
  nor for the one it already has (a repeated push stays silent, S3). The acting Member may be the
  Assignee; listeners decide. The next occurrence of a repeating Item (`ItemService.save`) publishes
  neither. `ListUnshared(listId)` (`ListService`,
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
- `ShoppingLists.planForRecipe(memberId, listId, recipeId, names)` (`RecipesToShopping`, #256): what
  putting a Recipe's names on a Shopping list comes to (added, already open, and the `Write`s to
  push), for `add_recipe_to_shopping`; it writes nothing. The rules are those of the web's
  `useShoppingLists().writes`: both run `shared/cases/toShopping.json`.
- `RecipesOfItems.deleted(recipeId)`: the interface `lists` owns and `recipes` implements: a link to
  a deleted Recipe holds no Item (sync.md "Items' links to Recipes").
- `ItemNames.key(name)`: the rule for comparing names in the Item history and Ingredients' (#255:
  case, ё/е and spaces around ignored), the web's `ingredientKey`. The search of Links compares by
  it too. Adding by hand (the web's `normalizedName`) and `mcp`'s `add_items` keep their own, which
  ignore case and spaces only.
- Reads "as seen by" a Member, for an Assistant (`mcp`, spec #167, #173), with Visibility
  (`ListEntity.visibleTo`: another Member's Private List, Goal lists included, is unknown):
  `seenBy(memberId)` → `SeenList` per List not deleted (name, kind, Visibility, `childId`,
  `goalId` and the Goal's name through `GoalListGoals.name`, open and Done counts), by name
  (`RussianNames.IN_ORDER`), Goal lists included; `contents(listId, memberId, includeDone)` →
  `ListContents` (the `SeenList`, a Shopping list's Categories by position with the Unnamed one at
  `unnamedCategoryPosition`, and `SeenItem`s in the List screen's order: open ones as added, on a
  Todo list by Due date first; then Done ones, most recently done first), or `list.not_found`
  (`ListEntity.notFound`); `openDueBetween(memberId, from, to)` → the open items whose Due date's
  **day** is from `from` (`null`: any day, overdue included) to `to`, as written, unlike the
  moment-based `dueBetween`; `search(memberId, text, kind, includeDone)` → Items whose text or
  Description contains `text` ignoring case (`Locale.ROOT`), open ones first. Tested through the
  MCP client by `mcp.McpReadToolsTest`.

#### Items

Items are in the same package (an Item belongs to its List): `ItemEntity` (`list_id`, `text`,
`category_id`, `description`, `due_date`, `due_time`, `repeat`, `assignee_id`, `done`, `done_by_id`,
`done_at`, `creator_id`, `created_at`), `DueDate` (a record of the day and the optional time of day,
`NONE` for no Due date), `Repeat` (enum `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`), `ItemRepository`,
`ItemRequest` (text 1–1000 code points after trim, description ≤ 10000 or blank = none) →
`ItemDetails`; `ItemService`, the `item` `SyncableTable`:

- `apply`: a known Item: deleted → `IGNORED`; its List not visible to the Member → `list.not_found`;
  upsert merges `text` / `description` over the stored ones and validates (`listId` naming another
  List → `validation.failed`), then sets Done when it carries `done` (`ItemEntity.markDone`), delete
  soft-deletes. An unknown Item: delete → `IGNORED`; upsert needs `listId` (`required` /
  `value.invalid`), whose List must exist and be visible (`list.not_found`, `params.listId`),
  deleted List → `IGNORED`; then `text` required. A create sets the Creator (`operation.memberId()`)
  and `createdAt`, and may carry `done`.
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
  text, categoryId, now)` in the same operation (Item history, below). A delete never touches
  the history.
- `changesSince`: `listId`, `text`, `categoryId`, `description`, `dueDate` (`YYYY-MM-DD`), `dueTime`
  (`HH:MM`), `repeat`, `assigneeId`, `done`, `doneById`, `doneAt`, `typed`, `creatorId`,
  `createdAt`; a tombstone for a deleted Item and for one whose List the Member may not see
  (`VisibleLists.rowsVisibleTo`).

#### Categories, Item history, `item_recipe`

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

Items' links to Recipes (#256) are in the same package: `ItemRecipeEntity` (`item_id`, `recipe_id`
with no foreign key, `list_id`), `ItemRecipeRepository` and `ItemRecipeService`, the `item_recipe`
`SyncableTable`; its rules are in sync.md "Items' links to Recipes". `ItemEntity` holds `typed` and
`taken_back`: `leftByRecipes()` decides what becomes of an Item without links, `bringBack()` undoes
it. Tested by `lists.ItemRecipesSyncTest`, with × and the other Member's change in either order.

Item history is in the same package: `ItemHistoryEntity` (`list_id`, `normalized_name`, `name`,
`last_used_at`, `category_id`; the server makes the id), `ItemHistoryRepository`
(`findByListIdAndNormalizedName`, `markDeletedInList`, `bumpVersionsInList`), `ItemHistoryService`,
the `item_history` `SyncableTable`:

- `apply` (#78): an upsert is `sync.read_only`. A delete: unknown or deleted row → `IGNORED`;
  its List not visible → `list.not_found`; else `ItemHistoryEntity.markDeleted()` (soft delete).
- `used(list, name, categoryId, at)`: only for a `SHOPPING` List; upserts the row of the List and
  the name's key (`lists.ItemNames.key`), setting the latest spelling, the Category and
  `last_used_at`, and reviving a deleted row (`ItemHistoryEntity.used` clears `deleted`): a later
  use beats an earlier delete. Called by `ItemService` inside the push's operation, so it rolls
  back with it. (A List's deleted history is never revived: nothing is written in a deleted List.)
- The Category a name last had (#255; `category_id`, `NULL` the Unnamed one), for a Recipe's
  Ingredients only: `moved(list, name, categoryId)` when an Item only changes Category (no use of
  the name, and a removed one stays removed), `categoryDeleted(id)` clears it. Tested by
  `lists.ItemHistoryCategorySyncTest` and `lists.ItemHistoryCategoryMigrationTest`.
- `changesSince`: `listId`, `name`, `categoryId`, `lastUsedAt`; a tombstone for a deleted row and
  for one whose List the Member may not see.

### `notifications`

Push messages (spec #104). Ticket #107 built the module's base: the Notifications switch's effect,
push subscriptions and the push gateway. #109 added Batches and the scheduler step, #110 Reminders,
#111 Mute, #121 Announcements (spec #120), #136 the dose Notification (spec #128), #196 Idea
Notifications (spec #189), #264 Notifications about Links and Mutes of Folders (spec #235).

#### Sending a push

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
- **Push payload contract**: the example payloads in `web/src/serviceWorker/fixtures/*.json` are its
  single source, fields and values (#114); what isn't visible in them is in frontend.md "PWA".
  `notifications.PushPayloadExamplesTest` has Members do what sends each one and compares the whole
  JSON, so a field renamed, dropped or added in a payload record fails there; the service worker's
  test reads the same files. A new payload type, optional field or code value gets an example file,
  a scenario in that test and its text in the web's `payloadExamples.test.ts` (an example missing
  from either fails). `PushPayloadExamplesCoverageTest` fails for a `<Type>Payload` record, a List
  kind or an Idea status without an example. Each payload is a record whose constant `type` is a
  `@JsonProperty` method and whose optional fields are `@JsonInclude(NON_NULL)`;
  `notifications.push.PushPayloads` writes it as JSON and builds the screen URLs.

#### The scheduler step

- **The scheduler step** (`SchedulerStep.run()`, public): one transaction stores the run's time
  (`notifications.schedule.StepRuns`, the single `scheduler_step` row, locked `FOR UPDATE`; it
  hands back the previous run's time, where the Reminders' window starts), finds the due Reminders,
  takes the due Batches out of the database (`PendingBatches.takeDue`, `FOR UPDATE SKIP LOCKED`,
  then deleted; due when the last change is `QUIET` = 2 minutes old or the first `LONGEST` = 10
  minutes old, constants; `Batches` turns them into Notifications) and records the catalog's new
  Announcements. All come back as `PushMessage`s (recipient, payload, urgency, TTL: each message
  carries its own, `PushMessage.notification` `NORMAL` 24 h, `reminder` `HIGH` 24 h,
  `announcement` `NORMAL` 7 days); after the commit each goes out through `Pushes.send` with its
  TTL and urgency, Notifications first, then Reminders, then the Announcement (or the Update
  summary). A push that throws (a database call on the way out) is logged and costs only itself;
  the rest of the step is still sent. A crash between the commit and the sending loses those pushes
  rather than sending them twice.
  `notifications.schedule.SchedulerConfig` runs it at second 0 of every minute (`@Scheduled(cron
  = "0 * * * * *")`), in the web app only (`@ConditionalOnWebApplication`, so no operator
  command runs it) and unless `notifications.scheduler.enabled` is `false` (the tests' setting).

#### Batches and Mutes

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
- **Sending a Batch** (`notifications.batch.Batches`), everything decided at send time: nothing when
  the List is gone or Private (a Child list is Shared). Recipients are `ListSummary.seenBy` but the
  actor; `Pushes.sendTo` leaves out those whose switch is off. Additions are the added Items that
  still exist (open or Done), in the order added; a recipient's assignments are the Items recorded
  as assigned to them that still exist and still have them as Assignee. A recipient with neither
  gets nothing. One push per recipient and Batch; several due Batches are separate pushes. The
  payload is a `notification`: `itemNames` holds the first three (`Batches.NAMED_ITEMS`: the server
  alone decides how many are named), `assignedItemName` a name only when exactly one Item is
  assigned, `via` the Batch's Assistant. Tested by
  `notifications.BatchesTest`, `BatchesSurviveRestartTest` and `SchedulerScheduleTest`; `via` end to
  end, an Assistant's `add_items` over `/mcp`, by `mcp.McpNotificationsTest`. A recipient who Muted
  the List (`notifications.mute.Mutes.mutedBy`, a live Mute at send time) gets no additions, only
  their assignments; a Batch pending when the List is Muted loses its additions for them, with
  nothing else to do.
- **Mute** (`notifications.mute`, V18, ticket #111): the syncable `mute` table, a Member's
  «Без уведомлений» on one Shared list, as in "Adding a syncable table": `Mute`,
  `MuteRepository`, `MuteService` (the `SyncableTable`; rules in [`sync.md`](sync.md), pulled only
  by its own Member). It listens for `lists.ListUnshared` and soft-deletes the List's Mutes in
  that push operation. `Mutes` (a bean) answers `Batches`. Tested by `notifications.MuteSyncTest`
  and `BatchesTest`.
- **Notifications about Links** (`notifications.batch.LinkBatches`, V53, ticket #264): a Batch per
  (actor, Folder), kept like a List's in tables of its own (`PendingLinkBatches`:
  `pending_link_batch`, `pending_link_batch_link`), with the same pauses (`PendingBatches.QUIET`,
  `LONGEST`) and `via`, taken by the same scheduler step after the Lists' Batches. It listens for
  `links.LinkAdded`, which already says what counts as added, and records a Private Folder's Links
  too: everything else is decided at send time through `links.Links`. Nothing goes out when the
  Folder is gone or Private; Links deleted or moved out by then are left out, and so are the
  recipient's own (another Member may move one in). A Member gets nothing when they Muted the Folder
  (`Mutes.folderMutedBy`) or have «Ссылки» off. **«Ссылки» is a Trial Module, so only a stored
  choice of "shown" counts as on** (`home.ModuleChoices.turnedOn`): making it live in the web app
  must also change this rule here, as a live Module is on for a Member who never chose. The payload
  is a `links`: `linkNames` the first three (`Batches.NAMED_ITEMS`) as their rows are called
  (`SavedLink.shownName`), each on one line and cut at 120 characters (`PushPayloads.cut`), and
  `addedCount`. Nothing is sent for an edit, a preview or a video. Tested by
  `notifications.LinkNotificationsTest` and, end to end, an Assistant's `add_links` over `/mcp`, by
  `mcp.McpNotificationsTest`.
- **Mute of a Folder** (`folder_mute`, V53, ticket #264): `FolderMute`, `FolderMuteRepository` and
  `FolderMuteService` in `notifications.mute`, as a List's Mute, with `links.FolderUnshared` for
  `ListUnshared`. Tested by `notifications.FolderMuteSyncTest`.

#### Announcements

- **Announcements** («Что нового», spec #120, ticket #121; `notifications.announcement`): the
  catalog is `AnnouncementCatalog` (public, the test seam): the entries `{id, title, body, url?}`
  in sending order. The real bean, `ResourceAnnouncementCatalog`, reads
  `src/main/resources/announcements.json` once at startup (deployment.md "Adding an Announcement
  to a release"); tests put a `@Primary` one of their own. `Announcements.takeNew(now)` runs
  in the step's transaction: for each entry `SentAnnouncements.recordIfNew` inserts an
  `announcement_sent` row (V19, `id` primary key, `ON CONFLICT DO NOTHING`). When exactly one row
  is new, that entry becomes one `PushMessage.announcement` per Member (`family.Members.all()`;
  Children are not Members); when two or more are, each Member gets one Update summary instead
  (spec #219, ticket #221): the `announcement` payload `Announcements.UPDATE_SUMMARY`, whose url is
  `/whats-new` (its text: deployment.md "Adding an Announcement to a release").
  `Pushes.sendTo` leaves out those whose switch is off, and they never get that one, even after
  turning it on. Mute does not apply. On the first step ever (`StepRuns` has no previous run,
  the Reminders' marker) `SchedulerStep` drops the pushes `takeNew` returns, so every entry is
  recorded and nothing is sent, and a new installation gets none
  of the old ones; the release that introduced Announcements shipped an empty catalog for the same
  reason on existing ones. A row is never deleted: a second step, a restart or a rollback and
  redeploy never sends an entry again, and a failed push still counts as sent. The payload is an
  `announcement`, the one with texts, as written (frontend.md "PWA"); its `url` is
  `Announcements.HOME_URL`, `/`, when the entry has none. Tested by
  `notifications.AnnouncementsTest`, which starts a second app on its database for the restart.
  The Announcement list's read API (spec #219, ticket #220), `AnnouncementsController`
  (`GET /api/announcements`, `@ConditionalOnWebApplication`): the catalog entries with an
  `announcement_sent` row (`SentAnnouncements.arrivals()`), in catalog order, each
  `{id, title, body, url?, arrivedAt}`: `url` left out (`@JsonInclude(NON_NULL)`) when the entry
  names none, `arrivedAt` the row's `sent_at`. A recorded entry since removed from the catalog is
  left out, and so is a catalog entry not yet recorded. Tested by
  `notifications.AnnouncementListTest`.

#### Reminders

- **Reminders** (`notifications.reminder.Reminders`): a step sends a Reminder for each open todo
  item whose due moment is after the previous step and at or before now (`lists.Lists.dueBetween`:
  the Due date at its time, or at `REMINDER_MORNING_TIME` without one, in the installation's `TZ`).
  After downtime the window starts at the stored time, but never more than `CATCH_UP` = 24 hours
  back; older Reminders are dropped. Before the first step ever ran (`last_run_at` null, a fresh
  database or the first start after V17) the window is empty, so an upgrade does not send a day's
  worth of old Reminders. There are no per-Item jobs and nothing records what was sent: each due
  moment falls into exactly one window, so a Due date reminds once, a Due date moved to a later
  moment reminds again then, one set to a moment already past never reminds, an item Done before its
  moment is not open, and the Repeat copy reminds at its own Due date. Recipients: the Assignee
  alone, otherwise `ListSummary.seenBy` (the Owner of a Private list, every Member for a Shared or
  Child one; a Private list's Items have no Assignee); `Pushes.sendTo` leaves out those whose switch
  is off. Mute does not apply. An Item of a Goal list (spec #151, #159) is left out by `dueBetween`
  unless `lists.GoalListGoals.checkpointsRemind(goalId)`: its Goal is ACTIVE and its Member's Goals
  switch is on (`goals.GoalsOfGoalLists`); its window passes meanwhile, so it is not sent later,
  even once the Goal is ACTIVE again (`notifications.GoalListRemindersTest`). The payload is a
  `reminder`. Tested by `notifications.RemindersTest`, which runs with `REMINDER_MORNING_TIME=08:30`
  (so the setting is seen to be read) and switches the JVM's default zone for one test (so `TZ` is).
- **The month Reminder** (spec #151, #163; also `Reminders`): its moment is the 1st of every month
  at `REMINDER_MORNING_TIME` in the installation's `TZ`, and it is sent when that moment falls in
  the step's window, the same window as above: so once a month, caught up for 24 hours after
  downtime, and nothing records what was sent. Recipients:
  `notifications.UnratedMonths.membersToRemind(month)` for the month just ended, which
  `goals.UnratedMonthsOfGoals` answers with the Members whose Goals switch is on and who have no
  live Area rating for it; `Pushes.sendTo` leaves out those whose Notifications switch is off. The
  payload is the `monthReminder` of the contract: `month` (`YYYY-MM`) and `url`
  `/goals/reviews/YYYY-MM` (`PushPayloads.monthlyReviewUrl`); the worker writes «Итоги месяца» /
  «Пора оценить ноябрь». This departs from the spec, which had the server send `{title, body, url}`
  with the Russian text and no new push kind: CODING_STANDARDS I1 keeps natural-language text out of
  the backend, so the month travels as a code like every other Reminder, and its worker ships in the
  same release (deployment.md "Adding an Announcement to a release", the exception to "Empty catalog
  first"). Sent as a Reminder (`PushMessage.reminder`: high urgency, a day's TTL). Tested by
  `notifications.MonthReminderTest`.
- **The Reminder of a Course due a Payment** (spec #330, #339; also `Reminders`): its moment is
  `REMINDER_MORNING_TIME` of each day with a Lesson to pay at, in the same window. A step looks at
  today's morning and, after downtime, yesterday's, and only when one of them is in the window asks
  `lessons.Courses.toPayOn(day)`: due as of that day, by the records as they are now, with a Lesson
  that day that isn't cancelled. So a Course that stays due between Lessons sends none, and a change
  made after the morning sends nothing. When the clocks go forward the window can hold both
  mornings: a Course is then reminded of once, for the later day. Recipients: every Member for a
  Child's Course, the Member alone for their own. The payload is a `courseReminder` (`day`, the
  count that morning as `left`, the Package). Its worker ships in the same release (deployment.md
  "Adding an Announcement to a release"). Tested by `notifications.CourseReminderTest`.

#### Dose and Idea Notifications

- **The dose Notification** (spec #128 "Notification", ticket #136;
  `notifications.dose.DoseNotifications`): `medical` publishes `MedicineDoseLogged(childId,
  illnessId, byMemberId, via)` when a push operation creates a `MEDICINE_DOSE` on a Child's card
  (not for an edit, a Member's card, another kind, a dose ignored for a deleted Illness, a dose
  dated more than a day back, or a quiet operation: an Assistant import, #179). "More than a day
  back" is `IllnessEventService`'s rule for every push, a device's or an Assistant's: the dose's
  date and time as written (an untimed one at the end of its day) before now − 24 h in the
  installation's zone (`InstallationTime.now`; `DoseNotificationTest`). `via` (the Assistant, `null`
  from a device) goes into the payload as `via`, left out when `null`. A
  `@TransactionalEventListener` (after commit, so a rolled-back push sends nothing; once per commit,
  so sent once) reads the recipients and payload and hands the sends to the class's own
  single-thread executor (`dose-push`, a daemon, as `sync`'s `LiveUpdates` has for heartbeats), so a
  slow push service (the gateway's 30 s timeouts) never delays the sync answer. One thread sends
  them one at a time in the order the doses were logged. Not batched, not through the scheduler step
  (that would wait up to a minute), Mute does not apply. Recipients: `family.Members.all()` but the
  actor; `Pushes.sendTo` leaves out those whose switch is off. One `PushMessage.notification`
  (`NORMAL`, 24 h) per recipient and dose; a push that throws is logged and costs only itself (the
  sync push already succeeded). As with the step, a crash or stop before a queued push is sent loses
  it rather than sending it twice. Nothing is sent when the actor or the Child is gone by then
  (`family.Children.name`). The payload is a `dose`, which never carries the Medicine or the amount.
  A dose logged offline notifies when its push reaches the server. Tested by
  `notifications.DoseNotificationTest`.
- **Idea Notifications** (spec #189 "Notifications", ticket #196;
  `notifications.idea.IdeaNotifications`): `ideas` publishes three events inside the push operation.
  `IdeaProposed(ideaId, ideaTitle, byMemberId, via)` when an Idea is created (not for an edit);
  `IdeaCommented(ideaId, ideaTitle, ideaAuthorId, participants, text, asksAuthor, declines,
  byMemberId, via)` for each new comment, `participants` the author and every Member who has
  commented, the writer included, each once; `IdeaStatusChanged(ideaId, ideaTitle, ideaAuthorId,
  status, byMemberId, via)` when a push moves an Idea to another status (not the same one again, and
  never for the `declined` a declining comment sets: its `IdeaCommented` tells that). `via` is the
  operation's Assistant, `null` from a device: the Ideas tools' writes (#197) carry it, so each of
  their pushes says «<Имя> через Claude» (`mcp.McpIdeasToolsTest`). Each is handled as the dose
  Notification is: a `@TransactionalEventListener` after the commit reads the actor
  (`family.Members.byId`; gone, nothing is sent) and hands the sends to the class's own
  single-thread executor (`idea-push`), in the order the changes were made. Sent at once, never
  batched, Mute does not apply, never to the actor; `Pushes.sendTo` leaves out those whose switch is
  off. Recipients: a new Idea, `family.Members.developers()` (the New Ideas switch on); a comment,
  every participant, where the Idea's author gets `question` for a Question to the author and
  `decline` for a declining comment (one push, the reason as its text) instead of `comment`; a
  status change, the author. One `PushMessage.notification` (`NORMAL`, 24 h) per recipient and
  event. The payload is an `idea`: its `text`, the comment, is cut at 120 code points with «…»
  (`PushPayloads.cut`, measured by `FieldErrors.fits`), since a 4000-character comment
  would not fit a push's 4 KB. Tested by `notifications.IdeaNotificationsTest` (three Members, who
  gets each push and who does not).

### `medical`

Medical cards (spec #128, tickets #129, #130, #131, #132, #133, #136): everything goes through the
sync push and pull, except uploading and downloading a Document's file (`/api/documents`); the one
public API is the event `MedicineDoseLogged`, published by `IllnessEventService` for a new dose on a
Child's card, never for an edit, a move or a quiet operation (#179) (`notifications` sends the dose
Notification), and the read `MedicalCards` (below). A card is not a row: `illness` and
`illness_event` rows name their person. The Family's Medicines (`medicine`) belong to no card: every
Member sees them.

- Who sees a card is `family.Person`'s rule (see [`family`](#family)); `MedicalNotFound.of(param,
  id)` is the `medical.not_found` rejection.
- `IllnessService` (the `illness` `SyncableTable`): an operation on a row the pusher can't see is
  `medical.not_found`; creating checks the person (not another Member, a Child that exists) and
  stamps `createdAt` from the `Clock`; an edit renames and describes (#131), ends or resumes
  (`ended`) and moves (`position`) (#132), and refuses a different `kind` (`value.invalid`: the kind
  is fixed at creation); a delete also soft-deletes its events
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
- The files are in the [`files`](#files) store, under `Document.objectKey(id)`, `documents/<id>`.
- `DocumentUploads` (#180), implemented by `DocumentService`: the app's own upload for a file whose
  bytes arrived another way (an Assistant's PUT): the same checks, storage and row, on the
  uploader's own card or a Child's, on no Illness event, and only of `ASSISTANT_TYPES` (PDF, JPEG,
  PNG: a HEIC is `document.unsupported_type`); answers the id and
  Version. `maxSize()` is the multipart limit (20 MB). A sync upsert then puts the Document on an
  event once (`illnessEventId`, sync.md, Push).
- `MedicalCards` (#178), the public read for an Assistant (`mcp`), implemented by
  `MedicalCardReads`: for a viewer, their own card (`childId` `null`) or a Child's that is there
  (else `medical.not_found`, `params.person`, which is also what another Member's id gets):
  `history` (Illnesses by their latest event, newest first; Conditions by `position`; each with its
  events by date and time, a dose with its Medicine's name, an event with its Document's id; and the
  Family's Medicines that aren't deleted, by name), `documents` (newest first, each with its Illness
  event and that event's Illness) and `document` (one the viewer sees, with its decrypted file;
  `medical.not_found` or `document.file_missing` as the download), and `illness` (#179: an Illness
  or Condition the viewer sees and that isn't deleted, with its card's `childId`, kind, name and
  `ended`; else `medical.not_found`, `params.illnessId`), and `records` (#180: the state of records
  by id, each an Illness, an event or a Document on a card the viewer sees, deleted ones included:
  `table`, Version, `deleted`, `childId`, what it is `on` (an event's Illness, a Document's event)
  and what it `holds` that isn't deleted (an Illness's events, an event's Document), for
  `undo_import`). Kinds are lower-case codes (`illness`, `condition`, `medicine_dose`, `pdf`…);
  deleted rows are left out.
- Tested by `medical.MedicalCardSyncTest`, `medical.MedicineSyncTest`, `medical.DocumentsTest`
  (the upload and download, retries, limits, types, visibility, editing, deletion and the Child
  cascade removing files), `medical.DocumentUploadOverHttpTest` (on a real port: the multipart
  limit, no plaintext in the temporary folder).

### `goals`

«Цели и сферы» (spec #151; tickets #154, the Goals switch, #155, Life areas, #156, Area ratings,
#157, Goals, #158, Goal lists and By tasks, #160, Habits and Check-ins, and #161, From habit). Every
row of the module belongs to one Member and carries `memberId`. The Goal list itself lives in
`lists` (see there); `goals → lists` only.

- `Owner(memberId)`: the one place of the visibility rule, as `family.Person` for a Member's card:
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
  operation's when it carries it or the row is new, else the kept one); `FieldErrors.isWhole` is
  the whole-number check of a rating, a year and a count; `YearMonthConverter` stores a month
  (`area_rating.month`, `monthly_review.month`) as `YYYY-MM` text while entities and repositories
  use `YearMonth`.
- Delete handling: Life areas, Goals and Habits are delete-wins (`Outcome.deleteWins`); Area
  ratings, Check-ins and Monthly reviews have name-based ids (sync.md "Client UUIDs"), so the same
  id comes back when the Member rates, checks in or answers again, and they use
  `Outcome.upsertRestores` instead: an upsert restores a deleted one, unless its parent is deleted
  (`ParentRows.deleted`).
- Tested by `goals.GoalsSwitchTest`, `goals.LifeAreasSyncTest`, `goals.AreaRatingsSyncTest`,
  `goals.GoalsSyncTest`, `goals.HabitsSyncTest`, `goals.CheckInsSyncTest` and
  `goals.MonthlyReviewsSyncTest` (with a `TestClock`), `lists.GoalListsSyncTest` (the Goal list) and
  `goals.GoalsVisibilityTest`, a parameterized test with one case per module table (a table added to
  the module adds its case to `tables()`), plus the Goal list's `list` and `item` cases (their
  Member field `ownerId` / `creatorId`, the rejection `list.not_found`).

#### The Goals switch and Life areas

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
  (`name` trimmed and `position` required, `anchor` optional; the Owner from
  `operation.memberId()`); of a known one changes the `name` (required), `anchor` (blank clears it)
  and `position` it carries; a delete soft-deletes it. Delete wins. No limit on their number.
  Another Member's is `goals.not_found` (`params.lifeAreaId`); `changesSince` leaves out another
  Member's, with no tombstone (`memberId`, `name`, `anchor`, `position`). Deleting a Life area
  soft-deletes its Area ratings of every month in the same operation
  (`AreaRatingService.deleteRatingsOf`, #156) and moves its Goals and Habits to «Без сферы»
  (`GoalService.leaveLifeArea`, `HabitService.leaveLifeArea`, #160). `LiveLifeAreas` looks a written
  Life area up for its Member: `visible(lifeAreaId, memberId)` (an Area rating's) is the Member's,
  deleted or not, else `goals.not_found`; `liveOrNone` is the one a Goal or Habit is put in, `null`
  for none or a deleted one. `InstallationDay.today(clock)` is the day the module's date checks use.

#### Area ratings and Monthly reviews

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
- `MonthlyReviewService` (`monthly_review`, #162): the id is the client's UUID v5 of the month in
  the Member's id (sync.md "Client UUIDs"), so every device answers a month in one row (a partial
  unique index on (`member_id`, `month`) among live rows backs it; a second id for a month that has
  a live review is `ignored`). An upsert of an unknown id creates the pusher's review (`month`
  `YYYY-MM` required); of a known one sets the answers it carries (Last write wins per field; the
  month never changes), restoring a deleted one with only those answers (not delete-wins; `ignored`
  when the month has a live review under another id). Each answer, `worked`, `didnt` and `focus`, is
  optional, trimmed (blank is none) and at most 2000 code points (`too_long`). The month, also for a
  change or a delete, is the current or the previous one with a day's leeway (`ReviewableMonth`,
  shared with `AreaRatingService`), else `area_rating.month_out_of_range`. Any operation on another
  Member's review is `goals.not_found` (`params.monthlyReviewId`). Pull: `memberId`, `month`,
  `worked`, `didnt`, `focus`.

#### `GoalService`

- `GoalService` (`goal`, #157): an upsert of an unknown id creates the pusher's Goal (`year`,
  `name`, `status`, `progressKind` required; `why`, `lifeAreaId` optional; `createdAt` from the
  `Clock`). `progressKind` is `NUMBER`, `FROM_HABIT` (#161), `BY_TASKS` (#158) or `NONE` (the client
  counts FROM_HABIT and BY_TASKS); another value is `value.invalid`. A NUMBER Goal needs `start` and
  `target` (`current` starts at `start`, `unit` optional). A FROM_HABIT Goal needs `habitId`, a live
  Habit of the pusher's (none or a deleted one is `goal.habit_required`; another Member's or an
  unknown one `goals.not_found`, `params.habitId`), checked on every upsert, and `target`, a whole
  number of Check-ins from 1 (else `value.invalid`); it stores no start, current or unit. A BY_TASKS
  or NONE Goal stores no numbers. An upsert of a known one changes the fields it carries; a past
  year's Goal stays editable. The year of a new Goal, or a changed one, is this year, or next year
  from 1 November (decided after spec #151, frontend.md "Goals"), by the `Clock` in the
  installation's zone with a day's leeway either way (31 October takes next year's), else
  `goal.year_out_of_range`; a carry-over is a new Goal, so it is checked the same way. A NUMBER
  Goal's `target` ≠ `start` (either direction), else `goal.target_equals_start`; a different
  `progressKind` on a known Goal is `goal.progress_kind_immutable`. Becoming ACHIEVED stamps
  `achievedOn` with the day the device sent with it (`achievedOn`, `YYYY-MM-DD` as written, like a
  Check-in's day: any past day, today with a day's leeway, never later, else `value.invalid`; #162),
  so a Goal achieved offline near a month's end counts in the month it was achieved in; without one,
  the server's date. Staying ACHIEVED keeps the day whatever is sent, leaving it clears it (a check
  constraint keeps the two in step). A Life area of another Member's or an unknown one is
  `goals.not_found` (`params.lifeAreaId`); a deleted one leaves the Goal in none. Any operation on
  another Member's Goal is `goals.not_found` (`params.goalId`). A delete soft-deletes it (delete
  wins) and publishes `lists.GoalDeleted`, so its Goal list goes in the same operation.
  `GoalsOfGoalLists` answers `lists.GoalListGoals`: `presence`, the Member's own Goal, deleted or
  not, else unknown; `checkpointsRemind` (#159), whether the Goal is live and ACTIVE and its
  Member's Goals switch is on, for the Reminders of its checkpoints. Deleting a Life area clears
  `lifeAreaId` on its Goals of every year in the same operation (`GoalService.leaveLifeArea`). Pull:
  `memberId`, `year`, `name`, `why`, `lifeAreaId`, `status`, `achievedOn`, `progressKind`, `start`,
  `target`, `current`, `unit` (numbers as JSON numbers, `null` for a NONE Goal; a FROM_HABIT Goal's
  `target` only), `habitId` (`null` but for FROM_HABIT), `createdAt`.

#### Habits and Check-ins

- `HabitService` (`habit`, #160; ADR-0011): an upsert of an unknown id creates the pusher's Habit
  (`name` trimmed, `period` `DAY` | `WEEK` | `MONTH`, `timesPerPeriod` and `createdOn`, a day as
  written, required; `lifeAreaId`, `stopped` and `stoppedPeriods` optional, not stopped by default);
  of a known one changes the fields it carries, never `createdOn`; the server sets `createdAt`, the
  order they are listed in. `timesPerPeriod`, of a new Habit or after any change of it or of the
  period, is a whole number, 1 for DAY, 1–7 for WEEK, 1–28 for MONTH, else
  `habit.target_out_of_range` (a check constraint backs it). The client stops and resumes it:
  `stopped` and `stoppedPeriods`, a JSON list (`jsonb`) of `{from, to}` days, `to` on or after
  `from`, or `null` while it lasts (else `value.invalid`), which the client's Streak skips. A Life
  area as for a Goal (`liveOrNone`). Any operation on another Member's Habit is `goals.not_found`
  (`params.habitId`). A delete soft-deletes it (delete wins) with its Check-ins
  (`CheckInService.deleteCheckInsOf`, which returns their days) and turns every live FROM_HABIT Goal
  counting it, of every year, into a NUMBER Goal in the same operation (`GoalService.countManually`,
  #161): `start` 0, the same `target`, `current` its Check-ins dated in the Goal's year, no `unit`
  (a unit such as «отметок» would be natural-language text written by the server, which I1 rules
  out; the client writes it in the same push, after the Habit's delete, frontend.md "Goals"),
  `habitId` cleared. That is the only change of a Progress kind, made only by the server; the Goal
  reaches devices through the pull, and a client pushing another `progressKind` still gets
  `goal.progress_kind_immutable`. Pull: `memberId`, `name`, `lifeAreaId`, `period`,
  `timesPerPeriod`, `stopped`, `stoppedPeriods`, `createdOn`, `createdAt`.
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

#### `GoalsOverview` and the Java ports

- `GoalsOverview` (#176, spec #167), the module's read for other modules (an Assistant's
  `get_goals_overview` and `get_month_review`), implemented by `GoalsOverviewOfGoals`: only the
  Member's own rows, and only while their Goals switch is on, else `goals.disabled` (409, no
  params). `overview(memberId, year)` (`null`: this year): the Life areas in order with Anchors; the
  year's Goals in the hub's order (by Life area, «Без сферы» last, then active, paused, achieved,
  dropped, then by creation), each with its progress (`value` of `target`, `percent`, `ahead` of the
  Year marker or not; `null` for None), its Goal list's id (`listId`) and open steps; the Habits by
  creation with this period's Check-ins and the Streak. By tasks counts the Goal list's open and
  Done items from `lists.Lists.seenBy` (hidden Done items included, as on the web) and reads the
  open steps with `Lists.contents`. `review(memberId, month)`: the month's Area ratings in Life area
  order with the previous month's value, what changed (the web's «Как прошёл месяц»: Habits there by
  the month's end with their Check-ins in it, one stopped all month with none left out; Goals whose
  `achievedOn` is in it; Goal list items Done in it, by the installation's zone) and the three
  answers; a `null` month is the one the review screen opens on (the previous month in days 1–7
  while it has no Area rating, else the current one, web `defaultReviewMonth`). For the write tools
  (#177): `lifeAreas(memberId)`, `goal(memberId, goalId)` (any year, its progress against its own
  year's Year marker), `habit(memberId, habitId)` (with its `stoppedPeriods`, for `update_habit`,
  #203) and `checkedIn(memberId, habitId, day)`; another Member's, a deleted or an unknown Goal or
  Habit is `goals.not_found` (`params.goalId` / `habitId`). "Today" is `InstallationDay.today`.
- **Java ports** (spec #167 "Java ports"): `Progress` (Number, By tasks, From habit, `checkInsIn`),
  `YearMarker` and `Streak` (the Streak and `thisPeriod`) are the web's `goalRules.ts` and
  `habitRules.ts` rules in Java, in doubles as the web computes them; `GoalRowIds` (#177) is
  `goalsRows.ts`'s `areaRatingId`, `checkInId` and `monthlyReviewId` over `nameBasedId`
  (`sync.NameBasedId`: UUID v5, SHA-1 of the namespace's 16 bytes and the name in UTF-8), so a
  server write and a phone's are one row. Both sides run the same case files,
  `web/src/features/goals/cases/{progress,yearMarker,streak,nameBasedId}.json` (the web's `it.each`,
  the server's `goals.GoalRuleCasesTest`); a rule change changes the cases, and both sides follow.
  The web stays the source of truth for the UI.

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
  `declines` booleans (absent is false); the writer is the pushing Member (`authorId` in the fields
  is ignored) and `createdAt` the `Clock`'s. `asksAuthor` from the Idea's author is
  `idea.question_from_author`. Append-only: an upsert of a known id changes nothing (`APPLIED`), a
  delete is `sync.read_only`. Applying it, after saving the comment, the server sets the Idea's
  `lastActivityAt` and, when it `declines`, its status to `declined` (a move, any status), so the
  comment's Version is below the status's. Deleting an Idea (`IdeaService`) soft-deletes its
  comments first (`deleteCommentsOf`). The comment stores the push's `via` (#197). Pull: `ideaId`,
  `authorId`, `text`, `asksAuthor`, `declines`, `createdAt`, `via`. Tested by
  `ideas.IdeaCommentsSyncTest`.
- `IdeaStatus`: the status as an enum, stored and sent as its lowercase wire name
  (`IdeaStatus.Column`, a JPA converter).
- `Ideas` (#197), the module's read API for `mcp`: `all()` every Idea not deleted, newest
  `lastActivityAt` first, then id, and `byId(id)` (empty for none or deleted), each an `IdeaView`
  with its Discussion oldest first (`CommentView`s with `via`) and `awaitingAnswer()`, computed as
  the web computes it (the latest Question to the author with no later comment by the author).
- Tested by `ideas.IdeasSyncTest` (two Members, with a `TestClock`).
- The New Ideas switch «Новые идеи» (#195, renamed by #225) is `member.developer` in `family`, not
  here: the Member's own profile field, off by default, changed by `PATCH /api/members/me`
  `{developer}` and returned in the session's `member`, like `notificationsEnabled`; no endpoint
  changes another Member's. Tested by `family.NewIdeasSwitchTest`. `family.Members.developers()`
  lists the Members with it on, for the new-Idea push.
- Events (#196, the module's public API): `IdeaProposed` (`IdeaService`, a create),
  `IdeaStatusChanged` (`IdeaService`, a move to another status) and `IdeaCommented`
  (`IdeaCommentService`, a new comment, with the Discussion's participants), published inside the
  push operation after the write; `notifications.idea` sends the pushes (see `notifications`).

### `lessons`

«Занятия» (spec #330, #332, #334, #335, #337, ADR-0017): the Courses of a Child or of a Member. Only
what a Member says is stored; the Lessons and the count of paid ones left are computed. Written only
by the push; read by the pull (rules: sync.md "Courses") and, computed, through `Courses`.

- `Courses` (public, #339): `seenBy(memberId)`, the Courses a Member sees (a Child's and their own,
  finished ones included) as they stand today, by name; `toPayOn(day)`, every Member's Courses due a
  Payment with an uncancelled Lesson on that day, for the Reminder.
  Each is a `CourseOverview`: its person, name, Package, first and finished day, Payments (newest
  first) and `CourseStanding`, that is the count, whether it is due, the next and the past
  `Lesson`s. One query per table, then the rule in memory. For the Assistants' writes (#340) it also
  has the app's own day limits, `takesLessonOn` and `takesPaymentOn`, `hasScheduledLesson(day)`, for
  undoing a move, and `keepsMove(scheduledDay, day)`, whether the rule counts a move. Tested by
  `CoursesTest`, the limits by `mcp.McpLessonsToolsTest`.
- `LessonsRule`: the server's copy of the web's counting rule and «Due a Payment»
  (`courseLessons.ts`, frontend.md "Lessons"), pure, given the day. `LessonsRuleCasesTest` runs
  every case of the web's `courseLessons.json`, so change the rule there first; a field of a Course
  that `CourseRecords` doesn't have fails the case. It also runs the random Courses of
  `courseLessonsRandom.json`, answered by the web's rule (frontend.md "Lessons"). It walks the days
  from the Course's first one, so it is not for every scheduler step.

- `CourseService` (the `course` `SyncableTable`): a Course's person (`family.Person`) and first day
  are fixed when it is created. Deleting one, or its Child (`onChildDeleted`), deletes what belongs
  to it: every `CourseTable` bean, injected as a list.
- `CourseTable<R>`: the base of every table whose rows belong to a Course (`CourseRow`, read through
  a `CourseRowRepository`). It is the one place of what they share: an operation on a row of a
  Course the pusher can't see is `lessons.not_found`, one of a deleted Course is `ignored`, the pull
  leaves out the rows of Courses the Member can't see, and `deleteAllOf(courseId)` is the cascade. A
  new table extends it and writes only its own fields; `CourseService` doesn't change.
- `CourseScheduleService` (`course_schedule`, a `CourseTable`): a version's id is
  `CourseSchedule.idOf(courseId, appliesFrom)`, the UUID v5 the app computes too. It
  refuses a version from a day before the change was made, and deleting one that already applied
  (`changedOn`; sync.md "Courses", #336).
- `CoursePaymentService` (`course_payment`, a `CourseTable`, #334): Payments, with the pushing
  Member as `recordedById` and `Operation.via()` as `via`, set once.
- `LessonChangeService` (`lesson_change`, a `CourseTable`, #335): cancelled, moved and added
  Lessons. The id of a change to a scheduled Lesson is `LessonChange.idOf(courseId, scheduledDay)`,
  restorable (`Outcome.upsertRestores`); an added one (no scheduled day) is delete-wins.
- `CourseBreakService` (`course_break`, a `CourseTable`, #337): Breaks, delete-wins; a second one
  that isn't over is `course_break.exists`. The last ended one is the Course's Break with the
  greatest `lastDay` before today; when a Course was last resumed is `Course.resumedDay()`.
- `LessonFields`: the checks more than one of these tables needs: a number of Lessons, a sum, and
  the days a schedule version, a Break or a changed Lesson may have (`isCourseDay`, `latestDay`:
  from the Course's first day to a year ahead, with a day's leeway).
- `VisibleCourses`: which Courses a Member sees, for `CourseService` and every `CourseTable`;
  repository-backed, so no service depends on another.

### `links`

Links «Ссылки» (spec #235, #262): Folders, the Links in them, each Member's Pins of Folders and the
Folder each used last. Written only by the push and read only by the pull (rules: sync.md "Folders",
"Links", "Folder Pins"); its only REST endpoints are the iOS Shortcut's and its keys', and the
Links' pictures and videos, and a Kept page's: asking for it again, and its pictures (below). It
copies the patterns of `lists`, not its tables; `Visibility` is the one type it takes from there.

- `FolderService` (`folder`), `LinkService` (`link`; `LinkDetails` checks the address, title,
  description and note, and that a saved Link's address stays as it is, #280), `FolderPinService`
  (`folder_pin`), `LastFolderService` (`last_folder`, pull-only: written by `LinkService` with the
  Link). `VisibleFolders.find` is the one place of "unknown, or another Member's Private one:
  `folder.not_found`".
- `StartingFolders`: the Private Folder «Моё» (`starting: true`) for a new Member, on
  `family.FirstMemberRegistered` and `family.MemberJoined`; the Members already there got theirs
  from `V52`. Deleted, it is never made again.
- Tested by `links.FoldersSyncTest`, `links.LinksSyncTest`, `links.FolderPinsSyncTest`,
  `links.StartingFolderMigrationTest` (V52 on a database with Members), `links.LinkEventsTest` and
  `links.LinksQueryTest`.

#### Events and the `Links` read

- **Events** (public), published inside the push operation after the write, so a listener is a plain
  synchronous `@EventListener` that runs in its transaction and rolls back with it; one that needs
  the network must do that part after the commit:
  - `LinkAdded(folderId, linkId, byMemberId, via)`: a Link became newly seen in a Folder, by a
    create or a move out of a Private Folder. `byMemberId` is who did it (for a move, not always the
    Creator), `via` the Assistant they did it through, or `null`. **Published for a Private Folder
    too**, as `lists.ItemAdded` is: a listener that tells other Members checks
    `Links.folder(folderId)` (`isPrivate()`, `seenBy()`). Never for an edit, a move out of a Shared
    Folder, an operation pushed again, one refused or ignored, or a quiet write
    (`Operation.quiet()`).
  - `FolderUnshared(folderId)`: a Shared Folder was made Private or deleted (as
    `lists.ListUnshared`). Never for a Private Folder.
- **`Links`** (public), the read for other modules, as of the caller's transaction. Deleted Folders
  and Links are left out everywhere.
  - Without a Member, for a sender that decides itself who may know: `folder(id)` → `FolderSummary`
    (name, Visibility, Owner, `seenBy`), `folderDeleted(id)`, `links(ids)` → `SavedLink`s by id,
    wherever they are now, each with `seenBy`.
  - For a Member (A1: another Member's Private Folder and its Links are unknown):
    `foldersSeenBy(memberId)` → `SeenFolder`s (pinned, Link count) in the order of «Ссылки»;
    `folderToOfferFirst(memberId)`, the Folder they last saved a Link into themselves, else their
    starting one, else the first they see; `contents(folderId, memberId)`, the Folder with its Links
    newest first, or `folder.not_found`; `link(linkId, memberId)`; `search(memberId, text)` over
    the title and description shown, note and address, and the Kept page's author and texts (#316),
    ignoring case and ё/е, as the web's search does: both run `shared/cases/linkSearch.json`.
  - `SavedLink`: `title` and `description` are what a Member wrote, `pageTitle` and
    `pageDescription` the page's; `shownDescription()` is `description`, else `pageDescription`;
    `shownTitle()` is `title`, else `pageTitle`, else «Видео» for a Link without an address;
    `shownName()` what a Link is called in a list or a push: the title shown, else its note, else
    its address. **`address` is `null`** for a video saved from a phone (#267).
- Another module writes a Link through `sync.Writes`, as an Assistant's tools do (#265), so that
  every rule and event above holds. A write with a `via` leaves the Member's last used Folder alone.

#### Previews

- **Previews** (#263, #281): the title, description and a small picture of a Link's page,
  `link.page_title`, `link.page_description` and `link.picture_id`, set only by the server, whatever
  way the Link came.
  - `PendingPreviews` (`pending_link_preview`): written with the new Link, once, as its address
    never changes. `LinkPreviews` reads one page at a time on its own thread,
    after the commit and with no transaction or lock open, and again after a restart. A page that
    can't be read now (no answer, 5xx, 429) is tried again after a minute and an hour, then never;
    one refused or giving nothing never is. A failure shows nowhere.
  - The result is written under the `SyncLock` on the Link read again: not when it was deleted by
    then. It touches only the three columns: no `LinkAdded`, no last used
    Folder, never the Member's `title` or `description`.
  - **Links saved before short titles** (#283) are redone once. `V61` gives each one with an address
    a row with `redo`, due after every new Link's. `LinkPreviews` reads an Instagram page again,
    with the usual tries; when it gives no title, or an hour after the last try, the texts are made
    of the stored `page_title`, as any other site's are at once, without its page. So are they when
    the stored title is a post's and the page read has another one without a post's text, such as a
    login page's («Войдите в Instagram» reads like a post without text): its picture isn't taken
    either. A picture stays unless a new one is read. **The row goes in the
    transaction that writes the texts**, so a restart neither forgets a Link nor makes texts of
    texts already made, which would lose the description. A Link that fails every time is given up
    after six attempts and stays as it was. A Link whose page was still unread at `V61` stays a new
    one, with all its tries.
  - `links.preview.PagePreviews`: YouTube through its public oEmbed; any other page by
    `og:title` / `twitter:title` / `<title>` and `og:image` / `twitter:image`, from its first
    1 MB. A page that only names its site, or a redirect to a login page (Instagram), gives nothing.
  - `links.preview.PageTexts.of(address, pageTitle)` makes the title and description of the page's
    title (spec #279): a pure function, for a title just read or one stored earlier, on one line and
    maybe cut.
    - Any page: a title of at most 60 characters, cut after a whole word with «…», never inside an
      emoji; the description is the whole title when it was cut, at most 4000 characters.
    - An Instagram address whose title is `<account> в Instagram : "<text>"` («on Instagram», “ ”
      and « » too): the title is the first line with a letter or digit (a line of emoji is passed
      over), «…» also when more follows; the description is
      `<account>: <text>` with its line breaks, or `Автор: <account>` when the title holds it all.
      Hashtags go whole on lines of their own (with the emoji and signs there) and at the end (with
      emoji after them), elsewhere only the `#`. Without words it is «Видео от <account>» (`/reel/`,
      `/tv/`) or «Публикация от <account>», no description.
  - `links.preview.SafeFetch` is the only way out, for the page, oEmbed and the picture alike: http
    and https on their own ports; every address the name resolves to must be public
    (`PublicAddresses`, IPv4 and IPv6), and the connection goes to those very addresses; at most 5
    redirects, each checked anew; 10 s in all, the name lookups included, and a limit on the bytes
    and on the headers, whatever the site does (`links.previews.time-limit`, not an operator's
    setting). No proxy setting applies. `RealInternet` is the JDK's part of it, which
    `RealConnectionTest` runs against a server of its own, allowed by a constructor only tests call.
    What the server's own network has at a public address isn't told apart from the internet.
  - `LinkPictures`: at most 5 MB, 12.5 megapixels, 20,000 pixels a side and 200 scans (a JPEG can
    be drawn over and over for minutes), checked before decoding, made a JPEG of at
    most 320 pixels and 40 KB (`picture.SmallPictures`, its own, so it never holds up a cover),
    stored encrypted under `link-pictures/<id>`. `GET /api/links/pictures/{id}` serves it to a
    Member who sees the Link. Deleting the Link or its Folder deletes the object soon
    after the commit, on a thread of its own. An app stopped just then leaves the object behind.
  - `links.previews.enabled: false` reads nothing: tests (`FakeInternet` stands in for the sites in
    those of previews) and screenshots.
  - Tested by `links.preview.PageTextsTest` (the rules, also on the web's
    `shared/cases/pageTexts.json`: a row's `descriptionLine.ts` relies on these shapes),
    `links.LinkPreviewsTest`, `links.LinkPreviewSafetyTest`, `links.PreviewsSurviveRestartTest`,
    `links.SavedLinksRedoneTest` (the app of today started on a database of `V59`,
    `links.EarlierInstallation`), `links.PreviewsAndCoversTest` (a slow picture doesn't
    hold up a cover) and `links.preview.RealConnectionTest`.

#### Kept pages

- **Kept pages** (spec #305, #308): what the page of a Link says, held by the app: a Threads
  post or thread, an Instagram post, a post of a public Telegram channel, or an article (#319,
  below). One a Link at most, in one form for every source: the `author` and the `parts` in order
  (`links.page.KeptPart`: a `kind`, its text and its media), `kept_page.parts`.
  - **The Link's row carries the summary**, for lists: `link.page_state` (`PageState`: `SAVING`,
    `WAITING_FOR_HOME`, `FAILED`, `NOTHING` for a page read with nothing to keep; `null` when it was
    never tried or was deleted, while the post of a Link saved before is tried and after that failed
    (#318), and once there is a Kept page, even in part, unless a Member asked
    for it again) and `KeptSummary` (`kept_posts`, `kept_pictures`, `kept_incomplete`, `null`
    without one).
  - `KeptPages` writes the result under the `SyncLock`, only while the Link still waits for it: one
    deleted meanwhile keeps nothing, nor does one whose Kept page was. No `LinkAdded`, no last used
    Folder. It also deletes the Kept page with its Link or Folder, and writes it again when the Link
    moves between a Private and a Shared Folder or its Folder's Visibility changes, as sync does for
    other rows.
  - `links.previews.enabled: false` reads no Kept pages either; the Links stay `SAVING`.
  - Tested by `links.KeptPagesTest` (made-up pages by `links.ThreadsPage`, through `FakeInternet`),
    `links.InstagramPostsTest` (`links.InstagramPage`), `links.TelegramPostsTest`
    (`links.TelegramPage`) and `links.PreviewsSurviveRestartTest`; the pictures by
    `links.PostPicturesTest`, `links.PostPicturesSurviveRestartTest` and
    `links.PreviewsAndCoversTest`; the ways in by `ShortcutSaveTest` and `McpLinksToolsTest`.

#### Sources and their readers

  - **`links.page.Sources`** is the one list of known sources: `know(address)`, and `read(address)`,
    which answers `Found`, `Nothing`, `Refused` or `NotNow`. A source is one `SourceReader`
    (`isAtSource`, `knows`, `read`), a `@Component`; `ThreadsReader`, `InstagramReader` and
    `TelegramReader` so far. It gets `links.preview.PageFetch`, the fetch all of them share: through
    `SafeFetch`, at most 5 MB, as `FamilyAppLinkPreview/1.0` asking for `text/html`, with no login.
  - `ThreadsReader` takes the post the address names and what its author added in the same thread,
    in order, from the data in the page; replies, and the author's answers to them, are left out.
    A share address works, by the address it redirects to. From a post in the middle it goes up: a
    page has at most 15 posts above its own and doesn't say that there are more, so the page of the
    earliest one is opened next, at most 7 times, until nothing of the author's is above. That first
    post's page gives the thread. When it isn't got, or leaves out the saved post or the end, what
    the pages on the way had is kept, in order; it is incomplete unless the first post (no reply, or
    right under somebody else's post) and the end were among it. A page above that isn't got
    ends the way up there, and `Found.stopped` says why (`PageFetch.Reason`), when that left
    something out. The Link's address stays as it was saved. An answer under somebody else's post is
    kept with only the author's own posts next to it.
  - `TelegramReader` (#313) reads the page Telegram makes for embedding,
    `https://t.me/<channel>/<n>?embed=1&mode=tme`: the post's own has only the channel's name. The
    `author` is the channel's name, the one part has the whole text and an album's pictures and
    videos in order, whichever of its pictures the address names. Words that lead to an address have
    it after them, «рецепт (https://…)». Addresses it knows are those of a post on `t.me` or
    `telegram.me`, also with `/s/`; a channel's own, an invitation and a private channel's
    (`/c/…`) are of no known source. A removed post, and a channel that is private by now, are
    errors with status 200: refused, as is a post that Telegram shows only in its app. A round
    video message is a video. Anything else (a file, a voice message, a sticker, a poll, a place)
    isn't kept: a post of nothing more has nothing to keep, one with a text, a picture or a video
    beside it is incomplete.
  - `InstagramReader` (#312) reads the page Instagram has of a post for other sites to show,
    `/p/<code>/embed/captioned/`; the post's own has only a title and one picture. Every form of a
    post's address is known (`img_index` and the like, the account's name first, `instagr.am`), and
    a share address by the one it redirects to. One part: the caption and the slides.
    - A carousel's caption and slides come from the data in a script, a video in it by its cover. A
      single picture's page has no such data (`contextJSON` is `null`) and is whole without it: its
      picture and caption are taken from the HTML. So are a carousel's when its data is missing, and
      then it is incomplete (`data-media-type` says `GraphSidecar`).
    - A post that is only a video has nothing to keep. An address of a Reel (`/reel/`, `/reels/`,
      `/tv/`, `/share/reel/`) is always one, so it isn't known: nothing is asked, said or offered.
    - A page that isn't of the post is a refusal: a login page, another post, or the note Instagram
      shows, with a 200, for one that is gone.
  - `KeptContent.fitted()` is the limits, for every source: 100 posts, 100,000 characters and 100
    pictures (the covers of videos among them), over them cut and incomplete. The text is only text:
    markup in it stays as it was written.

#### The queue of Kept pages

  - **The queue**, `PendingKeptPages` (`pending_kept_page`): a row written with the new Link of a
    known source, whatever way it came. `KeptPageReading` reads one page at a time on its own
    thread, after the commit and with no transaction or lock open, and again after a restart. Not
    now, or refused, is tried again after a minute and an hour, then it waits for the home
    downloader (Pages from home, below), or without one is `FAILED`.
  - **A page read in part** (`Found.mayGoOn()`: stopped by not now or a refusal) is kept at once,
    and its job stays queued with the tries it has left; every end of the tries goes through
    `KeptPageReading.endIfLast` to `KeptPages.endAfterLastTry`. Stopped by a 404 or 410, or by the
    bound on steps, it is all there is and the job ends. What a later try finds takes the older
    one's place in the same row, when `KeptSummary.replaces`: a complete one always, an incomplete
    one only of an incomplete one with fewer posts, or as many posts and fewer pictures; else the
    Kept page stays, and the pictures just got are deleted. `page_state` stays `null` all along,
    unless a Member asks (below).
  - **Asking** (#315): `POST /api/links/kept-pages` `{linkId}` (204, `KeptPages.ask`) reads the page
    of a Link never tried, one that failed, or one that has a Kept page. It says `SAVING` and queues
    the page with all its tries, the first now, also when the rest of one kept in part was still to
    be read (`PendingKeptPages.add`); while it is `SAVING` asking changes nothing. A try under way
    that fails doesn't end those a Member asked for meanwhile (`PendingKeptPages.isOver`), nor send
    it home. The Kept page there is stays until `keep` puts the new one in its place. An incomplete
    one that was asked for, also one that then came from home, takes an incomplete one's place
    unless it has fewer posts, or as many posts and fewer pictures: a thread over the limit is never
    complete, and its text may have changed. `page_state` is `null` from then on, and what is left
    of its tries goes as for any page read in part. When every try fails, or gives nothing that
    takes its place, the old one stays and the Link says `FAILED`. The pull's `pageReadable` tells
    the client whether `Sources` knows the address, so it needs no list for that; it is worked out
    for each pull, so a new `SourceReader` reaches Links pulled before only when they change or are
    pulled in full.
  - **Links saved before Kept pages** (#318) get theirs once. `V66` gives each one with an address,
    without a Kept page and never tried, a job with `saved_at`. `PendingKeptPages.takeDue` and
    `HomePages.take` give these out after all others that are due, the newest first; the server's
    passes over those `Sources` doesn't know.
    - `SavedLinksPace` (`saved_links_pace`) lets at most one a minute begin, tries again counted,
      over a restart too: the server and the home downloader one each, or the server's would leave
      the other no turn.
    - The Link says nothing: `page_state` stays `null` while it waits, here or at home, and after a
      failure, so «Скачать» stays in «⋯». `KeptPages` shows a wait and a failure only of a Link that
      said `SAVING`. A page with nothing to keep is `NOTHING`, as any other.
    - So it goes with a video that comes with such a post (Downloads of videos, below):
      `video_state` stays `null` while it is got and when it can't be, and it is got after those of
      all other Links.
    - Asked for by a Member, it is a job as any other from then on (`saved_at` goes), with all its
      tries, the first now, also when it waited for the home downloader.
    - Tested by `links.PostsOfSavedLinksTest`, on a database of `V61`.

#### Articles

  - **Articles** (#319), a trial, off unless `links.articles.enabled`. A page of a site that is no
    source's (`SourceReader.isAtSource`) nor YouTube's (`PagePreviews.isYouTube`: its pages hold
    videos) is read as an article only when a Member asks, by the same `POST`; everything after that
    is as for a post: the queue, the tries, home, the pictures, the limits. `Sources.know`, and so
    `pageReadable`, stays `false` for it: nothing is read by itself, neither for a new Link nor for
    one saved before. `GET /api/links/kept-pages` → `{articles}` tells the client whether the trial
    is on. Off, asking is `link.source_unknown`, and a page still queued is `FAILED` at once,
    without a try here or at home (`Sources.isArticleTurnedOff`); one that waits for home already,
    by `HomePages.endLost`.
    - `page.ArticleReader` is no `SourceReader`. The author is the page's `author`, else the site's
      name, else its host. Under 400 characters of paragraphs, or a file that is no page, is
      `NOTHING`.
    - `page.ArticleText` knows no site. It takes out what isn't the text (scripts, menus, what a
      `style` or an attribute hides, blocks whose class or id says ads, comments, «related»), then
      goes to the innermost element with nearly all of the sentences outside links, and cuts it into
      parts: `HEADING` (the title first), `PARAGRAPH` (a whole list or table is one, a line an entry
      or a row) and `PICTURE` with its caption, its address chosen by `ArticlePictures`. A paragraph
      or a list of nearly only links is left out, with the heading over it. What only a style sheet
      hides can't be told.
    - A page that needs scripts to show its text has none here. A page of teasers, not an article,
      may be taken for one.
    - The client offers it by a list of its own (`mayHaveArticle` in `linkAddress.ts`).
    - An article has no posts: `kept_posts` is 0, which is how a client tells it. The limit of 100
      posts doesn't count its parts.
    - Tested by `links.ArticlesTest` (pages by `links.ArticlePage`), `links.ArticlesOffTest` and
      `links.PostsOfSavedLinksTest`.

#### Pages from home

  - **Pages from home** (#317): with `DOWNLOADER_HOME_KEY` set, a page the server's last try didn't
    get goes on to the home downloader: `for_home` in its row, and `WAITING_FOR_HOME` on the Link.
    One kept in part stays shown as it is, with no state, while its rest waits there. Asking for it
    then starts no new try, but the Link says `WAITING_FOR_HOME` from then on, and it ends as any
    page a Member asked for. So stays a page the server did read but for a picture that was
    refused or gave no answer (`PictureFetch.Got.withheld`): it goes home at once, without more
    tries here, and is read anew there. A picture that is gone, or is none, is final.
    - `HomePages` is the queue. The numbers are those of the videos (`Takings`): ten minutes a
      taking, longer with every answer, three hours in all; 20 takings; seven days in which nobody
      takes it; and ten minutes times the takings so far after a site that gave no answer. After
      these, or a refusal at home, it is `FAILED`. `LostDownloads` ends those no program comes for.
    - **The program brings, the app reads.** It gets an address and says what is there; the same
      readers, limits and picture making as for the server's own pages do the rest, so a changed
      site is still repaired in its reader alone. `HomePageReading` runs the reader over
      `links.preview.BroughtAnswers`, which stands in for `SafeFetch`: an address not brought yet
      ends the reading with `NotBroughtException`, that address is the next step, and with its
      answer the reading begins anew. What was brought is only in memory, of one job at a time (at
      most 5 MB a page, and the readers bound the pages): after a restart the job lapses and is
      given out again.
    - Pictures are got by the server, at most three in one answer, as the program waits for it; one
      the server is refused is the next step. One refused at home too, gone or no picture is final.
      One that got no answer there is not: the page is kept without it meanwhile, and the job is
      given out again, within the numbers above.
    - **The contract**, with the home key only: `POST /api/downloader/pages` → `200 {id, step,
      address, headers, maxBytes}` or `204` (always, for the server's key); `POST
      …/{id}/{step}`, the body of a 200 as the request's (`application/octet-stream`), with
      `Site-Answer` (the status, `REFUSED` or `NO_CONNECTION`), `Site-Address` (where redirects led)
      and `Site-Content-Type` → `200 {next, result}`: the next step, or how it ended (`KEPT`,
      `NOTHING`, `FAILED`, `LATER`). A step with `address: null` asks nothing: the app isn't done,
      and any answer goes on. An answer to an earlier step, sent twice, gets the step there is now.
      `410 downloader_job.gone` for a job not given out, lapsed or ended.
    - A program from before #317 asks only `…/jobs`, so it never gets one.
    - Tested by `links.HomePagesTest`; `links.HomeComputer` is the computer and what sites answer
      it.

#### Pictures and videos in Kept pages

  - **Pictures** (#310). A reader names what each post shows (`PagePart`, `PageMedia`: `PICTURE` or
    `VIDEO`, and the address of the picture or the video's cover, the largest the page offers).
    `PostPictures.store` gets them one by one after the page, still with no transaction open, and
    makes the `KeptDraft` that `KeptPages.keep` writes; the stored form is `KeptMedia` (`kind`,
    `pictureId`, `width`, `height`).
    - `links.preview.PictureFetch` gets one: through `SafeFetch`, with the limits of a preview's
      picture, made a JPEG of at most 1600 pixels a side and 1 MB, never enlarged. Its
      `SmallPictures` is its own, so it holds up neither covers nor previews.
    - One that can't be got is left out and makes the page incomplete; a video keeps its place
      without a cover. It isn't tried again here for that alone (from home it is, above); a page
      read again for its rest has all its pictures got anew. A store that fails costs the whole try
      instead.
    - The objects are `post-pictures/<id>`, encrypted, and never change. `kept_page.picture_ids`
      has every id the parts name (not synced): `findByPicture` finds the page of one by it.
    - `GET /api/links/kept-pages/pictures/{id}` serves one to a Member who sees the Link
      (`link.picture_not_found` otherwise), `no-store`.
    - **None stays behind**: an id is in `unused_post_picture` from before its upload until
      `KeptPages.keep` takes it out in the transaction that writes the page, and again from the
      one that replaces the page's content (`keep` too) or deletes the page, its Link or its Folder.
      `UnusedFilesCleaner` deletes what is due, as for videos (Kept videos, below).
    - `kept_pictures` counts the pictures, not the videos.
  - **Which video is the Link's** (#314): `KeptPages.keep` marks one `VIDEO` with `linkVideo: true`,
    whether or not it is ever got, so that a client can play the Link's Kept video in its place
    there. It is the first of the page; of a source whose videos the app gets itself, the one its
    `post_video` row names, also when a later reading finds an earlier one.

#### Kept videos

- **Kept videos** (#267, ADR-0015): `link.video_id`, `video_size`, `video_chunk_size` and
  `video_type`, all or none; a Link has an address, a video, or both (`link_address_or_video`).
  - `KeptVideos.store(file, use)` is **the one way a video comes in**, from any `InputStream`: it
    checks the file as it passes (`links.video.CheckedVideo`), encrypts it chunk by chunk into the
    store (`files.LargeEncryptedFiles`, `links/<video id>`), then has `use` give it to a Link in a
    transaction under the `SyncLock`. No transaction or lock is open while the file arrives, so what
    it is for is checked before and again after: an upload's Folder deleted or made Private
    meanwhile takes no Link, a download's Link counts as it is then (moved, deleted), and of the
    same upload sent twice the first to finish stays. At
    most 3 at once (each holds some 20 MB), 2 of one Member's, so a slow or stuck phone never keeps
    out the others; 3 hours each. A download goes through the same checks by `storeDownload`, with
    one place of its own, so it never takes a Member's.
  - `CheckedVideo`: MP4 or MOV (`ftyp`) with a video track in `avc1` (H.264) or `hvc1` (HEVC as
    Apple writes it; an iPhone doesn't play `hev1`), kept as it is. `VideoTracks` reads the boxes
    from the stream, wherever `moov` is.
  - `VideoForm` reads `multipart/form-data` as it arrives, with Tomcat's streaming reader, not
    Spring's: nothing of the file is on the disk or whole in memory. **A handler that uses it must
    not ask the request for parameters or parts.** After a refusal it reads the rest of the body, so
    a client still sending gets the answer.
  - `GET /api/links/videos` → `{maxBytes, downloads}` (whether there is a downloader). `POST
    /api/links/videos` (`linkId`, `folderId`, `title?`, `note?`, then `file`) → `201`: a
    new Link without an address, the Member's own (`LinkAdded` with no `via`, its Folder the last
    used; the same `linkId` again changes nothing). A Link with an address gets its video only from
    a downloader, or by the app itself (both below).
  - `GET|HEAD /api/links/videos/{videoId}` to a Member who sees the Link: whole, or one byte range
    (`206`, `416`), reading only the chunks it touches; `Cache-Control: no-store`. A piece that
    can't be read after the answer has begun closes the connection: the handler lets its own
    exception out of the servlet (`BrokenVideo`), as returning early would leave the player waiting.
  - Deleting the video (a push of `videoId: null`), the Link or its Folder writes the id to
    `unused_video` in the same transaction (`UnusedVideos`, an `UnusedFiles`); `UnusedFilesCleaner`
    deletes the objects after the commit, and every half hour those the store refused, and uploads
    the app was stopped in.
  - Tested by `links.LinkVideosTest`, `links.LinkVideosOverHttpTest` (a real connection: over 20 MB,
    a client that breaks off, a video that breaks while it plays) and `links.ShortcutVideoTest`;
    `links.VideoFiles` has two tiny real ones.

#### Downloads of videos

- **Downloads** (#268): the program in `downloader/` (below) gets the videos of Links from their
  sources; the app only keeps the queue, and never calls it. Off without `DOWNLOADER_SERVER_KEY`.
  - `VideoDownloads` is the queue, `video_download`, one job a Link. A Link saved with an address
    is a job (`add`, in the push itself, so quiet writes count too; not one of Threads, whose video
    the app gets itself, below); so is one a Member asks for
    (`ask`). Nothing here publishes `LinkAdded`, changes the last-used Folder or sends a push.
  - **Two downloaders** (#269, `Downloader`), told apart by their keys: the server's always tries
    first. With `DOWNLOADER_HOME_KEY` set, a job it ends as `FAILED` or loses for good goes on to
    the home one (`for_home`), and the Link says `WAITING_FOR_HOME` until that one knows of a
    video; the other results are final. Neither gets, nor can speak for, the other's jobs. At home a
    lost job waits again (up to 20 times, as laptops are closed); one nobody took there for seven
    days is `FAILED`, whether or not the Mac was ever on. Asking again after that
    starts from the server; asking while it waits changes nothing. Each has an upload place of its
    own (`KeptVideos.storeDownload`), as a home line can take hours.
  - **No connection to the site** (`NO_CONNECTION`) is no refusal: the job goes back (`unreached`)
    and the same downloader gets it again after 10 minutes times its takings so far
    (`tries_again_at`), within the same numbers of takings (3 on the server, 20 at home); after the
    last it is as `FAILED`.
  - `link.video_state` (`VideoState`, synced as `videoState`) says how far it is: `CHECKING`,
    `DOWNLOADING`, `WAITING_FOR_HOME`, `LONG`, `TOO_LARGE`, `FAILED`, `NOT_VIDEO`; none while never
    tried, or with a video. A client shows nothing for one it doesn't know, so more can come.
  - Each **taking** of a job has an id of its own, for ten minutes, longer with every
    `going`, three hours in all. One that runs out is given out again, three times at most, then it
    is `FAILED`; so is one a Member asked for after a day. A late or second result finds no job and
    changes nothing. A Link or Folder deleted, or a video put there by a Member, ends the job
    (`forget`), and a file that arrives then is deleted again.
  - `ask` lifts the ten minutes (`MAX_LENGTH`), never `VIDEOS_MAX_SIZE`; trying a failed one again
    keeps the limit it had.
  - A downloader's side, with its key only (Security, below): `POST /api/downloader/jobs` → `200
    {id, address, maxSeconds, maxBytes}` (`maxSeconds: null` for any length) or `204`; `POST
    …/{id}/going` `{video}`: still at it, and whether it is a video by now; `POST …/{id}/result`
    `{result}`: `NOT_VIDEO`, `LONG`, `TOO_LARGE`, `FAILED` or `NO_CONNECTION`; `POST …/{id}/video`,
    the file as the body. `410 downloader_job.gone` when the job is no longer its. A job tells the
    address and nothing of the Member, Folder, title or note.
  - **Videos the app gets itself** (#314), without a downloader and whether or not there is one: of
    a source whose reader `givesVideos`, so far every address of Threads, which yt-dlp doesn't know.
    `VideoDownloads` makes no job of such a Link and passes what a Member asks on to `PostVideos`.
    - The reader names a video's file (`PageVideo`: which one of the source's it is, always the same
      `id`, and the address, good for some time). `KeptPages.keep` hands them to `PostVideos.found`:
      the first is the Link's, `DOWNLOADING` from then on. None there: `NOT_VIDEO`.
    - `post_video` is the queue, one row a Link, which **stays** once the video is there, deleted or
      failed. So a page read again gets no video twice nor one a Member deleted; only `ask` does.
      It does bring the video's address anew (`file`): one still to be got, or `FAILED`, is tried
      again from there at once, with all its tries. A try under way that fails doesn't end those.
    - `PostVideoGetting` gets one at a time on a thread of its own: `links.preview.VideoFetch`, by
      `SafeFetch.stream` (public addresses only, redirects checked, the time limit for the answer to
      begin and for each wait after that), straight into `KeptVideos.store`. Not got: again after a
      minute and an hour, each time with the address the page names then, as when a Member asks, or,
      when the page can't be read here (one from home), with the last one known; after the last
      `FAILED`, or nothing for a Link saved before Kept pages, unless a Member asked.
      A file `CheckedVideo` refuses is `TOO_LARGE` or `FAILED` at once. The page stays as it is.
      There is no limit of ten minutes, as the page doesn't say how long a video is.
    - Off with `links.previews.enabled: false`. Tested by `links.PostVideoTest`,
      `links.PostVideoSurvivesRestartTest` and `links.PostVideoMigrationTest`.
  - Tested by `links.VideoDownloadsTest`, `links.HomeDownloaderTest`, `links.DownloaderAccessTest`
    (its key opens nothing else, no other login opens its endpoints) and `links.DownloaderOffTest`;
    `links.TestDownloader` plays the program.

#### The downloader program

- **The program** (`downloader/`, Python with yt-dlp and ffmpeg, an image of its own; running it:
  [`deployment.md`](deployment.md#the-downloader)): `jobs.py` takes one job after another, asks
  yt-dlp what the address is, picks formats (`formats.py`: H.264 with AAC up to 720p, joined, never
  transcoded, the best that fits), downloads, checks the file with ffprobe and uploads it.
  - **Page jobs** (#317, above) are `pages.py`, on a thread of its own beside the videos', so
    neither kind waits for the other. Each address is asked by `fetching.py`, in a process of its
    own under the same guard as yt-dlp: public addresses only, checked again at each of at most five
    redirects; no cookies, login or proxy; the site is told only the three headers the app gave;
    `maxBytes`, and a minute in all. It knows nothing of the sites. The log says how a job ended,
    and the last thing that wasn't to be had, in words of its own. Working files: `/data/pages`.
  - **Limits it must keep**: no logins, cookies or proxies, nothing that gets around a site's
    refusal; a refused video stays a Link. Only sites yt-dlp knows by name (`--ies
    default,-generic`). The address goes after `--`, never through a shell.
  - **At home there is no container** (#269), so the program itself keeps what one would, in both
    places. `guarded.py` runs yt-dlp under an audit hook: every connection goes to a public IP,
    whatever a name or a redirect says; no program but ffmpeg starts, and it is given no address.
    That process ends itself over 600 MB. ffmpeg reads single files only (`READABLE`, added there
    to every start of it), never a list, which could name the computer's own videos. Neither
    yt-dlp's configuration, plugins and cookies on that computer nor its proxy settings are used,
    and the key isn't in the environment of what is started. What is left: yt-dlp runs with the
    rights of its user.
  - **Why there is no video** is only in what yt-dlp writes (`_without_video`): with
    `--ignore-no-formats-error` a post without one is a warning and an answer without formats, or
    `null` (Telegram). A refusal goes before "no video", that before "no connection"; the rest is
    `FAILED`. So is a video with a length but no formats, and an answer of X without a post, of
    both of which yt-dlp says "no video". One video among pictures (Instagram) is the post's video;
    several are none.
  - What a site says reaches neither the app nor the log, which gives the reason in words of its
    own (`processes.reason`).
  - The key is `DOWNLOADER_KEY`, or in the file `DOWNLOADER_KEY_FILE`, refused when others can read
    it. Working files are in `/data/work`, emptied after every job and at start.
  - Tested by `scripts/downloader-test.sh` in the image itself without a network: the real yt-dlp
    and ffmpeg on a made-up site and app (`tests/fakes.py`). `tests/test_sites.py` runs yt-dlp's own
    extractors of X, Telegram, Instagram and YouTube against answers cut down to what they read:
    when a newer yt-dlp breaks them, write the answers anew. No test calls a real site.

#### The iOS Shortcut

- **The iOS Shortcut «В Семью»** (`links.shortcut`, #266; building it:
  [`shortcut.md`](../shortcut.md)):
  - `ShortcutKeys`: a key per phone, 32 random bytes in base64url, answered once by `POST
    /api/shortcut-keys`; `shortcut_key` keeps its SHA-256. Settings lists and revokes only the
    signed-in Member's own (another's id does nothing, as an unknown one). Revoking deletes the
    row, and every call looks the key up, so it stops at once; a Password reset deletes all the
    Member's.
  - `ShortcutSecurityConfig`: the chain of `/api/shortcut/**` (Security, below). **What a key can do
    is what is under that path**; another use is a handler there, with its own texts in
    `ShortcutMessages`.
  - `GET /api/shortcut/folders`: `{folders, message}`, a label for each Folder the Member sees,
    `Links.folderToOfferFirst` first. `FolderLabels`: the name; for Folders of one name «Кино ·
    личная» / «Кино · общая», then the start of the id. `409 shortcut.no_folders` with none.
  - `POST /api/shortcut/links` `{shared, folder, note?}` → `201 {message}`. `SharedAddress` finds
    the address in what the share sheet gave; `folder` is a label, matched against the labels as
    they are now, so one that no longer names a Folder is `404 shortcut.folder_gone`, never another
    Folder. Written through `sync.Writes` with no `via`: the Member's own Link, its Folder the last
    used, `LinkAdded` as for the app's.
  - `POST /api/shortcut/videos`, a form with `folder`, `note?` and `file` → `201 {message}`: the
    video as a Link without an address (#267, Kept videos above). The fields may come in any order;
    an unknown `folder` sent before the file is refused before it is stored.
  - Every answer has a Russian `message` (`ShortcutMessages`; CODING_STANDARDS I1): `ShortcutErrors`
    adds it to each error body under the path, whichever handler failed.
  - Limits, in memory (`CallLimit`): 30 calls a minute per key, 20 wrong keys a minute per client
    IP (over it, `429` before the key is looked up), with `Retry-After`.
  - Tests: `links.ShortcutKeysTest`, `links.ShortcutFoldersTest`, `links.ShortcutSaveTest`,
    `links.ShortcutAccessTest` (every other endpoint of the app answers a key as it does nobody),
    `mcp.AssistantTokenOnShortcutTest`; their phone is `links.ShortcutPhone`. That a key opens
    nothing else is one check for both keys, `links.KeyedCalls`.

### `recipes`

Recipes «Рецепты» (spec #218), the Family's: every Member pulls, changes and deletes all of them.
Written only by the push and read only by the pull, but for the pictures of covers.

- `recipe` (`RecipeService`, #252), pulled as `name`, `favourite`, `minutes`, `servings`,
  `ingredients`, `steps`, `source`, `note`, `makeAhead`, `kcal`, `protein`, `coverId`, `createdAt`.
  A create needs only `name`; the server sets `createdAt` from the `Clock`, and `favourite: true` is
  refused: every new Recipe lands in «Сохранённые». Fields merge one by one, delete wins.
- `ingredients` (`{id, name, amount, unit, remark}`) and `steps` (`{id, text}`) are JSON columns,
  each one field: its last write wins as a whole, order included. The ids are the client's, unique
  in their list; a push replaces the whole list.
- `RecipeFields` checks what a push sets; anything wrong is `validation.failed` with a field error
  (`required`, `too_long`, `value.invalid`). Texts are
  trimmed, blank is none. The limits are its constants; the web holds the same in
  `features/recipes/recipeLimits.ts`.
- **Covers** (#253, ADR-0016): `POST /api/recipes/{recipeId}/cover` (multipart `file`, 201 with
  `{coverId}`) and `GET /api/recipes/covers/{coverId}` (the JPEG; needs a session), both over
  `RecipeCovers`, so an Assistant's upload (#254) calls its `set(recipeId, file, alongside)`;
  `alongside` runs in the transaction that gives the Recipe its cover.
  - `CoverImage` makes the photo small (`picture.SmallPictures`): JPEG or PNG by its content
    (`recipe.cover_unsupported_type`), at most 20 MB, 60 megapixels, 65,535
    pixels a side (a JPEG has no more, so any panorama fits; a wider PNG could take over 1 GB) and
    30 scans of a progressive JPEG (a photo has about ten; thousands would take minutes), else
    `recipe.cover_too_large`; turned the right way up by its EXIF, at most 1280 pixels long and 400
    KB, a JPEG with no metadata. Only that is stored. One photo is decoded at a time, since a large
    one takes 50 to 450 MB of memory (`CoverImage`; ~600 MB for a progressive JPEG of four
    channels). Of the file's metadata only the EXIF is read: a PNG's compressed texts could unpack
    to gigabytes.
  - An object never changes: it is stored under `recipe-covers/<new id>` (`files`), then the row's
    `coverId` names it, as a new Version for every device. The server makes the id, so a push may
    only clear `coverId` (or repeat the current one).
  - Replacing, removing and deleting the Recipe delete the object after the commit
    (`deleteOnceUnused`), only when no Recipe names it by then. An upload that fails deletes its new
    object, unless the Recipe already names it (it failed after the commit).
- `usually_at_home` (`UsuallyAtHomeService`, #255): the names «В покупки» leaves out, one row per
  name's key (`lists.ItemNames`). `UsuallyAtHome.idOf(name)` is the only id a name's row may have
  (`sync.NameBasedId` in a fixed namespace, the web's too). Never deleted, only set again.
- `recipes` depends on `lists` for the names' rule; `lists` never depends on `recipes`: a link of an
  Item to a Recipe (`item_recipe`) is its own table and has only the Recipe's id. Whether that
  Recipe is deleted `lists` asks through its own interface `RecipesOfItems`, implemented here
  (`DeletedRecipes`).
- Tested by `recipes.RecipesSyncTest`, `recipes.UsuallyAtHomeSyncTest`, `recipes.RecipeCoversTest`
  (pictures made by `Photos`) and `recipes.RecipeCoverUploadOverHttpTest` (on a real port: the
  multipart limit).

### `picture`

`SmallPictures` makes the small JPEG that is stored out of a file anybody could have sent (#253,
#263): JPEG or PNG by its content, its `Limits` checked before decoding, the right way up, no
metadata. Each maker has its own limits and reads one picture at a time, so the three (a Recipe's
cover, a Link's preview, a post's pictures) never wait for each other. A stranger's picture takes at
most ~75 MB meanwhile; one of a preview and one of a post may be read at once, on top of a cover's
(`CoverImage`). `UnusablePictureException` says why there is
none; the caller's error codes are its own. A JPEG's scans are counted as production's reader
meets them (the libjpeg inside Temurin's JRE), which is more lenient than the one of Homebrew's JDK:
try a change to the count on the image's JRE too.

### `files`

Files too big for the database, encrypted (spec #128 "File store port", ADR-0010): Documents
(`medical`), covers (`recipes`), Links' pictures and their posts' (`links`). A module keeps its own
prefix of keys. Links' videos are stored apart (`LargeEncryptedFiles`).

- `EncryptedFiles`, all other modules see: `put(key, bytes)`, `get(key)` (empty when missing),
  `delete(key)`, which logs a failure and never throws, `deleteOrFail(key)`, which throws, so the
  caller can try again (posts' pictures, #310), and `deleteAfterCommit(key, unused)`, which
  asks `unused` after the commit, since a rejected operation's savepoint may have undone the delete.
  AES-256-GCM with `DOCUMENTS_ENCRYPTION_KEY`, a random 12-byte nonce per file in front of the
  ciphertext, the object key as associated data.
- `FileStore` below it is `put`, `get` and `delete` of bytes it never reads: `FolderFileStore` (a
  file per object under `DOCUMENTS_FOLDER`, written to a temporary file and moved into place), the
  tests' `InMemoryFileStore`, and `S3FileStore` (production, #135: Cloudflare R2 through the S3 API,
  path-style addressing, region `auto`; a missing object is empty, any other failure throws).
  `FilesConfig` selects the folder when `DOCUMENTS_FOLDER` is set, otherwise the bucket.
- `LargeEncryptedFiles` (#267, ADR-0015), for files too large to hold in memory: `put(key, stream)`
  → `Stored(size, chunkSize)`, which the module keeps in its row; `open(key, stored, from, length)`,
  a stream that fetches and decrypts only the chunks of that range, as it is read; `delete(key)`,
  which throws, so the caller can try again. 1 MiB chunks, each AES-256-GCM with
  `VIDEOS_ENCRYPTION_KEY`, its nonce in front, the key, its number and whether it is the last as
  associated data. Below it `LargeFileStore`: `S3LargeFileStore` (multipart uploads, ranged reads, a
  bucket of its own), `FolderLargeFileStore` and the tests' `InMemoryLargeFileStore`. A broken
  upload is aborted and leaves no object. Tested by `files.LargeEncryptedFilesTest` (a file larger
  than the memory) and `files.S3LargeFileStoreTest`.
- Tested by `files.FilesConfigurationTest` (the key, the folder store, the required
  `DOCUMENTS_S3_*` values, the bucket store end to end against MinIO) and `files.S3FileStoreTest`
  (put, get, delete, a missing key, a failing store, against MinIO).

### `home`

What each Member's Home shows (#234). One syncable table, `module_choice` (`V44`): per Member and
Module, `shown` and `position`, each `null` until the Member sets it (rules: sync.md "Module
choices"). A choice about a Home block (#237) is a row here too, its `module` the block's code
(`block:today`). The Modules themselves, whether one is upcoming, trial or live, and the blocks are
the web app's (`features/home/modules.ts`, `homeBlocks.ts`), so the server stores any code and
gives `null` no meaning. Hiding a Module or a block changes no Notification, Reminder or link, with
one exception: a Trial Module sends none to a Member who hasn't turned it on. **`ModuleChoices`**
(public, #264) answers that: `turnedOn(memberId, module)` is true only for a stored `shown` of true.
The server doesn't know which Modules are trials, so the caller must; a live Module's sender must
not ask it. No Assistant tool
reads or writes them. Tested by `home.ModuleChoicesSyncTest` and, for
`ModuleChoices`, `notifications.LinkNotificationsTest`.

### `mcp`

The OAuth server for Assistants, the MCP server on `/mcp` and the Assistant actions log:
[`backend-mcp.md`](backend-mcp.md).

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

- JSON under `/api`, camelCase fields, timestamps ISO-8601 UTC, dates `YYYY-MM-DD`, ids UUID
  strings.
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
| `GET /api/members`, `PATCH /api/members/me`                    | list (by display name, then email) / change own `displayName`, `grammaticalGender`, `notificationsEnabled`, `developer` (the New Ideas switch, #195) |
| `GET /api/push/vapid-public-key`                               | `{publicKey}`: the key the browser subscribes with                                 |
| `POST /api/push/subscriptions`                                 | `204`; body `{endpoint, keys: {p256dh, auth}}`: this device, this Member and session |
| `DELETE /api/push/subscriptions`                               | `204`; body `{endpoint}`: the caller's own; unknown is a no-op                     |
| `GET /api/announcements`                                       | the Announcement list: arrived catalog entries still in the catalog, catalog order, `[{id, title, body, url?, arrivedAt}]` |
| `POST /api/members/me/password`                                | `204`; other sessions stay                                                         |
| `POST /api/sync/push`                                          | `{operations}` → `{results, version}`; see [`sync.md`](sync.md)                    |
| `GET /api/sync/pull?since=N`                                   | `{changes, version}`; see [`sync.md`](sync.md)                                     |
| `POST /api/documents`                                          | multipart: `id`, `memberId` or `childId`, `illnessEventId`?, `replaces`? (the id of the Document that event carries, which the new one replaces), `title`, `date`, `description`?, `file` (≤ 20 MB; PDF, JPEG, PNG, HEIC/HEIF by content) → `201` the Document (its pulled fields and `version`), also for a retry of the same `id` |
| `GET /api/documents/{id}/file`                                 | the decrypted file with its stored `Content-Type`, `Content-Disposition: attachment` (the title and extension), `Cache-Control: no-store`, `X-Content-Type-Options: nosniff` |
| `POST /api/recipes/{id}/cover`                                 | multipart: `file` (≤ 20 MB and 60 megapixels; JPEG or PNG by content) → `201 {coverId}`; the Recipe naming it comes through the pull |
| `GET /api/recipes/covers/{coverId}`                            | the cover, `image/jpeg`, `Content-Disposition: attachment`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff` |
| `GET /api/links/pictures/{pictureId}`                          | the small picture of a Link's page, `image/jpeg`, for a Member who sees the Link; headers as a cover's |
| `PUT /api/goals/switch`                                        | `{enabled}` → `{enabled}`: the Member's Goals switch, idempotent; the `goals_profile` row comes through the pull |
| `GET/POST /api/shortcut-keys`, `DELETE /api/shortcut-keys/{id}` | the Member's Shortcut keys `[{id, name, createdAt, lastUsedAt}]`, newest first / create from `{name}` (`201`, the only answer with `key`) / revoke (`204`, idempotent) |
| `GET /api/shortcut/folders`, `POST /api/shortcut/links` (a Shortcut key, no session) | the iOS Shortcut's (`links` above) |
| `GET /api/links/videos`, `POST /api/links/videos/downloads`    | `{maxBytes, downloads}` / `{linkId}` → `204`: the server gets the Link's video from its source (#268) |
| `GET /api/links/kept-pages`, `POST /api/links/kept-pages`       | `{articles}` (the trial, #319) / `{linkId}` → `204`: the server gets the Link's page, or gets it again (#315) |
| `POST /api/downloader/jobs…`, `POST /api/downloader/pages…` (a downloader's key, no session) | the downloaders' (`links` above) |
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
| 404    | `recipe.not_found`                                | uploading a cover for a Recipe that is not there or deleted (`params.recipeId`) |
| 404    | `recipe.cover_not_found`                          | `GET /api/recipes/covers/{id}`: no such cover, or its object is gone (`params.coverId`) |
| 404    | `link.not_found`                                  | `POST /api/links/videos` again for a Link deleted since, `POST /api/links/videos/downloads` for one the Member doesn't see (`params.linkId`); `folder.not_found` for an upload's Folder |
| 409    | `link.source_unknown`                             | `POST /api/links/kept-pages` for a Link whose address no reader knows; with the trial of articles on, only one on a known source's site or YouTube's (`params.linkId`); a Link the Member doesn't see is `link.not_found` |
| 404    | `link.video_not_found`                            | `GET /api/links/videos/{id}`: no Link the Member sees has it, or its object is gone or damaged (`params.videoId`) |
| 409    | `link.video_exists`                               | `POST /api/links/videos/downloads`: the Link has a video already |
| 409    | `link.video_only`                                 | a push of `videoId: null` to a Link without an address: only the Link can be deleted |
| 409    | `link.address_immutable`                          | a push of another `address`, or of one to a Link without it (`params.linkId`): it never changes (#280) |
| 409    | `link.downloads_off`                              | `POST /api/links/videos/downloads` without a downloader (#268), but for a Link whose video the app gets itself (#314) |
| 413    | `link.video_too_large`                            | the video is over `VIDEOS_MAX_SIZE` (`params.maxBytes`) |
| 415    | `link.video_unsupported`                          | not an MP4 or MOV with H.264 or HEVC |
| 503    | `link.video_busy`                                 | three videos are being uploaded already, or two of this Member's |
| 404    | `link.picture_not_found`                          | `GET /api/links/pictures/{id}` and `GET /api/links/kept-pages/pictures/{id}`: no Link the Member sees has it, or its object is gone (`params.pictureId`) |
| 413    | `recipe.cover_too_large`                          | a cover's photo over 20 MB, 60 megapixels, 65,535 pixels a side or 30 scans   |
| 415    | `recipe.cover_unsupported_type`                   | a cover's photo that is not a readable JPEG or PNG by its content             |
| 413    | `document.too_large`                              | a Document's file over 20 MB                                                  |
| 415    | `document.unsupported_type`                       | a Document's file that is not a PDF, JPEG, PNG or HEIC/HEIF by its content    |
| 409    | `member.email_taken`                              | Invite acceptance with an email any Member row has (removed ones included)    |
| 410    | `invite.used`, `invite.revoked`, `invite.expired` | Invite link no longer works (checked in that order)                           |
| 410    | `password_reset.used`, `password_reset.expired`   | reset link no longer works                                                    |
| 429    | `auth.too_many_attempts`                          | login limits; `params.retryAfterSeconds`, also `Retry-After` header           |
| 500    | `internal.error`                                  | added: unexpected exception (logged)                                          |

Rows marked "added" are not in spec #5's error catalogue. They cover failures Spring raises before
or outside an endpoint's own checks (a body that isn't JSON, an unknown path, a wrong method, an
unexpected exception), so that every error still has the `{code, params}` shape. A 403 is always
`auth.csrf_invalid`: no rule checks roles, so `SecurityConfig`'s access-denied handler has no other
case.

A new code the user may see needs an entry in the web's `ERROR_KEYS` (see
[`frontend.md`](frontend.md#api-client-and-errors)); unmapped codes show the generic message.

#### Push result codes

Push results (not HTTP statuses: the push answers `200` with one result per operation) carry the
same `{code, params}`: `validation.failed`, `sync.table_unknown` (`params.table`), `sync.read_only`,
`request.invalid` (no valid id or `op`), and per table `child_field.value_type_immutable` (an upsert
changing an existing Child field's `valueType`) and for Lists `list.not_found` (`params.listId`;
also for an Item or Category of such a List, or in an unknown one), `list.kind_immutable`,
`list.wish_shared_only`, `list.owner_only`, for Child lists `list.child_not_shopping`,
`list.child_shared_only`, `list.child_immutable` and `list.child_not_found` (`params.childId`), for
Goal lists (#158) `list.goal_todo_only`, `list.goal_private_only`, `list.goal_immutable` and
`list.goal_not_found` (`params.goalId`: a Goal that never existed, or another Member's),
`list.keep_bought_not_shopping` (`params.listId`: `keepBoughtInPlace: true` on a Todo or Wish list),
`list.icon_invalid` and `list.icon_color_invalid` (`params.field`: a List icon code not in the set),
for Categories `category.list_not_shopping` (`params.listId`), and for Items
`item.category_not_found` (`params.categoryId`), `item.list_not_todo` (`params.listId`: a todo field
(a Due date, a Repeat or an Assignee) on an Item of a Shopping or Wish list; its client message
names no field), `item.due_time_without_due_date` (a time of day without a Due date),
`item.repeat_without_due_date` (a Repeat without a Due date), `item.assignee_on_private_list`
(`params.listId`: an Assignee on an Item of a Private list) and `item.assignee_not_found`
(`params.assigneeId`: an Assignee who is no Member), `goal_list.repeat_not_allowed` (409,
`params.listId`: a Repeat on an Item of a Goal list, #158), and for Mutes `mute.private_list`
(`params.listId`: Muting a Private list) and `mute.not_found` (`params.muteId`: another Member's
Mute), for Pins `pin.not_found` (404, `params.pinId`: another Member's Pin, #214), for Module
choices `module_choice.not_found` (404, `params.moduleChoiceId`: another Member's, #234), for Links
(#262) `folder.not_found` (404, `params.folderId`: an unknown Folder, another Member's Private one,
or a deleted one a Link is moved to), `folder.owner_only` (403: Visibility and deleting),
`folder.icon_invalid` and `folder.icon_color_invalid` (`params.field`), `folder_pin.not_found` (404,
`params.folderPinId`: another Member's), `folder_mute.private_folder` (400, `params.folderId`:
Muting a Private Folder), `folder_mute.not_found` (404, `params.folderMuteId`: another Member's),
`link.creator_only_to_private` (403, `params.linkId`, `params.folderId`: another Member's Link moved
from a Shared Folder into a Private one), `link.address_invalid` (400, `params.address` when
there is one: not an http or https address), `link.address_immutable` (409, `params.linkId`: another
address for a saved Link, or one for a Link without it, #280) and `link.video_only` (409: `videoId:
null` for a Link without an address), and for Medical cards `medical.not_found` (404,
`params.illnessId` or `params.illnessEventId`: a row on another Member's card, or an Illness that
never existed; `params.medicineId`: a dose of a Medicine that never existed; `params.documentId`:
another Member's Document, or an upsert of a Document no upload created), `medicine.duplicate` (409:
a Medicine renamed to a name the list already has, ignoring case) and
`illness.condition_takes_notes_only` (409: a Medicine dose or Temperature added to, or moved into, a
Condition), for Courses (#332) `lessons.not_found` (404, `params.courseId`, or `params.id`, the
pushed row: another Member's own Course or a row of it, or a Course that never existed),
`course.icon_invalid` and `course.icon_color_invalid` (`params.field`), `course_break.exists` (409:
a second Break that isn't over, #337), and for «Цели и сферы»
`goals.not_found` (404, `params.goalsProfileId`, `params.lifeAreaId`, `params.areaRatingId`,
`params.goalId`, `params.habitId`, `params.checkInId` or `params.monthlyReviewId`: a row of another
Member's), `area_rating.value_out_of_range` (400: not a whole number from 1 to 10),
`area_rating.month_out_of_range` (400: a rating of a month other than the current or the previous
one, ±1 day, in the installation's time zone; Monthly reviews use the same code for their month, as
named by the spec), `goal.target_equals_start` (400: a NUMBER Goal's target equal to its start),
`goal.year_out_of_range` (400: a new or moved Goal for a year other than this, or next from 1
November, ±1 day) `goal.progress_kind_immutable` (400: a known Goal pushed with another
`progressKind`), `goal.habit_required` (400: a FROM_HABIT Goal without a Habit, or with a deleted
one), a Goal's `achievedOn` after tomorrow (today ±1 day in the installation's time zone) being
`value.invalid` in `validation.failed`, `habit.target_out_of_range` (400: times per period other
than 1 a day, 1–7 a week or 1–28 a month) and `check_in.day_out_of_range` (400: a Check-in of a day
after tomorrow, today ±1 day in the installation's time zone), and for Ideas `idea.not_author` (403:
an Idea created for another Member, or changed or deleted by someone other than its author),
`idea.not_new` (409: an Idea created in another status, or changed or deleted once it is no longer
`new`), `idea.title_blank` (400), `idea.too_long` (400: a title over 120 or details over 4000
characters) and `idea.decline_needs_reason` (400: `declined` pushed as a status, #194). An operation
on a deleted Child, Child field, List, Item or Category, and creating an Item or Category in a
deleted List, is `ignored`, not `409 child.deleted` / `child_field.deleted` any more. For Child
field values: `child.not_found` (`params.childId`) and `child_field.not_found`
(`params.childFieldId`) for an entry naming a Child or Child field that never existed; one naming a
deleted Child or Child field is `ignored`.

#### Field codes and `SERVER_ONLY` codes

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
unchanged, and these are the MCP server's own, listed as `SERVER_ONLY` in
`scripts/check-error-codes.sh`: `medical.scope_required` (`params.scope`: `medical` or
`medical_write`), `mcp.rate_limited`, `item.not_found`
(`params.itemId`: `update_item` of an Item that is not there, #174), `link.not_found`
(`params.linkId`: a Link that is not there, or that the Member doesn't see, #265),
`document.unreadable` (`params.documentId`: `get_document` of a PDF that PDFBox can't open, broken
or locked with a password, #178), `medical.medicine_not_found` (`params.medicines [{id, name}]`,
every Medicine of the Family's list: `log_dose` naming none of them, or several, #179),
`assistant_import.not_found` (404, `params.importId`: `undo_import` of an import the Member doesn't
have through this Assistant, #254), `assistant_import.expired` (409, `params.importId`:
`undo_import` of an import whose records are all older than 7 days, #180),
`lessons.lesson_not_found` (404, `params.lessonId`: `change_lesson` of a Lesson the Course doesn't
have, #340) and `lessons.course_finished` (409, `params.courseId`: `add_lesson` to a finished Course
the Member sees; another Member's own is `lessons.not_found`, #330). `assistant_upload.gone` (410)
is the answer to a used, expired or unknown upload URL's PUT (#180), which only an Assistant's `curl
-T` gets; also `SERVER_ONLY`.

The iOS Shortcut's codes (`links.shortcut.ShortcutMessages`, #266) carry a Russian `message` too and
are `SERVER_ONLY`: `shortcut_key.invalid` (401: no key, a wrong or a revoked one),
`shortcut.rate_limited` (429), `shortcut.no_folders` (409), `shortcut.folder_gone` (404) and
`shortcut.several_addresses` (400).

The downloader's codes (#268) are `SERVER_ONLY` too: `downloader_key.invalid` (401) and
`downloader_job.gone` (410).

## Security, sessions, CSRF

Six chains, in order: `webapp`'s (the bundle, `HIGHEST_PRECEDENCE`), the OAuth server's
(`mcp.oauth.AuthorizationServerConfig`, `+1`), `/mcp`'s (`mcp.oauth.McpSecurityConfig`, `+2`), the
iOS Shortcut's (`links.shortcut.ShortcutSecurityConfig`, `+3`), the downloader's
(`links.downloader.DownloaderSecurityConfig`, `+4`; both built by `links.access.BearerChain`) and
the API chain. None of them sends
`Strict-Transport-Security`: Caddy sets it (deployment.md, Caddy), and Spring's own, added to any
request that arrives as HTTPS through the proxy, made it twice (#182). A new chain turns it off too
(`StrictTransportSecurityTest`). The OAuth server's and `/mcp`'s chains:
[`backend-mcp.md`](backend-mcp.md#security-chains).

The iOS Shortcut's chain (#266) matches `/api/shortcut/**` (not `/api/shortcut-keys`, which is the
API chain's) and takes only a Shortcut key, `Authorization: Bearer <key>` (`ShortcutKeyFilter`):
stateless, so a session is nobody there, and without CSRF, as no cookie counts. An Assistant's token
is a wrong key. The principal is named by the Member id, as a session's. Without a valid key: `401
shortcut_key.invalid` with `WWW-Authenticate: Bearer`. No other chain reads a Shortcut key, so
everywhere else, `/mcp` included, its holder is not logged in. The key is never logged.

The downloaders' chain (#268) matches `/api/downloader/**` and is built the same way: only the
operator's two keys (`DOWNLOADER_SERVER_KEY`, `DOWNLOADER_HOME_KEY`, compared by hash in constant
time; the principal is the `Downloader`), else `401
downloader_key.invalid`; without a key set, nobody gets in. It is no Member, and nobody elsewhere.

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
- **CSRF**: `CookieCsrfTokenRepository.withHttpOnlyFalse()` (cookie `XSRF-TOKEN`, path `/`, `Secure`
  unless `COOKIES_SECURE=false`, which only `scripts/dev.sh` sets, `SameSite=Lax`) with a plain
  `CsrfTokenRequestAttributeHandler`, so the raw token comes back in the `X-XSRF-TOKEN` header on
  every non-GET request, login and bootstrap included. `GET /api/auth/session` loads the deferred
  token, which writes the cookie.

**Sessions** are server-side in PostgreSQL (Spring Session JDBC; tables `spring_session` and
`spring_session_attributes` from `V1`, `initialize-schema: never`), so they survive redeploys.

- Cookie `SESSION`: `HttpOnly`, `Secure` (as the CSRF cookie), `SameSite=Lax`, `Max-Age` =
  `SESSION_TIMEOUT`.
- Sliding expiry: Spring Session renews the session on each request but only writes the cookie when
  the id changes, so `SlidingSessionCookieFilter` (order `SessionRepositoryFilter.DEFAULT_ORDER +
  1`) re-sends the cookie with a fresh `Max-Age` on every request with a valid session.
- `SessionLogin.logIn(memberId, request, response)` is the only way in (bootstrap, login, Invite
  acceptance, password reset). It changes the session id if a session exists (fixation protection)
  and stores an `AuthenticatedMember` whose `getName()` is the Member id. Spring Session indexes
  that as `principal_name`, so `FindByIndexNameSessionRepository.findByPrincipalName(memberId)`
  finds all of a Member's sessions. `PasswordResetCompletion` sets the new password, uses up the
  link and deletes them all in one transaction, publishing `family.PasswordResetCompleted` in it
  (the `mcp` module revokes the Member's Assistant connections there, `links` their Shortcut keys),
  so a failure changes nothing; then `PasswordResetController` logs in on the current device. For
  that, Spring Session's JDBC writes join a surrounding transaction (`SessionTransactionConfig`
  defines `springSessionTransactionOperations` with `PROPAGATION_REQUIRED`; Spring Session's default
  is `REQUIRES_NEW`). Writes made outside a transaction, as in the session filter, still get their
  own.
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

Migrations are in `backend/src/main/resources/db/migration`; the tables below list each one and what
it creates.

- **Append-only** (S5): never edit a migration merged to `main`; add a new one with a version higher
  than the highest on `main`. `scripts/check-migrations.sh` (CI job `migrations`, also part of
  `scripts/check.sh`) fails on a changed, deleted or renamed merged migration and on a new version
  that is not higher; its self-test is `scripts/check-migrations-test.sh`. It also warns when a new
  version is new on another fetched branch too (`origin/*`): whichever merges second renumbers, and
  a dev database that ran the other file needs `scripts/dev.sh --fresh-db`. On an integration
  branch, `scripts/merge-gate.sh` holds the branch's own migrations to the same rule, but lets them
  be renumbered once `main` has a version as high as theirs (the guard's header).
- **Defaults** are inserted by the same migration that creates their table, so they are written
  exactly once per installation and never come back after a Member edits or removes them. The
  exception is the Default Shopping lists: a List needs an Owner, so they come from the first
  Member's registration (`family.FirstMemberRegistered` → `lists.list.ShoppingListDefaults`), not
  a migration, which is just as once-only; installations from before them get no backfill. The
  starting Pins (#214) of the Members already there come from `V43`, which creates `pin`; a later
  Member's from registration (`MemberJoined`, `FirstMemberRegistered`); the starting Folders (#262)
  likewise, from `V52`. Russian
  strings are allowed there (I1, "seed data"). Default rows get Versions from the trigger like any
  write.
- Hibernate only validates the schema (`ddl-auto: validate`); the schema comes from Flyway alone.
- Server-only tables (`family`, `password_reset`, `invite`, Spring Session, `push_subscription`,
  `pending_batch`, `pending_batch_item`, `pending_link_batch`, `pending_link_batch_link`,
  `scheduler_step`, `announcement_sent`, the `oauth2_*` tables, `assistant_client`,
  `assistant_call`, `assistant_action`, `shortcut_key`, `pending_link_preview`, `pending_kept_page`,
  `saved_links_pace`, `unused_video`, `unused_post_picture`, `video_download`, `post_video`) have no
  sync columns and may be hard-deleted. `token_hash` and `key_hash` columns are `BYTEA` with a
  32-byte check.

### Migrations V1 to V32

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
| `V19__announcement_sent.sql`    | `announcement_sent` (`id` text primary key, `sent_at`): each catalog Announcement that has arrived (recorded by the scheduler step; `sent_at` is when it arrived) |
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

### Migrations V33 to V51

| File                            | Creates                                                                                            |
| ------------------------------- | -------------------------------------------------------------------------------------------------- |
| `V33__oauth.sql`                | Spring Authorization Server's tables for PostgreSQL (`blob` → `text`, `timestamp` → `timestamptz`): `oauth2_registered_client` (`redirect_uris` widened to 4000), `oauth2_authorization` (indexes on `principal_name`, `state` and the code, access and refresh token values), `oauth2_authorization_consent`; and `assistant_client` (→ `oauth2_registered_client` cascading: the client's `assistant` and `loopback`): Assistants (#171) |
| `V34__assistant_call.sql`       | `assistant_call` (`authorization_id` → `oauth2_authorization` cascading, `called_at`): each authorization's last call to `/mcp`, for Settings «Ассистенты» (#172) |
| `V35__assistant_action.sql`     | `assistant_action` (`member_id` → `member` cascading, `assistant`, `at`, `tool`, `summary`, `target`, `url`; indexes on `(member_id, at)` and `at`): the Assistant actions log (#174) |
| `V36__pending_batch_via.sql`    | `pending_batch.via` (nullable text): the Assistant a pending Batch came through (#175) |
| `V37__assistant_import.sql`     | `assistant_import_record` (`record_id` key, `member_id` → `member` cascading, `assistant`, `import_id`, `record_table`, `kind`, `created_at`; index on `(member_id, assistant, import_id)`): the records of each Assistant import, for the log's counts and its undo (#179, #180) |
| `V38__assistant_upload.sql`     | `assistant_upload` (`token_hash` key: the SHA-256 of the upload URL's token; `member_id` → `member` cascading, `assistant`, `import_id`, `child_id`, `file_name`, `mime_type`, `declared_size`, `expires_at`, `used_at`, `document_id`; index on `expires_at`): an Assistant's one-time upload URLs (#180); `assistant_import_record.version` (bigint): a record's Version as its import left it, so `undo_import` keeps one changed since (#180) |
| `V39__idea.sql`                 | `idea` (syncable; author → `member`; `title`, `details` (nullable), `status` (`new`, `discussing`, `in_progress`, `done`, `declined`), `created_at`, `last_activity_at`): Ideas (#191); and `member.developer` (boolean, default false: the New Ideas switch, #195) |
| `V40__idea_comment.sql`         | `idea_comment` (syncable; `idea_id` → `idea`, `author_id` → `member`; `text`, `asks_author`, `declines`, `created_at`): an Idea's Discussion, append-only (#192) |
| `V41__idea_via_issue_url.sql`   | `idea.via`, `idea.issue_url`, `idea_comment.via` (nullable text): Ideas through an Assistant (#197) |
| `V42__list_icon.sql`            | `list.icon`, `list.icon_color` (nullable codes of the List icon sets, checked in Java; `NULL`: the List kind's icon): List icons (#212) |
| `V43__pin.sql`                  | `pin` (syncable; → `list`, Member → `member`; indexed by List): a Member's Pin of a List to Home; pins every Shared, non-deleted shopping list with no Child for every Member (#214) |
| `V44__module_choice.sql`        | `module_choice` (syncable; Member → `member`; `module`, `shown` and `position` nullable; unique per Member and Module): a Member's choice about a Module on their Home (#234) |
| `V45__recipe.sql`               | `recipe` (syncable; `name`, `favourite`, `minutes`, `servings`, `ingredients` and `steps` (JSON lists), `source`, `note`, `make_ahead`, `kcal`, `protein`, `created_at`; all but the name optional): the Family's Recipes (#252) |
| `V46__recipe_cover.sql`         | `recipe.cover_id` (unique, optional): names the Recipe's cover in the file store (#253) |
| `V47__item_history_category.sql` | `item_history.category_id` (nullable → `category`), filled from each List's newest Item with the name; names of one List that differ only in ё/е become one row (#255) |
| `V48__usually_at_home.sql`      | `usually_at_home` (syncable; `name` unique, `at_home`): the Ingredient names usually at home, with their Defaults (#255) |
| `V49__assistant_cover_upload.sql` | `assistant_upload.recipe_id` (nullable), `file_name` nullable: an upload URL for a Recipe's cover (#254) |
| `V50__item_recipe.sql`          | `item_recipe` (syncable; → `item`, → `list`, `recipe_id` with no foreign key; unique on (`item_id`, `recipe_id`)): which Recipes an Item was added for; `item.typed` and `item.taken_back` (#256) |
| `V51__imported_recipe_names.sql` | `assistant_import_record.created_name`, `created_source` (a Recipe's, else `NULL`): what an import created a Recipe as, so running it again finds one renamed or deleted since; those imported before get what they have then (#218) |

### Migrations from V52

| File                            | Creates                                                                                            |
| ------------------------------- | -------------------------------------------------------------------------------------------------- |
| `V52__links.sql`                | `folder` (syncable; Owner → `member`; icon codes nullable, checked in Java), `link` (syncable; → `folder`, Creator → `member`; indexed by Folder), `folder_pin` (syncable; → `folder`, Member → `member`; indexed by Folder), `last_folder` (syncable, pull-only; one row per Member); the starting Folder «Моё» of every Member there (#262) |
| `V53__link_notifications.sql`   | `pending_link_batch` (key actor → `member`, Folder → `folder`; first and last change, `via`), `pending_link_batch_link` (→ `pending_link_batch` cascading, → `link`; `position` for the order), `folder_mute` (syncable; → `folder`, Member → `member`; indexed by Folder) (#264) |
| `V54__shortcut_key.sql`         | `shortcut_key` (Member → `member` cascading; `name`, `key_hash` unique, `created_at`, `last_used_at`): Shortcut keys (#266) |
| `V55__link_preview.sql`         | `link.page_title`, `link.picture_id` (unique; both optional): what the server read of the Link's page; `pending_link_preview` (→ `link` cascading; `address`, `attempts`, `due_at`): the pages still to be read (#263) |
| `V56__link_video.sql`           | `link.video_id` (unique), `video_size`, `video_chunk_size`, `video_type`; `link.address` optional; `unused_video`: objects still to be deleted (#267) |
| `V57__video_download.sql`       | `link.video_state` (none with a video); `video_download` (→ `link` cascading; the address, whose taking it is and until when): the downloader's jobs (#268) |
| `V58__home_downloader.sql`      | `video_download.for_home`: the server's downloader failed, the job is for the one at home (#269) |
| `V59__video_download_try_again.sql` | `video_download.tries_again_at`: the site wasn't reached, the job waits until then (#235) |
| `V60__link_description.sql`     | `link.page_description` (the server's) and `link.description` (the Members' own), both optional (#281) |
| `V61__redo_link_previews.sql`   | `pending_link_preview.redo`; a row for every Link there with an address, whose texts are to be made anew, once (#283) |
| `V62__course.sql`               | `course` (syncable; `member_id` → `member` or `child_id` → `child`, exactly one) and `course_schedule` (syncable; `course_id` → `course`, one per day): Courses and the versions of their schedule (#332) |
| `V63__course_payment.sql`       | `course_payment` (syncable; `course_id` → `course`, `recorded_by_id` → `member`): the Payments of Courses (#334) |
| `V64__lesson_change.sql`        | `lesson_change` (syncable; `course_id` → `course`, one per scheduled day): cancelled, moved and added Lessons (#335) |
| `V65__course_break.sql`         | `course_break` (syncable; `course_id` → `course`): Breaks of Courses; `course.resumed_day` (#337) |
| `V66__kept_page.sql`            | `kept_page` (syncable; → `link`, unique; `author`, `parts`); `pending_kept_page` (→ `link` cascading; `attempts`, `due_at`): the pages still to be kept; `link.page_state`, `kept_posts`, `kept_pictures`, `kept_incomplete` (#308) |
| `V67__post_pictures.sql`        | `kept_page.picture_ids`; `unused_post_picture`: objects still to be deleted, as `unused_video` (#310) |
| `V68__post_video.sql`           | `post_video` (→ `link` cascading; `video`, `file`, `attempts`, `due_at`): the videos the app gets itself; the downloader's jobs and states of Links to Threads go (#314) |
| `V69__home_pages.sql`           | `pending_kept_page.for_home` and whose taking it is (`take_id`, `lapses_at`, …): the page is for the home downloader (#317) |
| `V70__posts_of_saved_links.sql` | `pending_kept_page.saved_at`; a job for every Link there with an address, whose post is to be kept, once; `saved_links_pace`: when the next of them may be begun (#318) |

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

2. Entity: map `version` and `updatedAt` with `@Generated(event = {EventType.INSERT,
   EventType.UPDATE})` and `@Column(insertable = false, updatable = false)`, so Java never writes
   them and Hibernate reads them back. Give it a `markDeleted()` that sets `deleted = true`.
3. Repository: extend `Repository<E, UUID>` (not `JpaRepository`) and declare only what you need:
   `saveAndFlush`, `findById` (including deleted rows, so an operation can tell "deleted" from
   "new") and `findByVersionGreaterThan(long)` for the pull. No delete methods (S2).
4. Push: implement `sync.SyncableTable` in the owning module (a bean, not `@Transactional`):
   - `name()`: the table name the client uses;
   - `apply(operation)`: `return Outcome.deleteWins(operation, repository.findById(id),
     this::upsert, this::delete)` (the entity implements `sync.SyncedRecord`). It answers `IGNORED`
     for a deleted row and for deleting an unknown one (delete wins). A table with name-based ids
     uses `Outcome.upsertRestores` instead (Area ratings, Check-ins, Monthly reviews, Items' links
     to Recipes), unless its rows are never deleted (Module choices).
     `delete(entity)`: `markDeleted()`, `saveAndFlush` → `APPLIED`. `upsert(operation, existing)`:
     merge the carried fields (`operation.has/text`) over the stored ones, validate everything
     (unknown id: every required field must be there), throw `FieldErrors`/`ApiException` to reject,
     then create or change and `saveAndFlush` → `APPLIED`. Server-set fields (Owner, Creator…) come
     from `operation.memberId()`, never from `fields`; times from the injected `Clock` bean (a
     `Clock clock` constructor parameter; `ClockTest` fails on a bare `Instant.now()` or
     `Clock.system…()`, Testing). The push already holds `FamilyLock`; the Family id is
     `Family.id()`.
5. Pull: `changesSince(version, memberId)`:
   `SyncRow.changes(repository.findByVersionGreaterThan(version), visible, (row, fields) -> …)`
   putting what the client stores (no secrets; nullable values allowed); it sends a tombstone for
   deleted rows and for rows `visible` refuses for this Member (A1; leave `visible` out when every
   Member sees every row).
6. No REST write endpoint. A REST read endpoint only if something other than the client's local
   store needs it.
7. Any other code path writing the table takes `FamilyLock` first.
8. Add the table to the list in [`sync.md`](sync.md) in the same PR (S1), and on the client to
   `SYNCED_TABLES` with a new Dexie version ([`frontend.md`](frontend.md#local-store-and-sync)).
9. Tests through HTTP with two `Browser`s and the helpers in `SyncRequests` (`push`, `upsert`,
   `delete`, `pull`, `change`, `fields`, `version`, `memberId`) and `ListOperations`, as
   `ChildrenSyncTest`, `ChildFieldValuesSyncTest`, `lists.ListsSyncTest`,
   `lists.ChildListsSyncTest`, `lists.ItemsSyncTest`, `lists.CategoriesSyncTest`,
   `lists.ItemHistorySyncTest`, `lists.ItemDueDateSyncTest`, `lists.ItemRepeatSyncTest`,
   `lists.ItemRepeatCopySyncTest`, `lists.ItemAssigneeSyncTest`, `lists.PinSyncTest`,
   `notifications.MuteSyncTest` and `home.ModuleChoicesSyncTest` (per-Member tables) do.

## Testing

- **Time**: there is one `Clock` bean (`TimeConfig`, `Clock.systemUTC()`; shifted only for
  screenshots, Configuration), and every class that needs the time takes it by constructor
  injection into a `Clock clock` field; main code never calls a bare `Instant.now()`,
  `LocalDate.now()` and the like, nor `Clock.system…()` outside `TimeConfig`. The installation's
  zone, day and wall-clock time come from `InstallationTime` (`zone()`, `today(clock)`,
  `now(clock)`, `at(instant)`), the one class that calls `ZoneId.systemDefault()`. `ClockTest`
  (ArchUnit) enforces all three. A test fixes the time with `TestClock`:
  `@Import({PostgresTestcontainer.class, TestClock.Config.class})`, `@Autowired TestClock clock`,
  then `clock.setToday(LocalDate.of(…))` (noon of that day in the JVM's zone, far from midnight)
  or `clock.set(instant)`; see `lists.ItemRepeatCopySyncTest`.
- **No Dock icon**: Gradle's `Test` tasks and `bootRun` set `java.awt.headless=true`, since a test
  that reads pictures without Spring would otherwise put Java into the Mac's Dock and take the
  focus.
- **HTTP seam (T1)**: `@SpringBootTest @AutoConfigureMockMvc @Import(PostgresTestcontainer.class)`.
  `PostgresTestcontainer` provides PostgreSQL 18 through `@ServiceConnection`; Spring reuses one
  container per test context. Flyway runs as in production. Assertions go through HTTP only; JDBC is
  used for fixture set-up.

### Shared helpers at a glance

- Reach for these before writing a helper of your own (details below).

  | Helper | Use it when |
  | --- | --- |
  | `PostgresTestcontainer` | every `@SpringBootTest`: `@Import` it for PostgreSQL 18 |
  | `Browser` | any HTTP test: one device on MockMvc with cookies and CSRF |
  | `FreshInstallation` | `@BeforeEach` of a test that needs an empty Family, or adds Members by JDBC |
  | `SyncRequests` | any sync test: push/pull operations, read a pulled change, the two usual devices |
  | `ListOperations` | a `lists.*SyncTest`: the List and Item operations it pushes |
  | `LinkOperations` | a test that pushes Folders, Links or Folder Pins (`links`, and the modules that read it) |
  | `MedicalOperations` | a test that pushes Illnesses, Illness events or Medicines |
  | `LessonOperations` | a test that pushes Courses, their schedules, Payments, changed Lessons or Breaks |
  | `RecipeOperations` | a test that pushes a Recipe or what is usually at home |
  | `HttpDevice` | a real port: restarts, SSE streams, a file sent over real HTTP (`sendFile`) |
  | `RestartedApp` | a restart of the app that reads Links' pages (`links`): its first run, and one a day later |
  | `EventStream` | reading `/api/sync/events` on an `HttpDevice`: the next `changed` event, comments, the end |
  | `MigrationSchema` | a migration that fills rows: run it in a schema of its own, on rows written before it |
  | `LockWaits` | proving a request waits on the Family lock |
  | `TestClock` | a test whose answer depends on today or now: fix the server's clock, or move it on by the minute with the scheduler step (`everyMinuteUntil`); `at(day, "09:00")` is the moment to set it to |
  | `InstallationZone` | a test of the installation's time zone: run its steps in another one |
  | `FakePushGateway` | a test that checks push messages: records each push, answers `GONE`/`FAILED` on request |
  | `PushDevices` | a test that needs a device subscribed and Notifications on |
  | `links.preview.FakeInternet` | a test that lets the server read web pages: made-up sites, their addresses and answers |
  | `links.EarlierInstallation` | a test of what an update does to Links saved before: the app of today started, and restarted, on a database of an earlier version |
  | `links.ThreadsPage` | a test that needs a Threads page: made-up posts in the shape of a real one |
  | `links.InstagramPage` | a test that needs the embed page of an Instagram post: a made-up carousel, single picture or video |
  | `links.TelegramPage` | a test that needs the embed page of a Telegram post: made-up, in the shape of a real one |
  | `links.ArticlePage` | a test that needs an article: a made-up page of any site, the text among what isn't it |
  | `links.TestDownloader` | a test that needs a downloader, the server's or the home one: takes jobs and reports them |
  | `links.HomeComputer` | a test of pages from the home downloader: what each address answers at home, and page jobs done to their end |
  | `links.KeptPageRows` | a test of what comes after a page was read, or while it waits: a Link's Kept page, a post's or an article's, or its place in the queue, here or at home, written as the server stores them |
  | `files.InMemoryFileStore` | a test that uploads Documents or covers: the file store in memory, to read what was stored, lose an object or fail deletes |
  | `files.Minio` | a test of the bucket store: an S3-compatible server in a container |

### Shared helpers in detail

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
  - `FreshInstallation`: `reset(jdbc)` in `@BeforeEach` truncates sessions, `child`, `medicine`,
    `recipe` and `member` (both cascading: Invites, resets, Lists, Items, Categories, Item history
    and Child field values) but keeps `child_field` Defaults; `removeChildFields(jdbc)` (with their
    values); `addMember(jdbc, email, password, name, gender)`; `neverRanTheSchedulerStep(jdbc)` (the
    scheduler step's last run time back to `NULL`, as on a new database). A truncate stopped by a
    deadlock with what the test before left running is done again (`FreshInstallationTest`).
  - `SyncRequests`: `upsert(table, id, fieldsJson)`, `delete(table, id)`, `push(device, ops…)`,
    `pull(device, since)`, `change(device, since, table, id)` (the pulled change or `null`),
    `fields(device, table, id)` (as a first pull returns them), `fieldsOf(change)`, `changes(device,
    table)` (every change of the table in a first pull), `version(result)`,
    `memberId(device)` (the logged-in Member's id), and the two devices most sync tests start
    from: `bootstrapAnna(mvc)`, `loginBoris(mvc, jdbc)` (Boris added by JDBC, so without what
    registration gives a Member); `joinByInvite(mvc, inviter)`, a Member who registered by an
    Invite.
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
    `subscription(endpoint)` as JSON), `switchNotifications(device, on)`.
  - `MigrationSchema`: a schema of the test's own to migrate up to a version, fill as a running
    installation, then migrate on (`lists.PinMigrationTest`).
  - `ListOperations`: the Lists' operations most `lists.*SyncTest`s push, statically imported:
    `list(id, name, kind, visibility)`, `category(id, listId, name, position)`,
    `add(id, listId, text)` (an open Item), `done(id, done)`,
    `mute(id, listId)` (a Mute of the List, used by the `notifications` tests), `pin(id, listId)` (a
    Pin of the List, #214).
  - `LinkOperations`: the same for `links`: `folder(id, name, visibility)`, `folderVisibility(id,
    visibility)`, `link(id, folderId, address)`, `move(id, folderId)`, `folderPin(id, folderId)`,
    `folderMute(id, folderId)`, `linksShown(shown)` (the Member turns «Ссылки» on or off).
  - `files.InMemoryFileStore` (package `files`, as `FileStore` is package-private):
    `@Import(InMemoryFileStore.Config.class)` puts it in place of the configured store
    (`@Primary`); `keys()`, `object(key)`, `lose(key)`, `failDeletes()`,
    `whileDeleting(…)`, `reset()` (call it in
    `@BeforeEach`). See `medical.DocumentsTest`.
  - `files.Minio`: `container()` is a new MinIO Testcontainer (`pgsty/minio`, pinned by
    release tag: neither `minio/minio` on Docker Hub nor `quay.io/minio/minio` can be pulled any
    more, checked 2026-11-17), `createBucket(container, name)` creates a
    bucket with the image's `mc`. See `files.S3FileStoreTest`.
  - `MedicalOperations`: the Medical card operations the `medical` tests and
    `notifications.DoseNotificationTest` push, statically imported: `illnessOf(personField, person,
    id, name)`, `temperature(id, illness, date, time, value)`, `dose(id, illness, medicine, amount,
    temperature)`, `medicine(id, name)`. A helper one test class needs stays in it; one a second
    class needs moves here.

### Kinds of tests

- Concurrency (`PullNeverSkipsASlowerWriteTest`, `MemberWritesTakeTheFamilyLockTest`): a raw JDBC
  connection holds a row lock, a request runs on another thread, and the test waits until it is
  blocked (`LockWaits.transactionsWaitingOnALock(jdbc)` reads `pg_stat_activity`,
  `wait_event_type = 'Lock'`; `LockWaits.waitUntil`). **The one exception to "through HTTP only"
  (T1)**: no HTTP answer can tell a request blocked on the Family lock from a slow one, so the
  ordering guarantee is proven by watching the database. Use `LockWaits` for any new such test.
- **Shared rule cases** (`RuleCases`; `lists.ItemNamesTest` runs the web's
  `shared/cases/ingredientNames.json`, #255; `links.preview.PageTextsTest`, `pageTexts.json`, #279;
  `links.LinksQueryTest`, `linkSearch.json`, #316;
  `goals.GoalRuleCasesTest`, #176): the Java ports of the Goals rules (`Progress`, `YearMarker`,
  `Streak`, `GoalRowIds`) are called directly on the web's case files, not through HTTP, because the
  cases are the contract both sides keep (spec #167 "Java ports"); what an Assistant reads of them
  is tested through `/mcp` (`mcp.McpGoalsToolsTest`).
- **Restart tests**: `HttpDevice` (real port, cookies survive restarts) with
  `HttpDevice.startApp(postgres, testConfigurations…)` against a test-owned static container (pass
  `FakePushGateway.Config.class`, `TestClock.Config.class` and get their beans from the context);
  see `SessionSurvivesRestartTest`, `ChildFieldDefaultsTest` and
  `notifications.BatchesSurviveRestartTest`. `bootstrapAnna()` sets the installation up;
  `links.RestartedApp` is a run of the app reading Links' pages, and one a day later. To start the
  app on the database of an older release, migrate its `public` schema with `MigrationSchema` first
  (`links.EarlierInstallation`).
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
- **Assistants** (`mcp` tests): [`backend-mcp.md`](backend-mcp.md#testing).
- **Rules as tests** (plain JUnit, no Spring; ArchUnit where the rule is about classes): the
  `/backend` tests in the table of [`CODING_STANDARDS.md`](../../CODING_STANDARDS.md). A file such
  a test reads outside its classpath is an input of the `Test` tasks in `build.gradle.kts`.
- Other: `ModularityTest` (Modulith verify), `WebBundleServingTest` (RANDOM_PORT +
  `TestRestTemplate`; test bundle in `src/test/resources/static/`), `ForwardedHeadersTest`
  (`TRUSTED_PROXIES=127\.0\.0\.1` + `X-Forwarded-For`), `PasswordResetCommandTest` (runs the command
  entry point against Testcontainers), `HealthEndpointTest`, `ApiErrorsTest`,
  `notifications.announcement.AnnouncementCatalogFileTest` (plain JUnit on the real
  `announcements.json`: the limits in deployment.md "Adding an Announcement to a release").

### Running the tests

- Run with `../scripts/with-toolchain.sh ./gradlew test` from `backend/` (Docker must be running;
  one class: `--tests '*ItemSyncTest'`). A failing test prints its name, assertion and stack trace
  in Gradle's output (`testLogging`), so there is no need to read `build/test-results/`. One test
  run per worktree: `gradlew test` takes `.check.lock` at the repo root (as `check.sh` does), and a
  second one fails at once, naming the run that holds it. The wrapper finds JDK 21 and Node 22 as
  `check.sh` does, so no `JAVA_HOME` or `source` is needed. CI runs `spotlessCheck`, `compileJava
  compileTestJava` and `test`.
- **Heap**: the test JVM has Gradle's default 512 MB. Spring keeps each test context it starts
  (one per distinct test configuration: `@Import`s, `properties`, `@DynamicPropertySource`);
  `src/test/resources/spring.properties` caps that cache at the 8 most recently used
  (`spring.test.context.cache.maxSize`), so a new test configuration does not raise what the suite
  needs. Unbounded, the heap still live when `medical.DocumentUploadOverHttpTest` started was
  ~270 MB and its 20 MB upload (copied several times on its way to the file store) ran out (#176);
  capped, ~220 MB. Reuse an existing test configuration where a test can; a test that sends a
  large body streams it (`BodyPublishers.concat`) rather than copying it.
- **Up to three test JVMs at once** (`maxParallelForks` in `build.gradle.kts`: half the cores, two
  in CI), each running whole test classes. Nothing outside a JVM is shared, so a test that needs a
  fixed port or a file at a fixed path would meet itself: take a free port and a `@TempDir`. CI
  also halves the classes between two jobs with `-PtestPart=links` and `-PtestPart=rest`.
- **Password hashing is cheap in tests**: `PostgresTestcontainer` puts `QuickPasswords`, bcrypt at
  its lowest cost, in place of production's encoder. Almost every test signs in two Members, and at
  the full cost that was half the suite's time. `PasswordEncoderConfigTest` holds production to the
  full cost.
- **One PostgreSQL per test JVM**: `PostgresTestcontainer` starts one container and gives each test
  context a database of its own on it, so cached contexts never share rows. A test that starts the
  app itself (`HttpDevice.startApp`) takes an empty database from
  `PostgresTestcontainer.newDatabase()`, or its context's by injecting `JdbcConnectionDetails`.
  Where every test needs one prepared the same way, prepare it once and give each test a
  `PostgresTestcontainer.copyOf` it, as `links.EarlierInstallation` does.
- A test that fails only sometimes is fixed test-first, as on the web:
  `scripts/repeat-test.sh <path to the test class .java> [n]` red (some runs fail), fix, then n/n.
- `scripts/check.sh` runs everything from any directory: the guards and the cheap web steps first
  (`format:check`, `lint`, `typecheck`), then `./gradlew spotlessCheck` and `build`, then the web
  `test` and `build` and `scripts/update-flow-test.sh`, and ends with a summary of every step
  (`--keep-going`, `--image`, `--stack`: its header). Formatting is checked, not applied:
  `scripts/quick-check.sh --fix` formats, and without `--fix` runs the fast guards, the format
  checks, lint, typecheck and Error Prone in about 20 s. From the web steps on, one `check.sh` runs
  at a time on a computer: others wait their turn, first come first served and merges before checks,
  and say every minute which worktree they wait for (`scripts/lib/check-queue.sh`;
  `CHECK_MAX_RUNS=2` lets two run). `scripts/merge-gate.sh
  <integration branch>` merges into that branch within one turn, so the branch doesn't move under a
  merge being checked; it guards the migrations before it waits (its header).

## Local development

- `scripts/dev.sh` starts the dev PostgreSQL (`deploy/docker-compose.dev.yml`), the backend
  (`bootRun` against it, port 8080) and Vite (port 5173) with the toolchain, waits until both
  answer and prints the local and network URLs; Ctrl-C stops the backend and Vite (the database
  keeps running).
- `dev.sh` keeps stored files (Documents, covers) in `~/.cache/family-app/dev-documents`
  (`DOCUMENTS_FOLDER`), shared by every checkout as the dev database is; `--fresh-db` leaves them
  (rows that no longer exist just leave their files behind).
- `scripts/dev.sh --fresh-db` first backs up the dev database to a printed path
  (`~/.cache/family-app/dev-db-backups/`), then empties it, so the app starts as a fresh install.
- When the branch has a Flyway migration not on `origin/main`, `dev.sh` refuses to start (the dev
  database would then fit only this branch); `--allow-new-migrations` backs it up first, to a
  printed path, then starts and applies them.
- `scripts/dev.sh --preview` serves the last commit, built and frozen, beside a plain `dev.sh`: what
  a person tries on a phone while work goes on. The commit is in the corner of every screen.
- Restore a backup with `pg_restore` in the dev database container (the command is in the header
  of `dev.sh`).
- Inspect the dev database with `scripts/db.sh "<sql>"`; `-c <container>` targets another
  PostgreSQL container, e.g. a Testcontainers one from `docker ps`.
