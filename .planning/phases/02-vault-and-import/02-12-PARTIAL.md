---
phase: 02-vault-and-import
plan: 12
status: partial — awaiting operator (Task 3, checkpoint:human-action)
tasks_done: 2 of 3 (Task 3 Claude-side prep done)
plan_head_before: 62845f549b020340c0166593362e444732e8c6f8
resume_signals: ["fold connected", "fold-run done"]
---

# 02-12 PARTIAL — Android host built; the Fold run is the operator's

This is not the plan SUMMARY. `02-12-SUMMARY.md` is written only after the Fold run and the Task 3 evidence gate exits 0. No phone was attached to this Mac in this session (`adb devices` listed none). Nothing here ran on a device.

## Done

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `0ab1002` | MainApplication (one lazy AppGraph, `markora` log sink, activity tracker), AndroidPlatform, KeystoreSecretStore, CustomTabsAuthBrowser, AndroidAlertNotifier, MainActivity on AdaptiveShell + redirect handling + `FACT WINDOW cover\|inner`, manifest, ManifestContractTest (4 cases) |
| 2 (RED) | `5a9533f` | BackupRulesTest (3), ManifestContractTest backupOff + notificationsPermission, KeystoreSecretStoreTest (device, 6 cases), WakeScheduleTest (device) |
| fix | `47a96f2` | Application class renamed MainApplication (`:appNameScan`) |
| 2 (GREEN) | `c694dca` | `data_extraction_rules.xml`, `dataExtractionRules` + `hasFragileUserData`, WakeWorker + schedule in MainApplication |
| fix | `665a0d0` | rules file declared as a `testDebugUnitTest` input |
| fix | `877dc12` | MainActivity back to singleTop; a redirect copy returns to the first one with CLEAR_TOP |
| 3 (prep) | `24999af` | APKs built; PENDING line 1 in `raw/sc1-fold.md`, `raw/sc5-secrets-fold.md`, `raw/sc4-render.md` |

Gates, re-run in this session:
- Task 1 `<verify>` verbatim on HEAD: TASK1-VERIFY-PASS.
- Task 2 `<verify>` verbatim on HEAD: TASK2-VERIFY-PASS.
- `scripts/gw check :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest`: exit 0, after the last code commit. Android unit tests: 31, 0 failures, 0 skipped (ManifestContractTest 6, BackupRulesTest 3, ImportCopierTest 14, PlayerStateMappingTest 7, HostApiTest 1). Shared `jvmTest` (232) and desktop `jvmTest` (64): 0 failures, 0 skipped. Gradle reported them up to date because their inputs did not change in this plan. App-name, no-delete (6 allowed, 0 pending) and licence-header scans clean. Lint: warnings only, none in a gate.
- Gate proofs (both directions):
  - ManifestContractTest: removing `density`, adding `android:process` to the player service, dropping the application name and the BROWSABLE category fails all 4 cases. Restored: 0 failures.
  - BackupRulesTest: dropping `device_sharedpref` from `<device-transfer>` and adding an `<include>` first replayed a cached pass. Fixed in `665a0d0`. Now the same edit fails 2 cases (noInclude, everyDomainExcludedTransfer). Restored: 0 failures.
  - Task 2 RED, before GREEN: 4 unit failures (backupOff, and the 3 BackupRulesTest cases because the file was absent). The device APK failed to compile (WakeWorker unresolved).
- Not run here: the four device suites (no device), and CI on a head containing this plan (`done_requires_ci_gate: true`; hub files `androidApp/build.gradle.kts` and `AndroidManifest.xml`). The orchestrator pushes.

## Deviations so far (for the SUMMARY)

1. **[Rule 3] Application class name.** The plan names it `MarkoraApplication`. That puts the APP_NAME literal into app source, and `:appNameScan` (part of `check`, C-02/D-17) failed on it. It is now `MainApplication` everywhere: class, manifest and ManifestContractTest. No other plan references the name.
2. **[Rule 2] Nothing opens before consent (D-26, LEGAL-01).** The plan's WakeWorker calls `graph.wake(WORKER)` unconditionally, and `MainApplication.onCreate` schedules it. A worker run before consent would have opened the DB and adopted Phase-1 imports. `doWork` and `getForegroundInfo` now touch the graph only when the consent marker exists. The redirect handler ignores a callback before consent, because no sign-in can be pending then.
3. **[Rule 2] Abandoned sign-in.** The user may leave the Custom Tab with Back, without a redirect. Without a fix, "Connect Plaud" would stay locked for the whole 10-minute `open()` timeout, because SettingsController is single-flight. MainActivity records in `onPause` whether a sign-in was waiting. In `onResume` (after any `onNewIntent`) it calls `CustomTabsAuthBrowser.abandon()`. The pending entry stays stored, so a redirect that still arrives later completes through `handleCallback`. The 10-minute timeout also stays, as on the Mac.
4. **[Rule 1] Redirect landing on a second activity copy.** The browser starts the redirect intent on top of the Custom Tab, so a singleTop activity under the tab gets a second copy.
   - Task 1 first used singleTask. That changes how ActivityScenario (PlaybackServiceTest, 02-09) and the Phase-1 share target launch the activity, and it cannot be checked without the Fold.
   - Reverted in `877dc12`. A fresh copy that is not the task root hands the query on, then starts MainActivity with `CLEAR_TOP|SINGLE_TOP` (this closes the tab) and finishes. The first copy asks for notifications (`EXTRA_AFTER_SIGN_IN`).
   - A redirect is never kept as the activity intent, so a recreation never replays it.
5. **UI-SPEC copy wins over the plan's channel names.** UI-SPEC line 348 is the copy contract and the project rule says follow UI-SPEC exactly.
   - Alert channel: "Sync alerts" (the plan said "Account and storage alerts"). Title = banner headline (`alertCopy`). Text = "Open {APP_NAME} to fix this. Your recordings are safe."
   - Worker channel: "Downloads", "Downloading {n} recordings" (the plan said "Sync").
   - `n` counts library rows in WAITING/DOWNLOADING/VERIFYING. `:androidApp` cannot see the Room types, so it cannot query the job table.
   - This notification only shows for expedited work before API 31, which this app never requests.
6. **[Rule 1] Gate soundness.** BackupRulesTest read the rules file without Gradle knowing, so a broken rules file could pass from the build cache (CI uses `org.gradle.caching=true`). The file is now a declared input (`665a0d0`).
7. **AndroidPlatform takes `activityRef`.** The signature is `AndroidPlatform(app, activityRef)`. MainApplication tracks the last created or resumed activity through lifecycle callbacks registered in `onCreate`. Tracking inside AndroidPlatform would miss an activity that resumed before the lazy graph was first built.
8. **POST_NOTIFICATIONS is declared in Task 1**, with the code that uses it. So Task 2's `notificationsPermission` case was green at RED. The other three RED failures were real.

## Known stub (02-14 owns it)

- The Phase-1 share import still runs (`ImportViewModel`, `importPending`, untouched per the plan). Its status line was in 02-20's interim content slot, which AdaptiveShell has now replaced, so a shared file's import status is no longer shown. Copies still land in `filesDir/import`, and `AppGraph` adopts them on the first wake of a process. 02-14 rewires sharing into the shared importer.

## Risks stated, not papered over

- **Not run on a device:** KeystoreSecretStore, Custom Tabs, the redirect/CLEAR_TOP path, WorkManager scheduling and the notifier. The Fold run is their first execution.
- **Signing.** `adb install -r` keeps data only if the installed app has the same signature. This Mac's `~/.android/debug.keystore` exists, and Phase 1 installed from this Mac. If install says `INSTALL_FAILED_UPDATE_INCOMPATIBLE`: STOP. Never uninstall (T-02-12-4).
- **`productionFileUntouched` assumes no Plaud grant yet.** It compares `secretstore.v1` before and after. Run the device suites before the operator connects Plaud: PlaybackServiceTest launches MainActivity, which wakes the graph, and with a grant a token refresh could rewrite that file mid-test. If the suites are re-run after connecting and this case fails, first check logcat for a `plaud.auth` refresh.
- **WakeScheduleTest asserts `ENQUEUED`.** It reads RUNNING only if a periodic pass is executing at that second.
- **`FACT WINDOW` cover vs inner** is decided by whether a hinge is reported (`windowPosture.hingeList`). Lint suggests `LocalWindowInfo.containerSize` over `Configuration.screenWidthDp`. The plan and C-01 name Configuration, so that is kept.

## What remains

1. Operator step A, then Claude round A (install + device suites).
2. Operator step B, then Claude round B (captures + gate).
3. Claude writes `02-12-SUMMARY.md` (deviations above plus anything the device finds), updates STATE/ROADMAP/REQUIREMENTS, and records windows-ledger entries.
4. CI green on a head containing this plan.

## Operator steps (exact)

**Step A.** On the Galaxy Z Fold: Settings → Developer options → USB debugging on. Connect it to the Mac with USB, unlock it, and tap **Allow** on "Allow USB debugging?". Reply **"fold connected"**. Do not open the app yet.

**Step B** (after Claude reports the device suites):
1. Phone folded (cover screen). Open the app. Accept consent if it shows.
2. Settings → Connect Plaud. Sign in in the Custom Tab. When asked, allow notifications.
3. Wait for the first sync. Let at least one recording show "Safe".
4. Play the **longest** Safe recording at 1.5×.
5. While it plays, unfold to the inner screen, then fold again.
6. **Leave it playing.** Reply **"fold-run done"** and say whether the audio kept playing through the unfold and the fold. If anything failed, describe it instead. Never paste a token, an e-mail or a recording title.

## Claude's commands

Round A (after "fold connected"). `adb` is not on PATH:

```bash
export PATH="/opt/homebrew/share/android-commandlinetools/platform-tools:$PATH"
E=.planning/phases/02-vault-and-import/evidence/raw
adb devices                                   # exactly one line ending in "device"
scripts/gw :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
adb install -r -t androidApp/build/outputs/apk/debug/androidApp-debug.apk
adb install -r -t androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk
adb shell pm list instrumentation | grep 'target=com.markxailabs.markora'   # runner present
tools/evidence.sh "$E/sc1-fold.md" "device suites" -- adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner
adb logcat -G 16M && adb logcat -c            # room for the whole operator run
```

- NEVER `connectedDebugAndroidTest`: it uninstalls the app and its vault.
- Install conflict: STOP; never uninstall.
- If `logcat -G` is refused, the operator sets Developer options → Logger buffer sizes → 16M.
- A device-suite failure is a source bug: fix it in a `fix(02-12)` commit, then re-install and re-run.
- Then return the step-B checkpoint.

Round B (after "fold-run done"). Capture the media session first, while the recording plays:

```bash
export PATH="/opt/homebrew/share/android-commandlinetools/platform-tools:$PATH"
E=.planning/phases/02-vault-and-import/evidence/raw
tools/evidence.sh "$E/sc4-render.md" "SC-4 media session playing Fold" -- bash -c 'adb shell dumpsys media_session | grep -c -E "state=(3|PLAYING)"'
tools/evidence.sh "$E/sc4-render.md" "SC-4 fold continuity Fold (ATTESTED)" -- printf 'audio continued across fold and unfold (ATTESTED)\n'   # only if the operator said so
adb logcat -d -s markora:I -v raw > "$TMPDIR/markora-fold.log"
tools/evidence.sh "$E/sc1-fold.md" "SC-1 FACT lines Fold" -- grep -E "^FACT " "$TMPDIR/markora-fold.log"
tools/evidence.sh "$E/sc4-render.md" "SC-4 window facts Fold" -- grep -E "^FACT WINDOW " "$TMPDIR/markora-fold.log"
adb exec-out run-as com.markxailabs.markora tar -cf - --exclude=files/vault/audio files databases shared_prefs no_backup > "$TMPDIR/markora-fold-data.tar"
mkdir -p "$TMPDIR/markora-fold-data" && tar -xf "$TMPDIR/markora-fold-data.tar" -C "$TMPDIR/markora-fold-data"
tools/evidence.sh "$E/sc5-secrets-fold.md" "SC-5 secret shapes Fold" -- tools/secret-shape-count.sh log="$TMPDIR/markora-fold.log" app="$TMPDIR/markora-fold-data"
tools/evidence.sh "$E/sc5-secrets-fold.md" "SC-5 keystore file Fold" -- adb shell run-as com.markxailabs.markora ls no_backup
adb shell pm list packages com.markxailabs.markora      # still installed
```

Then:
- Run the Task 3 `<verify>` from `02-12-PLAN.md` verbatim, and `bash scripts/privacy-scan.sh`.
- After the gate passes: `rm -rf "$TMPDIR/markora-fold.log" "$TMPDIR/markora-fold-data.tar" "$TMPDIR/markora-fold-data"`.
- If `FACT WINDOW cover` has widthDp ≥ 600 or `inner` has widthDp < 600, record it as a SUMMARY deviation for 02-13 to retune the breakpoint.
- `tar` may print "No such file" for a directory the app has not created yet. That is expected; the extracted tree is what gets counted.
