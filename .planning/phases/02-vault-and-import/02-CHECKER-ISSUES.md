# Phase 02 — Plan-checker issues log

## Iteration 1 — 2026-12-05

Verdict: ISSUES FOUND — 0 BLOCKER, 0 WARNING, 3 INFO (advisory). The checker reported that Dimensions 13–15 were spot-checked only: about 15 premises and 3 of 51 gates read, no per-plan startability walk, and the probe items not checked one by one. The orchestrator therefore did not accept this as a pass. Iteration 2 re-checks all 19 plans in full, split across three checkers by plan range.

```yaml
issues:
  - plan: "02-03"
    dimension: source_grounding
    severity: info
    description: "rt_lint MISSING-MENTION: `auth/OAuthPkceFlow.kt` (02-03-PLAN.md:78) is a 02-PATTERNS.md section label, not a file"
    fix_hint: "Label it as a PATTERNS.md section"
  - plan: "02-05"
    dimension: source_grounding
    severity: info
    description: "rt_lint MISSING-MENTION: `player/AudioToolboxPlayer.kt` (02-05-PLAN.md:92) is a 02-PATTERNS.md section label; the plan creates AudioToolboxDecoder.kt"
    fix_hint: "Label it as a PATTERNS.md section"
  - plan: "02-14"
    dimension: gate_soundness
    severity: info
    description: "SAF picker wiring is checked only by `grep -q 'OpenMultipleDocuments' MainActivity.kt` (02-14-PLAN.md:113); a comment satisfies it; 02-18 covers it on device"
    fix_hint: "Optionally add a unit or UI test asserting the launcher contract and MIME types"
```

## Iteration 2 — 2026-12-05 — checker C (plans 02-15..02-19 + whole-phase coverage)

Verdict: ISSUES FOUND — 3 BLOCKER, 5 WARNING, 2 INFO. Coverage: edge probe 8/8 represented, UI probe 53/53 represented, no silent drops.

```yaml
issues:
  - plan: "02-18"
    dimension: startability
    severity: blocker
    file: ".github/workflows/ci.yml (triggers: pull_request + push to main only); 02-18-PLAN.md 'gh workflow run'"
    description: "CI has no workflow_dispatch and does not run on branch pushes, so the red-proof branch starts no run. noDeleteScan is a Gradle task inside the 'Gradle check and debug APK' step, so FAILED_STEP is agent-typed. The planted line has no stated place inside a function."
    fix_hint: "e.g. a draft PR from redproof/no-delete-02 (never merged); capture `gh run view --log-failed | grep -c 'Task :noDeleteScan FAILED'` via evidence.sh"
  - plan: "02-18"
    dimension: gate_soundness
    severity: blocker
    file: "02-18-PLAN.md Task 2 <automated> (anchor: \"head -1 ... grep -q '^VERDICT: GO'\")"
    description: "The SC-2/SC-5 gates check only the agent-written verdict lines; the sqlite counts and secret counts are not parsed, and there is no playback evidence for the Drive file."
    fix_hint: "Parse the evidence.sh blocks for per-device counts >= 1 and secret counts = 0; capture a playback fact"
  - plan: "02-18"
    dimension: gate_soundness
    severity: blocker
    file: "02-18-PLAN.md Task 3 (anchor: '^RUN success head=[0-9a-f]{40}')"
    description: "Matches any earlier green run; the evidence push in step 5 can leave a red head behind a green gate. The 02-19 precondition is not gated either."
    fix_hint: "Last RUN line must equal `RUN success head=$(git rev-parse HEAD)`"
  - plan: "02-16"
    dimension: gate_soundness
    severity: warning
    file: "02-16-PLAN.md Task 2 (anchor: 'END{print v}')"
    description: "The last list_total can come from the 02-11/02-12 runs if the same-session capture is empty"
    fix_hint: "Scope to the 'SC-1 same-session' block and require exit=0"
  - plan: "02-16"
    dimension: startability
    severity: warning
    file: "02-16-PLAN.md Task 1 (anchor: 'Push and join CI per C-17')"
    description: "No CI run exists for a non-main push before the 02-18 PR"
    fix_hint: "State that the hub gate is satisfied by the 02-18 PR run"
  - plan: "02-19"
    dimension: context_compliance
    severity: warning
    file: "02-19-PLAN.md (anchor: '<auto_select>freeze-v1-now'); .planning/config.json mode yolo"
    description: "In yolo/auto_advance mode, auto_select can resolve the one-way merge decision without the operator"
    fix_hint: "Remove auto_select or mark the checkpoint never-auto"
  - plan: "02-15"
    dimension: source_grounding
    severity: warning
    file: "02-CONTRACTS.md C-14 (anchor: 'Mac `DesktopDriveAuth` (02-15)')"
    description: "The plan names the Mac class LoopbackDriveAuth; C-14 says DesktopDriveAuth"
    fix_hint: "Align one of them"
  - plan: "02-18"
    dimension: gate_soundness
    severity: warning
    file: "02-18-PLAN.md (anchor: '(agent-viewed)')"
    description: "The RENDER and FAILED_STEP lines are printf'd by the agent; the Fold has no measured render values"
    fix_hint: "Mark them ATTESTED in the README or gate on measured values"
  - plan: "02-17"
    dimension: task_completeness
    severity: info
    file: "02-17-PLAN.md (anchor: 'needsResolution')"
    description: "driveStateFor has no caller-context parameter"
    fix_hint: "Split into a mapping case and an Activity-wiring note"
  - plan: "02-15"
    dimension: source_grounding
    severity: info
    file: "02-15-PLAN.md (anchor: 'lines 300-325 spike')"
    description: "The spike section starts at D-spine.md:306; UI-SPEC:286 says '02-06 spike' (stale)"
    fix_hint: "Cite 306-325"
```

## Iteration 2 — 2026-12-05 — checker A (plans 02-01..02-07 + 02-CONTRACTS.md)

Verdict: ISSUES FOUND — 4 BLOCKER, 7 WARNING, 2 INFO. Ledger: 66 premises read at source (1 contradicted, 1 unverified); 20 gates read (5 pass in their broken world).

```yaml
issues:
  - {plan: "02-01", dimension: source_grounding, severity: blocker, task: 3, file: "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OggOpusReader.kt", anchor: "import org.concentus.OpusPacketInfo", description: "line 3 import + line 167 getNumSamples; Concentus is vendored in desktopApp; plan says content unchanged; C-02 owner map contradicts C-02 text", fix_hint: "local Opus TOC sample count; fix C-02 owner map"}
  - {plan: "02-04", dimension: startability, severity: blocker, task: 1, file: "02-04-PLAN.md", anchor: "quarantine-move 1", description: "registered marker count 1 vs 0 in existing VaultFs.kt → STALE, exit 1 under set -e", fix_hint: "register quarantine-move in Task 3"}
  - {plan: "02-04", dimension: context_compliance, severity: blocker, task: 3, file: "02-CONTRACTS.md", anchor: "Ogg: every page CRC passes", description: "OggOpusReader throws 'first packet is not OpusHead'; VaultVerify uses it for all Ogg, so valid Vorbis imports (D-16, C-11) are rejected", fix_hint: "CRC+EOS for any Ogg; OpusHead only for duration; add vorbis case"}
  - {plan: "02-07", dimension: startability, severity: blocker, task: 3, file: "02-07-PLAN.md", anchor: "forced S3 403 and a forced 500", description: "FakeS3 fault modes and 403 re-resolve are 02-04 scope (C-15); 02-07 is same wave and does not depend on 02-04", fix_hint: "depends_on 02-04 / wave 3, or drop the fault paths"}
  - {plan: "02-01", dimension: gate_soundness, severity: warning, file: "02-01-PLAN.md", anchor: "grep -q 'fetch-depth: 0'", description: "secrets job already has fetch-depth: 0; 02-05 '^\\s+uses:' skips '- uses:' lines; 02-01 and 02-03 git grep checks miss untracked files", fix_hint: "scope to the build job; '-?\\s*uses:'; --untracked"}
  - {plan: "02-04", dimension: contract, severity: warning, file: "02-CONTRACTS.md", anchor: "shared/src/*Main*/", description: "git ls-files with the trailing-slash pathspec returns 0 (vs 3/133 without)", fix_hint: "drop the slash; plant a case in shared"}
  - {plan: "02-01", dimension: startability, severity: warning, file: "02-01-PLAN.md", anchor: "JobDao.enqueue", description: "02-01 key_link uses it, but its DAO list omits it; 02-04 claims it", fix_hint: "list it in 02-01"}
  - {plan: "02-05", dimension: startability, severity: warning, file: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusPlayerTest.kt", anchor: "OpusCheck.measureSpeed", description: "lines 104 and 110 call OpusCheck.measureSeek/measureSpeed; the AudioCheck spec has no speed measure", fix_hint: "name where they live"}
  - {plan: "02-05", dimension: gate_soundness, severity: warning, task: 1, file: "02-05-PLAN.md", anchor: "ok=true' \"$E\")\" -ge 1", description: "spike gate passes with 1/8 and NO-GO", fix_hint: "require 8/8 GO or the recorded fallback"}
  - {plan: "02-05", dimension: startability, severity: warning, task: 3, file: ".github/workflows/ci.yml", anchor: "platforms;android-37.1", description: "UNVERIFIED: build job installs the platform explicitly; the planned macOS job does not", fix_hint: "copy the sdkmanager step"}
  - {plan: "02-04", dimension: contract, severity: warning, file: "02-CONTRACTS.md", anchor: "job DAMAGED UI state", description: "02-04 never names the JobOutcome for Rejected", fix_hint: "FAILED + VERIFY_FAILED, plus a test"}
  - {plan: "02-06", dimension: task_completeness, severity: info, file: "02-06-PLAN.md", anchor: "UNSUPPORTED_FORMAT", description: "the sniffer returns null for both NOT_AUDIO and UNSUPPORTED_FORMAT; AlreadyInLibrary should read audio_blob.firstRecordingId", fix_hint: "recognise FLAC/ADTS/RIFF-0x55 magic"}
  - {plan: "02-02", dimension: gate_soundness, severity: info, file: "02-02-PLAN.md", anchor: "grep -c 'ImageVector'", description: "imports and type lines also count", fix_hint: "count property definitions"}
```

## Iteration 2 — 2026-12-05 — checker B (plans 02-08..02-14)

Verdict: ISSUES FOUND — 5 BLOCKER, 3 WARNING, 1 INFO. Ledger: 85 premises read at source (2 contradicted, 2 unverified); 19 gates read (3 pass in their broken world).

```yaml
issues:
  - {plan: "02-11,02-12", dimension: startability, severity: blocker, file: "02-11-PLAN.md / 02-12-PLAN.md (anchor 'OkHttp.create()'); 02-01-PLAN.md:174", description: "shared declares ktor/adaptive as implementation; desktopApp has no ktor; androidApp has ktor-okhttp only as androidTestImplementation; host apps can't compile against AppGraph(engine: HttpClientEngine) / AdaptiveShell defaults", fix_hint: "api(...) in :shared, or an engine-less AppGraph factory; editing plan declares done_requires_ci_gate"}
  - {plan: "02-11", dimension: gate_soundness, severity: blocker, file: "02-11-PLAN.md (anchor 'graphStartsDisconnected')", description: "Only decodeCheckPositives calls requireMacOs; Keychain-touching cases run in the ubuntu build job (ci.yml:50,68) and go red", fix_hint: "requireMacOs() in Keychain cases or inject InMemorySecretStore"}
  - {plan: "02-11,02-12", dimension: gate_soundness, severity: blocker, file: "02-11 Task 3 (anchor 'keychain PLAUD_GRANT exit=0'); 02-12 Task 3 (anchor \"grep -q 'secretstore.v1'\")", description: "Secret-shape counts are captured but never parsed; a leaked refresh token passes both gates", fix_hint: "Parse count lines in sc5-*.md; fail on any non-zero or on none"}
  - {plan: "02-13", dimension: source_grounding, severity: blocker, file: "02-13-PLAN.md:122 (anchor 'importedAtMs for imports')", description: "importedAtMs exists nowhere in C-03; adding it changes the frozen v1 schema", fix_hint: "Use discoveredAtMs for all source kinds"}
  - {plan: "02-12", dimension: startability, severity: blocker, file: "02-12-PLAN.md:112 (anchor 'graph.plaudOAuth.handleCallback')", description: "C-02 AppGraph has no plaudOAuth; AppGraph.kt is not in 02-12 files", fix_hint: "Add val plaudOAuth to C-02 and 02-08"}
  - {plan: "02-08,02-13", dimension: key_links, severity: warning, file: "02-CONTRACTS.md C-13 (anchor 'RecordingRowModel(id, title')", description: "No file or source set given; consumed by commonMain; RecordingSource undefined", fix_hint: "Declare in ui/library/RecordingRow.kt (commonMain)"}
  - {plan: "02-08,02-11", dimension: gate_soundness, severity: warning, file: "02-08 Task 1 (anchor 'org\\.koin'); 02-11 Task 1 (anchor 'user\\.home')", description: "git grep without --untracked skips the task's new files; 02-11 also misses getenv(\"HOME\")", fix_hint: "git grep --untracked"}
  - {plan: "02-08,02-10,02-11,02-12,02-13,02-14", dimension: scope_sanity, severity: warning, file: "frontmatter estimate/files_modified", description: "estimate-check over budget 1.1x-1.8x (confidence low); file counts 16-23", fix_hint: "Split 02-08 Task 3 into its own plan"}
  - {plan: "02-10", dimension: dependency_correctness, severity: info, file: "02-10-PLAN.md:172 (anchor \"02-11's FACT FOLDER\")", description: "Same-wave reference; fallback makes it safe", fix_hint: "Drop the reference"}
```

**Iteration 2 total: 12 BLOCKER, 15 WARNING, 5 INFO** → one planner revision, then the iteration-3 re-check.

## Iteration 3 — 2026-12-05 — checker A (plans 02-01..02-07 + 02-CONTRACTS.md)

Verdict: ISSUES FOUND — 2 BLOCKER (new, introduced by the revision), 0 WARNING. Closure: A1–A3 and A5–A13 CLOSED at source; A4 PARTIAL (it became new issue 1). The C-12 `[jvm]` rule was confirmed against a real ConsentMarkerTest result XML. Ledger: ~34 premises (1 contradicted); 11 gates read, none pass in the broken world.

```yaml
issues:
  - {plan: "02-07", dimension: startability, severity: blocker, task: 3, anchor: "Range-resumed download", description: "02-07:148 requires a Range-resumed download from 02-01's FakeS3; 02-01:172 says no Range resume; Range/If-Match is 02-04 Task 2, same wave, not a dependency", fix_hint: "Drop the Range half from 02-07 (b) and cover it in 02-04, or depend on 02-04"}
  - {plan: "02-CONTRACTS", dimension: startability, severity: blocker, anchor: "clock: Clock = Clock.System", description: "The only Clock is 02-01:178 fun interface Clock { fun nowMs(): Long } with no System companion; the AppGraph.create default doesn't compile", fix_hint: "02-01 defines Clock.System companion, or change the default"}
```

## Iteration 3 — 2026-12-05 — checker C (plans 02-15..02-19 + whole-phase coverage)

Verdict: ISSUES FOUND — 0 BLOCKER, 1 WARNING, 2 INFO. Closure: all 10 iteration-2 items CLOSED at source. Edge probe 8/8 and UI probe 53/53 still represented; SC-1..SC-5 each have a parsed, tool-captured gate. The C-12 `[jvm]` rule was confirmed against real ConsentScreenTest/OpusPlayerTest/ImportCopierTest XML. Ledger: 22 premises (0 contradicted); 9 gates read, 1 passes in its broken world (W1).

```yaml
issues:
  - {plan: "02-18", dimension: gate_soundness, severity: warning, task: 2, anchor: "\"IMPORT ogg 2\"", description: "Opus and Vorbis both store as ext=ogg and FACT PLAY started carries only source+ext, so playing Opus twice satisfies 'ogg >= 2' even if Vorbis playback is broken on Mac", fix_hint: "add codec=opus|vorbis to the play fact and require one of each"}
  - {plan: "02-19", dimension: context_compliance, severity: info, anchor: "auto_select naming it", description: "threat row T-02-19-3 still cites the removed auto_select", fix_hint: "say 'blocking-human decision, operator only'"}
  - {plan: "02-18", dimension: gate_soundness, severity: info, task: 1, anchor: "JUnit verdict idiom (C-12)", description: "an @Ignore'd case writes <skipped/> and passes the idiom", fix_hint: "also fail on '<skipped' in the result XML"}
```

## Iteration 3 — 2026-12-05 — checker B (plans 02-08..02-14 + 02-20)

Verdict: ISSUES FOUND — 2 BLOCKER (new), 2 WARNING, 1 INFO. Closure: B1–B7 and B9 CLOSED at source; B8 (budget) OPEN as an advisory. Nothing from old 02-08 Task 3 was lost in the split to 02-20. Ledger: 44 premises (1 contradicted); 21 gates read, none pass in their broken world.

```yaml
issues:
  - {plan: "02-11", dimension: startability, severity: blocker, task: 2, anchor: "timerWakes", description: "desktopApp jvmTest has kotlin.test only; TestScope needs kotlinx-coroutines-test; 02-11 doesn't list desktopApp/build.gradle.kts", fix_hint: "add implementation(libs.kotlinx.coroutines.test) + done_requires_ci_gate"}
  - {plan: "02-08", dimension: startability, severity: blocker, task: 1, anchor: "clock = Clock.System", description: "same defect as checker A issue 2", fix_hint: "define Clock.System or change the default"}
  - {plan: "02-11", dimension: gate_soundness, severity: warning, task: 1, anchor: "decodeCheckGarbage", description: "AudioToolbox JNA throws UnsatisfiedLinkError on the ubuntu build job; outcome unspecified", fix_hint: "requireMacOs() or catch LinkageError -> Unplayable"}
  - {plan: "02-08,02-10,02-11,02-12,02-13,02-14,02-20", dimension: scope_sanity, severity: warning, anchor: "estimate.tokens", description: "estimate-check 1.1x-1.7x over 100K, confidence low, kept-whole reasons recorded", fix_hint: "accept or split"}
  - {plan: "02-10,02-20", dimension: key_links, severity: info, anchor: "+ PlaudAuthState", description: "NEEDS_RECONNECT fed from two places", fix_hint: "one source or de-dupe by AlertKind"}
```

**Iteration 3 total (distinct): 3 BLOCKER, 4 WARNING, 4 INFO**, down from 12 / 15 / 5. Not a stall.

## Post-iteration-3 fixes — 2026-12-05 — applied by the orchestrator (council autonomous decision; all mechanical, 1–2 lines each)

| Issue | Fix |
|---|---|
| B: `Clock.System` undefined (A-it3-2, B-it3-2) | 02-01 creates JC `core/SystemClock.kt` (`object SystemClock : Clock`), added to files_modified, Task 1 files, action step 5 and Artifacts; C-02 and 02-08 default `clock: Clock = SystemClock`; owner map row updated |
| B: 02-07 Range resume (A-it3-1) | 02-07 (b) uses only the 02-01 single happy path; Range/If-Match stays with 02-04 |
| B: 02-11 coroutines-test (B-it3-1) | 02-11 adds `implementation(libs.kotlinx.coroutines.test)` to desktopApp jvmTest (alias at gradle/libs.versions.toml:29); `desktopApp/build.gradle.kts` in files_modified and Task 2 files; `done_requires_ci_gate: true` plus a matching acceptance criterion and success line. 02-15 (W7, depends on 02-11) is the only other editor |
| W: decodeCheckGarbage on ubuntu (B-it3-W1) | `requireMacOs()`; DesktopDecodeCheck maps `LinkageError` to `Unplayable("decoder unavailable")` |
| W: Opus/Vorbis play fact (C-it3-W1) | Accepted with a pointer: 02-18's verification names the codec-path proofs (02-05 packaged `vorbis.ogg` decode gate + AudioToolboxPlayerTest on the Mac; 02-12's gated AndroidDecodeCheckTest device run on the Fold) |
| W: budget (B8 / B-it3-W2) | Accepted as an advisory: estimate confidence is low (0 calibration samples); 02-08 was split into 02-20; kept-whole reasons are recorded per plan |
| I: 02-19 threat row | T-02-19-3 now reads blocking-human, operator selection only |
| I: NEEDS_RECONNECT twice | 02-10 merges 02-20's alert, at most one per AlertKind |
| I: C-12 `<skipped` | Left as an advisory; the directory-level `<failure\|<skipped` checks in host gates already cover it |

A targeted re-check of these edits follows (iteration 3b).

## Iteration 3b — 2026-12-05 — targeted re-check of the post-iteration-3 fixes

Verdict: 0 BLOCKER, 0 WARNING, 2 INFO. All 6 fix rows CLOSED at source. Confirmed `requireMacOs()` (02-05:141) skips via `Assume` off macOS and fails under REQUIRE_MACOS_AUDIO=1, so the Mac-only `<skipped` gates stay sound. rt_lint GATE PASS. Both INFO items fixed: 02-11 now cites C-12 for the hub CI rule, and the ubuntu success line lists the decodeCheck* skips.

**Checker loop closed: no open BLOCKER or WARNING** (2 warnings accepted as advisories with reasons, above).
