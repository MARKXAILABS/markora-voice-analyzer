---
phase: 03-transcription
plan: 10
subsystem: player
status: complete
tags: [skip-silence, android, media3, workmanager, media-session]
requires:
  - phase: 03-transcription
    provides: "SilenceRule and Kept (03-04), Player.setSkipSilence (03-04), AppGraph.wakeAndWait(reason, deadlineMs) and PartGate (03-07), RecordingRowModel.transcriptState (03-09)"
provides:
  - "SilenceProcessor and SkipSilenceChain: SilenceRule inside Media3's audio sink, before the speed changer"
  - "AndroidPlayer.setSkipSilence, over one session command that only the app's own verified controller is offered"
  - "RememberedCommands: speed and skip silence chosen before the controller connects are sent when it does"
  - "WakeWorker.deadlineMs(startMs, inFront), passed to wakeAndWait"
  - "WakeWorker.downloadsAppear gives the name of the run to ask for, one for downloads and one for transcripts"
affects: [03-33, 03-24]
estimate:
  tokens: 120000
actuals:
  tokens: 13746
  tasks: 3
  commits: 10
plan_head_before: 395a321df0bd8ad3634f8e5f6800ad18abef6a17
tech-stack:
  added: []
  patterns:
    - "Media3's own AudioProcessingPipeline runs on a plain JVM, so an audio processor is tested the way the sink drives it"
    - "Decisions about a controller are pure functions on (package name, verified, own package); the callback only calls them"
key-files:
  created:
    - androidApp/src/main/kotlin/com/markxailabs/markora/player/SilenceProcessor.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/player/SilenceProcessorTest.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/player/RememberedCommandsTest.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/player/SkipSilenceCommandTest.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/work/WakeDeadlineTest.kt
    - androidApp/src/androidTest/kotlin/com/markxailabs/markora/player/SkipSilenceTest.kt
  modified:
    - androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/work/DownloadsAppearTest.kt
key-decisions:
  - "A gap counts towards the shown position when it is heard, not when it is made: the sink works up to 750 ms ahead of the ear"
  - "The count of skipped frames runs on over toggles and new speeds, because the sink reports a gap to the screen only when the count rises above its highest value"
  - "The runs for downloads and for transcripts have two names in WorkManager: under one name KEEP would drop the second"
  - "The worker passes no deadline only when the app is on the screen at its start; background playback alone does not count"
patterns-established:
  - "Media3 internals this app relies on are named in a comment with the pinned version, and a device suite proves them"
requirements-completed: [UI-01, STT-01]
coverage:
  - id: D1
    description: "Android plays exactly the frames the shared rule keeps, at 16 kHz mono and 48 kHz mono and stereo"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/player/SilenceProcessorTest.kt#samePcmAsTheRule"
        status: pass
    human_judgment: false
  - id: D2
    description: "The shown position is within 150 ms of the sound after pauses at 1x and 2x on the Fold (T-14)"
    requirement: "UI-01"
    verification:
      - kind: e2e
        ref: "androidApp/src/androidTest/kotlin/com/markxailabs/markora/player/SkipSilenceTest.kt"
        status: unknown
    human_judgment: true
    rationale: "Not run yet, 03-24. The unit tests prove the arithmetic only, with the sink's calls copied from its bytecode"
  - id: D3
    description: "Only a controller of our own package that the system confirmed may switch skip silence"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/player/SkipSilenceCommandTest.kt#unverifiedNameRefused"
        status: pass
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/player/SkipSilenceCommandTest.kt#foreignCommandRefused"
        status: pass
    human_judgment: false
  - id: D4
    description: "Speed and skip silence chosen before the controller connects are applied"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/player/RememberedCommandsTest.kt#speedBeforeConnectIsApplied"
        status: pass
    human_judgment: false
  - id: D5
    description: "A background run starts no new part with under 6 of its 9 minutes left"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/work/WakeDeadlineTest.kt#fiveMinutesFiftyNineRefuses"
        status: pass
    human_judgment: false
  - id: D6
    description: "CI green on the pull request head"
    verification:
      - kind: other
        ref: "CI on the pushed head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push and CI belong to the orchestrator and had not happened when this was written"
duration: 20 min
completed: 2026-12-30
---

# Phase 3 Plan 10: Skip silence on Android and the worker's deadline Summary

**The phone shortens pauses by the same rule as the Mac, only the app's own screen can switch it, and a background run starts no part that Android would cut off.**

## What was built

- **Skip silence.** `SilenceProcessor` runs the shared `SilenceRule` inside Media3's audio sink, before the speed changer. No number of the rule is repeated in it. Anything but 16-bit sound passes by untouched, so playback goes on without skipping.
- **One private command.** The session offers it only to a controller of our own package whose name the system confirmed. The service checks both again when the command comes.
- **Choices survive a slow start.** The saved speed was lost when the player's controller was still connecting. Speed and skip silence are now kept and sent on connect.
- **The background worker.** It tells the transcription lane when Android will end it: 9 minutes from the start, or nothing while the app is on the screen. A transcript that becomes queued asks for a run of its own.

## Gates

| Command | Exit code |
|---|---|
| Task 1 `<automated>` block, verbatim | 0 |
| Task 2 `<automated>` block, verbatim (with `:androidApp:compileDebugAndroidTestKotlin`) | 0 |
| Task 3 `<automated>` block, verbatim | 0 |
| `scripts/gw :androidApp:testDebugUnitTest`, whole: 110 tests, 0 failed, 0 skipped | 0 |
| `scripts/gw :androidApp:lintDebug` | 0 |
| `scripts/no-delete-scan.sh` (11 allowed hits, as before) | 0 |
| `scripts/schema-freeze-check.sh`, `scripts/app-name-scan.sh`, `scripts/licence-header-scan.sh` | 0 |
| `tools/privacy-files.sh`: 0 hits | 0 |
| `git diff --exit-code` against the start for `AndroidManifest.xml`, `shared`, `desktopApp` | 0 |

All three blocks were run again on the last code commit.

## Acceptance

| Criterion | Result |
|---|---|
| `PlayerAudioRulesTest` passes unchanged | yes |
| `PlayerStateMappingTest` passes unchanged | yes |
| The device suite compiles | yes. **Not run yet, 03-24.** Nothing is claimed about it |
| `AndroidManifest.xml` unchanged | yes |
| No foreground service, no new notification, no new dependency | yes |

## The red runs

| Test commit | Seen red against | Failed |
|---|---|---|
| 6b0ebb8 | an empty processor chain | 6 of 7 |
| 78005e4 | the old behaviour, which drops the speed | 3 of 4 |
| c643918 | functions that let everybody in and forget the setting | 7 of 10 |
| 0495398 | the count as first built | 1 of 8 |
| e7927ba | no deadline, no signal for transcripts | 5 of 10 |

- A test commit does not compile by itself where its source is new; the source follows in the next commit.
- Three faults were planted in the finished processor at once (end of stream overwrites the sound before it, a gap counted when made, held samples kept over a flush): 4 of 7 cases turned red, at least one for each fault.
- `gsd check tdd-red-evidence`: MEASUREMENT UNAVAILABLE. It reads Node's TAP output only, and Gradle gives none.

## Findings in Media3 1.11.1

Read from its bytecode, because they decide whether the shown position is right:

1. The sink adds the number of skipped frames to the position in full. Media3's own processor counts a pause when it is processed, up to 750 ms before it is heard. Ours counts it when it is heard.
2. The sink tells the screen of a gap only when that number rises above its highest value since the last seek. A number that starts again at a new speed would leave the shown position behind by whole pauses for up to 3 seconds. Ours runs on, and the heard time makes up for it.
3. That message comes 100 ms after the gap is heard. At 2x the next word has already begun by then, so the shown position is late for a moment at its start. The device suite leaves out the first 150 ms of each tone for this reason.

## Deviations from Plan

**1. [Rule 1 - Bug] The count of skipped frames started again at a new speed**
- **Found during:** Task 2, while the device suite was written. **Fix:** finding 2 above. **Commits:** 0495398 (test), 72c5315 (fix).

**2. [Rule 1 - Bug] Two faults in the set-up of my own `SilenceProcessorTest`**
- One made-up recording had no pause of a second. 24-bit sound went through Media3's speed changer, which throws; the processor is now asked alone. No expected value changed. **Commit:** dd598ad.

**3. [Rule 2 - Missing] A second name for the transcript run**
- The plan asks for one more run when a transcript appears during a download. Under the one existing name WorkManager would drop that request, so transcripts have their own. **Commit:** 469fdcb.

Cases beyond the plan's list: `endOfStreamLeavesTheSoundBeforeIt`, `positionStartsAgainAtAToggle`, `skippedFramesCountedAtDoubleSpeed`, `noChoiceLeavesTheSessionAlone`, `anyOtherCommandIsUnknown`, `nothingToTranscribeAsksForNothing`, `theAppInFrontHasNoDeadline`.

## What later plans must know

- **03-33:** call `player.setSkipSilence(on)` next to the saved speed. It may be called at any time. The Android service keeps the last value while it lives, so apply the saved value for each new player when it is off, too.
- **03-24:** `SkipSilenceTest` has 5 cases and plays soft tones for about 40 seconds. It prints `SKIP speed=… tone=… off_ms=…` for each position checked. It makes its own sound file in the app's cache.
- The worker asks "is the app on the screen" once, at its start. If the user leaves the app after that, the lane still has no deadline until the next wake, and a part begun late in that run could be cut off.

## Not verified

- Nothing ran on the phone: real sound, the position against it, the private command over a real connection, and the worker's two runs in WorkManager.
- `WakeWorker.doWork` itself, which passes the deadline and asks whether the app is in front, has no unit test; only the functions it calls have.
- `scripts/privacy-scan.sh` reads the whole history and did not end within 2 minutes here. MEASUREMENT UNAVAILABLE: a longer run, as in CI.
- CI has not run; push and pull request are the orchestrator's.

## Known Stubs

None.

## Self-Check: PASSED

The ten commits exist (6b0ebb8, dd598ad, 78005e4, af3a004, c643918, 0495398, 72c5315, 3b01856, e7927ba, 469fdcb), and so do the six created files.
