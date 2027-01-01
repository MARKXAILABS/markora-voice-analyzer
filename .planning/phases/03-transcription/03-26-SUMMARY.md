---
phase: 03-transcription
plan: 26
subsystem: audio, transcript
status: complete
tags: [ogg, opus, rfc7845, payload-key, deepgram, line-rule, packed-words]
requires:
  - phase: 03-transcription
    provides: "03-01: schema v2 with transcript_chunk.spans, payloadKey and transcript_segment.words"
provides:
  - "OggOpusWriter(reader).rebuild(spans): ByteArray, a single-stream Ogg/Opus file with the recording's own packets"
  - "OggOpusReader.inputRate and outputGain; it takes the first stream that starts with OpusHead"
  - "Span, SpanRole, spansJson"
  - "payloadKey(audioSha256, spans, params), pinned by two vectors"
  - "SttParams.DEFAULT_QUERY (C2) and SttParams.query(language)"
  - "Word, Utterance, Line, MAX_LINE_WORDS, linesOf"
  - "WordBorder and PackedWords.encode / decode, the only codec of the words column"
affects: [03-02, 03-05, 03-11, 03-14, 03-17, 03-18, 03-28, 03-35]
estimate:
  tokens: 90000
actuals:
  tokens: 10700
  tasks: 2
  commits: 4
plan_head_before: 686ce6f93ddfb4e991b00e079b555053cc7e5d15
tech-stack:
  added: []
  patterns:
    - "One write function with a nullable buffer: the first pass counts, the second fills a buffer of that exact size"
    - "A Line holds its text and the borders of its words, so it can be rebuilt from one database row"
key-files:
  created:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusWriter.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/PayloadKey.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/Spans.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/SttParams.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/LineRule.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/PackedWords.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/PayloadKeyTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/LineRuleTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt
key-decisions:
  - "Source time zero is startGranule + preSkip; a packet that straddles zero starts at 0, one wholly inside the pre-skip is left out"
  - "A packet's source time follows the page granules, not a plain count, so a cut and the player agree after lost audio"
  - "A packet over 65,024 bytes is refused, not split: a valid Opus packet ends near 61,300 bytes"
  - "A tag inside params is ignored by payloadKey, so a caller's mistake cannot pay twice"
  - "A word without a speaker label is a speaker of its own; it is never given to a neighbour"
  - "A word without text is left out of the line; the stored raw answer keeps it"
patterns-established:
  - "Red runs use wrong stubs that are never committed, so every case fails on its own assertion"
requirements-completed: [STT-01, STT-02]
coverage:
  - id: D1
    description: "A recording is rebuilt as a single-stream Ogg whose packets are byte-identical to the source, with a known length and no temporary file"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt#wholeFilePacketsIdentical"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt#headerPages"
        status: pass
    human_judgment: false
  - id: D2
    description: "The same audio and span give the same bytes and the same payload key; both contract vectors match"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/audio/OggRebuildTest.kt#twoRunsSameBytes"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/PayloadKeyTest.kt#pinnedVectors"
        status: pass
    human_judgment: false
  - id: D3
    description: "The default query equals the C2 string of G2-stt.md line 1; one language sends no hints"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/PayloadKeyTest.kt#defaultQueryIsC2"
        status: pass
    human_judgment: false
  - id: D4
    description: "Words become lines by speaker, then by length; every stored word border cuts the same word back out"
    requirement: "STT-02"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/LineRuleTest.kt#mixedSpeakersSplit"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/LineRuleTest.kt#packedWordsRoundTrip"
        status: pass
    human_judgment: false
  - id: D5
    description: "CI green on a pull request head that contains this plan"
    verification:
      - kind: other
        ref: "gh run watch on the pushed head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push, pull request and CI wait belong to the orchestrator and had not happened when this was written"
duration: 16 min
completed: 2026-12-29
---

# Phase 3 Plan 26: What is sent, and how words become lines Summary

**A packet-copying Ogg/Opus writer, a payload key that matches both contract vectors, the pinned C2 query, and the line rule with its packed word borders.**

Both tasks are done. The CI verdict is **still open** and is the orchestrator's.

| Commit | What |
|---|---|
| `9458223` | test: a rebuilt Ogg file holds the recording's own packets |
| `864f349` | feat: `OggOpusWriter`, the reader changes, `Spans.kt` |
| `1beb6ae` | test: payload key, query, line rule, packed words |
| `f16b591` | feat: `PayloadKey`, `SttParams`, `LineRule`, `PackedWords` |

Started 2026-12-29T18:24Z, 16 minutes, 10 files, no money spent, no request made.

## Gates

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>` (03-26-PLAN.md line 97), taken verbatim out of the plan file and run from ROOT | 0 | `OggRebuildTest`, `OggDemuxTest`; `no-delete: ok` |
| Task 2 `<automated>` (line 126), taken the same way | 0 | `PayloadKeyTest`, `LineRuleTest`; `LICENCE-HEADER-SCAN: clean` |
| "Also green", hidden: `scripts/gw :shared:jvmTest` with seven `--tests` filters | 0 | `OggDemuxTest` 3, `VaultVerifyTest` 25, `VaultCrashTest` 11, `OggRebuildTest` 8, `PayloadKeyTest` 3, `LineRuleTest` 9, and `DownloadJobTest` 25 (extra) |
| Extra: `:shared:compileAndroidMain`, desktop `OpusPlayerTest` 11 and `OpusTocParityTest` 2 | 0 | the reader's other users |
| `no-delete-scan`, `licence-header-scan`, `app-name-scan` | 0 | clean |

No case was skipped or failed.

## The red runs

| Run | Command | Exit | Result |
|---|---|---|---|
| Task 1 | `scripts/gw :shared:jvmTest --tests '*OggRebuildTest'` | 1 | 8 of 8 failed, each with an `AssertionError` |
| Task 2 | `scripts/gw :shared:jvmTest --tests '*PayloadKeyTest' --tests '*LineRuleTest'` | 1 | 12 of 12 failed on an assertion |

- Each test was written first. It ran against stubs that gave wrong values, because without the types it could only have failed to compile. The stubs were never committed. `Spans.kt` was already right in the first red run.
- `groupedOggUsesFirstOpusStream` failed in the old reader itself, which refused the file, before the writer was reached.
- Each `test(…)` commit does not compile by itself; the source follows in the next commit.
- `gsd check tdd-red-evidence` reads only the TAP output of Node tests, so it was not used. The proof is the JUnit result above.

## Acceptance

| Criterion | Status |
|---|---|
| Every page of the rebuilt file passes the reader's own checksum test | Met: `scanPages(...).intact` in `wholeFilePacketsIdentical` |
| No existing case of `OggDemuxTest` changed | Met: the file is untouched |
| The two pinned payload keys are literal in the test | Met; both came out right on the first run of the source |
| No file of `transcript/` imports a Room type or a clock | Met: searched, no hit |
| CI green on the head | **NOT YET MET (orchestrator step)** |

**Checked with a second tool:** ffmpeg saw the same size and MD5 for every packet of `plaud-shape.ogg` (101) and `opus.ogg` (251) before and after the rebuild. It decoded both files without a warning, and ffprobe gave 2.02 s and 5.02 s.

## The earlier executor's findings

| Finding | What was done |
|---|---|
| The reader took the first page's serial | It takes the first stream that starts with OpusHead |
| -1 stood for "no serial" | "None" is now null; the test uses serial 0xFFFFFFFF |
| Output gain could be lost | Exposed and copied; tested with a negative gain |
| `opus.ogg` could lose its first packet | A packet that straddles zero counts as starting at 0; all 251 packets are kept |
| Packets above 255 lacing values | Refused with an `IOException` |
| Long lines | Cut after the last sentence end within 60 words, else at 60 |
| `defaultQueryIsC2` reads an undeclared file | True, see the next section |

## Not verified, and what later plans must know

- **CI has not judged this code.** The whole `./gradlew check` was not run here. `MalformedOpusTest` uses the reader and starts a player, so only CI runs it.
- **Deepgram has not seen a rebuilt file.** That is spike S-5 (03-05).
- **`defaultQueryIsC2` can reuse an old pass** when only `G2-stt.md` changes, because Gradle does not know the test reads it. Declaring it needs a change in `shared/build.gradle.kts`, which is outside this plan.
- **03-28, span end:** the vault's `durationMs` is rounded down. If the last packet starts less than 1 ms before the end, a span that ends at that value leaves it out. Round the length up.
- **03-28, errors:** `rebuild` and the reader throw `IOException` for audio they cannot use. That will not get better with a retry.
- **03-11:** the writer already takes several spans in order and already refuses spans without audio, so `noAudioPacketRefused` will not be seen red. It still reads the file from the start for each span; the binary search is 03-11's. The page granule rule here is the one such a search needs.
- **Length:** the rebuilt file does not trim its last packet, so it can be up to one packet longer than the source.
- **Mac player:** a file whose non-audio stream comes first can now be sent, but `PcmDecoder` still looks only at the first page to choose a decoder. No such Plaud file is known.
- STT-01 and STT-02 are copied into `requirements-completed` as the template asks. Later plans also declare them, so they are not finished.

## Deviations from Plan

- **Five cases more than planned:** `touchingSpansShareNoPacketAndLoseNone`, `timesFollowThePagesGranules`, `aPacketTooLargeForOnePageIsRefused`, `packedWordsRefuseWhatDoesNotFit`, `noTypePrintsItsText`.
- **One type more than planned:** `WordBorder`, the four numbers of a packed word.
- **[Rule 1 - Bug] The reader refused legal grouped files** and misread serial 0xFFFFFFFF. Fixed in `864f349`, inside a file of this plan.

**Total deviations:** 3 small ones, none in schema, contract or dependencies.

## Issues Encountered

None.

## Known Stubs

None.

## Next Phase Readiness

03-28 can use `OggOpusWriter(reader).rebuild(spans)`, `payloadKey(sha, spans, params)`, `SttParams.query(language)`, `linesOf(utterances)` and `PackedWords.encode(line.words)`.

## Self-Check: PASSED

The nine created files exist, the four commits are in `git log`, and all gates ran on the committed tree or on the same files just before the commit.
