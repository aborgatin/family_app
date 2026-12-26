# Deployment

How the app is built, shipped and run. One installation per Family (ADR-0004). The sources are
`Dockerfile`, `.github/workflows/ci.yml`, `deploy/` and `scripts/`; the header comments of the
scripts are authoritative for their options.

## Contents

Read this index, then only the sections for your area (`scripts/check-doc-index.sh` keeps it in
step with the headings).

- [Image](#image): the multi-stage `Dockerfile`, what each stage builds
- [CI/CD](#cicd): the CI jobs, which run on a pull request, `scripts/check.sh` locally, image tags
- [Server layout](#server-layout): the VPS, the `deploy/` copy and `.env` on it
- [Compose services](#compose-services): the services of `deploy/docker-compose.yml`, logs, and the
  local dev database (`docker-compose.dev.yml`, `scripts/dev.sh`)
- [Caddy](#caddy): HTTPS, redirects, compression, which security header comes from where
  (`deploy/Caddyfile`)
- [Static sites](#static-sites): other sites the same Caddy serves (`deploy/sites/`, `/var/www`),
  uploading a page
- [Environment variables](#environment-variables): every `deploy/.env` setting and what reads it
- [Deploy and rollback](#deploy-and-rollback): the checks before (publish, Announcements, `deploy/`,
  migrations), pulling a new image, checking it, rolling back to a tag
- [Production QA](#production-qa): reading the app's log on the server, the client checklist for a
  release that adds an Assistant integration
- [Adding an Announcement to a release](#adding-an-announcement-to-a-release): the «Что нового»
  catalog, when an entry is sent, the empty-catalog-first rule
- [Password reset](#password-reset): the operator's one-time reset link
- [Push keys (VAPID)](#push-keys-vapid): generating the key pair push messages need, once per
  installation
- [Document files](#document-files): the Cloudflare R2 bucket of Document files, its API tokens,
  the encryption key, its nightly copy in B2
- [Videos of Links](#videos-of-links): the R2 bucket of kept videos, its token and key, not backed
  up
- [The downloader](#the-downloader): the optional service that gets the videos of saved Links:
  turning it on and off, its log, updating yt-dlp
- [The home downloader](#the-home-downloader): the same program on a Mac at home, for what sites
  refuse the server: setting it up, checking it, its log, updating, removing it
- [The trial of articles](#the-trial-of-articles): the setting that lets Members keep the text of
  any page, off by default
- [Backups](#backups): `deploy/backup.sh`, the B2 and R2 targets, encryption, pruning, the Documents
  mirror, cron
- [Restore](#restore): `deploy/restore.sh`, listing and restoring a dump, restoring Document files
- [Server set-up checklist](#server-set-up-checklist): first-time set-up of the server, in order

## Image

`Dockerfile` (repo root) builds everything from source; `docker build .` needs no prior local build.

1. `node:22-bookworm-slim`: `npm ci` and `npm run build` in `web/` → `web/dist`.
2. `eclipse-temurin:21-jdk-noble`: copies `web/dist` into `src/main/resources/static/` and
   `web/src/shared/palette/` (read by `build.gradle.kts`), then `./gradlew bootJar`.
3. `eclipse-temurin:21-jre-noble`: runs `java -jar /app/app.jar` as the non-root user `app`,
   port 8080.

One image serves the API and the web bundle. Program arguments after the image name are passed to
the app, which is how operator commands run ([Password reset](#password-reset)). `.dockerignore`
excludes `.git`, `node_modules`, build output and `docs`.

Stages 1 and 2 run on the build machine's platform (`FROM --platform=$BUILDPLATFORM`), since the
bundle and the jar are the same on every CPU; stage 3 is built per target platform, linux/amd64 or
linux/arm64 (see `publish` in [CI/CD](#cicd)).

## CI/CD

`.github/workflows/ci.yml` runs on every pull request and on push to `main`. On a push to `main`
every job runs. On a pull request a **changes** job (`dorny/paths-filter`) decides which of
`backend`, `web`, `update-flow`, `downloader`, `image` and `image-arm64` run, and each of them skips
itself with `if:`:

| Job                    | Runs on a pull request when changed                               |
| ---------------------- | ----------------------------------------------------------------- |
| `backend`              | `backend/**` and the web files its build and tests read           |
| `web`                  | `web/**`, the backend files its tests read, the scripts it runs   |
| `update-flow`          | the web files that bring a new version to an installed app        |
| `downloader`           | `downloader/**` and its test script                               |
| `image`, `image-arm64` | `backend/**`, `web/**`, `downloader/**`, the Docker and `deploy/` files, its tests |

The exact paths, each with its reason, are in the `filters` of `ci.yml`, whose own change runs every
job.

`migrations` always runs. Never filter with workflow-level `paths:`: a skipped workflow leaves
required checks pending forever, while a skipped job counts as passed (#17). When a job starts
reading a file outside its folder, add that path to its filter: `scripts/check-ci-filters.sh` fails
on a web file the backend reads, or a backend file the web reads, that its filter lacks. The `if:`
conditions fail open: if **changes** itself fails, `backend`, `web`, `update-flow`, `downloader`,
`image` and `image-arm64` run rather than skip, since a skipped required check would let the PR
merge untested.

- **migrations**: `scripts/check-migrations-test.sh` (the guard's self-test), then
  `scripts/check-migrations.sh` against the PR's target branch, or on push to `main` against the
  commit before the push (S5); then `scripts/check-error-codes-test.sh` and
  `scripts/check-error-codes.sh` (every server error code has a client message, I3, its text in
  `ru.errors.json`), the CI filter guard (`scripts/check-ci-filters.sh`), the shell guard, and the
  self-tests of the agent hooks: the one that refuses `pkill` and `killall`
  (`.claude/hooks/no-pattern-kill.sh`), the one that says when a session's branch is behind
  `main` (`.claude/hooks/behind-main.sh`) and the one that denies a subagent's permission prompt
  (`.claude/hooks/no-waiting-subagent.sh`), and of `implement-spec`'s stall watcher. The job always
  runs, since a new code can come from either folder.
- **backend**: `spotlessCheck`, `compileJava compileTestJava` (Error Prone, `-Werror`), `test`
  (Testcontainers, Modulith), in two jobs side by side: `backend (links)` tests the package `links`,
  over half of the time, and `backend (rest)` all others (`-PtestPart` in `build.gradle.kts`).
  Each ends with its slowest tests and classes (`scripts/slowest-tests.sh`), also on the run's page.
- **web**, two jobs side by side: `web (checks)` is `npm ci`, `format:check`, `lint`, `typecheck`,
  `test`, `build`; `web (next year)` is `test:next-year`.
- The jobs named `backend` and `web` run nothing of their own: each is red unless all its parts
  passed or were skipped. The ruleset of `main` requires these names, so a new part goes into their
  `needs`.
- **update-flow**: `scripts/update-flow-test.sh`, an installed app taking a new version in Google
  Chrome ([`frontend.md`](frontend.md#testing) "The update flow in a real browser").
- **downloader** (amd64 and arm64): `scripts/downloader-test.sh`, which builds the downloader's
  image and runs its tests in it without a network, so no real site is ever called.
- **image**: builds the linux/amd64 image (`load: true`, GitHub Actions cache), then
  `scripts/image-smoke-test.sh`, `scripts/deploy-stack-test.sh`, `scripts/backup-restore-test.sh`.
- **image-arm64**: builds the linux/arm64 image natively on an ARM runner (`ubuntu-24.04-arm`) and
  runs `scripts/image-smoke-test.sh` on it. The VPS is ARM64.
- **publish**: only on push to `main`, after every other job but `changes` passes: a red test leaves
  `latest` at the build before. When the test only flaked, `gh run rerun <run id> --failed`
  publishes. Logs in to GHCR with `GITHUB_TOKEN` (`packages: write`) and pushes one multi-platform
  image (linux/amd64 and linux/arm64) under both tags; `docker compose pull` picks the server's
  platform. Only the runtime stage is built for arm64 here, under QEMU (see [Image](#image)). Then
  the downloader's image as `ghcr.io/aborgatin/family_app-downloader`, under the same tags.

Locally, `scripts/check.sh` runs the guards, the cheap web checks (format, lint, typecheck), the
backend build, the web tests and build, the update-flow test and the downloader's tests in one
command from any directory; `scripts/check.sh --image` also builds the image and runs
`scripts/image-smoke-test.sh`, and `--stack` the deploy stack and backup/restore tests too, as the
`image` job does. It fails early when Docker is not running. `scripts/check.sh --changed` skips the
web, backend, update-flow or downloader steps by the same path filters as the `changes` job, read
from `ci.yml`. A run stops itself at `CHECK_TIME_LIMIT` (20 minutes after its turn in the queue); a
test script run by hand gets a limit from `scripts/with-time-limit.sh`.

The deploy stack and backup/restore tests need the stack's fixed subnet (`172.28.14.0/24`,
[Compose services](#compose-services)): only one such stack fits on a Docker. They fail at once,
naming the network that holds it and the `docker compose -p <project> down` that frees it.

Image tags: `ghcr.io/aborgatin/family_app:<full commit SHA>` and `:latest`; the image's
`org.opencontainers.image.revision` label holds the same SHA. Deploy is manual; CI
never touches the server.

Test scripts (each takes an `APP_IMAGE_TAG` or image name and cleans up after itself):

| Script                                 | Checks                                                                                                                                                                                     |
| -------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `scripts/image-smoke-test.sh <image>`  | image + throwaway PostgreSQL 18: health UP, `/` and `/settings` return `index.html`, manifest, caching headers, `bootstrapRequired: true`                                                  |
| `scripts/deploy-stack-test.sh <tag>`   | the production Compose stack with `DOMAIN=localhost` over real HTTPS through Caddy, real client IPs behind Caddy, data survives `down && up`; the downloader ends a job through Caddy and reaches neither the database nor the app itself. Caddy on free host ports of `127.0.0.1` (a compose override for the test only), so 80/443 may be taken (#153) |
| `scripts/backup-restore-test.sh <tag>` | app + PostgreSQL with folders on a local SFTP container as the targets: backup to every target, encryption, pruning, one failing target, cron entry, `--list`, wrong passphrase, scratch restore, live restore after wiping the volume; with MinIO as the Documents bucket: a Document uploaded through the API is mirrored byte for byte, an unchanged run writes nothing, the two steps fail apart, one file and the whole bucket restored with `--documents` open in the app, a deleted object leaves the mirror. No host ports |

## Server layout

- One Hetzner VPS (Cost-Optimized ARM64, 2 vCPU / 4 GB / 40 GB, Nuremberg, Ubuntu 26.04 LTS) with
  Docker Engine and the Compose plugin. Firewall: 22, 80, 443 (TCP) and 443 (UDP, HTTP/3).
- A copy of the repository's `deploy/` directory on the server at `/opt/family-app`, plus its `.env`
  (not in git). All `docker compose` commands below run in that directory. From the Mac: `ssh
  family-vps` (an alias in `~/.ssh/config`: root, key `~/.ssh/family_app_vps`). `backup.sh` and
  `restore.sh` find the Compose file and `.env` next to themselves, so they run from anywhere.
- Docker volumes: `postgres-data` (database), `caddy-data` (certificates, ACME account),
  `caddy-config`, `downloader-data`. Compose project name `family-app`.
- `deploy/backup.log`: output of the nightly backup cron job.
- `deploy/rclone.conf` (not in git, mode 600): the keys for the backup targets and the read-only
  token of the Documents bucket.
- Backblaze B2 (EU Central) and Cloudflare R2 (Eastern North America) each receive the nightly
  dumps, encrypted: two other companies at two other sites. The Document files in R2 are mirrored
  nightly to a B2 bucket of their own (ADR-0014).

## Compose services

`deploy/docker-compose.yml` (project `family-app`), all on the network `internal`
(`172.28.14.0/24`), but the downloader, which shares the network `public` with Caddy alone. Only
Caddy publishes ports.

| Service    | Image                                           | Notes                                                                                                                |
| ---------- | ----------------------------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| `app`      | `ghcr.io/aborgatin/family_app:${APP_IMAGE_TAG}` | waits for `postgres` healthy; healthcheck `curl` on `http://localhost:8080/actuator/health` (start period 90s)       |
| `postgres` | `postgres:18`                                   | volume `postgres-data` at `/var/lib/postgresql` (PG 18 keeps data in `18/docker` below it); `pg_isready` healthcheck |
| `caddy`    | `caddy:2`                                       | ports 80, 443, 443/udp; fixed address `172.28.14.10`; mounts `./Caddyfile`, `sites/` and `/var/www/tropa` (see [Static sites](#static-sites)), volumes `caddy-data`, `caddy-config` |

The optional `downloader` (`ghcr.io/aborgatin/family_app-downloader:${APP_IMAGE_TAG}`, volume
`downloader-data`) starts only with its profile: [The downloader](#the-downloader). All restart
`unless-stopped` and get `TZ`. The app's `TRUSTED_PROXIES` is fixed to
`172\.28\.14\.10` (Caddy), so it trusts `X-Forwarded-*` from Caddy only and sees real client IPs
(used by the login limits).

Logs: `docker compose logs [-f] app` (also `postgres`, `caddy`).

Local development uses `deploy/docker-compose.dev.yml` instead: PostgreSQL 18 only, on
`127.0.0.1:5432` (`DEV_DB_PORT` moves it), database/user/password `family`. `scripts/dev.sh` starts
it, the backend and the web dev server in one command (flags in the header of that script and
backend.md "Local development"). `scripts/db.sh "<sql>"` runs a query against it (`-c <container>`
for another PostgreSQL container, `-d <database>` for another database).

## Caddy

`deploy/Caddyfile`:

- Global `email {$ACME_EMAIL}` for the Let's Encrypt account.
- Site `{$DOMAIN}`: automatic HTTPS (a public domain gets a Let's Encrypt certificate, `localhost`
  gets one from Caddy's local CA), HTTP redirected to HTTPS, `encode zstd gzip` for everything but
  the live-update stream, `reverse_proxy app:8080`.
- **Each security header has one source.** HSTS comes from Caddy alone (#182):
  `header >Strict-Transport-Security "max-age=31536000; includeSubDomains"` is deferred, so it is
  set after the app has answered and replaces rather than adds to the app's headers; the app sends
  none (backend.md, Security). The other security headers (`X-Content-Type-Options`,
  `X-Frame-Options`) are Spring Security's defaults in the app; Caddy adds none of them.
  `scripts/deploy-stack-test.sh` checks for exactly one header on the bundle, the API and the OAuth
  metadata.
- Caddy replaces any client-sent `X-Forwarded-For` with the real client IP.
- **No request path in the logs for an upload URL** (#180): an Assistant's upload URL
  (`/api/assistants/uploads/<token>`) holds a one-time secret in its path. The site has no `log`
  directive, so Caddy writes no access log; its error log (`http.log.error`, e.g. a `502` while the
  app restarts) does name the request, so the global options send that logger through a `filter`
  that replaces such a `request>uri` with `/api/assistants/uploads/(redacted)` (the `default` logger
  excludes it). `scripts/deploy-stack-test.sh` checks both, with the app answering and stopped
  (`check_upload_path_not_logged`). The app logs no request paths (`McpUploadTest`).
- **Live updates (SSE, `GET /api/sync/events`)**: `reverse_proxy` flushes `text/event-stream`
  responses at once and has no read timeout by default, so it needs no setting. The stream is left
  out of `encode` (`@compressible not path /api/sync/events`) so no compressor holds back an
  event. The app's 25 s heartbeat keeps the idle connection open. Graceful shutdown doesn't wait
  for open streams: the app ends them when it stops, and the clients reconnect to the new
  container.

## Static sites

The family app's Caddy holds ports 80 and 443, so other sites on the server go through it too. The
Caddyfile ends with `import sites/*.caddy`: each file in `deploy/sites/` (mounted read-only at
`/etc/caddy/sites`; `SITES_DIR` in `.env` moves it) is one site, with its own automatic HTTPS. The
files a site serves live on the host under `/var/www/<site>` (owner root, files 644, folders 755),
mounted read-only into the `caddy` service. `scripts/deploy-stack-test.sh` sets `SITES_DIR` to an
empty folder, so CI never asks Let's Encrypt for these sites' certificates.

A new site file is picked up by `docker compose exec caddy caddy reload --config
/etc/caddy/Caddyfile`; a new mount needs `docker compose up -d --no-deps caddy` (a few seconds
without HTTPS for the app). Each site needs its own DNS A and AAAA records (at Porkbun) before Caddy
starts serving it.

- **tropa.borgatin.eu** (`deploy/sites/tropa.caddy`, `/var/www/tropa` at `/srv/tropa`): one
  year-in-review page per year, `/<year>/index.html`. `/` redirects (302) to the latest year;
  change the `redir` line and reload to point it at a new one. Upload a page from the Mac (the
  folder is created if missing):

  ```sh
  ssh family-vps 'install -D -m 644 /dev/stdin /var/www/tropa/2027/index.html' < index.html
  ```

## Environment variables

`deploy/.env`, copied from `deploy/.env.example` (placeholders only, A2). Read by Compose and by
the backup scripts (`ENV_FILE` overrides the path; process environment wins over the file).

| Variable                                                            | Example / default                          | Read by                                                                |
| ------------------------------------------------------------------- | ------------------------------------------ | ---------------------------------------------------------------------- |
| `DOMAIN`                                                            | `family.example.com` (required)            | Caddy site; app links `https://<DOMAIN>/invite/…`, `/reset-password/…` |
| `ACME_EMAIL`                                                        | required                                   | Caddy                                                                  |
| `APP_IMAGE_TAG`                                                     | `latest` or a commit SHA (required)        | `app` image tag                                                        |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`                 | required                                   | `postgres`; mapped to the app's `DATASOURCE_*`                         |
| `SESSION_TIMEOUT`                                                   | `180d`                                     | app: session lifetime (sliding) and cookie `Max-Age`                   |
| `INVITE_TTL`                                                        | `7d`                                       | app                                                                    |
| `PASSWORD_RESET_TTL`                                                | `1h`                                       | app                                                                    |
| `LOGIN_LIMIT_PER_EMAIL`, `LOGIN_LIMIT_PER_IP`, `LOGIN_LIMIT_WINDOW` | `10`, `20`, `15m`                          | app: failed-login limits (in memory)                                   |
| `ASSISTANTS_REGISTRATION_LIMIT_PER_IP`, `ASSISTANTS_REGISTRATION_LIMIT_WINDOW` | `20`, `1h`                      | app: Assistant client registrations per IP (in memory)                 |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`                             | required; see [Push keys](#push-keys-vapid) | app: signs and encrypts push messages                                  |
| `VAPID_SUBJECT`                                                     | `mailto:you@example.com` (required)        | app: the contact push services may use                                 |
| `REMINDER_MORNING_TIME`                                             | `09:00`                                    | app: when a Due date without a time is due, in `TZ`                    |
| `DOCUMENTS_ENCRYPTION_KEY`                                          | required; `openssl rand -base64 32`        | app: encrypts Document files (ADR-0010); kept next to `BACKUP_PASSPHRASE` in the password manager: losing it loses every file |
| `DOCUMENTS_S3_ENDPOINT`, `DOCUMENTS_S3_BUCKET`                      | `https://<account id>.r2.cloudflarestorage.com`, `family-documents` (required) | app: the R2 bucket of Document files; see [Document files](#document-files) |
| `DOCUMENTS_S3_ACCESS_KEY_ID`, `DOCUMENTS_S3_SECRET_ACCESS_KEY`      | required                                   | app: that bucket's R2 API token                                        |
| `VIDEOS_ENCRYPTION_KEY`                                             | required; `openssl rand -base64 32`        | app: encrypts the videos of Links (ADR-0015); a key of its own, in the password manager too |
| `VIDEOS_S3_ENDPOINT`, `VIDEOS_S3_BUCKET`                            | `https://<account id>.r2.cloudflarestorage.com`, `family-videos` (required) | app: the R2 bucket of videos; see [Videos of Links](#videos-of-links) |
| `VIDEOS_S3_ACCESS_KEY_ID`, `VIDEOS_S3_SECRET_ACCESS_KEY`            | required                                   | app: that bucket's R2 API token                                        |
| `VIDEOS_MAX_SIZE`                                                   | `1GB`                                      | app: the largest video taken                                           |
| `DOWNLOADER_SERVER_KEY`                                             | blank: off; `openssl rand -hex 32`         | app and `downloader`: the key of [the downloader](#the-downloader)     |
| `DOWNLOADER_HOME_KEY`                                               | blank: none; `openssl rand -hex 32`        | app: the key of [the home downloader](#the-home-downloader)            |
| `ARTICLES_ENABLED`                                                  | `false`                                    | app: `true` turns on [the trial of articles](#the-trial-of-articles)   |
| `COMPOSE_PROFILES`                                                  | none; `downloader`                         | Compose: starts the optional service                                   |
| `TZ`                                                                | `Europe/Berlin`                            | all containers; the host must use the same zone for cron               |
| `BACKUP_REMOTES`                                                    | `"b2:<bucket> r2:<bucket>"` (required)     | `backup.sh`, `restore.sh`: rclone targets, space-separated             |
| `BACKUP_PASSPHRASE`                                                 | required                                   | backup scripts: encrypts the dumps (rclone crypt)                      |
| `BACKUP_RCLONE_CONFIG`                                              | `deploy/rclone.conf`                       | backup scripts                                                         |
| `BACKUP_DOCKER_NETWORK`                                             | none                                       | backup scripts: Docker network for rclone (the test uses it)           |
| `BACKUP_RETENTION_DAYS`                                             | `90`                                       | `backup.sh`                                                            |
| `BACKUP_TIME`                                                       | `03:30`                                    | `backup.sh --cron-entry`                                               |
| `BACKUP_DOCUMENTS_SOURCE`                                           | `r2-documents:family-documents` (required) | `backup.sh`: the Documents bucket, read with its read-only R2 token    |
| `BACKUP_DOCUMENTS_TARGET`                                           | `b2-documents:<bucket>` (required)         | `backup.sh`, `restore.sh --documents`: its mirror in B2 (ADR-0014)     |

A new app setting needs a line in `.env.example` and in the `app` service's `environment:`.

## Deploy and rollback

Deploy the newest `main` build (with `APP_IMAGE_TAG=latest`), in the server's `deploy/` directory:

1. Wait until CI on `main` has run the **publish** job for the commit to deploy (`gh run list
   --branch main`): until then `docker compose pull` gets the previous `latest`.
2. Find the running build: `docker compose images app` shows the running image; its full SHA is
   the `org.opencontainers.image.revision` label (`docker inspect --format '{{index
   .Config.Labels "org.opencontainers.image.revision"}}' $(docker compose images -q app)`; builds up
   to `12fc366` have no label: that one is `12fc366`). Every check below compares it, in a local
   checkout, with `origin/main`.
3. Read the Announcements this release sends: `git diff <running SHA> origin/main --
   backend/src/main/resources/announcements.json`. Each new entry goes out at the first scheduler
   step (two or more as one Update summary, see [Adding an Announcement to a
   release](#adding-an-announcement-to-a-release)) and then stays in «Что нового». Check its `title`
   and `body` against the app as it is now: a later spec may have moved or removed what an entry
   promises (the «Идеи» entry still said «в Настройках» after spec #222). Fix the text in a PR
   before deploying, keeping its `id`; an entry not yet sent can be rewritten.
4. Find what changed in `deploy/`: `git diff --stat <running SHA> origin/main -- deploy/`. Copy
   each changed file. The repo is public, so no key is needed on the server:
   `curl -fsSLO https://raw.githubusercontent.com/aborgatin/family_app/main/deploy/<file>`.
   A changed `.env.example` means a new or renamed setting: add it to `.env`.
5. Find new migrations: `git diff --name-status <running SHA> origin/main --
   backend/src/main/resources/db/migration/`. With any, take a backup first, `./backup.sh`: rolling
   back past a migration may need it (below).
6. Check the configuration before anything restarts; it names any required variable `.env` lacks:
   `docker compose config >/dev/null`.
7. Pull and restart:

```sh
docker compose pull && docker compose up -d
```

8. Check the result: the revision label (step 2) is the deployed commit, and the log shows the
   migrations and the start. Flyway logs its migrations as `o.f.core.internal.command.DbMigrate`,
   which a grep for `flyway` misses:

```sh
docker compose logs app --since 5m | grep -E "DbMigrate|Successfully applied|Started|ERROR"
```

Flyway migrates the database on app start. Sessions live in PostgreSQL, so nobody is logged out.
The installed PWA picks up the new bundle on its next launch.

Pin or roll back: set `APP_IMAGE_TAG` in `.env` to the full commit SHA of a `main` build, then run
the same command. Migrations only go forward: rolling back past a migration works only if the older
code still runs on the newer schema. If it doesn't, restore the backup taken before the deploy.

GHCR access: the server pulls anonymously once the package is public; otherwise
`docker login ghcr.io` with a read-only token.

## Production QA

What a person checks on the server after a deploy that changes what an outside client sees (a new
integration, the OAuth server, `/mcp`). The ticket that asks for the check stays open until it is
done.

**Logs**: Caddy writes no access log, so the app's log is where a client shows up. In the server's
`deploy/` directory:

```sh
docker compose logs --since 1h app | grep 'Client regist'
```

Every registration attempt logs `Client registration: client_name="…" redirect_uris=…`, refused
ones too; an accepted one then logs `Client registered: client_id=… assistant=… loopback=…`
(`mcp.oauth.ClientRegistrationController`). A loopback client's Assistant comes from its
`client_name` ([`backend-mcp.md`](backend-mcp.md#oauth-server), `ClientRegistrationController`), so
a new client's real name is read here before it is trusted.

**Client checklist** for a release that adds an Assistant integration (from PR #199), against
`https://<DOMAIN>/mcp`:

- the OAuth metadata from outside the server
  (`curl https://<DOMAIN>/.well-known/oauth-authorization-server`);
- each client connects, consents and answers `whoami`: claude.ai web and mobile, Claude Code,
  ChatGPT Plus (developer mode), Codex; each one's logged `client_name`;
- one ask per kind of tool in the Member's words: «что у нас на неделе», «добавь меню в покупки»,
  «отметь зал»;
- reconnect with «Медкарты» «Чтение» and «Запись» on; a Medical import through Claude Code with
  `dryRun`, then `undo_import`;
- without «Медкарты»: a Recipe from a screenshot, its cover through Claude Code, a small import with
  `dryRun`, then `undo_import`;
- «Отключить» in Settings «Ассистенты», and the Assistant loses access.

## Adding an Announcement to a release

An Announcement («Что нового», spec #120) is one push to every Member with the Notifications
switch on, telling them what is new. The catalog is
`backend/src/main/resources/announcements.json`, a JSON array in sending order:

```json
[
  {
    "id": "medical-cards",
    "title": "Медкарта",
    "body": "Болезни, приёмы лекарств и документы — для вас и для детей. Медкарта ребёнка — на его странице.",
    "url": "/medical"
  }
]
```

- **Adding one**: append an entry to the array in the release's PR. `id` is any text never used
  before; `title` and `body` are the push's text exactly as written (Russian, no prefix); `url` is
  the app screen a tap opens, a path such as `/settings`, or left out for Home, `/`.
- **Limits, checked in CI**: `id` unique and non-blank; `title` non-blank, at most 60 characters;
  `body` non-blank, at most 180; `url` absent, or starting with `/` and not under `/api`
  (`notifications.announcement.AnnouncementCatalogFileTest`, backend job). Each `url` must also be
  a route of the app's router (`web/src/app/announcementRoutes.test.ts`, web job, whose filter
  includes the catalog file). A bad entry turns the PR red before it can reach a phone.
- **When it is sent**: on the first scheduler step after the new image starts (within a minute of
  `docker compose up -d`), once, with a 7-day TTL so a phone that is off for a few days still gets
  it. There are no quiet hours: deploy when a push is welcome. A Member whose switch is off then
  never gets it, even after turning it on. A failed push is not retried.
- **Two or more in one release, the Update summary** (spec #219, ticket #221): when one scheduler
  step handles two or more new entries, each Member gets **one** push instead of one per entry:
  title «Приложение обновилось», body «Сразу несколько новинок. Нажмите, чтобы посмотреть все.»; a
  tap opens «Что нового» (`/whats-new`), where every entry of the release is listed. Its text is a
  constant on the server (`Announcements.UPDATE_SUMMARY`), sent as an `announcement` payload, with
  the same TTL, no quiet hours and no retry. A release with exactly one new entry sends that entry's
  own push. Every entry still counts as sent, so none goes out later on its own.
- **Once per installation**: the server records each `id` it has handled (`announcement_sent`,
  V19), so a restart, a second step, or a rollback followed by a redeploy does not send it again.
  Editing or deleting an entry that was already sent changes nothing; giving it a new `id` sends it
  again as a new Announcement.
- **The catalog is a history of releases**: every Member sees all of it in «Что нового»
  (`/whats-new`, the Announcement list: each handled entry still in the catalog, by the day it
  arrived). So old entries are not rewritten or deleted; what changed since is told by a new
  Announcement. An entry removed from the catalog disappears from the list.
- **A broken link**: when `announcementRoutes.test.ts` reports that an entry's `url` no longer
  names a screen (the screen moved or went away), point the `url` at the current screen, or remove
  the `url` so the entry shows without a link. Leave its `id`, `title` and `body` as they are.
- **A new installation** sends none of the catalog: its first scheduler step ever records every
  entry as handled. Only entries added after that are sent.
- **Empty catalog first**: the release that introduced Announcements shipped an **empty** catalog,
  so that every phone had a service worker that reads the `announcement` payload before the first
  one was sent. A future new kind of push message follows the same rule: ship the worker that reads
  it one release before anything sends it.
- **A push that opens a new screen**: a push (an Announcement, the Update summary, any
  Notification) may open a screen that is new in its own release only once the fix of #232 went out
  in an **earlier** release. A tap opens the version the phone already has, so it is that version
  which has to know how to update itself at an address it doesn't have (frontend.md "Routing", "An
  unknown address"). Until then, leave the `url` out or point it at a screen the previous release
  had. No check guards this: `announcementRoutes.test.ts` knows only the new version's screens.
- **An exception, the month Reminder** (`monthReminder`, spec #151, ticket #163): its worker
  ships in the same release as the server that sends it. Nothing sends one until the morning of the
  next 1st (`REMINDER_MORNING_TIME`), so the phones have days to update their worker first. A phone
  whose worker is still the old one by then shows the generic «Семья» notification, which opens
  `/` instead of the month's review; nothing is lost but the one tap. So don't install that release
  on a 1st: a step on the 1st sends the month's Reminders at once, catching up the morning time.
- **A second exception, Idea Notifications** (`idea`, spec #189, ticket #196): their worker ships
  in the same release as the server that sends them, with the «Идеи» Announcement. Nothing sends
  one until a Member writes an Idea, a comment or a status in the new app, so the actor's own
  worker is already the new one; a recipient whose phone hasn't opened the app since shows the
  generic «Семья» notification for it, which opens `/` instead of the Idea; nothing is lost but the
  one tap. The Announcement itself is the old `announcement` kind. After this release the operator
  turns «Новые идеи» on for themselves on Settings «Уведомления» (with Notifications on, which it
  needs): it is off for everyone, so otherwise no one hears of new Ideas.
- **A third exception, the Reminder of a Course** (`courseReminder`, spec #330, ticket #339): its
  worker ships in the same release as the server that sends it. Nothing sends one until a Member has
  made a Course in the new app and the morning of its Lesson comes; a phone that hasn't opened the
  app since shows the generic «Семья» notification, which opens `/` instead of the Course.

## Password reset

No email is sent; the operator creates a one-time link:

```sh
docker compose run --rm app reset-password <member's email>
```

It starts the app without the web server (safe next to the running app), creates the reset, prints
`https://<DOMAIN>/reset-password/<token>` with its expiry and exits 0. Unknown email: a message on
stderr, exit 1. Wrong arguments: usage, exit 2. The link works once, for `PASSWORD_RESET_TTL`;
creating a new one invalidates the Member's older unused links. Completing it sets the new password
and logs the Member out on every device, then logs them in on the current one.

## Push keys (VAPID)

Push messages (Notifications, Reminders and Announcements) are signed with the installation's
VAPID key pair. The app does not start without `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY` and a
`mailto:` `VAPID_SUBJECT` (the message names the missing one), and Compose refuses to start without
them in `.env`. Generate the pair once, before the first deploy that needs it, with the image
itself:

```sh
docker run --rm --pull always ghcr.io/aborgatin/family_app:latest generate-vapid-keys
```

It prints `VAPID_PUBLIC_KEY=…` and `VAPID_PRIVATE_KEY=…` (P-256, base64url) and exits 0; it starts
nothing and needs no database or `.env`, so it is run with `docker run`, not `docker compose`
(Compose would refuse the `.env` without the keys). `--pull always` matters: without it Docker runs
whatever `latest` the server cached last, which may predate the command and start the whole app
instead. Paste the two lines into `.env` and set `VAPID_SUBJECT=mailto:<your email>`. Keep the pair:
browsers subscribe with the public key, so a new pair silently stops every existing subscription
until each device subscribes again. The private key is a secret, like `POSTGRES_PASSWORD`. Local
runs and the image tests use the fixed, non-secret pair in `scripts/lib/dev-secrets.env`, never in
production.

## Document files

Documents on Medical cards are files (PDFs, photos), a Recipe can have a cover (a small photo,
ADR-0016), and a saved Link the small picture of its page and the pictures of its post. Their
contents live in a Cloudflare R2 bucket of their own, not in PostgreSQL and not in a backup bucket;
the database keeps each file's metadata and object key (ADR-0010). Documents are under `documents/`,
covers under `recipe-covers/`, Links' pictures under `link-pictures/`, posts' under
`post-pictures/`: one bucket, one key, one backup, nothing to set up for the last three. The app
encrypts every file before uploading it (AES-256-GCM with `DOCUMENTS_ENCRYPTION_KEY`), so the bucket
only ever holds ciphertext.

Set up once, before the first deploy that needs it, in the Cloudflare dashboard:

1. **R2 → Create bucket**: a name such as `family-documents`, location hint Europe (or a
   jurisdiction of EU), Standard storage class. No public access, no custom domain: only the app
   reads it.
2. **R2 → Manage API tokens → Create API token**: permission **Object Read & Write**, applied to
   that bucket only, no expiry (or note the date). Copy the **Access Key ID** and **Secret Access
   Key** (shown once) and the **S3 endpoint** `https://<account id>.r2.cloudflarestorage.com` (the
   account's, without the bucket name; for an EU-jurisdiction bucket,
   `https://<account id>.eu.r2.cloudflarestorage.com`).
3. In `.env`: `DOCUMENTS_S3_ENDPOINT`, `DOCUMENTS_S3_BUCKET`, `DOCUMENTS_S3_ACCESS_KEY_ID`,
   `DOCUMENTS_S3_SECRET_ACCESS_KEY`, and `DOCUMENTS_ENCRYPTION_KEY` from `openssl rand -base64 32`.

The app does not start with one of them blank (the message names it), and Compose refuses an `.env`
without them. The app logs `Files are stored in the bucket <name> at <endpoint>` at
startup. `DOCUMENTS_FOLDER` is for local runs only: it would make the app keep the files in a folder
inside the container, lost on the next deploy. The compose file never passes it to the app, so a
`DOCUMENTS_FOLDER` line in `.env` has no effect; do not add it to the compose file
(`scripts/deploy-stack-test.sh` checks the app logs the bucket). The app reaches the bucket only
when a file is uploaded, opened or deleted: a wrong token or endpoint shows as a failed upload
(`500`, the app's log has the S3 error), not at startup, so upload one file after setting it up.

**The files are mirrored nightly to B2** (ADR-0014, [Backups](#backups)): a B2 bucket of their own
holds the same objects, byte for byte, and keeps a deleted or overwritten one for 30 days. A
restored database points at the files still in the bucket; a Document whose object is gone is shown
as unavailable, and a Recipe whose cover is gone with the default picture, until it is restored
([Restore](#restore)).

**Keep `DOCUMENTS_ENCRYPTION_KEY` in the password manager next to `BACKUP_PASSPHRASE`.** Losing it
loses every file: the objects, in R2 and in the B2 copy alike, cannot be decrypted. Never change
it on a running installation: files stored with the old key would no longer open. The API token can
be rolled at any time (a new token, `.env`, `docker compose up -d`).

## Videos of Links

A Link can keep a video's file (ADR-0015). Videos live in an R2 bucket of their own, encrypted by
the app in chunks with `VIDEOS_ENCRYPTION_KEY`. **The bucket, its token and the key must be there
before the first deploy that has them**: Compose refuses an `.env` without them, and the app doesn't
start with one blank.

1. **R2 → Create bucket**, as for [Document files](#document-files): e.g. `family-videos`, Europe,
   Standard storage class, no public access. Leave its default lifecycle rule, which aborts
   multipart uploads left unfinished after 7 days: the app aborts its own, but for those it was
   stopped in.
2. **R2 → Manage API tokens → Create API token**: **Object Read & Write**, for that bucket only.
3. In `.env`: `VIDEOS_S3_ENDPOINT`, `VIDEOS_S3_BUCKET`, `VIDEOS_S3_ACCESS_KEY_ID`,
   `VIDEOS_S3_SECRET_ACCESS_KEY`, and `VIDEOS_ENCRYPTION_KEY` from a new `openssl rand -base64 32`
   (never the Documents' key).
4. **Save `VIDEOS_ENCRYPTION_KEY` in the password manager**, next to `DOCUMENTS_ENCRYPTION_KEY`.
   Losing it loses every video; never change it on a running installation.
5. After the deploy the log says `Videos are stored in the bucket <name> at <endpoint>`. Upload a
   short video in the app and play it: a wrong token shows only then.

**Videos are not backed up**: the nightly mirror copies the Documents bucket only. With the bucket
gone, the Links stay and say «Видео недоступно». `VIDEOS_MAX_SIZE` is the largest file taken; the
bucket has no limit of its own, so watch its size (R2 bills over 10 GB). As `DOCUMENTS_FOLDER`,
`VIDEOS_FOLDER` is for local runs only and never goes into the compose file.

## The downloader

Optional (#268): a service that gets the videos of saved Links with yt-dlp and uploads them to the
app, which keeps them as [Videos of Links](#videos-of-links). Without it the app says nothing of
downloads. What it does and must not do: [`backend.md`](backend.md) `links`, "The program".

**Turn it on**, in the server's `deploy/` directory:

1. Once, after CI has published it first: make the package `family_app-downloader` public on GHCR,
   as the app's (a new package is private), or `docker login ghcr.io`.
2. In `.env`: `DOWNLOADER_SERVER_KEY` from `openssl rand -hex 32` (needs no copy: a new one works as
   well), and `COMPOSE_PROFILES=downloader`.
3. `docker compose up -d`: starts it, and the app again with the key. Later deploys pull and restart
   it with the app.

Links saved from then on are tried by themselves; older ones have «Скачать» in «⋯».

- **Log**: `docker compose logs -f downloader`. A line when a job is taken and one when it ends, by
  the job's id: `kept`, `LONG`, `TOO_LARGE`, `NOT_VIDEO`, or `FAILED` with the site and the
  reason in our words, or `NO_CONNECTION`, tried again later by itself; what the site said,
  addresses, titles and the key are never in it. To read what a site says of an address:
  `docker compose exec downloader python -m family_downloader.guarded --ignore-config --simulate --
  '<address>'`. `the app refuses the key`: the key in `.env` changed without `docker compose up -d`.
- **Update yt-dlp**, when a site that worked begins to fail (they change often):

  ```sh
  docker compose exec downloader update
  ```

  The next job uses it; nothing restarts, and no release of the app is needed. It stays in the
  volume until an image brings a newer one. To raise the image's own, change
  `downloader/requirements.txt`.
- **Turn it off**: blank `DOWNLOADER_SERVER_KEY` and remove `COMPOSE_PROFILES` in `.env`, then

  ```sh
  docker compose --profile downloader rm -sf downloader && docker compose up -d
  ```

  Videos already kept stay. Do the same before rolling back to a version from before #268, which has
  no such image.

It has at most 768 MB of memory, one CPU and 128 processes, and gives way to the app when both want
the CPU. A job needs up to three times `VIDEOS_MAX_SIZE` of disk, freed when it ends. **What a site
refuses stays a Link**: YouTube refuses servers often, and nothing here gets around that.

## The home downloader

Optional (#269), beside [the one on the server](#the-downloader), which must be on: the same program
on a Mac at home, started at login. It gets the videos sites refuse the server, and brings the app
the pages of posts it is refused (#317), whenever the Mac is awake; until then the Link says «Видео
скачается позже» or «Пост сохранится позже», until nobody has taken the job for seven days. It asks
the app for jobs, so nothing is opened on the Mac or the router. It never keeps the Mac awake, and
has no window and no Dock icon.

**Set it up:**

1. On the server, in `.env`: `DOWNLOADER_HOME_KEY` from `openssl rand -hex 32`, another one than
   `DOWNLOADER_SERVER_KEY`; then `docker compose up -d`.
2. On the Mac: `brew install python ffmpeg` (Python 3.11 or newer; macOS brings an older one).
3. In a checkout of this repository, as yourself, without `sudo`:

   ```sh
   downloader/home.sh install https://<DOMAIN>
   ```

   It asks for the key, which isn't shown. macOS may say that a background item was added. The
   program is copied, so the checkout may change; only these commands need it.
4. **Check it**, after a minute:

   ```sh
   downloader/home.sh status
   ```

   says `state: running`, `The app answers, and takes the key` and `Page jobs: The app answers, and
   takes the key`. Then save a Link to a video the server is refused: its job and `kept` appear
   here.

- **Log**: the end of it is in `status`, all of it in
  `~/Library/Application Support/io.github.aborgatin.family-downloader/log`; its lines are
  [the server's](#the-downloader), and for a post `Page job …: kept`, `nothing to keep there`, `not
  to be had` or `later again`, with the reason in our words. `the app refuses the key`: run
  `install` again with the key of the server's `.env`.
- **Update yt-dlp**, when sites begin to fail: `downloader/home.sh update`; the next job uses it.
- **Update the program**, after a release that changes `downloader/`; nothing does it by itself.
  First the server, then on the Mac, in the checkout:

  ```sh
  git pull
  downloader/home.sh install https://<DOMAIN>
  ```

  with an empty key for the one there is. **Check it** as above. A program from before #317 goes on
  with videos, and its log has no line that begins with `Page jobs:`: posts then wait their seven
  days and fail. `No page job taken: the app answered 404` is the other way round, a server from
  before #317. To see a post come through, find a Link that says «Пост сохранится позже»: within a
  minute of `install`, `status` has its `Page job …` lines. `install` again also after Homebrew has
  moved to another Python and `status` shows that it doesn't run.
- **Stop it** until the next login: `downloader/home.sh stop`, and `start`.
- **Remove it**: `downloader/home.sh uninstall` stops it and removes the program, the key, the log
  and its launchd item. Then blank `DOWNLOADER_HOME_KEY` on the server and `docker compose up -d`:
  what still waited has failed, and the server's refusals are final again. Python and ffmpeg stay.
- **A lost Mac, or a new key**: change `DOWNLOADER_HOME_KEY`, `docker compose up -d`, `install`
  again; the server's downloader keeps its own.

All it has is that folder, which only you can open, and
`~/Library/LaunchAgents/io.github.aborgatin.family-downloader.plist`, without the key. The files of
a job are deleted when it ends, and after a crash at the next start. There is no container around it
here; what it keeps to instead: [`backend.md`](backend.md) `links`, "The program".

## The trial of articles

«Сохранить текст» on a Link (spec #305, #319) is a trial, off until the operator turns it on:
whether articles come out well enough differs from site to site. Links to Instagram, Threads,
Telegram's channels (`t.me`) and YouTube are never offered it.

- **On**: `ARTICLES_ENABLED=true` in `.env`, then `docker compose up -d`. A phone learns of it the
  next time a Link is opened with a connection.
- **Off**: `ARTICLES_ENABLED=false` (or no line), the same command. Nothing offers it any more and
  the server refuses it; articles kept already stay, to read, to search and to delete. One still to
  be read then ends as «Не получилось скачать».
- No other setting: the pages are read as those of posts are, a refused one by
  [the home downloader](#the-home-downloader) too, and the pictures are in the Documents bucket.

## Backups

`deploy/backup.sh` (shared code in `deploy/backup-common.sh`):

1. `pg_dump --format=custom` inside the running `postgres` container.
2. For each target in `BACKUP_REMOTES`, in order: upload the dump as
   `family-YYYYMMDDTHHMMSSZ.dump` (UTC), first as `.part`, then renamed, so a broken upload never
   looks like a dump; then delete dumps there older than `BACKUP_RETENTION_DAYS` (by the date in
   the name; other files are left alone).

Uploads go through rclone (`rclone/rclone`, pinned in `backup-common.sh`) in a container, so
nothing is installed on the host; its remotes and keys are in `deploy/rclone.conf` (copy
`rclone.conf.example`). Every target is wrapped in rclone's crypt backend with `BACKUP_PASSPHRASE`:
dumps are encrypted and authenticated on the server, stored as `<name>.bin`, and only the names stay
readable. Without the passphrase no dump can be restored, so keep it, with `.env` and
`rclone.conf`, in a password manager. By hand: `rclone copy` through a `crypt` remote with
`filename_encryption = off` and the same passphrase.

3. The Documents step: `rclone sync` from `BACKUP_DOCUMENTS_SOURCE` (the R2 bucket of
   [Document files](#document-files), read with an Object Read token) to `BACKUP_DOCUMENTS_TARGET`
   (a B2 bucket of its own). Objects are copied as they are, same keys and bytes: the app encrypted
   them already, so there is no crypt layer here. It covers the whole
   bucket, Recipes' covers and Links' pictures too. A run with no new files transfers nothing. An
   object gone from R2 is deleted in the target, which B2 (`hard_delete = false`, its default) turns
   into *hiding* it; an overwritten one keeps its old version. The bucket's lifecycle rule deletes
   hidden versions 30 days after hiding, and the B2 key has no `deleteFiles`, so nothing else can
   erase them (ADR-0014).

A failing target doesn't stop the others, and the database and Documents steps don't stop each
other. Any failure exits non-zero and logs `backup failed` on stderr: `backup failed: <remote>` for
each database target that failed, `backup failed: database` when the dump itself failed, and
`backup failed: documents` when the Documents step did.

Nightly run: a host cron entry at `BACKUP_TIME`. Cron uses the host's time zone, so set the host to
`TZ` first (`timedatectl set-timezone Europe/Berlin`), then install the entry:

```sh
(crontab -l 2>/dev/null; deploy/backup.sh --cron-entry) | crontab -
```

The entry appends output to `deploy/backup.log`. The database and the Document files are backed up;
`.env` and `rclone.conf` are not: keep a copy of them in the password manager. Caddy certificates
are re-issued if lost.

## Restore

`deploy/restore.sh`:

```sh
deploy/restore.sh --list                  # "<remote> <dump>" on every target, oldest first
deploy/restore.sh --scratch <db> <dump>   # restore into a new database <db>; live data untouched
deploy/restore.sh <dump>                  # replace the live database (asks for confirmation)
deploy/restore.sh --documents [--at <time>] [<document id>]   # Document files back into R2
```

`<dump>` is a local file or a dump name from `--list`, downloaded and decrypted first: from the
first target in `BACKUP_REMOTES` that has it, or from the one given with `--from <remote>` before
the other arguments (`deploy/restore.sh --from r2:family-backups --scratch restore_check <dump>`).
Restores use `pg_restore --exit-on-error --single-transaction --no-owner`.

**Check a backup (restore drill):**

1. `deploy/restore.sh --list` and pick the newest dump.
2. `deploy/restore.sh --from <remote> --scratch restore_check <dump>`, once for each target (drop
   `restore_check` in between), so both copies are known to work.
3. Check the Members and Children are there, and the row counts match the live database (run the
   same query with `-d "$POSTGRES_DB"`): `docker compose exec postgres sh -c 'psql -U
   "$POSTGRES_USER" -d restore_check -c "SELECT email FROM member" -c "SELECT name FROM child" -c
   "SELECT (SELECT count(*) FROM list) lists, (SELECT count(*) FROM item) items"'`. To test with
   today's data rather than last night's, run `deploy/backup.sh` by hand first.
4. Drop it: `docker compose exec postgres sh -c 'dropdb -U "$POSTGRES_USER" restore_check'`.
5. Documents: pick a Document with the query under **Restore Document files** below, restore its
   file with `deploy/restore.sh --documents <document id>` (an identical object is left as it is),
   and open that Document in the app. Then check the mirror holds as many objects as the bucket:
   `rclone size` of `BACKUP_DOCUMENTS_SOURCE` and of `BACKUP_DOCUMENTS_TARGET` (as in the
   `lsl` command below) show the same count.

**Restore Document files** from their B2 mirror (`BACKUP_DOCUMENTS_TARGET`) into the app's bucket.
It writes with the app's own token (`DOCUMENTS_S3_*` in `.env`), since the backup's token only
reads. Nothing in R2 is deleted, and the app keeps running.

- One file: `deploy/restore.sh --documents <document id>` copies the object
  `documents/<document id>` back. Find the id in the database:
  `docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT id,
  title, date, deleted, updated_at FROM document ORDER BY updated_at DESC LIMIT 20"'`.
- The whole bucket (a lost bucket or account): `deploy/restore.sh --documents` copies every object
  of the mirror back, Documents and Recipes' covers, overwriting one that differs. For a new bucket,
  set `DOCUMENTS_S3_*` to it first and `docker compose up -d`.
- Covers come back only with the whole bucket: there is no command for one cover, since a new photo
  replaces it. Devices that had a cover still show it meanwhile.
- As it was at a time: `--at <time>` (`"2026-12-20 03:00:00"` in UTC, or an age such as `3d`)
  reads the mirror as it was then, with the versions B2 has hidden since: a Document deleted in the
  app (gone from the B2 listing after the next run) or an object overwritten, for 30 days (the
  lifecycle rule). Pick a time after the file was uploaded and before the night it was deleted,
  e.g. for a Document deleted today that is older than two days:
  `deploy/restore.sh --documents --at 2d <document id>`. To see the hidden versions first, in the
  `deploy/` directory: `docker run --rm -v "$PWD/rclone.conf:/config/rclone/rclone.conf:ro"
  rclone/rclone:1.75.2 lsl --b2-versions <BACKUP_DOCUMENTS_TARGET>/documents` (old versions carry
  `-vYYYY-MM-DD-HHMMSS-sss` in their names).

A Document deleted in the app is also marked deleted in the database. After restoring its file,
bring the row back with `UPDATE document SET deleted = false WHERE id = '<document id>'` (its
Version goes up, so every device pulls it again); if its Illness event has another Document by
now, add `, illness_event_id = NULL`. Then open it in the app.

**Replace the live database** (data loss, server rebuild):

1. If the server is new, finish the [set-up checklist](#server-set-up-checklist) up to a running
   stack (`docker compose up -d`), with the same `.env` values as before.
2. `deploy/restore.sh <dump>`, then type the database name to confirm. It stops `app`, drops and
   recreates the database, restores the dump and starts `app`. Everything written after the dump is
   lost.
3. If it fails, the app stays stopped and the log says so: fix the cause and rerun, or
   `docker compose start app`.
4. Open the app. Devices whose sessions are in the dump stay logged in; others log in again.

## Server set-up checklist

1. Buy the domain and pick the app hostname.
2. Create the VPS (see [Server layout](#server-layout)): SSH key, firewall 22/80/443, unattended
   security upgrades, Docker Engine + Compose plugin. Set the host time zone to `TZ`.
3. DNS: A (and AAAA) record for the hostname → VPS IP.
4. GHCR: after the first image push, make the package public, or `docker login ghcr.io` with a
   read-only token on the server.
5. Copy `deploy/` to the server; create `.env` from `.env.example` with real values (strong
   `POSTGRES_PASSWORD`, `DOMAIN`, `ACME_EMAIL`, the VAPID pair from
   [Push keys](#push-keys-vapid) and `VAPID_SUBJECT`, and `DOCUMENTS_ENCRYPTION_KEY` from
   `openssl rand -base64 32`, saved in the password manager next to `BACKUP_PASSPHRASE`, and the
   `DOCUMENTS_S3_*` values of the R2 bucket of [Document files](#document-files), and the `VIDEOS_*`
   ones of [Videos of Links](#videos-of-links), with a key of their own in the password manager).
6. Documents mirror (ADR-0014); the backup in step 7 needs it, since every run copies them:
   - **B2 bucket**: in the same account (EU Central), a private bucket for Document files only, e.g.
     `family-documents-xxxx`. Lifecycle settings: *Keep prior versions for this number of days: 30*
     (the rule `{"fileNamePrefix": "", "daysFromHidingToDeleting": 30,
     "daysFromUploadingToHiding": null}`).
   - **B2 key without `deleteFiles`**: the web UI's "Read and Write" includes it, so create the key
     with the B2 CLI: `b2 key create --bucket family-documents-xxxx family-documents-backup
     listBuckets,listFiles,readFiles,writeFiles`.
   - **R2 token, read only**: R2 → Manage API tokens → Create API token, **Object Read only**,
     applied to the Documents bucket only.
   - The `[b2-documents]` and `[r2-documents]` sections of `rclone.conf.example` in `rclone.conf`,
     and `BACKUP_DOCUMENTS_SOURCE`, `BACKUP_DOCUMENTS_TARGET` in `.env`.
7. Backup targets: a Backblaze B2 bucket (EU Central) with an application key for that bucket only,
   and a Cloudflare R2 bucket with an API token for that bucket only. Fill `rclone.conf` from
   `rclone.conf.example` (`chmod 600`), set `BACKUP_REMOTES` and `BACKUP_PASSPHRASE`, run
   `deploy/backup.sh` once by hand, check `deploy/restore.sh --list` and that both Documents
   buckets hold the same number of objects (`rclone size`), then install the cron entry.
8. First deploy: `docker compose pull && docker compose up -d`; check HTTPS, register the first
   Member at `/setup`, install the app on each phone, send the Invite to the second Member.
9. Restore drill: restore last night's dump into a scratch database and one Document's file (see
   [Restore](#restore)).
10. GitHub: protect `main`, require the CI checks, allow Actions to write packages.
