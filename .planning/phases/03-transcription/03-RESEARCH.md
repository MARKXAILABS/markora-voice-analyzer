# Phase 3: Transcription - Research

**Researched:** 2026-12-29 (against 03-CONTEXT.md as amended by commit 6f68481)
**Domain:** Deepgram pre-recorded speech-to-text, crash-safe paid requests, Ogg/Opus rebuild, Room 3 migration, Compose transcript UI, Media3 and desktop audio
**Confidence:** HIGH for schema, money path and code anchors (run or read this session) · MEDIUM for Deepgram behaviour (docs only, no call made) · LOW for speaker matching with samples and Android skip-silence position (spike or device needed)

Path prefixes as in CONTEXT: `CM/`, `JC/`, `DM/`, `AM/`; also `JT/` = `shared/src/jvmTest/kotlin/com/markxailabs/markora/`.
"Scratch run" = compiled and executed this session in a throwaway copy of commit eb69be0, outside the repository. Nothing from it is in the repo; the planner's tasks must rebuild and re-prove it.

<user_constraints>
## User Constraints (from CONTEXT.md)

Copied verbatim from the amended 03-CONTEXT.md. Every line shown is unchanged, but some are left out for length: the *Divergence* history, the "Traps in today's code" tables (re-verified below under Common Pitfalls), and detail bullets of D-10, D-12, D-15 to D-19 and D-21 to D-23. **The planner must read those decisions in CONTEXT.md, which is the authority.** Copied before the later amendments of 2026-12-29 to D-02 and D-11 (the corrected trigger pair, `agreedAtMs`, `recordingId`): for those two read CONTEXT.md, not this copy.

### Operator answer of 2026-12-29, and what still awaits the operator

**The answer.** The coordinating session put P-1 to P-4 to the operator, including the line "may cost about US$0.31 again". The operator replied, verbatim: "there is any budget limit we have 200$ free credit of deepgram and claude so use as much you want". That is all the operator wrote. The reading that follows is the coordinating session's, passed to the planning session on 2026-12-29, and is recorded as that and no more: money is not a limit. It settles P-1 and P-2 and lifts the proof budget in D-10. P-3 and P-4 are not about money and were not answered.

**Still awaiting the operator (plan on the working assumption; do not treat it as approved):** P-3 and P-4.

| # | Point | Working assumption for planning | Decision |
|---|---|---|---|
| P-1 | ROADMAP criterion 2 ("same provider job, no second submission and no second charge") cannot be met word for word by direct requests | **Answered 2026-12-29.** Criterion 2 is reworded in ROADMAP.md: finished parts are never sent or charged again; only the one part whose answer was lost is sent again, automatically and within a stored bound, and it may be charged once more (about US$0.31). The tap before that re-send was a money guard only and is gone | D-01, D-06 |
| P-2 | STT-13 silence trimming is marked "operator to review", and one architect advises dropping it | **Answered 2026-12-29.** Deferred out of Phase 3: its only stated purpose is to cut the bill (REQUIREMENTS.md), and cost is waived. Only the time map ships, so trimming can be added later without touching old transcripts | D-09 |
| P-3 | The quick voice note needs a roadmap entry | Its own small phase after Phase 3; Phase 3 builds nothing for it | D-22 |
| P-4 | Files that are not Opus and run over 90 minutes | Refused before any spend, with a plain message. Plaud MP3s are the exception: see D-03 | D-03 |

Criterion 2 is verified against its reworded text in ROADMAP.md. "Sent" there means a complete upload: a part whose upload never finished was never sent, and starts again under the ordinary retry rules. The source of the acceptance is the operator's sentence above, as read by the coordinating session and reported to the operator on 2026-12-29. If the operator corrects that reading, D-01 and D-06 go back to "ask first" and nothing else moves.

### Locked Decisions

#### A. Provider and jobs

- **D-01 — Surviving an app kill: direct requests with a write-ahead ledger.** *Amended 2026-12-29 after the operator's answer (P-1): a lost answer is re-sent automatically, inside the D-06 bound.* — **Reversibility:** costly — the ledger states are data in schema v2.
  - **The provider's limit [read]:** "Deepgram does not store transcripts, so the API response is the only opportunity to retrieve the transcript" (docs/pre-recorded-audio). The lookup by request id returns status, duration, features and `usd`, with no transcript field (reference/manage/requests/get). No idempotency key is documented.
  - **States of one submission** (`provider_request`, D-11):

    | State | Committed when | Found after a restart |
    |---|---|---|
    | `UPLOADING` | before the first byte leaves | the upload never finished: mark `FAILED`, send again freely |
    | `SENT` | **before the last block (64 KB) of the body is released** | the answer is gone: mark `LOST`, then re-send inside the D-06 bound |
    | `DONE` | in the one UPDATE that also stores the raw answer, **before any parsing** | paid and held: never sent again |
    | `FAILED` | an HTTP error status, or the connection broke before `SENT` | D-06 rules |
    | `LOST` | the connection broke or the app died after `SENT` | re-sent automatically once (D-06); a part lost again waits for the user's tap |

    `LOST → DONE` is allowed: a Mac that slept past its 5-minute lease (JobRunner.kt:135 [read]) may still receive the reply.
  - One chunk is in flight per recording. The most one loss can waste is one chunk, about US$0.31.
  - **A separate lane.** `due`, `nextWakeAt`, `runNow` take a set of kinds. `AppGraph` gets a second `JobRunner` instance for `TRANSCRIBE` with its own mutex and timer, at most 2 recordings in parallel. Its timer never starts a Plaud sync, and it does not depend on the Plaud account. This amends 02-CONTEXT D-30 ("one runner") to one runner per lane over the same table. Android's worker waits for both lanes.
  - **Android background:** the worker stops waiting at 9 minutes (WakeWorker.kt:70 [read]). In a background wake no new chunk starts with under 6 minutes left. No foreground service in this phase (02-CONTEXT D-30).
- **D-02 — What marks audio as already paid for.** — **Reversibility:** costly — changing the key makes paid audio look unpaid.
  - `payloadKey` = SHA-256 of `v1|<audioSha256>|<spans JSON>|deepgram|<params>`. It names the audio and the settings, not the uploaded bytes, so repackaging never causes a second payment. `params` is the canonical query string (sorted). `tag` and `extra` stay out. A pinned test vector freezes the encoding.
  - **Paid = a `provider_request` row in `DONE` with its answer.** Before each send, look up `DONE` by `payloadKey` and use it. Duplicates (`duplicateOfId`) share the audio hash, so they share the payment.
  - **The database refuses a double submission:** a `no_double_submit` trigger (SQL in D-data.md, D-02) aborts an insert when this device already has an `UPLOADING`, `SENT` or `DONE` row for the key, or a `LOST` one that the new row does not name in `resubmitOfId`.
  - Asking again with the same audio and settings returns the existing transcript, free, and the dialog says so.
- **D-03 — What is uploaded, and on which network.** ⏳ *The length limit awaits the operator (P-4).*
  - **Ogg/Opus:** always a rebuilt single-stream Ogg (D-07). Packets are copied, never re-encoded. This drops Plaud's second, non-audio stream, which Android's Ogg readers already failed on (OggDemux.kt KDoc [read]). `Content-Type: audio/ogg`.
  - **Other formats:** the vault file as is, up to **90 minutes** and 2 GB. Longer: "This file is too long to transcribe in this format", before any spend.
  - **Plaud files are not all Opus:** 3 of 20 on the Mac are MP3 (evidence/raw/sc2-import.md:15-16 [read]). The first plan counts Plaud MP3s by length (count and longest only). If any is, or can be, over 90 minutes, splitting MP3 on frame boundaries is **in** this phase, because STT-11 covers every Plaud recording.
  - Any network, no Wi-Fi switch: 15.36 MB per hour (G1-ingest.md:80 [read]), and downloads already run on any network. The upload is streamed with a known length; no upload file stays on disk.
- **D-04 — Which device transcribes: the Mac, by default.**
  - One per-device switch, "Transcribe new recordings on this device" (`LocalPrefs`, new keys, not synced). **Mac on, Fold off.** It governs `PLAUD` and `DRIVE` recordings, which both devices can hold under the same id (02-CONTRACTS C-11). A manual `IMPORT` exists on one device only and is transcribed there whenever that device has a key.
  - With the switch off, the detail reads "Not transcribed here" with a **Transcribe** button, the cost, and "Your Mac may already have done this; this is a separate charge".
  - Until Phase 5 or 8 carries answers across, the Fold shows a transcript only for what it transcribed itself. That is a real daily-use loss, and one switch removes it at double the cost.
- **D-05 — Automatic for new recordings, one question for old ones.**
  - **New** = `recording.discoveredAtMs` later than the moment this device's switch was on and a key first saved. Queued as soon as the audio is safe. Duplicates never.
  - **Older recordings:** one banner with real numbers ("21 recordings aren't transcribed. About 14 hours, about US$4.40"), actions "Transcribe all…" (confirmation with count, hours, cost) and "Not now". Each keeps its own Transcribe button. Only a device whose switch is on shows the banner.
  - **Flood guard:** automatic queueing stops at **36 hours of audio in any rolling 24 hours** (about US$11.23); the rest goes to the banner.
  - Estimate: length × US$0.0052 per minute for `multi`, US$0.0043 for one language, always "about" (Deepgram pricing, pre-recorded, pay as you go [read]). One constant each. The meter is Phase 4.
- **D-06 — Retries, and what the user sees.** The class depends on whether money may have been spent.

  | Event | Outcome | User sees |
  |---|---|---|
  | No network, or a break before `SENT` | retry with the existing backoff | "Transcript queued", reason and next time in the detail, "Try now" |
  | 429 | `RateLimited`, pauses the kind | same |
  | 408, 422, 500, 502, 503 | retry with backoff | same |
  | Break or kill after `SENT` (the answer is lost) | the part is sent again automatically, **once**; the new row names the lost one in `resubmitOfId` | "Transcript queued" or "Transcribing"; the detail says the part is being sent again |
  | 504 | the part is re-planned with a shorter core (D-07) and sent automatically, once, under the same bound | same |
  | The same part is lost or times out again after its automatic re-send | `Blocked(MAYBE_CHARGED)`; nothing more is sent without a tap | "We can't tell whether Deepgram charged for this. Trying again may cost about US$0.31." + "Try again anyway" |
  | No key, 401, 403 | hold; ends when a key is saved or tested | "Transcript on hold", one banner → Settings |
  | 402 | hold; re-check on app open and "Try now" | one banner: "Your Deepgram credit is used up" |
  | 400, 413, 415 | `Failed` at once | "Deepgram couldn't read this audio" + "Retry transcription" |
  | 200 that does not parse, or covers less audio than was sent | stored as `DONE` first, then `Failed(API_CHANGED)`, never sent again | "Needs an app update. Your paid result is kept." |

  - New `JobErrorKind` values (stored by name, no migration): `MAYBE_CHARGED`, `NO_CREDIT`, `REJECTED_AUDIO`.
  - **Attempts restart at 0 whenever a chunk becomes `DONE`.** Retry keeps finished parts: "28 of 33 parts are done and kept."
  - **The automatic re-send is bounded per part, and the bound is stored (amended 2026-12-29).** `MAX_AUTO_RESEND = 1`. A lost or timed-out submission may be followed by an automatic one only when its own `resubmitOfId` is null, that is, when it was not itself a re-send. The check reads `provider_request` rows on every start. It never uses memory or `job.attempt`, so a restart, a retry of another part, or "attempts restart at 0" cannot reset it, and a runaway loop is impossible. A tap on "Try again anyway" allows one more send and no further automatic one. Without a tap, the most one part can add is one extra charge, about US$0.31. The number is 1 because ROADMAP criterion 2 says "charged once more" and the spine architect's reviewed design was one automatic re-send; raising it means rewording the criterion.
  - A 504 re-plans that part with a shorter core before it is sent again (D-07 allows it, since the part has no paid answer). The first time is automatic; after that it follows the user's retry.
  - One shared cause gives one banner, never a list of failed rows. Provider error bodies are never shown or logged (02-CONTEXT D-28). No copy may say "you were not charged": Deepgram's docs do not say.

#### B. Long recordings

- **D-07 — Cutting: 55-minute cores, 2 minutes of overlap, one part at a time.**
  - A chunk is an ordered list of **spans** `{role: SAMPLE|OVERLAP|CORE, srcStartMs, srcEndMs}`. The same list builds the upload, maps times back and names the payload (D-02). It is saved before the chunk is sent.
  - Up to 60 minutes: one chunk, one span. Longer: cores of 55 minutes, each later one preceded by 2 minutes of overlap and at most 3 minutes of voice samples (D-08), so no upload passes 60 minutes. A last core under 5 minutes joins the one before. 30 hours = 33 chunks and at most 160 extra minutes.
  - Parts run in order, because samples come from earlier answers. Each core starts where the previous one ended, so a part with no paid answer can be re-planned shorter. `progressDone` / `progressTotal` count parts.
  - Cuts fall on Opus packet boundaries. A small Ogg page writer goes beside the reader and reuses `crc` and `opusPacketSamples` (OggOpusReader.kt:222, :250 [read]).
  - **Joining:** in the middle minute of the overlap, find the longest stretch where neither answer has a word and cut there; with no common gap of 300 ms, cut in the exact middle. A word belongs to the side its midpoint falls on. Text is never compared. Words in `SAMPLE` spans are never shown.
  - `OggOpusReader` reads the whole file on opening and keeps one object per page (OggOpusReader.kt:39-59 [read]). Keep one reader open per run and measure memory on the Fold with the 30-hour file.
  - The 10-minute limit is real [read]. Spike S-4 runs one hour three times; if any run passes 7 minutes, the core drops to 30 minutes.
- **D-08 — Keeping a speaker the same person: overlap plus voice samples, if the spike proves them.**
  - One pure function, `matchSpeakers`, maps new labels to known speakers by shared speaking time. It serves chunk to chunk, old run to new run (D-12) and later Phase 8. A label with at least 5 s of evidence and at least 60% of it for one speaker becomes that speaker. Several labels may map to one, which heals splits. Otherwise a new "Speaker N". A wrong merge is worse than a visible split.
  - **Samples:** each later chunk starts with short clips of the known speakers who have under 10 s in the overlap: 15 s each, at most 12 speakers, taken from stretches where only they talk, chosen once and never replaced.
  - **Spike S-3 decides before the feature is planned in detail:** three hours, with and without samples. If samples do not beat overlap alone, or under 95% of speaking time is labelled right, drop them. The span format does not change.
  - If overlap alone ships, the evidence must say that criterion 3's speaker clause is not guaranteed.
- **D-09 — Silence trimming: not in this phase (operator answer of 2026-12-29, P-2).** STT-13 moved to the later list in REQUIREMENTS.md. No trimming plan is written.
  - **What ships:** the time map only. The span list of D-07 already maps any upload back to original audio time, and `payloadKey` (D-02) already names the spans, so trimming later is "a span list with gaps": new runs only, no change to storage, to seeking or to any old transcript. T-08's property test must include span lists with gaps between `CORE` spans.
  - **What does not ship:** no silence detector, no sound-level interface in `PlatformServices`, and no move of the vendored Concentus out of `desktopApp` (02-CONTEXT D-29 / C-02 stay exactly as they are). A recording with no speech is uploaded like any other; "No speech found" is a completed run whose answer holds no words.
  - **Rule kept for whoever builds it later (not planned now):** leave out only silent runs of 30 s or more, keeping 1 s at each side, on Opus files only; silent = below both -45 dBFS and the local noise floor + 6 dB for the whole run; when in doubt, keep the audio.
- **D-10 — Proving 30 hours without a 30-hour Plaud recording.** The operator chose internet audio (2026-12-28).
  - **Pass:** 33 of 33 parts `DONE`, each under 600 s; the last word within 5 s of the last speech; times never go backwards; no gap over 2 s where the source has speech; at least 95% of word time in the repeated part carries the same speaker as in the original; the quiet lines present; one forced kill, with Deepgram's request count equal to the submissions in the ledger.
  - **Spend: no budget (operator, 2026-12-29).** No test, spike or proof is cut, shrunk or limited to one repeat to save money. Expected about US$15 from the Deepgram free credit: the 30-hour run about US$10.20, spikes and re-checks about US$4.50; each full repeat of the long run about US$10 more. The runner keeps a ledger and has a **runaway stop at US$60**. That is protection against a loop, not a budget: it is far above every planned run and several re-runs, and raising it is one constant recorded in the evidence. The free credit is US$200 in total and one-time, and the operator's own library draws on it later, so every plan that spends states its expected spend. This replaces Phase 1's US$5 cap, which covered that harness (01-CONTEXT D-33).

#### C. Data

- **D-11 — Schema v2: six new tables, no change to any v1 table.** — **Reversibility:** one-way — `2.json` freezes when it reaches main (02-CONTEXT D-15); a mistake after that needs a v3 migration. The v1 freeze was an operator checkpoint, so the merge that carries `2.json` is one too.

  | Table | Holds | Key points |
  |---|---|---|
  | `transcript` | one run | `id` v7, `recordingId`, `audioSha256`, `deviceId`, `provider`, `model`, `language`, `params`, `createdAtMs`, `completedAtMs?`, `activeHlc?`. Current = the completed row with the greatest `activeHlc` |
  | `transcript_chunk` | the saved cutting plan | PK (`transcriptId`, `idx`); `spans` JSON (D-07), `uploadMs`, `payloadKey` (indexed), `stitch?` JSON: the seam and label → speaker with the evidence in ms |
  | `provider_request` | the money ledger, one row per submission, never reused | `id` v7 (also sent as `tag`), `deviceId`, `provider`, `payloadKey` (indexed), `state` (D-01), `resubmitOfId?`, `uploadMs`, `costMicroUsd?`, `providerRequestId?`, `httpStatus?`, `errorKind?`, `startedAtMs`, `sentAtMs?`, `endedAtMs?`, `responseGz?` |
  | `speaker` | a person in a **recording** | `id` v7, `recordingId`, `ordinal` (**not** unique), `name?`, `nameHlc?` |
  | `transcript_segment` | one line | `id` INTEGER PK (local; Phase 6 needs a stable rowid), `transcriptId`, `idx` (unique together), `startMs`, `endMs`, `speakerId?`, `text`, `words`, `machineText?`, `machineWords?` |
  | `transcript_edit` | a user correction, tied to audio time | `id` v7, `recordingId`, `startMs`, `endMs`, `beforeText`, `afterText`, `batchId`, `hlc`, `revokedHlc?` |

  - **No word table.** `words` packs four Int32 per word: character start and end in `text`, start and end ms. An architect's test measured 15.2 MB packed against 56.5 MB as rows at 30 hours [architect].
  - **Line rule:** start from Deepgram's utterances, split where the speaker changes, then split above 60 words at a sentence end if there is one. Text joins `punctuated_word` with single spaces.
  - Segments, new speakers, `stitch`, edits, `completedAtMs` and `activeHlc` land in **one transaction** once every part is `DONE`. A transcript is whole or absent; no partial view while it runs.
  - Conventions of C-03: TEXT ids, enums by name, every FK indexed and RESTRICT. All times in the database are original audio time. `toString()` of the text-bearing rows hides text, names and answers.
  - **Triggers** added to `NoDeleteTriggers.SQL`, which runs on every open: `no_delete_*` on all six, `no_double_submit`, `paid_answer_kept`, `edit_immutable` (only `revokedHlc` may change), `segment_machine_text_kept`.
  - **Migration:** try `AutoMigration(1, 2)` and prove the generated class drops no table; otherwise write it by hand. The no-delete scan does not read generated code. `MigrationTest` gets a 1 → 2 case with rows in every v1 table.
  - **Later phases:** 4 cites (`transcriptId`, `idx`) plus `startMs` and never writes into the user's edit ledger; 5 backs up answers, speakers and edits; 6 indexes `transcript_segment.text`; 7 links to `speaker.id`; 8 merges requests, runs and edits as a union, and names by HLC.
- **D-12 — Edits and names survive a re-transcription because they belong to the recording.**
  - **An edit** is saved per changed run of words, not per line. An insertion is widened to a neighbouring word, so every edit covers some audio. Edits it replaces are revoked in the same transaction.
  - **Applying** always starts from the machine words, in HLC order: (1) find `beforeText` within 1.5 s of `startMs` and replace it; (2) otherwise replace the words whose midpoint lies in the span; (3) otherwise insert `afterText` at that time. **The user's text always wins.**
  - The old transcript stays on screen until the new one is complete; a failed re-run changes nothing. Then a snackbar: "Transcript updated. 12 edits and 3 speaker names kept."
- **D-13 — Keep Deepgram's raw answer, always.** Exact bytes, gzipped, in `provider_request.responseGz`, written by the same UPDATE that sets `DONE`. 01-CONTEXT D-12 already says "store Deepgram output verbatim", and the answer cannot be fetched again. About 0.5 MB per hour gzipped [architect]. Rebuilding lines from stored answers uses no network. Read one part at a time. `GZIPOutputStream(` trips the no-delete scan [read]: use `java.util.zip.Deflater` or register one marker.
- **D-14 — Language: a choice on each transcription, no global setting yet.**
  - "Transcribe…" and "Transcribe again…" offer *Mixed Hindi + English* (default, the locked C2 request), *Hindi*, *English* and *Other language…* from a pinned Nova-3 list, with the cost. The run stores what was used.
  - `language_hint` is sent only with `language=multi`; it is ignored otherwise [read]. Check that `diarize_model=v2` works with Nova-2 before offering languages only Nova-2 has.

#### D. Screens

- **D-15 — Transcript view.** Looks belong to the UI-SPEC; this is behaviour.
  - A `TranscriptController` in `JC/app/` loads all lines of the current run once (times, speaker, text; about 31,000 rows at 30 hours [architect]). `words` is read for one line when it is tapped or edited. The lines table is **not** observed as a Flow, because every edit would re-read it; only the small "which run is current" row is.
  - **Current line:** a binary search over line starts, passed on only when the line changes. The mark must **not** change weight, size or width: it is a rail plus a semantics state. The SELECTED language adds weight 600 (02-UI-SPEC.md:106 [read]), which would re-wrap the line and make the list jump.
  - **Tap a word** = go there. **A tap never starts sound:** playing stays playing, paused stays paused, a recording not loaded is loaded, moved and left paused. "Play from here" is in the line menu. `RecordingRoute.atMs` uses the same function.
  - **Budgets, targets to measure:** open to first text 500 ms Mac, 1 s Fold; 0 line recompositions from 100 position updates inside one line; under 1% late frames in a 30 s fast scroll on the Fold; a tap at hour 29 lands within 300 ms once loaded; first load of the 30-hour file on the Fold within 3 s.
- **D-16 — Editing and find-and-replace.**
  - **Find and replace:** overflow item and Cmd+F; count, next and previous, "Replace", "Replace all 41"; case ignored, a "Whole words" option, no regular expressions. It runs in Kotlin over the loaded text, NFC on both sides, with combining marks counted as part of a word. A match across two lines is not found.
  - Replace all is one transaction and one `batchId`. Undo (snackbar, overflow, Cmd+Z) revokes the batch.
  - Not built: moving a line to another speaker, splitting or joining lines, editing times.
- **D-17 — Speaker rename.** Tap a label → the existing `NameDialog`. One `speaker` row changes, and every line follows because lines hold only the id. Clearing the name returns to "Speaker 2". Numbers start at 1 by first appearance. Two speakers may share a name; that is the repair for one person split in two. Told apart in words, never by colour alone. Voices across recordings are STT-08, later.
- **D-18 — Skip silence: real quiet in the audio, through one new Player member.** Speed already ships.
  - `Player` gains `fun setSkipSilence(on: Boolean) {}`. Nothing else in the interface changes. Off at first, kept per device next to the speed. Each host has a test that its override works.
  - Quiet of 1,000 ms or more is shortened to 300 ms; the level starts at 512 of 32767 and is settled by T-14. One set of constants for both hosts.
- **D-19 — A second badge beside Safe.** `TranscriptState`, derived like `deriveVaultState`, never stored:
  - A failed re-run shows in the detail; the row stays "Transcribed".
  - One `TRANSCRIBE` job per run (`dedupeKey` = transcript id). The library query's one job join relies on at most one row per recording (RecordingDao.kt:155-169 [read]), so the new join must pick the newest run's job, or rows double.
  - One new filter group, "Transcript". New `AlertKind` values go **at the end only**: Android notification ids are the ordinals (AndroidAlertNotifier.kt:43 [read]). "Summarising" is Phase 4.
- **D-22 — Quick voice note: its own small phase, directly after Phase 3.** ⏳ *The roadmap entry awaits the operator (P-3).* The operator wants it and wants it to record from the microphone; placement was not stated. All architects who took it agree. It adds microphone permission on both platforms, a crash-safe recorder and a capture screen, none of which serves a Phase 3 criterion. It reuses the importer, this phase's jobs and the transcript view. Ideas from Notype (MIT, credit in `THIRD_PARTY.md`), no Swift code. Phase 3 builds nothing for it. The two-open-phases cap applies.
- **D-23 — "Clean" view: not in this phase.** Already decided: STT-09 is v1.x (REQUIREMENTS.md:98; ROADMAP "Later"). The raw answers and machine words are kept, so nothing blocks it. For English, "uh" and "um" are already gone.

#### E. Keys, privacy, accuracy

- **D-20 — Key, HTTP audience, logs.**
  - Key entry and the free test stay as they are. Saving a working key wakes the transcription lane and, if older recordings wait, shows the D-05 banner. The operator types the key; no agent handles it (01-CONTEXT D-04, D-31).
  - New `Audience` for transcription: host `api.deepgram.com`, `POST`, path exactly `/v1/listen`, refused without `mip_opt_out=true`. `PROVIDER_TEST` stays separate, so a key test can never spend.
  - This client only: a connect timeout of 60 s and a socket timeout of 15 minutes, above Deepgram's 10. No overall limit that a slow upload could hit.
  - The default query is one constant, pinned by a test to G2-stt.md:1.
  - **May be logged:** part index and count, state, status, seconds, bytes, wall time, estimated cents, word and speaker counts, error word. **Never:** text, speaker names, edits, the key, request ids, payload keys, recording ids, the URL, provider bodies.
- **D-21 — Accuracy re-check: two parts, no new recordings.**
  1. **App equals harness:** a gated switch on the desktop app runs the 7 golden clips through the real job and writes answers in the harness's layout. Pass: pooled script-neutral error within 1.0 point of C2's 31.12% (G2-stt.md:590 [read]; 01-CONTEXT D-09 makes this the deciding number).
  2. **Two real recordings from the library:** the operator picks one mostly Hinglish and one with two or more speakers, and a 5-minute window in each. Both run with C2 and C3. The operator corrects the text **in the app's own editor**, one window starting from C2's text and one from C3's. The 01-CONTEXT D-11 rule decides; the verdict is recorded either way, and a changed default is a one-line constant.

#### Trust contracts T-01 to T-18 and spikes S-2 to S-5

Locked as written in 03-CONTEXT.md ("Trust contracts", "Spikes before the plans that depend on them"). Each is mapped to a test below under Validation Architecture, and each spike to its spend under Proof Material. S-1 is not run.

### Claude's Discretion

- Exact constants inside the rules above: backoff, sample length, match thresholds after S-3, silence levels, undo depth.
- Column order, DAO split, gzip level, block size held back, Ogg page size.
- Copy wording not quoted here, dialog and banner placement, glyphs (within measured-interface and the UI-SPEC).
- How MP3 is split, if the count shows it is needed.

### Deferred Ideas (OUT OF SCOPE)

- **Quick voice note (D-22):** needs a new ROADMAP phase directly after Phase 3. Not added here; the operator confirms (P-3). Not in its first version: typing into other apps, a global hold-to-talk key, rewriting by a language model.
- **Drive as the place where Deepgram's answer lands (D-01):** not chosen. P-1 was settled by rewording criterion 2 (2026-12-29).
- **Silence trimming before upload (STT-13, D-09):** deferred on 2026-12-29. The span list already is the time map; the cautious rule is kept in D-09 for later.
- **Clean view:** STT-09, v1.x. **Global language setting, key terms, cost meter:** Phase 4.
- **Splitting M4A, WAV and Vorbis over 90 minutes:** P-4. The likely route is decoding on the host and re-encoding a copy to Opus.
- **Merging speakers, moving lines between speakers, a version browser, word-by-word highlight:** no requirement asks for them.
- **Getting the Mac's transcripts onto the Fold without paying again:** Phase 5 or 8, from the stored answers.
</user_constraints>

<phase_requirements>
## Phase Requirements

STT-13 left the phase on 2026-12-29.

| ID | Description (REQUIREMENTS.md) | Research support |
|----|-------------|------------------|
| STT-01 | Each new recording transcribed automatically by Deepgram, crash-safe queue, never pays twice for the same audio | Patterns 1 to 4; Pitfalls 1 to 7 |
| STT-02 | Speaker labels and word-level timestamps | Response shape; Pitfall 8 (line rule) |
| STT-04 | Rename a speaker, updates everywhere in the recording | Lines hold only `speakerId`; Pattern 6 |
| STT-06 | Re-transcribe with another model or language, keeping names and edits | Language list; `matchSpeakers` is pure and testable |
| STT-07 | Edit text, find and replace | Pattern 6; Pitfalls 11, 12 |
| STT-11 | One recording of up to 30 hours, ~1-hour chunks with overlap, continuous timestamps | Pattern 5; reader measured at 30 hours |
| STT-12 | Speaker labels consistent across chunks, matched through overlaps | S-3; overlap alone cannot guarantee it (D-08) |
| UI-01 | Player synced to transcript: tap a word, current line, speed, skip silence | Patterns 6, 7; Pitfalls 9, 10 |
| UI-03 | Each recording shows its processing state, failed with retry | Lane and library-join notes; Pitfall 13 |
</phase_requirements>

## Summary

The design in CONTEXT builds. The six-table schema compiles with Room's `AutoMigration(1, 2)`; the generated class holds only `CREATE TABLE` and `CREATE INDEX`, `1.json` stays byte-identical, v1 rows survive, and the triggers are present after the migration. On the real OkHttp engine, a streamed body went out exactly once after a dropped connection, a 408 and a 503, while a `ByteArray` body was sent twice. Without timeouts the client gave up at about 10 s. No new library is needed.

**Four findings change what the plans must say.** (1) The `no_double_submit` trigger in D-data.md does not hold the "exactly once" bound: it accepts a second untapped re-send, and a re-send whose upload breaks resets the count. An amended trigger pair plus one consent column holds it, and the whole T-02 sequence passed with them. (2) Media3's stock silence processor cannot do "1,000 ms or more becomes 300 ms". (3) Resetting `job.attempt` in the database during a run has no effect, because `JobRunner` writes back its own copy. (4) A 5xx reply is retried up to 11 times today, each possibly charged; the stored bound covers only lost answers and 504s.

**Primary recommendation:** land the schema, the amended triggers and the one-shot upload audience first (tracer, T-03, T-04, T-02), because `2.json` freezes on main and everything else is rebuilt from stored answers for free.

## Architectural Responsibility Map

The app has no server; tiers are the layers of the app plus Deepgram.

| Capability | Primary tier | Secondary | Rationale |
|---|---|---|---|
| Paid-request ledger, no double send | Database (triggers) | Job handler, `JC/` | The database refuses whatever the runner does |
| Lane, retries, re-send rule | `JC/jobs`, `JC/app/AppGraph` | `AM/work` | Existing scheduler of record is the `job` table |
| Upload, timeouts, host and path guard | `JC/net/HttpClients` | — | One client factory; engine stays in `:shared` |
| Cut, rebuild, join, speaker match | `JC/audio` and pure functions in `CM/` | — | No decoder needed; must be testable without a host |
| Lines, words, edits, names | Database + `JC/app/TranscriptController` | `CM/ui` | UI holds no truth |
| Current line, tap, follow | `CM/ui/detail` | Controller | Client-only state |
| Skip silence | Hosts (`AM/player`, `DM/player`) | shared rule in `CM/player` | Engines stay in the apps (C-02) |
| Speech to text, speakers | Deepgram | — | Answers cannot be fetched again |

## Standard Stack

**No new dependency.** Everything is already in `gradle/libs.versions.toml` and resolved in the Gradle cache.

| Library | Version | Use in this phase |
|---|---|---|
| Room 3 + `sqlite-bundled` | 3.0.3 / 2.7.1 | Schema v2, `AutoMigration`, BLOB columns [VERIFIED: scratch run] |
| Ktor client on OkHttp | 3.6.2 / 5.5.1 | `HttpTimeout`, `OutgoingContent.WriteChannelContent` [VERIFIED: scratch run] |
| kotlinx.serialization | 1.13.0 | Answer parsing, `spans` and `stitch` JSON |
| Compose Multiplatform | 1.13.0 | `LazyColumn`, `TextLayoutResult.getOffsetForPosition`, desktop scrollbar [VERIFIED: javap on the cached jars] |
| Media3 | 1.11.1 | `DefaultAudioSink`, custom `SessionCommand` [VERIFIED: source at tag] |
| JDK `HttpServer` | 21 | The T-03 test server; already used by the Mac sign-in |
| `java.util.zip.Deflater` / `Inflater` | 21 | Gzip-equivalent storage without the banned `GZIPOutputStream(` token |

**Installation:** none. **Alternatives considered:** MockWebServer (would add a test dependency; only gain is HTTP/2 coverage), a Deepgram SDK (would hide the body and retry behaviour this phase must control).

## Package Legitimacy Audit

No external package is installed in this phase, so the gate has nothing to check. **Removed [SLOP]:** none. **Flagged [SUS]:** none. If a plan adds any package, it must run the gate first.

## Architecture Patterns

### System Architecture Diagram

```
new safe recording ──┐                         user: Transcribe / Try again anyway / Retry
(discoveredAt rule,  │                                     │
 switch, 36 h guard) ▼                                     ▼
              transcript + job (TRANSCRIBE, dedupeKey = transcript id)
                                │
   TRANSCRIBE lane (own runner, mutex, timer; never waits for Plaud)
                                ▼
        next part: spans ── payloadKey ── DONE row exists? ──yes──► use stored answer
                                │ no
                 newest row for the part: may we send? ──no──► BLOCKED(MAYBE_CHARGED), wait for tap
                                │ yes
     insert UPLOADING ► stream rebuilt Ogg ► commit SENT ► release last 64 KB ► wait up to 10 min
                                │                                                 │
                    break before SENT: FAILED                     break after SENT: LOST · 504: FAILED/504
                                                                                  │ 200
                                                    one UPDATE: DONE + raw answer ▼
                                all parts DONE ► join seams ► match speakers ► apply edits
                                                                                  ▼
                              one transaction: segments, speakers, completedAtMs, activeHlc
                                                                                  ▼
                         TranscriptController (all lines once) ► LazyColumn ◄─ line index only ─ Player
```

### Recommended structure

```
CM/db/          Transcript entities + TranscriptDao        CM/transcript/  spans, line rule, join,
CM/player/      SilenceRule (shared constants)                             matchSpeakers, edits (pure)
JC/audio/       OggOpusWriter (beside the reader)          JC/transcribe/  DeepgramClient, TranscribeJob
JC/app/         TranscriptController                       CM/ui/transcript/  list, editor, find bar
```

### Pattern 1: Schema v2 by AutoMigration [VERIFIED: scratch run, 2026-12-29]

`@Database(version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])` with six entities compiled in one KSP pass.

- Generated file: `shared/build/generated/ksp/jvm/jvmMain/kotlin/com/markxailabs/markora/db/VaultDatabase_AutoMigration_1_2_Impl.kt`; it is registered in `VaultDatabase_Impl.createAutoMigrations`. Contents: 6 `CREATE TABLE`, 9 index statements, no `DROP`, no `ALTER`, no `INSERT … SELECT`.
- `runMigrationsAndValidate(2)` passed on a v1 file that already carried the four v1 triggers and rows; reopening through `openVaultDatabase` left all old and new triggers in place.
- `ByteArray` maps to `BLOB`; `@PrimaryKey(autoGenerate = true) val id: Long` maps to `INTEGER PRIMARY KEY AUTOINCREMENT` (ids are never reused, which suits Phase 6).
- 31,000 lines with 160-byte word blobs: inserted in 97 ms, read without words in 17 ms (this Mac, one sample).
- Classes with a `ByteArray` should be plain classes, not data classes: generated `equals` compares arrays by reference, and `toString()` must hide text anyway.
- **Proof the plan needs:** a test that reads the generated file and fails on `DROP`, `ALTER` or `RENAME`, because the no-delete scan does not read `build/`. Extend `MigrationTest` with rows in every v1 table.
- `scripts/schema-freeze-check.sh` needs no change; CI fails if `2.json` is not committed or differs from the build (ci.yml:81-84).

### Pattern 2: The one-shot upload [VERIFIED: scratch run on the real OkHttp engine]

Server: JDK `HttpServer` on 127.0.0.1, reached through an OkHttp application interceptor that rewrites scheme, host and port, since `HttpClients` refuses anything but HTTPS. Application interceptors sit above OkHttp's retry logic, so that logic is exercised.

| Case | Streamed body | `ByteArray` body |
|---|---|---|
| Drops after the body | 1 request, `IOException` | 1 request |
| 408 | 1 request, status 408 | **2 requests** |
| 503 with `Retry-After: 0` | 1 request, status 503 | **2 requests** |
| 401 before reading the body | 1 request, status 401 readable | not run |
| Answers after 12 s, timeouts installed | 200 | not run |
| Answers after 12 s, no timeouts | **fails at about 10 s** | not run |

- Install `HttpTimeout { connectTimeoutMillis = 60_000; socketTimeoutMillis = 900_000 }` **only** in the new audience's client. The engine is shared, but Ktor builds one OkHttp client per timeout configuration, so other audiences are unaffected.
- `retryOnConnectionFailure` can stay on: a one-shot body blocks the re-send, and turning it off is engine-wide.
- The JDK server speaks HTTP/1.1 only. Whether Deepgram negotiates HTTP/2 is **UNVERIFIED**; the OkHttp source shows a one-shot body is safe there too. Record `response.version` in S-5.
- T-03 needs a 15 s wait; keep it in one test so the suite grows by about 15 s, not per case.

### Pattern 3: Hold back the last block

`WriteChannelContent.writeTo` is suspending, so it can wait for the database commit. In the scratch run with 15.36 MB, the server held 15,294,464 bytes 300 ms after `SENT` was committed and never the last 65,536. That proves T-04's claim on a real engine: `UPLOADING` means Deepgram cannot have the whole file.

**What it does not prove:** how much Deepgram had at that moment. Ktor's channel buffers up to 1 MB (`CHANNEL_MAX_SIZE = 1048576` [VERIFIED: javap, ktor-io 3.6.2]) and the kernel adds more; with a 200 KB body the server had 0 bytes when `SENT` was written. So a connection that breaks during the last megabyte or so is recorded as `LOST`, not `FAILED`, and uses up the one automatic re-send. That is the safe direction. Do not try to narrow it.

### Pattern 4: A lost answer, sent again exactly once

**The rule, read from rows only.** For the part, take the newest `provider_request` row of this device for its `payloadKey`:

| Newest row | May the handler send? | New row's `resubmitOfId` |
|---|---|---|
| none | yes | null |
| `DONE` | never; use the answer | — |
| `LOST`, or `FAILED` with `httpStatus = 504`; own `resubmitOfId` null | yes, automatically (but see 03-CONTRACTS.md C-05 when a duplicate recording already planned the part again) | that row's id |
| same, own `resubmitOfId` set, no consent | **no**: `Blocked(MAYBE_CHARGED)` | — |
| same, with consent | yes, one send | that row's id |
| any other `FAILED` | yes, ordinary retry | **copy that row's `resubmitOfId`** |

The last line is easy to miss and is the hole in the planned design.

**Trigger behaviour** for a live send, a row that arrives as `UPLOADING` [VERIFIED: executed in SQLite; the lost-answer rows also through the bundled driver]. A row that arrives in a final state is not judged ("The amended guard", amendment of 2026-12-29):

| Insert | Trigger in D-data.md | Amended pair |
|---|---|---|
| Unlinked send after `LOST` | refused | refused |
| Automatic re-send naming the `LOST` row | accepted | accepted |
| Second re-send, no tap | **accepted** | refused |
| Same, after the tap | accepted | accepted |
| Automatic send after the tapped one is lost too | **accepted** | refused |
| Re-send's upload broke (`FAILED`), next row unlinked | **accepted: bound reset** | refused |
| 504, same key, unlinked | **accepted** | refused |
| 504, re-planned key, naming the 504 row | accepted | accepted |
| 504 twice, third key naming the second row, no tap | **accepted** | refused |
| 504 twice, third key **unlinked** | accepted | **accepted** (handler must prevent it) |
| Ordinary retry after 503; other device, same key | accepted | accepted |

Rows added with the correction of 2026-12-29 (see "The amended guard"; the middle column is the pair as first written):

| Insert | First amended pair | Corrected pair |
|---|---|---|
| `LOST`, re-send 504, tap, the agreed send naming the re-send | **refused** | accepted |
| 504, re-send 504, no tap, third send naming the first row, same key or a re-planned key each time | **accepted** | refused |
| `LOST`, re-send 504, no tap, third send naming the lost row | **accepted** | refused |
| `LOST`, `LOST`, tap, agreed send 504, one more send naming the tapped row | **accepted** | refused |
| `LOST`, a re-send whose upload broke, retry naming the lost row | accepted | accepted |

**Consent must be stored.** The tap has to survive a kill before the new row exists, and must not carry over to the next loss. The design has no place for it. Recommended: a nullable column `provider_request.agreedAtMs`, set by the tap on the lost row and never on a new row. It is one more column in a table that is not frozen yet; add it before `2.json` reaches main.

**504 re-plan.** The key changes with the spans, so no trigger can link the parts by key. Update the chunk's `spans` and `payloadKey` and insert the new `UPLOADING` row (naming the 504 row) **in one transaction**. Then the link always exists, even if the app dies straight after. The third unlinked case above can then not arise. Save each part's plan just before sending it (D-07 says so): a re-plan then touches one row and never needs to remove one, which the `no_delete_*` triggers would refuse.

**Startup.** One sweep in `AppGraph`, before the lane starts: this device's `UPLOADING` rows become `FAILED`, `SENT` rows become `LOST`. That is safe because each device runs one process (`SingleInstance`, DM/MacChrome.kt:44) and wrong anywhere else: a sweep inside the handler could mark another job's live request as lost, for example when a duplicate recording shares the key. In the same sweep return `RUNNING` jobs of this lane to `QUEUED`; otherwise a relaunch waits up to 5 minutes for the dead lease (`LEASE_MS`, JobRunner.kt:135).

**T-02 is drivable in `jvmTest`** [VERIFIED: scratch run with the real `JobRunner`, `openVaultDatabase` and `MockEngine`]. Follow `VaultCrashTest`'s "one process lifetime" pattern: a new database handle and runner per launch, same directory. The fake runs the body's `writeTo` into a `ByteChannel`, counts bytes, then throws a `Throwable` that is **not** an `Exception` (the runner catches `Exception` and would turn the kill into a retry). Observed:

```
first launch, killed after the body     requests=1  rows: SENT
relaunch, the re-send's upload breaks   requests=0  rows: LOST, FAILED(re)
relaunch, killed after the body         requests=1  rows: LOST, FAILED(re), SENT(re)
relaunch three times, 3 passes each     requests=0  job BLOCKED
tap, killed after the body              requests=1  rows: …, LOST(re), SENT(re)
relaunch                                requests=0  job BLOCKED
tap, answered                           requests=1  job DONE
relaunch                                requests=0
```

Test bodies must be well above 1 MB (4 MB used), or the channel buffer hides the "upload broke" case. `FakeNet` reads the whole body first (`toByteArray()`), so it needs a streaming route.

### Pattern 5: Cut and rebuild Ogg/Opus

- **Scratch result:** packets of `plaud-shape.ogg` copied into a fresh stream, whole and as two spans with a gap. Every packet came back byte-identical; `scanPages` was intact; ffprobe reported exactly the expected 2.02 s and 1.20 s, and ffmpeg decoded the same length. Deepgram accepting it is S-5.
- **Format rules** [CITED: RFC 7845 §3, §4]: `OpusHead` alone on the first page; `OpusTags` finishes its page; granule position 0 on both; the last page may carry a smaller granule to trim the end.
- **Granule positions:** start at 0 and add `opusPacketSamples(packet)` across span borders. Write **pre-skip 0**, so Deepgram's second 0.0 is the first packet's first sample. Page up to 50 packets (one second) and never more than 255 lacing values.
- **Exact length before sending:** run the writer once with a sink that only counts, allocate that size, run it again. Both passes gave the same byte count. One hour is about 15 MB, so holding it in memory is fine. `ByteArrayOutputStream(` trips the no-delete scan; use a sized `ByteBuffer`.
- **Time map:** source ms = (granule − `startGranule` − `preSkip`) / 48. This is the Mac player's own zero (`base = reader.startGranule + reader.preSkip`, DM/player/OpusDecoder.kt:24). Android's zero for a file with a non-zero start granule is UNVERIFIED; Plaud files have 0 for both.
- **Reader changes:** expose the raw `OpusHead` values it needs (channels, input rate). Find a span's first page by binary search over `pages` granules, then drop packets. For a packet spanning pages use its completing page.
- **Decoder warm-up at a splice:** RFC 7845 asks for 80 ms of history. The first ~80 ms after each splice may sound rough; overlap covers it for cores, so take voice samples 100 ms wider than needed.
- **Memory at 30 hours** [VERIFIED: scratch run, 487.8 MB synthetic Plaud-shaped file]: 300,000 pages, about 41 MB heap, 2.2 s to open (every CRC checked), 5.4 M packets iterated in 0.4 s. On the Fold this is unmeasured; keep one reader open per run, as D-07 says.
- **T-08** must draw span lists with gaps between `CORE` spans, as well as samples and overlaps.

**MP3, only if the count requires it.** Splitting on frame boundaries needs a frame-header parser (sync, version, bitrate, sample rate, padding), skipping ID3v2 and dropping the `Xing`/`Info`/`VBRI` frame, whose counts would be wrong. Layer III frames borrow up to 511 bytes from earlier frames, so the first one or two after a cut may be silent; overlap covers that [ASSUMED: format knowledge, not checked this session]. Count first, numbers only:

```sql
-- sqlite3 'file:<vault.db>?mode=ro'
SELECT COUNT(*), ROUND(MAX(COALESCE(b.durationMs, r.durationMs)) / 60000.0, 1)
FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
WHERE r.sourceKind = 'PLAUD' AND b.ext = 'mp3';
```

### Pattern 6: The transcript list

- One `LazyColumn`, `key = segment id`, `contentType` for header, line, editor. Load all lines once, without words.
- **Never pass `PlayerState` down.** Compute the line index in the controller with `distinctUntilChanged`, and hand the list only that index. Budget check: count recompositions over 100 position updates.
- Tap: keep the line's `TextLayoutResult`, call `getOffsetForPosition`, then look the character up in the packed words. Offsets are UTF-16, as are Kotlin strings, so Devanagari works if the packed offsets were built from the same `String`. NFC must not be applied to stored text, only to the search copy, or offsets move.
- Jump with `scrollToItem`; animate only for near targets.
- Word lookup: `words` blob is read for one line on tap or edit.
- Compose UI tests run off-screen in `:shared:jvmTest` and are fine locally with the hidden flag. Anything needing a real window, focus or sound stays CI-only.

### Pattern 7: Skip silence

- **Stock Media3 processor does not fit D-18.** It keeps half the minimum duration at each side of a pause, so "minimum 1,000 ms" keeps about 1,000 ms, not 300 [VERIFIED: SilenceSkippingAudioProcessor source, 1.11.1]. With a 300 ms minimum it keeps 300 ms, but then acts on every pause over 300 ms.
- **Do this:** one small pure `SilenceRule` in `CM/player/` (16-bit samples in, kept ranges out, all constants there). The Mac calls it between the decoder read and Sonic (DM/player/PcmDecoder.kt:73-76). Android wraps it in a `BaseAudioProcessor`, placed before Sonic through a custom `DefaultAudioSink.AudioProcessorChain` that reports skipped frames. That is the only way "one set of constants for both hosts" is literally true.
- **Wiring:** subclass `DefaultRenderersFactory.buildAudioSink`, set the chain, pass the factory to `ExoPlayer.Builder` (AM/player/PlaybackService.kt:77-84).
- **Command:** `MediaSession.Callback.onConnectAsync` adds one `SessionCommand` only when `controller.packageName` is our own; `onCustomCommand` checks the package again. `MediaController` has no skip-silence method of its own.
- **Position on Android:** Media3 adds skipped frames when they are processed, not when they are heard, so the position can run ahead by the queued buffer near a pause. T-14's 150 ms must be measured on the Fold.
- **Position on the Mac:** `anchor + played × speed` (DesktopPlayer.kt:222-225) needs a list of skips already played.

### Pattern 8: The lane

Smallest correct change: kind sets on `due`, `nextWakeAt` and `runNow`; a second `JobRunner` with only the `TRANSCRIBE` handler; a second mutex and timer in `AppGraph`; `wakeAndWait` waits for both.

- `runDue` waits for its whole batch, so a new short note waits while two long jobs run. Two in parallel is what D-01 allows; accept it.
- Android gate: pass a deadline into the handler. Before each new part, if under 6 minutes remain, return `WaitRemote(now)` or `Retry(countsAsAttempt = false)`; neither may count as an attempt.
- **Attempts:** `runOne` computes the new value from the row it read at the start (JobRunner.kt:91-103). Carry progress in the outcome, for example `Retry(kind, madeProgress = true)` that starts again at 1.
- Library query: join the newest job per recording by subquery; the plain join would double rows once a recording has two runs. This form compiled and ran:

```sql
LEFT JOIN job j ON j.id = (SELECT x.id FROM job x WHERE x.recordingId = r.id
  AND x.kind = 'TRANSCRIBE' ORDER BY x.createdAtMs DESC, x.id DESC LIMIT 1)
```

### Anti-patterns

- Marking `SENT` rows lost anywhere but the startup sweep or the request's own failure path.
- Reading the bound from `job.attempt`, or inserting an unlinked row after a failed re-send.
- Parsing before the `DONE` update; `ContentNegotiation` must not touch the body, so read raw bytes.
- A second engine, or an engine-wide OkHttp setting, for one audience's needs.
- Comparing text to join parts, or guessing a speaker's name for an unpaired voice.

## Don't Hand-Roll

| Problem | Don't build | Use | Why |
|---|---|---|---|
| v1 to v2 migration | Hand SQL | `AutoMigration` | Compiled and validated; no hand error |
| Double-send guard | In-memory flags | Triggers + ledger | Survive bugs and restarts |
| Upload retry | Own retry in the client | `JobRunner` outcomes | One place decides about money |
| Page checksum, packet length | A second copy | `OggOpusReader.crc`, `opusPacketSamples` | Already proven against Concentus |
| Time stretching | New code | Sonic, already on both hosts | — |
| Word hit-testing | Own text measuring | `TextLayoutResult.getOffsetForPosition` | Handles Devanagari shaping |
| Accuracy scoring | New scorer | `tools/stt-eval/eval.py` | D-21 compares against its numbers |

## Runtime State Inventory

Not a rename phase, but it migrates data. **Stored data:** the vault on both devices goes from schema v1 to v2 on first open; there is no way back to an older build, so the operator's install is a one-way step. **Live service config:** none. **OS-registered state:** Android notification ids are `AlertKind` ordinals; append only. **Secrets:** none renamed. **Build artifacts:** none; Concentus does not move.

## Common Pitfalls

Every trap in CONTEXT was re-read at eb69be0; line numbers there are right unless a correction is given here.

1. **Bound resets after a broken re-send.** Pattern 4. Sign: two `LOST` rows with a null `resubmitOfId` for one key.
2. **5xx replies are outside the bound.** A 500, 502 or 503 is retried until the backoff reaches 6 hours: 11 sends in all (`backoffMs`, `MAX_BACKOFF_MS`, JobRunner.kt:93-97, :138-148). Whether Deepgram bills those is undocumented and S-2 cannot provoke them. The planner should cap sends of one complete upload that ended in 5xx, or record the exposure (about US$3.40 for one part).
3. **A kill during upload is not counted as an attempt.** `finish` never runs, so `attempt` stays. The S-2 text says such retries "stay bounded by the job's attempt limit"; that holds for caught breaks, not for kills. Harmless if S-2 shows cut uploads are free.
4. **Missing timeout.** Default is 10 s; see Pattern 2.
5. **`requeueIfNotSafe` ignores safe recordings** (JobDao.kt:54-62), so `enqueue` never retries a transcript. Write `enqueueTranscript` and `retryTranscript`.
6. **HLC goes back after a restart.** `lastHlc` starts empty in each process (AppGraph.kt:89-92). If the clock was set back, a new edit could sort before an old one, and edits apply in HLC order. Seed it from the greatest stored HLC at startup.
7. **A long silent connection.** A one-hour part took 287.4 s of wall time (G2-stt.md:843). A router or a sleeping Mac may drop it, and the answer is lost. Measure in S-4; on the Mac, holding the system awake while a part is in flight is a cheap option.
8. **Deepgram's words are not clean.** Counts from the 8 cached Phase 1 C2 answers (numbers only): of 16,254 words, 237 start before the previous word ends, 4 start before the previous word **starts**, 3 have zero length. Up to 40% of utterances mix speakers (238 of 601 in the one-hour file). So: split lines on the word's `speaker`, never trust `utterance.speaker`; make line starts a running maximum before any binary search; allow empty words; clamp `end ≥ start`.
9. **Player commands before connect are dropped on Android** (AndroidPlayer.kt:134-139), and speed is applied once (AdaptiveShell.kt:137-140). Skip silence would inherit this. Re-apply both in the connect listener (:69-77).
10. **`LibraryController.play` always starts sound** (:373-390). Tap-to-go needs a load-without-play path, and `RecordingRoute.atMs` is currently ignored (AdaptiveShell.kt:171-175).
11. **Focus and keys.** The detail pane takes focus on mouse press and eats Space and arrows (RecordingDetail.kt:328-358). Test first whether a text field survives.
12. **Joining words with spaces is wrong for Chinese, Japanese and Thai.** Hindi and English are fine. All three are in the language list; check one answer or accept it in writing.
13. **Tests that will fail the moment you add something:**
    - `NoDeleteTriggerTest` asserts the exact trigger set (:82) and that messages contain "no-delete" (:102-110); the money triggers say "no-double-submit".
    - `SyncBannerUiTest` requires a banner row for every `AlertKind`.
    - `ConfirmDialogFocusTest.censusOfConfirmDialogs` counts every `AlertDialog(` by file and requires each `ConfirmDialog(` in its focus test.
    - `AppThemeTest` rejects two glyphs with the same path.
    - `AlertBanners` has an exhaustive `when` over the kinds.
14. **The no-delete scan hits innocent code:** `.moveTo(` in Canvas paths, `setLength(` on a `StringBuilder`, any `OutputStream(`, "or replace" in strings.
15. **Tags:** Deepgram allows 500 unique tags a day and 128 characters each [CITED: docs/tagging]. A UUID per request fits (33 per 30-hour run).

## Deepgram Reference (docs only; no call was made)

**Locked C2 query** [VERIFIED: evidence/G2-stt.md:1], sorted as the canonical form:

`diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true`

**Answer shape** [VERIFIED: key names in the cached Phase 1 answers]:

```
metadata { request_id, sha256, created, duration, channels, models[], model_info{}, diarize_info{model_uuid, arch} }
results.channels[0].alternatives[0] { transcript, confidence, languages[], languages_hinted[], paragraphs{},
  words[] { word, start, end, confidence, speaker, speaker_confidence, punctuated_word, language } }
results.utterances[] { start, end, confidence, channel, transcript, languages[], words[], speaker, id }
```

Times are seconds as floats. One hour: 10,495 words, 601 utterances, 4.08 MB of JSON, 0.56 MB gzipped, so about 17 MB for 30 hours. Compare `metadata.duration` with what was sent (D-06, "covers less audio").

| Fact | Basis |
|---|---|
| 10-minute limit for Nova, then 504; 2 GB file limit; answers are not stored | [CITED: docs/pre-recorded-audio] |
| 422 "Unable to read the entire client request" for a cut or too slow upload; 402 no credit; 429 back off | [CITED: docs/errors] |
| Whether a cut upload, a 5xx or a 504 is billed | not documented; S-2 |
| 50 concurrent requests on one page, 100 on another; this app uses 2 | [CITED: reference/api-rate-limits, docs/pre-recorded-audio] |
| `diarize_model`: `latest`, `v1`, `v2` for batch; setting `diarize` too is refused | [CITED: docs/diarization] |
| Diarization works with Nova-1, 2 and 3; **v2 with Nova-2 is not stated** | [CITED: same]; test before offering Nova-2 |
| `language_hint` only with `multi`; an unsupported code gives 400 | [CITED: docs/multilingual-code-switching] |
| Multilingual US$0.0052/min, one language US$0.0043/min, speakers included | [CITED: deepgram.com/pricing] |
| Cost of a request: `response.details.usd`; appears in the page's example, not its schema | [CITED: reference/manage/requests/get] |
| Every project role has `usage:read`; which scope the log needs is not stated | [CITED: working-with-roles]; S-2's first step checks it |

**Language list for "Other language…"** [CITED: docs/models-languages-overview], one language each on Nova-3. Pin these base codes: ab, ady, af, ak, am, ar, as, az, be, bg, bn, brx, bs, ca, ckb, cs, cy, da, dav, de, dv, el, en, es, et, eu, fa, fi, fr, fy, gl, gu, ha, he, hi, hr, hu, hy, id, is, it, ja, ka, kab, kbd, kk, kln, kmr, kn, ko, kok, ks, ky, lg, lt, luo, lv, mhr, mk, ml, mn, mr, ms, ne, nl, no, nr, or, pa, pl, ps, pt, ro, ru, rw, sat, sd, si, sk, sl, sq, sr, sv, sw, ta, te, th, tl, tn, tr, ug, uk, ur, uz, ve, vi, yo, zh-CN, zh-TW, zu. Regional variants exist for ar, de, en, es, fr, pt, zh and others. The page was read through a summariser: re-read it when pinning. It shows no language that only Nova-2 has, so **no Nova-2 option is needed**.

### API coverage input (for COVERAGE.md; `api_coverage_gate` is on)

| Capability | Decision | Reason |
|---|---|---|
| `POST /v1/listen` with a file body | INTEGRATE | The phase |
| `diarize_model`, `utterances`, `punctuate`, `smart_format`, `language`, `language_hint`, `mip_opt_out`, `tag` | INTEGRATE | D-01, D-11, D-14, D-20 |
| `GET …/requests/{id}` (`usd`) | INTEGRATE, tools only | S-2 evidence; never in the app |
| `GET /v1/projects` | done in Phase 2 | Free key test |
| Upload by `url`, `callback` | OPT-OUT | Needs a public address or server; P-1 settled |
| `keyterm` | OPT-OUT | STT-05, Phase 4 |
| `detect_language` | OPT-OUT | Phase 1 chose `multi` |
| `filler_words` | OPT-OUT | STT-09, later; not billed differently |
| `paragraphs` | OPT-OUT | Own line rule (D-11) |
| `summarize`, `topics`, `intents`, `sentiment`, `detect_entities` | OPT-OUT | Claude does this in Phase 4 |
| `redact`, `replace`, `profanity_filter` | OPT-OUT | Would alter the record |
| `search`, `numerals`, `measurements`, `dictation`, `multichannel`, `encoding`, `version`, `extra`, `custom_*` | OPT-OUT | No requirement; Plaud audio is mono in a container |
| Streaming, text to speech, voice agent, text analysis | OPT-OUT | Not batch transcription |

## Proof Material and Expected Spend

**Audio** [VERIFIED: archive.org item metadata, no audio downloaded]: *Crime and Punishment (Version 4 Dramatic Reading)*, public domain mark, 42 MP3 files at 64 kbps, 21.32 hours, 615.1 MB. The item also holds larger formats; fetch only the "64Kbps MP3" files.

**Tools:** ffmpeg and ffprobe are installed; `opusenc` and `opusinfo` are not and are not needed. `tools/make-plaud-shape-fixture.sh` shows the exact ffmpeg settings and page layout for Plaud's shape. It loads the whole file in Python; for 30 hours write pages as they come.

**D-21 answers must match the harness cache:** `<golden>/cache/<audio sha256>/<config>-<first 12 hex of sha256(query)>.json`, where the query is sorted **without** `tag` (tools/stt-eval/eval.py:159-180). `score` also reads the frozen references.

| Run | Audio | Expected (US$0.0052/min) |
|---|---|---|
| S-5 and tracer | about 5 min | US$0.03 |
| S-2, for example 6 cases of 10 min | 60 min | US$0.31, less if cut uploads are free |
| S-4, one hour three times | 180 min | US$0.94 |
| S-3, three hours with and without samples (also proof stage 1) | 360 min plus samples | about US$1.90 |
| 30-hour run, with up to 160 min of overlap and samples | up to 1,960 min | US$10.19 |
| D-21 golden clips | about 35 min | US$0.18 |
| D-21 two real recordings, C2 and C3 | 20 to 240 min | US$0.10 to US$1.25 |
| **Total** | | **about US$14 to US$15** |

Each full repeat of the long run adds about US$10.20. US$60 is about 192 hours, so the runaway stop is far above the plan. The US$200 credit covers about 640 hours in total. The runner checks the stop before each request, using its own ledger file, and prints expected and actual spend.

## Code Examples

### The amended guard (all insert cases in Pattern 4 executed)

```sql
CREATE TRIGGER IF NOT EXISTS no_double_submit BEFORE INSERT ON provider_request
WHEN NEW.state = 'UPLOADING' AND (
  EXISTS (SELECT 1 FROM provider_request p
    WHERE p.payloadKey = NEW.payloadKey AND p.deviceId = NEW.deviceId
      AND (p.state IN ('UPLOADING','SENT','DONE')
        OR (p.state = 'LOST' AND p.id IS NOT NEW.resubmitOfId
            AND NOT EXISTS (SELECT 1 FROM provider_request q
                            WHERE q.resubmitOfId = p.id
                              AND (q.state <> 'FAILED' OR q.httpStatus = 504))))))
BEGIN SELECT RAISE(ABORT, 'no-double-submit: this audio was already sent'); END;

CREATE TRIGGER IF NOT EXISTS no_auto_resend_twice BEFORE INSERT ON provider_request
WHEN NEW.state = 'UPLOADING' AND (
  EXISTS (SELECT 1 FROM provider_request p WHERE p.id = NEW.resubmitOfId
          AND p.resubmitOfId IS NOT NULL AND p.agreedAtMs IS NULL)
  OR (NEW.resubmitOfId IS NULL AND EXISTS (SELECT 1 FROM provider_request p
      WHERE p.payloadKey = NEW.payloadKey AND p.deviceId = NEW.deviceId
        AND (p.resubmitOfId IS NOT NULL OR p.httpStatus = 504)))
  OR EXISTS (SELECT 1 FROM provider_request q WHERE q.resubmitOfId = NEW.resubmitOfId
             AND (q.state <> 'FAILED' OR q.httpStatus = 504)))
BEGIN SELECT RAISE(ABORT, 'no-double-submit: this part was already sent again'); END;
```

**Corrected 2026-12-29 (plan check, second pass).** This block is the only copy of the SQL; every other file cites it. (The state test right after each `WHEN` is the later change described below.) As first written, both statements asked only for a child that is not `FAILED`. That was wrong in two ways, both executed in SQLite: after `LOST`, a re-send that ended in 504 and the user's tap, the agreed send was refused, so "Try again anyway" could never work for that part; and with no tap a third send that named the first row again was accepted (504 then 504, also with a re-planned key each time; `LOST` then 504; and a second send after one tap). The two changes: in `no_double_submit` a re-send counts as made when it is not `FAILED` or is `FAILED` with 504, and `no_auto_resend_twice` has a third condition that refuses a row whose named row already has such a child. A trigger is created `IF NOT EXISTS` and may never be dropped, so this text must be final before `2.json` is on main.

**Amended 2026-12-29 (after 03-01, before the freeze).** Both statements now judge only a row that arrives as `UPLOADING`. A restore (Phase 5) and a merge (Phase 8) insert rows in their final state, and `LOST` may have become `DONE` since (D-01). The history "x0 lost, x1 sent again naming x0, then x0's late answer" was refused at x1. Executed in SQLite with the real columns and foreign keys: of the 4,313 different histories that six steps of lost, 504, 503, broken upload, answered, tap and late answer can leave, the earlier text refused 474 when their rows were inserted again in order and in final state, and this text refuses none; live, no send that the rule allows is refused, and a second send beside an `UPLOADING`, `SENT` or `DONE` row still is.

- **Brackets.** The second statement has three conditions joined by `OR`. The state test stands in front of a bracket around all three; without the bracket it would limit the first one only.
- **What the state test costs.** A row that arrives in any other state is not judged at all, so nothing but the insert statement itself makes a live send visible to the triggers. 03-CONTRACTS.md C-05 closes this by construction: the one insert that live code can reach writes the word `UPLOADING` itself.
- **Order.** Restored and merged rows go in with the named row (`resubmitOfId`) and the recording first, because both are foreign keys. The triggers need no other order; `decide` does, because "newest" means inserted last (03-CONTRACTS.md C-05), so a device's rows go in as they once did.

Apart from the state test, the first statement differs from D-data.md only by the condition on `q`.

### Upload body

```kotlin
class HeldUpload(private val bytes: ByteArray, private val markSent: suspend () -> Unit) :
    OutgoingContent.WriteChannelContent() {
    override val contentLength get() = bytes.size.toLong()
    override val contentType = ContentType.parse("audio/ogg")
    override suspend fun writeTo(channel: ByteWriteChannel) {
        val head = maxOf(0, bytes.size - 65_536)
        channel.writeFully(bytes, 0, head)
        channel.flush()
        markSent()                      // SENT is committed before the last block can leave
        channel.writeFully(bytes, head, bytes.size)
    }
}
```

A file shorter than 64 KB sends nothing before `SENT`, which is still correct. If `markSent` throws, the body stays incomplete and the row stays `UPLOADING`.

### Guard for the new audience (inside `HttpClients.check`)

```kotlin
Audience.DEEPGRAM_LISTEN -> host == "api.deepgram.com"      // name is the planner's
// after the host check:
if (a == Audience.DEEPGRAM_LISTEN &&
    (request.method != HttpMethod.Post || url.encodedPath != "/v1/listen" ||
        url.parameters["mip_opt_out"] != "true" || request.body is OutgoingContent.ByteArrayContent)
) throw HttpGuardViolation("listen-shape")
```

Refusing `ByteArrayContent` here turns "always stream" into a check instead of a habit. The guard itself was not compiled this session.

## State of the Art

| Old | Current | Impact |
|---|---|---|
| `diarize=true` | `diarize_model=v2` | The old flag is deprecated and always means v1 |
| `keywords` | `keyterm` on Nova-3 | Phase 4 |
| `androidx.compose.ui.test.runComposeUiTest` | `…ui.test.v2.runComposeUiTest` | The old one is deprecated in 1.13; new tests use v2, as `ConfirmDialogFocusTest` does |
| `MediaSession.Callback.onConnect` | `onConnectAsync` | Use the async form |

## Assumptions Log

| # | Claim | Section | Risk if wrong |
|---|---|---|---|
| A1 | Deepgram accepts the rebuilt Ogg and reports its length within 0.1 s | Pattern 5 | S-5 stops the tracer |
| A2 | A cut upload costs nothing | Pitfall 3 | Copy only; the rule stands |
| A3 | An HTTP/2 connection behaves like the tested HTTP/1.1 one | Pattern 2 | One hidden re-send; low, source read |
| A4 | Spliced voice samples help the speaker model | D-08 | S-3 decides |
| A5 | MP3 frame and reservoir details | Pattern 5 | Only if MP3 splitting is needed |
| A6 | `v2` speakers work for every pinned language | Deepgram table | 400 for that language; map to "couldn't read" |
| A7 | A custom Media3 chain keeps the position right | Pattern 7 | T-14 on the Fold |

## Open Questions (RESOLVED)

1. **`agreedAtMs`, or another place for the tap?** D-11 does not list the column. Recommendation: add it; decide before `2.json` freezes. **RESOLVED:** the column is in schema v2 (03-CONTRACTS.md #c-02-schema, #c-05-ledger).
2. **A cap on 5xx re-sends** (Pitfall 2). Recommendation: count complete uploads that ended in 5xx for one key and stop at 3. D-06 says "retry with backoff" and gives no number. **RESOLVED:** `MAX_COMPLETE_5XX = 3` (#c-05-ledger).
3. **D-18's numbers against the stock processor.** Recommendation: the shared `SilenceRule`, which keeps D-18 as written. **RESOLVED:** the shared `SilenceRule` (#c-11-player).
4. **D-01 calls every HTTP error `FAILED`, so a 504 is `FAILED`** while also "maybe charged". This file follows that and treats 504 by its status. Storing it as `LOST` would be simpler, but changes a locked table. **RESOLVED:** a 504 stays `FAILED` and is treated by its status (#c-05-ledger, #c-06-http).
5. **P-3 and P-4** still await the operator. **RESOLVED for planning:** both are built on the working assumptions of 03-CONTEXT.md; P-4 lives in 03-18 alone, P-3 changes nothing. The answers themselves stay with the operator and are asked in the plan return.

## Environment Availability

| Dependency | Needed for | Available | Fallback |
|---|---|---|---|
| JDK 21 (Homebrew) through `scripts/gw` | Build, tests | yes | — |
| Android SDK, `adb` under `/opt/homebrew/share/android-commandlinetools` | Fold runs | SDK yes; `adb` not on PATH | Set PATH as in 02-12-PARTIAL.md |
| ffmpeg, ffprobe, uv, gh, sqlite3 | Fixtures, evidence | yes | — |
| opusenc, opusinfo | — | no | Not needed |
| Fold connected by USB | T-14, T-18, load time | operator session | None; bundle into one session |
| Deepgram key in the Keychain | S-2 to S-5, proofs | not checked (never read) | Operator enters it |
| Emulator or device in CI | Android device tests | **no such lane** | Unit tests in CI, the rest on the Fold |

## Validation Architecture

### Test framework

| Property | Value |
|---|---|
| Framework | kotlin-test, coroutines-test, Compose `v2.runComposeUiTest`, Room `MigrationTestHelper`, AndroidJUnitRunner on the Fold, stdlib asserts for `scripts/test_*.py` |
| Config | In each `build.gradle.kts`; no separate file |
| Quick run | `JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw :shared:jvmTest --tests '<filter>'` |
| Full suite | CI on the pull request: `./gradlew check :androidApp:assembleDebug` and the `desktop-macos` job |

**Lanes.** **L** = local, hidden, no window or sound. **CI** = window, focus and audio tests, never on the operator's Mac. **Fold** = one bundled device session. **$** = real spend, run through the ledger. All rows also run in CI except Fold and $.

### Requirement and contract to test map

`S` stands for `scripts/gw :shared:jvmTest --tests`. All test classes are new (Wave 0) unless marked "extend".

| Req | Contract | Behaviour | Command | Lane |
|---|---|---|---|---|
| STT-01 | T-01 | Kill before and after each state write; requests equal parts | `S '*TranscribeCrashTest*'` | L |
| STT-01 | T-02 | The sequence in Pattern 4, counts read from rows | `S '*TranscribeResendTest*'` | L |
| STT-01 | T-03 | 15 s wait, drop, 408, 503: one request each, real engine | `S '*DeepgramUploadEngineTest*'` | L |
| STT-01 | T-04 | Bytes received at `SENT` below Content-Length; body over 1 MB | same class | L |
| STT-01 | T-05 | Malformed 200 stays `DONE`; retry sends nothing | `S '*TranscribeOutcomeTest*'` | L |
| STT-01 | T-06 | Every insert case in Pattern 4, live; the restore cases in final state; deletes and paid-row changes refused; again after migration | `S '*ProviderRequestTriggerTest*' --tests '*NoDeleteTriggerTest*'` (extend) | L |
| STT-01 | T-13 | 21 old recordings: 0 requests; confirm: 21; 36-hour guard; Fold default | `S '*AutoTranscribeTest*'` | L |
| STT-01 | T-16 | Hanging request, both directions, other Plaud account | `S '*TwoLaneTest*'` | L |
| STT-01 | T-17 | Sentinels for text, name, edit, answer, request id | `S '*PrivacyLogTest*'` (extend) | L |
| STT-02 | T-12 | Whole or absent; migration 1 to 2; generated class has no `DROP` | `S '*MigrationTest*'` (extend) `--tests '*AssemblyTest*'` | L |
| STT-02 | — | Line rule: mixed speakers, overlapping, backward and empty words | `S '*LineRuleTest*'` | L |
| STT-04 | T-11 | Rename reaches every line; kept by a new run | `S '*SpeakerNameTest*'` | L |
| STT-06 | T-11 | New words, borders and order; undo restores bytes | `S '*RerunEditsTest*'` | L |
| STT-07 | T-11 | Edit, find, replace all, one undo; Devanagari marks | `S '*FindReplaceTest*'` | L |
| STT-11 | T-07 | Core packets equal the source once; seams with and without gaps | `S '*OggRebuildTest*' --tests '*SeamTest*'` | L |
| STT-11 | T-08 | Random span lists, **with gaps between CORE spans** | `S '*TimeMapPropertyTest*'` | L |
| STT-11 | — | Synthetic 30 hours against the fake, kill at every state | `S '*ThirtyHourTest*'` | L |
| STT-11 | T-10 | Quiet planted lines are present | proof runner | $ |
| STT-12 | T-09 | Fake renumbers speakers per request | `S '*MatchSpeakersTest*'` | L |
| STT-12 | T-09 | Repeat labelled the same for 95% of word time | proof runner | $ |
| UI-01 | T-14 | Rule on samples: quiet speech kept, pauses shortened | `S '*SilenceRuleTest*'` | L |
| UI-01 | T-14 | Mac position after skips, 1x and 2x | `scripts/gw :desktopApp:jvmTest --tests '*SkipSilence*'` | CI |
| UI-01 | T-14 | Android position and foreign-controller refusal | device suite `*SkipSilenceTest*` | Fold |
| UI-01 | T-15 | Tap lands on the word in English, Hindi, mixed; never starts sound | `S '*TranscriptTapUiTest*'` | L |
| UI-01 | T-15 | Typing never drives the player; Cmd+F, Cmd+Z | `S '*TranscriptKeysUiTest*'` | CI |
| UI-01 | T-18 | 0 recompositions in 100 position updates | `S '*TranscriptListUiTest*'` | L |
| UI-01 | T-18 | Seeded 30-hour transcript: scroll, jump, load time | manual, numbers recorded | Fold |
| UI-03 | — | `TranscriptState` derived for every row of D-19; two runs give one row | `S '*TranscriptStateTest*' --tests '*LibraryQueryTest*'` (extend) | L |
| Criterion 1 | — | D-21 part 1: within 1.0 point of 31.12% | gated desktop task, then `eval.py score` | $ |

### Sampling rate

- **Per task:** the task's own filter, plus `bash scripts/no-delete-scan.sh`.
- **Per wave:** `scripts/gw :shared:jvmTest` hidden, `:androidApp:testDebugUnitTest` if Android changed, then push and read CI.
- **Phase gate:** CI green on the head commit, the $ evidence files, and the one Fold session. No task may wait more than about 4 minutes inside an agent.

### Wave 0 gaps

- [ ] `FakeDeepgram` in `JT/fakes/`: streaming body, byte count, renumbering, kill, drop, any status
- [ ] A synthetic long Ogg generator in test code (nothing large committed; every tracked fixture needs a `SHA256SUMS` line)
- [ ] `MigrationTest` table and index lists extended for v2
- [ ] A seeded 30-hour transcript builder, shared by the UI test and the Fold run
- [ ] The proof runner as an operator-only Gradle task, following `driveSpike` (desktopApp/build.gradle.kts), never part of `check`

## Security Domain

`security_enforcement` is on, ASVS level 1, blocking on high.

| ASVS category | Applies | Control |
|---|---|---|
| V2 Authentication | No new login | The user's own Deepgram key |
| V3 Session management | No | — |
| V4 Access control | Yes | The custom media command is offered to and accepted from our own package only |
| V5 Input validation | Yes | Deepgram's answer and imported audio are untrusted: size limits, tolerant JSON, clamped times, existing Ogg limits |
| V6 Cryptography | Storage only | Existing Keychain and Keystore; SHA-256 from the JDK |

| Threat | STRIDE | Mitigation | Check |
|---|---|---|---|
| Key leaks through a header error text (`IllegalArgumentException` can contain it) | Information disclosure | Log the class only, as `KeyTestClient` does (:45-49); trim on read | `PrivacyLogTest` |
| Text, names, ids or URL in logs | Information disclosure | D-20 list; `toString()` overrides | `PrivacyLogTest` sentinels |
| Audio sent to another host, or without the opt-out | Information disclosure | New audience guard, no redirects | `HttpGuardTest` (extend) |
| Another app switches playback behaviour | Tampering | Package check at connect and at the command | Fold suite |
| Repeated paid requests | Denial of service on the user's credit | Triggers, 36-hour guard, runner stop | T-02, T-06, T-13 |
| Hostile or huge answer | Denial of service | Store first, then parse with limits; a failure is `API_CHANGED`, never a crash loop | T-05 |
| Raw answers at rest | Information disclosure | Same protection as the audio beside them; no list query reads them; Phase 5 must decide how they are backed up | Review |
| Proof files in the public repository | Information disclosure | Numbers only; privacy scan in CI | `scripts/privacy-scan.sh` |

## Project Constraints (from CLAUDE.md)

- Two platforms, one shared codebase: the Fold and an Apple Silicon Mac. The product name comes from `APP_NAME` only.
- Audio and transcripts stay on the user's devices; nothing goes to a MarkX server. No `drive` scope beyond what Phase 2 set.
- Kotlin, Room 3 with the bundled driver, Ktor and stable versions only.
- Nothing is ever deleted: the scan and the triggers are gates.
- Production-stress mandate: run the proof named, never a subset; never change a test to fit a bug; no "complete" without CI green on the remote; no invented numbers.
- CI is the verdict here and is free; do not skip or batch runs to save money. Never `--no-verify`, never `core.hooksPath`.
- At most two phases open. Plans at most 50 KB each; a contract two plans share lives once in `03-CONTRACTS.md`.
- Operator's standing wishes: build first, polish later; no new recordings; one bundled device session; local tests hidden, window and focus tests on CI only.

## Sources

### Primary (HIGH)
- Repository at eb69be0 (files and lines cited in place); amended CONTEXT at 6f68481
- Scratch runs of 2026-12-29: schema and migration; upload on the real engine; Ogg rebuild and 30-hour reader; lost-answer sequence; trigger matrix
- Cached artifacts: room3 3.0.3, ktor 3.6.2, okhttp 5.5.1, Compose 1.13.0; Media3 1.11.1, Ktor and OkHttp source at their tags
- Phase 1 evidence `G2-stt.md`; cached answers (structure and counts only)

### Secondary (MEDIUM), read through a page summariser
- developers.deepgram.com: `/reference/speech-to-text/listen-pre-recorded`, `/docs/pre-recorded-audio`, `/docs/errors`, `/docs/diarization`, `/docs/models-languages-overview`, `/docs/multilingual-code-switching`, `/docs/tagging`, `/docs/using-logs-usage`, `/reference/manage/requests/get`, `/reference/manage/requests/list`, `/reference/api-rate-limits`, `/guides/deep-dives/working-with-roles`; deepgram.com/pricing
- RFC 7845; archive.org item metadata (read directly); developer.android.com lazy lists

### Tertiary (LOW)
- MP3 frame details (A5), from general knowledge

## Metadata

- **Standard stack:** HIGH, nothing new, all resolved locally
- **Architecture:** HIGH for the money path and schema, MEDIUM for joining and matching (designed, not run), LOW for Android skip silence
- **Pitfalls:** HIGH, read or reproduced
- **Not run:** any Deepgram call, any device or window test, any audio download, the full test suite

**Deferred with STT-13:** no silence detector, no sound-level interface, and Concentus stays in `desktopApp`. For whoever builds it later: as a plain Java module it compiled and packaged for both apps in a scratch build.

**Valid until:** 2027-01-28 for the code findings; re-read Deepgram's pages before pinning languages or prices.
