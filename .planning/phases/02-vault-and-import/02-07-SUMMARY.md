---
phase: 02-vault-and-import
plan: 07
subsystem: settings
status: complete
tags: [kotlin, kmp, compose, secretstore, api-keys, ktor, privacy, sentinels, settings-ui]

requires:
  - phase: 02-01
    provides: SecretStore/Secret/SecretKey (C-09), HttpClients + PROVIDER_TEST audience (C-08), AppLog sink, FakeNet/FakePlaud/FakeS3, InMemorySecretStore, TestClock
  - phase: 02-02
    provides: AppTheme, QuietButton/QuietTextButton, Space, TabularNumbers, Glyphs (key/account glyphs already ported)
provides:
  - "settings/Provider (DEEPGRAM, ANTHROPIC; data-driven), ProviderKeys (save/last4/remove/read, companion check()), SaveResult (SAVED/EMPTY/MALFORMED), KeyPresence (None/Present(last4)/StorageUnavailable)"
  - "settings/KeyTestClient.test(p, Secret): KeyTestResult (WORKS/LIMITED/REJECTED/UNREACHABLE); constant URLs, status-only, body never read; KeyTestResult.statusKind"
  - "ui/settings/SettingsScreen(state, actions) + SettingsUiState, ProviderKeyRow, KeyStatus, KeyStatusKind, AccountRow, AccountState, SettingsActions, KeyStatusBadge, keyStatusWord, relativeTime, SETTINGS_COLUMN_TAG"
  - "JT privacy/Sentinels.kt: the six C-08 constants + ALL_SENTINELS"
affects: [02-08, 02-10, 02-11, 02-12, 02-15, 02-20, 02-03, 02-06]

actuals:
  tokens: 12908
  tasks: 3
  commits: 3

plan_head_before: e36ebffbb267e986a6bcdbc246a5d4320f406cd4

tech-stack:
  added: []
  patterns:
    - "Key test = prepareGet(constant URL).execute { it.status.value }: the body is never buffered or read, so an echoing provider cannot leak the key"
    - "The pasted key lives only in the dialog's TextFieldState, is cleared when handed on, and never enters SettingsUiState"
    - "Rendered-glyph proof in UI tests: Icon carries testTag \"glyph:<Symbols name>\", read from the unmerged tree"
    - "Privacy sweep with a positive control: the DB byte scan must find the (legitimate) sentinel title before asserting the URL/key/bearer are absent"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/settings/ProviderKeys.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/privacy/Sentinels.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/privacy/PrivacyLogTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/settings/KeyTestClientTest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/ui/SettingsUiTest.kt
  modified: []

key-decisions:
  - "Keys with internal whitespace or over 512 chars are refused before storage (SaveResult.MALFORMED), per D-security D-27"
  - "Last 4 is shown only for keys of 12+ chars; shorter keys show bare ••••"
  - "A Corrupt SecretStore read is reported as no key (the user adds it again); Unavailable is always STORAGE_LOCKED, never no key"
  - "Anthropic test URL has no query (?limit=1 in the discuss draft is dropped): the plan and CONTEXT D-27 pin GET /v1/models"

duration: 35min
completed: 2026-12-05
---

# Phase 2 Plan 07: Provider keys, zero-spend key test and the Settings column Summary

**Deepgram and Anthropic keys go only into SecretStore and only ever show as `•••• last4`. The key test is one constant, free GET per provider (`/v1/projects` or `/v1/models`), classified by status alone with the body never read. A sentinel sweep shows no key, token, title or presigned-URL value in logs, exception strings, UI state or the DB bytes.**

## Performance

- **Duration:** about 35 min
- **Completed:** 2026-12-05
- **Tasks:** 3/3 (Task 1 tracer, Tasks 2-3 auto)
- **Files:** 7 created, 1,049 lines

## Accomplishments

- `ProviderKeys` over the C-09 `SecretStore` (no second store: it uses the same seam 02-03's grant storage uses). `save` trims the key, refuses empty or malformed keys, then `put`s it. `last4` returns `None`, `Present(last4)` or `StorageUnavailable`. `read` is `internal` and only the key test uses it.
- `KeyTestClient` takes only `HttpClients` and exposes no URL or path parameter. Deepgram: `GET https://api.deepgram.com/v1/projects` with `Authorization: Token`. Anthropic: `GET https://api.anthropic.com/v1/models` with `x-api-key` and `anthropic-version: 2023-06-01`. Results by status:
  - 2xx: WORKS
  - Deepgram 403: LIMITED
  - Other 4xx: REJECTED
  - 429, 5xx, 3xx or IOException: UNREACHABLE

  Each test writes one log line, `KEY_TEST provider= status= result=`.
- `SettingsScreen` is stateless:
  - One scrolling column, capped at 640 dp and centred.
  - Three `surfaceContainerHighest` cards: Accounts (Plaud), Provider keys, Background.
  - Every status shows glyph + word + time. Every act uses `QuietButton`. Remove key and Disconnect Plaud ask for confirmation first.
  - Key entry uses `OutlinedSecureTextField` (hidden by default, reveal toggle, inline errors, Mac/Android helper text).
- `PrivacyLogTest` uses the C-08 sentinels. It plants them through the key test (200/401/403 bodies that echo the key) and through the 02-01 happy sync + download (sentinel bearer, title and URL signature). It then checks every log line, every result/outcome/state/throwable string and the DB file bytes.

## Task Commits

1. **Task 1 (tracer): key entry → SecretStore → Test key → status on screen**: `f590176` (feat)
2. **Task 2: key test is zero-spend and body-blind**: `d03b7ab` (test)
3. **Task 3: sentinel privacy sweep + remaining Settings states**: `81374ce` (test)

## Verification (re-run this session)

| Gate | Command | Result |
|---|---|---|
| Task 1 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*SettingsUiTest*'` + XML checks | VERIFY-T1-OK, 1/1 (tracer gate re-run passed before Task 2) |
| Task 2 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*KeyTestClientTest*'` + 6 named cases | VERIFY-T2-OK, 7/7 |
| Task 3 verify (verbatim) | `scripts/gw :shared:jvmTest --tests '*PrivacyLogTest*' --tests '*SettingsUiTest*'` + 8 named cases | VERIFY-T3-OK, PrivacyLogTest 3/3, SettingsUiTest 9/9 |
| Mutation: KeyTestClientTest | `?limit=1` on the Anthropic URL + Deepgram 403 → REJECTED + key added to the log line | 3/7 failed (red), then restored |
| Mutation: PrivacyLogTest | key added to the KEY_TEST log line | 1/3 failed (red), then restored |
| Full gate | `scripts/gw check :androidApp:assembleDebug` | BUILD SUCCESSFUL; `:shared:jvmTest` 164/0 failures, `:desktopApp:jvmTest` 50/0; lint, app-name, no-delete, licence-header scans ran |
| Privacy | `scripts/privacy-scan.sh` | hits=0 |
| Census | bare `TextButton(` / `OutlinedButton(` outside AppTheme.kt | 0 |
| CI (GitHub Actions `secrets`, `build`, `desktop-macos`) | after the orchestrator pushes | **pending CI** |

## UI evidence (measured in tests, not eyeballed)

- E7-empty, loading, error, populated and partial: asserted by text and the rendered `glyph:<name>` tag (`check_circle`, `rule`, `cancel`, `cloud_off`, `lock`, `key_off`, `link_off`) and an indeterminate progress node for "Testing…".
- E7-overflow: the column measures 640 dp, centred 320 dp from the edge of a 1280 dp box (`columnMaxWidth`).
- E7-long-text (backstop): at 400 dp, `TextLayoutResult.isLineEllipsized(0)` is true on one line for an 80-char e-mail (`longEmailEllipsizesAt400dp`). No PNG was rendered. The Mac and Fold device render stays with the backstop (02-11/02-12).
- The 7 glyph-bearing key states have 7 distinct silhouettes, and Limited (`rule`) ≠ the info glyph.

## Deviations from Plan

### Auto-fixed / added

1. **[Rule 2 - Validation] Malformed keys are refused before storage.** D-security D-27 says internal whitespace or more than 512 chars is refused before any request. I added `SaveResult.MALFORMED` and a shared `ProviderKeys.check()` so the dialog's inline error matches `save`. The new copy "Paste the key on its own, with no spaces or line breaks." is **not in the UI-SPEC copy contract**, so the operator needs to approve it (WINDOWS ledger entry).
2. **[Rule 2 - Privacy] Last 4 hidden for short keys.** Keys under 12 chars render `••••` only, so the last 4 is never most of the key.
3. **Reveal toggle as text.** UI-SPEC asks for a reveal toggle, and Glyphs.kt has no visibility glyph. It is a `QuietTextButton` "Show key" / "Hide key", which is copy outside the contract (same ledger entry).
4. **Sentinels.kt landed in the Task 1 commit**, not Task 3, because the tracer test plants `SENTINEL_KEY`. The literals are the C-08 ones. 02-03 (`FakePlaud.SENTINEL_*`) and 02-06 (`ImporterTest.SENTINEL_NAME`) still have private copies with the same values. They switch over on rebase, as the plan says.
5. **Small helpers beyond the artifact list:** `KeyTestResult.statusKind`, `keyStatusWord`, `relativeTime`, `glyphTag`. **Tests beyond the named cases:** `statusClassification` (401/404/429/500/503/302/IO for both providers), `longEmailEllipsizesAt400dp`, `removeAsksFirst`, `keyEntryInlineErrors`.
6. **[Rule 1 - Test locator] Column tag moved before padding** (`81374ce`). The first `columnMaxWidth` run measured 608 dp because the tag sat after the 16 dp padding. The layout was always 640 dp wide. The tag now marks the 640 dp box, and no assertion was changed.
7. **Plaud row words:** "Connected", "Plaud not connected" (from the copy contract) and "Plaud sign-in expired" for NEEDS_RECONNECT (from the `invalid_grant` banner), using the `warning` glyph. "Disconnecting keeps every recording and its audio." is shown under the Plaud actions while connected.

### Known gaps (logged in `.planning/WINDOWS.md`, open)

- **429 vs 5xx copy:** following the plan, `KeyTestResult` folds 429 and 5xx into UNREACHABLE. The separate UI-SPEC lines "Test: 429" and "Test: 5xx" therefore cannot be chosen from the result. 02-08 must either pass the status through or accept one line.
- **Dialog default focus:** the confirm dialogs do not move initial focus to the safe button (UI-SPEC "default focus first").
- **Timeout:** no explicit timeout. OkHttp's 10 s connect/read/write defaults bound a hung test in production, but no test proves it.
- "Keychain locked" is also the word on Android (the copy contract has no Android variant). A Corrupt read is shown as "No key".

## Threat Flags

None. No new endpoint, auth path or storage surface beyond the plan's threat model: T-02-07-1..4 are each covered by `bodyEchoIgnored`, `pinnedDeepgram`/`pinnedAnthropic`, `PrivacyLogTest` and `noOtherHost`.

## Next Phase Readiness

- 02-08 builds `SettingsController` from `ProviderKeys` + `KeyTestClient` and maps `KeyPresence` + `KeyTestResult.statusKind` to `ProviderKeyRow`. `SettingsUiTest.row()` shows the mapping.
- 02-10 (sync details) and 02-15 (Drive row) add cards to `SettingsScreen`.
- 02-11 and 02-12 supply the real SecretStores. The plan's flagged assumption (SET-01 device storage checks) stays with them.

## Requirement status

SET-01 is **not** marked complete. `requirements.mark-complete SET-01` was run and then reverted, because the real Keystore/Keychain stores come in 02-11 and 02-12, and 02-18 and 02-20 also carry SET-01. This plan delivers the shared half only.

## Self-Check: PASSED

- FOUND: all 7 created files (`test -f`, re-run after writing).
- FOUND: commits f590176, d03b7ab, 81374ce in `git log`.
