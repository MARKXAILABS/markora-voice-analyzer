---
schema_version: 1
open_count: 26
waived_count: 0
fixed_count: 20
total_count: 46
last_updated: 2026-12-06T19:19:40.104Z
---

# Broken Windows Ledger

> Cross-phase defect register. With `workflow.windows_enforce` enabled, `/gsd-ship` blocks while `open_count > 0`.
> Waive with `gsd-tools windows waive <id> "<reason>"` (reason required).
> Mark fixed with `gsd-tools windows fixed <id>`.

| id | phase | kind | file | line | description | status | reason | recorded_at | resolved_at |
|----|-------|------|------|------|-------------|--------|--------|-------------|-------------|
| 1 | 02 | stub | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt |  | VaultStore.commit stores Ogg only (other formats Rejected UNSUPPORTED_FORMAT) until the 02-06 AudioSniffer supplies ext/mime | fixed |  | 2026-12-05T15:02:19.874Z | 2026-12-05T16:35:22.853Z |
| 2 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-01 done_requires_ci_gate: phase PR full CI lane not yet run on a head containing 02-01 (branch not pushed by the executor) | fixed |  | 2026-12-05T15:02:19.998Z | 2026-12-05T16:52:20.259Z |
| 3 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt |  | 02-07: three copy strings not in the UI-SPEC contract need operator approval: malformed-key inline error, Show key / Hide key reveal toggle | open |  | 2026-12-05T16:49:57.581Z |  |
| 4 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt |  | 02-07: KeyTestResult folds 429 and 5xx into UNREACHABLE (per plan), so the distinct UI-SPEC lines 'Test: 429' / 'Test: 5xx' cannot be chosen; 02-08 must carry the status or accept one line | fixed |  | 2026-12-05T16:49:57.695Z | 2026-12-05T17:17:39.850Z |
| 5 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt |  | 02-07: confirm dialogs do not move initial focus to the safe button (UI-SPEC 'default focus first') | fixed |  | 2026-12-05T16:49:57.810Z | 2026-12-05T17:50:46.474Z |
| 6 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-08 done_requires_ci_gate: full CI lane not yet run on a head containing 02-08 (branch not pushed by the executor) | fixed |  | 2026-12-05T17:18:01.814Z | 2026-12-05T17:34:19.577Z |
| 7 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt |  | 02-08: importResults emits commonMain ImportNotice (not ImportBatchResult) and play takes (id, player); hosts 02-11/02-12 consume these shapes | open |  | 2026-12-05T17:18:01.928Z |  |
| 8 | 02 | stub | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt |  | 02-08: detail metadata lacks the UI-SPEC '· verified {date}' suffix (no verifiedAt on LibraryRow yet) | fixed |  | 2026-12-05T17:18:02.047Z | 2026-12-05T19:44:15.193Z |
| 9 | 02 | stub | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt |  | 02-08: playback speed not persisted across sessions (PrefKey.PLAYBACK_SPEED unused until 02-13 LibraryPrefs); Filters and Connect Plaud acts hidden until 02-13 / 02-20 | fixed |  | 2026-12-05T17:18:02.163Z | 2026-12-05T19:44:15.303Z |
| 10 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt |  | 02-20: Plaud account row shows Connected · Region but no masked e-mail: C-06 get_current_user carries id + region only, so there is no e-mail to mask; needs a Plaud field or a UI-SPEC change | open |  | 2026-12-05T17:51:02.056Z |  |
| 11 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-20 done_requires_ci_gate: full CI lane not yet run on a head containing 02-20 (branch not pushed by the executor) | fixed |  | 2026-12-05T17:53:58.889Z | 2026-12-05T18:28:41.117Z |
| 12 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt |  | 02-10: DIFFERENT_ACCOUNT banner says 'another Plaud account' without the UI-SPEC masked e-mail (same root as #10: get_current_user has no e-mail) | open |  | 2026-12-05T18:26:07.364Z |  |
| 13 | 02 | stub | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt |  | 02-10: INCOMPLETE banner's page number is held in memory only (no sync_state column in the frozen v1 schema); after a restart the INCOMPLETE banner is not shown until the next sync | open |  | 2026-12-05T18:26:07.476Z |  |
| 14 | 02 | stub | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/SyncStrip.kt |  | 02-10: sync strip Offline / Rate limited (429) / Not connected lines from UI-SPEC not built; strip shows syncing or 'Synced {rel} · n recordings · s safe' only | open |  | 2026-12-05T18:26:07.588Z |  |
| 15 | 02 | stub | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt |  | 02-10: DOWNLOADS_NEED_ATTENTION banner's 'Show affected' act is not wired by any host (onShowAffected null, act hidden) until the 02-13 Filters work | fixed |  | 2026-12-05T18:26:07.699Z | 2026-12-05T19:44:15.415Z |
| 16 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt |  | 02-10: Sync details block is always shown under the Plaud row instead of an expandable section (UI-SPEC 'Sync details'); needs operator OK or a follow-up | open |  | 2026-12-05T18:26:07.816Z |  |
| 17 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-10: full CI lane not yet run on a head containing 02-10 (branch not pushed by the executor); local check + assembleDebug green | fixed |  | 2026-12-05T18:26:07.929Z | 2026-12-05T18:50:55.204Z |
| 18 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-14 done_requires_ci_gate (hub file AndroidManifest.xml): full CI lane not yet run on a head containing 02-14 (branch not pushed by the executor); local check + assembleDebug + Python self-tests green | fixed |  | 2026-12-05T20:00:10.526Z | 2026-12-05T21:13:37.264Z |
| 19 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt |  | 02-14 (from 02-06): refusal copy needs an operator/UI-SPEC decision: (a) files past the 50-file cap read TOO_LARGE 'Not enough storage to import this file.' (proposed: 'Only 50 files can be imported at once. Import this one again.'); (b) a refused file with no name (own-app or file:// URI) is listed as 'Imported recording' in Refused files | open |  | 2026-12-05T20:00:10.639Z |  |
| 20 | 02 | stub | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt |  | 02-14: UI-SPEC Import snackbar row 'In progress: Importing {n} files…' is not built by any plan (importMessage has no in-progress case); a long share or SAF import shows nothing until its result snackbar | open |  | 2026-12-05T20:00:10.753Z |  |
| 21 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt |  | 02-15: Drive row status word 'Google Drive not connected' is not in the UI-SPEC contract (mirrors 'Plaud not connected'); the row also reuses 'Google Drive access removed' (banner headline) and 'Keychain locked' (key status word) as status words, and the inbox line waits for 02-17. Needs operator copy approval | open |  | 2026-12-05T20:30:42.356Z |  |
| 22 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-15 done_requires_ci_gate (hub file desktopApp/build.gradle.kts): full CI lane not yet run on a head containing 02-15 Tasks 1-2 (branch not pushed by the executor); local check + assembleDebug + Python self-tests green | fixed |  | 2026-12-05T20:30:42.481Z | 2026-12-05T21:13:37.375Z |
| 23 | 02 | unrun-verify | .planning/phases/02-vault-and-import/evidence/raw/drive-spike.md |  | 02-15 Task 3: D-18 spike evidence gate not run; needs the operator's Google Cloud setup (drive.file only, In production) and scripts/gw :desktopApp:driveSpike with the real account (02-15-PARTIAL.md) | fixed |  | 2026-12-05T20:30:42.608Z | 2026-12-05T21:45:08.181Z |
| 24 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-17 done_requires_ci_gate (hub file androidApp/build.gradle.kts): full CI lane not yet run on a head containing 02-17 Tasks 1 and 3; local check + assembleDebug + Python self-tests green | fixed |  | 2026-12-05T20:50:10.779Z | 2026-12-05T21:13:37.489Z |
| 25 | 02 | unrun-verify | .planning/phases/02-vault-and-import/02-17-PLAN.md |  | 02-17 Task 2 (DRIVE-BUILD variant, Settings inbox line, Mac Open Inbox Folder) not built: waits on 02-15 Task 3 spike result in evidence/raw/drive-spike.md (02-17-PARTIAL.md) | fixed |  | 2026-12-05T20:50:10.899Z | 2026-12-05T22:02:44.779Z |
| 26 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt |  | 02-17: a Drive file whose bytes changed in Drive is recorded under file:<sha256> (sourceKind DRIVE) because drive:<fileId> is held by the first version; cross-device identity of changed Drive files is a Phase 8 / council question (02-17-PARTIAL.md deviation 2) | open |  | 2026-12-05T20:50:11.019Z |  |
| 27 | 02 | fixme | shared/src/jvmTest/kotlin/com/markxailabs/markora/spike/TrigramJvmTest.kt |  | Intermittent CI failure: run 47563448351 (1e14933) build job failed TrigramJvmTest.h_romanisedVsDevanagari with kotlinx.coroutines.test.UncaughtExceptionsBeforeTest — a coroutine exception leaked from an earlier test class (Trigram is the only runTest user, so it gets blamed). Same code green on 47566238891 twice; 7 local runs (3 plain, 4 CPU-saturated) and a 40-iteration teardown probe never reproduced it. Cause unknown. aadf054 now uploads test-results XML on build failure: on the next occurrence read the suppressed cause there, fix the leaking source (or test teardown) and close this window. | open |  | 2026-12-05T20:53:14.494Z |  |
| 28 | 02 | unrun-verify | .planning/phases/02-vault-and-import/02-18-PLAN.md |  | 02-18 Tasks 2 and 3 not run: device proofs (SC-2 imports/plays/Drive inbox on both devices, SC-3 Fold kill mid-download, SC-4 Fold renders, SC-5 roll-up) are operator-only; phase PR green lane, red-proof draft PR and zero-PENDING roll-up wait on every other plan and phase verification (02-18-PARTIAL.md) | open |  | 2026-12-05T21:10:28.847Z |  |
| 29 | 02 | deviation | shared/build.gradle.kts |  | 02-18: the Task 1 gate can pass its gradle step from the build cache without running RenderBackstopTest, because shared/build/renders is not a declared jvmTest output; after a cache restore the PNGs are absent and the gate fails at the capture floor (seen once, 2026-12-05). Workaround used: --rerun before the gate. Lean: declare outputs.dir(layout.buildDirectory.dir("renders")) on the jvmTest task (hub file, CI-gated) | fixed |  | 2026-12-05T21:10:28.961Z | 2026-12-05T21:49:16.312Z |
| 30 | 02 | deviation | .planning/phases/02-vault-and-import/02-15-PLAN.md |  | 02-15 Task 3 step 1 / D-19 not met: the Drive OAuth consent screen is External but still in Testing (operator as test user), not In production, because publishing needs a homepage and privacy-policy URL the project lacks; refresh tokens expire after 7 days until published (T-02-15-5 mitigation not in place). Operator item parked: publish the OAuth app to In production. | open |  | 2026-12-05T21:45:08.295Z |  |
| 31 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-17 done_requires_ci_gate: full CI lane not yet run on a head containing 02-17 Task 2 (96db69a RED, e9567e8 GREEN); local Task 2 verify, full check + assembleDebug, Python self-tests and privacy scan green | fixed |  | 2026-12-05T22:02:44.892Z | 2026-12-05T22:13:52.200Z |
| 32 | 02 | unrun-verify | desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt |  | 02-17 Task 2: the Mac folder-mode FileDialog (Choose watched folder…) and File > Open Inbox Folder (Finder) are AWT-modal and not exercised headless; JVM tests inject the chooser. Needs one operator run on the Mac | open |  | 2026-12-05T22:02:45.004Z |  |
| 33 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt |  | 02-17 Task 2: Import from Drive and the watched-folder scan post no import notice; outcomes live in the drive_inbox_item ledger and counts-only logs (DriveInboxDao.observeCounts has no UI). A visible per-pick result needs UI-SPEC copy the operator has not approved | open |  | 2026-12-05T22:02:45.116Z |  |
| 34 | 02 | fixme | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt | 149 | Found in the 02-11 Mac run (operator, 2026-12-06): a successful Connect Plaud starts no sync. connectPlaud() only logs settings.plaud connect=CONNECTED; AppGraph.wake() runs only from the 30-min ticker, app open or Sync now, so a first-time user sees an empty library for up to 30 min. connectDrive() (line 186) has the same gap for DriveInbox.retryPending. Fix AFTER 'mac-run done' (do not rebuild desktopApp mid-run): add WakeReason.CONNECT; on PlaudConnectResult.Connected and on Drive CONNECTED call the injected wake(WakeReason.CONNECT) through the existing single-flight AppGraph.wake (as importFromDrive does at line 253); RED test first: a successful connect produces exactly one syncOnce, a Rejected/failed connect produces none. Blocks ship. | open |  | 2026-12-06T07:43:55.646Z |  |
| 35 | 02 | fixme | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt | 58 | 02-11 Mac run (2026-12-06): the first real sync fails, sync outcome=INCOMPLETE error=API_CHANGED page=1, after a good connect. Diagnosability fixed: the sync log now carries reason=<ApiChanged code word> and the refused reply logs FACT PLAUD <tool> shape: <field names + value types only>. Cause NOT yet known: needs one operator Sync now on a build with this change. Leading hypothesis (unproven): LIST_PAGE_SIZE=100 (02-CONTRACTS marked it for the real run to confirm) while the phase-1 live probe only ever sent limit<=20. Fix = /gsd-debug with the captured shape replayed through PlaudMcpClient (stored under ~/Markora-private, never git); never weaken a parser check. Blocks ship. | fixed |  | 2026-12-06T07:50:59.104Z | 2026-12-06T19:19:39.989Z |
| 36 | 02 | fixme | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt | 170 | 02-11 Mac run (2026-12-06): on an expanded window the alert banner in the narrow list pane put its actions beside the body, squeezing the text into a ~90 px column that broke words mid-word. Root cause: stacking keyed on the window size class (compact), not the banner's own width. Fixed: BoxWithConstraints stacks below 600 dp; SyncBannerUiTest.narrowPaneStacksActionsOnExpandedWindow (RED first). Close after CI green and a look on the Mac and the Fold cover screen. | open |  | 2026-12-06T07:50:59.218Z |  |
| 37 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt | 75 | WINDOWS #35 follow-up: new AlertKind.TOOL_MISSING banner ships copy given by the coordinating session ('Plaud changed its tools' / 'Sync is paused so nothing is miscounted. Recordings already here are safe. An app update is needed.') that is not yet in the operator-approved UI-SPEC Copywriting Contract. Operator approves or replaces it (parked in morning.md). | open |  | 2026-12-06T09:03:42.061Z |  |
| 38 | 02 | unrun-verify | .planning/phases/02-vault-and-import/02-11-PLAN.md | 1 | 02-11 Mac run BLOCKED by #35 (2026-12-06): Plaud reshaped its MCP server. Live tools/list now offers only get_current_user, get_file, get_note, get_transcript, list_files; the granted scope is identical to phase 1. list_recordings, get_recording and list_folder are gone, so the app cannot import from Plaud. Remap decided and planned (2026-12-06): gap plans 02-21..02-24 (list_files paging, get_file presigned_url download, folders local-only, final five-tool enum). The block is now mechanical, not prose: 02-11, 02-12, 02-16 and 02-18 list 02-24 in depends_on and sit at waves 5, 6 and 9, after the remap waves 1-4 (02-21..02-24), and 02-24 is done only when the phase PR's CI is green on a head with the remap commits. Closes on the 02-11 operator run with a live sync OK. | fixed |  | 2026-12-06T09:16:16.725Z | 2026-12-06T19:19:40.104Z |
| 39 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt | 40 | #35 diagnostics: the D-14 PlaudTool enum gained LIST_FILES and GET_FILE (read tools, used only by the once-per-process reshaped-server probe that logs reply shapes). readOnlyEnum now also asserts every enum name is get_/list_. Mapping them into real sync is a separate, explicit C-06/D-14 decision, not done here. | fixed |  | 2026-12-06T09:16:16.845Z | 2026-12-06T11:36:32.456Z |
| 40 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt | 160 | D-23 deviation (gap closure 02-21, 2026-12-06): Plaud's reshaped MCP server has no folder tool (list_folder gone, WINDOWS #35), so the Plaud folder mirror is retired: sync writes no folder row and no recording folderId. Folders are local-only (USER); existing PLAUD rows are kept (no delete) and stay non-renamable. Recorded as a dated amendment under D-23 in 02-CONTEXT.md and in C-07. Close when 02-21 is merged green in CI; re-open only if Plaud offers a folder tool again (a new decision). | open |  | 2026-12-06T10:06:31.204Z |  |
| 41 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt | 70 | Plaud duration unit unknown (gap closure 02-22/02-23, 2026-12-06): list_files/get_file give duration:int with no documented unit (ms or s). VaultVerify accepts a measured duration matching either unit (D-13 amendment) and list-time recording.durationMs stays null, so a Plaud row shows no duration until it is Safe (then the measured duration shows, D-10). Exit: the 02-11/02-12 operator runs capture FACT PLAUD duration_unit (and the page1 span_is_s/span_is_ms counts); then one RED-first quick task pins the unit (list duration stored, verify on one unit) and closes this window. | open |  | 2026-12-06T10:06:31.322Z |  |
| 42 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt | 129 | Interrupted download resumes late (Mac run 57ee2ac, 2026-12-06). Quitting mid-download leaves the job RUNNING with a lease of up to 5 min (LEASE_MS, renewed every 60 s); JobDao.due/claim only take a RUNNING row once leaseUntilMs < now. On relaunch the APP_OPEN wake (wake.start lost=0) cannot claim it, and the next automatic wake on the Mac is the 30-min timer (Main.kt SYNC_INTERVAL), so the resume waits for the lease to lapse plus another wake. Evidence (value-free log, same stderr stream so order is emission order): in the relaunched process, FACT O-5 range_status: 206 and job DONE follow the SECOND sync, not the first. This is NOT a log-flush defect: AppLog.sink is one autoflush System.err PrintStream for sync and job lines alike. No data loss (206 resume, row Safe). Fix options: (1) runner arms a one-shot wake at the earliest unexpired lease (general, safe with any number of runners); (2) APP_OPEN releases leases held by a previous process owner (needs the single-instance guarantee). Exit: chosen fix with a RED JobRunner test (quit mid-run, relaunch, job claimed within lease+epsilon without a manual wake). | open |  | 2026-12-06T13:46:24.585Z |  |
| 43 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt | 93 | A browser-based step is silent while it waits (Mac run 57ee2ac, 2026-12-06). Import from Drive opens the Google Picker in the DEFAULT browser (Safari here), on the main desktop Space when Markora is full screen. Markora shows nothing in-app, so the operator saw 'nothing happened' and clicked again. The click works: a 127.0.0.1 loopback listener waits for the pick, and no settings.drive line is logged until it returns. The same gap exists for Connect Plaud and Connect Google Drive sign-in (no pending state in SettingsController / SettingsScreen). Fix (after the Mac run, RED-first): while a pick or sign-in is pending, the Drive/Plaud row shows 'Finish choosing in your browser…' with Cancel, which closes the loopback listener. A second click while pending reuses the pending flow and starts no new listener. Log drive.auth pick=PENDING / plaud.auth connect=PENDING when the browser opens (value-free). Copy goes through the UI-SPEC copy approval like #37. Folded in 2026-12-07 (Mac run ab5c35f): a pick or sign-in is per-process by design (PKCE verifier and state are memory-only, LoopbackDriveAuth), so if the waiting process ends (quit, close-and-reopen from the Dock) the pick is lost and the browser is left on a dead 127.0.0.1 callback. Do not persist the verifier to survive this. The pending row (process-scoped) disappears with the process, so a relaunch shows the normal Import/Connect action and a retry starts a fresh pick; the in-app copy should say that closing Markora cancels a pending pick. Exit: SettingsUi tests for the pending row, Cancel and the double-click, plus one Mac-run observation. | open |  | 2026-12-06T18:40:10.724Z |  |
| 44 | 02 | deviation | .planning/phases/02-vault-and-import/02-11-SUMMARY.md | 1 | 02-11 executed with eight plan deviations, all recorded in 02-11-SUMMARY.md: fixture lengths checked against ffprobe (alac/s16/f32 are 2.000 s); SingleInstance answers an in-process second acquire from a set (POSIX locks are per process); AdaptiveShell gains openSettings: Flow<Unit> (shared file outside files_modified); no AppGraph.close (quit cancels the app scope); loopback binds 127.0.0.1 explicitly; LoopbackAuthBrowser.open times out after PENDING_TTL_MS; template tray images enabled up front; operator log at ~/Markora-private/phase2/markora-mac-run.log rather than $TMPDIR. Plus SC-1 capture scoped to the remap builds (log line 210 on) and the tray light render UNOBSERVED. | open |  | 2026-12-06T19:17:50.664Z |  |
| 45 | 02 | deviation | desktopApp/build.gradle.kts | 1 | Mac packaging risk (02-11, 2026-12-07): the distributable is built with Homebrew openjdk@21 and -Pcompose.desktop.packaging.checkJdkVendor=false (no Temurin installed). otool -L shows the bundled jlink runtime linking /opt/homebrew dylibs (giflib, jpeg-turbo, libpng, harfbuzz, freetype, little-cms2), so the .app runs only on a Mac with those formulae and a brew major bump can break it. CI's packaged step uses Temurin. Exit: package releases with Temurin (operator installs it) or bundle the dylibs; re-run the packaged decode check. | open |  | 2026-12-06T19:17:50.780Z |  |
| 46 | 02 | deviation | .planning/phases/02-vault-and-import/evidence/raw/sc1-mac.md | 1 | Tray icon light-menu-bar render UNOBSERVED (02-11 Mac run, 2026-12-07): the plan's 'TRAY visible light+dark (ATTESTED)' could not be attested. Dark is observed. With appearance set to Light the menu bar stayed dark because the wallpaper is black, so the light render was never seen. The icon is a template image (apple.awt.enableTemplateImages, VERIFIED in this JDK), which macOS tints for either bar. Exit: observe it once with a light wallpaper or light menu bar (02-18 README lists it as UNOBSERVED until then). | open |  | 2026-12-06T19:17:50.895Z |  |

````json
[
  {
    "id": 1,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt",
    "line": null,
    "description": "VaultStore.commit stores Ogg only (other formats Rejected UNSUPPORTED_FORMAT) until the 02-06 AudioSniffer supplies ext/mime",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T15:02:19.874Z",
    "resolved_at": "2026-12-05T16:35:22.853Z",
    "milestone": "v1.0"
  },
  {
    "id": 2,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-01 done_requires_ci_gate: phase PR full CI lane not yet run on a head containing 02-01 (branch not pushed by the executor)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T15:02:19.998Z",
    "resolved_at": "2026-12-05T16:52:20.259Z",
    "milestone": "v1.0"
  },
  {
    "id": 3,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt",
    "line": null,
    "description": "02-07: three copy strings not in the UI-SPEC contract need operator approval: malformed-key inline error, Show key / Hide key reveal toggle",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T16:49:57.581Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 4,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt",
    "line": null,
    "description": "02-07: KeyTestResult folds 429 and 5xx into UNREACHABLE (per plan), so the distinct UI-SPEC lines 'Test: 429' / 'Test: 5xx' cannot be chosen; 02-08 must carry the status or accept one line",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T16:49:57.695Z",
    "resolved_at": "2026-12-05T17:17:39.850Z",
    "milestone": "v1.0"
  },
  {
    "id": 5,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt",
    "line": null,
    "description": "02-07: confirm dialogs do not move initial focus to the safe button (UI-SPEC 'default focus first')",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T16:49:57.810Z",
    "resolved_at": "2026-12-05T17:50:46.474Z",
    "milestone": "v1.0"
  },
  {
    "id": 6,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-08 done_requires_ci_gate: full CI lane not yet run on a head containing 02-08 (branch not pushed by the executor)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T17:18:01.814Z",
    "resolved_at": "2026-12-05T17:34:19.577Z",
    "milestone": "v1.0"
  },
  {
    "id": 7,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt",
    "line": null,
    "description": "02-08: importResults emits commonMain ImportNotice (not ImportBatchResult) and play takes (id, player); hosts 02-11/02-12 consume these shapes",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T17:18:01.928Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 8,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt",
    "line": null,
    "description": "02-08: detail metadata lacks the UI-SPEC '· verified {date}' suffix (no verifiedAt on LibraryRow yet)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T17:18:02.047Z",
    "resolved_at": "2026-12-05T19:44:15.193Z",
    "milestone": "v1.0"
  },
  {
    "id": 9,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt",
    "line": null,
    "description": "02-08: playback speed not persisted across sessions (PrefKey.PLAYBACK_SPEED unused until 02-13 LibraryPrefs); Filters and Connect Plaud acts hidden until 02-13 / 02-20",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T17:18:02.163Z",
    "resolved_at": "2026-12-05T19:44:15.303Z",
    "milestone": "v1.0"
  },
  {
    "id": 10,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt",
    "line": null,
    "description": "02-20: Plaud account row shows Connected · Region but no masked e-mail: C-06 get_current_user carries id + region only, so there is no e-mail to mask; needs a Plaud field or a UI-SPEC change",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T17:51:02.056Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 11,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-20 done_requires_ci_gate: full CI lane not yet run on a head containing 02-20 (branch not pushed by the executor)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T17:53:58.889Z",
    "resolved_at": "2026-12-05T18:28:41.117Z",
    "milestone": "v1.0"
  },
  {
    "id": 12,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt",
    "line": null,
    "description": "02-10: DIFFERENT_ACCOUNT banner says 'another Plaud account' without the UI-SPEC masked e-mail (same root as #10: get_current_user has no e-mail)",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T18:26:07.364Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 13,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt",
    "line": null,
    "description": "02-10: INCOMPLETE banner's page number is held in memory only (no sync_state column in the frozen v1 schema); after a restart the INCOMPLETE banner is not shown until the next sync",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T18:26:07.476Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 14,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/SyncStrip.kt",
    "line": null,
    "description": "02-10: sync strip Offline / Rate limited (429) / Not connected lines from UI-SPEC not built; strip shows syncing or 'Synced {rel} · n recordings · s safe' only",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T18:26:07.588Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 15,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt",
    "line": null,
    "description": "02-10: DOWNLOADS_NEED_ATTENTION banner's 'Show affected' act is not wired by any host (onShowAffected null, act hidden) until the 02-13 Filters work",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T18:26:07.699Z",
    "resolved_at": "2026-12-05T19:44:15.415Z",
    "milestone": "v1.0"
  },
  {
    "id": 16,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt",
    "line": null,
    "description": "02-10: Sync details block is always shown under the Plaud row instead of an expandable section (UI-SPEC 'Sync details'); needs operator OK or a follow-up",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T18:26:07.816Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 17,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-10: full CI lane not yet run on a head containing 02-10 (branch not pushed by the executor); local check + assembleDebug green",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T18:26:07.929Z",
    "resolved_at": "2026-12-05T18:50:55.204Z",
    "milestone": "v1.0"
  },
  {
    "id": 18,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-14 done_requires_ci_gate (hub file AndroidManifest.xml): full CI lane not yet run on a head containing 02-14 (branch not pushed by the executor); local check + assembleDebug + Python self-tests green",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T20:00:10.526Z",
    "resolved_at": "2026-12-05T21:13:37.264Z",
    "milestone": "v1.0"
  },
  {
    "id": 19,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt",
    "line": null,
    "description": "02-14 (from 02-06): refusal copy needs an operator/UI-SPEC decision: (a) files past the 50-file cap read TOO_LARGE 'Not enough storage to import this file.' (proposed: 'Only 50 files can be imported at once. Import this one again.'); (b) a refused file with no name (own-app or file:// URI) is listed as 'Imported recording' in Refused files",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T20:00:10.639Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 20,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt",
    "line": null,
    "description": "02-14: UI-SPEC Import snackbar row 'In progress: Importing {n} files…' is not built by any plan (importMessage has no in-progress case); a long share or SAF import shows nothing until its result snackbar",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T20:00:10.753Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 21,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt",
    "line": null,
    "description": "02-15: Drive row status word 'Google Drive not connected' is not in the UI-SPEC contract (mirrors 'Plaud not connected'); the row also reuses 'Google Drive access removed' (banner headline) and 'Keychain locked' (key status word) as status words, and the inbox line waits for 02-17. Needs operator copy approval",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T20:30:42.356Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 22,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-15 done_requires_ci_gate (hub file desktopApp/build.gradle.kts): full CI lane not yet run on a head containing 02-15 Tasks 1-2 (branch not pushed by the executor); local check + assembleDebug + Python self-tests green",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T20:30:42.481Z",
    "resolved_at": "2026-12-05T21:13:37.375Z",
    "milestone": "v1.0"
  },
  {
    "id": 23,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/evidence/raw/drive-spike.md",
    "line": null,
    "description": "02-15 Task 3: D-18 spike evidence gate not run; needs the operator's Google Cloud setup (drive.file only, In production) and scripts/gw :desktopApp:driveSpike with the real account (02-15-PARTIAL.md)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T20:30:42.608Z",
    "resolved_at": "2026-12-05T21:45:08.181Z",
    "milestone": "v1.0"
  },
  {
    "id": 24,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-17 done_requires_ci_gate (hub file androidApp/build.gradle.kts): full CI lane not yet run on a head containing 02-17 Tasks 1 and 3; local check + assembleDebug + Python self-tests green",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T20:50:10.779Z",
    "resolved_at": "2026-12-05T21:13:37.489Z",
    "milestone": "v1.0"
  },
  {
    "id": 25,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/02-17-PLAN.md",
    "line": null,
    "description": "02-17 Task 2 (DRIVE-BUILD variant, Settings inbox line, Mac Open Inbox Folder) not built: waits on 02-15 Task 3 spike result in evidence/raw/drive-spike.md (02-17-PARTIAL.md)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T20:50:10.899Z",
    "resolved_at": "2026-12-05T22:02:44.779Z",
    "milestone": "v1.0"
  },
  {
    "id": 26,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt",
    "line": null,
    "description": "02-17: a Drive file whose bytes changed in Drive is recorded under file:<sha256> (sourceKind DRIVE) because drive:<fileId> is held by the first version; cross-device identity of changed Drive files is a Phase 8 / council question (02-17-PARTIAL.md deviation 2)",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T20:50:11.019Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 27,
    "kind": "fixme",
    "phase": "02",
    "file": "shared/src/jvmTest/kotlin/com/markxailabs/markora/spike/TrigramJvmTest.kt",
    "line": null,
    "description": "Intermittent CI failure: run 47563448351 (1e14933) build job failed TrigramJvmTest.h_romanisedVsDevanagari with kotlinx.coroutines.test.UncaughtExceptionsBeforeTest — a coroutine exception leaked from an earlier test class (Trigram is the only runTest user, so it gets blamed). Same code green on 47566238891 twice; 7 local runs (3 plain, 4 CPU-saturated) and a 40-iteration teardown probe never reproduced it. Cause unknown. aadf054 now uploads test-results XML on build failure: on the next occurrence read the suppressed cause there, fix the leaking source (or test teardown) and close this window.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T20:53:14.494Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 28,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/02-18-PLAN.md",
    "line": null,
    "description": "02-18 Tasks 2 and 3 not run: device proofs (SC-2 imports/plays/Drive inbox on both devices, SC-3 Fold kill mid-download, SC-4 Fold renders, SC-5 roll-up) are operator-only; phase PR green lane, red-proof draft PR and zero-PENDING roll-up wait on every other plan and phase verification (02-18-PARTIAL.md)",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T21:10:28.847Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 29,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/build.gradle.kts",
    "line": null,
    "description": "02-18: the Task 1 gate can pass its gradle step from the build cache without running RenderBackstopTest, because shared/build/renders is not a declared jvmTest output; after a cache restore the PNGs are absent and the gate fails at the capture floor (seen once, 2026-12-05). Workaround used: --rerun before the gate. Lean: declare outputs.dir(layout.buildDirectory.dir(\"renders\")) on the jvmTest task (hub file, CI-gated)",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T21:10:28.961Z",
    "resolved_at": "2026-12-05T21:49:16.312Z",
    "milestone": "v1.0"
  },
  {
    "id": 30,
    "kind": "deviation",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/02-15-PLAN.md",
    "line": null,
    "description": "02-15 Task 3 step 1 / D-19 not met: the Drive OAuth consent screen is External but still in Testing (operator as test user), not In production, because publishing needs a homepage and privacy-policy URL the project lacks; refresh tokens expire after 7 days until published (T-02-15-5 mitigation not in place). Operator item parked: publish the OAuth app to In production.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T21:45:08.295Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 31,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-17 done_requires_ci_gate: full CI lane not yet run on a head containing 02-17 Task 2 (96db69a RED, e9567e8 GREEN); local Task 2 verify, full check + assembleDebug, Python self-tests and privacy scan green",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T22:02:44.892Z",
    "resolved_at": "2026-12-05T22:13:52.200Z",
    "milestone": "v1.0"
  },
  {
    "id": 32,
    "kind": "unrun-verify",
    "phase": "02",
    "file": "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt",
    "line": null,
    "description": "02-17 Task 2: the Mac folder-mode FileDialog (Choose watched folder…) and File > Open Inbox Folder (Finder) are AWT-modal and not exercised headless; JVM tests inject the chooser. Needs one operator run on the Mac",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T22:02:45.004Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 33,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt",
    "line": null,
    "description": "02-17 Task 2: Import from Drive and the watched-folder scan post no import notice; outcomes live in the drive_inbox_item ledger and counts-only logs (DriveInboxDao.observeCounts has no UI). A visible per-pick result needs UI-SPEC copy the operator has not approved",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T22:02:45.116Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 34,
    "kind": "fixme",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt",
    "line": 149,
    "description": "Found in the 02-11 Mac run (operator, 2026-12-06): a successful Connect Plaud starts no sync. connectPlaud() only logs settings.plaud connect=CONNECTED; AppGraph.wake() runs only from the 30-min ticker, app open or Sync now, so a first-time user sees an empty library for up to 30 min. connectDrive() (line 186) has the same gap for DriveInbox.retryPending. Fix AFTER 'mac-run done' (do not rebuild desktopApp mid-run): add WakeReason.CONNECT; on PlaudConnectResult.Connected and on Drive CONNECTED call the injected wake(WakeReason.CONNECT) through the existing single-flight AppGraph.wake (as importFromDrive does at line 253); RED test first: a successful connect produces exactly one syncOnce, a Rejected/failed connect produces none. Blocks ship.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T07:43:55.646Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 35,
    "kind": "fixme",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt",
    "line": 58,
    "description": "02-11 Mac run (2026-12-06): the first real sync fails, sync outcome=INCOMPLETE error=API_CHANGED page=1, after a good connect. Diagnosability fixed: the sync log now carries reason=<ApiChanged code word> and the refused reply logs FACT PLAUD <tool> shape: <field names + value types only>. Cause NOT yet known: needs one operator Sync now on a build with this change. Leading hypothesis (unproven): LIST_PAGE_SIZE=100 (02-CONTRACTS marked it for the real run to confirm) while the phase-1 live probe only ever sent limit<=20. Fix = /gsd-debug with the captured shape replayed through PlaudMcpClient (stored under ~/Markora-private, never git); never weaken a parser check. Blocks ship.",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-06T07:50:59.104Z",
    "resolved_at": "2026-12-06T19:19:39.989Z",
    "milestone": "v1.0"
  },
  {
    "id": 36,
    "kind": "fixme",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt",
    "line": 170,
    "description": "02-11 Mac run (2026-12-06): on an expanded window the alert banner in the narrow list pane put its actions beside the body, squeezing the text into a ~90 px column that broke words mid-word. Root cause: stacking keyed on the window size class (compact), not the banner's own width. Fixed: BoxWithConstraints stacks below 600 dp; SyncBannerUiTest.narrowPaneStacksActionsOnExpandedWindow (RED first). Close after CI green and a look on the Mac and the Fold cover screen.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T07:50:59.218Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 37,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt",
    "line": 75,
    "description": "WINDOWS #35 follow-up: new AlertKind.TOOL_MISSING banner ships copy given by the coordinating session ('Plaud changed its tools' / 'Sync is paused so nothing is miscounted. Recordings already here are safe. An app update is needed.') that is not yet in the operator-approved UI-SPEC Copywriting Contract. Operator approves or replaces it (parked in morning.md).",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T09:03:42.061Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 38,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/02-11-PLAN.md",
    "line": 1,
    "description": "02-11 Mac run BLOCKED by #35 (2026-12-06): Plaud reshaped its MCP server. Live tools/list now offers only get_current_user, get_file, get_note, get_transcript, list_files; the granted scope is identical to phase 1. list_recordings, get_recording and list_folder are gone, so the app cannot import from Plaud. Remap decided and planned (2026-12-06): gap plans 02-21..02-24 (list_files paging, get_file presigned_url download, folders local-only, final five-tool enum). The block is now mechanical, not prose: 02-11, 02-12, 02-16 and 02-18 list 02-24 in depends_on and sit at waves 5, 6 and 9, after the remap waves 1-4 (02-21..02-24), and 02-24 is done only when the phase PR's CI is green on a head with the remap commits. Closes on the 02-11 operator run with a live sync OK.",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-06T09:16:16.725Z",
    "resolved_at": "2026-12-06T19:19:40.104Z",
    "milestone": "v1.0"
  },
  {
    "id": 39,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt",
    "line": 40,
    "description": "#35 diagnostics: the D-14 PlaudTool enum gained LIST_FILES and GET_FILE (read tools, used only by the once-per-process reshaped-server probe that logs reply shapes). readOnlyEnum now also asserts every enum name is get_/list_. Mapping them into real sync is a separate, explicit C-06/D-14 decision, not done here.",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-06T09:16:16.845Z",
    "resolved_at": "2026-12-06T11:36:32.456Z",
    "milestone": "v1.0"
  },
  {
    "id": 40,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt",
    "line": 160,
    "description": "D-23 deviation (gap closure 02-21, 2026-12-06): Plaud's reshaped MCP server has no folder tool (list_folder gone, WINDOWS #35), so the Plaud folder mirror is retired: sync writes no folder row and no recording folderId. Folders are local-only (USER); existing PLAUD rows are kept (no delete) and stay non-renamable. Recorded as a dated amendment under D-23 in 02-CONTEXT.md and in C-07. Close when 02-21 is merged green in CI; re-open only if Plaud offers a folder tool again (a new decision).",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T10:06:31.204Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 41,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt",
    "line": 70,
    "description": "Plaud duration unit unknown (gap closure 02-22/02-23, 2026-12-06): list_files/get_file give duration:int with no documented unit (ms or s). VaultVerify accepts a measured duration matching either unit (D-13 amendment) and list-time recording.durationMs stays null, so a Plaud row shows no duration until it is Safe (then the measured duration shows, D-10). Exit: the 02-11/02-12 operator runs capture FACT PLAUD duration_unit (and the page1 span_is_s/span_is_ms counts); then one RED-first quick task pins the unit (list duration stored, verify on one unit) and closes this window.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T10:06:31.322Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 42,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt",
    "line": 129,
    "description": "Interrupted download resumes late (Mac run 57ee2ac, 2026-12-06). Quitting mid-download leaves the job RUNNING with a lease of up to 5 min (LEASE_MS, renewed every 60 s); JobDao.due/claim only take a RUNNING row once leaseUntilMs < now. On relaunch the APP_OPEN wake (wake.start lost=0) cannot claim it, and the next automatic wake on the Mac is the 30-min timer (Main.kt SYNC_INTERVAL), so the resume waits for the lease to lapse plus another wake. Evidence (value-free log, same stderr stream so order is emission order): in the relaunched process, FACT O-5 range_status: 206 and job DONE follow the SECOND sync, not the first. This is NOT a log-flush defect: AppLog.sink is one autoflush System.err PrintStream for sync and job lines alike. No data loss (206 resume, row Safe). Fix options: (1) runner arms a one-shot wake at the earliest unexpired lease (general, safe with any number of runners); (2) APP_OPEN releases leases held by a previous process owner (needs the single-instance guarantee). Exit: chosen fix with a RED JobRunner test (quit mid-run, relaunch, job claimed within lease+epsilon without a manual wake).",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T13:46:24.585Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 43,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt",
    "line": 93,
    "description": "A browser-based step is silent while it waits (Mac run 57ee2ac, 2026-12-06). Import from Drive opens the Google Picker in the DEFAULT browser (Safari here), on the main desktop Space when Markora is full screen. Markora shows nothing in-app, so the operator saw 'nothing happened' and clicked again. The click works: a 127.0.0.1 loopback listener waits for the pick, and no settings.drive line is logged until it returns. The same gap exists for Connect Plaud and Connect Google Drive sign-in (no pending state in SettingsController / SettingsScreen). Fix (after the Mac run, RED-first): while a pick or sign-in is pending, the Drive/Plaud row shows 'Finish choosing in your browser…' with Cancel, which closes the loopback listener. A second click while pending reuses the pending flow and starts no new listener. Log drive.auth pick=PENDING / plaud.auth connect=PENDING when the browser opens (value-free). Copy goes through the UI-SPEC copy approval like #37. Folded in 2026-12-07 (Mac run ab5c35f): a pick or sign-in is per-process by design (PKCE verifier and state are memory-only, LoopbackDriveAuth), so if the waiting process ends (quit, close-and-reopen from the Dock) the pick is lost and the browser is left on a dead 127.0.0.1 callback. Do not persist the verifier to survive this. The pending row (process-scoped) disappears with the process, so a relaunch shows the normal Import/Connect action and a retry starts a fresh pick; the in-app copy should say that closing Markora cancels a pending pick. Exit: SettingsUi tests for the pending row, Cancel and the double-click, plus one Mac-run observation.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T18:40:10.724Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 44,
    "kind": "deviation",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/02-11-SUMMARY.md",
    "line": 1,
    "description": "02-11 executed with eight plan deviations, all recorded in 02-11-SUMMARY.md: fixture lengths checked against ffprobe (alac/s16/f32 are 2.000 s); SingleInstance answers an in-process second acquire from a set (POSIX locks are per process); AdaptiveShell gains openSettings: Flow<Unit> (shared file outside files_modified); no AppGraph.close (quit cancels the app scope); loopback binds 127.0.0.1 explicitly; LoopbackAuthBrowser.open times out after PENDING_TTL_MS; template tray images enabled up front; operator log at ~/Markora-private/phase2/markora-mac-run.log rather than $TMPDIR. Plus SC-1 capture scoped to the remap builds (log line 210 on) and the tray light render UNOBSERVED.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T19:17:50.664Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 45,
    "kind": "deviation",
    "phase": "02",
    "file": "desktopApp/build.gradle.kts",
    "line": 1,
    "description": "Mac packaging risk (02-11, 2026-12-07): the distributable is built with Homebrew openjdk@21 and -Pcompose.desktop.packaging.checkJdkVendor=false (no Temurin installed). otool -L shows the bundled jlink runtime linking /opt/homebrew dylibs (giflib, jpeg-turbo, libpng, harfbuzz, freetype, little-cms2), so the .app runs only on a Mac with those formulae and a brew major bump can break it. CI's packaged step uses Temurin. Exit: package releases with Temurin (operator installs it) or bundle the dylibs; re-run the packaged decode check.",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T19:17:50.780Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 46,
    "kind": "deviation",
    "phase": "02",
    "file": ".planning/phases/02-vault-and-import/evidence/raw/sc1-mac.md",
    "line": 1,
    "description": "Tray icon light-menu-bar render UNOBSERVED (02-11 Mac run, 2026-12-07): the plan's 'TRAY visible light+dark (ATTESTED)' could not be attested. Dark is observed. With appearance set to Light the menu bar stayed dark because the wallpaper is black, so the light render was never seen. The icon is a template image (apple.awt.enableTemplateImages, VERIFIED in this JDK), which macOS tints for either bar. Exit: observe it once with a light wallpaper or light menu bar (02-18 README lists it as UNOBSERVED until then).",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-06T19:17:50.895Z",
    "resolved_at": null,
    "milestone": "v1.0"
  }
]
````
