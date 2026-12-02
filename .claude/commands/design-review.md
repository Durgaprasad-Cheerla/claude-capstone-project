---
description: Stage 3 — senior-reviewer design review of architecture.md before any code is written
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 2 (Architecture) is Done and approved; if not, stop and
   tell the user to run `/architecture` first.
2. Launch the `design-review-agent` subagent with `architecture.md` and `requirements.md`.
3. When it reports findings and any `architecture.md` mitigation edits, present the full
   `design-review.md` and the diff to `architecture.md` to the user. Zero Critical/High findings
   may remain Open or merely Proposed — each must be Mitigated or an Accepted Risk the user
   explicitly agrees to.
4. Once approved: update `pipeline-state.md` (Stage 3 → Done, approved, date) and commit
   `design-review.md`, the updated `architecture.md`, and `pipeline-state.md` together, message
   like `design-review: resolve findings F-01..F-0n (Stage 3)`.
5. Tell the user Stage 4 (`/plan`) is now eligible.
