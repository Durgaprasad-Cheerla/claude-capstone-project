---
name: risk-assessment
description: The seven-category architecture review checklist, severity/likelihood scale, and findings-register format. Used by design-review-agent at Stage 3.
---

# Risk Assessment

## Severity scale

- **Critical** — could lose or corrupt data, violate a hard security/isolation rule, or make a
  core FR unachievable.
- **High** — a real defect under plausible conditions (e.g. concurrency, platform differences)
  with significant user-visible impact.
- **Medium** — a real gap in testability, clarity, or a secondary requirement, unlikely to cause
  direct user harm but likely to cause inconsistency or rework later.
- **Low** — a cosmetic or minor contract-consistency issue.

Impact × Likelihood informs severity, but use judgment — a Low-likelihood Critical-impact issue
(e.g. silent data loss on crash) is still at least High.

## The seven review categories

1. **Requirement coverage** — does every FR-xx/NFR-xx map to a component in the traceability
   matrix? Any gap is at least Medium.
2. **Component ownership** — does each component have a clear, non-overlapping responsibility and
   data ownership? Watch for two components both claiming to own the same mutation.
3. **Security** — network binding, input/enum validation, secret handling, safe error messages,
   auth scope matching what requirements actually call for (no more, no less).
4. **Reliability & error handling** — every named failure mode in `requirements.md` has a defined,
   non-silent behavior; concurrent-mutation safety is explicit if more than one writer is
   possible; crash/durability claims match what the chosen persistence mechanism can actually
   guarantee.
5. **Scalability & performance** — are there any unbounded operations, N+1 patterns, or
   contention points given the story's expected scale (usually small/local for this pipeline, but
   check what the story actually implies)?
6. **Correctness** — does each flow in Section 6 of `architecture.md` actually satisfy its
   requirement's acceptance criterion end to end?
7. **Testability** — can every failure mode be exercised deterministically (injected I/O/clock/
   network failures, temp paths, ephemeral ports) without depending on the host environment's
   real state or permissions?

## Findings register format

One row per finding: ID (`F-01`, `F-02`, ...), component/flow reference, requirement IDs
affected, category (one of the seven above), impact, likelihood, severity, status
(Open / Mitigated / Accepted Risk).

## Resolving a finding

- **Mitigate in design:** edit `architecture.md` to close the gap, and reference the finding ID in
  its Change Log.
- **Accept as risk:** only with the user's explicit, dated agreement, recorded in the Accepted
  Risks section with rationale — never self-accept a Critical/High finding.
- A finding is not closed just because a mitigation was *proposed*; it closes when the
  architecture document actually reflects it.
