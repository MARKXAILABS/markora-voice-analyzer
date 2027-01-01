# Phase 3 — provider, job and long audio (specialist resolution)

Slice: D-01..D-10, D-13, D-20, D-21. Written 2026-12-28 against main at b862e7d. Design only; nothing was built and no
Deepgram API call was made. Paths are relative to the repo root. `CM` = `shared/src/commonMain/kotlin/com/markxailabs/markora`,
`JC` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora`.

## 0. Facts the design rests on

### 0.1 Deepgram and Google, read in public documentation today

| # | Fact | Status |
|---|---|---|
| F1 | Without `callback`, `POST /v1/listen` is synchronous: the transcript is the HTTP response body. | READ (reference/speech-to-text/listen-pre-recorded) |
| F2 | With `callback=URL`, Deepgram "will immediately respond with a `request_id` before processing your audio asynchronously", then sends the result to the URL. Up to 10 retries, 30 s apart, on a non-2xx reply. Ports 80, 443, 8080 and 8443 only. | READ (docs/callback) |
| F3 | `callback_method=put` makes Deepgram PUT the result instead of POSTing it. | READ (docs/callback; API reference, enum, default POST) |
| F4 | A request **can be looked up by id, but its transcript cannot**: `GET /v1/projects/{id}/requests/{request_id}` documents status code, completion time, duration, features, tags and `usd`. No transcript field is documented. | READ (reference/manage/requests/get). No other result-retrieval endpoint found in the pages read. |
| F5 | No idempotency key is documented. | READ, by absence, in the API reference. |
| F6 | Limits: 2 GB per file; processing over 10 minutes returns `504`. No audio-duration limit is stated. | READ (docs/pre-recorded-audio, "Limits") |
| F7 | Concurrency for Nova-3 pre-recorded: 50 per project on the rate-limit page, 100 on the pre-recorded page. The pages disagree; we use 1. | READ |
| F8 | An upload cut before the whole body arrives gives `422` "Unable to read the entire client request." | READ (docs/errors). Whether it is billed: NOT stated. |
| F9 | Ogg and Opus are both on the supported-format list, with advice to test a small sample. | READ. That Plaud's grouped two-stream Ogg decodes there: NOT known. |
| F10 | Speakers are numbered per response, from 0. The docs promise **nothing** about numbers matching between two requests. | READ, by absence. Treat as unstable. |
| F11 | Price, pay as you go, pre-recorded: Nova-3 multilingual $0.0052/min, monolingual $0.0043/min, keyterms +$0.0013/min. The separate diarization charge is listed for **streaming** only. Billed per second, no rounding, silence included. | READ (pricing page and its structured data). The visible table defaults to the streaming tab ($0.0058): do not copy that number. |
| F12 | Whether a request is billed when the client disconnects, or on a 5xx/504: NOT stated. Only a request logged "Lost" is documented as free. | READ (docs/using-logs-usage) for "Lost"; the rest COULD NOT be found |
| F13 | With `mip_opt_out=true`, data is "retained only for the duration necessary to process the request". | READ (Model Improvement Partnership page) |
| F14 | `extra=KEY:VALUE` is echoed back in `metadata.extra`. | READ (docs/extra-metadata) |
| F15 | A Google Drive resumable session URI accepts the whole file in one `PUT` with only `Content-Length`. It expires after one week. Google's own sample sends no `Authorization` header on that PUT. | READ (Drive API, "Upload file data") |
| F16 | Drive files can carry searchable private `appProperties`, 124 bytes per key plus value. | READ (Drive API, "custom file properties") |

### 0.2 Measured or read here

- **M1. One hour in the default setting is slower than assumed.** Phase 1's harness cached one 3,600 s file
  (`~/MarkoraGolden/cache`, `wall_s`): **C2 (our default) 287.4 s**; C3, the same file about 50 s later, 49.7 s. Both
  uploaded the same 115 MB WAV, so upload does not explain the gap. One sample each. A 1-hour chunk therefore has about
  2x margin under the 10-minute limit, not 10x. G2 still says PROCESSING-TIME is unavailable: that line is stale.
- **M2. Size of the raw answer:** 3.7 MB per audio hour, 0.51 MB gzipped (30 cached public clips over 200 s).
  30 hours is about 110 MB raw, about 15 MB gzipped.
- **M3. Plaud audio:** Ogg/Opus, 15.36 MB per hour (G1-ingest.md `audio.mb_per_hour`; sc1-mac.md container facts), so
  30 hours is about 461 MB.
- **M4. Plaud's Ogg holds a second, non-audio stream** starting `PLAUD.AI` (JC/audio/OggDemux.kt:8-14).
- **M5. Stray speaker labels happen:** the cached C2 hour has several labels with 0 to 2 s of speech.
- **M6. Traps in the existing job code:**
  1. A second `JobRunner` with other handlers would claim every due job and end the unknown kinds as FAILED, because
     `due()` has no kind filter (JobRunner.kt:63, :120-121; JobDao.kt:80-85).
  2. Every timer wake runs a full Plaud sync first (AppGraph.kt `armNextWake` → `wake(TIMER)` → `runOnce` → `syncOnce`),
     so polling for a result through it would hammer Plaud.
  3. `runDue` waits for its whole batch (JobRunner.kt:65-67), so a 30-hour transcription would block new downloads.
  4. `attempt` never resets on progress (JobRunner.kt:93-97): the 11th counted retry ends FAILED, even with 25 good
     chunks in between.
- **M7. HTTP traps:** Ktor 3.6.2's OkHttp engine sets `retryOnConnectionFailure(true)` (OkHttpConfig.kt, tag 3.6.2).
  Streamed bodies are one-shot there (`StreamRequestBody.isOneShot() = true`), in-memory bodies are not.
  `HttpClients` installs no timeout plugin (HttpClients.kt:33-38), so OkHttp's 10 s default read timeout would apply.

### 0.3 The consequence

**A synchronous request cannot meet success criterion 2.** If the app dies after the upload and before the reply (up to
about 5 minutes per hour of audio, M1), the transcript is gone, the request is probably billed, and nothing can fetch it
(F4). "Resume the same provider job" needs somewhere for the answer to land while the app is dead. The brief says no such
place exists. One does, without a server: **the user's own Drive** (F3 + F15).

## 1. Decisions

### D-01 — Surviving an app kill

**Selected:** a *Drive mailbox*, on top of a direct request that also works alone.

Per chunk, when Drive is connected:
1. Create a Drive resumable upload session for `<APP_NAME>/Raw transcripts/<chunkKey first 16>.json` with
   `appProperties = {k: <chunkKey>}`. The name holds no title and no recording id.
2. `POST /v1/listen?<canonical query>&extra=k:<chunkKey>&callback=<session URI>&callback_method=put`, audio streamed.
3. Deepgram replies at once with a `request_id`, and later PUTs the JSON straight into the user's Drive.
4. The app, alive or relaunched, finds the file by `appProperties` and downloads it.

Without Drive, the same call without `callback` reads the JSON from the response. Both paths feed one `store(raw)`.

Chunk states, in a new table `stt_chunk`:

| State | Written | On relaunch it means |
|---|---|---|
| `PLANNED` | with the chunk's spans and key, before any network | nothing sent: submit |
| `UPLOADING` | before the first byte | the last block never left: safe to resubmit |
| `SENT` | **before the last 64 KB block is released** | maybe accepted and billed: never resubmit silently |
| `ACCEPTED` | on `200 {request_id}` (mailbox only) | billed job running: look in the mailbox |
| `STORED` | same transaction as the raw answer | paid and kept: never send again |
| `LOST` | mailbox still empty 30 min after `sentAtMs`; or a direct request died in `SENT` | ask the user |

Holding back the last block is the central trick: `UPLOADING` proves Deepgram never had a complete file (F8), so
automatic resubmission is safe. Everything later is treated as money spent. The 30 minutes cover 10 min of processing
(F6) plus 10 retries at 30 s (F2), doubled. If Drive is unreachable or needs reconnecting, the chunk keeps waiting and
is not `LOST`.

One `TRANSCRIBE` job per transcription run. Handler loop: next chunk → look up (D-02) → submit → `WaitRemote`.
Runner changes, all small, each closing a trap in M6:
- `due`, `nextWakeAt` take the runner's kinds; transcription gets its own `JobRunner` and timer that never triggers a
  Plaud sync;
- `Retry` gains `madeProgress: Boolean = false`, which restarts `attempt` at 1.

Mailbox poll: 15 s, 30 s, then every 60 s while the app lives; on Android the existing 30-minute worker otherwise.

**Gate: spike S-1 runs before anything depends on the mailbox** (section 3). If it fails, ship the direct path, and
success criterion 2 must be reworded by the operator; it must not be marked met.

**Rationale:** F2 to F5; a request id alone cannot recover a transcript. PROJECT.md "Privacy" allows transcripts in "the
user's own Drive". Drive sign-in exists on both devices and a Drive file was imported on each (sc2-import.md:49, :66).
`drive.file` covers files the app creates. The spike result "a: NOT-VISIBLE" (drive-spike.md) concerned files the *user*
uploaded, so it does not settle this case. The job table is already the scheduler of record (JobRunner.kt:40-46).

Two earlier texts are touched and need the operator's yes (OQ-1): PROJECT.md's "sent straight to Deepgram" decision
rests on "callbacks need a public URL", and Phase 2 made Drive read-only (02-CONTEXT.md D-18, T-11).

Rejected: a tunnel or relay (that is a server); fetching the result by `request_id` (F4); a foreground service (reduces
kills, cannot survive one); S3 presigned URLs (a new account for the user).

**Claude's discretion:** poll intervals, table and column names (D-11 owns the final shape), Drive folder wording.

### D-02 — What marks audio as already paid for

**Selected:** the content key
`chunkKey = sha256(audioSha256 | spans | canonical query | cutterVersion)`, UNIQUE in `stt_chunk`. `callback`,
`callback_method` and `extra` are transport and stay out of the key. Before every submission, in this order:
1. local `STORED` row with this key → use it;
2. Drive file with `appProperties.k = chunkKey` → download, store, use it;
3. only then submit.

Asking again with the same settings rebuilds from the stored answer and costs nothing. Different settings make a new key
and show the price first. A `duplicateOfId` recording has the same `audioSha256`, so it is never paid for twice.

**Rationale:** Phase 1's harness already keys on audio hash plus parameters (01-CONTEXT.md D-14). `audioSha256` is
immutable by trigger (02-CONTRACTS.md C-03). Keying on the recording id would miss duplicates and mix settings.

**Claude's discretion:** serialisation of spans, provided a pinned test vector freezes it.

### D-03 — What is uploaded, and on which network

**Selected:**
- **Ogg/Opus:** always send a rebuilt single-stream Opus file (D-07), even for one chunk. Packets are copied, never
  re-encoded. `Content-Type: audio/ogg`.
- **Other formats:** send the vault file as is, up to **110 minutes** and 2 GB. Longer ones fail with "This file type
  can't be split yet". This is a real limit, stated on screen.
- Any network, no Wi-Fi setting. Uploads stream from disk; nothing is loaded whole.

**Rationale:** rebuilding drops Plaud's private `PLAUD.AI` stream, which Deepgram does not need and which already broke
Android's readers (M4); it also gives long and short recordings one path. 15 MB per hour (M3) does not justify a network
setting; the worker already accepts any network (WakeWorker.kt:77). 110 minutes is about 9 minutes of processing at M1's
slow rate, so it is the most that could pass; a 504 is handled in D-06.

**Correction to the brief's assumption:** Plaud files are not all Ogg. The Phase 2 count on the Mac is 17 Ogg and **3
MP3** from Plaud (sc2-import.md:15-16). Nothing here says where the MP3s come from or how long they are. If a Plaud MP3
over 110 minutes exists or is possible, MP3 splitting moves into this phase; the plan's first task is to count MP3s
by length (count and longest duration only).

**Claude's discretion:** how MP3 would be split, if that count shows it is needed.

### D-04 — Which device transcribes

**Selected:** one per-device setting, "Transcribe new recordings on this device". **Mac on, Fold off.** It controls
spending only. Both devices run the same job; with it off, the handler does D-02 steps 1 and 2 and then waits
("Waiting for your Mac"). So the Fold picks up the Mac's paid results from Drive and rebuilds the same transcript for
nothing. On the Fold, "Transcribe here" on a recording overrides it, with the price and "Your Mac may already be doing
this".

**Rationale:** recording ids and audio hashes match across devices (02-CONTEXT.md D-09) and chunk planning is
deterministic, so the Fold computes the same keys. This is D-02's lookup and no extra sync code. The Mac holds long jobs
better: Android gets about 9 minutes per wake (WakeWorker.kt:70). Success criterion 4 needs a transcript on Android too.
Edits and speaker names still do not travel until Phase 8.

Depends on S-1 showing that a file created through the Mac's OAuth client is visible to the Android client. If not, the
Fold transcribes only on request and pays again, and the button says so.

**Claude's discretion:** where the setting sits; wording.

### D-05 — Automatic or confirmed

**Selected:**
- **New recordings** (discovered after the feature was first enabled on this device): automatic.
- **Already in the library:** never automatic. One card: "N recordings, H hours, about $X. Transcribe all / Choose /
  Not now". About 21 recordings; the card computes the real hours.
- **Runaway guard:** automatic submissions stop at **$5 estimated in any 24 hours** (about 16 hours of audio) and the
  rest show "Needs your OK · about $X". A 30-hour recording (about $9.40) therefore always asks once.

Estimate = seconds sent / 60 × $0.0052 (`multi`) or $0.0043 (one language), labelled "about". One Kotlin constant each.

**Rationale:** success criterion 1 asks for automatic on *new* recordings. The guard is one sum over `stt_chunk` and
protects against a sync fault that rediscovers the library. The real cost meter is Phase 4 (ROADMAP Phase 4, SC-5).

**Claude's discretion:** card placement; the $5 is a constant, not a setting.

### D-06 — Retries and what the user sees

**Selected:** the class depends on whether money may be spent, not only on the status code.

| Event | Class | User sees |
|---|---|---|
| I/O error in `PLANNED` or `UPLOADING` | retry, existing backoff | "Waiting for connection" |
| I/O error in `SENT`, mailbox on | wait for the mailbox | "Transcribing" |
| I/O error or kill in `SENT`, direct path | `LOST` | "Interrupted. Trying again may cost about $X" + button |
| 408, 422, 429, 500, 502, 503 | retry; 429 pauses the whole kind | "Waiting to retry" |
| 504 (direct), or `LOST` on a chunk that was `ACCEPTED` | split the chunk in half **once**, after the user agrees | "This part took too long" + price |
| 401, 403 | blocked until the key changes | "Deepgram key rejected" → Settings |
| 402 | blocked, retried only by the user | "Deepgram credit used up" |
| 400, 413, 415 | failed | "Deepgram couldn't read this audio" |
| 200 with an unreadable body | raw answer stored first, then failed; **never resubmitted** | "Unexpected answer from Deepgram" |
| key missing | waits | "Add a Deepgram key" |

"Try again" keeps every `STORED` chunk and shows progress as "Part 7 of 31". Raw error bodies are never shown.

**Rationale:** billing after a disconnect or a 504 is undocumented (F12), so the safe reading is "maybe charged" and the
user decides. New `JobErrorKind` values: `NO_CREDIT`, `BAD_AUDIO`, `RESULT_LOST`, `NEEDS_OK`. The column is text
(Entities.kt:179), so no migration is needed for them. `unblockIfSpace` only touches `DISK_FULL` (JobDao.kt:145-150), so
the new blocked jobs stay put.

**Claude's discretion:** exact copy (D-19 owns the badge).

### D-07 — Cutting long Opus audio

**Selected:** one function, `OpusCutter.write(reader, spans, out)`, in `JC/audio/`. A **span** is
`(outStartMs, srcStartMs, lengthMs, role)` with role `ANCHOR`, `OVERLAP` or `CORE`. It copies whole Opus packets into a
new single-stream Ogg file: original `OpusHead`, fresh `OpusTags`, new page sequence, granules and CRCs, EOS at the end.
The span list is stored with the chunk and is the only time map: `src = srcStart + (t - outStart)`.

- Recordings up to **60 min**: one chunk, one span.
- Longer: cores of **55 min**, each preceded by **2 min** of overlap, plus at most 3 min of anchors (D-08), so no upload
  exceeds 60 min. 30 hours gives 33 chunks. A last core under 5 min joins the previous chunk.
- Chunks go **one at a time**: chunk n+1's anchors come from chunk n's answer.

**De-duplicating the overlap:** pick one seam and never compare text. In the middle minute of the overlap, find the
longest stretch where neither answer has a word. Words whose midpoint is before the seam come from chunk n, the rest from
chunk n+1. With no common gap of at least 300 ms, the seam is the exact middle. Both copies stay in the raw answers.

**Rationale:** the pieces exist: page index, packet iterator, packet duration and CRC (OggOpusReader.kt:118, :290, :318).
Opus packets are independent enough to cut without re-encoding; a decoder settles within about 80 ms, which falls inside
overlap or silence. The seam sits a minute from either file edge, where recognition is weakest. Matching repeated text
fails on "yes, yes, yes" and on Hinglish spelled two ways. 55 + 2 + 3 minutes keeps M1's 2x margin.

**Risk to plan for:** `OggOpusReader`'s constructor reads and checks the whole file and keeps one object per page
(OggOpusReader.kt:39-77). At 30 hours that is 461 MB and, at 360 ms per page (the Plaud-shaped fixture's layout), about
300,000 page objects, repeated for each chunk if reopened. Keep the reader open across a run and measure heap on the Fold.

**Claude's discretion:** page size, class layout; whether chunks go to a `staging/*.part` file or stream directly
(`Content-Length` must be known first: packet sizes give it).

### D-08 — The same speaker across chunks

**Selected:** overlap voting plus **anchor clips**.

Overlap alone cannot meet the criterion: someone silent in those 2 minutes gets a new number when they speak again. So
each chunk after the first starts with a short reel of the voices known so far:
- one anchor per known speaker who has under 10 s in the overlap; 15 s each, at most 12 speakers (3 min, about $0.016);
- an anchor is 1 to 3 stretches where only that speaker talks, cut at word gaps, highest `speaker_confidence`;
- chosen the first time the speaker has enough clean speech and **never replaced**, so identity cannot drift by hour 30.

Mapping: for each local label, add up seconds of agreement with each known speaker over anchors and overlap.
- At least 5 s and at least 60% for one speaker → that speaker. Several local labels may map to one (this heals splits).
- Otherwise → a new speaker, continuing the numbering.
- Anchor words are dropped from the transcript; their spans have role `ANCHOR`.

**When matching fails**, the recording gets an extra "Speaker N", never a wrong merge, and the words are untouched. The
fix is manual: renaming a speaker to an existing name offers "Same person?" and merges the two for display. The run
records `unmatchedLabels` as a count.

**Rationale:** F10; no voice-print library is in v1 (CLAUDE.md puts sherpa-onnx later, and STT-08 is v2). It reuses the
D-07 cutter, so it is a different span list and nothing more. A wrong merge is worse than a split: a split is visible
and one tap to fix. The 5 s floor comes from M5.

**This is the least proven idea here.** Spike S-3 decides; if anchors confuse the diarizer, fall back to overlap only,
and success criterion 3's "same label in hour 1 and hour 30" is then not guaranteed and must be reported so.

**Claude's discretion:** thresholds, tuned on S-3 data and then frozen as constants.

### D-09 — Trimming silence before upload

**Selected:** **not in this phase.** Ship the span list, which already is the time map, so trimming later is a different
list with no change to storage or seeking.

**Rationale:** at $0.31 per hour, trimming a third of a 1-hour recording saves about 10 cents, and about $3 on a 30-hour
one. Against that: quiet or distant speech cut before upload is missing from the transcript with no sign of it, which
breaks the core value of an accurate transcript with no lost audio. It also needs a decoder in the shared code: Concentus is
desktop-only (OggOpusReader.kt:216-218), so Android would need a second detector to tune. Skip-silence in the player
(D-18) does not need it: gaps between Deepgram's words give the silent stretches for free.

STT-13 is mapped to Phase 3 in REQUIREMENTS.md:28 and marked "operator to review". Dropping it is the operator's call
(OQ-2). No success criterion of Phase 3 mentions trimming.

If the operator wants it anyway: only gaps over 60 s, keep 2 s at each side, only on recordings over 2 hours, default off.

**Claude's discretion:** none.

### D-10 — The 30-hour proof

**Selected:** two layers.

1. **CI, free:** a synthetic 30-hour Plaud-shaped Ogg (generated packets) against a fake Deepgram that returns
   deterministic words from source time and *renumbers speakers at random per request*. Asserts the chunk count, no gap
   or repeat at any seam, monotonic times to the last second, and stable speakers. Kill injected at every state in D-01.
2. **One real run on the Mac:** LibriVox, *Crime and Punishment* (Version 4, Dramatic Reading), public domain, archive.org
   item `crimeandpunishment_1911_librivox`: a cast of readers, 42 files, **21.3 hours, 615 MB** (64 kbps MP3). Join, then
   **append the first 8.7 hours again** to reach 30. Encode once to the Plaud shape (16 kHz mono Opus, 32 kbps, second
   stream, as in tools/make-plaud-shape-fixture.sh). Import it through the normal importer.

Repeating the opening gives ground truth for free: hours 21.3 to 30 hold the same voices as hours 0 to 8.7, so the
speaker map must agree between them.

Pass: 33 of 33 chunks `STORED`; no 504; last word within 60 s of the end of speech; times never go backwards; at least
95% of word-seconds in the repeated part carry the same speaker as in the original part; one forced kill during a chunk
with the request count in Deepgram's log equal to the chunk count. Run the first 3 hours as a gate (about $1), then all.

**Cost:** 30 hours $9.36, plus up to 9% for overlap and anchors: **about $10**, from the credit. Phase 1's cap was $5
(01-CONTEXT.md D-33), so this needs a new cap (OQ-3). Tell the operator source and size before downloading, as agreed.

**What it cannot prove:** accuracy on Plaud's microphone; Hindi or Hinglish; speaker matching in noise, distance or
overlapping talk (studio readings are easy); that Plaud's own 30-hour file has the same page layout; long silences; the
Fold doing it alone. The criterion says "a real 30-hour recording": record this as the operator's substitution of
2026-12-28, not as the literal criterion.

**Claude's discretion:** another LibriVox dramatic reading of similar length if this one proves unsuitable.

### D-13 — Keeping Deepgram's raw answer

**Selected:** yes, always, byte for byte, gzipped, as a BLOB in its own table `stt_raw(chunkKey PK, gz, sizeBytes)`,
written in the **same transaction** that sets `STORED`. Insert-only, with a no-delete trigger like the other two. Never
loaded by list or transcript queries. The Drive copy, when there is one, is left in place.

Transcript rows are always derived: raw answers + spans + speaker map → rows. A parser, seam or matching fix re-derives
without paying.

**Rationale:** 01-CONTEXT.md D-12 locks "store Deepgram output verbatim". 0.5 MB per hour (M2) is about 3% of the audio.
One transaction means "paid" and "kept" can never disagree, with no fsync ordering and no new file writer for the
no-delete scan to allow. The `extra` value is echoed in the body (F14), so each answer names its own chunk.

**Claude's discretion:** table name, gzip level.

### D-20 — Key, HTTP audience, logs

**Selected:**
- Key entry and test stay as they are (ProviderKeys.kt, KeyTestClient.kt); saving a key wakes the transcription runner.
- New `Audience.DEEPGRAM_LISTEN`: host `api.deepgram.com`, method POST, path exactly `/v1/listen`; anything else throws.
  `PROVIDER_TEST` stays separate, so a key test can never spend.
- This client only: `HttpTimeout` with a 60 s connect and 15 min socket timeout (the reply on the direct path can take
  minutes, M1), and the body always streamed, so OkHttp cannot replay a paid POST (M7). A test pins "one connection
  failure = one request".
- `GOOGLE_DRIVE` gains one write: creating the upload session. The trash and DELETE guards are unchanged.
- The canonical query is one constant, a test pins it to G2-stt.md:1, and `mip_opt_out=true` cannot be removed.
- **May be logged:** chunk index and count, state, HTTP status, audio seconds, bytes, wall ms, estimated cents, word and
  speaker counts, error word.
- **Never:** the key, the callback/session URI (it is a write credential), the request URL, `request_id`, `chunkKey`,
  recording id, any transcript text, speaker names, key terms, raw error bodies. `PrivacyLogTest` gets a sentinel for the
  transcript text, the session URI and the request id.

Known and accepted: Deepgram's request record has a `callback` field (F4), so the session URI is stored there. It can
write one file, once, and expires in a week (F15).

**Rationale:** HttpClients.kt:20-41 is the one factory; 02-CONTRACTS.md C-08 sets the log rule; F13 for retention.

**Claude's discretion:** enum name, sentinel names.

### D-21 — Accuracy re-check

**Selected:** two checks, no new recordings.

1. **The app matches Phase 1:** a `--stt-check <dir>` switch on the desktop app, modelled on `--audio-check`, runs the 7
   golden clips through the real job and writes the raw answers in the harness's cache layout; `eval.py score` grades
   them. Pass: pooled strict WER within 1 point of C2's 33.72% (G2-stt.md, POOLED decision). About 35 min, $0.18.
2. **Two real recordings, from those already in the library:** the operator picks one mostly Hinglish and one with two or
   more speakers, and a 5-minute window in each. Both windows are transcribed with C2 and C3. **The operator corrects the
   text in the app's own transcript editor** while listening; the corrected text is the reference, the raw answer the
   hypothesis. A machine draft pulls the corrector toward itself, so one window starts from C2's text and the other from
   C3's. The 01-CONTEXT.md D-11 rule decides; a changed default is recorded.

Everything stays on the Mac under the private folder; the agent sees numbers only. The repo gets WER, clip length and the
verdict.

**Rationale:** ROADMAP Phase 3 SC-1 requires both halves; 01-CONTEXT.md D-07 set the validity limit. Correcting in the
editor doubles as the operator's test of D-16. Plaud's own transcript is no substitute: it is machine output, and D-08 of
Phase 2 rules out fetching it. Ten minutes over two clips detects a clear loser, not a 1-point difference; say so.

**Claude's discretion:** export format; also running C4 for a few cents.

## 2. Trust contracts

| # | A later plan must prove | How |
|---|---|---|
| T-01 | No chunk is sent twice without the user's tap | Fake Deepgram counts requests; process killed before and after each state write; count = chunks |
| T-02 | `UPLOADING` implies the server never had the whole body | Fake server records bytes received at each kill; never the full length |
| T-03 | A relaunch collects the answer of the same job | Real run on the Mac: kill after `ACCEPTED`, relaunch; one request in Deepgram's log, transcript complete |
| T-04 | `STORED` if and only if the raw answer exists | Crash injection around the transaction; SQL check |
| T-05 | Cutting loses and repeats nothing | Cut a fixture, map packets back through spans; core packets equal the source bytes exactly once |
| T-06 | Times map to the original within one packet (20 ms) | Property test over random spans |
| T-07 | Seams neither drop nor double a word | Fake answers with shifted times, with and without gaps |
| T-08 | Speakers survive random renumbering and silence in the overlap | Fake renumbers per request; one speaker absent from every overlap |
| T-09 | Automatic spend stops at the guard; the old library is never sent unasked | Runner test with 21 old and 20 new recordings |
| T-10 | Transcription never fails or delays downloads, and polling never syncs Plaud | Two runners on one database; count Plaud calls |
| T-11 | Nothing private is logged | `PrivacyLogTest` with the new sentinels |
| T-12 | A paid POST is never replayed by the HTTP layer | Server drops the connection after the body; one request seen |
| T-13 | Schema v2 migrates from the frozen v1 with data intact | `MigrationTest` + schema-freeze check |

## 3. Spikes, before the plans that depend on them

All use the operator's key from the Keychain, public audio only; about $3 together (S-3 is most of it).

- **S-1 Drive mailbox (blocks D-01, D-04).** Does Deepgram accept a Drive session URI as `callback` with `put`? Does Google
  accept that PUT (a `Content-Length` is needed)? Is the body identical in shape to the direct answer? Can the app then
  find it by `appProperties`, from the Mac client **and** the Android client?
- **S-2 Billing (sets the wording in D-06).** Cut one upload halfway, drop one direct request after the body; read `usd`
  for both in Deepgram's request log.
- **S-3 Anchors (blocks D-08).** Three hours of the D-10 audio, with and without anchors; compare speaker agreement.
- **S-4 Speed.** 60 minutes with C2, three times. If any run passes 7 minutes, cut the core to 30 min.
- **S-5 Format.** A cut Plaud-shaped file is accepted, and its reported duration matches ours within 0.1 s.

## 4. Canonical references

- JC/jobs/JobRunner.kt:22-34, :47-149 · CM/db/JobDao.kt:28-62, :80-105, :145-150 · CM/db/Entities.kt:152-184
- JC/app/AppGraph.kt: `jobRunner`, `wake`, `armNextWake`, `runOnce`
- JC/vault/DownloadJob.kt:48-169 (the handler pattern to follow)
- JC/net/HttpClients.kt:20-92 · JC/settings/KeyTestClient.kt:29-76 · CM/settings/ProviderKeys.kt:9-12
- JC/audio/OggOpusReader.kt:39-152, :290-322 · JC/audio/OggDemux.kt:22-41
- JC/drive/DriveClient.kt:50-150 · CM/drive/DriveAuth.kt
- androidApp WakeWorker.kt:30-91 · scripts/no-delete-scan.sh:1-36 · scripts/no-delete-allowlist.txt
- 02-CONTRACTS.md C-03, C-04, C-05, C-08, C-14, C-16 · G2-stt.md:1 and the summary lines after the per-clip table
- tools/stt-eval/eval.py `transcribe`, `score`, `cache_file` · tools/make-plaud-shape-fixture.sh
- developers.deepgram.com: /docs/callback, /docs/pre-recorded-audio, /docs/errors, /docs/diarization, /docs/extra-metadata,
  /docs/using-logs-usage, /reference/manage/requests/get, /reference/api-rate-limits · deepgram.com/pricing ·
  developers.google.com/workspace/drive/api/guides/manage-uploads and /properties

## 5. Open questions for the operator

Checked against CLAUDE.md, ROADMAP, REQUIREMENTS, PROJECT, both CONTEXT files and 02-CONTRACTS: none decides these.

- **OQ-1.** May Deepgram put each finished transcript directly into your own Google Drive? It is the only way found, without a
  server, to survive a kill without paying twice. Recommended: yes. If no, criterion 2 must be reworded to "at most one
  part of up to an hour (about $0.31) may be charged again, and only after you tap".
- **OQ-2.** Drop silence trimming (STT-13) from Phase 3? Recommended: yes. It was marked for your review.
- **OQ-3.** Approve up to **$25** of Deepgram credit for this phase's proofs (30-hour run about $10, spikes and re-checks
  about $3.50, the rest for one repeat of the long run)?
- **OQ-4 (time, not a decision).** The accuracy re-check needs you to correct two 5-minute windows by ear.
