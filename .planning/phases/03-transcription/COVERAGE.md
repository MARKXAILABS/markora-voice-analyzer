# API Coverage — Deepgram

> Full coverage by default. Opt-outs are explicit, reasoned decisions.

Surface: Deepgram's pre-recorded speech-to-text and the management calls beside it, as listed in `03-RESEARCH.md` "API coverage input". Decision ids point to `03-CONTEXT.md`.

| capability | decision | reason |
|---|---|---|
| listen-file-body | INTEGRATE | `POST /v1/listen` with the audio as the body: D-01, D-03, D-20 (plans 03-27, 03-28, 03-06, 03-39, 03-11) |
| diarize_model | INTEGRATE | speaker labels, STT-02 (03-26, 03-13) |
| utterances | INTEGRATE | input of the line rule, D-11 (03-26) |
| punctuate | INTEGRATE | part of the C2 setting from Phase 1 (03-26) |
| smart_format | INTEGRATE | part of the C2 setting from Phase 1 (03-26) |
| language | INTEGRATE | chosen per run, D-14 (03-26, 03-14) |
| language_hint | INTEGRATE | only with `language=multi`, D-14 (03-26, 03-14) |
| mip_opt_out | INTEGRATE | required on every request; the client refuses a request without it, D-20 (03-27) |
| tag | INTEGRATE | the ledger row's id, never part of the payment key, D-02 (03-26, 03-28) |
| list-projects | INTEGRATE | `GET /v1/projects`: the free key test shipped in Phase 2; also used by the S-2 tool (03-08) |
| usage-request-log | INTEGRATE | proof tool only: the cost of broken requests in S-2 (03-08) and the request count of the 30-hour run (03-20, 03-22); never in the app |
| listen-by-url | OPT-OUT | needs the audio at a public address; audio stays on the user's devices |
| callback | OPT-OUT | needs a public server; P-1 was answered with one automatic re-send instead |
| keyterm | OPT-OUT | STT-05, assigned to Phase 4 |
| detect_language | OPT-OUT | Phase 1 chose `language=multi` by measurement |
| filler_words | OPT-OUT | belongs to STT-09, later (D-23); raw answers are kept, so nothing blocks it |
| paragraphs | OPT-OUT | the app has its own line rule (D-11) |
| summarize | OPT-OUT | Claude writes summaries in Phase 4 |
| topics | OPT-OUT | Claude does this in Phase 4 |
| intents | OPT-OUT | Claude does this in Phase 4 |
| sentiment | OPT-OUT | no requirement |
| detect_entities | OPT-OUT | Claude does this in Phase 4 |
| redact | OPT-OUT | would alter the record |
| replace | OPT-OUT | would alter the record; the user corrects text in the app (D-16) |
| profanity_filter | OPT-OUT | would alter the record |
| search | OPT-OUT | find runs over the stored text on the device (D-16) |
| numerals | OPT-OUT | covered by `smart_format` |
| measurements | OPT-OUT | no requirement |
| dictation | OPT-OUT | no requirement in this phase |
| multichannel | OPT-OUT | Plaud audio is mono |
| encoding | OPT-OUT | only for raw audio; every upload is a container file |
| version | OPT-OUT | the model name is pinned; no dated version is needed |
| extra | OPT-OUT | `tag` already links a request to its ledger row |
| custom-topics-and-intents | OPT-OUT | belongs to `topics` and `intents`, both left out |
| live-streaming | OPT-OUT | recordings are files; no live capture in this phase (D-22) |
| text-to-speech | OPT-OUT | no requirement |
| voice-agent | OPT-OUT | no requirement |
| key-and-member-management | OPT-OUT | the user manages keys at Deepgram; the app only stores one |
