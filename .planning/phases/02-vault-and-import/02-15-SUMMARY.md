---
phase: 02-vault-and-import
plan: 15
subsystem: drive
status: complete
tags: [drive, oauth, pkce, drive-file, picker, settings, alerts, spike, d-18, d-19, sync-04]
requires:
  - 02-11 (loopback redirect + Keychain SecretStore on the Mac)
  - 02-13 (Settings rows, AlertKind / banner contract)
provides:
  - drive/DriveAuth (DriveAuthState, DRIVE_FILE_SCOPE, DriveAuthError, pick, restore)
  - drive/LoopbackDriveAuth (PKCE S256, per-sign-in state, drive.file re-check per token reply, single-flight refresh, invalid_grant → NeedsReconnect, revoke-then-remove disconnect, Picker via trigger_onepick)
  - drive/DriveClient (GET-only list/meta/media + the one app-folder create; id regex; masked DriveFile.toString)
  - PlatformServices.driveAuth / isMac; AppGraph.driveClient / secretsUnavailable
  - AlertKind.KEYCHAIN_LOCKED / DRIVE_ACCESS_REMOVED and their banners; "Reconnect Google Drive" act
  - Settings Drive row + Disconnect Google Drive confirm + Mac background note
  - Gradle generateDriveBuildConfig (build-only, uncached) and :desktopApp:driveSpike
  - D-18 spike result on disk: DRIVE-BUILD: FALLBACK (02-17 builds the Picker fallback)
affects: [02-17, 02-18]
actuals:
  tokens: 74856   # chars/4 over the 28 files the three 02-15 code commits touch (299,425 bytes current content)
  tasks: 3
  commits: 3      # 02-15 code commits (1779440, cb087fd, 56b9765); see note below
plan_head_before: d61915945b050796de1ec0bbe8867adf251122e6
tech-stack:
  added: []
  patterns:
    - "OAuth client id/secret baked at build time from a Gradle property or env into an ignored, uncached generated file; values restricted to [A-Za-z0-9._-] and never echoed"
    - "Drive access is drive.file only, re-checked on every token reply; the client is GET-only plus one folder create"
    - "Operator spike tools live in jvmTest and write their result outside the repo under ~/<APP_NAME>-private/"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/drive/DriveAuth.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/LoopbackDriveAuth.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/drive/DriveClient.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeDrive.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/drive/DriveClientTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/drive/LoopbackDriveAuthTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/drive/DriveSpike.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/PlatformServices.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeNet.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt
    - desktopApp/build.gradle.kts
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt
    - .planning/phases/02-vault-and-import/evidence/raw/drive-spike.md
decisions:
  - "D-18 spike measured: DRIVE-BUILD: FALLBACK. drive.file sees neither files dropped into the app-created folder (a) nor the children of a Picker-picked folder (b); a Picker-picked file is readable (c). 02-17 builds Picker import (plus the Mac watched-folder path), not an auto-scanned inbox."
  - "D-19 NOT met: the OAuth consent screen is still in Testing (7-day refresh tokens). Open deviation, WINDOWS #30; operator item parked."
  - "Spike output goes to ~/<APP_NAME>-private/phase2/drive-spike.txt, not $TMPDIR (operator Terminal and agent shell have different TMPDIRs)."
metrics:
  started: 2026-12-05T20:09:32Z
  completed: 2026-12-05T21:46:00Z
  duration: "about 1h37m wall clock across two sessions, including the operator's Google Cloud setup and spike run"
---

# Phase 2 Plan 15: Drive seam, Mac loopback sign-in and the D-18 spike Summary

The app now has a Google Drive sign-in on the Mac. It uses PKCE, asks only for drive.file, and talks to Drive through a client that can read but never delete or move anything. The operator's live spike against a real Google account came back FALLBACK. The app cannot see files the user drops into its Drive folder. It also cannot see the files inside a folder the user picks. It can read a file the user picks one at a time in Google's Picker. So 02-17 builds "Import from Drive" through the Picker.

## D-18 spike result (Task 3)

Captured with `tools/evidence.sh` into `.planning/phases/02-vault-and-import/evidence/raw/drive-spike.md` (line 1 `VERDICT: GO — D-18 spike measured`). The four lines were re-read from `~/Markora-private/phase2/drive-spike.txt` (94 bytes) before capture:

```text
SPIKE-D18 a: NOT-VISIBLE
SPIKE-D18 b: NOT-VISIBLE
SPIKE-D18 c: READABLE
DRIVE-BUILD: FALLBACK
```

- **What 02-17 builds:** the FALLBACK variant (C-14). That means Picker-based import, with no auto-scanned Drive inbox folder. WINDOWS #25 (02-17 Task 2 waiting on this result) is now unblocked. It stays open for 02-17 to close.
- **O-1** (the "inbox folder" wording question) is already parked in the operator's morning list. This plan does not settle it, and nothing waits on it.
- The two things the PARTIAL listed as unverified until the spike are now settled. Google accepted the loopback redirect with the `/callback` path for a Desktop-app client, and the Picker worked. The run ended `BUILD SUCCESSFUL` and wrote the result file. The runner writes that file only after every step succeeds (PARTIAL deviation 6).

## Tasks

| Task | Type | Commit | What |
|---|---|---|---|
| 1 | tracer | `1779440` | `DriveAuth` seam (C-14), `LoopbackDriveAuth` (PKCE S256, state per sign-in, drive.file re-check, single-flight refresh, invalid_grant → NeedsReconnect, revoke then remove, Picker), GET-only `DriveClient`, `FakeDrive` and FakeNet Google routing |
| 2 | RED | `cb087fd` | SyncBannerUiTest +3 (and 2 contract rows, so all 11 kinds are covered), SettingsUiTest +5 Drive / Mac-note cases, ConfirmDialogFocusTest census +1. RED proof: `:shared:compileTestKotlinJvm` failed on unresolved `DriveRowState` / `DRIVE_ROW_TAG` / `driveRowState` |
| 2 | GREEN | `56b9765` | `PlatformServices.driveAuth` / `isMac`, `AppGraph.driveClient` and `secretsUnavailable`, KEYCHAIN_LOCKED / DRIVE_ACCESS_REMOVED banners, Settings Drive row + Disconnect confirm, `generateDriveBuildConfig`, `driveSpike`, `DesktopPlatform` Drive wiring, `HttpClients.create()`, `DriveSpike.kt` |
| 3 | checkpoint:human-action | (this SUMMARY commit) | Operator: Google Cloud project, Drive API, consent screen (Testing, see deviation 11), Desktop + Android clients, spike run. Claude: verdict line, evidence capture, gate |

The PARTIAL's own commit is `eaa035c`. `02-15-PARTIAL.md` stays in place, unchanged, as the history of the checkpoint.

## Verification (re-run in this session, 2026-12-05, HEAD 18096e3)

| Gate | Command | Result |
|---|---|---|
| Task 1 `<verify>` as written | extracted verbatim from 02-15-PLAN.md line 125 | exit 0. DriveClientTest 8/0/0, LoopbackDriveAuthTest 9/0/0 (JUnit XML) |
| Task 2 `<verify>` as written | extracted verbatim from line 162 (`scripts/gw :shared:jvmTest :desktopApp:jvmTest` + case greps) | exit 0. `:shared` 320 tests / 0 failures / 0 skipped, `:desktopApp` 65 / 0 / 0. Gradle had up-to-date results for the current sources and did not rerun the suites |
| Task 3 `<verify>` as written | line 186 | exit 0. `PRIVACY-SCAN hits=0 revs=260` |
| `bash scripts/privacy-scan.sh` (separately) | | hits=0 |
| Mutation proof (Task 1, from the PARTIAL session) | refresh `Mutex` removed | `refreshSingleFlight` failed. Not re-run here |
| `scripts/gw check :androidApp:assembleDebug`, Python self-tests (from the PARTIAL session) | | exit 0. Not re-run here: Task 3 changed only the evidence file |
| CI (`done_requires_ci_gate`, hub file `desktopApp/build.gradle.kts`) | `gh run view 47568064987` | **success** on `abf240b`, which contains `56b9765` (checked with `git merge-base --is-ancestor`). WINDOWS #22 was closed against it |
| CI on the current branch head | `gh run list` | run 47572576783 on `18096e3`: in progress. The two heads before it (`8d80dea`, `26f206e`) were red for reasons outside 02-15 (see 02-VERIFICATION.md). **The phase PR is pending CI** |

## Deviations from Plan

### Open

**11. [Operator, D-19 / Task 3 step 1] The OAuth consent screen is in Testing, not "In production"**
- **Found during:** Task 3 (operator setup)
- **Issue:** The consent screen is External with only the drive.file scope, but its publishing status is still **Testing**, with the operator as test user. Publishing needs a homepage URL and a privacy-policy URL, and the project has neither yet.
- **Consequence:** refresh tokens expire after 7 days, so the T-02-15-5 mitigation is **not in place**. After 7 days the app will hit `invalid_grant` and show "Reconnect Google Drive" (NeedsReconnect). The code handles that case. The user experience is still not what D-19 requires.
- **Status:** D-19 is **not met**. Recorded as WINDOWS #30 (kind deviation, open). "Publish the OAuth app to In production" is parked for the operator in the morning list. It does not block 02-17, but D-19 cannot be claimed until it is done.

**Copy approval (PARTIAL deviation 9)** is WINDOWS #21 and is still open, waiting on the operator.

### Auto-fixed / recorded during Tasks 1-2 (from 02-15-PARTIAL.md, unchanged)

1. **[Rule 1] Spike output path.** The plan says `$TMPDIR/markora-drive-spike.txt`. The runner writes `~/<APP_NAME>-private/phase2/drive-spike.txt` instead, because the operator's Terminal and the agent shell have different TMPDIRs. The name comes from `AppConfig.APP_NAME`. Task 3's capture used this path.
2. **[Rule 3] Files outside `files_modified`:** `LibraryScreen.kt` (an exhaustive `AlertAction` `when` needed a new branch), `AdaptiveShell.kt` (banner act wiring), `ConfirmDialogFocusTest.kt` (census), `DesktopPlatformTest.kt` (+`driveWiring`), `net/HttpClients.kt` (+`create()`, which keeps the OkHttp engine inside `:shared` as C-02 requires).
3. **[Rule 2] `DriveAuth.restore()`.** An additive member with a no-op default. It reads only whether `DRIVE_GRANT` exists, so after a restart the row reads correctly.
4. **`DriveClient.findOrCreateAppFolder`.** A convenience over find ?: create. The only write is still the folder create.
5. **`isMac` now comes from `PlatformServices`, not `os.name`.** The JVM test platform on a Mac dev host now reads as non-Mac. No test depended on the old behaviour.
6. **The spike removes its own `DRIVE_GRANT` without revoking it**, because a revoke would also kill app grants made with the same client. Downloaded bytes are hashed and discarded. Any failure exits 1 and writes no result file.
7. **Spike step (b) opens the Picker with no MIME filter**, so folders can be picked.
8. **The generated config accepts only `[A-Za-z0-9._-]`** and fails the build without echoing the value. It also sets `outputs.cacheIf { false }`. `DesktopPlatform` takes the id and secret as constructor parameters, so tests can cover both branches.
9. **The Drive row sits in the existing "Accounts" card**, not in its own UI-SPEC section 2. Some row copy is outside the UI-SPEC: WINDOWS #21, open.
10. **Extra test cases:** `restoreReadsGrant`, `metaFields`, `noNamesInLogs`, `driveWiring`.

**Note on `actuals.commits`:** `git rev-list --count d6191594..HEAD` = 21. That range includes commits from 02-16, 02-17, 02-18 and phase-level docs, which landed in between on the same sequential branch. The 02-15 code commits in that range are the three listed above, plus the PARTIAL docs commit `eaa035c` and this SUMMARY commit.

## Authentication gates

Task 3 was a planned `checkpoint:human-action`. The operator did the Google Cloud setup and ran the spike in their own Terminal. Claude read no client id, secret, token, Drive file id or file name. The only checks were format checks: `~/.gradle/gradle.properties` is mode 600 and both keys are present.

## Known Stubs

None in 02-15's files. The Settings "inbox line" waits for 02-17 by design (C-14; 02-17 Task 2, WINDOWS #25).

## Threat Flags

None beyond the plan's threat model. One existing threat is weakened: **T-02-15-5 (7-day token expiry) is not mitigated** while the consent screen stays in Testing (deviation 11, WINDOWS #30).

## Requirements

SYNC-04 is **not** ticked. 02-17 also lists it and is still open.

## Self-Check: PASSED

- FOUND: drive/DriveAuth.kt, drive/LoopbackDriveAuth.kt, drive/DriveClient.kt, desktop/drive/DriveSpike.kt, evidence/raw/drive-spike.md
- FOUND (ancestors of HEAD): 1779440, cb087fd, 56b9765, eaa035c
- Task 3 gate exit 0; privacy scan hits=0; WINDOWS #23 fixed, #21 open, #30 open
