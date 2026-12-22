---
name: implement
description: "Implement a piece of work based on a spec or set of tickets."
disable-model-invocation: true
---

Implement the work described by the user in the spec or tickets.

If the user passes a ticket reference, fetch it from the issue tracker and state its title before starting. If the reference is ambiguous, ask.

For an **Idea-born spec** (`docs/agents/agentic-workflow.md` "Work from an Idea"), when work on the spec's tickets starts (a repeat changes nothing), set its Idea «В работе» as that section's table says, and everything you commit or post follows its **privacy rule**.

Before the first test, read `docs/agents/ticket-checks.md`: the work is done when every check in it is met.

Call the Skill tool with "tdd" where possible, at pre-agreed seams.

Run typechecking and single test files regularly.

Finish in this order, so that the one full run covers the code you hand over:

1. Commit your work to the current branch.
2. Call the Skill tool with "code-review", wait for both of its reports, then fix the findings and commit.
3. Merge `origin/main` (`git fetch` first): CI skips a PR that conflicts with main.
4. Run the full test suite, once. If it fails, rerun the failed test alone, fix the cause and commit, then run the suite again until it is green on the final commit.
