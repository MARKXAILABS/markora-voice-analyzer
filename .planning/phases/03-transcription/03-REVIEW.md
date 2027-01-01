---
phase: 03-transcription
reviewed: 2027-01-01
depth: deep
diff_base: origin/main
head: 71def61b623e7b77b353f5a767706c141a5f221c
files_reviewed: 213
status: issues_found
critical: 28
warning: 12
info: 33
critical_as_reported: 6
warning_as_reported: 35
reviewers: 6 parallel reviewers on Opus, one per area, none an author of the code; the security check (03-SECURITY.md) ran beside them
---

# Phase 3 code review

Ids carry the area: MO money and sending, ST storage, ED edits and settings, SC screens, PL players and app shells, RU proof runner and session script, SB the security check.
Short paths: CM = `shared/src/commonMain/kotlin/com/markxailabs/markora`, JC = `shared/src/jvmCommonMain/…/markora`, JT = `shared/src/jvmTest/…/markora`, AM = `androidApp/src/main/…/markora`, DM = `desktopApp/src/jvmMain/…/markora/desktop`.
No reviewer ran Gradle or a device. Every finding that a reviewer called critical was read again at the source by the orchestrator before anything was changed. Fixes are proved by their tests and by CI, not by this report.

**How the counts come about.** The reviewers reported 6 criticals, 35 warnings and 33 notes. By the order for this review, a warning that can lose text, send something unasked or show something untrue counts as critical: that lifts 21 warnings and one finding of the security check. Two warnings were reported twice. So there are **28 criticals and 12 warnings**.

## Critical as reported

| Id | What | Fixed by |
|---|---|---|
| MO-CR-01 | An Ogg/Opus import with more than 2 s of missing audio inside is sent and paid in full, and then its transcript is refused for good |  |
| MO-CR-02 | When the Deepgram key is saved before Plaud is connected, up to 36 hours of old recordings go to Deepgram and are charged without a question |  |
| SC-CR-01 | On the Mac, Escape pressed in the Find field throws away the correction typed in an open line editor, without a word and without an undo |  |
| ED-CR-01 | A new transcript that already heard the corrected words gets them changed again, or gets another, right word changed: "have not not to go", "take ten pills at ten" |  |
| PL-CR-01 | On the phone, leaving the app cuts off the part that is being transcribed: it is sent a second time, and the second time it happens the transcription stops |  |
| PL-CR-02 | After the Android activity is made anew while a recording plays, the screen says it is not playing, there is no Pause, and Play starts it from the beginning |  |

## Warnings that count as critical

| Id | What | Why it counts | Fixed by |
|---|---|---|---|
| MO-WR-01 | An imported MP3 whose header gives a wrong length is priced wrongly, and is either given wrong times or paid and then refused | paid and refused, or a wrong price shown (= ST-WR-01) |  |
| MO-WR-03 | Transcripts on hold stay on hold after a good key was saved, when the free test could not reach Deepgram at that moment | asks for a key that is there (= SC-WR-08) |  |
| MO-WR-05 | A paid answer is thrown away when the database refuses it three times in a row, and the part is paid again | sent and paid again unasked |  |
| MO-WR-06 | A file whose length nobody knows is sent whatever its length, without a price, and its late words all stand at 90:00 | late words all at 90:00 |  |
| ED-WR-01 | Opening a line's editor and then tapping "Undo" takes the change back, and leaving the untouched editor puts it in again | a change that was taken back comes back |  |
| ED-WR-02 | "Transcribe new recordings" switched off can be on again after a restart, and then recordings are sent and paid, because a refused write is not reported | sends after a restart although switched off |  |
| ED-WR-03 | "Undo last change" or Cmd+Z right after renaming a speaker silently takes back an older text correction | takes back an older correction without a word |  |
| ED-WR-04 | A key test that ends after the key was removed or replaced puts its result on the row: "Works" where no key is | "Works" where no key is |  |
| ED-WR-05 | A correction that was stored into a new run can be offered again after a restart as "Couldn't save" | "Couldn't save" over a correction that was saved |  |
| ED-WR-06 | A letter typed in the moment the editor moves to another line replaces that line's text with the first line's | one line's text replaced by another's |  |
| SC-WR-01 | "No speech found" says "The audio is kept, and you can still play it." when the audio is missing or cannot be played on this device | "you can still play it" when it cannot be played |  |
| SC-WR-02 | "Needs an app update. Your paid result is kept." is shown when the paid answer was not kept | "Your paid result is kept" when it is not |  |
| SC-WR-03 | On the Mac, making the window wider or narrower than 1200 dp (full screen and back) loses the place in the transcript and whatever is typed in an open dialog | typed text in a dialog and the place are lost |  |
| SC-WR-07 | A file that this device cannot read fails at the first try, but the card says "after several tries" and offers a paid-looking Retry that cannot help | "after several tries" after one |  |
| SC-WR-09 | "It continues when the app is open." is shown while the app is open | "when the app is open" while it is open |  |
| PL-WR-02 | On the Mac at 1.75x with "Skip silence" off, the shown position falls behind the sound by 1 to 3 seconds an hour, so the marked line is the wrong one | the marked line is the wrong one |  |
| PL-WR-03 | The user comes back to the open app and the card says "It continues when the app is open", but nothing continues for up to 7 minutes | the card promises what does not happen for up to 7 minutes |  |
| ST-WR-02 | After a power cut or a system crash the last paid answer, the "sent" mark or a saved correction can be gone, and the part is sent and paid again | a power cut can take a paid answer or a correction |  |
| ST-WR-03 | When the first start of the new version cannot upgrade the database (full disk), the Mac says "No recordings yet" and the phone app crashes at every start | "No recordings yet" over a full library |  |
| RU-WR-01 | The score of the two real windows can be taken from the wrong five minutes, with a green step and a wrong verdict on the default language | a wrong verdict on the language with a green step |  |
| RU-WR-03 | `mac-facts` is green when 39 of 40 corrections are gone after a new run | green with 39 of 40 corrections gone |  |
| SB-3 | A draft that the user dropped is stored after a restart when its removal could not be written (found by the security check) | text that was dropped is stored |  |

## Warnings

| Id | What | Decision |
|---|---|---|
| MO-WR-02 | A long transcript can end as failed although parts keep getting finished |  |
| MO-WR-04 | After about 8.5 hours without a network every waiting transcript is marked failed and needs a tap of its own |  |
| SC-WR-04 | While one correction cannot be stored, "Edit" on another line, "Use Deepgram's text", "Replace" and "Replace all" do nothing and say nothing where the user is looking |  |
| SC-WR-05 | A confirmed "Transcribe again…" that could not be written ends in silence |  |
| SC-WR-06 | With the find bar open, saving any line throws the list back to the current match |  |
| PL-WR-01 | On Android a tap on a word, the slider or "−15 s" after the end of a recording starts the sound |  |
| PL-WR-04 | "Skip silence" leaves out speech that is quiet all the time, and says nothing about it |  |
| PL-WR-05 | A missing file together with a database that refuses a write ends the Android app |  |
| RU-WR-02 | After an install that went through but was not reported, the whole session on the phone is stuck, and the good copy of version 1 no longer counts |  |
| RU-WR-04 | A step that is stopped from outside gives its lock back while its work goes on |  |
| RU-WR-05 | `run.sh <run> status` can change the code of a run that is still going |  |
| RU-WR-06 | After the last step the phone fetches no new recording until somebody opens the app |  |

Reported twice: ST-WR-01 = MO-WR-01; SC-WR-08 = MO-WR-03.

---

## Part 1: Money and sending

#### MO-CR-01 An Ogg/Opus import with more than 2 s of missing audio inside is sent and paid in full, and then its transcript is refused for good

- Where: `JC/transcribe/Assembler.kt:127` (the check), `:185` (`MAX_MISSING_MS = 2_000`); the two lengths that disagree: `JC/transcribe/TranscribeJob.kt:149` (`uploadMs` = sum of the spans, in granule time; length from granules in `Audio.samples`/`lengthMs`) and `JC/audio/OggOpusWriter.kt:37-48` (the upload holds only the packets that exist, and its granule is counted from them). Grep: `MAX_MISSING_MS`, `uploadMs -` over shared/src: this is the only place.
- Origin: phase.
- Path: the user imports an Ogg/Opus file whose timestamps jump, for example one that came out of a WebM recording with a pause. Measured: 120 s of sound with a stretch of 30 s taken out, encoded as Opus to WebM and copied to Ogg with `ffmpeg -c copy`, has a last granule of 120.0 s and packets for 90.02 s; encoding straight to Ogg gives the same. 1. The vault accepts it (CRC and end-of-stream are right). 2. The plan says `uploadMs = 120000`. 3. The writer sends 90 s. 4. Deepgram answers `duration = 90.0` and charges. 5. All parts, if there are several, are sent and paid first, because the check runs only in `assemble`. 6. `90000 >= 120000 - 2000` is false, so UNREADABLE, `Failed(API_CHANGED)`. 7. The card says "Needs an app update". Retry reads the same stored answer and fails the same way; another language has another payload key, pays again and fails again. The text is in the database and is never shown.
  With a gap of 2 s or less the run is accepted, but every line after the gap stands too early by the gap (`Spans.kt:22-37` knows only the spans), so a tap on a word plays another place.
- Why nothing stops it: `VaultVerify.kt:69-87` checks CRC, end-of-stream and, for an import, no duration. `OggOpusWriter.kt:62` even says that granules and counted packets differ "after lost audio". Nothing compares the built length with `uploadMs` before sending (`TranscribeJob` sends what the writer gives). `TranscribeRequests.retry` (:141) by design does not ask again for a paid answer.
- Red case: `TranscribeOutcomeTest` (same world): an Ogg fixture with a granule jump of 3 s in the middle (the jump of `OggRebuildTest.timesFollowThePagesGranules`, :234, is 1 s and is never sent through the job); the fake answers the duration that the received file really has. Assert: run complete, one request, and a word after the gap stands at its source time. Today: job FAILED, API_CHANGED.
- Fix: let the upload be as long as the plan says. Where the granule of a finished page shows that audio is missing, the writer puts in empty Opus packets (TOC byte only, which a decoder conceals) for the missing time. Then the length, the price, the hours of the guard and all times are right at once, and spans and payload keys do not change. Limit the fill, so that an absurd granule is refused before sending and not padded. If that is not wanted: compare with the length of the file really built, and give `TimeMap` the gaps. An answer already stored for such a file stays short, so a stored one needs the second way.
- Confidence: high for the mechanism (source, and the two lengths measured on real files). Not established: whether the recorder itself ever writes such a file. Its downloads are checked against the listed duration, which would match the granules.

#### MO-CR-02 When the Deepgram key is saved before Plaud is connected, up to 36 hours of old recordings go to Deepgram and are charged without a question

- Where: `JC/transcribe/AutoTranscribe.kt:94-98` (`isNew` looks at `discoveredAtMs` only); `JC/sync/SyncEngine.kt:239` (`discoveredAtMs = now` for everything that a first sync lists); `JC/app/AppGraph.kt:347-348` (the order that makes it so); `JC/app/LocalPrefs.kt:182` (the switch is on by default on the Mac). Grep: `discoveredAtMs`: no other place judges "new".
- Origin: phase. The code does what D-05 says by the letter ("New = `recording.discoveredAtMs` later than ..."), so the contract is at fault, not only the code.
- Path: fresh install on the Mac. 1. The user opens Settings and saves the Deepgram key: `keySinceMs` = T1, `switchOnSinceMs` = T1. 2. The user connects Plaud at T2. The sync lists 60 recordings of the last two years, each with `discoveredAtMs` > T1. 3. As each download is safe, `isNew` is true, and the rule queues it. 4. The first 36 hours of audio (about US$11.23, the number in the file's own comment) are uploaded; only the rest is asked about. The same happens with a second Plaud account, whose whole library is "new".
  The text beside the switch promises the opposite: "New recordings go to Deepgram as soon as their audio is safe. Older ones wait until you ask." (`CM/ui/settings/SettingsScreen.kt:344`). It is private audio as well as money, and neither can be taken back.
- Why nothing stops it: the 36-hour guard bounds the harm and does not ask. `now()` (`AutoTranscribe.kt:113`) protects only what was discovered before the two moments. `AutoTranscribeTest.oldOnesWait` and `filesOfPhase1AreOld` have the library there before the key; no test has the key first.
- Red case: `AutoTranscribeTest`, `app(key = false)`: save the key through Settings, then one `sync()` that lists a recording with `recordedAtMs` a year before the clock. Assert: 0 requests, 1 in the backlog. Today: 1 request.
- Fix: for a recording that is not an import, ask also that `recordedAtMs` is later than the two moments; otherwise it is backlog, for which the banner already asks with hours and price. `UntranscribedRow` needs that one column. Must not break: an import stays new by its arrival (D-05); a recording made after the switch was on but synced days later still goes. A recording made shortly before the key was saved then waits for a yes, which is the promise. The test fixtures use fixed old `recordedAtMs` values and need times after the clock's start. D-05 must be changed with it.
- Confidence: high that it happens in this order of acts. How many users save the key first was not established; nothing in the app asks for the other order.

---

#### MO-WR-01 An imported MP3 whose header gives a wrong length is priced wrongly, and is either given wrong times or paid and then refused

- Where: `JC/transcribe/TranscribeJob.kt:191-192` (the exact count `mp3LengthMs` is used only when the vault has no length); `JC/importer/Importer.kt:323` (`durationMs = c.durationMs ?: decodedMs`); `JC/vault/VaultVerify.kt:67` (null for everything but Ogg); sources: `androidApp/.../AndroidDecodeCheck.kt` (`KEY_DURATION`), `desktopApp/.../AudioToolboxDecoder.kt` (`PROP_FILE_LENGTH_FRAMES`). Used for the price (`TranscriptController.kt:428,648`), the limit and the guard (`AutoTranscribe.kt:86-92`).
- Origin: the stored length is older; using it for price, limit, guard and the 2 s check is phase.
- Path, too short (measured on macOS with the same ExtAudioFile call): two MP3 files with a Xing header put one after the other, as recorders and podcast tools do: real length 240 s, reported 120.033 s. The card names half the price, the guard counts half the hours, the whole file is sent, and every word after the header's end stands at the header's end (`Spans.kt:31`). A file of 2 hours that says 1 hour passes the 90-minute limit.
  Path, too long (Android; from the platform's known method, not run on a device): an MP3 of variable bit rate without a Xing header is judged by file size and the rate of its first frame. For a measured file of 120 s that begins in silence this formula gives 245.6 s. Then `uploadMs = 245581`, the answer says 120.0 s, and `Assembler.kt:127` refuses the paid answer for good, as in MO-CR-01.
- Why nothing stops it: the comment in `Mp3Length.kt` shows that the exact count was written for this, but a stored value wins.
- Red case: `TranscribeOutcomeTest` with an MP3 of 120 s whose blob says 245 s and a fake that answers 120 s. Assert complete; today API_CHANGED. Second: an import of the joined file; assert `audio_blob.durationMs` within 100 ms of 240 s.
- Fix: at import, for `ext == "mp3"` below the size limit, store `mp3LengthMs(path) ?: decodedMs`. That one value feeds price, guard, limit, plan and check. Blobs already stored keep their value, so no payload key changes.
- Confidence: high for "too short" on the Mac; medium for "too long" on Android. If a phone confirms it, this is critical, because a paid answer is lost.

#### MO-WR-02 A long transcript can end as failed although parts keep getting finished

- Where: `JC/transcribe/TranscribeJob.kt:74` (`madeProgress` is passed on only for `Retry`); `JC/jobs/JobRunner.kt:117-121` (`WaitRemote` and `RateLimited` keep `job.attempt`).
- Origin: phase.
- Path: a recording of 30 hours on the phone, in the background. Each worker window ends one part, then the gate says there is not enough time: `later()` = `WaitRemote`, and `attempt` stays. Between them a window meets a broken connection: `attempt + 1`. Calculated with the code's own backoff: after 11 such failures with 10 finished parts between them the job is FAILED and waits for a tap. The pauses grow as well, up to 4 hours, although the last attempt worked. D-06 and the table in 03-CONTEXT.md:114 say "Reset per finished chunk".
- Why nothing stops it: `MultiPartTest.aFinishedPartRestartsTheAttempts` (:377) ends its pass with a 408, so with a `Retry`.
- Red case: same test, pass 2 finishes a part and then meets a closed gate (or a 429). Assert `job.attempt` restarted; today it is unchanged.
- Fix: carry the progress for these two outcomes too, so the runner stores attempt 0. Must not break: a wait without progress keeps the count.
- Confidence: high. Nothing is lost or paid twice; a tap on Retry goes on with the kept parts.

#### MO-WR-03 Transcripts on hold stay on hold after a good key was saved, when the free test could not reach Deepgram at that moment

- Where: `JC/app/SettingsController.kt:293-301` (`saveKey`) and `:351` (only WORKS and LIMITED call `deepgramKeyWorks`); `JC/transcribe/TranscribeRequests.kt:154` is the only way out of AUTH. Grep: `keyChanged`, `deepgramKeyWorks`: no other caller.
- Origin: phase.
- Path: no key, 5 runs on hold. The user saves a correct key while offline, or while Deepgram answers 429 or 5xx to the test. The test says it cannot be reached. The 5 runs stay BLOCKED through restarts, app openings and the network's return. The banner has said "They continue when a key is saved." (`AlertBanners.kt:157`); new recordings are transcribed, these are not. D-06 (03-CONTEXT.md:94): "ends when a key is saved or tested".
  Related: a 401 for an upload begun with the old key can arrive after the new key was tested, and holds that run again.
- Why nothing stops it: `appOpened` (:167) and `tryNow` (:157) release NO_CREDIT only. `SettingsControllerTest.savedKeyStartsHeldRuns` covers REJECTED, WORKS and LIMITED.
- Red case: that test with an unreachable test result. Assert the held run is QUEUED; today BLOCKED.
- Fix: after `SAVED`, release the held runs unless the test says REJECTED. A wrong key then costs one free 401 and holds them again. For the race: on 401, compare the key that was sent with the one stored now, and retry when they differ.
- Confidence: high for the main path; medium for how often the race is met. It heals when the user taps "Test key" once more.

#### MO-WR-04 After about 8.5 hours without a network every waiting transcript is marked failed and needs a tap of its own

- Where: `JC/jobs/JobRunner.kt:112-117,163-167`.
- Origin: the rule is older, its use for transcripts is phase; the UI-SPEC describes the state, so the contract is at fault.
- Path: a Mac that stays awake offline over night with 12 queued runs. Each fails to connect at 30 s, 1 min, and so on; the sum is 30 x (2^10 - 1) s = 8.5 h; attempt 11 is FAILED. When the network is back nothing queues them: the automatic rule leaves every recording with a run alone (`TranscribeRequests.kt:89`). Downloads in the same state are queued again by each sync (`SyncEngine.savePage`), transcripts are not.
- Why nothing stops it: no wake on a connection resets or releases them, and "Try now" releases only QUEUED and NO_CREDIT.
- Red case: a runner test with a handler that always answers `Retry(NETWORK)` before a byte was sent, clock moved 9 hours, then a working one. Assert DONE without an act of the user; today FAILED.
- Fix: a failure to connect with nothing sent stays QUEUED at the longest pause and never becomes FAILED. Nothing was sent, so nothing can be charged by it.
- Confidence: high for the arithmetic; the harm is taps, not money or text.

#### MO-WR-05 A paid answer is thrown away when the database refuses it three times in a row, and the part is paid again

- Where: `JC/transcribe/Ledger.kt:170-174` (`instead = { broken(id) }`) and `:194-210` (three tries without a pause).
- Origin: phase; C-05 says so itself, so the contract is at fault.
- Path: the disk is nearly full. The answer of a 55-minute part (some hundred KB packed) is there, and the three writes fail within milliseconds. The ledger keeps only "lost" for later and lets the answer go. Another download ends or the user frees space, the row becomes LOST, and the part is sent again by itself: about US$0.30 paid twice. If it fails again the user is asked.
- Why nothing stops it: nothing checks free space before sending (the transcribe runner in `AppGraph.kt:132-140` gets no `freeBytes`, the download runner does).
- Red case: a ledger test in which the DONE write fails three times and then works. Assert the row ends DONE with the answer and the fake saw 1 request; today LOST and 2.
- Fix: keep the DONE write itself in `kept` (one packed answer in memory), and fall to LOST only when the process ends. Or check for a few MB of space before sending.
- Confidence: high for the path, low for how often a disk refuses a small write and then takes one.

#### MO-WR-06 A file whose length nobody knows is sent whatever its length, without a price, and its late words all stand at 90:00

- Where: `JC/transcribe/TranscribeJob.kt:166-170,191-192` (`UNKNOWN_LENGTH_MS`, only MP3 is measured); `JC/vault/VaultVerify.kt:67`; `CM/transcript/ChunkPlan.kt:39,45`; `CM/transcript/Spans.kt:31`.
- Origin: phase; C-08 says unknown is not over the limit.
- Path: a WAV or M4A whose length the vault does not have (a download that is no Ogg, or an Android import without `KEY_DURATION`), 2 hours 30 minutes long. It is sent as one file. Words after 90:00 are all stamped 90:00. A longer one times out at Deepgram with 504, is sent once more, and then asks the user.
- Why nothing stops it: only the 2 GB limit is left. The ledger and the guard count 90 minutes.
- Red case: `TranscribeOutcomeTest` with a WAV blob without a length and an answer of 150 minutes. Assert that a word at 140:00 stands at 140:00; today 90:00.
- Fix: for a whole file of unknown length take the times of the answer as they are (one span, offset 0). Reading the length from the WAV header would close the rest.
- Confidence: high for the code; low for the reach, since both apps normally find a length.

---

#### MO-IN-01 A very large Retry-After becomes a wait of 30 s
`JC/plaud/PlaudTokenManager.kt:284` multiplies by 1000 without a check. Calculated: 9223372036854776 s and above overflow and are clamped to 30 s, not 6 h. The function is older, its use in `TranscribeJob.kt` is phase. No charge (429). Fix: clamp before multiplying.

#### MO-IN-02 A 429 has no end
Each 429 costs a whole upload and the next try is free to come after 30 s, for ever, because `RateLimited` counts no attempt (`JobRunner.kt:120`). Nothing is charged, but mobile data is used. By contract.

#### MO-IN-03 The price of a whole file of 60 to 90 minutes is about a cent too high
`CM/transcript/SttPrice.kt:22` adds the 2-minute overlap also for a file that goes up in one piece. About US$0.01.

#### MO-IN-04 The cost stays on rows that were refused after they were sent
`ProviderRequestDao.markFailed` leaves `costMicroUsd` on rows with 401, 402, 429 or 5xx, so a sum per recording would be too high. Nothing shows such a sum yet.

#### MO-IN-05 After the clock is set back, waiting jobs wait out the difference
`JobDao.due` compares `nextRunAtMs` with the wall clock, and "Try now" (`JobDao.kt:133-137`) passes over WAITING_REMOTE. Asking again from the card does help.

#### MO-IN-06 The background limit is decided once, when the worker starts
`WakeWorker.kt:44,91`: a worker started with the app in front has no limit. If the user then leaves the app, a part can begin that Android cuts off, and it may be charged once more. One automatic re-send, then the question.

#### MO-IN-07 Each re-creation of the Android screen counts as an opening of the app
`MainActivity.onCreate` calls `wake()` (APP_OPEN) whether or not there is a saved state. With an empty account, each change of font size or dark mode sends the audio of every held run once more (402, free). Fix: only when `savedInstanceState == null`.

#### MO-IN-08 Of an Ogg file made of several streams one after the other only the first is read
`OggOpusReader.kt:67`. The length, the price and the upload agree with each other, so nothing is paid wrongly, but the later streams get no text and no message.

---

### Checked and found sound

- Two sends of one part at once: the decision and the opening of the row are one write transaction (`Ledger.kt:130-137,144-159`), and the triggers refuse what the code might do wrong (`VaultDbFactory.kt:49-68`).
- A kill before the last bytes is not taken for a charge, a kill after them is: SENT is committed before the last 64 KB leave, and a file that turns out short breaks while UPLOADING (`HeldUpload.kt:24-40`).
- The HTTP client does not send again by itself: one-shot body, no redirects (`HttpClients.kt:36-47,88-96`).
- A 200 with a cut body is "broken", one that is too large is told apart (`DeepgramClient.kt:108-113`).
- The end of a request is written even when the job is cancelled (`TranscribeJob.kt:224-235`, `Ledger.kt` `tried`).
- After a kill, the sweep runs once, before the first pass (`AppGraph.kt:330-337`, `Ledger.kt:229-235`).
- A lost answer: one automatic re-send, then the question; a failed re-send does not open a second free one, because `resubmitOfId` is carried on (`Ledger.kt:81-96`).
- 500, 502, 503: three complete uploads, then the end; Retry gives three more and is no yes to a lost one (`Ledger.kt:114-120,219-223`, `TranscribeRequests.kt:128-151`).
- 504: the part is planned again shorter, and another run with the same audio takes over the same plan (`TranscribeJob.kt:150-162,208-217`, `ChunkPlan.kt:71-75`).
- Payload keys are stable: the stored length of a blob is never changed, the JSON of the spans has one form (`AudioBlobDao.kt`, `Spans.kt:39-40`).
- Spans that touch share no packet and lose none, also with odd page granules (`OggOpusWriter.kt:54-76`).
- No word of a whole file is dropped when its length is wrong; only its time is (`Join.kt:245-277`).
- Double taps on the card: the state that offers the act is left before anything is asked, and the card is not redrawn in between (`TranscriptController.kt:438-483`).
- A vault that cannot be read shows a price and never "already paid" (`TranscriptController.kt:486-493`).
- Asking again for a language that has a finished run uses the kept result and sends nothing (`TranscribeRequests.kt:96-105`).
- "Transcribe all" sends only what it named (`AutoTranscribe.kt:77-82`, `LibraryController.kt:326-334`).
- The 36 hours hold over passes, kills and restarts: the mark `auto` outlives the job, the passes are serialised, and what does not fit is stored as held before anything is queued (`JobDao.kt:184-193`, `AutoTranscribe.kt:46-61`). The hours it counts are right except for MO-CR-01 and MO-WR-01.
- A clock that ran ahead makes no library new (`AutoTranscribe.kt:112-113`).
- Lost preferences or a new device id lead to questions, not to automatic sends.
- A locked key store is never "no key" (`DeepgramClient.kt:63-69`, `AutoTranscribe.kt:101-106`).
- A Mac that slept over a lease gets no second runner for the same job (one lock per lane, same owner, `JobRunner.kt`).
- A wake that comes while a lane ends is not lost (`AppGraph.kt:218-227`).
- Logs of this area hold states, numbers and class names; no key, no text, no title (`DeepgramClient.kt:88-94`, `TranscribeJob.kt:236-239`, `JobRunner.kt:134`).

---

## Part 2: Storage, triggers and joins

#### ST-WR-01 A paid transcript of an imported file can never be shown when the phone measured the file too long
- Where: `JC/transcribe/Assembler.kt:127` (`answer.durationMs >= part.uploadMs - MAX_MISSING_MS`). The wrong length comes from `androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheck.kt` (`KEY_DURATION`), is stored by `JC/importer/Importer.kt:323`, and is preferred to the app's own exact count at `JC/transcribe/TranscribeJob.kt:191-192`. `grep -rn MAX_MISSING_MS shared/src` finds no second place.
- Origin: phase. The estimated length in `audio_blob.durationMs` is older, but nothing judged a paid answer by it before.
- Path:
  1. On the phone the user imports an MP3 with variable bit rate and no length header (no Xing or Info frame), whose first frame has a low rate because it starts quietly.
  2. Android's own extractor then computes length = file bytes x 8 / bit rate of the FIRST frame. On a file I made (20 s silence, then 100 s of noise, no header) that formula gives 245 s for 120 s of sound.
  3. The import check passes: it seeks to "one second before the end" with the same wrong rate, which still lands on real frames.
  4. The part is planned with `uploadMs` = 245,000. The whole file is sent and charged, and Deepgram answers 200 with `duration` = 120. The row is `DONE`.
  5. `read()` throws, and the run ends `Failed(API_CHANGED)`. The card says "Needs an app update", which is untrue.
  6. Retry finds `DONE`, uses the same answer and fails the same way. Another language pays again and fails again.
  - The price shown is also too high, and a file of 46 minutes that reads as 92 is refused as too long.
- Why nothing stops it: the check exempts only `UNKNOWN_LENGTH_MS` (Assembler.kt:127). `mp3LengthMs` is exact but is asked only when the blob has no length (TranscribeJob.kt:191). `insertIgnore` never corrects a stored length. A file that is not Ogg always goes up whole (TranscribeJob.kt:140), so for it the check compares Deepgram's measurement with the phone's guess, not with what was sent.
- Red case: `TooLongTest`, next to `unknownLengthMp3IsMeasured`: `import(mp3Frames(10 * 60_000 / 36 + 1), "mp3", "audio/mpeg", lengthMs = 1_200_000)`, FakeDeepgram answers with 600,012 ms, one pass. Assert the run is `DONE` with its lines. Today it is `FAILED / API_CHANGED`.
- Fix: in `openAudio`, for `mp3` ask `mp3LengthMs` first and take the stored length only when it gives none. In `read`, do not judge a part that went up as the whole file by a length the app did not measure itself. It must keep the 2 s check for Ogg, where the length is the app's own, and must not change the payload key of a part that is already paid: an existing chunk row keeps its spans.
- Confidence: medium. The path from a wrong length to the unusable answer is certain from the source. The phone's formula is from my knowledge of the Android source and was not measured on the Fold. The Mac is not affected: its audio library gave 120.03 s for all five test files. How common such MP3s are among the user's files I could not establish. WARNING, not CRITICAL, because the answer stays stored (an app fix would show it without a new charge) and the input is unusual.

#### ST-WR-02 After a power cut or a system crash the last paid answer, the "sent" mark or a saved correction can be gone, and the part is sent and paid again
- Where: `JC/db/VaultDbFactory.kt:17-22`. No journal or sync setting is given, so Room 3.0.3 uses its own: `PRAGMA journal_mode = WAL` with `PRAGMA synchronous = NORMAL` (read in `BaseRoomConnectionManager.configureSynchronousFlag` of the shipped jar). `grep -rnE 'synchronous|PRAGMA|JournalMode' shared/src desktopApp/src androidApp/src` shows no place that changes it.
- Origin: older setting; the phase puts the money ledger and the user's text on it. The ledger's words "committed before the first byte" and "committed before the last block is released" (C-05) hold for a killed app only.
- Path: in WAL with NORMAL a commit is not synced to the disk; only a checkpoint is. The Mac loses power, or the phone is forced off, some seconds after Deepgram's answer was stored. On the next start the database is whole but ends at an earlier commit. Three outcomes:
  - It ends at `UPLOADING`: the startup sweep calls it `FAILED` ("never reached the provider whole"), so it is sent again as free. T-04 is then false, and it does not count as the one automatic re-send.
  - It ends before the row: it is sent as if for the first time.
  - A correction of the last moments, or a transcript just completed, is gone without a word. The transcript can be rebuilt; the correction cannot.
- Why nothing stops it: the sweep and both money triggers read rows, and the rows are what was lost. `LocalPrefs.kt:32` names the power cut as not covered for the settings; nothing says so for the ledger or the edits. The audio itself is synced (`VaultFs.fsyncFile`).
- Red case: a new case beside `NoDeleteTriggerTest`: `openVaultDatabase(file)`, then `useWriterConnection { PRAGMA synchronous }`. Assert 2 (FULL). Today it is 1.
- Fix: set `PRAGMA synchronous = FULL` on the writer connection once it is open, outside a transaction. Room sets NORMAL after the driver has opened the connection, so setting it in the driver's `open` is undone, and `Callback.onOpen` sees only the first connection, which may be a reader. On the Mac `PRAGMA fullfsync = ON` belongs with it, because plain `fsync` does not empty the drive's cache there. It must not slow the download lane's `setProgress` writes too much: measure that.
- Confidence: high for the setting and for what SQLite promises with it; medium for how often it bites. The window is the system's write-back time, usually seconds, and a phone that runs empty shuts down in order.

#### ST-WR-03 When the first start of the new version cannot upgrade the database (full disk), the Mac says "No recordings yet" and the phone app crashes at every start
- Where: `JC/app/LibraryController.kt:117-118` (`observeLibraryRows().stateIn(scope, Eagerly, emptyList())`), and the same pattern for `folders` (:131), `syncState` and `plaudCounts`. The scopes without a handler: `desktopApp/.../Main.kt` and `androidApp/.../MainApplication.kt` (`CoroutineScope(SupervisorJob() + Dispatchers.Default)`). Copy: `CM/ui/library/LibraryScreen.kt:438`.
- Origin: the pattern is older; the phase adds the step that must write. Version 1 opened an existing library almost without writing. The upgrade adds 25 pages (29 to 54 in an empty library), some 100 KB plus the log.
- Path: the disk is full, the user updates and opens the app. The migration fails with "database or disk is full" and is rolled back, so the library is whole and still version 1 (tried with the real statements). The exception then ends the coroutine behind `stored`.
  - Mac: it is printed to stderr and the flow keeps its first value, the empty list. The window says "No recordings yet" over a full library, and goes on saying it after space was made, until the app is restarted, because the flow is not started again.
  - Phone: an uncaught exception ends the process, at each start until there is space, with no word why.
- Why nothing stops it: `grep -n 'CoroutineExceptionHandler\|UncaughtException'` over the three main source sets has no hit. `AppGraph.step` catches only the steps of a wake. The flow has no `catch` or `retry`.
- Red case: a `LibraryController` test with a v1 file made by `MigrationTestHelper` and a migration that is refused (for example `PRAGMA max_page_count` through a driver wrapper): assert that the library's state is not `isEmpty`, and that the rows appear once the refusal ends.
- Fix: give "could not be opened" a state of its own in the library, not the empty list, and try the read again on a wake. At the least open the database once at start and show one sentence, "The library can't be opened. Free some space and try again." It must not add a destructive fallback.
- Confidence: high for the source path; medium for the look of it, because no build was run. No data is lost. The same happens with any other failure to open.

#### ST-IN-01 Two devices that both take back the same correction can never agree on it; the trigger that forbids it ships now
- Where: `JC/db/VaultDbFactory.kt:87-93` (`edit_immutable`: a `revokedHlc` that is set never changes).
- Origin: phase (C-03 asks for it).
- Path: no harm now, there is one device. In Phase 8, device A revokes edit e with stamp a and device B, before they meet, with stamp b. Each refuses the other's stamp for good (tried in SQLite: the second update is refused). "Undo" looks for `revokedHlc == last act` (`JC/app/TranscriptEdits.kt:58-66`), so undoing act b writes e again on B but not on A: the two show different text.
- Why it is named now: a trigger is created only when its name is missing, so this text stays in every library. Changing it later needs a `DROP TRIGGER`, which the no-delete scan bans without a registered exception.
- Red case: `NoDeleteTriggerTest.editIsImmutable`: after `revokedHlc = '2'`, setting it to '3' works, setting it to '1' or NULL is refused. Today all three are refused.
- Fix, if wanted before the freeze: refuse only NULL or a smaller stamp, so the greatest one wins on both sides. The app's own statement (`WHERE revokedHlc IS NULL`) keeps "once". C-03's row and the existing test line for '3' would change with it.
- Confidence: high for the trigger; the merge rule of Phase 8 is not written yet.

#### ST-IN-02 `INSERT OR REPLACE` goes past every no-delete trigger, also for paid answers and corrections
- Where: all `no_delete_*` triggers, `paid_answer_kept`, `edit_immutable`.
- Origin: older gap, now over the new tables too.
- Path: SQLite's REPLACE removes the old row without firing a delete trigger while `recursive_triggers` is off. Tried with the 15 real triggers: a `DONE` row with its answer became `FAILED` without one, an edit got another text, a line was replaced. No statement of the app does this, and `scripts/no-delete-scan.sh` bans all its spellings, so there is no harm now. A restore (Phase 5) is the place where somebody will want it.
- Fix: none needed now. `PRAGMA recursive_triggers = ON` on the writer connection would close it in the database itself.
- Confidence: high.

#### ST-IN-03 Some columns that tie a paid answer or a line to its meaning are not guarded
- Where: `provider_request.deviceId` and `recordingId`, `transcript.params`, `audioSha256` and `completedAtMs`, `transcript_chunk.spans` and `payloadKey`, `transcript_segment.speakerId`, `startMs`, `endMs` and `idx`.
- Origin: phase.
- Path: an UPDATE of any of these that I tried went through. Another `deviceId` would make a paid answer look unpaid; `completedAtMs = NULL` would hide a transcript. I read every UPDATE in the DAOs and none does either. `replanPart` changes a chunk only under its old key and only when the ledger allows a send.
- Fix: none needed before the freeze. Unlike a wrong trigger text, a missing trigger can be added at any later open.
- Confidence: high.

#### ST-IN-04 A recording without speech says "Transcribed" after its only correction was taken back
- Where: `JC/transcribe/Assembler.kt:208-213` (the line stays, with empty text) and `CM/db/RecordingDao.kt:220` (`currentRunHasWords` asks only whether a line exists).
- Origin: phase.
- Path: the user corrects a line, transcribes again in a language in which nothing is heard, and the correction gets a line of its own. "Use Deepgram's text" empties it. The line then reads "Text removed" without the Edited mark and the row says "Transcribed", where "No speech found" would be true.
- Why nothing stops it: lines are never deleted. `RerunEditsTest.aRunWithoutWords` asserts the empty line; no test asks for the badge.
- Fix: `AND s.text <> ''` in the two places that ask for words, or leave out lines with no machine text and no text when a run is shown.
- Confidence: high for the rows; the screen was not run.

#### ST-IN-05 Words that only one of two answers heard at a seam are left out, and nothing says so
- Where: `CM/transcript/Join.kt:155-159`, C-09 step 3.
- Origin: phase, accepted in the contract with measured numbers (96 words at 38 real seams).
- Path: where the two answers differ in running talk, the reader sees one of them. The other stays in the stored answer, and no screen shows that there is another reading. In my simulation with 3% of the words missing from each answer, about 10 words a seam.
- Fix: none asked for. `stitch` keeps where the cut is, so a later "other reading" is possible without paying.
- Confidence: high.

### Checked and found sound
- `1.json` is byte-identical to `origin/main`, and all seven v1 tables are equal in `2.json` (script).
- A fresh v2 database and a migrated v1 database have the same 63 objects, word for word; the migration only creates: 6 tables, 10 indices (script over the generated class and both schemas).
- Killed or full during the upgrade: Room runs it in one `BEGIN EXCLUSIVE`, with the version number inside, and rolls back on any error (read in the jar). Tried with a page limit: still version 1, no new table, the RUNNING download row kept, integrity ok.
- Killed between the upgrade and the triggers: `onOpen` runs on every open and Room marks the file as ready only after it, so no connection is used without the 15 triggers (VaultDbFactory.kt:105, `BaseRoomConnectionManager.onOpen`).
- Foreign keys are on for every connection of the pool, not only the first: `configurationConnection` calls the same `onOpen` of the delegate.
- A library left in the middle of a download: the migration does not touch `job`, and an expired RUNNING row is due again (JobDao.kt:112-117).
- No trigger blocks an act of the app: every UPDATE in the DAOs was held against the triggers. `rewrite` keeps both machine columns in one statement (TranscriptDao.kt:150-154), also for a line of its own with an empty machine text.
- Restore in Phase 5: rows in an end state pass the money triggers; rows in flight must be ended first, as C-03 says. `LOST` to `DONE` is allowed.
- A transcript is whole or absent: lines, people, seams, edits and completion are one transaction, and a second assembler finds it complete (Assembler.kt:80-104). Killed before the job's end: the job sees `completedAtMs` and ends (TranscribeJob.kt:61).
- Join: a Python port of the rule over 8,400 seams (dense talk, pauses, holes, two people at once, slow talk; 40 ms of jitter, up to 5% missing words; 4.9 million shown words): no word that both heard was lost, none shown twice, none out of order.
- Words outside the overlap are kept in both parts; a silent part on either side of a seam loses nothing (Join.kt:53-59, 79).
- The speaker of an added word is that of its own part's label, and it is no evidence for anyone (Join.kt:321, 347).
- Labels to people: ties and the order of labels cannot decide; ids are compared, never names (MatchSpeakers.kt:15-20).
- Two runs of one recording at once: write transactions go one after the other, so the second finds the first one's people (Assembler.kt:82).
- Order of edits with a clock set back or ahead: the first stamp of a process waits for the greatest of all eight columns, and a seed that fails is read again (Hlc.kt:39-43, TranscriptDao.kt:34-41). Stamps of acts on the text are taken inside the write transaction, so their order is the order of the commits.
- Another device's rows: money and kept runs are looked for by `deviceId`, and `observeRuns` joins the job, which is local. The current run is by stamp for all devices.
- Newest request by `rowid`: no row is removed, and `VACUUM` is used nowhere.
- Long wait for the write connection during the end of a 30-hour run: Room's 30 s limit only prints and goes on waiting, so a paid answer of the other job is not refused (default mode 2 in `ConnectionPoolImpl`).
- Speed with 1,000 recordings, 2,000 runs and runs of 31,000 lines: library rows 4 ms, lines 16 ms, `talk` 9 ms, the others under 2 ms; no table scan in any of the eight queries.
- No list query selects `responseGz`, `words` or `machineWords`; `segments` and `words` do on purpose.
- Times that do not fit, and answers that are cut, damaged or not JSON, end as unreadable and stay stored (Assembler.kt:68-74, Join.kt:263).
- Importer: the phase's change gives an adopted file the older of the two dates and asks the automatic rule once per batch; the vault order and the one transaction are as before (Importer.kt:154-158, 396).
- Library filter and sort: total order by id, a row without a transcript state fits no chip, an old stored query still loads (defaults in LibraryQuery.kt:44-53).

Not read: nothing of the area. Not verified: the phone's MP3 length on the device (ST-WR-01), and how both apps look with a database that does not open (ST-WR-03).

---

## Part 3: Edits, drafts and settings

#### ED-CR-01 A new transcript that already heard the corrected words gets them changed again, or gets another, right word changed: "have not not to go", "take ten pills at ten"
- Where: `SRC/transcript/Edits.kt:111-126` (`ownWords`) and its order in `:68-85`. Reached through `Assembler.kt:102` (every new run) and `TranscribeRequests.kt:98` (a kept run chosen again). `grep -rn "reapplyEdits\|applyEdits(" shared/src/*Main` gives these callers, `EditedRun` (`Assembler.kt:207`) and the check inside `diffToEdits`, which looks at one run only.
- Origin: phase
- Path: the user corrects a line, later chooses "Transcribe again…" with another language, and that run hears the passage correctly. This is what a second run is for. Results of the run of `diffToEdits` on run 1 and `applyEdits` on run 2, words 300 ms apart:

  | Run 1 | User's text | Run 2 heard | Shown after the re-run |
  |---|---|---|---|
  | we have to go now | we have not to go now | we have not to go now | we have **not not** to go now |
  | go now | please go now | please go now | **please please** go now |
  | take two pills at two | take ten pills at two | take ten pills at two | take ten pills at **ten** |
  | I saw the cat and the dog | I saw a cat and the dog | I saw a cat and the dog | I saw a cat and **a** dog |
  | us ne ka ghar ka kaam | us ne uska ghar ka kaam | us ne uska ghar ka kaam | us ne uska ghar **uska** kaam |
  | take two pills at two | take ten pills at two | take tin pills at two | take **tin** pills at **ten** |

  - A missing word that the user put in is stored with its neighbour (`have` → `have not`, `Edits.kt:276-281`). The new run has that neighbour too, so a run that heard the missing word doubles it **every time**, no repetition in the sentence needed.
  - A replaced word goes wrong when the same short word stands again within 1.5 s ("the", "two", "no", "ka", "hai"). The edit does not find its word in its own place, so it takes the next one. In the last row the correction leaves the wrong word and damages a right one.
- Harm: the transcript states words that nobody said, in places the user never touched, and the only message is "Transcript updated. 1 edit kept." The dialog had promised "Your edits are kept." There is no version browser (D-12), so the only way to notice is to read it all again.
- Why nothing stops it: `ownWords` takes any run of words that reads like `beforeText` and starts within ±1,500 ms; it never looks whether the place already reads like `afterText`, and a far match beats the words at the edit's own time (step 2 runs only for edits without any match, `:70-79`). The verify step of `store` is given only by `write` (`TranscriptEdits.kt:91`), not by a re-run. The code follows D-12 and C-09 to the letter, so **the contract is wrong here**, too. `RerunEditsTest.otherWordsBordersAndOrder` asks for "every other word as the run heard it", but each of its words occurs once and its second run never hears a corrected word, so it passes with the fault. `EditsTest.threeSteps` has "Ana … Ana" only with the right one present.
- Red case: `EditsTest`, `aRunThatHeardItRightStaysAsItIs`: for each row, `applyEdits(listOf(line(1_000, run2)), diffToEdits(line(1_000, run1), user).by("1"))`. Expected: run 2 unchanged in the first five rows, "take ten pills at two" in the last. All six fail today. Once more with run 2 shifted by 20 ms (tried for the first row: same fault).
- Fix: at the root, in `ownWords`, two rules before today's. (1) If a run of words at the edit's own time reads like `afterText` (for a widened insertion: starting at the edit's first word), the edit takes those words; the text then stays as it is. (2) A match that does not overlap the edit's time counts only when no word of the run has its middle in that time; otherwise step 2 has the word. C-10 notes that no stored answer is shifted by more than 20 ms, so time is the better witness than a 1.5 s search. Must not break: the shifts of ±150 ms in `everyEditIsInTheNextRun`, the `shift` loop of `threeSteps` up to 1,500 ms when the place itself is empty, `applyingTwiceIsTheSame`, and "what is saved is shown" in the same run. D-12 and C-09 need the same amendment.
- Confidence: high for the results (run). Not established: how often it happens in the operator's recordings; for an inserted word that the new run also heard it is always.

#### ED-WR-01 Opening a line's editor and then tapping "Undo" takes the change back, and leaving the untouched editor puts it in again
- Where: `SRC/app/TranscriptController.kt:396-401` (only `reads` follows an undo) with `:269-285` (`saveDraft` stores any text that differs from the line)
- Origin: phase
- Path: the line reads "we met ana". The user corrects it to "we met Anna"; the snackbar says "Line saved. Undo" (long duration). He double-clicks the line again and types nothing: the draft is "we met Anna". He taps "Undo"; the database reads "we met ana", the editor still shows "we met Anna". A click on another line calls `leaveDraft`, `saveLine("we met Anna")` differs from the row, and the correction is stored again with "Line saved." After "Replace all 41" it is the same with an editor open on one of those lines: Undo takes back 41 lines, and leaving the editor brings one of them back, so the transcript is left with half of an act.
- Why nothing stops it: `write` compares with the line's present text, not with what the editor was opened on (`TranscriptEdits.kt:80`). `LineDraft` does not know whether anything was typed. `undoLeavesTheEditor` and `aNewerTextWins` cover only an editor in which something was typed, where keeping the text is right.
- Red case: `TranscriptControllerTest`: save line 0, `actions.onEdit(line0)`, no `onDraft`, `undoLast()`, `actions.onSaveDraft()`; assert that `stored("run-1")[0]` is the machine's text and that no further edit exists. Today the text is back and a third act is stored.
- Fix: in `saveDraft`, treat a draft that still reads what it was opened with as nothing to save. One field is enough, the text at opening, set in `editLine` and left alone by the undo; a draft offered after a restart must count as typed. Must not break: a typed draft stays through an undo.
- Confidence: high (by reading)

#### ED-WR-02 "Transcribe new recordings" switched off can be on again after a restart, and then recordings are sent and paid, because a refused write is not reported
- Where: `SRC/app/SettingsController.kt:316-320`; the result is thrown away in `SRC/app/LocalPrefs.kt:122-124` and `:175-179`. `grep -n "store(\|set(PrefKey" LocalPrefs.kt`: only `hold` passes the answer on.
- Origin: phase
- Path: the disk of the Mac is full. The user switches "Transcribe new recordings on this device" off; `write()` fails and is logged by its class. The switch shows off, and in this run nothing is queued. `SWITCH_ON_SINCE` could not be taken out of the file either. Space is freed, recordings come in, no other setting is changed, the app is restarted: `prefs.properties` is whole and old, `TRANSCRIBE_NEW` is "true" or absent, which the Mac reads as on, and the old `SWITCH_ON_SINCE` is earlier than the recordings. `AutoTranscribe.isNew` says yes, and the first pass uploads all of them, up to 36 hours of audio.
- Why nothing stops it: `observe()` writes only when the value in memory changes, so the lost write is not tried again by itself; the next successful write of any setting would heal it. If the copy was written and only `prefs.properties` refused, the newer value is on the disk, but the next start takes the older whole file (`LocalPrefs.kt:50`). C-10 accepts "the setting counts as not stored", but here nobody is told, and the setting is the user's no to spending and to sending audio.
- Red case: `SettingsControllerTest` with files that refuse writes (read-only after a first successful start with the switch on): `onTranscribeNew(false)`; then assert either that the state still says on or that an error is shown. Today `transcribesNew` is false while a new `LocalPrefs(dir).transcribesNew(true)` is true.
- Fix: let the setter give back what `store` says, and have `setTranscribeNew` show the switch as it is on the disk, with a sentence, when that is false for a switch-off. Retrying a failed write at the next `pass()` would close the rest.
- Confidence: high for the code path, medium for the state. Rated WARNING because it needs a refused write and no later successful one before the restart; the harm itself would be of the critical kind.

#### ED-WR-03 "Undo last change" or Cmd+Z right after renaming a speaker silently takes back an older text correction
- Where: `SRC/app/TranscriptController.kt:525-528` and `SRC/app/TranscriptEdits.kt:58-66` (looks at `transcript_edit` only); the offer: `SRC/ui/detail/RecordingDetail.kt:367-371`, `SRC/ui/shell/AdaptiveShell.kt:242`
- Origin: phase
- Path: last week the user corrected a line far down. Today he renames "Speaker 2" to the wrong name and presses Cmd+Z, or taps "Undo last change" in the overflow. The name stays. The old correction goes, off screen, without any message: `undo` says something only when it is refused.
- Why nothing stops it: `canUndo` is "there is any edit row" (`TranscriptDao.kt:188`). UI-SPEC decision 12 says that a rename has no Undo; it does not say that the last change then means another one. The words "Undo last change" are untrue at that moment. `SpeakerRenameUiTest` checks only that no snackbar offers it.
- Red case: `TranscriptControllerTest`: save line 1, `renameSpeaker("s1", "Ben")`, `actions.undoLast()`; assert that line 1 still has the correction, or that a notice names what was undone.
- Fix: smallest: say what was undone ("Undone: 1 line changed back."), so that it can be seen and undone again. Better: compare `speaker.nameHlc` too, and when the newest act is a rename, do nothing and say so.
- Confidence: high (by reading). Nothing is lost for good: a second undo brings the correction back, if the user knows.

#### ED-WR-04 A key test that ends after the key was removed or replaced puts its result on the row: "Works" where no key is
- Where: `SRC/app/SettingsController.kt:347-353` (`runTest`), `:293-313` (acts of one provider run side by side), consequence in `AppGraph.kt:168-174`
- Origin: older (the same order is on `origin/main`); the phase added two users of it: `deepgramKeyWorks()` at `:351` and `CardSetup.hasKey`
- Path: save a key, the test is under way ("Remove key" is drawn meanwhile, `SettingsScreen.kt:504-512` looks only at `last4`), remove the key. `refresh` sets NO_KEY. The answer arrives and `setStatus(WORKS)` is copied onto the row without a key: "Works" above "Add key". `hasKey` is true again, so the card of every recording offers "Transcribe…" with a price instead of "Add your key". With a replacement, the verdict on key 1 can end up as the verdict on key 2.
- Why nothing stops it: nothing compares the key that was tested with the one that is stored. No money is spent: the job finds no key and holds.
- Red case: `SettingsControllerTest`: a fake test endpoint that waits; `saveKey`, until TESTING, `removeKey`, until NO_KEY, release; assert NO_KEY. Today WORKS.
- Fix: in `runTest`, after the answer, read the key again and drop the result when it is another one or none (the new act has its own status). One Mutex per provider around `keyAct` would also do it, but would make "Remove" wait for the network.
- Confidence: high for the code; not run

#### ED-WR-05 A correction that was stored into a new run can be offered again after a restart as "Couldn't save"
- Where: `SRC/app/TranscriptController.kt:236-245` (`offerKept`)
- Origin: phase
- Path: an editor is open on line 7 of run 1, run 2 lands, the user leaves the app. `flushDraft` keeps the text in `drafts.properties`, the save goes into run 2 (edits always go into the current run, `TranscriptEdits.kt:102`) and commits. The process ends before `keep(of)` at `:280` has taken the entry out: killed there, or the quit's 3 seconds are over while `change` is being awaited (then `stored` is null and `:280` does nothing). At the next start line 7 of run 1 reads what it always read, because an old run is never changed. So the text counts as refused: the recording opens on the **old** transcript with an editor that says "Couldn't save".
- Why nothing stops it: the test "the line reads like the text" looks at the row of the old run, which no save ever changes. `aStoredDraftSaysNothing` has only one run. It heals: the next flush stores the same text again and the new run is shown.
- Red case: `TranscriptControllerTest`, with `keeps = true`: land run 2 under an open draft, flush, then `restart { LocalPrefs(dir).keepDraft("r1") { KeptDraft(oldLine, "we met Anna", "we met ana") } }`; assert no editor and run 2 on screen. Today there is an editor on run 1.
- Fix: compare with what the line would read with today's edits, `EditedRun(run, segments, editsInForce).lines[i]`, instead of the stored row; for a line of the current run that is the same value. Must not break: a really refused draft of an old run is still offered.
- Confidence: high for the state, low for how often: the window is a few milliseconds, or a slow commit at a quit.

#### ED-WR-06 A letter typed in the moment the editor moves to another line replaces that line's text with the first line's
- Where: `SRC/app/TranscriptController.kt:206` (`typed` goes to whatever draft the open recording has), `SRC/ui/transcript/LineEditor.kt:95`, `TranscriptModels.kt:232` (`onDraft` names no line)
- Origin: phase
- Path: an editor is open on line A. "Edit" on line B: `editLine` stores A and, on a background thread, puts the draft of B in place. Until the next frame A's field is still there. A key event in that time calls `onDraft(whole text of A + letter)`, and `draftIn(openId)` writes it into the draft of B. The new editor starts with A's text (`LineEditor.kt:55`), and leaving it stores it in line B.
- Why nothing stops it: neither the act nor `draftIn` compares a line id. Switching to a recording that has a refused draft waiting has the same gap.
- Red case: `TranscriptControllerTest`: open the editor on line 0, `onEdit(line 1)`, wait for the draft of line 1, then call `onDraft("text of line 0!", 5)` as the old field would; assert that the draft of line 1 is untouched.
- Fix: give `onDraft` the line id and let `typed` ignore another one. One parameter, one caller.
- Confidence: high that the code allows it, low that it is met: one frame, unless the UI thread is busy, and the typing hand must be faster than the click. Undo brings the text back.

#### ED-IN-01 The sentence "Couldn't save. Your text is still here" goes away when the caret is moved
- Where: `SRC/app/TranscriptController.kt:206` (`failed = false` for every `onDraft`), `LineEditor.kt:93-96` (a selection change calls it as well)
- Origin: phase
- Path: after a refusal, or after a restart that offers a kept text, a click into the field takes the sentence away although nothing was typed or stored. C-10 says that the editor says so for as long as it is open, and `LineDraft.failed` promises "nothing has been typed or tried since". The text itself stays and is stored at the next chance.
- Red case: `onDraft(draft.text, 0)` after a refusal; assert `failed`.
- Fix: clear `failed` only when the text differs.
- Confidence: high

#### ED-IN-02 A correction of a word that another line has at the very same start can never be stored, and "try again" cannot help
- Where: `SRC/app/TranscriptEdits.kt:91-94`
- Origin: phase, intended (the check keeps the text from landing in another line)
- Path: two people say "ok", and both words have the same start and end in two lines. The save throws inside the transaction and the editor says "Couldn't save … try again" each time. In the run 783 of 79,336 saves were refused, with a vocabulary of 8 words and starts on an 80 ms grid, so far denser than real talk; all four refusals that I looked at were such ties. The same ties changed another line in 4 saves and made an undo differ in 8.
- Not established: whether Deepgram ever gives two people the same word at the same millisecond. If it does: keep the line of an edit as a tie-breaker, or say another sentence.

#### ED-IN-03 While an editor is open on the Mac, the typed text has no copy anywhere until the line is left
- Where: `desktopApp/.../Main.kt:132,148,157` are the only callers of `flushDraft` there (`grep -rn flushDraft`); `keep` runs only in a flush, after a refusal and at the end of a draft
- Origin: phase
- D-16 says that leaving the app saves the draft. On the Mac, switching to another app is not taken for that. A forced quit, a crash or a power cut then costs the text of the one open line, also hours later. `keep()` at the loss of the window's focus would close it.

#### ED-IN-04 Cmd+Z held down undoes and brings back in turns
- Where: `SRC/ui/shell/AdaptiveShell.kt:239-245` (each repeated KeyDown is an act), `TranscriptEdits.kt:54-66`
- Origin: phase
- An undo of an undo is the change again (C-09), so a held key ends in a state of chance, and each round adds rows that are never deleted, 41 for a "Replace all 41". For the same reason two presses for two changes give the first one back; that is decided in C-09, but a user will not expect it. Ignoring repeats until the key is up would be enough for the first part.

---

### Checked and found sound
- Typing during a save: stored in a second round, and the editor closes only when what is stored is what stands there (`TranscriptController.kt:270-283`).
- A refused save keeps the draft in its own recording; another recording can be edited meanwhile; a pause or quit tries both (`:142`, `:291-301`).
- A dropped draft cannot come back from a write under way: the entry is made from `_drafts` inside the files' lock (`:223-226`, `LocalPrefs.kt:238-244`).
- A new run that lands under an open editor: the old lines stay until the draft is gone, and the save goes to the audio time in the new run (`:317-337`, `TranscriptEdits.kt:75-95`).
- A kept text never goes over something newer in the current run (`:239`). One that waits is not touched by any other path (`:224`), and when the rows cannot be read it goes on waiting.
- Undo: an act has one stamp on all it adds and revokes, in one transaction, so there is no half act in the rows (`TranscriptEdits.kt:58-66`, `:98-109`). A snackbar's offer takes back only its own act (`:61`), also after another recording was opened, where it finds another last act.
- Replace: all changes or none, and none when a line reads another way or another run is current (`TranscriptEdits.kt:38-44`); the count must belong to the lines on screen (`TranscriptController.kt:595`).
- "Use Deepgram's text" stores an open draft first, so the Undo brings it back (`:512-522`).
- Order of locks: `saving`, then `changing`, then the database, then the stamps' mutex; `comparing` and the files' monitors are leaves, and nothing waits inside the monitors. `read` takes `changing` only after `offerKept` has ended. I found no circle.
- The stamps' first read inside a write transaction uses that transaction's connection, and outside of it a reader of a WAL database, so neither waits for the other (`Hlc.kt:39-43`). A failed seed is read again at the next call.
- Clock set back, restart, rows of a second device: the next stamp is greater than every stored one (`TranscriptDao.kt:34-41`).
- The quit ends: the wait is for a job outside it, 3 s at most, `exit` comes after the cancel, and a second quit does nothing (`Main.kt:214-222`). The text is on the disk before the first database call (`TranscriptController.kt:292`).
- Android saves on pause, in the app's scope, and builds no graph before consent (`MainActivity.kt:157-161`, `:290-292`).
- Both settings files: a write stopped at any place leaves one whole file, also from the file of an older build; a cut in the first line of an old file harms only its date comment (`LocalPrefs.kt:47-97`, followed by hand for both orders). One damaged file never reaches the defaults.
- Both files damaged: a new device id and the switch on by default are possible, but the whole library is not new, because the two moments are never set before the latest discovery (`AutoTranscribe.observe`, `now`). Everything old is then asked about.
- A byte of a correction cannot reach a setting (own files), and a damaged drafts file does not stop the start (`needed = false`).
- Android backup takes none of the new files: `allowBackup=false`, and every domain is excluded whole (`data_extraction_rules.xml`).
- Find: 2,000,000 random searches with marks, joiners, Korean syllables, half surrogate pairs and both forms of letters: no exception, no match that reads otherwise (run). 200,000 edits with the same letters, also in languages without spaces: what is saved is what is shown (run).
- A long repeated sentence in the same run: the nearest start is its own at distance 0, so the right one is changed. (Short words in another run: ED-CR-01.)
- Logs: every event of this area has enum words, counts and class names. The `toString` of drafts, lines, edits, labels and results has lengths, no text. They do hold line, recording and device ids, and no log call prints them. Decoder messages that quote text are caught and dropped (`LocalPrefs.kt:246-250`).
- Key acts: the key is never in the state, and the first look at the store cannot write over a later act (`SettingsController.kt:147`, `:329`).
- "Transcribe all" and "Not now" act on exactly the ids that were asked about (`LibraryController.kt:326-340`, `AutoTranscribe.send`).

---

## Part 4: Screens

#### SC-CR-01 On the Mac, Escape pressed in the Find field throws away the correction typed in an open line editor, without a word and without an undo
- Where: CM/ui/transcript/FindBar.kt:85-89 (both find fields take only Enter); CM/ui/transcript/TranscriptList.kt:125-126 (the editor's back handler is registered after the bar's, so it wins); JC/app/TranscriptController.kt:260-263 (`backFromDraft`, on the Mac `dropDraft`), :208-211 (`dropDraft` also removes the copy kept on disk), :543-545 (`openFind` leaves an open draft as it is). `grep -rn "Key.Escape"` over `commonMain` and `jvmCommonMain` gives one handler only: LineEditor.kt:100.
- Origin: phase
- Path: Mac. (1) "Edit" on a line, type a correction, do not save. (2) Cmd+F, for example to see how the name is spelled elsewhere; the focus goes to "Find" (FindBar.kt:79-82) and the editor stays open with its text, perhaps scrolled out of sight. (3) Press Escape to close the bar the user is typing in. The field does not take the key, so the window turns it into a back event, which goes to the editor: the draft is dropped. The find bar, which the user wanted closed, is still open. The text is gone from memory and from the kept file; there is no message and nothing for Undo, because nothing was stored. If the editor is off screen the user does not even see it happen. The same happens with the focus on the player's slider or on any button.
- Why nothing stops it: every other way out of a line saves it (TranscriptController.kt:266-285; taps :497 and :505; Replace :599; leaving the recording; pausing the app :291-301), and on Android Back saves too. Only Escape drops. UI-SPEC "Keyboard and pointer" orders this ("Escape closes the innermost thing: menu, then editor (draft dropped), then find"), and JT/ui/TranscriptKeysUiTest.kt:381-416 (`escapeClosesInnermost`) pins it. The code follows the contract. I report the contract as wrong: dropping is a clear act inside the editor's own field, but not when the key was pressed in another field.
- Red case: `TranscriptKeysUiTest`, `shell(mac = true, width = 1000)`: choose "Edit" on a line, type "two and a half", `chord(Key.F)`, then `chord(Key.Escape, command = false)` while the field "Find" has the focus. Assert that "two and a half" is either still in `actions.drafts.value` or in `app.stored()`, and that the bar is closed. Today the draft is gone and the bar is open.
- Fix: in `FindBar`, let the `keys` modifier take Escape and call `actions.onCloseFind`. For Escape pressed anywhere else outside the editor's field, `backFromDraft` should save, as it does on Android; then only LineEditor.kt:100 and "Keep as it was" drop. Must not break: Escape inside the editor's field still drops; a menu or tooltip still closes first. `escapeClosesInnermost` and the spec line need a deliberate change, because step 2 of that test presses Escape outside the editor.
- Confidence: high that the code does this. Not established: I did not press the keys in a running app. I assume that the text field itself does not consume Escape; the harness in JT/ui/TranscriptEditUiTest.kt:1071 makes the same assumption about unhandled Escapes.

### Warnings

#### SC-WR-01 "No speech found" says "The audio is kept, and you can still play it." when the audio is missing or cannot be played on this device
- Where: CM/ui/transcript/TranscriptCard.kt:150 (the sentence) and :42 (the one branch of `cardToShow` for a finished run that ignores `here`). `grep -rn "still play"` over both main source sets: one place.
- Origin: phase
- Path: a recording whose run ended with no words, and whose state is `MISSING` (file gone) or `CANT_PLAY_HERE`. The list shows the transcript card with "The audio is kept, and you can still play it." Below it, in place of the player, stands the status card that says the file is missing on this device, or cannot be played on it. The first text is untrue about whether the audio is safe.
- Why nothing stops it: RecordingDetail.kt:342-344 computes `here` and passes it in, but :42 does not use it. JT/ui/RecordingDetailUiTest.kt:347 tests "No speech found" with a safe recording only; the loop over the three states (:363) uses a transcript with lines.
- Red case: `RecordingDetailUiTest`: for `MISSING` and `CANT_PLAY_HERE`, `withTranscript(safe.copy(vaultState = state), { Loaded("r", emptyList(), emptyList()) })`, assert that no node contains "you can still play it".
- Fix: say the second sentence only when the audio is here and plays. Keep the headline and the first sentence in every state.
- Confidence: high for the code. The state is unlikely: it needs a silent recording and a lost or unplayable file.

#### SC-WR-02 "Needs an app update. Your paid result is kept." is shown when the paid answer was not kept
- Where: TranscriptCard.kt:142, fed by TranscriptController.kt:661 (every `API_CHANGED` is `NeedsUpdate`). `PAID_KEPT` has one other use, :135, which is right (all parts done).
- Origin: phase
- Path: Deepgram answers with a 2xx other than 200, or with an answer larger than the client accepts. JC/transcribe/TranscribeJob.kt:253 and :255 call `refused(..., API_CHANGED)`, which stores the status and no bytes. The card then promises a kept result that does not exist. The other source of `API_CHANGED`, a stored answer that cannot be read, is the one the sentence was written for.
- Why nothing stops it: `cardFrom` has the run's `requestState` (it uses it at :669 and :688) but not for this choice. Ledger.kt:92 goes on giving the part up, so the sentence stays.
- Red case: `TranscriptControllerTest`: `sent(plan(run, CORE_MS), "FAILED", 202)`, `jobEnds(run, "FAILED", "API_CHANGED")`; assert that the copy does not contain "is kept".
- Fix: add `PAID_KEPT` only when the newest request is `DONE`; otherwise say that the answer could not be used.
- Confidence: high for the path in the code, low that Deepgram ever sends such an answer.

#### SC-WR-03 On the Mac, making the window wider or narrower than 1200 dp (full screen and back) loses the place in the transcript and whatever is typed in an open dialog
- Where: JC/ui/shell/AdaptiveShell.kt:443-458. `panes()` (:373, a plain lambda) is called in a `Row` or in a `ModalNavigationDrawer`, so crossing 1200 dp disposes the whole detail and builds a new one. What is lost: the list position and "follow" (`rememberFollowState`, TranscriptList.kt:175-180, held by RecordingDetail.kt:278), the text in `NameDialog` (FolderPane.kt:164, used at RecordingDetail.kt:466, 484 and 675 and FolderPane.kt:89 and 92), and the open "Transcribe…" dialog with its language (RecordingDetail.kt:282, TranscribeDialog.kt:81-84).
- Origin: the branch is older (`git show origin/main:` AdaptiveShell.kt:360-375). Losing the place in a transcript, and the Transcribe dialog, came with the phase; nothing of that kind existed before.
- Path: the desktop `Window(` (Main.kt:155) sets no size, so it opens below 1200 dp. Read two hours into a long transcript, then press the green button: full screen is wider than 1200 dp on the operator's Mac, and the list stands at the title again. If the recording is not the one being played, "Back to current line" cannot bring the place back.
- Why nothing stops it: `rememberSaveable` restores only at the same place in the composition, and this is another one. The library's own list survives because its state is hoisted above the branch (:357). Drafts, the find bar and the card live in the controller and survive. UI-SPEC M-10 asks for a resize between 360 and 752 only; AdaptiveShellUiTest and LibraryUiTest use fixed widths of 1200 and 1280 and do not cross.
- Red case: `AdaptiveShellUiTest`: a transcript of 500 lines at 1100 dp, scroll to line 300, set the width to 1300 dp in the same composition; assert that line 300 is still displayed. Second case: the "Rename recording" dialog with typed text.
- Fix: `val panes = remember { movableContentOf { ... } }` with its inputs read as state, or keep one layout and only add the column beside it. Must not break the drawer's focus and Back handling (:338).
- Confidence: high for the disposal. Not established: the exact dp width of the window at first start, and whether the list ends exactly at the top or at the start of an open draft (`BeginsAtTheDraft` starts anew too).

#### SC-WR-04 While one correction cannot be stored, "Edit" on another line, "Use Deepgram's text", "Replace" and "Replace all" do nothing and say nothing where the user is looking
- Where: TranscriptController.kt:196, :515, :599 (`grep -n "!saveDraft("`: these three, no others).
- Origin: phase
- Path: full disk. The correction on line 10 is refused and its editor stays open with the "couldn't save" text. The user scrolls to line 400 and chooses "Edit", or presses "Replace all 12" in the find bar. `saveDraft` is refused again and the act returns. The only sign is the supporting text under an editor 390 lines away. Each press looks like a dead button.
- Why nothing stops it: a refused act of its own does speak (:518, :527, :605). For this case JT/app/TranscriptControllerTest.kt:1163-1171 asserts that no notice comes ("the editor says so"). That holds only when the editor is on screen; FindReplaceUiTest `draftComesFirst` has three lines, all visible.
- Red case: `FindReplaceUiTest` or `TranscriptEditUiTest` with many lines: refuse the write, leave the editor off screen, press "Replace all"; assert that the not-saved text is displayed somewhere.
- Fix: when the act is given up, either `say(of, TranscriptNotice(NOT_SAVED))` or scroll to the open editor. The second also gives the way on. Nothing typed may be lost; `refusedActsSayWhatIsTrue` needs its last assertion changed.
- Confidence: high for the silence, and a full disk is needed.

#### SC-WR-05 A confirmed "Transcribe again…" that could not be written ends in silence
- Where: TranscriptController.kt:438-443 and :471-483. With a finished transcript the card is null (:658), so `shown` and `queued` are null and line 480 has nothing to put back. The result goes to the log only (:481). Card acts and the first "Transcribe…" have a milder form: the old card comes back without a reason.
- Origin: phase
- Path: open a transcribed recording, "Transcribe again…", choose Hindi, confirm. The disk is full, or the audio stopped being safe meanwhile (`RequestResult.NotSafe`). The dialog closes and nothing else ever happens. The user believes that a new transcript was ordered and may wait for it.
- Why nothing stops it: there is no `say(...)` in `ask`. `LibraryController` raises the storage alert for its own writes, but this path does not go through it. `anActThatFailsIsStillThere` (TranscriptControllerTest.kt:684) covers only a card with a button.
- Red case: `TranscriptControllerTest`: a finished run on r1, `CREATE TRIGGER ... BEFORE INSERT ON job ... RAISE(ABORT)`, `actions.onTranscribe("r1", "hi")`; assert one notice. Today `notices` stays empty.
- Fix: in `ask`, on an exception, `NotSafe` or `Unknown`, send a notice such as "Couldn't start. Nothing was sent; try again." No money is at stake: nothing was sent.
- Confidence: high for the code; the state is unlikely.

#### SC-WR-06 With the find bar open, saving any line throws the list back to the current match
- Where: FindBar.kt:225-239 (`LaunchedEffect(found, match)`), with TranscriptController.kt:566-585, which makes a new `Found` after every change of the lines; `Found` (TranscriptModels.kt:108) is a plain class, so the new one is never equal to the old one.
- Origin: phase
- Path: search "ana", stand on match 1 of 41 near the top, scroll by hand to line 600, correct something there and save. The lines change, the count is made anew with the same result, the effect starts again, line 1 is not visible, and the list jumps to it. The user loses the place after every correction. A rename of a speaker that gives new lines does the same.
- Why nothing stops it: the KDoc promises "Once per match: the user may look around meanwhile", but the key is the count object, not the match.
- Red case: `FindReplaceUiTest` with many lines: open find, scroll far from the current match, edit and save a line there; assert that this line is still displayed.
- Fix: key the effect on what the user asked for (query, whole words, and the match or a step counter), not on `found`. Must still scroll for a new query whose first match has the same position, and after "Replace".
- Confidence: high for the restart of the effect. Not established by running: whether anything else moves the list at the same moment.

#### SC-WR-07 A file that this device cannot read fails at the first try, but the card says "after several tries" and offers a paid-looking Retry that cannot help
- Where: TranscriptCard.kt:132 and :138; the cause is TranscribeJob.kt:68-70 (`UnusableAudio` becomes `Failed(VERIFY_FAILED)` at once, "the same file fails the same way every time, so this is final") and `faultOf`, TranscriptController.kt:705.
- Origin: phase
- Path: a stored file whose container is damaged, or whose read fails. One pass, one failure. The card: "This device couldn't finish the job after several tries. Trying again may cost about US$…" with "Retry transcription". It was one try, and every retry ends the same way, before anything is sent.
- Why nothing stops it: `RunFault.DEVICE` is shared by real used-up retries and by this final failure.
- Red case: `TranscriptControllerTest`: `jobEnds(run, "FAILED", "VERIFY_FAILED")` with no request row; assert that the copy does not contain "several tries".
- Fix: a fault of its own, "This device can't read the audio of this recording.", with no claim about tries. Keep the button only if a transient read error should stay retryable.
- Confidence: high for the wording. Whether a transient disk error also lands here was not established; then Retry does help, and only the "several tries" part is untrue.

#### SC-WR-08 After a key is saved without a connection, held transcripts keep asking for a key that is already there
- Where: TranscriptController.kt:675 (every `AUTH` hold without a 401/403 is `Hold.NO_KEY`, whatever `setup.hasKey` says), TranscriptCard.kt:123 ("Add your Deepgram key in Settings."), CM/ui/alerts/AlertBanners.kt:157 ("They continue when a key is saved."), JC/app/SettingsController.kt:293-301 and :347-352.
- Origin: phase
- Path: a run is held because the key was removed. The user saves a new key while offline. The key is stored, its test ends in "Can't reach Deepgram", and `keyChanged` is called only for a test that works (:351). Card and banner go on saying that a key must be added and that the runs continue once it is saved. It is saved, and they do not continue: no later start of the app tests the key by itself (`runTest` is called from `saveKey` and `testKey` only), and the connection coming back does not either. New recordings, meanwhile, do go out with that key.
- Why nothing stops it: JT/app/LibraryControllerTest.kt:777-780 pins that the banner stays for an unproved key. The way on is "Test key" in Settings, which neither text names; the card's button at least leads to that page.
- Red case: `TranscriptControllerTest`: a run `BLOCKED`/`AUTH` with no request status, `setup.value = CardSetup(hasKey = true)`; assert that the copy is not "Add your Deepgram key in Settings."
- Fix: with a key present, say "Your key isn't tested yet. Test it in Settings." in card and banner. Or free the held runs when the key is saved: a bad key only holds them again with a 401. The second needs a look at D-06 first.
- Confidence: high for the code path; it needs held runs and a missing connection together.

#### SC-WR-09 "It continues when the app is open." is shown while the app is open
- Where: TranscriptController.kt:672 (every `WAITING_REMOTE`), TranscriptCard.kt:119. The job returns that state from `later()` for three causes (TranscribeJob.kt:211 and :219, and the ledger's `Wait`), not only for Android's background limit, for which UI-SPEC line 487 wrote the sentence.
- Origin: phase
- Path: (a) Android: the worker held the run back, the user opens the app, and until the 30 s (`WAIT_MS`) have passed the card shows this sentence in the open app. (b) Mac or Android: two recordings with the same audio are asked for together. The lane runs two jobs at once (JC/jobs/JobRunner.kt:77-85), the second gets `Wait` while the first uploads, and says this every 30 s for as long as that takes. There is no background limit on a Mac at all.
- Why nothing stops it: the card has no cause to look at. It heals by itself and costs nothing.
- Red case: `TranscriptControllerTest`, `CardSetup(isMac = true)`, job `WAITING_REMOTE`; assert another sentence than the Android one.
- Fix: without a real background reason, show the plain queued card; or word it so that it is true in both cases.
- Confidence: high for the mapping. Medium for (b): I did not establish how often two visible recordings share their audio, since duplicates from Plaud are hidden.

### Info

#### SC-IN-01 Turning "Transcribe new recordings on this device" off does not stop what is already queued, and no screen says so
- Where: SettingsController.kt:309-314 (the KDoc says so: "what is on its way goes on"), helper text SettingsScreen.kt:343-346, UI-SPEC "Decided here" 16 (no stop control).
- Origin: phase
- Path: up to 36 hours of audio (the guard of D-05) can be queued without a tap; a user who turns the switch off to stop spending sees only "Transcript queued".
- Why nothing stops it: decided on purpose. What is missing is the sentence.
- Red case: none; a question of copy.
- Fix: one sentence in the helper: "What is already queued still goes out."
- Confidence: high.

#### SC-IN-02 "Transcribe again…" opens on the mixed language, which is usually the transcript already on screen; "Use kept transcript" then changes nothing and says nothing
- Where: TranscribeDialog.kt:81; TranscriptController.kt:438-443.
- Origin: phase. Path: open the dialog on a transcript made with the default and press the confirm button: no visible effect, and no cost. Why nothing stops it: E21 decides the default. Red case: none. Fix: a short notice, or name the current language in the dialog. Confidence: high.

#### SC-IN-03 The notice "New transcript failed" can only be ended by sending again
- Where: TranscriptCard.kt:41; UI-SPEC "Decided here" 13.
- Origin: phase. Path: a re-run fails and the user is content with the old transcript; the notice stays over it for good, and going back to a kept transcript does not clear it. Why nothing stops it: decided. Red case: none. Fix: one quiet dismiss act. Confidence: high for the notice, medium for the kept transcript case.

#### SC-IN-04 "Trying again at 14:32." can stand after 14:32
- Where: TranscriptController.kt:666 compares with the clock only when a row or the setup changes (:425-430).
- Origin: phase. Path: the lane is busy with a long recording when the time comes, so the row does not change. Why nothing stops it: no timer. Red case: `TranscriptControllerTest`, `nextRunAtMs = now + 60 s`, advance 61 s without a write, assert `Queued()` without a time. Fix: draw anew at `nextRunAtMs`. Confidence: high.

#### SC-IN-05 One failed read of the runs leaves the recording without a card until another one is opened
- Where: TranscriptController.kt:432-436 (the flow is not collected again after an exception).
- Origin: phase. Path: one database error, then neither "Transcribe…" in a card nor progress for this opening; leaving and coming back helps. Why nothing stops it: only a log line. Red case: a DAO that throws once, then assert a card. Fix: retry with a pause, or the "Couldn't open" card. Confidence: medium; I know no cause for a single failed read.

#### SC-IN-06 The dialog says that a kept result is used for a run whose kept answers cannot be read
- Where: TranscriptController.kt:486-493 with `TranscribeRequests.isPaid`.
- Origin: phase. Path: a run in `API_CHANGED` with all its parts stored; the same language is offered as already paid, and the confirm gives no transcript. Nothing is sent or paid. Red case: such a run, `isPaid` true, then the request; assert that the card does not simply stay. Fix: let the dialog say that an app update is needed. Confidence: medium.

#### SC-IN-07 "Undo last change" says nothing when it worked, and a second press brings the change back
- Where: TranscriptController.kt:525-528; `TranscriptEdits.undo`.
- Origin: phase. Path: the changed line is off screen, the user sees no effect and presses again, which redoes it. Nothing is lost, and a third press undoes it again. Red case: none. Fix: a notice "Change undone." or go to the line. Confidence: high.

#### SC-IN-08 On Android a change to dark mode, font size or language rebuilds the screen, and text typed in a name dialog is lost
- Where: androidApp/src/main/AndroidManifest.xml:25 (`configChanges` has no `uiMode`, `fontScale`, `locale` or `keyboard`), FolderPane.kt:164 (`remember`, not `rememberSaveable`), TranscribeDialog.kt:81.
- Origin: older; the speaker name and the Transcribe dialog came with the phase. Path: automatic dark mode at sunset while a name is being typed. The draft of a line is safe (controller), and so is the list's place (`rememberSaveable`). Red case: a state-restoration test of `NameDialog`. Fix: `rememberSaveable` for the text. Confidence: medium, not tried on a device.

#### SC-IN-09 A title or folder name that cannot be stored closes its dialog, and the typed name is gone
- Where: FolderPane.kt, `NameDialog`, the branch `FolderResult.Ok, FolderResult.NotEditable` closes in both cases.
- Origin: older (the same line is on `origin/main`). Path: full disk, rename a recording, "Save title": the dialog closes with the old title, and only the storage banner hints at it. Red case: `onConfirm` returns `NotEditable`; assert that the dialog is still there with its text. Fix: keep it open with an error. Confidence: medium.

### Checked and found sound
- A double tap or a double Return on a confirm that spends: the state is left before the callback (RecordingDetail.kt:454-460, LibraryScreen.kt:365), card acts go through `compareAndSet` (TranscriptController.kt:446-468), and the request is one write transaction (TranscribeRequests.kt:88).
- "Try now" twice is one try (LibraryController.kt:346; `tryNowOnce` in LibraryControllerTest).
- Return in a dialog that spends: the safe button has the first focus (AppTheme.kt:356-360); no shortcut spends, there are only Cmd+F and Cmd+Z (AdaptiveShell.kt:231-251); Return in "Replace with" replaces nothing (FindBar.kt:85-89).
- A price that is unknown or cannot be read is never shown as free (TranscribeDialog.kt:85-87, TranscriptController.kt:485-493).
- The backlog question: what is sent is the list of ids that was asked about, and unknown lengths are named (LibraryScreen.kt:355-376, AlertBanners.kt:180-204).
- Typed text survives leaving the line, the recording and the app, a refused save and a kill (TranscriptController.kt:220-301); text typed during a save is saved in a second round (:270-283).
- "Your text is still here" is said only where it is true (TranscriptController.kt:518, :527, :605; `refusedActsSayWhatIsTrue`).
- Undo in a snackbar takes back only its own act and never stands over another recording (TranscriptController.kt:180-182, :531-533; RecordingDetail.kt:318-332).
- Two recordings are not mixed: dialogs and details are keyed by `row.id` (RecordingDetail.kt:282-283), follow state by `key(of)` (TranscriptList.kt:175), drafts by recording, and the find bar closes when another recording opens (TranscriptController.kt:176-182).
- A fold or a look at Settings keeps the draft, the find bar, follow and the place (controller and `rememberSaveable`; only the 1200 dp branch breaks it, SC-WR-03).
- Thirty hours of lines: one `LazyColumn` with lazy items, no line composed off screen (RecordingDetail.kt:392-431); the search runs off the UI thread and a new one ends the old one (TranscriptController.kt:566-585).
- A tap on a word in Hindi or mixed script: the offset comes from the drawn layout and is matched to stored word borders, a space belongs to the word before it, and an edited line falls back to its start (TranscriptController.kt:626-635, :732).
- Find in Devanagari: comparison in NFC with offsets mapped back to the stored text, and whole words count marks and joiners (CM/transcript/FindReplace.kt).
- A locked key store is never shown as "no key" (AppGraph.kt:167-174, LibraryController.kt:231); such a run is queued with its next time (TranscribeJob.kt:206, :289).
- "Deepgram refused your key" appears only after Deepgram's own 401 or 403 (TranscriptController.kt:675, :695).
- "Too long" and "too large … Nothing was sent to Deepgram" are true: they are refused before any send (TranscribeJob `advance`).
- "N of M parts are done and kept" counts stored answers only, and the price of a retry covers only the rest (TranscriptController.kt:725-729).
- A lost answer is never sent a third time without the user's yes (Ledger.kt:85-92, TranscribeRequests.kt:132-135), and the card names the possible second charge (TranscriptCard.kt:143-149).
- No state by colour alone: badges have a glyph and a word (AppTheme.kt:176), the current line a rail and a state description (TranscriptLineItem.kt:117), find marks a line or a box (:157-173), chips and the switch a check.
- Keyboard and screen reader: the line menu opens from a button, Shift+F10, long press and right click (LineMenu.kt:66-105), "Play from here" is a custom action, hidden find buttons are neither reachable nor announced (FindBar.kt:153-160), and the match count is a live region (FindBar.kt:99).
- Glyphs are bundled path data, nothing is loaded at runtime, and all share one builder (Glyphs.kt).

---

## Part 5: Players and app shells

#### PL-CR-01 On the phone, leaving the app cuts off the part that is being transcribed: it is sent a second time, and the second time it happens the transcription stops
- Where: `AM/work/WakeWorker.kt:44` and `:50-54` (`inFront()` is asked once, when the worker starts), `:91` (`if (inFront) null`), `:111-116` and `:128-129` (the one-time run is asked for only when the library goes from no transcript outstanding to one); `JC/app/AppGraph.kt:119`, `:126-129`, `:285`, `:304`. Every writer and reader of the deadline: `grep -rn 'hostDeadlineMs\|wakeAndWait\|APP_OPEN' --include='*.kt' shared/src/*Main androidApp/src/main desktopApp/src/jvmMain`.
- Origin: phase (the deadline, the gate and the transcript run are all new)
- Path:
  1. A. The user taps Transcribe on the phone for a 5-hour recording (parts of about an hour, about 287 s each by the phase's own measurement). The row becomes `QUEUED`, so the one-time worker starts within seconds, while the app is still on the screen. `deadlineMs(now, inFront = true)` is null, so `hostDeadlineMs = null`.
  2. The user puts the phone away after a minute. Nothing tells the graph: `onPause` only stores the draft (`MainActivity.kt:157-161`), and there is no `onStop`.
  3. Part 1 ends at about 4:48 and part 2 starts. It needs until about 9:36. The gate allows it although the worker stops waiting at 9:00, which is the case D-01 forbids ("In a background wake no new chunk starts with under 6 minutes left").
  4. At 9:00 the worker returns success. The process has no visible activity, no worker and no service, so Android caches it and freezes it. The request is cut off after `SENT`: the row becomes `LOST` and the part goes out again.
  5. B. The same without any worker. In a run that is still going, the one-time worker is over after 9 minutes and `appears(...)` never fires again, because a transcript is still outstanding. Whoever then opens the app for a minute lets the lane's timer start the next part (`AppGraph.kt:250-261`, the old deadline is over), and leaves with that part in flight. It is lost for certain, because nothing holds the process.
  6. The second loss of the same part is `MAYBE_CHARGED` (`Ledger.kt:91`, `TranscribeJob.kt:104`). Two short looks at the app during a long run therefore end in "We can't tell whether Deepgram charged for this" and a transcription that stands still until a tap. Each loss sends about an hour of audio again, about US$0.31 if the lost one is billed (the phase measured that as `unknown`).
- Why nothing stops it: `PartGate.enoughTime(null, …)` is always true (`PartGate.kt:17`). `partGate` of the Android host is `OPEN` (`MainApplication.kt:29` passes none). The note at `WakeWorker.kt:86-90` says "Null while the app is on the screen, which Android does not end", which is true at that moment only. D-06 limits the damage to one automatic re-send; it does not prevent the loss. `WakeDeadlineTest.theAppInFrontHasNoDeadline` asserts exactly the faulty case: in front at the start, and a part may start at minute 8.
- Red case: `WakeDeadlineTest`, new case `leavingTheAppBringsTheDeadlineBack`: a run that began in front at `startMs`; the app is no longer in front at `startMs + 4 min`; a part asked for at `startMs + 4 min 48 s` must be refused. And `DownloadsAppearTest`: a transcript is outstanding, its one-time run has ended, the activity is stopped; one more run must be asked for.
- Fix: two small changes at the same root.
  1. Give `wakeAndWait` the worker's end always, and ask whether the app is in front at each part, not once: the host passes a gate (or a `() -> Boolean`) that is read inside `laneGate`.
  2. When the activity stops with a transcript outstanding, enqueue `ONCE_TRANSCRIPT_NAME` (KEEP). The part that is under way then gets its 9 minutes instead of none.
  It must not break: no refusal while the app really is in front; the Mac, which has no deadline; "no foreground service in this phase".
  What stays: a part that starts in front at minute 8 of a worker, left at 8:10. The run enqueued in (2) covers that one too, if it is not dropped by KEEP while the first is still running, so it must be enqueued after that one ends or under a second name.
- Confidence: high for the code path (the null deadline, no second worker, the part that starts). Medium for the last step: that Android freezes the process soon after the worker ends was not measured on the Fold. While a recording is playing the service holds the process, and the fault does not show.

#### PL-CR-02 After the Android activity is made anew while a recording plays, the screen says it is not playing, there is no Pause, and Play starts it from the beginning
- Where: `JC/app/LibraryController.kt:518-522` (`attach` sets `_loadedId` and `loaded` to null), called at `JC/ui/shell/AdaptiveShell.kt:154`; shown at `AdaptiveShell.kt:302-304` and `:430` (a fresh `IDLE` bar when `id != loadedId`), `:309-316` (Play then means `library.play`, a new load). `androidApp/src/main/AndroidManifest.xml:25`: `configChanges` has no `uiMode`, `fontScale`, `locale`, `keyboard` or `navigation`.
- Origin: older in its effect (on `origin/main` the id was a `remember` in the shell, lost in the same way). The phase moved it into the controller, which outlives the activity, and clears it there on purpose; and it adds new harm, because the transcript depends on it.
- Path: play a recording on the phone. Any one of: the system goes to dark mode at sunset; the font size changes; a Bluetooth keyboard connects; or the app is swiped out of Recents and opened again (`MediaSessionService.onTaskRemoved` keeps a playing service alive, read in the 1.11.1 byte code). A new `AndroidPlayer` joins the session and its state is `PLAYING` at, say, 41:10. But `attach` has made `loadedId` null. The detail of that very recording shows "0:00" and "Play" while it is heard. No control on the screen pauses it. A tap on Play loads it again and begins at 0:00, so the place is lost. The transcript marks no line and does not follow (`TranscriptController.kt:735`), and a tap on a word, which must keep a playing recording playing (D-15), loads it again and leaves it silent (`goTo` finds `loaded == null`).
- Why nothing stops it: the KDoc of `attach` says "a new engine has nothing loaded, whatever the one before it had". That is true of the Mac's engine only. `AndroidPlayer.kt:29-33` and `:80-82` are written for the opposite: the next controller "reads the live state on connection". `PlaybackServiceTest.survivesActivityRecreation` proves that the engine survives and never looks at the shell.
- Red case: `AdaptiveShellUiTest`, case `aNewShellJoinsWhatIsPlaying`: play the first recording; remove the shell and compose a new one whose `newPlayer` returns a player with the state `PLAYING` at 65,000 ms; assert that the button reads "Pause", the time reads "1:05", and a click calls `pause` and no `load`.
- Fix: in `attach`, keep `_loadedId` and carry `loaded` over to the new player instead of dropping them. Where the player then says `IDLE` (the Mac, or a service that is gone) the recording counts as not loaded: `onPlayPause` must ask for that and call `library.play`, because `DesktopPlayer.play()` does nothing in `IDLE`. It must not break: one controller per shell, the bar of a recording that is not loaded, and `goTo`, which already treats `IDLE` as unloaded (`LibraryController.kt:650`). Adding `uiMode|fontScale|…` to the manifest would hide some of the ways in, not the one through Recents.
- Confidence: high for the code path; not seen on a device. Severity rests on "the screen says something untrue"; no audio or text is lost.

#### PL-WR-01 On Android a tap on a word, the slider or "−15 s" after the end of a recording starts the sound
- Where: `AM/player/AndroidPlayer.kt:120` (`seekTo`) and `:122` (`skipBy`); reached from `LibraryController.goTo` (`LibraryController.kt:511`) for a tapped word and a `RecordingRoute`, and from `AdaptiveShell.kt:317-318`.
- Origin: the engine's part is older; the tap on a word and its promise are the phase's.
- Path: a recording plays to its end. The bar shows "Play" (`ENDED`). The user taps a word at 12:00 to read along. ExoPlayer's `playWhenReady` is still true at the end, `seekTo` leaves it alone (byte code of `ExoPlayerImpl.seekTo`: it changes the state to buffering and nothing else), and the player goes on by itself: a meeting is heard aloud from 12:00. D-15: "A tap never starts sound: playing stays playing, paused stays paused." The Mac does it right: `DesktopPlayer.kt:175` turns `ENDED` into `PAUSED`.
- Why nothing stops it: `pauseAtEndOfMediaItems` is set nowhere (`grep -rn pauseAtEndOfMediaItems androidApp/src`: no hit). The code knows the trap for a new file only (`AndroidPlayer.kt:92-95`, "pause() so the new item never inherits 'play'"). `FakePlayer` and `LibraryControllerTest` count calls and have no such state.
- Red case: `PlaybackServiceTest` (device), case `aSeekAfterTheEndStaysSilent`: load `opus.ogg`, play to `ENDED`, `seekTo(1_000)`, wait 800 ms; assert `PAUSED` and position 1,000.
- Fix: in `seekTo` and `skipBy`, pause first when `playbackState == STATE_ENDED`. One private function for both. `play()` at `:112-116` seeks on the controller directly and then plays, so it is not affected.
- Confidence: high from the code and the byte code; not run on a device.

#### PL-WR-02 On the Mac at 1.75x with "Skip silence" off, the shown position falls behind the sound by 1 to 3 seconds an hour, so the marked line is the wrong one
- Where: `DM/player/DesktopPlayer.kt:234-239` (`played × streamSpeed`), with `desktopApp/src/jvmMain/java/sonic/Sonic.java:906` (`(int)(period*(2.0f - speed)/(speed - 1.0f))`).
- Origin: the arithmetic is older; the line that follows it is the phase's.
- Path: at 1.75x the number above is a third of a pitch period, cut to a whole sample each time, so Sonic uses up a little more sound than 1.75 per frame. Measured with the vendored class and an hour of made-up voice: 16 kHz −3.23 s, 44.1 kHz −1.16 s, 48 kHz (every Opus file) −1.08 s. At 0.75x, 1x, 1.25x, 1.5x and 2x it stays within 5 ms an hour. Three hours of a 48 kHz recording at 1.75x without a seek: the bar, the marked line and the following list are more than 3 s behind what is heard, and a pause followed by a tap on the marked line goes back to the wrong place. At the end the position jumps to the full length.
- Why nothing stops it: each skip sets a new anchor, so with "Skip silence" on the error stays within one stretch between pauses. `SkipSilenceTest.kt:190` even says "at 1.75x the speed change itself rounds, which must not add up over skips"; it is tested over skips on a script of under a minute, never without them. Android asks Sonic for the real ratio (`SilenceProcessor.kt:167`) and has no such error.
- Red case: `DesktopPlayerTest`, case `positionHoldsForAnHourAt1_75x`: 60 minutes of a tone with changing pitch at 16 kHz through a fast fake line, skip silence off; just before the end the position must be within 150 ms of the source frame last written.
- Fix: in `stream`, carry the cut-off fraction into the next period, as later Sonic versions do; or, without touching the vendored file, count what Sonic has really used and publish it as an anchor every few seconds, as the skips already do. `offIsBitIdentical` (`SkipSilenceTest.kt:328`) compares with the old sound and would have to change for the first way, not for the second.
- Confidence: high; the number depends on the pitch of the voice.

#### PL-WR-03 The user comes back to the open app and the card says "It continues when the app is open", but nothing continues for up to 7 minutes
- Where: `JC/app/AppGraph.kt:119-129` (the deadline stays in force for a minute after it has passed) and `:285` (only `wake` ends it); `AM/MainActivity.kt:128-131` (`wake()` runs in `onCreate` and after consent only); the text: `CM/ui/transcript/TranscriptCard.kt:119`.
- Origin: phase
- Path: the phone transcribes a long recording in the background. The worker starts at 10:00 (deadline 10:09), part 1 is done at 10:04:48, and part 2 is refused because 4 minutes are left. The run waits (`WAITING_REMOTE`). At 10:05 the user opens the app from Recents. The activity still exists, so `onCreate` and with it `APP_OPEN` do not run. Until 10:10 each try of the lane, every 30 s, is refused, under a card that says the app only has to be open. The periodic worker leaves such a deadline behind every 30 minutes, also when it had nothing to do, so about a quarter of all warm returns fall into it.
- Why nothing stops it: a fresh tap on Transcribe with nothing else outstanding starts the one-time worker, which sees the app in front and sets the deadline to null; that heals it in about 30 s. With a run already outstanding no such worker is asked for (`WakeWorker.kt:128-129`). "Sync now" would end it; nobody knows that. `TwoLaneTest.gateRefusalIsNotAnAttempt` covers `APP_OPEN`, not a return without one.
- Red case: a host test that starts `MainActivity`, moves it to `CREATED`, calls `graph.wakeAndWait(WORKER, now + 6 min − 1)` with a queued run, moves it back to `RESUMED`, and expects the run to start.
- Fix: the one of PL-CR-01 (1) ends this too: a gate that asks at each part whether the app is in front needs no deadline to be lifted. `onStart` should then also wake the lane once, without `APP_OPEN`, whose unasked look at the credit is bound to an opening.
- Confidence: high for the code path.

#### PL-WR-04 "Skip silence" leaves out speech that is quiet all the time, and says nothing about it
- Where: `CM/player/SilenceRule.kt:71-74` and `:79` (`LEVEL = 512`, an absolute limit on the highest sample). It is the only place (`grep -rn 'LEVEL' --include='*.kt' shared/src/commonMain/kotlin/com/markxailabs/markora/player`), used by both hosts.
- Origin: phase
- Path: 512 of 32,767 is −36 dB below full scale. A file whose voice never goes above that (an imported voice note recorded from across a room, or the far person in a meeting) counts as silence. One second of it is enough: all but the first and the last 150 ms are dropped. If the whole file is that quiet, Play goes from 0:00 to the end in 300 ms. If only one person is, whole sentences of theirs are missing from the sound, while the transcript shows them, because Deepgram gets the file untouched.
- Why nothing stops it: nothing compares the level with the loudness of the file, and the bar shows no more than the chip. T-14 asked for "quiet speech with known word times" and says that the level "is settled by T-14". The tests use made-up words that reach 513 (`SilenceRuleTest.kt:77-79`), so they prove that the limit is where it is, not that it suits real voices. I found no measurement on a real recording in `evidence/`.
- Red case: `SilenceRuleTest`, case `quietVoiceIsNoSilence`: 10 s of a voice with peaks at 400 over room noise with peaks at 20; at least the voice must be played.
- Fix: first measure, for free: over the stored transcripts, the share of word times that fall wholly into ranges the rule drops. Then lower `LEVEL`, or tie it to the noise of the file (for example a multiple of the quietest tenth of the last minute, with 512 as the upper limit). The bounds of `SilenceRule` (under a second held, the same rule on both hosts) must stay.
- Confidence: high for the rule, low for how often it happens: I did not open any real recording. The setting is off at first and the stored audio is never changed.

#### PL-WR-05 A missing file together with a database that refuses a write ends the Android app
- Where: `JC/app/LibraryController.kt:539-547` (`vault.startupCheck(db)` inside `scope.async`, without a guard), awaited at `:496` and `:510` inside `scope.launch`; `JC/vault/VaultStore.kt:142-159` writes in a transaction and throws.
- Origin: older (the same call stood in `play` on `origin/main`); the phase adds the tap on a word and the route as ways in.
- Path: the disk is full and a vault file is gone (removed from outside, or lost). The user taps Play or a word. The engine says `FILE_MISSING`; `startupCheck` wants to mark the file lost; SQLite refuses; the exception goes through `await()` into a `launch` in the app's scope, which has no handler (`MainApplication.kt:24`; `grep -rn 'CoroutineExceptionHandler\|UncaughtExceptionHandler'` over the sources: no hit). On Android that is a crash. On the Mac it is a line in stderr.
- Why nothing stops it: every other act of this class goes through `saving { }` (`:363-371`), whose KDoc names this very danger. This one does not.
- Red case: `LibraryControllerTest`, a `world` whose `audio_blob` updates are refused by a trigger and whose file is gone: `play("r1", player)` with `FILE_MISSING`; assert no uncaught exception in the scope and a `STORAGE_FULL` alert.
- Fix: `saving(0) { vault.startupCheck(db) }`. The answer of `ready` stays false.
- Confidence: high for the code; the state is rare.

#### PL-IN-01 Quitting the Mac app while a part waits for its answer sends that part again at the next start, without a word at the quit
- Where: `DM/Main.kt:214-222`. The scope is cancelled and the process ends at once; `Ledger.sweepAtStartup` (`Ledger.kt:229`) then finds `SENT` and makes it `LOST`.
- Origin: phase. D-01 and D-06 accept it ("the most one loss can waste is one chunk, about US$0.31").
- Path: Cmd+Q during "Transcribing". The same twice for the same part ends in the hold for a maybe charged part.
- Fix, if wanted: say so at the quit ("A part is being transcribed…"). Nothing in the contracts asks for it.
- Confidence: high.

#### PL-IN-02 While another app holds the sound for a moment, the phone's bar shows "Play", a tap on it does nothing, and the recording goes on by itself afterwards
- Where: `AM/player/AndroidPlayer.kt:248` (`isPlaying` false counts as paused) with `:112-116`.
- Origin: older
- Path: a call comes in during playback. ExoPlayer holds the sound back and keeps `playWhenReady`. The bar reads "Play"; `play()` changes nothing; there is no Pause, so a user who does not want it to go on after the call cannot say so on this screen. The notification can.
- Fix: map `playWhenReady` with a suppression to `PLAYING`, or call `pause()` when the shown state is paused and `playWhenReady` is true.
- Confidence: medium; not tried on a device.

#### PL-IN-03 Two loads on the Mac can end with the bar on "Loading" for good, in a gap of microseconds
- Where: `DM/player/DesktopPlayer.kt:104-105`. `load` takes the next generation before it asks whether it was cancelled. `LibraryController.load` cancels the older load (`:538`) and starts the newer one on another thread.
- Origin: the order in the engine is older; the cancelling is the phase's.
- Path: load A has begun to run and has not reached `stop()`; load B is asked for, cancels A and passes `stop()` first. A then takes the later generation, ends with `CancellationException` at `withContext`, and B finds itself out of date and returns. The status stays `LOADING` and `state.first { it.status != LOADING }` (`LibraryController.kt:541`) waits for ever, until another recording is opened.
- Fix: `currentCoroutineContext().ensureActive()` as the first line of `load`, and in its `finally` the end of its own `LOADING` if the generation is still its own.
- Confidence: high that the order is possible, low that a person ever meets it: the gap is the few instructions before the lock.

### Checked and found sound
- Words cut at the edge of a pause: the first and last 150 ms of a pause stay, also for a pause that comes in pieces, at the start and at the end of a file (`SilenceRule.kt:47`, `:59-63`, `:52-56`).
- Mac, position after skips over hours: each skip sets an exact anchor, and a skip counts only when the sound has reached it (`DesktopPlayer.kt:236`, `:271-274`). Sonic is emptied inside the pause, never inside a word (`PcmDecoder.kt:93-96`).
- Mac, a seek, a change of speed or a toggle while sound is queued: the place is read before the line is emptied, and the stream starts anew from it (`DesktopPlayer.kt:262-276`). While paused they wait for the next play or seek (`:255`).
- Mac, `Long × Float` in the position: after 10 hours without an anchor the error is under 3 ms (`DesktopPlayer.kt:238`).
- Mac, hours of silence: empty chunks let the thread look for a stop between two reads (`PcmDecoder.kt:105`, `DesktopPlayer.kt:317`).
- Android, position with skips, after a seek, a toggle and a change of speed: followed through `applyMediaPositionParameters` and `applySkipping` in the byte code of 1.11.1. The two numbers of `SkipSilenceChain` are always read in the order the class expects, also after the second flush that follows a seek (`SilenceProcessor.kt:53-61`, `:120-131`). Two toggles within 750 ms can only hold the position still for under a second.
- Android, the end of a file with the switch on: the held tail comes out after the buffer before it is read (`SilenceProcessor.kt:84-96`).
- Stereo and odd sample rates: a frame is quiet only when all channels are (`SilenceRule.kt:71-74`); the lengths come from the real rate; the Mac refuses more than 2 channels with a clear state (`AudioToolboxDecoder.kt:51`), and Android passes anything but 16-bit samples by (`SilenceProcessor.kt:64-65`).
- Stored audio and uploads never pass through the rule: `TranscribeJob.kt:175-178` reads the vault file.
- A tap on a word of a recording that is not loaded: it is loaded, moved and left silent; during a load the move waits, and the last one wins (`LibraryController.kt:505-514`). A playing recording under the same title goes on. The exceptions are PL-CR-02 and PL-WR-01.
- The old recording under a new title: both engines stop it before anything that takes time (`AndroidPlayer.kt:218-224`, `DesktopPlayer.kt:105`, `:215`), and the bar of a recording that is not loaded is a fresh one (`AdaptiveShell.kt:302-304`).
- Headphones taken out on the phone: `setHandleAudioBecomingNoisy(true)` (`PlaybackService.kt:76`).
- Speed and "Skip silence" chosen before the controller is connected: kept and sent again (`AndroidPlayer.kt:192-210`, `:79`). The command is for the app's own package, asked twice (`PlaybackService.kt:88-99`, `:121-122`).
- Damaged, empty and unsupported files on the Mac: each ends in `ERROR` with a reason or in `ENDED`; broken Opus packets are filled in, asserts included (`DesktopPlayer.kt:116-123`, `:321-322`; `OpusDecoder.kt:86-118`). A native handle is closed only by the thread that reads it (`DesktopPlayer.kt:323-329`).
- Two copies at once for the phone's player: one lock for the process, and a cancelled load gives it up (`PlaybackService.kt:58-67`).
- The lane after the process was killed: a lease ends after 5 minutes, the next worker takes the job again, and the sweep runs once per process before the first job (`JobRunner.kt:154`, `AppGraph.kt:330-337`).
- The worker's 9 minutes: cancelling the wait leaves the passes running in the app's scope (`AppGraph.kt:303-309`), and an answer that has arrived is stored even when the scope is cancelled (`TranscribeJob.kt:235`).
- Two workers at once (downloads and transcripts): the later one's deadline is the later one in time, and its run holds the process as long (`AppGraph.kt:304`).
- Quitting the Mac app ends: the wait for the save is 3 s at most, `exit` is called after `cancel` without a point where it can be stopped, and a second quit changes nothing (`Main.kt:214-222`). The typed text is written beside the database before the database is asked (`TranscriptController.kt:291-301`).
- Closing the window, pausing the phone app and swiping it away store the open line the same way (`Main.kt:228-232`, `MainActivity.kt:157-161`).
- A failed save in that pause cannot crash the phone app: reading the kept texts is guarded, and a refused save is an answer, not an exception (`TranscriptController.kt:293-299`, `:269-285`). The refusals inside `TranscriptEdits` were not followed further.
- `FollowState`: no endless turn when the list is taken away (`FollowState.kt:148-151`), and an editor, a menu or a finger holds it (`:127-128`).

Not established: how the Mac's sound line behaves when its output device disappears in the middle of a recording (`DesktopPlayer.kt:295-298` waits for the queue to empty and has no limit); whether any real Plaud file has gaps in its Ogg times, which would part the played place from the sought one (`OpusDecoder.kt:92-95`). Both are older than this phase.

---

## Part 6: Proof runner and session script

#### RU-WR-01 The score of the two real windows can be taken from the wrong five minutes, with a green step and a wrong verdict on the default language
- Where: `tools/proof/session.sh:34`, `:37`, `:39`, `:62`, `:169` ("first" and "second" are the recordings in the order the owner works on them); `tools/proof/score_windows.py:5`, `:44-52`, `:78` (the first minute belongs to the recording with the newest `recordedAtMs`). `grep -n "newest\|order" tools/proof/session.sh` finds no word about this.
- Origin: phase
- Path:
  1. The owner takes the Hinglish recording first. It is older than the second one. Its window starts at minute 1, with Mixed on screen. The second recording is newer, its window starts at minute 20, with Hindi on screen.
  2. The step is called as its own text says: `score 1 20`. The scorer reads minute 1 in the second recording and minute 20 in the first.
  3. If no correction lies in those wrong windows, it says `WINDOW_NOT_CORRECTED`, and nothing is lost. But the same step asks for "Find and replace", and "Replace all" changes the word in the whole recording (03-UI-SPEC.md:333). One such change inside each wrong window is enough.
  4. The reference is then nearly the machine's own text. The setting on screen has almost no errors against itself and wins its window, so each setting wins one and the answer is always `c3_beats_default: no`.
  Reproduced with the helpers of test_score_windows.py, 8 wrong words of 20 for Mixed and 1 for Hindi: `(1, 20)` gives exit 0, 22.5 and 22.5, `c3_windows_won: 1`, `c3_beats_default: no`. `(20, 1)`, the right order, gives 40.0 and 5.0, `c3_windows_won: 2`, `c3_beats_default: yes`.
  After the next Mac step (a new run in English) the score cannot be taken again: `REFERENCE_MOVED`.
- Why nothing stops it: `before_score` (`session.sh:168-174`) checks only that both are numbers. `reference()` (`score_windows.py:55-71`) asks for one edit in force that touches the window, not for a corrected window. The gate of 03-24 works the verdict out again from the same wrong numbers. The only sign is `w1_reference_run: C3`, and nothing compares it with "Mixed for the first".
- Red case: test_score_windows.py, new case `minutes_follow_the_setting`: two recordings, the older one shown in C2, each with one extra edit in the other one's window. Assert that (minute of the one shown in C2, minute of the one shown in C3) scores both corrected windows whatever their dates are.
- Fix: bind the minutes to what the owner can see. In `measure`, sort the two by the setting on screen, C2 first, and refuse when both show the same one. `session.sh:37` already asks for Mixed on the first and Hindi on the second. The docstring and `finds_both_runs` change with it. As a second guard, print how many words of the window were changed.
- Confidence: high for the mechanism. Not established: whether the owner's first recording is the older one, and whether a replaced word falls into both wrong windows.

#### RU-WR-02 After an install that went through but was not reported, the whole session on the phone is stuck, and the good copy of version 1 no longer counts
- Where: `tools/proof/session.sh:285-292` (`before_backup_fold`, `do_backup_fold`), `:305-317` (`do_fold_install`)
- Origin: phase
- Path:
  1. `backup-fold` is whole. `fold-install` runs `adb install`; the phone takes the app, and the cable drops or the step is killed before `Success` is read. `fold.installed` is written only after that (`:316`), so it is missing.
  2. The new app opens the library once: its 30-minute job (`WakeWorker`), or the owner. The library is version 2 now.
  3. `fold-install` again: "the library on the phone has changed since the copy: run backup-fold again".
  4. `backup-fold` does as told. Its first act is `rm -f fold.ok` (`:291`). Then it finds version 2: "this copy does not count".
  5. From here `fold-install`, `fold-perf-file`, `fold-suites` and `fold-facts` all stop with "there is no whole copy of this device". No step leads out.
  Reproduced on the bench: fold-install rc 1, backup-fold rc 1 with `backup_version: 2`, fold-install rc 1, `fold.ok` gone.
- Why nothing stops it: the Mac's `before_backup_mac` (`:123`) asks the version of the library before it drops a good copy. The phone's twin asks only for the marker file. No data is lost: the folder with the version 1 files stays, and its note can be written again by hand.
- Red case: test_session.py, new case `install_that_was_not_reported`: `backup-fold` ok, a fake adb that answers "failed", the phone's library replaced by one of version 2, `backup-fold` again. Assert that it refuses, that `fold.ok` is still there, and that `fold-install` passes.
- Fix: write the marker `fold.installing` before the first `adb install`, and treat it like `fold.installed` in `before_backup_fold`. In `do_fold_install`, when that marker is there and the library is not the copy, pull the library and go on only if its version is 2. Keep: an unchanged library must still be compared byte for byte before the first install.
- Confidence: high for the dead end. Low that the install goes unreported in the one session.

#### RU-WR-03 `mac-facts` is green when 39 of 40 corrections are gone after a new run
- Where: `tools/proof/session.sh:229-230` (`need edits_kept -ge 1`, `need names_kept -ge 1`); the same rule in the gate of 03-24-PLAN.md, Task 2 (`^PROOF edits_kept: [1-9]`)
- Origin: phase
- Path: the owner makes 40 corrections and asks for a new run. The new run shows one of them. The step prints `PROOF edits_kept: 1 of=40` and ends with 0. Reproduced on the bench: rc 0, no `NOT YET` line. The plan's own truth is "a new run made after the corrections keeps every edit" (criterion 5), and D-12 says the user's text always wins.
- Why nothing stops it: `need()` (`:208-212`) reads only the first number of the line; `of=` is never compared. The only other guard is the owner's word `edits_after_new_run: kept`, on 40 places by eye. The number does stay in the evidence, so a careful reader can see it.
- Red case: test_session.py, `facts_compare_each_recording`: add to the library of `now()` a second edit whose words are not in `run3`. Assert that `mac-facts` fails and names `edits_kept`.
- Fix: fail when the two numbers differ. The measure is not exact (a word joined over two lines, or an edit that a later one covers in part), so the message should say "look at these places", with the count, and the step must still print all facts. Give the gate the same comparison.
- Confidence: high. Not established: how often the SQL misses an edit that is really kept; that decides whether the bar is "all" or "all but those the owner has looked at".

#### RU-WR-04 A step that is stopped from outside gives its lock back while its work goes on
- Where: `tools/proof/session.sh:476-481`
- Origin: phase
- Path: `mac-build`, `fold-install` and `fold-suites` take minutes. Whoever runs the step ends it with SIGTERM to that one process, for example by a time limit. The EXIT trap takes the lock away, but `tools/evidence.sh` and the `--do` part are other processes and go on. Reproduced with a build of 4 s: the step ended with -15 after 2 s, the lock was gone, and the build finished by itself afterwards. A second `fold-suites` or `fold-perf-file` can now start beside the first. Both write `suite.txt`, `suites.at` and the cache files of the phone, each stops the other's app, and the evidence gets two blocks in an unknown order.
- Why nothing stops it: the lock is bound to the outer shell only. The library is safe all the same: each `do_` part checks the copy again, and `do_fold_install` compares the phone's files just before it installs (`:304-307`). That is why this is no critical.
- Red case: test_session.py, new case `a_stopped_step_keeps_the_lock`: a `scripts/gw` that sleeps, SIGTERM to the step, then a second step. Assert "another step is running" until the first work has ended.
- Fix: on TERM, INT and HUP, end the child and wait for it before the lock goes (start line 481 in the background, `wait`, and a trap that passes the signal on). Or let the `--do` part own the lock, since it is the part that does the work.
- Confidence: high for a signal to the one process. Not established: whether the tool that will run the steps signals the whole tree, in which case this does not happen.

#### RU-WR-05 `run.sh <run> status` can change the code of a run that is still going
- Where: `tools/proof/run.sh:22-25`; `desktopApp/build.gradle.kts:130-147` (`proofRunnerInstall`, a `Sync` into the folder the running java reads its jars from)
- Origin: phase
- Path: a long run goes on under `detach.py`. Somebody commits other code in the same checkout, which is usual here, and asks `tools/proof/run.sh <run> status`. That mode is made for a run that has not ended: it prints `finished: not_yet` (`ProofRunner.kt:667`). `run.sh` first installs the runner for that run name again, so `proof-runner-classes.jar` is replaced under the living process. Classes that are loaded later come from the new jar or fail. If the run dies while a part is under way, that paid answer is lost (about US$0.31). If it is killed and started again with `MARKORA_PROOF_INSTALLED=1`, it goes on with other code. C-13 promises "a run always ends on the code it began with".
- Why nothing stops it: `detach.py` holds `run.lock`, but `run.sh` never looks at it. Only an unchanged build is harmless, because then Gradle has nothing to copy. `transcribe` or `long` typed by hand with the name of a running run has the same gap; there the database refuses a second send.
- Red case: a shell test beside test_detach.py: hold `run.lock` of a run, put a fake `scripts/gw` beside run.sh, call `run.sh <run> status`. Assert that `gw` was not called.
- Fix: in `run.sh`, mode `status` uses what is installed for the run when it is there; every other mode refuses when `run.lock` is held. It must not stop the restart by `detach.py`, which holds the lock itself and sets `MARKORA_PROOF_INSTALLED=1`.
- Confidence: medium. Not established: whether this Gradle writes the jar in place or swaps the file, because I may not run Gradle.

#### RU-WR-06 After the last step the phone fetches no new recording until somebody opens the app
- Where: `tools/proof/session.sh:59-60` (the last line of the plan), `:260`, `:266`, `:438` (`close_fold` in `fold-facts`)
- Origin: phase
- Path: `fold-facts` ends the session with `am force-stop`. Android then cancels the app's jobs and starts none of them until the app is opened. The 30-minute wake (`WakeWorker`) therefore does not run, and a recording made that afternoon stays in Plaud's cloud while the owner believes the phone fetches it.
- Why nothing stops it: `MainApplication.onCreate` schedules the wake again, but only once the process runs. No OPERATOR line comes after `fold-facts`.
- Red case: test_session.py, `dry_run_shows_every_step`: assert that an OPERATOR Fold line after `fold-facts` says to open the app.
- Fix: one line after `fold-facts` in `PLAN`, "OPERATOR Fold: Open the app once.", and the same words printed by the step when it ends. The step shows only the lines above it, so the plan line alone would not be seen.
- Confidence: high for Android's rule, not measured on this phone. It heals at the next opening, and nothing is lost.

#### RU-IN-01 A second, repaired version goes over the library of version 2 without any copy
- Where: `tools/proof/session.sh:116` (version 2 passes `mac_unchanged` at once), `:123`, `:287`, `:305`; the text of `:29` and `:46` says "only while the library is still the same as the copy"
- Origin: phase
- Path: the plan says that a defect found in the session is fixed afterwards in the source. `mac-build` and `fold-install` then run again over libraries that hold paid answers and an hour of corrections. Both backup steps refuse ("not the old one any more", "on the phone already"), and no step copies version 2. Seen on the bench: both installs rc 0, one old copy on each device.
- Why it is no more than INFO: C-14 asks only for the copy of version 1, both apps are replaced in place, and there is no further schema step. It matters only if the repaired build itself does harm.
- Red case: none fails by the contract. The new case would be: version 2 on the phone, `backup-fold`, a second folder with a copy of version 2, and `fold.ok` unchanged.
- Fix: let the backup steps also take a copy of version 2 into a new folder, noted beside the first one and never in its place, and let a second install ask for it.
- Confidence: high

#### RU-IN-02 CI is green without having compiled the suites that run on the phone
- Where: `.github/workflows/ci.yml:80` (`./gradlew check :androidApp:assembleDebug`). `grep -rn "AndroidTest" .github` finds nothing.
- Origin: older for the workflow. The phase added two of the four suites it matters for.
- Path: a later change to `TranscriptFile` breaks TranscriptPerfTest.kt. CI stays green. In the session `fold-install` stops with "Gradle failed", with the owner waiting. Nothing has been installed by then, because both files are built first (`session.sh:303`).
- Red case: a wrong type in TranscriptPerfTest.kt; today no CI job turns red.
- Fix: add `:androidApp:assembleDebugAndroidTest` to the command in ci.yml. Before the session, run it once on the head that will be built.
- Confidence: medium. The build folder of this checkout shows lint for the device tests three days before their first compile, so `check` does not seem to compile them. I did not run Gradle.

#### RU-IN-03 The script for the Mac is tested by CI on Linux only
- Where: `.github/workflows/ci.yml:89-93` (the loop over `tools/proof/test_*.py` is in the job `build`, ubuntu). The job `desktop-macos` runs none of them.
- Origin: phase
- Path: a change that works with GNU tools and bash 5, but not with bash 3.2, Apple's sqlite3, `od`, `head` or `shasum`, is green in CI and fails in front of the owner. Today there is no such fault: all 23 cases pass on this Mac.
- Red case: none fails today.
- Fix: one line in `desktop-macos` that runs test_session.py.
- Confidence: high

#### RU-IN-04 The script does not check that the commit it builds is the one CI passed
- Where: `tools/proof/session.sh:101-103`, `:142`, `:302`
- Origin: phase
- Path: C-14 allows a build against a real library only "after CI is green on the final head". `clean_tree` asks only that nothing is uncommitted. A local commit that was never pushed is built and installed, and the evidence shows its short SHA. The precondition of the plan is the only guard.
- Red case: a commit that is on no remote branch, then `mac-build`; it passes.
- Fix: refuse when `git branch -r --contains HEAD` is empty. CI's own answer needs the network, so the SHA stays for the gate to compare.
- Confidence: high

### Checked and found sound
- **Nothing writes to the real library.** Every read of it is `-readonly`, or `immutable=1` when there is no side file (`session.sh:67-68`). Before and after are byte for byte equal in the tests. I added the case of a Mac library closed well (one file, WAL head, no side files): `backup-mac` and `mac-build` pass and leave no new file.
- **Going on after a copy that is not whole.** Mac: same content by `.sha3sum`, `integrity_check`, version 1, Safe recordings, and the app still closed (`:125-137`). Phone: SHA-256 on both sides before and after, a `-wal` with a strange head refused, the set kept as it came and only a second copy opened (`:264-283`). `mac.ok` and `fold.ok` go away first and come back last, by `mv`. A missing or cut copy makes `good()` fail (`:94-98`); `shasum -c` with no line ends with 1 on this Mac.
- **Full disk of the Mac.** A cut file differs in its hash, and a failed `.backup` ends non-zero (`:129`, `:270-274`, `:281-282`). Reasoned from the code, not run on a full disk.
- **The missing `set -e`.** Each act that matters has its own `|| stop`. No `stop` stands inside `$(...)`, where it would end only the subshell. `pipefail` is on.
- **The app still open.** The Mac asks for the process name and for any holder of the library, its side file and the lock file. `lsof` names the holder also when the other files do not exist (tried here). The phone: `am force-stop`, then `pidof`; an adb that fails gives an empty answer, which is not "none", so the step stops (`:259-260`).
- **No phone, two phones, one phone twice, an emulator, another phone than that of the copy.** Refused before anything is touched (`:235-256`). Every later call names the serial.
- **A locked or sleeping phone.** Checked before the suites (`:407-409`), and again by the suites that need the screen (`assertScreenOnAndUnlocked`).
- **Removing data.** No uninstall, no clear, only `install -r -t`. A signature conflict stops with the order to leave the app there (`:313`). Writes on the phone go only to fixed names in `cache/`.
- **Green without having checked, in the suites.** A case counts only with its own status 0. Skipped, missing, zero, crashed and cut runs are red, and the number is compared with the `@Test` lines of the source (`:384-397`). `perf-result.txt` must be younger than the step, by the phone's own clock (`:424-427`).
- **junit_cases.py.** An empty list, an absent file, a skipped case, and a case that was red once in two runs are all red (`:20-43`).
- **Private text in evidence.** The steps print counts and fixed words. sqlite3, adb, Gradle and the output of the suites go to `session.log`, in a folder made with `umask 077` (`:67`, `:105`, `:388`, `:475`). The scorer and `rejoin.py` print only the class of an error (`score_windows.py:126-128`). The phone's serial is kept only as a hash. evidence.sh rewrites the home path and refuses secret shapes.
- **The key in the runner.** Read only from a hidden terminal line, kept in a Keychain service of its own, never in an argument. An uncaught error prints its class name only (`ProofRunner.kt:63-77`). Only `stt.` log lines pass, and those I found carry counts and words. Of Deepgram's error bodies only fixed words and a code of fixed shape get out (`UsageLookup.kt:29-40`).
- **Spending past the stop.** Check and line happen under one file lock and are forced to the disk before the request (`SpendLedger.kt:36-56`). A cut or strange line allows nothing. The price is the dearer one. `TranscribeJob.kt:211` asks the gate before it opens a request, and the only other way to send is mode `billing`, which reserves first (`BillingProbe.kt:162`).
- **The same part again after a crash.** The runner has no resend of its own. A run that waits for a lost answer is left after 90 s (`ProofRunner.kt:276-297`). The forced kill writes its mark first and happens once (`ProofReport.kt:159-170`). `detach.py` restarts once, and only after a SIGKILL.
- **The runner and the real library.** `platformFor` is the only place that builds a platform. It refuses an empty name, a path and a link (`ProofRunner.kt:168-173`). `real-short` reads the real library with `mode=ro` and copies the file out.
- **The debug screen and the real library.** It opens `cache/vault.db` only, and `TranscriptFile` refuses a folder that has a vault's files beside it, also through a link. Activity and manifest entry lie in `src/debug`, not exported, so a release build has neither. `TranscriptFile` itself is in `shared` and ships; only the debug screen and tests use it.
- **The phone suites and the real library.** PlaybackServiceTest starts `MainActivity`, so the new version opens the real library in `fold-suites`, before the owner does. That is after the proven copy and the install, so C-14 holds. None of the four suites itself writes to the library; they play files from `cache/`, and the wake test only schedules the real wake again.
- **privacy-files.sh.** It takes classes and patterns out of privacy-scan.sh on each run. No pattern, no file and no merge base end with 2, and the staged copy is read too. It knows home paths, e-mail addresses, phone numbers and tokens, not titles or ids, as C-15 says.
- **quit-facts.** It counts only runs whose job is RUNNING, and a cancelled pass does leave the row so (`JobRunner.kt:143-144`). Not established: what the row says if the connection fails first, in the moment of the quit. The step would then say "too late", and the plan has the second recording for that.
