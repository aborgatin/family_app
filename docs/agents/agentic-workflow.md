# Agentic workflow

How a piece of work goes from an idea to merged code in this repo. Each step is a skill in
[`.claude/skills/`](../../.claude/skills/), typed as `/<name>` in Claude Code. Skills marked
**user-only** can't be started by the agent itself; the human types them.

```
grill → spec → decision docs PR → triage → tickets → implement → visual check → merge → manual QA → retro
```

## 0. Setting up a new laptop

Everything the workflow needs is in the repo, except accounts and tools:

1. Clone the repo. The skills in `.claude/skills/` load automatically in any Claude Code session
   opened inside it. `/setup-matt-pocock-skills` has already been run: its output is
   `docs/agents/` and the "Agent skills" section of `CLAUDE.md`. Don't run it again.
2. Install and log in: Claude Code (claude.ai account), `gh` 2.94 or newer (`gh auth login`;
   native sub-issues and blocking need it), Docker, Java 21, Node 22 (Homebrew `node@22` is
   keg-only; `scripts/check.sh` finds it).
3. Connect the app's own MCP server, so the skills can read an Idea and keep its status: type
   `! claude mcp add --transport http --scope user family-app https://<DOMAIN>/mcp` in Claude Code,
   start a new session, then log in with `/mcp`. The repo is public: the domain stays in your own
   settings.
4. Run `scripts/check.sh` once. It builds and tests backend and web; when it is green the laptop
   is ready. Local development: [`docs/architecture/`](../architecture/).
5. Personal copies of these skills in `~/.claude/skills/` take precedence over the repo's. Keep
   none there, or edits made in the repo won't take effect on that laptop. The plugin
   `mattpocock-skills` has skills of the same names without what this repo added, so
   `.claude/settings.json` turns it off here, even when your own settings turn it on. To use one of
   its other skills in this repo, copy it into `.claude/skills/`.

## 1. Grill: `/grill-with-docs` (user-only)

Paste a brief, or give the issue it was filed as (a brief written in a claude.ai chat is filed as an
issue titled `Brief: …`): what and why, what is already decided, what is still open. The agent reads
`GLOSSARY.md`, `docs/PLAN.md`, `docs/adr/`, `CODING_STANDARDS.md` and the relevant
`docs/architecture/` file, plus any mock-up linked in the brief, then asks questions in rounds, each
with a recommended answer ("yes" accepts it).

- It looks up facts (code, docs, mock-ups) itself and only asks for decisions.
- It challenges terms against `GLOSSARY.md` and updates the glossary as soon as a term is
  settled. The glossary holds domain terms only, never UI mechanics or implementation.
- It offers an ADR only for a decision that is hard to reverse, surprising, and a real trade-off.
- For each list or section a screen gains, it settles what shows with no rows, with 30 rows, once
  opened in full (and how that closes again), and right after a row is ticked or deleted.
- It sketches each new or changed row and field in text at phone width, with a long text and empty;
  the accepted sketches go into the spec's "UI and Copy".
- It settles the **Announcement**: the push text telling every Member what is new (or none, for
  work no Member sees), so its wording is the human's, never an agent's guess.
- It ends with a summary of everything decided and waits for "yes" before writing anything.

`/grill-me` is the same interview without the docs.

`/grill-with-docs idea <link>` or `/grill-with-docs idea` starts from an Idea in the app instead
of a brief: see [Work from an Idea](#work-from-an-idea).

## 2. Spec: `/to-spec` (user-only)

Turns the grilled conversation into one GitHub issue, titled `Spec #N: <name> (<milestone>)`,
labelled `needs-triage`. Format (see spec #5 and #35): Problem Statement, Solution, User Stories,
Implementation Decisions, UI and Copy, Announcement, Testing Decisions, Out of Scope, Ticket
sketch. Every decision from
the grill must appear in it.

When the grill started from a brief issue, the spec names it in its first line ("Grilled from the
brief #N"), and `/to-spec` then closes the brief: a comment "→ Spec #M (#<spec issue>)", then
`gh issue close <brief> --reason completed`. The brief has done its job once the spec exists; the
spec, not the brief, is what tickets and merges close later.

## 3. Decision docs PR

Record a decision when it is made; describe code when it is built:

- **Now**, as a small docs-only PR merged before any ticket starts: new ADRs and their row in
  `docs/adr/README.md`, `GLOSSARY.md` changes, `docs/PLAN.md` changes. The spec links to them,
  and tickets running in parallel must all read the same settled decision from `main`.
- **Later, inside the tickets:** docs that describe code (`docs/architecture/*`, a design brief)
  and `CODING_STANDARDS.md` rules whose lint check needs the code to exist first.

Example: PR #34 (ADR-0008 and PLAN.md for spec #35).

## 4. Triage

The human reads the spec. If it's right, change its label from `needs-triage` to
`ready-for-agent` (`gh issue edit <n> --remove-label needs-triage --add-label ready-for-agent`).
`/triage` (user-only) runs the full triage state machine, mostly for incoming bugs and requests;
labels are in [`triage-labels.md`](triage-labels.md).

## 5. Tickets: `/to-tickets #<spec>` (user-only)

Breaks the spec into tracer-bullet tickets and publishes them as sub-issues of the spec with
native blocking links, labelled `ready-for-agent`.

- It proposes the breakdown first; the human approves it.
- Each ticket fits one fresh agent context, so the spec's own ticket sketch is often too coarse.
- Tickets that can run in parallel never add the same new piece (`to-tickets` step 3c).
- A blocking edge means "merged into the integration branch", so a **gated ticket** left open for
  its production QA blocks nothing.
- A lint rule that would fail on code not yet migrated goes in the last ticket, blocked by all
  the migrations.
- Each ticket points to the shared checks in [`ticket-checks.md`](ticket-checks.md) (tests,
  screenshots of its own routes, docs to update) and names its screenshot routes.
- One milestone = one integration branch and one PR (as #30), even with many tickets.
- The spec's Announcement entry goes to the ticket that adds the screen it opens, so it ships in
  the same release as its feature.

## 6. Implement: `/implement-spec #<spec>` (user-only)

Start it in a **new session**, on an up-to-date `main`. It runs the ticket graph:

- creates the integration branch, and a draft PR after the first merge that closes the spec and
  its tickets;
- gives each ticket on the frontier (all blockers merged) a fresh implementer agent in its own
  worktree, built test-first with `/tdd`, run in the background so tickets run in parallel; it
  runs the quick checks and its own area's tests, the full check is the merge gate's;
- merges each finished ticket through a merger agent, which checks the diff against the ticket's
  acceptance criteria and the spec's user stories in the files it touches, runs the Standards
  review, and ends with `scripts/merge-gate.sh`: one merge at a time, checked and pushed in one turn
  of the check queue;
- waits for the draft PR's CI after each merge, and looks into a red run before the next one;
- starts newly unblocked tickets as soon as their blockers merge;
- takes a **gated ticket** (a production check before the rest) to `main` in its own PR with a QA
  checklist for the human, then merges `main` back into the integration branch; the ticket stays
  open for the QA (#171, PR #181);
- every 3–4 merges and at the end, runs `/code-review` (standards from `CODING_STANDARDS.md` +
  spec match) on the whole branch and fixes every finding in one fresh agent.

**Usage budget** (from the M1 retro): a run takes hours and the claude.ai 5-hour usage limit
stops every running agent at once. The skill:

- runs `caffeinate` so the Mac doesn't sleep while unattended;
- checks usage with `.claude/skills/implement-spec/usage.sh` before every agent it starts (it
  reads the Claude Code OAuth token from the macOS Keychain; macOS only, never prints the token).
  The endpoint is rate-limited, so the reading is cached for 5 minutes in
  `~/.cache/family-app/usage` and the watcher is what refreshes it;
- runs `watch-usage.sh 85` in the background; at 85% it starts nothing new, lets running agents
  finish, posts a resume note on the draft PR, waits for the reset, then continues stopped
  agents with SendMessage.

**Hung agents** (from the #305 retro): a subagent's permission prompt is denied at once by a hook
(`.claude/hooks/no-waiting-subagent.sh`), and the skill runs `watch-stalls.py`, which ends when a
subagent's tool call has had no result for 6 minutes, so the agent is stopped and resumed.

For a single ticket outside a milestone: `/implement #<ticket>` (user-only), on a branch off
`main`.

## 7. Visual check

Tests check roles and labels, never how a screen looks. When the spec has screens,
`/implement-spec` serves a frozen build (`scripts/dev.sh --preview`) and puts screenshots of every
touched screen (including empty and error states; for UI work 390px touch and 1280px mouse, light
and dark) into one artifact, then waits for the human's go-ahead before marking the PR ready. With
them come the address for a phone and a short list of what to try; the fixes to the feedback get one
review pass of their own.

The run never stops earlier for a phone: a human who starts it and leaves comes back to a finished
branch. A gesture whose feel is in doubt is tried before the spec instead, as a rough draft the
grill offers (from the swipes' retro, #321).

## 8. Merge

The human reviews the PR (`/code-review` can be run again on it) and merges. Merging closes the
spec and its tickets.

## 9. Manual QA

Work only a person can do (real phones, accounts, money, the server) is a `ready-for-human`
ticket with a 🧑 in its title, e.g. #28 (acceptance on real phones); the checks on the server
are in [`deployment.md`](../architecture/deployment.md#production-qa). Findings become new issues;
M1's manual QA produced spec #35.

## 10. Retro: `/retro` (user-only)

After a milestone, run `/retro` on the implementation session. It suggests changes to the
agents' environment, most severe first: navigation pointers, automated checks (a mechanical rule
becomes a lint or CI check, not prose), coding standards, tool economy, information access. The
accepted ones become one tooling issue, implemented like any ticket. Example: #32 (migration
guard, `scripts/check.sh`, `scripts/db.sh`, the `CLAUDE.md` pointers); the usage budget in step 6
also came from the M1 retro.

## Work from an Idea

Members suggest changes as Ideas in the app (`/ideas`); an Idea and its Discussion stay there
(ADR-0013). The skills reach them through the app's MCP tools on an Assistant connection:
`list_ideas(status?)`, `get_idea(id)` (with the whole Discussion and the Issue link),
`comment_idea(id, text, ask_author?)`, `set_idea_status(id, status?, issue_url?, reason?)`.
The Idea's link is its app link, `<app origin>/ideas/<id>` («⋯» → «Скопировать ссылку» on the
Idea); the id is its last segment.

Each step keeps the Idea current:

| Step | Call | The Idea shows |
|---|---|---|
| `/grill-with-docs idea …` starts | `set_idea_status(id, status: "discussing")` | «Обсуждаем» |
| `/grill-with-docs` ends, or pauses for the author | `comment_idea(id, text)`: the conclusions so far | a comment in the Discussion |
| `/to-spec` publishes the spec | `set_idea_status(id, issue_url: <spec issue URL>)`, no status | «Issue #N», status unchanged |
| `/implement` or `/implement-spec`: work on the spec's tickets starts | `set_idea_status(id, status: "in_progress")` | «В работе» |
| the operator, after the release is deployed | «Готово» in the app, or `set_idea_status(id, status: "done")` | «Готово» |
| declining it, at any step | `set_idea_status(id, status: "declined", reason: …)`, the reason in Russian for the family | «Не будем» |

A call that sets what the Idea already has writes nothing, so a repeated step is safe.

**Idea-born spec**: a spec whose first line is `Grilled from an Idea in the app.` (no id, title or
link); its tickets are Idea-born too, through their parent spec. The skills after the grill tell
Idea-born work by this marker alone; when a skill can't tell (no parent spec, a spec it can't
read), it asks the user. The Idea's id lives only in the grill's conversation and in the Idea's
own Issue link; a later session finds the Idea by that link: `list_ideas()`, then `get_idea` on
each until its Issue link is the spec's issue.

### Privacy rule

When the work started from an Idea, everything written to the repository or GitHub (spec,
tickets, comments, GLOSSARY, ADRs, code, tests, commits, PRs) is in your own words: the change
the app needs, said as the developer would say it. No quotes from the Idea or its Discussion, no
names, no family details, no link or id leading back to the Idea; the Idea-born spec's first line
is its only trace. Every skill that writes there points here.

## Other skills

- `/code-review`: standards + spec review of a branch or PR, by itself.
- `diagnosing-bugs`: the loop for a hard bug or a slowdown: a command that goes red on it first,
  then the cause, then the fix with its regression test.
- `tdd`, `domain-modeling`, `grilling`, `codebase-design`, `writing-for-agents`: building blocks
  the steps above call; usable directly too.
- Editing a skill: change it in `.claude/skills/` in a PR, following `writing-for-agents`.

## Where things live

| What | Where |
|---|---|
| Skills | `.claude/skills/` (based on [mattpocock/skills](https://github.com/mattpocock/skills), MIT; see `.claude/skills/README.md`) |
| Tracker, labels, domain-doc conventions | `docs/agents/` |
| Vocabulary | `GLOSSARY.md` |
| Decisions | `docs/adr/` |
| Plan and milestones | `docs/PLAN.md` |
| What is built | `docs/architecture/` |
| Review rules | `CODING_STANDARDS.md` |
| All checks | `scripts/check.sh` |
