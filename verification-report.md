# Verification Report: Personal Reading Shelf Manager (SCRUM-193)

> **STATUS: APPROVED by the user on 2026-12-13 with accepted exceptions E-1..E-6 (as stated below).** Written by the verification agent on 2026-12-13, updated the same day with the JDK 17.0.12 run, the light dependency check and the `code-review.md` refresh. Source and tests were not modified.

## 1. Verification Summary & Verdict

**Verdict: Passed** (with accepted exceptions E-1..E-6). The build and all tests are green on two JDKs (18.0.1.1 and 17.0.12) and every requirement has code and test evidence. Some checks could not be run by an agent or ran only in reduced form: the JDK 17.0.12 run was orchestrator-reported (E-1), browser results are user-reported (E-2), CR-01 branches are inspection-only (E-3), Ctrl+C was not hand-tested (E-4), no automated dependency scan was run, only a light manual OSV.dev check (E-5), and documentation staleness D-1/D-2 (E-6). The user approved Stage 7 and accepted E-1..E-6 on 2026-12-13 ("approved, go with your recommendations"). Nothing above was run or verified beyond what this report states.

| Gate | Result |
|---|---|
| Open Critical/High review findings | 0 (`code-review.md`: 0 Critical, 0 High; user approved Stage 6 on 2026-12-13) |
| Clean build and tests (this stage) | JDK 18.0.1.1 (this agent): `mvn -B clean verify` exit 0, 815 run, 0 failures, 0 errors, 0 skipped. JDK 17.0.12 (run by the orchestrator, reported to this agent): `mvn -B clean verify`, 815 run, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS |
| Requirement coverage | 17 of 17 have code and test evidence. 2 rest partly on user-reported or inspection-only evidence (NFR-04, FR-09 browser part; FR-11 read-only-file branch) |
| Document quality | All documents pass. D-1 (`design-review.md` status) resolved at Stage 7 approval; see section 7 |
| Dependency scan | No automated scan. Light manual OSV.dev check of exact versions found no advisories, with stated limits (section 8) |

## 2. Environment

- OS: Windows 11 Enterprise 10.0.26300. Shell: Git Bash (commands), PowerShell available.
- Java, run 1 (this agent): Oracle JDK 18.0.1.1 (build 18.0.1.1+2-6). Compiler `release` 17 (`pom.xml:14,45`).
- Java, run 2 (orchestrator, after this report was first written): Oracle JDK 17.0.12, `JAVA_HOME` set to `C:\Program Files\Java\jdk-17.0.12_windows-x64_bin\jdk-17.0.12`; `mvn -version` showed Java 17.0.12. This agent did not run this build itself and has the result as reported by the orchestrator.
- Maven 3.8.6 (`C:\Program Files\apache-maven-3.8.6`).
- Branch `feature/claude-capstone-project`. Run 1 was at HEAD `5255f0e`, working tree clean before and after the build. At the time of this update HEAD is `21166f9` (the `code-review.md` refresh); the only untracked file is this report.

## 3. Build & Test Results

Run 1 (this agent, JDK 18.0.1.1):

- Command: `mvn -B clean verify` (run from the project root)
- Exit code: **0**. `BUILD SUCCESS`, total time 02:18 min, finished 2026-12-13T21:38:27+05:30. Jar built: `target/reading-shelf-1.0.0-SNAPSHOT.jar`.
- Surefire summary line, verbatim: `Tests run: 815, Failures: 0, Errors: 0, Skipped: 0`
- Console shows stack traces containing `secret-detail`. These are deliberate injected failures in `WebServerTest` (`ExplodingStore`), not defects; the build still passed.
- **Failing tests: none.**

Run 2 (orchestrator, JDK 17.0.12, reported):

- Command: `mvn -B clean verify`
- Result as reported: `Tests run: 815, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`. Exit code and duration were not given to this agent, and this agent did not see the raw console output.
- **Failing tests: none.**

| Test class | Tests | Kind |
|---|---|---|
| BuildSmokeTest | 2 | unit |
| config.AppConfigTest | 24 | unit |
| domain.AppErrorTest / ReadingStatusTest / ResultTest | 9 / 6 / 6 | unit |
| service.BookServiceTest / BookValidatorTest | 40 / 51 | unit |
| storage.BookFileCodecTest | 86 | unit |
| storage.FileBookStoreLoadTest / FileBookStoreSaveTest | 20 / 17 | unit (real temp files) |
| web.FormBodyReaderTest / HtmlRendererTest / HttpErrorMappingTest / RequestGuardTest / RouterTest | 71 / 40 / 28 / 78 / 105 | unit |
| web.WebServerTest | 34 | component (real loopback sockets) |
| ApplicationTest | 15 | component (real server and files) |
| MainTest | 8 | component |
| **Subtotal outside `integration` package** | **640** | |
| integration.CoreFlowsIntegrationTest (9 nested groups) | 49 | integration |
| integration.FailurePathsIntegrationTest (4 nested groups: 1+2+22+3) | 28 | integration |
| integration.IsolationGuardTest | 6 | integration |
| integration.PerformanceIntegrationTest | 6 | integration |
| integration.PersistenceIntegrationTest | 5 | integration |
| integration.SecurityIntegrationTest (6 nested groups: 1+10+19+16+14+4) | 64 | integration |
| integration.StartupFailureIntegrationTest (incl. 3 `CrossProcess` child-JVM tests) | 14 plus 3 nested | integration |
| **Subtotal `integration` package** | **175** (815 minus 640) | |
| **Total** | **815** | |

The per-class table is from run 1 (JDK 18); the JDK 17.0.12 run reported the same total of 815. Nested-class "Tests run: 0" lines in the output are the outer classes; their tests are counted in the nested rows. No coverage tool (JaCoCo) is configured, so coverage below is by named-test inspection, not measured.

## 4. Requirement Coverage Matrix

Code and test locations are the ones in `code-review.md` section 6; this agent re-checked the key code points by grep (loopback bind `WebServer.java:30,50`, `tryLock`/`IN_USE` `FileBookStore.java:158-177`, back-off `{50,100,200}` `:33`, path absolutize `AppConfig.java:28` and `FileBookStore.java:53`, strict UTF-8 `FormBodyReader.java:74-78`, control/surrogate rejection `BookValidator.java:79`, `BookStore` interface, `Application.start(config, store)`) and confirmed all of those classes' tests ran green in this build. The test classes named were in this run's output. Method-level line numbers were not re-opened by this agent.

| Req | Evidence (this run: all named classes passed) | Result |
|---|---|---|
| FR-01 | `BookServiceTest`; `CoreFlowsIntegrationTest$Fr01AddBook` (6) | Covered |
| FR-02 | `BookValidatorTest`; `CoreFlowsIntegrationTest$Fr02MandatoryFields` (5) | Covered |
| FR-03 | `BookValidatorTest`; `CoreFlowsIntegrationTest$Fr03LengthLimit` (5: 200 ok, 201 rejected) | Covered |
| FR-04 | `CoreFlowsIntegrationTest$Fr04StatusValidation` (5); `ReadingStatusTest` | Covered |
| FR-05 | `CoreFlowsIntegrationTest$Fr05Duplicates` (3); `FailurePathsIntegrationTest$Concurrency` (2) | Covered |
| FR-06 | `CoreFlowsIntegrationTest$Fr06Dashboard` (3); `HtmlRendererTest` | Covered |
| FR-07 | `CoreFlowsIntegrationTest$Fr07UpdateStatus` (14, incl. all 9 transitions and not-found); `BookServiceTest` | Covered |
| FR-08 | `PersistenceIntegrationTest` (5, restart cycles); `FileBookStoreSaveTest` | Covered |
| FR-09 | `StartupFailureIntegrationTest` (same-port exit 2, other port, `CrossProcess`); `MainTest`; `AppConfigTest`. Real browser load at the URL: T-19 user-reported only | Covered by automated tests; browser part user-reported (E-2) |
| FR-10 | `CoreFlowsIntegrationTest$Fr10Feedback` (4); `HtmlRendererTest`; `FailurePathsIntegrationTest$FailingStore` (3) | Covered |
| FR-11 | `StartupFailureIntegrationTest` (corrupt file bytes unchanged, unwritable via parent-is-file and directory-as-file, missing file starts empty); `FileBookStoreLoadTest`; `BookFileCodecTest`. A read-only existing file and read-IO failure branches have **no test** (CR-01, inspection only) | Covered, with inspection-only branch (E-3) |
| NFR-01 | `pom.xml` `release` 17; `mvn -B clean verify` green on JDK 18.0.1.1 (this agent) and on JDK 17.0.12 (orchestrator-reported): 815 run, 0 failures, 0 errors, 0 skipped on both | Covered, including a real JDK 17 runtime. Residual: the JDK 17 run is orchestrator-reported (E-1, reduced) |
| NFR-02 | Explicit 127.0.0.1 bind (`WebServer.java:50`); `StartupFailureIntegrationTest` non-loopback refusal (skipped by `assumeTrue` if no such address; the run reported 0 skipped); `RequestGuard` tests. T-19 precheck: `[::1]` refused, `127.0.0.1` 200 | Covered (CR-05: `bind_isLoopbackOnly` alone does not prove it; code check and the non-loopback test do) |
| NFR-03 | `PersistenceIntegrationTest` (repeated restarts); `FileBookStoreSaveTest`; corrupt-file-untouched test | Covered |
| NFR-04 | Markup tests (`HtmlRendererTest`, `CoreFlowsIntegrationTest$Nfr04MarkupAndEscaping`, 4). Chrome/Edge/Firefox results are the user's statement "all pass" (versions not given) | **User-reported evidence only** (E-2) |
| NFR-05 | `PerformanceIntegrationTest` (6, 1,000 books under 1 s); `HtmlRendererTest`; `FileBookStoreSaveTest` | Covered |
| NFR-06 | `IsolationGuardTest` (6); `TestApp.requireIsolated`. Real data directory unchanged by this build (section 5) | Covered |

Not Covered: none have zero evidence. Items resting on weaker evidence are E-1 (residual, reduced), E-2, E-3.

Note on `code-review.md` CR-03 ("runtime on 17 not exercised"): that statement was true at Stage 6. It is now exercised, by the JDK 17.0.12 run above. The behaviour of the `WebServer.stop` never-started workaround (`WebServer.java:86-95`) was part of that passing run.

## 5. Integration Test Results

- 175 tests in the `integration` package ran against a real loopback server (port 0) with temp data directories, plus 23 `ApplicationTest`/`MainTest` tests and `WebServerTest` (34) using real sockets. Same totals on both JDKs (815).
- Exercised end to end: add, validation, duplicate, status update, dashboard, persistence across restart, corrupt/unwritable/missing data file, same-port conflict (exit 2), second instance on same file (exit 4, including a separate child JVM), security headers, Host/Origin/Content-Type/size guard, hostile input, failing store (500), routing errors, concurrency, 1,000-book performance, test isolation guard.
- **Real user data directory, before and after the build (run 1):** `~/.reading-shelf` (`C:\Users\Durgaprasad_Cheerla\.reading-shelf`) did **not exist before** the build and **does not exist after** it (`ls` failed both times). The tests therefore did not create or touch it. Port 8080 was not used (all tests use ephemeral ports); this agent did not observe the port during the run, so that part rests on `IsolationGuardTest` and the guard in `TestApp`. This agent did not re-check the directory after the JDK 17.0.12 run.

## 6. Local Run & Smoke Check

- **This agent did not start the application by hand in this stage and did not use a browser.** No manual smoke check was performed by this agent.
- Application start, ports, exit codes 2 and 4 and the HTTP responses are exercised by automated tests (section 5), including a child-JVM test.
- T-19 (`impl-plan.md`, "T-19 smoke check results"): agent-side prechecks (jar start, GET /, exit 2, exit 4, `[::1]` refused) were recorded by the Stage 5 agent, not re-run here. Browser steps in Chrome, Edge and Firefox are **user-reported** ("all pass", no versions). **Ctrl+C was not hand-tested** (`README.md` says so).
- Deferred named exceptions: E-2 (browsers) and E-4 (Ctrl+C).

## 7. Document Quality Results

| Document | Structure | Complete | Traceability | Consistency / status accuracy | Result |
|---|---|---|---|---|---|
| `requirements.md` | All sections present | No placeholders | FR-01..11, NFR-01..06 present; all downstream references resolve | Banner "APPROVED 2026-12-13" matches pipeline-state. Open Questions: none | Pass |
| `architecture.md` | Present | No placeholders | Matrix covers every FR/NFR | Banner approved incl. F-01..F-09 revisions. Change Log first row says "(Draft)" which is a historical entry, not a stale status. Line 24 says domain types "owned by C4/C5" while section 4 (line 89) and F-08 say owned by C4; minor wording inconsistency | Pass (1 cosmetic note) |
| `design-review.md` | Present | Complete | F-01..F-09 map to requirement IDs | Banner approved. At the time of the first check it still said "Mitigated in design" (D-1). Re-read at approval: F-01..F-09 now show "Resolved (verified Stage 7, 2026-12-13)" in the register, status and traceability tables. Residual: the verdict paragraph (line 14) still says no finding is Resolved; wording only, Stage 3 record. Not edited by this agent | Pass (D-1 resolved at approval; one stale sentence in the Stage 3 verdict paragraph) |
| `impl-plan.md` | Present | Complete | 100% coverage section 6 | Banner approved; table T-01..T-19 all Done (T-12b row already fixed); T-19 labeled user-reported. Section 8 still shows the "(The implementation agent appends...)" template line, but per-task notes are in the task sections | Pass (cosmetic note) |
| `code-review.md` | Present, sections 1-11 | Complete | All FR/NFR and F-01..F-09 traced | Re-read in full after commit `21166f9` (D-2). Verified: banner and section 11 both say APPROVED 2026-12-13; section 1 totals (10 total: 1 Medium accepted; 9 Low, 8 accepted and 1 resolved; 9 accepted and 1 resolved overall) match the section 4 register row by row; section 9 lists the accepted findings; section 10 says "None" and cites the user's answers. Previous stale items are gone. Residual wording only, not contradictions: section 1 gate verdict and section 5 closing line are phrased as the reviewer's recommendation, and section 8 is headed "recommended, pending user"; sections 2-3 describe the Stage 6 state (JDK 18 only, CR-03 "not exercised"), which is correct for that time and is superseded by section 4 of this report | **Pass (D-2 resolved)**, with cosmetic residual wording |
| `pipeline-state.md` | Present | Complete | n/a | Stages 1-6 Done/approved 2026-12-13, Stage 7 In Progress, 8 Not Started; Blockers none. Matches reality | Pass |
| `README.md` | Present | Complete | Start command, ports, exit codes | `mvn compile exec:java` explained (CR-08 resolved, line 21). States JDK 17+ "verified with JDK 18" and Ctrl+C not hand-tested. The "verified with JDK 18" wording is accurate but now incomplete, because JDK 17.0.12 also passed; not edited, optional follow-up | Pass (optional wording update) |
| `CHANGELOG.md` | Present | Not yet updated for this story | n/a | Only the pipeline-framework entry. Expected; Stage 8 owns it | Pass (n/a for this stage) |

Open-items check: `requirements.md` has none; `code-review.md` section 10 says "None" (confirmed on re-read). D-1 and D-2 are resolved (see section 9); the only residual is the Stage 3 verdict sentence noted in the `design-review.md` row.

### Design-review findings F-01..F-09: verifiably Resolved?

When first checked, `design-review.md` listed all nine as "Mitigated in design". This stage supplies that verification: every named implementation point exists in the source (grep-confirmed above), and the named test classes all passed in this build. Verifiably Resolved by this agent:

| Finding | Evidence | Resolved? |
|---|---|---|
| F-01 instance lock, exit 4, bind first | `tryLock`/`IN_USE` in `FileBookStore`; `ApplicationTest` (exit 4, first keeps serving); `StartupFailureIntegrationTest` (same file and same port gives exit 2; separate JVM gives exit 4, bytes unchanged) all passed | Yes |
| F-02 RequestGuard | `RequestGuard` Host/Origin/Sec-Fetch-Site/Content-Type; `RequestGuardTest` (78), `SecurityIntegrationTest` (64) passed | Yes |
| F-03 text handling | strict UTF-8 and control-char checks present; `FormBodyReaderTest`, `BookValidatorTest`, `BookFileCodecTest`, `SecurityIntegrationTest$ControlCharacters` passed | Yes |
| F-04 Windows replace retry | back-off `{50,100,200}`; `FileBookStoreSaveTest` passed | Yes (retry path exercised through `FileMover` seam; real antivirus lock not reproducible) |
| F-05 test seams | `BookStore` interface, `start(config, store)`; `ApplicationTest`, `FailurePathsIntegrationTest$FailingStore` passed | Yes (but the read-only existing file case is CR-01, user-accepted) |
| F-06 snapshot, `stop(2)` | `BookServiceTest` list-during-save test, `ApplicationTest`, `WebServerTest` passed | Yes |
| F-07 absolute path | `AppConfig.java:28`; `AppConfigTest`, `IsolationGuardTest` passed | Yes |
| F-08 ownership | `domain` package; mapping only in `HttpErrorMapping`; `HttpErrorMappingTest` passed | Yes (structural, by inspection) |
| F-09 id overflow | `BookHandlers.parseId` catches `NumberFormatException`; overflow test in `CoreFlowsIntegrationTest`/`FailurePathsIntegrationTest` passed | Yes |

All nine are verifiably Resolved. At approval, `design-review.md` was re-read and already shows all nine as Resolved (D-1 closed). It was not edited by this agent.

## 8. Dependency Scan Results

**No automated dependency scan (OWASP dependency-check or equivalent) was run.** A light manual check was run instead, on 2026-12-13, with the user's approval ("go with option 2"). This is not a scan and does not establish that the project is free of vulnerabilities.

What was done:

- `mvn -B -o dependency:tree` to list exact resolved versions.
- Queries to OSV.dev for each exact version. A control query on a known-vulnerable log4j version returned advisories, so the API was working.

Components checked:

| Component | Version | Scope / role |
|---|---|---|
| junit-jupiter (api, engine, params) | 5.13.4 | test, not in the jar |
| junit-platform-commons, junit-platform-engine | 1.13.4 | test, not in the jar |
| opentest4j | 1.3.0 | test, not in the jar |
| apiguardian-api | 1.1.2 | test, not in the jar |
| maven-compiler-plugin | 3.14.0 | build plugin |
| maven-surefire-plugin | 3.5.3 | build plugin |
| maven-jar-plugin | 3.4.2 | build plugin |
| maven-resources-plugin | 3.3.1 | build plugin |
| maven-clean-plugin | 3.4.0 | build plugin |
| exec-maven-plugin | 3.5.0 | build plugin |
| maven-dependency-plugin | 2.8 | unpinned Maven default, used ad hoc for this check |

Result: **no OSV advisory was found for any of the components above.**

Caveats, stated plainly:

- "None found" is not proof of safety.
- NVD, vendor release notes and Oracle CPU pages were not checked (the web search tool failed).
- Transitive dependencies of the Maven plugins were not enumerated.
- Maven 3.8.6 itself was not queried.
- JUnit 5.14.5 exists, but no known issue with 5.13.4 was found.

JDK finding: the default build JDK 18.0.1.1 (April 2022) is end-of-life and non-LTS, with no security updates since. Specific CVE IDs were not verified. The JDK is not shipped in the jar, but the app runs on whichever JDK the user has, so the runtime JDK matters. JDK 17.0.12 is an LTS line but not the latest 17 update; its patch status was not checked either.

Exposure of shipped code: no runtime dependencies besides the JDK's `jdk.httpserver`.

## 9. Failures & Remediation

| Finding | Cause / evidence | Disposition |
|---|---|---|
| Build/test failures | None on either JDK | n/a |
| D-1 `design-review.md` still says F-01..F-09 not Resolved | Written at Stage 3; implementation now verified (section 7) | **Resolved at Stage 7 approval: design-review.md F-01..F-09 updated to Resolved** (confirmed by re-read on 2026-12-13) |
| D-2 `code-review.md` stale internal sections | Refreshed in commit `21166f9`; re-read in this update and confirmed consistent (section 7) | **Resolved** |
| JDK 17 runtime not exercised (CR-03, E-1) | `mvn -B clean verify` on JDK 17.0.12 passed, 815 tests | Reduced; residual is that the run was orchestrator-reported. Accepted by user 2026-12-13 (E-1) |
| No dependency scan (CR-10, E-5) | Light manual OSV.dev check found no advisories; limits in section 8; build JDK 18.0.1.1 is EOL | Reduced from "no scan". Accepted by user 2026-12-13 (E-5) |

## 10. Accepted Exceptions

The user accepted the following on 2026-12-13, in their words: "approved, go with your recommendations", in reply to the message listing E-1..E-6 as stated here. The user's approval of the light dependency check ("go with option 2") authorised that check only; E-5 is accepted by the later approval.

| ID | Exception | State | Basis | Acceptance |
|---|---|---|---|---|
| E-1 | Real JDK 17 runtime run (CR-03) | **Reduced.** Tests now pass on JDK 17.0.12 (`mvn -B clean verify`, 815 run, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS) as well as JDK 18.0.1.1. Residual: the JDK 17.0.12 run was performed by the orchestrator and reported, not run by this agent | Stage 6: user said no JDK 17 run required; the run was done anyway | Accepted by user 2026-12-13 |
| E-2 | Chrome/Edge/Firefox checks (NFR-04, FR-09 browser part) are user-reported, no versions, not agent-verified (CR-06) | Unchanged | Stage 6 accepted CR-06 | Accepted by user 2026-12-13 |
| E-3 | Read-only existing data file and read-IO-failure branches untested; inspection only (CR-01) | Unchanged | Stage 6 accepted CR-01 | Accepted by user 2026-12-13 |
| E-4 | Ctrl+C shutdown not hand-tested (shutdown logic covered by `MainTest`/`ApplicationTest`) | Unchanged | README states it | Accepted by user 2026-12-13 |
| E-5 | No dependency vulnerability scan (CR-10) | **Reduced** from "no scan" to "light manual OSV.dev check, with limitations": no advisory found for the listed exact versions; NVD, vendor notes and Oracle CPU not checked; plugin transitives not enumerated; Maven 3.8.6 not queried; build JDK 18.0.1.1 is EOL and non-LTS; CVE IDs not verified (section 8) | Stage 6 accepted CR-10; check run 2026-12-13 | Accepted by user 2026-12-13 |
| E-6 | Stale documentation: D-2 `code-review.md` internals and D-1 `design-review.md` status wording | **Resolved.** D-2 resolved (commit `21166f9`, confirmed by re-read). D-1: Resolved at Stage 7 approval: design-review.md F-01..F-09 updated to Resolved | New in this stage | Accepted by user 2026-12-13 |

Acceptance date: 2026-12-13 (all of E-1..E-6).

## 11. Open Questions

Approval questions are closed: the user approved Stage 7 and accepted E-1..E-6 on 2026-12-13. Remaining optional follow-ups, not blocking:

1. Whether to run a proper scanner (for example `org.owasp:dependency-check-maven`) before or after the PR (E-5 stays accepted as stated).
2. Whether to move the default build JDK off 18.0.1.1 (EOL, non-LTS) to a current 17 or 21 update, or keep the README note.
3. Whether the README's "verified with JDK 18" line should mention JDK 17.0.12 (optional, routes to the implementation agent).
4. The Stage 3 verdict paragraph in `design-review.md` (line 14) still says no finding is Resolved; wording only.
