# Reading Shelf (the application)

Reading Shelf is a small local web app for keeping a personal reading list. You add books (title,
author, status), see them on one page in the order you added them, and move each book between
**To Read**, **Reading** and **Finished**. It runs on your own machine, listens only on loopback
(`localhost`), and stores everything in a single text file. It has no runtime dependencies beyond
the JDK.

## Prerequisites

JDK 17+ and Maven 3.8+ (tests pass on JDK 17.0.12 and JDK 18.0.1.1 with Maven 3.8.6).

## Run it

From the repository root, either run it through Maven:

```text
mvn compile exec:java
```

`mvn compile exec:java` is the same as the `mvn exec:java` named in the requirements; the `compile` goal is included so it also works on a fresh checkout where nothing is built yet.

or build the jar and run that:

```text
mvn package
java -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
```

Note that `mvn package` also runs the full test suite (about two minutes). On success the app prints:

```text
Reading Shelf running at http://localhost:8080/
Data file: <path to the data file>
```

Open that address in a browser. The default port is 8080.

## Configuration

| Setting | System property | Environment variable | Default |
|---|---|---|---|
| Port (1-65535) | `-Dshelf.port=<n>` | `SHELF_PORT` | `8080` |
| Data file path | `-Dshelf.data=<path>` | `SHELF_DATA` | `<user home>/.reading-shelf/books.dat` |

If both are given, the system property wins over the environment variable. A blank or invalid
value is an error (exit code 3); it does not fall back to the default.

Bash (also Git Bash):

```text
java -Dshelf.port=8081 -Dshelf.data=/tmp/books.dat -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
mvn compile exec:java -Dshelf.port=8081 -Dshelf.data=/tmp/books.dat
SHELF_PORT=8081 java -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
```

PowerShell: quote every `-D` option, otherwise PowerShell splits it at the dot and Java fails with
"Could not find or load main class".

```text
java "-Dshelf.port=8081" "-Dshelf.data=$env:TEMP\books.dat" -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
mvn compile exec:java "-Dshelf.port=8081" "-Dshelf.data=$env:TEMP\books.dat"
$env:SHELF_PORT = "8081"; java -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
```

## Data file

Books are saved to one UTF-8 text file (by default `.reading-shelf/books.dat` in your home
directory). The file is created when the first book is added; until then the app starts with an empty list. Next to it the app keeps
a `books.dat.lock` file so that two instances cannot use the same data file; it is harmless to
leave behind. Edit the data file only while the app is stopped. If the file is corrupt the app
refuses to start (exit code 1) and leaves the file untouched.

## Stopping

Press Ctrl+C in the terminal where it runs. This triggers the shutdown hook, which stops the
server and releases the lock. Limitation: on Windows, `taskkill` without `/F` could not stop the
app (it reported that the process can only be terminated forcefully), so a process started without
an interactive console must be stopped with `taskkill /F`. A forced stop is safe for the data:
every save is written atomically, and after a forced stop the app restarted on the same file with
the book list intact. Ctrl+C itself was not exercised by hand in this verification.

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Normal shutdown |
| 1 | Storage problem (for example a corrupt, unreadable or unwritable data file) |
| 2 | The port is already in use (or cannot be bound) |
| 3 | Invalid configuration (for example a non-numeric port) |
| 4 | The data file is in use by another Reading Shelf instance |

Failures print a single line to standard error, for example
`Reading Shelf cannot start: Port 8081 is already in use. Set SHELF_PORT or -Dshelf.port to choose a different port.`

## Tests

```text
mvn -B clean verify
```

This runs all unit and integration tests (815 at the time of writing). Tests use temporary
directories and ephemeral ports only; they never touch port 8080 or your real data file.

## Limitations

- No editing or deleting of books, and no filtering or search.
- Do not edit the data file while the app is running; external changes are not detected.
- Single user, single machine: it only listens on loopback and has no login.
- Stopping on Windows without an interactive console needs `taskkill /F` (see Stopping).

## Future work

Dashboard status filters with per-status counts, tracked as SCRUM-239 and SCRUM-240 (not part of this release).

---

# Claude Capstone — Dynamic Agentic SDLC Pipeline (the repository)

A reusable Agentic SDLC pipeline driven entirely by Claude Code's own features — **Agents**,
**Skills**, slash **Commands**, and **Hooks** — instead of any one hardcoded application. Feed it
a user story and it walks that story through the same 8-stage lifecycle every time: Requirements →
Architecture → Design Review → Implementation Planning → Implementation → Review → Verify → PR,
with a human approval gate at every stage.

This was built as a capstone exercise, reviewed against an earlier GitHub Copilot custom-agent
capstone (`github_capstone`) that implemented one fixed application (a Java reading-shelf app) with
one fixed agent set. This project keeps the same rigor — human-in-the-loop approval, full
requirement traceability, read-only review/verification/PR stages, zero-secrets, a standardized
error contract, dependency-safety checks — but makes the pipeline itself reusable: the story, the
tech stack, and the resulting codebase are all decided per run, not baked in.

## How it works

See [`CLAUDE.md`](CLAUDE.md) for the full operating model, and
[`standards/AGENT_PROTOCOL.md`](standards/AGENT_PROTOCOL.md) /
[`standards/TechStack.md`](standards/TechStack.md) for the binding rules every stage follows.

Quick start for a new run:

```text
1. Edit intake/user-story.md: set `Input type` (jira | confluence | word | text) and fill that section.
   For jira/confluence, run /mcp once to log in to the `atlassian` server.
2. /requirements   → requirements.md
3. /architecture   → architecture.md
4. /design-review  → design-review.md (+ architecture.md updates)
5. /plan           → impl-plan.md
6. /implement      → source + tests, one task at a time (repeat until all tasks are Done)
7. /review         → code-review.md
8. /verify         → verification-report.md
9. /pr-prep        → CHANGELOG.md entry + opened Pull Request
```

`/pipeline-status` at any point shows where the current run stands. `pipeline-state.md` is the
resumable source of truth; prior runs are kept in its history rather than overwritten.

## What drives each stage

| Mechanism | Where | Purpose |
|---|---|---|
| Agents | `.claude/agents/*.md` | One specialist subagent per stage, each with only the tools its role needs (e.g. Review/Verify/PR agents have no `Edit` access — they're read-only on code). |
| Skills | `.claude/skills/*/SKILL.md` | The reusable "how" each agent applies: story ingestion, gap analysis, requirements drafting, architecture design, risk assessment, task breakdown, code review checklist, verification suite, PR description. |
| Commands | `.claude/commands/*.md` | The orchestration glue — stage-eligibility checks, subagent launch, human approval gate, commit, and state update for each stage. |
| Hooks | `.claude/settings.json` | Automated guardrails: a pre-commit secret scan, and a pre-push/PR gate that refuses to proceed unless `verification-report.md` shows a passing verdict. |
| Instructions | `CLAUDE.md`, `standards/` | Project-wide rules binding on every agent: human-in-the-loop, traceability, security, read-only enforcement, resumable state. |

## Repository layout

```
CLAUDE.md                 Claude's operating instructions for this pipeline
README.md                 this file
pipeline-state.md         current run's stage statuses (resumable)
intake/user-story.md      dynamic input — replace before each new run
standards/                AGENT_PROTOCOL.md, TechStack.md (decision framework + Decision Log)
.claude/agents/           one subagent per pipeline stage
.claude/skills/           reusable procedures the agents load
.claude/commands/         slash commands that drive each stage
.claude/settings.json     hooks
requirements.md ...       per-run deliverables (created once a run starts)
CHANGELOG.md              user-visible changes per completed run
src/ (or equivalent)      implementation (created by the Implementation agent per run)
```
