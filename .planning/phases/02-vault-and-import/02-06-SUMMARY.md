---
phase: 02-vault-and-import
plan: 06
subsystem: importer
tags: [kotlin, kmp, room3, magic-bytes, sniffer, import, dedupe, vault]

requires:
  - phase: 02-01
    provides: VaultStore (staging, commit, discardStaging), VaultDatabase + DAOs, Ids, AppLog, TestClock, fixtures/audio
  - phase: 02-04
    provides: VaultVerify one-pass read-back, no-delete triggers, no-delete source scan
provides:
  - "importer/AudioDecodeCheck (CM) + DecodeCheckResult (Playable(durationMs?) | Unplayable(reason)): the platform test-decode seam for 02-09 (Android) and 02-11 (Mac)"
  - "importer/AudioSniffer: format of record by magic bytes (ogg/mp3/m4a/wav), Sniffed.Unsupported(FLAC|ADTS|WAV_CODEC|OGG_CODEC), and AudioSniffer.STORED_EXTS, now the single stored-ext list (VaultStore uses it)"
  - "importer/Importer: import(sources) and adoptLegacyImports(dir); ImportSource(open, displayName, sizeBytes?), ImportOutcome (Imported | AlreadyInLibrary | Refused), ImportBatchResult, RefuseReason (7 values, each with its UI-SPEC copy line), sanitiseTitle"
  - "VaultVerify stores every sniffed format (closes WINDOWS #1, the 02-01 Ogg-only stub)"
  - "FakeDecodeCheck test double (rules by content sha256 or ext, records calls)"
affects: [02-09, 02-11, 02-14, 02-17, 02-07, 02-08]

actuals:
  tokens: 14033
  tasks: 3
  commits: 3

plan_head_before: d3dea788ed20e326f0b5fb42a28cb8a55b0b27df

tech-stack:
  added: []
  patterns:
    - "Copy-while-hashing into staging (CREATE_NEW), sniff the staged file, test-decode, VaultStore.commit, then one Room write transaction: the shape every entry point reuses"
    - "Deterministic import id Ids.fromNaturalKey(\"file:<sha>\") + insertIgnore: the primary key decides a race between two imports of the same bytes"
    - "Source read failure vs staging write failure are told apart: the first is GRANT_LOST, the second is the disk (TOO_LARGE, storage line)"
    - "ImportSource.toString() is redacted, so a display name cannot leak through a log or exception string"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/importer/AudioDecodeCheck.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/AudioSniffer.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/importer/Importer.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeDecodeCheck.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/importer/AudioSnifferTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/importer/ImporterTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultVerify.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultVerifyTest.kt

key-decisions:
  - "RefuseReason copy: NOT_AUDIO and UNSUPPORTED_FORMAT share the one UI-SPEC format line; TOO_LARGE uses 'Not enough storage to import this file.' (the only UI-SPEC line left), and a staging-write failure (disk full) maps to TOO_LARGE too. The 51st file of a batch therefore reads the storage line; 02-14 / the UI-SPEC owner may want a distinct batch-cap line"
  - "ImportSource gains an optional trailing sizeBytes (provider-reported size): over 2 GiB refuses without opening; the copy re-enforces the cap, so a lying size changes nothing. 02-17 adds origin after displayName; positional callers stay valid"
  - "VaultVerify keeps page-checking ANY Ogg (Plaud audio of any codec, C-04) and names every other format by AudioSniffer; the importer refuses Ogg of other codecs earlier (Sniffed.Unsupported(OGG_CODEC))"
  - "Duplicate holder (D-09): blob.firstRecordingId when that recording really holds the bytes, else the earliest recording that does (firstByAudio); otherwise the IMPORT recording is inserted"
  - "Re-importing the bytes of a lost blob calls markRestored, so UI-SPEC's 'Import the original file again' makes a Missing recording safe again"
  - "Opus files named .opus are stored as .ogg (C-11 over the older D-16 table that said opus)"

patterns-established:
  - "Every entry point builds ImportSource and calls Importer.import; no entry point copies, names or logs a file itself"

requirements-completed: [SYNC-04]

coverage:
  - id: D1
    description: "One shared import path: an imported file is copied (never moved), sniffed, test-decoded, committed under audio/<sha256>.<ext> and listed as an IMPORT recording in Unfiled, derived-safe"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/importer/ImporterTest.kt#importOneFile"
        status: pass
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/importer/ImporterTest.kt#copyNotMove"
        status: pass
    human_judgment: false
  - id: D2
    description: "Magic-byte sniffer: 9 positives with the right ext, 6 negatives refused (5 at sniff, truncated.mp3 at decode), name and MIME ignored"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/importer/AudioSnifferTest.kt (18 cases: 9 pos_, 5 neg_, trunc_sniffs_mp3, mimeAndNameIgnored, id3BeyondHeadReadFromFile, wavExtensible)"
        status: pass
    human_judgment: false
  - id: D3
    description: "Dedupe (D-09), refusals with reasons, hostile names, interruption (GRANT_LOST), concurrent identical imports, Phase-1 adoption (D-12), lost-blob restore"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/importer/ImporterTest.kt#alreadyInLibrary,refusals,hostileNames,interrupted,concurrentSameBytes,adoptLegacy,reimportRestoresLostBlob"
        status: pass
    human_judgment: false
  - id: D4
    description: "Vault stores mp3/m4a/wav by sniff (WINDOWS #1 closed); Ogg verification unchanged"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/vault/VaultVerifyTest.kt#nonOggStoredBySniff,emptyAndNonAudioFail (21 cases)"
        status: pass
    human_judgment: false
  - id: D5
    description: "Full gate on the phase PR head (GitHub Actions: secrets, build, desktop-macos)"
    verification:
      - kind: other
        ref: "ci.yml on draft PR #3"
        status: unknown
    human_judgment: true
    rationale: "Pending CI: the orchestrator pushes after this executor returns; local scripts/gw check :androidApp:assembleDebug passed (EXIT=0) but CI is the authoritative verdict"

duration: 8min
completed: 2026-12-05
status: complete
---

# Phase 02 Plan 06: The one importer (sniff, test-decode, vault, dedupe, safe titles) Summary

**A single `Importer` every entry point will call: copy-while-hashing into staging, magic-byte sniff (ogg/mp3/m4a/wav), platform test-decode seam, checksum-verified vault commit, one Room transaction with D-09 dedupe, seven refusal reasons with UI copy, hostile-name-safe titles and copy-not-move legacy adoption.**

## Performance

- **Duration:** 8 min (recorded start 2026-12-05T16:27:35Z, end 2026-12-05T16:35:22Z; context reading before the recorded start not counted)
- **Tasks:** 3/3
- **Files:** 6 created, 3 modified

## Accomplishments

- `AudioDecodeCheck` (commonMain) is the seam 02-09 (Android `MediaCodec`) and 02-11 (Mac AudioToolbox) implement; the path passed is the `.part` staging file, so `ext` is the only type hint.
- `AudioSniffer` decides the format of record from bytes only: Ogg page 0 (OpusHead / `\x01vorbis`), ID3 (synchsafe skip, then a valid Layer III frame header) or a frame at byte 0, `ftyp` with an audio brand, RIFF/RF64 WAVE with PCM, float or EXTENSIBLE-wrapped PCM. FLAC, ADTS, other WAV codecs and other Ogg codecs come back as `Sniffed.Unsupported`, so the importer can say UNSUPPORTED_FORMAT rather than NOT_AUDIO. An ID3 tag larger than the 64 KiB head (cover art) is resolved by one bounded 4-byte read at the tag end.
- `Importer.import`: per file, refuse past 50 or over 2 GiB, copy with SHA-256 into `staging/<v7>.part` (`CREATE_NEW`), EMPTY / NOT_AUDIO / UNSUPPORTED_FORMAT / DECODE_FAILED gates, `VaultStore.commit(Expectation(size, null, null, IMPORT, streamSha))`, then one write transaction (blob insertIgnore with `firstRecordingId`, `markRestored`, holder lookup, recording insertIgnore with id `file:<sha>`). The staging part is discarded in `finally` on every path. Logs carry only outcome, reason word, byte count, exception class and a 12-hex sha prefix.
- `adoptLegacyImports(dir)` copies Phase-1 `<dataDir>/import/` files (skipping `*.part` temps) and leaves the originals byte-identical; re-running reads AlreadyInLibrary.
- `VaultVerify` no longer refuses non-Ogg bytes: closes the 02-01 stub logged as WINDOWS #1 (marked fixed).

## Task Commits

1. **Task 1 (tracer): one imported file → sniff → test-decode → vault → Unfiled recording** - `1745c02` (feat)
2. **Task 2: magic-byte sniffer over the full fixture matrix** - `2e86745` (feat)
3. **Task 3: importer rules (refusals, dedupe, hostile names, interruption, concurrency, legacy adoption)** - `dd36618` (feat)

## Verification (re-run this session)

| Gate | Command | Result |
|---|---|---|
| Task 1 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*ImporterTest*'` + XML checks | TASK1-VERIFY-PASS; tracer re-verified end-to-end before expansion |
| Task 2 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*AudioSnifferTest*'` + count checks | TASK2-VERIFY-PASS, np=9 nn=5, 18/18 pass |
| Task 3 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*ImporterTest*' --tests '*AudioSnifferTest*'` + 8 case names | TASK3-VERIFY-PASS; ImporterTest 9/9, AudioSnifferTest 18/18 |
| Plan verification | `scripts/gw check :androidApp:assembleDebug` (includes full `:shared:jvmTest`, desktop tests, no-delete scan + self-test, licence, app-name scans, Android lint) | EXIT=0; shared jvmTest 145 tests 0 failures; desktopApp 50 tests 0 failures |
| Mutation check | log `src.displayName` in the success event | hostileNames went red (restored afterwards) |
| Scans | `scripts/no-delete-scan.sh`, `scripts/privacy-scan.sh`, `scripts/licence-header-scan.sh` | ok (9 allowed, 0 pending); hits=0; clean |
| CI | GitHub Actions on draft PR #3 | **pending CI** (orchestrator pushes) |

## Decisions Made

See `key-decisions` in the frontmatter. The two that touch other plans:
- **TOO_LARGE copy.** The UI-SPEC lists six refusal lines for seven reasons. NOT_AUDIO and UNSUPPORTED_FORMAT share the format line; TOO_LARGE takes "Not enough storage to import this file.", which also covers a staging write that fails because the disk is full. For the 51st file of a batch that line is not quite accurate. Flagged for 02-14 (the share-sheet batch UI) and the UI-SPEC owner.
- **`ImportSource.sizeBytes`.** This is an optional trailing parameter that the contract does not list. The plan's "fake source reporting size" case needs it, and it lets SAF / Drive refuse a huge file without opening it.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 3 - Blocking] VaultVerify refused every non-Ogg file**
- **Found during:** Task 1 (`importOneFile` imports `cbr.mp3`)
- **Issue:** `VaultVerify.verify` had a 02-01/02-04 `ponytail:` branch that rejected anything not starting `OggS` with UNSUPPORTED_FORMAT, so no mp3/m4a/wav import could ever commit. 02-04-SUMMARY says 02-06 replaces it, but the plan's `files_modified` does not list VaultVerify.kt.
- **Fix:** Any Ogg is still page-checked. Every other format is named by `AudioSniffer.sniff(path)`, and bytes that are neither fail UNSUPPORTED_FORMAT. `VaultStore.pathFor` now checks against `AudioSniffer.STORED_EXTS` (its private copy is removed).
- **Test contract update:** `VaultVerifyTest.emptyAndNonOggFail` asserted the interim stub (mp3 refused). The test now encodes the C-04/C-11 contract instead: it is renamed `emptyAndNonAudioFail` (text refused), and a new `nonOggStoredBySniff` case has mp3, m4a and wav stored with their ext, FLAC refused, and SIZE/HASH mismatches still failing. No gate references the old name. This puts the test in line with the contract. It does not loosen an assertion to let a bug through.
- **Files modified:** VaultVerify.kt, VaultStore.kt, VaultVerifyTest.kt
- **Commit:** `1745c02` (m4a/wav assertions in `2e86745`)

**2. [Rule 2 - Missing critical] Restoring a lost blob on re-import**
- **Found during:** Task 1 design
- **Issue:** UI-SPEC tells the user to "Import the original file again" for Missing and Damaged imports. Without `markRestored`, the re-import would only report AlreadyInLibrary and the recording would stay Missing for good.
- **Fix:** The transaction calls `markRestored(sha, now)`, the same call DownloadJob makes. The extra test `reimportRestoresLostBlob` covers it.
- **Commit:** `1745c02`, test in `dd36618`

**3. [Rule 1 - Bug, caught before commit] sanitiseTitle edge cases**
- **Found during:** Task 3 (hostileNames assertions)
- **Issue:** `" .mp3 "` kept its extension, because the trim ran after the extension strip. A tab inside a name was dropped as a control character, so the words either side ran together.
- **Fix:** Whitespace now collapses and trims before the extension strip, and tabs and newlines become spaces. Both bugs were in uncommitted Task 3 code, so they were fixed inside that task's commit.
- **Commit:** `dd36618`

**Total deviations:** 3 auto-fixed (1 blocking, 1 missing-critical, 1 bug). **Impact:** all three are needed for the plan's own truths (an mp3 import is impossible without #1). Scope grew by one vault file plus its test.

## Issues Encountered

None open.

## Known Stubs

None. `RefuseReason.OWN_APP_URI` is never produced inside `Importer`, by design: only the Android entry point can recognise its own provider's authority (D-17), and 02-14 refuses those URIs before it builds an `ImportSource`.

## Reconciliation Notes for Later Plans

- **02-05 copy of the ext list:** `desktopApp/.../player/DesktopPlayer.kt` `SUPPORTED_EXTS = setOf("ogg","mp3","m4a","wav","opus")` is a local copy. The single source is now `AudioSniffer.STORED_EXTS` (+ `"opus"` for the player). Left unchanged here, per the orchestrator note; 02-11 should replace it with `AudioSniffer.STORED_EXTS + "opus"`.
- **02-07:** replace `ImporterTest`'s private `SENTINEL_NAME` (same literal) with `privacy/Sentinels.kt`.
- **02-09 / 02-11:** `check(path, ext)` receives a `.part` path, so the decoder must open by the `ext` hint, not by the file name.
- **02-11 / 02-14:** the legacy `DropImport.kt` / `ImportCopier.kt` copiers can now route through `Importer.import`. Call `adoptLegacyImports(<dataDir>/import)` once at startup.

## User Setup Required

None.

## Next Phase Readiness

The importer is ready for its entry points: 02-11 (Mac drop / Cmd+O), 02-14 (Android share / SAF) and 02-17 (Drive, which adds `ImportOrigin`). The decode-check actuals land in 02-09 and 02-11.

## Self-Check: PASSED

- FOUND: all 6 created files and 3 modified files (checked with `test -f`)
- FOUND: commits 1745c02, 2e86745, dd36618 in `git log`
- Plan verification `scripts/gw :shared:jvmTest` is green (inside `check`, EXIT=0)
