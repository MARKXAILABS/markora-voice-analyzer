# Phase 2 (Vault and Import) — shared architect brief

POSTURE: single user, personal-first (operator's Samsung Galaxy Z Fold8 Ultra on Android 16/API 37 + MacBook Pro M5 Pro, macOS), public launch later · privacy: audio, transcripts and tokens stay on the user's devices and own Drive, nothing on MarkX servers, keys only in Android Keystore / macOS Keychain · stack locks: Kotlin 2.4.21 KMP, Compose Multiplatform 1.13.0, Room 3.0.3 on BundledSQLiteDriver (sqlite 2.7.1), Ktor 3.6.2 (OkHttp), kotlinx.serialization, minSdk 26 / targetSdk 37, app id com.markxailabs.markora, APP_NAME config value (never hard-code the product name). Bound by the operator's Permanence Rule: choose what stays correct for later phases (Drive sync in 5/8, search in 6, two-device sync in 8), even if harder; never the merely-sufficient shortcut.

READ FIRST (repo root <repo>; read narrowly with grep/line ranges):
  - .planning/ROADMAP.md (Phase 2 section, lines ~98-114; skim Phases 3, 5, 8 for what depends on this)
  - .planning/REQUIREMENTS.md (SYNC-01, SYNC-02, SYNC-04, SYNC-05, SET-01, UI-02)
  - .planning/PROJECT.md, CLAUDE.md (stack + constraints)
  - .planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md (decisions D-01, D-17, D-18, D-25, D-26, D-27, D-31)
  - .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md (Plaud official MCP route facts), G4-spikes.md (import + player spikes, S1 NO-GO)
  - .planning/research/ARCHITECTURE.md (Pattern 1 job table, Pattern 5 sync, Data Model sketch, Background Processing, Anti-Patterns), STACK.md, PITFALLS.md
  - .planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md and 01-REVIEW-FIX.md (WR-03 fsync/verify, WR-04 content:// only, WR-05 ViewModel import)
  - Source: androidApp/src/main/kotlin/com/markxailabs/markora/{ImportCopier.kt,MainActivity.kt}, androidApp/src/main/AndroidManifest.xml, desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/{DropImport.kt,Main.kt,player/*.kt}, shared/src/commonMain/kotlin/com/markxailabs/markora/{App.kt,ConsentScreen.kt,spike/SpikeDatabase.kt}, tools/plaud-probe/probe.py (reference MCP client in Python: DCR, PKCE, JSON-RPC calls, paging), gradle/libs.versions.toml, */build.gradle.kts

LOCKED (do not relitigate):
  - Ingest = official Plaud MCP server via Markora's OWN dynamically registered public client (POST https://mcp.plaud.ai/register, token_endpoint_auth_method=none, PKCE S256), MCP over POST https://mcp.plaud.ai/mcp — P1 D-01, G1 GO. Never Plaud's partner SDK, never @plaud-ai's client id. Riffado (AGPL) is never copied; @plaud-ai code unlicensed: read-only reference.
  - Manual import always ships; Android share target is content:// only (WR-04 fix); imports fsync before rename and re-verify an existing hash-named copy (WR-03 fix).
  - No delete path for audio, ever (Init decision, STATE.md); enforced by an automated check from Phase 2.
  - Google Drive scope is drive.file only; drive / drive.readonly are restricted and rejected (STACK.md §5).
  - Secrets never in SQLite, files, logs, git or backups; Keystore/Keychain only (P1 D-31, STACK).
  - Mac Opus playback = Concentus 1.0.2 (BSD) + own Ogg reader + Sonic.java for speed (P1 D-25, spike GO). ComposeMediaPlayer no-go.
  - Claude calls (later phases) use a thin Ktor Messages client: the Anthropic Java SDK is NO-GO on Android (S1). STT default Deepgram Nova-3 C2 (Phase 3).
  - Room 3 + BundledSQLiteDriver + FTS5 trigram (P1 D-24 GO). UUIDv7 ids are the research recommendation.
  - Phase 2 does not build transcription (Phase 3), Drive backup/restore (Phase 5), two-device sync (Phase 8). It must not paint them into a corner.

VERIFIED FACTS (ground truth; I measured or read these — re-verify anything you lean on):
  - Plaud MCP tools exposed (G1-ingest.md:44): batch_read, get_changes, get_current_user, get_file, get_node, get_note, get_recording, get_recording_status, get_transcript, get_workflow, list_files, list_folder, list_recordings, read_content, search_files, search_recordings. ALL READ-ONLY: there is no delete/write tool.
  - Token scopes granted: file-audio file-notes file-sources files-all; refresh tokens rotate (G1:39,42, refresh_rotates: yes). Custom-scheme redirect registration accepted (201) (G1:41). Revocation endpoint exists (G1:16).
  - list_recordings pages with cursor fields next/next_cursor, schema_version field present; timestamps created_at_ms/updated_at_ms epoch ms (G1:53-54). get_changes is exposed but was never called.
  - Audio = Ogg/Opus, ~15.36 MB per hour; download is a presigned S3 URL (s3-accelerate, ap-southeast-1) valid 3600 s; re-download is byte-identical; Plaud returns NO checksum (G1:56-87). No rate-limit headers seen.
  - Recordings also carry Plaud-made TRANSCRIPT, POLISHED_TRANSCRIPT, SUMMARY, OUTLINE, MARK_MEMO content types (G1:55,67).
  - API listed 9 recordings, operator attests 10 in the app; cause unknown (G1:52, ATTESTED app_recording_count: 10, note after line ~95). Phase 2 SC-1 must reconcile.
  - Account region ap-southeast-1; sign-in Google; plan starter; firmware V1.8.1 (G1:47, ATTESTED lines).
  - Android manifest has android:allowBackup="false" (AndroidManifest.xml:8). Import currently lives in a ViewModel (WR-05).
  - Google drive.file: per-file access; "files you open with an app or that the user shares with an app while using the Google Picker API or the app's file picker" (developers.google.com/workspace/drive/api/guides/api-specific-auth, Non-sensitive scopes). For desktop & mobile apps the Picker opens in the system browser via OAuth `trigger_onepick=true` and permits drive.file only (picker/guides/overview, comparison table). Whether files the USER uploads into an APP-CREATED folder are visible under drive.file is NOT stated in the docs — UNVERIFIED (my prior: not visible). External-type OAuth apps left in "Testing" get 7-day refresh tokens (STACK §5).
  - Phase 1 dev keys live in macOS Keychain items `markora-deepgram`, `markora-anthropic` (account $USER).

GRAY AREAS: see .planning/phases/02-vault-and-import/_discuss/gray-areas.md — copy D-NN numbering exactly.

OUTPUT (each architect): for each D-NN in your slice — **Selected:** / **Rationale:** (cite file:line or doc URL) / **Claude's discretion:** (what the planner may decide). Then: T-NN trust contracts (interfaces/invariants other plans must honour), canonical refs, open questions (only ones a governing doc does not already answer). Write the FULL resolution to your scratch path; return only a compact summary (one line per D-NN: id — choice). Do NOT write CONTEXT.md. Do NOT edit any repo file other than your scratch path. Never read the macOS Keychain, ~/Markora-private, or print secrets.

STYLE: opinionated, concrete, cite file:line. Never state a line number or behaviour you did not read. Where you differ from the spine, be decisive — do not soften toward a consensus. Keep each tool call short (< ~4 min); no long polling.
