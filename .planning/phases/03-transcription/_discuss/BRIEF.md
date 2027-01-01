# Phase 3 (Transcription) — architect brief, shared by the whole fleet

Every architect reads this file in full before anything else. The `D-NN` numbers are fixed: the operator has already
answered two of them by number. Use them unchanged everywhere.

## POSTURE

A personal tool for one user on two devices (Samsung Galaxy Z Fold8 Ultra, Android; MacBook Pro M5 Pro, macOS on the
JVM). No server and no MarkX backend: nothing can receive a webhook. Audio and transcripts stay on the user's devices
and go only to Deepgram, under the user's own key, at the user's own cost. User data is never deleted (a four-layer
no-delete gate runs in CI). Stack locks: Kotlin 2.4.21 Multiplatform, Compose Multiplatform 1.13, Room 3.0.3 on the
bundled SQLite 2.7.1 (schema v1 is frozen, so new tables arrive as a migration to v2), Ktor 3.6.2 with the OkHttp
engine. The MVP ends with Phase 5; a public launch is a later follow-up, so prefer what stays correct for it, but do
not build for it.

## READ FIRST (paths from the repository root; read narrowly, by grep and line range)

- .planning/ROADMAP.md — the section "### Phase 3: Transcription" (goal, 5 success
  criteria), and the headings of Phases 4 to 8 so you know what is later
- .planning/REQUIREMENTS.md — lines 19-28 (STT-01, 02, 04, 06, 07, 11, 12, 13) and 83-85
  (UI-01, UI-03)
- .planning/PROJECT.md
- CLAUDE.md — "Technology Stack", section 2 (speech-to-text) and section 4 (storage)
- .planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md — decisions from line 43
- .planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.md — lines 1 and 590-600,
  then what you need
- .planning/phases/02-vault-and-import/02-CONTEXT.md — decisions from line 29
- .planning/phases/02-vault-and-import/02-CONTRACTS.md
- .planning/phases/02-vault-and-import/02-UI-SPEC.md (screens lens and spine)
- Source each decision turns on, under :
  - shared/schemas/com.markxailabs.markora.db.VaultDatabase/1.json, shared/src/commonMain/kotlin/com/markxailabs/markora/db/ (Entities.kt, JobDao.kt, RecordingDao.kt, VaultDatabase.kt)
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt and vault/DownloadJob.kt (the existing durable job)
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt, settings/KeyTestClient.kt, shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/player/Player.kt, desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/, androidApp/src/main/kotlin/com/markxailabs/markora/player/
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/ (OggDemux.kt, OggOpusReader.kt)
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/ (detail/RecordingDetail.kt, VaultStateBadge.kt, player/PlayerBar.kt, library/)
  - androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt
  - scripts/no-delete-scan.sh, scripts/schema-freeze-check.sh, .github/workflows/ci.yml

## LOCKED (do not relitigate; say so if one of them blocks a good answer)

- Provider and settings: Deepgram Nova-3, pre-recorded API, default request C2, script policy P1 codemix — source:
  evidence/G2-stt.md:1 and :598-599; 01-CONTEXT.md D-11 (:94), D-12 (:97, store Deepgram output verbatim).
- Phase 1's verdict rests on public datasets, not the operator's recordings (validity limit) — 01-CONTEXT.md D-07
  (:79). Success criterion 1 of Phase 3 asks for a re-score on at least 2 real recordings.
- Secrets and spend: 01-CONTEXT.md D-04 (:60), D-31 (:181), D-33 (:193). Keys are typed by the operator, never by an
  agent, and live only in Keystore / Keychain (02-CONTEXT.md D-26 :198, D-27 :202).
- One durable job per recording is the Phase 2 download pattern (02-CONTEXT.md D-07 :64). Recording ids are derived
  from the source, so both devices compute the same id (D-09 :84).
- No-delete, four layers (02-CONTEXT.md D-14 :119; 02-CONTRACTS.md C-03, C-04, C-16). Schema v1 is frozen (D-15 :130).
- Player scope so far: play/pause, seek bar, plus/minus 15 s, speed 0.75x to 2x, behind one Player interface
  (02-CONTEXT.md D-20 :171, D-21 :172, D-22 :178; 01-CONTEXT.md D-25 :160).
- Plaud's own transcripts and summaries are not fetched (02-CONTEXT.md D-08 :82).
- Background work, UX and test rules of Phase 2: 02-CONTEXT.md D-28 (:206), D-30 (:217), D-31 (:221).
- Privacy in logs and on screen: counts and category words only, never a title, id, e-mail or token
  (02-CONTRACTS.md C-08).

## VERIFIED FACTS (ground truth: measured today on main at b862e7d; re-verify anything you lean on)

1. Schema v1 has exactly seven tables: source_account, sync_state, folder, audio_blob, recording, drive_inbox_item,
   job. There is no transcript, segment, word or speaker table — read from the frozen 1.json.
2. Jobs: `JobDao.enqueue(kind: String, recordingId, nowMs)` (JobDao.kt:28) and `requeueIfNotSafe` (JobDao.kt:62);
   `class JobRunner` (JobRunner.kt:47) runs a `fun interface JobHandler` (JobRunner.kt:36). The kind is a string.
3. `enum class Provider` has DEEPGRAM and ANTHROPIC (ProviderKeys.kt:9-12).
4. HTTP: each audience has its own client and host allowlist (HttpClients.kt:65-71). `PROVIDER_TEST` allows
   api.deepgram.com and api.anthropic.com. No audience exists yet for transcription requests. Every client refuses
   the DELETE method (HttpClients.kt:63).
5. The Player interface (Player.kt:10-18) has state, load, play, pause, seekTo(ms), skipBy(deltaMs) and
   setSpeed(speed). SPEED_PRESETS is 0.75 to 2.0 (Player.kt:33) and SKIP_MS is 15 000 (Player.kt:35). It has no
   skip-silence member.
6. Phase 1's default request, verbatim from G2-stt.md:1:
   `diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true`.
   Script policy: P1 codemix, Hindi in Devanagari and English in Latin, as emitted (G2-stt.md:599).
7. Ogg tooling already in the shared JVM source set: audio/OggDemux.kt and audio/OggOpusReader.kt.
8. The no-delete scan (scripts/no-delete-scan.sh:1-25) covers every main source set. It bans the SQL word DELETE in
   any case, REPLACE INTO, INSERT OR REPLACE, `onConflict = REPLACE`, ALTER ... DROP COLUMN, truncating writers
   (writeText, writeBytes, outputStream and others) and any file move, except at allowlisted sites with an inline
   marker. A design that replaces transcript rows on re-transcription must fit this.
9. The two devices do not sync with each other until Phase 8 (ROADMAP). Both hold the same recordings.
10. Both devices show "No key" for Deepgram today. The library holds about 21 recordings (Phase 2 evidence,
    2026-12-23; not re-counted today).

NOT verified by me. These are research claims in the project CLAUDE.md dated 2026-12-01; check Deepgram's current
public documentation before you lean on one (a read-only `curl` of a public docs page is fine; no API call, no key):
- Deepgram's pre-recorded API accepts files up to 2 GB and stops processing after 10 minutes.
- Deepgram offers callbacks, which need a public URL this app does not have.
- Nova-3 multilingual costs $0.0052 per minute with diarization included.
- What container and codec Plaud's files arrive in (Phase 2 recorded a "FACT PLAUD" line for it; find it in
  .planning/phases/02-vault-and-import/evidence/ or its summaries before assuming Ogg/Opus).

## OPERATOR ANSWERS ALREADY GIVEN (2026-12-28)

- **D-10:** the 30-hour proof uses long audio downloaded from the internet (public domain or Creative Commons), not a
  new Plaud recording. The operator is told the source and the size before any download. Resolve how the proof is
  built and what it cannot prove, not whether to do it.
- **D-22:** the Notype-style quick voice note (https://github.com/nishant-Tiwari24/notype, MIT) is wanted, and it
  records from the microphone. The operator did not say where it goes. Resolve the placement; the session's lean is
  its own small phase right after Phase 3, reusing what Phase 3 builds. Port ideas, not Swift code, with MIT credit.
- Standing: build first, polish later. Do not ask the operator for more recordings.

## GRAY AREAS (verbatim; the numbering is fixed)

| Area | # | Question | Why it matters |
|---|---|---|---|
| Provider and jobs | D-01 | How a request survives an app kill, given Deepgram's 10-minute limit and that we have no server for callbacks | "Never pay twice" depends on it |
| Provider and jobs | D-02 | What marks a piece of audio as already paid for | Same |
| Provider and jobs | D-03 | Upload the original file as is, or convert first; Wi-Fi only or any network | Data use, speed |
| Provider and jobs | D-04 | Mac and Fold both hold the recording and don't sync yet: which one transcribes | Otherwise each recording is paid for twice |
| Provider and jobs | D-05 | Transcribe everything automatically, including the recordings already in the library, or confirm first | Cost control |
| Provider and jobs | D-06 | Retry rules and what the user sees on failure | Trust |
| Long recordings | D-07 | How to cut a long Opus file into about 1-hour pieces with overlap | 30-hour support |
| Long recordings | D-08 | Keeping "Speaker 2" the same person across pieces | Readable long transcripts |
| Long recordings | D-09 | Trimming long silences before upload, and mapping times back | Cuts the bill; adds risk |
| Long recordings | D-10 | Proving 30 hours without a real 30-hour recording | Scope, answered by the operator (above) |
| Data | D-11 | Shape of the new tables for transcripts, words and speakers | Speed on 30-hour transcripts |
| Data | D-12 | How edits and speaker names survive a re-transcription | Required by the roadmap |
| Data | D-13 | Whether to keep Deepgram's raw answer | Lets us rebuild without paying again |
| Data | D-14 | Language choice per recording and globally | Hindi/English accuracy |
| Screens | D-15 | Transcript view that stays smooth at 30 hours, highlights the current line, tap-to-seek | Core experience |
| Screens | D-16 | How editing and find-and-replace work | Core experience |
| Screens | D-17 | Speaker rename | Core experience |
| Screens | D-18 | Skip-silence and speed on both players | Roadmap item |
| Screens | D-19 | Showing "queued / transcribing / failed" beside the existing Safe badge | Clarity |
| Keys and privacy | D-20 | Deepgram key entry and test; nothing personal in logs | Privacy |
| Accuracy | D-21 | Re-checking accuracy on 2 of the operator's real recordings | Needs a corrected reference text |
| New | D-22 | Notype-style quick voice note: inside Phase 3 or its own small phase | Scope, answered in part by the operator (above) |
| New | D-23 | A "clean" view with filler words removed, next to the exact transcript | Currently planned for later |

## OUTPUT

For each `D-NN` in your slice (the spine: all 23):

- `**Selected:**` the decision, concrete enough to plan from (names, shapes, numbers).
- `**Rationale:**` why, with `file:line` for every claim about this codebase.
- `**Claude's discretion:**` what the planner may still choose.

Then: `T-NN` trust contracts (what a later plan must be able to prove, each with how it would be proven), canonical
references (the files and lines a planner must read), and open questions. Before you call anything an operator
decision, check whether a governing document already decided it (CLAUDE.md, ROADMAP.md, REQUIREMENTS.md, the two
CONTEXT.md files, 02-CONTRACTS.md); name the document if it did.

Write the FULL resolution to the scratch path given in your prompt. Return only a compact summary: one line per
`D-NN` with the selection, then the three calls you are least sure of, then open questions. Do NOT write CONTEXT.md.

## STYLE

Opinionated and concrete. Cite `file:line`. Never state a line number or a behaviour you did not read. Where you
differ from what you expect another architect to say, be decisive; do not soften toward a consensus. Simplest design
that meets the success criteria: no abstraction with one implementation, no scaffolding for later phases.

## RULES (binding)

- You may write exactly one file: your scratch path. Change nothing else. Do not commit, push or touch git state.
- You should not need to run tests. The operator is working on this Mac: never run a test that opens a window or
  plays audio, never use adb, never open the app's database under ~/Library, never read ~/Markora-private.
- No tool call expected to take more than about 4 minutes; no sleep or until-loop polling.
- The repository is public: no tokens, e-mail addresses, recording titles, file ids or folder names in your file or
  your summary.
