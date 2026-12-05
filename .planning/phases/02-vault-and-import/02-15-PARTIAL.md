---
phase: 02-vault-and-import
plan: 15
status: partial — awaiting operator (Task 3, checkpoint:human-action)
tasks_done: 2 of 3
plan_head_before: d61915945b050796de1ec0bbe8867adf251122e6
resume_signal: "spike done"
---

# 02-15 PARTIAL: Drive seam, Mac sign-in, Settings row and spike runner built; the Google account work is the operator's

This is not the plan SUMMARY. `02-15-SUMMARY.md` is written only after the operator's spike run, once the Task 3 evidence gate exits 0.

## Done

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `1779440` | `drive/DriveAuth.kt` (CM: `DriveAuth`, `DriveAuthState`, `DRIVE_FILE_SCOPE`, `DriveAuthError`, plus a default `restore()`). `drive/LoopbackDriveAuth.kt` (JC: PKCE S256 with a fresh 32-byte state per sign-in, drive.file re-checked on every token reply, single-flight refresh persisted before use, `invalid_grant` → NeedsReconnect with the entry kept, revoke then remove on disconnect, Picker through `trigger_onepick`). `drive/DriveClient.kt` (JC, GOOGLE_DRIVE: list/meta/media GETs plus the one folder create; ids checked against `[A-Za-z0-9_-]+`; `DriveFile.toString` masked). `FakeDrive` and FakeNet routing for the two Google hosts. |
| 2 (RED) | `cb087fd` | SyncBannerUiTest +3 cases (and two more `contract` rows, so `everyOutcomeHasOneBanner` covers all 11 kinds). SettingsUiTest +5 Drive / Mac-note cases. ConfirmDialogFocusTest census +1 (Disconnect Google Drive). Proof of RED: `:shared:compileTestKotlinJvm` failed with unresolved `DriveRowState` / `DRIVE_ROW_TAG` / `driveRowState`. |
| 2 (GREEN) | `56b9765` | `PlatformServices.driveAuth` / `isMac`. `AppGraph.driveClient` and `HealthTrackingSecretStore` → `secretsUnavailable`. `KEYCHAIN_LOCKED` / `DRIVE_ACCESS_REMOVED` with their UI-SPEC banners, and the "Reconnect Google Drive" banner act. Settings Drive row and the Disconnect Google Drive confirm. `generateDriveBuildConfig` and `driveSpike` in `desktopApp/build.gradle.kts`. DesktopPlatform: `isMac = true`, and `LoopbackDriveAuth` when a client id is baked in (otherwise NotConfigured). `HttpClients.create()`. `DriveSpike.kt`. |

Gates, re-run in this session (each command run as written; results read from the JUnit XML):
- **Task 1 `<verify>` as written:** exit 0.
  - LoopbackDriveAuthTest 9/9: connectPkce, wrongStateRejected, scopeMissing, refreshSingleFlight, invalidGrant, pickParams, disconnectRevokes, restoreReadsGrant, noTokenInLogs.
  - DriveClientTest 8/8: findOrCreateFolder, listChildrenPaged, idValidated, metaFields, downloadStreamsAndMd5, bearerOnlyToGoogle, onlyAllowedMethods, noNamesInLogs.
  - TracerE2ETest 3/3.
  - Tracer gate: the gate was run again end to end after the commit and passed. Mutation proof: with the refresh `Mutex` removed from `bearer()`, `refreshSingleFlight` failed (1 of 9). Restored from a byte copy.
- **Task 2 `<verify>` as written** (`scratchpad/task2-gate.sh`): exit 0. After a forced `--rerun` of both suites:
  - `:shared:jvmTest` 300 tests, 0 failures, 0 skipped.
  - `:desktopApp:jvmTest` 65 tests, 0 failures, 0 skipped. This includes `DesktopPlatformTest.driveWiring` (new).
  - The four banner cases and the five Settings cases are present. No `DriveBuildConfig` is tracked. There is no broad Drive scope string.
- **`scripts/gw check :androidApp:assembleDebug`:** exit 0.
  - The APK was rebuilt.
  - `testDebugUnitTest`: 33 tests, 0 failures, 0 skipped.
  - appNameScan clean; licenceHeaderScan clean.
  - no-delete: ok (4 allowed hits, 0 pending).
- **Python self-tests:** all 6 exit 0 (ignore rules, licence header, no-delete, privacy scan, sdk spike, evidence tools).
- **`bash scripts/privacy-scan.sh`:** hits=0.
- **The generated config on this Mac:** `DriveBuildConfig.kt` exists with both values empty (counted with `grep -c 'CLIENT_ID = ""'`; no value was printed). `git check-ignore` says it is ignored.
- **`scripts/gw :desktopApp:driveSpike </dev/null`** with no client id: the configuration cache was reused, `standardInput = System.in` works, and the task printed "No Drive client in this build…" and exited 2. No browser or network.
- **Not yet:** CI on a head containing this plan (`done_requires_ci_gate: true`; hub file `desktopApp/build.gradle.kts`). **Pending CI.** The orchestrator pushes.

## Deviations so far (for the SUMMARY)

1. **[Rule 1, as instructed] Spike output path.** The plan writes `$TMPDIR/markora-drive-spike.txt`. The operator's Terminal and the agent shell have different TMPDIRs (02-11 PARTIAL deviation 8, 02-16 deviation 1).
   - The runner writes `~/<APP_NAME>-private/phase2/drive-spike.txt` instead. With APP_NAME=Markora that is `~/Markora-private/phase2/drive-spike.txt`, outside the repo, in C-01's private directory.
   - The directory name comes from `AppConfig.APP_NAME`, because the app-name scan rejects the literal in `desktopApp/`.
   - The operator steps and the capture command below use the same path.
2. **[Rule 3] Files outside `files_modified`:**
   - `LibraryScreen.kt`: `LibraryActions.onReconnectDrive` plus a `forAlert` branch. The `when` over `AlertAction` is exhaustive, so this is needed.
   - `AdaptiveShell.kt`: wires `settings::reconnectDrive` to the banner act.
   - `ConfirmDialogFocusTest.kt`: its census counts every `ConfirmDialog(` call, so the Drive confirm must join it.
   - `DesktopPlatformTest.kt`: +`driveWiring`.
   - `net/HttpClients.kt`: +`create()`. Without it, DesktopPlatform would build its `DriveAuth` before the graph and would have to depend on the OkHttp engine, which C-02 forbids for hosts. `create()` keeps the engine inside `:shared`, like `AppGraph.create`.
3. **[Rule 2] `DriveAuth.restore()`.** This is an additive member with a no-op default on the C-14 interface. It reads only whether `DRIVE_GRANT` exists (no network), so after a restart the Drive row reads Connected, or Keychain locked, instead of "not connected". `SettingsController` calls it at init.
4. **`DriveClient.findOrCreateAppFolder`.** A one-line convenience over `findAppFolder ?: createAppFolder`, used by the spike and later by 02-17. The only write is still the folder create.
5. **`isMac` now comes from `PlatformServices`, not `os.name`** (the plan's C-02 shape). The JVM test platform on a Mac dev host now reads non-Mac. No existing test depended on that, and CI on Linux was already non-Mac.
6. **The spike removes only its own `DRIVE_GRANT`** (Keychain service `com.markxailabs.markora.spike`) and does not revoke it. The plan says "removed at exit". A revoke would also revoke any app grant made with the same OAuth client. Downloaded bytes are hashed and discarded, never written. Any failure exits 1 and writes no result file.
7. **Spike step (b) opens the Picker with no MIME filter**, so folders are pickable. Steps (a) and (c) follow the plan.
8. **The generated config accepts only `[A-Za-z0-9._-]`.** Anything else fails the build without echoing the value. `outputs.cacheIf { false }` keeps the secret out of any build cache. `DesktopPlatform` takes `driveClientId` / `driveClientSecret` as constructor parameters (defaults from `DriveBuildConfig`) so tests can exercise both branches.
9. **The Drive row sits in the existing "Accounts" card, under Plaud and Sync details.** UI-SPEC numbers Google Drive as its own section 2. This is the same pattern as the Plaud row. Copy outside UI-SPEC: the status word "Google Drive not connected", plus the reuse of "Google Drive access removed" and "Keychain locked" as row words. These are recorded as WINDOWS entry #21 for operator approval. "Drive not configured for this build" is C-14 copy. The inbox line waits for 02-17.
10. **Extra cases beyond the plan's list:** `restoreReadsGrant`, `metaFields`, `noNamesInLogs`, `driveWiring`.

Unverified until the spike (stated, not papered over):
- Google accepting the 02-11 loopback redirect with a path (`http://127.0.0.1:<port>/callback`) for a Desktop-app client.
- Whether the desktop Picker (`trigger_onepick`) also needs the "Google Picker API" enabled.
- Both are on the operator steps' failure branches below.

Windows ledger entries added: #21 (Drive row copy), #22 (CI pending on a head with 02-15), #23 (Task 3 spike gate not run).

## What remains

1. The operator steps below.
2. Then the continuation (Claude):
   - replaces line 1 of `evidence/raw/drive-spike.md` (now `VERDICT: PENDING — …`) with `VERDICT: GO — D-18 spike measured`;
   - captures the result block (command below);
   - runs the Task 3 `<verify>` from `02-15-PLAN.md` as written, plus `bash scripts/privacy-scan.sh`;
   - if the result is `DRIVE-BUILD: FALLBACK`, appends O-1 (the "inbox folder" wording question) to the operator's parked list with the evidence path. 02-17 builds the fallback anyway; nothing waits on the answer.
3. Then the continuation writes `02-15-SUMMARY.md`. It must record:
   - the four result lines;
   - the DRIVE-BUILD outcome 02-17 builds;
   - the deviations above, and the CI run id once green.
4. Then it updates STATE and ROADMAP and marks windows #23 fixed. Do NOT mark SYNC-04 complete while 02-17 (which also lists it) is open.
5. CI green on a head containing this plan.

## Operator steps (exact; about 30 minutes)

Nothing in these steps is ever pasted into chat: no client id, client secret, token, file id or file name.

**A. Google Cloud Console** (https://console.cloud.google.com, with your own Google account):

1. Create one project (any name), and select it.
2. APIs & Services → Library → "Google Drive API" → **Enable**.
3. Google Auth Platform (also listed as "OAuth consent screen"):
   - User type **External**.
   - App name: any, e.g. Markora. Support and developer e-mail: yours.
   - Data access / Scopes: add **only** `.../auth/drive.file` ("See, edit, create and delete only the specific Google Drive files you use with this app"). Add no other Drive scope.
   - Audience / Publishing status: **Publish app → In production**. "Testing" gives refresh tokens that expire after 7 days (D-19).
4. Clients (Credentials) → Create client → Application type **Desktop app** → Create. Keep the dialog open for the next step.
5. Open `~/.gradle/gradle.properties` in a text editor (`open -e ~/.gradle/gradle.properties`; create the file if it is missing). Add two lines with the values from that dialog, then save:
   ```
   markora.drive.clientId=<the client ID>
   markora.drive.clientSecret=<the client secret>
   ```
   This file is outside the repo. Never put these values in the repo or in chat.
6. For 02-17, create a second client: Clients → Create client → **Android**, package name `com.markxailabs.markora`, SHA-1 of the debug key. Get the SHA-1 from Terminal:
   ```bash
   /opt/homebrew/opt/openjdk@21/bin/keytool -list -v -alias androiddebugkey -keystore ~/.android/debug.keystore -storepass android | grep SHA1
   ```
   (The SHA-1 is a public fingerprint, not a secret.)

**B. The spike** (Terminal, from the repo root):

```bash
cd ~/Projects/holo
scripts/gw :desktopApp:driveSpike
```

1. **(a)** The browser opens Google sign-in.
   - Sign in and allow access. If Google shows "Google hasn't verified this app", choose Advanced → Go to the app. It is your own client.
   - Back in drive.google.com, open My Drive → the folder **"Markora Inbox"** the tool just created.
   - Upload ONE audio file into it, wait for the upload to finish, then press Enter in Terminal.
2. **(b)** This step only runs if the tool asks for it.
   - In drive.google.com, make or choose a folder that already holds an audio file you uploaded there.
   - When the Picker opens, pick THAT FOLDER.
   - When asked, upload ONE more audio file into that same folder, wait for the upload to finish, and press Enter.
3. **(c)** When the Picker opens, pick ONE audio file.
4. The tool prints four lines and writes them to `~/Markora-private/phase2/drive-spike.txt`.
5. Reply **"spike done"**. If it stopped instead, reply with the one-line reason it printed, e.g. `Spike stopped: state-mismatch`.

If it fails:
- **Google shows a redirect_uri error page:** the loopback path (`/callback`) was refused. Reply with the error title only.
- **The Picker page shows an API error:** APIs & Services → Library → "Google Picker API" → Enable, then run `scripts/gw :desktopApp:driveSpike` again.

## Claude's capture commands (after "spike done")

```bash
E=.planning/phases/02-vault-and-import/evidence/raw/drive-spike.md
# line 1 PENDING → GO (only line 1 changes)
sed -i '' '1s/.*/VERDICT: GO — D-18 spike measured/' "$E"
tools/evidence.sh "$E" "D-18 spike result" -- cat "$HOME/Markora-private/phase2/drive-spike.txt"
```

Then run the Task 3 `<verify>` from `02-15-PLAN.md` as written (it greps `^SPIKE-D18 a|b|c:` and exactly one `^DRIVE-BUILD:` line, then runs the privacy scan).
