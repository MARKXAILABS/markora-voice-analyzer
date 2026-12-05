# D-public-golden-set: public speech data to replace the operator's recordings (SC-2)

Researched 2026-12-02. No audio was downloaded. Only metadata calls were made: HF API JSON, datasets-server JSON, parquet footers and non-audio columns read by HTTP range, a 4–16 KB range read of tar.gz heads to read tar/WAV headers, and 44-byte WAV header range reads.
Confidence: **HIGH** = read at the source today. **MEDIUM** = read today but indirect or derived. **UNVERIFIED** = not read today.

---

## 1. Deepgram language list (today)

Source: https://developers.deepgram.com/docs/models-languages-overview.md (raw markdown, parsed by script). HIGH.

**Nova-3 monolingual** (`model=nova-3`, `language=<code>`): 148 codes covering 99 base languages.
ab, ady, af/af-ZA, ak, sq, am, ar (+ar-AE, ar-SA, ar-QA, ar-KW, ar-SY, ar-LB, ar-PS, ar-JO, ar-EG, ar-SD, ar-TD, ar-MA, ar-DZ, ar-TN, ar-IQ, ar-IR), hy, as/as-IN, az, eu, be, bn, brx, bs, bg, ca, ckb, zh-HK, zh/zh-CN/zh-Hans, zh-TW/zh-Hant, hr, cs/cs-CZ, da/da-DK, dv, nl, mhr, en/en-US/en-AU/en-GB/en-IN/en-NZ, et, fi, nl-BE, fr/fr-CA, gl, ka/ka-GE, de/de-DE/de-AT, de-CH, el, gu/gu-IN, ha, he, **hi**, hu, is/is-IS, id, it, ja, kbd, kab, kln, kn, ks, kk/kk-KZ, rw, kok, ko/ko-KR, ky, lv, lt, lg, luo, mk, ms, ml, mr, mn, ne, kmr, no, or, ps/ps-AF, fa, pl, pt/pt-BR/pt-PT, pa/pa-IN, ro, ru, sat, sr, sd, si, sk, sl, nr, es/es-419, sw, sv/sv-SE, tl, dav, ta, te, th/th-TH, tn, tr/tr-TR, uk, ur, ug, uz/uz-UZ, ve, vi, cy, fy, yo, zu.

**Nova-3 multilingual** (`model=nova-3&language=multi`, optional repeatable `language_hint`): the page says "Nova-3 multilingual supports 55 languages" (63 codes).
af, ar, be, bn, bs, bg, ca, zh-HK, zh/zh-CN/zh-Hans, hr, cs, da, nl, en/en-US/en-GB/en-AU/en-NZ/en-IN/en-CA, et, fi, nl-BE, fr, gl, de, el, gu, he, **hi**, hu, id, it, ja, kn, ko, lv, lt, mk, ms, mr, no, fa, pl, pt, ro, ru, sr, sk, sl, es, sv, tl, ta, te, th, tr, uk, vi, xh, zu.
- `xh` and `en-CA` appear only in multi, not in the monolingual list.
- `language_hint` applies only with `language=multi`. A code outside the table returns HTTP 400 `INVALID_QUERY_PARAMETER`. Responses carry `languages` and `languages_hinted`.
  Sources: https://developers.deepgram.com/docs/multilingual-code-switching.md and https://developers.deepgram.com/docs/nova-3-language-prompting.md. HIGH.
  This confirms D-11's C2 syntax `language=multi&language_hint=hi&language_hint=en`.

**Nova-2-only languages: none.** All 54 Nova-2 general codes also appear in Nova-3. The one Nova-2-only entry is `multi` = "Multilingual (Spanish + English)". The English-only domain variants (nova-2-meeting, -phonecall, etc.) have no Nova-3 equivalent. HIGH (script set difference).
Consequence for D-08: Nova-2 `hi`/`en` drafts are still possible, but with public gold references they are no longer needed (see §7).

**Pricing** (https://deepgram.com/pricing, HIGH):
- Nova-3 pre-recorded PAYG costs $0.0043/min monolingual and $0.0052/min multilingual.
- Billing is per second. "There is no minimum duration and no rounding up to the next block."
- Pre-recorded diarization is included. The $200 free credit does not expire.

---

## 2. Multi-language source with gold transcripts → **Google FLEURS** (chosen)

| Item | Finding | Source / confidence |
|---|---|---|
| Access | `gated: False`, `private: False`. Anonymous `resolve/main` downloads work (tested). | `https://huggingface.co/api/datasets/google/fleurs` HIGH |
| Licence | YAML `license: cc-by-4.0`; card: "All datasets are licensed under the Creative Commons license (CC-BY)". | README at `https://huggingface.co/datasets/google/fleurs` HIGH |
| Attribution | The card asks you to cite: Conneau, Ma, Khanuja, Zhang, Axelrod, Dalmia, Riesa, Rivera, Bapna, "FLEURS: Few-shot Learning Evaluation of Universal Representations of Speech", arXiv:2205.12446 (2022). Suggested line: *"FLEURS © Google, CC BY 4.0, https://huggingface.co/datasets/google/fleurs (Conneau et al., 2022)"*. | README HIGH |
| Content | 102 languages (103 configs including `all`). Read speech of FLoRes sentences. Train speakers are disjoint from dev/test speakers. hi_in has train 2120, validation 239, test 418 rows. | README + `/size` HIGH |
| Coverage vs Deepgram | **78 FLEURS configs map to a Deepgram Nova-3 code. 54 of those are also in Nova-3 `multi`.** 24 FLEURS languages are not offered by Deepgram (ast, ceb, ff, ga, ig, jv, kam, kea, km, lb, ln, lo, mi, mt, my, nso, ny, oc, om, sn, so, tg, umb, wo). | script `map.py` against the Deepgram page, HIGH |
| Deepgram languages FLEURS lacks | 23 base languages: ab, ady, ak, brx, dav, dv, eu, fy, kab, kbd, kln, kmr, kok, ks, mhr, nr, rw, sat, si, sq, tn, ug, ve. Indic DiarBench (§4) fills brx, ks, kok, sat, which leaves **19 uncovered**. Leads I did not check: OpenSLR SLR52 Sinhala ASR, SLR76 Basque, SLR32 Setswana TTS, SLR22 Uyghur (licences not read). Most of the 19 are Common Voice languages, which are out (see below). | MEDIUM |

**Fetch method that works today**
- The datasets-server `/rows` and `/first-rows` endpoints **fail** for FLEURS. `rows?dataset=google/fleurs&config=hi_in&split=test&length=2` returns `"Parquet error: Scan size limit exceeded: attempted to read 309544781 bytes, limit is 300000000"`. en_us and ta_in fail the same way.
- The `refs/convert/parquet` file is a **single row group** (418 rows, 306 MB, footer read by range). A per-row range read is therefore not practical.
- **Working method, verified:** per-language files on `main`.
  1. `https://huggingface.co/datasets/google/fleurs/resolve/main/data/<cfg>/test.tsv` holds the transcripts (hi_in 473,366 B; en_us 367,864 B).
     Columns (tab-separated, no header, verified on hi_in): `sentence_id, wav_filename, raw_transcription (cased, punctuated), transcription (normalised), char-split, num_samples, GENDER`.
     There is no speaker-id column. Duration = `num_samples / 16000`. Sample durations were 9.36, 8.64, 6.66 and 8.28 s.
  2. `.../data/<cfg>/audio/test.tar.gz` holds the audio (hi_in 249 MB, en_us 290 MB, yue 479 MB, sd_in 622 MB).
     **Stream the head of the archive and stop after k members:** `curl -L -r 0-<N> URL | tar -xz` (a gzip stream decodes from the start).
     Verified: the first 4 KB decompress to the tar headers `test/` and `test/10011266027513218401.wav` (583,738 B). Its WAV header is **IEEE float32, mono, 16 kHz**, 9.12 s.
     About 0.6 MB per clip compressed (249 MB / 418 rows in hi_in), so k clips ≈ 0.6·k MB. Join WAV to transcript via the TSV `wav_filename`.
- The float32 WAV may need converting to PCM16/FLAC before upload. Whether Deepgram accepts float WAV is UNVERIFIED; converting with stdlib `wave` plus `array` is trivial.

**Mozilla Common Voice → OUT.** The HF repo `mozilla-foundation/common_voice_17_0` now contains only a README that says: "Effective October 2025, Mozilla Common Voice datasets are now exclusively available through Mozilla Data Collective". The Mozilla HF org README adds "developers will need to create an account on Mozilla Data Collective and agree to the new terms of service". `common_voice_23_0` returns an auth error. An account plus terms means we cannot use it. HIGH (https://huggingface.co/datasets/mozilla-foundation/common_voice_17_0, https://huggingface.co/spaces/mozilla-foundation/README).

---

## 3. Hindi-English code-switched (Hinglish) speech

### 3a. Primary: **Indic DiarBench, Hindi** (natural conversation; also the source for §4 and §5)
- **Repo:** `sarvamai/indic-diarbench` (original). The mirror `manojkumarcs/indic-diarbench` states "Audio is byte-identical". Both show `gated: False` and `license: cc-by-4.0`; the card says "released under the CC BY 4.0 license". HIGH (HF API + README).
- **Size:** the Hindi test split has 94 clips, 644.3 min in total, 1.217 GB of parquet. The clips come from 3 conditions: 53 near-field (an online meeting, one mic per speaker), 23 far-field (distant mic, reverb, noise) and 18 in-the-wild ("Curated from publicly available YouTube videos").
  Speakers per clip: 2 (37 clips), 3 (23), 4 (13), 5–9 (21). Durations range from 54 to 3,600 s (median 200 s). HIGH (non-audio parquet columns read by range: 904 KB).
- **Code-switching evidence:** 18,789 inline English glosses in 8,665 segments.
  The **transcript convention** is native Devanagari with the English word in Latin inside parentheses, e.g. `एग्ज़ैक्टली(exactly)` and `मार्केट (market)`. Numbers use the same pattern, e.g. `एक (1)` (seen in Konkani).
  Transcripts also contain tags (`[Vocalization]`, `[stutters]`), fillers (`हम्म`, `अ`) and `।`.
  The card says annotators produce "native-script" and "normalized (English words in Roman script, numerals in Arabic digits)" formats. The HF rows carry the inline-gloss form, from which the normalised form can be derived. HIGH.
- **Fetch one row, verified:** `https://datasets-server.huggingface.co/rows?dataset=sarvamai/indic-diarbench&config=Hindi&split=test&offset=<i>&length=1`. Offsets 0, 50, 55, 76 and 81 all returned OK; `length=50` fails with the scan limit.
  - Response fields: `audio[0].src`, a signed `cached-assets` WAV URL with `type: audio/wav`. Range reads work (HTTP 206); PCM16 mono 16 kHz.
  - Other fields: `recording_id` (mirror only; the original has `file_name`, which for in-the-wild clips is the YouTube id), `language`, `annotated_transcript[] {speaker_id, transcript, start_time, end_time}`, `dataset_type`, `sample_id`, `num_speakers`, `num_segments`, `duration_seconds`.
  - Example sizes: offset 50 = 115,197,308 B (3,600 s); offset 76 = 28,801,968 B (900 s).
- **Overlap:** the card states 16.6% overlap for Hindi. 3,850 adjacent segment pairs overlap. This matters for D-10 word-to-speaker scoring.
- **Avoid the in-the-wild rows.** They are YouTube-sourced, so a CC BY 4.0 label from the dataset authors may not clear the underlying video copyright (UNVERIFIED).
- **Useful anchor:** the card's baseline table gives Deepgram Nova-3 a duration-weighted cpWER of 63.2% and a DER of 32.0% across all 22 languages and conditions. This is not Hindi-specific. MEDIUM.

### 3b. Secondary: **MUCS 2021 Hindi-English (OpenSLR SLR104)** (technical-tutorial monologue, dense code-switching)
- Licence **CC BY-SA 4.0**. Hindi-English test archive: `https://openslr.trmal.net/resources/104/Hindi-English_test.tar.gz`, 443,929,204 B. An anonymous HTTP 200 with `Accept-Ranges` was received; no registration step is stated. Content: 5.18 h of test, 89.86 h of train, from "spoken tutorials on technical topics". HIGH (https://www.openslr.org/104/).
- The first tar member is `test/fpL6MBSZsci9dyAn.wav`: PCM16 mono 16 kHz, **13.05 min**. The test set therefore holds full-length recordings, with segments and transcripts presumably in Kaldi files later in the archive (UNVERIFIED layout).
- **Per-segment fetch without the 443 MB archive:** use the HF mirror `dianavdavidson/MUCS-Hinglish` (not gated). Its test split has 3,136 rows and `/rows` works. Fields: `audio[0].src`, `segment_id` (`<spk>_<rec>_<nnnn>`), `transcript`, `speaker_id`, `segment_part`, `ratio_english_words`, `english_words`, …
  Concatenating consecutive `segment_part`s of one recording gives a ~5-min clip.
  The mirror is labelled cc-by-4.0, but the original is **CC BY-SA 4.0**; follow the original. HIGH.
- **Script convention:** Hindi in Devanagari and English in **lowercase Latin**, with no punctuation. Some English terms are in Devanagari (`लिबर ऑफिस` = LibreOffice). Verified on 3 rows. HIGH.
- Other HF Hinglish speech sets found were gated (`screevoai/code-switch`, `sajalmadan0909/mucs-...`, `ai4bharat/Spoken-Tutorial` is auto-gated) or text-only. Out.

---

## 4. Multi-speaker conversational sets with speaker labels

**English: AMI Meeting Corpus.** CC BY 4.0: "All of the signals and transcription, and some of the annotations, have been released publicly under … CC BY 4.0". No account or terms step. HIGH (https://groups.inf.ed.ac.uk/ami/download/).
- **The official audio mirror returned HTTP 503 today** for every `AMICorpusMirror/amicorpus/<mtg>/audio/<mtg>.Mix-Headset.wav` I tried. `ami_public_manual_1.6.2.zip` (22.9 MB, word-level annotations) returned 200. Retry the mirror at download time.
- **Transcripts with speaker and times:** `edinburghcstr/ami` (cc-by-4.0, not gated). `/rows` works on sdm/test, 12,643 rows. Fields: `meeting_id, audio_id, text (UPPERCASE, no punctuation), audio[0].src, begin_time, end_time, microphone_id, speaker_id`.
  I read the ihm/test non-audio columns by range (1.04 MB) and found 16 test meetings. For the window **60–360 s**:

  | Meeting | Speakers | Words |
  |---|---|---|
  | EN2002a | 4 | 1,075 |
  | EN2002d | 4 | 1,113 |
  | IS1009b | 4 | 899 |
  | ES2004d | 4 | 836 |

- **Audio fetch for a 5-min excerpt:**
  - (a) Mirror Mix-Headset WAV, when the mirror is back. The page gives "~30M"; my estimate from duration is 60–70 MB (UNVERIFIED). Cut 60–360 s locally.
  - (b) Fallback with no mirror: pull the ihm per-utterance clips for that window through `/rows` (~150–250 small WAVs) and **sum them at their `begin_time` offsets** into a 300-s buffer. This reconstructs a headset mix, missing the room bed between utterances.
  - (c) `diarizers-community/ami` (cc-by-4.0) has whole-meeting audio per row but **no words**, `/rows` fails (scan limit), and it is ~300 MB per 6-meeting parquet. Last resort.

**Hindi: Indic DiarBench (§3a) is the answer.** It has natural multi-speaker Hindi/Hinglish with per-segment speaker labels and times, and it is open and not gated. A web search found no other open, account-free Hindi diarization set: DISPLACE needs registration (UNVERIFIED), and the Gram Vaani set is CC BY-NC.

---

## 5. ~60-minute Hindi/Hinglish file for D-13 token counting

Both options come from Indic DiarBench (CC BY 4.0, which allows copying and adapting with attribution).
- **Recommended:** concatenate near-field rows **73 (`hindi_nf_003`, 1,800 s, 4 spk, 10.7% English glosses)**, **74 (`hindi_nf_004`, 900 s, 4 spk, 14.0%)** and **77 (`hindi_nf_007` (corrected in 01-03: 2 spk), 900 s, 3 spk, 13.4%)**. That gives exactly 3,600 s, ≈115.2 MB of PCM16 (32,000 B/s). It does not overlap the decision set.
- **Alternative:** one continuous recording, row **50 (`hindi_ff_001`, 3,600 s, 9 spk, far-field, 6.9% English)**, 115,197,308 B (verified by Content-Range).
- Bonus: these come with gold references, so D-13 can also report WER on 60 minutes for free.

Row indices come from the mirror's parquet. Spot-checks at offsets 50, 55, 76 and 81 on `sarvamai/indic-diarbench` matched the same type, speaker count and duration, so the order is the same. MEDIUM-HIGH. Re-check `num_speakers` and `duration_seconds` before each download.

---

## 6. Proposed golden set

Store under `~/HoloGolden/` (never in git). Add `SOURCES.md` with licence, URL, row offset, sha256 and attribution per clip. Freeze the converted references (sha256) **before** any candidate call.

### 6a. Decision + guard set: runs on C1–C4 (D-11)

| ID | Source | Row / window | Speakers | Content | Audio |
|---|---|---|---|---|---|
| HI-1 | DiarBench Hindi `hindi_nf_012` | row 82, full | 2 | Hinglish, 10.2% EN | 300 s |
| HI-2 | DiarBench `hindi_nf_013` | row 83, full | 2 | **Hindi-dominant**, 2.7% EN | 300 s |
| HI-3 | DiarBench `hindi_ff_013` | row 62, full | 2 | far-field, 7.7% EN | 301 s |
| HI-4 | DiarBench `hindi_nf_005` | row 75, cut at 278.0 s (corrected in 01-03: 282.7 is inside segment 278.682–284.076; 278.0 sits in the 277.324–278.682 gap) | **3** in the first 300 s | 15.0% EN | ~283 s |
| EN-1 | AMI EN2002a | 60–360 s | **4** | spontaneous meeting | 300 s |
| EN-2 | AMI IS1009b | 60–360 s | **4** | meeting | 300 s |
| (opt) HE-5 | MUCS test, one tutorial | ~5 min of consecutive segments | 1 | dense technical code-switching | 300 s |

This meets D-07: 2 EN and 4 HI/Hinglish clips; at least 1 Hindi-dominant; all 6 clips have 2+ speakers and 3 have 3+. Total is **≈30 min (35 with HE-5)**.

### 6b. Coverage set: one smoke pass over "all Deepgram languages"; not a decision input

| Part | What | Audio |
|---|---|---|
| FLEURS | 78 languages × **2 test utterances** (~9.5 s each), concatenated per language with 1 s of silence | ≈24.7 min |
| DiarBench | Indic languages missing from FLEURS, shortest near-field row each: Bodo row 10 (48 s), Kashmiri row 4 (179 s), Konkani row 16 (56 s), Santali row 28 (113 s) | 396 s ≈ 6.6 min |

Two configs only:
- `language=<code>` for all 82 languages.
- `language=multi` for the 54 FLEURS languages in the multi list (≈17.1 min).

Running C3 (`language=hi`) on French would only waste money.

### 6c. Token file (D-13)
60 min (§5), transcribed with the top 2 settings.

### Deepgram cost, worst case at $0.0052/min (monolingual runs are really $0.0043)

| Block | Billed minutes |
|---|---|
| 6a without HE-5 | 30.0 × 4 = 120.0 |
| 6b | 31.3 + 17.1 = 48.4 |
| 6c | 60 × 2 = 120.0 |
| **Total** | **288.4 min × $0.0052 = $1.50** |

- With HE-5: +5 × 4 = 20 min → 308.4 min → **$1.60**.
- If the operator wants every clip, including 6b, on all 4 configs: (35 + 31.3) × 4 + 120 = 385.2 min → **$2.00**.
- Nova-2 reference drafts (D-08) are no longer needed, which saves about 30 min of billing.
- All of this fits inside the $200 free credit.

### Download estimate

| Item | Size |
|---|---|
| DiarBench decision rows (82, 83, 62: 9.6 MB each; 75: 28.8 MB) | 57.6 MB |
| DiarBench token rows (73, 74, 77) | 115.2 MB |
| DiarBench extra languages | ≈12.7 MB |
| FLEURS, k = 3 members streamed per language (one spare) | ≈140 MB |
| FLEURS test.tsv files (≈0.2–0.8 MB each) | ≈30 MB |
| AMI, 2 full Mix-Headset meetings (UNVERIFIED size; reconstruction route ≈15 MB) | ≈137 MB |
| MUCS optional | ≈10 MB |
| **Total** | **≈500 MB (≈380 MB via AMI reconstruction)** |

Taking 6c from `hindi_ff_001` instead costs the same 115 MB.

---

## 7. Caveats vs the original design

- **Read speech and meetings are not Plaud audio.** FLEURS is clean read sentences. DiarBench near-field is an online meeting with per-speaker mics, the easiest acoustics. Only the far-field rows (HI-3) resemble a recorder on a table, and nothing matches Plaud's call-recording (vibration-conduction) channel.
  WER on this set will likely be **optimistic** versus the operator's real recordings. Re-run the scorer on 2–3 real Plaud clips as soon as the device exists.
- **The D-08 reference flow changes.** References are now dataset gold, not operator-corrected Nova-2 drafts.
  A deterministic converter (DiarBench: Devanagari gloss → Latin, `(n)` → digits, strip `[...]` tags and fillers, one `S1:` line per turn) maps them to codemix-v1. The converter is code, so its rules decide the scores.
  Freeze it, hash its output, and keep a test in CI. The operator should OK that this replaces "operator corrects while listening".
- **Hinglish share is lower than the operator's speech is likely to be.** Hinglish shares are 2.7–15% English glosses in the decision clips, and the 60-min file is 7–14%.
  DiarBench also writes English in Devanagari plus a gloss, so script-neutral WER (D-09) must use the gloss side. D-12's script-share metric is measurable only through the glosses. MUCS (HE-5) adds a denser, Latin-English sample.
- **Possible training contamination.** FLEURS (2022) and AMI (2005–) are public and may be in Deepgram's training data (UNVERIFIED), which would flatter the C-settings on those clips.
  DiarBench was published in 2026 and Deepgram is a named baseline on it, so it is the cleanest decision source. It is also the set where overlap (16.6%) will depress D-10 speaker accuracy.
- **Coverage gaps and licence fine print.**
  - 19 Deepgram languages have no account-free gold source today. Common Voice is the obvious one and is out (account plus terms).
  - The AMI mirror was down (503) today.
  - MUCS is ShareAlike: converted references are adaptations and must stay CC BY-SA if ever shared.
  - DiarBench in-the-wild rows are YouTube-derived; excluded.

## Sources (all read 2026-12-02)
- https://developers.deepgram.com/docs/models-languages-overview.md · https://developers.deepgram.com/docs/multilingual-code-switching.md · https://developers.deepgram.com/docs/nova-3-language-prompting.md · https://deepgram.com/pricing
- https://huggingface.co/datasets/google/fleurs (API, README, tree, `refs/convert/parquet` footer, data/hi_in/test.tsv head, data/hi_in/audio/test.tar.gz head) · datasets-server `/rows`, `/first-rows`, `/parquet`, `/size` for google/fleurs
- https://huggingface.co/datasets/mozilla-foundation/common_voice_17_0 · https://huggingface.co/spaces/mozilla-foundation/README
- https://huggingface.co/datasets/sarvamai/indic-diarbench · https://huggingface.co/datasets/manojkumarcs/indic-diarbench (README, parquet non-audio columns, `/rows`, cached-asset WAV headers)
- https://www.openslr.org/104/ · https://openslr.trmal.net/resources/104/Hindi-English_test.tar.gz (HEAD + 16 KB head) · https://huggingface.co/datasets/dianavdavidson/MUCS-Hinglish (`/rows`)
- https://groups.inf.ed.ac.uk/ami/download/ · AMI mirror (503) · https://huggingface.co/datasets/edinburghcstr/ami (`/rows`, ihm/test non-audio columns) · https://huggingface.co/datasets/diarizers-community/ami (README, parquet footer)
- https://www.openslr.org/resources.php (leads only: SLR22, SLR30, SLR32, SLR52, SLR76)
- Also checked and rejected: https://github.com/revdotcom/speech-datasets earnings21. Its LICENSE covers only "transcripts and associated text files" (CC BY-SA 4.0); the audio licence is unstated and the transcripts have no timestamps.
