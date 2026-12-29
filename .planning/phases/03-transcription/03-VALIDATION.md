---
phase: "3"
slug: "transcription"
# status lifecycle: draft (seeded by plan-phase) → validated (set by validate-phase §6)
# audit-milestone §5.5 distinguishes NOT-VALIDATED (draft) from PARTIAL (validated + nyquist_compliant: false) (#2117)
status: draft
nyquist_compliant: false
wave_0_complete: false
created: "2026-12-29"
---

# Phase 3 — Validation Strategy

> Per-phase validation contract for feedback sampling during execution. Source: `03-RESEARCH.md` § Validation Architecture. The full requirement and trust-contract → test map lives there; this file is the sampling contract plus the per-task map the plans fill in. `nyquist_compliant` stays `false` until the planner has filled the per-task map below and the sign-off list holds.

---

## Test Infrastructure

| Property | Value |
|----------|-------|
| **Framework** | kotlin-test, kotlinx-coroutines-test, Compose `v2.runComposeUiTest`, Room `MigrationTestHelper`, AndroidJUnitRunner on the Fold, Python stdlib asserts for `scripts/test_*.py` |
| **Config file** | none separate: test dependencies live in each `build.gradle.kts` |
| **Quick run command** | `JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw :shared:jvmTest --tests '<filter>'` |
| **Full suite command** | CI on the pull request: `./gradlew check :androidApp:assembleDebug` and the `desktop-macos` job. CI is the only verdict |
| **Estimated runtime** | measured per task at execution; no agent step may wait more than about 4 minutes |

**Lanes** (from `03-RESEARCH.md`):

| Lane | What runs there |
|---|---|
| **L** | local and hidden: no window, no focus, no sound (`JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true`) |
| **CI** | window, focus and audio tests; never on the operator's Mac |
| **Fold** | one bundled device session with the operator |
| **$** | real Deepgram spend, run through the proof runner's ledger (runaway stop US$60, 03-CONTEXT D-10) |

Every row of the map also runs in CI, except the Fold and $ lanes.

---

## Sampling Rate

- **After every task commit:** the task's own `--tests` filter, plus `bash scripts/no-delete-scan.sh`.
- **After every plan wave:** `scripts/gw :shared:jvmTest` hidden, `:androidApp:testDebugUnitTest` if Android changed, then push and read CI.
- **Before `/gsd-verify-work`:** CI green on the head commit, the $ evidence files, and the one Fold session captured.
- **Max feedback latency:** 240 seconds per verify command inside an agent; longer runs belong to CI.

---

## Per-Task Verification Map

*To be filled by the planner: one row per task of every `03-NN-PLAN.md`, taken from that task's `<verify>` block.*

| Task ID | Plan | Wave | Requirement | Threat Ref | Secure Behavior | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|------------|-----------------|-----------|-------------------|-------------|--------|

*Status: ⬜ pending · ✅ green · ❌ red · ⚠️ flaky*

---

## Wave 0 Requirements

From `03-RESEARCH.md` § Wave 0 gaps. The planner confirms each against the plan that creates it.

- [ ] `FakeDeepgram` in the `jvmTest` fakes: streaming body, byte count, speaker renumbering, kill, drop, any status
- [ ] A synthetic long Ogg generator in test code (nothing large committed; every tracked fixture needs a `SHA256SUMS` line)
- [ ] `MigrationTest` table and index lists extended for v2
- [ ] A seeded 30-hour transcript builder, shared by the UI test and the Fold run
- [ ] The proof runner as an operator-only Gradle task, never part of `check`

---

## Manual-Only Verifications

*To be filled by the planner from the plans' `checkpoint:human-*` tasks (key entry, the Fold session, the two real-recording windows of D-21, the one-way `2.json` merge).*

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|

---

## Validation Sign-Off

- [ ] All tasks have `<automated>` verify or Wave 0 dependencies
- [ ] Sampling continuity: no 3 consecutive tasks without automated verify
- [ ] Wave 0 covers all MISSING references
- [ ] No watch-mode flags
- [ ] Feedback latency < 240s
- [ ] `nyquist_compliant: true` set in frontmatter

**Approval:** pending
