# Requirements: Personal Reading Shelf Manager

> **DRAFT - AWAITING USER APPROVAL.** Not yet approved. Not "Ready for Architecture" until the user explicitly approves.

## 1. Project Overview & Objective

A single avid reader wants a lightweight local web application to keep a personal book collection and track each book's reading status (To Read, Reading, Finished). The application must save data so it survives restarts, start with a simple command, and be reachable from a standard browser URL on the local machine.

## 2. User Story Details

- **Source type:** Jira issue
- **Source ID/URL:** SCRUM-193 (https://durgaprasad675106.atlassian.net/browse/SCRUM-193)
- **Fetch date:** 2026-12-13
- **Title:** Personal Reading Shelf Manager
- **Issue type / status at fetch:** Task / To Do (priority Medium)
- **Story:** "As an avid reader, I want a dedicated digital space to organize my personal book collection and track my reading progress, so that I can easily manage what I plan to read, what I am currently reading, and what I have finished."
- **Acceptance criteria as given (AC):**
  1. Book Creation: Users can add a new book by providing a Title, Author, and initial Reading Status (To Read, Reading, Finished). Title and author are mandatory fields with clear validation messages if left blank.
  2. Dashboard & Status Management: Users can view their complete book inventory in a clean UI dashboard and seamlessly update a book's reading status at any time.
  3. Data Persistence: All added books and status updates are automatically saved locally and remain fully available after closing and restarting the application.
  4. Local Access: The application starts locally via a simple command and is instantly accessible via a standard browser URL.
  5. Quality & Validation: The application handles validation gracefully, preventing incomplete records and providing clear feedback for user actions.
- **Business value (as given):** personal organization (lightweight, responsive web interface), progress visibility, data reliability (persistent across sessions), accessibility (fast, distraction-free local web app in any modern browser).
- **Linked references (not pulled; intake says "Also pull linked issues: no"):** SCRUM-239 (Epic) "Dashboard Status Filters + Counts (To Read / Reading / Finished / All)"; SCRUM-240 (Task) "Dashboard: status filters with per-status counts". Both "relate to" SCRUM-193. Both are out of scope for this run (UA-7).
- **Clarification answers:** recorded below as UA-1 to UA-10. The user accepted the proposed defaults for all ten questions.

### User Answers

- **UA-1 (duplicates):** Match case-insensitively on Title + Author; reject a duplicate with a clear message.
- **UA-2 (fields):** Whitespace-only counts as blank; Title and Author max 200 characters each; Status defaults to "To Read".
- **UA-3 (status changes):** Any status to any other is allowed, including backward moves; an unknown book shows a "not found" message.
- **UA-4 (scope):** Editing and deleting books are out of scope.
- **UA-5 (access):** Localhost only, no login; port 8080, configurable; start via `mvn exec:java` or a runnable jar; clear error if the port is in use.
- **UA-6 (dashboard):** Insertion order; friendly empty-state message; no grouping.
- **UA-7 (linked issues):** SCRUM-239/240 status filters and counts are out of scope, listed as future work.
- **UA-8 (storage failure):** If the data file is unreadable, corrupt or unwritable, refuse to start with a clear message; never overwrite the bad file.
- **UA-9 (NFR targets):** Current Chrome, Edge and Firefox; desktop only; up to 1,000 books; responses under 1 second.
- **UA-10 (test isolation):** Yes, tests use temporary data and an ephemeral port.

### Technology Preferences (verbatim from intake)

- **Strictness:** mandated
- **Language / runtime:** Java 17
- **Build tool:** Maven
- **Frameworks / libraries:** None
- **Other constraints:** None

Binding on Stage 2: the architecture must use Java 17 and Maven. If it cannot meet a requirement with them, it must stop and ask the user. No framework preference was given, so frameworks are chosen by the architecture agent per `standards/TechStack.md`. Versions not stated (e.g. the Maven version) are chosen and pinned by Architecture.

## 3. Functional Requirements

### FR-01 Add a book
- **Requirement:** The user can create a book by supplying Title, Author, and an initial Reading Status chosen from exactly: To Read, Reading, Finished.
- **Source:** AC1.
- **Acceptance criterion:** Submitting a valid Title, Author and each of the three statuses creates a book that then appears on the dashboard with the submitted values.

### FR-02 Mandatory-field validation
- **Requirement:** Title and Author are mandatory. A value that is empty or whitespace-only is blank. If either is blank, the book is not created and a clear validation message names each missing field.
- **Source:** AC1, AC5; UA-2.
- **Acceptance criterion:** Submitting with a blank Title, a blank Author, whitespace-only values, or both blank creates no record and displays a message naming each missing field.

### FR-03 Field length limit
- **Requirement:** Title and Author are each at most 200 characters. Longer values are rejected with a clear message and no record is created.
- **Source:** AC5; UA-2.
- **Acceptance criterion:** A 200-character Title and Author are accepted. A 201-character Title or Author is rejected with a message naming the field and the limit, and stored data is unchanged.

### FR-04 Reading-status validation and default
- **Requirement:** Only To Read, Reading and Finished are accepted as Reading Status. If no status is supplied when adding a book, it defaults to "To Read". Any other value is rejected with a clear message and no change to stored data.
- **Source:** AC1, AC5; UA-2.
- **Acceptance criterion:** A submission with no status creates a book with status To Read. A submission with a status outside the three values is rejected and stored data is unchanged.

### FR-05 Duplicate rejection
- **Requirement:** Two books are duplicates when their Title and Author match case-insensitively (after the trimming implied by FR-02). Adding a duplicate is rejected with a clear message.
- **Source:** UA-1; AC5.
- **Acceptance criterion:** After adding "Dune" by "Frank Herbert", adding "dune" by "FRANK HERBERT" is rejected with a duplicate message and the collection still holds one such book. Same Title with a different Author is accepted.

### FR-06 View the collection on a dashboard
- **Requirement:** The user can view the complete book inventory on a dashboard that shows, for each book, its Title, Author and current Reading Status. Books are listed in insertion order, with no grouping. When the collection is empty, a friendly empty-state message is shown.
- **Source:** AC2; UA-6.
- **Acceptance criterion:** With N books added in a known order, the dashboard shows all N in that order with Title, Author and Status. With zero books, the empty-state message is shown instead of a list.

### FR-07 Update reading status
- **Requirement:** The user can change the Reading Status of an existing book to any of the three statuses at any time, including backward moves (e.g. Finished to To Read), and the change is shown on the dashboard. A status update for an unknown book is rejected with a "not found" message.
- **Source:** AC2; UA-3.
- **Acceptance criterion:** For each of the 9 from/to status combinations, the update succeeds and the dashboard shows the new status for that book only. Updating a non-existent book ID shows a "not found" message and changes nothing.

### FR-08 Persistence across restarts
- **Requirement:** Every added book and every status update is saved automatically, with no explicit save action, and is fully available (including insertion order) after the application is stopped and restarted.
- **Source:** AC3; business value "Data Reliability".
- **Acceptance criterion:** Add books and update a status, stop the application, restart it, and the dashboard shows identical data in the same order. Storage location and format are not specified by the story: Not Found, deferred to Architecture.

### FR-09 Local start and browser access
- **Requirement:** The application starts locally through a single simple command, either `mvn exec:java` or a runnable jar, and serves its UI at http://localhost:8080 by default. The port is configurable. If the port is already in use, startup fails with a clear error message.
- **Source:** AC4; UA-5.
- **Acceptance criterion:** Running the documented start command makes the dashboard load in a browser at http://localhost:8080. Setting a different port makes it load on that port. Starting a second instance on an occupied port exits with a message naming the port.

### FR-10 Feedback for user actions
- **Requirement:** The application gives clear feedback for user actions: a confirmation on success (add, status update) and a clear message on failure.
- **Source:** AC5.
- **Acceptance criterion:** Each successful add or status update shows a visible confirmation. Each failed action (FR-02, FR-03, FR-04, FR-05, FR-07) shows a message that states the reason.

### FR-11 Refuse to start on bad storage
- **Requirement:** If the data file is unreadable, corrupt or unwritable at startup, the application refuses to start with a clear message and never overwrites or modifies the bad file. A missing data file on first run is not an error and starts with an empty collection.
- **Source:** UA-8; AC3.
- **Acceptance criterion:** Given a corrupt data file, startup exits with a message and the file's bytes are unchanged afterwards. Given an unwritable data file, startup exits with a message. Given no data file, the app starts with the empty-state dashboard.

## 4. Non-Functional Requirements

### NFR-01 Technology constraint
- **Requirement:** The implementation uses Java 17 and Maven as the build tool.
- **Source:** Intake Technology Preferences (mandated).
- **Acceptance criterion:** The project builds and tests with Maven, and the compiler target is Java 17.

### NFR-02 Local-only access / security
- **Requirement:** The application listens on the loopback interface only and has no login or authentication.
- **Source:** AC4; UA-5.
- **Acceptance criterion:** The listening socket is bound to localhost (127.0.0.1/::1) and not to external interfaces. The UI is usable without any login.

### NFR-03 Data reliability
- **Requirement:** Stored data is not lost or corrupted by normal restarts, and a bad data file is never overwritten (see FR-11).
- **Source:** Business value "Data Reliability"; AC3; UA-8.
- **Acceptance criterion:** Repeated stop/start cycles never lose or alter stored books, verified by test.

### NFR-04 Browser support and usability
- **Requirement:** The UI is clean, lightweight and distraction-free and works in the current versions of Chrome, Edge and Firefox on desktop. Mobile and tablet layouts are not required.
- **Source:** Business value "Accessibility"; AC2 ("clean UI"); UA-9.
- **Acceptance criterion:** Add, view and status update flows work in current Chrome, Edge and Firefox on a desktop-size viewport.

### NFR-05 Scale and performance
- **Requirement:** The application supports up to 1,000 books and responds to each user action (add, view dashboard, update status) in under 1 second.
- **Source:** UA-9; business value "fast".
- **Acceptance criterion:** With 1,000 books stored, the dashboard load, an add, and a status update each complete in under 1 second on a typical developer machine, verified by test.

### NFR-06 Test isolation
- **Requirement:** Automated tests run against temporary data and an ephemeral port and never touch the user's real data file or the default port.
- **Source:** UA-10; AC5.
- **Acceptance criterion:** The test suite passes while the real data file is unchanged and port 8080 is not used.

## 5. Edge Cases & Error Handling

- Blank or whitespace-only Title/Author: rejected, message names the field (FR-02; UA-2).
- Title/Author over 200 characters: rejected with the limit named (FR-03; UA-2).
- Missing status on add: defaults to To Read. Invalid status: rejected (FR-04; UA-2).
- Case-insensitive duplicate of Title+Author: rejected (FR-05; UA-1).
- Status update for an unknown book: "not found" message (FR-07; UA-3).
- Backward status moves (e.g. Finished to To Read): allowed (FR-07; UA-3).
- Empty collection: friendly empty-state message (FR-06; UA-6).
- Port already in use: clear startup error (FR-09; UA-5).
- Data file unreadable, corrupt or unwritable: refuse to start, file left untouched (FR-11; UA-8).
- First run with no data file: start empty, not an error (FR-11; derived from UA-8, which lists only unreadable/corrupt/unwritable as failures).
- Storage path and format: Not Found, deferred to Architecture (FR-08).

## 6. Out of Scope

- Editing a book's Title or Author, and deleting books (UA-4).
- Dashboard status filters and per-status counts, SCRUM-239 and SCRUM-240; listed as future work (UA-7).
- Authentication, multi-user accounts, and network (non-localhost) access (UA-5; NFR-02).
- Mobile and tablet layouts (UA-9).
- Ordering other than insertion order, and grouping (UA-6).
- Cloud sync, search, and import/export: not named by the story.

## 7. Open Questions

None. All questions (Q1-Q10) were resolved by user answers UA-1 to UA-10. Storage location and format are "Not Found - deferred to Architecture" by design (see FR-08).
