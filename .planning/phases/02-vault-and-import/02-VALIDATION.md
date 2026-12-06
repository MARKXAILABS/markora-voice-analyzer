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
| (plans) | — | — | SET-01 | secrets | zero-spend key test; sentinel secrets never in logs/UI; Keychain/Keystore only; backup excluded | unit + macOS + device | `scripts/gw :shared:jvmTest --tests '*KeyTestClientTest*' --tests '*PrivacyLogTest*' && REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest --tests '*KeychainSecretStore*' && python3 -I tools/test_evidence_tools.py` | ❌ W0 | ⬜ pending |
| (plans) | — | — | UI-02 | — | every state carries icon + word, not hue alone | Compose UI + unit | `scripts/gw :shared:jvmTest --tests '*Library*' --tests '*AdaptiveShellUiTest*'` | ❌ W0 | ⬜ pending |
| 02-01-T1 | 02-01 | 1 | SYNC-01, SYNC-02 | T-02-01-* | Fake Plaud recording → list → job → download → vault → safe, end to... | tracer e2e | `<automated>` at 02-01-PLAN.md line 186 | ❌ W0 | ⬜ pending |
| 02-01-T2 | 02-01 | 1 | SYNC-01, SYNC-02 | T-02-01-* | Schema v1 export, freeze gate, migration harness, SpikeDatabase tes... | auto | `<automated>` at 02-01-PLAN.md line 221 | ❌ W0 | ⬜ pending |
| 02-01-T3 | 02-01 | 1 | SYNC-01, SYNC-02 | T-02-01-* | OggOpusReader into jvmCommon without Concentus; a vault-committed O... | auto | `<automated>` at 02-01-PLAN.md line 253 | ❌ W0 | ⬜ pending |
| 02-02-T1 | 02-02 | 1 | UI-02 | T-02-02-* | Derived vault state → glyph + word badge under AppTheme, both themes | tracer e2e | `<automated>` at 02-02-PLAN.md line 96 | ❌ W0 | ⬜ pending |
| 02-02-T2 | 02-02 | 1 | UI-02 | T-02-02-* | Full glyph table, quiet buttons, state languages, contrast proof, c... | auto | `<automated>` at 02-02-PLAN.md line 126 | ❌ W0 | ⬜ pending |
| 02-03-T1 | 02-03 | 2 | SYNC-01 | T-02-03-* | Connect → stored grant → MCP call with the new bearer | tracer e2e | `<automated>` at 02-03-PLAN.md line 100 | ❌ W0 | ⬜ pending |
| 02-03-T2 | 02-03 | 2 | SYNC-01 | T-02-03-* | Callback hardening — state first, single-use pending, 10-minute exp... | auto | `<automated>` at 02-03-PLAN.md line 125 | ❌ W0 | ⬜ pending |
| 02-03-T3 | 02-03 | 2 | SYNC-01 | T-02-03-* | Token lifecycle — single-flight rotating refresh, persist-before-us... | auto | `<automated>` at 02-03-PLAN.md line 161 | ❌ W0 | ⬜ pending |
| 02-04-T1 | 02-04 | 2 | SYNC-02 | T-02-04-* | A planted delete fails check — scan, allowlist, self-test, triggers... | tracer e2e | `<automated>` at 02-04-PLAN.md line 124 | ❌ W0 | ⬜ pending |
| 02-04-T2 | 02-04 | 2 | SYNC-02 | T-02-04-* | Durable downloads — Range/If-Match resume, URL expiry, disk full, w... | auto | `<automated>` at 02-04-PLAN.md line 168 | ❌ W0 | ⬜ pending |
| 02-04-T3 | 02-04 | 2 | SYNC-02 | T-02-04-* | Full verify, quarantine, startup check and crash injection at every... | auto | `<automated>` at 02-04-PLAN.md line 202 | ❌ W0 | ⬜ pending |
| 02-05-T1 | 02-05 | 2 | SYNC-04 | T-02-05-* | Packaged Mac app decodes a non-Opus fixture through AudioToolbox (D... | tracer e2e | `<automated>` at 02-05-PLAN.md line 109 | ❌ W0 | ⬜ pending |
| 02-05-T2 | 02-05 | 2 | SYNC-04 | T-02-05-* | Frozen Player interface and DesktopPlayer (Opus split, Sonic speed,... | auto | `<automated>` at 02-05-PLAN.md line 145 | ❌ W0 | ⬜ pending |
| 02-05-T3 | 02-05 | 2 | SYNC-04 | T-02-05-* | Shared PlayerBar and the desktop-macos CI lane | auto | `<automated>` at 02-05-PLAN.md line 173 | ❌ W0 | ⬜ pending |
| 02-06-T1 | 02-06 | 2 | SYNC-04 | T-02-06-* | One imported file → sniff → test-decode → vault → Unfiled recording... | tracer e2e | `<automated>` at 02-06-PLAN.md line 91 | ❌ W0 | ⬜ pending |
| 02-06-T2 | 02-06 | 2 | SYNC-04 | T-02-06-* | Magic-byte sniffer over the full fixture matrix | auto | `<automated>` at 02-06-PLAN.md line 111 | ❌ W0 | ⬜ pending |
| 02-06-T3 | 02-06 | 2 | SYNC-04 | T-02-06-* | Importer rules — refusals, dedupe, hostile names, interruption, con... | auto | `<automated>` at 02-06-PLAN.md line 142 | ❌ W0 | ⬜ pending |
| 02-07-T1 | 02-07 | 2 | SET-01 | T-02-07-* | Enter a key → SecretStore → Test key → status glyph + word + time o... | tracer e2e | `<automated>` at 02-07-PLAN.md line 99 | ❌ W0 | ⬜ pending |
| 02-07-T2 | 02-07 | 2 | SET-01 | T-02-07-* | Key test is zero-spend and body-blind | auto | `<automated>` at 02-07-PLAN.md line 126 | ❌ W0 | ⬜ pending |
| 02-07-T3 | 02-07 | 2 | SET-01 | T-02-07-* | Sentinel privacy sweep over keys, downloads and sync, plus the rema... | auto | `<automated>` at 02-07-PLAN.md line 152 | ❌ W0 | ⬜ pending |
| 02-08-T1 | 02-08 | 3 | SYNC-01, UI-02 | T-02-08-* | wake → sync → download → row shows Safe → detail → Play loads the v... | tracer e2e | `<automated>` at 02-08-PLAN.md line 129 | ❌ W0 | ⬜ pending |
| 02-08-T2 | 02-08 | 3 | SYNC-01, UI-02 | T-02-08-* | Adaptive shell widths and every list/detail/import state | auto | `<automated>` at 02-08-PLAN.md line 156 | ❌ W0 | ⬜ pending |
| 02-09-T1 | 02-09 | 3 | SYNC-04 | T-02-09-* | Player interface → MediaController → PlaybackService (ExoPlayer) bu... | tracer e2e | `<automated>` at 02-09-PLAN.md line 94 | ❌ W0 | ⬜ pending |
| 02-09-T2 | 02-09 | 3 | SYNC-04 | T-02-09-* | AndroidDecodeCheck for imports, with its device suite | auto | `<automated>` at 02-09-PLAN.md line 116 | ❌ W0 | ⬜ pending |
| 02-10-T1 | 02-10 | 5 | SYNC-01, SYNC-05 | T-02-10-* | Zero list with known recordings → nothing changes → lasting banner ... | tracer e2e | `<automated>` at 02-10-PLAN.md line 118 | ❌ W0 | ⬜ pending |
| 02-10-T2 | 02-10 | 5 | SYNC-01, SYNC-05 | T-02-10-* | Full guard set, page reconcile, counts as queries, sync strip and S... | auto | `<automated>` at 02-10-PLAN.md line 149 | ❌ W0 | ⬜ pending |
| 02-10-T3 | 02-10 | 5 | SYNC-01, SYNC-05 | T-02-10-* | MCP hardening (SSE, drift, caps, tool errors) and the Plaud folder ... | auto | `<automated>` at 02-10-PLAN.md line 174 | ❌ W0 | ⬜ pending |
| 02-11-T1 | 02-11 | 5 | SYNC-01, SYNC-04, SET-01 | T-02-11-* | Mac host wired end to end — DesktopPlatform → AppGraph → Keychain +... | tracer e2e | `<automated>` at 02-11-PLAN.md line 115 | ❌ W0 | ⬜ pending |
| 02-11-T2 | 02-11 | 5 | SYNC-01, SYNC-04, SET-01 | T-02-11-* | Mac chrome — tray on close, 30-minute timer, File menu and drag ove... | auto | `<automated>` at 02-11-PLAN.md line 148 | ❌ W0 | ⬜ pending |
| 02-11-T3 | 02-11 | 5 | SYNC-01, SYNC-04, SET-01 | T-02-11-* | Real Plaud account on the packaged Mac app — connect, sync, downloa... | device/account (manual) + gate | `<automated>` at 02-11-PLAN.md line 174 | ❌ W0 | ⬜ pending |
| 02-12-T1 | 02-12 | 5 | SYNC-01, SYNC-04, SET-01, UI-02 | T-02-12-* | Android host wired end to end — Application graph, Keystore, Custom... | tracer e2e | `<automated>` at 02-12-PLAN.md line 116 | ❌ W0 | ⬜ pending |
| 02-12-T2 | 02-12 | 5 | SYNC-01, SYNC-04, SET-01, UI-02 | T-02-12-* | Backup exclusion and the periodic wake worker | auto | `<automated>` at 02-12-PLAN.md line 147 | ❌ W0 | ⬜ pending |
| 02-12-T3 | 02-12 | 5 | SYNC-01, SYNC-04, SET-01, UI-02 | T-02-12-* | Operator's Fold — device suites, real Plaud end to end, fold mid-pl... | device/account (manual) + gate | `<automated>` at 02-12-PLAN.md line 175 | ❌ W0 | ⬜ pending |
| 02-13-T1 | 02-13 | 6 | UI-02 | T-02-13-* | One sort/filter choice flows end to end — prefs → controller → pure... | tracer e2e | `<automated>` at 02-13-PLAN.md line 128 | ❌ W0 | ⬜ pending |
| 02-13-T2 | 02-13 | 6 | UI-02 | T-02-13-* | Calendar month grid and the filters surface | auto | `<automated>` at 02-13-PLAN.md line 152 | ❌ W0 | ⬜ pending |
| 02-13-T3 | 02-13 | 6 | UI-02 | T-02-13-* | Flat folders (create, rename, undoable delete, move) and recording ... | auto | `<automated>` at 02-13-PLAN.md line 180 | ❌ W0 | ⬜ pending |
| 02-14-T1 | 02-14 | 6 | SYNC-04 | T-02-14-* | One shared file → AndroidImport → shared importer → vault row (Phas... | tracer e2e | `<automated>` at 02-14-PLAN.md line 88 | ❌ W0 | ⬜ pending |
| 02-14-T2 | 02-14 | 6 | SYNC-04 | T-02-14-* | SEND_MULTIPLE filter and the in-app SAF picker | auto | `<automated>` at 02-14-PLAN.md line 113 | ❌ W0 | ⬜ pending |
| 02-15-T1 | 02-15 | 7 | SYNC-04 | T-02-15-* | Drive connect → token with drive.file → list the app folder, end to... | tracer e2e | `<automated>` at 02-15-PLAN.md line 125 | ❌ W0 | ⬜ pending |
| 02-15-T2 | 02-15 | 7 | SYNC-04 | T-02-15-* | Settings Drive row, Mac wiring, build-only client config, spike run... | auto | `<automated>` at 02-15-PLAN.md line 162 | ❌ W0 | ⬜ pending |
| 02-15-T3 | 02-15 | 7 | SYNC-04 | T-02-15-* | Google Cloud setup (In production, drive.file) and the 30-minute D-... | device/account (manual) + gate | `<automated>` at 02-15-PLAN.md line 186 | ❌ W0 | ⬜ pending |
| 02-16-T1 | 02-16 | 6 | SYNC-01, SYNC-05 | T-02-16-* | Retire the Python probe end to end — files, CI step, every reference | tracer e2e | `<automated>` at 02-16-PLAN.md line 75 | ❌ W0 | ⬜ pending |
| 02-16-T2 | 02-16 | 6 | SYNC-01, SYNC-05 | T-02-16-* | Both devices, one session — same Plaud total; O-2 gap explained | device/account (manual) + gate | `<automated>` at 02-16-PLAN.md line 100 | ❌ W0 | ⬜ pending |
| 02-17-T1 | 02-17 | 8 | SYNC-04 | T-02-17-* | One Drive file id → ledger → importer with Drive MD5 → vault row (s... | tracer e2e | `<automated>` at 02-17-PLAN.md line 103 | ❌ W0 | ⬜ pending |
| 02-17-T2 | 02-17 | 8 | SYNC-04 | T-02-17-* | Build the variant raw/drive-spike.md names, with its Settings line ... | auto | `<automated>` at 02-17-PLAN.md line 136 | ❌ W0 | ⬜ pending |
| 02-17-T3 | 02-17 | 8 | SYNC-04 | T-02-17-* | Android DriveAuth over Play services AuthorizationClient | auto | `<automated>` at 02-17-PLAN.md line 162 | ❌ W0 | ⬜ pending |
| 02-18-T1 | 02-18 | 9 | SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01, UI-02 | T-02-18-* | Backstop renders → geometric checks → raw/sc4-render.md → README row | tracer e2e | `<automated>` at 02-18-PLAN.md line 89 | ❌ W0 | ⬜ pending |
| 02-18-T2 | 02-18 | 9 | SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01, UI-02 | T-02-18-* | Device proofs — SC-2 imports, plays and Drive inbox on both devices... | device/account (manual) + gate | `<automated>` at 02-18-PLAN.md line 118 | ❌ W0 | ⬜ pending |
| 02-18-T3 | 02-18 | 9 | SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01, UI-02 | T-02-18-* | Internal review, phase PR with a green full lane on HEAD, red-proof... | auto | `<automated>` at 02-18-PLAN.md line 147 | ❌ W0 | ⬜ pending |
| 02-19-T2 | 02-19 | 10 | SYNC-02 | T-02-19-* | Merge on green, main CI green, freeze proof | tracer e2e | `<automated>` at 02-19-PLAN.md line 107 | ❌ W0 | ⬜ pending |
| 02-20-T1 | 02-20 | 4 | SYNC-01, SET-01 | T-02-20-* | auth loss end to end — refresh invalid_grant → NEEDS_RECONNECT aler... | tracer e2e | `<automated>` at 02-20-PLAN.md line 113 | ❌ W0 | ⬜ pending |
| 02-20-T2 | 02-20 | 4 | SYNC-01, SET-01 | T-02-20-* | App(content) entry and the two host call sites | auto | `<automated>` at 02-20-PLAN.md line 147 | ❌ W0 | ⬜ pending |
| 02-20-T3 | 02-20 | 4 | SYNC-01, SET-01 | T-02-20-* | full-graph privacy sweep and the evidence helpers with their CI sel... | auto | `<automated>` at 02-20-PLAN.md line 181 | ❌ W0 | ⬜ pending |
| 02-21-T1 | 02-21 | 1 | SYNC-01, SYNC-02, UI-02 | T-02-21-* | sync without the folder mirror; legacy PLAUD rows and user moves survive sync | tracer e2e | `<automated>` at 02-21-PLAN.md line 107 | ❌ W0 | ⬜ pending |
| 02-21-T2 | 02-21 | 1 | SYNC-01, SYNC-02, UI-02 | T-02-21-* | dead folder API deleted; readOnlyEnum: tools called ⊆ enum, never get_note/get_transcript | auto | `<automated>` at 02-21-PLAN.md line 144 | ❌ W0 | ⬜ pending |
| 02-21-T3 | 02-21 | 1 | SYNC-01, SYNC-02, UI-02 | T-02-21-* | WINDOWS #35 probe retired; TOOL_MISSING gate and redacted error_text kept | auto | `<automated>` at 02-21-PLAN.md line 174 | ❌ W0 | ⬜ pending |
| 02-22-T1 | 02-22 | 2 | SYNC-01, SYNC-02 | T-02-22-* | download through get_file presigned_url end to end | tracer e2e | `<automated>` at 02-22-PLAN.md line 100 | ❌ W0 | ⬜ pending |
| 02-22-T2 | 02-22 | 2 | SYNC-01, SYNC-02 | T-02-22-* | duration verified in either unit; container and duration_unit facts; zip never committed | auto | `<automated>` at 02-22-PLAN.md line 140 | ❌ W0 | ⬜ pending |
| 02-22-T3 | 02-22 | 2 | SYNC-01, SYNC-02 | T-02-22-* | get_file id echo, not-ready wait, typed fields, presigned URL never leaks | auto | `<automated>` at 02-22-PLAN.md line 175 | ❌ W0 | ⬜ pending |
| 02-23-T1 | 02-23 | 3 | SYNC-01, SYNC-02, SYNC-05 | T-02-23-* | list through list_files end to end incl. a clamped page size | tracer e2e | `<automated>` at 02-23-PLAN.md line 119 | ❌ W0 | ⬜ pending |
| 02-23-T2 | 02-23 | 3 | SYNC-01, SYNC-02, SYNC-05 | T-02-23-* | page overflow/echo/repeat/cap, dedupe, typed fields, time formats, value-free page-1 facts | auto | `<automated>` at 02-23-PLAN.md line 161 | ❌ W0 | ⬜ pending |
| 02-24-T1 | 02-24 | 4 | SYNC-01, SYNC-02 | T-02-24-* | read-only enum = the five live tools; old tool names purged from main source | tracer e2e | `<automated>` at 02-24-PLAN.md line 81 | ❌ W0 | ⬜ pending |
| 02-24-T2 | 02-24 | 4 | SYNC-01, SYNC-02 | T-02-24-* | full shared + desktop JVM suites green on the final enum; FakePlaud clean; WINDOWS #39 fixed, #35/#38/#41 open | auto | `<automated>` at 02-24-PLAN.md line 105 | ❌ W0 | ⬜ pending |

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
