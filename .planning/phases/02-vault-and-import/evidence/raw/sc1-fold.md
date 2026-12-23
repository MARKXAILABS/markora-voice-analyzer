VERDICT: GO — both devices list 21; gap none

### PLAUD legacy rows Fold
- utc: 2026-12-07T17:46:22Z
- git: 91239a7

$ printf FACT PLAUD legacy_rows: none\n

```text
FACT PLAUD legacy_rows: none
```
exit=0

### device suites
- utc: 2026-12-07T17:46:34Z
- git: 91239a7-dirty

$ adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner

```text

com.markxailabs.markora.importer.AndroidDecodeCheckTest:
Error in positivesArePlayableAtFiveSecondsThroughTheirOwnCodec(com.markxailabs.markora.importer.AndroidDecodeCheckTest):
java.lang.AssertionError: alac.m4a: Unplayable(reason=unsupported codec)
	at org.junit.Assert.fail(Assert.java:89)
	at org.junit.Assert.assertTrue(Assert.java:42)
	at com.markxailabs.markora.importer.AndroidDecodeCheckTest.positivesArePlayableAtFiveSecondsThroughTheirOwnCodec(AndroidDecodeCheckTest.kt:36)
..
com.markxailabs.markora.player.PlaybackServiceTest:
Process crashed while executing survivesActivityRecreation(com.markxailabs.markora.player.PlaybackServiceTest):
java.lang.NoClassDefFoundError: com.markxailabs.markora.importer.ImporterKt
	at com.markxailabs.markora.importer.Importer.importOne(Importer.kt:242)
	at com.markxailabs.markora.importer.Importer.access$importOne(Importer.kt:132)
	at com.markxailabs.markora.importer.Importer$import$2.invokeSuspend(Importer.kt:144)
	at kotlin.coroutines.jvm.internal.BaseContinuationImpl.resumeWith(ContinuationImpl.kt:34)
	at kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:100)
	at kotlinx.coroutines.internal.LimitedDispatcher$Worker.run(LimitedDispatcher.kt:124)
	at kotlinx.coroutines.scheduling.TaskImpl.run(Tasks.kt:89)
	at kotlinx.coroutines.scheduling.CoroutineScheduler.runSafely(CoroutineScheduler.kt:586)
	at kotlinx.coroutines.scheduling.CoroutineScheduler$Worker.executeTask(CoroutineScheduler.kt:798)
	at kotlinx.coroutines.scheduling.CoroutineScheduler$Worker.runWorker(CoroutineScheduler.kt:717)
	at kotlinx.coroutines.scheduling.CoroutineScheduler$Worker.run(CoroutineScheduler.kt:704)
	Suppressed: kotlinx.coroutines.internal.DiagnosticCoroutineContextException: [StandaloneCoroutine{Cancelling}@fdb7b21, Dispatchers.Default]
Caused by: java.lang.ExceptionInInitializerError
	... 11 more
Caused by: java.util.regex.PatternSyntaxException: Syntax error in regexp pattern near index 3
(?U)\s+
   ^
	at com.android.icu.util.regex.PatternNative.compileImpl(Native Method)
	at com.android.icu.util.regex.PatternNative.<init>(PatternNative.java:53)
	at com.android.icu.util.regex.PatternNative.create(PatternNative.java:49)
	at java.util.regex.Pattern.compile(Pattern.java:3666)
	at java.util.regex.Pattern.<init>(Pattern.java:1552)
	at java.util.regex.Pattern.compile(Pattern.java:915)
	at kotlin.text.Regex.<init>(Regex.kt:90)
	at com.markxailabs.markora.importer.ImporterKt.<clinit>(Importer.kt:99)
	... 11 more
INSTRUMENTATION_RESULT: shortMsg=Process crashed.
INSTRUMENTATION_CODE: 0
```
exit=0

### device suites
- utc: 2026-12-07T18:24:16Z
- git: 8486230-dirty

$ adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner

```text

com.markxailabs.markora.WindowFactTest:.
com.markxailabs.markora.importer.AndroidDecodeCheckTest:.....
com.markxailabs.markora.importer.SanitiseTitleDeviceTest:..
com.markxailabs.markora.player.PlaybackServiceTest:...
com.markxailabs.markora.secrets.KeystoreSecretStoreTest:......
com.markxailabs.markora.vault.VaultStoreDeviceTest:.
com.markxailabs.markora.work.WakeScheduleTest:.

Time: 29.882

OK (19 tests)


```
exit=0

### device suites
- utc: 2026-12-07T18:48:49Z
- git: 07412f8

$ adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner

```text

com.markxailabs.markora.WindowFactTest:.
com.markxailabs.markora.importer.AndroidDecodeCheckTest:.....
com.markxailabs.markora.importer.SanitiseTitleDeviceTest:..
com.markxailabs.markora.player.PlaybackServiceTest:...
com.markxailabs.markora.secrets.KeystoreSecretStoreTest:......
com.markxailabs.markora.vault.VaultStoreDeviceTest:.
com.markxailabs.markora.work.WakeScheduleTest:.

Time: 32.492

OK (19 tests)


```
exit=0

### device suites
- utc: 2026-12-07T19:05:03Z
- git: d804727-dirty

$ adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner

```text

com.markxailabs.markora.WindowFactTest:.
com.markxailabs.markora.importer.AndroidDecodeCheckTest:.....
com.markxailabs.markora.importer.SanitiseTitleDeviceTest:..
com.markxailabs.markora.player.PlaybackServiceTest:...
com.markxailabs.markora.secrets.KeystoreSecretStoreTest:......
com.markxailabs.markora.vault.VaultStoreDeviceTest:.
com.markxailabs.markora.work.WakeScheduleTest:.

Time: 31.596

OK (19 tests)


```
exit=0

### device suites
- utc: 2026-12-23T08:01:37Z
- git: 9fdc2c1

$ adb shell am instrument -w -e notPackage com.markxailabs.markora.spike com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner

```text

com.markxailabs.markora.WindowFactTest:.
com.markxailabs.markora.importer.AndroidDecodeCheckTest:.....
com.markxailabs.markora.importer.SanitiseTitleDeviceTest:..
com.markxailabs.markora.player.PlaybackServiceTest:...
com.markxailabs.markora.secrets.KeystoreSecretStoreTest:......
com.markxailabs.markora.vault.VaultStoreDeviceTest:.
com.markxailabs.markora.work.WakeScheduleTest:.

Time: 32.691

OK (19 tests)


```
exit=0

### SC-1 FACT lines Fold
- utc: 2026-12-23T08:09:54Z
- git: 9fdc2c1-dirty

$ grep -E ^FACT  /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold.log

```text
FACT WINDOW cover: widthDp=360 heightDp=840 class=compact
FACT PLAUD token scope: file-audio file-notes file-sources files-all
FACT PLAUD tool get_current_user: in={} out=none
FACT PLAUD tool list_files: in={date_from:string|null,date_to:string|null,page:integer|null,page_size:integer|null,query:string|null,scan_page:integer|null} out=none
FACT PLAUD tool get_file: in={file_id!:string} out=none
FACT PLAUD tool get_note: in={cursor:string|null,file_id!:string,limit:integer|null,note_index:integer|null} out=none
FACT PLAUD tool get_transcript: in={block:string(transaction|outline|transaction_polish|mark_memo|transcript|transcription|polished|highlights)|null,cursor:string|null,file_id!:string,limit:integer|null} out=none
FACT PLAUD tools: get_current_user,get_file,get_note,get_transcript,list_files
FACT PLAUD list_files time_format: created_at=9999-99-99T99:99:99.999Z start_at=9999-99-99T99:99:99.999Z
FACT PLAUD list_files page1: items=18 team_files=0 start_before_created=0 start_equals_created=18 start_after_created=0 span_is_s=0 span_is_ms=1
FACT O-2 list_total: 18
FACT PAGE limit_accepted: 50
FACT O-2 coverage: none
FACT PLAY started: source=PLAUD ext=ogg
FACT WINDOW inner: widthDp=752 heightDp=835 class=medium
FACT WINDOW cover: widthDp=360 heightDp=840 class=compact
```
exit=0

### SC-1 FACT lines Fold
- utc: 2026-12-23T08:16:20Z
- git: 9fdc2c1-dirty

$ grep -E ^FACT  /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold.log

```text
FACT WINDOW cover: widthDp=360 heightDp=840 class=compact
FACT PLAUD token scope: file-audio file-notes file-sources files-all
FACT PLAUD tool get_current_user: in={} out=none
FACT PLAUD tool list_files: in={date_from:string|null,date_to:string|null,page:integer|null,page_size:integer|null,query:string|null,scan_page:integer|null} out=none
FACT PLAUD tool get_file: in={file_id!:string} out=none
FACT PLAUD tool get_note: in={cursor:string|null,file_id!:string,limit:integer|null,note_index:integer|null} out=none
FACT PLAUD tool get_transcript: in={block:string(transaction|outline|transaction_polish|mark_memo|transcript|transcription|polished|highlights)|null,cursor:string|null,file_id!:string,limit:integer|null} out=none
FACT PLAUD tools: get_current_user,get_file,get_note,get_transcript,list_files
FACT PLAUD list_files time_format: created_at=9999-99-99T99:99:99.999Z start_at=9999-99-99T99:99:99.999Z
FACT PLAUD list_files page1: items=18 team_files=0 start_before_created=0 start_equals_created=18 start_after_created=0 span_is_s=0 span_is_ms=1
FACT O-2 list_total: 18
FACT PAGE limit_accepted: 50
FACT O-2 coverage: none
FACT PLAY started: source=PLAUD ext=ogg
FACT WINDOW inner: widthDp=752 heightDp=835 class=medium
FACT WINDOW cover: widthDp=360 heightDp=840 class=compact
FACT PLAUD tool get_current_user: in={} out=none
FACT PLAUD tool list_files: in={date_from:string|null,date_to:string|null,page:integer|null,page_size:integer|null,query:string|null,scan_page:integer|null} out=none
FACT PLAUD tool get_file: in={file_id!:string} out=none
FACT PLAUD tool get_note: in={cursor:string|null,file_id!:string,limit:integer|null,note_index:integer|null} out=none
FACT PLAUD tool get_transcript: in={block:string(transaction|outline|transaction_polish|mark_memo|transcript|transcription|polished|highlights)|null,cursor:string|null,file_id!:string,limit:integer|null} out=none
FACT PLAUD tools: get_current_user,get_file,get_note,get_transcript,list_files
FACT PLAUD list_files time_format: created_at=9999-99-99T99:99:99.999Z start_at=9999-99-99T99:99:99.999Z
FACT PLAUD list_files page1: items=21 team_files=0 start_before_created=0 start_equals_created=21 start_after_created=0 span_is_s=0 span_is_ms=1
FACT O-2 list_total: 21
FACT PAGE limit_accepted: 50
FACT O-2 coverage: none
FACT O-5 etag_plain_md5: yes
FACT PLAUD audio container: ogg-opus
FACT PLAUD duration_unit: ms
FACT O-5 etag_plain_md5: yes
FACT PLAUD audio container: ogg-opus
FACT PLAUD duration_unit: ms
FACT O-5 etag_plain_md5: yes
FACT PLAUD audio container: ogg-opus
FACT PLAUD duration_unit: ms
```
exit=0

### SC-1 same-session Fold
- utc: 2026-12-23T08:25:55Z
- git: 74e1576-dirty

$ grep -E ^FACT O-2 ~/Markora-private/phase2/markora-fold-sc1.log

```text
FACT O-2 list_total: 21
FACT O-2 coverage: none
```
exit=0

