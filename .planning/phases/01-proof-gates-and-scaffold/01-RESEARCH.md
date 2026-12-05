# Phase 1: Proof Gates and Scaffold - Research

**Researched:** 2026-12-02
**Domain:** KMP/Compose Multiplatform scaffold (AGP 9), Room 3 FTS5, Plaud MCP OAuth probe, Deepgram eval harness, Anthropic Java SDK on Android, JVM Opus playback, licence gating
**Confidence:** HIGH for the build and API surfaces (read at source today). MEDIUM for runtime behaviour that only the device or the first build can prove.

<user_constraints>
## User Constraints (from CONTEXT.md)

**Size note:** `01-CONTEXT.md` is the authority. Its `<decisions>` block (D-01..D-33, ~20 KB) is **not duplicated** here because of the 50 KB cap (T5). The planner MUST read `01-CONTEXT.md` lines 31-195 in full. The index below quotes the values each plan task will touch.

### Locked Decisions
Read `01-CONTEXT.md` lines 31-195 (D-01..D-33) in full; they are binding and are not repeated here (T5 cap). The values the build tasks touch, verbatim:
- D-18 "`com.markxailabs.companion`, used for applicationId, bundle ID, Kotlin root package, data dir and Keychain service prefix".
- D-21 "minSdk 26, targetSdk 37, compileSdk 37.1". D-16 pins (see Standard Stack): "Gradle daemon JVM pinned to 21"; fallback one bump at a time on evidence.
- D-17 "`APP_NAME=Markora` in `gradle.properties`, overridable by the `APP_NAME` environment variable".
- D-14 SC-2 command: "`uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden`".
- D-11 "`model=nova-3&smart_format=true&punctuate=true&diarize_model=<current recommended>&utterances=true&mip_opt_out=true`" with C1 `language=multi`, C2 + `language_hint=hi&language_hint=en`, C3 `language=hi`, C4 `detect_language=true`.
- D-31 "`security add-generic-password -s markora-deepgram -a "$USER" -w`, and `markora-anthropic`".

### Claude's Discretion (verbatim)
Exact file layout inside modules, Gradle convention style (version catalog yes, build-logic only if needed), test naming, the probe's internal structure, the Ogg reader implementation, consent-notice draft wording (operator approves), evidence prose.

### Deferred Ideas (OUT OF SCOPE, verbatim)
- BLE protocol read (and any device probe): the later optional BLE phase.
- Latin-folded search index (D-12 contract): Phase 6.
- R8/minify on the Anthropic SDK: the first release build.
- macOS CI runner and notarization: not needed for personal use.
- `jvmCommon` source set: Phase 4, when shared LLM code needs it.
</user_constraints>

## Summary

The *what* is settled in `01-CONTEXT.md` (from four Opus architects, `_discuss/D-*.md`). This file adds the *how*: the Gradle/AGP/CMP DSL, Maven coordinates, Room 3 sources, the Plaud MCP source, Licensee, Concentus/Sonic, the Anthropic SDK 3.16.0 sources, and the Deepgram and Anthropic docs, all re-read today.

There are 13 corrections (C1–C13 below). Six would break a build or gate if missed:
- C1: `:desktopApp:jvmTest` needs `:desktopApp` to be KMP `jvm()`.
- C2: in CMP 1.13 `compose.material3` points to material3 1.9.0, and `currentOs` is deprecated.
- P1: the root needs the `base` plugin for the scans to join `check`.
- C6: Concentus's POM licence fails Licensee.
- C4: Room 3 DAOs must be `suspend`, and its builders are platform-only.
- C5: the `Markora` literal scan collides with planned names.

**Primary recommendation:** three modules: `:shared` (KMP, `android {}` via `com.android.kotlin.multiplatform.library`, plus `jvm()`), `:androidApp` (`com.android.application`) and `:desktopApp` (KMP `jvm()` + Compose Desktop). Use direct `org.jetbrains.compose.*:1.13.0` catalog coordinates and commit `gradle/gradle-daemon-jvm.properties` with `toolchainVersion=21`. Put Licensee on both apps, and have a `base`-plugin root `check` run two shell scans. The Plaud probe is a stdlib Python MCP client that reads `structuredContent`.

## Corrections and conflicts found (planner must act)

| # | Finding (evidence) | Action |
|---|---|---|
| C1 | D-15 (spine) puts `org.jetbrains.kotlin.jvm` on `:desktopApp`, but D-22/CLAUDE.md run `:desktopApp:jvmTest`; a `kotlin.jvm` module only has `test` [ASSUMED: KGP convention] | `:desktopApp` = KMP + `jvm()`. Sonic.java in `src/jvmMain/java` (exists without `withJava()` since Kotlin 2.1.20 [CITED: kotlinlang multiplatform-compatibility-guide]). Licensee supports the KMP plugin [VERIFIED: README 1.14.1 L101-108] |
| C2 | CMP 1.13.0 plugin: `compose.material3` hard-codes `"org.jetbrains.compose.material3:material3:1.9.0"`; "currentOs is deprecated and will be removed in a future release" [VERIFIED: strings in `compose-gradle-plugin-1.13.0.jar`] | Direct catalog coordinates at 1.13.0. Skiko natives are transitive (`ui-skiko-desktop` runtime → `skiko-awt-runtime-all:0.156.1`) [VERIFIED: .module] |
| C3 | `androidDeviceTest` exists only under the KMP library plugin [CITED: android plugin page]; the `:androidApp` SDK test uses `src/androidTest` / `connectedDebugAndroidTest` [ASSUMED] | Discover task names: `./gradlew :shared:tasks --all \| grep -i connected` |
| C4 | Room 3 "DAO functions have to be suspending" [CITED: releases/room3]; common `expect object Room` has only `MASTER_TABLE_NAME`; builders live in `jvmMain` (`Room.jvm.kt:38-41`) and `androidMain` (`Room.android.kt:41-81`) [VERIFIED: room3-runtime 3.0.3 sources] | `suspend` DAO, `runTest`, builders in the platform test runners |
| C5 | D-17's literal-name scan hits `MarkoraSpike` (D-stt-eval tag), `~/MarkoraGolden`, `~/Markora-private` (01-CONTEXT.md:60, :84) | Scan app source only (`shared/ androidApp/ desktopApp/ *.kts`), case-sensitive. Neutral logcat tag (e.g. `companion`). Tools take data dirs as arguments or are excluded with a stated reason |
| C6 | Concentus POM `<name>LICENSE</name>` → Licensee cannot map it. POM SCM `github.com/jaredmdobson/concentus.git` is 404 [VERIFIED: POM, gh api]. The licence text is BSD-3 (Opus) [VERIFIED: curl LICENSE] | `allowDependency("io.github.jaredmdobson","concentus","1.0.2") { because(...) }` + human-verify |
| C7 | `Modifier.dragAndDropTarget(shouldStartDragAndDrop, target)` is **not** experimental in foundation 1.13.0 (`DragAndDropTarget.kt:41-45`). `awtTransferable`/`dragData()` are `@ExperimentalComposeUiApi` (`DragAndDrop.desktop.kt:150-172`) [VERIFIED: sources jars] | Opt in to `ExperimentalComposeUiApi` only. `DragData.FilesList.readFiles()` returns **URI strings** |
| C8 | Plaud tool results are `{content:[{type:"text", text: wrapUntrusted(json)}], structuredContent: result}`. The transport is stateless Streamable HTTP and may reply as SSE (`chunk-236272KX.js:1807-1827,1637-1643`; `server-6DDOX7K3.js:6578-6583`) [VERIFIED] | Parse `result.structuredContent`. Accept `application/json` and `text/event-stream` |
| C9 | Deepgram: "For new integrations, use `diarize_model=latest`", which "Resolves to the latest GA batch diarizer (currently v2)". Both `diarize` and `diarize_model` set → rejected [CITED: docs/diarization] | Harness sends `diarize_model=v2` (identical today, cache-comparable) and records `metadata.diarize_info.arch` |
| C10 | GitHub Free private: "**$12 USD** of compute usage per month"; Linux 2-core $0.006/min (= 2,000 min), macOS $0.062/min, 500 MB artifacts [CITED: docs.github.com Actions billing] | D-22 assumption holds. Keep artifacts small |
| C11 | A Gradle `-Pandroid.testInstrumentationRunnerArguments.*` key lands in Gradle argv and maybe configuration-cache state [ASSUMED] | `adb shell am instrument -e anthropicKey …` after installing (Pattern 6). Grep logcat for the key prefix: must be 0 |
| C12 | An app-module instrumentation test runs in the app process, so it needs INTERNET in the **app** manifest [ASSUMED] | Add INTERNET to the main manifest |
| C13 | The legitimacy seam flags `jiwer` (no-repository; really `jitsi/jiwer`, Apache-2.0) and `indic-transliteration` 2.3.83 (too-new: 2026-11-26) as SUS | Hash-pin (`uv pip compile --generate-hashes`), one human-verify checkpoint |


<phase_requirements>
## Phase Requirements

| ID | Description | Research Support |
|----|-------------|------------------|
| STT-03 | Nova-3 `language=multi` default (Hindi + English mixed), per-recording/global language pin; the Hinglish default (`multi` vs `hi`) is chosen by measured WER on the operator's golden set | Deepgram params verified today (C9, `language_hint` syntax below); count_tokens request shape; harness validation map |
| LEGAL-01 | Recording-consent notice; `THIRD_PARTY.md` records the origin and licence of reused code; no AGPL | Licensee 1.14.1 config + tasks; scan scripts + root `base` plugin (P1); Concentus/Sonic provenance; consent UI test via `runComposeUiTest` |
</phase_requirements>

## Project Constraints (from CLAUDE.md)
- Stack pins are as in CLAUDE.md. **Never** use pre-release artifacts (Room 3.1.0-alpha, sqlite 2.8.0-alpha, Kotlin 2.5.0-RC).
- `APP_NAME` is one config value, never hard-coded. Privacy: audio and transcripts stay on the operator's devices and Drive; nothing goes to MarkX servers.
- `drive.file` only (not in this phase). Avoid Wispr Flow, `gpt-4o-transcribe-diarize`, Flutter, `drive` scopes, java-keyring, stock Android SQLite for search, Koog, KCEF.
- Headless tests: `./gradlew :shared:jvmTest :desktopApp:jvmTest` (this forces C1).
- GSD workflow: edits go through `/gsd-execute-phase`. Global rules:
  - CI is the verdict. Never `--no-verify` and never `core.hooksPath`.
  - Add `# pragma: allowlist secret` inline on secret-like fixtures.
  - Anti-fabrication: write `MEASUREMENT UNAVAILABLE — <need>` instead of a number you did not measure.
  - Pass `model=` explicitly on every Agent spawn.

## Architectural Responsibility Map

| Capability | Primary Tier | Secondary Tier | Rationale |
|---|---|---|---|
| Plaud ingest probe (G1) | Dev tool (Python stdlib, operator Terminal) | Plaud MCP server (external) | Must run before the JDK exists, and secrets never enter Claude's context |
| STT eval (G2) | Dev tool (`tools/stt-eval`, Python) | Deepgram + Anthropic count_tokens (external) | Not product code; the scoring step is offline and deterministic |
| Consent screen, AppConfig | `:shared` commonMain (Compose) | `:androidApp` / `:desktopApp` entry points (marker file IO) | One UI, two thin hosts |
| FTS5 spike | `:shared` (Room 3 + bundled SQLite) | — | Same SQLite build on both targets |
| Anthropic SDK spike | `:androidApp` instrumented test | — | Android-only risk (ART, OkHttp 5) |
| Opus player, drag-and-drop | `:desktopApp` jvmMain | — | Desktop-only |
| Share-target import | `:androidApp` (manifest + MainActivity) | — | Android-only |
| Licence gate | Gradle (`:androidApp`, `:desktopApp` Licensee; root scans) | CI | Leaf modules see every shipped dependency |

## Standard Stack

### Version catalog (`gradle/libs.versions.toml`). Every coordinate below was resolved on Maven Central or Google Maven today
```toml
[versions]
kotlin = "2.4.21"
agp = "9.5.3"
compose-mp = "1.13.0"
ksp = "2.3.14"
room3 = "3.0.3"
sqlite = "2.7.1"
coroutines = "1.11.0"
serialization = "1.13.0"
activity-compose = "1.13.0"
androidx-test-runner = "1.7.0"
androidx-test-ext-junit = "1.3.0"
anthropic = "3.16.0"
ktor = "3.6.2"
concentus = "1.0.2"
licensee = "1.14.1"

[libraries]
compose-runtime = { module = "org.jetbrains.compose.runtime:runtime", version.ref = "compose-mp" }
compose-foundation = { module = "org.jetbrains.compose.foundation:foundation", version.ref = "compose-mp" }
compose-material3 = { module = "org.jetbrains.compose.material3:material3", version.ref = "compose-mp" }
compose-ui = { module = "org.jetbrains.compose.ui:ui", version.ref = "compose-mp" }
compose-ui-test = { module = "org.jetbrains.compose.ui:ui-test", version.ref = "compose-mp" }
room3-runtime = { module = "androidx.room3:room3-runtime", version.ref = "room3" }
room3-compiler = { module = "androidx.room3:room3-compiler", version.ref = "room3" }
sqlite-bundled = { module = "androidx.sqlite:sqlite-bundled", version.ref = "sqlite" }
kotlinx-coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-swing = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-swing", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
kotlin-test = { module = "org.jetbrains.kotlin:kotlin-test", version.ref = "kotlin" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activity-compose" }
androidx-test-runner = { module = "androidx.test:runner", version.ref = "androidx-test-runner" }
androidx-test-ext-junit = { module = "androidx.test.ext:junit", version.ref = "androidx-test-ext-junit" }
anthropic-java = { module = "com.anthropic:anthropic-java", version.ref = "anthropic" }
ktor-client-okhttp = { module = "io.ktor:ktor-client-okhttp", version.ref = "ktor" }
concentus = { module = "io.github.jaredmdobson:concentus", version.ref = "concentus" }

[plugins]
kotlin-multiplatform = { id = "org.jetbrains.kotlin.multiplatform", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
compose-compiler = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
compose-multiplatform = { id = "org.jetbrains.compose", version.ref = "compose-mp" }
android-application = { id = "com.android.application", version.ref = "agp" }
android-kmp-library = { id = "com.android.kotlin.multiplatform.library", version.ref = "agp" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
licensee = { id = "app.cash.licensee", version.ref = "licensee" }
```
Provenance:
- Plugin markers return HTTP 200 on Maven Central for licensee, compose, compose-compiler and ksp. The AGP marker `com.android.kotlin.multiplatform.library.gradle.plugin-9.5.3.pom` returns 200 on Google Maven [VERIFIED: curl].
- Room 3 coordinates: [CITED: developer.android.com/jetpack/androidx/releases/room3, "`implementation("androidx.room3:room3-runtime:$room_version")` / `ksp("androidx.room3:room3-compiler:$room_version")`"].
- CMP library coordinates: [CITED: CMP v1.13.0 release notes, Components table].
- `pluginManagement` and `dependencyResolutionManagement` repositories: `google()`, `mavenCentral()`, `gradlePluginPortal()`.

**Pinned outside the catalog:**
- Wrapper `distributionSha256Sum=bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01` [VERIFIED: services.gradle.org sha256 today].
- `Sonic.java` at commit `1d7051354f32392a3b3cdb8a8bcfe56e6f8b744f`, file sha256 `c23fb313fafa9cdab4c9aa291bfdc2426f33a42d0e19e3e8d1cfd3f85258d7df`, Apache-2.0 header intact [VERIFIED: gh api + shasum].
- PyPI `jiwer==4.0.0` (Apache-2.0) and `indic-transliteration==2.3.83` (MIT, **no extras**: the extras pull `aksharamukha`, AGPL) [VERIFIED: PyPI JSON `requires_dist` lists `aksharamukha; extra == "extras"`].

Alternatives: jk1 3.1.6 is the locked Licensee fallback (D-30). Vendoring upstream Concentus is the C6 fallback. `diarize_model=latest` is for Phase 3 (C9).

## Package Legitimacy Audit

The `gsd_run package-legitimacy` seam supports npm/pypi/crates only. Maven artifacts were verified by hand: Maven Central or Google Maven metadata, plus an official doc or the source repo.

| Package | Registry | Age / latest | Source Repo | Verdict | Disposition |
|---|---|---|---|---|---|
| jiwer 4.0.0 | PyPI | published 2025-06-19 | github.com/jitsi/jiwer (Apache-2.0) | SUS (seam: no-repository) | Approved after checkpoint:human-verify; hash-pinned |
| indic-transliteration 2.3.83 | PyPI | published 2026-11-26, 147 releases | github.com/indic-transliteration/indic_transliteration_py (MIT) | SUS (seam: too-new) | Flagged: checkpoint:human-verify; hash-pinned; **never `[extras]`** |
| io.github.jaredmdobson:concentus 1.0.2 | Maven Central | 2024-05-21 | POM SCM 404; code is lostromb/concentus (BSD-3 text) | manual: SUS | Flagged: checkpoint:human-verify (C6); functional decode test is the backstop |
| androidx.room3/sqlite/activity/test; org.jetbrains.compose 1.13.0, kotlinx, Kotlin; anthropic-java 3.16.0 (POM Apache-2.0); ktor 3.6.2; licensee 1.14.1 | Google Maven / Maven Central | stable | official orgs | OK (official docs or source repo) | Approved |

**Packages removed due to [SLOP]:** none. **Flagged [SUS]:** jiwer, indic-transliteration, concentus. The planner inserts `checkpoint:human-verify` before each.

## Architecture Patterns

### System flow
```
Operator Terminal ── probe.py ──DCR/PKCE──▶ mcp.plaud.ai (/register,/authorize,/token)
        │                     └─JSON-RPC POST /mcp (Bearer)──▶ list_recordings → get_recording{include_downloads}
        │                                                         └─ download_url (no auth header) ─▶ ~/Markora-private/phase1/*.bin ─▶ ffprobe ─▶ evidence/G1
        ├── eval.py transcribe ──▶ api.deepgram.com/v1/listen (C1..C5) ─▶ ~/MarkoraGolden/cache (sha-keyed, ledger cap $5)
        ├── eval.py tokens ──▶ api.anthropic.com/v1/messages/count_tokens (free)
        └── eval.py score (offline) ─▶ verdict table ─▶ evidence/G2
Gradle root (base: check ─▶ licence-header-scan.sh, app-name-scan.sh)
  ├─ :shared  commonMain: App(), ConsentScreen, AppConfig(gen), Room FTS spike ── jvmTest (CI) / androidDeviceTest (Fold)
  ├─ :androidApp  MainActivity(consent, share-target import) ── androidTest: Anthropic SDK spike (am instrument -e key)
  └─ :desktopApp  main(Window, drop target) + OpusPlayer(Ogg→Concentus→Sonic→SourceDataLine) ── jvmTest (CI)
Licensee(:androidApp licenseeDebug/Release, :desktopApp licenseeJvm) ─▶ check ─▶ CI ubuntu-latest
```

### Recommended structure
```
settings.gradle.kts  build.gradle.kts(root: base + scans)  gradle.properties(APP_NAME=Markora)
gradle/libs.versions.toml  gradle/gradle-daemon-jvm.properties  gradle/wrapper/*
shared/src/{commonMain,commonTest,jvmTest,androidDeviceTest}/kotlin/com/markxailabs/companion/...
androidApp/src/{main,androidTest}/...
desktopApp/src/{jvmMain/kotlin,jvmMain/java/sonic/Sonic.java,jvmTest/kotlin}
tools/{plaud-probe/probe.py, stt-eval/{eval.py,test_eval.py,requirements.txt}, evidence.sh}
scripts/{bootstrap-macos.sh, licence-header-scan.sh, app-name-scan.sh}
.github/workflows/ci.yml  .pre-commit-config.yaml  .secrets.baseline  .gitignore  THIRD_PARTY.md
```

### Pattern 1: Daemon JVM pin
Commit `gradle/gradle-daemon-jvm.properties` containing just `toolchainVersion=21`.
- "it takes precedence over `JAVA_HOME` and `org.gradle.java.home`" [CITED: docs.gradle.org gradle_daemon.html].
- Do not run `updateDaemonJvm`: it "requires toolchain download repositories" and adds download URLs. Without them the build fails fast if JDK 21 is missing.
- Toolchain auto-detection covers `JAVA_HOME` and OS locations, but **Homebrew is not listed** [CITED: toolchains.html]. So `bootstrap-macos.sh` exports `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` [ASSUMED layout; the script asserts `java -version`].
- CI: `setup-java` temurin 21. Verify with `./gradlew --version`.

### Pattern 2: `:shared` build (AGP 9 Android-KMP library)
```kotlin
plugins {
    alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform); alias(libs.plugins.compose.compiler); alias(libs.plugins.ksp)
}
val appName: String = providers.environmentVariable("APP_NAME")
    .orElse(providers.gradleProperty("APP_NAME")).get()
require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}"))) { "APP_NAME unsafe: '$appName'" }
val genAppConfig = tasks.register("genAppConfig") {
    val out = layout.buildDirectory.dir("generated/appConfig")
    inputs.property("appName", appName); outputs.dir(out)
    doLast { out.get().file("com/markxailabs/companion/AppConfig.kt").asFile.apply { parentFile.mkdirs()
        writeText("package com.markxailabs.companion\n\nobject AppConfig { const val APP_NAME = \"$appName\" }\n") } }
}
kotlin {
    android {
        namespace = "com.markxailabs.companion.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
        withDeviceTestBuilder { sourceSetTreeName = "test" }   // androidDeviceTest sees commonTest
            .configure { instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    }
    jvm()
    sourceSets {
        commonMain { kotlin.srcDir(genAppConfig)
            dependencies { implementation(libs.compose.runtime); implementation(libs.compose.foundation)
                implementation(libs.compose.material3); implementation(libs.compose.ui)
                implementation(libs.room3.runtime); implementation(libs.sqlite.bundled) } }
        commonTest.dependencies { implementation(libs.kotlin.test); implementation(libs.kotlinx.coroutines.test) }
        jvmTest.dependencies { implementation(libs.compose.ui.test) }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner); implementation(libs.androidx.test.ext.junit) }
    }
}
dependencies { add("kspAndroid", libs.room3.compiler); add("kspJvm", libs.room3.compiler) }
```
Sources:
- `compileSdk { version = release(37) { minorApiLevel = 1 } }` [CITED: CMP 1.13.0 release notes; developer.android.com/kotlin/multiplatform/plugin "Configure a minor compile SDK version"].
- `withDeviceTestBuilder { sourceSetTreeName = "test" }`, the source-set names `androidDeviceTest`/`androidHostTest`, and "tests disabled by default" [CITED: same page]. The `.configure { instrumentationRunner }` chaining on the device builder is [ASSUMED], by analogy with the doc's `withHostTestBuilder {}.configure {}`. Fallback: `withDeviceTest { instrumentationRunner = … }`, also on the page.
- "Since KSP 2.3.12, the catch-all `ksp(...)` configuration causes a build error in multiplatform projects". Per-target names follow `ksp<Target>`, e.g. `kspAndroid` and `kspJvmTest` [CITED: kotlinlang.org/docs/ksp-multiplatform.html, updated 2026-11-17].
- The Android-KMP plugin has no `BuildConfig` [CITED: plugin page], which is why `genAppConfig` exists.

### Pattern 3: `:androidApp` and `:desktopApp`
```kotlin
// androidApp/build.gradle.kts (AGP 9 built-in Kotlin: no org.jetbrains.kotlin.android)
plugins { alias(libs.plugins.android.application); alias(libs.plugins.compose.compiler)
          alias(libs.plugins.kotlin.serialization); alias(libs.plugins.licensee) }
android {
    namespace = "com.markxailabs.companion"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig { applicationId = "com.markxailabs.companion"; minSdk = 26; targetSdk = 37
        versionCode = 1; versionName = "0.1"; manifestPlaceholders["appName"] = appName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
}
dependencies {
    implementation(project(":shared")); implementation(libs.androidx.activity.compose)
    androidTestImplementation(libs.anthropic.java); androidTestImplementation(libs.ktor.client.okhttp)
    androidTestImplementation(libs.kotlinx.serialization.json)
    androidTestImplementation(libs.androidx.test.runner); androidTestImplementation(libs.androidx.test.ext.junit)
}
// desktopApp/build.gradle.kts: KMP jvm() so :desktopApp:jvmTest exists (C1)
plugins { alias(libs.plugins.kotlin.multiplatform); alias(libs.plugins.compose.multiplatform)
          alias(libs.plugins.compose.compiler); alias(libs.plugins.licensee) }
kotlin { jvm(); jvmToolchain(21)
    sourceSets { jvmMain.dependencies { implementation(project(":shared")); implementation(libs.compose.ui)
            implementation(libs.compose.foundation); implementation(libs.compose.material3)
            implementation(libs.kotlinx.coroutines.swing); implementation(libs.concentus) }
        jvmTest.dependencies { implementation(libs.kotlin.test); implementation(libs.compose.ui.test) } } }
compose.desktop.application { mainClass = "com.markxailabs.companion.desktop.MainKt"
    nativeDistributions { targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Dmg)
        packageName = appName; macOS { bundleID = "com.markxailabs.companion" } } }
```
- `appName` is read and validated in each consuming script, as in Pattern 2.
- Android manifest: `<application android:label="${appName}">`, `<uses-permission android:name="android.permission.INTERNET"/>` (C12), and a `MainActivity` with `android:launchMode="singleTop"` plus the D-26 `SEND`/`audio/*` intent filter.
- The anthropic/ktor test deps are `androidTestImplementation`: Licensee does **not** see them in Phase 1. Recorded as a known blind spot until Phase 4 makes them `implementation`.
- CMP 1.13: "JRE fonts are now stripped from the distributable by default" (`stripJreFonts = false` restores them) [CITED: release notes]. This only matters for `createDistributable`/`packageDmg`.

### Pattern 4: Room 3 FTS5 spike (exact API)
```kotlin
// commonMain: com.markxailabs.companion.spike
@Entity @Fts5(tokenizer = FtsOptions.TOKENIZER_TRIGRAM)
data class SpikeSegmentFts(@PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long, val text: String)
@Dao interface SpikeDao {
    @Insert suspend fun insert(rows: List<SpikeSegmentFts>)
    @Query("SELECT rowid FROM SpikeSegmentFts WHERE SpikeSegmentFts MATCH :q ORDER BY rowid") suspend fun match(q: String): List<Long>
    @Query("SELECT rowid FROM SpikeSegmentFts WHERE text LIKE '%' || :q || '%' ORDER BY rowid") suspend fun like(q: String): List<Long>
}
@Database(entities = [SpikeSegmentFts::class], version = 1, exportSchema = false)
@ConstructedBy(SpikeDatabaseConstructor::class)
abstract class SpikeDatabase : RoomDatabase() { abstract fun dao(): SpikeDao }
@Suppress("KotlinNoActualForExpect") expect object SpikeDatabaseConstructor : RoomDatabaseConstructor<SpikeDatabase>
// jvmTest runner
Room.inMemoryDatabaseBuilder<SpikeDatabase> { SpikeDatabaseConstructor.initialize() }.setDriver(BundledSQLiteDriver()).build()
// androidDeviceTest runner: same call (Android also has the context-free overload, Room.android.kt:59-63)
```
Verified at source [VERIFIED: room3 3.0.3 sources]:
- `Fts5.kt:60-174` params: `tokenizer = TOKENIZER_UNICODE61`, `tokenizerArgs`, `contentEntity`, `contentRowId`, `prefix`, `hasColumnSize = true`, `detail = FtsOptions.Detail.FULL`, `notIndexed`.
- `FtsOptions.kt:137` `public const val TOKENIZER_TRIGRAM: String = "trigram"`.
- The kdoc says the single `@PrimaryKey` "must be named `rowid`", and that `BundledSQLiteDriver` "supports FTS5" on Android.
- `setDriver(driver: SQLiteDriver)` is at `RoomDatabase.kt:280`.
- The `sqlite-bundled-jvm-2.7.1.jar` natives are `linux_x64`, `linux_arm64`, `osx_arm64` and `windows_x64` [VERIFIED: unzip -l].
- `@SkipQueryVerification` is the escape hatch if compile-time verification rejects `trigram`.
- The compile-options check uses `useReaderConnection { it.usePrepared("pragma compile_options") {…} }` [CITED: releases/room3].

### Pattern 5: Plaud probe protocol (describe, never copy: the packages declare no licence)
Facts come from `/private/tmp/claude-501/plaud-src/` (read only) and live discovery [VERIFIED].
1. **Discovery** (`/.well-known/oauth-authorization-server`):
   - `authorization_endpoint https://mcp.plaud.ai/authorize`, `token_endpoint https://mcp.plaud.ai/token`, `registration_endpoint https://mcp.plaud.ai/register`, `revocation_endpoint https://mcp.plaud.ai/revoke`.
   - `code_challenge_methods_supported ["S256"]`; `token_endpoint_auth_methods_supported ["client_secret_basic","client_secret_post","none"]`.
   - Protected resource: `"resource":"https://mcp.plaud.ai/mcp"`.
2. **DCR:** `POST /register` with JSON `{"client_name":APP_NAME,"redirect_uris":["http://127.0.0.1:<fixed port>/callback"],"grant_types":["authorization_code","refresh_token"],"response_types":["code"],"token_endpoint_auth_method":"none"}`. Field names match the server's request log (`server-6DDOX7K3.js:6267-6283`).
   - Use one **fixed port, registered exactly**, and not 8199. Plaud's CLI fixes `http://localhost:8199/auth/callback` and aborts if the port is busy (`cli index.js:22131,22259`), which implies an exact match.
3. **Authorize:** `response_type=code&client_id&redirect_uri&code_challenge&code_challenge_method=S256&state&scope=files-all file-sources file-notes file-audio&resource=https://mcp.plaud.ai/mcp`.
   - Server scope lists: `var DEFAULT_SCOPES = ["files-all", "file-sources", "file-notes"]; var DEFAULT_ALLOWED_SCOPES = [...DEFAULT_SCOPES, "file-audio"];` (`server-6DDOX7K3.js:3899-3900`).
   - Never request `*-write` scopes.
4. **Token:** form `grant_type=authorization_code&code&redirect_uri&client_id&code_verifier&resource`.
   - Refresh: `grant_type=refresh_token&refresh_token&client_id&resource` (`cli index.js:20845-20856`). Compare refresh tokens by hash only.
5. **MCP:** `POST /mcp` with `Authorization: Bearer`, `Content-Type: application/json`, `Accept: application/json, text/event-stream`, and no `Origin`.
   - Send `initialize` with `clientInfo.name = APP_NAME`, then `tools/list`, then `tools/call`.
   - Echo the returned `protocolVersion` in an `MCP-Protocol-Version` header [ASSUMED].
6. **Tools** (`chunk-236272KX.js:1433-1449, 1060-1118, 871-890`):
   - `list_recordings{cursor?, limit 1-100 (default 50), start_date?, end_date? (epoch ms), space?}` → `{schema_version:"1", recordings:[{file_id,…,duration_ms}], next_cursor, coverage}`.
   - `get_recording{file_id, include_downloads:true}` → `{metadata:{file_id,name,created_at_ms,start_at_ms,duration_ms,file_type,original_filename}, contents:[…]}`.
   - Audio objects have `content_type` in `["AUDIO","AUDIO_TRANSCODED"]` (`server-6DDOX7K3.js:3631`), with `download_available`, `download_url`, `download_expires_at` (`chunk-236272KX.js:239-263`).
   - Errors return `isError:true` with `structuredContent.error.code` (`PERMISSION_DENIED`, `UNSUPPORTED`, `RATE_LIMITED`…).
7. **Download:** fetch `download_url` with **no** Plaud credentials ("Links are bearer capabilities"), then sha256, then ffprobe.

### Pattern 6: Anthropic SDK spike (3.16.0, from `anthropic-java-core-3.16.0-sources.jar`)
```kotlin
val key = InstrumentationRegistry.getArguments().getString("anthropicKey")!!   // from `am instrument -e`
val client = AnthropicOkHttpClient.builder().apiKey(key).build()
val acc = MessageAccumulator.create(); var deltas = 0                           // STREAM
client.messages().createStreaming(params).use { s -> s.stream().forEach { e -> acc.accumulate(e); if (e.isContentBlockDelta()) deltas++ } }
val out = client.messages().create(base.outputConfig(SpikeOut::class.java).build()).content().first().text().get().text() // STRUCT
val sys = TextBlockParam.builder().text(fixed1500TokenText).cacheControl(CacheControlEphemeral.builder().build()).build() // CACHE
// second call: message.usage().cacheReadInputTokens(): Optional<Long> > 0
```
Verified surfaces [VERIFIED]:
- `createStreaming(...): StreamResponse<RawMessageStreamEvent>` (`@MustBeClosed`, MessageService L160-187).
- `MessageAccumulator.create/accumulate/message` (L101/274/237). `isContentBlockDelta()` (L82).
- `outputConfig(outputType: Class<T>, localValidation = YES)` returns `StructuredMessageCreateParams` (L915-921): "this GA version does NOT auto-inject any beta header". `create(StructuredMessageCreateParams<T>): StructuredMessage<T>` (L96-110). `StructuredTextBlock.text(): T`.
- `Usage.cacheReadInputTokens(): Optional<Long>` (L102). `Model.CLAUDE_HAIKU_5_5`, `CLAUDE_OPUS_5_5` (Model.kt:38,50).

Assumed: `.text().get()` (the Optional shape) [ASSUMED].

The SDK builds the schema with Jackson + victools and bundles `jackson-module-kotlin` 2.19.4 [VERIFIED: POM]. It ignores `@Serializable`. To meet D-23 literally, also `Json.decodeFromString<SpikeOut>()` the raw JSON on the same `@Serializable data class`.

**OkHttp** [VERIFIED: module metadata]: the SDK wants `okhttp:4.12.0`, while `ktor-client-okhttp-jvm:3.6.2` requires `com.squareup.okhttp3:okhttp` `5.5.1`. It is the same module, so 5.5.1 wins; its Android variant redirects to `okhttp-android`. Evidence: `./gradlew :androidApp:dependencies --configuration debugAndroidTestRuntimeClasspath | grep -E "okhttp|anthropic|jackson"`.

**Run (C11):**
```
./gradlew :androidApp:installDebug :androidApp:installDebugAndroidTest
adb shell am instrument -w -e class com.markxailabs.companion.spike.AnthropicSdkSpikeTest \
  -e anthropicKey "$(security find-generic-password -s markora-anthropic -w)" \
  com.markxailabs.companion.test/androidx.test.runner.AndroidJUnitRunner   # runner pkg ASSUMED; check `adb shell pm list instrumentation`
```

### Pattern 7: count_tokens and Deepgram request shapes
- `POST https://api.anthropic.com/v1/messages/count_tokens`, headers `x-api-key`, `content-type: application/json`, `anthropic-version: 2026-10-21`. Body `{"model":"claude-opus-5-5","system":…,"messages":[…]}` returns `{"input_tokens": N}`.
  - It is "free to use but subject to requests per minute rate limits", "The token count is an **estimate**", and it rejects `document` blocks with a `url`/`file` source (use `content`/`text` sources).
  - It does not use caching. Claude 4.7+ uses a newer tokenizer, so count per model [CITED: platform.claude.com/docs/en/build-with-claude/token-counting].
- Deepgram:
  - `language_hint` is repeated (`language_hint=hi&language_hint=en`), applies only with `language=multi` ("with any other `language` value it is ignored"), and is not supported on Nova-2.
  - An invalid code → HTTP 400 `INVALID_QUERY_PARAMETER`. The response has `languages_hinted` [CITED: developers.deepgram.com/docs/nova-3-language-prompting].
  - `diarize_model`: batch accepts `latest|v1|v2`. `diarize_info.arch` is "present only when a diarizer actually ran" [CITED: docs/diarization]. D-11's `punctuate=true` is redundant with `smart_format` (D-stt-eval V5) but harmless. Keep it as locked.

### Pattern 8: desktop import and Opus playback
```kotlin
@OptIn(ExperimentalComposeUiApi::class)
Modifier.dragAndDropTarget(shouldStartDragAndDrop = { true }, target = remember { object : DragAndDropTarget {
    override fun onDrop(event: DragAndDropEvent): Boolean {
        val files = (event.dragData() as? DragData.FilesList)?.readFiles()?.map { File(URI(it)) } ?: return false
        importAll(files); return true } } })
```
Player pieces:
- **Concentus:** `io.github.jaredmdobson.concentus.OpusDecoder(int Fs, int channels)` and `decode(byte[] in, int off, int len, short[] out, int outOff, int frameSize, boolean decodeFec)`; `frameSize ≤ 5760` [VERIFIED: sources jar `OpusDecoder.java:35,161,688-689,736`].
- **Sonic:** `new Sonic(int sampleRate, int numChannels)`, `setSpeed(float)`, `setPitch(float)`, `writeShortToStream(short[] samples, int numSamples)`, `readShortFromStream(short[] samples, int maxSamples)`, `flushStream()`, `samplesAvailable()`; `package sonic;` [VERIFIED: Sonic.java at pinned commit, L9, 158, 254-256, 438-441, 512, 537, 1007-1009].
- **Ogg/Opus facts used by the demuxer:** the page header begins `OggS`; granule positions are in 48 kHz samples; `OpusHead` carries pre-skip at bytes 10-11 LE [ASSUMED: RFC 3533/7845 from training, not fetched]. The synthetic-fixture test catches errors here.

### Anti-patterns to avoid
- `compose.material3` / `compose.desktop.currentOs` accessors (C2).
- The catch-all `ksp(...)` configuration in KMP: a build error since KSP 2.3.12.
- `android.enableLegacyVariantApi` or `androidLibrary {}` (deprecated since AGP 9.1.0-alpha09) [CITED: plugin page].
- The Room Gradle plugin in Phase 1: its `schemaDirectory` is mandatory [CITED: releases/room3]. Use `exportSchema = false`.
- Parsing Plaud `content[].text` (it is wrapped untrusted text). Forwarding Plaud auth to `download_url`.

## Don't Hand-Roll

| Problem | Don't Build | Use Instead | Why |
|---|---|---|---|
| Dependency licence audit | POM scraping | Licensee 1.14.1 | Default-deny, SPDX mapping, report files, hooks into `check` |
| Opus decoding | Your own SILK/CELT decoder | Concentus 1.0.2 | Bit-exact port of libopus 1.1.2 (upstream README) |
| Pitch-preserving speed | Your own WSOLA | Sonic.java | Single file, Apache-2.0 |
| FTS5 on Android | Stock framework SQLite | `BundledSQLiteDriver` | FTS5 guaranteed (Room kdoc) |
| WER | Your own edit distance | jiwer 4.0.0 | Alignment and aggregation edge cases |
| Devanagari↔Latin folding | Your own tables | indic-transliteration (+ the D-09 pre-maps) | Many matras/nuktas |
| Secret scanning | Regexes | gitleaks 8.30.1 + detect-secrets 1.5.0 | Locked D-31 |

## Common Pitfalls
C1–C12 are pitfalls too (detect C1 by `Task 'jvmTest' not found`, C2 by `dependencies | grep material3`). Additional:
1. **P1 Root scans never run.** `./gradlew check` only runs existing `check` tasks. Apply `plugins { base }` at the root, then `tasks.named("check") { dependsOn(licenceHeaderScan, appNameScan) }`. *Detect:* `./gradlew check --dry-run | grep -i scan`.
2. **P2 `git grep` exit codes.** 0 = match (FAIL), 1 = no match (PASS), >1 = error (FAIL), so the script translates them. Avoid `\b`; use `(^|[^[:alpha:]])agpl([^[:alpha:]]|$)` with `-i -E`. Exclude the script itself (`':!scripts/licence-header-scan.sh'`). No trigger words in root build files.
3. **P3 The first Licensee run** will reveal more URL-only or odd licence names. Budget one iteration of `allowDependency`/`allowUrl`, each with `because(...)`.
4. **P4 Daemon JVM not found.** Homebrew JDKs are not auto-detected; the bootstrap exports `JAVA_HOME` (Pattern 1).
5. **P5 Plaud redirect mismatch** (dynamic port). Plaud responses over 1 MiB return 413, so keep `limit ≤ 20`.
6. **P6 Trigram floor.** Queries under 3 codepoints return nothing (`है` is 2 codepoints). Recorded as a fact (D-24 f–g).
7. **P7 CI SDK component.** Add `sdkmanager --install "platforms;android-37.1" "build-tools;36.0.0"`.
8. **P8 `check` on `:androidApp` also runs lint and unit tests** [ASSUMED]: longer CI. Fix lint errors; never suppress them.

## Runtime State Inventory
Greenfield phase: omitted (no rename or migration).

## Environment Availability (probed 2026-12-02)

| Dependency | Required By | Available | Version | Fallback |
|---|---|---|---|---|
| JDK 21 | Gradle, jpackage | ✗ (`java -version` → "Unable to locate a Java Runtime"; kegs `openjdk`, `openjdk@17`, `openjdk@27` unlinked; `openjdk@21` 21.0.13.1 not installed) | — | `brew install openjdk@21` (no sudo); else `temurin@21` cask (operator password) |
| Android SDK | `:androidApp`, device tests | ✓ `/opt/homebrew/share/android-commandlinetools`: platforms android-36, android-37.1; build-tools 36.0.0, 36.1.0 | — | — |
| adb | device proofs | ✓ but not on PATH (`$ANDROID_HOME/platform-tools/adb` 1.0.41) | 1.0.41 | Full path |
| Gradle (system) | wrapper generation only | ✓ | 9.9.3 | Wrapper pins 9.6.0 |
| Python / uv | probe, harness | ✓ Python 3.15.0, uv 0.13.0 | — | `uv` provides 3.13 for D-14 |
| ffprobe/ffmpeg | G1, fixtures | ✓ `/opt/homebrew/bin` | — | — |
| gitleaks / detect-secrets / pre-commit | D-31 | ✓ | 8.30.1 / 1.5.0 / 4.6.2 (D-ingest F16) | — |
| gh | repo creation, CI | ✓ | — | — |
| Fold8 Ultra (USB) | SC-3/SC-4 device | operator | — | Emulator image android-36 arm64 for pre-flight only |

**Blocking without fallback:** none. **With fallback:** JDK (brew formula), adb (full path).

## Validation Architecture

### Test framework
| Property | Value |
|---|---|
| Framework | kotlin-test + kotlinx-coroutines-test `runTest`; Compose `runComposeUiTest` (`org.jetbrains.compose.ui:ui-test:1.13.0`); AndroidJUnitRunner 1.7.0; Python stdlib `unittest`/plain asserts for `tools/` |
| Config files | none yet (Wave 0 creates the build) |
| Quick run | `./gradlew :shared:jvmTest :desktopApp:jvmTest` (Mac, no device) |
| Full CI suite | `./gradlew check :androidApp:assembleDebug` + `python3 -I tools/stt-eval/test_eval.py` + gitleaks |
| Device suite | `./gradlew :shared:connectedAndroidDeviceTest` [task name ASSUMED; confirm via `tasks --all`] + `am instrument` (Pattern 6) |

### Requirement / SC → sampling map
| Gate | Behaviour | Type | Command | Where | Operator input |
|---|---|---|---|---|---|
| SC-1 / G1 | DCR → token with `file-audio` → list ≥1 → download → sha256 → ffprobe → duration ±max(2 s,1%) → refresh rotates | live probe | `python3 -I tools/plaud-probe/probe.py` (prints verdict lines) then `tools/evidence.sh` capture | Operator Terminal | Sign-in, app counts, firmware, highlight test, phone-session check |
| SC-1 unit | PKCE S256 vector, SSE/JSON parse, redaction removes tokens/titles | unit | `python3 -I tools/plaud-probe/test_probe.py` | CI | — |
| SC-2 / STT-03 | Pooled WER/CER/speaker/script metrics; decision rule; tokens/hour | offline re-run | `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden ~/MarkoraGolden` | Mac | Golden clips + corrected refs; keys for `transcribe`/`tokens` |
| SC-2 self-check | skel ASCII-only, permutation invariance, script-share on synthetic, `score` offline (urlopen stubbed) | unit | `python3 -I tools/stt-eval/test_eval.py` | CI | — |
| SC-3 build | Clean clone builds both | build | `git clone … $TMP/c && cd $TMP/c && scripts/bootstrap-macos.sh && ./gradlew :desktopApp:jvmTest :androidApp:assembleDebug` | Mac + CI | — |
| SC-3 consent | Notice shown when not accepted; button calls `onAccept`; absent when accepted | Compose UI | `./gradlew :shared:jvmTest --tests '*Consent*'` | CI | Approve wording |
| SC-3 device | First launch logs `CONSENT_SHOWN v1` | device | `adb uninstall com.markxailabs.companion; ./gradlew :androidApp:installDebug; adb shell am start -n com.markxailabs.companion/.MainActivity; adb logcat -d -s <tag> \| grep CONSENT_SHOWN` | Fold | USB, RSA prompt |
| SC-3 desktop | First launch prints `CONSENT_SHOWN v1` | manual run | `./gradlew :desktopApp:run` (stdout captured) | Mac | — |
| SC-3 APP_NAME | Rename propagates; literal scan | build | `APP_NAME=Foo ./gradlew :androidApp:processDebugMainManifest` + grep the merged manifest label; `./gradlew check` (scan) | CI + Mac | — |
| SC-4 SDK | STREAM/STRUCT/CACHE PASS + Opus smoke; OkHttp 5.5.1 resolved | instrumented | Pattern 6 command; `dependencies` grep | Fold | Key in Keychain, $5 limit |
| SC-4 FTS | rows a–e, i pass; f–h recorded | unit + device | `./gradlew :shared:jvmTest --tests '*Trigram*'`; device runner | CI + Fold | — |
| SC-4 player | decode-to-end ±0.1 s; seek ±60 ms in <300 ms; 1.5x 440±5 Hz; samples ±1% | unit | `./gradlew :desktopApp:jvmTest --tests '*Opus*'` | CI (synthetic fixture) | One real Plaud file + ear check |
| SC-4 import | SHA-256 equality; MIME recorded | manual | `shasum -a 256 <file>` vs on-screen/`IMPORT_OK` log | Fold + Mac | Plaud-exported MP3, share/drag |
| SC-5 Licensee | Default-deny passes on real graph | build | `./gradlew :androidApp:licensee :desktopApp:licensee` (part of `check`) | CI | — |
| SC-5 red proof | Canary fails `check`; AGPL header fails scan | one-off | `./gradlew :desktopApp:licensee -PlicenceCanary=true` → expect exit≠0 and `com.itextpdf:kernel` in output; temp SPDX-AGPL file → `sh scripts/licence-header-scan.sh` exit 1 | Mac (evidence G5) | — |
| LEGAL-01 doc | THIRD_PARTY.md lists Concentus, Sonic (+commit, SPDX), consulted-not-copied rows | review | `grep -c` for each component in `THIRD_PARTY.md` | CI-able | — |

### Sampling rate
- **Per task commit:** `./gradlew :shared:jvmTest :desktopApp:jvmTest` (+ `test_eval.py` / `test_probe.py` when `tools/` changes).
- **Per wave merge:** `./gradlew check :androidApp:assembleDebug` locally, then CI green on the PR.
- **Phase gate:** CI green on `main` + G1..G5 evidence files each with a `VERDICT:` line + device/Mac rows captured via `tools/evidence.sh`.

### Wave 0 gaps
- [ ] The Gradle scaffold itself (settings, catalog, daemon-jvm props, wrapper + checksum)
- [ ] `shared/src/commonTest/.../TrigramChecks.kt` + `jvmTest`/`androidDeviceTest` runners
- [ ] `shared/src/jvmTest/.../ConsentScreenTest.kt`
- [ ] `desktopApp/src/jvmTest/.../OpusPlayerTest.kt` + synthetic fixtures under `fixtures/` (generated by script; small)
- [ ] `tools/stt-eval/test_eval.py`, `tools/plaud-probe/test_probe.py`
- [ ] `scripts/licence-header-scan.sh`, `scripts/app-name-scan.sh`, root `base` + `check` wiring
- [ ] `.github/workflows/ci.yml` (after operator approves the repo)

## Security Domain (ASVS L1; `security_enforcement: true`, block on high)

| ASVS Category | Applies | Standard Control |
|---|---|---|
| V2 Authentication | yes (OAuth client) | PKCE S256, `state` checked, public client (`none`); loopback bound to 127.0.0.1 only |
| V3 Session Management | yes (tokens) | Tokens in memory only (D-04); refresh rotation compared by hash; no persistence |
| V4 Access Control | yes | Read-only scopes; never `*-write`; Plaud's own error contract says no fallback on `PERMISSION_DENIED` |
| V5 Input Validation | yes | APP_NAME regex at configuration time; probe treats Plaud JSON as untrusted data; MIME/extension checks on import |
| V6 Cryptography | yes | stdlib `hashlib`/`secrets` (Python), `MessageDigest` SHA-256 (JVM); no custom crypto |
| V8 Data Protection | yes | Audio/transcripts outside the repo (`~/Markora-private`, `~/MarkoraGolden`); `.gitignore` + no-audio hook; `mip_opt_out=true` |
| V14 Configuration | yes | Actions pinned by SHA, `permissions: contents: read`, no secrets in CI, gitleaks |

| Threat | STRIDE | Mitigation |
|---|---|---|
| Loopback auth-code interception | Spoofing | PKCE + random `state`; bind 127.0.0.1; single-use server |
| `download_url` / tokens in evidence | Info disclosure | Redaction filter (URLs, tokens, titles) asserted by `test_probe.py` |
| API key in argv/logs | Info disclosure | C11 route; logcat grep = 0; dedicated $5-capped revocable key |
| SUS packages / AGPL | Tampering / Legal | Hash pins, human-verify, Licensee default-deny, header scan, red proof |

## Assumptions Log

| # | Claim | Section | Risk if Wrong |
|---|---|---|---|
| A1 | `:androidApp` instrumented sources are `src/androidTest`, task `connectedDebugAndroidTest`, test package `<appId>.test` | C3, Pattern 6 | Low: discover with `tasks --all` / `pm list instrumentation` |
| A2 | `:shared` device-test task is `connectedAndroidDeviceTest` | Validation | Low: discover with `tasks --all` |
| A3 | `withDeviceTestBuilder{}.configure{}` chain is valid | Pattern 2 | Low: fall back to `withDeviceTest {}` |
| A4 | App-module instrumentation needs INTERNET in the app manifest | C12 | Low |
| A5 | A Gradle instrumentation-arg property could persist in Gradle state | C11 | None: the chosen route avoids Gradle |
| A6 | Homebrew `openjdk@21` path `/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home` | Pattern 1 | Low: bootstrap asserts it |
| A7 | Ogg/Opus header layout (granule at 48 kHz, pre-skip bytes 10-11) | Pattern 8 | Medium: caught by the synthetic-fixture test |
| A8 | Plaud MCP accepts `tools/call` in stateless mode after a separate `initialize` POST; protocol-version header echo | Pattern 5 | Medium: the probe logs the exact error; BLOCKED vs bug must be distinguished by retrying with `initialize` in the same flow |
| A9 | `check` on an AGP app module includes lint | P8 | Low (time only) |
| A10 | `runComposeUiTest` runs headless on ubuntu CI without Xvfb | Validation | Medium: if it fails, add `xvfb-run` to the CI step (recorded) |
| A11 | `StructuredContentBlock.text()` returns `Optional<StructuredTextBlock<T>>` | Pattern 6 | Low: compile error points to it |

## Open Questions (RESOLVED)

1. **RESOLVED** (01-03: harness sends `diarize_model=v2`; orchestrator ruling 1). **`diarize_model`: `v2` (comparability) or `latest` (docs-recommended)?** Both resolve to v2 today. Recommendation: `v2` in the harness, `latest` decided in Phase 3. The planner records this choice in the plan, since D-11 delegates it.
2. **RESOLVED** (01-11: Licensee covers the app classpaths only; SDK gap accepted until Phase 4, recorded in THIRD_PARTY.md and G5). **Should Licensee see the SDK deps in Phase 1?** They are `androidTestImplementation`, so no. Recommendation: accept the gap. Anthropic SDK, OkHttp, Jackson, victools and `standardwebhooks` (MIT, POM) are all permissive; Phase 4 moves them to `implementation` and Licensee covers them.
3. **RESOLVED** (01-08 Task 1: Claude-run provenance check decides Maven vs vendored upstream BSD-3 at a pinned commit; orchestrator ruling 3). **Concentus provenance (C6).** If the operator rejects the third-party Maven publish, vendor upstream `lostromb/concentus` Java at a pinned commit (BSD-3) into `desktopApp/src/jvmMain/java`.

## Sources

### Primary (HIGH: read at source today)
- 01-CONTEXT.md; `_discuss/D-*.md` (sections). Plaud `@plaud-ai/mcp` 0.3.15 / `@plaud-ai/cli` 0.3.16 extracted at `/private/tmp/claude-501/plaud-src/` (read only); mcp.plaud.ai `/.well-known/*` (curl).
- Maven Central / Google Maven metadata + Gradle module metadata; sources jars: room3 3.0.3 (common/runtime jvm+android), CMP foundation/ui-desktop 1.13.0, compose-gradle-plugin 1.13.0, anthropic-java-core 3.16.0, concentus 1.0.2; sqlite-bundled-jvm 2.7.1 listing.
- developer.android.com/kotlin/multiplatform/plugin; developer.android.com/jetpack/androidx/releases/room3; kotlinlang.org/docs/ksp-multiplatform.html; CMP v1.13.0 release notes (gh api).
- github.com/cashapp/licensee README@1.14.1, CHANGELOG, #591, #58; docs.gradle.org gradle_daemon.html + toolchains.html.
- platform.claude.com/docs/en/build-with-claude/token-counting; developers.deepgram.com/docs/diarization + /nova-3-language-prompting.
- github.com/waywardgeek/sonic (Sonic.java@1d70513, LICENSE); github.com/lostromb/concentus LICENSE.

### Secondary (MEDIUM)
- docs.github.com/en/billing/concepts/product-billing/github-actions; kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html (withJava, via search); kotlinlang.org/docs/multiplatform/compose-drag-drop.html.

### Tertiary (LOW)
- MCP protocol-version header behaviour; Ogg/Opus header layout (training, ASSUMED).

## Metadata
**Confidence breakdown:**
- Standard stack: HIGH. Every coordinate was resolved on its registry today.
- Architecture: HIGH for the DSL and APIs (source and docs). MEDIUM for task names and the device runtime (marked ASSUMED).
- Pitfalls: HIGH for C1–C8 (source evidence). MEDIUM for P8 and A10.

**Research date:** 2026-12-02. **Valid until:** about 2026-12-16 (day-zero CMP 1.13 and a fast-moving Plaud MCP server; re-check `/health` and the discovery docs before running G1).
