# Pipeline State

Single source of truth for the current run. Updated by the orchestrator (the main Claude Code
session, via the `.claude/commands/` slash commands) in the same turn as any stage-status change.
Reset the "Current run" section when starting a new story; keep prior runs in `## Run history`
for traceability instead of deleting them.

## Current run

- **Story reference:** _Not Found — no story supplied yet._
- **Story source:** _Not Found_
- **Branch:** _Not Found_
- **Started:** _Not Found_

| # | Stage | Status | Deliverable | Approved by user? | Date |
|---|---|---|---|---|---|
| 1 | Requirements | Not Started | `requirements.md` | No | |
| 2 | Architecture | Not Started | `architecture.md` | No | |
| 3 | Design Review | Not Started | `design-review.md` | No | |
| 4 | Implementation Planning | Not Started | `impl-plan.md` | No | |
| 5 | Implementation | Not Started | source + tests | No | |
| 6 | Review | Not Started | `code-review.md` | No | |
| 7 | Verify | Not Started | `verification-report.md` | No | |
| 8 | PR | Not Started | CHANGELOG entry + PR | No | |

**Blockers:** None.

## Run history

_No completed runs yet._
