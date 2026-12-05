# Project Research Summary

**Project:** Markora (Plaud Note Pro companion app, Android + macOS, BYOK, personal first)
**Domain:** Local-first AI voice-recorder companion: ingest, speech-to-text (STT), LLM summaries, search/memory, Drive backup
**Researched:** 2026-12-01
**Confidence:** MEDIUM overall (versions, prices and platform limits HIGH; Plaud access routes, Hinglish STT quality and legal items MEDIUM to LOW)

Detail lives in `STACK.md`, `FEATURES.md`, `ARCHITECTURE.md`, `PITFALLS.md`. This file is the decision layer for the roadmapper.

> **Operator overrides (2026-12-01, after research):**
> 1. Product renamed **Markora** on 2026-12-02 (earlier working names "MarkX Recall", "Smriti", "Holo").
> 2. **Deepgram is the only speech-to-text provider.** Verified at developers.deepgram.com on 2026-12-01: Nova-3 `language=multi` code-switches across 55 languages including Hindi + English; `detect_language` covers 35 languages on pre-recorded audio; diarization is included free on pre-recorded; max file 2 GB, 10-minute processing timeout, callbacks supported; Nova-3 is US$0.0043/min monolingual and US$0.0052/min multilingual (~US$0.31/h); US$200 free credit. No Hinglish WER is published, so the golden set now picks Deepgram *settings* (`multi` vs `hi` vs `detect_language`), not a provider. The ElevenLabs/Sarvam/AssemblyAI shortlist below is kept as history only.
> 3. **Firmware updates are allowed.** The "turn off auto-update" step is dropped: Plaud's docs could not confirm such a setting exists, and the main ingest route (Plaud cloud) does not depend on firmware. Only the optional, deferred Bluetooth route is at risk, and that risk is accepted.

## Executive Summary

Markora is a local-first pipeline app. It gets audio off a Plaud Note Pro and stores it immutably. It transcribes the audio with the user's own STT key, then runs Claude over the transcript for summaries, action items and mind maps. Search, cited "Ask" and a memory graph sit on top. Plaud's paid plans differ only in transcription minutes, so parity means the free Starter feature set with no minute cap. We beat Plaud on depth (a cited, user-confirmed entity graph, cross-recording speaker identity, idea-discussion modes, interactive mind maps), on cost (BYOK, no credits) and on data location (device plus the user's own Drive, no MarkX server). Experts build this as a durable per-recording job DAG over content-addressed audio, with every derived artifact versioned and regenerable.

**Recommended approach.** Use one Kotlin Multiplatform + Compose Multiplatform codebase with two JVM targets: Android, and a macOS desktop app packaged by `jpackage`. This gives one UI, the official Anthropic Java SDK on both platforms, Room 3 with bundled SQLite and FTS5, and headless `jvmTest` that Claude Code can run without Xcode. Ingest sits behind a `PlaudSource` interface. Per the orchestrator's 2026-12-01 adjudication, the **official Plaud OAuth developer API is the primary route**. The unofficial v4 web API is the fallback behind the same interface, and manual import (share sheet, drag-drop, Drive inbox) always ships. Direct BLE is deferred, Mac-first, and gated on the device reporting protocol 20. Never bind the device through Plaud's partner SDK in v1.

**Key risks and mitigations.**
1. The ingest route is the riskiest assumption. Plaud already broke its internal API once in 2026, and the official route's third-party-app eligibility is undocumented. Phase 1 is therefore a proof gate, not a build phase.
2. Losing audio violates the Core Value. v1 has no delete path, and uses a SHA-256 vault and a verified-backup state machine.
3. Hinglish STT quality is unmeasured. Pick the provider from a golden set on the operator's real recordings, not from vendor claims.
4. Scope creep. The MVP is import, transcribe, summarize and back up, used daily for two weeks before search, memory or ideas begin.
5. Legal and trademark exposure is a hard gate for the public-launch milestone, not v1.

## Adjudicated Decision (orchestrator, 2026-12-01)

ARCHITECTURE.md recommended the unofficial Plaud v4 web API as primary and missed the official route. PITFALLS.md found Plaud's official MCP server and CLI (`@plaud-ai/mcp`, `@plaud-ai/cli`; announced 2026-11-17 on the page). The orchestrator verified at source: browser OAuth, tokens in `~/.plaud`, `api_base https://platform.plaud.ai/developer/api`, tools `list_files`, `get_file` (returns `presigned_url` "valid 24 hours" plus transcript segments and notes), `get_note`, `get_transcript`. No plan requirement is stated, and third-party-app use is not documented.

**DECIDED ingest priority:**
1. **Official Plaud OAuth developer API** (the API the MCP/CLI uses). Phase 1 must prove a third-party OAuth client can list and download audio on the operator's account.
2. **Unofficial v4 web API**, behind the same `PlaudSource` interface, as fallback.
3. **Manual import** (Android share sheet, macOS drag-drop, watched Drive inbox folder), always shipped.
4. **Direct BLE** (port plaude-archiver, MIT): deferred, Mac-first, only if the device reports protocol 20.
5. **Plaud partner SDK device binding: never in v1.** It locks out the Plaud app, has no macOS SDK, needs a backend, and unbind can wipe unsynced audio.

Other settled facts:
- Wispr Flow is excluded (no file-transcription API, 6-minute cap).
- The STT shortlist is ElevenLabs Scribe v3, Sarvam Saaras v4 and AssemblyAI STT-3.7, with Deepgram and Soniox as bake-off extras.
- Claude is called via the official Java SDK with prompt caching.
- Drive uses `drive.file` only.
- Riffado is AGPL: learn the protocol, never copy code.

## Key Findings

### Recommended Stack (STACK.md)

Kotlin 2.4.21 with KMP and Compose Multiplatform 1.13.0 (fallback 1.12.2 if day-zero issues), AGP 9.5.3 on Gradle 9.6.0, JDK 21. Module layout: `:shared` (`commonMain`, plus `jvmCommon` fed by `androidMain` and `desktopMain`), `:androidApp`, `:desktopApp`. Use constructor injection, no DI framework.

**Core technologies:**
- **Room 3.0.3 + `sqlite-bundled` 2.7.1**: one SQLite build with native `@Fts5` (trigram tokenizer for Devanagari + Latin) on both platforms. Stock Android SQLite lacks reliable FTS5.
- **Ktor 3.6.2 (OkHttp)**: all REST calls (STT vendors, Plaud, Drive, Voyage). No vendor SDKs.
- **Anthropic Java SDK 3.16.0**: streaming, structured outputs, prompt caching, citations, Batches. Android runtime compatibility is UNVERIFIED, so spike it.
- **Claude Opus 5.5 / Sonnet 5.5 / Haiku 5.5**: Opus is the default for summaries and Ask; Haiku handles titles, tags and entities. Citations cannot be combined with structured outputs (400), so Ask and summaries are separate calls. Summaries cost about $13 to $20/month at 60 h/month, well inside the US$200 credit.
- **STT behind `SttProvider`**: ElevenLabs Scribe v3 ($0.20/h, 15 h files, 32 speakers) is the expected default. Sarvam `codemix` is the Hinglish alternate and AssemblyAI is third. Expected STT cost is US$12 to $24/month at 60 h.
- **Voyage-4 embeddings** (multilingual, 200M free tokens) with brute-force cosine in Kotlin and RRF fusion with FTS5. sqlite-vec waits until past about 200K chunks.
- **Kable 0.46.0** (BLE, only if the BLE phase happens), **Media3 1.11.1** (Android playback), **ComposeMediaPlayer 0.11.4** (macOS playback; Opus and 2x speed unproven), **JNA to Security.framework** (macOS Keychain), Android Keystore (Android secrets).
- **Drive**: `drive.file` only. Android uses `AuthorizationClient`; macOS uses loopback OAuth with PKCE via Ktor. Drive v3 REST with resumable upload.
- **Mind map**: native Compose Canvas from an LLM JSON tree; markmap only as an HTML export.

**Environment gaps on this Mac (checked 2026-12-01):** no JDK, no Android SDK packages, Command Line Tools only (full Xcode is not required). Phase 1 installs `temurin@21`, `platforms;android-36` and `build-tools;36.0.0`.

**Rejected:**
- Flutter (flutter_blue_plus needs a paid commercial licence)
- Tauri (three languages, webview Android)
- React Native macOS
- JetBrains Koog
- OpenAI `gpt-4o-transcribe-diarize` (deprecated)
- Full `drive` scope
- java-keyring (stale)
- Room 3.1 alpha
- Kotlin 2.5 RC

### Expected Features (FEATURES.md)

**Must have (table stakes, v1):**
- Import with no data loss and no device-side delete (SYNC-01..04), including highlight markers.
- BYOK transcript with speakers, word timestamps, a Hinglish-capable provider, speaker rename, vocabulary, edit, and re-transcribe that keeps names (STT-01..07).
- Auto summary, about 15 built-in templates plus custom ones, multi-tab outputs, action items, auto title (SUM-01..07).
- Per-recording mind map, interactive from day one, with PNG/Markdown export (MAP-01..03).
- Cited Ask on one recording and the whole library, tap-to-play citations, FTS search (ASK-01..03, SRCH-01).
- Synced audio player, library with folders, visible job status, export, share sheet (UI-01..03, EXP-01/02).
- Drive backup, offline read and search, BYOK key vault, per-task provider choice, cost meter (STOR-01/02, SET-01..03).
- Memory graph with confirm inbox, entity pages and commitments (MEM-01/02/03/05).
- Idea discussion with Expand, Critique, Plan and Connect modes (IDEA-01).
- Recipes (SUM-08).

**Should have (differentiators, v1.x):**
- Cross-recording speaker identity (STT-08)
- Related panel and digest (MEM-04/06)
- Memory-aware Ask (ASK-04)
- Idea board and Debate mode
- Library mind maps
- Semantic search and topic tracker
- Clips
- **Local MCP server on macOS (INT-01), cheap and high leverage**
- Hinglish dual rendering
- DOCX/PDF export
- Phone-mic capture

**Defer (v2+ / public launch):** accounts and billing, managed-key tier, iOS/Windows/web, Mac system-audio capture, TTS read-outs, E2E-encrypted device sync, template marketplace, other recorder models.

**Anti-features (do not build):**
- 10,000-template library
- Meeting bots
- Always-on lifelogging
- Agent Work-mode artifacts and connectors
- Podcast/video overviews
- Conversation analytics
- Live streaming transcription
- Auto-posting to other apps without confirmation
- Firmware patching

**Dependency that dictates schema:** segment IDs and timestamps from STT are the foundation for citations, clips, speaker remap and memory provenance. Fix the transcript schema before anything downstream.

### Architecture Approach (ARCHITECTURE.md)

The app is local-first with replicas and no backend. Every source (official Plaud API, v4 web, file import, BLE later) produces one `ImportedAudio` record, deduplicated on `(sourceKind, sourceId)` and audio hash. The pipeline never learns which route fed it. The pipeline is a per-recording DAG over a durable SQLite job table with leases and backoff. It persists the provider `remoteRef`, so an async STT job is polled after a crash and never resubmitted. Every LLM task reads a shared cached transcript prefix and runs back to back inside the 5-minute TTL. Ask uses Claude citations over one content block per segment, so citations land on a segment and timestamp by index.

**Major components:**
1. `source/*` (plaudapi, plaudweb, fileimport, plaudble later): acquire audio behind `PlaudSource`.
2. `audio` + `jobs`: content-addressed immutable vault and durable DAG worker.
3. `stt` + `llm`: `SttProvider` and `LlmProvider` interfaces, with a normalized `Segment{startMs,endMs,speakerId,text,words}`.
4. `search` + `ask` + `memory`: FTS5 + vector hybrid retrieval, cited RAG, entity/mention/fact tables with provenance.
5. `sync`: Drive backup first. A per-device op log with UUIDv7 and hybrid logical clock comes only if two-device edit sync is wanted.
6. `vault`: Keystore and Keychain for keys and Plaud tokens (never SQLite, never Drive).

**Reconciliation note:** ARCHITECTURE's two-way Drive sync (op log, claims, lazy audio) is the only component here that the Core Value does not need. Ship verified backup and a restore drill in the MVP. Defer two-device live sync to Phase 8, and build it only if the operator actually edits on both devices.

### Critical Pitfalls (PITFALLS.md)

1. **Reverse-engineered Plaud API as the foundation.** It already broke once (Riffado #373: HTTP 200 with zero files on 4.0 accounts). Prevention: official route first, a `PlaudSource` interface, a loud "source returned empty" alarm, a reconciliation count against the Plaud app, and region and sign-in type stored per account.
2. **Audio loss.** Causes include a partial transfer followed by delete, unbind wiping unsynced audio, a truncated Drive upload, and an expired 24 h presigned URL. Prevention:
   - no delete path in v1 (grep-enforced)
   - a SHA-256 vault
   - a state machine `discovered → downloaded(verified) → backed_up(md5 match) → processed`
   - presigned URLs refetched on demand
   - a restore drill test
3. **Hinglish accuracy assumed, not measured.** Vendor WER spread is 27% to 70%, and models churn monthly. Prevention: a 20 to 30 minute hand-corrected golden set from the operator's recordings. Score WER, script consistency, speaker accuracy and cost. Pin model versions, and decide the output-script policy before indexing.
4. **Hallucinated action items, wrong citations, and credit blowout.** Prevention:
   - every action item needs a verbatim supporting segment quote, or is shown as "unsupported"
   - citation and structured calls stay separate
   - a local spend ledger built from `response.usage`
   - retrieval, never context-stuffing
   - a soft cap that auto-downgrades the model
   - "credit exhausted" is a queueing state, not a failure
5. **Scope creep.** The "ultra advanced, all features" brief ships nothing. Prevention: a strict MVP boundary and the WIP cap (2 open phases).
6. **Also carry:**
   - Drive OAuth Testing-mode 7-day token expiry (publish to production, or handle `invalid_grant` visibly).
   - Android foreground-service limits (Android 15 `dataSync` is 6 h per 24 h). STT and LLM run server-side, so the phone only uploads and polls.
   - Long-file limits (upload whole files asynchronously, chunk only for capped providers).
   - Public-launch legal items (ToS, DMCA §1201, trademark, consent law). These need a lawyer and are out of v1.

## Implications for Roadmap

### Suggested phase structure (build order)

This reconciles ARCHITECTURE's 9 steps (P1 to P9) with PITFALLS' P0 to P6 and PL, and applies the orchestrator decision. It respects the WIP cap: at most 2 phases open, with each phase planned just in time. The MVP boundary is the end of Phase 5.

| # | Phase | ARCH step | PITFALLS key | Exit criterion |
|---|-------|-----------|--------------|----------------|
| 1 | **Proof gates and scaffold** | P1 | P0 | See Phase 1 below |
| 2 | **Core, vault and import** | P2 | P1 | New and manually imported recordings play on both platforms; reconciliation count matches Plaud; no delete path in tree |
| 3 | **Transcription** | P3 | P2 | A real recording of 4 h or longer transcribes with speakers; last timestamp is within audio duration; an app kill mid-job resumes the same provider job |
| 4 | **Summaries, mind map, cost ledger** | P4 | P3 | Core-value loop complete (import, transcribe, summarize, store); cache hit confirmed; ledger within 5% of Console usage |
| 5 | **Drive backup and restore** | P5 (backup half) | P4 | Backup works on day 8; md5-verified; a wipe-and-restore drill returns identical hashes. **MVP complete. The operator uses it daily for 2 weeks before Phase 6 opens.** |
| 6 | **Search and Ask** | P6 | P5 (half) | Hybrid search; cited Ask on one recording and the library; citation validity at or above 95% on a test set |
| 7 | **Memory and idea discussion** | P7 | P5 (half) | Entity extraction with confirm inbox, entity pages, commitments, Idea modes (Expand, Critique, Plan, Connect), Recipes |
| 8 | **Platform hardening and two-device sync** | P5 (sync half) | P6 | Android FGS and OEM behaviour tested, `onTimeout()` handled, macOS signed build keeps permissions, optional op-log sync, local MCP server on macOS |
| 9 | **Direct BLE (optional, gated)** | P8 | P0/P6 | Only if Phase 1 reports protocol 20 and firmware auto-update is off; macOS first, read-only, byte-verified |
| PL | **Public launch (separate milestone)** | P9 | PL | Legal review (blocking), Plaud partner SDK evaluation, Drive OAuth brand verification, consent UX, trademark, backend decision |

### Phase 1: Proof gates and scaffold (throwaway CLI, spikes, toolchain)

**Rationale:** The route decision, the STT choice and three platform unknowns are the highest-risk assumptions. Nothing else should be built until they resolve.
**Delivers:** Go/no-go notes per gate, a golden set, a working Gradle scaffold, and `THIRD_PARTY.md`.
**Addresses:** SYNC-01/04 viability, STT-03 provider choice, SET-01 vault approach.
**Avoids:** Pitfalls 1, 2, 3 (provenance), 6 and 12.

Gates (each needs a command-backed result, not a claim):
1. **Official Plaud OAuth route (decision gate):** a third-party OAuth client lists and downloads one audio file on the operator's account. If blocked, run the v4 web-API probe: OTP login, `/file-app/v4/recordings/all`, download one `audio` object, and confirm login does not evict the phone app. Record the region host and account sign-in type.
2. Manual import of an exported MP3 through the Android share sheet and macOS drag-drop.
3. **STT bake-off** on 5 real recordings (English, Hindi, Hinglish, 2+ speakers) across ElevenLabs, Sarvam and AssemblyAI, plus Deepgram ($200 credit) and optionally Soniox. Run `count_tokens` on a Hinglish transcript. Output: the default provider and the output-script policy.
4. Anthropic Java SDK on a real Android device (streaming, structured output, caching).
5. FTS5 trigram over Devanagari + Latin on both platforms. Also macOS Opus playback with seek and 1.5x speed (else the Concentus fallback).
6. BLE protocol probe (plaude-archiver `--probe-device`): record the protocol version and firmware. **Turn off Plaud firmware auto-update until the result is known.** This only informs Phase 9.
7. Toolchain: `temurin@21`, Android SDK, Gradle wrapper. Confirm that KSP 2.3.14 pairs with Kotlin 2.4.21.

### Phase 2: Core, vault and import

**Rationale:** The vault and state machine are the first must-have, and everything depends on the data model and segment schema.
**Delivers:**
- Data model (UUIDv7, Recording, AudioBlob, Transcript, Segment).
- SHA-256 audio store.
- `PlaudSource` with the Phase 1 winner, plus manual import and Drive-inbox.
- Empty-result alarm and reconciliation count.
- Per-recording status UI and KeyVault.
- A thin Android shell (share intent, library, player) beside the macOS app.

**Uses:** Room 3, Ktor, Media3 and ComposeMediaPlayer, Keystore/JNA.
**Implements:** `source`, `audio`, `vault` and a `jobs` skeleton. Add an optional `consent_noted` field now, since it is cheap now and costly to backfill.
**Platform note:** Prove the pipeline UI on macOS first, because it is headless-testable. Keep the Android shell thin but real, because share-sheet import and background work are where Android risk lives.

### Phase 3: Transcription

**Rationale:** Citations, search, summaries and memory all need correct segments.
**Delivers:**
- `SttProvider` interface with **one** implementation, the bake-off winner. A second ships only if the golden set shows it wins on Hinglish.
- Whole-file async upload with a persisted `remoteRef`.
- Normalizer, speaker rename, vocabulary, edit and find/replace.
- Re-transcribe with name remap, and tap-to-seek.

**Avoids:** Pitfalls 6 and 7 (long files, resume).

### Phase 4: Summaries, mind map, cost ledger

**Rationale:** This phase completes the Core Value loop. The ledger must exist from the first LLM call.
**Delivers:**
- `LlmProvider` (Claude only).
- Structured summary, action items with verbatim supporting quotes, auto title, templates and multi-tab output, Recipes.
- Interactive mind map on Compose Canvas, and export.
- Per-month spend meter with soft-cap downgrade.

**Avoids:** Pitfalls 8 and 9.

### Phase 5: Drive backup and restore (MVP boundary)

**Rationale:** Backup is "no lost audio" made real, so it precedes the beyond-Plaud features.
**Delivers:**
- `drive.file` OAuth (PKCE on Mac, `AuthorizationClient` on Android).
- Resumable upload and md5-verified state.
- Reconnect prompt on `invalid_grant`, quota warning, and restore drill.

**Avoids:** Pitfalls 5 and 11. Test that the Android and Mac OAuth clients in one Cloud project see each other's files.

### Phase 6: Search and Ask

**Rationale:** It needs the transcripts and summaries from Phases 3 and 4 to exist.
**Delivers:** FTS5, Voyage-4 embeddings (versioned per vector), RRF, per-recording and library Ask with segment-level citations, and answer-as-tab.

### Phase 7: Memory and idea discussion

**Rationale:** It needs retrieval from Phase 6 and weeks of real data. Build the confirm inbox in the same phase, or the graph fills with duplicates.
**Delivers:** MEM-01/02/03/05, IDEA-01, entity merge and split, and forget.

### Phase 8: Platform hardening and two-device sync

**Delivers:** FGS handling, an OEM test device, macOS signing, optional op-log sync, and a local MCP server (localhost only).

### Phase 9: Direct BLE (optional)

**Delivers:** A Kable port of plaude-archiver, macOS first. Kill criterion: it lists and downloads 3 recordings, byte-verified, within 3 days, or it is dropped.

### Phase Ordering Rationale

- The dependency chain is route proof, vault, segments, LLM artifacts, backup, retrieval, then memory. Search needs summaries and transcripts. Memory needs retrieval and data.
- Backup precedes search and memory because the Core Value is "no lost audio". ARCHITECTURE's note that backup could precede summaries stays an option, but only if the operator values backup over summaries.
- Phase 1 is front-loaded because three independent unknowns (ingest route, Hinglish STT, Android SDK) can each reshape later phases.
- WIP cap: Phases 1 and 2 may be open together. Do not plan Phase 4 until Phase 2 is merged and green in CI.

### Research Flags

Needs `/gsd-plan-phase --research-phase <N>`:
- **Phase 1:** Official OAuth eligibility for a third-party client is undocumented. Plaud endpoints and plan rules move monthly.
- **Phase 3:** Provider models churn and Hinglish quality is unmeasured. Limits conflict across docs (ElevenLabs 3 vs 5 GB, Deepgram 2 GB unverified).
- **Phase 7:** Entity resolution and cross-recording speaker identity (STT-08) have no verified reference design.
- **Phase 9:** BLE throughput, `gen_key` rotation and protocol 30 are all unknown.
- **PL:** This needs a lawyer, not more web research.

Standard patterns (skip research-phase):
- **Phase 2:** Room, Ktor and vault patterns are well documented.
- **Phase 4:** Claude structured outputs and caching are documented.
- **Phase 5:** Drive v3 and OAuth are well documented once the scope is set.
- **Phase 6:** FTS5 plus brute-force vectors, with about 20 lines of RRF.
- **Phase 8:** Only the Android FGS timeout simulation needs a short check.

## Reference Map

| Feature / decision | Taken from | URL |
|---|---|---|
| Official ingest route (OAuth, `list_files`, `get_file`) | Plaud MCP + CLI docs and announcement (2026-11-17) | https://docs.plaud.ai/plaud-mcp-cli/mcp.md ; https://docs.plaud.ai/plaud-mcp-cli/cli.md ; https://www.plaud.ai/blogs/news/introducing-plaud-mcp-and-cli |
| v4 web API fallback (list, detail, content/url, `-302`, `-1800907`) | Riffado source (AGPL, facts only) | https://github.com/riffado/riffado |
| Plaud 4.0 empty-200 failure | Riffado issue #373 | https://github.com/riffado/riffado/issues/373 |
| Legacy endpoints, password-login session eviction | plaud-toolkit (licence file missing) | https://github.com/sergivalverde/plaud-toolkit |
| BLE protocol 20, crypto, Ogg CRC check, delete guard | plaude-archiver (MIT) | https://github.com/roopen219/plaude-archiver |
| Job checkpoints, 10-minute chunking, MIT BLE bridge | OpenPlod (MIT; avoid inherited openplaud code) | https://github.com/RemiPelloux/OpenPlod |
| Partner SDK single-app binding, unbind | Plaud Embedded docs | https://docs.plaud.ai/plaud-embedded/device-binding-api-overview |
| Unbind deletes unsynced audio | Plaud support | https://support.plaud.ai/hc/en-us/articles/50938789884953-Unbind-device |
| Plan tiers, parity target | Plaud pricing | https://www.plaud.ai/pages/plaud-ai-plan-pricing |
| Fast Transfer deletes device copy (never-delete rule) | Plaud support | https://support.plaud.ai/hc/en-us/articles/50947269502105-Transfer-files |
| Memory inbox, user-confirmed facts | Bee | https://techcrunch.com/2026/01/12/hands-on-with-bee-amazons-latest-ai-wearable |
| Clickable mind map nodes; Critique/Debate modes | NotebookLM | https://support.google.com/notebooklm/answer/16212283 ; https://support.google.com/notebooklm/answer/16212820 |
| Recipes, scoped chat with jump-to-source, MCP | Granola | https://docs.granola.ai/help-center/getting-more-from-your-notes/chatting-with-your-meetings ; https://granola.ai/updates |
| Summary lines cite transcript lines | Notion AI Meeting Notes | https://www.notion.com/help/ai-meeting-notes |
| Saved Voices (cross-recording speakers) | Limitless | https://feedback.limitless.ai/announcements/your-limitlessrewind-round-up-saved-voices-extended-context-and-shipment-updates |
| Related panel (Heads Up) | Mem | https://help.mem.ai/features/heads-up |
| BYOK for AI and transcription | Reflect | https://reflect.app |
| Topic tracker, soundbites | Fireflies | https://fireflies.ai/features |
| Typed extraction from voice memo | Tana | https://tana.inc/docs/voice-memo |
| STT: Scribe v3 price and limits | ElevenLabs | https://elevenlabs.io/pricing/api ; https://elevenlabs.io/docs/overview/capabilities/speech-to-text |
| STT: Sarvam `codemix` | Sarvam | https://docs.sarvam.ai/api/api-guides-tutorials/models/saaras.md ; https://docs.sarvam.ai/api/pricing.md |
| STT: AssemblyAI STT-3.7 | AssemblyAI | https://www.assemblyai.com/pricing.md ; https://www.assemblyai.com/llms/models.md |
| Hinglish WER spread (vendor) | Deepgram | https://deepgram.com/learn/hinglish-voice-ai-speech-recognition |
| Wispr Flow exclusion | Wispr API and help | https://api-docs.wisprflow.ai/request_schema.md ; https://docs.wisprflow.ai/articles/7689167034-can-i-upload-audio-files-to-wispr-flow-for-transcription |
| Claude prices, caching, batch | Anthropic pricing | https://platform.claude.com/docs/en/about-claude/pricing |
| US$200 credit stops requests when exhausted | Claude support | https://support.claude.com/en/articles/17154008-monthly-api-credits-for-max-ultra-and-team-plans |
| Embeddings | Voyage | https://docs.voyageai.com/docs/pricing |
| Room 3 `@Fts5` | AndroidX | https://developer.android.com/jetpack/androidx/releases/room3 |
| `drive.file` non-sensitive; restricted scopes | Google Drive docs | https://developers.google.com/workspace/drive/api/guides/api-specific-auth |
| Testing-mode 7-day token expiry | Google Cloud | https://support.google.com/cloud/answer/15549945 |
| Android FGS limits (`dataSync` 6 h/24 h) | Android docs | https://developer.android.com/develop/background-work/services/fgs/timeout |
| KMP compatibility and versions | JetBrains / Kotlin | https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html |
| BLE on KMP | Kable | https://github.com/JuulLabs/kable |
| Plaud trademark; Play impersonation policy | Plaud ToS; Google Play | https://www.plaud.ai/pages/user-service-agreement ; https://support.google.com/googleplay/android-developer/answer/9888072 |

## Open Questions for Phase 1

1. Can a **third-party OAuth client** (not Plaud's own MCP/CLI) obtain tokens and call `list_files`/`get_file` on the operator's account? Is it the beta or waitlist route, and what are the rate limits and region (the MCP server is US-hosted)?
2. Does the official API work on the free **Starter** plan, with cloud sync and no storage cap? Does `get_file` return original audio or only transcoded audio, and in what format (Opus/Ogg, MP3)?
3. Are **highlight markers** exposed by either cloud route? SYNC-03 needs them.
4. What are the operator's **account sign-in type** (email vs Google/Apple), **API region** and Plaud app version (4.x migrated or not)?
5. If the fallback is needed, does OTP login evict the phone app session? Does the cookie-capture path work on Android?
6. What **protocol version and firmware** does the Note Pro report? Is firmware auto-update now off?
7. Which STT provider wins the Hinglish golden set, and what **output-script policy** (Devanagari, romanised, or mixed) does it dictate for search and summaries?
8. What is the real **token count** of a 1-hour Hinglish transcript (estimates range from about 13K to 50K), and the real Plaud file size per hour (about 14.4 MB/h Opus per the BLE doc)?
9. Does the Anthropic Java SDK run on Android (OkHttp, streaming, structured output, caching)?
10. Does ComposeMediaPlayer play Ogg/Opus on macOS with seek and 2x speed, or is the Concentus fallback required?
11. Does KSP 2.3.14 pair with Kotlin 2.4.21 and Room 3.0.3, and is Compose Multiplatform 1.13.0 stable on day zero?
12. Does Drive `drive.file` content created by the Android OAuth client appear to the macOS client in one Cloud project? Does "In production, unverified" avoid the 7-day expiry?

## Confidence Assessment

| Area | Confidence | Notes |
|------|------------|-------|
| Stack | MEDIUM-HIGH | Versions and prices were read from vendor pages and GitHub the same day. Hinglish quality, Android SDK runtime, macOS Opus playback and KSP pairing are unverified. |
| Features | MEDIUM | Plaud and competitor features come from vendor docs and press. Plaud's agent and memory rollout is phased and thinly documented. |
| Architecture | MEDIUM | Device-access facts were read from repo source (HIGH), but the file missed the official route (now adjudicated). Throughput, `gen_key` behaviour and OTP session eviction are UNVERIFIED. |
| Pitfalls | MEDIUM | Platform limits are HIGH. Legal items are LOW to MEDIUM and are not legal advice. Several Plaud help pages returned 403, so those claims rest on search snippets. |

**Overall confidence:** MEDIUM. This is strong enough to start Phase 1. The ingest route and STT choice are explicitly gated, not assumed.

### Gaps to Address

- **Official API third-party eligibility** is undocumented. Resolve it in Phase 1 gate 1; the fallback and manual import keep the plan alive either way.
- **Plaud consumer ToS reverse-engineering clause** was not visible in the fetched text, and MCP use by a third-party app is not documented. Personal use is low risk, and a lawyer reads the full text before PL.
- **Token and cost figures disagree** between files (13K vs 20K tokens per hour). Replace them with measured numbers from the Phase 1 `count_tokens` run and the Phase 4 ledger.
- **BLE unknowns** (throughput, `gen_key` rotation, protocol 30, Android background) matter only if Phase 9 is opened.
- **Embedding provider choice** (Voyage vs Gemini vs OpenAI) is recommended, not tested on Hinglish. Check retrieval quality in Phase 6.
- **Speaker identity across recordings (STT-08)** has no proven provider or local-model path. It needs its own research before it is scheduled.
- **Consent and data-protection law** (India DPDP, GDPR, US all-party states) for public launch is out of v1 and is a PL legal gate.

## Sources

### Primary (HIGH confidence)
- Vendor docs and pricing pages (ElevenLabs, Sarvam, AssemblyAI, Deepgram, Groq, Voyage, Anthropic, Google Drive and OAuth, Android, Kotlin/JetBrains), all checked 2026-12-01. Full URL lists are in STACK.md and PITFALLS.md.
- GitHub releases and source for riffado, plaude-archiver, OpenPlod, plaud-toolkit, Kable and Plaud-AI/plaud-sdk-public.
- Plaud MCP/CLI docs and the orchestrator's own source verification (2026-12-01).

### Secondary (MEDIUM confidence)
- Plaud plan, support and legal pages (several returned 403, so snippet-only), and competitor vendor docs and press (Granola, Notion, NotebookLM, Bee, Mem, Fireflies).
- Deepgram's Hinglish WER article (vendor) and the ServiceNow code-switching benchmark (not Hindi pairs).

### Tertiary (LOW confidence)
- Soniox Hindi WER claims, eesel.ai Voxtral pricing, the sonix.ai Plaud export claim and OpenAI community threads. These need validation or are not relied on.

---
*Research completed: 2026-12-01*
*Ready for roadmap: yes*
