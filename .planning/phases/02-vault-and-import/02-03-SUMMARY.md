---
phase: 02-vault-and-import
plan: 03
subsystem: auth
tags: [oauth, dcr, pkce, refresh-token-rotation, plaud, secretstore, ktor]

requires:
  - phase: 02-vault-and-import (02-01)
    provides: "PlaudAuth/PlaudAuthState, PlaudConstants, PlaudError, SecretStore/SecretKey, HttpClients audiences, AppLog, PlaudMcpClient (401 retry), FakeNet/FakePlaud/TestDoubles"
provides:
  - "auth/AuthBrowser + auth/AuthSession (CM): the browser seam 02-11 (loopback) and 02-12 (Custom Tabs) implement"
  - "plaud/PlaudOAuth: connect(), handleCallback(params); PlaudConnectResult {Connected, Rejected(RejectReason)}; RejectReason {UNSOLICITED, STATE_MISMATCH, EXPIRED, AUTH_DENIED, NO_CODE, EXCHANGE_REFUSED}; serializable PlaudGrant / PendingAuth (masked toString)"
  - "plaud/PlaudTokenManager: production PlaudAuth (bearer, refreshAfter401, state) + disconnect(); internal install(grant)"
  - "internal postToken(http, form): TokenReply {Issued, Refused, RateLimited, Failed}"
  - "fakes/FakeAuthBrowser; FakePlaud.auth (FakePlaudAuth): /register, approve(url), /token (code + refresh rotation, reuse window, replay and overlap detection), /revoke 401"
affects: [02-07 sentinels, 02-08 AppGraph wiring, 02-10 NeedsReconnect banner and WAITING_REMOTE parking, 02-11 Mac loopback browser + Keychain, 02-12 Android Custom Tabs + callback activity + Keystore, 02-20 Settings connect/disconnect]

actuals:
  tokens: 17526
  tasks: 3
  commits: 3
plan_head_before: 7fbf2200c1a61b1092f44b1959eacc94d2d6237e

tech-stack:
  added: []
  patterns:
    - "Token-endpoint replies are classified into a plain (non-data) sealed TokenReply so a token can never print; SerializationException (which quotes its input) is caught and dropped"
    - "Persist-before-use: SecretStore.put of the rotated grant happens before the in-memory copy changes and before the token is returned"
    - "Fakes mint sentinel-bearing tokens/codes; one shared event timeline (fake + recording SecretStore) proves ordering"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/auth/AuthBrowser.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudOAuth.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudTokenManager.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeAuthBrowser.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/auth/OAuthPkceFlowTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudTokenManagerTest.kt
  modified:
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt

key-decisions:
  - "Pending sign-in is removed on first read, before any validation, so every outcome consumes it (single use)"
  - "Callback order: pending present → state (MessageDigest.isEqual) → age ≤ PENDING_TTL_MS (600_000 ms accepted, 600_001 refused) → error → code"
  - "A stored client is reused only when the session redirect equals the registered redirect; otherwise one fresh DCR (busy Mac port)"
  - "Grant is mirrored in memory for bearer(); refreshAfter401 re-reads PLAUD_GRANT under the mutex and returns a token another caller already rotated"
  - "Proactive refresh when under 60 s remain; no expires_in → no proactive refresh (Long.MAX_VALUE), the MCP 401 retry refreshes instead"
  - "Lost refresh reply (IOException, no status) → exactly one immediate retry with the same refresh token; a second loss → PlaudError.Network with the stored grant untouched"
  - "invalid_grant and invalid_client on refresh → NeedsReconnect + `plaud.auth outcome=NEEDS_RECONNECT`; the grant is kept so a reconnect reuses the client; other 4xx → ApiChanged(token-refused); 5xx → Network; 429 → RateLimited(Retry-After), grant unchanged"
  - "A 4xx OAuth error on the code exchange returns Rejected(EXCHANGE_REFUSED) (user-retryable) instead of throwing ApiChanged; a missing refresh_token in the exchange reply is ApiChanged(missing:refresh_token)"
  - "SecretStore Unavailable (locked Keychain) → PlaudError.Network everywhere (bearer, refresh, handleCallback), state unchanged; Corrupt or unparsable grant → NeedsReconnect"

patterns-established:
  - "Auth log lines carry only enum words and HTTP status: `plaud.auth connect=<REASON>`, `register=<status>`, `refresh=ROTATED|RETRY_SAME_TOKEN|NETWORK|RATE_LIMITED|REFUSED|HTTP`, `outcome=NEEDS_RECONNECT|DISCONNECTED`, `revoke=<status>|FAILED`"
  - "Auth tests mutation-check their source: each listed mutation must turn a named case red"

requirements-completed: [SYNC-01]

coverage:
  - id: D1
    description: "Connect: per-install DCR public client (APP_NAME, exact redirect), PKCE S256 with a 64-char verifier and 32-byte state, pending saved before the browser opens, code exchange with resource, ONE PLAUD_GRANT entry, and the next MCP call carries the issued bearer"
    requirement: SYNC-01
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/auth/OAuthPkceFlowTest.kt#connectHappyPath, pkceVector, endToEnd"
        status: pass
      - kind: other
        ref: "02-03 Task 1 <verify> (incl. git grep: no '/oauth/plaud' in main sources)"
        status: pass
    human_judgment: false
  - id: D2
    description: "Callback hardening: forged, unsolicited, expired, replayed and error-before-state callbacks never reach /token; busy loopback port registers a fresh client"
    requirement: SYNC-01
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/auth/OAuthPkceFlowTest.kt#wrongState, unsolicitedCallback, expiredPending, pendingSingleUse, errorBeforeStateIgnored, busyLoopbackPortRegistersFreshClient"
        status: pass
    human_judgment: false
  - id: D3
    description: "Token lifecycle: single-flight refresh (10 callers, 1 /token), persist-before-use, same-token retry after a lost reply, invalid_grant → NeedsReconnect, 429 keeps the grant, disconnect revokes best-effort and touches no recording"
    requirement: SYNC-01
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudTokenManagerTest.kt#singleFlight, persistBeforeUse, replayGoesRed, ambiguousRetrySameToken, invalidGrant, rateLimited, disconnect"
        status: pass
    human_judgment: false
  - id: D4
    description: "No access token, refresh token, code, verifier, challenge or state in AppLog output, exception strings, state or SecretRead toString"
    requirement: SYNC-01
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudTokenManagerTest.kt#noTokenInLogs"
        status: pass
    human_judgment: false
  - id: D5
    description: "Real-account sign-in on the Fold (Custom Tabs) and the Mac (loopback) against mcp.plaud.ai, and the hosted server's actual reuse-window / replay behaviour"
    requirement: SYNC-01
    verification: []
    human_judgment: true
    rationale: "Needs the platform browsers (02-11, 02-12) and the operator's own Plaud account; tests never call the real server (project rule). The fake models D-sync S8 from the reference server source; the hosted 0.3.14 behaviour is unmeasured (D-02)."

duration: 11min
completed: 2026-12-05
status: complete
---

# Phase 2 Plan 03: Plaud Sign-in and Token Lifecycle Summary

**Plaud DCR + PKCE S256 connect through a platform browser seam, a hardened single-use callback, and a mutex-guarded rotating refresh that persists before use, retries a lost reply with the same token, and turns `invalid_grant` into a visible NeedsReconnect, all proven on a fake server that revokes the grant on replay or overlapping refreshes.**

## Performance

- **Duration:** about 11 min
- **Started:** 2026-12-05T15:19:09Z
- **Completed:** 2026-12-05T15:30Z
- **Tasks:** 3 of 3
- **Files modified:** 8 (6 created, 2 modified)

## Accomplishments

- `PlaudOAuth.connect()` registers one public client per install (`token_endpoint_auth_method=none`, `client_name = AppConfig.APP_NAME`, the session's exact redirect), and reuses it only while the redirect matches. It saves the pending `{state, verifier, clientId, redirectUri, createdAtMs}` before the browser opens and exchanges the code with `code_verifier` and `resource`. The grant goes into ONE `PLAUD_GRANT` entry. The first MCP call after connect carries the newly issued bearer (FakePlaud accepts only tokens it issued).
- `handleCallback()` consumes the pending entry on every outcome. It compares `state` in constant time before it reads `error` or `code`, and refuses an entry older than 10 minutes. Every rejection makes zero `/token` requests. Android's process-death path (02-12) can call it directly.
- `PlaudTokenManager` is the production `PlaudAuth`. Ten concurrent `refreshAfter401(stale)` calls produce exactly one `/token`, and all ten get the same new token. The rotated grant is written to SecretStore before its token is returned. The proof is the event order issued → persisted → used, observed through the MCP client's real 401 retry. Proactive refresh starts under 60 s.
- Failures stay visible: `invalid_grant` gives NeedsReconnect, an AppLog line, and `bearer()` throws. A 429 keeps the grant and carries Retry-After. A lost reply is retried once with the same refresh token. `disconnect()` makes one `/revoke` call (the fake answers 401), removes the grant, and leaves the recordings table untouched.
- FakePlaud can fail: overlapping refreshes from two managers on one store revoke the family, and so does a superseded refresh token presented outside the 5-second window. `replayGoesRed` proves both, so `singleFlight` passing actually means something.

## Task Commits

1. **Task 1: Connect → stored grant → MCP call with the new bearer** - `9fb4185` (feat)
2. **Task 2: Callback hardening — state first, single-use pending, 10-minute expiry** - `9327578` (test)
3. **Task 3: Token lifecycle — single-flight rotating refresh, persist-before-use, visible auth loss** - `f3cbfdf` (feat)

**Plan metadata:** the docs commit that adds this SUMMARY

## Files Created/Modified

- `shared/src/commonMain/kotlin/com/markxailabs/markora/auth/AuthBrowser.kt` - `AuthBrowser.begin(preferredRedirect)` / `AuthSession { redirectUri; open(url) }`
- `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudOAuth.kt` - DCR, authorize URL, callback validation, code exchange, `PlaudGrant`, `PendingAuth`, `PlaudConnectResult`, `RejectReason`
- `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudTokenManager.kt` - single-flight refresh, persist-before-use, disconnect, `postToken`/`TokenReply`
- `shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakePlaud.kt` - bearer now static-or-issued; `handle` is suspend; `FakePlaudAuth` authorization server
- `shared/src/jvmTest/kotlin/com/markxailabs/markora/fakes/FakeAuthBrowser.kt` - scripted browser with a settable redirect
- `shared/src/jvmTest/kotlin/com/markxailabs/markora/auth/OAuthPkceFlowTest.kt` - 9 cases
- `shared/src/jvmTest/kotlin/com/markxailabs/markora/plaud/PlaudTokenManagerTest.kt` - 8 cases
- `shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt` - comment reworded (see Deviations)

## Verification (re-run in this session)

| Command | Result |
|---|---|
| Task 1 `<verify>` (OAuthPkceFlowTest + TracerE2ETest, redirect grep) | `VERIFY-T1-OK` (after the deviation 1 fix; first run FAIL on the comment) |
| Task 2 `<verify>` (six hardening cases) | `VERIFY-T2-OK`, OAuthPkceFlowTest tests=9 failures=0 |
| Task 3 `<verify>` (eight lifecycle cases + OAuthPkceFlowTest) | `VERIFY-T3-OK`, PlaudTokenManagerTest tests=8 failures=0 |
| `scripts/gw check :androidApp:assembleDebug` (includes `:shared:jvmTest`, all of it) | EXIT=0; shared jvmTest 61/0 failed, desktopApp 30/0, androidApp unit 14/0 (total 105, 0 skipped); TracerE2ETest 3/3 |
| `scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0 revs=164` |
| pre-commit (gitleaks, detect-secrets, large files, no-audio) on all 3 commits | Passed |
| CI (`ci.yml` on PR #3) | pending CI (the orchestrator pushes) |

**Mutation proof that the tests catch defects** (each mutation applied to the source, the suite run, then the source restored byte-identical):

| Mutation | Cases that went red |
|---|---|
| `error` read before `state`; pending not removed; TTL doubled | errorBeforeStateIgnored, wrongState, pendingSingleUse, expiredPending, connectHappyPath |
| `refreshAfter401` without the mutex (alone) | singleFlight (FakePlaud revoked the overlapping family → NeedsReconnect) |
| no `put` of the rotated grant; refresh token logged | persistBeforeUse, ambiguousRetrySameToken, noTokenInLogs, singleFlight |
| no same-token retry; silent `invalid_grant`; 429 removes the grant | ambiguousRetrySameToken, invalidGrant, replayGoesRed, rateLimited, noTokenInLogs |

## Decisions Made

See `key-decisions` in the frontmatter. The two choices that carry the most weight:
- **Check-after-acquire against the store.** `refreshAfter401` re-reads PLAUD_GRANT inside the lock, so a waiter never presents a refresh token that has already been spent. `bearer()` uses the in-memory copy. That copy only changes after a successful `put`, so the two never disagree within one process (T-14).
- **The grant survives `invalid_grant`.** It is not deleted. NeedsReconnect blocks its use, and a reconnect reuses the stored DCR client, so it adds no new registration.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 3 - Blocking] The Task 1 gate flagged a comment in PlaudConstants.kt**
- **Found during:** Task 1 verify
- **Issue:** the `git grep -F '/oauth/plaud'` acceptance check over main sources hit the 02-01 KDoc line "never `/oauth/plaud`". The acceptance says no such string may appear in main sources, comments included.
- **Fix:** reworded the comment to "never the spine's rejected path (CONTEXT D-01)". The constant is unchanged.
- **Files modified:** `shared/src/commonMain/kotlin/com/markxailabs/markora/plaud/PlaudConstants.kt`
- **Verification:** the gate re-ran with `VERIFY-T1-OK`, and the grep count is 0
- **Committed in:** `9fb4185`

**2. [Rule 2 - Correctness] Added `RejectReason.EXCHANGE_REFUSED`**
- **Found during:** Task 1
- **Issue:** the plan's reasons do not cover a 4xx OAuth error at code exchange (an expired or already-used code). Throwing `ApiChanged` would show "Plaud API changed" for something the user fixes by retrying.
- **Fix:** such a reply returns `Rejected(EXCHANGE_REFUSED)`. 429 → `RateLimited`, 5xx/IO → `Network`, and a missing refresh_token → `ApiChanged`.
- **Committed in:** `9fb4185`

**3. [Rule 3 - Structure] Task 2's source rules landed in the Task 1 commit**
- `connect()` needs `handleCallback()` for the tracer, so the full callback ordering was written once in Task 1. Task 2's commit (`9327578`) is the six hardening cases plus the mutation proof above. It changes no source.

**4. [Rule 3 - Fake shape] FakePlaud changes needed by the tests**
- The `bearer` parameter is now optional (`String? = null`). Issued tokens are accepted while their family lives. TracerE2ETest still passes `bearer = TOKEN` and stays green (3/3).
- `handle` is now `suspend`, so a refresh can stay in flight (`refreshDelayMs`) and a second refresh can overlap it.
- In `replayGoesRed`, the second manager re-reads the shared store, so it cannot replay one token after another. The red proof therefore uses the S8 race the reference server enforces (`refresh_concurrent`: two refreshes in flight together revoke the family, and both callers get `invalid_grant`). The test also checks directly, with `postToken`, that a superseded token outside the 5-second window is a replay that revokes the family.
- The plan called the lost-reply knob a boolean. It is a counter (`dropRefreshResponses`), so the "both attempts lost → Network, grant untouched" branch is tested too.

**5. [Rule 2 - Correctness] SecretStore `Unavailable` handling**
- `handleCallback()` throws `PlaudError.Network` when the store is locked, the same as `bearer()`, instead of reporting UNSOLICITED. The pending entry is not consumed, so the user can retry after unlocking.

---

**Total deviations:** 5 auto-fixed (1 gate blocker, 2 correctness, 2 structure/fake shape). **Impact:** no scope added beyond D-01/D-02/C-06. The public surface matches the plan's artifact list, plus `EXCHANGE_REFUSED` and the internal `postToken`/`install`.

## Observations for the verifier (outside this plan's declared scope)

- **Scope check after a token response.** `_discuss/D-security.md` §D-02 proposes NeedsReconnect when the granted scope lacks `file-audio`. That proposal is in neither CONTEXT D-02 nor C-06, so it is not implemented here. The grant does store `scope`. If it is wanted, it belongs to whichever plan owns the audio-access state (02-10/02-20).
- **A dead DCR client (`invalid_client` at authorize).** Recovery today is Disconnect then Connect, or a busy-port re-registration. A refresh-time `invalid_client` already maps to NeedsReconnect.
- **Wiring is later work, per C-02.** `AppGraph` constructs these classes and parks Plaud jobs as `WAITING_REMOTE` on NeedsReconnect (02-08/02-10). The lasting banner and the AlertNotifier (02-10/02-12) consume `state`. The platform browsers come in 02-11/02-12.

## Issues Encountered

None beyond the deviations above.

## User Setup Required

None. No real Plaud account is touched by this plan.

## Next Phase Readiness

The plan is ready for 02-04 onward. 02-08 (AppGraph), 02-11, 02-12 and 02-20 can build on `PlaudOAuth`, `PlaudTokenManager` and `AuthBrowser`. CI on PR #3 is still pending; the orchestrator pushes.

## Self-Check: PASSED

- FOUND: all 6 created files and both modified files (`[ -f ]` checked)
- FOUND commits: `9fb4185`, `9327578`, `f3cbfdf` (`git log --oneline --all`)
- `git rev-list --count 7fbf220..HEAD` = 3, which matches `actuals.commits`
