# D-platform: platform, playback and library-UI resolution (Phase 2)

Architect lens: format handling, playback engines, library UI, module and source-set layout, DI and navigation, testing, spike retirement.
Slice: D-16, D-18, D-20, D-21, D-22, D-23, D-24, D-25, D-29, D-31, D-32.
Read on 2026-12-05 at `14586e0` (main). All measurements below were run in this session. Synthetic audio only, in the session scratchpad. No repo file was touched apart from this one.

---

## Measurements this resolution rests on (run 2026-12-05, macOS 27.2.1 build 26B131, M5 Pro)

**M1. AudioToolbox decodes all five SC-2 formats on the operator's Mac.** I generated 5 s 440 Hz fixtures with Homebrew ffmpeg, then ran `afconvert -f WAVE -d LEI16 <in> <out>`, which is AudioToolbox's ExtAudioFile/AudioConverter path:

```
t.m4a OK (AAC)          t.mp3 OK            t.wav OK (s16)        t-f32.wav OK
t.opus OK               t-opus.ogg OK       t-vorbis.ogg OK       t-flac.ogg OK      t-alac.m4a OK
t-mp3.wav FAIL ('dta?')  <- MP3 inside a RIFF/WAVE wrapper (codec tag 0x55) is not read
```

`afinfo` reports file type `Oggf` for both Ogg files, with data formats `opus` and `vorb`. Ogg is therefore a native AudioFile container on this macOS. The minimum macOS version that added Ogg is **UNVERIFIED**: one web search found no Apple statement. That is why the design probes for it at runtime.

**M2. ExtAudioFile seek accuracy and speed, 30 min of pink noise per format.** The probe is a 50-line C program (`clang -framework AudioToolbox -framework CoreFoundation`) built on exactly the C calls the JNA binding will make: `CFURLCreateFromFileSystemRepresentation`, `ExtAudioFileOpenURL`, `ExtAudioFileGetProperty(FileDataFormat / FileLengthFrames)`, `ExtAudioFileSetProperty(ClientDataFormat = s16 PCM)`, `ExtAudioFileRead`, `ExtAudioFileSeek`. It decodes the whole file as a reference, then makes 20 seeks. For each seek it reads 4096 frames and finds the true offset by least-squares match within ±1 s.

```
L.wav        open=7.2ms  lenFrames=79380000 decoded=79380000 decodeAll=40ms   (44767x)  worstOffsetErr=0.000ms  worstSeek+Read=0.0ms
L.mp3        open=6.3ms  lenFrames=79382016 decoded=79382016 decodeAll=761ms  (2365x)   worstOffsetErr=0.000ms  worstSeek+Read=0.1ms
L.m4a        open=11.5ms lenFrames=79380000 decoded=79380000 decodeAll=244ms  (7368x)   worstOffsetErr=0.000ms  worstSeek+Read=0.0ms
L-vorbis.ogg open=15.4ms lenFrames=79380032 decoded=79380032 decodeAll=2792ms (645x)    worstOffsetErr=20.317ms worstSeek+Read=0.2ms
L.opus       open=8.5ms  lenFrames=86400000 decoded=86400000 decodeAll=1316ms (1368x)   worstOffsetErr=0.000ms  worstSeek+Read=0.1ms
```

Against the D-25 bars (±60 ms, under 300 ms), every format passes with a wide margin. Vorbis is the worst case at 20 ms. The MP3 length comes out 2016 frames (46 ms) longer than the source because the encoder delay is not trimmed. That matters for D-16 and for Phase 3 (see the open questions).

**M3. Licences, read at source.**
- JNA 5.19.1 POM (`repo1.maven.org/maven2/net/java/dev/jna/jna/5.19.1/jna-5.19.1.pom`) lists two `<license>` entries, `LGPL-2.1-or-later` and `Apache-2.0`, and its comment says "You can freely decide which license you want to apply".
- Licensee `licenseValidation.kt` (cashapp/licensee trunk, lines 49-60): "If multiple licenses are listed, it is assumed that the user can select any of them". It sets `validated = true` on the first allowed SPDX id.
- So JNA passes the existing `allow("Apache-2.0")` with no new allowance. `scripts/licence-header-scan.sh` scans only tracked and untracked text in the repo (`git grep --untracked`), never dependency jars, so JNA does not trip it.
- LGPL is banned in practice in this repo: the header scan rejects LGPL text (`licence-header-scan.sh:2-4,16`) and Licensee's allowlist has no LGPL id (`desktopApp/build.gradle.kts`, `licensee {}`). That rules out JLayer, mp3spi, JOrbis, vorbisspi, and bundled ffmpeg (LGPL/GPL builds).

**M4. CI and repo facts.**
- `.github/workflows/ci.yml:23,50`: both jobs run `ubuntu-latest`, so no macOS code path is exercised in CI today.
- `gh repo view`: the repo is `PUBLIC`, so GitHub-hosted macOS runners cost nothing. There are 0 self-hosted runners.

**M5. Operator machine facts (counts only, no names read).** There is one `GoogleDrive-*` mount under `~/Library/CloudStorage`, and `/Applications/Google Drive.app` is present. No system JDK is on PATH; the Gradle toolchain is 21 (`gradle/gradle-daemon-jvm.properties`).

**M6. Library and doc facts.**
- Media3: the latest stable on Google Maven is 1.11.1 (1.12.0-rc01 exists).
- ExoPlayer progressive formats (developer.android.com/media/media3/exoplayer/supported-formats):
  - MP4/M4A: YES.
  - MP3: YES, but "Some streams only seekable using constant bitrate seeking".
  - Ogg: YES, "Containing Vorbis, Opus and FLAC".
  - WAV: YES.
  - Sample formats use "Android's platform decoders".
- `Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING = 1 << 2` exists. It applies only when the stream's own seeker is not seekable (Mp3Extractor.java:127,529). The setter is `DefaultExtractorsFactory.setMp3ExtractorFlags` (line 322).
- JetBrains artifacts:
  - `org.jetbrains.compose.material3.adaptive:adaptive` 1.3.0 is stable; 1.4.0-alpha01 is not.
  - `org.jetbrains.compose.material3:material3-adaptive-navigation-suite` 1.13.0.
  - `org.jetbrains.androidx.navigation:navigation-compose` 2.10.0.
  - `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose` 2.11.0.
  - These are the latest on Maven Central. Their pairing with CMP 1.13.0 is UNVERIFIED (the planner checks the CMP 1.13.0 release notes).
- Google Picker for desktop/mobile (developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker):
  - `trigger_onepick=true`, `allow_multiple`, `mimetypes`, `allow_folder_selection`.
  - Picked IDs come back as `picked_file_ids` on the redirect. On Android they arrive in `AuthorizationResult.getTokenResponseParams`.
  - "only the `drive.file` scope is permitted".
  - The doc does **not** say whether picking a folder grants access to its children. Forum reports say it does not (groups.google.com/g/google-apps-script-community/c/_W-NKbttfbo).

---

## D-16 Format acceptance and duration probe

**Selected:**
1. **The magic-byte sniff decides the format; MIME type and file name never do.** A pure-Kotlin `AudioSniffer` in `jvmCommon` reads the first 64 KiB of the stream that is already being copied and hashed. It needs no second read, because the copy loop tees the head into a buffer.

   | Sniffed | Rule | Format of record | ext |
   |---|---|---|---|
   | WAV | `RIFF....WAVE` or `RF64....WAVE`, with fmt tag PCM (1) or IEEE float (3) or EXTENSIBLE wrapping either | `WAV_PCM` | `wav` |
   | MP3 | `ID3` tag (skip its syncsafe size), then an MPEG-1/2 Layer III frame sync; or a frame sync at byte 0 | `MP3` | `mp3` |
   | M4A | `ftyp` at offset 4 (any brand); the audio codec is confirmed by the probe | `MP4_AUDIO` | `m4a` |
   | Ogg/Opus | `OggS`, with first packet `OpusHead` | `OGG_OPUS` | `opus` (both `.ogg` and `.opus` sources) |
   | Ogg/Vorbis | `OggS`, with first packet `\x01vorbis` | `OGG_VORBIS` | `ogg` |
   | anything else | for example WAV wrapping MP3 (M1 FAIL), ADTS `.aac`, native FLAC, Ogg/FLAC, video MP4 with no audio track | rejected | none |

2. **A probe follows the sniff, both before the vault rename.** The pipeline is: stream to `.part`, hash and sniff, probe the `.part`, fsync, rename into the vault, insert the rows. The probe opens the `.part` with the same engine that will play it, then reads duration and the first decoded frames:
   - **Opus on both platforms:** `OggOpusReader`, moved to `jvmCommon`, gives the exact duration from granules (`lastGranule - startGranule - preSkip`, as `OpusPlayer.kt:28-34` already computes). Plaud audio therefore gets an identical `durationMs` on Mac and Android.
   - **Mac, other formats:** ExtAudioFile `FileLengthFrames / sampleRate`, plus one `ExtAudioFileRead` of 4096 frames.
   - **Android, other formats:** `MediaExtractor` track `KEY_DURATION`, plus one `MediaCodec` decode of the first buffer. It runs headless, with no ExoPlayer instance.
3. **Reject behaviour depends on the source.**
   - **Manual and Drive-inbox imports:** an unsupported sniff or a failed probe aborts. The `.part` is discarded, nothing reaches the vault, and the user sees one line per file: `Not imported: <reason>`. The reason is a word, for example "MP3 inside WAV is not supported" or "not an audio file". The source file stays wherever the user has it. There is no size limit, because the copy streams.
   - **Plaud sync downloads are never rejected for playability.** The bytes are the irreplaceable original. A Plaud blob that fails the probe is still renamed into the vault and marked `safe` once its hash is verified. The recording carries `playable = false` and shows "Can't play on this device".
4. **Duration is a property of the blob, probed once on the device that first ingests it, and stored on AudioBlob.** It is never re-probed on the other device: Phase 8 syncs it. The player's own duration drives only the seek bar.

**Rationale:**
- The extension is untrusted. `safeExt(displayName)` (`ImportCopier.kt:16-19`, `DropImport.kt:22-25`) names the vault file after whatever the sender called it, and MIME is sender-supplied (`MainActivity.kt:123`). The Plaud app's own share sends `audio/mpeg` (G4:595-597).
- M1 proves that a container-level check alone would accept a file AudioToolbox cannot open (`t-mp3.wav`), hence the probe.
- Probing before the rename keeps unplayable manual imports out of the vault, so the vault needs no cleanup path. That helps the no-delete invariant (D-14).
- Plaud audio is Ogg/Opus (G1:56-87, G4:502-512). Granule-exact duration on both platforms avoids two devices disagreeing on `durationMs` for the same hash.

**Claude's discretion:** sniff buffer size above 4 KiB; the exact wording of reject reasons (with `AppConfig.APP_NAME` wherever the product is named); whether ALAC-in-M4A and float WAV count as accepted (both decode per M1, and ExoPlayer handles ALAC via the platform decoder; verify on the device).

---

## D-18 Google Drive inbox under `drive.file`

**Selected: no Drive OAuth in Phase 2.** The "Google Drive inbox" ships through the OS-level Drive integrations, which need zero tokens and zero consent-screen work. The OAuth Picker arrives with Phase 5's Drive sign-in as an additive entry point.

- **Mac: a real watched inbox folder.**
  - If a `~/Library/CloudStorage/GoogleDrive-*/My Drive` mount exists, the default is `<mount>/My Drive/<APP_NAME> Inbox/`. The app creates the folder on first enable; Drive for desktop then syncs it to Drive. On the operator's Mac the mount exists (M5).
  - Otherwise the user picks any folder. Settings holds one inbox path.
  - Watching uses a `java.nio` `WatchService` plus a full rescan on app start and every 5 min, because WatchService on macOS polls and misses events.
  - A file is imported only after its size and mtime have been stable for 10 s. If the probe fails because the file is still syncing, it is retried on the next scan and not rejected; it is rejected only after 3 stable-size failures.
  - Inbox files are **never moved, renamed, modified or deleted.** "Processed" is a DB row `InboxSeen(path, size, mtimeMs, sha256)`; dedupe is by sha256 (D-09).
- **Android: Drive files enter through two paths, both `content://` per WR-04.**
  - The Drive app's share sheet: `ACTION_SEND` already exists; `ACTION_SEND_MULTIPLE` is added (D-17).
  - An in-app **"Import files"** action using SAF `ACTION_OPEN_DOCUMENT` with `EXTRA_ALLOW_MULTIPLE` and `audio/*`, where Google Drive appears as a document provider.
  - Android has no watched folder: Drive's provider tree access is UNVERIFIED and not relied on.
- **Phase 5 (recorded here so it is not forgotten):** "Import from Drive" via the Picker (Android `AuthorizationClient` with `PICKER_OAUTH_TRIGGER`; Mac browser `trigger_onepick=true&allow_multiple=true&mimetypes=audio/...`). `sourceKind=DRIVE`, `sourceId=driveFileId`. The download is checked against Drive's `md5Checksum` and the local SHA-256 is computed as usual. The app never writes to or trashes a picked Drive file, even though `drive.file` would permit it.

**Rationale:**
- Under `drive.file` a true inbox, meaning auto-import of files the user drops into a Drive folder, is not achievable. Files the user uploads into an app-created folder are not app-created and not picked. Google's doc is silent on folder inheritance, forum reports say it does not inherit (M6), and `drive` / `drive.readonly` are rejected (STACK §5, BRIEF LOCKED).
- The Picker gives per-file picks, not an inbox. Pulling OAuth forward into Phase 2 for something that is still not an inbox would also pull in Phase 5's token traps: the 7-day Testing refresh, and the "In production" consent screen (D-19).
- The Mac Drive-for-desktop folder is the only design that literally satisfies "inbox folder", and it is correct forever as an independent source that Phase 5 does not touch.
- Android's SAF Drive provider and Drive share sheet need no new auth and reuse D-17's content:// pipeline.

**Divergence (stated decisively):** D-19's owner may want Drive OAuth in Phase 2. I reject that. D-19 should resolve to "Phase 5", unless the operator explicitly wants the Picker in Phase 2. **SC-2's wording needs the operator** (open question Q1).

**Claude's discretion:** watch and rescan cadence; whether non-Drive local inbox folders are offered; Settings copy.

**Spike to retire the UNVERIFIED (Phase 5, not blocking Phase 2):** with the operator's account and `drive.file`:
1. The app creates a folder.
2. The operator uploads a file into it through drive.google.com.
3. `files.list q="'<id>' in parents"` should return 0 files.

If it returns the file, add a cross-platform Drive inbox in Phase 5.

---

## D-20 Android playback

**Selected:**
- **Media3 ExoPlayer 1.11.1** (stable; not 1.12.0-rc01) for all five formats, on platform decoders. M6 lists Ogg (Opus/Vorbis/FLAC), MP3, M4A and WAV.
- `DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)`, so VBR MP3 files without a TOC seek exactly rather than approximately. Phase 3 tap-to-seek depends on it.
- **The player lives in a `MediaSessionService` from Phase 2 onward:** `androidx.media3:media3-session` 1.11.1, foreground service type `mediaPlayback`. The UI talks to it through a `MediaController`. That gives background playback and the lock-screen/notification controls the platform provides by default; no custom notification UI.

**Rationale:**
- Folding or unfolding the Fold (cover to inner) is a configuration change. A player owned by an Activity or ViewModel stops or glitches when the screen switches, or ties playback to UI lifetime (the same class of bug as WR-05).
- A service-owned player survives this and process-background, and it is the standard Media3 shape. If Phase 2 builds an Activity-owned player, Phase 3 has to rewrite who owns it (UI-01).
- Media-session notifications are exempt from the Android 13 notification permission (UNVERIFIED at source here; the planner confirms on developer.android.com before relying on it).

**Claude's discretion:**
- Seek-bar polling cadence.
- Whether `media3-ui` is used: no; the player surface is shared Compose (D-22).
- Audio focus handling: ExoPlayer's `setAudioAttributes(..., handleAudioFocus = true)` is the default choice.

---

## D-21 Mac playback of non-Opus formats (the high-risk call)

**Selected: Apple AudioToolbox `ExtAudioFile` called in-process through JNA 5.19.1 (Apache-2.0 election), for m4a/AAC, mp3, wav and Ogg/Vorbis.**
- It decodes to 16-bit PCM and feeds the **existing** Sonic speed and `javax.sound` `SourceDataLine` pipeline that D-25 proved for Opus.
- Opus stays on Concentus (D-25, locked).
- Nothing is transcoded and no codec is bundled; the original bytes stay byte-for-byte.

**Design:**
1. `interface PcmSource : Closeable { val sampleRate: Int; val channels: Int; val totalFrames: Long; fun read(): ShortArray?; fun seekToFrame(f: Long): Long }`, with two implementations:
   - `OpusPcmSource`: today's `OpusPlayer` decode, seek and read logic, `OpusPlayer.kt:20-125`, unchanged in behaviour.
   - `AudioToolboxPcmSource`, about 120 lines of Kotlin plus a JNA interface. It binds:
     - CoreFoundation: `CFURLCreateFromFileSystemRepresentation`, `CFRelease`.
     - AudioToolbox: `ExtAudioFileOpenURL`, `Get/SetProperty`, `Read`, `Seek`, `Tell`, `Dispose`, and `AudioFileGetGlobalInfo(kAudioFileGlobalInfo_ReadableTypes)`.
     - Structs: `AudioStreamBasicDescription` (40 bytes) and a single-buffer `AudioBufferList`.
     - The client format is s16 interleaved at the file's sample rate, with `channels = min(fileChannels, 2)`. Whether AudioToolbox downmixes more than 2 channels in that call is UNVERIFIED; the planner verifies it, or rejects files with more than 2 channels at probe time.
2. `DesktopAudioPlayer` (the D-22 engine) owns one playback thread: `PcmSource`, then `Sonic(sampleRate, channels)`, then `SourceDataLine(sampleRate, 16, channels)`. This is `OpusPlayer.stream` and `playBlocking` (`OpusPlayer.kt:128-199`) generalised from the hard-coded 48 kHz.
3. **Routing is by the D-16 format of record:** `OGG_OPUS` goes to Concentus; `MP3`, `MP4_AUDIO`, `WAV_PCM` and `OGG_VORBIS` go to AudioToolbox.
4. **Runtime capability check:** at startup, read `kAudioFileGlobalInfo_ReadableTypes` and test for `'Oggf'`. If it is absent (an older macOS on a future public build), `OGG_VORBIS` gets `playable = false` with the text "Ogg Vorbis playback needs a newer macOS". Opus is unaffected because Concentus is independent of the macOS version.
5. **Packaging:** JNA's darwin-aarch64 `libjnidispatch` is inside the jar. Compose Desktop's jpackage image must run it, and that is proven by the spike on the packaged app, not only by `jvmTest`. The same JNA dependency serves the Keychain `SecretStore` (STACK.md Supporting Libraries, "JNA … macOS Keychain"), so this adds no second native bridge.
6. **THIRD_PARTY.md §3:** one line noting that JNA is dual-licensed and Markora elects Apache-2.0.

**Rationale:**
- M1 and M2 measured this exact API on the operator's machine: all four formats open, seeks are sample-exact except Vorbis at 20 ms, seek plus read takes 0.2 ms or less, and decoding runs 645x to 44767x real time.
- It needs no codec licence because the codecs ship with macOS, and no new SPDX allowance (M3).
- It keeps one speed algorithm (Sonic) on Mac. ExoPlayer's `setPlaybackParameters` also uses Sonic internally (UNVERIFIED that the current Media3 still does), so speed behaves the same on both devices.

**Rejected:**

| Option | Why not |
|---|---|
| JLayer / mp3spi (MP3), JOrbis / vorbisspi (Vorbis) | LGPL: fails the header scan and Licensee (M3) |
| Bundled ffmpeg | LGPL/GPL builds plus tens of MB, for a job macOS already does |
| JavaFX Media | GPLv2 with Classpath Exception (not on the allowlist); no Ogg; a heavy module |
| Pure-Java AAC decoders | Each needs its own licence and maintenance vetting, buys nothing over M2, and no candidate was vetted here |
| Transcode on import to a derived PCM/CAF copy (via `afconvert` subprocess or AudioConverter) | A second file per recording (WAV is about 10x larger), cache invalidation, and a subprocess at runtime. Kept only as the last-resort fallback below. A derived copy would be allowed (originals untouched), but nothing needs one. |
| Swift helper process with AVAudioPlayer | IPC, a second binary to sign, and a second speed algorithm |
| Java 22+ FFM (`java.lang.foreign`) | The cleanest end state (stdlib, no dependency), but `jvmToolchain(21)` is pinned (`desktopApp/build.gradle.kts`, `gradle-daemon-jvm.properties`) and FFM is final only from JDK 22. Kept as fallback 1. |

**Fallbacks, in order:**
1. **FFM on a JDK 25 desktop toolchain**, binding the same C calls. M2 already retired the API risk, so only the binding layer changes. Take this if JNA fails inside the packaged app.
2. **`afconvert` subprocess** to a derived CAF/WAV playback cache under the app cache directory: never in the vault, never synced, safe to purge. Only if both in-process bridges fail.

**Spike S-AT (first wave; retires the risk; about half a day):**
- `AudioToolboxPcmSourceTest` in `:desktopApp:jvmTest` over committed fixtures (D-31). For each of m4a, mp3 (CBR and VBR with ID3), wav (s16 and f32) and ogg-vorbis:
  - opens; `totalFrames` within ±50 ms of the generator duration;
  - decodes to the end;
  - 10 seeks, offset error ≤ 60 ms and seek plus read < 300 ms, using M2's reference-match method ported to Kotlin;
  - speed 1.5x gives an output-to-input frame ratio of 0.667 ± 0.01.
- The negative fixture `mp3-in-wav` must fail the probe.
- **Packaged-app check:** `./gradlew :desktopApp:runDistributable` plays a dropped m4a for 10 s (the operator hears it, or the log shows `PLAY_OK fmt=MP4_AUDIO frames=...`).
- **GO** = all assertions pass on the operator's Mac and in a `macos-latest` CI job (D-31). **NO-GO** moves to fallback 1.

**Claude's discretion:** JNA direct mapping vs interface mapping; line buffer size (keep 0.5 s, per `OpusPlayer.kt:174`); whether `OpusCheck` becomes a generic `audioCheck` (recommended, D-32).

**Observation, not a decision (D-25 is locked):** M1 shows AudioToolbox also decodes Ogg/Opus, sample-exact (M2), on macOS 27.2.1. Concentus remains correct because it is independent of the macOS version and already proven on a real Plaud file (G4:516-537). Folding Opus into AudioToolbox later would delete about 125 vendored files; that is a later phase's call, not Phase 2's.

---

## D-22 Player scope in Phase 2

**Selected:**
- **Controls:** play/pause, a seek bar, skip −15 s / +15 s, and speed presets 1.0 / 1.25 / 1.5 / 1.75 / 2.0. That is all.
- **One shared Compose `PlayerBar` in `commonMain`** over `interface AudioPlayer { val state: StateFlow<PlayerState>; fun load(blob: AudioBlobRef); fun play(); fun pause(); fun seekTo(ms: Long); fun setSpeed(x: Float); fun positionMs(): Long }`. `PlayerState` is `{loaded id, isPlaying, durationMs, speed, error?}`. Position is pulled by the UI (about 4 Hz for the bar) rather than pushed, so Phase 3's highlight can pull at its own rate.
- **Two implementations:** Android `MediaController` (D-20) and desktop `DesktopAudioPlayer` (D-21).
- **Out of scope:** resume position, transcript sync, skip-silence, waveform, a queue or playlist, Mac Now-Playing and media keys.

**Rationale:** SC-2 says only "plays back". UI-01 (synced transcript, skip silence) is Phase 3 (ROADMAP Phase 3 SC-4). The interface already exposes everything UI-01 needs (`positionMs`, `seekTo`, speed), so Phase 3 adds features to it and changes nothing in it. Two implementations justify the interface.

**Claude's discretion:** skip step (10 or 15 s); whether speed is a chip row or a cycling button (see the D-24 emphasis rules: frequent and reversible means quiet); which keyboard shortcuts on Mac (space for play/pause when the detail has focus is a cheap win).

---

## D-23 Folder model

**Selected:**
- `Folder(id UUIDv7, name, origin LOCAL|PLAUD, plaudFolderId?, updatedHlc?, deletedAt?)`. **Flat**, no `parentId` in v1.
- **One folder per recording:** `Recording.folderId` is nullable, and null means Unfiled. `Recording.folderPinned: Boolean`.
- **Plaud folders are mirrored** as `origin=PLAUD` folders. A rename in Plaud updates the name (D-10's sync owns the mapping).
- If the user moves a recording, `folderPinned=true`, and Plaud sync never moves it back.
- **Manual imports get no special folder.** They land Unfiled. The Source filter covers "show my imports" (D-24).
- **Smart views are not folders:** All, Unfiled, and one per source. They are queries, not rows.
- **Deleting a folder** is a soft delete (`deletedAt`). Its recordings go to Unfiled and an undo snackbar appears. Audio is never touched.

**Rationale:**
- UI-02 asks for folders. Plaud users already organise in Plaud (`list_folder` exists, G1:44), and mirroring keeps "the count matches the Plaud app" intuitive.
- Pinning prevents a sync tug-of-war.
- Flat folders: whether Plaud folders nest is unknown, and adding a nullable `parentId` later is a trivial auto-migration. Don't scaffold it now.
- Soft delete matches the ARCHITECTURE data-model rule "Every mutable row carries `updatedHlc` and `deletedAt`" (ARCHITECTURE.md:280). Whether HLC lands now or in Phase 8 is D-15's call.

**Claude's discretion:**
- Folder rename UX.
- Whether a PLAUD folder can be renamed locally: recommend no; offer "move to local folder" instead.
- If Plaud folders turn out to nest, flatten to the name `Parent / Child` (D-10 owner confirms).

---

## D-24 Timeline/calendar, sort, filter, and UI emphasis

**Selected:**

**Timeline:**
- The default Library view is the timeline: a list grouped by local calendar day with sticky headers ("Today", "Yesterday", "Mon 1 Dec 2026"), sorted by `recordedAt` descending.
- Each row shows the title, start time, duration as text, a source glyph with label, and the vault state.

**Calendar:**
- A month grid. Each day with recordings shows a **numeral count** ("3"), not just a dot.
- Tapping a day filters the list to that day. A removable "1 Dec 2026 ×" chip shows the filter; the day stays selected until cleared.
- Expanded width (Fold inner, Mac): the calendar sits in the list pane header and can collapse.
- Compact width (cover screen): the calendar opens from a toolbar toggle as a sheet.

**Sort:** a single choice (recorded date is the default, newest first; date imported; duration; title A-Z), plus a direction toggle.

**Filters** (combinable chips):
- Source: Plaud / Imported / Inbox.
- Vault state: Safe / Not yet safe / Failed.
- Folder: the folder list and smart views live in the navigation (D-25), not in a chip.
- Duration buckets: <5 min, 5-30 min, 30-120 min, >2 h.
- Date: from the calendar.
- An active-filter count shows as text on the Filter control ("Filters · 2"). Sort and filter persist per device in local preferences; they are not synced.

**Searching titles is Phase 6** (SRCH-01). No title text filter is built now.

**Emphasis and state channels (measured-interface rules, decided before any pixels):**
- **Nothing in Phase 2 earns L1.** No act is live and irreversible: audio is never deleted, and there is no hang-up-class act.
- **Library screen: no L2.** Sync is automatic, so the screen has no single act to complete. Opening a row is the most frequent act and repeats more than 20 times, so rows are L4: the whole row is the target, with no extra emphasis.
- **Import** (moderately frequent, reversible) is L3: a labelled toolbar button ("Import", icon plus word) in a fixed position, not a bright FAB. On Mac it is also File › Import… (⌘O). Its discoverability is bought by position and label, not luminance.
- **Recording detail: Play is the screen's one L2.** It is the largest control and leads the player bar, emphasised by size and position. It is frequent and reversible, so it gets no extra hue or brightness beyond the M3 filled-tonal face.
- Skip and speed are L3 to L4 and quiet. **Speed:** the selected preset carries a checkmark plus weight 600 (the SELECTED language), not a different fill shade alone.
- **Vault-state badge: two resting channels, an icon shape plus a word, in every state.** Hue only reinforces.

  | State | Icon | Word |
  |---|---|---|
  | discovered | hollow clock | "Waiting" |
  | downloading | down-arrow | "Downloading 42%", with a determinate progress bar under the row |
  | verifying | checklist | "Verifying" |
  | safe | shield with check | "Safe" |
  | failed | triangle alert | "Failed", plus a "Retry" text button (L3, rare and reversible, no confirm) |
  | unplayable | slashed speaker | "Can't play here" |

  - **Safe is the resting norm and is drawn the quietest** (muted ink, icon plus word). The non-safe states are the exceptions and are the louder words.
  - The rule is "the word changes whenever the state changes", so a greyscale screenshot or a CVD viewer still reads it.
  - The badge's semantics expose the word as text, not only as a content description, so Compose tests assert it.
- **Calendar:**
  - Today: outlined ring plus the word "Today" in the header.
  - Selected day: 2 px ring plus weight 600, which persists.
  - Days with recordings: the count numeral.
  - No day is distinguished by hue alone.
- **Filter and sort chips:** selected means checkmark plus weight. Hover and focus are a wash plus a 1 px boundary (the ACTIVE language). The two never use only two shades of one fill.
- **Folder delete** (rare, reversible thanks to soft delete and undo): an overflow menu item, no confirm dialog, then an undo snackbar. There is no gate because it is reversible and touches no audio.
- **Light and dark:**
  - M3 tonal surfaces.
  - Verified by rendering, not by reading tokens. Roborazzi or `runComposeUiTest` captures go to `build/` at named sizes (cover compact, inner expanded, Mac 1280x800), in both themes.
  - Ink contrast is checked on rendered pixels: 4.5:1 for text, 3:1 for the badge icon.
  - Check the light theme for recession (panels must rise toward white).

**Rationale:** UI-02 and SC-4 need folder, timeline/calendar, sort and filter. Recording date is the natural spine for a voice recorder, and grouping by day is the timeline. The ROADMAP UI hint says "yes", so the planner should run `/gsd-ui-phase` to turn these rules into UI-SPEC.md. The rules above are the binding contract for it.

**Claude's discretion:** icon glyph choices within the shape rules; bucket edges; the calendar's first day of the week (follow the system locale).

---

## D-25 Navigation shell and adaptive layout

**Selected:**
- **Adaptive library:** JetBrains `material3-adaptive` 1.3.0 `ListDetailPaneScaffold` (Library list ↔ Recording detail), driven by `calculatePaneScaffoldDirective(currentWindowAdaptiveInfo())`.
  - Compact (Fold cover; a narrow Mac window): one pane, list then detail, with back.
  - Medium and expanded (Fold inner; a normal Mac window): both panes.
  - The scaffold's hinge policy keeps panes off the fold on Android.
  - Also `material3-adaptive-navigation-suite` 1.13.0 `NavigationSuiteScaffold` with **two** top-level destinations, **Library** and **Settings**: a bottom bar on compact, a rail on medium and expanded. On expanded, folders and smart views appear in the rail as a section under Library; on compact they appear in a drawer reached from the Library top bar.
  - **Ponytail check:** two destinations are the floor where a suite pays off, and Phases 3, 4 and 6 add destinations (Ask, cost meter). Accepted.
- **Navigation:** JetBrains `navigation-compose` (pin the version paired with CMP 1.13.0; 2.10.0 is the latest), with type-safe `@Serializable` routes: `Library`, `Recording(id)`, `Settings`, `PlaudConnect`, `Consent`.
  - Phase 6 citations need deep links in the form `Recording(id, atMs)`, so the route carries an optional `atMs` from day one (one nullable field, not a feature).
  - ViewModels use JetBrains `lifecycle-viewmodel-compose` (pairing with CMP 1.13.0 is verified by the planner).
- **Fold specifics:**
  - `MainActivity` declares `android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|density|keyboardHidden"`, so switching between cover and inner reflows Compose without recreating the Activity.
  - Process death is still handled by ViewModel plus SavedState (WR-05 stays covered).
  - Playback is service-owned (D-20), so folding never interrupts audio.
- **Mac window:** minimum size 720x480 dp; the window size and position persist in local preferences. The File menu has Import… (⌘O) and Open Inbox Folder. Drag-and-drop works anywhere in the window (existing `Main.kt:38-49`).
- **Testability:** the library scaffold takes a `windowAdaptiveInfo` parameter, defaulting to `currentWindowAdaptiveInfo()`, so `runComposeUiTest` can assert one pane vs two panes at injected widths.

**Rationale:**
- One codebase, two form factors (CLAUDE.md constraints: Fold cover and inner screens, plus Mac).
- `ListDetailPaneScaffold` is the M3 adaptive pattern for exactly list ↔ detail and handles hinges natively.
- `configChanges` is the standard choice for Compose-only activities; the WR-05 history shows recreation on fold is a real bug source.

**Claude's discretion:** drawer vs rail grouping for folders on compact; whether Settings uses a list-detail on expanded.

---

## D-29 Modules, source sets, DI, navigation and ViewModel libraries

**Selected:**
- **Modules stay `:shared`, `:androidApp` and `:desktopApp`** (P1 D-15). No core submodules: Phase 2 does not need build isolation.
- **Add one intermediate source set to `:shared`: `jvmCommon`** (the name STACK.md uses), with `dependsOn(commonMain)`, and `androidMain` and `jvmMain` both `dependsOn(jvmCommon)`. P1 D-15 said "No jvmCommon … until a phase needs them". Phase 2 needs it, because `DropImport.kt:12-13` explicitly waits for it to merge the duplicated import code.

  | Source set | Holds |
  |---|---|
  | `commonMain` | Domain model; Room 3 entities, DAOs and DB (already compiles here, `shared/build.gradle.kts`); repositories; sync orchestration logic; ViewModels; all Compose UI (library, player bar, settings, consent); interfaces `AudioPlayer`, `SecretStore`, `PlaudSource`, `Clock` |
  | `jvmCommon` | `java.nio` / `MessageDigest` code: `VaultStore` (copy, hash, fsync, rename, verify; replaces `ImportCopier.copyAndHash` and `DropImport.importFile`); `AudioSniffer`; `OggOpusReader` (moved from desktopApp); the Ktor OkHttp MCP client (D-03); UUIDv7 generator |
  | `:shared` `androidMain` / `jvmMain` | Only `expect`/`actual` glue that `commonMain` needs (the Room database builder per platform). Keep it thin. |
  | `:androidApp` | Every Android component and API: `MainActivity`, `PlaybackService` (MediaSessionService), WorkManager workers and FGS (D-30), the Keystore `SecretStore`, the MediaCodec probe, the `MediaController` `AudioPlayer`, the SAF picker, the manifest |
  | `:desktopApp` | Concentus and Sonic (vendored, stay here), JNA AudioToolbox, `DesktopAudioPlayer`, the Keychain `SecretStore` (JNA), the inbox watcher, menus, drag-and-drop |

- **DI is manual.** A `class AppGraph(platform: PlatformServices)` in `commonMain` builds repositories and ViewModel factories once. `PlatformServices` is a plain data class the host fills in (vault root, `SecretStore`, `AudioPlayer`, `HttpClientEngine`, the format probe, clock). It is constructed in `Application.onCreate` (a new `MarkoraApplication`) and in desktop `main()`. **No Koin:** the graph is about 15 bindings. Add Koin 4.x when it passes about 40 or when scoping hurts (P1 D-15: "No … DI … until a phase needs them").
- **Libraries added to the catalog:**
  - Media3 `exoplayer` and `session` 1.11.1 (androidApp).
  - JNA 5.19.1 (desktopApp).
  - JetBrains `material3-adaptive` 1.3.0 and `material3-adaptive-navigation-suite` 1.13.0.
  - `navigation-compose` and `lifecycle-viewmodel-compose`, at versions paired with CMP 1.13.0.
  - kotlinx-serialization in `:shared` (routes, MCP JSON).
  - Each new dependency goes through Licensee. All are Apache-2.0: Media3, AndroidX, JetBrains, and JNA by election.

**Rationale:**
- Both targets are JVM. A `jvmCommon` set is the one structural change that removes the Android/desktop import twin and lets Plaud sync, vault and the MCP client be written once (STACK.md Core Technologies: "shared `jvmCommon` source set").
- Platform engines stay in the host apps, so `:shared` never depends on Media3 or JNA. That keeps `:shared` testable on Linux `jvmTest`.
- **Startability risk for the planner (D14):** confirm that a custom intermediate source set works with the `com.android.kotlin.multiplatform.library` plugin's `android {}` target (`shared/build.gradle.kts`). Prove it in wave 1 with a one-function compile on both targets before anything moves.

**Claude's discretion:** package layout inside source sets; whether `AppGraph` is split per feature.

---

## D-31 Test strategy (my lens: formats, players, UI; the spine owns the fake MCP and S3)

**Selected:**
1. **Committed synthetic fixtures** under `fixtures/audio/` (allowed by `.gitignore:21` `!fixtures/**` and by the hook's `exclude: ^fixtures/`, `.pre-commit-config.yaml:35`).
   - Built by `tools/make-audio-fixtures.sh` (ffmpeg; pink noise or sine; 2 s format fixtures and 20 s seek fixtures at low bitrate), with `fixtures/audio/SHA256SUMS` pinned and checked in CI. Each file is ≤ 100 KB and the total is ≤ 1 MB.
   - Positives: m4a (AAC), m4a (ALAC), mp3 CBR, mp3 VBR with ID3v2, wav s16, wav f32, ogg-opus, .opus, ogg-vorbis.
   - Negatives: mp3-in-wav, ADTS .aac, native flac, a truncated mp3, a text file renamed .mp3, a zero-byte file.
   - **Committed, not generated at test time,** because the Android device test needs them as assets and output must not drift with ffmpeg versions.
2. **Linux CI (`:shared:jvmTest`):** sniffer table tests (all positives and negatives), `OggOpusReader` duration, the `VaultStore` copy/hash/rename/verify tests (ported from `ImportCopierTest`/`DropImportTest`), and Compose UI tests (`runComposeUiTest`):
   - day grouping;
   - sort and filter;
   - the badge word present in every state, asserted through semantics text, never colour;
   - a selected chip has a checkmark node;
   - one pane at 400 dp vs two panes at 1000 dp through the injected `windowAdaptiveInfo`;
   - the import reject message.
3. **New CI job `desktop-macos`** on `macos-latest` (free; public repo, M4), running `./gradlew :desktopApp:jvmTest`:
   - The AudioToolbox tests (D-21 S-AT) skip off-Mac. In this job `REQUIRE_MACOS_AUDIO=1` turns a skip into a failure, so a silent skip cannot pass the authoritative run.
   - If the runner's macOS lacks `'Oggf'`, the Vorbis case asserts the "needs newer macOS" path instead, and the operator's Mac run is the Vorbis evidence.
   - Linux still runs the existing Opus tests.
4. **Device evidence on the Fold** (captured with `tools/evidence.sh`, as in P1), in `:androidApp` `connectedAndroidTest`:
   - every positive fixture plays through `PlaybackService`; duration within ±100 ms;
   - 5 seeks land within ±100 ms;
   - every negative is rejected.
   - Operator checks: fold and unfold mid-playback keeps audio playing; a share from the Drive app, a SAF pick from Drive, and a share of a Plaud-app MP3 all import and play.
5. **Mac evidence:** the packaged-app (`runDistributable`) play check; the inbox flow (copy a fixture into the Drive inbox folder, and it appears and plays without touching the source file); `audioCheck` on one real Plaud Ogg/Opus file and one real Plaud MP3 export (paths in `~/Markora-private`, run by the operator, hashes only in evidence).
6. **Visual verification** (measured-interface): render the library and detail at cover compact, inner expanded and Mac 1280x800, in light and dark. Report contrast from rendered pixels; never claim a visual result that was not rendered.

**Rationale:** CI runs on Linux only today (M4), and the highest-risk path (D-21) is Mac-only. Without a macOS job, CI would show green over an untested engine, which is exactly the "instrument that only ever returned green" failure. Device-only behaviour (MediaSession, folding, platform decoders) cannot run in CI, so it gets captured evidence, following the P1 G4 pattern.

**Claude's discretion:** whether Roborazzi is added now or `runComposeUiTest` captures suffice; fixture tone or noise choice; test names.

---

## D-32 Spike retirement and evolution

**Selected (each item names the commit that does it):**

| Phase 1 artifact | Fate in Phase 2 |
|---|---|
| `shared/.../spike/SpikeDatabase.kt` (production source set) | **Moves to `commonTest`** as a test-only fixture, so the trigram regression tests (P1 D-24 "tests stay") keep running. Production gets the real `MarkoraDatabase` (D-15). Phase 3 re-points `TrigramChecks` at the real `Segment` FTS entity and deletes the spike DB. |
| `androidApp/.../ImportCopier.kt` + `desktopApp/.../DropImport.kt` (twins) | **Merged into `jvmCommon` `VaultStore` plus `AudioSniffer`** (D-29). The fsync, re-verify and temp-file behaviour (WR-03) is kept verbatim. `safeExt(displayName)` is replaced by the sniffed extension, and the display name only seeds the title. `isShareableScheme` (WR-04) stays in androidApp. Both test files move with the code. |
| `MainActivity.ImportViewModel` | Replaced by a durable import job (D-30 owns the mechanism). The share handling grows `ACTION_SEND_MULTIPLE` (D-17). The IN-08 items get fixed here: persist the pending share across recreation, catch the consent-marker `IOException`, sweep stale `*.part` at startup. |
| `desktopApp/.../player/OpusPlayer.kt` | Split into `OpusPcmSource` (decode and seek, unchanged) plus the generic `DesktopAudioPlayer` (Sonic and line, D-21). `OpusPlayerTest` is kept against `OpusPcmSource`. |
| `player/OggOpusReader.kt` | Moves to `:shared` `jvmCommon` (it is needed on Android for the Opus duration probe, D-16). |
| `player/OpusCheck.kt` + the `opusCheck` Gradle task | Generalised to `audioCheck` (any accepted format, routed like the player) and kept as the operator's real-file diagnostic. |
| `player/Tools.kt` (ffprobe/ffmpeg via subprocess) | **Leaves `jvmMain`.** It moves into the `audioCheck` tool and test sources only. The shipping app never shells out to ffmpeg, which users do not have. |
| `ConsentScreen.kt`, `ConsentMarker.kt`, `CONSENT_VERSION` | Kept as they are. Consent becomes the `Consent` route ahead of the navigation graph (D-25). |
| `tools/plaud-probe/` | Deleted in the commit after the Kotlin `PlaudSource` passes the operator's real-account smoke run (P1 D-27). The CI step `plaud-probe self-test` (`ci.yml:73-74`) is removed in the same commit. |
| `AnthropicSdkSpikeTest` | Untouched (P1 D-27: stays until Phase 4 replaces it). |

**Rationale:** P1 D-27 says each spike lives where the product will use it, and anything not kept is deleted with the commit noted. The table gives each artifact one fate and an owner.

**Claude's discretion:** commit granularity and ordering within the waves.

---

## Trust contracts (T-NN; other plans must honour these)

- **T-P01 Format of record.**
  - `AudioBlob.format ∈ {OGG_OPUS, OGG_VORBIS, MP3, MP4_AUDIO, WAV_PCM}` is set only by `AudioSniffer` plus a successful probe, never from MIME, extension or display name.
  - The vault file extension derives from it.
  - Every consumer (player routing, Phase 3 STT upload content-type, Phase 5 Drive upload MIME) reads `format`, not the filename.
- **T-P02 Probe before vault, except Plaud.**
  - Manual and inbox imports reach the vault only after the sniff and probe pass, on the `.part`.
  - Plaud downloads reach the vault on hash verification alone. A probe failure sets `playable=false` and never blocks `safe`.
  - **No code path removes a vault file.** Discarding a staging `*.part` happens through exactly one function in `VaultStore`, so D-14's no-delete check can allowlist that single call site.
- **T-P03 Duration is blob-level and probed once.**
  - `AudioBlob.durationMs` is written by the first device to ingest the blob and is never recomputed on another device.
  - For OGG_OPUS it is granule-exact (`OggOpusReader`) on both platforms.
- **T-P04 The player interface is frozen for Phase 3.** `AudioPlayer{state, load, play, pause, seekTo(ms), setSpeed, positionMs()}`. Phase 3 may add members but may not change these.
  - Speed is pitch-preserving on both platforms.
  - Seek error is ≤ 60 ms on the Mac for every accepted format (measured ≤ 20.3 ms).
  - On Android: Opus, M4A, WAV and Vorbis are within ±100 ms; MP3 uses index seeking.
- **T-P05 Android playback is owned by `PlaybackService`.** No Activity or ViewModel holds an ExoPlayer, and UI connects through `MediaController`.
- **T-P06 Platform engines stay in the host apps.** `:shared` never depends on Media3, JNA, Concentus or Sonic. `:shared:jvmTest` must stay runnable on Linux CI.
- **T-P07 macOS audio tests cannot silently skip.** With `REQUIRE_MACOS_AUDIO=1`, as the macOS CI job sets it, an unavailable AudioToolbox path fails the run.
- **T-P08 Inbox sources are read-only.** The Mac inbox watcher and the Phase 5 Drive Picker never move, rename, modify or delete a source file. "Processed" is tracked only in the DB.
- **T-P09 The vault state is never shown by hue alone.** Every vault state renders an icon shape plus a word at rest. Compose tests assert the word through semantics. Nothing in Phase 2 is styled as L1.
- **T-P10 Licence election is recorded.** JNA is used under Apache-2.0 (Licensee validates the first allowed id, M3). THIRD_PARTY.md §3 says so. No LGPL/GPL decoder or ffmpeg build ever enters the app.

---

## Canonical refs

- `.planning/ROADMAP.md`: Phase 2 SC-2, SC-4; Phase 3 SC-4 (UI-01 boundary).
- `.planning/phases/01-proof-gates-and-scaffold/01-CONTEXT.md`: D-15 (modules), D-25 (Concentus/Sonic), D-26/D-27 (import, spike fate), D-30 (licence gate).
- `.planning/phases/01-proof-gates-and-scaffold/evidence/G4-spikes.md:500-537` (Opus GO on a real Plaud file), `:586-733` (import, Plaud share MIME `audio/mpeg`).
- `.planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md`: WR-03, WR-04, WR-05, WR-06, IN-08, IN-09.
- Source:
  - `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusPlayer.kt`
  - `OggOpusReader.kt`, `DropImport.kt`, `Main.kt`
  - `androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt`, `MainActivity.kt`, `AndroidManifest.xml`
  - `shared/build.gradle.kts`, `desktopApp/build.gradle.kts`
  - `scripts/licence-header-scan.sh`, `THIRD_PARTY.md`, `.github/workflows/ci.yml`
- External:
  - https://developer.android.com/media/media3/exoplayer/supported-formats
  - https://github.com/androidx/media/blob/release/libraries/extractor/src/main/java/androidx/media3/extractor/mp3/Mp3Extractor.java
  - https://repo1.maven.org/maven2/net/java/dev/jna/jna/5.19.1/jna-5.19.1.pom
  - https://github.com/cashapp/licensee/blob/trunk/src/main/kotlin/app/cash/licensee/licenseValidation.kt
  - https://developers.google.com/workspace/drive/picker/guides/desktop-mobile-picker
  - https://groups.google.com/g/google-apps-script-community/c/_W-NKbttfbo
  - https://developer.apple.com/documentation/coreaudiotypes/audio-format-identifiers
- M2 probe source (session scratchpad, not in the repo): `<session scratchpad, not committed>`. The planner ports it to the Kotlin S-AT test.

## Open questions (not answered by a governing doc)

- **Q1 (operator): SC-2's "Google Drive inbox folder" wording.** Under `drive.file` a watched Drive inbox is possible only through Drive for desktop on the Mac. Android gets Drive via the share sheet and the SAF picker, and the OAuth Picker is Phase 5. Does the operator accept "Mac: watched Drive-for-desktop folder; Android: import from Drive via the file picker or share" as meeting SC-2? Or does the operator want the OAuth Picker pulled into Phase 2, which brings D-19's consent-screen and token work forward?
- **Q2 (Phase 3 owner): MP3 timeline offset.** AudioToolbox reported 2016 extra frames (+46 ms) on an ffmpeg/LAME MP3 (M2). ExoPlayer and Deepgram each handle encoder delay their own way. Word timestamps from Deepgram may sit 0-50 ms off on MP3 imports. The fix belongs in Phase 3: measure on the real Plaud MP3 and decide whether to apply a per-format offset. Phase 2 only records `format`.
- **Q3 (planner, minor): the minimum macOS version with AudioToolbox Ogg support** is unknown. It matters only for a public launch on older Macs; the runtime `'Oggf'` probe covers correctness meanwhile.
