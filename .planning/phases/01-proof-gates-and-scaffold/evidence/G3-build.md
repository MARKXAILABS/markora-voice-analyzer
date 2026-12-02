VERDICT: GO — clean clone builds both targets; consent notice shown on first launch on Mac and Fold8

# G3 build (SC-3, D-20, D-21, LEGAL-01): clean clone builds both apps; consent notice on first launch

Plan 01-13. Every block below was captured by `tools/evidence.sh`. Screenshots and launch logs stay under `~/Markora-private/phase1/evidence/` (mode 700); only their sha256 and a one-line description enter git (C-01).

### Desktop first launch with no consent-v1 marker prints the consent line (LEGAL-01, C-03)
- utc: 2026-12-02T06:55:01Z
- git: 931a8a1-dirty

$ grep -m1 markora CONSENT_SHOWN v1 ~/Markora-private/phase1/evidence/desktop-first-launch.log

```text
markora CONSENT_SHOWN v1
```
exit=0

### Desktop consent window screenshot (kept outside git, C-01)
- utc: 2026-12-02T06:55:02Z
- git: 931a8a1-dirty

$ shasum -a 256 ~/Markora-private/phase1/evidence/desktop-consent.png

```text
a8c3ae3d84ed20b30b4a3d055b59c161f0d6aca0ca860f17123e09186c3ede8c  ~/Markora-private/phase1/evidence/desktop-consent.png
```
exit=0

Screenshot (not in git): the "Markora" window showing only the C-03 v1 notice, starting "**Recording consent.** Markora transcribes and summarises recordings that may include other people." and ending "…using your own keys.", with one full-width "I understand" button. It was taken by window ID (`screencapture -x -o -l <window id>`) on a second launch: the first launch logged the line above at 12:23:40 IST, and `consent-v1` was created 3 s later through the only path that creates it (the "I understand" click, `onAccept`), before the capture. So the marker was deleted again and the app relaunched. The relaunch logged the same line (`desktop-launch-2.log`, not in git).

### Fold device model (D-21)
- utc: 2026-12-02T06:55:59Z
- git: 931a8a1-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell getprop ro.product.model

```text
SM-F976B
```
exit=0

### Fold Android release (D-21)
- utc: 2026-12-02T06:56:00Z
- git: 931a8a1-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell getprop ro.build.version.release

```text
17
```
exit=0

### Fresh git clone builds :desktopApp:jvmTest and :androidApp:assembleDebug after only the bootstrap script (D-20, SC-3)
- utc: 2026-12-02T06:56:15Z
- git: 931a8a1-dirty

$ bash -c T=$(mktemp -d) && git clone --no-local . "$T/c" && cd "$T/c" && scripts/bootstrap-macos.sh && scripts/gw --no-build-cache :desktopApp:jvmTest :androidApp:assembleDebug

```text
Cloning into '/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/tmp.QdFG6oJZbe/c'...
openjdk version "21.0.13.1" 2026-11-17
ANDROID SDK: /opt/homebrew/share/android-commandlinetools
WARNING: The SDK Manager CLI tool (sdkmanager) is deprecated. Use Android CLI instead.
The 'android' binary can also be found in the cmdline-tools directory, and 'android sdk' is the replacement for 'sdkmanager'.
To learn more about the Android CLI and how to use it, see the documentation (https://d.android.com/tools/agents/android-cli)

Android Debug Bridge version 1.0.41
ffmpeg version 9.0.2 Copyright (c) 2000-2026 the FFmpeg developers
uv 0.13.0 (Homebrew 2026-10-09 aarch64-apple-darwin)
local.properties: written
Starting a Gradle Daemon, 1 busy Daemon could not be reused, use --status for details
Calculating task graph as no cached configuration is available for tasks: :desktopApp:jvmTest :androidApp:assembleDebug

> Configure project :shared
WARNING: The 'commonTest' source directory exists, but android host tests are not enabled. To enable android host tests, add `withHostTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.

> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :desktopApp:generateComposeResClass SKIPPED
> Task :shared:generateComposeResClass SKIPPED
> Task :desktopApp:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :androidApp:preBuild UP-TO-DATE
> Task :shared:androidPreBuild UP-TO-DATE
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :desktopApp:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :androidApp:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :desktopApp:generateResourceAccessorsForCommonMain SKIPPED
> Task :shared:generateResourceAccessorsForJvmMain SKIPPED
> Task :desktopApp:generateResourceAccessorsForCommonTest SKIPPED
> Task :desktopApp:generateResourceAccessorsForJvmMain SKIPPED
> Task :desktopApp:generateResourceAccessorsForJvmTest SKIPPED
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :shared:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :desktopApp:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :androidApp:generateDebugAssets UP-TO-DATE
> Task :desktopApp:checkJvmMainComposeLibrariesCompatibility
> Task :shared:checkJvmMainComposeLibrariesCompatibility
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :desktopApp:kmpPartiallyResolvedDependenciesChecker
> Task :desktopApp:checkJvmTestComposeLibrariesCompatibility
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :desktopApp:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:genAppConfig
> Task :desktopApp:assembleJvmMainResources
> Task :shared:assembleJvmMainResources
> Task :desktopApp:assembleJvmTestResources
> Task :androidApp:generateDebugResources
> Task :androidApp:createDebugCompatibleScreenManifests
> Task :androidApp:desugarDebugFileDependencies
> Task :shared:generateAndroidMainEmptyResourceFiles
> Task :androidApp:extractDeepLinksDebug
> Task :androidApp:mapDebugSourceSetPaths
> Task :desktopApp:jvmProcessResources
> Task :desktopApp:jvmTestProcessResources
> Task :desktopApp:processJvmMainResources SKIPPED
> Task :desktopApp:processJvmTestResources SKIPPED
> Task :androidApp:javaPreCompileDebug
> Task :androidApp:writeDebugAppMetadata
> Task :shared:writeAndroidMainAarMetadata
> Task :androidApp:writeDebugSigningConfigVersions
> Task :androidApp:mergeDebugJniLibFolders
> Task :shared:mergeAndroidMainJniLibFolders
> Task :androidApp:packageDebugResources
> Task :shared:mergeAndroidMainNativeLibs NO-SOURCE
> Task :androidApp:validateSigningDebug
> Task :shared:copyAndroidMainJniLibsProjectOnly
> Task :shared:processAndroidMainManifest
> Task :androidApp:checkDebugDuplicateClasses
> Task :androidApp:mergeDebugAssets
> Task :androidApp:processDebugNavigationResources
> Task :androidApp:compressDebugAssets
> Task :androidApp:compileDebugNavigationResources
> Task :androidApp:checkDebugAarMetadata
> Task :androidApp:mergeDebugNativeLibs

> Task :androidApp:stripDebugDebugSymbols
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so, libsqliteJni.so. Run with --info option to learn more.

> Task :androidApp:processDebugMainManifest
> Task :androidApp:processDebugManifest
> Task :androidApp:processDebugManifestForPackage
> Task :androidApp:parseDebugLocalResources
> Task :androidApp:generateDebugRFile
> Task :androidApp:mergeDebugResources
> Task :androidApp:processDebugResources
> Task :androidApp:generateDebugGlobalSynthetics
> Task :shared:kspAndroidMain
> Task :shared:kspKotlinJvm
> Task :shared:jvmProcessResources
> Task :shared:processJvmMainResources SKIPPED
> Task :androidApp:mergeExtDexDebug

> Task :shared:compileKotlinJvm
w: file:///private/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/tmp.QdFG6oJZbe/c/shared/build/generated/ksp/jvm/jvmMain/kotlin/com/markxailabs/markora/spike/SpikeDatabaseConstructor.kt:5:8 'expect'/'actual' classes (including interfaces, objects, annotations, enums, and 'actual' typealiases) are in Beta. Consider using the '-Xexpect-actual-classes' flag to suppress this warning. Also see: https://youtrack.jetbrains.com/issue/KT-61573
w: file:///private/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/tmp.QdFG6oJZbe/c/shared/src/commonMain/kotlin/com/markxailabs/markora/spike/SpikeDatabase.kt:43:1 'expect'/'actual' classes (including interfaces, objects, annotations, enums, and 'actual' typealiases) are in Beta. Consider using the '-Xexpect-actual-classes' flag to suppress this warning. Also see: https://youtrack.jetbrains.com/issue/KT-61573

> Task :shared:compileAndroidMain
w: file:///private/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/tmp.QdFG6oJZbe/c/shared/build/generated/ksp/android/androidMain/kotlin/com/markxailabs/markora/spike/SpikeDatabaseConstructor.kt:5:8 'expect'/'actual' classes (including interfaces, objects, annotations, enums, and 'actual' typealiases) are in Beta. Consider using the '-Xexpect-actual-classes' flag to suppress this warning. Also see: https://youtrack.jetbrains.com/issue/KT-61573
w: file:///private/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/tmp.QdFG6oJZbe/c/shared/src/commonMain/kotlin/com/markxailabs/markora/spike/SpikeDatabase.kt:43:1 'expect'/'actual' classes (including interfaces, objects, annotations, enums, and 'actual' typealiases) are in Beta. Consider using the '-Xexpect-actual-classes' flag to suppress this warning. Also see: https://youtrack.jetbrains.com/issue/KT-61573

> Task :shared:compileJvmMainJava NO-SOURCE
> Task :shared:jvmMainClasses
> Task :shared:bundleLibRuntimeToDirAndroidMain
> Task :shared:compressAndroidMainJavaRes
> Task :shared:bundleAndroidMainClassesToCompileJar
> Task :shared:jvmJar
> Task :androidApp:mergeLibDexDebug
> Task :androidApp:compileDebugKotlin
> Task :androidApp:compileDebugJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugJavaRes
> Task :androidApp:dexBuilderDebug
> Task :androidApp:mergeDebugJavaResource
> Task :androidApp:mergeProjectDexDebug
> Task :androidApp:packageDebug
> Task :androidApp:assembleDebug
> Task :androidApp:createDebugApkListingFileRedirect
> Task :desktopApp:compileKotlinJvm
> Task :desktopApp:compileJvmMainJava
> Task :desktopApp:jvmMainClasses
> Task :desktopApp:jvmJar
> Task :desktopApp:compileTestKotlinJvm
> Task :desktopApp:compileJvmTestJava NO-SOURCE
> Task :desktopApp:jvmTestClasses
> Task :desktopApp:jvmTest

[Incubating] Problems report is available at: file:///private/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/tmp.QdFG6oJZbe/c/build/reports/problems/problems-report.html

BUILD SUCCESSFUL in 25s
66 actionable tasks: 66 executed
Configuration cache entry stored.
```
exit=0

### Fresh first launch on the Fold8 logs CONSENT_SHOWN v1 under tag markora (C-04, D-21, LEGAL-01)
- utc: 2026-12-02T06:56:15Z
- git: 931a8a1-dirty

$ bash -c A=/opt/homebrew/share/android-commandlinetools/platform-tools/adb; $A uninstall com.markxailabs.markora || true; scripts/gw :androidApp:installDebug && $A logcat -c && $A shell am start -n com.markxailabs.markora/.MainActivity && sleep 5 && $A logcat -d -s markora:I

```text
Failure [DELETE_FAILED_INTERNAL_ERROR]
Calculating task graph as no cached configuration is available for tasks: :androidApp:installDebug

> Configure project :shared
WARNING: The 'commonTest' source directory exists, but android host tests are not enabled. To enable android host tests, add `withHostTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.

> Task :androidApp:preBuild UP-TO-DATE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:generateComposeResClass SKIPPED
> Task :shared:androidPreBuild UP-TO-DATE
> Task :androidApp:generateDebugAssets UP-TO-DATE
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :androidApp:extractDeepLinksDebug FROM-CACHE
> Task :androidApp:mapDebugSourceSetPaths
> Task :androidApp:generateDebugResources FROM-CACHE
> Task :androidApp:javaPreCompileDebug FROM-CACHE
> Task :androidApp:createDebugCompatibleScreenManifests
> Task :androidApp:desugarDebugFileDependencies FROM-CACHE
> Task :shared:writeAndroidMainAarMetadata
> Task :shared:generateAndroidMainEmptyResourceFiles
> Task :androidApp:validateSigningDebug
> Task :shared:processAndroidMainManifest FROM-CACHE
> Task :androidApp:writeDebugSigningConfigVersions
> Task :androidApp:writeDebugAppMetadata
> Task :androidApp:mergeDebugJniLibFolders
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:mergeAndroidMainJniLibFolders
> Task :shared:mergeAndroidMainNativeLibs NO-SOURCE
> Task :androidApp:packageDebugResources FROM-CACHE
> Task :shared:copyAndroidMainJniLibsProjectOnly
> Task :androidApp:generateDebugGlobalSynthetics FROM-CACHE
> Task :androidApp:processDebugNavigationResources FROM-CACHE
> Task :androidApp:mergeDebugAssets
> Task :androidApp:compileDebugNavigationResources FROM-CACHE
> Task :androidApp:compressDebugAssets FROM-CACHE
> Task :androidApp:checkDebugDuplicateClasses
> Task :androidApp:processDebugMainManifest FROM-CACHE
> Task :androidApp:checkDebugAarMetadata
> Task :androidApp:processDebugManifest FROM-CACHE
> Task :androidApp:processDebugManifestForPackage FROM-CACHE
> Task :androidApp:mergeDebugNativeLibs

> Task :androidApp:stripDebugDebugSymbols
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so, libsqliteJni.so. Run with --info option to learn more.

> Task :androidApp:mergeDebugResources FROM-CACHE
> Task :shared:kspAndroidMain FROM-CACHE
> Task :androidApp:mergeExtDexDebug FROM-CACHE
> Task :androidApp:parseDebugLocalResources FROM-CACHE
> Task :androidApp:generateDebugRFile FROM-CACHE
> Task :androidApp:processDebugResources FROM-CACHE
> Task :shared:compileAndroidMain FROM-CACHE
> Task :shared:compressAndroidMainJavaRes FROM-CACHE
> Task :shared:bundleAndroidMainClassesToCompileJar
> Task :shared:bundleLibRuntimeToDirAndroidMain
> Task :androidApp:mergeLibDexDebug FROM-CACHE
> Task :androidApp:compileDebugKotlin FROM-CACHE
> Task :androidApp:compileDebugJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugJavaRes FROM-CACHE
> Task :androidApp:dexBuilderDebug FROM-CACHE
> Task :androidApp:mergeProjectDexDebug FROM-CACHE
> Task :androidApp:mergeDebugJavaResource
> Task :androidApp:packageDebug
> Task :androidApp:createDebugApkListingFileRedirect

> Task :androidApp:installDebug
Installing APK 'androidApp-debug.apk' on 'SM-F976B - 17' for :androidApp:debug
Installed on 1 device.

BUILD SUCCESSFUL in 6s
49 actionable tasks: 22 executed, 26 from cache, 1 up-to-date
Configuration cache entry stored.
Starting: Intent { cmp=com.markxailabs.markora/.MainActivity }
--------- beginning of main
12-02 12:26:11.051 32742 32742 I markora : CONSENT_SHOWN v1
```
exit=0

### Fold install is fresh: firstInstallTime equals lastUpdateTime (the uninstall above printed DELETE_FAILED_INTERNAL_ERROR, which C-04 allows)
- utc: 2026-12-02T06:56:30Z
- git: 931a8a1-dirty

$ bash -c /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell dumpsys package com.markxailabs.markora | grep -E "firstInstallTime|lastUpdateTime|versionName"

```text
    versionName=0.1.0
    lastUpdateTime=2026-12-02 12:26:10
      firstInstallTime=2026-12-02 12:26:10
      firstInstallTime=2026-12-02 12:26:10
```
exit=0

### Second fresh first launch on the Fold8 (C-04 again) for the screenshot: the operator tapped I understand after the first launch, and the first screencap was unreadable (multi-display warning mixed into the PNG)
- utc: 2026-12-02T06:57:02Z
- git: 931a8a1-dirty

$ bash -c A=/opt/homebrew/share/android-commandlinetools/platform-tools/adb; $A uninstall com.markxailabs.markora || true; scripts/gw :androidApp:installDebug && $A logcat -c && $A shell am start -n com.markxailabs.markora/.MainActivity && sleep 5 && $A logcat -d -s markora:I

```text
Success
Reusing configuration cache.
> Task :androidApp:preBuild UP-TO-DATE
> Task :androidApp:generateDebugAssets UP-TO-DATE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:androidPreBuild UP-TO-DATE
> Task :shared:generateComposeResClass SKIPPED
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:writeAndroidMainAarMetadata UP-TO-DATE
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :androidApp:generateDebugGlobalSynthetics UP-TO-DATE
> Task :androidApp:desugarDebugFileDependencies UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :androidApp:createDebugCompatibleScreenManifests UP-TO-DATE
> Task :androidApp:extractDeepLinksDebug UP-TO-DATE
> Task :androidApp:generateDebugResources UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :shared:generateAndroidMainEmptyResourceFiles UP-TO-DATE
> Task :androidApp:mapDebugSourceSetPaths UP-TO-DATE
> Task :androidApp:validateSigningDebug UP-TO-DATE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :androidApp:writeDebugAppMetadata UP-TO-DATE
> Task :shared:processAndroidMainManifest UP-TO-DATE
> Task :androidApp:writeDebugSigningConfigVersions UP-TO-DATE
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :androidApp:javaPreCompileDebug UP-TO-DATE
> Task :shared:mergeAndroidMainJniLibFolders UP-TO-DATE
> Task :androidApp:packageDebugResources UP-TO-DATE
> Task :androidApp:mergeDebugJniLibFolders UP-TO-DATE
> Task :shared:mergeAndroidMainNativeLibs NO-SOURCE
> Task :shared:copyAndroidMainJniLibsProjectOnly UP-TO-DATE
> Task :shared:kspAndroidMain UP-TO-DATE
> Task :androidApp:checkDebugDuplicateClasses UP-TO-DATE
> Task :androidApp:mergeDebugAssets UP-TO-DATE
> Task :androidApp:checkDebugAarMetadata UP-TO-DATE
> Task :androidApp:mergeDebugResources UP-TO-DATE
> Task :androidApp:mergeDebugNativeLibs UP-TO-DATE
> Task :androidApp:processDebugNavigationResources UP-TO-DATE
> Task :androidApp:compressDebugAssets UP-TO-DATE
> Task :androidApp:stripDebugDebugSymbols UP-TO-DATE
> Task :androidApp:parseDebugLocalResources UP-TO-DATE
> Task :androidApp:compileDebugNavigationResources UP-TO-DATE
> Task :shared:compileAndroidMain UP-TO-DATE
> Task :androidApp:generateDebugRFile UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToCompileJar UP-TO-DATE
> Task :shared:bundleLibRuntimeToDirAndroidMain UP-TO-DATE
> Task :shared:compressAndroidMainJavaRes UP-TO-DATE
> Task :androidApp:mergeExtDexDebug UP-TO-DATE
> Task :androidApp:processDebugMainManifest UP-TO-DATE
> Task :androidApp:mergeLibDexDebug UP-TO-DATE
> Task :androidApp:processDebugManifest UP-TO-DATE
> Task :androidApp:processDebugManifestForPackage UP-TO-DATE
> Task :androidApp:compileDebugKotlin UP-TO-DATE
> Task :androidApp:compileDebugJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugJavaRes UP-TO-DATE
> Task :androidApp:mergeDebugJavaResource UP-TO-DATE
> Task :androidApp:processDebugResources UP-TO-DATE
> Task :androidApp:dexBuilderDebug UP-TO-DATE
> Task :androidApp:mergeProjectDexDebug UP-TO-DATE
> Task :androidApp:packageDebug UP-TO-DATE
> Task :androidApp:createDebugApkListingFileRedirect UP-TO-DATE

> Task :androidApp:installDebug
Installing APK 'androidApp-debug.apk' on 'SM-F976B - 17' for :androidApp:debug
Installed on 1 device.

BUILD SUCCESSFUL in 5s
49 actionable tasks: 2 executed, 47 up-to-date
Configuration cache entry reused.
Starting: Intent { cmp=com.markxailabs.markora/.MainActivity }
--------- beginning of main
12-02 12:26:57.864  2095  2095 I markora : CONSENT_SHOWN v1
```
exit=0

### Fold consent screenshot from the second launch (image kept private, C-01)
- utc: 2026-12-02T06:57:20Z
- git: 931a8a1-dirty

$ shasum -a 256 ~/Markora-private/phase1/evidence/fold-consent.png

```text
214684b1c5cc853669d3aec1d19a7141de0759c75cf474a688ac5e013d67af91  ~/Markora-private/phase1/evidence/fold-consent.png
```
exit=0

Screenshot (private, not committed): `adb exec-out screencap -p -d <cover display id>` taken right after the second launch. The 1080 x 2520 cover screen shows only the C-03 v1 notice, "Recording consent. Markora transcribes and summarises recordings that may include other people. … using your own keys.", with one full-width "I understand" button. The handwriting look is the device's system font setting. The phone was folded, so the inner-screen capture (`-d` inner display, 2256 x 2504) was all black: an inner-screen screenshot (D-21) is MEASUREMENT UNAVAILABLE — needs the Fold unfolded during a fresh launch. There were two launches because the operator tapped "I understand" after the first one (12:26:11). The first plain `screencap -p` was also unreadable, because with two displays the multi-display warning was written into the PNG stream. Fresh install on the first launch is shown by `firstInstallTime` = `lastUpdateTime` above.

