---
phase: 02-vault-and-import
plan: 09
subsystem: player
tags: [media3, exoplayer, media-session-service, mediacodec, mediaextractor, android-playback, decode-check]

requires:
  - phase: 02-vault-and-import (02-05)
    provides: frozen C-10 Player interface (Player, PlayerState, PlayerStatus, PlayerError, SPEED_PRESETS, SKIP_MS); per-codec routing pattern (DesktopPlayer.decodePath)
  - phase: 02-vault-and-import (02-06)
    provides: C-11 AudioDecodeCheck seam and DecodeCheckResult
  - phase: 02-vault-and-import (02-01)
    provides: C-15 fixtures in fixtures/audio, media3 entries in the version catalog, AppLog
provides:
  - "PlaybackService: MediaSessionService owning one ExoPlayer (MP3 index seeking, USAGE_MEDIA/SPEECH, handleAudioFocus)"
  - "AndroidPlayer(context): Player over a MediaController on the main looper; 250 ms position ticker; trackMime for codec-route proofs"
  - "Top-level pure mapExoState(playbackState, isPlaying, errorCode): Pair<PlayerStatus, PlayerError?>, clampSpeed, clampSkip"
  - "AndroidDecodeCheck(): AudioDecodeCheck (MediaExtractor + MediaCodec, first 2 s and last 1 s); lastMime for codec-route proofs"
  - "Manifest: exported mediaPlayback service, FOREGROUND_SERVICE + FOREGROUND_SERVICE_MEDIA_PLAYBACK; fixtures packaged as androidTest assets"
  - "Device suites PlaybackServiceTest and AndroidDecodeCheckTest, compiled into the androidTest APK (run on the Fold in 02-12)"
affects: [02-12, 02-14, 02-18]

actuals:
  tokens: 7342
  tasks: 2
  commits: 2
plan_head_before: e8e609e5896b6daf7f02c27bbd45af94280ee6be

tech-stack:
  added:
    - "androidx.media3:media3-exoplayer and media3-session 1.11.1 on :androidApp (catalog entries and THIRD_PARTY.md row already present; Licensee passes)"
  patterns:
    - "The UI never owns the engine on Android: AndroidPlayer is a disposable MediaController; closing it leaves the service playing, and a new AndroidPlayer reads the live state on connection"
    - "Codec routing is asserted per codec on the device: the player's selected track MIME and the decode check's extractor MIME (audio/opus vs audio/vorbis inside Ogg)"

key-files:
  created:
    - androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheck.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/player/PlayerStateMappingTest.kt
    - androidApp/src/androidTest/kotlin/com/markxailabs/markora/player/PlaybackServiceTest.kt
    - androidApp/src/androidTest/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheckTest.kt
  modified:
    - androidApp/build.gradle.kts
    - androidApp/src/main/AndroidManifest.xml

key-decisions:
  - "AndroidPlayer takes only a Context (the plan said (context, scope)): all controller work runs on a main-looper Handler, so a scope would be unused. 02-12 constructs AndroidPlayer(context)"
  - "AndroidDecodeCheck takes no Context (the plan said (context)): MediaExtractor.setDataSource(path) needs none. 02-12 constructs AndroidDecodeCheck()"
  - "mapExoState returns Pair<PlayerStatus, PlayerError?>: the plan's behaviour pairs a status with an error (ERROR/UNSUPPORTED_FORMAT) from one call"
  - "Exported service kept on Media3's default controller trust model (T-02-09-2 accept): verified in the 1.11.1 bytecode that untrusted controllers get DEFAULT_UNTRUSTED_PLAYER_COMMANDS (read-only); only this app, the system and notification listeners get transport and media-item commands. Lint ExportedService suppressed on that one element with the reason in the manifest comment"
  - "load() stops the controller before setMediaItem + prepare so the controller always masks to BUFFERING, then suspends until the state leaves LOADING (READY maps to PAUSED, or ERROR), matching DesktopPlayer's 'load returns ready' contract"

patterns-established:
  - "Android media engines live in androidApp only (C-02); shared code sees them through Player and AudioDecodeCheck"

requirements-completed: []

coverage:
  - id: D1
    description: "State/error mapping and clamps behind AndroidPlayer (status per Media3 state, error codes to PlayerError, 0.75x-2x range, skip clamp)"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "androidApp/src/test/.../player/PlayerStateMappingTest.kt (7 cases, 0 failures, scripts/gw :androidApp:testDebugUnitTest)"
        status: pass
    human_judgment: false
  - id: D2
    description: "Merged debug manifest has the mediaPlayback service and no android:process; no other foreground service"
    requirement: SYNC-04
    verification:
      - kind: other
        ref: "Task 1 gate grep over androidApp/build/intermediates merged_manifest (exit 0); merged main manifest services: PlaybackService (mediaPlayback) and Room's MultiInstanceInvalidationService (not foreground)"
        status: pass
    human_judgment: false
  - id: D3
    description: "Device suites compile into the androidTest APK with the fixtures as assets"
    requirement: SYNC-04
    verification:
      - kind: other
        ref: "Task 2 gate: assembleDebugAndroidTest + unzip -l shows assets/opus.ogg and all 16 fixture files"
        status: pass
    human_judgment: false
  - id: D4
    description: "On the Fold: 9 positives play through ExoPlayer with duration 5000 +/- 100 ms, 5 seeks within 100 ms, play to ENDED, per-codec MIME (Opus vs Vorbis); playback survives Activity recreation; decode check Playable for 9 positives with per-codec MIME, text/empty Unplayable, other negatives no crash"
    requirement: SYNC-04
    verification:
      - kind: e2e
        ref: "PlaybackServiceTest, AndroidDecodeCheckTest via adb install -r -t + am instrument in 02-12"
        status: unknown
    human_judgment: true
    rationale: "No device is attached to this session. Built and packaged only; never run here. 02-12 runs them on the Fold."
  - id: D5
    description: "Phase PR full CI lane (secrets, build, desktop-macos) green on a head containing this plan (hub files: androidApp/build.gradle.kts, AndroidManifest.xml)"
    requirement: SYNC-04
    verification:
      - kind: ci
        ref: "gh run list --commit <phase head> (MARKXAILABS/markora-voice-analyzer#3)"
        status: unknown
    human_judgment: true
    rationale: "Pending CI: the orchestrator pushes after this plan returns; done_requires_ci_gate: true."

duration: 15min
completed: 2026-12-05
status: complete
---

# Phase 02 Plan 09: Android playback (Media3 MediaSessionService) and the Android decode check Summary

**Android playback now runs in a Media3 MediaSessionService that owns one ExoPlayer 1.11.1 (MP3 index seeking, speech audio attributes, audio focus). AndroidPlayer implements the frozen Player interface through a MediaController, so folding the phone never stops audio. AndroidDecodeCheck test-decodes imports headlessly with MediaExtractor and MediaCodec. Both build, lint and unit-test clean. The two device suites are packaged for the Fold run in 02-12, and they prove Opus and Vorbis routing inside Ogg separately.**

## Performance

- **Duration:** about 15 min
- **Started:** 2026-12-05T17:20:30Z (HEAD e8e609e)
- **Completed:** 2026-12-05T17:32:00Z
- **Tasks:** 2 of 2
- **Files:** 6 created, 2 modified

## Accomplishments

- `PlaybackService`: one ExoPlayer with `DefaultMediaSourceFactory(this, DefaultExtractorsFactory().setMp3ExtractorFlags(FLAG_ENABLE_INDEX_SEEKING))`, `USAGE_MEDIA` / `AUDIO_CONTENT_TYPE_SPEECH`, `handleAudioFocus = true`, one `MediaSession`, both released in `onDestroy`.
- `AndroidPlayer(context)`: a `MediaController` built against `SessionToken(ComponentName(context, PlaybackService::class.java))` on the main looper. Controls can be called from any thread and run on main. State comes from the controller's snapshot on every `onEvents`, plus a 250 ms ticker while playing. `close()` releases only the controller, so playback carries on through a fold. A new `AndroidPlayer` refreshes from the live session as soon as it connects.
- Pure `mapExoState`, `clampSpeed` and `clampSkip` (top-level, JVM-tested). The error mapping is:
  - `IO_FILE_NOT_FOUND` → `FILE_MISSING`
  - `PARSING_CONTAINER_UNSUPPORTED`, `DECODING_FORMAT_UNSUPPORTED` or `DECODING_FORMAT_EXCEEDS_CAPABILITIES` → `UNSUPPORTED_FORMAT`
  - the 5xxx audio-track block → `OUTPUT_UNAVAILABLE`
  - anything else → `DECODE_FAILED`
- `AndroidDecodeCheck()`: selects the first `audio/` track, or returns `Unplayable("no audio track")`. A decoder that cannot be created or configured returns `Unplayable("unsupported codec")`. It decodes the first 2 s, then after `seekTo(duration - 1 s, SEEK_TO_PREVIOUS_SYNC)` it decodes to the end. An exception or a window with zero output returns `Unplayable("decode failed")`, and a codec that stops answering hits a 10 s deadline per window. Duration comes from `KEY_DURATION` (µs → ms). The check runs on `Dispatchers.IO`, releases the codec and extractor in `finally`, and logs only `decodecheck ext=… outcome=…`.
- Manifest: the exported `mediaPlayback` service with the `MediaSessionService` intent filter, plus `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. There is no `android:process`.
- `androidTest` assets come from `fixtures/audio`. All 16 files are in the test APK.

## Device suites (for 02-12)

- The Gradle connected task is **`:androidApp:connectedDebugAndroidTest`**, as this plan's acceptance criterion requires it to be named. **Do not run it on the operator's Fold:** it uninstalls the app and its vault afterwards. 02-12 already plans the safe path (T-02-12-4): `scripts/gw :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest`, `adb install -r -t` for both APKs, then `adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner`.
- `PlaybackServiceTest` has 2 cases:
  - `everyPositiveFixtureLoadsSeeksAndPlaysToTheEnd`, for each of the 9 positives:
    - status `PAUSED` with duration 5000 ± 100 ms
    - `trackMime` equals the expected codec (`audio/opus` for both Opus files, `audio/vorbis` for `vorbis.ogg`, `audio/mpeg`, `audio/mp4a-latm`, `audio/alac`, `audio/raw`)
    - 5 seeks, each settled within 100 ms
    - play from 4.5 s reaches `ENDED`
  - `survivesActivityRecreation`: plays `opus.ogg` at 0.75×, then `ActivityScenario.recreate()` and close the first player. A second player joins as `PLAYING`, and its position advances by at least 400 ms over 800 ms.
- `AndroidDecodeCheckTest` has 3 cases:
  - the 9 positives are `Playable` at 5000 ± 100 ms with the expected extractor MIME (Opus and Vorbis checked separately)
  - `text.mp3` and `empty.mp3` are `Unplayable`
  - `truncated.mp3`, `native.flac`, `mp3-in.wav` and `adts.aac` return without crashing
  - every outcome prints `DECODECHECK <name> <result> mime=<mime>`

## Task Commits

1. **Task 1 (tracer): Player → MediaController → PlaybackService (ExoPlayer), state mapping:** `dd636ae` (feat)
2. **Task 2: AndroidDecodeCheck and its device suite:** `bdcefea` (feat)

## Verification (re-run in this session)

- Task 1 gate, run verbatim: exit 0, both before and after the manifest `tools:ignore` edit. Unit results:
  - `PlayerStateMappingTest`: 7 tests, 0 failures
  - `ImportCopierTest`: 14 tests, 0 failures
  - `HostApiTest`: 1 test, 0 failures
- The merged manifest has the mediaPlayback service and no `android:process`.
- Task 2 gate, run verbatim: exit 0. The androidTest APK contains `assets/opus.ogg` and all 16 fixtures.
- `lintDebug`: 0 errors. The only warnings left are the 2 that were already there (`DataExtractionRules`, `MissingApplicationIcon`).
- `scripts/gw :androidApp:licensee`: passes (Media3 and its transitive dependencies are Apache-2.0 or already allowed).
- Full `scripts/gw check :androidApp:assembleDebug`: `BUILD SUCCESSFUL`, `EXIT=0`. Gradle reran the androidApp tasks. It reused the `:shared` and `:desktopApp` test tasks as up-to-date, because their inputs did not change in this plan. Their results are 190 + 51 tests with 0 failures and 0 skipped. The androidApp unit run is 22 tests with 0 failures.
- `scripts/privacy-scan.sh`: hits=0. `scripts/no-delete-scan.sh`: ok (9 allowed, 0 pending).
- **Not run here:** both device suites (no device attached; 02-12), and phase PR CI (pending CI; the orchestrator pushes).

## Tracer feedback gate

The automated `<verify>` ran end to end and passed after the Task 1 commit work and before Task 2. The tracer was verified end to end before expanding.

## Deviations from Plan

### Auto-fixed Issues

None. No bugs were found in existing code.

### Plan adjustments (no behaviour lost)

**1. Constructor signatures are smaller than the plan text**
- **What changed:** `AndroidPlayer(context)` has no `scope`, and `AndroidDecodeCheck()` has no `context`. Neither parameter would be used: the player hops to a main-looper `Handler`, and `MediaExtractor.setDataSource(path)` needs no Context.
- **Effect on 02-12:** its AndroidPlatform constructs them with these signatures.

**2. `mapExoState` returns a `Pair<PlayerStatus, PlayerError?>`**
- **Why:** the behaviour block expects a status and an error from one call (for example "ERROR/UNSUPPORTED_FORMAT").

**3. Codec-route observability was added**
- **What was added:** `AndroidPlayer.trackMime` and `AndroidDecodeCheck.lastMime`, which mirror 02-05's `DesktopPlayer.decodePath`.
- **Why:** the device suites assert Opus and Vorbis inside Ogg separately, as the orchestrator directed. 02-18 relies on `AndroidDecodeCheckTest` for the per-codec proof on Android.

**4. The device suites check more than the plan asked**
- `PlaybackServiceTest` also plays from the last seek to `ENDED`.
- `AndroidDecodeCheckTest` asserts `Unplayable` for `text.mp3` and `empty.mp3`, and also runs `mp3-in.wav` and `adts.aac` without crashing.

**5. Lint `ExportedService` is suppressed on the playback service only**
- **Why:** this is the accepted threat T-02-09-2, and the reason is in the manifest comment.
- **How it was checked:** the Media3 1.11.1 bytecode shows `AcceptedResultBuilder(session, controller)` gives untrusted controllers `DEFAULT_UNTRUSTED_PLAYER_COMMANDS` (read-only commands only).

**6. Naming the connected task, with a warning**
- **The conflict:** this plan's acceptance criterion asks the SUMMARY to name `:androidApp:connectedDebugAndroidTest`, but 02-12 forbids running it on the phone (T-02-12-4).
- **What was done:** both are recorded above, so 02-12 keeps its `am instrument` path.

## Known Stubs

None.

## Threat Flags

None beyond the plan's threat model. The exported session service is T-02-09-2. The headless MediaCodec parse of import bytes is T-02-09-1, mitigated: exceptions map to `Unplayable`, a deadline applies to each window, and resources are released in `finally`.

## Issues Encountered

None.

## Next Phase Readiness

- 02-12 can wire `AndroidPlayer(context)` and `AndroidDecodeCheck()` into AndroidPlatform and run both suites on the Fold.
- Still open on device: real durations from `KEY_DURATION` for Opus/VBR MP3/ALAC/float WAV, and Media3's foreground start when playback begins from the background. The suites are written to catch either problem.

## Self-Check: PASSED

- All 6 created files are on disk.
- Commits `dd636ae` and `bdcefea` are in `git log`.
