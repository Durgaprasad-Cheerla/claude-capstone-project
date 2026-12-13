# Design Review: Personal Reading Shelf Manager (SCRUM-193)

> **Status: APPROVED by the user on 2026-12-13.** Zero Critical/High findings open. Eligible for Planning.

## 1. Review Summary & Verdict

| Severity | Count | Open | Resolved (verified Stage 7) | Accepted Risk |
|---|---|---|---|---|
| Critical | 0 | 0 | 0 | 0 |
| High | 1 | 0 | 1 (F-01) | 0 |
| Medium | 4 | 0 | 4 (F-02..F-05) | 0 |
| Low | 4 | 0 | 4 (F-06..F-09) | 0 |

**Verdict (Stage 3, approved by the user 2026-12-13; all nine findings later verified Resolved at Stage 7, 2026-12-13):** The Stage 2 architecture was sound and covered every FR/NFR. One High finding (F-01, lost updates between two instances sharing a data file, which also conflicted with the FR-09 acceptance criterion) and eight lower findings were found. All nine have a mitigation written into `architecture.md` ("Mitigated in design"). At Stage 3 no finding was "Resolved" because none was implemented yet; that has since changed (see section 6). No risk was accepted. Zero Critical/High findings remain open. Eligible for Planning only after the user approves this stage.

## 2. Scope of Review

- Documents: `architecture.md` (Stage 2, approved 2026-12-13), `requirements.md` (approved 2026-12-13), `pipeline-state.md` (Stage 2 recorded Done/approved).
- Standards: `standards/TechStack.md`, `standards/AGENT_PROTOCOL.md`, and the `risk-assessment` skill checklist (seven categories).
- Review date: 2026-12-13.
- Not reviewed: any code (none exists).

Requirement coverage check: every FR-01..FR-11 and NFR-01..NFR-06 appears in the traceability matrix with at least one component. No coverage gap was found.

## 3. Findings Register

| ID | Component / flow | Requirement IDs | Category | Impact | Likelihood | Severity | Status |
|---|---|---|---|---|---|---|---|
| F-01 | C1/C3, startup 6.1, shared data file | FR-09, FR-11, NFR-03, FR-08 | Reliability & error handling | High (silent loss of books) | Low-Medium | **High** | Resolved (verified Stage 7, 2026-12-13) |
| F-02 | C6 RequestGuard | NFR-02 | Security | Medium | Low | Medium | Resolved (verified Stage 7, 2026-12-13) |
| F-03 | C5, C6 form decoding, C3 encoding | FR-02, NFR-03, FR-10 | Correctness | Medium | Low | Medium | Resolved (verified Stage 7, 2026-12-13) |
| F-04 | C3 save, Windows atomic move | NFR-03, FR-08, FR-10 | Reliability & error handling | Medium | Medium | Medium | Resolved (verified Stage 7, 2026-12-13) |
| F-05 | C1 / C3 / C9 test seams | NFR-06, FR-11, NFR-03 | Testability | Medium | High | Medium | Resolved (verified Stage 7, 2026-12-13) |
| F-06 | C4 locking, C1 shutdown | NFR-05, NFR-03 | Scalability & performance | Low | Low | Low | Resolved (verified Stage 7, 2026-12-13) |
| F-07 | C2 / C3 data path | FR-08, FR-11 | Reliability & error handling | Low | Low | Low | Resolved (verified Stage 7, 2026-12-13) |
| F-08 | Domain types, `AppError` | FR-10 | Component ownership | Low | Medium | Low | Resolved (verified Stage 7, 2026-12-13) |
| F-09 | C6 id parsing, flow 6.3 | FR-07 | Correctness | Low | Low | Low | Resolved (verified Stage 7, 2026-12-13) |

## 4. Finding Details

### F-01 Two instances sharing one data file lose updates (High)
- **Description:** Each instance loads the whole file into memory and rewrites the whole file on every change (D5). Nothing prevents a second instance, for example `-Dshelf.port=9090` with the default data path, from running at the same time. Each would overwrite the other's changes. Separately, the design as written (storage check before bind) meant a second instance on the same port and same data file would fail on storage, not on the port, contradicting the FR-09 acceptance criterion ("exits with a message naming the port") and the integration test planned for it.
- **Risk:** Silent loss of books (NFR-03, FR-08). R3 only covered external edits and did not address the app's own second instance.
- **Evidence:** `architecture.md` C3 save algorithm (full rewrite), R3, and 6.1 step order (load before bind); no lock mechanism anywhere.
- **Impact / likelihood / severity:** High / Low-Medium / High. Per the skill, low-likelihood data loss is at least High.
- **Decision & resolution:** Mitigated in design. Exclusive `FileChannel.tryLock()` on `books.dat.lock` held for the process lifetime (never touching `books.dat`); new `IN_USE` storage kind and exit code 4. Startup order changed to: bind socket, lock and load, then start serving, so the port error wins for FR-09 and no request is served before storage is validated.

### F-02 RequestGuard gaps (Medium)
- **Description:** The guard did not define behavior for a missing Host, `Origin: null` (sent by sandboxed or privacy-redirected contexts), `Content-Type` parameters (`; charset=UTF-8` would be wrongly rejected as written), chunked bodies (a Content-Length-only size check can be bypassed), or which port is checked when the port is 0 in tests.
- **Risk:** CSRF/DNS-rebinding protections bypassed or legitimate browser posts rejected.
- **Evidence:** C6 RequestGuard (a)-(d).
- **Impact / likelihood / severity:** Medium / Low / Medium.
- **Decision & resolution:** Mitigated in design. Guard now requires Host, checks against the actual bound port, rejects `Origin: null`, honors `Sec-Fetch-Site`, reads bodies through a bounded stream, and ignores media-type parameters.

### F-03 Text handling can silently alter data (Medium)
- **Description:** The design does not say how invalid UTF-8 in a form body is handled (the JDK default substitutes characters), nor how control characters or unpaired surrogates are treated. `URLEncoder` replaces unpaired surrogates, so what is saved could differ from what was validated and shown. Control characters also reach HTML output.
- **Risk:** Stored data differs from submitted data (NFR-03); odd records.
- **Evidence:** C3 file format, C5 rules, C6 (no decoding rule).
- **Impact / likelihood / severity:** Medium / Low / Medium.
- **Decision & resolution:** Mitigated in design. Strict UTF-8 decoding with `400 BAD_REQUEST`; C5 rejects control characters and unpaired surrogates with a field message; C3 verifies the round trip on load. This adds a validation rule beyond the requirements text (decision D15); the user may veto it.

### F-04 Atomic replace can fail on Windows (Medium)
- **Description:** `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)` can throw `AccessDeniedException` on Windows if antivirus, a backup agent or an editor has the file open (the file is advertised as human-inspectable). Every save would then fail with 500. The design also implied crash durability without stating the limit (no directory fsync).
- **Risk:** Spurious user-visible failures on the project's actual platform; overstated durability.
- **Evidence:** C3 save algorithm; failure table "Disk write fails".
- **Impact / likelihood / severity:** Medium / Medium / Medium.
- **Decision & resolution:** Mitigated in design. Bounded retry (3 retries, 50/100/200 ms) of the whole tmp-write-plus-move; durability statement narrowed to "previous or new complete file, never partial".

### F-05 Failure modes not deterministically testable (Medium)
- **Description:** The unwritable-file test had no defined deterministic method (OS permissions are unreliable on Windows and when run as admin). `Application.start(config)` offered no way to inject a failing store, so the HTTP-level `STORAGE_WRITE_FAILED` 500 path could not be tested end to end. `BookStore` was not explicitly an interface.
- **Risk:** Untested FR-11/NFR-03 failure paths or flaky tests.
- **Evidence:** C9, C1, C3.
- **Impact / likelihood / severity:** Medium / High / Medium.
- **Decision & resolution:** Mitigated in design. `BookStore` interface, `FileBookStore`, `FileMover` seam, `Application.start(config, store)` overload; unwritable simulated via a parent-is-a-file path and a path that is a directory.

### F-06 Lock scope and shutdown (Low)
- **Description:** One lock covered reads and the disk write, so dashboard reads wait behind fsync; shutdown did not wait for an in-flight save.
- **Risk:** Occasional latency; abrupt stop mid-save (still safe due to atomic replace).
- **Impact / likelihood / severity:** Low / Low / Low.
- **Decision & resolution:** Mitigated in design. Volatile immutable snapshot for reads; `server.stop(2)` before releasing the lock.

### F-07 Relative data path (Low)
- **Description:** `-Dshelf.data=books.dat` yields a null parent directory, which breaks directory creation and the probe.
- **Impact / likelihood / severity:** Low / Low / Low.
- **Decision & resolution:** Mitigated in design. `AppConfig` absolutizes and normalizes the path.

### F-08 Ownership of `AppError` and domain types (Low)
- **Description:** Domain types were "owned by C4/C5", while C6 also creates `AppError`s (for example `FORBIDDEN_ORIGIN`) and owns the HTTP mapping.
- **Impact / likelihood / severity:** Low / Medium / Low.
- **Decision & resolution:** Mitigated in design. Package `domain` owned by C4; the code to HTTP mapping owned solely by C6.

### F-09 Id overflow (Low)
- **Description:** A numeric id above `Long.MAX_VALUE` would throw `NumberFormatException`, which flow 6.3 only described as "non-numeric".
- **Impact / likelihood / severity:** Low / Low / Low.
- **Decision & resolution:** Mitigated in design. Overflow mapped to `BOOK_NOT_FOUND` (404).

## 5. Agreed Design Decisions

The user approved all mitigations below on 2026-12-13, including exit code 4 with bind-first startup (F-01) and rejecting control characters (F-03, D15). They are written into `architecture.md`.

| Finding | Proposed decision & exact mitigation | Rationale | Who agreed | Date |
|---|---|---|---|---|
| F-01 | Lock file `books.dat.lock` via `FileChannel.tryLock()`; `IN_USE`; exit 4; order: bind, lock+load, start | Prevent lost updates; keep FR-09 port message | User (Stage 3 approval) | 2026-12-13 |
| F-02 | Guard: required Host on bound port, `Origin: null` rejected, `Sec-Fetch-Site`, bounded body, media-type parameters ignored | Close bypasses | User (Stage 3 approval) | 2026-12-13 |
| F-03 | Strict UTF-8 (`400 BAD_REQUEST`), reject control chars/unpaired surrogates (D15) | No silent data alteration | User (Stage 3 approval) | 2026-12-13 |
| F-04 | 3 retries with back-off on move failure; narrowed durability claim | Windows reality | User (Stage 3 approval) | 2026-12-13 |
| F-05 | `BookStore` interface, `FileMover`, `start(config, store)`, deterministic unwritable simulation | Testability | User (Stage 3 approval) | 2026-12-13 |
| F-06 | Volatile snapshot; `stop(2)` then unlock | Latency, clean stop | User (Stage 3 approval) | 2026-12-13 |
| F-07 | Absolutize data path | Avoid null parent | User (Stage 3 approval) | 2026-12-13 |
| F-08 | `domain` package owned by C4; C6 owns HTTP mapping | Clear ownership | User (Stage 3 approval) | 2026-12-13 |
| F-09 | Catch overflow, 404 | Correct error mapping | User (Stage 3 approval) | 2026-12-13 |

## 6. Proposed Mitigations

| Finding | Status |
|---|---|
| F-01 | Resolved (verified Stage 7, 2026-12-13) |
| F-02 | Resolved (verified Stage 7, 2026-12-13) |
| F-03 | Resolved (verified Stage 7, 2026-12-13) |
| F-04 | Resolved (verified Stage 7, 2026-12-13) |
| F-05 | Resolved (verified Stage 7, 2026-12-13) |
| F-06 | Resolved (verified Stage 7, 2026-12-13) |
| F-07 | Resolved (verified Stage 7, 2026-12-13) |
| F-08 | Resolved (verified Stage 7, 2026-12-13) |
| F-09 | Resolved (verified Stage 7, 2026-12-13) |

All nine findings were implemented in Stage 5, reviewed in Stage 6 and verified in Stage 7 (user-approved 2026-12-13), so all are Resolved. None is an accepted risk.

## 7. Architecture Update Actions

| Finding | Sections of `architecture.md` changed | Result |
|---|---|---|
| F-01 | Matrix (FR-09, NFR-03); diagram; C1 startup order, exit code 4, shutdown; C3 lock, owned data, `IN_USE`; 6.1; failure table; section 8; C9 tests; D14; R3 | Resolved (verified Stage 7, 2026-12-13) |
| F-02 | C6 RequestGuard; section 8; failure table; C9 tests | Resolved (verified Stage 7, 2026-12-13) |
| F-03 | C5 rules; C3 file format; C6 guard (e); error table and routes (`BAD_REQUEST`); failure table; D15; matrix NFR-03 | Resolved (verified Stage 7, 2026-12-13) |
| F-04 | C3 save algorithm; failure table; C9; D16 | Resolved (verified Stage 7, 2026-12-13) |
| F-05 | C1 purpose; C3 purpose; C9; matrix NFR-06 | Resolved (verified Stage 7, 2026-12-13) |
| F-06 | C4 concurrency rule; C1 shutdown; D16 | Resolved (verified Stage 7, 2026-12-13) |
| F-07 | C2 error contract | Resolved (verified Stage 7, 2026-12-13) |
| F-08 | Section 4 intro | Resolved (verified Stage 7, 2026-12-13) |
| F-09 | 6.3 | Resolved (verified Stage 7, 2026-12-13) |

Banner of `architecture.md` updated to state the revisions are pending Stage 3 approval. Change Log has one row per finding.

## 8. Accepted Risks

None. No risk has been accepted by the user.

## 9. Open Questions

None blocking. For the user to confirm or veto at approval: (a) new exit code 4 and the bind-first startup order (F-01); (b) rejecting control characters in Title/Author instead of sanitizing (F-03, D15). The existing residual risks R1-R7 in `architecture.md` are unchanged apart from R3.

## 10. Approval Gate

- **Current status: Approved.**
- Gate condition: zero Critical/High open. Met at Stage 3 (mitigated in design) and confirmed at Stage 7 (F-01..F-09 Resolved; no Critical).
- Approved by: the user. Date: 2026-12-13.
