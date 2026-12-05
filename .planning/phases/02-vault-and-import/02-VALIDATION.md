---
phase: "2"
slug: "vault-and-import"
# status lifecycle: draft (seeded by plan-phase) → validated (set by validate-phase §6)
# audit-milestone §5.5 distinguishes NOT-VALIDATED (draft) from PARTIAL (validated + nyquist_compliant: false) (#2117)
status: draft
nyquist_compliant: false
wave_0_complete: false
created: "2026-12-05"
---

# Phase 2 — Validation Strategy

> Per-phase validation contract for feedback sampling during execution. Source: `02-RESEARCH.md` § Validation Architecture (lines 162-240). The full requirement → test map lives there; this file is the sampling contract plus the per-task map the plans fill in.

---

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | kotlin-test + kotlinx-coroutines-test `runTest`; Compose `runComposeUiTest` (`org.jetbrains.compose.ui:ui-test` 1.13.0); JUnit 4.13.2 (`:androidApp` unit); AndroidJUnitRunner (device); Python stdlib asserts for `scripts/test_*.py` |
| **Config file** | none separate — test deps live in each `build.gradle.kts` |
| **Quick run command** | `scripts/gw :shared:jvmTest :desktopApp:jvmTest` |
| **Full suite command** | `scripts/gw check :androidApp:assembleDebug && python3 -I scripts/test_privacy_scan.py && scripts/privacy-scan.sh && python3 -I scripts/test_licence_header_scan.py && python3 -I scripts/test_ignore_rules.py && python3 -I scripts/test_no_delete_scan.py` (CI adds gitleaks and the new `desktop-macos` job) |
| **macOS-only lane** | `REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest` (fails, never skips, off macOS — T-19) |
| **Estimated runtime** | quick ~6 s warm; full `check` ~180 s warm |

---

## Sampling Rate

- **After every task commit:** quick run command plus the task's own `--tests` filter; add `scripts/gw :androidApp:testDebugUnitTest` when `:androidApp` changes and the macOS-only lane when Mac audio or Keychain code changes.
- **After every plan wave:** full suite command locally, then CI green on the PR head (ubuntu jobs + `desktop-macos`).
- **Before `/gsd-verify-work`:** full suite green in CI plus every manual checkpoint below captured.
- **Max feedback latency:** 300 seconds per verify command.

---

## Per-Task Verification Map

Requirement-level rows seeded from RESEARCH; plans add `{plan}-{task}` rows as they bind each test to a task.

| Task ID | Plan | Wave | Requirement | Threat Ref | Secure Behavior | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|------------|-----------------|-----------|-------------------|-------------|--------|
| (plans) | — | — | SYNC-01 | T-01..T-04 (CONTEXT) | PKCE S256, state checked first, single-flight rotating refresh, read-only MCP tool enum | unit | `scripts/gw :shared:jvmTest --tests '*OAuthPkceFlowTest*' --tests '*PlaudTokenManagerTest*' --tests '*PlaudMcpClientTest*' --tests '*SyncReconcileTest*'` | ❌ W0 | ⬜ pending |
| (plans) | — | — | SYNC-05 | — | zero / big-drop list never mutates rows; lasting alert | unit + Compose UI | `scripts/gw :shared:jvmTest --tests '*SyncGuardTest*' --tests '*SyncBannerUiTest*' --tests '*CountsDaoTest*'` | ❌ W0 | ⬜ pending |
| (plans) | — | — | SYNC-02 | no-delete, safe-state | safe only after SHA read-back; no DELETE path (triggers, HTTP guard, static scan) | unit + script | `scripts/gw :shared:jvmTest --tests '*DownloadJobTest*' --tests '*VaultCrashTest*' --tests '*VaultVerifyTest*' --tests '*NoDeleteTriggerTest*' --tests '*HttpGuardTest*' && bash scripts/no-delete-scan.sh && python3 -I scripts/test_no_delete_scan.py` | ❌ W0 | ⬜ pending |
| (plans) | — | — | SYNC-04 | untrusted input | magic-byte sniff, copy-not-move, content:// only, names never in paths/logs | unit | `scripts/gw :shared:jvmTest --tests '*AudioSnifferTest*' --tests '*ImporterTest*' --tests '*DriveInboxTest*' && scripts/gw :androidApp:testDebugUnitTest` | ❌ W0 | ⬜ pending |
| (plans) | — | — | SET-01 | secrets | zero-spend key test; sentinel secrets never in logs/UI; Keychain/Keystore only; backup excluded | unit + macOS + device | `scripts/gw :shared:jvmTest --tests '*KeyTestClientTest*' --tests '*PrivacyLogTest*' && REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest --tests '*KeychainSecretStore*'` | ❌ W0 | ⬜ pending |
| (plans) | — | — | UI-02 | — | every state carries icon + word, not hue alone | Compose UI + unit | `scripts/gw :shared:jvmTest --tests '*Library*' --tests '*AdaptiveShellUiTest*'` | ❌ W0 | ⬜ pending |

*Status: ⬜ pending · ✅ green · ❌ red · ⚠️ flaky*

---

## Wave 0 Requirements

See `02-RESEARCH.md` § Wave 0 Gaps (lines 230-240). In short: `jvmCommon` compile proof; `androidx.room3` plugin + `shared/schemas/` + `scripts/schema-freeze-check.sh`; `fixtures/audio/` + `SHA256SUMS`; fakes (`FakePlaud`, `FakeS3`, `FakeDrive`) and a capturing log sink; `scripts/no-delete-scan.sh` + self-test wired into `check`; the `desktop-macos` CI job; removal of the plaud-probe CI step together with the probe; new catalog deps and the Licensee `allowUrl` for play-services-auth.

---

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| Real Plaud connect + sync, count matches the Plaud app (O-2/O-3/O-5 FACT lines) | SYNC-01, SYNC-05 | real account; no CI credentials | `02-RESEARCH.md` § Manual-only, row SC-1 |
| Share sheet / SAF / drag-drop / Drive inbox; five formats play on both devices; packaged Mac app plays | SYNC-04 | real share sheet, Drive account, decoders, packaging | row SC-2 (and the Drive spike) |
| Kill mid-download on the Fold → resumes, never safe before verify | SYNC-02 | real process death | row SC-3 |
| Library rendered on cover, inner and Mac, light and dark; fold mid-playback | UI-02 | real hinge + rendered visual claims | row SC-4 |
| Keys/grants exist in Keystore/Keychain; sentinel grep over DB/app data/backup = 0 | SET-01 | real secure storage | row SC-5 |

---

## Validation Sign-Off

- [ ] All tasks have `<automated>` verify or Wave 0 dependencies
- [ ] Sampling continuity: no 3 consecutive tasks without automated verify
- [ ] Wave 0 covers all MISSING references
- [ ] No watch-mode flags
- [ ] Feedback latency < 300s
- [ ] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
