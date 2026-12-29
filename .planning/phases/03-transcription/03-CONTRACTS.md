# Phase 3 Contracts: what two or more plans share

Written once here; plans cite the anchor and never copy the text. Authority order: `03-CONTEXT.md` (decisions D-xx, trust contracts T-xx) wins, then this file, then `03-UI-SPEC.md` (looks and copy), then `03-RESEARCH.md`. Contracts named **P2 C-xx** are those of `../02-vault-and-import/02-CONTRACTS.md` and stay in force unless amended here.

Path prefixes in this file only (plans write full paths): `CM/` = `shared/src/commonMain/kotlin/com/markxailabs/markora/` · `JC/` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/` · `JT/` = `shared/src/jvmTest/kotlin/com/markxailabs/markora/` · `DM/` = `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/` · `DT/` = `desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/` · `AM/` = `androidApp/src/main/kotlin/com/markxailabs/markora/`.

<a id="c-01-evidence"></a>
## C-01 Evidence

Directory: `.planning/phases/03-transcription/evidence/`. Capture only with `tools/evidence.sh <file> "<claim>" -- <command>`; read back only with `tools/evidence-block.sh <file> "<claim>"` (last matching block, then `EXIT=<rc>`). P2 C-01 applies: numbers, enum words, durations, status codes and digests only. Never text of a transcript, titles, file names, ids, account names, URLs or keys.

| File (under `evidence/`) | What | Written by |
|---|---|---|
| `raw/s5-format.md` | S-5: rebuilt file accepted, reported length | 03-05 |
| `raw/s2-billing.md`, `raw/s4-speed.md` | S-2 billing cases, S-4 three one-hour runs | 03-08 |
| `raw/s3-speakers.md` | S-3 three hours with and without samples | 03-15 |
| `raw/p4-mp3-count.md` | Plaud MP3 count and longest length only | 03-18 |
| `raw/render.md` | M-01 to M-13 numbers | 03-23 |
| `raw/t18-mac.md` | D-15 budgets on the Mac | 03-38 |
| `raw/proof-30h.md`, `raw/d21-harness.md` | D-10 pass list, D-21 part 1 | 03-20 (start), 03-22 (verdict) |
| `raw/operator-mac.md`, `raw/operator-fold.md`, `raw/d21-real.md` | the one bundled operator session | 03-24 |
| `raw/ci-run.md`, `README.md` | CI on the head; criterion → file → verdict | 03-25 |

- Line 1 of every `raw/*.md` is `VERDICT: GO|NO-GO|PENDING: <one sentence>`. It is a summary, never evidence: a gate parses the captured block.
- Runner output lines are `PROOF <key>: <value>` and `SPEND <run>: expected_usd=<n> ledger_usd=<n> stop_usd=60`. Something only a person observed ends with `(ATTESTED)`.
- A verdict word is never trusted. Where a line carries `met=`, `passed:` or a yes or no that follows from numbers, the gate works it out again from the numbers and the fixed limit of `03-CONTEXT.md`.

<a id="c-02-schema"></a>
## C-02 Schema v2 (D-11, D-13; one-way once `2.json` is on main)

`VaultDatabase` version 2, `autoMigrations = [AutoMigration(from = 1, to = 2)]`, exported to `shared/schemas/com.markxailabs.markora.db.VaultDatabase/2.json`. No v1 table changes; `1.json` stays byte-identical. TEXT ids are UUID v7 (`Ids.newV7()`), enums are stored by `name`, every FK is `RESTRICT` and indexed, every time is original audio time in ms unless the name says otherwise. `?` = nullable.

| Table / class | Columns | Keys and indices |
|---|---|---|
| `transcript` / `TranscriptEntity` | `id` TEXT, `recordingId` TEXT, `audioSha256` TEXT, `deviceId` TEXT, `provider` TEXT (`deepgram`), `model` TEXT, `language` TEXT, `params` TEXT, `createdAtMs` INT, `completedAtMs` INT?, `activeHlc` TEXT? | PK `id`; FK `recordingId`→`recording`; index `recordingId`, `audioSha256` |
| `transcript_chunk` / `TranscriptChunkEntity` | `transcriptId` TEXT, `idx` INT, `spans` TEXT (C-04), `uploadMs` INT, `payloadKey` TEXT, `stitch` TEXT? | PK (`transcriptId`, `idx`); FK `transcriptId`→`transcript`; index `payloadKey` |
| `provider_request` / `ProviderRequestEntity` | `id` TEXT, `deviceId` TEXT, `provider` TEXT, `payloadKey` TEXT, `state` TEXT, `resubmitOfId` TEXT?, `agreedAtMs` INT?, `uploadMs` INT, `costMicroUsd` INT?, `providerRequestId` TEXT?, `httpStatus` INT?, `errorKind` TEXT?, `startedAtMs` INT, `sentAtMs` INT?, `endedAtMs` INT?, `responseGz` BLOB? | PK `id`; FK `resubmitOfId`→`provider_request`; index `payloadKey`, `resubmitOfId` |
| `speaker` / `SpeakerEntity` | `id` TEXT, `recordingId` TEXT, `ordinal` INT, `name` TEXT?, `nameHlc` TEXT? | PK `id`; FK `recordingId`→`recording`; index `recordingId`; `ordinal` is **not** unique |
| `transcript_segment` / `TranscriptSegmentEntity` | `id` INTEGER autogenerate, `transcriptId` TEXT, `idx` INT, `startMs` INT, `endMs` INT, `speakerId` TEXT?, `text` TEXT, `words` BLOB, `machineText` TEXT?, `machineWords` BLOB? | PK `id`; FK `transcriptId`→`transcript`, `speakerId`→`speaker`; unique (`transcriptId`, `idx`); index `speakerId` |
| `transcript_edit` / `TranscriptEditEntity` | `id` TEXT, `recordingId` TEXT, `startMs` INT, `endMs` INT, `beforeText` TEXT, `afterText` TEXT, `batchId` TEXT, `hlc` TEXT, `revokedHlc` TEXT? | PK `id`; FK `recordingId`→`recording`; index `recordingId` |

- **Current run** of a recording = its `transcript` row with `completedAtMs` not null and the greatest `activeHlc`.
- `words` packs four little-endian Int32 per word: character start, character end (UTF-16 offsets in `text`), start ms, end ms. `CM/transcript/PackedWords.kt` is the only encoder and decoder.
- Entities holding a `ByteArray` are plain classes. `toString()` of `provider_request`, `speaker`, `transcript_segment`, `transcript_edit` and `transcript_chunk`, and of every in-memory type that carries words (`Word`, `Utterance`, `Line` and those built from them), prints counts, times, ids and states only: a data class that prints its text is a leak waiting for a log line.
- A list query never selects `responseGz`, `words` or `machineWords`.

<a id="c-03-triggers"></a>
## C-03 Triggers added to `NoDeleteTriggers.SQL` (T-06)

Names are exact: `NoDeleteTriggerTest` compares the whole set, which grows from 4 to 15.

| Trigger | Refuses | Message starts with |
|---|---|---|
| `no_delete_transcript`, `no_delete_transcript_chunk`, `no_delete_provider_request`, `no_delete_speaker`, `no_delete_transcript_segment`, `no_delete_transcript_edit` | removing any row | `no-delete:` |
| `no_double_submit` | the insert cases of 03-RESEARCH.md "The amended guard", first statement, verbatim | `no-double-submit:` |
| `no_auto_resend_twice` | the second statement there, verbatim | `no-double-submit:` |
| `paid_answer_kept` | an UPDATE that changes a non-null `responseGz`, moves `state` away from `DONE`, or changes `payloadKey` of any row | `no-delete:` |
| `edit_immutable` | an UPDATE of `transcript_edit` that changes any column but `revokedHlc`, or changes a non-null `revokedHlc` | `no-delete:` |
| `segment_machine_text_kept` | an UPDATE of `transcript_segment` that changes a non-null `machineText`/`machineWords`, or changes `text`/`words` while `machineText` stays null | `no-delete:` |

**What the two money triggers give, and what they do not.** With no tap they refuse a row that names a row which already has a possibly charged re-send (not `FAILED`, or `FAILED` with 504), so a repeat of the lost or the timeout path cannot pass the database, and one tap lets exactly one more through. They accept every send that `Ledger.decide` allows: 0 refusals over all 46,656 six-step sequences of lost, 504, 503, broken upload, done and tap, once with the same key after a 504 and once with a new one. They do **not** bound a caller that ignores `decide`: a row has no part id, so several uncharged `FAILED` rows can each be named by one 504, and an unlinked row under a new key after two 504s is accepted. Those two are the job of `decide` and of the re-plan transaction (C-05). No plan may claim more for the triggers.

The existing `refused()` helper keeps its "no-delete" check; the two money triggers get their own helper that requires `no-double-submit`. Undo never needs to clear `revokedHlc`: it writes new edits (C-09, edits).

<a id="c-04-spans"></a>
## C-04 Spans, time map, payload key (D-02, D-07, T-08)

- `CM/transcript/Spans.kt`: `enum class SpanRole { SAMPLE, OVERLAP, CORE }`; `@Serializable data class Span(val role: SpanRole, val srcStartMs: Long, val srcEndMs: Long)`; `fun spansJson(spans: List<Span>): String`: compact JSON, field order `role`, `srcStartMs`, `srcEndMs`, no spaces.
- Intervals are half-open `[srcStartMs, srcEndMs)`. A packet belongs to a span when the packet's first sample lies inside it; two spans that touch share no packet and lose none.
- `class TimeMap(spans)`: `toSourceMs(uploadMs)`, `roleAt(uploadMs)`. An upload time exactly on a border belongs to the later span; a time at or past the end maps to the last span's end. Gaps between `CORE` spans are legal input (T-08, D-09).
- Deepgram seconds become ms with `Math.round(seconds * 1000)`; all arithmetic after that is `Long`.
- `JC/transcribe/PayloadKey.kt`: `fun payloadKey(audioSha256: String, spans: List<Span>, params: String): String` = lower-case hex SHA-256 of `v1|<audioSha256>|<spansJson>|deepgram|<params>`. Pinned vectors, `audioSha256` = `ab` repeated 32 times, `params` = the default query of C-06:
  - one span `CORE 0..2520000` → `9f051055adbeed4736b86c8cbdfee68c3997d7e17a8dfb2d2b10bfab6990174a`
  - `SAMPLE 60000..75000`, `OVERLAP 3180000..3300000`, `CORE 3300000..6600000` → `2875f6ddaa67ad5f070b31890a182c5d258cc1d241ab56a281944558cd2e1501`
- `CM/transcript/ChunkPlan.kt`: `CORE_MS = 3_300_000` (S-4 may set it to `1_800_000`), `SINGLE_MAX_MS = CORE_MS + 300_000` (60 minutes at the first value), `OVERLAP_MS = 120_000`, `MIN_LAST_CORE_MS = 300_000`, `SAMPLE_MS = 15_000`, `MAX_SAMPLES = 12`. `planNext(idx, coreStartMs, durationMs, coreMs, samples): List<Span>`; `partsTotal(coreStartMs, durationMs, coreMs): Int`. At the first value exactly 3,600,000 ms is one part, one ms more is two, and 108,000,000 ms = 33 parts; at the second exactly 2,100,000 ms is one part, one ms more is two, and 108,000,000 ms = 60 parts. A last core under `MIN_LAST_CORE_MS` joins the one before: only that joined part may pass `SINGLE_MAX_MS`. Each part's row is saved just before it is sent, so a 504 re-plan touches one row.

<a id="c-05-ledger"></a>
## C-05 The ledger: who may send (D-01, D-02, D-06, T-01, T-02, T-05)

`CM/db/ProviderRequestDao.kt` holds the statements; `JC/transcribe/Ledger.kt` `class Ledger(db, clock, deviceId)` holds the rules. `enum class ProviderRequestState { UPLOADING, SENT, DONE, FAILED, LOST }`.

- `suspend fun decide(payloadKey: String): SendDecision` = `UseAnswer(requestId)` · `Wait` · `Send(resubmitOfId: String?)` · `AskUser(lostRequestId)` · `GiveUp(errorKind)` · `Replanned(payloadKey)`. It reads this device's rows of the key, in step 3 also those of the keys they lead to, and nothing else, in this order:
  1. any `DONE` row → `UseAnswer`, whatever is newer;
  2. any `UPLOADING` or `SENT` row → `Wait`: a request may be on its way, a second one would be paid twice;
  3. when the newest row is a 504 that a row under **another** key names → `Replanned(lastKey)`: a second recording with the same audio already planned this part again. The links are followed to their end: while the newest row of the key just found is again a 504 that a row under yet another key names, that key is taken. A re-plan changes the chunk row in place, so only the last key is held by a chunk row. The job copies `spans` and `uploadMs` of the chunk row with that key into its own chunk row and decides again; it sends nothing under the old key. Without this step the database would refuse the send (32,820 of 248,832 five-step sequences of two such recordings; with it none); with one link only, the job was led to a key that no chunk row holds in 120 of them, with the whole chain in none;
  4. otherwise the newest row decides by the table of 03-RESEARCH.md Pattern 4, including "any other `FAILED`: copy that row's `resubmitOfId`". A `FAILED` row with a 2xx status (an answer that could not be kept) → `GiveUp(API_CHANGED)`, always, also after the user's Retry.
- **Newest = inserted last** (greatest `rowid`), never by a clock: two rows can share a millisecond and a clock can be set back. `rowid` order is safe here because no row is ever removed and the file is never vacuumed; a later migration that rebuilds this table must copy it in `rowid` order. The 5xx count below uses the same order.
- **What a request is, in every count of this phase:** one complete upload to `/v1/listen`, whatever was answered or dropped after it (D-06 uses "sent" in this sense). `FakeDeepgram` counts it when the bytes it received reach the Content-Length; an upload that broke earlier counts 0 there and is seen in the rows only. In the rows it is a row with `sentAtMs`. The two counts agree except at one kill point: killed after the `SENT` commit and before the last block is out, the row has `sentAtMs` and the fake saw no request. `LocalDeepgram` (T-03) counts every POST that reaches it, complete or not, because it asks whether the engine sends again by itself; every upload it answers is complete, so the numbers are the same.
- **Deciding and opening are one write transaction:** the row is inserted only when `decide`, asked inside that transaction, still says `Send`; `replanAndOpen` does the same. So of two jobs with the same audio that start together, the second reads the first one's row and gets `Wait`, never a refused insert and a counted attempt.
- `MAX_AUTO_RESEND = 1`; `MAX_COMPLETE_5XX = 3`: rows of the key with `sentAtMs` not null, a status that the outcome table caps (every 5xx but 504, and every status the table does not name), and inserted after the last row of the key whose `agreedAtMs` is set → `GiveUp` with `HTTP_5XX` or `HTTP_4XX`, by the newest row. The user's own Retry stamps `agreedAtMs` on the newest such row, which starts a new allowance and has no effect on the two money triggers (they read it on lost and 504 rows only).
- Writes: `open(id, payloadKey, uploadMs, resubmitOfId)` → `UPLOADING`, committed before the first byte; `markSent(id)` committed before the last 64 KB block is released; `markDone(id, responseGz, providerRequestId, httpStatus)` one UPDATE from `UPLOADING`, `SENT` or `LOST`, before any parsing, tried 3 times while the answer is still in memory (a full disk, a locked file); `markFailed(id, httpStatus?, errorKind)`; `markLost(id)` only from `SENT`; `agree(requestId, nowMs)` stamps `agreedAtMs` once, on a lost, 504 or capped row.
- `suspend fun sweepAtStartup()`: this device's `UPLOADING` → `FAILED`, `SENT` → `LOST`, and `RUNNING` jobs of kind `TRANSCRIBE` → `QUEUED` due now. Called once per process, by `AppGraph`, before the lane's first pass. Nothing else marks a `SENT` row lost except the request's own failure path.
- **No request that is over keeps its row in `UPLOADING` or `SENT` while the process lives.** When the write of an end state fails for good (`markDone`, `markFailed` or `markLost`; each is tried 3 times), the ledger keeps that end state in memory and writes it before the next `decide` of any part, so `decide` never meets the stale row. An answer that could not be stored ends as `LOST`, and the one automatic re-send applies; a failed `markFailed` ends as the same `FAILED`, a failed `markLost` as `LOST`. The job ends its pass with `Retry(NETWORK, countsAsAttempt = false, local = true)`; a later pass that still cannot write it ends with `Retry(NETWORK, local = true)`, which counts, so a device that can never write reaches FAILED instead of waiting for ever. After a restart the sweep ends the row instead.
- Who builds what: the rows and the DAO come with 03-01, `Ledger` with open, sent, done and failed in 03-28, `decide`, `agree`, the sweep, the kept end states and `Retry.local` in 03-06, the outcome table, its cap, `Retry.madeProgress` and the three acts on `TranscribeRequests` that end a hold or a failure (`retry`, `keyChanged`, `tryNow`) with `appOpened` in 03-39, the 504 re-plan and `Replanned` in 03-11.
- 504 re-plan: `replanAndOpen(chunk, spans, payloadKey, resubmitOfId)` updates the chunk row and inserts the new `UPLOADING` row in one transaction.
- Raw answers are stored with `java.util.zip.Deflater(level, true)` framed as gzip by hand in `JC/transcribe/Gzip.kt` (`gzip(bytes)`, `gunzip(bytes, maxBytes)`); no `OutputStream`.

<a id="c-06-http"></a>
## C-06 Audience, body, client, outcomes (D-06, D-14, D-20, T-03, T-04)

- `Audience.DEEPGRAM_LISTEN`: host `api.deepgram.com`, method `POST`, path exactly `/v1/listen`, query must hold `mip_opt_out=true`, body must not be `OutgoingContent.ByteArrayContent`; otherwise `HttpGuardViolation("listen-shape")`. Its client alone installs `HttpTimeout` with connect 60 s and socket 900 s, no request timeout. `PROVIDER_TEST` stays separate.
- `JC/transcribe/HeldUpload.kt`: `WriteChannelContent` with a known length that releases the last 65,536 bytes only after `markSent()` returned. A body shorter than that sends nothing before `markSent()`.
- `CM/transcript/SttParams.kt`: `DEFAULT_QUERY` = the C2 string of `../01-proof-gates-and-scaffold/evidence/G2-stt.md` line 1; `fun query(language: String): String`: `multi` gives `DEFAULT_QUERY`; any other code replaces `language=multi` and drops both `language_hint` pairs. Pairs are sorted by key then value. `tag` is added to the URL only and never enters `params`.
- `JC/transcribe/DeepgramClient.kt`: `suspend fun listen(query, tag, body, markSent): ListenResult` = `Answer(status, bytes)` · `Http(status, retryAfterMs?)` · `TooLarge` · `Broken` · `NoKey` · `KeyUnreadable`. It catches `IllegalArgumentException` by class name only and never reads an error body. An answer over the limit (a constructor value, 256 MiB in the app) is `TooLarge`, never `Broken`: it was paid, and sending again would give the same. The key comes from `ProviderKeys.read`; when that is null, `last4()` tells why: `StorageUnavailable` → `KeyUnreadable`, anything else → `NoKey`.
- Outcome table (`TranscribeJob`), 15 rows, after the ledger row is written. It is total: every status has a row.

| Result | Ledger | `JobOutcome` |
|---|---|---|
| broken before `SENT` | `FAILED` | `Retry(NETWORK)` |
| broken after `SENT` | `LOST` | `Retry(NETWORK, countsAsAttempt = false)`, then `decide` |
| 429 | `FAILED` 429 | `RateLimited(retry-after, clamped to 30 s..6 h)` |
| 408, 422 | `FAILED` | `Retry(HTTP_4XX)` |
| 500 to 599 except 504 | `FAILED` with the status | `Retry(HTTP_5XX)`, at most 3 complete uploads, then `Failed(HTTP_5XX)` |
| 504 | `FAILED` 504 | re-plan shorter, then as a lost answer |
| 401, 403, no key | `FAILED` / none | `Blocked(AUTH)` |
| key store unreadable | none | `Retry(NETWORK, countsAsAttempt = false, local = true)`; never "no key" |
| 402 | `FAILED` 402 | `Blocked(NO_CREDIT)`; checked again once when the app is opened and by "Try now", at no other time (C-08) |
| 400, 413, 415 | `FAILED` | `Failed(REJECTED_AUDIO)` |
| 200 | `DONE` with the answer | parse; malformed or `metadata.duration` more than 2 s short of `uploadMs` → `Failed(API_CHANGED)` |
| 200, but `TooLarge`; any other 2xx | `FAILED` with the status, no bytes | `Failed(API_CHANGED)`, never sent again |
| every status not named here (3xx, 404, 409, …) | `FAILED` with the status | `Retry(HTTP_4XX)`, under the same cap of 3 complete uploads, then `Failed(HTTP_4XX)` |
| `Wait` | unchanged | `WaitRemote(now + 30 s)`, no attempt counted |
| `AskUser` | unchanged | `Blocked(MAYBE_CHARGED)` |

- `JobErrorKind` gains, at the end: `MAYBE_CHARGED`, `NO_CREDIT`, `REJECTED_AUDIO` (03-06; 03-39 gives the last two their rows) and `TOO_LONG` (03-18, D-03's refusal needs its own words).

<a id="c-07-lane"></a>
## C-07 The second lane (D-01, D-05, T-16)

- `JobKind.TRANSCRIBE`, one job per run, `dedupeKey` = transcript id. `JobDao.due`, `nextWakeAt`, `runNow` and `unblockIfSpace` take `kinds: List<String>`; `JobRunner` passes the names of its own `handlers` keys, so no runner can change a row of another lane, a download held by a full disk included. New statements: `enqueueTranscript(transcriptId, recordingId, nowMs)` (03-16 adds `auto: Boolean = false`, stored as the word `auto` in `job.resultRef`), `retryTranscript(transcriptId, nowMs)` (FAILED or BLOCKED → QUEUED, attempt 0, due now), `unblockTranscripts(errorKinds, nowMs)`.
- `JobOutcome.Retry` gains `madeProgress: Boolean = false`: true restarts the attempt count at 1, because `runOne` writes back its own copy of `attempt`. It also gains `local: Boolean = false`: true stores the word `local` in `job.errorDetail`, where an unexpected throw already leaves its class name. So `errorDetail` not null means exactly "this device failed, not the network and not Deepgram" (C-10).
- `AppGraph` owns `transcribeRunner = JobRunner(db, mapOf(TRANSCRIBE to TranscribeJob), …)`, its own mutex, its own `pending` flag and its own timer, `maxParallel = 2`. `suspend fun wakeTranscribe()` runs the lane only: no Plaud sync, no Drive step, no account check. `wake` starts it without waiting for it; `wakeAndWait` waits for both lanes. The download lane keeps its order and its account gate.
- `fun interface PartGate { suspend fun mayStart(uploadMs: Long): Boolean }` (`JC/transcribe/PartGate.kt`), asked before each new part. A refusal ends the run with `WaitRemote(now + 30 s)`, which never counts as an attempt. Two users: Android's background deadline (no new part with under 6 minutes left) and the proof runner's stop. `AppGraph.create(platform, scope, clock, partGate = PartGate.OPEN)`; `wakeAndWait(reason, deadlineMs: Long? = null)`. Only while spike S-3 is open there is one more parameter, `voiceSamples: Boolean = false`; 03-15 adds it and removes it.
- Limit to state in the KDoc: `JobRunner` finishes its batch before it looks for new work, so a job queued during a pass starts when the slowest of the running two ends its part of the pass. Nothing is lost or paid twice by it.
- HLC: `AppGraph` seeds `lastHlc` once from the greatest stored `activeHlc`, `nameHlc`, `hlc`, `revokedHlc` and the v1 HLC columns. The seed is read before the first stamp: every act that stamps goes through one suspend function that waits for it.

<a id="c-08-requests"></a>
## C-08 Asking for a transcript (D-02, D-04, D-14)

`JC/transcribe/TranscribeRequests.kt`, exposed as `graph.transcripts`:

- `suspend fun request(recordingId: String, language: String): RequestResult` = `Queued(transcriptId)` · `KeptResult(transcriptId)` · `NotSafe` · `Unknown`. In one transaction: a completed run of this device with the same `audioSha256` and `params` for this recording becomes current by a new `activeHlc` (free); an unfinished one, failed ones included, is returned and re-queued; else a new `transcript` row plus its job. It then starts the lane and does not wait for it. Only a person's act may call `request` for a recording that already has a run: the automatic rule of 03-16 never does. Making a kept run current and applying today's edits to it are one transaction (03-35).
- `suspend fun isPaid(recordingId, language): Boolean`, for the dialog's "kept result" sentence.
- `suspend fun retry(transcriptId)` = `Ledger.agree` on the newest row of the part that the cap stopped, if it was the cap, then `retryTranscript`; `suspend fun tryAgainAnyway(transcriptId)` = `Ledger.agree` on the lost row, then `retryTranscript`; `suspend fun keyChanged()` = `unblockTranscripts(AUTH)`, then the lane; `suspend fun tryNow()` = `unblockTranscripts(NO_CREDIT)` and `runNow`, then the lane.
- **The credit hold and the app's opening (D-06, "re-check on app open").** `suspend fun appOpened()` = `unblockTranscripts(NO_CREDIT)`, then the lane, without waiting for it. `AppGraph.wake` calls it for `WakeReason.APP_OPEN` and for no other reason, at the place where it hurries the downloads for `SYNC_NOW`. The hosts send `APP_OPEN` when their screen is made (`Main.kt:106`, `MainActivity.kt:153`), never from a timer. The bound: one request for each held run and each opening. A 402 holds the run again, and only the next opening or "Try now" frees it. Runs held for the key or as maybe charged are not touched.
- A recording with `duplicateOfId` never gets a run of its own by itself. `CM/transcript/SttPrice.kt`: `MULTI_USD_PER_MIN = 0.0052`, `ONE_LANGUAGE_USD_PER_MIN = 0.0043`, `fun uploadMsOf(durationMs): Long` = the length plus `OVERLAP_MS` for each part after the first (`partsTotal` at `CORE_MS`), `fun aboutUsd(uploadMs, language): String` per the UI-SPEC "Formats" paragraph. `aboutUsd` adds nothing to what it is given: a recording goes in through `uploadMsOf`, a batch as the sum of `uploadMsOf` over its recordings, a part with its own upload length.

<a id="c-09-pure"></a>
## C-09 Pure functions in `CM/transcript/` (no Room type, no clock)

- `LineRule.kt`: `data class Word(val startMs: Long, val endMs: Long, val text: String, val speaker: Int?)`, `data class Utterance(val words: List<Word>)`, `fun linesOf(utterances: List<Utterance>): List<Line>`, `MAX_LINE_WORDS = 60`. Split on the **word's** speaker, never the utterance's. Line starts are a running maximum; `endMs ≥ startMs`; equal times keep Deepgram's order.
- `Join.kt`: `data class Seam(val prevEnd: Int, val nextStart: Int, val atMs: Long)` (the earlier part keeps its words before index `prevEnd`, the later part keeps its words from index `nextStart`; both are indexes into the whole word list of their part, never into the words picked by the overlap, which are not one unbroken stretch when two people talk), `fun chooseSeam(prev: List<Word>, next: List<Word>, overlap: Span): Seam`, `fun joinParts(parts: List<PartWords>): JoinedWords`. `stitch` stores all three numbers. `SAMPLE` words are dropped. Text is never compared, only times. The rule looks only at words **whose midpoint lies in the overlap**, in both parts. A word outside it is always kept by its own part, so every core word before and after the overlap survives, whatever either part heard inside it.
  1. The longest stretch of the overlap's middle minute that is free of words in both parts, if it lasts `MIN_COMMON_GAP_MS = 300` or more: the seam is its middle. This holds only when both parts, or neither, have a word in that minute: a pause of the one voice is no common gap when the other part heard nothing there, and a cut in it would hide words that only one part heard. A word belongs to the side its midpoint falls on; a midpoint exactly on the seam belongs to the later part.
  2. Otherwise the two readings of a word are paired first, and the pair is put on one side, so that no word is dropped by both parts or kept by both:
     - *Shift.* The two answers can disagree by a constant few hundred ms. Over the whole overlap, collect the distance next − prev between the starts, and between the ends, of all word pairs within `MAX_SHIFT_MS = 600`. Count them in bins of 20 ms, each distance with weight 2 for its bin and 1 for each neighbour. The fullest bin is the shift; on a tie the one nearest to 0.
     - *Pairs.* Of all pairings that keep the order of both lists, take the one with the least sum of |start distance − shift| + |end distance − shift|, where a word left without a partner costs `UNPAIRED_COST_MS = 300`.
     - *Cut.* The first pair whose two midpoints average to the exact middle of the overlap or later is the first pair of the later part; every pair before it is the earlier part's. Words without a partner between the last pair before and the first pair after the cut come from the part that heard more words there, on a tie from the earlier part. `atMs` is the middle of the overlap.
  - A word that only one part heard, on the other part's side, is not shown; its answer stays stored. Measured with a simulation before this was written: 2,000 dense overlaps without a common stretch, shift up to 300 ms either way: the unpaired rule damaged 823, this one 0; with 40 ms of jitter 822 and 0; with 5% of the words missing from each part 583 and 0; two people at once, 1,000 overlaps, 616 and 0. **Jitter in these numbers and in the tests keeps the order of a part's words:** each start moves by up to 40 ms but never before the start of the word ahead of it, as in a Deepgram answer, whose words come in order. Whole parts were simulated too: 60 pairs of 15-minute cores with one part silent in the overlap, either one, and 60 with both speaking lost and doubled nothing; the same rule run over whole parts dropped 2,526 later words in 3 pairs. If two words that start within 80 ms of each other change places between the two readings, times alone cannot tell them apart: in 1,000 overlaps of two people at once, 6 had such a word lost (5 words) or doubled (6). That is accepted, and no test feeds it. Two more limits are accepted in the same way; the stored answers keep every word:
    - One part heard nothing in the overlap **and** the two answers differ by a shift: nothing shows the shift, so a word that crosses a border of the overlap can be lost or doubled (131 of 300 simulated joins with the later part silent, 107 of 300 with the earlier one; without a shift 0).
    - "Both parts, or neither, have a word in that minute" is a yes or no. One stray word of a part that is otherwise silent lets a pause of the talking part count as a common gap, and the words that only the talking part heard behind the cut are not shown (about 80 in one simulated case).
- `MatchSpeakers.kt`: `fun matchSpeakers(evidence: Map<Int, Map<String, Long>>): Map<Int, String?>`; `MIN_EVIDENCE_MS = 5_000`, `MIN_SHARE = 0.60`. Exactly 5,000 ms and exactly 60% match. Null = a new speaker. Ids are compared, never names.
- `Edits.kt`: `fun applyEdits(machine: List<Line>, edits: List<EditSpan>): List<EditedLine>`, edits in HLC order; the three steps of D-12, window 1,500 ms. `fun diffToEdits(before: Line, afterText: String): List<EditDraft>`. Undo of a batch revokes its edits and writes back the ones that batch had revoked as new edits with a new HLC, so nothing is ever un-revoked. An act has one stamp and puts it on all it writes: the `hlc` of its new edits and the `revokedHlc` of the ones it revoked. The last change of a recording is the act with the greatest stamp over both columns, so it is known from rows alone, also after a restart and also when the act only revoked ("Use Deepgram's text"). An undo is an act like any other; undoing it brings the change back.
- `FindReplace.kt`: `fun findAll(lines, query, wholeWords): List<Match>`; NFC on both search copies with an offset map back to the stored string, case ignored, combining marks count as part of a word, no match across two lines.
- `TranscriptState.kt`: `enum class TranscriptState { NOT_TRANSCRIBED, QUEUED, TRANSCRIBING, ON_HOLD, FAILED, TRANSCRIBED, NO_SPEECH }`, `fun deriveTranscriptState(audioSafe, hasCurrentRun, currentRunHasWords, jobState, jobErrorKind): TranscriptState?` in the precedence of 03-UI-SPEC.md "Which state shows"; null = no badge.

<a id="c-10-screen"></a>
## C-10 Screen interfaces (D-15 to D-17, D-19)

- `JC/transcribe/Assembler.kt`: `suspend fun assemble(transcriptId: String): AssembleResult`, from stored answers only, one transaction for segments, new speakers, `stitch`, edits, `completedAtMs`, `activeHlc`. `suspend fun reapplyEdits(transcriptId)`.
- `TranscriptDao.observeRuns(recordingId: String): Flow<List<TranscriptRunRow>>`: one plain row per run of this device, newest first, never a blob: `transcriptId`, `language`, `completedAtMs?`, `jobState`, `jobErrorKind?`, `localFault` (`job.errorDetail` is not null), `nextRunAtMs`, `partsDone`, `partsTotal` (both from the job's progress), `partsPlanned` (chunk rows), `uploadMsPlanned` (their sum), `lastSpans?`, and of the run's newest request (greatest `rowid`) `requestState?`, `requestHttpStatus?`, `requestResubmitOfId?`, `requestUploadMs?`. What the status card reads from it:

| Sentence of the card | Source |
|---|---|
| Deepgram is busy | `requestHttpStatus` = 429 |
| Deepgram had a problem | `requestHttpStatus` 408, 422 or 500 to 599 except 504, and not `localFault` |
| no connection | `requestHttpStatus` null, `jobErrorKind` = `NETWORK` and not `localFault` |
| this device couldn't finish the job | any other cause: `localFault`, which is checked first, or a status without a row above. While it still retries, the card says "Trying again at 14:32." and names no cause, so a fault of this device never reads as a missing connection |
| a part is being sent again | `requestResubmitOfId` not null; or `requestState` = `LOST`, or status 504, while the job is not blocked |
| "28 of 33 parts" | `partsDone`, `partsTotal` |
| parts not sent, and their price | `partsTotal` − `partsPlanned`; their upload length, overlaps included, from `ChunkPlan` after `lastSpans`; `SttPrice.aboutUsd` |
| price of the part that may have been charged | `SttPrice.aboutUsd` of `requestUploadMs` |

- `JC/app/TranscriptController.kt`, exposed as `graph.transcript` and handed to `LibraryController` as its last constructor parameter (default null), so no host file changes for it: `val ui: StateFlow<TranscriptUi>`, `val currentLine: StateFlow<Int?>` (distinct indexes only), `fun open(recordingId: String?)`, `fun attach(player: Player, loadedId: StateFlow<String?>)`, `suspend fun flushDraft()` (writes the open draft and returns when it is stored; with no draft it writes nothing), and the acts named in the plans. It never exposes `PlayerState`.
- `CM/ui/transcript/TranscriptModels.kt`: `TranscriptUi`, `TranscriptLine(id: Long, startMs, endMs, speakerId, text, edited)`, `SpeakerLabel(id, name)`, `TranscriptCardModel`, `@Stable class TranscriptActions` with no-op defaults; a null lambda means the act is absent.
- `LibraryController.goTo(id, player, atMs, play: Boolean = false)`: loads when needed, moves, and starts sound only when `play` is true or the player already plays this recording. `RecordingRoute.atMs` uses it.

<a id="c-11-player"></a>
## C-11 Player (D-18, amends P2 C-10 by one member)

`fun setSkipSilence(on: Boolean) {}` on `CM/player/Player.kt`; nothing else changes. `CM/player/SilenceRule.kt`: 16-bit mono or stereo frames in, kept ranges out; `MIN_SILENCE_MS = 1_000`, `KEEP_MS = 300`, `LEVEL = 512`; the only place these numbers exist. `LocalPrefs.skipSilence`, default false, reaches the screens as speed does: `LibraryController.skipSilence` and `setSkipSilence(on)`, handed to the player bar through `DetailActions` of `RecordingDetail`.

<a id="c-12-gates"></a>
## C-12 Commands, lanes, CI

- Local runs are hidden: `JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw …`. Lanes **L**, **CI**, **Fold**, **$** as in `03-VALIDATION.md`. Window, focus and real-audio suites are never run by an agent on the Mac: the plan names them and CI runs them. No command may be expected to take over 4 minutes; `:shared:jvmTest` runs with a filter inside agents, whole in CI.
- **The Python command:** `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I <file>`. Plain `python3` lacks the packages of `tools/stt-eval`. `-I` leaves the script's own folder off the path, so a tool loads its neighbours by file, as `tools/stt-eval/test_eval.py` does. Each self-test `tools/proof/test_*.py` prints `ok <case>` for each case, ends non-zero on the first failure, and its gate asks for the cases by name. CI runs all of them in the job `build`, in one loop.
- Window and focus cases must be seen to have run: `tools/proof/junit_cases.py` reads the JUnit files of the CI job `build` against `tools/proof/ci-cases.txt` (one `<class> <case>` a line) and fails on a case that is absent, skipped or failed.
- Every `<automated>` starts with a `MISSING: … (pre-execution)` guard, checks the JUnit file under `shared/build/test-results/jvmTest/TEST-com.markxailabs.markora.<pkg>.<Class>.xml`, refuses `<failure` and `<skipped`, refuses a file without a `<testcase`, and checks each case by `name="<case>"` with an optional `[jvm]`. A search in a source file reads code only, never a comment.
- **CI exists only on a pull request.** 03-01 pushes the branch and opens the phase's one draft pull request; every later plan pushes to it. A plan is done only with CI green on a head that contains it: `gh run list --commit <sha>`, then one wait on `gh run watch <id> --exit-status` outside `<automated>`. Never re-trigger while a run exists.
- Plans that change a hub file (any `build.gradle.kts`, `gradle/libs.versions.toml`, `.github/workflows/ci.yml`, `CM/App.kt`, `androidApp/src/main/AndroidManifest.xml`) carry `done_requires_ci_gate: true`.
- Commits: test first and alone when it changes an expectation (`test(03-NN): …`), source in its own commit (`feat`/`fix`), formatter and scans through the hooks, never bypassed. A red suite is a defect in the source. Never push from inside `<automated>`. The pre-push hook scans the whole history (about 4 minutes and growing, C-15): push in the background or with a longer limit, and never skip the hook.

<a id="c-13-runner"></a>
## C-13 The proof runner and the money it may spend (D-10)

- Operator tool on the desktop test classpath: `DT/transcribe/ProofRunner.kt`, installed by the Gradle task `:desktopApp:proofRunnerInstall -PproofRun=<name>` (a `Sync` into `desktopApp/build/proof-runner/<name>/lib`), started by `tools/proof/run.sh <run-name> <mode> [args]`. Never part of `check`. `run.sh` takes `JAVA_HOME` from the same default as `scripts/gw`. With `MARKORA_PROOF_INSTALLED=1` it starts the build that is already installed for that run and does not call Gradle; `detach.py` sets this for a restart, so a run always ends on the code it began with.
- It drives the real `AppGraph` with its own data folder `~/<APP_NAME>-private/phase3/<run-name>/`, never the operator's vault. Material sits in `~/<APP_NAME>-private/phase3/material/`.
- Key: Keychain service `com.markxailabs.markora.proof`, put there only by the operator with mode `key`, which reads a hidden line from the terminal and tests it for free. No agent reads, prints or types it.
- `SpendLedger` = `~/<APP_NAME>-private/phase3/spend.jsonl`, one line before each request: run, minutes, expected US$. `RUNAWAY_STOP_USD = 60` is checked before every request through `PartGate`; check and append happen under one file lock, because two runs may go on at the same time. Raising it is one constant recorded in evidence.
- Runs longer than 4 minutes start through `tools/proof/detach.py` (`caffeinate -i`, own session, log file) and return at once. Their result is read by a later task whose precondition is the line `PROOF finished: yes` in the run's log. Not there yet = return "waiting for run <name>"; the driving session holds the one wait. Never poll. `caffeinate` is used where the system has it.
- Runs that follow each other are **one** detached command with one log and one `PROOF finished` line, so there is one wait: `s4` runs its three hours, `s3` runs with overlap only and then with samples. `detach.py` writes `PROOF restart_option: once` or `none` as the first line of the log, by the option it was started with. `detach.py --restart-once` starts the same command again once after a SIGKILL (signal, or exit code 137), and writes `PROOF restarted: 1`; the 30-hour run uses it for its one forced kill.

<a id="c-14-real-vault"></a>
## C-14 The operator's real vault and the one-way door (D-11)

Until 2.json is final, no Phase 3 build is started against the operator's own vault on either device: a later change to v2 would make Room refuse the file. Only 03-24 does that, after CI is green on the final head and after a whole copy of the v1 database lies in `~/<APP_NAME>-private/phase3/` and was proven: opened, `integrity_check` ok, version 1, recordings counted. On the Mac the copy is made with `sqlite3 <vault.db> ".backup …"`. On the Fold, which has no `sqlite3`, the app is stopped first and `vault.db`, `vault.db-wal` and `vault.db-shm` are copied together: the newest rows can still be in the `-wal` file. The phase merges as **one pull request**; the merge that carries `2.json` to main waits for the operator's choice in 03-25.

<a id="c-15-privacy"></a>
## C-15 Logs, texts, scans (D-20, T-17)

May be logged: part index and count, state, status, seconds, bytes, wall time, estimated cents, word and speaker counts, error word. Never: text, speaker names, edits, the key, request ids, payload keys, recording ids, the URL, provider bodies. New sentinels live in `JT/privacy/Sentinels.kt`.

**Which scan runs where.** `scripts/privacy-scan.sh` reads every commit (3 min 57 s for 510 commits, measured 2026-12-29, and it grows) and does not see an untracked file. It is therefore in no `<automated>` command: the pre-push hook and the CI job `secrets` run it, and 03-25 needs that job's success on the head that is merged. A task that writes evidence, or files that could hold something personal, runs `bash tools/privacy-files.sh` instead: every file this branch added or changed, committed or not and untracked ones too, against the same patterns and the same allow-list, which it reads out of `scripts/privacy-scan.sh`. It takes under a second and ends non-zero when it finds a hit, no file or no pattern. 03-02 builds it.
 Traps of `scripts/no-delete-scan.sh` in new code: `03-PATTERNS.md` "Gates a New File Must Satisfy"; the overflow item and all strings say "Find and replace".
