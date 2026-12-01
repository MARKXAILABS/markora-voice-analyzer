# Phase 1 — Ingest + Security + Legal specialist resolution

Author: ingest/security/legal specialist architect · 2026-12-01 · slice: D-01..D-06, D-29..D-31, overlap D-22, D-32.
Everything below marked **[verified]** was read or run in this session. Commands are shown so they can be re-run.

## 0. What I verified at source (load-bearing facts)

Scratch: `/private/tmp/claude-501/plaud-src/` (tarballs extracted only; nothing from them was executed).

| # | Fact | How verified |
|---|---|---|
| F1 | `@plaud-ai/cli` 0.3.16 and `@plaud-ai/mcp` 0.3.15 (both modified 2026-11-30) declare **no `license` field** in `package.json`. That means all rights reserved: the protocol can be learned from them, but **no code may be copied**. | `npm view`, then read `cli/package/package.json` and `mcp/package/package.json`. Tarball sha256: cli `783089b5…26c2`, mcp `190f3d5a…9c` |
| F2 | The CLI has two auth chains. **"portal"**: authorize at `https://web.plaud.ai/platform/oauth`, token at `https://platform.plaud.ai/developer/api/oauth/third-party/access-token`, a Plaud-issued `client_id` (the CLI's own is hard-coded as `client_f9e0b214-…`) plus an optional secret, API `/open/third-party/files/`. **"identity"** is now the default for a fresh login: `https://mcp.plaud.ai` with **RFC 7591 Dynamic Client Registration** (`POST /register`, `token_endpoint_auth_method: "none"`, i.e. a public client), **PKCE S256**, `resource=https://mcp.plaud.ai/mcp`, default scope `files-all file-sources file-notes file-audio`. | `cli/package/dist/index.js` lines 20401-20480 (DCR), 20540-20548 (defaults, scope), 20590-20606 (identity profile, `registrationUrl` at 20599), 20700-20716 (PKCE params), 22156-22183 (`resolveCliConfig`: fresh install → `identity`; portal `client_id` default at 22175) |
| F3 | Live authorization-server metadata: `registration_endpoint: https://mcp.plaud.ai/register`, `code_challenge_methods_supported: ["S256"]`, `token_endpoint_auth_methods_supported` includes `"none"`, grants `authorization_code` + `refresh_token`. No `scopes_supported` is advertised. Protected resource: `https://mcp.plaud.ai/mcp`. | `curl https://mcp.plaud.ai/.well-known/oauth-authorization-server` and `/.well-known/oauth-protected-resource` → HTTP 200 |
| F4 | Live `/health` (public): hosted server v0.3.14, `auth_mode: "auto"` (it serves both identity and portal chains; `routedPortal: 2597`), `write_tools_enabled: false`, `cimd_enabled: false`, `admittedGatewayRegions: ["ap-northeast-1","ap-southeast-1","eu-central-1","us-west-2"]`. Refresh tokens rotate with **replay detection** (`recentRotations`, `replayDetected` counters). | `curl https://mcp.plaud.ai/health` |
| F5 | DCR on the hosted server is **open**. Any `client_name` is accepted, and the `client_id` is an HMAC-signed encoding of name + redirect URIs, so it survives server restarts. The per-IP DCR rate limit is deliberately disabled. Redirect URIs are not allow-listed in this code. Plaud tracks `client_name` as `mcp_host`, so Plaud sees which client registered. | `mcp/package/dist/server-6DDOX7K3.js` 1164-1185 (clientsStore), 6349-6388 (rate-limit comments) |
| F6 | The hosted server's defaults are `DEFAULT_SCOPES = files-all file-sources file-notes`. **`file-audio` is allowed but not a default**, so a client that forgets to request it cannot download audio. | server-6DDOX7K3.js 3899-3900 |
| F7 | The data surface is `POST /mcp` (Streamable HTTP, **stateless**: `sessionIdGenerator: void 0`) and the same operations as plain REST `POST /api/v2/read/{operation}`. Bearer auth. Requests that carry an `Origin` header outside {claude.ai, chatgpt.com, …} get 403. A native app sends no Origin, so it passes. Responses over 1 MiB → 413. | server-6DDOX7K3.js 5735-5742, 6201-6209, 6482-6516, 6578-6579 |
| F8 | Original audio on the identity (Plaud 4.0) chain: `get_recording(file_id, include_downloads: true)` returns `contents[]`; for a `REC` file the original object has `content_type AUDIO` with `download_available`, `download_url`, `download_expires_at`; the link is a bearer capability. Highlight data exists as `MARK_MEMO` (scope `file-sources`) and `HIGHLIGHTS` (scope `file-notes`). Change feed: `get_changes` with `checkpoint`. On the portal chain only the legacy `list_files` / `get_file` (`presigned_url`, valid 24 h) work. | `mcp/package/skills/plaud-shared/SKILL.md` 46-48, 70; `references/tool-details.md` 9-17, 49; CLI `saveDownload` 23090-23125 |
| F9 | Plaud's docs frame MCP/CLI as for individuals: "Individuals can connect their Plaud account to any MCP-compatible AI client" (changelog, GA 2026-05-12). Data passes through Plaud's US-hosted MCP server "processed in transit only". The Developer Portal / partner credentials route is for **Plaud Embedded** (device SDK + transcription), not for reading a consumer's cloud. | `curl docs.plaud.ai/plaud-mcp-cli/{mcp,changelog}.md`, `documentation/get_started/quickstart.md` |
| F10 | The Plaud consumer Terms (rendered text, "Last Updated Date: November 14, 2025") contain the suspension clause ("terminate or suspend your account … immediately, without prior notice") and **no** "reverse engineer" or "decompile" text (0 hits). | `curl https://www.plaud.ai/pages/user-service-agreement` plus a text grep |
| F11 | Licences: Riffado `AGPL-3.0`; plaude-archiver `MIT`; OpenPlod `MIT`; **plaud-toolkit has no LICENSE file** (GitHub `license: null`); its README *says* "MIT" but no licence text ships. bleak `MIT` 3.1.0. | `gh api repos/<r>`, PyPI JSON |
| F12 | Riffado #373 (open): an email-OTP token on a Plaud **4.0** account gets an empty 200 from the legacy list and `{"status":-1800907,"msg":"Please re-align version"}` from `/file-app/v4/recordings/all`. Riffado README: Google/Apple sign-in accounts get nothing from email-code and need a pasted token / cookie capture. | `gh api repos/riffado/riffado/issues/373`, README lines 72-74 |
| F13 | plaude-archiver `--probe-device` "Reads status and lists recordings. Changes nothing", but it first needs the one-time `gen_key` fetch of the account's RSA private key, and the phone app must be disconnected. The **protocol version is in the BLE advertisement** (manufacturer data `0x005D`, bytes 18-19, e.g. `14 00` = 20), so a passive scan can read it without connecting. | plaude-archiver README 84-109, `PLAUD_NOTE_PRO_PROTOCOL.md` 72-76 |
| F14 | Licensee (`app.cash.licensee`, Apache-2.0) latest is **1.14.1** (Maven Central, 2025-10-08); its Unreleased section moves the minimum to Gradle 9.0. **Open issue #591** (2026-05-06): no `licenseeAndroid` task on modules using AGP 9's `com.android.kotlin.multiplatform.library` plugin; a maintainer reports it works on normal modules. jk1 `dependency-license-report` is 3.1.6 (2026-12-01, published today). | `gh api repos/cashapp/licensee/{releases,issues/591}`, Maven Central metadata, Gradle plugin portal metadata |
| F15 | AGPL canary artifact: `com.itextpdf:kernel:9.8.1` (jar HTTP 200). Its parent `com.itextpdf:root:9.8.1` POM declares "GNU Affero General Public License v3". | `curl` of Maven Central POMs |
| F16 | Local tools: gitleaks 8.30.1 (latest upstream release), detect-secrets 1.5.0 (latest), pre-commit 4.6.2, ffprobe/ffmpeg present, `uv` present, python3 3.15 (pyobjc-core 13.1 ships cp315 wheels). `security add-generic-password … -w` placed last prompts for the value ("recommended"). | `which`, `--version`, `man security` |
| F17 | GitHub: `MARKXAILABS` is a **User** account, not an org. The 17 self-hosted runners are **repo-scoped to `markx-ai-voice-platform`** and cannot serve another repo, so a Holo repo gets GitHub-hosted (billed-minute) runners. | `gh api user`, `gh api repos/MARKXAILABS/markx-ai-voice-platform/actions/runners` |

---

## D-01 — How to attempt the official Plaud OAuth route as a third-party client

**Selected:** **Register Holo's own OAuth client through Dynamic Client Registration at `https://mcp.plaud.ai/register`**, as a public client with PKCE S256 and a loopback redirect. Call the hosted MCP endpoint `POST https://mcp.plaud.ai/mcp` (JSON-RPC `tools/list` / `tools/call`) as an MCP client. Concretely:
- Register: `{"client_name": "<APP_NAME>", "redirect_uris": ["http://127.0.0.1:<port>/callback"], "grant_types": ["authorization_code","refresh_token"], "response_types": ["code"], "token_endpoint_auth_method": "none"}`. `client_name` is the `APP_NAME` value ("Holo"), never "Plaud CLI" or "Claude". `User-Agent: <APP_NAME>-probe/0.1`.
- Authorize: `https://mcp.plaud.ai/authorize?…&code_challenge_method=S256&scope=files-all file-sources file-notes file-audio&resource=https://mcp.plaud.ai/mcp&state=<random>`, opened in the operator's system browser.
- Scopes are read-only, and `file-audio` must be requested explicitly (F6). Never request `files-write` or `share-write`.
- Data calls: `tools/list` first. On the identity chain call `list_recordings`, then `get_recording{include_downloads:true}`, then `read_content` for MARK_MEMO/HIGHLIGHTS. If the tools answer UNSUPPORTED with the classic-chain message, use the portal-chain legacy `list_files` / `get_file` (`presigned_url`). **One transport, both chains.**
- The probe is a **Python-stdlib script** (`spikes/ingest/plaud_official_probe.py`, about 200 lines, no dependencies). It needs neither JDK nor Gradle, so gate 1 can run on day 0 in parallel with the toolchain install.

**Rejected:**
- *Reuse the CLI's public client* (`client_f9e0b214-…` on the portal chain, or DCR as "Plaud CLI"). That impersonates Plaud's first-party client: the consent screen would say "Plaud CLI", and it is exactly the conduct a ToS reviewer would flag.
- *Drive the official CLI as the probe.* It proves Plaud's client works, not that a third-party client does, so SC-1 is not met. It is unlicensed proprietary code (F1), needs Node, and sends PostHog telemetry by default.
- *Register a partner client on the Developer Portal.* That is the Plaud Embedded programme (device binding + transcription, F9), which the brief forbids and which does not read the consumer cloud.

**Rationale:** Plaud publicly invites "any MCP-compatible AI client" (F9), and the hosted server runs open DCR with no client allowlist (F3, F5). Holo running Claude over the operator's own recordings *is* an MCP-compatible AI client, and identifying itself honestly by name is the cleanest legal position available. The hosted endpoint also covers both Plaud 4.0 (identity) and pre-4.0 (portal) accounts (F4, F8), which the unofficial v4 API does not (F12). Calling `/mcp` rather than the undocumented-to-the-public `/api/v2/read/*` keeps us inside the documented surface. The REST path is the same backend and stays a free Phase-2 simplification if needed.

**Claude's discretion:** the JSON-RPC envelope details (`initialize` before `tools/call`, the `Accept: application/json, text/event-stream` header, SSE `data:` parsing), loopback port choice, timeouts (authorize wait ≤ 180 s), page sizes (≤ 20).

## D-02 — Stop condition (official route "works" vs "blocked")

**Selected:** the verdict is one of three, written by the probe itself into the evidence file.

- **WORKS** requires *all* of the following, each printed by the probe:
  1. DCR returns a `client_id` (print length only).
  2. The token exchange returns an access token whose granted `scope` contains `file-audio` (print the scope string and `expires_in`).
  3. A list call returns ≥ 1 recording; the probe prints the total count and the operator enters the Plaud app's count. If the counts differ, the difference is recorded as a fact, not as a failure.
  4. For one recording, an AUDIO object with `download_available: true` is found.
  5. Download completes; the probe prints bytes and `sha256`.
  6. `ffprobe -v error -show_entries format=format_name,duration,bit_rate:stream=codec_name,sample_rate,channels -of json` decodes the file.
  7. `|ffprobe duration − API duration| ≤ max(2 s, 1%)`.
  8. One refresh-token exchange succeeds (print whether the refresh token rotated: `yes`/`no`, compared by hash, never the value).
- **BLOCKED** is the first deterministic refusal, recorded as HTTP status + OAuth `error` / Plaud `error.code` + `error_description` (≤ 200 chars) + endpoint + UTC timestamp. Examples: DCR 4xx `invalid_client_metadata`; authorize redirect with `error=access_denied|unauthorized_client|invalid_scope` (operator also saves a screenshot of the Plaud page *outside the repo*); token 4xx; `PERMISSION_DENIED` / `UNSUPPORTED` for audio on both chains; every audio object `download_available:false` (record `download_unavailable_reason`).
- **INCONCLUSIVE** means 5xx, 429 (honour `Retry-After`), timeouts or DNS failures. Retry at most 3 attempts spread over ≥ 24 h. Still failing → BLOCKED (reason `unavailable`) → run the D-03 fallback.
- **Fidelity rule.** "Original" means the object the API labels as the recording's original AUDIO content (not a derived rendition). If `ffprobe` shows something other than the device's Ogg/Opus (e.g. MP3), the verdict stays WORKS, with a `transcoded: <codec>/<bitrate>` fact. The fallback is **not** run just to chase bytes: Deepgram accepts both formats, and a sanctioned route beats a riskier one for marginal fidelity. The operator sees this fact in the gate note.
- **Phone session check on the official route too:** after authorizing, the operator reopens the Plaud phone app and confirms it is still signed in (yes/no plus a timestamp). It costs 30 s, and it rules out a surprise on the route we actually ship.

**Rationale:** SC-1 demands a command-backed verdict. Each condition maps to one printed line, and BLOCKED needs a captured error, not a hunch. The fidelity rule stops the gate from stalling on a question (the cloud may not keep raw device Opus at all) that does not change the v1 decision.

**Claude's discretion:** exact evidence wording, retry spacing.

## D-03 — v4 web-API fallback probe (only if D-02 = BLOCKED)

**Selected:** **Token capture from the operator's own web.plaud.ai browser session. No OTP login via API.**
1. The operator signs in at `web.plaud.ai` in their normal browser (Plaud's first-party web app).
2. In DevTools → Network they copy the `authorization` request-header value and the API **host** (this gives the region host, e.g. `api-euc1.plaud.ai`) from any request to a `*.plaud.ai` API host.
3. In **their own Terminal** they run `python3 spikes/ingest/plaud_v4_probe.py`. It reads the host with `input()` and the token with `getpass.getpass()` (no echo, never in argv, shell history or a file), lists via the v4 list endpoint, downloads one audio object, and applies the same `ffprobe` / sha256 / duration checks as D-02.
4. The token lives only in process memory and is never persisted.

**Eviction proof** (three timestamped checks of the Plaud phone app: still signed in, recordings list refreshes, one recording opens):
- T0 before web sign-in;
- T1 right after the probe;
- T2 the next day.

Capture: `adb exec-out screencap -p > ~/Holo-private/phase1/evidence/plaud-app-T1.png` once adb exists, else the operator's own screenshot. Screenshots stay **outside the repo** (they show recording names). The evidence file gets `signed_in=yes|no @ <UTC>` lines.

**Rejected: OTP login via API.**
- On 4.0 accounts the OTP token reads neither list (F12, #373).
- It returns nothing for Google/Apple sign-in accounts (F12).
- It creates an extra login event, the most plausible cause of phone-app eviction.
- It would put an OTP through a script Claude might run.

Token capture creates no session beyond the browser login the operator would do anyway.

**Provenance rule:** endpoint shapes may be learned from MIT sources (plaude-archiver, OpenPlod) and from **issue/README text** (e.g. #373). Do **not** open Riffado source files while writing the probe (AGPL, clean-room). Treat plaud-toolkit as **unlicensed** (F11): read only, never port.

**Claude's discretion:** v4 response field mapping; the script must fail loudly (non-zero exit, explicit message) on `status < 0` or an empty list. That is the #373 failure mode, and SYNC-05 later depends on the same behaviour.

## D-04 — Credential handling during probes

**Selected:**
- **Who types what:** the operator types every Plaud password, OTP and Google/Apple sign-in, and does so only on Plaud/Google/Apple pages in their system browser, or in a `getpass` prompt in their own Terminal. Claude never sees, types or relays them.
- **Who runs the probes:** the operator runs both Plaud probes in their own Terminal.app (not via Claude's Bash tool and not via `!` in the Claude prompt), so tokens, presigned URLs and account e-mail never enter Claude's context. The probe writes a **redacted** evidence file, and Claude reads only that file. This also satisfies anti-fabrication: the evidence file embeds the exact command line, the UTC time, probe file sha256 and the outputs.
- **Token storage in Phase 1:** none. Probe tokens are memory-only and die with the process; a re-run re-authorizes (one browser click). Phase 2 stores tokens in Keychain/Keystore (SET-01). No `.env` files anywhere, ever.
- **Redaction contract, enforced in code:** the probe never prints access tokens, refresh tokens, `code`, `code_verifier`, `client_id` (length only), `download_url` / `presigned_url` (host + `download_expires_at` only), account e-mail (masked `a***@domain`), user id (first 8 hex of its sha256), recording names (ids, durations and sizes only), or serial numbers (last 4).
- **Self-check before writing evidence:** the probe asserts the evidence text contains none of the live secret strings it holds, plus no `X-Amz-`, `Signature=`, `Bearer ` or `eyJ` (JWT) substring. If the assertion fails, it aborts without writing.
- **CI backstop:** CI gitleaks scans the evidence file again.
- **Downloaded audio location:** `~/Holo-private/phase1/ingest/`, outside the repo, so it can never be staged. This is the same private root the golden set should use (aligns with D-07).
- **Loopback listener:** binds `127.0.0.1` only (RFC 8252 §7.3), single use, validates `state`, closes after one request or 180 s.

**Rationale:** The two leak surfaces are git and Claude's transcript. The operator-run plus redacted-file pattern closes both with zero new tooling.

## D-05 — Facts gate 1 must record (`evidence/gate1-ingest.md`, path per D-28)

| Fact | Source / command | Who |
|---|---|---|
| Route verdict (WORKS / BLOCKED / INCONCLUSIVE) + chosen route | probe | probe |
| Auth chain: `identity` (Plaud 4.0) or `portal` | which tool family answered | probe |
| DCR accepted? loopback redirect accepted? | DCR response status | probe |
| **Android-redirect acceptance**: second DCR with redirect `<applicationId>:/oauth/callback` (custom scheme) → status only, no login | one extra `POST /register` | probe |
| Granted scope string, `expires_in`, refresh rotates (y/n) | token responses | probe |
| Account region / gateway | `x-pld-region`-style response data or `get_current_user` region field if present; else "not exposed"; plus hosted `admittedGatewayRegions` from `/health` | probe |
| Sign-in type (email / Google / Apple) | operator states | operator-attested |
| Plaud app version + "4.0 migrated" | phone app About | operator-attested (adb screencap if available) |
| Plaud plan (Starter / Pro / Unlimited) and whether everything above worked on it | operator states | operator-attested |
| Recording count: API vs Plaud app | probe + operator | both |
| Audio object: `content_type`, HTTP `Content-Type`, ffprobe `format_name`, codec, sample rate, channels, bit rate, duration; original vs transcoded | ffprobe JSON | probe |
| **Bytes per hour** from ≥ 2 recordings of different lengths (bytes ÷ ffprobe hours); total download cap 300 MB | probe | probe |
| `download_expires_at` (or presigned validity) and download host (no query) | probe | probe |
| **Highlight markers**: the operator makes a ~2-min test recording, presses the highlight button at two noted offsets and syncs. Does the recording expose `MARK_MEMO` / `HIGHLIGHTS`, and do mark times match within ±5 s? | `read_content` | both |
| Untranscribed recordings: does the fresh test recording list/download before Plaud processes it? (`get_recording_status`) | probe | probe |
| Incremental sync: does `get_changes` return a `checkpoint`? | probe | probe |
| Rate limits: any 429 + `Retry-After`; every `*ratelimit*` response header (names and values). No load testing: ≤ 30 calls per run, ≥ 1 s apart. | probe | probe |
| Phone app still signed in after authorization (D-02) / T0-T2 (D-03) | operator + adb | operator-attested |
| Firmware version, BLE protocol (D-06) | see D-06 | both |
| Probe script sha256 + exact command + UTC timestamps | probe header | probe |

**Rationale:** Each row is something Phase 2 (`PlaudSource`, SYNC-01/04/05, vault sizing), Phase 3 (format to Deepgram) or the Android OAuth design needs. Operator-attested rows are labelled as such, never presented as measured.

## D-06 — Firmware / BLE readout

**Selected:**
- **Firmware version:** read from the Plaud phone app's device/About screen (adb screencap kept outside the repo; the version string goes into evidence). Also record whatever device fields the official API returns (`serial_number`, last 4 only).
- **BLE protocol version:** a **passive advertisement scan only**: `uv run --with bleak==3.1.0 spikes/ingest/ble_adv_scan.py`, 30 s, on the Mac. It reads manufacturer data `0x005D` and prints the model (bytes 1-2) and protocol (bytes 18-19, little-endian), with the serial redacted. **No connection, no handshake, no keys.** The device advertises only when the phone app is not connected, so the operator force-stops the Plaud app for ≤ 60 s and presses the device button.
- **If the device is not seen in 60 s:** record `ble_protocol: not readable without disconnecting the phone app — skipped` (SC-1 says "if readable"). No retries beyond that.
- **Firmware auto-update:** untouched (operator override).

**Rejected: `plaude-archiver --probe-device`.**
- It first needs `gen_key`, which writes the account's RSA private key to local disk (F13).
- It runs an un-notarized third-party binary (or a source build) on the operator's Mac.
- It needs the phone app disconnected.
- All of that is for a route deferred out of v1.

The passive scan gets the same protocol number at zero device or key risk.

## D-29 — THIRD_PARTY.md scope and format

**Selected:** root `THIRD_PARTY.md` with three sections:
1. **Reused / ported code.** One row per item: `Component | Origin URL | Commit or version | SPDX licence | Files in this repo | Kind (vendored / ported / adapted) | Notice kept where`. MIT/BSD items keep their copyright notice in the file header *and* here. Phase 1 likely has zero rows; the section exists with "none yet" so the rule is visible.
2. **Consulted, not copied.** A clean-room attestation listing Riffado (AGPL-3.0), `@plaud-ai/cli` / `@plaud-ai/mcp` (no licence = all rights reserved; protocol facts only), plaud-toolkit (no licence file), and plaude-archiver / OpenPlod (MIT; protocol facts). Each row says what was learned and "no code copied".
3. **Dependencies.** Not hand-maintained: one line pointing to the Licensee reports (`build/reports/licensee/…/artifacts.json` for `:androidApp` and `:desktopApp`), produced by every `./gradlew check` and attached as a CI artifact. Dev-only tooling (Python probe/harness deps such as bleak or jiwer) is listed by hand with licence, marked "dev tooling, not shipped".

**Rationale:** LEGAL-01 is about provenance of *reused code*; that list must be human-curated. A hand-copied dependency list goes stale on the first version bump, while the generated report cannot. The "consulted" section is the record that makes a clean-room claim credible later at public launch.

## D-30 — AGPL check that fails the build

**Selected:** two mechanisms, both wired into `./gradlew check` (and so into CI).

**1. Dependency licences: Licensee `app.cash.licensee` 1.14.1** (Maven Central; Apache-2.0).
- Apply it to the **leaf app modules `:androidApp` and `:desktopApp` only**. Those runtime classpaths contain every shipped transitive dependency, including all of `:shared`'s. This sidesteps open issue #591 (no task on AGP 9 `com.android.kotlin.multiplatform.library` modules).
- **Default deny:** allow `Apache-2.0`, `MIT`, `BSD-2-Clause`, `BSD-3-Clause`, `ISC`, plus explicit per-artifact `allowDependency(...)` with a reason comment for anything else. AGPL, GPL and LGPL are never allowed; unknown licences fail too.
- Ship the generated report as a CI artifact.
- Fallback if 1.14.1 misbehaves on Gradle 9.6 / AGP 9.5.3 at scaffold: jk1 `com.github.jk1.dependency-license-report` 3.1.6 with `checkLicense` + an `allowed-licenses.json`. Same default-deny semantics; decide by whichever passes the canary first.

**2. Source-header scan:** a root Gradle task `licenceHeaderScan` (wired so `check` depends on it).
- It runs `git grep -I -l -i -E "affero|\bagpl\b|GNU General Public License|SPDX-License-Identifier:\s*(A?GPL|LGPL)"` over code paths only (`*.kt *.kts *.java *.py *.sh *.xml *.js *.ts *.rs *.swift`). Markdown is excluded because docs legitimately name AGPL; the root build file that defines the pattern is excluded by explicit pathspec.
- It fails with the matching file list.

**Proof it actually fails (required for SC-5):**
- A property-gated canary: `-PlicenceCanary=true` adds `implementation("com.itextpdf:kernel:9.8.1")` (F15) to `:desktopApp`.
- The CI step runs `./gradlew :desktopApp:licensee -PlicenceCanary=true` and asserts **exit ≠ 0 and output contains `com.itextpdf:kernel`**.
- For the header scan: a temp file with an AGPL SPDX header is created in a scratch worktree path, the scan must fail, and the file is removed.
- Both red runs are recorded in evidence; the canary step stays in CI permanently.
- Wording note: the canary property and comments must not contain the scan's trigger words, or the scan flags itself.

**Rationale:** Licensee is purpose-built default-deny and runs in `check`. Applying it at the leaves is the smallest move around #591. A gate without a demonstrated red is a claim, not a check.

## D-31 — Secrets hygiene

**Selected:**
- **Storage:** macOS Keychain only. The operator runs `security add-generic-password -s holo.deepgram -a phase1 -w` (prompted, F16) and the same for `holo.anthropic`. Scripts read keys with `subprocess.run(["security","find-generic-password","-s",svc,"-a","phase1","-w"])`. Not environment variables (inherited by children, dumped in crash reports) and not argv. No `.env`. `local.properties` holds `sdk.dir` only.
- **Android Anthropic spike key (D-23):** the key never goes into the APK or `build/`. Push it into the debuggable spike app's private storage via stdin:
  ```
  security find-generic-password -s holo.anthropic -a phase1 -w | adb shell "run-as <applicationId> sh -c 'cat > files/anthropic.key'"
  ```
  The spike reads `filesDir/anthropic.key`. At phase close: `adb shell run-as <applicationId> rm files/anthropic.key`, or uninstall.
- **Key scoping:** dedicated **Phase-1 keys**. Deepgram: the least role the console offers (Member), with an expiry if offered. Anthropic: a dedicated workspace with a spend limit. Both are revoked or rotated at phase close, and phase close records that they were.
- **Repo guards:**
  - `.gitignore`: `local.properties`, `*.jks`, `*.keystore`, `.env*`, `*.key`, audio `*.{opus,ogg,mp3,m4a,wav,flac,aac}`, `build/`, `.gradle/`, `.kotlin/`.
  - `.pre-commit-config.yaml`:
    - `gitleaks` rev `v8.30.1`;
    - `detect-secrets` rev `v1.5.0` with `.secrets.baseline`;
    - a `language: fail` hook `no-audio` matching `\.(opus|ogg|mp3|m4a|wav|flac|aac)$`;
    - `check-added-large-files` (`--maxkb=1024`).
  - `pre-commit install` once. Never `--no-verify`, never `core.hooksPath`.
- **Test fixtures:** any fixture with secret-like strings carries `# pragma: allowlist secret` (detect-secrets) and `gitleaks:allow` inline, at write time.
- **Privacy rule (same mechanism):** no audio, transcript text, reference transcripts or screenshots in git. Golden material and raw Deepgram responses live under `~/Holo-private/`; evidence files hold metrics only.

**Rationale:** Keychain is already the product's store (SET-01), so the spike follows the shipped pattern. The `run-as` stdin pipe keeps the key out of the APK, the build tree, argv and the transcript. Scoped, revocable keys cap the blast radius if any of that fails.

## D-22 (overlap) — CI / repo remote

**Selected:** **Create the private repo `MARKXAILABS/holo` in Phase 1** (operator approves at plan sign-off). Run `gh repo create MARKXAILABS/holo --private --source ~/Projects/holo --remote origin`, after a full-history `gitleaks git` scan passes locally. GitHub Actions on **GitHub-hosted `ubuntu-latest` only** (F17: self-hosted runners are repo-scoped to another repo).

`.github/workflows/ci.yml`:
- Triggers: `pull_request` and `push` to `main`. `permissions: contents: read`. `concurrency` cancel-in-progress. All actions pinned by commit SHA. No `pull_request_target`.
- Job `secrets`: gitleaks 8.30.1 release binary with its sha256 verified, `gitleaks git --redact` over full history.
- Job `build`: Temurin 21 + `gradle/actions/setup-gradle`, then `./gradlew check :androidApp:assembleDebug`. `check` includes jvmTest, Licensee and `licenceHeaderScan`; then the inverted canary step (D-30).
- **No secrets in CI and no paid-API calls in CI.** Phase-1 CI needs none, and golden material cannot be in git anyway.
- macOS packaging (`packageDmg`) is a `workflow_dispatch`-only job, run once at phase close. macOS minutes are billed at a multiplier, and desktop jvmTest already runs on ubuntu.
- Work happens on branch `phase-01` → PR → green CI → merge. The ROADMAP WIP rule ("merged and green in CI") cannot be satisfied without this.

**Rejected:**
- *Local-only Phase 1:* no authoritative verdict, and the WIP rule blocks Phase 3.
- *Self-hosted runner on the operator's MacBook:* the CI process would run as the user that owns the Keychain holding Plaud/Deepgram/Anthropic keys.

## D-32 (overlap) — Plan breakdown and wave order

**Wave 0, day 0, no toolchain needed:**
- **P-A repo hygiene + remote + CI skeleton:** `.gitignore`, pre-commit, `.secrets.baseline`, `THIRD_PARTY.md` skeleton, private repo, CI with the `secrets` job. Operator input: approve repo creation.
- **P-B ingest probes written:** official, v4 (dormant) and BLE scan, Python stdlib. Claude may run a `--metadata-only` mode locally that hits only the public `/.well-known/*` and `/health` endpoints.
- **Kick off operator-blocked items immediately**, since they have the longest lead times: golden-recording selection and hand correction (the biggest lead), and Phase-1 Deepgram + Anthropic keys in Keychain.

**Wave 1, parallel:**
- **P-C toolchain → scaffold → Licensee + header scan + canary red proof → consent notice → desktop launch evidence.** No operator input.
- **P-D gate-1 run:** the operator runs the official probe (~10 min: authorize click, test recording with two highlights, app About/plan/count, phone-session check, optional 60 s BLE scan). It runs the v4 probe only if BLOCKED. Needs only python3, so it does not wait on P-C.
- **STT harness build** (other slice) against cached responses.

**Wave 2, needs P-C + phone (USB debugging on, RSA prompt accepted by the operator):** Android consent screenshot on the Fold, Anthropic Android spike (key via D-31 `run-as`), FTS5 instrumented test, share-sheet MP3, macOS Opus/MP3 drag-drop.

**Wave 3:** Deepgram scoring run on corrected references, then the token count, then the gate decision notes. Phase-close checklist: Phase-1 keys revoked or rotated, spike key removed from the phone, CI green on the PR, merge.

Gate 1 is never on the critical path of the scaffold, and vice versa.

---

## Trust contracts (must stay true or the decision reopens)

- **T-01** `mcp.plaud.ai` keeps open DCR + PKCE S256 + `none` client auth (F3, F5). Re-check `/.well-known/oauth-authorization-server` at the start of Phase 2. If DCR closes or CIMD becomes mandatory, D-01 reopens (CIMD would need a hosted metadata document, i.e. a public URL, which is a privacy and ops decision).
- **T-02** Holo registers under its **own** `client_name` (`APP_NAME`) and never reuses or spoofs a Plaud or third-party client id, name, Origin or User-Agent.
- **T-03** Holo requests only read scopes, with `file-audio` explicit; `files-write` / `share-write` are never requested (F6; hosted write tools are off today, F4).
- **T-04** **One grant per device.** Refresh tokens rotate with replay detection (F4), so Mac and Android must each authorize separately, and Plaud tokens are never synced or backed up (matches SET-01). Sharing one refresh token across devices will trip replay detection.
- **T-05** `download_url` / `presigned_url` are bearer capabilities: never logged, persisted or put into evidence; re-fetch on expiry.
- **T-06** No probe or Phase-1 tooling prints a token, code, verifier, presigned URL, e-mail or recording name. The pre-write assertion plus CI gitleaks are the enforcement.
- **T-07** No audio, transcript text, reference transcripts or app screenshots in git; all of it lives under `~/Holo-private/`. Evidence holds metrics only.
- **T-08** No code from Riffado (AGPL), `@plaud-ai/*` (unlicensed) or plaud-toolkit (no licence file) enters the repo. Only MIT/Apache-compatible code, with a THIRD_PARTY.md row.
- **T-09** The Licensee allowlist is default-deny, the canary red step stays in CI, and Licensee runs on both leaf app modules. If either app module stops depending on `:shared` transitively, add Licensee to the new leaf.
- **T-10** CI holds no secrets and calls no paid or private API.
- **T-11** The operator types every credential and runs both Plaud probes in their own Terminal. Claude reads only the redacted evidence file.
- **T-12** The BLE readout stays passive (scan only). Any step that connects to the device, calls `gen_key` or binds/unbinds is out of Phase 1.
- **T-13** The data path through Plaud's US-hosted MCP server is "in transit only" per Plaud (F9). It does not touch MarkX servers, so the privacy constraint holds, but the later privacy notice must mention it.

## Canonical refs

- `https://mcp.plaud.ai/.well-known/oauth-authorization-server`, `…/.well-known/oauth-protected-resource`, `https://mcp.plaud.ai/health` (live, 2026-12-01)
- `https://docs.plaud.ai/plaud-mcp-cli/mcp.md`, `…/cli.md`, `…/changelog.md`; `https://docs.plaud.ai/documentation/get_started/quickstart.md`; `https://docs.plaud.ai/llms.txt`
- npm `@plaud-ai/cli@0.3.16` `dist/index.js` 20401-20480, 20540-20606, 20700-20716, 21368-21545, 22156-22183, 23090-23190
- npm `@plaud-ai/mcp@0.3.15` `dist/server-6DDOX7K3.js` 1164-1185, 3899-3900, 5735-5742, 6125-6140, 6201-6209, 6349-6388, 6482-6516, 6578-6579; `skills/plaud-shared/SKILL.md` 36-72; `skills/plaud-shared/references/tool-details.md` 9-17, 45-59
- `https://www.plaud.ai/pages/user-service-agreement` (Last Updated 2025-11-14)
- `https://github.com/riffado/riffado/issues/373`; Riffado README lines 72-74
- `https://github.com/roopen219/plaude-archiver` README 84-109; `PLAUD_NOTE_PRO_PROTOCOL.md` 72-76
- `https://github.com/cashapp/licensee` (1.14.1; CHANGELOG Unreleased; issue #591); `https://github.com/jk1/Gradle-License-Report` (v3.1.6)
- Maven Central `com.itextpdf:root:9.8.1` POM (AGPL v3)
- RFC 7591 (DCR), RFC 7636 (PKCE), RFC 8252 §7.3 (loopback IP redirect)
- `.planning/ROADMAP.md` 14 (WIP rule), 37-48 (Phase 1 SC); `.planning/REQUIREMENTS.md` 21 (STT-03), 88 (LEGAL-01); `.planning/research/PITFALLS.md` 14-34, 69-76

## Open questions only the operator can answer

1. **Approve creating the private GitHub repo `MARKXAILABS/holo`** and GitHub-hosted Actions minutes for it. What is the account's Actions plan or minute budget? I could not read it: the token lacks the `user` scope.
2. Plaud account **sign-in type** (email / Google / Apple), **plan**, and whether the phone app shows **Plaud 4.0**.
3. OK to spend ~10 minutes for the gate-1 run, including one ~2-minute test recording with two highlight presses?
4. OK to force-stop the Plaud phone app for ≤ 60 s for the passive BLE protocol scan, or skip it (SC-1 allows "if readable")?
5. If the official route delivers **transcoded** (non-Opus) audio, do you accept it as v1's route (my recommendation), or do you want the v4 fallback probed purely for fidelity?
6. Create dedicated, revocable **Phase-1 Deepgram and Anthropic keys** (Anthropic in its own workspace with a spend limit), to be revoked at phase close?
