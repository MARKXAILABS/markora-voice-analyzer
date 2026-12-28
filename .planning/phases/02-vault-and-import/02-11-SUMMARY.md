---
phase: 02-vault-and-import
plan: 11
subsystem: desktop host / Mac
status: complete
tags: [mac, packaged, keychain, loopback, tray, single-instance, plaud-live, drive-import, evidence]
requires:
  - phase: 02-vault-and-import
    provides: "02-08/02-20 graph and FACT producers; 02-21..02-24 Plaud MCP remap (list_files/get_file)"
provides:
  - "Packaged Mac app on one AppGraph: Keychain secrets, 127.0.0.1 loopback sign-in, decode check, tray, File menu, drop overlay, 30-min timer, single instance"
  - "Live-account Mac evidence: raw/sc1-mac.md, raw/sc5-secrets-mac.md, raw/packaged-mac.md (Task 3 gate exits 0)"
affects: [02-16, 02-18]
tech-stack:
  added: []
  patterns: ["operator run log outside git; evidence captured only through tools/evidence.sh"]
key-files:
  created:
    - .planning/phases/02-vault-and-import/02-11-SUMMARY.md
  modified:
    - .planning/phases/02-vault-and-import/evidence/raw/sc1-mac.md
    - .planning/phases/02-vault-and-import/evidence/raw/sc5-secrets-mac.md
    - .planning/phases/02-vault-and-import/evidence/raw/packaged-mac.md
key-decisions:
  - "SC-1 FACT capture is scoped to the remap builds (run-log line 210 on); lines 1-209 are the WINDOWS #35 diagnostic builds"
  - "Tray light-menu-bar render recorded as UNOBSERVED, not attested (WINDOWS #46)"
  - "A lost pending Drive pick after the app exits stays process-scoped; folded into WINDOWS #43, verifier never persisted"
requirements-completed: [SYNC-01, SYNC-04, SET-01]
duration: two operator sessions (2026-12-06 .. 2026-12-07)
completed: 2026-12-07
---

# 02-11 SUMMARY: Mac host, live Plaud account on the packaged app

The packaged Mac app synced the operator's real Plaud account through the remapped MCP tools. It downloaded every recording to Safe, resumed a download after a quit with HTTP 206, and played audio at 1.5×. It also imported a file from Drive through Chrome. The Task 3 `<verify>` gate, run verbatim, exits 0.

`requirements-completed` lists what this plan demonstrated. REQUIREMENTS.md is left Pending on purpose: these requirements are phase-level and CI-gated, and 02-12/02-16 also cover SYNC-01.

## Task commits

| Task | Commit | What |
|---|---|---|
| 1 (tracer) | `8095c01` | Mac host on one AppGraph: KeychainSecretStore (JNA), LoopbackAuthBrowser, DesktopDecodeCheck, DesktopPlatform, MacAlertNotifier, Main.kt |
| 2 (RED) | `af9b28d` | MacChromeTest, DropImportTest, coroutines-test |
| 2 (GREEN) | `3d791e5` | Tray on close, File menu ⌘O/⌘R, drop overlay, 30-min timer, single instance |
| 3 (prep) | `7ced086` | Distributable built; PENDING Mac evidence; operator steps |
| 3 (evidence) | this commit | Four evidence blocks captured; tray attestation; gate run |

Builds the operator ran: `57ee2ac` (Plaud remap, 02-21..02-24) and `ab5c35f` (Chrome-first auth browser, quick 261207-0gm).

## Live run results (operator, 2026-12-06 .. 07)

| Step | Result | Source |
|---|---|---|
| Sync | `sync outcome=OK seen=18 missing=0 pages=1 duplicates=0`; `O-2 list_total: 18`; `PAGE limit_accepted: 50` | sc1-mac.md (FACT), run log |
| Downloads | All DOWNLOAD_AUDIO jobs DONE attempt=0; `O-5 etag_plain_md5: yes` | sc1-mac.md, run log |
| Resume | Quit at 47% of a 19-min recording, relaunched: `O-5 range_status: 206`, row Safe | sc1-mac.md |
| Remap facts | `time_format` ISO-8601 with Z on both fields; `page1` start_equals_created=18; `audio container` ogg-opus and mp3; `duration_unit: ms` (WINDOWS #41 input) | sc1-mac.md |
| Playback | 1.5×: media clock 0:13 → 0:28 over ~10 s; `PLAY started: source=PLAUD ext=ogg` | operator report, sc1-mac.md |
| Watched folder | Chosen; "Open Inbox Folder" appears in the File menu after that and opens Finder there; a dropped m4a imported after the 60 s settle; the next scan is idempotent | operator report, run log |
| Drive import | Chrome-first (`auth.browser opened=chrome`), `drive.auth pick=OK count=1`, `import outcome=Imported`, `settings.drive import=OK imported=1` | operator report, run log |
| Tray | Close keeps the app in the tray; tray Sync Now gives `sync outcome=OK`; visible on a dark menu bar; light render UNOBSERVED (WINDOWS #46) | sc1-mac.md (ATTESTED line) |
| Second instance | `markora SECOND_INSTANCE`, exit 0, one process remains | operator report |
| Sync details | Plaud lists 18 · In library 18 · Safe 18 · No longer listed 0 · Duplicates hidden 1 | operator report |
| Secrets | `SECRETS log … hits=0`, `SECRETS app … hits=0`; Keychain PLAUD_GRANT present (exit 0, metadata only) | sc5-secrets-mac.md |
| Packaged runtime | `jdk.httpserver` in the jlink runtime | packaged-mac.md |

Gate: the Task 3 `<automated>` block was run verbatim and exits 0, with `PRIVACY-SCAN hits=0`. I scanned the evidence diff separately before committing, because the privacy scan only reads committed history: no URL, e-mail, long id or home path.

## Deviations from plan

1. **[Rule 1] Fixture lengths.** `alac.m4a`, `s16.wav` and `f32.wav` are 2.000 s. DesktopPlatformTest checks each fixture against its ffprobe length.
2. **[Rule 1] SingleInstance.** POSIX locks belong to the process, so an in-process second acquire is answered from a set and never reopens the file.
3. **[Rule 3] `AdaptiveShell.openSettings: Flow<Unit>`.** This is a shared file outside `files_modified`. The default changes nothing for Android, and a UI test covers it.
4. **[Rule 3] No `AppGraph.close()`.** Quit cancels the app scope, and a partial download resumes on the next launch. The 206 resume proved this live.
5. **Loopback binds 127.0.0.1 explicitly.** `getLoopbackAddress()` can return `::1`.
6. **`LoopbackAuthBrowser.open` times out after `PENDING_TTL_MS`,** so a closed tab can't block a later Reconnect.
7. **Template tray images are enabled up front.** `apple.awt.enableTemplateImages` is VERIFIED in this JDK.
8. **Operator log path is `~/Markora-private/phase2/markora-mac-run.log`,** not `$TMPDIR`, because the agent's and the operator's TMPDIR differ.
9. **SC-1 capture is scoped.** The command was `sed -n "210,$p" <log> | grep -E "^FACT "`, so only the remap builds' facts are evidence. Lines 1-209 are the WINDOWS #35 diagnostic builds, which used `list_recordings` and the probe. evidence.sh keeps the last 200 of the 237 lines, and every required fact is inside that window.
10. **Tray light+dark.** The plan's `TRAY visible light+dark (ATTESTED)` is recorded as dark ATTESTED, light UNOBSERVED (WINDOWS #46).

Ledger entries: #44 (deviations 1–10), #45 (packaging risk), #46 (tray light).

## Issues found in the run (WINDOWS)

- **#34:** Connect starts no sync. Open; fix next.
- **#35, #38, #39:** Plaud MCP reshape. Remapped by 02-21..02-24. The live sync succeeded on `57ee2ac`.
- **#41:** Duration unit. The live facts say `ms` for every measured recording; a quick task pins it.
- **#42:** An interrupted download resumes only after its 5-min lease plus another wake. Fix: re-wake at lease expiry.
- **#43:** A browser pick or sign-in is silent while pending, and a pick is lost if the app exits mid-pick (folded in 2026-12-07). Fix: in-app pending row with Cancel.
- **#45:** Packaging risk. Homebrew JDK; the bundle links `/opt/homebrew` dylibs.
- **#46:** Tray light render unobserved.

A Chrome-first auth browser (operator requirement, quick 261207-0gm) shipped during the run and was confirmed live.

## Next

- Close WINDOWS #35 and #38 against this evidence. Pin #41 to ms in a RED-first quick task.
- Fix #34, #42 and #43 RED-first.
- The Fold run (02-12), then 02-16 (SC-1 count), 02-18 (device proofs) and the 02-19 decision.
- This plan has `done_requires_ci_gate: true`: it is done in that sense only once CI is green on a head that contains this SUMMARY.
