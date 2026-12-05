---
phase: 02-vault-and-import
plan: 17
status: partial — Task 2 waits on 02-15 Task 3 (operator's Google Cloud setup + D-18 spike)
tasks_done: 2 of 3 (Tasks 1 and 3)
plan_head_before: aadf054f46cb40c2f2c50fa6d74c9dfc59bfbc8d
resume_signal: "spike done"
---

# 02-17 PARTIAL: the shared Drive inbox and Android DriveAuth are built; the variant waits for the spike

This is not the plan SUMMARY. `02-17-SUMMARY.md` is written only after Task 2 is built from the `DRIVE-BUILD:` line and the CI gate is green.

The orchestrator decided (logged in `~/.claude/council/log/holo.md`) to run only the tasks that do not depend on the spike: Task 1 and Task 3. Neither needs the `DRIVE-BUILD` value:
- Task 1 is "shared by every variant". It lists `drive-spike.md` under read_first, but no code reads it.
- Task 3 is the Android grant.

Task 2 was not started. No variant was guessed.

## Done

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `c5c3ac6` | **Importer:** `ImportOrigin` (`Local`, `Drive(fileId, md5, sizeBytes)`) and `ImportSource.origin`, per C-11. A Drive origin passes `Expectation(etag = md5Checksum, expectedSize = size, source = DRIVE)` and writes `sourceKind = DRIVE`, `sourceKey = fileId`, id `drive:<fileId>`. A vault reject quarantines the staged copy, and `ImportOutcome.Refused` now carries `vaultReason`. **Ledger and inbox:** `DriveInboxDao` `byId` / `upsertSeen` / `setState` / `observeCounts`, plus `DriveInboxState` and `DriveInboxCounts`. `drive/DriveInbox.importFiles` implements the C-14 algorithm. **Wiring:** `DriveClient.openMedia` (and `download`, now built on it), `AppGraph.driveInbox`. **FakeDrive:** two new knobs, `listedMd5` and `mediaFailures`. **Tests:** `DriveInboxTest`, 9 cases. |
| 3 (RED) | `ca2caee` | `AndroidDriveAuthTest`, 4 cases. Proof of RED: `:androidApp:testDebugUnitTest` failed to compile with `Unresolved reference 'driveStateFor'` / `pickedIds`. |
| 3 (GREEN) | `f6379f8` | **`AndroidDriveAuth`** (drive.file only; no Google token stored): `restore`, `connect`, `bearer`, `disconnect` (uses `revokeAccess`), and `pick` with the native Picker. **Pure functions:** `driveStateFor` and `pickedIds`. **Host wiring:** the `DriveResolutionHost` interface, which MainActivity implements with a `StartIntentSenderForResult` launcher; `AndroidPlatform.driveAuth`. **Build:** `implementation(libs.play.services.auth)` (catalog pin 22.0.0, unchanged) and the Licensee entry `allowUrl("https://developer.android.com/studio/terms.html")`. |

Gates. Each was re-run in this session as written, and every count below was read from the JUnit XML.
- **Task 1 `<verify>` as written** (`scratchpad/t1-gate.sh`): exit 0, and no `FAIL:`/`MISSING:` lines.
  - DriveInboxTest 9/9: importOneId, md5Mismatch, noReimport, md5ChangedRetries, googleNativeSkipped, sameAudioAsImport, networkErrorNeedsAttention, onlyGetsAndOneCreate, noNamesInLogs.
  - ImporterTest 9/9.
  - DriveClientTest 8/8.
  - **Tracer feedback gate:** after the commit, the gate ran again end to end and exited 0, with a fresh XML timestamp.
  - **Mutation proofs** (each source was restored from a byte copy, and `cmp` confirmed the restore):
    - Drive's MD5 dropped from the expectation: md5Mismatch, importOneId and noReimport failed (3 of 9).
    - The ledger skip disabled: noReimport failed.
- **Task 3 `<verify>` as written** (`scratchpad/t3-gate.sh`): exit 0.
  - assembleDebug, testDebugUnitTest and licenseeDebug all passed. The no-token grep is clean.
  - Android unit tests: 37 tests, 0 failures, 0 skipped. That includes AndroidDriveAuthTest 4/4, ManifestContractTest 7, BackupRulesTest 3 and AndroidImportTest 14.
  - **Mutation proofs:**
    - With the `allowUrl` line removed, `licenseeDebug` failed: "Unknown license URL 'https://developer.android.com/studio/terms.html' is NOT allowed", once for each Play services artifact.
    - With `hasResolution` ignored in `driveStateFor`, needsResolution failed (1 of 4).
- **`scripts/gw :shared:jvmTest --rerun`:** 309 tests, 0 failures, 0 skipped. This includes PrivacyLogTest, HttpGuardTest and AppGraphE2ETest.
- **`scripts/gw check :androidApp:assembleDebug`:** exit 0.
  - shared jvmTest: 309 tests, 0 failures.
  - desktopApp jvmTest: 65 tests, 0 failures.
  - Android testDebugUnitTest: 37 tests, 0 failures.
  - appNameScan and licenceHeaderScan clean. `no-delete: ok (4 allowed hits, 0 pending)`, which means the Importer's new quarantine call did not add a banned pattern.
- **Python self-tests:** the 5 CI self-tests (privacy scan, sdk spike, licence header, ignore rules, evidence tools) all exit 0.
- **`bash scripts/privacy-scan.sh`:** `PRIVACY-SCAN hits=0`. Re-run before the PARTIAL commit.
- **Not yet:** CI on a head containing this plan (`done_requires_ci_gate: true`; hub file `androidApp/build.gradle.kts`). **Pending CI.** The orchestrator pushes. This is windows #24.
- **Not provable on the JVM:** AndroidDriveAuth against real Play services (connect, the Picker, bearer, disconnect). The plan assigns that to 02-18 on the Fold. It also needs the Android OAuth client from 02-15 operator step A.6 (package `com.markxailabs.markora` plus the debug SHA-1). No real Google sign-in was attempted, and no client id, secret or token was created or read.

## Deviations so far (for the SUMMARY)

1. **[Rule 3] `DriveClient.openMedia(id) { input -> … }` instead of `openMedia(id): InputStream`.**
   - Ktor streams a response body only inside `execute { }`. A bare `InputStream` return would either buffer the whole body in memory (up to 2 GiB) or need an unstructured coroutine.
   - With the block, the stream stays inside the response scope, and a non-2xx status throws `DriveError` before the importer runs. A 500 is therefore NEEDS_ATTENTION.
   - `ImportSource.open` stays `() -> InputStream` and returns the stream that is already open.
   - `download` is now built on `openMedia`. DriveClientTest stays 8/8.
   - ⚡ Council-selected (Tier 1, local and reversible): the structured scope, because the project rules ban new coroutine leaks.
2. **A Drive file whose bytes changed in Drive becomes its own recording, under id `file:<sha256>` with `sourceKind = DRIVE`.**
   - The first version holds `drive:<fileId>`. D-09 says "different hashes are never merged", and the C-03 trigger forbids changing a recording's audio.
   - Without this, the new bytes would have been committed with no recording and the ledger would have read IMPORTED: a silent miss.
   - This choice is local and covered by `md5ChangedRetries`. **Open for the orchestrator or council (Phase 8 identity):**
     - C-03's frozen keys do not cover a changed Drive file.
     - Two devices that see different versions first will disagree on which version holds `drive:<fileId>`.
     - Recorded as windows #26. No verdict is claimed in the council's name.
3. **`ImportOutcome.Refused(reason, vaultReason = null)`.**
   - The ledger needs the reason word `MD5_MISMATCH` (vault `ETAG_MISMATCH`). It must get it without a new `RefuseReason`, because a new reason would mean new UI copy.
   - The field defaults to null and is set on every vault reject. Local outcomes are otherwise unchanged.
4. **A Drive origin quarantines the staged copy on a vault reject** (C-04: "Any failure → Rejected → VaultStore.quarantine"). Local imports still discard the staged copy, as before ("Local behaviour unchanged").
5. **DriveInbox rules beyond the plan text:**
   - A listed size over 2 GiB is REJECTED `TOO_LARGE` without a download.
   - Any other `TOO_LARGE` means the disk refused the staging write, so it is NEEDS_ATTENTION.
   - `GRANT_LOST` means the stream broke mid-copy, so it is NEEDS_ATTENTION `NETWORK`.
   - Any other vault reject is REJECTED with the vault reason name.
   - Folders are Google-native, so they are REJECTED `NOT_AUDIO`.
6. **`DriveInboxDao.get` was renamed to `byId`** (it had no callers). Added `resetIfChanged`, the `@Query` that `upsertSeen` uses inside one `@Transaction`, plus `DriveInboxState` and `DriveInboxCounts`.
7. **[Rule 1] The Android Picker request adds `PICKER_OAUTH_TRIGGER = "true"` and `Prompt.CONSENT`.** Google's Picker guide requires both for Android (developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker, Android section), and the plan did not list them.
   - The pinned play-services-auth 22.0.0 has every Picker `ResourceParameter`, `revokeAccess` and `clearToken` (checked with `javap` on the resolved AAR).
   - So there is no SAF fallback, no catalog version change, and no disconnect deviation.
8. **`revokeAccess` needs the `Account`.** In 22.0.0 only `AuthorizationResult.toGoogleSignInAccount()` (deprecated) provides it, so that line carries `@Suppress("DEPRECATION")` with the reason.
9. **[Rule 2] Android `restore()`:**
   - It does a silent authorize at Settings init. An existing drive.file grant reads Connected.
   - Anything else stays Disconnected, because a never-connected app also gets a pending resolution and must not show "Reconnect".
   - `bearer()` turns a pending resolution into NeedsReconnect only when the state was Connected.
10. **`DriveResolutionHost` (Android).** MainActivity implements it, and AndroidDriveAuth finds it through `activityRef`. The reply goes back through a static `deliver`, the same pattern as `CustomTabsAuthBrowser`, so a recreated activity still completes the waiting call.
11. **TDD shape for Task 3.**
    - The implementation was drafted before the test. To get a genuine RED, it was moved out of the tree (copied to the scratchpad; the three modified files were reset with per-file `git checkout --`).
    - The test was then committed RED with the compile failure as proof.
    - The implementation was restored byte for byte for GREEN.
12. **Extra assertions beyond the plan's case list:**
    - FETCHING is observed while the bytes are staged (through a decode-check probe).
    - Every DriveInboxTest also asserts its own Drive traffic was GET-only plus at most one folder create.
    - Folders are NOT_AUDIO.
    - `pickedIds` drops values that are not Drive-id shaped.
13. **User-visible on Android now:** `PlatformServices.driveAuth` is no longer null on Android, so the Settings Drive row shows "Connect Google Drive".
    - Until the operator creates the Android OAuth client, tapping it ends in `DriveAuthError("authorize-failed")`. That is logged as the status code only.
    - Android cannot detect "not configured": Android OAuth clients are matched by package and SHA-1, not by an id in the app.
    - The 02-18 Fold run proves the configured path.

Windows ledger entries added: #24 (CI pending on a head with 02-17), #25 (Task 2 not built), #26 (changed-Drive-file identity, deviation 2).

## What remains

1. The 02-15 operator steps (`02-15-PARTIAL.md`, "Operator steps"), including step A.6, the Android client. Then reply "spike done". The 02-15 continuation then captures `evidence/raw/drive-spike.md` with its single `DRIVE-BUILD:` line.
2. Then the 02-17 continuation (Claude) runs Task 2 exactly as `02-17-PLAN.md` states:
   - read the one `DRIVE-BUILD:` line and build only that branch, TDD (RED commit, then GREEN);
   - add the variant's two DriveInboxTest cases and `SettingsUiTest.driveInboxLine`;
   - add LocalPrefs keys to C-02 only if that variant uses them;
   - if the variant runs `driveInbox.scan()` from `AppGraph.wake`, a scan error sets NEEDS_ATTENTION rows and never fails the wake;
   - run the Task 2 `<verify>` as written, then the plan `<verification>` (`scripts/gw :shared:jvmTest :desktopApp:jvmTest :androidApp:testDebugUnitTest`), `scripts/gw check :androidApp:assembleDebug`, and `bash scripts/privacy-scan.sh`.
3. Then it writes `02-17-SUMMARY.md`. The SUMMARY must record:
   - the DRIVE-BUILD outcome that was built;
   - every commit, including `c5c3ac6`, `ca2caee` and `f6379f8`;
   - `commits:` measured from `plan_head_before: aadf054f46cb40c2f2c50fa6d74c9dfc59bfbc8d`;
   - the deviations above plus any from Task 2;
   - `actuals` against the 180000-token estimate;
   - the CI run id once green.
4. It marks windows #25 fixed (and #24 once CI is green), and updates STATE and ROADMAP. Do NOT mark SYNC-04 complete while any other phase-2 plan that lists it is still open.
5. CI green on a head containing this plan (`done_requires_ci_gate`).
