# Agentic SDLC Protocol & Standards

## Overview

This document defines the mandatory communication protocols, handoff contracts, quality gates,
and safety constraints governing every Claude Code agent in this pipeline. It is deliberately
story-agnostic: the product scope for any given run is defined by that run's `requirements.md`,
never by this file or by any prior run.

---

## 1. Orchestration and Stage Handoff Contracts

The **Orchestrator Agent** — `.claude/agents/orchestrator-agent.md`, invoked via the `/orchestrate`
command (or one of the per-stage commands in `.claude/commands/` for single-stage control) — owns
sequencing. It checks `pipeline-state.md`, launches the eligible subagent with the correct inputs,
and validates the gate before unlocking the next stage. The human remains the approval authority
at every gate below — the Orchestrator Agent never infers or fabricates an approval, and it is not
counted as a ninth delivery stage.

| Step | Agent | Mandatory input prerequisites | Mandatory output deliverable | Handoff gate |
|---|---|---|---|---|
| 1 | `requirements-agent` | Story reference or pasted content in `intake/user-story.md` | `requirements.md` | Human approval |
| 2 | `architecture-agent` | `requirements.md`, `standards/TechStack.md` | `architecture.md` | Human approval |
| 3 | `design-review-agent` | `architecture.md`, `requirements.md` | `design-review.md`, updated `architecture.md` | Zero unaccepted Critical/High findings & approval |
| 4 | `planning-agent` | `architecture.md`, `design-review.md`, `requirements.md` | `impl-plan.md` | 100% requirement coverage & approval |
| 5 | `implementation-agent` | `impl-plan.md`, `architecture.md`, `design-review.md` | Application code, tests, build configuration, updated `impl-plan.md` | Passing build/tests & per-task approval |
| 6 | `review-agent` | Source code, tests, build config, all prior SDLC artifacts | `code-review.md` | Zero unaccepted Critical/High findings |
| 7 | `verification-agent` | Codebase, build config, all SDLC artifacts | `verification-report.md` | Full build/test pass & 100% requirement coverage |
| 8 | `pr-agent` | `verification-report.md`, `code-review.md`, `impl-plan.md`, `requirements.md`, `architecture.md` | Changelog entry, opened Pull Request | Separate approvals for the changelog commit/push and for PR creation |

### Orchestrator and human approval authority

- The orchestrator coordinates the workflow and routes work to specialist agents; it is not the
  author of their deliverables.
- The orchestrator validates each specialist's output and gate before routing to the next stage,
  and records the outcome in `pipeline-state.md`.
- The human is the approval authority for requirements, design decisions, implementation
  proposals, reviews, verification exceptions, and final PR materials.
- The `pr-agent` prepares the PR description and a `CHANGELOG.md` entry, commits/pushes only that
  changelog change after separate explicit approval, then opens the Pull Request after a second
  approval using an authenticated `gh` CLI (or an authorized PR-creation MCP tool, when
  configured). It never merges; a human reviews and merges.

---

## 2. Core Operational Rules

### Human-in-the-Loop (HITL)

- No agent may mark any artifact or code change complete without explicit human review and
  approval.
- The `implementation-agent` must present every code change proposal and wait for approval before
  modifying files, unless the user has explicitly pre-approved a whole task from `impl-plan.md`.

### Traceability

- Complete bidirectional traceability is mandatory. Every Functional Requirement (FR-xx) and
  Non-Functional Requirement (NFR-xx) must be traceable from its source story through
  architecture, planning, code/tests, review, and verification.

### Security & Compliance

- **Zero secrets:** no credential, API token, password, or key may ever be hardcoded, logged, or
  included in any SDLC document, code file, or review report. The pre-commit hook scans staged
  diffs for obvious secret patterns and blocks the commit if one is found.
- **Technology discipline:** all code must target the stack chosen and recorded in
  `standards/TechStack.md` for the current run — no undeclared dependency, runtime, or plugin.
- **Runnable local application:** when the approved requirements call for a locally runnable
  application, architecture, planning, implementation, and verification must each cover the
  startup command, bind address/URL, persistent-data location, and a smoke check, following the
  Local Application Profile in `standards/TechStack.md`.
- **Read-only enforcement:** `review-agent`, `verification-agent`, and `pr-agent` operate in
  read-only mode with respect to source code and tests. They cannot fix defects themselves; every
  defect is routed back to the `implementation-agent`.

### Error Handling & Resilience

- External inputs (ticket IDs, URLs, file paths, API/tool responses) must be validated before use.
- API failures, missing or malformed data, empty inputs, persistence failures, and startup errors
  must be explicitly surfaced — no silent failures, and no success claimed when one did not occur.

### Resumability

- `pipeline-state.md` is the single source of truth for which stage a run is in, what was
  approved, and what is blocked. Any agent or command that changes stage status must update it in
  the same turn as the change.
