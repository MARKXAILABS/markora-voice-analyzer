---
gsd_state_version: "1.0"
milestone: v1.0
milestone_name: Personal Tool
current_phase: 03
current_phase_name: Transcription
status: executing
stopped_at: "Phase 3: 41 of 44 plans done. Left: 03-22 (the operator's choice), 03-24 Task 2 (the operator's session), 03-25 (the operator's answers and the merge)"
last_updated: "2027-01-01T12:18:58.000Z"
last_activity: 2027-01-01
last_activity_desc: Gap plans 03-42, 03-43 and 03-44 merged, CI green; stopped before the operator session
state_head: b0d58f036a41749e309b83106c8fee70ce43d182
progress:
  total_phases: 8
  completed_phases: 1
  total_plans: 84
  completed_plans: 81
---

# Project State

## Project Reference

See: .planning/PROJECT.md (updated 2026-12-01)

**Core value:** Every Plaud recording becomes an accurate, searchable transcript and summary, with no Plaud subscription and no lost audio.
**Current focus:** Phase 03 — Transcription

## Current Position

Phase: 03 (Transcription) — EXECUTING
Plan: 41 of 44
Status: Waiting for the operator (03-22, 03-24 Task 2, 03-25)
Last activity: 2027-01-01 — gap plans 03-42, 03-43 and 03-44 merged and green; stopped before the operator session

What is left of Phase 3, each of it with the operator:

- **03-22** is `partial`: the 30-hour run is a NO-GO on three checks (missing speech, one quiet line, the same voice much later). It closes with the operator's answers. If a visible mark for missing speech is chosen, it is one more plan, before the session.
- **03-24, Task 2** is the one session with the Mac and the Fold (`tools/proof/session.sh --print`). Task 1 is done.
- **03-25** asks the remaining questions and is the operator's merge, which freezes `2.json`.

The phase's code review, verification, validation and security steps have not run yet.

Progress: [█░░░░░░░░░] 13%

## Performance Metrics

**Velocity:**

- Total plans completed: 16
- Average duration: -
- Total execution time: 0 hours

**By Phase:**

| Phase | Plans | Total | Avg/Plan |
|-------|-------|-------|----------|
| 1 | 16 | - | - |

**Recent Trend:**

- Last 5 plans: -
- Trend: -

*Updated after each plan completion*
**Per-Plan Metrics:**

| Plan | Duration | Tasks | Files |
|------|----------|-------|-------|
| Phase 02 P01 | 23min | 3 tasks | 65 files |
| Phase 02 P02 | 20 min | 2 tasks | 9 files |
| Phase 02 P03 | 11 min | 3 tasks | 8 files |
| Phase 02 P04 | 19 min | 3 tasks | 24 files |
| Phase 02 P05 | 22min | 3 tasks | 20 files |
| Phase 02 P06 | 8min | 3 tasks | 9 files |
| Phase 02 P07 | 35min | 3 tasks | 7 files |
| Phase 02 P08 | 22min | 2 tasks | 27 files |
| Phase 02 P09 | 15min | 2 tasks | 8 files |
| Phase 02 P20 | 14min | 3 tasks | 20 files |
| Phase 02 P10 | 26 min | 3 tasks | 26 files |
| Phase 02 P13 | 32min | 3 tasks | 23 files |
| Phase 02 P14 | 8min | 2 tasks | 10 files |
| Phase 02 P15 | 1h37m | 3 tasks | 28 files |
| Phase 02 P17 | 18m + 25m | 3 tasks | 22 files |
| Phase 02 P21 | 15min | 3 tasks | 14 files |
| Phase 02 P22 | 25min | 3 tasks | 12 files |
| Phase 02 P23 | ~16 min (11:14Z-11:30Z commits 7df87a3..8636435) | 2 tasks | 11 files |
| Phase 02 P24 | 9min | 2 tasks | 3 files |
| Phase 02 P12 | three operator sessions | 3 tasks | Fold run 2026-12-23 |
| Phase 03 P01 | 1h32m | 2 tasks | 12 files |
| Phase 03 P41 | 8 min | 2 tasks | 6 files |

## Accumulated Context

### Decisions

Decisions are logged in PROJECT.md Key Decisions table.
Recent decisions affecting current work:

- [Init]: Ingest priority: official Plaud OAuth developer API first, v4 web API as fallback behind one `PlaudSource`, manual import always ships. Plaud partner SDK device binding is never used in v1.
- [Init]: Stack: Kotlin Multiplatform + Compose Multiplatform, Android + macOS (jpackage) targets, Room 3 with bundled SQLite/FTS5, Anthropic Java SDK (superseded by the Phase 1 S1 verdict below).
- [Init]: The default STT provider is picked by measured WER on the operator's golden set, not vendor claims (Phase 1).
- [Init]: There is no delete path for audio in v1, enforced by an automated check from Phase 2.
- [Phase 1]: S1 NO-GO: the Anthropic Java SDK's structured output throws NoSuchMethodError on Android ART, so Phase 4 uses a thin Ktor client for the Claude Messages API (evidence/G4-spikes.md).
- [Phase 1]: STT default is Deepgram Nova-3 C2 (`language=multi`) with the codemix script policy; ~49.7K tokens per Hinglish hour; basis=public-set, re-scored on real Plaud recordings in Phase 3 (evidence/G2-stt.md).
- [Phase 1]: Ingest route G1 GO: official Plaud MCP route with own DCR client (evidence/G1-ingest.md). API listed 9 recordings vs 10 in the app; Phase 2 SC-1 must reconcile.
- [Roadmap]: MVP boundary is the end of Phase 5; Phase 6 opens only after 2 weeks of logged daily use. BLE and public launch are listed under ROADMAP "Later".
- [Phase 02]: 02-01: jvmCommon wired with explicit dependsOn (A4); hierarchy group did not reach androidMain
- [Phase 02]: 02-01: Expectation gains optional streamSha256 so commit checks read-back SHA == stream SHA (D-13)
- [Phase 02]: 02-01: slf4j-api 2.0.20 allowed by a version-pinned Licensee allowDependency (MIT, unmapped URL)
- [Phase 02]: 02-01: CI gate pending — phase PR full lane must run on a head containing 0545639
- [Phase 02]: 02-02: activeLanguage draws only the boundary; the hover/focus wash is the M3 indication on the same interactionSource (no double wash)
- [Phase 02]: 02-02: deriveVaultState maps RUNNING+RESOLVING/unset to Downloading and RUNNING+COMMITTING to Verifying; DONE/unknown job = no job
- [Phase 02]: 02-03: refreshAfter401 re-reads PLAUD_GRANT under one mutex; rotated grant persisted before use; lost reply retried once with the same refresh token; invalid_grant keeps the grant and sets NeedsReconnect
- [Phase 02]: 02-03: callback consumes pending on first read; state (constant-time) checked before error/code; 4xx at code exchange = Rejected(EXCHANGE_REFUSED)
- [Phase 02]: 02-04: no-delete scan uses git :(glob) pathspecs and also bans case-insensitive DELETE/DROP, REPLACE (bypasses delete triggers), Files.move, moveTo, overwrite=true
- [Phase 02]: 02-04: recursive_triggers not enabled (per-connection); REPLACE bypass closed by the scan
- [Phase 02]: 02-04: a 416 whose total equals the kept partial verifies the partial instead of re-downloading
- [Phase 02]: 02-04: enqueue re-queues DONE jobs of not-safe recordings so startup-check losses re-download
- [Phase 02]: 02-04: auth loss parks downloads WAITING_REMOTE with errorKind AUTH
- [Phase 02]: 02-04: a lost recording is never rebound to different bytes (Failed VERIFY_FAILED)
- [Phase 02]: 02-05: D-21 packaged spike GO 8/8; Ogg routes by codec (OpusHead to Concentus, Vorbis and all others to AudioToolbox via JNA)
- [Phase 02]: 02-05: packaging must use a Temurin JDK; a Homebrew-JDK jlink image links /opt/homebrew dylibs
- [Phase 02]: 02-06: RefuseReason TOO_LARGE uses the UI-SPEC storage line (also disk-full staging writes); batch-cap copy flagged for 02-14
- [Phase 02]: 02-06: AudioSniffer.STORED_EXTS is the single stored-ext list; VaultVerify page-checks any Ogg and names other formats by sniff (WINDOWS #1 fixed)
- [Phase 02]: 02-06: ImportSource gains optional sizeBytes (provider size); import id file:<sha> + insertIgnore decides races; re-import of a lost blob restores it
- [Phase 02]: 02-07: provider keys refuse internal whitespace or >512 chars before storage (SaveResult.MALFORMED); new inline copy awaits operator approval
- [Phase 02]: 02-07: key test is prepareGet(constant URL).execute{status}; body never read; Anthropic GET /v1/models with no query
- [Phase 02]: 02-07: SecretStore Unavailable always renders Keychain locked, Corrupt renders No key
- [Phase 02]: 02-08: KeyTestResult splits 429/5xx (RATE_LIMITED/PROVIDER_ERROR), both still statusKind UNREACHABLE; KeyStatus carries the result for the Test line (WINDOWS #4 fixed)
- [Phase 02]: 02-08: LibraryController.importResults emits commonMain ImportNotice and play(id, player); the shell owns the one Player
- [Phase 02]: 02-09: Android playback is service-owned (Media3 MediaSessionService + ExoPlayer); AndroidPlayer(context) is a disposable MediaController, AndroidDecodeCheck() is headless MediaExtractor+MediaCodec; codec routing proven on device via trackMime/lastMime
- [Phase 02]: 02-20: SettingsController takes plaudAuth as PlaudTokenManager (disconnect lives only there); same C-13 position
- [Phase 02]: 02-20: destructive confirms go only through AppTheme.ConfirmDialog (safe button focused on open); ConfirmDialogFocusTest pins the census
- [Phase 02]: 02-20: controller state types holding user data redact title/name in toString (T-12)
- [Phase 02]: 02-10: sync guards decide on a pre-list known-set snapshot and apply in one write transaction; INCOMPLETE page held in memory (no v1 column)
- [Phase 02]: 02-10: Plaud folder mirror runs only after an applied list; a user's move (folderHlc) always wins; mirror failure is non-fatal (lastErrorKind)
- [Phase 02]: 02-13: folder column uses M3 adaptive V2 window size classes (V1 has no 1200dp class)
- [Phase 02]: 02-13: a soft-deleted folder's recordings read as Unfiled; folderId is never rewritten, Undo is one UPDATE
- [Phase 02]: 02-14: LibraryController.importResults is a Channel(8, DROP_OLDEST) read as a Flow so a notice posted before the library shows (cold-start share) still reaches its snackbar
- [Phase 02]: 02-14: host refusals (own-app/non-content URIs, files past the 50 cap) go through LibraryController.import(sources, refused) into the same batch snackbar; batch-cap copy left to the operator (WINDOWS #19)
- [Phase 02]: 02-15: Mac DriveAuth is built by the host before the graph; HttpClients.create() keeps the OkHttp engine inside :shared (C-02)
- [Phase 02]: 02-15: PlatformServices.isMac (DesktopPlatform true) replaces the os.name check; KEYCHAIN_LOCKED keys off it
- [Phase 02]: 02-15: D-18 spike output lives at ~/<APP_NAME>-private/phase2/drive-spike.txt, not $TMPDIR (operator Terminal and agent shell differ)
- [Phase 02]: 02-15: DriveAuth gains restore() (offline grant-presence read, default no-op) so the Drive row is right after a restart
- [Phase 02]: 02-15: D-18 spike measured DRIVE-BUILD: FALLBACK (a/b NOT-VISIBLE, c READABLE); 02-17 builds Picker import, no auto-scanned inbox
- [Phase 02]: 02-15: D-19 NOT met — OAuth consent screen still Testing (7-day refresh tokens), WINDOWS #30; operator to publish In production
- [Phase 02]: 02-17: DRIVE-BUILD FALLBACK built — Import from Drive (Picker, both platforms) + Mac watched Drive-for-desktop folder; no inbox-folder scan (O-1 untouched)
- [Phase 02]: 02-17: unsettled picked Drive files are retried from the drive_inbox_item ledger on every wake while Drive is connected (a pick is never listed again)
- [Phase 02]: 02-21: Plaud folder mirror retired (D-23 amendment, WINDOWS #40) — sync writes no folder; legacy PLAUD rows stay read-only and untouched
- [Phase 02]: 02-21: WINDOWS #35 reshaped-server probe RETIRED, not kept bounded — real calls' shape and redacted error_text lines are the lasting diagnosis
- [Phase 02]: 02-22: Plaud downloads resolve through get_file presigned_url (id echo, null/empty = not ready); duration verified in either unit with FACT PLAUD duration_unit / audio container recorded; WINDOWS #41 open until live fact
- [Phase 02]: 02-23: sync lists through list_files{page, page_size:50}; the list ends only on a page shorter than the ECHOED page_size (clamp case 20,20,5 proven by a red test and a mutation check)
- [Phase 02]: 02-23: paging guards page-overflow, page-echo, page-repeat, page-cap (MAX_LIST_PAGES=500) end the sync INCOMPLETE with their own reason; ids dedupe across pages; O-2 list_total = distinct ids
- [Phase 02]: 02-23: list times accept ISO-8601 with Z/offset or 13/10-digit epoch strings; zone-less is format:<field>; recordedAt = min(start_at, created_at); list duration not stored (WINDOWS #41)
- [Phase 02]: 02-24: PlaudTool is exactly get_current_user, list_files, get_file, get_note, get_transcript (D-14 amendment); SCHEMA_MAJOR deleted; WINDOWS #39 fixed, #35/#38/#41 open
- [Phase 03]: 03-01: schema v2 ships by AutoMigration(1, 2), which only creates; the six tables match C-02 column for column
- [Phase 03]: 03-01: ledger statements name the states they may leave; markFailed never changes a LOST row, a late answer still turns it DONE
- [Phase 03]: 03-01: JobRunner.kinds is the one source of a lane's kinds; due, nextWakeAt, runNow and unblockIfSpace take it
- [Phase 03]: 03-01: CI gate pending: push, draft PR and the CI verdict are the orchestrator's
- [Phase 03]: 03-41: provider_request.recordingId names the recording whose job sent the request; its cost is the sum over the rows that name it (2.json re-exported, still version 2)
- [Phase 03]: 03-41: ProviderRequestDao.open is the only statement that adds a ledger row and writes UPLOADING itself; oneWayIn fails when a second way in appears

### Pending Todos

None yet.

### Blockers/Concerns

- [Init]: Five PROJECT.md charter calls (name, personal-first, BYOK, languages, platforms) were council-decided in autonomous mode and await operator OK.
- [Phase 1]: (resolved) The official route works with an own DCR client (G1 GO).
- [Phase 1]: Note the Plaud firmware version before updating; firmware updates are allowed (cloud route does not depend on firmware; optional BLE route may break, accepted).
- [Phase 1]: Toolchain missing on this Mac (no JDK, no Android SDK packages); Phase 1 installs temurin@21, platforms;android-36, build-tools;36.0.0.
- [Phase 2]: UNVERIFIED: the Drive inbox folder may not see user-uploaded files under `drive.file`; check before planning (Picker fallback).
- 02-11 Task 3 (checkpoint:human-action): operator runs the packaged Mac app against the real Plaud account; steps in 02-11-PARTIAL.md; resume signal 'mac-run done'

### Quick Tasks Completed

| # | Description | Date | Commit | Directory |
|---|-------------|------|--------|-----------|
| 261202-ewp | Rename product Holo to Markora in forward-facing names (D-36) | 2026-12-02 | fb3c02c | [261202-ewp-rename-product-holo-to-markora-in-forwar](./quick/261202-ewp-rename-product-holo-to-markora-in-forwar/) |
| 261207-0gm | Open auth and picker URLs in Google Chrome first, default browser as fallback (operator 2026-12-07; WINDOWS #43) | 2026-12-07 | 0c4a534 | [261207-0gm-chrome-first-auth-browser-on-macos](./quick/261207-0gm-chrome-first-auth-browser-on-macos/) |

### Daily-Use Log (Phase 5 gate)

Not started. Phase 6 opens after 14 logged days of daily use.

## Deferred Items

Items acknowledged and deferred at milestone close, most recent first:

| Category | Item | Status | Deferred At | Milestone |
|----------|------|--------|-------------|-----------|
| *(none)* | | | | |

## Session Continuity

Last session: 2027-01-01T12:19:03.000Z
Stopped at: Phase 3, before 03-24 Task 2 (the operator's session). See "Current Position".
Resume file: None
