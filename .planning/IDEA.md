# Idea brief (operator, 2026-12-01, verbatim intent)

Operator bought a **Plaud Note Pro** on 2026-12-01. Instead of paying for Plaud's Unlimited plan
(~US$240/yr), build our own "more powerful and super advanced" **Android app and macOS app** for the
Plaud Note Pro, under **MarkX AI Labs**.

Operator's words (lightly cleaned):

> We will make an ultra high advance app under MarkX AI Labs, with all possible ways — study all
> possible Plaud app features, other apps' features, Gemini, NotebookLM and all like that — and then
> build that for me. If it goes successful, we plan a public launch too. Use the Claude API, or any
> other LLM API, Wispr Flow, or Deepgram, and all things like mind map, idea discussion, memory —
> an ultra advanced, feature-full app for Android and macOS with a very productive and great user
> interface. Start it as a new GSD project on this laptop, complete all formalities and phases,
> then give me a report of what we are going to build and where each reference comes from.

## Inputs the operator pasted from earlier chats (unverified — research must re-check)

- **Riffado** (formerly OpenPlaud) — github.com/riffado/riffado — self-hosted web app, syncs from the
  Plaud cloud account, BYOK transcription (OpenAI-compatible, Groq, OpenRouter, Ollama, ElevenLabs
  Scribe for diarization), local FS or S3 storage with AES-256-GCM.
- **plaude-archiver** — github.com/roopen219/plaude-archiver — macOS menu-bar app + Python scripts;
  one-time key fetch, then pulls and decrypts recordings over Bluetooth to `.ogg`.
- **OpenPlod** — github.com/RemiPelloux/OpenPlod — local-first macOS app (experimental Android),
  direct BLE import, Mistral/Voxtral transcription, local REST API + MCP server.
- **plaud-toolkit** — github.com/sergivalverde/plaud-toolkit — TypeScript monorepo wrapping Plaud's
  internal API with token refresh; CLI + MCP.
- **Plaud official SDK** — docs.plaud.ai/plaud-embedded — partner programme; your own iOS/Android app
  pairs with the device over BLE/Wi-Fi; free tier mentioned 300 transcription hours / 50 devices;
  "each device can only be bound to one app".
- **Claude API**: no audio input, so a speech-to-text step is required first. Operator's Ultra plan
  includes US$200/month of API credit via a linked Claude Console org.
- Storage idea: Google Drive, one folder per recording (audio + transcript + summary).

## Operator's resources
- Claude Ultra plan → US$200/month Claude API credit.
- Google Drive storage.
- A Mac laptop (this machine) and an Android phone.
