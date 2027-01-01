---
phase: 03-transcription
plan: 38
subsystem: transcript
status: complete
tags: [performance, evidence, device-suite, compose, debug-build]
requires:
  - phase: 03-transcription
    provides: "03-10: SeededTranscript and the one list; 03-12: TranscriptController, currentLine; 03-21: the find bar"
provides:
  - "evidence/raw/t18-mac.md: the D-15 budgets on the Mac, all met"
  - "shared/build/perf/vault.db and audio-30h.ogg, written by TranscriptBudgetTest and brought back by the build cache"
  - "TranscriptFile: the transcript of a database file on the app's own detail, with no Room type in its signature; refuses a vault's folder"
  - "TranscriptPerfActivity (debug sources only) and the device suite TranscriptPerfTest, which writes perf-result.txt"
affects: [03-24, 03-25]
estimate:
  tokens: 95000
actuals:
  tokens: 11597
  tasks: 2
  commits: 7
plan_head_before: 0507f427ce4b48d8240c22fd653e67f2fcbda0cd
tech-stack:
  added: []
  patterns:
    - "A screen is timed until the frame after the one that holds the result has begun"
    - "A number is printed with its target and met=yes|no; what did not happen is a red case, what was slow is not"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptBudgetTest.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/TranscriptFile.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptFileTest.kt
    - androidApp/src/debug/AndroidManifest.xml
    - androidApp/src/debug/kotlin/com/markxailabs/markora/perf/TranscriptPerfActivity.kt
    - androidApp/src/androidTest/kotlin/com/markxailabs/markora/perf/TranscriptPerfTest.kt
    - .planning/phases/03-transcription/evidence/raw/t18-mac.md
  modified:
    - shared/build.gradle.kts
    - androidApp/src/test/kotlin/com/markxailabs/markora/ManifestContractTest.kt
key-decisions:
  - "The list is not paged by idx: no budget was missed on the Mac"
  - "A folder is a vault's when prefs.properties, audio or vault is in it: the app keeps audio in vault/audio, so the two names of the plan alone would miss a vault without prefs.properties"
  - "The Fold's database leaves write-ahead logging before it is closed, so it is one file for whoever reads it"
  - "The sound file has 18 packets to a page, about 300,000 pages, as a real 30-hour Plaud file: the index costs what it costs there"
requirements-completed: [UI-01, STT-11]
coverage:
  - id: D1
    description: "Every D-15 budget of the Mac has a measured number: first text, tap at hour 29, line recompositions, and find"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptBudgetTest.kt#budgetsPrinted"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptBudgetTest.kt#zeroLineRecompositions"
        status: pass
    human_judgment: false
  - id: D2
    description: "The same thirty hours lie ready as two files, also after a cached build"
    requirement: "STT-11"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/TranscriptBudgetTest.kt#writesTheFoldFiles"
        status: pass
    human_judgment: false
  - id: D3
    description: "The debug screen opens the file it is given and never a vault's, and is in no release build"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/TranscriptFileTest.kt#refusesAVaultFolder"
        status: pass
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/ManifestContractTest.kt#perfScreenIsDebugOnly"
        status: pass
    human_judgment: false
  - id: D4
    description: "The Fold's own numbers"
    requirement: "UI-01"
    verification:
      - kind: other
        ref: "androidApp/src/androidTest/kotlin/com/markxailabs/markora/perf/TranscriptPerfTest.kt, compiled only; 03-24 runs it"
        status: unknown
    human_judgment: true
    rationale: "It needs the phone, which this plan may not touch"
duration: 18min
completed: 2027-01-01
---

# Phase 3 Plan 38: Thirty hours timed Summary

**Thirty hours of transcript (31,000 lines) open on the Mac in 32 ms and a tap at hour 29 is marked in 24 ms; the same data and a debug-only screen with seven device cases are ready for the Fold.**

Commits: `8b78dbe` (the budget test), `20f8534` (the output folder), `db2059a` (the numbers), `4b23330` (red tests of task 2), `9b6299d` (`TranscriptFile`), `310cd86` (one expectation of mine, see below), `3e56a0e` (screen and device suite).

| Gate | Exit |
|---|---|
| Task 1 `<automated>`, verbatim | 0 |
| Task 2 `<automated>`, verbatim | 0 |

**CI was open when this plan returned** (`done_requires_ci_gate`: `shared/build.gradle.kts`). Pushing and watching it is the orchestrator's step.

## The numbers on the Mac

| Budget | Median of 5 | Worst | Target | Met |
|---|---|---|---|---|
| Open to first text | 32 ms | 242 ms | 500 ms | yes |
| Jump and tap at hour 29 | 24 ms | 60 ms | 300 ms | yes |
| Find over all lines | 236 ms | 258 ms | none | |
| Lines drawn again by 100 ticks | 0 | | 0 | yes |

- The worst run is the first one in a process that has drawn nothing yet. It is inside the targets too.
- Beside it: load average 2.52 before and 2.55 after on 15 cores, no process above 6% before. The busy Java processes after it are Gradle's own.
- **One block was captured.** The test ran more often, for building it and for the gates. Of those runs I read three: 32, 21 and 241 ms before the capture, 30, 25 and 235 ms in a process of its own, and 27, 17 and 237 ms at the end. All met.
- What the numbers leave out: the engine's own seek (the player is a stand-in) and a window on a screen (the pane is drawn off-screen, 1,600 × 1,800 pixels). The find time holds the 200 ms that the bar waits for another letter.
- The test's clock for animations runs ahead of real time, so a wait in it would not show. I read both clocks once: opening and tapping stay inside the targets even when the two are added (238 + 48 ms and 69 + 108 ms in the first run).

## Seen red

| Case | How |
|---|---|
| `budgetsPrinted` | planted: a tap that moves nothing. It waited for the mark and failed |
| `zeroLineRecompositions` | planted: the detail reads the position. 400 draws, `met=no`, red |
| `writesTheFoldFiles` | planted: the file stays in write-ahead logging |
| the folder as an output | without the line a run from the cache left no `perf` folder; with it both files came back |
| `opensAFileByPath`, `refusesAMissingFile`, `refusesAVaultFolder` | no such class; then the two refusals taken out, and the link not followed |
| `perfScreenIsDebugOnly` | no such screen in the merged manifest |

Never seen red: none of the JVM cases. The seven device cases have never run at all.
`check tdd-red-evidence`: MEASUREMENT UNAVAILABLE, it reads TAP and Gradle writes JUnit XML.

Consumers, all green: `TranscriptListUiTest` 16, `TranscriptFollowUiTest` 9, `ThirtyHourTest` 4, all 23 Android unit suites (with `HostGatesTest`, `BackupRulesTest`, `HostApiTest`), the desktop `HostApiTest`. `:desktopApp:compileKotlinJvm` and `:shared:compileAndroidMain` compile. No-delete, schema-freeze, licence-header, app-name and privacy scans are clean. The merged release manifest does not hold the screen.

## For 03-24

- Needs `vault.db` and `audio-30h.ogg` in the app's cache folder under these names; without them each case says so and is red. **Run `TranscriptBudgetTest` right before pushing them:** a run of other `jvmTest` cases that comes from the build cache can bring back an older `perf` folder, or none.
- The phone must be awake and unlocked. The screen keeps it awake.
- `perf-result.txt`: line 1 is the start in UTC, as `2027-01-01T06:15:59.123Z`; then one `PROOF` line per budget in the plan's order. It is written anew before the first case, so an old one never survives. A case that is red leaves its line out.
- `late_frames_pct` also carries `frames=`, `late=` and `lost=`: `lost` are frames Android did not report, so a large number there weakens the result.
- The suite has 7 `@Test`.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing critical] A vault is also known by its `vault` folder**
- **Found during:** Task 2
- **Issue:** the app's audio is in `vault/audio`, so beside the real database there is no `audio` folder. A vault without `prefs.properties` would have been opened
- **Fix:** `vault` is the third name that refuses; a link is followed before the folder is looked at
- **Files modified:** `TranscriptFile.kt`, `TranscriptFileTest.kt`
- **Commit:** `9b6299d`, `4b23330`

**2. [Rule 1 - Bug] My own test expected nothing beside the closed database**
- **Issue:** Room leaves an empty `vault.db.lck`
- **Fix:** the test allows that one name and still refuses `-wal` and `-shm`
- **Commit:** `310cd86`

### Small differences
- `TranscriptPerfActivity` opens only the database. The sound file is read by the suite itself from the cache folder, through `TranscriptFile.measureAudio`: the screen shows none of it.
- The counter of recompositions is in the suite, not in `TranscriptFile`: it needs an internal Compose interface that the released app should not carry.
- `SeededTranscript.kt` needed no change.

## Known Stubs

None. The stand-in player in `TranscriptFile` is what makes the timing possible without sound.

## Not verified

- Everything on the Fold. The suite is compiled, and `opensAFileByPath` drives the same functions of `TranscriptFile` in the same order on the Mac.
- `load_30h_file_ms` on the Fold will read 67 MB in as many pages as a real file has; a real 30-hour file is about 490 MB, and every byte goes through its checksum. The number will be lower than for a real recording.
- CI on Linux and macOS.

## Self-Check: PASSED

All created files exist, all seven commits are in the branch, and both gates ended with 0.
