---
name: implement-spec
description: "Implement the result of /to-spec and /to-tickets in code."
disable-model-invocation: true
---

You have been provided a spec. This spec should have tickets associated with it, describing how to implement the spec.

The issue tracker should have been provided to you. If not, tell the user to run `/setup-matt-pocock-skills`.

The goal is the entire spec implemented on a single **integration branch**, with every ticket resolved the way the issue tracker closes work.

The tickets are not a list of steps. They are a **task graph** with blocking relationships between them. This means there is always a **frontier** of tickets which are ready to be grabbed.

Start every subagent with a fresh context window.

Communication to and from subagents should be sparse. Communicate primarily through **context pointers**: to the spec, tickets, research notes, and previous commits. Don't duplicate information already available via pointers.

**Implementer subagents** should be run in the background where possible for maximum concurrency.

A task notification other than an agent's final report gets tool calls or an empty turn from you, no text. One saying that an agent "is waiting on its own background work" is not its report: the agent runs a check in the background and resumes by itself, so wait for its next notification. Wait for a PR's CI in the background too, ending your turn.

Briefs carry pointers and constraints, not shared values (a migration version, a port, a file name). Each implementer picks those from the integration branch tip when it merges. Every implementer and merger brief says: "Read each doc's `## Contents` index, then only the sections for your area; of the spec, only the sections your ticket cites." and "Name every branch you create or push `ab-<kebab-case>`: a hook rejects pushes from other names."

## Usage budget

A run spans hours, so it is **budgeted**:

- At the start, run `caffeinate -ims -t 43200` in the background so the laptop stays awake while you wait.
- `usage.sh` (next to this file) prints the 5-hour usage % and reset time, from a 5-minute cache (`stale` when the endpoint is rate-limited: use that reading). Check it before every agent spawn. Run `watch-usage.sh 85` in the background; it refreshes the cache every 5 minutes and exits once usage reaches 85%.
- At 85%: spawn nothing new, let running agents finish and merge, post a resume note on the draft PR (merged, in progress, next), then wait in the background until the reset time and resume. Continue stopped agents with SendMessage rather than spawning fresh ones.

## Steps

1. Read the spec and tickets to understand the task graph.

   For an **Idea-born spec** (`docs/agents/agentic-workflow.md` "Work from an Idea"), when work on the spec's tickets starts (a repeat changes nothing), set its Idea «В работе» as that section's table says. Every commit, PR and comment of the run follows its **privacy rule**, and every subagent brief points to it.

2. (optional) Use an **exploration subagent** to conduct any exploration required by the tickets - relevant codebase files or external documentation. Ensure the exploration subagent can save files - it should save its markdown notes in a directory outside the repo, accessible by all future subagents. This lets **implementer subagents** focus on implementation rather than exploration.

3. Create the integration branch on the remote straight from `origin/main`, without a local branch or checkout: `git push origin origin/main:refs/heads/<integration>`. It fails if the name is already taken on the remote; pick another name rather than reuse it. A branch checked out in one worktree can't be checked out in another, and every merger needs it. Mergers work on a local branch from `origin/<integration>`, and only the merge gate (step 5) pushes it. If the issue tracker closes work through PRs, or the user asks for one, open a draft PR after the first merge in step 5 (a branch with no commits ahead of main can't open one), marked as closing the spec and tickets.

4. Use a fresh **implementer subagent** for each ticket, each in its own worktree on its own branch. Keep a **spawn ledger**: the agent id of every subagent you start in a worktree, as you start it. Before starting two frontier tickets together, compare the new pieces their tickets name (as `to-tickets` step 3c lists them): when both name the same one, start one now and the other after it merges. Each implementer subagent:
   - confirms its worktree is based on the integration branch before starting, and resets onto it if not;
   - calls the Skill tool with `tdd` to build the ticket;
   - merges the integration branch tip into its own branch before reporting done, with the implementer's checks of `docs/agents/ticket-checks.md` green on the result; the full `scripts/check.sh` is the merge gate's

5. Once an **implementer subagent** completes, merge its work to the integration branch with a **merger subagent**. Before merging, the merger checks the ticket's diff against that ticket's acceptance criteria, the shared checks in `docs/agents/ticket-checks.md`, the spec sections they cite, and every user story of the spec whose behaviour lives in the files the diff changes; it fixes or reports any gap. For every test the implementer reports as never seen failing, the merger mutation-checks it: break the code it covers, see the test fail, restore. The merger also runs the **Standards** axis of `code-review` on the ticket's diff (against the integration branch tip) and fixes every finding before merging: duplication of a shared helper, fixture or parser caught here costs one ticket, not a final-review sweep. A **flaky** test the merger meets (it fails, then passes on a rerun) is the merger's to fix, test-first: `scripts/repeat-test.sh <file>` (a web test file or a backend test class) red, fix the race, then the same command green.

   With the ticket merged into its local branch, every fix in and everything committed, the merger ends with the **merge gate**: `scripts/merge-gate.sh <integration>`, run as `docs/agents/ticket-checks.md` runs long commands. It merges, checks and pushes in one turn; while it runs, leave the worktree as it is. Its last line says what stopped it, its header what to do then. The ticket is done when every criterion is visibly met in the diff and the gate has pushed.

6. If this changes the **frontier** of available tickets, kick off more **implementer subagents** to work on the new tickets. This allows for maximum concurrency. A ticket's blocker counts as done once it is merged into the integration branch, closed or not (`to-tickets` step 3).

   A **gated ticket** (the spec or ticket asks for a production check before the rest goes on) gets its own release once merged: open a PR to `main` from a branch holding only it and its blockers (the integration branch while nothing else is merged), ending with a **QA checklist** for the human (what to check in production, the logs to read: `docs/architecture/deployment.md` § Production QA). The ticket stays open for that QA; the tickets it blocks go on. Once the human merges the PR, a merger subagent merges `origin/main` into the integration branch through the merge gate, so later work and the final PR build on what production runs. Findings from the QA become new tickets, blocked only by the tickets whose code they change.

7. **Whole-branch review**: after every 3–4 merges, and once all tickets are complete, call the Skill tool with `code-review` on the integration branch against `origin/main`. Per-ticket reviews see one diff; this one sees duplication across tickets. Fix all issues raised in a single fresh **implementer subagent** on its own `ab-…` branch, the only branch its brief lets it push; a **merger subagent** then merges it exactly as step 5 merges a ticket. Review fixes are new code, so they get the merger's checks too.

8. If the spec has screens, run the app from the integration branch with `scripts/dev.sh --preview` (in the background; it prints the URLs once both servers answer, its header lists the flags for a first-run look and for a branch with new migrations) and screenshot every screen the spec touches, including empty and error states, into one artifact for the user, made with `scripts/screenshot.sh --out <dir> --gallery`. Show it and wait for their go-ahead: tests check roles and labels, never how a screen looks or reads. This is the run's one stop for the user, whatever the feature: a gesture is built, merged and reviewed to the end before anyone holds a phone.

   Leave the preview running, and with the screenshots give the user what they need to try it: the network URL, the commit in the corner of the screen, how to log in, and up to five things to try, first those no test here can judge (a gesture, the keyboard, a video, anything only iOS does).

   **Their feedback** is new code. Fix it in small commits and restart the preview at each one they should try, naming its commit; the preview they hold never changes under them. Once they are happy, everything since the last whole-branch review gets one review pass before step 9: `code-review` on that range, then its fixes, mutation checks of the new tests and the merge gate by a **merger subagent**, as in step 5.

9. If a draft PR exists, mark it ready for review. Otherwise, resolve each ticket the way the issue tracker closes work, and report the integration branch.

10. Clean up the worktrees and branches named in the spawn ledger, one id at a time: `.claude/worktrees/` holds every session's agent worktrees, past and running. A locked worktree is yours only when its lock names this session's pid; leave every other worktree and branch, and list them in your report. Then stop the background `caffeinate` and usage watcher.
