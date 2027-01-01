plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room3)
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
        // C-02 / D-29: jvmCommon sits between commonMain and {androidMain, jvmMain}. Form A4 (explicit
        // dependsOn): the default-hierarchy group("jvmCommon") { withAndroidTarget() } does not match the
        // android-KMP-library target, so androidMain could not see jvmCommon symbols (RESEARCH pitfall 1).
        val jvmCommonMain = create("jvmCommonMain") { dependsOn(commonMain.get()) }
        androidMain.get().dependsOn(jvmCommonMain)
        jvmMain.get().dependsOn(jvmCommonMain)
        commonMain {
            kotlin.srcDir(genAppConfig)
            dependencies {
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.material3)
                implementation(libs.compose.ui)
                implementation(libs.room3.runtime)
                implementation(libs.sqlite.bundled)
                // C-02: their types appear in signatures the hosts call (AppGraph, PlaudSource), so api.
                api(libs.ktor.client.core)
                api(libs.kotlinx.coroutines.core)
                // C-02 (02-08): WindowAdaptiveInfo is in the AdaptiveShell signature the hosts call.
                api(libs.compose.adaptive)
                api(libs.compose.adaptive.layout)
                api(libs.compose.adaptive.navigation)
                implementation(libs.compose.adaptive.navigation.suite)
                implementation(libs.navigation.compose)
                implementation(libs.lifecycle.viewmodel.compose)
                // System Back from the one-pane detail; already resolved transitively by navigation-compose.
                implementation(libs.navigationevent.compose)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        // Hosts reach the engine only through AppGraph.create (02-08), so implementation.
        jvmCommonMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.room3.testing)
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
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

// D-15 / C-03: the exported schema JSON is committed and frozen once on main (scripts/schema-freeze-check.sh).
room3 {
    schemaDirectory("$projectDir/schemas")
}

// C-15: tests locate the committed synthetic fixtures through this property.
val fixturesDir: String = rootProject.file("fixtures/audio").absolutePath
tasks.withType<Test>().configureEach {
    systemProperty("markora.fixtures", fixturesDir)
    // The property is only a path: declare the contents, or a changed fixture or schema reuses an old pass.
    inputs.dir(fixturesDir).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir("$projectDir/schemas").withPathSensitivity(PathSensitivity.RELATIVE)
}
// RenderBackstopTest (02-18) writes its PNGs here; declared so a build-cache hit restores them instead of leaving none.
tasks.named<Test>("jvmTest") {
    outputs.dir(layout.buildDirectory.dir("renders"))
    // TranscriptBudgetTest writes the two files for the Fold here (03-38); without this line a cached run brings neither back.
    outputs.dir(layout.buildDirectory.dir("perf"))
}

// Room 3 code generation per target: KSP 2.3.12+ rejects the catch-all ksp(...) in KMP (D-16, pitfall 7).
dependencies {
    add("kspJvm", libs.room3.compiler)
    add("kspAndroid", libs.room3.compiler)
    // The FTS spike DB is test-only (D-15, D-32): commonTest, seen by jvmTest and androidDeviceTest.
    add("kspJvmTest", libs.room3.compiler)
    add("kspAndroidDeviceTest", libs.room3.compiler)
}
