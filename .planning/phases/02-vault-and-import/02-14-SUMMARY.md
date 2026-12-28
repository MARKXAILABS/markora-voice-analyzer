---
phase: 02-vault-and-import
plan: 14
subsystem: android-import
status: complete
tags: [android, share-sheet, saf, importer, sync-04, d-17, d-18, d-32]
requires:
  - 02-06 (the one Importer, ImportSource.sizeBytes, RefuseReason, MAX_BATCH 50)
  - 02-08 (LibraryController.import, importResults → ImportNotice, the import snackbar)
  - 02-11 / 02-12 (committed code only; their operator device runs are still pending and were not attempted)
  - 02-20 (ImportNotice / RefusedFile / ImportSource toString masked)
provides:
  - importer/AndroidImport (classify, UriVerdict, streamUris, cap, Capped, sourcesFor)
  - MainActivity share (SEND + SEND_MULTIPLE, consent-held, read once) and SAF picker (OpenMultipleDocuments) into graph.library.import
  - Manifest SEND (+ application/ogg) and SEND_MULTIPLE filters, never */*
  - LibraryController.import(sources, refused): host refusals in the same batch notice
  - importResults buffered (Channel, 8 newest) so a notice posted before the library shows still reaches its snackbar
  - ImportCopier.kt reduced to isShareableScheme; legacy-import-copier no-delete site unregistered
affects: [02-15, 02-17, 02-18]
actuals:
  tokens: 9858
  tasks: 2
  commits: 5
plan_head_before: 7544808b9312d16d03e2a51906008242290f7f60
tech-stack:
  added: []
  patterns:
    - "Host-side URI gate: content:// only, authority not under our package and not resolving to our package's provider; everything else OWN_APP_URI"
    - "One-shot UI notices from the app scope travel through a Channel read as a Flow (exactly once, waits for the collector), never a replay-0 SharedFlow"
    - "Android imports run in the app scope on Dispatchers.IO (provider queries off the main thread); the importer opens each stream once, at once, while the grant is live"
key-files:
  created:
    - androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/importer/AndroidImportTest.kt
  modified:
    - androidApp/src/main/kotlin/com/markxailabs/markora/MainActivity.kt
    - androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt
    - androidApp/src/main/AndroidManifest.xml
    - androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt
    - androidApp/src/test/kotlin/com/markxailabs/markora/ManifestContractTest.kt
    - scripts/no-delete-allowlist.txt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt
key-decisions:
  - "LibraryController.importResults is a Channel(8, DROP_OLDEST).receiveAsFlow(): a share into a cold app, or an import that ends while Settings is in front, used to post its notice to nobody (replay-0 SharedFlow)"
  - "Host refusals (own-app / non-content URIs, files past the 50 cap) go into LibraryController.import(sources, refused) and count in the same batch snackbar; an empty share with nothing refused posts nothing"
  - "Files past the 50-file cap are refused TOO_LARGE (the existing reason, same as the Importer's own cap); the copy question is left to the operator (WINDOWS #19), no new copy invented"
  - "The SAF launcher is registered at Activity level (registerForActivityResult), like the notification permission, instead of rememberLauncherForActivityResult"
requirements-completed: [SYNC-04]
coverage:
  - id: D1
    description: "Only content:// URIs served by another app are imported; file://, http(s), null authority and this app's own providers are refused with the own-provider line"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/importer/AndroidImportTest.kt#contentOk,fileRefused,httpRefused,nullAuthorityRefused,otherSchemeSpellingsRefused,ownFileProviderRefused,ownStartupProviderRefused,ownProviderByPackage,foreignProviderOk"
        status: pass
    human_judgment: false
  - id: D2
    description: "SEND gives one stream, SEND_MULTIPLE a list in order, other actions none; at most 50 kept and the rest counted"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/importer/AndroidImportTest.kt#sendSingle,sendWithoutStreamIsEmpty,sendMultiple,capAt50,otherActionEmpty"
        status: pass
    human_judgment: false
  - id: D3
    description: "The share result is visible again: an import that finishes before the library is on screen still shows its snackbar; a host refusal joins the same batch snackbar with the own-provider line"
    requirement: SYNC-04
    verification:
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt#importNoticeWaitsForTheLibrary"
        status: pass
      - kind: automated_ui
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/app/AppGraphE2ETest.kt#hostRefusalJoinsTheBatchNotice"
        status: pass
    human_judgment: false
  - id: D4
    description: "Manifest share filters: SEND and SEND_MULTIPLE, DEFAULT, audio/* + application/ogg, no */*"
    requirement: SYNC-04
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/ManifestContractTest.kt#shareFilters"
        status: pass
    human_judgment: false
  - id: D5
    description: "Legacy Phase-1 copy path removed: ImportCopier keeps isShareableScheme only, no legacy-import-copier allowlist row, no-delete scan clean"
    verification:
      - kind: unit
        ref: "androidApp/src/test/kotlin/com/markxailabs/markora/ImportCopierTest.kt#onlyContentSchemeIsShareable"
        status: pass
      - kind: other
        ref: "bash scripts/no-delete-scan.sh → no-delete: ok (4 allowed hits, 0 pending)"
        status: pass
    human_judgment: false
  - id: D6
    description: "On the Fold: a real share (one and several files), consent-held share, fold/unfold without a second import, and the SAF picker listing Google Drive, all landing in the vault"
    requirement: SYNC-04
    verification: []
    human_judgment: true
    rationale: "Needs the operator's Galaxy Z Fold8 Ultra (no phone attached here, no Robolectric in this project); owned by 02-18 (real-device share/SAF evidence for all five formats)"
duration: 8min
completed: 2026-12-05
---

# Phase 2 Plan 14: Android Share Sheet and SAF Import Summary

**Shared and picked audio on Android now goes through the one shared importer: content:// URIs from other apps only (file, http and this app's own providers refused with "This file can't be imported from here."), one or many files (50 per batch, the rest refused, never dropped), the Phase-1 copy path deleted, and the import snackbar made reliable so a share into a cold app shows its result.**

## Performance

- **Duration:** 8 min of execution (start 2026-12-05T19:52:48Z, end 2026-12-05T20:01Z; context reading before the start mark not counted)
- **Tasks:** 2 of 2
- **Files:** 10 changed (2 created, 8 modified), +303 / -231 lines

## Accomplishments

- `importer/AndroidImport`: `classify` (the confused-deputy gate, T-02-14-1/2), `streamUris` + `cap` (50 per batch, overflow counted, T-02-14-3), `sourcesFor` (DISPLAY_NAME and SIZE queried; the display name only becomes `ImportSource.displayName`, never a log or path, T-02-14-4).
- `MainActivity`: shares (SEND and SEND_MULTIPLE) are held until consent, read once across recreation (`KEY_HANDLED`), then imported in the app scope on `Dispatchers.IO`; the toolbar Import button launches `OpenMultipleDocuments(audio/*, application/ogg)` through `AdaptiveShell(onImportRequest = …)`.
- Manifest: SEND now also takes `application/ogg`; a matching SEND_MULTIPLE filter; no `*/*`.
- Handed-over item 1 (02-12 known gap, share status no longer shown): the share result is the library's import snackbar again. Building the test for it showed the snackbar could still be lost (see Deviations, Rule 1); fixed and proven by `importNoticeWaitsForTheLibrary` (it failed before the fix and passes after).
- `ImportViewModel`, the status text, `copyAndHash`, `safeExt`, `importStatus`, `sha256Of` and both `legacy-import-copier` markers are gone; the allowlist row is removed and the no-delete scan reads 4 allowed hits, 0 pending.

## Task Commits

1. **RED for the notice fix** `fb64736` test(02-14): an import notice posted before the library shows must still reach the snackbar
2. **Rule 1 fix** `3174e9a` fix(02-14): keep each import notice until the library shows it
3. **Task 1 (tracer)** `1319a40` feat(02-14): shared files go through the one importer (Phase-1 copy path removed)
4. **Task 2 RED** `460f348` test(02-14): ManifestContractTest.shareFilters
5. **Task 2 GREEN** `ad4b749` feat(02-14): SEND_MULTIPLE share filter and the in-app SAF picker

## Verification (all re-run in this session)

- Task 1 `<automated>` run verbatim twice (before the commit and again after it, as the tracer gate): exit 0; AndroidImportTest 14/14, ImportCopierTest 1/1, ManifestContractTest and PlayerStateMappingTest green; no `legacy-import-copier` row; MainActivity has no `ImportViewModel` / `copyAndHash`; `no-delete: ok (4 allowed hits, 0 pending)`. ⚡ Tracer verified end-to-end, then expansion.
- Mutation check on the new gate: dropping the `providerPackage != ownPackage` clause and raising the cap to 51 made `ownProviderByPackage` and `capAt50` fail (2 of 14); source restored and green again.
- Task 2: `shareFilters` failed first (SEND mime types were `{audio/*}`), then the Task 2 `<automated>` run verbatim: exit 0, ManifestContractTest 7/7, `OpenMultipleDocuments` wired.
- Notice fix: `importNoticeWaitsForTheLibrary` failed on the old SharedFlow (ComposeTimeoutException waiting for `Imported "cbr".`), then passed; AppGraphE2ETest 9/9, PrivacyLogTest 4/4 (`fullGraphSweep` still collects `importResults`).
- Full lane: `scripts/gw check :androidApp:assembleDebug` exit 0 (shared jvmTest 275, desktop jvmTest 64, android unit 33; 0 failures, 0 skipped); `python3 -I scripts/test_privacy_scan.py`, `test_licence_header_scan.py`, `test_ignore_rules.py`, `test_no_delete_scan.py` all exit 0; `scripts/privacy-scan.sh` → `PRIVACY-SCAN hits=0`.
- **Pending CI:** `done_requires_ci_gate: true` (hub file AndroidManifest.xml). The phase PR's full CI lane on a head containing `ad4b749` has not run yet; the orchestrator pushes. Recorded as WINDOWS #18. This plan is not done until that lane is green.

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 1 - Bug] The import result could be posted to nobody**
- **Found during:** the handed-over item 1 test (share result visible again)
- **Issue:** `LibraryController.importResults` was a `MutableSharedFlow(replay = 0)`. Android starts a share's import in `onCreate`, before `setContent` (and right at consent accept), and Settings or a compact detail can be in front when an import ends. A notice emitted with no collector is dropped, so the share's result snackbar never appeared.
- **Fix:** a `Channel(capacity = 8, DROP_OLDEST)` read with `receiveAsFlow()`; `trySend` never blocks the import. Each notice is shown once, when the library pane collects it. `folderDeletes` stays a SharedFlow (raised from the open screen).
- **Files modified:** shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/app/LibraryController.kt (type change `SharedFlow` → `Flow`; the only consumers, AdaptiveShell and PrivacyLogTest, already take a Flow)
- **Verification:** RED `fb64736` failed, GREEN `3174e9a` passes; PrivacyLogTest green; desktop compiles and its tests pass.
- **Commit:** 3174e9a (separate from the test commit fb64736)

**2. [Rule 2 - Missing critical] Host refusals had no way into the batch snackbar**
- **Found during:** Task 1
- **Issue:** the plan says refusals surface through the 02-08 import snackbar, but `LibraryController.import(sources)` only knew sources; an own-provider URI or a file past the cap would have vanished silently ("no recording silently missed").
- **Fix:** `import(sources, refused: List<RefuseReason> = emptyList())`: refused files count in the same notice after the sources (default parameter, the Mac host is unchanged); nothing to import and nothing refused posts nothing.
- **Verification:** `hostRefusalJoinsTheBatchNotice` (snackbar "Imported 1 of 2. 1 couldn't be imported.", the Refused files dialog shows "This file can't be imported from here.").
- **Commit:** 1319a40

**3. [Plan detail] SAF launcher registered at Activity level**
- The plan names `rememberLauncherForActivityResult`; `registerForActivityResult` in the Activity does the same job and is registered before any composition, the same way `notificationPermission` already is. The verify gate (`OpenMultipleDocuments` in MainActivity) is unchanged.

**Total deviations:** 2 auto-fixed (1 Rule 1, 1 Rule 2) and 1 plan detail. **Impact:** the Rule 1 fix also helps the Mac host (any import that ends while the library is not shown); no contract was removed.

## Handed-over Items

1. **02-12 known gap (share status line):** resolved. A shared file's result shows as the UI-SPEC import snackbar ("Imported \"{title}\"." / partial / already in library), proven by `importNoticeWaitsForTheLibrary` and `hostRefusalJoinsTheBatchNotice`. The old interim lines ("Importing…", "Nothing to import…", "Not imported: only shared files (content://)…") are gone with the Phase-1 code; they were not UI-SPEC copy.
2. **02-06 refusal wording ("too large" reads wrong for the 51st file):** not settled here, on purpose. This plan does not own refusal copy: the lines live in the shared Importer (02-06) and the UI-SPEC, and a distinct line would add an eighth `RefuseReason` to the C-11 contract on both platforms. Android's files past the cap use the existing TOO_LARGE reason, the same as the Importer's own cap. Recorded as an operator decision in WINDOWS #19, with a proposed line ("Only 50 files can be imported at once. Import this one again.") and a second copy issue found here: a refused file with no name (own-app or file:// URI) is listed as "Imported recording", the `sanitiseTitle` default.

## Known Stubs

- UI-SPEC import snackbar row "In progress: Importing {n} files…" is not built by any plan (`importMessage` has no in-progress case). A long share or SAF import shows nothing until its result. Recorded in WINDOWS #20. Out of this plan's files; it needs an owner.

## Threat Flags

None beyond the plan's threat model: the new surfaces (SEND_MULTIPLE filter, SAF results) are covered by T-02-14-1..4, and the mitigations are in place (classify, the 50 cap plus the importer's 2 GiB cap, names only in `ImportSource.displayName`).

## Issues Encountered

None blocking. Device evidence (a real share, consent-held share, fold/unfold, SAF listing Google Drive) needs the operator's Fold and belongs to 02-18; it was not attempted.

## Next Phase Readiness

- SYNC-04 stays Pending in REQUIREMENTS.md: 02-11, 02-12, 02-15, 02-17 and 02-18 also list it and are open.
- Ready for 02-15 (Drive auth). 02-17 can call `library.import(sources, refused)` for Drive refusals.

## Self-Check: PASSED

- FOUND: androidApp/src/main/kotlin/com/markxailabs/markora/importer/AndroidImport.kt
- FOUND: androidApp/src/test/kotlin/com/markxailabs/markora/importer/AndroidImportTest.kt
- FOUND commits: fb64736, 3174e9a, 1319a40, 460f348, ad4b749 (`git rev-list --count 7544808..HEAD` = 5 before this SUMMARY)
