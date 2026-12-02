---
description: Stage 6 — read-only peer code review against the 7-area checklist, recorded in code-review.md
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 5 (Implementation) is fully Done (every task in
   `impl-plan.md` is `[x] Done`); if not, stop and tell the user which task(s) remain.
2. Launch the `review-agent` subagent with the full codebase and all prior SDLC artifacts.
3. When it reports `code-review.md`, present the verdict and any Critical/High findings to the
   user.
   - If any Critical/High finding is Open: do not advance the stage. Route the findings back —
     invoke `/implement` for the fix task(s) instead, then re-run `/review`.
   - If zero Critical/High findings remain open (resolved or user-accepted): ask the user to
     approve the review.
4. Once approved: update `pipeline-state.md` (Stage 6 → Done, approved, date) and commit
   `code-review.md` and `pipeline-state.md`, message like
   `review: code review verdict <approved/with conditions> (Stage 6)`.
5. Tell the user Stage 7 (`/verify`) is now eligible.
