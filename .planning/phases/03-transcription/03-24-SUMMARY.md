---
phase: 03-transcription
plan: 24
subsystem: proof-tools
status: partial # Task 1 is done; Task 2 is the operator's session and has not started
completed: 2027-01-01
tags: [session, backup, adb, device-suites, evidence]
requires:
  - phase: 03-transcription
    provides: "03-22: tools/proof/score_windows.py; 03-38: TranscriptBudgetTest and TranscriptPerfTest; 03-16, 03-40: the device suites"
provides:
  - "tools/proof/session.sh: the operator's session, one step per call, with a dry run (--print)"
  - "tools/proof/test_session.py: 23 cases on a fake phone and a fake Mac"
  - "Three evidence files with a pending verdict"
affects: [03-24 Task 2, 03-25, 03-42, 03-43]
estimate:
  tokens: 85000
actuals:
  tokens: 17600 # chars/4 over the added lines, before this file
  tasks: 1
  commits: 2 # before this file's own commit
plan_head_before: aeb8250c88a5bfea4e1e09327be7ddc06d1cb9f7
tech-stack:
  added: []
  patterns:
    - "A check that refuses a step runs before tools/evidence.sh, so a refusal never replaces the last good block"
    - "A library without a side file is read with immutable=1; one with a side file with -readonly"
key-files:
  created:
    - tools/proof/session.sh
    - tools/proof/test_session.py
    - .planning/phases/03-transcription/evidence/raw/operator-mac.md
    - .planning/phases/03-transcription/evidence/raw/operator-fold.md
    - .planning/phases/03-transcription/evidence/raw/d21-real.md
  modified: []
key-decisions:
  - "Task 1 ran although 03-22 is partial: it needs only that plan's scorer, which is merged and green (ruling of the coordinating session)"
  - "A copy counts only while its files and the device are unchanged; after the new version is on, the copy from before it is never made again"
  - "The phone's files are compared by SHA-256, where the plan asks for sizes"
requirements-completed: [] # all seven of this plan wait for Task 2
coverage:
  - id: D1
    description: "Every command of the session is one step that says what it does, and fails when its result is not proven"
    verification:
      - kind: unit
        ref: "tools/proof/test_session.py (23 cases), and the gate of Task 1, exit 0"
        status: pass
    human_judgment: false
  - id: D2
    description: "The steps on the real Mac and the real Fold"
    verification: []
    human_judgment: true
    rationale: "Task 2: no step has touched a real device yet"
---

# Phase 3 Plan 24: The session with the operator Summary

**The operator's session is a script with ten steps that puts a new version on a device only while a proven copy of the library exists. It is tested on a fake phone and a fake Mac only. The session itself has not taken place.**

| Task | State | Gate |
|---|---|---|
| 1. The script, its test, the evidence files | Complete | exit 0 |
| 2. The session (operator) | **Not started** | not run |

**Task 2 waits for the gap plans 03-42 and 03-43, merged and green.** The operator does the session once, on the version that will be merged.

## What was built

`tools/proof/session.sh --print` lists all steps and, above each, what the operator has done by then (12 lines for the Mac, 11 for the Fold). A step shows the same lines when it starts.

How a copy can look whole and not be, and what stops it:

| Danger | What the step does |
|---|---|
| Android starts the app again between the stop and the copy | Hashes on the phone before and after, and of the copy, must all be equal; the process must be absent |
| A file is cut (cable, full disk) | The same comparison |
| The side file was folded in half way | The same comparison, over the library and its side files together |
| The side file is none of SQLite's | Refused: SQLite would pass over it without a word |
| An older copy stands in the folder | Every copy gets a new folder; on the Mac the content is compared with the library |
| The app ran after the copy | `fold-install` and `mac-build` compare the device with the copy again, just before and, for the Mac, after |
| The copy was changed later | Its hashes are checked at every step |
| A failed copy after a good one | The good one stops counting when the next begins; its folder stays |
| A new copy after the upgrade | Refused, so the copy of version 1 stays the one that counts |
| Two starts at once | A lock |
| Two devices, one device twice, an emulator, another phone | Refused before anything is stopped |
| A damaged page in a table nobody counts | `integrity_check` |

Device suites are read case by case, because `am instrument` ends with 0 when a test fails. `fold-facts` compares the Safe recordings by id, not only by number.

## Found on the way

1. **A library whose app was closed well cannot be opened read-only.** SQLite wants to make a side file and may not ("unable to open database file"). Every Mac step after a clean quit would have failed. The script reads such a file as it stands. *Corrected after CI (run 53110126655, red on Linux):* only Apple's own `sqlite3` command refuses. The scorer's Python and the `sqlite3` of Linux open such a file, and leave two side files beside it. `score` therefore asks for an open app by looking at the library, not by waiting for an error; the case in `test_session.py` is unchanged.
2. **A full commit hash counts as a secret** in the gate of Task 2, because a Deepgram key has the same shape. The steps print the short hash. A test now asks the same question as the gate.
3. **The real-shaped file of 03-20 is 3 ms too long for the device case**, which asks for exactly 30 hours. `fold-perf-file` times a copy whose head says so (one page changed, checked on the real 461 MB file on the Mac). Its time is `PROOF load_real_shape_ms`, beside the one of the 67 MB file.

## Gates

| Command | Exit |
|---|---|
| The `<automated>` block of Task 1, word for word | 0 |
| `test_session.py`, 23 cases, bash 3.2 and bash 5.3 on the Mac | 0 |
| `test_score_windows.py` | 0 |
| `tools/test_evidence_tools.py` | 0 |
| `privacy-files.sh`, app-name, no-delete, licence-header and schema-freeze scans | 0 |
| The gate of Task 2 on the evidence of a whole made-up session | Every check passes up to its last one, `privacy-files.sh`, which needs the whole repository |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: it reads TAP only |

**Seen red.** Against a script that believes every exit code, 22 of 23 cases were red. `no_step_removes_data` was green there, and was seen red later with a planted removal. Then 59 faults were planted in the finished script, one at a time. Eight passed unnoticed at first: one check was not needed and went, and the others got a sharper test or the right one. All 59 are red now.

## Deviations from Plan

1. **[Ruling] 03-22 is partial, and this plan depends on it.** Task 1 needs only its scorer.
2. **[Rule 2] `TranscriptBudgetTest` always runs** in `fold-perf-file`, with `--rerun`, not only when the files are absent (asked for in the brief).
3. **[Rule 2] Hashes instead of sizes** for the files that go to the phone. A left-over side file in the cache is emptied first; SQLite would read it into the new file. It belongs to the made-up library, not to the app's.
4. **[Rule 2] More refusals than the plan names:** see the table above.
5. **The test grew in the second commit:** the left-over side file, the closed library, the rules of the suites one by one, the hidden damage, the secret shape. No assertion was weakened.

## Not verified

- **No step has run on a real device, and no Gradle task was started.** Not known: whether the phone's own `run-as`, `sha256sum`, `pidof` and `adb shell -T` answer like the fake ones. If one does not, the step stops; it does not pass.
- **The lock of the screen** is read from names that Android versions have used in `dumpsys window`. If Android 17 uses another, the step goes on and the suites themselves are red on a locked phone.
- **Linux:** not run here. CI runs the test there.

## For Task 2 and later plans

- The device suites start the app's process, so **they are the first to open the phone's library with the new version**, before the operator does. The copy is made before that.
- If 03-42 or 03-43 adds a `@Test` to one of the four suites, nothing has to change: the number comes from the source. A new line in `perf-result.txt` has to be added to `NUMBERS`.
- `fold-suites` runs for about ten minutes: start it in the background.
- If a database version 3 comes, `mac_version` is compared with 1 or 2 in four places of the script.
- The agent writes the ATTESTED lines by hand, in the words of the Task 2 gate.

## Self-Check: PASSED

The five files exist; the commits 223d0bb and 2121c88 exist.
