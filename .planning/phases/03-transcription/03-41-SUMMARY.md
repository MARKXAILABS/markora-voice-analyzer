---
phase: 03-transcription
plan: 41
subsystem: database
status: complete
tags: [room3, schema-v2, money-ledger, foreign-key, source-census]
requires:
  - phase: 03-transcription
    provides: "03-01: schema v2, ProviderRequestDao, TranscriptRunTest"
provides:
  - "Column provider_request.recordingId: not null, foreign key to recording (RESTRICT), indexed; 2.json written again by the build, still version 2"
  - "ProviderRequestDao.open(id, recordingId, deviceId, provider, payloadKey, uploadMs, resubmitOfId, nowMs): the one statement that adds a ledger row, state fixed as UPLOADING"
  - "ProviderRequestOpenTest.oneWayIn: fails when a second way into the ledger appears"
affects: [03-02, 03-05, 03-06, 03-11, 03-25, 03-28, 03-39]
estimate:
  tokens: 45000
actuals:
  tokens: 5300
  tasks: 2
  commits: 5
plan_head_before: 41cb08681036846ec2d1abacced728c818bee358
tech-stack:
  added: []
  patterns:
    - "A rule about SQL is checked in two places: Room's generated classes show what annotations add, the main sources show raw SQL"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/RequestCostTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/ProviderRequestOpenTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptEntities.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/ProviderRequestDao.kt
    - shared/schemas/com.markxailabs.markora.db.VaultDatabase/2.json
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/TranscriptRunTest.kt
key-decisions:
  - "The cost of a recording is the sum over the rows that name it; the way through the payload key stays in the test as the control"
  - "The entity insert is gone, not hidden: open is one @Query with 'UPLOADING' in its text"
patterns-established:
  - "Histories in ledger tests follow what decide allows, so they should stay valid once the triggers of 03-02 exist"
requirements-completed: [STT-01]
coverage:
  - id: D1
    description: "A part that was planned again costs its own recording every request it made; a duplicate that uses the kept answer costs nothing"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/RequestCostTest.kt#rePlannedPartCostsItsOwnRecording"
        status: pass
    human_judgment: false
  - id: D2
    description: "A paid request always names a recording that exists"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/RequestCostTest.kt#requestNamesARealRecording"
        status: pass
    human_judgment: false
  - id: D3
    description: "Live code can add a ledger row only as UPLOADING, through one statement"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/ProviderRequestOpenTest.kt#opensAsUploading"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/ProviderRequestOpenTest.kt#oneWayIn"
        status: pass
    human_judgment: false
  - id: D4
    description: "Schema v2 is still version 2 and only adds; 1.json equals main"
    verification:
      - kind: other
        ref: "bash scripts/schema-freeze-check.sh and the field check of 2.json in the Task 1 gate"
        status: pass
    human_judgment: false
  - id: D5
    description: "The whole suite is green in CI on a head that contains this plan"
    verification:
      - kind: other
        ref: "CI on the pull request head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push and the CI wait belong to the orchestrator and had not happened when this was written"
duration: 8 min
completed: 2026-12-29
---

# Phase 3 Plan 41: Whose request, and one way into the ledger Summary

**Every paid request now stores the recording that caused it, and one SQL statement with the word UPLOADING in its text is the only way to add a ledger row.**

Both tasks are done. **Open, and the orchestrator's:** push, and CI on the pull request head. No money was spent and no request was made.

| Commit | What |
|---|---|
| `ef9a255` | test: the cost case, red on the schema of 03-01 |
| `a8a5ef0` | test: rows name their recording; `requestNamesARealRecording`; the new argument in `TranscriptRunTest` |
| `2a78f13` | feat: `recordingId` with key and index; `2.json` |
| `8d15537` | test: `opensAsUploading`, `oneWayIn`; the two helpers call `open` |
| `092a492` | feat: `open` replaces the entity insert |

## Gates

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim | 0 | before the source commit, and again on the final tree |
| Task 2 `<automated>`, verbatim | 0 | before the source commit, and again on the final tree |
| Plan `<verification>`, local part | 0 | `LaneKindsTest` 4, `JobRunnerTest` 5, `VaultCrashTest` 11, `CountsDaoTest` 1; none skipped |
| `:shared:compileAndroidMain`, once, hidden | 0 | the Android target compiles |
| `licence-header-scan`, `app-name-scan` | 0 | clean |

The plan names no suite that only CI may run. `ConfirmDialogFocusTest` was read, not run.

## Acceptance

| Criterion | Status |
|---|---|
| `rePlannedPartCostsItsOwnRecording` red on 03-01's schema with 300,000 and 300,000; its test commit first | Met |
| `git diff --exit-code -- shared/schemas` clean after the build; only `1.json` and `2.json` in the folder | Met |
| No function of `ProviderRequestDao` takes a `ProviderRequestEntity` or a state | Met |
| `oneWayIn` red for each of the four changes | Met |
| `:shared:compileAndroidMain` compiles | Met |

## The red runs

| Run | Case | Message |
|---|---|---|
| Task 1, schema of 03-01 | `rePlannedPartCostsItsOwnRecording` | `expected:<{A=450000, B=0}> but was:<{A=300000, B=300000}>` |
| Task 1, column without its foreign key | `requestNamesARealRecording` | `Expected an exception to be thrown, but was completed successfully.` |
| Task 2, `open` writing `'SENT'` | `opensAsUploading` | expected `UPLOADING`, was `SENT`, in the sixth of 17 columns |

The four changes for `oneWayIn`, each planted alone:

| Planted change | Message |
|---|---|
| 1. The word turned into a parameter (default `UPLOADING`) | `the one insert must fix the state in its own text. Expected the char sequence to contain the substring.` The text shown has `VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)` |
| 2. The entity insert put back | `the classes Room generated (12 files) must add a row to provider_request in one place, found: [… INSERT OR ABORT INTO …, … INSERT INTO …] expected:<1> but was:<2>` |
| 3. An upsert of the entity | the same sentence, `found: [… INSERT INTO …, … INSERT INTO …] expected:<1> but was:<2>` |
| 4. One raw SQL insert in `VaultDbFactory.kt` | `the main sources of [82, 138, 14] files (234 files) must add a row to provider_request in one place, found: [(ProviderRequestDao.kt, …), (VaultDbFactory.kt, insert into provider_request …)] expected:<1> but was:<2>` |

- In runs 1 to 4 `opensAsUploading` stayed green. Only `oneWayIn` sees these changes.
- Two more trials: a trigger's `BEFORE INSERT ON provider_request` in `VaultDbFactory.kt` left the case green, and a missing generated folder failed it with `Room's generated classes are not at …: nothing was checked`.
- Nothing of any trial is left: after the last one `git diff --exit-code` over the whole tree returned 0, and both gates ran after that.
- `oneWayIn` reads 12 generated files and 234 main source files (82 shared, 138 desktop, 14 Android). It prints both counts.
- `check tdd-red-evidence` was not used: it reads TAP output only, and Gradle writes JUnit files. The messages above come from those files.

## What changed in the schema

By `git diff` of `2.json`: the column, its index, its foreign key, the create statement, and the identity hash. Nothing else. The generated migration still holds only 6 `CREATE TABLE` and 10 index statements.

## Decisions Made

None beyond the plan.

## Deviations from Plan

- **The test commits `a8a5ef0` and `8d15537` do not compile alone.** The column and `open` come in the commit after each. The first red test, `ef9a255`, compiles and fails on its numbers.
- **`oneWayIn` checks a little more than asked:** the statement in the sources must be the same text as the one Room generated, and nine samples (five that count, four that do not) test the search itself. Java files of the main sources are read too.
- **`requestNamesARealRecording` has a control:** the same row with a real recording goes in.

**Total deviations:** 3 small ones, none in schema, contract or dependencies.

## Not verified, and what later plans must know

- **CI has not judged this code.**
- **The triggers of 03-02 do not exist yet.** The histories in the new tests follow what `decide` allows, so they should pass them. 03-02 will show it.
- `oneWayIn` cannot see a table name that is put together at run time.
- As the plan accepts: a change only in the desktop or Android sources does not make Gradle run `oneWayIn` again on a warm build. A fresh CI build runs it.
- A database file made by a build between 03-01 and this plan is refused by Room. What to do stands in 03-CONTRACTS.md #c-14-real-vault; the version is not raised.
- STT-01 is copied into `requirements-completed` as the template asks. It is **not** finished: other plans of this phase declare it too.

## Issues Encountered

None.

## Known Stubs

None.

## Next Phase Readiness

03-02 can write the triggers: every live row arrives as `UPLOADING`. 03-28 calls `open` from `Ledger`; `costMicroUsd` is still written by nobody until 03-39.

## Self-Check: PASSED

Both new files exist, the five commits are in `git log`, and both gates ran on the final source tree.
