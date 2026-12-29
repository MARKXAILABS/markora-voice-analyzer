---
phase: 03-transcription
plan: 03
subsystem: transcription
status: complete
tags: [compose, transcript, player, cost-confirm, navigation, tracer]
requires:
  - phase: 03-transcription
    provides: "03-28: TranscribeRequests.request, the lane in AppGraph, lines and packed words in the database; 03-01: TranscriptDao, schema v2"
provides:
  - "TranscriptController: ui, currentLine, actions, open(recordingId), attach(player, loadedId); graph.transcript and LibraryController.transcript"
  - "TranscriptUi (Loading, Empty, Waiting, Unreadable, Loaded), TranscriptLine, SpeakerLabel, TranscriptActions(onTranscribe, onGoTo)"
  - "LibraryController.goTo(id, player, atMs, play = false), attach(player), loadedId"
  - "LazyListScope.transcriptItems in TranscriptList.kt; RecordingDetail(transcript, currentLine, transcriptActions)"
  - "SttPrice: the two rates and microUsd"
  - "AdaptiveShell(openRecording: Flow<RecordingRoute>); RecordingRoute.atMs in use"
  - "TranscriptDao.observeCurrentRun"
affects: [03-05, 03-07, 03-12, 03-14, 03-19, 03-31, 03-32, 03-36, 03-39]
estimate:
  tokens: 120000
actuals:
  tokens: 24464
  tasks: 2
  commits: 4
plan_head_before: b677ca293984a9e6c62f9d018b64a2852eedeb5c
tech-stack:
  added: []
  patterns:
    - "The library owns which recording the shell's player has loaded; the shell, the bar and the transcript read the same loadedId"
    - "A controller builds the acts of its screen and reaches the shell through LibraryController, so a new act changes no host file"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/SttPrice.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptModels.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/transcript/TranscriptList.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptController.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptTapUiTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/AppGraph.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/ui/shell/AdaptiveShell.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt
key-decisions:
  - "A transcript that cannot be read is its own state, not Empty: Empty offers to pay for one"
  - "Whether a run is on its way is read from the database, not remembered by the screen, so it survives a restart and ends when the job ends"
  - "A move during a load waits for the load and the last of several moves wins; it never cancels a Play that is already under way"
  - "A route is carried out once per request: coming back from Settings does not move the player again"
patterns-established:
  - "The screen hands the language to both the price and the request, so the two cannot differ"
requirements-completed: [STT-01, STT-02, UI-01]
coverage:
  - id: D1
    description: "The detail screen asks with a priced confirm, waits, and shows lines with speaker, time and text"
    requirement: "STT-02"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt#confirmNamesTheCost"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/RecordingDetailUiTest.kt#linesReplaceTheButton"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#transcribeInTheShellQueuesOneRun"
        status: pass
    human_judgment: false
  - id: D2
    description: "A tap on a word moves the player to its start in English, Hindi and mixed text and starts no sound"
    requirement: "UI-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptTapUiTest.kt"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/LibraryControllerTest.kt#goToNotLoaded"
        status: pass
    human_judgment: false
  - id: D3
    description: "RecordingRoute.atMs opens a recording at that moment, silent"
    requirement: "UI-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/AdaptiveShellUiTest.kt#routeOpensAtMoment"
        status: pass
    human_judgment: false
  - id: D4
    description: "Every confirm dialog, the new one included, opens with the focus on its safe button, and the census counts it"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/ConfirmDialogFocusTest.kt (CI only)"
        status: unknown
    human_judgment: false
  - id: D5
    description: "The whole suite, with the Android unit suite, is green in CI on a head that contains this plan"
    verification:
      - kind: other
        ref: "CI on the pull request head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push and the CI wait belong to the orchestrator and had not happened when this was written"
duration: 20 min (from the ledger entry; the reading before it was not measured)
completed: 2026-12-30
---

# Phase 3 Plan 03: Ask, read and tap on the detail screen Summary

**The tracer reaches the screen: "Transcribe…" names the cost before it asks, the lines appear with speaker and time when the run is done, and a tap on a word moves the player there without starting sound.**

Both tasks are done. **Open, and the orchestrator's:** push, and CI on the pull request head. Task 2's gate could not be run whole here, because it contains `ConfirmDialogFocusTest`, which only CI may run. No money was spent and no key was read.

| Commit | What |
|---|---|
| `b3270c9` | test: the open transcript, its current line, a move that starts no sound |
| `d4262f9` | feat: `TranscriptController`, `goTo`, one DAO read |
| `ea1e56e` | test: ask, read and tap on the detail screen; the dialog census |
| `4168602` | feat: the list, the confirm, `SttPrice`, the route |

## Gates

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim | 0 | before the source commit and again on the final tree |
| Task 2 `<automated>`, verbatim | not run | `MEASUREMENT UNAVAILABLE: ConfirmDialogFocusTest runs in CI` |
| Task 2 `<automated>` without that class (one `--tests` and one `ck` removed, nothing else) | 0 | before the source commit and on the final tree; includes the search for `PlayerState` in `ui/transcript` |
| Plan `<verification>`, local part, with the new suites | 0 | 158 cases in 15 classes, none failed, none skipped |
| `:shared:compileAndroidMain`, `:androidApp:compileDebugKotlin`, `:desktopApp:jvmTest --tests '*HostApiTest'` | 0 | both hosts compile with no change of their own |
| `no-delete-scan`, `schema-freeze-check`, `licence-header-scan`, `app-name-scan`, `privacy-files` | 0 | clean |

**Only CI runs:** `ConfirmDialogFocusTest`, `DesktopPlayerPlaybackTest`, and the Android unit suite with `DownloadsAppearTest`. The changed `ConfirmDialogFocusTest` compiles. Its two counts were checked by hand with the test's own `git grep`: four calls of `ConfirmDialog(` against four entries, and the `AlertDialog(` map unchanged. The focus of the new dialog's safe button is also checked in `confirmNamesTheCost`, which did run.

## Acceptance

| Criterion | Status |
|---|---|
| `TranscriptUi` and `TranscriptActions` have no field of type `PlayerState` | Met |
| No `play()` in the `goTo` cases that were not playing | Met; the one recorded `play` is the call with `play = true` |
| `ConfirmDialogFocusTest` counts the new dialog and checks its focus | Written; CI decides |
| No existing assertion in `RecordingDetailUiTest` or `AdaptiveShellUiTest` changed | Met: both files only gained lines, apart from the call in `shellTest` that passes the new parameter |

## The red runs

| Run | Red |
|---|---|
| Task 1 against empty stubs (never committed) | 11 of 11 new cases, each on its own assertion |
| Task 2 against stubs that ignore the new parameters | 11 of 12 new cases. `nothingToTranscribeMeansNoButton` passes with no button at all; it guards against one appearing |

- `ConfirmDialogFocusTest` was not seen red, because it does not run here.
- `check tdd-red-evidence` was not used: it reads TAP output only, and Gradle writes JUnit files.

## Deviations from Plan

1. **[Rule 3] `TranscriptDao` gained one read, `observeCurrentRun`; the file is not in this plan's list.** The controller has to watch which run is current, and no statement gave that as a flow. It also says whether a run is on its way, or the screen would offer "Transcribe…" again right after the confirm. No table, column or trigger changed.
2. **[Rule 2] Two states more than the contract names: `Waiting` and `Unreadable`.** Without the second, a database error would look like "Not transcribed" and offer a paid run.
3. **`LibraryController` now owns `loadedId`, and has `attach(player)`.** The shell kept it to itself before; `goTo` and the current line need the same answer.
4. **`AdaptiveShell` has a new parameter, `openRecording`,** empty by default, like `openSettings`. Nothing could open a `RecordingRoute` before.
5. **`play` waits until the engine has left LOADING before it presses Play.** Both engines had already done so when `load` returned, so this changes nothing on either device.
6. **More cases than named:** two more in `TranscriptControllerTest`, one in `LibraryControllerTest`, one in `TranscriptTapUiTest`, four in `RecordingDetailUiTest`, one in `AdaptiveShellUiTest`.
7. **The two test commits do not compile alone:** the types come in the commit after each, as in 03-28.

## What later plans must know

- **A run that failed, or that waits for a key, reads "Not transcribed" again.** Asking again after a failure opens the confirm and then does nothing, because `request` does not queue a failed run yet (03-07). The card that says why comes with 03-32. Nothing is charged by such a tap.
- **The current line has no visible mark yet,** only its state description "Current line". The rail comes with 03-12, following the line with 03-31.
- **Loading shows nothing.** The spinner after 300 ms is 03-12's.
- **The price uses the recording's length.** The overlaps of a recording with several parts are not in it until `uploadMsOf` (03-14). The sentence and its rounding are private in `RecordingDetail.kt`; 03-14 moves them into `SttPrice.aboutUsd`.
- **The language is `multi` in one constant** in `RecordingDetail.kt`, used for the price and the request (03-14).
- **Play pressed while a tap is still loading the recording does nothing;** the button shows "Loading" then. It works again as soon as the load is done.
- **"A tap before the first word goes to 0"** was read as the start of the first word, not as 0:00 of the recording. A tap beside the words, on the speaker or the time, goes to the line's start.

## Not verified

- CI has not judged this code.
- No real engine was moved: `goTo` was tested with `FakePlayer`. That a paused engine stays paused after a move was read in `DesktopPlayer.kt` and `AndroidPlayer.kt`, not heard.
- Nothing ran on the Fold or in the packaged Mac app, and no real transcript was shown.
- The day the two rates were read is the day of 03-CONTEXT.md (2026-12-28), which cites Deepgram's price page; the page was not opened again.
- STT-01, STT-02 and UI-01 are copied into `requirements-completed` as the template asks. They are not finished: other plans of this phase declare them too.

## Known Stubs

None. What is still missing is listed above with the plan that brings it.

## Self-Check: PASSED

The six new files exist, the four commits are in `git log`, and the gates named above ran on the final source tree.

## Fix after wave 11

**Cause.** `TranscriptTapUiTest.tapHindi` failed once in a local run of the whole shared suite with a `ConcurrentModificationException`; CI was green on the same commit. `FakePlayer.calls` was a plain list. `LibraryController.goTo` writes it on the app's scope (`Dispatchers.Default`) while `waitUntil` reads it on the test's thread. The screen's thread writes it too (`setSpeed`, `play`, `pause`).

**Fix.** Commit `c378259`: `calls` is a `CopyOnWriteArrayList`, as `loads` beside it already was. No assertion, expected value, timeout or other test changed.

| Throwaway stress (not committed) | Plain list | Fixed |
|---|---|---|
| 3,000 `goTo` calls through the real `AppGraph`, the test's thread reading as `moves()` does | 2,904 `ConcurrentModificationException` | 0 |
| 200 rounds of two threads writing 500 calls each: rounds that lost an entry | 91 | 0 |

**Census** of `shared/src/jvmTest`, `desktopApp/src/jvmTest` and `androidApp/src/test`, by reading. No other plain collection or counter was found that one thread writes while another reads, so no other double was changed. Listed, not changed:

| Where | Why it stays |
|---|---|
| `LoopbackAuthBrowserTest.callbackReturnsParams`, `opened` | Two threads do meet: written on `Dispatchers.IO`, polled by the test. It is one plain reference, written once: it cannot throw or lose an entry, at worst it is seen late. An `AtomicReference` would end that |
| `FakeS3.authorizationSeen` | Read after the run ended, and compared with 0: a lost count still leaves at least 1 |
| `FakeS3` fault counts (`expire403` and others) | Volatile. The count down is not atomic, but each test that uses one drives one download |
| `FakePlaudAuth`, `FakeAuthBrowser`, `LocalDeepgram.Request`, `FakeDeepgram.Upload`, `CountingOutput` counters | Volatile with one writer, or counted under a lock |
| `FakeS3.objects`, `FakePlaud.recordings`, `FakeDrive.issueAccess` | Written by the test before the work starts or between finished runs |
| `DownloadJobTest.StubPlaud.resolves` | `DownloadJob` asks for the address outside `withContext(IO)`, so every count is on the one `runBlocking` thread |
| Plain fields and lists in `TranscribeOutcomeTest`, `TranscribeRequestsTest`, `TranscribeCrashTest`, `TranscribeResendTest`, `VaultCrashTest`, `LaneKindsTest`, `JobRunnerTest`, `ImporterTest`, `DeepgramUploadEngineTest`, `LoopbackDriveAuthTest`, `TwoLaneTest` | Written inside a call the test waits for, read after it returned |
| Callback lists in the Compose tests, also those of plan 03-31 | Written on the Compose thread by the click, read after it |
| `SkipSilenceTest.TestLine`, `DesktopPlayerPlaybackTest.BoundedOutput` | Every access is synchronized |
| `DesktopPlatformTest`, `SpendLedgerTest`, `BillingProbeTest`, `MacChromeTest`, the Android unit tests | One thread, a synchronized list, or read after the call returned |

**The real players may be called off the main thread.** Read in the source, not run:

- `DesktopPlayer.kt`: every control changes state under one `ReentrantLock` (line 90; `load` 126, `play` 145, `seekTo` 168). A move only sets a target, which the playback thread takes under the same lock.
- `AndroidPlayer.kt`: `load` runs in `withContext(Dispatchers.Main.immediate)` (line 86); the other controls go through `onMain` (150-152), which posts to the main thread and keeps their order.

**What was run**, locally on the fixed double:

| Suites | Result |
|---|---|
| `TranscriptTapUiTest` 4, `PlayerBarUiTest` 8, `LibraryControllerTest` 11, `TranscriptControllerTest` 5, `AppGraphE2ETest` 29, `AdaptiveShellUiTest` 17, `LibraryUiTest` 23 | 97 passed, 0 skipped |
| The nine other suites that get the double through `JvmTestPlatform` | 65 passed, 0 skipped |
| `TranscriptTapUiTest`, 8 more runs with `--rerun` | 8 of 8 passed |

The whole shared suite was not run again, and CI has not judged this commit.
