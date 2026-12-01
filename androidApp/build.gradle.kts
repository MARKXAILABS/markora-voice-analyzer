// AGP 9 built-in Kotlin: no org.jetbrains.kotlin.android plugin (RESEARCH Pattern 3).
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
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
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
}
