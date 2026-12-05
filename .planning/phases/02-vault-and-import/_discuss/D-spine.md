# Phase 2 SPINE resolution (all D-01..D-32, cross-cutting T-NN, plan breakdown)

Author: SPINE architect (generalist). Read-only on the repo except this file. Every file:line below was read in this session.

## 0. Ground facts I lean on (re-read at source)

- MCP: protocol `2025-06-18`; 16 read-only tools; scope `file-audio file-notes file-sources files-all`; refresh rotates (G1-ingest.md:39-45,84). Revocation endpoint auth is `client_secret_post` only (G1:16-17): a public client (`none`) probably cannot revoke. Treat revoke as best effort.
- `list_recordings` page fields: `coverage,next,next_cursor,recordings,schema_version,sources` (G1:53). `coverage` and `sources` are unexplained, and they are the first suspects for the 9-vs-10 gap (G1:52,89,96-97).
- `get_recording` takes `{file_id, include_downloads: true}`. It returns `contents[]` with `content_type` (`AUDIO`, `AUDIO_TRANSCODED`, `TRANSCRIPT`…), `download_available`, `download_url` and `download_expires_at`, plus `metadata.duration_ms` and `metadata.file_type` (probe.py:502-506,566,657-664,646). Tool errors come back as `isError` + `structuredContent.error.code`; `RATE_LIMITED` is one such code (probe.py:463-471). MCP replies can be JSON or SSE, and they carry `Mcp-Session-Id` and `MCP-Protocol-Version` headers (probe.py:440-461).
- A presigned S3 URL is a bearer capability: send no Authorization header (probe.py:474-476). It lives 3600 s. Re-downloads are byte-identical, and Plaud gives no checksum (G1:81-85).
- The Plaud **app** share exports MP3 that is **not byte-identical** between exports (G4-spikes.md:722). So a Plaud-app share and the MCP Ogg download of the same recording never hash-match.
- The MCP server is US-hosted (PITFALLS.md:283). There is one host, `mcp.plaud.ai`, for every region.
- Today the Mac data dir is `~/Library/Application Support/com.markxailabs.markora` (ConsentMarker.kt:13-14). Android imports go to `filesDir/import` (MainActivity.kt:44). The Mac copy goes to `<dataDir>/import` (Main.kt:44).
- `:shared` has only `commonMain`/`androidMain`/`jvmMain` plus tests. No Ktor, no jvmCommon (shared/build.gradle.kts:33-66). Ktor is only on the androidTest classpath (androidApp/build.gradle.kts:35-37). P1 D-15 defers jvmCommon "until a phase needs them" (01-CONTEXT.md:117).
- The scans are wired into root `check` as `Exec` tasks (build.gradle.kts:13-24). CI runs `./gradlew check :androidApp:assembleDebug` plus python self-tests (ci.yml).
- `/usr/bin/afconvert` and `AudioToolbox.framework` exist on this Mac (checked with `ls`).
- **Discrepancy for the orchestrator:** BRIEF.md:3 says "Android 16/API 37", but G4-spikes.md:5 records the Fold as **SM-F976B, Android 17**. Plans should say "Android 17 (API 37)". Nothing below depends on the difference.

---

## A. Plaud sync

### D-01 — Account connect per device
**Selected:** One DCR public client **per install**. Registered on first Connect (`POST /register`, `token_endpoint_auth_method=none`, `grant_types=[authorization_code, refresh_token]`, `client_name=AppConfig.APP_NAME`). `client_id` and the exact `redirect_uri` are stored in `SourceAccount`; they are not secret for a public client. Redirect per platform:
- **Android:** custom scheme `com.markxailabs.markora:/oauth/plaud`, through Custom Tabs (`androidx.browser`). An exported `OAuthRedirectActivity` with that intent-filter receives it. PKCE S256 plus `state` mitigates interception by another app (RFC 8252 §8.1). The server accepts custom schemes (G1:41).
- **Mac:** loopback `http://127.0.0.1:<port>/callback` on a port chosen at registration time and stored with the client. On reconnect, if that port is busy, **register a fresh client** (DCR is cheap) rather than assume Plaud accepts any loopback port.
- **v1 has a single Plaud account per install.** `SourceAccount` is still keyed by an id, so a second account is a UI change, not a schema change.
- **Host:** always `https://mcp.plaud.ai` (US-hosted, PITFALLS.md:283). The account's `region` from `get_current_user` (G1:47,51) is stored for display and diagnostics only.

Validate `state` **before** looking at `error`; this is the WR-07 lesson (01-REVIEW.md:206). Request scope `files-all file-sources file-notes file-audio` explicitly (probe.py:30). Check that the granted scope contains `file-audio`, else refuse (probe.py:519-524).

**Rationale:** Rotation plus replay detection forbids a shared grant (01-CONTEXT.md:47). Per-install clients also make revocation scoped per device.
**Claude's discretion:** whether to use Custom Tabs or a plain `ACTION_VIEW`, the loopback port range, the Connect copy.

### D-02 — Token lifecycle
**Selected:**
- **Storage:** one SecretStore item `plaud.<sourceAccountId>.tokens` holding JSON `{access, accessExpiresAtMs, refresh}`. One item means one atomic replace on both platforms (D-26).
- **Single flight:** `PlaudAuth` holds a `Mutex`. Every caller asks `PlaudAuth.accessToken()`. Only one refresh runs at a time, and waiters reuse its result. There is no second refresher because there is exactly one process (T-14).
- **Write-ahead:** when the refresh response arrives, the new token set is persisted to SecretStore **before** the access token is returned to any caller. If persisting fails, the access token is used for this run only, the account is marked `NEEDS_RECONNECT_SOON`, and the failure is surfaced. The old refresh token is never sent twice (probe.py:427).
- **Refresh triggers:** expiry within 60 s, or a 401 on `/mcp` (one refresh plus one retry, then stop).
- **Failure classes:**
  - `invalid_grant` or `invalid_client` → `SourceAccount.state = NEEDS_RECONNECT`. Every PLAUD_* job goes **BLOCKED**, never retried. A persistent banner reads "Plaud disconnected — Reconnect" in Library and Settings (not a toast), with the last successful sync time.
  - Network or 5xx → transient backoff.
- **Disconnect:** best-effort `POST /revoke` (probably unsupported for public clients, G1:17), then remove the SecretStore item and set the state to `DISCONNECTED`. Recordings and audio are **untouched**, and the copy says so.

**Rationale:** "A lost rotation = silent sync death" (gray-areas D-02). Persisting before use closes the window except for a crash between the HTTP response and the Keychain/Keystore write. That residue lands in NEEDS_RECONNECT, which is visible, never silent.
**Claude's discretion:** the access-token expiry margin, banner wording.

### D-03 — Kotlin MCP client
**Selected:** a hand-written `PlaudMcpClient` in `commonMain` on Ktor (core + content-negotiation + kotlinx-json; OkHttp engine injected from jvmCommon). No MCP SDK dependency.
- **Transport:** streamable-HTTP POST with `Accept: application/json, text/event-stream`. Parse a JSON body or the matching `id` event from an SSE body, ported from `parse_mcp_reply` (probe.py:102). Send `MCP-Protocol-Version` and `Mcp-Session-Id`. On HTTP 404 with a session, re-`initialize` once (spec session expiry).
- **Handshake:** `initialize` (`protocolVersion: "2025-06-18"`, clientInfo `{APP_NAME, versionName}`), then `notifications/initialized`, then `tools/list`. The tool list is checked against the required set; a missing required tool → `PLAUD_API_CHANGED`, a visible state, and sync stops.
- **Tools used (T-06 allowlist enum):** `list_recordings`, `get_recording`, `get_current_user`, `get_changes`, `list_folder`, `get_recording_status`. `list_files` is used **only** in the reconciliation diagnostic (D-06).
- **`schema_version`:** recorded on every page into `SyncState.schemaVersionSeen`. Parsing is lenient (`ignoreUnknownKeys`), but the fields we need (`file_id`, `created_at_ms`, `updated_at_ms`, the `contents[]` audio entry) are required. A missing required field, or a `schema_version` major above the last-seen major, → `PLAUD_API_CHANGED`. The sync does not write partial data.
- **Pacing:** a limiter of ≤ 2 calls/s. `RATE_LIMITED` → transient with backoff.

**Rationale:** The protocol surface is small (the probe does it in ~40 lines: probe.py:440-471). An SDK adds a dependency for no gain, and the reference client is already proven against the live server.
**Claude's discretion:** class layout, SSE parsing details, limiter numbers.

### D-04 — Sync triggers
**Selected:**
- **Both platforms:** app open (process start or foreground after more than 5 min away) and a manual "Sync now" in Library.
- **Android:** a unique `PeriodicWorkRequest` "plaud-sync", every 30 min, `NetworkType.CONNECTED`. The worker enqueues `PLAUD_SYNC`, then drains the job runner (D-30).
- **Mac:** an in-process coroutine ticker every 30 min while the app runs; a wall-clock check catches sleep and wake. **When the app is closed, the Mac does not sync.** That is documented in Settings ("syncs while open"). A login-item or menu-bar agent is Phase 8 (ROADMAP Phase 8 SC-4).

**Rationale:** SC-1 needs "no manual file handling", not instant delivery. ARCHITECTURE.md Background table suggests a 30–60 min period.
**Claude's discretion:** the exact period (15–60 min), the foreground debounce.

### D-05 — Incremental strategy
**Selected:** two-tier.
1. **Full reconcile is the ground truth.** Page `list_recordings` to the end (`limit` 20, follow `next_cursor`), diff by `file_id` against local rows for that account, and upsert new or changed rows (`updated_at_ms` > stored). This runs on Connect, on manual Sync, once per 24 h, and whenever tier 2 is unavailable or fails. It is the only path that updates `SyncState.lastRemoteCount` (D-06).
2. **Incremental uses `get_changes`, only if the tracer plan proves its semantics** against the real account: what cursor it returns, whether it reports new, renamed and moved items, and its cursor lifetime. The cursor is stored in `SyncState.changesCursor`. A lost, rejected or expired cursor → null it and run a full reconcile. **If `get_changes` is not usable, there is no incremental tier at all.** Every sync is a full reconcile, which is affordable at personal scale: about 100 recordings means 5 calls. Re-decide only above about 1,000 recordings.

Never use a "newest-first, stop at first known item" heuristic: the ordering of `list_recordings` is unverified.

**Rationale:** A missed recording is the core-value failure (gray-areas D-05). `get_changes` was never called (G1:45), so its semantics are unknown. A diff over the full list cannot miss anything that the list returns.
**Claude's discretion:** the cadence of the daily full reconcile.

### D-06 — Count reconciliation and the zero alert
**Selected:**
- **What is counted:**
  - `remoteCount` = distinct `file_id`s returned by a complete full reconcile, with no page error and no `next_cursor` left.
  - `localCount` = PLAUD recordings for that account.
  - `safeCount` = those whose state is SAFE.
  - The Library header shows "Plaud N · here M · safe K". Any M≠N or K<M shows the difference as text plus an icon (never hue alone).
- **Zero alert (SYNC-05):** a complete reconcile that returns 0 when `lastRemoteCount > 0` **or** `localCount > 0` → `SyncState.lastResult = ZERO_ALERT`. `lastRemoteCount` is not overwritten, nothing local is changed, a persistent alert banner appears ("Plaud returned no recordings, but N are known. Your recordings are kept. Retry / Reconnect"), and the job ends as an alert, **not success**. On a first-ever connect with 0, the UI reads "Plaud lists no recordings" in a neutral style with a hint to check the Plaud app. It is never shown as a success "All synced".
- **Shrink alert:** remoteCount < lastRemoteCount → keep everything and mark the missing rows `remoteGoneAtMs`. Banner: "K recordings are no longer listed by Plaud — kept here".
- **The 9-vs-10 gap:** solved by **measurement, not a guess.** The tracer plan's real-account run writes a diagnostic block through `tools/evidence.sh`, redacted per C-01:
  - the `coverage` and `sources` values from page 1;
  - per item: `file_type`, a `source` field if present, and an 8-hex hash of `file_id`;
  - the `list_files` count with the same breakdown.

  Then the operator matches the app list item by item, as G1:97 asks. If the cause is "Plaud sample recordings are not exported by the API", SC-1's "count matches" is judged on exportable recordings, and the UI shows that rule in one line. If the cause is `coverage` paging or a filter, fix the client. **SC-1 cannot be signed off until this is explained.**

**Rationale:** G1:52,89,96-97. PITFALLS.md:283 ("treating an empty 200 as no new recordings").
**Claude's discretion:** banner copy, header layout.

### D-07 — Download pipeline
**Selected:** job kind `DOWNLOAD_AUDIO`, one per recording, with dedupeKey `download:<recordingId>`.
1. **Fresh URL:** call `get_recording{file_id, include_downloads:true}` immediately before each attempt. Pick `AUDIO` over `AUDIO_TRANSCODED` (probe.py:502-506). URLs are held **in memory only** and never persisted. `download_available=false` → recording state `WAITING_FOR_PLAUD`, re-checked on the next sync. This is not a failure.
2. **Stream:** GET into `vault/.partial/<recordingId>.part`, with **no Authorization header** (T-15). Resume with `Range: bytes=<partLen>-`:
   - 206 → append;
   - 200 → truncate and restart;
   - 403/400 (URL expired) → back to step 1 with no attempt penalty, at most 3 URL refreshes per attempt;
   - 416 → restart.

   On resume, re-hash the existing partial (cheap: 15.36 MB/h, G1:80). No mid-stream hash state is persisted.
3. **Complete:** the total equals Content-Range or Content-Length total (and the API size field if present), then fsync, then the vault **commit** (T-02):
   - re-read the file from disk and recompute SHA-256, which must equal the in-stream hash;
   - an Ogg structural check: every Ogg page CRC valid (reuse `OggOpusReader.crc`, OggOpusReader.kt:176), an `OpusHead` present, and the decoded duration from the final granule within max(1 s, 0.5 %) of `duration_ms`. G1:63-64 shows an exact match in practice;
   - then an atomic rename to the content-addressed path, and SAFE written in the same DB transaction as the `AudioBlob` row.

   Any mismatch → discard the partial (allowed: `.partial` only, T-08) and retry from zero. Two consecutive verify failures → `NEEDS_ATTENTION("Download failed verification")`.
4. **Retry classes (T-04):**
   - Transient (network, 5xx, 429, `RATE_LIMITED`): backoff 30 s ×2 up to 6 h, for up to 8 attempts, then `NEEDS_ATTENTION`. **Every full reconcile re-queues NEEDS_ATTENTION downloads once a day**, so audio is never abandoned.
   - Auth: BLOCKED on the account.
   - Disk full: BLOCKED(`STORAGE_FULL`) (D-12).
5. **Network policy:** any connected network in Phase 2 (the files are small: 15 MB/h). No Wi-Fi-only toggle.
6. **Concurrency:** 2 parallel downloads.

**Rationale:** BRIEF facts (1 h URL, no checksum, byte-identical re-download). PITFALLS.md:118 ("re-fetch presigned URLs on demand"). Without a server hash, the only honest verification is the length match + on-disk re-read hash + container integrity + duration. That catches truncation and torn writes, which are the real failure modes.
**Claude's discretion:** buffer size, the 2-parallel number, progress-update throttling.

### D-08 — Plaud-generated artifacts
**Selected:** **Do not fetch them in Phase 2.** Record availability only: `Recording.plaudContentTypes`, the sorted comma-separated `content_type`s seen in `get_recording` (G1:55,67). Phase 3 decides whether to import Plaud's TRANSCRIPT as an alternate transcript, and its schema needs the Transcript/Segment tables that Phase 3 creates.
**Rationale:** Ponytail rung 1: there is no consumer before Phase 3. Recording availability now costs one column and lets Phase 3 back-fill without re-listing.
**Claude's discretion:** none.

### D-09 — Recording identity and dedupe
**Selected (T-01):**
- **Natural key:** `(sourceKind, sourceAccountKey, sourceId)`, unique.
  - PLAUD: `sourceAccountKey` = the Plaud user id from `get_current_user`, stable across devices (G1:51 lists `id`); `sourceId` = `file_id`.
  - FILE (share, picker, drag, Drive inbox): `sourceAccountKey` = `""`; `sourceId` = `sha256:<audioHash>`.
- **`Recording.id` is deterministic:** an RFC 9562 UUIDv8 from the first 16 bytes of SHA-256(`"markora/rec/v1|" + sourceKind + "|" + sourceAccountKey + "|" + sourceId`), with version and variant bits set. Two devices that ingest the same Plaud file, or the same imported bytes, before Phase 8 sync produce **the same id**, so Phase 8 needs no id remapping. Every other entity uses UUIDv7.
- **Same bytes imported twice:** no new row. Show "Already in library: <title>".
- **Plaud-app MP3 share of a recording that is also in Plaud cloud:** a different hash (G4:722), so it becomes a separate FILE recording. It is **never auto-merged**. A "possible duplicate" marker appears when a FILE recording's probed duration is within ±1 s of a PLAUD recording's duration (detail view links them). A user-driven merge is v1.x, not Phase 2.
- **A Plaud download whose hash equals an existing FILE recording's AudioBlob:** both rows reference the one blob (one file on disk), with a "same audio as" marker. Nothing is lost and nothing is merged silently.
- `Recording.audioHash` is **not** unique; `AudioBlob.hash` is the primary key.

**Rationale:** ARCHITECTURE.md Data Model ("Unique (sourceKind, sourceId); dedupe also by audioHash"). Deterministic ids are the one choice here that Phase 8 cannot cheaply retrofit, because op-log references would need rewriting.
**Claude's discretion:** the marker UI, the duration tolerance.

### D-10 — Metadata mapping
**Selected:**
- `title` ← Plaud title. `titleSource ∈ {PLAUD, USER, FILE_NAME}`. A Plaud rename overwrites only when `titleSource = PLAUD`.
- `recordedAtMs` ← `created_at_ms` (G1:54).
- `durationMs` ← the API `duration_ms` until SAFE, then the **locally probed** duration, which is the truth.
- `remoteUpdatedAtMs` ← `updated_at_ms`, which drives the upsert.
- Folder ← the Plaud folder (D-23), with `folderSource ∈ {PLAUD, USER}` and the same overwrite rule.
- Deleted in Plaud (absent from a complete reconcile) → `remoteGoneAtMs` is set. The local row is never deleted.
- FILE imports: `title` = sanitized display name without extension (local data; never logged, T-12), `recordedAtMs` = null, sort time = `coalesce(recordedAtMs, importedAtMs)`.

**Rationale:** User edits must never be clobbered by sync, and Phase 8 LWW needs the per-field source. Local probe beats the API value: G1 shows they agree, but local is what plays.
**Claude's discretion:** whether the Mac fills `recordedAtMs` for drag imports from file mtime (default: no).

### D-11 — v4 web fallback, probe deletion
**Selected:**
- **No v4 code and no stub in Phase 2.**
- **No `PlaudSource` interface:** there is one implementation. The seam that SYNC-01's "behind the same interface" needs already exists as the **ingest contract** (T-01 + T-03): any source writes `Recording` rows in `DISCOVERED` and supplies a `DownloadUrlResolver` for the DOWNLOAD job. A v4 source would implement exactly that, and the interface is extracted when it arrives.
- **`tools/plaud-probe/` is deleted in the plan that closes the SC-1 evidence** (02-07 below), after the Kotlin client has produced the reconciliation diagnostic. The CI step "plaud-probe self-test" (ci.yml) goes in the same commit, which is noted in the evidence (P1 D-27, 01-CONTEXT.md:165).

**Rationale:** G1 GO, fallback not needed (G1:98-109). Ponytail: no interface with one implementation.
**Claude's discretion:** none.

---

## B. Vault

### D-12 — Vault layout
**Selected:**
- **Root:**
  - Android: `context.filesDir/vault/` (internal, app-private).
  - Mac: `~/Library/Application Support/com.markxailabs.markora/vault/`, the same base as ConsentMarker.kt:13-14. Never derived from APP_NAME.
- **Audio:** `vault/audio/<hash[0:2]>/<sha256>.<ext>`, where `ext` is the **canonical extension from the sniffed format** (T-09: `ogg|mp3|m4a|wav`), never from an untrusted name.
- **Partials:** `vault/.partial/` on the same filesystem, so the rename is atomic.
- **Original bytes only, never transcoded.** Derived renditions, if any ever exist, live outside `vault/` in a cache dir.
- **Disk full:** pre-flight `usableSpace ≥ expected bytes + 200 MB`. Otherwise, or on ENOSPC, the job goes BLOCKED(`STORAGE_FULL`) with a visible banner. The partial is kept for resume. **No eviction** before Phase 5 (and eviction after Phase 5 is still its own decision).
- **Android uninstall guard:** `android:hasFragileUserData="true"` in the manifest. Android then offers "keep app data" on uninstall, a native mitigation for PITFALLS.md:109 item 3.
- **Phase-1 leftovers:** on first run, files in `filesDir/import/` (Android) and `<dataDir>/import/` (Mac) are **adopted**: each is hashed, imported through the normal FILE path, and the source is left in place. No deletes. The old dirs stay until a later phase.

**Rationale:** Audio is the irreplaceable asset. Content addressing gives idempotent imports and a free integrity check.
**Claude's discretion:** the free-space margin, fan-out depth.

### D-13 — Safe state machine and display
**Selected (T-03):** `Recording.audioState`:

```
DISCOVERED ─(job leased)→ DOWNLOADING ─(bytes complete)→ VERIFYING ─(commit ok)→ SAFE
     ↑                         │  │                           │
     │                         │  └→ WAITING_FOR_PLAUD (download_available=false; re-checked each sync)
     └──(lease expired / crash / transient error; partial kept)┘
any non-SAFE ─(retries exhausted / verify ×2 / storage / auth)→ NEEDS_ATTENTION(reason) ─(retry or daily requeue)→ DISCOVERED
FILE imports: (copy+hash) → VERIFYING → SAFE   (an interrupted import never creates a Recording row; its IMPORT job → NEEDS_ATTENTION "Share again")
SAFE ─(startup self-check: file missing or size wrong)→ DAMAGED → (PLAUD: re-download; hash must equal the recorded AudioBlob.hash) → SAFE
```

- **SAFE invariant:** SAFE ⇔ an `AudioBlob` row with `verifiedAtMs` exists, the file exists at `localPath`, and its size equals `sizeBytes`. **Only `VaultStore.commit()` writes SAFE,** in the same transaction as the AudioBlob row, after the re-read hash matches.
- **Hash compared against:** the in-stream hash (and for PLAUD, the length, Ogg CRCs and duration, per D-07). A re-download after damage must equal the recorded hash; if it differs → `NEEDS_ATTENTION("Plaud audio changed")`, and both copies are kept.
- **Startup self-check:** existence and size for every SAFE row (cheap). A full re-hash is the user action "Verify vault" (and Phase 5 re-reads anyway).
- **Display (measured-interface rule):** every state has an **icon + text label**, and colour is secondary:

  | State | Icon | Label |
  |---|---|---|
  | SAFE | shield-check | "Safe" |
  | DOWNLOADING | progress ring | "Downloading 43%" |
  | VERIFYING | — | "Checking" |
  | DISCOVERED | cloud | "In Plaud only" |
  | WAITING_FOR_PLAUD | hourglass | "Waiting for Plaud" |
  | NEEDS_ATTENTION | warning triangle | reason text plus Retry |
  | DAMAGED | broken-shield | "Damaged — re-downloading" |

  The Library header carries the counts.

**Rationale:** SC-3. PITFALLS.md:114-116 (state machine, "red-free text plus an icon").
**Claude's discretion:** icons, copy, whether VERIFYING is shown (it is short-lived).

### D-14 — Automated no-delete check
**Selected (T-08):** three layers. All three run in CI.
1. **Architectural:**
   - `VaultStore` has no delete or overwrite API.
   - `PlaudMcpClient.call()` takes a `PlaudTool` **enum** (the D-03 allowlist), never a free string, so calling a non-read tool means editing the enum.
   - The Drive client exposes only `files.list`, `files.get` (metadata and `alt=media`) and `files.create` (folder only).
2. **Static scan:** `scripts/no-delete-scan.sh`, a root `Exec` task joined to `check` exactly like `appNameScan` (build.gradle.kts:13-24). It scans `shared androidApp desktopApp` (Kotlin and Java sources, excluding the vendored `org/concentus` and `sonic`) for:
   - **files:** `.delete(`, `deleteIfExists`, `deleteRecursively`, `deleteOnExit`, `Files.delete`, `Files.walkFileTree`+delete, `.truncate(`, `setLength(`;
   - **Android providers:** `contentResolver.delete`, `ContentResolver.delete`, `DocumentsContract.deleteDocument`, `MediaStore`+`delete`, `DocumentFile`+`.delete`;
   - **Room/SQL:** `@Delete`, `DELETE FROM`, `DROP TABLE`, `fallbackToDestructiveMigration`;
   - **HTTP:** `HttpMethod.Delete`, `.delete(` on an HttpClient, `method = "DELETE"`, `trash`, Drive `files/…` with PATCH or DELETE;
   - **MCP:** any string literal matching `"(delete|remove|trash|move|update|write|create|upload)_[a-z_]+"`;
   - **Exit:** 0 clean, 1 hit, 2 error.

   An occurrence is allowed only with an inline `// no-delete: allow <reason>` **and** only in an allowlisted file list kept in the script:
   - the `VaultStore` partial discard (`.partial` only);
   - SecretStore item removal;
   - Job-row cleanup for finished jobs (`DELETE FROM Job` only);
   - the temp file in `Importer`.

   A self-test `scripts/test_no_delete_scan.py` (the `test_*.py` pattern, run in the CI `secrets` job) plants **each** pattern in a temp tree and asserts exit 1. It also asserts that an allow-marker outside the allowlisted files still fails. That is the red proof.
3. **Runtime:** a jvmTest drives the whole Plaud and import pipeline against fakes (D-31). Each scenario covers success, truncation, URL expiry, verify failure, crash-and-resume, ENOSPC, duplicate import and disconnect. After **every** step it asserts that:
   - the set of `(path, size, sha)` under `vault/audio/` only grows (monotonic);
   - the fake MCP server saw only allowlisted tool names;
   - the fake S3 saw only GET.

**Rationale:** SC-3 demands an automated proof. A static scan alone is bypassable (reflection, new APIs), and an architectural rule alone is unenforced. Together, with a red self-test, the property is measured (STATE.md init decision; BRIEF LOCKED "enforced by an automated check from Phase 2").
**Claude's discretion:** the exact regex set, as long as each class above has at least one red case.

### D-15 — Room 3 schema v1
**Selected (T-13):** `MarkoraDatabase` v1, `exportSchema = true`. The schema JSON is committed under `shared/schemas/`; the planner verifies the Room 3 Gradle plugin id and `schemaDirectory` DSL, UNVERIFIED. The DB lives at Android `getDatabasePath("markora.db")` and Mac `<dataDir>/markora.db`, in WAL mode on `BundledSQLiteDriver`.

| Table | Columns (types: TEXT ids, INTEGER epoch ms) | Keys / indexes |
|---|---|---|
| `Recording` | `id` (UUIDv8, D-09), `sourceKind` (PLAUD/FILE), `sourceAccountKey`, `sourceId`, `sourceAccountId?` (→SourceAccount), `title`, `titleSource`, `recordedAtMs?`, `importedAtMs`, `durationMs?`, `folderId?`, `folderSource?`, `audioHash?` (→AudioBlob), `audioState`, `stateReason?`, `remoteUpdatedAtMs?`, `remoteGoneAtMs?`, `plaudContentTypes?`, `importChannel?` (SHARE/PICKER/DRAG/MENU/DRIVE_INBOX/PLAUD), `updatedAtMs` | unique(sourceKind, sourceAccountKey, sourceId); idx(audioState), idx(folderId), idx(recordedAtMs), idx(audioHash) |
| `AudioBlob` | `hash` PK, `sizeBytes`, `format` (ogg/mp3/m4a/wav), `codec?`, `durationMs?`, `localPath` (relative to the vault root), `verifiedAtMs` | — |
| `Folder` | `id` (v7), `name`, `kind` (USER/PLAUD), `sourceAccountId?`, `sourceId?`, `updatedAtMs` | unique(sourceAccountId, sourceId) |
| `SourceAccount` | `id` (v7), `kind` (PLAUD), `remoteUserKey`, `region?`, `clientId`, `redirectUri`, `state` (CONNECTED/NEEDS_RECONNECT/DISCONNECTED), `connectedAtMs`, `updatedAtMs` | unique(kind, remoteUserKey). **No tokens** |
| `SyncState` | `sourceAccountId` PK, `changesCursor?`, `lastSyncAtMs?`, `lastFullReconcileAtMs?`, `lastRemoteCount?`, `lastResult` (OK/ZERO_ALERT/SHRINK/API_CHANGED/ERROR/BLOCKED), `lastError?`, `schemaVersionSeen?` | — |
| `DriveInboxItem` | `driveFileId` PK, `md5?`, `sizeBytes?`, `seenAtMs`, `recordingId?`, `state` (NEW/FETCHING/IMPORTED/REJECTED/NEEDS_ATTENTION), `reason?` | — |
| `Job` | `id` (v7), `kind`, `dedupeKey` UNIQUE, `recordingId?`, `payload?` (small JSON), `state` (QUEUED/RUNNING/DONE/BLOCKED/NEEDS_ATTENTION), `attempt`, `nextRunAtMs`, `leaseOwner?`, `leaseUntilMs?`, `progressBytes?`, `totalBytes?`, `remoteRef?`, `lastError?`, `createdAtMs`, `updatedAtMs` | idx(state, nextRunAtMs) |

- **HLC:** **not in Phase 2.** Every mutable row carries `updatedAtMs`, and the `*Source` fields (D-10) record who set a value. Phase 8 adds `updatedHlc`, seeded from `updatedAtMs`, together with the op log. An HLC without an op log is decoration.
- **Ids:** UUIDv7 for generated ids, UUIDv8 for Recording (D-09). Use Kotlin stdlib `kotlin.uuid.Uuid` if `generateV7()` exists in 2.4.21 (UNVERIFIED). Otherwise write a 15-line generator. Ids are stored as canonical TEXT.
- **Migration policy:** never `fallbackToDestructiveMigration`; the no-delete scan rejects it. Every version bump ships an AutoMigration or a manual Migration **plus** a JVM migration test from the previous exported schema. The migration test helper's availability in Room 3 KMP on JVM is UNVERIFIED; the planner checks it, and if it is absent, a test opens a DB built from the previous schema SQL.
- **SpikeDatabase:** stays untouched as the FTS regression fixture (P1 D-27) until the real FTS table arrives in Phase 3 or 6.

**Rationale:** It carries everything D-05/06/07/09/10/13/18/23/30 need, and nothing for later phases that a nullable-column AutoMigration cannot add.
**Claude's discretion:** DAO shapes, column naming style, whether `payload` is JSON or typed columns.

---

## C. Import

### D-16 — Format acceptance
**Selected (T-09):** a **magic-byte sniff** of the first 64 bytes decides. Extension and MIME are ignored, except that MIME is logged (C-03).

| Format | Signature | Notes |
|---|---|---|
| `ogg` | `OggS` | First packet `OpusHead` → Opus. `\x01vorbis` → Vorbis: accepted and stored; Android plays it; **the Mac shows "Playback not supported on Mac" (documented limit)**, because no permissive pure-Java Vorbis decoder was found and JOrbis is LGPL. `.opus` files are Ogg, so canonical ext `ogg`. |
| `mp3` | `ID3`, or a frame sync `FF Ex/Fx` with a valid layer-3 header | — |
| `m4a` | `ftyp` at offset 4 with brand M4A, mp42, isom, M4B or 3gp* | — |
| `wav` | `RIFF....WAVE` | — |

- **Anything else → rejected before copying:** "Not an audio file this app accepts (m4a, mp3, wav, ogg, opus)". Nothing is written.
- **Duration probe after the copy:**
  - Android: `MediaMetadataRetriever`.
  - Mac: for Ogg, the final granule via `OggOpusReader`; for others, the ExtAudioFile frame count (D-21).
- **A failed probe does NOT block SAFE.** The bytes are preserved and verified. The recording gets the marker "Can't read duration — may not play". Safety and playability are separate states.

**Rationale:** Untrusted names (safeExt exists for that reason: ImportCopier.kt:13-19). Never refuse audio we could keep.
**Claude's discretion:** extra brands, the probe API choice on Android (MMR vs Media3 `MetadataRetriever`).

### D-17 — Import entry points
**Selected:**
- **Android:**
  - `ACTION_SEND` **and** `ACTION_SEND_MULTIPLE`, with filters `audio/*` and `application/ogg`. `content://` only, with the WR-04 gate (ImportCopier.kt:26).
  - In-app **"Import files"** via `ActivityResultContracts.OpenMultipleDocuments` (`audio/*`, `application/ogg`). It is content:// by construction, and Drive files are reachable through the system Drive provider.
- **Mac:**
  - the existing drag-drop (Main.kt:37-49);
  - a **File > Import… (Cmd+O)** menu with a multi-select `FileDialog`.
- **Shared copy (T-02):** all entry points call one shared `Importer.import(ImportSource)` in jvmCommon. `ImportSource` = `{displayName?, channel, open(): InputStream}`. The flow is: sniff, then streaming copy+hash into `vault/.partial`, then `VaultStore.commit`, then the Recording row. This replaces `copyAndHash` and `importFile` (the ponytail twin note at DropImport.kt:13-14).
- **Execution:** imports run **immediately in an application-scoped coroutine** (`AppGraph.importScope`), never in a ViewModel and never deferred to WorkManager, because share URI grants do not survive process death. Each import writes a `Job(kind=IMPORT, state=RUNNING)` row first. After a crash, the expired lease turns it into `NEEDS_ATTENTION("Import interrupted — share the file again")`, which is visible in Needs attention.
- **Large files:** streaming, never read whole (already true: ImportCopier.kt:61).
- **Consent:** imports wait for consent, as today (MainActivity.kt:65-66; Main.kt:35).

**Rationale:** SC-2. The SAF picker is 10 lines and covers "file already on the phone" and Drive-via-provider.
**Claude's discretion:** menu placement, progress UI.

### D-18 — Google Drive inbox under drive.file
**Selected:** **spike first, then build the winning shape.** Never request `drive` or `drive.readonly` (LOCKED).
- **Spike (plan 02-06, about half a day, operator at the keyboard),** with a `drive.file` token from the D-19 Mac flow. Each outcome is recorded with the command that produced it:
  - **(a)** The app creates `<APP_NAME>/Inbox` through the API. The operator uploads a file into it through drive.google.com. Does `files.list(q="'<inboxId>' in parents")` return it?
  - **(b)** The operator **picks an existing folder** in the Google Picker (system browser, `trigger_onepick=true`). Are its current children listable, and are **future** children listable?
  - **(c)** Pick individual files in the Picker → readable (expected yes per the docs).
- **Build, in this order of preference:**
  1. If (a) works: a watched app-created Inbox folder, polled on every sync trigger (D-04).
  2. Else if (b) works for future children: a one-time "Choose your Drive inbox folder" through the Picker, then watched the same way.
  3. Else: **"Import from Drive…"**, a Picker multi-file pick (Mac through the system-browser Picker; Android through the SAF Drive provider, D-17). That is a change to SC-2's "inbox folder" wording, so it goes to the **operator for a decision** before 02-10 is planned (open question O-1).
- **Processing for every shape:**
  - `DRIVE_INBOX_SCAN` lists candidates.
  - Each new `driveFileId` (or a changed md5) becomes a `DriveInboxItem` plus a `DRIVE_FETCH` job, which streams `alt=media` into the shared `Importer` (same sniff, verify and dedupe, `importChannel=DRIVE_INBOX`).
  - **"Processed" is tracked locally only** (`DriveInboxItem.state`). The app **never** deletes, moves, renames, trashes or writes properties on the user's Drive file (T-11).
  - Two devices may both import an inbox file before Phase 8. The deterministic FILE id (D-09) makes them converge.

**Rationale:** Per the docs, drive.file covers "files you open with an app or that the user shares with an app while using the Google Picker API" (BRIEF fact). Folder inheritance is UNVERIFIED. My prior matches the brief: (a) will **not** work. The spike, not a guess, decides whether SC-2's wording holds.
**Claude's discretion:** polling cadence, Inbox folder naming under APP_NAME.

### D-19 — Drive OAuth in Phase 2
**Selected:**
- **One Google Cloud project** holds both clients, so both apps see app-created files (ARCHITECTURE.md:356). Its OAuth consent screen is External, **published "In production"** with only `drive.file` (non-sensitive), which avoids the 7-day refresh expiry (STACK §5; PITFALLS.md:242-243). The operator does this in the console; it is an operator checkpoint at the start of 02-06.
- **Android:** Play services `AuthorizationClient.authorize()` with `DriveScopes.DRIVE_FILE`, triggered from Settings > "Connect Drive". Background workers call `authorize()` again silently. When it returns `hasResolution()`, `DriveAccount.state = NEEDS_RECONNECT` and a banner appears. No refresh token is held by the app.
- **Mac:** a "Desktop app" OAuth client with system browser + loopback + PKCE through Ktor. The refresh token goes in SecretStore `google.drive.tokens`. `invalid_grant` → NEEDS_RECONNECT, a banner, and Drive jobs BLOCKED.
- **Config:** the desktop client id and secret, which Google treats as non-confidential for installed apps, are **build config**, not source. Like APP_NAME, they are read from an uncommitted `~/.gradle/gradle.properties` entry (`MARKORA_GOOGLE_DESKTOP_CLIENT_ID/SECRET`), documented in the README and in bootstrap. They are generated into `AppConfig`, and a build without them shows "Drive not configured". They never go in git; gitleaks and detect-secrets would catch `GOCSPX-`.
- **Phase 5 reuses all of this unchanged** (ROADMAP Phase 5 "reuses the Phase 2 Drive sign-in").

**Rationale:** STACK §5; CLAUDE.md Drive section.
**Claude's discretion:** the property names, the "not configured" UX.

---

## D. Playback

### D-20 — Android playback
**Selected:** Media3 ExoPlayer 1.11.1 for every format (Ogg/Opus, Ogg/Vorbis, MP3, M4A, WAV are all supported by its extractors and platform decoders). It is housed **in a `MediaSessionService` from day one** (manifest `foregroundServiceType="mediaPlayback"` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`). The UI talks to it through a `MediaController` behind the shared `Player` interface (T-10). That gives lock-screen and notification controls and playback that survives backgrounding, for free.
**Rationale:** Retrofitting service ownership later changes how every screen binds to the player. Building the canonical Media3 shape now is the permanent choice, and it costs about 80 lines.
**Claude's discretion:** notification layout.

### D-21 — Mac playback of non-Opus formats
**Selected:** **JNA → AudioToolbox `ExtAudioFile`**, which is a **C API**, not Objective-C. `ExtAudioFileOpenURL`, then `kExtAudioFileProperty_ClientDataFormat` = 16-bit interleaved PCM, then `ExtAudioFileRead` and `ExtAudioFileSeek` (frame-accurate) and `kExtAudioFileProperty_FileLengthFrames` for duration. Core Audio decodes MP3, AAC/ALAC m4a and WAV natively. The PCM feeds the **same** `Sonic → SourceDataLine` pipeline as `OpusPlayer` (OpusPlayer.kt:128-200), so speed control and Phase 3's skip-silence work identically for every format.
- The engine is chosen by the T-09 format: `ogg`+Opus → Concentus; `mp3|m4a|wav` → ExtAudioFile.
- JNA is already planned for the Keychain (D-26), so this adds no new dependency.
- **Gate (first task of 02-05):** a JNA spike decodes a synthetic mp3, m4a and wav (ffmpeg-generated, as in G4:546), with seek error ≤ 60 ms and throughput ≥ 2× real time. These are the same bars as D-25 (G4:733).
- **Fallback if the spike fails:** `/usr/bin/afconvert` (present, checked) transcodes to a 16-bit WAV **rendition** in `~/Library/Caches/com.markxailabs.markora/renditions/<sha>.wav` (outside the vault; a regenerable cache), read by `javax.sound`.
- Licence: JNA is dual Apache-2.0 / LGPL-2.1. The planner confirms that Licensee accepts it under `allow("Apache-2.0")`. Otherwise add one reasoned allowance (the D-30 mechanism, desktopApp/build.gradle.kts:63-69).

**Rationale:** The rejected options:
- JLayer and mp3spi are LGPL and fail the default-deny licence gate.
- No permissive pure-Java AAC decoder was found.
- AVFoundation through the Obj-C runtime is brittle and gives no PCM, which kills skip-silence.
- Bundled ffmpeg is a copyleft and size risk.

ExtAudioFile is the native-platform rung (ponytail rung 4).
**Claude's discretion:** JNA mapping structure, buffer sizes.

### D-22 — Player scope in Phase 2
**Selected:** a shared Compose `PlayerBar` on the recording detail: play/pause, a draggable seek bar with elapsed and total, ±15 s skips, and speed `0.75/1/1.25/1.5/2×`. Both engines already support speed (G4:733; Media3 `setPlaybackSpeed`).
**Not in Phase 2:** transcript sync, skip-silence, waveform, resume position, background playback on Mac.
**Rationale:** SC-2 says "plays back". The speed control is in the engines anyway; UI-01 sync is Phase 3.
**Claude's discretion:** layout, skip interval.

---

## E. Library UI

### D-23 — Folder model
**Selected:**
- **Folders are local and flat**: `Folder{kind USER|PLAUD}`. A recording sits in **at most one** folder (`folderId?`); null means "Unfiled".
- **Plaud folders are mirrored** (via `list_folder`) as `kind=PLAUD` folders that track Plaud renames. A Plaud recording lands in its mirrored folder on first sight. A local move sets `folderSource=USER`, and sync never overrides it again (D-10).
- **Smart views are filters, not folders**: All, From Plaud, Imported, Needs attention. There is no "Imports" folder.
- **No nesting in Phase 2.** If `list_folder` reveals a Plaud tree in the tracer run, the mirror uses a flat "Parent / Child" name, and nesting is re-decided then (the column is one AutoMigration away).

**Rationale:** UI-02. Plaud is read-only, so a two-way folder sync is impossible. The `*Source` rule prevents fights.
**Claude's discretion:** folder create/rename UI. **No folder delete in Phase 2:** removing a folder only un-files its recordings, and that path does not need SQL DELETE on Recording.

### D-24 — Timeline/calendar, sort, filter
**Selected:**
- **Views:**
  - **List** (default): a timeline grouped by day headers ("Today", "Wed 3 Dec").
  - **Calendar**: a month grid with a per-day count (number + dot, readable without colour). Tapping a day filters the list to that day.
- **Sort:** Date recorded (default, newest first; key `coalesce(recordedAtMs, importedAtMs)`), Date added, Duration, Title.
- **Filter:**
  - Source: Plaud or Imported.
  - State: Safe, In progress, Needs attention.
  - Folder.
  - Date range (from the calendar).
- **Defaults:** all, date desc. Filters live in `rememberSaveable`. They are not persisted.
- **Implementation:** one Room `Flow<List<RecordingRow>>`, sorted and filtered in Kotlin. Ponytail ceiling: about 50k rows. The upgrade is SQL ORDER/WHERE through `@RawQuery`.

**Rationale:** SC-4. Personal scale.
**Claude's discretion:** chip versus menu UI.

### D-25 — Navigation shell and adaptive layout
**Selected:**
- **Material 3 adaptive** (JetBrains `material3-adaptive` + `adaptive-layout` + `adaptive-navigation`, versions aligned with CMP 1.13, UNVERIFIED): `NavigationSuiteScaffold`, with a bottom bar on compact width (Fold cover) and a rail on medium or expanded (Fold inner, Mac window).
- **Top-level destinations:** Library, Settings. Import is an action, not a destination.
- **Library uses `ListDetailPaneScaffold`:** single pane on compact, list + detail side by side on expanded. The detail is title, state, metadata and the PlayerBar.
- **No navigation library and no ViewModel library in Phase 2.** The top-level destination is a `rememberSaveable` enum. The detail is driven by the scaffold navigator, which handles back. State comes from app-scoped `AppGraph` flows.
- **Android:** `android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density|keyboardHidden"` on `MainActivity`. A fold or unfold does not recreate the activity, which removes the WR-05 class of bugs (01-REVIEW.md:185-195). Compose re-lays out from window size classes.

**Rationale:** One codebase, two form factors. Ponytail: with two destinations, a nav library is weight with no benefit.
**Claude's discretion:** whether a JetBrains lifecycle ViewModel is added if a screen gains expensive transient state.

---

## F. Settings

### D-26 — SecretStore
**Selected (T-05):** `interface SecretStore { fun get(key): String?; fun put(key, value); fun remove(key) }` in commonMain. Implementations:
- **Android (`:shared` androidMain):**
  - An AES-256-GCM key in **AndroidKeyStore**, alias `markora.secrets.v1`, non-exportable, StrongBox when available, **no user-auth requirement** (background sync needs it).
  - Each secret is encrypted with a random IV into `noBackupFilesDir/secrets/<sha256(key)>.bin`, written atomically (temp + fsync + rename).
  - A decrypt failure (for example, a Keystore key that did not survive a restore) → treated as **absent**, and the user re-enters the key.
  - No Tink and no EncryptedSharedPreferences (deprecated, and an extra dependency for 50 lines of `javax.crypto`).
- **Mac (`:shared` jvmMain or `:desktopApp`):**
  - **JNA → Security.framework** `SecItemAdd`, `SecItemUpdate`, `SecItemCopyMatching`, `SecItemDelete`. `kSecClassGenericPassword`, **service `com.markxailabs.markora`** (the D-18 frozen-id prefix, 01-CONTEXT.md:130), account = key, `kSecAttrSynchronizable=false`.
  - The app does **not** read the Phase-1 dev items `markora-deepgram` and `markora-anthropic`. They stay for `tools/stt-eval`. Reading them from the JVM would trigger a cross-app ACL prompt. The `security` CLI was rejected: it needs the secret in argv for writes (the WR-02 lesson), and items it creates trust `/usr/bin/security`, so any user process could read them silently.
- **Key namespace:** `provider.deepgram`, `provider.anthropic`, `plaud.<sourceAccountId>.tokens`, `google.drive.tokens` (Mac only).
- **Backups:**
  - Android keeps `allowBackup="false"` and adds `android:dataExtractionRules` excluding **all** domains from both `cloud-backup` and `device-transfer`. That decides IN-09 (01-REVIEW.md:316-320): moving to a new phone goes through Phase 5 restore, not D2D. `android:fullBackupContent` is also set to exclude all, for API ≤ 30.
  - Mac Keychain items are never iCloud-synced. Time Machine's copy of the login keychain is encrypted by the user's keychain password, which is accepted and stated in the SC-5 evidence.
- **Logging:** secrets travel as a `value class Secret(val v: String)` whose `toString()` returns `"Secret(****<last4>)"`.

**Rationale:** SC-5. P1 D-31. ARCHITECTURE Anti-Pattern 5.
**Claude's discretion:** file naming, the JNA struct layout.

### D-27 — Providers and one-tap test in Phase 2
**Selected:** a data-driven provider list: `ProviderSpec{id, label, keyHint, test: suspend (Secret) -> TestResult}`. Phase 2 ships **Deepgram** and **Anthropic**, the only v1 providers with a consumer before Phase 6. Voyage is added in Phase 6 as one more entry. Zero-cost tests:
- **Deepgram:** `GET https://api.deepgram.com/v1/projects` with `Authorization: Token <key>`. 200 → OK. 401 → invalid. 403 → "Key valid but cannot list projects": shown as OK-with-note, because a usage-scoped key can still transcribe. The scope behaviour is UNVERIFIED, and the planner checks it on the operator's key.
- **Anthropic:** `GET https://api.anthropic.com/v1/models` with `x-api-key` + `anthropic-version: 2023-06-01`. 200 → OK. 401 → invalid. 403 → permission. Free.
- **Both:** the test runs against the typed value (before Save) or the stored value. It is never logged, and the request goes through the shared Ktor client with a 15 s timeout.

**Rationale:** SC-5 "test it with one tap", with no spend.
**Claude's discretion:** endpoint choice if the planner finds a cheaper or more precise free endpoint.

### D-28 — Accounts and keys UX
**Selected:**
- **Settings > API keys:** one row per provider with a masked state ("Saved ••••abcd · tested 2 min ago ✓ Works" or "Not set"), plus Edit, Test and Remove.
  - Remove needs confirmation and calls `SecretStore.remove`. Later-phase jobs that need the key go `BLOCKED("Add a Deepgram key")`.
  - A failed test shows category + HTTP status + the provider's error message (scrubbed of anything key-shaped, reusing the C-01 refusal patterns) and **never** the key.
- **Settings > Accounts:**
  - **Plaud:** state (Connected · region · last sync · counts / Needs reconnect / Not connected), plus Connect, Reconnect and Disconnect.
  - **Google Drive:** the same.
  - Disconnect copy: "Recordings and audio stay on this device".
- The tokens live in SecretStore per D-02 and D-19.

**Rationale:** SC-5, SYNC-05 visibility.
**Claude's discretion:** layout.

---

## G. Architecture

### D-29 — Module and source-set split, DI
**Selected:**
- **Modules stay** `:shared`, `:androidApp`, `:desktopApp` (P1 D-15). **Add an intermediate `jvmCommon` source set** in `:shared` (commonMain → jvmCommonMain → {androidMain, jvmMain}). Phase 2 is "the phase that needs it": the vault file IO, fsync, `MessageDigest`, `InputStream` import and OkHttp engine are JVM APIs shared by both targets. The planner verifies the DSL for the android-KMP-library target (`applyDefaultHierarchyTemplate { common { group("jvmCommon") { withAndroidTarget()/withAndroid(); withJvm() } } }`, UNVERIFIED).
- **Placement:**

  | Source set | What lives there |
  |---|---|
  | commonMain | domain types, Room entities/DAOs/DB, job runner, sync engine, `PlaudMcpClient` + `PlaudAuth` (Ktor core), state machine, all Compose UI, interfaces `SecretStore`, `Player`, `AudioProbe`, `Clock` |
  | jvmCommon | `VaultStore`, `Importer`, sniff, OkHttp engine factory, the Ogg CRC/duration check (`OggOpusReader` moves here from `:desktopApp`, so Android verification uses it too) |
  | androidMain | Keystore SecretStore, MMR probe |
  | jvmMain (desktop) | Keychain SecretStore (JNA) |
  | `:androidApp` | Activity, OAuth redirect activity, WorkManager workers, MediaSessionService + Media3 `Player` implementation, manifest |
  | `:desktopApp` | window/menu, loopback OAuth listener, the Concentus/Sonic/ExtAudioFile `Player` implementation (Concentus stays put), ticker |

- **DI:** manual. One `AppGraph(platform: Platform)` class with lazy vals, constructed in `Application.onCreate` (Android, new `MarkoraApp` class) and in `main()` (Mac). No Koin.
- **Libraries to add:**
  - commonMain: Ktor core / content-negotiation / serialization-json; kotlinx-serialization (plugin on `:shared`).
  - jvmCommon: ktor-client-okhttp.
  - Android: Media3 exoplayer + session, WorkManager, androidx.browser, play-services-auth.
  - Mac: JNA.
  - Tests: ktor-client-mock, Room testing if available.
  - CMP material3-adaptive.
- **OkHttp version:** the androidTest classpath pins anthropic-java with OkHttp 5 resolution (androidApp/build.gradle.kts:33-36). With Ktor on the main classpath, OkHttp 5 is everywhere. Anthropic stays test-only.

**Rationale:** STACK.md:120 anticipated jvmCommon. Ponytail: one DI class, no framework.
**Claude's discretion:** package layout.

### D-30 — Background execution
**Selected (T-04):**
- **The durable `Job` table (D-15) is the single source of truth.** One shared `JobRunner` (commonMain):
  - **Claim:** it claims runnable jobs (`QUEUED && nextRunAtMs ≤ now`, or `RUNNING && leaseUntilMs < now`) in a transaction, setting `leaseOwner = processRunId` (UUIDv7 per process start) and `leaseUntil = now + 5 min`, renewed every 60 s while working.
  - **Dedupe:** `dedupeKey` UNIQUE makes enqueue idempotent.
  - **Phase 2 kinds:** `PLAUD_SYNC` (per account), `DOWNLOAD_AUDIO` (per recording), `IMPORT` (crash-visibility row only; D-17), `DRIVE_INBOX_SCAN`, `DRIVE_FETCH`.
  - **Error classes:**
    - `Transient` → backoff (D-07 numbers).
    - `Blocked(reason)` → BLOCKED, released by an account or storage event (reconnect, a key added, free space).
    - `Attention(reason)` → NEEDS_ATTENTION with a visible retry.
    - Done → DONE. Rows are cleaned after 7 days (an allowed `DELETE FROM Job`, T-08).
- **Android:**
  - The unique periodic work "plaud-sync" (D-04).
  - A unique one-time work "job-runner" (`ExistingWorkPolicy.KEEP`), `NetworkType.CONNECTED`, **expedited** when user-triggered. It is enqueued whenever a job is inserted, and it drains the queue for up to about 8 minutes, then re-enqueues itself if work remains.
  - **No foreground service in Phase 2.** Downloads resume by HTTP Range (D-07), so WorkManager's 10-minute window only slows a very large backlog; it never breaks it. Plaud audio is 15 MB/h. This avoids the dataSync FGS type and its Android 15+ 6 h cap (PITFALLS.md:217-218).
  - Phase 8 SC-3 adds FGS/OEM hardening if real use shows the need.
  - `onStopped` releases leases cooperatively. A hard kill is covered by lease expiry.
- **Mac:** the same runner in-process, woken on insert and by the D-04 ticker.
- **Single instance (T-14):**
  - Mac: `FileChannel.tryLock()` on `<dataDir>/.lock` at start. A second instance shows "already running" and exits.
  - Android: one process. No `android:process` attributes.

**Rationale:** ARCHITECTURE Pattern 1 (Job with lease, remoteRef, retry classes). Process death is routine on Android. Range-resumable slices make it harmless.
**Claude's discretion:** runner concurrency per kind, lease numbers.

### D-31 — Test strategy
**Selected:**
- **Fakes (commonTest/jvmTest, Ktor `MockEngine`):**
  - **FakePlaud:** `/register`, `/token` with **rotation + replay detection** (an old refresh token → `invalid_grant`, which proves the single-flight and persist-before-use rule), and `/mcp` with initialize, tools/list, and `list_recordings` (paged, with `schema_version` and the `coverage`/`sources` fields), `get_recording` (download URL + `download_expires_at`), `get_current_user`, `get_changes` and `list_folder`. Responses come as JSON **and** SSE variants.
  - **FakeS3:** Range support, plus fault injection: truncate at N bytes, 403 expiry, wrong Content-Length, a flipped byte, 500, a slow stream.
  - **FakeDrive:** `files.list` and `files.get` media.
- **Fixtures:** small synthetic audio under `fixtures/` (the .gitignore negation exists: .gitignore:21). Ogg/Opus, mp3, m4a and wav, each under 100 KB, generated by ffmpeg with the commands recorded. A **truncated** Ogg tests the CRC/duration check.
- **Crash tests:** fault points injected into the runner, vault and import (throw between stream end and commit, between commit and DB write, and so on). Then "restart" (a new runner with the same DB and vault) and assert:
  - nothing is SAFE without a matching file and hash;
  - partials resume;
  - IMPORT goes to NEEDS_ATTENTION.
- **No-delete:** the script self-test plus the runtime monotonic test (D-14).
- **DB:** exported-schema check, and a migration test harness ready for v2.
- **Compose UI (`runComposeUiTest`, jvmTest):**
  - state labels and icons render as text (non-hue);
  - zero-alert and shrink banners;
  - header counts;
  - sort/filter/calendar day counts;
  - settings test-result states;
  - the compact versus expanded scaffold at two window sizes.
- **Device evidence (operator; `tools/evidence.sh`, redacted):** see §3.
- **CI:** everything above runs in `./gradlew check`. Real Plaud and Drive accounts are never in CI.

**Rationale:** CI has no Plaud account (gray-areas D-31). Fakes modelled on the probe's observed wire shapes.
**Claude's discretion:** test file layout.

### D-32 — Spike retirement and evolution
**Selected:**

| Phase-1 asset | Phase-2 fate |
|---|---|
| `ImportCopier.kt` + `DropImport.kt` | merged into jvmCommon `Importer`/`VaultStore` (02-04); `ImportCopierTest`/`DropImportTest` cases move to `:shared` jvmTest; WR-03 and WR-04 behaviour preserved and re-tested |
| `ImportViewModel` (WR-05) | deleted; imports run in `AppGraph.importScope` |
| `ConsentScreen` + consent markers | kept as the first-run gate, unchanged storage (marker files, not DB) |
| `OggOpusReader` | moves to `:shared` jvmCommon (D-29); `OpusPlayer`, Concentus, Sonic and `opusCheck` stay in `:desktopApp`, wrapped by the Mac `Player` |
| `SpikeDatabase` + Trigram tests | kept as the FTS regression fixture until the real FTS table (Phase 3/6) |
| `AnthropicSdkSpikeTest` | kept, test-only (P1 D-27) |
| `tools/plaud-probe/` + its CI step | deleted in 02-07 after the Kotlin reconciliation diagnostic lands; commit noted in evidence |
| `App(status: String)` stub UI | replaced by the shell (D-25) |

**Rationale:** P1 D-27 (01-CONTEXT.md:165).
**Claude's discretion:** none.

---

## 1. Cross-cutting contracts (T-NN): other plans must honour these

- **T-01 Recording identity.**
  - Natural key `(sourceKind, sourceAccountKey, sourceId)` is unique.
  - `Recording.id` = UUIDv8 of SHA-256(`"markora/rec/v1|kind|accountKey|sourceId"`).
  - PLAUD uses (Plaud user id, `file_id`). FILE uses (`""`, `sha256:<hash>`).
  - Never auto-merge different hashes. Every other id is UUIDv7.
- **T-02 VaultStore.**
  - API: `beginPartial(key)`, `resume(key)`, `commit(partial, expected: Verification): AudioBlob`, `open(hash): InputStream`, `path(hash)`. **No delete and no overwrite of a committed hash.**
  - `commit` = fsync → re-read SHA-256 → format check → atomic rename to `audio/<aa>/<sha>.<ext>` → AudioBlob insert + `audioState=SAFE` in **one** DB transaction.
  - Only `.partial/` files may be discarded.
- **T-03 Safe-state machine.** The states and transitions in D-13 are the only legal ones. SAFE is written only by `VaultStore.commit`. The startup self-check demotes to DAMAGED. The UI always shows icon + text.
- **T-04 Job contract.**
  - The table columns are fixed (D-15).
  - Enqueue is by `dedupeKey`.
  - One `JobRunner` with leases (5 min, renewed every 60 s).
  - Error classes: Transient (30 s ×2 → 6 h, 8 attempts) / Blocked(reason) / Attention(reason).
  - Android wakes the runner through WorkManager (unique works "plaud-sync" and "job-runner"); the Mac wakes it through the in-process ticker.
  - No other background mechanism is allowed.
- **T-05 SecretStore.**
  - `get/put/remove` on string keys from the fixed namespace (`provider.*`, `plaud.<accountId>.tokens`, `google.drive.tokens`).
  - Android: Keystore AES-GCM in `noBackupFilesDir`. Mac: Keychain service `com.markxailabs.markora`.
  - Secrets never go to the DB, files outside that dir, logs, git, Drive or backups.
  - The `Secret` type redacts itself.
- **T-06 Plaud client.**
  - The `PlaudTool` read-only enum is the only way to call tools.
  - Token refresh is single-flight (Mutex), and the new token set is persisted before use.
  - Presigned URLs live in memory only, fetched fresh per attempt.
  - The `schema_version` / required-field guard leads to `PLAUD_API_CHANGED`.
  - Host `https://mcp.plaud.ai`, protocol `2025-06-18`.
- **T-07 Count and alert rule.**
  - `remoteCount` is only from a complete full reconcile.
  - ZERO_ALERT when remote = 0 and (lastRemoteCount > 0 or localCount > 0). It never reports success and never mutates local data.
  - Shrink → `remoteGoneAtMs`, nothing deleted.
- **T-08 No-delete gate.**
  - `scripts/no-delete-scan.sh` (exit 0/1/2), joined to `check`.
  - The allow-marker `// no-delete: allow <reason>` works only in allowlisted files.
  - `scripts/test_no_delete_scan.py` red self-test in CI.
  - Runtime monotonic-vault plus tool/verb allowlist test.
  - Any new file API, SQL or HTTP verb added by a later plan must pass it.
- **T-09 Format sniff.**
  - Accepted: `ogg` (Opus or Vorbis), `mp3`, `m4a`, `wav`, by magic bytes only.
  - The canonical ext comes from the sniff.
  - Rejects happen before any write.
  - Probe failure ≠ unsafe.
- **T-10 Player.**
  - `interface Player { state: StateFlow<PlayerState>; load(hash, format); play(); pause(); seekTo(ms); setSpeed(f) }`.
  - Android implementation: Media3 through `MediaSessionService`. Mac implementation: Concentus (Opus) or ExtAudioFile (others), feeding Sonic and SourceDataLine.
  - The UI only knows the interface.
- **T-11 Drive access.**
  - `drive.file` only.
  - Phase 2 writes nothing to the user's Drive except creating the app folder, and only if the D-18 spike outcome uses it.
  - Processed state is local (`DriveInboxItem`).
  - Never delete, trash, move or patch.
- **T-12 Privacy logging (C-03 continues).** Log lines carry only kinds, states, byte counts, sha256 and 8-hex id hashes. Never titles, display names, emails, tokens, URLs (presigned URLs are secrets) or file paths under the home dir.
- **T-13 Schema policy.** Exported schema committed. No destructive migration. Every bump has a migration plus a test. Mutable rows carry `updatedAtMs` and `*Source` fields. HLC arrives in Phase 8.
- **T-14 Single writer.** One process per device (the Mac file lock, and Android with no extra processes). `processRunId` is the lease owner.
- **T-15 HTTP.**
  - One shared Ktor `HttpClient` (OkHttp) from AppGraph.
  - Presigned S3 GETs never carry Authorization.
  - Plaud and Google bearer tokens are attached only by host-scoped auth (the `mcp.plaud.ai` and `googleapis.com` hosts).
  - No redirects are followed to other hosts with auth.

## 2. Proposed plan breakdown (vertical, tracer-first)

Each wave is blocked on the previous one. Plans in a wave run in parallel and touch disjoint areas. The executor still checks the shared Gradle files.

| Wave | Plan | Scope | SCs | Device evidence |
|---|---|---|---|---|
| **W1** | **02-01 Tracer: one Plaud recording → vault → SAFE → plays on Mac** | jvmCommon source set and deps; schema v1 (all tables, exported); AppGraph; Mac Keychain SecretStore; Plaud DCR + loopback OAuth + PlaudAuth (single flight); `PlaudMcpClient` (initialize, list_recordings full pages, get_recording, get_current_user); `PLAUD_SYNC` full reconcile; `DOWNLOAD_AUDIO` happy path with `VaultStore.commit` (re-read hash + Ogg CRC/duration); minimal Library list with state labels; Mac Player over `OpusPlayer`; FakePlaud/FakeS3 basics. **Operator run:** connect the real account on the Mac and capture the 9-vs-10 diagnostic block (D-06) and the `get_changes` behaviour probe (D-05). | 1 (partial), 3 (partial) | Mac real account |
| **W2** | 02-02 Android parity tracer | Keystore SecretStore; custom-scheme OAuth redirect activity; `MarkoraApp` + AppGraph; WorkManager plaud-sync + job-runner; Media3 MediaSessionService Player; `configChanges`; `hasFragileUserData`; data-extraction rules. Same recording SAFE and playing on the Fold. | 1, 2 (Opus), 5 (partial) | Fold real account |
| W2 | 02-03 Download durability + no-delete gate | Range resume, URL-expiry refetch, retry classes, STORAGE_FULL, WAITING_FOR_PLAUD, startup self-check / DAMAGED / re-download, full fault-injection crash suite; `no-delete-scan.sh` + red self-test + runtime monotonic test wired into `check`/CI | 3 | Fold: kill or airplane-mode mid-download, never SAFE |
| W2 | 02-05 Mac non-Opus playback | ExtAudioFile JNA spike (gate) → engine, or afconvert fallback; Player engine selection; mp3/m4a/wav synthetic fixtures | 2 | Mac ear check of mp3/m4a/wav at 1× and 1.5× |
| W2 | 02-06 Drive OAuth + drive.file visibility spike | **Operator checkpoint:** GCP project, consent "In production", Android and Desktop clients; Mac loopback OAuth + Android AuthorizationClient; spike (a)/(b)/(c) with evidence → inbox-shape verdict; **O-1 goes to the operator if only (c) works** | 2 (prep) | both: real Drive |
| **W3** | 02-04 Unified manual import | shared `Importer` + sniff + probe; Android SEND_MULTIPLE + SAF picker; Mac File > Import…; legacy-dir adoption; duplicate and possible-duplicate markers; retire ImportCopier/DropImport/ImportViewModel | 2 | Fold share sheet + Mac drag-drop/menu, all 5 formats |
| W3 | 02-07 Sync completeness + SC-1 close | incremental via `get_changes` (only if proven) or always-full; metadata updates (title/folder with `*Source`), Plaud folder mirror; header counts; ZERO_ALERT/SHRINK/NEEDS_RECONNECT/API_CHANGED banners; reconcile the 9-vs-10 cause with the operator; **delete `tools/plaud-probe` + its CI step** | 1 | both devices: count vs the Plaud app; a new recording appears without action |
| W3 | 02-08 Settings: provider keys + accounts | ProviderSpec list (Deepgram, Anthropic) with zero-cost tests; Accounts section (Plaud, Drive connect/reconnect/disconnect); SC-5 evidence | 5 | both: keystore/keychain presence; DB and files grep for key = 0 |
| **W4** | 02-09 Library UI | folders (USER + PLAUD mirror), timeline + calendar, sort/filter, `NavigationSuiteScaffold` + `ListDetailPaneScaffold`, PlayerBar in detail | 4 | Fold cover + inner screenshots, Mac window (rendered and measured) |
| W4 | 02-10 Drive inbox import | the shape decided in 02-06 (watched folder or picker): `DRIVE_INBOX_SCAN`/`DRIVE_FETCH`, `DriveInboxItem`, dedupe | 2 | both: a file in the inbox appears and plays |
| **W5** | 02-11 Evidence roll-up + merge | every SC on both devices, VALIDATION map, green CI, merge | all | — |

### SCs needing device evidence (operator)
- **SC-1:**
  - **Required on both devices:** a real Plaud account, the count compared against the Plaud app with the 9-vs-10 cause stated, and a new recording appearing with no action (Android while the app is backgrounded, by periodic work; Mac while open).
  - **CI covers** the zero-alert logic with fakes. The "visible alert" is a UI test plus one device screenshot (fake-triggered through a debug build flag, or by revoking the grant).
- **SC-2:**
  - **Required on device:** share sheet (Fold), drag/menu (Mac) and the Drive inbox (both), with each of the 5 formats **audibly** played on both platforms.
- **SC-3:**
  - **The automated no-delete proof is CI** (scan + red self-test + runtime test). "Interrupted never safe" is CI with fakes.
  - **Plus one device run** on the Fold: a force-stop or airplane mode mid-download shows a non-SAFE state, then resumes to SAFE with a matching hash.
- **SC-4:**
  - **Required:** screenshots on the Fold cover and inner screens and the Mac window (render and measure; visual claims are never reported unrendered).
- **SC-5:**
  - **Required on device:** the Keychain item exists (`security find-generic-password -s com.markxailabs.markora -a provider.deepgram` **without `-w`**), the Android secrets dir holds only ciphertext (`run-as` listing, sizes only), and a key-prefix grep over the DB file and the app data dir returns 0.
  - **Plus** `adb shell bmgr`/D2D exclusion: either measured or MEASUREMENT UNAVAILABLE with the reason.

## 3. Canonical refs
ROADMAP.md (Phase 2 section; Phase 5 "reuses the Phase 2 Drive sign-in"; Phase 8 SC-3/SC-4) · REQUIREMENTS.md:12-15,76,84 · 01-CONTEXT.md D-01 (:43-47), D-15 (:117), D-18 (:130), D-25 (:160), D-26 (:164), D-27 (:165), D-31 (:181) · G1-ingest.md:9-109 · G4-spikes.md:5,722-734 · ARCHITECTURE.md Pattern 1 (:188-216), Pattern 5 (:238-258), Data Model (:278-302), Background (:333-347), Anti-Pattern 5 (:379) · PITFALLS.md 5 (:103), 10 (:212), 11 (:233), Integration Gotchas (:279-288) · 01-REVIEW.md WR-03/04/05/07, IN-09 · tools/plaud-probe/probe.py:30-31,102,427,440-506,566,646-664 · ImportCopier.kt, DropImport.kt, MainActivity.kt, Main.kt, ConsentMarker.kt · build.gradle.kts:13-24 · shared/build.gradle.kts.

## 4. Open questions (not answered by any governing doc)
- **O-1 (operator):** if the D-18 spike shows that drive.file cannot see user uploads in an app-created folder **or** in future children of a Picker-picked folder, is "Import from Drive… (Picker)" acceptable as SC-2's "Google Drive inbox folder"? It cannot be decided before the spike. The fallback shape is pre-decided so nothing blocks.
- **O-2 (measurement, 02-01):** the cause of the 9-vs-10 count gap and the meaning of `coverage`/`sources`. SC-1's count rule depends on it.
- **O-3 (measurement, 02-01):** the semantics of `get_changes`. It decides whether D-05 has an incremental tier at all.
- **O-4 (operator, minor):** Ogg/**Vorbis** on the Mac plays as "not supported" (no permissive decoder). Is that acceptable, given that Plaud audio is Ogg/Opus and SC-2's "ogg" is most likely meant as Opus?
- **UNVERIFIED items for the planner** (not questions; verify at source): Room 3 Gradle plugin id and schema export DSL; Room 3 migration test helper on JVM; the jvmCommon hierarchy DSL with the android-KMP-library plugin; `kotlin.uuid.Uuid.generateV7` in 2.4.21; JNA under Licensee; material3-adaptive CMP artifact versions; Deepgram `/v1/projects` 403 behaviour for scoped keys.
