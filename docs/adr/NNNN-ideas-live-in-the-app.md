# NNNN — Ideas live in the app; the public repository gets only the developer's own words

- **Status:** Accepted
- **Date:** 2026-12-20

The number is given when the PR with this decision merges (another ADR, #143, may take the next
one first).

## Context
Ideas «Идеи» (#183) let both Members suggest changes to the app and discuss them, also through
their Assistants. Development already runs on GitHub Issues and the agentic workflow
(`docs/agents/agentic-workflow.md`). But the repository is public, and an Idea's text and its
Discussion are written by the family for the family: they name children, health, habits.

Alternatives considered:
- **Ideas as GitHub issues** (one place, the workflow reads them as is): every word a Member
  writes would be published, and Members would have to think about that before writing.
- **A private repository or a private tracker**: a second tracker beside the public one, and
  Members without a GitHub account still need a way in.
- **Ideas in the app** (chosen).

## Decision
- An Idea and its Discussion are stored only in the app, seen by the family's Members and by
  their Assistants. Nothing copies them to GitHub.
- An issue appears only when the developer writes a spec from an Idea, in their own words; the
  Idea then keeps the link to that issue. The link goes one way: nothing in the repository links
  back to an Idea.
- Every workflow skill that writes to the repository or to GitHub (spec, tickets, GLOSSARY, ADRs,
  commits, PRs) follows one rule from `agentic-workflow.md` when its work started from an Idea:
  no quotes from the Idea or its Discussion, no names, no family details.

## Consequences
- Members write freely; the cost is that the developer retells each Idea once, at `/to-spec`.
- A leak can still happen by hand or by an agent ignoring the rule; review of the spec issue is
  the check.
- Moving Ideas to GitHub later would mean asking the Members first, Idea by Idea.
