---
phase: 03-transcription
plan: 42
subsystem: transcript
status: complete
tags: [join, overlap, seam, deepgram, evidence]
requires:
  - phase: 03-transcription
    provides: "03-13: chooseSeam, joinParts, Assembler, transcript_chunk.stitch; 03-35: edits in the transaction that completes a run; 03-22: the stored 30-hour run and the proof-runner mode rebuild"
provides:
  - "alsoHeard: step 3 of the joining rule (C-09), and joinParts that shows its words at their place, with their speaker"
  - "Seam.alsoNext, Seam.alsoPrev, Also(before, from, until); MIN_ALONE_MS, FIT_MS, TWICE_MS; lettersOf"
  - "The keys alsoNext and alsoPrev of a seam in transcript_chunk.stitch, written only where there is an entry"
  - "tools/proof/rejoin.py: a run and the same run joined again, compared in numbers"
affects: [03-44, 03-24, 03-25]
estimate:
  tokens: 75000
actuals:
  tokens: 19500
  tasks: 3
  commits: 11
plan_head_before: ca309431a101ee63098a7f346c506d1d518d2df9
tech-stack:
  added: []
  patterns:
    - "Text may hold a word back and nothing else: lettersOf has one caller"
    - "Planted faults run in a copy of the tree under build/, without the build cache, never in the tree that is committed"
key-files:
  created:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/HeardByOneTest.kt
    - tools/proof/rejoin.py
    - tools/proof/test_rejoin.py
    - .planning/phases/03-transcription/evidence/raw/seam-rejoin.md
  modified:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/transcript/Join.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/Assembler.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AssemblyTest.kt
key-decisions:
  - "'Whose midpoint lies in the overlap' is read on the word's own time, as in the planning model; the stored runs are the same with the moved time"
  - "rejoin.py finds the seam of an added word in the stored answers, not in what stitch says"
requirements-completed: [STT-02, STT-11, STT-12]
coverage:
  - id: D1
    description: "Words that one part heard in a pause of the other are shown at their place, with their speaker"
    requirement: "STT-11"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/HeardByOneTest.kt#wordsInAPauseOfTheOtherAreShown"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/AssemblyTest.kt#wordsOfOnePartInAPause"
        status: pass
    human_judgment: false
  - id: D2
    description: "No word comes in twice, and no shown word goes"
    requirement: "STT-11"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/HeardByOneTest.kt#sameWordAtOtherTimesIsNotShownTwice"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcript/HeardByOneTest.kt#simulatedRetimedWords"
        status: pass
    human_judgment: false
  - id: D3
    description: "Every stored run of several parts joined again: 20 words more in the 30-hour run, none lost, none doubled"
    requirement: "STT-12"
    verification:
      - kind: other
        ref: ".planning/phases/03-transcription/evidence/raw/seam-rejoin.md"
        status: pass
    human_judgment: false
duration: 2 h 30 min
completed: 2027-01-01
---

# Phase 3 Plan 42: Words that one part heard alone Summary

**Where two parts overlap and the one that is shown heard nothing for a second or more, the words the other one heard there now stand in the transcript, once, at their place and with their speaker. The stored 30-hour run gains 20 such words at 3 of its 32 seams and loses none.**

## Commits

- `fba7ab9` test(03-42): twelve words in a pause of the other part are not shown, seen red
- `64e189e` test(03-42): every clause of step 3 as a case, 20 of 23 red
- `f019219` test(03-42): in the short overlap both parts hear the same words
- `c84c1f4` feat(03-42): words that one part heard alone stand in the pause of the other
- `a03e02a` test(03-42): a pause of one person is none while the other talks
- `2730344` test(03-42): the stored seam names the words of the other part, seen red
- `b9ca01d` feat(03-42): a stored seam says which words came from the other part
- `cc1c1c8` test(03-42): ten cases for the tool that compares a run with itself joined again, red without it
- `7ad591e` feat(03-42): a run and the same run joined again, compared in numbers
- `7f339f3` test(03-42): a word of a sample is no partner, and an error says its name alone
- `dfd720e` docs(03-42): every stored run joined again, in numbers

## Gates

| Gate | Exit |
|---|---|
| Task 1 `<automated>` (`HeardByOneTest` 24 cases, `SeamTest`, `MatchSpeakersTest`) | 0 |
| Task 2 `<automated>` (`AssemblyTest`, `RerunEditsTest`, two scans) | 0 |
| Task 3 `<automated>` (ten cases of `test_rejoin.py`, the evidence block against the model's numbers, privacy) | 0 |
| `ThirtyHourTest` 4, `MultiPartTest` 14, `TranscribeOutcomeTest` 17, `TranscribeResendTest` 14, `TranscribeTracerTest` 13, each in its own call | 0 |
| `RunReportTest` 8, `ProofReportTest` 23 (`:desktopApp`) | 0 |
| `:shared:compileAndroidMain`, `:desktopApp:compileKotlinJvm` | 0 |
| no-delete, schema-freeze, licence-header, app-name, `tools/privacy-files.sh` (0 hits) | 0 |
| `git diff --exit-code` against the base for `shared/schemas`, `fixtures`, `proof-30h.md`, `SeamTest`, `MatchSpeakersTest` | 0 |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: it reads TAP, and Gradle writes JUnit XML |

Left to CI: the whole suite, and the self-tests of `tools/proof` in the job `build` (it takes every `test_*.py`).

## Numbers

| | Model | Code |
|---|---|---|
| `long30`, 32 seams: added | 20 | 20 |
| its seams: later part / earlier part | 4: 0/1, 14: 1/0, 31: 18/0 | the same |
| `s3-overlap`, `s3-samples`, 3 seams each: added | 0, 0 | 0, 0 |
| lost, doubled, cut elsewhere | 0 | 0 in all three |
| `same_sound` (for the reader, no check) | 3, 0, 0 | 3, 0, 0 |

- The 18 words at seam 31 are the 12 in the pause that 03-22 found and the 6 that begin their sentence.
- Heap of `onePartInMemory`: 25 MB before, 25 MB after.
- SHA-256 of `vault.db` and `vault.db-wal` of the three stored runs: the same before and after. The spend ledger has the same digest too: US$0 spent, nothing sent, no key used.
- Simulated overlaps with pauses, one person: 44,078 words hidden by the cut before, 199 now. Two people: 77,132 and 1,861.

## Seen red

On the code of before, `wordsInAPauseOfTheOtherAreShown` said: "12 words that were heard in a pause of the earlier part are not shown". Against a stub, 20 of 23 cases were red; the other three went red when their clause was taken away.

Each clause taken away once, in a copy of the tree:

| Taken away or changed | Red |
|---|---|
| partner | `aPairIsOneWordHoweverSpelled`, `simulatedRetimedWords`, `theCutStands` |
| `FIT_MS` | `aWordStretchedOverAPauseStaysOut`, `aWordThatDoesNotFitStaysHidden`, `shiftCounts` |
| letters | `sameWordAtOtherTimesIsNotShownTwice`, `howFarTheLettersReach`, `lettersHoldBackOnlyTheSameWord`, `aWrongPartnerDoesNotFreeAWord` and five more |
| 2 s, taking 1 s | `howFarTheLettersReach`, `aWordThatBothReadingsHideComesBackOnce` |
| "partner has other letters" | `aWrongPartnerDoesNotFreeAWord`, `oneStrayWordHidesNothing`, `simulatedRetimedWords`, `theCutStands` |
| "what came in counts as shown" | `aWordThatBothReadingsHideComesBackOnce` |
| the second entry for a held word | `sameWordAtOtherTimesIsNotShownTwice`, `oneStrayWordHidesNothing`, `simulatedRetimedWords` |
| 1,000 ms, taking 999 | `pauseOf999IsNotFilled`, `bordersOfTheOverlap` |
| end, start of the overlap as limit of a stretch; words outside it | `bordersOfTheOverlap` for each |
| shift left out; shift the wrong way | `shiftCounts`; also `simulatedHoles` |
| third part, looking only back; only ahead | `aThirdPartOverTheSameTime` for each |
| marks; NFC | `lettersHoldBackOnlyTheSameWord` for each |
| speaker of its own part; own times; sample count in the indexes | `speakerComesFromItsOwnPart`; `wordsInAPauseOfTheOtherAreShown` and four more; `sampleWordsAreNeverAdded` |
| a line always ends, always goes on at a change | `aSentenceGoesOnIntoThePause` for each |
| pauses in the order of the list, not of time | nothing at first, so `aPauseOfOnePersonIsNoneWhileTheOtherTalks` was added; now that one |
| the side of `before` | nothing, as the contract says |
| midpoint in the overlap on the moved time | nothing: see the next section |

`rejoin.py`: 16 planted faults, each red in the end. Two were red nowhere at first (a word of a sample as partner, a printed error message), and `7f339f3` holds them now. `no_text_in_output` was not seen red by itself: the fault planted for it stops an earlier case first.

## One sentence of the contract can be read in two ways

Step 3 says that "every time of a word of O below is its time moved by the shift", and then asks for a word "whose midpoint lies in the overlap". The code asks that of the word's own time, so that the candidates are the words of the overlap that shift and pairs use. The planning model, from which the contract has its numbers, does the same. With the moved time a few words at the edge of an overlap would stay hidden.

Measured with the model on copies of the three stored runs: the same 20 words either way. In the simulations the stricter reading leaves 23 to 44 more words hidden per simulation, and no case goes red. No rule was changed. If the stricter reading is meant, it is one condition in `fitting`.

## Deviations from Plan

1. **Input of one of my cases corrected** (`f019219`). `bordersOfTheOverlap` gave the two parts different words, so no shift could be read from them. What it expects did not change.
2. **One case more than the plan names** (`a03e02a`), for the order of pauses when two people talk.
3. **The second test commit carries declarations in `Join.kt`**: constants, `Also`, and a stub of `alsoHeard` that returned the seam as it came, so that the cases compile.
4. **Gradle calls overlapped once.** Three batches of planted faults ran at the same time in the copy, and passed the 4 minutes. Their results were thrown away. The first runs after that still took stale classes from the build cache, so every fault was run again one at a time without it; the table is from those runs.
5. **One edit of `test_rejoin.py` was made with a small script** instead of the Edit tool, before its first commit.
6. **The row counts of the three stored runs were read once from the originals**, with `mode=ro`, not from a copy. `rebuild` opens them in the same way. The digests are equal.

## What later plans must know

- Runs that are complete are not joined again by the app. They keep their lines and the user's corrections (D-12). Only what is put together from now on has the added words.
- Nothing in the app reads `alsoNext` and `alsoPrev` back. They are there so that a question about a seam can be answered from rows.
- `evidence/raw/proof-30h.md` is untouched, and its verdict stands: the gap at seam 31 is one of 75 gaps over 2 s in that run.
- A word that the second answer both moved and spelled in another way can still stand there twice, and a word heard alone in a pause under 1 s stays hidden. Both have their numbers in #c-09-pure.
- The folders `long30-seam`, `s3-overlap-seam` and `s3-samples-seam` lie beside the stored runs and can be read again with `rejoin.py`.

## Not verified

- The whole suite, and Linux: CI on the pull request head.
- The phone: only `:shared:compileAndroidMain`.
- Whether the three `same_sound` words of `long30` are second readings of a shown word. Only listening to them would tell.

## Known Stubs

None.

## Self-Check: PASSED

All files of `key-files` are there, all eleven commits exist, and the digests of the stored runs were compared once more after this file was written.
