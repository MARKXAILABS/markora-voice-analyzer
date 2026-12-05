# Walking Skeleton — Markora (working name; product name is the `APP_NAME` config value)

**Phase:** 1
**Generated:** 2026-12-02

## Capability Proven End-to-End

On both the Mac and the Fold8, the operator installs the app from one shared Gradle project, sees the recording-consent notice on first launch, accepts it, and imports an audio file that lands in app storage under its SHA-256 (01-04, 01-06, 01-08, 01-13, 01-15).

## Architectural Decisions

| Decision | Choice | Rationale |
|---|---|---|
| Framework | Kotlin 2.4.21 Multiplatform + Compose Multiplatform 1.13.0; modules `:shared` (Android-KMP library plugin, `android{}` + `jvm()`), `:androidApp` (`com.android.application`), `:desktopApp` (KMP `jvm()` + Compose Desktop) | One UI and core for both JVM targets, headless-testable on this Mac (D-15, correction C1) |
| Build | Gradle wrapper 9.6.0 (checksum-pinned), AGP 9.5.3, daemon JVM 21, version catalog, `scripts/gw` as the only Mac entry; root `base` plugin so scans join `check` | Reproducible clean-clone builds; JDK 27 never runs the build (D-16, D-20, C-04) |
| Identity | Frozen ID `com.markxailabs.markora` for applicationId, bundle ID, root package, data dirs, Keychain prefix; display name only from `APP_NAME` (env overrides `gradle.properties`) | The ID can never change after first install; the name already changed three times (D-17, D-18, C-02) |
| Data layer | Room 3.0.3 on `BundledSQLiteDriver` (sqlite 2.7.1), FTS5 `trigram` tokenizer; KSP per target | Same SQLite build with FTS5 on Android and macOS; trigram handles Devanagari, Latin and mixed text (D-24) |
| Auth / secrets | No app login. Provider keys in the macOS Keychain (Android Keystore later); Plaud via its own DCR public client with PKCE (official route) | User's own keys and account; nothing on MarkX servers (D-01, D-31) |
| Audio (desktop) | Concentus Opus decoder + own Ogg reader + Sonic time-stretch + `javax.sound` | ComposeMediaPlayer has no Opus and an empty `setRate` (D-25) |
| Import | Copy-while-hashing into `<data dir>/import/<sha256>.<ext>`; recording identity = audio SHA-256 | Content identity survives route changes (01-09 assumption delta, C-03) |
| LLM | Anthropic Java SDK 3.16.0 (androidTest-only in Phase 1), Ktor 3.6.2 OkHttp engine, OkHttp 5 resolved | Official SDK on both JVMs; proven on device first (D-23) |
| Licence gate | Licensee 1.14.1 default-deny on both apps + copyleft header scan in `check`; `THIRD_PARTY.md` | No copyleft code ships (D-29, D-30) |
| Deployment target | Debug APK via adb on the operator's Fold8; desktop app via `scripts/gw :desktopApp:run` (DMG packaging configured, unsigned); CI on GitHub-hosted ubuntu-latest, public repo `MARKXAILABS/markora-voice-analyzer` whose full history is privacy-scanned before every push | Personal use first; CI is the verdict (D-21, D-22) |
| Directory layout | `shared/src/{commonMain,commonTest,jvmTest,androidDeviceTest}/kotlin/com/markxailabs/markora/…`; spikes live where the product will use them (no `spikes/` folder); tools in `tools/`, scripts in `scripts/` | D-27 |

## Stack Touched in Phase 1

- [x] Project scaffold (Gradle, catalog, wrapper, pre-commit, CI) — 01-01, 01-04, 01-14
- [x] Routing — app entry `App(consentAccepted, onAccept, status)` on both hosts — 01-04, 01-06
- [x] Database — Room FTS5 read and write on JVM and device — 01-07, 01-13
- [x] UI — consent button wired to the marker write; drop/share import wired to storage — 01-04, 01-06, 01-08
- [x] Deployment — debug APK on the Fold and the desktop app run from a clean clone — 01-13

## Out of Scope (Deferred to Later Slices)

- Product database schema, vault, Plaud sync service, BLE (Phase 2 and later; D-06)
- Transcription pipeline in the app (Phase 3); the Phase-1 harness is a Python tool only
- Summaries, mind maps, Claude budget UI (Phase 4); Drive backup (Phase 5); search UI and semantic search (Phase 6)
- Release builds, R8, signing, notarization (recorded as findings only)
- A shared JVM+Android source set (import helpers are duplicated once, marked `ponytail:`)

## Subsequent Slice Plan

- Phase 2: Vault and Import — every Plaud recording and imported file in a checksum-verified local vault on both devices
- Phase 3: Transcription — editable transcripts with speakers and timestamps, crash-safe
- Phase 4: Summaries, Mind Maps and Cost Control — the core loop completes
- Phase 5: Drive Backup, Restore and Export — the MVP boundary
- Phase 6: Search and Ask — cited answers across the library
- Phase 7: Memory, Ideas and Recipes
- Phase 8: Platform Hardening and Two-Device Sync
