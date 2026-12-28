// AGP 9 built-in Kotlin: no org.jetbrains.kotlin.android plugin (RESEARCH Pattern 3).
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.licensee)
    alias(libs.plugins.kotlin.serialization)
}

// C-02: same read and check as :shared. Feeds only the launcher label.
val appName: String = providers.environmentVariable("APP_NAME")
    .orElse(providers.gradleProperty("APP_NAME")).get()
require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}"))) {
    "APP_NAME must be 1-40 letters, digits, spaces, '.', '_' or '-' (regex [\\p{L}\\p{N} ._-]{1,40}); got '$appName'"
}

android {
    namespace = "com.markxailabs.markora"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.markxailabs.markora"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appName"] = appName
    }
    // 02-09: the device suites (PlaybackServiceTest, AndroidDecodeCheckTest) read the C-15 fixtures as assets.
    sourceSets.getByName("androidTest").assets.directories.add(rootProject.file("fixtures/audio").path)
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    // 02-20: the host's own App content slot (Column + Text) until 02-12 passes AdaptiveShell. Already in :shared's
    // runtime closure, so the shipped classpath (and the licence gate) is unchanged.
    implementation(libs.compose.foundation)
    implementation(libs.material3)
    // D-20: service-owned ExoPlayer behind a MediaSession; the UI talks to it through a MediaController.
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    // 02-12: the decode check reads a container through ExoPlayer's own extractors when the platform one can't (ALAC on the Fold).
    implementation(libs.media3.inspector)
    // D-04/D-30: the periodic wake (WorkManager, no foreground service); D-01: the Plaud sign-in in Custom Tabs.
    implementation(libs.work.runtime.ktx)
    implementation(libs.androidx.browser)
    // D-19/C-14: Drive authorization (drive.file) and the native Picker through Play services AuthorizationClient.
    implementation(libs.play.services.auth)

    testImplementation(libs.junit)

    // D-23 SDK spike, device-only (orchestrator ruling 2): never on the app's runtime classpath.
    // ktor-client-okhttp puts OkHttp 5 on the same classpath as anthropic-java (wants 4.12).
    androidTestImplementation(libs.anthropic.java)
    androidTestImplementation(libs.ktor.client.okhttp)
    androidTestImplementation(libs.kotlinx.serialization.json)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}

// T-14/T-16/D-25: ManifestContractTest reads the merged manifest the APK ships, never the source one.
val mergedDebugManifest = layout.buildDirectory.file("intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml")
tasks.withType<Test>().configureEach {
    if (name == "testDebugUnitTest") {
        dependsOn("processDebugMainManifest")
        inputs.file(mergedDebugManifest).withPropertyName("mergedManifest")
        // BackupRulesTest reads the source rules file at run time: declared, so an edit to it re-runs the test
        // instead of replaying a cached pass.
        inputs.file("src/main/res/xml/data_extraction_rules.xml").withPropertyName("dataExtractionRules")
        systemProperty("markora.mergedManifest", mergedDebugManifest.get().asFile.path)
    }
}

// D-30 default-deny licence gate: only these SPDX ids; anything else needs a reasoned single allowance.
licensee {
    allow("Apache-2.0")
    allow("MIT")
    allow("BSD-2-Clause")
    allow("BSD-3-Clause")
    allow("ISC")
    // Google Play services (play-services-auth and its gms/firebase closure) are under the Android SDK licence,
    // which has no SPDX id; this is its one canonical URL (D-19, 02-17).
    allowUrl("https://developer.android.com/studio/terms.html")
    // Reasoned single allowance: slf4j-api's POM names "MIT" but gives the URL opensource.org/license/mit,
    // which Licensee does not map to SPDX. Transitive via the Ktor client (02-01). Pinned to the version.
    allowDependency("org.slf4j", "slf4j-api", "2.0.20") {
        because("MIT licence; POM licence URL not in Licensee's SPDX map")
    }
}
