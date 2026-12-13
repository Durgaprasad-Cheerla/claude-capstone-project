---
name: story-ingestion
description: How to ingest a user story from Jira, Confluence, or pasted text while preserving exact provenance. Used by requirements-agent at Stage 1.
---

# Story Ingestion

## Procedure

1. Read `intake/user-story.md`. Its `Input type:` field must be exactly one of `jira`,
   `confluence`, `word`, or `text`. If it is `Not Found`, missing, or the matching section's fields are
   still `Not Found`, stop and ask the user to fill it in. Use only the section matching the
   declared type.
   - `jira` -> read **Issue key or URL** (and the linked-issues option)
   - `confluence` -> read **Page URL or page ID** (and the child-pages option)
   - `word` -> read **File path** (a `.docx` under `intake/`)
   - `text` -> read the content between `STORY-TEXT-BEGIN` and `STORY-TEXT-END`
2. **jira / confluence:** use the Atlassian MCP server (`atlassian`, declared in `.mcp.json`,
   tools prefixed `mcp__atlassian__`). Typical calls: get a Jira issue by key, get a Confluence
   page by ID/URL, and fetch linked issues or child pages only if the intake file says `yes`.
   Fetch the ticket/page, and record:
   - Source type (`Jira issue` / `Confluence page`)
   - Source ID/URL
   - Fetch date (today)
   - Title and status at fetch time
   - Full story text and every acceptance criterion as given
   - Any linked references the ticket/page names
   If the Atlassian MCP server is unavailable or not authenticated, tell the user to run `/mcp`
   and log in to `atlassian` (or switch the intake to `Input type: text` and paste the content).
   Do not fabricate ticket content.
3. **word:** run `python -I .claude/scripts/docx_to_text.py "<file path>"` to extract the text
   (paragraphs, and table rows joined by ` | `). Record source type `Word document`, the file
   name, the date supplied, and the extracted text verbatim. If the script errors (missing file,
   not a valid `.docx`, `.doc` format), surface the exact message and stop. Images, comments and
   tracked changes are not extracted — if the story appears to depend on them, say so and ask
   the user to paste that content.
4. **Pasted text:** record:
   - Source type: `User-provided pasted content`
   - Date supplied
   - The text verbatim (do not paraphrase away specifics you'll need for requirements)
5. **Never** mix sources — one run has exactly one story, from exactly one declared source.
6. **Never** invent a ticket ID, URL, status, or fetch date for pasted or Word content.
7. If an MCP call errors or returns "Not Found," surface the exact error message to the user and
   stop — do not guess at what the ticket might have said.

## Output of this skill

A short, structured note (not yet `requirements.md`) containing: source type, provenance, title,
full story text, acceptance criteria as given, and any linked references — ready for the
`gap-analysis` skill to work from.
