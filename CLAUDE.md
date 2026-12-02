# Claude Capstone — Dynamic Agentic SDLC Pipeline

This repository is a reusable **Agentic SDLC pipeline** driven entirely by Claude Code's own
features: project **Agents** (`.claude/agents/`), **Skills** (`.claude/skills/`), slash
**Commands** (`.claude/commands/`), and **Hooks** (`.claude/settings.json`). It is intentionally
*dynamic*: no production user story is hardcoded here. Each run of the pipeline starts from a
fresh story dropped into `intake/` and produces its own `requirements.md`, `architecture.md`,
`design-review.md`, `impl-plan.md`, source code, `code-review.md`, `verification-report.md`, and
a PR — exactly like the one-off GitHub Copilot capstone this project was reviewed against, but
reusable for any story instead of being bound to one.

## The 8-stage pipeline

| # | Stage | Agent | Slash command | Deliverable | Gate |
|---|---|---|---|---|---|
| 1 | Requirements | `requirements-agent` | `/requirements` | `requirements.md` | Human approval |
| 2 | Architecture | `architecture-agent` | `/architecture` | `architecture.md` | Human approval |
| 3 | Design Review | `design-review-agent` | `/design-review` | `design-review.md` (+ updates to `architecture.md`) | Zero open Critical/High findings & approval |
| 4 | Implementation Planning | `planning-agent` | `/plan` | `impl-plan.md` | 100% requirement coverage & approval |
| 5 | Implementation | `implementation-agent` | `/implement` | Source, tests, build config | Passing build/tests & task-by-task approval |
| 6 | Review | `review-agent` | `/review` | `code-review.md` | Zero open Critical/High findings |
| 7 | Verify | `verification-agent` | `/verify` | `verification-report.md` | Full build/test pass & 100% requirement coverage |
| 8 | PR | `pr-agent` | `/pr-prep` | `CHANGELOG.md` entry + opened PR | Separate approvals for changelog push and PR creation |

I (the main Claude Code session) act as the **orchestrator**: each slash command checks
`pipeline-state.md` for stage eligibility (no-skip sequence), launches the matching subagent with
the right inputs, presents the deliverable for explicit human approval, and only then updates
`pipeline-state.md`, commits the file, and unlocks the next stage. No stage may be skipped, and no
agent may mark its own work "approved" — only the user does that.

## Starting a new pipeline run

1. Drop the story into `intake/user-story.md` — a Jira ticket ID/URL, a Confluence URL, or pasted
   story text with acceptance criteria. See `intake/user-story.md` for the exact expected shape.
2. Run `/requirements`. Answer the clarifying questions the agent asks.
3. Proceed stage by stage with the slash commands above, approving each deliverable before moving
   on. `pipeline-state.md` always reflects where the current run stands and can be used to resume
   after a break.

## Standards (binding on every agent)

- `standards/AGENT_PROTOCOL.md` — orchestration, handoff contracts, human-in-the-loop rule,
  traceability rule, security rule, read-only enforcement for stages 6-8.
- `standards/TechStack.md` — a **decision framework**, not a fixed stack. The Architecture agent
  chooses the stack per story and records the decision + rationale in that file's log, bound by
  the framework's selection criteria and prohibitions.

## Core rules (see `standards/AGENT_PROTOCOL.md` for full text)

- **Human-in-the-loop:** no artifact or code change is "done" without explicit user approval.
- **Traceability:** every FR-xx/NFR-xx must be traceable from the story through architecture,
  plan, tests, review, and verification.
- **Zero secrets:** no credential, token, or key is ever written to code, docs, or logs. A
  pre-commit hook (`.claude/settings.json`) blocks commits containing obvious secret patterns.
- **Read-only enforcement:** Review, Verification, and PR agents do not modify production code or
  tests; defects route back to the Implementation agent.
- **Gate enforcement:** a hook blocks `gh pr create` / `git push` unless `verification-report.md`
  records a passing verdict.

## Repository layout

```
CLAUDE.md                   this file
pipeline-state.md           current run status, resumable
intake/user-story.md        dynamic input for the current run
standards/                  AGENT_PROTOCOL.md, TechStack.md
.claude/agents/             one Claude Code subagent per pipeline stage
.claude/skills/             reusable procedures the agents load
.claude/commands/           slash commands that drive the pipeline
.claude/settings.json       hooks (secret scan, verification gate)
requirements.md ...         per-run deliverables, created as the pipeline proceeds
src/ (or equivalent)        implementation, created by the Implementation agent per run
```
