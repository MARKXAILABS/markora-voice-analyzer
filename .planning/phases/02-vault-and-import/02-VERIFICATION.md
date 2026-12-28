---
phase: 02-vault-and-import
verified: 2026-12-05T21:21:31Z
verified_head: 8d80dea
status: gaps_found
score: 6/15 truths verified (6 present but waiting on operator device/account evidence, 3 failed)
nyquist_compliant: false
nyquist_note: "02-VALIDATION.md frontmatter reads status: draft, nyquist_compliant: false, wave_0_complete: false. 02-18 Task 3 is the step that sets it to true, and it has not run. The phase is NOT Nyquist-compliant."
covered_files:
  - .github/workflows/ci.yml
  - .planning/REQUIREMENTS.md
  - .planning/phases/02-vault-and-import/02-01-PLAN.md
  - .planning/phases/02-vault-and-import/02-01-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-02-PLAN.md
  - .planning/phases/02-vault-and-import/02-02-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-03-PLAN.md
  - .planning/phases/02-vault-and-import/02-03-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-04-PLAN.md
  - .planning/phases/02-vault-and-import/02-04-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-05-PLAN.md
  - .planning/phases/02-vault-and-import/02-05-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-06-PLAN.md
  - .planning/phases/02-vault-and-import/02-06-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-07-PLAN.md
  - .planning/phases/02-vault-and-import/02-07-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-08-PLAN.md
  - .planning/phases/02-vault-and-import/02-08-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-09-PLAN.md
  - .planning/phases/02-vault-and-import/02-09-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-10-PLAN.md
  - .planning/phases/02-vault-and-import/02-10-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-11-PARTIAL.md
  - .planning/phases/02-vault-and-import/02-11-PLAN.md
  - .planning/phases/02-vault-and-import/02-12-PARTIAL.md
  - .planning/phases/02-vault-and-import/02-12-PLAN.md
  - .planning/phases/02-vault-and-import/02-13-PLAN.md
  - .planning/phases/02-vault-and-import/02-13-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-14-PLAN.md
  - .planning/phases/02-vault-and-import/02-14-SUMMARY.md
  - .planning/phases/02-vault-and-import/02-15-PARTIAL.md
  - .planning/phases/02-vault-and-import/02-15-PLAN.md
  - .planning/phases/02-vault-and-import/02-16-PARTIAL.md
  - .planning/phases/02-vault-and-import/02-16-PLAN.md
  - .planning/phases/02-vault-and-import/02-17-PARTIAL.md
  - .planning/phases/02-vault-and-import/02-17-PLAN.md
  - .planning/phases/02-vault-and-import/02-18-PARTIAL.md
  - .planning/phases/02-vault-and-import/02-18-PLAN.md
  - .planning/phases/02-vault-and-import/02-19-PLAN.md
  - .planning/phases/02-vault-and-import/02-20-PLAN.md
  - .planning/phases/02-vault-and-import/02-20-SUMMARY.md
  - androidApp/build.gradle.kts
  - androidApp/src/main/AndroidManifest.xml
  - androidApp/src/main/kotlin/com/markxailabs/markora/AndroidAlertNotifier.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/AndroidPlatform.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/MainApplication.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/auth/CustomTabsAuthBrowser.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheck.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/secrets/KeystoreSecretStore.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt
  - androidApp/src/main/res/xml/data_extraction_rules.xml
  - build.gradle.kts
  - desktopApp/build.gradle.kts
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/KeychainSecretStore.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/LoopbackAuthBrowser.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/MacChrome.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioCheck.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioToolboxDecoder.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopDecodeCheck.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayer.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusDecoder.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/PcmDecoder.kt
  - scripts/no-delete-allowlist.txt
  - scripts/no-delete-scan.sh
  - scripts/schema-freeze-check.sh
  - scripts/test_no_delete_scan.py
  - shared/build.gradle.kts
  - shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ConsentScreen.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Routes.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/auth/AuthBrowser.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/core/Clock.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/AudioBlobDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/DriveInboxDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/SourceAccountDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/SyncStateDao.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/db/VaultDatabase.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/drive/DriveAuth.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/importer/AudioDecodeCheck.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/library/LibraryQuery.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudAuth.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/player/Player.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/secrets/SecretStore.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/AppTheme.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/Glyphs.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/VaultStateBadge.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/SyncStrip.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/CalendarMonth.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FilterSheet.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/RecordingRow.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/Timeline.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/vault/VaultState.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/PlatformServices.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/AppLog.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Hlc.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/Ids.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/SystemClock.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/db/VaultDbFactory.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveClient.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveInbox.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/LoopbackDriveAuth.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/AudioSniffer.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/library/LibraryEngine.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudOAuth.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudTokenManager.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncGuards.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultFs.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultVerify.kt
covered_digest: "v1:sha256:5581cd71886c0f6b90a6d42b0b23baf0feb7d32ab58d4b32aeb692d7c0c0cc07"
behavior_unverified: 6
overrides_applied: 0
re_verification: null
gaps:
  - truth: "The full CI lane is green on the branch HEAD (project rule: CI is the only verdict)"
    status: failed
    reason: "CI run 47570060991 on HEAD 8d80dea finished conclusion=failure. Job build: RenderBackstopTest.e6MixedScriptHeading failed on ubuntu with '400: heading: the last line box is clipped' (RenderBackstopTest.kt:167, roomyLines -> didOverflowHeight); 319 tests, 1 failed. secrets and desktop-macos passed. This was the first CI run on a head containing 2c94e27 (the 02-18 render backstop). The last green run, 47568064987 on abf240b, did not contain it. On macOS the same test passes (local --rerun: shared 319/0 failures)."
    artifacts:
      - path: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RenderBackstopTest.kt"
        issue: "e6 calls roomyLines(), which asserts !didOverflowHeight even when the heading's last line is a designed ellipsis. On Linux fonts the 400 dp heading reaches the line cap. Either the heading really clips with a taller Devanagari fallback font (Android ships Noto Sans Devanagari too, so this may predict a Fold defect) or the check is wrong for the ellipsized case. Not yet diagnosed."
      - path: "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt"
        issue: "The heading (DETAIL_TITLE_TAG) is the composable under test. If the cause is the source, the fix goes here."
    missing:
      - "Diagnose with the CI test-results artifact and a Linux-font repro. Fix the source if the heading clips. If the check is wrong, correct it in its own commit with a reason; never relax it just to get green"
      - "A green full lane on the new HEAD. Window #29 (renders as a declared jvmTest output) also needs that green run before it can close"
  - truth: "A sync that returns zero recordings for an account that has recordings raises a visible alert (SC-1 sentence 2 / SYNC-05), including the very first sync"
    status: partial
    reason: "SyncGuards.evaluate(knownIds = {}, seenIds = {}, firstSync = true, remoteCount = N>0) returns EmptyUnconfirmed regardless of remoteCount (SyncGuards.kt lines 36-41). SyncEngine stores EMPTY_UNCONFIRMED. LibraryController.empty then shows LibraryEmpty.PLAUD_EMPTY ('No recordings in your Plaud account') and raises no banner, even when Plaud's own totalCount says the account has N recordings. It corrects itself only on the next sync: maxRemoteCount is now N, so firstSync is false and Apply(mismatch=true) raises MISMATCH. On first connect the app therefore reports 'empty' for up to one 30-minute interval. The known>0 case IS covered (SyncGuardTest.zeroListChangesNothing)."
    artifacts:
      - path: "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncGuards.kt"
        issue: "firstSync branch ignores remoteCount"
      - path: "shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/SyncGuardTest.kt"
        issue: "emptyFirstSync covers only reportedTotal = none/0; there is no case for an empty first list with a positive reported total"
    missing:
      - "Treat an empty first list with remoteCount > 0 as an alert (ZERO_ALERT or MISMATCH): a RED test first, then the source fix. D-06 says 'Plaud has never listed anything'; a positive totalCount means Plaud did report recordings. Operator or council confirmation that this reading of D-06 is right"
  - truth: "User can import through the Google Drive inbox folder (SC-2 / SYNC-04, third entry point)"
    status: failed
    reason: "No user-reachable Drive inbox path exists in the codebase. DriveInbox.importFiles has no caller in any main source set (grep: only AppGraph constructs it; AppGraph.wake does not scan it; there is no Settings inbox line and no 'Import from Drive' act). This is the planned 02-17 Task 2, which waits on the 02-15 Task 3 operator spike (DRIVE-BUILD line). NOT new work: the plan exists and is blocked on operator evidence. Listed so it is never counted as done."
    artifacts:
      - path: "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveInbox.kt"
        issue: "Built and tested (DriveInboxTest 9/9), but orphaned: no trigger"
    missing:
      - "Operator: 02-15 Task 3 (Google Cloud setup with drive.file only, In production, Desktop + Android clients; then the scripts/gw :desktopApp:driveSpike run)"
      - "Claude: 02-17 Task 2, building the variant the DRIVE-BUILD line names, test-first"
behavior_unverified_items:
  - truth: "SC-1a: after connecting the real Plaud account once, new recordings arrive on the Mac with no manual file handling"
    test: "02-11 Task 3 operator steps (02-11-PARTIAL.md): packaged app, Connect Plaud, first sync, one row Safe, quit while Downloading, relaunch, Range resume, 1.5x play, tray light/dark, 30-min timer or Sync Now"
    expected: "raw/sc1-mac.md holds an 'SC-1 FACT lines Mac' block with FACT O-2 list_total; sc5-secrets-mac.md shows the Keychain item exists and zero secret shapes in log/app dir; the Task 3 <verify> gate exits 0"
    why_human: "real Plaud account and packaged app; no CI credentials"
  - truth: "SC-1a (Android): the same on the Fold, through Custom Tabs + Keystore + WakeWorker"
    test: "02-12 Task 3 steps A then B (02-12-PARTIAL.md): device suites via am instrument (never connectedDebugAndroidTest), then connect, sync, Safe, 1.5x play through fold/unfold"
    expected: "device suites green (KeystoreSecretStoreTest, WakeScheduleTest, PlaybackServiceTest, AndroidDecodeCheckTest); 'SC-1 FACT lines Fold' block; media session PLAYING count; FACT WINDOW cover/inner; SC-5 Fold blocks; Task 3 gate exits 0"
    why_human: "needs the physical Fold and the real account; none of this code has ever executed on a device"
  - truth: "SC-1b: the app's recording count matches the Plaud app on both devices in one session, any gap explained"
    test: "02-16 Task 2 (after 02-11 and 02-12): Sync now on both, compare with the Plaud app item by item, report categories only. Then Claude runs 02-16 Task 1 (retire tools/plaud-probe and its ci.yml step)"
    expected: "VERDICT: GO in sc1-mac.md and sc1-fold.md with equal list_total on both devices and the gap category recorded"
    why_human: "only the operator can read the Plaud app's own count"
  - truth: "SC-2 Android: share-sheet (single and SEND_MULTIPLE) and SAF imports of all five formats land and play on the Fold"
    test: "02-18 Task 2 step 1 (Fold leg)"
    expected: "SC-2 import counts Fold and play facts captured, Task 2 gate exits 0"
    why_human: "share sheet, SAF providers and Media3 playback run only on the device"
  - truth: "SC-2 Mac: drag-drop and Cmd+O imports of all five formats land and play in the packaged app"
    test: "02-18 Task 2 step 1 (Mac leg)"
    expected: "SC-2 import counts Mac and play facts captured"
    why_human: "real window drag-and-drop and the packaged runtime"
  - truth: "SC-5 Android: keys and Plaud tokens live only in the Android Keystore-wrapped store, never in the DB, logs or a backup, on the real device"
    test: "02-12 Task 3 round B secret captures + 02-18 Task 2 step 4 roll-up"
    expected: "secret-shape count 0 over log and the pulled app data (vault audio excluded); keystore file present in no_backup"
    why_human: "Keystore behaviour and the on-device data tree exist only on the Fold"
human_verification:
  - test: "02-19 Task 1: one-way decision to freeze Room schema v1 on main (blocking-human; never auto-selected)"
    expected: "Operator decides. Then 02-19 Task 2 merges on green, main CI green, schema-freeze check reports the frozen file (today: 'schema-freeze: ok (0 frozen files)')"
    why_human: "irreversible, operator-only decision"
  - test: "02-18 Task 2 step 2: kill the Fold mid-download (am force-stop at 30-70 %), then reopen"
    expected: "SC-3 safe before/after Fold and range resume blocks; the row is Safe only after the resumed download verifies"
    why_human: "device process kill. The JVM crash-injection tests already prove the logic; this is the device corroboration the plan requires"
  - test: "02-18 Task 2 step 3: Fold screenshots on the cover and inner screens (library, mixed-script detail, Settings, a banner)"
    expected: "SC-4 Fold render review (ATTESTED), no clipped matras. Watch the detail heading in particular: CI shows it clipping under Linux fonts (gap 1)"
    why_human: "visual check on the real device fonts"
  - test: "Open copy and UX decisions parked in WINDOWS.md (#3, #10/#12, #16, #19, #21) and the window #26 identity question"
    expected: "Operator approves the copy or asks for a change; window #26 goes to council / Phase 8"
    why_human: "copy approval and product decisions"
---

# Phase 2: Vault and Import Verification Report

**Phase goal:** Every Plaud recording and every manually imported audio file lands in a checksum-verified local vault on both Mac and Android, plays back, and can never be deleted or silently missed.
**Verified:** 2026-12-05T21:21:31Z (HEAD `8d80dea`, branch `gsd/phase-02-vault-and-import`)
**Status:** gaps_found
**Re-verification:** No, this is the first verification. Execution is not complete: 02-11, 02-12, 02-15, 02-16, 02-17 and 02-18 are PARTIAL, and 02-19 has not started.

## Verdict in one paragraph

The code for the phase exists, is wired and passes its automated tests on this Mac: 319 + 65 + 37 JVM tests, 0 failures, all re-executed in this session. Sync guards, the verified vault, the importer, the no-delete gate, library browsing and the provider-key settings are real, not stubs. The phase goal is **not** achieved yet, for three reasons:
1. **CI is red on HEAD.** A new render-backstop test fails under Linux fonts.
2. **First-connect blind spot.** An empty first sync is reported as "No recordings" even when Plaud's own total says otherwise.
3. **The Drive inbox entry point has no user path.** It is planned and waits on the operator spike.

Everything that needs the real Plaud account, the Fold or the Google account is unproven. Nothing has run on a device, and no real-account sync has happened.

## Goal Achievement

### Observable Truths

| # | Truth | Status | Evidence |
|---|-------|--------|----------|
| 1 | SC-1a: Connect Plaud once; new recordings then arrive on Mac and Android with no manual file handling | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | Code: `AppGraph.wake` (sync if grant, then `jobRunner.runDue`), Mac `syncTicker(SYNC_INTERVAL)` + wake on open (Main.kt:106-107), Android `WakeWorker` 30-min periodic, KEEP (MainApplication:35) + wake on open. Fakes: AppGraphE2ETest 9/9 (wakeToPlay, authLossIsVisible, concurrentWakesCoalesce), TracerE2ETest 3/3, OAuthPkceFlowTest, PlaudTokenManagerTest green. Real account: 02-11 T3 (Mac), 02-12 T3 (Fold). `raw/sc1-*.md` hold only a PENDING line |
| 2 | SC-1b: App count matches the Plaud app | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | Producer `FACT O-2 list_total` at SyncEngine.kt:155 (SyncReconcileTest.factLines). Operator comparison is 02-16 T2 |
| 3 | SC-1c: Zero list while recordings are known → lasting visible alert, nothing changed | ✓ VERIFIED | SyncGuards.ZeroAlert → `sync_state.lastOutcome=ZERO_ALERT` (persisted) → LibraryController.kt:429 banner. SyncGuardTest 8/8 (zeroListChangesNothing, dropAboveThreshold, twoMissRule, audioNeverTouched); SyncBannerUiTest green |
| 4 | SC-1c': Zero on the *first* sync while Plaud reports a positive total → alert | ✗ FAILED (partial) | SyncGuards.kt:36-41 returns EmptyUnconfirmed regardless of remoteCount; UI says "No recordings in your Plaud account". Gap 2 |
| 5 | SC-2a: m4a/mp3/wav/ogg/opus are sniffed by magic bytes and imported into the vault (copy-not-move, dedupe, refusals) | ✓ VERIFIED | AudioSnifferTest 18/18 (pos_aac_m4a, pos_cbr_mp3, pos_s16_wav, pos_vorbis_ogg, pos_opus_opus …), ImporterTest 9/9 (copyNotMove, interrupted, hostileNames, alreadyInLibrary) |
| 6 | SC-2b: Android share sheet (SEND, SEND_MULTIPLE) and SAF go to the shared importer | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | Manifest filters `audio/*` + `application/ogg` for both actions (lines 34-43); `OpenMultipleDocuments` (MainActivity:59); AndroidImportTest 14/14, ManifestContractTest 7/7. Device leg: 02-18 T2 |
| 7 | SC-2c: Mac drag-and-drop and Cmd+O go to the shared importer | ⚠️ PRESENT_BEHAVIOR_UNVERIFIED | Main.kt:177 DropArea → `g.library.import(importSourcesFor(uris))`; Main.kt:164 `KeyShortcut(Key.O, meta)` → FileDialog; DropImportTest 2/2, MacChromeTest 5/5. Packaged-app use: 02-18 T2 |
| 8 | SC-2d: Google Drive inbox folder import | ✗ FAILED (blocked on operator, planned) | DriveInbox has no caller; 02-17 T2 not built. Gap 3 |
| 9 | SC-2e: Imported and synced recordings play back | ⚠️ partial: Mac ✓, Android device pending | Mac: AudioToolboxPlayerTest 10, DesktopPlayerTest 10, OpusPlayerTest 11, VaultPlaybackTest 1, all ran on this Mac (0 skipped); `raw/packaged-mac.md` VERDICT GO (8 fixtures decoded by the packaged runtime). Android: PlaybackServiceTest built only. Counted under truths 1 and 6 |
| 10 | SC-3a: "Safe" only after the local SHA-256 is verified; an interrupted download is never Safe | ✓ VERIFIED | `deriveVaultState`: SAFE requires `audioSha256 != null` and no live job. `VaultStore.commit` fsyncs staging, verifies by read-back, then moves and fsyncs the directory, and the DB transaction comes last. VaultCrashTest 8/8 (crashAtFsyncFile/Verify/Move/FsyncDir/DbCommit), DownloadJobTest 12/12 (resumeWithRange, etagChanged, verifyRejected, diskFull), VaultVerifyTest 21/21. The device kill (02-18 T2) is extra corroboration |
| 11 | SC-3b: An automated check proves no path deletes audio (device, Plaud cloud, vault) | ✓ VERIFIED (locally) | `bash scripts/no-delete-scan.sh` → `no-delete: ok (4 allowed hits, 0 pending)`; in `check` (build.gradle.kts:37) with a self-test that plants every banned form (test_no_delete_scan.py rc=0); NoDeleteTriggerTest 3/3; HttpGuardTest 7/7 (deleteIsRefusedForEveryAudience, plaudToolEnumIsReadOnly, driveTrashIsRefused). The planted-delete red CI run is 02-18 T3 |
| 12 | SC-4: Browse by folder and a timeline/calendar view; sort and filter | ✓ VERIFIED (JVM) | CalendarMonth, FilterSheet, Timeline wired in LibraryScreen; FolderPane in AdaptiveShell; SortKey {RECORDED, ADDED, DURATION, TITLE}. LibraryQueryTest 17/17, FolderOpsTest 7/7, LibraryUiTest 17/17, LibraryScreenUiTest, AdaptiveShellUiTest green. Fold render: 02-12 T3 / 02-18 T2. Its CI render backstop is red (gap 1) |
| 13 | SC-5a: Enter a key per provider and test it with one tap | ✓ VERIFIED | Provider list = Deepgram + Anthropic (CONTEXT line 196: Voyage in Phase 6). SettingsUiTest 15/15 (enterTestShowStatus, rejectedAndUnreachable, limitedKey), KeyTestClientTest 7/7 (zero-spend, pinned hosts, body-blind) |
| 14 | SC-5b: Keys and Plaud tokens only in Keystore/Keychain, never in the DB or a backup | ⚠️ partial: Mac + DB + backup rules ✓, Android device pending | KeychainSecretStoreTest 4/4 ran on this Mac; PrivacyLogTest 4/4 (dbHoldsNoUrlOrKey, fullGraphSweep); Entities.kt has no token/secret/key column (grep 0); `allowBackup="false"` + data_extraction_rules excludes every domain (BackupRulesTest 3/3). Android Keystore and the real secret-shape counts: 02-12 T3 / 02-11 T3 |
| 15 | Full CI lane green on HEAD (project gate; plans 02-11/12/14/15/17/18 are `done_requires_ci_gate`) | ✗ FAILED | Run 47570060991 on 8d80dea: build job failed in RenderBackstopTest.e6MixedScriptHeading on ubuntu. Gap 1 |

**Score:** 6/15 truths verified (6 present but behavior-unverified, waiting on operator evidence; 3 failed). Truths 9 and 14 are mixed: their verified halves are not counted toward the score.

### Three lists

**(a) Verified now in code and automated tests:** 3 (zero-list alert when recordings are known), 5 (format sniff and import), 10 (verified-safe, interrupted never safe), 11 (no-delete gate, local), 12 (library folders, timeline, calendar, sort and filter on the JVM), 13 (key entry and one-tap test). Also the Mac halves of 9 and 14.

**(b) Needs operator device/account evidence (code present, wired, JVM-tested):**

| Truth | Producing step |
|---|---|
| 1 Mac leg, 14 Mac secret counts, tray | 02-11 Task 3 ("mac-run done") |
| 1 Fold leg, 9 Android playback, 14 Android Keystore, SC-4 window facts | 02-12 Task 3 ("fold connected", then "fold-run done") |
| 2 count match, and the probe retirement after it | 02-16 Task 2 ("sc1 done"), then 02-16 Task 1 (Claude) |
| 8 Drive inbox | 02-15 Task 3 ("spike done", operator) → 02-17 Task 2 (Claude code: currently MISSING) |
| 6, 7 entry points on the real devices; 10 Fold kill; 12 Fold renders; 14 roll-up | 02-18 Task 2 ("devices done") |
| 11 red-proof CI run; review; phase PR green | 02-18 Task 3 (Claude, after everything else) |
| Schema v1 freeze | 02-19 Task 1 (blocking-human decision) |

**(c) Real gaps needing new work:** gap 1 (CI red: RenderBackstopTest e6 under Linux fonts) and gap 2 (empty first sync with a positive Plaud total shows "No recordings"). Gap 3 is not new work: it is planned in 02-17 Task 2.

### Required Artifacts (level 1-3)

| Artifact | Status | Details |
|---|---|---|
| sync/SyncEngine.kt, SyncGuards.kt | ✓ VERIFIED | Wired from AppGraph.wake; guards pure and tested |
| vault/VaultStore.kt, VaultVerify.kt, DownloadJob.kt, VaultFs.kt | ✓ VERIFIED | VaultFs is the only file allowed to move or discard bytes (allowlist: 3 VaultFs sites + 1 HttpClients guard) |
| importer/AudioSniffer.kt, Importer.kt | ✓ VERIFIED | Reached from the Mac drop, Cmd+O, Android share, SAF |
| drive/DriveClient.kt, LoopbackDriveAuth.kt, DriveInbox.kt | ⚠️ ORPHANED (DriveInbox) | Auth + client wired into Settings; DriveInbox constructed but never invoked |
| desktop/KeychainSecretStore.kt, LoopbackAuthBrowser.kt, MacChrome.kt, Main.kt | ✓ VERIFIED (JVM, this Mac) | Packaged-app run pending (02-11) |
| androidApp MainApplication, KeystoreSecretStore, CustomTabsAuthBrowser, WakeWorker, AndroidImport, PlaybackService | ⚠️ built, unit-tested, never run on a device | 02-12 / 02-18 |
| ui/library/*, ui/settings/SettingsScreen.kt, ui/alerts/* | ✓ VERIFIED (JVM UI tests) | Window #14 (SyncStrip lines) and #20 (import progress line) are open stubs against the UI-SPEC |
| scripts/no-delete-scan.sh + allowlist | ✓ VERIFIED | 0 pending |
| scripts/schema-freeze-check.sh | ⚠️ present, nothing frozen | "0 frozen files" until 02-19 |

### Key Link Verification

| From | To | Via | Status |
|---|---|---|---|
| Mac timer and app open | AppGraph.wake | `syncTicker`, `appScope.launch` (Main.kt:106-107) | WIRED |
| Android worker and open | AppGraph.wake | WakeWorker.doWork (consent-gated), MainActivity.wake | WIRED |
| AppGraph.wake | SyncEngine.syncOnce → JobRunner.runDue | AppGraph.kt:128-136 | WIRED |
| SyncEngine outcome | Library banner | sync_state.lastOutcome → LibraryController.alerts | WIRED (persisted) |
| Drop / Cmd+O / share / SAF | Importer | `library.import(...)` / AndroidImport | WIRED |
| DriveInbox | any trigger | none | NOT_WIRED (02-17 T2) |
| Settings key Test | KeyTestClient | SettingsController.testKey | WIRED |
| no-delete scan | `check` + CI build job | build.gradle.kts:37 | WIRED |

### Data-Flow Trace (Level 4)

| Artifact | Data | Source | Real data | Status |
|---|---|---|---|---|
| Library rows and badges | LibraryRow + deriveVaultState | Room Flow (recording + audio_blob + job) | Yes (fakes in tests) | ✓ FLOWING |
| Alert banners | AppAlert list | sync_state row + last failure | Yes | ✓ FLOWING |
| Settings key status | KeyStatus | SecretStore + KeyTestClient | Yes | ✓ FLOWING |
| Drive inbox counts | DriveInboxCounts | DriveInboxDao.observeCounts | No consumer in the UI yet | ✗ DISCONNECTED (planned 02-17 T2) |

### Behavioral Spot-Checks (all run in this session)

| Behavior | Command | Result | Status |
|---|---|---|---|
| Full local gate | `scripts/gw check :androidApp:assembleDebug` | BUILD SUCCESSFUL, exit 0. Note: the test tasks were UP-TO-DATE there, so they were re-run below | ✓ PASS |
| Shared + desktop tests executed fresh | `scripts/gw :shared:jvmTest --rerun :desktopApp:jvmTest --rerun` | exit 0. JUnit XML: shared 37 classes / 319 tests / 0 failures / 0 errors / 0 skipped; desktop 12 / 65 / 0 / 0 / 0 | ✓ PASS |
| Android unit tests executed fresh | `scripts/gw :androidApp:testDebugUnitTest --rerun` | exit 0. 7 classes / 37 tests / 0 / 0 / 0 | ✓ PASS |
| No-delete scan | `bash scripts/no-delete-scan.sh` | `no-delete: ok (4 allowed hits, 0 pending)` | ✓ PASS |
| Privacy scan | `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=255` | ✓ PASS |
| Schema freeze | `bash scripts/schema-freeze-check.sh` | `schema-freeze: ok (0 frozen files)`: nothing frozen yet | ? (02-19) |
| Python self-tests | test_no_delete_scan, test_privacy_scan, test_licence_header_scan, test_ignore_rules, test_run_sdk_spike, tools/test_evidence_tools, tools/plaud-probe/test_probe | all rc=0 (7/7) | ✓ PASS |
| CI on HEAD | `gh run view 47570060991` | completed / failure (build); secrets ✓, desktop-macos ✓ | ✗ FAIL |
| Device suites | `adb shell am instrument …` | MEASUREMENT UNAVAILABLE: no device attached (02-12 round A) | ? SKIP |

### Probe Execution

| Probe | Command | Result | Status |
|---|---|---|---|
| tools/plaud-probe self-test (still present; retirement is 02-16 T1) | `python3 -I tools/plaud-probe/test_probe.py` | rc=0 | PASS |
| Real-account probes (FACT lines) | 02-11 / 02-12 operator runs | MEASUREMENT UNAVAILABLE: needs the operator runs | not run |

### Requirements Coverage

| Requirement | Source plans | Status | Evidence |
|---|---|---|---|
| SYNC-01 | 02-01, 03, 08, 10, 11, 12, 16, 18, 20 | ? NEEDS HUMAN | Code + fakes verified (truth 1); real-account runs pending |
| SYNC-02 | 02-01, 04, 18, 19 | ✓ SATISFIED in code; freeze + red-proof pending | Truths 10, 11; 02-19 freeze and 02-18 T3 red-proof outstanding |
| SYNC-04 | 02-05, 06, 09, 11, 12, 14, 15, 17, 18 | ✗ BLOCKED (Drive leg) / ? NEEDS HUMAN (device legs) | Truths 5-8 |
| SYNC-05 | 02-10, 16, 18 | ✗ PARTIAL | Truth 3 verified; truth 4 failed (gap 2) |
| SET-01 | 02-07, 11, 12, 18, 20 | ✓ SATISFIED in code; Android device pending | Truths 13, 14 |
| UI-02 | 02-02, 08, 12, 13, 18 | ✓ SATISFIED (JVM); CI backstop red; Fold render pending | Truth 12, gap 1 |

All six phase IDs appear in plan frontmatter, and REQUIREMENTS.md maps exactly these six to Phase 2 (lines 150-153, 190, 195). There are no orphaned requirements. All six are still `[ ]` / Pending in REQUIREMENTS.md, which is correct until these gaps close.

### Anti-Patterns and Open Windows

There are no unreferenced `TBD`/`FIXME`/`XXX` debt markers in the main sources changed by this phase. All open defects are tracked in `.planning/WINDOWS.md` (open_count 16):

| Window | File | Kind | Severity | Impact |
|---|---|---|---|---|
| #27 | TrigramJvmTest | intermittent CI failure (UncaughtExceptionsBeforeTest), cause unknown | ⚠️ Warning | A leaking coroutine somewhere in shared jvmTest; can turn CI red at random |
| #29 | shared/build.gradle.kts | renders output declared in 8d80dea; not closable until a green run | ⚠️ Warning | Tied to gap 1 |
| #13 | SyncEngine.kt | INCOMPLETE page number kept in memory only | ⚠️ Warning | After a restart the INCOMPLETE banner is missing until the next sync |
| #14 | SyncStrip.kt | Offline / Rate limited / Not connected lines not built | ⚠️ Warning | The strip can read "Synced …" style text while offline; failures still raise INCOMPLETE |
| #20 | LibraryScreen.kt | no "Importing {n} files…" progress line | ℹ️ Info | A long import shows nothing until its result |
| #3, #10, #12, #16, #19, #21 | Settings, Alerts, Importer | UI-SPEC copy deviations awaiting operator approval | ℹ️ Info | Copy only |
| #7 | LibraryController.kt | API shape deviation (consumed by hosts) | ℹ️ Info | Documented |
| #26 | Importer.kt | changed-Drive-file identity | ℹ️ Info | Phase 8 / council question |
| #23, #25, #28 | operator-blocked steps | unrun-verify | (list b) | See above |

Other risks, stated rather than papered over:
- **Mac packaging.** The 02-11 distributable bundles a jlink runtime that links Homebrew dylibs (harfbuzz, freetype, libpng, jpeg-turbo, giflib, little-cms2). It runs on this Mac only while those formulae exist. Release-grade packaging needs Temurin, which is an operator decision.
- **Render review contradiction.** `raw/sc4-render.md` records `RENDER jvm reviewed=27 clipped=0 truncated=0 (ATTESTED)`. That review saw macOS renders only, and CI's Linux render of the same e6 heading fails "last line box is clipped". The attestation does not cover other font stacks.

### Deferred Items

None are deferred. Drive *backup* is Phase 5 and two-device identity is Phase 8, but the Drive *inbox* (gap 3) and the first-sync alert (gap 2) are Phase 2 requirements (SYNC-04, SYNC-05). No later phase covers them.

### Gaps Summary

1. **CI red on HEAD (gap 1).** The 02-18 render backstop's e6 heading check fails on ubuntu and passes on macOS. Diagnose it before anything else is pushed. It may be a test that mishandles a designed ellipsis, or a real clip on taller Devanagari fonts, which Android also uses. Fix the source if the source is wrong; never relax the assertion just to get green.
2. **First-sync blind spot (gap 2).** An empty first list is reported as "No recordings in your Plaud account" even when Plaud's own totalCount is positive. The fix is small and test-first in SyncGuards. Confirm the reading of D-06.
3. **Drive inbox not user-reachable (gap 3).** Planned. It needs the operator's Google Cloud setup and spike (02-15 T3), then 02-17 T2.

All remaining SC proof is operator device/account evidence (list b) plus the 02-19 freeze decision. Do not tick any of the six requirements, and do not set `nyquist_compliant: true`, until those are captured and the gates above exit 0 on a green CI head.

---

_Verified: 2026-12-05T21:21:31Z_
_Verifier: Claude (gsd-verifier)_
