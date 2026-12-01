# Architecture Research

**Domain:** Local-first, BYOK companion app for a voice recorder (Plaud Note Pro). Android and macOS, no backend in v1.
**Researched:** 2026-12-01
**Confidence:** MEDIUM overall. Device access facts are HIGH because they come from reading repo source on 2026-12-01. Plaud plan/ToS facts are MEDIUM. Throughput figures are LOW.

> Confidence tags in this file: **HIGH** = read in a primary source (repo source code, official docs) today. **MEDIUM** = official marketing or support page, or a single secondary source. **LOW / UNVERIFIED** = inference or estimate. No research-cache seam was used; tiers were assigned by hand using that rule.

---

## 0. The deciding question: how do recordings get off the Plaud Note Pro?

### 0.1 Repo verification (checked 2026-12-01 via `gh api` and a shallow clone)

| Repo | Exists | Stars | Last commit | Language | Licence, as written | Can we reuse code commercially? |
|---|---|---|---|---|---|---|
| [riffado/riffado](https://github.com/riffado/riffado) (formerly OpenPlaud, renamed May 2026 per README) | yes | 464 | 2026-11-24 | TypeScript (Next.js, Docker) | `LICENSE`: "GNU AFFERO GENERAL PUBLIC LICENSE Version 3" | **No copying.** AGPL-3.0 would force our app open-source. Read it only for interoperability facts (endpoints, status codes) and write our own code. |
| [riffado/connector](https://github.com/riffado/connector) (browser extension) | yes | 10 | pushed 2026-11-21 | - | AGPL-3.0 (GitHub API) | Same as above. |
| [sergivalverde/plaud-toolkit](https://github.com/sergivalverde/plaud-toolkit) | yes | 48 | 2026-08-19 | TypeScript | **No LICENSE file in the repo** (GitHub reports `license: null`). README `## License` section says "MIT"; `packages/obsidian/package.json` says `"license": "MIT"`. | Probably MIT, but the full licence text is missing. Treat it as reference only, or ask the author to add a LICENSE file. It also uses the **legacy** endpoints, which break for accounts migrated to Plaud 4.0 (§0.2A). |
| [roopen219/plaude-archiver](https://github.com/roopen219/plaude-archiver) | yes | 25 | 2026-11-03 | Swift (+ Python scripts) | `LICENSE`: "MIT License, Copyright (c) 2026 roopen219" | **Yes, with attribution.** Its protocol write-up `PLAUD_NOTE_PRO_PROTOCOL.md` and `Crypto.swift` / `Protocol.swift` / `BLE.swift` are the best BLE reference that exists. |
| [RemiPelloux/OpenPlod](https://github.com/RemiPelloux/OpenPlod) | yes | 47 | 2026-11-15 (v1.1.0) | TypeScript + Rust (Tauri, `btleplug`) | `LICENSE`: MIT, "Copyright (c) 2026 Remi Pelloux and OpenPlod contributors". `LICENSING.md`: MIT covers only original OpenPlod contributions. Code inherited from `jddavenportOpen/openplaud` has a **provenance gap**: "no standalone license file was available". | Its own code is reusable under MIT. Avoid the inherited openplaud parts. Its design is useful prior art: job checkpoints, 10-minute chunking, citations. |
| [Plaud-AI/plaud-sdk-public](https://github.com/Plaud-AI/plaud-sdk-public) (official) | yes | 20 | 2026-10-20 | Swift / Kotlin sample apps | Apache-2.0 for repo materials, **plus an exception**: "The Plaud SDK binaries included in the `sdk/` directory ... are proprietary and distributed under a separate license." | Sample code yes; SDK binaries only under a partner agreement. |

### 0.2 Route-by-route findings

#### A. Plaud cloud API (unofficial; used by Riffado, plaud-toolkit, `plaud_cloud_pull.py`)

**How it works (HIGH; from source):**
- **Regional API hosts.** `https://api.plaud.ai` (global), `https://api-euc1.plaud.ai` (EU), `https://api-apse1.plaud.ai` (APAC), `https://api.plaud.cn` (China). If you call the wrong region, the response is `status: -302` and `data.domains.api` names the right host, which the client follows. Sources: `riffado/src/lib/plaud/servers.ts`; `plaud-toolkit/packages/core/src/client.ts` (handling of -302). For an India-based account, expect global or APAC; follow the redirect.
- **Auth, three options, best first:**
  1. **Email OTP.** `POST /auth/otp-send-code`, then `POST /auth/otp-login {code, token}`. This returns a user token (UT), a `refresh_token` and expiries. `POST /auth/refresh-user-token` (Bearer = refresh token) issues new UTs. Plaud "rotates the refresh token but keeps the old one valid, and never extends the session past its original end". Source: `riffado/src/lib/plaud/auth.ts` lines 112-245.
  2. **Captured web session.** Copy the `pld_ut` cookie from `web.plaud.ai`. The UT lasts about 24 h. With the refresh token (Riffado Connector >=0.2.4) the session lasts up to 30 days. Source: `riffado/content/docs/guides/connect-plaud-account.mdx`. plaude-archiver captures the cookie with a WKWebView login window (`PlaudeArchiver/LoginWindow.swift`).
  3. **Password login.** `POST /auth/access-token` (form-encoded). **Pitfall:** "Every password login mints a NEW Plaud session ... and the backend evicts older sessions for the account - which logs the phone app out." Source: `plaud-toolkit/packages/core/src/auth.ts` header comment. The same file says tokens last "~30 days".
  - **Do not use workspace tokens (WT)** (`ut_ref`/`wid` claims, about 24 h). They cannot be refreshed. Source: `riffado/src/lib/plaud/auth.ts` `isPlaudWorkspaceToken`.
  - **Google/Apple sign-in accounts get zero recordings from the email-OTP flow**, because they are a different identity on Plaud's side (Riffado issue #65). They need cookie capture. Google blocks OAuth inside embedded WebViews, so this is harder on Android (LOW, inference).
- **Endpoints, Plaud 4.0 API (current):**
  - List: `GET /file-app/v4/recordings/all?sort_by=created&sort_order=desc&page_size=N&cursor=...`, which returns `data.items[]` and `data.next_cursor` (`riffado/src/lib/plaud/client.ts:494`). The app itself uses `GET /file-app/v4/app/sync/version/file?cursor=&limit=50` (`plaude-archiver/PLAUD_NOTE_PRO_PROTOCOL.md` §Cloud API).
  - Detail: `GET /file-app/v4/files/detail/{file_id}`. The `objects[]` array holds `object_type` values `audio`, `audio_transcoded`, `TRANSCRIPT` and `SUMMARY`.
  - Download URL: `POST /file-app/v4/files/content/url {content_ids:[...]}`, which returns `data.url_map`: presigned URLs (S3-style; `plaud-prod.s3.amazonaws.com` appears in Riffado tests).
  - IDs: v4 file IDs are `f_...`, or `of_<legacyId>` for files from before the migration (`riffado/src/lib/plaud/v4.ts`).
  - Legacy `/file/simple/web`, `/file/detail/{id}`, `/file/temp-url/{id}?is_opus=` and `/file/download/{id}` now return `status -1800907 "Account migrated to 4.0"` for migrated accounts (`v4.ts:15`). **Plaud has already broken this API once in 2026.** plaud-toolkit still uses the legacy paths.
  - Some responses carry `x-encrypt-response: 1` and a Fernet-encrypted body. The key is hard-coded in the app (published in `PLAUD_NOTE_PRO_PROTOCOL.md`).
  - A browser-like `User-Agent` is required. Node's default UA gets a 403 (`plaud-toolkit/packages/core/src/types.ts:29`; Riffado regression test `132-plaud-user-agent`).
- **Does the device still need the Plaud app?** Yes. The recorder only reaches Plaud's cloud through the Plaud phone app, which syncs over BLE/Wi-Fi and uploads, or through the device's own "Sync in idle" Wi-Fi upload (`plaude-archiver/README.md` and `DEVICE_OPERATIONS.md` mention `setWebsocket*` device-side upload). The cloud route therefore keeps the Plaud app as the "sync pipe". The operator's success metric explicitly allows that ("except, at most, syncing"). Whether a Note Pro can upload with no phone involved is **UNVERIFIED**.
- **Free without a subscription?** MEDIUM. Every device includes a free Starter plan: 300 transcription minutes a month ([ca.plaud.ai pricing](https://ca.plaud.ai/pages/plaud-ai-plan-pricing); Pro CAD 19.99/mo, Unlimited CAD 39.99/mo). Plaud's FAQ (via search snippet; the page returned 403 to direct fetch) says that when minutes run out you can still manage files and use Private Cloud Sync. Pricing tables do not clearly say whether Starter includes "Unlimited Cloud Storage". **UNVERIFIED for unlimited storage.** Upload itself does not use transcription minutes. Confirm in the operator's Plaud app in Phase 1.
- **ToS risk:** MEDIUM. Plaud's commercial terms forbid reverse engineering the Services ([commercial ToS](https://www.plaud.ai/pages/commercial-terms-of-service)). The APP user agreement forbids bypassing the app's security through reverse engineering ([business-gamma.plaud.ai/terms/user](https://business-gamma.plaud.ai/terms/user)). No clause on automated access was found. Calling the same web API that `web.plaud.ai` uses, with the user's own token, for the user's own data is the lowest-risk unofficial route. Riffado (464 stars, a hosted product) does exactly this and has not been shut down as of 2026-11-24. For a *public launch*, this is a business risk: the API can change or be blocked without notice.

#### B. Direct BLE (plaude-archiver, OpenPlod)

**Protocol (HIGH; `plaude-archiver/PLAUD_NOTE_PRO_PROTOCOL.md`, reverse-engineered from Plaud Android APK v4.0.2):**
- **GATT and framing.** Service `0x1910`. Notify `0x2BB0`, write `0x2BB1`. Tinnotech SDK framing `[0x01][cmd u16 LE][params]`. Data packets: `[0x02][session u32][offset u32][len u8][bytes]`.
- **Bind token = the Plaud `user_id`, right-padded to 32 characters.** The device is bound to the **account**, not to an app. Any app holding that account's identity can talk to it, including the official Plaud app.
- **Protocol 20 unlock (the firmware 1.0.0 Note Pro, tested end to end 2026-10-23):**
  1. The app sends the static serial signature (`0xFE10`).
  2. The device returns an RSA-wrapped session secret (`0xFE12`).
  3. The app unwraps it with the user's RSA-2048 private key.
  4. Every packet after that is ChaCha20-Poly1305.
- **Recordings are end-to-end encrypted on the device.** Each file is a `PLAUD.AI` header with an RSA-wrapped content key, then plain ChaCha20 (no auth tag). That is why plaude-archiver checks Ogg page CRCs for integrity.
- **Audio format.** Opus, 16 kHz, 20 ms frames, **32 kbit/s, about 14.4 MB per hour** (computed: 4 KB/s x 3600).
- **The "one-time key fetch" comes from Plaud's cloud, with the user's own login:**
  - `POST /device-app/device/sn-sign {"sns":[serial]}` returns a static 256-byte signature. A refetch 3 h later returned the same bytes.
  - `POST /device-app/e2ee/gen_key {}` returns the user's RSA-2048 key pair.
  - After that, "it never touches Plaud's servers again" (README). Unknown: whether `gen_key` mints a *new* pair on every call ("I don't know", protocol doc). **Call it once and store the result. Never call it repeatedly** (risk of breaking decryption of files wrapped to the old key; UNVERIFIED).
- **Protocol 30 blocker.** Newer devices and firmware (Plaud One for certain) use ECDH P-256 with cloud-signed challenges (`/device-app/auth/verify-device`, `/device-app/auth/sign-auth`, `user-safe-key`). Neither repo implements it. **If Plaud pushes a firmware update that moves the Note Pro to protocol 30, direct BLE stops working until someone reverse-engineers it again.** The firmware also "probably" verifies the serial signature, so the cloud key fetch cannot be avoided.
- **Android.** OpenPlod's Android companion has "Direct encrypted Bluetooth listing, download, playable Opus and source retention verified on the Note Pro above" (one unit, protocol 20). Android background/boot recovery is "Not verified" (`OpenPlod/docs/supported-devices.md`). Its first-time identity came from an already-authorized Mac. An "account-free first authorization" is "Not implemented".
- **Conflict with the Plaud app.** A BLE peripheral talks to one central at a time: "make sure the Plaud phone app is not connected to it. A connected device does not advertise" (plaude-archiver README Troubleshooting). There is no *pairing* conflict, because both use the same account bind token. There *is* a radio-contention conflict: our app and the Plaud app must take turns. Pulling over BLE does not delete files unless you ask. Whether the Plaud app later re-syncs the same files to the cloud is fine either way.
- **Speed. UNVERIFIED.** Neither repo publishes a throughput figure. Plaud's SDK README says Wi-Fi fast transfer is "~10x faster than BLE". Estimate: about 20-60 KB/s over BLE, so **4-12 minutes per recorded hour** (LOW). The Wi-Fi fast-transfer protocol (`IWifiAgent`) is **not traced** by anyone ("I did not trace that protocol").

#### C. Official Plaud SDK / "Plaud Embedded" partner programme

**Findings (HIGH; [docs.plaud.ai/plaud-embedded](https://docs.plaud.ai/plaud-embedded), [device-binding overview](https://docs.plaud.ai/plaud-embedded/device-binding-api-overview), [android-starter-app](https://docs.plaud.ai/plaud-embedded/android-starter-app), plaud-sdk-public README):**
- **What it gives.** BLE scan, pair and auto-reconnect; file list and export; Wi-Fi fast transfer; OTA; iBeacon wake on iOS; a Transcription API (`POST /open/partner/ai/transcriptions/`).
- **Platforms: iOS 14+ and Android 5.0+ only.** **No macOS SDK.** The binaries are arm64 only, with no simulator or emulator support.
- **Eligibility and price.** You apply at `dev.plaud.ai/contact`; the docs give no eligibility criteria. The programme is described as "completely free". The free tier is "300 free transcription hours and 50 free connected devices per client". Users "don't need a Plaud App subscription".
- **The binding rule:** "Each of your users' unique Plaud devices can only be bound to one app", tied to your Partner Token. "You will not be able to bind your Plaud device to another app (or the Plaud App) before unbinding." Unbinding is `POST /sdk/unbind` plus a BLE depair. **This locks the official Plaud app out of the device.** It also means every partner app owns the device encryption, so recordings decrypt only with "a valid User Token by your application".
- **It needs a backend.** `USER_ACCESS_TOKEN` comes from "Your backend calls `POST /open/partner/users/access-token`". That conflicts with "no backend in v1".
- **Verdict.** Reject for v1: no macOS, a partner gate, a backend requirement, and a lock-out of the Plaud app. **Revisit at the public launch.** It is the only ToS-clean route for a commercial product, and its free 300 h of transcription is attractive.

#### D. Manual export / share-sheet import

- The Plaud app exports original audio as MP3 or WAV (app). Plaud Web exports MP3 only ([support: Export files](https://support.plaud.ai/hc/en-us/articles/50835453223705-Export-files), MEDIUM). Export is reportedly free regardless of plan (secondary source, [sonix.ai](https://sonix.ai/ai/transcribe-plaud-note-recordings-without-subscription/), LOW).
- **Zero ToS risk and zero protocol risk.** It is also the generic "import any audio file" feature (phone recordings, Zoom exports), and that has value on its own.
- **Implementation.**
  - Android: `ACTION_SEND` / `ACTION_SEND_MULTIPLE` intent filter for `audio/*`.
  - macOS: drag-and-drop, File > Import, and an optional watched folder.
  - Both: a watched Google Drive "Inbox" folder, so a share-to-Drive from any device lands in the app.

### 0.3 Recommendation

| Role | Route | Why |
|---|---|---|
| **Primary (v1)** | **A. Plaud cloud API, v4 endpoints, email-OTP + refresh-token auth** | Plain HTTPS. Works identically on Android and macOS from the shared core, with no BLE contention, no firmware risk and no foreground-service fights. The Plaud app keeps doing the device-to-cloud sync, which the success metric allows. The recording backlog arrives with zero device interaction. Riffado has proven this route for a year across 464+ users. |
| **Always-on fallback** | **D. Manual / share / Drive-inbox import** | Zero risk. Ships in the same phase as A, so core value holds even if Plaud blocks A tomorrow. |
| **Experimental second source (later phase)** | **B. Direct BLE, macOS first, by porting plaude-archiver (MIT)** | Removes the Plaud cloud entirely: raw audio, works offline. Gated on (1) the operator's Note Pro reporting **protocol 20** in the Phase-1 probe and (2) auto-update for Note Pro firmware being off. Android BLE comes after macOS. |
| **Rejected for v1, revisit at launch** | **C. Plaud Embedded SDK** | No macOS, partner gate, backend needed, locks out the Plaud app. It is the right legal basis for a commercial public launch. |

**All three sources produce the same thing:** `ImportedAudio{sourceKind, sourceId, bytes|uri, recordedAt, durationHint, deviceSerial?}`. They are deduplicated on `(sourceKind, sourceId)` and on an audio content hash. Plaud cloud `file_id` and the BLE session id (the start time in Unix seconds) must map to one Recording. Match on `start_time` +/-2 s plus serial (MEDIUM; both carry start time per the protocol doc).

**Phase-1 de-risk checklist (the riskiest assumption):**
1. Email-OTP login against the operator's account from a throwaway CLI. Then list via `/file-app/v4/recordings/all` and download one `audio` object. Record the region host and the account type (email vs Google/Apple).
2. **Check that the OTP login does not log the phone app out** (plaud-toolkit warns password login does). If it does, cookie capture becomes the auth method.
3. Read the plan screen in the Plaud app: confirm cloud sync works on Starter, and whether any storage cap applies.
4. Run plaude-archiver `--probe-device` on the Mac and record the protocol version and firmware. That one number decides whether route B is viable. **Turn off firmware auto-update in the Plaud app until then.**
5. Import an exported MP3 through the share sheet on Android.

---

## Standard Architecture

### System Overview

```
+---------------------------- UI (per platform shell) -----------------------------+
| Library | Recording (player+transcript+summary+mindmap) | Ask | Memory | Settings |
+-------------------------------+--------------------------------------------------+
                                | observes state / issues commands
+-------------------------------+---- Shared core (one codebase) -----------------+
|  Sources                Pipeline                     Knowledge                   |
| +--------------+     +--------------------+      +----------------------+        |
| | PlaudCloud   |--+  | JobQueue (durable) |      | Search (FTS + vector)|        |
| | FileImport   |--┼->|  + normalize audio |----->| Ask (RAG + citations)|        |
| | PlaudBLE*    |--+  |  + STT (providers) |      | Memory graph         |        |
| +--------------+     |  + LLM tasks       |      +----------------------+        |
|                      |  + embed           |                                      |
|                      |  + extract entities|      +----------------------+        |
|                      +--------------------+      | Sync/Backup (Drive)  |        |
|  +-----------+ +--------------+ +--------------+ +----------------------+        |
|  | KeyVault  | | SttProvider* | | LlmProvider* |   *pluggable, several impls      |
|  +-----------+ +--------------+ +--------------+                                 |
+----------------------------------------------------------------------------------+
|  Storage: SQLite (metadata, transcripts, FTS5, vectors as BLOBs) + AudioStore     |
|  (content-addressed files in app dir) + platform keystore (Keychain/Keystore)     |
+----------------------------------------------------------------------------------+
        | HTTPS (BYOK)                 | HTTPS (user token)          | Drive API
   STT / LLM / embedding APIs     Plaud cloud (unofficial)     user's Google Drive
```

### Component Responsibilities

| Component | Responsibility | Typical implementation |
|---|---|---|
| `source/plaudcloud` | Login (OTP + refresh), region redirect, list via v4 cursor, download audio, watermark (last seen `created`) | Ktor/OkHttp client. Tokens in KeyVault. Polled on app open plus a periodic background job (every 30-60 min). Rate-limited (Riffado caps sync per minute: `sync-rate-limit.ts`). |
| `source/fileimport` | Share sheet, drag-drop, watched Drive inbox folder | Platform entry points call one core `importFile()` |
| `source/plaudble` (later) | Scan, unlock (protocol 20), list, resumable pull, decrypt, Ogg CRC verify | Port of plaude-archiver `Protocol.swift`/`Crypto.swift`/`BLE.swift` (MIT). Kable for KMP BLE (Android + macOS targets, Apache-2.0, [JuulLabs/kable](https://github.com/JuulLabs/kable)). |
| `audio` | Content-addressed store (`sha256.ext`), transcode to the format each provider wants, duration probe, split into chunks | Store the original untouched. Make derived copies on demand and delete them freely. |
| `jobs` | Durable queue, DAG of steps per recording, retries with backoff, leases, idempotency | One SQLite table (see Data model). A worker loop in core, woken by WorkManager on Android and by an in-process timer on macOS. |
| `stt` | `SttProvider` implementations (Deepgram, AssemblyAI, ElevenLabs Scribe, OpenAI/Groq Whisper, local whisper) normalize output to `Transcript{segments, words, speakers, language}` | Async/URL-upload APIs for long files. Chunk only where the provider has a size cap. |
| `llm` | `LlmProvider` implementations (Claude first). Task runners for summary, action items, title, template, mind map, entities and chat. Prompt caching. Structured outputs. | Anthropic Java SDK on JVM targets, or plain HTTP from KMP common code (decided in STACK) |
| `search` | Chunking, embeddings, hybrid retrieval (BM25 + cosine + recency) | SQLite FTS5 plus brute-force cosine over float32 BLOBs |
| `ask` | RAG over one recording or the whole library, with citations back to segment and timestamp | Claude citations on custom-content documents (one block per segment) |
| `memory` | Entities (people, projects, topics), aliases, mentions, recurring facts, cross-recording timeline | LLM extraction per recording, deterministic merge, user-editable |
| `sync` | Back up to Drive (audio + artifacts) and replicate between Mac and Android | Drive REST, `drive.file` scope, per-device op logs |
| `vault` | API keys, Plaud tokens, Drive OAuth tokens | Android Keystore-backed encrypted prefs; macOS Keychain |

## Recommended Project Structure

The language/stack choice is STACK.md's call. The layout below assumes Kotlin Multiplatform with a `commonMain` core. The module boundaries hold for any shared-core stack.

```
core/                       # shared logic, no UI, no platform APIs except via expect/actual
+-- model/                  # entities + IDs (UUIDv7), pure data
+-- db/                     # schema, migrations, DAOs (SQLDelight or Room-KMP)
+-- audio/                  # AudioStore, probe, chunker (calls platform ffmpeg/MediaCodec via expect)
+-- source/
|   +-- plaudcloud/         # auth, v4 client, sync watermark
|   +-- fileimport/
|   +-- plaudble/           # later phase; protocol + crypto in common, radio via Kable
+-- jobs/                   # queue, DAG definitions, worker, retry policy
+-- stt/                    # SttProvider + one file per provider + normalizer
+-- llm/                    # LlmProvider + providers + tasks/ (summary, mindmap, entities, chat) + prompts/
+-- search/                 # chunker, embedder, hybrid retriever
+-- memory/                 # entity extraction merge, graph queries
+-- sync/                   # Drive client, op log, conflict rules
+-- vault/                  # expect KeyVault
androidApp/                 # Compose UI, WorkManager wiring, share intent, FGS for BLE
macApp/                     # UI shell, menu-bar agent, login item, drag-drop
tools/plaud-probe/          # Phase-1 CLI: cloud login/list/download + BLE probe (throwaway)
```

### Structure Rationale

- **`source/` per route.** Route A can be blocked at any time, and swapping routes must never touch the pipeline. The pipeline sees only `ImportedAudio`.
- **`stt/` and `llm/`** are the only day-one interfaces, because PROJECT.md requires several providers.
- **`jobs/`** holds retry, lease and idempotency logic, written once.

## Architectural Patterns

### Pattern 1: Artifact pipeline as a per-recording DAG over a durable job table

**What:** Every recording moves through idempotent steps. Each step reads immutable inputs and writes one versioned artifact. The steps:

```
import -> normalize -> stt -> [title, summary, actions, mindmap, chunks+embed, entities] -> memory-merge -> backup
```

The fan-out steps run in parallel once `stt` finishes.

**When:** Always. Long files, flaky mobile networks, process death on Android, and two devices all demand it.

**Trade-offs:** More tables than "call the API in a coroutine". In exchange, nothing is lost and nothing is paid for twice.

```kotlin
// one row per (recording, step, inputHash): re-enqueue is a no-op if done
data class Job(
  val id: Uuid, val recordingId: Uuid, val kind: JobKind,       // STT, SUMMARY, EMBED...
  val inputHash: String,            // hash(transcriptVersion, promptVersion, model, provider)
  val state: JobState,              // QUEUED, RUNNING, WAITING_REMOTE, DONE, FAILED, BLOCKED
  val attempt: Int, val nextRunAt: Instant,
  val leaseOwner: String?, val leaseUntil: Instant?,            // deviceId; expires on crash
  val remoteRef: String?,           // provider job id for async STT -> poll, never resubmit
  val error: String?
)
```

Retry policy: exponential backoff (30 s -> 6 h), max 6 attempts for transient errors (429, 5xx, network). Auth and quota errors (401, 402, 403) go **straight to BLOCKED** with a user-facing fix, never a retry loop. `remoteRef` matters: an async STT job submitted before a crash is *polled*, not resubmitted, so the provider is not billed twice. OpenPlod does the same with per-chunk checkpoints ("a restart resumes after the last finished chunk"; `OpenPlod/CHANGELOG.md` AI-08).

### Pattern 2: Long-audio STT: prefer whole-file async, chunk only when forced

**What:** The rules, in order:
1. If the provider accepts large files or URLs asynchronously (Deepgram, AssemblyAI, ElevenLabs Scribe; limits are STT-researcher territory), upload the whole file once and poll. **This keeps speaker labels consistent across the whole recording.**
2. If the provider has a size cap (the Whisper family), split into **10-minute chunks with overlap** (OpenPlod's choice: "overlapping 10-minute chunks. Their timestamps are offset to the full recording and the overlap is merged"). Checkpoint each chunk. Speaker identity across chunks is then lost, so mark such transcripts `diarization=chunk-local` and let the LLM pass or the user relabel.
3. Normalize every provider's output into `Segment{startMs, endMs, speakerId, text, words[]}` before storing it. Downstream code never sees provider JSON. Keep the raw response as a blob for re-parsing.

**Trade-offs:** Uploading a 1-hour file (14-60 MB) from Android on mobile data is slow. Use a WorkManager network constraint ("unmetered" optional, user setting).

### Pattern 3: Transcript-as-cached-prefix for every LLM task

**What:** For one recording, build a stable prefix: `[system prompt (frozen)] + [transcript rendered once, deterministic]`. Put `cache_control` on the transcript block. Summary, action items, mind map, entities, title and the first chat turns then all read the same cache. Facts: cache writes cost 1.25x (5-minute TTL) or 2x (1 h); reads cost about 0.1x, and 0.05x on Claude Opus 5.5 ($0.20/MTok). The minimum cacheable prefix is model-dependent (512 tokens on the newest models). Source: Anthropic prompt-caching guide (claude-api skill reference, cached 2026-11-03), HIGH.

**Rule:** Run the fan-out LLM steps for a recording **back to back within 5 minutes** (the scheduler groups them). Then the default TTL suffices and the 1 h write premium is never paid. Use Message Batches (50% off) for **backfill** of an old library, never for fresh recordings.

**Rough cost (LOW, estimate).** A 1-hour meeting is about 9-10k words, about 13k tokens. Five tasks with one cache write plus four reads on Opus 5.5 come to well under US$0.15 per recording. Hundreds of recordings a month fit easily in US$200. Track per-job token usage in `llm_call` rows so this becomes a measured number.

### Pattern 4: Citations that land on a timestamp

**What:** For Ask, pass retrieved segments to Claude as a `document` with `source.type = "content"`. Make one text block per segment, prefixed with a stable segment id, and set `citations: {enabled: true}`. Returned `content_block_location` indices map back to `Segment.id`, and from there to `recordingId + startMs`, so tapping a citation seeks the player. Do not ask the model to print ids in free text: that is unverifiable. Citations are **incompatible with structured outputs** (400), so Ask uses plain text plus citations, while summary/mind map/entities use structured outputs. (HIGH; claude-api skill reference.)

### Pattern 5: Sync = immutable files + small mutable metadata + per-device op log on Drive

**What:** Each device is a full replica with its own SQLite. Drive is both the **backup** and the **sync medium**:

```
MarkX Recall/                                   (created by the app -> drive.file scope suffices)
  recordings/2026-12-01 1430 Weekly sync [01J...]/
     audio.ogg                                  immutable, content-hash named in meta
     transcript.v1.json, transcript.v2.json     immutable versions (re-transcribe = new version)
     summary.v1.md, mindmap.v1.json, ...          immutable versions, human-readable
     meta.json                                  mutable: title, tags, speaker names, folder, deleted
  .sync/<deviceId>/ops-<seq>.jsonl              append-only op log, one writer per file
  .sync/claims/<recordingId>.<step>.json        processing lease: {deviceId, until}
  inbox/                                        drop zone for manual imports from anywhere
```

- **Conflicts.** Artifacts never conflict, because they are new versions; the "current" pointer is a metadata field. Metadata fields merge **per field, last-writer-wins on a hybrid logical clock** (HLC = wall time + counter + deviceId). Example: a rename on Android and a tag on Mac both survive. The only true conflict is the same field edited on both devices offline; LWW is acceptable for one user.
- **Deletes** are tombstones in the op log, kept for 90 days, never hard deletes.
- **No double billing.** Before running STT/LLM on a recording, a device writes `claims/<rec>.<step>.json` with a 30-minute lease, re-reads it, and proceeds only if it still owns the claim. The other device sees the claim or the finished artifact and skips the work. This is not a perfect lock, because Drive has no compare-and-swap. A rare race costs one duplicate STT bill, which is acceptable. Default policy: **the device that imported a recording processes it.**
- **Polling.** Use Drive `changes.list` with a saved page token on app open and on the periodic job. No push channel (those need a public webhook, i.e. a backend).
- **Why not CRDT libraries or a sync service:** the data is single-user, write-rarely metadata. An op log plus LWW is about 300 lines and debuggable by opening Drive.
- **Upgrade path to a backend:** the op log *is* the replication protocol. A future server replaces `.sync/` with an endpoint that accepts the same ops. UUIDv7 ids and HLC timestamps already make every row globally mergeable.

### Pattern 6: Hybrid retrieval with a brute-force vector scan

**What:**
- Chunk transcripts by speaker turn, about 200-400 tokens, never crossing a segment boundary, so citations stay exact. Also index summaries and entity cards as their own chunks.
- Retrieval = SQLite FTS5 BM25 top-50 U cosine top-50 over embeddings -> reciprocal-rank fusion -> optional recency boost -> top 15-30 chunks to the LLM.
- Vectors are float32 BLOBs in SQLite, **scanned brute-force in memory**. `ponytail:` 50k chunks x 384-768 dims is 75-150 MB and a few ms per scan on a phone. Add an ANN index (sqlite-vec / HNSW) only above about 200k chunks.
- **Embeddings must be multilingual** (Hindi, Hinglish, English). Anthropic has no embeddings endpoint, so this is a separate BYOK or on-device choice for STACK.md. Store `embedding_model` per vector and re-embed on model change (a job kind).

### Pattern 7: Memory graph as extracted facts with provenance

**What:**
- Per recording, an LLM pass with structured output returns `entities[{type: person|project|org|topic|place, name, aliases[], evidenceSegmentIds[]}]` and `facts[{subject, predicate, object, segmentId, confidence}]`.
- A deterministic merge links names to existing `Entity` rows: exact or alias match first, then an LLM disambiguation only for ambiguous candidates, and the user can merge or split.
- Every `Memory`/fact keeps `segmentId` provenance, so "Memory" answers are citable like Ask answers.
- Long-term memory = entity cards (an LLM-regenerated summary per entity, recomputed when new mentions arrive), plus the raw mention timeline.
- No graph database: two tables, `entity` and `mention`, plus `edge`, in SQLite.

## Data Model (sketch)

All ids are UUIDv7. Every mutable row carries `updatedHlc` and `deletedAt`. Text artifacts are stored in SQLite and mirrored to Drive as files.

| Entity | Key fields | Notes |
|---|---|---|
| **Recording** | id, title, recordedAt, durationMs, sourceKind (PLAUD_CLOUD/FILE/PLAUD_BLE), sourceId, deviceSerial?, audioHash, audioMime, languageHint, folderId?, tags[], currentTranscriptId?, status | Unique (sourceKind, sourceId); dedupe also by audioHash |
| **AudioBlob** | hash (PK), sizeBytes, mime, localPath?, driveFileId?, isOriginal | Content-addressed; a local file can be evicted when it is on Drive (stream back on demand) |
| **Transcript** | id, recordingId, version, provider, model, language(s), diarizationMode (whole/chunk-local/none), rawBlobRef, createdAt | Immutable; re-run = new version |
| **Segment** | id, transcriptId, idx, startMs, endMs, speakerId?, text, words (json: [{w, s, e, conf}]) | Citation target. FTS5 virtual table over text. |
| **Speaker** | id, recordingId, label ("S1"), entityId? (-> person), displayName? | Per recording; linking to a person entity carries the name across recordings |
| **Summary** | id, recordingId, transcriptId, templateId, kind (summary/actions/title/custom), contentMd, structured (json), llmCallId | Versioned by (transcriptId, templateId, promptVersion) |
| **ActionItem** | id, summaryId, text, ownerEntityId?, due?, done, segmentId | Split out so it can be checked off and listed across recordings |
| **Template** | id, name, promptBody, outputSchema?, isBuiltIn, version | User templates sync via Drive (`templates/*.json`) |
| **MindMap** | id, recordingId, transcriptId, tree (json: {id, label, children[], segmentIds[]}) | Render client-side; nodes link to segments |
| **Chunk** | id, recordingId, segmentFrom, segmentTo, text, embedding (BLOB), embeddingModel | Retrieval unit |
| **Entity** | id, type, name, aliases[], cardMd, cardUpdatedAt | People, projects, orgs, topics |
| **Mention** | id, entityId, recordingId, segmentId, confidence | Provenance for memory |
| **Memory** (fact) | id, subjectEntityId, predicate, object, sourceSegmentId, confidence, userPinned, supersededBy? | "Long-term memory"; contradicting facts are superseded, not deleted |
| **ChatThread** | id, scope (recording/library/entity), scopeId?, title, mode (ask/idea-discussion) | |
| **ChatMessage** | id, threadId, role, content, citations (json: [{segmentId, quote}]), llmCallId | |
| **Job** | (see Pattern 1) | Local only; claims are mirrored to Drive |
| **LlmCall** | id, provider, model, inputTokens, cacheRead, cacheWrite, outputTokens, costEstimate, at | Budget meter against the US$200/month credit |
| **SyncOp** | deviceId, seq, hlc, entity, entityId, field, value | Op log rows (local mirror of Drive `.sync/`) |
| **SourceAccount** | id, kind (PLAUD), region/apiBase, email?, sessionExpiresAt, watermark | Tokens live in the vault, never in SQLite |

## Data Flow

### Import -> processed recording

```
PlaudCloud poll / share-sheet / Drive inbox / (BLE pull)
   -> ImportedAudio -> dedupe -> AudioStore.put(original) -> Recording(status=IMPORTED)
   -> enqueue NORMALIZE -> STT (submit; WAITING_REMOTE; poll by remoteRef) -> Transcript+Segments
   -> enqueue {TITLE, SUMMARY, ACTIONS, MINDMAP} (grouped; shared cached prefix)
   -> enqueue {CHUNK+EMBED, ENTITIES} -> MEMORY_MERGE
   -> enqueue BACKUP (audio + artifacts + meta to Drive; op log append)
```

### Ask

```
question -> retrieve(scope) = FTS U vector -> RRF -> top-k chunks (+ entity cards for library scope)
        -> Claude with document(content blocks = segments, citations on) + thread history
        -> answer + citations -> UI maps segmentId -> (recording, startMs) -> tap to seek
```

### Cross-device

```
Device A writes artifact/meta -> Drive files + .sync/A/ops-N.jsonl
Device B (on open / periodic) -> changes.list(pageToken) -> fetch new ops/files -> apply LWW -> local DB
Audio: downloaded lazily on B (metadata+transcripts first; audio when played or when "keep offline")
```

## Background Processing and Offline Behaviour

| Concern | Android | macOS |
|---|---|---|
| Plaud cloud polling | `PeriodicWorkRequest` (min 15 min interval; use 30-60), `NetworkType.CONNECTED` | Timer in a menu-bar/login-item process (`SMAppService` login item) |
| STT upload + polling | `OneTimeWorkRequest` chain, network constraint. Async STT means the worker submits, saves `remoteRef`, and returns. A later worker polls, so no long-running work is needed. | Same core worker, in-process |
| Large uploads (1 h audio) | Expedited work or a long-running worker with a `dataSync` foreground service notification. Android 15 caps `dataSync` FGS runtime (about 6 h per 24 h; MEDIUM, check STACK/PITFALLS). | No limits |
| BLE pull (later) | Foreground service type `connectedDevice` while transferring. Needs `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT` runtime permissions. | App bundle needs a Bluetooth usage string and a signed bundle, or "macOS ... kills the process the instant it touches the radio" (plaude-archiver README) |
| Process death | The job table plus leases (expiry = crash recovery) | Same |

**Offline:**
- Browse, play, read and search (FTS, plus vector search if embeddings are local or cached) all work fully offline.
- Imports from share/file still land, and jobs queue up as `QUEUED` with a network constraint.
- Ask and new LLM tasks need the network. The UI says so; they are never silently dropped.
- BLE pull (later) works fully offline after the one-time key fetch.

## Leaving Room for a Backend / Multi-User Launch (without building it)

Keep only these (each is needed anyway for two-device sync):
1. **UUIDv7 ids + HLC timestamps + op log.** A server becomes "a third replica that accepts ops".
2. **Provider calls go through `SttProvider`/`LlmProvider`.** A "managed-key tier" later is just another provider implementation that calls a MarkX proxy.
3. **The source abstraction.** At launch, add `source/plaudsdk` (the Embedded SDK, ToS-clean) next to cloud and BLE without touching the pipeline.
4. **Drive `drive.file` scope only.** It is a non-sensitive scope, so the public launch avoids Google's restricted-scope security assessment (MEDIUM; verify when you apply for verification). Android and Mac OAuth clients must live in **the same Google Cloud project** so both see the files the other created (MEDIUM; verify in the Phase-4 spike).

Explicitly **not** built now: accounts, tenant ids, `owner_id` columns, a server, push notifications, billing. Adding `owner_id` at launch is one migration. Speculating on it now is waste.

## Anti-Patterns

### Anti-Pattern 1: Logging into Plaud with the password on every sync
**What people do:** Call `/auth/access-token` whenever the token looks stale.
**Why it's wrong:** Each login mints a session and evicts older ones, so the phone app gets logged out (`plaud-toolkit/packages/core/src/auth.ts`).
**Do this instead:** Log in with OTP once. Refresh with `/auth/refresh-user-token`. Warn 3 days before `sessionExpiresAt` (Riffado's `connection-expiry.ts` uses a 3-day window). Re-auth is a user action roughly every 30 days.

### Anti-Pattern 2: Building against the legacy `/file/...` endpoints
**What people do:** Copy plaud-toolkit's client.
**Why it's wrong:** Migrated accounts get `-1800907`.
**Do this instead:** Use the v4 `/file-app/v4/...` endpoints. Detect `-1800907` and the "migrated to 4.0" text explicitly. Put a contract test against the live API in the Phase-1 probe.

### Anti-Pattern 3: Calling `gen_key` or re-binding the device to "fix" BLE errors
**Why it's wrong:** It can rotate the user's E2EE key (unknown) or require a device reset. OpenPlod: "**Do not reset or rebind a device** to work around authorization errors."
**Do this instead:** Fetch the keys once, store them in the vault, and treat failures as retry/permission issues.

### Anti-Pattern 4: Chunking every file for STT
**Why it's wrong:** It loses consistent speaker identity across chunks and multiplies failure points.
**Do this instead:** Upload the whole file to async providers. Chunk only for capped providers (Pattern 2).

### Anti-Pattern 5: Secrets in SQLite or Drive
**Do this instead:** Keep API keys and Plaud tokens in the platform keystore only. Each device logs in and enters keys separately.

### Anti-Pattern 6: Copying Riffado code
**Why it's wrong:** AGPL-3.0 would make the whole app AGPL.
**Do this instead:** Use protocol facts only (clean-room). Reuse MIT code (plaude-archiver, OpenPlod-original) with attribution.

## Integration Points

### External services

| Service | Integration pattern | Notes |
|---|---|---|
| Plaud cloud (unofficial) | REST with Bearer UT. Region redirect. Presigned audio URLs. | Browser-like UA. Detect `-1800907`/`-302`. Rate-limit the client. A contract test runs in CI with a recorded fixture, plus a manual live check. |
| STT providers | Async job submit + poll (`remoteRef`). Chunked sync calls for capped providers. | Choice and Hinglish quality -> STACK/FEATURES research |
| Claude (and other LLMs) | Messages API with prompt caching, structured outputs, citations; Batches for backfill | Model per task decided in STACK; record usage in `LlmCall` |
| Embeddings | BYOK API or on-device multilingual model | Store the model per vector |
| Google Drive | REST v3, `drive.file`, `changes.list` page token, resumable uploads for audio | OAuth: PKCE on Mac (loopback), Google Identity / Credential Manager on Android |

## Suggested Build Order (dependencies -> phases)

```
P1 Device-access spike --> P2 Core + import --> P3 STT pipeline --> P4 LLM outputs --> P5 Drive backup+sync
                                                                          |
                                                                          +--> P6 Search + Ask (needs P3, P4)
                                                                          +--> P7 Memory graph + idea discussion (needs P6)
P8 Direct BLE (macOS -> Android) - needs P2 only; schedule after P5, gated on P1 protocol-20 result
P9 Launch prep (Plaud SDK route, verification of Drive scope, signing) - after v1 proves value
```

1. **P1 Device-access spike (throwaway CLI + probe).** Prove route A end to end on the operator's account, test session eviction, confirm the Starter plan cloud sync, and probe the BLE protocol version. *Exit:* one real recording downloaded through v4, plus a written go/no-go for route B. Highest risk, so it goes first.
2. **P2 Core skeleton + import.** Data model, AudioStore, PlaudCloud source (watermark sync), file/share import, library and player UI on both platforms, KeyVault. *Exit:* new Plaud recordings appear on both devices' local libraries and play.
3. **P3 STT pipeline.** Job table, worker, retries, async providers, chunker, normalizer, speaker relabel, transcript view with tap-to-seek, cost estimate. *Exit:* a 1-hour Hinglish recording is transcribed with speakers, surviving a forced app kill mid-job.
4. **P4 LLM outputs.** Summary, action items, title, templates, mind map; prompt caching; `LlmCall` budget meter. *Exit:* the core-value loop (import -> transcribe -> summarize -> store) is complete.
5. **P5 Drive backup + two-way sync.** Backup goes first (core value: "no lost audio"), then the op log, claims and lazy audio. *Exit:* an edit on Mac appears on Android, and wiping the phone and reinstalling restores everything from Drive.
6. **P6 Search + Ask.** FTS5, embeddings, hybrid retrieval, citations to timestamps, per-recording and library scope.
7. **P7 Memory + idea discussion.** Entity extraction, merge UI, entity cards, "discuss this idea" threads seeded from a recording.
8. **P8 Direct BLE.** Port plaude-archiver to the shared core with Kable. macOS first, then Android with a `connectedDevice` FGS. Only if P1 found protocol 20.
9. **P9 Public-launch groundwork.** Plaud Embedded SDK application, Google OAuth verification, signing and notarization, and an evaluation of a backend.

P5 could move before P4 if the operator values backup over summaries. P6 and P7 are where the "beyond Plaud" value lives, but both need P3 and P4 data to exist first.

## Sources

All checked 2026-12-01.

Repos (read via `gh api` + shallow clone):
- https://github.com/riffado/riffado: `LICENSE`, `README.md`, `src/lib/plaud/{servers,auth,client,v4,workspace,connection-expiry,sync-rate-limit}.ts`, `content/docs/guides/connect-plaud-account.mdx`
- https://github.com/riffado/connector (AGPL-3.0, metadata only)
- https://github.com/sergivalverde/plaud-toolkit: `README.md` (§License), `packages/core/src/{auth,client,types}.ts`, `packages/obsidian/package.json`
- https://github.com/roopen219/plaude-archiver: `LICENSE`, `README.md`, `PLAUD_NOTE_PRO_PROTOCOL.md`, `DEVICE_OPERATIONS.md`, `PlaudeArchiver/Sources/{PlaudAPI,BLE}.swift`, issue #1
- https://github.com/RemiPelloux/OpenPlod: `LICENSE`, `LICENSING.md`, `THIRD_PARTY_NOTICES.md`, `README.md`, `docs/supported-devices.md`, `CHANGELOG.md` (AI-08, AI-10)
- https://github.com/Plaud-AI/plaud-sdk-public: `README.md`, `LICENSE` (binary exception)
- https://github.com/JuulLabs/kable: README platform badges (Android, iOS, macOS, JVM, JS), Apache-2.0

Official docs:
- https://docs.plaud.ai/plaud-embedded (binding rule, free tier, iOS/Android only)
- https://docs.plaud.ai/plaud-embedded/device-binding-api-overview (one-app binding, unbind)
- https://docs.plaud.ai/plaud-embedded/android-starter-app ("or the Plaud App" lock-out; programme "completely free")
- Anthropic prompt caching / citations / batches: claude-api skill reference (cached 2026-11-03)

Plaud plan, support and legal pages (MEDIUM):
- https://ca.plaud.ai/pages/plaud-ai-plan-pricing (plans; Starter 300 min/month)
- https://support.plaud.ai/hc/en-us/articles/57724862694937-Plaud-AI-Membership-FAQ (403 on fetch; content via search snippet only, so UNVERIFIED wording)
- https://support.plaud.ai/hc/en-us/articles/50835453223705-Export-files (MP3/WAV export)
- https://www.plaud.ai/pages/commercial-terms-of-service and https://business-gamma.plaud.ai/terms/user (reverse-engineering clauses, via search summary)
- https://sonix.ai/ai/transcribe-plaud-note-recordings-without-subscription/ (export free on any plan; LOW)

UNVERIFIED items carried to PITFALLS / Phase 1:
- BLE throughput.
- Whether `gen_key` rotates keys.
- Whether OTP login evicts the phone app session.
- Starter-plan storage cap.
- Note Pro device-direct Wi-Fi upload.
- The operator's firmware protocol version.
- `drive.file` visibility across two OAuth clients in one project.
- Android 15 `dataSync` FGS cap figure.
