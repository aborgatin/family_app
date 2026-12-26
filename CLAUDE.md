# Family App

Architecture and conventions live in `docs/architecture/` (`backend.md`, `backend-mcp.md` for Assistants, `frontend.md`, `sync.md`, `deployment.md`) and `docs/design.md`: before changing an area, read the file's `## Contents` index, then only the sections for your area (Read with `offset`/`limit`).

Run all checks with `scripts/check.sh` (flags in its header: `--keep-going`, `--changed`, `--image`, `--stack`) and the fast ones between TDD cycles with `scripts/quick-check.sh [--fix]`; run any single command with JDK 21 and Node 22 via `scripts/with-toolchain.sh <cmd…>`; start the app locally with `scripts/dev.sh [--fresh-db] [--allow-new-migrations] [--preview]` (the flags are in its header; `--preview` is the frozen build a person tries on a phone); query the local dev database with `scripts/db.sh "<sql>"`; screenshot the web app at phone and desktop width, light and dark, with `scripts/screenshot.sh --out <dir>`.

## Agent skills

Skills are in `.claude/skills/`; the grill → spec → tickets → implement → retro workflow is in `docs/agents/agentic-workflow.md`.

### Issue tracker

Issues live in GitHub Issues for `aborgatin/family_app` (via `gh`). See `docs/agents/issue-tracker.md`.

### Triage labels

Default canonical labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` at the repo root and ADRs in `docs/adr/`. See `docs/agents/domain.md`.
