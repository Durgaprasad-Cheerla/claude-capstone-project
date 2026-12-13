---
description: Stage 1 — ingest the story in intake/user-story.md and draft requirements.md
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Stage 1 is always eligible to (re)start — it has no predecessor gate.
2. Read `intake/user-story.md`. If it is still the unfilled placeholder and the user didn't pass
   story content as `$ARGUMENTS`, ask the user to supply a Jira ID/URL, a Confluence URL, a `.docx` path, or
   pasted story text before continuing.
3. Branch guard: run `git branch --show-current`. If it is `master`/`main`, propose
   `feature/<slug>` (from the Jira key or story title), and after the user confirms run
   `git switch -c <name>`. Record it as **Branch** in `pipeline-state.md`. Never commit pipeline
   work to `master`.
4. Launch the `requirements-agent` subagent (via the Agent tool, `subagent_type: requirements-agent`)
   with the story content/reference and today's date. Let it run its full workflow, including
   asking you to relay clarifying questions to the user and relaying answers back.
5. When it reports a draft, present it to the user yourself and ask for explicit approval. Do not
   mark it approved based on the subagent's own say-so.
6. Once approved: update `pipeline-state.md` (Stage 1 → Done, approved, today's date; Stage 2 →
   Not Started/eligible), then commit `requirements.md`, `intake/user-story.md`, and
   `pipeline-state.md` together with a message describing the story, e.g.
   `requirements: capture <story title> (Stage 1)`.
7. Tell the user Stage 2 (`/architecture`) is now eligible.
