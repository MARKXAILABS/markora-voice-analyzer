---
phase: 01-proof-gates-and-scaffold
verified: 2026-12-05T08:59:48Z
status: passed
score: 5/5 must-haves verified
covered_files: [".github/workflows/ci.yml", ".gitignore", ".gitleaks.toml", ".planning/REQUIREMENTS.md", ".planning/phases/01-proof-gates-and-scaffold/01-01-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-01-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-02-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-02-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-03-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-03-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-04-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-04-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-05-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-05-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-06-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-06-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-07-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-07-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-08-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-08-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-09-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-09-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-10-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-10-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-11-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-11-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-12-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-12-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-13-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-13-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-14-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-14-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-15-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-15-SUMMARY.md", ".planning/phases/01-proof-gates-and-scaffold/01-16-PLAN.md", ".planning/phases/01-proof-gates-and-scaffold/01-16-SUMMARY.md", ".pre-commit-config.yaml", ".secrets.baseline", "THIRD_PARTY.md", "androidApp/build.gradle.kts", "androidApp/src/androidTest/kotlin/com/markxailabs/markora/spike/AnthropicSdkSpikeTest.kt", "androidApp/src/main/AndroidManifest.xml", "androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt", "androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt", "androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt", "build.gradle.kts", "desktopApp/build.gradle.kts", "desktopApp/src/jvmMain/java/sonic/Sonic.java", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/ConsentMarker.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OggOpusReader.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusCheck.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusPlayer.kt", "desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/Tools.kt", "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/ConsentMarkerTest.kt", "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/DropImportTest.kt", "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusPlayerTest.kt", "gradle.properties", "gradle/gradle-daemon-jvm.properties", "gradle/libs.versions.toml", "gradle/wrapper/gradle-wrapper.properties", "scripts/app-name-scan.sh", "scripts/bootstrap-macos.sh", "scripts/gw", "scripts/licence-header-scan.sh", "scripts/operator-preflight.sh", "scripts/privacy-scan.sh", "scripts/run-sdk-spike.sh", "scripts/test_privacy_scan.py", "settings.gradle.kts", "shared/build.gradle.kts", "shared/src/androidDeviceTest/kotlin/com/markxailabs/markora/spike/TrigramDeviceTest.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/ConsentScreen.kt", "shared/src/commonMain/kotlin/com/markxailabs/markora/spike/SpikeDatabase.kt", "shared/src/commonTest/kotlin/com/markxailabs/markora/spike/TrigramChecks.kt", "shared/src/jvmTest/kotlin/com/markxailabs/markora/ConsentScreenTest.kt", "shared/src/jvmTest/kotlin/com/markxailabs/markora/spike/TrigramJvmTest.kt", "tools/concentus-provenance.sh", "tools/evidence.sh", "tools/plaud-probe/probe.py", "tools/plaud-probe/test_probe.py", "tools/stt-eval/eval.py", "tools/stt-eval/fetch_public.py", "tools/stt-eval/public-manifest.json", "tools/stt-eval/requirements.in", "tools/stt-eval/requirements.txt", "tools/stt-eval/test_eval.py", "tools/stt-eval/test_fetch.py"]
covered_digest: "v1:sha256:1bb698b8d51727c79eb2a07b16118f18fc9849399f92b1e5158adeaaaeb18f56"
behavior_unverified: 0
overrides_applied: 0
deferred:
  - truth: "STT-03 remainder: user can pin one language per recording or globally; default re-scored on the operator's own recordings"
    addressed_in: "Phase 3 / Phase 4"
    evidence: "Phase 3 SC-1: 'the Phase 1 decision is re-scored on at least 2 of the operator's real Plaud recordings (D-07 validity limit)'; Phase 4 SC-4: 'User can choose the Deepgram language mode and the Claude model per task'"
  - truth: "API recording count (9) vs operator-attested app count (10) reconciled"
    addressed_in: "Phase 2"
    evidence: "Phase 2 SC-1: 'the app's recording count matches the Plaud app. A sync that returns zero recordings ... raises a visible alert'"
---

# Phase 1: Proof Gates and Scaffold Verification Report

**Phase Goal:** The riskiest assumptions are settled by command-backed evidence before product code is built: how audio gets off the Plaud, which STT provider handles the operator's English, Hindi and Hinglish, and whether one codebase builds both apps.
**Verified:** 2026-12-05T08:59:48Z
**Status:** passed
**Re-verification:** No (initial verification)

## Goal Achievement

### Observable Truths (ROADMAP SC-1..SC-5)

| # | Truth | Status | Evidence |
|---|---|---|---|
| 1 | SC-1: ingest route decided on evidence; route, region, sign-in type recorded; firmware noted; updates not blocked | VERIFIED | `evidence/G1-ingest.md`: `ROUTE-VERDICT official: WORKS — all eight D-02 conditions true` (probe output, git 32fc3d3); 9 recordings listed, 2 Ogg/Opus files downloaded, sha256 recorded, ffprobe duration matches API to 0.000 s, re-download identical, refresh token rotates. `account.region_host: ap-southeast-1`; `ATTESTED sign_in_type: Google`; `ATTESTED firmware_version: V1.8.1`; BLE protocol "not read (BLE deferred)", which SC-1 allows ("if readable"). Phone signed in before and after (attested). Fallback correctly not run. No BLE or firmware code exists in the tree, so nothing blocks updates. |
| 2 | SC-2: Deepgram settings test on a public golden set + coverage pass; WER, speaker accuracy, script consistency, cost for `multi`, `hi`, `detect_language`; default mode, script policy, 1 h Hinglish token count; re-runnable | VERIFIED | `tools/stt-eval/eval.py:151-154` maps C1=`language=multi`, C2=multi+hints, C3=`language=hi`, C4=`detect_language=true`. 7 decision clips (2 en, 1 hi, 4 hinglish; EN-2 has 2+ speakers, dSpk column). **Re-run by verifier** (`uv run ... eval.py score --golden ~/MarkoraGolden`, exit 0, offline): reproduced `BASIS: public-set`, `DEFAULT-MODE: C2`, `SCRIPT-POLICY: P1 codemix (Hc 99.70%, Ec 98.93%)`, `ENGLISH-GUARD: PASS`, `SPEAKER-GUARD: PASS`, `DECISION-STRENGTH: FULL (7 clips)`, `TOKENS-PER-HOUR claude-opus-5-5 S2 C2: 49692`, `COMPLETE: yes`, coverage over ~80 languages with 19 listed as no free gold source. Cost per audio hour $0.312 per config from the ledger. |
| 3 | SC-3: clean checkout builds both targets from one Gradle project (Android on real device, macOS app); first launch shows consent notice on each | VERIFIED | `G3-build.md`: fresh `git clone --no-local` + `scripts/bootstrap-macos.sh` + `scripts/gw --no-build-cache :desktopApp:jvmTest :androidApp:assembleDebug` exit 0. Fold (`SM-F976B`, Android 17): fresh install (firstInstallTime == lastUpdateTime) logged `I markora : CONSENT_SHOWN v1`; Mac log `markora CONSENT_SHOWN v1`; private screenshots hashed; operator attested seeing the notice and tapping "I understand" on both (01-13-SUMMARY). Also, main CI run 47501139293 on merge commit 3371f1f (verified via `gh run view`: success, jobs `secrets` + `build`) runs `./gradlew check :androidApp:assembleDebug` on a fresh runner checkout. Code wiring: `App.kt` gates on `consentAccepted`; `MainActivity.kt:31-45` and `desktop/Main.kt:28-55` read `consent-v1` before first composition. Verifier re-ran `ConsentScreenTest` 2/2, `ConsentMarkerTest` 4/4 (`--rerun`, fresh timestamps). |
| 4 | SC-4: each platform spike reports go or no-go with evidence | VERIFIED | `G4-spikes.md`, line 1 + `SPIKE` lines: **S1 NO-GO** (evidence-backed, twice reproduced on the Fold: `structuredOutputParses FAIL NoSuchMethodError` getAnnotatedReturnType on ART; streaming 8 deltas, cache_read 11,603, OkHttp 5.5.1 pass; Phase 4 path = thin Ktor Messages client). **S2 GO**: TrigramChecks 9/9 on the JVM (verifier re-ran `TrigramJvmTest` 9/9) and 9/9 `TrigramDeviceTest` on the Fold, bundled SQLite 3.50.1. **S3 GO** (Concentus + Sonic fallback chosen per D-25): real 57-min G1 Plaud Ogg/Opus decodes to end (delta -0.020 s), 10 seeks err ≤ 0.008 ms, 1.5x ratio 0.6666, operator ear check at 1.5x attested; verifier re-ran `OpusPlayerTest` 10/10. **S4 GO**: four `IMPORT-CHECK ... sha_match=yes` lines (Android share sheet + Mac drag, synthetic + real Plaud MP3); verifier re-ran `DropImportTest` 11/11. A NO-GO with evidence satisfies "reports go or no-go". |
| 5 | SC-5: `THIRD_PARTY.md` records origin + licence of every reused piece of code; automated check fails the build on AGPL | VERIFIED | `THIRD_PARTY.md` lists Concentus (BSD-3-Clause, pinned commit, 124 vendored files) and Sonic (Apache-2.0, pinned commit) — the only vendored code in `git ls-files`; consulted-not-copied table; no MIT ports in Phase 1. Licensee default-deny (Apache-2.0, MIT, BSD-2/3, ISC) in both `androidApp/build.gradle.kts:48` and `desktopApp/build.gradle.kts:70`; `build.gradle.kts:24` makes `check` depend on the header and APP_NAME scans. **Verifier re-ran the canary**: `scripts/gw :desktopApp:licensee -PlicenceCanary=true` exit 1, `:desktopApp:licenseeJvm FAILED`, `com.itextpdf:kernel:9.8.1 - ERROR: ... agpl-3.0 ... is NOT allowed`. `scripts/licence-header-scan.sh` re-run: clean (planted-header red proof in G5 (c), exit 1). |

**Score:** 5/5 truths verified (0 present, behavior-unverified)

### Deferred Items

| # | Item | Addressed In | Evidence |
|---|---|---|---|
| 1 | STT-03 user-facing part (pin language per recording/globally) and re-score on the operator's own recordings | Phase 3 SC-1, Phase 4 SC-4 | Roadmap SC text quoted in frontmatter |
| 2 | Reconcile API recording count 9 vs attested app count 10 (G1 NOTE, cause MEASUREMENT UNAVAILABLE) | Phase 2 SC-1 | "the app's recording count matches the Plaud app" |

### Required Artifacts

| Artifact | Expected | Status | Details |
|---|---|---|---|
| `evidence/README.md` + `G1..G5` | Roll-up with line-1 verdicts | VERIFIED | Each README cell matches the gate file's line 1 (gate-verdicts capture, exit 0) |
| `tools/plaud-probe/probe.py` | Official-route probe | VERIFIED | Self-test `python3 -I tools/plaud-probe/test_probe.py` 15/15 (re-run) |
| `tools/stt-eval/eval.py`, `fetch_public.py` | Re-runnable scoring | VERIFIED | `test_eval.py` all ok, `test_fetch.py` all ok, `score` re-run reproduces verdict |
| `shared/.../App.kt`, `ConsentScreen.kt` | Shared consent UI | VERIFIED | Used by both hosts; tests pass |
| `androidApp/.../MainActivity.kt`, `ImportCopier.kt` | Android consent + share import | VERIFIED | Device evidence in G3/G4 |
| `desktopApp/.../Main.kt`, `ConsentMarker.kt`, `DropImport.kt`, `player/*` | Desktop consent, drop import, Opus player | VERIFIED | 25 desktop JVM tests pass (re-run) |
| `shared/.../spike/SpikeDatabase.kt`, `TrigramChecks.kt` | FTS5 trigram spike | VERIFIED | JVM 9/9 re-run; device 9/9 in G4 |
| `THIRD_PARTY.md`, Licensee config, `scripts/licence-header-scan.sh` | Licence gate | VERIFIED | Canary re-run red; scan clean |
| `.github/workflows/ci.yml` | CI | VERIFIED | Run 47501139293 success on 3371f1f |

### Key Link Verification

| From | To | Via | Status |
|---|---|---|---|
| `MainActivity` / desktop `Main` | `App(consentAccepted, onAccept)` | `setContent` / `Window` | WIRED |
| `App` | `ConsentScreen` | `if (!consentAccepted)` | WIRED |
| `gradle.properties APP_NAME` | `AppConfig.APP_NAME` | `shared/build.gradle.kts` codegen, used in window title and manifest placeholder | WIRED |
| `check` | Licensee + header scan + APP_NAME scan | `dependsOn` / plugin | WIRED |
| `TrigramChecks` (commonTest) | `TrigramJvmTest` + `TrigramDeviceTest` | shared test body | WIRED |

### Data-Flow Trace (Level 4)

Not applicable: no rendered dynamic data in Phase 1 beyond the consent gate (state from the marker file, traced above).

### Behavioral Spot-Checks (run by verifier, this session)

| Behavior | Command | Result | Status |
|---|---|---|---|
| Shared + desktop JVM tests | `scripts/gw :shared:jvmTest --rerun :desktopApp:jvmTest --rerun` | BUILD SUCCESSFUL; 36 tests, 0 failures (ConsentScreen 2, Trigram 9, ConsentMarker 4, DropImport 11, OpusPlayer 10) | PASS |
| SC-2 scoring re-runnable | `uv run ... eval.py score --golden ~/MarkoraGolden` | exit 0, same DEFAULT-MODE / SCRIPT-POLICY / TOKENS | PASS |
| stt-eval self-test | `uv run ... python -I tools/stt-eval/test_eval.py` | exit 0 | PASS |
| fetch self-test | `python3 -I tools/stt-eval/test_fetch.py` | exit 0 | PASS |
| probe self-test | `python3 -I tools/plaud-probe/test_probe.py` | 15/15 | PASS |
| privacy scan + self-test | `scripts/privacy-scan.sh`; `python3 -I scripts/test_privacy_scan.py` | `hits=0 revs=128`; exit 0 | PASS |
| licence header scan | `scripts/licence-header-scan.sh` | clean | PASS |
| APP_NAME scan | `scripts/app-name-scan.sh` | clean | PASS |
| AGPL canary fails build | `scripts/gw :desktopApp:licensee -PlicenceCanary=true` | exit 1, itextpdf AGPL NOT allowed | PASS |
| Main CI | `gh run view 47501139293` | success, headSha 3371f1f | PASS |

Not run (needs phone, keys or paid network): device installs, SDK spike, Deepgram/count_tokens calls, live probe. Those rest on captured `tools/evidence.sh` output and operator attestation.

### Probe Execution

No `scripts/*/tests/probe-*.sh` exist. `tools/plaud-probe/probe.py` needs the operator's signed-in account (not run); its self-test passed 15/15.

### Requirements Coverage

| Requirement | Source Plan | Description | Status | Evidence |
|---|---|---|---|---|
| STT-03 | 01-03, 01-10, 01-16 (7 plans) | Default Hinglish mode chosen by measured WER; any Deepgram language; pin per recording | SATISFIED (Phase 1 portion) | Default C2 `language=multi` chosen by WER with `basis=public-set` (D-07 revision, allowed by ROADMAP SC-2); coverage pass over every language with a free gold source. Pin UI and real-recording re-score deferred to Phases 4 and 3. |
| LEGAL-01 | 12 plans | Consent notice shown; THIRD_PARTY.md; no AGPL | SATISFIED | SC-3 consent evidence + SC-5 licence gate |

No orphaned requirements: REQUIREMENTS.md maps only STT-03 and LEGAL-01 to Phase 1, and both are claimed by plans.

### Anti-Patterns Found

| File | Line | Pattern | Severity | Impact |
|---|---|---|---|---|
| (code tree) | - | TBD/FIXME/XXX | none found | - |
| `.planning/STATE.md` | 67 | Stack still says "Anthropic Java SDK" after S1 NO-GO | Info | Propagate the S1 NO-GO (Ktor Messages client for Phase 4) and the C2 default into STATE.md / PROJECT.md decisions at phase close |
| `evidence/G3-build.md` | 430 | D-21 asked for an inner-screen screencap; cover screen captured (phone folded; inner = black) | Info | SC-3 still met (logcat + cover screenshot + operator attestation); inner-display layout of the notice is unrecorded |
| `evidence/G4-spikes.md` | S3 | `MEASUREMENT UNAVAILABLE — OPUS-PLAY underruns count` | Info | Live playback rests on attested ear check + 499.977x throughput |
| Several gate captures | - | `git: <sha>-dirty` | Info | Captures ran with uncommitted planning edits; code-path results reproduced by re-runs above |
| `main` | - | Local commit 487ac94 not pushed to origin | Info | Docs-only; push with phase-close artifacts |

### Discrepancy: MVP mode on a non-user-story goal

ROADMAP marks Phase 1 `**Mode:** mvp`, but its goal is not a user story (`user-story.validate` → `valid: false`). The MVP verifier rule says to refuse and ask for `/gsd mvp-phase 1`. This is a proof-gates phase that is already executed and merged, so the standard goal-backward method was applied against SC-1..SC-5 instead. Operator call: either drop `mode: mvp` from Phase 1 in ROADMAP.md or accept this verification as is. It does not change the verdict.

### Human Verification Required

None outstanding. Device-only facts (Fold consent, SDK spike, FTS device run, share-sheet import, 1.5x ear check, Plaud sign-in type, firmware) are captured by `tools/evidence.sh` and/or operator-attested in G1, G3 and G4.

### Gaps Summary

No gaps. All five roadmap success criteria hold on the merged tree: the ingest route (official Plaud MCP with own DCR client) is proven; the Deepgram default (C2 `language=multi` with en/hi hints, codemix script policy) is decided by a re-runnable score that reproduced this session; both apps build from one Gradle project, locally from a clean clone and in green main CI, with the consent notice evidenced on both devices; all four spikes carry a GO/NO-GO with evidence (S1 NO-GO is a valid outcome with a named Phase 4 path); and the AGPL gate fails the build on a re-run canary.

---

_Verified: 2026-12-05T08:59:48Z_
_Verifier: Claude (gsd-verifier)_
