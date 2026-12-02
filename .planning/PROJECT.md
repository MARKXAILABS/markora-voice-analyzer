# Markora

> **Operator review needed (council-decided in autonomous mode, 2026-12-01).** The setup ran without
> a live interview. These charter calls were made from the idea brief and need the operator's OK:
> 1. Name **Markora** (operator, 2026-12-02), by MarkX AI Labs. Earlier working names: "MarkX Recall", "Smriti", then "Holo" (2026-12-01, after Tony Stark's holographic workshop). The Holo name clashes (iOS app "HOLO: Productivity Reimagined" by NumoAI, Microsoft HoloLens) no longer apply; check Markora trademarks before public launch.
> 2. **Personal use first** (one user, the operator); multi-user, accounts and billing wait for the public-launch milestone.
> 3. **Bring your own keys (BYOK):** the app calls the operator's own provider keys directly. MarkX runs no server in v1.
> 4. Speech-to-text is **Deepgram only** (operator decision), covering every language Deepgram supports, including mixed Hindi-English.
> 5. **macOS + Android** only. iOS, web and Windows are out of v1.

## What This Is

A MarkX AI Labs companion app for the **Plaud Note Pro** voice recorder, on **Android and macOS**.
It gets recordings off the device, transcribes them with the user's own speech-to-text key, and turns
them into summaries, action items, mind maps and a searchable personal memory that the user can chat
with. It does what Plaud's paid Unlimited plan does without the subscription, and goes beyond Plaud
with NotebookLM-style "ask across all my recordings" features. It starts as the operator's own tool;
a public launch is the follow-up if it works well.

## Core Value

**Every Plaud recording becomes an accurate, searchable transcript and summary, with no Plaud
subscription and no lost audio.** If everything else fails, import → transcribe → summarize → store
must work reliably.

## Business Context

- **Customer**: the operator now; later, Plaud owners who don't want the subscription (public launch milestone).
- **Revenue model**: none in v1 (personal tool). Later options: one-time purchase or a managed-key tier.
- **Success metric**: the operator stops opening the Plaud app for anything except, at most, syncing.
- **Strategy notes**: `.planning/research/SUMMARY.md` (after research).

## Requirements

### Validated

(None yet — ship to validate)

### Active

- [ ] Get recordings off the Plaud Note Pro into the app (route chosen by research: Plaud cloud sync, direct BLE, Plaud SDK, or exported files)
- [ ] Transcribe with speaker labels using **Deepgram** (Nova-3), in any language Deepgram supports, including mixed Hindi-English
- [ ] Summaries, action items and custom templates via a pluggable LLM (Claude first; OpenAI, Gemini and others optional)
- [ ] Mind map generated from each recording
- [ ] "Ask" chat across one recording or the whole library, with citations back to the transcript moment
- [ ] Long-term memory: people, projects and topics that recur across recordings
- [ ] Idea discussion: talk through a recording's ideas with the AI
- [ ] Back up audio + transcript + summary to Google Drive
- [ ] Android app and macOS app sharing one core, with a fast, polished interface
- [ ] Keys stored securely on device (Android Keystore / macOS Keychain)

### Out of Scope

- iOS, web, Windows clients in v1 — operator uses Android + Mac; add after launch
- MarkX-hosted backend, accounts, billing in v1 — personal BYOK tool first; a backend comes with the public-launch milestone
- Replacing Plaud device firmware — would void warranty and risk bricking the device
- Copying Plaud's app UI, branding or assets — we build our own design

## Context

- The operator owns a Plaud Note Pro (bought 2026-12-01) and a Claude Ultra plan with US$200/month of API credit.
- Claude cannot take audio as input, so a separate speech-to-text step is mandatory.
- Open-source prior art exists for each piece (Riffado, plaude-archiver, OpenPlod, plaud-toolkit); research verifies them and checks their licences before we reuse anything.
- Plaud's official SDK may bind each device to one app, which could conflict with keeping the Plaud app installed. Research must settle this.
- Closest competitor is **Omi** (Based Hardware), not Plaud: it already offers BYOK, cross-recording speakers, a memory graph, MCP and a Mac app. Markora's verified unique features (2026-12-01): no-cap BYOK with a live cost meter, interactive mind maps, idea modes, re-transcribe without losing edits, Hinglish dual rendering with cross-script search. See REPORT.md §5c.
- Single recordings up to 30 hours (Plaud Note Pro Enhance-mode max; 50 h Endurance) must work end to end (STT-11, STT-12, SUM-10).
- Reference products to study: Plaud app, Otter, Granola, Fireflies, Limitless, Bee, Notion AI meeting notes, Google NotebookLM, Gemini.

## Constraints

- **Platforms**: Android + macOS — v1 targets exactly the operator's two devices: a **Samsung Galaxy Z Fold8 Ultra** (Android, foldable: inner and cover screens) and a **MacBook Pro M5 Pro** (Apple Silicon).
- **Branding**: the product name is not hard-coded. It is one config value (`APP_NAME`, read at build time into both apps), so a rename is a one-line change. Working name: Markora.
- **Cost**: run on the operator's own keys; Claude usage stays inside the US$200/month credit.
- **Privacy**: audio and transcripts stay on the user's devices and the user's own Drive; nothing goes to MarkX servers.
- **Legal**: any reverse-engineered Plaud protocol is used only with the user's own device and account, and code reuse follows each repo's licence.
- **Languages**: every language Deepgram supports; English, Hindi and Hinglish are the operator's main ones.

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| Personal-first, BYOK, no backend in v1 | Fastest route to value; avoids hosting and compliance costs | — Pending |
| Deepgram is the only speech-to-text provider (operator, 2026-12-01) | Widest language coverage (55-language code-switching, Hindi included), diarization free on pre-recorded, ~US$0.31/h multilingual, US$200 free credit | — Pending |
| App name in one config value (operator, 2026-12-01) | Name still undecided (Markora has a live AI company + taken domains; Markvox clean); rename must stay cheap | — Pending |
| No server: long recordings are split on-device and sent straight to Deepgram (operator, 2026-12-01) | Deepgram callbacks need a public URL; chunked direct requests finish inside its 10-minute limit | — Pending |
| Pluggable LLM providers (Claude first) | Use the US$200/month Claude credit; no lock-in | — Pending |
| Firmware updates allowed (operator, 2026-12-01) | Main route is Plaud cloud, which does not depend on firmware; optional Bluetooth route may break, accepted | — Pending |
| Android + macOS share one core | One codebase for logic; stack chosen by research | — Pending |
| Device-access route | Decided by research (cloud vs BLE vs SDK) | — Pending |

## Evolution

This document evolves at phase transitions and milestone boundaries.

**After each phase transition** (via `/gsd-transition`):
1. Requirements invalidated? → Move to Out of Scope with reason
2. Requirements validated? → Move to Validated with phase reference
3. New requirements emerged? → Add to Active
4. Decisions to log? → Add to Key Decisions
5. "What This Is" still accurate? → Update if drifted

**After each milestone** (via `/gsd-complete-milestone`):
1. Full review of all sections
2. Core Value check — still the right priority?
3. Audit Out of Scope — reasons still valid?
4. Update Context with current state

---
*Last updated: 2026-12-01 after initialization*
