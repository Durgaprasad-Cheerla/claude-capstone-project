# Code Review: Personal Reading Shelf Manager (SCRUM-193)

> **STATUS: APPROVED by the user on 2026-12-13.** Zero Critical/High open. User decisions: CR-01 accepted (covered by inspection only; read-only file permissions are unreliable to simulate on Windows); CR-02..CR-07, CR-09, CR-10 accepted as known limitations; CR-08 resolved by a README sentence; no JDK 17 run required (CR-03 accepted, to be labelled in Verify).

## 1. Review Summary & Verdict

| Severity | Count | Open | Accepted by user | Resolved |
|---|---|---|---|---|
| Critical | 0 | 0 | 0 | 0 |
| High | 0 | 0 | 0 | 0 |
| Medium | 1 | 0 | 1 | 0 |
| Low | 9 | 0 | 8 | 1 |
| **Total** | **10** | 10 | 0 | 0 |

**Gate verdict (recommendation): zero open Critical/High, so the Stage 6 gate condition is met.** The reviewer recommends the user approve the stage and consider accepting or routing CR-01 (Medium) and the Low items; none blocks Verification. All nine design-review findings (F-01..F-09) have an implementation and test evidence (section 5). All 11 FR and 6 NFR trace to code and tests (section 6), with NFR-04 resting on user-reported browser evidence (CR-06).

## 2. Scope

- **Review date:** 2026-12-13. **Branch:** `feature/claude-capstone-project`, HEAD `cf575bb`. Working tree clean at start.
- **Reviewed:** all 29 production files under `src/main/java/com/readingshelf` (read in full except `domain/*` value types, `StorageException`, `FileMover`, `LoadResult`, `WebRequest`, which were only listed) and the test tree structure and the tests cited below (45 test classes in `target/surefire-reports`). Also `pom.xml`, `README.md`, `standards/TechStack.md` Decision Log, `requirements.md`, `design-review.md`, `impl-plan.md`.
- **Build/test run by this reviewer** (JDK 18.0.1.1, Maven 3.8.6, Windows 11): `mvn -B test` gave `Tests run: 815, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`. This matches the Stage 5 claim. The console shows stack traces for "secret-detail" exceptions; these are deliberate injected failures in `WebServerTest` (lines 66, 335-359), not defects.
- **Limitations:** no dependency vulnerability scan was available (state: unknown). No browser was run by this reviewer; T-19 results are user-reported. Tests were not run on a real JDK 17 (only JDK 18 with `--release 17`). No coverage tool (e.g. JaCoCo) is configured, so coverage claims are by test-name inspection, not measured. Not every test method body was read; test evidence cites method names and was spot-checked, not mutation-tested. The `Skill`-defined checklist was applied as written.
- **Implementation tasks:** `impl-plan.md` table lines 92-111 shows T-01..T-19 all `[x] Done` (T-19 flagged user-reported).

## 3. Checklist Results

| Area | Result | Reason (evidence) |
|---|---|---|
| Correctness | Pass | Call paths traced for every FR: add `Router.java:51-55` -> `BookHandlers.addBook:29-48` -> `BookService.addBook:50-78` (validate, duplicate check, persist-before-commit at `:69`, commit at `:73`); status update `Router:57-62` -> `BookHandlers.updateStatus:51-65` -> `BookService.updateStatus:80-122`; startup order `Application.start:32-69` (bind, load, service, serve). Reviewer found no behavioural defect against `requirements.md`. |
| Security | Pass with Low notes | Bind is explicitly `127.0.0.1` at `WebServer.java:30,50` (not wildcard; `InetAddress.getByAddress(LOOPBACK)`). Guard checks Host on every method, Origin/Sec-Fetch-Site, Content-Type, size (`RequestGuard.java:39-59`). Output escaped in `HtmlRenderer.esc:162-178` and used for every dynamic string (`:82-88,127,150-155`); flash text from allow-list (`:73-79`); CSP, nosniff, no-store on every factory (`WebResponse.java:15-34`, `HttpErrorMapping.java:54-60`). No secrets, tokens or credentials in code or logs; error bodies are fixed text (`HttpErrorMapping.error:36-52`). Gaps: CR-02, CR-05. |
| Error Handling | Pass | Storage failure on save returns `STORAGE_WRITE_FAILED` and leaves in-memory state unchanged (`BookService.java:68-72,112-116`); retries with back-off then `UNWRITABLE` (`FileBookStore.java:95-115`); strict-corrupt load (`BookFileCodec.java:47-117`); startup failures map to exit codes 1-4 and close server and store (`Application.java:36-90`); handler failures return a fixed 500 and the server stays up (`WebServer.java:111-121`, `Router.java:29-34`, `BookHandlers.fail:68-75`). Not-found, empty input, duplicate, oversize all explicit. |
| Test Coverage | Pass with one Medium | 815 tests cover happy and edge paths per FR (section 6). Gaps: read-only existing data file and read-IO-failure branches (CR-01); no measured coverage; JDK 17 runtime not exercised (CR-03). |
| Code Clarity | Pass | Small single-purpose classes with intention-revealing names (`RequestGuard`, `FormBodyReader`, `BookFileCodec`), Javadoc explains why (e.g. `WebServer.java:86-92`, `FileBookStore.java:28-29`). |
| DRY | Pass with one Low | Validation is reused by the codec (`BookFileCodec.java:96,104` call `BookValidator`), error text single-sourced in `HttpErrorMapping`. Only duplication: error logging, CR-07. |
| Dependency Safety | Pass, scan unknown | One runtime-free build; one test dependency junit-jupiter 5.13.4 and six plugins, all pinned and recorded in `TechStack.md` Decision Log (row for SCRUM-193). Vulnerability status unknown (CR-10). |

## 4. Findings Register

| ID | File/line | Requirement IDs | Category | Severity | Status |
|---|---|---|---|---|---|
| CR-01 | `storage/FileBookStore.java:194-197,208-214` | FR-11, NFR-03 | Test Coverage | Medium | Accepted by user 2026-12-13 |
| CR-02 | `web/WebServer.java:25-27` | NFR-02 (hardening, F-02) | Security | Low | Accepted by user 2026-12-13 |
| CR-03 | `pom.xml:12,38`; `web/WebServer.java:86-95` | NFR-01 | Correctness / Test Coverage | Low | Accepted by user 2026-12-13 |
| CR-04 | `web/WebServer.java:86-95` | FR-09, FR-11 | Reliability | Low | Accepted by user 2026-12-13 |
| CR-05 | `web/WebServer.java:50`; `web/WebServerTest.java:137-149`; `integration/StartupFailureIntegrationTest.java:185-198` | NFR-02 | Security / Test Coverage | Low | Accepted by user 2026-12-13 |
| CR-06 | `impl-plan.md:111,462-492`; `README.md` (Stopping) | NFR-04, FR-09 | Test Coverage (evidence) | Low | Accepted by user 2026-12-13 |
| CR-07 | `web/Router.java:29-34`; `web/WebServer.java:111-121` | NFR-03 (diagnostics) | DRY | Low | Accepted by user 2026-12-13 |
| CR-08 | `README.md` (Run it); `requirements.md` FR-09 | FR-09 | Correctness (docs) | Low | Resolved (README sentence, 2026-12-13) |
| CR-09 | `web/FormBodyReader.java:49-55` | NFR-02 (DoS hardening) | Error Handling | Low | Accepted by user 2026-12-13 |
| CR-10 | `pom.xml` | NFR-01 | Dependency Safety | Low | Accepted by user 2026-12-13 |

## 5. Finding Details

### CR-01 Read-only existing data file and read-failure branches have no test (Medium)
- **Problem:** `FileBookStore.probeWritable` rejects an existing data file that is not writable (`:194-197`, `UNWRITABLE`), and `readAndDecode` maps `IOException` from `readAllBytes` to `UNREADABLE` (`:208-214`). No test sets the data file read-only (grep of `FileBookStoreLoadTest` finds only the directory-as-file case at `:191` and parent-is-a-regular-file at `:178`; `StartupFailureIntegrationTest` has the same two at `:148,161`). This matches the known item "read-only existing-file branch covered by inspection only". The read-failure branch is equally untested.
- **Risk:** FR-11's acceptance criterion names "an unwritable data file" explicitly. If `Files.isWritable` behaves differently on another OS or user (e.g. root, Windows ACLs), a regression would go unnoticed and the app could start but fail on first save (reported as a 500 storage error, not data loss).
- **Evidence:** by inspection the branch is correct (`!Files.isWritable(dataFile)` before any write; lock released at `:81-83`). The directory-unwritable variant is tested.
- **Recommendation:** add a test that marks an existing valid data file read-only (`File.setWritable(false)`, `assumeTrue(!Files.isWritable(...))` to skip where the OS or user ignores it), expects `UNWRITABLE` and exit code 1 and unchanged bytes. Alternatively the user may accept this as Low with the inspection evidence. Route to `implementation-agent` if fixed.

### CR-02 Pre-dispatch JDK protocol errors lack security headers (Low)
- **Problem:** requests the JDK rejects before our handler (malformed request line, bad Content-Length syntax) get the JDK's own response without CSP/nosniff/no-store. Documented at `WebServer.java:25-27`.
- **Risk:** negligible: these responses carry no application content or user data (bodies are JDK-generated and static), the server is loopback-only.
- **Recommendation:** accept as a known limitation (user decision); no code change possible with the stdlib `HttpServer` short of a different server. Not tested, by nature.

### CR-03 JDK 18 builds with `--release 17`; runtime on 17 not exercised (Low)
- **Problem:** `pom.xml:12` and `:38` set release 17, which guarantees only API/language level 17 at compile time. All 815 tests ran on JDK 18.0.1.1; the `WebServer` never-started workaround (`:86-95`) was observed on JDK 18 and its behaviour on JDK 17 is unverified (the code also relies on HttpServer start-then-stop(0) semantics that could differ by JDK build).
- **Risk:** low; the code uses no post-17 API (compiler would reject it) and the workaround is conservative. NFR-01 ("compiler target is Java 17") is met as written.
- **Recommendation:** note in the Verify stage that runtime was JDK 18; optionally run the suite once on a JDK 17 if one is available. User may accept.

### CR-04 `WebServer.stop` workaround for a never-started server (Low)
- **Problem:** `stop` on a bound but never-started server calls `server.start()` with no contexts, then `stop(0)` (`:86-95`) because JDK 18/Windows does not release the port otherwise. Between `start` and `stop(0)` the server could answer a connection with a JDK 404 lacking our headers. The comment at `:44-47` also notes the Selector may stay open until GC.
- **Risk:** negligible window during a failed-startup path; prevents the real defect (port stays occupied after failed startup, violating the F-01 bind-first design).
- **Evidence:** tested: `WebServerTest.java:179` (`stop_isIdempotent_closeIsStopZero_andWorksOnNeverStartedServer`), `:152` (`bind_thenClose_freesPort`), `ApplicationTest.java:203,261,288` (port freed and store closed on startup failure), `StartupFailureIntegrationTest.java:137` (port released after corrupt file).
- **Recommendation:** accept; documented in code and `impl-plan.md:270`.

### CR-05 Loopback binding evidence (Low)
- **Problem:** `bind_isLoopbackOnly` (`WebServerTest.java:137-149`) connects to 127.0.0.1 and asserts the connected address is loopback; this cannot prove the server is not also reachable on other interfaces, and `getInetAddress()` on the client socket is the address the client dialed. The user flagged this correctly.
- **Direct code check:** `WebServer.bind` (`:48-54`) builds `new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}), port)`. This is a concrete loopback address, not a wildcard, so the socket cannot be bound to external interfaces. There is no configuration path that changes it (`AppConfig.java:10-11`, bind address not configurable). Complementary behavioural test: `StartupFailureIntegrationTest.java:185-198` connects to the host's first non-loopback IPv4 and asserts refusal; it is skipped via `assumeTrue` when the host has no such address.
- **Residual:** the server binds IPv4 only. `http://localhost` that resolves to `::1` first relies on browser fallback to 127.0.0.1 (risk R1 in `impl-plan.md:421`; user reports all three browsers pass). `RequestGuard` still allows `[::1]:port` as a Host (`:28`), which can never match a real connection; harmless. NFR-02 says "127.0.0.1/::1", so IPv4-only satisfies it.
- **Recommendation:** accept; optionally rename or comment `bind_isLoopbackOnly` so it does not over-claim.

### CR-06 Browser and Ctrl+C evidence is user-reported or absent (Low)
- **Problem:** NFR-04 and FR-09 acceptance (Chrome, Edge, Firefox; Ctrl+C) depend on the user's statement "all pass in Chrome, edge and firefox" (`impl-plan.md:464-466`); browser versions and Ctrl+C details were not supplied, and `README.md` ("Stopping") states Ctrl+C was not exercised by hand. Shutdown logic itself is tested (`MainTest.java:104,112`, `ApplicationTest.java:155`, `WebServerTest.java:359`) and a forced stop was shown safe by atomic save.
- **Risk:** low; the browser-facing HTML is plain, script-free and covered by markup tests (`HtmlRendererTest`, `CoreFlowsIntegrationTest`).
- **Recommendation:** accept as user-reported; the Verify stage must label it as such and not as agent-verified.

### CR-07 Duplicate error-logging block (Low)
- **Problem:** `Router.java:31-32` and `WebServer.java:112-114` each print "Request handling failed: <class>" plus `printStackTrace()`. A Router exception is logged once (Router converts it to a 500), so no double print, but the two blocks are copies and differ in catch type (`Exception` vs `Throwable`).
- **Risk:** maintainability only. Stack traces go to stderr, never to the response (verified by `SecurityIntegrationTest.java:179` `errorBodies_haveNoTraceOrPath`).
- **Recommendation:** extract a small `logFailure(Throwable)` helper; optional.

### CR-08 README start command differs from FR-09 wording (Low)
- **Problem:** FR-09 says `mvn exec:java`; README documents `mvn compile exec:java` (needed so classes exist) and notes `mvn package` takes about two minutes because it runs the tests.
- **Risk:** none functionally; `mvn exec:java` alone works only after a prior compile. 
- **Recommendation:** accept, or add one sentence to the README explaining why `compile` is included.

### CR-09 Zero-length read could spin in `FormBodyReader` (Low)
- **Problem:** `:53-55` `continue`s on `read()` returning 0 with no bound. `InputStream.read(byte[],int,int)` with a positive length should block, not return 0, so this is theoretical.
- **Risk:** very low (local server, JDK exchange stream).
- **Recommendation:** optional: treat repeated zero reads as `BAD_REQUEST`.

### CR-10 Dependency safety: vulnerability status unknown (Low)
- See section 7. No scan tool was available. Maven default-lifecycle plugins not used by `test`/`package` (install, deploy, site) are not pinned (noted in `impl-plan.md:121`); transitive JUnit artifacts are managed by the JUnit BOM at 5.13.4/1.13.4 through the aggregate.
- **Recommendation:** run `mvn org.owasp:dependency-check-maven` or an equivalent in CI later if wanted; test scope only, so shipped-app exposure is nil.

### Design-review findings: implementation and test evidence

| Finding | Mitigation implemented (file:line) | Test evidence | Verdict |
|---|---|---|---|
| F-01 two instances | `FileBookStore.acquireLock:146-173` (`tryLock`, `OverlappingFileLockException` -> `IN_USE`); `Application.start:32-69` bind first then load; exit 4 at `Application.java:24,72-79`; lock held until close `:141-144`, released on failed load `:81-83` | `FileBookStoreLoadTest.java:150` (second store `IN_USE`), `:167`; `ApplicationTest.java:245` (exit 4, first keeps serving); `StartupFailureIntegrationTest.java:87` (same file+same port gives 2 not 4), `:285` (other process, exit 4, bytes unchanged), `:297`, `:307` (lock freed after kill) | Implemented and tested (real child JVM) |
| F-02 RequestGuard gaps | `RequestGuard.java:43-58` (required single Host on bound port `:92-97`, Origin incl. `null` rejected `:99-111`, Sec-Fetch-Site `:112-120`, Content-Type params ignored `:123-133`, bounded body `:55`); body cap by actual bytes `FormBodyReader.java:42-65`; declared length parse `WebServer.java:149-184` | `SecurityIntegrationTest.java:192,215,229,241,250,272,281,291,299,308,315`; `RequestGuardTest`; `WebServerTest.java:381-407` | Implemented and tested |
| F-03 text handling | Strict UTF-8 `FormBodyReader.java:72-80`, strict `%XX` `:113-142`; control chars/unpaired surrogates rejected `BookValidator.java:59,68-85`; codec strict and canonical `BookFileCodec.java:63-65,141-153` | `SecurityIntegrationTest.java:328,343,357,367,381`; `CoreFlowsIntegrationTest.java:193`; `BookFileCodecTest` (e.g. `:363`); `PersistenceIntegrationTest.java:97` | Implemented and tested |
| F-04 Windows atomic replace | 3 retries with 50/100/200 ms back-off `FileBookStore.java:33,95-115`; durability claim narrowed in Javadoc `:28-29` | `FileBookStoreSaveTest.java:152,165,182,197,229,238,280` | Implemented and tested |
| F-05 testability seams | `BookStore` interface, `FileMover` seam `FileBookStore.java:48-57`, `Application.start(config, store)` `:32`, `WebServer.start(Function)` test seam `:65` | `ApplicationTest.java:261,288`; `FailurePathsIntegrationTest.java:128,156` (failing store); unwritable simulations in `FileBookStoreSaveTest` | Implemented and tested (but see CR-01) |
| F-06 lock scope and shutdown | Volatile snapshot, lock only for mutation `BookService.java:36-37,46-48,56-77`; `stop(2)` then store close `RunningApp.java:13,36-50` | `BookServiceTest.java:505` (`listDoesNotBlockWhileSaveIsInProgress`); `ApplicationTest.java:146,155`; `WebServerTest.java:359`; `FailurePathsIntegrationTest.java:177` | Implemented and tested |
| F-07 relative data path | Absolutize in `AppConfig.java:28` and `FileBookStore.java:53` | `AppConfigTest.java:120`; `IsolationGuardTest.java:39` | Implemented and tested |
| F-08 ownership | `domain` package holds types; HTTP mapping solely in `HttpErrorMapping.java:10-60` | Structure inspection; `HttpErrorMappingTest` | Implemented |
| F-09 id overflow | `BookHandlers.parseId:78-94` returns -1, mapped to 404 at `:53-55`; codec rejects max id `BookFileCodec.java:113-115` | `CoreFlowsIntegrationTest.java:345` (`overflowingBookId_gives404`); `FailurePathsIntegrationTest.java:239`; `BookServiceTest.java:361` | Implemented and tested |

All nine are implemented and tested; the reviewer recommends the user mark them Resolved at approval.

## 6. Requirement Coverage

| Req | Code trace | Test / evidence trace | Status |
|---|---|---|---|
| FR-01 Add | `BookService.addBook:50-78`, `BookHandlers.addBook:29-48`, `Router:51-55` | `BookServiceTest:138`; `CoreFlowsIntegrationTest:94,100,214` | Covered |
| FR-02 Mandatory fields | `BookValidator.checkText:56-66` | `BookServiceTest:153,164,175`; `CoreFlowsIntegrationTest:120,130,140` | Covered |
| FR-03 200 limit | `BookValidator:61` (code points) | `BookValidatorTest:81-103`; `CoreFlowsIntegrationTest:169-193` (200 ok, 201 rejected) | Covered |
| FR-04 Status validation/default | `BookValidator:31-39`; `ReadingStatus.parse:22-31` | `BookServiceTest:138,223`; `CoreFlowsIntegrationTest:204,214` | Covered |
| FR-05 Duplicates | `BookValidator.duplicateKey:44-50`; `BookService:59-63` | `BookServiceTest:237`; `CoreFlowsIntegrationTest:224,235`; `FailurePathsIntegrationTest:275` (concurrent) | Covered |
| FR-06 Dashboard | `HtmlRenderer.render:54-71`, `appendTable:144-160` | `CoreFlowsIntegrationTest:256,272,284`; `BookServiceTest:302`; `HtmlRendererTest` | Covered |
| FR-07 Status update | `BookService.updateStatus:80-122`; `BookHandlers:51-65` | `BookServiceTest:336` (nine transitions), `:361,391`; `CoreFlowsIntegrationTest:345,351` | Covered |
| FR-08 Persistence | `FileBookStore.save:88-116`; `BookFileCodec` | `PersistenceIntegrationTest:46,64,80,97`; `FileBookStoreSaveTest:86,112` | Covered |
| FR-09 Start, port, port in use | `Main.java:41-77`, `Application:36-42`, `AppConfig:49-81`, pom exec/jar config `pom.xml:48-67` | `StartupFailureIntegrationTest:76,87,297`; `MainTest`; `AppConfigTest`; README run steps (CR-08); T-19 user-reported | Covered (CR-06, CR-08) |
| FR-10 Feedback | `HtmlRenderer.appendFlash:73-79`, `appendError:81-93`, `BookHandlers:37-38,62-63` | `CoreFlowsIntegrationTest:373`; `HtmlRendererTest`; `FailurePathsIntegrationTest:128` | Covered |
| FR-11 Bad storage | `FileBookStore.load:66-85`, `probeWritable:180-198`, `BookFileCodec.decode:47-117`, `Application.storageFailure:71-85` | `StartupFailureIntegrationTest:137,148,161,174`; `FileBookStoreLoadTest`; `BookFileCodecTest` | Covered; read-only existing file by inspection only (CR-01) |
| NFR-01 Java 17 + Maven | `pom.xml:12,38` | Build ran green; JDK 18 with `--release 17` (CR-03) | Covered |
| NFR-02 Loopback, no login | `WebServer.java:30,50`; guard | `WebServerTest:137`; `StartupFailureIntegrationTest:185`; direct code check (CR-05) | Covered |
| NFR-03 Data reliability | Atomic save, strict codec, bad file never rewritten (`FileBookStore.java:200-216`) | `PersistenceIntegrationTest:97` (repeated restarts); `FileBookStoreSaveTest:197`; `StartupFailureIntegrationTest:137` | Covered |
| NFR-04 Browser support | Script-free HTML/CSS `HtmlRenderer.java:19-46` | Markup tests; T-19 user-reported only | Covered by user-reported evidence (CR-06) |
| NFR-05 1,000 books < 1 s | In-memory snapshot, one-pass render | `PerformanceIntegrationTest:92,102,110,125`; `FileBookStoreSaveTest:317` | Covered |
| NFR-06 Test isolation | `TestApp.requireIsolated` | `IsolationGuardTest:39-86` | Covered |

## 7. Dependency Safety Report

| Dependency / plugin | Version | Approved (TechStack Decision Log)? | Pinned? | Known vulnerability status |
|---|---|---|---|---|
| org.junit.jupiter:junit-jupiter (test scope) | 5.13.4 | Yes | Yes (`pom.xml:23`) | Unknown (no scan available) |
| maven-clean-plugin | 3.4.0 | Yes | Yes | Unknown |
| maven-resources-plugin | 3.3.1 | Yes | Yes | Unknown |
| maven-compiler-plugin | 3.14.0 | Yes | Yes | Unknown |
| maven-surefire-plugin | 3.5.3 | Yes | Yes | Unknown |
| maven-jar-plugin | 3.4.2 | Yes | Yes | Unknown |
| exec-maven-plugin | 3.5.0 | Yes | Yes | Unknown |
| Runtime dependencies | none (JDK `jdk.httpserver` only) | Yes | n/a | Unknown for the JDK itself |

Not pinned by the pom: Maven super-POM default plugins for phases outside `test`/`package` (install, deploy, site); not used by the documented commands. Maven 3.8.6 is used locally while the Decision Log says 3.9.9+ supported; README states 3.8+.

## 8. Remediation Plan

| Finding | Decision (recommended, pending user) | Owner | Route order |
|---|---|---|---|
| CR-01 | Fix: add read-only existing-file test (or user accepts) | implementation-agent | 1 (only if user wants it fixed before Verify) |
| CR-02 | Accept as known limitation | user | n/a |
| CR-03 | Accept; note in Verify; optionally run on JDK 17 | user / verification-agent | n/a |
| CR-04 | Accept | user | n/a |
| CR-05 | Accept; optional rename/comment on test | user / implementation-agent | 2 (optional) |
| CR-06 | Accept as user-reported; label in Verify | user / verification-agent | n/a |
| CR-07 | Optional refactor | implementation-agent | 3 (optional) |
| CR-08 | Optional README sentence | implementation-agent | 3 (optional) |
| CR-09 | Optional hardening | implementation-agent | 3 (optional) |
| CR-10 | Accept; optional scan later | user | n/a |

No Critical/High exists, so no finding is required to be routed back before approval.

## 9. Accepted Findings

None. The user has not accepted any finding. The items marked "known" (CR-02..CR-06) were named by the orchestrator as known/accepted in the Stage 5 context, but this review does not treat them as accepted; the user must confirm.

## 10. Open Questions

1. Should CR-01 be fixed before Verification, or accepted with inspection evidence?
2. Does the user accept CR-02..CR-06 and CR-10 as known limitations?
3. Is a JDK 17 run wanted before the PR (CR-03)?

## 11. Approval Gate

- **Gate condition:** zero open Critical/High findings. **Result: met** (0 Critical, 0 High; 1 Medium and 9 Low open).
- **Status: AWAITING USER APPROVAL. NOT APPROVED.** The reviewer did not edit production code or tests and did not update `pipeline-state.md`.
- **Verification-stage eligibility:** eligible once the user approves this stage (and decides on the questions above). Stage 7 must repeat the full build and test run, and must label T-19 browser results as user-reported.
