---
phase: 02-vault-and-import
plan: 01
subsystem: database, sync, vault, infra
tags: [room3, ktor, mcp, jvmCommon, ogg-opus, fixtures, schema-freeze]

requires:
  - phase: 01-proof-gates-and-scaffold
    provides: "KMP scaffold, Room 3 KSP wiring, SpikeDatabase trigram tests, desktop OpusPlayer + vendored Concentus, CI build/secrets jobs"
provides:
  - "jvmCommon source set (form A4) with Ktor core/content-negotiation/serialization as api/implementation"
  - "Schema v1 (seven tables, C-03) + DAOs + openVaultDatabase; exported 1.json; freeze gate; MigrationTest harness"
  - "Ids (UUIDv8 natural keys, v7), Hlc, AppLog, Clock/SystemClock, SecretStore interface"
  - "HttpClients audience factory with host allowlists and DELETE/trash/Authorization guards"
  - "PlaudSource/PlaudAuth seams + PlaudMcpClient; VaultStore (stagingFile, pathFor, commit, discardStaging); DownloadJob; JobRunner; SyncEngine.syncOnce"
  - "15 synthetic audio fixtures pinned in SHA256SUMS + generator script"
  - "OggOpusReader in jvmCommon (Concentus-free TOC count, proven equal to Concentus)"
  - "Test fakes FakeNet/FakePlaud/FakeS3, StaticPlaudAuth, InMemorySecretStore, TestClock"
affects: [02-02, 02-03, 02-04, 02-05, 02-06, 02-08, 02-10, 02-13, 02-17, 02-19]

actuals:
  tokens: 39000    # chars/4 over the realized diff excluding binary fixtures (155,967 chars)
  tasks: 3
  commits: 4
plan_head_before: d9bd04281113e4c554cc70907504da18349504ca

tech-stack:
  added: [ktor-client-core 3.6.2, ktor-client-content-negotiation 3.6.2, ktor-serialization-kotlinx-json 3.6.2, ktor-client-mock 3.6.2 (test), room3-testing 3.0.3 (test), androidx.room3 Gradle plugin 3.0.3]
  patterns:
    - "Safe is a derived query (audioSha256 set AND audio_blob.localLostAtMs null), never a stored flag"
    - "VaultFs is the only file with move/delete/fsync/read-only calls; one marker line per banned form"
    - "One HttpClient per Audience from one factory; guard runs on the Send hook, before the engine"
    - "Tests locate fixtures through the markora.fixtures system property on every Test task"

key-files:
  created:
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/Entities.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/VaultDatabase.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/JobDao.kt
    - shared/src/commonMain/kotlin/com/markxailabs/markora/db/RecordingDao.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultFs.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/DownloadJob.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/plaud/PlaudMcpClient.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/jobs/JobRunner.kt
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/sync/SyncEngine.kt
    - shared/schemas/com.markxailabs.markora.db.VaultDatabase/1.json
    - scripts/schema-freeze-check.sh
    - tools/make-audio-fixtures.sh
    - fixtures/audio/SHA256SUMS
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/TracerE2ETest.kt
    - shared/src/jvmTest/kotlin/com/markxailabs/markora/db/MigrationTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/OpusTocParityTest.kt
    - desktopApp/src/jvmTest/kotlin/com/markxailabs/markora/desktop/player/VaultPlaybackTest.kt
  modified:
    - gradle/libs.versions.toml
    - build.gradle.kts
    - shared/build.gradle.kts
    - desktopApp/build.gradle.kts
    - androidApp/build.gradle.kts
    - .github/workflows/ci.yml
    - .pre-commit-config.yaml
    - .secrets.baseline
    - shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/audio/OggOpusReader.kt (moved from desktopApp)
    - shared/src/commonTest/kotlin/com/markxailabs/markora/spike/SpikeDatabase.kt (moved from commonMain)

key-decisions:
  - "jvmCommon wiring is form A4 (explicit dependsOn): the default-hierarchy group(\"jvmCommon\") { withAndroidTarget() } compiled jvm but androidMain could not see jvmCommon symbols (probe: UNRESOLVED_REFERENCE in compileAndroidMain)"
  - "Device-test KSP configuration is kspAndroidDeviceTest (read from :shared:dependencies); jvm test is kspJvmTest"
  - "Expectation gains an optional fifth field streamSha256 (default null) so commit can check read-back SHA-256 == received-stream SHA-256 (D-13 first criterion); existing four-arg calls are unchanged"
  - "JobDao.enqueue takes nowMs (DAO is commonMain and cannot read a Clock); the v7 id comes from kotlin.uuid in the DAO"
  - "list_recordings schema_version major must be \"1\" (01-RESEARCH: schema_version:\"1\"); title is `name` (fallback `title`, then 'Untitled recording')"
  - "All HTTP clients have followRedirects = false so a bearer never follows a redirect"
  - "WAV/ALAC/FLAC fixtures are 8 kHz / 2 s: a 5 s 48 kHz s16 WAV is 480 KB, over the C-15 100 KB cap"

patterns-established:
  - "Tracer test shape: build the whole graph on MockEngine fakes + temp-dir DB, run syncOnce + runDue, assert at the DB, the file system and the request log"
  - "Mutation proof before trusting a new test: break the guarded line, watch the test go red, restore"

requirements-completed: []
requirements-advanced: [SYNC-01, SYNC-02]

coverage:
  - id: D1
    description: "A fake Plaud recording travels list → recording row → QUEUED job → presigned GET → staging → verified commit → audio/<sha>.ogg (read-only) → derived-safe query"
    requirement: SYNC-02
    verification:
      - kind: integration
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/sync/TracerE2ETest.kt#happyPath"
        status: pass
    human_judgment: false
  - id: D2
    description: "No presigned URL or download_url is persisted in any column or in the DB file bytes"
    requirement: SYNC-02
    verification:
      - kind: integration
        ref: "TracerE2ETest#noUrlPersisted (went red when the strip was removed)"
        status: pass
    human_judgment: false
  - id: D3
    description: "S3 GET carries no Authorization; the Plaud bearer reaches only mcp.plaud.ai; no other host"
    requirement: SYNC-01
    verification:
      - kind: integration
        ref: "TracerE2ETest#audiences"
        status: pass
    human_judgment: false
  - id: D4
    description: "Ids.fromNaturalKey(\"plaud:u1/f1\") == 5ad55180-b646-8de1-86d8-3a4de931d64f; v7 ids; HLC order"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/core/IdsTest.kt"
        status: pass
    human_judgment: false
  - id: D5
    description: "Schema v1 exported (seven tables), created from JSON and opened by openVaultDatabase; freeze gate exits 0/1/2"
    verification:
      - kind: unit
        ref: "shared/src/jvmTest/kotlin/com/markxailabs/markora/db/MigrationTest.kt"
        status: pass
      - kind: other
        ref: "scripts/schema-freeze-check.sh scratch-repo proof (below)"
        status: pass
    human_judgment: false
  - id: D6
    description: "A vault-committed Opus fixture decodes to the end on the desktop OpusPlayer; TOC count equals Concentus for every header"
    verification:
      - kind: unit
        ref: "desktopApp VaultPlaybackTest, OpusTocParityTest (went red on a wrong Hybrid frame length), OpusPlayerTest"
        status: pass
    human_judgment: false
  - id: D7
    description: "Phase PR full CI lane green on a head containing this plan (done_requires_ci_gate)"
    verification: []
    human_judgment: true
    rationale: "Needs a push and a CI run; the executor was not asked to push (C-17 outward action). PENDING."

duration: 23min
completed: 2026-12-05
status: complete
ci_gate: pending
---

# Phase 2 Plan 01: Vault and Import Tracer Summary

**One fake Plaud recording goes list → job → presigned GET → verified, read-only vault file → derived-safe query on JVM fakes; schema v1 (seven tables) is exported behind a working freeze gate; 15 synthetic fixtures are pinned; OggOpusReader runs Concentus-free in jvmCommon and a vault-committed Opus file decodes on the Mac player.**

## Performance

- **Duration:** 23 min (2026-12-05T14:39:20Z → 15:02:04Z)
- **Tasks:** 3/3 (Task 1 tracer, Task 2 schema/freeze, Task 3 Opus reader)
- **Files:** 50 changed outside binary fixtures (+3,241 / −12), plus 15 fixture files

## Accomplishments

- jvmCommon source set wired (form **A4**, explicit `dependsOn`), proven by a throwaway probe compiled for both `compileKotlinJvm` and `compileAndroidMain`.
- Catalog carries every Phase-2 library and the `room3` plugin alias. `:shared` applies room3 (`schemaDirectory("$projectDir/schemas")`) and kotlin-serialization.
- Schema v1 per C-03, DAOs with every method the plan lists, `openVaultDatabase` (bundled driver, IO context, no destructive fallback).
- `HttpClients`: six audiences, host allowlists, HTTPS only, no redirects, DELETE refused (one `http-guard-delete` marker line), Drive `/trash` and `trashed` bodies refused, `Authorization` refused on S3.
- `PlaudMcpClient`: initialize + `notifications/initialized`, `Mcp-Session-Id` and `MCP-Protocol-Version` echoed, JSON and SSE replies, `structuredContent`, `isError` mapping, the 16 MiB cap, one retry after a 401, `download_url` stripped at every depth.
- `VaultStore` commit order: fsync, then a one-pass SHA-256+MD5 read-back, size and ETag checks, then an atomic move or identical-file reuse, read-only, and a directory fsync. `VaultFs` is the only file with move/delete calls (markers `vault-commit-move`, `staging-discard`).
- `JobRunner` (one-UPDATE claim, 5-minute lease renewed every 60 s, owner-checked finish), `DownloadJob`, and `SyncEngine.syncOnce`: account binding, the different-account stop, then a page loop that upserts and enqueues after each page and writes `sync_state`.
- Schema JSON committed. `schema-freeze-check.sh` added. `MigrationTest` creates v1 from the JSON and opens it through the real factory. CI `build` now uses `fetch-depth: 0` and runs the freeze and fixture checks before Gradle.
- SpikeDatabase is test-only (commonTest; `kspJvmTest` and `kspAndroidDeviceTest`). Trigram tests unchanged: 9/9 on the JVM, and `:shared:assembleAndroidDeviceTest` builds.
- `OggOpusReader` moved to `shared/.../audio/`. `opusPacketSamples` (RFC 6716 §3.1) replaces the Concentus call and equals Concentus on 131,328 headers.

## Verification evidence (all re-run this session)

| Gate | Command | Result |
|---|---|---|
| Task 1 `<automated>` | verbatim block | exit 0; TracerE2ETest 3/3, IdsTest 3/3; `HttpClient(` only in `net/HttpClients.kt`; no `install(Logging)` |
| Task 2 `<automated>` | verbatim block | exit 0; `schema-freeze: ok (0 frozen files)`; MigrationTest 1/1, TrigramJvmTest 9/9; build job asserts pass |
| Task 3 `<automated>` | verbatim block | exit 0; VaultPlaybackTest 1/1, OpusPlayerTest 11/11, OpusTocParityTest 2/2; no `org.concentus` under `shared/src` |
| Full local lane | `scripts/gw check :androidApp:assembleDebug` | BUILD SUCCESSFUL. shared/jvmTest 18 (0 fail), desktopApp/jvmTest 30 (0 fail), androidApp/testDebugUnitTest 14 (0 fail); appNameScan clean, licenceHeaderScan clean, Licensee (3 tasks) pass |
| Device-test build | `scripts/gw :shared:assembleAndroidDeviceTest` | BUILD SUCCESSFUL |
| Fixtures | `shasum -a 256 -c SHA256SUMS` | 15/15 OK; every file ≤ 100 KB, 415,813 bytes in total; generator re-run with `--force` reproduced identical hashes |
| Privacy | `scripts/privacy-scan.sh` | `PRIVACY-SCAN hits=0` |
| CI Python self-tests | privacy, licence-header, ignore-rules, sdk-spike, plaud-probe | all ok |
| Mutation: URL strip | `stripDownloadUrls(o)` → `o` | `noUrlPersisted` FAILED; restored |
| Mutation: TOC count | Hybrid frame lengths swapped | `everyHeaderMatchesConcentus` FAILED; restored |

**Freeze-gate proof (scratch repo under the session scratchpad, script copied verbatim):**
```
--- clean clone:              schema-freeze: ok (1 frozen files)            rc=0
--- edited frozen file:       CHANGED: shared/schemas/x/1.json  … FAIL       rc=1
--- new version file only:    schema-freeze: ok (1 frozen files)            rc=0
--- frozen file missing:      CHANGED: shared/schemas/x/1.json  … FAIL       rc=1
--- no origin/main:           SCHEMA-FREEZE: error origin/main is not a known ref  rc=2
```

## Task Commits

1. **Task 1 (tracer):** `40fc746` feat(02-01): tracer — fake Plaud recording to a derived-safe vault file. Tracer feedback gate: the verify block was re-run end to end and passed, so the later tasks went ahead.
2. **Task 2:** `4acd6c6` feat(02-01): schema v1 export, freeze gate, migration harness; spike DB test-only
3. **Task 3:** `ccbeb80` feat(02-01): OggOpusReader in jvmCommon without Concentus; vault Opus plays on the Mac
4. **Rule 3 fix:** `0545639` fix(02-01): Licensee allowance for slf4j-api 2.0.20 (MIT, unmapped licence URL)

## Deviations from Plan

### Auto-fixed Issues

**1. [Rule 3 - Blocking] Licensee failed on slf4j-api brought in by the Ktor client**
- **Found during:** full `check` before SUMMARY.
- **Issue:** `org.slf4j:slf4j-api:2.0.20` declares licence "MIT" with the URL `https://opensource.org/license/mit`, which Licensee does not map to SPDX. That failed `licenseeJvm`, `licenseeAndroidDebug` and `licenseeAndroidRelease`.
- **Fix:** one version-pinned `allowDependency(...)` with a `because` reason in `desktopApp/build.gradle.kts` and `androidApp/build.gradle.kts`. The second file is not in the plan's `files_modified`, but it is a hub file already covered by `done_requires_ci_gate`.
- **Follow-up for 02-02:** its THIRD_PARTY.md "Phase 2 dependencies" bullet should list slf4j-api (MIT, transitive via Ktor) and this allowance.
- **Commit:** `0545639`

**2. [Rule 3 - Blocking] detect-secrets flagged Room's schema identity hash**
- **Found during:** the Task 2 commit (pre-commit hook).
- **Issue:** `1.json` carries a 32-hex `identityHash`, twice (the field and the `room_master_table` setup query). A generated, soon-frozen JSON file cannot carry an inline pragma.
- **Fix:** two exact-context `--exclude-lines` patterns in `.pre-commit-config.yaml`, matching the existing pinned-hash precedent. A 40-hex key shape elsewhere is still caught. `.secrets.baseline` filters were updated by the hook itself.
- **Commit:** `4acd6c6`

**3. [Rule 2 - Correctness] `Expectation.streamSha256` (optional, default null)**
- D-13's first criterion is that the read-back SHA-256 equals the hash of the received stream, but the C-04 `Expectation` had no field for that hash.
- The new field is additive: the plan's four-argument calls (such as VaultPlaybackTest) compile unchanged. DownloadJob passes the stream hash, and `verifyMethod` records `SHA`.
- **Commit:** `40fc746`

**4. [Scope note] Small additive choices**
- `SourceAccountDao.activeByKind`: needed for the C-07 different-account stop, which is in this plan's scope. No later plan edits that DAO.
- `JobDao.enqueue(kind, recordingId, nowMs)`: the DAO is commonMain and has no Clock.
- `RejectReason.TARGET_DAMAGED`: a same-name file with different bytes is never overwritten.
- `OpusCheck.kt` got no import: it does not reference `OggOpusReader`, so an unused import was not added.

**5. [Fixture spec] WAV/ALAC/FLAC fixtures are 8 kHz, 2 s**
- C-15's 48 kHz, 5 s source makes s16.wav 480 KB and f32.wav 960 KB, which breaks the 100 KB per-file cap.
- The generator resamples and trims those formats only. Every other fixture uses the C-15 source as written.
- The native Vorbis encoder is stereo-only, so `vorbis.ogg` is `-ac 2`.

## Known Stubs

| File | Line | Reason | Resolved by |
|---|---|---|---|
| `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt` | ext detection in `commit` | Only `OggS` is stored. Other formats are `Rejected(UNSUPPORTED_FORMAT)` because the plan's single path covers Plaud Ogg only (`ponytail:` comment) | 02-06 AudioSniffer (C-11) |

Out of scope by plan design (the "single path only" instruction):
- Range resume, If-Match, quarantine and backoff: 02-04.
- SyncOutcome guard values beyond OK/INCOMPLETE: 02-10.
- SSE, schema-drift and session-expiry handling depth: 02-10.

Both entries above are also appended to `.planning/WINDOWS.md`.

## CI gate (done_requires_ci_gate: true) — PENDING

- The branch has no upstream and no PR exists (`gh pr list --head gsd/phase-02-vault-and-import` returned `[]`).
- Push and PR open are outward actions (C-17) the executor was not asked to take.
- This plan counts as done only when the phase PR's full CI lane is green on a head containing `0545639`. Join an existing run with `gh run list --commit <sha>`.
- The CI changes in this plan (`fetch-depth: 0`, the freeze check, `sha256sum -c`) have not run on GitHub yet.

## Threat Flags

None beyond the plan's threat model. The new surfaces are the MCP and S3 clients and the vault writes, all in the register (T-02-01-1..5), and each is mitigated as planned:
- URL stripping is proven by `noUrlPersisted`.
- Audience allowlists are proven by `audiences`.
- The read-back SHA, size and ETag checks run before the move.
- The 16 MiB cap returns `ApiChanged`.
- The schema freeze gate is in CI.

## Self-Check: PASSED

All 10 key files present; commits 40fc746, 4acd6c6, ccbeb80, 0545639 exist.
