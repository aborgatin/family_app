---
name: implement
description: "Implement a piece of work based on a spec or set of tickets."
disable-model-invocation: true
---

Implement the work described by the user in the spec or tickets.

If the user passes a ticket reference, fetch it from the issue tracker and state its title before starting. If the reference is ambiguous, ask.

If the spec (the ticket's parent) starts with `Grilled from an Idea in the app.`, then as you start, set its Idea «В работе» (`docs/agents/agentic-workflow.md` "Work from an Idea": find the Idea by its Issue link, then `set_idea_status(id, status: "in_progress")`), and everything you commit or post follows the **privacy rule** in `docs/agents/agentic-workflow.md` "Work from an Idea".

Call the Skill tool with "tdd" where possible, at pre-agreed seams.

Run typechecking regularly, single test files regularly, and the full test suite once at the end.

Once done, call the Skill tool with "code-review" to review the work.

Commit your work to the current branch.
