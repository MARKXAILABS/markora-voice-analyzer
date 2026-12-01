# D-spine: generalist resolution of D-01..D-33 (Phase 1, Proof Gates and Scaffold)

Author: SPINE architect (control lens: internal consistency). Date: 2026-12-01.
Inputs read: BRIEF.md, GRAY-AREAS.md, ROADMAP.md:37-48 (Phase 1, SC-1..SC-5) and :14 (WIP cap), REQUIREMENTS.md:21 (STT-03), :88 (LEGAL-01), :120-136 (Out of Scope), PROJECT.md:78-89 (Key Decisions), research/SUMMARY.md:1-40, :175-200, :318-331, research/ARCHITECTURE.md:29-44, :92-103, :363-369, research/PITFALLS.md:20-48, :69-74, CLAUDE.md stack tables.

---

## 0. Facts re-verified in this session (some change the brief)

| # | Fact | Command / source | Effect |
|---|---|---|---|
| F1 | A JDK **does** exist, unregistered: Homebrew `openjdk` 27.0.1.1 (runs brew `gradle`) and keg-only `openjdk@17`. `/usr/libexec/java_home -V` still fails. | `gradle --version` → "Launcher JVM: 27.0.1.1 (Homebrew 27.0.1.1)"; `ls /opt/homebrew/opt/` | The brief's "no JDK" is wrong in the letter but right in effect. JDK 21 is still needed. JDK 27 must not leak into the build, so pin the daemon JVM (D-20). |
| F2 | The Homebrew `gradle` is **9.9.3**, not 9.6.0 | `gradle --version` | It is only used to generate the wrapper. The wrapper pins 9.6.0 (D-16, D-20). |
| F3 | `brew info openjdk@21` → stable 21.0.13.1, keg-only (no sudo). `temurin@21` cask also available, 21.0.13.1 (pkg installer, needs sudo). | `brew info` | D-20 picks the formula so Claude can install without the operator's password. |
| F4 | `ffmpeg`/`ffprobe` present; `opusenc`/`sox` absent; `uv` 0.13.0 present with managed CPython 3.12.15 / 3.14.8; system `python3` is 3.15.0 | `which`, `uv --version`, `ls ~/.local/share/uv/python` | D-14 pins Python 3.12 through uv. Wheels for a 3.15 interpreter are a risk; uv's managed 3.12 avoids it. |
| F5 | Official Plaud CLI `@plaud-ai/cli` 0.3.16 (published 2026-11-30 by a `@plaud.ai` maintainer). No `license` field. Hard-coded **public client** `client_f9e0b214-c11f-434b-8b95-c4497d1feb81`, overridable via `PLAUD_CLIENT_ID`/`PLAUD_CLI_CLIENT_ID`. `PLAUD_CLIENT_SECRET` defaults to "". Redirect `http://localhost:8199/auth/callback`. `codeVerifier` (PKCE-shaped). Tokens in `~/.plaud/tokens.json` + `tokens-identity.json`, config `~/.plaud/cli.yaml`. Headers `x-pld-region`/`x-pld-env`. Commands `login`, `files`, `file`, `audio`, `recordings get <id> --output <path>`. | `npm view @plaud-ai/cli …`; https://unpkg.com/@plaud-ai/cli@0.3.16/dist/index.js (offset 665000) | D-01: the CLI is a ready-made probe for the API itself. Plaud's docs describe **no** self-serve OAuth registration for third-party apps (D-01, D-02). |
| F6 | Plaud developer docs: credentials for third parties come from a **partner application** (https://dev.plaud.ai/contact) → portal → "Embedded SDK Application" (client id/secret). That is the Embedded/device-binding programme, which is out of scope (REQUIREMENTS.md:126). The CLI doc page (https://docs.plaud.ai/plaud-mcp-cli/cli.md) says nothing about third-party clients. `plaud audio <id>` returns a 24 h URL. | WebFetch of docs.plaud.ai quickstart, llms.txt, cli.md | D-01/D-02: "register our own OAuth client" has no documented path today. |
| F7 | Deepgram Nova-3 `language=multi` accepts repeatable **`language_hint`** (Nova-3 only; "Hints bias detection but don't restrict it"; an invalid code returns HTTP 400). Nova-3 and Nova-2 both list monolingual `hi`. | https://developers.deepgram.com/docs/multilingual-code-switching ; /docs/models-languages-overview | D-11 adds a `multi`+hints arm. |
| F8 | GitHub `MARKXAILABS` is a **User** account, not an org. The 17 self-hosted runners are registered to repo `markx-ai-voice-platform` only. | `gh api user --jq .type`; `gh api repos/MARKXAILABS/markx-ai-voice-platform/actions/runners` | D-22: Holo cannot use them without registering new runners, and the global rule says new runners need operator approval. The default is GitHub-hosted ubuntu. |
| F9 | AGP 9: "the Kotlin Multiplatform Gradle plugin stops being compatible with the `com.android.application` and the `com.android.library` plugins". The shared module uses `com.android.kotlin.multiplatform.library` with a separate `androidApp` module. That plugin "doesn't support build variants". | https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html | D-15 needs three modules. |
| F10 | KSP 2.3.14 (2026-11-13) fixes the 2.3.13 concurrency regression. jk1 Gradle-License-Report v3.1.6 released 2026-12-01 (day zero), v3.1.5 2026-11-01. CycloneDX gradle plugin 3.6.1. Concentus GitHub licence = NOASSERTION. Sonic (waywardgeek) = Apache-2.0. | `gh api …/releases`, `gh api repos/…` | D-16, D-25, D-30. |
| F11 | Claude prompt-cache minimum is 512 tokens on Opus 5.5 / Sonnet 5.5 / Haiku 5.5 ("check the prompt caching docs before relying on their values"). Haiku 5.5 supports structured outputs. | claude-api skill `shared/prompt-caching.md:131-135`, `shared/tool-use-concepts.md:540` | D-23 uses a ≥2K-token prefix to clear the minimum with margin. |
| F12 | The repo has no `.gitignore` and no `.pre-commit-config.yaml`. | `ls -a` | D-31 creates both in the first commit. |

---

## 1. Resolutions

### A. Ingest

#### D-01: Probing the official Plaud OAuth route as a third-party client
**Selected:** a two-step probe. Shipping Plaud's client id inside Holo is not part of it.
1. **Step A, the API on this account (no Holo code).** The operator installs and runs Plaud's own CLI (`npx -y @plaud-ai/cli@0.3.16 login`, then `files`, `file <id>`, `recordings get <id> --output …`). This proves the developer API serves *this* account (region, plan, original vs transcoded audio) and harvests the D-05 facts. It is the tool Plaud built for exactly this user, so there is no terms question.
2. **Step B, a third-party client.** A ~60-line stdlib Python probe (`tools/plaud-probe/official.py`) runs the same PKCE authorize → token → list → get flow with a **client id that is not Plaud's**. If none can be obtained, the probe sends a deliberately unregistered client id and captures the authorize/token error verbatim. That captured error is the "route shown blocked (error captured)" that SC-1 asks for.
3. In parallel, on day 0, the **operator** (not Claude, which never sends messages on the operator's behalf) asks Plaud through https://docs.plaud.ai/plaud-mcp-cli/contact.md whether a personal third-party app can get an OAuth client for the developer API.

**Rationale:** SC-1 says "a third-party OAuth client". Driving Plaud's CLI proves the API, not the third-party path. Reusing the CLI's public client id (F5) from Holo would technically work (public PKCE client, localhost redirect), but it impersonates Plaud's own client. If Plaud revokes or rotates it, every install breaks silently, and it is a terms question only the operator can accept (open question Q1). Step A costs nothing and unblocks the golden-set audio for D-07, which removes a dependency between gates 1 and 2.
**Claude's discretion:** the probe language (Python stdlib, consistent with D-14) and the exact redaction of CLI output.

#### D-02: Stop condition for "works" vs "blocked"
**Selected:** a three-valued verdict recorded in `evidence/G1-ingest.md`:
- **OFFICIAL-GO**: Step B lists ≥1 recording and downloads one `audio` file whose SHA-256 matches a second download of the same URL, using a client id issued to us.
- **OFFICIAL-BORROWED-ONLY**: the API works (Step A green) but only through Plaud's own client id. This is **treated as blocked for the build decision** unless the operator explicitly accepts the borrowed client (Q1).
- **BLOCKED**: Step B's captured error (HTTP status + body, redacted) **and** no client id from Plaud within **7 calendar days** of the operator's day-0 request.

On BORROWED-ONLY or BLOCKED, run the v4 fallback (D-03). Phase 2 then builds against v4 behind `PlaudSource`, and the official route becomes a drop-in upgrade if Plaud answers.

**Rationale:** a time box keeps Phase 1 from waiting on a vendor inbox. The roadmap already lets Phase 2's vault and import work start while gate 1 is open (ROADMAP.md:53).
**Claude's discretion:** the wording of the evidence file.

#### D-03: v4 fallback probe method and phone-session proof
**Selected:** the sign-in type decides the method. The operator states it on day 0 (Q3).
- **Email account → email OTP** (`/auth/otp-send-code`, `/auth/otp-login`, ARCHITECTURE.md:31). The operator runs the probe in their own terminal and types the code. Claude never sees it.
- **Google/Apple account → captured web session.** The operator signs in at web.plaud.ai in their own browser and stores the `pld_ut` token in the Keychain themselves (ARCHITECTURE.md:32, :35: OTP returns zero recordings for these accounts).
- **Never password login.** It evicts the phone session (ARCHITECTURE.md:33).

**Phone-session proof (objective, command-backed):** (1) note the probe login time T0. (2) The operator makes a new ~10 s recording and lets the phone app sync it. (3) The probe lists recordings again and finds an item with `created > T0`. A phone app that was signed out cannot upload, so a new item after T0 proves the phone app is still signed in and syncing. The operator also screenshots the Plaud app's recording list as secondary evidence. Run the same check after the official CLI login in D-01 Step A.
**Rationale:** "did the phone get logged out" is otherwise a hunch. A post-login upload is a measurement.
**Claude's discretion:** the probe structure and the region redirect (`-302`, ARCHITECTURE.md:29).

#### D-04: Credential handling during probes
**Selected:**
- The operator types every login, OTP and API key. Claude only runs commands that read secrets from the macOS Keychain: `security find-generic-password -s holo-dev -a <NAME> -w`. The operator adds each one with `security add-generic-password -s holo-dev -a <NAME> -w`, which prompts for the value.
- Plaud's CLI keeps its own tokens in `~/.plaud/` (F5), outside the repo.
- Evidence never contains token values: at most the first 4 characters plus `sha256[:8]`, presigned URLs cut at `?`, and recording **names replaced by file IDs** (names can be private).
- gitleaks runs on every commit (D-31), and on the evidence directory in CI.

**Rationale:** these are operator rules from the brief, plus the privacy constraint: evidence is committed to git, so private titles must not be.
**Claude's discretion:** the exact redaction helper.

#### D-05: Facts gate 1 must record
**Selected:** a fixed table in `G1-ingest.md`, each row with the command that produced it:
1. Account region / API host, and the `x-pld-region` value.
2. Sign-in type (email / Google / Apple).
3. Plaud plan (Starter or paid), as stated by the operator from the app.
4. Whether `get_file` / v4 `objects[]` offers **original** (`audio`) and/or `audio_transcoded`.
5. Container/codec/sample rate/channels via `ffprobe`.
6. Bytes per hour (size ÷ duration on ≥2 files).
7. Presigned URL lifetime (from the URL's `X-Amz-Expires`, or the docs' "24 hours").
8. Whether two downloads are byte-identical (SHA-256).
9. Whether highlight markers are present (field name, or "absent").
10. Total recording count vs the count shown in the Plaud app (seeds SYNC-05).
11. Pagination shape (cursor/page).
12. Rate-limit headers seen. Observed only, no stress test.
13. Whether the recording timestamp includes a time zone.
14. Phone-session result (D-03).

**Rationale:** Phases 2 and 3 plan against exactly these. Items 4 and 5 also gate D-25. Items 6 and 10 feed STT-11 and SYNC-05.
**Claude's discretion:** extra fields if they come back for free.

#### D-06: Firmware / BLE readout
**Selected:** **Plaud app About screen only.** The operator reads the firmware version and states it, or screenshots it. **No BLE probe in Phase 1.** BLE protocol is recorded as "not read (BLE deferred)", which SC-1 permits ("if readable"). Firmware auto-update stays ON (operator override).
**Rationale:** `plaude-archiver --probe-device` means building a Swift app, keeping the phone app disconnected from the device, and the RSA `gen_key` flow (ARCHITECTURE.md:53-66). That risk and effort buys nothing until the deferred BLE phase.
**Claude's discretion:** none.

### B. STT evaluation

#### D-07: Golden-set composition and storage
**Selected:**
- **6 clips, each 5–8 min (~40 min total):** 2 English, 2 Hindi, 2 Hinglish. At least 3 clips have 2+ speakers, and at least 1 has 3+.
- Cut with `ffmpeg -ss … -t … -c copy` from real Plaud recordings. Source: D-01 Step A download or a Plaud app export.
- **Plus 1 untouched ~60-min Hinglish recording, used only for D-13.** It has no reference, so it costs no correction time.
- Clip IDs `G01…G06` (no titles).
- Storage: `~/HoloGolden/` (audio, references, Deepgram cache, ledger), **outside the repo**. `.gitignore` also blocks `*.ogg *.opus *.mp3 *.wav *.m4a` and `golden/`. The operator backs the folder up to their own Drive by hand.
- Minimum fallback if correction time is short: 3 clips, one per language, Hinglish with 2+ speakers.

**Rationale:** the real constraint is the operator's correction time (~4–6× real time for Hinglish, so ~3–4 h for 40 min). Splitting the token-count file out of the reference set removes the most expensive item from the hand-correction load.
**Claude's discretion:** cut points (avoid long silences), and validating clip lengths with ffprobe.

#### D-08: How references are produced
**Selected:**
- **Bootstrap each draft from a non-candidate config:** Deepgram **Nova-2** (`hi` for Hindi/Hinglish clips, `en` for English). The operator corrects while listening.
- **Candidate outputs stay hidden from the operator until every reference is frozen**, and the harness refuses to print them before that. Freezing records `sha256` of each reference file in `refs.lock`.
- **Reference convention (load-bearing for D-12):** Hindi-origin words in **Devanagari**, English-origin words in **Latin**, as spoken, with no fixes to grammar or disfluencies beyond dropping fillers ("um", "उम").
- One speaker turn per line, `S1: …`, with speakers numbered by first appearance.
- File: `G0x.ref.txt`, UTF-8 NFC.

**Rationale:** drafting from a candidate biases WER toward that candidate. Nova-2 is not a candidate, so every candidate starts equal. The script convention doubles as a free word-class label (Hindi vs English), which D-12 needs.
**Claude's discretion:** the draft-to-reference helper (pre-format into `S1:` lines).

#### D-09: WER/CER for mixed-script Hinglish
**Selected:** report three numbers. The **decision metric is #2.**
1. **Raw WER**: NFC, casefold, strip punctuation and Devanagari danda, numbers as returned.
2. **Script-insensitive WER**: both sides transliterated Devanagari→Latin (`indic-transliteration`, ITRANS), then a small **fold**: aa→a, ii/ee→i, uu/oo→u, w→v, drop anusvara/chandrabindu/nukta marks, collapse doubled consonants, then WER.
3. **Folded CER** on #2's form.

Numbers are normalised digits ↔ words only in #2 (a fixed 0–100 table for en+hi). Report per clip and pooled (total errors ÷ total reference words, not a mean of clip WERs).
**Rationale:** plain WER punishes "phone" vs "फ़ोन". Folding absorbs romanisation spelling variance (kya/kyaa). Pooling avoids letting 5-minute clips dominate.
**Claude's discretion:** extending the fold table, but every rule needs a unit test in `tools/stt-eval/tests/`.

#### D-10: Speaker-accuracy metric
**Selected:** **speaker-attributed word accuracy (SWA)**, using **no timestamps in the reference**:
- Align hypothesis words to reference words with the D-09 #2 alignment.
- Over the matched words, pick the hypothesis→reference speaker mapping that maximises agreement (brute-force permutations; ≤4 speakers is at most 24).
- SWA = matched words with the correct speaker ÷ matched words.
- Also report the speaker-count error (|hyp speakers − ref speakers|).
- Skip DER and pyannote.metrics.

**Rationale:** DER needs a time-aligned reference segmentation the operator would have to mark by hand. SWA reuses the `S1:` lines from D-08 and is about 30 lines of Python.
**Claude's discretion:** whether to add Deepgram's `utterances` boundaries for display.

#### D-11: Deepgram request matrix
**Selected:** all arms use `model=nova-3` unless noted, with fixed options `diarize=true&smart_format=true&punctuate=true&utterances=true`. **No `keyterm`** (STT-05 is Phase 4; keep the baseline clean).

| Arm | Query | Role |
|---|---|---|
| A | `language=multi` | STT-03 default candidate |
| B | `language=multi&language_hint=hi&language_hint=en` | new candidate (F7) |
| C | `language=hi` | STT-03 named alternative |
| D | `detect_language=true` | SC-2 named |
| N | `model=nova-2&language=hi` (Hindi/Hinglish) / `en` (English) | draft source (D-08) + control. **Not eligible to win.** |

That is 5 arms × 6 clips = 30 requests on ~40 min of audio.

**Default-mode decision rule:** lowest pooled script-insensitive WER on the **Hinglish + Hindi clips**. If two arms are within **2.0 WER points absolute** (about the noise floor at ~5–6K reference words), prefer the arm with higher SWA, then the simpler query (A over B). English clips must not regress more than 2 points vs the best arm on English, or the rule records "pin `en` for English-only recordings" as a STT-03 user option.
**Rationale:** SC-2 names multi / hi / detect_language. `language_hint` is a cheap fourth arm that may beat plain `multi` on Hinglish. The noise-floor tie-break stops the operator acting on a difference the data cannot resolve.
**Claude's discretion:** `paragraphs=true` if useful for display. It does not affect scoring.

#### D-12: Output-script policy decision rule
**Selected:**
- **Store Deepgram's output verbatim, always.** The policy decides display and search behaviour, never rewrites the source.
- **Script-consistency metric:** for matched words, the share of Hindi-class reference words (Devanagari in the reference) rendered in Devanagari, and of English-class words rendered in Latin, reported separately.
- **Rule:** if the winning arm has ≥90% on both, the policy is **"mixed, as returned (codemix)"**. If Hindi-class Devanagari is <90% because the model romanises Hindi, the policy is **"as returned + a romanised folded shadow column for search and LLM input"** (built with D-09's fold) in Phases 3/6. If English-class Latin is <90% because English is rendered in Devanagari, the same shadow plus a flag to re-evaluate arm C vs A.
- The output is one sentence in `G2-stt.md`.

**Rationale:** the D-08 reference convention makes this metric free. Storing verbatim keeps re-transcription and edits lossless (STT-06).
**Claude's discretion:** none.

#### D-13: Token count of a 1-hour Hinglish transcript
**Selected:**
- Transcribe the D-07 60-min file with the **two leading arms** (about $0.62 total).
- Serialise it the way Phase 4 will most likely send it: **one line per Deepgram utterance, `[hh:mm:ss] S1: text`** (utterance start time, no word timestamps).
- Call `messages.count_tokens` (free) for **`claude-opus-5-5`, `claude-sonnet-5-5`, `claude-haiku-5-5`**.
- Also report the bare-text count, for comparison.
- Record the counts plus a $ estimate for one summary call at the CLAUDE.md prices.
- Mark the serialization "provisional". Phase 4 recounts for free if it changes.

**Rationale:** SC-2 asks for the number. The serialization is the main variable after script (SUMMARY.md:330 ranges 13K–50K). Counting on all three models costs nothing and settles whether they share a tokenizer.
**Claude's discretion:** the counting script uses the official Python `anthropic` SDK inside the D-14 harness (`uv` dependency). That is consistent with the claude-api skill's "use the official SDK for the project's language" rule.

#### D-14: Scoring harness
**Selected:**
- **Python 3.12 pinned via `uv`**, at `tools/stt-eval/` (`pyproject.toml` + `uv.lock`). Dependencies: `jiwer`, `indic-transliteration`, `httpx` (or stdlib), `anthropic`, `pytest`.
- Three subcommands:
  - `fetch` pays Deepgram. It refuses if the response is already cached, or if the ledger plus the estimate exceeds the D-33 cap.
  - `score` reads cache + refs only and never touches the network. **This is the re-runnable command for SC-2.**
  - `tokens` is D-13.
- Single entry point: `uv run --project tools/stt-eval stt-eval score --golden ~/HoloGolden --out .planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.json`.
- Cache key: `~/HoloGolden/cache/deepgram/<sha256(audio)>/<sha256(sorted query string + model)>.json`, holding the raw response verbatim plus a request-meta sidecar (time, request_id, duration, billed minutes).
- `pytest` unit tests on **synthetic strings only** (fold, WER pooling, SWA permutation) run in CI. Private audio never goes to CI.

**Rationale:** no JDK is needed to start it (D-20 is not on its critical path), jiwer already exists, and Phase 3 SC-1 ("match the Phase 1 WER") can feed app-exported Deepgram JSON into the same `score` command. A Kotlin CLI would mean writing WER, alignment and transliteration from scratch for a measurement tool that is not product code (D-27).
**Claude's discretion:** internal layout. It stays one package, with no plugin system.

### C. Scaffold

#### D-15: Gradle module layout
**Selected:** three modules, all Kotlin DSL, one version catalog `gradle/libs.versions.toml`.
- **`:shared`**: KMP library. Plugins: `org.jetbrains.kotlin.multiplatform`, `com.android.kotlin.multiplatform.library`, `org.jetbrains.compose` + compose compiler, KSP, Room 3. Targets: `androidLibrary { … }` and `jvm("desktop")`. Source sets: `commonMain` (UI incl. consent, Room DB + FTS entity), `androidMain`, `desktopMain`, `commonTest`, `desktopTest` (jvm), and Android **device tests** (`withDeviceTest {}` on the KMP-android target, or `:androidApp` `androidTest` if the plugin misbehaves).
- **`:androidApp`**: `com.android.application`, holds `MainActivity`, manifest, and the share-intent filter (F9: the entry point must live here).
- **`:desktopApp`**: `org.jetbrains.kotlin.jvm` + `org.jetbrains.compose`, holds `main()` and `compose.desktop.application { nativeDistributions … }`.
- **No `jvmCommon` source set in Phase 1.** Nothing in Phase 1 needs JVM-only libraries from shared code. The Anthropic spike is Android-only (SC-4) and lives in `:androidApp` `androidTest`. Add `jvmCommon` (android+desktop intermediate) in Phase 4, when `LlmProvider` moves into shared code. That is a ~5-line change.

**Rationale:** F9 forces the app module split. `jvmCommon` is speculative until a shared JVM-only call site exists (ponytail).
**Claude's discretion:** Gradle convention plugins. **None in Phase 1**: three build files do not justify `build-logic/`.

#### D-16: Version pins and day-zero fallback
**Selected:**
- Pin exactly the CLAUDE.md stack: Kotlin 2.4.21, CMP 1.13.0, AGP 9.5.3, Gradle wrapper **9.6.0**, KSP **2.3.14**, Room 3.0.3, sqlite-bundled 2.7.1, Ktor 3.6.2, anthropic-java 3.16.0. Never a pre-release.
- **Proof that decides:** `./gradlew :shared:desktopTest :androidApp:assembleDebug :desktopApp:run`-equivalent headless check. The Room FTS5 test in D-24 forces KSP code generation, so KSP↔Kotlin pairing is proven by a passing `desktopTest`, not by reading release notes.
- **Fallback ladder, one change per attempt, each attempt logged in `G3-scaffold.md`:** (1) CMP 1.13.0 → 1.12.2 if the failure is in Compose. (2) If the failure is KSP-related: KSP stays 2.3.14 (not 2.3.13, which has the concurrency regression, F10), first try `ksp.useKSP2=true`/defaults, then Kotlin 2.4.21 → the previous 2.4.x patch. (3) Only then Room 3.0.x patch. Never two bumps in one attempt.
- Gradle 9.6.0 even though 9.9.3 is installed (F2), because AGP's tested line is the locked stack.

**Rationale:** a command-backed fallback, not a reading-based one.
**Claude's discretion:** catalog naming.

#### D-17: `APP_NAME` mechanism
**Selected:**
- **Source:** one line in the repo-root `gradle.properties`: `holo.appName=Holo`. No env var, no `.env`.
- **Reaches:**
  - Android label via `resValue("string", "app_name", …)` in `:androidApp`. The manifest uses `@string/app_name`.
  - Desktop `packageName` + window title via `nativeDistributions.packageName` and a generated constant.
  - Code via a ~10-line Gradle task in `:shared` that writes `commonMain` `object AppInfo { const val NAME = "…" }` into `build/generated/…` and registers it as a source dir.
- **Automatic check (part of `./gradlew check` and CI):** fail if the literal name appears in any `*.kt`/`*.kts`/`*.xml` outside `build/`. The check reads the value from `gradle.properties`, so it survives a rename.

**Rationale:** the operator's rule is "rename = one-line change". The grep check turns that rule into an enforced property (global WIP rule: "a mistake that repeats becomes an automatic check"). BuildKonfig-style plugins add a dependency for 10 lines of work.
**Claude's discretion:** task naming.

#### D-18: applicationId / bundle ID / package namespace
**Selected:** one **name-neutral** reverse-DNS root, used for all three: Android `applicationId`, macOS `bundleID`, and Kotlin package root. **Default `com.markxailabs.companion`** (derived from the GitHub account, not the product name), with namespace `com.markxailabs.companion` (+ `.shared`, `.android`, `.desktop`). **Frozen after the first device install.** The operator confirms the domain root (Q4).
**Rationale:** changing `applicationId` later orphans installed data (GRAY-AREAS D-18). Tying it to the product name defeats D-17.
**Claude's discretion:** sub-package names.

#### D-19: Recording-consent notice
**Selected:**
- A shared Compose `ConsentNotice` in `commonMain`, shown **on first launch and again whenever the notice version changes**, as a blocking full-screen card with one "I understand" button.
- Acknowledgement persisted as a marker file `consent_v1.ack` in the app data dir. `expect fun appDataDir()`: Android `filesDir`, macOS `~/Library/Application Support/<APP_NAME>/`. No DataStore or Room for one flag.
- Wording: Claude drafts plain text ("Recording people may need their consent where you live. You are responsible for getting it."). **The operator approves the wording (Q5).** It is not legal advice.
- Reachable later from Settings (Phase 2, not built now).
- **Proof for SC-3:** a desktop `runComposeUiTest` asserting shown → ack → not shown (CI), plus real first-launch screenshots on both devices (`adb exec-out screencap -p`; macOS `screencapture -l <windowid>`) in `G3-scaffold.md`.

**Rationale:** LEGAL-01 + SC-3 with the least code. Versioning lets wording changes re-prompt.
**Claude's discretion:** layout and typography (Material 3 defaults).

#### D-20: Toolchain install and reproducibility
**Selected:** an idempotent `scripts/bootstrap-macos.sh`, committed.
- `brew install openjdk@21` (keg-only, **no sudo**, F3).
- Uses the **already installed** `android-commandlinetools` cask as `ANDROID_HOME` (`/opt/homebrew/share/android-commandlinetools`). Do not create a second SDK at `~/Library/Android/sdk`.
- `sdkmanager "platform-tools" "platforms;android-37" "build-tools;<AGP default>"`. This gives `adb`.
- Writes machine-local `local.properties` (`sdk.dir=…`, gitignored) and prints the `JAVA_HOME`/`ANDROID_HOME` exports.
- Pins the Gradle daemon JVM with `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=21`), so the Homebrew JDK 27 (F1) can never run the build.
- Generates the wrapper with `gradle wrapper --gradle-version 9.6.0`.
- **Android SDK licence acceptance is the operator's action** (`sdkmanager --licenses`). Accepting terms needs their explicit yes. The script stops and tells them to run it.

**Rationale:** with no sudo, Claude runs the whole bootstrap except licence acceptance. The daemon-JVM pin closes the F1 trap. CI uses `actions/setup-java` (temurin 21) + `android-actions/setup-android`, so "JDK 21" holds on both sides.
**Claude's discretion:** a temurin cask instead, if the operator prefers and types the sudo password.

#### D-21: Real-device proof on the Fold8 Ultra
**Selected:**
- **USB adb.** The operator enables Developer options + USB debugging and accepts the RSA prompt. Wireless adb is optional later.
- `minSdk 26`, `compileSdk 37` (AGP 9.5.3 max), `targetSdk 37`.
- Read the device API with `adb shell getprop ro.build.version.sdk`. If the device reports a lower API, targetSdk stays 37 (allowed) unless install fails.
- Evidence: `adb devices -l`, `getprop ro.product.model ro.build.version.release ro.build.version.sdk`, `./gradlew :androidApp:installDebug` output, consent screenshot via `adb exec-out screencap -p`, inner screen only. Cover screen and fold layout are Phase 8.
- **Debug build only** in Phase 1.

**Rationale:** the smallest proof of SC-3 on the real device.
**Claude's discretion:** the screenshot naming.

#### D-22: CI
**Selected:**
- **Create the private GitHub repo `MARKXAILABS/holo` now** (operator confirms the name, Q6; a rename later keeps redirects), and push `main`.
- Phase 1 lands through a PR, so ROADMAP.md:14 ("merged and green in CI") is satisfiable. **Without a remote, the roadmap's own WIP rule can never be met.**
- One workflow `.github/workflows/ci.yml` on **GitHub-hosted `ubuntu-latest`** (F8: no shared self-hosted runners for this repo), on PR and push to main. Steps: gitleaks; `./gradlew check` (desktopTest incl. FTS5 + consent UI test, `:androidApp:assembleDebug` + unit tests, licence check, AGPL scan, APP_NAME literal check); `uv run --project tools/stt-eval pytest`.
- **No macOS runners** (billed at a multiplier). Device-only and Mac-only proofs (D-21, D-23, D-24 device half, D-25, D-26) are evidence files, not CI jobs.

**Rationale:** the global mandate makes CI the verdict where it exists, and the roadmap requires it. Linux covers every JVM check.
**Claude's discretion:** caching (`gradle/actions/setup-gradle`).

### D. Spikes

#### D-23: Anthropic Java SDK on Android
**Selected:**
- An instrumented test `:androidApp/src/androidTest/.../AnthropicSpikeTest.kt` on the Fold8. **Model `claude-haiku-5-5`** (cheapest, supports streaming, structured outputs and caching, F11; use `Model.of("claude-haiku-5-5")` if 3.16.0 lacks the constant).
- Three assertions:
  1. **Streaming:** ≥2 text deltas arrive before the final message.
  2. **Structured output:** `output_config.format` JSON schema `{title, actionItems[]}` parses into a Kotlin data class.
  3. **Cache:** the same ≥2,000-token system prefix (synthetic text, not private data) with `cache_control` is sent twice within 5 min. Call 1 `cache_creation_input_tokens > 0`, call 2 `cache_read_input_tokens > 0`.
- **One extra `claude-opus-5-5` streaming call** as a smoke test of the product default model.
- Key injection: `./gradlew :androidApp:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.anthropicKey="$(security find-generic-password -s holo-dev -a ANTHROPIC_API_KEY -w)"`. The key is never in the APK, `local.properties` or git.
- **Minify off** for the gate. One `assembleRelease` with R8 on, then running the same test against it, is recorded as a **finding, not a gate** (Phase 4 owns keep-rules).
- Evidence: the JUnit XML + the usage numbers.

**Rationale:** SC-4 asks for exactly these three behaviours on a real device. Haiku keeps the spend under $0.05.
**Claude's discretion:** the test structure and the schema.

#### D-24: FTS5 trigram
**Selected:**
- **One** Room 3 `@Fts5(tokenizer = TOKENIZER_TRIGRAM)` entity + DAO in `:shared` `commonMain`, on `BundledSQLiteDriver`.
- **One** shared test body, run as `desktopTest` (CI) and as the Android device test (evidence).
- Corpus: about 20 **synthetic** lines, committed: Devanagari, Latin, mixed codemix, and one romanised Hindi line. Assert hits for:
  - a Devanagari substring (≥3 codepoints, including a matra);
  - a Latin substring;
  - a cross-script miss documented as expected (romanised query vs Devanagari text → **no hit**, which is why D-12's shadow column exists);
  - **queries <3 chars return nothing from trigram**, so the test pins the fallback: `LIKE '%q%'` on the content table for 1–2-char queries.
- Also assert `sqlite_version()` matches on both targets.

**Rationale:** SC-4, on both targets, with one test body, and the expected limits made explicit instead of discovered in Phase 6.
**Claude's discretion:** the corpus text.

#### D-25: macOS Opus playback
**Selected:** an ordered try, stopping at the first that passes all criteria:
1. ComposeMediaPlayer `composemediaplayer-audio` 0.11.4.
2. **Concentus** (pure-Java Opus decode) + **Sonic** (Apache-2.0 time-stretch, F10) + `javax.sound.sampled.SourceDataLine`.

**Go criteria** (all measured on the M5 Pro in a small debug window in `:desktopApp`):
- (a) plays an Ogg/Opus file to the end;
- (b) seeks to 50% and to 90% and resumes within 1 s, position error ≤0.5 s;
- (c) **1.5x with pitch preserved** (resampled "chipmunk" speed is a no-go; operator ear check plus an FFT-free check that output duration ≈ input ÷ 1.5);
- (d) no audible glitch over 5 min.

**Test file:** first a synthetic Ogg/Opus from `ffmpeg -c:a libopus` (F4). The **final verdict needs a real Plaud file from gate 1** (D-05 #4–5). If gate 1 shows the cloud only serves transcoded non-Opus audio, the verdict states "Opus needed only for BLE (deferred); desktop player choice = <winner> on the served format".
**Rationale:** SC-4 names this pair. ComposeMediaPlayer's JVM playback rate is "a roadmap item" (CLAUDE.md), so the realistic winner is likely option 2, and Sonic is the smallest pitch-preserving stretch. Concentus licence metadata is NOASSERTION (F10), so verify its LICENSE file before use (D-29/D-30).
**Claude's discretion:** buffer sizes.

#### D-26: MP3 import spike
**Selected:** built as **minimal product code**, because Phase 2 SC-2 needs the same paths:
- Android `:androidApp` `intent-filter` for `ACTION_SEND` + `ACTION_SEND_MULTIPLE` with `audio/*`. It copies the content URI into app storage, computes SHA-256, and shows name + hash.
- Desktop: Compose `onExternalDrag`/drag-and-drop target in `:desktopApp` doing the same.
- **Test file:** a synthetic MP3 (`say -o t.aiff …; ffmpeg -i t.aiff t.mp3`) **plus** a real MP3 exported from the Plaud app by the operator.
- **Evidence:** the hash shown in-app equals `shasum -a 256` of the source, a screenshot of each platform, and the operator performs the share-sheet tap on the phone.

**Rationale:** the proof and the Phase 2 starting point are the same ~80 lines.
**Claude's discretion:** UI.

#### D-27: Spike code fate
**Selected:** **"grow, don't throw", with no `spikes/` directory and no second Gradle build.**
- **Product modules** get only code Phase 2+ will keep: scaffold, consent, the FTS entity, import receivers, the player wrapper if it wins.
- **Proof-only code lives as tests:** the Anthropic `androidTest` (kept, opt-in, excluded from CI by needing the key arg), FTS tests (kept as regression tests).
- **`tools/`** (Python, not Gradle): `stt-eval` (kept, Phase 3 reuses it) and `plaud-probe` (kept until Phase 2's Kotlin `PlaudSource` passes its contract test, then deleted).
- Any spike code not graduated is **deleted in the phase-close commit**, listed in the SUMMARY.

**Rationale:** avoids both throwaway debt and premature architecture. It is consistent with D-14 (Python tools), D-15 (no `jvmCommon` yet) and D-26 (import = product code).
**Claude's discretion:** none.

#### D-28: Evidence format and location
**Selected:**
- `.planning/phases/01-proof-gates-and-scaffold/evidence/` with one file per gate: `G1-ingest.md`, `G2-stt.md` (+ `G2-stt.json` from `score`), `G3-scaffold.md`, `G4a-anthropic-android.md`, `G4b-fts5.md`, `G4c-macos-playback.md`, `G4d-mp3-import.md`, `G5-legal.md`, plus `README.md`: a 5-row table mapping SC-1..SC-5 → file → verdict.
- Each gate file has a fixed header: **Verdict** (GO / NO-GO / BLOCKED / BORROWED-ONLY for G1), date, `git rev-parse HEAD`, then for each claim: the **exact command**, then **verbatim output** (trimmed, redacted per D-04), then artifacts (screenshots, JUnit XML) stored beside it.
- **No private content is committed:** metrics and IDs only, no transcript text, no recording titles.
- A claim without a command is written `MEASUREMENT UNAVAILABLE — <what is needed>` (global anti-fabrication rule).

**Rationale:** each of SC-1..SC-5 maps to exactly one file, and verification is a read of that file plus a re-run of its commands.
**Claude's discretion:** the screenshot format (PNG).

### E. Legal

#### D-29: THIRD_PARTY.md scope and format
**Selected:**
- **Hand-written, scoped to reused or ported code and algorithms**: copied source, ported logic (later plaude-archiver/OpenPlod), embedded algorithms (Sonic if vendored), and **reference-only sources** (Riffado AGPL: "facts learned, no code copied"). Each row: component, origin URL + commit/tag, licence (SPDX), files in this repo, nature (copied / ported / reference-only), notice location.
- **Maven dependencies are not hand-listed.** They are covered by the generated licence report (D-30), linked from THIRD_PARTY.md.
- Phase 1 rows (expected): Sonic and/or Concentus if D-25 picks option 2, and Riffado as reference-only. If nothing is copied, the file says so explicitly.

**Rationale:** LEGAL-01 says "every reused piece of code". Hand-maintaining a list of 100+ transitive dependencies would rot.
**Claude's discretion:** table formatting.

#### D-30: AGPL check that fails the build
**Selected:**
- (1) **Dependency licence allowlist:** jk1 `com.github.jk1.dependency-license-report` **3.1.5** (not the day-zero 3.1.6, F10) `checkLicense` over the `desktopRuntimeClasspath` and Android runtime classpaths. Allowed: Apache-2.0, MIT, BSD-2/3-Clause, ISC, EPL-2.0, MPL-2.0, CC0/Public Domain, Unicode. Anything else, including **unknown or missing licence metadata**, fails unless listed in `legal/license-exceptions.json` with a reason (e.g. Concentus after LICENSE file verification).
- (2) **Source scan:** a Gradle task (or a 5-line script called from `check`) failing on `GNU AFFERO|AGPL-3.0|SPDX-License-Identifier: AGPL` in tracked source outside `legal/`.
- Both are wired into `./gradlew check`, so local and CI run the same.
- **Negative proof for SC-5 (mandatory):** on a throwaway branch, add an AGPL-licensed artifact and a file with an AGPL header. Capture the failing `check` output in `G5-legal.md`, then delete the branch.
- **Fallback** if jk1 cannot resolve KMP/AGP-9 configurations: CycloneDX gradle plugin 3.6.1 SBOM + a ~20-line Python allowlist check in `tools/`.

**Rationale:** an allowlist catches AGPL, GPL and SSPL alike. A gate is not proven until it has been seen failing.
**Claude's discretion:** the exact configurations list.

#### D-31: Secrets hygiene
**Selected:**
- **Dev keys** (Deepgram, Anthropic, Plaud tokens for the probe) live only in the **macOS Keychain** (service `holo-dev`, D-04) and are read at invocation. **No `.env` files at all**, and no keys in `local.properties` or `gradle.properties`.
- First commit adds `.gitignore` (`local.properties`, `*.keystore`, `*.jks`, `build/`, `.gradle/`, audio extensions, `golden/`, `.plaud/`, `*.ack`) and `.pre-commit-config.yaml` with **gitleaks** + **detect-secrets** (with `.secrets.baseline`). Run `pre-commit install`. CI re-runs gitleaks.
- Test fixtures that look like secrets get `# pragma: allowlist secret` at write time.
- Never `--no-verify`.
- The in-app `SecretStore` (Keystore/Keychain) is **Phase 2** (SC-5 there), not Phase 1.

**Rationale:** operator rules from the brief, using tools already installed.
**Claude's discretion:** gitleaks config tuning.

### F. Process

#### D-32: Plan breakdown and wave order
**Selected:** 5 plans, 3 waves.

**Wave 0, day 0, operator inputs, all requested in ONE message:**
- Q1–Q8 answers.
- Deepgram + Anthropic keys into the Keychain.
- Sign-in type and plan.
- Run `plaud login` (D-01 Step A).
- Pick 6 clips + one 60-min Hinglish recording.
- Enable USB debugging.
- Accept the SDK licences.
- Send the Plaud contact request.

**Wave 1, Claude autonomous, needs nothing from the operator except licence acceptance:**

| Plan | Work |
|---|---|
| **P1 repo + CI + hygiene** | D-22, D-31, `.gitignore`, pre-commit, empty CI green |
| **P2 toolchain + scaffold** | D-20, D-15..D-19, desktop launch + consent UI test, D-24 desktopTest, D-30 + its negative proof, THIRD_PARTY.md skeleton |
| **P3 stt-eval harness** | D-14 code + unit tests on synthetic data, D-11 query builder, cost ledger. It does not run `fetch` until refs are frozen, except the Nova-2 drafts. |

**Wave 2, operator-gated, runs as inputs arrive:**

| Plan | Work |
|---|---|
| **P4 ingest gate (G1)** | D-01..D-06, the probes in `tools/plaud-probe/`, and the 7-day time box |
| **P5 device + Mac spikes (G3 device half, G4a–d)** | D-21, D-23, D-24 device run, D-25 (synthetic first, real Plaud file after G1), D-26 |

**The STT gate (G2) runs across waves** as a **critical-path chain:** clips → Nova-2 drafts (Claude) → **operator corrects references (the long pole, ~3–4 h)** → freeze `refs.lock` → `fetch` arms A–D → `score` → D-12 policy → D-13 tokens.

**Wave 3:** evidence README, phase verification, PR, CI green, merge.
**Rationale:** Claude is never idle waiting. The only true serial dependency is reference correction, so the drafts must be ready the moment the clips exist.
**Claude's discretion:** splitting P2 if it exceeds the 50 KB plan limit (T5).

#### D-33: Phase 1 spend cap
**Selected:** hard caps, enforced by code where possible.
- **Deepgram ≤ US$10** of the $200 free credit. Expected about $1.5: 30 requests on ~40 min, plus the 60-min file × 2, plus drafts. `stt-eval fetch` keeps a ledger (`~/HoloGolden/cache/ledger.json`, minutes × $0.0052 for Nova-3 multi; the Nova-2 rate is read from the pricing page at plan time) and **refuses** any request that would cross the cap.
- **Claude API ≤ US$2** (expected <$0.10: Haiku spike + one Opus call; `count_tokens` is free).
- **Plaud $0.**
- **GitHub Actions:** Linux only (D-22), well inside the account's included minutes; check usage with `gh api` at phase close.
- Claude Code session tokens are tracked by `/token-census` at the exit gate (T7), not by this cap.

**Rationale:** "a mistake that repeats becomes an automatic check". A spend ledger in the harness is cheaper than a policy.
**Claude's discretion:** none.

---

## 2. Cross-decision consistency checks (the spine's control job)

| Check | Holds because |
|---|---|
| D-14 harness language vs D-20 toolchain | Python via `uv` (present, 3.12 managed, F4) needs no JDK, so G2 work is not blocked on D-20. CI installs uv in one step. |
| D-14 vs D-27 | `tools/` is the declared home for non-product Python. stt-eval is kept for Phase 3 SC-1. plaud-probe is deleted after the Phase 2 contract test. |
| D-14 vs Phase 3 SC-1 | `score` takes Deepgram JSON, so the app's output can be re-scored with the same command. |
| D-08 reference convention vs D-12 metric | The Devanagari/Latin convention is the word-class label D-12 uses. Changing D-08's convention breaks D-12. Specialists must not pick a romanised-only reference. |
| D-08 drafts (Nova-2) vs D-11 arms | Nova-2 is control-only and cannot win, so no candidate gets draft bias. |
| D-07 60-min file vs D-13 | It is separate from the references, so the token count is not blocked on correction time. |
| D-01 Step A vs D-07 | The official CLI download supplies golden audio, so G2 does not wait for G1's verdict. |
| D-05 #4–5 vs D-25 | The playback verdict is final only after the real served format is known. Synthetic Opus de-risks it early. |
| D-15 (no `jvmCommon`) vs D-23 | The spike is an `androidTest` in `:androidApp`, so it needs no shared JVM source set. |
| D-17/D-18 | The name lives in one property. IDs are name-neutral. The grep check enforces both. |
| D-19 proof vs D-22 CI | The UI test runs headless on Linux. The screenshots are device evidence. |
| D-22 vs ROADMAP.md:14 | The WIP cap needs "merged and green in CI", so a remote and CI are mandatory in Phase 1, not optional. |
| D-22 vs F8 | Shared self-hosted runners are not available. GitHub-hosted Linux avoids raising the runner count, which would need operator approval. |
| D-23/D-31 | The key comes from the Keychain into an instrumentation arg, never into the APK or git. |
| D-28 vs privacy constraint | Evidence holds metrics and IDs only. Transcripts and titles stay in `~/HoloGolden`. |
| D-30 negative proof vs SC-5 | A failing run is captured, so the "fails the build" clause is evidenced, not asserted. |
| D-32 vs operator rules | Every operator-only act (passwords, OTPs, sudo, licence acceptance, messages to Plaud, phone taps, reference correction) sits in Wave 0/2. None is hidden in a Claude wave. |
| D-33 vs D-11/D-13 | The planned spend (about $1.5) is 15% of the cap. The ledger refusal makes overrun impossible, not merely unlikely. |

---

## 3. Trust contracts (must stay true for these decisions to hold)

- **T-01** Plaud's CLI keeps using the developer API at `platform.plaud.ai/developer/api` with a public PKCE client (F5). If it moves to a secret-bearing client, D-01 Step B's "borrowed" option disappears. Re-check with `npm view @plaud-ai/cli version` + the bundle grep at gate time.
- **T-02** The phone-session test is valid only if the Plaud app uploads within ~10 min of a recording. If sync is manual, the operator triggers it and the evidence says so.
- **T-03** Deepgram `language_hint` stays accepted with `nova-3&language=multi` (F7). An HTTP 400 drops arm B; it does not block the gate.
- **T-04** Deepgram output for Hindi is Devanagari under `hi`. If `hi` returns romanised text, D-12's rule still applies, since it measures this.
- **T-05** ~5–6K reference words give about a ±2-point WER resolution. If the operator supplies only the 3-clip minimum, the D-11 tie band widens to 3 points.
- **T-06** KSP 2.3.14 is not Kotlin-version-locked (KSP2). The D-24 desktopTest is the proof. If it fails, follow the D-16 ladder.
- **T-07** The AGP 9 KMP-android library plugin supports device tests for `:shared`. Otherwise D-24's device run moves into `:androidApp` `androidTest`, with the test body shared via a `commonTest`-style helper copied once.
- **T-08** jk1 3.1.5 resolves KMP/AGP 9 configurations. Otherwise use the CycloneDX fallback (D-30).
- **T-09** anthropic-java 3.16.0 runs on Android with minify off. If it fails on missing `java.*` APIs, that is a NO-GO for SC-4 and Phase 4 must use Ktor + raw HTTP. That is a real stack change, raised to the operator, not absorbed.
- **T-10** GitHub-hosted Linux minutes stay within the account's allowance. Check `gh api /users/MARKXAILABS/settings/billing/actions` (if permitted) at phase close.
- **T-11** The operator can produce ~3–4 h of reference correction within the phase. If not, use the 3-clip minimum (T-05).

## 4. Canonical refs

- ROADMAP.md:37-48 (Phase 1, SC-1..SC-5), :14 (WIP cap), :53 (Phase 2 may start during gate 1)
- REQUIREMENTS.md:21 (STT-03), :88 (LEGAL-01), :124-127 (Out of Scope: non-Deepgram STT, partner SDK, Riffado)
- PROJECT.md:83-87 (Deepgram only, APP_NAME, no server, firmware allowed)
- research/ARCHITECTURE.md:29-41 (regions, OTP, cookie, password eviction, v4 endpoints), :92-103 (probe steps)
- research/PITFALLS.md:20-24 (v4 breakage, OAuth beta), :74 (licences)
- research/SUMMARY.md:318-331 (Open Questions 1-12)
- https://unpkg.com/@plaud-ai/cli@0.3.16/dist/index.js (client id, redirect, token paths)
- https://docs.plaud.ai/plaud-mcp-cli/cli.md ; https://docs.plaud.ai/documentation/get_started/quickstart ; https://docs.plaud.ai/plaud-mcp-cli/contact.md
- https://developers.deepgram.com/docs/multilingual-code-switching ; https://developers.deepgram.com/docs/models-languages-overview
- https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html
- https://github.com/google/ksp/releases (2.3.13 defect, 2.3.14 fix)
- https://github.com/jk1/Gradle-License-Report ; https://github.com/CycloneDX/cyclonedx-gradle-plugin
- https://github.com/waywardgeek/sonic (Apache-2.0) ; https://github.com/lostromb/concentus (licence: verify the LICENSE file)

## 5. Open questions only the operator can answer

- **Q1** If Plaud issues no third-party client within 7 days, may Holo use **Plaud's own CLI public client id** (F5) as an interim official route, accepting that Plaud may revoke it and that it may conflict with their terms? Or treat that as blocked and go to v4? *Spine default: treat as blocked, go to v4.*
- **Q2** Will you send Plaud the developer-access request on day 0 (Claude drafts it, you send it)?
- **Q3** Plaud account sign-in type (email / Google / Apple), and plan (Starter / paid)?
- **Q4** Reverse-DNS root for app IDs. Is `com.markxailabs.companion` OK, or do you own a domain to use (it is frozen after first install)?
- **Q5** Do you approve the consent-notice wording that Claude drafts?
- **Q6** OK to create the private repo `MARKXAILABS/holo` and run CI on GitHub-hosted Linux? Or would you rather register a runner on the CI box, which needs your approval per the runner-count rule?
- **Q7** Can you spend ~3–4 h correcting references for 6 clips (~40 min of audio)? If not, use the 3-clip minimum.
- **Q8** Which recordings for the golden set (6 clips + one ~60-min Hinglish recording), and do all speakers in them consent to your using them for this test?
