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

Each implementer is briefed by [`IMPLEMENTER.md`](IMPLEMENTER.md) and each merger by [`MERGER.md`](MERGER.md), both beside this file. A spawn prompt says "Read <the brief's absolute path> and follow it", then only what is particular: the ticket, the spec, the branches, the decisions made since the ticket was written. Shared values are the implementer's to pick.

## Usage budget

A run spans hours, so it is **budgeted**:

- At the start, run `caffeinate -ims -t 43200` in the background so the laptop stays awake while you wait.
- `usage.sh` (next to this file) prints the 5-hour usage % and reset time, from a 5-minute cache (`stale` when the endpoint is rate-limited: use that reading). Check it before every agent spawn. Run `watch-usage.sh 85` in the background; it refreshes the cache every 5 minutes and exits once usage reaches 85%.
- At 85%: spawn nothing new, let running agents finish and merge, post a resume note on the draft PR (merged, in progress, next), then wait in the background until the reset time and resume. Continue stopped agents with SendMessage rather than spawning fresh ones.

## Stall watcher

An agent whose call hangs says nothing, so run `watch-stalls.py` (next to this file) in the background from the first spawn on. It ends once a subagent's tool call has had no result for 6 minutes, naming the agent and the command. Then:

1. Read the command. If it is a long one that is still getting somewhere (a build, a test run), leave it and wait with a higher limit (`watch-stalls.py 15`).
2. Otherwise stop the agent with TaskStop, then resume it with SendMessage: which call hung, and what to do instead.
3. Start the watcher again.

## Steps

1. Read the spec and tickets to understand the task graph.

   For an **Idea-born spec** (`docs/agents/agentic-workflow.md` "Work from an Idea"), when work on the spec's tickets starts (a repeat changes nothing), set its Idea «В работе» as that section's table says. Every commit, PR and comment of the run follows its **privacy rule**.

2. (optional) Use an **exploration subagent** to conduct any exploration required by the tickets - relevant codebase files or external documentation. Ensure the exploration subagent can save files - it should save its markdown notes in a directory outside the repo, accessible by all future subagents. This lets **implementer subagents** focus on implementation rather than exploration.

3. Create the integration branch on the remote straight from `origin/main`, without a local branch or checkout: `git push origin origin/main:refs/heads/<integration>`. It fails if the name is already taken on the remote; pick another name rather than reuse it. A branch checked out in one worktree can't be checked out in another, and every merger needs it. If the issue tracker closes work through PRs, or the user asks for one, open a draft PR after the first merge in step 5 (a branch with no commits ahead of main can't open one), marked as closing the spec and tickets.

4. Use a fresh **implementer subagent** for each ticket, each in its own worktree on its own branch. Keep a **spawn ledger**: the agent id of every subagent you start in a worktree, as you start it. Before starting two frontier tickets together, compare the new pieces their tickets name (as `to-tickets` step 3c lists them): when both name the same one, start one now and the other after it merges.

5. Once an **implementer subagent** completes, merge its work to the integration branch with a fresh **merger subagent**, passing on the implementer's report.

   Before you spawn it, `git fetch origin` and see whether `main` got migrations: `git diff --name-only origin/<integration>...origin/main -- backend/src/main/resources/db/migration`. If it prints any, say in the prompt that `main` has to come in.

   After each merge, wait in the background for the draft PR's CI (`docs/agents/ticket-checks.md` "Time limits" has the command). When it is red, start no other merge until you know why: read the failed job's log, and have a flaky or broken test fixed in the next merge. A run cancelled by a newer push doesn't count; wait for the newer one.

6. If this changes the **frontier** of available tickets, kick off more **implementer subagents** to work on the new tickets. This allows for maximum concurrency. A ticket's blocker counts as done once it is merged into the integration branch, closed or not (`to-tickets` step 3).

   A **gated ticket** (the spec or ticket asks for a production check before the rest goes on) gets its own release once merged: open a PR to `main` from a branch holding only it and its blockers (the integration branch while nothing else is merged), ending with a **QA checklist** for the human (what to check in production, the logs to read: `docs/architecture/deployment.md` § Production QA). The ticket stays open for that QA; the tickets it blocks go on. Once the human merges the PR, a merger subagent brings `main` into the integration branch, so later work and the final PR build on what production runs. Findings from the QA become new tickets, blocked only by the tickets whose code they change.

7. **Whole-branch review**: after every 3–4 merges, and once all tickets are complete, call the Skill tool with `code-review` on the integration branch against `origin/main`. Per-ticket reviews see one diff; this one sees duplication across tickets. Fix all issues raised in a single fresh **implementer subagent** on its own `ab-…` branch, the findings in place of a ticket; a **merger subagent** then merges it exactly as step 5 merges a ticket. Review fixes are new code, so they get the merger's checks too.

8. If the spec has screens, run the app from the integration branch with `scripts/dev.sh --preview` (in the background; it prints the URLs once both servers answer, its header lists the flags for a first-run look and for a branch with new migrations) and screenshot every screen the spec touches, including empty and error states, into one artifact for the user, made with `scripts/screenshot.sh --out <dir> --gallery`. Show it and wait for their go-ahead: tests check roles and labels, never how a screen looks or reads. This is the run's one stop for the user, whatever the feature: a gesture is built, merged and reviewed to the end before anyone holds a phone.

   Leave the preview running, and with the screenshots give the user what they need to try it: the network URL, the commit in the corner of the screen, how to log in, and up to five things to try, first those no test here can judge (a gesture, the keyboard, a video, anything only iOS does).

   **Their feedback** is new code. Fix it in small commits and restart the preview at each one they should try, naming its commit; the preview they hold never changes under them. Once they are happy, everything since the last whole-branch review gets one review pass before step 9: `code-review` on that range, then its fixes, mutation checks of the new tests and the merge gate by a **merger subagent**, as in step 5.

9. If a draft PR exists, mark it ready for review. Otherwise, resolve each ticket the way the issue tracker closes work, and report the integration branch.

10. Clean up the worktrees and branches named in the spawn ledger, one id at a time: `.claude/worktrees/` holds every session's agent worktrees, past and running. A locked worktree is yours only when its lock names this session's pid; leave every other worktree and branch, and list them in your report. Then stop the background `caffeinate` and both watchers.
