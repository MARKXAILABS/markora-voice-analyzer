# Phase 02 gap: Plaud reshaped its MCP server (WINDOWS #35, #38, #39)

Source: live FACT lines from the operator's Mac build (02-11 run, 2026-12-06). The raw log is `~/Markora-private/phase2/markora-mac-run.log` (outside git). Everything below is shape only: field names and value types, with no values, ids or titles. Debug session: `.planning/debug/plaud-list-tool-error.md`.

## What changed (live, 2026-12-06)

- `FACT PLAUD token scope: file-audio file-notes file-sources files-all`. This matches phase 1, so the grant is not the cause: Plaud changed its server for every client.
- `tools/list` now offers 5 tools, where phase 1 (2026-12-02, G1-ingest) saw 16:
  - `get_current_user`, `list_files`, `get_file`, `get_note`, `get_transcript`
  - Gone: `list_recordings`, `get_recording`, `list_folder`, plus 8 others.
- No tool declares an `outputSchema`. The replies still carry `structuredContent`.

## Live input schemas

- `list_files`: in={date_from:string,date_to:string,page:integer,page_size:integer,query:string,scan_page:integer}
  - `page_size` must be at least 10. Live refusal: Zod `too_small`, minimum 10, inclusive.
- `get_file`: in={file_id!:string}
- `get_note`: in={cursor:string,file_id!:string,limit:integer,note_index:integer}
- `get_transcript`: in={block:string(transaction|outline|transaction_polish|mark_memo),cursor:string,file_id!:string,limit:integer}
- `get_current_user`: in={} (still answers; region ap-southeast-1)

## Live reply shapes (structuredContent)

- `list_files` called with `{}` or `{page=1}`:
  - `{data:[18x{contributed_at:null,created_at:str,duration:int,id:str,is_team_file:bool,name:str,serial_number:null,start_at:str}],page:int,page_size:int,type:str}`
  - There is no cursor, no total and no schema_version. The default page_size is unknown.
- `get_file{file_id}`:
  - `{contributed_at:null,created_at:str,duration:int,id:str,is_team_file:bool,name:str,note_list:[1x{availability:str,content_id:str,data_content:str,data_error_code:int,data_id:str,data_link:str,data_path:str,data_tab_name:str,data_title:str,data_type:str,file_id:str,processing_state:str,version_ms:str}],presigned_url:str,serial_number:null,source_list:[3x{availability:str,content_id:str,data_content:str,data_id:str,data_link:str,data_path:str,data_title:str,data_type:str,file_id:str,processing_state:str,version_ms:str}],start_at:str}`
  - The `presigned_url` host is `apse1-prod-plaud-content-storage.s3-accelerate.amazonaws.com`. No expiry field is visible.
- `get_note{file_id}`: `{notes:[1x{availability,content_id,data_content,data_error_code:int,data_id,data_link,data_path,data_tab_name,data_title,data_type,file_id,processing_state,version_ms}]}` (all str unless noted)
- `get_transcript{file_id}`: `{availability:str,block:str,complete:bool,content_fingerprint:str,content_id:str,content_type:str,content_version:str,file_id:str,limit:int,next_cursor:null,object_id:str,offset:int,processing_status:str,returned:int,schema_version:str,segments:[11x{content:str,end_time:int,original_speaker:str,segment_uid:str,speaker:str,start_time:int}],source:{...,range:{end:int,start:int,unit:str}},total:int}`

## Unknowns the fix must settle with its own FACT lines (never by guess)

- The format of `created_at` and `start_at` (ISO-8601 or something else), and which one is the recording time.
- The unit of `duration` (ms or s). Phase 1's `get_recording` reported 3399.5 s for the first recording.
- Whether `source_list[].data_type` or `presigned_url` names the audio variant and container (phase 1: Ogg/Opus). Also whether `presigned_url` is audio at all, or something like a zip.
- The `list_files` default page size, and how the last page is signalled. With no cursor, the list must end on a short page (`data.size < page_size`), with a hard page cap.

## Recommended remap (coordinating session; to be planned and checked, not freestyled)

- `LIST_RECORDINGS` → `list_files`:
  - Page with page/page_size. Default 50, staying ≥ 10.
  - The list is complete only when a page comes back short. A page cap guards the loop.
  - Dedupe on `id`.
  - The O-2 list total becomes the sum of the pages. The MISMATCH check runs only if a total is ever reported.
- `GET_RECORDING` → `get_file` (`presigned_url`):
  - With no expiry field, a 403 or expired URL re-fetches through `get_file`, as URL_EXPIRED does today.
- `LIST_FOLDER` is removed: no folder tool exists. The `sync.folders` step becomes a no-op and is recorded as a deviation. Folders become local-only, which affects D-23.
- `get_note` and `get_transcript` stay in the read-only enum but are unused in phase 2. Phase-3 opportunity: Plaud's own diarized transcript could skip paid STT.
- Update together:
  - the phase-1 C-06 contract and the phase-2 contracts (02-CONTRACTS.md)
  - the D-14 enum and the HttpGuardTest list
  - FakePlaud: new replay fixtures from these exact shapes, with synthetic values
  - the ApiChanged checks for the new required fields
- Retire the WINDOWS #35 diagnostic probe, or keep it bounded. Re-gate after the contracts change (plans_sha256).

## Blocked until the remap is green in CI

02-11 (Mac run), 02-12 (Fold run), 02-16 (SC-1 count), 02-18 (device proofs).
