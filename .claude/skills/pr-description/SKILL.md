---
name: pr-description
description: How to draft the CHANGELOG.md entry and the required 5-section PR description (Summary, Changes Made, Test Evidence, Known Limitations, Reviewer Checklist). Used by pr-agent at Stage 8.
---

# PR Description

## CHANGELOG.md entry

Append under an `## Unreleased` heading (create it if absent): one or a few bullet points
describing the user-visible change, written for someone who didn't watch this run happen. No
internal task IDs, no "fixed bug in X" jargon — describe the capability delivered.

## PR description — required sections, in order

1. **Summary** — 2-3 sentences: what was built, and why (tie back to the story in one clause).
2. **Changes Made** — bulleted list of every file added or modified, each with a short reason.
   Group by layer (model, persistence, domain, transport, tests, docs) if the list is long.
3. **Test Evidence** — paste the actual test-run output/summary from `verification-report.md`
   (exact counts and exit code), or a link to CI results if this repo has CI. Never a vague "all
   tests pass."
4. **Known Limitations** — pull every item marked "Not Found," deferred, or an accepted exception
   from `requirements.md`, `design-review.md`, or `verification-report.md`. If there are none,
   say so explicitly rather than omitting the section.
5. **Reviewer Checklist** — a literal Markdown tick-list the human reviewer works through before
   approving, derived from: each FR/NFR ("confirms FR-0x behaves as specified"), each resolved
   review finding ("confirms CR-0x fix"), and anything in Known Limitations that needs a
   deliberate reviewer sign-off (e.g. "accepts the deferred browser smoke exception").

## Before presenting for approval

- Confirm every figure quoted (test counts, coverage, finding counts) matches
  `verification-report.md` and `code-review.md` exactly — do not round, estimate, or embellish.
- Confirm the PR targets the base branch `master` (this repo's default branch; there is no `main`),
  i.e. `gh pr create --base master --head <feature-branch>`, and that only the intended branch/commits are
  included.
