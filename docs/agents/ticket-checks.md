# Ticket checks

Every ticket ends with these checks, on top of its own acceptance criteria. The implementer meets
them; the merger verifies them in the diff. A ticket body points here instead of copying them.

How to run things, so the worktree guard lets every call through:

- Run any build or test command through `scripts/with-toolchain.sh`, which finds JDK 21 and Node
  22: `../scripts/with-toolchain.sh ./gradlew test --tests '*ItemSyncTest'` from `backend/`,
  `../scripts/with-toolchain.sh npx vitest run src/features/lists` from `web/`.
- Create and edit files with Write/Edit, not with a script in Bash. Nobody watches a subagent's run,
  so a hook refuses its calls that ask for approval (`.claude/hooks/no-waiting-subagent.sh`): one
  job a Bash call, in plain syntax, and remove only what you made, by its literal path.
- Name every branch you create or push `ab-<kebab-case>`: a hook rejects pushes from other names.
- Of each doc, read the `## Contents` index, then only the parts for your area.
- Keep logs, screenshots and throwaway scripts in a folder of your own, `<scratchpad>/<your
  branch>/`: all agents of a session share the scratchpad, and a `gate.log` or `shots/` at its top
  is another's next.
- Run each git command as its own call, with literal arguments (a message, a path, a SHA), from the
  worktree root.

- **Test-first** with `/tdd`, through the public seam only (T1): every behaviour change has a test
  seen failing first (T2). A test that passed on its first run is mutation-checked: break the code
  it covers, see it fail, restore.
- **Every new or changed web test file passes `scripts/repeat-test.sh <file>`** (10 runs): a race
  shows up here, not at the merger. It ends with the names of the failed tests and the file that
  keeps their output.
- **Measure what your tests cost.** CI runs a test about 3 times slower than this Mac, at
  worst 6, against the same limits (Vitest 5 s a test, `LockWaits` 10 s), so a slow test here is a
  red `main` later.
  1. Time every test file you add or change, before and after (a new one from zero), run by itself:
     - web: `npx vitest run <file> --reporter=verbose`, which prints each slow test's time;
     - backend: `./gradlew test --rerun --tests '*<Class>'`, then `scripts/slowest-tests.sh`. CI
       lists its slowest ones on the run's summary page.
  2. Find the reason when one test takes over **0.5 s (web) or 2 s (backend)**, or your files
     together grew by over **3 s (web) or 10 s (backend)**. A CPU profile or the timestamps in the
     XML's log show it; the usual ones, each with its cure:
     - a real wait: move `TestClock` (backend) or `fakeTime()` and `pass(ms)` (web) on. It stays
       real only where a real limit is what is tested (`links.previews.time-limit`);
     - another Spring context: every new set of `properties` or `@Import`s starts the app once more
       (about 1 s), and only 8 are kept. Reuse the set of a neighbouring class;
     - a restart of the app (about 0.7 s, plus the login): only for what a start does;
     - the same preparation again: work out what doesn't change once, outside the loop; copy a
       prepared database (`PostgresTestcontainer.copyOf`);
     - thousands of `expect`s in a loop: one `expect` over an object with all the values;
     - app code that slows down with the square of its input: fix the app, the test is right.
  3. Make it faster before the merge, with the same cases and conditions, and see it fail on broken
     code again. A longer limit or fewer cases is the last resort, with the reason in the PR.
  4. Write one line in the PR's description: `Tests: +<n>, +<seconds> s on a Mac`, and for each one
     still over a threshold, why.
- **One full check per ticket, the last one.** A ticket that goes to an integration branch gets it
  in the merge gate: its implementer, after merging the integration tip, has
  `scripts/quick-check.sh` green and the tests of what the diff touches: the web feature folders and
  shared pieces (`npx vitest run <folder> …`), the backend packages, and with backend code the rules
  of the whole backend (`--tests` for `*ModularityTest`, `*ModulePublicApiTest`, `*ClockTest`,
  `*ObjectMapperTest`, `*WebOnlyBeansTest`, `*GlossaryNamesTest`, `*RussianCopyTest`). Work with no
  merge gate after it (`/implement`) ends with `scripts/check.sh --changed` green on the branch
  after merging `origin/main` (it skips the web, backend or update-flow steps when the branch
  touches nothing they read, as CI does). Heavy steps wait their turn in a line of this computer's
  checks ("waiting for its turn", with how many are ahead): it isn't stuck.
- **Long commands run in the background from the start**: `scripts/check.sh` and
  `scripts/merge-gate.sh`, with the Bash tool's `run_in_background` and the output sent to a file
  outside the worktree, in your own folder (`scripts/check.sh --changed >"<file>" 2>&1`). Then end
  your turn: the notification that the command ended resumes you, and you read the file. One run at
  a time.
- **Time limits.** Usual times, measured on this Mac: `scripts/quick-check.sh` 30 s,
  `scripts/update-flow-test.sh` 30 s, `scripts/backup-restore-test.sh` 1.5 min, `scripts/check.sh
  --stack` (everything) about 10 min after its turn, plus however long it waits in the queue (17.5
  min in all with an 8-minute wait). `check.sh` stops itself at `CHECK_TIME_LIMIT` (20 min from its
  turn). Run a test script by hand through `scripts/with-time-limit.sh` with about three times its
  usual time (`scripts/with-time-limit.sh 5m scripts/backup-restore-test.sh <tag>`): it stops the
  command and all it started. A run stopped at its limit hangs or is short of memory: read what it
  printed last before running it again. Wait for a PR's CI (7 to 12 min on 2026-12-26) with
  `scripts/with-time-limit.sh 30m gh pr checks <n> --watch` (macOS has no `timeout`), in the
  background too.
- **A CI job that failed on the network** (a download, a 429, a lost runner) is run again alone:
  `gh run rerun <run id> --failed`. A push starts every job over, so hold other commits until it is
  green, and tell the user first when one can't wait.
- **The implementer's report names the shared pieces** (hooks, components, helpers) whose behaviour
  the ticket changed, each with the screens that use it; each has tests of its own (T4).
- **Every new server error code has a client message** (I3; the guard in `check.sh` enforces it).
- **Docs in the same PR**: the parts of `docs/architecture/*.md` and `docs/design.md` that
  describe what the ticket built. `scripts/quick-check.sh --fix` wraps their lines.
- **Public contracts by exact match**: a test of public metadata (an OAuth or `/.well-known`
  document) or of response headers compares the whole value: every key, every header and how many
  times it is sent.
- **Screenshots of the routes the ticket adds or changes**, including their empty and error states:
  `scripts/screenshot.sh --out <dir> --changed --only <route,route,…>`, at all four variants.
  `--changed` adds every route whose steps the branch touched, also through a shared helper;
  `--only` names those whose screen changed while their steps didn't. Add a route to
  `scripts/screenshot/screens.mjs` for each new screen or state. Shoot only those routes: a full run
  (every route) takes tens of minutes, while a few routes take a minute or two. Look at the phone
  width yourself before reporting: `<dir>/sheets/` has up to 8 screens in one image. Steps use real
  Playwright clicks, taps and keys (`scripts/check-screens.sh`; its header lists the faked
  interactions it rejects): a step that works only with a faked interaction is a bug in the screen,
  to fix in the ticket or report.
