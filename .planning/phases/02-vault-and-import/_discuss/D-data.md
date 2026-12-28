# D-data — Data model / vault integrity specialist (Phase 2)

Slice: D-05, D-06, D-07, D-09, D-12, D-13, D-14, D-15. Lens: local vault + Room 3 DB.
Author: data-model architect, 2026-12-05. Read-only on the repo except this file.

## Facts re-verified at source for this resolution

| Fact | Where I read / measured it |
|---|---|
| `kotlin.uuid.Uuid.Companion.generateV7()` and `generateV7NonMonotonicAt(Instant)` exist in stdlib 2.4.21 (common `kotlin.uuid`); no v5/v8 generator | `javap` on `~/.gradle/caches/.../kotlin-stdlib-2.4.21.jar` (`Uuid$Companion`, `UuidV7Generator`). Opt-in annotation (`@ExperimentalUuidApi`) not visible via javap: the compiler will say |
| `androidx.room3:room3-testing(-jvm)` 3.0.3 and `androidx.room3.gradle.plugin` 3.0.3 are published | `https://dl.google.com/android/maven2/androidx/room3/group-index.xml` (fetched 2026-12-05) |
| Room 3 compiler emits `PRAGMA foreign_keys = ON`; runtime sets `PRAGMA recursive_triggers = 1`, WAL/TRUNCATE, `synchronous` NORMAL/FULL; `clearAllTables` uses `PRAGMA defer_foreign_keys` + `DELETE` | `strings` over `room3-compiler` and `room3-runtime-jvm-3.0.3.jar` in the Gradle cache |
| Today's DB is a spike only: in-memory, `exportSchema = false`, no Room Gradle plugin | `shared/src/commonMain/.../spike/SpikeDatabase.kt:16,37`; `shared/build.gradle.kts` last block ("No Room Gradle plugin") |
| `:shared` has targets `android {}` + `jvm()`, no `jvmCommon` (P1 D-15) | `shared/build.gradle.kts`; `01-CONTEXT.md:117` |
| Import twins: hash-named copy, fsync before rename, existing target re-verified; directory entry NOT fsynced (`ponytail:` note) | `androidApp/.../ImportCopier.kt:55-72`; `desktopApp/.../DropImport.kt:40-58` |
| Only 3 delete/replace call sites in production sources today, all temp-file cleanup in the two import twins | `git grep` over `shared/src/*Main*`, `androidApp/src/main`, `desktopApp/src/*Main*`: `ImportCopier.kt:70`, `DropImport.kt:45` (`REPLACE_EXISTING` on the temp), `DropImport.kt:56` |
| Mac data dir is `~/Library/Application Support/com.markxailabs.markora` (frozen ID, never APP_NAME) | `desktopApp/.../ConsentMarker.kt:13-14`; P1 D-18 (`01-CONTEXT.md:130`) |
| Android imports land in `filesDir/import`; manifest `allowBackup="false"`, no `hasFragileUserData` | `MainActivity.kt:44`; `AndroidManifest.xml:7-8` |
| `scripts/app-name-scan.sh` fails on the case-sensitive literal `Markora` in `shared`/`androidApp`/`desktopApp` | `scripts/app-name-scan.sh:18` → name classes `VaultDatabase` etc.; the lowercase file name `markora.db` (frozen-ID token) passes |
| Scans run as Gradle `Exec` tasks inside `check`, each with a red/green Python self-test in the CI quick job | `build.gradle.kts:14-24`; `.github/workflows/ci.yml:44-47`; `scripts/test_licence_header_scan.py` |
| Plaud `get_recording(file_id, include_downloads=true)` returns `contents[]` with `content_type` AUDIO / AUDIO_TRANSCODED, `download_available`, `download_url`, `download_expires_at`; duration in `metadata.duration_ms`; the probe prefers AUDIO over AUDIO_TRANSCODED; file size is NOT given by Plaud (the probe measured `bytes`) | `tools/plaud-probe/probe.py:502-506, 550, 661-674` |
| `list_recordings` reply fields: `coverage,next,next_cursor,recordings,schema_version,sources`; `coverage` was never interpreted | G1-ingest.md (`FACT paging`); `probe.py` has no `coverage` handling |
| Presigned URL is a bearer capability (no Authorization header), lifetime 3600 s, re-download byte-identical, no checksum from Plaud | `probe.py:475`; G1 `presigned.lifetime_s`, `redownload.identical`, BRIEF facts |
| STATE.md wording: "no delete path for audio in v1, enforced by an automated check from Phase 2" (BRIEF locks it as "ever") | `.planning/STATE.md:70`; BRIEF.md:18 |

---

## D-05 — Incremental strategy

**Selected:** **Full cursor-paged `list_recordings` diff on every sync pass. No `get_changes` in Phase 2.**
- Each pass pages `list_recordings` until neither `next` nor `next_cursor` is set. Every page is upserted in its own transaction as it arrives (discovery is idempotent: deterministic ids, D-09), so a new recording starts downloading before paging ends.
- `get_recording` (metadata + downloads) is called only for items that are new, have a changed `updated_at_ms` (vs `recording.sourceUpdatedAtMs`), or have no SAFE audio yet.
- The pass collects the set of seen `file_id`s in memory. Only a **complete** pass (last page reached, no error, `coverage` acceptable, see below) may update counts and the `remoteGoneAtMs` flags (D-06 guards).
- Watermark storage = `sync_state` row per account (D-15): `lastStartedAtMs`, `lastCompletedAtMs`, `lastOutcome`, `lastRemoteCount`, `maxRemoteCount`. No cursor is persisted, so there is no lost-cursor state to recover from: a crash mid-pass is simply "the next pass starts from page 1".
- `coverage` gate: the field exists in every `list_recordings` reply (G1) but its meaning is unknown. The first real-account run must log its value (not secret). Until its meaning is known, a pass counts as complete only if `coverage` equals the value seen on the first known-good full pass. Any other value → outcome `INCOMPLETE`, shown, no tombstoning. (This may also explain the 9-vs-10 gap.)

**Rationale:**
- SC-1 needs the *full* remote set to match counts and to detect remote removals. An incremental feed cannot prove completeness: a missed change event is a silent miss, the core-value failure (gray-areas D-05 "Missed recordings are the core-value failure").
- `get_changes` was never called (G1 `FACT incremental: get_changes exposed (not called)`), so its semantics are unverified. Building the only ingest path on it fails the Permanence Rule.
- Cost is trivial: one page held all 9 recordings (G1 `pages_read=1`). Even at 2,000 recordings and roughly 50 per page, that is about 40 small JSON-RPC calls per pass.

**Claude's discretion:** page size (if the tool takes one), whether `get_recording` calls run with small concurrency, and the exact `coverage` comparison once its value is seen. `ponytail:` add `get_changes` as an *accelerator in front of* the full pass only once a pass is measured above about 10 s or 100 calls. The full pass remains the daily truth.

## D-06 — Count reconciliation and zero-recordings alert

**Selected:** all counts are computed from the DB. Alerts come from `sync_state.lastOutcome`, never from in-memory state.

Counts for one Plaud account `:a`:
```sql
-- remote: distinct file_ids returned by the last COMPLETE pass
SELECT lastRemoteCount, maxRemoteCount, lastOutcome FROM sync_state WHERE accountId = :a;
-- in library (mirrors Plaud 1:1; includes duplicateOf rows, excludes removed-from-Plaud)
SELECT COUNT(*) FROM recording WHERE sourceKind='PLAUD_MCP' AND sourceAccountId=:a AND remoteGoneAtMs IS NULL;
-- safe
SELECT COUNT(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
 WHERE r.sourceKind='PLAUD_MCP' AND r.sourceAccountId=:a AND r.remoteGoneAtMs IS NULL AND b.localLostAtMs IS NULL;
-- kept after removal from Plaud (never deleted here)
SELECT COUNT(*) FROM recording WHERE sourceKind='PLAUD_MCP' AND sourceAccountId=:a AND remoteGoneAtMs IS NOT NULL;
```
Outcomes, written in the same transaction that ends a pass:

| Condition (complete pass unless noted) | `lastOutcome` | Effect |
|---|---|---|
| inLibrary == remote and remote > 0 | `OK` | Counts shown as "Plaud N · in library N · safe S" |
| remote == 0 and (`maxRemoteCount` > 0 or inLibrary > 0) | `ZERO_ALERT` | Visible alert (SYNC-05). **No tombstoning.** `lastRemoteCount` is not overwritten |
| remote == 0 and never seen > 0 (first connect) | `EMPTY_UNCONFIRMED` | Visible notice "Plaud returned no recordings". Never shown as success |
| the pass would mark more than max(3, 20%) of inLibrary as removed | `DROP_ALERT` | Alert; no tombstoning this pass |
| inLibrary != remote after the upserts (impossible by construction) | `MISMATCH` | Alert naming both numbers; this is a bug signal |
| paging error / unknown `coverage` / auth failure | `INCOMPLETE` / `ERROR` / `AUTH_BLOCKED` | Visible; counts are not updated |

- `remoteGoneAtMs` is set only by an `OK` complete pass and cleared when the item reappears. It is a flag: audio and row stay forever (D-14).
- `maxRemoteCount` is monotonic: `MAX(old, remote)`.
- **9-vs-10 gap:** the DB can only reconcile against what the API returns. The Plaud-app number is a human attestation. To make the gap explainable without another probe, store each item's raw Plaud JSON (`recording.sourceMetaJson`, D-15) and the pass's `coverage`/`sources` values (`sync_state.lastListMetaJson`). The SC-1 evidence must match the app list against the API list item by item (operator: 7 own + 3 Plaud samples = 10, G1 note). Whether samples appear in the API is MEASUREMENT UNAVAILABLE today.

**Rationale:** SC-1 ("count matches", "zero raises a visible alert instead of reporting success"); PITFALLS "Looks Done But Isn't" checklist: "the count in our app equals the count in the Plaud app/device after sync". Deriving every number from rows means the UI cannot claim something the DB does not prove.

**Claude's discretion:** alert wording and placement (D-24/D-25 owners; use a non-hue channel such as icon + text), the drop threshold, and whether `EMPTY_UNCONFIRMED` gets a "report" affordance.

## D-07 — Download pipeline

**Selected:** one durable `DOWNLOAD_AUDIO` job per Plaud recording (D-15 `job`), checkpointed through phases. Every attempt fetches a fresh URL. Range resume, then a single verification pass from disk. The file is committed only after verification.

Per attempt (job holds a lease):
1. **Fresh URL:** `get_recording(file_id, include_downloads=true)`. Pick `AUDIO`, else `AUDIO_TRANSCODED` (`recording.audioVariant` records which; a later pass re-checks for `AUDIO`). Require `download_available`. **Presigned URLs are never persisted** (not in DB, job rows, logs or crash reports): they are bearer capabilities (`probe.py:475`).
2. **Space check:** `usableSpace(vaultDir) >= expected + 64 MiB`, where expected = `Content-Length`/`Content-Range` total, else 20 MB/h × duration. Failure → `BLOCKED(DISK_FULL)` (D-12).
3. **Stream** to `vault/staging/<jobId>.part`. If the part exists: `Range: bytes=<len>-` with `If-Match: <etag from job.remoteRef>`. Expect `206` with a matching `Content-Range`. A `200` (range ignored) or `412` (object changed) → discard the part and restart from 0. Network drops keep the part.
4. **URL expiry:** a `403` on (re)request → back to step 1 immediately. This does not count as an attempt; give up after 3 consecutive 403s on fresh URLs (`AUTH`/`REMOTE` error). An in-flight GET that started before expiry normally completes (S3 authenticates at request time; UNVERIFIED for this bucket).
5. **Complete:** byte count == expected total. `fsync` the part.
6. **Verify** (D-13), one sequential read of the file *from disk*.
7. **Checkpoint:** `job.phase=VERIFIED, job.resultRef=<sha256>` (commit) **before** the rename.
8. **Commit file:** rename the part to `vault/audio/<sha256>.<ext>` (if the target exists and re-verifies, discard the part instead; if the target exists but is corrupt, replace it atomically, WR-03 rule). Then **fsync the directory**.
9. **Commit DB:** one transaction: `INSERT OR IGNORE audio_blob`, `UPDATE recording SET audioSha256`, `job.state=DONE`.

- Crash at any step → the lease expires → the job resumes from `phase`. If it resumes with `phase=VERIFIED` and the content file exists → re-verify it and do step 9 only.
- **Retry:** transient errors (network, 5xx, timeouts) back off exponentially from 30 s to 6 h. After 8 attempts → `FAILED`, visible with Retry. Every sync pass re-arms `FAILED` downloads at most once per 24 h, so a recording is never silently abandoned. Auth errors → `BLOCKED(AUTH)` (D-02 owner). Verification failure → discard the part and re-download. Two verification failures in a row → `FAILED(VERIFY)`.
- **Network policy:** any network, no Wi-Fi-only setting in Phase 2 (15.36 MB/h, G1). `ponytail:` add the setting if anyone asks.
- **Manual imports** (share sheet / drag-drop / Drive inbox) use the same `VaultStore.ingest` steps 5-9, with `staging/<uuidv7>.part`. A share URI grant does not survive process death, so a share import is not a durable job: it completes or fails visibly, and its part is discarded.

**Rationale:** G1: presigned lifetime 3600 s, re-download identical, no checksum, no rate-limit headers. WR-03 (`01-REVIEW.md:161-172`): fsync before rename, re-verify existing. Steps 7-9 put file durability strictly before the DB claim, so a lost WAL transaction can only *regress* a row to not-safe (it re-adopts), never the reverse. The Phase 1 directory-entry gap (`ImportCopier.kt:66-67` `ponytail:`) was acceptable only because nothing recorded safety then. Phase 2 records it, so the directory fsync becomes mandatory.

**Claude's discretion:** download concurrency (suggest 2), chunk size, backoff constants, and the directory-fsync primitive per platform (Android `android.system.Os.open(dir, O_RDONLY)` + `Os.fsync`; JVM `FileChannel.open(dir, READ).force(true)`). Whether that triggers `F_FULLFSYNC` on macOS is UNVERIFIED; the D-13 reconciliation backstops it.

## D-09 — Recording identity and dedupe

**Selected:** **identity = natural source key, and the primary key is derived from it deterministically**, so two devices converge without coordination.
- `recording.id = UUIDv8-SHA256(NS_RECORDING, name)` (RFC 9562 §5.8, name-based example in Appendix B.2), with `name` =
  - `plaud:<externalUserId>/<file_id>` for Plaud recordings (account-scoped: file-id uniqueness across Plaud accounts is unproven, and a name frozen too narrow cannot be widened later),
  - `file:<sha256>` for manual imports (share / drag-drop / picker),
  - `drive:<driveFileId>` for Drive-inbox items. "Processed" lives here, so Markora never writes or deletes on Drive (D-18).
- `NS_RECORDING` and the name formats are frozen constants forever (T-01). Folders mirrored from Plaud use `plaud-folder:<externalUserId>/<folder_id>` under `NS_FOLDER`.
- Everything without a natural key (local folders, jobs) uses `Uuid.generateV7()`.
- The deterministic PK is the real uniqueness. `UNIQUE(sourceKind, sourceAccountId, sourceKey)` backs it up for Plaud/Drive rows (account NOT NULL there). For `FILE_IMPORT` the account is NULL and SQLite treats NULLs as distinct, so the PK (`file:<sha256>`) alone enforces it.
- **Same audio, two sources:**
  - Manual import whose sha256 already has a Recording → no new row. Result `AlreadyInLibrary(recordingId)`: the UI says so and opens it. Not silent, no merge.
  - Plaud item whose verified sha256 equals an existing Recording's (any kind) → the Plaud row stays (Plaud counts stay 1:1, D-06) with `duplicateOfId = <existing>`. It is hidden from default library views and shown as "Same audio as …". Never merged, never deleted; reversible by clearing the column.
- **Re-download is byte-identical** (G1): same sha256 → the content file and blob already exist → no-op.
- If Plaud ever serves *different* bytes for the same file_id (new ETag / `updated_at_ms`): new blob, `recording.audioSha256` repointed, and the old blob row and file are kept (`audio_blob.firstRecordingId` keeps the provenance).

**Rationale:**
- With random v7 ids, Mac and Android each create their own row for the same Plaud file_id. Phase 8 would then have to re-key every child row (transcripts, segments, summaries) to merge them. A natural-key id makes that problem impossible, and it costs about 10 lines of SHA-256 code we already have (`ImportCopier.kt:58`). This is the Permanence Rule's exact case: cheap now, very expensive to retrofit.
- ARCHITECTURE.md Data Model: "Unique (sourceKind, sourceId); dedupe also by audioHash" (`ARCHITECTURE.md:284`). The sketch only says "dedupe also by audioHash". The duplicateOf rule above is what "dedupe" means here without silent merges.
- v8 over v5: avoids SHA-1 and reuses SHA-256; RFC 9562 explicitly sanctions SHA-256 name-based v8.

**Claude's discretion:** generating `NS_RECORDING`/`NS_FOLDER` (one-time random v4 constants committed with a "never change" comment), where the helper lives, and an `AlreadyInLibrary` toast vs. navigation.

## D-12 — Vault layout

**Selected:**

| | Android | macOS |
|---|---|---|
| Vault root | `context.filesDir/vault/` (internal, credential-encrypted, app-private) | `~/Library/Application Support/com.markxailabs.markora/vault/` (same dir as `ConsentMarker.dataDir()`) |
| Audio | `vault/audio/<sha256>.<ext>` | same |
| Staging | `vault/staging/*.part` (same filesystem, so rename is atomic) | same |
| DB | `context.getDatabasePath("markora.db")` | `.../com.markxailabs.markora/db/markora.db` |

- **Content-addressed name `<sha256 lowercase>.<ext>`, with `ext` derived from the bytes** (magic-byte sniff, D-16: `opus` if the Ogg stream starts with an `OpusHead`, else `ogg`, `mp3`, `m4a`, `wav`), never from the display name. Identical bytes therefore always get one file name. Today's `safeExt(displayName)` (`ImportCopier.kt:16-19`) could give one sha two names (`.ogg` and `.opus`); it is retired for vault naming.
- **The path is derived, never stored**: `audio_blob` keeps `sha256` + `ext`, and `VaultFs.pathOf(sha, ext)` computes the path. No absolute paths in the DB (the Android `filesDir` and the Mac home differ per user and per restore).
- **Original bytes, no transcode, ever.** The sha256 is over exactly the bytes received.
- **Flat directory.** `ponytail:` fine to tens of thousands of files on f2fs/ext4/APFS; shard as `audio/ab/<sha>` only if a listing is ever measured slow (a rename-only migration).
- **Android uninstall** (PITFALLS Pitfall 5 #3): add `android:hasFragileUserData="true"` (API 29+), so uninstall asks the user whether to keep app data. Not `getExternalFilesDir` (also wiped on uninstall, weaker isolation) and not MediaStore (other apps can read or delete it). The real second copy is Plaud cloud (never deleted) plus Drive in Phase 5.
- **Disk full:** no eviction, ever (eviction would be a delete; D-14). A download or import that cannot fit → `BLOCKED(DISK_FULL)` / visible import failure. The staging part is kept for resume. A banner reads "Storage full: N recordings waiting to download". The sync pass and app open re-check space and re-arm. An `ENOSPC` `IOException` mid-write maps to the same state. A DB `SQLITE_FULL` on the commit leaves the row not-safe, and the D-13 reconciliation adopts the file later.
- **Phase 1 leftovers:** files under `filesDir/import/` (Android) and the desktop import dir are adopted once by `VaultStore.ingest` (re-hash, then move into `vault/audio`). D-32 owns the code move.

**Rationale:** "Audio is the irreplaceable asset" (gray-areas D-12). A derived path cannot drift from the hash. One frozen-ID data dir follows P1 D-18. `allowBackup="false"` already keeps it out of cloud backup (`AndroidManifest.xml:8`). Device-to-device transfer of the vault and DB to a new phone would be *desirable* for audio and contains no secrets; D-26 owns the data-extraction rules and must not exclude `vault/` without reason.

**Claude's discretion:** the exact headroom constant and whether `staging/` cleanup of orphan parts (no non-terminal job with that id) runs at startup. Orphan parts are deleted only through `VaultFs.discardStaging` (D-14).

## D-13 — "Safe" state machine and display

**Selected:** **SAFE is structural, not a status flag.** An `audio_blob` row exists only for a verified file, and `recording.audioSha256` is set only in the same transaction that inserts the blob (D-07 step 9).
```
SAFE  ⇔  recording.audioSha256 IS NOT NULL  AND  audio_blob.localLostAtMs IS NULL
```
Pre-safe display states are derived from the `DOWNLOAD_AUDIO` job; no second state column can drift:

| Display | Source of truth |
|---|---|
| Waiting | no hash; job `QUEUED` or `WAITING_REMOTE` (with `nextRunAtMs`) |
| Downloading n% | job `RUNNING`, `phase=DOWNLOADING`, `progressDone/progressTotal` |
| Checking | job `RUNNING`, `phase in (VERIFYING, VERIFIED)` |
| Safe | the invariant above |
| Needs attention (reason) | job `FAILED` / `BLOCKED` with `errorKind` (DISK_FULL, AUTH, VERIFY, REMOTE) |
| Missing on this device | hash set but `localLostAtMs` set; a re-download job is enqueued for Plaud sources |

**What "verified" means when Plaud gives no hash.** One sequential read of the fsynced file from disk computes all of these. SAFE requires every check that applies:
1. **Stored == received:** the SHA-256 read back from disk equals the digest computed over the bytes as received (for a resumed download, received = the re-hashed part prefix + the streamed tail). This catches application write and resume bugs. The read is likely served from the page cache, so it does not prove the platter; the scrub backstop below covers that.
2. **Size:** bytes on disk == `Content-Range`/`Content-Length` total (truncation).
3. **Server digest, opportunistic:** if the S3 `ETag` matches `^"?[0-9a-f]{32}"?$` (single-part upload), the MD5 must equal it. A multipart ETag (`…-N`) is skipped. `audio_blob.verifyMethod` records which checks ran. Whether Plaud's objects are single-part is UNVERIFIED: the first real download logs the ETag *shape*.
4. **Encoder-side integrity for Ogg** (all Plaud audio, G1 `container: ogg`): every Ogg page CRC32 checks out, and the last page has the EOS flag. This is a device-to-disk end-to-end check, independent of S3. Duration from the final granule (minus OpusHead pre-skip) vs Plaud `duration_ms`: a mismatch is recorded as a warning on the blob, not a failure (G1 showed exact matches; a stable mismatch means Plaud's metadata, not our copy, is off). Reuse the Phase 1 Ogg page reader (P1 D-25).
5. For non-Ogg manual imports: checks 1-2 against the source stream, plus D-16's decode probe.

- **Rejected: a second download to compare.** G1 already proved re-downloads are byte-identical. A second copy of the same S3 object adds no independent evidence beyond checks 3-4 and doubles traffic.
- **MD5 is stored now** (`audio_blob.md5`), because Phase 5 SC-1 compares the Drive `md5Checksum` against the local checksum. Computing it in the same pass is free; computing it later means re-reading every file.
- **Reconciliation backstop** (every app start, plus before playback of an item): for each SAFE row, does the file exist and is `size == sizeBytes`? If not → set `localLostAtMs` (the UI says "Missing on this device") and enqueue a re-download for Plaud sources. A full re-hash scrub can come later as a job kind (`ponytail:` add when Phase 5's restore drill needs it). It can heal the file, never delete the row.
- **Display (measured-interface rule, non-hue channel):** each state gets a distinct icon shape + text label (for example a shield-check icon + "Safe", a down-arrow ring with % + "Downloading", a warning triangle + reason). Never colour alone. D-24/D-25 own the visuals; the state set and its derivation above are the contract.

**Rationale:**
- SC-3: "safe only after its local SHA-256 checksum is verified. An interrupted download is never marked safe." With a structural invariant, an interrupted download *cannot* produce a blob row: the row is written only after step 8.
- PITFALLS Pitfall 5: "Never mark backed-up without a checksum match"; warning sign "no hash column in the schema".

**Claude's discretion:** icons, copy, the duration-warning tolerance, and how often the reconciliation runs on large libraries (`ponytail:` a size stat per row is microseconds; thousands of rows is fine).

## D-14 — Automated no-delete check

**Selected:** four layers. Each one is proven red by an automated test in CI.

1. **Architectural:**
   - `VaultStore` has only `ingest`, `open`, `verify`, `reconcile`: no delete, remove, evict, purge or clear.
   - The one file-removal primitive is `private fun discardStaging(p)` in `VaultFs.kt`. It `require`s `p.parent == stagingDir && p.name.endsWith(".part")`.
   - All filesystem writes, moves and deletes under `vault/` live in `VaultFs.kt`.
   - The Plaud MCP client takes a `PlaudTool` **enum** of the read-only tools it uses (for example `LIST_RECORDINGS, GET_RECORDING, GET_RECORDING_STATUS, GET_CURRENT_USER, LIST_FOLDER`), never a free string. Calling a write tool would require editing that enum, and the scan watches it. All 16 server tools are read-only today (G1 `mcp.tools`).
   - The Drive client exposes no delete/trash method.
2. **Database:** triggers created on every open with `CREATE TRIGGER IF NOT EXISTS`, idempotent and immune to Room migrations:
   ```sql
   CREATE TRIGGER IF NOT EXISTS no_delete_recording BEFORE DELETE ON recording
     BEGIN SELECT RAISE(ABORT, 'recording rows are never deleted'); END;
   CREATE TRIGGER IF NOT EXISTS no_delete_audio_blob BEFORE DELETE ON audio_blob
     BEGIN SELECT RAISE(ABORT, 'audio_blob rows are never deleted'); END;
   CREATE TRIGGER IF NOT EXISTS audio_blob_immutable BEFORE UPDATE OF sha256, md5, sizeBytes, ext ON audio_blob
     BEGIN SELECT RAISE(ABORT, 'audio_blob identity is immutable'); END;
   CREATE TRIGGER IF NOT EXISTS recording_never_unsafe BEFORE UPDATE OF audioSha256 ON recording
     WHEN OLD.audioSha256 IS NOT NULL AND NEW.audioSha256 IS NULL
     BEGIN SELECT RAISE(ABORT, 'a safe recording cannot lose its audio'); END;
   ```
   Room sets `recursive_triggers = 1` (verified in room3-runtime). So `INSERT OR REPLACE`'s implicit delete, and `clearAllTables()`'s `DELETE`, also abort.
3. **Static scan `scripts/no-delete-scan.sh`** as Gradle `Exec` `:noDeleteScan` in `check`, the same shape as `licence-header-scan.sh` (exit 0/1/2, `git grep --untracked -n -I -E`). It covers production sources only: `shared/src/*Main*/`, `androidApp/src/main/`, `desktopApp/src/*Main*/`. Test source sets, `*.md` and the scanner plus its self-test are excluded.
   - File: `\.delete\(\)`, `deleteIfExists`, `Files\.delete\b`, `deleteRecursively`, `deleteOnExit`, `\bunlink\b`, `Os\.remove`, `TRUNCATE_EXISTING`, `setLength\(`, `REPLACE_EXISTING`, `ATOMIC_MOVE`, `renameTo\(`.
   - Platform: `deleteDocument`, `ContentResolver`-style `\.delete\(` calls, `createDeleteRequest`, `createTrashRequest`, `ProcessBuilder`, `Runtime\.getRuntime\(\)\.exec`.
   - SQL: `DELETE\s+FROM\s+[\x60"]?(recording|audio_blob)`, `DROP\s+(TABLE|TRIGGER)`, `@Delete`, `OnConflictStrategy\.REPLACE`.
   - Room: `clearAllTables`, `fallbackToDestructiveMigration`, `deleteDatabase`.
   - Network: `HttpMethod\.Delete`, `client\.delete\(`, `"DELETE"`, `trashed`, string literals matching `(delete|trash|remove|purge|erase)_[a-z_]*` (MCP tool-name shape).
   - **Allowlist by marker, not by file:** a hit passes only if its line carries `// no-delete-scan: staging-only` *and* it is in `VaultFs.kt`. The scan also asserts the marker count equals a constant in the script (expected: 1 discard + 1 rename/replace site per platform actual). A new allowed site is therefore a reviewed one-line change to the script, never a silent addition.
   - Today's 3 hits (`ImportCopier.kt:70`, `DropImport.kt:45,56`) move into `VaultFs.kt` (D-32).
4. **Proof it goes red:**
   - `scripts/test_no_delete_scan.py`, added to the CI quick job next to `test_licence_header_scan.py`. Trigger strings are assembled at run time. It plants every pattern in a temp repo and expects exit 1 for each; expects 0 for a correctly marked `VaultFs.kt` site; expects 1 for a marked site outside `VaultFs.kt`; expects 1 for marker-count drift.
   - JVM tests in `:shared:jvmTest`:
     - `DELETE FROM recording`, `DELETE FROM audio_blob`, `clearAllTables()` and `INSERT OR REPLACE` over an existing recording all throw;
     - reflection over `VaultStore` and every `@Dao` finds no method named `delete|remove|evict|purge|clear|drop`;
     - `PlaudTool.entries` contains no write verb;
     - `discardStaging` refuses a path in `vault/audio`.

**Rationale:**
- SC-3: "an automated check proves the codebase has no path that deletes audio from the device or Plaud cloud".
- PITFALLS warning sign "Any code path that calls delete" and checklist "grep for delete calls".
- A grep alone is bypassable by an alias. The architecture (one primitive, enum tools, triggers) makes the grep's job small, and the triggers hold even if a pattern slips past the grep.
- Plaud cloud side: the server exposes only read tools (G1), and the client cannot name others.

**Claude's discretion:** exact regexes (they must pass the self-test), the marker constant, and whether `Job` rows may be deleted. Recommended: no delete of anything in Phase 2. Old job rows are tiny; `ponytail:` a housekeeping delete on `job` alone can be allowlisted later with its own marker.

## D-15 — Room 3 schema v1

**Selected:** one `@Database VaultDatabase` (`version = 1`, `exportSchema = true`) in `:shared` commonMain on `BundledSQLiteDriver`, `JournalMode.WRITE_AHEAD_LOGGING`, FKs on (Room-generated pragma). The spike DB stays separate until D-32 retires it.

**Conventions:**
- Ids are `TEXT` canonical lowercase UUID (36 chars). Times are `INTEGER` epoch ms, UTC.
- Enums are `TEXT` names, never ordinals: a reorder must never re-mean old rows.
- Every FK child column is indexed. No `CASCADE` anywhere; `RESTRICT` on audio-bearing parents.
- Column names are camelCase (Room default); table names are snake_case via `tableName`.
- Uuid ⇄ String uses a `@TypeConverter`, unless Room 3 maps `kotlin.uuid.Uuid` natively (planner checks).

**`source_account`**

| column | type | notes |
|---|---|---|
| id | TEXT PK | v7 |
| kind | TEXT NOT NULL | `PLAUD_MCP` (later `GOOGLE_DRIVE`) |
| externalUserId | TEXT NOT NULL | Plaud `get_current_user.id`; not a secret, stays on device |
| region | TEXT NULL | e.g. `ap-southeast-1` |
| apiBase | TEXT NOT NULL | `https://mcp.plaud.ai` |
| label | TEXT NULL | display |
| connectedAtMs | INTEGER NOT NULL | |
| disconnectedAtMs | INTEGER NULL | disconnect = flag; rows are never deleted (recordings reference them) |
| | | UNIQUE(kind, externalUserId) |

Tokens, client id and secrets: **never here**. The SecretStore key is derived from `source_account.id` (D-26/D-28).

**`sync_state`** (one row per account; the watermark): `accountId TEXT PK FK→source_account`, `lastStartedAtMs`, `lastCompletedAtMs`, `lastOutcome TEXT` (D-06 set), `lastRemoteCount INTEGER`, `maxRemoteCount INTEGER NOT NULL DEFAULT 0`, `lastListMetaJson TEXT NULL` (`schema_version`/`coverage`/`sources` of the last pass), `lastErrorKind TEXT NULL`.

**`folder`**

| column | type | notes |
|---|---|---|
| id | TEXT PK | v8(`plaud-folder:<externalUserId>/<id>`) if mirrored, else v7 |
| name | TEXT NOT NULL | |
| parentId | TEXT NULL FK→folder RESTRICT | indexed; nesting depth is D-23's call |
| sourceKind | TEXT NOT NULL | `LOCAL` / `PLAUD_MCP` |
| sourceAccountId | TEXT NULL FK→source_account | indexed |
| sourceKey | TEXT NULL | Plaud folder id; UNIQUE(sourceKind, sourceAccountId, sourceKey) (NULLs distinct = fine for LOCAL) |
| createdAtMs | INTEGER NOT NULL | |
| deletedAtMs | INTEGER NULL | tombstone, only if D-23 lets users remove folders |
| nameHlc / parentHlc / deletedHlc | TEXT NULL | only for the fields Phase 2 makes user-editable (see HLC below) |

**`audio_blob`** (rows exist only for verified files)

| column | type | notes |
|---|---|---|
| sha256 | TEXT PK | 64 lowercase hex |
| md5 | TEXT NOT NULL | for the S3 ETag now, the Drive `md5Checksum` in Phase 5 |
| sizeBytes | INTEGER NOT NULL | |
| ext | TEXT NOT NULL | sniffed; the path is derived |
| mime | TEXT NOT NULL | sniffed |
| durationMs | INTEGER NULL | measured from the container where possible |
| verifiedAtMs | INTEGER NOT NULL | |
| verifyMethod | TEXT NOT NULL | e.g. `sha256-readback,size,etag-md5,ogg-crc-eos` |
| verifyWarning | TEXT NULL | e.g. `duration-mismatch:<api>/<measured>` |
| firstRecordingId | TEXT NULL | provenance (no FK, avoids an insert-order cycle) |
| localLostAtMs | INTEGER NULL | set by reconciliation; cleared on heal |

**`recording`**

| column | type | notes |
|---|---|---|
| id | TEXT PK | v8 natural-key id (D-09) |
| sourceKind | TEXT NOT NULL | `PLAUD_MCP` / `FILE_IMPORT` / `DRIVE_INBOX` |
| sourceAccountId | TEXT NULL FK→source_account RESTRICT | indexed |
| sourceKey | TEXT NOT NULL | file_id / sha256 / driveFileId; **UNIQUE(sourceKind, sourceAccountId, sourceKey)** |
| title | TEXT NOT NULL | source title / display name (D-10) |
| recordedAtMs | INTEGER NOT NULL | indexed (timeline) |
| durationMs | INTEGER NULL | source-reported |
| audioVariant | TEXT NULL | `PLAUD_AUDIO` / `PLAUD_AUDIO_TRANSCODED` / `USER_FILE` |
| audioSha256 | TEXT NULL FK→audio_blob(sha256) RESTRICT | indexed; **set iff SAFE** |
| duplicateOfId | TEXT NULL FK→recording RESTRICT | indexed |
| folderId | TEXT NULL FK→folder RESTRICT | indexed; one folder per recording (D-23 may override) |
| folderHlc | TEXT NULL | if users can re-file in Phase 2 |
| sourceUpdatedAtMs | INTEGER NULL | Plaud `updated_at_ms`; the version for Plaud-owned fields |
| sourceSchemaVersion | TEXT NULL | |
| sourceMetaJson | TEXT NULL | raw Plaud item JSON. **The planner must strip any `download_url`** (T-05) |
| remoteGoneAtMs | INTEGER NULL | removed from source; never deleted here |
| discoveredAtMs | INTEGER NOT NULL | |

**`job`** (generic, local-only; Phase 3 STT reuses it unchanged)

| column | type | notes |
|---|---|---|
| id | TEXT PK | v7 |
| kind | TEXT NOT NULL | `DOWNLOAD_AUDIO` now |
| recordingId | TEXT NULL FK→recording RESTRICT | indexed |
| dedupeKey | TEXT NOT NULL | e.g. `plaud:<file_id>`; **UNIQUE(kind, dedupeKey)** → re-enqueue is a no-op; a retry resets the same row |
| state | TEXT NOT NULL | `QUEUED, RUNNING, WAITING_REMOTE, DONE, FAILED, BLOCKED` (ARCHITECTURE Pattern 1) |
| phase | TEXT NULL | kind-specific checkpoint (`FETCHING_URL, DOWNLOADING, VERIFYING, VERIFIED`) |
| attempt | INTEGER NOT NULL DEFAULT 0 | |
| nextRunAtMs | INTEGER NOT NULL | index (state, nextRunAtMs) |
| leaseOwner | TEXT NULL | deviceId + process instance |
| leaseUntilMs | INTEGER NULL | expiry = crash recovery |
| progressDone / progressTotal | INTEGER NULL | |
| remoteRef | TEXT NULL | download: S3 ETag; STT: provider job id. **Never a URL** |
| resultRef | TEXT NULL | download: verified sha256 (written before the rename) |
| errorKind | TEXT NULL | `NETWORK, AUTH, DISK_FULL, VERIFY, REMOTE` |
| errorDetail | TEXT NULL | scrubbed; no URL, token or file name (C-03) |
| createdAtMs / updatedAtMs | INTEGER NOT NULL | |

**HLC (Permanence Rule applied precisely):**
- A field gets a per-field HLC column **in the same migration that first makes it user-editable**, and every write of that field sets it in the same transaction. Pre-Phase-8 edits are thereby clocked; data written without a clock can never be clocked later.
- Phase 2 needs HLC only for what its UI edits: expected `recording.folderHlc` plus `folder.nameHlc/parentHlc/deletedHlc` if D-23 ships local folders.
- No blanket `updatedHlc` on every row. Plaud-owned fields are versioned by `sourceUpdatedAtMs` (Plaud is the authority), and immutable rows (`audio_blob`) need no clock.
- Encoding: fixed-width, lexicographically ordered TEXT `<wallMs 15-digit decimal>-<counter 4 hex>-<deviceId>`, monotonic per device (~30 lines: `max(now, last)+counter`).
- `deviceId` = v7 generated at first launch and stored *outside* the DB in a file. Android: `noBackupFilesDir`, so a device-to-device copy of the DB cannot clone it. Mac: the data dir.
- Row-level `updatedHlc` would lose one of two different-field edits at the first Phase 8 merge. Per-field columns do not.
- The op log (`SyncOp`) is Phase 8 and is seeded from these columns.

**Migration discipline (lands in Phase 2 even though only v1 exists):**
- Apply the Room Gradle plugin `androidx.room3` 3.0.3 with `room3 { schemaDirectory("$projectDir/schemas") }`. `shared/schemas/<fqcn>/1.json` is committed.
- **A schema JSON merged to `main` is immutable.** Gate `scripts/schema-freeze-check.sh`: fails if any `shared/schemas/**/<n>.json` that exists on `origin/main` differs in the PR. It runs in CI with full history, next to the other scans. Any entity change → `version+1` plus an `AutoMigration` or a manual `Migration`.
- `room3-testing-jvm` 3.0.3 `MigrationTestHelper` in `:shared:jvmTest`:
  - Phase 2 ships the "create v1 from the exported JSON, insert fixture rows through raw SQL, open with the real `VaultDatabase`, validate" test;
  - every later version adds a step `n→n+1` that also checks fixture data survived;
  - the triggers (D-14) are re-asserted after migration.
- The bundled SQLite is the same build on both platforms (P1 D-24), so a JVM migration test is representative. A device run is not required per migration.
- **Never** `fallbackToDestructiveMigration*` (banned by the D-14 scan).

**Rationale:**
- ARCHITECTURE.md Data Model + Pattern 1 (`ARCHITECTURE.md:204-215, 278-302`), trimmed to what Phase 2 writes. The sketch's `AudioBlob.localPath?`/eviction is dropped: eviction is a delete, against the locked no-delete rule. `driveFileId` is added in Phase 5 by migration, the first real exercise of the gate.
- No `owner_id`/tenant columns: "Adding `owner_id` at launch is one migration" (`ARCHITECTURE.md:357`).
- Job is generic now because Phase 3 SC-2 (resume without a second submission) needs exactly `remoteRef` + lease.

**Claude's discretion:** TypeConverter vs native Uuid, Kotlin property names, extra indexes for D-24 filters (for example `(sourceKind, recordedAtMs)`; add when a query plan shows a scan), and whether the triggers run from `RoomDatabase.Callback.onOpen` or a dedicated open hook (must be every open, not only `onCreate`).

---

## T-NN trust contracts (other plans must honour)

- **T-01 Identity.** Recording/Folder ids from natural keys = `UUIDv8-SHA256(NS, name)` with the frozen namespaces and names `plaud:<externalUserId>/<file_id>`, `file:<sha256>`, `drive:<driveFileId>`, `plaud-folder:<externalUserId>/<id>`. All other ids are `Uuid.generateV7()`. Ids are TEXT lowercase. Namespaces and name formats never change (Phase 8 convergence).
- **T-02 SAFE invariant.** SAFE ⇔ `recording.audioSha256 NOT NULL AND audio_blob.localLostAtMs IS NULL`. Only `VaultStore` inserts `audio_blob` or sets `audioSha256`, and only after: fsynced bytes, read-back SHA-256 == received digest, size match, applicable source checks (ETag-MD5 when single-part, Ogg CRC + EOS), rename to the content name, and directory fsync. No status column may claim safety.
- **T-03 No delete.** No code deletes `recording`/`audio_blob` rows, files under `vault/audio`, Plaud data or Drive files. The only removal primitive is `VaultFs.discardStaging(*.part in vault/staging)`. Triggers + `:noDeleteScan` + its red/green self-test enforce this. A new allowed site = a marker-count change to the script.
- **T-04 Vault layout.** `vault/audio/<sha256>.<ext>`, ext sniffed from bytes, path derived not stored. Nothing outside `VaultFs` reads or writes `vault/` paths directly; players open audio via `VaultStore.open(sha)`.
- **T-05 No persisted URLs.** Presigned download URLs are fetched per attempt and never stored (DB, `sourceMetaJson`, job rows, logs).
- **T-06 Schema freeze.** Exported schemas are committed; a merged version JSON is immutable; every bump ships a migration + a `MigrationTestHelper` step on JVM. No destructive fallback.
- **T-07 HLC per editable field.** A user-editable field ships with its HLC column, written in the same transaction as the edit. Plaud-owned fields are versioned by `sourceUpdatedAtMs`.
- **T-08 Reconciliation.** Counts and `remoteGoneAtMs` change only on a complete pass. Zero and large-drop passes alert and never tombstone. `remoteGoneAtMs` never hides audio permanently or deletes anything.
- **T-09 Job table.** One row per `(kind, dedupeKey)`. Lease expiry is crash recovery. A checkpoint (`phase`, `resultRef`) is committed before each irreversible filesystem step. Phase 3 reuses the table as is.
- **T-10 Disk full.** Never evict. `BLOCKED(DISK_FULL)`, staging kept, visible banner, re-armed on app open and on each sync pass.

## Canonical refs

- `.planning/ROADMAP.md` Phase 2 SC-1, SC-3; Phase 5 SC-1 (md5) and SC-3 (restore hashes); Phase 8 (two-device sync)
- `.planning/research/ARCHITECTURE.md:186-215` (Pattern 1 job), `:238-259` (Pattern 5, HLC, tombstones), `:278-302` (Data Model), `:349-357`
- `.planning/research/PITFALLS.md:103-125` (Pitfall 5), `:316-330` (checklist)
- `.planning/phases/01-proof-gates-and-scaffold/evidence/G1-ingest.md` (paging fields, presigned, re-download identical, 9 vs 10 note)
- `.planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md:161-172` (WR-03)
- `tools/plaud-probe/probe.py:474-506, 550, 661-674` (download, content selection, duration)
- `androidApp/src/main/kotlin/com/markxailabs/markora/ImportCopier.kt`, `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/DropImport.kt`, `.../ConsentMarker.kt:13-14`
- `scripts/licence-header-scan.sh` + `scripts/test_licence_header_scan.py` (scan pattern to copy); `build.gradle.kts:14-24`
- RFC 9562 §5.7 (v7), §5.8 + Appendix B.2 (v8 name-based SHA-256)
- `https://dl.google.com/android/maven2/androidx/room3/group-index.xml` (room3-testing, gradle plugin 3.0.3)

## Open questions (not answered by any governing doc)

1. **`coverage` semantics** in `list_recordings`, and whether Plaud sample recordings are listed: needs the first real-account pass to log `coverage`/`sources` and an item-by-item match against the Plaud app (closes the 9-vs-10 gap).
2. **ETag shape** on Plaud's S3 objects (single-part MD5 vs multipart) and **Range support** on the presigned URL: measure on the first real download (log the shape and the status code only).
3. **macOS durability of `FileChannel.force(true)`** (`fsync` vs `F_FULLFSYNC`): UNVERIFIED; the D-13 reconciliation is the backstop.
