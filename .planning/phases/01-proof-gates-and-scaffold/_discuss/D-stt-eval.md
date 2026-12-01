# D-stt-eval: STT evaluation, token count, SDK spike and spend resolution (Phase 1)

Author: STT-evaluation specialist architect · 2026-12-01 · slice: D-07..D-14, D-23, D-33, overlap D-27
Everything marked **verified** was read at source or run on this Mac in this session (commands and URLs below). Everything else is marked UNVERIFIED.

---

## 0. Facts verified this session (the load-bearing ones)

| # | Fact | Source / command |
|---|---|---|
| V1 | `language=multi` on Nova-3 = 55 languages incl. Hindi; per-word `language` field; `languages` array also on each utterance when `utterances=true` | https://developers.deepgram.com/docs/multilingual-code-switching.md ; https://developers.deepgram.com/docs/nova-3-language-prompting.md |
| V2 | **New since the research pass:** `language_hint` (repeatable, Nova-3 + `language=multi` only, pre-recorded and streaming) biases but does not restrict detection. A bad code → HTTP 400 `INVALID_QUERY_PARAMETER`. Response echoes `languages_hinted` | nova-3-language-prompting.md (Warning block, "The `language_hint` parameter") |
| V3 | `detect_language=true` = one *dominant* language per channel, from 35 languages (`hi` and `en` included), then the whole file is transcribed monolingually. Overrides `language`. `detect_language=hi&detect_language=en` restricts the set. Returns `detected_language` + `language_confidence` | https://developers.deepgram.com/docs/language-detection.md |
| V4 | **`diarize=true` is deprecated** and always routes to the v1 diarizer. `diarize_model=latest` resolves to batch **v2**; `diarize_model=v2` pins it. Setting both `diarize` and `diarize_model` is **rejected**. Response carries `metadata.diarize_info.arch` | https://developers.deepgram.com/docs/diarization.md lines 15–31, 50–58, 79–81, 156–180 |
| V5 | `smart_format=true` turns on punctuation (no separate `punctuate`), plus paragraphs and numerals where available; included at no cost | https://developers.deepgram.com/docs/smart-format.md line 37; pricing page |
| V6 | `keyterm`: Nova-3 mono **and** multi, repeat the parameter per term, `+`/`%20` for phrases, max 500 tokens/request, commas silently become one literal term. Keyterms are recorded in usage logs unless `redact_usage=true` | https://developers.deepgram.com/docs/keyterm.md ; https://developers.deepgram.com/docs/redact-usage.md |
| V7 | `mip_opt_out=true` excludes a request from the Model Improvement Program; "Data from opted-out requests is retained only for the duration necessary to process the request" | https://developers.deepgram.com/docs/the-deepgram-model-improvement-partnership-program.md |
| V8 | Pre-recorded limits: 2 GB max file; >10 min processing (Nova) → `504` | https://developers.deepgram.com/docs/pre-recorded-audio.md lines 701–703 |
| V9 | Pre-recorded PAYG prices (pricing page structured data): Nova-3 **monolingual $0.0043/min**, **multilingual $0.0052/min**, **Keyterm Prompting +$0.0013/min**. Diarization appears as a paid add-on **for streaming only**. "Billed per second, with no block-based rounding". $200 free credit, no expiry. `detect_language` and `mip_opt_out` pricing is not listed (UNVERIFIED) | https://deepgram.com/pricing (parsed JSON-LD `Offer` entries) |
| V10 | Nova-2 `multi` = Spanish+English only; Nova-2 has `hi` monolingual; `hi-Latn` exists only on legacy `nova`/`base` | https://developers.deepgram.com/docs/models-languages-overview.md lines 55–112 |
| V11 | Token counting (`POST /v1/messages/count_tokens`) is **free** (separate RPM limit) and counts under the tokenizer of the `model` passed. Result is an estimate. Rejects `document` blocks with `url`/`file` source (base64/content are fine). Docs example header `anthropic-version: 2026-10-21` | https://platform.claude.com/docs/en/build-with-claude/token-counting.md lines 49–62, 72, 79–90, 1437–1450 |
| V12 | Minimum cacheable prompt is **512 tokens** for Opus 5.5, Sonnet 5.5, Haiku 5.5. Below that → silently uncached, both usage fields 0 | https://platform.claude.com/docs/en/build-with-claude/prompt-caching.md lines 612–624 |
| V13 | Structured outputs (`output_config.format`) support `claude-haiku-5-5`, `claude-sonnet-5-5`, `claude-opus-5-5`. Java: `.outputConfig(MyClass.class)` → `StructuredMessageCreateParams<T>`; schema from public fields/getters via Jackson | https://platform.claude.com/docs/en/build-with-claude/structured-outputs.md lines 10–25, 351–380, 434 |
| V14 | Haiku 5.5: $0.10 in / $0.125 5-min cache write / $0.01 cache read / $0.50 out per MTok (≤100K prompt). Opus 5.5: $4 / $5 / $0.20 / $20 | https://platform.claude.com/docs/en/about-claude/pricing.md lines 23, 31, 36 |
| V15 | anthropic-java **v3.16.0 published 2026-12-01T16:41:56Z**. `anthropic-java-core` and `-client-okhttp` ship `META-INF/proguard/*.pro` keep rules ("ProGuard and R8 should automatically detect and use the published rules"). `createStreaming()` + `MessageAccumulator` exist | `gh api repos/anthropics/anthropic-sdk-java/releases`; repo tree; https://platform.claude.com/docs/en/api/sdks/java.md lines 222, 299–320, 1171–1174 |
| V16 | **Dependency clash to test:** `anthropic-java-client-okhttp:3.16.0` → `okhttp:4.12.0`; `ktor-client-okhttp-jvm:3.6.2` → `okhttp-jvm:5.5.1`. Gradle resolves to 5.5.1, so in the product the SDK runs on **OkHttp 5**. Core also pulls `kotlin-reflect` and Jackson 2.19.4 | Maven Central POMs for both artifacts |
| V17 | Claude Console supports a **monthly spend limit per workspace** | https://platform.claude.com/docs/en/manage-claude/workspaces.md line 1074 |
| V18 | Tooling: `jiwer 4.0.0` (Apache-2.0; deps click, rapidfuzz MIT) and `indic-transliteration 2.3.83` (MIT) **install and import on this Mac's Python 3.15.0** via `uv 0.13.0`. `ffmpeg`/`ffprobe` present at /opt/homebrew/bin. **`indic-transliteration[extras]` pulls `aksharamukha`, which is AGPL-3.0**, so never install extras | `uv venv` + `uv pip install` in scratch; PyPI JSON for each package |
| V19 | ITRANS (indic_transliteration) leaves **ऑ (U+0911)** untransliterated (`'ऑफिस' → 'ऑphisa'`). Anusvara → `M`, chandrabindu → `.N`, ज़ → `z`, फ़ → `f`, क़ → `q`, ड़ → `.D`. A cross-script normaliser must pre-map the candra vowels. This was caught by a prototype, so the harness self-check must assert ASCII-only output | prototype run in scratch (see D-09) |
| V20 | `uv run --no-project --with-requirements <file> python -I <script>` runs a script with pinned deps, no project file needed | ran in scratch |

---

## D-07 Golden-set composition and storage

**Selected:**
- **6 clips, 4–6 min each, ~30 min total**, cut from the operator's real Plaud recordings (excerpts from the middle of conversations, not intros):

| id | Language class | Speakers | Role |
|---|---|---|---|
| `en-solo` | English | 1 | English guard |
| `en-multi` | English | 2+ | English guard + diarization |
| `hi-multi` | Hindi-dominant | 2+ | decision set (if the operator has no Hindi-dominant recording, use a third Hinglish clip) |
| `hg-solo` | Hinglish | 1 | decision set (voice notes) |
| `hg-multi-a` | Hinglish | 2 | decision set |
| `hg-multi-b` | Hinglish | **3+** | decision set (hardest: crosstalk) |

  Decision set (Hindi + Hinglish) ≈ 20 min ≈ 3,000 words at ~150 words/min. Guard set (English) ≈ 10 min. 4 of 6 clips are multi-speaker, at least one with 3+ speakers.
- **Plus `hg-1h`**: one real Hinglish recording of 60 min or more. It is **not** hand-corrected. It is used only for the D-13 token count and to time Deepgram processing for a 1-hour request (STT-11 assumes ~1-hour chunks finish inside the 10-minute cap, REQUIREMENTS.md:26). If it is longer than 60 min, cut the first 60:00.
- **Cutting:** `ffmpeg -ss <start> -t <dur> -i <src> -c copy <id>.<ext>` keeps the codec Deepgram will see in production. If stream copy fails for the container, re-encode to FLAC. `ffprobe` records codec, bitrate and duration in the manifest.
- **Source:** use originals from gate 1 if gate 1 has delivered them. Otherwise use Plaud-app exports (the same exported MP3 also feeds the D-26 import spike). The STT gate must not wait on gate 1. Record the source format, since a transcoded export may score slightly differently from the original.
- **Storage (never git):** `$HOLO_GOLDEN_DIR`, default `~/holo-golden/`, outside the repo:
  ```
  ~/holo-golden/manifest.json          # [{id, file, lang_class, speakers, minutes, bootstrap, role: golden|token1h, codec}]
  ~/holo-golden/audio/<id>.<ext>
  ~/holo-golden/refs/<id>.draft.txt   # bootstrap output (never scored)
  ~/holo-golden/refs/<id>.txt         # operator-corrected reference (scored)
  ~/holo-golden/cache/<audio_sha256>/<config>.json (+ .meta.json)
  ~/holo-golden/ledger.jsonl
  ```
  The repo gets only aggregate numbers (clip ids + scores, no transcript text) in the phase evidence file. Belt and braces for the D-31 owner: add repo `.gitignore` patterns for `*.opus *.ogg *.mp3 *.m4a *.wav *.flac`.

**Rationale:** PITFALLS.md:139 asks for 20–30 min of English, Hindi and Hinglish, single and multi-speaker. ROADMAP.md:44 (SC-2) demands 2+ speakers. Six clips at the top of that range keep clip-level variance visible (the decision rule below needs a per-clip majority). It also keeps operator correction time bounded (see D-08). English is only a guard, because the default must not hurt English. The decision is about Hindi and Hinglish. The 1-hour file is separate because hand-correcting 60 min is not needed to count tokens.

**Claude's discretion:** exact cut points (the operator names file + start time), manifest field names, the FLAC fallback.

---

## D-08 Reference transcripts: bootstrap, then operator correction

**Selected:**
1. Claude runs `eval.py transcribe` (all configs), then `eval.py bootstrap`, which writes `refs/<id>.draft.txt` from the cached JSON of the clip's **bootstrap config**. Format: one line per Deepgram utterance, `S<speaker>: <punctuated transcript>`.
2. **Bootstrap source alternates** to expose anchoring bias. English clips bootstrap from C1 (`multi`). Of the four Hindi/Hinglish clips, `hi-multi` and `hg-multi-a` bootstrap from C1 and `hg-solo` and `hg-multi-b` bootstrap from C3 (`hi`). This is recorded as `bootstrap` in the manifest.
3. **The operator** listens to the whole clip (in any player, 0.75–1×) and edits the draft into `refs/<id>.txt`, fixing words, script and speaker labels. **Claude never edits reference text**, because it cannot hear the audio.
4. Reference convention **`codemix-v1`** (written into the file header `# convention: codemix-v1 · bootstrap: C1`):
   - Hindi words (including Urdu-origin words used in Hindi) → **Devanagari**, standard spelling, with nukta where spoken (ज़, फ़).
   - English words, including English loanwords said as English (phone, meeting, laptop) → **Latin**, normal English spelling.
   - Personal and company names → **Latin** (matches keyterm lists and how the operator searches).
   - Numbers → digits (matches `smart_format`).
   - Fillers (um, uh, hmm, हम्म) → omitted. Unintelligible or overlapped speech that cannot be resolved → omitted.
   - One line per speaker turn, `S<n>: …`. Labels only need to be consistent within the clip, because scoring uses the best speaker mapping.
5. `score` validates refs mechanically: every line matches `^S\d+: `, and every token is single-script (Devanagari or Latin). It refuses to score `.draft.txt`.

**Rationale:** Writing references from scratch takes several times longer than correcting a draft. A draft anchors the corrector toward that draft's wording, though, so alternating the source and reporting scores **split by bootstrap source** makes the bias visible. If a config wins only on clips it bootstrapped, the result is flagged `BOOTSTRAP-BIAS` (see D-11). Devanagari for Hindi plus Latin for English is the natural way Hinglish is written and is what `multi` is expected to emit (UNVERIFIED until run). The script-insensitive metric (D-09) keeps the convention from deciding the WER result.

**Operator time (estimate, not measured):** correcting Hinglish takes roughly 4–6× real time, so ~30 min of audio ≈ **2–3 h of operator work**. This is the largest operator cost in Phase 1. The fallback is 4 clips / 20 min (`en-multi`, `hi-multi`, `hg-solo`, `hg-multi-b`) ≈ 1.5–2 h (see Open Questions).

**Claude's discretion:** draft line wrapping, the single-script lint, an optional per-clip "corrected by / date" header.

---

## D-09 WER/CER for mixed-script Hinglish

**Selected:** report three accuracy numbers per clip and pooled per language class. Pooled means total errors ÷ total reference words, not a mean of clip WERs.

| Metric | Definition | Use |
|---|---|---|
| **WER_strict** | jiwer WER on `norm()` tokens | English guard; transparency (penalises "wrong script") |
| **WER_skel** (primary) | jiwer WER on `skel()` tokens of both sides | **Decision metric** for the default mode |
| **CER_skel** | jiwer CER on the space-joined `skel()` strings | Tie-break / cross-check (partial credit) |

`norm(text)` → NFC → lowercase → split on whitespace → per token, delete Unicode category `P*` chars (this covers `।` and `॥`, keeps matras, which are `M*`) → drop empty tokens and the filler set `{um, umm, uh, uhh, hmm, hm, mm, हम्म}`.

`skel(token)` is applied per token, so the 1:1 token mapping is kept for speaker and script scoring:
1. Input is the `norm()` token (already NFC, lowercase, no punctuation). NFC makes nukta letters consistent: U+0958–U+095F are composition exclusions, so both precomposed and decomposed input end as base + U+093C.
2. Map candra vowels ऑ→ओ, ॉ→ो, ॅ→े, ऍ→ए, because ITRANS leaves them raw (V19).
3. Add a virama to a word-final bare consonant (optionally + nukta): `([क-ह])(़?)$` → `\1\2्`. This is Hindi schwa deletion (कल → kal, not kala).
4. `indic_transliteration.sanscript.transliterate(t, DEVANAGARI, ITRANS)`. Latin passes through.
5. Map `M` (anusvara) and `.N` (chandrabindu) → `n`, then lowercase.
6. Delete everything not `[a-z0-9]`.
7. Fold, in order: `ph→f, aa→a, ee→i, ii→i, oo→u, uu→u, ei→e, w→v, z→j, q→k`.
8. Collapse repeated letters (`(.)\1+ → \1`).

Prototype results (scratch, this session; ref = `मेरा Phone number है, कल meeting में बात करेंगे।`):
- romanised hypothesis `mera phone number hai kal meeting mein baat karenge` → **WER_skel 0.0**
- gender error `मेरी …` → WER_skel 0.111 (1 of 9: inflection errors still count, as they should)
- all-Devanagari hypothesis `मेरा फ़ोन नंबर है कल मीटिंग में …` → WER_skel 0.222, CER_skel 0.085 (`fone`≠`fon`, `number`≠`nanbar`)

**Known limit (documented, not fixed):** an English word written in Devanagari never matches its English spelling exactly (फ़ोन→`fon` vs phone→`fone`). WER_skel therefore under-credits a config that writes English words in Devanagari (likely `language=hi`, UNVERIFIED). CER_skel gives partial credit. The decision rule (D-11) treats a WER_skel lead that CER_skel contradicts as a tie, and the operator reads the diff samples. English grapheme-to-phoneme conversion was rejected as heavy and still lossy. A pure consonant skeleton was rejected because it hides mera/meri errors.

**Libraries:** `jiwer==4.0.0` (Apache-2.0; `process_words` gives alignments + WER, `cer`) and `indic-transliteration==2.3.83` (MIT; **no extras**: extras pull AGPL aksharamukha, V18). Both are dev-tool dependencies only, never in the app.

**Rationale:** SC-2 asks for word error rate. Plain WER would charge a correct Hindi word in Latin script as an error, so recognition and script are measured separately: WER_skel for recognition, D-12's script consistency for script. `skel()` also becomes the **reference spec for the Phase-5 index-time search normaliser** (romanised query ↔ Devanagari transcript). The Kotlin port must reproduce its synthetic test vectors.

**Claude's discretion:** the filler list, fold-table order tweaks backed by a synthetic test vector, and implementation details. Every rule must keep `skel()` output matching `^[a-z0-9]*$` (asserted).

---

## D-10 Speaker-accuracy metric

**Selected:** **word-level speaker accuracy** (WDER-style), computed from the same text reference. No timestamps in the reference.
- Hypothesis tokens come from `results.channels[0].alternatives[0].words[]` (`punctuated_word`, `speaker`, `language`), not from the transcript string, so each token carries its speaker.
- Align `skel(ref)` and `skel(hyp)` with `jiwer.process_words`. For every aligned pair in `equal` and `substitute` chunks, take (ref speaker, hyp speaker).
- Find the best injective map hyp-speaker → ref-speaker ∪ {none} by **exhaustive `itertools.permutations`** (exact). If Deepgram returns more than 8 speakers for a clip, the clip is scored as a **speaker-count failure** and reported loudly instead of being searched (golden clips have ≤ 4 real speakers).
- **SpeakerAcc** = agreeing pairs ÷ aligned pairs. Also report **ΔSpeakers** = |hyp speakers − ref speakers| per clip.
- Single-speaker clips report ΔSpeakers only (accuracy is trivially 1.0 after mapping).

**Rejected:** DER via `pyannote.metrics` 4.2.0. It needs time-stamped reference turns (RTTM), which multiplies operator effort, and pulls numpy, pandas, scipy and scikit-learn. A pure turn-label accuracy was also rejected, because turn boundaries differ between configs.

**Rationale:** SC-2 says "speaker accuracy". The product shows speaker labels on words (STT-02), so word-level attribution is the property the user sees. It costs nothing beyond the text reference the operator already writes. All configs use the same pinned diarizer (`diarize_model=v2`), so differences should be small. A large spread would itself be a finding.

**Claude's discretion:** whether to also print a per-clip confusion matrix (counts only).

---

## D-11 Deepgram request matrix and default-mode decision rule

**Selected:** every request is `POST https://api.deepgram.com/v1/listen` with these **fixed options**:
`model=nova-3&smart_format=true&diarize_model=v2&utterances=true&mip_opt_out=true`
- `diarize_model=v2`, not `diarize=true`: `diarize` is deprecated and routes to v1, and setting both is rejected (V4). Pinning `v2` rather than `latest` keeps re-runs comparable. Record `metadata.diarize_info.arch` and `metadata.model_info` in the meta file.
- `smart_format` covers punctuation (V5). Do not send `punctuate`.
- `mip_opt_out=true`: this is the operator's private audio (V7). Apply it to product requests too (Phase 3).
- No `paragraphs` and no `filler_words` (default false, consistent with the reference convention).

| Config | Varying params | Runs on | List $/min |
|---|---|---|---|
| **C1** | `language=multi` | 6 clips + `hg-1h` | 0.0052 |
| **C2** | `language=multi&language_hint=hi&language_hint=en` | 6 clips + `hg-1h` | 0.0052 |
| **C3** | `language=hi` | 6 clips + `hg-1h` | 0.0043 |
| **C4** | `detect_language=true` (unrestricted, because production must support every Deepgram language) | 6 clips | ≤0.0052 (UNVERIFIED rate) |
| C5 (optional) | winner of C1/C2 + `keyterm=…` ×N + `redact_usage=true` | 6 clips | 0.0052+0.0013 |

C4 doubles as the **monolingual-English control** on the English clips, because it should detect `en`. Record `detected_language` and `language_confidence` per clip, which shows whether detection picks `hi` or `en` for Hinglish. C5 runs only if the operator supplies ≥ 5 keyterms. Its result informs STT-05 (Phase 3) cost/benefit; it does not decide the default.
**Excluded:** Nova-2 `hi` (contingency only, run if C3 is unusable), `en`/`en-IN` (C4 covers it), legacy `hi-Latn` (nova-1/base only, V10).

**Decision rule (applied mechanically by `score`, printed with the verdict):**
1. On the decision set (Hindi + Hinglish clips), take pooled WER_skel for C1–C4.
2. Candidate M = whichever of C1 or C2 has the lower pooled WER_skel. If C2 is not at least 1.0 pp better, M = C1, because hints add an assumption about the language mix.
3. **Default = M** unless C3 or C4 beats M by **> 2.0 pp** pooled WER_skel **and** also has the lower WER_skel on a **majority of decision clips** **and** CER_skel agrees in direction. Otherwise the gap is treated as noise or skeleton artefact, and `multi` stays, as STT-03 presumes.
4. If C3 wins under rule 3: `language=hi` cannot be the global default, because it would break English and other-language recordings. Then:
   - if C4 detects `hi` on all Hinglish clips and is within 1 pp of C3, the **default is `detect_language=true`**;
   - otherwise the **default stays M** and the evidence recommends that the operator pins `hi` per recording or globally (allowed by STT-03).
5. **English guard:** the chosen default's pooled WER_strict on English clips must be ≤ C4's (monolingual `en`) + 2.0 pp. If it fails, report it and ask the operator. Do not auto-switch.
6. **Speaker guard:** the chosen default's pooled SpeakerAcc must be within 3 pp of the best config. Otherwise flag it.
7. **BOOTSTRAP-BIAS flag:** if the winner leads only on clips bootstrapped from itself, flag it, and the operator re-listens to the two largest-disagreement passages before the verdict stands.

**Rationale:** STT-03 (REQUIREMENTS.md:21) names `multi` as the presumptive default and requires the choice to be measured. With ~3,000 decision words, one word ≈ 0.03 pp, so noise is dominated by clip-to-clip variance, not word count. Hence the per-clip majority requirement plus a 2 pp absolute margin. Recognition decides first, because misrecognised words cannot be repaired later, while script can be normalised at index time (D-12). `language_hint` (V2) is new and directly targets the operator's case, so it gets its own config at no extra cost.

**Claude's discretion:** the `Content-Type` header (`audio/*`, from the ffprobe codec); HTTP timeout ≥ 900 s; concurrency of 1 (sequential keeps the ledger simple).

---

## D-12 Output-script policy and script consistency

**Selected:**
- **The stored transcript is always the verbatim output of the chosen mode, never rewritten.** Re-transcription (STT-06) and manual edits stay meaningful. The "policy" describes what users will see and what search must normalise.
- **Script consistency** (measured on the default config, reported for all configs): over aligned `equal` pairs (correctly recognised words, by skeleton), with the ref token's script known (Devanagari block U+0900–U+097F vs Latin):
  - **Hc** = % of Hindi (Devanagari-ref) words emitted in Devanagari
  - **Ec** = % of English (Latin-ref) words emitted in Latin
- **Decision rule:**

| Measured on default | Policy | Consequence |
|---|---|---|
| Hc ≥ 90 % and Ec ≥ 90 % | **P1 codemix**: Hindi in Devanagari, English in Latin, as emitted | Display as-is |
| Ec < 90 % (English rendered in Devanagari) | **P2 Devanagari-dominant**, as emitted | Display as-is; Latin queries rely on skeleton search |
| Hc < 90 % (Hindi rendered in Latin) | **P3 romanised**, as emitted | Display as-is |
| both < 90 % / inconsistent | **No policy**: flag to operator | Operator reads 3 sample passages and decides |

- **In every case**, search indexes raw text **and** the Latin `skel()` form, so a romanised query finds Devanagari text and the other way round. This is a Phase-5 build item, with `skel()` as the spec (D-09). Building romanised *display* rendering (STT-10 dual rendering) is v1.x and out of scope.

**Rationale:** Deepgram has no Nova-3 romanised-Hindi output option (`hi-Latn` is legacy only, V10), so the policy is in practice chosen by which mode wins D-11. Rewriting stored text would be lossy and would fight STT-06. The 90 % bar means at most about 1 word in 10 displays in the "other" script, which is roughly the point where a transcript looks visibly messy (a judgment threshold, stated as such). SUMMARY.md:326 asks what output-script policy the winner "dictates": this rule answers that mechanically.

**Claude's discretion:** whether to also report Deepgram's per-word `language` tag agreement (free diagnostic, not used in the decision).

---

## D-13 Token count of a 1-hour Hinglish transcript

**Selected:**
- **Input:** cached Deepgram JSON for `hg-1h` under the **default config** and under **C3** (script extremes: Devanagari tokenises differently, SUMMARY.md:327 estimates 13K–50K). Both are already paid for in the matrix.
- **Endpoint:** `POST https://api.anthropic.com/v1/messages/count_tokens`, headers `x-api-key`, `content-type: application/json`, `anthropic-version` = the value in the live docs example (`2026-10-21` today, V11). It is free (V11).
- **Models:** `claude-opus-5-5`, `claude-sonnet-5-5`, `claude-haiku-5-5`. Each counts under its own tokenizer, at no cost.
- **Two serializations**, both built from `results.utterances[]`:
  - **S1 prompt-lines** (the summary-call shape): one user text block, one line per utterance:
    `[HH:MM:SS] S<speaker>: <utterance transcript>`
  - **S2 citations document** (the Ask/citations shape, PITFALLS.md:181): one `document` block, `source: {type: "content", content: [{type: "text", text: "[u<idx> <HH:MM:SS>-<HH:MM:SS> S<speaker>] <utterance transcript>"}, …]}`, `citations: {enabled: true}`.
- **Request body:** `{"model": M, "messages": [{"role": "user", "content": [<S1 or S2 block>, {"type": "text", "text": "Summarize."}]}]}`, no system prompt.
- **Baseline subtraction:** also count the same body with an empty transcript (S1: empty text line; S2: one empty-ish block). Report **transcript tokens = total − baseline**, normalised to **tokens per audio hour** (× 3600 / duration).
- **Output table:** 2 configs × 2 serializations × 3 models = 12 numbers, plus Opus 5.5 input cost per hour = tokens × $4/MTok (and $0.20/MTok cached).
- Responses are cached as `cache/<sha>/tokens-<model>-<S1|S2>-<config>.json`, so `score` stays fully offline.

**Rationale:** SC-2 demands the count be measured. Counting is free and model-specific (the tokenizer changed with Opus 4.7, V11), so all three planned models are counted rather than extrapolated. S1 and S2 are the two shapes later phases actually send, so the S2 − S1 overhead tells Phase 4/5 what citations cost. Running the count on both the default and C3 output bounds the script effect without extra Deepgram spend.

**Privacy note:** count_tokens sends transcript text to Anthropic on the operator's own key, the same data flow as the product's summaries. It is listed as an operator confirmation below.

**Claude's discretion:** the exact empty-baseline shape; whether to also count a bare-text S0 (not required).

---

## D-14 Scoring harness

**Selected:** **Python, single file**, permanent dev tool at **`tools/stt-eval/`** (the `tools/` precedent is ARCHITECTURE.md:177).
```
tools/stt-eval/eval.py            # subcommands: transcribe | bootstrap | tokens | score
tools/stt-eval/requirements.txt   # pinned via `uv pip compile --generate-hashes` (jiwer, indic-transliteration — no extras)
tools/stt-eval/test_eval.py       # synthetic self-check, plain asserts, no private data
```
- **HTTP via stdlib `urllib.request`.** No `requests`, no Deepgram or Anthropic SDK.
- **`transcribe`** is the only command that spends money:
  - The cache key is `cache/<sha256(audio bytes)>/<config_name>-<sha256(canonical sorted query string)[:12]>.json`. Any parameter change makes a new entry, so a stale response is never reused under new settings.
  - **Cache hit → skip** (never re-pays). `--refresh <config>` is the only way to re-pay, used deliberately when Deepgram updates the model.
  - Before every paid request, compute projected cost = ffprobe duration × list rate. **Abort if ledger total + projected > `HOLO_STT_CAP_USD` (default 5.00)**.
  - On HTTP 200 only: write raw JSON atomically (tmp + `os.replace`) plus `.meta.json` (query, wall-clock ms, status, timestamp, `request_id`), then append to `ledger.jsonl` `{ts, clip, config, duration_s (from response metadata), list_usd}`.
  - A non-200 writes nothing to the cache, prints status + body, exits non-zero.
  - Timeout is 900 s.
- **`bootstrap`** writes `refs/<id>.draft.txt` (D-08).
- **`tokens`** runs the D-13 counts, cached.
- **`score`** is **offline only**: it imports no network code path, and the self-check asserts this by stubbing `urllib.request.urlopen` to raise. It fails loudly if any expected cache file or reference is missing (no silent skipping). It prints a Markdown table of aggregate metrics, the D-11/D-12 verdict lines, the 1-hour processing time, the D-13 token table and the ledger total, and writes `results/<ts>.json` to the data dir.
- **The SC-2 re-runnable command:**
  ```
  uv run --no-project --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score
  ```
  The shape was verified in scratch (V20). Its stdout is pasted verbatim with the command into the phase evidence file (D-28 owns the format).
- **Keys** come from env only, populated from the Keychain at the call site. The operator stores them once, and `security` prompts for the value, so Claude never types it:
  `security add-generic-password -s holo-deepgram -a "$USER" -w` (operator, interactive), then
  `DEEPGRAM_API_KEY=$(security find-generic-password -s holo-deepgram -w) uv run … eval.py transcribe`.
- **Self-check `test_eval.py`** (runs in CI once D-22 exists): skel vectors from D-09 (romanised = codemix → 0; mera/meri → 1 error; ऑफिस → ASCII), every `skel` output matches `^[a-z0-9]*$`, speaker-label permutation invariance (swap S0/S1 → SpeakerAcc unchanged), script-consistency on a 4-token synthetic case, and the offline guarantee of `score`.
- **Cost reconciliation:** list-price ledger, plus Deepgram project balance before and after the paid run (`GET /v1/projects/{id}/balances`; if the key's role cannot read balances, the operator screenshots Console → Usage). A ledger number is labelled **LIST-PRICE ESTIMATE**. Only the balance delta is "measured" (anti-fabrication).

**Rationale:**
- Why Python over a Kotlin/JVM CLI: there is no JDK on this Mac today (BRIEF verified facts), and the metric and transliteration libraries are Python, both verified installable on Python 3.15 (V18).
- The harness is not product code, so it does not need the KMP build.
- Splitting `transcribe` (pays) from `score` (pure) is what makes "re-runnable" safe: a re-run cannot spend.
- Content-addressing by audio hash + query keeps the cache correct across file renames.

**Claude's discretion:** argument parsing (stdlib `argparse`), table layout, whether `transcribe` takes `--only <clip|config>`.

---

## D-23 Anthropic Java SDK on Android spike

**Selected:**
- **Where:** a non-shipping **`spike` build type** in `:androidApp`, `initWith(release)`, with `isMinifyEnabled = true` (**R8 on**, because the real risk is shrinking or reflection, V15), debug-signed and not debuggable. Code lives in `androidApp/src/spike/kotlin/…/SdkSpikeActivity.kt`, and the activity is declared only in `src/spike/AndroidManifest.xml`. The SDK is a dependency of `:shared` `jvmCommon` as in the product. **Ktor's OkHttp engine must be on the same runtime classpath**, so the spike proves the SDK on **OkHttp 5.5.1**, the version the product will actually resolve (V16). Record `./gradlew :androidApp:dependencies --configuration spikeRuntimeClasspath | grep -E "okhttp|jackson|anthropic"` in the evidence.
- **Model:** `claude-haiku-5-5` for all three checks (cheapest; supports structured outputs, V13; cache minimum 512 tokens, V12). Use `Model.of("claude-haiku-5-5")` if the enum lacks the constant. The SDK code path does not depend on the model.
- **Client:** `AnthropicOkHttpClient.builder().apiKey(BuildConfig.SPIKE_ANTHROPIC_KEY).build()`. `fromEnv()` is meaningless on Android.
- **Three checks, run sequentially on launch, each logging one line under the logcat tag `HoloSpike`:**
  1. **STREAM:** `createStreaming(params)` with `maxTokens(300)`, a prompt asking for ~150 words, `MessageAccumulator`. PASS = ≥ 2 `content_block_delta` events **and** first-delta time is ≥ 100 ms before the last (proves the response is not buffered) **and** `stop_reason` is present. Log `STREAM PASS deltas=N first_ms=X last_ms=Y`.
  2. **STRUCT:** `.outputConfig(SpikeOut::class.java)` with `class SpikeOut { var title: String = ""; var items: List<String> = emptyList() }`. Public getters/setters and a no-arg constructor are the Jackson-safe Kotlin shape; a data class may need jackson-module-kotlin, and if the executor tries one, record the result. Add a keep rule for `SpikeOut` if R8 strips it, and record the rule. PASS = parsed `title` non-empty and `items` non-empty.
  3. **CACHE:** a system block of a fixed ~1,500-token text (deterministic, clears the 512 minimum with margin) with `cache_control` ephemeral. Make two calls, the second only after the first has returned (V12: the cache is available after the first response starts). PASS = call 1 `cacheCreationInputTokens > 0`, call 2 `cacheReadInputTokens > 0`. Log both usage objects' numbers.
- **Key injection (never committed):** the operator creates a dedicated key in an Anthropic workspace `holo-phase1` with a **$5 monthly spend limit** (V17) and stores it in the Keychain (`-s holo-anthropic`). The build reads `providers.environmentVariable("ANTHROPIC_API_KEY")` into a `buildConfigField` **only for the `spike` build type** (needs `buildFeatures.buildConfig = true`). The build fails if the variable is absent:
  `ANTHROPIC_API_KEY=$(security find-generic-password -s holo-anthropic -w) ./gradlew :androidApp:assembleSpike`
  The key exists only inside the spike APK under `build/` (gitignored) and on the operator's phone. After the verdict: `adb uninstall <spike appId>` + `./gradlew clean`, and optionally revoke the key.
- **Evidence:** the `assembleSpike` output showing the R8 task (`minifySpikeWithR8`) ran, `adb shell getprop ro.product.model`, `adb install` output, and `adb logcat -d -s HoloSpike:I`, all with the exact commands.
- **Verdicts:**
  - **GO:** all 3 PASS on the Fold8, R8 on, OkHttp 5 resolved.
  - **GO-with-rules:** PASS after adding keep rules; the rules are recorded and carried into product ProGuard config.
  - **NO-GO:** the SDK fails on ART or under OkHttp 5 and the cause is not fixable within the spike. Fallback: a hand-written Ktor Messages client in `commonMain` (SSE streaming, kotlinx.serialization, `cache_control`, `output_config`) behind the same 3-method `LlmProvider` on **both** platforms. Never split SDK-on-desktop / Ktor-on-Android.

**Rationale:** CLAUDE.md lists Android runtime support as UNVERIFIED (anthropic-java row). The SDK ships R8 rules (V15) but uses Jackson reflection for structured outputs on *our* classes. Its declared OkHttp is 4.12.0 while Ktor forces 5.5.1 (V16). A debug-build spike, or one without Ktor on the classpath, would prove a configuration we never ship. A build-type source set keeps spike code out of release and debug, needs no UI interaction (`am start` or the launcher), and is deleted cleanly. Haiku keeps the spike at fractions of a cent per run.

**Claude's discretion:** activity vs `Application.onCreate` trigger, prompt text, the filler text for the cache check, and coroutine vs blocking calls on a background thread (never the main thread).

---

## D-27 (overlap) Spike code fate

**Selected:** **no standalone throwaway projects.** Every spike runs **inside the product scaffold** in a non-shipping source set or test, and its fate follows one rule:
- **The spike proves a property the product keeps depending on → it stays as a test** (e.g. FTS5 trigram in `jvmTest` + device test; the `tools/stt-eval` harness, re-run whenever Deepgram changes models, per PITFALLS.md:139).
- **The spike only chose between options → delete it after the verdict**, recording the deleting commit hash in the evidence file (e.g. the playback-library comparison).
- The D-23 `spike` build type stays until the first phase that ships SDK calls in the product release build has its own minified device check. That phase's plan names the deletion.
- Exception already in the research: `tools/plaud-probe/` is a throwaway CLI (ARCHITECTURE.md:177).

**Rationale:** a spike in a separate Gradle project re-solves build configuration and proves nothing about the product build. The OkHttp 4/5 resolution (V16) and R8 are exactly the kind of thing that differs. The opposite failure, spikes grown into product modules, is avoided because spike code never sits in `main` source sets.

**Claude's discretion:** naming of the spike source sets and the evidence wording.

---

## D-33 Phase 1 spend cap

**Selected:** **Deepgram hard cap $5.00** (from the $200 free credit, so $0 cash), enforced by the harness. **Claude hard cap $5.00**, enforced by the `holo-phase1` workspace monthly spend limit (V17). Both caps are about 3× the projections below.

**Deepgram projection (list price, V9; per-second billing; diarization not billed on pre-recorded):**
```
Golden set, 30 min per config:
  C1 multi           30 × 0.0052          = $0.156
  C2 multi+hints     30 × 0.0052          = $0.156
  C3 hi              30 × 0.0043          = $0.129
  C4 detect_language 30 × 0.0052 (worst)  = $0.156
  C5 keyterm (opt.)  30 × (0.0052+0.0013) = $0.195
                                    subtotal $0.792
hg-1h, 60 min, C1 + C2 + C3:
  60 × 0.0052 + 60 × 0.0052 + 60 × 0.0043
  = 0.312 + 0.312 + 0.258          subtotal $0.882
Projected total                             $1.674
Contingency: 2 replacement clips (10 min × 5 configs ≈ $0.29) + Nova-2 hi on 30 min
  (≈ 30 × 0.0058 = $0.174, using the pricing FAQ's $0.35/h streaming figure; pre-recorded rate UNVERIFIED) ≈ $0.46
Projected with contingency                  ≈ $2.14  → cap $5.00
```

**Claude projection (V14):**
```
count_tokens (D-13): 12 calls + 12 baselines → $0 (free)
D-23 spike on Haiku 5.5, per full run:
  stream   ~50 in, ~300 out   : 50×0.10/1e6 + 300×0.50/1e6       ≈ $0.00016
  struct   ~80 in, ~100 out   : ≈ $0.00006
  cache    1,550 in ×2, ~20 out×2:
           write 1,500×0.125/1e6 + read 1,500×0.01/1e6 + 100×0.10/1e6 + 40×0.50/1e6 ≈ $0.00023
  per run ≈ $0.00045 → 50 runs (R8 iteration) ≈ $0.02
Optional sanity summary of hg-1h on Opus 5.5 (not required by SC):
  ~40K in × $4/MTok + ~7K out × $20/MTok = $0.16 + $0.14 = $0.30
Projected total ≈ $0.35 → cap $5.00 (2.5 % of the $200/month credit)
```

**Rationale:** the costs are trivial next to the credits. The caps exist to catch a runaway loop (a bug re-paying in a cycle), not to ration measurement. A provider-side cap (Anthropic workspace limit) is stronger than a code-side one. Deepgram has no per-key spend limit that I verified, so the harness ledger is the guard there.

---

## Trust contracts (must stay true for these decisions to hold)

- **T-01** The Deepgram parameters in V1–V7 behave as documented on 2026-12-01. Any HTTP 400 on a matrix request means **stop and re-verify the docs**. Never drop a parameter to make the call pass.
- **T-02** Pre-recorded prices are mono $0.0043/min, multi $0.0052/min, keyterm +$0.0013/min, and diarization is not billed. The balance delta must land within ±15 % of the ledger. Otherwise `mip_opt_out`/`detect_language` pricing differs, and D-33 is restated.
- **T-03** `score` never touches the network and never reads `.draft.txt`. Cache entries are immutable and keyed by audio hash + full query. A cached response is never edited.
- **T-04** Only the operator edits references, and listens to the whole clip to do it.
- **T-05** `skel()` is token-preserving (1 in → ≤ 1 out) and ASCII-only. `test_eval.py` asserts both.
- **T-06** Golden audio, references, cached JSON, ledger and results live only under `$HOLO_GOLDEN_DIR`, never in git. The repo evidence holds aggregate numbers only.
- **T-07** The D-23 spike runs with R8 on, on the Fold8, with Ktor's OkHttp engine on the same classpath. A pass on a debug build or a Ktor-less classpath does **not** count.
- **T-08** count_tokens is free and counts under the passed model's tokenizer (V11). If either stops being true, D-33 and D-13 are restated.
- **T-09** Harness dependencies are pinned and resolved with **no** `indic-transliteration[extras]`, so AGPL aksharamukha is never in the lock. The D-30 owner may grep `tools/stt-eval/requirements.txt` for `aksharamukha` as part of the AGPL check.
- **T-10** The spike's API key exists only in the Keychain, the env var of one shell command, the spike APK under `build/`, and the phone until uninstall. gitleaks pre-commit is active before any commit (D-31).

## Canonical refs

- ROADMAP.md:44 (SC-2), :46 (SC-4) · REQUIREMENTS.md:21 (STT-03), :23 (STT-05), :26 (STT-11) · PROJECT.md:83, :85 · SUMMARY.md:10–12 (overrides), :326–327 (open questions 7–8) · PITFALLS.md:127–146 (Pitfall 6), :139, :181 · ARCHITECTURE.md:177
- Deepgram: docs/multilingual-code-switching.md · docs/nova-3-language-prompting.md · docs/language-detection.md · docs/diarization.md · docs/utterances.md · docs/keyterm.md · docs/redact-usage.md · docs/smart-format.md · docs/models-languages-overview.md · docs/pre-recorded-audio.md · docs/the-deepgram-model-improvement-partnership-program.md · reference/manage/billing/get.md · https://deepgram.com/pricing (all under https://developers.deepgram.com/ unless a full URL is given)
- Anthropic: build-with-claude/token-counting.md · prompt-caching.md · structured-outputs.md · about-claude/pricing.md · api/sdks/java.md · manage-claude/workspaces.md (all under https://platform.claude.com/docs/en/) · https://github.com/anthropics/anthropic-sdk-java (v3.16.0)
- Maven Central POMs: `com.anthropic:anthropic-java-client-okhttp:3.16.0`, `anthropic-java-core:3.16.0`, `io.ktor:ktor-client-okhttp-jvm:3.6.2`
- PyPI: jiwer 4.0.0 (Apache-2.0) · indic-transliteration 2.3.83 (MIT) · aksharamukha 2.3 (AGPL-3.0, avoid) · pyannote.metrics 4.2.0 (rejected)

## Open questions only the operator can answer

1. **Golden-set size:** 30 min / 6 clips (~2–3 h of your correction time; recommended) or 20 min / 4 clips (~1.5–2 h)?
2. Do you have a **Hindi-dominant multi-speaker** recording, or should `hi-multi` become a third Hinglish clip?
3. Do you have a **60-minute or longer Hinglish recording** for the token count?
4. **Keyterms:** give ≥ 5 names or jargon terms to run C5, or skip it?
5. Is the **codemix-v1 convention** OK, in particular names in Latin script?
6. **Data flow confirmation:** golden audio goes to Deepgram (with `mip_opt_out=true`), and the 1-hour transcript text goes to Anthropic `count_tokens`, both on your own keys. This is the same flow as the product.
7. **Keys:** create the Deepgram key and an Anthropic key in a new workspace `holo-phase1` with a $5 monthly limit, then store both with `security add-generic-password -s holo-deepgram|holo-anthropic -a "$USER" -w` (it prompts; Claude never sees you type). Can the Deepgram key read project balances, or will you screenshot Console → Usage instead?
