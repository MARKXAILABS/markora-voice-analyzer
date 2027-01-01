# Phase 03 — Plan-checker issues log

Checker returns are verbatim except that absolute paths were made repository-relative (public repository).

## Iteration 1 — 2026-12-29

Total: 21 BLOCKER, 41 WARNING, 10 INFO. Checker returns below are verbatim (headings lowered two levels).

### Checker A (03-01 to 03-08)

#### ISSUES FOUND

**Phase:** 03-transcription, checker A, range 03-01 to 03-08
**Plans checked:** 8
**Issues:** 4 blockers, 10 warnings, 2 info

**Money-safety order holds.** The triggers (03-02) land before the first paid request (03-05, about US$0.06). The resend bound, the kill tests and the second lane (03-06, 03-07) land before the US$1.25 of 03-08. I walked the two money triggers over every resend, 504 and 5xx path and found none that pays twice. The schema 1 to 2 migration design is sound.

#### Issues

```yaml
issues:
  - plan: "03-06"
    dimension: source_grounding
    severity: blocker
    task: 1
    required_property: "Ledger.decide has a defined result for every stored state of a key, and always uses a DONE row of that key when one exists (D-02: 'Before each send, look up DONE by payloadKey and use it')"
    description: >
      03-CONTRACTS.md, anchor 'read from rows only, on the newest row' (C-05). SendDecision is UseAnswer, Send, AskUser or GiveUp.
      (a) No result exists for a newest row in UPLOADING or SENT. 03-RESEARCH.md Pattern 4 'The rule, read from rows only' has no line for it either.
      The state is reachable: two recordings share a hash (03-06 'otherJobsLiveRequestUntouched', 03-07 'duplicateSharesPayment'), or a job lease expires while the Mac sleeps (D-01).
      The test only says the SENT row is not marked lost, never what the second job does. An invented Send hits the trigger, and JobRunner.runHandler turns that throw into a counted Retry(NETWORK), so the job drifts to FAILED.
      (b) 'Newest' is ordered by startedAtMs, a wall clock. LOST at t=100, clock set back, re-send DONE at t=50: the newest row is the LOST one, so decide says Send, the trigger refuses, and the job never reaches its paid answer.
      The triggers prevent a double charge in both cases. The defect is a stuck job and an unused paid answer.
    fix_hint: "Look up DONE first, add a Wait result for a live row that costs no attempt, order by link or id, and add decisionTable cases for UPLOADING, SENT, and DONE older than LOST"

  - plan: "03-06"
    dimension: scope_reduction
    severity: blocker
    task: 2
    required_property: "T-05 is proven as locked, including a failed UPDATE of the DONE write in a process that stays alive, with a defined ledger state afterwards"
    description: >
      03-CONTEXT.md row T-05 names the proof 'Failed UPDATE; malformed 200 leaves DONE'. grep -i 'failed update' over all plans gives 0 hits.
      03-06 covers malformed200 and process kills only. If markDone throws (disk full, busy), JobRunner.runHandler catches Exception and returns a counted Retry(NETWORK).
      The row stays SENT with no live request until the next app start, because C-05 says 'Nothing else marks a SENT row lost except the request's own failure path' and does not say whether a failed store is that path.
    fix_hint: "Add a case where the DONE UPDATE throws once: state the row's end state and the exact request count; retrying the local write while the bytes are in memory is one route"

  - plan: "03-01"
    dimension: gate_soundness
    severity: blocker
    task: 2
    required_property: "The gate fails when the DEEPGRAM_LISTEN guard does not refuse a wrong method, path, host, missing or false opt-out, or byte-array body"
    description: >
      03-01-PLAN.md, anchor 'ck shared/build/test-results/jvmTest com.markxailabs.markora.net.HttpGuardTest;' passes no case names. The only other check is grep -q 'DEEPGRAM_LISTEN', which a comment satisfies.
      The action says 'keep the test that every audience is covered'. HttpGuardTest.kt has no such test: its loops run over the hand-written VALID list and nothing compares that list with Audience.entries.
      Broken world: audience added, host allowed, no listen-shape check, no cases written. The gate stays green. It is the only proof of the D-20 must_have and of the first prohibition in this plan.
    fix_hint: "Name the guard cases in <behavior> and in the ck call, and add a real assertion that every Audience entry has a valid request"

  - plan: "03-01"
    dimension: scope_sanity
    severity: blocker
    task: 1
    required_property: "Each plan, and each task, stays within what one executor can finish at quality"
    description: >
      34 files in the plan (blocker threshold 15) and 29 in Task 1 alone (red flag 10). estimate 230000 tokens against a 100000 budget, ratio 2.3, confidence low.
      Task 1 holds the frozen-schema entities, a migration, the job-lane change, an Ogg writer, the upload client, the ledger, the assembler and a test server behind one gate of four cases.
      The tables and the audio writer are the parts most costly to get wrong, and they share the first commit with everything else.
    fix_hint: "Split the tracer, for example schema, DAOs and lane kinds first, then Ogg rebuild, upload and assembly; the vertical slice then ends in the second plan"

  - plan: "03-06"
    dimension: startability
    severity: warning
    task: 3
    required_property: "An answer over the size limit has one defined outcome that never leads to a second paid send"
    description: >
      03-06 anchor 'malformed200, shortAudio200, hugeAnswer: DONE with bytes' contradicts C-06 'refuses an answer over 256 MiB'.
      ListenResult (Answer, Http, Broken, NoKey, KeyUnreadable) has no value for a refused answer. Mapped to Broken after SENT it becomes LOST and is sent and paid again.
    fix_hint: "Add a TooLarge result that ends as Failed without a re-send, or define hugeAnswer as the gunzip limit"

  - plan: "03-06"
    dimension: source_grounding
    severity: warning
    task: 3
    required_property: "The client can tell 'no key' from 'key store unreadable' through the API it is told to use"
    description: >
      C-06 says it 'reads the key through ProviderKeys.read' and returns NoKey or KeyUnreadable.
      ProviderKeys.kt 'internal suspend fun read' returns Secret?, null for Missing, Unavailable and Corrupt alike. ProviderKeys.kt is in no plan's file list.
      last4() does return StorageUnavailable, so lockedKeychainIsNotNoKey is reachable, but not as written.
    fix_hint: "Say that a null read is followed by last4(), or add a typed read and list the file"

  - plan: "03-06"
    dimension: numeric_claim_authority
    severity: warning
    task: 3
    required_property: "The stated number of outcome rows equals the table"
    description: "03-06 says 'all 13 rows of #c-06-http' twice (behavior and acceptance). The table in 03-CONTRACTS.md from 'broken before SENT' to 'AskUser' has 12 rows, so the acceptance criterion cannot be met as written."
    fix_hint: "Say 12, or name the missing row"

  - plan: "03-02"
    dimension: task_completeness
    severity: warning
    task: 3
    required_property: "Types that hold text or a payload key are specified as redacted, and the plan that must fix them lists their files"
    description: >
      Task 3 requires that Line, Word and all six entities print no text or payload key.
      C-02 orders redaction for four entities only ('toString() of provider_request, speaker, transcript_segment, transcript_edit'). transcript_chunk holds payloadKey, and C-09 defines Word as a plain data class with text.
      The fix lands in TranscriptEntities.kt and LineRule.kt, which 03-02 files_modified does not list.
    fix_hint: "Extend the C-02 sentence to transcript_chunk, Line and Word, or list both files in 03-02"

  - plan: "03-05"
    dimension: startability
    severity: warning
    task: 1
    required_property: "The new tools/proof self-tests can run in the CI job that is told to run them, and the gate proves that they do"
    description: >
      The step that runs the tools/ tests is in job 'secrets' of ci.yml (ubuntu-latest). Only 'build' and 'desktop-macos' install ffmpeg.
      test_plaud_shape.py turns a generated tone into Opus, which tools/make-plaud-shape-fixture.sh does with ffmpeg. detach.py uses caffeinate, which is macOS only.
      Whether the runner image ships ffmpeg is UNVERIFIED.
      The gate greps ci.yml for 'tools/proof/test_*.py', which a YAML comment satisfies.
    fix_hint: "Name the 'build' job for the loop, make caffeinate optional, and match an uncommented run line"

  - plan: "03-05"
    dimension: startability
    severity: warning
    task: 1
    required_property: "real-short picks a recording that the code of 03-01 can send"
    description: >
      'real-short copies one safe Plaud recording of 2 to 10 minutes' has no format condition. sc2-import.md lists 3 of 20 Plaud files as mp3.
      03-01 sends rebuilt Ogg/Opus only; other formats arrive in 03-11 ('otherFormatsGoWhole').
      An mp3 pick makes OggOpusReader throw, and the S-5 gate would report a false NO-GO on the design.
    fix_hint: "Add ext = 'ogg' to the query and say what happens when none is 2 to 10 minutes long"

  - plan: "03-08"
    dimension: gate_soundness
    severity: warning
    task: 2
    required_property: "The rule from log entries to cut_upload_billed is written before the run, and the gate checks it"
    description: >
      Task 1 says 'a missing entry is absent, never 0', and Task 2 says the log may lag. No rule says whether two absent cut uploads mean 'no' or 'unknown'.
      That word decides copy in 03-14 (its line 228). The gate accepts any of yes, no or unknown whatever the six case lines say, and puts no value check on dropped_after_body_billed.
    fix_hint: "Write 'absent gives unknown' and let the gate recompute it from the six lines"

  - plan: "03-08"
    dimension: gate_soundness
    severity: warning
    task: 3
    required_property: "The S-4 gate fails when a run timed out or lost its answer but core_ms stays 3300000"
    description: >
      The kill rule has two triggers: over 420 s, or a 504 or lost answer. The gate recomputes only the first ('w<=420 && c==3300000').
      A connection lost at 300 s passes with 55-minute cores. Status lines are captured but never checked.
    fix_hint: "Require status 200 and a lost=no line for s4a, s4b and s4c when core_ms is 3300000"

  - plan: "03-08"
    dimension: startability
    severity: warning
    task: 2
    required_property: "A detached run is read by a later task with a finished-run precondition (C-13), never waited for in the task that starts it"
    description: >
      Task 2 starts S-2 and S-4 detached, then reads the usage log 'once the run's log says finished' and 'again after the S-4 runs', all in the same task.
      Its precondition names no finished log and it has no 'return waiting' rule. Only Task 3 has one.
    fix_hint: "Split start and read, or give Task 2 the same waiting return as Task 3"

  - plan: null
    dimension: scope_sanity
    severity: warning
    required_property: "Each plan stays within the smart-zone budget and the per-plan file target"
    description: >
      Estimates over 100000 tokens: 03-03 170000 (1.7x, 15 files, at the blocker line), 03-06 170000 (1.7x, 13 files), 03-05 130000 (1.3x, 13 files), 03-07 110000 (1.1x, 8 files).
      Confidence is low, with no calibration samples. I judge these four finishable: their tasks are cohesive and each has its own gate. That is why 03-03 is a warning and 03-01 is not.
    fix_hint: "Move the lane task of 03-03 into its own plan if 03-01 is being split anyway"

  - plan: "03-07"
    dimension: source_grounding
    severity: info
    required_property: "Verification claims name a check that really runs"
    description: "03-07 <verification> says CI's Android unit suite proves DownloadsAppearTest and WakeScheduleTest compile. WakeScheduleTest is in androidApp/src/androidTest, and ci.yml runs only 'check :androidApp:assembleDebug'. It does not call wakeAndWait, so nothing breaks."
    fix_hint: "Drop WakeScheduleTest from that line"

  - plan: "03-07"
    dimension: verification_derivation
    severity: info
    required_property: "atMostTwoAtOnce states how its three recordings are queued"
    description: >
      JobRunner.runDue waits for its whole batch, and the lane copies the pending flag of AppGraph.wake. A recording requested while ONE long run is going therefore waits for that run to end.
      03-RESEARCH.md Pattern 8 accepts a wait behind two long jobs, not one. The case passes only if all three are queued before the first pass.
    fix_hint: "Queue all three first and record the limit in the KDoc, or let the lane claim new work while a slot is free"
```

#### Per-plan counts

| Plan | Wave | Premises read at source | Contradicted | Gates read | Pass in the broken world | Starts? |
|---|---|---|---|---|---|---|
| 03-01 | 1 | 16 | 1 (no "every audience" test) | 3 | 1 (Task 2) | yes |
| 03-02 | 2 | 9 | 0 | 3 | 0 | yes |
| 03-03 | 2 | 11 | 0 | 3 | 0 | yes |
| 03-04 | 2 | 7 | 0 | 2 | 0 | yes |
| 03-05 | 3 | 11 | 0 | 3 | 1, in part (Task 1, CI grep) | yes |
| 03-06 | 4 | 8 | 2 (`ProviderKeys.read`, 13 rows) | 3 | 0 (two missing cases are listed as issues) | stops in Task 1 at the undefined `decide` result |
| 03-07 | 5 | 6 | 1 (`WakeScheduleTest`) | 2 | 0 | yes |
| 03-08 | 6 | 5 | 0 | 3 | 2, in part (Tasks 2 and 3) | yes |

- Dimension 13: 73 premises read at source, 4 contradicted, 1 unverified (ffmpeg on the CI image). The per-plan totals are my own tally, not tool output.
- Dimension 14: 7/8 plans can start and reach their end state.
- Dimension 15: 22 gates read, 4 pass in the broken world (1 fully, 3 in part).
- **Probes:** path probe 70 commands and failing-direction probe 70 commands, none with a severity. `rt_lint --gate` passes.
- **Dependencies:** no wave or `depends_on` error in the range, and no two same-wave plans share a file anywhere in the phase.

**Confirmed at source**
- Both pinned payload keys recompute exactly.
- The five `due` / `nextWakeAt` call sites are as 03-01 states.
- `1.json` equals the one on main.
- The library query's job join already filters by kind, so new jobs cannot double rows.
- The no-delete scan accepts the wording of the new triggers.
- The default query matches `G2-stt.md` line 1.

#### Not checked

- **Nothing was compiled or run.** The Room migration output, the trigger SQL under SQLite and the OkHttp retry counts rest on the scratch runs in `03-RESEARCH.md`. I checked the trigger logic by reading it.
- **Deepgram's behaviour:** accepting the rebuilt file, the lag of its request log, and the key's right to read that log.
- **Operator data:** whether the library holds an Ogg recording of 2 to 10 minutes. I did not open the vault. The Phase 1 golden folder exists; I did not list its contents.
- **For checker C:** `03-RESEARCH.md` still has `## Open Questions` without a `(RESOLVED)` mark. Whole-phase coverage is theirs.

##### Recommendation

4 blockers and 10 warnings require revision. Three blockers are small text and test-list changes in `03-CONTRACTS.md`, `03-06-PLAN.md` and `03-01-PLAN.md`. The fourth is the split of 03-01.

### Checker B (03-09 to 03-16)

#### ISSUES FOUND

**Phase:** 03-transcription · **Plans checked:** 03-09 to 03-16 (8) · **Issues:** 6 blockers, 15 warnings, 5 info

All files below are in `.planning/phases/03-transcription/` unless a repository path is given.

#### Issues

```yaml
issues:
  # ---- BLOCKERS ----
  - plan: "03-13"
    dimension: startability
    severity: blocker
    task: 1
    required_property: "The seam rule and the test noLossNoRepeat can both hold: with part-to-part shifts up to 300 ms and no common gap of 300 ms, the rule must decide each word once, or the promise must be limited to what the rule can give"
    description: "Contradictory instruction. 03-13-PLAN.md, grep 'noLossNoRepeat', wants each source word exactly once over 5,000 cases with times shifted up to 300 ms. 03-CONTRACTS.md, grep 'chooseSeam', fixes the exact middle when there is no common gap, side by midpoint; text is never compared. I simulated that rule on 2,000 seeded lists of dense speech without a usable gap: 835 cases lost or repeated a word (424 lost, 415 repeated). A word near the middle has its midpoint on different sides in the two parts. With a common gap of 300 ms or more, no contradiction was found by reasoning."
    fix_hint: "For example, pair words near the seam by time overlap (not text) and let one part decide for both; or state a bounded loss for the no-gap case in the test, the must_have and the contract"

  - plan: "03-14"
    dimension: startability
    severity: blocker
    task: 2
    required_property: "Every fact the card prints has a named source that exists when 03-14 runs, and any DAO change it needs is declared and ordered against same-wave 03-13"
    description: "03-UI-SPEC.md, grep 'Deepgram is busy', separates 429, no connection and 5xx. Grep '28 of 33 parts' and '4 parts not sent yet' needs parts done, parts not sent and their price; grep 'being sent again' needs the request's resubmitOfId. 03-07-PLAN.md, grep 'Add `observeRuns', returns only the newest run, job state, error kind, next time and progress. shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt, grep 'is JobOutcome.RateLimited', stores a rate limit as JobErrorKind.NETWORK, so busy and offline look the same. No plan from 01 to 14 names a query for the newest request's status, its link or the part lengths. 03-14 lists no DAO file, and 03-13 (same wave 8, no edge) modifies TranscriptDao.kt."
    fix_hint: "Extend observeRuns in 03-07 with these columns, or add TranscriptDao.kt to 03-14 and order it after 03-13"

  - plan: "03-14"
    dimension: requirement_coverage
    severity: blocker
    task: 2
    required_property: "The overflow item 'Transcribe again…' is built and tested by a named task, since it is the only way to start a re-run (STT-06)"
    description: "03-UI-SPEC.md, grep 'Detail overflow, in order', places it in the detail overflow and gives it a second dialog title. A case-insensitive grep for 'transcribe again' over plans 12 to 25 finds only 03-24-PLAN.md, where the operator is told to use it. 03-14 claims 'Surfaces 5, 6 and 8 complete', but no action, behaviour or gate names the item or its title. 03-19 adds only 'Undo last change' to the overflow. A build without the item passes every gate."
    fix_hint: "Add the item, its title and 'Your edits and speaker names are kept.' to 03-14 Task 2, with a named case in RecordingDetailUiTest"

  - plan: "03-14"
    dimension: scope_sanity
    severity: blocker
    required_property: "One executor can finish the plan at quality"
    description: "24 files (limit 15), about 60 must_have truths, estimate 180,000 tokens against a budget of 100,000 (confidence low). It covers three UI surfaces: card, two dialogs with prices and languages, and the player chip. Task 2 alone touches 14 files and carries all the spend wording. I judge that it cannot be finished at quality in one run."
    fix_hint: "Task 3 (skip-silence chip) shares no logic with Task 2 and could be its own plan"

  - plan: "03-15"
    dimension: startability
    severity: blocker
    task: 1
    required_property: "The proof runner can switch samples on through a declared route, without an undeclared edit of a file that a same-wave plan changes"
    description: "03-15-PLAN.md, grep 'constructor flag is on', puts the flag on TranscribeJob. 03-CONTRACTS.md, grep 'It drives the real `AppGraph`', makes the runner go through AppGraph, which constructs TranscribeJob. No task says how the flag passes through. AppGraph.kt is not in 03-15's files_modified, and same-wave 03-16 modifies it. Without the route, run s3-samples cannot differ from s3-overlap."
    fix_hint: "Name the pass-through parameter, declare AppGraph.kt in 03-15 and order 03-15 and 03-16; or have an earlier plan add the seam"

  - plan: "03-15"
    dimension: gate_soundness
    severity: blocker
    task: 2
    required_property: "The gate fails when the evidence says GO although the speaker result misses 95%"
    description: "03-15-PLAN.md, grep 'VERDICT: (GO|NO-GO)'. The gate accepts either word on line 1 and never compares it with the percentages. Broken world: line 1 'VERDICT: GO: …' with 'PROOF samples: drop' and both numbers at 70 passes. It is the only gate on the prohibition 'A result that misses 95% is never reported as a pass'."
    fix_hint: "Require NO-GO on line 1 whenever the computed keep/drop value is drop"

  # ---- WARNINGS ----
  - plan: "03-15"
    dimension: cross_plan_data_contracts
    severity: warning
    task: 1
    required_property: "Core + overlap + the largest sample set stays within the upload bound that the tests assert"
    description: "Grep 'It takes 100 ms more at the front'. 12 samples of 15.1 s = 181.2 s; with a 3,300 s core and 120 s overlap the part is 3,601.2 s. That breaks 'the part stays within 60 minutes' (samplesNeverShown), noUploadPassesTheLimit of 03-11 and D-08's 3 minutes. The same must_have says '15 s long'."
    fix_hint: "Count the 100 ms inside the 15 s"

  - plan: "03-15"
    dimension: gate_soundness
    severity: warning
    task: 3
    required_property: "The kept or dropped behaviour is proven by an executed test case, and a leftover flag fails the gate"
    description: "Grep 'case $C missing'. The gate only greps the case name in MultiPartTest.kt, which a comment satisfies; ck does not require $C in the JUnit file. 'No flag is left' has no check."
    fix_hint: "Add \"$C\" to the ck list and check that the flag name is gone"

  - plan: "03-11"
    dimension: gate_soundness
    severity: warning
    task: 1
    required_property: "The gate fails when the CORE_MS constant differs from the S-4 result"
    description: "Grep 'CORE_MS is not the S-4 result'. It accepts any line of ChunkPlan.kt that contains CORE_MS and the digits, comments included, and the tests compute from the constant. CORE_MS = 3_300_000 beside a comment with CORE_MS and 1800000 passes."
    fix_hint: "Match the declaration line only, or read the value in a test"

  - plan: "03-11"
    dimension: startability
    severity: warning
    task: 3
    required_property: "Expected request counts hold for both core lengths that S-4 may select"
    description: "Grep 'threePartsInOrder'. A 150-minute file gives 3 parts only with 55-minute cores; 1,800,000 ms gives 5. Task 1 frees only ChunkPlanTest from literal counts, while the criterion here is 'exact numbers in every case'."
    fix_hint: "Derive the file length from CORE_MS"

  - plan: "03-11"
    dimension: task_completeness
    severity: warning
    task: 3
    required_property: "The re-plan after a 504 is defined for a part that is already half a core or shorter"
    description: "Grep 'timeoutReplansOnce'. 'Half the core and a new key' is defined only for a full core. A short last part cut to half of CORE_MS keeps the same spans and the same key, so there is no new payload."
    fix_hint: "Halve the part's own core and add a short-last-part case"

  - plan: "03-09"
    dimension: gate_soundness
    severity: warning
    task: 2
    required_property: "The licence check fails when THIRD_PARTY.md was not updated for the new glyphs"
    description: "Grep \"grep -q 'Material Symbols' THIRD_PARTY.md\". The line is already there today ('Material Symbols Rounded (39 glyphs'), so the check cannot fail. The plan adds glyphs but does not list THIRD_PARTY.md in files_modified, so the count goes stale."
    fix_hint: "Check the new count and declare the file"

  - plan: "03-09"
    dimension: scope_sanity
    severity: warning
    required_property: "The plan stays within the per-plan budget"
    description: "25 files, estimate 180,000 tokens against 100,000 (confidence low). The table calls 15+ files a blocker. I judge it finishable, because most files get small edits and all but one exist at HEAD."
    fix_hint: "The Task 3 filter could be a separate plan"

  - plan: "03-12"
    dimension: scope_sanity
    severity: warning
    required_property: "The plan stays within the per-plan budget"
    description: "16 files, estimate 170,000 tokens against 100,000 (confidence low). Over the table's blocker line by one file; I judge it finishable."
    fix_hint: "None needed if the executor commits per task"

  - plan: "03-16"
    dimension: scope_sanity
    severity: warning
    required_property: "The plan stays within the per-plan budget"
    description: "21 files, estimate 170,000 tokens against 100,000 (confidence low). Three separable tasks on existing files; I judge it finishable, although it is over the table's blocker line."
    fix_hint: "Task 3 (banners) could be a separate plan"

  - plan: "03-12"
    dimension: dependency_correctness
    severity: warning
    task: 2
    required_property: "Every file that must change for the tests to compile is declared"
    description: "Task 2 changes RecordingDetail from PlayerState to a state flow ('small wrapper'). At HEAD, shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/LibraryUiTest.kt and LibraryScreenUiTest.kt call RecordingDetail( with a fixed PlayerState. Neither is in files_modified. One stale call breaks compilation of the whole jvmTest source set."
    fix_hint: "Add both files, or keep an overload that takes a fixed state"

  - plan: "03-14"
    dimension: dependency_correctness
    severity: warning
    task: 2
    required_property: "The wiring of new controller inputs is declared"
    description: "Grep 'add `LocalPrefs.transcribeNew` now'. The card model needs the switch, its Mac/Android default, key presence and the request acts. TranscriptController is constructed in AppGraph.kt, and LocalPrefs takes only dataDir (no isMac). AppGraph.kt is not in 03-14's files_modified."
    fix_hint: "Declare AppGraph.kt, or have 03-03 pass these inputs from the start"

  - plan: "03-14"
    dimension: verification_derivation
    severity: warning
    required_property: "Each must_have truth can be true when its own plan ends"
    description: "Grep 'UI E18-error' includes 'too long'. The plan's success criteria say 'except the too-long card, which 03-18 adds', and JobErrorKind.TOO_LONG first appears in 03-18."
    fix_hint: "Move 'too long' to a truth of 03-18"

  - plan: "03-16"
    dimension: source_grounding
    severity: warning
    task: 3
    required_property: "The ConfirmDialog instruction matches how ConfirmDialogFocusTest counts"
    description: "Grep 'extend the census map of `ConfirmDialogFocusTest`'. At source the map counts AlertDialog( per file; ConfirmDialog( calls are compared with confirms.size, and every entry is opened on SettingsScreen. 'Transcribe all…' is a ConfirmDialog in LibraryScreen, so extending the map does not make the suite pass. 03-14 has the same gap: replacing the ConfirmDialog of 03-03 also changes that count."
    fix_hint: "Say that the confirms list gets a host per entry, and what happens to the 03-03 entry"

  - plan: "03-16"
    dimension: gate_soundness
    severity: warning
    task: 3
    required_property: "Every named behaviour case is required by the gate"
    description: "twoAtMost and ordinalsUnchanged are in <behavior> but not in the ck list. ordinalsUnchanged protects Android notification ids (AndroidAlertNotifier.kt uses kind.ordinal). Leaving the case out passes."
    fix_hint: "Add both names to ck"

  - plan: null
    dimension: research_resolution
    severity: warning
    required_property: "03-RESEARCH.md carries no open question without a resolution"
    description: "Grep '## Open Questions': no (RESOLVED) suffix, five items, no inline marker. In 03-CONTRACTS.md, agreedAtMs settles item 1, MAX_COMPLETE_5XX item 2 and C-11 item 3. Items 4 and 5 (P-3, P-4) carry no marker."
    fix_hint: "Mark each item with its decision and name what still waits for the operator"

  # ---- INFO ----
  - plan: "03-10"
    dimension: scope_sanity
    severity: info
    required_property: "Estimates stay under the 100,000-token budget"
    description: "The remaining plans are also over it: 10 at 120,000, 11 at 140,000, 13 at 150,000, 15 at 120,000 (confidence low, no calibration samples). File counts are 10, 12, 10 and 11."
    fix_hint: "Advisory only"

  - plan: "03-14"
    dimension: gate_soundness
    severity: info
    task: 3
    required_property: "A guard names something this task creates, and each acceptance line has a check"
    description: "Grep 'QuietFilte' in the Task 3 gate: 03-09 already creates QuietFilterChip, so the guard is always satisfied (ck still fails correctly). The line 'no US$ literal outside SttPrice.kt' has no check."
    fix_hint: "Guard on the new chip case; add a grep for the literal"

  - plan: "03-15"
    dimension: task_completeness
    severity: info
    task: 2
    required_property: "It is clear who starts the second detached run"
    description: "Grep 'two detached runs, one after the other'. The executor returns while waiting, so nothing named starts s3-samples after s3-overlap."
    fix_hint: "Start one detached command that chains both"

  - plan: "03-09"
    dimension: gate_soundness
    severity: info
    task: 3
    required_property: "The chip census does not count the new component as a bare chip"
    description: "Grep 'noBareFilterChip'. 'QuietFilterChip(' contains 'FilterChip(', so a literal search needs a word boundary."
    fix_hint: "Search with a boundary"

  - plan: "03-11"
    dimension: task_completeness
    severity: info
    task: 3
    required_property: "The job outcome of a multi-part run is stated for the time between 03-11 and 03-13"
    description: "Grep 'until 03-13 it accepts one-part runs only'. 'Stops there with its answers kept' names no job state."
    fix_hint: "Name the outcome"
```

#### Per-plan counts

"Paths" are existing files the plan reads or edits, each confirmed in the tree. "Facts" are statements about existing code that I read at source. "From lower waves" are files that do not exist yet; each is created by a lower-wave plan.

| Plan | Paths at HEAD | Facts read | From lower waves | Gates read | Gates passing in the broken world | Can start and finish |
|---|---|---|---|---|---|---|
| 03-09 | 24 | 6 | 0 | 3 of 3 | 1 (T2, licence part) | yes |
| 03-10 | 8 | 9 | 1 | 3 of 3 | 0 | yes |
| 03-11 | 3 | 2 | 0 | 3 of 3 | 1 (T1, constant part) | yes |
| 03-12 | 10 | 4 | 1 | 3 of 3 | 0 | yes |
| 03-13 | 2 | 0 | 3 | 3 of 3 | 0 | no, Task 1 |
| 03-14 | 13 | 6 | 1 | 3 of 3 | 0 | no, Task 2 |
| 03-15 | 2 | 3 | 4 | 3 of 3 | 2 (T2, T3) | no, Task 1 |
| 03-16 | 20 | 9 | 0 | 3 of 3 | 1 (T3, two cases) | yes |

- `Dimension 13: 121 premises read at source, 1 contradicted, 3 unverified` (82 paths and 39 facts)
- `Dimension 14: 5/8 plans can start`
- `Dimension 15: 24 gates read, 5 pass in the broken world`

**Other results**
- **Probes:** both supplied probes show 0 blockers and 0 warnings (paths: not applicable; failing direction: ok).
- **`rt_lint --gate`:** PASS. It found 0 hard stops, 0 over-budget plans and 0 duplicated contracts.
- **Plan structure:** valid for all 8 plans.
- **Dependencies:** the graph has no cycles and the wave numbers agree. No two same-wave plans in the range declare the same file.
- **Tier map:** no task sits in the wrong tier.
- **Skip silence:** the package check in 03-10 is sound. Media3 1.11.1 rejects a connection whose package name does not match its uid.

#### What I could not check

- **Three unverified premises:**
  - Deepgram's live language list and prices (03-14 Task 1).
  - The archive item's current file names and sizes (03-15 Task 1).
  - Whether a `BaseAudioProcessor` subclass runs in a plain JVM unit test (03-10 Task 1). The bytecode suggests it does; I did not run it.
- **Line citations:** I matched the anchors for the premises counted above, not every line range in every `<read_first>`. One known gap is the cited line 154 of `JobDao.kt`; the statement it points to is at line 156.
- **Fact count:** I tallied the 39 facts from my notes after the reading, not with a script.
- **Gates:** I judged them by reading only, because Gradle was not allowed.
- **`03-UI-SPEC.md`:** I read it except for a few hundred characters at output joins and the last part of the UI Considerations table. Truths taken from those rows were not compared word for word.
- **`03-PATTERNS.md`:** I read the file classification table, but did not check each pattern excerpt against each plan.
- **Seam simulation:** it models the contract's rule on synthetic word lists, not real Deepgram answers. The 835 of 2,000 shows the contradiction exists; it is not an expected error rate.

##### Recommendation

6 blockers and 15 warnings require revision. Returning to planner with feedback.

### Checker C (03-17 to 03-25, whole-phase coverage)

#### ISSUES FOUND

**Phase:** 3, Transcription. **Plans checked:** 03-17 to 03-25 in full, plus whole-phase coverage over all 25.
**Issues:** 11 blockers, 16 warnings, 3 info

- Dimension 13: 73 `read_first` references checked by script, plus the premises named in the plan text; 5 contradicted, 3 unverified.
- Dimension 14: 6/9 plans can start and finish. 03-20, 03-22 and 03-24 hit a hard stop. 03-23 is counted as able to start, with a compile risk that is UNVERIFIED.
- Dimension 15: 24 gates read, 11 pass in the broken world.

File paths in the block are relative to `the repository root`. Plans are in `.planning/phases/03-transcription/`.

#### Issues

```yaml
issues:
  # ---------- BLOCKERS ----------
  - plan: "03-24"
    dimension: cross_plan_data_contracts
    severity: blocker
    required_property: "The D-21 reference is the corrected text of the run that was on screen while the operator corrected it"
    description: "03-24-PLAN.md 'Transcribe one of them again with the other setting' (step 5) comes before '6. Agent: `mac-facts`, `score <min1> <min2>`'. 03-22 T3 takes the current corrected text as the reference. After step 5 the shown run is the other setting's machine text plus carried edits, so the C2/C3 score is biased towards that run."
    task: 2
    fix_hint: "Score before the switch, or pin the reference to the run id that was corrected"

  - plan: "03-24"
    dimension: gate_soundness
    severity: blocker
    required_property: "The Fold gate fails when any device suite fails, crashes or runs 0 tests"
    description: "03-24-PLAN.md grep '^OK \\([0-9]+ tests?\\)$'. The checks were run on a sample block with 'FAILURES!!!', 'Failures: 1', 'OK (4 tests)' and 'EXIT=0': green. 'am instrument' exits 0 on test failures, and 'OK (0 tests)' also matches. This is the only Fold proof of T-14."
    task: 2
    fix_hint: "Refuse FAILURES!!! and crash lines; require a non-zero count per named suite"

  - plan: "03-24"
    dimension: startability
    severity: blocker
    required_property: "Every file that `fold-perf-file` pushes is produced at a known path by an earlier task"
    description: "03-24-PLAN.md grep 'the long synthetic audio'. 03-23 writes only shared/build/perf/vault.db; SyntheticOgg writes temporary files inside tests. No plan puts the 30-hour audio at a path. The `load_30h_file_ms` gate and the OggOpusReader memory budget need it."
    task: 1
    fix_hint: "Let 03-23's writesTheFoldFile also write the audio file beside vault.db"

  - plan: "03-24"
    dimension: gate_soundness
    severity: blocker
    required_property: "Before the 1 -> 2 schema step on the Fold's real vault, a complete copy exists and is proven to open at version 1"
    description: "03-24-PLAN.md grep 'copy the Fold' says only that the database is copied through run-as. It does not say to stop the app or to take the -wal and -shm files, and no gate opens the Fold copy; only the Mac copy is checked. A partial copy passes, and the migration is one-way (C-14)."
    task: 1
    fix_hint: "Stop the app, copy the db with its side files, open the copy read-only, check user_version 1 and row counts"

  - plan: "03-22"
    dimension: startability
    severity: blocker
    required_property: "`score_windows.py` and its test run with the interpreter that the gate, CI and `session.sh score` use"
    description: "03-22-PLAN.md grep 'python3 -I tools/proof/test_score_windows.py'. It builds on tools/stt-eval/eval.py, whose lines 24-25 import jiwer and indic_transliteration at the top. Measured: python3 -I -c 'import jiwer' -> ModuleNotFoundError. The CI loop over tools/proof/test_*.py from 03-05 uses the same plain python3 and would go red."
    task: 3
    fix_hint: "Run through the uv command with tools/stt-eval/requirements.txt in all three places"

  - plan: "03-22"
    dimension: gate_soundness
    severity: blocker
    required_property: "The NO-GO branch is green only when `same_voice_pct` is the sole failed check and all other measured values meet their limits"
    description: "03-22-PLAN.md grep 'checks_failed'. The gate was run on a sample block with parts_done 5/33, quiet_lines 0/6 and 'checks_failed: same_voice_pct quiet_lines parts_done': GREEN. awk '{print $3}' reads only the first word. This gate is the 30-hour proof of STT-03 and criterion 3."
    task: 1
    fix_hint: "Match the whole checks_failed line and require parts_done n/n, quiet_lines 6/6 and the time limits in both branches"

  - plan: "03-20"
    dimension: startability
    severity: blocker
    required_property: "The 30-hour run really resumes after its planned SIGKILL, by a mechanism that a plan builds and tests"
    description: "03-20-PLAN.md grep '`detach.py` starts it again'. 03-05-PLAN.md grep 'test_detach.py: the child survives' defines detach.py as launch, final line and refusal of a second start; nothing restarts a killed child. After the kill the log would end 'PROOF finished: no', and the precondition of 03-22 is never met."
    task: 1
    fix_hint: "Add a tested restart-once option to detach.py in 03-05 or 03-20, with the file listed"

  - plan: "03-19"
    dimension: key_links_planned
    severity: blocker
    required_property: "A draft survives leaving or quitting the app on both hosts, as the plan's truth says"
    description: "03-19-PLAN.md grep 'the host's pause': no file that carries a pause or quit signal is named. desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt grep 'TrayAction.Quit' calls appScope.cancel() and then exitApplication(), and onCloseRequest only sets windowVisible=false. A suspend save is not awaited there. No Phase 3 plan lists Main.kt or MainActivity.kt, and no test covers the quit path."
    task: 2
    fix_hint: "Add a host hook that flushes the draft before the scope is cancelled, plus a test"

  - plan: "03-17"
    dimension: scope_sanity
    severity: blocker
    required_property: "A plan changes fewer than 15 files"
    description: "03-17-PLAN.md grep 'files_modified:' lists 15 files over 3 tasks, which is at the blocker threshold."
    fix_hint: "Split off one task"

  - plan: "03-19"
    dimension: scope_sanity
    severity: blocker
    required_property: "A plan changes fewer than 15 files"
    description: "03-19-PLAN.md grep 'files_modified:' lists 17 files: keyboard ownership, menu, editor, draft rules, names and undo. The host wiring that is missing above would add more."
    fix_hint: "Separate the key handling and text fields from the menu, editor and undo"

  - plan: "03-23"
    dimension: scope_sanity
    severity: blocker
    required_property: "A plan changes fewer than 15 files"
    description: "03-23-PLAN.md grep 'files_modified:' lists 15 files, across renders, budgets and a new Android debug screen with its device suite."
    fix_hint: "Move the Fold perf screen, its suite and its data files into their own plan"

  # ---------- WARNINGS ----------
  - plan: "03-23"
    dimension: startability
    severity: warning
    required_property: "androidApp's debug activity can open the perf database with the classes it can see at compile time"
    description: "UNVERIFIED, no build was run. 03-23-PLAN.md grep 'TranscriptPerfActivity'. androidApp/build.gradle.kts has no room or sqlite line; shared/build.gradle.kts:60-61 uses implementation(...); no file under androidApp/src names VaultDatabase or openVaultDatabase. The plan lists no shared facade and no build-file change."
    task: 3
    fix_hint: "List a shared entry point that takes a file path and hides Room types"

  - plan: "03-24"
    dimension: gate_soundness
    severity: warning
    required_property: "The run-count check accepts every count of 2 or more"
    description: "03-24-PLAN.md grep 'runs_done: \\[2-9\\]'. Measured: 'PROOF runs_done: 12' is refused, and automatic runs can bring the count above 9."
    task: 2
    fix_hint: "Accept ([2-9]|[1-9][0-9]+)"

  - plan: "03-24"
    dimension: verification_derivation
    severity: warning
    required_property: "Criterion 5 (edits survive a new transcription) and the quit during a run are both shown on real data"
    description: "03-24-PLAN.md steps 3 to 5: both settings are paid for before the edits, so step 5 only switches to a kept result. No captured line shows that the quit in step 3 fell inside a run."
    task: 2
    fix_hint: "Start one new run after the edits; record a fact with parts done at the quit"

  - plan: "03-24"
    dimension: verification_derivation
    severity: warning
    required_property: "Every D-15 budget that the truth names has a line in the Fold evidence"
    description: "03-24-PLAN.md grep 'every D-15 budget'. The gate asks for first_text_ms, late_frames_pct, tap_hour29_ms and load_30h_file_ms; recomposition, find and memory have no line."
    task: 2
    fix_hint: "Add those lines, or narrow the truth"

  - plan: "03-23"
    dimension: gate_soundness
    severity: warning
    required_property: "shared/build/perf/vault.db exists whenever 03-24 needs it"
    description: "gradle.properties has org.gradle.caching=true, and jvmTest declares only the renders folder as output, so a cache hit does not restore the perf file. 03-24 T1 neither checks for it nor rebuilds it."
    task: 3
    fix_hint: "Declare the folder as a test output and check for the file in fold-perf-file"

  - plan: "03-23"
    dimension: gate_soundness
    severity: warning
    required_property: "An M-line without a measured pass fails the gate"
    description: "03-23-PLAN.md grep 'PROOF M-'. The check was run with 'PROOF M-02: not measured': green, because only 'pass=no' is refused. RenderBackstopTest is edited in this task but is not run by the gate."
    task: 1
    fix_hint: "Require pass=yes on every M line and add RenderBackstopTest to the run"

  - plan: "03-23"
    dimension: gate_soundness
    severity: warning
    required_property: "An instrument proves that the release manifest has no TranscriptPerfActivity"
    description: "03-23-PLAN.md grep 'release build' is acceptance text only. ManifestContractTest reads the merged debug manifest."
    task: 3
    fix_hint: "Check that the activity is declared only in androidApp/src/debug, or read the merged release manifest"

  - plan: "03-18"
    dimension: task_completeness
    severity: warning
    required_property: "MP3 files of unknown length are measured, and the app's behaviour for them is defined, before split_mp3 is final"
    description: "03-18-PLAN.md:85 says they 'are measured by reading their frame headers in Task 2'. Task 2's behaviour and action hold nothing on it, and the gate passes with mp3_unknown_length above 0. A long file could be missed by the 90-minute rule."
    task: 2
    fix_hint: "Add the frame scan as a behaviour, or require mp3_unknown_length: 0"

  - plan: "03-18"
    dimension: gate_soundness
    severity: warning
    required_property: "If split_mp3 is yes, coreFramesExactlyOnce is shown to have run and passed"
    description: "03-18-PLAN.md grep 'coreFramesExactlyOnce'. The yes-branch only greps the source for the name and does not read the result file with ck, so a skipped case passes. The run also lacks the hidden-window setting that the other gates use."
    task: 3
    fix_hint: "Use ck on the result file and the same JAVA_TOOL_OPTIONS"

  - plan: "03-19"
    dimension: gate_soundness
    severity: warning
    required_property: "The keyboard cases of T-15 are shown to have run"
    description: "03-19-PLAN.md grep 'keysWorkAgainAfterTheField'. The T1 gate only looks for case names in the source, which a comment satisfies, and compiles. buttonsKeepSpace, keysWorkAgainAfterTheField and arrowsMoveTheCaret are not in the gate at all. 03-21 T2 has the same gap for cmdZUndoesTranscript, cmdFWithoutTranscript, returnOnAFocusedLineGoesThere, cmdFOpensAndSelects and returnNextShiftReturnPrevious. .github/workflows/ci.yml uploads results only on failure, so a green CI run names no case."
    task: 1
    fix_hint: "Let CI run the ck name check on the desktop result files"

  - plan: "03-19"
    dimension: gate_soundness
    severity: warning
    required_property: "Every behaviour and every edited test of the plan is run by a gate"
    description: "03-19-PLAN.md grep 'tapStillNeverStarts': present as a T2 behaviour, missing from its ck list, and in no other plan. T3 edits RenderBackstopTest without running it."
    task: 2
    fix_hint: "Add both to the gates"

  - plan: "03-22"
    dimension: startability
    severity: warning
    required_property: "The task has a permitted end state for each possible result"
    description: "03-22-PLAN.md:85 allows a NO-GO finish only if S-3 already said NO-GO. If S-3 was GO, the 30-hour agreement is below 95% and the code holds nothing to fix, no end state is allowed."
    task: 1
    fix_hint: "Allow the same NO-GO record and send it to the operator in 03-25"

  - plan: "03-25"
    dimension: gate_soundness
    severity: warning
    required_property: "The final evidence belongs to the commit that is accepted"
    description: "03-25-PLAN.md grep 'ci_commit': only the shape is checked, it is never compared with HEAD, so an old green block passes. The README check only looks for rows, while the threat table says each file and claim is re-read by the gate."
    task: 1
    fix_hint: "Compare ci_commit with git rev-parse HEAD, and run evidence-block.sh for each README row"

  - plan: null
    dimension: nyquist_compliance
    severity: warning
    required_property: "03-VALIDATION.md has one readable Manual-Only table"
    description: ".planning/phases/03-transcription/03-VALIDATION.md grep 'Manual-Only Verifications': the table is repeated about five times with broken separator fragments ('----------|---')."
    fix_hint: "Keep one copy"

  - plan: "03-22"
    dimension: verification_derivation
    severity: warning
    required_property: "The threat table claims only what the gate does"
    description: "03-22-PLAN.md grep 'recompute': the table says the gates recompute from the block. Only requests against submissions is compared; the pass word itself is trusted."
    task: 1
    fix_hint: "Recompute the limits in the gate, or correct the sentence"

  - plan: "03-25"
    dimension: scope_sanity
    severity: warning
    required_property: "Defect fixing at the close is bounded and names its proof"
    description: "03-25-PLAN.md T1 item 3 fixes open defects with no files listed and no limit. A fix after 03-24 also leaves the device evidence on an older commit."
    task: 1
    fix_hint: "Send anything beyond a small fix to a gap plan, and name which device evidence must be captured again"

  # ---------- INFO ----------
  - plan: "03-19"
    dimension: source_grounding
    severity: info
    required_property: "The number of NameDialog call sites is right"
    description: "The plan says 'three uses of today'; measured 4: FolderPane.kt:88 and :91, RecordingDetail.kt:294 and :438."
    task: 3
    fix_hint: "Say four"

  - plan: "03-19"
    dimension: verification_derivation
    severity: info
    required_property: "The truth on Undo agrees with the UI-SPEC"
    description: "03-19-PLAN.md grep 'Every change offers Undo'; UI-SPEC decision 12 gives no Undo after a rename."
    fix_hint: "Name the exception"

  - plan: "03-20"
    dimension: nyquist_compliance
    severity: info
    required_property: "The lane label of a task that spends money shows it"
    description: "03-VALIDATION.md grep '03-20-T3': marked as local although it starts the US$10 run."
    task: 3
    fix_hint: "Use the paid label"
```

#### Per-plan counts

"References" are the `read_first` entries. Each one either exists today or is created by an earlier plan, and none is missing. All 5 line ranges given for existing files fall inside the file. "Contradicted" counts false statements about code or about another plan's output.

| Plan | Tasks | Files | References (today / earlier plan) | Contradicted | Gates | Pass in the broken world | Can finish |
|---|---|---|---|---|---|---|---|
| 03-17 | 3 | 15 | 10 (5/5) | 0 | 3 | 0 | yes |
| 03-18 | 3 | 12 | 9 (6/3) | 0 | 3 | 2 (T2, T3) | yes |
| 03-19 | 3 | 17 | 9 (6/3) | 2 | 3 | 2 (T1, T2) | yes, but the draft truth is not delivered |
| 03-20 | 3 | 9 | 7 (4/3) | 1 | 3 | 0 | **no** |
| 03-21 | 2 | 11 | 6 (3/3) | 0 | 2 | 1 (T2) | yes |
| 03-22 | 3 | 5 | 8 (4/4) | 1 | 3 | 1 (T1) | **no** |
| 03-23 | 3 | 15 | 12 (10/2) | 0 (1 unverified) | 3 | 2 (T1, T3) | compile risk |
| 03-24 | 2 | 4 | 6 (4/2) | 1 | 2 | 2 (T1, T2) | **no** |
| 03-25 | 2 | 6 | 6 (3/3) | 0 | 2 | 1 (T1) | yes |

#### Whole-phase coverage, all 25 plans

| Check | Result |
|---|---|
| Requirement ids | 9/9 claimed |
| D-01 to D-23, T-01 to T-18 | All in at least one `must_haves`. D-21 and T-14 are weakened by the blockers above. |
| Success criteria | All are planned. The proof of criterion 3 is unsound (03-22 T1), and criterion 5 is not shown on real data (03-24). |
| Edge probe items | 28/28 present |
| UI Considerations rows | 201/201, same text and same explicit/backstop kind as the UI-SPEC, no duplicates |
| Dependencies and waves | No cycle, waves consistent, no file edited by two plans that can run together |
| Lint gate (`rt_lint --gate`) | PASS: 0 hard stops, 0 over budget, 0 duplicated contracts, 440,313 bytes |
| Supplied probes | Verify paths: 70 commands, no finding. Failing direction: 70, no finding. |
| COVERAGE.md | Complete, with reasons |
| Operator checkpoints | 3 (05 T2, 24 T2, 25 T2), correctly typed as blocking, device requests bundled |
| Deferred items | No silence trimming or voice-note work planned; 03-25 searches for both |

At 15 or more files, 03-01 (34), 03-09 (25), 03-14 (24) and 03-16 (21) also cross the scope blocker threshold. They belong to checkers A and B, so they are not counted here.

#### Not checked

- **Builds and tests:** nothing was compiled or run, so the 03-23 Room visibility issue rests on the build files. The gates were judged by reading; only parts of the 03-22 T1, 03-23 T1 and 03-24 T2 gates were run, on sample text.
- **Deepgram, the Fold and the 30-hour material:** no request, download or device was used. The claims on price, billing, upload behaviour and run time are unverified here.
- **`adb`:** it is not on this shell's PATH. I did not check whether 03-24's script gives its full path.
- **Premise tally:** apart from the `read_first` references, I kept no exact per-plan count of the premises I read, so none is given.
- **Plans 01 to 16:** read for coverage and for what 17 to 25 need from them. Their own premises and gates belong to checkers A and B.

##### Recommendation

11 blockers and 16 warnings require revision. Returning to planner with feedback.

## Iteration 2 — 2026-12-29

Total: 5 BLOCKER, 27 WARNING, 18 INFO. Checker returns below are verbatim (headings lowered two levels).

### Checker A (03-01, 26, 27, 28, 02, 03, 05, 06, 07, 08)

#### ISSUES FOUND

**Plans checked:** 10 (03-01, 03-26, 03-27, 03-28, 03-02, 03-03, 03-05, 03-06, 03-07, 03-08)
**Issues:** 3 blockers, 5 warnings, 5 info

**Can a paid request start too early?** No.
- The first paid request is S-5 in 03-05 (wave 5, about US$0.06). It depends on 03-02, so the trigger pair and the spend stop are already in place.
- S-5 does run before the stored resend rule and the kill tests of 03-06. Until then a lost answer ends as `Failed(NETWORK)` and nothing sends twice. This is within the "more than cents" constraint.
- 03-08 depends on 03-07, so the larger spend comes after all of it.

**Does the bound hold?** Yes. I ran the planned trigger SQL and the `decide` rule in in-memory SQLite, over every 6-step sequence of lost, 504, 503 and broken upload. Without a tap, at most 2 possibly charged lost or 504 sends occur. The defect found is the opposite one: a send the user agreed to is refused (blocker 1).

#### Issues

```yaml
issues:
  - plan: "03-06"
    dimension: startability
    severity: blocker
    task: 1
    required_property: "Every send that Ledger.decide allows is accepted by the trigger pair; in particular one tap allows exactly one more send in every state that asks for a tap (T-02)"
    description: >
      Contradictory instruction. The decide rule (03-RESEARCH.md, grep 'same, with consent'; 03-CONTRACTS.md, grep 'otherwise the newest row decides') and
      no_double_submit (03-RESEARCH.md, grep "q.state <> 'FAILED'", which 03-02 must copy word for word) disagree.
      Executed: row A LOST; row B, the automatic re-send, FAILED with 504 and resubmitOfId = A; the user taps, so B.agreedAtMs is set.
      decide says Send(B). The insert is refused with 'no-double-submit: this audio was already sent', because the only child of A is FAILED.
      Control with B = LOST: accepted. In the 6-step model 1,504 runs end in such a refusal, and every one contains a 504.
      The throw becomes a counted Retry(NETWORK), so the job drifts to FAILED and 'Try again anyway' can never work for that part.
      The state stays reachable after 03-11. Files that are not Ogg/Opus cannot be cut and are re-sent with the same key
      (03-11-PLAN.md, grep 'a timeout sends it once more unchanged, then asks').
      decisionTable tests decide alone, and neither the 12 insert cases nor theWholeSequence contains LOST followed by 504.
    fix_hint: "In no_double_submit count a 504 child as an answered-for re-send: (q.state <> 'FAILED' OR q.httpStatus = 504). The same model then gives 0 refusals and the bound stays 2. Correct the SQL where it is quoted, and add the insert case plus one test that runs decide and the insert together over sequences"

  - plan: "03-05"
    dimension: gate_soundness
    severity: blocker
    task: 1
    required_property: "A gate that runs before the first start of the runner fails when the runner would open the operator's vault instead of its own run folder"
    description: >
      Must_have, 03-05-PLAN.md, grep "never opens the operator's vault through the app". No gate in the plan checks it.
      Task 1 runs SpendLedgerTest, two TranscribeTracerTest cases, two Python self-tests, a dry run and a ci.yml search; Tasks 2 and 3 read result words.
      Broken world: the runner builds DesktopPlatform without dataDir. DesktopPlatform.kt, grep 'override val dataDir: Path = ConsentMarker.dataDir()', defaults to the real data root.
      The first start then migrates the operator's real vault to an unfinished v2, which 03-CONTRACTS.md #c-14-real-vault forbids because a later change to v2 makes Room refuse the file.
      Every gate stays green.
    fix_hint: "One case on the runner's own platform builder: its data folder lies under the phase3 run folder and differs from ConsentMarker.dataDir(), and a missing run name is refused"

  - plan: "03-02"
    dimension: gate_soundness
    severity: blocker
    task: 3
    required_property: "The gate fails when any of the six entities, Line or Word is not covered by the redaction test"
    description: >
      03-02-PLAN.md, grep "grep -q 'TranscriptSegmentEntity'". The gate asks for one class name anywhere in ToStringPrivacyTest.kt; an import line satisfies it (executed: 1 match).
      The two named cases, noTypeThatHoldsUserTextPrintsIt and equalityStillSeesTheHiddenText, exist and pass today.
      Broken world: only the segment entity is added and provider_request prints its payload key, or Word prints its text. The gate stays green.
      It is this plan's only proof of its D-20 must_have. 'All six new entities, Line and Word are in the list' stands only in the acceptance criteria.
    fix_hint: "Give the new types a new named case and ask for it in ck, or require each of the eight constructor calls in the comment-stripped test"

  - plan: "03-06"
    dimension: verification_derivation
    severity: warning
    task: 2
    required_property: "In a living process no request that is over keeps its row in UPLOADING or SENT, also when the write of its end state fails"
    description: >
      The revision defines this for a failed DONE write only (03-CONTRACTS.md, grep 'An answer that cannot be stored at all').
      For markFailed after a break before SENT, and markLost after a break behind it, a throw (full disk, locked file) is undefined.
      JobRunner.kt, grep 'A handler bug must not strand the row', turns the throw into a Retry. The next decide finds UPLOADING or SENT and returns Wait.
      Wait costs no attempt and repeats every 30 s with no error until the app is restarted, because only the startup sweep ends such a row.
      killAtEveryWrite covers kills, and the doneWriteFails cases cover DONE only.
    fix_hint: "Let the pending-end-state mechanism of the unstorable answer hold any failed end write, with one case for each of the two writes"

  - plan: "03-06"
    dimension: task_completeness
    severity: warning
    task: 3
    required_property: "The outcome table is total: every HTTP status has a row, and repeats of complete uploads are bounded for every server error"
    description: >
      Task 3 says 'Every answer has one outcome, and repeats are bounded' and 'Whatever Deepgram or the network does, the next step is defined'.
      The table in 03-CONTRACTS.md #c-06-http names 200, 400, 401, 402, 403, 408, 413, 415, 422, 429, 500, 502, 503 and 504 only.
      501, 505, 520 to 524 (gateway errors), 404, 409, other 2xx and 3xx have no row, and no plan names a default.
      MAX_COMPLETE_5XX counts 'httpStatus 500, 502 or 503' only, so a 520 after a complete upload falls under 'any other FAILED: ordinary retry'.
      That allows up to 11 sends (JobRunner.kt backoffMs), the exposure the cap of 3 was added to remove.
    fix_hint: "Add one default row for other 5xx, counted by the same cap, and one for every other status, both in everyRowOfTheTable"

  - plan: "03-05"
    dimension: startability
    severity: warning
    task: 2
    required_property: "tools/proof/run.sh is shown to start on this Mac, by a step an agent may do, before the operator is asked to use it"
    description: >
      The precondition of Task 2 needs '`tools/proof/run.sh key key` starts and asks for a hidden line', while its action says 'No agent runs mode `key`'. Nobody may check it.
      Task 1's gate only runs 'bash -n tools/proof/run.sh'; it never installs or starts the runner.
      The plan starts plain java 'from JAVA_HOME'. JAVA_HOME is unset in the shell I checked, and scripts/gw exports its default only to its own process.
      A script written as described would therefore stop at the operator's step.
    fix_hint: "Give run.sh the same JAVA_HOME default as scripts/gw, and let the gate start a mode that needs no key, such as status on an empty run"

  - plan: "03-02"
    dimension: gate_soundness
    severity: warning
    task: 2
    required_property: "The gate fails when one of the six no_delete_* triggers is missing"
    description: >
      03-02-PLAN.md, grep "grep -q 'segment_machine_text_kept'". Of the nine triggers of this task the gate names one in source, and three rules by new case names.
      The six removal triggers have no case of their own; they rest on edits inside freshDatabaseRefusesEveryDeleteAndRewrite and triggersAreReassertedAfterMigration, which exist and pass today.
      A source and an expected set that both lack them stay green. T-06 claims 'any removal of a transcript row' is refused.
    fix_hint: "One named case that tries to remove a row from each of the six tables, on a fresh and on a migrated database"

  - plan: null
    dimension: scope_sanity
    severity: warning
    required_property: "Each plan stays within the 100000-token smart-zone budget and the per-plan file target"
    description: >
      estimate-check --calibrated: 03-06 170000 (1.7x, 13 files, 9 of them in Task 1), 03-05 130000 (1.3x, 13 files, 12 in Task 1),
      03-03 120000 (1.2x, 13 files), 03-07 110000 (1.1x, 8 files). Confidence is low, with no calibration samples.
      03-03, 03-05 and 03-07 look finishable.
      03-06 is the real risk: decide, sweep, streaming fake, crash suite and the whole outcome table are one run, and it holds the money rules.
    fix_hint: "Move Task 3 of 03-06 (outcome table) into a plan of its own directly after it; it already has its own gate and commit"

  - plan: "03-06"
    dimension: dependency_correctness
    severity: info
    task: 3
    required_property: "The plan that tests keyChanged and tryNow is the plan that says it builds them"
    description: "keySavedWakes in 03-06 Task 3 calls keyChanged and tryNow. 03-07-PLAN.md, grep 'TranscribeRequests.isPaid', lists both as its own output, and Task 3's <files> has neither TranscribeRequests.kt nor JobDao.kt. The plan's files_modified has both, so it can start."
    fix_hint: "Name both acts in 03-06 and add the two files to Task 3"

  - plan: "03-07"
    dimension: verification_derivation
    severity: info
    task: 1
    required_property: "The HLC seed is in place before the first stamp of a process"
    description: "AppGraph.kt, grep 'fun nextHlc', is not a suspend function, while the seed is a database read. An edit in the first moments after a start can be stamped before the seed arrives. The truth says 'always'."
    fix_hint: "State where the first stamp waits, or let the edit path wait for the seed"

  - plan: "03-08"
    dimension: dependency_correctness
    severity: info
    task: 2
    required_property: "Two runner processes can write one spend ledger safely"
    description: "Task 2 starts runs s2 and s4 at the same time, and both check and append spend.jsonl. No plan names a lock, and a torn line refuses every later request (corruptLineStops). About US$1.25 is at stake, far below the stop."
    fix_hint: "Take a file lock around check and append"

  - plan: "03-28"
    dimension: dependency_correctness
    severity: info
    required_property: "Ordering between same-wave plans is declared, not implied"
    description: "03-28 and 03-02 are both wave 3 with no edge. 03-28 writes provider_request, transcript and segment rows, and 03-02 adds the triggers that judge those writes. Neither suite runs against both until the branches meet."
    fix_hint: "Set coupling_justified, or run TranscribeTracerTest again after the wave is merged"

  - plan: "03-03"
    dimension: gate_soundness
    severity: info
    task: 2
    required_property: "A search in a source file reads code only, never a comment (#c-12-gates)"
    description: "The 'PlayerState' search of 03-03 Task 2 and the 'not charged' search of 03-06 Task 3 read comments too. A KDoc line that states the rule turns the gate red. This is a false failure, never a false pass."
    fix_hint: "Strip comments as the other gates do"
```

##### Iteration-1 closure

| Iteration-1 issue | Status | Where it holds now |
|---|---|---|
| 03-06 source_grounding, BLOCKER: "Ledger.decide has a defined result for every stored state" | CLOSED | C-05: DONE first, `Wait`, newest by `rowid`; `decisionTable`, `clockSetBack`. Blocker 1 is a different defect: the trigger refuses what `decide` allows. |
| 03-06 scope_reduction, BLOCKER: "T-05 is proven as locked, including a failed UPDATE" | CLOSED | `doneWriteFailsOnce`, `doneWriteFailsForGood` with exact counts |
| 03-01 gate_soundness, BLOCKER: "The gate fails when the DEEPGRAM_LISTEN guard…" | CLOSED | 03-27 Task 1: seven new cases named in `ck` |
| 03-01 scope_sanity, BLOCKER: "Each plan, and each task, stays within…" | CLOSED | Now 12, 10, 6 and 11 files; at most 100,000 tokens each |
| 03-06 startability, WARNING: "An answer over the size limit…" | CLOSED | `TooLarge`, FAILED 200, `hugeAnswer` |
| 03-06 source_grounding, WARNING: "no key" from "key store unreadable" | CLOSED | C-06: null read, then `last4()`; matches `ProviderKeys.kt` |
| 03-06 numeric_claim, WARNING: "number of outcome rows" | CLOSED | Counted: 14 rows, and the plan says 14 |
| 03-02 task_completeness, WARNING: "Types that hold text or a payload key" | CLOSED | C-02 names all types; both files are listed. The gate is weak (blocker 3). |
| 03-05 startability, WARNING: "self-tests can run in the CI job" | CLOSED | Job `build` has ffmpeg and uv; the gate reads only that job, without comments |
| 03-05 startability, WARNING: "real-short picks a recording…" | CLOSED | `ext = ogg`, and `PROOF real_short: none` |
| 03-08 gate_soundness, WARNING: "rule from log entries to cut_upload_billed" | CLOSED | Executed: the gate rejects "no" when an entry is absent |
| 03-08 gate_soundness, WARNING: "S-4 gate fails when a run timed out or lost" | CLOSED | Executed: `lost=yes` with 3300000 is refused |
| 03-08 startability, WARNING: "A detached run is read by a later task" | CLOSED | Precondition with "waiting for run s2" and an immediate return |
| Phase-level scope_sanity, WARNING: "smart-zone budget" | STILL OPEN | Four plans are still over; 03-06 is unchanged at 1.7x |

##### Premises, start and gates per plan

| Plan | Premises read at source | Contradicted | Gates read | Pass in the broken world | Can start |
|---|---|---|---|---|---|
| 03-01 | 14 | 0 | 2 | 0 | yes |
| 03-26 | 10, both key vectors recomputed | 0 | 2 | 0 | yes |
| 03-27 | 9 | 0 | 2 | 0 | yes |
| 03-28 | 9 | 0 | 2 | 0 | yes |
| 03-02 | 11, trigger SQL executed | 0 | 3 | 2 | yes |
| 03-03 | 13 | 0 | 2 | 0 | yes |
| 03-05 | 13 | 1 (`JAVA_HOME`) | 3 | 1 | yes; Task 2 has a precondition nobody may check |
| 03-06 | 10 | 1 (`decide` against trigger) | 3 | 0, two gaps in the cases | yes |
| 03-07 | 9 | 0 | 2 | 0 | yes |
| 03-08 | 6 | 0 | 3 | 0 | yes |

- **Dimension 13:** 104 premises read at source, 2 contradicted, 6 unverified (listed below).
- **Dimension 14:** 10/10 plans can start.
- **Dimension 15:** 24 gates read, 3 pass in the broken world.
- **Dependencies:** all 38 wave numbers match `depends_on`; no two plans of one wave share a file.
- **Probes:** VP and FD have no finding for this range. All 24 gates parse in bash. `rt_lint --gate` passes for the phase.

##### What I could not check

- **UNVERIFIED, needs Deepgram:** that it accepts the rebuilt file (S-5), what it bills for broken requests (S-2), the wall time of one hour (S-4), and the HTTP version it negotiates. The plans treat these as open and measure them.
- **UNVERIFIED, needs a build:** the exact path of the generated 1 to 2 migration class. The folder exists; the file appears only after 03-01 is built.
- **UNVERIFIED, needs a run:** reading the operator's vault with `sqlite3` in `mode=ro` while the app is open.
- The gates were not run with Gradle. I judged them by reading them, and executed only their shell and awk parts.
- The size and permission checks of C-14 on the Fold, whole-phase requirement coverage, and plans outside my range were not judged. I read 03-11 only where the 504 rule needed it.

##### Recommendation

3 blockers and 5 warnings need a revision. Blocker 1 changes the trigger SQL in 03-RESEARCH.md, which 03-02 copies word for word, so fix it there first.

### Checker B (03-04, 09, 10, 11, 13, 15, 29, 30, 12, 31)

#### ISSUES FOUND

**Range:** 03-04, 03-09, 03-10, 03-11, 03-12, 03-13, 03-15, 03-29, 03-30, 03-31 (checker B, iteration 2)
**Issues:** 0 blockers, 4 warnings, 6 info

All paths below are under `.planning/phases/03-transcription/` unless they start with `shared/`, which is under ``.

#### Issues

```yaml
issues:
  - plan: "03-13"
    dimension: "cross_plan_data_contracts"
    severity: "warning"
    required_property: "The seam rule pairs and discards only words inside the overlap; every core word of the later part after the overlap survives, whatever either part heard in the overlap"
    description: "03-CONTRACTS.md:148-149 (grep 'keep the order of both lists', 'the part that heard more words there') does not limit the lists to the overlap. In my model of the literal text, with the later part silent in the overlap (1,985 earlier words, 1,059 later words), all 1,059 later words were dropped. The planner's own simulation fed overlap words only, so it cannot show this. 03-13-PLAN.md:93 `onePartSilentInTheOverlap` asserts only that 'the other part's words are kept'."
    task: 1
    fix_hint: "say 'words whose midpoint lies in the overlap' in the contract; add core words after the overlap to the onePartSilentInTheOverlap assertion"

  - plan: "03-13"
    dimension: "startability"
    severity: "warning"
    required_property: "The test `twoPeopleAtOnce` can be met by the contracted rule under every reading of its input, or the input is defined"
    description: "03-CONTRACTS.md:150 claims 0 of 1,000 damaged. I ran the planner's own function (scratchpad/seam2.py `new`) on 2,000 cases with 40 ms of jitter: 0 damaged when jitter may not change word order, 13 damaged (13 words lost, 13 repeated) when each part's words are sorted by their own jittered start. 03-13-PLAN.md:98 says only 'merged by start time'. In the second reading a 1,000-case test is expected to go red, about 6 cases, with correct code."
    task: 1
    fix_hint: "state that jitter keeps the order of the words, or state the accepted damage for crossed starts and why"

  - plan: "03-15"
    dimension: "gate_soundness"
    severity: "warning"
    required_property: "The S-3 evidence proves that the run `s3-samples` sent SAMPLE spans and the run `s3-overlap` sent none"
    description: "Broken world: the proof runner does not pass `voiceSamples = true` for `s3-samples`. Both runs are then alike, the kill rule at 03-15-PLAN.md (grep 'Kill rule (D-08)') gives `drop`, the gate passes, and the feature is removed on a false result. `switchReachesTheJob` covers `AppGraph.create`, not the runner. The evidence lines (grep 'PROOF s3_samples_same_voice_pct') and the gate hold no span count."
    task: 2
    fix_hint: "print the SAMPLE span count of each run from the stored chunk rows and let the gate require > 0 and = 0"

  - plan: "03-12"
    dimension: "verification_derivation"
    severity: "warning"
    required_property: "Every must_haves truth of a plan can be true when that plan ends"
    description: "03-12 ends in wave 11. 03-12-PLAN.md:29 (grep 'UI E1-empty') needs the transcript card and :35 (grep 'UI E1-zero-one-many') needs 'No speech found'; both are built in 03-32, wave 14. :39 (grep 'UI E2-overflow') needs 'Edited' and the menu button, which come with 03-19 and 03-36. No task or named case of 03-12 delivers them."
    task: null
    fix_hint: "move these truths, or their unbuilt clauses, to the plans that build the elements"

  - plan: "03-09"
    dimension: "source_grounding"
    severity: "info"
    required_property: "The download join already filters by kind; measured at shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt:167, `LEFT JOIN job j ON j.kind = 'DOWNLOAD_AUDIO' AND j.dedupeKey = r.id`"
    description: "03-09-PLAN.md:95 (grep 'own kind filter') orders a change that is already in place. Contradicted premise, filed as info because following it changes nothing."
    task: 1
    fix_hint: "say 'keep the existing kind filter'"

  - plan: "03-04"
    dimension: "source_grounding"
    severity: "info"
    required_property: "The plan names what `HostApiTest` really pins: `AppGraph.create` and `AdaptiveShell`, with only a `() -> Player` type"
    description: "03-04-PLAN.md:157 (grep 'pins the `Player` surface') is untrue at source in both HostApiTest files. Filed as info because the instruction, both must pass, still holds."
    task: null
    fix_hint: "drop the clause or name the compiler as the check"

  - plan: "03-30"
    dimension: "gate_soundness"
    severity: "info"
    required_property: "An unknown stored filter name keeps the other filters, and a case proves it"
    description: "03-30-PLAN.md:99 (grep 'an unknown name is ignored') and T-03-30-1 credit `oldFiltersStillLoad` (:92), which tests an old file, not an unknown name. Today a bad enum name resets the whole filter set through the SerializationException catch in LocalPrefs. `AppThemeTest.kt` (:17) is an edited file that no behaviour line names, and `reserveCheck` has no case here."
    task: 1
    fix_hint: "add one unknown-name case to LocalPrefsTest"

  - plan: "03-10"
    dimension: "gate_soundness"
    severity: "info"
    required_property: "The custom playback command is given only to a controller whose package name is verified"
    description: "03-10-PLAN.md:121 (grep 'onConnectAsync') compares the name only. In Media3 1.11.1 a connection goes on with the claimed name when the system returns no packages for the uid; `ControllerInfo.isPackageNameVerified()` reports this. The effect is limited to skip silence."
    task: 2
    fix_hint: "also require isPackageNameVerified()"

  - plan: "03-10"
    dimension: "key_links_planned"
    severity: "info"
    required_property: "A transcript queued while a download is in flight also asks for a run"
    description: "03-10-PLAN.md Task 3 (grep 'downloadsAppear') watches one yes/no value with distinctUntilChanged, so the second kind of work gives no new signal. The periodic worker picks it up later: delay, no loss."
    task: 3
    fix_hint: "watch the two kinds separately, or accept the delay in words"

  - plan: "03-13"
    dimension: "scope_sanity"
    severity: "info"
    required_property: "Each plan stays within the per-plan context budget"
    description: "`estimate:` tokens: 03-13 150k, 03-11 140k, 03-10 and 03-15 120k, confidence low. All have at most 3 tasks and 12 files."
    task: null
    fix_hint: "none needed; watch 03-13 first"
```

#### Iteration-1 closure

| Plan | Dimension | Property (first words) | Severity | Status |
|---|---|---|---|---|
| 03-13 | startability | The seam rule and the test noLossNoRepeat can both hold | BLOCKER | CLOSED: 0 of 2,000 damaged in my own model |
| 03-15 | startability | The proof runner can switch samples on | BLOCKER | CLOSED: `AppGraph.create(…, voiceSamples)`. The missing proof is the new warning. |
| 03-15 | gate_soundness | The gate fails when the evidence says GO although… | BLOCKER | CLOSED: the gate recomputes keep or drop and checks line 1 |
| 03-15 | cross_plan_data_contracts | Core + overlap + the largest sample set | WARNING | CLOSED |
| 03-15 | gate_soundness | The kept or dropped behaviour is proven | WARNING | CLOSED |
| 03-11 | gate_soundness | The gate fails when the CORE_MS constant differs | WARNING | CLOSED |
| 03-11 | startability | Expected request counts hold for both core lengths | WARNING | CLOSED |
| 03-11 | task_completeness | The re-plan after a 504 is defined for a part… | WARNING | CLOSED |
| 03-09 | gate_soundness | The licence check fails when THIRD_PARTY.md… | WARNING | CLOSED: now in 03-29, 49 against 39 today |
| 03-09 | scope_sanity | Plan size | WARNING | CLOSED: split into 09, 29, 30 |
| 03-12 | scope_sanity | Plan size | WARNING | CLOSED: split into 12, 31 |
| 03-12 | dependency_correctness | Every file that must change for the tests to compile | WARNING | CLOSED: 03-31 declares both suites |

#### Premises and gates per plan

I rebuilt the premise counts from my notes after the reading, so treat them as approximate. The gate counts are exact.

| Plan | Premises read | Contradicted | Unverified | Gates read | Pass in the broken world | Can start |
|---|---|---|---|---|---|---|
| 03-04 | 6 | 1 | 0 | 2 | 0 | yes |
| 03-09 | 5 | 1 | 0 | 1 | 0 | yes |
| 03-10 | 10 | 0 | 1 | 3 | 0 | yes |
| 03-11 | 4 | 0 | 0 | 3 | 0 | yes |
| 03-12 | 3 | 0 | 0 | 2 | 0 | yes |
| 03-13 | 2 | 0 | 0 | 3 | 0 | yes |
| 03-15 | 4 | 0 | 1 | 3 | 1 (Task 2) | yes |
| 03-29 | 3 | 0 | 2 | 1 | 0 | yes |
| 03-30 | 4 | 0 | 1 | 1 | 0 | yes |
| 03-31 | 2 | 0 | 0 | 1 | 0 | yes |

- Dimension 13: about 43 premises read at source, 2 contradicted (both harmless), 5 unverified
- Dimension 14: 10/10 plans can start
- Dimension 15: 20 gates read, 1 passes in the broken world

**Other checks**
- `rt_lint.py --gate` on the whole phase: PASS, 0 hard stops, 0 duplicate contracts.
- Verify-path and failing-direction probes: 0 findings.
- Every case named in a behaviour block of my range is also required by a gate.
- Waves fit `depends_on`, and no two plans in the same wave share a file.

#### What I could not check

- **Gradle, app and tests:** not run, as ordered. The seam rule was checked in Python (my model and the planner's), not Kotlin.
- **The five unverified premises:**
  - Android playback position with skips. 03-24 runs `SkipSilenceTest` on the Fold.
  - That the 10 new glyphs exist upstream.
  - The 0.46 glyph overlap figure.
  - The archive.org item sizes.
  - The 2.86:1 banner contrast, taken from the UI-SPEC.
- **Seam limits outside the test spec:** near-uniform word rhythm (words of 280-320 ms) damaged 24 of 100 cases in my model. That input is contrived, so I did not file it.
- **Partly read files:** 03-CONTEXT.md, 03-UI-SPEC.md and 03-RESEARCH.md were read by section.
- **Whole-phase coverage:** left to checker D.

##### Recommendation

0 blockers and 4 warnings need revision. All four are small text changes in 03-13 with 03-CONTRACTS.md, in 03-15, and in 03-12.

### Checker C (03-14, 33, 32, 16, 17, 19, 34, 35, 36, 37)

#### ISSUES FOUND

**Phase:** 03-transcription, checker C, iteration 2
**Plans checked:** 10 (03-14, 16, 17, 19, 32 to 37)
**Issues:** 2 blockers, 12 warnings, 3 info

- Dimension 13: 93 premises checked. 1 is contradicted: 03-33's file list does not match how `PlayerBar` and `LocalPrefs` are reached. 1 is unverified (listed at the end).
- Dimension 14: 9 of 10 plans can start and reach their done state. 03-33 cannot do so inside its declared files and wave.
- Dimension 15: 13 gates read. 5 pass in a broken world (03-16 T1, 03-33, 03-34, 03-35, 03-36).
- Supplied probes (path and failing direction): 0 blocker, 0 warning, no `readError`. `rt_lint --gate`: PASS, 0 hard stops.
- `verify.plan-structure`: all ten plans valid. No `depends_on` cycle in the range.

#### Issues

```yaml
issues:
  # ---------- BLOCKERS ----------
  - plan: "03-33"
    dimension: startability
    severity: blocker
    task: 1
    required_property: "The Skip silence chip reaches the player and the stored setting through declared files, and no same-wave plan edits those files"
    description: >-
      `PlayerBar(` is called only inside shared/src/commonMain/.../ui/detail/RecordingDetail.kt (grep 'PlayerBar(player'),
      and its callbacks come from `class DetailActions` in the same file, so the chip's state and act must pass through it.
      03-31 keeps that shape (grep 'it hands `RecordingDetail` the player'). 03-33 does not list RecordingDetail.kt,
      and 03-14, in the same wave 13 with no edge between them, modifies it.
      AdaptiveShell gets controllers, never LocalPrefs: speed goes through `library.playbackSpeed` and `setPlaybackSpeed`
      (AdaptiveShell.kt grep 'val saved = library.playbackSpeed', LibraryController.kt grep 'fun setPlaybackSpeed'; `prefs` is private there).
      LibraryController.kt is not listed either, and no other plan adds the setting to it (grep 'skipSilence' over all plans).
      The gate also passes with a chip that is wired to nothing: no case taps the chip inside the shell.
    fix_hint: "Declare both files, order 03-33 after 03-14 (03-32 already waits for both), and let a shell case tap the chip"

  - plan: "03-16"
    dimension: context_compliance
    severity: blocker
    task: 1
    required_property: "A recording the 36-hour guard held back is sent only after the user's yes, also after the 24-hour window has rolled (D-05, T-13)"
    description: >-
      The plan's truth says 'the rest waits for the user's yes'. The action says '`AutoTranscribe` decides from rows and two stored times'
      and runs after every download, every import and at start. Nothing stores that a recording was held.
      24 hours later the sum has dropped, the recording is still newer than both times, and the next pass queues it by itself.
      After a sync fault the backlog would drain at 36 hours of audio a day, about US$11.23, with no yes.
      The case guardAt36Hours asks only that 'the window rolls after 24 h', which this wrong behaviour satisfies.
    fix_hint: "Remember held recordings (or the moment of the overflow) per device, and add a case: held today, window rolled, next pass, 0 requests"

  # ---------- WARNINGS ----------
  - plan: "03-16"
    dimension: gate_soundness
    severity: warning
    task: 1
    required_property: "The automatic rule never restarts a run that ended as failed or held; only a tap does (D-06)"
    description: >-
      03-CONTRACTS.md C-08: `request` returns an unfinished run 'and re-queued'. A FAILED run has no `completedAtMs`, so it counts as unfinished.
      AutoTranscribe calls `request` at start and after each download, and the plan's definition of New says nothing about recordings that already have a run.
      A 400 (REJECTED_AUDIO) would be uploaded again on every start, because 03-RESEARCH.md Pattern 4, 'any other `FAILED`', allows the send.
      D-06 gives that case a 'Retry transcription' button. No named case covers it, and the backlog list has the same open question.
    fix_hint: "State that a recording with any run is neither new nor backlog, and add a case with a rejected run and a second start"

  - plan: "03-16"
    dimension: gate_soundness
    severity: warning
    task: 1
    required_property: "The flood guard also bounds recordings whose length is unknown"
    description: >-
      The guard 'sums the audio length'. At source, PlaudMcpClient.kt sets `durationMs = null` for every item, and VaultVerify.kt returns a null length
      for every file that is not Ogg (grep 'audio.ext, audio.mime, null'). Plaud MP3s, 3 of 20 on the Mac by D-03, therefore have no length anywhere.
      They would add 0 to the sum, so any number of them passes. 03-18 measures MP3 length inside TranscribeJob, after queueing, and does not touch AutoTranscribe.
      No case names an unknown length.
    fix_hint: "Hold recordings of unknown length for the yes, or count them from size or measured frames; add the case"

  - plan: "03-16"
    dimension: task_completeness
    severity: warning
    task: 1
    required_property: "Both stored moments are defined when no act sets them: a default-on switch, a key saved by an earlier build, and a key store that cannot be read"
    description: >-
      The action says only 'set when its condition becomes true and cleared when it ends'. On the Mac the switch is on without a tap, and a key can already be there from the Phase 2 build.
      `ProviderKeys.read` is null both for no key and for a locked store (C-06). Reading a locked Keychain at start as 'removed' would reset the moment,
      and every recording that arrived before the unlock would become old. momentIsKept covers a removed key only; newOneGoes does not name the default-on Mac.
    fix_hint: "Say that the first start observes both conditions and that StorageUnavailable changes nothing; one case each"

  - plan: "03-34"
    dimension: source_grounding
    severity: warning
    task: 1
    required_property: "'Not now' answers for the recordings that were counted, and for no others (UI E23-partial)"
    description: >-
      The action stores 'the greatest `discoveredAtMs` it covered'. SyncEngine.kt (grep 'discoveredAtMs = now') gives all recordings of a pass the same or nearly the same time, while each becomes safe later.
      With 5 of 21 downloaded, 'Not now' also silences the 16 that were never counted. A recording the guard holds later with an equal or earlier time never asks again.
    fix_hint: "Remember the ids that were counted, or a time that is stamped when a recording joins the backlog"

  - plan: "03-34"
    dimension: gate_soundness
    severity: warning
    task: 1
    required_property: "'Show affected recordings' on the failed-transcripts banner sets the 'Transcript failed' filter, and a case taps it"
    description: >-
      This is a key link and UI E27-populated. Today AlertAction.SHOW_AFFECTED has exactly this label and calls LibraryController.showAffected(),
      which sets StateFilter.NEEDS_ATTENTION (grep 'fun showAffected'). Reusing it gives a banner whose button opens the wrong list.
      failedCountEqualsFilter compares numbers only, and the contract rows compare labels only, so every named case stays green.
    fix_hint: "Add a case that taps the banner button and reads the resulting query"

  - plan: "03-35"
    dimension: verification_derivation
    severity: warning
    task: 1
    required_property: "Undo of an edit made before a new run is proven on the new run's lines, as the plan's T-11 truth says"
    description: >-
      The truth ends with 'and undo restores it byte for byte'. No behaviour of 03-35 undoes anything after a second run.
      The gate only repeats machineTextUntouched and undoBatch from 03-17, whose own truth says 'the half without a new run'. The other half of T-11 is in no plan's cases.
    fix_hint: "Add a case: edits, a new run with other words, undo, and the line equals the new run's machine text"

  - plan: "03-35"
    dimension: dependency_correctness
    severity: warning
    task: 1
    required_property: "A kept run never becomes current without today's edits, also after a kill, and the file that does it is declared"
    description: >-
      `TranscribeRequests.request` makes the kept run current in its own transaction; 03-07 says it 'writes a new `activeHlc` and nothing else'.
      03-35 says making it current 're-applies the edits through `reapplyEdits`', but it does not list TranscribeRequests.kt.
      From the controller this is a second transaction: a kill between the two leaves the old run current without later corrections, and nothing repairs it on open.
    fix_hint: "Declare TranscribeRequests.kt and do both in one transaction, or re-apply on open; add the kill to switchBackIsFree"

  - plan: "03-17"
    dimension: key_links_planned
    severity: warning
    task: 1
    required_property: "Chinese, Japanese and Thai transcripts are really joined without spaces"
    description: >-
      Task 1 adds `joinsWithSpace` and a parameter of `linesOf` 'with today's behaviour as its default'. The caller of `linesOf` is the assembler (03-28).
      03-17 does not list Assembler.kt. 03-35 does, but its action does not mention the parameter (grep 'joinsWithSpace' over all plans: 03-17 only).
      The pure case noSpaceLanguages passes while every stored line keeps its spaces.
    fix_hint: "Let 03-35 pass the run's language, with one case through the assembler"

  - plan: "03-32"
    dimension: key_links_planned
    severity: warning
    task: 1
    required_property: "The cause 'This device couldn't finish the job' has a named source, and a local failure never reads as a missing connection"
    description: >-
      The UI-SPEC table (grep 'anything else') has three causes for used-up retries. C-10 defines no connection as '`requestHttpStatus` null and `jobErrorKind` = `NETWORK`' and names no source for the third cause.
      JobRunner.kt (grep 'A handler bug must not strand') stores any unexpected throw as NETWORK, with the class name only in `errorDetail`, which `observeRuns` does not return.
      The contract also ends an unreadable key store as Retry(NETWORK) without a request. Both would read 'No connection' or 'Couldn't reach Deepgram after several tries.'
      factsComeFromRows tests 429, no connection and 503 only.
    fix_hint: "A real break always leaves a FAILED or LOST request row; use its presence as the source and add the case"

  - plan: "03-36"
    dimension: context_compliance
    severity: warning
    task: 1
    required_property: "Every way in and out of the editor that D-16 and UI-SPEC Surface 2 name is built and tested"
    description: >-
      D-16: 'from the line menu (double-click on the Mac)'. A search for 'double-click' over all 38 plans finds nothing; 03-36 lists button, long press and right click, for the menu only.
      System Back on Android ('closes the keyboard, then saves and closes the editor, then leaves') is in no plan either;
      today's handler goes straight to the list (AdaptiveShell.kt grep 'onBackCompleted'). A build without both passes the gate.
    fix_hint: "Add doubleClickOpensTheEditor and backClosesTheEditorFirst"

  - plan: "03-36"
    dimension: gate_soundness
    severity: warning
    task: 1
    required_property: "T-15 is shown with the real line editor inside the detail, not only with a stand-in field"
    description: >-
      TranscriptKeysUiTest is written in 03-19, before any text field exists in the detail, so its five cases use a test field.
      03-36 adds the real `OutlinedTextField` but no key case and no line in ci-cases.txt. 03-21 adds shortcut cases only.
      If the rule of 03-19 needs the field to take part, an editor that does not take part starts the audio on Space while CI stays green.
    fix_hint: "Add one CI case that types a space and an arrow in the real editor and expects 0 player calls"

  - plan: null
    dimension: scope_sanity
    severity: warning
    required_property: "Each plan stays inside the per-plan budget (10 files or fewer, estimate up to 100,000 tokens)"
    description: >-
      Over the estimate: 03-16 and 03-17, 110,000 each (estimate-check over_budget true, ratio 1.1, confidence low).
      Over 10 files: 03-14 has 13, 03-16 has 12, 03-17 has 13, 03-32 has 12, 03-34 has 11, 03-36 has 13 and 03-37 has 11.
      About half are test files, and none reaches the blocker line of 15. I judge all of them finishable by one executor.
      03-36 is the tightest: one task over three Gradle modules.
    fix_hint: "A recorded acceptance is enough; no split is needed to reach the phase goal"

  # ---------- INFO ----------
  - plan: "03-17"
    dimension: task_completeness
    severity: info
    task: 2
    required_property: "'The last change' has one definition that can be read from stored rows"
    description: >-
      'Use Deepgram's text' only revokes edits and writes no row with a `batchId`. After a restart it looks the same as an edit that was undone.
      undoSurvivesRestart names no case for it, and C-09 defines undo by batch.
    fix_hint: "Define an act by its HLC (rows whose hlc or revokedHlc equals it) and restart after 'Use Deepgram's text' in the test"

  - plan: "03-36"
    dimension: gate_soundness
    severity: info
    task: 1
    required_property: "Hiding the Mac window saves the draft, as the action says"
    description: "Main.kt grep 'onCloseRequest' only sets windowVisible to false today. No case or gate covers the save there. The draft stays in the controller, so only a crash while hidden could lose it."
    fix_hint: "Add a small case beside quitFlushesFirst"

  - plan: "03-37"
    dimension: dependency_correctness
    severity: info
    task: 1
    required_property: "Every file the task must change is declared"
    description: "'One more result word for a refused write' is a new member of `sealed interface FolderResult` in library/LibraryQuery.kt, which is not in files_modified. Today `NotEditable` closes the dialog, so a new member is needed. No same-wave plan touches the file."
    fix_hint: "Add LibraryQuery.kt to the list"
```

#### Iteration-1 closure (issues filed against 03-14, 03-16, 03-17, 03-19)

| Plan | Dimension | Property (first words) | Now |
|---|---|---|---|
| 03-14 | startability (B) | Every fact the card prints has a named source | **STILL OPEN in part.** The DAO columns and ordering are fixed (C-10, 03-07 `observeRunsTellsWhy`). The cause "couldn't finish the job" still has no source (03-32 warning). |
| 03-14 | requirement_coverage (B) | The overflow item "Transcribe again…" is built and tested | CLOSED (03-14: `transcribeAgainIsInTheOverflow`, `secondRunStarts`) |
| 03-14 | scope_sanity (B) | One executor can finish the plan | CLOSED (24 files are now 13, 12 and 6) |
| 03-14 | dependency_correctness (W) | The wiring of new controller inputs is declared | CLOSED (03-32 lists AppGraph.kt; the platform decides "never chosen") |
| 03-14 | verification_derivation (W) | Each truth can be true when its plan ends | CLOSED (the full E18-error truth is in 03-18, which creates `TOO_LONG`) |
| 03-16 | scope_sanity (W) | The plan stays within the budget | **STILL OPEN, narrowly** (21 files and 170,000 are now 12 files and 110,000; the budget is 100,000) |
| 03-16 | source_grounding (W) | The ConfirmDialog instruction matches the focus test | CLOSED (host per entry in 03-03, new entry in 03-34) |
| 03-16 | gate_soundness (W) | Every named behaviour case is in the gate | CLOSED (`twoAtMost` and `ordinalsUnchanged` are in 03-34's list) |
| 03-17 | scope_sanity (B) | Fewer than 15 files | CLOSED (13, and 5 in 03-35) |
| 03-19 | key_links_planned (B) | A draft survives leaving or quitting on both hosts | CLOSED (03-36: `quit()` with `quitFlushesFirst` and `quitNeverHangs`, the quit handler, `aPauseSavesTheDraft`; a real Cmd+Q in 03-24) |
| 03-19 | scope_sanity (B) | Fewer than 15 files | CLOSED (6, 13 and 11) |
| 03-19 | gate_soundness (W) | The keyboard cases are shown to have run | CLOSED (`junit_cases.py` and `ci-cases.txt` as a CI step). The missing real-editor case is a new finding. |
| 03-19 | gate_soundness (W) | Every behaviour and edited test is run by a gate | CLOSED (`tapStillNeverStarts` and `RenderBackstopTest` are in the gates) |

The iteration-1 infos on these plans (`QuietFilte` guard, US$ literal check, four `NameDialog` uses, Undo wording) are all closed.

#### Premises and gates checked

| Plan | Premises read | Gates read | Can start and finish as declared |
|---|---|---|---|
| 03-14 | 10 | 2 | yes |
| 03-33 | 8 | 1 | **no** (blocker) |
| 03-32 | 12 | 1 | yes |
| 03-16 | 14 | 2 | yes |
| 03-17 | 7 | 2 | yes |
| 03-19 | 8 | 1 | yes |
| 03-34 | 12 | 1 | yes |
| 03-35 | 6 | 1 | yes |
| 03-36 | 9 | 1 | yes |
| 03-37 | 7 | 1 | yes |

Same-wave pairs on `files_modified`:
- Waves 15 (16/17/19), 16 (34/35), 17 (18/36) and 18 (20/37) have no overlap.
- Wave 13 (14/33) has the undeclared clash above.

UI-SPEC rules in this range:
- No plan adds an L2.
- States carry a glyph and a word.
- The current line is marked by the rail only. That is built in 03-12 and re-checked by 03-36 through `railMovesNothing`.

#### What I could not check

- **UNVERIFIED:** whether a text field inside the detail pane loses focus or keys today. 03-19 says so itself and settles it in CI.
- **No gate was executed**, because Gradle was not allowed. I judged them by reading. Of 03-14's price search and 03-19's job filter I ran only the `awk` parts, and both worked.
- **Symbols from earlier plans** (`observeRuns`, `TranscribeRequests`, `QuietFilterChip`, `setSkipSilence` and others) were checked in those plans and in 03-CONTRACTS.md, since the code does not exist yet.
- **Truths marked `verification: backstop`** were not traced to the render plans, which are outside my range.

### Checker D (03-18, 20, 21, 22, 23, 38, 24, 25, whole-phase coverage)

#### ISSUES FOUND

**Phase:** 03 Transcription. **Checker:** D of four, iteration 2 of at most 3.
**Range:** 03-18, 03-20, 03-21, 03-22, 03-23, 03-38, 03-24, 03-25, plus whole-phase coverage over all 38 plans.
**Issues:** 0 blockers, 6 warnings, 4 info.

All eight iteration-1 blockers in my range are closed. Coverage is complete. The warnings are cases where a gate or proof says less than its plan claims, plus one restart risk and one time budget.

#### Issues

```yaml
issues:
  - plan: "03-22"
    dimension: gate_soundness
    severity: warning
    required_property: "The statement 'Deepgram's request count equals the ledger's submissions' rests on a count that does not come from the ledger, and has a defined end state when Deepgram's log cannot be read"
    description: >
      03-22-PLAN.md grep "Deepgram's request count equals". The gate only compares the two numbers in
      `PROOF requests: n submissions: n`. Neither 03-22 nor 03-20 names the source of `requests`.
      The one independent source is `UsageLookup` (03-08-PLAN.md grep "usage_log: unreadable"), which may
      get a 403; 03-22 has no branch for that. Broken world: both numbers read from provider_request, gate green.
      How a request cut off by the forced kill counts is also undefined.
    task: 1
    fix_hint: "Name the source (usage log by tag, or a counter at the socket) and print it; allow 'unknown' with a reason"

  - plan: "03-20"
    dimension: startability
    severity: warning
    required_property: "The restart after the planned SIGKILL runs the same build that started the 30-hour run, whatever is in the working tree by then"
    description: >
      03-05-PLAN.md grep "runs `scripts/gw :desktopApp:proofRunnerInstall": run.sh always runs the Gradle Sync
      from the live tree before `exec java`. 03-20-PLAN.md grep "--restart-once` starts the same command again".
      The run takes hours while later plans edit shared and desktop sources, so the restart can hit a tree that
      does not compile, or finish on other code. Finished parts are kept, so it is recoverable: warning, not blocker.
    task: 3
    fix_hint: "On restart, start java from the already installed proof-runner/<run>/lib and skip Gradle"

  - plan: "03-18"
    dimension: startability
    severity: warning
    required_property: "In the split_mp3 = yes branch no committed test contradicts the new behaviour, and a job-level test shows an MP3 over 90 minutes going out in parts"
    description: >
      03-18-PLAN.md grep "unknownLengthMp3IsMeasured": Task 2 asserts that a 91-minute MP3 is refused.
      Same file grep "MP3 then has no 90-minute limit": Task 3 (yes) removes that limit. TooLongTest is neither in
      Task 3's <files> nor run by its gate, so the contradiction appears only in CI. The yes-gate runs ChunkPlanTest
      and Mp3FramesTest only; if TranscribeJob never uses Mp3Frames, it stays green.
    task: 3
    fix_hint: "Give Task 3 the TooLongTest change for the yes branch and one fake-Deepgram case for a long MP3"

  - plan: "03-38"
    dimension: gate_soundness
    severity: warning
    required_property: "Whether a D-15 budget is met follows from its number and the fixed D-15 target, and a missed budget reaches the final table as 'not met'"
    description: >
      The gates of 03-38 T1 and 03-24 T2 accept `^PROOF first_text_ms: [0-9].* met=(yes|no)$`, so
      `first_text_ms: 4000 target=9000 met=yes` passes. The targets are fixed (03-RESEARCH.md:148: 500 ms Mac,
      1 s Fold, 300 ms tap, under 1% late frames, 3 s load). 03-25 T1 ties only a proof-30h NO-GO to Criterion 3:
      its row loop, run on a sample, accepted T-18 as `met` over a block holding `met=no`.
      Affects 03-38 T1, 03-24 T2, 03-25 T1.
    task: 1
    fix_hint: "Compare number with constant in awk, as 03-22 T1 does; in 03-25 refuse T-18 'met' when a cited budget has met=no"

  - plan: "03-22"
    dimension: source_grounding
    severity: warning
    required_property: "If Hindi (C3) beats the default on the two real windows, the evidence says so and it reaches the operator; the plans do not wait for a `default_changes: yes` that the rule cannot produce"
    description: >
      The Phase 1 rule says "`hi` is never the global default" (01-CONTEXT.md:96). Measured on eval.py: with C3
      winning by 10 points, `decide()` returns C2 plus the escalation "consider pinning hi per recording or globally";
      with only C2 and C3 supplied it raises KeyError 'C1'. 03-22 T3, 03-24 T2 and 03-25 T1 carry only
      `default_changes: yes|no`, so a clear C3 win is recorded as `no` and the escalation is lost.
    task: 3
    fix_hint: "Add a line such as `PROOF c3_beats_default: yes|no` from challenger_wins, and carry a yes to the operator in 03-25"

  - plan: null
    dimension: claude_md_compliance
    severity: warning
    required_property: "No <automated> command is expected to take over about 4 minutes (C-12), or the exception is stated"
    description: >
      `scripts/privacy-scan.sh` is called in 14 gates (03-05, 08, 13, 15, 18, 20 twice, 22 twice, 23, 24 twice, 25, 34).
      Measured this run: 3 min 57 s wall, 510 revisions, load 50-77, before any Gradle time in the same gate.
      It re-greps every commit's full tree, so it grows with each commit. No plan, C-12 or 03-VALIDATION.md
      mentions its duration or an exception. The calls also add little: the script uses `git grep` without
      `--untracked`; in a scratch repository a new file with an e-mail address gave rc=0 untracked, rc=1 once staged.
      The same script already runs at pre-push (.pre-commit-config.yaml grep "id: privacy-scan") and in CI (ci.yml:39),
      so publication stays guarded.
    fix_hint: "Remove it from the per-task gates and rely on pre-push and CI, or scan only the task's own files there"

  - plan: "03-18"
    dimension: context_compliance
    severity: info
    required_property: "The operator is told that the MP3 rule covers the files in the library today, not files that could come later"
    description: >
      03-CONTEXT.md:71 says "If any is, or can be, over 90 minutes"; 03-18-PLAN.md grep "Rule (D-03)" uses only the
      longest file present. The count-only rule was authorised in the planning brief, and the SUMMARY names the open
      case under P-4, so this is no reduction made in silence.
    task: 1
    fix_hint: "Put the sentence into the P-4 question itself"

  - plan: "03-22"
    dimension: gate_soundness
    severity: info
    required_property: "A legitimate negative last_word_gap_ms passes the gate"
    description: "The awk turns a negative gap positive, but the earlier grep `^PROOF last_word_gap_ms: [0-9]` refuses the minus sign first."
    task: 1
    fix_hint: "Allow `-?[0-9]`"

  - plan: "03-13"
    dimension: verification_derivation
    severity: info
    required_property: "Truth labels name the contract they prove"
    description: >
      03-13-PLAN.md:29 labels the speaker-pairing threshold "T-12"; T-12 in 03-CONTEXT.md:266 is "whole or absent;
      v1 rows survive". T-12 itself is covered by 03-02 and 03-06. The wrong label could mislead the T-12 row in 03-25.
    fix_hint: "Label it STT-12"

  - plan: null
    dimension: scope_sanity
    severity: info
    required_property: "Each plan stays within the smart-zone estimate"
    description: >
      12 plans estimate over 100,000 tokens: 03-06 170,000; 03-13 150,000; 03-11 140,000; 03-05 and 03-21 130,000;
      03-03, 03-10 and 03-15 120,000; 03-07, 03-16, 03-17 and 03-20 110,000. Confidence is low (no calibration).
      The dimension's default is WARNING; filed as INFO because every plan now has at most 14 files, no plan breaks
      the task limit, and a further split is a judgement call.
    fix_hint: "If the revision touches 03-06 anyway, consider moving a task out"
```

#### Iteration-1 closure

| Plan | Dimension | Property (first words) | Status |
|---|---|---|---|
| 03-24 | cross_plan_data_contracts | The D-21 reference is the corrected text | CLOSED |
| 03-24 | gate_soundness | The Fold gate fails when any device suite | CLOSED |
| 03-24 | startability | Every file that `fold-perf-file` pushes | CLOSED (03-38) |
| 03-24 | gate_soundness | Before the 1 -> 2 schema step | CLOSED |
| 03-22 | startability | `score_windows.py` and its test run with | CLOSED |
| 03-22 | gate_soundness | The NO-GO branch is green only when | CLOSED (executed on samples) |
| 03-20 | startability | The 30-hour run really resumes | CLOSED; new warning on which build restarts |
| 03-23 | scope_sanity | A plan changes fewer than 15 files | CLOSED (9 and 10) |
| 03-23 | startability | androidApp's debug activity can open | CLOSED (03-38) |
| 03-23 | gate_soundness | shared/build/perf/vault.db exists whenever | CLOSED (03-38) |
| 03-23 | gate_soundness | An M-line without a measured pass | CLOSED |
| 03-23 | gate_soundness | An instrument proves that the release manifest | CLOSED (03-38) |
| 03-24 | gate_soundness | The run-count check accepts every count | CLOSED |
| 03-24 | verification_derivation | Criterion 5 and the quit during a run | CLOSED |
| 03-24 | verification_derivation | Every D-15 budget that the truth names | CLOSED; new warning on recomputing `met` |
| 03-18 | task_completeness | MP3 files of unknown length are measured | CLOSED |
| 03-18 | gate_soundness | If split_mp3 is yes, coreFramesExactlyOnce | CLOSED |
| 03-22 | startability | The task has a permitted end state | CLOSED |
| 03-22 | verification_derivation | The threat table claims only what | CLOSED |
| 03-25 | gate_soundness | The final evidence belongs to the commit | CLOSED |
| 03-25 | scope_sanity | Defect fixing at the close is bounded | CLOSED |
| 03-20 | nyquist_compliance (info) | The lane label of a task that spends | CLOSED |
| null | nyquist_compliance | 03-VALIDATION.md has one readable Manual-Only table | CLOSED |
| null | research_resolution | 03-RESEARCH.md carries no open question | CLOSED |
| null | scope_sanity | Each plan stays within the smart-zone budget | File part CLOSED (maximum 14); token part STILL OPEN as INFO |

#### Premises and gates per plan

| Plan | Premises measured | Gates read | Can start |
|---|---|---|---|
| 03-18 | 6 | 3 | yes |
| 03-20 | 7 | 3 | yes |
| 03-21 | 3 | 2 | yes |
| 03-22 | 5 | 3 | yes |
| 03-23 | 3 | 2 | yes |
| 03-38 | 6 | 2 | yes |
| 03-24 | 4 | 2 | yes |
| 03-25 | 4 | 2 | yes |

- Dimension 13: 38 premises read at source, 1 contradicted (the reachable `default_changes: yes`), 3 unverified (listed below).
- Dimension 14: 8/8 plans can start.
- Dimension 15: 19 gates read, 5 pass in the broken world (03-18 T3, 03-22 T1, 03-38 T1, 03-24 T2, 03-25 T1).

**Gate parts run on made-up data:**
- **03-22 T1:** the verdict logic accepted the good run and the honest NO-GO. It refused 5/33 parts, 0/6 quiet lines, 94% claimed as a pass, a 601 s part, one request too many and no forced kill.
- **03-25 T1:** the row reader accepted 23 good rows. It refused a missing file and an unknown claim.

**Restart detection:** a SIGKILL under `caffeinate` gives exit code 137 in a shell and signal -9 in Python. The two forms 03-05 handles cover both.

#### Coverage

| Item | Result |
|---|---|
| Plans and tasks | 38 and 76; required fields present |
| Requirement ids | 9/9 claimed by plans with covering tasks |
| ROADMAP criteria | 5/5 have delivering plans and a required evidence row in 03-25 |
| D-01 to D-23 | 23/23 cited in must_haves; D-22 and D-23 as "not built", searched in 03-25 |
| T-01 to T-18 | 18/18 cited; each needs a row in 03-25 |
| Edge probe items | 28/28 |
| UI Considerations rows | 201/201, none missing, extra or repeated |
| Dependency graph | no cycle, no missing reference, every wave = highest dependency + 1 |
| Same-wave file overlap | 0; every plan is an ancestor of 03-25 |
| 03-VALIDATION.md | 76/76 rows match; Wave 0 list present; one Manual-Only table |
| COVERAGE.md | a decision and reason for every capability |
| Contract citations | all resolve |
| `rt_lint --gate` | PASS (no hard stops, 566,951 of 1,048,576 bytes) |
| `rt_consumers --gate` | PASS (0 uncovered) |
| VP and FD probes | 76 commands each, none flagged |
| Deferred work (trimming, voice notes) | none planned |

**Points you asked about:**
- **P-4:** 03-18 is the only plan a P-4 answer changes.
- **Spend:** every plan that spends states it. The 30-hour figure checks out at US$10.19, and the ledger enforces the US$60 stop before each request.
- **Scorer:** the gate, CI and session script use the same Python command.
- **Operator work:** checkpoints are correctly typed and bundled into 03-24.
- **Privacy scan:** the plans do not state its duration anywhere; see the last warning.

#### What I could not check

- Whether the key may read Deepgram's request log (needs the account).
- The real vault's MP3 count and lengths, and the golden recordings' content. For the golden folder I checked only the file list, clip count and formats.
- Anything on the Fold: install over the old version, `run-as`, suites, budgets.
- No Gradle task or full gate was run. Apart from the two parts named above, the gates were judged by reading.
- 03-21 and 03-23 rest mostly on code that earlier plans still have to write. I checked those names against the earlier plans, not against source.
- Requirement and decision coverage outside my range was checked by ids, truths and gate names; I did not re-read every task there.
- I did not re-check the iteration-1 issues filed against plans outside my range.

#### Recommendation

0 blockers and 6 warnings: one more revision. All six are small and local, and none needs a new plan or a changed wave.


### Orchestrator finding O-1 (the driver session, while confirming checker A's first blocker at source)

Not a checker return. Found by running the planned trigger pair in a throwaway SQLite database (`trig/trig.py` and `trig/trig2.py` in the session scratchpad; nothing in the repository).

```yaml
issues:
  - plan: "03-02"
    dimension: gate_soundness
    severity: warning
    task: null
    required_property: >-
      With no tap, the trigger pair by itself refuses an insert that names a row which already has a possibly
      charged child (a child that is not FAILED, or is FAILED with httpStatus 504). So a repeat of the timeout
      path cannot pass the database, and one tap admits exactly one more send on that path.
      Every send that Ledger.decide allows stays accepted (0 refusals in the joint model).
    description: >-
      Executed on the pair as quoted in 03-RESEARCH.md, and again with checker A's correction
      (q.state <> 'FAILED' OR q.httpStatus = 504). Both accept, with no tap:
      first send 504, re-send naming it 504, a THIRD send naming the first row (also with a re-planned key each time);
      LOST, re-send 504, a third send naming the lost row;
      and after one tap: LOST, LOST, tap, agreed send 504, ANOTHER send naming the tapped row.
      Only Ledger.decide stops these today. D-02 says 'the database refuses a double submission', and D-06 says
      'a lost or timed-out submission may be followed by an automatic one only when its own resubmitOfId is null'.
      The rule 'any other FAILED: copy that row's resubmitOfId' applied by mistake to a 504 row is exactly the bug
      that would walk this path, 10 minutes and up to about US$0.31 per step.
      One clause in no_auto_resend_twice closes all four paths in the model and keeps the three sends that must
      stay allowed (the agreed send after LOST then 504; the retry naming the lost row after a broken upload;
      a plain retry after a first broken upload).
      Limit of what SQL can give: a bound under fully adversarial inserts is NOT reachable without a part id on
      provider_request (with several uncharged FAILED roots, each can parent one 504 child: 4 ends in a 6-step model).
      That remains Ledger.decide's job; the plans must not claim more for the triggers than the model shows.
    fix_hint: >-
      Add to no_auto_resend_twice: OR EXISTS (SELECT 1 FROM provider_request q WHERE q.resubmitOfId = NEW.resubmitOfId
      AND (q.state <> 'FAILED' OR q.httpStatus = 504)). Prove it with the joint model (decide plus inserts, every
      6-step sequence) and add the insert cases. Triggers are created IF NOT EXISTS on every open and the no-delete
      scan bans DROP, so a trigger body cannot be changed later without a new trigger name: get it right before 2.json.
```

## Iteration 3 — 2026-12-29

Total: 1 BLOCKER, 7 WARNING, 22 INFO. Checker returns below are verbatim (headings lowered two levels).

### Checker A (03-01, 26, 27, 28, 02, 03, 05, 06, 39, 07, 08)

#### ISSUES FOUND

**Range:** 03-01, 26, 27, 28, 02, 03, 05, 06, 39, 07, 08 (11 plans, 25 automated gates).
**Result:** 0 blockers, 3 warnings, 5 info.

All pass-2 blockers in this range are closed, and so is O-1.

**Trigger pair.** I wrote my own in-memory SQLite model of the block under "The amended guard" together with the C-05 decide rule.
- **One recording, six steps:** 0 refusals, with the same key and with a new key after a 504, with and without the cap. No walk passes 2 + taps possibly charged sends.
- **Walk size against the planned minimum of 1,000:** 1,656 sequences reach six steps without the cap, 1,405 (same key) and 1,447 (new key) with it. If a tap acts only on `AskUser`, it is 1,310 and 1,369.
- **Two recordings of the same audio, all 248,832 five-step sequences:** 0 refusals with `Replanned`. Without it the planner's script gives the contract's 32,820; my variant, which re-plans to a different key each time, gives 37,020.
- **Pair alone, no decide:**
  - Every O-1 path is refused.
  - The agreed send after lost then 504 is accepted.
  - A retry after a broken upload is accepted.
  - One tap admits exactly one more send.
- **Other quotes of the SQL:** 03-CONTEXT.md D-02 and 03-CONTRACTS.md C-03 agree with the block. `_discuss/D-data.md` still holds the original trigger, and D-02 marks it as superseded.

**Paid requests before the money rules.** Only 03-05 Task 3 (S-5, about US$0.06) runs before `decide`, the cap and the kill tests. The triggers and the spend stop are in place by then, and orchestrator constraint 7 allows spending of cents. 03-08 is the first larger spend and depends on 03-07, which depends on 03-39 and 03-06.

**Kept end states and `Replanned`.** Both agree with D-01, D-02 and D-06, and both have named cases. The one defect is a contradictory count, the first warning below.

#### Issues

```yaml
issues:
  - plan: "03-06"
    dimension: startability
    severity: warning
    task: 2
    required_property: "One definition of 'request' makes every exact request count in the crash and resend suites true at the same time"
    description: >
      Contradictory instruction. 03-06-PLAN.md, grep 'failedWriteFailsForGood': the upload breaks before SENT, the part goes out again, '2 requests'. That counts uploads that were started.
      Same task, grep 'requests seen are 1, or 2 where the kill fell after SENT': a kill just before the SENT commit, with the upload already under way, must give 1. That counts complete uploads.
      theWholeSequence in Task 1 also counts complete uploads: its step 'the re-send's upload breaks' is 0 (03-RESEARCH.md, grep 'relaunch, the re-send').
      Counting complete uploads, failedWriteFailsForGood is 1. Counting started ones, killAtEveryWrite and theWholeSequence are wrong.
      The action says 'Assert the number of requests exactly', and nothing defines what FakeDeepgram counts.
    fix_hint: "Define a request as a complete upload, as 03-CONTEXT.md does for 'sent'; then failedWriteFailsForGood is 2 rows, 1 request"

  - plan: "03-02"
    dimension: verification_derivation
    severity: warning
    task: 1
    required_property: "No plan claims more for the two money triggers than 03-CONTRACTS.md #c-03-triggers states"
    description: >
      03-CONTRACTS.md, grep 'No plan may claim more for the triggers'. The T-06 truth is now qualified, but three other lines are not.
      03-02-PLAN.md, grep 'No code path can pay twice' (the done line of Task 1); grep 'hold even when the job code has a bug' (Purpose); grep 'every forbidden insert refused' (success criteria).
      Executed on the SQL of record: 504, 504 under a new key, then an unlinked third row under another new key is accepted. Two broken rows that each parent a 504 are accepted too.
      The plan's own case twice504UnlinkedAccepted proves the first one, so the done line cannot be reached, and it would be copied into the SUMMARY.
    fix_hint: "Let the three lines cite the limits of #c-03-triggers, as the T-06 truth already does"

  - plan: "03-28"
    dimension: gate_soundness
    severity: warning
    task: 2
    required_property: "A pass of the transcription runner changes no download row, a download blocked by a full disk included (03-01 truth: 'downloads behave as before')"
    description: >
      JobRunner.kt, grep 'suspend fun runDue': every pass first calls unblockIfSpace(). JobRunner.kt, grep 'Long.MAX_VALUE': freeBytes defaults to unlimited.
      JobDao.kt, grep "errorKind = 'DISK_FULL'": the statement has no kind filter.
      The second runner is specified as 'JobRunner(db, mapOf(TRANSCRIBE to TranscribeJob), …)' (03-CONTRACTS.md #c-07-lane), and no plan or contract mentions freeBytes.
      03-PATTERNS.md, grep 'no kind filter', records the trap without an instruction.
      Broken world: the runner is built with the default. Each transcription pass then moves every BLOCKED/DISK_FULL download to QUEUED and clears its error, so the full-disk state disappears until the next download pass.
      LaneKindsTest covers due, nextWakeAt and runNow only. downloadLaneUntouched tests claiming a due job only. Both stay green.
    fix_hint: "Give unblockIfSpace the runner's kinds as well, or pass freeBytes = vault::freeBytes to the second runner, with one case: a DISK_FULL download is unchanged after a transcription pass"

  - plan: "03-39"
    dimension: dependency_correctness
    severity: info
    task: 2
    required_property: "The plan that tests the user's Retry is the plan that says it builds it"
    description: "03-39-PLAN.md, grep 'a user retry allows 3 more', needs an act that stamps agreedAtMs on the capped row and re-queues the job (03-CONTRACTS.md, grep \"The user's own Retry stamps\"). Neither the action nor the artifacts of 03-39 name it. 03-07-PLAN.md, grep 'TranscribeRequests.isPaid', lists retry as its own output. TranscribeRequests.kt and JobDao.kt are in the files of 03-39, so it can start."
    fix_hint: "Name TranscribeRequests.retry with its stamp in 03-39"

  - plan: "03-08"
    dimension: gate_soundness
    severity: info
    task: 2
    required_property: "Every task that writes evidence runs tools/privacy-files.sh in its gate (#c-15-privacy)"
    description: "The gate of Task 2 writes raw/s2-billing.md and runs secret-shape-count.sh only. The gate of Task 3 and the pre-push scan cover the same file later. The threat row T-03-08-1 says 'in the gates'."
    fix_hint: "Append the command to the gate of Task 2"

  - plan: "03-06"
    dimension: verification_derivation
    severity: info
    task: 1
    required_property: "While another request for the same part is under way, this one waits and spends no attempt"
    description: "Two jobs with the same audio that start in one batch can both read 'no row' and both get Send(null). The trigger refuses the second insert, and JobRunner.kt, grep 'A handler bug must not strand the row', turns the throw into a counted retry. No money is at risk and the next pass is right. The named case starts the second job only when the first is already in flight."
    fix_hint: "Decide and open in one transaction, or treat a no-double-submit refusal as Wait"

  - plan: "03-28"
    dimension: dependency_correctness
    severity: info
    required_property: "An applied coupling exemption stays visible"
    description: "03-28 and 03-02 are both wave 3 without an edge. 03-28 declares coupling_justified and names 03-02. The reason holds: one first send per key, and TranscribeTracerTest runs again in the gate of 03-05, which depends on both."
    fix_hint: "None needed"

  - plan: null
    dimension: scope_sanity
    severity: info
    required_property: "Each plan stays within the 100000-token smart-zone budget, or carries a true acceptance sentence"
    description: "Over the budget: 03-05 (130000), 03-03 (120000), 03-06 (115000), 03-07 (110000). Each carries its sentence, and I judge all four true: at most 13 files, separate gates and commits, rules fixed as tables. Confidence of the estimates is low."
    fix_hint: "None needed"
```

#### Pass-2 closure

| Plan | Dimension | Property | State |
|---|---|---|---|
| 03-06 | startability (blocker) | Every send that Ledger.decide allows is accepted | CLOSED |
| 03-05 | gate_soundness (blocker) | A gate fails when the runner would open the operator's vault | CLOSED: `ownDataFolderOnly`, `missingRunNameRefused`, and exactly one `DesktopPlatform(` in the runner |
| 03-02 | gate_soundness (blocker) | The gate fails when one of the eight types is not covered | CLOSED: eight constructor calls plus `transcriptTypesPrintNoContent`; an import or a comment no longer satisfies it (executed) |
| 03-06 | verification_derivation (warning) | No finished request keeps UPLOADING or SENT | CLOSED: the mechanism and its cases are there; the wrong count is a new issue above |
| 03-06 → 03-39 | task_completeness (warning) | The outcome table is total and repeats are bounded | CLOSED: 15 rows, two default rows, `everyStatusHasARow` over 200 to 599, one shared cap function |
| 03-05 | startability (warning) | run.sh is shown to start by a step an agent may do | CLOSED: the gate starts mode `status` with `JAVA_HOME` unset, once through Gradle and once installed |
| 03-02 | gate_soundness (warning) | The gate fails when a no_delete trigger is missing | CLOSED: loop over six names in stripped source (executed, fails on a missing one) plus twelve refusals |
| phase | scope_sanity (warning) | Plans stay within the budget | CLOSED: 03-06 split, the rest accepted with true sentences |
| 03-02 | O-1, gate_soundness (warning) | The pair alone refuses a repeat of the timeout path | CLOSED for the SQL; the leftover overclaim is a new issue above |

#### Premises and gates checked

| Plan | Premises read at source | Gates read | First hard stop |
|---|---|---|---|
| 03-01 | 11 | 2 | none |
| 03-26 | 7 | 2 | none |
| 03-27 | 8 | 2 | none |
| 03-28 | 5 | 2 | none |
| 03-02 | 14 | 3 | none |
| 03-03 | 11 | 2 | none |
| 03-05 | 15 | 3 | none (Task 2 is a marked operator checkpoint) |
| 03-06 | 8 | 2 | none; Task 2 has the contradictory count |
| 03-39 | 7 | 2 | none |
| 03-07 | 7 | 2 | none |
| 03-08 | 5 | 3 | none |

- **Dimension 13:** 98 premises read at source, 0 contradicted, 0 unverified. Both pinned payload keys were recomputed and match.
- **Dimension 14:** 11/11 plans can start.
- **Dimension 15:** 25 gates read, 1 passes in the broken world (03-28 Task 2).
- **Gate syntax and guards:** all 25 pass `bash -n`. For 23 of them I ran the guard on today's tree, and it stops with `MISSING:`. The other two (03-02 Task 3, 03-05 Task 1) I read only.
- **Probes and lint:** the verify-path and failing-direction probes show no finding in this range. `rt_lint --gate` passes. Waves, dependencies and same-wave files are consistent for these 11 plans.
- **`tools/privacy-files.sh` (planned):** I ran `CLASSES`, `patterns` and `report` from `scripts/privacy-scan.sh` over the 58 files this branch changed or left untracked: 0 hits. `git grep --untracked` finds a planted address in an untracked file.

#### What I could not check

- Nothing was compiled or run in Gradle, so whether the planned Kotlin cases behave as described is judged from the text.
- Keychain prompts, `System.console()` in the operator's Terminal, and everything Deepgram answers can only be seen when the plans run.
- 03-26 and 03-27 are unchanged since the pass-2 snapshot. I checked their premises, gates and dependencies, but did not repeat a full first-pass review of their design.
- 03-01, 03-03, 03-08 and 03-28 changed only by a few lines. I reviewed those lines, their gates and their premises.
- I read 03-11 only where it touches `Replanned` and the re-plan. The rest belongs to another checker.

### Checker B (03-04, 09, 10, 11, 13, 15, 29, 30, 12, 31)

#### ISSUES FOUND

Plan checker B, pass 3. Ten plans checked: 03-04, 09, 10, 11, 12, 13, 15, 29, 30, 31.
**0 blockers, 2 warnings, 4 info.** Both warnings are in 03-11.

#### Issues

```yaml
issues:
  - plan: "03-11"
    dimension: cross_plan_data_contracts
    severity: warning
    task: 3
    required_property: >-
      Replanned(key) always leads the job to spans it can really read, however often the first
      recording's part was planned again
    description: >-
      03-CONTRACTS.md C-05 step 3 (grep 'copies `spans` and `uploadMs` of a chunk row with that key') and
      03-11-PLAN.md task 3 (grep 'copies the spans of the chunk row with that key') need a chunk row that
      holds the key. A re-plan updates the chunk row in place (grep 'a 504 re-plan touches one row').
      Executed in SQLite with the trigger pair of 03-RESEARCH.md: k1 504, k2 504, tap, k3 DONE.
      A second recording with the same audio that starts then gets Replanned(k2), and 0 chunk rows hold k2.
      Control with one 504 only: 1 row. Nothing says what the job does then. No money is at risk,
      but the truth at 03-11-PLAN.md:39 (grep 'follows a part that was planned again') fails for that recording.
      `duplicateFollowsTheReplan` stops at the wait for the tap, so it stays green.
    fix_hint: >-
      For example follow the links until a key that a chunk row holds, or derive the halved spans again;
      add to `duplicateFollowsTheReplan` a second recording that starts after the tap was answered

  - plan: "03-11"
    dimension: gate_soundness
    severity: warning
    task: 3
    required_property: "Every named case states an outcome that correct code produces on the file the case uses"
    description: >-
      03-11-PLAN.md:164 (grep 'timeoutReplansOnce') asserts 'the total grows' and names no file length.
      The multi-part file the plan describes is two and a half cores (grep 'two and a half cores').
      Computed with the C-04 rules at both core lengths: a 504 on part 2 of that file leaves the total at 3
      (4 requests), so correct code goes red. With 2 cores it goes 2 to 3, with 3 cores 3 to 4.
      The acceptance criterion 'Expected request counts are exact numbers in every case' is not met here either.
    fix_hint: "Name the length and the numbers, for example three cores: total 3 to 4, 5 requests"

  - plan: "03-13"
    dimension: verification_derivation
    severity: info
    task: 1
    required_property: "T-07 states the same limits as the rule and its test"
    description: >-
      03-13-PLAN.md:27 (grep 'every word outside the overlap survives') combines 'shifted by up to 300 ms'
      with 'one of the two parts heard nothing inside it'. In my simulation of whole parts with both conditions
      and words at the borders, 131 of 300 (later part silent) and 107 of 300 (earlier part silent) joins
      were damaged, typically one border word lost or doubled. Without a shift: 0. The test excludes this case
      (grep 'no word across a border of the overlap, no shift'); C-09 does not mention the limit.
      Also, the 'both parts, or neither, have a word in that minute' check is yes or no: one stray word from a
      part that is otherwise silent lets a pause of the talking part count as a common gap. In one such case
      about 80 words that only one part heard were not shown. Their answers stay stored.
    fix_hint: "Name both as accepted limits beside the crossed-starts limit in C-09"

  - plan: "03-13"
    dimension: gate_soundness
    severity: info
    task: 1
    required_property: "The floor of 4,000 overlaps without a common gap applies only where correct code reaches it"
    description: >-
      03-13-PLAN.md (grep 'fails under 4,000') puts the floor in `noLossNoRepeat`; `missedWordsDoNotSpread` is
      'the same with 5% of the words missing'. If an executor copies the floor, correct code can go red: in my
      simulation 1,513 of 2,000 such overlaps had no common gap, about 3,780 of 5,000.
      `twoPeopleAtOnce` runs a fifth of the cases, so the floor cannot be meant there either.
    fix_hint: "Say that the floor belongs to `noLossNoRepeat` only"

  - plan: "03-13"
    dimension: gate_soundness
    severity: info
    task: 1
    required_property: "Seam indices refer to the whole part's word list"
    description: >-
      The rule works on words filtered by midpoint, but Seam holds indices (03-CONTRACTS.md C-09, grep 'Seam(').
      With two people talking, the filtered words are not contiguous near the border. My first simulation added
      a fixed offset and damaged 8 of 400 joins; with an index map, 0 of 1,000.
      `twoPeopleAtOnce` catches it only when its words reach past the border of the overlap.
    fix_hint: "One sentence in C-09, and let that case run past both borders"

  - plan: "03-31"
    dimension: task_completeness
    severity: info
    task: 1
    required_property: "The action and the status card agree on who reads the player state"
    description: >-
      03-31-PLAN.md (grep 'only the player bar collects it') is too strict as written: RecordingDetail also needs
      the player's status and error for its status card. `noRecompositionOnTicks` allows a derived, distinct
      status, so an executor can solve it.
    fix_hint: "Say 'only the player bar collects the position; the detail reads a distinct status and error'"
```

#### Pass-2 closure

| Pass-2 issue | Result | Proof |
|---|---|---|
| 03-13: the seam rule must see only the overlap | CLOSED | C-09 and the task text limit it. My rule run over whole parts damages 60 of 60, which `onePartSilentInTheOverlap` catches. The correct rule damages 0 without a shift. |
| 03-13: `twoPeopleAtOnce` red with correct code | CLOSED | Order kept: 0 of 1,000, three times. Crossed starts: 3 of 1,000, an accepted limit in C-09 that no test feeds. |
| 03-15: proof that one run sent samples | CLOSED | Counts `SAMPLE` spans in each run's stored rows. The gate requires 0 for one run and at least 1 for the other. |
| 03-12: truths that could not hold when it ends | CLOSED | Moved, not deleted: E1-empty and E1-zero-one-many to 03-32 (lines 29, 30), E2-overflow to 03-36 (line 32). 03-12 keeps the part it builds. |
| 03-09: kind filter already in place (info) | CLOSED | Text corrected |
| 03-04: what `HostApiTest` pins (info) | CLOSED | Text corrected |
| 03-30: unknown filter name (info) | CLOSED | `unknownNameKeepsTheRest`, `reserveCheckKeepsTheWidth` |
| 03-10: package name check (info) | CLOSED | `isPackageNameVerified`; the method exists in Media3 1.11.1 |
| 03-10: one signal for two kinds of work (info) | CLOSED | `eachKindAsksForItself` |
| Size estimates (info) | CLOSED | The size sentences are plausible. No plan has more than 3 tasks. |

**Seam tests:** with the plan's own inputs, no named seam test goes red with correct code. The one risk is copying the floor of 4,000. My controls went red as intended: shift forced to 0 damaged 17 of 50, and the unpaired rule 82 of 200. With 5% of words missing, the correct rule damaged 0 of 2,000.

**03-11 request counts:** three parts in order take 3 requests, a short last part that times out takes 5, and a second timeout takes 2 plus 1 after the tap. All three are the same at both core lengths.

**Truths at plan end:** every 03-12 and 03-31 truth can hold when its own plan ends. In 03-31, "none while the editor or the find bar is open" is held by the `FollowState` rule and `buttonOnlyWhenNeeded`; both surfaces come later.

**Badge and skip silence:**
- Each transcript state has its own glyph and its own word, never colour alone.
- Skip silence is planned on both hosts, with a test for each.

#### Premises and gates per plan

| Plan | Premises read | Contradicted | Gates read | Can start |
|---|---|---|---|---|
| 03-04 | 12 | 0 | 2 | yes |
| 03-09 | 12 | 0 | 1 | yes |
| 03-10 | 18 | 0 | 3 | yes |
| 03-11 | 7 | 0 | 3 | yes |
| 03-12 | 4 | 0 | 2 | yes |
| 03-13 | 3 | 0 | 3 | yes |
| 03-15 | 5 | 0 | 3 | yes |
| 03-29 | 12 | 0 | 1 | yes |
| 03-30 | 10 | 0 | 1 | yes |
| 03-31 | 8 | 0 | 1 | yes |
| **Total** | **91** | **0** | **20** | **10 of 10** |

- The low counts for 03-12, 03-13 and 03-15 are because those plans rest mostly on files that earlier plans build. For those I checked the producing plan and the dependency path.
- `job` already has an index on `recordingId`, so `tenThousandRows` is reachable without changing a v1 table.
- `rt_lint.py --gate` passes: 0 hard stops, 0 over budget, 623,518 of 1,048,576 bytes.
- All waves equal the highest dependency plus one, with no cycle.

#### What I could not check

- No Gradle, app, device or paid run was allowed. No gate was executed; I read each one and compared it with its broken world.
- Behaviour on the Fold (the Media3 sink, controller connect order, `PlaybackServiceTest`) was checked only against class signatures and source.
- The seam figures come from my own model of the contract, not from Deepgram answers. Whether 300 ms of shift and 40 ms of jitter are realistic is UNVERIFIED.
- Whether voice samples help, and which core length S-4 picks, are results of the phase itself.
- The token estimates have no calibration.

Dimension 13: 91 premises read at source, 0 contradicted, 0 unverified
Dimension 14: 10/10 plans can start
Dimension 15: 20 gates read, 0 pass in the broken world as a must_have's only proof, except the 03-11 re-plan truth, whose case does not reach the second re-plan (warning 1); 1 named case can go red with correct code (warning 2)

##### Recommendation

0 blockers and 2 warnings need a revision, both in 03-11 task 3 and C-05 step 3. The 4 info items need no revision of their own.

### Checker C (03-14, 33, 32, 16, 17, 19, 34, 35, 36, 37, 40)

#### ISSUES FOUND

**Phase:** 03-transcription, checker C, pass 3
**Plans checked:** 11 (03-14, 03-33, 03-32, 03-16, 03-17, 03-19, 03-34, 03-35, 03-36, 03-37, 03-40)
**Issues:** 1 blocker, 2 warnings, 5 info. The blocker's rule belongs to 03-39, outside my range. I reached it through the "Try now" of 03-32 and 03-34.

All files named below are in ``. Plans and contracts are in `.planning/phases/03-transcription/`.

```yaml
issues:
  - plan: "03-39"
    dimension: scope_reduction
    severity: blocker
    required_property: "D-06's 402 row is delivered whole: a run on hold for missing credit is checked again when the app is opened, as well as by 'Try now', and a case proves it"
    description: >
      03-CONTEXT.md:95 (grep 're-check on app open') locks "hold; re-check on app open and 'Try now'".
      That phrase is only in 03-CONTEXT.md and 03-RESEARCH.md:80, in no plan and not in 03-CONTRACTS.md.
      03-CONTRACTS.md:142 (grep 'unblockTranscripts(NO_CREDIT)') ends this hold through tryNow only.
      03-39-PLAN.md:30 (grep "Try now ends the credit hold") and :129 (grep 'keySavedWakes') say the same.
      Today's code does not fill the gap: the only statement that frees BLOCKED rows without a user act is for
      DISK_FULL (JobDao.kt:147). After the user adds credit, every held run waits for a tap. No gate notices.
    task: 2
    fix_hint: "At app start, not on every timer wake, unblock NO_CREDIT once. Say it in #c-08-requests and add a case: 402, restart, one request; still 402, held again."

  - plan: "03-32"
    dimension: key_links_planned
    severity: warning
    required_property: "'Open Settings' on the transcript card (no key, refused key) really opens Settings, through a declared file, and a case taps it"
    description: >
      03-32-PLAN.md:38 and :54 (grep 'Open Settings') promise the button. Navigation to Settings is goTo(SettingsRoute),
      private to AdaptiveShell.kt:149-174, and is not handed to RecordingDetail. AdaptiveShell.kt is not in
      files_modified of 03-32, and the key link at :97 lists only transcribe, retry, tryAgainAnyway and tryNow.
      No other plan wires it for the card (03-34 wires only its banner).
      Broken world: the button is drawn and does nothing; everyStateSaysItsCopy checks copy and stays green.
    task: 1
    fix_hint: "Declare AdaptiveShell.kt (no other wave 16 plan edits it), pass the act down, and add a whole-shell case that taps the button."

  - plan: "03-16"
    dimension: gate_soundness
    severity: warning
    required_property: "A case through the running graph shows that the automatic rule is called after a download, after an import, at start, and when the key or the switch changes"
    description: >
      03-16-PLAN.md (grep 'Call it after a download becomes SAFE') states the calls, but the rule cases run in
      AutoTranscribeTest, which can call the class directly. savedKeyStartsHeldRuns covers held runs only.
      LibraryController.import (LibraryController.kt:360) imports without waking anything, and neither that file nor
      Importer.kt is declared. Task 2 names only keyChanged after saveKey (SettingsController.kt:278).
      Broken worlds that stay green: an import never triggers the rule; or a new key is noticed only at the next
      pass, so the first recording after it counts as old and is not sent.
    task: 1
    fix_hint: "One case on AppGraph with FakeDeepgram: save the key through SettingsController, sync one new recording, import one file, count 2 requests. Say how the graph hears of an import."

  - plan: "03-16"
    dimension: gate_soundness
    severity: info
    required_property: "Only one automatic pass decides at a time, so two passes cannot both use the same free hours of the 36-hour guard"
    description: >
      03-16-PLAN.md (grep 'The guard sums the audio length') does not say that passes are serialized. A download that
      becomes safe and an import can call the rule together, and both could read the same sum.
    task: 1
    fix_hint: "One mutex around the pass, or sum and insert in one write transaction."

  - plan: "03-35"
    dimension: task_completeness
    severity: info
    required_property: "undoAfterTheRerun names acts that the app has"
    description: >
      03-35-PLAN.md (grep 'then each edit taken back') cannot be done with Undo alone: C-09 undoes only the newest
      change, and a second Undo brings it back (undoIsOnlyTheNewest).
    task: 1
    fix_hint: "Undo for the newest edit, 'Use Deepgram's text' per line for the others."

  - plan: "03-35"
    dimension: dependency_correctness
    severity: info
    required_property: "If TranscribeRequests gains a collaborator for re-applying edits, every file that builds it is declared"
    description: >
      03-35-PLAN.md (grep 'it re-applies the edits in the same transaction') makes TranscribeRequests need
      Assembler.reapplyEdits. A changed constructor touches AppGraph.kt, which 03-35 does not declare and which 03-34
      edits in the same wave 18.
    task: 1
    fix_hint: "Build it from the database it already holds, or declare AppGraph.kt and order the two plans."

  - plan: "03-36"
    dimension: context_compliance
    severity: info
    required_property: "On the Mac, Escape with an open draft drops it wherever the focus is (D-16)"
    description: >
      03-36-PLAN.md (grep 'holds a `NavigationBackHandler`') makes a back event SAVE. In ui-desktop 1.13.0,
      ComposeSceneMediator offers a key first to the scene and then to BackNavigationEventInput, which turns an Escape
      key-down into a completed back event (read with javap). With focus outside the field, Escape would therefore save.
      The text is not lost and Undo exists; 03-21 (grep 'escapeClosesInnermost') may cover part of it later.
    task: 1
    fix_hint: "Handle Escape at the list or detail level as a drop, and let escapeDrops also run with focus outside the field."

  - plan: "03-40"
    dimension: source_grounding
    severity: info
    required_property: "The reference to the operator session names the right step: Cmd+Q with an open draft is item 4 of 03-24"
    description: >
      03-40-PLAN.md:121 (grep 'is step 3 of the operator session') says step 3. In 03-24-PLAN.md:144
      (grep 'Cmd+Q with the editor still open') it is item 4. Item 3 is the quit while transcribing.
    fix_hint: "Name the act, not the number."
```

##### Pass-2 closure

| Plan | Pass-2 finding | Status | Where it is closed |
|---|---|---|---|
| 03-12 | Truths a later plan delivers | CLOSED | E1 truths in 03-32:29-30, E2-overflow in 03-36:32 |
| 03-33 | Startability (blocker) | CLOSED | Files declared, wave 15 after 03-14, `chipReachesPlayerAndSetting` |
| 03-16 | Held-back recordings sent later (blocker) | CLOSED | Held ids, `heldStaysHeld` |
| 03-16 | Failed or held run started again | CLOSED | `anyRunIsLeftAlone` |
| 03-16 | Unknown length passes the guard | CLOSED | `unknownLengthIsBounded` |
| 03-16 | The two start moments | CLOSED | `firstStartObservesBoth`, `lockedStoreChangesNothing` |
| 03-34 | "Not now" by time | CLOSED | Ids, `notNowAnswersForThese` |
| 03-34 | Failed banner opens the wrong filter | CLOSED | `failedBannerOpensItsFilter` |
| 03-35 | Undo after a new run | CLOSED | `undoAfterTheRerun` (wording: see info) |
| 03-35 | Kept run not atomic | CLOSED | One transaction, `switchBackIsFree` kill cases |
| 03-17 | `joinsWithSpace` unused | CLOSED | 03-35 `noSpacesFromTheAssembler` |
| 03-32 | Source of the local-fault sentence | CLOSED | `localFault`, `factsComeFromRows` |
| 03-36 | Ways in and out of the editor | CLOSED | `doubleClickOpensTheEditor`, `backClosesTheEditorFirst` |
| 03-36 | T-15 on the real editor | CLOSED | `realEditorKeepsItsKeys`, in `ci-cases.txt` |
| phase | Scope and size | CLOSED | Size sentences judged true |
| 03-17 | Info: last change by stamp | CLOSED | C-09 |
| 03-36 | Info: hiding the window saves | CLOSED | 03-40 `hidingTheWindowSaves` |
| 03-37 | Info: `LibraryQuery.kt` undeclared | CLOSED | Declared |

STILL OPEN: none in my range. The trigger SQL item (O-1) belongs to another checker.

##### Counts per plan

"Premises" is my running list. "Anchors" is a scripted search at the end of this pass. The two overlap, so do not add them.

| Plan | Premises | Anchors | Gates | Can start |
|---|---|---|---|---|
| 03-14 | 10 | 10 | 2 | yes |
| 03-33 | 11 | 13 | 1 | yes |
| 03-32 | 10 | 13 | 1 | yes |
| 03-16 | 13 | 16 | 2 | yes |
| 03-17 | 6 | 7 | 2 | yes |
| 03-19 | 8 | 7 | 1 | yes |
| 03-34 | 10 | 14 | 1 | yes |
| 03-35 | 6 | 6 | 1 | yes |
| 03-36 | 8 | 6 | 1 | yes |
| 03-37 | 6 | 5 | 1 | yes |
| 03-40 | 8 | 7 | 1 | yes |
| **Total** | **96** | **104** | **14** | **11/11** |

Of the 104 anchors, 102 matched. The other two were wrong patterns of mine, not plan errors: `LineRule` comes from 03-26, and Pitfall 11 is at 03-RESEARCH.md:485.

Dimension 13: 96 premises read at source, 2 contradicted (03-32 "Open Settings", 03-40 step number), 0 unverified
Dimension 14: 11/11 plans can start
Dimension 15: 14 gates read, 2 pass in the broken world (03-32 T1, 03-16 T1)

- **Attention points:** the flood-guard counts in 03-16 are right by my own arithmetic. The 03-36/03-40 split has no gap and no duplicate. No plan in range breaks the UI-SPEC rules on one L2 per screen, glyph plus word, or the rail-only current line.
- **Gates:** all 14 parse with `bash -n`, and every case name my script could extract from a behaviour list is named in its gate.
- **`rt_lint --gate`:** PASS over all 40 plans, with 0 hard stops, 0 over budget and 0 duplicated contracts.
- **Waves:** no two plans in the same wave edit the same file, and every wave number fits its dependencies.

##### What I could not check

- **Nothing was run:** no Gradle, app or CI. That the named cases will compile and go red first is judged from the text.
- **Escape on the Mac:** read from bytecode, not seen in a window. I also did not check how a desktop UI test sends the back event that `backClosesTheEditorFirst` needs.
- **Outputs of earlier plans** (such as `TranscriptController`, `TranscriptEdits`, `SttLanguages`, `s2-billing.md`): checked only as promises in those plans, because the files do not exist yet.
- **03-39 and 03-24:** read only where my plans touch them. Checker D should confirm the blocker against whole-phase coverage.

##### Recommendation

1 blocker and 2 warnings need the last revision. The five info items are optional.

### Checker D (03-18, 20, 21, 22, 23, 38, 24, 25, whole-phase coverage)

#### ISSUES FOUND

**Phase:** 03-transcription (checker D of four, pass 3)
**Range:** 03-18, 03-20, 03-21, 03-22, 03-23, 03-38, 03-24, 03-25, plus whole-phase coverage over 40 plans and 78 tasks
**Issues:** 0 blockers, 0 warnings, 8 info

Advisory only — no revision required.

#### Issues

```yaml
issues:
  - plan: "03-20"
    dimension: "source_grounding"
    severity: "info"
    required_property: "A PROOF line that a gate requires has a named command that prints it"
    description: "03-20-PLAN.md, anchor 'restart_option: once` (read from the head of the run's log)'. The list of what detach.py logs (03-05-PLAN.md, anchor 'test_detach.py: child_survives_parent') has 'PROOF restarted: 1' and 'PROOF finished', but no restart_option line. Neither detach.py nor its test is in the files of 03-20 Task 3. The gate then depends on the executor composing the line. The restart itself is tested, and forced_kills: 1 is checked in 03-22."
    task: 3
    fix_hint: "Have detach.py print the option when it starts (03-05), or read it from the running process"
  - plan: "03-22"
    dimension: "verification_derivation"
    severity: "info"
    required_property: "A truth claims no more than its count can see"
    description: "03-22-PLAN.md, anchor 'nothing the ledger does not know'. 03-20 counts only log entries 'whose tag is an id of this run', so an entry with an unknown or missing tag is not seen. A hidden resend of a known row is seen: my sample with 35 instead of 34 failed the gate."
    task: 1
    fix_hint: "Limit the sentence to entries that carry an id of the run"
  - plan: "03-25"
    dimension: "gate_soundness"
    severity: "info"
    required_property: "After a missed budget, no Criterion 3 row says met"
    description: "03-25-PLAN.md, anchor 'a D-15 budget was missed, criterion 3 does not say so'. With one Criterion 3 row 'met by substitution' and a second one 'not met', the gate passed (rc 0). The miss is still in the table, and a single false row fails."
    task: 1
    fix_hint: "Check every Criterion 3 row, as is done for T-18"
  - plan: "03-25"
    dimension: "gate_soundness"
    severity: "info"
    required_property: "The unreadable-log line follows the last 30-hour verdict block"
    description: "03-25-PLAN.md, anchor 'the table hides that Deepgram'. By reading: requests_source: unreadable is searched in the whole of proof-30h.md. If a first capture was unreadable and a later one was read, the gate still asks for the 'unknown' line. It errs on the strict side."
    task: 1
    fix_hint: "Read the last block with tools/evidence-block.sh"
  - plan: "03-38"
    dimension: "gate_soundness"
    severity: "info"
    required_property: "A missed time budget on the Fold can be recorded as met=no"
    description: "03-38-PLAN.md, anchor 'Device suite `TranscriptPerfTest`'. The Mac suite says 'the times are printed, not asserted'; the Fold suite does not. If its times were asserted, a miss would fail fold-suites in 03-24 instead of arriving as 'not met'. It would block, not hide."
    task: 2
    fix_hint: "Repeat the Mac sentence for the Fold suite"
  - plan: "03-24"
    dimension: "startability"
    severity: "info"
    required_property: "session.sh finds adb on this Mac"
    description: "03-24-PLAN.md, anchor 'adb install -r -t'. adb is not on PATH here; it is under platform-tools of the SDK folder named by sdk.dir in local.properties. The plan does not say so, and the test uses a fake adb. A failure shows at once."
    task: 1
    fix_hint: "Take the path from sdk.dir"
  - plan: null
    dimension: "nyquist_compliance"
    severity: "info"
    required_property: "An executor knows that a push can take over 4 minutes"
    description: "03-CONTRACTS.md, anchor 'Which scan runs where': the full scan took 3 min 57 s for 510 commits and grows. It runs in the pre-push hook, so git push itself passes the usual command limits. It is in no <automated> command, and the CI job 'secrets' has 10 minutes."
    fix_hint: "One sentence in #c-12-gates: push in the background or with a longer limit"
  - plan: "03-34"
    dimension: "verification_derivation"
    severity: "info"
    required_property: "UI-SPEC and plan say the same for E23 partial"
    description: "03-34-PLAN.md, anchor 'UI E23-partial', adds 'and for no others: older recordings that become safe later' ask again; the row in 03-UI-SPEC.md, '| E23 | partial |', names only the overflow of the 36-hour guard. The plan is the wider one and nothing is lost. The other 200 rows match in text."
    fix_hint: "Bring the UI-SPEC row up to the plan"
```

#### Pass-2 closure

| Pass-2 finding (mine) | Status | Proof |
|---|---|---|
| 03-22: request count came from the ledger | CLOSED | The count is read from Deepgram's log by tag. Double send and missing row fail. "unreadable" passes only with a reason, with `unknown` as count, and named in `cannot_prove`. |
| 03-20: restart ran another build | CLOSED | `MARKORA_PROOF_INSTALLED=1` on the restart, with a test case in 03-05. |
| 03-18: committed test contradicts the MP3 branch | CLOSED | `TooLongTest` is in the files and gate of Task 3. The "yes" branch fails without its job-level cases, and the "no" branch fails if the splitter exists. |
| 03-38 / 24 / 25: D-15 verdict taken from a word | CLOSED | A false `met=yes` fails in 38, 24 and 25. A changed target fails in 38. A table that says "met" after a miss fails in 25. |
| 03-22 / 25: a Hindi win had no way out | CLOSED | Recomputed in 24. The README line and an operator answer are required in 25, and nothing waits for a new default. |
| Full-history scan inside gates | CLOSED | No `<automated>` command calls it. My prototype of `privacy-files.sh`, built from the 03-02 text, read 58 files in 0.1 s with 0 hits. The full scan stays at pre-push and in CI. |

**Gate samples:** I ran 78 made-up samples against 10 gates, taken verbatim from the plans, in a scratch repository with a stubbed `scripts/gw`. The only wrong pass was the two-row Criterion 3 case above.

#### Premises and gates per plan

Premise counts cover only what I can still list. My context was compacted once, so they are lower bounds.

| Plan | Premises read | Contradicted | Gates read | Gates also run on samples |
|---|---|---|---|---|
| 03-18 | 10 | 0 | 3 | 2 |
| 03-20 | 7 | 0 | 3 | 2 |
| 03-21 | 5 | 0 | 2 | 0 |
| 03-22 | 4 | 0 | 3 | 2 |
| 03-23 | 6 | 0 | 2 | 0 |
| 03-38 | 7 | 0 | 2 | 1 |
| 03-24 | 8 | 0 | 2 | 1 |
| 03-25 | 5 | 0 | 2 | 2 |
| **Sum** | **52** | **0** | **19** | **10** |

#### Coverage

| What | Result |
|---|---|
| Requirement ids | 9 of 9 claimed by at least one plan |
| ROADMAP success criteria | 5 of 5 have plans; 03-25 requires a row for each |
| D-01 to D-23, T-01 to T-18 | 23 of 23 and 18 of 18 in `must_haves`; D-09, D-22 and D-23 as "not built" |
| Edge probe items | 28 of 28, once each |
| UI Considerations | 201 of 201, once each, none extra; all backstop rows carry the backstop marker |
| Prohibitions | At least one in every plan |
| Graph | 24 waves, no cycle, every wave = highest dependency + 1, no overlap of files inside a wave |
| 03-VALIDATION.md | 78 rows for 78 tasks; waves, requirements and line numbers match |
| 03-CONTRACTS.md | All cited anchors resolve |
| COVERAGE.md | Every capability of the research list has a decision |
| ROADMAP plan list | 40 of 40, waves match |
| Research questions | Section marked RESOLVED, 5 of 5 answered |
| Operator checkpoints | 03-05 and 03-24 human-action, 03-25 decision, all blocking |
| Spend | Expected amount stated in 05, 08, 15, 18, 20, 22 and 24; stop at US$60 before each request |
| P-4 | Only 03-18 would change |
| Deferred items | No work for STT-13 or voice notes; 03-25 checks the latter by search |
| `rt_lint.py --gate` | PASS: 0 hard stops, 0 over budget, 0 duplicated contracts |
| Path and failing-direction probes | 78 commands each, no finding |

`Dimension 13: 52 premises read at source, 0 contradicted, 0 unverified` (lower bound, 8 plans in range)
`Dimension 14: 8/8 plans can start`
`Dimension 15: 19 gates read, 0 pass in the broken world` (one narrow gap in 03-25, filed as info)

#### What I could not check

- **Behaviour in Gradle, on the Fold or against Deepgram:** none of it was run, by instruction. This includes whether the key may read the usage log; the plans define both outcomes.
- **`tools/privacy-files.sh` itself:** it does not exist until 03-02. I tested my own version of its specification.
- **Nine gates in my range:** 18 T2, 20 T1, 21 T1, 21 T2, 22 T3, 23 T1, 23 T2, 38 T2 and 24 T1 were read, not run on samples.
- **Plans outside my range:** I read their truths, prohibitions, graph and coverage, but not every task body. Their D13 to D15 results belong to checkers A to C.
- **P-3 and P-4:** the operator's answers are still open. The plans run on the stated assumptions.

Plans checked: `.planning/phases/03-transcription/`. No repository file was changed.

## Iteration 4 — 2026-12-29

Total: 0 BLOCKER, 1 WARNING, 9 INFO. Checker returns below are verbatim (headings lowered two levels).

### Checker A (03-01, 26, 27, 28, 02, 03, 05, 06, 39, 07, 08)

#### ISSUES FOUND

**Phase:** 03-transcription, checker A, pass 4
**Plans checked:** 11 (03-01, 26, 27, 28, 02, 03, 05, 06, 39, 07, 08)
**Issues:** 0 blockers, 0 warnings, 5 info

All four pass-3 issues assigned to me are closed.

```yaml
issues:
  - plan: "03-39"
    dimension: context_compliance
    severity: info
    task: 2
    required_property: "Everyone reads 'when the app is opened' the way 03-CONTRACTS.md C-08 defines it: when the host's screen is made"
    description: >
      03-39-PLAN.md, grep 'checked again once each time the app is opened'.
      At source, APP_OPEN is sent once per process on the Mac: Main.kt:106, in LaunchedEffect(graph). showWindow() and the Dock listener do not wake the graph.
      On Android it is sent from MainActivity.kt:153, called in onCreate or on consent.
      Reopening the Mac window from the tray, or returning to an Android activity that still exists, therefore does not check the credit. "Try now" does.
      C-08 (grep 'when their screen is made') states this, and it is the code's existing meaning of APP_OPEN, so D-06 is met.
    fix_hint: "None needed for execution. The operator can be told that a restart or 'Try now' does the check"

  - plan: "03-39"
    dimension: gate_soundness
    severity: info
    task: 2
    required_property: "The total of 7 rows with sentAtMs belongs to the run held for credit only"
    description: >
      03-39-PLAN.md, grep '7 requests in all, 7 rows'. The next bullet puts a run held as MAYBE_CHARGED beside it.
      If that run is seeded with its two LOST rows, the table holds 9 rows with sentAtMs. If it is driven through the fake, the fake's total rises too.
      The count is right for the credit run, and an executor sees the difference at once.
    fix_hint: "Count by payloadKey, and seed the two neighbours by rows"

  - plan: "03-02"
    dimension: verification_derivation
    severity: info
    required_property: "The Purpose line says which spend waits for the ledger rule"
    description: >
      03-02-PLAN.md, grep 'later plans spend real money only when both are there'.
      03-05 (wave 5) sends two real requests, expected US$0.06, after the triggers but before Ledger.decide (03-06, wave 6).
      This is allowed: planner constraint 7 and 03-06 (grep 'No run above a few cents') permit cents.
      No automatic re-send exists at that point, because a lost answer ends as Failed(NETWORK) (03-28, grep 'nothing sends twice').
    fix_hint: "Read it as 'more than a few cents'"

  - plan: "03-28"
    dimension: dependency_correctness
    severity: info
    required_property: "An applied coupling exemption stays visible"
    description: >
      03-28 and 03-02 are both wave 3 without an edge. 03-28 declares coupling_justified and names 03-02.
      The reason still holds with the new wording. The two plans share no file.
    fix_hint: "None needed"

  - plan: null
    dimension: scope_sanity
    severity: info
    required_property: "Each plan stays within the 100000-token budget, or carries a true acceptance sentence"
    description: >
      Over the budget: 03-05 (130000), 03-03 (120000), 03-06 (115000), 03-07 (110000), each with its sentence, accepted in pass 3.
      03-39 grew to 85000 tokens and 10 files. Its AppGraph change is one call, so I judge it finishable. Confidence of all estimates is low.
    fix_hint: "None needed"
```

##### Pass-3 closure

| Pass-3 issue | Result | Basis |
|---|---|---|
| 03-06, startability, WARNING: "One definition of 'request'…" | CLOSED | C-05 defines it as a complete upload. I re-derived every count, see below. |
| 03-02, verification_derivation, WARNING: "No plan claims more for the two money triggers…" | CLOSED | All three quoted lines now cite the C-03 limits. My search of the eleven plans found no line that still claims more. |
| 03-28, gate_soundness, WARNING: "A pass of the transcription runner changes no download row…" | CLOSED | `unblockIfSpace` takes the runner's kinds (03-01, C-07). `fullDiskHoldBelongsToItsLane` and `downloadLaneUntouched` test it. |
| 03-39, scope_reduction, BLOCKER (checker C): "D-06's 402 row is delivered whole…" | CLOSED | `appOpened` is in C-08 and wired in `AppGraph.wake`. `creditHoldIsCheckedOnOpen` is in the gates of 03-39 and 03-07. |
| INFO 03-39: retry built where it is tested | Taken | |
| INFO 03-08: privacy scan in the gate of Task 2 | Taken | My gate run returns 1 on a hit. |
| INFO 03-06: decide and open in one transaction | Taken | `twoJobsDecideTogether` covers it. |
| INFO 03-28: coupling exemption visible | No change needed | Repeated above. |
| INFO scope: token budgets | No change needed | Repeated above. |

##### What I worked out

**Credit re-check on open**
- **Counts:** 1, 0, 0, 1, 0, 1, 3, 1 = 7 requests, 6 of them 402. This matches the case.
- **No loop:** a 402 ends BLOCKED, and `due`, `nextWakeAt` and `runNow` all ignore BLOCKED rows. No timer or worker sends APP_OPEN.
- **Fold and unfold:** they do not recreate the activity (`configChanges` in the manifest).
- **Late requests:** from 03-07 on, `wake` no longer waits for this lane, so one "0 more" step could pass too early. The later "exactly 1 more" steps and the total of 7 would still catch an extra request.

**`unblockIfSpace`**
- The DAO statement has one caller, `JobRunner`, which `runDue` calls first. No test calls it.
- All five test call sites of `due` and `nextWakeAt` are the ones the plan names.
- The download runner keeps `vault::freeBytes`.
- Without the kind filter, the default `freeBytes` frees the download row, so the new case goes red.

**Request counts in 03-06 and 03-39: no wrong number**
- `killAtEveryWrite`: 1/1, 1/2 and 2/2 (requests at the fake / rows with `sentAtMs`), at 12 kill points.
- `brokenUploadIsFree`: 1 request, 4 rows.
- `failedWriteFailsForGood`: 1 request, 2 rows.
- `tapAfterLostThen504`: 3 requests.
- `brokenUploadsDoNotUseTheCap`: 3 requests, 5 rows, 3 with `sentAtMs`.

**`Ledger.decide` with the SQL of record**

I used my own model in in-memory SQLite.

| Walk | Sends allowed | Refused | Over 2 + taps | Led to a key no chunk row holds |
|---|---|---|---|---|
| One recording, 6 steps, same key / new key | 2,265 / 2,265 | 0 | 0 | 0 |
| Same, with the cap on complete uploads | 1,865 / 1,930 | 0 | 0 | 0 |
| Same, new key, with 402 and the user's Retry | 9,612 | 0 | 0 | 0 |
| Two recordings, 5 steps, whole chain | 20,890 | 0 | 0 | 0 |
| Two recordings, with cap and Retry | 19,210 | 0 | 0 | 0 |
| Two recordings, one link only (the old rule) | 20,850 | 0 | 0 | 120 |

- At most one automatic, possibly charged re-send happens per part, and one tap admits exactly one more.
- The 120 matches the figure in C-05.
- The test's floor of 1,000 six-step sequences is reachable: 1,656 without the cap, 1,310 and 1,369 with it.

**Deciding and opening in one transaction:** this fits the write-ahead rule, because the transaction commits the UPLOADING row before the first byte.

**Paid requests before the protections:** only the two requests of 03-05 (US$0.06), after the triggers and behind the spend gate. 03-08 depends on 03-07.

##### Premises and gates checked

| Plan | Premises read at source this pass | Gates | How the gates were checked |
|---|---|---|---|
| 03-01 | 12 | 2 | T2 run on good and broken samples; T1 syntax only |
| 03-26 | 0 (identical to snapshot) | 2 | Syntax only |
| 03-27 | 0 (identical; its request counts checked against C-05) | 2 | Syntax only |
| 03-28 | 4 | 2 | Both run |
| 03-02 | 6 | 3 | T1 run; T2 and T3 syntax only |
| 03-03 | 0 (identical to snapshot) | 2 | Syntax only |
| 03-05 | 2 | 3 | Syntax; the one changed case name read in T1 |
| 03-06 | 8 | 2 | Both run |
| 03-39 | 9 | 2 | Both run, plus the search for claims about charges |
| 03-07 | 6 | 2 | Both run |
| 03-08 | 3 | 3 | T2 run (good, privacy hit, wrong word); T1 and T3 syntax only |

- **Dimension 13:** 50 premises read at source, 0 contradicted, 0 unverified.
- **Dimension 14:** 11 of 11 plans can start. File lists match the tasks in the eight changed plans, no two plans in one wave share a file, and all wave numbers are right.
- **Dimension 15:** 25 gates in range. 11 were run on made-up samples and none stayed green in the broken worlds I built. The other 14 had a syntax check only this pass.
- **Probes:** VP and FD each list 25 commands for my plans, with no blocker and no warning.
- **`rt_lint --gate`:** PASS, 0 hard stops, 641,653 of 1,048,576 bytes.

##### What I could not check

- No Gradle run, so no Kotlin case was executed. The gate runs used a stub `scripts/gw` and made-up JUnit files.
- Whether 50 rounds of `twoJobsDecideTogether` really hit the race on this Mac.
- What Deepgram itself does with a 402, for example answering before the whole body has arrived. The fake always reads the whole body first.
- For 03-26, 03-27 and 03-03 I re-checked only what a neighbour's change can break, as the brief says.

##### Recommendation

Advisory only: no revision required.

### Checker B (03-04, 09, 10, 11, 13, 15, 29, 30, 12, 31)

#### ISSUES FOUND

**Phase:** 03-transcription (range B, pass 4)
**Plans checked:** 10
**Issues:** 0 blockers, 1 warning, 0 info

The two repairs you asked about are sound: `decide` follows the whole chain, and the part counts are right. One new defect remains in the case that carries the first repair. Pass 3 missed its first half, and this revision repeats it in the new sentence.

#### Issues

```yaml
issues:
  - plan: "03-11"
    dimension: gate_soundness
    severity: warning
    task: 3
    required_property: >-
      Every named case states an outcome that correct code of the same plan produces on the file the case uses
    description: >-
      03-11-PLAN.md:168 (grep 'duplicateFollowsTheReplan: two recordings') asserts 'its job is DONE' twice, for a
      second recording whose run holds two parts after the re-plan (half core plus rest, and quarter core plus rest).
      The action of the same task, 03-11-PLAN.md:173 (grep 'until 03-13 it accepts one-part runs only'), says a run
      of more than one part ends as `Failed(API_CHANGED)` until 03-13. My C-04 computation gives two parts in both
      sub-cases at both core lengths. Code that follows the action therefore turns the case red, and the task's
      gate requires this case green. Both instructions cannot be followed.
      If the executor asserts API_CHANGED instead, 03-13 task 2 turns it red: its gate runs '*MultiPartTest' and
      fails on any failure in the class, but MultiPartTest.kt is not in the file list of 03-13.
      No money and no part of the phase goal is at risk. Request counts, spans and keys in the case are correct.
      The executor will find the conflict, but has to change an assertion or the assembler without direction.
    fix_hint: >-
      For example, let the case assert what 03-11 decides (0 more requests, same spans and keys, every part of the
      second run has a paid answer) and prove the DONE job in 03-13, where the assembler joins several parts
```

#### Pass-3 closure

| Pass-3 issue | Result |
|---|---|
| 03-11, cross_plan_data_contracts, WARNING: "`Replanned(key)` always leads the job to spans it can really read…" | CLOSED |
| 03-11, gate_soundness, WARNING: "Every named case states an outcome that correct code produces…" | STILL OPEN. `timeoutReplansOnce` is fixed, but `duplicateFollowsTheReplan` breaks the same property (issue above) |
| 03-13, verification_derivation, INFO: "T-07 states the same limits as the rule and its test" | Taken: truth at line 27 and two accepted limits in C-09 |
| 03-13, gate_soundness, INFO: "The floor of 4,000 overlaps…" | Taken: the floor belongs to `noLossNoRepeat` alone |
| 03-13, gate_soundness, INFO: "Seam indices refer to the whole part's word list" | Taken: in C-09 and the action, and `twoPeopleAtOnce` runs past both borders |
| 03-31, task_completeness, INFO: "The action and the status card agree…" | Taken: the detail reads a distinct status and error |

#### What I measured (own scripts)

**The ledger, with the SQL of record in in-memory SQLite**
- **Pass-3 sequence:** the old one-link rule leads to a key that no chunk row holds. The whole chain ends on k3, which the first recording holds. A chain of four re-plans ends on k5.
- **All 100,000 five-step sequences of two recordings:**
  - The one-link rule reached a missing chunk row in 64 of them, the whole chain in 0.
  - The whole chain had no refused allowed send and no breach of the money bound (possibly charged sends at most 2 plus taps).
- **60,000 random 22-step runs of three recordings with overlapping requests:** the one-link rule failed in 802, the whole chain in 0, with the same two properties intact.
- `duplicateFollowsTheReplan` contains the pass-3 sequence, and the one-link rule would turn it red.

**Part counts, the same at 55 and 30 minutes**

| Case | Parts, in cores | Total | Requests |
|---|---|---|---|
| `threePartsInOrder`, `killBetweenParts`, `gateBetweenParts` | 1, 1, ½ | 3 | 3 (1 while the gate is shut) |
| `timeoutReplansOnce` | 1, ½, 1, ½ | 3 to 4 | 5 |
| `timeoutOfAShortLastPart` | 1, 1, ¼, ¼ | 3 to 4 | 5 |
| `timeoutTwiceAsks` | ¼, ¾ | n/a | 2, then 4 |
| `killInsideReplan` | ½, ½ | n/a | 3 |
| `duplicateFollowsTheReplan` | ½, ½ or ¼, ¾ | n/a | 3, 3, 2, 4 |
| `onePartAtATime` | 3 parts each | n/a | 6 |
| `otherFormatsGoWhole`, every answer 504 | 1 | n/a | 2 |

The stated request counts, and the stated totals where a case gives one, match the plan. 30 hours gives 33 parts at 55 minutes.

**The seam rule, my own implementation, 150 cases each**

| Case | Paired rule, damaged | Unpaired rule, damaged | No common gap |
|---|---|---|---|
| Dense speech | 0 | 68 | 150 |
| 5% of words missing | 0 | not run | 123 |
| Two people past both borders | 0 | 93 | 150 |
| One part silent, either side, with and without a pause | 0 | not run | 150 |

- The floor of 4,000 in 5,000 is reachable in `noLossNoRepeat`, and only there with a margin.
- No named seam test feeds an accepted limit expecting 0.

**The rest of the range**
- The seven other plans are byte-identical to the snapshot, and no neighbour's change to C-04, C-05, C-09 or C-10 breaks them.
- No two plans in one wave edit the same file, and all wave numbers follow from their dependencies.
- `rt_lint --gate` passes. The two supplied probes are silent for all 20 commands.

#### Premises and gates per plan

"Premises" are claims about existing code that I read at source in this pass.

| Plan | Premises | Gates | Contradicted |
|---|---|---|---|
| 03-04 | 6 | 2 | 0 |
| 03-09 | 7 | 1 | 0 |
| 03-10 | 7 | 3 | 0 |
| 03-11 | 9 | 3 | 1 (internal, the issue above) |
| 03-13 | 0 (all its inputs come from earlier plans) | 3 | 0 |
| 03-15 | 0 (all its inputs come from earlier plans) | 3 | 0 |
| 03-29 | 4 | 1 | 0 |
| 03-30 | 4 | 1 | 0 |
| 03-12 | 2 | 2 | 0 |
| 03-31 | 5 | 1 | 0 |

- Dimension 13: 44 premises read at source, 0 contradicted.
- Dimension 14: 10 of 10 plans can start. 03-11 task 3 cannot go green as written.
- Dimension 15: 20 gates read, 0 pass in the broken world. All 20 gate texts equal the snapshot and parse. I ran 19 on today's tree, and each stopped with "MISSING … (pre-execution)".

#### Not checked

- No Gradle, app, spend or download, so no gate ran past its first stop.
- I did not run the 03-30 gate, only read it and checked its syntax.
- For the seven unchanged plans I did not repeat the full pass-3 check. I read them for what a neighbour's change could break and re-read the premises counted above.
- My seam runs are smaller than the plan's (150 cases against 5,000). I did not re-measure the two accepted limits (131 and 107 of 300, about 80 words).
- An index with a fixed offset did no damage in my 150 two-person cases, so I could not confirm that `twoPeopleAtOnce` always catches that error. The contract now rules it out in words.

##### Recommendation

0 blockers, 1 warning. The warning needs a change to one sentence in `.planning/phases/03-transcription/03-11-PLAN.md`, line 168. If the job's end state moves to 03-13, that plan needs one case for it.

### Checker C (03-14, 33, 32, 16, 17, 19, 34, 35, 36, 37, 40)

#### VERIFICATION PASSED

No BLOCKER and no WARNING in my eleven plans. There are two INFO advisories. My instructions normally use the `ISSUES FOUND` heading when any INFO exists. Your brief allows only two headings and stops the phase on BLOCKER or WARNING, so I used this one and listed the INFO items below.

#### Issues

```yaml
issues:
  - plan: "03-36"
    dimension: task_completeness
    severity: info
    task: 1
    required_property: "The plan that needs a fact from the graph names where the controller gets it"
    description: >
      03-36-PLAN.md (grep 'which knows the platform') relies on TranscriptController knowing whether it runs on the Mac.
      No plan says that AppGraph hands it isMac. 03-32-PLAN.md (grep 'AppGraph` hands the controller') lists only the
      switch, the key and TranscribeRequests. Its E15 sentence ('Your Mac' or 'Your other device') needs the same fact,
      so 03-32 will probably add it. AppGraph.kt is not in the files of 03-36.
      Nothing is hidden: escapeDrops runs on a graph as on the Mac and goes red if the value is not wired.
      03-18, the other wave 19 plan, does not edit AppGraph.kt, so there is no clash.
    fix_hint: "Let 03-32 pass platform.isMac, as LibraryController already gets it (AppGraph.kt:96)"
  - plan: "03-16"
    dimension: gate_soundness
    severity: info
    task: 2
    required_property: "The call of the rule right after a key was removed is seen by a case through SettingsController"
    description: >
      03-16-PLAN.md (grep 'right after one was removed') states the call. settingsCallTheRule saves a key and moves the
      switch, but never removes a key. momentIsKept covers removal and re-saving without saying it goes through Settings.
      The gap is narrow: any download, import or start between removal and re-saving also notices the missing key.
      The 36-hour guard still bounds the spend.
    fix_hint: "Add to settingsCallTheRule: remove the key, a recording is discovered but not yet safe, save the key, it becomes safe, still the same count"
```

#### Pass-3 closure

| Pass-3 issue | Result | Why |
|---|---|---|
| 03-32, key_links_planned, WARNING: "'Open Settings' on the transcript card … really opens Settings" | **CLOSED** | `AdaptiveShell.kt` and `AdaptiveShellUiTest.kt` are declared, and 03-32 is alone in wave 16. The route exists today: `onShowSyncDetails` already leads to `goTo(SettingsRoute)`. `everyCardButtonActs` taps the drawn button in the whole shell at 1280 and 360 dp, and the gate asks for the case by name. |
| 03-16, gate_soundness, WARNING: "A case through the running graph shows that the automatic rule is called …" | **CLOSED** | `theGraphCallsTheRule` and `settingsCallTheRule` run on `AppGraph` and are in the gates. My counts are below. |
| 03-16 INFO: one pass at a time | taken | One lock covers the pass and the sending of a yes; `twoPassesAtOnce` tests it. |
| 03-35 INFO: undo acts that exist | taken | Undo for the newest edit, "Use Deepgram's text" for the others. This fits C-09. |
| 03-35 INFO: constructor of `TranscribeRequests` | taken | Constructor and `AppGraph.kt` stay unchanged; no shared file with 03-34 in wave 18. |
| 03-36 INFO: Escape drops wherever the focus is | taken | `escapeDrops` covers the field and the player bar. |
| 03-40 INFO: reference to the operator session | taken | It names the act; 03-24 item 4 matches. |
| 03-39 BLOCKER (402), knock-on in 03-16 only | consistent | 03-16 now points to C-08. `anyRunIsLeftAlone` uses `MAYBE_CHARGED`, which `appOpened` never frees, so its "0 further requests" still holds. |

**Counts worked out by hand**

| Case | Expected | If a call is missing |
|---|---|---|
| `theGraphCallsTheRule` | 0, 1, 2, 3 | Without the start call the sync step gives 0 instead of 1. Without the download call it also gives 0. Without the import call the third count is 1. |
| `settingsCallTheRule` | 0, 1, 1, 1, 2 | A key noticed only at the next pass gives 0 after the import. A switch noticed late gives 1 at the end. |
| `twoPassesAtOnce` | 1 request, 1 held id | Without the lock both go, 37 hours. |

**Other points you asked about**
- **03-16:** no file is shared with 03-17 or 03-19 in wave 17. All flood-guard cases of pass 2 are still there. The only change is that `anyRunIsLeftAlone` names its hold.
- **03-16 calls:** `DownloadJob` returns `Done` only after its database commit, so a wrapped handler sees safe audio. Every way of importing goes through `Importer.import`.
- **03-36:** in ui-desktop 1.13.0, `BackNavigationEventInput` fires only on an Escape key-down. It is the only class in the cached desktop and JVM jars that completes a back event, so the plan's claim is true. Back on the Fold keeps its own case.
- **03-34:** the E23 clause is true. The UI-SPEC row asks again only after a later overflow of the guard. The plan adds recordings that become safe later, and drops nothing.
- **The five unchanged plans** are byte-identical, and no neighbour's change breaks them.

#### Premises and gates checked

| Plan | Premises read at source | Gates | Result on made-up good and broken results |
|---|---|---|---|
| 03-14 | 2 | 2 | good passes; 45 of 45 broken fail |
| 03-33 | 3 | 1 | good passes; 21 of 21 fail |
| 03-32 | 10 | 1 | good passes; 39 of 39 fail; all 12 combinations of the S-2 result and the sentence behave correctly |
| 03-16 | 18 | 2 | good passes; 91 of 91 fail |
| 03-17 | 1 | 2 | good passes; 66 of 66 fail |
| 03-19 | 1 | 1 | read only, not run again (identical to pass 3) |
| 03-34 | 7 | 1 | good passes; 48 of 48 fail |
| 03-35 | 4 | 1 | good passes; 48 of 48 fail |
| 03-36 | 6 | 1 | good passes; 63 of 63 fail |
| 03-37 | 3 | 1 | good passes; 43 of 43 fail |
| 03-40 | 5 | 1 | good passes; 18 of 18 fail |

- "Broken" means each named case absent, skipped or failed, or a result file without a case. A failing Gradle also turns all 13 gates that I ran red.
- Dimension 13: 60 premises read at source, 0 contradicted, 1 unverified (the first INFO). For the five unchanged plans I re-read only what a neighbour could move.
- Dimension 14: 11 of 11 plans can start. Every wave follows from its dependencies, no wave in the phase has two plans on one file, and `<files>` equals `files_modified` in all eleven.
- Dimension 15: 14 gates read, 0 pass in the broken world.
- `rt_lint --gate`: PASS, 0 hard stops. Both supplied probes have no finding in my range.
- Size: 03-16 (120,000 tokens), 03-17 (110,000) and 03-32 (110,000) are over budget. Each carries its sentence, and I judge all three true.

#### What I could not check

- No Gradle, app or CI ran. The cases do not exist yet, so I judged them from their stated steps and counts; the gate runs used stubbed Gradle results.
- That an Escape reaches the list's back handler in the real Mac window comes from bytecode and handler nesting, not from a run.
- `evidence/raw/s2-billing.md` does not exist yet; 03-08 writes it, and 03-32 depends on 03-08.
- Whole-phase coverage is checker D's part. The 402 fix itself is checker A's.

### Checker D (03-18, 20, 21, 22, 23, 38, 24, 25, whole-phase coverage)

#### ISSUES FOUND

**Phase:** 03-transcription, pass 4, checker D
**Plans checked in full:** 03-18, 03-20, 03-21, 03-22, 03-23, 03-38, 03-24, 03-25. Whole-phase coverage was checked over all 40 plans and 78 tasks.
**Issues:** 0 blockers, 0 warnings, 2 info. Advisory only, no revision required.

##### Structured Issues

```yaml
issues:
  - plan: "03-39"
    dimension: "context_compliance"
    severity: "info"
    required_property: "The truth and the contract say which 'opening' of the app checks a credit hold again"
    description: "03-39-PLAN.md, anchor 'checked again once each time the app is opened', and 03-CONTRACTS.md, anchor 'The hosts send `APP_OPEN` when their screen is made'. On the Mac, Main.kt:104-107 sends APP_OPEN from LaunchedEffect(graph), once per process. showWindow() (Main.kt:99, tray or Dock) sends nothing. So reopening the window of a running Mac app does not check the hold; a new start of the app or 'Try now' does. I read D-06's 'app open' as the existing WakeReason.APP_OPEN, so the row counts as delivered. The card and the banner with 'Try now' are on screen when the window comes back, and nothing is lost or paid twice."
    task: 2
    fix_hint: "Say 'each start of the app' for the Mac in the KDoc, or let showWindow() call appOpened() as well"
  - plan: "03-24"
    dimension: "source_grounding"
    severity: "info"
    required_property: "A read_first line range holds what it is cited for"
    description: "03-24-PLAN.md, anchor '02-12-PLAN.md (lines 55 to 125: installing on the Fold'. Line 57 holds the no-uninstall rule. The install and run-as commands are at lines 163 to 170 of that file. 03-24 states the commands itself, so the executor is not stopped."
    task: 1
    fix_hint: "Cite lines 57 and 160 to 170"
```

##### Pass-3 closure table

Pass 3 filed no BLOCKER or WARNING in this range. The INFO items:

| Pass-3 INFO | Taken? | Result |
|---|---|---|
| 03-20 source_grounding, "A PROOF line that a gate requires…" | yes | CLOSED. 03-05 makes `detach.py` write `PROOF restart_option: once` or `none` as line 1, with a named test case. The 03-20 gate accepts `once` and fails on `none` or an absent line. |
| 03-22 verification_derivation, "A truth claims no more…" | yes | CLOSED. The truth now speaks only of entries that carry an id of the run. The gate still fails on 35 requests against 34 rows. |
| 03-25 gate_soundness, "After a missed budget, no Criterion 3 row says met" | yes | CLOSED. Mixed rows fail in either order, for a missed budget and for a NO-GO. All rows "not met" pass. |
| 03-25 gate_soundness, "The unreadable-log line follows the last… block" | yes | CLOSED. An old unreadable block with a newer readable one passes without the line. A newest unreadable block without the line fails. |
| 03-38 verification_derivation, "A missed time budget on the Fold…" | yes | CLOSED. The Fold suite prints its numbers and asserts none. The 03-24 gate accepts an honest `met=no` and refuses a false `met=yes`. |
| 03-24 startability, "session.sh finds adb" | yes | CLOSED. `adb` is not on PATH; it exists under the folder that `sdk.dir` names. The gate fails without the case `adb_comes_from_sdk_dir`. |
| C-12 nyquist, "a push can take over 4 minutes" | yes | CLOSED. The sentence stands in #c-12-gates. |
| 03-34 verification_derivation, "UI-SPEC and plan say the same for E23 partial" | by another route | CLOSED. The UI-SPEC row is unchanged; 03-34 now says it is wider on purpose. |

`tools/privacy-files.sh` in the four gates (03-18 T3, 03-22 T2, 03-23 T1, 03-38 T1): each passes on a clean sample and fails when the scan reports a hit. In 03-18 T3 this holds in both branches.

##### Premises and gates per plan

Gates ran on my own samples in a throwaway repository, with the real evidence tools and stand-ins for Gradle, `privacy-files.sh` and the schema check. "0 green" means that no run stayed green when a named case was missing or a test class had failed.

| Plan | Premises read at source | Contradicted | Gates | Result |
|---|---|---|---|---|
| 03-18 | 12 | 0 | 3 of 3 | sound; T2: 11 cases, 0 green |
| 03-20 | 7 | 0 | 3 of 3 | sound; T1: 16 Kotlin cases, 0 green |
| 03-21 (unchanged) | 11 | 0 | 2 of 2 | sound; T1: 17 cases, 0 green; commented-out tests refused |
| 03-22 | 11 | 0 | 3 of 3 | sound; T3: every named case needed |
| 03-23 | 6 | 0 | 2 of 2 | sound |
| 03-38 | 12 | 0 | 2 of 2 | sound; `AppGraph` in the debug screen and its name outside debug sources refused |
| 03-24 | 10 | 1 (line range, INFO above) | 2 of 2 | sound; 10 broken session samples refused |
| 03-25 | 8 | 0 | 2 of 2 | sound; 10 broken samples for T1 and 3 for T2 refused |

- Dimension 13: 77 premises read at source, 1 contradicted (a citation range only), 0 unverified.
- Dimension 14: 8/8 plans can start.
- Dimension 15: 19 gates read and run, 0 pass in the broken world.

##### Whole-phase coverage

| Item | Result |
|---|---|
| Requirement ids | 9 of 9 |
| ROADMAP criteria | 5 of 5 have building and proving plans; 03-25 requires a row for each |
| D-01 to D-23, T-01 to T-18 | 23 of 23 and 18 of 18 cited in `must_haves` |
| D-06 table | 10 of 10 rows built (listed below) |
| Edge probe items | 28 of 28, once each (UI-01 unclassified is in 03-03) |
| UI Considerations rows | 201 of 201, once each; 200 match in text, E23 partial is wider on purpose |
| Prohibitions | 56; every plan has 1 or 2 |
| Dependency graph | 40 plans, 24 waves, no cycle, every wave number correct |
| Same-wave file overlaps | 0, including after the additions to 03-39, 03-32 and 03-16 |
| Task `<files>` against `files_modified` | equal in all plans |
| `read_first` files | each exists today or comes from the plan itself or a dependency |
| 03-VALIDATION.md | 78 of 78 rows; line, wave and test classes all match; Wave 0 list and one manual-only table present |
| COVERAGE.md | byte-identical to the snapshot; 11 INTEGRATE, every opt-out has a reason |
| Contract anchors | 15; every citation resolves |
| ROADMAP plan list | 40 entries, waves equal to the files, "0/40" |
| Operator checkpoints | 03-05 and 03-24 `human-action`, 03-25 `decision`; all three blocking and `autonomous: false` |
| Spend | stated in 03-05, 08, 15, 20, 22 and 24; planned proof total about US$13.68 |
| US$60 stop | checked before every runner request; the S-2 probe reserves its price in the same ledger |
| Gates that call `privacy-files.sh` | all depend on 03-02; no gate runs the 4-minute full scan |
| Runs over 4 minutes | detached, with one wait held by the driving session |
| Deferred work | no trimming and no voice-note work planned |
| Absolute home paths | none in ROADMAP.md or any file that would be committed; only in `redteam-scratch/`, which git ignores |
| Path and failing-direction probes | 78 and 78, all severity none, no read error |
| `rt_lint --gate` | PASS: no hard stop, none over budget, no DUP-CONTRACT |

The D-06 rows and the plans that build them:

| Row | Plans |
|---|---|
| No network, or a break before `SENT` | 03-06, 03-39, 03-32 |
| 429 | 03-39, 03-32 |
| 408, 422, 500, 502, 503 with the cap | 03-39, 03-32 |
| Lost answer | 03-06, 03-32 |
| 504 | 03-11 |
| Lost or timed out again | 03-06, 03-11, 03-32 |
| No key, 401, 403 (ends when a key is saved **or tested**) | 03-39, 03-16, 03-34 |
| 402 (app open, "Try now", one banner) | 03-39, 03-07, 03-32, 03-34 |
| 400, 413, 415 | 03-39, 03-32 |
| 200 unreadable or too short | 03-39, 03-32 |

##### Not checked

- Nothing was compiled and no test ran. Gates that call Gradle were run with written result files, so whether the planned code passes its tests is open.
- `tools/privacy-files.sh`, `detach.py`, `session.sh` and the other new scripts do not exist yet. I checked their contract and the gates that call them, not their behaviour.
- Android behaviour (`run-as`, `am instrument`), Deepgram's request log, and the length of any command at execution time.
- Outside my range I read the changed prose of the other plans, but did not repeat dimensions 13 to 15 for them.


### Targeted retry after iteration 4 (the driver session)

Iteration 4 left 0 BLOCKER and 1 WARNING (03-11 Task 3, `duplicateFollowsTheReplan`) with the three revisions of the loop used. The escalation was decided on precedent: guidance and one targeted retry, then a re-check; never "proceed anyway" (decision log of 2026-12-29). One planner made 41 edits in three rounds, and nothing else changed:

1. The 03-11 / 03-13 hand-over: 03-11 no longer asserts how a fully answered run of several parts ends; 03-13 proves it with the case `severalPartsEndDone`.
2. A sweep the planner raised itself: every case of an earlier plan that a later plan's gate runs again (46 test classes, 239 named cases). Six cases were pinned (fixture or the fake's script named) in 03-06, 03-39, 03-32 and 03-18, so that their outcome is the same before and after the later plan. The one real contradiction was 03-06 `tapAfterLostThen504` (3 requests would have become 4 once 03-11 re-plans a timeout).
3. Exact numbers that depend on the core length (55 or 30 minutes; spike S-4 decides): 15 places made true at both lengths in 03-03, 03-11, 03-13, 03-14, 03-16, 03-18, 03-32, 03-34 and 03-CONTRACTS.md. The price contract changed with it: `uploadMsOf(durationMs)` adds the overlaps and `aboutUsd(uploadMs, language)` adds nothing (C-08, C-10), because the earlier wording could count the overlaps twice.

Iteration 5 below is the re-check of those 41 edits by the four range checkers, each verifying every entry at its line and recomputing the numbers.
## Iteration 5 — 2026-12-29

Total: 0 BLOCKER, 0 WARNING, 3 INFO. Checker returns below are verbatim (headings lowered two levels).

### Checker A (edits in 03-03, 06, 39 and C-04)

#### VERIFICATION PASSED

**Range:** the edits in 03-03 (2), 03-06 (2) and 03-39 (3), plus the C-04 entries of 03-CONTRACTS.md. **Issues:** 0 BLOCKER, 0 WARNING, 0 INFO.

```yaml
issues: []
```

##### Entries of fix-edits.md in range

| Entry | Place | Result | How it was checked |
|---|---|---|---|
| 1 | 03-03:128, 30 min, about US$0.16 | VERIFIED | One part at both core lengths, so `uploadMsOf` = 1,800,000 ms. 30 × 0.0052 = 0.156, which gives US$0.16. `formatDuration(1_800_000)` gives "30 min" (RecordingRow.kt:82). The sentence has the form of 03-UI-SPEC.md:499. |
| 2 | 03-03:128, the reason in brackets | VERIFIED | One part up to 60 min at 55-minute cores and up to 35 min at 30-minute cores. 03-14 and 03-32 do re-run `RecordingDetailUiTest`, and `aboutUsd(uploadMsOf(…))` gives the same text there. |
| 3 | 03-06:102, `tapAfterLostThen504` | VERIFIED | Modelled below. |
| 4 | 03-06:107, KDoc of `FakeDeepgram` | VERIFIED | Under 30 min is one part at both lengths. A 4 MB body fits in under 30 min, because the packet size is free. |
| 32 | 03-39:98, `everyRowOfTheTable` | VERIFIED | See "One pass of the runner". |
| 33 | 03-39:99, `everyStatusHasARow` | VERIFIED | Same. |
| 34 | 03-39:141, `creditHoldIsCheckedOnOpen` | VERIFIED | The total stays 7. |
| 35 | 03-CONTRACTS.md:75, part counts | VERIFIED | Computed 1, 2 and 33 at 55 min, and 1, 2 and 60 at 30 min. |
| 36 | 03-CONTRACTS.md:75, `SINGLE_MAX_MS` | VERIFIED | The largest normal upload is core + 2 + 3 min: 60 or 35 min, equal to `SINGLE_MAX_MS`. A joined last part stays under 65 or 40 min. This agrees with `noUploadPassesTheLimit`, `boundaries` and the STT-11 truth in 03-11, and with 03-13:171. |

##### `tapAfterLostThen504`, run in in-memory SQLite with the SQL of record

| World | Before the tap | 3 relaunches | After the tap | 3 relaunches | Total |
|---|---|---|---|---|---|
| Before 03-11 | 2 | 0 | 1, names the 504 row | 0 | 3 |
| After 03-11 (new key, half part) | 2 | 0 | 1, names the 504 row | 0 | 3 |
| After 03-11, if the tapped send were answered | 2 | 0 | 2 | 0 | 4 |

- The last row shows why the edit was needed: without the pinned 504 the count would change with 03-11.
- The triggers refused no insert.
- The case still proves that one tap admits exactly one more send. It is now stricter, because the send that follows the tap also fails and nothing goes out by itself.
- `no504Loop` gives 2 requests in both worlds.

##### One pass of the runner

- `JobRunner.runDue` runs each job once per pass (the `tried` set). Every retry is due at least 30 s later.
- The state read after one pass is therefore the direct result of one answer. A wrong ledger state, status, job state, error kind or wait still turns the case red.
- The 504 row is stable. C-06 maps it to the retry of a lost answer, and the re-plan of 03-11 writes its new row only with the next send.
- 03-18 only adds the length and size check before the first plan row, which short files pass.
- A 429 pauses only the jobs that are waiting at that moment, so the later passes of `everyStatusHasARow` are not affected.
- What happens over several passes is still proven by `fiveHundredsStopAtThree`, `unknownStatusStopsAtThree` and `no504Loop`.

##### `creditHoldIsCheckedOnOpen` after 03-16

- 1 (first run) + 0 + 1 (opening) + 1 (Try now) + 3 (three openings) + 1 (credit added) = 7 requests, of which 6 are a 402.
- The recordings are older than the moment at which the first graph notes the key. A recording discovered in exactly that millisecond also counts as old.
- After the first request the rule leaves any recording with a run alone, so 03-16 adds nothing.
- Without the edit, a recording imported after the graph started could have been sent by the rule.

##### Stability sweep of the owned classes

| Class | Run again by | Result |
|---|---|---|
| `TranscribeResendTest` | 03-39, 03-07, 03-11 (consumer in 03-13 and 03-18) | Stable. Every job-level case is one part; the others work on `Ledger` alone. |
| `TranscribeCrashTest` | 03-11 | Stable. One-part run, no 504 in any case. |
| `TranscribeOutcomeTest` | 03-11, 03-18 (consumer in 03-13) | Stable. No case is over 90 min or names a length. |
| `TranscribeLaneTest` | 03-07, 03-15 (consumer in 03-32) | Stable. `voiceSamples` is off by default. |
| `TranscribeTracerTest` | 03-39, 03-13 (consumer in 03-17 and 03-35) | Stable. Short fixture, one part. |
| `RecordingDetailUiTest`, `AdaptiveShellUiTest`, `ConfirmDialogFocusTest` | 03-14, 03-31 to 03-34, 03-37 | Stable for the edited case. The later plans that change these files declare them. |

No case in 03-06 or 03-39 names a length, and no count in them needs a second part.

##### Per plan

| Plan | Premises read at source | Contradicted | Gates read | Green in the broken world | Can start |
|---|---|---|---|---|---|
| 03-03 | 10 | 0 | 2 | 0 | yes |
| 03-06 | 10 | 0 | 2 | 0 | yes, on the tree of 03-02 and 03-05 |
| 03-39 | 8 | 0 | 2 | 0 | yes, on the tree of 03-06 |

- **Dimension 13:** 28 premises read at source, 0 contradicted, 0 unverified. They include `play` in LibraryController.kt, the three `confirms` and the dialog census, the scrolling `Column`, the unused `atMs` route, the runner's catch and backoff, `JobErrorKind`, `WakeReason`, Main.kt:106, MainActivity.kt:153 and `FakeNet.toByteArray`.
- **Dimension 14:** 3/3 plans can start.
- **Dimension 15:** 6 gates read, 0 pass in the broken world. I ran the shared JUnit check on a missing file, an empty suite, a skipped case and a case with a similar name. It was red each time, and green on a real pass.
- **No assertion lost:** by the before-texts of the list, the seven plan edits removed no assertion. All case names are still in their gates, and the line numbers in 03-VALIDATION.md match for all six gates.
- **Probes:** severity `none` for all six commands, in both the path probe and the failing-direction probe.
- **`rt_lint.py --gate`:** PASS, 0 hard stops, 0 over budget, 0 duplicated contracts.

##### Not checked

- **No Gradle run:** the test classes do not exist yet, so every count comes from the plans, the contracts, the source and my model. The model covers the send rule and the two money triggers, not the Kotlin code.
- **No snapshot:** I could not show that nothing outside the 41 listed edits changed.
- **Outside my range:** the C-08 and C-10 entries (37 to 39) were read only as far as they affect the price in 03-03.

### Checker B (edits in 03-11, 13 and C-04)

#### VERIFICATION PASSED

**Phase:** 03 Transcription, re-check after the targeted retry
**Range:** 03-11-PLAN.md, 03-13-PLAN.md, 03-CONTRACTS.md C-04. I also checked rows 40 and 41 of fix-edits.md, because they cite 03-13's gates.
**Issues:** 0 blockers, 0 warnings, 0 info

##### The pass-4 warning is closed

The `required_property` now holds: every named case in 03-11 states an outcome that correct code of 03-11 produces on the file the case uses.

- **`duplicateFollowsTheReplan` no longer asserts a job end.** It still asserts request counts 3, 3, 2 and 4, the same spans and keys, "0 more" (twice) and the wait for the same tap.
- **"A paid answer (a `DONE` row)" is correct.** It refers to the ledger row, which `markDone` writes before any assembling. It therefore holds under the temporary one-part assembler and under 03-13's.
- **"`WAITING_REMOTE`, attempt unchanged" is right at source.**
  - `JobRunner.kt:99` maps `WaitRemote` to `Row(WAITING_REMOTE, job.attempt, …)`. Only `Failed` (line 102) and a counted `Retry` add an attempt.
  - By C-05 the second recording goes from the old key to `Replanned(half key)`, meets a `SENT` row, gets `Wait`, and C-06 turns that into `WaitRemote`.
- **The multi-part DONE end is proven by name.** 03-13 Task 2's gate requires `severalPartsEndDone`.

##### Numbers recomputed with the C-04 rules

| Case | 55-min core | 30-min core | Plan says |
|---|---|---|---|
| Single-part limit; one ms more | 3,600,000 ms = 1; then 2 | 2,100,000 ms = 1; then 2 | same |
| 108,000,000 ms | 33 parts | 60 parts | 33 / 60 |
| Two and a half cores | 3 | 3 | 3 |
| One core: 504, half, rest | 3 requests | 3 requests | 3, then 0 more |
| One core: 504, 504, tap, quarter, rest | 4 (rest is 41.25 min, one part) | 4 (rest is 22.5 min, one part) | 4, then 0 more |
| `timeoutReplansOnce`, three cores | total 3 to 4, 5 requests | same | same |
| `timeoutOfAShortLastPart` | total 3 to 4, 5 requests | same | same |
| Longest normal part, with overlap | 57 min | 32 min | only a joined last part may pass `SINGLE_MAX_MS` |

##### The other points you raised

- **`shortPartIsHalvedToo`:** `coreMs` is a real parameter. C-04 gives `planNext(idx, coreStartMs, durationMs, coreMs, samples)`, and the production re-plan needs it to pass half of a part's own core. At a 30-minute core a 40-minute last core could not exist, so the pin is needed.
- **`severalPartsEndDone` in the broken world:**
  - It goes red if the assembler still refuses several parts: the job would be FAILED and `completedAtMs` null.
  - It goes red if a second recording sends anything, or if its words, times or speaker numbers differ from the first's.
- **03-13's re-run of `MultiPartTest`:** none of the 10 cases asserts the end of a fully answered multi-part run, so 03-13's code cannot turn one red. The gate names only two of them, but its `ck` refuses any failed or skipped case in the class.

##### Stability sweep

| Later plan | What it re-runs or changes | Result |
|---|---|---|
| 03-13 | `MultiPartTest`, `TranscribeTracerTest` | stable |
| 03-15 | `MultiPartTest`, `ThirtyHourTest`; changes `ChunkPlan` | Stable. Samples add no parts. Their choice is the same every time (`sameChoiceEveryTime`), so a second recording keeps the same keys. It declares `MultiPartTest.kt` and names the cases it changes. |
| 03-18 | `ChunkPlanTest`; lists `MultiPartTest` as a consumer | Stable in both branches. MP3 up to 90 minutes still goes up whole. |
| 03-20 | needs `ThirtyHourTest` green | stable |
| 03-35 | `AssemblyTest`; lists `MultiPartTest` and `ThirtyHourTest` as consumers | Stable. Its cases have no edits, and the default language keeps spaces between words. |

03-11 also re-runs `TranscribeResendTest`, `TranscribeCrashTest` and `TranscribeOutcomeTest`. Their recordings stay one part because of the under-30-minutes rule in 03-06. `everyRowOfTheTable` is now limited to one runner pass, so its 504 row can stay as "a lost answer".

##### Edits in range

| Entry | Place | Verdict |
|---|---|---|
| 5 | 03-11:99 | VERIFIED |
| 6 | 03-11:168 | VERIFIED |
| 7 | 03-11:168 | VERIFIED |
| 8 | 03-11:168 | VERIFIED |
| 9 | 03-11:185 | VERIFIED |
| 10 | 03-13:136 | VERIFIED |
| 11 | 03-13:146 | VERIFIED |
| 12 | 03-13:153 | VERIFIED |
| 13 | 03-13:171 | VERIFIED |
| 35 | 03-CONTRACTS:75 | VERIFIED |
| 36 | 03-CONTRACTS:75 | VERIFIED |
| 40 | 03-VALIDATION:92 | VERIFIED (the gate is at line 153) |
| 41 | 03-VALIDATION:93 | VERIFIED (the gate is at line 182) |

By the before and after excerpts, no assertion was lost. The only gate change is the added case name. Every case named in the six `<behavior>` blocks is also in its gate.

##### Premises and gates

| Plan | Premises checked | Contradicted | Gates read | Pass in the broken world | Can start |
|---|---|---|---|---|---|
| 03-11 | 13 | 0 | 3 | 0 | yes |
| 03-13 | 6 | 0 | 3 | 0 | yes |

- **Dimension 13:** 19 premises checked, 0 contradicted, 0 unverified. 11 were read in existing source. The other 8 are files or signatures that earlier plans create, checked against those plans and the contracts.
- **Dimension 14:** 2/2 plans can start.
- **Dimension 15:** 6 gates read, 0 pass in the broken world.
- **Probes:** the path probe and the failing-direction probe report severity `none` for all 6 commands.
- **`rt_lint.py --gate`:** PASS, with 0 hard stops, 0 plans over budget and 0 duplicated contracts.

##### What I could not check

- **Nothing was run.** `transcribe/`, `FakeDeepgram`, `SyntheticOgg` and `ChunkPlan` do not exist yet, so the case outcomes are derived from the contracts, not observed.
- **Runtime and memory limits.** I did not measure `ThirtyHourTest` under 90 s, `hourFitsInMemory` or `onePartInMemory`.
- **No snapshot from before the edits exists.** That nothing outside the 41 entries changed rests on the change list.

### Checker C (edits in 03-14, 16, 32, 34 and C-08, C-10)

#### ISSUES FOUND

**Phase:** 03-transcription, checker C
**Plans checked:** 03-14, 03-16, 03-32 and 03-34 in full, plus the C-04, C-08 and C-10 entries. All 40 plans were searched for prices.
**Issues:** 0 blockers, 0 warnings, 2 info. Advisory only, no revision required. All 21 change-list entries in my range are correct.

#### Issues

```yaml
issues:
  - plan: "03-34"
    dimension: "cross_plan_data_contracts"
    severity: "info"
    required_property: "everyCardButtonActs (03-32) taps the card's own button, also after 03-34 puts banners with the same labels beside the card"
    description: "03-32-PLAN.md, anchor 'taps the button that is drawn', runs the whole shell, for 'Open Settings' at 1280 and 360 dp. From 03-34 on, the list pane can show banners with 'Open Settings' (no key, key refused) and 'Try now' (no credit), per 03-UI-SPEC.md 'Banners'. In a two-pane window each label can then exist twice, and a lookup by text alone finds two nodes. The 03-34 gate re-runs AdaptiveShellUiTest. The case's claims (Settings screen, exactly 1 request) stay true, and 03-34 declares the test file, so its executor can fix it. It fails loudly and cannot pass falsely."
    task: 1
    fix_hint: "Look the button up inside DETAIL_PANE_TAG, which AdaptiveShellUiTest.kt already imports."
  - plan: null
    dimension: "cross_plan_data_contracts"
    severity: "info"
    required_property: "The estimate for a recording follows what is really sent, within the tolerance of 'about'"
    description: "03-CONTRACTS.md C-08, anchor 'a recording goes in through `uploadMsOf`'. The function knows only the length. (1) A non-Opus file that goes up whole (up to 90 min, D-03) is priced with overlaps nobody sends. A 90-min MP3 gives 92 min = US$0.48 at 55-minute cores or 94 min = US$0.49 at 30, but 90 min = US$0.47 is sent. (2) If S-3 ends in `keep`, up to 3 min of voice samples per later part are missing: 30 h shows about US$9.70 where 03-20 expects US$10.19. Both stay near D-05's own estimate (length times rate), and no case asserts either one. The edit did not create this; the older rule had it too."
    fix_hint: "Accept it and name both limits in the KDoc of `uploadMsOf`."
```

#### Change-list entries in my range

| Entry | Where | Verdict | What I computed or read |
|---|---|---|---|
| 14 | 03-14:108 | VERIFIED | 42 min gives 0.2184 → 0.22, or 44 min sent 0.2288 → 0.23. 60 min gives 0.312 → 0.31, or 62 min sent 0.3224 → 0.32. One upload of 60 min gives 0.31. 4.368 → 4.40. |
| 15 | 03-16:118 | VERIFIED | 30 min is one part at both core lengths. 80 recordings against 2,160 min: 72 go. |
| 16 | 03-16:118 | VERIFIED | 72 + 1 for the new download. |
| 17 | 03-16:118 | VERIFIED | 80 − 72 = 8 held. |
| 18 | 03-16:118 | VERIFIED | 73 + 8 = 81. |
| 19 | 03-16:125 | VERIFIED | 35.5 h + 0.5 h = exactly 36 h goes, the next one is held: 1 request, 1 held id. |
| 20 | 03-16:125 | VERIFIED | Without the lock both go: 36.5 h. |
| 24 | 03-32:36 | VERIFIED | The fixed sentence is word for word; 60 uploaded minutes give 0.31. |
| 25 | 03-32:160 | VERIFIED | 30 min gives 0.156 → 0.16 at both. `formatDuration` prints "30 min" (RecordingRow.kt:86). |
| 26 | 03-32:161 | VERIFIED | Pinned through `requestUploadMs`, a real column of `observeRuns` (C-10). |
| 27 | 03-32:164 | VERIFIED | 33 whole cores are 33 parts at both, and 28 + 1 + 4 = 33. Lost part 0.30 or 0.17; the 4 unsent parts 1.20 or 0.67. |
| 28 | 03-32:165 | VERIFIED | A recording found before the graph starts, or at the same moment, is old, so 03-16 sends nothing by itself. |
| 29 | 03-34:34 | VERIFIED | 20 × 35 + 140 = 840 min = 14 h. |
| 30 | 03-34:127 | VERIFIED | 35 min is one part at both; 140 min is 3 or 5 parts. 844 min gives 4.3888 and 848 min gives 4.4096; both show 4.40. |
| 31 | 03-34:133 | VERIFIED | Agrees with C-08: the sum of `uploadMsOf`, then `aboutUsd`. |
| 35 | CONTRACTS:75 | VERIFIED | 60 and 35 min are one part, 1 ms more is two; 30 h is 33 or 60 parts. |
| 36 | CONTRACTS:75 | VERIFIED | Agrees with 03-11 at both lengths. |
| 37 | CONTRACTS:146 | VERIFIED | Rates are those of D-05 (0.0052 and 0.0043). |
| 38 | CONTRACTS:180 | VERIFIED | Overlaps are in the length, and `aboutUsd` adds none. |
| 39 | CONTRACTS:181 | VERIFIED | The stored upload length goes straight in. |
| 1, 2 (price only) | 03-03:128 | VERIFIED | 30 min gives 0.16 and is one part at both. |

#### The particular points

- **Price split:** Prices are computed or shown in 03-03, 03-14, 03-32 and 03-34. No caller adds overlaps twice, and none omits them for a recording sent in parts. The other US$ figures are planned spend of the proof runs. The 63-minute case is 2 parts and 65 min at both core lengths.
- **Flood guard:** It is unchanged at 36 hours of audio (D-05).
  - A held recording goes out only after the yes, also after the window rolls and after a restart.
  - Unknown length is still bounded: 9 go (33 h), 91 wait.
  - One lock still covers the whole pass and the sending of a yes.
- **`everyCardButtonActs`:** Each act still costs exactly 1 request after 03-16. Every row with a button is still tapped, and the acceptance criterion still says so.
- **Fixed wording:** No shown price contradicts the locked text. 03-UI-SPEC.md says "Numbers are examples" and that the fixed sentence prices the lost part only. A real lost part may therefore read US$0.29 to 0.32 at 55-minute cores, or US$0.16 and up at 30.
- **Stability sweep:**
  - 03-16, 03-18 and 03-34 to 03-37 leave every assertion of the re-run classes true.
  - 03-35 re-runs none of these classes.
  - 03-37 re-runs `LibraryScreenUiTest` and `ConfirmDialogFocusTest` without changing what they assert.
  - The only finding is the label lookup in the first INFO item.
- **Nothing weakened:** Every named case in these four plans is still required by its gate. The gate line numbers in 03-VALIDATION.md still match.

#### Premises, start and gates

| Plan | Premises read at source | Contradicted | Can start | Gates read | Pass in the broken world |
|---|---|---|---|---|---|
| 03-14 | 4 (`ConfirmDialog`, `confirms`, the census map, `formatDuration`) | 0 | yes | 2 | 0 |
| 03-16 | 10 (`finish` keeps `resultRef`, `Importer`, `JobHandler`, `KeyPresence`, `saveKey`/`runTest`, `PrefKey`, the `AppGraph` pass, the senders of `APP_OPEN`, the Settings section, `discoveredAtMs`) | 0 | yes | 2 | 0 |
| 03-32 | 7 (`StatusCard` is private, `statusCardCopy`, `goTo`, `onShowSyncDetails`, `world`, `shellTest`, `LocalPrefs`) | 0 | yes | 1 | 0 |
| 03-34 | 8 (12 alert kinds, `ALERT_ORDER`, `showAffected`, the wiring near line 306, `AlertAction`, two existing banner cases, `confirms`) | 0 | yes | 1 | 0 |

- Dimension 13: 29 premises read at source, 0 contradicted, 0 unverified among those read.
- Dimension 14: 4/4 plans can start. `tools/privacy-files.sh` does not exist today; 03-02 builds it before 03-34 needs it.
- Dimension 15: 6 gates read, 0 pass in the broken world. All six pass a shell syntax check, and both supplied probes report severity none for them.

#### What I could not check

- No gate was run: Gradle was not allowed, and the tests do not exist yet.
- "Before" texts come from the change list only, because there is no snapshot to compare with.
- I did not re-check premises the edits do not touch: the language list and `SttParams` in 03-14, and `contract` in `SyncBannerUiTest`. They stand as pass 4 left them.
- Outside my range I read only the parts of other plans that touch prices, core lengths or the re-run classes.

### Checker D (edits in 03-18, 03-VALIDATION.md, whole phase)

#### ISSUES FOUND

**Phase:** 03-transcription
**Plans checked:** 40 for the whole-phase checks; 03-18 and 03-VALIDATION.md in depth
**Issues:** 0 blockers, 0 warnings, 1 info. This is advisory only, so no revision is required.

#### Issues

```yaml
issues:
  - plan: null
    dimension: cross_plan_data_contracts
    severity: info
    required_property: "The estimate for a recording follows the parts that are really sent"
    description: >
      03-CONTRACTS.md:146 (grep 'fun uploadMsOf(durationMs)') adds an overlap for each part after the first, for every recording.
      A file that is not Ogg/Opus goes up whole up to 90 minutes (D-03; 03-18 Task 3, grep 'still goes up whole'), so it has no overlap.
      Computed for a 75-minute WAV or MP3: US$0.39 sent, shown as 0.40 at 55-minute cores and 0.41 at 30.
      For 90 minutes: 0.47 sent, shown as 0.48 or 0.49.
      In the other direction, voice samples (if 03-15 keeps them) are not in the estimate: at most 3 minutes per later part, about US$0.50 on 30 hours at 55-minute cores.
      Every price says "about", no gate or named case compares either situation, and money is not a limit (operator, 2026-12-29).
    fix_hint: "None needed for execution; one KDoc sentence at uploadMsOf would state both limits"
```

#### My range: fix-edits.md entries

| Entry | File:line | Result |
|---|---|---|
| 21 | 03-18-PLAN.md:145 | VERIFIED. 91 min gives cores 55+36 (2 requests), or 30+30+31 (3 requests, because the last minute joins). The case states both. |
| 22 | 03-18-PLAN.md:149 | VERIFIED. Only MP3s over 90 minutes are cut. |
| 23 | 03-18-PLAN.md:149 | VERIFIED. It agrees with 03-CONTEXT.md D-03 and P-4. `otherFormatsGoWhole` uses short fixtures and stays true in both branches. 03-18 stays the only plan that a P-4 answer changes. |
| 40 | 03-VALIDATION.md:92 | VERIFIED. Line 153 is the gate of 03-13 Task 2. |
| 41 | 03-VALIDATION.md:93 | VERIFIED. Line 182 is the gate of 03-13 Task 3. |

#### Whole-phase checks

**1. The change list is complete and true.**
- All 41 "after" texts stand at their stated lines. For the replacements, the "before" text is gone.
- A checksum list of 49 phase files exists, `rev5/before.sha`, written at 20:44, after pass 4 ended at 20:38. Exactly the twelve named files differ from it, and the other 37 are identical.
- I diffed all twelve against copies whose hashes match that list. Every changed line belongs to a listed entry, and there is no unlisted edit.
- Independent of the planner's files, the path probe and the failing-direction probe of pass 4 and pass 5 differ in one command only: 03-13 Task 2, which gained `severalPartsEndDone`.
- **Reach:** the checksum list and copies come from the planner's working folders. File times agree with them. A change between 20:38 and 20:44 would show only by file time, and I found none.

**2. Numbers that depend on the core length.** I recomputed them with the C-04 and C-08 rules:

| Number | 55-minute cores | 30-minute cores |
|---|---|---|
| Longest single part; one ms more | 60 min → 1; 2 | 35 min → 1; 2 |
| 30 hours | 33 parts | 60 parts |
| 30 min | US$0.16 | US$0.16 |
| 42 min | US$0.22 | US$0.23 |
| 60 min recording | US$0.31 | US$0.32 |
| One upload of 60 min | US$0.31 | US$0.31 |
| 20 × 35 min + 1 × 140 min | 844 min, US$4.40 | 848 min, US$4.40 |
| 33 whole cores | 33 parts | 33 parts |
| 36-hour guard, 80 half-hours | 72, then 73, then 81 | the same |
| Guard at 35.5 h, two half-hours | 36 h goes, 36.5 h does not | the same |

- The request counts in `MultiPartTest` and `severalPartsEndDone` (3, 5, 4, 2, 0 more) hold at both lengths.
- No gate in 03-08, 03-15, 03-20 or 03-22 compares a part count with a fixed number. `parts_planned` accepts any positive number, and `parts_done` must equal its own total.
- What remains tied to 55 minutes is prose or a copy example only: US$10.19 and US$10.20, and "13 of 33 parts".

**3. Stability across plans.**
- By script, 40 test classes are run by the gates of more than one plan; 26 of them are owned or re-run by the ten changed plans. For those 26 I compared the cases in the plan text, and no earlier assertion is contradicted by a later plan's behaviour.
- The closest points:
  - 504 cases once 03-11 re-plans: `tapAfterLostThen504` stays at 3 requests.
  - `AppGraph` cases once 03-16 sends by itself: recordings that were in the vault first count as old, so nothing extra is sent.
  - `confirmNamesTheCost` under 03-14 and 03-32: one part at both lengths.
  - The `MultiPartTest` end state under 03-13: 03-11 no longer asserts it.

**4. Nothing structural moved.**
- There are 40 plans, 24 waves and 78 tasks. Every wave is the highest dependency plus 1, and no two plans in one wave share a file.
- Task files equal `files_modified`. The only difference is the word `none` in the 03-05 checkpoint.
- 03-VALIDATION.md has 78 rows, each citation points at its task's gate line, and the class names match the gate.
- All 195 contract anchor citations resolve.
- ROADMAP.md lists 40 plans in the right waves.
- 9 of 9 requirement ids, D-01 to D-23 and T-01 to T-18 are cited.
- None of the 48 changed or untracked files holds an absolute home path. `redteam-scratch/` does, and git ignores it.
- `rt_lint.py --gate` passes: 0 hard stops, 0 over budget, 0 duplicate contracts.

**5. Price contract, outside checker C's plans.**
- 03-03 (its own rate, one part), 03-07 (`uploadMsPlanned`, `requestUploadMs`), 03-08 (a part's own estimate), 03-18 (measured length) and 03-39 (`costMicroUsd` for the uploaded length) agree with C-08 and C-10.
- 03-05, 03-15, 03-20, 03-22 and 03-24 name expected spend only.

#### Dimensions 13 to 15

| Plan | Premises read at source | Gates | Start |
|---|---|---|---|
| 03-18 | 20 read, 0 contradicted, 0 unverified | 3 read, 0 pass in the broken world | Can start |

- **Dimension 13: 20 premises read at source, 0 contradicted, 0 unverified.** They cover `JobErrorKind` (JobRunner.kt:20), `mpegFrame` (AudioSniffer.kt:117), both `durationMs` columns, `b.ext`, the P-4 query (03-RESEARCH.md:412), the UI-SPEC P-4 section, the MP3 fixtures, the tools, `ffprobe`, `sqlite3` and six existing test classes. `tools/privacy-files.sh` does not exist yet; 03-02 creates it and 03-18 depends on it through earlier plans.
- **Dimension 14: 1/1 plans can start.**
- **Dimension 15: 3 gates read, 0 pass in the broken world.** I ran the Task 3 gate in seven made-up worlds. Both correct branches passed. It failed for a missing `split_built` line, a missing `longMp3GoesInParts`, missing code, no test results and the state before execution. The gates of Tasks 1 and 2, run on today's tree, end in `MISSING:`; I judged their other broken worlds by reading.

#### What I could not check

- Whether an edit was made and undone between 20:38 and 20:44, beyond file times.
- The behaviour of the tests themselves. No code exists yet, so stability is judged from the plan text.
- I did not repeat D13 to D15 for plans outside my range. For those I ran only the cross-plan checks above.

##### Recommendation

0 blockers, 0 warnings. Advisory only; no revision required.


## Iteration 6 — 2026-12-30 (amendment: the request's link and the money triggers)

Checked: 03-41, 03-02, 03-06, 03-11, 03-28, 03-39 and the changed shared files. Condensed from the checker's return; the issue list is complete.

**ISSUES FOUND: 0 blockers, 2 warnings, 4 info**

```yaml
issues:
  - plan: "03-39"
    task: 1
    dimension: gate_soundness
    severity: warning
    required_property: "costMicroUsd is computed from a rate defined when 03-39 runs, by the run's language, and a wrong value fails a named case"
    description: "SttPrice.kt first exists in 03-14 (wave 14); 03-39 is wave 7. The gate checks only that the column is set. Ledger.kt is missing from Task 1 files and read_first."
  - plan: "03-41"
    task: 2
    dimension: gate_soundness
    severity: warning
    required_property: "oneWayIn counts statements that add a row, not trigger definitions on the table"
    description: "03-02 adds 'BEFORE INSERT ON provider_request' twice to VaultDbFactory.kt; a plain search turns 03-02's own gate red"
  - plan: "03-41"
    task: 2
    dimension: gate_soundness
    severity: info
    required_property: "A change in any scanned source makes the scanning test run again"
  - plan: null
    dimension: data_contracts
    severity: info
    required_property: "The restore contract covers rows that were in flight at backup time"
  - plan: "03-02"
    task: 1
    dimension: verification
    severity: info
    required_property: "The two bracket cases stay in the gate"
  - plan: null
    dimension: process
    severity: info
    required_property: "The exit gate log matches the plan set"
```

Its own model of the money guard: 5,685 histories replayed in final state, 0 refused (earlier text: 637); 101,470 allowed live sends, 0 refused; no second send beside `UPLOADING`, `SENT` or `DONE`; cost by link A 450,000 and B 0 micro-US$, by payload key 300,000 each. It built 03-41's change in a scratch copy: Room 3.0.3 accepts the insert with the literal state, and the freeze check passes.

## Iteration 7 — 2026-12-30 (re-check after the one fix round)

Checked: the two warnings, and in full 03-02, 03-03, 03-05, 03-14, 03-39, 03-41. Condensed from the checker's return.

**0 blockers, 0 warnings, 1 info. Accept the amendment as it is.**

- Warning 1 closed: `SttPrice.kt` has one home (03-03, wave 4); `costByLanguage` pins 174 and 143 micro-US$ for the 2,002 ms fixture.
- Warning 2 closed: the pattern of `oneWayIn` counts 0 on the amended trigger SQL and 1 on Room's generated insert.
- Info, 03-05 Task 1: `refusesPastStop` names US$ amounts only, so a conversion from micro-US$ that gives 0 could pass. No plan edit; the executor adds a case that starts from an upload length.
- Not verified by it: the new cases themselves (they do not exist yet), `:shared:compileAndroidMain` with the change, the joint model of two recordings (run separately, see the Exit Gate Log).

## Iteration 8 — 2027-01-01 (gap round: seam and review fixes)

Checked: 03-42, 03-43, 03-44 and the changed shared files. Two checkers; both returns are condensed here, the two issue lists are complete. Below each list stands how every issue was closed in the one revision that followed.

**Together: 4 blockers, 10 warnings, 8 infos.**

### Checker 1 (03-42)

**2 blockers, 4 warnings, 3 infos.** Its own model of step 3, written from the contract before it opened the planner's, agrees with the plan's numbers: 20 words in `long30` (seams 4, 14, 31), none in the two others, and today's cut is the stored one at all 38 seams.

```yaml
issues:
  - plan: "03-42"
    task: 1
    dimension: context_compliance
    severity: blocker
    description: >
      The truth "No word appears twice because of it" and the contract's "Never twice" do not hold. The guard compares the
      NUMBER of words in a pause with the number of unpaired words beside it, so it protects only a retimed word that is
      alone in the pause. Constructed case: a word given 700 ms later, plus one real word in the same pause of 5,280 ms.
      Both are added and the retimed word is shown twice (the same with 3 or 10 real words, and at 2,000 ms).
      The planned case sameWordAtOtherTimesIsNotShownTwice feeds only the single-word form, so it stays green.
      Deepgram does retime words: in the stored overlaps, 44 of 11,931 words have no partner in either answer although the
      same word stands within 2 s. In long30 seam 2 (pause at 0.4 to 1.4 s of the overlap) the rule would show such a
      word twice; only the cut, which always lies in the middle minute, keeps it out.
      Simulated at about that rate (0.4%, up to 1 s, six pauses a seam, 4,000 seams): 289 doubled at 1 s, 52 at 2 s.
      The contract's accepted limits do not name this; the plan asks the KDoc for two other limits only.
      The ruling says "Nothing may appear twice".
    required_property: >
      Either no retimed word is doubled, or the limit stands in #c-09-pure with its number, the truth says what holds,
      a case shows it, and the session that gave the ruling has accepted it.
    fix_hint: >
      Write the limit down and get it accepted. I found no time-only rule that closes it: dropping one word per unpaired
      neighbour still left 161 doubled and hid 3,250 words instead of 887.

  - plan: "03-42"
    task: 1
    dimension: startability
    severity: blocker
    description: >
      oneStrayWordHidesNothing asks for "60 joins ... none doubled" without naming shift or jitter. Correct code fails it
      with the helper the plan points to: `reading` in SeamTest.kt always adds up to 40 ms of jitter. Five blocks of 60,
      run on the planner's own rule: shift 0, jitter 40: 7, 1, 3, 5, 5 doubled. Shift up to 300, no jitter: 8, 8, 12, 12, 2.
      No jitter and shift up to 60: 0 in every block. The contract's "none doubled" was measured without jitter.
      An executor would have to bend either the rule or the case.
    required_property: "The case names conditions under which the contract's rule passes."
    fix_hint: "Say: no jitter, shift 0 (or up to 60 ms); the bound of 1 in 1,000 counts the talker's words in the overlap."

  - plan: "03-42"
    task: 3
    dimension: startability
    severity: warning
    description: >
      finds_both_runs: "neither there, or not complete -> ends non-zero". In every rebuilt file the OLD run is not complete:
      ProofRunner.kt:591 sets completedAtMs = NULL for it. Measured in long30-again and s3-overlap-again. A tool that asks
      both runs to be complete passes its own tests and refuses all three real files.
    required_property: "Only the run again-<id> must be complete; the old one is recognised by its lines."
    fix_hint: "Say it in the behaviour, and let the test database have completedAtMs NULL for the old run."

  - plan: "03-42"
    task: 3
    dimension: gate_soundness
    severity: warning
    description: >
      The gate accepts additions at the wrong seams. I ran it on a made-up block with seam 15 in place of 14: exit 0.
      It checks "3 seams, 20 words" only, while the plan knows 4 (1), 14 (1) and 31 (18).
    required_property: "The gate is red when the additions stand at other seams than 4, 14 and 31, or in other numbers."
    fix_hint: "Compare the three lines: seam 4 = 0/1, seam 14 = 1/0, seam 31 = 18/0 (later/earlier)."

  - plan: "03-42"
    task: 2
    dimension: source_grounding
    severity: warning
    description: >
      read_first says personSilentInOneOverlap shows "how one part is made to hear less". It does not: there the person is
      silent for both parts (`said` itself leaves them out). FakeDeepgram has one `said` for all uploads. The named lines
      225 to 245 are lineAcrossTheSeam and wholeOrAbsent.
    required_property: "The plan names a mechanism that exists for one answer that hears less."
    fix_hint: "Act.Answer(before = { deepgram.said = less }) works: `before` runs before `said` is read. Set it back for part 3."

  - plan: "03-42"
    task: 1
    dimension: task_completeness
    severity: warning
    description: >
      Two people would not build quite the same step 3:
      (a) "words of S directly beside the stretch": the word with the latest end, or the one before in the list? They differ
      when two people talk. (b) Does a word of S outside the overlap, or outside the 2,000 ms, count as "no partner"?
      (c) `before` may name a word behind the cut, which is not shown; the planner's model clamps it to the cut, the contract
      does not say so, and an unclamped addition would vanish. (d) Is FIT_MS measured on moved times?
      None changes a stored run: (a) and (b) give 20/0/0 either way, and (c) never occurred in my simulations.
      (a) does change simulated results (retimed words doubled: 100 or 86).
    required_property: "Each of the four has one answer in #c-09-pure."
    fix_hint: "One clause each; for (c): never behind prevEnd, never before nextStart."

  - plan: "03-42"
    task: 1
    dimension: scope_sanity
    severity: info
    description: >
      PAIR_EDGE_MS is not needed by any number I found. With 0 the stored runs give the same 20/0/0, no simulation doubled
      noticeably more (292 against 289 at worst), and beside a stray word it hid fewer (31 against 75). No case or gate would notice its absence.
    required_property: "A constant in the contract has a case that fails without it, or is left out."
    fix_hint: "Drop it, or add the case it was made for."

  - plan: "03-42"
    task: 1
    dimension: gate_soundness
    severity: info
    description: >
      Without the partner test, Task 1 may stay green (0 or 1 doubled in 2,000 overlaps). Task 3 catches it: 21 words
      in long30 and 1 in s3-samples.
    required_property: "The partner test has a case of its own."
    fix_hint: "Slow talk with pauses up to 1.5 s: 5 doubled in 1,000 overlaps without it, 0 with it."

  - plan: "03-42"
    task: 1
    dimension: verification_derivation
    severity: info
    description: >
      MIN_SHIFT_WORDS = 10 helps at the shifts seen so far (20 ms at most): with one word heard, 21 doubled against 52.
      With shifts up to 300 ms and 8 to 12 words heard it hurts: 261, 213, 168 and 95 doubled, against 39, 34, 21 and 8.
    required_property: "The choice is recorded with the shift range it is made for."
    fix_hint: "One sentence in the contract."
```

Also from this return:

- 1 s against 2 s: 1 s is defensible. 500 ms gains nothing in the stored runs and doubles about nine times as often (924 against 98 in 1,000 overlaps with 2% of the words retimed by up to 0.9 s); 2 s loses 8 real words of `long30`.
- Tried to break the old text: pauses in one or both parts, at the borders and at the cut, two people at once, and 2% of the words stretched by up to 4 s doubled nothing. Retimed words did (the first blocker), and so did parts that heard about 10 words at a shift of 300 ms (168 in 500 overlaps) and overlaps of 30, 10 and 3 s (7, 40 and 27).
- Would a wrong build be seen? A shift with the wrong sign, no fit test, no end at the border and an ignored third part: yes, each by a case. No partner test: only by Task 3. No `PAIR_EDGE_MS`, or additions at the wrong seam: by nothing.
- Frontmatter and waves of 03-24 and 03-25: correct. About 20 premises read at source, 1 contradicted, 1 incomplete; 3 gates read, 1 passes in a broken world.
- Not checked: no Kotlin was built; three parts over one time were judged by reading; nobody has listened to the 20 words.

How each was closed:

1. *Retimed word shown twice (blocker).* Step 3 holds a word back when a shown word with the same letters stands within 2 s of it and has no partner with these letters. Retimed words doubled in 1,000 overlaps: 88 with the checked text, now 0; at up to 2 s 3,857, now 1. What is left (moved and spelled in another way: 10 words in 4,000 overlaps) is a limit in #c-09-pure and in the KDoc; the truth says so; `sameWordAtOtherTimesIsNotShownTwice` has the form with real words, `simulatedRetimedWords` the numbers.
2. *`oneStrayWordHidesNothing` without conditions (blocker).* The case names 300 overlaps, a text of its own for every word, borders up to 40 ms and answers up to 300 ms apart. Under them the new rule added no word twice in 32,000 overlaps. At most 20 in 1,000 words may stay hidden; the model has 3 to 14, by the shift and the pauses. With the words of real talk 9 were doubled in 32,000 overlaps; that limit is in #c-09-pure.
3. *The old run has no end (warning).* Only `again-<id>` must be complete; the old one counts by its lines, and the test database has NULL there.
4. *Wrong seams pass the gate (warning).* The gate compares the three lines themselves, and no other seam line may be there.
5. *Wrong pointer (warning).* `Act.Answer(before = …)` is named, in `read_first` and in the case.
6. *Four open readings (warning).* (a) is gone with the count; (b) a word outside the overlap is in no pair, so it counts; (c) `before` never leaves its side of the cut; (d) every time of the other part is its moved time. All in #c-09-pure; `aShownWordOutsideTheOverlapCounts`, `bordersOfTheOverlap`, `shiftCounts`.
7. *`PAIR_EDGE_MS` (info).* Gone: nothing was better with it, and more words stayed hidden.
8. *Partner test without a case (info).* `aPairIsOneWordHoweverSpelled`.
9. *Range of `MIN_SHIFT_WORDS` (info).* Gone, and the count of unpaired neighbours with it. With the letters no named case needs either of them: the first would keep 7 words in 32,000 overlaps with a single stray word from doubling, the second some of those that are moved and spelled differently.

### Checker 2 (03-43, 03-44)

**2 blockers, 6 warnings, 5 infos.** Both blockers are in 03-44 Task 1. Two warnings belong to 03-25 and one to 03-24.

```yaml
issues:
- plan: "03-44"
  task: 1
  dimension: source_grounding
  severity: blocker
  description: >
    A kept draft can destroy other settings, in the very case the feature is made for (a full disk).
    LocalPrefs.kt:53-68 writes one file in place and not atomically. On the JDK the keys come out sorted,
    so KEPT_DRAFTS stands before KEY_SINCE, PUT_OFF_IDS, SKIP_SILENCE, SORT_*, TRANSCRIBE_NEW and WATCHED_FOLDER_PATH.
    Measured with the same write code, 60 put-off ids, a 60-fold Hindi phrase and a file limit of 4,096 bytes:
    4,169 bytes wanted, IOException, file cut at 4,096. Reading it back, TRANSCRIBE_NEW and WATCHED_FOLDER_PATH
    were gone and SORT_KEY was cut. A lost TRANSCRIBE_NEW=false reads as ON on the Mac (LocalPrefs.kt, transcribesNew),
    so new recordings go to Deepgram after the user said no. The next good write repairs it, but here the app ends first.
    "Not now" stores 37 bytes per recording, and 03-24 step 2 tells the operator to choose it.
    The weakness is older than this plan; the plan adds unbounded text and writes at the worst moment.
  required_property: "A write of KEPT_DRAFTS that stops at any byte leaves every other setting readable and unchanged"
  fix_hint: "Write KEPT_DRAFTS as the last entry of the file; add a case that cuts the file at every length and reads the other keys"

- plan: "03-44"
  task: 1
  dimension: gate_soundness
  severity: blocker
  description: >
    Broken world: AppGraph never passes `kept`, so nothing survives a restart in the real app. The gate stays green.
    The new controller cases build their own controller. The only proof over the real graph is the extension of
    transcriptionSweep, but that case exists already, and the grep for "prefs.properties" matches today
    (PrivacyLogTest.kt:262 and :436). Forgetting both the wiring and the extension passes.
  required_property: "The gate is red when the real AppGraph does not hand its LocalPrefs to TranscriptController"
  fix_hint: "A case with a new name over two AppGraphs in one folder, named in the gate"

- plan: "03-43"
  task: 2
  dimension: source_grounding
  severity: warning
  description: >
    "The question counts only what would be sent" is not true for an MP3 without a vault length, and C-08 describes it wrongly
    ("in the question as an unknown length"). LibraryController.kt:212 counts `blobDurationMs ?: durationMs`, so the plan's own
    example (listed with 100 min) enters the hours and the price, and is refused later if it really is that long.
    VaultVerify.kt:74 measures only Opus, so a downloaded Plaud MP3 has no vault length. The number is too high, never too low.
  required_property: "Contract, truth and code say the same about an MP3 with only a listed length, and its hours and price are not promised as sent"
  fix_hint: "Count such a file as unknown length, or state the exception in C-08 and the truth; assert audioMs and unknown for it"

- plan: "03-43"
  task: 2
  dimension: requirement_coverage
  severity: warning
  description: >
    A too-long file takes the guard's hours until the lane has refused it. autoQueuedMs leaves out only jobs that ended TOO_LONG,
    and a new job waits QUEUED while a long run is going (AppGraph.kt, KDoc of wakeTranscribe). A 40 h WAV queued behind
    a long run leaves -4 h, so every new recording is held for good. A second too-long file is held too (0 <= -4 h is false).
    backlog() then hides it, so it never gets the card that says why. The planned case lets the lane run in between and misses this.
  required_property: "A file that wholeFileLimit refuses takes no hours at any moment and is never held"
  fix_hint: "Pass such rows around the partition, and apply the same limit in autoQueuedMs; add the case without a lane run between two passes"

- plan: "03-44"
  task: 1
  dimension: context_compliance
  severity: warning
  description: >
    A kept text can overwrite a newer correction. The text is stored in the database, taking it out of the file fails,
    the same line is corrected again, and the app ends before any settings write succeeds. At the next start the old text
    is an open draft. flushDraft walks every draft, also of recordings nobody opened (TranscriptController.kt:244-246),
    and writes it over the newer text. "The line reads so already" does not catch it. Rare, but silent.
  required_property: "A kept text is stored by itself only into a line that still reads what it read when the text was kept"
  fix_hint: "Keep the line's text of that moment in the entry and compare before the flush"

- plan: "03-24"
  task: 2
  dimension: requirement_coverage
  severity: warning
  description: >
    Coordinator finding 13 is missing. Nothing checks that Plaud is connected before the key is typed (step 2, and step 7 on the Fold).
    If it is not, connecting later makes the whole library "new": up to 36 hours, about US$11.
  required_property: "The session checks the Plaud connection before a Deepgram key is typed"
  fix_hint: "One line in session.sh and in step 2"

- plan: "03-25"
  task: 2
  dimension: requirement_coverage
  severity: warning
  description: >
    Coordinator finding 21 (critical) has no plan: no repair test, no count of how often it happens, no question to the operator.
    proof-30h.md line 1 is NO-GO on three checks: longest_gap_over_speech_ms (16,670 ms), same_voice_pct and quiet_lines.
    03-25 asks the operator only about the speaker clause (lines 26, 114, 142). The merge question would pass over missing speech.
  required_property: "Before the merge the operator hears every failed check of the 30-hour run and chooses for missing speech: repair, mark or known limit"
  fix_hint: "A question and a gate line in 03-25, and a small plan for the repair test"

- plan: "03-25"
  task: 2
  dimension: requirement_coverage
  severity: warning
  description: >
    Coordinator finding 14 says 03-25 puts the names gap of success criterion 5 before the operator. 03-25 does not.
    ROADMAP criterion 5 still promises that re-transcribing keeps the speaker names.
  required_property: "The operator decides on criterion 5 as the app really meets it"
  fix_hint: "Add it beside the speaker clause"

- plan: "03-44"
  task: 1
  dimension: gate_soundness
  severity: info
  description: >
    A dropped draft can come back if flushDraft takes its snapshot, the user presses Escape, and the file is written after that.
    No planned case covers it.
  required_property: "The entry is written from the drafts as they are at that moment"
  fix_hint: "Write and remove under one lock, from the current value of _drafts"

- plan: "03-44"
  task: 1
  dimension: key_links_planned
  severity: info
  description: "The entry holds line id and text only. LineDraft.edited (TranscriptModels.kt:93) would be false after a restart, so an edited line loses its mark while the editor is open."
  required_property: "A restored draft shows the line's true mark"
  fix_hint: "Set it when the kept text is compared with the line"

- plan: "03-44"
  task: 3
  dimension: verification_derivation
  severity: info
  description: >
    The ladder starts too high: with and without corrections the work fits in the first step, 64 MB, so both numbers read 64.
    Also, ManyAnswers numbers its words, so no word occurs in 5,000 lines; "internal" alone does not give that replacement.
    The correction rows must be written one by one.
  required_property: "The two heaps are measured, not capped by the first step"
  fix_hint: "Begin at 32 MB; say how the 5,000 rows are made"

- plan: "03-43"
  task: null
  dimension: scope_sanity
  severity: info
  description: "19 files, over the 15-file line; 03-44 has 15. Three small tasks each and no file shared with 03-42, so I would not split."
  required_property: "The size is a known choice"
  fix_hint: "None needed"

- plan: "03-43"
  task: null
  dimension: source_grounding
  severity: info
  description: "The objective says 'The operator has decided each of them'. This is the same false sentence as known point (1) in 03-42."
  required_property: "The plan names who ruled"
  fix_hint: "Same correction as in 03-42"
```

Also from this return:

- The settings file: only `LocalPrefs` reads it, Android's backup leaves it out (Phase 5 must too), the quit does not get slower.
- The order of runs: no money rule reads the first row; `wasRefused` then looks at the same run as the row. 10,000 recordings with 30,000 jobs took 9 ms with the old order and 12 ms with the new one.
- The guard: no way around it. `TOO_LONG` is given only while the run has no part, so nothing was sent.
- The sentences: none is false in a state where it shows.
- The memory case fits far below 192 MB: 320,739 stored words, 16,059 lines, 5,300 corrections, at every step from 256 down to 64 MB; without corrections in 32 MB too.
- Findings marked "before the pull request leaves draft": 3, 19, 5/14, 12, 6 and 23 are covered; 13 and 21 were missing, 20 half covered (folding while a line is open).
- About 40 premises read at source, 1 contradicted; 6 gates read, 1 passes in a broken world.
- Not checked: a disk that is really full (it used a limit on the file size), the Fold's memory, CI's Linux.

How each was closed:

1. *A kept text can destroy settings (blocker).* Kept texts have two files of their own, written by the same class. The older weakness is closed as well, in a commit of its own: the settings stand in two files, each with a sum, and the good one is never written first. Tried in 11,862 places to stop: always the old or the new settings. `aStoppedWriteNeverTurnsSendingOn` is red today. The hint (last entry of the file) was not taken: a cut in the filter before it still ends the later settings.
2. *Gate green without the wiring (blocker).* `theGraphKeepsTheDraft`, two real `AppGraph`s over one folder, named in the gate, which also sees that the case builds no controller.
3. *MP3 with a listed length only (warning).* It counts as of unknown length, outside the hours and the price; contract, truth and `backlogLeavesOutWhatCannotGo` say so.
4. *A too-long file and the guard (warning).* It goes past the division and is never held; the hours already queued are judged by the same function. `refusedFileTakesNothingOfTheGuard` has three passes without the lane.
5. *A kept text over a newer one (warning).* The entry holds what the line read; anything else there wins. `aNewerTextWins`.
6. *03-24, Plaud's connection (warning).* In steps 2 and 7, as `session.sh` has it, and the question about folding in step 7.
7. *03-25, missing speech (warning).* Each failed check of the run has a question and a gate line; the gate reads the list of failed checks from the evidence. No plan for a trial: it has been made.
8. *03-25, criterion 5 (warning).* A question, a gate line, and the sentence in ROADMAP.md follows the answer.
9. *A dropped draft comes back (info).* The entry is made inside the lock from the drafts of that moment; `storedOrDroppedIsForgotten` has the case.
10. *The line's mark (info).* Set when the kept text is compared with its line.
11. *The ladder (info).* It begins at 32 MB, and the plan says how the word gets into 5,000 lines and how the rows are written.
12. *The size of 03-43 (info).* Now 23 files with the banner; a known choice, with its reason in the objective.
13. *Who ruled (info).* Corrected in 03-42 and 03-43.

## Iteration 9 — 2027-01-01 (re-check of the gap round, and a second revision of the text)

Checked: 03-42, 03-43, 03-44, 03-24, 03-25 and the changed shared files at `47184f4`. Two checkers; both returns are condensed here, the two issue lists are complete.

**Together: 0 blockers, 3 warnings, 9 infos.** All 22 issues of iteration 8 are closed. The clause of step 3 about a shown word whose partner has other letters is accepted.

### Checker 1 (03-42, C-09 step 3, 03-25)

**0 blockers, 2 warnings, 6 infos.** Both warnings are wrong facts in the questions of 03-25.

```yaml
issues:
  - plan: "03-25"
    task: 2
    dimension: source_grounding
    severity: warning
    description: >
      "The long ones came back in a trial when the piece was sent once more" is not what was measured (execution log,
      2027-01-01T05:08Z). Only two long places were tried. The talk at 1,298 s came back in the run's own setting
      (38 words). The book at 3,705 s did not: 3 words as a short piece, 13 as a 60 s piece, and 23 only in plain English,
      which the same log calls no general setting. The longest place (16.7 s) was not tried. The operator would choose
      `mark and second request` on a promise that held for one of two.
    required_property: "The operator hears how many places were tried, in which setting, and what came back."
    fix_hint: >
      "Two long places were tried. One came back when sent again as it was. The other came back in full only with the
      language set to plain English. Two short ones did not clearly."

  - plan: "03-25"
    task: 2
    dimension: source_grounding
    severity: warning
    description: >
      "One of six lines that were 0 to 8 dB louder than the noise" is wrong. 0 to 8 dB belongs to the missed line alone
      (03-22-SUMMARY, section 3). By the table in 03-20-SUMMARY the six reach from about 0 to 16 dB over the noise of -64.7 dB;
      HI-1 lies 11 to 16 dB over it. The missed line is the quietest of the six.
    required_property: "The level is said of the line it was measured on."
    fix_hint: "Of six quiet lines, the quietest was not recognised; it was 0 to 8 dB louder than the noise."

  - plan: "03-25"
    task: 2
    dimension: source_grounding
    severity: info
    description: >
      The second model's numbers (15 with speech, 148 s; 43 without; 17 unsure) agree with the execution log, but no file
      in the repository holds them. 03-22-SUMMARY, which this task tells the reader to open, says under "Not verified" that no second
      model heard the 72 other gaps. Nobody has listened to the places either, and the question does not say so.
    required_property: "The numbers can be found from the plan, and the older sentence does not contradict them unexplained."
    fix_hint: "Name the source and date in the plan, and add: nobody has listened."

  - plan: "03-25"
    task: 2
    dimension: context_compliance
    severity: info
    description: >
      (a) The speaker question leaves out what a user sees first: 177 voices in all, 166 of them in the book, which has one reader
      at a time. (b) After `accept` on criterion 5 only ROADMAP.md is changed and checked. REQUIREMENTS.md:24 (STT-06) makes the same
      promise, "without losing speaker names". (c) The action also changes the table row in evidence/README.md, which
      is not in the task's <files>.
    required_property: "The operator hears the visible effect, and no other document keeps the promise that was given up."
    fix_hint: "One sentence with 177; STT-06 and README.md beside ROADMAP.md."

  - plan: "03-42"
    task: 1
    dimension: task_completeness
    severity: info
    description: >
      "A shown word with the same letters" has two readings: only words of S, or also O's own shown words. The planner's model
      takes S. Stored runs: no difference. Simulated with the words of real talk: 417 or 428 words stay hidden, none doubled either way.
    required_property: "One reading."
    fix_hint: "'a shown word of S'; what came in on the earlier side is then a word of S for the later side."

  - plan: "03-42"
    task: 1
    dimension: gate_soundness
    severity: info
    description: >
      "A word held back in the middle splits them into two entries" has no built case. A build that writes one entry over the
      held word passes every built case I made from the plan, and `simulatedRetimedWords` under my settings. Only
      `oneStrayWordHidesNothing` caught it (2 to 7 words twice in each of 10 blocks of 300).
    required_property: "A built case has a held word between two real ones."
    fix_hint: "In sameWordAtOtherTimes put one of the three real words before 'w', for instance at +400 ms, with 'w' at +900."

  - plan: "03-42"
    task: 1
    dimension: gate_soundness
    severity: info
    description: >
      The clause that `before` never leaves its side of the cut has a case that passes without it. In a pause across the cut, the word
      that ends the pause is already the one at `prevEnd`. In all my simulations the clause never changed a place.
    required_property: "Known as a safeguard without a failing case, or built so that it fails."
    fix_hint: "None needed."

  - plan: "03-42"
    task: null
    dimension: verification_derivation
    severity: info
    description: >
      Two sentences about the stored runs can mislead. "2 have a shown word with the same letters beside them": both also stand in a pause
      under 1 s, so at 1 s the letters hold back nothing there. And because of that, Task 3 gives 20/0/0 without the
      letters too: only Task 1 proves them.
    required_property: "The reader knows which proof carries the letters."
    fix_hint: "One clause in the contract."
```

Also from this return:

- Its own model again gives every exact number of the contract (20, 0 and 0 words; 12, 20 and 22 by the length of the pause; 116 hidden words; 204 of 11,802 pairs). The simulated numbers agree in size: with both real rates 4 words doubled in 4,000 overlaps, the contract has 10.
- No attempt to break the rule added a word twice, except words that land more than 2 s away (11 in 1,000 overlaps with 2% of the words moved by up to 2 s), which the contract names.
- Every clause that was taken away turns a named case red. The gate of 03-42 Task 3 refuses wrong seams, 17/1 for 18/0 and a missing `same_sound`.
- Not checked: no Kotlin was built; the cases with three parts, with speakers and with sentences were judged by reading; nobody has listened to the 20 words.

How each was closed:

1. *Missing speech (warning).* The question says what was tried and what came back, that nobody has listened, and that sending a piece again is no cure.
2. *The quiet line (warning).* The level is said of the quietest line alone.
3. *Source of the numbers (info).* `evidence/raw/missing-speech.md`, in `read_first`; 03-22-SUMMARY.md points to it.
4. *Visible effect, STT-06, README.md (info).* One sentence with 177 and 166. STT-06 is changed in the same commit as ROADMAP.md, the gate looks at both, and all files stand in the task.
5. *Two readings of "a shown word" (info).* "A shown word of S"; what came in on the earlier side is one for the later side.
6. *A held word between two real ones (info).* In `sameWordAtOtherTimesIsNotShownTwice`. In the model a build with one entry over the held word shows it twice there, and once in the older form of the case.
7. *`before` stays on its side (info).* Named in the contract as a safeguard without a failing case.
8. *Which proof carries the letters (info).* Said in the contract. Counted again: without the letters the stored runs still get 20, 0 and 0 words at 1 s.

### Checker 2 (03-43, 03-44, 03-24, 03-25)

**0 blockers, 1 warning, 3 infos.**

```yaml
issues:
  - plan: "03-44"
    task: 1
    dimension: gate_soundness
    severity: warning
    required_property: >
      The named settings cases are red for a build that writes prefs.properties first whatever
      the state of the copy. A stop while the copy is torn or absent leaves the old or the new settings.
    description: >
      03-44-PLAN.md:115-117. aStoppedWriteNeverTurnsSendingOn has the other file always whole.
      theOnlyWholeCopyIsNotWrittenFirst has only the mirror state (prefs.properties cut, copy good).
      aFileOfAnOlderBuildIsRead stops no write. I built "always prefs.properties, then the copy":
      it passes all three (1,232 stops, 0 bad; copy kept; older file read, two whole files after).
      In use it breaks. From an older build's single file, which is every installed app at its first
      change after the update, 119 of 631 stops give neither old nor new settings, 15 with sending on.
      From a torn copy it is 137 of 614, 47 with sending on.
      The contract's order is right (03-CONTRACTS.md:214), but no case holds it.
    fix_hint: >
      Run the same stops through the class's own write order from two more starts: one file of an
      older build without a copy, and a good prefs.properties with a cut copy.

  - plan: "03-44"
    task: 1
    dimension: source_grounding
    severity: info
    required_property: "An empty file, or one that ends inside its first line, does not count as whole while the other file is whole"
    description: >
      03-CONTRACTS.md:212 calls a file whole "when it has no such line". A file created and stopped
      at 0 to 9 bytes has none, so an empty prefs.properties beats a good copy. For settings this
      needs a first install on a full disk. For drafts.properties it is the case the files are
      made for: the first refused draft, the copy written whole, no room left for the second file,
      and the text is not offered after the restart. The act did say false, so nothing is promised wrongly.
    fix_hint: "Count a file without one complete line as not whole"

  - plan: "03-44"
    task: 1
    dimension: key_links_planned
    severity: info
    required_property: "A kept text is on the disk whenever the act says so, and an entry not yet decided is not overwritten or removed"
    description: >
      Three loose ends in 03-CONTRACTS.md:216-218.
      (a) "Where the file says so already it writes nothing": a build that compares with its values
      in memory skips the retry after a failed write; no case asks for that.
      (b) The entries are compared "once". If the rows could not be read then, and the recording is
      opened again in the same life and a line edited, the act replaces or removes the undecided entry.
      (c) After a refused save, an undo changes `reads` in the draft but not in the entry. A kill
      before the next flush makes the entry look older than its line, and the text is dropped.
    fix_hint: "Compare with what was last written successfully; compare again at the next read if it failed; run the act when `change` sets `reads`"

  - plan: "03-25"
    task: 2
    dimension: source_grounding
    severity: info
    required_property: "Every number told to the operator before the merge has a source in the repository"
    description: >
      The missing-speech question in 03-25 Task 2 says a second model heard speech at about 15 places
      (148 s), none at 43, unsure at 17, and that a trial brought the long ones back. Only the notes
      folder has this (coordinator-state.md:177). 03-22-SUMMARY.md:208, which the same task tells the
      executor to read, still says "no second model heard them". 75 places and 367.6 s are in the evidence.
    fix_hint: "An evidence block with the counts, or one sentence in 03-25 that names this later measurement"
```

Also from this return:

- It built the contract's two files in a scratch copy and stopped writes from six start states: 3,731 stops of one change and 104,651 of two stops in a row, always the old or the new settings. The six older test classes stay green with it.
- A stopped write of an older build, after a downgrade, is not caught: that is the older build's own fault.
- No deadlock in the act inside the lock; the click of "Keep as it was" does up to two small file writes, as every setting does.
- The gate of 03-25 refuses every missing answer and every wrong word by name.
- Not checked: a disk that is really full, the act in real code, the Fold, the window suites, CI's Linux.

How each was closed:

1. *A build that always begins with `prefs.properties` (warning).* `aStoppedWriteNeverTurnsSendingOn` has the two starts, with the stops in the class's own order, which the case finds out from the class. In the planner's model that build is red at 680 of 1,474 stops from the file of an older build (63 with sending on) and at 429 of 1,484 from a cut copy (53). The contract's order has 0 of 8,970 from six starts.
2. *An empty file (info).* A file without the sum is whole only with at least one complete line; `aRefusedDraftComesBackAfterARestart` has the case with 0 bytes. A first install keeps its defaults.
3. *Three loose ends (info).* (a) Compared with what the files hold, so a failed write is tried again; `keptDraftsSurviveARestart`. (b) Every `read` and every flush begins with the entries that are not compared yet, and until then the act leaves them alone. (c) The act runs where `change` sets `reads`; `aNewerTextWins` has the case. Named beside them as an accepted limit: a draft dropped while the files cannot be written may be offered once more.
4. *Source of the numbers (info).* As number 3 of the first list.

## Iteration 10 — 2027-01-01 (last check, only the lines of the second revision)

One checker, commit `d67a513`: **0 blockers, 1 warning, 0 infos.** All 13 points of the second revision are closed, and it found nothing that the revision broke.

```yaml
issues:
  - plan: "03-44"
    task: 1
    dimension: gate_soundness
    severity: warning
    required_property: >
      The named settings cases are red for a build that, after a failed second write, goes on
      treating the file it read at the start as the good one.
    description: >
      The contract calls the good file "the one that was read, later the one written last", and no case tested "later".
      A build that chooses it once passes every named case. In one life, with the second file of a change stopped
      and the next change stopped too, 1,326 of 2,756 places leave mixed settings, 612 with sending on; the contract's rule 0.
    fix_hint: >
      In theOnlyWholeCopyIsNotWrittenFirst, a second start: two changes in one LocalPrefs, the file refusing from the start.
```

Closed by one sentence in that case of 03-44 Task 1, as the hint has it. No contract line changed, so no fourth pass (the checker's own advice).

Also from this return: with the two new starts the build that always begins with `prefs.properties` is red at 119 of 633 and at 137 of 616 stops, the contract's rule at none. The probe with a directory in the copy's place works on the Mac; on Linux it was not run. `read`, the flush and the act can be built without a circle of locks.
