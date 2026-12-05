# Markora — project kickoff report

*Named **Markora** by the operator on 2026-12-02. Earlier working names: "MarkX Recall", "Smriti", then "Holo" (2026-12-01, after Tony Stark's holographic workshop). Made by MarkX AI Labs. The Holo name clashes (iOS app "HOLO: Productivity Reimagined" by NumoAI, Microsoft HoloLens) no longer apply; check Markora trademarks before public launch.*

**Date:** 2026-12-01 · **Project folder:** `~/Projects/holo` · **GSD status:** initialized, 8 phases, Phase 1 ready to plan

## 1. What we are building

**Markora** is a MarkX AI Labs companion app for the Plaud Note Pro, for **Android and macOS** from one codebase.
It does everything the Plaud app does with no minute cap and no subscription, using your own API keys. It then goes past
Plaud with cited "ask my recordings" chat, a confirmed personal memory, idea discussion and interactive mind maps.

Core promise: **every recording becomes an accurate, searchable transcript and summary, with no Plaud subscription and no lost audio.**

## 2. Five things the research changed

| # | Finding | What it means for us | Source |
|---|---|---|---|
| 1 | Plaud's plans differ **only in transcription minutes**. Templates, Ask, mind maps and export are all on the free Starter plan. | Our target is "free Plaud features, unlimited minutes" | plaud.ai/pages/plaud-ai-plan-pricing |
| 2 | Plaud now ships an **official MCP server + CLI with OAuth** (`@plaud-ai/mcp`, `@plaud-ai/cli`). `get_file` returns an audio download link valid for 24 h. | A sanctioned way to pull recordings, safer than reverse-engineered APIs. It becomes our **primary route**. | docs.plaud.ai/plaud-mcp-cli/mcp.md |
| 3 | **Wispr Flow can't transcribe files.** It is live dictation only, max 6 min, no speaker labels. | Dropped. Speech-to-text is **Deepgram only** (your decision): Nova-3 handles 55 languages mixed in one recording, Hindi + English included. | api-docs.wisprflow.ai · developers.deepgram.com |
| 4 | Plaud's official partner SDK **binds the device to one app**, and unbinding deletes unsynced audio. | We never use it in v1. The Plaud app stays installed for syncing. | docs.plaud.ai/plaud-embedded |
| 5 | Plaud added memory/agent features in Nov 2026, but they are thin, credit-metered and recognise only *your* voice. | We win on a **cited, user-confirmed memory graph**, no credits, and data that stays on your devices and your Drive. | plaud.ai blog / support pages |

## 3. How audio gets off the device (decided)

1. **Official Plaud OAuth API** (the same API the MCP/CLI uses). Phase 1 must prove our app can use it.
2. **Unofficial Plaud web API** (the approach in Riffado and plaud-toolkit), kept behind the same interface as a fallback.
3. **Manual import**, always available: Android share sheet, Mac drag-and-drop, Drive inbox folder.
4. **Direct Bluetooth** (porting MIT-licensed plaude-archiver) comes later and Mac-first, only if your device firmware reports "protocol 20".

## 4. Tech stack (recommended)

| Layer | Choice | Why |
|---|---|---|
| App | **Kotlin Multiplatform + Compose Multiplatform** (Android + macOS) | One UI and one core; no full Xcode needed; Claude Code can test it headless |
| Database / search | Room 3 + bundled SQLite with FTS5 (works on Devanagari + Latin) | Offline search on both platforms |
| Speech-to-text | **Deepgram Nova-3** only. Default `language=multi` (55 languages, switching mid-sentence, Hindi + English included); you can pin any single language Deepgram supports per recording; Nova-2 covers the rest. ~$0.31/h multilingual, speaker labels free, files up to 2 GB, $200 free credit. | Your choice; widest language coverage from one key |
| LLM | **Claude** (Opus 5.5 / Sonnet 5.5 / Haiku 5.5) via the official Java SDK, with prompt caching. Others pluggable. | ~$13–20/month at 60 recorded hours, well inside your $200 credit (estimate; Phase 1 measures it) |
| Embeddings | Voyage-4 (multilingual, 200M free tokens) | Ask and memory retrieval |
| Storage | Local vault + Google Drive backup (`drive.file` scope only) | Your data on your devices and your Drive; no MarkX server |
| Keys | Android Keystore / macOS Keychain | Bring-your-own-key security |

Rejected: Flutter (its Bluetooth library needs a paid commercial licence), Tauri, React Native macOS, and OpenAI's speaker-label transcription model (deprecated).

## 5. Roadmap — milestone v1.0 "Personal Tool"

| Phase | Name | Delivers | Requirements |
|---|---|---|---|
| 1 | Proof gates and scaffold | Proves the Plaud route on your account, tests Deepgram settings (`multi` vs `hi` vs auto-detect) on your recordings, sets up the toolchain for both apps | STT-03, LEGAL-01 |
| 2 | Vault and import | Recordings land in a checksum-verified vault on Mac + Android; nothing deleted or silently missed | 6 |
| 3 | Transcription | Automatic transcripts with speakers, timestamps and editing; **single recordings up to 30 hours** (chunked, same speaker labels end to end); a crash never makes you pay twice | 9 |
| 4 | Summaries, mind maps, cost control | Cited summaries, action items, ~15 templates, mind maps, **layered summary + chapters for 30-hour recordings**, $200 budget guard. **Core loop done.** | 15 |
| 5 | Drive backup, restore, export | Verified Drive backup, restore drill, export. **MVP boundary: 2 weeks of daily use before Phase 6.** | 4 |
| 6 | Search and Ask | Search any moment; chat across one recording or all of them, with tap-to-play citations | 5 |
| 7 | Memory, ideas, recipes | People/projects/commitments memory with a confirm inbox; idea discussion (Expand, Critique, Plan, Connect); interactive mind maps | 7 |
| 8 | Hardening + two-device sync | Native polish, Android background limits handled, same library on Mac and phone | 2 |

**Later (not in v1.0):** direct Bluetooth, cross-recording speaker recognition, daily digest, a **local MCP server so Claude Desktop/Code can query your recordings**, and the **public-launch milestone**. That milestone needs a legal review of Plaud's terms and trademark first.

Total: **50 v1 requirements**, all mapped to a phase (checked: 50/50, no duplicates).

## 5b. 30-hour recordings

The Plaud Note Pro records up to **30 hours** in one go (Enhance mode) and 50 hours in Endurance mode ([plaud.ai](https://www.plaud.ai/pages/plaud-note-pro)). Markora handles a single 30-hour file like this:

| Step | How | Why |
|---|---|---|
| Transcribe | Split into ~1-hour chunks with a small overlap, send each to Deepgram, stitch back with continuous timestamps | Deepgram cancels any request still processing after 10 minutes, and its callback option needs a public server, which Markora doesn't have |
| Keep speakers straight | Match speakers across chunks using the overlapping audio | Otherwise "Speaker 2" in hour 1 and hour 30 could be different people |
| Summarize | Per-hour summaries, merged into one overview with chapters | A 30-hour transcript (~600K–1.5M tokens) is bigger than Claude's context window |
| Ask / search | Retrieval over the whole transcript, never "paste it all in" | Fast, and keeps cost low |

**Estimated cost of one 30-hour recording (not yet measured):** Deepgram ~$9.40 (30 h × $0.31) + Claude ~$3–7 (Sonnet to Opus) ≈ **$13–16**. Audio size is roughly 430 MB, well under Deepgram's 2 GB cap. Phase 3 tests this with a real 30-hour recording.

## 5c. Features no AI-recorder company offers

Checked on 2026-12-01 against Plaud, Omi, Limitless (Meta), Bee (Amazon), TicNote, Soundcore Work, iFlytek, Viaim, Comulytic, NeoSapien and Indian bands. **Omi is the closest competitor**, closer than Plaud.

| Feature | Status | Closest rival |
|---|---|---|
| Your own keys with **no caps or credits, plus a live cost meter** | **Unique** | Omi takes your keys but still counts against its plan and shows no spend |
| **Interactive mind map**: tap a node to chat, edit or regrow a branch | **Unique** | Plaud, TicNote and Viaim maps are static pictures |
| **Idea modes** (Expand, Critique, Plan, Connect; Debate in v1.x) grounded in your recordings | **Unique** | Nobody has them; the idea comes from NotebookLM (software, not a recorder) |
| **Re-transcribe without losing work** (speaker names and edits kept) | **Unique** | Plaud wipes speaker names on re-transcribe |
| **Hinglish shown both ways, with search across Hindi script and English letters** (v1.x) | **Unique** | Plaud does one language per recording |
| Data only on your devices and your own Google Drive | Partly unique | Omi can self-host, but uses its own cloud by default; nobody uses your Drive |
| Memory with person/project pages, timeline and a confirm-first inbox | Partly unique | Omi has a Brain Map, Bee has confirmable facts; nobody has all three together |
| Single 30-hour recordings handled end to end | Matches Plaud's device limit | Plaud handles its own files; not a differentiator, just required |

These are **better than Plaud but not unique**: same speaker recognised across recordings (Omi has it), commitments tracker (Omi, Bee), works with any recorder (Omi), MCP server (Plaud, Omi), recipes (Plaud Skills), Mac app (Plaud Desktop, Omi). Cited summaries are close to what Plaud already does.

## 6. Where each idea comes from (reference map)

| Feature / decision | Inspired by |
|---|---|
| Official ingest route | Plaud MCP + CLI docs — docs.plaud.ai/plaud-mcp-cli |
| Fallback cloud API (facts only, no code: AGPL) | Riffado — github.com/riffado/riffado |
| Legacy API notes, login side effects | plaud-toolkit — github.com/sergivalverde/plaud-toolkit |
| Bluetooth protocol (later phase) | plaude-archiver (MIT) — github.com/roopen219/plaude-archiver |
| Crash-safe jobs, chunking | OpenPlod (MIT) — github.com/RemiPelloux/OpenPlod |
| Templates, Ask, mind maps, multi-tab summaries | Plaud app / Plaud Intelligence |
| Clickable mind-map nodes, Critique/Debate idea modes | Google NotebookLM |
| Recipes (saved prompts), scoped chat with jump-to-source | Granola |
| Summary lines linked to transcript | Notion AI Meeting Notes |
| Memory inbox (confirm facts before they count) | Bee (Amazon) |
| Cross-recording voices | Limitless (now Meta) |
| Related-notes panel | Mem |
| Topic tracker, audio clips | Fireflies / Fathom |
| Typed extraction from voice | Tana |

Full URLs and check dates are in `.planning/research/SUMMARY.md` and the four research files.

## 7. What you need to do before Phase 1 starts

1. **Keep updating Plaud firmware as normal.** Just note your current firmware version first if the Plaud app shows it. Our main route (Plaud cloud) doesn't depend on firmware.
2. **Keep the Plaud app installed** and syncing to the cloud as usual.
3. Pick **5 real recordings** (English, Hindi, Hinglish, at least 2 speakers) for the Deepgram settings test.
4. Have keys ready when Phase 1 asks: **Deepgram** (sign-up gives $200 free credit) and your Claude Console org linked to the Ultra credit.
5. Tell us whether your Plaud account uses **email, Google or Apple sign-in**. It changes which login route works.

## 8. Calls made without you (please confirm or change)

Name "Markora" (your request for a new name) · Deepgram only (your decision) · firmware updates allowed (your question) · personal use first, no MarkX server · bring your own keys · macOS + Android only in v1 · GSD settings: YOLO mode, standard granularity, quality model profile, research + plan-check + verifier on.

## 9. Open risks

- Plaud does not say whether third-party apps may use its OAuth API. The unofficial fallback and manual import keep the plan alive either way.
- Deepgram publishes no Hinglish accuracy figure, and its own blog reports 27–70% error depending on model. Your recordings decide the best Deepgram setting. If Hinglish is poor, the code keeps a seam where a second provider can be added later.
- Plaud firmware updates might switch the device to a newer Bluetooth protocol ("protocol 30") that no open-source tool reads yet. That only affects the optional Bluetooth route, which is deferred anyway.
- Plaud's terms forbid using its trademark without consent, so a public launch needs a lawyer. Personal use is low risk.

---
*Artifacts: `.planning/PROJECT.md`, `REQUIREMENTS.md`, `ROADMAP.md`, `STATE.md`, `research/` (STACK, FEATURES, ARCHITECTURE, PITFALLS, SUMMARY), `IDEA.md`, `CLAUDE.md`.*
