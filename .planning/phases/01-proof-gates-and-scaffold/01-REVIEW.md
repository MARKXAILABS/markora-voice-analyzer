---
phase: 01-proof-gates-and-scaffold
reviewed: 2026-12-05T09:00:08Z
depth: standard
files_reviewed: 55
files_reviewed_list:
  - .github/workflows/ci.yml
  - .gitignore
  - .gitleaks.toml
  - .pre-commit-config.yaml
  - .secrets.baseline
  - androidApp/build.gradle.kts
  - androidApp/src/androidTest/kotlin/com/markxailabs/markora/spike/AnthropicSdkSpikeTest.kt
  - androidApp/src/main/AndroidManifest.xml
  - androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt
  - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
  - androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt
  - build.gradle.kts
  - desktopApp/build.gradle.kts
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/ConsentMarker.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OggOpusReader.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusCheck.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusPlayer.kt
  - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/Tools.kt
  - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/ConsentMarkerTest.kt
  - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/DropImportTest.kt
  - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusPlayerTest.kt
  - gradle.properties
  - gradle/gradle-daemon-jvm.properties
  - gradle/libs.versions.toml
  - gradle/wrapper/gradle-wrapper.properties
  - scripts/app-name-scan.sh
  - scripts/bootstrap-macos.sh
  - scripts/gw
  - scripts/licence-header-scan.sh
  - scripts/operator-preflight.sh
  - scripts/privacy-scan.sh
  - scripts/run-sdk-spike.sh
  - scripts/test_privacy_scan.py
  - settings.gradle.kts
  - shared/build.gradle.kts
  - shared/src/androidDeviceTest/kotlin/com/markxailabs/markora/spike/TrigramDeviceTest.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/App.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/ConsentScreen.kt
  - shared/src/commonMain/kotlin/com/markxailabs/markora/spike/SpikeDatabase.kt
  - shared/src/commonTest/kotlin/com/markxailabs/markora/spike/TrigramChecks.kt
  - shared/src/jvmTest/kotlin/com/markxailabs/markora/ConsentScreenTest.kt
  - shared/src/jvmTest/kotlin/com/markxailabs/markora/spike/TrigramJvmTest.kt
  - tools/concentus-provenance.sh
  - tools/evidence.sh
  - tools/plaud-probe/probe.py
  - tools/plaud-probe/test_probe.py
  - tools/stt-eval/eval.py
  - tools/stt-eval/fetch_public.py
  - tools/stt-eval/public-manifest.json
  - tools/stt-eval/requirements.in
  - tools/stt-eval/requirements.txt
  - tools/stt-eval/test_eval.py
  - tools/stt-eval/test_fetch.py
findings:
  critical: 1
  warning: 10
  info: 10
  total: 21
status: issues_found
---

# Phase 1: Code Review Report

**Reviewed:** 2026-12-05T09:00:08Z
**Depth:** standard
**Files Reviewed:** 55
**Status:** issues_found

## Scope

- **Reviewed:** the 55 code, config and script files listed above. The prose docs (CLAUDE.md, REPORT.md, THIRD_PARTY.md) were not reviewed, except for one THIRD_PARTY.md line used as evidence in IN-06.
- **Excluded on purpose:** `desktopApp/src/jvmMain/java/org/concentus/**` (125 vendored files) and `desktopApp/src/jvmMain/java/sonic/Sonic.java`. These are third-party sources pinned by hash, and `tools/concentus-provenance.sh` re-checks the Concentus files; that script itself was reviewed. `gradlew`, `gradlew.bat` and `gradle-wrapper.jar` are generated files. The Concentus sources were only read to check how the code under review calls them: `OpusPacketInfo.getNumSamples` and `OpusDecoder.decode`, for WR-06.
- **Not done:** the Keychain was never read. No secret values were printed. No source files were changed.

## Summary

The security-sensitive surfaces are mostly careful. The Plaud probe holds every live secret, redacts and self-checks before it writes evidence, uses PKCE and compares `state` in constant time. The Deepgram and Anthropic keys are read inside the process and are never put in argv. FLEURS tar members are taken as bytes only, never extracted to paths. Import file names are content hashes, with a strict whitelist for the extension.

The main defect is in the publication gate. `scripts/privacy-scan.sh` passes **any binary blob** and **any annotated tag message**, whatever they contain. Both were shown on a throwaway repo: a NUL-containing file holding a home path and an e-mail address, plus a tag message holding a home path, gave `PRIVACY-SCAN hits=0`, exit 0. A second check found no current leak through this gap: the only binary blob in the history is `gradle-wrapper.jar`, and the repo has no tags.

Other concerns:
- **Holes in the other gates.** Common phone and path formats pass the privacy scan. Common GPL spellings pass the licence scan. `!fixtures/**` re-includes keys and keystores.
- **Import durability.** There is no fsync before the rename, and a file already present under the hash name is trusted without being checked.
- **Android share target.** It accepts `file://` URIs from any app.
- **Fold/unfold during an import.** The status sticks at "Importing…" and the cancellation is logged as `IMPORT_FAIL`.
- **Malformed Opus packets.** `samplesIn` and `decode` disagree about them, and one bad packet aborts playback.
- **Forged OAuth error callback.** The probe accepts an `error` callback before it checks `state`, which can produce a false BLOCKED verdict.
- **SDK spike runner.** It puts 12 characters of the API key into a `grep` argv, which breaks its own "never in any argv" invariant.

## Drift Findings (drift.py, advisory)

- Command (run from the repo root): `"$(command -v python || command -v python3)" ~/.claude/custom/drift/drift.py --base ad7c6ad5ec267b04f308b8945348a6851b5c3f98 --json -- . ':!.planning/' ':!desktopApp/src/jvmMain/java/'`. The extra exclusion is the vendored Concentus/Sonic tree, which is out of scope as described above.
- Exit code: `0`. `total_findings: 4`. `by_kind: {clone: 2, empty-catch: 1, stub-body: 1}`. `truncated: 0`. Allowlist-suppressed: 0.
- `clone` `tools/stt-eval/eval.py:183 read_keyterms` ~ `eval.py:336 read_ledger`: dismissed. They are two 3-line readers with different parsing (strip vs `json.loads`), and sharing them would add indirection without removing a fix-twice risk.
- `empty-catch` `desktopApp/.../ConsentMarker.kt:23`: dismissed. This is intentional idempotency (`FileAlreadyExistsException` means consent was already given), it is commented, and `ConsentMarkerTest.concurrentAcceptsBothReturnAndLeaveOneMarker` covers it.
- `clone` `tools/stt-eval/eval.py:529 read_key` ~ `eval.py:538 duration_s`: dismissed. Both are thin `subprocess.run` wrappers with different commands and error text.
- `stub-body` `tools/plaud-probe/probe.py:375 log_message`: dismissed. The override deliberately silences `BaseHTTPRequestHandler`'s stderr access log, which would otherwise print the callback query, including the OAuth `code` and `state`, to the terminal. Proposed allowlist line: `tools/plaud-probe/probe.py:*log_message silences http.server access log (would print the OAuth code)`.

## Narrative Findings (AI reviewer)

## Critical Issues

### CR-01: Privacy gate passes binary blobs and annotated tag messages unscanned

**File:** `scripts/privacy-scan.sh:63`, `scripts/privacy-scan.sh:81-91`
**Issue:**
- `git grep -I` skips every blob that git classifies as binary, meaning any NUL byte. Examples: a PNG screenshot with EXIF data, a PDF, an SQLite DB, a zip/jar, or a UTF-16 text file.
- `git rev-list --all` plus `git log -1 --format=%B <commit>` only covers commit objects. Annotated tag messages and tagger identities are never scanned.

Demonstrated on a scratch repo. A file containing `x\0y /Users/<planted> z <planted>@corpmail.io`, plus `git tag -a v1 -m "see /Users/<planted>"`, gave `PRIVACY-SCAN hits=0 revs=1`, exit 0. This script is the blocking D-22 gate for a public, permanent repo, and its header promises to scan "the tree of every commit". A binary leak is exactly the kind of mistake it exists to catch: the D-21 inner-screen screencap, an exported recording, a DB dump. No current leak was found (the only historical binary blob is `gradle-wrapper.jar`, with 0 hits, and no tags exist), but the gate does not enforce its contract.
**Fix:**
```bash
# 1) scan binary blobs as text too (-a), but keep the output to path:line only
out=$(git grep -a -n -o -E "${P[@]}" ${rev:+"$rev"} --); rc=$?
# 2) scan annotated tag objects: the raw object holds the tagger line and the message
for tag in $(git for-each-ref --format='%(objecttype) %(objectname)' refs/tags | awk '$1=="tag"{print $2}'); do
  scan_text "$tag" tag "$(git cat-file -p "$tag")"
done
```
Add a red/green case for each to `scripts/test_privacy_scan.py`: a binary file with a planted home path, and an annotated tag with one.

## Warnings

### WR-01: Privacy scan misses common phone and home-path formats

**File:** `scripts/privacy-scan.sh:24-27`
**Issue:** Each of these was planted in a scratch repo and passed with 0 hits:
- `09876543210`: Indian trunk-0 prefix. The leading-boundary class rejects a preceding digit, and `0` is not in `[6-9]`.
- `919876543210`: `91` without the `+`.
- `987 654 3210`: 3-3-4 grouping. The pattern needs 5 contiguous digits.
- `(415) 555-0123`: international number without `+`.
- `/users/<name>`: lowercase. macOS paths are case-insensitive.
- `C:\Users\<name>`.

Only the 5-5 Indian form and `+`-prefixed numbers are caught.
**Fix:** Add the alternations `0?[6-9][0-9]{9}`, `(\+?91[ -]?)?[6-9][0-9]{2}[ -]?[0-9]{3}[ -]?[0-9]{4}` and `\(?[0-9]{3}\)?[ -][0-9]{3}-[0-9]{4}`. For paths, use `git grep -i` for the home class, plus `[A-Za-z]:\\\\Users\\\\[A-Za-z0-9._-]+`. Plant each format in `test_privacy_scan.py` so a regression fails CI.

### WR-02: SDK spike runner puts key text in argv, and prints logcat SPIKE lines even when the leak counter fires

**File:** `scripts/run-sdk-spike.sh:31`, `:55`, `:58`, `:65`
**Issue:**
- **Key text in argv.** The header promises the key is "Never in any argv". But `grep -cF -- "$suffix"` (lines 55 and 58) runs the external `/usr/bin/grep` with the last 12 characters of the live Anthropic key as an argument. Any local process can read it from `ps` while the grep runs. (`$prefix` is the public `sk-ant-api03` stem and is harmless.)
- **Unguarded logcat output.** Line 65 prints every `markora: SPIKE` logcat line unconditionally. The instrumentation output is withheld when it contains key text (lines 59-61), but the logcat output gets no such guard. If a SPIKE line is the thing that leaked, it goes to the operator's terminal, and from there into evidence, before `SPIKE-RESULT: FAIL`.
**Fix:**
```bash
count() { grep -cFf <(printf '%s\n' "$1") <<<"$2" || true; }   # pattern via fd, not argv
leaked=$(( $(count "$prefix" "$logcat") + $(count "$suffix" "$logcat") ))
...
if [ "$leaked" -eq 0 ]; then grep -E ' markora *: SPIKE ' <<<"$logcat" || true
else printf 'LOGCAT-SPIKE-LINES: withheld (key text present)\n'; fi
```

### WR-03: Import copy is not durable, and dedup trusts an existing file without verifying it

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt:30-33`; `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt:41-44`
**Issue:**
- **No fsync before the rename.** Both copies write the temp file and rename it to `<sha256>.<ext>` without an fsync. After a power loss or kernel crash, ext4/f2fs (Android) and APFS can leave the renamed file zero-length or torn, so a file whose name is a hash no longer matches its content.
- **Existing files are never checked.** The dedup check `if (!target.exists())` then trusts that file for good: every later import of the same audio is skipped, and the corrupt copy is the only one kept. That goes against the core value ("no lost audio").
- **Fix both copies together.** The two implementations are deliberate twins (`ponytail:` note in DropImport.kt), so a fix applied to one will miss the other.
**Fix:** fsync the temp file before the rename (Android: `FileOutputStream.fd.sync()` inside the `use` block; desktop: `FileChannel.open(tmp, WRITE).use { it.force(true) }`). When `target` exists, check that its length equals `bytes`, or re-hash it, and replace it if it differs:
```kotlin
if (target.exists() && target.length() == bytes) return Imported(target, bytes, sha)
if (!tmp.renameTo(target)) throw IOException("rename to content name failed")
```

### WR-04: Android share target accepts `file://` (and any scheme) from any app, so another app can make Markora copy its own private files

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:73`, `:83`
**Issue:** The activity is exported with an `ACTION_SEND audio/*` filter, and `EXTRA_STREAM` is used whatever its scheme. `ContentResolver.openInputStream` opens `file://` URIs inside Markora's own process, with Markora's permissions. So a malicious app (targeting an SDK below 24, which avoids `FileUriExposedException`) can send `file:///data/data/com.markxailabs.markora/...`, and Markora will copy its own private files into `files/import/`. Later phases send imports to STT providers and Drive, which turns this into exfiltration of app-private data (databases, token stores) to remote services.
**Fix:**
```kotlin
val uri = streamUri(share)?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT } ?: run {
    status = "Nothing to import: only shared files (content://) are accepted."; return
}
```

### WR-05: Fold/unfold or rotation during an import leaves "Importing…" on screen and logs a false IMPORT_FAIL

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:37-38`, `:64`, `:78-92`
**Issue:**
1. `pendingShare` is set to null before the coroutine starts, so `onSaveInstanceState` stores `KEY_HANDLED=true` and `KEY_STATUS="Importing…"`.
2. A configuration change destroys the activity. This is routine on the operator's Fold8, and the manifest has no `configChanges`. Destroying the activity cancels `lifecycleScope`.
3. The blocking copy in `withContext(Dispatchers.IO)` still finishes, so the file is imported. Then `withContext` throws `CancellationException`, which `catch (e: Exception)` swallows. The old activity logs `IMPORT_FAIL JobCancellationException`.
4. The recreated activity shows the saved "Importing…" for good, with no SHA-256 on screen and no retry.

The D-26 GO evidence depends on that on-screen hash and the logcat line. The code also breaks structured concurrency: `CancellationException` should be rethrown, not reported as a failure.
**Fix:** Run the import in a scope that survives the configuration change (a `ViewModel` with `viewModelScope`, holding the status as state), or persist the result and re-read it in `onCreate`. In the catch, add `catch (e: CancellationException) { throw e }` before `catch (e: Exception)`.

### WR-06: Malformed or zero-length Opus packets desync the timeline or abort playback

**File:** `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OggOpusReader.kt:161-162`; `OpusPlayer.kt:65-66`, `:86`
**Issue:**
- **Negative sample counts.** `samplesIn` returns `OpusPacketInfo.getNumSamples(...)` unchecked, and Concentus returns negative error codes (`OPUS_INVALID_PACKET = -4`) for code-3 packets shorter than 2 bytes or longer than 120 ms (OpusPacketInfo.java:168-183). `computeStartGranule` and `position()` then add negative sample counts: `pos` moves backwards and `startGranule` is inflated.
- **Zero-length packets.** `samplesIn` counts 0 for an empty packet. But `decoder.decode(data, 0, 0, …, MAX_FRAME, …)` runs packet-loss concealment for the whole `frame_size`, so it emits 5760 samples (120 ms) of PLC audio (OpusDecoder.java:553-565). Every empty packet adds 120 ms that the seek arithmetic does not know about.
- **Exceptions escape.** For any invalid non-empty packet, `decode` throws `OpusException` out of `read()`. That aborts `decodeAll()`, `stream()` and the `opus-play` thread on a single bad packet (a CRC only proves the bytes were not damaged in transit, not that the packet is valid Opus). The class doc promises it "never throws" for malformed input (T-08-02), which is true only for the page layer.
**Fix:** Treat `n <= 0` from `samplesIn` as an invalid packet: skip it in `position()` and `computeStartGranule`, and skip it in `read()` without decoding. Wrap `decoder.decode` in `try { … } catch (e: OpusException) { /* count as concealed */ }` and decode a lost packet's PLC with the previous packet's duration, not `MAX_FRAME`. Add a test that feeds a page with one corrupt packet and one empty packet, and check that the duration and seek error stay within tolerance.

### WR-07: Probe accepts an OAuth `error` callback before checking `state`, so anyone can forge a BLOCKED gate verdict

**File:** `tools/plaud-probe/probe.py:404-407`
**Issue:** `if "error" in got:` raises `Outcome("BLOCKED", …)` before the `state` comparison. Any web page open in the operator's browser, or any local process, can make a GET to `http://127.0.0.1:53682/callback?error=access_denied` during the 180-second window. The probe then writes a G1 evidence verdict `ROUTE-VERDICT official: BLOCKED` with attacker-chosen text (scrubbed), and that verdict decides the D-03 fallback route. RFC 6749 §4.1.2.1 requires `state` in error responses as well.
**Fix:**
```python
if not secrets.compare_digest(got.get("state", "").encode(), state.encode()):
    raise Local("callback state mismatch; nothing was exchanged")
if "error" in got:
    raise Outcome("BLOCKED", ...)
```

### WR-08: Licence-header gate misses common GPL spellings and licence files

**File:** `scripts/licence-header-scan.sh:11-17`
**Issue:** Tested directly with the scan's patterns. `Licensed under GPLv3`, `License: GPL v2 or later`, `under the terms of the GPL` and `LGPLv2.1` all pass. Only `GPL-<digit>` SPDX ids and the full "GNU … General Public License" phrase are caught. The pathspec also skips `COPYING`/`LICENSE` files (no extension) and `*.c`, `*.h`, `*.js`, `*.gradle`, `*.properties` and `*.md`, so a vendored directory that ships a `COPYING` file passes. This is the D-30 AGPL gate.
**Fix:** Add `-e '(^|[^[:alpha:]])(a|l)?gpl[ -]?v?[0-9]'` and `-e '(^|[^[:alpha:]])the (a|l)?gpl([^[:alpha:]]|$)'`. Widen the pathspec to every text file (`-- . ':!scripts/licence-header-scan.sh' ':!tools/concentus-provenance.sh' ':!*.md'`, or keep `*.md` and allow-list THIRD_PARTY.md by line).

### WR-09: `!fixtures/**` re-includes secrets, and the no-audio hook is case-sensitive with a short extension list

**File:** `.gitignore:26`; `.pre-commit-config.yaml:33`
**Issue:**
- **Negation re-includes secrets.** `!fixtures/**` comes after every earlier pattern, so it negates all of them. `git check-ignore` confirms that `fixtures/release.keystore`, `fixtures/x.key`, `fixtures/local.properties` and `fixtures/build/…` are NOT ignored (and `fixtures/.env*` by the same rule). D-31 says `.gitignore` blocks keystores and `local.properties` everywhere.
- **The hook misses uppercase and other formats.** The `no-audio` hook regex `\.(opus|ogg|mp3|…)$` is case-sensitive, so `REC.MP3` or `a.WAV` added with `git add -f` passes. It also omits `webm`, `mp4`, `amr`, `3gp`, `caf` and `wma`. On macOS `core.ignorecase=true` hides the uppercase case from `.gitignore`, but the hook is the backstop for force-adds.
**Fix:** In `.gitignore`, replace the blanket negation with audio-only negations (`!fixtures/**/*.mp3`, `!fixtures/**/*.opus`, …), or move the secret patterns after the negation. In the hook, use `files: (?i)\.(opus|ogg|oga|mp3|m4a|mp4|wav|flac|aac|aif|aiff|webm|amr|3gp|caf|wma)$`.

### WR-10: `fetch_public.py` overwrites the frozen references before the refs.lock check

**File:** `tools/stt-eval/fetch_public.py:475`, `:501`, `:428-436`
**Issue:**
- **Order.** Every run rewrites `refs/<id>.txt` and `coverage/<id>.txt` first (line 475) and only checks `refs.lock` afterwards (line 501).
- **Effect.** After any converter change, the D-08 frozen references are replaced on disk. Then `write_lock` raises `Fail(3, "refs.lock differs from the references; left untouched")`. The message is misleading: the lock is untouched, but the references it protects have already been overwritten, and the frozen versions are gone (eval.py then refuses every score until a manual restore).
**Fix:** Build the reference texts in memory and compare their hashes with `refs.lock` (when it exists) before writing anything. Write the reference files and the lock only when the comparison passes or no lock exists yet.

## Info

### IN-01: Ogg reader edge cases

**File:** `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OggOpusReader.kt:43-58`, `:66-69`, `:62-65`
**Issue:**
- **Serial sentinel.** `serial = -1` doubles as the "unset" marker, so a stream whose serial is `0xFFFFFFFF` is re-latched by the next page of any other multiplexed stream.
- **No resync.** One bad CRC or a stray byte mid-file ends the page index, and the rest of the recording becomes unplayable (libogg resyncs on the next `OggS`).
- **OpusTags unchecked.** The second packet is never checked for the `OpusTags` magic.
- **Output gain ignored.** The OpusHead output gain (bytes 16-17) is ignored, but RFC 7845 §5.1 says players must apply it.

**Fix:** Use a separate `var serialSet = false`, scan forward for the next `OggS` after a bad page (and still set `truncated`), check the `OpusTags` magic, and apply the gain (`10^(gain/(20*256))`) to PCM.

### IN-02: `Tools.runBytes` timeout is ineffective

**File:** `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/Tools.kt:18-19`
**Issue:** `p.inputStream.readBytes()` blocks until EOF before `waitFor(10, MINUTES)` is reached, so a hung ffmpeg hangs the test or CLI forever.
**Fix:** Read stdout on a thread (as is already done for stderr), then `waitFor` with the timeout and `destroyForcibly`.

### IN-03: eval.py accounting and decision edge cases

**File:** `tools/stt-eval/eval.py:621`, `:640`, `:404-413`, `:423`, `:306`
**Issue:**
- **Unrecorded spend.** A network timeout after Deepgram has processed (and billed) the request raises `Fail(1)` with no ledger entry, so the D-33 cap undercounts and a re-run spends again.
- **Bad cap value.** An invalid `MARKORA_STT_CAP_USD` value produces a raw traceback.
- **Division by zero.** A reference or hypothesis that normalises to zero tokens raises `ZeroDivisionError` in `per_clip` and in the table, and `speaker_guard` raises `max()` on an empty sequence when no config has speaker pairs.
- **Vacuous truth.** `c4_hi_all` starts as `True`, so with no `hinglish` clips the "C4 detects hi on every Hinglish clip" promotion is vacuously true. The current manifest has 4 Hinglish clips, so this is latent.

**Fix:** Append a `pending` ledger row before sending and settle it afterwards, validate the cap value, guard zero denominators, and require at least one Hinglish clip for the C4 promotion.

### IN-04: evidence.sh refusal patterns omit the Deepgram key shape, and an empty HOME loops forever

**File:** `tools/evidence.sh:34`, `:37`
**Issue:**
- **Missing pattern.** A bare 40-hex Deepgram key is not refused. Detect-secrets catches it at commit time, but the evidence file itself would already contain the key.
- **Infinite loop.** With `HOME=""`, macOS awk returns `index($0, "") == 1` (verified), so the rewrite loop prepends `~` forever.

**Fix:** Refuse when `HOME` is empty. Optionally refuse `\b[0-9a-f]{40}\b` lines that are not git SHAs (for example, not preceded by `git:` or `commit`).

### IN-05: CI hardening

**File:** `.github/workflows/ci.yml:13-15`, `:26`, `:58`
**Issue:**
- **Persisted token.** `actions/checkout` keeps the default `persist-credentials: true` in jobs that run repo scripts (the token is read-only, so the impact is low).
- **Cancelled main runs.** `cancel-in-progress: true` keyed on `github.ref` also cancels in-flight `main` runs, so some main commits never get a CI verdict.
- **Unpinned ffmpeg.** `apt-get install ffmpeg` is not pinned.

**Fix:** Set `persist-credentials: false`, and use `cancel-in-progress: ${{ github.event_name == 'pull_request' }}`.

### IN-06: Sonic.java has no re-check tool

**File:** `tools/concentus-provenance.sh` (covers Concentus only); THIRD_PARTY.md line 23
**Issue:** Sonic's sha256 was checked once when it was vendored. Nothing re-runs that check, unlike Concentus.
**Fix:** Add a `sonic` mode that compares `git hash-object desktopApp/src/jvmMain/java/sonic/Sonic.java` against the upstream blob at `1d70513…`.

### IN-07: fetch_public.py HTTP robustness

**File:** `tools/stt-eval/fetch_public.py:211-233`, `:136-147`
**Issue:**
- **Read errors not retried.** `IncompleteRead` or `ConnectionResetError` during `r.read()` is not retried and surfaces as a traceback, not exit 1.
- **Responses not closed.** Response objects are never closed.
- **Redirect downgrade.** Redirects may downgrade to `http://`. Integrity still holds through the TOFU sha256.
- **Large skipped members.** In stream mode, a non-matching tar member is read in full even when it is huge (only 20 members are bounded).

**Fix:** Use `with` blocks, include `http.client.HTTPException` and `OSError` in the retry set, and refuse a member over the size cap before skipping its data.

### IN-08: Smaller Android and desktop host gaps

**File:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt:38`, `:45`; `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/Main.kt:55`
**Issue:**
- **Lost pre-consent share.** A share delivered through `onNewIntent` before consent is lost on recreation, because `getIntent()` returns the original launch intent after a configuration change.
- **Crash on accept.** `marker.createNewFile()` (Android) and `ConsentMarker.accept` (desktop) run on the UI thread with no handling, so an `IOException` crashes the app.
- **Leftover temp files.** Leftover `import-*.part` files from a killed process are never cleaned up.

**Fix:** Persist the pending share URI in `outState`, catch the `IOException` and show an error, and sweep `*.part` files at startup.

### IN-09: `allowBackup="false"` does not stop device-to-device transfer on Android 12+

**File:** `androidApp/src/main/AndroidManifest.xml:8`
**Issue:** With targetSdk 37, D2D migration still copies app data unless `android:dataExtractionRules` excludes it. That matters for the "audio stays on the user's devices" constraint once imports hold real audio.
**Fix:** Add a `data_extraction_rules.xml` that excludes `files/import` from both `cloud-backup` and `device-transfer`, or decide explicitly that D2D is acceptable.

### IN-10: gitleaks content allowlist matches in every file

**File:** `.gitleaks.toml:9-12`
**Issue:** The allowlist is content-only, so any line in any file shaped `"hashed_secret": "<40 hex>"` is skipped. A Deepgram key is also 40 hex. This is contrived, and detect-secrets would still scan that line.
**Fix:** Keep it (the comment documents why), but add a red test that plants a key with this shape in a non-baseline file, to confirm detect-secrets still catches it.

---

_Reviewed: 2026-12-05T09:00:08Z_
_Reviewer: Claude (gsd-code-reviewer)_
_Depth: standard_
