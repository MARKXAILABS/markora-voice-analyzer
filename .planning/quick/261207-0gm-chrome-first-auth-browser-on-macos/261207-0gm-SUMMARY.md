---
phase: 261207-0gm-chrome-first-auth-browser-on-macos
plan: 01
status: complete
requirements: [QUICK-261207-0gm]
commits: 2
plan_head_before: 6e30e78
key-files:
  modified:
    - desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DesktopPlatform.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/DesktopPlatformTest.kt
actuals:
  tasks: 3
  commits: 2
---

# Quick 261207-0gm: Chrome-first auth and picker browser on macOS

Every Mac sign-in and picker URL (Connect Plaud, Connect Google Drive, Import from Drive) now goes through `open -a "Google Chrome" <url>`. It falls back to the default browser when Chrome is absent, `open` throws, exits non-zero, or hangs past `OPEN_TIMEOUT_MS` (10 s).

## Commits

- `73829b4` test(quick-261207-0gm): RED — auth and picker URLs open in Chrome first (WINDOWS #43)
- `0c4a534` fix(quick-261207-0gm): open auth and picker URLs in Chrome first, default browser as fallback (WINDOWS #43)

## Gates

- Task 1 RED: failed only on unresolved `openInChromeFirst`, `chromeAppInstalled`, `runBounded` (RED-OK).
- Task 2 GREEN: DesktopPlatformTest 11/0/0/0 (six chromeFirst cases), LoopbackAuthBrowserTest 10/0/0/0.
- Task 3: `scripts/gw check --rerun-tasks` exit 0 (85 actionable tasks, 85 executed). Counts from the XML:
  - shared jvmTest: files=40 tests=356 failures=0 errors=0 skipped=0 stale=0
  - desktopApp jvmTest: files=12 tests=71 failures=0 errors=0 skipped=0 stale=0
- `PRIVACY-SCAN hits=0 revs=327`

## Deviations from Plan

- The commit trailer reads `Co-Authored-By: Claude Sonnet 5.5` instead of the plan's `Claude Opus 5.5`. The harness attribution reminder names the model that actually ran. The RED commit was amended once, before any push, to match.
- Nothing else.

## Pending

- Live Chrome open on the operator's Mac: CONFIRMED for Import from Drive (2026-12-07, packaged ab5c35f .app; the run log printed `auth.browser opened=chrome` and the front Chrome tab was the Google sign-in page; observed by the coordinating session). Connect Plaud and Connect Google Drive use the same `openUrl` default and were not separately observed.
- WINDOWS #43 remains open (the in-app pending row is a separate fix).

## Known Stubs

None.

## Self-Check: PASSED
