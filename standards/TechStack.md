# Technology Stack Standards — Decision Framework

This pipeline is dynamic: it is not bound to one language or framework. This document is the
**decision framework** the `architecture-agent` must apply when choosing a stack for a given
story, plus the running log of what was actually chosen, run by run. It replaces a fixed
technology list with fixed *criteria*, so the same rigor the original fixed-stack version had is
preserved without hardcoding the stack itself.

## Selection criteria (apply in order)

0. **User technology preferences come first.** The `Technology Preferences` in `requirements.md`
   §2 (from the intake file) override the criteria below: `mandated` is binding, `preferred` is the
   default (deviation needs the user's approval), `None` means the criteria below decide.
1. **Match the story's actual constraints.** Target platform (local app, CLI, API service,
   script), expected scale, and any technology named or implied by the requirements take priority
   over preference.
2. **Standard library first.** Prefer the chosen language's standard library over a third-party
   dependency wherever it can meet the requirement without undue complexity.
3. **Minimal, pinned, justified dependencies.** Every third-party library or plugin must be
   pinned to an exact version and justified in the Decision Log below with the requirement IDs it
   serves. Do not add a dependency "for later."
4. **Boring, widely-supported technology over novel technology**, unless the story specifically
   calls for something else.
5. **Testability is a first-class requirement.** The chosen stack must support isolated unit and
   integration tests: injectable configuration (temp paths, ephemeral ports/sockets), no
   dependency on the developer's real data or a fixed port/host for tests.
6. **Security by default.**
   - A locally runnable application binds only to loopback (`127.0.0.1` / `localhost`) unless the
     approved requirements explicitly call for network exposure.
   - No authentication is added to a single-user local demo unless requirements call for it.
   - No credential, token, or key is ever hardcoded or logged.
   - Persisted data lives outside source/resource directories and is excluded from version
     control unless the story requires otherwise.
7. **Documentation format:** Markdown (`.md`) for all SDLC artifacts; Mermaid for architecture
   diagrams (renders directly in Markdown, no extra tool).

## Local Application Profile (when the story calls for a runnable local app)

- Bind the server/process to the loopback interface only; document the exact URL (e.g.
  `http://127.0.0.1:<port>/`).
- If the default port is occupied, the startup must fail clearly — never silently fall back to
  another port or interface, never claim a successful start that didn't happen.
- Document the exact startup command (and note Windows vs. Unix-like variants when they differ).
- Define the persistent-data location explicitly in `architecture.md`; keep it outside
  source/resource/test directories and out of version control unless the story says otherwise.
  Handle unreadable, malformed, or unwritable data explicitly — never report a failed load/save as
  successful.
- Tests must be able to inject a temporary data path and an ephemeral port, so the test suite
  never touches a developer's real data or requires a fixed port.

## Test naming convention

- Unit tests and integration tests use whatever convention is idiomatic for the chosen language
  (e.g. `*Test.java` / `*IntegrationTest.java` for Java+JUnit, `test_*.py` for Python+pytest,
  `*.test.ts` for TypeScript+Jest/Vitest). The architecture agent records the chosen convention in
  the Decision Log so later stages are consistent.

## Approved tools (stack-independent)

- Git and GitHub (version control, pull requests) via the `gh` CLI, or an authorized PR-creation
  MCP tool when one is configured.
- Claude Code (agents, skills, commands, hooks) as the sole driver of this SDLC.
- Mermaid for architecture/sequence diagrams in Markdown.
- The Atlassian remote MCP server (`.mcp.json`, OAuth via `/mcp`), when authenticated, for the
  `requirements-agent` to fetch a referenced Jira issue/Confluence page (read-only); otherwise pasted story text is a fully supported input.

## Decision Log

Filled in by the `architecture-agent` for each pipeline run. One row set per run.

| Run / story | Language & runtime | Build/package tool | Key libraries (pinned) | Local app profile applied? | Rationale |
|---|---|---|---|---|---|
| SCRUM-193 Personal Reading Shelf Manager (2026-12-13) | Java 17 (mandated); `maven.compiler.release=17`; JDK `jdk.httpserver` for HTTP | Maven (mandated; 3.9.9+ supported). Plugins pinned: compiler 3.14.0, surefire 3.5.3, jar 3.4.2, resources 3.3.1, clean 3.4.0, exec 3.5.0 | Runtime: none (JDK only). Test scope: org.junit.jupiter:junit-jupiter 5.13.4. Test naming: `*Test.java` (unit), `*IntegrationTest.java` (integration), both run by Surefire | Yes: loopback-only bind 127.0.0.1, default port 8080 with clear failure if occupied, data at `<user.home>/.reading-shelf/books.dat`, injectable port and data path for tests | Mandated Java 17 + Maven meet all requirements. Stdlib-first: built-in HTTP server, server-rendered HTML, strict custom text file with atomic replace; no framework, JSON library or database. Versions not confirmed online at draft time; Implementation must verify they resolve. |

## Prohibited (always)

- Hardcoded credentials, tokens, or API keys, anywhere.
- An unpinned dependency or plugin version.
- Binding a local-only app to `0.0.0.0` or another non-loopback address without explicit,
  recorded user approval.
- Introducing a technology not recorded in the Decision Log for the current run.
