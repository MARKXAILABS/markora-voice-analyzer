---
phase: 02-vault-and-import
plan: 12
subsystem: android host / Galaxy Z Fold
status: complete
tags: [android, fold, keystore, custom-tabs, backup-exclusion, wake-worker, plaud-live, evidence]
requires:
  - phase: 02-vault-and-import
    provides: "02-08/02-20 graph and FACT producers; 02-09 Android playback; 02-21..02-24 Plaud MCP remap"
provides:
  - "Android host on one lazy AppGraph: Keystore secrets, Custom Tabs sign-in, backup exclusion, periodic wake worker, FACT WINDOW cover|inner"
  - "Live-account Fold evidence: raw/sc1-fold.md, raw/sc4-render.md, raw/sc5-secrets-fold.md (Task 3 gate exits 0)"
affects: [02-16, 02-18]
tech-stack:
  added: []
  patterns: ["device suites through am instrument, never connectedDebugAndroidTest", "evidence captured only through tools/evidence.sh"]
key-files:
  created:
    - .planning/phases/02-vault-and-import/02-12-SUMMARY.md
  modified:
    - .planning/phases/02-vault-and-import/evidence/raw/sc1-fold.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc4-render.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc5-secrets-fold.md
key-decisions:
  - "Application class is MainApplication, not the plan's MarkoraApplication (appNameScan, C-02/D-17)"
  - "The media-session capture was taken after an adb media-key resume, because playback was paused when the capture ran"
  - "The O-5 download fact comes from three recordings synced on 2026-12-23, not from the first sync of 2026-12-07 (WINDOWS #54)"
requirements-completed: [SYNC-01, SYNC-04, SET-01]
duration: three operator sessions (2026-12-05 .. 2026-12-23)
completed: 2026-12-23
---

# 02-12 SUMMARY: Android host, live Plaud account on the Fold

The debug app on the operator's Galaxy Z Fold (SM-F976B) signed in to the real Plaud account in a Custom Tab, synced the full list, downloaded three new recordings to Safe with a matching ETag, and played a Plaud Ogg recording at 1.5× across an unfold and a fold. The Task 3 `<verify>` gate, run verbatim, exits 0.

`requirements-completed` lists what this plan demonstrated. REQUIREMENTS.md is left Pending on purpose: these requirements are phase-level and CI-gated, and 02-16 also covers SYNC-01.

## Task commits

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `0ab1002` | MainApplication, AndroidPlatform, KeystoreSecretStore, CustomTabsAuthBrowser, AndroidAlertNotifier, MainActivity on AdaptiveShell, manifest, ManifestContractTest |
| 2 (RED) | `5a9533f` | BackupRulesTest, ManifestContractTest backupOff + notificationsPermission, KeystoreSecretStoreTest, WakeScheduleTest |
| fix | `47a96f2` | Application class renamed MainApplication |
| 2 (GREEN) | `c694dca` | data_extraction_rules.xml, WakeWorker and its schedule |
| fix | `665a0d0` | rules file declared as a test input |
| fix | `877dc12` | MainActivity singleTop; a redirect copy returns with CLEAR_TOP |
| 3 (prep) | `24999af` | APKs built; PENDING Fold evidence |
| fixes found on the device | `4583362`, `d804727` and earlier `fix(02-12)` commits | no-delete scan registration, FACT WINDOW race, grouped-Ogg playback (WINDOWS #52, #53) |
| 3 (evidence) | this commit | Fold evidence blocks captured; gate run |

Build the operator ran on 2026-12-23: head `9fdc2c1` (source identical to `d804727`; the two later commits are docs and evidence).

## What the Fold run showed (2026-12-23)

| Area | Result | Evidence |
|---|---|---|
| Device suites | 19 tests, 0 failures, 32.7 s, on `9fdc2c1` | sc1-fold.md `device suites` |
| Sign-in | Custom Tab callback delivered, `plaud.auth connect=CONNECTED` | run log (not in git) |
| Sync | first pass `seen=18`, second pass `seen=21`, `missing=0`, `duplicates=0`, 1 page each | sc1-fold.md `SC-1 FACT lines Fold` |
| Facts | `O-2 list_total: 18` then `21`; `PAGE limit_accepted: 50`; `O-5 etag_plain_md5: yes` ×3 | same block |
| Downloads | 3 DOWNLOAD_AUDIO jobs DONE, attempt=0 | run log |
| Playback | `FACT PLAY started: source=PLAUD ext=ogg`; media session `PLAYING(3)`, speed 1.5 | sc4-render.md `SC-4 media session playing Fold` |
| Fold continuity | audio continued across unfold and fold (operator, ATTESTED) | sc4-render.md |
| Window facts | cover 360×840 dp compact; inner 752×835 dp medium; cover again | sc4-render.md `SC-4 window facts Fold` |
| Secrets | log files=1 hits=0; app files=17 hits=0; `secretstore.v1` under `no_backup` | sc5-secrets-fold.md |
| App still installed | yes (`pm list packages`) | command output |

The window widths need no breakpoint retune: cover is below 600 dp and inner is above it.

## Gates

- Task 3 `<verify>`, extracted verbatim from the plan: exit 0, no `FAIL:` or `MISSING:` line, `PRIVACY-SCAN hits=0 revs=360`.
- Task 2 `<verify>`, verbatim: exit 0.
- Task 1 `<verify>`, verbatim: **exit 1**, `MISSING: androidApp/src/main/kotlin/com/markxailabs/markora/MarkoraApplication.kt (pre-execution)`. This is deviation 1: the plan text still names the old class file. With that one file name replaced by `MainApplication.kt`, the same gate exits 0. The plan text was not edited.
- CI on a head containing this summary: pending at the time of writing (`done_requires_ci_gate: true`).

## Deviations

Deviations 1 to 8 are in `02-12-PARTIAL.md` (class name, consent before any wake, abandoned sign-in, redirect on a second activity copy, UI-SPEC channel copy, BackupRulesTest input, AndroidPlatform activityRef, POST_NOTIFICATIONS in Task 1). New from the device run:

9. **Connection was Wi-Fi debugging, not USB.** The Mac did not see the phone on USB (charge-only path or hub). The operator paired wireless debugging and every capture went over it.
10. **Logcat is capped at 10 MiB on this phone**, not the 16 MiB the plan asks for. The run fit.
11. **Media-session capture after a resume.** The first capture read `PAUSED(2)` because playback had been paused before the capture ran. Playback was resumed with `adb shell input keyevent KEYCODE_MEDIA_PLAY` and captured as `PLAYING(3)` at speed 1.5. Both blocks are in sc4-render.md. Fold continuity itself rests on the operator's attestation.
12. **The phone dropped off adb once** between the log capture and the app-data pull (as in WINDOWS #54). The empty pull and the failed keystore listing are still in sc5-secrets-fold.md as earlier blocks; the later blocks are the complete ones.
13. **O-5 came from a later sync.** The first sync's O-5 line was lost on 2026-12-08 (WINDOWS #54). On 2026-12-23 the operator synced three recordings from the recorder through the Plaud app, and their downloads wrote `O-5 etag_plain_md5: yes` three times.

## Observed, not diagnosed

- At first launch on 2026-12-23 the stored grant from 2026-12-08 read `plaud.auth outcome=NEEDS_RECONNECT`, and the sync ended `INCOMPLETE error=AUTH`, as designed. The first reconnect attempt logged `auth.customtabs outcome=ABANDONED` and `settings.plaud connect=FAILED IOException`; the second attempt connected. Whether a grant idle for 15 days is expected to expire is not established. To check in 02-16 or Phase 3 against the Mac's grant age.

## Next

02-16 is unblocked on the Fold side: both `SC-1 FACT lines` blocks (Mac and Fold) now exist.
