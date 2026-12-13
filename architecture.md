# Architecture: Personal Reading Shelf Manager (SCRUM-193)

> **Status: APPROVED by the user on 2026-12-13, including the Stage 3 design-review revisions (findings F-01..F-09, see Change Log). Eligible for Planning.**

- **Source:** `requirements.md` (approved 2026-12-13), story SCRUM-193.
- **Date:** 2026-12-13
- **Author stage:** Stage 2, architecture-agent.

## 1. System Overview & Goals

A single-process, single-user, local web application. One JVM process (Java 17) embeds an HTTP server bound to the loopback interface, serves server-rendered HTML pages (no JavaScript required, no external assets), keeps the book collection in memory, and persists it to one local file after every change. The user starts it with one command and uses it at `http://localhost:8080/`.

Goals, in priority order:

1. Meet all FR-01..FR-11 and NFR-01..NFR-06 with the smallest possible stack: **zero runtime dependencies** (JDK only). JUnit is the only (test-scope) dependency.
2. Never lose or corrupt user data; never overwrite a bad data file (FR-11, NFR-03).
3. Fully testable in isolation: every external resource (port, data file) is injected (NFR-06).
4. Safe by default: loopback only, no auth, hardened against browser-based attacks on a localhost service (NFR-02).

Non-goals (per requirements section 6): edit/delete, filters/counts (SCRUM-239/240), auth, remote access, mobile layouts, search, import/export.

## 2. Requirements Traceability Matrix

Components: **C1** Launcher, **C2** AppConfig, **C3** BookStore (file persistence), **C4** BookService, **C5** BookValidator, **C6** Web Layer (HTTP server, router, request guard, handlers), **C7** HtmlRenderer, **C8** Build & Packaging (pom), **C9** Test Suite. Domain types (`Book`, `ReadingStatus`, `AppError`) are shared by all and owned by C4/C5.

| ID | Requirement (short) | Component(s) |
|---|---|---|
| FR-01 | Add a book (Title, Author, Status) | C6 (POST /books), C4, C5, C3, C7 |
| FR-02 | Blank/whitespace Title/Author rejected, fields named | C5, C4, C6, C7 |
| FR-03 | Max 200 chars Title/Author | C5, C4, C7 |
| FR-04 | Status allow-list, default To Read | C5, C4, C6 |
| FR-05 | Case-insensitive Title+Author duplicate rejection | C4 (under lock), C5 (key normalization) |
| FR-06 | Dashboard, insertion order, empty state | C6 (GET /), C4, C3 (order), C7 |
| FR-07 | Update status any-to-any; unknown book not found | C6 (POST /books/{id}/status), C4, C5, C3 |
| FR-08 | Automatic persistence across restarts, order kept | C3, C4 |
| FR-09 | Single start command, localhost:8080, configurable port, port-in-use error | C1 (startup order), C2, C3 (instance lock), C6, C8 |
| FR-10 | Success confirmation and clear failure messages | C6, C7 (uniform AppError rendering), C4 |
| FR-11 | Refuse to start on unreadable/corrupt/unwritable data, never modify bad file; missing file OK | C3, C1 |
| NFR-01 | Java 17 + Maven | C8 |
| NFR-02 | Loopback only, no login | C6 (bind 127.0.0.1, Host/Origin guard), C1 |
| NFR-03 | Data reliability, bad file never overwritten | C3 (atomic write with retry, strict load, single-instance lock), C4 (persist-before-commit), C5 (control-character rejection), C9 |
| NFR-04 | Clean UI; Chrome/Edge/Firefox desktop | C7 (plain HTML5/CSS, no JS), C9 (manual browser check recorded in verification) |
| NFR-05 | 1,000 books, < 1 s per action | C3, C4, C7, C9 (performance test) |
| NFR-06 | Tests use temp data and ephemeral port | C2 (injectable), C1 (`Application.start(config)` and `start(config, store)` test seam), C3 (`BookStore` interface, `FileMover` seam), C9 |

## 3. Architecture Diagram

```mermaid
flowchart LR
    User([User - browser on same machine])
    CLI[/"mvn exec:java or java -jar"/]

    subgraph JVM["Single JVM process (Java 17, JDK only)"]
        C1[C1 Launcher / Application]
        C2[C2 AppConfig]
        subgraph Web["C6 Web Layer - com.sun.net.httpserver bound to 127.0.0.1"]
            G[RequestGuard: Host/Origin/size/type]
            R[Router + Handlers]
        end
        C7[C7 HtmlRenderer]
        C5[C5 BookValidator]
        C4[C4 BookService - lock + in-memory list]
        C3[C3 BookStore - strict load, atomic save]
    end

    FILE[("books.dat + books.dat.lock in user data dir - outside repo")]
    TESTS[C9 Test Suite: unit + integration]

    CLI --> C1
    C1 --> C2
    C1 -->|2. lock + load or fail| C3
    C1 -->|1. bind socket or fail, 3. start| Web
    User -->|HTTP GET/POST| G --> R
    R --> C4
    R --> C7
    C4 --> C5
    C4 --> C3
    C3 <--> FILE
    TESTS -. "AppConfig(tempFile, port 0)" .-> C1
    TESTS -. unit .-> C3
    TESTS -. unit .-> C4
    TESTS -. unit .-> C5
    TESTS -. unit .-> C7
    TESTS -. "java.net.http.HttpClient" .-> G
```

## 4. Key Components & Responsibilities

Package root `com.readingshelf`. Domain types: `ReadingStatus` enum (`TO_READ`, `READING`, `FINISHED`, each with label "To Read", "Reading", "Finished"), `Book` immutable record (`long id`, `String title`, `String author`, `ReadingStatus status`), `AppError` immutable record (see section 5). These domain types live in `com.readingshelf.domain` and are owned by C4; C5 and C6 only use them, and C6 alone owns the `AppError.code` to HTTP-status mapping table (F-08).

### C1 Launcher (`Application`, `Main`)
- **Purpose:** Orchestrate startup in a fixed order and own process exit codes. `Application.start(AppConfig)` returns a `RunningApp` (actual bound port, `close()`); an overload `Application.start(AppConfig, BookStore)` lets tests inject a store (e.g. one whose `save` fails) for HTTP-level failure tests (F-05); `Main` calls the single-argument form, installs a shutdown hook, and blocks until shutdown.
- **Inputs:** `AppConfig` (from C2).
- **Outputs:** Running server; console lines (URL and data-file path, errors); exit code.
- **Owned data:** none.
- **Serves:** FR-09, FR-11, NFR-02, NFR-06.
- **Startup order (F-01):** (1) resolve config; (2) create the `HttpServer` and bind it to `127.0.0.1:<port>` without starting request handling (`HttpServer.create` binds; `start()` is a separate call); (3) `BookStore.load()`: acquire the single-instance lock, run the writability probe, strict load; (4) create `BookService`; (5) `server.start()`; (6) print "Reading Shelf running at http://localhost:<port>/". Bind comes first so a second instance on an occupied port always reports the port (FR-09), even when it shares the data file; no request is ever handled before storage has been validated, and on any storage failure the bound-but-never-started socket is closed before exit.
- **Shutdown (F-06):** `RunningApp.close()` calls `server.stop(2)` (waits up to 2 s for in-flight exchanges so an in-progress save completes), then `BookStore.close()` (releases the instance lock). The shutdown hook calls the same method.
- **Error contract:** Never prints a stack trace for expected failures. Exit codes: `0` normal stop; `1` storage unreadable/corrupt/unwritable (message states the problem and the file path, and that the file was left untouched); `2` port in use or cannot bind (message names the port and how to change it); `3` invalid configuration (e.g. port not 1-65535); `4` the data file is already in use by another running instance (message names the lock file and states the data file was left untouched). It never falls back to another port or interface and never prints the "running" line unless binding succeeded.

### C2 AppConfig
- **Purpose:** Immutable settings: `port`, `dataFile` (Path), bind address (fixed 127.0.0.1, not configurable).
- **Inputs:** `fromEnvironment()` reads, in precedence order, system properties `shelf.port` / `shelf.data`, then environment variables `SHELF_PORT` / `SHELF_DATA`, then defaults. The public constructor accepts explicit values for tests, including port `0` (ephemeral).
- **Defaults:** port `8080`; data file `<user.home>/.reading-shelf/books.dat` (Windows: `%USERPROFILE%\.reading-shelf\books.dat`).
- **Serves:** FR-09, FR-08, NFR-06.
- **Error contract:** `fromEnvironment()` throws `ConfigException` (mapped to exit code 3) for non-numeric or out-of-range (not 1-65535) port, or a blank data path. The constructor used by tests does not read env or properties, so tests can never accidentally use the real defaults. `dataFile` is converted to an absolute normalized path (`toAbsolutePath().normalize()`) at construction, so `getParent()` is never null even for `-Dshelf.data=books.dat` (F-07).

### C3 BookStore (file persistence)
- **Purpose:** Sole owner of the data file. Strict load at startup; atomic full-file save after every mutation. `BookStore` is an interface (`load()`, `save(List<Book>)`, `close()`); `FileBookStore` is the production implementation and takes a package-private `FileMover` (default `Files.move`) so tests can force move failures deterministically (F-04, F-05).
- **Inputs:** data-file `Path`; `List<Book>` to save.
- **Outputs:** `LoadResult` (ordered `List<Book>`, next id) or an exception.
- **Owned data:** the data file and its directory (`books.dat`; temp file `books.dat.tmp` during save; empty lock file `books.dat.lock`).
- **Serves:** FR-08, FR-11, NFR-03, NFR-05.
- **File format (decision D2):** UTF-8 text, LF line endings. Line 1 is exactly `READING-SHELF-DATA v1`. Each following line is one book in insertion order: `id<TAB>STATUS<TAB>title<TAB>author`, where `title` and `author` are encoded with `URLEncoder` (UTF-8) so tabs/newlines/control characters can never break the record structure. `id` is a positive long, `STATUS` is the enum name. Because C5 rejects control characters and unpaired surrogates (F-03), the `URLEncoder`/`URLDecoder` round trip is lossless for every stored value; `FileBookStore` also re-validates this on load (a field that does not round-trip is corrupt).
- **Load rules (strict):** missing file means an empty collection (first run, not an error). Any deviation is corrupt: wrong/missing header, empty (0-byte) file, wrong field count, non-numeric/non-positive/duplicate id, unknown status, undecodable field, field violating the validator's rules (blank, over 200 chars), or two books with the same normalized Title+Author. On any failure the loader throws `StorageException(kind=UNREADABLE|CORRUPT|UNWRITABLE|IN_USE)` and **performs no write, rename, truncate or delete on the data file**.
- **Single-instance lock (F-01):** `load()` first creates the data directory if absent, then opens `books.dat.lock` (created if absent; never `books.dat`) and takes an exclusive `FileChannel.tryLock()` held until `close()` or process exit. If the lock cannot be obtained (another instance, even on a different port, already uses this data file; or `OverlappingFileLockException` inside one JVM) `load()` throws `StorageException(kind=IN_USE)`, C1 exits with code 4, and nothing is written. `close()` releases the lock so close-and-restart on the same file works in one JVM (tests). The lock file is empty, never read, and never treated as data.
- **Startup writability check:** the data directory is created if absent (the directory only, never the file); a probe temp file is created and deleted in that directory; if the data file exists, `Files.isWritable` must be true. The data file itself is never opened for writing during this check.
- **Save algorithm:** write the full content to `books.dat.tmp` in the same directory, `force()` it to disk, then `Files.move(tmp, file, ATOMIC_MOVE, REPLACE_EXISTING)`; a crash mid-save leaves the previous file intact. If the move fails with an I/O error (notably Windows `AccessDeniedException` when antivirus, backup or an editor briefly holds `books.dat`), `save` retries the whole tmp-write-plus-move up to 3 more times with 50 ms, 100 ms and 200 ms back-off (inside the service lock) before throwing `UNWRITABLE`; it never writes to `books.dat` directly (F-04). The directory entry is not fsynced (not portable on Windows), so after a power loss the file is always either the previous or the new complete version, never a partial one; the app promises no more than that. At 1,000 books the file is roughly 100 KB, so a full rewrite is well within NFR-05.
- **Error contract:** `save` throws `StorageException(UNWRITABLE)` on any I/O failure and deletes its temp file best-effort; it never reports success unless the move completed. Messages passed upward contain no stack traces; the path appears only in console output at startup, never in HTTP responses.

### C4 BookService
- **Purpose:** The application's single mutation and query authority; enforces rules in order and keeps the in-memory list consistent with disk.
- **Inputs:** raw strings from C6 (`title`, `author`, `status`, id).
- **Outputs:** `Result<T>` = success value or `AppError`; `list()` returns an immutable snapshot in insertion order.
- **Owned data:** in-memory `List<Book>` and `nextId`.
- **Serves:** FR-01..FR-08, FR-10, NFR-03, NFR-05.
- **Concurrency rule:** one `ReentrantLock` serializes all mutations, including their disk write. The committed state (immutable list plus `nextId`) is held in a `volatile` reference, so `list()` reads it without taking the lock and the dashboard never waits behind a disk write (F-06). A mutation does: validate, check duplicate, build the new list, **persist via C3, and only then swap the in-memory state** (persist-before-commit). If persist fails, memory is unchanged and `STORAGE_WRITE_FAILED` is returned, so memory and disk never diverge. The duplicate check and the append happen inside the same lock hold, so two simultaneous identical adds yield exactly one book.
- **Rules:** `addBook`: C5 validation (all field errors collected at once), duplicate check, new id = `nextId`, append. `updateStatus(id, status)`: validate status token, find book (else `BOOK_NOT_FOUND`), replace in place keeping position; setting the same status is a successful no-op write-free update (decision D8).
- **Error contract:** returns `AppError` with codes `VALIDATION_FAILED`, `DUPLICATE_BOOK`, `BOOK_NOT_FOUND`, `STORAGE_WRITE_FAILED`; throws nothing for expected failures.

### C5 BookValidator
- **Purpose:** Pure functions: normalization, field validation, duplicate key.
- **Rules:** `title` and `author` are trimmed (Java `String.strip()`); null or empty after trim is "required". Length is measured in Unicode code points after trimming; more than 200 is rejected. A trimmed Title or Author containing any ISO control character (`Character.isISOControl`, e.g. tab, newline, NUL) or an unpaired surrogate is rejected with the fixed messages "Title contains characters that are not allowed." / "Author contains characters that are not allowed." (F-03). Status: `null` or empty string defaults to `TO_READ` on add; otherwise the token must exactly equal one of `TO_READ`, `READING`, `FINISHED`. Duplicate key = `strip + toLowerCase(Locale.ROOT)` of title and author compared together (title key, author key).
- **Output:** list of `FieldError(field, message)` where field is `title`, `author` or `status`; messages are fixed strings such as "Title is required.", "Author is required.", "Title must be at most 200 characters.", "Status must be one of: To Read, Reading, Finished."
- **Serves:** FR-02, FR-03, FR-04, FR-05.
- **Error contract:** pure and total; never throws on any string input including null.

### C6 Web Layer
- **Purpose:** HTTP interface using the JDK's built-in `com.sun.net.httpserver.HttpServer` (module `jdk.httpserver`), bound to `InetAddress` `127.0.0.1` only, with a fixed pool of 4 worker threads.
- **Components:** `RequestGuard` (cross-cutting checks), `Router` (exact-match routes), handlers for the three routes in section 5.
- **Inputs:** HTTP requests; `BookService`; `HtmlRenderer`.
- **Outputs:** HTML responses (`text/html; charset=utf-8`) and `303` redirects.
- **Owned data:** none.
- **Serves:** FR-01, FR-02..FR-07, FR-09, FR-10, NFR-02.
- **RequestGuard (applied before routing; F-02, F-03):** (a) exactly one `Host` header must be present and equal one of `localhost:<port>`, `127.0.0.1:<port>`, `[::1]:<port>`, where `<port>` is the actual bound port (`server.getAddress().getPort()`, so port 0 in tests works); a missing or non-matching Host is `403 FORBIDDEN_ORIGIN` (blocks DNS rebinding); (b) for POST, an `Origin` header, if present, must be a well-formed `http://` origin whose host:port is in the same set; `Origin: null` or any other value is `403 FORBIDDEN_ORIGIN` (blocks cross-site form posts); if `Origin` is absent and `Sec-Fetch-Site` is present it must be `same-origin` or `none`, else 403 (non-browser clients such as the test `HttpClient` send neither); (c) the POST body is read through a bounded stream that stops after 16 KiB + 1 bytes regardless of `Content-Length` or chunked encoding, giving `413 PAYLOAD_TOO_LARGE` (a declared `Content-Length` above 16 KiB is rejected without reading); (d) POST `Content-Type` media type (case-insensitive, parameters such as `; charset=UTF-8` ignored) must be `application/x-www-form-urlencoded`, else `415 UNSUPPORTED_MEDIA_TYPE`; (e) the body is decoded with a strict UTF-8 decoder (`CodingErrorAction.REPORT`); malformed bytes or malformed percent-escapes yield `400 BAD_REQUEST`, never a silently substituted character.
- **Response headers on every response:** `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'`, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`.
- **Error contract:** every failure becomes an `AppError`, rendered by C7 into the dashboard page with the matching HTTP status. A catch-all maps unexpected exceptions to `500 INTERNAL_ERROR` with a generic message (details logged to the console, never sent to the client). The server keeps running after any request failure.

### C7 HtmlRenderer
- **Purpose:** Build the single page (dashboard + add form + inline CSS) as a string using only the JDK. Every dynamic value is HTML-escaped (`& < > " '`) at output.
- **Inputs:** book snapshot, optional `AppError`, optional success code, form values to repopulate.
- **Outputs:** HTML.
- **Page contents:** header; flash region (success: `<div role="status" data-flash="added|updated">`; failure: `<div role="alert" data-error-code="CODE">` listing the message and each field error); add form (Title, Author, Status select defaulting to To Read, `maxlength` hints of 200 as a convenience only, server remains authoritative); book table in insertion order with Title, Author, Status and, per row, a status select plus an "Update" button posting to `/books/{id}/status`; empty-state paragraph "Your shelf is empty. Add your first book above." when there are no books. No JavaScript, no external fonts/scripts/images, desktop layout only.
- **Serves:** FR-06, FR-10, NFR-04, NFR-05.
- **Error contract:** pure; escaping makes any stored text inert. Success flash codes come from a fixed allow-list (`added`, `updated`) mapped to fixed text, so the `msg` query parameter can never inject content.

### C8 Build & Packaging (Maven)
- **Purpose:** `pom.xml` for `com.readingshelf:reading-shelf`, `maven.compiler.release=17`, UTF-8 source encoding, all plugins pinned (section 7), `exec-maven-plugin` configured with `mainClass` so `mvn exec:java` works, `maven-jar-plugin` with `Main-Class` manifest and no dependencies to bundle (so a plain jar is runnable).
- **Serves:** NFR-01, FR-09.
- **Error contract:** build fails on any test failure or compile error; no profiles that skip tests.

### C9 Test Suite
- **Purpose:** Prove every requirement; see section 7 for tooling. Unit tests (`*Test.java`): `BookValidatorTest`, `BookStoreTest` (format round-trip, every corruption case asserting the file bytes are unchanged, missing file; "unwritable" simulated without relying on OS permissions or admin rights, by using a data path whose parent is a regular file and a data path that is a directory; a second `FileBookStore` on the same file fails with `IN_USE` leaving bytes unchanged; save retry/exhaustion via the `FileMover` seam forced to throw `AccessDeniedException` N times) (F-01, F-04, F-05), `BookServiceTest` (rules, persist-before-commit using a failing store stub, concurrent duplicate adds), `HtmlRendererTest` (escaping, empty state). Integration tests (`*IntegrationTest.java`): start the real app via `Application.start(new AppConfig(0, @TempDir file))`, drive it with `java.net.http.HttpClient` (add, validation failures, duplicates, 9 status transitions, 404, restart persistence by closing and restarting on the same temp file, port-in-use by binding a second instance to the first's port, loopback binding assertion, Host/Origin rejection including `Origin: null` and missing Host, chunked body over 16 KiB gives 413, malformed UTF-8 gives 400, HTTP-level 500 `STORAGE_WRITE_FAILED` via `Application.start(config, failingStore)`, a second instance on the same data file and same port exits 2 while on a different port exits 4, 1,000-book timing under 1 s).
- **Isolation (NFR-06):** tests use only the explicit `AppConfig` constructor and `@TempDir`; no test calls `fromEnvironment()` except `AppConfigTest`, which uses injected property/env maps rather than the real ones.
- **Serves:** NFR-03, NFR-05, NFR-06 and verifies all FR/NFR.
- **Error contract:** tests fail loudly; no test may write outside its temp dir.

## 5. Interfaces & Contracts

The only interface is HTTP on `127.0.0.1:<port>` (default URL `http://localhost:8080/`). It is browser-first: HTML forms, no JSON API. Form encoding: `application/x-www-form-urlencoded`, UTF-8.

### Routes

| Method & path | Request | Success | Failures |
|---|---|---|---|
| `GET /` | optional `msg=added` or `msg=updated` | `200` dashboard HTML (with flash if `msg` in allow-list; unknown `msg` ignored) | `403`, `500` |
| `POST /books` | form: `title`, `author`, `status` (optional) | `303` to `/?msg=added` | `400 VALIDATION_FAILED`, `400 BAD_REQUEST`, `409 DUPLICATE_BOOK`, `403`, `413`, `415`, `500 STORAGE_WRITE_FAILED` |
| `POST /books/{id}/status` | form: `status` ; `{id}` positive integer | `303` to `/?msg=updated` | `400 VALIDATION_FAILED` (bad status), `400 BAD_REQUEST`, `404 BOOK_NOT_FOUND` (unknown or non-numeric id), `403`, `413`, `415`, `500 STORAGE_WRITE_FAILED` |
| any other path | | | `404 ROUTE_NOT_FOUND` |
| wrong method on a known path | | | `405 METHOD_NOT_ALLOWED` with `Allow` header |

All failure responses are the dashboard page (current books still shown, add-form values repopulated where relevant) with the HTTP status above and one error region. This keeps the user in context (FR-10).

### Standard error envelope (`AppError`)

One shape for every failure, internally and as rendered:

```
AppError {
  code:        string   // from the list below
  message:     string   // fixed, user-safe text
  fieldErrors: [ { field: "title"|"author"|"status", message: string } ]   // may be empty
}
```

Rendered as `<div role="alert" data-error-code="{code}">` containing `message` and a list of `fieldErrors`. HTTP status is derived from `code` by one mapping table.

| Code | HTTP | Meaning / sample message |
|---|---|---|
| `VALIDATION_FAILED` | 400 | "Please correct the highlighted fields." + field errors (FR-02/03/04) |
| `DUPLICATE_BOOK` | 409 | "A book with this title and author is already on your shelf." (FR-05) |
| `BOOK_NOT_FOUND` | 404 | "That book was not found." (FR-07) |
| `ROUTE_NOT_FOUND` | 404 | "Page not found." |
| `METHOD_NOT_ALLOWED` | 405 | "That action is not allowed here." |
| `FORBIDDEN_ORIGIN` | 403 | "Request rejected: this app only accepts requests from its own page on localhost." |
| `BAD_REQUEST` | 400 | "The submitted form could not be read." (malformed UTF-8 or percent-escapes) |
| `PAYLOAD_TOO_LARGE` | 413 | "The submitted data is too large." |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | "Unsupported form encoding." |
| `STORAGE_WRITE_FAILED` | 500 | "Your change could not be saved, so it was not applied. Check that the data folder is writable and try again." |
| `INTERNAL_ERROR` | 500 | "Something went wrong. Please try again." |

Success feedback (not errors): `added` = "Book added.", `updated` = "Reading status updated."

### Data shapes
- `Book`: `id` (positive long, assigned by the service, never reused within a file's life), `title` and `author` (trimmed, 1-200 code points), `status` (`ReadingStatus`).
- Form tokens for status: `TO_READ`, `READING`, `FINISHED`; displayed labels "To Read", "Reading", "Finished".
- Persistent file: see C3.

## 6. Data Flow & Sequence Logic

### 6.1 Startup (FR-08, FR-09, FR-11, NFR-02)
1. C1 builds `AppConfig` (C2). Invalid config: print message, exit 3.
2. C1 creates the `HttpServer` and binds it to `127.0.0.1:<port>` without starting it. `BindException`: print "Port <port> is already in use. Set shelf.port (or SHELF_PORT) to a different port." and exit 2; nothing else has been touched, so FR-09 holds even if the second instance shares the data file (F-01).
3. C1 calls `BookStore.load()` (C3), which first takes the single-instance lock (held by another instance: message, exit 4), then loads. File missing: empty list, next id 1. File present: strict parse. Unreadable/corrupt/unwritable: print a message stating the problem and that the file was not modified; exit 1 (no server started, no write attempted).
4. C1 creates `BookService` with the loaded list and `nextId = max(id)+1`.
5. C1 starts request handling (`server.start()`). On any failure in steps 3-4 the bound socket is closed before exit, and no request has been handled.
6. Print the running URL and data-file path; main thread waits. Shutdown hook stops the server.

### 6.2 Add a book (FR-01..FR-05, FR-08, FR-10)
```mermaid
sequenceDiagram
    participant B as Browser
    participant W as C6 Web (guard+handler)
    participant S as C4 BookService
    participant V as C5 Validator
    participant D as C3 BookStore
    B->>W: POST /books (title, author, status)
    W->>W: guard: Host, Origin, size, content-type
    W->>S: addBook(title, author, status)
    S->>S: lock
    S->>V: validate + normalize
    alt invalid
        S-->>W: AppError VALIDATION_FAILED (field errors)
    else duplicate key exists
        S-->>W: AppError DUPLICATE_BOOK
    else ok
        S->>D: save(list + new book)
        alt save fails
            S-->>W: AppError STORAGE_WRITE_FAILED (memory unchanged)
        else saved
            S->>S: commit new list, nextId++
            S-->>W: Book
        end
    end
    S->>S: unlock
    W-->>B: 303 /?msg=added  OR  4xx/5xx dashboard with error region
```

### 6.3 Update status (FR-07, FR-08, FR-10)
1. Guard passes; handler parses `{id}`; a non-numeric, non-positive or long-overflowing id (`NumberFormatException` is caught) yields `BOOK_NOT_FOUND` (404) (F-09).
2. `BookService.updateStatus`: lock; validate status token (else `VALIDATION_FAILED`, 400, data unchanged); look up id (else `BOOK_NOT_FOUND`, 404); build new list with the book's status replaced in place; `BookStore.save`; on success commit; on failure `STORAGE_WRITE_FAILED` and memory unchanged.
3. Success: `303 /?msg=updated`; the dashboard shows the new status for that book only.

### 6.4 View dashboard (FR-06)
`GET /` -> guard -> `BookService.list()` snapshot (insertion order) -> `HtmlRenderer` -> `200`. Empty snapshot renders the empty-state message instead of the table. No disk access on reads.

### 6.5 Failure flows summary
- **Malformed input:** C5/C4 return `VALIDATION_FAILED` with every offending field named; nothing persisted; HTTP 400; form values repopulated.
- **Duplicate:** `DUPLICATE_BOOK`, 409, nothing persisted.
- **Not found:** `BOOK_NOT_FOUND`, 404, nothing changed.
- **Persistence failure at runtime:** `STORAGE_WRITE_FAILED`, 500; in-memory state unchanged so a later retry is consistent; the previous file is intact thanks to atomic replace.
- **Hostile request (bad Host/Origin, oversize, wrong type):** rejected in the guard before any service call.
- **Startup failures:** see 6.1 (exit codes 1, 2, 3).

## 7. Technology Stack Selection

**Preference applied (architecture-agent rule):** `mandated` for Java 17 and Maven (requirements.md section 2). Both can satisfy every requirement, so no stop-and-ask was needed. Frameworks: `None` given, so chosen here per `standards/TechStack.md`. **Local Application Profile: applied.**

| Concern | Choice | Fit / justification | Req IDs |
|---|---|---|---|
| Language/runtime | Java 17 (mandated), `maven.compiler.release=17` | Mandated; LTS | NFR-01 |
| Build tool | Maven (mandated), 3.9.9 or newer 3.9.x documented as the supported runtime | Mandated; plugin versions pinned in the pom | NFR-01 |
| HTTP server | JDK built-in `com.sun.net.httpserver.HttpServer` (`jdk.httpserver`), no dependency | Standard library first (criterion 2). Supports explicit loopback bind, injectable port incl. 0, fails with `BindException` on a used port. Adequate for one local user and 1,000 books. | FR-09, NFR-02, NFR-05, NFR-06 |
| UI | Server-rendered HTML5 + inline CSS, plain forms, no JS, no frontend toolchain | Smallest surface, works in Chrome/Edge/Firefox, no external assets, no JSON parser needed | FR-06, FR-10, NFR-04 |
| Persistence | Single UTF-8 text file (`READING-SHELF-DATA v1`, tab-separated, URL-encoded text fields), atomic replace via `java.nio.file` | Standard library only; human-inspectable; no parsing library; strict validation detects corruption; insertion order = line order. Chosen over a JSON library (extra dependency, lenient parsing risk) and an embedded DB (disproportionate for 1,000 rows). | FR-08, FR-11, NFR-03, NFR-05 |
| Data location | `<user.home>/.reading-shelf/books.dat`, overridable via `shelf.data` / `SHELF_DATA` | Outside source/resource/test dirs and repo (profile rule); per-user; no `.gitignore` entry needed | FR-08, FR-11, NFR-06 |
| Config | System properties then env vars then defaults; port default 8080; bind address fixed to 127.0.0.1 | Works identically for `mvn exec:java -Dshelf.port=9090` and `java -Dshelf.port=9090 -jar ...`; no config-file parser | FR-09, NFR-02, NFR-06 |
| Start commands | `mvn exec:java` (exec plugin with `mainClass`); or `mvn package` then `java -jar target/reading-shelf-1.0.0-SNAPSHOT.jar` (same on Windows and Unix-like; Windows paths use the same forward-slash form in PowerShell) | Both options required by FR-09; jar has no dependencies so is runnable as is | FR-09 |
| Test framework | JUnit Jupiter (test scope) + `java.net.http.HttpClient` for integration; no mocking library (hand-written stubs) | Boring and standard; the only third-party dependency; no Mockito/Testcontainers needed | NFR-03, NFR-05, NFR-06 |
| Test naming | Unit: `*Test.java`; integration: `*IntegrationTest.java` (also matched by Surefire's default `*Test` pattern, so `mvn test` runs both) | Idiomatic for Java+JUnit; single Surefire, no Failsafe | NFR-06 |
| Logging | `System.out`/`System.err` single-line messages; `java.util.logging` not configured | No dependency; nothing sensitive is logged | FR-09, FR-11 |

### Pinned versions

| Item | Pinned version | Purpose |
|---|---|---|
| org.junit.jupiter:junit-jupiter | 5.13.4 (test scope) | Tests |
| maven-compiler-plugin | 3.14.0 | Compile with `release` 17 |
| maven-surefire-plugin | 3.5.3 | Run tests |
| maven-jar-plugin | 3.4.2 | Runnable jar manifest |
| maven-resources-plugin | 3.3.1 | Default lifecycle plugin, pinned to satisfy the "no unpinned plugin" rule |
| maven-clean-plugin | 3.4.0 | Same reason (`mvn clean`) |
| exec-maven-plugin (org.codehaus.mojo) | 3.5.0 | `mvn exec:java` |

Runtime dependencies: **none**. Note: online version confirmation was unavailable when drafting (search tool errored); the versions above are known released versions, and the Implementation stage must confirm they resolve from Maven Central (see R4).

Rejected options: Spring Boot / Javalin / Jetty (dependency weight, unnecessary for scope); Jackson/Gson (no JSON needed); SQLite/H2 (overkill, native/extra dependency); a JavaScript SPA (toolchain and JSON API with no benefit).

## 8. Error Handling & Security Considerations

### Failure-mode table

| Failure | Required behavior | Reqs |
|---|---|---|
| Blank / whitespace-only Title and/or Author | No record; 400; message names each missing field; form repopulated | FR-02, FR-10 |
| Title/Author > 200 code points (201 rejected, 200 accepted) | No record; 400; message names field and limit | FR-03 |
| Status missing on add | Defaults to To Read | FR-04 |
| Status not one of the three tokens (add or update) | 400; data unchanged | FR-04 |
| Case-insensitive Title+Author duplicate (also concurrent) | 409 `DUPLICATE_BOOK`; one book only; same title with different author accepted | FR-05 |
| Update unknown / non-numeric id | 404 `BOOK_NOT_FOUND`; nothing changed | FR-07 |
| Backward status move | Allowed | FR-07 |
| Empty collection | Empty-state message instead of table | FR-06 |
| Port in use | Exit 2, message names the port; no fallback; no "running" message | FR-09 |
| Invalid port/data config | Exit 3 with message | FR-09 |
| Data file unreadable | Exit 1 with message; file untouched | FR-11 |
| Data file corrupt (any rule in C3, including empty file) | Exit 1 with message; bytes unchanged | FR-11, NFR-03 |
| Data file/dir unwritable at startup | Exit 1 with message; data file untouched | FR-11 |
| Data file already in use by another running instance (any port) | Exit 4 with message; data file untouched; no lost updates | FR-11, NFR-03 |
| Control characters / unpaired surrogates in Title or Author | 400 `VALIDATION_FAILED` naming the field; nothing persisted | FR-02, NFR-03 |
| Malformed UTF-8 or percent-escape in form body | 400 `BAD_REQUEST`; nothing persisted | FR-10, NFR-03 |
| Atomic move briefly denied (Windows file held by another program) | Up to 3 retries with back-off, then 500 `STORAGE_WRITE_FAILED`; memory and old file unchanged | NFR-03, FR-10 |
| No data file (first run) | Start empty; file created on first successful add | FR-11 |
| Disk write fails at runtime | 500 `STORAGE_WRITE_FAILED`; memory and old file unchanged; app keeps running | NFR-03, FR-10 |
| Crash/kill during save | Old file intact (atomic replace); stale `.tmp` is overwritten on next save | NFR-03 |
| Bad or missing Host, cross-origin POST, `Origin: null` | 403 `FORBIDDEN_ORIGIN`; no state change | NFR-02 |
| Oversize body / wrong content type | 413 / 415 | NFR-02 |
| Unknown route / wrong method | 404 / 405 | FR-10 |
| Unexpected exception in a handler | 500 `INTERNAL_ERROR`, generic text; server continues | FR-10 |

### Security and validation rules
- **Network binding:** the server socket is bound to `127.0.0.1` only; there is no option to bind elsewhere. No authentication (per NFR-02).
- **Browser-origin protection:** Host allow-list (DNS rebinding) and Origin check on POST (cross-site request forgery from other pages) because a localhost service is otherwise writable by any web page the user visits. No tokens/sessions are needed. `Origin: null`, a missing Host and a hostile `Sec-Fetch-Site` are rejected, and the request body is read through a bounded stream (F-02).
- **Input validation:** server-side only authority; trimming, length, and status allow-list in C5; body size and content type limits in C6; ids parsed as positive longs.
- **Output encoding:** every dynamic value HTML-escaped in C7; strict CSP forbids script execution entirely; flash text comes from a fixed allow-list.
- **Persistence safety:** text fields URL-encoded in the file (no record/field injection); strict load; atomic save; startup probe never writes to the data file. An exclusive lock file prevents a second app instance (any port) from overwriting this instance's data (F-01); control characters and malformed UTF-8 are rejected before they can reach the file (F-03).
- **Secrets:** none exist; no credentials, tokens or keys in code, config or logs.
- **Safe errors:** responses carry only fixed messages; no stack traces, class names or file paths; paths appear only in local console output at startup.
- **Data protection:** the data file inherits the user's profile-directory permissions; no extra encryption (not required, personal non-sensitive data).

## 9. Assumptions, Risks & Open Questions

### Decisions not forced by the requirements

| # | Decision | Rationale |
|---|---|---|
| D1 | JDK `HttpServer` + server-rendered HTML, no web framework or JSON | Standard-library-first, minimal dependencies, smallest attack surface; sufficient for one user and 1,000 books |
| D2 | Custom strict text file, not JSON or a database | No library needed; strictness gives reliable corruption detection (FR-11); trivial atomic rewrite |
| D3 | Data at `<user.home>/.reading-shelf/books.dat` | Outside repo and source dirs; survives `mvn clean`; per-user |
| D4 | Config via system properties then env vars; no CLI-argument parsing | Works with both start commands; minimal code. (Users of the jar pass `-Dshelf.port=...` before `-jar`.) |
| D5 | Full-file rewrite on every change, persist-before-commit under one lock | Simple and safe; ~100 KB at the 1,000-book ceiling |
| D6 | A 0-byte data file is treated as corrupt, not as empty | Honors "never overwrite a bad file"; the app never creates empty files itself, so an empty file signals external damage |
| D7 | Status "not supplied" = parameter absent or empty string | The select always submits a value, so this only matters for non-browser clients |
| D8 | Re-selecting the current status is a success with confirmation | Harmless and simpler than an extra error; FR-07 allows any to any |
| D9 | Trim and store Title/Author trimmed; lengths in code points; duplicate key uses `toLowerCase(Locale.ROOT)` | Matches FR-02/FR-05 "after trimming"; locale-independent behavior |
| D10 | Host/Origin guard and CSP | Localhost web apps are reachable by hostile web pages; cheap to prevent |
| D11 | Failure responses re-render the dashboard with the HTTP status code, not a separate error page | Keeps the user in context (FR-10) and gives one rendering path for the single `AppError` envelope |
| D12 | Book ids are positive longs assigned as `max+1` on load and incrementing after; ids appear in URLs | Stable per-book identity needed for FR-07 without exposing array positions |
| D13 | Surefire only, `*IntegrationTest` named files run in `mvn test` | One plugin; sufficiently fast; avoids Failsafe |
| D14 | (Design review) Bind socket first, then take instance lock and load, then start serving; new exit code 4 | Prevents lost updates between instances while keeping the FR-09 port message (F-01) |
| D15 | (Design review) Control characters and malformed UTF-8 are rejected, not sanitized | Lossless file format and safe output; a visible rejection is preferable to silent alteration (F-03). The user may veto |
| D16 | (Design review) Reads use a volatile snapshot; save retries on transient move failure | Dashboard never blocked by disk I/O; tolerates Windows file-holding programs (F-04, F-06) |

### Risks

| # | Risk | Mitigation |
|---|---|---|
| R1 | `localhost` may resolve to `::1` first while the server listens on `127.0.0.1` only; some browsers try IPv6 first | Chrome, Edge and Firefox fall back to IPv4 automatically; verified manually in NFR-04 check. Binding both loopbacks was rejected to keep one socket. |
| R2 | `com.sun.net.httpserver` is a JDK-supported but non-Java-SE-specified API | It is exported by the standard `jdk.httpserver` module and stable since Java 6; present in every common Java 17 distribution. Verify on the user's JDK at implementation. |
| R3 | Edits to the data file by other programs while running are not detected | Single-user app; documented limitation. A second instance of this app is prevented by the instance lock (F-01) |
| R4 | Pinned versions could not be confirmed online during this stage | Implementation verifies resolution from Maven Central and reports any change for approval before use (per TechStack: version changes are logged) |
| R5 | `mvn exec:java` runs inside Maven's JVM; Ctrl+C is the stop mechanism | Shutdown hook closes the server; documented in the README by the implementation stage |
| R6 | NFR-04 browser compatibility cannot be fully automated | Plain HTML/CSS reduces risk; manual check in the three browsers recorded at Verify |
| R7 | Whole-file rewrite makes any save fail loudly but cannot recover from disk-full mid-use | Failure is reported and memory stays consistent; user can retry after freeing space |

### Open Questions
None. (Design choices above are recorded as decisions; the user may veto any at approval.)

## 10. Change Log

| Date | Finding ID | Change |
|---|---|---|
| 2026-12-13 | n/a | Initial authoring by architecture-agent (Draft) |
| 2026-12-13 | F-01 | Single-instance lock file `books.dat.lock` (C3), `IN_USE` kind, exit code 4 (C1), startup order changed to bind-then-lock/load-then-start (C1, diagram, 6.1), tests, failure table, D14, R3, matrix FR-09/NFR-03 |
| 2026-12-13 | F-02 | RequestGuard hardened: required Host on actual bound port, `Origin: null`, Sec-Fetch-Site, bounded body read, Content-Type parameters (C6, section 8, failure table, tests) |
| 2026-12-13 | F-03 | Strict UTF-8 decode (`BAD_REQUEST` 400 added to error table and routes), C5 rejects control characters/unpaired surrogates, C3 round-trip check, D15, matrix NFR-03 |
| 2026-12-13 | F-04 | `save` retry with back-off on move failure, honest durability statement, `FileMover` seam (C3, failure table, D16) |
| 2026-12-13 | F-05 | `BookStore` interface, `Application.start(config, store)` overload, deterministic unwritable simulation and failing-store HTTP test (C1, C3, C9, matrix NFR-06) |
| 2026-12-13 | F-06 | Volatile snapshot for reads; `close()` uses `server.stop(2)` then releases lock (C4, C1, D16) |
| 2026-12-13 | F-07 | `AppConfig` absolutizes and normalizes `dataFile` (C2) |
| 2026-12-13 | F-08 | Domain types and `AppError` ownership clarified: package `domain` owned by C4, HTTP mapping owned by C6 (section 4 intro) |
| 2026-12-13 | F-09 | Id parsing catches overflow, mapped to 404 (6.3) |
