# Phase 3: Transcription - Discussion Log

> **Audit trail only.** Do not use as input to planning, research, or execution agents.
> Decisions are captured in CONTEXT.md — this log preserves the alternatives considered.

**Date:** 2026-12-28
**Phase:** 03-transcription
**Areas discussed:** provider and jobs (D-01 to D-06), long recordings (D-07 to D-10), data (D-11 to D-14), screens (D-15 to D-19), keys, privacy and accuracy (D-20, D-21), new ideas (D-22, D-23)

**How it ran:** 23 gray areas in one numbered table. The operator answered D-10 and D-22. Four opus architects resolved the rest in parallel (spine: all 23; provider: D-01 to D-10, D-13, D-20, D-21; data: D-02, D-04, D-08, D-09, D-11 to D-14; screens: D-05, D-06, D-12, D-15 to D-19, D-22, D-23). The orchestrator settled the divergences at source. The operator was away: scope points are parked, not decided.

---

## Provider and jobs

| Area | Option | From | Selected |
|---|---|---|---|
| D-01 | Deepgram's callback writes the answer into the user's Drive | provider | parked as an option (P-1) |
| D-01 | Direct requests with a saved state; a lost answer is re-sent once by itself | spine | |
| D-01 | Direct requests with a saved state; a lost answer waits for the user | data (and provider without Drive) | ✓ working assumption (P-1) |
| D-02 | Key by chunk index and planner version | spine | |
| D-02 | Key by audio, spans and settings | provider, data | ✓ |
| D-03 | Files that are not Opus: up to 110 minutes | provider | |
| D-03 | Up to 90 minutes | spine | ✓ working assumption (P-4) |
| D-04 | The Fold transcribes | data | |
| D-04 | The Mac transcribes | provider, spine | ✓ |
| D-05 | Guard: US$5 per 24 hours | provider | |
| D-05 | Guard: any batch over US$10 | spine | |
| D-05 | Guard: 36 hours of audio per 24 hours | screens | ✓ |
| D-06 | One outcome table by whether money may be spent | all, merged | ✓ |

**User's choice:** not asked; the operator was away.
**Notes:** Deepgram's documentation was read again during adjudication. It confirms that a transcript is returned only in the reply, and that the lookup by request id has no transcript.

---

## Long recordings

| Area | Option | From | Selected |
|---|---|---|---|
| D-07 | 55-minute cores, 30 s overlap, cut at the quietest point | spine | |
| D-07 | 55-minute cores, 2 minutes overlap, fixed cut | provider | ✓ |
| D-08 | Overlap matching only | data | fallback |
| D-08 | Overlap plus short voice samples | provider, spine | ✓ behind spike S-3 |
| D-09 | No trimming in this phase | provider | parked as an option (P-2) |
| D-09 | Trim silences of 30 s or more | spine | ✓ working assumption (P-2) |
| D-10 | Four solo readers plus Phase 1's conversation file | spine | partly |
| D-10 | One 21.3-hour dramatic reading with a repeat | provider | ✓ with the spine's inserts |

**User's choice:** D-10: use long audio downloaded from the internet, not a new Plaud recording.
**Notes:** The operator is told the source and size (615 MB) before the download. Spend cap for the proofs: US$25 of Deepgram credit.

---

## Data

| Area | Option | From | Selected |
|---|---|---|---|
| D-11 | Five tables, one reusable chunk row | spine | |
| D-11 | Six tables, one ledger row per submission | data | ✓ with the spine's span list |
| D-12 | One edited text per line, carried by time span | screens | |
| D-12 | Word-level edits tied to audio time | spine, data | ✓ |
| D-13 | Raw answer in its own table | provider | |
| D-13 | Raw answer on the request row | data (the spine: on its chunk row) | ✓ |
| D-14 | Column on `recording` plus a global default now | data | |
| D-14 | Choice per transcription; global setting in Phase 4 | spine | ✓ (SET-02) |

**User's choice:** not asked.

---

## Screens

| Area | Option | From | Selected |
|---|---|---|---|
| D-15 | Pages of 64 lines with placeholders | screens | fallback if a budget is missed |
| D-15 | Line index in memory, text by range | data | |
| D-15 | Whole list without words | spine | ✓ |
| D-15 | Current line at weight 600 | spine | |
| D-15 | Current line by rail and semantics only | screens | ✓ |
| D-16, D-17 | Edit in place, find and replace, rename one row | all | ✓ |
| D-18 | Jump word gaps, interface unchanged | spine | |
| D-18 | `setSkipSilence(on)` on real quiet | screens | ✓ (C-10) |
| D-19 | A second derived badge | spine, screens | ✓ with the screens' wording |

**User's choice:** not asked.

---

## Keys, privacy, accuracy and new ideas

| Area | Option | From | Selected |
|---|---|---|---|
| D-20 | Own audience, `POST /v1/listen` only, 15-minute socket timeout | provider (the spine: 11 minutes) | ✓ |
| D-21 | Golden clips through the app, plus two real 5-minute windows | provider, spine | ✓ |
| D-22 | Own small phase after Phase 3 | spine, screens | ✓ working assumption (P-3) |
| D-23 | Clean view stays in v1.x | spine, screens | ✓ (STT-09) |

**User's choice:** D-22: "we will record that". The note records from the microphone. Placement was not stated.

---

## Claude's Discretion

Constants after the spikes, column order, copy wording, glyphs, placement of dialogs and banners, and how MP3 is split if needed.

## Deferred Ideas

Quick voice note as its own phase; clean view; global language setting, key terms and cost meter; splitting long M4A, WAV and Vorbis; merging speakers; a version browser; carrying transcripts to the other device.
