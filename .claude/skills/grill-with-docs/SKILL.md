---
name: grill-with-docs
description: A relentless interview to sharpen a plan or design, which also creates docs (ADR's and glossary) as we go.
disable-model-invocation: true
---

Call the Skill tool twice, for "grilling" and "domain-modeling".

The design tree always has an **Announcement** branch (GLOSSARY): the push that tells every Member what this work gives them. Put it in the round after the feature's screens settle, with your recommended Russian `title`, `body` and `url` (the screen a tap opens), within the limits in `docs/architecture/deployment.md` "Adding an Announcement to a release". When no Member sees anything new (a fix, tooling, internal work), recommend **none** and say why. The branch is settled when the user accepts the text, or accepts none.

## Starting from an Idea

`idea <link>` starts from that Idea: its id is the link's last segment (`…/ideas/<id>`). `idea` alone: `list_ideas(status: "new")`, show each title with its author, and ask which. Then, through the app's MCP tools (`docs/agents/agentic-workflow.md` "Work from an Idea"):

1. `set_idea_status(id, status: "discussing")` as the grill starts.
2. `get_idea(id)`: its title, details and Discussion are the brief.
3. A question only the Idea's author can answer (what they meant, how they would use it) goes to them with `comment_idea(id, text, ask_author: true)`, in plain Russian, one question per comment. The branches downstream of it wait; ask the rest of the frontier. Before each round call `get_idea` again: the author's comment after the question is the answer. When the user is the author, ask the user instead.
4. When the user decides not to build it: `set_idea_status(id, status: "declined", reason: …)`, the reason in Russian, for the family.

Keep the id in the conversation for `/to-spec`. GLOSSARY and ADR edits follow the **privacy rule** in `docs/agents/agentic-workflow.md` "Work from an Idea".
