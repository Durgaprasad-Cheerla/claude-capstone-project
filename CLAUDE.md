# Claude Capstone — Dynamic Agentic SDLC Pipeline

This repository is a reusable **Agentic SDLC pipeline** driven entirely by Claude Code's own
features: project **Agents** (`.claude/agents/`), **Skills** (`.claude/skills/`), slash
**Commands** (`.claude/commands/`), and **Hooks** (`.claude/settings.json`). It is intentionally
*dynamic*: no production user story is hardcoded here. Each run of the pipeline starts from a
fresh story dropped into `intake/` and produces its own `requirements.md`, `architecture.md`,
`design-review.md`, `impl-plan.md`, source code, `code-review.md`, `verification-report.md`, and
a PR — exactly like the one-off GitHub Copilot capstone this project was reviewed against, but
reusable for any story instead of being bound to one.

## Orchestration

An explicit **`orchestrator-agent`** (`.claude/agents/orchestrator-agent.md`) owns sequencing: it
reads `pipeline-state.md`, routes each stage to the right specialist subagent in order, enforces
every human approval gate, and keeps `pipeline-state.md` current. It is coordination only — it
never authors a specialist's deliverable and is not counted as a ninth delivery stage, exactly
like the orchestrator in the GitHub Copilot capstone this project was reviewed against.

Run **`/orchestrate`** to let it drive the whole pipeline: it chains stages automatically and
only stops where a real human decision is required (every stage has one). Run one of the
per-stage commands below instead when you want fine-grained control over a single stage. Either
way, the same rules apply: no stage may be skipped, and no agent — including the orchestrator —
may mark its own or another agent's work "approved"; only the user does that.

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

Each per-stage command checks `pipeline-state.md` for stage eligibility (no-skip sequence),
launches the matching subagent with the right inputs, presents the deliverable for explicit human
approval, and only then updates `pipeline-state.md`, commits the file, and unlocks the next stage.

## Starting a new pipeline run

1. Fill `intake/user-story.md`: set `Input type` to `jira`, `confluence`, `word` (.docx in `intake/`), or `text` and complete that
   section. Jira/Confluence are fetched through the Atlassian MCP server in `.mcp.json` (log in
   once via `/mcp`; no tokens stored in the repo). Or paste
   story text with acceptance criteria. See `intake/user-story.md` for the exact expected shape.
   Optionally set **Technology preferences** (language, build tool such as Maven, frameworks;
   `preferred` or `mandated`) — otherwise the architecture agent chooses the stack.
2. Run `/orchestrate` (or `/requirements` to do just the first stage). Answer the clarifying
   questions the agent asks.
3. Keep approving each deliverable as it's presented. `pipeline-state.md` always reflects where
   the current run stands and can be used to resume after a break — just run `/orchestrate` again.

## Standards (binding on every agent)

- `standards/AGENT_PROTOCOL.md` — orchestration, handoff contracts, human-in-the-loop rule,
  traceability rule, security rule, read-only enforcement for stages 6-8.
- `standards/TechStack.md` — a **decision framework**, not a fixed stack. The Architecture agent
  chooses the stack per story and records the decision + rationale in that file's log, bound by
  the framework's selection criteria and prohibitions.

## Git conventions

- Default/base branch is **`master`** (remote: `origin`). All PRs target `master`; never assume `main`.
- The pipeline creates/switches to `feature/<slug>` at Stage 1 (after you confirm the name) and a
  hook blocks commits on `master` while a run is active.
- Do implementation work on a feature branch and open the PR from it into `master`.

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
