import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.licensee)
}

// C-02: same read and check as :shared. Used only for the distribution packageName; the window
// title comes from the generated AppConfig.APP_NAME.
val appName: String = providers.environmentVariable("APP_NAME")
    .orElse(providers.gradleProperty("APP_NAME")).get()
require(appName.matches(Regex("[\\p{L}\\p{N} ._-]{1,40}"))) {
    "APP_NAME must be 1-40 letters, digits, spaces, '.', '_' or '-' (regex [\\p{L}\\p{N} ._-]{1,40}); got '$appName'"
}

kotlin {
    jvm() // correction C1: KMP jvm() so :desktopApp:jvmTest exists
    jvmToolchain(21)

    sourceSets {
        jvmMain.dependencies {
            implementation(project(":shared"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.material3)
            implementation(libs.compose.ui)
            implementation(libs.kotlinx.coroutines.swing)
            // D-21: AudioToolbox ExtAudioFile through JNA (Apache-2.0 elected; THIRD_PARTY.md, M3)
            implementation(libs.jna)
            // red-proof canary for 01-11; never set in CI
            if (providers.gradleProperty("licenceCanary").orNull == "true") {
                implementation("com.itextpdf:kernel:9.8.1")
            }
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test) // 02-11 MacChromeTest timer (virtual time)
        }
    }
}

// C-15: tests locate the committed synthetic fixtures through this property.
val fixturesDir: String = rootProject.file("fixtures/audio").absolutePath
// T-19 / C-12: REQUIRE_MACOS_AUDIO=1 turns a macOS-only test's skip into a failure (MacOnly.kt).
val requireMacosAudio: String = providers.environmentVariable("REQUIRE_MACOS_AUDIO").orElse("").get()
tasks.withType<Test>().configureEach {
    systemProperty("markora.fixtures", fixturesDir)
    environment("REQUIRE_MACOS_AUDIO", requireMacosAudio)
}

// D-21/D-32 decode check on any vault format, routed like the player (Concentus for Ogg/Opus, AudioToolbox
// otherwise). No ffmpeg: it runs inside the packaged runtime too (raw/packaged-mac.md).
// scripts/gw :desktopApp:audioCheck -Pfile=<path>
tasks.register<JavaExec>("audioCheck") {
    group = "verification"
    description = "Decode to the end and seek to 0/25/50/75/95 % of -Pfile (prints one AUDIOCHECK line)"
    val main = kotlin.jvm().compilations.getByName("main")
    classpath = files(main.output.allOutputs, main.runtimeDependencyFiles)
    mainClass.set("com.markxailabs.markora.desktop.player.AudioCheckKt")
    val root = rootDir
    val file = providers.gradleProperty("file")
    argumentProviders.add(CommandLineArgumentProvider {
        val f = file.orNull ?: throw GradleException("audioCheck needs -Pfile=<path to an audio file>")
        listOf(root.resolve(f).absolutePath)
    })
}

compose.desktop.application {
    mainClass = "com.markxailabs.markora.desktop.MainKt"
    nativeDistributions {
        targetFormats(TargetFormat.Dmg)
        packageName = appName
        // jlink image: JNA needs jdk.unsupported; jdk.httpserver is the 02-11 OAuth loopback (D-01).
        modules("java.desktop", "java.logging", "java.naming", "jdk.httpserver", "jdk.unsupported")
        macOS { bundleID = "com.markxailabs.markora" }
    }
}

// D-30 default-deny licence gate: only these SPDX ids; anything else needs a reasoned single allowance.
licensee {
    allow("Apache-2.0")
    allow("MIT")
    allow("BSD-2-Clause")
    allow("BSD-3-Clause")
    allow("ISC")
    // Reasoned single allowance: slf4j-api's POM names "MIT" but gives the URL opensource.org/license/mit,
    // which Licensee does not map to SPDX. Transitive via the Ktor client (02-01). Pinned to the version.
    allowDependency("org.slf4j", "slf4j-api", "2.0.20") {
        because("MIT licence; POM licence URL not in Licensee's SPDX map")
    }
}
