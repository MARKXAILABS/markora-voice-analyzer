plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
}

// C-02: env overrides gradle.properties; the regex keeps quotes, backslashes, '$' and '/' out of
// the generated string literal and out of any path (T-04-02).
val appName: String = providers.environmentVariable("APP_NAME")
    .orElse(providers.gradleProperty("APP_NAME")).get()
require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}"))) {
    "APP_NAME must be 1-40 letters, digits, spaces, '.', '_' or '-' (regex [\\p{L}\\p{N} ._-]{1,40}); got '$appName'"
}

val genAppConfig = tasks.register("genAppConfig") {
    val name = appName // local copy: the action must not capture the script (configuration cache)
    val out = layout.buildDirectory.dir("generated/appConfig/commonMain/kotlin")
    inputs.property("appName", name)
    outputs.dir(out)
    outputs.cacheIf { true }
    doLast {
        val file = out.get().file("com/markxailabs/markora/AppConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            "package com.markxailabs.markora\n\n" +
                "object AppConfig {\n    const val APP_NAME = \"$name\"\n}\n",
        )
    }
}

kotlin {
    android {
        namespace = "com.markxailabs.markora.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
        // androidDeviceTest sees commonTest (source-set tree "test"), so TrigramChecks runs on the Fold.
        withDeviceTestBuilder { sourceSetTreeName = "test" }
            .configure { instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    }
    jvm()

    sourceSets {
        commonMain {
            kotlin.srcDir(genAppConfig)
            dependencies {
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.material3)
                implementation(libs.compose.ui)
                implementation(libs.room3.runtime)
                implementation(libs.sqlite.bundled)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.ext.junit)
        }
    }
}

// CMP 1.13.0 creates this copy task for the KMP-library device-test variant but never wires its
// outputDirectory (that component has no `assets` source), so validation fails. :shared has no
// composeResources/, so the task has nothing to copy: disable it (a skipped task is not validated).
tasks.matching { it.name == "copyAndroidDeviceTestComposeResourcesToAndroidAssets" }.configureEach {
    enabled = false
}

// Room 3 code generation per target: KSP 2.3.12+ rejects the catch-all ksp(...) in KMP (D-16).
// No Room Gradle plugin: the spike DB is in-memory with exportSchema = false (D-24).
dependencies {
    add("kspJvm", libs.room3.compiler)
    add("kspAndroid", libs.room3.compiler)
}
