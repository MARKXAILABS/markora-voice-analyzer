# Phase 1 — Contracts (single source)

Every plan that needs one of these cites its anchor and lists this file in `<read_first>`. Never copy a contract into a plan; fix it here once. Authority order: `01-CONTEXT.md` (D-01..D-35) > this file > `01-RESEARCH.md`.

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
- **Privacy (T-07):** no audio, transcript text beyond synthetic fixtures, reference text, recording titles or file names, tokens, keys, presigned URLs or screenshots in git. Private material lives under `~/Markora-private/phase1/{ingest,import,evidence}/` and `~/MarkoraGolden/`; evidence holds hashes, sizes, durations and aggregate metrics only. The repo is public (D-22): no home path, personal e-mail or phone number either, enforced by `scripts/privacy-scan.sh` (C-08).
- **Hex digests in committed files (detect-secrets hook, e446051):** the hook rejects a hex digest standing alone as a value: quoted (`"<hex>"`) under any key except a `"sha256"` key alone on its line, or alone after `key:` / `key=` (a 12-hex prefix too). Measured 2026-12-02 with the hook's exact arguments. A committed file or evidence block carries a digest only as:
  - one of the five excluded shapes: `"sha256": "<64hex>"` alone on a line of indented JSON; `--hash=sha256:<64hex>`; `uses: <owner>/<repo>[/<path>]@<40hex>`; `rev: <40hex>`; `<64hex>  <name>.tar.gz|.tgz|.zip`;
  - a shasum line `<hex>  <file name>`;
  - a `sha256=<hex>` or `head=<hex>` field after a tag and another field (`ITEM … sha256=… route=…`, `IMPORT_OK … sha256=…`, `RUN success head=…`, `FACT <key>: sha256=<hex>`).

  Never raw API JSON that holds digests (PyPI, `brew info --json`, `gh … --json` without `--jq`), never an array of hashes. Tests compute expected digests at run time (`hashlib`, `MessageDigest`); a fixed published vector (e.g. RFC 7636 Appendix B) carries `# pragma: allowlist secret` (`//` in Kotlin) on its line. A plan never edits `.secrets.baseline` to admit a digest.

<a id="c-02-ids-and-names"></a>
## C-02 Frozen identifiers and APP_NAME (D-17, D-18; confirmed at 01-01 Task 2)

| Use | Value |
|---|---|
| Android `applicationId`, `:androidApp` namespace, macOS `bundleID`, Kotlin root package | `com.markxailabs.markora` |
| `:shared` namespace | `com.markxailabs.markora.shared` |
| Desktop main class | `com.markxailabs.markora.desktop.MainKt` |
| Gradle `rootProject.name` | `markora` |
| Desktop data dir | `~/Library/Application Support/com.markxailabs.markora/` |
| Android data dir | `context.filesDir` |
| Log tag (Android) / stdout prefix (desktop) | `markora` |

- `APP_NAME=Markora` lives in `gradle.properties`; the `APP_NAME` environment variable overrides it. Each consuming build script reads `providers.environmentVariable("APP_NAME").orElse(providers.gradleProperty("APP_NAME"))` and calls `require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}")))`. Consumers: generated `com.markxailabs.markora.AppConfig.APP_NAME` (`:shared` task `genAppConfig`), Android `manifestPlaceholders["appName"]`, desktop `nativeDistributions.packageName` and window title.
- APP_NAME never feeds an identifier, path, data dir, Keychain service, database name or Drive folder. `scripts/app-name-scan.sh` fails `check` if the current APP_NAME value appears (case-sensitive) in `shared/`, `androidApp/`, `desktopApp/` or `*.kts` outside `gradle.properties`.

<a id="c-03-app-entry"></a>
## C-03 App entry, consent and import contract (D-19, D-26)

- `@Composable fun App(consentAccepted: Boolean, onAccept: () -> Unit, status: String = "")` in package `com.markxailabs.markora` (`:shared` commonMain). When `consentAccepted` is false it renders `ConsentScreen(onAccept)` only; otherwise a main screen showing `AppConfig.APP_NAME` and `status`.
- `const val CONSENT_VERSION = 1`; marker file `consent-v$CONSENT_VERSION` in the platform data dir (C-02). Hosts check `exists()` before first composition and call `createNewFile()` only inside `onAccept`. A wording change bumps the version.
- When the notice is shown, the host logs exactly `CONSENT_SHOWN v1` (desktop: stdout line `markora CONSENT_SHOWN v1`; Android: `Log.i("markora", "CONSENT_SHOWN v1")`).
- Draft wording v1 (operator approves at 01-13 Task 2; `{APP_NAME}` = `AppConfig.APP_NAME`): "**Recording consent.** {APP_NAME} transcribes and summarises recordings that may include other people. Recording laws differ by place, and some require everyone's consent. You are responsible for getting consent where you record. Audio and transcripts stay on your devices and your own Google Drive. They are sent only to the speech-to-text and AI providers you choose, using your own keys." One button: "I understand".
- Import (both platforms): stream-copy the source into `<data dir>/import/<sha256>.<lowercased ext>` while hashing with `MessageDigest("SHA-256")`; never use the incoming display name as a path. Log exactly `IMPORT_OK mime=<mime or unknown> bytes=<n> sha256=<64 lowercase hex>` (no file name: Plaud export names are recording titles). Show name, bytes and SHA-256 through `App(status = ...)`.

<a id="c-04-build-and-device"></a>
## C-04 Build entry points and device commands (D-20, D-21, D-23)

- `scripts/gw` is the only Gradle entry on the Mac: it sets `JAVA_HOME` to `/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` when unset, fails with `MISSING: JDK 21` if `$JAVA_HOME/bin/java` is absent, then `exec`s `./gradlew "$@"`. CI calls `./gradlew` directly after `setup-java`.
- `gradle/gradle-daemon-jvm.properties` = `toolchainVersion=21`. `local.properties` (gitignored) holds `sdk.dir=/opt/homebrew/share/android-commandlinetools`, written by `scripts/bootstrap-macos.sh`.
- `ADB=/opt/homebrew/share/android-commandlinetools/platform-tools/adb`. A fresh first launch on the Fold: `$ADB uninstall com.markxailabs.markora` (failure allowed) → `scripts/gw :androidApp:installDebug` → `$ADB logcat -c` → `$ADB shell am start -n com.markxailabs.markora/.MainActivity` → `$ADB logcat -d -s markora:I`.
- SDK spike runner `scripts/run-sdk-spike.sh`: installs the debug and androidTest APKs, discovers the runner with `$ADB shell pm list instrumentation`, sets an EXIT trap that runs `run-as com.markxailabs.markora rm -f files/spike-key`, clears `logcat -b all -c`, writes the key (read inside the script from the Keychain) over **stdin** with `printf '%s' "$api_key" | $ADB shell -T "run-as com.markxailabs.markora sh -c 'umask 077; mkdir -p files; cat > files/spike-key'"`, then runs `am instrument -w -e class com.markxailabs.markora.spike.AnthropicSdkSpikeTest <runner>`. The test reads `targetContext.filesDir/spike-key` once and deletes it at once. **The key is never in any argv: the device's adbd logs every shell command line** (01-13 run 1 leaked the full key that way through `am instrument -e anthropicKey`). It never uses `set -x`, never echoes the key, never writes it to a file on the Mac, and prints the instrumentation result lines plus `KEY-PREFIX-IN-LOGCAT: <count>` (hits of the key's first 12 and last 12 characters in `logcat -b all -d`, taken with nothing cleared since the pre-run clear, plus hits in the instrumentation output; must be 0; the substrings are never printed).

<a id="c-05-probe-cli"></a>
## C-05 Plaud probe CLI (`tools/plaud-probe/probe.py`, D-01..D-05)

- Python 3.10+ stdlib only. Never prints or writes: access/refresh tokens, `code`, `code_verifier`, `client_id` (length only), presigned/download URLs (host + `download_expires_at` only), account e-mail (`a***@domain`), user id (first 8 hex of its sha256), recording names, serial numbers (last 4 only).
- Modes:
  - `--metadata-only --evidence FILE`: unauthenticated GETs of `/.well-known/oauth-authorization-server`, `/.well-known/oauth-protected-resource` and `/health` on `--base-url` (default `https://mcp.plaud.ai`); writes `FACT metadata.<key>: <value>` lines.
  - default (official route): DCR → PKCE S256 authorize in the system browser → loopback `http://127.0.0.1:53682/callback` (bound to 127.0.0.1, single use, `state` checked, 180 s timeout) → token → MCP `initialize` / `tools/list` / `tools/call` → download → sha256 → ffprobe → refresh rotation → fact table → operator prompts (`input()`) for the attested rows.
  - `--route v4` (01-12, only if official is BLOCKED): host via `input()`, session token via `getpass.getpass()`.
  - `--attest-session --evidence FILE`: appends `ATTESTED phone_signed_in: yes|no @ <UTC>`.
  - Test-only: `--base-url http://127.0.0.1:<port>` and `--no-browser` (the probe GETs the authorize URL itself with `urllib` instead of opening a browser; the fake server auto-approves and redirects to the loopback callback). When `--base-url` is a loopback URL the 1 s call spacing drops to 0; the spacing logic itself is unit-tested with an injected clock.
  - Every recording the probe touches is recorded as `FACT recording[<n>].audio: sha256=<64 hex>` (C-01 digest shapes), `.file_id_h8` (first 8 hex of sha256(file_id)), `.bytes`, `.codec`, `.container`, `.duration_api_s`, `.duration_ffprobe_s`, `.route` — audio SHA-256 is the recording's identity (see 01-09 assumption delta).
- Writes evidence itself: header (UTC, `- probe: tools/plaud-probe/probe.py sha256=<hex>`, exact argv, git short SHA), `ROUTE-VERDICT …` (C-01), `FACT <key>: <value>`, `ATTESTED <key>: <value>`. Before writing it asserts the text contains none of the live secrets it holds and none of the C-01 refusal patterns; on failure it exits 3 and writes nothing.
- Exit codes: 0 WORKS · 10 BLOCKED · 11 INCONCLUSIVE · 2 usage/local error · 3 redaction self-check failed.
- Audio goes to `--out-dir` (default `~/Markora-private/phase1/ingest/`) as `<sha256[:12]>.<ext from ffprobe format>`; at most 2 recordings and 300 MB per run; at most 30 HTTP calls per run, at least 1 s apart; `list_recordings` limit ≤ 20.

<a id="c-06-eval-cli"></a>
## C-06 STT harness CLI (`tools/stt-eval/eval.py`, D-07..D-14, D-33, D-34)

- Data dir `--golden DIR` (default `${MARKORA_GOLDEN_DIR:-$HOME/MarkoraGolden}`, outside git), built by `fetch_public.py` (C-10): `golden.json`, `audio/`, `refs/<id>.txt`, `coverage/<id>.wav` + `coverage/<id>.txt`, `refs.lock`, `SOURCES.md`, `raw/`; plus `keyterms.txt` (optional, operator-written), `cache/<sha256(audio)>/<config>-<sha256(canonical query)[:12]>.json` + `.meta.json` (or `.error.json`, coverage configs only), `cache/<sha256(audio)>/tokens-<model>-<S1|S2>-<config>.json`, `cache/ledger.jsonl`, `results/<UTC>.json`. eval.py never writes `golden.json`, `raw/`, `audio/`, `coverage/` or any reference, and prints paths relative to DIR.
- `golden.json` (written by fetch_public.py): `{"convention":"codemix-v1","basis":"public-set","clips":[{"id","file","class":"en|hi|hinglish","speakers":int,"source"}],"long":{"id","file","source"},"coverage":{"languages_pinned_utc","untested":[<code>, …],"items":[{"id","lang","file","multi":bool,"metric":"wer|cer","source"}]}}`.
  - `source` = `{"dataset","licence","item"}` (SPDX id; `item` = row, window or recording id). `basis` absent reads `unspecified`; `coverage` absent = no coverage pass.
  - Reference of clip `<id>` = `refs/<id>.txt`; of coverage item `<id>` = `coverage/<id>.txt`. `metric` is `cer` when the part of `lang` before `-` is zh, ja, th, lo, km or my, else `wer`.
- `refs.lock`: one `<sha256>  <path relative to DIR>` line per reference golden.json names, sorted by path (the `shasum -a 256` format, so `(cd DIR && shasum -a 256 -c refs.lock)` verifies it). fetch_public.py writes it right after the references (C-10); when it is absent, eval.py's first paid run writes it before any request. Neither ever rewrites an existing lock.
- Subcommands (exactly three; D-14):
  - `transcribe --golden DIR --configs <list> [--long] [--refresh CFG]` — the only command that spends money.
    - Clip configs: `C1` `language=multi`, `C2` `language=multi&language_hint=hi&language_hint=en`, `C3` `language=hi`, `C4` `detect_language=true`, `C5` = `C1` + one `keyterm=` per line of `keyterms.txt` (only if ≥ 5 lines). `--long` runs the named clip configs on the long file only.
    - Coverage configs (D-34; `coverage.items` only, never clips or the long file): `L` = `language=<item lang>` on every item; `M` = `language=multi` on items with `multi: true`.
    - Every request adds the fixed options `model=nova-3&smart_format=true&punctuate=true&diarize_model=v2&utterances=true&mip_opt_out=true`; `diarize=true` is never sent.
    - Every paid run refuses (exit 3) unless every reference exists and matches `refs.lock` (written first when absent). Cache hit = no request.
    - Before each paid request: projected list cost = ffprobe minutes × $0.0052 (the multilingual list rate, an upper bound for monolingual configs) + $0.0013/min when keyterms are sent; refuse (exit 4) when `ledger total + projected > MARKORA_STT_CAP_USD` (default `5.00`).
    - 200 only → atomic write + ledger append. Non-200 → print status + body, write nothing, exit 1; except `L`/`M` with HTTP 400 or 422, which write `<config>-<qhash>.error.json` (status and key-free body) and continue: a refused language is a coverage result. Timeout 900 s, sequential.
  - `score --golden DIR` — offline (no network code path is reachable). Exit 2 naming every missing input when golden C1–C4 caches or refs are missing. Prints `BASIS: <basis>`, the metrics table and the lines `DEFAULT-MODE:`, `SCRIPT-POLICY:`, `ENGLISH-GUARD:`, `SPEAKER-GUARD:`, `DECISION-STRENGTH:` (`FULL` at ≥ 6 clips, `WEAKER` at 3–5), `PROCESSING-TIME`, `TOKENS-PER-HOUR …`, `COST-PER-AUDIO-HOUR <config>: <usd> (list price, from the ledger)`, `LEDGER-TOTAL-USD (LIST-PRICE ESTIMATE):`, `ESCALATE:` (only when the operator must decide); then, when golden.json has `coverage`, the line `COVERAGE (informational, never part of the decision, D-34)`, one `COVERAGE <lang> <L|M> <WER|CER> <percent> n=<reference words|chars>` row per result (`ERROR <status>` for an error file; sorted by lang, then config) and `COVERAGE-UNTESTED (<n>): <codes> — no free gold source`; and finally `COMPLETE: yes|no`.
    - `COMPLETE: no` while the long-file, token or (when `coverage` exists) any L/M result is absent; those lines then read `MEASUREMENT UNAVAILABLE — …`.
    - Coverage text normalisation: NFC, casefold, Unicode P* removed, whitespace collapsed (removed for CER), `S<n>: ` prefixes dropped; never skel(). Coverage results never change a decision line.
  - `tokens --golden DIR --configs <a>,<b>` — free `POST https://api.anthropic.com/v1/messages/count_tokens` (`anthropic-version: 2026-10-21`) for `claude-opus-5-5`, `claude-sonnet-5-5`, `claude-haiku-5-5` × layouts S1/S2 × the two configs on the long file, plus empty baselines; cached.
- Keys are read inside the process with `security find-generic-password -s markora-deepgram|markora-anthropic -a "$USER" -w`; never from argv, env files or stdin echo; never printed.
- The SC-2 command, verbatim: `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden`.

<a id="c-07-preflight"></a>
## C-07 Operator-input preflight (`scripts/operator-preflight.sh`)

- `scripts/operator-preflight.sh [--only a,b,...]`, inputs: `deepgram-key`, `anthropic-key`, `golden`, `long`, `fold`. Default = all.
- One row per input: `READY <input> <detail>` or `MISSING <input> <what to do>`; exit 0 only when every requested input is READY.
- Keys: `security find-generic-password -s <svc> -a "$USER"` with output discarded (never `-w`); MISSING names the operator's `security add-generic-password` command.
- `golden` and `long` check the dir fetch_public.py builds (C-10); they are no longer operator inputs (D-07 revised). Their MISSING rows name `python3 -I tools/stt-eval/fetch_public.py --golden <dir>`.
  - `golden`: `golden.json` parses and lists ≥ 3 clips, each file present with ffprobe duration in [240, 360] s inclusive (the public clips are 283–301 s), with ≥ 1 `en` and ≥ 2 `hi|hinglish`; ≥ 6 clips → `FULL`, 3–5 → `WEAKER` (the public set has 7).
  - `long`: the `long` file is ≥ 3540 s inclusive (three rows joined to 3,600 s nominal; decoded lengths can fall slightly short, and D-13 normalises tokens by the measured duration).
- `fold`: exactly one `device` in `$ADB devices` and `ro.product.model` printed.
- `MARKORA_GOLDEN_DIR` overrides `~/MarkoraGolden`.

<a id="c-08-secrets-and-outward"></a>
## C-08 Secrets, spend and outward actions (D-04, D-22, D-31, D-33, orchestrator rulings 5–6)

- Keychain services `markora-deepgram` and `markora-anthropic` (account `$USER`), created by the operator with `security add-generic-password -s <svc> -a "$USER" -w` (prompted). Claude never types, prints, pastes or relays a password, OTP, token or key; scripts read keys at run time.
- Plaud probes that sign in run in the operator's own Terminal. Claude reads only the redacted evidence file.
- Spend caps: Deepgram $5 (harness ledger; projection ≈ $1.60, D-33), Claude $5 (Anthropic Console workspace limit set by the operator). CI makes no paid or private API call and holds no secrets.
- Public-dataset downloads (C-10) are anonymous read-only GETs: no key, no account, no spend; they are not outward actions.
- Outward actions (repo creation, any push, PR open, merge) never run inside an `<automated>` gate. D-22 records the operator's approval of the **public** repo `MARKXAILABS/markora-voice-analyzer` (operator, verbatim: "make public repo and use name markxora voice anlyser or like that correct spelling"; spelling corrected to markora per D-36); on it, 01-14 creates the repo, pushes Phase 1 and opens the PR, and 01-16 merges once CI is green, with no further approval checkpoint.
- Publication gate (D-22): the first push waits for `scripts/privacy-scan.sh` (01-14) to exit 0 over the tree, every commit, every message and every author/committer identity; every later push re-runs it in the pre-push hook and in CI. History is rewritten only locally, before any remote exists, after a verified backup bundle in `~/Markora-private/`; never force-pushed.
- CI-run evidence (`raw/ci-run.md`, 01-14 and 01-16): `tools/evidence.sh <ci-run.md> "<claim>" -- gh run view <id> --json conclusion,headSha,event,jobs --jq '"RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")'`. The run-level verdict is the `RUN <conclusion> head=<sha> …` line; gates read that line, never a job's conclusion. The head SHA stays a `head=` field (C-01 digest shapes).

<a id="c-09-gate-idiom"></a>
## C-09 Gate idiom (plan-phase exit gate runs every `<automated>` before any code exists)

- Guard every named file or tool first and fail cleanly: `test -f <path> || { echo "MISSING: <path> (pre-execution)"; exit 1; }`. Never let a gate print the shell's own missing-file or missing-command text.
- `set -euo pipefail` in any multi-statement gate. Expected-failure checks use `if <cmd>; then echo "FAIL: <why>"; exit 1; fi`, never a bare `!`.
- No push, PR, merge, sudo, ssh or git history mutation inside a gate.

<a id="c-10-public-fetch"></a>
## C-10 Public golden-set fetch (`tools/stt-eval/fetch_public.py`, D-07, D-08, D-34, D-35)

- `python3 -I tools/stt-eval/fetch_public.py --golden DIR [--manifest tools/stt-eval/public-manifest.json]`: Python 3.10+ stdlib plus the `ffmpeg`/`ffprobe` binaries; no key, no account, no spend. Exit 0 ok · 1 network/HTTP failure after retries · 2 usage or missing tool · 3 integrity (sha256 or refs.lock mismatch, unsafe input, a selection rule that cannot be met).
- Sources (sizes from `_discuss/D-public-golden-set.md` §6 download estimate). Excluded: DiarBench in-the-wild rows (YouTube-derived), Common Voice (account + terms), the 443 MB OpenSLR 104 archive.

| Source | Licence | Items | ≈ Download |
|---|---|---|---|
| Indic DiarBench `sarvamai/indic-diarbench` | CC BY 4.0 | HI-1..HI-4 (Hindi test rows 82, 83, 62, 75), long (rows 73 + 74 + 77), coverage brx/ks/kok/sat (shortest near-field rows) | 58 + 115 + 13 MB |
| MUCS 2021 Hindi-English test via HF mirror `dianavdavidson/MUCS-Hinglish` (original: OpenSLR 104) | CC BY-SA 4.0 (the original's; the mirror's label is ignored) | HE-5 | ≈ 10 MB |
| AMI `edinburghcstr/ami` `ihm`/`test` rows + AMI mirror `<meeting>.Mix-Headset.wav` | CC BY 4.0 | EN-1 EN2002a, EN-2 IS1009b, 60–360 s | ≈ 137 MB (≈ 15 MB by reconstruction) |
| FLEURS `google/fleurs` `data/<cfg>/test.tsv` + streamed head of `data/<cfg>/audio/test.tar.gz` | CC BY 4.0; cite Conneau et al. 2022, arXiv:2205.12446 | 78 coverage languages, 2 test utterances each | ≈ 170 MB |
| **Total** | | | **≈ 500 MB** (≈ 380 MB with AMI reconstruction) |

- Manifest `tools/stt-eval/public-manifest.json` (committed to a public repo, so public dataset URLs and hashes only: no home path, e-mail, token or signed URL; every URL `https://` on `huggingface.co`, `datasets-server.huggingface.co`, `groups.inf.ed.ac.uk` or `developers.deepgram.com`): `{"version":1,"deepgram_languages":{"source","pinned_utc","base":[…],"multi":[…]},"items":[{"id","role":"clip|long|coverage","dataset","licence","attribution","urls":[…],"select":{…},"expect":{…},"class","speakers","lang","parts":{"text":{"sha256":hex|null},"audio":{"sha256":hex|null}}}]}` (`class`/`speakers` on clips, `lang` on coverage items; AMI items add `"audio_reconstructed":{"sha256":hex|null}` to `parts`). The file is always `json.dumps(m, indent=2, ensure_ascii=False) + "\n"` (key order kept), so every hash sits alone on a `"sha256": "<64 lowercase hex>"` line, the one JSON shape e446051's detect-secrets rule admits (C-01). Never an array of hashes, never a part name as the hash's key, never compact JSON. `select` = row offsets, `end_s`, meeting and offset range, or FLEURS config; `expect` = `num_speakers` / `duration_seconds`, re-checked before each audio download (mismatch → exit 3). The Deepgram language lists are pinned when the manifest is authored (01-03).
- TOFU. A part's sha256 is taken over the concatenation of its files `raw/<id>.<part>.0`, `.1`, … in index order (indices contiguous from 0; a single file is `.0`):
  - `text`: one file per transcript source read: the TSV bytes, or for each `/rows` page the UTF-8 of `json.dumps(<transcript fields of its rows>, sort_keys=True, ensure_ascii=False)` (the response also carries a signed URL that changes; it is never stored);
  - `audio`: the downloaded audio bodies in selection order: one file for a single row or the AMI mirror WAV, one per row for the long item and MUCS, one per selected FLEURS tar member holding that member's `extractfile()` bytes (never the compressed stream);
  - `audio_reconstructed` (AMI only): the in-window utterance audio bodies in rule-4 order.
  - A null part is downloaded fresh (its old raw files deleted first), filled and the manifest rewritten; a filled part whose raw files hash to it is reused with no request; a filled part whose raw files are missing or differ has them deleted and re-downloaded by its pinned route, and a result that differs → exit 3 naming the item, nothing written for it.
  - A filled audio part pins the route. AMI with `audio_reconstructed` filled stays on reconstruction and never contacts the mirror; with `audio` filled it never reconstructs; both null → mirror (3 tries), then reconstruction; both filled → exit 3. So a complete `raw/` with a filled manifest makes no HTTP request at all (`downloaded_mb=0`), whatever the mirror's state.
- Files, under DIR only: `raw/` (created mode 700; downloads only, named `<item id>.<part>.<n>` as above, never after a remote or tar-member name) → `audio/<id>.wav`, `coverage/<id>.wav` (`ffmpeg -nostdin -v error -i <raw path> -ac 1 -ar 16000 -c:a pcm_s16le <out>`), `refs/<id>.txt`, `coverage/<id>.txt`, `golden.json` and `refs.lock` (C-06; an existing lock that differs → exit 3), `SOURCES.md` (per item: dataset, licence, attribution, manifest URL, row or window, audio sha256). `keyterms.txt`, `cache/` and `results/` are never touched.
- Untrusted data: `python3 -I`; subprocess argument lists, no shell; FLEURS via `tarfile.open(fileobj=<HTTP response>, mode="r|gz")` and `extractfile()` bytes only. A member is used only if `isfile()`, its name matches `^test/[0-9]+\.wav$`, it is ≤ 10 MB and it is listed in test.tsv; the stream closes once 2 are taken (fewer than 2 within the first 20 members → exit 3). Nothing is extracted to a member path; no downloaded file is executed or imported. Derived URLs (a row's signed `audio[0].src`, redirects) must be `https://` and are never printed or stored.
- Selection:
  - DiarBench: `https://datasets-server.huggingface.co/rows?dataset=sarvamai/indic-diarbench&config=<Language>&split=test&offset=<i>&length=1`, audio from `audio[0].src`. HI-4 `end_s` = 278.0. Long = rows 73, 74, 77 joined end to end.
  - MUCS: rows from `select.offset` in order while the recording id in `segment_id` (`<spk>_<rec>_<nnnn>`) is the first row's, until ≥ 290 s; the recording ends before 240 s → exit 3.
  - AMI: the meeting's rows in the `select` offset range with `begin_time ≥ 60` and `end_time ≤ 360`; audio = the mirror WAV cut to 60–360 s. While both audio parts are null (TOFU route pinning above), after 3 failed tries (5xx or timeout; 10 s, then 30 s apart) the window is rebuilt: each in-window utterance's audio is converted to PCM16 16 kHz and summed, clipped to int16, at `begin_time − 60` into a 300 s buffer, and `AMI-FALLBACK <meeting>: reconstructed from <n> utterances` is printed (D-07).
  - FLEURS: the first 2 qualifying members, joined with 1 s of zero samples (stdlib `wave`).
- Converter rules → codemix-v1 (D-08; each pinned by a `test_fetch.py` test):
  1. DiarBench: `<word>(<gloss>)` or `<word> (<gloss>)` → `<gloss>` (`एग्ज़ैक्टली(exactly)` → `exactly`, `एक (1)` → `1`).
  2. DiarBench, MUCS, AMI: `[...]` tags and `।` removed; filler tokens `हम्म`, `अ`, `अं`, `उम्म`, `hmm`, `um`, `uh` removed (the word `हम` stays); whitespace collapsed; empty segments dropped.
  3. MUCS: text kept as given (Hindi in Devanagari, English in lowercase Latin), segments in `segment_part` order.
  4. AMI: text lowercased before rule 2; utterances ordered by (`begin_time`, `end_time`, `speaker_id`).
  5. FLEURS: the `transcription` field (4th TSV column) verbatim, utterances in archive order, one `S1:` line.
  6. Turns: segments ordered by (start, end); speakers numbered `S1`, `S2`, … by first appearance; a new `S<n>: ` line whenever the speaker changes.
  7. Cut (`end_s`): segments starting before `end_s` are kept; a kept segment ending after `end_s` → exit 3.
- Output (captured into G2 by `tools/evidence.sh`; no URL beyond the manifest's, no absolute path, no transcript text): one `ITEM <id> <dataset> <licence> audio_s=<seconds> sha256=<hex of the audio part used> route=<direct|reconstructed> fetch=<downloaded|reused>` line per item, an `AMI-FALLBACK <meeting>: reconstructed from <n> utterances` line for every item on the reconstruction route (built or reused), `REFS-LOCK written|verified <n>`, and as the very last line `FETCH-SUMMARY items=<n> clips=<n> coverage=<n> untested=<n> downloaded_mb=<n> ami_fallback=<0|1>`. `downloaded_mb` = every HTTP body byte received this run, in MB rounded up (0 only when no request was made); `ami_fallback=1` when any item's route is `reconstructed`. Gates read the FETCH-SUMMARY line, which survives evidence.sh's 200-line tail.
