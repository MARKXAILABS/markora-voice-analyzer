VERDICT: GO — Licensee default-deny and copyleft header scan run in check; canary and planted header both fail the build

# G5 legal (SC-5, LEGAL-01): Licensee default-deny and copyleft header scan in check

Plan 01-11 (D-29, D-30). Every block below was captured by `tools/evidence.sh`. The canary dependency and the planted header are one-off red proofs; neither is committed nor run in CI.

### (a) scripts/gw check is green on the clean tree (Licensee on both apps + both scans)
- utc: 2026-12-01T23:18:46Z
- git: 9bae894-dirty

$ scripts/gw check

```text
Reusing configuration cache.
> Task :shared:androidPreBuild UP-TO-DATE
> Task :androidApp:preBuild UP-TO-DATE
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:generateComposeResClass SKIPPED
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:checkJvmMainComposeLibrariesCompatibility
> Task :desktopApp:kmpPartiallyResolvedDependenciesChecker
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:prepareLintJarForPublish UP-TO-DATE
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:generateAndroidMainEmptyResourceFiles UP-TO-DATE
> Task :shared:processAndroidMainManifest UP-TO-DATE
> Task :shared:writeAndroidMainAarMetadata UP-TO-DATE
> Task :androidApp:javaPreCompileDebug UP-TO-DATE
> Task :androidApp:generateDebugResources UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :androidApp:mapDebugSourceSetPaths UP-TO-DATE
> Task :androidApp:createDebugCompatibleScreenManifests UP-TO-DATE
> Task :androidApp:preDebugAndroidTestBuild SKIPPED
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :desktopApp:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :androidApp:preDebugUnitTestBuild UP-TO-DATE
> Task :androidApp:extractDeepLinksDebug UP-TO-DATE
> Task :androidApp:extractProguardFiles UP-TO-DATE
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :desktopApp:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :androidApp:javaPreCompileDebugUnitTest UP-TO-DATE
> Task :desktopApp:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:generateComposeResClass SKIPPED
> Task :androidApp:packageDebugResources UP-TO-DATE
> Task :desktopApp:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :desktopApp:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :desktopApp:generateResourceAccessorsForCommonMain SKIPPED
> Task :desktopApp:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :desktopApp:generateResourceAccessorsForJvmMain SKIPPED
> Task :androidApp:licenseeAndroidDebug UP-TO-DATE
> Task :desktopApp:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :androidApp:licenseeAndroidRelease UP-TO-DATE
> Task :shared:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :androidApp:licensee UP-TO-DATE
> Task :shared:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:checkJvmMainComposeLibrariesCompatibility
> Task :desktopApp:checkJvmTestComposeLibrariesCompatibility
> Task :desktopApp:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :desktopApp:assembleJvmMainResources UP-TO-DATE
> Task :shared:generateResourceAccessorsForJvmMain SKIPPED
> Task :shared:checkJvmTestComposeLibrariesCompatibility
> Task :desktopApp:generateResourceAccessorsForCommonTest SKIPPED
> Task :desktopApp:generateResourceAccessorsForJvmTest SKIPPED
> Task :shared:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :shared:extractAndroidMainAnnotations UP-TO-DATE
> Task :shared:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:assembleJvmMainResources UP-TO-DATE
> Task :desktopApp:assembleJvmTestResources UP-TO-DATE
> Task :desktopApp:jvmProcessResources UP-TO-DATE
> Task :shared:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :desktopApp:processJvmMainResources SKIPPED
> Task :shared:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :desktopApp:jvmTestProcessResources UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :desktopApp:processJvmTestResources SKIPPED
> Task :shared:generateResourceAccessorsForCommonTest SKIPPED
> Task :shared:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :shared:generateResourceAccessorsForJvmTest SKIPPED
> Task :desktopApp:licenseeJvm UP-TO-DATE
> Task :shared:kspAndroidMain UP-TO-DATE
> Task :desktopApp:licensee UP-TO-DATE
> Task :shared:assembleJvmTestResources UP-TO-DATE
> Task :shared:checkAndroidMainAarMetadata UP-TO-DATE
> Task :shared:kspKotlinJvm UP-TO-DATE
> Task :androidApp:processDebugNavigationResources UP-TO-DATE
> Task :androidApp:checkDebugAarMetadata UP-TO-DATE
> Task :androidApp:parseDebugLocalResources UP-TO-DATE
> Task :shared:jvmProcessResources UP-TO-DATE
> Task :androidApp:compileDebugNavigationResources UP-TO-DATE
> Task :shared:processJvmMainResources SKIPPED
> Task :androidApp:generateDebugRFile UP-TO-DATE
> Task :androidApp:mergeDebugResources UP-TO-DATE
> Task :shared:compileKotlinJvm UP-TO-DATE
> Task :androidApp:processDebugMainManifest UP-TO-DATE
> Task :shared:compileAndroidMain UP-TO-DATE
> Task :shared:compileJvmMainJava NO-SOURCE
> Task :androidApp:processDebugManifest UP-TO-DATE
> Task :shared:jvmMainClasses UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToCompileJar UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToRuntimeJar UP-TO-DATE
> Task :androidApp:processDebugManifestForPackage UP-TO-DATE
> Task :shared:compressAndroidMainJavaRes UP-TO-DATE
> Task :shared:createFullJarAndroidMain UP-TO-DATE
> Task :shared:mergeAndroidMainJavaResource UP-TO-DATE
> Task :shared:jvmJar UP-TO-DATE
> Task :shared:syncAndroidMainLibJars UP-TO-DATE
> Task :shared:bundleAndroidMainLocalLintAar UP-TO-DATE
> Task :shared:kspTestKotlinJvm UP-TO-DATE
> Task :shared:jvmTestProcessResources UP-TO-DATE
> Task :shared:processJvmTestResources SKIPPED
> Task :desktopApp:compileKotlinJvm UP-TO-DATE
> Task :androidApp:compileDebugKotlin UP-TO-DATE
> Task :desktopApp:compileJvmMainJava UP-TO-DATE
> Task :desktopApp:jvmMainClasses UP-TO-DATE
> Task :androidApp:compressDebugJavaRes UP-TO-DATE
> Task :androidApp:compileDebugJavaWithJavac NO-SOURCE
> Task :desktopApp:jvmJar UP-TO-DATE
> Task :shared:compileTestKotlinJvm UP-TO-DATE
> Task :shared:compileJvmTestJava NO-SOURCE
> Task :shared:jvmTestClasses UP-TO-DATE
> Task :shared:jvmTest UP-TO-DATE
> Task :desktopApp:compileTestKotlinJvm UP-TO-DATE
> Task :shared:allTests UP-TO-DATE
> Task :shared:check UP-TO-DATE
> Task :desktopApp:compileJvmTestJava NO-SOURCE
> Task :desktopApp:jvmTestClasses UP-TO-DATE
> Task :desktopApp:jvmTest UP-TO-DATE
> Task :desktopApp:allTests UP-TO-DATE
> Task :desktopApp:check UP-TO-DATE
> Task :androidApp:lintAnalyzeDebug UP-TO-DATE
> Task :androidApp:generateDebugLintReportModel UP-TO-DATE
> Task :androidApp:processDebugResources UP-TO-DATE
> Task :androidApp:bundleDebugClassesToCompileJar UP-TO-DATE
> Task :androidApp:bundleDebugClassesToRuntimeJar UP-TO-DATE
> Task :androidApp:generateDebugUnitTestLintModel UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestLintModel UP-TO-DATE
> Task :androidApp:compileDebugUnitTestKotlin UP-TO-DATE
> Task :androidApp:compileDebugUnitTestJavaWithJavac NO-SOURCE
> Task :androidApp:lintAnalyzeDebugAndroidTest UP-TO-DATE
> Task :androidApp:compressDebugUnitTestJavaRes UP-TO-DATE
> Task :androidApp:lintAnalyzeDebugUnitTest UP-TO-DATE
> Task :androidApp:extractDebugUnitTestJavaRes UP-TO-DATE
> Task :androidApp:lintReportDebug UP-TO-DATE
> Task :androidApp:lintDebug
> Task :androidApp:lint
> Task :androidApp:testDebugUnitTest UP-TO-DATE
> Task :androidApp:test UP-TO-DATE
> Task :androidApp:check

> Task :appNameScan
APP-NAME-SCAN: clean

> Task :licenceHeaderScan
LICENCE-HEADER-SCAN: clean

> Task :check

BUILD SUCCESSFUL in 299ms
82 actionable tasks: 9 executed, 73 up-to-date
Configuration cache entry reused.
```
exit=0

### (b) canary: -PlicenceCanary=true adds com.itextpdf:kernel:9.8.1 (AGPL) and check must fail naming com.itextpdf
- utc: 2026-12-01T23:18:54Z
- git: 9bae894-dirty

$ scripts/gw check -PlicenceCanary=true

```text
Calculating task graph as configuration cache cannot be reused because Gradle property 'licenceCanary' has changed.

> Configure project :shared
WARNING: The 'commonTest' source directory exists, but android host tests are not enabled. To enable android host tests, add `withHostTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.

> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:androidPreBuild UP-TO-DATE
> Task :androidApp:preBuild UP-TO-DATE
> Task :shared:generateComposeResClass SKIPPED
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :androidApp:preDebugAndroidTestBuild SKIPPED
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :desktopApp:checkJvmMainComposeLibrariesCompatibility
> Task :desktopApp:kmpPartiallyResolvedDependenciesChecker
> Task :shared:prepareLintJarForPublish UP-TO-DATE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :androidApp:javaPreCompileDebug UP-TO-DATE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :androidApp:generateDebugResources UP-TO-DATE
> Task :androidApp:extractProguardFiles UP-TO-DATE
> Task :androidApp:mapDebugSourceSetPaths UP-TO-DATE
> Task :androidApp:extractDeepLinksDebug UP-TO-DATE
> Task :androidApp:createDebugCompatibleScreenManifests UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :androidApp:preDebugUnitTestBuild UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :desktopApp:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:generateAndroidMainEmptyResourceFiles UP-TO-DATE
> Task :shared:writeAndroidMainAarMetadata UP-TO-DATE
> Task :shared:processAndroidMainManifest UP-TO-DATE
> Task :desktopApp:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :androidApp:javaPreCompileDebugUnitTest UP-TO-DATE
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :desktopApp:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:generateComposeResClass SKIPPED
> Task :desktopApp:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :desktopApp:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :androidApp:packageDebugResources UP-TO-DATE
> Task :shared:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:checkJvmMainComposeLibrariesCompatibility
> Task :desktopApp:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:generateResourceAccessorsForJvmMain SKIPPED
> Task :desktopApp:generateResourceAccessorsForCommonMain SKIPPED
> Task :desktopApp:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :desktopApp:checkJvmTestComposeLibrariesCompatibility
> Task :shared:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :shared:generateResourceAccessorsForJvmMain SKIPPED
> Task :desktopApp:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :desktopApp:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:assembleJvmMainResources UP-TO-DATE
> Task :desktopApp:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :desktopApp:generateResourceAccessorsForCommonTest SKIPPED
> Task :desktopApp:assembleJvmMainResources UP-TO-DATE
> Task :desktopApp:generateResourceAccessorsForJvmTest SKIPPED
> Task :desktopApp:assembleJvmTestResources UP-TO-DATE
> Task :androidApp:licenseeAndroidDebug UP-TO-DATE
> Task :androidApp:licenseeAndroidRelease UP-TO-DATE
> Task :androidApp:licensee UP-TO-DATE
> Task :desktopApp:jvmTestProcessResources UP-TO-DATE
> Task :desktopApp:jvmProcessResources UP-TO-DATE
> Task :desktopApp:processJvmTestResources SKIPPED
> Task :desktopApp:processJvmMainResources SKIPPED
> Task :shared:checkJvmTestComposeLibrariesCompatibility
> Task :shared:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :shared:generateResourceAccessorsForCommonTest SKIPPED
> Task :shared:kspAndroidMain UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :shared:extractAndroidMainAnnotations UP-TO-DATE
> Task :shared:kspKotlinJvm UP-TO-DATE
> Task :shared:generateResourceAccessorsForJvmTest SKIPPED
> Task :shared:jvmProcessResources UP-TO-DATE
> Task :shared:processJvmMainResources SKIPPED
> Task :shared:assembleJvmTestResources UP-TO-DATE
> Task :androidApp:mergeDebugResources UP-TO-DATE
> Task :shared:checkAndroidMainAarMetadata UP-TO-DATE
> Task :androidApp:checkDebugAarMetadata UP-TO-DATE
> Task :androidApp:processDebugNavigationResources UP-TO-DATE
> Task :androidApp:compileDebugNavigationResources UP-TO-DATE
> Task :androidApp:parseDebugLocalResources UP-TO-DATE
> Task :androidApp:generateDebugRFile UP-TO-DATE
> Task :shared:compileKotlinJvm UP-TO-DATE
> Task :shared:compileJvmMainJava NO-SOURCE
> Task :shared:jvmMainClasses UP-TO-DATE
> Task :shared:jvmJar UP-TO-DATE
> Task :shared:compileAndroidMain UP-TO-DATE
> Task :androidApp:processDebugMainManifest UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToRuntimeJar UP-TO-DATE
> Task :shared:compressAndroidMainJavaRes UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToCompileJar UP-TO-DATE
> Task :androidApp:processDebugManifest UP-TO-DATE
> Task :shared:createFullJarAndroidMain UP-TO-DATE
> Task :androidApp:processDebugManifestForPackage UP-TO-DATE
> Task :shared:mergeAndroidMainJavaResource UP-TO-DATE
> Task :shared:kspTestKotlinJvm UP-TO-DATE
> Task :shared:syncAndroidMainLibJars UP-TO-DATE
> Task :shared:jvmTestProcessResources UP-TO-DATE
> Task :shared:processJvmTestResources SKIPPED

> Task :desktopApp:licenseeJvm FAILED
WARNING: Allowed SPDX identifier 'BSD-2-Clause' is unused
WARNING: Allowed SPDX identifier 'BSD-3-Clause' is unused
WARNING: Allowed SPDX identifier 'ISC' is unused

com.itextpdf:bouncy-castle-connector:9.8.1
 - ERROR: Unknown license URL 'http://www.fsf.org/licensing/licenses/agpl-3.0.html' is NOT allowed
com.itextpdf:commons:9.8.1
 - ERROR: Unknown license URL 'http://www.fsf.org/licensing/licenses/agpl-3.0.html' is NOT allowed
com.itextpdf:io:9.8.1
 - ERROR: Unknown license URL 'http://www.fsf.org/licensing/licenses/agpl-3.0.html' is NOT allowed
com.itextpdf:kernel:9.8.1
 - ERROR: Unknown license URL 'http://www.fsf.org/licensing/licenses/agpl-3.0.html' is NOT allowed

> Task :shared:bundleAndroidMainLocalLintAar UP-TO-DATE
> Task :shared:compileTestKotlinJvm UP-TO-DATE
> Task :androidApp:compileDebugKotlin UP-TO-DATE

> Task :appNameScan
APP-NAME-SCAN: clean

> Task :androidApp:processDebugResources UP-TO-DATE

> Task :licenceHeaderScan
LICENCE-HEADER-SCAN: clean

> Task :desktopApp:compileKotlinJvm

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':desktopApp:licenseeJvm' (registered by plugin 'app.cash.licensee').
> Artifacts failed validation. See output above.

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights from a Build Scan (powered by Develocity).
> Get more help at https://help.gradle.org.

BUILD FAILED in 7s
60 actionable tasks: 10 executed, 50 up-to-date
Configuration cache entry stored.
```
exit=1

### (c) planted shared/zz-licence-probe.kt with a GPL-3.0-only SPDX line: scan must exit 1 and name the file
- utc: 2026-12-01T23:18:54Z
- git: 9bae894-dirty

$ bash scripts/licence-header-scan.sh

```text
shared/zz-licence-probe.kt:1:// SPDX-License-Identifier: GPL-3.0-only
LICENCE-HEADER-SCAN: FAIL copyleft licence text found above
```
exit=1

### (d) probe removed: scan on the clean tree exits 0
- utc: 2026-12-01T23:18:54Z
- git: 9bae894-dirty

$ bash scripts/licence-header-scan.sh

```text
LICENCE-HEADER-SCAN: clean
```
exit=0

### (e) Licensee tasks on both apps and the generated reports
- utc: 2026-12-01T23:18:55Z
- git: 9bae894-dirty

$ bash -c scripts/gw -q :androidApp:licensee :desktopApp:licensee && find androidApp/build/reports/licensee desktopApp/build/reports/licensee -name artifacts.json | LC_ALL=C sort

```text
androidApp/build/reports/licensee/androidDebug/artifacts.json
androidApp/build/reports/licensee/androidRelease/artifacts.json
desktopApp/build/reports/licensee/jvm/artifacts.json
```
exit=0

## Verdict basis

(a) exit=0, (b) exit=1 with `:desktopApp:licenseeJvm` rejecting `com.itextpdf:kernel:9.8.1` and its three com.itextpdf dependencies, (c) exit=1 naming `shared/zz-licence-probe.kt`, (d) exit=0 after the probe was deleted, (e) exit=0 with three `artifacts.json` reports. All five conditions in 01-11 Task 2 step 3 hold, so line 1 is GO.
