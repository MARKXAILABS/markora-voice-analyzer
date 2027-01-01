---
phase: 03-transcription
plan: 11
subsystem: transcription
status: complete
tags: [chunk-plan, time-map, ogg-opus, money-ledger, timeout-replan]
requires:
  - phase: 03-transcription
    provides: "03-08: the line PROOF core_ms of S-4; 03-06 and 03-39: Ledger.decide and the outcome table; 03-14: partsTotal; 03-26: OggOpusWriter; 03-41: ProviderRequestDao.open"
provides:
  - "planNext, halved, partsTotal, SINGLE_MAX_MS, SAMPLE_MS, MAX_SAMPLES, UNKNOWN_LENGTH_MS; TimeMap"
  - "OggOpusReader.lastPageEndingBy, inOrder, NotOpus; OggOpusWriter reads only the pages of a span"
  - "TranscribeJob as a loop over parts; Ledger.replanAndOpen, Ledger.timedOut, SendDecision.Replanned"
  - "TranscriptDao.partWithKey, replanPart; ProviderRequestDao.replannedAs"
  - "SyntheticOgg: Plaud-shaped test files of any length"
affects: [03-13, 03-15, 03-18, 03-20]
estimate:
  tokens: 140000
actuals:
  tokens: 22900
  tasks: 3
  commits: 11
plan_head_before: 6b633a2233d4f9a121bd73b7815f4fcd910b5a26
tech-stack:
  added: []
  patterns:
    - "A page's granule decides where a packet begins, so a search and a walk from the start give each packet to the same span"
    - "A pass opens the vault file once, and only when it is needed"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/SyntheticOgg.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/ChunkPlanTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/TimeMapPropertyTest.kt
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/ProviderRequestDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/TranscriptDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/ChunkPlan.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/Spans.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusWriter.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Assembler.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Ledger.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/TranscribeJob.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeDeepgram.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeResendTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/TranscribeTracerTest.kt
key-decisions:
  - "Halving works on the part's own spans, not on planNext with a shorter core: that would join a short rest again and send the same upload"
  - "A half core is cut at a multiple of 120 ms, so no packet of any size is split and the time map does not drift"
  - "Vorbis goes up whole like MP3; Opus that the reader cannot read still ends as VERIFY_FAILED"
requirements-completed: [] # STT-11 is finished by 03-13, which joins the parts
coverage:
  - id: D1
    description: "The new audio of the parts covers a recording of any length once, and no upload passes the limit"
    requirement: "STT-11"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/ChunkPlanTest.kt#coresCoverEverythingOnce"
        status: pass
    human_judgment: false
  - id: D2
    description: "Every moment of an upload leads back to its moment in the recording, also across gaps"
    requirement: "STT-11"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/TimeMapPropertyTest.kt#randomSpanLists"
        status: pass
    human_judgment: false
  - id: D3
    description: "The parts of a long file hold every packet once, and a late part is found without reading what lies before it"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt#corePacketsExactlyOnce"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt#firstPageFoundBySearch"
        status: pass
    human_judgment: false
  - id: D4
    description: "A finished part is never paid again, and a timeout leads to one shorter send before the user is asked"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt#timeoutTwiceAsks"
        status: pass
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/MultiPartTest.kt#duplicateFollowsTheReplan"
        status: pass
    human_judgment: false
duration: 35 min of work, with one checkpoint in between
completed: 2026-12-31
---

# Phase 3 Plan 11: Long recordings in parts Summary

**A long recording is cut on packet borders and goes up part by part; a finished part is never paid for again, and a part that takes Deepgram too long goes out once more with half its length.**

All three tasks are done. A run of two or more parts cannot be shown as a transcript yet: that is 03-13.

## Commits

| Commit | What |
|---|---|
| `5c00f35` | test: the plan of the parts and the time map |
| `d1bba17` | feat: `planNext`, `halved`, `TimeMap` |
| `7f1c31c` | test: `SyntheticOgg` and the rebuild cases |
| `d8e3c41` | feat: the first page by binary search, and a stop after the last |
| `b8d1b7f` | test: a span without an end |
| `cfac6ca` | fix: the end of a span could overflow (my own fault from `d8e3c41`, found by `TranscribeTracerTest`) |
| `37c7298` | test: `MultiPartTest`, with what the fakes need for it |
| `9aa90e2` | feat: the loop over parts, `replanAndOpen`, `Replanned` |
| `b14bc70` | test: an Opus file that cannot be read sends nothing |
| `4da54b2` | test: one builder for that file |
| `8cc687d` | test: the changed input of the tracer case |

## Gates

All on `8cc687d`, hidden (`JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw …`).

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim | 0 |
| `<automated>` block of Task 2, verbatim | 0 |
| `<automated>` block of Task 3, verbatim | 0 |
| `:shared:jvmTest --rerun` with `--tests` for `*.transcribe.*` (`TranscribeTracerTest` 13, `TranscribeResendTest` 14, `MultiPartTest` 13, `TranscribeCrashTest` 11, `TranscribeOutcomeTest` 17, `TranscribeRequestsTest` 9, `DeepgramUploadEngineTest` 12, `PayloadKeyTest` 3), `*.transcript.*`, `*.db.*` (`ProviderRequestOpenTest` 2, `ProviderRequestTriggerTest` 25, `RequestCostTest` 2, `TranscriptRunTest` 5, `NoDeleteTriggerTest` 10, `MigrationTest` 3), `OggRebuildTest` 18, `OggDemuxTest` 3, `TranscribeLaneTest` 6, `TwoLaneTest` 10, `AppGraphE2ETest` 29, `TranscriptControllerTest` 8, `LibraryControllerTest` 11, `PrivacyLogTest` 5, `ToStringPrivacyTest` 3, `VaultVerifyTest` 25, `DownloadJobTest` 25, `ImporterTest` 13: 0 failed, 0 skipped | 0 |
| `:shared:jvmTest --rerun --tests '*TranscribeDialogUiTest' --tests '*TimeMapPropertyTest'` | 0 |
| `:shared:compileAndroidMain :desktopApp:jvmTest` with `OpusTocParityTest` 2, `OpusPlayerTest` 11, `VaultPlaybackTest` 1, `SpendLedgerTest` 13, `BillingProbeTest` 12 | 0 |
| no-delete, schema-freeze, licence-header, app-name, privacy scans; `tools/privacy-files.sh` | 0 |
| `git diff --exit-code 6b633a2 -- shared/schemas fixtures` (nothing under `fixtures/`, `1.json` as it was) | 0 |

- `CORE_MS` is 3,300,000, the value of `PROOF core_ms`. `MultiPartTest`, `ChunkPlanTest`, `TimeMapPropertyTest` and `OggRebuildTest` were also run once with 1,800,000, unchanged, and passed; the value was then put back.
- `randomSpanLists`: 7,339 of 10,000 lists had a gap between CORE spans in the last run; the seed is new each time.
- Only CI runs: `MalformedOpusTest` (it uses the changed reader and starts a player, so it is not started on the operator's Mac), `ConfirmDialogFocusTest`, `MacChromeTest`, `DesktopPlatformTest`, `KeychainSecretStoreTest`, `HostApiTest`, `AudioCheckCliTest`, `DesktopPlayerPlaybackTest`, the Android suite, and the whole of the suites named above.

## Older test changed by set-up, not by expectation

| File | What changed | Assertions |
|---|---|---|
| `TranscribeTracerTest`, case `nothingLeavesWithoutKeyAudioOrLeave`, second world | One input: `cbr.mp3` became an Opus file that cannot be read (`SyntheticOgg.unreadable(plaudShape)`), with the import it needs | None changed: still `FAILED` / `VERIFY_FAILED`, 0 rows and requests, the same message |
| `TranscribeResendTest`, the class `RunWorld` in it | `launch` takes a `gate`, open unless a test gives one | None changed |
| `FakeDeepgram` | An upload also remembers its content type and the SHA-256 of what arrived | None changed |

Why the tracer case: the plan (lines 174 and 179, D-03) sends an MP3 whole, and `otherFormatsGoWhole` tests that, so an MP3 is no longer audio that cannot be sent. It stopped this plan at a checkpoint; the orchestrator decided it (council log 2026-12-31T09:35Z).

## Red runs

- `ChunkPlanTest` and `TimeMapPropertyTest`: red only because they did not compile without the new functions.
- `MultiPartTest`: its first 12 cases were red, each on its own assertion. `SendDecision.Replanned` stood in the source for that and did nothing.
- `firstPageFoundBySearch` was red with 432,000 pages read; the limit is 145. `aSpanWithoutAnEndTakesTheRest` was red before its fix.
- Two planted faults, taken out again: without the rule that a page's granule limits its packets, `oddGranulesLoseNothing` lost three packets; with only one link followed, `duplicateFollowsTheReplan` was red.
- The test commits `7f1c31c` and `37c7298` compile only with the source commit after them.
- `check tdd-red-evidence`: MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML.

**Never seen red:**

- `noAudioPacketRefused`: the writer refused such spans before this plan.
- `hourFitsInMemory`: its only red run came from a wrong expected size that I had written, not from memory.
- `corePacketsExactlyOnce`, `packetsAcrossPages`, `continuedPackets`, `oddFrameSizes`, `rebuiltLengthMatchesPlan`: the old writer walked the file from its start and passed them. They guard the search.
- `opusThatCannotBeReadSendsNothing`.

## Deviations from Plan

- **Early start.** This plan was started while 03-08's SUMMARY still said `status: partial`, although it lists 03-08 in `depends_on`. It reads only the line `PROOF core_ms` of `evidence/raw/s4-speed.md`; S-4 was GO and merged at `6b633a2` before the start. Only S-2 (the cost of a broken request, read by 03-32 alone) was still open, waiting for a repaired log reader. Decided by the orchestrator (council log 2026-12-31T08:35Z) and accepted by the coordinating session.
- **`ProviderRequestDao.kt`, not in the plan's list:** one SELECT, `replannedAs`. `decide` has to find the row that names a timeout, and C-05 keeps the ledger's statements in this file.
- **`Assembler.kt`, not in the plan's list:** it returns UNREADABLE for a run of several parts instead of throwing, and skips "the answer covers less than was sent" for a file of unknown length. The plan asks for both.
- **`FakeDeepgram.kt`, `TranscribeResendTest.kt`, `TranscribeTracerTest.kt`, not in the plan's list:** see the table above.
- **`Ledger.replanAndOpen` takes the request id as its first argument.** C-05's parameter list for it does not name one. The contract text is unchanged; this is for the review round. The id comes from outside as in `Ledger.open`, because the upload carries it as its tag. What C-05 asks of the function holds: the chunk row and the new row are one transaction (`killInsideReplan`), the row goes in through `ProviderRequestDao.open` alone (`ProviderRequestOpenTest`), it names the 504 row, and it carries the run's `recordingId` (`timeoutReplansOnce`).
- **`partsTotal` corrected by one ms:** a last core of exactly five minutes after another part now stands alone, as C-04's "under" says. It was joined before. All counts that C-04 and `SttPriceTest` name are the same.
- **Vorbis goes up whole too.** The plan names MP3, M4A and WAV as fixtures; its rule is "not Ogg/Opus".
- **A failed write of a part's row is tried again.** Before, it ended the run as `VERIFY_FAILED`, as if the audio were damaged.
- **Cases more than the plan names:** `aFinishedPartRestartsTheAttempts`, `opusThatCannotBeReadSendsNothing`, `oddGranulesLoseNothing`, `aSpanWithoutAnEndTakesTheRest`.

## What later plans must know

- **03-13:** `Assembler` returns UNREADABLE for a run of several parts until the parts are joined there, so such a run ends as `Failed(API_CHANGED)`. The answers stay stored and are not paid twice: a Retry then needs no request. No case of `MultiPartTest` says how such a run ends.
- **03-13:** a part can be shorter than the overlap after it (two timeouts of a five-minute part), so an overlap can reach back past the part before.
- **03-15:** `planNext` takes the samples already; the job passes none. Each sample must be whole packets long (a multiple of 120 ms fits every packet size; `SAMPLE_MS` is one), or the time map drifts by up to a packet for each.
- **03-18:** a file that is not Opus has no limit on its length yet. An unknown length is planned, and estimated, as 90 minutes.
- **03-20:** `job.progressTotal` counts all parts, planned or not, and grows by one when a part is planned again, so a percentage can go down.

## Not verified

- Nothing was sent to Deepgram, no key was read, and nothing ran on the phone; the Android sources were compiled.
- That Deepgram answers a half part in time after a 504 is an assumption of D-07. No real 504 was seen.
- The pass of the job over a real recording of many hours was not timed. Its first use reads the whole file once.
- The one-hour rebuild ran with a 64 MB heap on the Mac, not on Android.

## Self-Check: PASSED

The four created files and the thirteen changed ones exist, and the eleven commits are on the branch.
