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
            // red-proof canary for 01-11; never set in CI
            if (providers.gradleProperty("licenceCanary").orNull == "true") {
                implementation("com.itextpdf:kernel:9.8.1")
            }
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

// C-15: tests locate the committed synthetic fixtures through this property.
val fixturesDir: String = rootProject.file("fixtures/audio").absolutePath
tasks.withType<Test>().configureEach {
    systemProperty("markora.fixtures", fixturesDir)
}

// D-25 player check on any Ogg/Opus file (01-15 runs it on a real Plaud file):
// scripts/gw :desktopApp:opusCheck -Pfile=<path> [-Pspeed=1.5] [-Pplay=true] [-Pseconds=30]
tasks.register<JavaExec>("opusCheck") {
    group = "verification"
    description = "Decode, seek, 1.5x and throughput checks on -Pfile (prints OPUS-* lines)"
    val main = kotlin.jvm().compilations.getByName("main")
    classpath = files(main.output.allOutputs, main.runtimeDependencyFiles)
    mainClass.set("com.markxailabs.markora.desktop.player.OpusCheckKt")
    val root = rootDir
    val file = providers.gradleProperty("file")
    val speed = providers.gradleProperty("speed").orElse("1.5")
    val play = providers.gradleProperty("play").orElse("false")
    val seconds = providers.gradleProperty("seconds").orElse("30")
    argumentProviders.add(CommandLineArgumentProvider {
        val f = file.orNull ?: throw GradleException("opusCheck needs -Pfile=<path to an Ogg/Opus file>")
        listOf(root.resolve(f).absolutePath, speed.get(), play.get(), seconds.get())
    })
}

compose.desktop.application {
    mainClass = "com.markxailabs.markora.desktop.MainKt"
    nativeDistributions {
        targetFormats(TargetFormat.Dmg)
        packageName = appName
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
