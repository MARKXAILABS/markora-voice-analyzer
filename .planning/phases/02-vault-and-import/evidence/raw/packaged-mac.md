VERDICT: GO — the packaged app's own launcher and jlink runtime decode all 8 positive fixtures to the end through JNA (AudioToolbox) and Concentus (Opus), seeks within the D-25 bar

SPIKE D21 packaged: GO — 8/8 formats ok

### D-21 packaged image (jlink runtime modules)
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ cat desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/release

```text
JAVA_VERSION="21.0.13.1"
MODULES="java.base java.datatransfer java.xml java.prefs java.desktop java.logging java.security.sasl java.naming jdk.crypto.ec jdk.httpserver jdk.unsupported"
```
exit=0

### D-21 packaged decode s16.wav
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/s16.wav

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode f32.wav
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/f32.wav

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode cbr.mp3
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/cbr.mp3

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode vbr-id3.mp3
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/vbr-id3.mp3

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode aac.m4a
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/aac.m4a

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode alac.m4a
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/alac.m4a

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode vorbis.ogg
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/vorbis.ogg

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged decode opus.ogg
- utc: 2026-12-05T16:04:21Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java -cp desktopApp/build/compose/binaries/main/app/Markora.app/Contents/app/* com.markxailabs.markora.desktop.player.AudioCheckKt fixtures/audio/opus.ogg

```text
tools/evidence.sh: line 17: desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/bin/java: No such file or directory
```
exit=127

### D-21 packaged image build (local Homebrew JDK 21; vendor check off for this run only, see 02-05-SUMMARY)
- utc: 2026-12-05T16:04:58Z
- git: 99f5d42-dirty

$ scripts/gw -q :desktopApp:createDistributable -Pcompose.desktop.packaging.checkJdkVendor=false

```text
```
exit=0

### D-21 packaged image (jlink runtime modules)
- utc: 2026-12-05T16:04:58Z
- git: 99f5d42-dirty

$ cat desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/release

```text
JAVA_VERSION="21.0.13.1"
MODULES="java.base java.datatransfer java.xml java.prefs java.desktop java.logging java.security.sasl java.naming jdk.crypto.ec jdk.httpserver jdk.unsupported"
```
exit=0

### D-21 packaged decode s16.wav
- utc: 2026-12-05T16:04:59Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/s16.wav

```text
AUDIOCHECK ext=wav path=AUDIOTOOLBOX durationMs=2000 decodedMs=2000 seeks=5 maxSeekErrMs=0.000 maxSeekMs=0.716 ok=true
```
exit=0

### D-21 packaged decode f32.wav
- utc: 2026-12-05T16:04:59Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/f32.wav

```text
AUDIOCHECK ext=wav path=AUDIOTOOLBOX durationMs=2000 decodedMs=2000 seeks=5 maxSeekErrMs=0.000 maxSeekMs=0.707 ok=true
```
exit=0

### D-21 packaged decode cbr.mp3
- utc: 2026-12-05T16:05:00Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/cbr.mp3

```text
AUDIOCHECK ext=mp3 path=AUDIOTOOLBOX durationMs=5040 decodedMs=5040 seeks=5 maxSeekErrMs=0.000 maxSeekMs=1.200 ok=true
```
exit=0

### D-21 packaged decode vbr-id3.mp3
- utc: 2026-12-05T16:05:01Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/vbr-id3.mp3

```text
AUDIOCHECK ext=mp3 path=AUDIOTOOLBOX durationMs=5040 decodedMs=5040 seeks=5 maxSeekErrMs=0.000 maxSeekMs=1.034 ok=true
```
exit=0

### D-21 packaged decode aac.m4a
- utc: 2026-12-05T16:05:01Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/aac.m4a

```text
AUDIOCHECK ext=m4a path=AUDIOTOOLBOX durationMs=5000 decodedMs=5000 seeks=5 maxSeekErrMs=0.000 maxSeekMs=0.844 ok=true
```
exit=0

### D-21 packaged decode alac.m4a
- utc: 2026-12-05T16:05:02Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/alac.m4a

```text
AUDIOCHECK ext=m4a path=AUDIOTOOLBOX durationMs=2000 decodedMs=2000 seeks=5 maxSeekErrMs=0.000 maxSeekMs=0.837 ok=true
```
exit=0

### D-21 packaged decode vorbis.ogg
- utc: 2026-12-05T16:05:02Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/vorbis.ogg

```text
AUDIOCHECK ext=ogg path=AUDIOTOOLBOX durationMs=5000 decodedMs=5000 seeks=5 maxSeekErrMs=18.667 maxSeekMs=1.541 ok=true
```
exit=0

### D-21 packaged decode opus.ogg
- utc: 2026-12-05T16:05:03Z
- git: 99f5d42-dirty

$ desktopApp/build/compose/binaries/main/app/Markora.app/Contents/MacOS/Markora --audio-check fixtures/audio/opus.ogg

```text
AUDIOCHECK ext=ogg path=CONCENTUS_OPUS durationMs=5000 decodedMs=5000 seeks=5 maxSeekErrMs=0.000 maxSeekMs=5.060 ok=true
```
exit=0

### LOOPBACK packaged runtime has jdk.httpserver
- utc: 2026-12-06T19:15:58Z
- git: 3731cc3-dirty

$ grep -o -w jdk.httpserver desktopApp/build/compose/binaries/main/app/Markora.app/Contents/runtime/Contents/Home/release

```text
jdk.httpserver
```
exit=0

