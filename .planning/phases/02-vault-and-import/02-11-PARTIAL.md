---
phase: 02-vault-and-import
plan: 11
status: partial — awaiting operator (Task 3, checkpoint:human-action)
tasks_done: 2 of 3 (Task 3 Claude-side prep done)
plan_head_before: 5313eb7f3e8fe1f8219bae8132e84f76931e02a5
resume_signal: "mac-run done"
---

# 02-11 PARTIAL — Mac host built; the real-account run is the operator's

This is not the plan SUMMARY. `02-11-SUMMARY.md` is written only after the operator run and the Task 3 evidence gate exits 0.

## Done

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `8095c01` | KeychainSecretStore (JNA → Security.framework), LoopbackAuthBrowser (JDK HttpServer on 127.0.0.1), DesktopDecodeCheck, DesktopPlatform + MacAlertNotifier, Main.kt on one AppGraph (stderr sink, `FACT WINDOW mac`), DesktopPlayer ext list = `AudioSniffer.STORED_EXTS + "opus"` |
| 2 (RED) | `af9b28d` | MacChromeTest (5 cases incl. a child-JVM lock probe), DropImportTest trimmed to 2, `kotlinx-coroutines-test` in desktop jvmTest |
| 2 (GREEN) | `3d791e5` | MacChrome.kt (trayMenu, SingleInstance, importSourcesFor, syncTicker), Main.kt (tray, hide on close, File menu ⌘O/⌘R, drop overlay, 30-min timer, lock first), DropImport.kt reduced to `pathFromDropUri`, `legacy-drop-import` allowlist row removed, AdaptiveShell `openSettings` flow + UI test |
| 3 (prep) | this commit | Distributable built; PENDING line 1 in `evidence/raw/sc1-mac.md` and `evidence/raw/sc5-secrets-mac.md` |

Gates, re-run in this session:
- Task 1 `<verify>` verbatim: TASK1-VERIFY-PASS (Loopback 10/10, Keychain 4/4, DesktopPlatform 4/4, 0 skipped, REQUIRE_MACOS_AUDIO=1).
- Task 2 `<verify>` verbatim: TASK2-VERIFY-PASS (MacChrome 5/5, DropImport 2/2, whole desktop suite 0 failures 0 skips; no-delete: ok, 6 allowed hits, 0 pending).
- `scripts/gw check :androidApp:assembleDebug`: exit 0; 318 tests across shared + desktop + android, 0 failures, 0 skipped. `:shared:jvmTest --rerun :desktopApp:jvmTest --rerun`: exit 0.
- New shell test proven both ways: fails with the `openSettings` collector removed, passes with it.
- Not yet: CI on a head containing this plan (`done_requires_ci_gate: true`, hub file `desktopApp/build.gradle.kts`). The orchestrator pushes.

## Deviations so far (for the SUMMARY)

1. **[Rule 1] Test premise: fixture lengths.** The plan says every positive fixture decodes to 5000 ± 150 ms. `alac.m4a`, `s16.wav` and `f32.wav` are 2.000 s (ffprobe; C-15's 100 KB cap). DesktopPlatformTest checks each fixture against its ffprobe length. The source was right. An AudioFile type-hint change tried along the way made random bytes "play" as MP3, so it was reverted.
2. **[Rule 1] SingleInstance lock dropped by an in-process second acquire.** Found by the child-JVM probe before GREEN was committed. POSIX record locks belong to the process: closing any channel on the file drops all of them. A second acquire in the same JVM is now answered from an in-process set, and the file is never reopened.
3. **[Rule 3] Opening Settings from the tray.** AdaptiveShell had no way for the host to navigate. It gains `openSettings: Flow<Unit> = emptyFlow()` (a shared file outside `files_modified`; the default changes nothing for Android). AdaptiveShellUiTest.openSettingsRequestShowsSettings covers it.
4. **[Rule 3] No `AppGraph.close()`.** It does not exist. Quit cancels the app scope (timer, sync, jobs), then exits. A partial download resumes on the next launch (D-07).
5. **127.0.0.1 is explicit.** The listener binds `InetAddress.getByAddress(127.0.0.1)`, not `getLoopbackAddress()`, which can return `::1`. The redirect says 127.0.0.1.
6. **`open()` times out after `PENDING_TTL_MS`** with an IOException. Without the timeout, a closed browser tab would leave `connectPlaud` active forever, and every later Reconnect tap would be ignored.
7. **Template tray icon set up front.** `apple.awt.enableTemplateImages` is set before AWT loads. It is VERIFIED in this JDK: `javap` of `sun.lwawt.macosx.CTrayIcon` reads `apple.awt.enableTemplateImages` into `useTemplateImages`. This follows UI-SPEC "monochrome template icon"; the plan marked it UNVERIFIED and made it conditional. The operator's light+dark check still decides.
8. **Operator log path.** It is `~/Markora-private/phase2/markora-mac-run.log`, not `$TMPDIR/…`. The agent's shell has a different TMPDIR from the operator's Terminal, so the capture could not find a `$TMPDIR` file. The path is outside the repo, in C-01's private directory.

## Packaging risk (stated, not papered over)

- The distributable was built with Homebrew's openjdk@21 and `-Pcompose.desktop.packaging.checkJdkVendor=false` (as in 02-05). No Temurin JDK is installed on this Mac (`/Library/Java/JavaVirtualMachines` is empty).
- `otool -L` shows the bundled jlink runtime linking `/opt/homebrew` dylibs:
  - `libsplashscreen`: giflib, jpeg-turbo, libpng
  - `libjavajpeg`: jpeg-turbo
  - `libfontmanager`: harfbuzz, freetype
  - `liblcms`: little-cms2
- All six are present on this Mac, so the app runs here. It would not run on a Mac without those Homebrew formulae, and a `brew upgrade` that bumps a major version (harfbuzz, freetype) could break it. Release-grade packaging needs Temurin. Installing it is an operator decision; CI's packaged step already uses Temurin.
- Signature: ad hoc (`flags=adhoc,runtime`, Identifier `com.markxailabs.markora`), the parked default. After any rebuild, the Keychain may ask "Allow" for the app's own items.
- Packaged runtime checks (read-only, not captured as evidence yet):
  - `release` lists `jdk.httpserver`.
  - The launcher contains `jpackage.app-path`, so the Keychain service is `com.markxailabs.markora`.
  - `--audio-check fixtures/audio/aac.m4a` gives `ok=true`.

## What remains

1. The operator steps below.
2. Then Claude:
   - captures the four evidence blocks (commands below);
   - writes `TRAY visible light+dark (ATTESTED)` into `raw/sc1-mac.md` from the operator's answer;
   - runs the Task 3 `<verify>` gate verbatim and `scripts/privacy-scan.sh`;
   - writes `02-11-SUMMARY.md`, updates STATE/ROADMAP/REQUIREMENTS, and records the windows-ledger entries for the deviations above.
3. CI green on a head containing this plan.

## Operator steps (exact)

From the repo root in Terminal (`cd ~/Projects/holo`):

```bash
mkdir -p ~/Markora-private/phase2
"desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora" 2> ~/Markora-private/phase2/markora-mac-run.log
```

1. Accept consent. Go to Settings → Connect Plaud, sign in in the browser, then come back to the app. Wait for the first sync to finish. Let at least one recording reach "Safe".
2. While the longest recording shows "Downloading", quit with tray → "Quit Markora". Relaunch the same way, but append to the log: `… 2>> ~/Markora-private/phase2/markora-mac-run.log`. The download should resume with a Range request.
3. Play one Safe recording at 1.5×.
4. Close the window. The tray icon should stay. Check that it is visible with a light menu bar AND with a dark one (System Settings → Appearance → Light / Dark). Wait one 30-minute timer interval, or use tray → "Sync Now". Then use tray → "Quit Markora".
5. Optional (T-14): while the app runs, run the same launch command in a second Terminal tab. It should print `markora SECOND_INSTANCE` and exit.
6. Reply **"mac-run done"**, and say whether the tray icon was visible in light and in dark. If anything failed, describe it instead. Never paste a token, e-mail or recording title.

## Claude's capture commands (after "mac-run done"; never `security … -w`/`-g`)

```bash
E=.planning/phases/02-vault-and-import/evidence/raw
LOG="$HOME/Markora-private/phase2/markora-mac-run.log"
tools/evidence.sh "$E/sc1-mac.md" "SC-1 FACT lines Mac" -- grep -E "^FACT " "$LOG"
tools/evidence.sh "$E/sc5-secrets-mac.md" "SC-5 secret shapes Mac" -- tools/secret-shape-count.sh log="$LOG" app="$HOME/Library/Application Support/com.markxailabs.markora"
tools/evidence.sh "$E/sc5-secrets-mac.md" "SC-5 keychain item Mac" -- bash -c 'security find-generic-password -s com.markxailabs.markora -a PLAUD_GRANT >/dev/null 2>&1'
tools/evidence.sh "$E/packaged-mac.md" "LOOPBACK packaged runtime has jdk.httpserver" -- grep -o -w jdk.httpserver "desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/release"
```

Then run the Task 3 `<verify>` from `02-11-PLAN.md` verbatim.
