---
description: Stage 5 — implement the next ready task(s) from impl-plan.md, one approval and one commit per task
argument-hint: "[task ID, or omit for the next ready task]"
---

Act as the pipeline orchestrator (see `CLAUDE.md`, `standards/AGENT_PROTOCOL.md`).

1. Read `pipeline-state.md`. Confirm Stage 4 (Planning) is Done and approved; if not, stop and
   tell the user to run `/plan` first.
2. Read `impl-plan.md` to find the task(s) to work: `$ARGUMENTS` if given, otherwise the next task
   whose dependencies are all `[x] Done`.
3. Launch the `implementation-agent` subagent for that one task. Relay its change proposal to the
   user for approval before it writes anything (unless the user pre-approved the whole task up
   front). After approval, let it implement, write tests, and run the build/test command.
4. When the subagent reports the task Done with a passing test run, commit exactly that task's
   production files, test files, and its `impl-plan.md` status update together, message like
   `impl(T-0n): <task description>`.
5. Update `pipeline-state.md`'s Stage 5 row to "In Progress" (not Done) until every task in
   `impl-plan.md` is `[x] Done`; then mark Stage 5 Done with today's date.
6. Report back: task(s) completed this run, test results, and which task is next — or, if Stage 5
   is now fully Done, that Stage 6 (`/review`) is eligible.

Repeat this command (or re-invoke it) task by task until `impl-plan.md` shows every task Done.
