---
name: verification-suite
description: How to run and report a full build/test verification pass plus SDLC document quality checks, with honest handling of anything that can't actually be run in this environment. Used by verification-agent at Stage 7.
---

# Verification Suite

## Code verification

1. Run the project's full clean build/test command (whatever `standards/TechStack.md` and
   `impl-plan.md` established for this stack). Capture the exact exit code and the test
   framework's own summary line verbatim.
2. Build a per-file/per-class test count table from the actual output — don't estimate. Report
   **unit** and **integration** tests separately (integration = tests that cross a real boundary:
   HTTP, persistence, file I/O, CLI). If the run has no integration tests, state that explicitly
   and either cover the gap with the real-interface check in step 4 or record a named exception.
3. Build the Requirement Coverage Matrix: for each FR-xx/NFR-xx, name the specific passing test(s)
   or other concrete evidence (e.g. an actual HTTP call made and its response). Anything without
   real evidence is **Not Covered**, listed as such, never silently marked Pass.
4. If the Local Application Profile applies, actually start the app with an isolated/temporary
   configuration (temp data path, ephemeral or documented port) and exercise its real
   interface (HTTP calls, CLI invocation, etc.) to the extent this environment allows. If a
   manual/browser/UI check genuinely cannot be performed here, say so explicitly and record it as
   a **named, deferred exception** — never claim it happened.
5. Dependency scan: run one if tooling for it is actually available and authenticated; otherwise
   state plainly "not run — no scanner available," never a fabricated clean result.

## Document quality checks (apply to every SDLC artifact produced this run)

- **Structure** — required sections all present.
- **Completeness** — no unresolved placeholder or template text left in.
- **Traceability** — every requirement ID referenced downstream actually traces back to
  `requirements.md`.
- **Consistency** — status/approval language in one document doesn't contradict another (e.g. a
  document still marked "Draft" after later stages approved and built on it is an inconsistency to
  flag, not to silently fix on this agent's own authority).
- **Status accuracy** — task/approval statuses reflect what actually happened in this run.
- **Open items** — nothing is left as an open question that the user has, in fact, already
  answered elsewhere in the run.

## Verdict rules

- "Passed" requires: zero failing tests, 100% requirement coverage (covered or explicitly
  user-accepted exception), zero open Critical/High review findings.
- "Passed with accepted exceptions" requires every exception to be named, dated, and explicitly
  accepted by the user in this stage — not inherited silently from an earlier stage.
- Anything else is "Failed" or "Blocked," with the specific blocking finding(s) named.
