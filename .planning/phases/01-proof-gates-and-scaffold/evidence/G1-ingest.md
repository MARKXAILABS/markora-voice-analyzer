VERDICT: GO — official MCP route (own DCR client) downloads audio; see facts

### plaud-probe metadata-only
- utc: 2026-12-01T22:33:05Z
- probe: tools/plaud-probe/probe.py sha256=cdb73b62481e257077f40bfd7c9f0234998625ec6e01b0421ea0e5c90a90d56d
- argv: --metadata-only --evidence .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
- git: 3b6ebbd

FACT metadata.authorization_server.issuer: https://mcp.plaud.ai/
FACT metadata.authorization_server.authorization_endpoint: https://mcp.plaud.ai/authorize
FACT metadata.authorization_server.response_types_supported: ["code"]
FACT metadata.authorization_server.code_challenge_methods_supported: ["S256"]
FACT metadata.authorization_server.token_endpoint: https://mcp.plaud.ai/token
FACT metadata.authorization_server.token_endpoint_auth_methods_supported: ["client_secret_basic","client_secret_post","none"]
FACT metadata.authorization_server.grant_types_supported: ["authorization_code","refresh_token"]
FACT metadata.authorization_server.revocation_endpoint: https://mcp.plaud.ai/revoke
FACT metadata.authorization_server.revocation_endpoint_auth_methods_supported: ["client_secret_post"]
FACT metadata.authorization_server.registration_endpoint: https://mcp.plaud.ai/register
FACT metadata.protected_resource.resource: https://mcp.plaud.ai/mcp
FACT metadata.protected_resource.authorization_servers: ["https://mcp.plaud.ai/"]
FACT metadata.protected_resource.resource_name: Plaud MCP Server
FACT metadata.protected_resource.bearer_methods_supported: ["header"]
FACT metadata.health: HTTP 200 {"status":"ok","build_id":"5fe4062","version":"0.3.14","uptime_s":139560,"config":{"has_client_id":true,"has_client_secret":true,"callback_url":"https://mcp.plaud.ai/auth/callback","server_url":"https

### plaud-probe official
- utc: 2026-12-02T06:34:58Z
- probe: tools/plaud-probe/probe.py sha256=46b459edcd9f02d79ad7b001efad8c2ff2b75c87c33346f09e2e48ff89b8820d
- argv: --evidence .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md
- git: 32fc3d3

ROUTE-VERDICT official: WORKS — all eight D-02 conditions true
FACT cond.client_id_issued: true
FACT cond.scope_file_audio: true
FACT cond.list_nonempty: true
FACT cond.audio_downloaded: true
FACT cond.sha256_recorded: true
FACT cond.ffprobe_decodes: true
FACT cond.duration_match: true
FACT cond.refresh_rotation: true
FACT client_id_issued: yes (length 107)
FACT custom_scheme_redirect: accepted 201
FACT token.scope_granted: file-audio file-notes file-sources files-all
FACT mcp.protocol_version: 2025-06-18
FACT mcp.tools: batch_read,get_changes,get_current_user,get_file,get_node,get_note,get_recording,get_recording_status,get_transcript,get_workflow,list_files,list_folder,list_recordings,read_content,search_files,search_recordings
FACT incremental: get_changes exposed (not called)
FACT get_recording_status: exposed
FACT account.region_host: ap-southeast-1
FACT account.version: not exposed
FACT account.email: not exposed
FACT account.user_h8: 21708c94
FACT account.fields: authorization,id,member_id,region,scope,workspace_id,workspace_type
FACT recordings.api_count: 9
FACT paging: cursor_field=next,next_cursor; fields=coverage,next,next_cursor,recordings,schema_version,sources; pages_read=1
FACT timestamps.tz: created_at_ms=epoch-number, updated_at_ms=epoch-number
FACT recording[1].content_types: AUDIO,MARK_MEMO,OUTLINE,POLISHED_TRANSCRIPT,SUMMARY,TRANSCRIPT
FACT recording[1].audio: sha256=bd30a66e545a51e74373f17f0ff4ee357bc3282113e4ddea2108e388d58c71f2
FACT recording[1].file_id_h8: 34f1ffa9
FACT recording[1].bytes: 14504960
FACT recording[1].content_type: AUDIO
FACT recording[1].file_type: REC
FACT recording[1].codec: opus
FACT recording[1].container: ogg
FACT recording[1].duration_api_s: 3399.500
FACT recording[1].duration_ffprobe_s: 3399.500
FACT recording[1].duration_match: true
FACT recording[1].route: official
FACT recording[2].content_types: AUDIO,OUTLINE,POLISHED_TRANSCRIPT,SUMMARY,TRANSCRIPT
FACT recording[2].audio: sha256=8f9a1d2cd8847530970021b71c9c0f879a3a622c1cefad27a88aeafd29d5bf9c
FACT recording[2].file_id_h8: ceb832c8
FACT recording[2].bytes: 1044992
FACT recording[2].content_type: AUDIO
FACT recording[2].file_type: REC
FACT recording[2].codec: opus
FACT recording[2].container: ogg
FACT recording[2].duration_api_s: 244.820
FACT recording[2].duration_ffprobe_s: 244.820
FACT recording[2].duration_match: true
FACT recording[2].route: official
FACT highlights: none found in list_recordings or get_recording
FACT audio.mb_per_hour: 15.36 (2 recordings, MB = 10^6 bytes)
FACT presigned.lifetime_s: 3600
FACT presigned.host: apse1-prod-plaud-content-storage.s3-accelerate.amazonaws.com
FACT redownload.identical: yes (same sha256)
FACT refresh_rotates: yes
FACT ratelimit_headers: none seen
FACT firmware: not read (BLE deferred; operator reads the Plaud app About screen)
ATTESTED sign_in_type: Google
ATTESTED plan: starter
ATTESTED app_recording_count: 10
ATTESTED highlight_test_recording_present: yes
ATTESTED firmware_version: V1.8.1
ATTESTED phone_signed_in_before: yes
ATTESTED phone_signed_in_after: yes

### 01-09 Task 3 note (Claude, 2026-12-02; not probe output, no fix applied)
- NOTE count: `FACT recordings.api_count` (exact: one page, no next cursor) differs from `ATTESTED app_recording_count`. Operator statement, relayed by the orchestrator verbatim: "the operator made an 11th recording WHILE the probe was running, after the probe had listed recordings at sign-in time; they answered 10 because that matched the list at that moment." The operator also stated the app list was 7 own recordings plus 3 Plaud sample recordings that shipped with the app.
- NOTE what the evidence shows: the in-run recording was made after the list call, so it is in neither count and does not explain the difference. The probe records no per-recording origin, so this file does not show whether the Plaud sample recordings are in the API list. Cause of the difference: MEASUREMENT UNAVAILABLE — needs a re-list that marks each item as Plaud sample or own recording, or the operator matching the app list against the API list item by item.
### fallback not needed
- utc: 2026-12-02T06:45:03Z
- git: ecb958d

$ grep -m1 ^ROUTE-VERDICT official: WORKS .planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md

```text
ROUTE-VERDICT official: WORKS — all eight D-02 conditions true
```
exit=0

FALLBACK: not run — official route works
