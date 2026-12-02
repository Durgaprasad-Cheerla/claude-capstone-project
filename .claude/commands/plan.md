---
description: Stage 4 — break the approved architecture and design review into a dependency-ordered impl-plan.md
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 3 (Design Review) is Done and approved with zero open
   Critical/High findings; if not, stop and tell the user to run `/design-review` first.
2. Launch the `planning-agent` subagent with `architecture.md`, `design-review.md`, and
   `requirements.md`.
3. When it reports a draft `impl-plan.md`, present the task list, dependency graph, and
   requirements coverage table to the user. Coverage must be 100% before approval.
4. Once approved: update `pipeline-state.md` (Stage 4 → Done, approved, date) and commit
   `impl-plan.md` and `pipeline-state.md` together, message like
   `plan: break down implementation into T-01..T-0n (Stage 4)`.
5. Tell the user Stage 5 (`/implement`) is now eligible, and name the first task(s) with no
   unmet dependency.
