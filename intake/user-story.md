# User Story Intake

Dynamic input for the current pipeline run. Fill in **exactly one** input type below, leaving
the other sections as `Not Found`, then run `/requirements` or
`/orchestrate`.

**Input type:** `Not Found`  <!-- set to exactly one of: jira | confluence | word | text -->

---

## Option 1 — Jira (`Input type: jira`)

Fetched via the Atlassian MCP server (see "Atlassian setup" below).

- **Issue key or URL:** `Not Found`  <!-- e.g. PROJ-123 or https://<site>.atlassian.net/browse/PROJ-123 -->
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

## Atlassian setup (one-time, only for Jira/Confluence input)

1. The repo ships `.mcp.json` declaring the official Atlassian remote MCP server.
2. In Claude Code run `/mcp`, select `atlassian`, and complete the browser OAuth login.
3. No API token is ever stored in this repo. If the server is not authenticated, the
   requirements agent stops and asks you to paste the content instead.

## Rules

- One run = one story from one source. Never mix sources.
- Provenance (issue key/URL, page URL, Word file name + date, or "pasted by user on <date>") is recorded verbatim in
  `requirements.md`; nothing about the source is invented.
