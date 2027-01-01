---
phase: 03-transcription
plan: 40
subsystem: transcript
status: complete
tags: [drafts, quit, tray, lifecycle, macos, android]
requires:
  - phase: 03-transcription
    provides: "03-36: TranscriptController.flushDraft(), which comes back when every draft is stored or refused"
provides:
  - "quit(flush, scope, once, exit) in Main.kt: the one way out of the Mac app once a graph exists"
  - "closeWindow(flush, scope, hide, exit) in Main.kt: what the close button does"
  - "saveDraftOnPause(accepted, scope, flush) in MainActivity.kt"
affects: [03-24]
estimate:
  tokens: 45000
actuals:
  tokens: 3683
  tasks: 1
  commits: 2
plan_head_before: 83729a09ddfd0052f57cdd2a46a414b0149ade1c
tech-stack:
  added: []
  patterns:
    - "What a host decides at its edge is a small function with its effects as parameters, so it is tested without a window or a device"
key-files:
  created:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/QuitTest.kt
  modified:
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/HostGatesTest.kt
key-decisions:
  - "A quit does not block the window's thread; only the wait for the save is cut at 3 seconds, so a save that cannot be cancelled holds nothing up"
  - "Cmd+Q, the Dock and a logout end through AWT's performQuit, the tray through exitApplication as before"
requirements-completed: [STT-07]
coverage:
  - id: D1
    description: "Quitting the Mac app stores an open correction first, then stops the work, then exits once, after 3 seconds at most"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/QuitTest.kt#quitFlushesFirst"
        status: pass
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/QuitTest.kt#quitNeverHangs"
        status: pass
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/QuitTest.kt#quitTwiceExitsOnce"
        status: pass
    human_judgment: false
  - id: D2
    description: "The close button starts the save and hides the window; before consent it ends the app and saves nothing"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/QuitTest.kt#hidingTheWindowSaves"
        status: pass
    human_judgment: false
  - id: D3
    description: "A pause of the Fold app saves once after consent, never before it"
    requirement: "STT-07"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/HostGatesTest.kt#aPauseSavesTheDraft"
        status: pass
    human_judgment: false
  - id: D4
    description: "A real Cmd+Q, the Dock's Quit, a logout and a real pause on the Fold reach these functions, and the word is there at the next start"
    requirement: "STT-07"
    verification: []
    human_judgment: true
    rationale: "No test opens a window or a device here; the wiring in main() and onPause is compiled and read, not run (03-24)"
duration: 12 min
completed: 2027-01-01
---

# Phase 3 Plan 40: Every way out of the app saves Summary

**An open correction is stored when the Mac app is quit in any way, when its window is closed to the tray, and when the Fold app goes to the background. Quitting still always ends the app.**

## Commits

- `735538f` test(03-40): every way out of the app stores an open correction
- `100716e` feat(03-40): quitting, hiding the window and leaving the Fold app save the draft

Push, pull request and every CI wait are the orchestrator's.

## What it does

- **Quitting the Mac app.** The tray's Quit, Cmd+Q, the Dock and a logout all call `quit`: store the text, for at most 3 seconds, then stop the work, then end the app. The window does not freeze meanwhile. A second quit during the save changes nothing.
- **The close button.** It starts the same save and hides the window at once. Before consent it ends the app, as before.
- **The Fold.** `onPause` hands the save to the app's scope, after consent only.

**For the user's view:** a successful save closes the editor. After a short look at another app, or after the window comes back from the tray, the text is stored and the editor is closed.

## Gates

| Gate | Exit code | Result |
|---|---|---|
| The plan's `<automated>` block, taken word for word from 03-40-PLAN.md, on the committed source, after the planted faults were out | 0 | `QuitTest` 4 cases, `HostGatesTest` 6 cases, none red or skipped |
| `:shared:jvmTest` with TranscriptController and TranscriptEditUi (consumers) | 0 | 24 and 20 cases, none red or skipped |
| `:androidApp:compileDebugKotlin` with `:androidApp:compileDebugAndroidTestKotlin` | 0 | |
| `:desktopApp:compileKotlinJvm` with `:desktopApp:compileTestKotlinJvm` | 0 | |
| `:shared:compileAndroidMain` | 0 | |
| `scripts/no-delete-scan.sh` | 0 | 11 allowed hits, 0 pending |
| `scripts/schema-freeze-check.sh` | 0 | 1 frozen file |
| `scripts/licence-header-scan.sh`, `scripts/app-name-scan.sh` | 0, 0 | clean |
| `tools/privacy-files.sh` | 0 | 0 hits in 279 files |
| `check tdd-red-evidence` | | MEASUREMENT UNAVAILABLE: it reads TAP, Gradle writes JUnit XML |

No other Gradle test worker ran on this Mac during the gate. The acceptance criteria hold: `scope.cancel()` inside `quit` is the one place in `Main.kt` that cancels the app scope, and the five older cases of `HostGatesTest` are unchanged and green.

**CI only, not run here:** the full suites, `HostApiTest` in both hosts, `MacChromeTest`, and the Android device suite.

## What was seen red

Before the source, the two hosts had stand-ins that did what the app did until now: cancel and exit at once, hide or pause without a save. All five new cases failed on their assertions. Faults were then planted in the committed source for the assertions that this first run did not reach, and taken out again.

| Fault | Case that went red | Message |
|---|---|---|
| Exit at once | `quitFlushesFirst` | only "exit, app cancelled" was seen |
| Exit at once | `quitNeverHangs` | "waits for ever: a slow save gets its 3 seconds" |
| No guard | `quitTwiceExitsOnce` | "expected [tray] but was [tray, Cmd+Q, Dock]" |
| Hide without a save | `hidingTheWindowSaves` | "expected [flush, hide] but was [hide]" |
| Pause without a save | `aPauseSavesTheDraft` | "expected 1 but was 0" |
| Planted: the quit also waits for the cancelled save to end | `quitNeverHangs` | "cannot even be cancelled" |
| Planted: always the whole 3 seconds | `quitNeverHangs` | "throws: nothing is left to wait for" |
| Planted: before consent the window hides | `hidingTheWindowSaves` | "expected [exit] but was [hide]" |
| Planted: the window waits for the save | `hidingTheWindowSaves` | "hangs: expected [flush, hide] but was [flush]" |
| Planted: the pause does not ask for consent | `aPauseSavesTheDraft` | "before consent the graph is not asked for" |

**Never seen red:** the variant "is cancelled" of `quitNeverHangs`, and the line of `aPauseSavesTheDraft` that the pause does not wait for the disk.

## Deviations from Plan

1. **`quit` has a fourth parameter, `once`.** The plan names `quit(flush, scope, exit)`. That a second quit changes nothing has to be remembered somewhere; an `AtomicBoolean` that `main` holds does it, and each test brings its own.
2. **Two small functions the plan does not name:** `closeWindow` and `saveDraftOnPause`. Without them the close button and the pause could not be tested without a window or a device.

No file outside the plan's list was changed. No contract, plan, trigger or schema text changed.

## Not verified

For 03-24, on the devices, each with one word typed and the editor open:

- **Mac:** Cmd+Q, the Dock's Quit, the tray's Quit, the close button, and a logout with the app open. That the app then ends, and that a logout goes on, was read in the source of JDK 21, not tried.
- **Fold:** Home, another app, and a swipe away from Recents. Also whether folding the phone counts as a pause: if it does, the text is stored and the editor is closed after the fold.

## Known limits

- **A refused draft is lost when the app ends.** It is only in memory. The quit does not stop to say so.
- A save that takes longer than 3 seconds may not be finished when the app ends.
- Hiding the app with Cmd+H or minimising the window saves nothing by itself. The draft stays in the running app and is stored when the app is quit.
- A kill or a crash of the process goes through none of these ways. The text typed since the last save is lost then.

## Known Stubs

None.

## Self-Check: PASSED

The created file and both commits exist. The gate was run again after the planted faults were taken out, and the source is equal to its commit.
