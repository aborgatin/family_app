---
name: to-spec
description: "Turn the current conversation into a spec and publish it to the project issue tracker: no interview, just synthesis of what you've already discussed."
disable-model-invocation: true
---

This skill takes the current conversation context and codebase understanding and produces a spec. Do NOT interview the user; just synthesize what you already know.

The issue tracker and triage label vocabulary should have been provided to you. If not, tell the user to run `/setup-matt-pocock-skills`.

## Process

1. Explore the repo to understand the current state of the codebase, if you haven't already. Use the project's domain glossary vocabulary throughout the spec, and respect any ADRs in the area you're touching.

2. Sketch out the seams at which you're going to test the feature. Existing seams should be preferred to new ones. Use the highest seam possible. If new seams are needed, propose them at the highest point you can. The fewer seams across the codebase, the better - the ideal number is one.

Check with the user that these seams match their expectations.

3. List every **unconfirmed decision**: anything the spec will settle that the conversation did not (the Announcement, a tie-break, a default value or order, a time window such as how far ahead or back a date may be, which of several matches wins, a placeholder or a plural form, an error code). First ask each **change to what a Member already sees** (renaming an existing label or title, moving or removing an existing screen, control or row) as its own question, with the current wording and the new one side by side; a yes to a list never settles one. Then show the rest of the list with your choice for each, and wait for their answer. Done when every behaviour in the spec traces to the conversation or to this answered list.

4. Write the spec using the template below, then publish it to the project issue tracker, titled with the next spec number (`docs/agents/issue-tracker.md`, Next spec number). Apply the label `docs/agents/triage-labels.md` gives a new spec.

5. If the conversation started from a **brief issue** (an issue titled `Brief: …`, or one the user gave to the grill), name it in the spec's first line ("Grilled from the brief #N") and close it: comment `→ Spec #M (#<spec issue number>)` on the brief, then close it as completed (`docs/agents/issue-tracker.md`, Close). Do this only after the spec is published. A pasted brief with no issue needs nothing.

6. If the conversation started from an **Idea** (`/grill-with-docs idea …`), it is an **Idea-born spec**: its first line is `Grilled from an Idea in the app.`, and the whole spec follows the **privacy rule** (both in `docs/agents/agentic-workflow.md` "Work from an Idea"). After publishing, set the Idea's Issue link with `set_idea_status(id, issue_url: <spec issue URL>)`, no `status`: the Idea keeps the one it has.

<spec-template>

## Problem Statement

The problem that the user is facing, from the user's perspective.

## Solution

The solution to the problem, from the user's perspective.

## User Stories

A LONG, numbered list of user stories. Each user story should be in the format of:

1. As an <actor>, I want a <feature>, so that <benefit>

<user-story-example>
1. As a mobile bank customer, I want to see balance on my accounts, so that I can make better informed decisions about my spending
</user-story-example>

This list of user stories should be extremely extensive and cover all aspects of the feature.

## Implementation Decisions

A list of implementation decisions that were made. This can include:

- The modules that will be built/modified
- The interfaces of those modules that will be modified
- Technical clarifications from the developer
- Architectural decisions
- Schema changes
- API contracts
- Specific interactions

Do NOT include specific file paths or code snippets. They may end up being outdated very quickly.

Exception: if a prototype produced a snippet that encodes a decision more precisely than prose can (state machine, reducer, schema, type shape), inline it within the relevant decision and note briefly that it came from a prototype. Trim to the decision-rich parts, not a working demo, just the important bits.

## UI and Copy

For a spec with screens: how they look and read. Point to the project's design brief if one exists. Check every building block the screens use (a switch, a sheet, a row type) against the brief's component list: one that isn't there is a new component, named as such here so the tickets build it. Spell out user-facing wording decisions (questions, labels, confirmations) in the UI language, so the user can judge the copy before it is built. Include the sketches the user accepted in the grill, as accepted: each new or changed row and field, with a long text and empty. Omit this section only when the spec has no screens.

## Announcement

The Announcement (GLOSSARY) the release sends once this spec is deployed, as its catalog entry: `id`, then `title`, `body` and `url` in Russian, exactly as the push will read, within the limits in `docs/architecture/deployment.md` "Adding an Announcement to a release". Or **None**, with the reason no Member sees anything new. Every spec has this section.

## Testing Decisions

A list of testing decisions that were made. Include:

- A description of what makes a good test (only test external behavior, not implementation details)
- Which modules will be tested
- Prior art for the tests (i.e. similar types of tests in the codebase)

## Out of Scope

A description of the things that are out of scope for this spec.

## Unconfirmed Decisions

Each decision from step 3, the user's answer, and where it applies, so ticket writers and reviewers know it was settled outside the grill.

## Further Notes

Any further notes about the feature.

</spec-template>
