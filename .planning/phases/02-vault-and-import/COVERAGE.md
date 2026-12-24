# API Coverage — Phase 2 (Vault and Import)

> Full coverage by default. Opt-outs are explicit, reasoned decisions. Detector run 2026-12-05 over all 20 plans and the ROADMAP phase section: `detected: true` (signals: MCP connect, OAuth connect, API surface). Four external services are in scope. Each is decided from its own full-coverage baseline; no opt-out carries over from one service to another.

## Plaud MCP (`mcp.plaud.ai`) — tool surface

Source of the surface: the real `tools/list` captured in Phase 1 (`01-proof-gates-and-scaffold/evidence/G1-ingest.md`, the `FACT mcp.tools` line, 16 read tools), plus the server's write tools named in the C-16 ban list (disabled server-side, never named in production code).

| capability | decision | reason |
|---|---|---|
| initialize (MCP session, `Mcp-Session-Id`) | INTEGRATE | 02-01 tracer; 02-10 SSE replies |
| get_current_user | INTEGRATE | account identity and DIFFERENT_ACCOUNT guard (02-01, 02-03, D-09) |
| list_recordings | INTEGRATE | full paged listing on every sync (02-01, 02-10, D-05) |
| get_recording (`include_downloads`) | INTEGRATE | resolves the presigned audio URL per download (02-01, 02-04, D-07) |
| list_folder | INTEGRATE | read-only Plaud folder mirror (02-10, D-23) |
| get_changes | OPT-OUT | not built in Phase 2 per D-05: full listing is the completeness proof; O-3 is recorded as a declared non-measurement (02-16); upgrade path above 20 pages is noted in CONTEXT |
| read_content | OPT-OUT | Plaud's own transcripts, summaries, outlines and memos are not fetched per D-08; only `plaudContentTypes` is stored; Phase 3 or 4 revisits |
| get_transcript | OPT-OUT | same as read_content: Plaud artifacts deferred by D-08 to Phase 3 or 4 |
| get_note | OPT-OUT | same as read_content: Plaud artifacts deferred by D-08 to Phase 3 or 4 |
| batch_read | OPT-OUT | reads Plaud content artifacts in bulk; deferred by D-08 to Phase 3 or 4 |
| get_file | OPT-OUT | duplicates get_recording for the audio path the vault needs; one resolver keeps the read-only tool enum minimal (C-08) |
| get_node | OPT-OUT | node tree is only needed for write-side folder edits, which are banned (D-14, C-16); list_folder covers the read-only mirror |
| list_files | OPT-OUT | duplicates list_recordings; one listing source keeps the completeness diff single-sourced (D-05) |
| search_files | OPT-OUT | local search is the product's own feature (Phase 6 FTS5 + vectors); remote search adds nothing to import |
| search_recordings | OPT-OUT | same as search_files: search is local-first in Phase 6 |
| get_recording_status | OPT-OUT | upload/processing status is covered by `download_available` on get_recording (NotReady retry, 02-04) |
| get_workflow | OPT-OUT | Plaud's AI workflow configuration is out of scope; the app runs its own pipeline (Phase 3 and 4) |
| tools/list (discovery) | OPT-OUT | not on the hot path: the client calls a fixed read-only enum, and a missing tool maps to `PlaudError.ApiChanged` (C-08) |
| trash_nodes | OPT-OUT | write tool banned: no-delete proof, D-14 and C-16 scan |
| restore_nodes | OPT-OUT | write tool banned: D-14 and C-16 scan |
| rename_node | OPT-OUT | write tool banned: local folders are authoritative, D-23 and C-16 scan |
| move_nodes | OPT-OUT | write tool banned: D-23 and C-16 scan |
| create_folder | OPT-OUT | write tool banned: D-23 and C-16 scan |
| update_content | OPT-OUT | write tool banned: D-14 and C-16 scan |
| trim_recording | OPT-OUT | write tool banned: destructive to source audio, D-14 and C-16 scan |
| create_share_link | OPT-OUT | write tool banned: privacy constraint, nothing leaves the user's devices; C-16 scan |
| revoke_share_link | OPT-OUT | write tool banned: C-16 scan |

## Plaud OAuth and audio storage

| capability | decision | reason |
|---|---|---|
| Plaud OAuth dynamic client registration (`/register`) | INTEGRATE | 02-03, D-01 |
| Plaud OAuth authorize + PKCE S256 | INTEGRATE | 02-03, D-01; Mac loopback (02-11), Android custom tabs (02-12) |
| Plaud OAuth token: code exchange and refresh with rotation | INTEGRATE | 02-03, D-02, replay detection |
| Plaud OAuth revoke | INTEGRATE | `PlaudTokenManager.disconnect` (02-03) behind the Settings "Disconnect Plaud" action (02-20), D-02 |
| Presigned S3 audio GET with `Range` resume | INTEGRATE | 02-04 download pipeline, ETag and Range facts O-5 (02-10) |

## Google Drive v3 and Google OAuth (`drive.file` only)

| capability | decision | reason |
|---|---|---|
| Google OAuth authorize (Mac loopback + PKCE; Android AuthorizationClient) | INTEGRATE | 02-15 Mac, 02-17 Android, D-19 |
| Google OAuth token exchange and refresh | INTEGRATE | 02-15, D-19 |
| Google OAuth revoke | INTEGRATE | Settings disconnect (02-15, 02-17, D-19) |
| Google Picker inside the OAuth flow | INTEGRATE | `DriveAuth.pick` grants per-file access under drive.file (02-15 spike, 02-17, D-18) |
| files.list | INTEGRATE | inbox candidates (02-17) |
| files.get metadata (`md5Checksum`, `size`, `mimeType`) | INTEGRATE | ledger and MD5 verify (02-17) |
| files.get `alt=media` | INTEGRATE | download into staging (02-17) |
| files.create (folder only) | INTEGRATE | the one write in Phase 2: the app Inbox folder when DRIVE-BUILD is INBOX (02-15, 02-17) |
| files.create upload (simple, multipart, resumable) | OPT-OUT | Drive backup of the vault is a later phase; Phase 2 only reads from Drive |
| files.update | OPT-OUT | nothing is written back to Drive; "processed" lives in the local ledger (C-14) |
| files.delete | OPT-OUT | banned by the no-delete proof (D-14, C-16 scan) |
| files.emptyTrash | OPT-OUT | banned by the no-delete proof (D-14, C-16 scan) |
| files.copy | OPT-OUT | not needed: imports copy bytes into the local vault, never inside Drive |
| files.export | OPT-OUT | Google-native documents are rejected as NOT_AUDIO without download (C-14) |
| files.generateIds | OPT-OUT | not needed: no uploads in Phase 2 |
| files.watch and channels.stop | OPT-OUT | push notifications need a public HTTPS receiver; the privacy constraint forbids a server; the inbox polls on sync |
| changes.getStartPageToken, changes.list, changes.watch | OPT-OUT | the inbox folder is small and fully listed each pass (same completeness rule as D-05); add if listing cost grows |
| permissions (create, list, update, delete) | OPT-OUT | sharing is out of scope and would breach the privacy constraint |
| comments and replies | OPT-OUT | not needed for audio import |
| revisions | OPT-OUT | not needed: the MD5 change rule handles a replaced file (C-14) |
| drives (shared drives) | OPT-OUT | personal use only in v1; shared drives are not in the operator's flow |
| about.get | OPT-OUT | the account e-mail comes from the token response; storage quota is not shown in Phase 2 |
| scopes `drive`, `drive.readonly`, `drive.metadata*` | OPT-OUT | restricted scopes need a security assessment; banned strings in main source (C-14, C-16) |

## Deepgram (key test only in Phase 2)

| capability | decision | reason |
|---|---|---|
| GET /v1/projects (key test) | INTEGRATE | Settings "Test key", 403 maps to "Limited key" (02-07, SET-01, Q-7) |
| POST /v1/listen (pre-recorded transcription) | OPT-OUT | transcription is Phase 3 |
| live streaming /v1/listen (WebSocket) | OPT-OUT | the app transcribes files, not live audio |
| keys management (/v1/projects/{id}/keys) | OPT-OUT | the user brings their own key; the app never mints or deletes keys |
| usage and balances | OPT-OUT | cost tracking is a later phase |
| models listing | OPT-OUT | model choice belongs to Phase 3's STT bake-off |
| speak (TTS) and read (text intelligence) | OPT-OUT | not part of the product |

## Anthropic (key test only in Phase 2)

| capability | decision | reason |
|---|---|---|
| GET /v1/models (key test) | INTEGRATE | Settings "Test key" (02-07, SET-01) |
| POST /v1/messages | OPT-OUT | summaries and chat are Phase 4 |
| POST /v1/messages/count_tokens | OPT-OUT | token measurement starts with Phase 4 prompts |
| message batches | OPT-OUT | batch summarisation is a later phase |
| files API | OPT-OUT | transcripts are sent inline in Phase 4; no file uploads planned |
