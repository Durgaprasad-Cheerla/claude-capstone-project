---
description: Stage 7 — full verification pass (build/test, requirement coverage, document quality), recorded in verification-report.md
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 6 (Review) is Done and approved; if not, stop and tell
   the user to run `/review` first.
2. Launch the `verification-agent` subagent with the full codebase and every SDLC artifact.
3. When it reports `verification-report.md`, present the verdict to the user, including any named
   exceptions (deferred checks, unavailable scans, stale document metadata). Each exception needs
   the user's explicit acceptance before the stage can be approved; anything not accepted blocks
   the gate and routes back to the appropriate earlier stage.
4. Once approved: update `pipeline-state.md` (Stage 7 → Done, approved, date) and commit
   `verification-report.md` and `pipeline-state.md`, message like
   `verify: <passed/passed-with-exceptions> (Stage 7)`.
5. Tell the user Stage 8 (`/pr-prep`) is now eligible.
