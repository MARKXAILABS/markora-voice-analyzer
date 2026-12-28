# Phase 2 gray areas (stable numbering — every agent and 02-CONTEXT.md uses these D-NN)

| Category | # | Gray area | Why it matters |
|---|---|---|---|
| Plaud sync | D-01 | Plaud account connect per device: one DCR client per install vs shared; redirect (Android loopback vs custom scheme — server accepted a custom scheme, 201); single account v1; region (ap-southeast-1) vs global mcp.plaud.ai | Refresh tokens rotate with replay detection, so Mac and Android cannot share a grant (P1 D-01) |
| Plaud sync | D-02 | Token lifecycle: storage, refresh-rotation races (two coroutines refreshing), revocation, what the user sees when refresh fails | A lost rotation = silent sync death |
| Plaud sync | D-03 | Kotlin MCP client: Ktor JSON-RPC over streamable HTTP, protocol 2025-06-18, which tools (list_recordings paging, get_recording, get_changes, get_recording_status), schema_version handling | The only ingest path; Plaud can change the server |
| Plaud sync | D-04 | Sync triggers: app open, periodic (WorkManager / Mac timer), manual refresh; background limits; Mac app-closed behaviour | SC-1 "appear with no manual file handling" |
| Plaud sync | D-05 | Incremental strategy: get_changes cursor vs full list diff each time; watermark storage; recovering from a lost cursor | Missed recordings are the core-value failure |
| Plaud sync | D-06 | Count reconciliation and the zero-recordings alert (SC-1, SYNC-05): what is counted, the unexplained 9-vs-10 API/app gap, alert UX and thresholds | SC-1 demands counts match; G1 already shows a mismatch |
| Plaud sync | D-07 | Download pipeline: presigned S3 URL (1 h), resume/range, temp + fsync + rename, SHA-256, retry/backoff, Wi-Fi-only/metered policy, URL expiry mid-download | "Interrupted download never marked safe" |
| Plaud sync | D-08 | Plaud-generated artifacts (TRANSCRIPT, SUMMARY, OUTLINE, MARK_MEMO exist): fetch and store now, later, or never | Free data vs scope creep; affects schema |
| Plaud sync | D-09 | Recording identity and dedupe: (sourceKind, sourceId) unique + audioHash; same audio via Plaud and manual import; re-download identical | Duplicates or silent merges |
| Plaud sync | D-10 | Metadata mapping: title, recordedAt (created_at_ms), duration, Plaud folders (list_folder) to local folders; updates when renamed in Plaud | Library correctness |
| Plaud sync | D-11 | v4 web fallback: build behind PlaudSource now, stub it, or drop (G1 GO); plaud-probe deletion timing (P1 D-27) | Interface shape vs YAGNI |
| Vault | D-12 | Vault layout: app-private paths per platform (Mac Application Support?), content-addressed names, keep original bytes (no transcode), disk-full behaviour (no eviction before Drive in Phase 5) | Audio is the irreplaceable asset |
| Vault | D-13 | "Safe" state machine and display: states (discovered/downloading/verifying/safe/failed), what the hash is checked against (Plaud gives no hash: recompute; re-download compare?), non-hue state channel | SC-3; measured-interface rule |
| Vault | D-14 | Automated no-delete check (SC-3): static scan (which APIs/patterns), architectural (VaultStore has no delete), Plaud tools are all read-only, CI gate, how it is proven red | SC-3 requires an automated proof |
| Vault | D-15 | Room 3 schema v1: Recording, AudioBlob, Folder, SourceAccount, SyncState, Job; UUIDv7; HLC/updatedHlc now or Phase 8; migration policy (exported schemas, auto-migration tests) | Every later phase builds on it |
| Import | D-16 | Format acceptance: m4a/mp3/wav/ogg/opus by magic-byte sniff vs MIME/extension; duration probe at import on both platforms; reject behaviour | SC-2 format list |
| Import | D-17 | Import entry points: Android share (single + ACTION_SEND_MULTIPLE, content:// only per WR-04), Android in-app SAF picker?, Mac drag-drop + file menu picker; large-file streaming | SC-2 |
| Import | D-18 | Google Drive inbox under drive.file: user-uploaded files in an app-created folder are likely NOT visible (per-file scope; folder inheritance unverified). Options: Drive Picker (system browser, trigger_onepick, drive.file only), app-created folder + per-file grant, drive.readonly (restricted — rejected per STACK). Never delete from Drive; mark processed how? | SC-2 names it; pulls Drive OAuth forward from Phase 5 |
| Import | D-19 | Drive OAuth in Phase 2: Android AuthorizationClient vs Mac loopback PKCE; OAuth consent screen "In production" (7-day refresh in Testing); shared with Phase 5 backup | Token expiry trap |
| Playback | D-20 | Android playback: Media3 ExoPlayer for all five formats; background playback/media session now or Phase 3 | SC-2 "plays back" |
| Playback | D-21 | Mac playback of non-Opus formats: Concentus covers Opus only; mp3/m4a(AAC)/wav need decoders with permissive licences (JLayer is LGPL; AAC has no obvious pure-Java permissive decoder; AVFoundation via JNA? bundled ffmpeg?) | Highest technical risk on SC-2 |
| Playback | D-22 | Player scope in Phase 2: play/pause/seek/1x–2x only, shared Compose player surface over two engines; UI-01 sync is Phase 3 | Avoid building Phase 3 early |
| Library UI | D-23 | Folder model: local folders vs mirrored Plaud folders; one folder per recording; nesting; folder of manual imports | UI-02 |
| Library UI | D-24 | Timeline/calendar view, sort and filter fields (date, duration, source, safe state, folder) and their defaults | UI-02 / SC-4 |
| Library UI | D-25 | Navigation shell and adaptive layout: Fold cover vs inner screen, Mac window; list-detail; Material 3 adaptive | One codebase, two form factors |
| Settings | D-26 | SecretStore expect/actual: Android Keystore (+Tink/EncryptedFile?) vs Mac Keychain via JNA; item names (markora-deepgram/markora-anthropic match the dev Keychain items?); excluded from backups (allowBackup=false now; data-extraction rules for Android 12+ device-to-device) | SC-5 "never in DB or backup" |
| Settings | D-27 | Which providers get key entry in Phase 2 (Deepgram, Anthropic, Voyage, others) and the one-tap test per provider: a zero-cost endpoint for each | SC-5; no spend |
| Settings | D-28 | Plaud and Drive tokens in SecretStore; key change/removal UX; what a failed test shows | SC-5 |
| Architecture | D-29 | Module/source-set split: commonMain vs jvmCommon vs androidMain/jvmMain for sync, vault, DB, player, secrets; DI approach (manual vs Koin); Navigation/ViewModel libs | Shapes every later phase |
| Architecture | D-30 | Background execution: Android WorkManager + foreground service (dataSync type, Android 14+ rules) for long downloads; Mac in-process scheduler; crash/restart resumption via a durable job table | Downloads of 15 MB/h audio, hours long |
| Architecture | D-31 | Test strategy: fake Plaud MCP server (Ktor MockEngine) and fake S3; Compose UI tests; which SCs need device evidence; real-account smoke run by the operator | CI has no Plaud account |
| Architecture | D-32 | Spike retirement and evolution: SpikeDatabase -> real DB, ImportCopier/DropImport -> VaultStore, consent screen kept, plaud-probe deleted when PlaudSource lands | P1 D-27 |
