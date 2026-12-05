---
phase: 02-vault-and-import
plan: 05
subsystem: player
tags: [audiotoolbox, jna, concentus, sonic, javax-sound, compose-player-bar, macos-ci, d-21-spike]

requires:
  - phase: 02-vault-and-import (02-01)
    provides: C-15 synthetic fixtures (sweep, Ogg/Opus, Vorbis, mp3, m4a, wav, negatives), OpusPlayer/OpusCheck/Tools from Phase 1
  - phase: 02-vault-and-import (02-02)
    provides: AppTheme, QuietButton, Glyphs, Space, TabularNumbers (UI-SPEC layer)
provides:
  - "Frozen C-10 Player interface: Player, PlayerState, PlayerStatus, PlayerError, SPEED_PRESETS, SKIP_MS"
  - "PcmDecoder + decodePathFor/openDecoder: Ogg goes to Concentus only when the first packet is OpusHead; everything else (Vorbis included) to AudioToolbox"
  - "AudioToolboxDecoder (ExtAudioFile through JNA, s16 client format, DecodeException carries the OSStatus four-char code, never the path)"
  - "OpusDecoder (OpusPlayer split; playback moved out), DesktopPlayer (AudioOutput/SourceDataLineOutput, one playback thread per file, Sonic speed 0.75x-2x)"
  - "AudioCheck CLI (Gradle :desktopApp:audioCheck and the packaged launcher's --audio-check) measuring decode length and seek error by cross-correlation in the file's own decode"
  - "Shared PlayerBar (seek slider, tabular elapsed/remaining, -15 s / Play-Pause / +15 s, speed menu)"
  - "requireMacOs() (T-19 fail-not-skip under REQUIRE_MACOS_AUDIO=1), FakePlayer"
  - "CI job desktop-macos on macos-latest (macOS audio lane + packaged-app D-21 decode of 8 formats)"
affects: [02-06, 02-07, 02-08, 02-11, 02-14]

actuals:
  tokens: 24347
  tasks: 3
  commits: 4
plan_head_before: 99f5d420541f3dd746be4607bf740fb70a7801d0

tech-stack:
  added:
    - "JNA 5.19.1 on desktopApp (already in THIRD_PARTY.md; Apache-2.0 elected; Licensee passes)"
  patterns:
    - "Decode route is chosen by the codec inside the container (OpusHead), never by the file name, and is exposed (DesktopPlayer.decodePath) so tests assert which path ran"
    - "Seek accuracy measured against the same decoder's full decode by normalised cross-correlation with a confidence margin; an unsure match counts as a failure, never a pass"
    - "Playback thread owns decoder and output; controls only set state under one ReentrantLock and signal a Condition; a generation counter retires stale threads"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/player/Player.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlayer.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/PlayerBarUiTest.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/PcmDecoder.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioToolboxDecoder.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/AudioCheck.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayer.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/MacOnly.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/AudioToolboxPlayerTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayerTest.kt
    - .planning/phases/02-vault-and-import/evidence/raw/packaged-mac.md
  modified:
    - .github/workflows/ci.yml
    - desktopApp/build.gradle.kts
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusDecoder.kt (renamed from OpusPlayer.kt)
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusCheckMeasures.kt (moved from jvmMain OpusCheck.kt)
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/Tools.kt (moved from jvmMain)
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusPlayerTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/VaultPlaybackTest.kt

key-decisions:
  - "D-21 packaged-app spike: GO 8/8. The packaged app's own launcher and jlink runtime decode every positive fixture to the end; Vorbis seeks land 18.667 ms late (inside the 20 ms Vorbis bar), all others exact"
  - "Ogg routing is by codec: only a first packet starting with OpusHead goes to Concentus; Vorbis bytes named .opus stay on AudioToolbox"
  - "The packaged runtime has no bin/java (jpackage strips it), so the spike runs through the app launcher: Main.kt handles --audio-check"
  - "jlink modules now include jdk.unsupported (JNA) alongside java.desktop, java.logging, java.naming, jdk.httpserver"
  - "DesktopPlayer.SUPPORTED_EXTS is a local copy of the vault's extensions plus opus, because VaultStore's companion is private to another plan"

patterns-established:
  - "Codec-path assertions: every Ogg test names the path it expects (CONCENTUS_OPUS or AUDIOTOOLBOX) and checks the decoder class, channels, rate and decoded frame count"
  - "macOS-only tests call requireMacOs() first; CI sets REQUIRE_MACOS_AUDIO=1 so a missing platform fails instead of skipping"

requirements-completed: []

coverage:
  - id: D1
    description: "D-21 spike: the packaged app decodes all 8 positive fixtures through its own runtime, with seek error measured"
    requirement: SYNC-04
    verification:
      - kind: other
        ref: ".planning/phases/02-vault-and-import/evidence/raw/packaged-mac.md (line 3: SPIKE D21 packaged: GO — 8/8 formats ok; 8 AUDIOCHECK lines ok=true)"
        status: pass
      - kind: ci
        ref: "desktop-macos job step 'packaged app decodes all 8 formats through its own runtime (D-21)'"
        status: unknown
    human_judgment: false
  - id: D2
    description: "AudioToolbox decodes and seeks wav s16/f32, cbr and vbr-id3 mp3, aac and alac m4a exactly, Vorbis within 20 ms; non-audio is DECODE_FAILED"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "desktopApp/src/jvmTest/.../player/AudioToolboxPlayerTest.kt (10 cases, REQUIRE_MACOS_AUDIO=1, 0 skipped)"
        status: pass
    human_judgment: false
  - id: D3
    description: "Opus vs Vorbis codec routing proven per codec (checker warning)"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "DesktopPlayerTest.oggOpusRoutesToConcentusAndDecodesEverySample, DesktopPlayerTest.routingIsByCodecInsideOgg, AudioToolboxPlayerTest.oggVorbisRoutesToAudioToolboxAndDecodesEverySample, AudioToolboxPlayerTest.vorbisBytesNamedOpusRouteByCodecNotName, AudioToolboxPlayerTest.vorbisOggDecodesAndSeeksWithin20ms"
        status: pass
    human_judgment: false
  - id: D4
    description: "DesktopPlayer state machine: statuses, ±15 s clamp, 0.75x-2x range, 2x halves output, errors"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "desktopApp/src/jvmTest/.../player/DesktopPlayerTest.kt (10 cases)"
        status: pass
    human_judgment: false
  - id: D5
    description: "Shared PlayerBar wired to the Player"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/.../ui/PlayerBarUiTest.kt (6 cases)"
        status: pass
    human_judgment: false
  - id: D6
    description: "Phase PR full CI lane (secrets, build, desktop-macos) green on a head containing this plan"
    requirement: SYNC-04
    verification:
      - kind: ci
        ref: "gh run list --commit <phase head> (MARKXAILABS/markora-voice-analyzer#3)"
        status: unknown
    human_judgment: true
    rationale: "Pending CI: the orchestrator pushes after this plan returns; done_requires_ci_gate: true. The desktop-macos job has never run yet."

duration: 22min
completed: 2026-12-05
status: complete
---

# Phase 02 Plan 05: Mac player (AudioToolbox + Concentus), shared PlayerBar and the macOS CI lane Summary

**The packaged Mac app decodes all 8 stored formats through its own runtime (D-21 spike GO 8/8). DesktopPlayer implements the frozen Player interface, routing Ogg by codec: Opus to Concentus, Vorbis and every other format to AudioToolbox via JNA. Speed 0.75x to 2x uses Sonic. A shared PlayerBar sits on top, and a new desktop-macos CI job runs the macOS-only tests with fail-not-skip.**

## Performance

- **Duration:** 22 min
- **Started:** 2026-12-05T15:57:49Z
- **Completed:** 2026-12-05T16:19:34Z
- **Tasks:** 3 (tracer + 2 auto)
- **Files modified:** 20 (12 created, 8 modified or moved)

## Accomplishments

- D-21 spike verdict: GO, 8/8. Each fixture ran through the packaged `.app` launcher (`--audio-check`) on its jlink runtime, with JNA reaching AudioToolbox.
- AudioToolboxDecoder is about 150 lines of JNA over ExtAudioFile. It does not shell out and has no native build.
- OpusPlayer is split into OpusDecoder (decode and seek) and a shared `PcmDecoder.stream()` (Sonic). The ffmpeg-based OpusCheck measures and Tools.kt are now test-only, per D-32.
- DesktopPlayer covers the C-10 statuses, clamped seek and skip, speed changes during playback, ENDED, and replay from ENDED. Errors: FILE_MISSING, UNSUPPORTED_FORMAT, DECODE_FAILED, OUTPUT_UNAVAILABLE.
- PlayerBar has one L2 control (56 dp tonal Play/Pause). Skip and speed are QuietButtons. The speed menu marks the current value with a check and weight 600, never hue alone.

## Task Commits

1. **Task 1 (tracer): AudioToolbox via JNA and the D-21 packaged-app spike gate.** `b5b6047` (feat)
2. **Task 2: Frozen Player interface and DesktopPlayer with fail-not-skip macOS tests.** `ae0a547` (feat)
3. **Task 3: Shared PlayerBar and the desktop-macos CI lane.** `4f641b7` (feat)
4. **Fix: JNA dependency comment tripped the licence header scan.** `2823ee0` (fix, found by the full check)

## Opus/Vorbis checker warning: how it was closed

The warning said the "plays" fact did not tell the Opus path from the Vorbis path. Routing is now explicit and observable:
- `decodePathFor()` returns a `DecodePath`.
- `DesktopPlayer.decodePath` records which path the loaded file took.

Each codec is proven by tests that assert the path, the decoder class, the channel count, the rate and the exact decoded frame count:

| Codec | Test | Asserts |
|---|---|---|
| Ogg/Opus (`opus.ogg`, `opus.opus`) | `DesktopPlayerTest.oggOpusRoutesToConcentusAndDecodesEverySample` | CONCENTUS_OPUS, `OpusDecoder`, mono, 48 kHz, header and decode both 240000 frames (5000 ms), player.decodePath CONCENTUS_OPUS |
| Ogg/Vorbis (`vorbis.ogg`) | `AudioToolboxPlayerTest.oggVorbisRoutesToAudioToolboxAndDecodesEverySample` | AUDIOTOOLBOX, `AudioToolboxDecoder`, stereo, 48 kHz, header and decode both 240000 frames, player.decodePath AUDIOTOOLBOX, duration 5000 ms |
| Vorbis bytes named `.opus` | `AudioToolboxPlayerTest.vorbisBytesNamedOpusRouteByCodecNotName` | AUDIOTOOLBOX, `AudioToolboxDecoder`, 240000 frames |
| Vorbis seek | `AudioToolboxPlayerTest.vorbisOggDecodesAndSeeksWithin20ms` | AUDIOTOOLBOX path, 5 seeks each ≤ 20 ms |
| All 9 positives, any OS | `DesktopPlayerTest.routingIsByCodecInsideOgg` | Only the two Opus files map to CONCENTUS_OPUS |
| Packaged app | `evidence/raw/packaged-mac.md` | vorbis.ogg `path=AUDIOTOOLBOX`, opus.ogg `path=CONCENTUS_OPUS` |

Fault injection proved the tests can fail:
- Routing every Ogg file to Concentus failed 4 tests: the 3 Vorbis tests and `routingIsByCodecInsideOgg`.
- Routing everything to AudioToolbox failed `routingIsByCodecInsideOgg` and `oggOpusRoutesToConcentusAndDecodesEverySample`.
- The source was restored after each run.

## Verification (commands run in this session)

| Command | Result |
|---|---|
| Task 1 `<verify>` (packaged spike + audioCheck) | TASK1-VERIFY-PASS ok=8; tracer re-verified end-to-end |
| `REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest` (Task 2 verify) | TASK2-VERIFY-PASS. AudioToolboxPlayerTest 10/10, DesktopPlayerTest 10/10, OpusPlayerTest 11/11 (all kept), OpusTocParityTest 2, VaultPlaybackTest 1, ConsentMarkerTest 4, DropImportTest 12. 0 skipped, 0 failed |
| Task 3 `<verify>` verbatim | TASK3-VERIFY-PASS; PlayerBarUiTest tests=6 skipped=0 failures=0; ci.yml parses, jobs `[secrets, build, desktop-macos]` |
| `scripts/gw check :androidApp:assembleDebug` | First run FAILED at `:licenceHeaderScan` (my Task 1 comment), fixed in `2823ee0`. Re-run BUILD SUCCESSFUL. Results: shared 117, desktopApp 50, androidApp 14; 181 tests, 0 skipped, 0 failures, 0 errors |
| `scripts/gw :shared:jvmTest --rerun` (fresh, not up-to-date) | 117 tests, 0 skipped, 0 failures |
| `bash scripts/privacy-scan.sh` | PRIVACY-SCAN hits=0 revs=176 |
| `bash scripts/no-delete-scan.sh` | ok (9 allowed hits, 0 pending) |
| D-32: `git grep` for ffmpeg/ffprobe/ProcessBuilder in jvmMain and shared main | no hits (rc=1) |
| PlayerBar render and measure (scratch test, deleted) | 400 and 720 dp widths, light and dark. Play/Pause measured 56x56 dp. Caption time text contrast against the bar: 16.85:1 light, 10.98:1 dark. The tonal face against the bar is 1.27:1 light and 1.49:1 dark: the face is a container, not the state channel; play state is the glyph shape plus the moving time |
| Real output on this Mac (scratch test, deleted) | After 700 ms of wall time, position read 693 ms (586 ms on the 8 kHz wav). Pause held the position. Seek to 500 then 2x reached ENDED in the expected wall time |

**Pending CI:**
- The desktop-macos job: the macOS lane and the packaged-app step.
- The full lane on the phase PR head.

Neither has run yet. This plan has `done_requires_ci_gate: true`.

## Decisions Made

See `key-decisions` in the frontmatter. The main one is the D-21 spike verdict: GO, 8/8, so AudioToolbox via JNA stays the Mac decode path. No native helper is needed.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 3 - Blocking] The packaged runtime has no `bin/java`**
- **Found during:** Task 1.
- **Issue:** jpackage strips `bin/java`, so the plan's packaged-runtime command exited 127. All 8 failed attempts are kept in the evidence file.
- **Fix:** `Main.kt` now handles `--audio-check`, and the spike runs through the app's own launcher. That is the shipping runtime, so the evidence is stronger.
- **Files modified:** `desktopApp/src/jvmMain/.../desktop/Main.kt`, which was not in the plan's file list.
- **Commit:** `b5b6047`

**2. [Rule 3 - Blocking] Compose refuses Homebrew's JDK for packaging**
- **Found during:** Task 1.
- **Fix:** The local evidence run used `-Pcompose.desktop.packaging.checkJdkVendor=false`. The flag is recorded in the evidence argv. CI uses Temurin, which needs no flag.
- **Risk:** otool shows the Homebrew-JDK jlink image links `/opt/homebrew` dylibs (fontmanager, javajpeg, lcms, splashscreen). A release built on this Mac would not run on a Mac without Homebrew. 02-11 and release packaging must build on Temurin. The new CI packaged step exercises exactly that.
- **Commit:** `b5b6047`

**3. [Rule 2 - Missing critical] The packaged D-21 decode also runs in CI**
- **What:** The desktop-macos job has an extra step: `createDistributable`, then the launcher's `--audio-check` on all 8 fixtures, requiring 8 `ok=true` lines.
- **Why:** It repeats the spike on a clean Temurin JDK every PR, not only on this Mac.
- **Commit:** `4f641b7`

**4. [Rule 1 - Bug] The JNA comment failed `:licenceHeaderScan`**
- **Issue:** The `build.gradle.kts` comment named the copyleft half of JNA's dual licence.
- **Fix:** It now names the elected licence and points at THIRD_PARTY.md.
- **Commit:** `2823ee0`

**5. Structure**
- `PcmDecoder.kt` was added: the shared decoder interface plus routing and the Sonic stream.
- `OpusPlayer.kt` was fully renamed to `OpusDecoder.kt`. Playback moved into DesktopPlayer, and the Concentus import is aliased.
- The OpusPlayer to PcmDecoder split was done in Task 1, because the spike CLI needed both decoders behind one interface.
- `SUPPORTED_EXTS` is hard-coded in DesktopPlayer because VaultStore's companion is private.

**6. AudioCheck seek measurement design**
- The plan named no method. Each post-seek window (500 ms, shrinking near the end) is placed in the file's own full decode by normalised cross-correlation.
- A match counts only when correlation ≥ 0.9 and beats the runner-up by ≥ 0.005. Anything less is reported as unmeasured, and unmeasured fails.
- The first 50 ms after a seek is skipped, because of the MP3 bit-reservoir warm-up.
- It uses no ffmpeg and runs inside the packaged app.

**7. Fixture durations**
- The plan text says "5000 ms" for every fixture. The 02-01 wav and alac fixtures are 2 s at 8 kHz, to fit the size cap.
- The mp3 fixtures decode to 5040 ms (encoder padding, within the 60 ms bar).
- The tests assert each fixture's real duration.

### Observations (not defects)

- On macOS 27.2.1, Vorbis `ExtAudioFileSeek` lands a consistent +896 frames (18.667 ms) late, inside the 20 ms Vorbis bar. After a seek near the end, Vorbis yields 512 extra frames.
- `mp3-in.wav` decodes on macOS 27.2.1, unlike the earlier M1 note.
- The negatives fail as follows: `native.flac` with 'fmt?', `text.mp3` with 'dta?', `empty.mp3` with 'wht?'. `adts.aac` decodes.

## Requirements

SYNC-04 is **not** marked complete. `requirements.ready-ids 02-05-PLAN.md SYNC-04` returned `blocked: [SYNC-04]`, because sibling plans that also declare SYNC-04 have no SUMMARY yet. Those plans cover the import paths: share sheet, drag-and-drop and Drive inbox. This plan delivers the playback half: every stored format plays on the Mac.

## Issues Encountered

- My Task 1 comment broke the licence header scan. The full check caught it before push; fixed in `2823ee0`.

## Known Stubs

None. The scan hits were `toDouble` matches only.

## Threat Flags

None beyond the plan's threat model. No new network surface: JNA calls only system frameworks, by absolute path.

## User Setup Required

None.

## Next Phase Readiness

- Android's Media3 engine (02-07/02-08) implements the same frozen `Player`, and host screens use `PlayerBar` plus `FakePlayer`.
- Packaging for 02-11 must use a Temurin JDK. See deviation 2.

## Self-Check: PASSED

- All 12 created files exist on disk.
- Commits `b5b6047`, `ae0a547`, `4f641b7` and `2823ee0` are in `git log`.
- `git rev-list --count 99f5d42..HEAD` = 4 before this SUMMARY commit.
