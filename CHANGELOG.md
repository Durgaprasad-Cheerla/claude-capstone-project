# Changelog

## Unreleased

- Added the Personal Reading Shelf Manager (SCRUM-193), a local web application for keeping a personal
  book collection. Add books with a title, author and reading status (To Read, Reading, Finished),
  see the whole collection on one dashboard, and change a book's status at any time. Blank or
  over-long fields, invalid statuses and duplicate books are rejected with clear messages.
- Books are saved to a local file and are still there after the application is closed and restarted.
  The application refuses to start, with a clear message and without touching the file, if the data
  file is corrupt or cannot be written, or if another copy is already using it.
- Starts with a single Maven command on Java 17 and is reachable in a browser at
  http://localhost:8080 (port configurable). It listens on the local machine only and needs no
  login or runtime libraries beyond the JDK. See the README for run steps and exit codes.
- Stood up the dynamic Agentic SDLC pipeline (agents, skills, commands, hooks) driving
  Requirements → Architecture → Design Review → Planning → Implementation → Review → Verify → PR
  for any user story. No application-specific change yet — this is the framework itself.
