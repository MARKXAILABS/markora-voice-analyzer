---
phase: 02-vault-and-import
reviewed: 2026-12-24
depth: standard (part 3: deep)
diff_base: 14586e02cea728869257fd888723ef1cdcff482a
head: 87200c7095a3cac5511cbbb855c7af6cb5bfac4a
files_reviewed: 200
status: fixed
fixed: 2026-12-24 (criticals 8 distinct of 9 and warnings 62 of 62 fixed on the phase branch, each with a red-then-green test where source changed; info 32 not fixed; green CI run 51557771746 on 7bfc89e)
critical: 9
warning: 62
info: 32
reviewers: 5 parallel gsd-code-reviewer agents, one per area (220 changed files; 19 binary fixtures and the schema JSON were not reviewed)
---

# Phase 2 code review

Finding ids are prefixed with the part: P1 Android app, P2 Mac desktop app, P3 shared engine, P4 shared UI/database/build/gate scripts, P5 shared tests.
Two findings were reported twice: P3-CR-02 = P4-CR-02 (provider key in an exception) and P3-WR-10 = P4-CR-01 (mutual duplicates). Distinct criticals: 8.
No reviewer ran Gradle; fixes are verified by tests and CI, not by this report.


---

# Part 1: 


## Phase 2: Code Review Report, part 1 (androidApp)

**Depth:** standard. **Status:** issues_found.

## Summary

Every listed file was read in full (33 of 33), plus the shared code they call: AppGraph, JobRunner, Importer,
LibraryController, SettingsController, PlaudOAuth, PlaudTokenManager, OggDemux, VaultStore (part), AdaptiveShell (part).
Media3 1.11.1 defaults were checked in the resolved AAR bytecode, and exported components and providers in the merged
debug manifest.

This was a source review. No Gradle task, unit test or device test was run, so nothing below was reproduced on a
phone. Where a finding depends on Android OS behaviour rather than on this repo's code, it says so.

**No Critical finding.** No path in this module deletes or overwrites vault audio, marks a recording Safe without the
shared verify pass, or puts a secret or personal value into logcat, prefs or backup.

The most important Warnings:
- WR-01: background downloads can stall, and a worker timeout can cancel work the user is watching.
- WR-02 and WR-03: the wrong recording can play, or keep playing, when switching recordings.
- WR-04: the consent gate can be bypassed by an external intent.

## Narrative Findings (AI reviewer)

## Warnings

### P1-WR-01: The background worker gives no run time to a pass already in progress, and its own timeout cancels a pass the user is waiting on

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt:29-33` (with `AppGraph.kt:119-128`)
**Issue:** `doWork` calls `app.graph.wake(WORKER)` directly. `wake` returns at once when another pass holds `wakeMutex`
(`while (pending.get() && wakeMutex.tryLock())`), and otherwise runs the whole pass inside the worker's own coroutine.
Both cases go wrong:

1. *Worker arrives second.* The user opens the app, which starts an APP_OPEN pass with 30 downloads in `appScope`, then
   leaves the app. The worker fires, `tryLock` fails, `wake` returns and `doWork` reports success within milliseconds.
   The worker is the only thing that entitles the process to run in the background (there is no foreground service,
   D-30). Once Android freezes the cached process, the pass stays frozen holding the mutex, and every later worker run
   ends the same way. Downloads then progress only while the app is open.
2. *Worker arrives first.* The worker's pass is running when the user opens the app or taps Sync now. That wake only
   sets `pending` and returns. At 9 minutes, or when WorkManager stops the worker (network constraint lost),
   cancellation unwinds the pass. `pending` stays true with nobody to run it, so the user's wake is lost, contrary to
   the "no reason is lost" comment. The cancelled job stays `RUNNING` under a lease of up to 5 minutes, and
   `retryAfterLease()` is skipped because it comes after `runDue()`.

Also, contract C-05 requires "unique periodic work `markora-wake` (30 min) **+ one-time on enqueue**". There is no
`OneTimeWorkRequest` anywhere in `androidApp` or `shared`.

**Fix:** Run every pass in the app scope and have the worker wait for it without owning it:
```kotlin
// AppGraph: the pass belongs to `scope`; callers only join it
fun wakeAsync(reason: WakeReason): Job   // returns the running pass's Job when one is in flight

// WakeWorker
if (app.consentAccepted) withTimeoutOrNull(9.minutes) { app.graph.wakeAsync(WakeReason.WORKER).join() }
```
Cancelling `join()` leaves the pass alive, and a worker that arrives second keeps the process running until the pass
ends. Add the contract's one-time work on enqueue, or amend C-05 explicitly.

### P1-WR-02: Two quick Play taps write the same demux temp file, so playback fails or contains the other recording

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt:32-38`, `androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt:54,86`
**Issue:** Every load of a grouped Ogg (all Plaud recordings) copies to the fixed path `cache/playback/current.ogg.part`
and renames it to `current.ogg`. `LibraryController.play` cancels the previous load first (`LibraryController.kt:331`),
but `OggDemux.opusOnly` is a blocking loop with no cancellation check, so the old copy keeps running.
`Files.newOutputStream` opens with TRUNCATE, not append, so both writers share one inode at independent offsets.

**Scenario:** Tap Play on recording A (about 45 MB for an hour), then on B while A is still copying.
- *A finishes first:* A renames `.part` to `current.ogg`. B keeps writing into that same inode, then its own
  `renameTo` fails because `.part` is gone. `runCatching{}.getOrDefault(file)` falls back to the original grouped file,
  which Android's reader cannot decode, so the user sees "Couldn't play this recording" for a healthy file.
- *B finishes first* (B is shorter): B plays `current.ogg` while A is still writing at higher offsets in the same
  inode, so A's pages follow B's audio.

The same path is shared by two `AndroidPlayer` instances (Library, then Settings, then Library builds a new one).
**Fix:** Give each load its own temp name (as `AndroidDecodeCheck` does with a UUID), serialise copies behind a
process-wide `Mutex`, and check for cancellation between pages. The old copy must be cleaned up through the no-delete
allowlist process.

### P1-WR-03: `load()` leaves the previous recording playing, and FILE_MISSING is erased by the `play()` that follows it

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/player/AndroidPlayer.kt:76-82,111-115,152-176`
**Issue:** `load` writes LOADING or ERROR into `_state` but does not touch the controller until the copy is done.
`refresh()`, run every 250 ms while playing, then overwrites `_state` from the controller, which still holds the old
item. `play()` guards only `UNSUPPORTED_FORMAT`.

**Scenario 1 (every switch between Plaud recordings):** A is playing and the user taps Play on B. While B is copied, A
stays audible. Because `loadedId` is already B, B's player bar shows A's position and state.
**Scenario 2:** B's vault file has disappeared since the once-per-process startup check, so its row still reads Safe.
`load` sets `ERROR/FILE_MISSING` and returns, then `LibraryController.kt:334` calls `player.play()` unconditionally.
If A was loaded, A plays on or resumes under B's title. If nothing was loaded, `refresh()` replaces the error with
IDLE. Either way the "Couldn't play this recording" card is lost.

`DesktopPlayer` handles both: `load` starts with `stop()`, and `play()` returns when the status is ERROR.
**Fix:** Start `load` by pausing, stopping and clearing the controller's items on main. Keep a main-thread
`loadError` that `refresh()` respects until the next load, and return from `play()` when any load error is set. Add
device cases for "load a missing file while another plays" and "switch while playing".

### P1-WR-04: An external intent can build the whole graph before consent

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:85-97,156,183-184,192`
**Issue:** `handleOAuthCallback` returns `true` when `!accepted` ("nothing is read"), but both callers then run
`askForNotificationsOnceConnected()`. That launches a coroutine reading `app.graph.plaudAuth`, which builds the graph.
`MainApplication.kt:27` promises "the graph is never built while this is false" (D-26, LEGAL-01).

**Scenario:** Fresh install on Android 13+, consent not given. A web page or app opens
`com.markxailabs.markora:/oauth/callback` (the filter is BROWSABLE). The activity is the task root, notifications are
not granted, and the graph is built behind the consent screen: `vault.db` is created and secrets are read.
`SettingsController.init` also calls `driveAuth.restore()` (`SettingsController.kt:131`), a Play services
authorization request, all before the user has agreed. Any app can do the same by sending the boolean extra
`afterSignIn` to the exported activity.

Rated Warning because no recording or secret is exposed.
**Fix:** Guard the shared function, and make the invariant hold where the graph is created:
```kotlin
private fun askForNotificationsOnceConnected() {
    if (!accepted) return
```
```kotlin
val graph by lazy { check(consentAccepted) { "graph before consent" }; AppGraph.create(...) }
```

### P1-WR-05: In a shared batch, files not yet opened can lose their URI grant when the user leaves

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:217-228`, `androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt:47-62`
**Issue:** The comments say leaving the screen never cuts a copy short because "the importer copies at once". It does
not: `Importer.import` handles sources one at a time (copy, sniff, test-decode, verify, commit), and each
`openInputStream` runs only when its turn comes. Android ties a share intent's read grant to the receiving
activity/task, not to the process.

**Scenario:** Share 20 recordings from a file manager and press Back after a few seconds. MainActivity finishes, the
grant goes, and every file not yet opened throws `SecurityException`, which becomes `GRANT_LOST`: "The import was
interrupted. Share the file again." The originals are untouched and the refusal is reported, but D-17's "copies while
the grant is live" does not hold for a batch. The grant lifetime is documented Android behaviour, not reproduced here.
**Fix:** Open all accepted URIs up front in `sourcesFor` (at most 50) and pass the open streams to the sources,
closing any that are never used. An open descriptor outlives the grant. Test with a provider that refuses opens after
the first call.

### P1-WR-06: The own-provider refusal is bypassed by a user-id prefix in the authority

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt:29-34,57-59`
**Issue:** Android accepts `content://<userId>@<authority>/...`, and `ContentResolver` strips the prefix before finding
the provider. `classify` checks the raw `uri.authority`. For `0` + `@` + `<our package>.<x>` (a user-info prefix before our authority), `startsWith(ownPackage)` is
false, and `resolveContentProvider("0@...")` finds nothing, so `providerPackage` is null. The result is `Accept`, and
the stream is opened with this app's own identity: the confused deputy that T-02-14-1 is meant to stop.

**Impact today is latent:** the merged manifest contains one own provider, `androidx.startup.InitializationProvider`,
which serves no files. The first FileProvider added (export or share) makes the app's private files importable through
a crafted share.
**Fix:** Normalise once and use the result for both the prefix check and the provider lookup:
```kotlin
val authority = uri.authority?.substringAfterLast('@')
```
Better, do it inside `classify` so tests cover it, and add `"0@$OWN.fileprovider"` to `AndroidImportTest`.

### P1-WR-07: "Disconnect Google Drive" does not last when the revoke fails, and a skipped revoke is logged as REVOKED

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt:66-75,95,104-122`
**Issue:** Disconnected is only an in-memory state. If `authorize` or `revokeAccess` fails, the code logs `LOCAL_ONLY`
and sets Disconnected, but the grant still exists in Play services.

**Scenario:** Disconnect while offline. The row reads "not connected". On the next app start,
`SettingsController.kt:131` calls `restore()`, the silent authorization succeeds and the row reads Connected again.
Every wake then resumes `driveInbox.retryPending()`. The user's disconnect was undone without a word. An import
running during the disconnect can do the same at once, because `bearer()` sets Connected on success (line 95).

Separately, when `toGoogleSignInAccount()?.account` is null, the revoke is skipped but line 114 still logs `REVOKED`.
The Mac implementation forgets its stored grant, so only Android has this problem.
**Fix:** Persist a "disconnected by user" flag (not a secret). Set it in `disconnect()` before the revoke, clear it
only after a successful `connect()` or `pick()`, and have `restore()` and `bearer()` refuse while it is set. Log
`REVOKED` only when `revokeAccess` actually ran.

### P1-WR-08: A Drive consent or Picker screen that never answers blocks Drive import, and picks made across a process death are lost silently

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt:162-175`, `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:71-73`
**Issue:**
1. `reply.await()` has no timeout and nothing completes it when the host activity is destroyed for good.
   *Scenario:* audio is playing (the service keeps the process alive), the user opens "Import from Drive", then swipes
   the app away from Recents. The result never arrives. `importingDrive` stays active, so every later tap on "Import
   from Drive" returns at `SettingsController.kt:228` with no message until the process dies. `CustomTabsAuthBrowser`
   does have a timeout for the same situation.
2. If the process is killed behind Google's Picker, the recreated activity gets the result, `deliver` returns false,
   and the code only logs `NOT_WAITING`. The files the user picked are neither imported nor added to the ledger, and
   nothing is shown.

**Fix:** Bound the wait with `withTimeoutOrNull` and fail it with `DriveAuthError("cancelled")` when the launching
activity is destroyed while finishing. In the not-waiting branch, parse the intent with
`getAuthorizationResultFromIntent`, and pass any `pickedIds` to the inbox through the graph once consent is confirmed.

### P1-WR-09: Low storage during the decode check is reported as a damaged file and leaves a large temp file behind

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidDecodeCheck.kt:60-75` (with `PlaybackService.kt:32-38`)
**Issue:** For a grouped Ogg, the check writes a second full copy to `decodecheck-<uuid>.ogg.part` before renaming it.
Any exception becomes `Unplayable("unreadable")`, which the importer reports as "The file is damaged and can't be
played." The `finally` block removes only `copy`, never `copy.path + ".part"`.

**Scenario:** Import a 400 MB Plaud `.ogg` with 600 MB free. Staging takes 400 MB, the demux copy runs out of space,
and a healthy recording is called damaged. A partial of roughly 200 MB stays in the cache under a name nothing reuses,
so each retry has less room. A user told that a file is damaged may discard the original.
**Fix:** Clean up the `.part` file inside `decodableFile` on failure (registered with the no-delete allowlist), and
let an `IOException` from the temp copy reach the importer as a storage failure (`TOO_LARGE`, "Not enough storage")
rather than `DECODE_FAILED`.

### P1-WR-10: Playback continues on the phone speaker when headphones disconnect

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt:51-57`
**Issue:** `ExoPlayer.Builder` never calls `setHandleAudioBecomingNoisy(true)`. In the resolved media3-exoplayer 1.11.1
AAR, only that setter writes the field, so it defaults to false. Audio focus handling does not cover this case.

**Scenario:** The user listens to a private meeting on Bluetooth earbuds in public. The earbuds disconnect, and the
recording continues aloud on the speaker.
**Fix:** Add `.setHandleAudioBecomingNoisy(true)` to the builder.

### P1-WR-11: A temporary Keystore failure is reported as a permanently lost secret, and some failures escape `get()`

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/secrets/KeystoreSecretStore.kt:52-58,140-154`
**Issue:** `openKeystore()` maps failures to `Unavailable`, but opening the provider rarely talks to the Keystore
daemon. The calls that do, `getKey` and `Cipher.init/doFinal`, map every `GeneralSecurityException` to `Corrupt`. That
includes the wrapped `android.security.KeyStoreException` cases Android marks as transient. `ProviderException` is a
`RuntimeException`, so it is not caught and leaves `get()` as a crash-type exception instead of a `SecretRead`.

**Scenario:** The Keystore daemon is briefly busy during a background wake. `PLAUD_GRANT` reads Corrupt, and
`PlaudTokenManager.kt:181` sets `NeedsReconnect`, which `usable()` treats as final for the rest of the process. Sync
stops and the user gets a "reconnect" notification although the stored grant is intact. How often this happens on the
Fold is unknown; the mapping itself is plain from the source.
**Fix:** Keep `Corrupt` for a missing key (`getKey` returns null), `AEADBadTagException`, bad base64 and a short blob.
Map other `getKey` and cipher failures, and `ProviderException`, to `Unavailable`, ideally after one short retry.
Update C-09 to say so.

### P1-WR-12: The host's riskiest branches have no automated test

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:85-97,153-177,189-215`, `androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt:29-33`, `androidApp/src/main/kotlin/com/markxailabs/markora/auth/CustomTabsAuthBrowser.kt:33-64`, `androidApp/src/main/kotlin/com/markxailabs/markora/drive/AndroidDriveAuth.kt:66-176`
**Issue:** A search of all test source sets for `WakeWorker`, `CustomTabsAuthBrowser`, `handleOAuthCallback`,
`AndroidAlertNotifier`, `sourcesFor` and `DriveResolutionHost` finds only `WakeScheduleTest`, which checks the schedule
and never `doWork`. These are untested: the redirect filter and its pre-consent branch, delivery after process death,
abandon and timeout, the worker's consent gate, holding a share until consent, and the whole Drive resolution flow.
WR-01, WR-04, WR-07 and WR-08 all sit in these branches. The project's rules treat untested trust-boundary paths as high
priority.
**Fix:** Move the redirect decision (action, scheme, path, accepted → IGNORE / DELIVER / COMPLETE) into a pure
function with JVM tests, as `classify` and `driveStateFor` already are. Add JVM tests for the `CustomTabsAuthBrowser`
companion (deliver, abandon, replace). Add a device test that a pre-consent redirect creates no `vault.db`; it needs a
clean install.

## Info

### P1-IN-01: If the sign-in tab cannot open, "Connect Plaud" does nothing for up to 10 minutes

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:134-144`, `androidApp/src/main/kotlin/com/markxailabs/markora/auth/CustomTabsAuthBrowser.kt:33-43`
**Issue:** `pausedWhileSigningIn` is sampled only in `onPause`. If the user leaves the app while client registration is
still on the network, `open()` starts waiting after `onPause` and launches the tab from the background, which Android
can block without an exception. On return the flag is false, so `abandon()` is not called, and `connectPlaud()` ignores
taps until the timeout. The code path is verified; the blocked launch was not reproduced.
**Fix:** Require a resumed activity before launching, otherwise throw `IOException`, or abandon any wait that already
exists in `onResume`.

### P1-IN-02: Reopening from Recents can import an old share again

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:104`
**Issue:** The "import once" guard relies on `savedInstanceState`. When a task whose root is the SEND intent was
finished and is reopened from Recents, the intent returns with a null bundle and `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`.
The share is then reported as already in the library or, with the grant gone, as a false "The import was interrupted".
**Fix:** Ignore share intents that carry `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`.

### P1-IN-03: `getForegroundInfo()` is never used

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/work/WakeWorker.kt:35-48`
**Issue:** WorkManager calls it only for expedited work, and no request is expedited. D-30's "workers still provide a
notification for older Android versions" is therefore met only on paper, and the code is untested.
**Fix:** Remove it and amend D-30, or use it with the one-time work from WR-01.

### P1-IN-04: Tapping the playback notification does nothing

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/player/PlaybackService.kt:58`
**Issue:** `setSessionActivity` is not called. Media3 1.11.1's `DefaultMediaNotificationProvider` uses
`session.getSessionActivity()` as the content intent, which is null here.
**Fix:** Set an immutable `PendingIntent` for `MainActivity`.

### P1-IN-05: `WakeScheduleTest` can fail while the real worker is running

**File:** `androidApp/src/androidTest/kotlin/com/markxailabs/markora/work/WakeScheduleTest.kt:27`
**Issue:** The test asserts `ENQUEUED` on the live production schedule. Periodic work can start as soon as its
constraints are met, so on a fresh install or during a 30-minute wake the state is `RUNNING`.
**Fix:** Accept `ENQUEUED` or `RUNNING`; the count, interval and constraint checks carry the contract.

## Drift Findings (drift.py, advisory)

Command: `python3 ~/.claude/custom/drift/drift.py --base 14586e02cea728869257fd888723ef1cdcff482a --json -- . ':!.planning/'`
(exit 0). Repo-wide `total_findings` 35; `by_kind` clone 33, empty-catch 2; `truncated` 0; suppressed 0. One finding
involves this slice. The other 34 belong to the other reviewers' files and were not verified here.

- clone, `SanitiseTitleDeviceTest.kt:22` and `SanitiseTitleSpacesTest.kt:19` → dismissed: intentional. The same
  assertions must run on Android's ICU regex engine and on the JVM. If it recurs, add to `.drift-allowlist`:
  `androidApp/src/androidTest/**/SanitiseTitleDeviceTest.kt device twin of the JVM test (ICU regex)`.

## Checked and not reported

- **Exported PlaybackService:** Media3 1.11.1 does ship `DEFAULT_UNTRUSTED_PLAYER_COMMANDS` as read-only, which
  matches the manifest comment.
- **Wake lock for playback:** unset `wakeMode` resolves to local in 1.11.1 when the stuck-player timeouts are at their
  defaults, so no explicit call is needed.
- **Backup:** `allowBackup=false`, all nine domains are excluded in both sections, and secrets are in
  `noBackupFilesDir`.
- **OAuth state:** `PlaudOAuth` checks `state` before reading `error` or `code`, and the pending entry is single use.
- **Log lines in this module:** counts, enum words, status codes and exception class names only.


_Reviewer: Claude (gsd-code-reviewer), part 1 of 5_
_Depth: standard_

---

# Part 2: Android app


## Phase 2: Code Review Report, part 2 (macOS desktop module)

**Depth:** standard. All 28 listed files were read in full. Shared callers and callees were read to verify the findings.

## Summary

No path in this slice deletes or overwrites audio, marks a recording Safe without verified bytes, or logs a secret.
The Keychain store's CoreFoundation ownership is balanced. The AudioToolbox struct offsets and buffer bounds are correct.
The loopback listener binds 127.0.0.1 only, and `state` and PKCE are checked in shared code.

The defects are in three places:

- **Player lifecycle:** a native handle can be freed while another thread uses it, and a load can finish after close.
- **Opus error handling:** hostile packets raise an `Error` that nothing catches.
- **Loopback listener:** one stray or half-sent local request defeats the sign-in.

Gradle tests were not run (CI owns them). Two scratch probes were run outside the repo on JDK 21, and their results are quoted in WR-02 and WR-04.

## Drift Findings (drift.py, advisory)

- Command: `python3 ~/.claude/custom/drift/drift.py --base 14586e02cea728869257fd888723ef1cdcff482a --json -- desktopApp`, exit 0. It was limited to this slice, not the whole repo diff.
- `total_findings: 0`, `by_kind: {}`, `truncated: 0`, suppressed: 0.

## Narrative Findings (AI reviewer)

## Critical Issues

### P2-CR-01: `stop()` frees the native decoder while the playback thread may still be using it

**Classification:** BLOCKER
**File:** `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/DesktopPlayer.kt:178-192` (with `AudioToolboxDecoder.kt:74-86,101-103`)

**Issue:** The class comment says the playback thread owns the decoder, but `stop()` closes it from the caller's thread. `AudioToolboxDecoder.close()` calls `ExtAudioFileDispose(file)`, and `read()` and `seekToFrame()` have no closed check. A late call therefore passes a freed `ExtAudioFileRef` to AudioToolbox. That is a native use-after-free, which can kill the JVM and which no `catch` can handle. Two routes reach it:

1. **Concurrent stops.** The first `stop()` takes `worker`, sets it to null and joins. A second `stop()` in that window sees `worker == null`, skips the join and goes straight to `decoder?.close()` while the thread is still inside `ExtAudioFileRead`.
2. **Timed join.** `t?.join(JOIN_MS)` returns after 2 s whether or not the thread ended, and the decoder is closed anyway. After `outputFactory().also { it.open(...) }` (line 235) the loop reads the decoder (line 246) without rechecking `generation`. A slow line open followed by a stop therefore ends in a read on a freed handle.

**Failure scenario:** An m4a is playing. The user starts another recording, so `load` → `stop()` runs on a Default thread. The user then opens Settings, so `AdaptiveShell.kt:215` → `player.close()` → `stop()` runs on the UI thread. The second call frees the handle while the worker is mid-read.

Both routes were verified by reading the code. They depend on timing, and no crash was reproduced.

**Fix:** Let the playback thread close what it owns, and never close from `stop()`:

```kotlin
// run(): in the existing finally
} finally {
    out?.close()
    dec.close()
}
// stop(): generation++, playing = false, seekTarget = null, decoder = null, worker = null, signalAll().
// No decoder.close(). The join is then optional, which also removes the up-to-2 s wait on the UI thread.
```

Also recheck `generation` after `open()`, so a stopped player does not start the line.

## Warnings

### P2-WR-01: A load that finishes after `close()` or a newer `load()` still installs itself and plays

**Classification:** WARNING (high)
**File:** `DesktopPlayer.kt:94-124`

**Issue:** `load()` reads `generation` at line 120, after the decoder has been opened, not when the load starts. It cannot tell that it was superseded.

**Failure scenarios:**

- **Close during load.** The user presses Play and then opens Settings while the file is opening. For Opus, `OggOpusReader`'s constructor reads and CRC-checks every page first. `close()` runs, but the load belongs to `LibraryController.play` in the app scope and is not cancelled. It then starts a worker, sets READY, and `player.play()` starts sound. The composable that owned this player is gone, so nothing on screen can pause it. Returning to the library creates a second player that can play over it.
- **Overlapping loads.** `play()` cancels the previous load but does not join it. If load A is already past `withContext` when load B's `stop()` runs, A installs itself under B's generation. B then overwrites `decoder` and `worker`. Both workers match the current generation and share `playing`, so both play.
- **Leaked decoder.** If the load is cancelled during `openDecoder`, `withContext` throws and discards the opened decoder. `AudioToolboxDecoder` has no cleaner, so its native handle is never disposed.

**Fix:** Take a ticket when the load starts, and close the decoder on every path that does not install it:

```kotlin
val gen = lock.withLock { generation } // right after this load's own stop(); better: have stop() return it
var dec: PcmDecoder? = null
try {
    withContext(Dispatchers.IO) { dec = openDecoder(file) }
    lock.withLock {
        if (gen != generation) return // superseded or closed
        /* install dec, start the worker */
        dec = null
    }
} finally { dec?.close() }
```

`load` and `close` should also set LOADING, ERROR and IDLE under the lock, and only while `gen` is current.

### P2-WR-02: Malformed Opus packets raise `AssertionError`, which the decoder, the player and the import check all miss

**Classification:** WARNING (high: untrusted decoder input)
**File:** `OpusDecoder.kt:91-95,106-112`; `DesktopDecodeCheck.kt:28-34`; `DesktopPlayer.kt:274-278`

**Issue:** `read()` is documented as "Never throws for a malformed packet", but it catches only `OpusException`. The vendored Concentus throws `java.lang.AssertionError` from `Inlines.OpusAssert` (`Inlines.java:38-41`) and `IllegalArgumentException` for `OPUS_BAD_ARG`. `AssertionError` is an `Error`, so the `catch (e: Exception)` blocks above it miss it too.

**Evidence:** A 60 s fuzz of the vendored decoder, using the same call shape as `read()`, ran 1,696,725 decodes. It raised 254 `AssertionError` (first one: `silk_decode_core` → `silk_SMULWW` → `OpusAssert`) and 287,275 `OpusException`.

**Failure scenarios** for an Ogg/Opus file with valid page CRCs and such a packet:

- **Import.** `check()` throws instead of returning `Unplayable`. The error leaves `Importer.import`, so the whole batch stops, the remaining files are not imported, and no import notice is posted.
- **Watched folder.** `DriveInbox` and `AppGraph.runOnce` also catch only `Exception`. The error escapes `wake()` and ends the `syncTicker` coroutine (`MacChrome.kt:93-98`), so 30-minute background sync stops until the app restarts.
- **Playback.** The worker dies without `fail()`. The status stays PLAYING, the position freezes, and pause and play do nothing.

**Fix:** Convert it at the one place that calls Concentus, so every caller is covered. The codec state may be inconsistent after an assert, so replace the decoder too:

```kotlin
try {
    decoder.decode(pk.data, 0, pk.data.size, frame, 0, n, false)
} catch (e: OpusException) {
    conceal(n)
} catch (e: RuntimeException) { // OPUS_BAD_ARG, index errors
    resetAndSilence(n)
} catch (e: AssertionError) {   // Concentus OpusAssert
    resetAndSilence(n)          // new ConcentusDecoder(RATE, channels); frame.fill(0, 0, n * channels)
}
```

Apply the same catches in `conceal`. Add a test with a packet that triggers the assert.

### P2-WR-03: The first request to `/callback` ends the sign-in, even with no or a wrong `state`

**Classification:** WARNING (high: trust boundary)
**File:** `LoopbackAuthBrowser.kt:56-60`

**Issue:** Any `GET /callback` completes the one-shot `result`, including one with no parameters. The state check happens later in shared code, after the listener has already used up its single answer. This is not a token-theft hole, because `state` and PKCE still hold. It does let any stray request cancel a genuine sign-in.

**Failure scenario:** On a Plaud reconnect the listener reuses the previous port (line 33). An old tab at `http://127.0.0.1:<port>/callback?code=old&state=old` is reloaded, for example by the browser restoring its session. The sign-in is rejected as `STATE_MISMATCH` and the pending entry is removed. When the user then approves in the new tab, that callback is ignored, yet the page still says "You can close this tab and return to …". A local process or web page that finds the port can do the same. `LoopbackAuthBrowserTest.onlyTheFirstCallbackCounts` locks in the current behaviour.

**Fix:** `open(authorizeUrl)` already receives the URL that carries `state`. Store the expected value before opening the browser, complete `result` only when the callback's `state` matches (constant-time compare), and answer anything else with 400 while still waiting. Keep the shared check as it is.

### P2-WR-04: One half-sent local request blocks the loopback server, so the real callback is never answered

**Classification:** WARNING (high: unexpected requests at the redirect)
**File:** `LoopbackAuthBrowser.kt:51-54`

**Issue:** No executor is set, so `HttpServer` handles each exchange on its single dispatcher thread. A client that connects and sends an incomplete request line holds that thread, and the JDK sets no request timeout by default.

**Evidence:** On JDK 21.0.13.1, with the same server setup, one socket sent a single byte. A complete `GET /callback` sent after it then timed out (`SocketTimeoutException` after 3 s). `stop(0)` still returned.

**Failure scenario:** A local port scanner or security agent touches the port during sign-in. The user approves in the browser, the tab hangs, and the app waits until the 10-minute timeout.

**Fix:** Give the server its own daemon pool and shut it down with the session:

```kotlin
private val pool = Executors.newCachedThreadPool { r -> Thread(r, "auth-loopback").apply { isDaemon = true } }
init { server.executor = pool; /* createContext, start */ }
override fun close() { server.stop(0); pool.shutdownNow() }
```

Add a test that holds a partial request open and asserts that the real callback still completes.

### P2-WR-05: Dropped or picked items that are not regular files vanish without a message

**Classification:** WARNING (high: silently swallowed input errors)
**File:** `MacChrome.kt:82-90`; callers `Main.kt:158,182,217-222`

**Issue:** `importSourcesFor` drops folders, symlinks, missing files and bad URIs with `return@mapNotNull null` and returns no count. `LibraryController.import` returns silently when the list is empty. Skipping them is intended (T-02-11-4); hiding it is not.

**Failure scenario:** The user drags a folder of 30 recordings onto the window. The overlay says "Drop audio files to import", `onDrop` returns true, and nothing happens. If the user drops five files and one is a symlink, the notice reports four, with no hint that one was skipped.

**Fix:** `LibraryController.import(sources, refused)` already accepts host-side refusals. Return the skipped count and pass it on:

```kotlin
val sources = importSourcesFor(uris)
g.library.import(sources, List(uris.size - sources.size) { RefuseReason.NOT_AUDIO })
```

A dedicated reason with copy such as "Folders can't be imported" would be clearer.

### P2-WR-06: `audioCheck` prints the full file path when an Ogg file cannot be opened

**Classification:** WARNING
**File:** `AudioCheck.kt:19-23`

**Issue:** The failure branch calls `decodePathFor(path)` again. For `.ogg` and `.opus` that opens the file, so if opening was the original failure it throws again from inside `getOrElse`, uncaught.

**Failure scenario:** `--audio-check "<home>/Call with Example Person.ogg"` with a missing or unreadable file prints a stack trace beginning `java.io.FileNotFoundException: <home>/Call with Example Person.ogg (No such file or directory)`. The promised `AUDIOCHECK … ok=false` line never appears. This breaks the file's own rule (T-12, "never the file name"), and this output is captured as evidence.

**Fix:** Compute the route once and safely, for example `val route = runCatching { decodePathFor(path).name }.getOrDefault("n/a")`, and print `route` in the failure line.

### P2-WR-07: The real audio output and most player transitions have no test

**Classification:** WARNING (high: untested paths)
**File:** `DesktopPlayerTest.kt:22-31,37-172`; code under test `DesktopPlayer.kt:39-69,140-147,234-239,244-272`

**Issue:** Every player test uses `CountingOutput`, which accepts all frames at once and always reports `queuedFrames() == 0`. A search of `desktopApp/src/jvmTest` finds no use of `SourceDataLineOutput`, `.pause()` or `OUTPUT_UNAVAILABLE`. These paths are therefore never run:

- pause and resume
- partial writes and back-pressure (`n == 0`)
- draining the queue before ENDED
- position while frames are queued
- a failing output device
- a seek or speed change during playback
- `load` or `close` during another load, which is where CR-01 and WR-01 sit

**Failure scenario:** A regression that drops the unsent tail of a chunk, or ends playback before the queue drains, passes CI.

**Fix:** Add a fake output with a bounded queue that the test drains by hand, plus one whose `open` throws. Cover the list above, including `close()` while `openDecoder` is held. The Keychain `Corrupt` branch (`KeychainSecretStore.kt:51`) is also untested.

## Info

### P2-IN-01: The Chrome launch puts the sign-in URL in a process argument list

**File:** `DesktopPlatform.kt:114`
**Issue:** `open -a "Google Chrome" <url>` exposes `state` and the PKCE challenge in the process list while `open` runs. The log line at 119-120 deliberately hides the same values. The PKCE verifier is not exposed, so a code cannot be redeemed with this alone.
**Fix:** Accept and note it for a single-user Mac, or revisit it before a public launch.

### P2-IN-02: "Never into a build cache" does not hold for the Drive client secret

**File:** `desktopApp/build.gradle.kts:32`
**Issue:** `outputs.cacheIf { false }` covers only the generator task. `gradle.properties` sets `org.gradle.caching=true`, and the generated source feeds the cacheable Kotlin compile task, whose class output holds the constant. No cache contents were inspected. RFC 8252 treats a Desktop-app client secret as non-confidential, so this is an inaccurate comment rather than a leak of a user secret.
**Fix:** Correct the comment, or disable caching for `compileKotlinJvm` when a secret is set.

### P2-IN-03: `filesStayInDataDir` fails if the real app is running

**File:** `DesktopPlatformTest.kt:91-106`
**Issue:** The test compares the entry count and modified time of the operator's real data directory before and after. A running Markora that creates or removes a file there during the test, such as a database journal, fails it for an unrelated reason.
**Fix:** Assert only that everything created is under the temporary directory, or skip the snapshot while `instance.lock` is held.

## Checked, no finding

- **Keychain:** every created CF object is released once, the copied `CFData` is released in `finally`, and errors carry the OSStatus only.
- **AudioToolbox:** the `AudioStreamBasicDescription` and `AudioBufferList` offsets match the 64-bit layout, more than two channels are refused, and each read is capped to the buffer.
- **Opus buffers:** `samplesIn` caps a packet at 5,760 samples, which matches the frame buffer.
- **Single instance:** the lock avoids the POSIX close-drops-lock trap and is tested with a second process.
- **Import sources:** opened read-only with `NOFOLLOW_LINKS`, and never moved or deleted.


_Reviewer: Claude (gsd-code-reviewer)_
_Depth: standard_

---

# Part 3: Mac desktop app


## Phase 2, Part 3: Code Review Report (engine, `shared/src/jvmCommonMain`)

**Depth:** deep. **Files:** all 31 listed files were read in full. For `core/*`, `VaultDbFactory.kt` and `PlatformServices.kt` the import lines were filtered out of the output; everything else was read whole.
**Also read to trace call chains:** the DAOs, `VaultState.kt`, `PlaudSource.kt`, `ProviderKeys.kt`, `02-CONTRACTS.md`, both hosts' wake code (`Main.kt`, `MacChrome.kt`, `WakeWorker.kt`, `MainActivity.kt`), `KeychainSecretStore.kt`, `AndroidDecodeCheck.kt`, parts of `DesktopPlayer.kt` and `AppGraphE2ETest.kt`.
**Not run:** Gradle and the test suite (CI owns those). CR-01 and CR-02 were reproduced with a small Java program outside the repo, against the compiled classes and the cached OkHttp 5.5.1 jar. Every other finding is from reading the source.

Paths below are relative to `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/`. Classification: Critical = BLOCKER, Warning = WARNING.

## Summary

The core Safe path held up. No path was found that overwrites or deletes a stored audio file, or that marks a recording Safe without a read-back SHA-256 and length check:

- **Resume:** a partial is resumed only with a pinned ETag (`Range` + `If-Match`). A 200 answer discards the partial and starts fresh; 412, 416 and a wrong `Content-Range` restart from zero; a short body is kept and resumed.
- **Promotion:** the move is atomic, happens after verification, and precedes the DB transaction. A crash between the two causes a re-download that reuses the stored file.

The defects are around that core: an unbounded re-download loop, a hang on malformed input, one secret leak, and several cases where work silently stops.

### Commit 481b45e (`AppGraph.retryAfterLease`)

| Question | Result |
|---|---|
| Double claim by two runners | Not possible. `JobDao.claim` is one conditional UPDATE, and wakes are serialised by `wakeMutex`. |
| Negative delay | Not possible in practice: the query returns only `leaseUntilMs >= now`, and `delay` returns at once for a negative value. |
| Duplicated retry | No. One slot, set by `compareAndSet`; a losing timer is cancelled. The worst case is one extra sync. |
| Scope cancelled | Correct: the timer dies with the app scope. |
| **Lost retry** | **Yes.** The timer is armed only when `runDue()` returns normally. See WR-01. |
| Scope of the fix | It covers expired leases only. A job waiting on its own backoff has the same problem. See WR-02. |

## Drift Findings (drift.py, advisory)

Command: `python3 ~/.claude/custom/drift/drift.py --base 14586e02cea728869257fd888723ef1cdcff482a --json -- shared/src/jvmCommonMain ':!.planning/'`, exit 0. The pathspec was narrowed to this slice. `total_findings` 8, `by_kind` clone 7 and empty-catch 1, truncated 0, suppressed 0.

- `SettingsController.kt:286` vs `SettingsUiTest.kt:75` -> dismissed: a `when` over a sealed type, not shared logic.
- `SettingsController.kt:167` vs `:205` -> dismissed: one-line delegates.
- `SettingsController.kt:300` vs `KeyTestClient.kt:1` -> dismissed: unrelated enum mappings.
- `SettingsController.kt:186` vs `:225` -> dismissed: same try/log shape, different acts.
- `VaultFs.kt:24` empty catch -> dismissed: directory fsync is best effort by contract C-04, with the startup check as backstop.
- `LoopbackDriveAuth.kt:211`, `:148`, `:222` vs `PlaudTokenManager.kt:153`, `:172`, `:212` -> IN-05.

## Narrative Findings (AI reviewer)

## Critical Issues

### P3-CR-01: A malformed WAV header puts the sniffer in an infinite loop and can stop all syncing for good

**File:** `importer/AudioSniffer.kt:69-86` (line 82)
**Issue:** `off += 8 + len.toInt() + (len and 1).toInt()` converts an unsigned 32-bit chunk length to a signed `Int`. For `len = 0xFFFFFFF8` that is `8 + (-8) + 0 = 0`, so `off` never moves and `while (off + 8 <= head.size)` never ends. The `if (off < 0)` guard does not catch it. The loop has no suspension point, so it cannot be cancelled.
**Reproduced:** a `RIFF....WAVE` head whose first chunk is `JUNK` with length `0xFFFFFFF8` was still running after 5 s; the same head with length 16 returned `null` at once.
**Failure scenario:** the file sits in the Mac's watched folder. `runDriveInbox` scans it inside `wake()`, which holds `wakeMutex`, so no sync or download runs again. The ledger row stays `FETCHING`, so the next launch hangs the same way. On Android, any app can share such a file: the import never finishes, posts no notice, and holds a core at 100%. `VaultVerify.verify` uses the same sniffer on non-Ogg downloads (`vault/VaultVerify.kt:66`).
**Fix:** do the arithmetic in `Long` and require progress. Add a unit test for lengths `0xFFFFFFF8` and `0xFFFFFFF0`.
```kotlin
val next = off + 8L + len + (len and 1)
if (next > head.size) return null
off = next.toInt()
```

### P3-CR-02: A pasted Anthropic key with an invisible character is written in full to the log, and crashes the Android app

**File:** `settings/KeyTestClient.kt:31-45`; `app/SettingsController.kt:257-268, 277-282`
**Issue:** `ProviderKeys.check` rejects only whitespace and length, so a key containing, for example, a zero-width space (U+200B) is stored. `KeyTestClient` sends it as the `x-api-key` header. OkHttp rejects the character with an `IllegalArgumentException` whose message contains the full header value; it hides the value only for `Authorization` and the cookie headers. `KeyTestClient` catches only `IOException`, `runTest` catches nothing, and the hosts' app scope has no exception handler.
**Reproduced:** `ProviderKeys.check` returned `SAVED` for a fake key ending in U+200B. OkHttp 5.5.1 then threw `Unexpected char 0x200b at 24 in x-api-key value: <the whole fake key>`. Ktor 3.6.2's OkHttp engine adds headers through the same `Request.Builder.addHeader` (checked with `javap`).
**Failure scenario:** the user copies a key from a web page that includes a zero-width character and taps "Save and test key". On Android the uncaught exception crashes the app and logcat records the key. On the Mac the default handler prints it to stderr, which is the captured app log. The key is already stored, so every later test repeats it.
**Fix:** accept only printable ASCII (`0x21..0x7E`) in `ProviderKeys.check`. In `KeyTestClient`, also catch `IllegalArgumentException`, log the class name only, and return `REJECTED`. Add a `PrivacyLogTest` case that puts U+200B in the sentinel key.

### P3-CR-03: A download that always fails verification is fetched and quarantined again on every sync, until the disk is full

**File:** `sync/SyncEngine.kt:220`; `vault/DownloadJob.kt:126-131`; `vault/VaultStore.kt:181-194`
**Issue:** a rejected download is moved to `quarantine/<ms>-<id>.part` and the job ends `FAILED/VERIFY_FAILED`. Every sync then calls `enqueue` for every not-safe recording, which returns the job to `QUEUED` with attempt 0. The same wake downloads the whole object again and quarantines another full copy. Nothing compares the new bytes with the copy already held, nothing slows the loop, and nothing ever removes quarantined files.
**Failure scenario:** Plaud serves one file the verifier rejects every time (no end-of-stream page, an unsupported format, a duration in neither unit). Syncs run every 30 minutes on both hosts, so that file is downloaded up to 48 times a day. A 14 MB recording adds about 670 MB a day. If Plaud changes its container for the whole library, every recording does this at once. The disk fills to the 200 MB margin, after which all new recordings stop at `DISK_FULL` and imports are refused. On the phone it also uses mobile data.
**Contract note:** D-07 says every sync re-queues anything not safe. The unbounded cost comes from combining that with D-13's keep-everything quarantine, so the fix needs a small contract change.
**Fix:** do not automatically re-queue `VERIFY_FAILED` on every sync. Re-queue it on the user's "Download audio again", or after a long delay (for example 24 h). In `quarantine`, when a copy with the same SHA-256 is already held, discard the staging file instead of keeping a second one. Add a test that runs three syncs over a permanently bad object and asserts one quarantined file.

## Warnings

### P3-WR-01: The lease retry from 481b45e is never armed when a wake is cancelled, which is the routine Android case

**File:** `app/AppGraph.kt:119-128, 163-164`; `jobs/JobRunner.kt:62-84`
**Issue:** `retryAfterLease()` runs only after `runDue()` returns. `WakeWorker.kt:31` wraps the wake in `withTimeoutOrNull(9.minutes)`. When that fires mid-download, `runDue()` throws `CancellationException`, `finish` is never called, the job stays `RUNNING` with up to 5 minutes of lease, and no timer is set. `pending` is lost too: a wake that arrived meanwhile only set the flag and returned, and nobody reads it after the cancellation. The same skip happens when a DB call in `claim`, `renewLease` or `finish` throws; that also cancels the other download in the batch.
**Failure scenario:** the periodic worker is downloading. The user opens the app, whose wake only marks `pending`. At 9 minutes the worker times out. The app is open and in front, but downloads stop until the next tap or the next 30-minute worker run.
**Fix:** run the pass in the app scope and let callers only wait for it (`scope.async { … }.await()`), so a caller's timeout never cancels it. Also arm the timer in a `finally` under `NonCancellable`, and release the lease when the handler is cancelled. Add a test that cancels a wake mid-download and expects the job to resume without another wake.

### P3-WR-02: A retry's backoff time is stored but nothing wakes the app when it arrives

**File:** `jobs/JobRunner.kt:55-66, 88-93`; `app/AppGraph.kt:137-145`
**Issue:** a failed attempt is queued for +30 s, +60 s and so on, but `runDue` never tries a job twice in one pass and no timer exists for `nextRunAtMs`. The next automatic wake is up to 30 minutes later. This is the same root cause 481b45e fixed for leases only. "Sync now" and "Retry download" do not help either: `requeueIfNotSafe` resets only `FAILED`, `BLOCKED` and `DONE`, so a `QUEUED` job deep in backoff keeps its wait of up to about 4 hours.
**Failure scenario:** Wi-Fi drops for 5 s mid-download with the app open. The row sits at "Waiting" for up to 30 minutes instead of 30 s.
**Fix:** arm the one timer for the earliest of the live leases and the future `nextRunAtMs` of `QUEUED`/`WAITING_REMOTE` jobs. On a user-initiated wake or retry, set `nextRunAtMs = now` for `QUEUED` jobs.

### P3-WR-03: Connecting or reconnecting Plaud starts nothing, and downloads parked on sign-in stay parked

**File:** `app/SettingsController.kt:149-164, 186-202`; `vault/DownloadJob.kt:184`
**Issue:** a successful connect only writes a log line. The first half is known (WINDOWS #34, open, marked "Blocks ship") and is still unfixed at this head. The second half is new: jobs that hit the expired grant are `WAITING_REMOTE` for 30 minutes, and neither a sync nor "Retry download" moves them (`requeueIfNotSafe` skips that state).
**Failure scenario:** the user reconnects and taps "Sync now". The list refreshes, but the parked recordings keep saying "Waiting for Plaud" for up to 30 minutes plus the wait for the next wake.
**Fix:** on `Connected`, set `nextRunAtMs = now` for `WAITING_REMOTE` jobs with `errorKind = 'AUTH'`, then call `wake`. Do the same for Drive connect.

### P3-WR-04: Cancelling during a token refresh can lose the rotated Plaud refresh token

**File:** `plaud/PlaudTokenManager.kt:96-132`
**Issue:** Plaud rotates the refresh token on `/token`. Between the server's reply and `store.put` (line 127) the coroutine can be cancelled, and `put` itself starts with a `withContext`, which checks for cancellation first. The new pair is then dropped and the old, spent token stays stored.
**Failure scenario:** the Android worker's 9-minute timeout, or Quit on the Mac, lands during a refresh. The next refresh is often 30 minutes later. If that is outside Plaud's reuse window, the result is `invalid_grant` and the user must sign in again; the class comment says a replay revokes the whole grant.
**Fix:** run the token POST, the persist and the in-memory update in `withContext(NonCancellable)`.

### P3-WR-05: Reconnect reuses a client id that Plaud has already refused

**File:** `plaud/PlaudOAuth.kt:85-89`; `plaud/PlaudTokenManager.kt:134-137`
**Issue:** `invalid_client` moves the state to NeedsReconnect but leaves the grant stored. `connect()` then takes `clientId` from that stored grant whenever the redirect matches. On Android the redirect is a constant, so it always matches.
**Failure scenario:** Plaud drops the registered client. "Reconnect Plaud" opens `/authorize` with the dead client id every time and can never succeed. Only Disconnect followed by Connect gets out, and nothing tells the user so.
**Fix:** when the refusal is `invalid_client`, mark the stored client id unusable (for example, persist the grant with an empty `clientId`) so `connect()` registers again.

### P3-WR-06: An unreadable Plaud grant stops syncing without any alert

**File:** `app/AppGraph.kt:155`; `plaud/PlaudTokenManager.kt:181-187`
**Issue:** `runOnce` syncs only when the grant reads `Present`. The code that turns `Corrupt` into NeedsReconnect sits in `PlaudTokenManager.read()`, which is reached only through a sync or a due download. With `Corrupt` and no due job, neither runs.
**Failure scenario:** the Android Keystore key is lost, so the grant reads `Corrupt`. Every recording is already Safe. Settings shows "Plaud not connected", no banner or notification appears, and new recordings stop arriving. T-17 says auth loss is never silent.
**Fix:** treat only `Missing` as "never connected". For `Corrupt`, call into the token manager so it raises NeedsReconnect.

### P3-WR-07: One failing step in a wake blocks every later step, and storage errors never reach the user

**File:** `app/AppGraph.kt:147-171`; `sync/SyncEngine.kt:230-237`
**Issue:** the startup check, legacy adoption, sync, downloads and Drive share one `try`. `started` is set only after the first two succeed, so a repeatable exception there blocks sync and downloads on every wake. WINDOWS #48 records two real cases of this shape. Any non-`PlaudError` from `syncOnce`, such as a SQLite error on a full disk, also skips `runDue()`. That error is logged only: the `STORAGE` error kind in contract C-03 is never written anywhere.
**Failure scenario:** SQLite cannot write because the disk is full. Sync fails on every wake, `sync_state` still shows the last good result, and no banner appears.
**Fix:** give each step its own catch, rethrowing `CancellationException`. Write `lastErrorKind = STORAGE` when a sync ends in a database exception.

### P3-WR-08: An I/O or database error during import crashes the Android app and drops the rest of the batch

**File:** `importer/Importer.kt:147-150, 215-256`; `app/LibraryController.kt:313-319`
**Issue:** `importOne` has no catch around the sniff, `vault.commit` or `record`. `copyToStaging` handles write errors, but a full disk can also surface at `fsync` or the move, and SQLite can fail in `record`. The exception leaves `import`, and `LibraryController.import` launches it with no handler.
**Failure scenario:** ten files are shared while the disk is nearly full. The third fails at `fsync`. The app crashes on Android; on the Mac only a stack trace is printed. Files 4 to 10 are never tried and no import notice appears.
**Fix:** in `importOne`, catch `Exception` (rethrow `CancellationException`), log the class name, and return a refusal, so that every source gets one outcome.

### P3-WR-09: Saving or removing a key crashes, or fails silently, when the secret store refuses

**File:** `app/SettingsController.kt:257-275`
**Issue:** `saveKey`, `testKey` and `removeKey` launch without a catch. `KeychainSecretStore.put` and `remove` throw `KeychainException` when the Keychain is locked or access is denied.
**Failure scenario:** on a Mac with a locked Keychain the user taps "Save and test key". The dialog closes, the key is not stored, and the row shows no error. An equivalent store failure on Android crashes the app.
**Fix:** catch non-cancellation exceptions in the three launches and set the row to `STORAGE_LOCKED`.

### P3-WR-10: Two identical Plaud recordings can each be marked a duplicate of the other, so both vanish from the library

**File:** `vault/DownloadJob.kt:155-159`
**Issue:** `setDuplicateOf` does not check whether the chosen original is itself marked as a duplicate. The comment accepts the wrong one being marked, but not a cycle.
**Failure scenario:** A is discovered before B and their bytes are identical. B commits first, because A had a network retry, so A is marked a duplicate of B. Later the file is lost, and the startup check re-queues both. When B commits again, `firstByAudio` returns A, the earliest-discovered row, so B is marked a duplicate of A. The library query shows only rows with `duplicateOfId IS NULL`, so neither appears, although the audio is safe on disk.
**Fix:** do nothing when the recording already held this audio before the run. Otherwise, choose the original among holders whose `duplicateOfId IS NULL`.

### P3-WR-11: An expired MCP session fails every remaining download until the next sync

**File:** `plaud/PlaudMcpClient.kt:154-156, 287-291`
**Issue:** the MCP spec says a server answers 404 for an expired session and the client must initialise again. Here a 404 becomes `ApiChanged("http-404")`, and `initialized` stays true, so the same dead session id is sent again. Only `account()`, once per sync, starts a new session. This server's behaviour on expiry was not observed live.
**Failure scenario:** a first sync queues hours of downloads. The session expires midway. Every remaining job fails with `API_CHANGED` and uses up an attempt.
**Fix:** on a 404 to a request that carried a session id, clear the session, run `initialize()` once, and repeat the call.

### P3-WR-12: After a 429, every other due job still calls Plaud straight away

**File:** `vault/DownloadJob.kt:185`; `jobs/JobRunner.kt:59-65`
**Issue:** `RateLimited.retryAfterMs` is parsed but never used. One rate-limited `get_file` re-queues that job alone at +30 s, and `runDue` moves to the next. These retries do not count as attempts, so nothing ever slows down.
**Failure scenario:** with 200 recordings queued, a rate limit on the third causes 197 more calls in a row, each refused. That can prolong the limit.
**Fix:** carry `untilMs` in the outcome, stop the pass on the first rate limit, and move the other due jobs past `Retry-After`.

### P3-WR-13: Downloads still run after sync finds a different Plaud account

**File:** `app/AppGraph.kt:158-163`; `sync/SyncEngine.kt:84-91`
**Issue:** `syncOnce` stops on `DIFFERENT_ACCOUNT`, but its result is ignored and `runDue()` runs. The queued jobs belong to account A and are resolved with account B's token. `PlaudError.DifferentAccount`, which `DownloadJob` handles by waiting, is never thrown by any code.
**Failure scenario:** the user signs in to a second account by mistake while A has queued downloads. Each one calls `get_file` on B with A's file id, fails, and climbs towards "Needs attention", next to a banner saying the sync is paused. The `id-echo` check prevents wrong bytes from being stored.
**Fix:** skip Plaud downloads while the last sync reported `DIFFERENT_ACCOUNT`.

### P3-WR-14: Files picked from Drive are forgotten if the app is killed partway through the batch

**File:** `drive/DriveInbox.kt:45-49, 71-88, 135-139`
**Issue:** a ledger row is written only when a file's turn comes (`upsertSeen` inside `ledger`). `retryPending` relies on those rows, and its own comment says a pick killed midway is retried. That holds only for the file in progress.
**Failure scenario:** the user picks ten files, and Android kills the app while the first large one downloads. Files 2 to 10 have no row, are never listed again, and are never imported. No message appears.
**Fix:** insert a `NEW` row for every picked id before fetching any metadata. Because the wake's `retryPending` would then see those rows during the pick, guard `importIds` with a mutex.

### P3-WR-15: A Drive checksum mismatch is recorded as a permanent rejection

**File:** `drive/DriveInbox.kt:204-205`
**Issue:** `ETAG_MISMATCH` and `SIZE_MISMATCH` end as `REJECTED`, which `ledger` never retries while the listed MD5 is unchanged. Both can be transient: a corrupted transfer, or a file replaced in Drive between the metadata call and the download. Picked files are never listed again, so nothing resets the row.
**Failure scenario:** one bad transfer means that file is never imported, unless the user happens to edit it in Drive and pick it again.
**Fix:** return `End.Attention` for those two reasons, with a small retry cap so a permanently bad file does not loop (see CR-03: each failure also quarantines a copy).

### P3-WR-16: An unreadable or missing watched folder looks like an empty one

**File:** `drive/DriveInbox.kt:109-131`
**Issue:** `visitFileFailed` returns `CONTINUE` for every path, including the chosen folder itself. If the folder was moved, Drive for desktop is not running, or macOS denies access, the scan returns zero files and logs `listed=0`.
**Failure scenario:** the user moves the folder. Settings still shows "Watched folder: …", and new recordings silently stop importing.
**Fix:** when `f == dir`, rethrow, and show the condition on the watched-folder row.

### P3-WR-17: A Keychain locked at launch disables Drive retries until the app restarts

**File:** `drive/LoopbackDriveAuth.kt:67-69, 156-159`; `app/AppGraph.kt:181`
**Issue:** `restore()` runs once, from `SettingsController`'s init. If the Keychain is locked then, the state becomes `Unavailable`. `runDriveInbox` retries only when the state is `Connected`, and nothing else calls `load()`, so unlocking the Keychain changes nothing. `restore()` also uses `runCatching`, which swallows `CancellationException`.
**Failure scenario:** the app starts at login before the Keychain is unlocked. Drive shows "Keychain locked" and pending Drive files are not retried until the user restarts the app or signs in again.
**Fix:** in `runDriveInbox`, call `restore()` when the state is `Unavailable`. Replace `runCatching` with a catch of `DriveAuthError`.

### P3-WR-18: Import partials left by a killed app are never removed

**File:** `importer/Importer.kt:217-255`
**Issue:** each import copies into `staging/<new id>.part`, and only the `finally` block removes it. After a process kill the file stays, its id is not recorded anywhere, and no startup sweep exists. A search of the main sources found none.
**Failure scenario:** Android kills the app during a 1.5 GB import. That space is lost until the app is uninstalled, and a retry uses another 1.5 GB.
**Fix:** at first wake, before any import can start, discard `staging/*.part` files whose name is not the id of an existing recording. The existing `staging-discard` call covers the delete.

### P3-WR-19: Preferences are rewritten in place, and a failed write throws on the UI thread

**File:** `app/LocalPrefs.kt:39-43`; callers `app/LibraryController.kt:208-211, 281-284, 291-294`
**Issue:** `Files.writeString` truncates `prefs.properties` and then writes it. A kill or a full disk in between leaves it empty or partial. The write runs inside click handlers with no catch.
**Failure scenario:** the disk is full and the storage banner is showing. The user changes a filter; the write throws and the app crashes. On the next start the file is empty, so `deviceId` is regenerated, which changes the device part of every later edit stamp, and the watched folder is forgotten.
**Contract note:** C-02 prescribes plain `writeString` with no move, so an atomic rewrite needs a contract change.
**Fix:** at minimum, catch `IOException` in the setter and log the class name. Preferably, write a temporary file and move it atomically through `VaultFs`.

### P3-WR-20: Opening Settings closes the player, and a slow load can then play with no controls

**File:** `ui/shell/AdaptiveShell.kt:159-165, 214-215`; `app/LibraryController.kt:326-338`
**Issue:** the KDoc says the shell owns the player and closes it when the shell leaves composition. It is actually created in `LibraryPanes`, inside a navigation destination, so opening Settings disposes it. On the Mac, `close()` stops playback and loses the position. In addition, `library.play` runs in the app scope and is not cancelled by that `close()`: `DesktopPlayer.load` continues after it, starts a worker, and `player.play()` succeeds on the discarded player.
**Failure scenario:** (1) on the Mac, opening Settings during playback stops it. (2) Play is tapped on a long recording and Settings is opened before the file has been scanned. Audio starts, and the new player bar cannot pause it.
**Fix:** create the player in `AdaptiveShell`, above the `NavHost`. Cancel `playWatch` before closing the player.

### P3-WR-21: Day groups go stale at midnight and after a time zone change

**File:** `library/LibraryEngine.kt:24, 31-33, 46`; `app/LibraryController.kt:84, 112`
**Issue:** the zone is read once, when the engine is built. `visible` is recomputed only when rows, folders or the query change, and an unchanged Room result is dropped by `StateFlow`. The row times use the current zone (`SystemDateText.zone()`), so the two can disagree.
**Failure scenario:** the Mac app stays in the tray overnight with no new recordings, and yesterday's recordings are still under "Today" the next day. After travelling, a recording shown at 00:30 sits under the previous day's heading, and the calendar filter uses the old day.
**Fix:** pass the zone as a function, and add a flow that emits the current date and zone to the `combine`.

## Info

### P3-IN-01: Leases use the wall clock

**File:** `jobs/JobRunner.kt:71, 76`; `app/AppGraph.kt:138-140`
**Issue:** if the clock is set back while a killed runner's lease is live, the job stays claimed, and the new timer waits, for that whole difference.
**Fix:** treat a lease more than `LEASE_MS` in the future as expired.

### P3-IN-02: The disk pre-flight does not record the size it needs

**File:** `vault/DownloadJob.kt:254-264`
**Issue:** `Blocked(DISK_FULL)` returns before the first `setProgress`, so `unblockIfSpace` sees 0 bytes left and unblocks at 200 MB free. A larger file is resolved, requested and blocked again on each wake.
**Fix:** call `setProgress(job.id, start, total, …)` before the pre-flight check.

### P3-IN-03: Unused production code

**File:** `drive/DriveClient.kt:54-100, 124-144`; `plaud/PlaudMcpClient.kt:477-479`
**Issue:** no production code calls `findAppFolder`, `createAppFolder`, `findOrCreateAppFolder`, `listChildren` or `download`, and `optLong`/`reqLong` have no callers. `createAppFolder` is the only Drive write, so removing it makes the client truly read-only. `list` would also turn an unparsable 200 reply into an empty list.
**Fix:** delete them until a plan needs them.

### P3-IN-04: Signed URLs are stripped from stored metadata by key name only

**File:** `plaud/PlaudMcpClient.kt:497-501`
**Issue:** only `download_url` and `presigned_url` are removed before `sourceMetaJson` is stored. Plaud has already renamed this field once; another name would put signed URLs in the database.
**Fix:** also drop any string value containing `X-Amz-` or `Signature=`.

### P3-IN-05: The OAuth token handling exists twice

**File:** `drive/LoopbackDriveAuth.kt:148, 211, 222`; `plaud/PlaudTokenManager.kt:153, 172, 212`
**Issue:** token reply parsing, grant loading and revoke are near-copies (drift.py, confirmed at source). No behavioural bug was found from the split today, but a fix such as WR-04 can land in one copy only.
**Fix:** share the reply parser; it needs only the audience and URL as parameters.

### P3-IN-06: Watched-folder ledger rows can never settle

**File:** `drive/DriveInbox.kt:122`
**Issue:** the key includes size and modification time, so when a file left at `NEEDS_ATTENTION` changes, a new row is made and the old one keeps its state for good. Also, an I/O error while listing a subfolder aborts the whole scan, because `postVisitDirectory` is not overridden, although the comment says such a folder is passed over.
**Fix:** override `postVisitDirectory` to continue, and settle rows whose key no longer appears.

### P3-IN-07: Known gaps still open in this slice

**File:** `app/SettingsController.kt:149-164, 225-241`; `vault/DownloadJob.kt:146`
**Issue:** already in the WINDOWS ledger and still true at this head: Drive import results and refusals are only logged (#33, #49), a waiting browser step shows nothing (#43), and `UNPLAYABLE_HERE` is never written, so "Can't play here" cannot appear (#50). Related and not in the ledger rows read here: a failed or refused Plaud or Drive connect is also only logged.
**Fix:** track the connect-failure message with #43.

### P3-IN-08: A key test can report on a key that has since changed

**File:** `app/SettingsController.kt:277-282`
**Issue:** the result is applied to the row without checking that the key is still the one tested. Removing or replacing a key during a test can leave "Works" on a row with no key, or on a different key.
**Fix:** keep one job per provider and cancel it on save and remove.


_Reviewed: 2026-12-24T07:09:38Z_
_Reviewer: Claude (gsd-code-reviewer), part 3 of 5_
_Depth: deep_

---

# Part 4: Shared engine (jvmCommonMain)


## Phase 2: Code Review Report, part 4

**Depth:** standard
**Files reviewed:** 55
**Status:** issues_found

## Summary

Five problems should be fixed before this ships. Two are in the app: a pasted key can crash the app with the
full Anthropic key in the exception message, and two duplicate recordings can hide each other for good. Three
are gates that can pass when they should fail: the no-delete scan, the secret counter and the schema freeze.

**Coverage.** All 55 files were read in full, with two exceptions:

- `ui/Glyphs.kt`: long SVG path strings were cut at 260 columns, so the path data was not checked.
- `.secrets.baseline`: read partly as parsed JSON. Its 5 results are all `is_secret=false`.

**How findings were checked.** Each one was traced in source. Where a finding says "reproduced", a probe was run
in a scratch folder. Gradle was not run, and no UI was rendered. The two script self-tests pass
(`scripts/test_no_delete_scan.py`, `tools/test_evidence_tools.py`), so they do not cover the holes below.

**Severity.** The brief rates false-passing gates, untested paths, swallowed errors and missing validation as
HIGH. The report has no HIGH tier, so those findings carry a `[HIGH]` tag. They are Critical when the effect
reaches shipped code or a ship decision, and Warning when the reach is narrow today.

**Schema v1.** No finding needs a table or column change before the freeze. IN-06 and IN-07 are two decisions to
make on purpose before it.

## Narrative Findings (AI reviewer)

## Critical Issues

### P4-CR-01: Two duplicate recordings can point at each other, and both leave the library

**Classification:** BLOCKER [HIGH: untested path]
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt:51-57`
**Issue:** `firstByAudio` orders by `discoveredAtMs, id` and may return a row that is itself a duplicate.
`setDuplicateOf` only blocks `id = otherId`. Nothing prevents A -> B and B -> A.

**Failure scenario:**

1. Plaud recordings A and B have identical bytes and the same `discoveredAtMs`, with `A.id < B.id`.
2. B commits first, for example because A was retried. A then commits and gets `duplicateOfId = B`.
3. The local file is lost, and the startup check queues both downloads again.
4. B commits. `firstByAudio` returns A, so B gets `duplicateOfId = A` (`DownloadJob.kt:157-159`).
5. `observeLibraryRows` filters on `duplicateOfId IS NULL`, so neither row is shown. Nothing in the UI undoes it.

A sqlite3 simulation of these steps left 0 visible rows. `DownloadJobTest.duplicate` covers only the simple case.

**Fix:** query changes only, no schema change. Add a test for the steps above.

```sql
-- firstByAudio: prefer an original
SELECT * FROM recording WHERE audioSha256 = :sha256
ORDER BY duplicateOfId IS NOT NULL, discoveredAtMs, id LIMIT 1

-- setDuplicateOf: the target must be an original, and this row must not be anyone's original
UPDATE recording SET duplicateOfId = :otherId WHERE id = :id AND id <> :otherId
  AND NOT EXISTS (SELECT 1 FROM recording o WHERE o.id = :otherId AND o.duplicateOfId IS NOT NULL)
  AND NOT EXISTS (SELECT 1 FROM recording d WHERE d.duplicateOfId = :id)
```

### P4-CR-02: A pasted key with an invisible character escapes as an exception that contains the whole key

**Classification:** BLOCKER [HIGH: missing input validation]
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt:70-76`
**Issue:** `check` rejects only empty, over-long and whitespace-containing keys. A zero-width space, a smart quote
or any other non-ASCII character is accepted and stored, then sent as an HTTP header. OkHttp refuses it with
`IllegalArgumentException`. For `x-api-key` the message includes the full value. `KeyTestClient.kt:42` catches only
`IOException`, and `SettingsController.saveKey` / `testKey` launch in an app scope with no exception handler
(`MainApplication.kt:23`, `Main.kt:85`).

**Reproduced** with the compiled `KeyTestClient`, a fake key containing U+200B, and the network blocked:

| Provider | `check` | Result | Key in message |
|---|---|---|---|
| Anthropic | SAVED | `IllegalArgumentException` escapes | yes |
| Deepgram | SAVED | `IllegalArgumentException` escapes | no |

**Failure scenario:** the user copies an Anthropic key from a web page that adds U+200B and taps "Save and test key".
The exception is uncaught. On Android that ends the process, and the crash log holds the key, against D-28. On the
Mac the status stays at "testing". The bad key is already stored, so every later test does the same. The crash itself
was not run on a device; it follows from the missing handler.

**Fix:** validate at the shared rule, and never let this exception out of the client.

```kotlin
key.length > MAX_KEY_LENGTH || key.any { it !in '!'..'~' } -> SaveResult.MALFORMED
```

In `KeyTestClient.test`, also catch `IllegalArgumentException`, return `REJECTED`, and log the class name only. This
covers keys that are already stored. Add tests for U+200B, U+00A0 inside the key, a smart quote and a control
character. The dialog text at `SettingsScreen.kt:480` should also mention unusual characters.

### P4-CR-03: The no-delete scan misses most ways to delete or empty a file

**Classification:** BLOCKER [HIGH: gate can pass falsely]
**File:** `scripts/no-delete-scan.sh:31-61` (patterns), `scripts/no-delete-scan.sh:95` (comment skip)
**Issue:** the scan is the gate behind "no code path may delete, truncate or replace". It matches a fixed list of
spellings. The self-test plants only spellings already on that list.

**Reproduced:** 29 forms were planted in throwaway repos. Only the control, `java.io.File("x").delete()`, was caught.
The other 28 passed with exit 0:

- **Deletes:** `files.forEach(File::delete)`, `Files::delete`, `path.deleteExisting()`, `with(file) { delete() }`,
  `file.apply { delete() }`, `file.run(File::delete)`, `.delete (` with a space, `DELETE_ON_CLOSE`, `Os.remove`,
  `ctx.deleteFile`, `moveToTrash(file)`, `ProcessBuilder("rm", ...)`
- **Truncates and overwrites:** `channel.truncate(0)`, `file.outputStream()`, `FileOutputStream(file)`,
  `writeBytes(ByteArray(0))`, `writeText("")`, `Files.newOutputStream(p)`, `Files.write(p, ...)`,
  `copyTo(dst, true)`, `Os.rename`, `Files` and `.move(a, b)` split over two lines
- **SQL and Room:** `DELETE` and `FROM` split over two lines, `onConflict = REPLACE` with an imported constant,
  `ALTER TABLE ... DROP COLUMN`
- **Skipped as comments:** a line starting with `*files.map { it.delete() }` or `*/ file.delete()`

**Failure scenario:** a later change cleans up with `oldFiles.forEach(File::delete)` on the audio folder. CI prints
`no-delete: ok` and the change merges. No current source deletes through a missed form, so this is not yet exploited.

**Fix:**

- Add patterns for `::delete`, a bare `delete(` call, `deleteExisting`, `deleteFile\(`, `DELETE_ON_CLOSE`,
  `\.truncate\(`, `Os\.(remove|rename)`, `moveToTrash`, `onConflict *= *REPLACE` and `DROP +COLUMN`.
- Ban truncating writers (`outputStream(`, `FileOutputStream(`, `newOutputStream(`, `writeBytes(`, `writeText(`,
  `Files.write`) outside allowlisted sites. The current ones are `LocalPrefs.kt:42` and `OggDemux.kt:33`.
- Skip a `*` line only when it is `*`, `*/` or `* text`, and never when code follows `*/`.
- Join lines before matching the SQL and `Files.move` patterns.
- Add every form above to `scripts/test_no_delete_scan.py`.

### P4-CR-04: The secret counter reports clean when it scanned nothing, and misses this app's own secrets

**Classification:** BLOCKER [HIGH: gate can pass falsely]
**File:** `tools/secret-shape-count.sh:10` (pattern), `tools/secret-shape-count.sh:32-46` (file walk and exit code)
**Issue:** there are two separate holes.

1. **Nothing scanned is a pass.** An empty folder gives `files=0 hits=0` with exit 0. So does a symlink to a leaking
   file or folder, because `find` does not follow a symlink argument.
2. **The pattern misses real secrets.** Reproduced with 0 hits and exit 0: a Google access token (`ya29.` prefix),
   a bare 40-hex Deepgram key, and a lowercase `bearer` header. From reading the pattern, a bare Google refresh token
   (`1//` prefix) and a client secret (`GOCSPX-` prefix) are missed too.

**Failure scenario:** this has already happened. `evidence/raw/sc5-secrets-fold.md:36-37` records
`SECRETS app files=0 hits=0` with `exit=0` from a run where adb had no device. A later block has 17 files. C-01 asks
callers to require at least one file, but the tool does not enforce it.

**Fix:**

- Use `find -H`.
- When `files` is 0, print `SECRETS <label> EMPTY` and exit 2.
- Add `ya29\.`, `1//[A-Za-z0-9_-]{20,}`, `GOCSPX-`, `access_token`, `[Bb]earer ` and a bounded 40-hex match.
  Check the 40-hex rule against logs first, because it also matches git and SHA-1 hashes.
- Add tests for the empty folder, the symlink and each new shape.
- Rerun the SC-5 secret counts afterwards. The earlier zero counts did not look for these shapes.

### P4-CR-05: The schema freeze runs before the build rewrites the schema, so an uncommitted change passes

**Classification:** BLOCKER [HIGH: gate can pass falsely]
**File:** `.github/workflows/ci.yml:71-76`, `scripts/schema-freeze-check.sh:16-23`
**Issue:** CI compares the committed `1.json` with `origin/main`, then runs Gradle. Room's `RoomSchemaCopyTask` is
attached to the compile tasks with `finalizedBy` and copies with `REPLACE_EXISTING` (read from the 3.0.3 plugin
bytecode). It overwrites `shared/schemas/.../1.json` in the CI checkout. Nothing checks the folder afterwards.
`MigrationTest.kt:28` reads that same folder, so it can test the new schema against itself.

**Failure scenario:** after v1 is on main, someone adds a column without raising the version and does not commit the
regenerated JSON. The freeze step passes because the committed file is unchanged. Gradle rewrites the file and the
tests can pass. Installed v1 databases then fail Room's identity check and the vault does not open. This was
established from source and bytecode; a full CI run was not made.

**Fix:** keep the current step and add one after Gradle. It also catches a new schema file that was never committed.

```yaml
      - name: exported schema equals the committed schema (T-13)
        run: |
          git diff --exit-code -- shared/schemas
          test -z "$(git ls-files --others --exclude-standard -- shared/schemas)"
```

## Warnings

### P4-WR-01: A restored recording can stay "Damaged" or "Needs attention" forever

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/vault/VaultState.kt:22-35`
**Issue:** a failed job outranks a stored, present file. The database calls the recording safe, but the UI does not.

**Failure scenario:** a file is lost and its new download fails verification. The user imports the same audio, or a
twin recording downloads it, and `markRestored` clears the loss. The old job is still `FAILED`, so the badge says
Damaged and the player stays replaced by the status card. "Download audio again" does nothing, because
`requeueIfNotSafe` (`JobDao.kt:54-62`) excludes safe recordings.

**Fix:** decide on the stored file first, then the job. C-04 lists the current order, so amend it in the same change.
Add a `VaultStateTest` case with the hash set, no loss and a `FAILED` job.

```kotlin
stored && localLostAtMs == null ->
    if (decodeStatus == "UNPLAYABLE_HERE") VaultState.CANT_PLAY_HERE else VaultState.SAFE
```

### P4-WR-02: "Can't play here" can never appear, and the fallback advice is wrong

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt:94-106`, `shared/src/commonMain/kotlin/com/markxailabs/markora/db/AudioBlobDao.kt`
**Issue:** no production code writes `UNPLAYABLE_HERE`, and the DAO has no setter for it. The missing writer is already
open as deviation 50 in `.planning/WINDOWS.md`. What is not recorded there: for a safe file, `statusCardCopy` ignores
`player.error`, so every failure gets the same text.

**Failure scenario:** a Plaud file in a format the device cannot decode shows "Safe" and "Retry playback; if it fails
again, restart the app". Neither step can help. A missing file gets the same advice.

**Fix:** branch on `player.error`: `UNSUPPORTED_FORMAT` shows the "Can't play here" card and `FILE_MISSING` shows the
missing-file card. Close deviation 50 by running the decode check after download, or by amending C-11.

### P4-WR-03: Two folders can end up with the same name

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt:36-42`, `shared/src/commonMain/kotlin/com/markxailabs/markora/db/FolderDao.kt:52-54`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt:187-198`
**Issue:** the name check and the insert are separate statements with no transaction. The unique index cannot help,
because `sourceAccountId` and `sourceKey` are NULL for user folders and SQLite treats NULLs as distinct. `undoDelete`
does not check the name at all.

**Failure scenario:** a double click on "Create folder" starts two coroutines. Both see no duplicate and both insert.
Separately: delete "Work", create a new "Work", then tap Undo. Two live "Work" folders remain.

**Fix:** add a `@Transaction` DAO method that checks and inserts, and use the same check for rename and undo. Disable the
confirm button while `onConfirm` runs. On an undo conflict, restore under a free name or tell the user.

### P4-WR-04: Several types that hold user text print it in `toString`

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt:167-190`, `shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt:56-66`, `shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt:100-122`, `shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt:131-140`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt:70-94`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt:65`
**Issue:** `RecordingRowModel`, `FolderWithCount` and `ImportNotice` mask names for T-12. `LibraryRow`, `FolderEntity`,
`RecordingEntity`, `DriveInboxItemEntity`, `LibraryUiState` and `WatchedFolderRow` use the default data-class text,
which includes titles, folder names or source metadata.

**Failure scenario:** a later `error("unexpected row $row")` or a logged state object puts a recording title in the
log. No current log call prints these types.

**Fix:** give each the same masked `toString`, and extend `PrivacyLogTest` to assert that a planted title is absent
from each type's text.

### P4-WR-05: Alerts, the calendar and filter chips can push the recording list off the screen

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt:265-276`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/alerts/AlertBanners.kt:147-158`
**Issue:** banners, sync strip, inline calendar and chips sit in a fixed `Column` above the list. Only the list
scrolls. Expanded alerts cannot be collapsed again. `EmptyState` (`LibraryScreen.kt:344-375`) does not scroll either.

**Failure scenario:** on the 400 x 880 dp cover screen, the user expands three or four alerts. The list gets little or
no height and the lower banners are cut off, with no way back. A six-week calendar (about 390 dp) does the same in
a 480 dp high Mac window. These heights were calculated, not rendered.

**Fix:** make these blocks the first items of the `LazyColumn`, or cap them and give them `verticalScroll`. Add a
"Show fewer" button. Add render tests at 400 x 880 with four alerts and at 720 x 480 with the calendar open.

### P4-WR-06: When the duration is unknown, the time stays at 0:00 and touching the slider restarts playback

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt:69-71`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/player/PlayerBar.kt:78-90`
**Issue:** a null duration becomes 0. The elapsed time is then clamped to 0 and the slider range becomes 0 to 1 ms.

**Failure scenario:** the engine has not reported a duration yet, or the file has none. Playback is ten minutes in. The
bar shows 0:00, and any touch on the slider calls `onSeek(0)` or `onSeek(1)`, which jumps back to the start.

**Fix:** clamp only when the duration is known, disable the slider and hide the remaining time otherwise, and add a UI
test with `durationMs = null`.

### P4-WR-07: Changing a fixture or schema file does not rerun the tests that read it

**Classification:** WARNING [HIGH: gate can pass falsely]
**File:** `shared/build.gradle.kts:113-117`
**Issue:** tests get `fixtures/audio` as a path in a system property and find `shared/schemas` from it. Gradle sees only
the path string, not the file contents. With `org.gradle.caching=true`, a content change leaves the test task
up to date or restored from cache.

**Failure scenario:** a fixture is regenerated and would break the sniffer test. Gradle reuses the earlier pass and the
check is green without running it.

**Fix:** declare both folders. `desktopApp/build.gradle.kts:82-87` has the same pattern and needs the same line.

```kotlin
inputs.dir(fixturesDir).withPathSensitivity(PathSensitivity.RELATIVE)
inputs.dir("$projectDir/schemas").withPathSensitivity(PathSensitivity.RELATIVE)
```

### P4-WR-08: An unfinished evidence block can borrow the next block's `exit=0`

**Classification:** WARNING [HIGH: gate can pass falsely]
**File:** `tools/evidence-block.sh:23-46`
**Issue:** inside an open fence, only a closing fence followed by `exit=<n>` ends the block. A block cut off before its
closing fence therefore runs on into the next one.

**Reproduced:** block A was cut off and block B was complete with `exit=0`. Asking for A returned A's partial output, B's
text and `EXIT=0`. Asking for B reported no complete block. `evidence.sh:43` appends whole blocks, so this needs a full
disk, a kill during the append, or a hand edit. The self-test covers a cut-off block only at the end of the file.

**Fix:** while inside a fence, treat a `### ` line followed by the header line that `evidence.sh` writes as a new block,
and drop the open one. Add the A-then-B test.

### P4-WR-09: A real recording placed under `fixtures/` passes every audio gate

**Classification:** WARNING [HIGH: gate can pass falsely]
**File:** `.pre-commit-config.yaml:37-38`, `.github/workflows/ci.yml:73-74`
**Issue:** `.gitignore` re-includes `fixtures/**` and the no-audio hook excludes `^fixtures/`. The CI step
`sha256sum -c SHA256SUMS` checks only the files that are listed.

**Reproduced** in a scratch folder: with one listed and one unlisted file, the check printed `OK` and exited 0.

**Failure scenario:** someone copies a real recording into `fixtures/audio/` to debug a decoder and commits it. A file
under 1 MB passes the size hook as well, and private audio reaches the public repository.

**Fix:** compare the tracked files with the list, and narrow the hook's exclusion to `^fixtures/audio/`.

```yaml
        run: |
          (cd fixtures/audio && sha256sum -c SHA256SUMS)
          diff <(git ls-files fixtures | grep -vx fixtures/audio/SHA256SUMS | sort) \
               <(awk '{print "fixtures/audio/" $2}' fixtures/audio/SHA256SUMS | sort)
```

The `diff` covers all of `fixtures/`, and it was run on the current tree.

### P4-WR-10: The detail screen lacks two things the UI spec requires

**Classification:** WARNING
**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt:183-186`
**Issue:** `02-UI-SPEC.md:268` and `:271` require "Show file details" in the overflow menu, with a dialog for format,
size, the first 12 hash characters and "Copy hash". The menu has only "Rename" and "Move to folder…". `02-UI-SPEC.md:277`
requires Mac keys (Space, left and right arrows). No key handling exists in the shared, desktop or Android source. No
deferral of file details was found under `.planning`.

**Failure scenario:** the user cannot see or copy the hash that proves a file is intact. On the Mac, Space and the arrow
keys do not control playback from the detail pane.

**Fix:** add both with UI tests, or record a deviation in `.planning/WINDOWS.md` with an exit condition.

## Info

### P4-IN-01: The compact calendar reopens after folding the phone again

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt:196`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt:283`
**Issue:** `calendarSheet` stays true when the layout becomes wide, so the sheet returns on refold.
**Fix:** reset it when `compact` becomes false.

### P4-IN-02: Open rename and move dialogs are not tied to a recording

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt:161-162`
**Issue:** `renaming` and `moving` use `remember` with no key. If the shown recording changes while one is open, it stays
open for the new recording.
**Fix:** use `remember(row.id)`.

### P4-IN-03: Job progress writes do not check the lease owner

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt:92-101`
**Issue:** `setRemoteRef`, `setProgress` and `setPhase` have no `leaseOwner` condition. A runner that lost its lease can
still write them. With one process and one wake lock today, this has no visible effect.
**Fix:** add `AND leaseOwner = :owner`, as in `renewLease`.

### P4-IN-04: A repeated download starts by showing the old progress

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt:54-62`
**Issue:** `requeueIfNotSafe` leaves `progressDone` and `progressTotal` in place, so a lost file can start at
"Downloading 100%".
**Fix:** set both to NULL or 0 in the same update, matching the column types.

### P4-IN-05: A lease that expires at the wrong moment is not re-armed

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt:77-79`
**Issue:** `nextLeaseExpiry` ignores leases before `nowMs`. If one expires between the last `due()` call and this query,
neither sees it. The job then waits for the next ordinary wake. The window is a few milliseconds.
**Fix:** drop the lower bound and treat a past value as "run now".

### P4-IN-06: `disconnectedAtMs` is never written; decide before the freeze

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt:26`
**Issue:** the phase's data design says disconnect sets this flag. No code does. After a disconnect, the old account row
still looks connected, and a different Plaud account is refused.
**Fix:** confirm that this is intended, or write the flag on disconnect. The column can stay either way.

### P4-IN-07: The unique source key does not apply to imports or Drive files

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt:87`, `shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt:44-45`
**Issue:** `sourceAccountId` is NULL for these rows, and SQLite allows repeated NULLs in a unique index. Uniqueness rests
on the primary key alone. A changed Drive file adds a second row with the same key on purpose, so `findBySource` can
match several rows and has no `ORDER BY`.
**Fix:** document this beside the index before the freeze, and add an explicit order to `findBySource`.

### P4-IN-08: The same icon button is written three times

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/LibraryScreen.kt:309`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/detail/RecordingDetail.kt:292`, `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/CalendarMonth.kt:125`
**Issue:** `IconAction` (twice) and `MonthButton` are identical. A size or accessibility fix could miss a copy.
**Fix:** keep one shared composable, for example in `ui/AppTheme.kt`.

### P4-IN-09: Folder names and user titles have no length limit

**File:** `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/library/FolderPane.kt:151`
**Issue:** `NameDialog` accepts text of any length. Imported titles are cut to 120 characters.
**Fix:** apply the same 120-character limit in the dialog or its controller.

## Drift Findings (drift.py, advisory)

**Command:** `python3 ~/.claude/custom/drift/drift.py --base 14586e02cea728869257fd888723ef1cdcff482a --json --top 200 -- . ':!.planning/'`
**Exit code:** 0. **total_findings:** 35. **by_kind:** clone 33, empty-catch 2. **Truncated:** 0. **Suppressed:** 0.

A first run was cut short when its output was piped through `head`. This is the complete second run.

**In this part's files**

- `RecordingDetail.kt:292` and `LibraryScreen.kt:309` -> IN-08
- `CalendarMonth.kt:125` and `LibraryScreen.kt:309` -> IN-08
- `RecordingDetail.kt:183` and `FolderPane.kt:137` -> dismissed: two menus with different items
- `SettingsScreen.kt:362` and `SettingsController.kt:300` -> dismissed: exhaustive `when` blocks over different types
- `VaultStateBadge.kt:33` and `SettingsScreen.kt:154` -> dismissed: exhaustive `when` blocks over different types
- `VaultStateBadge.kt:1` and `SettingsScreen.kt:124` -> dismissed: exhaustive `when` blocks over different types
- `VaultStateBadge.kt:63` and `RecordingDetail.kt:330` -> dismissed: short glyph-and-word rows with different content
- `RecordingDetail.kt:330` and `SettingsScreen.kt:372` -> dismissed: short glyph-and-word rows with different content

**Outside this part's files (not assessed here; left to the reviewer who owns each file)**

- `PlaudGetFileTest.kt:273` and `TracerE2ETest.kt:136`
- `TracerE2ETest.kt:136` and `DownloadJobTest.kt:126`
- `LibraryUiTest.kt:563` and `SyncBannerUiTest.kt:112`
- `SettingsController.kt:286` and `SettingsUiTest.kt:75`
- `ImporterTest.kt:154` and `DownloadJobTest.kt:69`
- `AppThemeTest.kt:42` and `AppThemeTest.kt:61`
- `AppGraphE2ETest.kt:112` and `LibraryUiTest.kt:563`
- `AppGraphE2ETest.kt:352` and `LibraryUiTest.kt:563`
- `AppGraphE2ETest.kt:375` and `LibraryUiTest.kt:563`
- `LibraryUiTest.kt:645` and `SyncBannerUiTest.kt:112`
- `SettingsController.kt:167` and `SettingsController.kt:205`
- `KeyTestClientTest.kt:54` and `KeyTestClientTest.kt:67`
- `SettingsController.kt:300` and `KeyTestClient.kt:1`
- `SettingsController.kt:186` and `SettingsController.kt:225`
- `VaultFs.kt:24` (empty catch)
- `FakePlaud.kt:340` (empty catch)
- `AdaptiveShellUiTest.kt:87` and `SyncBannerUiTest.kt:112`
- `AdaptiveShellUiTest.kt:76` and `LibraryUiTest.kt:559`
- `LibraryScreenUiTest.kt:184` and `LibraryScreenUiTest.kt:227`
- `LoopbackDriveAuth.kt:211` and `PlaudTokenManager.kt:153`
- `AdaptiveShellUiTest.kt:203` and `AdaptiveShellUiTest.kt:226`
- `ImporterTest.kt:144` and `DownloadJobTest.kt:69`
- `LoopbackDriveAuth.kt:148` and `PlaudTokenManager.kt:172`
- `AppGraphE2ETest.kt:85` and `SyncBannerUiTest.kt:93`
- `LoopbackDriveAuth.kt:222` and `PlaudTokenManager.kt:212`
- `SanitiseTitleDeviceTest.kt:22` and `SanitiseTitleSpacesTest.kt:19`
- `LibraryUiTest.kt:273` and `RenderBackstopTest.kt:268`

## Checked, no finding

- The job claim is one atomic `UPDATE`, and `due` and `claim` use matching conditions.
- "Safe" queries join the audio row and check for local loss. No false "safe" result was found in the DAOs.
- Foreign-key columns are indexed, deletes are restricted, and no DAO uses `REPLACE`.
- Schema v1 has no full-text search table. The contract places it in a v2 migration.
- CI actions are pinned to commit hashes, permissions are read-only, and nothing uses `continue-on-error`.
- The app name comes from config, and icon-only buttons have content descriptions.

## Outside this part's scope

`ui/shell/AdaptiveShell.kt:333-334` passes seek and skip straight to the player even when the shown recording is not the
loaded one. Dragging the bar on recording B can therefore seek recording A. Its owner should confirm this.


_Reviewed: 2026-12-24T07:13:43Z_
_Reviewer: Claude (gsd-code-reviewer)_
_Depth: standard_

---

# Part 5: Shared UI, database, build and gate scripts


## Phase 2, part 5: shared-module test suite review

**Coverage of this review:** all 53 listed files (10,901 lines) were read in full; none was skimmed. No test was run: this is a source review, and CI owns test execution. Every "untested" claim comes from reading the tests plus a grep across `shared/src/jvmTest`, `shared/src/commonTest`, and the `androidApp` and `desktopApp` tests.

Path prefixes used below:
- `T/` = `shared/src/jvmTest/kotlin/com/markxailabs/markora/`
- `J/` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/`
- `C/` = `shared/src/commonMain/kotlin/com/markxailabs/markora/`

## Summary

The suite is a real safety net for the main path. It uses the real Room DB, real files and real controllers over a fake network. No test was found that was bent to let a known bug pass, and there is no `@Ignore` in the shared tests.

The weak spot is interruption. The fakes model polite failures only: a clean short body, an HTTP 500, a crash after the partial is already whole. A socket error mid-body, a kill mid-stream, a bad resume and lease loss are the failures that threaten audio, and they are mostly not exercised.

No finding is Critical. For each gap the production branch was read and looks correct, so these are places where a regression would go unnoticed, not proven defects. WR-01 is the one most likely to hide a visible defect today.

## Direct answers

### Does `narrowListPaneKeepsTheTitle` fail on the pre-fix layout?

Yes, by reading. Before 23c25ee, `compact = false` always drew the full button with the text "Filters", so the first assertion (`AdaptiveShellUiTest.kt:238`) fails. The commit message also reports it red on the old code. I did not run it.

### Does it cover the 360 dp cover screen?

No. It renders one width, 334 dp, with `compact = false`. No library or shell test renders the list at 360 dp as a compact window. It also renders a lighter top bar than the app does. See WR-01 and WR-02.

### Is `killedRunnersJobResumesWhenItsLeaseExpires` sound?

Yes for what it claims. The live lease is respected, then only the `AppGraph.retryAfterLease` timer can finish the job, so removing that call makes the test fail. It does not cover resuming a partial download (WR-04) or a renewed lease (WR-07).

### Priority paths

| Path | Verdict |
|---|---|
| Resume: 206, 200 to a Range request, 412 | Covered (`DownloadJobTest.resumeWithRange`, `rangeIgnored`, `etagChanged`) |
| Stale `.part`, hash mismatch after resume | **Gap**: WR-05 |
| Commit atomicity, Plaud | Covered at all five steps (`VaultCrashTest`) |
| Commit atomicity, import | **Gap**: WR-08 |
| "Safe" only after verification | Covered (`verifyRejected`, `VaultCrashTest`) |
| Lease claim and expiry | Covered sequentially; renewal, stale finish and races are a **gap**: WR-07 |
| Plaud list pagination | Covered (paging, clamp, repeat, cap) |
| 401 then refresh; refused refresh token | Covered; second 401 is a **gap**: WR-09 |
| Import refusal reasons | Covered |
| Title sanitising | Covered, except non-ASCII truncation (IN-04) |
| No-delete guarantee | Covered by triggers plus `scripts/no-delete-scan.sh` (IN-03) |
| Secret redaction in logs | Covered (`PrivacyLogTest.fullGraphSweep`, `errorPathsLogNoUrl`) |

### Secrets and personal data in fixtures

None found. A pattern scan of all 53 files (API-key shapes, JWTs, e-mail addresses, Indian phone numbers, home-directory paths) returned no hits; a control pattern run over the same list did match. Tokens are synthetic sentinels with allowlist pragmas. The contents of the audio fixtures were not listened to.

## Drift Findings (drift.py, advisory)

Command, scoped to this slice: `python3 ~/.claude/custom/drift/drift.py --base 14586e02cea728869257fd888723ef1cdcff482a --json --top 60 -- shared/src/jvmTest shared/src/commonTest` gave exit 0.

`total_findings` 20; `by_kind` clone 19, empty-catch 1; `truncated` 0; allowlist-suppressed 0.

| Finding | Disposition |
|---|---|
| `SettingsUiTest.kt:75` vs `SettingsController.kt:286` | -> WR-11 |
| `usePrepared`: `PlaudGetFileTest.kt:273`, `TracerE2ETest.kt:136`, `DownloadJobTest.kt:126` (2 findings) | -> IN-07 |
| Full-disk vault stub: `ImporterTest.kt:144` and `:154` vs `DownloadJobTest.kt:69` (2) | -> IN-07 |
| `AppTheme` / shell / world setup: `AppGraphE2ETest.kt:85`, `:112`, `:352`, `:375`; `LibraryUiTest.kt:563`, `:645`; `AdaptiveShellUiTest.kt:76`, `:87`, `:203` (9) | dismissed: per-test composition setup |
| `AppThemeTest.kt:42`/`:61`; `KeyTestClientTest.kt:54`/`:67`; `LibraryScreenUiTest.kt:184`/`:227` (3) | dismissed: parallel cases inside one file |
| `LibraryUiTest.kt:273` vs `RenderBackstopTest.kt:268` | dismissed: behaviour test and render backstop of the same rule |
| `SanitiseTitleSpacesTest.kt:19` vs the Android device test | dismissed: the same oracle on two regex engines, on purpose |
| Empty catch, `FakePlaud.kt:340` | dismissed: the reader gave up, so the fake stops producing |

## Narrative Findings (AI reviewer)

## Warnings

### P5-WR-01: The new title test renders a lighter top bar than the app, so it can pass while the title is still squeezed

**Classification:** WARNING
**File:** `T/ui/AdaptiveShellUiTest.kt:224-243`
**Issue:** The test passes `LibraryUiState(emptyList(), title = "All recordings")`, so `calendar` is null and `filterCount` is 0. The real shell always passes `calendar = grid` (`AdaptiveShell.kt:287`), which adds another icon button to the bar (`C/ui/library/LibraryScreen.kt:234-239`). With a filter active, the icon also becomes a wider "· n" button.

My estimate from the component sizes, not a measurement: the calendar button takes about 48 dp, leaving roughly 40 dp of title text at 334 dp. That is under the test's own 48 dp threshold. With one filter active, almost nothing is left. `coverTopBarCollapsesFiltersKeepsImport` (`:200`) omits the calendar and folder buttons too.
**Fix:** Pass a real `calendar` from `LibraryEngine.monthGrid(...)`, keep `onFolders`, and add a second case with `filterCount = 2`. Better, assert the title width through `AdaptiveShell` at 752x835. If it goes red, fix the layout, not the threshold.

### P5-WR-02: No library or shell test uses the device's measured window sizes

**Classification:** WARNING
**File:** `T/ui/AdaptiveShellUiTest.kt:56,113,128`; `T/ui/RenderBackstopTest.kt:415`
**Issue:** The tests call 400 dp "the Fold cover" and 1000 dp "the Fold inner". The recorded device facts are cover 360x840 and inner 752x835 (`evidence/raw/sc4-render.md`). The backstop widths are 400, 840 and 1200, so long titles, chips, snackbars and Settings are never checked at 360 dp. The title bug fixed in 23c25ee reached the device because no test used 752 dp. `innerScreenTwoPanesRailList360` also asserts a 360 dp list pane, while the device gave 334 dp.
**Fix:** Change the cover case to 360x840 and the inner case to 752x835 in `AdaptiveShellUiTest`, assert the pane width really laid out there, and add 360 and 752 to `RenderBackstopTest.WIDTHS`.

### P5-WR-03: A dropped connection is only ever modelled as a clean short body

**Classification:** WARNING
**File:** `T/fakes/FakeS3.kt:90-94`
**Issue:** `truncateNextAt` ends the body normally. A real drop is expected to surface as a thrown exception. The two handlers for that, `J/vault/DownloadJob.kt:217-219` (connect) and `:273-277` (mid-body read), are never executed: no test throws from the S3 fake. If the engine throws a type that is not an `IOException`, or a refactor discards the partial there, no test notices.
**Fix:** Add a `failBodyAfter: Int?` knob that writes N bytes and then closes the channel with an `IOException`, plus a connect-failure knob. Assert for `DownloadJob.fetch`/`receive`: job QUEUED with NETWORK, `.part` size N, `remoteRef` equal to the ETag, and the next run sends `Range: bytes=N-` and ends Safe.

### P5-WR-04: No test kills the process while bytes are streaming

**Classification:** WARNING
**File:** `T/vault/VaultCrashTest.kt:132-140`; `T/app/AppGraphE2ETest.kt:164-181`
**Issue:** `VaultCrashTest` crashes only at commit steps, when the partial is already whole. `killedRunnersJobResumesWhenItsLeaseExpires` claims a job by hand and has no `.part` and no ETag, although its comment says "killed mid-download". The rule "store the ETag before any byte" (`J/vault/DownloadJob.kt:262`) is what makes a killed download resumable. Moving that line to after the stream would keep every test green.
**Fix:** In `VaultCrashTest`, throw a non-`IOException` `Error` from an `openStaging` stream after N bytes. Reopen the DB, advance past the lease, and assert that `remoteRef` was set, the next GET carries `Range: bytes=N-` and `If-Match`, and the recording ends Safe. In the AppGraph test, seed a partial and its ETag and assert the 206 path.

### P5-WR-05: The guards against splicing the wrong bytes on resume are untested

**Classification:** WARNING
**File:** `T/vault/DownloadJobTest.kt:149-196,337-363`; `T/fakes/FakeS3.kt:31,34`
**Issue:** These branches of `J/vault/DownloadJob.kt` have no test:
- `:206-209`: a partial with no stored ETag must be discarded
- `:230-231`: a 206 whose Content-Range is missing or starts elsewhere must restart
- `:238`: a 200 without Content-Length
- `:249`: a 416 whose size differs from the partial must restart
- `:85`: restarts exhausted
- a corrupted `.part` followed by a valid 206, which verify must reject (`verifyRejected` covers a fresh download only)

`FakeS3.wrongContentLength` and `FakeS3.multipartEtag` exist but no test sets either.
**Fix:** Add one test per branch. For the corrupted partial: truncate a download, flip a byte in the `.part`, resume, and assert VERIFY_FAILED, `audioSha256` null, the file in quarantine and `remoteRef` cleared. Add a `contentRangeOverride` knob. Use the two unused knobs or delete them.

### P5-WR-06: "Plaud now serves different bytes for a lost file" is untested

**Classification:** WARNING
**File:** `T/vault/VaultCrashTest.kt:143-169`
**Issue:** Both restore tests re-download identical bytes. The other case, `J/vault/DownloadJob.kt:163-165` (`if (!bound)`), must keep the original hash, keep the new bytes in the vault and read Damaged. It protects the user's recorded audio identity and has no test.
**Fix:** Make a recording safe, delete the file, run `startupCheck`, serve different valid audio from `FakeS3`, then run. Assert VERIFY_FAILED, `audioSha256` unchanged, the recording not in `safeRecordingIds()`, the new blob file present, and state DAMAGED.

### P5-WR-07: Lease renewal, the stale runner and double claim are untested

**Classification:** WARNING
**File:** `T/vault/DownloadJobTest.kt:310-324`
**Issue:** `leaseExpiry` checks one expired and one live lease in sequence. Nothing tests:
- `JobRunner` renewing its lease (`J/jobs/JobRunner.kt:73-78`; it also ignores a 0-row result, meaning the lease was lost)
- `JobDao.finish` being a no-op for a stale owner
- two owners calling `JobDao.claim` for one job at the same moment
- `AppGraph.retryAfterLease` re-arming when the lease was renewed

If renewal broke, any download longer than 5 minutes could be claimed by a second runner writing the same `.part`.
**Fix:** DAO tests: two parallel `claim` calls return exactly one 1; `finish` with a stale owner returns 0 and leaves the row unchanged; `renewLease` by a non-owner returns 0. Make the renew interval a constructor parameter, then assert `leaseUntilMs` moves while a slow handler runs.

### P5-WR-08: The import path has no crash test, and the lost-file import test does not prove a restore

**Classification:** WARNING
**File:** `T/importer/ImporterTest.kt:117-127`; `T/vault/VaultCrashTest.kt:65-69`
**Issue:** `reimportRestoresLostBlob` marks the blob lost in the DB but leaves the vault file on disk. It would pass even if the importer cleared the marker without writing the file, which would be a false Safe. `VaultCrashTest` drives only `DownloadJob`, so `Importer`'s own transaction (`J/importer/Importer.kt:296`) is never interrupted.

Production lead for the other reviewers: a kill mid-import leaves `staging/<v7>.part` behind, and I found no code that sweeps it.
**Fix:** Delete the vault file before re-importing and assert its bytes are back. Run the importer through each `CommitStep` crash and assert: no recording row or a fully safe one, never two copies, and a re-import succeeds.

### P5-WR-09: Plaud HTTP failures on `/mcp` are untested

**Classification:** WARNING
**File:** `T/fakes/FakePlaud.kt:150-160`; `T/plaud/PlaudMcpClientTest.kt`
**Issue:** The fake answers `/mcp` with 200, 400, 401 or 404 for a wrong path, with no status knob. Untested in `PlaudMcpClient.rpc` (`J/plaud/PlaudMcpClient.kt:278-291`): a second 401 after a successful refresh (NeedsReconnect), 429 with Retry-After, 5xx (Network), and 404 for an expired session (ApiChanged). `toolErrorRateLimited` covers a tool error inside a 200, not HTTP 429. Swapping these mappings would show the wrong banner, for example "Plaud's API changed" during an outage.
**Fix:** Add `nextMcpStatus` to `FakePlaud`. Assert the `PlaudError` type for each status, `retryAfterMs` for 429, exactly one refresh for a double 401, and what the user sees in that last case.

### P5-WR-10: Interrupted Drive downloads are untested

**Classification:** WARNING
**File:** `T/fakes/FakeDrive.kt:166-170`; `T/drive/DriveInboxTest.kt:241-254`
**Issue:** The only media failure is an HTTP 500 before any byte. Not covered: a stream that breaks mid-body (`DriveInbox.toEnd` maps GRANT_LOST to NEEDS_ATTENTION), a row left FETCHING by a killed process (`retryPending`), and the ledger row written when `getMeta` fails (`J/drive/DriveInbox.kt:78-84`).

A picked file is never listed again, so a wrong mapping to REJECTED loses the pick silently. A body that ends short without an exception does map to REJECTED through SIZE_MISMATCH (`:200-212`) and is not retried.
**Fix:** Add a mid-body failure knob and assert NEEDS_ATTENTION/NETWORK followed by a successful `retryPending`. Seed a FETCHING row and assert it is retried. Fail `getMeta` once and assert the pick survives. Decide whether SIZE_MISMATCH should be retryable and pin that choice.

### P5-WR-11: SettingsUiTest checks its own copy of the controller

**Classification:** WARNING
**File:** `T/ui/SettingsUiTest.kt:80-86,201-207`
**Issue:** The helper `row()` re-implements `SettingsController.refresh` (`J/app/SettingsController.kt:286-293`). `storageLocked` then asserts that this helper returns STORAGE_LOCKED, so it cannot fail if the controller starts showing "No key" for a locked keychain. `enterTestShowStatus` likewise performs the controller's save and test steps by hand. The real controller is driven only by `PrivacyLogTest.fullGraphSweep` (save, then any status). `removeKey` has no test.
**Fix:** Build an `AppGraph` with a locked store (`LockableStore` in `SyncBannerUiTest` already does this) and assert `graph.settings.state` rows: STORAGE_LOCKED when locked, NO_KEY when empty, WORKS after `saveKey`, NO_KEY after `removeKey`. Delete the helper.

### P5-WR-12: Plaud's real file layout never goes through verification

**Classification:** WARNING
**File:** `T/audio/OggDemuxTest.kt:39,59`; `T/vault/VaultVerifyTest.kt`; `T/vault/DownloadJobTest.kt`
**Issue:** `plaud-shape.ogg` reproduces Plaud's layout, an Opus stream grouped with a non-audio one. Only the demux and Android decode/playback tests use it. Verify, commit and download tests use the single-stream `opus.ogg`. A change to the Ogg CRC, end-of-stream or duration checks that rejects grouped streams would mark every real Plaud recording Damaged with the suite green.
**Fix:** Add a `VaultVerifyTest` case that expects Ok with the right duration for `plaud-shape.ogg`, one with its last page cut that expects a reject, and one `DownloadJobTest` run that ends Safe with it.

## Info

### P5-IN-01: "Drive and Plaud stay read-only" does not check that

**File:** `T/app/AppGraphE2ETest.kt:443`
**Issue:** It only rejects methods other than GET and POST, so a Drive upload by POST would pass. `DriveInboxTest.assertOnlyGetsAndOneCreate` is the stronger check.
**Fix:** Assert that no POST reaches the Drive API host.

### P5-IN-02: One key-leak assertion is empty

**File:** `T/privacy/PrivacyLogTest.kt:243-251`
**Issue:** `dbHoldsNoUrlOrKey` saves the key into an unrelated in-memory store, so the key can never reach the DB it scans. `fullGraphSweep` covers the real path.
**Fix:** Drop the key from this test, or save it through the graph.

### P5-IN-03: "RefusesEveryDelete" does not cover REPLACE

**File:** `T/db/NoDeleteTriggerTest.kt:81-98`
**Issue:** `INSERT OR REPLACE` bypasses the delete triggers, as `scripts/no-delete-scan.sh:10-12` itself documents. The scan bans it, so the guarantee holds, but not at the layer this test names.
**Fix:** Say so in the test's KDoc.

### P5-IN-04: Title truncation is tested with ASCII only

**File:** `T/importer/ImporterTest.kt:238`
**Issue:** The code cuts by code point. A regression to `take(120)` would split an emoji and still pass.
**Fix:** Add a case with 121 emoji.

### P5-IN-05: Most graph tests close the DB without waiting for background work

**File:** `T/app/AppGraphE2ETest.kt:98-101`; `T/ui/SyncBannerUiTest.kt:82-85`; `T/ui/AdaptiveShellUiTest.kt:98-101`; `T/library/FolderOpsTest.kt:95-98`
**Issue:** `scope.cancel()` is followed at once by `db.close()`. Work still running can hit a closed DB or log into the next test's `AppLog.sink`. Two tests already use `cancelAndJoin` (`AppGraphE2ETest.kt:445`, `DriveInboxTest.kt:111`).
**Fix:** Use `cancelAndJoin` in all of them.

### P5-IN-06: Two "nothing changed" checks do not wait for the state to settle

**File:** `T/ui/SyncBannerUiTest.kt:149-152,335-337`
**Issue:** The alerts flow updates on another dispatcher. Checking right after `waitForIdle()` can read the old value, so a late duplicate or wrongly raised banner could be missed.
**Fix:** Wait on a positive signal first, such as the second sync's stored attempt time, then assert.

### P5-IN-07: Small test helpers are copied between files

**File:** `T/plaud/PlaudGetFileTest.kt:273`; `T/sync/TracerE2ETest.kt:136`; `T/vault/DownloadJobTest.kt:69,126`; `T/importer/ImporterTest.kt:144-163`
**Issue:** The "dump every DB cell" helper exists three times and the full-disk vault stub twice. A table missed in one copy weakens that leak check only.
**Fix:** Move both to `fakes/TestDoubles.kt`.


_Reviewer: Claude (gsd-code-reviewer), part 5 of 5_
_Depth: standard_
