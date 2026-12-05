VERDICT: NO-GO — S1 anthropic-sdk-android (structured output throws NoSuchMethodError on ART); S2, S3 and S4 are GO

# G4 spikes (SC-4, D-23, D-24): S1 Anthropic SDK on Android, S2 FTS5 trigram on the device

Plan 01-13 writes S1 and S2 on the Galaxy Z Fold8 Ultra (SM-F976B, Android 17); 01-15 writes S3, S4 and line 1. Every block below was captured by `tools/evidence.sh`.

## S2 FTS5 trigram on the Fold

### FTS checks a-i on the Fold
- utc: 2026-12-02T06:57:52Z
- git: fabf1b1-dirty

$ scripts/gw :shared:connectedAndroidDeviceTest

```text
Calculating task graph as no cached configuration is available for tasks: :shared:connectedAndroidDeviceTest

> Configure project :shared
WARNING: The 'commonTest' source directory exists, but android host tests are not enabled. To enable android host tests, add `withHostTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.

> Task :shared:generateComposeResClass SKIPPED
> Task :shared:generateAndroidDeviceTestAssets UP-TO-DATE
> Task :shared:androidPreBuild UP-TO-DATE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:copyNonXmlValueResourcesForAndroidDeviceTest NO-SOURCE
> Task :shared:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :shared:preAndroidDeviceTestBuild UP-TO-DATE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:convertXmlValueResourcesForAndroidDeviceTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:generateAndroidMainEmptyResourceFiles UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForAndroidDeviceTest NO-SOURCE
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :shared:mergeAndroidMainJniLibFolders UP-TO-DATE
> Task :shared:writeAndroidMainAarMetadata UP-TO-DATE
> Task :shared:processAndroidMainManifest UP-TO-DATE
> Task :shared:copyAndroidDeviceTestComposeResourcesToAndroidAssets SKIPPED
> Task :shared:generateResourceAccessorsForAndroidDeviceTest SKIPPED
> Task :shared:generateResourceAccessorsForCommonTest SKIPPED
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :shared:compressAndroidDeviceTestJavaRes NO-SOURCE
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :shared:mergeAndroidMainNativeLibs NO-SOURCE
> Task :shared:copyAndroidMainJniLibsProjectOnly UP-TO-DATE
> Task :shared:processAndroidDeviceTestNavigationResources FROM-CACHE
> Task :shared:generateAndroidDeviceTestResources FROM-CACHE
> Task :shared:androidJar
> Task :shared:mapAndroidDeviceTestSourceSetPaths
> Task :shared:desugarAndroidDeviceTestFileDependencies FROM-CACHE
> Task :shared:validateSigningAndroidDeviceTest
> Task :shared:writeAndroidDeviceTestSigningConfigVersions
> Task :shared:mergeAndroidDeviceTestJniLibFolders
> Task :shared:compileAndroidDeviceTestNavigationResources FROM-CACHE
> Task :shared:kspAndroidMain UP-TO-DATE
> Task :shared:packageAndroidDeviceTestResources FROM-CACHE
> Task :shared:parseAndroidDeviceTestLocalResources FROM-CACHE
> Task :shared:compileAndroidMain UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToCompileJar UP-TO-DATE
> Task :shared:bundleLibRuntimeToDirAndroidMain UP-TO-DATE
> Task :shared:generateAndroidDeviceTestRFile FROM-CACHE
> Task :shared:compressAndroidMainJavaRes UP-TO-DATE
> Task :shared:mergeAndroidDeviceTestAssets
> Task :shared:compressAndroidDeviceTestAssets FROM-CACHE
> Task :shared:checkAndroidDeviceTestAarMetadata
> Task :shared:checkAndroidDeviceTestDuplicateClasses
> Task :shared:mergeAndroidDeviceTestNativeLibs
> Task :shared:mergeAndroidDeviceTestJavaResource

> Task :shared:stripAndroidDeviceTestDebugSymbols
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so, libsqliteJni.so. Run with --info option to learn more.

> Task :shared:mergeAndroidDeviceTestResources FROM-CACHE
> Task :shared:mergeAndroidDeviceTestManifest
> Task :shared:processAndroidDeviceTestManifest
> Task :shared:mergeExtDexAndroidDeviceTest FROM-CACHE
> Task :shared:processAndroidDeviceTestResources FROM-CACHE
> Task :shared:kspAndroidDeviceTest
> Task :shared:mergeLibDexAndroidDeviceTest
> Task :shared:compileAndroidDeviceTest
> Task :shared:dexBuilderAndroidDeviceTest FROM-CACHE
> Task :shared:mergeProjectDexAndroidDeviceTest FROM-CACHE
> Task :shared:packageAndroidDeviceTest
> Task :shared:createAndroidDeviceTestApkListingFileRedirect

> Task :shared:connectedAndroidDeviceTest
Running tests on devices: SM-F976B - 17

BUILD SUCCESSFUL in 9s
44 actionable tasks: 20 executed, 13 from cache, 11 up-to-date
Configuration cache entry stored.
```
exit=0

### FTS-FACT lines from the Fold run (on Android, println goes to logcat, not the XML)
- utc: 2026-12-02T06:58:06Z
- git: fabf1b1-dirty

$ bash -c /opt/homebrew/share/android-commandlinetools/platform-tools/adb logcat -d | grep "FTS-FACT"

```text
12-02 12:27:51.053  3058  3103 I System.out: FTS-FACT h: MATCH 'mera' -> rows=[4] (row 3 Devanagari मेरा not hit)
12-02 12:27:51.062  3058  3103 I System.out: FTS-FACT i: sqlite_version=3.50.1; compile_options has ENABLE_FTS5 (52 options)
12-02 12:27:51.092  3058  3103 I System.out: FTS-FACT f: MATCH 'हो' (2 codepoints) -> rows=[]
12-02 12:27:51.099  3058  3103 I System.out: FTS-FACT g: LIKE '%है%' -> rows=[3] count=1; EXPLAIN QUERY PLAN=[SCAN SpikeSegmentFts VIRTUAL TABLE INDEX 64:L0]
```
exit=0

### TrigramDeviceTest totals on the Fold (checks a-i, same TrigramChecks body as JVM)
- utc: 2026-12-02T06:58:07Z
- git: fabf1b1-dirty

$ grep -o <testsuite [^>]*> shared/build/outputs/androidTest-results/connected/androidMain/TEST-SM-F976B - 17.xml

```text
<testsuite name="com.markxailabs.markora.spike.TrigramDeviceTest" tests="9" failures="0" errors="0" skipped="0" time="0.058" timestamp="2026-12-02T06:57:51" hostname="localhost">
```
exit=0

SPIKE S2 fts5-trigram: GO — checks a-e and i pass on the JVM (raw/S-fts-jvm.md, 9/9) and on the Fold8 (TrigramDeviceTest 9/9, 0 failures); same bundled SQLite 3.50.1 with ENABLE_FTS5 on both; the f-h limits match on both platforms (f `हो` -> [], g LIKE fallback -> [3], h `mera` -> [4] only)

## S1 Anthropic SDK on the Fold

### Anthropic SDK on the Fold
- utc: 2026-12-02T06:58:26Z
- git: fabf1b1-dirty

$ scripts/run-sdk-spike.sh

```text
Calculating task graph as no cached configuration is available for tasks: :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest

> Configure project :shared
WARNING: The 'commonTest' source directory exists, but android host tests are not enabled. To enable android host tests, add `withHostTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.

> Task :shared:androidPreBuild UP-TO-DATE
> Task :androidApp:preBuild UP-TO-DATE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :androidApp:generateDebugAssets UP-TO-DATE
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestAssets UP-TO-DATE
> Task :shared:generateComposeResClass SKIPPED
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:generateAndroidMainEmptyResourceFiles UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :androidApp:preDebugAndroidTestBuild SKIPPED
> Task :shared:processAndroidMainManifest UP-TO-DATE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :androidApp:javaPreCompileDebug UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :shared:writeAndroidMainAarMetadata UP-TO-DATE
> Task :androidApp:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :androidApp:generateDebugGlobalSynthetics UP-TO-DATE
> Task :androidApp:mapDebugSourceSetPaths UP-TO-DATE
> Task :androidApp:generateDebugResources UP-TO-DATE
> Task :androidApp:extractDeepLinksDebug UP-TO-DATE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :androidApp:desugarDebugFileDependencies UP-TO-DATE
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :androidApp:mergeDebugJniLibFolders UP-TO-DATE
> Task :shared:mergeAndroidMainJniLibFolders UP-TO-DATE
> Task :androidApp:validateSigningDebug UP-TO-DATE
> Task :androidApp:writeDebugAppMetadata UP-TO-DATE
> Task :androidApp:writeDebugSigningConfigVersions UP-TO-DATE
> Task :androidApp:createDebugCompatibleScreenManifests UP-TO-DATE
> Task :shared:mergeAndroidMainNativeLibs NO-SOURCE
> Task :androidApp:packageDebugResources UP-TO-DATE
> Task :androidApp:mergeDebugAssets UP-TO-DATE
> Task :shared:copyAndroidMainJniLibsProjectOnly UP-TO-DATE
> Task :androidApp:processDebugNavigationResources UP-TO-DATE
> Task :androidApp:checkDebugDuplicateClasses UP-TO-DATE
> Task :androidApp:compressDebugAssets UP-TO-DATE
> Task :androidApp:checkDebugAarMetadata UP-TO-DATE
> Task :androidApp:parseDebugLocalResources UP-TO-DATE
> Task :androidApp:compileDebugNavigationResources UP-TO-DATE
> Task :shared:kspAndroidMain UP-TO-DATE
> Task :androidApp:generateDebugRFile UP-TO-DATE
> Task :androidApp:mergeDebugResources UP-TO-DATE
> Task :androidApp:mergeDebugNativeLibs UP-TO-DATE
> Task :androidApp:processDebugMainManifest UP-TO-DATE
> Task :androidApp:mergeExtDexDebug UP-TO-DATE
> Task :androidApp:stripDebugDebugSymbols UP-TO-DATE
> Task :androidApp:processDebugManifest UP-TO-DATE
> Task :androidApp:processDebugManifestForPackage UP-TO-DATE
> Task :androidApp:validateSigningDebugAndroidTest
> Task :androidApp:mapDebugAndroidTestSourceSetPaths
> Task :androidApp:generateDebugAndroidTestGlobalSynthetics FROM-CACHE
> Task :androidApp:processDebugAndroidTestNavigationResources
> Task :shared:compileAndroidMain UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestJniLibFolders
> Task :shared:bundleAndroidMainClassesToCompileJar UP-TO-DATE
> Task :shared:bundleLibRuntimeToDirAndroidMain UP-TO-DATE
> Task :shared:compressAndroidMainJavaRes UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestResources FROM-CACHE
> Task :androidApp:writeDebugAndroidTestSigningConfigVersions
> Task :androidApp:javaPreCompileDebugAndroidTest FROM-CACHE
> Task :androidApp:desugarDebugAndroidTestFileDependencies FROM-CACHE
> Task :androidApp:checkDebugAndroidTestAarMetadata
> Task :androidApp:mergeLibDexDebug UP-TO-DATE
> Task :androidApp:compileDebugAndroidTestNavigationResources FROM-CACHE
> Task :androidApp:compileDebugKotlin UP-TO-DATE
> Task :androidApp:compileDebugJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugJavaRes UP-TO-DATE
> Task :androidApp:processDebugResources UP-TO-DATE
> Task :androidApp:packageDebugAndroidTestResources FROM-CACHE
> Task :androidApp:mergeDebugAndroidTestAssets
> Task :androidApp:dexBuilderDebug UP-TO-DATE
> Task :androidApp:mergeProjectDexDebug UP-TO-DATE
> Task :androidApp:parseDebugAndroidTestLocalResources FROM-CACHE
> Task :androidApp:mergeDebugJavaResource UP-TO-DATE
> Task :androidApp:packageDebug UP-TO-DATE
> Task :androidApp:compressDebugAndroidTestAssets FROM-CACHE
> Task :androidApp:assembleDebug UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestResources FROM-CACHE
> Task :androidApp:createDebugApkListingFileRedirect UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestRFile FROM-CACHE
> Task :androidApp:bundleDebugClassesToCompileJar
> Task :androidApp:mergeDebugAndroidTestManifest
> Task :androidApp:processDebugAndroidTestManifest
> Task :androidApp:mergeDebugAndroidTestNativeLibs NO-SOURCE
> Task :androidApp:processDebugAndroidTestResources FROM-CACHE
> Task :androidApp:stripDebugAndroidTestDebugSymbols NO-SOURCE
> Task :androidApp:checkDebugAndroidTestDuplicateClasses
> Task :androidApp:mergeLibDexDebugAndroidTest FROM-CACHE
> Task :androidApp:mergeExtDexDebugAndroidTest FROM-CACHE
> Task :androidApp:compileDebugAndroidTestKotlin
> Task :androidApp:compileDebugAndroidTestJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugAndroidTestJavaRes FROM-CACHE
> Task :androidApp:dexBuilderDebugAndroidTest FROM-CACHE
> Task :androidApp:mergeProjectDexDebugAndroidTest FROM-CACHE
> Task :androidApp:mergeDebugAndroidTestJavaResource
> Task :androidApp:packageDebugAndroidTest
> Task :androidApp:assembleDebugAndroidTest
> Task :androidApp:createDebugAndroidTestApkListingFileRedirect

BUILD SUCCESSFUL in 1s
79 actionable tasks: 16 executed, 16 from cache, 47 up-to-date
Configuration cache entry stored.
Performing Streamed Install
Success
Performing Streamed Install
Success
RUNNER: com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=opusSmoke
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=opusSmoke
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=okhttpIs5
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=okhttpIs5
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=structuredOutputParses
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=structuredOutputParses
INSTRUMENTATION_STATUS_CODE: -2
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=cacheReadOnSecondCall
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=cacheReadOnSecondCall
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=streamingArrivesInPieces
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=streamingArrivesInPieces
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_RESULT: stream=
FAILURES!!!
Tests run: 5,  Failures: 1
INSTRUMENTATION_CODE: -1
12-02 12:28:23.999  3509  3537 I markora : SPIKE opusSmoke PASS in=22 out=33 cache_write=0 cache_read=0
12-02 12:28:24.001  3509  3537 I markora : SPIKE okhttpIs5 PASS okhttp=5.5.1
12-02 12:28:24.019  3509  3537 I markora : SPIKE structuredOutputParses FAIL NoSuchMethodError
12-02 12:28:25.572  3509  3537 I markora : SPIKE cacheReadOnSecondCall PASS first[in=15 out=4 cache_write=11603 cache_read=0] second[in=15 out=4 cache_write=0 cache_read=11603]
12-02 12:28:26.602  3509  3537 I markora : SPIKE streamingArrivesInPieces PASS deltas=8 in=23 out=61 cache_write=0 cache_read=0
KEY-PREFIX-IN-LOGCAT: 1
SPIKE-RESULT: FAIL (instrumentation reported a failure)
```
exit=1

Run 1 findings (S1 verdict held for a decision; see 01-13-SUMMARY):
- `structuredOutputParses` FAIL: `java.lang.NoSuchMethodError: No virtual method getAnnotatedReturnType()Ljava/lang/reflect/AnnotatedType; in class Ljava/lang/reflect/Method` at `com.github.victools.jsonschema.generator.MethodScope.getAnnotation(MethodScope.java:181)`. The SDK's class-derived JSON-schema path (victools jsonschema-generator plus its Jackson module) calls a JDK reflection method that Android's runtime does not have. The other four tests passed on the device: streaming (8 deltas), `cache_read_input_tokens` 11603 on the second call, Opus smoke, OkHttp 5.5.1.
- `KEY-PREFIX-IN-LOGCAT: 1`: the device's `adbd` logs every shell service command line (`adbd service requested 'shell,v2,…,raw:am instrument … -e anthropicKey <value> …'`), so the C-04 key-passing mechanism (`am instrument -e anthropicKey`) writes the full key into the device log. Located with a redacting script (key never printed). All device log buffers were cleared at once (`adb logcat -b all -c`); the recheck found 0 prefix hits and 0 full-key hits.

The `KEY-PREFIX-IN-LOGCAT: 1` in the run-1 block above is that leak: kept as evidence, now fixed. The key no longer goes in any argv. `scripts/run-sdk-spike.sh` writes it over stdin into the app's private `files/spike-key`; the test deletes it on read, and an EXIT trap deletes it too. The leak check now counts the first 12 and last 12 characters across `logcat -b all` and the instrumentation output (C-04 and D-23 amended). The stdin path was proven with a dummy value, not the key: 26/26 bytes arrived, the file was mode 600, and it was gone after `rm`. The leaked key is being revoked by the operator, so the post-fix leak-check run uses the new key.

SPIKE S1 anthropic-sdk-android: NO-GO — structured output (outputConfig(Class)) throws NoSuchMethodError getAnnotatedReturnType on ART; 4/5 pass

- Passed on the Fold8 (run 1): streaming arrives in pieces (8 deltas); prompt cache (second call `cache_read` 11,603 tokens); `claude-opus-5-5` smoke call; OkHttp resolved to 5.5.1 alongside Ktor.
- Phase 4 path (D-23 fallback, 01-13-PLAN Task 3 step 4): a thin Ktor Messages client on both platforms, with hand-written JSON schemas parsed by kotlinx.serialization.
- Finding, not the Phase 4 path: SDK 3.16.0 also has a raw-schema API (`OutputConfig.Builder.format(JsonOutputFormat)`, `JsonOutputFormat.Schema.Builder.putAdditionalProperty`, seen in `javap`). It is untested on the device. No sixth test was added or run, and the failing test was left unchanged.
- R8/minify: not exercised in Phase 1 (no release build) — finding for the first release build (D-23)

### Anthropic SDK on the Fold (run 2, stdin key delivery)
- utc: 2026-12-02T07:25:25Z
- git: a7f7655

$ scripts/run-sdk-spike.sh

```text
MISSING: exactly one adb device (found 0)
```
exit=1

### Anthropic SDK on the Fold (run 2, stdin key delivery)
- utc: 2026-12-02T07:32:01Z
- git: a7f7655-dirty

$ scripts/run-sdk-spike.sh

```text
Reusing configuration cache.
> Task :androidApp:preBuild UP-TO-DATE
> Task :shared:generateComposeResClass SKIPPED
> Task :shared:androidPreBuild UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestAssets UP-TO-DATE
> Task :androidApp:generateDebugAssets UP-TO-DATE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :androidApp:preDebugAndroidTestBuild SKIPPED
> Task :shared:preAndroidMainBuild UP-TO-DATE
> Task :androidApp:preDebugBuild UP-TO-DATE
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:convertXmlValueResourcesForAndroidMain NO-SOURCE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :androidApp:generateDebugAndroidTestResources UP-TO-DATE
> Task :androidApp:javaPreCompileDebugAndroidTest UP-TO-DATE
> Task :androidApp:processDebugAndroidTestNavigationResources UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestGlobalSynthetics UP-TO-DATE
> Task :androidApp:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :androidApp:generateDebugResources UP-TO-DATE
> Task :androidApp:javaPreCompileDebug UP-TO-DATE
> Task :shared:generateAndroidMainEmptyResourceFiles UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForAndroidMain NO-SOURCE
> Task :shared:writeAndroidMainAarMetadata UP-TO-DATE
> Task :androidApp:desugarDebugFileDependencies UP-TO-DATE
> Task :shared:generateResourceAccessorsForAndroidMain SKIPPED
> Task :androidApp:generateDebugGlobalSynthetics UP-TO-DATE
> Task :androidApp:extractDeepLinksDebug UP-TO-DATE
> Task :androidApp:createDebugCompatibleScreenManifests UP-TO-DATE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :androidApp:mapDebugSourceSetPaths UP-TO-DATE
> Task :androidApp:writeDebugAppMetadata UP-TO-DATE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :shared:generateActualResourceCollectorsForAndroidMain SKIPPED
> Task :androidApp:mergeDebugJniLibFolders UP-TO-DATE
> Task :androidApp:writeDebugSigningConfigVersions UP-TO-DATE
> Task :shared:processAndroidMainManifest UP-TO-DATE
> Task :androidApp:validateSigningDebug UP-TO-DATE
> Task :shared:mergeAndroidMainJniLibFolders UP-TO-DATE
> Task :androidApp:packageDebugResources UP-TO-DATE
> Task :androidApp:mapDebugAndroidTestSourceSetPaths UP-TO-DATE
> Task :androidApp:desugarDebugAndroidTestFileDependencies UP-TO-DATE
> Task :shared:mergeAndroidMainNativeLibs NO-SOURCE
> Task :androidApp:packageDebugAndroidTestResources UP-TO-DATE
> Task :androidApp:compileDebugAndroidTestNavigationResources UP-TO-DATE
> Task :shared:copyAndroidMainJniLibsProjectOnly UP-TO-DATE
> Task :androidApp:parseDebugAndroidTestLocalResources UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestJniLibFolders UP-TO-DATE
> Task :androidApp:checkDebugDuplicateClasses UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestResources UP-TO-DATE
> Task :androidApp:mergeDebugAssets UP-TO-DATE
> Task :androidApp:generateDebugAndroidTestRFile UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestAssets UP-TO-DATE
> Task :androidApp:validateSigningDebugAndroidTest UP-TO-DATE
> Task :androidApp:writeDebugAndroidTestSigningConfigVersions UP-TO-DATE
> Task :androidApp:checkDebugAndroidTestDuplicateClasses UP-TO-DATE
> Task :androidApp:compressDebugAndroidTestAssets UP-TO-DATE
> Task :androidApp:compressDebugAssets UP-TO-DATE
> Task :androidApp:processDebugNavigationResources UP-TO-DATE
> Task :androidApp:compileDebugNavigationResources UP-TO-DATE
> Task :androidApp:parseDebugLocalResources UP-TO-DATE
> Task :androidApp:checkDebugAarMetadata UP-TO-DATE
> Task :androidApp:checkDebugAndroidTestAarMetadata UP-TO-DATE
> Task :androidApp:generateDebugRFile UP-TO-DATE
> Task :shared:kspAndroidMain UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestManifest UP-TO-DATE
> Task :androidApp:processDebugAndroidTestManifest UP-TO-DATE
> Task :androidApp:mergeDebugNativeLibs UP-TO-DATE
> Task :androidApp:processDebugMainManifest UP-TO-DATE
> Task :androidApp:stripDebugDebugSymbols UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestNativeLibs NO-SOURCE
> Task :androidApp:processDebugManifest UP-TO-DATE
> Task :androidApp:mergeExtDexDebugAndroidTest UP-TO-DATE
> Task :androidApp:stripDebugAndroidTestDebugSymbols NO-SOURCE
> Task :androidApp:processDebugManifestForPackage UP-TO-DATE
> Task :androidApp:mergeDebugResources UP-TO-DATE
> Task :shared:compileAndroidMain UP-TO-DATE
> Task :shared:bundleAndroidMainClassesToCompileJar UP-TO-DATE
> Task :shared:compressAndroidMainJavaRes UP-TO-DATE
> Task :shared:bundleLibRuntimeToDirAndroidMain UP-TO-DATE
> Task :androidApp:mergeLibDexDebugAndroidTest UP-TO-DATE
> Task :androidApp:processDebugAndroidTestResources UP-TO-DATE
> Task :androidApp:mergeLibDexDebug UP-TO-DATE
> Task :androidApp:processDebugResources UP-TO-DATE
> Task :androidApp:compileDebugKotlin UP-TO-DATE
> Task :androidApp:compileDebugJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugJavaRes UP-TO-DATE
> Task :androidApp:bundleDebugClassesToCompileJar UP-TO-DATE
> Task :androidApp:mergeDebugJavaResource UP-TO-DATE
> Task :androidApp:dexBuilderDebug UP-TO-DATE
> Task :androidApp:mergeProjectDexDebug UP-TO-DATE
> Task :androidApp:compileDebugAndroidTestKotlin UP-TO-DATE
> Task :androidApp:compileDebugAndroidTestJavaWithJavac NO-SOURCE
> Task :androidApp:compressDebugAndroidTestJavaRes UP-TO-DATE
> Task :androidApp:mergeDebugAndroidTestJavaResource UP-TO-DATE
> Task :androidApp:dexBuilderDebugAndroidTest UP-TO-DATE
> Task :androidApp:mergeProjectDexDebugAndroidTest UP-TO-DATE
> Task :androidApp:packageDebugAndroidTest UP-TO-DATE
> Task :androidApp:assembleDebugAndroidTest UP-TO-DATE
> Task :androidApp:createDebugAndroidTestApkListingFileRedirect UP-TO-DATE
> Task :androidApp:mergeExtDexDebug UP-TO-DATE
> Task :androidApp:packageDebug UP-TO-DATE
> Task :androidApp:assembleDebug UP-TO-DATE
> Task :androidApp:createDebugApkListingFileRedirect UP-TO-DATE

BUILD SUCCESSFUL in 453ms
79 actionable tasks: 1 executed, 78 up-to-date
Configuration cache entry reused.
Performing Streamed Install
Success
Performing Streamed Install
Success
RUNNER: com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=opusSmoke
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=opusSmoke
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=okhttpIs5
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=okhttpIs5
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=structuredOutputParses
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=structuredOutputParses
INSTRUMENTATION_STATUS_CODE: -2
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=cacheReadOnSecondCall
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=cacheReadOnSecondCall
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=streamingArrivesInPieces
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
INSTRUMENTATION_STATUS: test=streamingArrivesInPieces
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_RESULT: stream=
FAILURES!!!
Tests run: 5,  Failures: 1
INSTRUMENTATION_CODE: -1
12-02 13:01:59.380 10127 10156 I markora : SPIKE opusSmoke PASS in=22 out=28 cache_write=0 cache_read=0
12-02 13:01:59.382 10127 10156 I markora : SPIKE okhttpIs5 PASS okhttp=5.5.1
12-02 13:01:59.408 10127 10156 I markora : SPIKE structuredOutputParses FAIL NoSuchMethodError
12-02 13:02:00.850 10127 10156 I markora : SPIKE cacheReadOnSecondCall PASS first[in=15 out=4 cache_write=11603 cache_read=0] second[in=15 out=4 cache_write=0 cache_read=11603]
12-02 13:02:01.718 10127 10156 I markora : SPIKE streamingArrivesInPieces PASS deltas=8 in=23 out=61 cache_write=0 cache_read=0
KEY-PREFIX-IN-LOGCAT: 0
SPIKE-RESULT: FAIL (instrumentation reported a failure)
```
exit=1

Run 2 (rotated key, stdin delivery): the first run-2 block above exited 1 at `MISSING: exactly one adb device (found 0)`, before any Keychain read, because the Fold was unplugged. The second run-2 block reproduced run 1. `structuredOutputParses` failed with NoSuchMethodError, and streaming (8 deltas), cache read (11,603 tokens), the Opus smoke call and OkHttp 5.5.1 passed, so S1 stays NO-GO as written above. `KEY-PREFIX-IN-LOGCAT: 0`. Independent checks after the run: `files/spike-key` is absent on the device, and a redacting count found 0 prefix hits and 0 full-key hits in logcat.


## S3 Opus player on the real Plaud file (01-15)

### ffprobe on the G1 Plaud file (recording[1], sha256 bd30a66e545a...)
- utc: 2026-12-02T07:51:05Z
- git: 0cb647d-dirty

$ ffprobe -v error -show_entries stream=codec_name:format=format_name,duration -of default=nw=1 ~/Markora-private/phase1/ingest/bd30a66e545a.ogg

```text
codec_name=opus
codec_name=unknown
format_name=ogg
duration=3399.500000
```
exit=0

### opusCheck on the real G1 Plaud file (57 min Ogg/Opus, speed 1.5, no playback)
- utc: 2026-12-02T07:51:14Z
- git: 0cb647d-dirty

$ scripts/gw :desktopApp:opusCheck -Pfile=~/Markora-private/phase1/ingest/bd30a66e545a.ogg -Pspeed=1.5 -q

```text
OPUS-CHECK file_sha256=bd30a66e545a51e74373f17f0ff4ee357bc3282113e4ddea2108e388d58c71f2 codec_ok=true decoded_s=3399.480 ffprobe_s=3399.500 delta_s=-0.020
OPUS-SEEK target=0.000 got=0.000 err_ms=0.000 took_ms=0.926
OPUS-SEEK target=1.500 got=1.500 err_ms=0.000 took_ms=0.554
OPUS-SEEK target=339.961 got=339.961 err_ms=0.000 took_ms=0.467
OPUS-SEEK target=850.240 got=850.240 err_ms=0.000 took_ms=0.409
OPUS-SEEK target=1132.027 got=1132.027 err_ms=0.007 took_ms=0.515
OPUS-SEEK target=1699.761 got=1699.761 err_ms=0.000 took_ms=0.359
OPUS-SEEK target=2244.157 got=2244.157 err_ms=0.008 took_ms=0.300
OPUS-SEEK target=3060.309 got=3060.309 err_ms=0.000 took_ms=0.298
OPUS-SEEK target=3397.480 got=3397.480 err_ms=0.000 took_ms=0.241
OPUS-SEEK target=3398.480 got=3398.480 err_ms=0.000 took_ms=0.277
OPUS-SPEED speed=1.5 freq_hz=n/a samples_ratio=0.6666
OPUS-THROUGHPUT x_realtime=499.977
```
exit=0


## S4 import pre-flight staged (01-15 Task 1)

### generate the 20 s synthetic MP3 (330 Hz sine, 64 kb/s)
- utc: 2026-12-02T07:51:21Z
- git: 0cb647d-dirty

$ ffmpeg -nostdin -hide_banner -loglevel error -y -f lavfi -i sine=frequency=330:duration=20 -c:a libmp3lame -b:a 64k ~/Markora-private/phase1/import/synthetic.mp3

```text
```
exit=0

### Mac sha256 of synthetic.mp3
- utc: 2026-12-02T07:51:21Z
- git: 0cb647d-dirty

$ shasum -a 256 ~/Markora-private/phase1/import/synthetic.mp3

```text
ec458957b5eebae486550409ef58cbb80716667871ffee0f98b186880cc6c1ff  ~/Markora-private/phase1/import/synthetic.mp3
```
exit=0

### push synthetic.mp3 to the Fold's Download folder
- utc: 2026-12-02T07:51:22Z
- git: 0cb647d-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb push ~/Markora-private/phase1/import/synthetic.mp3 /sdcard/Download/markora-synthetic.mp3

```text
~/Markora-private/phase1/import/synthetic.mp3: 1 file pushed, 0 skipped. 138.8 MB/s (160539 bytes in 0.001s)
```
exit=0

### on-device sha256 of markora-synthetic.mp3 (stdin, no name in output)
- utc: 2026-12-02T07:51:22Z
- git: 0cb647d-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell sha256sum < /sdcard/Download/markora-synthetic.mp3

```text
ec458957b5eebae486550409ef58cbb80716667871ffee0f98b186880cc6c1ff  -
```
exit=0


## S4 import on both platforms (01-15 Task 3)

### Android IMPORT_OK lines from logcat (operator shares: direct Plaud-app share, markora-synthetic.mp3 and markora-plaud.mp3 from My Files)
- utc: 2026-12-05T08:27:06Z
- git: 9c3bc95-dirty

$ bash -c set -o pipefail; "$ADB" logcat -d -s markora:I | grep IMPORT_OK | sed -E "s/^.* I markora[^:]*: //"

```text
IMPORT_OK mime=audio/mpeg bytes=511388 sha256=a8f72b832276833b95d28b930fdb9484a6805b18730201800fca4206ef4d4dae
IMPORT_OK mime=audio/mpeg bytes=160539 sha256=ec458957b5eebae486550409ef58cbb80716667871ffee0f98b186880cc6c1ff
IMPORT_OK mime=audio/mpeg bytes=519632 sha256=f75b65903a785584f4a804bea9c9ef26affbca786ea8b6eb60d7f8c68971b4e2
```
exit=0

### on-device sha256 of markora-synthetic.mp3
- utc: 2026-12-05T08:27:06Z
- git: 9c3bc95-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell sha256sum < /sdcard/Download/markora-synthetic.mp3

```text
ec458957b5eebae486550409ef58cbb80716667871ffee0f98b186880cc6c1ff  -
```
exit=0

### which file the plan's newest-non-synthetic selector picks in /sdcard/Download (staged neutral name)
- utc: 2026-12-05T08:27:06Z
- git: 9c3bc95-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell ls -t /sdcard/Download/*.mp3 | grep -v markora-synthetic | head -n 1

```text
/sdcard/Download/markora-plaud.mp3
```
exit=0

### on-device sha256 of the newest non-synthetic MP3 in /sdcard/Download (plan step 1 command)
- utc: 2026-12-05T08:27:07Z
- git: 9c3bc95-dirty

$ /opt/homebrew/share/android-commandlinetools/platform-tools/adb shell f=$(ls -t /sdcard/Download/*.mp3 | grep -v markora-synthetic | head -n 1); sha256sum < "$f"

```text
f75b65903a785584f4a804bea9c9ef26affbca786ea8b6eb60d7f8c68971b4e2  -
```
exit=0

### Mac desktop IMPORT_OK lines from desktop-run.log (operator drops of plaud-export.mp3 and synthetic.mp3)
- utc: 2026-12-05T08:27:07Z
- git: 9c3bc95-dirty

$ bash -c set -o pipefail; grep IMPORT_OK ~/Markora-private/phase1/import/desktop-run.log

```text
markora IMPORT_OK mime=audio/mpeg bytes=519632 sha256=f75b65903a785584f4a804bea9c9ef26affbca786ea8b6eb60d7f8c68971b4e2
markora IMPORT_OK mime=audio/mpeg bytes=160539 sha256=ec458957b5eebae486550409ef58cbb80716667871ffee0f98b186880cc6c1ff
```
exit=0

### Mac sha256 of plaud-export.mp3 (stdin)
- utc: 2026-12-05T08:27:07Z
- git: 9c3bc95-dirty

$ bash -c shasum -a 256 < ~/Markora-private/phase1/import/plaud-export.mp3

```text
f75b65903a785584f4a804bea9c9ef26affbca786ea8b6eb60d7f8c68971b4e2  -
```
exit=0

### Mac sha256 of synthetic.mp3 (stdin)
- utc: 2026-12-05T08:27:07Z
- git: 9c3bc95-dirty

$ bash -c shasum -a 256 < ~/Markora-private/phase1/import/synthetic.mp3

```text
ec458957b5eebae486550409ef58cbb80716667871ffee0f98b186880cc6c1ff  -
```
exit=0

### ffprobe of plaud-export.mp3 (format and duration only; no tags)
- utc: 2026-12-05T08:27:07Z
- git: 9c3bc95-dirty

$ ffprobe -v error -show_entries stream=codec_name:format=format_name,duration -of default=nw=1 ~/Markora-private/phase1/import/plaud-export.mp3

```text
codec_name=mp3
format_name=mp3
duration=73.080000
```
exit=0


### Direct Plaud-app share: stored copy checked (deviation, see below)

### pull the app's stored copy of the direct Plaud-app share (named by its sha256) to private storage
- utc: 2026-12-05T08:27:13Z
- git: 9c3bc95-dirty

$ bash -c set -o pipefail; "$ADB" exec-out run-as com.markxailabs.markora cat files/import/a8f72b832276833b95d28b930fdb9484a6805b18730201800fca4206ef4d4dae.mp3 > ~/Markora-private/phase1/import/direct-share-stored.mp3 && wc -c < ~/Markora-private/phase1/import/direct-share-stored.mp3

```text
  511388
```
exit=0

### Mac sha256 of that stored copy (stdin)
- utc: 2026-12-05T08:27:13Z
- git: 9c3bc95-dirty

$ bash -c shasum -a 256 < ~/Markora-private/phase1/import/direct-share-stored.mp3

```text
a8f72b832276833b95d28b930fdb9484a6805b18730201800fca4206ef4d4dae  -
```
exit=0

### ffprobe of the stored direct-share copy (format and duration only; no tags)
- utc: 2026-12-05T08:27:13Z
- git: 9c3bc95-dirty

$ ffprobe -v error -show_entries stream=codec_name:format=format_name,duration -of default=nw=1 ~/Markora-private/phase1/import/direct-share-stored.mp3

```text
codec_name=mp3
format_name=mp3
duration=73.080000
```
exit=0


## S3 and S4 verdicts (01-15)

Deviation (operator's Plaud app, council log 2026-12-05T08:20Z, inline tier): the Plaud app has no "save to phone" option, its shared export stays in its private storage, and two exports of one recording are not byte-identical (519,632 B and 511,388 B). The plan's "export again and compare" therefore has no independent source copy for the direct share. The source for the byte-exact plaud checks is a real Plaud-produced MP3 from the Plaud app's external cache (mp3, 73.08 s, sha256 f75b6590...), staged on the Mac as plaud-export.mp3 and on the phone as Download/markora-plaud.mp3 (the plan's newest-non-synthetic selector picks it, captured above) and shared to the app from My Files. The direct Plaud-app share is recorded on its own line: it proves the share sheet reaches the app and the MIME Plaud sends; its stored copy is a complete 73.08 s MP3 whose sha256 equals the IMPORT_OK line, but no source hash exists, so it is never counted as sha_match=yes.

IMPORT-CHECK android synthetic sha_match=yes mime=audio/mpeg
IMPORT-CHECK android plaud sha_match=yes mime=audio/mpeg
IMPORT-CHECK desktop synthetic sha_match=yes mime=audio/mpeg
IMPORT-CHECK desktop plaud sha_match=yes mime=audio/mpeg
IMPORT-CHECK android plaud-app-direct-share sha_match=unverifiable mime=audio/mpeg — reached the app via the Plaud share sheet; 511388 B, sha256 a8f72b83... equals the app's stored copy (mp3, 73.08 s); no independent source copy exists (deviation above)

ATTESTED ear_check_1_5x: ok — operator, 2026-12-05, 30 s of the G1 Plaud Opus file at 1.5x through SourceDataLine: speech clear, pitch normal, no stutter
MEASUREMENT UNAVAILABLE — OPUS-PLAY underruns count: the operator's -Pplay=true run output was not captured; live playback rests on the attested ear check plus the 499.977x throughput proxy

SPIKE S3 opus-player: GO — synthetic GO (raw/S-opus-synthetic.md); real G1 Plaud Ogg/Opus file (3399.5 s, sha256 matches G1) decodes to the end (delta -0.020 s), 10 seeks within 0.008 ms of target in under 1 ms (D-25: ±60 ms, <300 ms), 1.5x samples_ratio 0.6666, 499.977x real time (>= 2x); operator ear check at 1.5x ok
SPIKE S4 import: GO — all four IMPORT-CHECK lines sha_match=yes (synthetic and a real Plaud-produced MP3, Android share from My Files and Mac drag); the Plaud app's own share reaches the app with mime=audio/mpeg (its source hash unverifiable, see deviation)
