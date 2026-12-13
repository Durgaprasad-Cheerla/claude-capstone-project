# Claude Capstone — Dynamic Agentic SDLC Pipeline

A reusable Agentic SDLC pipeline driven entirely by Claude Code's own features — **Agents**,
**Skills**, slash **Commands**, and **Hooks** — instead of any one hardcoded application. Feed it
a user story and it walks that story through the same 8-stage lifecycle every time: Requirements →
Architecture → Design Review → Implementation Planning → Implementation → Review → Verify → PR,
with a human approval gate at every stage.

This was built as a capstone exercise, reviewed against an earlier GitHub Copilot custom-agent
capstone (`github_capstone`) that implemented one fixed application (a Java reading-shelf app) with
one fixed agent set. This project keeps the same rigor — human-in-the-loop approval, full
requirement traceability, read-only review/verification/PR stages, zero-secrets, a standardized
error contract, dependency-safety checks — but makes the pipeline itself reusable: the story, the
tech stack, and the resulting codebase are all decided per run, not baked in.

## How it works

See [`CLAUDE.md`](CLAUDE.md) for the full operating model, and
[`standards/AGENT_PROTOCOL.md`](standards/AGENT_PROTOCOL.md) /
[`standards/TechStack.md`](standards/TechStack.md) for the binding rules every stage follows.

Quick start for a new run:

```text
1. Edit intake/user-story.md: set `Input type` (jira | confluence | word | text) and fill that section.
   For jira/confluence, run /mcp once to log in to the `atlassian` server.
2. /requirements   → requirements.md
3. /architecture   → architecture.md
4. /design-review  → design-review.md (+ architecture.md updates)
5. /plan           → impl-plan.md
6. /implement      → source + tests, one task at a time (repeat until all tasks are Done)
7. /review         → code-review.md
8. /verify         → verification-report.md
9. /pr-prep        → CHANGELOG.md entry + opened Pull Request
```

`/pipeline-status` at any point shows where the current run stands. `pipeline-state.md` is the
resumable source of truth; prior runs are kept in its history rather than overwritten.

## What drives each stage

| Mechanism | Where | Purpose |
|---|---|---|
| Agents | `.claude/agents/*.md` | One specialist subagent per stage, each with only the tools its role needs (e.g. Review/Verify/PR agents have no `Edit` access — they're read-only on code). |
| Skills | `.claude/skills/*/SKILL.md` | The reusable "how" each agent applies: story ingestion, gap analysis, requirements drafting, architecture design, risk assessment, task breakdown, code review checklist, verification suite, PR description. |
| Commands | `.claude/commands/*.md` | The orchestration glue — stage-eligibility checks, subagent launch, human approval gate, commit, and state update for each stage. |
| Hooks | `.claude/settings.json` | Automated guardrails: a pre-commit secret scan, and a pre-push/PR gate that refuses to proceed unless `verification-report.md` shows a passing verdict. |
| Instructions | `CLAUDE.md`, `standards/` | Project-wide rules binding on every agent: human-in-the-loop, traceability, security, read-only enforcement, resumable state. |

## Repository layout

```
CLAUDE.md                 Claude's operating instructions for this pipeline
README.md                 this file
pipeline-state.md         current run's stage statuses (resumable)
intake/user-story.md      dynamic input — replace before each new run
standards/                AGENT_PROTOCOL.md, TechStack.md (decision framework + Decision Log)
.claude/agents/           one subagent per pipeline stage
.claude/skills/           reusable procedures the agents load
.claude/commands/         slash commands that drive each stage
.claude/settings.json     hooks
requirements.md ...       per-run deliverables (created once a run starts)
CHANGELOG.md              user-visible changes per completed run
src/ (or equivalent)      implementation (created by the Implementation agent per run)
```
