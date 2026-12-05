---
phase: 01-proof-gates-and-scaffold
plan: 07
subsystem: storage-search-spike
status: complete
tags: [room3, ksp, fts5, trigram, sqlite-bundled, spike, device-test, stt-03]
requires:
  - 01-04 (scripts/gw, version catalog with room3/sqlite/ksp entries, :shared module)
  - 01-06 (androidApp consumes :shared; check runs its lint and unit tests)
provides:
  - "com.markxailabs.markora.spike: SpikeSegmentFts (@Fts5 TOKENIZER_TRIGRAM), SpikeDao (suspend match/like), SpikeDatabase, expect SpikeDatabaseConstructor"
  - "TrigramChecks (commonTest, 9 tests a-i), TrigramJvmTest (jvmTest), TrigramDeviceTest (androidDeviceTest)"
  - "evidence/raw/S-fts-jvm.md: SPIKE S2 fts5-trigram (jvm): GO"
  - "Device-test tasks: :shared:compileAndroidDeviceTest, :shared:assembleAndroidDeviceTest, :shared:connectedAndroidDeviceTest"
affects: [01-13 Fold run of TrigramDeviceTest and G4 S2 line, 01-14 CI (check now runs TrigramJvmTest), 01-11 Licensee (room3/sqlite-bundled now in :shared runtime), Phase 2 real schema, Phase 6 query layer]
tech-stack:
  added:
    - KSP 2.3.14 on :shared (pairs with Kotlin 2.4.21; proven by kspKotlinJvm and kspAndroidMain)
    - androidx.room3 room3-runtime 3.0.3 + room3-compiler 3.0.3 (kspJvm, kspAndroid)
    - androidx.sqlite sqlite-bundled 2.7.1 (SQLite 3.50.1, ENABLE_FTS5)
    - kotlinx-coroutines-test 1.11.0, kotlin-test (commonTest)
    - androidx.test runner 1.7.0, ext-junit 1.3.0 (androidDeviceTest)
  patterns:
    - "One commonTest test body (abstract class) with per-platform runners that only build the DB"
    - "Raw SQL from tests via useReaderConnection { usePrepared(sql) { step() } } (no @RawQuery)"
    - "Per-target KSP configurations (kspJvm/kspAndroid); no Room Gradle plugin, exportSchema = false"
key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/spike/SpikeDatabase.kt
    - shared/src/commonTest/kotlin/com/markxailabs/markora/spike/TrigramChecks.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/spike/TrigramJvmTest.kt
    - shared/src/androidDeviceTest/kotlin/com/markxailabs/markora/spike/TrigramDeviceTest.kt
    - .planning/phases/01-proof-gates-and-scaffold/evidence/raw/S-fts-jvm.md
  modified:
    - shared/build.gradle.kts
decisions:
  - "KSP 2.3.14 + Kotlin 2.4.21 + Room 3.0.3 pairing works as catalogued; no fallback needed (D-16)"
  - "Room's compile-time verifier accepts the trigram tokenizer: no @SkipQueryVerification"
  - "EXPLAIN QUERY PLAN and compile_options read through useReaderConnection in the test, not a @RawQuery DAO method"
  - "CMP 1.13.0's copyAndroidDeviceTestComposeResourcesToAndroidAssets is disabled in :shared (unwired outputDirectory upstream; no composeResources/ here)"
metrics:
  duration: ~25 min
  completed: 2026-12-02
plan_head_before: 10a56e227b0055e140c084b5204454e2094d0461
actuals:
  tokens: 3700
  tasks: 2
  commits: 3
---

# Phase 1 Plan 07: Room 3 FTS5 trigram search spike Summary

Room 3.0.3 compiles an `@Fts5(tokenizer = TOKENIZER_TRIGRAM)` entity through KSP 2.3.14 for both the JVM and Android targets. On the bundled SQLite (3.50.1, `ENABLE_FTS5`), Latin, Devanagari and mixed-script keyword search passes checks a-e and i on the desktop JVM, so **SPIKE S2 (jvm) is GO**. The three known limits (f, g, h) are pinned as asserted tests. The identical 9-check body is compiled into the `:shared` Android device-test APK, ready for the Fold run in 01-13.

## Tasks

| Task | Name | Commit | Result |
|---|---|---|---|
| 1 (tracer) | FTS5 trigram entity to jvmTest assertions to evidence | `d76f9d0` (code), `ffca4eb` (evidence) | Gate exit 0; 9/9, 0 failures |
| 2 (auto) | Device runner compiled into the Android device-test APK | `5ab1cbc` | Gate exit 0 (after a Rule 3 fix) |

`⚡ Tracer verified end-to-end — expanding`: auto mode. Task 1's gate passed before Task 2 started, and both gates were re-run on the final committed tree (exit 0 each).

## Measured facts (JVM, BundledSQLiteDriver; from `evidence/raw/S-fts-jvm.md`)

| Check | Query | Result | Status |
|---|---|---|---|
| a | `MATCH 'phone'` | [1, 3, 4] | pass |
| b | `MATCH 'PHONE'` | [1, 3, 4] | pass |
| c | `MATCH 'मीटिंग'` | [2] | pass |
| d | `MATCH 'बजट'` | [2] | pass |
| e | `MATCH 'number'` | [1, 3, 4] | pass |
| f | `MATCH 'हो'` (2 codepoints) | [] | pinned limit |
| g | `LIKE '%है%'` | [3], plan `SCAN SpikeSegmentFts VIRTUAL TABLE INDEX 64:L0` | pinned fallback |
| h | `MATCH 'mera'` | [4], Devanagari row 3 not hit | pinned limit |
| i | `sqlite_version()`, `pragma compile_options` | 3.50.1; `ENABLE_FTS5` present (52 options) | pass |

## Device-test task names (for 01-13)

From `scripts/gw -q :shared:tasks --all`:
- compile: `:shared:compileAndroidDeviceTest`
- assemble: `:shared:assembleAndroidDeviceTest` → `shared/build/outputs/apk/androidTest/shared-androidTest.apk`
- **connected (01-13 runs this on the Fold): `:shared:connectedAndroidDeviceTest`**
- Instrumentation: `com.markxailabs.markora.shared.test/androidx.test.runner.AndroidJUnitRunner` (from `apkanalyzer manifest print`).

## Verification (run in this session, exit codes captured)

Both plan gates were run verbatim from script files (the sandbox refuses long inline commands).

- **Task 1 gate: exit 0.** `TEST-…TrigramJvmTest.xml`: tests=9, failures=0, errors=0. It holds `FTS-FACT f:`, `g:`, `h:` and `i: …ENABLE_FTS5…`. Line 1 of `S-fts-jvm.md` matches the `SPIKE S2 fts5-trigram (jvm): GO — ` pattern.
- **Evidence capture.** `tools/evidence.sh` was run three times, each exit 0: the test run, the FTS-FACT grep and the `<testsuite` totals. The run used `--rerun` (see Deviations) at git `d76f9d0`. The verdict line was prepended after the run, from its result. The blocks themselves are unedited.
- **The tests can fail.** Planted mutation: tokenizer `TOKENIZER_TRIGRAM` → `TOKENIZER_UNICODE61`. `:shared:jvmTest` exited 1, with `f_underThreeCodepoints` failing (`expected:<[]> but was:<[2, 3]>`). Reverted with `git checkout -- <file>` and re-run green.
- **Task 2 gate: exit 0.** The first run exited 1 (`copyAndroidDeviceTestComposeResourcesToAndroidAssets`: `outputDirectory` not set); after the fix below it passed. `:shared:tasks --all` lists `connectedAndroidDeviceTest`, and `assembleAndroidDeviceTest` built.
- **APK contents** (`apkanalyzer`):
  - `TrigramChecks` with all 9 methods `a_phone` … `i_fts5CompiledIn`, plus `TrigramDeviceTest`.
  - The KSP-generated `SpikeDatabase_Impl`, `SpikeDao_Impl` and `SpikeDatabaseConstructor`.
  - `lib/arm64-v8a/libsqliteJni.so` (bundled SQLite for the Fold), plus armeabi-v7a, x86 and x86_64.
- **Device-side test discovery risk ruled out.** `javap -v` on the deviceTest `TrigramChecks.class` shows every one of the 9 methods annotated with `Lorg/junit/Test;`. So `kotlin.test.Test` resolves to JUnit4 in the device variant, and AndroidJUnitRunner will find them.
- **Regression: `scripts/gw check` exit 0.** It ran `:shared:jvmTest` (Trigram 9/9, ConsentScreen 2/2), `:desktopApp:jvmTest`, `:androidApp:testDebugUnitTest`, `:androidApp:lintDebug` and `APP-NAME-SCAN: clean`. Room and sqlite-bundled now reach the Android app and desktop runtime through `:shared`, and nothing broke.
- **Commit hooks** on all 3 commits: gitleaks, detect-secrets and large-file Passed; no-audio Skipped.

## Not verified here

- **The device run on the Fold:** MEASUREMENT UNAVAILABLE. It needs the Fold attached and `scripts/gw :shared:connectedAndroidDeviceTest`; 01-13 owns it. The S2 GO above is **JVM-only**. D-24's GO needs both targets, so the G4 S2 line must wait for 01-13.
- **CI:** not run here. 01-14 owns it. `check` now includes `TrigramJvmTest`, and the sqlite-bundled JVM jar ships a `linux_x64` native (RESEARCH Pattern 4), so CI Linux should run it.

## Findings for later phases

- **The D-24 corpus barely separates trigram from the default tokenizer.** Under the unicode61 mutation, only f failed. Checks a-e, g and h passed too, because every MATCH query is a whole word. The spike proves that FTS5 works on the bundled driver across scripts. It does not prove trigram's substring advantage (for example `MATCH 'ीटिं'` or `MATCH 'umbe'`). Phase 6 should add a substring check when it designs the real query layer. Not added here: the plan fixes the checks at a-i.
- **unicode61 splits Devanagari inside words.** Under unicode61, `MATCH 'हो'` hit rows 2 and 3. That is consistent with the matras being treated as separators, which is the "mangles Devanagari" risk the stack notes flag. Trigram does not have that behaviour.
- **g's query plan shows FTS5 taking the LIKE constraint** (`INDEX 64:L0`) even for a 2-codepoint pattern; the row result is still correct. Phase 6 should measure the `LIKE` cost at real corpus sizes before routing every short term to it.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 3 - Blocking] CMP 1.13.0 device-test resource copy task fails validation**
- **Found during:** Task 2 gate, first run.
- **Issue:** the Compose resources plugin creates `copyAndroidDeviceTestComposeResourcesToAndroidAssets` for the Android-KMP library device-test variant. It never wires that task's `outputDirectory`, because the plugin sets it through `componentSources.assets?.…` and this component has no `assets` source. So every device-test build fails with `Value not set`. The same root cause is documented upstream in skydoves/Cloudy PR #139.
- **Fix:** disable that one task by name in `shared/build.gradle.kts`. `:shared` has no `composeResources/` directory (find count 0), so the task had nothing to copy. A skipped task is not validated. The gate then passed and `packageAndroidDeviceTest` built.
- **Commit:** `5ab1cbc`.
- **Ceiling:** if `:shared` ever adds `composeResources/` that device tests need, this disable must be replaced by a real output wiring or an upstream fix.

**2. [Evidence integrity] `--rerun` added to the evidence run command**
- The plan's evidence command is `scripts/gw :shared:jvmTest --tests '*TrigramJvmTest*'`. With the build cache on and inputs unchanged after the code commit, that would have restored a cached result instead of running the tests.
- `--rerun` forces the test task to execute, so the evidence block records a real run against the committed SHA `d76f9d0`. The plan's verify gate itself was run verbatim, without `--rerun`.
- A third evidence block, the `<testsuite` totals, was added so the 9/0 count sits in the evidence file.

**3. [Ledger] Commit ledger kept in memory, not on disk**
- The sandbox refused the compound git command that writes `gsd-plan-head-before-01-07` into the git dir.
- The base comes from the orchestrator's verified spawn SHA `10a56e227b0055e140c084b5204454e2094d0461`. `commits: 3` was measured with `git rev-list --count 10a56e2..HEAD`.

### Not added (ponytail)

- `-Xexpect-actual-classes`: the Beta warning for Room's `expect object SpikeDatabaseConstructor` is left in place. It is a warning only, and Phase 2 replaces `spike/` anyway.

## Known Stubs

None. `SpikeDatabase` is a deliberate in-memory spike (D-24) that Phase 2 deletes or replaces, not a stub that feeds any UI.

## Threat Flags

None beyond the plan's threat model.
- T-07-02: the corpus is the four synthetic D-24 strings in test source only.
- T-07-03: check i asserts `ENABLE_FTS5` on every run.
- T-07-01: queries are bound parameters on fixed literals.

## Self-Check: PASSED

- All 6 key files exist in the tree at HEAD (`git ls-files`).
- Commits `d76f9d0`, `ffca4eb` and `5ab1cbc` are in `git log`.
