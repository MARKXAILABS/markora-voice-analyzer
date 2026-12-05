---
phase: 02-vault-and-import
plan: 04
subsystem: vault
tags: [no-delete, room3, sqlite-triggers, ktor, s3-range-resume, ogg-crc, crash-injection, backoff]

requires:
  - phase: 02-vault-and-import (02-01)
    provides: VaultStore/VaultFs/DownloadJob/JobRunner tracer, JobDao.enqueue(nowMs), Expectation.streamSha256, TARGET_DAMAGED, HttpClients, FakeS3/FakeNet, schema v1
provides:
  - "scripts/no-delete-scan.sh + allowlist (6 sites) + 46-plant self-test, both in root check (:noDeleteScan, :noDeleteScanSelfTest)"
  - "Four no-delete triggers created on every open (no_delete_recording, no_delete_audio_blob, audio_blob_immutable, recording_never_unsafe)"
  - "HttpGuardTest; HTTP guard reads byte-array Drive bodies and refuses unreadable JSON bodies"
  - "Durable DownloadJob: Range + If-Match resume, 200/412/416 handling, 403 re-resolve uncounted, disk-full BLOCKED with partial kept, WAITING_REMOTE for unfinished upload and auth loss, duplicateOfId"
  - "JobRunner C-05 backoff (30 s doubling, FAILED when the delay reaches 6 h), unblockIfSpace, WaitRemote errorKind"
  - "VaultVerify (SHA/LEN/ETAG/OGGCRC/DUR), OggOpusReader.scanPages, VaultStore.quarantine/startupCheck/CommitStep onStep, AudioBlobDao.markLost/markRestored/allPresent, RecordingDao.setDuplicateOf/firstByAudio/plaudIdsByAudio"
  - "FakeS3 fault knobs; tests NoDeleteTriggerTest(3), HttpGuardTest(7), DownloadJobTest(12), VaultVerifyTest(20), VaultCrashTest(8)"
affects: [02-06, 02-08, 02-10, 02-11, 02-14, 02-17, 02-18, 02-19]

actuals:
  tokens: 26939
  tasks: 3
  commits: 5
plan_head_before: ece86923feacb38af8e0cf3ed81b155ce3b3b436

tech-stack:
  added: []
  patterns:
    - "Gate script + Python red/green self-test in throwaway git repos, wired into root check as Exec tasks"
    - "Crash injection: VaultStore(onStep) hook before each D-07 commit step; SimulatedCrash is an Error so the JobRunner leaves the job RUNNING like a dead process"
    - "Mutation proof: each new test class was run against deliberately broken sources and failed (see Verification)"

key-files:
  created:
    - scripts/no-delete-scan.sh
    - scripts/no-delete-allowlist.txt
    - scripts/test_no_delete_scan.py
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultVerify.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/NoDeleteTriggerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/net/HttpGuardTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/DownloadJobTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultVerifyTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultCrashTest.kt
  modified:
    - build.gradle.kts
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/db/VaultDbFactory.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultFs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/AudioBlobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeS3.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/TracerE2ETest.kt

key-decisions:
  - "No-delete scan pathspecs use git :(glob) magic: the literal shared/src/*Main* also scanned test files whose name contains Main (proven on a scratch repo)"
  - "The scan also bans case-insensitive SQL DELETE FROM / DROP, INSERT OR REPLACE / REPLACE INTO (REPLACE deletes without firing DELETE triggers), Files.move, moveTo and overwrite = true"
  - "SQLite recursive_triggers is not enabled: it is per connection and Room's onOpen runs on one pooled connection only; the REPLACE bypass is closed by the scan instead"
  - "A 416 whose Content-Range total equals the kept partial verifies the partial instead of re-downloading (D-07 step 4); other 416s restart"
  - "JobDao.enqueue also re-queues a DONE job whose recording is no longer safe, so the startup check's lost files are downloaded again"
  - "Auth loss (NeedsReconnect, DifferentAccount) parks downloads as WAITING_REMOTE with errorKind AUTH; WaitRemote carries its errorKind"
  - "JobRunner.unblockIfSpace takes the free bytes; each BLOCKED/DISK_FULL job needs (progressTotal - progressDone) + 200 MB (D-07 margin)"
  - "A lost recording whose re-download yields different bytes is never rebound (Failed VERIFY_FAILED, new bytes kept in the vault)"

patterns-established:
  - "Every gate is proven both ways: the self-test plants each banned form; each Kotlin test class was mutation-checked against a broken source"
  - "Download durability state lives in the job row (remoteRef = ETag, progress, phase) and the staging partial; never a URL"

requirements-completed: [SYNC-02]

coverage:
  - id: D1
    description: "No-delete static scan with allowlist and red/green self-test in ./gradlew check"
    requirement: SYNC-02
    verification:
      - kind: other
        ref: "python3 -I scripts/test_no_delete_scan.py (46 ok plant_ + 12 named cases)"
        status: pass
      - kind: other
        ref: "bash scripts/no-delete-scan.sh -> no-delete: ok (9 allowed hits, 0 pending); exits 1 with an untracked planted File(x).delete() in desktopApp/src/jvmMain and shared/src/jvmCommonMain"
        status: pass
      - kind: other
        ref: "scripts/gw check --dry-run lists :noDeleteScan and :noDeleteScanSelfTest"
        status: pass
    human_judgment: false
  - id: D2
    description: "DB triggers refuse deletes and hash/size rewrites on fresh and migrated databases"
    requirement: SYNC-02
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/NoDeleteTriggerTest.kt (3 cases)"
        status: pass
    human_judgment: false
  - id: D3
    description: "HTTP factory refuses DELETE, Drive trash, foreign hosts, http and IP/loopback S3 before sending; no Authorization reaches S3; read-only Plaud tool enum; one HttpClient factory"
    requirement: SYNC-02
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/net/HttpGuardTest.kt (7 cases)"
        status: pass
    human_judgment: false
  - id: D4
    description: "Durable downloads: resume, range ignored, ETag changed, URL expiry, disk full, waiting upload, auth loss, backoff cap, lease expiry, duplicate, verify rejected, no URL in logs/DB"
    requirement: SYNC-02
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/DownloadJobTest.kt (12 cases)"
        status: pass
      - kind: e2e
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/TracerE2ETest.kt (3 cases)"
        status: pass
    human_judgment: false
  - id: D5
    description: "Full verification (SHA/LEN/ETAG/OGGCRC/DUR) for Opus and Vorbis Ogg, quarantine of damaged bytes, ported legacy import guarantees"
    requirement: SYNC-02
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultVerifyTest.kt (20 cases, 6 ported_)"
        status: pass
    human_judgment: false
  - id: D6
    description: "Crash at each commit step never shows a recording falsely safe and recovers; startup check demotes missing/truncated files and a re-download restores them"
    requirement: SYNC-02
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultCrashTest.kt (8 cases)"
        status: pass
    human_judgment: false
  - id: D7
    description: "Phase PR full CI lane green on a head containing this plan (root build.gradle.kts is a hub file, C-12); includes the scan under Ubuntu's mawk and the self-test under CI's python3"
    requirement: SYNC-02
    verification:
      - kind: other
        ref: "gh run list --commit <phase head> (MARKXAILABS/markora-voice-analyzer#3)"
        status: unknown
    human_judgment: true
    rationale: "Pending CI: the orchestrator pushes after this plan returns; done_requires_ci_gate: true. Local check is green; the CI verdict has not run yet."

duration: 19min
completed: 2026-12-05
status: complete
---

# Phase 02 Plan 04: No-delete gate, durable downloads and proven-safe vault Summary

**A planted delete now fails `./gradlew check` (scan + 46-plant self-test), SQLite triggers refuse deletes and hash rewrites, the HTTP factory refuses DELETE/trash before sending, and downloads resume with Range + If-Match, wait instead of failing, back off 30 s to 6 h, and become safe only after SHA/LEN/ETAG/Ogg-CRC/duration checks; crash injection at all five commit steps never yields a falsely safe recording.**

## Performance

- **Duration:** 19 min
- **Started:** 2026-12-05T15:31:49Z
- **Completed:** 2026-12-05T15:50:48Z
- **Tasks:** 3 (tracer + 2 auto)
- **Files modified:** 24 (9 created, 15 modified)

## Accomplishments

- **D-14 layer 3 and 4 (CI):** `scripts/no-delete-scan.sh` scans tracked and untracked main sources (C-16 patterns plus the hardening below); an unmarked hit prints `UNMARKED <path>:<line>`, an unregistered or misplaced marker `FOREIGN`, a count drift `STALE`, a missing registered file `PENDING`. `scripts/no-delete-allowlist.txt` registers the six sites: `staging-discard`, `vault-commit-move`, `quarantine-move` (VaultFs.kt), `http-guard-delete` (HttpClients.kt), `legacy-drop-import` ×3 (DropImport.kt), `legacy-import-copier` ×2 (ImportCopier.kt). The self-test plants all 46 banned forms one per repo as untracked files, across five source-set roots, and checks 12 named cases.
- **D-14 layer 2 (runtime):** four triggers created with `CREATE TRIGGER IF NOT EXISTS` in `RoomDatabase.Callback.onOpen` on every open; the HTTP guard now reads byte-array Drive bodies and refuses streamed JSON bodies it cannot read.
- **D-07 durability:** DownloadJob resumes a kept partial (`Range: bytes=<n>-` + `If-Match`), writes fresh on a 200, restarts on 412/416, verifies a partial that a 416 shows is already complete, re-resolves an expired URL twice without counting an attempt, blocks on disk full (pre-flight or ENOSPC) with the partial unchanged, parks unfinished uploads and auth loss as WAITING_REMOTE, and keeps the partial when a body ends short. JobRunner applies `min(30 s × 2^(attempt−1), 6 h)`, and the attempt that reaches 6 h ends FAILED; `runDue` first unblocks disk-full jobs that now have room.
- **D-13 safe:** VaultVerify computes SHA-256 and MD5 in one read-back pass, then checks LEN, plain-ETag MD5 (multipart → `etag-multipart`), a codec-agnostic Ogg page walk (CRC + EOS, so Vorbis passes without OpusHead), and Opus duration within `max(1 s, 0.5 %)`. Rejected bytes are quarantined, the job is `Failed(VERIFY_FAILED)`, and the row reads DAMAGED. A damaged file at the content name is quarantined, never overwritten. The startup check demotes missing or wrong-size blobs to MISSING and re-queues their Plaud rows. A byte-identical re-download calls `markRestored`.
- **D-09:** a second Plaud recording with identical bytes gets `duplicateOfId` in the same transaction. The file is stored once.

## Task Commits

1. **Task 1: no-delete gate (tracer)**: `385abdc` (feat), plus source fixes `a7564d7` (fix: HTTP guard byte-array bodies) and `b6f69b8` (fix: scan bans move/overwrite forms)
2. **Task 2: durable downloads**: `f93ea39` (feat)
3. **Task 3: verify, quarantine, startup check, crash injection**: `2ac348d` (feat)

**Plan metadata:** recorded in the docs commit that adds this file.

Tracer feedback gate (auto mode): the Task 1 `<verify>` ran end to end and passed (`TASK1-VERIFY-PASS`) on the same tree committed as `385abdc` (no change in between). ⚡ Tracer verified end-to-end, expanding.

## Verification (commands run in this session)

| Gate | Result |
|---|---|
| Task 1 `<verify>` verbatim | PASS: self-test 43 → (after b6f69b8) 46 `ok plant_` + 12 named; scan ok; `check --dry-run` lists both tasks; NoDeleteTriggerTest 3/3, HttpGuardTest 7/7; both planted untracked deletes made the scan exit 1 |
| Task 2 `<verify>` verbatim | PASS: DownloadJobTest 12/12 with all 12 case names present, TracerE2ETest 3/3 |
| Task 3 `<verify>` verbatim | PASS: VaultVerifyTest 20/20 (6 `ported_`, `vorbisOggPasses`, `vorbisFlippedByteFails`), VaultCrashTest 8/8, DownloadJobTest green, `quarantine-move … 1` registered, scan ok, DropImportTest 12/12, ImportCopierTest 14/14 |
| `scripts/gw check :androidApp:assembleDebug` | BUILD SUCCESSFUL. `:shared:jvmTest` 111 tests across 15 classes, 0 failures, 0 skipped; `:desktopApp:jvmTest` 30 tests, 0 failures; `:androidApp:testDebugUnitTest` 14 tests, 0 failures; `:noDeleteScan`, `:noDeleteScanSelfTest`, `:appNameScan`, `:licenceHeaderScan`, lint ran |
| `scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=171` |
| app-name, licence-header and schema-freeze scans | clean / clean / ok (0 frozen files) |
| Mutation proof | Each mutant failed the named tests. Self-test: drop the `renameTo` pattern → plant_10; disable the STALE check → stale_count, stale_marker_on_non_hit; drop `--untracked` → all 39 plants. Triggers: remove `addCallback` → both trigger cases. DownloadJob: no resume → resumeWithRange, rangeIgnored, etagChanged, diskFull; 403 counted → urlExpired; no quarantine → verifyRejected; no duplicate → duplicate. Vault: overwrite the damaged target → 2 ported + truncated-startup; no CRC check → 4 Ogg cases; no EOS check → page-boundary case; no markLost → 2 startup cases; Done ignores lost → 2 startup cases; no complete-416 → 3 crash cases. Every source was restored before commit (`git diff` checked) |
| Phase PR CI (hub file, `done_requires_ci_gate: true`) | **PENDING CI.** Not pushed by this executor; the orchestrator pushes. Not claimed as passed. |

## Ported legacy tests (for 02-11 and 02-14 to trim)

| Old test | New test (VaultVerifyTest) |
|---|---|
| DropImportTest.importAbcIsNamedByItsSha256 | ported_DropImportTest_importAbcIsNamedByItsSha256 |
| ImportCopierTest.copyOfAbcIsNamedByItsSha256 | ported_ImportCopierTest_copyOfAbcIsNamedByItsSha256 |
| DropImportTest.sameContentTwiceLeavesOneFile | ported_DropImportTest_sameContentTwiceLeavesOneFile |
| ImportCopierTest.identicalContentTwiceLeavesOneFile | ported_ImportCopierTest_identicalContentTwiceLeavesOneFile |
| DropImportTest.corruptExistingCopyIsReplaced | ported_DropImportTest_corruptExistingCopyIsReplaced (now asserts replace-only-through-quarantine) |
| ImportCopierTest.corruptExistingCopyIsReplaced | ported_ImportCopierTest_corruptExistingCopyIsReplaced (same) |

These ported cases use the Ogg fixture because the vault accepts only Ogg until 02-06. Not ported, because they test code that leaves with its owner rather than vault behaviour: `safeExt*` (the extension will come from the 02-06 sniffer), `dropUriDecodesToPath` and `nonFileDropUriIsRejected` (02-11 drag-drop), and `onlyContentSchemeIsShareable`, `importStatus*`, `cancelledImportIsRethrown…` and `copyRefusesUnsafeExtension` (02-14 share/SAF).

## Decisions Made

See the `key-decisions` frontmatter. Each one stays inside the plan's contracts (C-03..C-05, C-08, C-16) and tightens them where needed, with the reason recorded.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Bug] HTTP guard let a byte-array Drive body set `trashed`**
- **Found during:** Task 1 (HttpGuardTest)
- **Issue:** `HttpClients.check` read only `TextContent`, so a `ByteArrayContent` PATCH `{"trashed":true}` reached the engine.
- **Fix:** read `ByteArrayContent` too, and refuse a streamed JSON body it cannot read (`drive-body-uninspectable`). The test was not changed.
- **Files modified:** shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt
- **Committed in:** a7564d7 (separate fix commit, before the test commit)

**2. [Rule 1 - Bug] The contract pathspec `shared/src/*Main*` also scans test files**
- **Found during:** Task 1
- **Issue:** without glob magic, git's `*` crosses `/`. A scratch repo showed `shared/src/jvmTest/kotlin/MainTest.kt` matched.
- **Fix:** `:(glob)shared/src/*Main*/**` and `:(glob)desktopApp/src/*Main*/**`, with no trailing slash on the pathspec root. Self-test case `test_source_sets_out_of_scope` covers it; both planted-untracked checks in the plan gate still exit 1.
- **Committed in:** 385abdc

**3. [Rule 2 - Missing critical] Gaps in the banned-pattern list**
- **Issue:** lowercase `delete from` / `drop table`, `INSERT OR REPLACE` / `REPLACE INTO` (SQLite's REPLACE deletes rows without firing DELETE triggers), and `Files.move` / `moveTo` / `overwrite = true` (they move or replace bytes outside VaultFs) all passed the C-16 list.
- **Fix:** patterns added, each with plant cases (43 at 385abdc, then 46 at b6f69b8). The tree had no hits, so no new markers.
- **Committed in:** 385abdc, b6f69b8

**4. [Rule 2 - Missing critical] Lost files could never be re-downloaded**
- **Issue:** `JobDao.enqueue` re-queued only FAILED/BLOCKED. A recording whose file the startup check marked lost keeps a DONE job, and DownloadJob returned Done for any stored hash.
- **Fix:** enqueue also re-queues a DONE job whose recording is not safe. DownloadJob treats a lost blob as not done and calls `markRestored` on a byte-identical commit.
- **Committed in:** 2ac348d

**5. [Rule 2] A 416 for an already-complete partial**
- **Issue:** after a crash between download and commit, the whole partial sits in staging, the Range request gets 416, and the job restarted from zero.
- **Fix:** a 416 whose `bytes */<total>` equals the partial size verifies the partial (D-07 step 4). VaultCrashTest asserts a single Range request and no re-fetch for crashes at FSYNC_FILE, VERIFY and MOVE.
- **Committed in:** 2ac348d

**6. [Sequencing] Quarantine landed with Task 2**
- Task 2's DownloadJob must quarantine rejected bytes, so `VaultFs.quarantineMove`, its marker and the `quarantine-move … 1` allowlist row landed in the Task 2 commit f93ea39 rather than Task 3. The marker and the row are still in one commit, so the scan never saw STALE. Task 3's gate still finds the row.

**7. [Test alignment, not masking] TracerE2ETest verifyMethod**
- The 02-01 assertion `"SHA+LEN+ETAG"` pinned the subset that existed before this plan. C-04 requires OGGCRC and DUR for a Plaud Opus download, so it now asserts `"SHA+LEN+ETAG+OGGCRC+DUR"`. The assertion is stricter, and the source meets the contract.
- **Committed in:** 2ac348d

**8. [Naming] Plan text vs code**
- `PlaudTool` exposes `wireName`, not `wire`.
- `JobRunner.unblockIfSpace(free: Long)` takes free bytes; each job's requirement is computed from its progress columns plus the 200 MB D-07 margin.
- `WaitRemote` gained an `errorKind` with a default.
- The leaseExpiry case covers both an expired lease and a live one.

---

**Total deviations:** 5 auto-fixed (2 Rule 1, 3 Rule 2), plus 3 sequencing, alignment and naming notes.
**Impact on plan:** every fix strengthens a no-loss or no-delete guarantee; no scope was added beyond the plan's contracts.

## Issues Encountered

- BSD awk rejects newlines in a `-v` value, so the scan passes its registry through `ENVIRON` instead. The awk program avoids gawk extensions. Ubuntu's mawk (CI) could not be run here (none installed): that portability is covered only by the pending CI run.

## Known Stubs

None. Every new member is wired and exercised by a test.

## Threat Flags

None. No new endpoint, auth path or schema change. The plan's threat register (T-02-04-1..5) is mitigated as designed. T-02-04-5's banner surfacing belongs to 02-10.

## User Setup Required

None.

## Next Phase Readiness

- 02-06 replaces the Ogg-only format branch in `VaultVerify` (the ponytail comment marks it) with the sniffer's ext/mime; VaultVerify's other checks are format-agnostic.
- 02-08 must build `JobRunner(..., freeBytes = vault::freeBytes)` and call `vault.startupCheck(db)` at app start.
- 02-10 surfaces WAITING_REMOTE/AUTH and DISK_FULL as banners.
- 02-11 and 02-14 remove the legacy sites and their allowlist rows (the ported table above lists what stays covered).
- 02-18 captures the red-CI proof (planted `File("x").delete()` must give exactly `Task :noDeleteScan FAILED`).
- **Blocker for "done":** `done_requires_ci_gate: true`. The phase PR's full CI lane must go green on a head containing 2ac348d.

---
*Phase: 02-vault-and-import*
*Completed: 2026-12-05*

## Self-Check: PASSED

- FOUND: scripts/no-delete-scan.sh, scripts/no-delete-allowlist.txt, scripts/test_no_delete_scan.py, VaultVerify.kt, NoDeleteTriggerTest.kt, HttpGuardTest.kt, DownloadJobTest.kt, VaultVerifyTest.kt, VaultCrashTest.kt
- FOUND commits: a7564d7, 385abdc, b6f69b8, f93ea39, 2ac348d (`git rev-list --count ece8692..HEAD` = 5 before this docs commit)
