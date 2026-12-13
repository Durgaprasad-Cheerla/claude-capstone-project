---
name: task-breakdown
description: How to turn an approved architecture + design review into a dependency-ordered, fully-covered task list. Used by planning-agent at Stage 4.
---

# Task Breakdown

## Ordering principle

Order tasks so each one only needs what already exists:

1. Project/build setup (the foundation everything else compiles/runs against).
2. Core data model and configuration (small, dependency-free types).
3. Persistence (depends on the model and configuration).
4. Business/domain logic (depends on the model and persistence).
5. Transport/interface layer — API/HTTP/CLI surface (depends on domain logic and configuration).
6. Composition/entry point (depends on configuration, persistence, domain logic, and transport).
7. Any user-facing assets (UI, CLI help text) that sit on top of the transport layer.
8. Automated tests for each layer above — can run alongside or immediately after the layer they
   cover, but never claim a layer "Done" without its tests passing.
9. Documentation and any manual smoke-check procedure, last, once there's something to run.

## Per-task template

- **Task ID** (`T-01`, `T-02`, ...), **Status** (`[ ]` Open / `[x]` Done), **Description**.
- **Dependencies / Blocked by** — exact predecessor task IDs, or "None" (= immediately
  startable). A task is **Blocked** until every listed predecessor is `[x]` Done.
- **Requirement IDs** served.
- **Architecture component(s)** it implements.
- **Production files** it creates/changes (name them, even if the exact class/function name may
  shift slightly during implementation).
- **Test files** it creates/changes.
- **New pinned dependencies**, if any (must already be justified in `standards/TechStack.md`'s
  Decision Log, or flagged here as needing that update first).
- **Acceptance criteria** — specific enough that "Done" is unambiguous.

## Validation before presenting the plan

- Build a dependency graph (Mermaid `graph TD`) from the task table; confirm it has no cycles and
  no task references a later task as a dependency.
- Add a "Blocked Tasks" table: every task with predecessors, the exact task IDs blocking it, and
  which task(s) are startable right now.
- Build the Requirements Coverage table: every FR-xx/NFR-xx from `requirements.md` maps to at
  least one task. Zero gaps.
- Cross-check every Mitigated finding from `design-review.md` maps to at least one task that
  implements it; name that mapping explicitly in "Blocked Tasks & Risks."
- Keep each task small: one or two production files plus their tests, not a whole layer in one
  task.
