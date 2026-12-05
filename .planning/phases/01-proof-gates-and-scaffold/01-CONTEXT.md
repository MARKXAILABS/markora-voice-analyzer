# Phase 1: Proof Gates and Scaffold - Context

**Gathered:** 2026-12-02 (discuss-architect-fleet: 33 gray areas → spine + 3 specialists, all Opus, adjudicated by the orchestrator)
**Status:** Ready for planning
**Council mode:** autonomous. Calls marked ⚖ were made by the orchestrator; operator-only items are listed in `## Operator Inputs`.

Detail for every decision (rejected options, trust contracts T-NN, canonical refs) lives in the four architect scratch files under `_discuss/`. Planners read them by section. This file is the authority wherever they differ.

| Scratch file | Lens |
|---|---|
| `_discuss/D-spine.md` | all 33 areas, consistency matrix |
| `_discuss/D-ingest-security.md` | D-01..06, D-22, D-29..32 |
| `_discuss/D-stt-eval.md` | D-07..14, D-23, D-27, D-33 |
| `_discuss/D-build-spikes.md` | D-14..28, D-31 |

Fleet size: 33 areas is in the 16–35 band. It was not escalated: there is no money movement, tenancy or app auth; credentials are the operator's own accounts, and they are covered by the security specialist.

<domain>
## Phase Boundary

This phase proves, with commands, the five risky assumptions in ROADMAP Phase 1 SC-1..SC-5:
1. The ingest route.
2. The Deepgram mode and output-script policy on the operator's own golden set.
3. One Gradle project that builds Android (on the real Fold8 Ultra) and the macOS desktop app, with the consent notice on first launch.
4. Four platform spikes.
5. THIRD_PARTY.md plus a build-failing AGPL check.

Requirements: STT-03, LEGAL-01. No product features beyond what a gate needs.
</domain>

<decisions>
## Implementation Decisions

### Facts measured during discussion (supersede BRIEF/research where they differ)
- **Android SDK:** already installed at `/opt/homebrew/share/android-commandlinetools`: platforms android-36 and android-37.1, build-tools, `platform-tools/adb` (1.0.41), licences accepted. `ANDROID_HOME` is unset and `adb` is not on PATH. Verified with `ls`.
- **JDK:** Homebrew has `openjdk@17` and `openjdk@27` kegs but none is linked, so `java -version` fails. The available formula is `openjdk@21` 21.0.13.1. The installed `gradle` is 9.9.3, which is why the build pins the wrapper.
- **Plaud MCP OAuth:** `https://mcp.plaud.ai/.well-known/oauth-authorization-server` advertises `registration_endpoint: https://mcp.plaud.ai/register` (open dynamic client registration), PKCE S256, and token auth method `none`. Protected resource: `https://mcp.plaud.ai/mcp`. Verified with curl on 2026-12-02. `platform.plaud.ai/.well-known/...` returns 404.
- **ComposeMediaPlayer 0.11.4:** desktop `setRate` is an empty function. Source: `audioplayer/src/jvmMain/.../audio/AudioPlayer.kt:137-138` at tag v0.11.4, read via `gh api`. Its "OGG" support is Vorbis, not Opus (build specialist).
- **Deepgram:** the docs recommend `diarize_model` (verified on developers.deepgram.com/docs/diarization). `language=multi` accepts a repeatable `language_hint`. Keyterm prompting costs +$0.0013/min.
- **GitHub:** `MARKXAILABS` is a User account. The 17 self-hosted runners belong to `markx-ai-voice-platform` only. `uv` is at `/opt/homebrew/bin/uv`.

### A. Ingest gate (SC-1)
- **D-01:** ⚖ Official route via our own registered MCP client. Markora registers its own public client at `https://mcp.plaud.ai/register`: `token_endpoint_auth_method=none`, PKCE S256, loopback `http://127.0.0.1:<port>/callback`, `client_name` = APP_NAME. It requests read scopes, including `file-audio` explicitly (the server's defaults omit it). It then acts as an MCP client against `POST https://mcp.plaud.ai/mcp`.
  - The probe is a Python **stdlib-only** script, `tools/plaud-probe/probe.py`, so it runs before the JDK exists.
  - Rejected: reusing `@plaud-ai/cli`'s built-in client id (impersonates Plaud's client); driving the official CLI (proves nothing about a third-party client, and the package declares no licence); Plaud's partner/Embedded SDK (locked out).
  - **Divergence:** the spine said Plaud documents no self-serve client route. The security lens found open dynamic client registration, and the orchestrator confirmed the discovery document at source, so the security reading wins.
  - Mac and Android will each need their own grant later: refresh tokens rotate with replay detection.
- **D-02:** Verdict = WORKS / BLOCKED / INCONCLUSIVE. WORKS needs all of these, each printed by the probe:
  - a client id is issued;
  - the granted scope includes `file-audio`;
  - the list shows at least 1 recording;
  - one audio object downloads;
  - its sha256 is recorded;
  - `ffprobe` decodes it;
  - its duration matches the API within 2 s or 1%;
  - one refresh-token rotation succeeds.

  BLOCKED is the first deterministic refusal, with the error captured. INCONCLUSIVE (5xx, 429 or timeout) gets at most 3 tries over 24 h, then counts as BLOCKED. Transcoded audio still counts as WORKS, with the format recorded.
- **D-03:** Fallback, only if BLOCKED: v4 web API using the operator's own web.plaud.ai session token. The operator pastes the token into a no-echo prompt in their own Terminal, and it is never stored. No OTP or password login through the API (it fails on Plaud 4.0 and Google/Apple accounts). The phone app is checked still signed in before, right after and the next day; a new phone recording appearing in the list proves it. Never open Riffado source (AGPL).
- **D-04:** Credentials. The operator types every login, OTP, token and key. Plaud probes run in the operator's own Terminal, so tokens never enter Claude's context. Tokens are held in memory only. The probe redacts its output (no tokens, no recording titles) before writing evidence. Downloaded audio goes to `~/Markora-private/phase1/`, outside the repo.
- **D-05:** The gate-1 fact table (each row comes with the command that produced it):
  - account version and region host;
  - sign-in type and plan (operator-stated);
  - API vs app recording count;
  - original vs transcoded audio, codec and container (ffprobe);
  - MB per hour from at least 2 recordings;
  - presigned URL lifetime;
  - identical re-download (sha256);
  - highlight markers (one test recording with 2 presses);
  - incremental-change support;
  - paging and rate-limit headers;
  - time zone of timestamps;
  - whether the server accepts a custom-scheme (Android) redirect (one extra registration call);
  - phone session still signed in.
- **D-06:** ⚖ Firmware is read from the Plaud app's About screen only; no BLE probe in Phase 1. BLE protocol is recorded as "not read (BLE deferred)". Firmware auto-update stays ON (operator decision).
  - **Divergence:** the security lens proposed a passive bleak advertisement scan. Rejected: BLE has no consumer before the optional later phase, SC-1 asks only "if readable", and it adds a dependency (ponytail rung 1).

### B. STT gate (SC-2)
- **D-07:** ⚖ Golden set = **public datasets with gold transcripts** (REVISED 2026-12-02; operator has no recordings — operator, verbatim: "please download clips from net i dont have and download all language clicps whihc deepgram provide"). Source: `_discuss/D-public-golden-set.md` §6a.
  - Decision set (5 HI/Hinglish): Indic DiarBench Hindi (`sarvamai/indic-diarbench`, CC BY 4.0) HI-1 row 82 `hindi_nf_012` (300 s, 2 spk), HI-2 row 83 `hindi_nf_013` (300 s, **Hindi-dominant**), HI-3 row 62 `hindi_ff_013` (301 s, far-field), HI-4 row 75 `hindi_nf_005` cut at 278.0 s (in the 277.3–278.7 s silence; 282.7 falls inside a speech segment — corrected at execution, 01-03) (**3 spk**); HE-5 one MUCS 2021 Hindi-English test tutorial (OpenSLR 104, CC BY-SA 4.0), ~300 s of consecutive segments (dense Latin-English code-switching).
  - English guard (2): AMI EN2002a and IS1009b, 60–360 s window (CC BY 4.0, **4 spk** each). If the AMI audio host still fails (it returned 503 on 2026-12-02) after 3 tries, rebuild each window by mixing the per-speaker utterance audio from `edinburghcstr/ami` at their timestamps (ffmpeg) and record that in G2.
  - Long file (D-13 tokens/timing only): DiarBench rows 73 + 74 + 77 joined (3,600 s).
  - Stored under `${MARKORA_GOLDEN_DIR:-$HOME/MarkoraGolden}`, never in git, with `SOURCES.md` (licence, URL, row, sha256, attribution per clip). DiarBench "in the wild" rows (YouTube-derived) are excluded.
  - **Validity limit (surface loudly in G2):** none of this is Plaud audio; WER is likely optimistic and the English share (3–15%) is lower than the operator's speech. The G2 verdict line carries `basis=public-set`, and the decision is re-scored on ≥ 2 real Plaud recordings as soon as the operator has them (the harness takes any golden dir; Phase 3 starts with that check).
- **D-08:** ⚖ References (REVISED 2026-12-02) = the datasets' **gold transcripts**, mapped to convention codemix-v1 by a deterministic, committed converter. No Nova-2 drafts and no operator correction (nothing to correct: the operator has no recordings). Claude never hand-edits a reference.
  - Convention "codemix-v1": Hindi in Devanagari; English words and names in Latin; numbers as digits; fillers and `[...]` tags dropped; one `S1:`/`S2:` line per speaker turn (speakers numbered by first appearance).
  - DiarBench writes English in Devanagari with a Latin gloss, e.g. `एग्ज़ैक्टली(exactly)` → emit `exactly`. MUCS: keep Latin English, Devanagari Hindi. AMI: speaker-labelled words in time order. FLEURS: the raw `transcription` column, single speaker.
  - The converter's rules decide the scores, so each rule has a unit test on a synthetic snippet of that source format, run in CI; the converted refs are hashed into `refs.lock` before any C1–C5 call.
  - **Divergence:** the research agent asked for an explicit operator OK on replacing "operator corrects while listening". Decided without asking: the operator's own message removes the input that step needed, and dataset gold (human-made, published) is a stronger reference than a corrected machine draft.
- **D-09:** Metrics: strict WER, script-neutral WER and script-neutral CER, pooled across clips. Script-neutral WER decides.
  - Script-neutral means both sides are transliterated to a folded Latin form with `indic-transliteration` 2.3.83 (MIT, **installed without extras**: the extras pull in an AGPL package). ऑ-type vowels are pre-mapped. WER uses `jiwer` 4.0.0 (Apache-2.0).
  - Known gap: English words written in Devanagari are under-credited; this is recorded in the evidence.
- **D-10:** Speaker accuracy: the share of words attributed to the right speaker after the best speaker-label matching, plus the speaker-count error. No DER and no timestamps needed in the references.
- **D-11:** Request matrix. Fixed options: `model=nova-3&smart_format=true&punctuate=true&diarize_model=<current recommended>&utterances=true&mip_opt_out=true` (never also `diarize=true`; the planner verifies the exact `diarize_model` value against the docs).
  - Settings tested: C1 `language=multi`; C2 `multi` + `language_hint=hi&language_hint=en`; C3 `language=hi`; C4 `detect_language=true`; optional C5 = C1 + keyterms, only if the operator supplies 5 or more terms.
  - Decision rule: C1 or C2 is the default (lower decision-set WER wins). C3 or C4 replaces it only if it wins by more than 2 points pooled, on most clips, with CER agreeing. `hi` is never the global default. The English guard must not regress by more than 2 points. Ties go to higher speaker accuracy, then the simpler query.
- **D-12:** Output-script policy: store Deepgram output verbatim. Over correctly recognised words, measure (a) the share of Hindi words in Devanagari and (b) the share of English words in Latin.
  - Both ≥ 90%: mixed script, shown as returned.
  - Otherwise: name the dominant-script policy, or escalate to the operator if unclear.
  - Search will also index a Latin-folded form, so either script finds a word; that is Phase 6 work, recorded here as a contract.
- **D-13:** Tokens: free `count_tokens` calls for `claude-opus-5-5`, `claude-sonnet-5-5` and `claude-haiku-5-5` on the 60-min file transcribed with the top 2 settings.
  - Two layouts: L1 one line per utterance `[hh:mm:ss] S1: text` (summary shape), L2 a citations document (Ask shape).
  - Subtract an empty-transcript baseline and report tokens per audio hour.
- **D-14:** ⚖ Harness: one Python file `tools/stt-eval/eval.py` (Python 3.13 via `uv`, `requirements.txt` pinned, HTTP via stdlib) with three subcommands:
  - `transcribe`: the only one that spends money. It caches by `sha256(audio)+canonical(params)` into `~/MarkoraGolden/cache/` and refuses to run past the D-33 cap.
  - `score`: offline. It is the SC-2 command: `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden`.
  - `tokens`: does D-13.

  A self-check test of the scoring rules on synthetic text runs in CI. **Divergence:** the build lens proposed `tools/stt-score/score.py`; the name follows the spine and STT lenses.

- **D-34:** Coverage pass over **every Deepgram language that has a free gold source** (operator: "download all language clicps whihc deepgram provide"): FLEURS (CC BY 4.0, cite Conneau et al. 2022) 2 test utterances per language for the 78 FLEURS languages Deepgram supports, joined with 1 s silence; plus DiarBench shortest near-field row for Bodo, Kashmiri, Konkani, Santali. Two settings only: `language=<code>` for all 82, and `language=multi` for those in Deepgram's multi list.
  - Metric per language: WER, or CER for scripts without word spaces (zh, ja, th, lo, km, my). **Informational only:** it never enters the D-11 decision rule. G2 gets a per-language table plus the list of Deepgram languages with no free gold source (19 on 2026-12-02), marked "not tested — no free source".
  - The language list is pinned at fetch time from `models-languages-overview` into the fetch manifest.
- **D-35:** Fetching: `tools/stt-eval/fetch_public.py` (Python stdlib only, run with `python3 -I`, separate from `eval.py` so `score` stays provably offline and `eval.py` keeps exactly three subcommands). It downloads only URLs listed in the committed manifest `tools/stt-eval/public-manifest.json` into a fresh `<golden>/raw/` dir, trust-on-first-use: the first run records each file's sha256 into the manifest (committed), later runs refuse a mismatch. FLEURS audio is read by streaming `test.tar.gz` with `tarfile` mode `r|gz` and taking member bytes only (no extraction to paths). ffmpeg converts audio to 16-bit PCM WAV, 16 kHz mono. It writes `golden.json`, `audio/`, `refs/<id>.txt`, `coverage/` and `SOURCES.md`; spends no money and needs no key. Converter rules are unit-tested in `tools/stt-eval/test_fetch.py` (CI).

### C. Scaffold gate (SC-3)
- **D-15:** Modules: `:shared` (Android-KMP library plugin `com.android.kotlin.multiplatform.library`, targets `android {}` + `jvm()`), `:androidApp` (`com.android.application`), `:desktopApp` (Compose Desktop). No `jvmCommon`, DI or core submodules until a phase needs them.
- **D-16:** Pins:
  - Kotlin 2.4.21, AGP 9.5.3, Gradle wrapper 9.6.0 with its distribution checksum.
  - CMP 1.13.0 (needs compileSdk 37.1), KSP 2.3.14 (2.3.13 is defective), Room 3.0.3 (not 3.1.0-alpha), sqlite-bundled 2.7.1, Ktor 3.6.2, anthropic-java 3.16.0, kotlinx.serialization 1.13.0.
  - Gradle daemon JVM pinned to 21, so JDK 27 never runs the build.
  - Fallback is one bump at a time (CMP 1.12.2, then KSP 2.3.12), only on a reproduced failure saved as evidence.
  - A passing Room `jvmTest` proves the KSP pairing.
- **D-17:** APP_NAME: `APP_NAME=Markora` in `gradle.properties`, overridable by the `APP_NAME` environment variable (the operator said "name in env"). It is regex-validated at build time and reaches:
  - the Android label, via a manifest placeholder;
  - desktop `nativeDistributions.packageName` and the window title;
  - code, via a generated `AppConfig.APP_NAME` constant (~10 lines).

  A check task fails the build if the literal working name appears in source outside `gradle.properties`.
- **D-18:** Frozen ID: `com.markxailabs.markora` (OPERATOR DECISION 2026-12-02, verbatim: "go with com.markxailabs.markora in future when need to scale we will do all thise properly again for now let's use that markora"), used for applicationId, bundle ID, Kotlin root package (`com.markxailabs.markora`), data dir, Keychain service prefix, Gradle `rootProject.name` and log tag (`markora`). Never derived from APP_NAME. The architects' neutral `com.markxailabs.companion` is superseded; the operator accepts redoing the ID when scaling.
- **D-19:** Consent notice: one shared Compose screen in `:shared` with a single "I understand" button, shown on first launch and again when the notice version changes. Acknowledgement is a `consent-v1` marker file in app data. It logs `CONSENT_SHOWN v1` and has a headless Compose UI test in `jvmTest`. Claude drafts the wording, the operator approves it, and APP_NAME is interpolated into it.
- **D-20:** Toolchain:
  - `brew install openjdk@21` (no sudo).
  - Reuse the existing SDK (`ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`, `adb` from its platform-tools).
  - `scripts/bootstrap-macos.sh`: idempotent; prints the versions it finds; writes `local.properties` (`sdk.dir`, gitignored).
  - Proof is a clean-checkout build (`git clone` into a temp dir, then `./gradlew :desktopApp:jvmTest :androidApp:assembleDebug`).
  - Fallback: the `temurin@21` cask, which needs the operator's password.
- **D-21:** Device: minSdk 26, targetSdk 37, compileSdk 37.1. Fold8 connected by USB with USB debugging on. Evidence: `adb shell getprop ro.product.model` / `ro.build.version.release`, install output, the logcat `CONSENT_SHOWN` marker, and a screencap of the inner screen (the screenshot stays out of git and is described in evidence). Debug APKs built on this Mac only.
- **D-22:** CI: **public** repo `MARKXAILABS/markora-voice-analyzer` (OPERATOR DECISION 2026-12-02: "make public repo and use name markxora voice anlyser"; spelling corrected to markora per D-36; name availability checked with `gh repo view`, not found = free). Created at execution time (01-14), only after a privacy scrub of the whole tree and history: no operator home paths (`/Users/<name>`), e-mail addresses, phone numbers, device serials, tokens, recording titles, audio or transcripts. One GitHub-hosted `ubuntu-latest` job:
  - gitleaks;
  - `./gradlew check`, which runs `:desktopApp:jvmTest`, `:shared:jvmTest`, Licensee, the AGPL scan and the APP_NAME literal check;
  - the stt-eval self-test.

  Actions are pinned by SHA, with `permissions: contents: read`, no secrets, and no paid-API calls in CI. No macOS runner. Device and Mac proofs are evidence files, not CI jobs.

  Billing note: standard GitHub-hosted runners are free for public repositories (the planner re-verifies). Public also means every committed file is world-readable forever: the scrub gate is blocking. The global "CI is the verdict" rule applies: the WIP cap needs "merged and green in CI".

### D. Spikes (SC-4)
- **D-23:** Anthropic Java SDK on Android: an instrumented test (`androidDeviceTest` / `connectedAndroidTest`) in `:androidApp`, on the Fold8, with **Ktor's OkHttp engine on the same classpath** (anthropic-java uses OkHttp 4.12 and Ktor 3.6.2 uses OkHttp 5; the spike only counts with the resolved OkHttp 5).
  - Checks on `claude-haiku-5-5`: (1) streaming arrives in more than one piece; (2) structured output parses into a Kotlin `@Serializable` class; (3) the second call with a ≥ 2K-token cached prefix reports `cache_read_input_tokens > 0`. Plus one `claude-opus-5-5` smoke call.
  - The key is read from the Keychain by the run script and written over stdin into the app's private `files/spike-key`, which the test deletes on read, never in an APK, `build/`, git or any command line. (Amended 01-13: it was first passed as an instrumentation argument, but the device's adbd logs shell command lines, so run 1 put the full key in logcat; see C-04.)
  - R8/minify is recorded as a finding, not a gate (no release build in Phase 1).
  - No-go fallback: a thin Ktor-based Messages client on both platforms.
  - **Divergence:** the STT lens wanted a `spike` build type with R8 on. Rejected: a build type outlives the phase, and R8 belongs with the first release build.
- **D-24:** FTS5: Room 3 `@Fts5(tokenizer = TOKENIZER_TRIGRAM)` entity on `BundledSQLiteDriver`, with one shared test body run in `:shared` `jvmTest` (CI) and on the device.
  - Synthetic corpus: Latin, Devanagari and mixed-script text.
  - GO means every ≥ 3-codepoint match passes on both targets.
  - Known limits, pinned as tests: queries under 3 codepoints (e.g. है) need a `LIKE` fallback; a romanised query doesn't match Devanagari (that is D-12's Latin-folded index).
  - The tests stay as regression tests.
- **D-25:** macOS player: ComposeMediaPlayer is **no-go from source** (empty `setRate`, no Opus). Selected: Concentus 1.0.2 (BSD) + a small Ogg page reader + `Sonic.java` (Apache-2.0) for pitch-preserving speed + `javax.sound` `SourceDataLine`.
  - Headless GO checks: decode to the end; seek within ±60 ms in under 300 ms; 1.5x keeps a 440 Hz tone at 440 Hz (FFT); no underruns. Synthetic Opus fixture first.
  - The final verdict needs one real Plaud file from gate 1 (or a Plaud-app export).
  - The planner verifies the Concentus Maven coordinates and licence at source.
- **D-26:** Import: Android share target (`ACTION_SEND`, `audio/*`) and Compose Desktop `dragAndDropTarget` (experimental API) copy the file into app storage and show its SHA-256. GO is a match with the source's `shasum -a 256` on both platforms, plus the MIME type the Plaud app actually sends. Pre-flight uses a synthetic MP3; the GO run needs a Plaud-exported MP3.
- **D-27:** Spike fate: no `spikes/` folder. Each spike lives where the product will use it. Import, player and consent grow into Phase 2; FTS tests stay as regression tests; the SDK test stays until a later phase replaces it. `tools/plaud-probe/` is deleted once Phase 2's `PlaudSource` lands. `tools/stt-eval/` stays: it re-runs when Deepgram ships a new model. Anything not kept is deleted at phase close, with the commit noted in evidence.
- **D-28:** Evidence: `.planning/phases/01-proof-gates-and-scaffold/evidence/`, with one file per gate, `G1-ingest.md` … `G5-legal.md`, each starting with `VERDICT: GO|NO-GO|FALLBACK`, plus a `README.md` mapping SC to file to verdict.
  - Every claim carries the exact command, its verbatim redacted output, the exit code and the git SHA, captured by `tools/evidence.sh` (~15 lines), so no output is hand-typed.
  - No private content (audio, transcript text beyond synthetic fixtures, tokens, recording titles).

### E. Legal (SC-5)
- **D-29:** `THIRD_PARTY.md` has three sections:
  1. Ported or copied code: origin URL, commit, SPDX licence, files (Concentus, Sonic, any OpenPlod port later).
  2. Consulted, not copied: Riffado (AGPL), `@plaud-ai/cli` / `@plaud-ai/mcp` (no licence declared), plaud-toolkit (no licence file in the repo, contrary to research).
  3. Dependencies: a pointer to the generated Licensee reports.
- **D-30:** AGPL gate:
  - Licensee 1.14.1 (`app.cash.licensee`) on `:androidApp` and `:desktopApp`, which covers everything `:shared` ships and avoids Licensee issue #591 with the KMP library plugin. Default-deny allowlist: Apache-2.0, MIT, BSD-2/3-Clause, ISC, plus explicit ones the planner justifies.
  - A `git grep` scan for AGPL/GPL licence headers runs inside `check`.
  - The red proof is a one-off evidence run that adds an AGPL canary dependency and shows `./gradlew check` failing; it is captured in G5, not kept in CI.
  - Fallback plugin: jk1 dependency-license-report 3.1.6.
  - **Divergence:** the spine chose jk1 first. Licensee wins because it is default-deny and fails natively.
- **D-31:** Secrets:
  - Keys live only in the macOS Keychain (`security add-generic-password -s markora-deepgram -a "$USER" -w`, and `markora-anthropic`), typed by the operator at the prompt and read at run time. No `.env` files, no env-file keys.
  - `.gitignore` blocks `local.properties`, `*.keystore` and all audio except small synthetic fixtures under `fixtures/`.
  - Pre-commit, in the first commit: gitleaks 8.30.1, detect-secrets 1.5.0 with a baseline, a hook that refuses audio files, and a large-file check. CI re-runs gitleaks.
  - Phase-1 keys are dedicated, and the operator revokes them at phase close (or keeps them; operator's call).

### F. Process
- **D-32:** Waves:
  - **W0** (Claude alone, now): repo hygiene (`.gitignore`, pre-commit), toolchain bootstrap, Gradle scaffold with APP_NAME and consent, Licensee + AGPL scan, `tools/evidence.sh`, the `tools/plaud-probe` script, and the `tools/stt-eval` harness with its self-test. Create the remote and CI after the operator approves.
  - **W1** (needs operator, starts day 0 in parallel): the operator runs the gate-1 probe; makes the test recording(s) the probe and import checks need (Operator Inputs item 2); stores keys in the Keychain; connects the Fold over USB.
  - **W2** (needs the Deepgram key): `fetch_public.py` builds the golden dir (no key needed), then `transcribe` C1–C4 + coverage pass, `score` and `tokens`; device spikes (SDK, FTS, import); macOS player GO with a real Plaud file.
  - **W3:** gate evidence files, `THIRD_PARTY.md` final, PR, green CI, merge.
- **D-33:** Spend caps:
  - Deepgram: hard cap $5 in the harness ledger (projection about $1.60 at $0.0052/min: 35 min × 4 settings + coverage pass 48.4 min + 60 min × 2 settings = 308 min; `_discuss/D-public-golden-set.md` §6), drawn from the $200 free credit.
  - Claude: about $0.35 projected (count_tokens is free; the spike is about $0.02); cap $5 via an Anthropic Console workspace limit the operator sets.
  - CI: Linux only.
- **D-36:** Product name is **Markora** (OPERATOR DECISION 2026-12-02, verbatim: "first name is markora not holo fix this first then i will give you all"). Holo was the working name from 2026-12-01 to 2026-12-02. Map (quick task 261202-ewp, case-sensitive, in order): `HOLO_GOLDEN_DIR` → `MARKORA_GOLDEN_DIR`; `HOLO_STT_CAP_USD` → `MARKORA_STT_CAP_USD`; `HoloGolden` → `MarkoraGolden` (the golden dir was moved with `mv` to `~/MarkoraGolden` and `shasum -a 256 -c refs.lock` re-verified, D-08 refs unchanged); `Holo-private` → `Markora-private`; Keychain `holo-deepgram` → `markora-deepgram` and `holo-anthropic` → `markora-anthropic` (neither old item existed, so nothing to migrate); `HoloSpike` → `MarkoraSpike`; `markxora-voice-analyzer` → `markora-voice-analyzer`; the word `Holo` → `Markora` (`APP_NAME=Markora`, D-17, C-02); Anthropic workspace `holo-phase1` → `markora-phase1`; dev Keychain service `holo-dev` → `markora-dev`; Plaud DCR `client_name` default → `Markora`. Repo: `MARKXAILABS/markxora-voice-analyzer` → `MARKXAILABS/markora-voice-analyzer`, because the operator asked for "correct spelling" (D-22, C-08); `gh repo view MARKXAILABS/markora-voice-analyzer` on 2026-12-02 returned "Could not resolve to a Repository", so the name is free. Stays as written: the frozen ID `com.markxailabs.markora` (D-18, already Markora); the project folder `~/Projects/holo` (internal; moving it breaks session, worktree and memory paths); the history files (every `*-SUMMARY.md`, `_discuss/*.md`, captured output in `evidence/*.md`, earlier Exit Gate Log entries, the executed 01-01 rejected-option record), which keep the old names as written. `holographic` and `HoloLens` are other words.

### Claude's Discretion
Exact file layout inside modules, Gradle convention style (version catalog yes, build-logic only if needed), test naming, the probe's internal structure, the Ogg reader implementation, consent-notice draft wording (operator approves), evidence prose.
</decisions>

<specifics>
## Specific Ideas
- Every number in the evidence files must come from a command in the same run (anti-fabrication). Where a check can't run, write `MEASUREMENT UNAVAILABLE — <what is needed>`.
- The operator said "name in env": the APP_NAME env-var override is how that is honoured, with `gradle.properties` as the default.
- Hinglish is the operator's main language mix; English and Hindi follow.
</specifics>

<canonical_refs>
## Canonical References
**Downstream agents MUST read these before planning or implementing.**

### Phase scope
- `.planning/ROADMAP.md` § "Phase 1: Proof Gates and Scaffold": SC-1..SC-5
- `.planning/REQUIREMENTS.md`: STT-03 (line 21), LEGAL-01 (line 88)
- `.planning/PROJECT.md`: constraints and Key Decisions (Deepgram only, APP_NAME, firmware updates allowed)
- `.planning/research/SUMMARY.md`: operator overrides at top; Open Questions §318 (the Phase-1 bake-off text naming other STT providers is superseded)

### Decision detail
- `_discuss/D-ingest-security.md`: Plaud MCP OAuth flow, scopes, redaction rules, Licensee config, pre-commit pins
- `_discuss/D-stt-eval.md`: Deepgram params, metric formulas, transliteration pre-maps, count_tokens layouts, spend arithmetic
- `_discuss/D-build-spikes.md`: Gradle/AGP 9 KMP setup, Room `@Fts5`, Concentus+Sonic player design, APP_NAME plumbing, drag-and-drop API
- `_discuss/D-spine.md`: consistency matrix, the gate-1 fact table, wave plan

### External
- https://mcp.plaud.ai/.well-known/oauth-authorization-server: Plaud OAuth discovery (verified 2026-12-02)
- https://developers.deepgram.com/docs/diarization: `diarize_model`
- https://developers.deepgram.com/docs/models-languages-overview: Nova-3 `multi`, `hi`
- https://platform.claude.com/docs/en/build-with-claude/token-counting: count_tokens
- https://github.com/cashapp/licensee: Licensee
</canonical_refs>

<code_context>
## Existing Code Insights
### Reusable Assets
- None. The repo has only `.planning/`, `CLAUDE.md` and `REPORT.md`; this phase creates the first source.
### Established Patterns
- None yet. This phase sets them: KMP module layout, version catalog, Keychain-only secrets, `evidence/` per gate.
### Integration Points
- Phase 2 consumes: the `PlaudSource` route verdict (G1), the import and player code (D-26/D-25), the consent screen, the FTS test pattern, and the frozen ID `com.markxailabs.markora`.
</code_context>

<deferred>
## Deferred Ideas
- **Phase 6 search test gap (01-07 finding):** the Phase 1 FTS strings are whole words, so the default unicode61 tokenizer also passes every check except the 2-letter limit (f). Phase 6 must add sub-word / partial-word queries that only trigram satisfies, or the trigram choice is untested.
- **CMP 1.13.0 device-test workaround (01-07):** `copyAndroidDeviceTestComposeResourcesToAndroidAssets` is disabled in `:shared`; replace it if `:shared` ever ships Compose resources needed by device tests.
- BLE protocol read (and any device probe): the later optional BLE phase.
- Latin-folded search index (D-12 contract): Phase 6.
- R8/minify on the Anthropic SDK: the first release build.
- macOS CI runner and notarization: not needed for personal use.
- `jvmCommon` source set: Phase 4, when shared LLM code needs it.
</deferred>

## Operator Inputs
Needed for Wave 1–2 and gathered in one message:
1. ~~Approve the repo~~ DONE 2026-12-02: operator chose a **public** repo named `markora-voice-analyzer`.
2. **Plaud:** sign-in type (email, Google or Apple); run `tools/plaud-probe/probe.py` in your own Terminal and sign in yourself; read the firmware version from the Plaud app's About screen; make one test recording with 2 highlight presses.
3. ~~Golden set~~ NOT NEEDED (2026-12-02): Claude downloads public clips with gold transcripts (D-07, D-34, D-35); no correction work. When you have real Plaud recordings, 2–3 of them re-check the STT decision.
4. **Keys into the Keychain** (you type them): `markora-deepgram`, `markora-anthropic`. Set a $5 workspace limit in the Anthropic Console.
5. **Fold8 Ultra:** USB debugging on, connected by USB, and accept the RSA prompt.
6. **Optional:** 5 or more names or jargon terms for the keyterm test; approve the consent wording when drafted.

## Exit Gate Log
Exit gate — CLEAN — 2026-12-02 — corpus 69c40ee — checker: iteration 1 ISSUES (1 blocker, 3 warnings, 2 info), orchestrator revision; iteration 2 ISSUES (1 warning: 01-10 golden-dir wording), fixed by orchestrator and verified by grep (0 literal `~/HoloGolden` left, `bash -n` OK on 01-10 gates) — lint OK (hard 0, 221,670 of 1,048,576 B, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / expected-RED FAIL 32 (all pre-execution `MISSING:` guards) / SKIPPED 0 · consumers 0 precise, 0 uncovered (run with `--tests '.:**/*Test.kt' --tests '.:**/test_*.py'`: the default test roots do not exist in this Kotlin/Python repo)
Toolchain note: rt_step0 ran on Homebrew bash 5.3.20 (`/opt/homebrew/bin/bash`, installed during planning; macOS bash 3.2 fails the toolkit selftest). No plan gate uses bash-4-only syntax.
Token census (T7, session 04377a5e at this gate): total 21.2M — main 5.3M (148 calls), 18 agents 15.9M; Phase 1 discuss fleet 4.3M, researcher 2.7M, planner 4.8M, checker 0.4M (2 iterations).
plans_sha256 = 52ad36f15c982b26a6b72fa89966d9a7c245af2803464422799074a944b0e9f0
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-02 (re-gate after operator decisions: app ID `com.markxailabs.markora` replacing `companion` in 126 plan/contract references; D-22 public repo `markxora-voice-analyzer`) — corpus pre-commit tree on f9c4880 — checker not re-run (mechanical identifier rename, no task logic changed) — lint OK (hard 0, 221,817 B, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / expected-RED FAIL 32 / SKIPPED 0 · consumers 0 precise, 0 uncovered (same `--tests` args)
plans_sha256 = 7314eb3a2a722fdb5e410d7132fd4c45bd91131e9ecbbc308af3e963053adb29
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-02 — replan for public golden set (D-07/D-08 revised, D-34, D-35) and public repo (D-22 → 01-14 privacy scan + pre-publication scrub) — checker: iteration 1 ISSUES (1 blocker: detect-secrets vs pinned hashes, fixed at the shared layer in e446051 + C-01 digest shapes; 2 warnings; 3 info) → planner revision; iteration 2 ISSUES (0 blockers, 1 warning: 01-02 evidence digest-shape test; 1 info: 01-14 evidence tracked) → fixed inline by orchestrator — lint PASS (hard 0, 246,806 of 1,048,576 B, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / FAIL 33, all 33 `MISSING: … (pre-execution)` (classified from step0.json run tails) / SKIPPED 0 / SKIPPED-EXECUTED 1 (01-01) · consumers 0 precise, 0 uncovered (`--tests '.:**/*Test.kt' --tests '.:**/test_*.py'`)
plans_sha256 = 31fd77c86046c1192c356abb1b6c4bd3ee5b76e3af55ffad9d20c01acc1f43e3
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-02 — after wave 2 merge; C-10 HI-4 `end_s` corrected 282.7 → 278.0 (01-03 execution finding: 282.7 lies inside a speech segment) — no checker run (one-value contract correction to match the executed, tested manifest; no task or gate text changed) — lint PASS (hard 0, 166,316 of 1,048,576 B live) · step0 PASS 0 / FAIL 25, all `MISSING` / SKIPPED-EXECUTED 9 (01-01..01-05) · consumers PASS (0 precise, 0 uncovered)
plans_sha256 = 6900cc85133f54792f6dba154cdda63204685887fcfe1eeec578042558b719d3
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-02 — 01-09 Task 1 gate corrected: fact name `metadata.registration_endpoint` → `metadata.authorization_server.registration_endpoint` (the name probe.py emits and test_probe.py:398 pins; C-05 does not fix it). Gate proven green on the real G1 (exit 0) and red with the line deleted (exit 1) — lint PASS · step0 PASS 0 / FAIL 23: 21 `MISSING` + 2 expected-red in unexecuted 01-12 (`v4_route_fake missing`, `no final v4 verdict`: guards now pass because probe.py and G1 exist; failures name absent work, not a broken gate) / SKIPPED-EXECUTED 11 · consumers PASS
plans_sha256 = b0adc2305458ce25d9f5f072a0b470ff91786de785959d60af680341e6a4fe0b
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-02 — re-gate after the Markora rename (D-36, quick task 261202-ewp) — name tokens changed only, in 9 plans (01-02, 01-03, 01-04, 01-05, 01-09, 01-10, 01-13, 01-14, 01-15) and 01-CONTRACTS.md; no task logic or gate structure changed — checker not re-run (a mechanical rename, the same rule as the app-ID re-gate) — lint PASS (hard 0, 76,088 of 1,048,576 B live, 260,338 B all plans, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / FAIL 11: 9 `MISSING: … (pre-execution)` + 2 expected-red in unexecuted 01-12 (`v4_route_fake missing`, `no final v4 verdict`) / NO-VERDICT 0 / SKIPPED 0 / NOT-RUN 0 / SKIPPED-EXECUTED 23, identical to the pre-rename baseline (classified from step0.json run tails) · consumers PASS (0 precise, 0 uncovered; same `--tests` args) · the executed 01-05 Task 1 gate re-run green against the renamed `scripts/operator-preflight.sh` (sets `MARKORA_GOLDEN_DIR` to a temp dir)
plans_sha256 = b45f5586e1236fa60612d46d525e86e034e9ff0965b3a5cf8f3f5b1c903973ee
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-02 — re-gate after the 01-13 council verdict (A1-corrected + B3, logged in the council log 2026-12-02T07:35Z): 01-13 Task 3 gate hardened (the last `KEY-PREFIX-IN-LOGCAT:` line must equal 0), C-04 / D-23 / T-13-01 amended for stdin key delivery; S1 NO-GO names the thin Ktor client as the Phase 4 path — checker not re-run (one gate line made stricter and verified green on the real G4: exit 0 after run 2, red on run 1's `1`; amended contract prose only) — lint PASS (hard 0, 23,173 of 1,048,576 B live, 260,579 B all plans, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / FAIL 4, all expected-red in unexecuted 01-15 (`no real-file player evidence`, `G4 line 1 not final`) and 01-16 (`README verdict … does not match`, `MISSING: … ci-run.md (pre-execution)`) / SKIPPED-EXECUTED 30 · consumers PASS (0 precise, 0 uncovered; same `--tests` args)
plans_sha256 = 67ced9d92e12055f2e32d5804ebedcdede21bdba9f04c85f335a0eaefd432902
EXIT_GATE_CLEAN = true
Exit gate — CLEAN — 2026-12-05 — re-gate after the 01-14 Task 3 gate was narrowed (council log 2026-12-05T09:05Z). The account-level CodeRabbit app reports SKIPPED ("241 files exceed the limit of 100"). The gate now requires the `ci` workflow's `secrets` and `build` checks to be SUCCESS, no check failed or pending, and allows SKIPPED/NEUTRAL only outside a workflow. It was proven red on 6 broken cases and green on the live PR (01-14 Task 3 verify exit 0). Checker not re-run (one gate expression and its acceptance line) — lint PASS (hard 0, 10,715 of 1,048,576 B live, 260,992 B all plans, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / FAIL 2, both expected-red in unexecuted 01-16 (`README verdict … does not match`, `PR state is OPEN`) / SKIPPED-EXECUTED 32 · consumers PASS (0 precise, 0 uncovered; same `--tests` args)
plans_sha256 = 7a8e2b8b74a4489016d8585aeba316f29ad0a040a0a36b0d4bcf7bbb89f8aa58
EXIT_GATE_CLEAN = true
