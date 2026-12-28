---
phase: "02"
slug: "vault-and-import"
audited: "2026-12-28"
verdict: OPEN_THREATS
status: open_threats
# threats_open = OPEN threats at or above workflow.security_block_on severity (the blocking gate)
threats_total: 104
threats_closed: 102
threats_open: 1
threats_open_nonblocking: 1
asvs_level: 1
block_on: high
---

# Phase 02 — Security

> Per-phase security contract: threat register, accepted risks, and audit trail.
> Audited against main `9aeb815` (PR #3). HEAD `8a43746` adds docs only; its code is identical.

---

## Trust Boundaries

| Boundary | Description |
|----------|-------------|
| Plaud MCP server → app | untrusted JSON, SSE and tool errors; the reply carries a presigned URL |
| S3 → vault | untrusted audio bytes fetched through a short-lived URL |
| browser → loopback listener (Mac) | any local process can reach 127.0.0.1 during a sign-in |
| other apps → custom-scheme redirect (Android) | any app can send a forged callback intent |
| other apps → share intent / SAF (Android) | untrusted URI, MIME type and display name |
| dropped files, watched folder (Mac) → importer | untrusted paths, symlinks and bytes |
| Google Drive → importer | `drive.file` only; bytes checked against Drive's MD5 |
| app → Deepgram / Anthropic | key test only: a constant GET, response body unread |
| app → Keychain / Keystore | the only place tokens and keys rest |
| app → log, screen, database | no secret, URL, title or id may cross into a log |
| device → evidence file → public repository | counts, statuses and enum words only |
| branch → main | the merge freezes Room schema v1 |

No boundary leads to a MarkX server. The only hosts allowed are mcp.plaud.ai, *.amazonaws.com, api.deepgram.com, api.anthropic.com, oauth2.googleapis.com, accounts.google.com and www.googleapis.com (HttpClients.kt:65-72). `HttpClient(` is built in one file only (HttpGuardTest `onlyHttpClientsBuildsAnHttpClient`). Phase 2 has no call that uploads audio or transcripts: the POSTs are MCP calls, OAuth register/token/revoke, and one Drive folder create.

---

## Threat Register

Paths: JC = shared/src/jvmCommonMain/kotlin/com/markxailabs/markora · CM = shared/src/commonMain/kotlin/com/markxailabs/markora · DM = desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop · AM = androidApp/src/main/kotlin/com/markxailabs/markora · MF = androidApp/src/main/AndroidManifest.xml · EV = evidence/raw.
Category: S spoofing, T tampering, R repudiation, I information disclosure, D denial of service, E elevation.
Enforced by: (L) run by the auditor on 2026-12-28 · (C) CI on identical code · (D) recorded device run.

| Threat ID | Cat. | Component | Severity | Disposition | Mitigation found at | Enforced by | Status |
|---|---|---|---|---|---|---|---|
| T-02-01-1 | I | DownloadJob / Room | high | mitigate | JC/plaud/PlaudMcpClient.kt:118,512-517; JC/vault/DownloadJob.kt:64-81,171-174 | TracerE2ETest noUrlPersisted (L) | CLOSED |
| T-02-01-2 | I | HttpClients | high | mitigate | JC/net/HttpClients.kt:35,60-76 | TracerE2ETest audiences, HttpGuardTest (L) | CLOSED |
| T-02-01-3 | T | VaultStore.commit | high | mitigate | JC/vault/VaultStore.kt:108-130; VaultVerify.kt:39-61; DownloadJob.kt:139-164 | VaultCrashTest (L) | CLOSED |
| T-02-01-4 | D | PlaudMcpClient | medium | mitigate | PlaudMcpClient.kt:310-316,329-333 | PlaudMcpClientTest oversized (C) | CLOSED |
| T-02-01-5 | T | schema | medium | mitigate | shared/build.gradle.kts:109-111; scripts/schema-freeze-check.sh:14-28; ci.yml:72 | freeze check (L, C) | CLOSED |
| T-02-02-1 | T | Glyphs.kt provenance | low | mitigate | THIRD_PARTY.md:16 (source, commit, Apache-2.0); build.gradle.kts:21-24,37 | licenceHeaderScan (C) | CLOSED |
| T-02-02-2 | R | state shown by hue only | medium | mitigate | CM/ui/VaultStateBadge.kt:19-45,53-70 | VaultStateBadgeUiTest (C) | CLOSED |
| T-02-03-1 | S | callback handling | high | mitigate | JC/plaud/PlaudOAuth.kt:84-99,106-118 | OAuthPkceFlowTest (L) | CLOSED |
| T-02-03-2 | D | refresh race | high | mitigate | JC/plaud/PlaudTokenManager.kt:42,49-53,66-69,136,166-174 | PlaudTokenManagerTest singleFlight, persistBeforeUse, replayGoesRed (L) | CLOSED |
| T-02-03-3 | I | logs / exceptions | high | mitigate | PlaudOAuth.kt:47,59; PlaudTokenManager.kt:243-254 | PlaudTokenManagerTest noTokenInLogs (L) | CLOSED |
| T-02-03-4 | R | silent auth loss | medium | mitigate | PlaudTokenManager.kt:75-79,176-181,226-231; JC/app/SettingsController.kt:136-149 | AppGraphE2ETest authLossIsVisible (C) | CLOSED |
| T-02-03-5 | E | revoke without secret | low | accept | 02-03-PLAN.md:190; grant removed regardless, PlaudTokenManager.kt:85-93 | PlaudTokenManagerTest disconnect (L) | CLOSED (accepted) |
| T-02-04-1 | T | deletion path in code | high | mitigate | scripts/no-delete-scan.sh:39-91,108-144; build.gradle.kts:27-37; JC/db/VaultDbFactory.kt:25-42; HttpClients.kt:63 | scan, NoDeleteTriggerTest (L); red CI run 51559233121 | CLOSED |
| T-02-04-2 | T | falsely safe recording | high | mitigate | VaultVerify.kt:39-88; VaultStore.kt:108-130 | VaultCrashTest (L) | CLOSED |
| T-02-04-3 | D | disk full / URL loops | medium | mitigate | DownloadJob.kt:76-77,260-262,285-291; JobRunner.kt:54-59,93-98,143-148 | DownloadJobTest diskFull, urlExpired, backoffCap (C) | CLOSED |
| T-02-04-4 | I | presigned URL in DB / logs | high | mitigate | DownloadJob.kt:171-174,223-225; JobRunner.kt:118-129 | DownloadJobTest errorPathsLogNoUrl (C); PlaudGetFileTest (L) | CLOSED |
| T-02-04-5 | R | auth loss during downloads | medium | mitigate | DownloadJob.kt:186 | DownloadJobTest authLost (C) | CLOSED |
| T-02-05-1 | D | AudioToolboxDecoder | medium | mitigate | DM/player/AudioToolboxDecoder.kt:108-110; DesktopDecodeCheck.kt:28-33; DesktopPlayer.kt:120-121,299-300 | DesktopPlayerPlaybackTest, MalformedOpusTest (C) | CLOSED |
| T-02-05-2 | R | macOS tests silently skipped | high | mitigate | PARTIAL: MacOnly.kt:12-15 works for tests that only call it. DesktopPlayerPlaybackTest.kt:243,276 skip by `assumeTrue` despite REQUIRE_MACOS_AUDIO=1; no `<skipped` check in .github, scripts or tools | none for those two tests | **OPEN (blocking)** |
| T-02-05-3 | T | supply chain | low | mitigate | desktopApp/build.gradle.kts:135-146; ffmpeg in CI only, ci.yml:66-69,117-120 | licensee (C) | CLOSED |
| T-02-06-1 | T | path traversal via name | high | mitigate | JC/importer/Importer.kt:115-132,242; VaultStore.kt:88-98,223-224 | ImporterTest hostileNames (C) | CLOSED |
| T-02-06-2 | D | huge streams, big batches | medium | mitigate | Importer.kt:149-153,226,241,409-410; AudioSniffer.kt:25,37 | ImporterTest (C) | CLOSED |
| T-02-06-3 | T | crafted media | medium | mitigate | Importer.kt:251-262 | ImporterTest (C) | CLOSED |
| T-02-06-4 | I | file names in logs | medium | mitigate | Importer.kt:45,57,277,390-397 | ImporterTest hostileNames (C) | CLOSED |
| T-02-07-1 | I | provider body echoing key | high | mitigate | JC/settings/KeyTestClient.kt:31-41 | KeyTestClientTest bodyEchoIgnored (L) | CLOSED |
| T-02-07-2 | E | key test drifting to billable | high | mitigate | KeyTestClient.kt:33,56-63 | pinnedDeepgram, pinnedAnthropic (L) | CLOSED |
| T-02-07-3 | I | key in logs / UI / DB | high | mitigate | SecretStore.kt:23-27; ProviderKeys.kt:51-57,81; KeyTestClient.kt:45-48 | PrivacyLogTest (L) | CLOSED |
| T-02-07-4 | S | key to a wrong host | medium | mitigate | HttpClients.kt:35,69 | KeyTestClientTest noOtherHost (L) | CLOSED |
| T-02-08-1 | I | controller state / rows | medium | mitigate | JC/app/LibraryController.kt:447-471; CM/db/RecordingDao.kt:201-203 | ToStringPrivacyTest, fullGraphSweep (L) | CLOSED |
| T-02-08-2 | E | hosts reaching engines | low | mitigate | shared/build.gradle.kts:79-82; JC/app/AppGraph.kt:241-243 | HostApiTest x2 (C) | CLOSED |
| T-02-08-3 | T | concurrent wakes | medium | mitigate | AppGraph.kt:111-140; JC/sync/SyncEngine.kt:54-82 | AppGraphE2ETest concurrentWakesCoalesce (C) | CLOSED |
| T-02-08-4 | I | path / name in UI | low | mitigate | CM/ui/detail/RecordingDetail.kt:117-118,380 (format, size, 12-hex prefix) | code only | CLOSED |
| T-02-09-1 | D | MediaCodec | medium | mitigate | AM/importer/AndroidDecodeCheck.kt:104-109,118-121; Importer.kt:256-262 | AndroidDecodeCheckTest (D) | CLOSED |
| T-02-09-2 | E | exported media service | low | accept | 02-09-PLAN.md:142; MF:54-60 | n/a | CLOSED (accepted) |
| T-02-09-3 | D | playback stops on fold | medium | mitigate | AM/player/PlaybackService.kt:73-96; MF:25 | PlaybackServiceTest survivesActivityRecreation (D) | CLOSED |
| T-02-10-1 | R | empty or truncated list | high | mitigate | JC/sync/SyncGuards.kt:24-48; SyncEngine.kt:124-135,142-161; RecordingDao.kt:109-118 | SyncGuardTest (L) | CLOSED |
| T-02-10-2 | T | API drift parsed as empty | high | mitigate | PlaudMcpClient.kt:82-127,171-179,246-249 (deviation 1) | PlaudListFilesTest requiredFieldsFailLoudly (L) | CLOSED |
| T-02-10-3 | D | oversized replies | medium | mitigate | PlaudMcpClient.kt:329-333; PlaudConstants.kt:26 | PlaudMcpClientTest oversized (C) | CLOSED |
| T-02-10-4 | S | different account mixed in | medium | mitigate | SyncEngine.kt:94-101; AppGraph.kt:194-203 | SyncGuardTest differentAccount (L) | CLOSED |
| T-02-10-5 | I | raw bodies in banners | medium | mitigate | CM/ui/alerts/AlertBanners.kt:56-101 | SyncBannerUiTest noRawBody (C) | CLOSED |
| T-02-11-1 | S | loopback callback | high | mitigate | DM LoopbackAuthBrowser.kt:41-44,70-83,101-102,123-132 | LoopbackAuthBrowserTest (C) | CLOSED |
| T-02-11-2 | I | secrets on disk / logs (Mac) | high | mitigate | DM KeychainSecretStore.kt:30-101; tools/secret-shape-count.sh:35-54 | EV/sc5-secrets-mac.md (files 2 and 9, hits 0) | CLOSED |
| T-02-11-3 | T | two processes, one vault | high | mitigate | DM MacChrome.kt:44-76; Main.kt:77-82 | MacChromeTest singleInstance (C) | CLOSED |
| T-02-11-4 | T | symlink / directory drops | medium | mitigate | MacChrome.kt:85-101; DropImport.kt:11-15 | droppedPathsOnly, skippedDropsAreRefusals (C) | CLOSED |
| T-02-11-5 | E | Keychain ACL, ad hoc signing | low | accept | 02-11-PLAN.md:203 | n/a | CLOSED (accepted) |
| T-02-12-1 | S | forged oauth intent | high | mitigate | AM/MainActivity.kt:175-202,308-313; PlaudOAuth.kt:106-118 | HostGatesTest, CustomTabsAuthBrowserTest (C); OAuthPkceFlowTest wrongState (L) | CLOSED |
| T-02-12-2 | I | backup / transfer | high | mitigate | MF:16-17; res/xml/data_extraction_rules.xml:6-29 | BackupRulesTest, ManifestContractTest backupOff (C) | CLOSED |
| T-02-12-3 | I | secrets at rest (Android) | high | mitigate | AM/secrets/KeystoreSecretStore.kt:44,98-107,119-153 | KeystoreSecretStoreTest (D); EV/sc5-secrets-fold.md (files 3 and 17, hits 0) | CLOSED |
| T-02-12-4 | D | test uninstall wiping vault | high | mitigate | procedure: device suites recorded through `am instrument`, EV/sc1-fold.md:18,67,91,115,139; MF:18 hasFragileUserData | no automatic guard (recommendation 1) | CLOSED |
| T-02-12-5 | R | silent auth loss | medium | mitigate | AM AndroidAlertNotifier.kt:26-46; SettingsController.kt:136-149 | authLossIsVisible, notificationsPermission (C) | CLOSED |
| T-02-13-1 | T | sync overwriting user data | medium | mitigate | RecordingDao.kt:18-39,124-134; SyncEngine.kt:232-245 | FolderOpsTest userMoveSurvivesSync (replaced moveWinsOverSync), renameRecording (C) | CLOSED |
| T-02-13-2 | D | folder delete losing audio | high | mitigate | CM/db/FolderDao.kt:57-77; LibraryController.kt:288-303 | FolderOpsTest softDeleteAndUndo (C) | CLOSED |
| T-02-13-3 | I | titles in logs | low | mitigate | FolderDao.kt:82-83; no title or name in any log call | PrivacyLogTest (L) | CLOSED |
| T-02-14-1 | E | own-provider URI | high | mitigate | AM/importer/AndroidImport.kt:30-43 (own package or provider refused, `user@` stripped) | AndroidImportTest ownFileProviderRefused, ownProviderByPackage, ownProviderBehindAUserIdRefused (C) | CLOSED |
| T-02-14-2 | T | file:// and http URIs | medium | mitigate | AndroidImport.kt:32; AM/ImportCopier.kt:9 | fileRefused, httpRefused (C) | CLOSED |
| T-02-14-3 | D | huge share batches | medium | mitigate | AndroidImport.kt:19-20,45-54; MainActivity.kt:64-66,236-253 | capAt50 (C) | CLOSED |
| T-02-14-4 | I | display names | medium | mitigate | AndroidImport.kt:56-99; Importer.kt:45,115-132 | ImporterTest hostileNames (C); PrivacyLogTest (L) | CLOSED |
| T-02-15-1 | E | Drive scope creep | high | mitigate | CM/drive/DriveAuth.kt:5-6; JC/drive/LoopbackDriveAuth.kt:136-139,166,188; AndroidDriveAuth.kt:43-44,187-201,226-235; no-delete-scan.sh:87 | LoopbackDriveAuthTest scopeMissing (L) | CLOSED |
| T-02-15-2 | T | Drive writes | high | mitigate | JC/drive/DriveClient.kt:63 (one folder create),80,110,129 (GET); HttpClients.kt:63,77-90 | DriveClientTest onlyAllowedMethods, HttpGuardTest driveTrashIsRefused (L) | CLOSED |
| T-02-15-3 | I | client secret / tokens | high | mitigate | desktopApp/build.gradle.kts:18-51; .gitignore:31; LoopbackDriveAuth.kt:39,274-279 | LoopbackDriveAuthTest noTokenInLogs (L); gitleaks (C) | CLOSED |
| T-02-15-4 | S | forged loopback callback | medium | mitigate | LoopbackDriveAuth.kt:109-119,253-265 | wrongStateRejected, connectPkce (L) | CLOSED |
| T-02-15-5 | R | 7-day token expiry | medium | mitigate | ABSENT: consent screen still in Testing (WINDOWS #30 open; 02-15-SUMMARY.md:114-118). Compensating: LoopbackDriveAuth.kt:205-206 shows the lost grant | operator action | **OPEN (non-blocking)** |
| T-02-16-1 | I | per-item comparison | high | mitigate | EV/sc1-mac.md and sc1-fold.md hold totals and enum words only; tools/evidence.sh:36-40 | privacy scan 0 hits (L, C) | CLOSED |
| T-02-16-2 | R | typed counts | medium | mitigate | totals are grepped app FACT lines, sc1-mac.md:216-228, sc1-fold.md:231-241; app_total marked ATTESTED | evidence-block.sh self-test (L, C) | CLOSED |
| T-02-16-3 | T | CI coverage without the probe | low | accept | 02-16-PLAN.md:125; the three named test classes exist | (C) | CLOSED (accepted) |
| T-02-17-1 | T | corrupted Drive bytes | high | mitigate | Importer.kt:264-273; JC/drive/DriveInbox.kt:225-237; VaultVerify.kt:53-59 | DriveInboxTest md5Mismatch (L) | CLOSED |
| T-02-17-2 | T | writes to the user's Drive | high | mitigate | as T-02-15-2; DriveInbox issues no create | onlyGetsAndOneCreate (L) | CLOSED |
| T-02-17-3 | I | Drive names / ids in logs | medium | mitigate | DriveClient.kt:35-37,42; DriveInbox.kt:100,189,213 | noNamesInLogs x2 (L) | CLOSED |
| T-02-17-4 | I | Google token at rest | medium | mitigate | AndroidDriveAuth.kt:108-120,148-163 (a boolean only) | code only | CLOSED |
| T-02-17-5 | D | re-import every wake | low | mitigate | DriveInbox.kt:141-143,159-171 | noReimport, watchedLocalFolder (L) | CLOSED |
| T-02-18-1 | I | device evidence | high | mitigate | evidence.sh:36-40; no image or database file tracked | privacy scan 0 hits, 490 revs (L, C) | CLOSED |
| T-02-18-2 | R | unproven no-delete gate | high | mitigate | EV/sc3-red-proof.md:10-24: build failed at `:noDeleteScan` only | run 51559233121 confirmed on GitHub; PR #4 closed unmerged | CLOSED |
| T-02-18-3 | T | force-push / hook bypass | high | mitigate | pre-commit and pre-push installed; core.hooksPath unset; no bypass or masking in CI or scripts; recorded heads are ancestors of main | (L) | CLOSED |
| T-02-18-4 | R | typed verdicts | high | mitigate | tools/evidence-block.sh; every success-criterion count is tool-captured (record gaps below) | test_evidence_tools.py (L, C) | CLOSED |
| T-02-18-5 | T | green gate, red head | high | mitigate | EV/ci-run.md:22: success on 928eee8, the second parent of the merge | confirmed on GitHub | CLOSED |
| T-02-19-1 | T | later edits to schema v1 | high | mitigate | schema-freeze-check.sh:14-28; ci.yml:72; EV/schema-freeze.md:10-12 exit 1 | (L, C) | CLOSED |
| T-02-19-2 | D | merging a red head | high | mitigate | PR run green on 928eee8 before the merge; main run 52302102525 green on attempt 2 (deviation 2) | confirmed on GitHub | CLOSED |
| T-02-19-3 | R | merge without a decision | medium | mitigate | 02-19-PLAN.md:56 blocking-human; 02-19-SUMMARY.md:20 records the operator's choice | record only | CLOSED |
| T-02-20-1 | I | state / prefs / DB / logs | high | mitigate | AppLog.kt; masked toStrings as T-02-08-1 | PrivacyLogTest fullGraphSweep (L) | CLOSED |
| T-02-20-2 | R | silent auth loss | high | mitigate | SettingsController.kt:136-149 | authLossIsVisible (C) | CLOSED |
| T-02-20-3 | T | evidence gates | high | mitigate | tools/evidence-block.sh; tools/secret-shape-count.sh; ci.yml:49 | self-test (L, C) | CLOSED |
| T-02-20-4 | I | secret-count output | medium | mitigate | secret-shape-count.sh:35-54 | self-test count_shapes (L, C) | CLOSED |
| T-02-20-5 | T | disconnect | medium | mitigate | PlaudTokenManager.kt:81-93; SettingsController.kt:178-192 | disconnectKeepsRecordings (C) | CLOSED |
| T-02-21-1 | T | SyncEngine folder step | high | mitigate | SyncEngine.kt:219-252, no folder write | SyncFoldersTest legacyPlaudFolderKept (L) | CLOSED |
| T-02-21-2 | D | server without list_folder | high | mitigate | `list_folder` absent from main sources | missingFolderToolIsNotAnError (L) | CLOSED |
| T-02-21-3 | I | reshaped-server probe | medium | mitigate | probe removed; PlaudMcpClient.kt:240-243,416-453 | PlaudMcpClientTest shapeKeys, codelessToolErrorReplay (C) | CLOSED |
| T-02-21-4 | T | DAO surface | medium | mitigate | no `DELETE FROM` or `@Delete` in the db package | no-delete scan (L, C) | CLOSED |
| T-02-21-5 | E | tool enum | low | mitigate | CM/plaud/PlaudConstants.kt:36-42 | plaudToolEnumIsReadOnly (L); readOnlyEnum (C) | CLOSED |
| T-02-22-1 | I | presigned_url | high | mitigate | PlaudSource.kt:62; DownloadJob.kt:171-174; HttpClients.kt:74-76 | presignedUrlNeverLeaks (L) | CLOSED |
| T-02-22-2 | T | get_file id | high | mitigate | PlaudMcpClient.kt:172 | getFileIdEcho (L) | CLOSED |
| T-02-22-3 | T | non-audio body | high | mitigate | VaultVerify.kt:63-68; DownloadJob.kt:121-133 | zipBodyIsNeverCommitted (L) | CLOSED |
| T-02-22-4 | D | duration semantics | high | mitigate | VaultVerify.kt:80-105 | PlaudGetFileTest duration cases (L) | CLOSED |
| T-02-22-5 | R | silent wrong unit | medium | mitigate | DownloadJob.kt:108-125; both devices recorded `ms` | EV/sc1-mac.md, sc1-fold.md | CLOSED |
| T-02-22-6 | S | presigned host | low | accept | 02-22-PLAN.md:204; HttpClients.kt:67-68 | HttpGuardTest ipLiteralAndLoopbackS3HostsAreRefused (L) | CLOSED (accepted) |
| T-02-23-1 | D | end-of-list rule | critical | mitigate | PlaudMcpClient.kt:91-93,124 (echoed page_size) | clampedPageSizeStillPagesToTheEnd (L); mutation record 02-23-SUMMARY.md:123-127 | CLOSED |
| T-02-23-2 | T | page overflow / echo | high | mitigate | PlaudMcpClient.kt:88-93 | pageOverflowIsApiChanged, pageEchoMismatch (L) | CLOSED |
| T-02-23-3 | D | endless list | high | mitigate | SyncEngine.kt:125-136; PlaudConstants.kt:25 | pageRepeatIsApiChanged, pageCapIsIncomplete (L) | CLOSED |
| T-02-23-4 | T | offset paging | medium | accept | 02-23-PLAN.md:187 | twoMissRule, duplicatesAcrossPagesCountOnce (L) | CLOSED (accepted) |
| T-02-23-5 | T | time parsing | high | mitigate | PlaudMcpClient.kt:105-114,131-152 | timeFormatsParsedOrRefused (L) | CLOSED |
| T-02-23-6 | I | page-1 facts | medium | mitigate | PlaudMcpClient.kt:82-86,121,455-487 | page1FactsCarryNoValue (L) | CLOSED |
| T-02-23-7 | I | presigned_url in list items | high | mitigate | PlaudMcpClient.kt:118,512-517 | noUrlPersisted, listFilesLiveShapeSyncs (L) | CLOSED |
| T-02-23-8 | T | legacy PLAUD rows | medium | mitigate | SyncEngine.kt:225-245; no-delete triggers; count record EV/sc1-fold.md:3-12 (record gaps below) | SyncGuardTest twoMissRule, NoDeleteTriggerTest (L) | CLOSED |
| T-02-24-1 | E | PlaudTool enum | low | mitigate | PlaudConstants.kt:36-42; no-delete-scan.sh:88 | plaudToolEnumIsReadOnly (L) | CLOSED |
| T-02-24-2 | R | WINDOWS ledger | low | mitigate | .planning/WINDOWS.md #39 fixed; #35 and #38 closed after the live run; #41 open | ledger read | CLOSED |

---

## Open Threats

### T-02-05-2 — macOS tests can still skip silently (high, blocking)

Contract T-19: "macOS audio tests cannot silently skip".

- **Holds:** `requireMacOs()` fails off macOS when REQUIRE_MACOS_AUDIO=1, and CI sets it (ci.yml:122).
- **Does not hold:** commit 2664413 (2026-12-24, after plan 02-05's gate) added `theRealAudioLinePlaysPausesAndEnds` and `theRealAudioLineReportsItsQueue`. Both call `requireMacOs()` and then `assumeTrue("no audio output device on this machine", …)` at DesktopPlayerPlaybackTest.kt:243 and :276. That skips even with the variable set.
- **Not caught:** the declared `<skipped` check exists only in 02-05-PLAN.md:145, a one-time gate. CI has no such check, and the desktop-macos job uploads no test results.
- **Not registered:** the commit message says the tests may skip on the hosted runner. No plan, review, contract or WINDOWS row records it.
- **Did they run in CI?** MEASUREMENT UNAVAILABLE — needs the desktop-macos job's test-result XML.

Impact is test assurance for real Mac audio output. It opens no path to data loss or disclosure. A pure presence check of `requireMacOs()` would pass; the row is open because the control does not cover these two tests.

Fix: make both checks fail when REQUIRE_MACOS_AUDIO=1, and add a `<skipped` check on `desktopApp/build/test-results/jvmTest` after ci.yml:122. If the hosted runner has no output device, record the two tests as an accepted risk and pin the allowed skip count.

### T-02-15-5 — Drive sign-in expires every 7 days (medium, non-blocking)

The declared mitigation is an OAuth consent screen "In production". It is still in Testing because publishing needs a homepage and a privacy-policy URL (WINDOWS #30). Only `drive.file` is requested, and a lapsed grant is shown as "Reconnect Google Drive", so the loss is visible.

---

## Accepted Risks Log

| Risk ID | Threat Ref | Rationale | Accepted By | Date |
|---------|------------|-----------|-------------|------|
| AR-02-1 | T-02-03-5 | A public client may be refused at revoke; the local grant is removed regardless | plan 02-03 | plan time |
| AR-02-2 | T-02-09-2 | The exported Media3 session offers transport controls only, no file access | plan 02-09 | plan time |
| AR-02-3 | T-02-11-5 | Ad hoc signing: a rebuild may prompt for Keychain access; Developer ID is parked | plan 02-11 | plan time |
| AR-02-4 | T-02-16-3 | The Python probe is retired; three Kotlin test classes cover the protocol | plan 02-16 | plan time |
| AR-02-5 | T-02-22-6 | Any *.amazonaws.com host is allowed; HTTPS only, IP literals and loopback refused | plan 02-22 | plan time |
| AR-02-6 | T-02-23-4 | An item can shift past a page once; the two-miss rule keeps it | plan 02-23 | plan time |

Carried from phase 1, still pending the operator: AR-01 (T-05-03, the $5 Anthropic workspace limit), ratification of the T-03-SC checkpoint, and confirmation that the T-13-01 run-1 key is disabled.

## Deviations (counted closed)

1. **T-02-10-2:** the `schema_version` check is gone because `list_files` carries no such field. Strict required fields replace it (02-CONTRACTS C-06).
2. **T-02-19-2:** the main push run was green on attempt 2. Attempt 1 failed `DriveInboxTest.aDownloadThatBreaksMidBodyIsRetried`, observed but not diagnosed in 02-19-SUMMARY.md. Drive's MD5 check still stops bad bytes from being stored.

## Unregistered Flags (warnings, not blockers)

- **UF-1, sign-in URL in process arguments (Mac).** `openInChromeFirst` (DesktopPlatform.kt:107-121, added 2026-12-07) runs `open -a "Google Chrome" <url>`. The URL carries the OAuth `state` and PKCE challenge, so local processes may briefly see them. The PKCE verifier is not exposed. Not in the register, the review or WINDOWS.

The SUMMARY `## Threat Flags` sections report nothing beyond the register; 02-15 reports T-02-15-5.

## Record gaps and recommendations

1. **T-02-12-4** has no automatic guard. A Gradle check that refuses `connectedDebugAndroidTest` would replace the written rule.
2. **T-02-23-8:** `FACT PLAUD legacy_rows: none` came from `printf`. 02-12-PLAN.md:166 allows that when no database exists, but the check that none existed was not captured, and the line has no (ATTESTED) mark.
3. **T-02-18-4:** the attested tray line (sc1-mac.md:215) is missing from the README's ATTESTED list, which claims to be complete.
4. **Drive guard:** HttpClients.kt:77-90 refuses DELETE and trash, not other POST or PATCH calls. GET-only rests on DriveClient and its tests.
5. **Leftover branch:** `redproof/no-delete-02` (the planted delete) still exists on the remote; PR #4 is closed.

---

## Audit evidence (gsd-security-auditor, 2026-12-28)

Run live, read-only:

- `scripts/no-delete-scan.sh`: ok, 11 allowed hits, 0 pending; its self-test passed.
- `scripts/privacy-scan.sh`: hits=0 revs=490.
- `scripts/schema-freeze-check.sh`: ok, 1 frozen file. The evidence-tool and ignore-rule self-tests passed.
- `:shared:jvmTest`, 16 classes: 131 tests, 0 failed, 0 skipped, counted from the result XML.
- GitHub: runs 52302102525 (success, attempt 2), 52300541157 (success) and 51559233121 (failure, red proof) match the evidence files.

Not run by the auditor: Android unit tests, UI tests, macOS player tests and device suites. Those rows rest on CI for identical code and on the recorded device runs (19 tests OK).

---

## Security Audit Trail

| Audit Date | Threats Total | Closed | Open | Run By |
|------------|---------------|--------|------|--------|
| 2026-12-28 | 104 | 102 | 2 (1 high blocking, 1 medium non-blocking) | gsd-security-auditor (opus) |

---

## Sign-Off

- [x] All threats have a disposition (mitigate / accept / transfer)
- [x] Accepted risks documented in Accepted Risks Log
- [ ] `threats_open: 0` confirmed (T-02-05-2 open)
- [ ] `status: verified` set in frontmatter

**Approval:** pending. Fix or accept T-02-05-2, then re-run /gsd-secure-phase.
