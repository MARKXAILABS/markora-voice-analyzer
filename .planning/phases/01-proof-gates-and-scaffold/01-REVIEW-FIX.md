---
phase: 01-proof-gates-and-scaffold
fixed_at: 2026-12-05T09:24:14Z
review_path: .planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md
iteration: 1
findings_in_scope: 11
fixed: 11
skipped: 0
status: all_fixed
---

# Phase 1: Code Review Fix Report

**Fixed at:** 2026-12-05T09:24:14Z
**Source review:** .planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md
**Iteration:** 1

**Summary:**
- Findings in scope: 11 (CR-01, WR-01 to WR-10; the 10 Info findings are out of scope and stay documented in REVIEW.md)
- Fixed: 11
- Skipped: 0

Every fix that changes logic left a runnable check behind. Each check was run **red** against the pre-fix code (by restoring the old source, or by mutating the fix away) and then **green** against the fix.

## Fixed Issues

### CR-01: Privacy gate passes binary blobs and annotated tag messages unscanned

**Files modified:** `scripts/privacy-scan.sh`, `scripts/test_privacy_scan.py`
**Commit:** 896e89b
**Applied fix:**
- **Binary blobs.** Changing the tree scan to `git grep -a` was not enough. POSIX `regexec` stops at the first NUL byte, so a match after a NUL still passed (checked on a scratch repo). The scan now uses `LC_ALL=C git grep -a -n -o -P`. The existing patterns read the same way in PCRE. `LC_ALL=C` keeps PCRE out of UTF mode, because binary data is not valid UTF-8. A git built without PCRE exits 128, so the scan fails closed with exit 2.
- **Annotated tags.** Each tag object listed by `git for-each-ref refs/tags` is scanned through `git cat-file -p`, which covers the tagger line and the message.
- **Not covered.** UTF-16 text (a NUL between every ASCII byte) still does not match. This is noted in the script header.
- **Tests.** `binary_blob_scanned` plants a home path and an e-mail behind a NUL byte, and also checks a clean binary twin. `annotated_tag_scanned` plants a home path in a tag message and an e-mail in the tagger identity. Both were red on the old script.

### WR-01: Privacy scan misses common phone and home-path formats

**Files modified:** `scripts/privacy-scan.sh`, `scripts/test_privacy_scan.py`
**Commit:** 14be1fd
**Applied fix:**
- **Indian numbers.** The `phone-in` pattern now accepts an optional `+91`, `91` or trunk `0` prefix. The 10 digits starting 6-9 may be grouped 5-5, 3-3-4 or written contiguously. The existing boundary classes are kept, so hashes and URL slugs still pass.
- **US-style numbers.** `phone-intl` gained a bounded `(NNN) NNN-NNNN` / `NNN NNN-NNNN` alternation.
- **Home paths.** `/users/` is matched case-insensitively, and a Windows `X:\Users\<name>` alternation was added.
- **Allowlists.** The widened patterns hit real repo content. Every hit was inspected, and none was a leak:
  - **Two API URL paths in planning docs:** a GitHub REST path naming the public org, and the Plaud partner-API `access-token` path. They are allowed as exact lowercase strings, with the reason in a comment.
  - **The review report's own synthetic examples:** 16 hits across history, at REVIEW.md lines 136-139. That file is already in committed history, so it cannot be rewritten. The examples are allowed only in that one file, by path plus digit value. The digits are split in the script source so it does not match itself. The same digits planted anywhere else still hit: `phone_rules` plants the same sequence in another file.
- **Tests.** Each format the review listed is planted in `phone_rules`. These cases were red on the old script.

### WR-02: SDK spike runner puts key text in argv, and prints logcat SPIKE lines even when the leak counter fires

**Files modified:** `scripts/run-sdk-spike.sh`, `scripts/test_run_sdk_spike.py` (new), `.github/workflows/ci.yml`
**Commit:** e85b1e1
**Applied fix:**
- **Key text out of argv.** `count()` now runs `grep -cFf <(printf '%s\n' "$1")`. `printf` is a builtin and the pattern reaches grep over a pipe, so no external argv carries key text.
- **SPIKE lines guarded.** Logcat SPIKE lines are printed only when the logcat hit count is 0. Otherwise the script prints `LOGCAT-SPIKE-LINES: withheld`.
- **Test hook.** `MARKORA_ADB` overrides the adb path; the script header documents it.
- **New hermetic test.** It uses a fake adb, a fake `security`, a fake `scripts/gw`, and argv-logging wrappers around grep/awk/tr/wc. It asserts:
  - the key is delivered over stdin;
  - no part of the key's secret tail appears in any argv or in the output;
  - SPIKE lines are withheld when logcat holds the key.
- **Red check.** On the old logic (with only the adb override added), the test failed with "key text in an external argv".
- The test is wired into CI.

### WR-03: Import copy is not durable, and dedup trusts an existing file without verifying it

**Files modified:** `androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt`, `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt`, `androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt`, `desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/DropImportTest.kt`
**Commit:** 533ad4c
**Applied fix:** Both twins were changed together.
- **fsync before the rename.** Android calls `out.fd.sync()` inside the `use` block. Desktop calls `FileChannel.open(tmp, WRITE).force(true)`.
- **Existing files are re-checked.** An existing `<sha256>.<ext>` is trusted only when it is a regular file and both its size and its streamed SHA-256 match. Otherwise the fresh copy replaces it through rename(2) or `ATOMIC_MOVE`.
- **Deliberately skipped (`ponytail:` note):** the directory is not fsynced. A crash right after the rename can at worst lose the rename; the import is then redone. It never leaves torn content under a hash name.
- **Tests.** `corruptExistingCopyIsReplaced` exists in both suites, with a torn (short) file and a same-size wrong-content file. It was red on the old sources: 1 failure in each suite.
- **fsync itself is not unit-testable** without crash simulation, so it was verified by reading the code only.

### WR-04: Android share target accepts `file://` (and any scheme) from any app

**Files modified:** `androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt`, `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt`, `androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt`
**Commits:** 912670e, 2f2d353
**Applied fix:**
- **The gate.** A pure `isShareableScheme(scheme)` returns true only for an exact `content`, the same exact match that `ContentResolver` uses to pick the provider path. `MainActivity.importPending` refuses anything else with a status message and an `IMPORT_REFUSED non-content URI` log line. The URI is not logged.
- **Test.** `onlyContentSchemeIsShareable` covers file, FILE, android.resource, http, CONTENT, empty and null. A mutation check (making the gate permissive) turned the test red.
- **Follow-up commit 2f2d353.** The first version of the KDoc named the app literally, which the C-02 `:appNameScan` gate (part of `check`) rejects. The follow-up is a comment-only change.

### WR-05: Fold/unfold or rotation during an import leaves "Importing…" on screen and logs a false IMPORT_FAIL

**Files modified:** `androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt`, `androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt`, `androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt`
**Commit:** 4d5cb34
**Status:** fixed: requires human verification (lifecycle/state logic)
**Applied fix:**
- **Survives configuration changes.** The import job and its status moved into `ImportViewModel`, which runs on `viewModelScope`. A fold/unfold or rotation keeps the ViewModel, so the copy is not cancelled and its result reaches the recreated activity.
- **Cancellation is rethrown.** The status mapping is now a pure `importStatus(...)` that rethrows `CancellationException` before the generic catch, so a cancellation no longer logs a false `IMPORT_FAIL`.
- **Process death.** If the process dies while the saved status says "Importing…", the restored screen shows "Import interrupted: share the file again." instead of sticking.
- **Tests.**
  - `cancelledImportIsRethrownNotLoggedAsFailure` was red when the rethrow was mutated away.
  - `importStatusReportsSuccessAndFailure` pins the IMPORT_OK and IMPORT_FAIL log lines and the status text.
- **Human check still needed.** Survival across a configuration change is framework behaviour that the unit tests cannot cover. Someone needs to fold or unfold the device mid-import and confirm that the SHA-256 shows on screen and logcat has one `IMPORT_OK`.

### WR-06: Malformed or zero-length Opus packets desync the timeline or abort playback

**Files modified:** `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OggOpusReader.kt`, `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/player/OpusPlayer.kt`, `desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusPlayerTest.kt`
**Commit:** 20bd395
**Status:** fixed: requires human verification (decoder/timeline logic)
**Applied fix:**
- **`samplesIn`** turns Concentus's negative error codes into 0.
- **`read()`:**
  - skips 0-sample packets (empty or unparseable) without decoding, so they count 0 samples in `position()`, `computeStartGranule()` and `read()` alike;
  - decodes each packet with its own duration as `frame_size`, where it used to pass `MAX_FRAME`;
  - on `OpusException`, conceals exactly that duration with PLC, falling back to silence if PLC itself fails.
- **Test.** `malformedAndEmptyPacketsKeepTimelineAndDoNotAbort` remuxes one mid page of a 10 s pink-noise file and gives it a valid CRC. The page gets an empty packet, a 1-byte code-3 packet, and an undecodable code-1 packet that replaces the first packet with the same duration. The test asserts:
  - the full decode length is unchanged and the file is not flagged truncated;
  - a seek whose 80 ms pre-roll decodes through the damaged packets lands within 60 ms.
- **Red checks.**
  - Old code: `samplesIn` returned -4.
  - Fixed reader with the old player: `OpusException` escaped `decodeAll`.
- **No regression.** The existing seek and speed tests stayed green with the new `frame_size`.

### WR-07: Probe accepts an OAuth `error` callback before checking `state`

**Files modified:** `tools/plaud-probe/probe.py`, `tools/plaud-probe/test_probe.py`
**Commit:** 3b5572a
**Applied fix:**
- **Order.** The constant-time `state` comparison now runs before the `error` branch. An error callback without the probe's state becomes `Local("callback state mismatch")`: exit 2, and no verdict is written.
- **Test fake.** The fake server gained an `authorize_error` knob: `forged` omits the state, `real` echoes it.
- **Test.** `authorize_error_needs_state` checks two cases:
  - a forged error gives exit 2 with no ROUTE-VERDICT;
  - a real error gives `BLOCKED` (exit 10), with no secrets in the output.
- **Red check.** On the old probe, the forged case returned exit 10.

### WR-08: Licence-header gate misses common GPL spellings and licence files

**Files modified:** `scripts/licence-header-scan.sh`, `scripts/test_licence_header_scan.py` (new), `.github/workflows/ci.yml`
**Commit:** a180cbb
**Applied fix:**
- **New patterns.** `(a|l)?gpl[ -]?v?<digit>` and `the (a|l)?gpl`.
- **Wider pathspec.** The scan now covers every text file (`-- . ':!*.md'` plus the two scanners). Before, it covered nine extensions, so extension-less COPYING/LICENSE files, `*.c`, `*.gradle` and `*.properties` were skipped.
- **Why Markdown is excluded.** I measured the widened scan with Markdown included and got 80 hits, all in planning and legal prose that discusses the D-30 policy (THIRD_PARTY.md, REPORT.md, `.planning/`). The scan is clean on the repo without them.
- **New red/green test.** It plants each spelling and a COPYING file in throwaway repos, and checks a clean twin that includes an MIT SPDX line, a "gplot" identifier and a Markdown mention. It was red on the old script. The test is wired into CI.

### WR-09: `!fixtures/**` re-includes secrets, and the no-audio hook is case-sensitive with a short extension list

**Files modified:** `.gitignore`, `.pre-commit-config.yaml`, `scripts/test_ignore_rules.py` (new), `.github/workflows/ci.yml`
**Commit:** 016c0c1
**Applied fix:**
- **`.gitignore` order.** The audio block, with its `!fixtures/**` negation, now comes first. Because the last matching pattern wins, the negation can only override the audio patterns. Keystores, keys, `local.properties`, `.env*` and `build/` stay ignored under `fixtures/`.
- **No-audio hook.** It is now `(?i)` and also covers oga, mp4, webm, amr, 3gp, caf and wma. `.gitignore` uses the same list. No tracked file is newly ignored: 0 tracked files have the new extensions.
- **New check.** `test_ignore_rules.py` uses `git check-ignore --no-index` on secret paths under `fixtures/` and on audio paths inside and outside it. It also tests the hook regex, read from the YAML, against uppercase names and the new extensions. It was red on the old config: `fixtures/release.keystore` was not ignored, and the old regex missed REC.MP3, a.WAV, .webm and .amr. The check is wired into CI.

### WR-10: `fetch_public.py` overwrites the frozen references before the refs.lock check

**Files modified:** `tools/stt-eval/fetch_public.py`, `tools/stt-eval/test_fetch.py`
**Commit:** cfceb2e
**Applied fix:**
- **In memory first.** `run()` now builds `{path: text}` for the references in memory.
- **`write_lock(golden, texts)`:**
  - hashes the UTF-8 bytes;
  - raises `Fail(3)` before touching disk when an existing `refs.lock` differs;
  - writes the references and the lock only when the lock matches or does not exist yet.
- **Ordering.** The check also runs before `golden.json` is written.
- **Tests.**
  - `test_refs_lock_written_once` was adapted to the in-memory API. All of its original assertions are kept, and a new one checks that the frozen file survives a mismatch.
  - The new `test_converter_change_leaves_frozen_refs` runs a real fetch, then re-runs it with a patched converter (`fp.clean`). It expects exit 3, with `refs/HI-1.txt` and `refs.lock` byte-identical afterwards.
  - Red on the old code: the frozen reference was overwritten.

## Verification

All gates below ran in the **orchestrator-provided isolated worktree** (`.claude/worktrees/agent-a9925b6ac82208826`, branch `worktree-agent-a9925b6ac82208826`). A gitignored `local.properties` (the `sdk.dir` line only) was copied in from the main checkout so the Android tasks could run. The numbers can be reproduced from any checkout of the final HEAD.

| Gate | Command | Result |
|---|---|---|
| Gradle (as CI runs it) | `scripts/gw check :androidApp:assembleDebug` | exit 0: Android lint, Licensee, `APP-NAME-SCAN: clean`, `LICENCE-HEADER-SCAN: clean` |
| JVM tests | `scripts/gw :shared:jvmTest :desktopApp:jvmTest --rerun` | ConsentScreenTest 2, TrigramJvmTest 9, ConsentMarkerTest 4, DropImportTest 12, OpusPlayerTest 11: 0 failures |
| Android unit tests | `scripts/gw :androidApp:testDebugUnitTest --rerun` | ImportCopierTest 14, 0 failures |
| Privacy-scan self-test | `python3 -I scripts/test_privacy_scan.py` | 11/11 ok |
| SDK spike runner self-test | `python3 -I scripts/test_run_sdk_spike.py` | 2/2 ok |
| Licence-scan self-test | `python3 -I scripts/test_licence_header_scan.py` | 2/2 ok |
| Ignore-rules self-test | `python3 -I scripts/test_ignore_rules.py` | 3/3 ok |
| Plaud probe | `python3 -I tools/plaud-probe/test_probe.py` | 16/16 passed |
| STT fetch | `python3 -I tools/stt-eval/test_fetch.py` | 23 ok, 0 FAIL |
| STT eval | `uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/test_eval.py` | 26 ok, 0 FAIL |
| Privacy scan on this repo | `bash scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=143` |

**Not verified here:**
- **CI.** Nothing was pushed, so CI has not run. Three new self-test steps were added to the CI `privacy` job.
- **WR-05 on the device.** Fold or unfold mid-import has not been tried on the phone.
- **PCRE on CI's git.** The ubuntu-latest git package is built with PCRE2. If it were not, the privacy scan would fail closed with exit 2 rather than pass.

---

_Fixed: 2026-12-05T09:24:14Z_
_Fixer: Claude (gsd-code-fixer)_
_Iteration: 1_
