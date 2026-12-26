---
name: grill-with-docs
description: A relentless interview to sharpen a plan or design, which also creates docs (ADR's and glossary) as we go.
disable-model-invocation: true
---

Call the Skill tool twice, for "grilling" and "domain-modeling".

Before the first round, the branch holds all of `origin/main` (`git fetch`, then merge it): the grill quotes docs and mock-ups, and main's are the current ones.

Before the round about screens, dispatch a subagent to find each screen, control and row the brief takes as given (a menu, a button, a section) in the code on main, and report which exist. One that does not exist is a new piece: its own question in the round.

The round about screens **sketches** every new or changed row and field in text at phone width (about 40 characters a line), twice: with a realistic long text, and empty. Words hide what a sketch shows: a line that repeats the title, empty fields that take five lines each. Draw a new button or label together with every control beside it, and read them at a glance: two that differ by a few letters or share a first word («Отметить» next to «Отменить») get another wording. The branch is settled when the user has accepted the sketches. When the grill started from an Idea, invent the texts: the sketches go into the spec, under the privacy rule.

When the brief brings a gesture, or another feel only a hand can judge (a drag, a sheet that follows the finger, the keyboard, a video), offer a **rough draft** as a question of that round: about 10 minutes of throwaway code, without tests or review, that the user tries on their phone before the spec is written. It is theirs to decline, and this is its only place: `/implement-spec` never stops for a phone. When they take it, build it on a throwaway branch, commit, serve it with `scripts/dev.sh --preview` and give the network URL. What they decide goes into the spec; the branch is deleted.

The design tree always has an **Announcement** branch (GLOSSARY): the push that tells every Member what this work gives them. Put it in the round after the feature's screens settle, with your recommended Russian `title`, `body` and `url` (the screen a tap opens), within the limits in `docs/architecture/deployment.md` "Adding an Announcement to a release". When no Member sees anything new (a fix, tooling, internal work), recommend **none** and say why. The branch is settled when the user accepts the text, or accepts none.

## Starting from an Idea

Before the first round, check that the app's MCP tools (`get_idea`, `set_idea_status`) are there, also when the user pasted the Idea's text. Without them, say so at once and point to `docs/agents/agentic-workflow.md` § 0 step 3; if the user goes on without them, end the grill, the spec and the run each with the Idea's status and comment for the user to set by hand.

`idea <link>` starts from that Idea: its id is the link's last segment (`…/ideas/<id>`). `idea` alone: `list_ideas(status: "new")`, show each title with its author, and ask which. Then, through the app's MCP tools (`docs/agents/agentic-workflow.md` "Work from an Idea"):

1. As the grill starts, set «Обсуждаем»: the table's first row in "Work from an Idea".
2. `get_idea(id)`: its title, details and Discussion are the brief.
3. A question only the Idea's author can answer (what they meant, how they would use it) goes to them with `comment_idea(id, text, ask_author: true)`, in plain Russian, one question per comment. The branches downstream of it wait; ask the rest of the frontier. Before each round call `get_idea` again: the author's comment after the question is the answer. When the user is the author, ask the user instead.
4. At the end of the grill, and whenever it pauses for the author's answer, post a short summary of the conclusions with `comment_idea(id, text)`, in plain Russian for the family: what was decided and what is still open, not the transcript.
5. When the user decides not to build it: `set_idea_status(id, status: "declined", reason: …)`, the reason in Russian, for the family.

Keep the id in the conversation for `/to-spec`. GLOSSARY and ADR edits follow the **privacy rule** in `docs/agents/agentic-workflow.md` "Work from an Idea".
