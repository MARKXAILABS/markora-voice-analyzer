# API Coverage — Phase 1 (Proof Gates and Scaffold)

> Full coverage by default. Opt-outs are explicit, reasoned decisions. Phase 1 integrates three external surfaces, each through a probe, harness or spike; later phases re-decide every opt-out from a full baseline.

## API Coverage — Plaud MCP (official route, `https://mcp.plaud.ai`; plans 01-02, 01-09)

| capability | decision | reason |
|---|---|---|
| oauth-discovery | INTEGRATE | |
| dynamic-client-registration | INTEGRATE | |
| authorize-pkce-s256 | INTEGRATE | |
| token-exchange | INTEGRATE | |
| token-refresh-rotation | INTEGRATE | |
| custom-scheme-redirect-registration | INTEGRATE | |
| mcp-initialize-tools-list | INTEGRATE | |
| list_recordings | INTEGRATE | |
| get_recording-with-downloads | INTEGRATE | |
| read_content-highlights | INTEGRATE | |
| get_changes | INTEGRATE | |
| get_recording_status | INTEGRATE | |
| get_current_user | INTEGRATE | |
| health | INTEGRATE | |
| write-or-delete-tools | OPT-OUT | explicitly out of scope — read-only by design; write scopes are never requested (01-02 prohibition) |
| plaud-ai-notes-and-summaries-content | OPT-OUT | not needed — Holo generates its own summaries (Phase 4); the probe only records whether the scope is granted |

## API Coverage — Plaud v4 web API (fallback, only if the official route is BLOCKED; plan 01-12)

| capability | decision | reason |
|---|---|---|
| list-recordings | INTEGRATE | |
| download-audio | INTEGRATE | |
| password-or-otp-login | OPT-OUT | explicitly out of scope — D-03 forbids API login; the operator's own session token is used |
| any-write-endpoint | OPT-OUT | explicitly out of scope — read-only probe |
| other-endpoints | OPT-OUT | not needed yet — Phase 2 PlaudSource decides if the fallback becomes the route |

## API Coverage — Deepgram pre-recorded `POST /v1/listen` (plans 01-03, 01-10)

| capability | decision | reason |
|---|---|---|
| nova-3-language-multi | INTEGRATE | |
| language_hint | INTEGRATE | |
| language-hi-monolingual | INTEGRATE | |
| detect_language | INTEGRATE | |
| nova-2-drafts | INTEGRATE | |
| keyterm | INTEGRATE | |
| diarize_model | INTEGRATE | |
| utterances | INTEGRATE | |
| smart_format-punctuate | INTEGRATE | |
| mip_opt_out | INTEGRATE | |
| live-streaming | OPT-OUT | not needed — Plaud recordings are files, never live audio |
| callback-async | OPT-OUT | not needed yet — sequential requests with a 900 s timeout cover Phase-1 files; Phase 3 decides for the product pipeline |
| summarize-topics-intents-sentiment | OPT-OUT | not needed — Claude produces summaries (Phase 4) |
| redact | OPT-OUT | not needed — transcripts stay on the user's devices |
| project-balances | OPT-OUT | not needed — the harness ledger estimates spend and the cap is enforced locally (D-33) |
| text-to-speech | OPT-OUT | explicitly out of scope — no speech output feature |

## API Coverage — Anthropic Messages API (plans 01-03, 01-06, 01-13)

| capability | decision | reason |
|---|---|---|
| count_tokens | INTEGRATE | |
| messages-streaming | INTEGRATE | |
| structured-outputs | INTEGRATE | |
| prompt-caching | INTEGRATE | |
| effort-control | INTEGRATE | |
| opus-5-5-smoke | INTEGRATE | |
| citations | OPT-OUT | not needed yet — the S2 token layout measures citation-document size now; the feature is built in Phase 6 |
| tool-use | OPT-OUT | not needed yet — no tools in Phase 1; Phase 6 or 7 decides |
| message-batches | OPT-OUT | not needed yet — Phase 4 cost control decides |
| files-api | OPT-OUT | not needed yet — transcripts are sent inline |
| models-list | OPT-OUT | not needed — model ids are fixed in config |
