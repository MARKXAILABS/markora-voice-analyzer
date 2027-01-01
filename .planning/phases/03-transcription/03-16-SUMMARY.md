---
phase: 03-transcription
plan: 16
subsystem: transcribe
status: complete
tags: [auto-transcribe, flood-guard, money-safety, settings, compose]
requires:
  - phase: 03-transcription
    provides: "03-07: runs and their rows; 03-09: the transcription lane and its wake; 03-32: LocalPrefs.transcribeNew, transcribesNew(isMac) and the card that reads them"
provides:
  - "AutoTranscribe: pass() queues what is new, backlog() lists what waits for a yes, send(ids) is that yes"
  - "The flood guard: 36 hours of audio in any rolling 24 hours, and a list of held recordings that outlasts a restart"
  - "Settings section 'Transcription' with the switch; SettingsUiState.transcribesNew, SettingsActions.onTranscribeNew"
  - "A stored Deepgram key that passes its free test starts the runs held for the key"
  - "LocalPrefs.keySinceMs, switchOnSinceMs, heldIds, hold(ids), putOffIds"
affects: [03-17, 03-18, 03-34, 03-35]
estimate:
  tokens: 120000
actuals:
  tokens: 23154
  tasks: 2
  commits: 9
plan_head_before: 3613859aa568d4ce05b817dbae27feba67602f55
tech-stack:
  added: []
  patterns:
    - "The rule observes first and judges second, under one lock; what does not fit is on the disk before anything is queued"
    - "The mark of an automatic run is the word 'auto' in job.resultRef, and the end of a run keeps it"
    - "A switch row: toggleable with role Switch on the whole row, the Switch in it takes no clicks; state by filled track and check, never by hue"
key-files:
  created:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/AutoTranscribe.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LocalPrefs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/SettingsController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeRequests.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LocalPrefsTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt
key-decisions:
  - "A moment is never earlier than the latest discovery in the library, so a clock that ran ahead makes nothing new"
  - "Nothing is queued while the list of held recordings cannot be written"
  - "Files of Phase 1 enter with their modification time as the time of discovery, so a late adoption makes nothing new"
  - "A run served from a paid answer neither counts for the guard nor is held by it"
requirements-completed: [STT-01]
coverage:
  - id: D1
    description: "T-13: 21 old recordings and a new key send 0 requests, one yes sends 21; a new recording goes by itself"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#oldOnesWait"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#oneYesSendsAll"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#theGraphCallsTheRule"
        status: pass
    human_judgment: false
  - id: D2
    description: "The guard stops at 36 hours in 24, and what it held stays held a day later and after a restart"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#guardAt36Hours"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#heldStaysHeld"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#heldBeforeAnythingIsQueued"
        status: pass
    human_judgment: false
  - id: D3
    description: "Key and switch in Settings call the rule at once, a good key starts held runs, the card follows the switch"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AutoTranscribeTest.kt#settingsCallTheRule"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt#savedKeyStartsHeldRuns"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/SettingsControllerTest.kt#theCardFollowsTheSwitch"
        status: pass
    human_judgment: false
  - id: D4
    description: "One 48 dp row is the switch, readable without colour; the helper is whole at 360 dp and text size 1.3"
    requirement: "STT-01"
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt#wholeRowIsTheSwitch"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt#helperText"
        status: pass
    human_judgment: false
duration: "not measured: the session was interrupted"
completed: 2027-01-01
---

# Phase 3 Plan 16: New recordings by themselves, older ones after a yes Summary

**A new recording is transcribed by itself as soon as its audio is safe, on the device whose switch is on. Everything that was
there before waits for the user's yes, and no more than 36 hours of audio go by themselves in 24 hours.**

What was built: the rule `AutoTranscribe` with its guard, its calls in the app (start, download, import, key, switch), the section
"Transcription" in Settings, and a working key that starts what waited for it. Nothing was spent: all requests went to the fake.

## Commits

| Commit | What |
|---|---|
| `356018e` | test: who is sent by itself, counted at the fake (red: did not compile) |
| `99d3bad` | test: set-up of two app cases |
| `823a4df` | feat: the rule, its guard and its calls |
| `edc2e97` | test: a tap that lands inside a pass wins; a hold outlives a kill between two runs |
| `d3c3821` | test: the switch in Settings, and a key that wakes the lane (red: did not compile) |
| `863bdef` | test: how the switch is measured |
| `785c325` | feat: the switch, and a good key starts what waited for it |
| `77912e8` | test: another provider's good key does not speak for a refused Deepgram key |
| `815b0f2` | test: a paid answer is used also when the guard is full |

## Gates

Both `<automated>` blocks were run verbatim from the worktree, last on `815b0f2`.

| Check | Exit |
|---|---|
| Task 1, plan line 146 (`AutoTranscribeTest`, `LocalPrefsTest`, `TwoLaneTest`) | 0 |
| Task 2, plan line 178 (`SettingsUiTest`, `SettingsControllerTest`, `SettingsKeysUiTest`, `AutoTranscribeTest`) | 0 |
| Consumers: `AppGraphE2ETest`, `LibraryListRoomUiTest`, `JobRunnerTest`, `SyncReconcileTest`, `ImporterTest`, `DriveInboxTest`, `LibraryControllerTest`, `TranscriptControllerTest`, `TranscribeRequestsTest`, `TranscribeLaneTest`, `TranscribeTracerTest`, `TranscribeResendTest` (148 cases) | 0 |
| `TranscribeOutcomeTest`, `TranscribeCrashTest`, `LaneKindsTest`, `TranscriptRunTest`, `PrivacyLogTest`, `ToStringPrivacyTest`, `RenderBackstopTest`, `NoDeleteTriggerTest`, `AdaptiveShellUiTest`, `TwoLaneTest`, `LocalPrefsTest`, `SettingsKeysUiTest` (111 cases) | 0 |
| `:shared:compileAndroidMain`, `:desktopApp:compileTestKotlinJvm`, `:androidApp:compileDebugKotlin` | 0 each |
| `no-delete-scan.sh`, `schema-freeze-check.sh`, `licence-header-scan.sh`, `app-name-scan.sh`, `tools/privacy-files.sh` | 0 each |
| `git diff --exit-code 3613859 -- shared/schemas` | 0 |

The consumer tests, compile checks and scans ran on `77912e8`; only one case of `AutoTranscribeTest` changed after that.

Only CI runs `HostApiTest` and `DownloadsAppearTest`. Push, pull request and CI are the orchestrator's.

## Red runs

Both tasks' tests were first red because the code did not exist. Afterwards the rules were broken on purpose and put back with
`git checkout -- <file>` each time:

| Broken rule | Went red |
|---|---|
| The mark is lost when a run ends; no lock; a failed hold ignored; moment from the clock alone; time of old files ignored; no check for a run inside the request; no call after an import | `aTapInBetweenWins`, `newOneGoes`, `guardAt36Hours`, `twoPassesAtOnce`, `noPlaceToHoldNothingGoes`, `aClockThatRanAheadMakesNothingNew`, `filesOfPhase1AreOld`, `lockedStoreChangesNothing`, `theGraphCallsTheRule` |
| No call at the start, or none after a download | `theGraphCallsTheRule` |
| Held written last | `heldBeforeAnythingIsQueued`, `noPlaceToHoldNothingGoes` |
| "Later than" became "at or later"; the switch asked for imports too; held ones judged again; duplicates let in; unknown length counted as 0 | 21 cases, among them `oldOnesWait`, `discoveredExactlyThen`, `importAlwaysHere`, `foldDefaultSendsNothing`, `heldStaysHeld`, `duplicateNever`, `unknownLengthIsBounded`, `momentIsKept`, `oldImportWaits`, `firstStartObservesBoth` |
| Only finished runs count as a run | `anyRunIsLeftAlone`, `aTapInBetweenWins`, `twoPassesAtOnce` |
| A paid answer costs hours; the held list is stored wrongly | `keptAnswerIsUsed`, `heldIdsSurviveARestart`, `heldStaysHeld`, `guardAt36Hours`, `unknownLengthIsBounded` |
| No call after saving a key; any key test starts held runs; the card does not read the state; the track in `primary` | `settingsCallTheRule`, `savedKeyStartsHeldRuns`, `theCardFollowsTheSwitch`, `wholeRowIsTheSwitch` |
| No call when the switch changes; the no-key sentence for any provider | `settingsCallTheRule`, `switchOffKeepsRuns`, `helperText` |
| Any provider's good key starts held runs; no call after removing a key | `otherProvidersDoNothing`, `settingsCallTheRule` |

Three of my own cases were too weak: they stayed green with their rule broken. Each was strengthened and then seen red:
`heldBeforeAnythingIsQueued`, `otherProvidersDoNothing`, `keptAnswerIsUsed`.

`switchOffKeepsRuns` was seen red only because the switch did not take effect. No code cancels a run when the switch goes off, so
there was no such rule to break.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Bug] A finished run would have lost its mark**
- **Issue:** the plan says that nothing writes `job.resultRef` for a transcript. `TranscribeJob` does: it returns `Done(run.id)`. The guard would have forgotten each run as soon as it was done, and let more than 36 hours through.
- **Fix:** `JobDao.finish` keeps the word `auto`. **Commit:** `823a4df`

**2. [Rule 2 - Money] Files of Phase 1 that are adopted late are old**
- **Issue:** they entered with the time of the adoption. An adoption that was cut short and finished after the key was saved would have made them new.
- **Fix:** `discoveredAtMs` is the file's modification time, never later than now. "Date added" of such a row is that time. **Commit:** `823a4df`

**3. [Rule 2 - Money] A clock that ran ahead makes nothing new**
- **Fix:** a moment is never earlier than the latest discovery in the library. **Commit:** `823a4df`

**4. [Rule 2 - Money] No place for the held list, no request**
- **Issue:** a hold that is not on the disk is gone after a restart, and what it held would be sent.
- **Fix:** nothing is queued until it can be written. **Commit:** `823a4df`

### Differences to the plan's wording

- A run that is served from a paid answer is not marked `auto`, because it costs nothing.
- The check "this recording has any run already" sits inside the transaction of `request`, so a tap during a pass wins.
- The tests of `wholeRowIsTheSwitch` were adjusted after the source existed (`863bdef`): the colours are measured before a click, since the focus tints the row, and with a tolerance for rounding; the check is counted by contrast, since its strokes are thin. What the case demands did not change.

No line of an older test was changed or removed: the four test files only gained lines.

## What later plans must know

- **03-34** asks with `graph.autoTranscribe.backlog()`, sends with `.send(ids)`, and keeps "Not now" in `prefs.putOffIds`.
- **Connecting Plaud after the key was saved makes the whole Plaud library new**, because each recording is discovered then. That is D-05's own definition. The guard lets at most 36 hours through in a day and holds the rest.
- **The Mac's watched folder counts as Import**, so a folder full of old files sends up to 36 hours, also with the switch off. The helper text speaks only of Import. This is worth a decision by the operator.
- **The proof runner** must keep one file per run name: a second new file in the same run folder would be queued by itself as `multi`.
- A hold that could not be written stays in memory for this run of the app, and nothing is queued meanwhile.

## Not verified

- The two tests that only CI runs.
- The switch on the real Mac and the real Fold: nobody has looked at it there. It was measured in off-screen renderings at 360 dp, in both themes and both text sizes.
- No real recording was sent to Deepgram in this plan.

## Known Stubs

None.

## Self-Check: PASSED

Both created files exist, all nine commits are in the branch, `git rev-list --count 3613859..815b0f2` gives 9, and the working
tree was clean before this file was written.
