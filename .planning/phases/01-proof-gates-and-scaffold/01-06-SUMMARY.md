---
phase: 01-proof-gates-and-scaffold
plan: 06
subsystem: android-app
status: complete
tags: [android, agp9, consent, share-target, import, anthropic-sdk, spike, legal-01]
requires:
  - 01-04 (scripts/gw, version catalog, :shared App/CONSENT_VERSION, AppConfig.APP_NAME)
provides:
  - ":androidApp (AGP 9 built-in Kotlin): id com.markxailabs.markora, launcher label = APP_NAME"
  - "MainActivity: consent-v1 marker, CONSENT_SHOWN v1 log, ACTION_SEND audio/* import"
  - "ImportCopier.safeExt / copyAndHash (copy-while-hashing into filesDir/import/<sha256>.<ext>)"
  - "AnthropicSdkSpikeTest (okhttpIs5, streamingArrivesInPieces, structuredOutputParses, cacheReadOnSecondCall, opusSmoke)"
  - "scripts/run-sdk-spike.sh (C-04 device runner, prints KEY-PREFIX-IN-LOGCAT: <n>)"
affects: [01-11 Licensee (androidApp is now a module), 01-13 Fold first launch + SDK spike run, 01-14 CI (check now runs androidApp lint + unit tests, P8), 01-15 S4 import run]
tech-stack:
  added:
    - androidx.activity:activity-compose 1.13.0 (implementation)
    - junit 4.13.2 (testImplementation)
    - anthropic-java 3.16.0, ktor-client-okhttp 3.6.2, kotlinx-serialization-json 1.13.0, androidx.test runner 1.7.0, ext-junit 1.3.0, kotlinx-coroutines-test 1.11.0 (androidTestImplementation only)
  patterns:
    - "Untrusted share input: content-hash file name, extension whitelist [a-z0-9]{1,5}, display name never used as a path or logged"
    - "Config-change safe intent handling: savedInstanceState flag so a fold/unfold recreation does not re-import"
    - "Secrets cross to the device only as an am instrument argument read from the Keychain inside the runner"
key-files:
  created:
    - androidApp/build.gradle.kts
    - androidApp/src/main/AndroidManifest.xml
    - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt
    - androidApp/src/androidTest/kotlin/com/markxailabs/markora/spike/AnthropicSdkSpikeTest.kt
    - scripts/run-sdk-spike.sh
  modified:
    - settings.gradle.kts
    - shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt
decisions:
  - "Shared App applies Modifier.safeDrawingPadding(): edge-to-edge is enforced at targetSdk 37, so insets are handled once in the shared UI (zero on desktop)"
  - "Activity theme is the platform Theme.Material.Light.NoActionBar (no AppCompat dependency, no action bar over the Compose UI)"
  - "allowBackup=false: imported audio and the consent marker stay out of Android cloud backup"
  - "A sender-supplied MIME that is not a plain type/subtype token is logged as mime=unknown (log-line integrity)"
  - "structuredOutputParses asserts the SDK's Jackson-typed result equals a kotlinx decode of rawMessage's JSON (D-23 literally)"
metrics:
  duration: ~40 min
  completed: 2026-12-02
plan_head_before: 3b6ebbde6c28506432986f92994f39e32b66628f
actuals:
  tokens: 5650
  tasks: 3
  commits: 4
---

# Phase 1 Plan 06: Android app with shared consent, share-target import and the SDK device spike Summary

The Android half of the walking skeleton now builds and lints. `:androidApp` (id `com.markxailabs.markora`, launcher label taken from `APP_NAME`) shows the shared v1 consent notice before anything else and records acceptance in `filesDir/consent-v1`. It accepts shared audio files, copying each into `filesDir/import/<sha256>.<ext>` while hashing it, and logs only MIME, byte count and SHA-256. The Anthropic SDK device spike compiles against anthropic-java 3.16.0 with OkHttp 5.5.1 resolved, in the androidTest APK only, and its Keychain-fed runner is ready for the Fold in 01-13.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | Android app shows the shared consent notice | `208f522` | Gate exit 0 |
| 2 (auto, tdd) RED | Failing ImportCopier tests | `716b7b1` | 10/10 fail; `check tdd-red-evidence` = RED_EVIDENCE_OK |
| 2 (auto, tdd) GREEN | Share-target import with copy-while-hashing | `e4d9b05` | Gate exit 0; 10/10 pass |
| 3 (auto) | Anthropic SDK device spike and its runner | `6b727f8` | Gate exit 0 |

`⚡ Tracer verified end-to-end — expanding`: auto mode. Task 1's gate passed, and it was re-run after the Task 2 source change (exit 0, lint re-analysed the new MainActivity).

## Verification (run in this session, exit codes captured)

Each plan `<automated>` gate was run verbatim from a script file (the sandbox refuses long inline commands).

- **Task 1 gate: exit 0** (run twice: after Task 1, and after Task 2's MainActivity change).
  - `aapt2 dump badging` shows `package: name='com.markxailabs.markora'` and `application-label:'<APP_NAME value>'`.
  - With `APP_NAME=Foo`, the merged debug manifest carries `android:label="Foo"`.
  - `lintDebug`: 0 errors and 2 warnings, `DataExtractionRules` and `MissingApplicationIcon` (see Deferred). No `lint.xml` and no baseline.
- **Task 2 gate: exit 0.** `TEST-…ImportCopierTest.xml` reports tests=10, failures=0, errors=0.
  - The display-name/IMPORT_OK same-line check found nothing.
- **Task 2 RED evidence.** `scripts/gw :androidApp:testDebugUnitTest` against a signature-only stub exited 1, with 10/10 failing.
  - The target `copyOfAbcIsNamedByItsSha256` failed on an assertion: `expected:<3> but was:<-1>`.
  - The JUnit XML was converted mechanically to TAP, and `gsd_run check tdd-red-evidence` returned `RED_EVIDENCE_OK`.
  - One non-target test, `identicalContentTwiceLeavesOneFile`, failed with an NPE: the stub never created the directory.
- **Task 3 gate: exit 0.**
  - `bash -n` passes, and the runner has no `set -x` or `echo…KEY` line.
  - `assembleDebugAndroidTest` succeeds.
  - `debugAndroidTestRuntimeClasspath` shows `com.squareup.okhttp3:okhttp:4.12.0 -> 5.5.1` (redirected to `okhttp-android:5.5.1`).
  - `debugRuntimeClasspath` has no `com.anthropic:` or `io.ktor:` entry.
  - **Non-vacuity check:** the same `debugRuntimeClasspath` output lists `project :shared` and `activity-compose` (4 matching lines) and has 0 `com.anthropic`, `io.ktor` or `okhttp` lines.
- **SDK surface, checked against the jar with javap.**
  - `MessageCreateParams.Builder.outputConfig(Class)` delegates to `StructuredMessageCreateParams.Builder`, which rebuilds from `currentOutputConfig().toBuilder()`. So the structured Haiku call keeps `effort=LOW`.
  - `StructuredMessage.rawMessage` exists, which makes the kotlinx decode of the raw JSON possible.
- **Runner, offline checks.** No adb device was attached (`adb devices` count 0, checked first).
  - `scripts/run-sdk-spike.sh` printed `MISSING: exactly one adb device (found 0)` and exited 1, before any Keychain read.
  - Its runner-discovery awk picked `com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner` out of a two-line sample.
  - Its SPIKE-line grep matched a threadtime-format sample line.
- **Regression checks.** These ran after the shared `App.kt` change:
  - `:shared:jvmTest`: `ConsentScreenTest` 2/2.
  - `:desktopApp:jvmTest`: `ConsentMarkerTest` 4/4.
  - `:appNameScan`: `APP-NAME-SCAN: clean`.
  - A final `lintDebug :appNameScan :androidApp:testDebugUnitTest` run: rc=0.
- **Commit hooks** on all 4 commits: gitleaks, detect-secrets and large-file Passed; no-audio Skipped (no audio staged).
  - The FIPS 180-2 "abc" vector in `ImportCopierTest` carries `// pragma: allowlist secret` (C-01).

## Not verified here (device-only)

- **SDK spike run on the Fold:** MEASUREMENT UNAVAILABLE. It needs the Fold attached, the `holo-anthropic` Keychain item and `scripts/run-sdk-spike.sh`, and it is owned by 01-13. No key was read and no API call was made in this plan. Still unproven, and only the device run can prove them:
  - the runtime behaviour of each spike: deltas ≥ 2, the Jackson schema generation for the Kotlin `SpikeOut`, the cache read > 0, the Opus smoke call;
  - that OkHttp 5 works under anthropic-java 3.16.0 at runtime.
- **First launch and share import on the Fold:** MEASUREMENT UNAVAILABLE. Not observed on the device:
  - the `CONSENT_SHOWN v1` log;
  - consent-v1 being created only on accept;
  - a share arriving before consent being held until accept;
  - the `IMPORT_OK` line with real MIME types and a recreation not re-importing.

  The code paths and the unit-tested copier are in place. 01-13 (first launch) and 01-15 (S4 import with a Plaud-exported MP3) own these runs.
- **CI:** not run. 01-14 owns it. Note P8: `check` now includes `:androidApp` lint and unit tests.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 2 - Missing critical functionality] The shared UI ignored window insets under enforced edge-to-edge**
- **Found during:** Task 1.
- **Issue:** the plan asks for edge-to-edge, and targetSdk 37 enforces it anyway. But `App` (`:shared`) applied no insets, so the notice text and the "I understand" button would sit under the status, navigation or cutout areas on the Fold.
- **Fix:** `App` wraps its content in `Box(Modifier.safeDrawingPadding())`. Insets are zero on desktop, and the desktop tests stay green.
- **Files modified:** `shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt` (outside the plan's `files_modified` list; no sibling plan in this wave touches it).
- **Commit:** `208f522`.

**2. [Rule 2 - Correctness] A fold or unfold recreation would re-import the same share**
- **Found during:** Task 2.
- **Issue:** a configuration change re-runs `onCreate` with the same intent, which would log `IMPORT_OK` again (the file itself is idempotent by hash). Folding and unfolding is routine on the target device.
- **Fix:** a `shareHandled` flag and `status` in `savedInstanceState`. A share still pending consent is rebuilt from the intent, and `onNewIntent` calls `setIntent`.
- **Commit:** `e4d9b05`.

**3. [Rule 2 - Security] Untrusted MIME and extension inputs**
- **MIME:** a sender-supplied MIME that is not a `type/subtype` token is logged as `unknown`. This prevents log-line injection into `IMPORT_OK`.
- **Extension:** `copyAndHash` re-checks the extension with `require` as well as `safeExt`; this is unit-tested (`copyRefusesUnsafeExtension`).
- **Theme and backup:** the manifest adds `android:theme="@android:style/Theme.Material.Light.NoActionBar"` (otherwise the default theme draws an action bar) and `allowBackup="false"`.
- **Commit:** `208f522`, `e4d9b05`.

**4. [Scope note] The runner is stricter than C-04's minimum**
- **Format check:** it validates the Keychain value's character set before passing it through `adb shell`, which the device re-parses. A failure prints no value.
- **Output check:** it withholds the instrumentation output if that output contains the key prefix, and counts that as a leak.
- **Output lines:** it prints the `SPIKE …` logcat lines along with the instrumentation result lines.
- **Variable name:** the variable is `api_key` and output lines use `printf`, so the gate's `echo[^#]*KEY` guard stays a real check.

### Deferred (not suppressed)

- **Lint warning `MissingApplicationIcon`:** no launcher icon yet. This is a product-UI item for a later phase.
- **Lint warning `DataExtractionRules`:** API 31+ wants `dataExtractionRules`. With `allowBackup=false`, cloud backup is already off; device-to-device transfer would still copy the app's data between the operator's own devices. That falls within the privacy constraint, but it should be decided explicitly in Phase 2 when real audio lands.
- **Known ceiling:** if the activity is destroyed mid-copy, the blocking copy still finishes and the file lands, but the `IMPORT_OK` line and the on-screen status for that share are lost. Re-sharing is idempotent. Phase 2 can move import into a WorkManager job if this matters.

## TDD Gate Compliance

RED `716b7b1` (`test(01-06)`, RED_EVIDENCE_OK) comes before GREEN `e4d9b05` (`feat(01-06)`). No refactor commit was needed.

## Known Stubs

None. The stub scan over the changed source files found no TODO, FIXME or placeholder; hits only in `build/` outputs.

## Threat Flags

None beyond the plan's threat model.
- T-06-01 and T-06-02 are mitigated and unit-tested.
- T-06-03 is mitigated in the runner: the Keychain read happens inside the script, the key goes only to `am instrument -e`, and the prefix count must be 0.
- The new exported surface (MainActivity with `SEND audio/*`) is T-06-06, accepted.

## Self-Check: PASSED

- All 9 key files exist in the worktree (7 created, 2 modified).
- Commits `208f522`, `716b7b1`, `e4d9b05` and `6b727f8` are in `git log`. `git rev-list --count 3b6ebbd..HEAD` = 4 before this SUMMARY commit.
