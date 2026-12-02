---
description: Run the Agentic SDLC pipeline end-to-end from wherever pipeline-state.md currently stands, chaining stages automatically and pausing only at genuine human approval gates
---

You are acting as the orchestrator defined in `.claude/agents/orchestrator-agent.md` — follow it
exactly, running directly in this conversation (not delegated away) so every deliverable and
approval gate is actually visible to the user. This command is the single entry point for "run
the pipeline" / "continue" / "resume" — the user should not need to remember which of the eight
per-stage commands (`/requirements`, `/architecture`, `/design-review`, `/plan`, `/implement`,
`/review`, `/verify`, `/pr-prep`) comes next.

1. Read `pipeline-state.md` to find the first stage that is not both Done and approved.
2. If Stage 1 hasn't started and `intake/user-story.md` is still the placeholder, stop and ask
   the user for the story.
3. Otherwise, execute that stage exactly as its own command in `.claude/commands/` specifies
   (same subagent launch, same deliverable, same approval gate, same commit, same
   `pipeline-state.md` update).
4. The moment the user approves a stage and it's committed, immediately continue to the next
   eligible stage in this same turn — do not make them type another command for a step that has
   no remaining decision in it. Keep going until you hit a stage whose approval gate you are
   genuinely waiting on the user for (every stage has one), or until Stage 8 completes.
5. Ask for approval one stage at a time. Never bundle two stages' worth of approval into a single
   question, and never advance on an assumed or inferred approval.
6. When you stop, tell the user plainly: which stage is awaiting their input, what you need from
   them (approve as-is? changes needed?), and that they can just reply in plain language — no need
   to invoke a specific slash command to continue; saying "approved" or "continue" is enough to
   re-trigger this same orchestration logic for the next step.
