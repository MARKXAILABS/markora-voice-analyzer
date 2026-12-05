---
phase: 01-proof-gates-and-scaffold
plan: 13
subsystem: build, consent, device spikes
tags: [SC-3, SC-4, LEGAL-01, D-19, D-20, D-21, D-23, D-24]
status: complete
requires: [01-05, 01-06, 01-07, 01-11]
provides:
  - "evidence/G3-build.md VERDICT: GO (clean clone builds both targets; consent notice on first launch on Mac and Fold8)"
  - "evidence/G4-spikes.md S2 GO (device FTS) and S1 NO-GO (SDK structured output on ART)"
  - "scripts/run-sdk-spike.sh stdin key delivery (never in argv) with an all-buffer prefix+suffix leak check"
affects: [01-15 (G4 line 1), Phase 4 LLM client (thin Ktor Messages client), .planning/research/STACK.md:179/237, .planning/research/ARCHITECTURE.md:148]
key-files:
  created:
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G3-build.md
    - .planning/phases/01-proof-gates-and-scaffold/evidence/G4-spikes.md
  modified:
    - scripts/run-sdk-spike.sh
    - androidApp/src/androidTest/kotlin/com/markxailabs/markora/spike/AnthropicSdkSpikeTest.kt
    - .planning/phases/01-proof-gates-and-scaffold/01-CONTRACTS.md
    - .planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md
    - .planning/phases/01-proof-gates-and-scaffold/01-13-PLAN.md
decisions:
  - "Consent wording C-03 v1 approved as is by the operator (fold ready, approved); ConsentScreen.kt and C-03 unchanged"
  - "Council (A1-corrected + B3): the key reaches the device over stdin into the app's private files/spike-key, deleted on read; S1 NO-GO, so Phase 4 uses the thin Ktor Messages client with hand-written JSON schemas parsed by kotlinx.serialization"
plan_head_before: 931a8a17483f2a1761e5c0cc6bcc340d1645747f
actuals:
  tasks: 3
  commits: 7
completed: 2026-12-02
---

# Phase 1 Plan 13: Clean-clone build, first-launch consent on Mac and Fold8, device FTS and SDK spikes Summary

**Status: COMPLETE.** All 3 tasks are done. S1 run 2 used the rotated key with stdin delivery and reproduced run 1: 4/5 pass, `structuredOutputParses` fails with NoSuchMethodError, and the last `KEY-PREFIX-IN-LOGCAT` is 0. The Task 3 verify (hardened gate, extracted verbatim from the plan) exited 0.

## Results

- **SC-3 (G3 line 1: `VERDICT: GO`).** A fresh `git clone --no-local` with only `scripts/bootstrap-macos.sh` builds `:desktopApp:jvmTest :androidApp:assembleDebug` with `--no-build-cache`: 66 tasks, 66 executed, `exit=0`. The worktree isolation guard blocked this agent from running it, so the orchestrator ran the verbatim command from this worktree. The Task 1 verify exited 0.
- **Desktop consent.** The first launch with no marker printed `markora CONSENT_SHOWN v1`. A window-ID screenshot of the notice is stored privately; G3 has its sha256 and a description.
- **Fold8 consent.** On SM-F976B / Android 17, a fresh install (`firstInstallTime` = `lastUpdateTime`) logged `I markora : CONSENT_SHOWN v1`. The cover-screen screenshot sha256 is in G3.
- **S2 fts5-trigram: GO.** `TrigramDeviceTest` passed 9/9 on the Fold, and FTS-FACT f-i match the JVM run (bundled SQLite 3.50.1, ENABLE_FTS5).
- **S1 anthropic-sdk-android: NO-GO.**
  - Structured output through `outputConfig(Class)` throws `NoSuchMethodError getAnnotatedReturnType` on ART (victools jsonschema-generator).
  - The other four tests passed: streaming in 8 pieces, cache read of 11,603 tokens, the Opus smoke call, and OkHttp 5.5.1.
  - Phase 4 path: a thin Ktor Messages client on both platforms.
  - SDK spend in run 1: under $0.01, estimated from the logged token counts.

## Task 2 resolution

**Fold ready, approved.** Preflight showed `READY fold` and `READY anthropic-key`. The operator read the C-03 v1 notice and approved it without change, then clicked "I understand" on both the Mac and the Fold. The operator also confirmed the Mac window showed the notice; this agent took its own window screenshot as well.

## Deviations from Plan

1. **[Rule 3 - Blocking] Clean-clone capture was run by the orchestrator.** The worktree isolation guard refuses any `bash -c` string naming git. The orchestrator ran the plan's command unchanged; it was not split or reworded.
2. **Two launches on each platform for the screenshots.** On both devices the operator clicked "I understand" before the capture. On the Mac a full-screen `screencapture` also caught another app, so that image was deleted and the window was captured by ID instead. On the Fold the first plain `screencap -p` was unreadable, because with two displays a warning was written into the PNG stream. On each platform `consent-v1` was cleared (Mac: only the file; Fold: C-04 uninstall/reinstall) and the app relaunched. G3 records both launches and why.
3. **Inner-screen screenshot (D-21): MEASUREMENT UNAVAILABLE.** The phone was folded, so the inner display captured black. The cover screen shows the notice.
4. **[Rule 1/2 - Security] Key leak and fix (council-decided).**
   - Run 1 passed the key as `am instrument -e anthropicKey`, as C-04 said. The device's adbd logs every shell command line, so the full key reached logcat. It was found with a redacting script and never printed. All device log buffers were cleared at once, and the recheck found 0 hits.
   - Fix (commit 10c8b3a): an EXIT trap, then stdin into `run-as com.markxailabs.markora … cat > files/spike-key` (umask 077). The test reads `targetContext.filesDir/spike-key` once and deletes it. The leak check counts the first 12 and last 12 characters across `logcat -b all` and the instrumentation output.
   - Dummy-value stdin check: 26/26 bytes, mode 600, deleted.
   - C-04, D-23 and T-13-01 were amended, and the Task 3 gate now requires the *last* `KEY-PREFIX-IN-LOGCAT` line to be 0 (commit 47d4096).
   - Historical files were left unchanged as records of executed work: 01-06-PLAN, 01-RESEARCH, `_discuss/D-spine.md`.
5. **01-13-PLAN.md was edited by council order (T-13-01 and the gate).** This changes the phase's plans sha256, so the `plans_sha256` pinned in 01-CONTEXT `## Exit Gate Log` (last `b45f5586…`) no longer matches. The orchestrator must re-run the exit gate and log a new hash before `rt_exec_guard.py --check` gates another wave.

## Known gaps

- The macOS menu bar shows "MainKt" when the app is launched via `gradle run`. The fix belongs in `desktopApp/build.gradle.kts` (`-Xdock:name` / `-Dapple.awt.application.name` from `appName`, never a literal). Deferred, because that file is outside 01-13's scope.
- `.planning/research/STACK.md:179/237` and `.planning/research/ARCHITECTURE.md:148` still name the Anthropic SDK as the LLM client. Update them in Phase 4 planning to the thin Ktor Messages client.
- The SDK's raw-schema API (`OutputConfig.Builder.format(JsonOutputFormat)`) is untested on the device and is not the Phase 4 path.
- R8/minify was not exercised in Phase 1; this is a finding for the first release build.

## S1 run 2 (rotated key)

- The first attempt exited 1 at `MISSING: exactly one adb device (found 0)`, before any Keychain read, because the Fold was unplugged. It is kept in G4.
- The second attempt, with the Fold reconnected:
  - opusSmoke PASS; okhttpIs5 PASS (5.5.1); cacheReadOnSecondCall PASS (cache_read 11,603); streamingArrivesInPieces PASS (8 deltas).
  - structuredOutputParses FAIL (NoSuchMethodError), as expected.
  - `KEY-PREFIX-IN-LOGCAT: 0`.
- Independent checks after the run: `files/spike-key` is absent on the device, and the redacting count found 0 prefix hits and 0 full-key hits.
- Spend for run 2: under $0.01, estimated from the logged token counts.

## Self-Check: PASSED

Commits fabf1b1, 2225c84, 10c8b3a, 47d4096, 52feaf3 and a7f7655 (plus this completion commit) exist on `worktree-agent-a64e2d7891d7ba6eb`. G3 and G4 exist, with 0 `/Users/` paths, 0 device-serial hits and 0 `sk-ant-`/`Bearer ` hits. Screenshots and logs are only in `~/Markora-private/phase1/evidence/` (mode 700).
