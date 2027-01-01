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

One row per task of the 44 plans (89 tasks), generated from each task's `<verify>` block. The command itself stays in the plan, so there is one copy. "❌ W0": the gate was run on 2026-12-29 before any code existed and ended with `MISSING:`, as it must; for 03-42 to 03-44 that was on 2027-01-01, before their code existed. The first row of a plan lists its threats.

| Task ID | Plan | Wave | Requirement | Threat Ref | Secure Behavior | Test Type | Automated Command | File Exists | Status |
|---------|------|------|-------------|------------|-----------------|-----------|-------------------|-------------|--------|
| 03-01-T1 | 01 | 1 | STT-01, STT-02 | T-03-01-1, T-03-01-2, T-03-01-3, T-03-01-SC | One run goes in as a job and comes back as lines | L: shared tests | `<automated>` at 03-01-PLAN.md line 108 (TranscriptRunTest) | ❌ W0 | ⬜ pending |
| 03-01-T2 | 01 | 1 | STT-01, STT-02 | as above | Downloads never notice the new kind, and CI watches from here on | L: shared tests | `<automated>` at 03-01-PLAN.md line 143 (LaneKindsTest, JobRunnerTest, DownloadJobTest, AppGraphE2ETest) | ❌ W0 | ⬜ pending |
| 03-04-T1 | 04 | 2 | UI-01 | T-03-04-1, T-03-04-2 | One silence rule, proven on samples | L: shared tests | `<automated>` at 03-04-PLAN.md line 94 (SilenceRuleTest) | ❌ W0 | ⬜ pending |
| 03-04-T2 | 04 | 2 | UI-01 | as above | The Mac player skips pauses and still knows where it is | L: desktop tests | `<automated>` at 03-04-PLAN.md line 128 (SkipSilenceTest) | ❌ W0 | ⬜ pending |
| 03-26-T1 | 26 | 2 | STT-01, STT-02 | T-03-26-1, T-03-26-2, T-03-26-3 | The rebuilt file holds the same packets | L: shared tests | `<automated>` at 03-26-PLAN.md line 97 (OggRebuildTest, OggDemuxTest) | ❌ W0 | ⬜ pending |
| 03-26-T2 | 26 | 2 | STT-01, STT-02 | as above | Payload key, query and line rule are exact | L: shared tests | `<automated>` at 03-26-PLAN.md line 126 (PayloadKeyTest, LineRuleTest) | ❌ W0 | ⬜ pending |
| 03-27-T1 | 27 | 2 | STT-01 | T-03-27-1, T-03-27-2, T-03-27-3, T-03-27-4 | Audio can leave for one address only | L: shared tests | `<automated>` at 03-27-PLAN.md line 95 (HttpGuardTest) | ❌ W0 | ⬜ pending |
| 03-27-T2 | 27 | 2 | STT-01 | as above | One request, whatever the network does (T-03, T-04) | L: shared tests | `<automated>` at 03-27-PLAN.md line 131 (DeepgramUploadEngineTest) | ❌ W0 | ⬜ pending |
| 03-41-T1 | 41 | 2 | STT-01 | T-03-41-1, T-03-41-2, T-03-41-3 | A paid request names the recording that caused it | L: shared tests | `<automated>` at 03-41-PLAN.md line 98 (RequestCostTest, TranscriptRunTest, MigrationTest, NoDeleteTriggerTest) | ❌ W0 | ⬜ pending |
| 03-41-T2 | 41 | 2 | STT-01 | as above | One way into the ledger, and it says UPLOADING | L: shared tests | `<automated>` at 03-41-PLAN.md line 133 (ProviderRequestOpenTest, RequestCostTest, TranscriptRunTest) | ❌ W0 | ⬜ pending |
| 03-02-T1 | 02 | 3 | STT-01, STT-02 | T-03-02-1, T-03-02-2, T-03-02-3, T-03-02-4, T-03-02-5, T-03-02-6 | The money triggers refuse the repeats they can see, and no allowed send | L: shared tests | `<automated>` at 03-02-PLAN.md line 112 (ProviderRequestTriggerTest, ProviderRequestOpenTest, RequestCostTest) | ❌ W0 | ⬜ pending |
| 03-02-T2 | 02 | 3 | STT-01, STT-02 | as above | Nothing in a transcript can be removed or silently rewritten, before and after migration | L: shared tests | `<automated>` at 03-02-PLAN.md line 148 (NoDeleteTriggerTest, MigrationTest) | ❌ W0 | ⬜ pending |
| 03-02-T3 | 02 | 3 | STT-01, STT-02 | as above | The new rows never print what they hold, and a gate can see a leak | L: shared tests | `<automated>` at 03-02-PLAN.md line 180 (ToStringPrivacyTest) | ❌ W0 | ⬜ pending |
| 03-28-T1 | 28 | 3 | STT-01, STT-02 | T-03-28-1, T-03-28-2, T-03-28-3 | One short recording, from the vault to lines in the database | L: shared tests | `<automated>` at 03-28-PLAN.md line 114 (TranscribeTracerTest) | ❌ W0 | ⬜ pending |
| 03-28-T2 | 28 | 3 | STT-01, STT-02 | as above | The app runs a requested transcription by itself | L: shared tests | `<automated>` at 03-28-PLAN.md line 144 (TranscribeLaneTest, AppGraphE2ETest) | ❌ W0 | ⬜ pending |
| 03-03-T1 | 03 | 4 | STT-01, STT-02, UI-01 | T-03-03-1, T-03-03-2, T-03-03-3 | Lines, the current line and "go there" without sound | L: shared tests | `<automated>` at 03-03-PLAN.md line 106 (TranscriptControllerTest, LibraryControllerTest) | ❌ W0 | ⬜ pending |
| 03-03-T2 | 03 | 4 | STT-01, STT-02, UI-01 | as above | Ask, wait, read and tap on the detail screen | L: shared tests | `<automated>` at 03-03-PLAN.md line 145 (TranscriptTapUiTest, RecordingDetailUiTest, AdaptiveShellUiTest, ConfirmDialogFocusTest) | ❌ W0 | ⬜ pending |
| 03-05-T1 | 05 | 5 | STT-01, STT-02 | T-03-05-1, T-03-05-2, T-03-05-3, T-03-05-4 | A runner that counts money before it spends it | L: shared tests; desktop tests; Python self-test | `<automated>` at 03-05-PLAN.md line 122 (SpendLedgerTest, TranscribeTracerTest) | ❌ W0 | ⬜ pending |
| 03-05-T2 | 05 | 5 | STT-01, STT-02 | as above | The operator enters the Deepgram key for the proof runner | operator: recorded answer | `<automated>` at 03-05-PLAN.md line 148 | ❌ W0 | ⬜ pending |
| 03-05-T3 | 05 | 5 | STT-01, STT-02 | as above | S-5, the first real request, and one real recording end to end | $: captured evidence | `<automated>` at 03-05-PLAN.md line 177 | ❌ W0 | ⬜ pending |
| 03-06-T1 | 06 | 6 | STT-01 | T-03-06-1, T-03-06-2, T-03-06-3 | Lost once, sent again; lost twice, ask | L: shared tests | `<automated>` at 03-06-PLAN.md line 114 (TranscribeResendTest, ProviderRequestTriggerTest, ProviderRequestOpenTest) | ❌ W0 | ⬜ pending |
| 03-06-T2 | 06 | 6 | STT-01 | as above | Killed at any step, paid once | L: shared tests | `<automated>` at 03-06-PLAN.md line 154 (TranscribeCrashTest, VaultCrashTest, JobRunnerTest) | ❌ W0 | ⬜ pending |
| 03-39-T1 | 39 | 7 | STT-01 | T-03-39-1, T-03-39-2, T-03-39-3, T-03-39-4, T-03-39-5 | Every answer has one outcome | L: shared tests | `<automated>` at 03-39-PLAN.md line 118 (TranscribeOutcomeTest, JobRunnerTest, TranscribeTracerTest) | ❌ W0 | ⬜ pending |
| 03-39-T2 | 39 | 7 | STT-01 | as above | Repeats are bounded, and a hold ends with its cause | L: shared tests | `<automated>` at 03-39-PLAN.md line 166 (TranscribeOutcomeTest, TranscribeResendTest, TranscribeLaneTest) | ❌ W0 | ⬜ pending |
| 03-07-T1 | 07 | 8 | STT-01, STT-06 | T-03-07-1, T-03-07-2, T-03-07-3 | Two lanes that never wait for each other | L: shared tests | `<automated>` at 03-07-PLAN.md line 105 (TwoLaneTest, AppGraphE2ETest, TranscribeLaneTest) | ❌ W0 | ⬜ pending |
| 03-07-T2 | 07 | 8 | STT-01, STT-06 | as above | Asking for a transcript is idempotent and free when already paid | L: shared tests | `<automated>` at 03-07-PLAN.md line 141 (TranscribeRequestsTest, TranscribeResendTest) | ❌ W0 | ⬜ pending |
| 03-08-T1 | 08 | 9 | STT-01, STT-11 | T-03-08-1, T-03-08-2, T-03-08-3 | A probe that breaks requests on purpose, and a reader for their cost | L: desktop tests | `<automated>` at 03-08-PLAN.md line 91 (BillingProbeTest) | ❌ W0 | ⬜ pending |
| 03-08-T2 | 08 | 9 | STT-01, STT-11 | as above | S-2, what a broken request costs | $: captured evidence | `<automated>` at 03-08-PLAN.md line 122 | ❌ W0 | ⬜ pending |
| 03-08-T3 | 08 | 9 | STT-01, STT-11 | as above | S-4, how long one hour takes, three times | $: captured evidence | `<automated>` at 03-08-PLAN.md line 150 | ❌ W0 | ⬜ pending |
| 03-09-T1 | 09 | 9 | UI-03 | T-03-09-1, T-03-09-2, T-03-09-3 | One state per recording, from one query | L: shared tests | `<automated>` at 03-09-PLAN.md line 100 (TranscriptStateTest, LibraryQueryTest, LibraryControllerTest, ToStringPrivacyTest, CountsDaoTest) | ❌ W0 | ⬜ pending |
| 03-10-T1 | 10 | 10 | UI-01, STT-01 | T-03-10-1, T-03-10-2, T-03-10-3 | The shared rule inside Android's audio sink | L: Android unit tests | `<automated>` at 03-10-PLAN.md line 99 (SilenceProcessorTest, PlayerAudioRulesTest) | ❌ W0 | ⬜ pending |
| 03-10-T2 | 10 | 10 | UI-01, STT-01 | as above | One private command, and choices that survive a slow connect | L: Android unit tests; device suite compiles | `<automated>` at 03-10-PLAN.md line 130 (RememberedCommandsTest, SkipSilenceCommandTest, PlayerStateMappingTest) | ❌ W0 | ⬜ pending |
| 03-10-T3 | 10 | 10 | UI-01, STT-01 | as above | The background worker starts only what it can finish | L: Android unit tests | `<automated>` at 03-10-PLAN.md line 160 (WakeDeadlineTest, DownloadsAppearTest, ManifestContractTest) | ❌ W0 | ⬜ pending |
| 03-11-T1 | 11 | 10 | STT-11 | T-03-11-1, T-03-11-2, T-03-11-3 | The plan and the time map | L: shared tests | `<automated>` at 03-11-PLAN.md line 112 (ChunkPlanTest, TimeMapPropertyTest) | ❌ W0 | ⬜ pending |
| 03-11-T2 | 11 | 10 | STT-11 | as above | Parts rebuilt from any place in a 30-hour file | L: shared tests | `<automated>` at 03-11-PLAN.md line 144 (OggRebuildTest, OggDemuxTest) | ❌ W0 | ⬜ pending |
| 03-11-T3 | 11 | 10 | STT-11 | as above | Parts in order, kept when done, planned shorter after a timeout | L: shared tests | `<automated>` at 03-11-PLAN.md line 184 (MultiPartTest, TranscribeResendTest, TranscribeCrashTest, TranscribeOutcomeTest) | ❌ W0 | ⬜ pending |
| 03-29-T1 | 29 | 10 | UI-03 | T-03-29-1, T-03-29-2 | Seven shapes, seven words, one badge component | L: shared tests | `<automated>` at 03-29-PLAN.md line 112 (StateChannelCensusTest, RenderBackstopTest, LibraryUiTest, VaultStateBadgeUiTest, AppThemeTest) | ❌ W0 | ⬜ pending |
| 03-13-T1 | 13 | 11 | STT-11, STT-12 | T-03-13-1, T-03-13-2, T-03-13-3 | Where to join, and who is who | L: shared tests | `<automated>` at 03-13-PLAN.md line 115 (SeamTest, MatchSpeakersTest) | ❌ W0 | ⬜ pending |
| 03-13-T2 | 13 | 11 | STT-11, STT-12 | as above | One transcript from many answers | L: shared tests | `<automated>` at 03-13-PLAN.md line 153 (AssemblyTest, TranscribeTracerTest, MultiPartTest) | ❌ W0 | ⬜ pending |
| 03-13-T3 | 13 | 11 | STT-11, STT-12 | as above | Thirty hours against a fake, killed at every state | L: shared tests | `<automated>` at 03-13-PLAN.md line 182 (ThirtyHourTest) | ❌ W0 | ⬜ pending |
| 03-30-T1 | 30 | 11 | UI-03 | T-03-30-1 | Filter by transcript, and two shared fixes | L: shared tests | `<automated>` at 03-30-PLAN.md line 106 (LibraryQueryTest, LocalPrefsTest, LibraryUiTest, SyncBannerUiTest, LibraryScreenUiTest, AppThemeTest) | ❌ W0 | ⬜ pending |
| 03-12-T1 | 12 | 12 | UI-01, STT-02 | T-03-12-1, T-03-12-2 | Lines and the rail, at every width | L: shared tests | `<automated>` at 03-12-PLAN.md line 115 (TranscriptListUiTest, TranscriptTapUiTest, RenderBackstopTest) | ❌ W0 | ⬜ pending |
| 03-12-T2 | 12 | 12 | UI-01, STT-02 | as above | Thirty hours of lines, loading and failure | L: shared tests | `<automated>` at 03-12-PLAN.md line 147 (TranscriptListUiTest, TranscriptControllerTest) | ❌ W0 | ⬜ pending |
| 03-15-T1 | 15 | 12 | STT-12, STT-02 | T-03-15-1, T-03-15-2, T-03-15-3 | Choosing samples, building the recording, measuring agreement | L: shared tests; desktop tests; Python self-test | `<automated>` at 03-15-PLAN.md line 108 (SampleChooserTest, SpeakerAgreementTest, MultiPartTest, TranscribeLaneTest) | ❌ W0 | ⬜ pending |
| 03-15-T2 | 15 | 12 | STT-12, STT-02 | as above | Run S-3, with and without samples | $: captured evidence | `<automated>` at 03-15-PLAN.md line 138 | ❌ W0 | ⬜ pending |
| 03-15-T3 | 15 | 12 | STT-12, STT-02 | as above | Keep what works, remove the other | L: shared tests | `<automated>` at 03-15-PLAN.md line 165 (MultiPartTest, ThirtyHourTest) | ❌ W0 | ⬜ pending |
| 03-31-T1 | 31 | 13 | UI-01 | T-03-31-1, T-03-31-2 | Follow the voice, stop when the user scrolls, come back on request | L: shared tests | `<automated>` at 03-31-PLAN.md line 107 (TranscriptFollowUiTest, PlayerBarUiTest, RecordingDetailUiTest, LibraryUiTest, LibraryScreenUiTest, RenderBackstopTest, AdaptiveShellUiTest) | ❌ W0 | ⬜ pending |
| 03-14-T1 | 14 | 14 | STT-06, STT-07, STT-01 | T-03-14-1, T-03-14-2 | Languages and prices as plain data | L: shared tests | `<automated>` at 03-14-PLAN.md line 121 (SttPriceTest, SttLanguagesTest) | ❌ W0 | ⬜ pending |
| 03-14-T2 | 14 | 14 | STT-06, STT-07, STT-01 | as above | One dialog, two titles, and the list of languages | L: shared tests | `<automated>` at 03-14-PLAN.md line 159 (TranscribeDialogUiTest, RecordingDetailUiTest, TranscriptControllerTest, ConfirmDialogFocusTest) | ❌ W0 | ⬜ pending |
| 03-33-T1 | 33 | 15 | UI-01 | T-03-33-1 | Skip silence in the player bar | L: shared tests | `<automated>` at 03-33-PLAN.md line 100 (PlayerBarUiTest, LocalPrefsTest, AdaptiveShellUiTest) | ❌ W0 | ⬜ pending |
| 03-32-T1 | 32 | 16 | UI-03, STT-01, STT-07 | T-03-32-1, T-03-32-2, T-03-32-3 | The card and the notice | L: shared tests | `<automated>` at 03-32-PLAN.md line 179 (TranscriptCardUiTest, RenderBackstopTest, TranscriptControllerTest, LocalPrefsTest, RecordingDetailUiTest, TranscribeDialogUiTest, AdaptiveShellUiTest) | ❌ W0 | ⬜ pending |
| 03-16-T1 | 16 | 17 | STT-01 | T-03-16-1, T-03-16-3, T-03-16-2 | Who is sent by itself | L: shared tests | `<automated>` at 03-16-PLAN.md line 146 (AutoTranscribeTest, LocalPrefsTest, TwoLaneTest) | ❌ W0 | ⬜ pending |
| 03-16-T2 | 16 | 17 | STT-01 | as above | The switch, and a key that wakes the lane | L: shared tests | `<automated>` at 03-16-PLAN.md line 178 (SettingsUiTest, SettingsControllerTest, SettingsKeysUiTest, AutoTranscribeTest) | ❌ W0 | ⬜ pending |
| 03-17-T1 | 17 | 17 | STT-04, STT-07 | T-03-17-1, T-03-17-2, T-03-17-3 | Edits and find as pure functions | L: shared tests | `<automated>` at 03-17-PLAN.md line 109 (EditsTest, FindReplaceTest, LineRuleTest) | ❌ W0 | ⬜ pending |
| 03-17-T2 | 17 | 17 | STT-04, STT-07 | as above | Save, replace, restore, undo, rename | L: shared tests | `<automated>` at 03-17-PLAN.md line 142 (TranscriptEditsTest, SpeakerNameTest, TranscriptControllerTest, ToStringPrivacyTest) | ❌ W0 | ⬜ pending |
| 03-19-T1 | 19 | 17 | UI-01, STT-07 | T-03-19-1, T-03-19-2 | Typing belongs to the text field | CI: compiles; run by CI; Python self-test | `<automated>` at 03-19-PLAN.md line 94 | ❌ W0 | ⬜ pending |
| 03-34-T1 | 34 | 18 | UI-03, STT-01 | T-03-34-1, T-03-34-2, T-03-34-3 | Five banners and one question | L: shared tests | `<automated>` at 03-34-PLAN.md line 140 (SyncBannerUiTest, LibraryControllerTest, LibraryScreenUiTest, ConfirmDialogFocusTest, AdaptiveShellUiTest) | ❌ W0 | ⬜ pending |
| 03-35-T1 | 35 | 18 | STT-06, STT-04, STT-07 | T-03-35-1, T-03-35-2 | A new run keeps both | L: shared tests | `<automated>` at 03-35-PLAN.md line 122 (RerunEditsTest, AssemblyTest, TranscribeRequestsTest, TranscriptEditsTest) | ❌ W0 | ⬜ pending |
| 03-18-T1 | 18 | 19 | STT-11, STT-01 | T-03-18-1, T-03-18-2, T-03-18-3 | Count Plaud's MP3 files | L: captured evidence | `<automated>` at 03-18-PLAN.md line 96 | ❌ W0 | ⬜ pending |
| 03-18-T2 | 18 | 19 | STT-11, STT-01 | as above | Refuse before spending | L: shared tests | `<automated>` at 03-18-PLAN.md line 128 (TooLongTest, Mp3LengthTest, TranscriptCardUiTest, LibraryControllerTest, TranscribeOutcomeTest, JobRunnerTest) | ❌ W0 | ⬜ pending |
| 03-18-T3 | 18 | 19 | STT-11, STT-01 | as above | Cut MP3 on frame borders, only if the count says so | L: shared tests | `<automated>` at 03-18-PLAN.md line 158 (ChunkPlanTest, TooLongTest, Mp3FramesTest) | ❌ W0 | ⬜ pending |
| 03-36-T1 | 36 | 19 | STT-07, UI-01 | T-03-36-1, T-03-36-2, T-03-36-3 | The line menu and the editor | L: shared tests; one case compiles here and runs in CI | `<automated>` at 03-36-PLAN.md line 137 (TranscriptEditUiTest, RenderBackstopTest, TranscriptListUiTest, TranscriptControllerTest) | ❌ W0 | ⬜ pending |
| 03-20-T1 | 20 | 20 | STT-11, STT-12, STT-02 | T-03-20-1, T-03-20-2, T-03-20-3 | The pass list and the harness layout as code | L: desktop tests; Python self-test | `<automated>` at 03-20-PLAN.md line 113 (ProofReportTest, HarnessFilesTest) | ❌ W0 | ⬜ pending |
| 03-20-T2 | 20 | 20 | STT-11, STT-12, STT-02 | as above | Seven golden clips through the app | $: captured evidence | `<automated>` at 03-20-PLAN.md line 137 | ❌ W0 | ⬜ pending |
| 03-20-T3 | 20 | 20 | STT-11, STT-12, STT-02 | as above | Build 30 hours and start the run | $: captured evidence | `<automated>` at 03-20-PLAN.md line 163 | ❌ W0 | ⬜ pending |
| 03-37-T1 | 37 | 20 | STT-04, STT-07, STT-06 | T-03-37-1, T-03-37-2 | Names and Undo | L: shared tests | `<automated>` at 03-37-PLAN.md line 114 (SpeakerRenameUiTest, TranscriptEditUiTest, RenderBackstopTest, FolderNamesUiTest, ConfirmDialogFocusTest, LibraryScreenUiTest) | ❌ W0 | ⬜ pending |
| 03-40-T1 | 40 | 20 | STT-07 | T-03-40-1, T-03-40-2, T-03-40-3 | Every way out of the app saves | L: desktop tests; Android unit tests | `<automated>` at 03-40-PLAN.md line 91 (QuitTest, HostGatesTest) | ❌ W0 | ⬜ pending |
| 03-21-T1 | 21 | 21 | STT-07 | T-03-21-1, T-03-21-2 | Find, count, replace, undo | L: shared tests | `<automated>` at 03-21-PLAN.md line 111 (FindReplaceUiTest, RenderBackstopTest, TranscriptListUiTest, TranscriptControllerTest) | ❌ W0 | ⬜ pending |
| 03-21-T2 | 21 | 21 | STT-07 | as above | The Mac's shortcuts | CI: compiles; run by CI | `<automated>` at 03-21-PLAN.md line 141 | ❌ W0 | ⬜ pending |
| 03-22-T1 | 22 | 21 | STT-11, STT-12, STT-02 | T-03-22-1, T-03-22-2 | The verdict on 30 hours | L: captured evidence | `<automated>` at 03-22-PLAN.md line 93 | ❌ W0 | ⬜ pending |
| 03-22-T2 | 22 | 21 | STT-11, STT-12, STT-02 | as above | The golden clips' score | L: captured evidence | `<automated>` at 03-22-PLAN.md line 118 | ❌ W0 | ⬜ pending |
| 03-22-T3 | 22 | 21 | STT-11, STT-12, STT-02 | as above | A scorer for two real windows | L: Python self-test | `<automated>` at 03-22-PLAN.md line 152 | ❌ W0 | ⬜ pending |
| 03-23-T1 | 23 | 22 | UI-01, UI-03, STT-01 | T-03-23-1, T-03-23-2 | Contrast, targets, emphasis, words | L: shared tests; captured evidence | `<automated>` at 03-23-PLAN.md line 93 (RenderedContrastTest, TargetCensusTest, EmphasisCensusTest, CopyRulesTest, SpendOnceUiTest, RenderBackstopTest, StateChannelCensusTest) | ❌ W0 | ⬜ pending |
| 03-23-T2 | 23 | 22 | UI-01, UI-03, STT-01 | as above | Nothing personal is logged | L: shared tests | `<automated>` at 03-23-PLAN.md line 118 (PrivacyLogTest, ToStringPrivacyTest) | ❌ W0 | ⬜ pending |
| 03-38-T1 | 38 | 22 | UI-01, STT-11 | T-03-38-1, T-03-38-2, T-03-38-3 | The Mac's numbers, and the two files for the Fold | L: shared tests; captured evidence | `<automated>` at 03-38-PLAN.md line 100 (TranscriptBudgetTest) | ❌ W0 | ⬜ pending |
| 03-38-T2 | 38 | 22 | UI-01, STT-11 | as above | A debug screen that cannot reach the vault, and its device suite | L: shared tests; Android unit tests; device suite compiles | `<automated>` at 03-38-PLAN.md line 132 (TranscriptFileTest, ManifestContractTest) | ❌ W0 | ⬜ pending |
| 03-42-T1 | 42 | 23 | STT-02, STT-11, STT-12 | T-03-42-1, T-03-42-2, T-03-42-3, T-03-42-4, T-03-42-5 | The words that one part heard alone stand in the pause of the other | L: shared tests | `<automated>` at 03-42-PLAN.md line 165 (HeardByOneTest, SeamTest, MatchSpeakersTest) | ❌ W0 | ⬜ pending |
| 03-42-T2 | 42 | 23 | STT-02, STT-11, STT-12 | as above | The stored run says where its words came from | L: shared tests | `<automated>` at 03-42-PLAN.md line 196 (AssemblyTest, RerunEditsTest) | ❌ W0 | ⬜ pending |
| 03-42-T3 | 42 | 23 | STT-02, STT-11, STT-12 | as above | Every stored run joined again, in numbers | L: Python self-test; captured evidence | `<automated>` at 03-42-PLAN.md line 239 | ❌ W0 | ⬜ pending |
| 03-43-T1 | 43 | 23 | STT-01, STT-06, UI-03 | T-03-43-1, T-03-43-2, T-03-43-3 | A file that is too large says that it is too large | L: shared tests | `<automated>` at 03-43-PLAN.md line 124 (ChunkPlanTest, TooLongTest, TranscriptControllerTest, TranscriptCardUiTest, CopyRulesTest) | ❌ W0 | ⬜ pending |
| 03-43-T2 | 43 | 23 | STT-01, STT-06, UI-03 | as above | The question counts only what would be sent | L: shared tests | `<automated>` at 03-43-PLAN.md line 161 (AutoTranscribeTest, LibraryControllerTest, TooLongTest) | ❌ W0 | ⬜ pending |
| 03-43-T3 | 43 | 23 | STT-01, STT-06, UI-03 | as above | Three promises in plain words, and a bound that holds | L: shared tests | `<automated>` at 03-43-PLAN.md line 202 (SettingsUiTest, RecordingDetailUiTest, TranscribeDialogUiTest, LibraryUiTest, SyncBannerUiTest, LibraryControllerTest, CopyRulesTest) | ❌ W0 | ⬜ pending |
| 03-44-T1 | 44 | 24 | STT-06, STT-07, STT-11, UI-03 | T-03-44-1, T-03-44-2, T-03-44-3, T-03-44-4, T-03-44-5, T-03-44-6, T-03-44-7 | A stopped write changes no setting, and a correction that could not be saved is there after a restart | L: shared tests | `<automated>` at 03-44-PLAN.md line 146 (LocalPrefsTest, TranscriptControllerTest, TranscriptEditUiTest, PrivacyLogTest, AutoTranscribeTest) | ❌ W0 | ⬜ pending |
| 03-44-T2 | 44 | 24 | STT-06, STT-07, STT-11, UI-03 | as above | The run that works speaks, and a refusal says what is true | L: shared tests | `<automated>` at 03-44-PLAN.md line 183 (LibraryQueryTest, TranscriptControllerTest, TranscribeRequestsTest, CopyRulesTest) | ❌ W0 | ⬜ pending |
| 03-44-T3 | 44 | 24 | STT-06, STT-07, STT-11, UI-03 | as above | Does a phone hold the end of a new run on 30 corrected hours? | L: shared tests; captured evidence | `<automated>` at 03-44-PLAN.md line 215 (RerunMemoryTest) | ❌ W0 | ⬜ pending |
| 03-24-T1 | 24 | 25 | STT-01, STT-02, STT-04, STT-06, STT-07, UI-01, UI-03 | T-03-24-1, T-03-24-2, T-03-24-3, T-03-24-4 | Prepare the session so that nothing has to be decided in it | L: Python self-test | `<automated>` at 03-24-PLAN.md line 121 | ❌ W0 | ⬜ pending |
| 03-24-T2 | 24 | 25 | STT-01, STT-02, STT-04, STT-06, STT-07, UI-01, UI-03 | as above | The one operator session, Mac and Fold | Fold + operator + $: captured evidence | `<automated>` at 03-24-PLAN.md line 156 | ❌ W0 | ⬜ pending |
| 03-25-T1 | 25 | 26 | STT-01, STT-02, STT-04, STT-06, STT-07, STT-11, STT-12, UI-01, UI-03 | T-03-25-1, T-03-25-2 | Verdicts and the evidence table | L: shared tests; captured evidence | `<automated>` at 03-25-PLAN.md line 96 (PayloadKeyTest) | ❌ W0 | ⬜ pending |
| 03-25-T2 | 25 | 26 | STT-01, STT-02, STT-04, STT-06, STT-07, STT-11, STT-12, UI-01, UI-03 | as above | Merge the pull request that carries 2.json | operator: recorded answer | `<automated>` at 03-25-PLAN.md line 160 | ❌ W0 | ⬜ pending |

*Status: ⬜ pending · ✅ green · ❌ red · ⚠️ flaky*

---

## Wave 0 Requirements

Each item is created by the plan that first needs it, test first; no later plan starts without it.

- [ ] `FakeDeepgram` in the `jvmTest` fakes (streaming body, byte count, speaker renumbering, kill, drop, any status): 03-06, extended in 03-13. A plain local server for the engine tests (`LocalDeepgram`): 03-27
- [ ] `SyntheticOgg`, a generator for long Ogg files in test code; nothing is committed under `fixtures/`: 03-11
- [ ] `MigrationTest` and `NoDeleteTriggerTest` extended for version 2: 03-02
- [ ] `SeededTranscript`, the 30-hour transcript shared by the UI tests, the Mac timing and the Fold: 03-12; its file for the Fold, and a 30-hour audio file: 03-38
- [ ] The proof runner, an operator tool outside `check`, with its spend ledger: 03-05
- [ ] `tools/proof/test_*.py`, run in CI in one loop: 03-05; `junit_cases.py` with `ci-cases.txt`, so that window and focus cases are seen to have run: 03-19
- [ ] `HeardByOneTest` and `test_rejoin.py`, the third step of the joining rule and its numbers: 03-42; `RerunMemoryTest`, a second run with corrections in a child process: 03-44
- [ ] `test_session.py`, the operator session on a fake phone: 03-24 Task 1

---

## Manual-Only Verifications

| Behavior | Requirement | Why Manual | Test Instructions |
|----------|-------------|------------|-------------------|
| The Deepgram key is put into the proof runner's own Keychain entry | STT-01 | No agent may read, print or type a key | 03-05, checkpoint task; then `key-check` prints one word |
| Keys in both apps; a recording transcribed on each device; quit during a run and with a draft open | STT-01, UI-03 | The operator's accounts, devices and real recordings | 03-24 Task 2, steps 1 to 4 and 7 |
| Skip silence, tapped word equals heard word | UI-01 | A person has to listen | 03-24 Task 2, steps 5 and 7, `(ATTESTED)` lines |
| Fold suites, D-15 budgets, folding with an open editor, phone keyboard | UI-01, UI-03 | Needs the unlocked Fold | 03-24 Task 2, steps 6 to 8 |
| Correcting two 5-minute windows of real recordings | STT-02, STT-07 | Only the operator knows what was said; real audio stays private | 03-24 Task 2, step 4; the score is numbers only |
| Every failed check of the 30-hour run: missing speech, the quiet line, the speaker line | STT-11 | Only the operator may accept a missed clause of D-10 | 03-25 Task 2, one question for each, asked before the merge |
| Success criterion 5: a second run keeps the corrections, but not every speaker name | STT-06, STT-07 | Only the operator may change what the phase promised | 03-25 Task 2, asked before the merge |
| The merge that carries `2.json` | all | One-way door (D-11) | 03-25 Task 2, `checkpoint:decision` |
| Acceptance of the phase | all | The operator's judgement | `/gsd-verify-work` after 03-25 |

---

## Validation Sign-Off

- [x] All tasks have `<automated>` verify or Wave 0 dependencies (89 of 89 tasks)
- [x] Sampling continuity: no 3 consecutive tasks without automated verify
- [x] Wave 0 covers all MISSING references
- [x] No watch-mode flags
- [ ] Feedback latency < 240s: a design rule for every command; measured at execution
- [ ] `nyquist_compliant: true` set in frontmatter: false until the line above is measured; 03-25 Task 1 settles both

**Approval:** pending
