# Phase 2: Vault and Import - Context

**Gathered:** 2026-12-05
**Status:** Ready for planning
**Method:** discuss-architect-fleet. 32 gray areas (`_discuss/gray-areas.md`), escalated one band for OAuth tokens and secrets. Fleet: a SPINE architect over all 32, plus four specialists (security, vault/data, sync protocol, platform/playback/UI). All opus. Every divergence below was settled at source by the orchestrator, and both readings are named. Full resolutions: `_discuss/D-spine.md`, `D-security.md`, `D-data.md`, `D-sync.md`, `D-platform.md`.

<domain>
## Phase Boundary

Every Plaud recording, and every manually imported audio file, lands in a checksum-verified local vault on the Mac and on Android. Each one plays back and can never be deleted or silently missed. The library can be browsed by folder and timeline. Provider keys are entered and tested.

Requirements: SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01, UI-02.

Out of scope, and must not be painted into a corner:
- transcription (Phase 3)
- Drive backup/restore (Phase 5)
- search (Phase 6)
- two-device sync (Phase 8)
- the BLE route (Later)

Device facts: Galaxy Z Fold8 Ultra **SM-F976B on Android 17 (API 37)** (G4-spikes.md:5, which corrects BRIEF.md's "Android 16"). MacBook Pro M5 Pro on macOS 27.2.1.
</domain>

<decisions>
## Implementation Decisions

### A. Plaud account and sync

- **D-01 — Connect, once per install.** Each install registers its own public client (DCR, `token_endpoint_auth_method=none`, PKCE S256, `client_name` = APP_NAME). Clients are never shared, because refresh tokens rotate with replay detection (P1 D-01).
  - **Android redirect:** custom scheme `com.markxailabs.markora:/oauth/callback`. This is the exact string the server accepted with 201 (probe.py:40, G1-ingest.md:41). The flow runs in Custom Tabs, and `state` is checked before `error` (WR-07).
  - **Mac redirect:** loopback `127.0.0.1` via the JDK HTTP server (the packaged runtime must include `jdk.httpserver`). If the port is busy, register a fresh client.
  - One Plaud account in v1; a different account blocks sync with a visible state.
  - Host is pinned to `mcp.plaud.ai`. Region (ap-southeast-1) is shown for display only.
  - *Divergence:* the spine proposed the path `/oauth/plaud`; security proposed `/oauth/callback`. **Security wins:** only `/oauth/callback` was tested. Rejected: loopback on Android (port hijack, process death) and App Links (a failed verification would send the code to a MarkX server).
- **D-02 — Token lifecycle.** The whole Plaud grant is ONE SecretStore entry.
  - Refresh is single-flight per account: one mutex, and the new tokens are saved before they are used.
  - If a refresh fails ambiguously (the response is lost), retry with the same refresh token. It is the only token held, and Plaud's code allows a short reuse window (D-sync §0; re-check on the live server 0.3.14).
  - `invalid_grant` puts Plaud jobs in WAITING and shows a lasting "Reconnect" banner, plus an Android notification. A 429 keeps the old token. Auth loss is never silent.
  - One process on Android; a single-instance lock on the Mac, because two instances would trip replay detection.
  - Revocation on disconnect is best effort: Plaud's revoke endpoint wants a client secret (open question Q-1).
- **D-03 — MCP client.** A hand-written Ktor JSON-RPC client of about 200 lines in the shared source set; the MCP Kotlin SDK is not used.
  - Handles `application/json` and SSE replies, `Mcp-Session-Id`, and protocol 2025-06-18. Initialize runs once per sync.
  - Tools come only from a fixed read-only enum. Phase 2 uses `get_current_user`, `list_recordings` (page size 100) and `get_recording`.
  - A `schema_version` jump, a missing required field or a parse failure produces a visible "Plaud API changed" or "sync error" state, never "0 recordings".
  - Rejected: the MCP Kotlin SDK (extra surface for 3 calls).
  - *Amendment 2026-12-06 (gap closure 02-21..02-24; WINDOWS #35, #38, #39; `02-GAP-PLAUD-RESHAPE.md`):* Plaud reshaped its MCP server; `list_recordings`, `get_recording` and `list_folder` no longer exist. Phase 2 now uses `get_current_user`, `list_files` (`page` 1-based, `page_size` 50 sent explicitly; the list ends on a page shorter than the echoed `page_size`; hard cap 500 pages) and `get_file` (`presigned_url`). `list_files` has no `schema_version`, so the drift check is the required-field and format checks of C-06; each still fails loudly as "Plaud API changed", never "0 recordings". The client and the MCP SDK decision are unchanged.
- **D-04 — Triggers.**
  - Sync runs on app open, on "Sync now", and every 30 min: on Android via WorkManager, and on the Mac while the app runs.
  - Closing the Mac window hides the app to a menu-bar (Tray) icon, and sync continues. Quit stops everything, which is safe because Plaud keeps the audio. Settings says so.
  - "Open at login" is deferred.
  - *Divergence:* the spine said the Mac does not sync once its window is closed; sync proposed the tray. **Tray wins:** SC-1 says recordings appear "with no manual file handling", and on a Mac a window close is not a quit. The interval is 30 min on both platforms, not the 15 min sync proposed for the Mac; the planner may tune it.
- **D-05 — Completeness.** Every sync lists ALL recordings page by page and diffs the full set.
  - Each page is saved before the next is requested. No cursor is stored; a crash restarts from page 1.
  - Never stop at the first known item: late uploads sort by their older recording date.
  - `get_changes` is NOT built. 02-01 measures how it behaves (O-3). Upgrade path: above 20 pages, use `get_changes` for quick syncs plus a daily full list.
  - Data's proposal to use `coverage` as a completeness check waits on O-2, which establishes what that field means.
- **D-06 — Counts and alerts (SC-1, SYNC-05).**
  - All counts are database queries: Plaud total from the last COMPLETE list, in library, safe, and "no longer listed".
  - `sync_state.lastOutcome` ∈ {OK, ZERO_ALERT, EMPTY_UNCONFIRMED, DROP_ALERT, MISMATCH, INCOMPLETE}.
  - A list that returns zero when recordings are known, or that would mark more than max(3, 20%) as gone, changes nothing and raises a lasting alert.
  - A recording is marked "no longer listed" only after two complete lists without it. Audio is never removed.
  - Raw Plaud item JSON and the list's `coverage`/`sources` values are stored, so the 9-vs-10 gap can be explained item by item.
  - **SC-1 waits on that gap being explained** (O-2: per-item comparison with the Plaud app in the operator smoke run).
- **D-07 — Download pipeline.** One durable `DOWNLOAD_AUDIO` job per recording.
  - **Each attempt:**
    - Call `get_recording` for a fresh presigned URL. It is held in memory only, never persisted or logged, and sent with no auth header.
    - Resume into `staging/<id>.part` with an HTTP Range request, using `If-Match` on the ETag.
    - On S3 403 (expired URL), re-fetch the URL; this does not count as a retry.
    - On disk full, block the job and keep the partial file.
    - If Plaud has not finished the upload, WAIT. These recordings are retried and never failed.
    - Backoff runs from 30 s to 6 h. After the cap the job is "needs attention", and every sync re-queues anything not safe, except a download that failed verification: a sync re-queues that one only once 24 h have passed since the failure, and "Download audio again" re-queues it at once. *Amendment 2026-12-24 (02-18, review P3-CR-03):* a rejected download whose exact bytes (size and SHA-256) are already in quarantine is discarded from staging, not kept a second time; quarantined files are never removed (D-13 unchanged otherwise).
  - **Commit order:**
    1. fsync the file.
    2. Verify it (D-13).
    3. Rename it to its hash name.
    4. fsync the directory.
    5. DB commit.

    A crash can only make a recording look not-safe, never falsely safe.
  - SHA-256 and MD5 are computed in one pass. MD5 is stored for Phase 5 Drive.
  - *Amendment 2026-12-06 (02-22, WINDOWS #35):* the fresh presigned URL now comes from `get_file{file_id}` → `presigned_url` (no expiry field; a 403 re-fetches through `get_file` exactly as before). A null or empty `presigned_url` is "Plaud not ready" and WAITs. The reply's `id` must equal the requested id, so bytes are never stored under the wrong recording.
- **D-08 — Plaud artifacts.** Plaud's TRANSCRIPT/SUMMARY/OUTLINE/MARK_MEMO are not fetched. Only `plaudContentTypes` (which ones exist) is stored, at no extra calls. Revisit in Phase 3 or 4.
  - *Amendment 2026-12-06 (02-23):* `list_files` carries no content types, so `plaudContentTypes` and the list-time `audioVariant` stay null (no reader exists). `get_note` and `get_transcript` stay in the read-only enum and are never called in Phase 2; Plaud's own diarized transcript is a Phase 3 option.
- **D-09 — Identity and dedupe.** Recording ids are derived from the source, so both devices produce the same id and Phase 8 needs no remapping: UUIDv8 built from SHA-256 of `plaud:<externalUserId>/<file_id>`, `file:<sha256>` or `drive:<driveFileId>`. Other rows use `Uuid.generateV7()` (stdlib 2.4.21, confirmed by the data architect).
  - Importing audio already in the library creates no row and tells the user.
  - A Plaud recording whose bytes equal an existing one is kept with `duplicateOfId` and hidden by default.
  - Different hashes are never merged. Identical bytes are stored once.
- **D-10 — Metadata.**
  - Stored from Plaud: title, `created_at_ms` (as recordedAt, the date the Plaud app shows), duration, version and node id.
  - These are stored apart from user-editable fields, with per-field provenance, so sync never overwrites a user edit.
  - Once a recording is safe, the locally measured duration wins.
  - *Amendment 2026-12-06 (02-23):* `list_files` gives `start_at` and `created_at` (format and meaning not documented). recordedAt = the earlier of the two, which is the recording time under either reading, since any upload or processing time comes later; `FACT PLAUD list_files time_format` and `page1` record the live format and the order. A time with no zone is refused as "API changed", never read as local or UTC. The list `duration` unit (ms or s) is unknown, so the list-time duration is not stored (WINDOWS #41); the measured duration shows once the recording is safe.
- **D-11 — Fallback.** Define the `PlaudSource` interface now (list, resolve download, account identity, typed errors). Build NO v4 code and NO stub.
  - *Divergence:* the spine said no interface (YAGNI); sync said interface. **Interface wins on precedent:** STATE.md:67 ("v4 web API as fallback behind one `PlaudSource`") and SYNC-01 ("behind the same interface").
  - `tools/plaud-probe/` is deleted once the Kotlin client passes the real-account run on both devices (P1 D-27).

### B. Vault and integrity

- **D-12 — Layout.**
  - Paths: `filesDir/vault/` on Android; `~/Library/Application Support/com.markxailabs.markora/vault/` on the Mac.
  - Files are named `audio/<sha256>.<ext>`. The extension comes from the magic bytes, and the path is computed, not stored.
  - Original bytes only: no transcoding, ever.
  - Disk full means downloads WAIT behind a visible banner. Nothing is evicted (eviction needs Drive, Phase 5).
  - Android declares `android:hasFragileUserData="true"`.
  - Phase-1 import folders are adopted into the vault, not deleted.
- **D-13 — Safe.**
  - Safe is DERIVED, not a flag: `recording.audioSha256` is set AND `localLostAtMs` is null. Other states come from the job row: discovered, downloading, verifying, waiting-for-Plaud, needs-attention, damaged.
  - "Verified", since Plaud gives no hash:
    - the read-back SHA-256 equals the hash of the received stream;
    - size matches Content-Length;
    - S3 ETag MD5 matches when it is a plain MD5 (O-5);
    - for Ogg, every page CRC passes and the stream ends with an EOS page;
    - for Plaud downloads, duration is within max(1 s, 0.5%) of the API duration. G1 showed an exact match; the spine required this check and the data architect omitted it. Kept: it catches truncation for free.
    - *Amendment 2026-12-06 (02-22, WINDOWS #41):* `get_file`'s `duration` has no documented unit. A wrong-unit guess would quarantine every Plaud download as damaged, so the check accepts the measured duration when it matches the raw value as ms OR as s, within max(1 s, 0.5% of the measured duration), and rejects it when it matches neither. `FACT PLAUD duration_unit` records which unit matched; pinning one unit is a change only after that fact is captured.
  - A second download for comparison is rejected: re-downloads are byte-identical (G1).
  - A startup check demotes missing or wrong-size files to `localLostAtMs`.
  - Every state shows an icon plus a word, never colour alone (measured-interface).
  - *Divergence:* the spine wanted a state enum written in the commit transaction; data wanted safety derived from the data. **Data wins:** a derived state cannot drift from the bytes. The enum appears only in UI mapping.
- **D-14 — No-delete proof (SC-3).** Four layers, all in CI:
  1. **Design.**
     - VaultStore has no delete verb. The single discard function is limited to `staging/*.part`.
     - Committed files are made read-only. A corrupt copy is quarantined, not overwritten.
     - The Plaud client can call only read-only enum tools (all 16 exposed tools are read-only, G1:44).
     - *Amendment 2026-12-06 (02-24, closes WINDOWS #39):* Plaud's live `tools/list` now offers 5 tools, all read-only. The enum is exactly those five: `get_current_user`, `list_files`, `get_file`, `get_note`, `get_transcript`. `HttpGuardTest.plaudToolEnumIsReadOnly` pins the list; `PlaudMcpClientTest.readOnlyEnum` checks that only enum tools are called and that `get_note`/`get_transcript` never are in Phase 2.
  2. **Runtime guards.**
     - The one HTTP client factory refuses DELETE and Drive trash/delete requests.
     - DB triggers block DELETE on `recording`/`audio_blob`, any change to a stored hash, and un-setting a safe recording's audio.
  3. **Static scan.** `scripts/no-delete-scan.sh` joins `./gradlew check`. Allowed sites need an inline marker, and the allowlist fails on stale entries. The scan also greps for Plaud write-tool names.
  4. **Red proof.** A Python self-test plants each banned form and must fail. JVM tests cover the triggers and the tool enum. One planted `File.delete()` commit is pushed to a throwaway branch, and its red CI run is recorded as evidence.
- **D-15 — Schema v1.**
  - Room 3 `VaultDatabase` tables: `source_account`, `sync_state`, `folder`, `audio_blob`, `recording`, `drive_inbox_item`, `job`. The `job` table is generic, so Phase 3 reuses it.
  - Ids are TEXT and enums are stored by name. Every FK is indexed. No cascade deletes.
  - Schema exported via the `androidx.room3` plugin and committed. A CI check fails if a schema file already on main is edited.
  - Destructive fallback is banned. Every version bump ships a `room3-testing-jvm` migration test.
  - HLC per editable field: HLC columns land only for fields the Phase 2 UI makes editable (folder, title, if edited), in the same migration. The spine's blanket "HLC in Phase 8" is overruled by the Permanence Rule: no Phase 8 backfill of edits made today.
  - SpikeDatabase becomes test-only.

### C. Manual import

- **D-16 — Formats.**
  - The format is decided by magic bytes only: Ogg (Opus or Vorbis), MP3, M4A/MP4-audio, WAV. Never MIME type or file name.
  - Before entering the vault, a manual import is test-decoded. Failures are refused with a one-line reason (example: an MP3-in-WAV failed in the platform architect's measurement).
  - Plaud downloads are never refused: they become safe and are marked "can't play here" if needed.
  - Duration is measured once per audio blob.
- **D-17 — Entry points.**
  - **Android:** share sheet for a single file and `ACTION_SEND_MULTIPLE`, `content://` only. URIs pointing at our own app's providers are refused (a gap the WR-04 fix left open). Plus the in-app SAF picker.
  - **Mac:** drag-drop, plus File > Import… (Cmd+O).
  - One shared importer runs in an app-scoped coroutine. It copies while the URI grant is live, and an interrupted import says "share again".
  - Source files are copied, never moved. File names are sanitised for titles, and never used in paths or logs.
- **D-18 — Google Drive inbox (SC-2).** Four readings.
  - Security, sync and spine: spike visibility under drive.file first.
  - Platform: no Drive sign-in in Phase 2. The Mac watches a Drive-for-desktop folder; Android uses share/SAF; the Picker moves to Phase 5.
  - **Selected: spike first, then build in order of preference.** Plan 02-06 runs a ≤30-min operator test with the real Google account, under drive.file only:
    - (a) Are files the user uploads into an APP-CREATED "<APP_NAME> Inbox" folder visible to `files.list`?
    - (b) Does a folder picked through the system-browser Picker (`trigger_onepick=true`) expose its current and future children?
    - (c) Can individually picked files be read?
  - **Build:** (a) if true, a true watched inbox. Else (b), "watch this picked folder". Else the fallback below.
  - **Fallback:** "Import from Drive" via the Picker on both platforms, plus, on the Mac, a watched Drive-for-desktop local folder (no OAuth), plus Android SAF (the Drive documents provider).
  - If only the fallback holds, SC-2's "Google Drive inbox folder" wording needs the operator (O-1, parked; it does not block the other plans).
  - Always: downloads are checked against Drive's `md5Checksum`; "processed" is a local ledger (`drive_inbox_item`); nothing is ever written, moved or trashed in Drive.
  - Rejected: `drive.readonly` (restricted scope, STACK §5). Also rejected: skipping OAuth entirely now, because DriveAuth is needed in Phase 5 anyway (Permanence: build it once, here).
- **D-19 — Drive OAuth.**
  - One Google Cloud project, with the consent screen set to "In production" before any test run (Testing gives 7-day refresh tokens).
  - **Android:** Play services `AuthorizationClient`, with no Google token stored by us.
  - **Mac:** a "Desktop app" client using loopback and PKCE, with the refresh token in the Keychain. The client id and secret come from an uncommitted Gradle property or environment variable, never from git.
  - The granted scope is re-checked on every use, because the user can untick it.
  - One `DriveAuth` is shared with Phase 5.

### D. Playback

- **D-20 — Android.** Media3 ExoPlayer 1.11.1 handles all five formats, with exact seeking enabled for MP3. It runs in a `MediaSessionService` from day one, so a fold or unfold never stops audio.
- **D-21 — Mac non-Opus.** The spine and platform agree. JNA calls Apple AudioToolbox `ExtAudioFile` to decode to PCM, which feeds the existing Sonic speed and output path. Opus stays on Concentus (P1 D-25 locked).
  - **Evidence:** the platform architect measured on the operator's macOS 27.2.1. wav, mp3, m4a and opus seeks were exact, and Vorbis was within 20 ms, all at 0.2 ms or less per seek. JNA passes Licensee under Apache-2.0: the dual licence means any allowed licence suffices.
  - Fallback 1: the same calls via FFM, which needs JDK 25.
  - Fallback 2: `/usr/bin/afconvert` to a temporary WAV cache outside the vault.
  - Ogg/Vorbis plays on the Mac. The oldest macOS that supports it is checked at runtime (O-4 resolved; Q-3 matters only at launch).
  - Plan 02-05 opens with a spike gate on the packaged app.
- **D-22 — Player scope.** Play/pause, seek bar, ±15 s, and speed 0.75×–2×. *Divergence:* the platform architect proposed 1–2×; the spine's range was taken because Sonic supports it. One shared Compose player bar sits over two engines. The player interface is frozen for Phase 3 (UI-01 adds sync and skip-silence there).

### E. Library UI

- **D-23 — Folders.** Folders are flat, with one folder per recording. Plaud folders are mirrored via `list_folder`, and a user's move always wins over sync. Manual imports land in Unfiled. Smart views are filters. Deleting a folder is undoable and never touches audio.
  - *Divergence:* sync said not to mirror Plaud folders in Phase 2; the spine and platform said mirror. **Mirror wins:** UI-02 requires folders, and Plaud's are the user's existing structure.
  - *Amendment 2026-12-06 (02-21, deviation WINDOWS #40):* Plaud's reshaped server has no folder tool, so the mirror is retired: sync writes no folder row and no recording folder. **Folders are local-only.** UI-02 still holds through user folders (create, rename, move, delete with undo). Existing Plaud folder rows are kept, never deleted, and stay non-renamable. Mirroring returns only if Plaud offers a folder tool again; that would need a new decision.
- **D-24 — Views.**
  - The default is a timeline grouped by day, newest first. A month calendar shows a count on each day; tapping a day filters the list.
  - Sort by recorded date, added date, duration or title. Filter by source, safe state, folder or date range.
  - All sorting and filtering happens in memory over one Room Flow (`ponytail:` this is fine to about 10k recordings; push filters into SQL above that).
  - Play is the only emphasised control on the detail screen; the library screen has none (frequency × reversibility).
- **D-25 — Shell.**
  - Material 3 adaptive list-detail: a bottom bar on the Fold cover screen, a rail on the inner screen and the Mac. Library and Settings are the top-level destinations.
  - Navigation uses JetBrains Navigation Compose with type-safe routes. The recording route carries an optional timestamp for later citation deep links.
  - *Divergence:* the spine said no navigation library. **Library wins on precedent:** STACK.md:46 names the JetBrains KMP Navigation/Lifecycle artifacts, and Phase 6 citations need deep links.
  - Android `configChanges` is set for fold and screen size, so the activity is not recreated.

### F. Settings and secrets

- **D-26 — SecretStore** (get/put/remove, one contract).
  - **Android:** a Keystore AES-256-GCM key, with the entry name bound as AAD. Ciphertext lives in `noBackupFilesDir`. *Divergence:* security proposed private SharedPreferences; the spine proposed `noBackupFilesDir`. **The spine wins:** that directory is excluded from backup by definition. No Tink, and no Jetpack Security (deprecated).
  - **Mac:** JNA to the Security.framework Keychain, service `com.markxailabs.markora` (derived from the frozen app id, never from APP_NAME). Dev runs use a separate service suffix, because their items trust the shared `java` binary. The Phase-1 dev items `markora-deepgram`/`markora-anthropic` are NOT reused. A locked keychain reads as "unavailable", never "missing".
  - `allowBackup=false` stays. Android 12+ `dataExtractionRules` exclude everything from both cloud backup and device-to-device transfer, with tests (Q-6: Smart Switch behaviour is unverified).
- **D-27 — Providers.**
  - Phase 2 adds keys for Deepgram and Anthropic only, from a data-driven list; Voyage is added in Phase 6.
  - One-tap tests are zero-spend: Deepgram `GET /v1/projects` (a 403 means a scoped key and counts as a limited pass, Q-7) and Anthropic `GET /v1/models`.
  - A test pins the method and path, so the check can never drift onto a billable call.
- **D-28 — UX.**
  - Keys show only their last 4 characters, with Test, Replace and Remove. Status uses an icon plus text plus time.
  - Raw provider error bodies are never shown, because some echo the key.
  - Plaud and Drive each get Connect, Reconnect and Disconnect. Disconnecting keeps every recording.

### G. Architecture and process

- **D-29 — Modules.**
  - Keep `:shared`, `:androidApp` and `:desktopApp`, and add a `jvmCommon` source set holding vault, importer, format sniff, Ogg reader, OkHttp/Ktor and the Plaud client.
  - Interfaces live in commonMain. Platform engines stay in the apps: ExoPlayer and workers in `:androidApp`; Concentus and AudioToolbox in `:desktopApp`.
  - Wiring is one hand-built `AppGraph`, with no DI framework.
- **D-30 — Background.**
  - One durable `job` table with one runner, 5-minute leases and dedupe keys. WorkManager and the Mac timer only wake it.
  - Android uses WorkManager (2.12.0) with no foreground service, because Range resume makes the execution limits harmless. Workers still provide a notification for older Android versions.
  - The Mac runs in-process with a single-instance lock (T-14).
- **D-31 — Tests.**
  - Fakes: a fake Plaud MCP server (including refresh-token replay detection), a fake S3 with faults (403 expiry, truncation, Range) and a fake Drive. Plus crash-injection tests and Compose UI tests.
  - Synthetic audio fixtures under `fixtures/audio/`, with pinned hashes (WR-09 rules).
  - A new macOS CI job runs the AudioToolbox tests, which fail, never skip, there.
  - Real accounts stay with the operator.
- **D-32 — Spike retirement.**
  - ImportCopier and DropImport merge into the shared VaultStore and importer.
  - ImportViewModel is replaced by the app-scoped importer.
  - OggOpusReader moves to jvmCommon. OpusPlayer splits into a decoder plus a general player, and OpusCheck becomes a general audio check.
  - The ffprobe helper leaves the shipping app.
  - Kept: consent, the trigram regression tests, the SDK test.
  - `tools/plaud-probe/` and its CI step are deleted per D-11.

### Trust contracts (T-NN, consolidated)

Every plan touching these honours them:
- T-01 Recording identity (D-09)
- T-02 VaultStore: commit order, no delete verb, read-only files (D-07, D-12, D-14)
- T-03 Safe is derived (D-13)
- T-04 Job table is the scheduler of record (D-30)
- T-05 SecretStore contract and key names (D-26)
- T-06 Plaud client: read-only tool enum, single-flight refresh, URLs memory-only (D-02, D-03, D-07)
- T-07 Only a complete list is authoritative; zero/drop guards (D-05, D-06)
- T-08 No-delete gate and its red proof (D-14)
- T-09 Format of record by magic bytes; test-decode before vault, except Plaud (D-16)
- T-10 Player interface frozen for Phase 3 (D-22)
- T-11 Drive is read-only; processed state is local (D-18)
- T-12 Privacy logging: never log tokens, keys, presigned URLs, titles or file names; a test checks planted values
- T-13 Schema export, freeze and migration tests (D-15)
- T-14 One process per device: Android single process, Mac single instance
- T-15 One HTTP client factory; tokens go only to their own hosts; S3 gets no auth header
- T-16 Backup and device-transfer exclusion (D-26)
- T-17 Auth loss is never silent (D-02)
- T-18 Zero-spend key tests (D-27)
- T-19 macOS audio tests cannot silently skip (D-31)

### Proposed plan shape (tracer-first; the planner may refine)

- **W1:** 02-01 tracer. One real Plaud recording goes from connect → list → download → vault → safe → plays on the Mac. The same run measures O-2 (the count gap), O-3 (`get_changes`) and O-5 (ETag/Range).
- **W2:**
  - 02-02 Android parity tracer
  - 02-03 download durability + no-delete gate (D-07, D-14)
  - 02-05 Mac non-Opus playback with its spike gate (D-21)
  - 02-06 Drive OAuth + drive.file visibility spike (D-18, D-19)
- **W3:**
  - 02-04 unified manual import (D-16, D-17)
  - 02-07 sync completeness, SC-1 close, delete plaud-probe
  - 02-08 settings: keys, accounts, SecretStore (D-26 to D-28)
- **W4:**
  - 02-09 library UI (D-23 to D-25)
  - 02-10 Drive inbox, built to the spike result
- **W5:** 02-11 evidence roll-up, merge on green CI.

Device evidence:
- **SC-1:** real account on both devices; count matches the Plaud app.
- **SC-2:** share sheet, Mac drag and Drive; all five formats play on both platforms.
- **SC-3:** CI proof, plus one Fold kill mid-download.
- **SC-4:** Fold cover and inner screens, plus the Mac window.
- **SC-5:** the key exists in Keystore/Keychain, and a key grep over the DB and app data returns 0.

### Claude's Discretion

- Sync interval tuning (D-04).
- Backoff constants (D-07).
- Exact column names (D-15).
- Layout breakpoints and visual polish within measured-interface rules (D-24, D-25).
- The FFM-vs-JNA choice if the JDK changes (D-21).
- Page size (D-03).
- The exact wording of alerts. They must name the count and what to do.

### Open questions

- **Measure in 02-01:**
  - O-2: what `coverage`/`sources` mean, and the cause of the 9-vs-10 gap.
  - O-3: `get_changes` semantics.
  - O-5: is the S3 ETag a plain MD5, and is Range supported?
- **Measure in 02-06:** the drive.file visibility results (a), (b), (c).
- **Other technical unknowns:**
  - Q-1: does Plaud revoke accept a public client?
  - Q-2: exact-port vs any-port loopback match on Plaud.
  - Q-3: Plaud refresh-token lifetime.
  - Q-6: Smart Switch exclusions.
  - Q-7: Deepgram 403 for scoped keys.
  - Mac `force(true)` durability (the startup check is the backstop).
- **Operator (parked, not blocking):**
  - O-1: if only the D-18 fallback holds, is Picker / watched Drive-for-desktop folder import acceptable as SC-2's "Google Drive inbox folder"?
  - Mac signing: Developer ID or ad hoc (affects Keychain ACL prompts; ad hoc is the default for personal use).
</decisions>

<specifics>
## Specific Ideas

- The operator's Plaud account: Google sign-in, starter plan, region ap-southeast-1, firmware V1.8.1, about 10 recordings (G1 ATTESTED).
- Plaud audio is Ogg/Opus at ~15.36 MB per hour. Presigned URLs last 3600 s.
- Phone test files are staged in `Download/Markora` and media-scanned (operator, 2026-12-05).
- The platform architect's C seek test is in the session scratchpad, to be ported to a Kotlin test in 02-05 (not committed).
</specifics>

<canonical_refs>
## Canonical References

**Downstream agents MUST read these before planning or implementing.**

### Phase 2 discussion
- `.planning/phases/02-vault-and-import/_discuss/gray-areas.md`: D-01..D-32 numbering.
- `.planning/phases/02-vault-and-import/_discuss/D-spine.md`, `D-security.md`, `D-data.md`, `D-sync.md`, `D-platform.md`: full resolutions with file:line citations.

### Phase 1 carry-forwards
- `.planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md`: D-01, D-17, D-18, D-24, D-25, D-26, D-27, D-31.
- `.planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md`: Plaud MCP facts.
- `.planning/phases/01-proof-gates-and-scaffold/evidence/G4-spikes.md`: import and player spikes; device model.
- `.planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md`, `01-REVIEW-FIX.md`: WR-03/04/05/07 rules.
- `.planning/phases/01-proof-gates-and-scaffold/01-SECURITY.md`: threat register precedent.

### Project
- `.planning/ROADMAP.md` (Phase 2), `.planning/REQUIREMENTS.md`, `.planning/STATE.md:67`, `.planning/research/ARCHITECTURE.md` (Patterns 1 and 5, Data Model), `STACK.md` (§5 Drive, line 46 Navigation), `PITFALLS.md`.
- `tools/plaud-probe/probe.py`: the working reference client (DCR, PKCE, MCP calls, paging, download).

### External
- Google Drive scopes: https://developers.google.com/workspace/drive/api/guides/api-specific-auth
- Picker for desktop/mobile: https://developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker
- ExoPlayer formats: https://developer.android.com/media/media3/exoplayer/supported-formats
- Licensee validation (any listed licence suffices): https://github.com/cashapp/licensee/blob/trunk/src/main/kotlin/app/cash/licensee/licenseValidation.kt
</canonical_refs>

<code_context>
## Existing Code Insights

### Reusable Assets
- `androidApp/.../ImportCopier.kt`, `desktopApp/.../DropImport.kt`: copy + SHA-256 + fsync + verify (WR-03). These merge into the VaultStore.
- `desktopApp/.../player/OggOpusReader.kt` (page index, CRC, granule seek), `OpusPlayer.kt` (Concentus + Sonic, PLC on bad packets, WR-06), `OpusCheck.kt`.
- `shared/.../ConsentScreen.kt` (kept), `spike/SpikeDatabase.kt` (Room 3 + FTS5 trigram pattern; becomes test-only).
- `tools/plaud-probe/probe.py`: the protocol reference, to port and then delete.

### Established Patterns
- Room 3 on BundledSQLiteDriver, with the shared test body run on JVM and the device (P1 D-24).
- APP_NAME comes from config. `scripts/app-name-scan.sh` forbids literal names in source.
- Gates run inside `./gradlew check`: licence-header scan, app-name scan, Licensee. CI runs privacy scan, gitleaks and self-tests.
- Evidence files are written by `tools/evidence.sh`, with a gate file per SC.

### Integration Points
- AndroidManifest share target (`audio/*`, content:// only), `MainActivity`; the desktop `Main.kt` drag target. Both become entry points to the shared importer.
- `.github/workflows/ci.yml`: gains a macOS job and the no-delete scan.
</code_context>

<deferred>
## Deferred Ideas

- `get_changes` incremental tier: after O-3 is measured, and only above 20 pages.
- Fetching Plaud's own transcripts/summaries: Phase 3 or 4 decides (D-08).
- Mac "Open at login" / a launch agent: Phase 5 or 8.
- Replacing Concentus with AudioToolbox for Opus as well (about 125 vendored files): after Phase 2. The current choice is locked.
- Voyage key entry: Phase 6.
- v4 web fallback implementation: only if the official route breaks (D-11).
</deferred>

---

*Phase: 02-vault-and-import*
*Context gathered: 2026-12-05 via discuss-architect-fleet (spine + 4 specialists, opus)*

## Exit Gate Log

Exit gate — CLEAN — 2026-12-05 — corpus aaa94bc — checker PASSED after 3 iterations + targeted re-check 3b (it1 spot-check not accepted; it2 12 BLOCKER / 15 WARNING → one planner revision; it3 3 BLOCKER / 4 WARNING → orchestrator fixes; it3b 0 / 0; log in 02-CHECKER-ISSUES.md) — lint OK (hard 0, 439,679 of 1,048,576 B, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 0 / expected-RED FAIL 53 (all pre-execution `MISSING:` guards) / SKIPPED 0 · consumers 0 precise, 0 uncovered (run with --tests '.:**/*Test.kt' --tests '.:**/test_*.py') · decision coverage 32/32
Token census (T7, tokcensus.py --session 4d45c0d8): this plan-phase session 26.6M OIE — main 3.9M (109 calls), 13 agents 22.7M (gsd-planner 16.5M over 452 calls, incl. the revision; 8 plan-checker runs 4.5M). Fleet-wide since 2026-12-05: cache-read 63%, calls at 300–600K context 22%, full-context re-writes gap<5m 4.5M.
plans_sha256 = 60ad289c0bd1489f781859f0e3adae66f7a8ad8e3ff2bb57f42b4a1d55a4c856
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2026-12-06 — gap closure 02-21..02-24 (Plaud MCP reshape, WINDOWS #35/#38/#39/#40/#41) — checker (opus) PASSED at iteration 2: it1 1 BLOCKER / 3 WARNING (02-21 T2 grep matched upsertPlaudFields; prose-only block on 02-11/12/16/18 with two dependency cycles; scope; unverified Android legacy rows) → one planner revision (anchored -e greps, gap plans re-waved 1–4 with no edges onto executed plans, 02-24 split out, 02-11/12/16/18 depend on 02-24, 02-12 step 0 legacy-row count); it2 0 BLOCKER / 1 WARNING (stale gate hash, closed by this entry) / 2 INFO (scope advisory; pre-phase-2 schema note added to 02-12 step 0 by the orchestrator) — lint OK (hard 0, 210,668 of 1,048,576 B live, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0, UNSTABLE-CITE 1 pre-existing in 02-11) · step0 PASS 3 / expected-RED FAIL 19 (gap plans: pre-execution `MISSING:` guards; blocked plans: operator evidence absent) / SKIPPED 0 / SKIPPED-EXECUTED 41 · consumers 1 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py') · verify-command-paths 0/0 and verify-failure-directions 0/0 over 62 commands
Token census (T7, tokcensus.py --session a95c0775, whole execute session to date): 80.9M — main 15.5M (483 calls), 26 agents 65.4M; this gap planning: gsd-planner 8.4M (245 calls, incl. the revision), gsd-plan-checker 1.1M (44 calls, both iterations).
plans_sha256 = bb33ed28ffa8c13ef98705a8528fca3e32eb58d122957946bbe6d52e027df0ba
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2026-12-07 — re-hash after the 02-12 ALAC contract amendment (C-11 NoDecoder + ALAC_NOT_ON_DEVICE; C-15 ALAC device-conditional on Android; WINDOWS #47) — no plan text changed — lint OK (hard 0, 83,227 of 1,048,576 B live, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0, UNSTABLE-CITE 1 pre-existing in executed 02-11) · step0 PASS 2 / FAIL 7 (02-12 L116: the plan's `MarkoraApplication.kt` name, renamed `MainApplication` per 02-12-PARTIAL deviation 1; 02-12 L175, 02-16, 02-18 L118/L147, 02-19: operator evidence absent) / SKIPPED 0 / SKIPPED-EXECUTED 54; false-green candidate 1 (02-18 L89 names a jvmTest result XML that a clean tree has not built yet) · consumers 0 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py')
plans_sha256 = 6c392b92f28d09af6d8e0398b23bb3d64e1061fad171b3a466488a18a885eaad
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2026-12-08 — re-hash after the 02-12 grouped-Ogg contract amendment (C-11: a grouped Ogg is checked and played as its Opus stream; C-15: `plaud-shape.ogg` is the tenth positive; WINDOWS #52) — no plan text changed — lint OK (hard 0, 83,227 of 1,048,576 B live, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0) · step0 PASS 2 / FAIL 7 (the same seven as 2026-12-07: the `MainApplication` rename and operator evidence not yet captured) / SKIPPED 0 / SKIPPED-EXECUTED 54; false-green candidate 1 (02-18 L89, unchanged) · consumers 0 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py')
plans_sha256 = c9cd009d6a7c4692372e85726ee0387b2c27c881da0ebdde24562cf598adb07d
EXIT_GATE_CLEAN = true

Exit gate — CLEAN — 2026-12-28 — re-hash after the 02-18 contract amendment of 2026-12-24 (commit c0336c6; Android SecretStore line: a wrong GCM tag, a malformed entry or a missing Keystore key reads `Corrupt`, any other Keystore failure is tried once more and then reads `Unavailable`; review P1-WR-11) — no plan text changed; 24 of 24 plans executed, 0 live — lint OK (hard 0, 0 of 1,048,576 B live, DUP-CONTRACT 0, PIPE-SWALLOW 0, NO-GATE 0; executed plans, never gated: MISSING-ARTIFACT 3 for `tools/plaud-probe/probe.py` retired by 02-16, UNSTABLE-CITE 1) · step0 PASS 0 / FAIL 0 / SKIPPED 0 / SKIPPED-EXECUTED 63 · consumers 0 precise, 0 uncovered (--tests '.:**/*Test.kt' --tests '.:**/test_*.py')
plans_sha256 = b9809addc8e29d10a1266455b6319d847701c8f5df4648f8c2e901075cd3a7ca
EXIT_GATE_CLEAN = true
