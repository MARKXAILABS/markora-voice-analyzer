# Common brief for every Phase 1 architect

POSTURE: personal tool for ONE operator on exactly two devices (Galaxy Z Fold8 Ultra Android, MacBook Pro M5 Pro), public launch possible later · privacy: audio/transcripts stay on the operator's devices + own Drive, no MarkX server · stack locked: Kotlin 2.4.21 KMP + Compose Multiplatform 1.13.0 (Android + macOS JVM desktop), AGP 9.5.3, Gradle 9.6.0, JDK 21, Room 3.0.3 + sqlite-bundled 2.7.1, Ktor 3.6.2, anthropic-java 3.16.0. Phase 1 is a PROOF GATE phase (mode: mvp), not a product build.

READ FIRST (absolute paths; read narrowly with grep/line ranges):
  - ~/Projects/holo/.planning/ROADMAP.md  (Phase 1 entry: "### Phase 1: Proof Gates and Scaffold", 5 success criteria)
  - ~/Projects/holo/.planning/REQUIREMENTS.md  (STT-03 line 21, LEGAL-01 line 88)
  - ~/Projects/holo/.planning/PROJECT.md  (constraints, key decisions)
  - ~/Projects/holo/.planning/research/SUMMARY.md  (operator overrides at top; Phase 1 section ~line 175; Open Questions line 318)
  - ~/Projects/holo/.planning/research/STACK.md, ARCHITECTURE.md, PITFALLS.md (sections relevant to your slice)
  - ~/Projects/holo/CLAUDE.md (stack tables)
  - ~/Projects/holo/.planning/phases/01-proof-gates-and-scaffold/_discuss/GRAY-AREAS.md  (the verbatim D-01..D-33 table)

LOCKED (do not relitigate):
  - STT is Deepgram ONLY (Nova-3; other providers out of scope in v1) — PROJECT.md Key Decisions + REQUIREMENTS Out of Scope. The SUMMARY.md Phase-1 text that names ElevenLabs/Sarvam/AssemblyAI bake-off is SUPERSEDED by the operator override.
  - Firmware updates are ALLOWED; do not tell the operator to turn auto-update off (operator override; SUMMARY.md mention of "turn off auto-update" is superseded).
  - Product name is a config value `APP_NAME` (working value "Holo"); a rename must be a one-line change.
  - Ingest priority: official Plaud OAuth developer API > unofficial v4 web API > manual import; BLE deferred to a later optional phase. Riffado is AGPL: learn from it, never copy. Never use Plaud's partner SDK binding.
  - Drive scope `drive.file` only (not a Phase 1 concern).
  - LLM: Claude (Opus 5.5 / Sonnet 5.5 / Haiku 5.5) via the official Java SDK.
  - v1 devices: only the two above.

VERIFIED FACTS (ground truth, measured by the orchestrator 2026-12-01):
  - `java -version` → "Unable to locate a Java Runtime" (no JDK). No `adb` on PATH. ~/Library/Android/sdk absent. `/opt/homebrew/bin/sdkmanager` and `/opt/homebrew/bin/gradle` exist.
  - Present: brew, gh (logged in as GitHub account MARKXAILABS), gitleaks, detect-secrets, pre-commit, python3 3.15, node/npx.
  - Repo ~/Projects/holo is git, branch main, NO remote, no source code yet (only .planning/, CLAUDE.md, REPORT.md).
  - Deepgram Nova-3: `language=multi` = 55 langs incl. Hindi+English code-switching; `detect_language` pre-recorded only; diarization free on pre-recorded; 2 GB max file; ~10-min processing timeout; $200 free credit; ~$0.0052/min multilingual. No published Hinglish WER.
  - Official Plaud developer API (used by `@plaud-ai/mcp` / `@plaud-ai/cli`): OAuth, api_base https://platform.plaud.ai/developer/api, `list_files` / `get_file` (presigned URL valid 24h). Third-party client eligibility undocumented.
  - Operator rules: Claude never types the operator's passwords or OTPs; secrets never in git; every reported number needs a command run in the same session (anti-fabrication); CI is the authoritative verdict where it exists; never `--no-verify`.
  Re-verify anything load-bearing you lean on (npm registry, GitHub, vendor docs are fine to check).

OUTPUT: for each D-NN in your slice — **Selected:** / **Rationale:** / **Claude's discretion:** — then T-NN trust contracts (what must hold true for the decision to stay valid), canonical refs (URLs / file:line), open questions that only the operator can answer.
  Write the FULL resolution to YOUR scratch path; return only a compact summary (≤ 40 lines: one line per D-NN with the selected option).
  Do NOT write CONTEXT.md or any other file.

STYLE: opinionated, concrete, cite file:line or URL. Never state a line number or behaviour you did not read. Prefer the smallest thing that proves the gate (ponytail: no speculative abstractions). Where you differ from the spine, be decisive — do not soften toward a consensus.
