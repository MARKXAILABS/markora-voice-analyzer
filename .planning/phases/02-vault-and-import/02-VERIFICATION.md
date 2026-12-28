---
phase: 02-vault-and-import
verified: 2026-12-28
verified_head: 9aeb815
status: gaps_found
score: 13/16 must-haves verified
covered_files: [".github/workflows/ci.yml", ".planning/REQUIREMENTS.md", ".planning/phases/02-vault-and-import/02-01-PLAN.md", ".planning/phases/02-vault-and-import/02-01-SUMMARY.md", ".planning/phases/02-vault-and-import/02-02-PLAN.md", ".planning/phases/02-vault-and-import/02-02-SUMMARY.md", ".planning/phases/02-vault-and-import/02-03-PLAN.md", ".planning/phases/02-vault-and-import/02-03-SUMMARY.md", ".planning/phases/02-vault-and-import/02-04-PLAN.md", ".planning/phases/02-vault-and-import/02-04-SUMMARY.md", ".planning/phases/02-vault-and-import/02-05-PLAN.md", ".planning/phases/02-vault-and-import/02-05-SUMMARY.md", ".planning/phases/02-vault-and-import/02-06-PLAN.md", ".planning/phases/02-vault-and-import/02-06-SUMMARY.md", ".planning/phases/02-vault-and-import/02-07-PLAN.md", ".planning/phases/02-vault-and-import/02-07-SUMMARY.md", ".planning/phases/02-vault-and-import/02-08-PLAN.md", ".planning/phases/02-vault-and-import/02-08-SUMMARY.md", ".planning/phases/02-vault-and-import/02-09-PLAN.md", ".planning/phases/02-vault-and-import/02-09-SUMMARY.md", ".planning/phases/02-vault-and-import/02-10-PLAN.md", ".planning/phases/02-vault-and-import/02-10-SUMMARY.md", ".planning/phases/02-vault-and-import/02-11-PLAN.md", ".planning/phases/02-vault-and-import/02-11-SUMMARY.md", ".planning/phases/02-vault-and-import/02-12-PLAN.md", ".planning/phases/02-vault-and-import/02-12-SUMMARY.md", ".planning/phases/02-vault-and-import/02-13-PLAN.md", ".planning/phases/02-vault-and-import/02-13-SUMMARY.md", ".planning/phases/02-vault-and-import/02-14-PLAN.md", ".planning/phases/02-vault-and-import/02-14-SUMMARY.md", ".planning/phases/02-vault-and-import/02-15-PLAN.md", ".planning/phases/02-vault-and-import/02-15-SUMMARY.md", ".planning/phases/02-vault-and-import/02-16-PLAN.md", ".planning/phases/02-vault-and-import/02-16-SUMMARY.md", ".planning/phases/02-vault-and-import/02-17-PLAN.md", ".planning/phases/02-vault-and-import/02-17-SUMMARY.md", ".planning/phases/02-vault-and-import/02-18-PLAN.md", ".planning/phases/02-vault-and-import/02-18-SUMMARY.md", ".planning/phases/02-vault-and-import/02-19-PLAN.md", ".planning/phases/02-vault-and-import/02-19-SUMMARY.md", ".planning/phases/02-vault-and-import/02-20-PLAN.md", ".planning/phases/02-vault-and-import/02-20-SUMMARY.md", ".planning/phases/02-vault-and-import/02-21-PLAN.md", ".planning/phases/02-vault-and-import/02-21-SUMMARY.md", ".planning/phases/02-vault-and-import/02-22-PLAN.md", ".planning/phases/02-vault-and-import/02-22-SUMMARY.md", ".planning/phases/02-vault-and-import/02-23-PLAN.md", ".planning/phases/02-vault-and-import/02-23-SUMMARY.md", ".planning/phases/02-vault-and-import/02-24-PLAN.md", ".planning/phases/02-vault-and-import/02-24-SUMMARY.md", "androidApp/src/main/AndroidManifest.xml", "androidApp/src/main/kotlin/com/markxailabs/markora/AndroidAlertNotifier.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/AndroidPlatform.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/MainApplication.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/WindowFactPairing.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/auth/CustomTabsAuthBrowser.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheck.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/secrets/KeystoreSecretStore.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt", "androidApp/src/main/res/xml/data_extraction_rules.xml", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/ConsentMarker.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/KeychainSecretStore.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/LoopbackAuthBrowser.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/MacChrome.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioCheck.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioToolboxDecoder.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopDecodeCheck.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayer.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusDecoder.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/PcmDecoder.kt", "scripts/no-delete-allowlist.txt", "scripts/no-delete-scan.sh", "scripts/schema-freeze-check.sh", "shared/schemas/com.markxailabs.markora.db.VaultDatabase/1.json", "shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ConsentScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/app/Routes.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/auth/AuthBrowser.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/core/Clock.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/AudioBlobDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/DriveInboxDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/SourceAccountDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/SyncStateDao.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/db/VaultDatabase.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/drive/DriveAuth.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/importer/AudioDecodeCheck.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/library/LibraryQuery.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudAuth.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/player/Player.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/secrets/SecretStore.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/Glyphs.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/VaultStateBadge.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/SyncStrip.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/CalendarMonth.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FilterSheet.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/Timeline.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/vault/VaultState.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/PlatformServices.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggDemux.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/AppLog.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Hlc.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Ids.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/SystemClock.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/db/VaultDbFactory.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveClient.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveInbox.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/LoopbackDriveAuth.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/AudioSniffer.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/library/LibraryEngine.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudOAuth.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudTokenManager.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncGuards.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultFs.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt", "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultVerify.kt"]
covered_digest: "v1:sha256:382e8e70522248af0c6df3a8359b0c5ac64eb1f98999cf383879eb52be58a2b3"
behavior_unverified: 1
overrides_applied: 0
re_verification:
  previous_status: gaps_found
  previous_score: 6/15
  previous_verified_at_commit: 8d80dea
  verified_at_commit: 9aeb815
  gaps_closed:
    - "CI lane red on the branch head: main push run 52302102525 is green on 9aeb815 (attempt 2)"
    - "Empty first sync while Plaud reports a positive total: now a MISMATCH alert (SyncGuards.kt:40-42)"
    - "Drive inbox had no caller: Import from Drive, the retry on wake and the Mac watched folder are wired"
  gaps_remaining:
    - "Drive import (SC-2, third entry point): wired and proven on devices, but an interrupted download can lose the file for good (new defect, see gaps)"
  regressions: []
gaps:
  - truth: "A file picked for import from Google Drive lands in the vault; an interrupted download is retried (SC-2, SYNC-04, 'never silently missed')"
    status: failed
    reason: "A connection cut mid-body can read as a clean end of file, with the production OkHttp engine too, not only with the test double. The importer decodes before it compares sizes, so a cut m4a or mp3 ends REJECTED/DECODE_FAILED, and a body with no bytes ends REJECTED/EMPTY. Both are final: the wake retry does not list them, and picking the same file again skips it. Reproduced in this verification with the project's own classes. It is also the likely cause of the red first attempt of the main CI run."
    artifacts:
      - path: "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveClient.kt"
        issue: "Line 118: toInputStream() returns -1 once the channel is closed with an error, so the KDoc promise at lines 104-105 (a body cut short throws IOException) does not hold"
      - path: "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt"
        issue: "Lines 249-262 refuse EMPTY / NOT_AUDIO / DECODE_FAILED before the known Drive size is compared (line 267, inside vault.commit)"
      - path: "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveInbox.kt"
        issue: "Lines 162 and 235: those reasons are settled for good; only size and MD5 mismatches get one more download"
      - path: "shared/src/jvmTest/kotlin/com/markxailabs/markora/drive/DriveInboxTest.kt"
        issue: "Line 75: the decode double always answers Playable, so aDownloadThatEndsEarlyIsRetried (line 445) passes for an mp3 that the real Mac decoder refuses"
    missing:
      - "RED test first: a Drive body that ends early, at 0 bytes and at half, for m4a and mp3, with a decode check that refuses a cut file, must end NEEDS_ATTENTION and import on the next wake"
      - "Source fix where every format passes: when a Drive source's byte count is below its listed size, treat it as an interrupted copy (GRANT_LOST, then NEEDS_ATTENTION) before the sniff and the decode check"
      - "A way back for ledger rows already settled as EMPTY, NOT_AUDIO or DECODE_FAILED by this defect"
      - "Correct the 'points at the test double' note in 02-19-SUMMARY.md"
  - truth: "A Drive or watched-folder file that is not imported is made visible to the user (phase goal: 'silently missed')"
    status: failed
    reason: "Import from Drive and the watched-folder scan show no result in the app: the counts go only to the log. A refused file (damaged, unsupported, ALAC on the phone) and one waiting for a retry look the same as success. Share, drag-drop and Cmd+O do show a notice with a reason per file. Known to the project as WINDOWS #33 and #49, both open, but not listed in 02-18-SUMMARY.md 'Known limits'."
    artifacts:
      - path: "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt"
        issue: "Lines 239-250: the InboxRunResult is only logged"
      - path: "shared/src/commonMain/kotlin/com/markxailabs/markora/db/DriveInboxDao.kt"
        issue: "Line 59: observeCounts() has no consumer"
      - path: "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt"
        issue: "Lines 363-401: the Drive row has no result, refused or waiting line"
    missing:
      - "Post the same import notice (counts plus the existing RefuseReason copy) for Drive picks and watched-folder files, or show the ledger counts in the Drive row"
      - "Operator OK for any new wording"
behavior_unverified_items:
  - truth: "SC-5 / SET-01: the user enters a key for each provider and tests it with one tap"
    test: "On the Mac and on the Fold: add a real Deepgram key and a real Anthropic key, tap Test key, restart the app, tap Test key again; then enter a wrong key once"
    expected: "Works (or Limited key), then the same after the restart from Keychain / Keystore; Rejected for the wrong key; the secret-shape counts stay 0"
    why_human: "Only fakes have answered this test. None of the six captured device logs has a KEY_TEST line, and saving a key always writes one, so no provider key was saved in a captured session"
coincidental_reliance_items:
  - truth: "A Drive download that ends early is retried (DriveInboxTest.aDownloadThatEndsEarlyIsRetried)"
    reason: fixture-only
    harden: "Use a decode check that refuses a cut file, as the real Mac decoder does"
human_verification:
  - test: "Provider keys with real keys on both devices (details in behavior_unverified_items)"
    expected: "One-tap test answers correctly and the key survives a restart"
    why_human: "Real accounts and keys"
  - test: "After the gap fixes: rebuild the packaged Mac app and install the final build on the Fold. On each: Sync now, play one Plaud recording to the end, import one file by hand and one from Drive. On the Mac also close the window while audio plays"
    expected: "Same results as the December 23 runs"
    why_human: "The SC-1, SC-2 and SC-3 device runs used builds from before 51 changed main-source files (+1589/-440). The final code is proven by tests and CI only, and the packaged Mac app dates from 2026-12-23"
  - test: "O-1: decide whether Import from Drive (Google's picker, both devices) plus the watched Drive-for-desktop folder (Mac) is accepted as SC-2's 'Google Drive inbox folder'"
    expected: "Accepted (then record an override, or reword SC-2 in ROADMAP.md) or a change is asked for"
    why_human: "The measured spike ruled out a true inbox folder under drive.file; the wording of the contract is the operator's"
  - test: "Publish the Google OAuth app to 'In production' (WINDOWS #30, D-19)"
    expected: "The Drive sign-in no longer expires after 7 days"
    why_human: "Google Cloud console, operator account"
---

# Phase 2: Vault and Import Verification Report

**Phase goal:** Every Plaud recording and every manually imported audio file lands in a checksum-verified local vault on both Mac and Android, plays back, and can never be deleted or silently missed.
**Verified:** 2026-12-28 (code at `9aeb815` = `origin/main`; the branch adds one docs commit)
**Status:** gaps_found
**Re-verification:** Yes. The previous report (2026-12-05, `8d80dea`) had 6/15. Its three gaps were re-checked in full, and every other truth was checked again, because most of them had no device evidence then.

## Verdict in one paragraph

The core of the phase is delivered. Plaud sync, the verified vault, the no-delete gate, playback, library browsing and secret storage are real, wired and tested, and the main paths ran on the operator's Mac and Fold. Two gaps remain, both on the Google Drive import path. First, a Drive download that is cut off can be judged "damaged" or "empty" and then never tried again, even when the user picks it again. Second, the app shows nothing when a Drive file is refused. Together they mean an imported file can be silently missed, which is what the goal rules out. Plaud downloads do not have the first problem. No audio is deleted, and the original stays in Drive.

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|---|---|---|
| 1 | SC-1a: connect Plaud once; new recordings arrive on Mac and Android with no file handling | VERIFIED | Code: `AppGraph.kt:181-202` (sync, then due downloads); triggers `Main.kt:106-107`, `MainActivity.kt:152-154`, `WakeWorker.kt:75-80`, and a new connect at `SettingsController.kt:171`. Tests: AppGraphE2ETest 29, TracerE2ETest 3. Device: `SC-1 FACT lines Fold` shows `list_total` 18, then 21 after new recordings; `SC-2 import counts` shows 20 stored Plaud recordings on each device. See Notes on sign-ins that lapsed |
| 2 | SC-1b: the app's count matches the Plaud app | VERIFIED | `SC-1 same-session Mac` 21, `SC-1 same-session Fold` 21, `O-2 attested` 21 (operator). Producer `SyncEngine.kt:175`. Settings shows the count and hidden duplicates (`SettingsScreen.kt:405-416`) |
| 3 | SC-1c: a zero list while recordings are known raises a visible alert and changes nothing | VERIFIED | `SyncGuards.kt:39` → `SyncEngine.kt:144` (stored in `sync_state`) → `LibraryController.kt:500` → `LibraryScreen.kt:202`. Tests: SyncGuardTest 9 (`zeroListChangesNothing` :104, `audioNeverTouched` :261), SyncBannerUiTest 13. No device run; the rule is logic only |
| 4 | SC-1c': a zero list on the first sync while Plaud reports a positive total raises an alert | VERIFIED (gap closed) | `SyncGuards.kt:40-42` → MISMATCH → `LibraryController.kt:502`. Test `emptyFirstSyncWithRemoteTotalIsMismatch` (SyncGuardTest:210) |
| 5 | SC-2a: m4a, mp3, wav, ogg and opus are recognised by content and imported | VERIFIED | `AudioSniffer.kt:42-54`, `Importer.kt:240-290`. AudioSnifferTest 19, ImporterTest 13. Device counts show m4a, mp3, wav and ogg on both; `.opus` is stored as `ogg` |
| 6 | SC-2b: Android share sheet and file picker reach the importer | VERIFIED | `AndroidManifest.xml:33-44`, `MainActivity.kt:64-66` and `:236-253`, `AndroidImport.kt:60-76`. AndroidImportTest 18, ManifestContractTest 7. Fold: batches of 1 and 4 files, 0 refused. The evidence does not name the entry point, and only two batches exist, so a separate file-picker run on the Fold is not shown |
| 7 | SC-2c: Mac drag-and-drop and Cmd+O reach the importer | VERIFIED | `Main.kt:151-165` and `:182`. Mac: batches of 1, 1 and 4 files, 0 refused; the entry point is not named here either |
| 8 | SC-2d: import from Google Drive | **FAILED** | Wired (`SettingsScreen.kt:385` → `SettingsController.kt:235` → `DriveInbox.kt:61`; retry at `AppGraph.kt:236`; watched folder at `:226`) and proven for the good case (`COUNT DRIVE mp3 1` and a DRIVE play on both devices). An interrupted download can lose the file for good: gap 1. The "inbox folder" wording is open question O-1 |
| 9 | SC-2e: recordings play back | VERIFIED | `LibraryController.kt:373-390`, called from `AdaptiveShell.kt:333`. `SC-2 play facts` on both devices: IMPORT ogg, wav, mp3, m4a and DRIVE mp3. Plaud ogg in the SC-1 blocks. `SC-4 media session playing Fold` = 1 |
| 10 | SC-3a: "Safe" only after the checksum is verified; an interrupted download is never Safe | VERIFIED | `VaultState.kt:24-29`; commit order `VaultStore.kt:108-130`; short body → retry `DownloadJob.kt:306`; row bound only after the verified commit `:139-164`. VaultCrashTest 11 (a crash at each of the 5 steps), DownloadJobTest 25, VaultVerifyTest 25, VaultStateTest 15. Fold: killed at 56 %, `range_status: 206`, safe 29 → 30. Mac: `range_status: 206` |
| 11 | SC-3b: an automated check proves no path deletes audio | VERIFIED | `no-delete: ok (11 allowed hits, 0 pending)`, run now; part of `check` (`build.gradle.kts:37`), which CI runs. Also: database triggers `VaultDbFactory.kt:26-37`, request guard `HttpClients.kt:63` and `:78-89`, read-only Plaud tool list (`plaudToolEnumIsReadOnly`, HttpGuardTest:117). Red proof: run 51559233121 failed at `Task :noDeleteScan FAILED` only. A text scan cannot be complete, as its own header says; the triggers and guard are the other layers |
| 12 | SC-4: browse by folder and in a timeline/calendar; sort and filter | VERIFIED | `LibraryScreen.kt:270`, `:305`, `:323`, `:331`, `:335`; `AdaptiveShell.kt:259-272`; `LibraryEngine.kt:38-121`. LibraryQueryTest 17, FolderOpsTest 7, LibraryUiTest 17. Fold: six screens reviewed on the final app code (ATTESTED) |
| 13 | SC-5a: enter a key for each provider and test it with one tap | PRESENT_BEHAVIOR_UNVERIFIED | `SettingsScreen.kt:437-441` → `SettingsController.kt:275-286` → `KeyTestClient.kt:30-53`. SettingsUiTest 16, SettingsKeysUiTest 2, KeyTestClientTest 8, all against fakes. **No device evidence:** 0 `KEY_TEST` lines in the six captured logs |
| 14 | SC-5b: keys and Plaud tokens live only in Keystore/Keychain, never in the database or a backup | VERIFIED | `KeystoreSecretStore.kt:44` and `:63-70`, `KeychainSecretStore.kt:66-87`; no secret column in `Entities.kt`; `AndroidManifest.xml:16-17` and the exclusion rules. PrivacyLogTest 5, BackupRulesTest 3, KeystoreReadTest 4; six Keystore tests passed on the Fold. Devices: secret shapes 0 in logs and app data; Plaud grant in the Keychain; `secretstore.v1` in `no_backup`. This proves the Plaud token on devices; provider keys use the same store but were never stored in a captured run |
| 15 | CI is green on main | VERIFIED | `gh run view 52302102525`, re-queried now: success, attempt 2, head `9aeb815`, three jobs green. Attempt 1 failed at `DriveInboxTest.aDownloadThatBreaksMidBodyIsRetried`. That is a real defect, not noise: gap 1 |
| 16 | A Drive or watched-folder file that is not imported is made visible | **FAILED** | `SettingsController.kt:241-249` only logs the result; `observeCounts()` has no consumer. Gap 2 |

**Score:** 13/16 truths verified (1 present, behavior-unverified; 2 failed)

### Gap 1 in detail: a cut-off Drive download can be lost for good

`02-19-SUMMARY.md` says the CI failure "points at the test double" because "the production engine (OkHttp) throws on a truncated body". The engine does throw, but the app reads the body through Ktor's `toInputStream()`. In ktor-io 3.6.2, `read()` returns -1 as soon as `isClosedForRead` is true, and `isClosedForRead` is true once the channel was closed with an error (checked in the library's bytecode). If the error arrives between two reads, the reader sees a normal end of file.

Measured in this session with a throwaway program outside the repository, using the project's compiled classes:

| Case | Result |
|---|---|
| OkHttp engine, real local socket, connection closed at 900,000 of 2,000,000 bytes | 9 of 12 runs ended as a clean end of file; 8 of 8 when the reader paused 5 or 50 ms between reads, as a disk write can |
| `DriveInbox` + `Importer` + the real Mac decode check, `aac.m4a` cut in half | `REJECTED/DECODE_FAILED`; next wake: nothing; picked again: skipped |
| Same, `cbr.mp3` cut in half | `REJECTED/DECODE_FAILED`; never retried |
| Same, `opus.ogg`, `vorbis.ogg`, `s16.wav` cut in half | `REJECTED/SIZE_MISMATCH`, then imported on the next wake (correct) |
| Same, any of the five formats ending at 0 bytes | `REJECTED/EMPTY`; never retried |
| Control: whole `aac.m4a` | imported |

The second part of the table uses the test server with a body that ends early, which is what the first row shows the production engine delivering. It was not run against Google's servers or on the Fold; the shared code is the same there.

Plaud downloads use the same adapter (`DownloadJob.kt:275`) but compare the byte count with the declared length (`:306`), so they retry and resume.

### Required Artifacts

| Artifact | Status | Details |
|---|---|---|
| `sync/SyncEngine.kt`, `SyncGuards.kt` | VERIFIED | Wired from `AppGraph.wake`; outcomes stored and shown |
| `vault/VaultStore.kt`, `VaultFs.kt`, `VaultVerify.kt`, `DownloadJob.kt` | VERIFIED | Only `VaultFs` moves or discards vault bytes |
| `importer/Importer.kt`, `AudioSniffer.kt` | VERIFIED, with gap 1 | Local sources are fine; the Drive size is checked too late |
| `drive/DriveInbox.kt`, `DriveClient.kt` | Wired, with gap 1 | Was orphaned in the last report; now three callers |
| `KeystoreSecretStore.kt`, `KeychainSecretStore.kt` | VERIFIED | See truth 14 |
| `ui/library/*`, `ui/shell/AdaptiveShell.kt` | VERIFIED | Rows come from one live database query |
| `ui/settings/SettingsScreen.kt` | VERIFIED, with gap 2 | No Drive result line |
| `shared/schemas/.../1.json` | VERIFIED | `schema-freeze: ok (1 frozen files)`; `freeze bites on main` shows an edit fails with exit 1 |

### Key Link Verification

| From | To | Status |
|---|---|---|
| Timer, app open, Android worker, Sync now, new connect | `AppGraph.wake` | WIRED |
| Sync outcome | Library banner | WIRED (stored, then derived) |
| Share, file picker, drop, Cmd+O | `LibraryController.import` → notice | WIRED |
| Import from Drive button | `DriveInbox.importPicked` | WIRED |
| Drive import result | Anything the user sees | **NOT_WIRED** (gap 2) |
| Test key button | `KeyTestClient` | WIRED |
| No-delete scan | `check` → CI build job | WIRED |

### Data-Flow Trace

| Data shown | Source | Status |
|---|---|---|
| Library rows, badges, calendar counts | Room query `observeLibraryRows` → `deriveVaultState` | FLOWING |
| Alerts | `sync_state` row plus the engine's last failure | FLOWING |
| Sync details | `sync_state` and count queries | FLOWING |
| Key status | SecretStore and KeyTestClient | FLOWING |
| Drive import counts | `drive_inbox_item`, no reader | DISCONNECTED (gap 2) |

### Behavioral Spot-Checks (run in this session)

| Check | Result | Status |
|---|---|---|
| `scripts/gw :shared:jvmTest --rerun` on 21 named classes | 269 tests, 0 failures, 0 skipped | PASS |
| `scripts/gw :androidApp:testDebugUnitTest --rerun` on 6 named classes | 39 tests, 0 failures, 0 skipped | PASS |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `app-name-scan.sh`, `licence-header-scan.sh` | all clean | PASS |
| `privacy-scan.sh` | `hits=0 revs=490` | PASS |
| `test_no_delete_scan.py`, `test_evidence_tools.py` | rc 0 | PASS |
| CI main run, red-proof run, PR 3 (merged), PR 4 (closed, not merged) | match the evidence files | PASS |
| Cut-off Drive download | file lost for good | **FAIL** (gap 1) |
| Desktop player, window, focus and Keychain tests | Not run here (operator is using this Mac). The CI `desktop-macos` and `build` jobs ran them green on `9aeb815` | by CI |
| Device suites and device runs on the final build | MEASUREMENT UNAVAILABLE — needs the Fold, the packaged Mac app and the operator's accounts | not run |

### Probe Execution

None. The Python Plaud probe was retired in 02-16, and no `scripts/*/tests/probe-*.sh` exists.

### Requirements Coverage

| Requirement | Status | Evidence |
|---|---|---|
| SYNC-01 | SATISFIED | Truths 1, 2. Folders are no longer mirrored, because Plaud removed that tool (recorded amendment) |
| SYNC-02 | SATISFIED | Truths 10, 11 |
| SYNC-04 | **BLOCKED (partial)** | Share, drop and Cmd+O work; the Drive path has gaps 1 and 2, and O-1 is open |
| SYNC-05 | SATISFIED | Truths 3, 4 |
| SET-01 | NEEDS HUMAN | Truth 14 verified; truth 13 needs real provider keys |
| UI-02 | SATISFIED | Truth 12 |

REQUIREMENTS.md maps exactly these six to Phase 2; none is orphaned. All six still read Pending.

### Anti-Patterns Found

| Where | Finding | Severity |
|---|---|---|
| Kotlin sources, `scripts/`, `tools/` | No TBD, FIXME, XXX, TODO or HACK | none |
| `DriveInboxTest.kt:75` | Decode double always answers Playable and hides gap 1 | Warning |
| `SourceAccountDao.kt:21`, `:25` | `disconnectedAtMs` is read but never written: after Disconnect, a different Plaud account is refused (P4-IN-06). Not a gap for the one-account case in SC-1 | Warning |
| `VaultState.kt:27` | No code writes `UNPLAYABLE_HERE`, so a Plaud file that cannot play on a device still reads Safe (WINDOWS #50). Live Plaud audio is ogg-opus and mp3, which play | Warning |

### Advisory

None. Gap 1 is reproduced, and gap 2 can be read directly in the code.

### Notes

- **Device evidence is older than the code.** The SC-1, SC-2 and SC-3 device runs are from 2026-12-23. After them the review fixes changed 51 main-source files, including the importer, the download job and both secret stores. The SC-4 Fold review of 2026-12-28 did use the final app code, according to `02-18-SUMMARY.md`. The packaged Mac app on disk dates from 2026-12-23. This matches what `02-18-SUMMARY.md` states openly.
- **"Connect once" and idle time.** Both devices lost their Plaud sign-in after about 15 days without use (02-12 and 02-16 summaries). The app said so and one reconnect fixed it. The cause is not known; if Plaud limits unused sign-ins, regular use would hide it.
- **Bookkeeping to settle at phase close.** ROADMAP still shows 20/24 with 02-18 and 02-19 unticked. `02-VALIDATION.md` reads `status: draft` and `wave_0_complete: false` beside `nyquist_compliant: true`. WINDOWS.md lists 34 open items, at least two of them already fixed in code: #34 (`SettingsController.kt:171`) and #42 (`AppGraph.kt:160-171`).
- **MVP mode.** ROADMAP marks the phase `mode: mvp`, but its goal is not written as a user story. As in Phase 1, the standard goal-backward method was used.

### Human Verification Required

1. **Real provider keys.** Add and test a real Deepgram key and a real Anthropic key on both devices, restart, and test again. Expected: Works, then Works; a wrong key reads Rejected. Why human: real accounts.
2. **Final build on both devices, after the gap fixes.** Rebuild the packaged Mac app, install the final build on the Fold, then sync, play to the end, import one file by hand and one from Drive. Expected: as on December 23. Why human: devices and accounts.
3. **O-1, the "Google Drive inbox folder" wording.** Google hides files dropped into an app-made folder (spike: `a: NOT-VISIBLE`, `b: NOT-VISIBLE`, `c: READABLE`). Accept the picker plus the Mac watched folder, or ask for a change. **This looks intentional.** To accept it, add to the frontmatter:

   ```yaml
   overrides:
     - must_have: "User can import through the Google Drive inbox folder"
       reason: "drive.file cannot see files dropped into an app-made folder; the picker and the Mac watched folder replace it"
       accepted_by: "{name}"
       accepted_at: "{ISO timestamp}"
   ```

   The override covers the wording only, not gap 1 or gap 2.
4. **Publish the Google OAuth app.** While it is in Testing, the Drive sign-in expires every 7 days.

### Gaps Summary

Both gaps share one concern, the outcome of a Drive import, and fit one small plan: treat a Drive copy shorter than its listed size as interrupted before judging the file, and show the user the result. Neither needs a schema change, so the freeze is unaffected. No later phase in ROADMAP.md covers them, so they are not deferred. All three gaps of the previous report are closed as they were written.

---

_Verified: 2026-12-28_
_Verifier: Claude (gsd-verifier)_
