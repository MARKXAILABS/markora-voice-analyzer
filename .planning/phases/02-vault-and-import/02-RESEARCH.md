# Phase 2: Vault and Import - Research

**Researched:** 2026-12-05
**Domain:** KMP (Android + macOS JVM) vault, Plaud MCP sync, manual import, playback, secrets, library UI
**Confidence:** HIGH for test/validation architecture and stack versions (read from the repo and registries this session); MEDIUM where it rests on fleet findings that still have open measurements (O-2, O-3, O-5, Drive spike)

## Summary

The domain research is done. Five opus architects wrote it up in `_discuss/` (D-spine, D-security, D-data, D-sync, D-platform; about 250 KB), and `02-CONTEXT.md` turns it into D-01..D-32 and T-01..T-19. This file does not repeat or reopen any of that. It adds three things the planner needs: (1) a validation architecture built from the real build (`gradle/libs.versions.toml`, the three `build.gradle.kts`, `.github/workflows/ci.yml`, `scripts/`, `tools/`); (2) an ASVS L1 security domain for this phase's attack surface; (3) a short consolidation, in pointer form, of the stack changes (each version re-checked against Maven Central or Google Maven), patterns, pitfalls and open questions.

What this session established about the build:
- `./gradlew check` already runs `appNameScan`, `licenceHeaderScan`, Licensee, `lintDebug`, `:androidApp:testDebugUnitTest`, `:desktopApp:jvmTest` and `:shared:jvmTest` (dry run this session).
- CI runs on GitHub-hosted `ubuntu-latest` only. The repo is PUBLIC and has no self-hosted runners.
- No macOS job exists yet, and no `fixtures/` directory exists yet.
- `commonTest` does not run as Android host tests. The build prints a warning saying so, so `commonTest` reaches Android only through `androidDeviceTest`.

**Primary recommendation:** Wave 0 (inside 02-01) has four jobs:
- create `fixtures/audio/` with `SHA256SUMS`;
- create the fake Plaud MCP + S3 + Drive harness on Ktor `MockEngine`, the `noDeleteScan` Gradle task with its Python self-test, and the `desktop-macos` CI job;
- prove the `jvmCommon` source set compiles under `com.android.kotlin.multiplatform.library` before any code moves into it;
- add the `androidx.room3` plugin with `room3 { schemaDirectory(...) }`.

Every SC then maps to a JVM test that CI runs, plus an operator device checkpoint where real accounts or hardware are involved.

<user_constraints>
## User Constraints (from CONTEXT.md)

The locked decisions are **D-01..D-32** and the trust contracts are **T-01..T-19**, in `.planning/phases/02-vault-and-import/02-CONTEXT.md` `<decisions>` (lines 24-301). They are binding, and the planner reads them there. They are not copied here, to keep this file under its size budget and to keep one home per rule.

### Claude's Discretion (verbatim, CONTEXT.md:274-282)
- Sync interval tuning (D-04).
- Backoff constants (D-07).
- Exact column names (D-15).
- Layout breakpoints and visual polish within measured-interface rules (D-24, D-25).
- The FFM-vs-JNA choice if the JDK changes (D-21).
- Page size (D-03).
- The exact wording of alerts. They must name the count and what to do.

### Deferred Ideas (OUT OF SCOPE, verbatim, CONTEXT.md:359-367)
- `get_changes` incremental tier: after O-3 is measured, and only above 20 pages.
- Fetching Plaud's own transcripts/summaries: Phase 3 or 4 decides (D-08).
- Mac "Open at login" / a launch agent: Phase 5 or 8.
- Replacing Concentus with AudioToolbox for Opus as well (about 125 vendored files): after Phase 2. The current choice is locked.
- Voyage key entry: Phase 6.
- v4 web fallback implementation: only if the official route breaks (D-11).
</user_constraints>

<phase_requirements>
## Phase Requirements

| ID | Description (REQUIREMENTS.md) | Research Support |
|----|-------------|------------------|
| SYNC-01 | Connect the Plaud account once (official OAuth first; the unofficial API only as a fallback behind the same interface); new recordings appear with no manual file handling | D-01..D-05, D-09..D-11; FakePlaud harness; operator real-account checkpoint (Validation §Manual) |
| SYNC-02 | Audio is never deleted from the device or Plaud cloud; "safe" only after local SHA-256 is verified | D-07, D-12..D-14; crash-injection tests; `noDeleteScan` + red proof; DB trigger tests |
| SYNC-04 | Import m4a/mp3/wav/ogg/opus via the Android share sheet, Mac drag-and-drop, or a Drive inbox folder | D-16..D-19; sniffer table tests on fixtures; Drive spike (02-06) |
| SYNC-05 | A zero-recordings sync for an account that has recordings raises a visible alert | D-06 `lastOutcome` guard tests; Compose banner test |
| SET-01 | Enter and test a key per provider; keys stored in Android Keystore / macOS Keychain | D-26..D-28; MockEngine tests that pin method and path; macOS Keychain test in the macOS CI job; device grep checkpoint |
| UI-02 | Library with folders, a timeline/calendar view, sort and filter | D-23..D-25; `runComposeUiTest` at two injected window sizes |
</phase_requirements>

## Project Constraints (from CLAUDE.md)

- Product name comes from `APP_NAME` only. `scripts/app-name-scan.sh` (part of `check`) fails on a literal name in source. New Keychain service / Keystore alias names come from the frozen app id `com.markxailabs.markora`, never from APP_NAME (D-26).
- Privacy: audio and transcripts stay on the user's devices and the user's own Drive; nothing goes to MarkX servers. That is why App Links were rejected for the OAuth redirect (D-01).
- Legal: the Plaud protocol is used only with the user's own account. Licences are default-deny (Licensee allows Apache-2.0, MIT, BSD-2/3, ISC; the header scan rejects copyleft).
- On the Mac, Gradle runs only through `scripts/gw` (JDK 21). CI runs `./gradlew` after setup-java.
- GSD workflow enforcement: edits go through `/gsd-execute-phase`.
- Global mandate (`~/.claude/CLAUDE.md`): CI is the verdict; never `--no-verify` or `continue-on-error`; never change a test to make a buggy source pass; never mark an SC done without live re-execution; at most 2 phases open.

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|------------|-------------|----------------|-----------|
| Plaud OAuth (DCR + PKCE) | `:shared` commonMain `OAuthPkceFlow` | `:androidApp` redirect activity / `:desktopApp` loopback listener | One flow; platform-specific redirect capture (D-01, D-security T-11) |
| Token storage | Platform `SecretStore` actual (`:androidApp` Keystore, `:desktopApp` JNA Keychain) | commonMain interface | Platform secure storage only (D-26) |
| MCP client, sync reconcile, job runner | `:shared` commonMain/jvmCommon | WorkManager / Mac ticker (wake only) | The job table is the scheduler of record (D-30, T-04) |
| Vault write/verify, importer, format sniffing | `:shared` jvmCommon | — | java.nio + MessageDigest, shared by both JVMs (D-29) |
| Playback | `:androidApp` Media3 `MediaSessionService`; `:desktopApp` Concentus + AudioToolbox | commonMain player interface + Compose bar | Engines stay in the apps; the interface is frozen for Phase 3 (D-22, T-10) |
| Library UI, settings UI | `:shared` commonMain Compose | — | One UI codebase (D-25) |
| Persistence | Room 3 on `BundledSQLiteDriver` in `:shared` | DB triggers (no-delete) | Same SQLite on both platforms (P1 D-24) |

## Standard Stack (Phase 2 additions only)

The existing catalog (Kotlin 2.4.21, CMP 1.13.0, AGP 9.5.3, KSP 2.3.14, Room 3.0.3, sqlite 2.7.1, Ktor 3.6.2, serialization 1.13.0, coroutines 1.11.0) is unchanged [VERIFIED: gradle/libs.versions.toml:1-16].

| Library (coordinates) | Version | Module / source set | Chosen in | Verified this session |
|---|---|---|---|---|
| `androidx.media3:media3-exoplayer`, `media3-session` | **1.11.1** (latest is 1.12.0-rc01; do not use it) | `:androidApp` | D-20, D-platform §D-20 | [VERIFIED: Google Maven metadata, 1.11.1 present; POM Apache-2.0] |
| `androidx.work:work-runtime-ktx` | **2.12.0** | `:androidApp` | D-30, D-sync S13 | [VERIFIED: Google Maven release=2.12.0; Apache-2.0] |
| `androidx.browser:browser` (Custom Tabs) | **1.10.0** | `:androidApp` | D-01 (Custom Tabs) | [VERIFIED: Google Maven release=1.10.0; Apache-2.0] |
| `com.google.android.gms:play-services-auth` | **22.0.0** | `:androidApp` | D-19 | [VERIFIED: Google Maven release=22.0.0]. POM licence is "Android Software Development Kit License", url `https://developer.android.com/studio/terms.html`, so Licensee needs `allowUrl(...)`, not an SPDX id |
| `net.java.dev.jna:jna` | **5.19.1** | `:desktopApp` | D-21, D-26 | [VERIFIED: Maven Central release=5.19.1]. Dual LGPL-2.1/Apache-2.0; Licensee takes any listed licence (D-platform M3) |
| `io.ktor:ktor-client-core`, `ktor-client-content-negotiation`, `ktor-serialization-kotlinx-json` | **3.6.2** | `:shared` commonMain | D-03 | [VERIFIED: Maven Central 3.6.2] |
| `io.ktor:ktor-client-okhttp` | 3.6.2 (already in catalog, test-only today) | `:shared` jvmCommon (moves onto the main classpath) | D-29 | [VERIFIED: libs.versions.toml:38] |
| `io.ktor:ktor-client-mock` | **3.6.2** | `:shared` jvmTest | D-31 fakes | [VERIFIED: Maven Central 3.6.2; Apache-2.0] |
| `org.jetbrains.compose.material3.adaptive:adaptive` | **1.3.0** (the latest tag is 1.4.0-alpha01; do not use it) | `:shared` | D-25 | [VERIFIED: Maven Central, 1.3.0 present; module requires compose foundation/ui ≥1.10.0] |
| `org.jetbrains.compose.material3:material3-adaptive-navigation-suite` | **1.13.0** | `:shared` | D-25 | [VERIFIED: Maven Central release=1.13.0] |
| `org.jetbrains.androidx.navigation:navigation-compose` | **2.10.0** | `:shared` | D-25 | [VERIFIED: Maven Central release=2.10.0; `.module` requires compose runtime/ui 1.11.0, a lower bound that CMP 1.13.0 satisfies]. Runtime binary compatibility with 1.13.0 is [ASSUMED] until the first build |
| `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose` | **2.11.0** | `:shared` | D-25 | [VERIFIED: Maven Central; requires compose runtime ≥1.11.0] |
| `androidx.room3:room3-testing-jvm` (or KMP `room3-testing`) | **3.0.3** | `:shared` jvmTest | D-15 | [VERIFIED: Google Maven, 3.0.3 present; latest is 3.1.0-alpha04, do not use it] |
| Gradle plugin `androidx.room3` | **3.0.3** | `:shared` | D-15 | [VERIFIED: plugin marker `androidx.room3.gradle.plugin` 3.0.3 present; jar `META-INF/gradle-plugins/androidx.room3.properties`; extension name `room3`; `RoomExtension.schemaDirectory(String)` via javap] |
| `kotlin.uuid.Uuid.generateV7()` | stdlib 2.4.21 | commonMain | D-09 | [CITED: D-data.md:10 (javap by the data architect)]. UUIDv8-from-SHA-256 is hand-built (no stdlib v5/v8) |

**Installation shape (catalog):** add a `[versions]` entry per row above, plus `[plugins] room3 = { id = "androidx.room3", version.ref = "room3" }`. Then apply `alias(libs.plugins.room3)` and `room3 { schemaDirectory("$projectDir/schemas") }` in `shared/build.gradle.kts`. This removes the comment at `shared/build.gradle.kts` saying "No Room Gradle plugin" (true in Phase 1, superseded by D-15).

**Licensee:** every new artifact except play-services-auth is Apache-2.0 (POMs read this session for media3, work, browser, navigation, ktor-client-mock). play-services-auth needs one `allowUrl` in the `androidApp` `licensee {}` block, with a reason comment.

## Package Legitimacy Audit

All new packages are Maven artifacts from official groups (androidx, Google Play services, JetBrains, Ktor, JNA), each confirmed in its registry's `maven-metadata.xml` this session (see the Standard Stack table), and each name comes from official docs cited by the fleet. The GSD `package-legitimacy` seam covers npm/PyPI/crates, so it was not run [ASSUMED: seam scope]. Verdict: all OK. **Removed [SLOP]:** none. **Flagged [SUS]:** none. Licence note: play-services-auth is non-SPDX and needs a Licensee `allowUrl`.

## Architecture Patterns (pointers; do not re-derive)

| Pattern | Where it is specified |
|---|---|
| Module/source-set split: `jvmCommon` between commonMain and {androidMain, jvmMain}; engines in the apps; hand-built `AppGraph`, no DI framework | D-platform §D-29 (table); D-spine §D-29 (`applyDefaultHierarchyTemplate { common { group("jvmCommon") {…} } }` is UNVERIFIED for the android-KMP-library target) |
| Durable job table + single runner + 5-min leases + dedupe keys; WorkManager/ticker wake only | D-spine §D-30; D-sync §D-30 |
| Download commit order (fsync → verify → rename to hash → fsync dir → DB commit); presigned URL memory-only | D-data §D-07; D-sync §D-07; CONTEXT D-07 |
| Safe is derived (`audioSha256` set AND `localLostAtMs` null); UI enum only | D-data §D-13 |
| Full-list reconcile, page saved before the next request; zero/drop guards; two-miss "no longer listed" | D-data §D-05/§D-06; D-sync §D-05/§D-06 |
| Single-flight token refresh, persist-before-use, same-token retry | D-security §D-02; D-sync §D-02 |
| Recording identity: UUIDv8(SHA-256 of a natural key), frozen namespaces | D-data §D-09, D-data T-01 (line 363) |
| Schema v1 tables, triggers, export + freeze gate + migration harness | D-data §D-15 (lines 231-360) |
| Adaptive list-detail + navigation suite; injectable `windowAdaptiveInfo` for tests | D-platform §D-25 |
| Mac non-Opus decoding via JNA → AudioToolbox `ExtAudioFile` → existing Sonic/SourceDataLine path | D-platform §D-21 (+ measurements M1/M2) |

### Anti-Patterns to Avoid
- Logging a Ktor `ResponseException.message` (it embeds the URL and body). Log `e::class.simpleName` + status only (D-security T-01; existing pattern at `ImportCopier.kt:44-45`).
- Building an `HttpClient(` outside the one factory, or installing Ktor `Logging` in main source sets (D-security T-05/T-01).
- Treating `list_recordings` returning `[]` as success (T-07).
- An Activity- or ViewModel-owned Android player (it breaks on fold; D-platform §D-20).

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---|---|---|---|
| Android playback, seeking, media session | Custom MediaCodec/AudioTrack player | Media3 ExoPlayer + `MediaSessionService` 1.11.1 | Format coverage, fold survival, lock-screen controls (D-20) |
| Mac AAC/MP3/WAV/Vorbis decode | A Java MP3/AAC decoder (JLayer, JOrbis are LGPL and banned) | JNA → AudioToolbox `ExtAudioFile` | Measured exact seeks; no codec bundled (D-21) |
| Keychain access | java-keyring / MS credential-storage (stale/archived) | JNA → Security.framework `SecItem*` | CLAUDE.md "What NOT to Use" |
| Android key wrapping | Tink / Jetpack Security (deprecated) | Platform Keystore AES-256-GCM, AAD = entry name | D-26 |
| Background scheduling on Android | A custom AlarmManager loop or foreground service | WorkManager unique work waking the job runner | D-30 |
| Schema migrations/tests | Hand SQL DDL diffing | Room 3 schema export + `MigrationTestHelper` | D-15 |
| HTTP fakes | A local socket server for unit tests | Ktor `MockEngine` (`ktor-client-mock`) | D-31; fast, deterministic, runs on Linux CI |
| Mac OAuth loopback listener | A Ktor server dependency | JDK `com.sun.net.httpserver.HttpServer` (needs `jdk.httpserver` in the packaged runtime) | D-01, D-security §D-01 |

Hand-written on purpose, and correctly so: the MCP JSON-RPC client (~200 lines, D-03), Ogg CRC/EOS validation (existing `OggOpusReader`), the magic-byte sniffer (D-16), and the RRF/sort/filter in memory (D-24).

## Common Pitfalls

1. **The `jvmCommon` DSL with the new android-KMP-library plugin may not work as written.** D-spine's `applyDefaultHierarchyTemplate { … withAndroidTarget() … }` is UNVERIFIED. Prove a one-function compile on both targets first (D-platform §D-29 "Startability risk"). Warning sign: `androidMain` cannot see `jvmCommon` symbols.
2. **`commonTest` never runs as an Android host test** (build warning observed this session). Android-specific behaviour (Keystore, Media3, manifest) needs `:androidApp` unit tests, instrumented tests or operator evidence. Do not assume a commonTest green covers Android.
3. **Two numbering schemes for trust contracts.** D-security uses T-01..T-14 for *its* contracts, and CONTEXT.md uses T-01..T-19 with different meanings (e.g. D-security T-04 is "bearer audience", CONTEXT T-04 is "job table"). Plans must cite CONTEXT numbers and treat `_discuss` T-numbers as file-local.
4. **Redirect path.** Use `com.markxailabs.markora:/oauth/callback`, not D-spine's `/oauth/plaud`. Only `/oauth/callback` was registered with a 201 (CONTEXT D-01).
5. **Silent skip of macOS-only tests.** AudioToolbox and Keychain tests skip on Linux. In the macOS job `REQUIRE_MACOS_AUDIO=1` must turn a skip into a failure (T-19; D-platform §D-31 item 3).
6. **Refresh-token replay.** Two processes or two concurrent refreshes trip Plaud's replay detection and lose the grant (D-02, T-14). The FakePlaud must implement rotation with replay detection so the test can go red.
7. **Room KSP wiring.** KSP 2.3.12+ rejects the catch-all `ksp(...)` in KMP; keep the per-target `kspJvm`/`kspAndroid` lines (`shared/build.gradle.kts` dependencies block). The Room plugin's schema directory must point at a committed path.
8. **Removing plaud-probe.** `ci.yml` runs `python3 -I tools/plaud-probe/test_probe.py`. Deleting `tools/plaud-probe/` (D-11, D-32) must remove that CI step in the same commit, or CI goes red.
9. **The Vorbis fixture needs the experimental encoder.** The local ffmpeg has `libopus`, `libmp3lame`, `aac`, `alac`, `flac` and native `vorbis` (flag `X`, experimental), but no `libvorbis`, so the fixture script needs `-c:a vorbis -strict -2` [VERIFIED: `ffmpeg -encoders` this session]. Commit the fixtures and pin them in SHA256SUMS so CI never regenerates them.
10. **Google consent screen left in Testing** gives 7-day refresh tokens (D-19). Set it to "In production" before any Drive evidence run.
11. **ExoPlayer VBR MP3 seeks** are approximate unless `FLAG_ENABLE_INDEX_SEEKING` is set (D-platform §D-20).

## Validation Architecture

### Test Framework
| Property | Value |
|----------|-------|
| Framework | kotlin-test + kotlinx-coroutines-test (`runTest`); Compose `runComposeUiTest` (`org.jetbrains.compose.ui:ui-test` 1.13.0); JUnit 4.13.2 for `:androidApp` unit tests; AndroidJUnitRunner (`androidx.test:runner` 1.7.0) for device tests; Python stdlib asserts for `scripts/test_*.py` [VERIFIED: libs.versions.toml, shared/desktopApp/androidApp build.gradle.kts] |
| Config file | None separate. Test deps are in each `build.gradle.kts`; `:shared` device tests reuse `commonTest` via `withDeviceTestBuilder { sourceSetTreeName = "test" }` |
| Quick run command (Mac) | `scripts/gw :shared:jvmTest :desktopApp:jvmTest` (P1 timed: 6 s warm) |
| Android unit | `scripts/gw :androidApp:testDebugUnitTest` |
| Full suite command | `scripts/gw check :androidApp:assembleDebug && python3 -I scripts/test_privacy_scan.py && scripts/privacy-scan.sh && python3 -I scripts/test_licence_header_scan.py && python3 -I scripts/test_ignore_rules.py && python3 -I scripts/test_no_delete_scan.py` (the last is new, Wave 0). CI adds gitleaks plus the new `desktop-macos` job |
| macOS-only lane | `REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest` (Mac and `macos-latest` CI; Wave 0) |
| Device lane (operator, Fold) | `scripts/gw :shared:connected<…>DeviceTest` (Phase 1 resolves the exact name with `:shared:tasks --all`) and `scripts/gw :androidApp:connectedDebugAndroidTest` [ASSUMED: standard AGP task name] |

### Phase Requirements → Test Map
Paths are relative to `shared/src/jvmTest/kotlin/com/markxailabs/markora/` unless noted. ✅ = exists today; W0 = created in Wave 0 / the owning plan.

| Req / SC | Behavior | Type | Automated command | File |
|---|---|---|---|---|
| SYNC-01 / SC-1 | DCR + PKCE S256 + `state` checked before `error`; exact redirect constants | unit (MockEngine) | `scripts/gw :shared:jvmTest --tests '*OAuthPkceFlowTest*'` | `auth/OAuthPkceFlowTest.kt` W0 |
| SYNC-01 / SC-1 | Single-flight refresh, persist-before-use, replay → `invalid_grant` → NeedsReconnect, 429 keeps token | unit (FakePlaud) | `--tests '*PlaudTokenManagerTest*'` | `plaud/PlaudTokenManagerTest.kt` W0 |
| SYNC-01 / SC-1 | MCP initialize, JSON and SSE replies, `Mcp-Session-Id`, read-only tool enum, schema-drift → visible error | unit | `--tests '*PlaudMcpClientTest*'` | `plaud/PlaudMcpClientTest.kt` W0 |
| SYNC-01 / SC-1 | Full-list reconcile across pages; late upload with an older date is found; crash mid-list restarts at page 1 | unit | `--tests '*SyncReconcileTest*'` | `sync/SyncReconcileTest.kt` W0 |
| SYNC-05 / SC-1 | Zero list with known recordings → ZERO_ALERT, no rows changed; >max(3,20%) drop → DROP_ALERT; two-miss "no longer listed" | unit | `--tests '*SyncGuardTest*'` | `sync/SyncGuardTest.kt` W0 |
| SYNC-05 / SC-1 | Lasting alert banner names the count and the action | Compose UI | `--tests '*SyncBannerUiTest*'` | `ui/SyncBannerUiTest.kt` W0 |
| SYNC-01 / SC-1 | Counts are DB queries (Plaud total, in library, safe, no longer listed) | unit | `--tests '*CountsDaoTest*'` | `db/CountsDaoTest.kt` W0 |
| SYNC-02 / SC-3 | Download: Range resume with `If-Match`, 403 re-fetch not counted, truncation/flipped byte/wrong length never safe, disk full keeps the partial | unit (FakeS3) | `--tests '*DownloadJobTest*'` | `vault/DownloadJobTest.kt` W0 |
| SYNC-02 / SC-3 | Crash injection at each commit step → restart → nothing safe without a matching file+hash; partials resume | unit | `--tests '*VaultCrashTest*'` | `vault/VaultCrashTest.kt` W0 |
| SYNC-02 / SC-3 | Verify: SHA read-back, Ogg CRC + EOS, duration within max(1 s, 0.5%); startup check demotes missing/wrong-size | unit | `--tests '*VaultVerifyTest*'` | `vault/VaultVerifyTest.kt` W0 (ports cases from ✅ `androidApp/src/test/.../ImportCopierTest.kt` and ✅ `desktopApp/src/jvmTest/.../DropImportTest.kt`) |
| SYNC-02 / SC-3 | DB triggers block DELETE on `recording`/`audio_blob`, hash change and un-setting safe audio; re-asserted after migration | unit (Room) | `--tests '*NoDeleteTriggerTest*'` | `db/NoDeleteTriggerTest.kt` W0 |
| SYNC-02 / SC-3 | HTTP factory refuses DELETE and Drive trash; Plaud tool enum is read-only | unit | `--tests '*HttpGuardTest*'` | `net/HttpGuardTest.kt` W0 |
| SYNC-02 / SC-3 | Static no-delete scan in `check`; planted forms go red; stale allowlist entry fails | script | `bash scripts/no-delete-scan.sh && python3 -I scripts/test_no_delete_scan.py` | both W0 |
| SYNC-02 / SC-3 | Red proof: planted `File.delete()` on a throwaway branch → CI red | one-off evidence | `gh run view <id> --json conclusion` recorded via `tools/evidence.sh` | evidence W0 |
| SC-3 / T-13 | Schema exported; `<n>.json` already on main is immutable; v1 migration harness | script + unit | `bash scripts/schema-freeze-check.sh`; `--tests '*MigrationTest*'` | both W0; `shared/schemas/` W0 |
| SYNC-04 / SC-2 | Magic-byte sniff: 9 positives, 6 negatives (mp3-in-wav, ADTS, flac, truncated mp3, renamed text, zero-byte) | unit | `--tests '*AudioSnifferTest*'` | `importer/AudioSnifferTest.kt` W0; fixtures W0 |
| SYNC-04 / SC-2 | Importer: copy not move, dedupe → "already in library", test-decode refusal reason, our-own-authority URI refused, names never in paths/logs | unit | `--tests '*ImporterTest*'` | `importer/ImporterTest.kt` W0 |
| SYNC-04 / SC-2 | Android share target: SEND + SEND_MULTIPLE `audio/*`, `content://` only, no `android:process` | Android unit / merged-manifest check | `scripts/gw :androidApp:testDebugUnitTest` + grep of merged manifest | `androidApp/src/test/.../ManifestContractTest.kt` W0 |
| SYNC-04 / SC-2 | Drive inbox: `md5Checksum` checked, local ledger, no write/move/trash request ever issued | unit (FakeDrive) | `--tests '*DriveInboxTest*'` | `drive/DriveInboxTest.kt` W0 (02-10) |
| SC-2 playback (Mac) | AudioToolbox decode + seek for wav/mp3/m4a/vorbis; Opus via the existing tests | unit (macOS-only, fail-not-skip) | `REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest --tests '*AudioToolbox*'` | `desktopApp/src/jvmTest/.../player/AudioToolboxPlayerTest.kt` W0; ✅ `OpusPlayerTest.kt` |
| SC-2 playback (Android) | Each positive fixture plays through `PlaybackService`; duration ±100 ms; 5 seeks ±100 ms | device | `scripts/gw :androidApp:connectedDebugAndroidTest` | `androidApp/src/androidTest/.../PlaybackServiceTest.kt` W0 |
| SET-01 / SC-5 | Zero-spend test pins `GET /v1/projects` (Deepgram) and `GET /v1/models` (Anthropic); 403 is a limited pass; raw body never surfaced | unit (MockEngine) | `--tests '*KeyTestClientTest*'` | `settings/KeyTestClientTest.kt` W0 |
| SET-01 / SC-5 | Sentinel secrets (RT/AT/key/presigned `X-Amz-Signature=SENTINEL`) never appear in logs, exception `toString()`, UI state | unit | `--tests '*PrivacyLogTest*'` | `privacy/PrivacyLogTest.kt` W0 |
| SET-01 / SC-5 | Keychain put/get/remove; locked → Unavailable ≠ Missing | unit (macOS-only) | `REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest --tests '*KeychainSecretStore*'` | `desktopApp/src/jvmTest/.../KeychainSecretStoreTest.kt` W0 |
| SET-01 / SC-5 | Keystore AES-GCM round trip, AAD bound to the entry name, file in `noBackupFilesDir` | device | `scripts/gw :androidApp:connectedDebugAndroidTest --tests…` [ASSUMED filter syntax; AGP uses `-Pandroid.testInstrumentationRunnerArguments.class=`] | `androidApp/src/androidTest/.../KeystoreSecretStoreTest.kt` W0 |
| SC-5 / T-16 | `allowBackup=false` + `dataExtractionRules` exclude every domain for cloud and device-transfer | Android unit (XML parse) | `scripts/gw :androidApp:testDebugUnitTest` | `androidApp/src/test/.../BackupRulesTest.kt` W0 |
| UI-02 / SC-4 | Day grouping, sort (4 keys), filter (source/safe/folder/date), calendar day counts, folder move wins over sync | Compose UI + unit | `--tests '*Library*'` | `ui/LibraryUiTest.kt`, `library/LibraryQueryTest.kt` W0 |
| UI-02 / SC-4 | One pane at 400 dp, two panes at 1000 dp (injected `windowAdaptiveInfo`); every state shows a word + icon (semantics text, not colour) | Compose UI | `--tests '*AdaptiveShellUiTest*'` | `ui/AdaptiveShellUiTest.kt` W0 |
| Fixtures integrity | Committed fixtures match the pinned hashes | script | `cd fixtures/audio && shasum -a 256 -c SHA256SUMS` (CI: `sha256sum -c`) | W0 |
| Regression (kept) | Consent, trigram, SDK spike | existing | `--tests '*Consent*' --tests '*Trigram*'` | ✅ `ConsentScreenTest.kt`, ✅ `spike/TrigramJvmTest.kt` |

### Manual-only / device verifications (each needs a `checkpoint:human-verify` task)

| SC | What the operator does | Why it can't run in CI | Captured by |
|---|---|---|---|
| SC-1 | Connect the real Plaud account on the Mac (02-01) and then the Fold (02-02); sync; compare the count and each item with the Plaud app; record the O-2 (`coverage`/`sources`, 9-vs-10), O-3 (`get_changes`) and O-5 (ETag MD5 shape, Range status) FACT lines | Real account; CI has no Plaud credentials | `tools/evidence.sh` blocks (counts, hashes and status codes only; no titles, ids or URLs) |
| SC-1 | A zero-alert drill is covered by the fake; optionally disconnect/reconnect to show NeedsReconnect | — | screenshot or evidence line |
| SC-2 | Fold: share a file from Files, the Drive app and the Plaud app (MP3 export); SAF pick from Drive. Mac: drag-drop, Cmd+O, and the Drive flow per the 02-06 spike result. All five formats play on both | Real share sheet, real Drive account, real decoders | evidence + operator attestation |
| SC-2 | 02-06 Drive spike: answer (a), (b), (c) under `drive.file` with the consent screen "In production" | Real Google account | spike evidence file; O-1 escalates if only the fallback holds |
| SC-2 | Packaged Mac app (`runDistributable`/DMG) plays every format (the D-21 spike gate) and the loopback OAuth works with `jdk.httpserver` included | Packaging + Mac audio output | evidence |
| SC-3 | Kill the app on the Fold mid-download; relaunch; the recording resumes and is never shown safe before verification | Real process death | evidence (state before/after, hash match) |
| SC-4 | Render the library on the Fold cover (compact), inner (expanded) and the Mac window, light and dark; fold/unfold mid-playback keeps audio | Real hinge/config changes; visual claims must be rendered (measured-interface) | screenshots + measured contrast |
| SC-5 | Key and Plaud grant present in Keystore/Keychain (existence only; never print values); grep over DB, app data and any backup for the key's last-8 sentinel returns 0; WR-02 logcat leak count = 0 | Real secure storage | evidence (counts only) |

### Sampling Rate
- **Per task commit:** the quick run command plus the specific `--tests` filter for the task. Add `scripts/gw :androidApp:testDebugUnitTest` when `:androidApp` changes, and `REQUIRE_MACOS_AUDIO=1 scripts/gw :desktopApp:jvmTest` when Mac audio or Keychain code changes.
- **Per wave merge:** the full suite command locally, then the PR's CI green (both the ubuntu jobs and `desktop-macos`).
- **Phase gate:** full suite green in CI on the PR head, plus every manual checkpoint above captured, before `/gsd-verify-work`.
- Keep each verify under ~5 minutes. P1's warm quick run was 6 s; the full `check` is longer on a cold cache.

### Wave 0 Gaps
- [ ] `jvmCommon` source set compiles on both targets (one-function proof) — prerequisite for everything in jvmCommon
- [ ] `androidx.room3` plugin + `shared/schemas/` + `scripts/schema-freeze-check.sh` (CI step, with `fetch-depth: 0`)
- [ ] `fixtures/audio/` (9 positive + 6 negative, each ≤100 KB, total ≤1 MB) + `SHA256SUMS` + `tools/make-audio-fixtures.sh`
- [ ] Fake harness in `shared/src/jvmTest/.../fakes/`: `FakePlaud` (register, token rotation + replay, MCP JSON+SSE, paged list with `schema_version`/`coverage`/`sources`), `FakeS3` (Range, 403, truncation, flipped byte, wrong length, 500), `FakeDrive`
- [ ] Capturing `Log` sink + sentinel constants for `PrivacyLogTest`
- [ ] `scripts/no-delete-scan.sh` + `scripts/test_no_delete_scan.py` + `noDeleteScan` Exec task wired into root `check` (same pattern as `appNameScan`, `build.gradle.kts:14-24`) + a CI self-test step in the `secrets` job
- [ ] `.github/workflows/ci.yml` `desktop-macos` job on `macos-latest`: SHA-pinned actions (01-14-T2 rule), `REQUIRE_MACOS_AUDIO=1 ./gradlew :desktopApp:jvmTest`; no `self-hosted`, no `continue-on-error`
- [ ] Remove the `tools/plaud-probe/test_probe.py` CI step when the probe is deleted (02-07)
- [ ] New deps from the Standard Stack table in the catalog; Licensee `allowUrl` for play-services-auth

## Security Domain

`security_enforcement: true`, ASVS L1, block on high [VERIFIED: .planning/config.json].

### Applicable ASVS Categories

| ASVS Category | Applies | Standard Control (detail in the threat table) |
|---|---|---|
| V1 Architecture | yes | One HTTP client factory; bearer audience pinning; read-only Plaud tool enum (T-06, T-15) |
| V2 Authentication | yes (OAuth client) | RFC 8252: DCR public client, PKCE S256, `state` before `error`; private-use scheme (Android), `127.0.0.1` loopback (Mac); Google `AuthorizationClient` (D-01, D-19) |
| V3 Session | yes (tokens) | Rotation honoured; single-flight, persist-before-use; visible reconnect (D-02, T-14, T-17) |
| V4 Access Control | limited | `drive.file` only, re-checked per use; Plaud `file-audio` scope; own-authority URIs refused |
| V5 Input Validation | yes | Magic-byte sniff, test-decode, bounded decoders; names → titles only; strict MCP parsing; 16 MiB JSON cap (D-16, D-03) |
| V6 Cryptography | yes | Keystore AES-256-GCM (AAD = entry name); Keychain `SecItem*`; `MessageDigest` SHA-256; no hand-rolled crypto (D-26) |
| V7 Errors & Logging | yes | `Secret` masking; never log tokens/keys/presigned URLs/titles/names; class + status only; no Ktor `Logging` (T-12) |
| V8 Data Protection | yes | `allowBackup=false` + `dataExtractionRules`; `noBackupFilesDir`; app-private vault (T-16) |
| V9 Communications | yes | HTTPS only; no custom TrustManager; S3 client unauthenticated, IP-literal/loopback refused; no pinning (deliberate) |
| V10/V14 Config & Supply chain | yes | Licensee default-deny; gitleaks + privacy scan; Mac Drive client secret from an uncommitted property/env (D-19) |
| V12 Files | yes | Hash-computed paths; copy-not-move; read-only files; quarantine; no delete verb (D-12, D-14) |

### Known Threat Patterns for this phase

| Pattern | STRIDE | Mitigation (decision) | Test that proves it |
|---|---|---|---|
| Auth-code interception by another app registering `com.markxailabs.markora:` | Spoofing / Info disclosure | PKCE S256 + `state`; per-install DCR client; App Links rejected (a failed verification would send the code to a MarkX server) | `OAuthPkceFlowTest` (wrong state, missing verifier, unsolicited callback dropped, 10-min single-use pending state) |
| Loopback port hijack on the Mac | Spoofing | Bind `127.0.0.1` only, ephemeral port, `state` check; a busy port → fresh DCR (Q-2 open) | `OAuthPkceFlowTest` loopback cases |
| Refresh-token replay / race → grant revoked | DoS / Repudiation | Single-flight mutex, persist-before-use, same-token retry on an ambiguous failure, single process/instance | `PlaudTokenManagerTest` with FakePlaud replay detection |
| Token theft from storage or backup | Info disclosure | Keystore/Keychain only; never in Room DB, prefs, logs or backups; `noBackupFilesDir`; extraction rules | `BackupRulesTest`, `PrivacyLogTest`, SC-5 device grep = 0 |
| Presigned S3 URL leak (a one-hour bearer capability) | Info disclosure | Memory-only, never persisted or logged (host only); unauthenticated client; refetched per attempt | `PrivacyLogTest` sentinel `X-Amz-Signature=SENTINEL`; DB column audit |
| Bearer sent to the wrong host (SSRF-style leak via a URL field) | Info disclosure | Audience pinning: the Plaud bearer only to `mcp.plaud.ai`; the Google bearer only to googleapis hosts; S3 gets none | `HttpGuardTest` (bearer absent on S3 and foreign-host requests) |
| Malicious `content://` (own provider, huge stream, wrong type) | Tampering / DoS | Refuse own authority; batch cap; sniff + test-decode; bounded allocations; copy while the grant is live | `ImporterTest`, `AudioSnifferTest` negatives |
| Path traversal via imported display name or Drive name (`../`, `/`, NUL) | Tampering | Names never used in paths; vault path = `audio/<sha256>.<ext>` computed; names sanitised for titles only | `ImporterTest` with `../../x.mp3`, NUL and RTL-override names: file lands at the hash path; the name appears only as the title |
| A deletion path introduced in code (local, Plaud or Drive) | Tampering (integrity) | No delete verb; DB triggers; HTTP DELETE/trash refusal; read-only enum; static scan + red proof | `NoDeleteTriggerTest`, `HttpGuardTest`, `test_no_delete_scan.py`, the CI-red evidence |
| Falsely "safe" recording after truncation or a crash | Tampering (integrity) | Derived safe state; commit order; verify (SHA read-back, length, ETag MD5 if plain, Ogg CRC/EOS, duration) | `DownloadJobTest`, `VaultCrashTest`, `VaultVerifyTest` |
| Provider error body echoes the key back into the UI | Info disclosure | Never display raw bodies; classify by status | `KeyTestClientTest` |
| A one-tap key test drifts onto a billable endpoint | Financial / Elevation | Method and path pinned by a test | `KeyTestClientTest` asserts `GET /v1/projects`, `GET /v1/models` |
| Plaud API change makes a sync silently report 0 | Repudiation / integrity | Schema-drift → visible error; zero/drop guards | `PlaudMcpClientTest`, `SyncGuardTest` |
| Drive over-scope | Elevation | `drive.file` only; `drive`/`drive.readonly` banned; granted scope re-checked | `DriveInboxTest` scope assertion; a grep for `drive.readonly` in the scan |

## Environment Availability

Probed this session:
- **Available:** JDK 21.0.13.1 (Homebrew, used by `scripts/gw`); the Android SDK at `sdk.dir`; `adb` (not on PATH, call it as `<sdk>/platform-tools/adb`); ffmpeg/ffprobe (libopus, libmp3lame, aac, alac, flac, experimental vorbis); `/usr/bin/afconvert`; gh; python3 3.15.0; uv; ruby.
- **CI:** the repo is PUBLIC, so the GitHub-hosted `macos-latest` runner is free.
- **Not present now:** the Fold is not connected (`adb devices` is empty). The operator connects it at device checkpoints.
- **Operator-held:** the Plaud account, the Google account, and a GCP project with an Android OAuth client (package + debug SHA-1) and a Desktop client. These must exist before 02-06, so that is an operator setup checkpoint. Fakes cover CI.

## Open Questions (still open after CONTEXT.md)

The full list is CONTEXT.md:284-300. Below are only the items that change plan structure, plus two gaps CONTEXT does not list:
1. **O-2 / O-3 / O-5** (measured in 02-01): SC-1 cannot close until O-2 explains the 9-vs-10 gap. 02-07 depends on the 02-01 FACT lines.
2. **Drive spike (a)/(b)/(c)** (02-06): decides what 02-10 builds; O-1 escalates to the operator only if just the fallback holds.
3. **jvmCommon DSL** (D-spine:462, UNVERIFIED): a Wave 0 compile proof, not a question for the operator.
4. **CMP 1.13.0 runtime pairing** for navigation-compose 2.10.0 / lifecycle 2.11.0 / adaptive 1.3.0: the dependency lower bounds are satisfied (verified this session), and binary compatibility is proven by the first `check`.
5. **Q-8 (D-security):** Licensee on JNA's dual licence is argued from source (D-platform M3); the play-services-auth `allowUrl` is needed (POM read this session). Both are proven by `check`.
6. **Mac signing** (CONTEXT:300): ad hoc by default; Keychain ACL prompts may appear after rebuilds. The SC-5 checkpoint should note which signing mode was used.

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|---|---|---|
| A1 | The `package-legitimacy` seam does not cover Maven, so registry metadata was used instead | Package Legitimacy Audit | Low; all packages come from Google/JetBrains/JNA official groups |
| A2 | navigation-compose 2.10.0 / lifecycle 2.11.0 / adaptive 1.3.0 are binary-compatible with CMP 1.13.0 | Standard Stack | Build or runtime errors; pin to versions named in the CMP 1.13.0 release notes |
| A3 | `:androidApp:connectedDebugAndroidTest` is the instrumented task name and class filtering uses the runner-argument property | Validation | Verify commands need adjusting; resolve with `:androidApp:tasks --all` as P1 did |
| A4 | The `applyDefaultHierarchyTemplate` DSL from D-spine works with `com.android.kotlin.multiplatform.library` | Pitfalls | The Wave 0 proof fails; fall back to explicit `val jvmCommon by creating { dependsOn(commonMain) }` wiring |

## Sources

### Primary (HIGH, read this session)
- Repo: `gradle/libs.versions.toml`, `build.gradle.kts`, `shared|desktopApp|androidApp/build.gradle.kts`, `.github/workflows/ci.yml`, `scripts/gw`, `tools/evidence.sh`, `androidApp/src/main/AndroidManifest.xml`, `.planning/config.json`, `02-CONTEXT.md`, `01-VALIDATION.md`, `REQUIREMENTS.md`, `ROADMAP.md`
- `scripts/gw check --dry-run` (task membership of `check`)
- Google Maven / Maven Central `maven-metadata.xml`, POMs and `.module` files for every row in Standard Stack; the `room3-gradle-plugin-3.0.3.jar` contents + `javap`

### Secondary (fleet, cited at section level)
- `_discuss/D-spine.md`, `D-security.md`, `D-data.md`, `D-sync.md`, `D-platform.md` (each with their own source citations)

## Metadata
- Standard stack: HIGH (versions verified against registries; pairing A2 is the one assumption)
- Validation architecture: HIGH (commands taken from the real build and P1 practice; test files are Wave 0 by design)
- Security: HIGH for controls (locked decisions); MEDIUM for Plaud server behaviour (Q-1..Q-3 unmeasured)
- Research date: 2026-12-05. Valid until 2027-01-04 (stable stack), or sooner if Plaud's MCP server changes schema
