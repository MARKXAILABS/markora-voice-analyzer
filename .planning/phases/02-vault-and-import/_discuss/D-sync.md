# Phase 2 — Sync protocol / background work specialist resolution

Author: sync-protocol / background-work specialist architect · 2026-12-05 · slice: D-02, D-03, D-04, D-05, D-06, D-07, D-08, D-10, D-11, D-18, D-30.
Read-only on the repo apart from this file. **[verified]** = read or run in this session.

## 0. What I verified at source (load-bearing facts)

Reference sources: `tools/plaud-probe/probe.py` (our working Python client), G1 evidence, and the **@plaud-ai/mcp 0.3.15 npm tarball** already extracted at `<session scratchpad, not committed>` (P1 D-ingest-security F1). That package has **no licence**, so it is a protocol reference only: nothing is copied. The hosted server reports **0.3.14** (G1-ingest.md:23), one patch behind the tarball. Anything learned from the tarball is marked **[ref 0.3.15]** and must be re-observed in the Phase 2 operator smoke run before a plan relies on it for anything beyond defensive handling.

| # | Fact | Source |
|---|---|---|
| S1 | The probe's MCP call: POST `/mcp`, `Accept: application/json, text/event-stream`, `MCP-Protocol-Version` after initialize, echoes `Mcp-Session-Id` if the server sends one, parses either a JSON body or an SSE body and picks the reply by `id`. Tool errors arrive as `result.isError` with `structuredContent.error.code` (e.g. `RATE_LIMITED`). | probe.py:102-124, 440-471 [verified] |
| S2 | The hosted transport is **stateless** (`sessionIdGenerator: void 0`). Responses over 1 MiB get 413. A request carrying a foreign `Origin` header gets 403. | D-ingest-security.md F7 (server-6DDOX7K3.js 5735-5742, 6201-6209, 6482-6516) |
| S3 | `list_recordings` inputs: `cursor`, `limit` (≤100), `start_date`/`end_date` (epoch ms), `space` personal (default) or team. Personal and team lists are separate. "Recordings only": documents saved in the App are **not** listed. "Not a stable historical snapshot." Continuation must keep the same `limit` and date bounds, or the server rejects it. | chunk-236272KX.js:1437-1446, 1074 [ref 0.3.15] |
| S4 | The upstream list is `/file-app/v4/recordings/all`, `sort_by: created`, `sort_order: desc`. Rows: `file_id, node_id, name, version_ms, created_at_ms (= created_at_show_ms), updated_at_ms, duration_ms` plus `file_task_status` when both `file-sources` and `file-notes` are granted. Page envelope: `recordings, sources, next_cursor, coverage{returned, scanned, complete, snapshot_consistent:false, ...}, next`. | chunk-236272KX.js:584-585, 642-660, 1128-1131, 1160-1196 [ref 0.3.15]; envelope field names match G1-ingest.md:53 [verified live] |
| S5 | `get_recording(file_id, include_downloads:true)` returns `contents[]`. Each item carries `content_type`, `content_id`/`object_id`, `task_status`, `processing_state` (0 = processing, 1 = completed, <0 = failed, else unknown), `safe_scan_status`, `updated_at_ms`, **`object_size`**, and the download fields `download_available`, `download_url`, `download_expires_at`, or `download_unavailable_reason` ∈ {`safety_scan`, `no_download_url`, `invalid_download_url`, `expired_download_url`}. A trashed recording answers `NOT_FOUND`. Audio types are `AUDIO` and `AUDIO_TRANSCODED`. | chunk-236272KX.js:85, 227-263, 268-299, 775-790, 862-866 [ref 0.3.15]; probe.py:502-506 (prefers AUDIO over AUDIO_TRANSCODED) [verified] |
| S6 | `get_changes(cursor, limit≤100)` returns node and file **current snapshots** with a `checkpoint`. Its coverage block says `event_history:false, consistent_snapshot:false, authorization_changes:"not_guaranteed"`, and it is UNSUPPORTED on the portal chain and on files-N grants. Plaud's own guidance: "Do not … promise unattended sync." | server-6DDOX7K3.js:2513-2588 [ref 0.3.15]; skills/plaud-shared/SKILL.md "State, paging and recovery"; references/tool-details.md "Status and snapshots" |
| S7 | `get_recording_status` reports Plaud's **own transcription/summary task** state (`processing_state`, `visible_content_state`). "Missing state does not mean failed." It says nothing about audio upload completeness. | chunk-236272KX.js:1283-1310, 1455-1458 [ref 0.3.15] |
| S8 | **Refresh-token rotation:** if the same old refresh token is presented again within `REFRESH_REUSE_WINDOW_MS = 30 000`, the server returns the *same* new tokens (an in-memory reuse window). An older generation outside the window → `refresh_replay`, and the **whole grant is revoked**. Two refreshes racing to commit → `refresh_concurrent`, and the **grant is revoked**. Grants also expire (`expired`). | server-6DDOX7K3.js:3880, 4585-4606, 4754-4760 [ref 0.3.15] |
| S9 | OAuth endpoints rate-limit by returning **429 with `Retry-After`** (default 60 s), not `invalid_grant`. MCP tool rate limits are `RATE_LIMITED` with `retry_after`. | server-6DDOX7K3.js:867-876, 6315-6327 [ref 0.3.15] |
| S10 | Error codes and the actions Plaud documents: `AUTH_REQUIRED`/401 → reconnect; `PERMISSION_DENIED` → stop; `NOT_FOUND`; `INVALID_CURSOR`/`CONTENT_CHANGED` → restart the traversal; `RATE_LIMITED`/`TIMEOUT`/`UPSTREAM_ERROR` → honour the delay and retry; `CONFIGURATION_REQUIRED`/`UNSUPPORTED` → capability missing. | references/tool-details.md "Error actions" |
| S11 | Live facts: protocol `2025-06-18`; 16 tools, all read-only; scopes `file-audio file-notes file-sources files-all`; presigned S3 URL lifetime 3600 s; re-download byte-identical; no rate-limit headers seen; API count 9 vs app count 10 (attested). | G1-ingest.md:41-45, 52-53, 81-85, 89, 96-100 [verified] |
| S12 | Android: a `dataSync` FGS gets **6 h per 24 h** (Android 15+), and `onTimeout()` gives "a few seconds" before `RemoteServiceException`. Android 15+ forbids starting a `dataSync` FGS from `BOOT_COMPLETED`. UIDT jobs (`setUserInitiated`, Android 14+) need `RUN_USER_INITIATED_JOBS` and must be scheduled while the app is visible. Google: "If you're currently using WorkManager for network data transfer use cases that are short duration and interruptible, we recommend that you continue using WorkManager." Long-running workers are for "bulk uploads or downloads (**that cannot be chunked**)". Workers run longer than 10 min only as long-running workers. Periodic minimum is 15 min. | developer.android.com: fgs/service-types, fgs/timeout, background-tasks/uidt, persistent/how-to/long-running, persistent/getting-started/define-work (curl'd 2026-12-05) [verified] |
| S13 | WorkManager latest is **2.12.0** (`<release>` in Google Maven metadata). WorkManager is not yet in `gradle/libs.versions.toml`. | dl.google.com maven-metadata.xml; libs.versions.toml:8-41 [verified] |
| S14 | Desktop/mobile Google Picker: opened as the OAuth URL with `prompt=consent&trigger_onepick=true`, optional `allow_multiple`, `mimetypes`, `file_ids`, `allow_folder_selection`. It is **drive.file only** and cannot be combined with other scopes. The redirect carries `picked_file_ids`. On Android the same Picker runs natively through `AuthorizationRequest` resource parameters (`PICKER_ALLOW_MULTIPLE`, `PICKER_MIMETYPES`, `PICKER_ALLOW_FOLDER_SELECTION`), with `picked_file_ids` in `getTokenResponseParams`. On desktop/mobile the view **cannot be restricted to a folder** (that is web-only). **Nothing says whether picking a folder grants access to its children.** | developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker.md.txt lines 105-176, 188-240; picker/guides/overview (comparison table) [verified] |
| S15 | The manifest declares only `INTERNET`, `allowBackup="false"`, a SEND `audio/*` share target (no SEND_MULTIPLE yet), and no services. | androidApp/src/main/AndroidManifest.xml:1-29 [verified] |

---

## D-02 — Token lifecycle

**Selected:**
1. **Storage.** Everything goes in SecretStore (D-26), keyed per account (`plaud.<accountKey>.*`): `client_id`, `refresh_token`, `access_token`, `access_expires_at`, `grant_generation` (a local counter). Nothing goes in SQLite, files or logs (P1 D-31). The access token is persisted too, so a cold-started worker does not refresh on every run: every rotation is a risk window (S8).
2. **One refresh at a time per account, per install. This is mandatory.** A `TokenManager` holds a `Mutex`. Under the lock it re-reads the stored generation. If another caller already rotated, it uses the new token (check-after-acquire). Android: WorkManager runs in the app's default process, so one process-wide singleton is enough. **Mac: a single-instance lock** (`FileChannel.tryLock` on `<appData>/instance.lock`) refuses a second process. Two refreshes in flight together revoke the grant (S8 `refresh_concurrent`).
3. **Order of a rotation:** POST `/token` → **persist the new refresh and access tokens to SecretStore before anything else uses them** → bump the generation → release the lock. If the transport fails mid-refresh (no response), **retry the same old refresh token** within 25 s (3 tries: 0 s, 5 s, 15 s). Inside the server's 30 s reuse window this returns the same new pair, so a lost response is recovered (S8). After that window the old token is still the only one we hold, so later retries also use it. If the server never rotated, it works. If it did, the grant was already lost and the server's replay revocation changes nothing for us.
4. **When to refresh:** proactively when `access_expires_at - now < 120 s`, or once after an HTTP 401 / `AUTH_REQUIRED` (one refresh, then a single retry of the call). Never in a loop.
5. **Classifying failures:** `invalid_grant` (any reason: replay, concurrent, expired, revoked) → `AuthState.NEEDS_RECONNECT`. HTTP 429 → transient: honour `Retry-After`, **keep the old token** (nothing rotated). 5xx/network → transient, as in step 3.
6. **What the user sees** when the state is `NEEDS_RECONNECT`: a persistent library banner ("Plaud disconnected. New recordings are not arriving. Reconnect.") with the last successful sync time. On Android, one system notification per incident (channel "Sync problems"). Every sync job goes to `BLOCKED(AUTH)`: no retry loop and no silent success. The banner states it in words and an icon, never by colour alone (measured-interface rule).
7. **Disconnect:** best-effort POST `/revoke` with `client_id` (the server advertises `client_secret_post` only (G1-ingest.md:16-17). Whether a public client is accepted is UNVERIFIED, so a failed revoke is ignored). Then delete the SecretStore items. Deleting **tokens** is allowed. Recordings and audio stay (no delete path).

**Rationale:** S8 shows the server revokes the whole grant on a concurrent or replayed refresh, which is exactly the "lost rotation = silent sync death" in the gray area. The 30 s reuse window makes "retry the same token right away" the correct recovery for a lost response. S9 shows 429 on `/token` is not a failure of the grant.

**Claude's discretion:** retry timings inside the 25 s budget; banner copy; whether the access token is cached in memory as well as in SecretStore.

---

## D-03 — Kotlin MCP client

**Selected:** **Our own thin client (~200 lines) in `commonMain` over the shared Ktor `HttpClient` (OkHttp engine)**, not the MCP Kotlin SDK. The probe already shows the whole surface we need (S1).

- **Transport:** POST `https://mcp.plaud.ai/mcp`, `Content-Type: application/json`, `Accept: application/json, text/event-stream`, `Authorization: Bearer`. **No `Origin` header** (S2; OkHttp sends none by default, and a test asserts it). After `initialize`, send `MCP-Protocol-Version: <negotiated>`. If the server ever returns `Mcp-Session-Id`, echo it (stateless today, S2). If the server answers 404 to a request that carried a session id, run `initialize` again once (MCP spec).
- **Reply parsing:** if the content type is `text/event-stream`, collect `data:` lines into events and pick the JSON-RPC message with our `id`. Otherwise read a JSON object or array. This is a port of `parse_mcp_reply` (probe.py:102-124).
- **Session per sync run:** `initialize{protocolVersion:"2025-06-18", capabilities:{}, clientInfo:{name: APP_NAME, version: <app version>}}` → `notifications/initialized` → tool calls. Supported protocol set = {`2025-06-18`}. If the server negotiates anything else → `PlaudError.ProtocolUnsupported(version)`, shown to the user, never ignored.
- **`tools/list` is not on the hot path.** It runs only in the Settings "Test Plaud connection" action and in the operator smoke run. On the hot path, a JSON-RPC `-32601`/`-32602` or a tool-not-found message maps to `PlaudError.CapabilityMissing(tool)`.
- **Tool allow-list:** the client accepts only `list_recordings`, `get_recording`, `get_current_user` (plus `get_changes` and `read_content` for diagnostics and later phases). Any other name throws `IllegalArgumentException` before the network. This is the client half of the no-delete proof (D-14): no write tool can be called even if the server enables writes (S6 shows write tools exist in the codebase; hosted `write_tools_enabled:false`, F4).
- **Tools used in Phase 2:** `get_current_user` (account binding, T-10), `list_recordings` (paging with `limit=100`, constant across pages), `get_recording{include_downloads:true}`. **Not used:** `get_changes` (D-05), `get_recording_status` (S7: it reports Plaud's transcription task, not audio availability; D-08 defers Plaud artifacts).
- **Schema handling:** `Json { ignoreUnknownKeys = true }` with DTOs whose **required** fields are exactly the ones we use (`file_id`, `version_ms`, `created_at_ms`, `name` nullable, `duration_ms` nullable, `next_cursor` nullable, `coverage.complete`). `schema_version` is read and stored per sync. A value other than `"1"` is logged as a warning and parsing continues. A missing required field → `PlaudError.SchemaDrift(tool, field)` → the sync fails visibly. **Never** treat a parse failure as zero recordings.
- **Error mapping:** see the PlaudSource contract (T-01). HTTP 413 on a list page → halve `limit` and **restart the scan** (a continuation must keep the same limit, S3). The 413 is a tripwire for a server change; at ~300 B per row it should never fire.
- **Pacing:** one MCP call in flight per account. A 250 ms minimum gap between calls. `retry_after` / `Retry-After` honoured. Phase 1 saw no rate-limit headers (S11), but Plaud's Terms carry an "immediately, without prior notice" suspension clause (F10), so the client is polite by construction.

**Rationale:** the server is stateless (S2), asks nothing of the client (no sampling, elicitation or roots), and Phase 2 needs three tools. The SDK would bring a second Ktor/serialization version to align and features we would switch off. Owning the client also means we own the 401 → refresh-once logic, the allow-list and the error mapping, which are the parts that matter here.

**Claude's discretion:** the exact pacing gap; whether `initialize` is cached across back-to-back runs within ~5 min; DTO names.

---

## D-04 — Sync triggers

**Selected:**

| Trigger | Android | Mac |
|---|---|---|
| App comes to the foreground | `ProcessLifecycleOwner` ON_START → unique one-time work `plaud-sync`, **expedited**, `OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST`, `ExistingWorkPolicy.KEEP` (coalesces) | On launch and on window focus if the last sync was >5 min ago |
| Periodic | `PeriodicWorkRequest` **30 min**, flex 10 min, `NetworkType.CONNECTED`, unique `plaud-periodic`, `KEEP` | In-process coroutine timer, **15 min**, while the process lives |
| Manual | Pull-to-refresh / "Sync now" → same unique expedited work | "Sync now" menu item ⌘R |
| Wake / network | WorkManager handles the constraint | Wake detection: if a timer tick sees the wall clock jump by >2× the interval, sync now. No JVM network-change API; backoff covers network loss |
| After reconnect | Immediate full sync | Same |

**Mac when the window is closed:** closing the window **hides it and keeps the process running behind a menu-bar `Tray` icon** (Compose Desktop `Tray` + `Window(visible=…)`), so sync and downloads continue. ⌘Q or the tray's "Quit" ends the process. **When the process is not running, nothing runs on the Mac. That is safe:** Plaud cloud keeps the audio and we never delete anything, so the next launch catches up through a full scan (D-05). Android's periodic job keeps the operator's library current in the meantime. **"Open at login" is deferred to Phase 5**, when the Mac becomes a backup engine. Then use a user LaunchAgent plist or `SMAppService` against the packaged `.app` (it needs a stable bundle path).

**Rationale:** SC-1 says recordings "appear with no manual file handling". Opening the app, or a 30-min background tick, satisfies that on both devices. 30 min, not 15: every sync is a full list scan (D-05) and Plaud's suspension clause argues for politeness; the operator rarely needs sub-30-min background latency because foreground sync is immediate.

**Claude's discretion:** exact intervals (expose `periodicMinutes` as one constant); whether the tray icon shows a sync-in-progress state.

---

## D-05 — Incremental strategy

**Selected: no incremental cursor in Phase 2. Every sync is a full `list_recordings` scan, diffed against the local remote index. The scan is the truth.** `get_changes` is **not** built.

The algorithm (one `PLAUD_SYNC` job):
```
acct = getCurrentUser(); require(acct.idHash == bound.idHash) else AccountMismatch   // T-10
seen = {}; cursor = null; limit = 100
loop:
  page = listRecordings(limit, cursor)                 // INVALID_CURSOR -> restart once from null
  db.tx { for r in page.recordings: upsertRemote(r); seen += r.fileId
          for r needing fetch: enqueue(PLAUD_DOWNLOAD, r.fileId) }  // insert-before-advance (T-04)
  cursor = page.next_cursor ?: break
complete = (last page had next_cursor == null && coverage.complete != false)
if complete: reconcile(seen)  // only complete scans may mark MISSING / update counts (T-03)
```
- **"Needs fetch"** = no SAFE AudioBlob for this `(PLAUD, file_id)`, **or** a later `get_recording` shows the AUDIO object changed (`object_id`, `updated_at_ms` or `object_size` differ from what we downloaded). A changed object is downloaded as a **new blob version**. The old one is kept (no delete path).
- **Metadata changes** (rename and the like): when `version_ms` differs from the stored value, the mirror fields are updated (D-10).
- **Missing upstream:** a known `file_id` absent from **two consecutive complete scans** → `remoteState = MISSING_UPSTREAM` (trashed or deleted in Plaud). The local row and audio are untouched. If that recording was **never SAFE**, raise the **"Recording lost before download"** alert: that is the one real data-loss event, and it must be loud.
- **Mass-disappearance guard (T-09):** if one scan would mark more than `max(3, 20 %)` of known recordings missing, apply nothing, raise the D-06 alert, and wait for the next scan. This also catches a silent account switch.
- **Paging over a moving list:** the list is sorted by created desc, and the reference says `snapshot_consistent:false` (S4). A new recording arriving mid-scan shifts rows down, which gives a harmless duplicate (set semantics). A trash event mid-scan can shift one row past us for **this** scan only. Because every sync is a full scan, any recording present across two syncs is seen. That is the self-heal, and it costs no extra code.

**Why not a head-scan stop rule** ("stop at the first page of known recordings"): Plaud Note records offline, and the phone app uploads later. A recording made on Monday but uploaded on Thursday sorts by its **Monday** `created_at`, deep in the list, not at the head. Any "stop early" rule silently misses it. That is the core-value failure.

**Why not `get_changes`:** by its own coverage block it is "not event history; authorization changes and tombstone retention are not guaranteed", and it is unsupported on some chains (S6). It was never called live (G1-ingest.md:45). It could only ever be an accelerator in front of a full reconcile. That means two code paths where one is correct.

**Ceiling (ponytail):** the cost is ⌈N/100⌉ calls per sync. That is 1 call today, 30 calls at 3,000 recordings. **Upgrade path:** when a sync needs more than 20 pages, quick syncs use `get_changes` from a stored checkpoint, a full scan runs every 24 h and on every manual sync, and the full scan stays the only thing that may mark MISSING or update counts. The operator smoke run makes one diagnostic `get_changes` call and records its shape, so the upgrade starts from evidence.

**Recovering from a lost cursor:** there is no cursor to lose. A list `next_cursor` lives only inside one scan. `INVALID_CURSOR` mid-scan → restart from page 1 once, then fail visibly.

**Claude's discretion:** the 2-scan MISSING threshold and the 20 % guard value (one constant each); scan concurrency (none: sequential pages).

---

## D-06 — Count reconciliation and the zero-recordings alert

**Selected:**
- **What is counted:** `plaudCount` = distinct `file_id`s in the **last complete scan** of the personal space. `localCount` = PLAUD-source recordings in the library, broken down by state (safe / downloading / waiting for audio / failed). Settings › Plaud shows both with the scan time, e.g. "Plaud lists 9 · On this device: 9 safe". On a mismatch the panel lists the differing recordings by title and date. **SC-1 "count matches" = `localCount(all states) == plaudCount`, and every one of them reaches SAFE.**
- **The 9 vs 10 gap** must be closed **item by item in the Phase 2 operator smoke run**, not argued. The smoke run prints each API recording's title and date. The operator ticks each against the Plaud app list and names any app-only item. Candidate causes, all observable: Plaud's 3 sample recordings (G1-ingest.md:96-97), items in Plaud's trash, a saved document (not a recording, S3), or a team-space item (`account.fields` includes `workspace_type`, G1-ingest.md:51). Record `workspace_type` in the smoke run. If it says team, list `space=team` too. **An unexplained gap blocks SC-1.** If the gap turns out to be a category the API never returns (e.g. sample recordings), CONTEXT records it as a known, explained exclusion.
- **The zero/collapse alert (SYNC-05):** a complete scan that returns **0 recordings** while (a) the account has ≥1 known PLAUD recording locally, or (b) the previous complete scan had >0 → `SyncOutcome.SuspiciousEmpty`. The same outcome fires on the mass-disappearance guard (D-05). Effect: no MISSING marks are applied, `lastSuccessfulSync` is **not** advanced, and a persistent banner reads: "Plaud returned no recordings. Your recordings on this device are safe. Sync is paused." with Retry and Reconnect. On Android a notification is also posted. It uses text and an icon, never colour alone.
- **First connect with 0 recordings** shows a neutral "This Plaud account has no recordings yet", never a success state.
- **A partial scan** (an error mid-pagination) shows "Sync incomplete: <reason>" and never a count.

**Rationale:** SYNC-05 and SC-1 say a zero result for an account that has recordings is an alarm, not a success. Basing counts on complete scans only keeps a paging error from looking like a deletion.

**Claude's discretion:** layout of the count panel; whether the mismatch list is behind a disclosure.

---

## D-07 — Download pipeline

**Selected:** one durable `PLAUD_DOWNLOAD` job per `(file_id)` (D-30). Steps:
1. `get_recording(file_id, include_downloads=true)` → choose `AUDIO`. Fall back to `AUDIO_TRANSCODED` only if no `AUDIO` object exists, and then mark the blob `isOriginal=false` and keep watching for `AUDIO` (probe.py:502-506).
   - No audio object, or `download_available=false` with `no_download_url` → the recording is **WAITING_FOR_AUDIO** (Plaud has not finished uploading or processing). The job waits until the next sync, with backoff 5 min → 1 h. It is never failed and never marked safe.
   - `safety_scan` → WAITING, the same way.
   - `NOT_FOUND` → the recording was trashed upstream: D-05 MISSING handling.
2. **Pre-flight:** free space ≥ `object_size + 200 MB`, else `BLOCKED(DISK_FULL)` with a visible message. No eviction (Drive backup does not exist until Phase 5).
3. **Stream** the presigned URL with no `Authorization` header and https only (probe.py:474-500) into `vault/tmp/<fileId>.<objectId>.part`, via `prepareGet{}.execute{}`. Hash **SHA-256 and MD5 together** while streaming. MD5 serves the S3-ETag check below and lets Phase 5 compare against Drive's `md5Checksum` without re-reading the file. Timeouts: connect 15 s, socket read 60 s, no total call timeout.
4. **Resume:** on retry, if `.part` holds k > 0 bytes: re-hash those k bytes, then GET with `Range: bytes=k-` and `If-Match: <ETag from the first response>`.
   - 206 → append.
   - 200 → the server ignored the range: truncate and restart.
   - 412 → the object changed: restart from 0.
   - 416 → the part is already complete or wrong: re-verify against the size, else restart.
5. **URL expiry:** if `download_expires_at - now < 60 s`, call `get_recording` again first. An S3 **403** mid-transfer or on resume → fetch a fresh URL right away, and **this does not count as a retry attempt**. URLs live only in memory: never in the DB, the job row or logs (T-06).
6. **Completion check:** total bytes == `Content-Length`/`Content-Range` total == `object_size` when present (S5). Then **fsync**, close, and hand to the VaultStore (D-12/D-13), which renames to the content-addressed path and verifies. The download job records `(object_id, object updated_at_ms, object_size, etag, sha256, md5)` on the AudioBlob source record.
   - **ETag check (calibration knob):** if the ETag is 32 hex digits with no `-N` suffix, compare it with the MD5. The smoke run measures whether Plaud's ETag equals the MD5 (it will not under SSE-KMS). If it held on every smoke download, a mismatch is a **hard failure**. Otherwise the result is only recorded. One boolean constant, set from evidence.
   - **Duration check:** the decoded duration must be within `max(2 s, 1 %)` of `duration_ms` (the probe's tolerance, probe.py:93-95), or the verify step fails. This is the D-13 owner's verify step, and it gets this as its Plaud-specific input.
7. **Retry:** transient errors (IO, timeout, 5xx, 429, `RATE_LIMITED`/`TIMEOUT`/`UPSTREAM_ERROR`) back off exponentially from 30 s to 6 h with ±20 % jitter. After 6 attempts the job becomes **FAILED and visible**, with Retry. Every full sync **re-enqueues any recording that is not SAFE** (T-04), so audio is never abandoned. A `.part` file is never safe and is never shown as safe.
8. **Concurrency** is 2 downloads. **Network:** any connection by default (15.36 MB per audio hour, S11). A "Download on Wi-Fi only" setting, default **off**, maps to `NetworkType.UNMETERED` on Android and is ignored on the Mac.

**Rationale:** Plaud gives no checksum (S11), so integrity comes from size == `object_size`, an optional ETag-MD5 match, a decode-duration match, and our own SHA-256. Resume plus `If-Match` makes every interruption, including WorkManager's 10-minute stop, harmless. That is what allows D-30 to avoid a foreground service.

**Claude's discretion:** chunk size and buffer; jitter; whether `.part` files older than 7 days with no job are cleaned up. Cleaning **temp** files is allowed: `.part` files are not vault audio. Name the cleanup in the D-14 allow-list.

---

## D-08 — Plaud-generated artifacts

**Selected: do not fetch bodies in Phase 2.** Record only the **content inventory** that `get_recording` already returns during download, as `plaudContents` (JSON on the remote-index row: `[{type, content_id, object_id, updated_at_ms}]`). That costs zero extra calls. The phase that wants Plaud's TRANSCRIPT/SUMMARY (Phase 3 as a comparison or fallback transcript, or Phase 4) backfills through `read_content` using these ids.

**Rationale:** fetching bodies now forces the Segment/Summary schema (Phase 3/4) into Phase 2, and nothing in SC-1..5 needs it. The inventory keeps the option open at no cost. The real loss would be the user deleting a recording in Plaud before we fetch its Plaud transcript. That stays a known, accepted gap: the audio itself is safe, and our own STT produces the transcript.

**Claude's discretion:** column name; whether the inventory is refreshed only when `version_ms` changes.

---

## D-10 — Metadata mapping

**Selected:** **remote mirror fields are kept separate from the user-facing fields** (T-12).
- `plaudTitle` ← `name`
- `plaudVersionMs` ← `version_ms` (the change detector)
- `recordedAt` ← `created_at_ms`. That field is `created_at_show_ms`, the date the Plaud app displays (S4), so the operator's item-by-item count check matches. `start_at_ms` and the IANA timezone from `get_recording` are stored when present (`recordedTz`).
- `plaudDurationMs` ← `duration_ms`. The locally decoded duration is authoritative once SAFE.
- `plaudNodeId` ← `node_id` (kept for a later folder mirror).
- **Displayed title** = the local override if the user set one, else `plaudTitle`. A rename in Plaud (a `version_ms` change) updates `plaudTitle`. It shows only if no local override exists. Phase 4's auto-title decides its own precedence.
- **Plaud folders are not mirrored in Phase 2.** Local folders (D-23) are authoritative. Plaud's write tools are disabled (F4), so a mirror could only ever be one-way, and it would fight local organisation and Phase 8 sync. If D-23 chooses mirroring anyway, the mechanism is a `list_folder` traversal (`type=folder`, then children) inside the full scan, mapping `file_id` → folder path. That is the only correct option, because list rows carry no parent (S4).

**Claude's discretion:** column names; whether `recordedTz` is used by the calendar in Phase 2 (default: render in the device timezone).

---

## D-11 — v4 web fallback and probe deletion

**Selected:** **define `PlaudSource` now; do not build or stub the v4 web fallback.** It justifies itself as an interface: the sync engine's unit tests use a fake, and the real `McpPlaudSource` is tested against a Ktor `MockEngine` fake MCP server (D-31). A web fallback is added only if Plaud withdraws MCP access, behind the same interface and with its own discuss pass (licensing, Riffado clean-room). **`tools/plaud-probe/` is deleted in Phase 2** once `McpPlaudSource` passes the operator real-account smoke run on **both** devices (P1 D-27, 01-CONTEXT.md:165). The commit is noted in evidence, and before deletion its DCR/PKCE/redaction tests are ported (redaction patterns → the Kotlin log scrubber, T-06).

```kotlin
// commonMain — domain types only; no JSON-RPC/MCP types leak past this line
interface PlaudSource {
    suspend fun account(): PlaudAccount                                       // get_current_user
    suspend fun listPage(cursor: String?, limit: Int): RemotePage             // list_recordings
    suspend fun audioLocator(fileId: String): AudioLocatorResult              // get_recording{include_downloads}
}
data class PlaudAccount(val idHash: String, val region: String?, val workspaceType: String?)
data class RemoteRecording(val fileId: String, val nodeId: String?, val title: String?, val versionMs: Long,
                           val createdAtMs: Long, val durationMs: Long?, val taskStatus: Int?)
data class RemotePage(val items: List<RemoteRecording>, val nextCursor: String?, val complete: Boolean, val schemaVersion: String?)
sealed interface AudioLocatorResult {
    data class Ready(val objectId: String, val url: String /* memory only */, val expiresAtMs: Long?,
                     val sizeBytes: Long?, val objectUpdatedAtMs: Long?, val isOriginal: Boolean,
                     val inventory: List<PlaudContentRef>) : AudioLocatorResult
    data class NotYet(val reason: String /* no_download_url | safety_scan | no_audio_object */) : AudioLocatorResult
    data object Gone : AudioLocatorResult                                     // NOT_FOUND (trashed)
}
sealed class PlaudError(msg: String) : Exception(msg) {
    class NeedsReconnect(reason: String) : PlaudError(reason)                 // invalid_grant, AUTH_REQUIRED after one refresh
    class PermissionDenied(scope: String?) : PlaudError("permission")         // stop; never fall back
    class Transient(val retryAfterMs: Long?, cause: String) : PlaudError(cause) // 429/5xx/IO/RATE_LIMITED/TIMEOUT/UPSTREAM_ERROR
    class CursorInvalid : PlaudError("cursor")                               // INVALID_CURSOR/CONTENT_CHANGED -> restart scan
    class CapabilityMissing(tool: String) : PlaudError(tool)                  // UNSUPPORTED/CONFIGURATION_REQUIRED/-32601
    class SchemaDrift(tool: String, field: String) : PlaudError("$tool.$field")
    class ProtocolUnsupported(version: String) : PlaudError(version)
    class AccountMismatch : PlaudError("account")
}
```

**Claude's discretion:** names; whether `listPage` becomes a `Flow` (the sync loop above needs per-page transactions, so keep pages explicit).

---

## D-18 — Google Drive inbox under `drive.file`

**Selected: re-scope the "Drive inbox folder" to "Import from Google Drive" through the Google Picker (drive.file only), on both platforms, plus one 30-minute operator spike that decides whether a *watched* inbox folder is possible.**

- **Why a passive watched folder cannot be assumed:** drive.file covers files the app created or that the user opened with the app or shared through the Picker (BRIEF fact; S14). Files the user uploads through Drive web or the Drive app into an app-created folder are created by Drive, not by us. Nothing in Google's docs grants them (S14: folder-child access is not stated). `drive.readonly` is restricted and rejected (STACK §5, LOCKED). Building a watcher on an unverified grant would mean files dropped in the folder are silently never imported: a "silently missed" failure.
- **The flow (both platforms, one design):** an "Import from Drive" action runs the Picker. Mac: system browser to Google OAuth with `scope=drive.file&prompt=consent&trigger_onepick=true&allow_multiple=true&mimetypes=<audio list>` and the D-19 loopback redirect. Android: `AuthorizationClient` with `PICKER_ALLOW_MULTIPLE`/`PICKER_MIMETYPES` and `setOptOutIncludingGrantedScopes(true)` (S14). The result is `picked_file_ids` and a code. For each id: `files.get?fields=id,name,mimeType,size,md5Checksum,createdTime`, then `files.get?alt=media` streamed into the same import pipeline as share and drag-drop. The pipeline verifies **Drive's `md5Checksum`** against our MD5 (a strong integrity check that Plaud lacks) and the size.
- **Mark processed:** a local import-source record `(DRIVE, driveFileId)`, unique, synced as metadata in Phase 8 so the other device knows. **Nothing is written to Drive**: no rename, move, `appProperties` or delete, so Drive never needs a write path. Picking an already-imported file → "Already in your library" (dedupe by source key, then by audio hash, D-09).
- **The spike (gate for the watched-folder upgrade):** the operator runs the Picker with `allow_folder_selection=true`, picks a folder that holds a file they uploaded through Drive web, then calls `files.list?q='<folderId>' in parents`.
  - If the children are listed and downloadable → Phase 2 adds **"Watch this Drive folder"**: the folder is picked once, and each sync lists its children and imports new audio. That is the literal SC-2 wording. It is ~60 lines on top of the Picker flow, which is needed anyway.
  - If not → SC-2's Drive leg is met by Picker import, and **CONTEXT records a ROADMAP SC-2 wording amendment** ("…or by picking files from Google Drive") with the evidence line. Decisive either way, no third option.
- **Not the SC-2 mechanism, but free:** on Android the in-app SAF picker (D-17) already lists Google Drive as a documents provider (content:// only, WR-04), with no OAuth. On the Mac, the Google Drive for desktop mount is just a folder for drag-drop. Both are fallbacks, not the Drive inbox.
- **Phase 5 is unaffected:** the same drive.file grant creates the backup folders. One Drive grant per device (D-19).

**Rationale:** this is the only design that cannot silently skip a file under drive.file. The Picker is Google's documented mechanism for drive.file access on desktop and mobile (S14), and it gives us `md5Checksum` integrity for free.

**Claude's discretion:** the MIME list (`audio/mpeg,audio/mp4,audio/x-m4a,audio/wav,audio/x-wav,audio/ogg,audio/opus` plus `application/octet-stream`, since Drive often types .opus that way; magic-byte sniffing (D-16) decides acceptance anyway); the button placement.

---

## D-30 — Background execution

**Selected: the durable job table is the scheduler of record, and the platform schedulers are only wake-ups. No foreground service in Phase 2.**

- **Job table (T-08):** rows `Job(id UUIDv7, kind ∈ {PLAUD_SYNC, PLAUD_DOWNLOAD, DRIVE_IMPORT, LOCAL_IMPORT_VERIFY…}, subjectKey, state ∈ {QUEUED, RUNNING, WAITING, BLOCKED, FAILED, DONE}, attempt, nextRunAt, leaseOwner(deviceId), leaseUntil, blockReason, lastError)`, with **unique (kind, subjectKey)** so enqueue is idempotent. A `JobRunner` in `commonMain` claims due jobs with a lease (5 min, renewed every 60 s while running). A crash leaves the lease to expire, and the job is picked up again. That is the restart resumption (ARCHITECTURE.md Pattern 1, :188-215). D-15 owns the columns. This is the behaviour contract.
- **Android:**
  - `SyncWorker` (`CoroutineWorker`) runs `PLAUD_SYNC`.
  - `DrainWorker` (unique `jobs-drain`, `KEEP`) runs due jobs until the queue is empty or 8 min have passed, then re-enqueues itself if work remains (stays under the ~10-min window, S12). It reacts to `isStopped`/cancellation by saving download offsets. Resume makes the stop harmless (D-07).
  - Constraints: `NetworkType.CONNECTED` (or `UNMETERED` per the setting) and `requiresStorageNotLow`.
  - **No `dataSync` FGS and no `FOREGROUND_SERVICE_DATA_SYNC` permission.** Downloads are chunkable and interruptible, which is exactly where Google says to stay on WorkManager rather than a long-running worker or UIDT (S12). It also avoids the 6 h per 24 h timeout crash path and the Play Console FGS-type declaration.
  - `getForegroundInfo()` **must** still be implemented on both workers. Expedited work on API < 31 runs as a foreground service (minSdk 26), so add a low-importance "Sync" notification channel. On the operator's API 37 device, expedited work runs as an expedited job with no FGS.
  - WorkManager reschedules after a reboot by itself, so there is no BOOT_COMPLETED receiver (S12, Android 15 restriction).
  - **Samsung battery management:** Settings shows "Last background sync: <time>". If it is more than 6 h old while a periodic job is scheduled, show a hint to set the app's battery use to "Unrestricted". Measured, not assumed (PITFALLS.md:215-227).
- **Mac:** the same `JobRunner` runs in an app-scoped `CoroutineScope(SupervisorJob() + Dispatchers.IO)`, woken by the D-04 timer, "Sync now" and `enqueue()`. The process keeps running behind the Tray when the window closes (D-04). A **single-instance file lock** at startup (D-02: two processes would race the token rotation and the job leases). If the lock is held, focus the other instance (or just exit with a dialog). When the lid closes, the process suspends. On wake, OkHttp read timeouts fire, the job retries, and the download resumes with Range.
- **Dependency:** `androidx.work:work-runtime-ktx:2.12.0` (S13) in the version catalog. Nothing else.
- **Upgrade path (ponytail):** if the operator ever needs "download my whole 500 GB backlog now, screen off", use a **UIDT job** (Android 14+, scheduled from the visible UI, S12), not a `dataSync` FGS. Not in Phase 2.

**Rationale:** 15.36 MB per audio hour means even a 30-hour recording (~460 MB) is a resumable, chunked transfer. WorkManager plus Range resume is correct without an FGS, and Google's own guidance says so for interruptible transfers (S12). The job table gives one model on both platforms and is what Phase 3 (STT `remoteRef` polling) extends.

**Claude's discretion:** drain time budget (≤ 9 min); lease durations; notification copy; the Mac single-instance UX.

---

## Trust contracts (T-NN) other plans must honour

- **T-01 PlaudSource boundary.** Everything above the sync engine sees only the `PlaudSource` domain types and `PlaudError` (D-11). No MCP/JSON-RPC types leave `McpPlaudSource`. Fakes implement the same interface. `McpPlaudSource` is tested through a `MockEngine` MCP fake that serves both JSON and SSE replies.
- **T-02 One refresh in flight, per account, per install.** All Plaud token use goes through `TokenManager`. The Mac runs as a single instance (file lock). New tokens are persisted before use. Within 25 s of a transport failure, retry with the same old token. `invalid_grant` → NEEDS_RECONNECT (visible). 429 never invalidates. A test runs two coroutines that hit 401 at once and proves exactly **one** `/token` request is made.
- **T-03 Only a complete scan is authoritative.** Only a scan that fetched every page without error may set `plaudCount`, mark MISSING_UPSTREAM, advance `lastSuccessfulSync` or clear the zero alert. Partial scans may only add or update rows.
- **T-04 Insert before advance, no orphans.** Each page's rows and their download jobs are committed in one transaction before the next page is requested. Invariant, checked by a DB test and on each sync: every PLAUD recording that is not SAFE has a job in QUEUED/RUNNING/WAITING/BLOCKED/FAILED (FAILED is visible). There is no other state.
- **T-05 Read-only Plaud surface.** `McpClient` has a hard allow-list of read tool names (D-03). `PlaudSource` has no mutating method. D-14's CI check also fails on any occurrence of Plaud write tool names (`trash_nodes`, `update_content`, `trim_recording`, `rename_node`, `move_nodes`, `create_folder`, `restore_nodes`, `create_share_link`, `revoke_share_link`) or the `files-write`/`share-write` scopes outside that check's own fixture.
- **T-06 Bearer capabilities never persist.** Presigned URLs, access and refresh tokens, `client_id` and the auth code live only in memory and SecretStore. They never go to Room, job rows, logs, crash reports or evidence. One log scrubber is shared by every logger, using the probe's `REFUSAL`/`SCRUB` patterns (probe.py:55-56) plus `X-Amz-Signature`. A test logs a fake URL and asserts it is scrubbed.
- **T-07 Download completion.** SAFE needs size == expected (Content-Length / `object_size`) → fsync → VaultStore rename → VaultStore verify (D-13). A `.part` file is never SAFE. Resume always sends `If-Match` with the stored ETag. S3 403 → fetch a fresh URL (not an attempt).
- **T-08 The job table is the scheduler of record.** Enqueue is idempotent on `(kind, subjectKey)`. WorkManager and the Mac timer only wake the `JobRunner`. Leases recover from crashes. Phase 3 STT and Phase 5 backup jobs use the same table.
- **T-09 Zero and mass-disappearance guard.** A complete scan with 0 items (when items are known), or one that would mark more than `max(3, 20 %)` of known recordings missing, applies nothing and raises the SYNC-05 alert. A known-but-never-SAFE recording that goes MISSING raises "Recording lost before download".
- **T-10 Account binding.** The first connect stores `sha256(user id)`. Every sync calls `get_current_user` first, and a mismatch → `AccountMismatch`: sync stops and the user is told. Nothing is merged across accounts.
- **T-11 Drive import is read-only on Drive.** Source key `(DRIVE, driveFileId)` is unique. Drive's `md5Checksum` and the size are verified. No Drive write call exists in Phase 2 (so D-14's scan can also forbid `files.delete`, `files.update` and trash calls on Drive).
- **T-12 Mirror fields separate from user fields.** `plaudTitle`, `plaudVersionMs`, `plaudDurationMs`, `plaudNodeId` and `plaudContents` are written only by sync. User-editable fields (title override, folder, tags) are never written by sync. This keeps Phase 8's per-field LWW clean.
- **T-13 AudioBlob carries MD5 as well as SHA-256** (computed during the same stream, D-07). Phase 5 compares it with Drive's `md5Checksum` without re-reading the audio. (A request to the D-15 schema owner.)

## Canonical refs

- `tools/plaud-probe/probe.py`:102-124 (reply parser), 412-438 (token exchange/refresh), 440-471 (MCP call/tool errors), 474-506 (download/pick_audio), 615-640 (paging, list_all)
- `.planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md`:16-23, 39-55, 81-100
- `.planning/phases/01-proof-gates-and-scaffold/_discuss/D-ingest-security.md` F4-F8, F10
- `.planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md`:43 (D-01), :165 (D-27)
- `.planning/research/ARCHITECTURE.md`:188-215 (Pattern 1), :238-258 (Pattern 5; its Drive `inbox/` is superseded by D-18), :333-341
- `.planning/research/PITFALLS.md`:215-227
- @plaud-ai/mcp 0.3.15 (unlicensed, read-only): `skills/plaud-shared/SKILL.md`, `references/tool-details.md`, `dist/chunk-236272KX.js`, `dist/server-6DDOX7K3.js` at the lines in §0
- developer.android.com: fgs/service-types, fgs/timeout, background-tasks/uidt, persistent/how-to/long-running, persistent/getting-started/define-work
- developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker; api-specific-auth

## Open questions (not answered by any governing doc; each is a FACT line in the Phase 2 operator smoke run)

1. **9 vs 10:** item-by-item match of the API list against the Plaud app list, plus `workspace_type`. Blocks SC-1 until explained.
2. **Upload timing:** for a fresh recording, the time from the device syncing to the phone until `download_available=true`, and what `get_recording` shows in between (`no_download_url`? absent?). This confirms D-07's WAITING path.
3. **S3 ETag == MD5?** across every smoke download. Sets the D-07 hard-fail knob.
4. **`expires_in` of the Plaud access token**, and whether the hosted 0.3.14 has the 30 s refresh reuse window. Observe it only by a single same-token retry immediately after a successful refresh. **Never** test a concurrent refresh live: it revokes the grant (S8).
5. **Drive folder-pick spike** (D-18): are children of a Picker-selected folder listable under drive.file?
6. **`get_changes` shape:** one diagnostic call recording `checkpoint` and `coverage`, input for the >20-page upgrade path only.
7. Does `/revoke` accept a public client (no secret)? Best effort either way.
