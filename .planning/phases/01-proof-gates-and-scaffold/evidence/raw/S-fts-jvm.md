SPIKE S2 fts5-trigram (jvm): GO — checks a-e and i pass on BundledSQLiteDriver (SQLite 3.50.1, ENABLE_FTS5); limits f-h pinned as tests (9/9, 0 failures)

### FTS trigram checks a-i on JVM
- utc: 2026-12-01T22:48:06Z
- git: d76f9d0

$ scripts/gw :shared:jvmTest --rerun --tests *TrigramJvmTest*

```text
Calculating task graph as no cached configuration is available for tasks: :shared:jvmTest --rerun --tests *TrigramJvmTest*

> Configure project :shared
WARNING: The 'commonTest' source directory exists, but android host tests are not enabled. To enable android host tests, add `withHostTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.
WARNING: The 'androidDeviceTest' source directory exists, but android device tests are not enabled. To enable android device tests, add `withDeviceTest {}` to your android target configuration in the Gradle build file.
Add android.sync.suppressAgpWarnings=GENERIC to the gradle.properties file to suppress this warning.

> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:generateComposeResClass SKIPPED
> Task :shared:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:checkJvmTestComposeLibrariesCompatibility
> Task :shared:checkJvmMainComposeLibrariesCompatibility
> Task :shared:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :shared:generateResourceAccessorsForJvmTest SKIPPED
> Task :shared:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :shared:generateResourceAccessorsForJvmMain SKIPPED
> Task :shared:generateResourceAccessorsForCommonTest SKIPPED
> Task :shared:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :shared:assembleJvmTestResources UP-TO-DATE
> Task :shared:assembleJvmMainResources UP-TO-DATE
> Task :shared:kspKotlinJvm UP-TO-DATE
> Task :shared:jvmProcessResources UP-TO-DATE
> Task :shared:processJvmMainResources SKIPPED
> Task :shared:compileKotlinJvm UP-TO-DATE
> Task :shared:compileJvmMainJava NO-SOURCE
> Task :shared:jvmMainClasses UP-TO-DATE
> Task :shared:jvmJar UP-TO-DATE
> Task :shared:kspTestKotlinJvm UP-TO-DATE
> Task :shared:jvmTestProcessResources UP-TO-DATE
> Task :shared:processJvmTestResources SKIPPED
> Task :shared:compileTestKotlinJvm UP-TO-DATE
> Task :shared:compileJvmTestJava NO-SOURCE
> Task :shared:jvmTestClasses UP-TO-DATE
> Task :shared:jvmTest

BUILD SUCCESSFUL in 754ms
14 actionable tasks: 4 executed, 10 up-to-date
Configuration cache entry stored.
```
exit=0

### FTS facts from the JUnit report
- utc: 2026-12-01T22:48:08Z
- git: d76f9d0-dirty

$ grep -h FTS-FACT shared/build/test-results/jvmTest/TEST-com.markxailabs.markora.spike.TrigramJvmTest.xml

```text
  <system-out><![CDATA[FTS-FACT h: MATCH 'mera' -> rows=[4] (row 3 Devanagari मेरा not hit)
FTS-FACT i: sqlite_version=3.50.1; compile_options has ENABLE_FTS5 (52 options)
FTS-FACT f: MATCH 'हो' (2 codepoints) -> rows=[]
FTS-FACT g: LIKE '%है%' -> rows=[3] count=1; EXPLAIN QUERY PLAN=[SCAN SpikeSegmentFts VIRTUAL TABLE INDEX 64:L0]
```
exit=0

### JUnit suite totals for TrigramJvmTest
- utc: 2026-12-01T22:48:10Z
- git: d76f9d0-dirty

$ grep -h <testsuite shared/build/test-results/jvmTest/TEST-com.markxailabs.markora.spike.TrigramJvmTest.xml

```text
<testsuite name="TrigramJvmTest[jvm]" tests="9" skipped="0" failures="0" errors="0" timestamp="2026-12-01T22:48:06.005Z" hostname="Mac.lan" time="0.206">
```
exit=0

