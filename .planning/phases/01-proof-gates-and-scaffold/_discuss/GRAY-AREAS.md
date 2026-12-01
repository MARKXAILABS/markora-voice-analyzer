# Phase 1 gray areas (census, 2026-12-01) — numbering is stable; every agent and CONTEXT.md use these D-NN

| Category | # | Gray area | Why it matters |
|---|---|---|---|
| A Ingest | D-01 | How to attempt the official Plaud OAuth route as a third-party client: register our own OAuth client, reuse the public client the official `@plaud-ai/cli`/`@plaud-ai/mcp` use, or drive the official CLI as the probe | Decides whether Holo can legally and durably list/download audio; wrong choice = route that breaks or violates terms |
| A Ingest | D-02 | Stop condition: what evidence marks the official route "blocked" vs "works" | Gate 1 needs a command-backed verdict, not a hunch |
| A Ingest | D-03 | v4 web-API fallback probe method (OTP login vs token capture) and how we prove the phone's Plaud app stays signed in | Session eviction would make the fallback unusable day to day |
| A Ingest | D-04 | Credential handling during probes: who types logins/OTPs, where tokens live (Keychain / env, never repo), redaction in evidence | Claude must not enter the operator's passwords; tokens must not leak into git |
| A Ingest | D-05 | Exact facts gate 1 must record: region host, sign-in type, original vs transcoded audio + format, file size/hour, highlight markers, Starter-plan behaviour, rate limits | Phases 2/3 plan against these facts |
| A Ingest | D-06 | Firmware/BLE readout: read-only `plaude-archiver --probe-device` vs Plaud app About screen only; auto-update stays ON (operator decision) | BLE is deferred; any probe must not risk the device |
| B STT | D-07 | Golden-set composition: number, length, languages, speakers; storage location (never git) | Too small = noisy decision; audio is private |
| B STT | D-08 | How reference transcripts are hand-corrected (bootstrap from Deepgram output then operator fixes? script convention for references) | Reference quality bounds every score |
| B STT | D-09 | WER/CER definition for mixed-script Hinglish (normalisation, script-insensitive WER via transliteration, CER alongside) | Plain WER punishes correct words in the "other" script |
| B STT | D-10 | Speaker-accuracy metric (DER via pyannote.metrics vs speaker-attributed WER vs simple turn-label accuracy) and reference format | Diarization is a core value; metric must be computable cheaply |
| B STT | D-11 | Deepgram request matrix: `multi` vs `hi` vs `detect_language`, plus fixed options (smart_format, punctuate, diarize, utterances, keyterm, Nova-2 `hi` control?) | Decides the default STT-03 mode |
| B STT | D-12 | Output-script policy decision rule (Devanagari / romanised / mixed) and how "script consistency" is measured | Drives search, summaries and display everywhere later |
| B STT | D-13 | Token count of a 1-hour Hinglish transcript: which model's count_tokens, which transcript serialization (speaker labels, timestamps) | Sets Claude cost model and context strategy |
| B STT | D-14 | Scoring harness: language (Python vs Kotlin/JVM CLI), location in repo, response caching so re-runs do not re-pay Deepgram, single re-runnable command | SC-2 demands a re-runnable command |
| C Scaffold | D-15 | Gradle module layout (`:shared` with commonMain / jvmCommon / androidMain / desktopMain; `:androidApp`; `:desktopApp`; AGP 9 KMP Android library plugin) | Every later phase builds on it |
| C Scaffold | D-16 | Version pinning + day-zero fallback policy (CMP 1.13.0 vs 1.12.2, KSP↔Kotlin 2.4.21 pairing, Room 3.0.3) and what proof decides | Day-zero CMP and unverified KSP pairing are known risks |
| C Scaffold | D-17 | `APP_NAME` mechanism: source (gradle.properties / env var / `.env`), how it reaches Android label + desktop window/package name + code | Operator rule: rename = one-line change |
| C Scaffold | D-18 | Application ID / bundle ID / Kotlin package namespace (must survive a rename) | Changing applicationId later loses installed data |
| C Scaffold | D-19 | Recording-consent notice: wording owner, first-launch-only vs every launch, persistence, shared Compose UI | LEGAL-01 + SC-3 |
| C Scaffold | D-20 | Toolchain install + reproducibility: temurin@21, Android SDK packages/location, `adb`, Gradle wrapper, a bootstrap script | Nothing builds today on this Mac |
| C Scaffold | D-21 | Real-device proof on the Galaxy Z Fold8 Ultra: adb USB vs wireless, minSdk/targetSdk/compileSdk, evidence capture (screencap) | SC-3 requires a real device |
| C Scaffold | D-22 | CI: no git remote exists. Create private GitHub repo under MARKXAILABS + Actions (macOS/ubuntu) now, or local-only in Phase 1 | Global mandate says CI is the verdict where it exists |
| D Spikes | D-23 | Anthropic Java SDK on Android spike: model, R8/minify, streaming, structured output, proof of cache hit (`cache_read_input_tokens`), key injection without committing | SC-4; Android runtime support is UNVERIFIED |
| D Spikes | D-24 | FTS5 trigram spike: Room 3 `@Fts5` + BundledSQLiteDriver on both targets, corpus, <3-char query behaviour, test type (jvmTest + Android instrumented) | SC-4; search foundation |
| D Spikes | D-25 | macOS Opus playback spike: ComposeMediaPlayer vs Concentus + javax.sound, seek, 1.5x (pitch-preserving?), go criteria | SC-4; desktop player choice |
| D Spikes | D-26 | MP3 import spike: Android share intent (ACTION_SEND audio/*) and Compose Desktop drag-and-drop; test file source | SC-4 |
| D Spikes | D-27 | Spike code fate: throwaway `spikes/` vs grown into product modules | Avoids throwaway debt or premature architecture |
| D Spikes | D-28 | Evidence format/location: per-gate go/no-go files with exact command + output | Anti-fabrication: every claim needs a command |
| E Legal | D-29 | THIRD_PARTY.md scope and format (reused/ported code only vs all dependencies) | LEGAL-01 |
| E Legal | D-30 | AGPL check implementation (Gradle dependency licence report + source-header scan) that fails the build | SC-5 |
| E Legal | D-31 | Secrets hygiene: local.properties / env / Keychain for keys, gitleaks + detect-secrets pre-commit, `# pragma: allowlist secret` | API keys for Deepgram, Anthropic, Plaud tokens |
| F Process | D-32 | Plan breakdown and wave order: what runs without operator input (toolchain, scaffold, spikes, AGPL) vs blocked on operator (recordings, Plaud login, Deepgram key, phone) | Keeps Claude productive while operator inputs arrive |
| F Process | D-33 | Phase 1 spend cap (Deepgram credit, Claude tokens) | Cost constraint: stay inside $200/month Claude credit |
