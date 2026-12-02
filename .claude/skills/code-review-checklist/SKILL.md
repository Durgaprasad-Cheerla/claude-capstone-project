---
name: code-review-checklist
description: The seven-area code review checklist (correctness, security, error handling, test coverage, code clarity, DRY, dependency safety) with concrete questions per area. Used by review-agent at Stage 6.
---

# Code Review Checklist

Evaluate each area against the actual code, citing real file/line evidence. A "Pass" needs a
reason, not just the word "Pass."

| Area | Question to answer with evidence |
|---|---|
| Correctness | Does each component behave as specified in `requirements.md` and `architecture.md`? Trace at least one concrete call path per FR. |
| Security | Are secrets excluded from code, logs, and output? Is every user input validated before use? Does network binding match the approved scope (e.g. loopback-only)? |
| Error Handling | Are API/infrastructure failures, missing files, empty inputs, and "not found" cases handled explicitly — no silent failure, no success claimed on partial failure? |
| Test Coverage | Do tests cover the happy path **and** the "not found" / missing-field / duplicate / failure edge cases named in `requirements.md`? Point to the actual test methods. |
| Code Clarity | Are function/class/module names self-explanatory? Is the logic followable without relying on comments to explain what (not why) it does? |
| DRY | Is there duplicated logic that should be a shared function/module? Name the exact duplication if found, don't just assert "looks fine." |
| Dependency Safety | Is every dependency/plugin version pinned and listed in `standards/TechStack.md`'s Decision Log? Flag any known-vulnerable version if that information is available; state "unknown" honestly if no scan ran. |

## Severity for findings in this stage

Use the same Critical/High/Medium/Low scale as `risk-assessment`. A correctness or security defect
with real user-visible impact is at least High. A clarity/DRY nit is Low unless it's actively
causing bugs.

## Requirement coverage trace

For each requirement, name: the file/function that implements it, and the test(s) that exercise
both its happy path and its edge cases. A requirement with implementing code but no edge-case test
is a Test Coverage finding, not a silent pass.
