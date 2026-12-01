plugins {
    base // pitfall P1: gives the root a `check` task so the scans join it
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.licensee) apply false
}

// C-02: the literal APP_NAME value must not appear in app source (exit 0 clean / 1 hit / 2 error).
val appNameScan = tasks.register<Exec>("appNameScan") {
    workingDir = layout.projectDirectory.asFile
    commandLine("bash", "scripts/app-name-scan.sh")
}
tasks.named("check") { dependsOn(appNameScan) }
