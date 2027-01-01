---
phase: 03-transcription
plan: 34
subsystem: ui
status: complete
tags: [alerts, banners, backlog, deepgram, cost, compose, settings]
requires:
  - phase: 03-transcription
    provides: "03-16: AutoTranscribe.backlog() and send(ids), prefs.putOffIds; 03-30: the filter 'Transcript failed' and the word of a row; 03-33: the shell and LocalPrefs as they stand"
provides:
  - "AlertKind KEY_REFUSED, NO_CREDIT, NO_KEY, TRANSCRIPTS_FAILED, BACKLOG, appended; AppAlert.noKey and AppAlert.backlog"
  - "The question 'Transcribe 21 recordings?' with count, hours and cost (backlogQuestion)"
  - "LibraryController.showFailed, transcribeAll, notNow, tryNow"
  - "LocalPrefs.hadKey: a Deepgram key is or was saved on this device"
  - "SettingsController: a key act waits for the controller's first look at the store"
affects: [03-21, 03-23, 03-24]
estimate:
  tokens: 85000
actuals:
  tokens: 23181
  tasks: 1
  commits: 5
plan_head_before: 454704f37fdf44ad804997a27fdc9646251f0230
tech-stack:
  added: []
  patterns:
    - "A question that spends money carries the ids it counted; the yes sends those ids and never asks the rule again"
    - "An order of coroutines is tested by holding back what a constructor starts, and letting each one begin last in turn"
key-files:
  created: []
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/app/Alerts.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryScreenUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt
key-decisions:
  - "The question about older recordings is asked only while a key is saved (D-20)"
  - "A key that is saved and not yet proved is not called refused: that needs Deepgram's own 401 or 403, as on the card"
  - "Where no length is known, the banner and the dialog say that the cost can't be estimated; the UI-SPEC had no words for it"
requirements-completed: [UI-03, STT-01]
coverage:
  - id: D1
    description: "One cause shows one banner, after the banners of Phase 2, at most two visible; Android's notification ids stay and no new notification is sent"
    requirement: "UI-03"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#orderAfterPhaseTwo"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#ordinalsUnchanged"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#noNewNotification"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt#twoAtMost"
        status: pass
    human_judgment: false
  - id: D2
    description: "Older recordings are sent by one yes that names count, hours and cost; it sends exactly the recordings it counted, once"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#aYesSendsWhatWasNamed"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryScreenUiTest.kt#askAllOnce"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#askAllInTheShell"
        status: pass
    human_judgment: false
  - id: D3
    description: "'Not now' answers for the recordings counted then, over a restart, and for no others"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#notNowAnswersForThese"
        status: pass
    human_judgment: false
  - id: D4
    description: "The failed banner counts the rows that its filter shows"
    requirement: "UI-03"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#failedCountEqualsFilter"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#failedBannerOpensItsFilter"
        status: pass
    human_judgment: false
  - id: D5
    description: "At 360 dp and text size 1.3 banners and dialog are whole, in both letters"
    requirement: "UI-03"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SyncBannerUiTest.kt#bannersAt360"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryScreenUiTest.kt#askAllAt360"
        status: pass
    human_judgment: false
  - id: D6
    description: "A refused key save stays on its row in every order in which the controller can start"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt#firstReadDoesNotHideARefusal"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt#noOrderOfTheStartHidesARefusal"
        status: pass
    human_judgment: false
  - id: D7
    description: "The new dialog opens with its safe button in focus"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt#everyConfirmDialogFocusesItsSafeButton"
        status: unknown
    human_judgment: false
duration: "not measured: one executor, with a checkpoint after the source"
completed: 2027-01-01
---

# Phase 3 Plan 34: Five banners and one question Summary

**Whatever holds or fails transcripts now shows one banner per cause, and everything older is sent by one yes that names count, hours and cost and sends exactly those recordings.**

## Commits

| Commit | What |
|---|---|
| `967f955` | test: the five banners, the question, and who answers for what |
| `8e14d2d` | test: one new case counts the rows of the list, without the filter's own chip |
| `0e46e28` | feat: the banners, the question, their acts |
| `c282eee` | test: a refused key save stays on its row in every order of the start |
| `40f7ac0` | fix: `SettingsController` waits for its first look at the store |

## What was built

- **Banners.** Key refused, no credit, no key, failed transcripts, older recordings. They stand after the banners of Phase 2. The kinds are appended, so Android's notification ids stay, and none of the five sends a notification.
- **The question.** "Transcribe all…" spends nothing: it opens the dialog. The yes sends the ids that the dialog counted. A double tap sends once.
- **"Not now"** is kept by id. A recording that becomes safe later asks again.
- **No key.** What is said depends on the switch, on whether a key was ever saved, and on what already waits. Nothing is said before the app has looked for the key once.

## Gates

All on the source of `40f7ac0`.

| Check | Exit |
|---|---|
| The plan's `<automated>` block without `--tests '*ConfirmDialogFocusTest'` and without its `ck` line; a diff against the plan shows only these two differences. `LibraryControllerTest` 21, `AdaptiveShellUiTest` 23, `LibraryScreenUiTest` 21, `SyncBannerUiTest` 18: 83 cases, 0 red, 0 skipped; `tools/privacy-files.sh` 0 hits | 0 |
| `:desktopApp:compileKotlinJvm :desktopApp:compileTestKotlinJvm :shared:compileAndroidMain :shared:compileTestKotlinJvm` | 0 |
| no-delete, schema-freeze, app-name and licence-header scans | 0 |
| Consumers of `SettingsController`, 12 classes: 188 cases, 0 red, 0 skipped | 0 |
| The 25 consumer filters of the red run: 285 cases, 0 red, 0 skipped | 0 |
| `ConfirmDialogFocusTest` | MEASUREMENT UNAVAILABLE: a CI run. It takes the focus of this Mac; here it only compiles |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: TAP output. Gradle writes JUnit XML |

Count by grep, which the focus test checks in CI: 5 calls of `ConfirmDialog(` in the main source outside its definition.

## Tests seen red

| What | Evidence |
|---|---|
| The new cases of this plan against a stand-in that compiled | 83 cases, 21 red: every new case but `ordinalsUnchanged`, and two older cases through the new rows of `contract` |
| `ordinalsUnchanged` | red with `KEY_REFUSED` put before `TOOL_MISSING` |
| Six faults planted in the finished source, in one run | 65 cases, 6 red: `aYesSendsWhatWasNamed` (sent the whole backlog), `askAllOnce` (double tap), `notNowAnswersForThese` (not kept), `tryNowOnce`, `failedCountEqualsFilter`, `failedBannerOpensItsFilter`. Restored |

The size checks `bannersAt360` and `askAllAt360` were red because the text was missing. They were never seen red for text that is cut off.

### The two cases in `SettingsControllerTest`

Command: `scripts/gw :shared:jvmTest --tests '*SettingsControllerTest'`, hidden as always. It ran just before `c282eee` was committed, on the same test file and the same source.

| Source | Result |
|---|---|
| before `40f7ac0` | exit 1, 9 cases, 2 red |
| | `firstReadDoesNotHideARefusal`: `expected:<STORAGE_LOCKED> but was:<NO_KEY>` |
| | `noOrderOfTheStartHidesARefusal`: `expected:<[]> but was:<[number 2 begins last: NO_KEY, number 3 begins last: NO_KEY]>` |
| only waiting for the first look | exit 1, 1 red: `expected:<[]> but was:<[number 3 begins last: NO_KEY]>` |
| `40f7ac0` | exit 0, 9 cases, 0 red |

Number 2 is the first look at the store, number 3 the watcher of `secretsUnavailable`.

## Deviations from Plan

### 1. [Rule 1 - Bug] A refused key save could vanish just after the start
- **Found:** `SettingsControllerTest.refusedSaveAndRemoveShowOnTheRow`, an older case, went red once in the consumer run on `0e46e28` (283 cases, 1 red): `timed out waiting for: the refused save shows`. Its class had been green on the same source before. I stopped and returned a checkpoint.
- **Cause:** the first look at the store, or the first value of the watcher, could come after the refusal and write "no key" over it. Both orders are proved by the new cases and give what the red case saw. Which of them the red run met is not known. The code is older than this plan; the new coroutine in `AppGraph` may have shifted the timing.
- **Fix:** a key act waits for the first look; the watcher takes its first value while the controller is built.
- **Files outside the plan's list, allowed by the orchestrator's decision:** `SettingsController.kt` and `SettingsControllerTest.kt`. The older case stays word for word.
- **Evidence lost:** my next Gradle call overwrote the XML of that red run. Only its Gradle log is kept, in `phase3/red-runs/` of the private folder.

### 2. A new case of mine was corrected after the source existed
`failedBannerOpensItsFilter` expected 4 and found 5 on the finished source: its finder also counted the filter's chip "Remove filter: Transcript failed". It now looks inside the list and still expects 4 (`8e14d2d`).

### 3. A scratch test stood in the source tree
A test that drew pictures of banners and dialog was in `shared/src/jvmTest` for one run, where only `build/` is allowed. It was removed and never committed.

### 4. A parameter was removed
`LibraryScreen` had a `banners` parameter that no caller passed. The banners are drawn in the screen itself, because they open the dialog.

## Older tests: set-up only

| File | Line |
|---|---|
| `LibraryControllerTest` | `platform` of its `World` is no longer private |
| `ConfirmDialogFocusTest` | `Host` has `LIBRARY`, and the choice of the host is a `when`; the new dialog is one more entry |

No expectation of an older case was changed.

## For later plans

- A new `AlertKind` goes to the end of the enum, and gets a row in `SyncBannerUiTest.contract` and a place in `ALERT_ORDER`.
- `wasRefused` reads the runs of each held recording, one read each. That is enough for a personal library; with hundreds held, use one query (marked in the source).
- The transcript language in the estimate is fixed to "multi", as in `AutoTranscribe`. If that becomes a setting, both change.

## Not verified

- `ConfirmDialogFocusTest`, `MacChromeTest` and `HostApiTest`: not run here; CI runs them.
- The whole shared suite was not run, and nothing was run together with 03-35.
- Nothing was tried on the phone or with Deepgram's real answers. This plan spent nothing.

## Self-Check: PASSED

The five commits are on the branch, all files listed exist, and no tracked file was removed.
