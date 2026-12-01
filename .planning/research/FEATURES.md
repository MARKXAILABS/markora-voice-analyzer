# Feature Research

**Domain:** Companion app for an AI voice recorder (Plaud Note Pro) plus a personal "memory" and idea-thinking layer, Android + macOS, BYOK
**Researched:** 2026-12-01 (every source below was checked on this date)
**Confidence:** MEDIUM overall. Plaud features come from Plaud's own pages and support docs (HIGH for "this feature exists", MEDIUM for how well it works). Competitor features mostly come from vendor docs and tech press (MEDIUM). Anything confirmed only by third-party reviews is marked LOW, and anything not confirmed is marked UNVERIFIED.

Source tags such as [S1] refer to the Sources section at the end.

---

## 0. Findings that change the brief

1. **Plaud's plans differ only in transcription minutes.** Starter is free with 300 min/month. Pro is US$17.99/month or US$8.33/month billed yearly, for 1,200 min. Unlimited is US$29.99/month or US$20.00/month billed yearly, capped at 24 h/day. Team is US$35/US$25 per seat. Plaud lists templates, custom templates, highlights, text and image input, export, Plaud Desktop, and the Calendar/Zapier/MCP previews on every plan [S1][S15]. So the operator does not pay Unlimited for features; he pays for minutes. **Our parity target is the free Starter feature set with no minute cap.** BYOK speech-to-text costs set the real ceiling, not a plan.
2. **Plaud added memory and agent features in late October / November 2026.** These are "Plaud Agent" (Chat mode is free; Work mode uses Credits), Artifacts (PDF, slides, Word, Markdown, HTML), Skills, Routines that run on a schedule, event or keyword, a knowledge base, user-editable Memory, and connectors for Slack, Notion, Calendar, Linear and Zapier [S3][S4][S5]. Memory alone no longer sets us apart. We have to win on **depth and transparency** (an entity graph you can browse, with a citation on every fact), on **cross-recording speaker identity**, on **no per-task credits**, and on **data that stays local or in the user's own Drive**.
3. **Plaud's current English docs say it auto-recognises only the user's own voice.** Names given to other speakers apply to that one recording [S8]. A German page describes older cross-recording voice learning, so app versions behave differently (MEDIUM). Remembering speakers across recordings is a clear differentiator.
4. **Fast Transfer (Wi-Fi) deletes recordings from the device once they reach the Plaud app** [S7]. This matters for the Core Value "no lost audio". Whatever import route we pick (see STACK/ARCHITECTURE), we must never delete audio from the device until our own copy is verified.
5. **Limitless no longer sells hardware.** Meta acquired it (announced around 2025-12-05). Pendant sales stopped, existing users get support for at least a year, Rewind and other non-Pendant features are being shut down, and service ended in the EU, UK and several other regions [S19][S20]. Treat Limitless and Rewind as design inspiration only, not live competitors.

---

## 1. Plaud inventory (what we must match or deliberately skip)

### 1a. Plaud Note Pro hardware (what the app has to surface)

| Capability | Detail | Source |
|---|---|---|
| Mics | 4 MEMS microphones plus 1 VPU (bone-conduction voice pickup, used for calls) | [S2] HIGH |
| Range / modes | Enhance mode picks up to 5 m and Endurance mode to 3 m. Smart dual mode switches automatically between call and in-person recording; heise says you can also fix the mode manually | [S2][S16] HIGH |
| Battery | 500 mAh. Up to 30 h recording in Enhance, 50 h in Endurance, 60 days standby (heise reports up to 60 h if you switch manually) | [S2][S16] MEDIUM, figures differ by source |
| Storage | 64 GB on the device | US product page via search, MEDIUM |
| Display | 24.1 mm AMOLED, 600 nits | [S2] HIGH |
| Buttons | Long press records; short press drops a **highlight** marker that the app shows on the timeline and in the summary | [S2][S18] HIGH |
| Radios | BLE 5.4, dual-band Wi-Fi (2.4 and 5 GHz) used for **Fast Transfer**, Apple Find My | [S2][S7] HIGH |
| Size / price | 30 g, 2.99 mm thick, US$189 | [S2] HIGH |

**App implication:** we must show device state (battery, storage, recording count, mode) and highlight markers, and we must import over BLE and Wi-Fi without losing anything. Whether we can do this directly is an ARCHITECTURE/STACK question (official SDK vs reverse-engineered BLE vs Plaud cloud).

### 1b. Plaud app and Plaud Intelligence software

| Feature | What it does | Source / confidence |
|---|---|---|
| Transcription | 112+ languages, speaker labels, industry terms, "automatic formatting" | [S1][S2] HIGH |
| Auto-transcribe | Default for new users. Each new recording is transcribed and summarised without a tap | [S13] MEDIUM |
| Speaker labelling | Recognises the user's own voice once a voice profile exists; others become Speaker 1/2/… and you rename them per recording. Re-transcribing resets the names. Find & Replace works on speaker names | [S8][S13] HIGH |
| Custom vocabulary | Case-sensitive terms, no phonetic hints, applies only to new transcriptions. Summaries and titles can still drop a term | [S9] HIGH |
| Templates | "10,000+" templates (the App Store listing says 3,000+), custom templates, a Template Community where users share templates, and a default template for future recordings | [S1][S12][S13] MEDIUM |
| Auto vs custom generation | Auto mode picks the template, model and language. Custom mode lets you choose all three | [S11] HIGH |
| Multidimensional summaries | Run several templates on one recording, such as overview, action items and intent analysis; each output gets its own tab | [S14] HIGH |
| Mind map | Built automatically from the summary. Exports as PNG or a Markdown outline that cannot be re-edited as a map | [S10][S6] HIGH |
| Ask Plaud | Chat grounded in references back to the audio, suggested follow-ups, search across several files. An answer can be saved as a new tab | [S2][S14] HIGH |
| Multimodal input | Attach text notes, photos and files to a recording as summary context | [S2][S3] HIGH |
| Plaud Agent (Oct–Nov 2026) | Chat is free. Work mode creates Artifacts (PDF, PPTX, DOCX, MD, HTML) and runs Skills, Routines and connector actions using Credits; trial credits expire after 3 months | [S3][S4][S5] MEDIUM, rollout is phased |
| Routines | Plain-language automations triggered by time, event or keyword. They extend the earlier AutoFlow, which transcribed and summarised automatically and emailed the result | [S4][S5][S13] MEDIUM |
| Memory / knowledge base | Remembers collaborators, decisions and preferences; the user can view, edit and delete entries. Knowledge base sorted by time and event, searchable by folder | [S3][S5] MEDIUM, details are thin |
| Connectors | Google Calendar, Zapier and Plaud MCP (all preview); Slack, Notion and Linear; Salesforce on Team. Plaud asks for confirmation before posting | [S1][S3][S5] MEDIUM |
| Organisation | Nested folders, timeline view, merge recordings, smart audio trimming, transcript cleanup, visual summary | [S1] MEDIUM, the per-plan table did not load |
| Export | Transcript: TXT/SRT/DOCX/PDF with timestamps and speakers on or off. Summary: TXT/MD/DOCX/PDF. Mind map: PNG/MD. Audio: MP3 and WAV (WAV in the app only). Marketing claims "27+ formats" | [S6][S2] HIGH (docs for app v3.30); 27+ UNVERIFIED |
| Surfaces | iOS, Android, Web, and Plaud Desktop, which records online meetings without a bot | [S1][S3] HIGH |
| Import audio | Upload outside audio files for transcription | [S1] MEDIUM |

---

## 2. Competitors and inspiration: the features worth copying

| Product (status, checked 2026-12-01) | Features worth copying | Source |
|---|---|---|
| **Google NotebookLM** | (1) Chat that answers only from the user's own sources. (2) **Mind maps you can click**: clicking a node asks the chat about that topic; nodes expand and collapse; export as image [S32]. (3) Audio Overviews in four formats, Deep Dive, Brief, **Critique** and **Debate**, plus an English-only **interactive mode** where you join the conversation [S33]. (4) A Studio panel holding several outputs (reports, flashcards and quizzes with saved progress, slide decks exported as PPTX/PDF, infographics, cinematic video overviews) [S34][S35][S36] | MEDIUM–HIGH |
| **Granola** | (1) **Recipes**: saved, reusable prompts you run over meetings [S24]. (2) Chat scoped to one meeting, a folder or everything, with **inline citations that jump to the source** [S24]. (3) An MCP server that exposes notes to Claude and ChatGPT (2026-02-04) [S23]. (4) A daily "Agent brief" summary (2026-11-11). Android app since 2026-07-01 [S23] | HIGH |
| **Otter.ai** | (1) An MCP server exposing transcripts, summaries and action items to outside AI tools [S25]. (2) A voice-triggered meeting agent that answers live from current and past meetings [S26]. (3) Custom vocabulary, tiered by plan (LOW) | MEDIUM |
| **Fireflies** | (1) **Topic tracker**: keywords and themes followed across all conversations. (2) **Soundbites**: short audio clips of key moments, made by hand or by AI. (3) AskFred chat across months of calls that jumps to the exact timestamp [S27][S43] | MEDIUM |
| **Fathom** | (1) Shareable **clips** of meeting moments. (2) A generous free tier: unlimited recording plus summaries [S28] | MEDIUM |
| **Notion AI Meeting Notes** | (1) **Summary lines that cite and link to the matching transcript line.** (2) Upload existing audio. (3) Everything searchable across the workspace. Business/Enterprise plans only [S29] | HIGH (vendor docs) |
| **Bee (Amazon)** | (1) A **"Facts" list about the user that the user confirms or edits**. (2) A day-by-day memories view plus a "Grow" insights section. (3) Proactive to-dos and reminders; new hardware Oct 2026 with Alexa hand-off [S30][S31] | MEDIUM |
| **Limitless** (acquired by Meta; sales ended) | (1) **Saved Voices**: a voice sample enrolled so the user is always identified; names picked up when people introduce themselves [S22]. (2) Questions spanning several days. (3) A daily recap with open commitments [S21] | MEDIUM (product winding down) |
| **Rewind** | Being shut down after the Limitless acquisition [S20]. Nothing to copy beyond "search everything". | HIGH |
| **Mem 2.0** | (1) **Heads Up**: a side panel that surfaces related notes (people, projects, topics) while a note is open. (2) A meeting briefing built from past context before each calendar event. (3) Local recording in Voice Mode, offline mode [S41] | MEDIUM |
| **Tana** | (1) **Turning a voice memo into typed objects** (supertags): the AI pulls tasks and other items into structured fields. (2) Original audio kept alongside the transcript [S40]. (3) A blog post titled "talk through your ideas" about AI voice chat (details UNVERIFIED) | MEDIUM |
| **Reflect** | (1) **BYOK for AI and transcription**, with the user's own provider and key. (2) Backlinks and daily notes; the AI can add backlinks to a paragraph. (3) Local Markdown files synced through iCloud or Git [S42] | MEDIUM |
| **ChatGPT Record (macOS)** | (1) A recording becomes an editable notes canvas that you can **rewrite as an email or project plan**. (2) No bot; 4 h cap per session; works best in English [S38] | HIGH (OpenAI help) |
| **Apple Notes / Voice Memos (macOS)** | (1) **On-device transcription** on M1 or later Macs. (2) A one-click Apple Intelligence summary [S39] | HIGH |
| **Gemini app** | (1) Upload an audio file (MP3/M4A/WAV) and get a transcript with speakers, key points and action items; length limits depend on the tier [S37]. Gemini Live, Gems and notebooks: UNVERIFIED (searches found nothing) | MEDIUM |

---

## 3. Feature Landscape (classified; IDs are draft requirement IDs)

### Table Stakes (needed to replace the Plaud app)

| ID | Feature (user-centred, testable) | Why Expected | Complexity | Notes |
|---|---|---|---|---|
| SYNC-01 | New Plaud recordings show up in the app without manual file handling | Plaud does this over BLE, Wi-Fi and cloud | HIGH | Route depends on STACK/ARCH research. Core risk |
| SYNC-02 | Audio is never deleted from the device or cloud until the app has a verified local copy (checksum) | Plaud's Fast Transfer deletes from the device [S7]; Core Value | MEDIUM | Must have; protects against data loss |
| SYNC-03 | Highlight presses show as markers on the timeline and are passed to the summary | Plaud hardware feature [S2] | MEDIUM | Needs marker metadata from the import route |
| SYNC-04 | Import any audio file (m4a/mp3/wav/ogg/opus) from the phone or Mac | Plaud, Notion, Gemini all offer it [S1][S29][S37] | LOW | Also the fallback if device sync breaks |
| STT-01 | Each new recording is transcribed automatically with a pluggable BYOK provider | Plaud auto-transcribes [S13] | MEDIUM | Provider interface plus a job queue |
| STT-02 | Transcripts carry speaker labels (diarisation) and word-level timestamps | Every competitor has them | MEDIUM | Timestamps are needed for citations and playback sync |
| STT-03 | English, Hindi and Hinglish (code-switched) speech transcribes accurately | Operator constraint | HIGH | Provider benchmark on the operator's own audio is a phase gate |
| STT-04 | User renames speakers; the name updates everywhere in that recording | Plaud [S8][S13] | LOW | |
| STT-05 | Custom vocabulary (names, jargon) sent to the STT provider and used by the LLM cleanup pass | Plaud [S9], Otter | LOW–MED | Not every provider supports keyword boosting; add an LLM post-correction pass |
| STT-06 | Re-transcribe with a different provider without losing speaker names or edits | Plaud loses names on re-transcribe [S8], a pain point | MEDIUM | Map old names onto new segments by timestamp overlap |
| STT-07 | Edit transcript text by hand; find & replace | Plaud [S13] | LOW | |
| SUM-01 | A summary is generated automatically after transcription using a default template | Plaud [S10] | LOW | |
| SUM-02 | Built-in template library (meeting, lecture, interview, 1:1, sales call, brainstorm, journal, call) plus user-written custom templates | Plaud templates [S1][S12] | LOW | ~15 strong built-ins beat 10,000 average ones (see anti-features) |
| SUM-03 | Run several templates on one recording; each output is a separate tab | Plaud multidimensional summaries [S14] | LOW | |
| SUM-04 | Action items pulled out with owner and due date when stated | Universal | LOW | Feeds MEM commitments |
| SUM-05 | Auto mode picks the template from the content; user can override | Plaud auto generation [S11] | LOW | One cheap classification call |
| SUM-06 | Attach text notes and photos to a recording as summary context | Plaud multimodal [S2] | MEDIUM | Claude takes images, so this is cheap |
| SUM-07 | Auto title, and tags or folder suggestions | Plaud, universal | LOW | |
| MAP-01 | A mind map is generated for each recording | Plaud [S10] | MEDIUM | LLM returns a JSON tree; render natively |
| MAP-02 | Export the mind map as PNG and as a Markdown outline | Plaud [S6] | LOW | |
| ASK-01 | Chat with one recording; answers cite timestamps and a tap plays that moment | Plaud Ask [S2], Granola, Notion | MEDIUM | |
| ASK-02 | Chat across the whole library or a folder, with citations | Plaud multi-file, Granola folders [S24] | HIGH | Needs local hybrid search (FTS plus embeddings) |
| ASK-03 | Save a chat answer as a tab or note on the recording | Plaud [S14] | LOW | |
| SRCH-01 | Full-text search over transcripts, summaries and titles that jumps to the moment | Universal | LOW–MED | SQLite FTS5 |
| UI-01 | Audio player synced to the transcript (tap a word to seek; current line highlighted); playback speed; skip silence | Universal | MEDIUM | |
| UI-02 | Library with folders, timeline/calendar view, sort and filter | Plaud nested folders and timeline view [S1] | LOW | |
| UI-03 | Recording and processing status visible (queued, transcribing, summarising, failed with retry) | Implied by auto-flow | LOW | Prevents silent failures |
| EXP-01 | Export transcript (TXT/SRT/DOCX/PDF/MD), summary (MD/DOCX/PDF) and audio (original + MP3) | Plaud export set [S6] | LOW–MED | MD and TXT first; DOCX/PDF via platform print/renderers |
| EXP-02 | Share sheet: send a summary or transcript to any app (email, WhatsApp, Notes) | Plaud share [S1] | LOW | Native share intents |
| STOR-01 | Backup of audio, transcript, summary and map to the user's Google Drive, one folder per recording | Operator requirement | MEDIUM | |
| STOR-02 | Everything works offline for reading and search; only STT and LLM calls need a network | Privacy and Core Value | MEDIUM | Local-first DB |
| SET-01 | BYOK: enter and test keys per provider; keys kept in the Keystore/Keychain | Operator requirement | LOW | |
| SET-02 | Pick the STT provider and the LLM per task (summary, chat, map) | Operator requirement | LOW | |
| SET-03 | Cost meter: estimated spend per recording and per month by provider | BYOK users need it; Claude budget is US$200/month | MEDIUM | Count tokens and minutes locally |
| DEV-01 | Device panel: battery, storage, recording count, connection state | Plaud app shows it | MEDIUM | Only if the import route exposes it; UNVERIFIED for cloud route |

### Differentiators (better than Plaud)

| ID | Feature | Value Proposition | Complexity | Notes |
|---|---|---|---|---|
| STT-08 | **Speaker identity across recordings**: enrol voices (self plus frequent contacts); later recordings name known speakers automatically; the user confirms | Plaud currently recognises only the user [S8]; Limitless Saved Voices [S22] | HIGH | Speaker embeddings (local model or provider feature) plus a confirm step. Needs research |
| STT-09 | Smart cleanup: remove filler words and fix names using the vocabulary and memory, while keeping the verbatim original | Plaud's custom vocabulary misses summaries [S9] | LOW | Two views: verbatim and clean |
| MEM-01 | **Memory graph**: people, organisations, projects, topics, decisions, commitments and ideas extracted from each recording and merged across the library (see section 4) | Plaud memory is thin and agent-centred [S5]; Bee facts [S30]; Mem Heads Up [S41] | HIGH | Main differentiator |
| MEM-02 | **Memory inbox**: newly extracted facts wait for one-tap confirm, edit or reject; nothing becomes "known" silently | Bee confirm-facts pattern [S30]; trust | MEDIUM | Also stops entity drift |
| MEM-03 | Entity pages (person, project, topic) with an AI profile, a mention timeline, open commitments and linked recordings | No competitor offers this fully for audio | MEDIUM | |
| MEM-04 | **Related panel** on every recording: past recordings, people and open commitments related to this one | Mem Heads Up [S41] | MEDIUM | Embedding similarity plus shared entities |
| MEM-05 | Commitments tracker: every "I'll do X by Friday" across recordings, with status and source link | Limitless recap [S21], Bee to-dos | MEDIUM | |
| MEM-06 | Daily / weekly digest: what was discussed, decided and promised, plus open loops | Limitless daily recap, Granola agent brief [S23] | LOW | Scheduled local job |
| IDEA-01 | **Idea discussion thread** per recording or per idea, with modes Expand, Critique, Debate, Plan and Connect (see section 4) | NotebookLM Critique/Debate formats [S33], ChatGPT rewrite [S38] | MEDIUM | |
| IDEA-02 | **Idea board**: ideas pulled from recordings, with status (raw, exploring, parked, doing, done) and links to every mention | Tana typed extraction [S40] | MEDIUM | |
| MAP-03 | **Interactive mind map**: tap a node to open Ask or Idea chat about it, expand/collapse, edit nodes, regenerate a branch | NotebookLM [S32]; Plaud maps are static [S6] | MEDIUM | |
| MAP-04 | Library-level maps: one map for a project, person or topic across many recordings | Goes beyond NotebookLM per-notebook maps | MEDIUM | Built from the memory graph |
| ASK-04 | Ask with memory: "what did Rahul say about pricing across all calls since October?" is resolved through the entity graph and time filters | Limitless multi-day questions [S21] | HIGH | Query planner turns entity and date into filters, then retrieval |
| SUM-08 | **Recipes**: saved prompts run on any recording or folder (follow-up email, PRD draft, LinkedIn post) | Granola Recipes [S24], ChatGPT rewrite [S38] | LOW | The same machinery as templates |
| SUM-09 | Summary claims cite and link to transcript lines | Notion [S29]; Plaud claims citations only for Agent artifacts [S5] | MEDIUM | Make the LLM return segment IDs |
| SRCH-02 | Semantic search ("the conversation about moving to Pune") plus a topic tracker for keywords followed across time | Fireflies topic tracker [S27] | MEDIUM | |
| UI-04 | Clips: share an audio snippet with its transcript excerpt | Fireflies soundbites, Fathom clips [S27][S28] | MEDIUM | ffmpeg trim on device |
| INT-01 | **Local MCP server on macOS** that exposes the library and memory to Claude Desktop/Code | Plaud MCP is preview [S1]; Otter and Granola MCP [S23][S25] | MEDIUM | Cheap leverage: the operator's Claude plan becomes a second interface |
| SET-04 | No credits or caps: cost is only the user's provider bill, shown openly (SET-03) | Plaud Work mode uses Credits [S5]; plan minutes [S1] | — | Positioning, not code |
| STOR-03 | Data stays local or in the user's Drive; MarkX runs no server; optional encrypted backup | Plaud is a cloud service [S1] | MEDIUM | Public-launch selling point |
| STT-10 | Hinglish-aware output: transcript in the spoken script plus an optional English or romanised rendering for summaries and search | Gap in every reviewed product (none advertise code-switch handling); UNVERIFIED for Plaud | MEDIUM | Depends on STT benchmark |

### Anti-Features (skip, with reasons)

| Feature | Why Requested | Why Problematic | Alternative |
|---|---|---|---|
| 10,000-template library and a community marketplace | Plaud headline [S1][S12] | Curation and moderation cost, and it needs a backend; most templates overlap | ~15 strong built-ins plus custom templates plus Recipes; import/export templates as Markdown files |
| Meeting bot that joins Zoom/Meet | Otter, Fireflies, Fathom | The user has a hardware recorder; bots need server infrastructure and annoy participants | The Plaud device; v2 could capture Mac system audio like Plaud Desktop [S3] or Granola |
| Always-on lifelogging (Rewind or Limitless style) | "Remember everything" | Privacy and legal risk, huge STT cost, and Rewind is being shut down [S20] | Memory built only from recordings the user chose to make |
| Agent Work mode: PPTX and spreadsheet artifacts, Routines, connectors to Slack/Linear/Salesforce | Plaud Agent [S3][S5] | Large surface, OAuth per connector, writes into other systems | Recipes produce Markdown; share sheet; MCP lets Claude do agent work. Revisit in v2 |
| Two-host podcast Audio Overview and video overviews | NotebookLM [S33][S35] | TTS cost and latency; low value on a phone for one's own meetings | Text Debate/Critique modes in IDEA-01; optional TTS read-out of a single summary in v2 |
| Flashcards and quizzes | NotebookLM [S36] | Study feature; not this user's job | Template "study guide" if ever needed |
| Conversation analytics (talk ratio, sentiment, filler counts) | Fireflies [S27] | Sales-coaching feature; noisy; little personal value | Skip |
| Live real-time transcription while the device records | Otter live | The Plaud device records offline and transfers later; streaming would mean the phone mic, not the device | Fast post-import processing; phone-mic quick capture in v1.x |
| Team workspaces, sharing links, SSO | Plaud Team [S1] | Needs accounts and a backend; out of scope for v1 per PROJECT.md | v2+ only if the public launch targets teams |
| Replacing or patching Plaud firmware | "Full control" | Warranty and bricking risk; out of scope per PROJECT.md | Use the official or documented transfer routes |
| Auto-posting to other apps without review | Automation appeal | Wrong facts end up in other systems | Every outbound action needs a confirm step (Plaud does the same [S5]) |
| Fully on-device LLM summarisation as the default | Privacy | Quality and battery cost on Android; the operator has Claude credit | Keep the provider pluggable; local Whisper is an optional STT choice |

---

## 4. Concrete design proposals: Memory and Idea discussion

### 4a. Memory: what gets remembered

Each recording runs one structured-extraction LLM pass after its summary. The pass returns JSON that cites transcript segment IDs. Entity types:

| Entity | Key fields | Example |
|---|---|---|
| Person | canonical name, aliases (e.g. "Rahul", "Rahul bhai", "RK"), voiceprint link (STT-08), role, organisation, relationship to user, first/last seen | "Rahul Kapoor — CA, handles GST filing" |
| Organisation | name, aliases, people, what the user's relationship to it is | |
| Project | name, status, people involved, decisions, open commitments | "MarkX Recall" |
| Topic | name, related topics, mention count over time | "pricing", "Pune move" |
| Decision | statement, date, who decided, project, source span | "Use Deepgram for Hinglish" |
| Commitment | owner (user or other), action, due date, status (open/done/dropped), source span | "Rahul will send ITR draft by 5 Dec" |
| Idea | title, one-line gist, status, mentions across recordings | |
| Fact | subject — predicate — object, confidence, source spans, confirmed flag, valid-from/until | "Rahul — prefers — WhatsApp over email" |
| Question | an open question raised and not answered | |

**Rules:**
- Every entity and fact carries at least one citation (recording ID plus timestamp). If nothing in the transcript backs it, it is not stored.
- New items go to the Memory inbox (MEM-02). High-confidence matches to existing entities (same name plus same voice) can auto-merge, and the merge is logged and can be undone.
- Merging and splitting entities is a first-class user action. Fixing an alias teaches later extractions, because known aliases go into the extraction prompt.
- Facts can expire (valid-until). A newer contradicting fact supersedes the older one and keeps its history ("used to be X, since 12 Nov is Y").
- "Forget" removes the entity and its facts from the memory, the search index and the memory snapshot sent in LLM prompts.

**How the user browses it:**
1. **People / Projects / Topics tabs.** Each entity page shows an AI profile paragraph (regenerated when new facts are confirmed), a timeline of mentions with play buttons, open commitments, decisions and related entities.
2. **Related panel** on every recording (MEM-04).
3. **Commitments view** (MEM-05), filtered as "I owe" or "owed to me".
4. **Digest** (MEM-06), daily or weekly.
5. **Memory inbox** with a badge count.
6. **Graph view**: a v1.x nice-to-have; lists and pages come first because they are more usable on a phone.

### 4b. Idea discussion: how a chat about ideas works

- **Entry points:** an "Discuss" button on a recording, on an idea card (IDEA-02), on a mind-map node (MAP-03) or on a selected transcript passage.
- **Context the LLM gets:** the source passage with its citations, the recording summary, related memory (entities, decisions and earlier mentions of the same idea from other recordings), and the user's previous discussion turns. Long context is assembled by retrieval, not by sending the whole library.
- **Modes**, as a chip row at the top of the thread:
  - *Expand*: develop the idea, list assumptions and variations.
  - *Critique*: devil's advocate; risks, counter-arguments, what would kill it (modelled on NotebookLM Critique [S33]).
  - *Debate*: two named personas argue for and against, then a short synthesis (NotebookLM Debate [S33], in text).
  - *Plan*: turn it into next steps, which can be pushed to Commitments.
  - *Connect*: "where else have I talked about this?", answered from the library with citations.
- **Rules:** answers that rely on the user's recordings must cite them; general knowledge is labelled as such. Every thread is saved and linked to the idea, and "Save as note" turns the conclusion into a tab on the recording.
- **Input:** typed text in v1. Voice reply through the phone mic and STT in v1.x; spoken output through TTS in v2.
- **Status loop:** the end of a discussion offers to set the idea's status (parked, exploring, doing), so the idea board stays current.

---

## Feature Dependencies

```
SYNC-01/04 Import ──> STT-01/02 Transcript (+timestamps, speakers)
                         ├──> SUM-01..07 Summaries/templates ──> MAP-01/02 Mind map ──> MAP-03 Interactive map
                         ├──> SRCH-01 FTS ──> ASK-01 Single-recording chat
                         │                     └──> (embeddings) ASK-02 Library chat ──> ASK-04 Memory-aware ask
                         ├──> STT-08 Cross-recording speakers ──┐
                         └──> MEM-01 Extraction ────────────────┴──> MEM-02 Inbox ──> MEM-03 Entity pages
                                                                        ├──> MEM-04 Related panel
                                                                        ├──> MEM-05 Commitments ──> MEM-06 Digest
                                                                        ├──> MAP-04 Library maps
                                                                        └──> IDEA-02 Idea board ──> IDEA-01 Discussion
SET-01 BYOK keys ──> every STT/LLM feature
SET-03 Cost meter ──enhances──> SET-02 provider choice
STOR-01 Drive backup ──requires──> stable local data model (STOR-02)
SYNC-02 never-delete ──conflicts──> Plaud Fast Transfer auto-delete behaviour [S7]
INT-01 MCP server ──requires──> ASK-02 retrieval + MEM-01 store (macOS only)
```

### Dependency Notes

- **Timestamps and segment IDs in STT-02 are the foundation.** Citations (ASK, SUM-09), clips, speaker re-mapping (STT-06) and memory provenance all need them. Fix the transcript schema before anything else.
- **ASK-02 needs local retrieval (FTS plus embeddings).** Choose the embedding provider in STACK. Re-embedding the whole library later costs money, so version the index.
- **MEM-01 depends on stable entity resolution.** Build MEM-02 (the inbox) in the same phase or the graph fills with duplicates.
- **IDEA-01 works on a single recording without memory.** Its Connect mode needs ASK-02. A minimal IDEA-01 can ship before MEM.

---

## MVP Definition

### Launch With (v1: personal tool, operator only)

- [ ] SYNC-01, 02, 03, 04: reliable import with no data loss (Core Value)
- [ ] STT-01..07: BYOK transcript with speakers, Hinglish-capable provider, editing, vocabulary
- [ ] SUM-01..07: auto summary, templates, multi-tab outputs, action items, photo/text context
- [ ] MAP-01, 02, 03: per-recording mind map, interactive from day one (small extra cost over static)
- [ ] ASK-01, 02, 03 and SRCH-01: grounded chat and search with tap-to-play citations
- [ ] UI-01, 02, 03; EXP-01 (MD/TXT/SRT first), EXP-02
- [ ] STOR-01, 02; SET-01, 02, 03
- [ ] MEM-01, 02, 03, 05: memory graph with inbox, entity pages, commitments (the operator asked for it)
- [ ] IDEA-01 (Expand, Critique, Plan, Connect) and SUM-08 Recipes

### Add After Validation (v1.x)

- [ ] STT-08 cross-recording speaker identity, once diarisation quality on the operator's audio is known
- [ ] MEM-04 related panel, MEM-06 digest, ASK-04 memory-aware queries, once the memory graph has a few weeks of data
- [ ] IDEA-02 idea board and the Debate mode, when ideas pile up in threads
- [ ] MAP-04 library maps, SRCH-02 semantic search and topic tracker, UI-04 clips
- [ ] INT-01 local MCP server on macOS: cheap and high leverage, once the data model is stable
- [ ] STT-09 cleanup view, STT-10 Hinglish dual rendering, DEV-01 device panel (if the route allows)
- [ ] EXP-01 DOCX/PDF
- [ ] Phone-mic quick capture and voice input for IDEA chat

### Future Consideration (v2+: public launch)

- [ ] Onboarding for strangers: provider key wizard, a guided Hinglish/English provider choice, sample recording
- [ ] Managed-key tier or one-time purchase (needs a backend, billing, ToS and privacy policy)
- [ ] iOS / Windows / web clients
- [ ] Mac system-audio meeting capture (Plaud Desktop / Granola style)
- [ ] TTS read-outs, spoken idea discussion
- [ ] Optional end-to-end encrypted sync between the user's devices (beyond Drive backup)
- [ ] Template import/export and sharing; selected connectors (Notion, Calendar) behind a confirm step
- [ ] Localisation of the UI; accessibility audit for the public release
- [ ] Support for more recorder models (Plaud Note, NotePin), once the import abstraction is proven

---

## Feature Prioritization Matrix

| Feature | User Value | Implementation Cost | Priority |
|---|---|---|---|
| SYNC import + never-delete | HIGH | HIGH | P1 |
| STT BYOK + speakers + Hinglish | HIGH | MEDIUM | P1 |
| SUM templates + multi-tab | HIGH | LOW | P1 |
| ASK single + library w/ citations | HIGH | MEDIUM–HIGH | P1 |
| SRCH-01 full-text | HIGH | LOW | P1 |
| STOR Drive backup + offline | HIGH | MEDIUM | P1 |
| SET keys, provider choice, cost meter | HIGH | LOW–MED | P1 |
| MAP-01..03 interactive mind map | MEDIUM | MEDIUM | P1 |
| MEM-01/02/03/05 memory graph + inbox | HIGH | HIGH | P1 (late v1 phase) |
| IDEA-01 discussion modes | HIGH | MEDIUM | P1 |
| SUM-08 Recipes | MEDIUM | LOW | P1 |
| STT-08 speaker identity across recordings | HIGH | HIGH | P2 |
| MEM-04/06, ASK-04 | MEDIUM–HIGH | MEDIUM | P2 |
| INT-01 MCP server (macOS) | MEDIUM | MEDIUM | P2 |
| IDEA-02 idea board, MAP-04 | MEDIUM | MEDIUM | P2 |
| UI-04 clips, SRCH-02 topic tracker | LOW–MED | MEDIUM | P3 |
| TTS / audio overviews, system-audio capture | LOW | HIGH | P3 |

---

## Competitor Feature Analysis

| Feature | Plaud (Dec 2026) | Best-in-class elsewhere | Our Approach |
|---|---|---|---|
| Cost model | Minutes per plan; Credits for agent Work [S1][S5] | Fathom free tier [S28]; Reflect BYOK [S42] | BYOK, no caps, cost meter |
| Speakers | Self voice only; others per recording [S8] | Limitless Saved Voices [S22] | Enrolled voices across recordings, user-confirmed |
| Templates | 10,000+ plus community [S1][S12] | Granola Recipes [S24] | Curated set plus custom plus Recipes |
| Mind map | Auto from summary, static PNG/MD [S6][S10] | NotebookLM tap-to-ask nodes [S32] | Interactive, editable, library-level |
| Chat | Ask Plaud with references, multi-file [S2] | Granola scoped chat with jump-to-source [S24] | Scoped chat with tap-to-play citations plus memory-aware queries |
| Memory | Editable agent memory, knowledge base [S3][S5] | Bee facts confirm [S30]; Mem Heads Up [S41] | Entity graph, inbox, entity pages, related panel, all cited |
| Ideas | none dedicated | NotebookLM Critique/Debate [S33] | Discussion modes plus idea board |
| Automation | Routines, connectors [S4] | Otter/Granola MCP [S23][S25] | Auto-pipeline plus local MCP; connectors deferred |
| Privacy | Cloud with certifications [S1] | Apple on-device transcription [S39]; Mem local recording [S41] | Local-first plus the user's Drive; no MarkX server |

---

## Sources

All accessed 2026-12-01. Confidence: HIGH = official docs/help pages; MEDIUM = vendor marketing or reputable press; LOW = third-party summary.

- [S1] Plaud AI plan pricing — https://www.plaud.ai/pages/plaud-ai-plan-pricing (HIGH for prices and features; per-plan checkmark table did not render)
- [S2] Plaud Note Pro product page — https://global.plaud.ai/pages/plaud-note-pro (HIGH)
- [S3] Plaud Intelligence page — https://www.plaud.ai/pages/plaud-intelligence (MEDIUM, marketing)
- [S4] Plaud blog, Skills & Routines, dated 2026-11-25 — https://www.plaud.ai/blogs/news/plaud-intelligence-skills-routines (MEDIUM)
- [S5] Dymesty, "Plaud Intelligence Update (2026)", dated 2026-11-02 — https://dymesty.com/blogs/articles/plaud-intelligence-update (LOW–MEDIUM, third-party)
- [S6] Plaud support, Export files (app v3.30.x or earlier) — https://support.plaud.ai/hc/en-us/articles/50835453223705-Export-files (HIGH; v4.x may differ)
- [S7] Plaud support, Transfer files — https://support.plaud.ai/hc/en-us/articles/50947269502105-Transfer-files (HIGH)
- [S8] Plaud support, Auto speaker labeling — https://support.plaud.ai/hc/en-us/articles/54934400679065-Auto-speaker-labeling (HIGH; German page differs)
- [S9] Plaud support, Custom vocabulary — https://support.plaud.ai/hc/en-us/articles/54934335289497-Custom-vocabulary (HIGH)
- [S10] Plaud app summary guide — https://eu.plaud.ai/pages/app-summary-guide (HIGH)
- [S11] Plaud support, Auto generation and custom generation — https://support.plaud.ai/hc/en-us/articles/58029408010137-Auto-generation-and-custom-generation (HIGH)
- [S12] Plaud blog, Template Community — https://au.plaud.ai/blogs/news/introducing-template-community-work-smarter-with-templates-built-by-people-like-you (MEDIUM)
- [S13] Plaud App Store listing — https://apps.apple.com/us/app/plaud-ai-notetaker/id6450364080 (MEDIUM)
- [S14] Plaud support, multidimensional summaries / Ask Plaud tabs — https://support.plaud.ai/hc/en-us/articles/50636073405081 (HIGH)
- [S15] Plaud support, plan comparison — https://support.plaud.ai/hc/en-us/articles/50742099278617-Comparison (HIGH)
- [S16] heise, Plaud Note Pro — https://heise.de/-10623287 (MEDIUM)
- [S18] Notebookcheck, Plaud Note Pro review — https://www.notebookcheck.net/Review-of-the-Plaud-Note-Pro-AI-recorder.1254695.0.html (MEDIUM)
- [S19] TechCrunch, Meta acquires Limitless (2025-12-05) — https://techcrunch.com/2025/12/05/meta-acquires-ai-device-startup-limitless/ (HIGH)
- [S20] Neowin, Limitless pendant sales end / Rewind sunset — https://www.neowin.net/news/meta-acquires-ai-startup-limitless-ending-sales-of-its-popular-pendant-wearable (MEDIUM)
- [S21] Limitless App Store listing — https://apps.apple.com/us/app/id6737710033 (MEDIUM)
- [S22] Limitless announcements, Saved Voices — https://feedback.limitless.ai/announcements/your-limitlessrewind-round-up-saved-voices-extended-context-and-shipment-updates (MEDIUM)
- [S23] Granola updates — https://granola.ai/updates (HIGH)
- [S24] Granola help, chatting with your meetings — https://docs.granola.ai/help-center/getting-more-from-your-notes/chatting-with-your-meetings (HIGH)
- [S25] Otter blog, Otter + MCP — https://otter.ai/blog/otter-mcp-your-meetings-now-power-every-tool-you-use (MEDIUM)
- [S26] Engadget, Otter Meeting Agent — https://www.engadget.com/ai/otterais-meeting-agent-can-schedule-calls-and-write-emails-for-you-130048189.html (MEDIUM)
- [S27] Fireflies features — https://fireflies.ai/features (MEDIUM)
- [S28] Fathom pricing — https://fathom.ai/pricing (MEDIUM)
- [S29] Notion help, AI Meeting Notes — https://www.notion.com/help/ai-meeting-notes (HIGH)
- [S30] TechCrunch, hands-on with Bee (2026-01-12) — https://techcrunch.com/2026/01/12/hands-on-with-bee-amazons-latest-ai-wearable (MEDIUM)
- [S31] TechCrunch, Bee launches two new devices (2026-10-15) — https://techcrunch.com/2026/10/15/amazons-bee-launches-two-new-personal-ai-devices-starting-at-75/ (MEDIUM)
- [S32] NotebookLM help, Mind Maps — https://support.google.com/notebooklm/answer/16212283 (HIGH)
- [S33] NotebookLM help, Audio Overview — https://support.google.com/notebooklm/answer/16212820 (HIGH)
- [S34] Google Workspace Updates, NotebookLM (2026-03-20) — https://workspaceupdates.googleblog.com/2026/03/new-ways-to-customize-and-interact-with-your-content-in-NotebookLM.html (HIGH)
- [S35] Google blog, Video Overviews and Studio — https://blog.google/technology/google-labs/notebooklm-video-overviews-studio-upgrades/ (HIGH)
- [S36] Google blog, NotebookLM student features — https://blog.google/technology/google-labs/notebooklm-student-features/ (HIGH)
- [S37] TechRadar, Gemini audio upload — https://www.techradar.com/ai-platforms-assistants/gemini/gemini-beats-chatgpt-at-this-simple-but-useful-task (MEDIUM; limits from 2025 launch)
- [S38] OpenAI help, ChatGPT Record — https://help.openai.com/en/articles/11487532-chatgpt-record (HIGH)
- [S39] Apple Support, Record and transcribe audio in Notes on Mac — https://support.apple.com/guide/notes/record-and-transcribe-audio-apdb5106e334/4.12/mac/26 (HIGH)
- [S40] Tana docs, Voice memo — https://tana.inc/docs/voice-memo ; Tana blog (title only) — https://outliner.tana.inc/blog/talk-through-your-ideas-with-tana-ai-voice-chat-for-ios (MEDIUM / UNVERIFIED details)
- [S41] Mem help, Heads Up — https://help.mem.ai/features/heads-up ; Mem Voice Mode — https://get.mem.ai/features/voice (MEDIUM)
- [S42] Reflect — https://reflect.app ; changelog https://reflect.app/changelog (MEDIUM)
- [S43] Fireflies blog, AskFred — https://fireflies.ai/blog/fireflies-launches-askfred-chatgpt-for-meetings/ (MEDIUM)

**UNVERIFIED / gaps:** Plaud's "27+ export formats" list; the per-plan checkmarks for custom vocabulary, merge recordings and trimming; Plaud v4.x export menus; whether Plaud handles Hinglish code-switching well; Gemini Live / Gems / notebooks; Tana voice-chat details; current Bee and Fathom prices (sources conflict). None of these affects the v1 scope.

---
*Feature research for: Plaud Note Pro companion app with memory and idea layer (MarkX Recall)*
*Researched: 2026-12-01*
