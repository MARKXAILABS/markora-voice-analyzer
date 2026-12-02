<!-- GSD:project-start source:PROJECT.md -->

## Project

**Markora**

A MarkX AI Labs companion app for the **Plaud Note Pro** voice recorder, on **Android and macOS**.
It gets recordings off the device, transcribes them with the user's own speech-to-text key, and turns
them into summaries, action items, mind maps and a searchable personal memory that the user can chat
with. It does what Plaud's paid Unlimited plan does without the subscription, and goes beyond Plaud
with NotebookLM-style "ask across all my recordings" features. It starts as the operator's own tool;
a public launch is the follow-up if it works well.

**Core Value:** **Every Plaud recording becomes an accurate, searchable transcript and summary, with no Plaud
subscription and no lost audio.** If everything else fails, import → transcribe → summarize → store
must work reliably.

### Constraints

- **Platforms**: Android + macOS — v1 targets exactly the operator's two devices: a **Samsung Galaxy Z Fold8 Ultra** (Android, foldable: inner and cover screens) and a **MacBook Pro M5 Pro** (Apple Silicon).
- **Branding**: the product name is not hard-coded. It is one config value (`APP_NAME`, read at build time into both apps), so a rename is a one-line change. Working name: Markora.
- **Cost**: run on the operator's own keys; Claude usage stays inside the US$200/month credit.
- **Privacy**: audio and transcripts stay on the user's devices and the user's own Drive; nothing goes to MarkX servers.
- **Legal**: any reverse-engineered Plaud protocol is used only with the user's own device and account, and code reuse follows each repo's licence.
- **Languages**: every language Deepgram supports; English, Hindi and Hinglish are the operator's main ones.

<!-- GSD:project-end -->

<!-- GSD:stack-start source:research/STACK.md -->

## Technology Stack

## The decision in one paragraph

## Recommended Stack

### Core Technologies

| Technology | Version (2026-12-01) | Purpose | Why Recommended | Conf. |
|---|---|---|---|---|
| Kotlin | **2.4.21** (released 2026-10-08) | Language for everything | Latest stable. 2.5.0 is still RC2. | HIGH |
| Kotlin Multiplatform (Gradle plugin) | 2.4.21 | Shared core across Android + desktop JVM | One codebase for BLE, network, DB, LLM, UI. Both targets are JVM, so JVM-only SDKs (Anthropic, JNA) work everywhere via a shared `jvmCommon` source set. | HIGH |
| Compose Multiplatform | **1.13.0** (GA 2026-12-01; fall back to **1.12.2** if day-zero issues) | UI for Android + macOS | One declarative UI. Material 3 included. Desktop target supports macOS 13+ arm64. Packaging needs JDK 17+ (`jpackage`). | HIGH |
| Android Gradle Plugin | **9.5.3** (needs Gradle **9.6.0**, JDK 17, max API 37) | Android build | Current stable line. | HIGH |
| Kable (JuulLabs) | **0.46.0** (2026-11-17) | BLE central on Android **and** macOS | Coroutine BLE API with `androidTarget()`, `jvm()`, `macosArm64()` targets. The JVM target is real: it runs on btleplug, and recent fixes covered MTU negotiation and the macOS scanner stopping after sleep (issues closed Jul–Sep 2026). One open issue: `maximumWriteValueLengthForType` is hard-coded to 20 on JVM. Only the *transport* matters here. The Plaud protocol is ported from OpenPlod's MIT-licensed Rust `plaud-bridge`. | MEDIUM-HIGH |
| Ktor client | **3.6.2** (2026-11-25), OkHttp engine | All REST calls (STT providers, Drive, Voyage, Plaud cloud if chosen) | Multiplatform; streaming multipart upload; shares OkHttp with the Anthropic SDK. | HIGH |
| Room 3 (`androidx.room3`) | **3.0.3** stable (3.1.0-alpha04 exists, don't use) | Local DB, KMP | Google's KMP-first Room. **Native `@Fts5` support** (FTS5 + `TOKENIZER_TRIGRAM`). Coroutines/Flow-first. Requires KSP. | HIGH |
| androidx.sqlite `sqlite-bundled` | **2.7.1** stable | SQLite engine on both platforms | `BundledSQLiteDriver` ships the *same* SQLite build on Android and macOS. Stock Android SQLite generally lacks FTS5. `addExtension()` (since 2.6.0) leaves room to add sqlite-vec later. | HIGH |
| KSP | **2.3.14** (2026-11-13) | Room code generation | Required by Room 3. Confirm that KSP 2.3.x supports Kotlin 2.4.21 at scaffold time: KSP2 versioning no longer mirrors Kotlin (UNVERIFIED pairing). | MEDIUM |
| Anthropic Java SDK | **3.16.0** (`com.anthropic:anthropic-java`, 2026-12-01) | Claude Messages API: streaming, prompt caching, structured outputs, citations, Batches | Official SDK, Java 8+, OkHttp-based. Kotlin calls it directly. Sits in `jvmCommon`, shared by Android and desktop. **Android runtime compatibility is not stated in the README (UNVERIFIED)**: phase 1 runs it on a device. | MEDIUM |
| kotlinx.serialization | **1.13.0** (2026-11-11) | JSON for every provider + LLM structured output | Standard. | HIGH |

### Supporting Libraries

| Library | Version | Purpose | When to Use | Conf. |
|---|---|---|---|---|
| AndroidX Media3 (ExoPlayer) | **1.11.1** stable (1.12.0-rc01 exists) | Android playback: seek, speed, background | Android audio player and media session. | HIGH (version) |
| ComposeMediaPlayer `composemediaplayer-audio` (kdroidFilter) | **0.11.4** (MIT) | Desktop (macOS) audio playback | First choice for desktop playback. Formats are not documented and **playback rate on JVM is still a roadmap item**. Spike in phase 1: Ogg/Opus playback and 1.5x/2x speed on macOS. | LOW-MEDIUM |
| Concentus (pure-Java Opus decoder) | repo active (pushed 2026-11-17); no recent tagged Java release, so pin by Maven coordinates at scaffold (UNVERIFIED) | Decode Opus → PCM for waveform data and as a desktop playback fallback via `javax.sound` | Use if ComposeMediaPlayer cannot play Opus on macOS. AVFoundation does not natively play the Ogg container (UNVERIFIED). | LOW |
| JNA | 5.x (pin latest from Maven Central at scaffold) | macOS Keychain from the JVM (`SecItemAdd`/`SecItemCopyMatching` on Security.framework) | Desktop `SecretStore` actual, about 60 lines. java-keyring was last pushed 2023 and Microsoft's credential-secure-storage-for-java is **archived**, so avoid both. | MEDIUM |
| Android Keystore + EncryptedFile / Tink | platform API | Android `SecretStore` actual | Keys wrapped by a Keystore-backed AES key. No third-party library needed. | HIGH |
| Google Play services Auth (`AuthorizationClient`) | `com.google.android.gms:play-services-auth` (21.x–22.x seen in cached docs; pin latest at scaffold) | Android Drive authorization (`DriveScopes.DRIVE_FILE`) | Google's current guidance: Credential Manager for sign-in, `AuthorizationClient.authorize()` for Drive scopes, as two separate flows. | MEDIUM |
| Ktor + loopback OAuth (PKCE) | (Ktor 3.6.2) | macOS Drive OAuth: "Desktop app" OAuth client, browser + `127.0.0.1` redirect | No Google Java client library needed. Drive v3 REST (resumable upload) is a few Ktor calls. | MEDIUM |
| Jetpack Navigation / Lifecycle-ViewModel for Compose Multiplatform | versions aligned with CMP 1.13 (UNVERIFIED exact numbers) | Screens and state | Use the JetBrains KMP artifacts. | MEDIUM |
| sherpa-onnx | **2.0.3** (Apache-2.0, 2026-11-22) | *Later phase:* offline ASR + **offline speaker diarization**, with Kotlin/JVM + Android APIs | Only for a "local-only / privacy" mode. Not v1. | MEDIUM |
| whisper.cpp | **1.9.6** (MIT, 2026-11-23) | *Later phase:* local Whisper on Mac (Metal) | Local transcription on the Mac only. No diarization. Hinglish quality unproven. | MEDIUM |
| markmap (`markmap-lib`/`markmap-view`) | **1.1.0** (MIT, 2026-11-10) | **Export only**: "Open mind map in browser" (self-contained HTML) | Not embedded in-app. See the Mind map section. | HIGH (version) |

### Development Tools

| Tool | Purpose | Notes |
|---|---|---|
| JDK 21 (Temurin/Zulu via Homebrew) | Gradle, desktop runtime, `jpackage` | **Not installed on this Mac** (`java -version` → "Unable to locate a Java Runtime", checked 2026-12-01). AGP needs 17+, and CMP packaging needs 17+. |
| Android SDK (platform-tools, platforms;android-36/37, build-tools 36.0.0) | Android builds + `adb install` to the operator's phone | `sdkmanager` exists at `/opt/homebrew/bin`, but **no SDK packages are installed** (`~/Library/Android/sdk` absent). |
| Gradle 9.6.0 wrapper | Build | `/opt/homebrew/bin/gradle` exists. Generate the wrapper and always use `./gradlew`. |
| Xcode | **Not required** for this stack | Only Command Line Tools are installed. Compose Desktop JVM packaging, `codesign` and the JVM BLE path do not need full Xcode. That is a concrete advantage over SwiftUI, Kotlin/Native-macOS or Flutter-macOS, which all need full Xcode. Notarization is not needed for personal use. |
| Compose UI tests (`runComposeUiTest`) + `jvmTest` | Headless tests Claude Code can run | `./gradlew :shared:jvmTest :desktopApp:jvmTest` runs on this Mac with no emulator. That is the main reason this stack is testable by Claude Code. |
| Roborazzi (optional) | Screenshot tests on JVM/Android | Add when UI polish work starts (UNVERIFIED version). |

## Installation (version catalog seed for phase 1)

# gradle/libs.versions.toml (seed; confirm KSP/Room pairing at scaffold)

## 1. Cross-platform approach: comparison and verdict

| Criterion | **KMP + Compose MP (chosen)** | KMP core + SwiftUI Mac | Flutter | React Native (+macOS) | Tauri 2 |
|---|---|---|---|---|---|
| BLE Android | Kable (native Android BLE) | Kable | flutter_blue_plus | ble-plx (macOS support UNVERIFIED) | plugin needed (Kotlin) |
| BLE macOS | Kable JVM (btleplug); macOS-native target also exists | CoreBluetooth (best) | flutter_blue_plus supports macOS | weak/UNVERIFIED | btleplug (OpenPlod proves it) |
| UI codebases | **1** | 2 | 1 | 1–2 | 1 (web) |
| Native Mac feel | Good, not native | **Best** | Fair | Fair | Fair (webview) |
| Android background (FGS, WorkManager) | First-class | First-class | Via plugins/platform code | Via native modules | Weak, needs Kotlin plugin |
| Official Anthropic SDK | **Yes (Java SDK on both JVMs)** | Android yes; Swift none | No Dart SDK | TS SDK | TS SDK (frontend) |
| Needs full Xcode on this Mac | **No** | Yes | Yes | Yes | No (desktop) |
| Headless tests Claude Code can run | `jvmTest`, Compose UI test | Split | `flutter test` (good) | Jest (good) | Rust + JS |
| Licence traps | None found | None | **flutter_blue_plus needs a paid commercial licence for for-profit use** | None found | None |

## 2. Speech-to-text (English + Hindi + Hinglish, with diarization)

| Provider / model | Price per audio hour | Diarization | Hindi / Hinglish evidence | Max file | Verdict |
|---|---|---|---|---|---|
| **ElevenLabs Scribe v3** (batch) | **$0.20/h** on every plan; keyterms +$0.05/h | Yes, up to 32 speakers (batch) | Hindi in the "High accuracy (>5–≤10% WER)" tier (stated for Scribe v2). v3 has "secondary languages for mixed-language audio". Top-2 on code-switching in ServiceNow's benchmark (not Hindi pairs). | **5 GB / 15 h**, no chunking needed | **Default candidate #1** |
| **Sarvam Saaras v4** (batch) | **₹35.40/h with diarization** (₹29.40/h without), pay-as-you-go, excl. GST; about US$0.40/h (FX UNVERIFIED) | Batch API only | Built for Indian speech. **`codemix` mode** returns English words in Latin script and Hindi in Devanagari ("मेरा phone number है…"). No public Hinglish WER found. | **2 h per file**, so chunk longer recordings | **Hinglish specialist, candidate #2** |
| **AssemblyAI STT-3.7** (`assemblyai-stt-3-7`) | **$0.21/h + $0.02/h diarization = $0.23/h** | Yes (+$0.02/h) | Hindi is one of its 32 languages. "Native code switching". Vendor reports the best code-switched WER, 6.20% (vendor benchmark, not Hindi-specific). | Async limit not stated (UNVERIFIED) | **Candidate #3** |
| Deepgram Nova-3 (Multilingual) | **$0.0052/min = $0.312/h**; diarization included on PAYG; **$200 free credit** | Yes | Hindi (`hi`) supported; Hinglish handling undocumented. Deepgram's own blog: Hinglish WER across unnamed models ranged from 26.97% to 69.53%. | 2 GB; 10-min processing timeout (use callbacks) | Bake-off only (free credit) |
| Soniox (async) | "about **$0.10/h**", diarization bundled | Yes | Claims Hindi-English switching without configuration. Its Hindi WER claims are **vendor-only, unverified**. | Not stated | Bake-off: cheapest if the claims hold |
| Gemini 3.8 Flash (LLM-as-transcriber) | Input $0.75/M, output $3.75/M (promo to 2026-12-31, then $1.50/$7.50). Rough $/h UNVERIFIED (audio token rate for Flash not stated). | Prompted, not native | Unknown | Long-audio omissions are a known LLM risk | Experimental only |
| Mistral Voxtral Mini Transcribe 3 | ~$0.0035–0.004/min (secondary source, **UNVERIFIED**); Transcribe 2 was $0.003/min (vendor, Feb 2026) | Speaker labels | Hindi support **not confirmed** | Not stated | Not for Hindi until confirmed |
| OpenAI `gpt-4o-transcribe-diarize` | $2.50/M audio-in, $10/M out (tokens) | Yes | Unknown | **Model page marks it deprecated.** A newer "GPT-Transcribe" exists (forum, Jul 2026) but its features are UNVERIFIED. | Don't build on it |
| Groq `whisper-large-v3-turbo` | **$0.04/h** (v3: $0.111/h); 10-s minimum | **None** | Whisper Hinglish is mediocre (UNVERIFIED) | 25 MB free / 100 MB dev (or URL) | Cheap draft only, no diarization |
| Google Chirp 3 | Not checked (UNVERIFIED) | — | Vaani benchmark: degrades 2.6 pts on code-switched tokens | — | Not evaluated |
| Local whisper.cpp / WhisperKit / sherpa-onnx | $0 | sherpa-onnx yes; whisper.cpp no | Unproven for Hinglish | Device-bound | Later "privacy mode" phase |
| **Wispr Flow** | — | — | — | **API: "Base64 encoded, 16kHz wav… Maximum size is 25MB or 6 minutes of audio."** Help centre: "You can't upload, attach or import an existing audio or video file for transcription on any platform or plan." | **Not usable.** It is a live-dictation product. A 1-hour Plaud file would need 10+ chunks, has no diarization, and the API is built for dictation. Drop it. |

## 3. LLM layer

| Model id | Input $/MTok | 5-min cache write | Cache read | Output $/MTok | Role in this app |
|---|---|---|---|---|---|
| `claude-opus-5-5` | $4 | $5 | **$0.20** (0.05x) | $20 | Default for summaries, "ask across library", idea discussion, memory consolidation |
| `claude-sonnet-5-5` | $2 | $2.50 | **$0.10** (0.05x) | $10 | Cheaper default option the user can pick |
| `claude-haiku-5-5` | $0.10 (≤100K prompt) / $0.50 (>100K) | $0.125 | $0.01 | $0.50 / $2.50 | Titles, tags, entity extraction in the background |

- Transcript: ~9,000 spoken words/hour → about **20K tokens** with speaker labels/timestamps (English, new tokenizer). Devanagari-heavy Hinglish could reach **~40–50K** (UNVERIFIED; measure with `count_tokens` in phase 1).
- One structured-output call that returns summary + action items + mind-map tree: ~3K output tokens plus ~2–5K thinking tokens.

| Scenario | Opus 5.5 | Sonnet 5.5 | Haiku 5.5 |
|---|---|---|---|
| 20K in / ~7K out (incl. thinking) | $0.08 + $0.14 = **~$0.22** | $0.04 + $0.07 = **~$0.11** | **~$0.006** |
| 50K in / ~7K out | $0.20 + $0.14 = **~$0.34** | **~$0.17** | ~$0.008 |
| +5 follow-up "ask" turns on the cached transcript (20K cache read each, ~1K out) | +5×($0.004 + $0.02) ≈ **+$0.12** | ≈ +$0.06 | negligible |

## 4. Local storage + search

- **DB:** Room 3.0.3 on `BundledSQLiteDriver` (sqlite 2.7.1), with identical SQLite and FTS5 on Android and macOS. Audio files live in app storage, and the DB holds paths plus metadata.
- **Keyword search:** `@Fts5` table over transcript segments with **`TOKENIZER_TRIGRAM`**. Reason: Hindi arrives as Devanagari, Latin-script English and sometimes romanized Hindi. `unicode61` with diacritic removal can mangle Devanagari matras (UNVERIFIED, so test it), while trigram does substring matching in any script. The index is larger, which is irrelevant at personal scale.
- **Semantic search:** **Voyage `voyage-4`**: $0.06/MTok, **200M free tokens** (about 10,000 hours of transcripts), multilingual, dimensions 256/512/1024/2048, `int8` output. Store 512-d int8 vectors as BLOBs and do **brute-force cosine in Kotlin**. 50K chunks × 512 B ≈ 25 MB, scanned in milliseconds. Semantic search also bridges the "romanized query vs Devanagari transcript" gap that FTS cannot.
- **Hybrid ranking:** reciprocal-rank fusion of FTS5 and vector hits. That is about 20 lines of code, with no library.

## 5. Google Drive

- **Scope: `drive.file` only.** It is **non-sensitive** and grants per-file access to files the app creates, which covers the "one folder per recording" backup completely. `drive` and `drive.readonly` are **restricted**: restricted-scope verification, policy compliance, and a **security assessment** if data is stored on or transmitted via servers. Never request them.
- **Personal-use trap:** an External-type OAuth app left in **"Testing"** gets **refresh tokens that expire after 7 days** for any scope beyond openid/email/profile, so `drive.file` is affected. Fix: switch the consent screen to "In production". With only a non-sensitive scope, that should need at most brand verification (the exact public-launch verification steps are UNVERIFIED; re-check before launch).
- **Android:** `AuthorizationClient.authorize()` with `DRIVE_FILE` (Play services Auth), triggered by a user action such as "Back up to Drive". Sign-in, if any, goes through Credential Manager as a separate flow.
- **macOS:** a "Desktop app" OAuth client, system browser + loopback redirect + PKCE via Ktor. Store the refresh token in the Keychain.
- **API:** Drive v3 REST via Ktor: resumable upload for audio, multipart for transcript/summary JSON+Markdown. No Google client library.

## 6. Mind maps

- **In-app: native Compose Canvas renderer** for a horizontal tree or radial layout (a few hundred lines). The LLM returns `{title, children[]}` via structured output. Pan/zoom/collapse use Compose gestures, and the same code renders on both platforms.
- **Why not embed markmap:** Compose Desktop has no built-in webview. `compose-webview-multiplatform` (2.0.3, last release 2025-08-30) relies on KCEF/Chromium on desktop, a large download (exact size UNVERIFIED), for one screen.
- **Export:** generate Markdown and render a **markmap 1.1.0** self-contained HTML file ("Open in browser" / saved to Drive), plus OPML/Markdown for XMind/Obsidian users.

## Alternatives Considered

| Recommended | Alternative | When to Use Alternative |
|---|---|---|
| Compose Multiplatform for the Mac UI | SwiftUI shell over a KMP (Kotlin/Native macOS) core | If, after v1, the operator finds the Mac app not polished enough. The core is kept portable for this. |
| Room 3 + bundled SQLite | SQLDelight 2.4.1 | If you prefer SQL-first `.sq` files. Its Android driver uses the framework SQLite (no reliable FTS5), and it has no androidx-sqlite driver in its repo. |
| ElevenLabs / Sarvam / AssemblyAI | Deepgram Nova-3 | If the bake-off says so. The $200 free credit makes it free to test. |
| Brute-force vectors | sqlite-vec | Past roughly 200K chunks, or if the public launch needs it. |
| Voyage-4 | OpenAI / Gemini embeddings | If the operator wants fewer accounts (one Gemini key for STT + embeddings). |
| Claude only in v1 | openai-java (OpenAI-compatible) | When a second LLM is actually requested. |
| Kable on JVM | Native CoreBluetooth via a Swift helper process | If Kable/btleplug proves flaky with Plaud's large transfers on macOS. Test this in the BLE spike. |

## What NOT to Use

| Avoid | Why | Use Instead |
|---|---|---|
| **Wispr Flow** for transcription | No file import on any plan; API limited to 6 min / 25 MB of 16 kHz WAV; no diarization | ElevenLabs / Sarvam / AssemblyAI |
| OpenAI `gpt-4o-transcribe-diarize` | Model page marks it **deprecated** | Providers above |
| Groq Whisper as the main STT | No diarization; 25/100 MB upload caps | Only as a cheap draft pass |
| Flutter + flutter_blue_plus | flutter_blue_plus requires a **paid commercial licence** for for-profit use, which blocks the public launch; no Dart Anthropic SDK; needs Xcode | KMP + Kable |
| Tauri (forking OpenPlod) | 3-language stack, webview UI on Android, experimental Android | Port its MIT protocol logic to Kotlin |
| React Native macOS | Weak BLE support on macOS (UNVERIFIED); two native toolchains | KMP |
| `drive` / `drive.readonly` scopes | Restricted: verification + security assessment | `drive.file` |
| java-keyring / Microsoft credential-secure-storage-for-java | Stale (last push 2023) / **archived** | JNA → Security.framework |
| Stock Android SQLite (`AndroidSQLiteDriver`) for search | FTS5 not reliably compiled in | `BundledSQLiteDriver` |
| JetBrains Koog as the LLM abstraction | No documented prompt caching/citations/structured output; Android target ambiguous | Own 3-method `LlmProvider` + Anthropic Java SDK |
| KCEF/JCEF webview for markmap | Large Chromium bundle (exact size UNVERIFIED) for one screen | Native Compose Canvas + HTML export |
| Room 3.1.0-alpha / sqlite 2.8.0-alpha / Kotlin 2.5.0-RC | Pre-release | Stable versions above |

## Stack Patterns by Variant

## Version Compatibility

| Package A | Compatible With | Notes |
|---|---|---|
| Compose Multiplatform 1.13.0 | Kotlin 2.4.21 | "The latest Compose Multiplatform is always compatible with the latest version of Kotlin". The Compose Compiler plugin must equal the Kotlin version. |
| AGP 9.5.3 | Gradle 9.6.0, JDK 17+ | Max API 37 |
| Room 3.0.3 | KSP (2.3.14?) + sqlite-bundled 2.7.1 | Room 3 needs KSP; check the KSP↔Kotlin 2.4.21 pairing at scaffold time (UNVERIFIED) |
| sqlite 2.7.1 | Android minSdk 23 | Since 2.6.0 |
| CMP desktop | macOS 13+ arm64, JDK 17+ for packaging | 64-bit only |
| anthropic-java 3.16.0 | Java 8+ (OkHttp) | Android runtime UNVERIFIED, so spike it |

## Phase-1 spikes this stack requires (each about half a day)

## Sources

- https://kotlinlang.org/docs/releases.html (Kotlin 2.4.21) — HIGH
- https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html (CMP 1.12.2/1.13.0, macOS 13 arm64, JDK rules) — HIGH
- https://github.com/JetBrains/compose-multiplatform/releases (v1.13.0, 2026-12-01, via `gh api`) — HIGH
- https://developer.android.com/build/releases/gradle-plugin (AGP 9.5.3, Gradle 9.6.0, JDK 17) — HIGH
- https://github.com/JuulLabs/kable + `gh api repos/JuulLabs/kable/releases` (0.46.0) and issue search (JVM/btleplug issues) — HIGH/MEDIUM
- https://developer.android.com/jetpack/androidx/releases/room3 (Room 3.0.3, @Fts5) — HIGH
- https://developer.android.com/jetpack/androidx/releases/room (Room 2.8.5) — HIGH
- https://developer.android.com/jetpack/androidx/releases/sqlite (2.7.1, addExtension, minSdk 23) — HIGH
- https://commonsware.com/Room/pages/chap-roomfts-001 , https://kiwix.lema.org/stackoverflow.com_en_all_2023-11/questions/43291769/how-to-create-table-using-sqlite-fts5-in-android (stock Android FTS5 unreliable) — MEDIUM
- `gh api` releases: sqldelight 2.4.1; ktor 3.6.2; anthropic-sdk-java v3.16.0; koin 4.2.2; koog 1.4.0; ComposeMediaPlayer v0.11.4; sqlite-vec v0.1.9; sherpa-onnx v2.0.3; whisper.cpp v1.9.6; WhisperKit v1.1.1; compose-webview-multiplatform 2.0.3; markmap v1.1.0; kotlinx.serialization v1.13.0; tauri v2.13.0; openai-java v4.115.0; media3 1.11.1; ksp 2.3.14; java-keyring (last push 2023); microsoft/credential-secure-storage-for-java (archived) — HIGH
- https://github.com/anthropics/anthropic-sdk-java (Java 8+, coordinates) — HIGH
- https://github.com/JetBrains/koog (providers, targets) — MEDIUM
- https://github.com/kdroidFilter/ComposeMediaPlayer (audio module, JVM playback-rate on roadmap) — MEDIUM
- https://github.com/chipweinberger/flutter_blue_plus (platforms, commercial licence) — HIGH
- https://github.com/RemiPelloux/OpenPlod (Tauri/Rust btleplug, MIT, providers, Android experimental) — HIGH
- https://elevenlabs.io/pricing/api (Scribe v3/v2 $0.20/h batch) — HIGH
- https://elevenlabs.io/docs/overview/capabilities/speech-to-text (5 GB / 15 h, 32 speakers, Hindi tier) — HIGH
- https://docs.sarvam.ai/api/pricing.md (₹29.40 / ₹35.40 per hour) — HIGH
- https://docs.sarvam.ai/api/api-guides-tutorials/models/saaras.md (saaras:v4, codemix, batch 2 h/file, diarization batch-only) — HIGH
- https://www.assemblyai.com/pricing.md (STT-3.7 $0.21/h, diarization +$0.02/h) — HIGH
- https://www.assemblyai.com/llms/models.md (Hindi in STT-3.7's 32 languages, code switching) — HIGH
- https://deepgram.com/pricing (Nova-3 multilingual $0.0052/min, diarization included, $200 credit) — HIGH
- https://developers.deepgram.com/docs/models-languages-overview (Hindi `hi`) — HIGH
- https://developers.deepgram.com/docs/pre-recorded-audio (2 GB, 10-min timeout) — HIGH
- https://deepgram.com/learn/hinglish-voice-ai-speech-recognition (Hinglish WER range 26.97–69.53%, 2026-05-28) — MEDIUM (vendor)
- https://huggingface.co/blog/ServiceNow-AI/code-switching (Scribe v2 / AssemblyAI top-2, non-Hindi pairs) — MEDIUM
- https://arxiv.org/pdf/2606.21408 (Vaani benchmark, Chirp 3 code-switch degradation) — MEDIUM
- https://soniox.com/pricing (~$0.10/h async, diarization bundled) — HIGH (price) / LOW (quality claims)
- https://soniox.com/compare-stt/soniox-vs-elevenlabs/hindi (vendor WER claims) — LOW
- https://console.groq.com/docs/speech-to-text (turbo $0.04/h, 25/100 MB, 10-s min) — HIGH
- https://developers.openai.com/api/docs/models/gpt-4o-transcribe-diarize.md (token pricing, deprecated) — HIGH
- https://community.openai.com/tag/transcribe (GPT-Transcribe thread title only) — LOW
- https://mistral.ai/news/voxtral-transcribe-2 ($0.003/min, Feb 2026) — HIGH; https://docs.mistral.ai/en/studio-api/audio/overview (Voxtral 3 models) — HIGH; https://www.eesel.ai/blog/voxtral-3-pricing — LOW
- https://aistudio.google.com/docs/pricing (Gemini 3.8 Flash pricing) — HIGH
- https://api-docs.wisprflow.ai/request_schema.md (6 min / 25 MB, 16 kHz WAV) — HIGH
- https://docs.wisprflow.ai/articles/7689167034-can-i-upload-audio-files-to-wispr-flow-for-transcription (no file upload) — HIGH
- https://platform.claude.com/docs/en/about-claude/pricing (all Claude prices, cache multipliers, batch, tokenizer note) — HIGH
- Claude API skill reference, model table cached 2026-11-03 and cross-checked against the pricing page above (Opus 5.5 thinking/effort, forced tool_choice 400, citations vs structured outputs) — HIGH
- https://docs.voyageai.com/docs/pricing (voyage-4 $0.06/M, 200M free) — HIGH
- https://docs.voyageai.com/docs/embeddings (dims, int8, multilingual) — HIGH
- https://developers.google.com/workspace/drive/api/guides/api-specific-auth (drive.file non-sensitive; drive restricted + security assessment) — HIGH
- https://developers.google.com/identity/protocols/oauth2 (7-day refresh token in Testing) — HIGH
- https://developer.android.com/identity/authorization (AuthorizationClient + DRIVE_FILE) — HIGH

<!-- GSD:stack-end -->

<!-- GSD:conventions-start source:CONVENTIONS.md -->

## Conventions

Conventions not yet established. Will populate as patterns emerge during development.
<!-- GSD:conventions-end -->

<!-- GSD:architecture-start source:ARCHITECTURE.md -->

## Architecture

Architecture not yet mapped. Follow existing patterns found in the codebase.
<!-- GSD:architecture-end -->

<!-- GSD:skills-start source:skills/ -->

## Project Skills

No project skills found. Add skills to any of: `.claude/skills/`, `.agents/skills/`, `.cursor/skills/`, `.github/skills/`, or `.codex/skills/` with a `SKILL.md` index file.
<!-- GSD:skills-end -->

<!-- GSD:workflow-start source:GSD defaults -->

## GSD Workflow Enforcement

Before using Edit, Write, or other file-changing tools, start work through a GSD command so planning artifacts and execution context stay in sync.

Use these entry points:

- `/gsd-quick` for small fixes, doc updates, and ad-hoc tasks
- `/gsd-debug` for investigation and bug fixing
- `/gsd-execute-phase` for planned phase work

Do not make direct repo edits outside a GSD workflow unless the user explicitly asks to bypass it.
<!-- GSD:workflow-end -->

<!-- GSD:profile-start -->

## Developer Profile

> Profile not yet configured. Run `/gsd-profile-user` to generate your developer profile.
> This section is managed by `generate-claude-profile` -- do not edit manually.
<!-- GSD:profile-end -->
