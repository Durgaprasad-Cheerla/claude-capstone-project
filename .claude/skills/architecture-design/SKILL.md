---
name: architecture-design
description: How to choose a stack per standards/TechStack.md's decision framework and produce a complete architecture.md with traceability, diagram, components, interfaces, flows, and failure modes. Used by architecture-agent at Stage 2.
---

# Architecture Design

## Step 1 — Choose the stack

First read the Technology Preferences in `requirements.md` §2 (see the architecture-agent rules:
mandated = binding, preferred = default with justified deviation only, None = free choice).
User-named versions are still pinned and logged; unspecified versions you choose and pin.
Then apply `standards/TechStack.md`'s selection criteria, in order, against the actual requirements:
platform/runtime implied by the story, standard-library-first, minimal pinned dependencies,
boring/widely-supported technology, testability (injectable config, temp paths, ephemeral ports),
security-by-default (loopback binding for local apps, no hardcoded secrets). Write the choice and
its rationale directly into `architecture.md` Section 7, and append the same decision as a new row
in `standards/TechStack.md`'s Decision Log.

## Step 2 — Requirements Traceability Matrix

One row per FR-xx/NFR-xx: requirement, the acceptance intent restated briefly, and the
component(s) that serve it. Every requirement from `requirements.md` must appear exactly once;
none may be missing.

## Step 3 — Architecture Diagram

A Mermaid `flowchart` (or `sequenceDiagram` if the flow is more naturally sequential) showing every
component named in the traceability matrix and the data flow between them, including the
persistence store and the test suite's relationship to the components it exercises.

## Step 4 — Key Components & Responsibilities

For each component: purpose, inputs, outputs, owned data, which requirement IDs it serves, and its
error contract (what it does when something fails). Call out any concurrency/consistency rule
explicitly (e.g. a mutation lock) rather than leaving it implicit.

## Step 5 — Interfaces & Contracts

Define exact data shapes, API routes/methods (if there's a network interface) with success and
failure status codes, and **one standardized error envelope** used by every failure response if
there is an API surface. List every supported error code.

## Step 6 — Data Flow & Sequence Logic

Walk each main flow (e.g. create, update, read) and each failure flow (malformed input,
not-found, duplicate/conflict, persistence failure, startup failure) step by step, tied back to
the components in Section 4.

## Step 7 — Error Handling & Security Considerations

A failure-mode table (failure → required behavior) covering every edge case named in
`requirements.md`. A security/validation list covering: network binding, input validation,
allow-listed enums, secret handling, and safe error messages (no stack traces, no internal paths).

## Step 8 — Assumptions, Risks & Open Questions

Record every decision you made that the requirements didn't force, with rationale. Record real
residual risks (not formalities). Leave Open Questions empty unless something genuinely can't be
resolved without the user.

## Step 9 — Change Log

Start it empty except for a row noting initial authoring; the design-review stage appends to it.
