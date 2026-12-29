---
phase: 03-transcription
plan: 04
subsystem: player
status: complete
tags: [skip-silence, player, sonic, playback-position, kotlin-multiplatform]
requires:
  - phase: 02-vault-and-import
    provides: "the Player interface, DesktopPlayer with its playback thread, PcmDecoder.stream over Sonic, FakePlayer"
provides:
  - "SilenceRule(sampleRate, channels).feed(pcm, frames) and .finish(): the one rule for what a pause is and what stays of it"
  - "Kept.ranges: ordered FrameRange(from, until, play), each starting where the one before ended"
  - "Player.setSkipSilence(on), a member with a default body"
  - "DesktopPlayer.setSkipSilence: pauses left out before Sonic, the position moved only when the sound has reached the skip"
affects: [03-10, 03-33, 03-24]
estimate:
  tokens: 90000
actuals:
  tokens: 10114
  tasks: 2
  commits: 5
plan_head_before: 686ce6f93ddfb4e991b00e079b555053cc7e5d15
tech-stack:
  added: []
  patterns:
    - "The position hangs on anchors (output frame, source frame): the stream's start, then each skip not heard yet"
    - "Test audio carries its own frame number in its two channels, so a lost or repeated frame shows"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/player/SilenceRule.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/player/SilenceRuleTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/SkipSilenceTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/player/Player.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/PcmDecoder.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayer.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlayer.kt
key-decisions:
  - "Kept is one ordered list of ranges marked play or drop, so a host walks it once and needs no merge of two lists"
  - "Each skip sets the position anew from the source frame instead of adding a length, so rounding at 1.75x cannot add up over skips"
  - "Sonic is emptied at each skip, inside the pause, so the output frame of the skip is exact"
patterns-established:
  - "A stream that leaves audio out yields empty chunks, so pause, seek and close stay answered during a long silence"
requirements-completed: [UI-01]
coverage:
  - id: D1
    description: "A pause of 1,000 ms or more plays as 300 ms and one of 999 ms is untouched, by one shared rule"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/player/SilenceRuleTest.kt#pauseOf1000MsBecomes300"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/player/SilenceRuleTest.kt#pauseOf999MsUntouched"
        status: pass
    human_judgment: false
  - id: D2
    description: "A word just above the level inside a long pause keeps every sample"
    requirement: "UI-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/player/SilenceRuleTest.kt#quietWordInsideLongPauseKept"
        status: pass
    human_judgment: true
    rationale: "Proven for peaks above 512 of 32767 only. Whether real quiet speech stays above that level is not measured; D-18 leaves the level to T-14 on real audio"
  - id: D3
    description: "The Mac position stays within 150 ms of the sound over 12 skips, at every preset speed, after seeks and toggles"
    requirement: "UI-01"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/SkipSilenceTest.kt#positionAfterSkipsAt2x"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/SkipSilenceTest.kt#toggleWhilePlaying"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/SkipSilenceTest.kt#seekPastAPause"
        status: pass
    human_judgment: false
  - id: D4
    description: "Switched off, the Mac player gives the same samples as before this plan"
    requirement: "UI-01"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/SkipSilenceTest.kt#offIsBitIdentical"
        status: pass
    human_judgment: false
  - id: D5
    description: "CI green on the pull request head, with DesktopPlayerPlaybackTest unchanged in desktop-macos"
    verification:
      - kind: other
        ref: "CI on the pushed head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push and CI belong to the orchestrator and had not happened when this was written"
duration: 25 min
completed: 2026-12-30
---

# Phase 3 Plan 04: Skip silence, the rule and the Mac player Summary

**One pure rule that shortens a pause of 1,000 ms or more to its first and last 150 ms, wired into the Mac player so that the shown position follows the sound over any number of skips.**

Both tasks are done. **Still open, and the orchestrator's:** the CI verdict on the pushed head.

| Commit | What |
|---|---|
| `698aec8` | test: eight cases for the rule |
| `753929c` | feat: `SilenceRule`, `Kept`, `FrameRange` |
| `04ea9db` | test: ten cases for the Mac player |
| `93f94f8` | test: a set-up fault in one of those ten (see Deviations) |
| `19d2100` | feat: `Player.setSkipSilence`, `PcmDecoder.stream`, `DesktopPlayer`, `FakePlayer` |

## Gates

All ran hidden (`UIElement`), from the root of the worktree, on the final source.

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim from the plan | 0 | `SilenceRuleTest` 8 of 8 |
| Task 2 `<automated>`, verbatim from the plan | 0 | `SkipSilenceTest` 10 of 10 |
| `:desktopApp:jvmTest`, filter `*.HostApiTest`, `*.DesktopPlayerTest`, `*.SkipSilenceTest` | 0 | 1, 17 and 10 cases, none skipped |
| `:androidApp:testDebugUnitTest --tests '*HostApiTest'` | 0 | 1 case; the Android host compiles with the new member |
| `no-delete-scan`, `licence-header-scan`, `app-name-scan`, `schema-freeze-check` | 0 | clean |

`DesktopPlayerTest` and the desktop `HostApiTest` open no window and no audio line, so they ran here.

**Only CI runs these:** `DesktopPlayerPlaybackTest`, `OpusPlayerTest`, `AudioToolboxPlayerTest`, `VaultPlaybackTest`. They were not run. None of them was changed.

## Acceptance

| Criterion | Status |
|---|---|
| `MIN_SILENCE_MS`, `KEEP_MS`, `LEVEL` are defined in `SilenceRule.kt` only | Met: a search of all source sets finds no other place. The tests write the numbers out |
| `Player` gained exactly one member, with a default body | Met |
| `SkipSilenceTest` uses no `requireMacOs()` and no real audio line | Met |
| `desktop-macos` green on the pull request head | **NOT YET MET (orchestrator step)** |

## The red runs

| Task | Source at that moment | Result |
|---|---|---|
| 1 | an uncommitted stand-in that drops every frame | 8 of 8 failed on assertions |
| 2 | the new `Player` member with its empty body, `DesktopPlayer` unchanged | 10 of 10 failed on assertions |

- So the cases were seen red before the working source existed. Each test commit does not compile by itself, because the source follows in the next commit.
- The first red run of Task 2 also showed a fault in the test: at 0.75x a slowed-down click can show a short dent at its edge and was counted twice. It was fixed before the commit. The three position cases were then run again and failed only because nothing was left out.
- `gsd check tdd-red-evidence`: MEASUREMENT UNAVAILABLE. It reads Node's TAP output only, and Gradle gives none.

## Do the tests catch faults?

Three faults were planted, one or two at a time, and taken out again:

| Fault | What failed |
|---|---|
| a skip counts when it is written, not when it is heard | six cases; the position was 700 to 1,650 ms off at the first click |
| the player sleeps on an empty chunk | `aLongSilenceNeverHoldsThePlayer` |
| Sonic is not emptied at a skip | only with a limit of 20 ms (26 to 29 ms off); within the 150 ms of T-14 |

With the real source all ten cases also pass with the limit set to 20 ms instead of 150 ms, so the position is within 20 ms at all six preset speeds on the fake line.

## Decisions Made

- `Kept` holds one ordered list. The plan says it "lists the frame ranges to play and the ranges dropped"; both are in it, marked by `play`. 03-10 can count dropped frames from it.
- The first 150 ms of a pause play at once, and a long pause is dropped as it goes. At most 850 ms are held back, under the 1,000 ms the plan allows.
- `DesktopPlayer` replaces its one `anchor` by a list: the start of the stream, then the skips not heard yet. With the switch off the list has one entry and the arithmetic is the old one.

## Deviations from Plan

**1. [Rule 1 - Bug] A set-up fault in one of the new cases** (`93f94f8`)
- **Found during:** Task 2, first run with the real source: 9 of 10 passed.
- **Issue:** `aLongSilenceNeverHoldsThePlayer` asked the fake line to play once, before the first chunk was queued. Nothing was ever heard, so the position rightly stayed where it was.
- **Fix:** the line now plays while the case waits. No limit and no expected value changed, and the planted sleep still turns the case red.

**2. Two cases more than planned:** `positionAfterSkipsAtTheOtherSpeeds` (0.75x, 1.25x, 1.5x, 1.75x) and `aLongSilenceNeverHoldsThePlayer`.

**Total deviations:** 1 fix in a new test, 2 extra cases. No contract, dependency or schema touched.

## Not verified, and what later plans must know

- **Very quiet speech.** The rule keeps every word with a sample above 512 at least once a second. Speech that stays at or below 512 of 32767 (about -36 dBFS peak) for a whole second is treated as a pause and cut. "However quiet" in the plan's prohibition is therefore proven only above that level. D-18 fixes 512 as the start value and leaves the final one to T-14; it should be checked on a real far-away voice in the operator session (03-24).
- **The real audio line.** The position proof uses a fake line. While a very long silence is being decoded, the real line can run empty for a moment; that was not heard or measured here.
- **Nothing in the app switches it on yet.** `LocalPrefs.skipSilence` and the player bar come later (03-33), Android's engine in 03-10. On Android the new member does nothing until then.
- UI-01 is copied into `requirements-completed` as the template asks. It is **not** finished until those plans are done.
- No money was spent and no request was made.

## Issues Encountered

None.

## Known Stubs

None. The empty default body of `Player.setSkipSilence` is what D-18 orders.

## Next Phase Readiness

03-10 wraps `SilenceRule` as it is. The caller holds the samples until a range covers them; `finish()` at the end of the stream decides the rest.

## Self-Check: PASSED

The three created files exist, the five commits are in this branch, and both gates ran on the final source.
