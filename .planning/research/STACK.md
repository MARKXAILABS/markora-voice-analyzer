# Stack Research

**Domain:** Cross-platform (Android + macOS) companion app for a BLE voice recorder: import, speech-to-text, LLM summaries, local search/memory, Drive backup. Personal BYOK first, no backend.
**Researched:** 2026-12-01 (every version, price and capability below was checked that day unless marked UNVERIFIED)
**Confidence:** MEDIUM-HIGH overall. Versions and prices are HIGH (read from vendor pages / GitHub API the same day). Hindi/Hinglish STT *quality* is LOW-MEDIUM: no independent head-to-head Hinglish benchmark exists, so phase 1 must run a bake-off on the operator's own recordings.

> **Confidence method.** The GSD `classify-confidence` seam returns `LOW` for every `websearch`/`webfetch` provider (checked 2026-12-01). Per claim, this file raises a fact to HIGH only when it came from the vendor's own docs/pricing page or the GitHub releases API. Facts that only third-party sites support stay LOW or are marked UNVERIFIED.

---

## The decision in one paragraph

Use **Kotlin Multiplatform + Compose Multiplatform**, with two targets: **Android**, and **Desktop JVM packaged as a signed macOS .app/.dmg**. Both targets are JVM, so one Kotlin codebase covers BLE (Kable), HTTP (Ktor/OkHttp), the database (Room 3 + bundled SQLite with FTS5), the official **Anthropic Java SDK**, and the UI. Speech-to-text goes through a small `SttProvider` interface with ElevenLabs Scribe v3, Sarvam Saaras v4 and AssemblyAI STT-3.7 behind it, and the bake-off in phase 1 picks the default. Claude (Opus 5.5 / Sonnet 5.5 / Haiku 5.5) does summaries with prompt caching. Voyage-4 does embeddings, with brute-force vector search in Kotlin. Drive uses only the `drive.file` scope. Mind maps are drawn natively on a Compose Canvas from an LLM JSON tree. **Wispr Flow is not usable**: it has no file-transcription product, and its API caps audio at 6 minutes.

---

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

---

## Installation (version catalog seed for phase 1)

```toml
# gradle/libs.versions.toml (seed; confirm KSP/Room pairing at scaffold)
[versions]
kotlin = "2.4.21"
agp = "9.5.3"
compose-multiplatform = "1.13.0"   # fallback 1.12.2
ksp = "2.3.14"                     # verify against Kotlin 2.4.21
room3 = "3.0.3"
sqlite = "2.7.1"
ktor = "3.6.2"
kable = "0.46.0"
serialization = "1.13.0"
anthropic = "3.16.0"
media3 = "1.11.1"
composemediaplayer = "0.11.4"

[libraries]
room3-runtime   = { module = "androidx.room3:room3-runtime", version.ref = "room3" }
room3-compiler  = { module = "androidx.room3:room3-compiler", version.ref = "room3" }
sqlite-bundled  = { module = "androidx.sqlite:sqlite-bundled", version.ref = "sqlite" }
ktor-core       = { module = "io.ktor:ktor-client-core", version.ref = "ktor" }
ktor-okhttp     = { module = "io.ktor:ktor-client-okhttp", version.ref = "ktor" }
kable-core      = { module = "com.juul.kable:kable-core", version.ref = "kable" }
anthropic-java  = { module = "com.anthropic:anthropic-java", version.ref = "anthropic" }
kx-serialization = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
media3-exoplayer = { module = "androidx.media3:media3-exoplayer", version.ref = "media3" }
cmp-audio       = { module = "io.github.kdroidfilter:composemediaplayer-audio", version.ref = "composemediaplayer" }
```

Module layout: `:shared` (KMP: `commonMain`, `jvmCommon` ← `androidMain` + `desktopMain`), `:androidApp`, `:desktopApp`. No DI framework: use constructor injection. Add Koin 4.2.2 only if wiring becomes painful.

```bash
brew install --cask temurin@21
sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0"
```

---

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

**Verdict: KMP + Compose Multiplatform (HIGH confidence for a personal-first app).** It is the only option with one UI codebase, first-class Android background work, a real BLE path on both platforms, the official Claude SDK, and no Xcode requirement. The cost is that the macOS app looks "good Compose", not SwiftUI-native.

**Escape hatch, kept open on purpose.** Keep domain logic in `commonMain`, and keep JVM-only pieces (Anthropic SDK, JNA keychain) behind interfaces in `jvmCommon`. Kable, Ktor (Darwin engine) and Room all have `macosArm64` targets, so the core can compile to a Kotlin/Native framework later for a SwiftUI Mac shell if Mac polish disappoints. Do not build that in v1.

**Why not Tauri, despite OpenPlod (MIT, Tauri + Rust btleplug, experimental Android)?** It would need three languages (Rust, TypeScript, Kotlin), the Android UI would be a webview, Android background BLE transfer needs Kotlin anyway, and OpenPlod's Android app is experimental and pairs through the desktop. **Reuse OpenPlod's protocol knowledge, not its stack**: port `plaud-bridge` logic to Kotlin over Kable, keep the MIT notice, and follow its LICENSING.md.

---

## 2. Speech-to-text (English + Hindi + Hinglish, with diarization)

Pricing is batch/pre-recorded and was read from each vendor's own page on 2026-12-01 unless marked otherwise.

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

**Recommendation (MEDIUM confidence on the choice, HIGH on the facts):**
1. Build `SttProvider` (one interface, three implementations in v1: ElevenLabs, Sarvam, AssemblyAI). Each is one Ktor multipart upload + poll/callback. No vendor SDKs are needed.
2. **Phase-1 gate: bake-off** on 5 of the operator's real Plaud recordings (English, Hindi, Hinglish, 2+ speakers). Hand-correct about 5 minutes of each and score WER plus speaker-label accuracy. Deepgram's $200 credit and Soniox are cheap extras to include. Pick the default from data, not from vendor claims.
3. Expected default: **ElevenLabs Scribe v3** ($0.20/h, 15 h files, no chunking). Fall back to **Sarvam `codemix`** if Hinglish output is clearly better there. Sarvam's mixed-script output also suits the search design (see section 4).
4. Cost at 60 recorded hours/month: about US$12–24/month for STT.

---

## 3. LLM layer

**Current Claude models (official pricing page, 2026-12-01; all 1M context):**

| Model id | Input $/MTok | 5-min cache write | Cache read | Output $/MTok | Role in this app |
|---|---|---|---|---|---|
| `claude-opus-5-5` | $4 | $5 | **$0.20** (0.05x) | $20 | Default for summaries, "ask across library", idea discussion, memory consolidation |
| `claude-sonnet-5-5` | $2 | $2.50 | **$0.10** (0.05x) | $10 | Cheaper default option the user can pick |
| `claude-haiku-5-5` | $0.10 (≤100K prompt) / $0.50 (>100K) | $0.125 | $0.01 | $0.50 / $2.50 | Titles, tags, entity extraction in the background |

Batch API is −50% (good for re-processing a backlog). Claude 4.7+ tokenizer produces about 30% more tokens than older models.

**API behaviour that shapes the code (verified in the current Claude API reference):** On Opus 5.5, thinking **cannot be disabled**: use `output_config.effort` (`low` for summaries) and its default of `medium`. Forced `tool_choice` returns 400, so use **structured outputs (`output_config.format`)** for summary/action-item/mind-map JSON. **Citations** (`citations: {enabled: true}` on a document block) return `char_location` spans, which map back to transcript segment timestamps for "jump to the moment". Citations **cannot be combined with structured outputs**, so the Ask call uses citations and the summary call uses structured output. Prefill is removed. Use prompt caching with the transcript as a stable, cached prefix.

**Cost of summarizing a 1-hour recording (estimate; token counts are assumptions, not measurements):**
- Transcript: ~9,000 spoken words/hour → about **20K tokens** with speaker labels/timestamps (English, new tokenizer). Devanagari-heavy Hinglish could reach **~40–50K** (UNVERIFIED; measure with `count_tokens` in phase 1).
- One structured-output call that returns summary + action items + mind-map tree: ~3K output tokens plus ~2–5K thinking tokens.

| Scenario | Opus 5.5 | Sonnet 5.5 | Haiku 5.5 |
|---|---|---|---|
| 20K in / ~7K out (incl. thinking) | $0.08 + $0.14 = **~$0.22** | $0.04 + $0.07 = **~$0.11** | **~$0.006** |
| 50K in / ~7K out | $0.20 + $0.14 = **~$0.34** | **~$0.17** | ~$0.008 |
| +5 follow-up "ask" turns on the cached transcript (20K cache read each, ~1K out) | +5×($0.004 + $0.02) ≈ **+$0.12** | ≈ +$0.06 | negligible |

At 60 h/month on Opus 5.5, summaries cost about **$13–20/month**, well inside the US$200 credit. Library-wide chat and memory jobs are the variable part, so add a per-month spend meter in the app.

**Provider abstraction (YAGNI-sized):** Define one `LlmProvider` interface (`complete(structured)`, `stream(chat)`, `ask(with citations)`). v1 ships **one implementation: Claude via the Anthropic Java SDK**. Add an OpenAI-compatible implementation (openai-java **4.115.0** with a base-URL override, covering OpenAI, OpenRouter, Groq, Ollama, and Gemini's OpenAI-compatible endpoint, UNVERIFIED) only when the operator actually wants a second provider. **Do not adopt JetBrains Koog 1.4.0** for this: its README contradicts itself on Android support and does not mention prompt caching, citations or structured outputs, which are the three Claude features this app depends on.

---

## 4. Local storage + search

- **DB:** Room 3.0.3 on `BundledSQLiteDriver` (sqlite 2.7.1), with identical SQLite and FTS5 on Android and macOS. Audio files live in app storage, and the DB holds paths plus metadata.
- **Keyword search:** `@Fts5` table over transcript segments with **`TOKENIZER_TRIGRAM`**. Reason: Hindi arrives as Devanagari, Latin-script English and sometimes romanized Hindi. `unicode61` with diacritic removal can mangle Devanagari matras (UNVERIFIED, so test it), while trigram does substring matching in any script. The index is larger, which is irrelevant at personal scale.
- **Semantic search:** **Voyage `voyage-4`**: $0.06/MTok, **200M free tokens** (about 10,000 hours of transcripts), multilingual, dimensions 256/512/1024/2048, `int8` output. Store 512-d int8 vectors as BLOBs and do **brute-force cosine in Kotlin**. 50K chunks × 512 B ≈ 25 MB, scanned in milliseconds. Semantic search also bridges the "romanized query vs Devanagari transcript" gap that FTS cannot.
  - `// ponytail: brute force; add sqlite-vec via BundledSQLiteDriver.addExtension() past ~200K chunks`. sqlite-vec is **v0.1.9** (2026-03-31), still pre-1.0 and needs per-ABI native builds, so skip it in v1.
  - Alternatives: Gemini embeddings (price not captured, UNVERIFIED) or OpenAI. Claude has no embeddings endpoint.
- **Hybrid ranking:** reciprocal-rank fusion of FTS5 and vector hits. That is about 20 lines of code, with no library.

---

## 5. Google Drive

- **Scope: `drive.file` only.** It is **non-sensitive** and grants per-file access to files the app creates, which covers the "one folder per recording" backup completely. `drive` and `drive.readonly` are **restricted**: restricted-scope verification, policy compliance, and a **security assessment** if data is stored on or transmitted via servers. Never request them.
- **Personal-use trap:** an External-type OAuth app left in **"Testing"** gets **refresh tokens that expire after 7 days** for any scope beyond openid/email/profile, so `drive.file` is affected. Fix: switch the consent screen to "In production". With only a non-sensitive scope, that should need at most brand verification (the exact public-launch verification steps are UNVERIFIED; re-check before launch).
- **Android:** `AuthorizationClient.authorize()` with `DRIVE_FILE` (Play services Auth), triggered by a user action such as "Back up to Drive". Sign-in, if any, goes through Credential Manager as a separate flow.
- **macOS:** a "Desktop app" OAuth client, system browser + loopback redirect + PKCE via Ktor. Store the refresh token in the Keychain.
- **API:** Drive v3 REST via Ktor: resumable upload for audio, multipart for transcript/summary JSON+Markdown. No Google client library.

---

## 6. Mind maps

- **In-app: native Compose Canvas renderer** for a horizontal tree or radial layout (a few hundred lines). The LLM returns `{title, children[]}` via structured output. Pan/zoom/collapse use Compose gestures, and the same code renders on both platforms.
- **Why not embed markmap:** Compose Desktop has no built-in webview. `compose-webview-multiplatform` (2.0.3, last release 2025-08-30) relies on KCEF/Chromium on desktop, a large download (exact size UNVERIFIED), for one screen.
- **Export:** generate Markdown and render a **markmap 1.1.0** self-contained HTML file ("Open in browser" / saved to Drive), plus OPML/Markdown for XMind/Obsidian users.

---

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

**If the device route is Plaud cloud sync (no BLE):** drop Kable from v1. Everything else is unchanged, and Ktor handles the Plaud HTTP API (prior art: plaud-toolkit, Riffado).

**If the device route is direct BLE:** Kable on both platforms. The Android transfer runs in a foreground service (`connectedDevice` type) started from the UI. Exact Android 15+ FGS time limits are UNVERIFIED: the pitfalls research should confirm them. macOS needs `NSBluetoothAlwaysUsageDescription` in the packaged app's Info.plist (Compose `nativeDistributions.macOS.infoPlist`). **Test BLE with the packaged app (`runDistributable`), not `./gradlew run`.** Under `run`, the Bluetooth TCC permission is attributed to the terminal/java binary (UNVERIFIED behaviour).

**If privacy mode (no cloud STT) is requested later:** add sherpa-onnx (ASR + diarization, Kotlin APIs) on Mac first, then whisper.cpp for Hindi as an option.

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

1. Anthropic Java SDK on a real Android device: streaming + structured output + caching.
2. Kable JVM on macOS: connect to the Plaud Note Pro and pull one file (if the BLE route is chosen).
3. Desktop playback of the stored audio format with seek and 1.5x speed (ComposeMediaPlayer, else Concentus + `javax.sound`).
4. STT bake-off (5 recordings × 3–5 providers), plus `count_tokens` on a Hinglish transcript.
5. FTS5 trigram over Devanagari + Latin text on both platforms.

## Sources

All checked 2026-12-01.

Platform / libraries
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

Speech-to-text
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

LLM / embeddings
- https://platform.claude.com/docs/en/about-claude/pricing (all Claude prices, cache multipliers, batch, tokenizer note) — HIGH
- Claude API skill reference, model table cached 2026-11-03 and cross-checked against the pricing page above (Opus 5.5 thinking/effort, forced tool_choice 400, citations vs structured outputs) — HIGH
- https://docs.voyageai.com/docs/pricing (voyage-4 $0.06/M, 200M free) — HIGH
- https://docs.voyageai.com/docs/embeddings (dims, int8, multilingual) — HIGH

Google Drive / OAuth
- https://developers.google.com/workspace/drive/api/guides/api-specific-auth (drive.file non-sensitive; drive restricted + security assessment) — HIGH
- https://developers.google.com/identity/protocols/oauth2 (7-day refresh token in Testing) — HIGH
- https://developer.android.com/identity/authorization (AuthorizationClient + DRIVE_FILE) — HIGH

Local environment (this Mac, 2026-12-01): `xcodebuild -version` (CLT only), `java -version` (no JRE), `which flutter kotlin adb` (absent), `sw_vers` (macOS 27.2.1, arm64).
