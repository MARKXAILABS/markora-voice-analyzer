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
    alias(libs.plugins.room3) apply false
}

// C-02: the literal APP_NAME value must not appear in app source (exit 0 clean / 1 hit / 2 error).
val appNameScan = tasks.register<Exec>("appNameScan") {
    workingDir = layout.projectDirectory.asFile
    commandLine("bash", "scripts/app-name-scan.sh")
}

// D-30: copyleft licence header / SPDX scan (exit 0 clean / 1 hit / 2 error).
val licenceHeaderScan = tasks.register<Exec>("licenceHeaderScan") {
    workingDir = layout.projectDirectory.asFile
    commandLine("bash", "scripts/licence-header-scan.sh")
}

// C-16 / D-14 layer 3: no delete, truncate, replace, trash or Plaud write form in main sources (exit 0/1/2).
val noDeleteScan = tasks.register<Exec>("noDeleteScan") {
    workingDir = layout.projectDirectory.asFile
    commandLine("bash", "scripts/no-delete-scan.sh")
}

// D-14 layer 4: the scan's red/green self-test (every banned form planted must fail it).
val noDeleteScanSelfTest = tasks.register<Exec>("noDeleteScanSelfTest") {
    workingDir = layout.projectDirectory.asFile
    commandLine("python3", "-I", "scripts/test_no_delete_scan.py")
}
tasks.named("check") { dependsOn(appNameScan, licenceHeaderScan, noDeleteScan, noDeleteScanSelfTest) }
