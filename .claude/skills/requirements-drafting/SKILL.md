---
name: requirements-drafting
description: How to assemble the ingested story and resolved gaps into the required requirements.md structure with full traceability. Used by requirements-agent at Stage 1.
---

# Requirements Drafting

## Procedure

1. **Overview & Objective** — one short paragraph: who the user is, what problem this solves, in
   plain language derived from the story (not copied verbatim).
2. **User Story Details** — source type, source ID/URL or "User-provided pasted content," fetch
   date (if fetched), title, status at fetch time (if applicable), the story statement, the
   acceptance criteria as given, linked references, and a one-line pointer to where clarification
   answers are recorded.
3. **Functional Requirements (FR-01, FR-02, ...)** — one per distinct capability. Each gets:
   - **Requirement:** a precise, testable statement.
   - **Source:** the exact acceptance criterion or user answer it comes from.
   - **Acceptance criterion:** a concrete, verifiable check — specific enough that two different
     people would agree whether it passed.
4. **Non-Functional Requirements (NFR-01, NFR-02, ...)** — cover at minimum: security/access
   (e.g. local-only binding, auth), reliability/error-reporting, performance/responsiveness where
   the story implies it, and test isolation. Each gets Requirement / Source / Acceptance
   criterion, same as FRs.
5. **Edge Cases & Error Handling** — bullet every edge case surfaced in gap analysis, each citing
   the FR/NFR it belongs to and its source.
6. **Out of Scope** — explicit exclusions, each with its source (a user answer, or "not named by
   the story").
7. **Open Questions** — must be empty, or every remaining item explicitly marked "Not Found" with
   a note on who resolves it (e.g. "deferred to Architecture Agent").

## Quality bar before presenting for approval

- Every FR/NFR has an ID, a source, and an acceptance criterion — no exceptions.
- No requirement states an implementation detail that the gap analysis explicitly deferred to
  architecture (e.g. don't hardcode a storage path in a requirement if the user said "let
  architecture decide").
- Every edge case and out-of-scope item is traceable to a source.
- Nothing is invented: if you can't cite a source sentence or a numbered user answer, it doesn't
  belong in the document.
