# Implementation Plan: Personal Reading Shelf Manager (SCRUM-193)

> **Status: APPROVED by the user on 2026-12-13.** Ready for Implementation (coverage is 100%, see section 6).

- **Inputs:** `requirements.md` (approved 2026-12-13), `architecture.md` (approved 2026-12-13, includes F-01..F-09 revisions), `design-review.md` (approved 2026-12-13).
- **Date:** 2026-12-13
- **Author stage:** Stage 4, planning-agent.

## 1. Overview & Implementation Strategy

Build bottom-up, one small reviewable unit per task (one approval and one commit each), with each task's unit tests in the same task so no layer is "Done" without passing tests:

1. Build foundation (pom, pinned versions verified to resolve).
2. Dependency-free types: domain model (T-02), `AppConfig` (T-03), validator (T-04).
3. Persistence: store interface and file codec (T-05), load and lock (T-06), atomic save (T-07).
4. Business logic: `BookService` (T-08).
5. Web layer: renderer (T-09), guard and error mapping (T-10), form reading (T-11), router, handlers and server (T-12).
6. Composition: `Application` / `Main` with startup order and exit codes (T-13).
7. End-to-end integration tests grouped by concern (T-14..T-17).
8. Docs, packaging check, manual smoke check (T-18, T-19).

Conventions (from `architecture.md`):
- Package root `com.readingshelf`; domain in `com.readingshelf.domain`. Zero runtime dependencies; JUnit Jupiter 5.13.4 is the only dependency (test scope), added in T-01.
- Unit tests `*Test.java`, integration tests `*IntegrationTest.java`, both run by `mvn test` (Surefire only).
- Tests use only `new AppConfig(0, @TempDir path)`; no test touches the real data file or port 8080 (NFR-06).
- Every task ends with `mvn test` green. Pinned versions: any change to them must be reported and approved (R4).
- The implementation agent may append notes to a task but must not reorder tasks without flagging it to the user.

## 2. Dependency Graph

```mermaid
graph TD
    T01[T-01 Maven build setup]
    T02[T-02 Domain types]
    T03[T-03 AppConfig]
    T04[T-04 BookValidator]
    T05[T-05 BookStore interface + file codec]
    T06[T-06 FileBookStore lock + strict load]
    T07[T-07 FileBookStore atomic save + retry]
    T08[T-08 BookService]
    T09[T-09 HtmlRenderer]
    T10[T-10 RequestGuard + error mapping]
    T11[T-11 Form body reader]
    T12a[T-12a Router + handlers, pure logic]
    T12b[T-12b WebServer + JDK adapter + smoke test]
    T13[T-13 Application + Main]
    T14[T-14 Integration: core flows]
    T15[T-15 Integration: persistence and startup]
    T16[T-16 Integration: security and failures]
    T17[T-17 Performance + isolation]
    T18[T-18 README + packaging]
    T19[T-19 Manual smoke check]

    T01 --> T02
    T01 --> T03
    T02 --> T04
    T02 --> T05
    T04 --> T05
    T05 --> T06
    T06 --> T07
    T04 --> T08
    T05 --> T08
    T02 --> T09
    T02 --> T10
    T10 --> T11
    T08 --> T12a
    T09 --> T12a
    T10 --> T12a
    T11 --> T12a
    T12a --> T12b
    T03 --> T13
    T07 --> T13
    T12a --> T13
    T12b --> T13
    T13 --> T14
    T14 --> T15
    T14 --> T16
    T14 --> T17
    T13 --> T18
    T17 --> T18
    T15 --> T19
    T16 --> T19
    T18 --> T19
```

No cycles; every dependency points to a lower-numbered task.

## 3. Task Order Summary

| Task ID | Description | Depends on | Status |
|---|---|---|---|
| T-01 | Maven build setup, pinned versions, smoke test | None | [x] Done |
| T-02 | Domain types (`ReadingStatus`, `Book`, `AppError`, `FieldError`, `Result`) | T-01 | [x] Done |
| T-03 | `AppConfig` and `ConfigException` | T-01 | [x] Done |
| T-04 | `BookValidator` | T-02 | [x] Done |
| T-05 | `BookStore` interface, `StorageException`, `LoadResult`, strict file codec | T-02, T-04 | [x] Done |
| T-06 | `FileBookStore`: instance lock, writability probe, strict load | T-05 | [x] Done |
| T-07 | `FileBookStore.save`: atomic replace, retry, `FileMover` seam | T-06 | [x] Done |
| T-08 | `BookService`: rules, persist-before-commit, volatile snapshot | T-04, T-05 | [x] Done |
| T-09 | `HtmlRenderer` | T-02 | [x] Done |
| T-10 | `RequestGuard` and `HttpErrorMapping` (code to status, headers) | T-02 | [x] Done |
| T-11 | `FormBodyReader`: bounded read, strict UTF-8, form parsing | T-10 | [x] Done |
| T-12a | `Router` and handlers, pure logic, no sockets (split from T-12, user-approved 2026-12-13) | T-08, T-09, T-10, T-11 | [x] Done |
| T-12b | `WebServer` and JDK `HttpServer` adapter, smoke test (split from T-12, user-approved 2026-12-13) | T-12a | [x] Done 2026-12-13 |
| T-13 | `Application`, `RunningApp`, `Main`: startup order, exit codes, shutdown | T-03, T-07, T-12a, T-12b | [x] Done |
| T-14 | Integration tests: core add/list/update flows, flash and error rendering | T-13 | [x] Done |
| T-15 | Integration tests: persistence, bad storage, port and instance conflicts | T-14 | [x] Done |
| T-16 | Integration tests: guard, hostile input, failing store, routing errors | T-14 | [x] Done |
| T-17 | Performance test (1,000 books) and test-isolation guard | T-14 | [x] Done |
| T-18 | README and packaging/start-command verification | T-13, T-17 | [x] Done |
| T-19 | Manual smoke check in Chrome, Edge, Firefox (record results) | T-15, T-16, T-18 | [x] Done 2026-12-13 (browser evidence user-reported) |

Immediately startable: **T-01** only. After T-01 is Done, T-02 and T-03 can start in parallel.

## 4. Detailed Task Breakdown

Paths: production `src/main/java/com/readingshelf/...`, tests `src/test/java/com/readingshelf/...`.

### T-01 Maven build setup
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `pom.xml`, `src/test/java/com/readingshelf/BuildSmokeTest.java`, and appended `*.iml`, `.classpath`, `.project`, `.settings/` to the existing `.gitignore` (it already ignored `target/`, `.idea/`, `.vscode/`; the existing content was kept). `mvn -B clean test`: BUILD SUCCESS, Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 (JDK 18.0.1.1, Maven 3.8.6, `release` 17). Resolved from Central: junit-jupiter 5.13.4 (api/params/engine 5.13.4, platform 1.13.4), compiler 3.14.0, surefire 3.5.3, jar 3.4.2 (pinned, not exercised by `test`), resources 3.3.1, clean 3.4.0, exec 3.5.0 (pinned, in effective pom). `help:effective-pom` shows all plugins used by the build lifecycle pinned; only Maven super-POM defaults for phases not run here (install 2.4, deploy 2.7, site 3.3, antrun/assembly/dependency/release) remain at Maven 3.8.6 defaults; they are outside T-01's pinned list and not used by `mvn test`. `dependency:tree` (unpinned diagnostic, dependency-plugin 2.8) shows only junit-jupiter at test scope: no runtime dependencies. No deviations from the plan.
- **Description:** Create `pom.xml` for `com.readingshelf:reading-shelf:1.0.0-SNAPSHOT`: `maven.compiler.release=17`, UTF-8 encoding, JUnit Jupiter test dependency, all plugins pinned per architecture section 7, `exec-maven-plugin` with `mainClass` `com.readingshelf.Main`, `maven-jar-plugin` with `Main-Class` manifest, no profiles that skip tests. Add `.gitignore` (`target/`, IDE files). Add a smoke test proving the toolchain (Java 17+, `jdk.httpserver` module present, R2). `Main` does not exist yet; `exec:java` is only configured here and exercised in T-13/T-18.
- **Dependencies / Blocked by:** None (startable now).
- **Requirement IDs:** NFR-01, FR-09 (start-command configuration).
- **Architecture components:** C8, C9 (test tooling).
- **Production files:** `pom.xml`, `.gitignore`.
- **Test files:** `src/test/java/com/readingshelf/BuildSmokeTest.java`.
- **New pinned dependencies:** `org.junit.jupiter:junit-jupiter` 5.13.4 (test); plugins: maven-compiler-plugin 3.14.0, maven-surefire-plugin 3.5.3, maven-jar-plugin 3.4.2, maven-resources-plugin 3.3.1, maven-clean-plugin 3.4.0, exec-maven-plugin 3.5.0. All are already justified in `architecture.md` section 7.
- **Acceptance criteria:**
  - `mvn -B clean test` succeeds and the pinned versions all resolve from Maven Central. The agent reports the exact resolved versions; if any version fails to resolve, work stops and the proposed replacement goes to the user for approval and is logged in `standards/TechStack.md` (R4).
  - Effective compiler `release` is 17; `mvn -B help:effective-pom` (or build output) shows no unpinned plugin versions.
  - `BuildSmokeTest` passes (runtime feature version at least 17; `com.sun.net.httpserver.HttpServer` loadable).
  - No runtime dependency exists in the pom.

### T-02 Domain types
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created in `src/main/java/com/readingshelf/domain/`: `ReadingStatus`, `Book`, `FieldError`, `ErrorCode` (11 codes, no HTTP status), `AppError` (defensive `List.copyOf`, null list becomes empty, `of(code, message)` factory), `Result` (sealed interface with `Success`/`Failure` records). Tests in `src/test/java/com/readingshelf/domain/`: `ReadingStatusTest` (6), `ResultTest` (6), `AppErrorTest` (9, also covers `Book` and `FieldError` null-rejection and immutability). `mvn -B clean verify`: BUILD SUCCESS, Tests run: 23, Failures: 0, Errors: 0, Skipped: 0 (2 BuildSmokeTest + 21 new). Approved deviations: `ReadingStatus.parse` returns `Optional<ReadingStatus>`; extra `AppErrorTest` file added. Note: an initial pattern-matching `switch` test failed to compile on release 17 (preview feature), so it was replaced with a sealed/instanceof test; no production impact.
- **Description:** Immutable domain types in `com.readingshelf.domain`: `ReadingStatus` (`TO_READ`, `READING`, `FINISHED`; labels "To Read", "Reading", "Finished"; strict token parse returning empty/null for unknown), `Book` record, `FieldError(field, message)`, `AppError(code, message, fieldErrors)` with the error-code enum (all 11 codes from architecture section 5; no HTTP status here, F-08), and `Result<T>` (success or `AppError`).
- **Dependencies / Blocked by:** T-01.
- **Requirement IDs:** FR-04, FR-10 (shared envelope), FR-01.
- **Architecture components:** domain types owned by C4 (F-08).
- **Production files:** `domain/ReadingStatus.java`, `domain/Book.java`, `domain/FieldError.java`, `domain/AppError.java`, `domain/ErrorCode.java`, `domain/Result.java`.
- **Test files:** `domain/ReadingStatusTest.java`, `domain/ResultTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** token parsing accepts exactly the three tokens (case-sensitive, no trimming) and rejects everything else including null; labels correct; `AppError` and `Book` are immutable (defensive list copy); `domain` package contains no HTTP status knowledge; tests pass.

### T-03 AppConfig
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `config/AppConfig.java` (`record AppConfig(int port, Path dataFile)`, `DEFAULT_PORT = 8080`; canonical constructor requires non-null path, makes it absolute and normalized, reads no property/env, accepts port 0, no range check; `fromEnvironment()` delegates to `fromEnvironment(Map, Map)` using system properties and `System.getenv()`), `config/ConfigException.java` (checked), and `AppConfigTest` (24 test executions: 14 methods, parameterized ones expanded). Rules implemented as approved: property > env > default; port ASCII digits only and 1..65535 (overlong digits rejected); present-but-blank value is set and invalid (no fall-through); blank data path, missing/blank `user.home` when the default is needed, and `InvalidPathException` all raise `ConfigException`; messages name the setting and value. No bind-address member. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 47, Failures: 0, Errors: 0, Skipped: 0 (23 prior + 24 new). No deviations from the plan; approved interpretations 1-5 applied.
- **Description:** `AppConfig` (port, absolute-normalized data file) with public constructor for tests (port 0 allowed), and `fromEnvironment` resolving `shelf.port`/`shelf.data` then `SHELF_PORT`/`SHELF_DATA` then defaults (8080, `<user.home>/.reading-shelf/books.dat`). The resolver takes injectable property and environment maps so tests never read real ones. `ConfigException` for non-numeric/out-of-range port (1-65535) or blank data path. Bind address is fixed and not configurable.
- **Dependencies / Blocked by:** T-01.
- **Requirement IDs:** FR-09, FR-08, NFR-06, NFR-02 (no configurable bind address).
- **Architecture components:** C2.
- **Production files:** `config/AppConfig.java`, `config/ConfigException.java`.
- **Test files:** `config/AppConfigTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** precedence property > env > default verified; port 0 accepted only by the explicit constructor path (not by `fromEnvironment`); ports 0, 65536, "abc", blank rejected by `fromEnvironment`; relative `books.dat` becomes absolute with non-null parent (F-07); the explicit constructor reads no property or env; tests pass.

### T-04 BookValidator
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created in `src/main/java/com/readingshelf/service/`: `ValidationResult` (record `title, author, status, errors`; `List.copyOf` in the compact constructor; `isValid()`), `BookValidator` (final, private constructor, static pure functions; `MAX_LENGTH = 200`, `STATUS_MESSAGE`, `validate(title, author, status)`, `duplicateKey(title, author)`). Rules as approved: strip first (null becomes ""), required, then control character/unpaired surrogate check (before length), then code-point length over 200; at most one error per field, ordered title, author, status; status null/"" becomes `TO_READ`, otherwise strict `ReadingStatus.parse` (status is null in the result when invalid). Leading/trailing control whitespace is stripped and accepted; control characters in the middle are rejected. No update-path status check (left to T-08). Tests: `BookValidatorTest`, 31 methods, 51 executions with parameterized cases expanded. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 98, Failures: 0, Errors: 0, Skipped: 0 (47 prior + 51 new). No deviations from the plan; no pom change.
- **Description:** Pure validation and normalization: strip, required, max 200 code points (200 ok, 201 rejected), reject ISO control characters and unpaired surrogates with the fixed messages, status default (null/empty to `TO_READ`) and allow-list, duplicate key (`strip` + `toLowerCase(Locale.ROOT)` for title and author). Collects all field errors at once. Total: never throws, including on null.
- **Dependencies / Blocked by:** T-02.
- **Requirement IDs:** FR-02, FR-03, FR-04, FR-05 (key), NFR-03 (control chars).
- **Architecture components:** C5.
- **Production files:** `service/BookValidator.java`, `service/ValidationResult.java` (or equivalent).
- **Test files:** `service/BookValidatorTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** blank, whitespace-only, both blank (two field errors), tab/newline/NUL, lone surrogate, emoji (surrogate pair, counts as 1 code point), 200/201 boundaries, status defaults and invalid tokens, key equality for "Dune"/"dune" and difference for different author; messages match architecture text exactly; tests pass.

### T-05 BookStore interface and file codec
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created in `src/main/java/com/readingshelf/storage/`: `BookStore` (extends `AutoCloseable`; `load`, `save`, non-throwing `close`), `LoadResult` (record, `List.copyOf`), `StorageException` (final, `Kind` UNREADABLE/CORRUPT/UNWRITABLE/IN_USE, two constructors, `kind()`), `BookFileCodec` (final, private constructor, pure; only `java.net`, `java.nio.charset`, `java.nio.ByteBuffer`, `java.util` imports). `decode` rules as approved: 0 bytes; strict UTF-8 via `CodingErrorAction.REPORT` (a BOM fails the header check); any CR or missing final LF; exact header; exactly 4 tab fields (blank line corrupt); id ASCII digits, positive, no overflow, no duplicate; status exact enum name; title/author must URL-decode and re-encode to the identical stored text (lowercase hex, raw non-ASCII, `%20`, bad UTF-8 and encoded surrogates all fail); then `BookValidator` must accept and stripped values must equal decoded values (padded values corrupt); duplicate normalized key corrupt. Header-only gives `LoadResult([], 1)`; otherwise max id + 1. Messages name the line number and rule only, never field content. Small addition within the approved "no overflow" intent: a highest id of `Long.MAX_VALUE` is CORRUPT because next id could not be allocated. Tests: `BookFileCodecTest`, 86 executions (parameterized cases expanded). `mvn -B clean verify`: BUILD SUCCESS, Tests run: 184, Failures: 0, Errors: 0, Skipped: 0 (98 prior + 86 new). No pom change, no new dependencies.
- **Description:** `BookStore` interface (`load()`, `save(List<Book>)`, `close()`), `LoadResult` (ordered books, next id), `StorageException` with kind `UNREADABLE|CORRUPT|UNWRITABLE|IN_USE`, and `BookFileCodec` implementing format v1 (`READING-SHELF-DATA v1` header, `id<TAB>STATUS<TAB>title<TAB>author`, URL-encoded UTF-8 fields, LF). Strict decode enforcing every corruption rule: bad/missing header, 0-byte, wrong field count, non-numeric/non-positive/duplicate id, unknown status, undecodable field, field not round-tripping, validator violations (blank, over 200), duplicate normalized Title+Author. Pure functions over bytes/strings; no file I/O.
- **Dependencies / Blocked by:** T-02, T-04.
- **Requirement IDs:** FR-08, FR-11, NFR-03.
- **Architecture components:** C3 (format, load rules).
- **Production files:** `storage/BookStore.java`, `storage/LoadResult.java`, `storage/StorageException.java`, `storage/BookFileCodec.java`.
- **Test files:** `storage/BookFileCodecTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** round trip preserves order, unicode, quotes, tabs-in-encoded-form; each corruption case in the list has its own test and yields `CORRUPT`; next id is max+1 (1 for empty list); a 0-byte input is `CORRUPT` (D6); tests pass.

### T-06 FileBookStore: lock and strict load
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `storage/FileBookStore.java` (final, implements `BookStore`) and `FileBookStoreLoadTest`. Constructor stores the absolute normalized path, no I/O. `load()` order: `createDirectories(parent)` (failure is UNWRITABLE, no lock taken); `FileChannel.open(books.dat.lock, CREATE, WRITE)` plus `tryLock()` (null or `OverlappingFileLockException` is IN_USE with the channel closed; I/O failure is UNWRITABLE); probe by creating and deleting a uniquely named `books.dat.probe-<nanoTime>` file (failure UNWRITABLE), then `Files.isWritable` on an existing regular `books.dat` (metadata only); read: missing file gives `LoadResult([], 1)` and creates nothing, directory or read failure is UNREADABLE, else `BookFileCodec.decode` (CORRUPT propagates). The lock is released on any failure after it was taken; a second `load()` while the lock is held throws `IllegalStateException`. `close()` is idempotent, never throws, never deletes the lock file. `save()` throws `UnsupportedOperationException("save is implemented in T-07")`; its test is marked for deletion in T-07 (done; see the T-07 note: `save` is now implemented and the stub test removed, so the 21 executions here became 20). `load()` never writes, moves, truncates or deletes `books.dat`. Messages contain no paths or stack traces. Tests: 21 executions (11 parameterized corrupt cases plus 10); `mvn -B clean verify`: BUILD SUCCESS, Tests run: 205, Failures: 0, Errors: 0, Skipped: 0 (184 prior + 21 new). Coverage limits: the existing read-only `books.dat` (`isWritable == false`) branch has no deterministic Windows simulation without OS permissions and is covered by inspection only; the cross-process `tryLock() == null` path is left to T-15 (no subprocess test here). No deviation from the approved proposal; no pom change, no new dependencies.
- **Description:** `FileBookStore` constructor taking the data path; `load()`: create data directory if absent (directory only), acquire exclusive `FileChannel.tryLock()` on `books.dat.lock` (create if absent), map failure and `OverlappingFileLockException` to `IN_USE`, run the writability probe (temp file create/delete in the directory; `Files.isWritable` if the file exists; never open `books.dat` for writing), then read and decode via the codec. Missing file gives an empty collection and does not create `books.dat`. `close()` releases the lock. Unreadable (e.g. path is a directory) gives `UNREADABLE`; parent is a regular file gives `UNWRITABLE`. No write, rename, truncate or delete on `books.dat` on any failure.
- **Dependencies / Blocked by:** T-05.
- **Requirement IDs:** FR-11, FR-08, NFR-03, FR-09 (instance lock).
- **Architecture components:** C3.
- **Production files:** `storage/FileBookStore.java` (load, lock, probe, close).
- **Test files:** `storage/FileBookStoreLoadTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** missing file loads empty and leaves no `books.dat`; each corrupt-file case leaves file bytes identical (compared before and after); second `FileBookStore` on the same path fails `IN_USE` with bytes unchanged; after `close()` a new store on the same file loads; data path that is a directory and parent-is-a-file simulate unreadable/unwritable without OS permissions or admin rights (F-05); tests use `@TempDir` only; tests pass.

### T-07 FileBookStore: atomic save with retry
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created package-private `storage/FileMover.java` (`@FunctionalInterface`, `DEFAULT` = `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`) and `FileBookStoreSaveTest` (17 tests). `FileBookStore` gained constructors `(Path)`, package-private `(Path, FileMover)` and `(Path, FileMover, Sleeper)` (nested package-private `Sleeper`; real `Thread.sleep` by default) and `save`, synchronized with load/close. `save`: `IllegalStateException` if no lock is held (before load, after failed load, after close), touching no files; encode once; up to 4 attempts of write `books.dat.tmp` (CREATE, TRUNCATE_EXISTING, WRITE, drain loop, `force(true)`, close) then move; on any `IOException` best-effort delete of tmp, back-off 50/100/200 ms between attempts, then `StorageException(UNWRITABLE, "The data file could not be saved.", cause)` with no path in the message; an `InterruptedException` during back-off restores the interrupt flag, deletes tmp and throws UNWRITABLE with no further retries. `books.dat` is never opened for writing; the lock file is untouched. Javadoc states: after a power loss the file is either the previous or the new complete version, never a partial one; the directory entry is not fsynced. Test for tmp-write failure uses a non-empty directory named `books.dat.tmp` (so the best-effort delete cannot clear it); no OS permissions needed. Includes one coarse 1,000-book save under 1,000 ms (formal NFR-05 stays in T-17). Removed the T-06 stub test `saveIsNotYetImplemented`. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 221, Failures: 0, Errors: 0, Skipped: 0 (205 prior, minus 1 removed stub, plus 17 new). No pom change, no new dependencies, no deviation from the approved proposal.
- **Description:** `save(List<Book>)`: write full content to `books.dat.tmp` in the same directory, `force()`, `Files.move(tmp, file, ATOMIC_MOVE, REPLACE_EXISTING)` through a package-private `FileMover` seam (default `Files.move`). On I/O failure retry the whole tmp-write-plus-move up to 3 more times with 50, 100, 200 ms back-off (back-off made injectable so tests do not sleep), then throw `UNWRITABLE`; delete temp file best-effort; never write `books.dat` directly; never report success unless the move completed.
- **Dependencies / Blocked by:** T-06.
- **Requirement IDs:** FR-08, NFR-03, FR-10 (save failure surfaces), NFR-05 (full rewrite cost).
- **Architecture components:** C3.
- **Production files:** `storage/FileBookStore.java` (save), `storage/FileMover.java`.
- **Test files:** `storage/FileBookStoreSaveTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** save then load round trip across `close()`/new instance; mover failing once or twice then succeeding results in success and a correct file (F-04); mover failing 4 times total throws `UNWRITABLE` with the previous file bytes intact and no stray temp file; stale `.tmp` is overwritten; tests pass.

### T-08 BookService
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `service/BookService.java` (final) and `BookServiceTest`. DEVIATION (approved): constructor is `BookService(LoadResult, BookStore)`, not the plan's `(BookStore, LoadResult)`; both are `requireNonNull`-checked and the constructor does not call `load`/`save`. Public message constants `VALIDATION_MESSAGE`, `DUPLICATE_MESSAGE`, `NOT_FOUND_MESSAGE`, `STORAGE_MESSAGE`. State is a private record `(List<Book>, long nextId)` in a `volatile` field with a `ReentrantLock` for mutations; `list()` returns the snapshot with no lock or I/O. `addBook`: validate outside the lock (invalid gives `VALIDATION_FAILED` with the validator's field errors), then under the lock duplicate scan by `BookValidator.duplicateKey`, build the new list, `save`, and only on success swap state with `nextId + 1`. `updateStatus`: strict `ReadingStatus.parse` first (null/empty/invalid gives `VALIDATION_FAILED` with one `status` field error using `BookValidator.STATUS_MESSAGE`, no default), then lookup (`BOOK_NOT_FOUND`; ids <= 0 match nothing), same status returns the existing book with no save (D8), otherwise replace at the same index, save, swap. Only `StorageException` is caught (`STORAGE_WRITE_FAILED`, state and nextId untouched). Never calls `store.close()`. Tests: 40 executions (hand-written `InMemoryStore`, `FailingStore`, `BlockingStore`; 16-thread latch-gated duplicate test; reader-during-blocked-save test; no sleeps, timeouts are fail-safes only); the optional second-mutator-at-the-lock test was skipped as agreed. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 261, Failures: 0, Errors: 0, Skipped: 0 (221 prior + 40 new); BookServiceTest re-run 5 times, all green. No pom change, no new dependencies.
- **Description:** `BookService(LoadResult, BookStore)` (argument order changed from the original plan, user-approved) with a `ReentrantLock` serializing mutations and a `volatile` immutable state (list + nextId). `addBook(title, author, status)`: validate (T-04), duplicate check, new id, persist-before-commit, swap state. `updateStatus(id, status)`: validate token, find (else `BOOK_NOT_FOUND`), replace in place, same status is a successful no-op without a write (D8), persist-before-commit. `list()` returns an immutable snapshot with no lock and no disk access. Returns `Result<Book>` / `AppError` (`VALIDATION_FAILED`, `DUPLICATE_BOOK`, `BOOK_NOT_FOUND`, `STORAGE_WRITE_FAILED`); throws nothing for expected failures.
- **Dependencies / Blocked by:** T-04, T-05.
- **Requirement IDs:** FR-01, FR-02, FR-03, FR-04, FR-05, FR-06 (order), FR-07, FR-08, FR-10, NFR-03, NFR-05.
- **Architecture components:** C4.
- **Production files:** `service/BookService.java`.
- **Test files:** `service/BookServiceTest.java` (hand-written in-memory and failing `BookStore` stubs).
- **New pinned dependencies:** None.
- **Acceptance criteria:** add with each status; default status; every validation and duplicate case; insertion order kept; all 9 status transitions change only the targeted book and keep its position; unknown id gives `BOOK_NOT_FOUND`; failing store yields `STORAGE_WRITE_FAILED` and `list()` and `nextId` unchanged (persist-before-commit); concurrent identical adds from many threads yield exactly one book; `list()` snapshot is immutable and is readable while a save is blocked (F-06); tests pass.

### T-09 HtmlRenderer
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `web/HtmlRenderer.java` (final, private ctor, static `render(List<Book>)` and `render(List<Book>, AppError, String flashCode, FormValues)`, nested record `FormValues(title, author, status)`) and `HtmlRendererTest`. Single `esc(String)` (`& < > " '`, null to empty) used for all dynamic text and attributes (titles, authors, error message, field errors, form values, aria-label, data-error-code, data-field). Flash allow-list is exactly `"added"` / `"updated"` with fixed text; error region renders before flash. Approved choices: no `required` attribute (only `maxlength="200"`), `aria-invalid="true"` on title/author inputs only when a field error names them, row select `aria-label="Status for {escaped title}"`. Repopulated status uses `ReadingStatus.parse`, falling back to To Read. One inline `<style>` text block; no script, link, img, `@import`, `url(`, or http(s) strings. Tests: 40 executions (parameterized over payloads, statuses, flash codes, status tokens); 1,000-book render with warm-up asserts 1,000 rows under 1,000 ms. Two initial test-assertion mistakes fixed (the CSS selector `input[aria-invalid=true]` and legitimate `"><` sequences in markup tripped overly broad contains checks; assertions narrowed to `aria-invalid="true"` and `"><img`), no production change. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 301, Failures: 0, Errors: 0, Skipped: 0 (261 prior + 40 new). No pom change, no deviations from the approved proposal.
- **Description:** Pure renderer for the single page: header, flash region (`role="status" data-flash="added|updated"` from a fixed allow-list; unknown flash ignored), error region (`role="alert" data-error-code`, message plus field errors), add form (Title, Author, status select defaulting To Read, `maxlength` 200 hint, repopulated values), book table in given order with a per-row status select and "Update" button posting to `/books/{id}/status`, empty-state paragraph "Your shelf is empty. Add your first book above.", inline CSS, no JavaScript, no external assets. All dynamic values escaped (`& < > " '`).
- **Dependencies / Blocked by:** T-02.
- **Requirement IDs:** FR-06, FR-10, FR-02 (field names shown), NFR-04, NFR-05.
- **Architecture components:** C7.
- **Production files:** `web/HtmlRenderer.java`.
- **Test files:** `web/HtmlRendererTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** `<script>`, quotes and ampersands in title/author/repopulated values are escaped; empty state shown iff zero books; row order equals input order; each of 3 statuses selectable per row with the current one selected; flash text only from the allow-list; output contains no `<script`, no `http://`/`https://` asset references; tests pass.

### T-10 RequestGuard and HTTP error mapping
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `web/RequestGuard.java` and `web/HttpErrorMapping.java` (both final) with `RequestGuardTest` and `HttpErrorMappingTest`. `RequestGuard(int boundPort)` is pure and total: `check(method, headers, declaredContentLength)` returns `Optional<AppError>` (empty = proceed), never throws (null method/headers, null keys/values and any runtime exception map to `FORBIDDEN_ORIGIN`). Header names matched case-insensitively. Check order (first failure wins): Host (all methods; exactly one header, trimmed, lowercased, exact match to `localhost:P`/`127.0.0.1:P`/`[::1]:P`), then POST only: Origin (if present: single, `http://` prefix, exact authority, else Sec-Fetch-Site only when Origin is absent: `same-origin`/`none`), then Content-Type (415), then Content-Length over 16384 (413). So 415 beats 413. `same-site` is rejected. Bounded stream reading stays in T-11; T-10 checks only the declared length (-1 passes). Non-POST methods (case-sensitive "POST") get only the Host check. `HttpErrorMapping`: exhaustive switch (no default) for `status` and `error`; service-owned messages reference the `BookService` constants; `CONTENT_SECURITY_POLICY`, `ALLOW = "Allow"`, and `securityHeaders()` (unmodifiable, insertion-ordered, three entries). IMPORTANT for T-12/T-13: construct `RequestGuard` after the server is bound, using the resolved port (not the configured one, which may be 0 in tests). Tests: 106 executions (RequestGuardTest 78, HttpErrorMappingTest 28). `mvn -B clean verify`: BUILD SUCCESS, Tests run: 407, Failures: 0, Errors: 0, Skipped: 0 (301 prior + 106 new). No pom change, no deviations from the approved proposal.
- **Description:** `RequestGuard` as a pure check over method, headers and actual bound port (testable without a server): exactly one `Host` equal to `localhost:<port>`, `127.0.0.1:<port>` or `[::1]:<port>`; on POST, `Origin` if present must be a well-formed `http://` origin in the same set (`Origin: null` rejected), else `Sec-Fetch-Site` if present must be `same-origin` or `none`; POST `Content-Type` media type (case-insensitive, parameters ignored) must be `application/x-www-form-urlencoded` (415); declared `Content-Length` over 16 KiB gives 413. `HttpErrorMapping` is the single owner of `ErrorCode` to HTTP status (F-08) and of the security headers added to every response (CSP, `X-Content-Type-Options`, `Cache-Control`).
- **Dependencies / Blocked by:** T-02.
- **Requirement IDs:** NFR-02, FR-10.
- **Architecture components:** C6 (RequestGuard, error mapping).
- **Production files:** `web/RequestGuard.java`, `web/HttpErrorMapping.java`.
- **Test files:** `web/RequestGuardTest.java`, `web/HttpErrorMappingTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** missing Host, duplicate Host, wrong host, wrong port, `Origin: null`, foreign origin, malformed origin, hostile `Sec-Fetch-Site` all give 403 `FORBIDDEN_ORIGIN`; no Origin and no Sec-Fetch-Site passes; `Content-Type: application/x-www-form-urlencoded; charset=UTF-8` and mixed case pass, `text/plain` gives 415; Content-Length 16385 gives 413; every `ErrorCode` maps to the status in architecture section 5; exact CSP header string asserted; tests pass.

### T-11 Form body reader
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `web/FormBodyReader.java` (final, static only) with `FormBodyReaderTest`. API: public `read(InputStream)` (cap `RequestGuard.MAX_BODY_BYTES`), package-private `read(InputStream, int maxBytes)` and `parse(byte[])`. Success is an unmodifiable insertion-ordered map; failures are `HttpErrorMapping.error(PAYLOAD_TOO_LARGE | BAD_REQUEST)`, nothing thrown for expected failures. The read loop never requests more than cap+1 bytes in total, stops at EOF or at cap+1 (then 413 without reading further), retries 0-byte reads, handles short reads; headers are never inspected; the stream is never closed. IOException (immediate or mid-read) and null stream give `BAD_REQUEST`. Decoding is strict UTF-8 (REPORT, never U+FFFD); BOM is not stripped. Parsing: split on `&`, empty pairs skipped, split on first `=`, flag key gives "", empty-key pairs skipped, `+` to space (so `%2B` stays plus), keys and values percent-decoded separately after splitting. Duplicate keys: first value wins (later duplicates are still validated, so a bad escape there fails). Percent escapes are strict (`%` plus exactly two ASCII hex digits); escaped bytes are decoded as strict UTF-8 per run (`%C3%A9` gives e-acute; `%C3`, `%FF`, `%C0%80`, `%ED%A0%80` give `BAD_REQUEST`); `%00` passes through for T-04 to reject. Tests: 71 executions. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 478, Failures: 0, Errors: 0, Skipped: 0 (407 prior + 71 new). No pom change, no deviations from the approved proposal.
- **Description:** `FormBodyReader`: reads the request stream through a bounded stream that stops after 16 KiB + 1 bytes regardless of `Content-Length` or chunked encoding (`PAYLOAD_TOO_LARGE`), decodes with a strict UTF-8 decoder (`CodingErrorAction.REPORT`), parses `application/x-www-form-urlencoded` with strict percent-escape handling; malformed bytes or escapes give `BAD_REQUEST`. Never substitutes characters.
- **Dependencies / Blocked by:** T-10.
- **Requirement IDs:** NFR-02, NFR-03, FR-10.
- **Architecture components:** C6 (guard items c and e).
- **Production files:** `web/FormBodyReader.java`.
- **Test files:** `web/FormBodyReaderTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** well-formed multi-field body parsed (plus signs, `%C3%A9`, repeated keys defined as first-wins or documented); exactly 16384 bytes accepted, 16385 rejected even when no Content-Length is supplied; invalid UTF-8 byte sequence and `%ZZ`/truncated `%4` give `BAD_REQUEST`; empty body gives empty map; tests pass.

### T-12 Router, handlers and WebServer (split into T-12a and T-12b)
The user approved splitting T-12 on 2026-12-13 (the plan's scope-creep mitigation, section 6): **T-12a** is the pure router and handlers (no sockets), **T-12b** is the `WebServer` and JDK adapter plus smoke test. T-12b's acceptance criteria below are unchanged; items about routing, handlers and the catch-all are first proven in T-12a and re-checked end to end in T-12b.

#### T-12a Router and handlers (pure logic)
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `web/WebRequest.java` (record: method, rawPath, rawQuery, headers, declaredContentLength, body), `web/WebResponse.java` (record plus `html`, `redirect` (303), `minimalServerError` (fixed plain-text 500) and `withHeader`; every factory includes `HttpErrorMapping.securityHeaders()`), `web/BookHandlers.java` (package-private `dashboard`, `addBook`, `updateStatus(rawId, body)`, `fail(error, form)`), `web/Router.java` (`Router(RequestGuard, BookService)`, `handle(WebRequest)`), and `RouterTest`. Order: guard first (no body read on failure), then exact case-sensitive routing on the raw undecoded path (`/`, `/books`, `^/books/([^/]+)/status$`; anything else 404 `ROUTE_NOT_FOUND`), then method check (405 with `Allow: GET` or `Allow: POST`; HEAD and other methods get 405 on known paths, 404 on unknown), then handler. Update path parses the id first (ASCII digits only, then `Long.parseLong`; overflow, 0 or non-digits give 404 `BOOK_NOT_FOUND` with no body read and no service call; leading zeros accepted) and only then reads the body. Dashboard flash comes from the raw query (first `msg` pair, literal key, no decoding; the renderer allow-lists). Add failures repopulate the raw untrimmed submitted values only for `VALIDATION_FAILED`, `DUPLICATE_BOOK`, `STORAGE_WRITE_FAILED`; body errors and update failures render a blank form. Catch-all catches `Exception` (not `Error`): generic 500 `INTERNAL_ERROR`, one `System.err` line `Request handling failed: <class name>` plus stack trace, no request content logged. If the error page itself cannot render, the fixed plain-text 500 is returned. Note: an empty id segment (`/books//status`) never matches the route pattern, so it is `ROUTE_NOT_FOUND`, not `BOOK_NOT_FOUND`. Tests: 105 executions in `RouterTest` (parameterized cases expanded the proposal's 45-55 estimate; no sockets, in-memory/failing/exploding store stubs). `mvn -B clean verify`: BUILD SUCCESS, Tests run: 583, Failures: 0, Errors: 0, Skipped: 0 (478 prior + 105 new). No pom change. Deviations: none beyond the user-approved split.
- **Description:** Pure `Router` and `BookHandlers` as in the T-12 description below (routes, method checks, guard-first composition, id parse, flash, repopulation, catch-all), operating on `WebRequest`/`WebResponse` value types with no `HttpServer`.
- **Dependencies / Blocked by:** T-08, T-09, T-10, T-11.
- **Requirement IDs:** FR-01..FR-07, FR-10, NFR-02 (F-02, F-09).
- **Production files:** `web/WebRequest.java`, `web/WebResponse.java`, `web/Router.java`, `web/BookHandlers.java`.
- **Test files:** `web/RouterTest.java`.

#### T-12b WebServer and JDK adapter
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `web/WebServer.java` (`bind(port)` binds 127.0.0.1 only without serving and lets `BindException` propagate; `start(BookService)` plus package-private `start(Function<WebRequest, WebResponse>)` test seam; `boundPort()`; idempotent `stop(int)`; `close()` = `stop(0)`; fixed daemon pool of 4; one catch-all `/` context adapting `HttpExchange` to `WebRequest`/`WebResponse`; strict `declaredContentLength`; handler failure logs class name and stack trace to stderr only, returns the fixed minimal 500, server stays up) and `web/WebServerTest.java` (34 executions, real server on port 0). `mvn -B clean verify`: BUILD SUCCESS, Tests run: 617, Failures: 0, Errors: 0, Skipped: 0 (583 prior + 34 new). No pom change. Deviations: none beyond the user-approved split and the user-approved Option A below.
  - **JDK limitation, Option A (user-approved):** on JDK 18/Windows, `HttpServer.stop(0)` on a bound but never-started server does not release the port. For a never-started server, `stop`/`close` therefore calls `server.start()` with no contexts registered, then `stop(0)`, with a code comment explaining why. Started servers use `stop(delaySeconds)` as before.
  - **Known limitation:** protocol errors the JDK rejects before dispatch (malformed request line, bad Content-Length syntax) are answered by the JDK and cannot carry our security headers.
  - **Test coverage note:** `bind_isLoopbackOnly` is not strengthened; loopback-only binding is covered by code review because no bind address is exposed by the API.
  - **T-13 responsibilities:** if `BookStore.load()` or `BookService` creation fails after `bind`, T-13 must `close()` the bound server (port freed, never started) before returning the failure; `RunningApp.close()` = `stop(2)` then `BookStore.close()`.
- **Dependencies / Blocked by:** T-12a.
- **Scope:** `web/WebServer.java` (bind, start, `stop(2)`, `boundPort()`, fixed pool of 4) adapting `HttpServer` exchanges to `WebRequest`/`WebResponse`, and `web/WebServerTest.java`. Acceptance criteria: those of the original T-12 below (unchanged).

#### Original T-12 description (applies to T-12a and T-12b together)
- **Description:** `WebServer` creating and binding `HttpServer` to `127.0.0.1:<port>` (fixed pool of 4 threads) without starting, `start()`, `stop(2)`, `boundPort()`. `Router` with exact-match routes: `GET /`, `POST /books`, `POST /books/{id}/status`, other path `ROUTE_NOT_FOUND` 404, wrong method `METHOD_NOT_ALLOWED` 405 with `Allow`. Handlers apply guard, read the form, call `BookService`, render success as `303` to `/?msg=added|updated` and failures as the dashboard with the mapped status, current books and repopulated form. Id parse catches `NumberFormatException`/non-positive and maps to `BOOK_NOT_FOUND` (F-09). Catch-all gives `INTERNAL_ERROR` 500 with generic text, details to console only; every response carries the security headers; the server survives any request failure.
- **Dependencies / Blocked by:** T-08, T-09, T-10, T-11.
- **Requirement IDs:** FR-01, FR-02, FR-03, FR-04, FR-05, FR-06, FR-07, FR-09, FR-10, NFR-02.
- **Architecture components:** C6.
- **Production files:** `web/WebServer.java`, `web/Router.java`, `web/BookHandlers.java` (or one handler class per route if clearer).
- **Test files:** `web/WebServerTest.java` (real `HttpServer` on port 0 with an in-memory `BookStore` stub and `java.net.http.HttpClient`; smoke-level routing and header checks only, full flows are in T-14..T-16).
- **New pinned dependencies:** None.
- **Acceptance criteria:** server binds loopback only (`getAddress()` is 127.0.0.1); `GET /` returns 200 HTML with security headers; `POST /books` valid returns 303 with Location `/?msg=added`; invalid returns 400 page with error region; unknown path 404; wrong method 405 with `Allow`; non-numeric and 20-digit ids return 404; a handler exception returns 500 generic body with no stack trace or class name and the server stays up; tests pass.

### T-13 Application, RunningApp and Main
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Created `StartupException` (checked, `exitCode()`), `RunningApp` (package-private ctor, `port()`, `dataFile()`, idempotent `close()` = `server.stop(2)` then `store.close()` in finally, then releases a latch; package-private `awaitClosed()`), `Application` (`EXIT_OK/STORAGE/PORT/CONFIG/IN_USE` = 0..4; `start(config)` delegates to `start(config, new FileBookStore(...))`; order bind, load, `BookService`, `server.start`; `BindException` and other bind `IOException` give exit 2 (distinct messages); `IN_USE` gives exit 4 with lock-file message; other `StorageException` gives exit 1 with message, data file path and "The data file was left untouched."; unexpected `RuntimeException` after bind gives exit 1 "Startup failed: <ExceptionClass>"; every failure after bind closes server then store; never prints) and `Main` (`main` plus package-private `run(props, env, out, err, awaiter)` returning the exit code; prints the running line and data file only after `start` returns; stderr "Reading Shelf cannot start: <message>" or "Invalid configuration: <message>" (exit 3); no stack traces; shutdown hook calls `app.close()`; `System.exit` only in `main` for non-zero codes). Tests: `ApplicationTest` (15) and `MainTest` (8) = 23, all on `@TempDir` and ephemeral or probed-free ports, never 8080, no `System.exit`. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 640, Failures: 0, Errors: 0, Skipped: 0 (617 prior + 23 new). pom `exec:java` main class already `com.readingshelf.Main` (no pom change). Deviations: none; test count (23) exceeds the ~16 proposed. Notes: `Main.run` restores the thread interrupt flag only after `app.close()` (a set flag would cut the 2 s drain short); `MainTest` takes about 12 s because each successful run closes with `stop(2)`. Manual `mvn exec:java` check remains with T-18.
- **Description:** `Application.start(AppConfig)` and `Application.start(AppConfig, BookStore)` implementing the F-01 startup order: (1) config, (2) create and bind server without starting (`BindException` gives exit-code-2 failure naming the port and how to change it), (3) `BookStore.load()` (lock, probe, load), (4) create `BookService`, (5) `server.start()`, (6) print "Reading Shelf running at http://localhost:<port>/" and the data file path. On any step 3-4 failure close the bound socket (and store) before returning the failure; never print the running line unless started. `RunningApp` exposes bound port and `close()` = `server.stop(2)` then `BookStore.close()` (F-06). `Main`: `AppConfig.fromEnvironment()`, exit codes 0/1/2/3/4 per architecture, single-line messages (no stack traces for expected failures), shutdown hook calling `close()`, blocks until shutdown. Failures are surfaced as a typed result or exception carrying the exit code so tests can assert without `System.exit`.
- **Dependencies / Blocked by:** T-03, T-07, T-12a, T-12b.
- **Requirement IDs:** FR-09, FR-11, FR-08, NFR-02, NFR-06, NFR-03.
- **Architecture components:** C1.
- **Production files:** `Application.java`, `RunningApp.java`, `StartupException.java` (exit code carrier), `Main.java`.
- **Test files:** `ApplicationTest.java` (startup order and exit-code mapping with temp dirs and port 0).
- **New pinned dependencies:** None.
- **Acceptance criteria:** start on temp file and port 0 returns the actual bound port; close then restart on the same file works in one JVM; occupied port gives code 2 with the port in the message and no data-file side effects; corrupt file gives code 1 and bytes unchanged; same data file in use gives code 4; invalid config gives code 3; on storage failure the port is released afterwards (bindable again); `mvn exec:java` starts the app (manually checked and recorded in T-18); tests pass.

### T-14 Integration tests: core flows
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Test-only; no production or pom change. Created `integration/TestApp.java` (package-private; `start(Path)` rejects null/relative paths, anything under the real `~/.reading-shelf` directory, and port 8080; `port/baseUrl/dataFile`, `get`, `postForm`, `addBook`, `updateStatus`, `followFlash`, `close`; non-redirect-following `HttpClient`; `Resp` record with `header`, `rows()`, `rowByTitle()` and `Row` parser) and `integration/CoreFlowsIntegrationTest.java` with 9 `@Nested` groups: FR-01 (6), FR-02 (5), FR-03 (5), FR-04 (5), FR-05 (3), FR-06 (3), FR-07 (14, including all 9 transitions), FR-10 (4), NFR-04/escaping (4) = 49 executions (above the ~36 estimate because the 9 transitions and parameterized cases count individually). Only status codes, Location and body markup are asserted; security headers and routing errors are left to T-16, close/restart to T-15. Missing Origin is accepted by the guard, so no Origin header is sent. Validation-vs-duplicate precedence is not asserted. Only port 0 on loopback and temp directories are used. Close-time measurement: `RunningApp.close()` takes about 2.0 s with or without traffic (JDK `stop(2)` drain), so a per-test app would cost about 2 s per test; the suite uses one app per `@Nested` group with unique titles (9 groups plus one fresh app for the empty-state test, about 21 s total for the class). `mvn -B clean verify`: BUILD SUCCESS, Tests run: 689, Failures: 0, Errors: 0, Skipped: 0 (640 prior + 49 new), total about 1:06. Deviations: none.
- **Description:** `*IntegrationTest` using `Application.start(new AppConfig(0, tempFile))` and `HttpClient` (no redirect following for assertions on 303). Add a small shared test helper (`TestApp`) that starts the app, offers form-post helpers and closes it. Covers add for each status, default status, FR-02/03/04 validation with named fields, 200/201 boundaries, case-insensitive duplicate versus same title different author, dashboard insertion order and empty state, all 9 status transitions affecting only the target book, unknown book 404, success flash texts, error region content and form repopulation, HTML escaping of hostile titles end to end.
- **Dependencies / Blocked by:** T-13.
- **Requirement IDs:** FR-01, FR-02, FR-03, FR-04, FR-05, FR-06, FR-07, FR-10, NFR-04 (markup is plain HTML, no scripts).
- **Architecture components:** C9 (verifies C4, C5, C6, C7).
- **Production files:** none.
- **Test files:** `integration/TestApp.java`, `integration/CoreFlowsIntegrationTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** each FR-01..FR-07 and FR-10 acceptance criterion in `requirements.md` has at least one assertion; suite passes; no test uses port 8080 or the real data path.

### T-15 Integration tests: persistence, storage and instance conflicts
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Test-only; no production or pom change, no new dependency. Added `TestApp.startOnPort(Path,int)` (same absolute-path and real-default-dir guards; rejects port 8080; StartupException propagates). `integration/PersistenceIntegrationTest` (5): fresh start creates no file until first add; order, ids and statuses survive restart; status update survives restart; next id is max+1 and duplicates still rejected after restart; unicode/special text and two further restart cycles lose nothing, no `.tmp` left. `integration/StartupFailureIntegrationTest` (14 top level): occupied port exits 2 naming the port with no data file created; F-01 same file and same port exits 2 while a different free port exits 4, bytes unchanged, port released, first instance still serving; 8 parameterized corrupt-file cases (empty, garbage, no final LF, CRLF, invalid UTF-8, wrong field count, unknown status, duplicate ids) exit 1 with bytes unchanged and port released; parent-is-file and data-path-is-directory exit 1; missing file starts empty and creates nothing; loopback test (assumption-skip if no non-loopback IPv4; asserts connection refused on that address; no bound-address accessor exists and none was added). Nested `CrossProcess` (3) uses a real child JVM running `com.readingshelf.Main` (classpath from the `Main` code source, 20 s readiness wait, drain thread, `@AfterEach` destroyForcibly): other process holds the file and a different port exits 4; other process holds the port exits 2; after kill the lock is released (bounded 5 s poll) and the file is usable. Total 22 executions, 0 skipped. Only free/ephemeral ports and `@TempDir`. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 711, Failures: 0, Errors: 0, Skipped: 0 (689 prior + 22 new), total about 1:47 (about 40 s added: Persistence 21 s, StartupFailure 17.5 s, CrossProcess 3.5 s). Two further runs of the two classes were green. Deviations: none.
- **Description:** Restart persistence (add books, update status, close, restart on same temp file, identical data and order; repeated stop/start cycles), first run with no file shows the empty state, corrupt/empty/bad-header file refuses to start with file bytes unchanged, unwritable (parent is a file; data path is a directory) refuses to start, port-in-use by starting a second instance on the first one's port (message names the port, including when it shares the data file, exit 2), second instance on a different port with the same data file fails with code 4 and leaves bytes unchanged, loopback-only binding assertion.
- **Dependencies / Blocked by:** T-14.
- **Requirement IDs:** FR-08, FR-09, FR-11, NFR-02, NFR-03.
- **Architecture components:** C9 (verifies C1, C3).
- **Production files:** none.
- **Test files:** `integration/PersistenceIntegrationTest.java`, `integration/StartupFailureIntegrationTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** each listed scenario asserted; "same data file and same port exits 2, different port exits 4" proven (F-01); bytes-unchanged comparisons use content captured before startup; suite passes.

### T-16 Integration tests: security, hostile input and failure paths
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Test-only; no production or pom change, no new dependency. `TestApp` gained (additive) `start(Path, BookStore)` (same path/port guards) and `rawExchange(byte[])` returning a `RawResp` (status/header/body): plain socket to 127.0.0.1, caller supplies `Connection: close`, 5 s read timeout, reads to EOF, tolerates a reset after the status line was received. `integration/SecurityIntegrationTest` (64 executions, one app per `@Nested` group): SecurityHeaders (4: CSP/nosniff/no-store on success, error and guard-rejection responses, no trace/path in bodies), HostHeader (14: wrong hosts incl. missing port, other port, suffix tricks, trailing junk give 403 for GET and POST with nothing persisted; 127.0.0.1/localhost/LOCALHOST/[::1] with the port accepted; duplicate Host 403), OriginAndFetchSite (16: `Origin: null`, foreign, https, wrong-port, empty Origin, cross-site, same-site, bogus and empty Sec-Fetch-Site give 403 with nothing persisted; own Origin, same-origin, none accepted; status update also guarded), ContentTypeSizeAndEncoding (19: 415 for text/plain, json, multipart, near-miss and missing type; charset parameter, case and space before `;` accepted; declared 16385 gives 413; exactly 16384 accepted; chunked 20000 gives 413; raw 0xFF byte and malformed/truncated percent escapes, `%ED%A0%80` give 400 BAD_REQUEST with nothing persisted), ControlCharacters (10: %00 %09 %0A %0D %1F %7F %C2%85 in title, %00 %0A %7F in author give 400 with the field message and nothing persisted), StoredScriptAfterRestart (1 smoke XSS check). `integration/FailurePathsIntegrationTest` (28): FailingStore (3; test-side `SaveFailingStore` wraps a real `FileBookStore`, only `save` can fail: add and status update give 500 `STORAGE_WRITE_FAILED`, list and file bytes unchanged, form repopulated, no leak of the store message, reads still work, recovery after the fault is cleared), RoutingErrors (9 unknown paths 404 `ROUTE_NOT_FOUND`; 405 with correct `Allow` for GET /books, POST /, GET status path, PUT/DELETE/PATCH; ids abc, 0, -1, +1, 1.5, 99999999999999999999, 9223372036854775808 give 404 `BOOK_NOT_FOUND` with file unchanged), Concurrency (2: 12 identical concurrent POSTs give exactly one 303 and eleven 409, stored once; 16 distinct concurrent POSTs all stored with unique ids), LeakageSweep (1: 12 error requests, each status >= 400 with security headers and no exception name, stack trace, package name, data file name or directory). Total 92 new executions. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 803, Failures: 0, Errors: 0, Skipped: 0 (711 prior + 92 new), total about 2:30 (about 43 s added; the two classes alone take about 15.5 s plus about 3 s for failure paths per run via Surefire). The two classes were run 3 times: all green, no flakiness. Only port 0 and `@TempDir`-style temp directories; never 8080.
  - **Probe findings (not encoded as tests, per approval):** (a) chunked body under the limit (about 25 bytes, valid form): the app accepts it, `303`, book stored (the guard's declared length is -1 for chunked and the bounded read enforces the cap). (b) ids `+1` and `1.5` give 404 `BOOK_NOT_FOUND` (digits-only parsing is specified in the T-12a note), so they were included as tests. (c) Absent-Host 404/405 not tested (decision 5). No production defect found.
- **Description:** End-to-end guard and failure tests: wrong/missing Host, `Origin: null`, foreign Origin, hostile `Sec-Fetch-Site` (HttpClient restricted-header handling documented; use a raw `Socket` for Host/missing-Host cases if `HttpClient` blocks the header), wrong content type 415, chunked body over 16 KiB 413, malformed UTF-8 and malformed percent-escape 400 with nothing persisted, control characters in title rejected, `Application.start(config, failingStore)` giving HTTP 500 `STORAGE_WRITE_FAILED` with the book list unchanged afterwards, 404 route, 405 with `Allow`, id overflow (`99999999999999999999`) 404, concurrent identical POSTs over HTTP yielding exactly one book, CSP/nosniff/no-store headers present on success and error responses, no stack traces or file paths in any error body.
- **Dependencies / Blocked by:** T-14.
- **Requirement IDs:** NFR-02, NFR-03, FR-10, FR-07, FR-02, FR-05.
- **Architecture components:** C9 (verifies C6, C4).
- **Production files:** none.
- **Test files:** `integration/SecurityIntegrationTest.java`, `integration/FailurePathsIntegrationTest.java`.
- **New pinned dependencies:** None.
- **Acceptance criteria:** every row of the failure-mode table in architecture section 8 that concerns HTTP behavior has an assertion; rejected requests change nothing (list and file unchanged); suite passes.

### T-17 Performance test and test-isolation guard
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Test-only; no production or pom change, no new dependency. `TestApp`: behaviour-preserving extraction of the repeated guard into package-private `static Path requireIsolated(Path)` (null/relative/real-default-dir checks, messages unchanged) used by all three start methods. `integration/PerformanceIntegrationTest` (6, ordered, one shared app): 1,000 books written directly with `BookFileCodec.encode` to a `@TempDir` file; seed sanity (1,000 rows, first/last titles); dashboard load, add book and status update each assert best-of-3 strictly < 1,000 ms after one untimed warm-up, all samples printed; row counts checked relative to baselines; 20-book HTTP smoke on a fresh app; temp-path check. `integration/IsolationGuardTest` (6): rejects null/relative; rejects real default file, nested and `..` paths; `startOnPort` rejects 8080; `start(tmp)` binds port > 0, not 8080, under temp dir; real `~/.reading-shelf/books.dat` existence/size/mtime/SHA-256 (and dir existence) unchanged around an add/get/status-update scenario (read-only on the real path); source scan of `src/test/java` (resolved from `user.dir`, assumption-skip if absent) finds no `fromEnvironment(` outside `AppConfigTest` and no `new AppConfig(8080`. Decisions: real-file check is per class (Stage 7 compares before/after the full verify); no port-8080 listener check. Port 0 and `@TempDir` only. Measured samples (full `mvn -B clean verify` run): dashboard 6, 5, 6 ms; add 5, 6, 6 ms; status update 5, 5, 4 ms. Three further runs of the two classes (6 + 6 tests each, all green): dashboard 9/8/8, 12/8/9, 14/10/9 ms; add 13/8/6, 9/8/6, 11/12/15 ms; status update 5/6/6, 5/5/5, 10/9/8 ms. Worst observed sample 15 ms, about 1.5% of the 1,000 ms bound. Machine note: developer workstation (Windows 11, JDK 18.0.1.1, Maven 3.8.6); timings are machine-dependent, the bound is the requirement's. `mvn -B clean verify`: BUILD SUCCESS, Tests run: 815, Failures: 0, Errors: 0, Skipped: 0 (803 prior + 12 new), total about 2:09. No deviations.
- **Description:** With 1,000 books loaded (seeded through a pre-written valid data file in the temp dir and by HTTP adds), assert dashboard load, an add, and a status update each complete in under 1 second (generous single warm-up allowed, documented). Isolation guard test: asserts all test `AppConfig`s use temp paths (a check in `TestApp` that rejects the default data path and port 8080/default) and that the real default data file's existence and modification state is unchanged across the suite run when present.
- **Dependencies / Blocked by:** T-14.
- **Requirement IDs:** NFR-05, NFR-06.
- **Architecture components:** C9.
- **Production files:** none.
- **Test files:** `integration/PerformanceIntegrationTest.java`, `integration/IsolationGuardTest.java` (and a small guard added to `TestApp`).
- **New pinned dependencies:** None.
- **Acceptance criteria:** three timed actions each under 1,000 ms at 1,000 books; guard fails if a test config points at the default path or port 8080; full `mvn -B clean test` passes; documented that timings are measured on the developer machine.

### T-18 README and packaging verification
- **Status:** [x] Done (2026-12-13)
- **Implementation note:** Only `README.md` changed (new top section "Reading Shelf (the application)"; the pipeline README kept below under a retitled heading, nothing deleted) plus this file; no pom, production or test change, no new tests. Prerequisites documented as JDK 17+ and Maven 3.8+ (verified with JDK 18.0.1.1 and Maven 3.8.6; plan text said 3.9.x). Verification used temp data dirs and ports 18431-18433 (never 8080); the real `~/.reading-shelf` did not exist before and does not exist after. Observed: (1) `mvn -B clean package` BUILD SUCCESS, 815 tests, 0 failures, 2:16; jar `target/reading-shelf-1.0.0-SNAPSHOT.jar` (68,801 bytes), manifest `Main-Class: com.readingshelf.Main`, contains `Main.class` and `Application.class`, no test or junit classes. (2) `java -Dshelf.port=18431 -Dshelf.data=<temp> -jar` printed "Reading Shelf running at http://localhost:18431/" and "Data file: <temp>\books.dat"; `curl /` gave 200 with the CSP, nosniff and no-store headers; `curl -X POST /books` (title=Dune, author=Frank Herbert, status=READING) gave 303 Location `/?msg=added`, the row appeared on `/`, and the data file held `READING-SHELF-DATA v1` plus `1<TAB>READING<TAB>Dune<TAB>Frank+Herbert`. (3) Second jar on the same port with another data file: stderr "Reading Shelf cannot start: Port 18431 is already in use. Set SHELF_PORT or -Dshelf.port to choose a different port." exit 2. Same data file on another port: "The data file is in use by another Reading Shelf instance (lock file: ...books.dat.lock)..." exit 4. `-Dshelf.port=abc`: "Invalid configuration: Invalid port in shelf.port: 'abc' (expected a whole number from 1 to 65535)" exit 3. (4) Stop and restart: plain `taskkill /PID` (and `/T`) without `/F` failed for the java process ("This process can only be terminated forcefully (with /F option)"; the parent launcher was also refused while a child lived), so the processes were stopped with `taskkill /F` by the exact PIDs started; the restarted jar on the same file still listed Dune and the stale `.lock` file did not block startup. Ctrl+C in an interactive console was not exercised (the tool shell has none); the shutdown hook path is covered by the T-13 and T-15 tests only. (5) `mvn -B -q compile exec:java -Dshelf.port=18433 -Dshelf.data=<temp>` with `SHELF_PORT=18432` in the environment: printed the running line on 18433 (property beats env var confirmed), `curl /` gave 200; stopped with `taskkill /F /T` after a plain `taskkill` was refused. (6) PowerShell: `$env:SHELF_PORT="abc"; java -jar ...` gave the SHELF_PORT error, exit 3; `java "-Dshelf.port=xyz" -jar` gave the shelf.port error, exit 3; unquoted `-Dshelf.port=xyz` fails with "Could not find or load main class .port=xyz" (hence the README quoting note). PowerShell forms of `mvn exec:java` and a full successful PowerShell start were not run separately. All started processes were stopped by PID, ports 18431-18433 confirmed free, temp dirs removed. Also fixed the T-13 table row from Open to Done. Deviation: README says Maven 3.8+ instead of 3.9.x (matches what was verified).
- **Description:** `README.md` with prerequisites (JDK 17, Maven 3.9.x), both start commands (`mvn exec:java`, `mvn package` then `java -jar target/reading-shelf-1.0.0-SNAPSHOT.jar`), configuration (`-Dshelf.port`, `-Dshelf.data`, `SHELF_PORT`, `SHELF_DATA`, how to pass them to each command), data file location, how to stop (Ctrl+C, R5), exit codes 1-4, how to run tests, limitations (no edit/delete, filters out of scope, no external edits while running, R3). Verify and record: `mvn package` produces a runnable jar; `java -jar` starts it and serves on an alternate port; `mvn exec:java` starts it. Use a temp data path and a non-8080 port while verifying so real data is untouched.
- **Dependencies / Blocked by:** T-13, T-17.
- **Requirement IDs:** FR-09, NFR-01, FR-08 (documents location).
- **Architecture components:** C8, C1.
- **Production files:** `README.md`; `pom.xml` only if packaging verification reveals a fix (flag to user).
- **Test files:** none new (verification evidence recorded as a note appended to this task).
- **New pinned dependencies:** None.
- **Acceptance criteria:** both start commands verified and the observed output recorded; a second `java -jar` on the same port exits with the port message and code 2; README commands are copy-pasteable on Windows PowerShell and Unix shells; no secrets or local absolute paths in README.

### T-19 Manual smoke check (browsers)
- **Status:** [x] Done 2026-12-13. Note: browser results are user-reported ("all pass in Chrome, edge and firefox"); browser versions and Ctrl+C details not supplied; agent-side prechecks recorded separately in "T-19 smoke check results".
- **Description:** Checklist-driven manual run in current Chrome, Edge and Firefox on desktop: dashboard loads at `http://localhost:8080/` (and `localhost` resolving behavior, R1), add valid book, add blank/duplicate/201-char and see messages, change status including a backward move, restart and confirm persistence and order, start on an occupied port and see the message. Record results (browser versions, pass/fail, notes) in a "Smoke check results" section appended to this file. No production code changes; defects route back as new tasks flagged to the user.
- **Dependencies / Blocked by:** T-15, T-16, T-18.
- **Requirement IDs:** NFR-04, FR-06, FR-09, FR-10.
- **Architecture components:** C7, C9 (manual part, R6).
- **Production files:** none.
- **Test files:** none (results recorded in `impl-plan.md`).
- **New pinned dependencies:** None.
- **Acceptance criteria:** all three browsers recorded as pass for add, view, update, validation messages; any IPv6/localhost issue (R1) recorded; the user can reproduce from the README.

## 5. Blocked Tasks & Risks

### Blocked tasks

| Task | Blocked until (all must be [x] Done) |
|---|---|
| T-02 | T-01 |
| T-03 | T-01 |
| T-04 | T-02 |
| T-05 | T-02, T-04 |
| T-06 | T-05 |
| T-07 | T-06 |
| T-08 | T-04, T-05 |
| T-09 | T-02 |
| T-10 | T-02 |
| T-11 | T-10 |
| T-12a | T-08, T-09, T-10, T-11 |
| T-12b | T-12a |
| T-13 | T-03, T-07, T-12a, T-12b |
| T-14 | T-13 |
| T-15 | T-14 |
| T-16 | T-14 |
| T-17 | T-14 |
| T-18 | T-13, T-17 |
| T-19 | T-15, T-16, T-18 |

**Startable right now:** T-01 only (no predecessors). When T-01 is Done: T-02 and T-03 become startable (independent of each other). Suggested sequential execution order is the numeric order T-01..T-19, which satisfies every dependency.

### Design-review finding mitigation map

| Finding | Mitigation implemented by | Verified by |
|---|---|---|
| F-01 (High) instance lock, bind-first startup, exit 4 | T-06 (lock, `IN_USE`), T-13 (startup order, exit codes 2 vs 4, socket released on failure) | T-06 tests, T-13 tests, T-15 (same port exits 2, different port exits 4, bytes unchanged) |
| F-02 guard hardening | T-10 (Host on bound port, `Origin: null`, Sec-Fetch-Site, media-type parameters), T-11 (bounded body, chunked) | T-10, T-11 unit tests; T-16 |
| F-03 strict text handling | T-04 (control chars, surrogates), T-05 (codec round-trip check), T-11 (strict UTF-8 and percent-escapes, `BAD_REQUEST`) | T-04, T-05, T-11 tests; T-16 |
| F-04 Windows atomic-move retry, durability wording | T-07 (retry with back-off, `FileMover`) | T-07 tests; README limitation wording in T-18 |
| F-05 deterministic test seams | T-05 (`BookStore` interface), T-07 (`FileMover`), T-06 (unwritable simulation), T-13 (`start(config, store)` overload) | T-06, T-07, T-16 (failing-store HTTP 500) |
| F-06 volatile snapshot, graceful close | T-08 (volatile snapshot, lock only for mutation), T-13 (`stop(2)` then `BookStore.close()`) | T-08 test (read while save blocked), T-13 test |
| F-07 absolute data path | T-03 | T-03 test |
| F-08 ownership of domain types and HTTP mapping | T-02 (`domain` package, no HTTP status), T-10 (`HttpErrorMapping` single owner) | T-02, T-10 tests; T-12 uses the mapping only |
| F-09 id overflow | T-12 (catch `NumberFormatException`, non-positive, to 404) | T-12 test; T-16 |

All nine findings are "Mitigated in design" and become "Resolved" only after their tasks are implemented and verified at Stage 7.

### Risks

| Risk | Handling in plan |
|---|---|
| R4: pinned versions unconfirmed online | T-01 acceptance requires resolution check; failure stops work and goes to the user. T-01 is first so nothing is built on an unresolved version. |
| R2: `jdk.httpserver` availability | T-01 smoke test asserts the class loads on the user's JDK. |
| R1: `localhost` resolving to `::1` | Recorded in T-19. |
| R5: Ctrl+C stops `exec:java` | Documented in T-18. |
| R6: browser compatibility not automatable | T-19 manual check, recorded. |
| `HttpClient` restricts setting the `Host` header | T-16 uses a raw `Socket` for Host cases if needed. |
| Timing test flakiness (NFR-05) | T-17 uses a warm-up and a 1 s bound that is about 10x the expected cost; documented. |
| Scope creep in T-12 and T-13 (largest tasks) | If either exceeds one reviewable unit, the implementation agent splits it (for example router vs. handlers) and flags the change to the user before proceeding. |

## 6. Requirements Coverage

| Requirement | Planned tasks | Coverage description |
|---|---|---|
| FR-01 Add a book | T-02, T-08, T-12, T-14 | Types and service add logic, POST route, end-to-end for all three statuses |
| FR-02 Mandatory fields | T-04, T-08, T-09, T-12, T-14 | Blank/whitespace validation, field-named messages rendered, tested end to end |
| FR-03 200-char limit | T-04, T-08, T-14 | Code-point boundary 200/201 at validator, service and HTTP |
| FR-04 Status validation, default | T-02, T-04, T-08, T-12, T-14 | Strict token parse, default To Read, invalid rejected, data unchanged |
| FR-05 Duplicate rejection | T-04, T-08, T-14, T-16 | Normalized key, check under lock, concurrent duplicate test |
| FR-06 Dashboard, order, empty state | T-08, T-09, T-12, T-14 | Snapshot in insertion order, renderer table and empty state |
| FR-07 Update status | T-08, T-12, T-14, T-16 | 9 transitions, unknown/overflow id gives 404, in-place update |
| FR-08 Persistence across restarts | T-05, T-06, T-07, T-08, T-15 | Codec, load, atomic save, restart tests with order preserved |
| FR-09 Start command, port, port-in-use | T-01, T-03, T-12, T-13, T-15, T-18, T-19 | pom exec/jar config, configurable port, bind-first startup, README and manual verification |
| FR-10 Feedback | T-02, T-09, T-10, T-12, T-14, T-16 | Uniform `AppError` envelope, flash allow-list, error region, status mapping |
| FR-11 Refuse to start on bad storage | T-05, T-06, T-13, T-15 | Strict load rules, probe, no write on failure, exit code 1, bytes-unchanged tests; missing file OK |
| NFR-01 Java 17 and Maven | T-01, T-18 | `release` 17, Maven build, smoke test, README prerequisites |
| NFR-02 Loopback only, no login | T-03, T-10, T-11, T-12, T-13, T-15, T-16 | Fixed 127.0.0.1 bind, Host/Origin guard, bounded body, binding test |
| NFR-03 Data reliability | T-04, T-05, T-06, T-07, T-08, T-11, T-15, T-16 | Strict load, atomic save with retry, persist-before-commit, control-char rejection, repeated restart tests |
| NFR-04 Browser support, clean UI | T-09, T-14, T-19 | Plain HTML/CSS no JS, markup assertions, manual Chrome/Edge/Firefox check |
| NFR-05 1,000 books under 1 s | T-07, T-08, T-09, T-17 | Snapshot reads, full-file rewrite cost, timed test at 1,000 books |
| NFR-06 Test isolation | T-03, T-06, T-07, T-13, T-14, T-17 | Explicit `AppConfig` and `@TempDir`, injectable seams, isolation guard test |

**Coverage: 11 of 11 FRs and 6 of 6 NFRs mapped to at least one task (100%).** All nine design-review findings are mapped in section 5.

## 7. Approval Gate

- **Current status: Approved.** Ready for Implementation.
- Gate conditions: requirements coverage 100% (met in plan), no forward or circular dependencies (verified), every design-review finding mapped (met).
- Approved by: the user. Date: 2026-12-13.

## 8. Implementation Notes

_(The implementation agent appends per-task notes, resolved versions and any flagged corrections here. Task order must not change without flagging it to the user.)_

## T-19 smoke check results

**Status: T-19 [x] Done, 2026-12-13. Browser evidence is user-reported, not agent-verified.** The browser tables below were not run by an agent; their entries come from the user's reply "all pass in Chrome, edge and firefox".

Source: user message, 2026-12-13; no exceptions reported; versions and Ctrl+C details not supplied.

**Environment:** Windows 11 Enterprise 10.0.26300, JDK 18.0.1.1 (build target is release 17), 2026-12-13. Browser versions: Chrome not supplied by user, Edge not supplied by user, Firefox not supplied by user.

### Agent-side prechecks (not browser results)

Jar `target/reading-shelf-1.0.0-SNAPSHOT.jar` (built 20:43, no source newer than the jar, so reused). Run on port 18481 with a temp data file.

| Check | Observed |
|---|---|
| Start | `Reading Shelf running at http://localhost:18481/` and `Data file: ...\Temp\smoke-agent.dat` |
| `GET /` | 200, `text/html; charset=utf-8`, CSP `default-src 'none'; style-src 'unsafe-inline'; form-action 'self'`, `Cache-control: no-store` |
| Labels | `label for=title/author/status` match input ids; per-row selects have `aria-label="Status for <title>"` |
| Live regions | Success flash is `<div role="status" data-flash="added">`; errors are `<div role="alert" data-error-code=...>` with a `field-errors` list. There is no explicit `aria-live`; the roles imply it |
| Invalid input (blank title and author, POST) | 400 with `role=alert` "Please correct the highlighted fields." and both inputs `aria-invalid="true"`; form values are preserved |
| Focus | No `autofocus`, no JS, no `tabindex`. Default browser focus order only. Focus ring comes from browser defaults (CSS does not remove `outline`) |
| External URLs / script | 0 matches for external http(s) URLs, `<script>`, `<link>`, `<img>` |
| Add via POST then flash | 303 then `GET /?msg=added` shows the flash and the row |
| Exit 2 (same port, other file) | `Reading Shelf cannot start: Port 18481 is already in use...` exit=2 |
| Exit 4 (same file, other port 18482) | `...data file is in use by another Reading Shelf instance (lock file: ...smoke-agent.dat.lock)...` exit=4 |
| IPv4 `127.0.0.1:18481` | 200 |
| IPv6 `[::1]:18481` | connection refused (expected: loopback bind is 127.0.0.1 only) |
| Stop and cleanup | Stopped by PID with `taskkill /F`; no java process left; no LISTENING socket on 18481/18482/8081 (only TIME_WAIT); temp files `smoke-agent.dat*` removed; `~/.reading-shelf` absent before and after (real state untouched) |

Observation for the user check: `localhost` may resolve to `::1` first. Browsers fall back to 127.0.0.1, but record any delay or failure under R1 below.

### Checklist (user-reported results)

| # | Step | Chrome | Edge | Firefox | Notes |
|---|---|---|---|---|---|
| 1 | Start app on 8081 with fresh temp file; open `http://localhost:8081/`; dashboard loads, empty-state shown | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 2 | Add a valid book (title, author, status); success flash and row appear | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 3 | Submit blank title/author; error message shown, fields highlighted | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 4 | Submit a duplicate (same title/author, different case/spacing); rejection message | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 5 | Submit a 201-character title; length message | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 6 | Change a status forward (To Read to Reading to Finished) | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 7 | Change a status backward (Finished to To Read) | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 8 | Stop and restart with the same file; books, statuses and order persist | pass (user-reported) | pass (user-reported) | pass (user-reported) | |
| 9 | Start a second instance on the same port; port-in-use message, exit code 2 | pass (user-reported) | pass (user-reported) | pass (user-reported) | Browser-independent; record once |
| 10 | Tab through the page: labels read, focus visible, flash/error readable | pass (user-reported) | pass (user-reported) | pass (user-reported) | Accessibility basics only |
| 11 | Page looks clean: no layout breakage, no console errors | pass (user-reported) | pass (user-reported) | pass (user-reported) | |

### Ctrl+C / stop behaviour (user-reported results)

| Launch method | Ctrl+C once: app stopped? | Terminate batch job prompt answer (Y/N) | Exit code | Port freed | Leftover java |
|---|---|---|---|---|---|
| `java -jar` | pass (user-reported "all pass") | n/a | pass (user-reported "all pass"; code not supplied) | pass (user-reported "all pass") | pass (user-reported "all pass") |
| `mvn compile exec:java` | pass (user-reported "all pass") | not supplied | pass (user-reported "all pass"; code not supplied) | pass (user-reported "all pass") | pass (user-reported "all pass") |

The Maven "Terminate batch job (Y/N)?" prompt is documented behaviour unless the app or port survives.

### R1 localhost / IPv6

R1: none reported (user reported all pass; no exceptions).

### Runbook (PowerShell, from the repository root)

```powershell
# 0. Build once
mvn -B package -DskipTests

# 1. Per browser (repeat with chrome, edge, firefox). Window A:
$b = "chrome"
Remove-Item "$env:TEMP\smoke-$b.dat*" -ErrorAction SilentlyContinue
java "-Dshelf.port=8081" "-Dshelf.data=$env:TEMP\smoke-$b.dat" -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
# Window B / the browser: open http://localhost:8081/ and do checklist steps 1-7, 10, 11.

# 2. Persistence (step 8): in window A press Ctrl+C once, wait for the prompt, then rerun the same java line.
#    Reload the page and confirm books, statuses and order are unchanged.

# 3. Port in use (step 9): with the app running in window A, in window B:
java "-Dshelf.port=8081" "-Dshelf.data=$env:TEMP\smoke-other.dat" -jar target/reading-shelf-1.0.0-SNAPSHOT.jar
$LASTEXITCODE    # expect 2

# 4. Ctrl+C table, jar: with the app running press Ctrl+C once, then:
$LASTEXITCODE
Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue   # expect nothing
Get-Process java -ErrorAction SilentlyContinue                                     # expect nothing

# 5. Ctrl+C table, Maven: 
mvn compile exec:java "-Dshelf.port=8081" "-Dshelf.data=$env:TEMP\smoke-mvn.dat"
#    Press Ctrl+C once; if "Terminate batch job (Y/N)?" appears, answer Y and note it. Then repeat the three checks in step 4.

# 6. If anything refuses to stop (README: taskkill /F is safe for the data):
Get-Process java | Stop-Process -Force

# 7. Cleanup
Remove-Item "$env:TEMP\smoke-*.dat*" -ErrorAction SilentlyContinue
Get-NetTCPConnection -LocalPort 8081 -State Listen -ErrorAction SilentlyContinue   # expect nothing
```

Use a different `$b` and a fresh data file for each browser; use the same file again only for the persistence step. Port 8081 is used so the real instance on 8080 and `~/.reading-shelf` are not touched.
