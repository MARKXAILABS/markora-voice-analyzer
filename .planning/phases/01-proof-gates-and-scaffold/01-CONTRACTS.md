# Phase 1 — Contracts (single source)

Every plan that needs one of these cites its anchor and lists this file in `<read_first>`. Never copy a contract into a plan; fix it here once. Authority order: `01-CONTEXT.md` (D-01..D-33) > this file > `01-RESEARCH.md`.

<a id="c-01-evidence"></a>
## C-01 Evidence files and the capture wrapper (D-28, D-04, anti-fabrication)

Directory: `.planning/phases/01-proof-gates-and-scaffold/evidence/`.

| File | Gate | Writers (one per wave) |
|---|---|---|
| `README.md` | SC → file → verdict map | 01-01 creates the skeleton; 01-16 fills it |
| `G1-ingest.md` | SC-1 | probe.py itself (01-09 run, 01-12 fallback run); 01-09 and 01-16 set line 1 |
| `G2-stt.md` | SC-2 | 01-10 |
| `G3-build.md` | SC-3 | 01-13 |
| `G4-spikes.md` | SC-4 | 01-13 (S1 SDK, S2 FTS) then 01-15 (S3 player, S4 import, line 1) |
| `G5-legal.md` | SC-5 | 01-11 |
| `raw/pkg-python.md` | package legitimacy (jiwer, indic-transliteration) | 01-03 |
| `raw/pkg-concentus.md` | Concentus provenance decision | 01-08 |
| `raw/S-fts-jvm.md`, `raw/S-opus-synthetic.md` | headless spike runs | 01-07, 01-08 |
| `raw/ci-run.md` | CI runs on the PR and main | 01-14, 01-16 |

- **Line 1 of every G-file:** `VERDICT: GO|NO-GO|FALLBACK|PENDING — <one sentence>`. `PENDING` is an interim state only; 01-16 fails if any G-file still says `PENDING`. `FALLBACK` is used by G1 (v4 route) and G4/S3 (Concentus path chosen).
- **Sub-verdicts** inside G4: one `SPIKE S<n> <name>: GO|NO-GO — <reason>` line per spike. Inside G1: probe-written `ROUTE-VERDICT <route>: WORKS|BLOCKED|INCONCLUSIVE — <reason>`.
- **Capture wrapper** `tools/evidence.sh <evidence-file> "<claim>" -- <command> [args...]`:
  - runs the command, combined stdout+stderr, and appends one block: `### <claim>`, `- utc: <ISO-8601 Z>`, `- git: <short sha>[-dirty]`, `$ <command as given>`, the output inside a `text` fence (tail-trimmed to the last 200 lines with a literal `[... N lines elided ...]` marker, never edited), then `exit=<code>`;
  - exits with the command's own exit code;
  - **refuses to write** (exit 3, file untouched) when the output matches any of: `Bearer `, `eyJ[A-Za-z0-9_-]{8,}\.`, `X-Amz-`, `Signature=`, `sk-ant-`, `Token [A-Za-z0-9]{20,}`.
- Claude never types a number into evidence by hand. A check that cannot run is written as `MEASUREMENT UNAVAILABLE — <what is needed>`. Operator-attested facts are labelled `ATTESTED`.
- **Privacy (T-07):** no audio, transcript text beyond synthetic fixtures, reference text, recording titles or file names, tokens, keys, presigned URLs or screenshots in git. Private material lives under `~/Holo-private/phase1/{ingest,import,evidence}/` and `~/HoloGolden/`; evidence holds hashes, sizes, durations and aggregate metrics only.

<a id="c-02-ids-and-names"></a>
## C-02 Frozen identifiers and APP_NAME (D-17, D-18; confirmed at 01-01 Task 2)

| Use | Value |
|---|---|
| Android `applicationId`, `:androidApp` namespace, macOS `bundleID`, Kotlin root package | `com.markxailabs.companion` |
| `:shared` namespace | `com.markxailabs.companion.shared` |
| Desktop main class | `com.markxailabs.companion.desktop.MainKt` |
| Gradle `rootProject.name` | `companion` |
| Desktop data dir | `~/Library/Application Support/com.markxailabs.companion/` |
| Android data dir | `context.filesDir` |
| Log tag (Android) / stdout prefix (desktop) | `companion` |

- `APP_NAME=Holo` lives in `gradle.properties`; the `APP_NAME` environment variable overrides it. Each consuming build script reads `providers.environmentVariable("APP_NAME").orElse(providers.gradleProperty("APP_NAME"))` and calls `require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}")))`. Consumers: generated `com.markxailabs.companion.AppConfig.APP_NAME` (`:shared` task `genAppConfig`), Android `manifestPlaceholders["appName"]`, desktop `nativeDistributions.packageName` and window title.
- APP_NAME never feeds an identifier, path, data dir, Keychain service, database name or Drive folder. `scripts/app-name-scan.sh` fails `check` if the current APP_NAME value appears (case-sensitive) in `shared/`, `androidApp/`, `desktopApp/` or `*.kts` outside `gradle.properties`.

<a id="c-03-app-entry"></a>
## C-03 App entry, consent and import contract (D-19, D-26)

- `@Composable fun App(consentAccepted: Boolean, onAccept: () -> Unit, status: String = "")` in package `com.markxailabs.companion` (`:shared` commonMain). When `consentAccepted` is false it renders `ConsentScreen(onAccept)` only; otherwise a main screen showing `AppConfig.APP_NAME` and `status`.
- `const val CONSENT_VERSION = 1`; marker file `consent-v$CONSENT_VERSION` in the platform data dir (C-02). Hosts check `exists()` before first composition and call `createNewFile()` only inside `onAccept`. A wording change bumps the version.
- When the notice is shown, the host logs exactly `CONSENT_SHOWN v1` (desktop: stdout line `companion CONSENT_SHOWN v1`; Android: `Log.i("companion", "CONSENT_SHOWN v1")`).
- Draft wording v1 (operator approves at 01-13 Task 2; `{APP_NAME}` = `AppConfig.APP_NAME`): "**Recording consent.** {APP_NAME} transcribes and summarises recordings that may include other people. Recording laws differ by place, and some require everyone's consent. You are responsible for getting consent where you record. Audio and transcripts stay on your devices and your own Google Drive. They are sent only to the speech-to-text and AI providers you choose, using your own keys." One button: "I understand".
- Import (both platforms): stream-copy the source into `<data dir>/import/<sha256>.<lowercased ext>` while hashing with `MessageDigest("SHA-256")`; never use the incoming display name as a path. Log exactly `IMPORT_OK mime=<mime or unknown> bytes=<n> sha256=<64 lowercase hex>` (no file name: Plaud export names are recording titles). Show name, bytes and SHA-256 through `App(status = ...)`.

<a id="c-04-build-and-device"></a>
## C-04 Build entry points and device commands (D-20, D-21, D-23)

- `scripts/gw` is the only Gradle entry on the Mac: it sets `JAVA_HOME` to `/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` when unset, fails with `MISSING: JDK 21` if `$JAVA_HOME/bin/java` is absent, then `exec`s `./gradlew "$@"`. CI calls `./gradlew` directly after `setup-java`.
- `gradle/gradle-daemon-jvm.properties` = `toolchainVersion=21`. `local.properties` (gitignored) holds `sdk.dir=/opt/homebrew/share/android-commandlinetools`, written by `scripts/bootstrap-macos.sh`.
- `ADB=/opt/homebrew/share/android-commandlinetools/platform-tools/adb`. A fresh first launch on the Fold: `$ADB uninstall com.markxailabs.companion` (failure allowed) → `scripts/gw :androidApp:installDebug` → `$ADB logcat -c` → `$ADB shell am start -n com.markxailabs.companion/.MainActivity` → `$ADB logcat -d -s companion:I`.
- SDK spike runner `scripts/run-sdk-spike.sh`: installs the debug and androidTest APKs, discovers the runner with `$ADB shell pm list instrumentation`, then runs `am instrument -w -e class com.markxailabs.companion.spike.AnthropicSdkSpikeTest -e anthropicKey "<value read inside the script from the Keychain>" <runner>`. It never uses `set -x`, never echoes the key, prints the instrumentation result lines plus `KEY-PREFIX-IN-LOGCAT: <count>` (count of the key's first 12 characters in `logcat -d`; must be 0).

<a id="c-05-probe-cli"></a>
## C-05 Plaud probe CLI (`tools/plaud-probe/probe.py`, D-01..D-05)

- Python 3.10+ stdlib only. Never prints or writes: access/refresh tokens, `code`, `code_verifier`, `client_id` (length only), presigned/download URLs (host + `download_expires_at` only), account e-mail (`a***@domain`), user id (first 8 hex of its sha256), recording names, serial numbers (last 4 only).
- Modes:
  - `--metadata-only --evidence FILE`: unauthenticated GETs of `/.well-known/oauth-authorization-server`, `/.well-known/oauth-protected-resource` and `/health` on `--base-url` (default `https://mcp.plaud.ai`); writes `FACT metadata.<key>: <value>` lines.
  - default (official route): DCR → PKCE S256 authorize in the system browser → loopback `http://127.0.0.1:53682/callback` (bound to 127.0.0.1, single use, `state` checked, 180 s timeout) → token → MCP `initialize` / `tools/list` / `tools/call` → download → sha256 → ffprobe → refresh rotation → fact table → operator prompts (`input()`) for the attested rows.
  - `--route v4` (01-12, only if official is BLOCKED): host via `input()`, session token via `getpass.getpass()`.
  - `--attest-session --evidence FILE`: appends `ATTESTED phone_signed_in: yes|no @ <UTC>`.
  - Test-only: `--base-url http://127.0.0.1:<port>` and `--no-browser` (the probe GETs the authorize URL itself with `urllib` instead of opening a browser; the fake server auto-approves and redirects to the loopback callback). When `--base-url` is a loopback URL the 1 s call spacing drops to 0; the spacing logic itself is unit-tested with an injected clock.
  - Every recording the probe touches is recorded as `FACT recording[<n>].sha256`, `.file_id_h8` (first 8 hex of sha256(file_id)), `.bytes`, `.codec`, `.container`, `.duration_api_s`, `.duration_ffprobe_s`, `.route` — audio SHA-256 is the recording's identity (see 01-09 assumption delta).
- Writes evidence itself: header (UTC, probe sha256, exact argv, git short SHA), `ROUTE-VERDICT …` (C-01), `FACT <key>: <value>`, `ATTESTED <key>: <value>`. Before writing it asserts the text contains none of the live secrets it holds and none of the C-01 refusal patterns; on failure it exits 3 and writes nothing.
- Exit codes: 0 WORKS · 10 BLOCKED · 11 INCONCLUSIVE · 2 usage/local error · 3 redaction self-check failed.
- Audio goes to `--out-dir` (default `~/Holo-private/phase1/ingest/`) as `<sha256[:12]>.<ext from ffprobe format>`; at most 2 recordings and 300 MB per run; at most 30 HTTP calls per run, at least 1 s apart; `list_recordings` limit ≤ 20.

<a id="c-06-eval-cli"></a>
## C-06 STT harness CLI (`tools/stt-eval/eval.py`, D-07..D-14, D-33)

- Data dir `--golden DIR` (the operator's is `~/HoloGolden`): `golden.json`, `audio/`, `refs/<id>.draft.txt`, `refs/<id>.txt`, `refs.lock`, `keyterms.txt` (optional), `cache/<sha256(audio)>/<config>-<sha256(canonical query)[:12]>.json` + `.meta.json`, `cache/<sha256(audio)>/tokens-<model>-<S1|S2>-<config>.json`, `cache/ledger.jsonl`, `results/<UTC>.json`.
- `golden.json` (operator-written from the template `scripts/operator-preflight.sh` prints): `{"convention":"codemix-v1","clips":[{"id","file","class":"en|hi|hinglish","speakers":int}],"long":{"id","file"}}`.
- Subcommands (exactly three; D-14):
  - `transcribe --golden DIR --configs <list> [--long] [--refresh CFG]` — the only command that spends money. Configs: `N2` (Nova-2 drafts, `language=hi` for hi/hinglish clips and `en` for en clips; writes `refs/<id>.draft.txt` when absent), `C1` `language=multi`, `C2` `language=multi&language_hint=hi&language_hint=en`, `C3` `language=hi`, `C4` `detect_language=true`, `C5` = `C1` + one `keyterm=` per line of `keyterms.txt` (only if ≥ 5 lines). Every request adds the fixed options `model=nova-3&smart_format=true&punctuate=true&diarize_model=v2&utterances=true&mip_opt_out=true` (N2 uses `model=nova-2`; `diarize=true` is never sent). C1–C5 refuse (exit 3) unless every clip has `refs/<id>.txt`; the first candidate run writes `refs.lock` (sha256 per ref) and later runs refuse on any hash mismatch. Cache hit = no request. Before each paid request: projected list cost = ffprobe minutes × rate; refuse (exit 4) when `ledger total + projected > HOLO_STT_CAP_USD` (default `5.00`). 200 only → atomic write + ledger append; non-200 → print status + body, write nothing, exit 1. Timeout 900 s, sequential.
  - `score --golden DIR` — offline (no network code path is reachable). Exit 2 naming every missing input when golden C1–C4 caches or refs are missing. Prints the metrics table and the lines `DEFAULT-MODE:`, `SCRIPT-POLICY:`, `ENGLISH-GUARD:`, `SPEAKER-GUARD:`, `DECISION-STRENGTH:`, `PROCESSING-TIME`, `TOKENS-PER-HOUR …`, `COST-PER-AUDIO-HOUR <config>: <usd> (list price, from the ledger)`, `LEDGER-TOTAL-USD (LIST-PRICE ESTIMATE):`, `ESCALATE:` (only when the operator must decide) and finally `COMPLETE: yes|no` (`no` while long-file or token caches are absent; those lines then read `MEASUREMENT UNAVAILABLE — …`).
  - `tokens --golden DIR --configs <a>,<b>` — free `POST https://api.anthropic.com/v1/messages/count_tokens` (`anthropic-version: 2026-10-21`) for `claude-opus-5-5`, `claude-sonnet-5-5`, `claude-haiku-5-5` × layouts S1/S2 × the two configs on the long file, plus empty baselines; cached.
- Keys are read inside the process with `security find-generic-password -s holo-deepgram|holo-anthropic -a "$USER" -w`; never from argv, env files or stdin echo; never printed.
- The SC-2 command, verbatim: `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/HoloGolden`.

<a id="c-07-preflight"></a>
## C-07 Operator-input preflight (`scripts/operator-preflight.sh`)

- `scripts/operator-preflight.sh [--only a,b,...] [--template]`, inputs: `deepgram-key`, `anthropic-key`, `golden`, `long`, `fold`. Default = all.
- One row per input: `READY <input> <detail>` or `MISSING <input> <what the operator does>`; exit 0 only when every requested input is READY.
- Keys: `security find-generic-password -s <svc> -a "$USER"` with output discarded (never `-w`). `golden`: `golden.json` parses and lists ≥ 3 clips, each file present with ffprobe duration in [240, 360] s inclusive, with ≥ 1 `en` and ≥ 2 `hi|hinglish`; 6 clips → `FULL`, 3–5 → `WEAKER`. `long`: the `long` file is ≥ 3600 s. `fold`: exactly one `device` in `$ADB devices` and `ro.product.model` printed.
- `HOLO_GOLDEN_DIR` overrides `~/HoloGolden`. `--template` prints a `golden.json` template and exits 0.

<a id="c-08-secrets-and-outward"></a>
## C-08 Secrets, spend and outward actions (D-04, D-22, D-31, D-33, orchestrator rulings 5–6)

- Keychain services `holo-deepgram` and `holo-anthropic` (account `$USER`), created by the operator with `security add-generic-password -s <svc> -a "$USER" -w` (prompted). Claude never types, prints, pastes or relays a password, OTP, token or key; scripts read keys at run time.
- Plaud probes that sign in run in the operator's own Terminal. Claude reads only the redacted evidence file.
- Spend caps: Deepgram $5 (harness ledger), Claude $5 (Anthropic Console workspace limit set by the operator). CI makes no paid or private API call and holds no secrets.
- Outward actions (repo creation, any push, PR open, merge) happen only after the operator approves at 01-14 Task 2, and never inside an `<automated>` gate.

<a id="c-09-gate-idiom"></a>
## C-09 Gate idiom (plan-phase exit gate runs every `<automated>` before any code exists)

- Guard every named file or tool first and fail cleanly: `test -f <path> || { echo "MISSING: <path> (pre-execution)"; exit 1; }`. Never let a gate print the shell's own missing-file or missing-command text.
- `set -euo pipefail` in any multi-statement gate. Expected-failure checks use `if <cmd>; then echo "FAIL: <why>"; exit 1; fi`, never a bare `!`.
- No push, PR, merge, sudo, ssh or git history mutation inside a gate.
