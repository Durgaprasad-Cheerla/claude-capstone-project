---
description: Stage 8 — prepare the changelog entry and PR description, then open the PR after two separate approvals
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 7 (Verify) is Done and approved; if not, stop and tell
   the user to run `/verify` first.
2. Launch the `pr-agent` subagent with `verification-report.md`, `code-review.md`,
   `impl-plan.md`, `requirements.md`, and `architecture.md`.
3. **Approval gate 1:** present the `CHANGELOG.md` entry. Only after explicit approval, let the
   subagent commit and push that change on its own branch/commit. The pre-push hook in
   `.claude/settings.json` will refuse the push if `verification-report.md` doesn't show a passing
   verdict — if it blocks, surface the hook's message to the user rather than bypassing it.
4. **Approval gate 2:** present the full 5-section PR description (Summary, Changes Made, Test
   Evidence, Known Limitations, Reviewer Checklist). Only after a *separate* explicit approval, let
   the subagent open the PR (`gh pr create` or an authorized MCP tool) and report the real PR
   URL/number.
5. Update `pipeline-state.md`: mark Stage 8 Done, move the whole run into `## Run history` with
   the PR link, and reset the `## Current run` section for the next story. Commit this final
   state update, message like `pr: open PR for <story title> (Stage 8)`.
6. Give the user the PR URL and tell them this run is complete; a new run starts by replacing
   `intake/user-story.md` and running `/requirements` again.
