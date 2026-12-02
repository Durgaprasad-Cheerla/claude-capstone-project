---
name: story-ingestion
description: How to ingest a user story from Jira, Confluence, or pasted text while preserving exact provenance. Used by requirements-agent at Stage 1.
---

# Story Ingestion

## Procedure

1. Read `intake/user-story.md`. Classify the input as exactly one of:
   - **Jira reference** (ticket ID like `PROJ-123`, or a Jira URL)
   - **Confluence reference** (a Confluence page URL)
   - **Pasted text** (the story and acceptance criteria typed/pasted directly)
2. **Jira/Confluence reference:** use an authenticated Jira/Confluence MCP tool if one is
   configured and available in this workspace. Fetch the ticket/page, and record:
   - Source type (`Jira issue` / `Confluence page`)
   - Source ID/URL
   - Fetch date (today)
   - Title and status at fetch time
   - Full story text and every acceptance criterion as given
   - Any linked references the ticket/page names
   If no MCP tool is available or authenticated, say so plainly and ask the user to paste the
   content instead — do not fabricate ticket content.
3. **Pasted text:** record:
   - Source type: `User-provided pasted content`
   - Date supplied
   - The text verbatim (do not paraphrase away specifics you'll need for requirements)
4. **Never** mix sources — one run has exactly one story, from exactly one declared source.
5. **Never** invent a ticket ID, URL, status, or fetch date for pasted content.
6. If an MCP call errors or returns "Not Found," surface the exact error message to the user and
   stop — do not guess at what the ticket might have said.

## Output of this skill

A short, structured note (not yet `requirements.md`) containing: source type, provenance, title,
full story text, acceptance criteria as given, and any linked references — ready for the
`gap-analysis` skill to work from.
