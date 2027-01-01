# Roadmap: Markora

## Overview

Markora goes from "nothing proven" to the operator's daily Plaud companion on Mac and Android. Phase 1 settles the three riskiest unknowns on evidence: how audio leaves the Plaud, which speech-to-text provider handles the operator's Hinglish, and whether one codebase builds both apps. Phases 2 to 5 build the core value loop: import, transcribe, summarize, back up. Phase 5 is the MVP boundary. The operator then uses the app daily for two weeks before the beyond-Plaud work starts: search and cited Ask, memory and idea discussion, then platform hardening and two-device sync.

## Milestones

- 🚧 **v1.0 Personal Tool** - Phases 1-8 (in progress)
- **Public launch** - separate later milestone, not planned yet (see Later)

## Working Rules

- **WIP cap (operator rule):** at most 2 phases open at once (planned, executing or unverified). No `/gsd-discuss-phase` or `/gsd-plan-phase` for a new phase until an open phase is merged and green in CI. Phases 1 and 2 may be open together; Phase 3 waits until Phase 1 is merged and green.
- **MVP boundary:** end of Phase 5. Phase 6 opens only after the operator has used the app daily for 2 weeks (Phase 5, criterion 5).
- **No delete path:** v1 never deletes audio from the device, Plaud cloud or the local vault. An automated check enforces this from Phase 2 on.

## Phases

**Phase Numbering:**

- Integer phases (1, 2, 3): Planned milestone work
- Decimal phases (2.1, 2.2): Urgent insertions (marked with INSERTED)

Decimal phases appear between their surrounding integers in numeric order.

- [x] **Phase 1: Proof Gates and Scaffold** - Prove the ingest route, pick the STT provider on measured Hinglish accuracy, build both app targets (completed 2026-12-05)
- [ ] **Phase 2: Vault and Import** - Plaud recordings and imported files land in a checksum-verified vault and play on Mac and Android
- [ ] **Phase 3: Transcription** - Automatic, crash-safe transcripts with speakers, word timestamps, editing and a synced player
- [ ] **Phase 4: Summaries, Mind Maps and Cost Control** - Cited summaries, action items and mind maps inside an enforced Claude budget
- [ ] **Phase 5: Drive Backup, Restore and Export** - Verified Drive backup, a proven restore, open-format export (MVP boundary)
- [ ] **Phase 6: Search and Ask** - Find any moment and ask across one recording or the library, with playable citations
- [ ] **Phase 7: Memory, Ideas and Recipes** - Confirmed personal memory, commitments, idea discussion, interactive mind maps, recipes
- [ ] **Phase 8: Platform Hardening and Two-Device Sync** - Native-feeling apps that hold up in real conditions and share one library

## Phase Details

### Phase 1: Proof Gates and Scaffold

**Goal**: The riskiest assumptions are settled by command-backed evidence before product code is built: how audio gets off the Plaud, which STT provider handles the operator's English, Hindi and Hinglish, and whether one codebase builds both apps.
**Mode:** mvp
**Depends on**: Nothing (first phase)
**Requirements**: STT-03, LEGAL-01
**Success Criteria** (what must be TRUE):

  1. The ingest route is decided on evidence. Either a third-party OAuth client lists the operator's Plaud recordings and downloads one original audio file through the official Plaud developer API, or that route is shown blocked (error captured) and the v4 web-API fallback does the same without signing the phone's Plaud app out. The chosen route, account region and sign-in type are recorded. The device's firmware version (and BLE protocol, if readable) is noted; firmware updates are not blocked.
  2. A Deepgram settings test on a golden set of public recordings with gold transcripts (English, Hindi, Hinglish, 2+ speakers; the operator has no recordings yet, so the verdict is marked `basis=public-set` and re-scored on real Plaud recordings in Phase 3), plus a per-language coverage pass over every Deepgram language with a free gold source, scores word error rate, speaker accuracy, script consistency and cost for Nova-3 `language=multi`, `language=hi` and `detect_language`. It names the default language mode and the output-script policy, measures the token count of a 1-hour Hinglish transcript, and the scoring is a re-runnable command.
  3. A clean checkout builds both app targets from one shared Gradle project (Android on a real device, macOS desktop app), and the first launch on each shows the recording-consent notice.
  4. Each platform spike reports go or no-go with evidence: the Anthropic Java SDK streams, returns structured output and hits the prompt cache on a real Android device; FTS5 trigram search finds Devanagari and Latin text on both targets; macOS plays Plaud Opus audio with seek and 1.5x speed (or the Concentus fallback is chosen); an exported MP3 imports through the Android share sheet and Mac drag-and-drop.
  5. `THIRD_PARTY.md` records the origin and licence of every reused piece of code, and an automated check fails the build if AGPL code appears.

**Plans**: 16/16 plans executed

Plans:
**Wave 1**

- [x] 01-01-PLAN.md — Repo hygiene (pre-commit, .gitignore), evidence wrapper, frozen-ID decision (W1)

**Wave 2** *(blocked on Wave 1 completion)*

- [x] 01-02-PLAN.md — Plaud probe, official MCP route, tested against a fake server (W2)
- [x] 01-03-PLAN.md — STT harness eval.py (transcribe/score/tokens, coverage pass) with verified, hash-pinned packages; stdlib fetch_public.py for the public golden set (W2)
- [x] 01-04-PLAN.md — Walking skeleton: toolchain, Gradle, shared consent screen, desktop app, APP_NAME (W2)
- [x] 01-05-PLAN.md — Operator preflight script and the one-message operator inputs: keys, Plaud, Fold (W2)

**Wave 3** *(blocked on Wave 2 completion)*

- [x] 01-06-PLAN.md — Android app: consent, share import, Anthropic SDK spike build (W3)
- [x] 01-09-PLAN.md — Gate 1 run: signed-in probe by the operator, redacted G1 evidence (W3)
- [x] 01-10-PLAN.md — Gate 2 run: public golden-set fetch and refs freeze, candidate matrix, coverage pass, tokens, SC-2 score (W3)

**Wave 4** *(blocked on Wave 3 completion)*

- [x] 01-07-PLAN.md — FTS5 trigram spike on JVM, device test packaged (W3)
- [x] 01-12-PLAN.md — v4 fallback route, only if the official route is blocked (W4)

**Wave 5** *(blocked on Wave 4 completion)*

- [x] 01-08-PLAN.md — Desktop Opus player (Concentus + Sonic) and drag-drop import (W3)

**Wave 6** *(blocked on Wave 5 completion)*

- [x] 01-11-PLAN.md — Licence gate: Licensee, copyleft header scan, THIRD_PARTY.md, G5 red proofs (W4)

**Wave 7** *(blocked on Wave 6 completion)*

- [x] 01-13-PLAN.md — Clean-clone build, first launch on Mac and Fold8, SDK and FTS device spikes (W5)
- [x] 01-14-PLAN.md — CI workflow, private repo and PR after operator approval (W5)

**Wave 8** *(blocked on Wave 7 completion)*

- [x] 01-15-PLAN.md — Real-file player check and import GO on both platforms (W6)

**Wave 9** *(blocked on Wave 8 completion)*

- [x] 01-16-PLAN.md — Evidence roll-up, validation map, merge on green CI (W7)

### Phase 2: Vault and Import

**Goal**: Every Plaud recording and every manually imported audio file lands in a checksum-verified local vault on both Mac and Android, plays back, and can never be deleted or silently missed.
**Mode:** mvp
**Depends on**: Phase 1 (ingest route and toolchain; vault, manual import and library work can start while Phase 1 gate 1 is still open)
**Requirements**: SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01, UI-02
**Success Criteria** (what must be TRUE):

  1. After connecting the Plaud account once, new recordings appear in the library on Mac and Android with no manual file handling, and the app's recording count matches the Plaud app. A sync that returns zero recordings for an account that has recordings raises a visible alert instead of reporting success.
  2. User can import an m4a, mp3, wav, ogg or opus file through the Android share sheet, Mac drag-and-drop or the Google Drive inbox folder, and the recording plays back.
  3. A recording shows as "safe" only after its local SHA-256 checksum is verified. An interrupted download is never marked safe, and an automated check proves the codebase has no path that deletes audio from the device or Plaud cloud.
  4. User can browse the library by folder and in a timeline/calendar view, and sort and filter it.
  5. User can enter a key for each provider and test it with one tap. Keys and Plaud tokens live only in Android Keystore or macOS Keychain, never in the database or a backup.

**Plans**: 24/24 plans executed

Plans:
**Wave 1**

- [x] 02-01-PLAN.md — Tracer spine on fakes: list → job → download → verified vault → safe; schema v1 export and freeze gate (W1)
- [x] 02-02-PLAN.md — Shared visual language: AppTheme, glyphs, quiet buttons, state language (W1)
- [x] 02-21-PLAN.md — Plaud remap 1/4 (gap closure): retire the folder mirror (folders local-only, D-23 amendment) and the WINDOWS #35 probe (W1)

**Wave 2** *(blocked on Wave 1 completion)*

- [x] 02-03-PLAN.md — Plaud connect once per install: DCR + PKCE, one stored grant, rotation-safe refresh (W2)
- [x] 02-04-PLAN.md — Four-layer no-delete gate and download durability (resume, expiry, disk full, verify) (W2)
- [x] 02-05-PLAN.md — Mac playback behind the frozen Player interface and the shared player bar (W2)
- [x] 02-06-PLAN.md — The one importer: magic-byte sniff, test-decode refusal, copy into vault, dedupe (W2)
- [x] 02-07-PLAN.md — Provider keys: secure storage, last-4, zero-spend key test, Settings column (W2)
- [x] 02-22-PLAN.md — Plaud remap 2/4 (gap closure): download through get_file presigned_url; unit-agnostic duration verify; container and duration-unit facts (W2)

**Wave 3** *(blocked on Wave 2 completion)*

- [x] 02-08-PLAN.md — App assembly: AppGraph (+ engine-less create), controllers over one Room Flow, adaptive list-detail shell, host compile proof (W3)
- [x] 02-09-PLAN.md — Android playback: Media3 in a MediaSessionService, Android test-decode (W3)
- [x] 02-23-PLAN.md — Plaud remap 3/4 (gap closure): list_files paging (echoed page size, cap, dedupe), live required fields and time formats, value-free page-1 facts (W3)

**Wave 4** *(blocked on Wave 3 completion)*

- [x] 02-20-PLAN.md — Account and privacy layer: Plaud connect/disconnect, auth loss never silent, PLAY fact, App(content), full-graph privacy sweep, evidence helpers (W4)
- [x] 02-24-PLAN.md — Plaud remap 4/4 (gap closure): final five-tool read-only enum, old names purged, full JVM suites green, WINDOWS #39 fixed; 02-11/02-12/02-16/02-18 depend on it (W4)

**Wave 5** *(blocked on Wave 4 completion)*

- [x] 02-10-PLAN.md — Trustworthy sync: complete-list guards, lasting alerts, two-miss rule, MCP drift, folder mirror (W5)
- [x] 02-11-PLAN.md — Mac host: Keychain, loopback sign-in, tray and timer, drag-drop/Cmd+O; real-account run (W5)
- [x] 02-12-PLAN.md — Android host: Keystore, Custom Tabs, backup exclusion, wake worker; real-account run on the Fold (W5)

**Wave 6** *(blocked on Wave 5 completion)*

- [x] 02-13-PLAN.md — Library browsing: timeline, calendar, sort/filter, folders, rename/move (W6)
- [x] 02-14-PLAN.md — Android import entry on the shared importer: share sheet, SAF, legacy path removed (W6)
- [x] 02-16-PLAN.md — Retire the Python probe; SC-1 same-session totals on both devices, gap explained (W6)

**Wave 7** *(blocked on Wave 6 completion)*

- [x] 02-15-PLAN.md — Drive seam, Mac Drive sign-in with Picker, GET-only client, D-18 visibility spike (W7)

**Wave 8** *(blocked on Wave 7 completion)*

- [x] 02-17-PLAN.md — Drive inbox build to the spike's DRIVE-BUILD result; Android Drive authorization (W8)

**Wave 9** *(blocked on Wave 8 completion)*

- [x] 02-18-PLAN.md — Evidence roll-up: render backstops, device SC-2..SC-5 parsed from tool output, red-proof draft PR, phase PR green on HEAD (W9)

**Wave 10** *(blocked on Wave 9 completion)*

- [x] 02-19-PLAN.md — Schema v1 freeze decision (operator only), merge on green, freeze proof (W10)

**UI hint**: yes

### Phase 3: Transcription

**Goal**: Every recording becomes an editable transcript with speaker labels and word timestamps, produced automatically by the chosen provider, surviving crashes without sending or paying for a finished part again (only the one part whose answer was lost in the crash may be charged once more).
**Mode:** mvp
**Depends on**: Phase 2 (vault, data model, segment schema); uses the Deepgram settings chosen in Phase 1
**Requirements**: STT-01, STT-02, STT-04, STT-06, STT-07, STT-11, STT-12, UI-01, UI-03
**Success Criteria** (what must be TRUE):

  1. A new recording is transcribed automatically by Deepgram, with speaker labels and word-level timestamps. The golden-set recordings transcribed in the app match the Phase 1 word error rate for the chosen Deepgram setting, and the Phase 1 decision is re-scored on at least 2 of the operator's real Plaud recordings (D-07 validity limit); if the default language mode changes, the new verdict is recorded.
  2. Each recording shows its processing state (queued, transcribing, failed with a working retry). Killing the app mid-transcription and relaunching carries on from the saved ledger: finished parts are never sent or charged again. Only the one part whose answer was lost is sent again, automatically and a bounded number of times, and it may be charged once more (about US$0.31).
  3. A real 30-hour recording transcribes completely in ~1-hour chunks: no chunk hits Deepgram's 10-minute timeout, timestamps run continuously to the end of the audio, the same speaker keeps the same label in hour 1 and hour 30, and the 30-hour transcript scrolls and seeks smoothly on both apps.
  4. On Mac and Android, the player highlights the current transcript line, tapping a word seeks to it, and speed control and skip-silence work.
  5. User can rename a speaker (the name updates everywhere in that recording), edit transcript text and use find-and-replace. Re-transcribing with another provider keeps the speaker names and manual edits.

**Plans**: 38/44 plans executed

**Wave 1**

- [x] 03-01-PLAN.md — First third of the tracer: schema v2, second job lane, one run in as a job and out as lines; draft PR (W1)

**Wave 2** *(blocked on Wave 1 completion)*

- [x] 03-04-PLAN.md — Skip silence: one shared rule, on the Mac player (W2)
- [x] 03-26-PLAN.md — Tracer: rebuilt Ogg, payload key, line rule, as pure functions (W2)
- [x] 03-27-PLAN.md — Tracer: guarded upload that can never turn into two (W2)
- [x] 03-41-PLAN.md — Every paid request names its recording, and one way into the ledger (W2)

**Wave 3** *(blocked on Wave 2 completion)*

- [x] 03-02-PLAN.md — The database refuses deletes, changes to paid rows and the repeated sends it can see; migration 1 to 2 (W3)
- [x] 03-28-PLAN.md — Tracer closed: vault file to stored lines on the real HTTP engine, in the running app graph (W3)

**Wave 4** *(blocked on Wave 3 completion)*

- [x] 03-03-PLAN.md — Transcript in the detail, tap a word to go there (W4)

**Wave 5** *(blocked on Wave 4 completion)*

- [x] 03-05-PLAN.md — Proof runner with its spend ledger; operator enters its key; S-5, the first real request (W5)

**Wave 6** *(blocked on Wave 5 completion)*

- [x] 03-06-PLAN.md — Money safety: lost answers, one re-send, kill tests (W6)

**Wave 7** *(blocked on Wave 6 completion)*

- [x] 03-39-PLAN.md — Money safety: one total table of outcomes, bounded repeats, and the check of a credit hold when the app opens (W7)

**Wave 8** *(blocked on Wave 7 completion)*

- [x] 03-07-PLAN.md — Second lane beside sync and downloads; asking, retrying, trying again (W8)

**Wave 9** *(blocked on Wave 8 completion)*

- [x] 03-08-PLAN.md — Spikes S-2 (what a broken request costs) and S-4 (how long an hour takes) (W9)
- [x] 03-09-PLAN.md — Transcript state beside Safe, derived in the list query (W9)

**Wave 10** *(blocked on Wave 9 completion)*

- [x] 03-10-PLAN.md — Android: skip silence, remembered player choices, background gate (W10)
- [x] 03-11-PLAN.md — Cutting long recordings, the time map, a shorter part after a timeout (W10)
- [x] 03-29-PLAN.md — Transcript state badge: seven shapes, seven words (W10)

**Wave 11** *(blocked on Wave 10 completion)*

- [x] 03-13-PLAN.md — Joining parts without losing or doubling a word, matching speakers; 30 hours against a fake (W11)
- [x] 03-30-PLAN.md — Filter by transcript state; one shared quiet chip (W11)

**Wave 12** *(blocked on Wave 11 completion)*

- [x] 03-12-PLAN.md — Reading surface: line anatomy, current line, 30 hours of lines (W12)
- [x] 03-15-PLAN.md — Spike S-3: voice samples, kept or removed by numbers (W12)

**Wave 13** *(blocked on Wave 12 completion)*

- [x] 03-31-PLAN.md — Following the voice, and one way back (W13)

**Wave 14** *(blocked on Wave 13 completion)*

- [x] 03-14-PLAN.md — Language list, price, "Transcribe again" (W14)

**Wave 15** *(blocked on Wave 14 completion)*

- [x] 03-33-PLAN.md — Skip-silence chip in the player bar (W15)

**Wave 16** *(blocked on Wave 15 completion)*

- [x] 03-32-PLAN.md — Transcript card: every state explains itself, repair with the price in view (W16)

**Wave 17** *(blocked on Wave 16 completion)*

- [x] 03-16-PLAN.md — Automatic for new recordings; Settings row (W17)
- [x] 03-17-PLAN.md — Edits, find, names and undo as data (W17)
- [x] 03-19-PLAN.md — Keyboard belongs to the focused text field; CI proves the cases ran (W17)

**Wave 18** *(blocked on Wave 17 completion)*

- [x] 03-34-PLAN.md — One question for older recordings, one banner per cause (W18)
- [x] 03-35-PLAN.md — A new run keeps every edit and name (W18)

**Wave 19** *(blocked on Wave 18 completion)*

- [x] 03-18-PLAN.md — Files too long to send; MP3 cutting only if the library needs it (P-4) (W19)
- [x] 03-36-PLAN.md — Line menu and editor; leaving a line or the recording saves (W19)

**Wave 20** *(blocked on Wave 19 completion)*

- [x] 03-20-PLAN.md — Pass list as code, golden clips through the app, start of the 30-hour run (W20)
- [x] 03-37-PLAN.md — Speaker names on screen, Undo (W20)
- [x] 03-40-PLAN.md — Nothing typed is lost when the Mac app quits or the Fold app is left (W20)

**Wave 21** *(blocked on Wave 20 completion)*

- [x] 03-21-PLAN.md — Find and replace, Mac shortcuts (W21)
- [ ] 03-22-PLAN.md — Verdicts on the 30-hour run and the golden clips; scorer for real windows (W21)

**Wave 22** *(blocked on Wave 21 completion)*

- [x] 03-23-PLAN.md — Rendered measurements M-01 to M-13, privacy sweep (W22)
- [x] 03-38-PLAN.md — Speed over 30 hours on the Mac; files and debug-only suite for the Fold (W22)

**Wave 23** *(blocked on Wave 22 completion; gap plans of 2027-01-01)*

- [ ] 03-42-PLAN.md — Words that only one of two overlapping parts heard are shown; every stored run joined again in numbers (W23)
- [ ] 03-43-PLAN.md — Review fixes: files that can never be sent, the watched folder in the help text and the "No key" banner, what "Transcribe again" promises (W23)

**Wave 24** *(blocked on Wave 23 completion)*

- [ ] 03-44-PLAN.md — Review fixes: a stopped write changes no setting, a correction that could not be saved outlives the app, the run that works is shown, memory of a second run at 30 hours (W24)

**Wave 25** *(blocked on Wave 24 completion)*

- [ ] 03-24-PLAN.md — The one operator session: keys, Mac, Fold, two real recordings (W25)

**Wave 26** *(blocked on Wave 25 completion)*

- [ ] 03-25-PLAN.md — Evidence table, the operator's answer to every failed check and to criterion 5, and the decision on the merge that carries 2.json (W26)

**UI hint**: yes

### Phase 4: Summaries, Mind Maps and Cost Control

**Goal**: Each transcript automatically becomes a cited summary, action items and a mind map inside a visible, enforced Claude budget. This completes the core loop: import, transcribe, summarize, store.
**Mode:** mvp
**Depends on**: Phase 3 (segments with IDs and timestamps)
**Requirements**: STT-05, SUM-01, SUM-02, SUM-03, SUM-04, SUM-05, SUM-06, SUM-07, SUM-09, SUM-10, MAP-01, MAP-02, SET-02, SET-03, SET-05
**Success Criteria** (what must be TRUE):

  1. When transcription finishes, the recording moves through "summarising" and, with no user action, gets an auto title, suggested tags, a summary from an auto-picked template (the user can override it), and action items. Each action item shows its owner and due date when stated, plus a verbatim supporting quote, or is flagged "unsupported".
  2. User can pick from about 15 built-in templates or write a custom one, run several on one recording (each result in its own tab), attach text notes and photos as context, and tap a summary claim to jump to the transcript line it came from.
  3. Each recording shows a generated mind map that the user can export as PNG and as a Markdown outline. A 30-hour recording gets a layered summary (per-hour summaries merged into one overview) with chapters to jump between, and its total cost is shown before and after processing.
  4. User can choose the Deepgram language mode and the Claude model per task. A custom vocabulary of names and jargon is sent to Deepgram as key terms and applied by an LLM correction pass, so listed names come out spelled right.
  5. A cost meter shows STT and LLM spend per recording and per month, by provider, within 5% of the provider consoles for the same period, with prompt-cache hits recorded. When the monthly LLM budget (default US$200) is reached, new jobs wait in a visible "budget reached" state instead of failing.

**Plans**: TBD
**UI hint**: yes

### Phase 5: Drive Backup, Restore and Export

**Goal**: No recording can be lost. Everything is backed up to the operator's own Google Drive with verified checksums, a full restore is proven, and data can leave the app in open formats. This is the MVP boundary: the operator runs the app daily for two weeks before beyond-Plaud work starts.
**Mode:** mvp
**Depends on**: Phase 4 (all artifacts to back up exist); reuses the Phase 2 Drive sign-in
**Requirements**: STOR-01, STOR-05, EXP-01, EXP-02
**Success Criteria** (what must be TRUE):

  1. Each recording's audio, transcript, summary and mind map back up to one Drive folder per recording using only the `drive.file` scope. A recording shows "backed up" only after the Drive md5 matches the local checksum, and backups still work 8+ days after Drive was authorised (no Testing-mode 7-day token expiry).
  2. When Drive authorisation is lost or revoked, the user sees a "Reconnect Drive" prompt and pending backups wait. No backup fails silently.
  3. Wipe-and-restore drill: after the app's local data is wiped on a device, restoring from Drive brings back every recording, with audio SHA-256 hashes identical to the originals and transcripts, summaries and mind maps intact.
  4. On Mac and Android, the user can export a transcript (TXT, SRT, MD), a summary (MD) and the audio from the export menu, and share a summary or transcript to any app through the system share sheet.
  5. The operator uses the app as their daily Plaud workflow for 2 weeks (logged in STATE.md), opening the Plaud app only to sync, before Phase 6 opens.

**Plans**: TBD
**UI hint**: yes

### Phase 6: Search and Ask

**Goal**: The operator can find any moment and ask questions across one recording or the whole library, with every answer cited back to a playable transcript moment, and everything except AI calls works offline.
**Mode:** mvp
**Depends on**: Phase 5 (MVP complete and its 2-week daily-use gate passed)
**Requirements**: SRCH-01, ASK-01, ASK-02, ASK-03, STOR-02
**Success Criteria** (what must be TRUE):

  1. Full-text search across transcripts, summaries and titles finds Devanagari and Latin-script terms, including Hinglish, and tapping a result jumps to and plays the matching moment.
  2. User can chat with one recording, using the chat model chosen in settings. Answers cite timestamps, and tapping a citation plays that moment.
  3. User can chat across the whole library or one folder with citations. On a test question set, at least 95% of citations point to a segment that supports the claim.
  4. User can save a chat answer as a tab on its recording.
  5. With the network off, the user can read, play and search the whole library; only STT and AI actions show a needs-network state.

**Plans**: TBD
**UI hint**: yes

### Phase 7: Memory, Ideas and Recipes

**Goal**: Recurring people, projects, topics and commitments become a personal memory the operator has confirmed, and the operator can think through any recording's ideas with the AI.
**Mode:** mvp
**Depends on**: Phase 6 (retrieval powers memory merge, Connect mode and node-to-Ask)
**Requirements**: MEM-01, MEM-02, MEM-03, MEM-05, IDEA-01, MAP-03, SUM-08
**Success Criteria** (what must be TRUE):

  1. After each recording is processed, the people, organisations, projects, topics, decisions, commitments and ideas it mentions land in a memory inbox, merged with existing entries. The user confirms, edits or rejects each in one tap, and nothing becomes "known" without confirmation.
  2. Each person, project and topic has its own page showing a profile, mention timeline, open commitments and linked recordings.
  3. A commitments tracker lists every promise across recordings with its status and a link that plays the source moment.
  4. From a recording, a passage or a mind-map node, the user can open an idea discussion in Expand, Critique, Plan or Connect mode. Replies cite the user's recordings, and a conclusion can be saved back to the recording. The mind map expands and collapses, its nodes can be edited, and tapping a node opens Ask or Idea chat about it.
  5. User can save a recipe (for example, a follow-up email or PRD draft) and run it on any recording.

**Plans**: TBD
**UI hint**: yes

### Phase 8: Platform Hardening and Two-Device Sync

**Goal**: The Mac and Android apps feel native, keep working in real-world conditions, and show the same library through the operator's Drive.
**Mode:** mvp
**Depends on**: Phase 7 (every v1 feature exists to harden); Phase 5 (Drive layer)
**Requirements**: STOR-04, UI-05
**Success Criteria** (what must be TRUE):

  1. A change made on the Mac (new recording, title, speaker rename, summary) appears on Android after a Drive sync, and the reverse. A simultaneous edit on both devices resolves by the documented conflict rule, and no audio is lost.
  2. Every v1 feature passes a parity checklist on both apps, built from the one shared codebase.
  3. On a real Android test device, a long upload or STT poll survives backgrounding, a foreground-service timeout (`onTimeout()`) and an aggressive OEM battery manager, and resumes without data loss.
  4. A signed macOS build keeps its Keychain access and file permissions across updates. Each app follows its platform's conventions (Mac menu bar and keyboard shortcuts; Android back gesture and share targets).

**Plans**: TBD
**UI hint**: yes

## Later

Outside this milestone and not scheduled. Each one needs its own roadmap entry when it is opened. The WIP cap still applies.

- **Direct BLE import (SUMMARY's Phase 9, optional):** SYNC-06, a Kable port of the MIT-licensed plaude-archiver, Mac first and read-only. Opens only if the device still reports protocol 20 when it is opened (firmware updates may change this; that risk is accepted). Kill criterion: list and download 3 recordings, byte-verified, within 3 days, or drop it.
- **v1.x backlog (after a few weeks of daily use):** STT-08, STT-09, STT-10, STT-13 (silence trimming, moved out of Phase 3 on 2026-12-29), SYNC-03, MEM-04, MEM-06, ASK-04, IDEA-02, MAP-04, SRCH-02, UI-04, INT-01 (local MCP server on macOS), EXP-03, DEV-01. See REQUIREMENTS.md v2.
- **Public launch (separate milestone):** PL-01 to PL-05. The legal review (Plaud ToS, trademark, BLE decryption) blocks any public build. Also: onboarding and consent, Google OAuth brand verification, store distribution, pricing and backend decision, other clients.

## Research Flags

- **Phase 1:** whether a third-party OAuth client may use the official Plaud developer API is undocumented; Plaud endpoints and plan rules change monthly.
- **Phase 2:** UNVERIFIED: under `drive.file`, the app may not see files the user drops into the Drive inbox folder from the Drive website. Check this before planning; the fallback is a Google Picker "Import from Drive". Phase 2 builds the Drive sign-in that Phase 5 reuses.
- **Phase 3:** STT models churn and file-size limits conflict across vendor docs.
- **Phase 7:** entity resolution has no verified reference design.
- Phases 4, 5, 6 and 8 use documented patterns; only the Android foreground-service timeout simulation (Phase 8) needs a short check.

## Progress

**Execution Order:**
Phases execute in numeric order: 1 → 2 → 3 → 4 → 5 → (2-week daily-use gate) → 6 → 7 → 8

| Phase | Plans Complete | Status | Completed |
|-------|----------------|--------|-----------|
| 1. Proof Gates and Scaffold | 16/16 | Complete    | 2026-12-05 |
| 2. Vault and Import | 24/24 | In Progress|  |
| 3. Transcription | 38/44 | In Progress|  |
| 4. Summaries, Mind Maps and Cost Control | 0/TBD | Not started | - |
| 5. Drive Backup, Restore and Export | 0/TBD | Not started | - |
| 6. Search and Ask | 0/TBD | Not started | - |
| 7. Memory, Ideas and Recipes | 0/TBD | Not started | - |
| 8. Platform Hardening and Two-Device Sync | 0/TBD | Not started | - |
