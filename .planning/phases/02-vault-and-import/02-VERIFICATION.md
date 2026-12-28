---
phase: 02-vault-and-import
verified: 2026-12-28T14:20:00Z
verified_head: af8929a
status: human_needed
score: 15/17 must-haves verified
covered_files: [".github/workflows/ci.yml", ".planning/REQUIREMENTS.md", ".planning/phases/02-vault-and-import/02-01-PLAN.md", ".planning/phases/02-vault-and-import/02-01-SUMMARY.md", ".planning/phases/02-vault-and-import/02-02-PLAN.md", ".planning/phases/02-vault-and-import/02-02-SUMMARY.md", ".planning/phases/02-vault-and-import/02-03-PLAN.md", ".planning/phases/02-vault-and-import/02-03-SUMMARY.md", ".planning/phases/02-vault-and-import/02-04-PLAN.md", ".planning/phases/02-vault-and-import/02-04-SUMMARY.md", ".planning/phases/02-vault-and-import/02-05-PLAN.md", ".planning/phases/02-vault-and-import/02-05-SUMMARY.md", ".planning/phases/02-vault-and-import/02-06-PLAN.md", ".planning/phases/02-vault-and-import/02-06-SUMMARY.md", ".planning/phases/02-vault-and-import/02-07-PLAN.md", ".planning/phases/02-vault-and-import/02-07-SUMMARY.md", ".planning/phases/02-vault-and-import/02-08-PLAN.md", ".planning/phases/02-vault-and-import/02-08-SUMMARY.md", ".planning/phases/02-vault-and-import/02-09-PLAN.md", ".planning/phases/02-vault-and-import/02-09-SUMMARY.md", ".planning/phases/02-vault-and-import/02-10-PLAN.md", ".planning/phases/02-vault-and-import/02-10-SUMMARY.md", ".planning/phases/02-vault-and-import/02-11-PLAN.md", ".planning/phases/02-vault-and-import/02-11-SUMMARY.md", ".planning/phases/02-vault-and-import/02-12-PLAN.md", ".planning/phases/02-vault-and-import/02-12-SUMMARY.md", ".planning/phases/02-vault-and-import/02-13-PLAN.md", ".planning/phases/02-vault-and-import/02-13-SUMMARY.md", ".planning/phases/02-vault-and-import/02-14-PLAN.md", ".planning/phases/02-vault-and-import/02-14-SUMMARY.md", ".planning/phases/02-vault-and-import/02-15-PLAN.md", ".planning/phases/02-vault-and-import/02-15-SUMMARY.md", ".planning/phases/02-vault-and-import/02-16-PLAN.md", ".planning/phases/02-vault-and-import/02-16-SUMMARY.md", ".planning/phases/02-vault-and-import/02-17-PLAN.md", ".planning/phases/02-vault-and-import/02-17-SUMMARY.md", ".planning/phases/02-vault-and-import/02-18-PLAN.md", ".planning/phases/02-vault-and-import/02-18-SUMMARY.md", ".planning/phases/02-vault-and-import/02-19-PLAN.md", ".planning/phases/02-vault-and-import/02-19-SUMMARY.md", ".planning/phases/02-vault-and-import/02-20-PLAN.md", ".planning/phases/02-vault-and-import/02-20-SUMMARY.md", ".planning/phases/02-vault-and-import/02-21-PLAN.md", ".planning/phases/02-vault-and-import/02-21-SUMMARY.md", ".planning/phases/02-vault-and-import/02-22-PLAN.md", ".planning/phases/02-vault-and-import/02-22-SUMMARY.md", ".planning/phases/02-vault-and-import/02-23-PLAN.md", ".planning/phases/02-vault-and-import/02-23-SUMMARY.md", ".planning/phases/02-vault-and-import/02-24-PLAN.md", ".planning/phases/02-vault-and-import/02-24-SUMMARY.md", "androidApp/src/main/AndroidManifest.xml", "androidApp/src/main/kotlin/com/markxailabs/markora/AndroidAlertNotifier.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/AndroidPlatform.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/MainApplication.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/WindowFactPairing.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/auth/CustomTabsAuthBrowser.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheck.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/secrets/KeystoreSecretStore.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt", "androidApp/src/main/res/xml/data_extraction_rules.xml", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/ConsentMarker.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/KeychainSecretStore.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/LoopbackAuthBrowser.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/MacChrome.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioCheck.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioToolboxDecoder.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopDecodeCheck.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayer.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusDecoder.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/PcmDecoder.kt", "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/MacOnly.kt", "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayerPlaybackTest.kt", "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayerTest.kt", "scripts/no-delete-allowlist.txt", "scripts/no-delete-scan.sh", "scripts/schema-freeze-check.sh", "shared/schemas/com.markxailabs.markora.db.VaultDatabase/1.json", "shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ConsentScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/app/Routes.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/auth/AuthBrowser.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/core/Clock.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/AudioBlobDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/DriveInboxDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/SourceAccountDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/SyncStateDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/VaultDatabase.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/drive/DriveAuth.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/importer/AudioDecodeCheck.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/library/LibraryQuery.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudAuth.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/player/Player.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/secrets/SecretStore.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/Glyphs.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/VaultStateBadge.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/SyncStrip.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/CalendarMonth.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FilterSheet.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/Timeline.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/vault/VaultState.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/PlatformServices.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggDemux.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/AppLog.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Hlc.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Ids.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/SystemClock.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/db/VaultDbFactory.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveClient.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveInbox.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/LoopbackDriveAuth.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/AudioSniffer.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/library/LibraryEngine.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudOAuth.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudTokenManager.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncGuards.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultFs.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultVerify.kt", "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt", "shared/src/jvmTest/kotlin/com/markxailabs/markora/drive/DriveInboxTest.kt", "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt"]
covered_digest: "v1:sha256:2a767be579375ff374f34b49bfadf5296b52b036db413fb864f288e4e411cc97"
behavior_unverified: 1
overrides_applied: 0
re_verification:
  previous_status: gaps_found
  previous_score: 13/16
  previous_verified_at_commit: 9aeb815
  verified_at_commit: af8929a
  gaps_closed:
    - "An interrupted Drive download can lose the file for good: a body shorter than Drive's listed size is now a network failure and is retried (1d09654)"
    - "A Drive or watched-folder file that is not imported is made visible: the Settings Drive row shows refused and waiting counts (45acb82)"
  gaps_remaining: []
  regressions: []
behavior_unverified_items:
  - truth: "SC-5 / SET-01: the user enters a key for each provider and tests it with one tap"
    test: "On the Mac and on the Fold: add a real Deepgram key and a real Anthropic key, tap Test key, restart the app, tap Test key again; then enter a wrong key once"
    expected: "Works (or Limited key), then the same after the restart from Keychain / Keystore; Rejected for the wrong key; the secret-shape counts stay 0"
    why_human: "Only fakes have answered this test. No captured device log has a KEY_TEST line, so no provider key was saved in a captured session"
human_verification:
  - test: "O-1: decide whether Import from Drive (Google's picker, both devices) plus the watched Drive-for-desktop folder (Mac) is accepted as SC-2's 'Google Drive inbox folder'"
    expected: "Accepted (then record an override, or reword SC-2 in ROADMAP.md) or a change is asked for"
    why_human: "The measured spike ruled out a true inbox folder under drive.file; the wording of the contract is the operator's"
  - test: "Provider keys with real keys on both devices (details in behavior_unverified_items)"
    expected: "One-tap test answers correctly and the key survives a restart"
    why_human: "Real accounts and keys"
  - test: "Final build on both devices: rebuild the packaged Mac app and install the final build on the Fold. On each: Sync now, play one Plaud recording to the end, import one file by hand and one from Drive. On the Mac also close the window while audio plays"
    expected: "Same results as the December 23 runs"
    why_human: "The SC-1, SC-2 and SC-3 device runs used older builds. The final code is proven by tests and CI only"
  - test: "In the same Fold run, open Settings and read the Google Drive row"
    expected: "No 'couldn't be imported' line. If there is one, the old defect may have settled that file as refused: import it again through the share sheet, because picking it again in Drive is skipped"
    why_human: "The phone's ledger was not read; the Mac's has no refused or waiting row"
  - test: "Approve or change the four new Drive row texts: '1 file couldn't be imported' / 'N files couldn't be imported', 'N files waiting to retry', and the two joined with ' · '"
    expected: "Approved, then added to 02-UI-SPEC.md"
    why_human: "New user-facing copy; no must-have fixes its wording"
  - test: "Publish the Google OAuth app to 'In production' (WINDOWS #30, D-19)"
    expected: "The Drive sign-in no longer expires after 7 days"
    why_human: "Google Cloud console, operator account"
  - test: "Three plan prohibitions no code check can prove (unverified-prohibition, human review recommended): Play on the detail is the only emphasised control (02-08); no device test or install step uninstalled the app or cleared its data on the phone (02-12); no gate pushed or merged by itself, no force-push, no --no-verify (02-18)"
    expected: "Confirmed as kept"
    why_human: "Design judgment and past actions"
---

# Phase 2: Vault and Import Verification Report

**Phase goal:** Every Plaud recording and every manually imported audio file lands in a checksum-verified local vault on both Mac and Android, plays back, and can never be deleted or silently missed.
**Verified:** 2026-12-28 on branch `fix/02-drive-short-download` at `af8929a`. Its code equals `2801080`, the head of PR 5; the last commit changes only `02-CONTEXT.md`.
**Status:** human_needed
**Re-verification:** Yes. The previous report (`9aeb815`) had 13/16 and two gaps.

## Verdict in one paragraph

Both gaps are closed in code, and no new gap was found. A cut-off Drive download is now retried, measured here with the production network engine over a real socket. The Settings Drive row now says when a Drive or watched-folder file did not come in. What is left needs the operator: one contract wording (O-1), real provider keys, a run of the final build on both devices, and smaller items below. The fixes are **not on main yet**: PR 5 is open and green, and `main` (`9aeb815`) still has both defects. The phase should not be closed before that merge and a green run on main.

## Goal Achievement

### Observable Truths

Only four main-source files changed since the previous report: `DriveClient.kt`, `DriveInbox.kt`, `SettingsController.kt`, `SettingsScreen.kt`. Truths 8 and 16 were re-checked in full. For the others the earlier evidence still applies to unchanged code, and CI passed again on `2801080`.

| # | Truth | Status | Evidence |
|---|---|---|---|
| 1 | SC-1a: connect Plaud once; new recordings arrive on Mac and Android with no file handling | VERIFIED | `AppGraph.kt:178-204`; new connect at `SettingsController.kt:174`. Tests AppGraphE2ETest, TracerE2ETest. Device: `list_total` 18, then 21 on the Fold; 20 stored Plaud recordings on each device |
| 2 | SC-1b: the app's count matches the Plaud app | VERIFIED | Mac 21, Fold 21, Plaud app 21 (operator attested). Shown in Settings (`SettingsScreen.kt:420`) |
| 3 | SC-1c: a zero list while recordings are known raises a visible alert and changes nothing | VERIFIED | `SyncGuards.kt:39` → `sync_state` → Library banner. SyncGuardTest `zeroListChangesNothing`, `audioNeverTouched`; SyncBannerUiTest. No device run; logic only |
| 4 | SC-1c': a zero list on the first sync while Plaud reports a positive total raises an alert | VERIFIED | `SyncGuards.kt:40-42`; `emptyFirstSyncWithRemoteTotalIsMismatch` |
| 5 | SC-2a: m4a, mp3, wav, ogg and opus are recognised by content and imported | VERIFIED | `AudioSniffer.kt:42-54`, `Importer.kt:240-290`; AudioSnifferTest, ImporterTest (13, re-run here). Device counts show m4a, mp3, wav and ogg on both |
| 6 | SC-2b: Android share sheet and file picker reach the importer | VERIFIED | `AndroidManifest.xml:33-44`, `MainActivity.kt:236-253`; AndroidImportTest, ManifestContractTest. Fold: batches of 1 and 4 files, 0 refused. A separate file-picker run is not named in the evidence |
| 7 | SC-2c: Mac drag-and-drop and Cmd+O reach the importer | VERIFIED | `Main.kt:151-165` and `:182`. Mac: batches of 1, 1 and 4 files, 0 refused |
| 8 | SC-2d: a file picked from Google Drive lands in the vault; an interrupted download is retried | VERIFIED (gap closed) | `DriveClient.kt:109-124` and `:196-206` → `Importer.kt:222` → `DriveInbox.kt:237` → retry at `AppGraph.kt:236`. Measured below. Device, older build: 6 Drive picks on the Fold, 0 refused, 0 waiting. The "inbox folder" wording is truth 17 |
| 9 | SC-2e: recordings play back | VERIFIED | `LibraryController.kt:373-390`. Played on both devices: IMPORT ogg, wav, mp3, m4a; DRIVE mp3; Plaud ogg. In CI the packaged Mac app decoded all 8 fixtures |
| 10 | SC-3a: "Safe" only after the checksum is verified; an interrupted download is never Safe | VERIFIED | `VaultState.kt:24-29`, `VaultStore.kt:108-130`, `DownloadJob.kt:306`; VaultCrashTest, DownloadJobTest, VaultVerifyTest. Fold: killed at 56 %, resumed, safe 29 → 30 |
| 11 | SC-3b: an automated check proves no path deletes audio | VERIFIED | `no-delete: ok (11 allowed hits, 0 pending)`, run now; part of `check` in CI. Second and third layers: database triggers and HTTP guard. A text scan cannot be complete, as its own header says |
| 12 | SC-4: browse by folder and in a timeline/calendar; sort and filter | VERIFIED | `LibraryScreen.kt:270-335`, `LibraryEngine.kt:38-121`; LibraryQueryTest, FolderOpsTest, LibraryUiTest. Fold: six screens reviewed (ATTESTED) |
| 13 | SC-5a: enter a key for each provider and test it with one tap | PRESENT_BEHAVIOR_UNVERIFIED | `SettingsScreen.kt:454` → `SettingsController.kt:278-287` → `KeyTestClient.kt:30-53`. Tests pass against fakes; no device evidence |
| 14 | SC-5b: keys and Plaud tokens live only in Keystore/Keychain, never in the database or a backup | VERIFIED | `KeystoreSecretStore.kt`, `KeychainSecretStore.kt`; no secret column in `Entities.kt`; PrivacyLogTest, BackupRulesTest, KeystoreReadTest. Devices: secret shapes 0. Proven on devices for the Plaud token; provider keys use the same store <!-- pragma: allowlist secret --> |
| 15 | CI is green on main | VERIFIED | Run 52302102525 on `9aeb815`: success on attempt 2. Attempt 1 was red because of gap 1. The fix branch is green in run 52311522038 |
| 16 | A Drive or watched-folder file that is not imported is made visible | VERIFIED (gap closed) | `DriveInboxDao.kt:59` → `DriveInbox.kt:50` → `SettingsController.kt:103-105` → `SettingsScreen.kt:103-111` and `:413`. Tests: `driveFilesNotImportedAreCounted` (real ledger and database), `driveFilesNotImportedAreShown` (rendered). Counts only; see Warnings |
| 17 | SC-2 as worded: import "through the Google Drive inbox folder" | UNCERTAIN (operator decision O-1) | No folder of that kind exists: Google hides files dropped into an app-made folder from `drive.file`. The picker (both devices) and the Mac watched folder stand in for it |

**Score:** 15/17 truths verified (1 present, behavior-unverified; 1 waiting for O-1). Truth 17 was part of truth 8 in the previous report. It is its own row now, so that closing gap 1 does not hide the open question.

### Gap 1, re-measured

A throwaway program outside the repository ran the project's compiled classes: production OkHttp engine, real local socket, and the real `DriveClient`, `DriveInbox`, `Importer`, vault and database. The server announced the full length, sent less and closed. The decode check refused every incomplete file. Ten runs per cell.

| Case | First attempt | Next wake |
|---|---|---|
| m4a, mp3, opus, wav: 0 bytes, half, or one byte short (120 runs) | 120 NEEDS_ATTENTION/NETWORK | 120 IMPORTED |
| The same four, whole (40 runs) | 40 IMPORTED | unchanged |
| Control, length hidden from the app (m4a): 0 bytes | 10 REJECTED/EMPTY | still refused |
| Control, length hidden: half or one byte short | 20 REJECTED/DECODE_FAILED | still refused |

The control shows that the program can detect the old defect, and that the length check is what removes it. The app requests the size with each file's details (`DriveClient.META_FIELDS`) and falls back to Content-Length.

The four "missing" items of the previous gap 1:

| Item | Decision | Why |
|---|---|---|
| Red test at 0 bytes and half, m4a and mp3, strict decoder | Met in substance | The tests cover mp3 at 0 and half (`DriveInboxTest.kt:449`, `:461`), and the decode double still accepts everything. That no longer matters: the error is raised before the type and decode checks, so format and decoder play no part. The tests go red without the fix, because the same half file used to end SIZE_MISMATCH. The table above covers the other formats |
| Source fix where every format passes | Met | `DriveClient.kt:196-206`, on the one path every Drive download uses |
| A way back for rows already settled by the defect | Not needed on the Mac; unknown on the Fold | The Mac ledger, read now as counts only: 3 IMPORTED, nothing else. The Fold's ledger was not read. The captured Fold log shows 6 Drive picks with 0 refused, and the final build will show a count if there is one (human item 4). If it does, this item is open again |
| Correct the note in 02-19-SUMMARY.md | Met | "Observed, then diagnosed (corrected 2026-12-28)" |

The previous report's coincidental-reliance note on `aDownloadThatEndsEarlyIsRetried` is closed for the same reason as the first row.

### Required Artifacts

`gsd-tools verify.artifacts`: all plan artifacts pass in all 24 plans. The Drive import and Settings artifacts, listed "with gap" before, are now VERIFIED.

### Key Link Verification

`gsd-tools verify.key-links` marks 25 links as not found, because their targets are written as prose or `Class.method`. The source-code links among them were resolved by symbol in this session; none is broken.

| From | To | Status |
|---|---|---|
| Timer, app open, Android worker, Sync now, new connect | `AppGraph.wake` | WIRED |
| Sync outcome | Library banner | WIRED |
| Share, file picker, drop, Cmd+O | `LibraryController.import` → notice | WIRED |
| Import from Drive button | `DriveInbox.importPicked` | WIRED |
| Drive and watched-folder result | Settings Drive row | WIRED (was NOT_WIRED) |
| Test key button | `KeyTestClient` | WIRED |
| No-delete scan | `check` → CI build job | WIRED |

### Data-Flow Trace

| Data shown | Source | Status |
|---|---|---|
| Library rows, badges, calendar counts | Room query → `deriveVaultState` | FLOWING |
| Alerts, sync details | `sync_state` and count queries | FLOWING |
| Key status | SecretStore and KeyTestClient | FLOWING |
| Drive refused / waiting counts | `drive_inbox_item` live count query | FLOWING (was DISCONNECTED) |

### Behavioral Spot-Checks (run in this session)

| Check | Result | Status |
|---|---|---|
| `scripts/gw :shared:jvmTest --rerun`: DriveInboxTest, SettingsControllerTest, SettingsUiTest, ImporterTest | 52 tests (19, 3, 17, 13), 0 failures, 0 skipped | PASS |
| Cut-off download over a real socket | 160 of 160 correct; the control reproduces the old defect | PASS |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `app-name-scan.sh`, `licence-header-scan.sh` | clean | PASS |
| `privacy-scan.sh` | `hits=0 revs=498` | PASS |
| `test_no_delete_scan.py`, `test_evidence_tools.py` | rc 0 | PASS |
| CI run 52311522038 on `2801080` | success: `secrets`, `build`, `desktop-macos`, including "macOS audio lane" and "no desktop test was skipped" | PASS |
| Desktop player, window, focus and Keychain tests | Not run here (operator is using this Mac) | by CI |
| Device runs on the final build | MEASUREMENT UNAVAILABLE — needs the Fold, the packaged Mac app and the operator's accounts | not run |

### Probe Execution

None. No `scripts/*/tests/probe-*.sh` exists; the Python Plaud probe was retired in 02-16.

### Requirements Coverage

| Requirement | Status | Evidence |
|---|---|---|
| SYNC-01 | SATISFIED | Truths 1, 2. Folders are no longer mirrored, because Plaud removed that tool (recorded amendment) |
| SYNC-02 | SATISFIED | Truths 10, 11 |
| SYNC-04 | NEEDS HUMAN | Truths 5 to 9 and 16 verified; the "inbox folder" wording waits for O-1 |
| SYNC-05 | SATISFIED | Truths 3, 4 |
| SET-01 | NEEDS HUMAN | Truth 14 verified; truth 13 needs real provider keys |
| UI-02 | SATISFIED | Truth 12 |

The plans declare exactly these six, and REQUIREMENTS.md maps exactly these six to Phase 2; none is orphaned. All six still read Pending.

### Prohibitions

The plans declare 42 must-NOT statements, all `status: unresolved` and without a verification tier. The previous report did not list them. No violation was found.

- **39 have a check behind them:** a CI gate, a named test, or a source search done here. The tests were matched by name and by the green CI run, not each read line by line.
- **"No macOS test may pass by skipping in the macOS lane" (02-05)** did not hold on `9aeb815`: two real-audio tests could skip. It holds now. `MacOnly.kt` fails them, and CI rejects any skipped test.
- **3 cannot be proven from code** and are flagged for the operator (human item 7).

### Anti-Patterns and Warnings

No TBD, FIXME, XXX, TODO or HACK in any changed Kotlin or CI file. No blocker.

| Where | Finding | Severity |
|---|---|---|
| `SettingsScreen.kt:103` | The refused line gives no reason and no file name, so after a large pick the user cannot tell which file failed (WINDOWS #49 stays open for this) | Warning |
| `DriveInbox.kt:167` | Picking a refused file again is skipped without a word. The way round is share, drop or Cmd+O | Warning |
| `DriveInboxDao.kt:55` | The refused count is the whole history and cannot be dismissed. It also counts a mismatch that still has one retry, and a watched file refused while half-written stays counted after the finished file is imported | Warning |
| `DriveInboxDao.kt:57` | Files left NEW or FETCHING by a killed app are in neither count. The next wake settles them while Drive is connected; if the sign-in is lost, only "access removed" shows until reconnect | Info |
| `SourceAccountDao.kt:21`, `:25` | `disconnectedAtMs` is read but never written: after Disconnect, a different Plaud account is refused (P4-IN-06) | Warning, carried over |
| `VaultState.kt:27` | No code writes `UNPLAYABLE_HERE`, so a Plaud file that cannot play on a device still reads Safe (WINDOWS #50) | Warning, carried over |

### Advisory (New Scope, Unevidenced)

None.

### Notes for the phase close

- **Merge first.** Merge PR 5, then confirm the push run on main. `af8929a` was not on the PR when this was written; it changes one planning file.
- **Security record.** The parallel re-audit now reads SECURED for this branch (103 of 104 closed; uncommitted when this was written). T-02-05-2 stays open on main until PR 5 merges. T-02-15-5, the 7-day Drive sign-in, is human item 6.
- **Bookkeeping.** ROADMAP shows 20/24. `02-VALIDATION.md` reads `status: draft` and `wave_0_complete: false`. WINDOWS #33 is answered by `45acb82` but still open.
- **Sign-ins.** Both devices lost their Plaud sign-in after about 15 days without use. The app said so, and one reconnect fixed it. Cause unknown.
- **MVP mode.** ROADMAP marks the phase `mode: mvp`, but its goal is not a user story. As before, the standard goal-backward method was used.

### Human Verification Required

1. **O-1, the "Google Drive inbox folder" wording.** Accept the picker plus the Mac watched folder, or ask for a change. **This looks intentional.** To accept it, add to the frontmatter:

   ```yaml
   overrides:
     - must_have: "SC-2 as worded: import through the Google Drive inbox folder"
       reason: "drive.file cannot see files dropped into an app-made folder; the picker and the Mac watched folder replace it"
       accepted_by: "{name}"
       accepted_at: "{ISO timestamp}"
   ```

2. **Real provider keys.** Add and test a real Deepgram key and a real Anthropic key on both devices, restart, and test again. Expected: Works both times; a wrong key reads Rejected.
3. **Final build on both devices.** Rebuild the packaged Mac app and install the final build on the Fold. Sync, play to the end, import one file by hand and one from Drive. Expected: as on December 23.
4. **Fold Drive row**, in the same run. Expected: no "couldn't be imported" line. If there is one, import that file through the share sheet.
5. **Wording** of the new Drive row texts, listed in the frontmatter.
6. **Publish the Google OAuth app.** While it is in Testing, the Drive sign-in expires every 7 days.
7. **Three prohibitions** no code check can prove, listed in the frontmatter.

### Gaps Summary

No code gap remains. Both gaps of the previous report are closed and were re-measured, not taken from the summaries.

---

_Verified: 2026-12-28_
_Verifier: Claude (gsd-verifier)_
