# User Story Intake

Dynamic input for the current pipeline run. Fill in **exactly one** input type below, leaving
the other sections as `Not Found`, then run `/requirements` or
`/orchestrate`.

**Input type:** `jira`  <!-- set to exactly one of: jira | confluence | word | text -->

---

## Option 1 — Jira (`Input type: jira`)

Fetched via the Atlassian MCP server (see "Atlassian setup" below).

- **Issue key or URL:** `SCRUM-193`  <!-- e.g. PROJ-123 or https://<site>.atlassian.net/browse/PROJ-123 -->
- **Also pull linked issues / epic?** `no`  <!-- yes | no -->

## Option 2 — Confluence (`Input type: confluence`)

Fetched via the Atlassian MCP server.

- **Page URL or page ID:** `Not Found`  <!-- e.g. https://<site>.atlassian.net/wiki/spaces/ABC/pages/12345 -->
- **Also pull child pages?** `no`  <!-- yes | no -->

## Option 3 — Word document (`Input type: word`)

Place a `.docx` file in `intake/` (e.g. `intake/story.docx`) and give its path. The agent extracts
the text locally with `.claude/scripts/docx_to_text.py` (standard-library Python, read-only, no
network). Legacy `.doc` is not supported — re-save as `.docx`.

- **File path:** `Not Found`  <!-- e.g. intake/story.docx -->

## Option 4 — Pasted text (`Input type: text`)

No tooling needed. Paste the story and its acceptance criteria below the marker.

- **Pasted by / date:** `Not Found`  <!-- the agent records this as provenance; never invented -->

<!-- STORY-TEXT-BEGIN -->

_Not Found_

<!-- STORY-TEXT-END -->

---

## Technology preferences (optional — applies to any input type)

Leave everything as `None` to let the architecture agent choose the stack per
`standards/TechStack.md`. Anything you fill in is recorded in `requirements.md` and binds Stage 2.

- **Strictness:** `mandated`  <!-- None | preferred | mandated -->
  - `preferred` — architecture should use it unless it has a concrete reason not to, and must
    explain any deviation to you for approval.
  - `mandated` — architecture must use it; if it cannot meet a requirement, it stops and asks you.
- **Language / runtime:** `Java 17`  <!-- e.g. Java 17 -->
- **Build tool:** `Maven`  <!-- e.g. Maven 3.8.6 (the agents then create pom.xml in the build-setup task) -->
- **Frameworks / libraries:** `None`  <!-- e.g. Spring Boot, JUnit 5 -->
- **Other constraints:** `None`  <!-- e.g. must run on Windows, no external database -->

Versions you give are still pinned and justified in the Decision Log; versions you leave out are
chosen and pinned by the architecture agent.

---

## Atlassian setup (one-time, only for Jira/Confluence input)

1. The repo ships `.mcp.json` declaring the official Atlassian remote MCP server.
2. In Claude Code run `/mcp`, select `atlassian`, and complete the browser OAuth login.
3. No API token is ever stored in this repo. If the server is not authenticated, the
   requirements agent stops and asks you to paste the content instead.

## Rules

- One run = one story from one source. Never mix sources.
- Provenance (issue key/URL, page URL, Word file name + date, or "pasted by user on <date>") is recorded verbatim in
  `requirements.md`; nothing about the source is invented.
