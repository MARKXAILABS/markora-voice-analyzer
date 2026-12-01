# Phase 1 — BUILD + PLATFORM SPIKES specialist resolution

Author: build/spikes specialist architect (Opus), 2026-12-01. Slice: D-15..D-22, D-24..D-28; overlap D-14, D-31.
Every fact below marked **[verified]** was read at source in this session with the command or URL given in "Canonical refs". UNVERIFIED items say so.

---

## 0. Corrections to the BRIEF's "verified facts" (load-bearing, re-measured this session)

1. **An Android SDK already exists on this Mac**, just not at `~/Library/Android/sdk` and not on PATH. `/opt/homebrew/bin/sdkmanager` is a symlink into the Homebrew cask root `/opt/homebrew/share/android-commandlinetools` (6.3 GB), which already holds:
   - `platforms/android-36` and **`platforms/android-37.1`** (the exact compileSdk that CMP 1.13.0 requires, see D-16)
   - `build-tools/36.0.0` (AGP 9.5's default) and `36.1.0`
   - `platform-tools` 37.0.1, including a working `adb` (`adb version` → 1.0.41 / 37.0.1)
   - `emulator` plus a `system-images/android-36/google_apis/arm64-v8a` image
   - accepted `licenses/android-sdk-license`
   Only the JDK is missing. `ANDROID_HOME` is unset.
2. **`MARKXAILABS` is a GitHub *User* account, not an org** (`gh api user` → type `User`; `gh api orgs/MARKXAILABS` → 404). The 17 self-hosted MarkX runners are registered **per repository** on `MARKXAILABS/markx-ai-voice-platform` (`gh api repos/.../actions/runners`). A user account cannot share repo-scoped runners with a new repo, so a new `holo` repo gets **no free self-hosted runner**. Its CI is GitHub-hosted, which is billed (see D-22).
3. Also on this Mac: `ffmpeg`, `ffprobe`, `lame`, `afconvert`, `swiftc` (Command Line Tools), `uv` 0.13.0, gitleaks 8.30.1, detect-secrets 1.5.0, pre-commit 4.6.2. The Homebrew `gradle` is 9.9.3; the wrapper will pin 9.6.0.

---

## D-15 — Gradle module layout

**Selected:** three Gradle modules and no others. The AGP 9 form, read at source:

```
settings.gradle.kts            rootProject.name = "holo"   (codename, never APP_NAME)
gradle.properties              APP_NAME=Holo  (+ standard kotlin/android flags)
gradle/libs.versions.toml
shared/        org.jetbrains.kotlin.multiplatform
               com.android.kotlin.multiplatform.library   (Android-KMP library plugin)
               org.jetbrains.compose + org.jetbrains.kotlin.plugin.compose
               com.google.devtools.ksp
   kotlin {
     android { namespace = "<ID>.shared"; compileSdk { version = release(37) { minorApiLevel = 1 } }
               minSdk = 26; withHostTest {}; withDeviceTest { instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" } }
     jvm()
   }
   src/commonMain   App(), ConsentScreen, generated AppConfig (APP_NAME), FTS spike entity + SpikeDatabase
   src/commonTest   TrigramChecks (shared test body)
   src/jvmTest, src/androidDeviceTest   thin runners that open an in-memory DB per platform
androidApp/    com.android.application + org.jetbrains.compose + org.jetbrains.kotlin.plugin.compose
               (NO org.jetbrains.kotlin.android: AGP 9 has built-in Kotlin)
   MainActivity (setContent { App(...) }), manifest: label placeholder + ACTION_SEND audio/* filter
desktopApp/    org.jetbrains.kotlin.jvm + org.jetbrains.compose + org.jetbrains.kotlin.plugin.compose
   main.kt (Window(title = APP_NAME)), drop target, OpusPlayer (Concentus + Sonic + javax.sound)
   compose.desktop.application { nativeDistributions { packageName = APP_NAME; macOS { bundleID = "<ID>" } } }
```

- The JVM target is plain `jvm()`, so the source sets are `jvmMain`/`jvmTest` and the KSP configuration is `kspJvm`. This matches the `:shared:jvmTest` command already in CLAUDE.md.
- Room KSP: `dependencies { add("kspAndroid", libs.room3.compiler); add("kspJvm", libs.room3.compiler) }`.
- The Android target block is `kotlin { android { } }`. `androidLibrary {}` is deprecated since AGP 9.1.0-alpha09.
- **No `jvmCommon` source set in Phase 1.** Nothing in Phase 1 needs a JVM-only library on both targets: the Anthropic spike is Android-only, the Opus player and drag-and-drop are desktop-only, and Room is KMP-native. Add `jvmCommon` in the phase where `anthropic-java` first runs on both platforms (Phase 4), not before.
- No DI framework. No `core/*` Gradle submodules: ARCHITECTURE.md's `core/model`, `core/db` and the rest become **packages** inside `:shared` when they get built.
- No `tools/plaud-probe` Kotlin module from this slice. The ingest probes belong to the D-01..D-05 owner, and a CLI or script is fine there.

**Rationale:**
- **[verified]** kotlinlang "Updating multiplatform projects with Android apps to use AGP 9": *"When used along with Android Gradle plugin 9.0 or newer, the Kotlin Multiplatform Gradle plugin stops being compatible with the com.android.application and the com.android.library plugins."* The Android entry point must therefore move to a separate module, and the shared module must use `com.android.kotlin.multiplatform.library`.
- The `android.enableLegacyVariantApi=true` escape hatch is removed in AGP 10, so it is rejected.
- The Android-KMP plugin is single-variant (no build types or flavours). That is fine for `:shared`. Build types stay in `:androidApp`.
- **[verified]** Tests are off by default and opt in via `withHostTest {}` / `withDeviceTest {}`. The source sets are `androidHostTest` and `androidDeviceTest` (developer.android.com/kotlin/multiplatform/plugin).
- A separate `:desktopApp` costs one ~25-line build file. It keeps packaging config (bundle ID, a future `NSBluetoothAlwaysUsageDescription`) out of the library, and mirrors the `:androidApp` split that AGP 9 forces.

**Claude's discretion:**
- Exact `compilerOptions.jvmTarget`. Use 17 for Android and 21 for the desktop toolchain.
- Whether `withHostTest {}` is needed at all. Default: omit it, because `jvmTest` covers host-side logic.
- Make sure KGP 2.4.21 is the only Kotlin Gradle plugin on the classpath, by declaring `kotlinMultiplatform`, `kotlinJvm` and `composeCompiler` `apply false` in the root `build.gradle.kts`. Prove it with `./gradlew buildEnvironment | grep -i kotlin-gradle-plugin`. AGP's built-in Kotlin uses the classpath KGP.

---

## D-16 — Version pinning and day-zero fallback policy

**Selected:** exact pins in `gradle/libs.versions.toml`. A fallback is allowed only on a reproduced failure that has evidence.

| Key | Pin | Status / proof |
|---|---|---|
| kotlin (KMP, JVM, compose-compiler plugin) | 2.4.21 | Stable per kotlinlang compatibility guide [verified] |
| agp (application + kotlin.multiplatform.library) | 9.5.3 | Min/default Gradle 9.6.0, build-tools 36.0.0, JDK 17, max API 37 [verified] |
| gradle wrapper | 9.6.0 + `distributionSha256Sum=bbaeb2fef8710818cf0e261201dab964c572f92b942812df0c3620d62a529a01` | sha from services.gradle.org [verified] |
| compose-multiplatform | 1.13.0 (GA 2026-12-01T15:12Z) | Requires **compileSdk 37.1** and **minSdk ≥ 24**. Built against Kotlin 2.4.20 [verified, release notes] |
| ksp | 2.3.14 | KSP2 is decoupled from the Kotlin version. Minimum KGP 2.2.10, Gradle 8.13, AGP 8.12 (9.0.0-alpha14+ with built-in Kotlin) [verified, google/ksp README]. **Skip 2.3.13** (release notes: "Defect in release", concurrent-execution regression) |
| room3 | **3.0.3** | Requires KSP; "Kotlin code generation only". **Never 3.1.0-alpha04**, which is what Google Maven's `<latest>` and the Android Room-KMP doc snippet show [verified] |
| sqlite-bundled | 2.7.1 | `BundledSQLiteDriver` compiled with `-DSQLITE_ENABLE_FTS5` [verified, androidx sqlite-bundled/build.gradle:49, main branch] |
| activity-compose | 1.13.0 | Latest on Google Maven [verified] |
| anthropic-java | 3.16.0 | D-23 owner's spike |
| concentus | `io.github.jaredmdobson:concentus:1.0.2` | Only Java build on Maven Central (2024-05-21). BSD-3 (Opus) licence [verified, POM + lostromb/concentus LICENSE] |

Not pinned in Phase 1, because no gate needs them: Ktor, Kable, Media3, ComposeMediaPlayer, kotlinx.serialization (unless the D-23 spike needs it), Koin, Navigation.

**Fallback rules (each needs an evidence entry: the command, the verbatim error, and the chosen fallback):**
1. **CMP 1.13.0 → 1.12.2** only on a reproduced build or runtime failure whose stack trace points into `org.jetbrains.compose*`/`androidx.compose*`, or a JetBrains/compose-multiplatform issue filed against 1.13.0 that matches it. Falling back also means dropping compileSdk to 37 (1.12.2 does not require 37.1). A failure is a problem with our code until proven otherwise.
2. **KSP 2.3.14 fails on Kotlin 2.4.21** → try 2.3.12 (skip the defective 2.3.13). If that also fails, Kotlin 2.4.21 → 2.4.20 (the CMP 1.13 baseline) is allowed under Claude's discretion. Anything below 2.4.x goes to the operator.
3. Never fall back to alpha, beta or RC artifacts. Never use `android.enableLegacyVariantApi`.

**Proof that the pairing holds:**
- `./gradlew :shared:kspKotlinJvm :shared:kspAndroidMain` succeeds. Exact task names are Claude's discretion; list them with `./gradlew :shared:tasks --all | grep -i ksp`.
- `SpikeDatabase_Impl` appears under `shared/build/generated/ksp/`.
- `./gradlew :shared:jvmTest` passes.

**Rationale:**
- Day-zero CMP risk is real. The 1.13.0 compileSdk-37.1 requirement is the most likely friction point, and it is **already satisfied on this Mac** (`platforms/android-37.1` is installed).
- The KSP "pairing" worry comes from KSP1 versioning. KSP2 states its version is decoupled from Kotlin.

**Claude's discretion:** catalog alias names. Whether to add Gradle dependency verification: default **no** in Phase 1; the wrapper checksum is enough.

---

## D-17 — `APP_NAME` mechanism

**Selected:** one line in the checked-in `gradle.properties`: `APP_NAME=Holo`. It reaches each consumer through a native mechanism. No `.env`, no third-party BuildKonfig plugin.

- **Read once** in each consuming build script: `val appName = providers.gradleProperty("APP_NAME").get()`. Validate it at configuration time:
  `require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}"))) { "APP_NAME has characters unsafe for manifest/Kotlin/jpackage" }`
  This is a trust-boundary check: the value is spliced into Kotlin source, an XML manifest and a jpackage name.
- **Android label:** `defaultConfig { manifestPlaceholders["appName"] = appName }` and `<application android:label="${appName}">` in `androidApp/src/main/AndroidManifest.xml`. This labels both the launcher icon and the share-sheet entry. Use manifest placeholders, not `resValue`: no build feature to enable, no generated res.
- **Desktop:** `nativeDistributions { packageName = appName }`, which produces `Holo.app` and sets the menu-bar name in the packaged app.
- **Code:** a ~10-line `genAppConfig` task in `shared/build.gradle.kts`. It writes `build/generated/appConfig/<pkg>/AppConfig.kt` containing `const val APP_NAME = "Holo"`, declares `inputs.property("appName", appName)` and is wired with `kotlin.sourceSets.commonMain { kotlin.srcDir(genAppConfig) }`. Consumers: the window title, the consent text, any UI string.
- **Free override, no extra code:** `-PAPP_NAME=Foo` or `ORG_GRADLE_PROJECT_APP_NAME=Foo` (built-in Gradle behaviour).

**Rationale:** a rename is exactly one edited line. `gradle.properties` is already the Gradle-native config file. The other options lose: env vars and `.env` are not checked in, so a clean checkout would build unnamed, and a plugin is a dependency for about 10 lines.

**Claude's discretion:** if Gradle flags an implicit dependency between the KSP tasks and `genAppConfig`, add `tasks.matching { it.name.startsWith("ksp") }.configureEach { dependsOn(genAppConfig) }`.

**Hard rule (see T-03):** `APP_NAME` never feeds an identifier, path, Keychain service, Preferences node, database name or Drive folder ID. Those all use the frozen codename ID (D-18).

---

## D-18 — Application ID, bundle ID, Kotlin namespace

**Selected:** freeze one internal identifier now and never derive it from `APP_NAME`. Working value: **`com.markxailabs.holo`** (domain owner pending; operator question Q1).

| Use | Value |
|---|---|
| Android `applicationId` + `:androidApp` namespace | `com.markxailabs.holo` |
| `:shared` namespace | `com.markxailabs.holo.shared` |
| macOS `bundleID` | `com.markxailabs.holo` |
| Kotlin package root | `com.markxailabs.holo` |
| Desktop data dir | `~/Library/Application Support/com.markxailabs.holo/` |
| Android data dir | `context.filesDir` (bound to the applicationId) |
| Keychain service prefix (Phase 2+) | `com.markxailabs.holo.` |
| Gradle `rootProject.name` | `holo` |

**Rationale:**
- Changing `applicationId` later makes a new app, and the installed data is lost. Changing the macOS bundle ID resets TCC permissions and Keychain access groups.
- The product name has already changed three times (MarkX Recall → Smriti → Holo, SUMMARY.md overrides). So the ID is a **frozen codename**, not the product name. If the product is renamed, the ID stays `...holo` forever, which is invisible to users. Data dir and Keychain keyed to the ID mean a rename keeps all data.
- "Plaud" never appears in any ID (PITFALLS.md:78).
- Why `com.markxailabs`: the account has repos `markxailabs-website` and `hellomarkx-website` (`gh repo list`), which suggests the domain `markxailabs.com`. **UNVERIFIED that MarkX owns it.** Reverse-DNS should be a domain MarkX controls, and it matters for a later Play listing.

**Claude's discretion:** none. If the operator names a different domain before the first `adb install`, swap it. After the first install on the Fold, the ID is frozen.

---

## D-19 — Recording-consent notice

**Selected:**
- **Where:** one shared Compose composable `ConsentScreen` in `commonMain`, rendered by `App()` on both platforms.
- **When:** at first launch, as a full-window screen with one button, "I understand". The app cannot be used until it is acknowledged. It is shown once per install per notice version. No checkbox, no jurisdiction logic, no legal text beyond the draft below.
- **Persistence:** a marker file `consent-v1` in the app data dir (desktop: `~/Library/Application Support/<ID>/consent-v1`; Android: `File(filesDir, "consent-v1")`). `App(consentAccepted: Boolean, onAccept: () -> Unit)` takes a boolean and a lambda, and each entry point does the two-line `File.exists()`/`createNewFile()`. That means no expect/actual, no Preferences, no DataStore, no database. Changing the wording means bumping to `consent-v2`, which shows it again.
- **Machine evidence:** when shown, the app logs `CONSENT_SHOWN v1` (desktop stdout; Android `Log.i("holo", ...)`), so evidence does not rest on a screenshot alone.
- **Re-show:** the notice is also reachable from Settings in Phase 2 (not Phase 1).
- **Wording owner:** Claude drafts, and the **operator approves the exact text before the scaffold PR merges** (Q2). Draft (≤ 60 words, accurate about where data goes):
  > **Recording consent.** {APP_NAME} transcribes and summarises recordings that may include other people. Recording laws differ by place, and some require everyone's consent. You are responsible for getting consent where you record. Audio and transcripts stay on your devices and your own Google Drive. They are sent only to the speech-to-text and AI providers you choose, using your own keys.
- **Tests:**
  - `desktopApp` jvmTest with `runComposeUiTest`: with `consentAccepted=false` the notice text is displayed; clicking the button calls `onAccept`; with `true` the notice is absent. Runs headless locally and in CI.
  - First-launch proof on real targets is in D-21 and D-28.

**Rationale:**
- LEGAL-01 and SC-3 require the notice to be shown at first launch on each platform.
- PITFALLS Pitfall 4 says v1 needs a "one-time notice" and that MarkX processes nothing. A single acknowledged screen is the smallest thing that is both visible and verifiable.
- The draft discloses the BYOK providers. That is the honest version of "privacy: nothing to MarkX servers" (PROJECT.md constraint): audio does go to Deepgram, and transcripts go to Anthropic.

**Claude's discretion:** layout and styling within Material 3, scrollable on the Fold cover screen. The `consent_noted` per-recording field is Phase 2 schema, not this slice.

---

## D-20 — Toolchain install and reproducibility

**Selected:**

1. **JDK:** `brew install openjdk@21` (a keg-only formula, **no sudo**, so Claude can run it unattended).
   - `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`
   - Fallback: `brew install --cask temurin@21`. It is a `.pkg` artifact, so it **needs the operator to type the sudo password** (operator rule: Claude never types passwords). Fall back only if `$JAVA_HOME/bin/jpackage` or `$JAVA_HOME/jmods` is missing, because Compose packaging needs both. UNVERIFIED for the brew formula; checked by the bootstrap script.
2. **Android SDK:** reuse `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`, which already holds everything (§0). The bootstrap runs `sdkmanager --install "platforms;android-37.1" "build-tools;36.0.0" "platform-tools"`, a no-op when they are present, and writes the gitignored `local.properties` with `sdk.dir=`.
3. **adb:** `$ANDROID_HOME/platform-tools/adb` (37.0.1). It is put on PATH per command or by the bootstrap's printed `export` lines. The operator's `~/.zshrc` is not edited without consent.
4. **Gradle wrapper:** `gradle wrapper --gradle-version 9.6.0 --distribution-type bin`, then add `distributionSha256Sum` (D-16). After that, always `./gradlew`.
5. **`scripts/bootstrap-macos.sh`** (idempotent, ~30 lines): steps 1–4, plus `java -version`, `./gradlew --version`, and `ls $JAVA_HOME/jmods | head -1`. It prints the two `export` lines.
6. **Reproducibility proof for SC-3 ("clean checkout builds both"):** `git clone <repo> $TMP/holo-clean && cd $TMP/holo-clean && scripts/bootstrap-macos.sh && ./gradlew :androidApp:assembleDebug :desktopApp:createDistributable`, captured into evidence (D-28). CI (D-22) is the second, independent clean-checkout proof on Linux.

**Rationale:**
- The only missing piece is the JDK. A no-sudo install keeps the toolchain in the "runs without operator input" wave (D-32).
- Reusing the existing SDK avoids a second 6 GB copy, and 37.1 is already there.

**Claude's discretion:** script wording. Whether to also set `org.gradle.jvmargs` (default `-Xmx4g`).

---

## D-21 — Real-device proof on the Galaxy Z Fold8 Ultra

**Selected:**
- **SDK levels:** `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37.1`.
  - CMP 1.13 needs minSdk ≥ 24 and compileSdk 37.1 [verified].
  - AGP 9.5 maximum is API 37 [verified].
  - 26 rather than 24 gives native `java.time`, so no core-library desugaring. The Anthropic Java SDK on Android is likely to touch `java.time` (UNVERIFIED; D-23 owner).
- **Connection:** **USB adb** first. The operator enables Developer options and USB debugging, plugs in the cable and accepts the RSA prompt on the phone. Wireless `adb pair` is optional: the operator reads the pairing code off the phone.
- **Signing:** debug builds signed with this Mac's `~/.android/debug.keystore`. **CI-built APKs are never installed on the phone**, because a different signature blocks `install -r` and forces an uninstall that wipes data.
- **Evidence commands, each captured by `tools/evidence.sh` (D-28):**
  ```
  adb devices -l
  adb shell getprop ro.product.model; adb shell getprop ro.build.version.release; adb shell getprop ro.build.version.sdk
  adb uninstall com.markxailabs.holo || true      # guarantees a real first launch
  ./gradlew :androidApp:installDebug
  adb logcat -c; adb shell am start -n com.markxailabs.holo/.MainActivity
  adb logcat -d -s holo | grep CONSENT_SHOWN
  adb exec-out screencap -p > .planning/phases/01-proof-gates-and-scaffold/evidence/img/android-consent.png
  ```
- The inner (main) screen is required. A cover-screen check is not required in Phase 1; fold-specific layout belongs to Phase 8.

**Rationale:** SC-3 needs a real device and a first-launch consent proof. A log marker plus a screenshot plus the model/SDK getprops is reproducible and cannot be fabricated.

**Claude's discretion:** screenshot naming. Running the shared `androidDeviceTest` (FTS, D-24) in the same session.

---

## D-22 — CI

**Selected:**
- **Repo:** create a **private** repo `MARKXAILABS/holo` (needs operator approval, Q3), push `main` and work through PRs from then on.
- **Runner:** CI runs on **GitHub-hosted `ubuntu-latest`**, in one job named `ci`, with no macOS runner.
- **Steps in the `ci` job:**
  1. `actions/checkout`
  2. `actions/setup-java` (temurin 21)
  3. `gradle/actions/setup-gradle` (cache)
  4. `sdkmanager "platforms;android-37.1" "build-tools;36.0.0"`. The ubuntu image's preinstalled SDK may lack 37.1 (UNVERIFIED).
  5. Install the pinned gitleaks 8.30.1 binary, then `pre-commit run --all-files` (D-31)
  6. `./gradlew check :androidApp:assembleDebug :desktopApp:jvmTest` plus the AGPL licence gate task from the D-30 owner
- **Workflow settings:**
  - `concurrency: { group: ci-${{ github.ref }}, cancel-in-progress: true }`
  - **Cheap lane as the server-side default:** a `paths-ignore`-style split, so PRs touching only `.planning/**` or `*.md` run just the secrets scan.
- **Not in CI (manual evidence instead):** real-device steps, audible macOS playback, Finder drag-and-drop, `createDistributable`.

**Rationale:**
- The ROADMAP working rule says "merged and green in CI" (ROADMAP.md:14). SC-5 says an automated check fails the build. Both need CI to exist in Phase 1.
- The §0 correction means a user account cannot share repo-scoped runners: there is no free self-hosted runner for `holo`. The global rule then applies: "Where CI is genuinely billed, the repo's own gate applies and the cheap lane must be the server-side default."
- Ubuntu bills 1x. macOS runners cost more per minute (their exact multiplier is not verified this session), and nothing in Phase 1 needs macOS in CI:
  - FTS trigram on bundled SQLite runs in `jvmTest` on Linux.
  - Compose UI tests run headless.
  - The Opus decode/seek/pitch checks are pure JVM.
- Using the MacBook as a self-hosted runner is rejected: it sleeps, it is the operator's personal machine running workflow code next to Keychain secrets, and CI would vanish whenever the lid closes.

**Claude's discretion:**
- Pinning actions by tag or by SHA. Default: major tag (private, single-author repo).
- Exact path-filter mechanics.
- **The first run's billed minutes are measured and written into the evidence.** No estimate is quoted here; doing so would be fabrication.

---

## D-24 — FTS5 trigram spike

**Selected:** **one Room 3 `@Fts5` entity, one shared test body, run on both targets.**

- **Entity (commonMain, package `<ID>.spike`):**
  ```kotlin
  @Entity @Fts5(tokenizer = FtsOptions.TOKENIZER_TRIGRAM)
  data class SpikeSegmentFts(@PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long, val text: String)
  @Database(entities = [SpikeSegmentFts::class], version = 1, exportSchema = false)
  @ConstructedBy(SpikeDatabaseConstructor::class)
  abstract class SpikeDatabase : RoomDatabase() { abstract fun dao(): SpikeDao }
  ```
  - The annotation shape is **[verified]** from `androidx/room3/Fts5.kt`: `tokenizer`, `tokenizerArgs`, `contentEntity`, `contentRowId`, `prefix`, `hasColumnSize`, `detail`, `notIndexed`. The FTS5 javadoc says only `BundledSQLiteDriver` guarantees FTS5 on Android.
  - **In-memory DB only.** `exportSchema = false`, and no Room Gradle plugin in Phase 1 (its `schemaDirectory` is mandatory, and nothing persists). Phase 2 designs the real database and deletes or replaces `spike/`.
- **Driver:** `.setDriver(BundledSQLiteDriver())` on both targets. JVM: `Room.inMemoryDatabaseBuilder<SpikeDatabase>()`. Android: `Room.inMemoryDatabaseBuilder<SpikeDatabase>(context)`.
- **Corpus:** synthetic fixed strings in the test source, never operator data:
  1. English: `"Please send the phone number by Monday"`
  2. Hindi (Devanagari): `"कल सुबह मीटिंग में बजट पर चर्चा होगी"`
  3. Hinglish codemix as Deepgram/Sarvam-style output: `"मेरा phone number है नौ आठ सात"`
  4. Romanised Hindi: `"mera phone number hai"`
- **Assertions (the GO criteria):**

  | # | Query | Expect |
  |---|---|---|
  | a | `MATCH 'phone'` | rows 1, 3, 4 |
  | b | `MATCH 'PHONE'` | same (trigram is case-insensitive by default) |
  | c | `MATCH 'मीटिंग'` | row 2 |
  | d | `MATCH 'बजट'` (mid-sentence Devanagari) | row 2 |
  | e | `MATCH 'number'` | rows 1, 3, 4: Latin inside a Devanagari row |
  | f | substring `MATCH 'हो'` | **records** the actual result. A < 3-codepoint query returns nothing under trigram (SQLite doc); expected empty |
  | g | `LIKE '%है%'` on the FTS table | **records** row count and whether the index was used (`EXPLAIN QUERY PLAN`). This is the < 3-char fallback path |
  | h | romanised `MATCH 'mera'` against Devanagari row 3 | expected **no** hit. Recorded as a known FTS limit that semantic search (Phase 6) bridges, not as a failure |
  | i | `select sqlite_version()` and `pragma compile_options` contains `ENABLE_FTS5` | printed into evidence |

  GO = rows a–e and i pass on **both** targets; f–h are recorded facts. NO-GO = any of a–e fail on either target → the operator decides between `unicode61` + Devanagari normalisation and an ICU tokenizer via `addExtension`.
- **Key finding to record:** trigram counts **Unicode codepoints, not graphemes**. `है` is two codepoints (ह + ै), so it cannot match via `MATCH`. Many short Hindi function words (है, का, की, ने) fall under the 3-codepoint floor. Phase 6's query layer must route < 3-codepoint terms to `LIKE`. The spike measures this; it does not assume it.
- **Test type:**
  - Test body: `abstract class TrigramChecks` in `commonTest`.
  - Runners: `class TrigramJvmTest` in `jvmTest`, run with `./gradlew :shared:jvmTest` (Mac + CI Linux), and `class TrigramDeviceTest` in `androidDeviceTest`, run with `./gradlew :shared:connectedAndroidDeviceTest` (task name to confirm with `tasks --all`) on the Fold.
  - The emulator image `android-36 arm64` is already installed. It is an acceptable second Android run only if the phone is not yet connected; the GO verdict needs the real device or the emulator, stated in the evidence.

**Rationale:** SC-4 requires both targets. Bundled SQLite is the same C amalgamation with the same flags on Android NDK and JVM, so differences would come from the driver or packaging. That is exactly what running on both targets catches.

**Claude's discretion:** DAO shape (`@RawQuery` vs `@Query`). Whether `androidDeviceTest` shares `commonTest` via `withDeviceTest` + source-set tree `"test"`. Default: yes; if the tree wiring fights back, duplicate the 4-row fixture in the device runner (about 20 lines).

---

## D-25 — macOS Opus playback spike

**Selected:** **ComposeMediaPlayer 0.11.4 is NO-GO from source evidence, and it is not added as a dependency.** Build the fallback: **Concentus (decode) + our own Ogg page demuxer + Sonic.java (pitch-preserving time-stretch) + `javax.sound.sampled.SourceDataLine`**, all in `desktopApp/jvmMain`.

**Why ComposeMediaPlayer is NO-GO (two independent blockers, read at source):**
1. Its JVM `setRate` is an empty function at **v0.11.4**: `audioplayer/src/jvmMain/.../AudioPlayer.kt:137-138` → `actual fun setRate(rate: Float) {\n }`. README_AUDIO.MD:77: *"`setRate(rate)` is supported on Android/iOS/Web; on JVM it is currently a no-op."* So 1.5x is impossible.
2. Its JVM backend is Rodio (README_AUDIO.MD:91), shipped as `dev.nucleusframework:nucleus.rodio`. Its bundled `darwin-aarch64/libnucleus_rodio.dylib` (1.0.2) contains Symphonia codecs `aac`, `mp3`, `flac`, `vorbis` and `pcm`, with **no Opus codec**. "opus" appears only as an MP4-atom parser string. Its "OGG: Yes" table row means Ogg **Vorbis**. Plaud audio is Ogg **Opus** (16 kHz, 20 ms frames, 32 kbit/s per ARCHITECTURE.md:59). 0.11.4 itself pins rodio 1.0.1 (v0.11.2 notes); the scan was of 1.0.2, so the codec set is UNVERIFIED for 1.0.1, but blocker 1 stands alone.

**Native macOS was considered and rejected for Phase 1:**
- On this Mac (macOS 27.2.1), AudioToolbox reads Ogg/Opus: `afinfo t.ogg` → `File type ID: Oggf`, `opus`, duration 5.0065 s, and `afconvert` decodes it to 5.000 s of WAV.
- But `afplay` of the same 5 s Ogg/Opus **stopped after 1.89 s** wall time (WAV: 5.73 s). Native Ogg playback is unreliable, and bridging AVFoundation needs JNA/objc or a Swift helper process. Recorded as a Phase 8 option only.

**Fallback design:**
- **Ogg demux:** our code, about 80 lines. Read page headers (`OggS`, granule position, segment table), reassemble packets, and parse `OpusHead` pre-skip.
- **Seek:** one pass over page headers builds a granule → byte-offset index. That is header reads only, cheap even for 30 h files. Seek to the page before the target minus 80 ms pre-roll, decode and discard up to the target.
- **Decode:** `concentus.OpusDecoder(48000, channels)` → PCM.
- **Speed:** `sonic.Sonic` (Apache-2.0, single file `Sonic.java`, 38 KB, vendored into `desktopApp/src/jvmMain/java/sonic/` with header intact, listed in THIRD_PARTY.md). Uses `setSpeed(1.5f)` with pitch 1.0, then `writeShortToStream`/`readShortFromStream`.
- **Output:** `SourceDataLine` at 48 kHz, 16-bit, mono or stereo.

**Test audio:**
- Pre-flight (Claude, unattended): `say` (English plus the Hindi voice) → `ffmpeg -c:a libopus -ar 16000 -ac 1 -b:a 32k -frame_duration 20 x.ogg` mimics the Plaud format; a 440 Hz sine Opus file is the pitch probe.
- GO run: one **real Plaud Opus file** if gate 1 or the official API yields Opus. If Plaud cloud only yields MP3, the evidence says so, and the Plaud-format synthetic file stands as proof for the (deferred) BLE Opus path.

**GO criteria (automated in `desktopApp` jvmTest, so CI runs them headless with no audio device; only the `SourceDataLine` sink is excluded):**
1. The whole file decodes without error. Decoded duration equals the `ffprobe`-reported duration within ±0.1 s (ffprobe value captured on the Mac into evidence).
2. Seek: across 10 random targets in a ≥ 30-min synthetic file, the first output sample is within ±60 ms of the target, and the seek returns in < 300 ms on the M5.
3. 1.5x keeps pitch: a 440 Hz sine through Sonic at speed 1.5 → FFT peak of the output = 440 ± 5 Hz. Output sample count = input / 1.5 ± 1 %.
4. Manual, on the Mac speaker: one speech file plays at 1x and 1.5x and is intelligible and not chipmunked (operator ear, 1 minute). Plus a wall-clock check: a 60 s span at 1.5x plays in 40 ± 0.5 s.

NO-GO on 1–3 → try the macOS-native route (Swift helper with AVAudioPlayer `enableRate`) as a Phase 2 decision, or ask the operator.

**Rationale:** SC-4 allows "(or the Concentus fallback is chosen)". The source evidence settles the ComposeMediaPlayer question without spending a spike run on it. The fallback is pure JVM, works identically in CI, and every piece is MIT, BSD or Apache.

**Claude's discretion:** buffer sizes and threading (one decode thread feeding the line). Whether stereo is ever needed: Plaud is mono, but imports may be stereo.

**Phase-2 note (not decided here):** the Concentus path plays Opus only, and Phase 2 must play mp3/m4a/wav on the Mac too. WAV is native to `javax.sound`. For MP3 and M4A, an observed option on this Mac is `afconvert -f caff -d opus@48000 -c 1 -b 32000 in.mp3 out.caf` (exit 0). Writing `-f Oggf` failed with `'fmt?'`. A derived Opus playback copy would keep one decoder. Phase 2 decides.

---

## D-26 — MP3 import spike

**Selected:**
- **Android:** an intent filter on `MainActivity`, which is `launchMode="singleTop"` and also handles `onNewIntent`:
  ```xml
  <intent-filter>
    <action android:name="android.intent.action.SEND"/>
    <category android:name="android.intent.category.DEFAULT"/>
    <data android:mimeType="audio/*"/>
  </intent-filter>
  ```
  Steps: `IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)` (from `androidx.core`, already transitive via activity-compose) → `contentResolver.openInputStream(uri)` → stream-copy into `filesDir/import/<name>` while computing SHA-256 → show name, bytes and SHA-256 on screen, and log `IMPORT_OK mime=<intent.type> bytes=<n> sha256=<hex>`.
- **Desktop:** `Modifier.dragAndDropTarget(shouldStartDragAndDrop = { true }, target = remember { object : DragAndDropTarget { override fun onDrop(event: DragAndDropEvent): Boolean { ... } } })`, with `@OptIn(ExperimentalComposeUiApi::class)`. The modifier is **experimental and requires opt-in** [verified, kotlinlang compose-drag-drop doc]. Read `event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>`, keep audio extensions, then do the same copy + SHA-256 + `IMPORT_OK` log into `<dataDir>/import/`.
- **Test files:**
  - Pre-flight: a synthetic MP3 Claude makes with `say … -o x.aiff && lame x.aiff x.mp3`. It is pushed with `adb push x.mp3 /sdcard/Download/`, then the operator shares it from Samsung My Files.
  - GO run: **one MP3 exported from the Plaud app** (operator; any non-sensitive test recording), shared from the Plaud app straight to the app, and the same file dragged from Finder on the Mac. Neither audio file is ever committed (.gitignore blocks audio; see D-31).
- **GO criteria:**
  - On Android, the app appears in the share sheet for the Plaud export and the Files app, and the imported SHA-256 matches `adb shell sha256sum <source>` or `shasum -a 256` of the same file on the Mac.
  - On the Mac, the drop gives the same SHA-256 as `shasum -a 256 <file>`.
  - **Record the MIME type the Plaud app actually sends.** If the app is missing from the share sheet because Plaud sends `application/octet-stream` or similar, that is a recorded NO-GO plus a widened filter (`*/*` with an extension check), and a re-test.

**Rationale:** "imports" means the bytes arrived intact. A hash match is byte-exact proof, and the log line is captured by the evidence wrapper. Playing the file back is not part of SC-4's import clause, and the Opus spike covers playback.

**Claude's discretion:**
- `ACTION_SEND_MULTIPLE` (default: no; Phase 2).
- File-name collisions in Phase 1: overwrite is fine, because this is a spike folder.
- UI layout of the result line.

---

## D-27 — Spike code fate

**Selected:** **no `spikes/` directory and no throwaway Gradle project.** Each spike is written once, in the module and package where the product will use it, and is either **grown** or **deleted in the same phase**:

| Spike | Location | Fate |
|---|---|---|
| Consent screen | `shared/commonMain` | Grows (product) |
| MP3 share intent | `androidApp` MainActivity | Grows into Phase 2 import (SYNC-04) |
| Mac drag-and-drop | `desktopApp` | Grows into Phase 2 import |
| Opus player (Concentus + Sonic) | `desktopApp/jvmMain` | Grows into the Phase 2/3 desktop player |
| FTS trigram | `shared/commonMain/.../spike/` entity + `commonTest` checks | Entity deleted when Phase 2 creates the real DB; **the test cases move to the real segment FTS table and stay as regression tests** (they encode the < 3-codepoint fact) |
| Anthropic on Android | D-23 owner; recommended: `androidApp` debug-only source set `src/debug/` | Deleted or kept per D-23 |
| STT scorer | `tools/stt-score/` (Python, D-14) | Kept; Phase 3 reuses it for the in-app WER parity check |

- **Rationale:** a spike that passes inside the real modules also proves the real build config: AGP 9 split, KSP, the bundled driver on both targets, packaging. A `spikes/` tree proves a different build. Growing only the pieces that Phase 2 needs anyway avoids both throwaway debt and premature architecture.
- **Claude's discretion:** mark spike-only code with `// ponytail: spike — replaced in Phase 2 by <X>` comments so the Phase 2 planner can grep them.

---

## D-28 — Evidence format and location

**Selected:**
- **Location:** `.planning/phases/01-proof-gates-and-scaffold/evidence/`.
- **One Markdown file per gate or spike:**
  - `G1-ingest.md`, `G2-stt.md`
  - `B1-build-both-targets.md` (SC-3, including the consent proofs)
  - `S1-anthropic-android.md`, `S2-fts5-trigram.md`, `S3-macos-opus.md`, `S4-mp3-import.md`
  - `L1-agpl-check.md`
- `img/` holds screenshots; `raw/` holds long logs (committed only if they contain no private data and pass gitleaks).
- **Format:**
  - First line: `VERDICT: GO | NO-GO | BLOCKED — <one sentence>`, so `grep -h '^VERDICT:' evidence/*.md` gives the phase summary.
  - Then: date, `git rev-parse --short HEAD`, host (`sw_vers`, `java -version`) or device (getprops).
  - Then one `### <claim>` block per claim, written by the wrapper.
- **Mechanism, so outputs are captured and never typed by Claude:** `tools/evidence.sh <file.md> "<claim>" -- <command…>` (about 15 lines of bash). It appends `### claim`, the UTC timestamp, the short SHA, `$ <command>`, the verbatim combined output (tail-trimmed with an explicit `[… N lines elided …]` marker, never edited) and `exit=<code>`.
- Screenshots are referenced by path, with the capture command in the evidence block.
- **Privacy:** no audio, transcript text or token values in evidence. Golden-set results appear as aggregate scores plus SHA-256 of the inputs. Tokens and keys are written as `<redacted>`, and gitleaks runs on the evidence directory through pre-commit.
- **macOS screenshot caveat:** `screencapture -x <png>` needs the Screen Recording permission for the terminal host. If the image comes back without the window, the operator takes `⌘⇧4` then Space on the window and drops the PNG into `img/`. Either way, the `CONSENT_SHOWN v1` stdout line is the machine evidence.

**Rationale:** this applies the anti-fabrication rule ("every reported number needs a command run in the same session"). A wrapper makes that structural rather than a matter of discipline. One file per SC item maps cleanly onto the phase's verification.

**Claude's discretion:** wrapper details (e.g. `script -q` vs `2>&1 | tee`). The elision threshold (default 200 lines).

---

## D-14 (overlap) — Scoring harness: language, location, caching, command

**Selected:**
- **Language:** **Python**, as a `uv` single-file script with PEP 723 inline metadata: `requires-python = "==3.13.*"`. uv fetches 3.13; the system has 3.15, whose wheels for numeric dependencies may lag (UNVERIFIED). Lock it with `uv lock --script`.
- **Location:** `tools/stt-score/score.py` (plus its `.lock`).
- **Data:** golden audio, references and the response cache live **outside the repo** in `$HOLO_GOLDEN_DIR` (default `~/HoloGolden/`): `audio/`, `refs/`, `cache/`, `runs/`.
- **Caching:** the cache key is `sha256(audio bytes) + sha256(canonical JSON of the Deepgram query params + model)` → `cache/<key>.json`. A re-run reads the cache and pays nothing. `--refresh` is the only way to re-pay. The harness prints `deepgram_calls_made=N billed_seconds=S` at the end, so spend is measured, not estimated.
- **Command (SC-2 "re-runnable"):** `uv run tools/stt-score/score.py --golden ~/HoloGolden --matrix multi,hi,detect`. Output: a scores table (stdout) and `runs/<ts>.json`. Aggregate numbers only go into `evidence/G2-stt.md`.

**Rationale:**
- The metric ecosystem is Python: jiwer for WER/CER, `pyannote.metrics` for DER, transliteration libraries for script-insensitive WER. Metric and library choices are D-09/D-10 owners'.
- In Kotlin all three would be hand-written. The harness is a decision tool, not shipped code.
- Phase 3's parity check feeds app-exported transcripts into the same scorer, so one implementation of the metric exists.

**Claude's discretion:** argument names and output layout.

---

## D-31 (overlap) — Secrets hygiene

**Selected:**
1. **Storage on the Mac:** macOS Keychain generic passwords, entered **by the operator** at an interactive prompt that Claude never sees:
   - `security add-generic-password -s com.markxailabs.holo.deepgram -a operator -w` (`-w` as the last option makes it prompt).
   - Same pattern for `.anthropic`.
   - Plaud tokens stay wherever the official CLI writes them (`~/.plaud`), outside the repo.
   - Read at run time with `security find-generic-password -s <svc> -w` inside the harness or probe. The value never touches a file, a command-line argument, shell history or logs.
2. **Android spike key (D-23):** never in a tracked file. If it is compiled into a debug APK, it comes from Keychain at build time into a generated file under `androidApp/build/` only. That APK is installed only on the operator's phone and never uploaded. CI builds never carry keys. Phase 2 replaces this with an in-app key entry stored in Android Keystore (Phase 2 SC-5).
3. **`.gitignore` (lands in the first commit, before any code):**
   ```
   local.properties
   build/
   .gradle/
   .kotlin/
   *.keystore
   *.jks
   .env*
   *.p12
   ```
   - **All audio is blocked:** `*.mp3 *.m4a *.wav *.ogg *.opus *.aiff *.caf *.flac`, with one exception, `!**/testFixtures/synthetic/**`, for ≤ 200 KB synthetic files. Each has a generator command in `tools/make-fixtures.sh` and a sha256 list.
   - Also blocked: `HoloGolden/` and `golden/`.
4. **Pre-commit (`.pre-commit-config.yaml`):**
   - `gitleaks/gitleaks` rev `v8.30.1`, hook id **`gitleaks-system`** (uses the installed binary; avoids the Go toolchain the `gitleaks` hook needs).
   - `Yelp/detect-secrets` rev `v1.5.0`, hook `detect-secrets` with `--baseline .secrets.baseline`, created by `detect-secrets scan > .secrets.baseline`.
   - Installed with `pre-commit install`. Never `core.hooksPath`, never `--no-verify`.
5. **CI** runs the same `pre-commit run --all-files` with a pinned gitleaks binary (D-22). A finding fails the build.
6. Secret-shaped test fixtures carry `# pragma: allowlist secret` (or `// pragma: allowlist secret`) inline, at write time.

**Rationale:**
- The operator rules: no secrets in git, and Claude never types passwords or keys.
- Keychain is already the product's macOS key store (Phase 2), so the probes use the same store.
- Two scanners are the operator's stated stack, and both are installed. `gitleaks-system` removes the Go bootstrap problem.

**Claude's discretion:** service-name suffixes. Baseline refresh cadence.

---

## Trust contracts (must stay true for these decisions to hold)

- **T-01** Kotlin Multiplatform + `com.android.application` in one module stays unsupported on AGP ≥ 9, so the 3-module split is necessary. If a future AGP/KGP re-allows it, the split is still harmless.
- **T-02** `APP_NAME` is read in exactly one place (`gradle.properties`), and a rename edits exactly that line. **Check: `git grep -n "Holo"` outside `.planning/`, `CLAUDE.md`, `REPORT.md` and `gradle.properties` returns nothing.** Claude runs this check before the scaffold PR. The rule stays a manual check until it is broken once; then it becomes a CI grep (WIP-cap rule: "a mistake that repeats becomes an automatic check").
- **T-03** No identifier, path, Keychain service, Preferences node, DB name or Drive folder is derived from `APP_NAME`. All of them derive from the frozen ID `com.markxailabs.holo`.
- **T-04** The Android `applicationId` is frozen after the first install on the Fold. Changing it means data loss.
- **T-05** The APK on the phone is always signed by the same key. Until a release keystore exists, that is this Mac's `~/.android/debug.keystore`. **It must exist and be backed up before Phase 2 stores real data** (Q5); losing it forces an uninstall, which wipes data.
- **T-06** CMP 1.13.0 requires compileSdk 37.1, and AGP 9.5's maximum is API 37. The 37.1 minor level is accepted, as observed in CMP's own snippet. If AGP rejects it, that is a D-16 fallback trigger with evidence.
- **T-07** `BundledSQLiteDriver` stays compiled with FTS5. Re-checked every run by D-24 assertion (i).
- **T-08** ComposeMediaPlayer stays out of the build until its JVM `setRate` is implemented **and** its Rodio build includes Opus. Re-check at each Phase-2/3 dependency review.
- **T-09** No audio, transcript, key or token is ever committed. Enforced by `.gitignore` plus gitleaks and detect-secrets, locally and in CI.
- **T-10** CI is GitHub-hosted and billed. The cheap lane (secrets-only for docs PRs) is the server-side default, and minutes are measured, not estimated. If a free self-hosted runner becomes available to this repo, the global "self-hosted CI is the verdict, never batch to save money" rule applies instead.
- **T-11** Evidence files contain only wrapper-captured output. A claim without a wrapper block is not evidence.
- **T-12** The Phase-1 FTS entity lives in an in-memory DB only. No persistent schema version ships before Phase 2's data model.

## Canonical refs

- AGP 9 + KMP: https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html (plugin incompatibility; `androidMultiplatformLibrary` alias; built-in Kotlin)
- Android-KMP plugin DSL, tests, `android{}` vs `androidLibrary{}`: https://developer.android.com/kotlin/multiplatform/plugin
- AGP 9.5 compat (Gradle 9.6.0, BT 36.0.0, JDK 17, max API 37): https://developer.android.com/build/releases/gradle-plugin
- CMP 1.13.0 release notes (compileSdk 37.1, minSdk 24, Kotlin 2.4.20 baseline): `gh api repos/JetBrains/compose-multiplatform/releases/tags/v1.13.0`
- CMP compat: https://kotlinlang.org/docs/multiplatform/compose-compatibility-and-versioning.html
- KSP2 versioning and minimums: `gh api repos/google/ksp/readme` (section "Compatibility and Minimum Requirements"). 2.3.13 defect: `gh api repos/google/ksp/releases`
- Room 3.0.x notes (KSP required, @Fts5, 3.0.3 date): https://developer.android.com/jetpack/androidx/releases/room3
- Room KMP setup (`kspAndroid`, `@ConstructedBy`, `setDriver(BundledSQLiteDriver())`): https://developer.android.com/kotlin/multiplatform/room
- `@Fts5` source: `gh api repos/androidx/androidx/contents/room3/room3-common/src/commonMain/kotlin/androidx/room3/Fts5.kt`
- Bundled SQLite flags: `gh api repos/androidx/androidx/contents/sqlite/sqlite-bundled/build.gradle` (line 49 `-DSQLITE_ENABLE_FTS5`)
- ComposeMediaPlayer v0.11.4: `audioplayer/src/jvmMain/kotlin/io/github/kdroidfilter/composemediaplayer/audio/AudioPlayer.kt:137-138`; `README_AUDIO.MD:77,91`. Rodio codec census: `strings libnucleus_rodio.dylib | grep symphonia-` on `dev.nucleusframework:nucleus.rodio:1.0.2`
- Concentus: `io.github.jaredmdobson:concentus:1.0.2` (Maven Central metadata); licence https://github.com/lostromb/concentus/blob/master/LICENSE
- Sonic: https://github.com/waywardgeek/sonic (`Sonic.java`, Apache-2.0)
- Compose drag-and-drop: https://kotlinlang.org/docs/multiplatform/compose-drag-drop.html
- SDK packages: https://dl.google.com/android/repository/repository2-3.xml (`platforms;android-37.2` is the newest listed; 37.1 installed locally)
- Gradle 9.6.0 sha256: https://services.gradle.org/distributions/gradle-9.6.0-bin.zip.sha256
- gitleaks hooks: `gh api repos/gitleaks/gitleaks/contents/.pre-commit-hooks.yaml`
- Local measurements this session: `ls /opt/homebrew/share/android-commandlinetools/{platforms,build-tools}`; `adb version`; `afinfo t.ogg`; `afplay -v 0 t.ogg` (1.89 s for a 5 s file) vs `t.wav` (5.73 s); `afconvert -f caff -d opus@48000 …` (exit 0) and `-f Oggf` (`'fmt?'`).
- Repo facts: ROADMAP.md:14 (CI-green rule), ROADMAP.md:43-47 (SC 1–5), ARCHITECTURE.md:59 (Plaud Opus format), PITFALLS.md:78 (no "Plaud" in IDs), PITFALLS.md Pitfall 4 (consent).

## Open questions only the operator can answer

- **Q1** Which domain does MarkX AI Labs own for reverse-DNS IDs (`markxailabs.com`? `hellomarkx.com`? other)? The ID freezes at the first install on the Fold. Default if unanswered: `com.markxailabs.holo`.
- **Q2** Approve or edit the consent wording in D-19 before the scaffold PR merges.
- **Q3** Approve creating the **private** GitHub repo `MARKXAILABS/holo` and pushing `.planning/` to it. CI runs on GitHub-hosted runners against the account's Actions minutes, because the MarkX runners are repo-scoped and cannot be shared (§0).
- **Q4** Plug the Fold in over USB with USB debugging enabled and accept the RSA prompt. Then share one Plaud-exported MP3 (any non-sensitive recording) to the app and drag the same file onto the Mac app.
- **Q5** Before Phase 2 stores real data: is backing up `~/.android/debug.keystore` (or creating a personal release keystore, stored outside git) acceptable? It is needed so future installs never force an uninstall.
- **Q6** (Only if `brew install openjdk@21` lacks jpackage or jmods) Run `brew install --cask temurin@21` yourself; it asks for your macOS password.
