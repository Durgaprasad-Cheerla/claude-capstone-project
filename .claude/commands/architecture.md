---
description: Stage 2 — design the architecture and stack from approved requirements.md
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 1 (Requirements) is marked Done and approved; if not,
   stop and tell the user to run `/requirements` first.
2. Launch the `architecture-agent` subagent with `requirements.md` and
   `standards/TechStack.md` as its inputs.
3. When it reports a draft `architecture.md` and a proposed Decision Log entry, present both to
   the user for explicit approval. Revise via the subagent until approved.
4. Once approved: update `pipeline-state.md` (Stage 2 → Done, approved, date) and commit
   `architecture.md`, `standards/TechStack.md`, and `pipeline-state.md` together, message like
   `architecture: design <system> on <stack> (Stage 2)`.
5. Tell the user Stage 3 (`/design-review`) is now eligible.
