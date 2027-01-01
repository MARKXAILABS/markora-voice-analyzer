---
phase: "03"
slug: "transcription"
audited: "2027-01-01"
head: 96196f5
status: draft
# threats_open = OPEN threats at or above workflow.security_block_on severity (the blocking gate)
threats_total: 131
threats_closed: 121
threats_accepted: 4
threats_pending: 6
threats_open: 0
threats_open_nonblocking: 0
asvs_level: 1
block_on: high
created: "2027-01-01"
---

# Phase 03: Security

> Threat register, accepted risks and audit trail of the transcription phase.
> Checked by two auditors on Opus, none an author of the code, against `71def61`; the rows of the review's fixes were checked again at the head above. `status: draft` because 6 threats can only be closed by the session on the real Mac and Fold (03-24) and by the merge (03-25).

---

## Trust Boundaries

| Boundary | Description |
|---|---|
| app → Deepgram | whole recordings and the key leave the device; nothing else does |
| Deepgram → app | an untrusted answer, or none: parsed, bounded, and never logged |
| user's credit → requests | every live send is a row that the ledger and the triggers judge first |
| other Android apps → share intent | an untrusted file, and since this phase a possible cost |
| typed text, names and Find → database | bound parameters only |
| key → Keychain / Keystore | the only place it rests; the proof runner has an item of its own |
| app → log, screen, clipboard | no text, name, title, id or key crosses into a log |
| real library → proof tools → public repository | counts, lengths and fixed words only |
| branch → main | the merge freezes schema v2 |

---

## Threat Register

Short paths: CM = `shared/src/commonMain/kotlin/com/markxailabs/markora/`, JC = `shared/src/jvmCommonMain/…/markora/`, AM = `androidApp/src/main/…/markora/`, DM = `desktopApp/src/jvmMain/…/markora/desktop/`, DT = `desktopApp/src/jvmTest/…/markora/desktop/transcribe/`. Line numbers are those of `71def61` unless a row names a later commit.
Category: S spoofing, T tampering, R repudiation, I information disclosure, D denial of service (here mostly the user's credit), E elevation of privilege. The declared mitigation, word for word, stands in the plan that the id names (T-03-**05**-3 is plan 03-05).

| Threat ID | Cat. | Severity | Disposition | Mitigation found at | Negative test | Finding | Status |
|---|---|---|---|---|---|---|---|
| T-03-01-1 | T | high | mitigate | CM`db/VaultDatabase.kt:27`; `.github/workflows/ci.yml:71-72` | MigrationTest.generatedMigrationOnlyCreates:120, v1RowsSurviveTo2:80 | The phase's diff adds only `2.json`; `1.json` is untouched and CI refuses a change to it. | CLOSED |
| T-03-01-2 | R | high | mitigate | CM`db/ProviderRequestDao.kt:48-52` | TranscriptRunTest.answerAndDoneTogether:112 | The answer and DONE are one UPDATE, and the case fails that UPDATE and finds neither. | CLOSED |
| T-03-01-3 | D | medium | mitigate | CM`db/JobDao.kt:113,125,134,179` | LaneKindsTest.fullDiskHoldBelongsToItsLane:101 and three more | All four statements take `kinds`; each has its case. | CLOSED |
| T-03-01-SC | T | high | mitigate | `git diff origin/main...HEAD`: nothing in `gradle/`, the settings or the Android build file | none possible by name | The build files that changed (desktop, shared) add two tasks and one output folder, no dependency; here the diff is the proof, and no test would notice a package added later. | CLOSED |
| T-03-02-1 | D | high | mitigate | JC`db/VaultDbFactory.kt:49-68` | ProviderRequestTriggerTest (matrix), ProviderRequestOpenTest.oneWayIn:60 | Both money triggers refuse the insert itself, and every live send is an insert that they see. | CLOSED |
| T-03-02-2 | T | high | mitigate | JC`db/VaultDbFactory.kt:82-94` | NoDeleteTriggerTest.paidAnswerNeverChanges:100, editIsImmutable:134, machineTextKeptOnce:156 | Each forbidden UPDATE is tried and refused. | CLOSED |
| T-03-02-3 | R | medium | mitigate | JC`db/VaultDbFactory.kt:70-80` | NoDeleteTriggerTest.noNewTableLosesARow:80 | A delete on each of the six tables is tried, on a new and on a migrated database, and the set of triggers is compared exactly. | CLOSED |
| T-03-02-4 | I | medium | mitigate | CM`db/TranscriptEntities.kt:36,59,97,117,142,165` | ToStringPrivacyTest.transcriptTypesPrintNoContent:78 | No text, name or answer is printed; row and recording ids are, by design, so the log rule rests on `transcriptionSweep`. | CLOSED |
| T-03-02-5 | I | high | mitigate | `tools/privacy-files.sh:1-53`; `.github/workflows/ci.yml:38-41`; `.pre-commit-config.yaml` (pre-push) | `scripts/test_privacy_scan.py`: changed_files_see_untracked, _see_committed, _use_the_same_patterns, _refuse_without_patterns, _refuse_without_files | The tool, its self-test and the full scan all run in CI; the three evidence files that 03-24 still has to write go through the same scans. | CLOSED |
| T-03-02-6 | D | medium | mitigate | JC`db/VaultDbFactory.kt:50,60` (`NEW.state = 'UPLOADING'`) | ProviderRequestTriggerTest.restoredLateAnswerAccepted:200, liveSendAfterRestoreRefused, resendOfAResend, unlinkedBesideATimeout, secondChildOfOneRow | Finished history comes in, and a live send after it is still refused. | CLOSED |
| T-03-05-1 | I | high | mitigate | DT`ProofRunner.kt:83-84,178-200`; DM`KeychainSecretStore.kt:28-97`; `tools/proof/detach.py:109` | SpendLedgerTest.keyModeSaysOneWord:199 | Without a terminal nothing is read or stored, the Keychain is reached through the system library and not through a command (so nothing is in the process list), and neither the runner nor the app reads an environment variable; `key` with an argument is refused by the same line as `usage` with one, which BillingProbeTest.modesTakeTheirArguments tries, but has no case of its own. | CLOSED |
| T-03-05-2 | D | high | mitigate | DT`SpendLedger.kt:36-58` | SpendLedgerTest.refusesPastStop:66, stopCountsFromUploadLength, lineBeforeRequest, corruptLineStops, twoWritersOneLedger, aRunAsksTheLedgerFirst | The line is written before the request, and a broken or full ledger allows nothing. | CLOSED |
| T-03-05-3 | I | high | mitigate | `JC/transcribe/TranscribeRequests.kt:36-55`; `tools/evidence.sh`, the scan before the file is touched, with a bare key of 40 hex characters since `acc0cca`; `tools/privacy-files.sh`; `.github/workflows/ci.yml:50` | TranscribeTracerTest.runFactsHoldNoText:160, `test_privacy_scan.py`, `tools/test_evidence_tools.py` `evidence_refuses` and `odd_bytes_hide_nothing` | Was open: the refusal of `evidence.sh` had no case, a bare key had no pattern, and a broken letter on a line hid what stood on it. Each has its case in both shells, and CI scans the kept evidence too. | CLOSED |
| T-03-05-4 | T | high | mitigate | DT`ProofRunner.kt:159,168-172,643-650` | SpendLedgerTest.ownDataFolderOnly:167, missingRunNameRefused:188, realShortReadsTheVaultOnly | One builder makes the platform, it refuses a missing name and a link, and the vault is only read with `mode=ro`. | CLOSED |
| T-03-06-1 | D | high | mitigate | JC`transcribe/Ledger.kt:72-120,130` | TranscribeResendTest.theWholeSequence:173, restartDoesNotReset:365, everyAllowedSendIsAccepted:549 | The bound is read from rows on every pass, so a restart changes nothing. | CLOSED |
| T-03-06-2 | D | medium | mitigate | JC`transcribe/Ledger.kt:66-77,190-210` | TranscribeCrashTest.failedWriteFailsForGood:185, lostWriteFailsForGood:189, doneWriteFailsForGood | An end state that could not be written is kept and written before the next decision. | CLOSED |
| T-03-06-3 | R | medium | mitigate | CM`db/ProviderRequestDao.kt:28-61`; JC`db/VaultDbFactory.kt:74` | TranscribeOutcomeTest.everyRowOfTheTable:197, TranscribeCrashTest.killAtEveryWrite:48 | Each send leaves a row with state, status, times and estimate, whatever kills the app. | CLOSED |
| T-03-07-1 | D | medium | mitigate | JC`app/AppGraph.kt:212-213,264-265` | TwoLaneTest.hangingTranscriptDoesNotBlockSync:117, hangingDownloadDoesNotBlockTranscript, otherPlaudAccountStillTranscribes | Each lane has its own lock, timer and runner; each is hung while the other works. | CLOSED |
| T-03-07-2 | D | high | mitigate | JC`transcribe/TranscribeRequests.kt:86-120` | TranscribeRequestsTest.twoTapsOneRun:137 | The check and the insert share one write transaction; ten pairs of parallel calls give one run each. | CLOSED |
| T-03-07-3 | T | medium | mitigate | JC`core/Hlc.kt:34-45`; JC`app/AppGraph.kt:110` | TwoLaneTest.hlcAfterClockSetBack:306, firstStampWaitsForTheSeed | The first stamp waits for the greatest stored one, in every column that holds a stamp. | CLOSED |
| T-03-08-1 | I | high | mitigate | DT`BillingProbe.kt:163-175`; DT`UsageLookup.kt:133-180` | BillingProbeTest.keyNeverPrinted:301, errorCodeHasAFixedShape | Key, project id, request ids and tags are looked for in all output of both tools, also after an exception that holds the key. | CLOSED |
| T-03-08-2 | D | medium | mitigate | DT`BillingProbe.kt:157-167` | BillingProbeTest.spendIsReservedFirst:188 | Two of each kind and no more, each after its ledger line; at the stop no connection is made. | CLOSED |
| T-03-08-3 | E | low | accept | `.planning/phases/03-transcription/03-08-PLAN.md:176` | BillingProbeTest.keyNeverPrinted:301 (403 gives `unreadable` and both words `unknown`) | Accepted in the plan, as Phase 2 recorded its own; it still has to be copied into this phase's SECURITY.md. | ACCEPTED |
| T-03-11-1 | D | medium | mitigate | JC`audio/OggOpusReader.kt:150` and `lastPageEndingBy`; JC`audio/OggOpusWriter.kt:26-51` | OggRebuildTest.oddFrameSizes:330, hourFitsInMemory:410 (64 MB heap), firstPageFoundBySearch | The memory and the pages read are bounded and counted. | CLOSED |
| T-03-11-2 | D | high | mitigate | JC`transcribe/TranscribeJob.kt:211-217,266`; JC`transcribe/Ledger.kt` (`replanAndOpen`) | MultiPartTest.timeoutTwiceAsks:179, duplicateFollowsTheReplan:246, killInsideReplan | After the second 504 three relaunches send nothing until the tap. | CLOSED |
| T-03-11-3 | T | high | mitigate | JC`audio/OggOpusWriter.kt:54-79` | OggRebuildTest.corePacketsExactlyOnce:290, oddGranulesLoseNothing | Every numbered packet of three hours is found once. | CLOSED |
| T-03-14-1 | D | high | mitigate | JC`app/TranscriptController.kt:438-463`; JC`transcribe/TranscribeRequests.kt:88` | TranscriptControllerTest.doubleTapOneRun:348, TranscriptCardUiTest.doubleTapOneRun:526 | Two taps in one frame give one run and one request, for every act that spends. | CLOSED |
| T-03-14-2 | R | medium | mitigate | CM`transcript/SttPrice.kt:16-36` | SttPriceTest.formats:17, sixtyThreeMinutesOfParts, unknownLengthHasNoPrice | A search found no second rate in the main sources; that search is a step of the plan and not a lasting test. | CLOSED |
| T-03-16-1 | D | high | mitigate | JC`transcribe/AutoTranscribe.kt:46-62,77-82,117` | AutoTranscribeTest.guardAt36Hours:318, heldStaysHeld:373, unknownLengthIsBounded:495, oldOnesWait:145, twoPassesAtOnce:662 | The hold is on the disk before the first run is queued, and one lock covers a pass. | CLOSED |
| T-03-16-2 | E | medium | mitigate | JC`app/LocalPrefs.kt:182` | AutoTranscribeTest.foldDefaultSendsNothing:244, LocalPrefsTest.transcribeNewDefaults:107 | Off on Android until somebody chooses; a damaged value is no choice. | CLOSED |
| T-03-16-3 | D | high | mitigate | JC`transcribe/TranscribeRequests.kt:89` (`anyRun`) | AutoTranscribeTest.anyRunIsLeftAlone:436 | A run in any state ends the automatic rule for its recording. | CLOSED |
| T-03-18-1 | I | medium | mitigate | `evidence/raw/p4-mp3-count.md` (four aggregates) ; `tools/privacy-files.sh` | `test_privacy_scan.py` changed_files_see_untracked | The file holds counts and one length only; the counting script was not kept, so its read-only opening can be read only as the sentence and the SQL in that file. | CLOSED |
| T-03-18-2 | D | medium | mitigate | JC`transcribe/TranscribeJob.kt:90,170`; CM`transcript/ChunkPlan.kt:38-41` | TooLongTest.oneMsMoreIsRefused, overTwoGigabytesIsRefused, unknownLengthMp3IsMeasured:103, refusalLeavesNoRequest | No row, no plan and no request for what is over a limit. | CLOSED |
| T-03-18-3 | D | low | mitigate | JC`audio/Mp3Length.kt:19-51` | Mp3LengthTest.lengthFromFrameHeaders:37, brokenBytesInTheMiddle | The code does not stop at the first bad header as the plan says: it goes on byte by byte, always forward, so it ends after one pass, and a long file with early damage does not count as short. | CLOSED |
| T-03-20-1 | D | high | mitigate | DT`SpendLedger.kt:36-58`; `tools/proof/detach.py:33-61` | `tools/proof/test_detach.py` second_start_refused, second_sigkill_is_not_restarted; SpendLedgerTest.refusesPastStop:66; MultiPartTest.killBetweenParts | One start per name (a file lock), one restart at most, and the stop counts all runs. | CLOSED |
| T-03-20-2 | T | high | mitigate | DT`HarnessFiles.kt:22-49`; `tools/stt-eval/eval.py:330-333` | HarnessFilesTest.refusesTheFrozenFolder:63; `tools/stt-eval/test_eval.py:317` | The folder, links to it, folders in and around it are all refused, and a changed reference stops the scoring. | CLOSED |
| T-03-20-3 | R | medium | mitigate | commit `b0b4ea8` (DT`ProofReport.kt`) | none; the order in git is the proof | The list was committed 1 h 26 min before the evidence block that shows the run's start, `ProofReport.kt` has not changed since, and the verdict is a NO-GO. | CLOSED |
| T-03-26-1 | T | medium | mitigate | JC`audio/OggOpusReader.kt:114-117,150`; JC`audio/OggOpusWriter.kt:42` | OpusPlayerTest.crcMismatchEndsIndexAsTruncation:186, OggRebuildTest.aPacketTooLargeForOnePageIsRefused:247 | The checksum and the size limits are unchanged, and the writer has its own limit. | CLOSED |
| T-03-26-2 | D | high | mitigate | JC`transcribe/PayloadKey.kt:13-20`; JC`audio/OggOpusWriter.kt:20` | PayloadKeyTest.pinnedVectors, tagNeverInTheKey:41; OggRebuildTest.twoRunsSameBytes:171 | Two keys are pinned as literals, so any change of the format is red. | CLOSED |
| T-03-26-3 | T | medium | mitigate | CM`transcript/PackedWords.kt:13-35` | LineRuleTest.packedWordsRoundTrip:111, packedWordsRefuseWhatDoesNotFit | Matras, a decomposed letter and an emoji come back as they were. | CLOSED |
| T-03-27-1 | I | high | mitigate | `JC/net/HttpClients.kt:37,80,87-96` | the seven `listen…` cases of HttpGuardTest; DeepgramUploadEngineTest.redirectIsNotFollowed:134, KeyTestClientTest.redirectIsNotFollowed:112 | Was open: no case sent a redirect. Now the upload and the key test each get one, and the second address sees nothing. Limit: an option set on the app's own engine alone would not be seen by these cases. | CLOSED |
| T-03-27-2 | I | high | mitigate | JC`transcribe/DeepgramClient.kt:83-87` ; JC`settings/KeyTestClient.kt:45-48` | DeepgramUploadEngineTest.badKeyCharactersNeverLogged:205, PrivacyLogTest.storedKeyWithInvisibleCharacterNeverEscapes:143 | Only the class name of the exception is used, for the upload and for the key test. | CLOSED |
| T-03-27-3 | D | high | mitigate | JC`transcribe/HeldUpload.kt:20-40`; JC`net/HttpClients.kt:92` | DeepgramUploadEngineTest.dropAfterBodyIsOneRequest:99, status408IsOneRequest:114, status503IsOneRequest:122; HttpGuardTest.listenRefusesByteArrayBody:194 | The real OkHttp engine against a local server: one request each time. | CLOSED |
| T-03-27-4 | D | medium | mitigate | JC`transcribe/DeepgramClient.kt:109-110,121` | DeepgramUploadEngineTest.tooLargeIsItsOwnResult:187, TranscribeOutcomeTest.hugeAnswer:348 | One byte over the limit gives a result of its own. | CLOSED |
| T-03-28-1 | D | medium | mitigate | JC`transcribe/TranscribeJob.kt:250`; JC`transcribe/Gzip.kt:48` | TranscribeTracerTest.answerStoredBeforeParsing:204 | An answer that is no JSON stays stored, and a retry sends nothing. | CLOSED |
| T-03-28-2 | D | high | mitigate | JC`transcribe/TranscribeRequests.kt:88` | TranscribeLaneTest.runsOnce:139 | Two requests for one recording in the whole app give one upload. | CLOSED |
| T-03-28-3 | I | medium | mitigate | JC`transcribe/TranscribeJob.kt:236-239`; JC`transcribe/DeepgramClient.kt:88-94` | PrivacyLogTest.transcriptionSweep:280, TranscribeTracerTest.logsNoTextKeyOrId:380 | All log lines of the lane were listed and hold words, counts and class names only. | CLOSED |
| T-03-32-1 | D | high | mitigate | as T-03-14-1 | TranscriptCardUiTest.doubleTapOneRun:526, SpendOnceUiTest.fourActsSpendOnce | The same proof, on the card. | CLOSED |
| T-03-32-2 | R | medium | mitigate | CM`ui/transcript/TranscriptCard.kt:59-160` | TranscriptCardUiTest.everyStateSaysItsCopy, exactFixedWording:280; CopyRulesTest.copyRules:81 | S-2 ended with `unknown`, and the text says "may cost"; words like "free" and "not charged" turn the test red. | CLOSED |
| T-03-32-3 | I | medium | mitigate | CM`ui/transcript/TranscriptModels.kt:146` (`RunFault`); JC`transcribe/DeepgramClient.kt:107` | PrivacyLogTest.providerErrorBodyNeverRead:488, TranscribeOutcomeTest.errorBodyNeverRead:588 | The body of an error is never read, so there is nothing to show; the card takes an enum. | CLOSED |
| T-03-34-1 | D | high | mitigate | CM`ui/library/LibraryScreen.kt:356`; CM`ui/AppTheme.kt:336-359`; JC`transcribe/AutoTranscribe.kt:77-82` | LibraryScreenUiTest.askAllOnce:118, ConfirmDialogFocusTest.everyConfirmDialogFocusesItsSafeButton:99 | The yes counts once and for exactly the recordings that were named. | CLOSED |
| T-03-34-2 | I | low | mitigate | CM`app/Alerts.kt:52-58`; CM`ui/alerts/AlertBanners.kt:65` | SyncBannerUiTest.everyOutcomeHasOneBanner:254 | `AppAlert` has no text field, and each banner is compared as whole strings. | CLOSED |
| T-03-34-3 | S | low | mitigate | CM`app/Alerts.kt:12` | LibraryControllerTest.ordinalsUnchanged:536, noNewNotification:821 | The twelve old numbers are pinned, and the platform is told of none of the five new kinds. | CLOSED |
| T-03-39-1 | D | high | mitigate | JC`transcribe/Ledger.kt:118-120,242` | TranscribeOutcomeTest.fiveHundredsStopAtThree:439, unknownStatusStopsAtThree:473 | Three complete uploads of a part, whatever the status. | CLOSED |
| T-03-39-2 | D | medium | mitigate | JC`transcribe/TranscribeJob.kt:258` | TranscribeOutcomeTest.retryAfterIsClamped:285 | Zero, negative, huge and unreadable values end inside 30 s to 6 h. | CLOSED |
| T-03-39-3 | I | medium | mitigate | JC`transcribe/DeepgramClient.kt:107` | TranscribeOutcomeTest.errorBodyNeverRead:588, PrivacyLogTest.providerErrorBodyNeverRead:488 | The second case watches the channel itself: it is not read. | CLOSED |
| T-03-39-4 | E | medium | mitigate | JC`transcribe/TranscribeRequests.kt:154` | TranscribeOutcomeTest.keySavedWakes:545 | Only the hold for the key is freed; "may have been charged" stays. | CLOSED |
| T-03-39-5 | D | medium | mitigate | JC`transcribe/TranscribeRequests.kt:157-172`; JC`app/AppGraph.kt:290` | TranscribeLaneTest.creditHoldIsCheckedOnOpen:182 | Timer, worker and sync free nothing; on Android a screen that the system builds again (theme, language, font size) counts as an opening, which costs one refused request. | CLOSED |
| T-03-41-1 | D | high | mitigate | CM`db/ProviderRequestDao.kt:28` | ProviderRequestOpenTest.oneWayIn:60, opensAsUploading:24 | A second insert anywhere in the sources turns the case red. | CLOSED |
| T-03-41-2 | R | medium | mitigate | CM`db/TranscriptEntities.kt:67,77` | RequestCostTest.rePlannedPartCostsItsOwnRecording:70, requestNamesARealRecording:93 | A row without a real recording is refused by the database. | CLOSED |
| T-03-41-3 | T | high | mitigate | CM`db/VaultDatabase.kt:26`; `.github/workflows/ci.yml:71,83` | MigrationTest.generatedMigrationOnlyCreates:120; `scripts/schema-freeze-check.sh` | CI compares the schema the build writes with the committed one. | CLOSED |
| T-03-43-1 | I | medium | mitigate | CM`ui/settings/SettingsScreen.kt:342-346`; CM`ui/alerts/AlertBanners.kt:155`; JC`app/LibraryController.kt:239` | SettingsUiTest.helperNamesTheWatchedFolder:487, LibraryControllerTest.noKeyNamesTheWatchedFolder:785 | Both texts name the folder on the Mac, and only there. | CLOSED |
| T-03-43-2 | R | medium | mitigate | JC`transcribe/AutoTranscribe.kt:68-71,87`; JC`app/LibraryController.kt:209-213` | AutoTranscribeTest.whatCanNeverGoIsNotAsked:519, LibraryControllerTest.backlogLeavesOutWhatCannotGo:619 | The question counts only what a yes would send, and what has no known length is named. | CLOSED |
| T-03-43-3 | D | high | mitigate | JC`transcribe/AutoTranscribe.kt:87-92` | AutoTranscribeTest.refusedFileTakesNothingOfTheGuard:542, guardAt36Hours:318 | What is left out is decided by the job's own function, so it cannot be sent either. | CLOSED |
| T-03-03-1 | D | medium | mitigate | `JC/transcribe/TranscribeRequests.kt:86-117` | `TranscribeLaneTest.runsOnce`, `TranscriptControllerTest.doubleTapOneRun`, `SpendOnceUiTest.fourActsSpendOnce` | The look for an existing run and the new run are one write transaction, so a second tap finds the first. | CLOSED |
| T-03-03-2 | S | low | accept | `CM/ui/transcript/TranscriptLineItem.kt:146` | not needed | Plain `Text(String)`; no link, HTML or `openUri` call exists in the app's sources. | ACCEPTED |
| T-03-03-3 | I | medium | mitigate | `JC/app/TranscriptController.kt:298,342,413,435,481,491,540,621,632` | `PrivacyLogTest.transcriptionSweep` | Logs hold the outcome and the class of an error, never its message. | CLOSED |
| T-03-04-1 | D | low | mitigate | `CM/player/SilenceRule.kt:47,59-63` | `SilenceRuleTest.splitFeedingEqualsWhole` | The helper refuses more than 1 s of held sound. | CLOSED |
| T-03-04-2 | T | medium | mitigate | `CM/player/SilenceRule.kt:38-45,71-74` | `SilenceRuleTest.quietWordInsideLongPauseKept`, `.levelIsInclusive` | A quiet word inside a long pause stays audible. | CLOSED |
| T-03-09-1 | S | medium | mitigate | `CM/transcript/TranscriptState.kt:15,36` | `TranscriptStateTest.precedence`, `.everyWordNamesTheTranscript`, `LibraryControllerTest.rowSaysTheTranscriptWord` | Every state word names the transcript. | CLOSED |
| T-03-09-2 | D | low | mitigate | `CM/db/RecordingDao.kt:208-225` | `LibraryQueryTest.tenThousandRows` | The query plan may hold no full scan. | CLOSED |
| T-03-09-3 | I | medium | mitigate | `CM/db/RecordingDao.kt:266` | `ToStringPrivacyTest.noTypeThatHoldsUserTextPrintsIt` | The row prints no title. | CLOSED |
| T-03-10-1 | T | medium | mitigate | `AM/player/PlaybackService.kt:88-124` | `SkipSilenceCommandTest.foreignPackageGetsNoCommand`, `.foreignCommandRefused`, `.unverifiedNameRefused` (androidApp) | Only the app's own, verified package is offered the command; the device cases run in 03-24. | CLOSED |
| T-03-10-2 | D | high | mitigate | `JC/transcribe/PartGate.kt:32-60` (`AndroidGate`), `androidApp/src/main/kotlin/com/markxailabs/markora/MainApplication.kt:29` at `42ef0b02cc26` | WakeDeadlineTest.theAppInFrontHasNoDeadline:47, ofSeveralWorkersTheLatestEndCounts:60, theAppIsOnTheScreenWhileOneOfItsScreensIs:72; TwoLaneTest.androidStartsAPartOnTheScreenOrInAWorkersTime:287; DownloadsAppearTest.everyLeaveIsHeldForNineMinutes:90 | Was open: whether a part may start was decided once. It is now asked at every part: only with the app on the screen at that moment or 6 minutes of a worker left. On the real phone it is tried in 03-24, step 7. | CLOSED |
| T-03-10-3 | D | low | mitigate | `AM/player/SilenceProcessor.kt:64-65` | `SilenceProcessorTest.otherFormatsRefused` | Any other sound format turns the processor off. | CLOSED |
| T-03-12-1 | D | low | mitigate | `CM/transcript/LineRule.kt:18,39-43` | `LineRuleTest.longLineSplitsAtSentence`, `RenderBackstopTest.renders280To720` | A machine line ends at 60 words, and 60 words are whole at each width. | CLOSED |
| T-03-12-2 | I | low | mitigate | `shared/src/jvmTest/…/fakes/SeededTranscript.kt:28-40` | `TranscriptFileTest.opensAFileByPath`; CI's privacy scan reads the source | Everyday words in random order, seed 30; the same lines are made twice and compared. | CLOSED |
| T-03-13-1 | S | medium | mitigate | `CM/transcript/MatchSpeakers.kt:6-18` | `MatchSpeakersTest.evidenceBorders`, `.tieIsNew` | Under 5 s or 60% of proof, or with a tie, the voice is a new speaker. | CLOSED |
| T-03-13-2 | D | medium | mitigate | `JC/transcribe/Assembler.kt:69,87,123` | `AssemblyTest.onePartInMemory` | 33 answers are joined in a heap that cannot hold three. | CLOSED |
| T-03-13-3 | T | high | mitigate | `JC/transcribe/Assembler.kt:79-105` | `AssemblyTest.wholeOrAbsent`, `TranscribeCrashTest.wholeOrAbsent` | Lines, speakers, edits and the completion are one transaction. | CLOSED |
| T-03-15-1 | T | medium | mitigate | `tools/proof/material.py:79-138,154-166` | `test_material.py` unexpected_name_refused, unexpected_size_refused, stays_on_https_at_the_archive, a_list_is_not_a_recording | Fixed item, https at the archive only, size checked before and after, a foreign file in the folder is refused. | CLOSED |
| T-03-15-2 | D | low | mitigate | `CM/transcript/ChunkPlan.kt:19-20`; samples were dropped | `MultiPartTest.noSamplesAreSent` | No part carries a sample any more, so nothing is lengthened. | CLOSED |
| T-03-15-3 | R | medium | mitigate | gate of 03-15 task 2; `evidence/raw/s3-speakers.md` | the gate itself: it counts the spans in both runs and works out the kill rule again | 0 spans in one run and 33 in the other; 46.70% gives "drop" and NO-GO, as the file says. | CLOSED |
| T-03-17-1 | T | high | mitigate | `JC/app/TranscriptEdits.kt:75-131`, `JC/db/VaultDbFactory.kt:80-103` | `TranscriptEditsTest.machineTextUntouched`, `.refusedWriteKeepsTheDraft`, `.replaceAllIsOneBatch`, `NoDeleteTriggerTest.editIsImmutable`, `.machineTextKeptOnce` | Each act is one transaction; the machine's text and every edit are held by triggers. | CLOSED |
| T-03-17-2 | T | low | mitigate | `CM/db/TranscriptDao.kt:129,151,157`, `JC/transcribe/TranscribeRequests.kt:214-220` | TranscribeRequestsTest.anIdIsNeverSql:47, TranscriptEditsTest.aStatementIsText:213 | Was open: no case typed a quote or a statement. An id, a correction, a speaker's name and a search now do. The source was right; the first case was seen red with the id put into the text of the statement, the second was never red. | CLOSED |
| T-03-17-3 | I | high | mitigate | `CM/ui/transcript/TranscriptModels.kt:21-133`, `CM/db/TranscriptEntities.kt:36-165`, `JC/app/TranscriptEdits.kt:125` | `ToStringPrivacyTest.transcriptTypesPrintNoContent`, `TranscriptEditsTest.nothingOfTheUsersIsPrinted`, `PrivacyLogTest.transcriptionSweep` | Lengths and ids are printed, never text or names. | CLOSED |
| T-03-19-1 | T | low | mitigate | `CM/ui/detail/RecordingDetail.kt:519` (`DetailPane`); `tools/proof/ci-cases.txt:2-15` | `TranscriptKeysUiTest.spaceTypesInAField`, `.arrowsMoveTheCaret`, `.realEditorKeepsItsKeys` | The player is told nothing while a field has the focus, with the real editor too. | CLOSED |
| T-03-19-2 | R | medium | mitigate | `tools/proof/junit_cases.py:20-44`, `.github/workflows/ci.yml:81-82` | `test_junit_cases.py` missing_file_fails, missing_case_fails, skipped_case_fails, failed_case_fails, empty_list_fails | CI stops when a named case is absent, skipped or red. | CLOSED |
| T-03-21-1 | T | medium | mitigate | `JC/app/TranscriptController.kt:592-610`, `JC/app/TranscriptEdits.kt:38-44` | `FindReplaceUiTest.countIsWhatChanges`, `TranscriptEditsTest.replaceOfAnotherTextIsRefused` | A line that reads otherwise than when it was counted stops the whole act. | CLOSED |
| T-03-21-2 | D | low | mitigate | `JC/app/TranscriptController.kt:566-577` | `FindReplaceUiTest.searchOver31000Lines` | Five letters give one search, and none while typing. | CLOSED |
| T-03-22-1 | I | high | mitigate | `tools/proof/score_windows.py:93-131` | `test_score_windows.py` no_text_in_output, no_text_on_error | Marker words in text, titles, ids and file names never come out, also on an error. | CLOSED |
| T-03-22-2 | R | high | mitigate | gates of 03-22; `desktopApp/src/jvmTest/…/transcribe/ProofReport.kt` | `ProofReportTest.partMissing`, `.slowPart`, `.gapOverSpeech`, `.agreementTooLow`, `.quietLineMissing`, `.failedChecksAreNamed` (desktopApp) | The pass list was committed 86 minutes before the run was recorded as started, and the run is written down as NO-GO with its three failed checks. | CLOSED |
| T-03-23-1 | I | high | mitigate | `JC/transcribe/DeepgramClient.kt:83-94` | `PrivacyLogTest.transcriptionSweep`, `.providerErrorBodyNeverRead` | The log has result, status and size; an error body is never read. | CLOSED |
| T-03-23-2 | R | medium | mitigate | gate of 03-23 task 1; `Proof` in `TargetCensusTest.kt:105-114` | the gate itself; `Proof` prints `pass=no` when one part was not measured | All 13 lines have numbers; M-10 and M-11 say `pass=fold`, which the gate allows and the 03-24 gate asks for. | CLOSED |
| T-03-24-1 | D | critical | mitigate | `tools/proof/session.sh:72-98,121-137,264-319` | `test_session.py` install_refused_without_backup, torn_copy_fails, backup_takes_all_three_files, backup_after_force_stop, backup_wrong_version_fails, no_step_removes_data | Ready: only `install -r -t`, and only when a whole, opened and counted copy still equals the phone's files; steps `backup-mac` and `backup-fold` close it. | PENDING |
| T-03-24-2 | I | critical | mitigate | `session.sh` (no step reads a key), `tools/secret-shape-count.sh` | `test_session.py` no_step_removes_data (it also counts secret shapes in the three files) | Ready: the 03-24 gate scans all three evidence files; the operator's own typing closes it. | PENDING |
| T-03-24-3 | I | high | mitigate | `session.sh:180-206,443-449`, `tools/privacy-files.sh` | `test_session.py`, all cases (marker, serial and paths may be in no output) | Ready: numbers and fixed words only; the files still hold one line, "the session has not taken place". | PENDING |
| T-03-24-4 | R | high | mitigate | `session.sh:384-397` | `test_session.py` suite_failure_fails, suite_crash_fails, zero_tests_fails, skipped_case_fails, missing_case_fails | Ready: results are read from the suite's own status codes; step `fold-suites` closes it. | PENDING |
| T-03-25-1 | R | high | mitigate | gate of 03-25 task 1 | the gate itself | Ready: it reads a block for each row, compares the CI commit with the tree and names each source changed since the device session. Gap: a changed build file or library version is not in that second list. | PENDING |
| T-03-25-2 | E | high | mitigate | 03-25 task 2, `gate="blocking-human"` | the gate asks for the recorded answer | Ready: the plan says that no agent, council or automatic mode answers; the answer's text is written by the agent, so quote the operator with the date. | PENDING |
| T-03-29-1 | S | medium | mitigate | `CM/ui/TranscriptStateBadge.kt` | `StateChannelCensusTest.seventeenWordsSeventeenPaths`, `.greyscaleStillReads`, `.badgePlaces` | 17 words, 17 shapes, and each still reads without colour. | CLOSED |
| T-03-29-2 | R | low | mitigate | `CM/ui/Glyphs.kt`, `THIRD_PARTY.md:16` | the gate of 03-29 compares the counts | Counted again here: 49 glyphs, 49 source paths, 49 credited. The comparison is in no CI job, so a later glyph is not caught. | CLOSED |
| T-03-30-1 | D | low | mitigate | `JC/app/LocalPrefs.kt:140-156,269` | `LocalPrefsTest.unknownNameKeepsTheRest` | Unknown names fall out one by one. | CLOSED |
| T-03-31-1 | D | low | mitigate | `CM/ui/player/PlayerBar.kt:78,132` | `TranscriptFollowUiTest.noRecompositionOnTicks` | 100 ticks draw the bar 100 times and the list never. | CLOSED |
| T-03-31-2 | T | low | mitigate | `CM/ui/transcript/FollowState.kt:127-148` | `TranscriptFollowUiTest.pausedWhileTouching`, `.movesOnlyWhenNotVisible` | Nothing moves under a finger, a mouse button, a menu or an editor. | CLOSED |
| T-03-33-1 | D | low | mitigate | `JC/app/LocalPrefs.kt:170-172` | `LocalPrefsTest.unknownValueIsOff` | Only the exact word turns it on. | CLOSED |
| T-03-35-1 | T | high | mitigate | `JC/transcribe/Assembler.kt:102,114-121`, `JC/transcribe/TranscribeRequests.kt:98-99` | `RerunEditsTest.failedRunChangesNothing`, `.editDuringTheRun`, `.switchBackIsFree`, `.undoWhereThereIsNoLine` | Edits go into the completing transaction, also on the way back to an older run, and one saved in between waits. | CLOSED |
| T-03-35-2 | S | medium | mitigate | `CM/transcript/MatchSpeakers.kt:15-18`, `JC/transcribe/Assembler.kt:82-84` | `RerunEditsTest.unpairedVoiceIsNew` | An unpaired voice gets the next number and no name. | CLOSED |
| T-03-36-1 | T | medium | mitigate | `JC/app/TranscriptController.kt:249-302` | `TranscriptEditUiTest.leavingRecordingSaves`, `.leavingLineSaves`, `.backClosesTheEditorFirst`, `.refusedSaveKeepsEditorOpen`, `TranscriptControllerTest.flushSavesTheDraft` | The draft lives in the controller; each way out stores it and a refusal keeps it. | CLOSED |
| T-03-36-2 | D | low | mitigate | `CM/transcript/Edits.kt:30-31,336` | `EditsTest.whatIsSavedIsShown` (400,000 words into one line), `TranscriptEditsTest.pastedLineBreakBecomesSpace` | Above 1,000,000 comparisons the line is replaced whole. | CLOSED |
| T-03-36-3 | I | low | accept | `CM/ui/transcript/LineMenu.kt:55` | not needed (`TranscriptEditUiTest.copyTextCopiesTheLine`) | Only that menu item writes to the clipboard, and only the one line. | ACCEPTED |
| T-03-37-1 | T | medium | mitigate | `JC/app/TranscriptEdits.kt:58-66` | `TranscriptEditUiTest.undoAfterEverySave`, `.refusedUndoSaysSo`, `.undoTakesBackOnlyItsOwnAct`, `TranscriptEditsTest.undoSurvivesRestart` | Undo is made from the rows, so it works after a restart. | CLOSED |
| T-03-37-2 | I | medium | mitigate | `CM/ui/transcript/TranscriptModels.kt:26,78`, `CM/db/TranscriptEntities.kt:117` | `ToStringPrivacyTest.transcriptTypesPrintNoContent`, `PrivacyLogTest.transcriptionSweep` | A speaker prints its id. | CLOSED |
| T-03-38-1 | T | high | mitigate | `JC/app/TranscriptFile.kt:57,160-168`, `androidApp/src/debug/…/perf/TranscriptPerfActivity.kt:22` | `TranscriptFileTest.refusesAVaultFolder`, `.refusesAMissingFile` | The screen opens a file in the cache folder only and refuses a folder with a vault in it. | CLOSED |
| T-03-38-2 | E | medium | mitigate | `androidApp/src/debug/AndroidManifest.xml:5-8` | `ManifestContractTest.perfScreenIsDebugOnly` (androidApp) | Not exported, and only in the debug build. | CLOSED |
| T-03-38-3 | R | low | mitigate | `tools/proof/session.sh:424-427,443` | `test_session.py` old_perf_result_refused | The result must be newer than the start of the suites. | CLOSED |
| T-03-40-1 | T | medium | mitigate | `DM/Main.kt:132,148,157,214-231`, `AM/MainActivity.kt:157-161` | `QuitTest.quitFlushesFirst`, `.quitTwiceExitsOnce`, `.hidingTheWindowSaves` (desktopApp), `HostGatesTest.aPauseSavesTheDraft` (androidApp) | Cmd+Q, Dock, tray and the close button all go through the two tested functions; that wiring itself was only read, and 03-24 steps 4 and 7 try it by hand. | CLOSED |
| T-03-40-2 | D | low | mitigate | `DM/Main.kt:214-221` | `QuitTest.quitNeverHangs` (desktopApp) | The app ends after 3 s, also when the save cannot be cancelled. | CLOSED |
| T-03-40-3 | I | medium | mitigate | `DM/Main.kt:98-103,229`, `AM/MainActivity.kt:160` | `HostGatesTest.aPauseSavesTheDraft` (androidApp), `QuitTest.hidingTheWindowSaves` (last part, desktopApp) | Without consent there is no graph, so no flush can open the vault. | CLOSED |
| T-03-42-1 | T | high | mitigate | `CM/transcript/Join.kt:161-224` | `HeardByOneTest.sameWordAtOtherTimesIsNotShownTwice`, `.simulatedRetimedWords`, `.simulatedHoles`, `.simulatedHolesTwoPeople`; `test_rejoin.py` a_doubled_word_is_counted | Partner, fit and letters hold a second reading back; what is left (10 in 4,000 simulated overlaps) is in #c-09-pure, none in the stored runs. | CLOSED |
| T-03-42-2 | R | medium | mitigate | `CM/transcript/Join.kt:161-182`, `JC/transcribe/Assembler.kt:158` | `HeardByOneTest.wordsInAPauseOfTheOtherAreShown`, `.theListsNameThePlace`; the stitch case in `AssemblyTest` | Additions are named in `stitch`; 96 hidden words of the stored runs stand in the contract with their reasons. | CLOSED |
| T-03-42-3 | I | high | mitigate | `tools/proof/rejoin.py:156-174` | `test_rejoin.py` no_text_in_output, no_text_on_error | Only numbers and the class of an error come out. | CLOSED |
| T-03-42-4 | T | high | mitigate | `tools/proof/rejoin.py:161`, `desktopApp/src/jvmTest/…/transcribe/ProofRunner.kt:575-604,647-655` | `test_rejoin.py` never_writes, `RunReportTest.rebuildsOnACopy` (desktopApp) | The source is opened with `mode=ro` and rebuilt on a copy. The digests before and after are in no evidence file, so that third part is only a claim. | CLOSED |
| T-03-42-5 | D | medium | mitigate | `CM/transcript/Join.kt:164,172` | `AssemblyTest.onePartInMemory`, `RerunMemoryTest.secondRunWithCorrectionsInMemory` | The pairing table is made only after a pause and a fitting hidden word were found; the heap is capped, the time only by a limit of 120 s. | CLOSED |
| T-03-44-1 | I | high | mitigate | `JC/app/LocalPrefs.kt:70-72,103,246-250`, `JC/app/TranscriptController.kt:298` | `PrivacyLogTest.transcriptionSweep` (a refused draft in the real graph), `LocalPrefsTest.aFailedWriteNeverReachesTheClick` | A failed write logs the class of the error. | CLOSED |
| T-03-44-6 | I | high | mitigate | `JC/app/LocalPrefs.kt:47-98`, `JC/transcribe/AutoTranscribe.kt:58,112-113` | `LocalPrefsTest.aStoppedWriteNeverTurnsSendingOn`, `.theOnlyWholeCopyIsNotWrittenFirst`, `.aFileOfAnOlderBuildIsRead` | The file that is good is written last, and a cut file fails its sum; see surfaces 1 and 2 for what this does not cover. | CLOSED |
| T-03-44-7 | T | medium | mitigate | `JC/app/TranscriptController.kt:233-246,397-401` | `TranscriptControllerTest.aNewerTextWins` | A kept text is offered only where the line still reads as it did. | CLOSED |
| T-03-44-2 | I | low | accept | `androidApp/src/main/AndroidManifest.xml`, `res/xml/data_extraction_rules.xml`, `JC/app/LocalPrefs.kt:76-81` | `ManifestContractTest.backupOff`, `LocalPrefsTest.keptDraftsSurviveARestart` | The facts hold: no backup of any domain, and the old text is overwritten when the draft ends. | ACCEPTED |
| T-03-44-3 | T | medium | mitigate | `JC/app/TranscriptController.kt:237-241`, `JC/app/TranscriptEdits.kt:91-94` | `TranscriptControllerTest.aStoredDraftSaysNothing`, `.aRefusedDraftComesBackAfterARestart` | Line id, recording and the old reading must all match, and the store checks where the text landed. | CLOSED |
| T-03-44-4 | D | medium | mitigate | `JC/transcribe/Assembler.kt:87,114-121`; `evidence/raw/rerun-memory.md` | `RerunMemoryTest.secondRunWithCorrectionsInMemory` | 64 MB are enough and 192 MB allowed; that the Fold gives 256 MB is an assumption until 03-24 reads it. | CLOSED |
| T-03-44-5 | R | medium | mitigate | `CM/db/RecordingDao.kt:208,225`, `CM/db/TranscriptDao.kt:100` | `LibraryQueryTest.theRunAtWorkSpeaks`, `.rowAndCardAgree`, `TranscriptControllerTest.askedAgainAfterTwoFailures` | Row and card use one order, and a run at work speaks before a failed one. | CLOSED |

---

## Accepted Risks Log

| Risk ID | Threat Ref | Rationale | Accepted By | Date |
|---|---|---|---|---|
| AR-03-1 | T-03-08-3 | The existing Deepgram key is used; a scope that is missing gives "unknown", never a new key | plan 03-08 | plan time |
| AR-03-2 | T-03-03-2 | Transcript text is drawn as plain text; no link or HTML is ever opened from it | plan 03-03 | plan time |
| AR-03-3 | T-03-36-3 | "Copy" puts one line on the clipboard because the user asked for it | plan 03-36 | plan time |
| AR-03-4 | T-03-44-2 | An unsaved correction rests as plain text in the app's own settings file until it is stored; no backup takes it | plan 03-44 | plan time |

---

## Surfaces that no plan named

| # | Surface | Seriousness | What happens with it |
|---|---|---|---|
| 1 | A bare Deepgram key (40 hex characters) had no pattern in the gate of the evidence files | medium | fixed with the review (group F5) |
| 2 | "Transcribe new recordings" switched off on a full disk came back on | medium | fixed with the review (ED-WR-02) |
| 3 | A dropped draft could be stored after a restart | low | fixed with the review (SB-3) |
| 4 | The upload address may carry parameters that the app never uses, such as a callback | low today, medium once rows come from a backup | before Phase 5: only the names in use |
| 5 | A file shared from another Android app is sent without a question when a key is saved | low to medium; at most 36 hours of audio a day | the operator decides |
| 6 | The proof runner's own copy of the key stays in the Mac's Keychain | low to medium, this Mac only | the operator deletes it after 03-25 |
| 7 | Two proof tools send the key past the app's one guarded client | low, test sources, fixed host, certificate checked | accepted |
| 8 | Private copies of libraries and recordings have no end date | low, outside the repository | closing step of 03-25 |
| 9 | A power cut can leave both settings files unfinished | low | on the list of warnings |
| 10 | `vault.lost` logs 12 characters of a recording's hash | informational, older rule allows it | on the list of warnings |
| 11 | The Fold carries a build that can be debugged | low, the session needs it | a release build before the public launch |
| 12 | Some numbers in the evidence come from scripts that are not kept | low | keep the scripts, or say so in 03-25 |

---

## Not verified here

- The six pending threats: MEASUREMENT UNAVAILABLE, needs the session with the real Mac and Fold (03-24) and the operator's answers (03-25).
- No auditor ran Gradle or a device. That the named cases pass rests on CI, whose run on this head is named in 03-REVIEW.md.

---

## Security Audit Trail

| Audit Date | Threats Total | Closed | Accepted | Pending | Open | Run By |
|---|---|---|---|---|---|---|
| 2027-01-01, `71def61` | 131 | 117 | 4 | 6 | 4 (3 high, blocking; 1 low) | two auditors (opus) |
| 2027-01-01, `96196f5` | 131 | 121 | 4 | 6 | 0 | the phase's driver (opus): the four open rows only, read again in the merged code after the review's fixes, none of them written by the reader |

---

## Sign-Off

- [x] All threats have a disposition
- [x] Accepted risks documented in Accepted Risks Log
- [x] `threats_open: 0` confirmed in the merged code of the branch
- [ ] The six pending threats closed after 03-24 and 03-25
- [ ] `status: verified` set in frontmatter

**Approval:** not given yet; the phase closes after 03-24 and 03-25.
