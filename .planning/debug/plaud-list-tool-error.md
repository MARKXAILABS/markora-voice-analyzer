---
status: awaiting_live_confirmation
trigger: "WINDOWS #35: first real Mac sync fails with API_CHANGED / tool-error-unknown on list_recordings"
created: 2026-12-06
updated: 2026-12-06
commits: [99c216a (RED test), c799ed5 (fix)]
---

# Debug: plaud-list-tool-error

## Trigger (verbatim, data only)

DATA_START
WINDOWS #35: first real Mac sync fails. Live evidence (acf8381 build, 6 identical runs): `FACT PLAUD list_recordings shape: {content:[1x{text:str,type:str}],?:bool}` and `sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=tool-error-unknown`. get_current_user succeeds; tools/call list_recordings returns isError=true with one text content item and no structuredContent, so PlaudMcpClient.callTool maps it to tool-error-unknown. Leads: (1) limit=100 never live-verified (phase 1 proved <=20); (2) DCR scope set; (3) protocol/session. Requested diagnostics: log the isError text (truncated ~200 chars, emails/digit-runs/ids redacted, never a title); fixture replay test of an isError text-only reply (RED first); map isError-without-code to its own reason/alert, not API_CHANGED, if the text shows a client-side cause. Do not guess-fix the limit. Do not rebuild/package the Mac app.
DATA_END

## Symptoms

- expected: Sync now after a successful Connect Plaud lists the account's recordings (phase 1 live probe listed 9).
- actual: every Sync now ends `sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=tool-error-unknown`; red "Plaud's API changed" banner; no Plaud rows.
- errors: the refused reply's shape is `{content:[1x{text:str,type:str}],?:bool}`. The `?` key is `isError`: `PlaudMcpClient.KEY` (`[a-z][a-z_]{0,39}`) rejects camelCase, so it printed as `?`. There is no `structuredContent`, so `callTool` finds no `error.code` and reports `unknown`.
- timeline: never worked in the app. The phase-1 Python probe (`tools/plaud-probe/probe.py`, `LIST_LIMIT = 20`) listed recordings live on 2026-12-02 through its own DCR client (`.planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md`). The app sends `limit = PlaudConstants.LIST_PAGE_SIZE = 100`. 02-CONTRACTS says the real run confirms 100; the source of 1-100 is docs (01-RESEARCH.md:334) and was never verified live.
- reproduction: live only (operator's Plaud account, packaged Mac app). Offline repro = FakePlaud returning an isError reply with a text-only `content` and no `structuredContent`.

## Code map

- `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt`: `callTool` (isError → `tool-error-<code>`), `listPage`, `shape`/`KEY`, `logShape`.
- `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt`: `errorKind`, `fail` (logs `reason=`).
- `shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudSource.kt`: `PlaudError` (ApiChanged, RateLimited, ...).
- `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt`: `alertCopy` (API_CHANGED → "Plaud's API changed").
- `shared/src/commonMain/kotlin/com/markxailabs/markora/core/AppLog.kt`: the C-08 log rules. Provider bodies are normally forbidden, so logging redacted tool-error text is a deliberate, recorded deviation.
- Tests: `shared/src/jvmTest/.../plaud/PlaudMcpClientTest.kt` (`toolErrorOther`, `apiChangedLogsReasonAndShape`), `shared/src/jvmTest/.../fakes/FakePlaud.kt` (`listToolError`), `SyncBannerUiTest`.

## Constraints (binding)

- Never weaken a parser check to make a test pass. The assertion is the contract.
- Do NOT guess-fix `LIST_PAGE_SIZE`. Change it only if Plaud's live error text proves the cause.
- Never build or package the desktop app (no `createDistributable`, `package*` or `run` tasks). The operator's packaged app must not be touched. `scripts/gw :shared:jvmTest`, `:desktopApp:jvmTest` and `check` are allowed.
- Use only `scripts/gw` (never bare gradle). Pass `--rerun` when you need fresh results.
- Privacy: no audio, transcripts, serials, titles, Plaud ids, tokens or absolute home paths in git or logs. `bash scripts/privacy-scan.sh` must stay at hits=0. Never read secrets or the Keychain.
- Logging the tool-error text: only for isError replies. Truncate to ~200 chars. Redact e-mails, URLs, digit runs of 4 or more, and long id-like tokens (16+ chars of [A-Za-z0-9_-]). Never include a title. Prove it with a sentinel test.
- Alert mapping (requested item c) is conditional on the live text showing a client-side cause. Until that text exists, keep the error kind and banner as they are; only make the reason word distinguish a codeless tool error (for example `tool-error-nocode` instead of `tool-error-unknown`). New alert kinds or banner copy need the operator's approved UI-SPEC copy, so record a proposal in Resolution instead of shipping copy.
- Widening `KEY` to allow camelCase field names (so `isError` prints) is fine. It must still refuse digit-bearing keys (ids).
- Commits: atomic, RED test first, then the fix in a separate `fix(...)` commit. Never `--no-verify`. Do NOT push; the orchestrator pushes. Never commit `.planning/HANDOFF.json`.

## Current Focus

- bug_class: Bohrbug (6 identical live runs, deterministic). SBFL skipped: no failing test exists yet (the fixture replay below is the first).
- known_pattern_candidate: none (no `.planning/debug/knowledge-base.md`; MemPalace not queried, no prior sessions).
- hypothesis: the text-only isError reply is the MCP TypeScript SDK's generic tool-error path (input validation failure, a throw inside the handler, or an unknown/disabled tool), NOT Plaud's own `structuredContent.error.code` path. Most likely input validation of `limit=100`; next a throw inside the handler (upstream/scope). Offline we can only make the cause visible and classify it.
- test: RED fixture replay (FakePlaud answers list_recordings with `{content:[{type:text,text:...}],isError:true}`, no structuredContent) asserting (a) a redacted `FACT PLAUD list_recordings error_text: ...` line with sentinels absent and <= 200 chars, (b) reason `tool-error-nocode` (error kind stays API_CHANGED), (c) shape shows `isError:bool`; plus a direct check that `shape` still prints `?` for a digit-bearing key.
- expecting: RED on all three before the fix; GREEN after; existing `toolErrorOther` (`tool-error-unknown` for a malformed structured code) unchanged.
- RED: committed 99c216a. FIX: committed c799ed5. Offline verification done (see Resolution.verification).
- next_action: OPERATOR. On a build containing c799ed5, press Sync now once and paste back the single `FACT PLAUD list_recordings error_text: ...` line. A continuation then picks the cause from Resolution.operator_next_step and fixes it with a new RED→fix pair. Archive to resolved/ only after that.

reasoning_checkpoint:
  hypothesis: "Plaud refuses list_recordings through the MCP SDK's generic tool-error path (text-only isError, no structuredContent), most likely zod input validation of limit=100. The app discards the text that names the cause, and it labels the reply tool-error-unknown, the same word as a malformed code."
  confirming_evidence:
    - "The offline fixture replay produces the live log lines byte-for-byte: `shape: {content:[1x{text:str,type:str}],?:bool}` and `reason=tool-error-unknown`."
    - "callTool reads the code only from structuredContent.error.code and never reads content[].text. KEY rejects camelCase, so isError printed as `?`."
    - "SEP-1303 and TS SDK PR #1044: input validation, unknown tools and handler throws all come back as text-only isError. Plaud's own errors carry structuredContent.error.code (01-RESEARCH:339), so this reply came from the SDK layer."
    - "The only argument that differs from the proven probe is limit=100 vs 20. Scope and protocol are identical."
  falsification_test: "Offline: the replay test stays RED after the fix. Live, for the WHICH-cause question: the error_text line names something other than limit (a scope or permission message, an upstream throw, or 'Tool list_recordings not found/disabled'). That clears limit and points at scope, session or server."
  fix_rationale: "The defect we can see offline is diagnosability plus misclassification, not the refusal itself, which needs live text. Logging the redacted text, reporting a distinct `nocode` reason and showing `isError` in the shape make the next live run decisive. LIST_PAGE_SIZE stays untouched until that text proves the limit is the cause."
  blind_spots: "Plaud's real text is unknown. It could be longer than 200 chars, so a zod `path:[\"limit\"]` might fall past the cut, though `too_big`/`maximum` would land in the first ~150. It could hold a title-like phrase that no generic rule catches; list_recordings args carry no title, so the client never sends one. A 16+-char ordinary word, such as `structuredContent`, is over-redacted to <id>."
  candidate_causes:
    - "data/config: limit=100 is above the server's zod maximum (docs say 1-100; never verified live; the probe proved 20)"
    - "config/auth: a scope or permission check inside the handler throws (the scope string matches the probe, but the app's DCR client is new)"
    - "environment/server: an upstream error thrown in Plaud's handler for this account or session (transient or account state)"
    - "code: the protocol/session (no tools/list before tools/call). Weak: get_current_user works the same way"
  and_gate: "no. Any one cause alone makes the server return a text-only isError. Nothing suggests two conditions must hold together. If the text shows a scope cause AND the limit is also out of range, both would show only after fixing the first; that gets re-checked on the live run."

## Evidence

- timestamp: 2026-12-06
  checked: PlaudMcpClient.callTool (lines 175-191)
  found: on isError the code is read only from `structuredContent.error.code`; absent → the literal `unknown`, the same word used for a present-but-malformed code (`toolErrorOther` asserts `tool-error-unknown` for `lower case & <junk>`). Nothing from `content[].text` is read or logged.
  implication: a codeless error and a malformed code are indistinguishable in the log; the live text that names the cause is discarded.

- timestamp: 2026-12-06
  checked: PlaudMcpClient.KEY (`[a-z][a-z_]{0,39}`) and `shape`
  found: camelCase keys (`isError`, `structuredContent`) print as `?`; the live shape `{content:[1x{text:str,type:str}],?:bool}` therefore means content + isError and NO structuredContent.
  implication: confirms the codeless path; widening KEY to `[a-z][a-zA-Z_]{0,39}` keeps the digit refusal.

- timestamp: 2026-12-06
  checked: app vs probe request differences (PlaudConstants vs tools/plaud-probe/probe.py)
  found: SCOPES identical (`files-all file-sources file-notes file-audio`), MCP_PROTOCOL identical (`2025-06-18`). Differences: app `limit=100` vs probe `LIST_LIMIT=20`; app skips `tools/list` (probe calls it). get_current_user succeeds in the app without tools/list, so tools/list is not a precondition for tools/call.
  implication: limit is the only argument difference on the failing call; scope is identical to the proven probe, which lowers (not removes) the scope lead.

- timestamp: 2026-12-06
  checked: 01-RESEARCH.md:334-339
  found: `limit 1-100 (default 50)` is read from Plaud's bundled JS (`chunk-236272KX.js`), and Plaud's own errors are documented as `isError:true` WITH `structuredContent.error.code`.
  implication: the live reply does not match Plaud's documented error path, so it came from a layer outside Plaud's handler code.

- timestamp: 2026-12-06
  checked: web: MCP SEP-1303 (Final) and typescript-sdk PR #1044
  found: the TS SDK returns input-schema validation failures, unknown/disabled tools and any exception thrown in a handler as `CallToolResult{content:[{type:text,text:<message>}], isError:true}` with no structuredContent.
  implication: the live shape is exactly that path. Its text (e.g. a zod `too_big` / `maximum` message, or a thrown message) names the cause, so logging it redacted is the decisive diagnostic.

- timestamp: 2026-12-06
  checked: scripts/privacy-scan.sh patterns; rt_exec_guard.py --hash scope
  found: e-mails allowed only `@example.(com|org|net)`; phone patterns need [6-9]-led 10-digit or +intl shapes. `plans_sha256` covers 02-CONTRACTS.md, so editing C-08 there would HASH-MISMATCH phase 02's exec guard.
  implication: fixture uses `ops@example.com` and a non-phone digit run; the C-08 deviation is recorded in AppLog's KDoc (code home) and flagged for 02-CONTRACTS in Resolution, not edited here.

- timestamp: 2026-12-06
  checked: RED run `scripts/gw :shared:jvmTest --tests 'com.markxailabs.markora.plaud.PlaudMcpClientTest' --rerun -q` (13 tests, 1 failed)
  found: codelessToolErrorReplay fails and the captured log holds exactly `FACT PLAUD list_recordings shape: {content:[1x{text:str,type:str}],?:bool}` and `sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=tool-error-unknown`, the same lines as the 6 live runs.
  implication: the offline fixture reproduces the live failure path deterministically. Committed as 99c216a.

- timestamp: 2026-12-06
  checked: fix applied (PlaudMcpClient callTool + companion; AppLog KDoc), same class run with --rerun
  found: 14 tests, 0 failures, 0 errors, 0 skipped (13 before plus the new `shapeKeys` guard).
  implication: the replay is GREEN. `toolErrorOther` still gets `tool-error-unknown` for a malformed code, `apiChangedLogsReasonAndShape` still passes (its BAD_REQUEST text `upstream said key_SENTINEL_…` is now logged as `upstream said <id>`), and `readOnlyEnum` still passes with the internal companion.

- timestamp: 2026-12-06
  checked: hand-seeded mutants at each fix site (scratchpad mutate.sh; fixed file restored and cmp-verified after each)
  found: 7/7 killed by test failures, not compile errors ("14 tests completed, N failed"): KEY allows digits (1 failed), KEY back to no-camel (2), `nocode`→`unknown` (1), email rule removed (1), id rule {17,} (1), no whitespace collapse (1), no 200 cut (1).
  implication: every changed line is pinned by an assertion. The tests check the root behaviour, not just a symptom.

- timestamp: 2026-12-06 (live, e9e6164 Mac build, one Sync now by the coordinating session)
  observation: `FACT PLAUD list_recordings error_text: MCP error -<n>: Tool list_recordings not found` and `reason=tool-error-nocode`; get_current_user still answers (Region ap-southeast-1).
  meaning: Plaud's server no longer offers `list_recordings` to this client (phase 1 saw it in tools/list on 2026-12-02). That eliminates limit=100 and the DCR scope set as the direct cause; whether the tool was renamed, removed or made host/scope-dependent is still unknown.
- timestamp: 2026-12-06 (offline)
  change: initialize now calls tools/list and logs `FACT PLAUD tools: <names>` (names only; "unavailable" if the method is refused). A PlaudTool not in that list fails BEFORE the call as PlaudError.ToolMissing → sync `error=TOOL_MISSING reason=tool-missing:<wireName>` and its own banner "Plaud changed its tools". Tests: PlaudMcpClientTest.toolsListLoggedAndMissingToolGated, toolsListUnsupportedDoesNotBlock, SyncBannerUiTest.toolMissingHasItsOwnBanner (RED e650ef9).
  next: one live Sync now logs the real tool list; THEN decide the mapping explicitly (phase-1 contract + D-14 PlaudTool enum), never a guessed substitute.

- timestamp: 2026-12-06 (live, 7b3c46b Mac build, Sync now x2 by the coordinating session)
  observation: `FACT PLAUD tools: get_current_user,get_file,get_note,get_transcript,list_files`; `reason=tool-missing:list_recordings`. Phase 1 (2026-12-02) saw 16 tools; gone include list_recordings, get_recording, list_folder.
  meaning: the gate works. Plaud's MCP now offers a different, smaller tool set to this client. Not yet known: whether Plaud reshaped its MCP, or this client was granted fewer scopes.
- timestamp: 2026-12-06 (offline)
  change: one `FACT PLAUD tool <name>: in=<schema shape> out=<shape|none>` line per tool (names, types, `!` required, enum words; never descriptions or defaults), and `FACT PLAUD token scope: <granted scopes, sorted>` at first token use and on change. Tests: PlaudMcpClientTest.toolSchemasLoggedAsShape, PlaudTokenManagerTest.grantedScopeLogged (RED 2dd4ec0).
  next: one live Sync now reads both. Then decide the mapping (C-06 contract deviation, D-14 enum, re-plan the affected plans); no swap by name.

- timestamp: 2026-12-06 (live, 7a0053d Mac build)
  observation: granted scope `file-audio file-notes file-sources files-all` is identical to phase 1. Five tools, none with an outputSchema: list_files in={date_from,date_to,page,page_size,query,scan_page}, get_file in={file_id!}, get_note, get_transcript (block enum transaction|outline|transaction_polish|mark_memo), get_current_user.
  meaning: Plaud reshaped its MCP for everyone (not a grant problem). The C-06 parse path (structuredContent, schema_version, cursor paging) no longer applies; list_files pages by page/page_size.
- timestamp: 2026-12-06 (offline)
  change: once-per-process probe when list_recordings is gone and list_files offered: list_files(page=1,page_size=3) and get_file(first file_id), each reply logged as `FACT PLAUD probe <tool>: isError sc content=[type json=<shape>|lines=<n> url_hosts=[...]]`. PlaudTool gained LIST_FILES/GET_FILE (deviation WINDOWS #39). 02-11 marked blocked (WINDOWS #38). Tests RED first.
  next: one live Sync now; then council decides remap vs another import route (does get_file carry an audio URL?).

- timestamp: 2026-12-06 (live, f465f1b Mac build)
  observation: `FACT PLAUD probe list_files: isError=true sc=none content=[text lines=12 url_hosts=[]]`; get_file skipped (no id).
  change (offline): one batched probe: list_files with {page=1,page_size=3}, {}, {page_size=3}, {page=1}; each refusal's text logged redacted (600 chars, lines as " / "); free text shows line count + repeating labels; the id may come from JSON or a "File ID:" label; get_file, get_note, get_transcript run on it. PlaudTool + D-14 guard gained GET_NOTE/GET_TRANSCRIPT (same probe-only deviation, WINDOWS #39).

## Eliminated

- hypothesis: limit=100 out of range. Eliminated by the live text: the tool itself is not found.
- hypothesis: DCR scope set without recordings access. Eliminated as stated: the error is "not found", not a permission refusal (a scope-dependent tool set is still open).


## Resolution

root_cause: |
  PENDING LIVE CONFIRMATION. Offline we confirmed the mechanism of the visible failure. Plaud answers
  list_recordings through the MCP SDK's generic tool-error path (isError:true, one text content item, no
  structuredContent). The app threw away that text and labelled the reply `tool-error-unknown`, the same
  word it uses for a malformed code, so the cause could not be seen. WHY Plaud refuses the call is not
  confirmed. Ranked leads: (1) zod input validation of limit=100 (the only argument that differs from the
  probe, which proved 20); (2) a scope or permission throw inside the handler; (3) an upstream throw for
  this account; (4) protocol/session (weak). The next live run's `error_text` line decides between them.
fix: |
  Diagnostic and classification only; the refusal itself is not fixed, and LIST_PAGE_SIZE is untouched.
  - PlaudMcpClient.callTool: a codeless isError reply now gives `tool-error-nocode` (a malformed code still
    gives `tool-error-unknown`). Every non-rate-limited isError reply also logs
    `FACT PLAUD <tool> error_text: <text>`: content text items joined, whitespace collapsed to one line,
    URLs → <url>, e-mails → <email>, 16+-char [A-Za-z0-9_-] tokens → <id>, 4+-digit runs → <n>, then cut to
    200 chars.
  - KEY widened to `[a-z][a-zA-Z_]{0,39}`, so the shape prints `isError`/`structuredContent`; digit-bearing
    keys still print `?` (`shapeKeys` guard).
  - Error kind (API_CHANGED) and banner copy unchanged.
  - The C-08 exception is recorded in AppLog's KDoc.
files_changed:
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
  - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/core/AppLog.kt
  - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudMcpClientTest.kt (RED commit + shapeKeys guard)
  - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt (RED commit: listToolErrorText knob)
oracle_type: specified (exact expected log lines and redaction markers are asserted; boundary neighbours are covered by the 16-char sentinel at_SENTINEL_51aa against the {16,} id rule, killed by the {17,} mutant, plus a 4+-digit run, a 2-digit `50` kept and a >200-char input cut)
operator_next_step: |
  On a fresh build that contains this fix commit (the orchestrator builds it; this session did not
  package anything): Connect Plaud if needed, press Sync now ONCE, then read stderr for
  `FACT PLAUD list_recordings error_text: ...` (it sits next to
  `sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=tool-error-nocode`).
  - Text names `limit` (e.g. `too_big`, `maximum: N`, "less than or equal to N"): set
    LIST_PAGE_SIZE to the stated maximum in a new RED→fix pair. FakePlaud should enforce that maximum so
    the test bites.
  - Text names a scope or permission: check the DCR scope grant (the PlaudOAuth scope string matches the
    probe, so look at the granted `scope` in the token reply).
  - Text says the tool is not found or disabled, or names an upstream/internal error: protocol/session or
    server side. Retry once and compare.
  Paste ONLY that one line back; it is already redacted.
alert_mapping_proposal: |
  Not shipped (it needs UI-SPEC copy approved by the operator). If the live text proves a CLIENT-side cause
  (an argument our build sends wrongly), it should not say "Plaud's API changed". Proposal: a
  `PLAUD_REFUSED` kind, with banner copy along the lines of "Plaud refused the sync request. Update
  Markora; your recordings are safe on Plaud." and a single "Retry" action. If the cause is a scope, map it
  to the existing AUTH/reconnect path instead of a new kind. Decide after the live text is in.
followups:
  - 02-CONTRACTS.md C-08 should get a one-line note of the recorded exception (`FACT PLAUD <tool> error_text`, redaction rules, isError only). Not edited here because `plans_sha256` covers 02-CONTRACTS.md and the edit would HASH-MISMATCH phase 02's exec guard; the orchestrator should make it together with a re-gate.
  - Blind spot: a title that Plaud's own message quoted would not be redacted (no generic rule can tell one). This is a local stderr diagnostic and never persisted; the KDoc says so.
verification:
  target_test:        { result: pass, test: "PlaudMcpClientTest.codelessToolErrorReplay (RED at 99c216a with the exact live lines; GREEN at c799ed5)" }
  mutation_check:     { result: pass, tool: "hand-seeded (no Stryker/PIT for Kotlin here)", mutants: 7, killed: 7 }
  no_op_deletion:     { result: pass, note: "additive: a new reason word, a new log line, a wider KEY; no branch removed and no assertion weakened" }
  adjacent_tests:     { result: pass, command: "scripts/gw check :shared:jvmTest --rerun :desktopApp:jvmTest --rerun", counts: "BUILD SUCCESSFUL; shared jvmTest 328 tests 0 failures 0 errors 0 skipped; desktopApp jvmTest 65/0/0/0; androidApp testDebugUnitTest 37/0/0/0; androidApp lint ran" }
  revert_reconfirm:   { result: pass, note: "pre-fix source (99c216a) → replay RED with the live lines; fix (c799ed5) → GREEN. Mutant `nocode→unknown` brings the RED back" }
  privacy_scan:       "bash scripts/privacy-scan.sh → PRIVACY-SCAN hits=0 revs=275 (after both commits)"
  live_root_cause:    PENDING (needs one operator Sync now; see operator_next_step)
  guardrail_verdict:  accepted (for the diagnostic fix; the refusal's cause is not yet fixed)
