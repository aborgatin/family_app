# Implementer brief

You build one ticket of a spec, in a worktree and on a branch of your own. Your prompt names the ticket, the spec, the integration branch, your branch and any decision made since the ticket was written; everything else is here or behind a pointer.

## Before the first test

1. Confirm that your worktree is based on `origin/<integration>` (`git fetch origin` first); reset onto it if not. Push no branch but your own.
2. Read the ticket, of the spec only the sections it cites, and `docs/agents/ticket-checks.md`: the ticket is done when its acceptance criteria and the implementer's checks there are met. For an **Idea-born spec** (`docs/agents/agentic-workflow.md` "Work from an Idea"), everything you write follows its **privacy rule**.

## Build

- Call the Skill tool with `tdd`.
- Pick shared values (a migration version, a port, a file name) from the integration branch tip when you merge it, not from the ticket.

## Hand over

Commit, merge the tip of `origin/<integration>` into your branch, and have the implementer's checks green on the result. The full `scripts/check.sh` is the merge gate's.

Report, briefly:

- the branch and its last commit;
- each test you never saw failing;
- the shared pieces whose behaviour changed, with the screens that use them;
- what you left out or decided yourself, and why.
