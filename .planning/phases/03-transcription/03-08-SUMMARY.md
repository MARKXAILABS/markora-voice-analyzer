---
phase: 03-transcription
plan: 08
subsystem: transcription
status: complete
completed: 2026-12-31
tags: [billing-probe, usage-log, speed-runs, spend-ledger, proof-runner]
requires:
  - phase: 03-transcription
    provides: "03-05: the proof runner, SpendLedger, detach.py, plaud_shape.py; 03-07: kept results and runs that are due now"
provides:
  - "BillingProbe: one request to Deepgram that is cut at half, dropped after the whole body, or stalled before the last 64 KB"
  - "UsageLookup: the amount of a request from Deepgram's log, found by tag"
  - "Runner modes billing <file> [cut|dropped|stalled], usage, speed <file>"
affects: [03-11, 03-20, 03-32]
estimate:
  tokens: 90000
actuals:
  tokens: 27490 # Task 1: 14,219; the repair of the reader with its evidence: 13,271
  tasks: 3
  commits: 2 # Task 1 only; the continuations are counted below
plan_head_before: f4b1462be0aeee2af6f7042262e9dc222e686fa2
continuation_head_before: a0150b33ce8eb6ab247df7babbe38b96e4e787b3
continuation_commits: 2 # before this file's own commit
second_continuation_head_before: 6b633a2233d4f9a121bd73b7815f4fcd910b5a26
second_continuation_commits: 17 # before the commit that completes this file
tech-stack:
  added: []
  patterns:
    - "A run of the proof runner ends its own coroutine scope, so several runs can follow each other in one process"
key-files:
  created:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbe.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/UsageLookup.kt
    - .planning/phases/03-transcription/evidence/raw/s4-speed.md
    - .planning/phases/03-transcription/evidence/raw/s2-billing.md
  modified:
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/ProofRunner.kt
    - tools/proof/run.sh
key-decisions:
  - "Mode speed was added, so that s4a, s4b and s4c are one detached command and the core length is worked out by code"
  - "An amount of 0 on a request that Deepgram turned away (401, 402, 403, 429) counts as absent: it says nothing about a broken upload"
  - "Only status 403 makes the log unreadable and both words unknown; any other failure ends mode usage with exit 1 and no words"
  - "The log is asked for without a limit; the page size comes from the answer, and a log without an end is a failed read"
requirements-completed: [STT-01, STT-11] # copied from the plan as the template asks; other plans of this phase declare them too
coverage:
  - id: D1
    description: "The three kinds of broken request can be made on demand, with the price reserved first"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#cutAtHalfNeverSendsTheRest"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#dropAfterBodySendsAllOnce"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#stallHoldsTheLastBlock"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#spendIsReservedFirst"
        status: pass
    human_judgment: false
  - id: D2
    description: "The cost of a case is read from the log by tag, a missing entry is absent, and no key or id is printed"
    requirement: "STT-11"
    verification:
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#usdByTag"
        status: pass
      - kind: integration
        ref: "desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/transcribe/BillingProbeTest.kt#keyNeverPrinted"
        status: pass
    human_judgment: false
  - id: D3
    description: "S-2: what Deepgram's log shows for the six real requests"
    requirement: "STT-11"
    verification:
      - kind: e2e
        ref: "evidence/raw/s2-billing.md, last block 'S-2 usage by case'; Task 2 <automated>, verbatim"
        status: pass
    human_judgment: true
    rationale: "All six requests are in the log, but its entries carry no amount field for this key, so both words are unknown and the log cannot say what a broken request costs"
  - id: D4
    description: "S-4: three real one-hour runs and the core length"
    requirement: "STT-01"
    verification:
      - kind: e2e
        ref: "evidence/raw/s4-speed.md, block 'S-4 one hour three times'; Task 3 <automated>, verbatim"
        status: pass
    human_judgment: false
---

# Phase 3 Plan 08: What a broken request costs, and how long an hour takes Summary

**S-4 is GO: one hour took 254.022 s at most, so 03-11 builds with `core_ms: 3300000`. S-2 is closed as `unknown`: the six requests are in Deepgram's log, but the log's entries carry no amount field for this key (names read from a request answered 200), so the log cannot say what a broken request costs.**

| For later plans | Value |
|---|---|
| `cut_upload_billed` | **unknown** |
| `dropped_after_body_billed` | **unknown** |
| `log_amounts` | **0**, of 461 entries |
| `log_entry_fields` | api_key_id, callback, created, other, path, project_uuid, response |
| `log_response_fields` | code, completed, deployment, details, token_details |
| `log_detail_fields` | channels, config, duration, features, metadata, method, models, streams, tags, tier, total_audio |
| `cut_1`, `cut_2` | status 422, US$ absent, both |
| `dropped_1`, `dropped_2` | status 200, US$ absent, both |
| `stalled_1`, `stalled_2` | status 408, US$ absent, both |
| Wall time of `s4a`, `s4b`, `s4c` | 135.234 s, 254.022 s, 189.740 s |
| `slowest_s` | 254.022 |
| `core_ms` | 3300000 |
| Ledger, this plan | US$1.248135: `s2` 0.312000, `s4` 0.936135 |
| Ledger, all runs | US$1.295368, with the US$0.047233 of S-5 |

The ledger holds expected prices, reserved before each request. What Deepgram really charged is not known.

- **03-11** builds with 55-minute cores (`CORE_MS = 3_300_000`).
- **03-32** adds "Each try may cost about US$0.31." to the queued card while a part waits for an ordinary retry, because the word is `unknown`. (On `no` the card would have kept the UI-SPEC copy.) `dropped_after_body_billed` changes no copy. No text may say that something was free.
- **03-20, 03-22:** counting requests by tag in Deepgram's log works. **Amounts cannot be read.** One read takes about 3 to 7 minutes (2 min 52 s and 3 min 58 s measured, an earlier one longer), because the reader looks up the own page of every entry without an amount, which today is all of them (461). Run it in the background.
- **What `unknown` rests on:** `absent` means no amount, not a request that is missing from the log. The reader looks where Deepgram's reference puts the amount, `response.details.usd`, in the list and on the entry's own page, and found none for any entry. The three lists above come from the own page of `dropped_1`, answered 200, and no name in them contains `usd`, `cost`, `amount`, `price`, `charge`, `bill` or `credit`.
- **Limits of the three lists:** they are the names of one request, on these three levels. The names inside `config`, `metadata`, `token_details` and the other objects were not listed. `other` stands for `request_id`, and would also hide a name that is not written in small letters and `_`.

## Tasks 2 and 3, 2026-12-31

**S-4.** Each run: status 200, `lost=no`, 3,600,522 ms sent, 3,600,540 ms reported, 8 speakers; 10,492, 10,493 and 10,492 words. No connection was lost while Deepgram was silent, so there is no new evidence for research Pitfall 7. The first run overlapped with `s2`.

**S-2, what was sent.** Started once, six cases, all carried out as planned:

| Case, two of each | Bytes sent | Seen by the probe |
|---|---|---|
| cut | 1,223,201 of 2,446,403 | closed by us |
| dropped | 2,446,403 of 2,446,403 | closed by us |
| stalled | 2,380,867 of 2,446,403 | Deepgram answered 408 |

**S-2, why the log could not be read at first.** Mode `usage` said only `usage_log: failed`, `usage_status: 400`. After the first repair it said where, and after the second one what:

```text
PROOF usage_log: failed
PROOF usage_status: 400
PROOF usage_call: list
PROOF usage_page: 0
PROOF usage_error: INVALID_QUERY_PARAMETER
PROOF usage_param: limit
PROOF usage_reason: range
```

The reader asked for `limit=1000`. Now it sends no `limit` and takes the page size from the answer (10 if the answer has none). Deepgram accepts that. A log that has no end within 50 pages is a failed read, never a list that is cut short.

### An older expectation that changed

| | |
|---|---|
| File and case | `BillingProbeTest.kt`, `usdByTag` |
| Old string | `requests?start=2026-12-28&limit=1000&page=0` |
| New string | `requests?start=2026-12-28&page=0`; a new assertion beside it fails on any `limit` in a query |
| Reason, measured | `usage_param: limit`, `usage_reason: range` on `list` page 0, although Deepgram's reference gives 1 to 1000. The old string came from that reference, not from a recorded answer |
| Decided by | the orchestrator, council log 2026-12-31T09:05Z |

No other older assertion changed.

**Additions to an older expectation:** the exact list of lines in `usdByTag` got four lines. Nothing was removed from it or changed in it.

- `PROOF log_amounts: 6` (`a745849`)
- `PROOF log_entry_fields: api_key_id,callback,created,other,path,project_uuid,response` (`a032c5d`)
- `PROOF log_response_fields: code,completed,deployment,details,token_details` (`a032c5d`)
- `PROOF log_detail_fields: channels,config,duration,features,method,models,tags,tier,total_audio,usd` (`a745849`)

**An ordered new expectation for two cases written the same day:** `readSaysWhetherTheLogHasAmounts` and `detailFieldsAreNamesOnly` took the names from an entry with status 422. The orchestrator ordered a request answered 200 as the source, so the status in their shared helper `shapeOf` is now 200. Their expected lines are the same as before.

### The repairs of the reader

Test first each time, and each case was red on its own assertion against the reader of that moment. Where the table names no commit: test `8a25075`, source `dfc80d6`.

| New case in `BillingProbeTest` | What the old reader gave |
|---|---|
| `refusedReadNamesItsPlace` | `expected:<[PROOF usage_call: projects, PROOF usage_error: other]> but was:<[]>` |
| `errorCodeHasAFixedShape` | `expected:<PROOF usage_error: INVALID_QUERY_PARAMETER> but was:<null>` |
| `shortPageIsTheLast` | `expected:<1> but was:<2>` pages asked for |
| `fullPageAsksForOneMore` | `expected:<2> but was:<3>` pages asked for |
| `refusedEntryIsNoResult` | `expected:<1> but was:<0>`: a 400 on an entry's own page ended with exit 0 and `unknown` |
| `refusedReadNamesTheParameter` (`e1ab46b`, fixed in `3a8cf7c`) | expected `param: end`, but was `page: 0` |
| `refusedReadNamesTheReason` (the same) | expected `reason: required`, but was `error: other` |
| `usdByTag` (`0b56353`, fixed in `cc85cf7`) | the asked address held `&limit=1000&page=0` |
| `pageSizeComesFromTheAnswer` (the same) | `expected:<(3, [PROOF log_entries: 5])> but was:<(1, [PROOF log_entries: 2])>` |
| `logWithoutAnEndIsNoResult` (the same) | expected exit 1 and `error: IOException`, but was exit 0 with `log_entries: 1` and both words `unknown` |
| `readSaysWhetherTheLogHasAmounts` (`a745849`, fixed in `11edc92`) | `expected:<[log_amounts: 1, log_detail_fields: method,tags,usd_total]> but was:<[]>` |
| `detailFieldsAreNamesOnly` (the same) | `expected:<log_detail_fields: config,method,models,other> but was:<null>` |
| `usdByTag` with its two added lines (the same) | the two lines were missing |
| `fieldNamesComeFromARequestThatWorked` (`a032c5d`, fixed in `096f88a`) | `expected:<[entry_fields: cost_total,other,response, response_fields: code,details,price, detail_fields: method]> but was:<[detail_fields: none]>` |
| `namesOnEveryLevelAreNamesOnly` (the same) | only the line `log_detail_fields` was there |
| `usdByTag` with two more added lines (the same) | the two lines were missing |

- The three `log_*_fields` lines hold names only. Their source is the first of the run's cases with status 200, or else the first entry of the log with status 200.
- **`request_id` is printed as `other` in them.** `keyNeverPrinted`, an older case, allows that word in no output, and that assertion stays. A real entry therefore shows `other` where its `request_id` is.
- The names come from the entry's own page when the list has no amount, otherwise from the list, because the own page is opened only then.
- `usage_param` and `usage_reason` are words from two fixed lists, chosen by a search in the error's body and never copied from it. **Both lines are left out when both words would be `other`:** three older cases pin the lines of such a refusal exactly.
- The test server `Log` got two parameters, for later pages and for the body of an error.
- **The place is printed for 4xx only, not for 5xx.** `keyNeverPrinted` pins the exact two lines of a 500 (`usage_log`, `usage_status`), and that assertion stays.
- **A refusal on one entry's own page now ends the mode.** The old reader swallowed it, so a 400 there became `absent` and then `unknown`. A 403 there makes the whole log unreadable.
- A code with 16 hex digits in a row is printed as `other`: a key or an id without hyphens would otherwise fit the allowed shape.
- `ProofRunner.kt` did not change: the lines are printed in `UsageLookup.kt`.

| Check, continuation | Exit |
|---|---|
| `tools/proof/run.sh key key-check` | 0, `WORKS` |
| Task 3 `<automated>`, verbatim, again after the repair | 0 |
| Task 1 `<automated>`, verbatim, on the repaired reader | 0 |
| `:desktopApp:jvmTest --tests '*BillingProbeTest' --tests '*SpendLedgerTest'`, hidden (25 and 13 cases, none skipped) | 0 |
| `tools/proof/run.sh s2 usage`, before `cc85cf7` | 1, each time |
| `tools/proof/run.sh s2 usage`, on `cc85cf7` three times, on `11edc92` once and on `096f88a` once | 0; 457, 457, 458, 459 and 461 log entries |
| Task 2 `<automated>`, verbatim | 0 |
| no-delete, schema-freeze, licence-header scans; `tools/privacy-files.sh` | 0 |

| Commit | What |
|---|---|
| `a39c875` | evidence of S-4 |
| `0a175f9` | S-2: the failed read |
| `8a25075` | test: a refused read names its place, a short page is the last |
| `dfc80d6` | fix: the reader |
| `762c7e4` | S-2: the refused page |
| `e1ab46b` | test: which parameter is wrong, and why |
| `3a8cf7c` | fix: the two words |
| `1632bf2` | S-2: the limit is refused |
| `0b56353` | test: the log is asked for without a limit |
| `cc85cf7` | fix: no limit, the page size from the answer |
| `b747da0` | S-2: the log was read |
| `2fd9a11` | this file |
| `a745849` | test: whether the log has amounts at all |
| `11edc92` | fix: the two lines for it |
| `6070256` | S-2: the second capture |
| `c23d83b` | this file: the two new lines |
| `5f24651` | S-2 closed as `unknown`, from the names of a refused request |
| `a032c5d` | test: the names come from a request answered 200 |
| `096f88a` | fix: three lists of names |

The last capture says `096f88a-dirty`: only this file had an uncommitted change then.

The second continuation sent nothing to Deepgram but free reads: US$0. CI on its head is the orchestrator's and had not run when this was written.

### One unexplained red run

`dropAfterBodySendsAllOnce` in `BillingProbeTest` was red once on 2026-12-31. It guards the path that sends a body once. **The cause was found on 2027-01-01** (`.planning/debug/billing-probe-no-request.md`, fix 8d549a5): the test's own server took a port on every address, and macOS also gives out a port on which another program listens on 127.0.0.1 alone. That program got the 300,001 bytes. The case as it was: 36 red of 133,000 runs; with the server on 127.0.0.1: 0 of 82,000. That the run of 2026-12-31 had this cause is the likely reading, not proven: its port was not kept. What follows is what was known then.

| Fact | |
|---|---|
| Message | `java.lang.AssertionError: no request` |
| Where from | line 96, `assertNotNull(requests.poll(20, TimeUnit.SECONDS), "no request")`, reached from line 135, `val seen = server.next()`. Read in the source: the message stands only there, and the stack trace was not kept. The assertion before it, that the probe sent 300,001 bytes, had passed |
| Command | `JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw :desktopApp:jvmTest --tests '*BillingProbeTest' --tests '*SpendLedgerTest' --rerun` |
| When | the class started at 08:44:59Z |
| Source | `UsageLookup.kt` and `BillingProbe.kt` as in `cc85cf7`; the test file as in `a745849`, which was committed right after. The case, its server and the probe were the same as in the green runs before |
| In the same run | three cases red on purpose (the new lines) |
| Beside it | my own read of the log (08:41:50Z to 08:45:48Z). Whether the other executor was building at that moment was not looked at |
| Load of the Mac | not looked at during that run |
| The run's report | gone: the next run with `--rerun` overwrote the XML, the HTML and the log |

| Repeats, all green | Command | Beside it |
|---|---|---|
| 12 of 12, about 08:46Z to 08:47Z | the same without `SpendLedgerTest` | a read of the log; load 6.58 at the end |
| 12 of 12, 08:49Z to 08:51Z | exactly the command above | a read of the log during the first one; load 7.74 falling to 3.92 |

The test and its server were not changed.

**Everything below was written when Task 1 ended,** except "What could not be verified" and the self-check.

## Commits

| Commit | What |
|---|---|
| `a4428e6` | test: twelve cases, all against servers on 127.0.0.1 |
| `e110751` | feat: `BillingProbe`, `UsageLookup`, the modes `billing`, `usage` and `speed` |

## Gates

| Check | Exit |
|---|---|
| `<automated>` block of Task 1, verbatim, on the committed source (`BillingProbeTest`, 12 cases) | 0 |
| `:desktopApp:jvmTest --tests '*SpendLedgerTest'` (13 cases), hidden | 0 |
| `python3 -I tools/proof/test_detach.py`, `bash -n tools/proof/run.sh` | 0 |
| no-delete, schema-freeze, licence-header, app-name scans; `tools/privacy-files.sh` | 0 |
| `git diff --exit-code -- shared` | 0 |
| `<automated>` block of Task 2 | MEASUREMENT UNAVAILABLE: the operator's key |
| `<automated>` block of Task 3 | MEASUREMENT UNAVAILABLE: the operator's key |
| `check tdd-red-evidence` | MEASUREMENT UNAVAILABLE: it reads TAP output, Gradle writes JUnit XML |

- CI only: the rest of the desktop suite, with the window, focus, Keychain and audio tests.
- The plan's `<verification>` also names CI on the pull request head and a ledger total under US$2. Both were open when Task 1 ended; the total is now US$1.295368.

## Command lines for Task 2 and Task 3

Material, once. Both files are made from Phase 1's public one-hour conversation. I ran these conversions in a scratch folder: 600.0 s and 3600.5 s of audio, 2.6 MB and 15.4 MB, about 11 s for the hour.

```bash
M="$HOME/Markora-private/phase3/material"; mkdir -p "$M"
ffmpeg -v error -t 600 -i "$HOME/MarkoraGolden/audio/LONG.wav" "$M/s2-ten.wav"
python3 -I tools/proof/plaud_shape.py "$M/s2-ten.wav" "$M/s2-ten.ogg"
python3 -I tools/proof/plaud_shape.py "$HOME/MarkoraGolden/audio/LONG.wav" "$M/s4-hour.ogg"
```

Task 2, step 1. Each is one detached command, and the two run side by side:

```bash
python3 -I tools/proof/detach.py s2 billing "$M/s2-ten.ogg"
python3 -I tools/proof/detach.py s4 speed "$M/s4-hour.ogg"
```

Task 2, step 2, when the log of `s2` ends with `PROOF finished: yes`. Write the `VERDICT:` line as line 1 of the file first:

```bash
R=.planning/phases/03-transcription/evidence/raw
tools/evidence.sh "$R/s2-billing.md" "S-2 usage by case" -- tools/proof/run.sh s2 usage
```

Task 3, when the log of `s4` ends with `PROOF finished: yes`. The single quotes matter: the evidence file records the command, and it must hold `$HOME`, not the path of the home directory:

```bash
tools/evidence.sh "$R/s4-speed.md" "S-4 one hour three times" -- bash -c 'grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/s4/run.log"'
```

- If two cases of one kind disagree: `python3 -I tools/proof/detach.py s2 billing "$M/s2-ten.ogg" cut` (or `dropped`, `stalled`) sends two more of that kind only, US$0.104. The numbers go on with 3 and 4. Then run `usage` again.
- If a run stops half-way, start it again with the same command only for `s4`: a finished hour is read from its folder and is not sent or paid again. `s2 billing` without a kind always sends six new cases, US$0.312.
- `s4` itself has only a log. The three runs are in the folders `s4a`, `s4b` and `s4c`.

## How the modes decide

| Mode | Exit 0 | Exit 1 |
|---|---|---|
| `billing` | All cases were carried out as planned | No key, the ledger's stop, or a connection that failed. That case gets no number, but its ledger line stays |
| `usage` | The log was read, or it is unreadable (403) and both words are `unknown` | No cases, no key, or any other failure. No words are printed |
| `speed` | Three runs were measured. A 504 or a lost answer is a measurement | A run measured nothing: no key, no credit, the ledger's stop. The rest is not sent and there is no `core_ms` |

- `billing` takes only a file of 9.5 to 10.5 minutes, so a wrong file cannot cost more than planned.
- `status` of a speed run is 504 when any of its requests timed out, also when the app's one automatic re-send then succeeded. `lost=yes` works the same way.
- The probe checks the server's certificate and its name before the key leaves. A raw TLS socket does not check the name by itself.

## Red run and planted faults

- All 12 cases were red first, each on its own assertion, against stubs with the right signatures. The `test` commit therefore compiles only together with the `feat` commit.
- Seven faults were planted in two runs and taken out again:

| Planted fault | Seen by |
|---|---|
| A stalled upload sends its last block | `stallHoldsTheLastBlock` |
| The server's name is not checked | `tlsSendsAllAndChecksTheName` |
| A missing entry counts as free | `wordFollowsFromTheEntries`, `usdByTag` |
| A missing amount is printed as 0 | `usdByTag` |
| An error's message is printed | `keyNeverPrinted` |
| The ledger line is written after sending | `spendIsReservedFirst` |
| A lost answer does not shorten the cores | `coreLengthFollowsTheKillRule` |

## Deviations from Plan

1. **[Rule 3] Mode `speed`.** The plan names only `billing` and `usage`, but also wants `s4a`, `s4b` and `s4c` as one detached command, which `transcribe` cannot do. `transcribe` was split for it; what it prints is unchanged (`SpendLedgerTest`).
2. **[Rule 3] `tools/proof/run.sh`** is not in the plan's file list. Only its usage line changed.
3. **[Rule 3] A small JSON reader (about 80 lines) in `UsageLookup.kt`.** The JSON library is not on this module's compile classpath, and adding it changes the build file's dependencies. It is marked `ponytail:` with the way out.
4. Six cases more than the plan names: TLS, the word rule, the core length, the speed runs, the arguments, and the shape of the upload.

## What could not be verified

- **What a broken request costs.** The log's entries carry no amount field for this key. See "What `unknown` rests on" above.
- **Whether an amount stands deeper in an entry,** inside one of the objects whose names were not listed. If it did, the reader would still print `absent`, never 0.
- **That the one red run of `dropAfterBodySendsAllOnce` had the cause found later.** See "One unexplained red run".
- **Why the log grew between reads** (457, 458, 459, 461). This plan sent no audio at that time.
- **CI on the head of this plan.** Push and CI are the orchestrator's.
- **The clip.** `LONG.wav` has the right length, but its checksum is not the one that Phase 1 recorded for the downloaded source. I did not find out why; a decoded copy would explain it.

## Self-Check: PASSED

All commits named above are in `git log`, both evidence files exist, and the three `<automated>` blocks exit 0.
