# Requirements: Markora

**Defined:** 2026-12-01 (auto mode; council-decided, operator review pending)
**Core Value:** Every Plaud recording becomes an accurate, searchable transcript and summary, with no Plaud subscription and no lost audio.

Sources for every item: `.planning/research/FEATURES.md` (IDs match its draft IDs), `ARCHITECTURE.md`, `PITFALLS.md`, `STACK.md`, `SUMMARY.md`.

## v1 Requirements

### Ingest (getting audio off the Plaud Note Pro)

- [ ] **SYNC-01**: User connects their Plaud account once (official Plaud OAuth developer API first; unofficial web API only as a fallback behind the same interface), and new recordings appear in the app without manual file handling
- [ ] **SYNC-02**: Audio is never deleted from the device or Plaud cloud by the app; a recording counts as "safe" only after the local copy's SHA-256 checksum is verified
- [ ] **SYNC-04**: User can import any audio file (m4a/mp3/wav/ogg/opus) via the Android share sheet, Mac drag-and-drop, or a Google Drive inbox folder
- [ ] **SYNC-05**: A sync that returns zero recordings when the account has recordings raises a visible alert instead of reporting success

### Transcription (BYOK speech-to-text)

- [ ] **STT-01**: Each new recording is transcribed automatically by **Deepgram** (Nova-3, pre-recorded API, diarization included), through a crash-safe job queue that never sends or pays for a finished part again (reworded 2026-12-29 with ROADMAP Phase 3 criterion 2: only a part whose answer was lost in a crash may be charged once more)
- [ ] **STT-02**: Transcripts carry speaker labels and word-level timestamps
- [x] **STT-03**: Speech in any language Deepgram supports is transcribed: the default is Nova-3 multilingual code-switching (`language=multi`, 55 languages, Hindi + English mixed), and the user can pin one language per recording or globally (any Nova-3 monolingual language, Nova-2 fallback). The default setting for Hinglish (`multi` vs `hi`) is chosen by measured word error rate on a golden set of the operator's own recordings
- [ ] **STT-04**: User can rename a speaker and the name updates everywhere in that recording
- [ ] **STT-05**: User can maintain a custom vocabulary (names, jargon) that is sent to Deepgram as key terms and used by an LLM correction pass
- [ ] **STT-06**: User can re-transcribe with another Deepgram model or language setting without losing speaker names or manual edits
- [ ] **STT-07**: User can edit transcript text and use find-and-replace
- [ ] **STT-11**: A single recording of up to **30 hours** (the Plaud Note Pro's Enhance-mode maximum; designed with headroom for the 50-hour Endurance mode) transcribes completely: audio is split into ~1-hour chunks with overlap so each Deepgram request finishes inside its 10-minute processing limit, and the chunks are stitched with continuous timestamps
- [ ] **STT-12**: Speaker labels stay consistent across all chunks of a long recording ("Speaker 2" in hour 1 is the same person as "Speaker 2" in hour 30), matched through the overlap regions

### Summaries and templates (LLM)

- [ ] **SUM-01**: A summary is generated automatically after transcription with a default template
- [ ] **SUM-02**: User can pick from ~15 built-in templates (meeting, lecture, interview, 1:1, sales call, brainstorm, journal, phone call, …) and write custom ones
- [ ] **SUM-03**: User can run several templates on one recording; each result is its own tab
- [ ] **SUM-04**: Action items are extracted with owner and due date when stated, each backed by a verbatim quote
- [ ] **SUM-05**: Auto mode picks a template from the content; the user can override
- [ ] **SUM-06**: User can attach text notes and photos to a recording as summary context
- [ ] **SUM-07**: Recordings get an auto title and suggested tags
- [ ] **SUM-08**: User can save "recipes" (reusable prompts such as follow-up email or PRD draft) and run them on any recording
- [ ] **SUM-09**: Summary claims link to the transcript lines they came from
- [ ] **SUM-10**: A recording of up to 30 hours gets a complete summary built in layers (per-hour summaries merged into one overview, since the transcript is larger than Claude's context window), plus chapters the user can jump between

### Mind maps

- [ ] **MAP-01**: A mind map is generated for each recording
- [ ] **MAP-02**: User can export the mind map as PNG and as a Markdown outline
- [ ] **MAP-03**: Mind map is interactive: expand/collapse, edit nodes, and tap a node to open Ask or Idea chat about it

### Ask and search

- [ ] **ASK-01**: User can chat with one recording; answers cite timestamps and tapping a citation plays that moment
- [ ] **ASK-02**: User can chat across the whole library or a folder, with citations
- [ ] **ASK-03**: User can save a chat answer as a tab on the recording
- [ ] **SRCH-01**: Full-text search across transcripts, summaries and titles (Devanagari and Latin script) jumps to the matching moment

### Memory

- [ ] **MEM-01**: People, organisations, projects, topics, decisions, commitments and ideas are extracted from each recording and merged across the library
- [ ] **MEM-02**: Newly extracted facts land in a memory inbox for one-tap confirm, edit or reject; nothing becomes "known" silently
- [ ] **MEM-03**: Each person, project and topic has a page with a profile, mention timeline, open commitments and linked recordings
- [ ] **MEM-05**: A commitments tracker lists every promise across recordings with status and a link to its source moment

### Idea discussion

- [ ] **IDEA-01**: User can open an idea discussion from a recording, passage or mind-map node, in Expand, Critique, Plan or Connect mode; replies cite the user's recordings and conclusions can be saved back to the recording

### Storage and sync

- [ ] **STOR-01**: Audio, transcript, summary and mind map back up to the user's Google Drive (one folder per recording, `drive.file` scope only), with checksum verification
- [ ] **STOR-02**: Reading, playback and search work fully offline; only STT and LLM calls need a network
- [ ] **STOR-04**: The Mac and Android apps show the same library, synced through the user's Drive, with a defined conflict rule
- [ ] **STOR-05**: A lost Drive authorisation shows a "Reconnect Drive" prompt; backups never fail silently

### Settings, keys and cost

- [ ] **SET-01**: User can enter and test a key per provider; keys are stored in Android Keystore / macOS Keychain
- [ ] **SET-02**: User can choose the Deepgram language mode and the LLM per task (summary, chat, map, memory)
- [ ] **SET-03**: A cost meter shows estimated spend per recording and per month, by provider
- [ ] **SET-05**: User can set a monthly LLM budget (default US$200 for Claude); when it is reached, jobs queue instead of failing

### Interface and platforms

- [ ] **UI-01**: Audio player synced to the transcript (tap a word to seek, current line highlighted, speed control, skip silence)
- [ ] **UI-02**: Library with folders, a timeline/calendar view, sort and filter
- [ ] **UI-03**: Each recording shows its processing state (queued, transcribing, summarising, failed with retry)
- [ ] **UI-05**: The same features run in a native-feeling Android app and macOS app built from one shared codebase
- [ ] **EXP-01**: User can export transcript (TXT/SRT/MD), summary (MD) and audio
- [ ] **EXP-02**: User can share a summary or transcript to any app through the system share sheet
- [x] **LEGAL-01**: The app shows a recording-consent notice, and a `THIRD_PARTY.md` file records the origin and licence of every reused piece of code (no AGPL code)

## v2 Requirements

Deferred: tracked but not in the current roadmap.

### v1.x (after a few weeks of daily use)

- **STT-08**: Speaker identity across recordings (enrolled voices auto-named, user confirms)
- **STT-09**: Clean view (fillers removed, names fixed) alongside the verbatim transcript
- **STT-10**: Hinglish dual rendering (spoken script plus English/romanised)
- **STT-13**: Long silences are trimmed before upload to Deepgram (cuts the bill on long recordings); transcript timestamps are mapped back to the original audio so tap-to-seek stays exact. Moved here from v1 (Phase 3) on 2026-12-29: its only stated purpose is cost, and the operator waived cost that day. Phase 3 ships the time map, so trimming can be added later without touching old transcripts (03-CONTEXT D-09)
- **SYNC-03**: Highlight-button markers on the timeline (depends on the ingest route exposing them)
- **SYNC-06**: Direct Bluetooth import on Mac (port of MIT-licensed plaude-archiver), only if the device reports protocol 20
- **MEM-04**: Related panel on each recording
- **MEM-06**: Daily/weekly digest
- **ASK-04**: Memory-aware queries ("what did X say about Y since October")
- **IDEA-02**: Idea board with status; Debate mode
- **MAP-04**: Library-level mind maps per project/person/topic
- **SRCH-02**: Semantic search and topic tracker
- **UI-04**: Audio clips with transcript excerpt
- **INT-01**: Local MCP server on macOS exposing the library to Claude Desktop/Code
- **EXP-03**: DOCX/PDF export
- **DEV-01**: Device panel (battery, storage), if the ingest route exposes it
- **PROD-01**: Pre-meeting brief from the calendar: last conversation with these people and open commitments (council 2026-12-02)
- **PROD-02**: One-tap send of an action item with its due date to Google Tasks / Calendar / Apple Reminders
- **PROD-03**: Fold8 cover-screen widget and Mac menu-bar quick-ask with a global hotkey
- **PROD-04**: Ask the library by voice (the spoken question transcribed by Deepgram)
- **PROD-05**: Redacted sharing: phone numbers and personal details masked in shared summaries/transcripts

### Public launch (separate milestone)

- **PL-01**: Legal review of Plaud ToS, trademark use and BLE decryption before any public build
- **PL-02**: Onboarding wizard, consent screens, privacy policy
- **PL-03**: Google OAuth brand verification; Play Store and Mac notarisation/distribution
- **PL-04**: Pricing model (one-time purchase or managed-key tier) and any backend it needs
- **PL-05**: iOS / Windows / web clients; Mac system-audio meeting capture; other Plaud models

## Out of Scope

| Feature | Reason |
|---------|--------|
| Speech-to-text providers other than Deepgram in v1 | Operator decision 2026-12-01: Deepgram only (one key, one bill, 55-language code-switching). Others can be added later behind the same seam |
| Wispr Flow as a transcription engine | Live dictation only; no file-transcription API (STACK.md) |
| Plaud partner SDK device binding | Binds the device to one app, locking out the Plaud app; unbinding deletes unsynced recordings (ARCHITECTURE.md, PITFALLS.md) |
| Copying Riffado code | AGPL-3.0; would force the app open source (ARCHITECTURE.md) |
| 10,000-template marketplace | Curation cost, needs backend; ~15 built-ins + custom + recipes instead |
| Meeting bot for Zoom/Meet | The user has a hardware recorder; needs servers |
| Always-on lifelogging | Privacy/legal risk and STT cost |
| Agent Work mode with Slack/Linear connectors | Large surface; MCP (v1.x) covers agent work |
| Podcast-style audio overviews, flashcards, quizzes | Low value for personal meeting notes |
| Conversation analytics (talk ratio, sentiment) | Sales-coaching feature, little personal value |
| Live transcription during recording | The device records offline and transfers later |
| Firmware modification | Warranty and bricking risk |
| On-device LLM as default | Quality and battery cost; Claude credit available |

## Traceability

Filled in by the roadmapper (2026-12-01). Each v1 requirement maps to exactly one phase.

| Requirement | Phase | Status |
|-------------|-------|--------|
| SYNC-01 | Phase 2 | Pending |
| SYNC-02 | Phase 2 | Pending |
| SYNC-04 | Phase 2 | Pending |
| SYNC-05 | Phase 2 | Pending |
| STT-01 | Phase 3 | Pending |
| STT-02 | Phase 3 | Pending |
| STT-03 | Phase 1 | Complete |
| STT-04 | Phase 3 | Pending |
| STT-05 | Phase 4 | Pending |
| STT-06 | Phase 3 | Pending |
| STT-07 | Phase 3 | Pending |
| STT-11 | Phase 3 | Pending |
| STT-12 | Phase 3 | Pending |
| STT-13 | v1.x (moved out of Phase 3 on 2026-12-29) | Deferred |
| SUM-01 | Phase 4 | Pending |
| SUM-02 | Phase 4 | Pending |
| SUM-03 | Phase 4 | Pending |
| SUM-04 | Phase 4 | Pending |
| SUM-05 | Phase 4 | Pending |
| SUM-06 | Phase 4 | Pending |
| SUM-07 | Phase 4 | Pending |
| SUM-08 | Phase 7 | Pending |
| SUM-09 | Phase 4 | Pending |
| SUM-10 | Phase 4 | Pending |
| MAP-01 | Phase 4 | Pending |
| MAP-02 | Phase 4 | Pending |
| MAP-03 | Phase 7 | Pending |
| ASK-01 | Phase 6 | Pending |
| ASK-02 | Phase 6 | Pending |
| ASK-03 | Phase 6 | Pending |
| SRCH-01 | Phase 6 | Pending |
| MEM-01 | Phase 7 | Pending |
| MEM-02 | Phase 7 | Pending |
| MEM-03 | Phase 7 | Pending |
| MEM-05 | Phase 7 | Pending |
| IDEA-01 | Phase 7 | Pending |
| STOR-01 | Phase 5 | Pending |
| STOR-02 | Phase 6 | Pending |
| STOR-04 | Phase 8 | Pending |
| STOR-05 | Phase 5 | Pending |
| SET-01 | Phase 2 | Pending |
| SET-02 | Phase 4 | Pending |
| SET-03 | Phase 4 | Pending |
| SET-05 | Phase 4 | Pending |
| UI-01 | Phase 3 | Pending |
| UI-02 | Phase 2 | Pending |
| UI-03 | Phase 3 | Pending |
| UI-05 | Phase 8 | Pending |
| EXP-01 | Phase 5 | Pending |
| EXP-02 | Phase 5 | Pending |
| LEGAL-01 | Phase 1 | Complete |

**Coverage:**

- v1 requirements: 50 total (STT-13 moved to v1.x on 2026-12-29)
- Mapped to phases: 50
- Unmapped: 0
- Per phase: P1 2, P2 6, P3 9, P4 15, P5 4, P6 5, P7 7, P8 2

---
*Requirements defined: 2026-12-01*
*Last updated: 2026-12-01 after roadmap creation (traceability filled)*
*Amended: 2026-12-29 — STT-13 moved to v1.x after the operator's answer on cost (03-CONTEXT D-09)*
