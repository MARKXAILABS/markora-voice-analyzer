# Phase 3 (Transcription): SPINE resolution, D-01 to D-23

Author: Software Architect (spine). Date: 2026-12-28. Tree read: `gsd/phase-03-transcription` = main `b862e7d`.
Path prefixes: `CM/` = `shared/src/commonMain/kotlin/com/markxailabs/markora/`, `JC/` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/`, `DM/` = `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/`, `AM/` = `androidApp/src/main/kotlin/com/markxailabs/markora/`.
Deepgram claims marked [DG] were read on its public docs or pricing page on 2026-12-28. Anything I could not check says UNVERIFIED.

---

## 0. The design in one page

**One sentence:** the paid Deepgram answer is the permanent record; everything the user sees is built from it plus two small user ledgers (speaker names, text edits).

```
audio_blob (Phase 2, immutable)
   | plan next chunk (persisted BEFORE sending)
   v
stt_chunk   = the money ledger: PLANNED -> SENDING -> SENT -> PAID(raw answer, immutable)
   |                                                   |
   | speaker votes (time overlap)                      | TranscriptBuilder (pure function, free to re-run)
   v                                                   v
speaker (per recording, name + HLC)  <---------  transcript (one row per run) -- segment (lines + packed words)
                                                       ^
transcript_edit (per recording, by audio time) --------+
```

Five decisions carry the rest:

1. **Paid = a stored answer.** A chunk is paid for exactly when its `stt_chunk` row is `PAID` and holds the raw response, written in one transaction. No separate flag can disagree with it (same reasoning as "Safe is derived", 02-CONTEXT D-13). This one table answers D-02, D-07 (persisted plan) and D-13.
2. **One splice list per chunk.** An upload is an ordered list of source-audio spans: speaker samples, overlap, body, with long silences left out. The same list builds the upload, maps times back, and says which spans prove who is speaking. It answers D-07, D-08 and D-09 together.
3. **One speaker matcher.** "Which known speaker is this cluster?" is answered by overlap in audio time. Chunk to chunk (D-08) and old run to new run (D-12) use the same function.
4. **Runs are never replaced.** Re-transcription adds a `transcript` row. The active one is the ready run with the newest `activatedHlc`. No row is removed, so the no-delete gate (scripts/no-delete-scan.sh) needs no exception.
5. **Edits belong to audio time, not to a row.** That is the only anchor that survives a different model, different line breaks and different word counts.

**Five existing-code traps the plans must cover** (all found by reading the source):

| # | Trap | Evidence | Consequence if missed |
|---|---|---|---|
| X1 | No HTTP timeout is configured anywhere, and OkHttp 5.5.1's default read timeout is 10 s | JC/net/HttpClients.kt:33-38 installs no `HttpTimeout`; default read from the `okhttp-jvm-5.5.1` class file | Deepgram stays silent while it works. Every long request is abandoned after 10 s, after it is paid for |
| X2 | OkHttp may resend a request itself after a connection failure, a 408 or a 503, unless the body is one-shot | `RetryAndFollowUpInterceptor` checks `isOneShot()`; Ktor's `StreamRequestBody.isOneShot()` returns true, but a plain `ByteArray` body does not go through it | A silent second charge that the ledger never sees |
| X3 | `JobDao.due()` returns every kind, and a runner with no handler for a kind marks the job FAILED | CM/db/JobDao.kt:85, JC/jobs/JobRunner.kt:119-121 | A second runner would fail all the downloads |
| X4 | A wake holds one mutex until `runDue()` returns, and skips all jobs when the Plaud account differs | JC/app/AppGraph.kt:111, :127-136, :195-198 | A 30-hour transcription blocks sync and downloads for an hour; a Plaud sign-in problem stops transcription |
| X5 | `requeueIfNotSafe` only requeues recordings that are NOT safe | CM/db/JobDao.kt:62 and its WHERE clause | A failed transcription (always of a safe recording) could never be retried through `enqueue` |

---

## A. Provider and jobs

### D-01 How a request survives an app kill

**Selected:** direct synchronous requests, one chunk in flight per recording, with a write-ahead ledger. State the limit honestly instead of claiming the impossible.

- Order for each chunk: (1) persist the row `PLANNED` with its splice list; (2) `SENDING` just before the first byte; (3) `SENT` when the last body byte is handed to the socket; (4) read the whole response into memory; (5) one transaction writes the gzipped bytes and `PAID`, **before any parsing**.
- After a kill or a lost connection:

| Row state found | Meaning | Action |
|---|---|---|
| `PAID` | Have the answer | Use it. Never sent again |
| `PLANNED`, `SENDING` | Deepgram never had the whole file | Send. An incomplete upload is rejected as 422 [DG errors page]; that it is not billed is UNVERIFIED but follows from "billed per second of processed audio" [DG] |
| `SENT` with no answer | **Ambiguous: probably charged, and the text is lost** | Resend once automatically (`sendCount` = 2). A second loss of the same chunk ends as `FAILED / RESPONSE_LOST` and waits for a tap, with the possible charge named |

- **What cannot be promised.** ROADMAP Phase 3 criterion 2 says relaunch "resumes the same provider job, with no second submission and no second charge". For the one chunk in flight that is impossible with direct requests: "Deepgram does not store transcripts, so the API response is the only opportunity to retrieve the transcript" [DG pre-recorded page]. Its request log returns status, duration and price, not text [DG manage/requests]. True for every finished chunk; for the one in flight the worst case is one chunk, at most about US$0.31. This needs the operator's OK as a criterion wording change (Open question 1).
- New audience `DEEPGRAM_STT`: host `api.deepgram.com`, POST `/v1/listen` only, and the guard refuses a request without `mip_opt_out=true`. It installs Ktor `HttpTimeout` with socket and request timeouts of 11 minutes (Deepgram gives up at 10 [DG]). The body is always a streamed `OutgoingContent` with a known length, never a `ByteArray` (X1, X2).
- **A separate lane.** `JobDao.due`, `nextWakeAt` and `JobRunner` take a set of kinds. `AppGraph` gets a second `JobRunner` with its own mutex for `TRANSCRIBE`, at most 2 recordings in parallel, so a new short note does not wait behind a 30-hour file. It is not gated on the Plaud account. `wakeAndWait` waits for both lanes, so Android's worker keeps its time (X3, X4).
- **Android background.** The worker stops waiting at 9 minutes (AM/work/WakeWorker.kt:70). Phase 1 measured 287.4 s wall for one hour of audio with C2, upload included (G2-stt.md:843). So in a background wake no new chunk starts with under 6 minutes left. Foreground has no such limit. No foreground service in this phase (02-CONTEXT D-30; its timeout test is Phase 8 criterion 3).

**Rationale:** the ledger is the Phase 2 commit-order idea applied to money: a crash can only make us look "not paid", never lose something paid that we already hold. Splitting `SENDING` from `SENT` shrinks the ambiguous window to processing time only.

**Rejected:** a callback into Google Drive. Deepgram supports `callback_method=put` [DG], and a Drive resumable session URI takes PUTs for a week [Google docs], so the answer could land in the user's own Drive with no server. It is the only design I found that meets criterion 2 literally. But it breaks "Drive is read-only" (02-CONTEXT T-11), makes transcription depend on Drive sign-in, and nobody has tested the pairing. Recorded as the upgrade path once Phase 5 owns Drive writes.

**Claude's discretion:** exact timeouts; the background gate value; whether startup frees leases left by a dead process at once instead of after 5 minutes (safe, since each device runs one process, T-14).

### D-02 What marks audio as already paid for

**Selected:** an `stt_chunk` row in state `PAID`. Its primary key is derived, so the same work always finds the same row:

`id = sha256(audioSha256 | paramsKey | planVersion | chunkIndex)`, where `paramsKey = sha256(canonical query string)` (sorted, exactly as sent).

- Keyed on the **audio hash**, not the recording: two recordings with identical bytes (`duplicateOfId`) share one payment, and a rebuilt job row loses nothing.
- `uploadSha256` is stored when the body is built. A resend must produce the same hash; a mismatch is a bug and stops the job instead of paying.
- Trigger `stt_chunk_paid_immutable`: once `PAID`, `state`, `response`, `spliceJson` and the key columns can never change. Trigger `no_delete_stt_chunk`. Both join the existing list (JC/db/VaultDbFactory.kt:26-39).
- `planVersion` is a constant in code. A better chunk planner later applies to new audio only; it never makes old audio look unpaid, because a finished `transcript` row records the version it used.

**Rationale:** derived state cannot drift; the job table stays a scheduler, not a money record (job rows are requeued and reset, CM/db/JobDao.kt:62).

**Claude's discretion:** column order; text or blob form of the hash.

### D-03 What is uploaded, and on which network

**Selected:**

- **Ogg/Opus (every Plaud file; container fact in evidence/raw/sc1-mac.md:13):** always repackaged, never re-encoded. The Opus packets are copied into a fresh single-stream Ogg. This also drops Plaud's extra non-audio stream, which already broke Android's readers (JC/audio/OggDemux.kt KDoc), so we never depend on Deepgram tolerating it. One code path for short and long files.
- **MP3, M4A, WAV, Ogg/Vorbis (manual imports):** the original bytes in one request, no trimming, up to **90 minutes**. Beyond that: a clear refusal before any spend, "This file is too long to transcribe in this format". Reason: C2 took 287 s wall per hour of audio, so 2 hours sits at the 10-minute limit.
- The upload is built in memory (about 15 MB per hour, G1-ingest.md:80) and streamed. **No upload file on disk**: `staging/` is swept at startup (JC/app/AppGraph.kt:176), and a new file writer would need a no-delete exception.
- **Any network**, no Wi-Fi-only switch. 15 MB per hour is small, and downloads already run on any network (AM/work/WakeWorker.kt:31, :77).

**Rationale:** 02-CONTEXT D-12 forbids transcoding the stored original; packet copying keeps the audio bit-exact and costs almost no CPU.

**Claude's discretion:** `Content-Type` values. If long non-Opus files turn up in real use, the vendored Concentus also has an encoder (`OpusEncoder.java`), so "decode, encode, reuse the Opus path" is the upgrade.

### D-04 Which device transcribes

**Selected:** decide by **where the audio exists**, with one per-device switch.

| Recording source | Which device transcribes it automatically |
|---|---|
| `PLAUD` (both devices hold it) | Only the device whose switch "Transcribe Plaud recordings on this device" is on. **Default: Mac on, Fold off** |
| `IMPORT`, `DRIVE` (only the device that imported it holds it) | That device, whenever it has a Deepgram key |

- On the other device a Plaud recording reads "Not transcribed here" with a **Transcribe** button, and a line that it is a separate charge, with the estimate, if the other device already did it.
- The switch lives in `LocalPrefs` (new `PrefKey`s `AUTO_TRANSCRIBE`, `AUTO_SINCE_MS`; JC/app/LocalPrefs.kt:25). Per device, not synced, no schema.
- Transcript ids are UUIDv7. If both devices do transcribe the same recording, Phase 8 sees two honest runs, not one id with two contents. `stt_chunk` ids are derived (D-02), so a paid answer copied from the other device is recognised and never bought again.

**Rationale:** STT-01 says "never pays twice for the same audio". The devices share nothing until Phase 8 (brief, fact 9), so the only guard now is that one device acts by default. The Mac wins because a lost answer costs money: it has no background limits and a steadier connection. The import row matters: without it, a file shared into the Fold would never be transcribed anywhere.

**What we give up:** the Fold shows no Plaud transcripts by default until Phase 5 or 8 can carry the paid answers across. That is a real daily-use loss, and the operator may prefer to pay twice (Open question 2).

**Claude's discretion:** wording and placement in Settings.

### D-05 Automatic, or confirm first

**Selected:** new recordings go automatically; the existing library asks once.

- Eligible = safe, not a duplicate, allowed by D-04, no transcript yet, and `audio_blob.verifiedAtMs >= AUTO_SINCE_MS`.
- When the switch turns on (or the first Deepgram key is saved on a device where it is on), `AUTO_SINCE_MS = now` and one dialog shows count, hours and estimated cost: "Transcribe all" or "Only new ones". Skipped recordings keep the Transcribe button.
- **One guard:** if a single enqueue pass would exceed **US$10** (about 32 hours), show the same dialog instead. This covers connecting an account with years of history. A single 30-hour recording (about $9.80) stays automatic, as the roadmap requires.
- Estimate = duration x US$0.0052/min for `multi`, $0.0043/min for one language, diarization included [DG pricing]. Labelled an estimate. The spend meter is Phase 4 (SET-05).

**Rationale:** STT-01 and criterion 1 say "each **new** recording"; nothing authorises spending on the back catalogue unasked.

**Claude's discretion:** dialog copy; a snackbar when the total is under US$0.50.

### D-06 Retry rules and what the user sees

**Selected:** reuse `JobOutcome` (JC/jobs/JobRunner.kt), one `TRANSCRIBE` job per run (`dedupeKey` = transcript id), created in the same transaction as its `transcript` row.

| Event | Outcome | User sees |
|---|---|---|
| Offline, connection fails before `SENT` | `Retry(NETWORK)`, backoff | "Waiting for network" |
| Answer lost after `SENT` | One automatic resend, then `Failed(RESPONSE_LOST)` | "The answer was lost. Trying again may charge about $0.31 again." + Try again |
| 429 | `RateLimited` (pauses the kind) | "Queued" |
| 5xx, 504 | `Retry(HTTP_5XX)` | "Trying again at 14:32" |
| No key, 401, 403 | `WaitRemote(AUTH)`; saving a key wakes it | "Add your Deepgram key" / "Deepgram refused the key" |
| 402 | `WaitRemote(NO_CREDIT)`, re-check every 6 h | "Deepgram credit used up" |
| 400, 413, 422 on a complete upload | `Failed(REJECTED_AUDIO)` at once | "Deepgram couldn't read this audio" + Try again |
| 2xx whose body does not parse, or is shorter than the upload | Stored as `PAID`, then `Failed(API_CHANGED)` | "Needs an app update; your paid result is kept" |

- New `JobErrorKind`s: `NO_CREDIT`, `REJECTED_AUDIO`, `RESPONSE_LOST`. Stored by name, no schema change.
- **Attempts reset whenever a chunk becomes `PAID`.** Otherwise a 33-chunk job adds up unrelated hiccups and ends FAILED (JC/jobs/JobRunner.kt:96).
- **Try again** continues from the first unpaid chunk through a new `JobDao.retry(id)` (X5). A failed run never hides an earlier ready one.
- Provider error bodies are never shown or logged (02-CONTEXT D-28).

**Claude's discretion:** copy; backoff constants.

---

## B. Long recordings

### D-07 Cutting a long Opus file

**Selected:** plan one chunk at a time and persist each plan before sending it.

- Up to 60 minutes of kept audio: one chunk, nothing added.
- Longer: body target **55 minutes** of kept audio, cut at the quietest point within +/-2 minutes. Each later chunk starts with the speaker samples (D-08, up to 2 min) and **30 s of overlap**. Total upload stays under 60 minutes.
- Chunks run **in order**, because chunk k+1's samples come from chunk k's answer.
- `spliceJson`: ordered `{kind: SAMPLE|OVERLAP|BODY, srcStartMs, srcEndMs, speakerId?}`. Upload times follow by adding up lengths. Cuts fall on packet boundaries (20 ms on typical files).
- **Stitching:** in the overlap, cut at the longest gap between words of the earlier chunk. Words with a midpoint before the cut come from the earlier chunk, the rest from the later one. Words inside `SAMPLE` spans are never shown.
- 30 hours is about 33 chunks. Extra audio is at most 32 x 2.5 min = 80 min (4.4%, about US$0.42).
- New code: a small Ogg page writer beside the reader, reusing `OggOpusReader.crc` and `opusPacketSamples` (JC/audio/OggOpusReader.kt:222, :250).

**Rationale:** STT-11 fixes "~1-hour chunks with overlap". 287 s for a measured hour leaves about 2x headroom under 10 minutes; 2-hour chunks would not. In-order sending also caps the D-01 loss at one chunk.

**Trade-off:** 30 hours takes roughly 1 to 3 hours of wall time instead of minutes in parallel. Fine for an unattended job.

**Claude's discretion:** exact targets, all constants under one `planVersion`.

### D-08 Keeping "Speaker 2" the same person

**Selected:** give Deepgram the known voices at the start of every later chunk, then match by time overlap.

- For each known speaker, take their longest clean single-speaker stretches from finished chunks: about 15 s each, minimum 3 s, at most 8 speakers, at most 2 minutes. They are spliced in first.
- **Vote:** each new cluster gets speaking time from `SAMPLE` spans (we know whose they are) and from `OVERLAP` (the earlier chunk already says who spoke). Assign greedily, largest first, when a cluster has at least 2 s and at least 60% of its evidence for one known speaker. No match = a new speaker with the next number.
- One pure function: `matchSpeakers(clusters, knownTimeline): Map<cluster, speakerId>`. D-12 reuses it.

**Rationale:** STT-12 says "matched through the overlap regions". Overlap alone fails the roadmap's own example: someone silent for the 30 s around a boundary gets a new number, and over 32 boundaries that is near certain. Samples make every known voice present in every chunk. They cost no new machinery, because the splice list exists for silence trimming anyway.

**Risk, stated plainly:** I have not seen evidence of how Deepgram's v2 diarizer treats spliced samples. Test it in the 3-hour stage of D-10 before the 30-hour run. **Kill rule:** under 95% of speaking time correctly labelled across chunks, and not better than overlap only, means drop the samples and use a 2-minute overlap. The splice format does not change.

**Claude's discretion:** thresholds; sample selection.

### D-09 Trimming silence and mapping times back

**Selected:** leave out only silent runs of **30 s or longer**, keeping 1 s at each side, on the Opus path only.

- Silent = 20 ms level below **both** -45 dBFS and the local noise floor + 6 dB, for the whole run. When in doubt, keep the audio.
- Trimming is simply "not in the splice list": no re-encoding, and the map back is a lookup in the same list. A word crossing a join is clamped to the span it started in.
- **Opus decoding must work on both platforms.** Concentus lives in `desktopApp` today (THIRD_PARTY.md:14). Move the vendored files into a small plain Java module `:opus` that `:shared` and `:desktopApp` use. They cannot simply move into `jvmCommonMain`: I expect Java sources not to compile in a shared intermediate source set (UNVERIFIED; prove it first). This **amends 02-CONTEXT D-29 and 02-CONTRACTS C-02** ("engines stay in the apps"), and the path exclusions in `scripts/no-delete-scan.sh` and `THIRD_PARTY.md` move too.
- One decoder on both platforms also gives the same plan, so the same paid key, on both devices. MediaCodec on Android would not.
- A fully silent recording sends nothing and finishes as "No speech found".

**Rationale:** STT-13 requires it. Deepgram bills all processed audio, silence included [DG pricing]. The 30 s rule means ordinary meetings are never touched, so the risk is taken only where the saving is real.

**Claude's discretion:** thresholds; decode speed on the Fold must be measured.

### D-10 Proving 30 hours

**Selected:** the operator chose internet audio. Build a file whose speakers we know, so the check is automatic.

- **Material:** LibriVox solo audiobooks (public domain) by 4 different readers, about 10 hours unique, roughly **0.3 GB** at 64 kbps MP3 (computed; confirm per file), plus the 1-hour multi-speaker Hindi conversation file Phase 1 assembled (CC BY 4.0, 01-CONTEXT D-07). AMI would be better, but its host returned 503 today, as in Phase 1.
- **Build:** ffmpeg to one 30-hour mono Opus file at Plaud-like bitrate. Every reader and the conversation appear in hours 1, 10, 20 and 30. Insert about 2 hours of quiet room noise in long stretches, plus a few quiet spoken lines inside them.
- **Stages:** (0) fake Deepgram, 33 chunks, kills at every step, free; (1) real 3-hour file, about US$1, settles D-08; (2) the 30-hour file once, about **US$9 to 10** from the free credit. Answers are kept, so every later builder fix re-runs free.
- **Pass:** every chunk under 600 s; the last word within 5 s of the last spoken audio; no gap over 2 s where the script has speech; at least 95% of speaking time with the right reader; quiet lines present; word times within 200 ms at 20 random points.
- **Fold smoothness:** seed a synthetic 30-hour transcript in a device test and measure frames on the real screen. No second payment.

**Cannot prove:** Plaud's far-field sound, overlapping talkers over a whole day, Hinglish at length, a real 30-hour Plaud download. Audiobook readers are easier to separate than people in a room, so 95% here is necessary, not sufficient. Criterion 3's words "a real 30-hour recording" are met only in this sense, and the evidence file must say so.

**Before any download:** tell the operator source, size and the US$9 to 10. The Phase 1 cap of $5 (01-CONTEXT D-33) covered that harness only, so this spend needs its own go-ahead.

---

## C. Data

### D-11 Table shapes (schema v2)

**Selected:** five new tables, added by one 1-to-2 migration. No v1 column changes. **No word table.**

| Table | Columns | Keys |
|---|---|---|
| `stt_chunk` | `id`, `audioSha256`, `paramsKey`, `params`, `planVersion`, `idx`, `spliceJson`, `uploadMs`, `uploadSha256?`, `state` (PLANNED, SENDING, SENT, PAID), `sendCount`, `sentAtMs?`, `paidAtMs?`, `providerRequestId?`, `response?` (gzip BLOB) | PK `id`; UNIQUE(`audioSha256`,`paramsKey`,`planVersion`,`idx`); FK audio_blob |
| `transcript` | `id` (v7), `recordingId`, `audioSha256`, `paramsKey`, `model`, `language`, `planVersion`, `builderVersion`, `createdAtMs`, `readyAtMs?`, `activatedHlc?` | PK `id`; FK+idx recording, audio_blob |
| `speaker` | `id` (v7), `recordingId`, `ordinal`, `name?`, `nameHlc?` | PK `id`; UNIQUE(`recordingId`,`ordinal`) |
| `segment` | `rowId` INTEGER PK, `transcriptId`, `idx`, `speakerId?`, `startMs`, `endMs`, `text`, `words` | UNIQUE(`transcriptId`,`idx`); FK+idx speaker |
| `transcript_edit` | `id` (v7), `recordingId`, `startMs`, `endMs`, `before`, `after`, `batchId`, `hlc`, `revertedHlc?` | PK `id`; FK+idx recording |

- `segment.text` is what the user sees, edits applied. `words` is a compact string: per word, start offset, duration, and character range in `text`. A tap maps character to word to time.
- One segment = one speaker's utterance; short neighbours by the same speaker merge up to about 15 s, with a hard limit near 30 s or 60 words.
- `segment.rowId` is a stable integer so Phase 6 can attach full-text search. It is device-local. Everything that must travel refers to `(transcriptId, idx)` plus `startMs`.
- `no_delete_*` triggers on all five. All segments and `readyAtMs`/`activatedHlc` land in **one transaction**: a transcript is absent or whole.
- `toString()` of `segment`, `speaker`, `transcript_edit` and `stt_chunk` hides text, names and responses (precedent: CM/db/Entities.kt `RecordingEntity`).

**Rationale:** 30 hours is about 270,000 words (CLAUDE.md, 9,000 per hour) but only about 20,000 lines. Nothing queries single words: the screen needs a line's words when that line is drawn; Phases 4 and 6 need text by line. Lines keep the transcript near 10 MB (estimate) and load in one query.

**Trade-off:** a 30-hour transcript is not visible until its last chunk is done. Accepted: no half-state in the data, and paid chunks are safe either way.

**Claude's discretion:** packing format; Room auto-migration or hand-written, provided `MigrationTest` gets a 1-to-2 case and `2.json` is committed (02-CONTEXT D-15).

### D-12 Edits and names across a re-transcription

**Selected:** both ledgers belong to the **recording**; each new run is built through them.

- **Names:** for each new cluster, `matchSpeakers` votes against the current active transcript's timeline and returns the existing `speaker` row. The name comes along because the row is the same. New people get new rows. Unmatched old rows stay, unused.
- **Edits:** a save compares old and new line text word by word and stores only the changed stretches, as `{startMs, endMs, before, after}`. An inserted word attaches to its neighbour, so every edit covers real audio time.
- **Applying to a run:** in HLC order, words whose midpoint falls in the edit's time range are replaced by `after`. If the new run heard nothing there, `after` is inserted at that time. **The user's text always wins.** Later edits cover earlier ones.
- The new run becomes active when ready. The old run stays and can be chosen again ("Earlier transcripts"), which only writes a new `activatedHlc`.
- Same settings again finds the `PAID` rows and costs nothing; the dialog says so.
- Criterion 5 says "another provider". PROJECT.md:84-85 makes Deepgram the only provider, and STT-06 says "another Deepgram model or language setting". STT-06 is what gets built.

**Rationale:** row ids and character offsets change with every run; audio time does not. Updating and inserting only, so no-delete fact 8 is satisfied without a marker.

**Claude's discretion:** the diff algorithm (a small longest-common-subsequence is enough).

### D-13 Keeping Deepgram's raw answer

**Selected:** yes. The exact response bytes, gzipped, in `stt_chunk.response`, forever.

- It is the paid mark (D-02), the source for rebuilding with a better `builderVersion` at no cost, and the source for undoing an edit.
- Size: a few MB of JSON per hour, a few hundred KB compressed; roughly 10 MB for 30 hours (estimate, measure it). In the database, not a file, so "paid" and "answer" commit together.
- Compression in memory: `GZIPOutputStream(` matches the scan's `[Oo]utputStream` pattern, so use `java.util.zip.Deflater` or register one marker.
- It holds the full conversation: never logged, never in `toString()`.

**Rationale:** the answer cannot be fetched again (D-01), and 01-CONTEXT D-12 says store Deepgram output verbatim.

### D-14 Language choice

**Selected:** no new global setting in this phase. Default stays C2 for every recording.

- **Per recording:** "Transcribe again..." (and "Transcribe..." when there is none) offers *Mixed Hindi + English* (C2), *Hindi*, *English*, and *Other language...* from the Nova-3 list, with Nova-2 only where Nova-3 lacks the language. The dialog shows the cost.
- `language_hint` is sent only with `multi` on Nova-3; elsewhere it is ignored or unsupported [DG]. A language Deepgram does not know returns 400, so the list is a pinned constant.
- The choice is stored on the `transcript` row, not on the recording.
- **Global:** SET-02 is assigned to Phase 4 (REQUIREMENTS.md:191, ROADMAP Phase 4 criterion 4). If D-21 changes the default, that is a one-line constant with recorded evidence.

**Rationale:** G2 found no setting beating C2 by the agreed margin.

---

## D. Screens

### D-15 Transcript view

**Selected:** one lazy list of lines, loaded whole, words unpacked only for visible lines.

- `RecordingDetail` today is a scrolling `Column` (CM/ui/detail/RecordingDetail.kt:268). It becomes a `LazyColumn`: title and metadata as the first item, then one item per segment. The player bar stays pinned (:283).
- Load all segments without `words` (about 20,000 small rows at 30 h). No paging library. `ponytail:` whole-list load is fine to about 50 h; page by `idx` if it ever is not.
- **Current line:** binary search of `positionMs` over segment starts, wrapped so only a change of line recomposes. Android ticks every 250 ms (AM/player/AndroidPlayer.kt:25). Shown by a start rail plus weight 600, the existing SELECTED language (02-UI-SPEC "State Languages"), never colour alone.
- **Tap a word** = `player.seekTo(word.startMs)`. Playing stays playing, paused stays paused. If this recording is not loaded (`IDLE`, RecordingDetail.kt:225-228), load it first, then seek. Uses only existing Player members.
- **Follow:** the list follows playback until the user scrolls; then a "Back to current line" button appears.
- Each line shows time and speaker name (name only when the speaker changes). Mac gets a scrollbar. `RecordingRoute.atMs` (CM/app/Routes.kt) opens at a moment, as reserved.
- A transcript is shown even when the audio cannot play here.

**Claude's discretion:** line layout within the measured-interface rules; Fold inner-screen width.

### D-16 Editing and find-and-replace

**Selected:** edit one line at a time; find over the loaded text.

- Tap means seek, so editing is explicit: a line menu ("Edit text", "Rename speaker", "Copy") by long press on Android and right-click or a hover button on the Mac, plus a keyboard path. The line becomes a text field with "Save text" / "Keep text". Save applies D-12 and updates that segment in the same transaction.
- **Find bar** (overflow item, Cmd+F): match count, previous/next, "Replace", "Replace all". Plain text, case-insensitive, no regular expressions.
- Replace all writes one edit per changed stretch with a shared `batchId`; the snackbar says "Replaced 14" with Undo. Undo sets `revertedHlc` and rebuilds the affected lines from the raw answer.
- Search runs in Kotlin over the loaded list; full-text search is Phase 6.
- A match across two lines is not found. Known limit.

### D-17 Speaker rename

**Selected:** tap a speaker's name, type, save. One `speaker` row changes, and every line updates because lines hold `speakerId`.

- Default label "Speaker {ordinal}", numbered by first appearance. Clearing the name returns to it.
- `nameHlc` is written, as for titles (CM/db/RecordingDao.kt:130).
- Two speakers may share a name; that is the workaround for one person split in two. Merging or reassigning single lines is not required by STT-04 and is not built.
- Voice identity across recordings is STT-08, later.

### D-18 Skip silence and speed

**Selected:** speed already ships on both players (D-22 of Phase 2; `SPEED_PRESETS`, CM/player/Player.kt). Skip silence is one shared rule in common code, using the transcript, **with no change to the Player interface**.

- While playing with the switch on: if the position is in a gap of **3 s or more** between words, `seekTo(nextWord.startMs - 300)`.
- Off by default, remembered per device. Shown only when a transcript exists. A transcript with no words disables it.
- Lives beside the speed button.

**Rationale:** T-10 allows adding members, but Android would need ExoPlayer's own silence skipping and the Mac a second, hand-written one, with different results. Word gaps give the same behaviour on both, and one test.

**Trade-off:** it skips "no words", so laughter, music or speech Deepgram missed can be skipped too. That is why it is off by default with a 3 s threshold. The label may need to be "Skip pauses"; measure the wording.

### D-19 Showing the state

**Selected:** a second badge beside Safe, derived like the first, never stored. `VaultState` is untouched.

`deriveTranscriptState(...)` in commonMain, first match wins:

| State | Word |
|---|---|
| a ready transcript exists, no newer run | "Transcribed" (quietest), or "No speech found" |
| job RUNNING | "Transcribing", or "Transcribing 3 of 33" when long |
| WAITING_REMOTE, AUTH | "Needs Deepgram key" |
| WAITING_REMOTE, NO_CREDIT | "Out of credit" |
| FAILED | "Transcription failed" + "Try again" |
| QUEUED | "Queued" |
| safe, no job | "Not transcribed" (+ Transcribe) |
| not safe | no badge; the vault badge already explains |

- `job.progressDone/progressTotal` count chunks.
- A failed re-run on top of a ready transcript shows "Transcribed" in the library and the failure in the detail.
- The library query (CM/db/RecordingDao.kt:160-170) joins the newest transcript and its job. Join through `transcript.id`, since the dedupe key is no longer the recording id.
- `StateFilter` gains "Not transcribed" and "Failed". Glyph plus word always (02-CONTEXT D-13).

**Rationale:** UI-03. Audio safety and transcription are separate facts; one merged badge would hide "Safe" the moment something else happens.

### D-22 Notype-style voice note

**Selected:** its own small phase **directly after Phase 3**, not inside it.

- Phase 3 already proves money safety, 30-hour handling and a new screen. A microphone adds permissions on both platforms, an audio recorder, a capture screen and a crash rule for unsaved speech, none of which serves Phase 3's criteria.
- **It reuses:** `Importer` to `IMPORT` recording to automatic transcription on that device (D-04's second row exists partly for this) to transcript view. No schema change.
- **Scope to confirm then:** quick note into the library only. Notype itself types into whatever app is focused; that is a different product, with accessibility permissions.
- MIT credit in `THIRD_PARTY.md`; ideas only.
- It needs a ROADMAP entry, which the operator confirms, and the two-open-phases cap applies: Phase 2's UAT must close first.

### D-23 "Clean" view

**Selected:** not in Phase 3. It stays STT-09, in the v1.x backlog (ROADMAP "Later"), so this is already decided.

- Most of the benefit is already there: with `filler_words` unset, Deepgram strips "uh" and "um" itself, and the option covers English only [DG]. C2 does not set it.
- So the "exact" transcript is already lightly cleaned. Do not label it "verbatim" in the UI.
- Hindi fillers and tidy sentences need an LLM pass; the natural moment is with Phase 4's correction pass (STT-05).
- Nothing blocks it later: the raw answer and word times are kept.

---

## E. Keys, privacy, accuracy

### D-20 Key entry, test, logs

**Selected:** Phase 2's key screen and free test stay as they are (`GET /v1/projects`, JC/settings/KeyTestClient.kt). Added:

- Saving a working Deepgram key triggers the D-05 dialog and wakes jobs waiting on AUTH.
- "Limited" (403 on the free test) still counts as usable; the first real request decides.
- `DEEPGRAM_STT` is separate from `PROVIDER_TEST`, so the test can never reach the billable path.
- Log only: chunk index and count, seconds, bytes, HTTP status, wall time, error word. Never text, names, the query's free-text values, provider bodies, request ids or project ids. The existing sentinel tests gain transcript text, speaker name and edit text.
- The key is typed by the operator (01-CONTEXT D-31). No agent handles it.

### D-21 Re-checking accuracy

**Selected:** two checks, one small operator task.

1. **App equals harness (no operator work):** the app's real transcription handler, driven by a gated command-line runner, transcribes the Phase 1 golden clips. Pass: pooled script-neutral error within 1.0 point of C2's 31.12% (G2-stt.md, POOLED decision). About US$0.20.
2. **Real recordings:** the operator picks 2 existing recordings, one mostly Hinglish. A 5-minute excerpt of each is transcribed with C2 and C3 (about $0.10).
   - The operator corrects the text while listening. To avoid favouring one setting, excerpt A starts from the C2 draft and B from the C3 draft.
   - Scored by the existing harness and Phase 1's rule: C3 replaces C2 only if it wins by more than 2 points with CER agreeing. Otherwise C2 stays. The verdict is recorded either way.
   - Files stay outside the repository; evidence holds numbers only.
   - Operator time: my estimate is 30 to 60 minutes. Bundle it with the other device asks at the end.

**Limits to print beside the result:** two excerpts are weak evidence, and corrected drafts flatter the model that wrote them.

---

## F. How the answers fit (consistency checks)

| Pair | Why it holds |
|---|---|
| D-02 with D-11, D-13 | Same row, same transaction. "Paid but no answer" and "answer but not paid" are not representable |
| D-07 with D-08, D-09, D-11 | One splice list builds the upload, removes silence, maps times, marks sample spans. `segment` stores source-audio times only, so no screen knows chunks exist |
| D-08 with D-12 | One matcher; the "known timeline" is either the previous chunks or the previous run |
| D-12 with no-delete | Only inserts, plus updates to `segment`, `speaker`, `transcript`, `transcript_edit.revertedHlc` |
| D-04 with Phase 8 | Derived chunk ids merge by equality; v7 run ids coexist; names and edits carry HLCs |
| D-15, D-18 with the frozen Player | Only `state`, `load`, `seekTo` are used. No interface change at all |
| D-05 with D-10 | The US$10 guard sits just above one 30-hour recording |
| D-06 with D-07 | Attempts reset per paid chunk, so long jobs are not punished for length |

---

## G. Trust contracts

| # | Contract | Proof |
|---|---|---|
| T-01 | A `PAID` chunk is never sent again | Fake Deepgram counts submissions; kill at every step of every chunk; each chunk paid once, and at most one extra send, only for a chunk killed in `SENT` |
| T-02 | Bytes are stored before they are parsed | Malformed 200 leaves a `PAID` row and a failed job; retry sends nothing |
| T-03 | No hidden resend, no early timeout | Local server on the **real OkHttp engine** (MockEngine cannot show this): (a) waits 15 s, succeeds; (b) drops the connection after the body, exactly one request seen; (c) returns 408 and 503, one request each |
| T-04 | Paid rows cannot change or vanish | Trigger tests, repeated after migration; no-delete scan stays green with its self-test |
| T-05 | Times map back exactly | Property test over random splice lists; synthetic Opus with tones at known times, within 40 ms |
| T-06 | Trimming never drops speech | Quiet speech planted in long silence is kept, in fixtures and in D-10 |
| T-07 | Same speaker, same label | D-10 ground truth, at least 95% of speaking time |
| T-08 | Names and edits survive a re-run | Fake second answer with different words, breaks and cluster numbers; every edit and name still present |
| T-09 | A transcript is whole or absent | Kill during the final transaction; no partial segments visible |
| T-10 | Player interface unchanged | `Player.kt` has no diff in the phase |
| T-11 | Transcription does not block sync or downloads | A hanging fake request; a sync and a download finish meanwhile; also with the wrong Plaud account |
| T-12 | Nothing personal in logs | Sentinels for text, name, edit, response |
| T-13 | v1 to v2 keeps every row | `MigrationTest` 1-to-2; `1.json` unchanged; `2.json` committed |
| T-14 | Only the chosen device spends by default | Eligibility test over source x switch x key; Fold default sends nothing for `PLAUD` |
| T-15 | 30 hours is smooth | Frame timing with about 20,000 lines on the Fold and the Mac; numbers in evidence |

---

## H. Build order

1. **Tracer.** One short real recording on the Mac: schema v2, `DEEPGRAM_STT` client with the timeout and one-shot rules (T-03 first), one chunk, raw stored, builder, plain lazy list, tap to seek. First real request with a repackaged Plaud file.
2. **Money safety.** Own job lane, kill tests, outcome table, retry, triggers.
3. **In parallel once 1 is in:** (a) `:opus` module, silence detection, splice planner, stitching, speaker matcher, against the fake; (b) the screen: follow, current line, badges, filters; (c) Settings: switch, first-run dialog, guard.
4. **User ledgers.** Rename, edit, find and replace, undo, re-transcription with language choice.
5. **Fold parity.** Background gate, key flow, device tests. Skip silence on both.
6. **Proof.** 3-hour run (settles D-08), 30-hour run, golden clips, two real recordings, evidence, one bundled operator session.

Steps 1 and 2 come before anything that spends more than cents.

**Requirements served**

| Requirement | Decisions |
|---|---|
| STT-01 | D-01 to D-06, D-20 |
| STT-02 | D-11, D-13 |
| STT-04 | D-17 |
| STT-06 | D-12, D-14 |
| STT-07 | D-16 |
| STT-11 | D-07, D-10 |
| STT-12 | D-08 |
| STT-13 | D-09 |
| UI-01 | D-15, D-18 |
| UI-03 | D-06, D-19 |
| Criterion 1 re-score | D-21 |
| None in this phase | D-22, D-23 |

---

## I. What Phase 3 fixes for later phases

| Phase | Constraint |
|---|---|
| 4 Summaries | Cite `(transcriptId, idx)` plus `startMs`; old runs stay, so citations never dangle. Read `segment.text`, so edits and names are included. A summary records which `transcriptId` it used, to know when it is stale. The trigger is "a transcript became active". The new LLM job kind needs its own lane and must be added to the kind filters (X3). Cost meter reads `stt_chunk` (`uploadMs`, `sendCount`, `paidAtMs`). STT-05 key terms change `paramsKey`, so they apply to new runs only and cost extra per minute [DG]. The LLM correction pass must not write into the user's edit ledger as if the user typed it |
| 5 Backup | Back up `stt_chunk` answers, `speaker` and `transcript_edit`; transcripts can then be rebuilt. This is also the cheapest way to give the Fold the Mac's transcripts. "Drive callback" (D-01) becomes possible here |
| 6 Search | Attach full-text search to `segment.rowId`, filtered to active transcripts. The Latin-folded form (01-CONTEXT D-12) is new data there. A match across two lines needs handling |
| 7 Memory | A person links to `speaker.id`, never to a name string or a Deepgram cluster number |
| 8 Sync | Merge `stt_chunk` by id; `transcript` by union, active = newest HLC; `speaker` and `transcript_edit` by HLC. If both devices transcribed, there are two speaker sets: run the matcher again, do not merge by `ordinal`. `segment` is rebuilt, not synced |

---

## J. Canonical references for the planner

- JC/jobs/JobRunner.kt:15-20, :47-63, :96, :119-121; CM/db/JobDao.kt:28, :62, :85, :95
- JC/app/AppGraph.kt:76, :111-149, :160, :173-198
- JC/net/HttpClients.kt:21, :33-38, :63-71; JC/settings/KeyTestClient.kt
- CM/db/Entities.kt; CM/db/VaultDatabase.kt; CM/db/RecordingDao.kt:160-170; JC/db/VaultDbFactory.kt:26-39; `shared/src/jvmTest/.../db/MigrationTest.kt`
- JC/audio/OggOpusReader.kt:118, :222, :250; JC/audio/OggDemux.kt; DM/player/OpusDecoder.kt; `shared/build.gradle.kts:47-52`
- CM/player/Player.kt; AM/player/AndroidPlayer.kt:25; CM/ui/detail/RecordingDetail.kt:225-228, :268, :283; CM/ui/VaultStateBadge.kt; CM/vault/VaultState.kt; CM/app/Routes.kt
- AM/work/WakeWorker.kt:70, :76; JC/app/LocalPrefs.kt:25
- scripts/no-delete-scan.sh; scripts/no-delete-allowlist.txt; scripts/schema-freeze-check.sh
- 02-CONTRACTS.md C-02, C-03, C-05, C-08, C-10, C-13, C-16; 02-UI-SPEC.md "State Languages", "Vault State Contract", "Recording detail pane"
- G2-stt.md:1, :599, :843; G1-ingest.md:80
- Deepgram docs: pre-recorded-audio, errors, filler-words, multilingual-code-switching, manage/requests; deepgram.com/pricing

---

## K. Open questions

**For the operator** (checked against the governing documents; none of them settles these)

1. **Criterion 2 wording.** Direct requests cannot recover the one chunk in flight when the app is killed. Accept "no finished part is ever sent or charged twice; at most the one part in flight, about US$0.31, may be charged again"? PROJECT.md:85 already chose direct requests with no server, which causes this limit.
2. **Which device spends.** Default: Mac transcribes Plaud recordings, the Fold does not and shows none of those transcripts for now. The alternative is both, at double the Deepgram cost (about US$0.31 more per recorded hour).
3. **US$9 to 10 of Deepgram credit** for the single 30-hour proof run, after a US$1 trial.

**To measure while building**

- Does Deepgram accept the repackaged Opus file? (tracer)
- Does the diarizer benefit from voice samples? (3-hour stage; kill rule in D-08)
- Concentus decode speed on the Fold; raw answer size per hour; Deepgram's own processing time (287 s includes a WAV upload from this Mac).
- Is a request abandoned after `SENT` billed? The request log shows a price per request, so one deliberate cut in the tracer settles it.
- Does `:opus` as a plain Java module work from `jvmCommonMain` on both targets?

**Accepted limits**

- Non-Opus files over 90 minutes are refused.
- No partial view of a long transcript while it is still running.
