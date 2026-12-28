# Phase 3 — data model resolution (D-02, D-04, D-08, D-09, D-11, D-12, D-13, D-14)

Paths are relative to the repo root unless absolute. `CM/` = `shared/src/commonMain/kotlin/com/markxailabs/markora/`,
`JC/` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/`, `JT/` = the matching `jvmTest` tree.

## 0. Conflict with the roadmap that must be settled first

ROADMAP Phase 3 SC-2 says a relaunch "resumes the same provider job, with no second submission and no second charge".
Deepgram's pre-recorded API cannot do that for the request that is in flight when the app dies:

- "Deepgram does not store transcripts, so the API response is the only opportunity to retrieve the transcript"
  (developers.deepgram.com/docs/pre-recorded-audio, read 2026-12-28). A `request_id` does not get the text back.
- The only alternative on offer is a callback URL, and the posture has no server.

What the data model can guarantee instead: a chunk whose answer was stored is never submitted again; a chunk whose
upload never finished is resubmitted freely; a chunk in between (fully uploaded, answer not stored) is **never
resubmitted without the operator's tap**. The most that one lost connection can waste is one chunk: about $0.31 for an
hour at the G2 list price of $0.312/h (G2-stt.md, `COST-PER-AUDIO-HOUR C1`). The same loss happens when a phone
changes network while Deepgram is processing, so it is not only a crash case. SC-2 needs rewording (open question 1).

## 1. Measured inputs

Computed today, read-only and in memory, from the Phase 1 cache of real Deepgram answers to **public** clips.
These are not Plaud recordings, so treat them as sizing, not as a promise.

| Quantity | Measured | At 30 h |
|---|---|---|
| Words per audio hour | 10,303 (8 distinct clips, 1.58 h) | about **309,000 words** (the brief's 270,000 is low) |
| Raw JSON per word (30 cached answers, 4.31 h, four settings) | 359 bytes | about 110 MB |
| The same, gzip | 50 bytes | about **15 MB** (0.5 MB per audio hour) |
| Words per utterance | median 9, p95 50, max 298 | |
| Utterances holding more than one speaker | 762 of 2,768 (28%) | utterances alone are not valid speaker lines |
| Segments after the D-11 split rule | 1,032 per hour | about 31,000 |

Same words, two layouts, in-memory SQLite driven from Python on this Mac (a layout comparison, not a phone benchmark):

| | Words packed per segment | One row per word |
|---|---|---|
| Rows / database size | 30,913 / **15.2 MB** | 308,731 / **56.5 MB** |
| Insert all | 35 ms | 260 ms |
| Read a page of 100 segments with words | 0.12 ms | 0.57 ms |
| Load the whole segment index (idx, times, speaker) | 10.7 ms | not measured |
| Scan all text for a find | 14.1 ms | not measured |

## 2. Schema v2 at a glance

Six new tables, two new nullable columns on `recording`, no change to any other v1 table. Conventions follow C-03
(02-CONTRACTS.md:79): TEXT ids (`Ids.newV7()`), enums by name, every FK indexed, FKs RESTRICT, no REPLACE. The one
exception is `transcript_segment.id`, an INTEGER key, explained in D-11.

```
recording 1─* transcript 1─* transcript_chunk ··payloadKey·· provider_request
    │                  1─* transcript_segment *─1 speaker
    ├─* speaker
    └─* transcript_edit        (anchored to audio time, not to a transcript)
```

**`transcript`** — one version; the row exists from the moment it is requested.

| Column | Type | Notes |
|---|---|---|
| `id` | TEXT PK | v7 |
| `recordingId` | TEXT NOT NULL | FK recording, indexed |
| `audioSha256` | TEXT NOT NULL | FK audio_blob, indexed |
| `deviceId` | TEXT NOT NULL | `LocalPrefs.deviceId` of the device that made it |
| `provider` | TEXT NOT NULL | `DEEPGRAM` |
| `model` | TEXT NOT NULL | `nova-3` |
| `language` | TEXT NOT NULL | `multi`, `hi`, `en`, ... |
| `params` | TEXT NOT NULL | canonical query string, sorted by key then value, without `tag` |
| `createdAtMs` | INTEGER NOT NULL | |
| `completedAtMs` | INTEGER? | null = still being made |
| `activeHlc` | TEXT? | stamped on completion and when the user picks this version |

Current version = the completed row with the greatest `activeHlc`. No pointer column on `recording`, so no FK is added
to a v1 table, and switching back is one stamp that also merges by HLC.

**`transcript_chunk`** — the saved cutting plan. PK (`transcriptId`, `idx`).

| Column | Type | Notes |
|---|---|---|
| `transcriptId` | TEXT NOT NULL | FK transcript; the PK prefix serves as its index |
| `idx` | INTEGER NOT NULL | 0-based |
| `startMs`, `endMs` | INTEGER NOT NULL | window in original audio time, overlap included |
| `cuts` | TEXT NOT NULL | JSON `[[fromMs,toMs],...]`, original time, sorted, disjoint; `[]` = nothing trimmed (D-09) |
| `uploadMs` | INTEGER NOT NULL | audio actually sent = window minus cuts; the basis of the cost |
| `payloadKey` | TEXT NOT NULL | indexed; D-02 |
| `stitch` | TEXT? | JSON written at assembly (D-08) |

**`provider_request`** — the ledger. One row per submission, never reused.

| Column | Type | Notes |
|---|---|---|
| `id` | TEXT PK | v7; also sent to Deepgram as `tag` |
| `deviceId`, `provider` | TEXT NOT NULL | |
| `payloadKey` | TEXT NOT NULL | indexed |
| `state` | TEXT NOT NULL | `UPLOADING`, `SENT`, `DONE`, `FAILED`, `LOST` |
| `resubmitOfId` | TEXT? | FK self, indexed; the LOST row the operator agreed to pay for again |
| `uploadMs` | INTEGER NOT NULL | |
| `costMicroUsd` | INTEGER? | estimate from the list price, set at DONE |
| `providerRequestId` | TEXT? | from the response metadata |
| `httpStatus`, `errorKind` | INTEGER?, TEXT? | class words only, never a body |
| `startedAtMs`, `sentAtMs`, `endedAtMs` | INTEGER, INTEGER?, INTEGER? | |
| `responseGz` | BLOB? | last column; gzip of the exact response body (D-13) |

No list query selects `responseGz`; only the assembler reads it, one chunk at a time.

**`speaker`** — a person in a recording, not in a version.

| Column | Type | Notes |
|---|---|---|
| `id` | TEXT PK | v7 |
| `recordingId` | TEXT NOT NULL | FK recording, indexed |
| `ordinal` | INTEGER NOT NULL | shown as "Speaker N" when unnamed; not unique, two devices may both have a 2 |
| `name`, `nameHlc` | TEXT?, TEXT? | user data; same pattern as `userTitle` / `userTitleHlc` (Entities.kt:109-110) |

**`transcript_segment`** — one line on screen.

| Column | Type | Notes |
|---|---|---|
| `id` | INTEGER PK autogenerate | local only; the stable rowid Phase 6 needs |
| `transcriptId`, `idx` | TEXT, INTEGER NOT NULL | UNIQUE(`transcriptId`, `idx`); FK transcript |
| `startMs`, `endMs` | INTEGER NOT NULL | original audio time |
| `speakerId` | TEXT? | FK speaker, indexed; null when Deepgram gives none |
| `text` | TEXT NOT NULL | what is shown, searched and exported |
| `words` | BLOB NOT NULL | packed words of `text` |
| `machineText`, `machineWords` | TEXT?, BLOB? | null = never edited; else Deepgram's original |

**`transcript_edit`** — a user correction, anchored to audio time.

| Column | Type | Notes |
|---|---|---|
| `id` | TEXT PK | v7 |
| `recordingId` | TEXT NOT NULL | FK recording, indexed |
| `startMs`, `endMs` | INTEGER NOT NULL | first replaced word's start to last replaced word's end; always covers a word |
| `beforeText`, `afterText` | TEXT NOT NULL | machine words replaced; the user's words (`''` = removed) |
| `batchId` | TEXT NOT NULL | one save or one replace-all; the unit of undo |
| `hlc` | TEXT NOT NULL | when made |
| `revokedHlc` | TEXT? | undone or superseded; the row stays |

`recording` gains `sttLanguage TEXT?` and `sttLanguageHlc TEXT?` (D-14).

`toString()` of `transcript_segment`, `transcript_edit`, `speaker` and `provider_request` prints ids, counts and states
only, as the v1 entities do (Entities.kt:67-68, 126-128).

---

## 3. Resolutions

### D-02 — What marks audio as already paid for

**Selected:**

- **Chunk identity** is `payloadKey` = SHA-256 hex of
  `v1|<audioSha256>|<startMs>-<endMs>|<cuts JSON>|deepgram|<params>`. It names the audio and the settings, not the
  uploaded bytes, so a change in how a piece is packaged can never cause a second payment. `tag` is not part of it.
- **The plan is saved before the first submission.** All `transcript_chunk` rows go in with one transaction. If chunk
  rows exist, planning is finished and is never repeated.
- **The states and what a restart does:**

| State | Written when | On restart |
|---|---|---|
| `UPLOADING` | committed before the first byte leaves | upload never finished → `FAILED`, resubmit freely |
| `SENT` | committed **before the last block of the body is released** | answer is gone → `LOST`, ask the operator |
| `DONE` | same single UPDATE that stores `responseGz` | skip; already paid and held |
| `FAILED` | error status, or the connection broke before `SENT` | resubmit under the D-06 retry rules |
| `LOST` | connection broke or app died after `SENT` | blocked until the operator agrees |

- Withholding the last block (64 KB is enough) until `SENT` is committed is what makes `UPLOADING` provably
  incomplete on Deepgram's side. Deepgram answers a truncated body with 422 "Unable to read the entire client
  request" (docs/errors). Its docs do not state in words that such a request is free.
- A late answer still counts: `LOST → DONE` is allowed. This covers a Mac that sleeps past the 5-minute job lease
  (JobRunner.kt:135) and then receives the reply.
- **The database refuses a double submission.** A trigger beside the existing four (VaultDbFactory.kt:26-37), tested
  today against 13 insert and update cases in in-memory SQLite, all as expected:

```sql
CREATE TRIGGER IF NOT EXISTS no_double_submit BEFORE INSERT ON provider_request
WHEN EXISTS (SELECT 1 FROM provider_request p
  WHERE p.payloadKey = NEW.payloadKey AND p.deviceId = NEW.deviceId
    AND (p.state IN ('UPLOADING','SENT','DONE')
      OR (p.state = 'LOST' AND p.id IS NOT NEW.resubmitOfId
          AND NOT EXISTS (SELECT 1 FROM provider_request q WHERE q.resubmitOfId = p.id))))
BEGIN SELECT RAISE(ABORT, 'no-double-submit: this audio was already sent'); END
```

  The `deviceId` test is there so Phase 8 can insert the other device's paid rows without being refused.
- **The job.** One row per transcript: kind `TRANSCRIBE`, `recordingId` set, `dedupeKey = transcriptId`. `JobDao.enqueue`
  cannot be reused: it forces `dedupeKey = recordingId` (JobDao.kt:34) and re-queues only when the audio is not safe
  (JobDao.kt:57-60). Add one `enqueueTranscript(transcriptId, recordingId, nowMs)`. `progressDone` / `progressTotal`
  hold chunks. A LOST chunk ends the run `BLOCKED` with a new `JobErrorKind.MAYBE_CHARGED`; `unblockIfSpace` touches
  only `DISK_FULL` (JobDao.kt:147), so nothing re-queues it by accident.
- **Same settings, same audio:** requesting a transcript whose (`audioSha256`, `params`) already exists on this device
  returns that row instead of creating one. This is a check inside the insert transaction, not a unique index,
  because dropping an index later is a banned form (no-delete-scan.sh, the `DROP ... INDEX` pattern).

**Rationale:** The job row alone cannot carry this. `runHandler` turns any unexpected throw into a retry
(JobRunner.kt:126-129), so a bug after a paid request would resubmit it. The ledger and its trigger hold whatever the
runner does. Phase 1's harness cached by `sha256(audio)+canonical(params)` (01-CONTEXT.md D-14); this is the same key,
per chunk.

**Claude's discretion:** block size withheld; exact canonical encoding of `params`; whether to look up a LOST request
in Deepgram's request log by its `tag` and free it when the log shows a failure. The list endpoint returns status and
tags, and the `member` role has `usage:read`, so this can be added without a schema change. I would not build it now.

### D-04 — Which device transcribes, and what each one stores

**Selected:**

- `LocalPrefs` gets `AUTO_TRANSCRIBE`, per device. **Fold on, Mac off.** Either device can transcribe any recording by
  hand; the button on a device with auto off says it is a separate charge.
- Each device stores its own complete set: `transcript`, chunks, requests, segments, speakers, edits. Nothing is shared
  before Phase 8. Until then **the other device has no transcript unless it pays for its own**.
- **What makes the Phase 8 merge a union rather than a remap:**

| Data | Merge rule |
|---|---|
| `transcript`, chunks, segments, `provider_request` | insert what is missing; ids are v7 and immutable once complete. Segments travel by (`transcriptId`, `idx`), never by `id` |
| which version is current | greatest `activeHlc` |
| `speaker.name`, `recording.sttLanguage` | greatest HLC |
| `transcript_edit` | union; where two active edits overlap in time, the greater `hlc` shows and the other row stays |

- Edits can merge even when the devices hold different transcripts, because they are anchored to the recording's audio
  time and both devices compute the same recording id (02-CONTEXT.md D-09).
- Speaker ids are **random, not derived** from (recording, ordinal). Two independent runs can number the same people
  differently, and a derived id would silently attach a name to the wrong person. Phase 8 pairs speakers with the D-08
  matching function.

**Rationale:** Auto on both doubles every bill. The Fold has a background wake every 30 minutes, whether or not the
app is open (02-CONTRACTS.md C-05), while the Mac's ticker runs only while the app runs.

**Claude's discretion:** wording and place of the toggle. If the spine picks the Mac instead, no column changes.

### D-08 — Storing the per-chunk speaker mapping

**Selected:** `transcript_chunk.stitch`, one JSON value written when the transcript is assembled:

`{"ownsFromMs":3570000,"speakers":[{"label":0,"speakerId":"…","overlapMs":41200},{"label":1,"speakerId":"…","overlapMs":0}]}`

- `label` is Deepgram's number inside that chunk. `ownsFromMs` is the seam: earlier words come from the previous chunk.
- `overlapMs = 0` means the label was not heard in the overlap, so a new speaker was created. This is the evidence for
  the hour-1-to-hour-30 claim, and shows exactly where a match was a guess.
- One pure function serves three callers: `matchSpeakers(old, new)` takes two lists of (startMs, endMs, speaker) over
  the same stretch of audio and returns one-to-one pairs by greatest shared time, accepting a pair only when it covers
  at least half of the new label's speech there. Used for chunk to chunk, version to version (D-12), and Phase 8.
- Segments store the resolved `speakerId`; no read path opens `stitch`.

**Rationale:** The mapping is decided once, over all chunks, so it needs no table. **Limit, stated plainly:** overlap
matching cannot recognise a person who is silent during the overlap; they come back as a new "Speaker N". The schema
does not fix that. Giving both the same name is the remedy, and the screen should treat equal names as one person.

**Claude's discretion:** the half threshold, tie-breaking, and whether unmatched labels try a longer look-back.

### D-09 — Storing the silence time map

**Selected:** `transcript_chunk.cuts`, the removed ranges in **original** milliseconds, saved with the plan before
upload and included in `payloadKey`. Uploaded time `u` becomes original time by walking the list:

```
t = startMs + u;  for each cut [a,b) in order: if t >= a then t += (b - a) else stop
```

- A word **end** uses `t > a` instead of `t >= a`, so a word ending exactly at a cut does not stretch over the silence.
- Cut edges are the edges of the audio actually kept (whole Opus packets if D-07 cuts by packet), never the detector's
  raw estimate, so the map is exact by construction.
- The map is applied once, at assembly. `transcript_segment`, `transcript_edit` and every screen hold original time only.

**Rationale:** Storing original ranges keeps one time base in the database. Recomputing silence later could give
different ranges, which would move every timestamp and change the paid-for key.

**Claude's discretion:** thresholds and padding (D-09's audio side). If D-18 wants skip-silence without a second
detector, the union of `cuts` is a ready list of long silences for a transcribed recording.

### D-11 — Shape of the tables

**Selected:** the tables in section 2, with **words packed per segment, not rows**.

- **Packing:** four little-endian Int32 per word: `charStart`, `charEnd` (UTF-16 offsets into `text`), `startMs`,
  `endMs`. 16 bytes each, 4.9 MB at 30 hours. No variable-length coding. 30 hours is 108,000,000 ms and fits.
- Confidence, per-word language and speaker confidence are not copied. They stay in `responseGz`.
- **Segment rule:** start from Deepgram's `utterances`; split where the word's speaker changes; split again so that no
  segment exceeds 60 words, preferring a sentence end. `text` joins `punctuated_word` with single spaces.
- **All or nothing:** segments, new speakers, `stitch`, edits applied, `completedAtMs` and `activeHlc` are written in one
  transaction once every chunk is `DONE`. There is no half-built transcript state. Progress is the chunk count.

| Read path | How |
|---|---|
| Open a 30-hour transcript | one query for (`idx`, `startMs`, `endMs`, `speakerId`), about 31,000 small rows held in memory; gives the list length and the scrollbar |
| Scroll | `WHERE transcriptId = ? AND idx BETWEEN ? AND ?` on the unique index; no paging library |
| Word at a playback position | binary search the in-memory index, unpack that one segment, binary search its words |
| Tapped word to a time | character offset in the text layout, binary search `charStart`, read `startMs` |
| Find | scan `text` of the current version in Kotlin with `ignoreCase`, off the main thread; SQLite's own case folding is ASCII only |
| Rename a speaker | update one `speaker` row; names are never copied into segments |

**Rationale:** No read path asks for a word without its segment. Rows cost 3.7 times the space and gain nothing.
Splitting on speaker is required, not cosmetic: 28% of measured utterances mix speakers.

**Search later (Phase 6, not built):** `text` always holds the shown words, so a trigram FTS5 table can index that one
column. The INTEGER key gives it a rowid that `VACUUM` cannot renumber. That Room 3's external-content mode accepts
this entity unchanged is UNVERIFIED; the Phase 1 test used a standalone FTS table (SpikeDatabase.kt:17-22). Phase 6
must limit results to current versions and adds the Latin-folded form promised in 01-CONTEXT.md D-12.

**Claude's discretion:** 60-word cap; window size; DAO file split (one `TranscriptDao` plus one `ProviderRequestDao`
is enough); decoder location, in `CM/` because the screens use it.

### D-12 — How edits and names survive a re-transcription

**Selected:** they belong to the **recording**, so nothing is copied. A new version is a new `transcript` with new
segments; older versions stay complete and selectable.

**Speaker names.** `matchSpeakers` pairs the new version's voices with those of the version that was current. A pair
reuses the existing `speaker` row, name included. An unpaired voice gets a new row with the next `ordinal`.

**Making an edit.** The user saves a segment's full text. The app compares it word by word with the machine words and
writes one `transcript_edit` per changed run. A pure insertion is widened to include a neighbouring word, so every edit
covers some audio. Earlier active edits shown in that segment are stamped `revokedHlc` in the same transaction; if one
of them reaches into a neighbouring segment, the two are compared as one unit.
Find-and-replace does the same for every match under one `batchId`. Undo stamps `revokedHlc` on the batch.

**Applying edits:** one function, `applyEdits(transcriptId)`, always starts from the machine words. For each active edit:

1. Look for `beforeText` as a run of machine words starting within 1.5 s of `startMs`; take the nearest and replace it.
2. Otherwise, replace the words whose midpoint lies inside `[startMs, endMs)`.
3. Otherwise (the new version heard nothing there), insert `afterText` at that time in the nearest segment.

If the replaced run crosses segments, the text goes to the one with the most covered time. Inserted words share the
span evenly, so tap-to-seek keeps working. A segment left with no words keeps its row and is not drawn.

It runs on completion of a new version, on switching version, on every edit or undo, and later on merge. The first
change to a segment copies `text` / `words` into `machineText` / `machineWords`; a revoked edit copies them back.

**What this does not promise:** a user edit always wins, even where the new model now hears the passage correctly. And
replace-all corrects the places it matched, not a fresh misspelling that a new version puts somewhere else.

**Rationale:** STT-06 names both speaker names and manual edits (REQUIREMENTS.md, STT-06). A whole-segment override
fails because the new version cuts segments differently, and it would freeze correct words the user never touched.
Editing in place with no edit rows fails because the new version has nothing to read. The no-delete scan bans
replacing rows, and this design never needs to.

**Claude's discretion:** the 1.5 s window; the diff algorithm (segments are at most 60 words, so the simple quadratic
one is fine); comparing `beforeText` ignoring case and punctuation.

### D-13 — Keeping Deepgram's raw answer

**Selected:** **keep every answer, exactly as received, gzipped, in `provider_request.responseGz`.** Not a vault file.

- Size: about 0.5 MB per audio hour, 15 MB for 30 hours, roughly 370 MB a year at two hours a day.
- `DONE` and the body are written by one UPDATE. There is no moment when a paid answer exists without its ledger row,
  or the reverse.
- Assembly is a function from stored answers to rows. A crash during assembly, or a better segment rule later, reruns
  it with no network and no charge.
- Decompress and parse one chunk at a time: a one-hour answer is about 3.7 MB of JSON.
- It is transcript content: never logged, never exported by accident, and included when Phase 5 plans its backup.

**Rationale:** The answer cannot be fetched again (section 0), so losing it means paying again. `VaultStore.commit` is
built for audio only: it verifies, sniffs the extension and refuses unknown ones (VaultStore.kt:94-97, :108-129). A
file would need a second commit path, a new startup check and a rule for orphans. The column needs none. It also
satisfies "store Deepgram output verbatim" (01-CONTEXT.md D-12) even after text is split into segments.

**Ceiling:** the database file grows by the figures above. If a full-file backup becomes slow, moving old bodies out is
an additive change.

**Claude's discretion:** gzip level.

### D-14 — Where the language choice lives

**Selected:**

- **Per recording:** `recording.sttLanguage` (null = follow the global setting) with `sttLanguageHlc`.
- **Global:** `LocalPrefs` key `STT_LANGUAGE`, default `multi`. Per device, not synced.
- **What was actually used:** `transcript.language` and `transcript.params`, never changed afterwards.
- `multi` sends the locked C2 request, hints included. A pinned language sends `language=<code>` without
  `language_hint`, which Deepgram ignores for any other `language` (listen-pre-recorded reference).
- Changing either setting never starts a transcription. For a recording that already has one, the screen offers
  "Transcribe again" with the cost, and that is a new version under D-12.

**Rationale:** The behaviour is already decided by STT-03 (REQUIREMENTS.md): multilingual default, one language per
recording or globally. Only its storage was open. STT-03 is marked complete for Phase 1's measurement, but no v1 column
stores the choice, so Phase 3 has to. Global preferences already live in `LocalPrefs` (LocalPrefs.kt:24-25).

**Claude's discretion:** how many languages the picker shows. Whether `diarize_model=v2` works with the Nova-2 fallback
is UNVERIFIED; check before offering Nova-2-only languages.

---

## 4. Migration v1 to v2

1. Add the six entities and two columns; set `version = 2` in `VaultDatabase.kt`. The two `RecordingEntity` fields get
   Kotlin defaults of `null`, so existing constructor calls still compile.
2. Use `autoMigrations = [AutoMigration(from = 1, to = 2)]`. The annotation is present in the 3.0.3 artifact in the
   Gradle cache. Every change is a new table or a nullable column with no key or index, which should need no table
   rebuild. **Prove it:** read the generated class and fail if it contains a table drop. If it rebuilds
   `recording`, write the migration by hand with `CREATE TABLE`, `CREATE INDEX` and `ALTER TABLE ... ADD COLUMN` only.
   The no-delete scan reads source sets, not generated code, so it would not catch this.
3. Extend `NoDeleteTriggers.SQL`, which runs on every open (VaultDbFactory.kt:39-41):
   - `no_delete_<table>` for all six tables, and `no_double_submit` (D-02);
   - `segment_machine_text_kept`: the machine text is copied from the shown text, once, before that text can change,
     and never changes afterwards (tested today, 7 cases);
   - `edit_immutable`: only `revokedHlc` may change;
   - `paid_answer_kept`: a non-null `responseGz` never changes, and `DONE` never becomes another state.
4. Tests: a `MigrationTest` case 1 → 2 with v1 rows in every table, all surviving; `TABLES` and `UNIQUE_INDICES`
   extended. `NoDeleteTriggerTest` compares the exact set of trigger names (`assertAllGuardsHold`), so the new names
   must be added. That extends the contract; it does not weaken it.
5. No data backfill: v1 holds no transcripts.

**The freeze check needs no change.** `schema-freeze-check.sh` loops over the files on `origin/main` only, so it keeps
protecting `1.json` and ignores a new `2.json` until that lands. `ci.yml:81-84` separately requires the generated
`2.json` to be committed and equal to the build's output. After the merge, `2.json` is protected the same way.

**Planning rule that follows:** `2.json` freezes the moment it reaches main. All six tables must be right in the first
PR that carries it, or the correction is a v3. Either merge Phase 3 as one PR, or merge the schema only after the
assembly, edit and ledger code has run against it.

## 5. Trust contracts

| # | Must be provable | How |
|---|---|---|
| T-01 | A `DONE` chunk is never submitted again | Fake Deepgram counting POSTs; kill after chunk k of n, reopen the database, finish: exactly n POSTs |
| T-02 | A `SENT` chunk is not resubmitted without consent | Stop the fake after the whole body and before the reply; relaunch: zero POSTs, job `BLOCKED/MAYBE_CHARGED`; after consent: one POST whose row has `resubmitOfId` |
| T-03 | `UPLOADING` means the body was incomplete | The fake records bytes received at the instant the row turns `SENT`: fewer than Content-Length |
| T-04 | The database itself refuses a double submission | Trigger test: every state × with and without `resubmitOfId` × same and other device |
| T-05 | The answer and `DONE` are atomic | Fail the UPDATE: no row has `DONE` without a body, or a body without `DONE` |
| T-06 | Rebuilding costs nothing | Assemble twice from stored answers with a client that throws on any call; identical segments |
| T-07 | Times are exact after trimming | Property test: random cuts, map to uploaded time and back, for every kept instant and both edges; result rises steadily and stays inside the window |
| T-08 | Edits and names survive a new version | Synthetic versions with different words, segment breaks, speaker order and ±150 ms shifts: every active edit's `afterText` appears once; every name stays on the same voice |
| T-09 | The machine text is never lost | Edit, replace all, undo: text and words equal the original bytes; the trigger refuses a direct overwrite |
| T-10 | A rename shows everywhere | Rename changes exactly one row; every version shows it |
| T-11 | 30 hours reads fast enough | A generated 310,000-word transcript in the real Room database: index load, page read, find and replace-all timed on the JVM **and on the Fold**; the section 1 figures are not evidence for a phone |
| T-12 | v1 data survives | `MigrationTest` 1 → 2, plus the check on the generated migration |
| T-13 | Nothing personal is logged | `toString` tests with a marker string in text, name, edit and answer |

T-01 and T-02 also depend on the client timeout being longer than Deepgram's 10-minute limit. A shorter one would make
the app create its own LOST chunks.

## 6. What a planner must read

- `CM/db/Entities.kt`, `CM/db/VaultDatabase.kt`, `CM/db/JobDao.kt:20-62` (why `enqueue` cannot be reused)
- `JC/db/VaultDbFactory.kt` (triggers on open); `JC/jobs/JobRunner.kt:71-130` (leases, throw becomes retry)
- `CM/db/RecordingDao.kt:167`: the library query already joins only `DOWNLOAD_AUDIO` jobs, so a second kind is safe
- `JC/core/Hlc.kt`, `JC/core/Ids.kt`, `JC/app/LocalPrefs.kt:24-60`
- `JT/db/MigrationTest.kt`, `JT/db/NoDeleteTriggerTest.kt`
- `scripts/no-delete-scan.sh`, `scripts/schema-freeze-check.sh`, `.github/workflows/ci.yml:71-84`
- 02-CONTRACTS.md C-03, C-04, C-05, C-16; 01-CONTEXT.md D-12, D-14
- Deepgram docs, read 2026-12-28: pre-recorded-audio, errors, callback, tagging, using-logs-usage, requests/list

## 7. Open questions

1. **For the operator: SC-2's wording.** It asks for something the provider does not offer without a server. Proposed:
   "resumes the same transcription: finished parts are never sent again, and a part whose answer was lost is sent again
   only after the user agrees to the possible second charge." No governing document settles this; ROADMAP creates it.
2. **For the operator: one device until Phase 8.** SC-3 and SC-4 name both apps, but only the transcribing device will
   have a given transcript. Is paying twice for the few test recordings acceptable, with everything else on the Fold?
3. **Not verified: whether Deepgram charges** for a request whose client disconnected during processing, for a 5xx, or
   for a 504. Its docs do not say. The design assumes a dropped connection may be charged and an error status is not;
   the second half is an assumption, checkable in the usage log after the first real failure.
4. **For the D-07 owner:** chunk length sets both the size of a possible loss and how often speakers must be matched.
   Shorter chunks lose less money and match more often. The schema accepts any length.

Not verified on a device: every timing in section 1. Not built or compiled: the entities and the AutoMigration.
