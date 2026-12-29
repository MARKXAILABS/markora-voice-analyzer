---
phase: 03-transcription
plan: 27
subsystem: api
status: complete
tags: [deepgram, okhttp, ktor, http-guard, one-shot-upload, privacy]
requires:
  - phase: 03-transcription
    provides: "03-01: provider_request rows and their states, which the SENT mark of this client will write"
  - phase: 02-vault-and-import
    provides: "HttpClients with one guarded client for each audience, ProviderKeys, AppLog"
provides:
  - "Audience.DEEPGRAM_LISTEN: POST api.deepgram.com/v1/listen with mip_opt_out=true and no byte-array body, else listen-shape; 60 s connect and 900 s socket timeout for this client only"
  - "UploadBody(length, contentType, open) and HeldUpload: a streamed body whose last 65,536 bytes wait for markSent"
  - "DeepgramClient.listen(query, tag, body, markSent): Answer, Http, TooLarge, Broken, NoKey, KeyUnreadable"
  - "LocalDeepgram: a scripted server on 127.0.0.1 behind the real OkHttp engine"
affects: [03-05, 03-06, 03-28, 03-39]
actuals:
  tokens: 9900
  tasks: 2
  commits: 4
plan_head_before: 686ce6f93ddfb4e991b00e079b555053cc7e5d15
tech-stack:
  added: []
  patterns:
    - "Retry behaviour is judged on the real engine, on a fresh connection and on one that was used before"
    - "A test asks for a refusal by its reason, so one wall cannot hide that another is missing"
    - "After reading a Ktor channel up to a limit, check closedCause: a cut body does not throw by itself"
key-files:
  created:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/DeepgramClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/transcribe/HeldUpload.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/LocalDeepgram.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/DeepgramUploadEngineTest.kt
  modified:
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/net/HttpGuardTest.kt
key-decisions:
  - "A key that cannot be an HTTP header gives NoKey: nothing was sent, and only a new key helps"
  - "Every 2xx is an Answer with its status; TranscribeJob decides what a 2xx other than 200 means"
  - "The opt-out must appear exactly once: mip_opt_out=true together with mip_opt_out=false is refused"
  - "The last block is read from the file before markSent, so a file that is too short breaks while the row is UPLOADING"
patterns-established:
  - "UploadBody opens a stream, so a 2 GB vault file never has to be in memory"
requirements-completed: [STT-01]
coverage:
  - id: D1
    description: "Audio can leave only by POST to api.deepgram.com/v1/listen with the opt-out and a streamed body"
    requirement: "STT-01"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/net/HttpGuardTest.kt#listenAllowsTheExactRequest, listenRefusesOtherHosts, listenRefusesOtherMethods, listenRefusesOtherPaths, listenNeedsTheOptOut, listenRefusesByteArrayBody"
        status: pass
    human_judgment: false
  - id: D2
    description: "Every audience has a pinned valid request, and the key test's audience behaves as before"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/net/HttpGuardTest.kt#everyAudienceHasAValidRequest, keyTestUnchanged"
        status: pass
    human_judgment: false
  - id: D3
    description: "T-03: a 15 s wait succeeds; a drop after the body, a 408 and a 503 are one request each on the real OkHttp engine"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/DeepgramUploadEngineTest.kt#waitsFifteenSeconds, dropAfterBodyIsOneRequest, status408IsOneRequest, status503IsOneRequest"
        status: pass
    human_judgment: false
  - id: D4
    description: "T-04: while the row is not SENT the server never holds the last 65,536 bytes"
    requirement: "STT-01"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/DeepgramUploadEngineTest.kt#sentBeforeLastBlock, markSentFailureLeavesBodyIncomplete, shortBodyWaitsForSent, shortFileBreaksBeforeSent"
        status: pass
    human_judgment: false
  - id: D5
    description: "Typed results for key, size and cut answers; the key is in no log line and no exception that leaves the client"
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/transcribe/DeepgramUploadEngineTest.kt#keyResultsAreTyped, tooLargeIsItsOwnResult, cutAnswerIsBroken, badKeyCharactersNeverLogged"
        status: pass
    human_judgment: false
  - id: D6
    description: "CI green on a head that contains this plan"
    verification:
      - kind: other
        ref: "gh run watch on the pushed head (orchestrator)"
        status: unknown
    human_judgment: true
    rationale: "Push and the CI wait belong to the orchestrator and had not happened when this was written"
duration: 26min
completed: 2026-12-29
---

# Phase 3 Plan 27: One Upload Summary

**One guarded door for audio, and a Deepgram client that sends each upload exactly once on the real OkHttp engine, with the last 64 KB held back until the SENT mark is stored.**

Both tasks are done and merged into the phase branch (merge `0202667`). **Open, and the orchestrator's:** push and "CI green on the pull request head".

| Commit | What |
|---|---|
| `e98db5c` | test: the `listen…` cases and coverage cases in `HttpGuardTest` |
| `acfc306` | feat: audience `DEEPGRAM_LISTEN`, its guard and its timeouts |
| `ea2c3bc` | test: `LocalDeepgram` and `DeepgramUploadEngineTest` |
| `38747a0` | feat: `HeldUpload`, `DeepgramClient` |

Started 2026-12-29T17:55Z, last source commit 18:20Z. 6 files.

## Gates

Run in the plan's own worktree, before the merge. The gates on the merged tree are the orchestrator's.

| Check | Exit | Result |
|---|---|---|
| Task 1 `<automated>`, verbatim from the plan | 0 | `HttpGuardTest` 15 of 15; run again after Task 2: 0 |
| Task 2 `<automated>`, verbatim from the plan | 0 | `DeepgramUploadEngineTest` 12 of 12; `no-delete: ok (11 allowed hits, 0 pending)`; last run on the committed source |
| `<verification>`, "also green" | 0 | `KeyTestClientTest` 8, `PrivacyLogTest` 5, `AppGraphE2ETest` 29 |
| Extra suites | 0 | `ToStringPrivacyTest` 2, `DownloadJobTest` 25 |
| `:shared:compileAndroidMain` (extra) | 0 | the Android target compiles |
| `licence-header-scan`, `app-name-scan`, `schema-freeze-check` | 0 | clean |
| CI on the pull request | — | **OPEN (orchestrator)** |

Nothing was skipped or failed in these runs. All ran hidden with `--tests` filters. `DeepgramUploadEngineTest` was run three more times with no result reused: 3 of 3 green. The plan names no suite that only CI may run.

## The scratch proof

Final client, with two temporary changes: a byte-array body instead of `HeldUpload`, and the guard's body rule off.

| The server | Byte-array body | Streamed body (what ships) |
|---|---|---|
| answers 408 | **2 requests** | 1 |
| answers 503 with `Retry-After: 0` | **2 requests** | 1 |
| drops after the body, fresh connection | 1 | 1 |
| drops after the body, connection used before | **3 requests** | 1 |

The last row is new. 03-RESEARCH.md Pattern 2 lists "1 request" for a dropped byte-array body, which is true only for a fresh connection. A recording of several parts can reuse its connection, so the case is real. The guard refuses byte-array bodies, so the shipped client is not affected.

The temporary code was never committed. After restoring, `cmp` against the saved sources reported no difference, and `git diff HEAD` was empty for tracked files before the last commit.

## Red first

| Run | Result |
|---|---|
| Task 1, audience present but every host and shape let through, no timeouts | 7 of 15 red, each on its assertion |
| Same, with the new row taken out of the valid list | `everyAudienceHasAValidRequest` red |
| Task 2, a naive client (byte-array body, no timeouts, mark after the answer, no limits) | 11 of 12 red; `cutAnswerIsBroken` was green there |
| Task 2, first real version | `cutAnswerIsBroken` red, see "Deviations" 1 |

- `keyTestUnchanged` was green from the start. It pins behaviour that must not move, so there was no red to see.
- In the naive run two cases were red by an exception that left the client, not by an assertion: `markSentFailureLeavesBodyIncomplete` and `badKeyCharactersNeverLogged`.
- A `test(…)` commit does not compile by itself, because the source follows in the next commit.
- `gsd_run check tdd-red-evidence` was not used: it reads TAP output only, not Gradle's.

Each rule was then taken out on its own, and the case that guards it failed:

| Taken out | Failed |
|---|---|
| host rule | `listenRefusesOtherHosts`, `foreignHostsAndPlainHttpAreRefused` |
| method, path, opt-out or body rule (one at a time) | its own `listen…` case only |
| timeouts given to every audience | `listenAllowsTheExactRequest` |
| timeouts | `waitsFifteenSeconds`, after 10.0 s |
| holding the last block | `sentBeforeLastBlock`, `markSentFailureLeavesBodyIncomplete` |
| class name only | `badKeyCharactersNeverLogged` |
| answer limit; the `last4` check | `tooLargeIsItsOwnResult`; `keyResultsAreTyped` |

## Acceptance

| Criterion | Status |
|---|---|
| The timeouts are installed for `DEEPGRAM_LISTEN` only | Met; asserted for every audience |
| No existing case of `HttpGuardTest` lost an assertion | Met. The loops use each audience's own valid request and now also check the reason of the refusal |
| Each failure case records exactly one request on the real OkHttp engine | Met |
| The SUMMARY records the scratch counts | Met, above |

## Deviations from Plan

**1. [Rule 1 - Bug] A cut answer looked like a whole one**
- **Found during:** Task 2, by the extra case `cutAnswerIsBroken`.
- **Issue:** Ktor's limited read (`readRemaining(max)`, the pattern already used in `PlaudMcpClient`) returns what it has when the connection breaks. The client answered `Answer(status=200, size=0)`. The ledger would have stored that as paid and complete, and never asked again.
- **Fix:** after the read, `closedCause` is checked and thrown, so the result is `Broken`.
- **Commit:** `38747a0`

**2. More tests than planned:** `cutAnswerIsBroken`, `shortBodyWaitsForSent`, `shortFileBreaksBeforeSent`, and a used connection inside `dropAfterBodyIsOneRequest`.

**3. The guard is slightly stricter than the contract's words:** a query with `mip_opt_out` twice is refused, also when one of the two is `true`.

**4. `UploadBody`** is a small new class. The contract names the parameter `body` but no type for it.

**5. How the files were written:** the source and test files were written through the shell, before this executor met the write guard. That guard then refused the Write tool for this SUMMARY, because it took the worktree for another session's. Nothing more was written there. The orchestrator reports that it checked the branch and merged it (`0202667`); this SUMMARY was written afterwards with the Write tool in the main checkout.

**Total deviations:** 5; none in schema, dependencies or money rules.

## What the next plans must know

- **`NoKey` has two meanings:** no key, or a stored key that cannot be an HTTP header. #c-06-http does not say which result the second gives. Both need the user to save a key, which is what `Blocked(AUTH)` asks for.
- **`markSent` runs in the engine's coroutine**, not the caller's. The three exception types tested all give `Broken`, so the job reads from its own ledger row whether SENT was stored.
- `Http` can come back without `markSent` having run, if a server refuses before it read the whole body. This was not tested here.
- `LocalDeepgram.answer(vararg Reply)` scripts the answers, and the last one stays. OkHttp repeats a 503 only when `Retry-After` is 0, so a test without that header proves nothing.
- The KDoc of `ProviderKeys.read` still says "For the key test only". That file is not in this plan, so it was left alone.

## Not verified

- **CI has not judged this code.**
- **HTTP/2:** the JDK server speaks HTTP/1.1 only. 03-05 records which version Deepgram uses.
- **Real Deepgram and a real phone:** no request left this Mac. The code was compiled for Android, not run there. No money was spent, and no real key was looked for or used.
- **Seen, not changed:** `PlaudMcpClient` reads its replies with the same limited read and does not check for a cut one. Such a reply would then fail as JSON. Nothing there is paid for.
- **Seen, not changed:** `PROVIDER_TEST` checks only the host, as the orchestrator already knows.
- STT-01 is copied into `requirements-completed` as the template asks. It is **not** finished; later plans also declare it.

## Known Stubs

None. Nothing in the app calls `DeepgramClient` yet; 03-28 does.

## Self-Check: PASSED

The four created files exist, the four commits are in `git log` of the phase branch, and this plan's files are the same there as in its last commit. Both gates were run on these sources in the worktree.
