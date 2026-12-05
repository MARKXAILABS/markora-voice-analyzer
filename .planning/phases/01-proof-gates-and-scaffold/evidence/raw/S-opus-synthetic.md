SPIKE S3 opus-player (synthetic): GO — decode-to-end, seek (landing checked against ffmpeg's own decode), 1.5x pitch, 1.0x identity and throughput checks all pass in OpusPlayerTest and the opusCheck runs below; live SourceDataLine underruns are not measurable headless and are measured on the real Plaud file in 01-15 (-Pplay=true)

### player GO checks on synthetic audio
- utc: 2026-12-01T23:09:11Z
- git: 19effc8-dirty

$ scripts/gw :desktopApp:jvmTest --tests *OpusPlayerTest* --rerun

```text
Reusing configuration cache.
> Task :desktopApp:generateComposeResClass SKIPPED
> Task :desktopApp:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:generateExpectResourceCollectorsForCommonMain SKIPPED
> Task :shared:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForJvmTest NO-SOURCE
> Task :desktopApp:kmpPartiallyResolvedDependenciesChecker
> Task :shared:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:kmpPartiallyResolvedDependenciesChecker
> Task :shared:genAppConfig UP-TO-DATE
> Task :shared:generateComposeResClass SKIPPED
> Task :desktopApp:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :shared:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :desktopApp:convertXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:convertXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:copyNonXmlValueResourcesForJvmMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForJvmTest NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :desktopApp:copyNonXmlValueResourcesForCommonTest NO-SOURCE
> Task :desktopApp:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :desktopApp:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :shared:generateResourceAccessorsForCommonMain SKIPPED
> Task :desktopApp:copyNonXmlValueResourcesForCommonMain NO-SOURCE
> Task :shared:prepareComposeResourcesTaskForJvmMain NO-SOURCE
> Task :shared:checkJvmMainComposeLibrariesCompatibility
> Task :desktopApp:prepareComposeResourcesTaskForCommonTest NO-SOURCE
> Task :desktopApp:prepareComposeResourcesTaskForJvmTest NO-SOURCE
> Task :desktopApp:generateResourceAccessorsForJvmMain SKIPPED
> Task :desktopApp:generateResourceAccessorsForCommonTest SKIPPED
> Task :desktopApp:prepareComposeResourcesTaskForCommonMain NO-SOURCE
> Task :desktopApp:generateResourceAccessorsForJvmTest SKIPPED
> Task :desktopApp:generateResourceAccessorsForCommonMain SKIPPED
> Task :shared:generateResourceAccessorsForJvmMain SKIPPED
> Task :desktopApp:checkJvmMainComposeLibrariesCompatibility
> Task :shared:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :desktopApp:generateActualResourceCollectorsForJvmMain SKIPPED
> Task :desktopApp:checkJvmTestComposeLibrariesCompatibility
> Task :desktopApp:assembleJvmTestResources UP-TO-DATE
> Task :desktopApp:assembleJvmMainResources UP-TO-DATE
> Task :shared:assembleJvmMainResources UP-TO-DATE
> Task :desktopApp:jvmProcessResources UP-TO-DATE
> Task :desktopApp:jvmTestProcessResources UP-TO-DATE
> Task :desktopApp:processJvmMainResources SKIPPED
> Task :desktopApp:processJvmTestResources SKIPPED
> Task :shared:kspKotlinJvm UP-TO-DATE
> Task :shared:jvmProcessResources UP-TO-DATE
> Task :shared:processJvmMainResources SKIPPED
> Task :shared:compileKotlinJvm UP-TO-DATE
> Task :shared:compileJvmMainJava NO-SOURCE
> Task :shared:jvmMainClasses UP-TO-DATE
> Task :shared:jvmJar UP-TO-DATE
> Task :desktopApp:compileKotlinJvm UP-TO-DATE
> Task :desktopApp:compileJvmMainJava UP-TO-DATE
> Task :desktopApp:jvmMainClasses UP-TO-DATE
> Task :desktopApp:jvmJar UP-TO-DATE
> Task :desktopApp:compileTestKotlinJvm UP-TO-DATE
> Task :desktopApp:compileJvmTestJava NO-SOURCE
> Task :desktopApp:jvmTestClasses UP-TO-DATE
> Task :desktopApp:jvmTest

BUILD SUCCESSFUL in 7s
20 actionable tasks: 6 executed, 14 up-to-date
Configuration cache entry reused.
```
exit=0

### OpusPlayerTest results from that run (each testcase; any failure element would be listed)
- utc: 2026-12-01T23:09:11Z
- git: 19effc8-dirty

$ grep -o -e <testcase name="[^"]*" -e <failure desktopApp/build/test-results/jvmTest/TEST-com.markxailabs.markora.desktop.player.OpusPlayerTest.xml

```text
<testcase name="readerParsesOpusHead[jvm]"
<testcase name="decodeToEndMatchesFfprobe[jvm]"
<testcase name="throughputAtLeast2x[jvm]"
<testcase name="speed15KeepsPitch[jvm]"
<testcase name="crcMismatchEndsIndexAsTruncation[jvm]"
<testcase name="speed10Identity[jvm]"
<testcase name="truncatedFileDecodesCompletePagesAndFlags[jvm]"
<testcase name="toneFreqRejectsNoise[jvm]"
<testcase name="seekWithin60msUnder300ms[jvm]"
<testcase name="seekOnPureToneIsUnmeasuredNotGuessed[jvm]"
```
exit=0

### generate a 30-minute synthetic Ogg/Opus file (seeded pink noise, 32 kb/s mono)
- utc: 2026-12-01T23:09:17Z
- git: 19effc8-dirty

$ ffmpeg -v error -y -f lavfi -i anoisesrc=d=1800:c=pink:r=48000:a=0.3:seed=7 -ar 48000 -ac 1 -c:a libopus -b:a 32k /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//01-08/synthetic30.opus

```text
```
exit=0

### opusCheck CLI on the generated 30-minute file (speed 1.5, no playback)
- utc: 2026-12-01T23:09:20Z
- git: 19effc8-dirty

$ scripts/gw -q :desktopApp:opusCheck -Pfile=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//01-08/synthetic30.opus

```text
OPUS-CHECK file_sha256=f96afff9a06a546073da8d3cc2d5aeccd3de50dfdbac4e104bf36743ebe74186 codec_ok=true decoded_s=1800.000 ffprobe_s=1800.007 delta_s=-0.006
OPUS-SEEK target=0.000 got=0.000 err_ms=0.000 took_ms=0.988
OPUS-SEEK target=1.500 got=1.500 err_ms=0.000 took_ms=0.649
OPUS-SEEK target=180.013 got=180.013 err_ms=0.000 took_ms=0.413
OPUS-SEEK target=450.370 got=450.370 err_ms=0.000 took_ms=0.365
OPUS-SEEK target=599.400 got=599.400 err_ms=0.000 took_ms=0.401
OPUS-SEEK target=900.021 got=900.021 err_ms=0.000 took_ms=0.317
OPUS-SEEK target=1188.500 got=1188.500 err_ms=0.000 took_ms=0.319
OPUS-SEEK target=1620.777 got=1620.777 err_ms=0.000 took_ms=0.310
OPUS-SEEK target=1798.000 got=1798.000 err_ms=0.000 took_ms=0.293
OPUS-SEEK target=1799.000 got=1799.000 err_ms=0.000 took_ms=0.306
OPUS-SPEED speed=1.5 freq_hz=n/a samples_ratio=0.6666
OPUS-THROUGHPUT x_realtime=273.149
```
exit=0

### generate a 20 s 440 Hz synthetic Ogg/Opus tone
- utc: 2026-12-01T23:09:20Z
- git: 19effc8-dirty

$ ffmpeg -v error -y -f lavfi -i sine=frequency=440:duration=20 -ar 48000 -ac 1 -c:a libopus -b:a 32k /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//01-08/tone20.opus

```text
```
exit=0

### opusCheck CLI on the 440 Hz tone (pitch kept at 1.5x; seek err is n/a by design on a pure tone)
- utc: 2026-12-01T23:09:21Z
- git: 19effc8-dirty

$ scripts/gw -q :desktopApp:opusCheck -Pfile=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//01-08/tone20.opus

```text
OPUS-CHECK file_sha256=41c7581b5c61d9124d2f91ec7af7d29eb33d54b146aebd86834d6e50f5e5c225 codec_ok=true decoded_s=20.000 ffprobe_s=20.007 delta_s=-0.006
OPUS-SEEK target=0.000 got=0.000 err_ms=n/a took_ms=4.103
OPUS-SEEK target=1.500 got=1.500 err_ms=n/a took_ms=0.649
OPUS-SEEK target=2.013 got=2.013 err_ms=n/a took_ms=0.626
OPUS-SEEK target=5.370 got=5.370 err_ms=n/a took_ms=0.711
OPUS-SEEK target=6.660 got=6.660 err_ms=n/a took_ms=0.715
OPUS-SEEK target=10.021 got=10.021 err_ms=n/a took_ms=0.520
OPUS-SEEK target=13.700 got=13.700 err_ms=n/a took_ms=0.427
OPUS-SEEK target=18.777 got=18.777 err_ms=n/a took_ms=0.555
OPUS-SEEK target=18.000 got=18.000 err_ms=n/a took_ms=0.430
OPUS-SEEK target=19.000 got=19.000 err_ms=n/a took_ms=0.378
OPUS-SPEED speed=1.5 freq_hz=439.816 samples_ratio=0.6666
OPUS-THROUGHPUT x_realtime=441.407
```
exit=0

