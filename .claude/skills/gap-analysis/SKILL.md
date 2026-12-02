---
name: gap-analysis
description: How to find ambiguities and missing details in an ingested story and turn them into focused, batched clarifying questions. Used by requirements-agent at Stage 1.
---

# Gap Analysis

## What counts as a gap

Check the ingested story against each of these; anything unanswered is a gap:

- **Actors & scope** — who performs each action; what's explicitly out of scope.
- **Data shape** — every field named in the story, its validation rules (required, format,
  allowed values), and what happens when it's invalid.
- **State/status model** — every named state, and every allowed transition between them (which
  directions are allowed, whether reversal is allowed).
- **Uniqueness/duplication rules** — what makes two records "the same," and what should happen on
  a duplicate.
- **Persistence** — does it need to survive a restart; if so, where and in what format (the
  story may leave the exact location to architecture — note that as "Not Found, deferred to
  architecture" rather than asking the user to pick a file path).
- **Error/failure behavior** — what should happen on invalid input, not-found, conflict, and
  infrastructure failure (unreadable/unwritable storage, unreachable dependency).
- **Access & deployment** — local-only vs. networked; any auth requirement; how it's started/used.
- **Non-functional needs** — responsiveness/viewport needs, performance/scale expectations,
  test-isolation needs (temp data, ephemeral ports) implied by "must be testable."

## Procedure

1. Walk the checklist above against the ingested story; list every gap found.
2. Group gaps into a small number of focused question batches (don't ask one question at a time).
3. For each question, state the specific decision needed and, where helpful, the options you see
   — but let the user decide; don't presume an answer.
4. Record every user answer as a numbered "user answer" so `requirements-drafting` can cite it as
   a source.
5. Repeat until no gap remains unanswered, or the user explicitly says a gap is "Not Found" and
   should be deferred to a later stage (e.g. "let architecture choose the persistence path").
6. A gap explicitly deferred to architecture must still be listed under **Edge Cases & Error
   Handling** or **Open Questions** in `requirements.md`, marked "Not Found — deferred to
   architecture," never silently dropped.

## Output of this skill

A list of resolved gaps (question → user answer, numbered) and explicitly-deferred gaps, ready for
`requirements-drafting`.
