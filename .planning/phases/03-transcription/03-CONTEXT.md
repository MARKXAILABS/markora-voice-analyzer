# Phase 3: Transcription - Context

**Gathered:** 2026-12-28
**Status:** Ready for planning. P-1 and P-2 were answered by the operator on 2026-12-29 (see "Operator answer of 2026-12-29" below); P-3 and P-4 still await the operator and are planned on their working assumptions
**Method:** discuss-architect-fleet. 23 gray areas, four opus architects: a SPINE over all 23, plus provider/jobs, data and screens specialists. Every divergence below was settled at source, and both readings are named. Full resolutions: `_discuss/D-spine.md`, `D-provider.md`, `D-data.md`, `D-screens.md`. **Where one of them differs from this file, this file wins.**

Path prefixes: `CM/` = `shared/src/commonMain/kotlin/com/markxailabs/markora/` · `JC/` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/` · `DM/` = `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/` · `AM/` = `androidApp/src/main/kotlin/com/markxailabs/markora/`.
Evidence words: **[read]** = read at source while adjudicating. **[architect]** = one architect's measurement or reading, not repeated here; prove it before relying on it.

<domain>
## Phase Boundary

Every safe recording becomes an editable transcript with speaker labels and word times, made by Deepgram under the user's own key, surviving crashes without ever sending or paying for a finished part again. The player follows the transcript. Recordings of up to 30 hours work end to end.

Requirements: STT-01, 02, 04, 06, 07, 11, 12, UI-01, UI-03. (STT-13, silence trimming before upload, left this phase on 2026-12-29: D-09.)

Out of scope, and must not be painted into a corner: summaries, key terms, the global language setting and the cost meter (Phase 4), backup (Phase 5), search (Phase 6), memory (Phase 7), two-device sync (Phase 8), clean view (STT-09, later), microphone notes (D-22), silence trimming before upload (STT-13, later; D-09).
</domain>

<awaiting_operator>
## Operator answer of 2026-12-29, and what still awaits the operator

**The answer.** The coordinating session put P-1 to P-4 to the operator, including the line "may cost about US$0.31 again". The operator replied, verbatim: "there is any budget limit we have 200$ free credit of deepgram and claude so use as much you want". That is all the operator wrote. The reading that follows is the coordinating session's, passed to the planning session on 2026-12-29, and is recorded as that and no more: money is not a limit. It settles P-1 and P-2 and lifts the proof budget in D-10. P-3 and P-4 are not about money and were not answered.

**Still awaiting the operator (plan on the working assumption; do not treat it as approved):** P-3 and P-4.

| # | Point | Working assumption for planning | Decision |
|---|---|---|---|
| P-1 | ROADMAP criterion 2 ("same provider job, no second submission and no second charge") cannot be met word for word by direct requests | **Answered 2026-12-29.** Criterion 2 is reworded in ROADMAP.md: finished parts are never sent or charged again; only the one part whose answer was lost is sent again, automatically and within a stored bound, and it may be charged once more (about US$0.31). The tap before that re-send was a money guard only and is gone | D-01, D-06 |
| P-2 | STT-13 silence trimming is marked "operator to review", and one architect advises dropping it | **Answered 2026-12-29.** Deferred out of Phase 3: its only stated purpose is to cut the bill (REQUIREMENTS.md), and cost is waived. Only the time map ships, so trimming can be added later without touching old transcripts | D-09 |
| P-3 | The quick voice note needs a roadmap entry | Its own small phase after Phase 3; Phase 3 builds nothing for it | D-22 |
| P-4 | Files that are not Opus and run over 90 minutes | Refused before any spend, with a plain message. Plaud MP3s are the exception: see D-03 | D-03 |

Criterion 2 is verified against its reworded text in ROADMAP.md. "Sent" there means a complete upload: a part whose upload never finished was never sent, and starts again under the ordinary retry rules. The source of the acceptance is the operator's sentence above, as read by the coordinating session and reported to the operator on 2026-12-29. If the operator corrects that reading, D-01 and D-06 go back to "ask first" and nothing else moves.
</awaiting_operator>

<decisions>
## Implementation Decisions

### A. Provider and jobs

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
  - **Android background:** the worker stops waiting at 9 minutes (WakeWorker.kt:70 [read]). No new chunk starts unless the app is on the screen **at that moment** or a worker holds the process for at least 6 minutes more. When the app leaves the screen with a transcript outstanding, a run of the worker is asked for at once, under a unique name of its own, so that one already running does not swallow it; of several ends the latest counts. So the chunk under way keeps its time. No foreground service in this phase (02-CONTEXT D-30). *Amended 2027-01-01 (review, PL-CR-01, T-03-10-2): "on the screen" was asked once, when the worker started, so leaving the app during a long run cut off the next chunk, which was paid twice; the second time the run stopped.*
  - *Divergence 1, where the answer lands:* the provider architect proposed that Deepgram's callback PUTs the result into an upload session in the user's own Drive, the only design found that could meet criterion 2 literally. The spine and data architects chose direct requests. **Direct wins on precedent:** PROJECT.md Key Decisions (operator, 2026-12-01) says recordings are "sent straight to Deepgram", and 02-CONTEXT D-18 / T-11 say nothing is ever written in Drive. Only the operator can change either. It was option B of P-1; the operator's answer of 2026-12-29 made the reword (option A) the outcome, so it is not planned. `callback_method=put` exists [read]; nobody has tested it against Drive.
  - *Divergence 2, a lost answer:* the spine's file resends once automatically; provider and data ask first. On 2026-12-28 **ask first won**, because criterion 2 forbade an unasked second charge. **Superseded 2026-12-29:** the operator waived the cost and criterion 2 is reworded, so the spine's reading applies: one automatic re-send, then ask (D-06). Billing after a disconnect is still not documented; S-2 measures it.
  - *Divergence 3, when `SENT` is written:* the spine wrote it after the last byte was handed over. Provider and data write it before the last block leaves. **Before wins:** a crash between the last byte and the commit would otherwise look like an unfinished upload and be charged twice.
- **D-02 — What marks audio as already paid for.** — **Reversibility:** costly — changing the key makes paid audio look unpaid.
  - `payloadKey` = SHA-256 of `v1|<audioSha256>|<spans JSON>|deepgram|<params>`. It names the audio and the settings, not the uploaded bytes, so repackaging never causes a second payment. `params` is the canonical query string (sorted). `tag` and `extra` stay out. A pinned test vector freezes the encoding.
  - **Paid = a `provider_request` row in `DONE` with its answer.** Before each send, look up `DONE` by `payloadKey` and use it. Duplicates (`duplicateOfId`) share the audio hash, so they share the payment. **Amended 2026-12-29:** each row also names the recording whose job sent it (`recordingId`, D-11). The payload key alone cannot say that: a 504 re-plan changes it, and a duplicate shares it. Using a kept answer writes no row, so a duplicate is charged nothing.
  - **The database refuses a double submission:** a `no_double_submit` trigger (SQL in D-data.md, D-02) aborts an insert when this device already has an `UPLOADING`, `SENT` or `DONE` row for the key, or a `LOST` one that the new row does not name in `resubmitOfId`. **Amended 2026-12-29 from research (03-RESEARCH.md Pattern 4, every insert case executed):** that trigger alone accepts a second automatic re-send and lets a re-send whose upload broke reset the bound. Use the pair in 03-RESEARCH.md "The amended guard" as corrected on 2026-12-29: `no_double_submit` with `AND (q.state <> 'FAILED' OR q.httpStatus = 504)`, plus `no_auto_resend_twice`, which also refuses a row that names a row which already has a possibly charged child (one that is not `FAILED`, or is `FAILED` with status 504). (Corrected in the plan check, second pass, from two findings executed in SQLite: as first written the pair refused the send the user agrees to after "lost, then timed out", and by itself it accepted a repeat of the timeout path. The SQL of record is that block in 03-RESEARCH.md; 03-CONTRACTS.md C-03 says what the pair does not bound.) **Amended 2026-12-29, after 03-01 and before the freeze:** both triggers judge a row only when it arrives as `UPLOADING`. Rows of a restore (Phase 5) or a merge (Phase 8) arrive in their final state, and `LOST → DONE` (D-01) made the earlier text refuse valid history; live sends are judged as before. So every live send must arrive as `UPLOADING` by construction: the one insert that live code can reach writes that word itself (03-CONTRACTS.md C-05). The user's tap is stored in the new nullable column `provider_request.agreedAtMs` on the lost row, so it survives a kill and never carries over to the next loss. An ordinary retry after a `FAILED` row copies that row's `resubmitOfId`. A 504 re-plan updates the chunk's `spans` and `payloadKey` and inserts the new `UPLOADING` row, naming the 504 row, in one transaction. At startup one sweep in `AppGraph`, before the lane starts, turns this device's `UPLOADING` rows into `FAILED` and `SENT` rows into `LOST`.
  - Asking again with the same audio and settings returns the existing transcript, free, and the dialog says so.
  - *Divergence:* the spine keyed a chunk by its index and a planner version; provider and data key by the spans. **Spans win:** two devices, or a re-planned part, can cut differently, and an index key would then name two different pieces of audio.
- **D-03 — What is uploaded, and on which network.** ⏳ *The length limit awaits the operator (P-4).*
  - **Ogg/Opus:** always a rebuilt single-stream Ogg (D-07). Packets are copied, never re-encoded. This drops Plaud's second, non-audio stream, which Android's Ogg readers already failed on (OggDemux.kt KDoc [read]). `Content-Type: audio/ogg`.
  - **Other formats:** the vault file as is, up to **90 minutes** and 2 GB. Longer: "This file is too long to transcribe in this format", before any spend.
  - *Divergence:* provider said 110 minutes, the spine 90. **90 wins:** at the one measured rate (287.4 s per hour, G2-stt.md:843 [read]) 110 minutes needs about 527 s of Deepgram's 600 s, on a single sample.
  - **Plaud files are not all Opus:** 3 of 20 on the Mac are MP3 (evidence/raw/sc2-import.md:15-16 [read]). The first plan counts Plaud MP3s by length (count and longest only). If any is, or can be, over 90 minutes, splitting MP3 on frame boundaries is **in** this phase, because STT-11 covers every Plaud recording.
  - Any network, no Wi-Fi switch: 15.36 MB per hour (G1-ingest.md:80 [read]), and downloads already run on any network. The upload is streamed with a known length; no upload file stays on disk.
- **D-04 — Which device transcribes: the Mac, by default.**
  - One per-device switch, "Transcribe new recordings on this device" (`LocalPrefs`, new keys, not synced). **Mac on, Fold off.** It governs `PLAUD` and `DRIVE` recordings, which both devices can hold under the same id (02-CONTRACTS C-11). A manual `IMPORT` exists on one device only and is transcribed there whenever that device has a key.
  - With the switch off, the detail reads "Not transcribed here" with a **Transcribe** button, the cost, and "Your Mac may already have done this; this is a separate charge".
  - Until Phase 5 or 8 carries answers across, the Fold shows a transcript only for what it transcribed itself. That is a real daily-use loss, and one switch removes it at double the cost.
  - *Divergence:* data chose the Fold (it wakes every 30 minutes, and the Mac works only while the app runs). Provider and spine chose the Mac. **The Mac wins:** a lost answer costs money and a tap, Android stops waiting after 9 minutes while one hour of audio took 287 s, and the Mac app keeps working from the menu bar with its window closed (02-CONTEXT D-04).
- **D-05 — Automatic for new recordings, one question for old ones.**
  - **New** = `recording.discoveredAtMs` later than the moment this device's switch was on and a key first saved, and, unless it came in by Import or the watched folder, also **recorded** (`recordedAtMs`) after that moment. For a file from Drive that is the time it was created there; where that is not known, it waits for a yes. Queued as soon as the audio is safe. Duplicates never. *Amended 2027-01-01 (review, MO-CR-02): by arrival alone, a key saved before Plaud was connected made two years of recordings new, and up to 36 hours of them were sent and charged without the question that the next line promises. A recording made shortly before the key was saved now waits for a yes.*
  - **Older recordings:** one banner with real numbers ("21 recordings aren't transcribed. About 14 hours, about US$4.40"), actions "Transcribe all…" (confirmation with count, hours, cost) and "Not now". Each keeps its own Transcribe button. Only a device whose switch is on shows the banner.
  - **Flood guard:** automatic queueing stops at **36 hours of audio in any rolling 24 hours** (about US$11.23); the rest goes to the banner.
  - Estimate: length × US$0.0052 per minute for `multi`, US$0.0043 for one language, always "about" (Deepgram pricing, pre-recorded, pay as you go [read]). One constant each. The meter is Phase 4.
  - *Divergence:* US$5 per 24 h (provider), any batch over US$10 (spine), 36 h per 24 h (screens). **36 hours wins:** US$5 would stop a single 30-hour recording (US$9.36), which STT-01 wants automatic. A per-batch limit misses a sync fault that finds recordings a few at a time.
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
  | 200 that does not parse, or covers less audio than was sent (only for Ogg, or a length the app counted itself) | stored as `DONE` first, then `Failed(API_CHANGED)`, never sent again | "Needs an app update. Your paid result is kept." |

  - New `JobErrorKind` values (stored by name, no migration): `MAYBE_CHARGED`, `NO_CREDIT`, `REJECTED_AUDIO`.
  - **Attempts restart at 0 whenever a chunk becomes `DONE`.** Retry keeps finished parts: "28 of 33 parts are done and kept."
  - **The automatic re-send is bounded per part, and the bound is stored (amended 2026-12-29).** `MAX_AUTO_RESEND = 1`. A lost or timed-out submission may be followed by an automatic one only when its own `resubmitOfId` is null, that is, when it was not itself a re-send. The check reads `provider_request` rows on every start. It never uses memory or `job.attempt`, so a restart, a retry of another part, or "attempts restart at 0" cannot reset it, and a runaway loop is impossible. A tap on "Try again anyway" allows one more send and no further automatic one. Without a tap, the most one part can add is one extra charge, about US$0.31. The number is 1 because ROADMAP criterion 2 says "charged once more" and the spine architect's reviewed design was one automatic re-send; raising it means rewording the criterion.
  - A 504 re-plans that part with a shorter core before it is sent again (D-07 allows it, since the part has no paid answer). The first time is automatic; after that it follows the user's retry.
  - **Complete uploads that end in 500, 502 or 503 are bounded too (2026-12-29, research Pitfall 2).** At most 3 for one part, counted from `provider_request` rows; then the job is `Failed` with "Retry transcription". `job.attempt` alone would allow 11, and whether a 5xx is billed is not documented.
  - One shared cause gives one banner, never a list of failed rows. Provider error bodies are never shown or logged (02-CONTEXT D-28). No copy may say "you were not charged": Deepgram's docs do not say.

**Traps in today's code for this group.** All [read]:

| Trap | Source | What the plan must do |
|---|---|---|
| No timeout is configured; OkHttp's default read, write and connect timeouts are 10 s | HttpClients.kt:33-38; okhttp 5.5.1 class file | D-20 timeouts, or every long request is abandoned after it is paid for |
| Ktor sets `retryOnConnectionFailure(true)`; OkHttp's retry interceptor handles connection failures, 408 and 503, and holds back only for one-shot bodies. Ktor's streamed body is one-shot; a `ByteArray` body is not | ktor-client-okhttp 3.6.2 and okhttp 5.5.1 class files | Always stream the body; T-03 |
| `due()` and `nextWakeAt()` have no kind filter, and a runner without a handler ends the job `FAILED` | JobDao.kt:80-95; JobRunner.kt:120-121 | Kind filters before a second runner exists |
| `enqueue` forces `dedupeKey = recordingId` and re-queues only recordings that are **not** safe | JobDao.kt:34, :54-62 | New `enqueueTranscript` and `retryTranscript` statements, tested on a safe recording |
| `attempt` never resets on progress | JobRunner.kt:93-97 | Reset per finished chunk |
| A timer wake runs a full Plaud sync first; jobs are skipped when the Plaud account differs; `runDue` waits for its whole batch | AppGraph.kt:160-203; JobRunner.kt:58-69 | The separate lane |
| An unexpected throw in a handler becomes a retry | JobRunner.kt:126-129 | The database trigger is the backstop |

### B. Long recordings

- **D-07 — Cutting: 55-minute cores, 2 minutes of overlap, one part at a time.**
  - A chunk is an ordered list of **spans** `{role: SAMPLE|OVERLAP|CORE, srcStartMs, srcEndMs}`. The same list builds the upload, maps times back and names the payload (D-02). It is saved before the chunk is sent.
  - Up to 60 minutes: one chunk, one span. Longer: cores of 55 minutes, each later one preceded by 2 minutes of overlap and at most 3 minutes of voice samples (D-08), so no upload passes 60 minutes. A last core under 5 minutes joins the one before. 30 hours = 33 chunks and at most 160 extra minutes.
  - Parts run in order, because samples come from earlier answers. Each core starts where the previous one ended, so a part with no paid answer can be re-planned shorter. `progressDone` / `progressTotal` count parts.
  - Cuts fall on Opus packet boundaries. A small Ogg page writer goes beside the reader and reuses `crc` and `opusPacketSamples` (OggOpusReader.kt:222, :250 [read]).
  - **Joining:** in the middle minute of the overlap, find the longest stretch where neither answer has a word and cut there; with no common gap of 300 ms, cut in the exact middle. A word belongs to the side its midpoint falls on. Text is never compared. Words in `SAMPLE` spans are never shown. *(2027-01-01: one exception, 03-CONTRACTS.md C-09 step 3: where a pause is filled from the other answer, text may hold a word back, never bring one in.)*
  - `OggOpusReader` reads the whole file on opening and keeps one object per page (OggOpusReader.kt:39-59 [read]). Keep one reader open per run and measure memory on the Fold with the 30-hour file.
  - *Divergence:* 2 minutes (provider) or 30 seconds (spine); the 55-minute core was agreed. **2 minutes wins:** STT-12 requires matching "through the overlap regions", 30 seconds holds too few speakers, and the spine itself falls back to 2 minutes if samples fail. It costs about US$0.25 more over 30 hours. The spine's "cut at the quietest point" is dropped: the join already picks a word gap, and cutting must not need a decoder.
  - The 10-minute limit is real [read]. Spike S-4 runs one hour three times; if any run passes 7 minutes, the core drops to 30 minutes.
- **D-08 — Keeping a speaker the same person: overlap plus voice samples, if the spike proves them.**
  - One pure function, `matchSpeakers`, maps new labels to known speakers by shared speaking time. It serves chunk to chunk, old run to new run (D-12) and later Phase 8. A label with at least 5 s of evidence and at least 60% of it for one speaker becomes that speaker. Several labels may map to one, which heals splits. Otherwise a new "Speaker N". A wrong merge is worse than a visible split.
  - **Samples:** each later chunk starts with short clips of the known speakers who have under 10 s in the overlap: 15 s each, at most 12 speakers, taken from stretches where only they talk, chosen once and never replaced.
  - **Spike S-3 decides before the feature is planned in detail:** three hours, with and without samples. If samples do not beat overlap alone, or under 95% of speaking time is labelled right, drop them. The span format does not change.
  - *Divergence:* data chose overlap only; provider and spine add samples, and both are unsure. **Samples behind the spike win:** a person silent for the overlap gets a new number, and criterion 3 needs the same label in hour 1 and hour 30. Deepgram's documentation makes no promise about labels between requests, and nobody has shown that spliced samples help its diarizer.
  - If overlap alone ships, the evidence must say that criterion 3's speaker clause is not guaranteed.
- **D-09 — Silence trimming: not in this phase (operator answer of 2026-12-29, P-2).** STT-13 moved to the later list in REQUIREMENTS.md. No trimming plan is written.
  - **What ships:** the time map only. The span list of D-07 already maps any upload back to original audio time, and `payloadKey` (D-02) already names the spans, so trimming later is "a span list with gaps": new runs only, no change to storage, to seeking or to any old transcript. T-08's property test must include span lists with gaps between `CORE` spans.
  - **What does not ship:** no silence detector, no sound-level interface in `PlatformServices`, and no move of the vendored Concentus out of `desktopApp` (02-CONTEXT D-29 / C-02 stay exactly as they are). A recording with no speech is uploaded like any other; "No speech found" is a completed run whose answer holds no words.
  - **Rule kept for whoever builds it later (not planned now):** leave out only silent runs of 30 s or more, keeping 1 s at each side, on Opus files only; silent = below both -45 dBFS and the local noise floor + 6 dB for the whole run; when in doubt, keep the audio.
  - *Divergence:* provider said not in this phase (a third off one hour saves about 10 cents, and quiet speech cut before upload vanishes without a sign). The spine said build it. On 2026-12-28 it was left to the operator as a scope cut. **Settled 2026-12-29:** REQUIREMENTS.md gives STT-13 one purpose, "cuts the bill on long recordings"; the operator waived cost, so it is deferred.
- **D-10 — Proving 30 hours without a 30-hour Plaud recording.** The operator chose internet audio (2026-12-28).
  - **Material:** LibriVox, *Crime and Punishment* (Version 4, Dramatic Reading), a cast of readers, public domain; archive.org item `crimeandpunishment_1911_librivox`, 42 files, 21.3 hours, **615 MB** at 64 kbps [read from the item's metadata]. The operator was told the source and this size in the coordinating session's report of 2026-12-28 and did not object, so the "tell them first" condition is met.
  - **Build:** join it, repeat the first 8.7 hours at the end to reach 30, and insert Phase 1's one-hour Hindi conversation file near the start and near the end, trimming the repeat to keep 30 hours. Add long stretches of quiet room noise with a few quiet spoken lines inside (parts with no words must still join correctly, and quiet speech must still be transcribed). Encode once to Plaud's shape and import it through the normal importer.
  - **Stages:** (0) CI, free: a synthetic 30-hour file against a fake Deepgram that renumbers speakers on every request, with a kill at every state. (1) A real 3-hour run, which is also S-3. (2) The 30-hour run, once. Answers are kept, so later fixes to the builder re-run free.
  - **Pass:** 33 of 33 parts `DONE`, each under 600 s; the last word within 5 s of the last speech; times never go backwards; no gap over 2 s where the source has speech; at least 95% of word time in the repeated part carries the same speaker as in the original; the quiet lines present; one forced kill, with Deepgram's request count equal to the submissions in the ledger.
  - **Spend: no budget (operator, 2026-12-29).** No test, spike or proof is cut, shrunk or limited to one repeat to save money. Expected about US$15 from the Deepgram free credit: the 30-hour run about US$10.20, spikes and re-checks about US$4.50; each full repeat of the long run about US$10 more. The runner keeps a ledger and has a **runaway stop at US$60**. That is protection against a loop, not a budget: it is far above every planned run and several re-runs, and raising it is one constant recorded in the evidence. The free credit is US$200 in total and one-time, and the operator's own library draws on it later, so every plan that spends states its expected spend. This replaces Phase 1's US$5 cap, which covered that harness (01-CONTEXT D-33).
  - **What it cannot prove, to print in the evidence:** accuracy on Plaud's microphone, far or overlapping voices over a day, Hinglish at length, Plaud's own 30-hour file layout, the Fold transcribing 30 hours alone. Criterion 3's "a real 30-hour recording" is met by the operator's substitution, not literally.
  - *Divergence:* the spine used four solo readers plus the conversation; provider used one dramatic reading with a repeat. **The dramatic reading wins** because one file already holds many voices and the repeat gives ground truth for hour 1 against hour 30 with no labelling. The spine's conversation, quiet stretches and planted lines are kept.

### C. Data

- **D-11 — Schema v2: six new tables, no change to any v1 table.** — **Reversibility:** one-way — `2.json` freezes when it reaches main (02-CONTEXT D-15); a mistake after that needs a v3 migration. The v1 freeze was an operator checkpoint, so the merge that carries `2.json` is one too.

  | Table | Holds | Key points |
  |---|---|---|
  | `transcript` | one run | `id` v7, `recordingId`, `audioSha256`, `deviceId`, `provider`, `model`, `language`, `params`, `createdAtMs`, `completedAtMs?`, `activeHlc?`. Current = the completed row with the greatest `activeHlc` |
  | `transcript_chunk` | the saved cutting plan | PK (`transcriptId`, `idx`); `spans` JSON (D-07), `uploadMs`, `payloadKey` (indexed), `stitch?` JSON: the seam and label → speaker with the evidence in ms |
  | `provider_request` | the money ledger, one row per submission, never reused | `id` v7 (also sent as `tag`), `recordingId` (*amended 2026-12-29:* the recording whose job sent it, FK, indexed; added by 03-41 before the freeze), `deviceId`, `provider`, `payloadKey` (indexed), `state` (D-01), `resubmitOfId?`, `agreedAtMs?` (the user's tap on a lost row: set once on that row, never on a new one), `uploadMs`, `costMicroUsd?`, `providerRequestId?`, `httpStatus?`, `errorKind?`, `startedAtMs`, `sentAtMs?`, `endedAtMs?`, `responseGz?` |
  | `speaker` | a person in a **recording** | `id` v7, `recordingId`, `ordinal` (**not** unique), `name?`, `nameHlc?` |
  | `transcript_segment` | one line | `id` INTEGER PK (local; Phase 6 needs a stable rowid), `transcriptId`, `idx` (unique together), `startMs`, `endMs`, `speakerId?`, `text`, `words`, `machineText?`, `machineWords?` |
  | `transcript_edit` | a user correction, tied to audio time | `id` v7, `recordingId`, `startMs`, `endMs`, `beforeText`, `afterText`, `batchId`, `hlc`, `revokedHlc?` |

  - **No word table.** `words` packs four Int32 per word: character start and end in `text`, start and end ms. An architect's test measured 15.2 MB packed against 56.5 MB as rows at 30 hours [architect].
  - **Line rule:** start from Deepgram's utterances, split where the speaker changes, then split above 60 words at a sentence end if there is one. Text joins `punctuated_word` with single spaces.
  - Segments, new speakers, `stitch`, edits, `completedAtMs` and `activeHlc` land in **one transaction** once every part is `DONE`. A transcript is whole or absent; no partial view while it runs.
  - Conventions of C-03: TEXT ids, enums by name, every FK indexed and RESTRICT. All times in the database are original audio time. `toString()` of the text-bearing rows hides text, names and answers.
  - **Triggers** added to `NoDeleteTriggers.SQL`, which runs on every open: `no_delete_*` on all six, `no_double_submit` and `no_auto_resend_twice` (*amended 2026-12-29:* both judge only a row that arrives as `UPLOADING`, D-02), `paid_answer_kept`, `edit_immutable` (only `revokedHlc` may change), `segment_machine_text_kept`.
  - **Migration:** try `AutoMigration(1, 2)` and prove the generated class drops no table; otherwise write it by hand. The no-delete scan does not read generated code. `MigrationTest` gets a 1 → 2 case with rows in every v1 table.
  - **Later phases:** 4 cites (`transcriptId`, `idx`) plus `startMs` and never writes into the user's edit ledger; 5 backs up answers, speakers and edits; 6 indexes `transcript_segment.text`; 7 links to `speaker.id`; 8 merges requests, runs and edits as a union, and names by HLC.
  - *Divergence:* the spine used five tables with one `stt_chunk` row that is reset and counted (`sendCount`); data used six, with one row per submission. **Six win:** only one row per submission can record a lost, possibly charged request beside the resend the user agreed to, lets the database refuse a double send, gives Phase 4 a date and cost for each, and merges two devices as a union. `speaker.ordinal` is not unique for the same reason: both devices may have a "Speaker 2", and the no-delete scan bans dropping an index later [read]. The spine's splice list replaces data's `cuts` column, because it also carries samples and overlap.
- **D-12 — Edits and names survive a re-transcription because they belong to the recording.**
  - A new run is a new `transcript`; older runs stay whole. `matchSpeakers` pairs the new voices with the current run's; a pair reuses the `speaker` row, name included. An unpaired voice is a new "Speaker N", never a guessed name.
  - **An edit** is saved per changed run of words, not per line. An insertion is widened to a neighbouring word, so every edit covers some audio. Edits it replaces are revoked in the same transaction.
  - **Applying** always starts from the machine words, in HLC order: (1) at the edit's own time, *A* is the nearest run of words that reads like `beforeText`, *B* the nearest run inside one line that reads like `afterText`. *B* is taken, and the text stays as it was heard, when there is no *A*; or when `afterText` contains `beforeText` as whole words and *B* has *A*'s own words at that same place; or when *B* starts nearer to `startMs` than *A*. Otherwise *A* is replaced. With neither, `beforeText` is looked for within 1.5 s of `startMs`, but only when no word of the run overlaps the span; (2) otherwise replace the words whose midpoint lies in the span; (3) otherwise insert `afterText` at that time. **A word that the user took away** (empty `afterText`) has no *B* and no steps beyond *A*: it takes only words that read like `beforeText` and have their midpoint in the span, and otherwise changes nothing, so no right word goes with it. A word taken away from a row of equal ones, or from a group of words said twice ("I was I was"), is stored as a change of the whole row: `beforeText` is the row as it was heard, `afterText` the row as it is left. Nobody can tell which of them was taken away, so a run that heard only as many as are left keeps them all. **The user's text always wins.** *Amended 2027-01-01 (review, ED-CR-01): a run that had heard the corrected words got them twice ("have not not to go"), or had the next equal word changed ("take ten pills at ten").*
  - The old transcript stays on screen until the new one is complete; a failed re-run changes nothing. Then a snackbar: "Transcript updated. 12 edits and 3 speaker names kept."
  - No version browser. Choosing an already paid setting again makes that run current, free.
  - Criterion 5's "another provider" means another Deepgram model or language: STT-06 and PROJECT.md (Deepgram only) already decide it.
  - *Divergence:* screens stored one edited text per line and turned its time span into a line in the new run; spine and data store word-level changes. **Word level wins:** line borders move between runs, and a whole-line text would freeze words the user never touched.
- **D-13 — Keep Deepgram's raw answer, always.** Exact bytes, gzipped, in `provider_request.responseGz`, written by the same UPDATE that sets `DONE`. 01-CONTEXT D-12 already says "store Deepgram output verbatim", and the answer cannot be fetched again. About 0.5 MB per hour gzipped [architect]. Rebuilding lines from stored answers uses no network. Read one part at a time. `GZIPOutputStream(` trips the no-delete scan [read]: use `java.util.zip.Deflater` or register one marker.
  - *Divergence:* provider wanted a separate table. **The column wins:** one UPDATE makes "paid" and "kept" the same fact. No list query selects it.
- **D-14 — Language: a choice on each transcription, no global setting yet.**
  - "Transcribe…" and "Transcribe again…" offer *Mixed Hindi + English* (default, the locked C2 request), *Hindi*, *English* and *Other language…* from a pinned Nova-3 list, with the cost. The run stores what was used.
  - `language_hint` is sent only with `language=multi`; it is ignored otherwise [read]. Check that `diarize_model=v2` works with Nova-2 before offering languages only Nova-2 has.
  - *Divergence:* data added two columns to `recording` and a global default now; the spine left the global setting to Phase 4. **The spine wins on precedent:** SET-02 ("choose the Deepgram language mode") is assigned to Phase 4 (REQUIREMENTS.md:77 and :191; ROADMAP Phase 4 criterion 4). A nullable column can be added there without harm.

### D. Screens

- **D-15 — Transcript view.** Looks belong to the UI-SPEC; this is behaviour.
  - `RecordingDetail`'s scrolling `Column` (RecordingDetail.kt:267-271 [read]) becomes one `LazyColumn`: title and metadata first, then one item per line. The player bar stays pinned.
  - A `TranscriptController` in `JC/app/` loads all lines of the current run once (times, speaker, text; about 31,000 rows at 30 hours [architect]). `words` is read for one line when it is tapped or edited. The lines table is **not** observed as a Flow, because every edit would re-read it; only the small "which run is current" row is.
  - **Current line:** a binary search over line starts, passed on only when the line changes. The mark must **not** change weight, size or width: it is a rail plus a semantics state. The SELECTED language adds weight 600 (02-UI-SPEC.md:106 [read]), which would re-wrap the line and make the list jump.
  - **Tap a word** = go there. **A tap never starts sound:** playing stays playing, paused stays paused, a recording not loaded is loaded, moved and left paused. "Play from here" is in the line menu. `RecordingRoute.atMs` uses the same function.
  - The list follows playback until the user scrolls; then "Back to current line".
  - A transcript shows even when the audio cannot play here. Never label it "exact" or "verbatim": Deepgram strips "uh" and "um" unless `filler_words` is set [read].
  - **Budgets, targets to measure:** open to first text 500 ms Mac, 1 s Fold; 0 line recompositions from 100 position updates inside one line; under 1% late frames in a 30 s fast scroll on the Fold; a tap at hour 29 lands within 300 ms once loaded; first load of the 30-hour file on the Fold within 3 s.
  - *Divergence:* screens wanted pages of 64 lines with placeholders; data an index plus ranged reads; the spine the whole list without words. **The whole list wins:** the text of 30 hours is a few MB, a jump never lands on blank rows, and find runs over the same list. If a budget is missed, page by `idx`; the index is there.
- **D-16 — Editing and find-and-replace.**
  - One line at a time, in place, from the line menu (double-click on the Mac): Save, or "Keep as it was". Leaving the line, the recording or the app saves the draft; only Escape in the editor's own field or "Keep as it was" drops it. An edited line carries a glyph plus "Edited". "Use Deepgram's text" revokes the line's edits.
  - On an edited line, unchanged words keep their times and new words share the time between their neighbours.
  - **Find and replace:** overflow item and Cmd+F; count, next and previous, "Replace", "Replace all 41"; case ignored, a "Whole words" option, no regular expressions. It runs in Kotlin over the loaded text, NFC on both sides, with combining marks counted as part of a word. A match across two lines is not found.
  - Replace all is one transaction and one `batchId`. Undo (snackbar, overflow, Cmd+Z) revokes the batch.
  - A save made while a new run lands is applied to the new run, since edits belong to audio time.
  - Not built: moving a line to another speaker, splitting or joining lines, editing times.
- **D-17 — Speaker rename.** Tap a label → the existing `NameDialog`. One `speaker` row changes, and every line follows because lines hold only the id. Clearing the name returns to "Speaker 2". Numbers start at 1 by first appearance. Two speakers may share a name; that is the repair for one person split in two. Told apart in words, never by colour alone. Voices across recordings are STT-08, later.
- **D-18 — Skip silence: real quiet in the audio, through one new Player member.** Speed already ships.
  - `Player` gains `fun setSkipSilence(on: Boolean) {}`. Nothing else in the interface changes. Off at first, kept per device next to the speed. Each host has a test that its override works.
  - Quiet of 1,000 ms or more is shortened to 300 ms; the level starts at 512 of 32767 and is settled by T-14. One set of constants for both hosts.
  - **Android:** the UI holds a `MediaController`, so the service builds its audio sink with a silence processor using our constants (not Media3's stock `SilenceSkippingAudioProcessor`: it keeps half its minimum at each side of a pause and cannot turn 1,000 ms into 300 ms; research Pattern 7: one pure `SilenceRule` in `CM/player/`, wrapped in a `BaseAudioProcessor` on Android and called before Sonic on the Mac) and accepts one custom session command from our own package. **Mac:** a silence finder sits before Sonic, and the position is computed from the last skip already played; today it is `anchor + played × speed` (DesktopPlayer.kt:222-225 [read]).
  - *Divergence:* the spine left the interface alone and jumped word gaps of 3 s or more; screens added the member. **The member wins on precedent:** C-10 says "Phase 3 may ADD members with defaults", and 02-CONTEXT D-22 says UI-01 adds skip-silence there [read]. Word gaps would also hide speech Deepgram missed, and would do nothing for recordings with no transcript, which on the Fold is most of them (D-04).
- **D-19 — A second badge beside Safe.** `TranscriptState`, derived like `deriveVaultState`, never stored:

  | Word | When |
  |---|---|
  | "Not transcribed" | safe, no run, no job |
  | "Transcript queued" | waiting, or between automatic retries |
  | "Transcribing" / "Transcribing 40%" | running; percent only with several parts |
  | "Transcript on hold" | no key, key refused, or no credit |
  | "Transcript failed" | failed, or `MAYBE_CHARGED`; the detail gives the reason and the action |
  | "Transcribed" / "No speech found" | a current run exists; quiet ink |

  - Every word names the transcript, so it cannot be read as the audio's state. Own line under the vault badge, own glyphs, hidden until the audio is safe. Safe never changes.
  - A failed re-run shows in the detail; the row stays "Transcribed".
  - One `TRANSCRIBE` job per run (`dedupeKey` = transcript id). The library query's one job join relies on at most one row per recording (RecordingDao.kt:155-169 [read]), so the new join must pick the newest run's job, or rows double.
  - One new filter group, "Transcript". New `AlertKind` values go **at the end only**: Android notification ids are the ordinals (AndroidAlertNotifier.kt:43 [read]). "Summarising" is Phase 4.

**Traps in today's code for this group:**

| Trap | Status | What the plan must do |
|---|---|---|
| `LibraryPanes` collects the player state and builds new `DetailActions` on every tick; Android ticks every 250 ms, the Mac publishes after every output write | [read] AdaptiveShell.kt:227, :326; AndroidPlayer.kt:25; DesktopPlayer.kt:294 | The transcript never receives `PlayerState`; the position is read inside `PlayerBar` only |
| The detail pane requests focus on every mouse press and treats Space and arrows as player keys | [read] RecordingDetail.kt:328-358. That focus really leaves a text field is **not** proven | Test first; both off while a text field has focus |
| `AndroidPlayer` ignores commands sent before its controller connects, and nothing re-applies the saved speed on connect | [read] AndroidPlayer.kt:67-77, :134-139; AdaptiveShell.kt:137-140. Seen by reading, not on a device | Remember speed and skip-silence and apply them on connect |
| Android copies a grouped Ogg whole into the cache on each load, about 460 MB at 30 hours | [read] AndroidPlayer.kt:182-190 | If the 3 s budget is missed, build the in-place data source the code's own note names |
| The no-delete scan fails on "or" followed by "replace", and on "replace into", in any case, in code strings | [read], run against samples | Write "Find and replace" |

- **D-22 — Quick voice note: its own small phase, directly after Phase 3.** ⏳ *The roadmap entry awaits the operator (P-3).* The operator wants it and wants it to record from the microphone; placement was not stated. All architects who took it agree. It adds microphone permission on both platforms, a crash-safe recorder and a capture screen, none of which serves a Phase 3 criterion. It reuses the importer, this phase's jobs and the transcript view. Ideas from Notype (MIT, credit in `THIRD_PARTY.md`), no Swift code. Phase 3 builds nothing for it. The two-open-phases cap applies.
- **D-23 — "Clean" view: not in this phase.** Already decided: STT-09 is v1.x (REQUIREMENTS.md:98; ROADMAP "Later"). The raw answers and machine words are kept, so nothing blocks it. For English, "uh" and "um" are already gone.

### E. Keys, privacy, accuracy

- **D-20 — Key, HTTP audience, logs.**
  - Key entry and the free test stay as they are. Saving a working key wakes the transcription lane and, if older recordings wait, shows the D-05 banner. The operator types the key; no agent handles it (01-CONTEXT D-04, D-31).
  - New `Audience` for transcription: host `api.deepgram.com`, `POST`, path exactly `/v1/listen`, refused without `mip_opt_out=true`. `PROVIDER_TEST` stays separate, so a key test can never spend.
  - This client only: a connect timeout of 60 s and a socket timeout of 15 minutes, above Deepgram's 10. No overall limit that a slow upload could hit.
  - The default query is one constant, pinned by a test to G2-stt.md:1.
  - **May be logged:** part index and count, state, status, seconds, bytes, wall time, estimated cents, word and speaker counts, error word. **Never:** text, speaker names, edits, the key, request ids, payload keys, recording ids, the URL, provider bodies.
- **D-21 — Accuracy re-check: two parts, no new recordings.**
  1. **App equals harness:** a gated switch on the desktop app runs the 7 golden clips through the real job and writes answers in the harness's layout. Pass: pooled script-neutral error within 1.0 point of C2's 31.12% (G2-stt.md:590 [read]; 01-CONTEXT D-09 makes this the deciding number).
  2. **Two real recordings from the library:** the operator picks one mostly Hinglish and one with two or more speakers, and a 5-minute window in each. Both run with C2 and C3. The operator corrects the text **in the app's own editor**, one window starting from C2's text and one from C3's. The 01-CONTEXT D-11 rule decides; the verdict is recorded either way, and a changed default is a one-line constant.
  - Files stay on the Mac outside the repository; evidence holds numbers only. Bundle the correction with the other device asks at the end. Two windows can show a clear loser, not a 1-point difference; print that beside the result.

### Trust contracts

| # | Must hold | Proof |
|---|---|---|
| T-01 | A `DONE` part is never sent again | Fake Deepgram counts requests; kill before and after every state write; count = parts |
| T-02 | A part whose answer was lost is sent again automatically exactly once, and after that never without a tap | Fake takes the whole body and never answers; relaunch: 1 request, with `resubmitOfId`; the fake again never answers; relaunch any number of times: 0 requests and the job is `Blocked(MAYBE_CHARGED)`; after the tap: 1 more. The count is read from ledger rows |
| T-03 | No hidden resend and no early timeout | Local server on the **real OkHttp engine**: waits 15 s and succeeds; drops the connection after the body; answers 408 and 503. One request seen each time |
| T-04 | `UPLOADING` means Deepgram never had the whole file | The fake records bytes received when the row turns `SENT`: fewer than Content-Length |
| T-05 | The answer and `DONE` are one fact; stored before parsing | Failed UPDATE; malformed 200 leaves `DONE` plus a failed job, and retry sends nothing |
| T-06 | The database refuses double sends, deletes and changes to paid rows | Trigger tests over every state, repeated after the migration |
| T-07 | Cutting and joining lose and repeat nothing | Core packets equal the source bytes exactly once; seams tested with shifted times, with and without gaps |
| T-08 | Times map to the original within one packet | Property test over random span lists |
| T-09 | Speakers survive renumbering and silence in the overlap | The fake renumbers per request; then D-10's repeat, at least 95% |
| T-10 | (Trimming is deferred, D-09.) Quiet speech inside long silence is still transcribed, and the time map is ready for span lists with gaps | The quiet lines of D-10 are present; T-08's random span lists include gaps between `CORE` spans |
| T-11 | Names and edits survive a new run; machine text is never lost | Synthetic runs with other words, borders and speaker order; undo restores the original bytes |
| T-12 | A transcript is whole or absent; v1 rows survive | Kill in the final transaction; `MigrationTest` 1 → 2; `1.json` unchanged |
| T-13 | Nothing is spent without a yes | 21 old recordings and a new key: 0 requests; confirm: 21; the flood guard holds the rest; the Fold default sends nothing for `PLAUD` |
| T-14 | Skip-silence never removes a word, and the position stays true | Both hosts, quiet speech with known word times; clicks after pauses within 150 ms, at 1x and 2x |
| T-15 | A tap lands on the word and never starts sound; typing never drives the player | Compose tests in English, Hindi and mixed text; window and focus tests run on CI only |
| T-16 | Transcription never blocks or fails sync and downloads, nor the reverse | Two lanes on one database, a hanging request, also with a different Plaud account |
| T-17 | Nothing personal is logged | `PrivacyLogTest` sentinels for text, name, edit, answer and request id |
| T-18 | 30 hours is smooth | D-15 budgets on the Mac and in one Fold session with a seeded 30-hour transcript; numbers in evidence |

### Spikes before the plans that depend on them

Public audio only. Spend goes into the runner's ledger (D-10); nothing here is limited to save money.
- **S-2 Billing:** cut uploads, connections dropped after the body, and timeouts, as many cases as the question needs; read `usd` for each in Deepgram's request log. Settles the wording in D-06 and in the evidence. A billed cut upload changes what the screen says, not the retry rule: retries of an unfinished upload stay bounded by the job's attempt limit.
- **S-3 Voice samples:** three hours, with and without (D-08).
- **S-4 Speed:** one hour with C2, three times (D-07).
- **S-5 Format:** a rebuilt Plaud-shaped file is accepted, and its reported length matches within 0.1 s. This is the tracer's first request.

(S-1, the provider architect's Drive mailbox spike, is not run: the operator's answer of 2026-12-29 settled P-1 without it.)

### Proposed plan shape (tracer first; the planner may refine)

1. **Tracer:** one short real recording on the Mac, end to end: schema v2, the audience with T-03 first, one part, raw answer stored, plain list, tap to go there. Count Plaud MP3s by length.
2. **Money safety:** the lane, ledger, triggers, kill tests, outcome table, retry.
3. **In parallel:** cutting, joining and matching against the fake · the screen: follow, current line, badge, filter · settings, banner, guard.
4. **User data:** rename, edit, find and replace, undo, transcribe again.
5. **Players and Fold:** skip-silence on both, background gate, Android load time.
6. *(Removed 2026-12-29: trimming is deferred, D-09.)*
7. **Proof:** 3 hours, 30 hours, golden clips, two real windows, one bundled operator session.

All six tables must be right in the PR that carries `2.json`: merge the phase as one PR, or merge the schema only after the ledger, assembly and edit code has run against it.

### Claude's Discretion

- Exact constants inside the rules above: backoff, sample length, match thresholds after S-3, silence levels, undo depth.
- Column order, DAO split, gzip level, block size held back, Ogg page size.
- Copy wording not quoted here, dialog and banner placement, glyphs (within measured-interface and the UI-SPEC).
- How MP3 is split, if the count shows it is needed.

### Open questions (to measure, not to ask)

- Is a request billed when the client disconnects, or on a 5xx or 504? (S-2; the docs are silent.)
- How does Media3 report the position while skipping silence? (T-14)
- `OggOpusReader` memory on the Fold for a 30-hour file. (Concentus decode speed mattered only for trimming, D-09.)
- Do `AutoMigration` and the six entities build as designed? Research (2026-12-29) built and ran them in a throwaway copy outside the repository: `AutoMigration(1, 2)` only creates tables and indexes and `1.json` is unchanged. The tracer proves it in the real tree.
</decisions>

<canonical_refs>
## Canonical References

**Downstream agents MUST read these before planning or implementing.**

### This phase
- `.planning/ROADMAP.md` (Phase 3 and its five criteria; Phase 4 criterion 4) · `.planning/REQUIREMENTS.md:19-28`, `:77`, `:83-85`, `:98` · `.planning/PROJECT.md` (Key Decisions)
- `.planning/phases/03-transcription/_discuss/D-provider.md` (Deepgram facts F1–F14), `D-data.md` (columns, trigger SQL, `applyEdits`), `D-screens.md` (D-15, D-16, D-18 detail), `D-spine.md` (cross-checks, later phases)

### Earlier decisions
- `.planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md` D-04, D-07, D-09, D-11, D-12, D-31, D-33 · `evidence/G2-stt.md:1`, `:590`, `:598-601`, `:843-844`
- `.planning/phases/02-vault-and-import/02-CONTEXT.md` D-04, D-07, D-09, D-14, D-15, D-18, D-20 to D-22, D-28 to D-31
- `.planning/phases/02-vault-and-import/02-CONTRACTS.md` C-02, C-03, C-04, C-05, C-08, C-10, C-11, C-13, C-16
- `.planning/phases/02-vault-and-import/02-UI-SPEC.md` "State Languages", "Vault State Contract", "Recording detail pane"

### Source
- Jobs: `JC/jobs/JobRunner.kt`, `CM/db/JobDao.kt`, `JC/app/AppGraph.kt:111-215`, `JC/vault/DownloadJob.kt` (the handler pattern), `AM/work/WakeWorker.kt`
- Network and keys: `JC/net/HttpClients.kt`, `JC/settings/KeyTestClient.kt`, `CM/settings/ProviderKeys.kt`
- Data: `CM/db/Entities.kt`, `CM/db/VaultDatabase.kt`, `CM/db/RecordingDao.kt:155-170`, `JC/db/VaultDbFactory.kt`, `JC/core/Hlc.kt`, `JC/app/LocalPrefs.kt`
- Audio: `JC/audio/OggOpusReader.kt`, `JC/audio/OggDemux.kt`, `CM/player/Player.kt`, `DM/player/DesktopPlayer.kt`, `DM/player/PcmDecoder.kt`, `AM/player/AndroidPlayer.kt`, `AM/player/PlaybackService.kt`
- Screens: `CM/ui/detail/RecordingDetail.kt`, `JC/ui/shell/AdaptiveShell.kt`, `CM/ui/library/RecordingRow.kt`, `CM/ui/VaultStateBadge.kt`, `CM/vault/VaultState.kt`, `CM/app/Alerts.kt`
- Gates: `scripts/no-delete-scan.sh`, `scripts/no-delete-allowlist.txt`, `scripts/schema-freeze-check.sh`, `.github/workflows/ci.yml`

### External
- https://developers.deepgram.com/docs/pre-recorded-audio (limits; transcripts are not stored) · `/docs/errors` · `/docs/callback` · `/docs/diarization` · `/docs/filler-words` · `/docs/multilingual-code-switching` · `/docs/using-logs-usage` · `/reference/manage/requests/get`
- https://deepgram.com/pricing (pre-recorded rates; the visible table opens on streaming)
- https://archive.org/details/crimeandpunishment_1911_librivox (D-10 material)
</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- The `job` table, `JobRunner`, `JobOutcome` and the lease logic: generic by design (02-CONTEXT D-15).
- `OggOpusReader`: page index, packet iterator, packet length and CRC. `OggDemux`: picks the Opus stream of a grouped file.
- `deriveVaultState` and `VaultStateBadge`: the pattern for the second badge. `NameDialog`: speaker rename.
- `LibraryController.play` and `RecordingRoute.atMs`: loading and "open at this moment".
- `tools/stt-eval/eval.py`: scoring and the answer cache layout.

### Established Patterns
- Derived state is never stored. HLC columns land in the same migration as the field the UI makes editable.
- Hosts plug engines in through `PlatformServices`; `:shared` holds no engine.
- Each audience has its own client and host allowlist. A test pins every request that could spend.
- Gates run in `./gradlew check`. CI is the only verdict; tests that open windows, take focus or play audio run on CI, never on the operator's Mac.

### Integration Points
- `AppGraph`: the second lane, `TranscriptController`, wake on key saved.
- `VaultDatabase` version 2 and `NoDeleteTriggers.SQL`; `2.json` committed (`ci.yml` checks it).
- `RecordingDetail` and `AdaptiveShell`: the list, and moving the position read into `PlayerBar`.
- `PlaybackService`: audio sink and one session command.
</code_context>

<specifics>
## Specific Ideas

- Operator, 2026-12-28: the 30-hour proof uses audio "download[ed] from internet"; for the voice note, "we will record that".
- Operator, standing: build first, polish later; no new recordings; bundle device asks; local test runs must not disturb the Mac.
- The operator's main languages are English, Hindi and Hinglish; mixed script is shown as Deepgram returns it (P1 codemix).
</specifics>

<deferred>
## Deferred Ideas

- **Quick voice note (D-22):** needs a new ROADMAP phase directly after Phase 3. Not added here; the operator confirms (P-3). Not in its first version: typing into other apps, a global hold-to-talk key, rewriting by a language model.
- **Drive as the place where Deepgram's answer lands (D-01):** not chosen. P-1 was settled by rewording criterion 2 (2026-12-29).
- **Silence trimming before upload (STT-13, D-09):** deferred on 2026-12-29. The span list already is the time map; the cautious rule is kept in D-09 for later.
- **Clean view:** STT-09, v1.x. **Global language setting, key terms, cost meter:** Phase 4.
- **Splitting M4A, WAV and Vorbis over 90 minutes:** P-4. The likely route is decoding on the host and re-encoding a copy to Opus.
- **Merging speakers, moving lines between speakers, a version browser, word-by-word highlight:** no requirement asks for them.
- **Getting the Mac's transcripts onto the Fold without paying again:** Phase 5 or 8, from the stored answers.
</deferred>

---

*Phase: 03-Transcription*
*Context gathered: 2026-12-28*
*Amended: 2026-12-29 — operator answer on P-1 and P-2 (D-01, D-06, D-09, D-10, T-02, T-10, S-2), as read by the coordinating session; research findings folded into D-02, D-06, D-11 and D-18 the same day; D-02 and D-11 again the same day, before the schema and the triggers freeze: the recording of a paid request, and triggers that judge live sends only*

## Exit Gate Log

Exit gate — CLEAN — 2026-12-29 — first gate for Phase 3: 40 plans, 24 waves, 78 tasks. Plan-checker loop: 62, 32, 8 and 1 BLOCKER-or-WARNING issues over four passes with three revisions; the last warning was closed by one targeted retry (41 edits, decided on precedent, see the decision log of 2026-12-29) and the re-check was clean (0 BLOCKER, 0 WARNING, 3 INFO; 03-CHECKER-ISSUES.md, iterations 1 to 5) — lint OK (hard 0, 644,866 of 1,048,576 B live, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0, UNSTABLE-CITE 0) · step0 PASS 0 / FAIL 78 (every block stops at its own `MISSING: … (pre-execution)` guard, because no Phase 3 code exists yet) / SKIPPED 0 / SKIPPED-EXECUTED 0; false-green candidates 0 · consumers 1 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py') · probes verify-command-paths and verify-failure-directions: 78 commands each, 0 blockers, 0 warnings · requirement coverage 9 of 9, decision coverage 23 of 23
Token census (T7, tokcensus.py --session 46470667, whole planning session to date): 52.3M — main 9.1M (166 calls), 30 agents 43.2M; gsd-planner 21.8M (5 agents, 381 calls: the plan, three revisions and the targeted retry), gsd-plan-checker 15.6M (19 agents, 243 calls: five passes), gsd-ui-researcher 2.2M, gsd-phase-researcher 2.0M, one relay agent 1.0M, gsd-ui-checker 0.5M, gsd-pattern-mapper 0.2M.
plans_sha256 = fd5bd789f90d256f377745903e837a476d232219e5d87d6a06be989ea9f5f57f
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2026-12-30 — amendment before the freeze: `provider_request.recordingId` (new plan 03-41, wave 2) and money triggers that judge only rows opened as `UPLOADING`; 41 plans, 24 waves, 80 tasks. Changed: 03-02, 03-03, 03-05, 03-06, 03-11, 03-14, 03-28, 03-39, C-02, C-03, C-05; 03-01, 03-04, 03-26 and 03-27 (executed) unchanged. Plan-checker: 0 blockers and 2 warnings, one fix round, then 0 blockers, 0 warnings, 1 info (03-CHECKER-ISSUES.md, iterations 6 and 7) — lint OK (hard 0, 618,049 of 1,048,576 B live) · step0 PASS 0 / FAIL 72 (every block stops at its own `MISSING: … (pre-execution)` guard) / SKIPPED 0 / SKIPPED-EXECUTED 8 (the 4 executed plans); false-green candidates 0 · consumers 0 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py') · probes verify-command-paths and verify-failure-directions: 80 commands each, 0 blockers, 0 warnings · decision coverage 23 of 23 · joint money model on the amended SQL, all 18 lines equal to the gated text: 2 × 46,656 six-step sequences, 0 allowed sends refused, at most 2, 3 and 4 possibly charged with 0, 1 and 2 taps; two recordings sharing audio, 248,832 sequences, 0 refused
Token census (T7, tokcensus.py --session bc661d95, whole execution session to date): TOTAL     18.1M | main      5.3M (88 calls) | 9 agents     12.8M; gsd-planner 2.6M and gsd-plan-checker 0.7M before the fix round and its re-check.
plans_sha256 = cda6a9f02ea482ce73ef39d514018c731896713d9c6cfab856605d899b5425e3
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2026-12-30 — second amendment before the freeze: one row of C-03, `segment_machine_text_kept`. The first `machineText` must be the text shown until then, the first `machineWords` the words held until then, and `words` changes only when `machineWords` is kept. Found by the executor of 03-02, decided by the Permanence Rule (decision log, 2026-12-30). No plan text changed; 41 plans, 24 waves. Independent plan-checker: 0 blockers, 1 warning, 4 infos; the warning is about a reading query (the "Edited" mark, 03-17), older than this change, not about the trigger, and goes to 03-17 as a dispatch note. Its model of the shipped SQL: 160,000 one-step updates, 0 accepted ones lose the provider's text or words, 0 legal acts refused, 0 differences between the row and the SQL — lint PASS (hard 0, 541,576 of 1,048,576 B live) · step0 PASS 0 / FAIL 63 (pre-execution guards) / SKIPPED 0 / SKIPPED-EXECUTED 17 (the 8 executed plans); false-green candidates 0 · consumers 0 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py')
Token census (T7, tokcensus.py --session bc661d95, whole execution session to date): TOTAL 28.4M | main 5.7M (93 calls) | 16 agents 22.7M
plans_sha256 = c902f76dc777e214d8687293c8051b78c6e57afcf0b4bc127b8dc40b3e39bf8f
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2027-01-01 — gap round before the operator's session: three new plans, 03-42 (words that only one of two overlapping parts heard, C-09 step 3), 03-43 and 03-44 (review fixes); 03-24 depends on them (wave 25), 03-25 follows (wave 26); 44 plans, 26 waves. Changed: C-01 to C-15 only where these plans build, 03-UI-SPEC.md, D-07 (one note: text may hold a word back, never bring one in), 03-24 and 03-25. No schema change. Plan-checkers: 4 blockers and 10 warnings, then 0 and 3, then 0 and 1, closed by one sentence in a case of 03-44 (03-CHECKER-ISSUES.md, iterations 8 to 10). Instruments: lint PASS (hard 0, DUP-CONTRACT 0, NO-GATE 0), step0 89 blocks, 11 verdicts, 0 crashes, false-green 0, consumers uncovered 0. 03-22 and 03-24 count as executed there, because their SUMMARY says `partial`; the planner ran the same three with 03-24 counted as open, all exit 0.
Token census (T7, tokcensus.py --session 6c1ea7ab, whole execution session to date): TOTAL 100.4M | main 20.7M (437 calls) | 35 agents 79.7M; this round: gsd-planner 9.3M, gsd-plan-checker 2.2M and 1.7M.
plans_sha256 = c10b2f2a77332156b279ddf62c555fd69b50a3c59de13993b068ebf841b85067
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2027-01-01 — amendments after the phase's code review (03-REVIEW.md), before its fixes; no plan added, no schema or trigger text changed. D-01 (a part starts only with the app on the screen at that moment or 6 minutes of a worker left), D-05 (new = also recorded after the key was saved), D-06 and C-06 (which short answers are refused), D-12 and C-09 (a run that heard the corrected words), D-16, C-04 (an upload is as long as its spans say), C-05 (an answer that could not be stored is kept; committed means on the disk), C-07, C-08, C-10, 03-UI-SPEC.md (Escape, card and settings texts, a library that cannot be opened), 03-24 (gate for the kept corrections, order of the two minutes). Independent plan-checker, three passes: 5 blockers and 8 warnings, then 2 and 1, all taken over in its own words; the last two are sentences and were not read a fourth time. Its model of D-12, 40,000 random pairs of runs with far more repetition than real talk: words nobody said 43.4% before, 6.3% now; right words lost 18.7% before, 2.5% now; what is saved is what is shown in the same run, always. Instruments: lint PASS (hard 0, DUP-CONTRACT 0, NO-GATE 0), step0 89 blocks, 2 verdicts (both stop at their own pre-execution guard), 87 of executed plans, 0 crashes, false-green 0, consumers uncovered 0; the changed part of the gate of 03-24 was run on seven outputs with both shells of the Mac.
Token census (T7, tokcensus.py --session 6c1ea7ab, whole execution session to date): TOTAL 125.2M | main 25.9M (529 calls) | 47 agents 99.2M.
plans_sha256 = 18d46a2faf733cb270d2bc9797e038438fe75506c04171a54311ae323e523003
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2027-01-01, second entry — what the builders of the review fixes found missing in the texts; no plan added, no schema or trigger text changed. D-12 (a word taken away from a row of equal ones is a change of the whole row), C-10 (a kept text that nobody has seen since the start is not stored by a flush, SB-3), 03-UI-SPEC.md (the message of an undo in the list of messages), 03-24 (step 7, gate and session script: leaving the phone app twice during a transcription of two parts, and a cold start; the phone's runs have all ended and no finished part was sent twice). No independent plan-checker for this entry: the two sentences were taken from the builder's report after its source and its red cases were read, and the new part of the gate of 03-24 was run on six outputs, one good and five bad, with both shells of the Mac. Not covered by the session: how fast a long recording downloads with synced commits, because no new recording is asked for. Instruments: lint PASS (hard 0, DUP-CONTRACT 0, NO-GATE 0), step0 89 blocks, 2 verdicts (both stop at their own pre-execution guard), 87 of executed plans, 0 crashes, false-green 0, consumers uncovered 0; test_session.py 24 of 24, two of them seen red first.
Token census (T7, tokcensus.py --session 6c1ea7ab, whole execution session to date): TOTAL    147.2M | main     29.6M (596 calls) | 53 agents    117.7M
plans_sha256 = 146a8229cb512c1804f6a606733c69f3aa25ae7bd0d1a9d4acead960c097b84c
EXIT_GATE_CLEAN = true
