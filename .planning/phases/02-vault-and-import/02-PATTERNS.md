# Phase 2: vault-and-import - Pattern Map

**Mapped:** 2026-12-05
**Files analyzed:** 46 (new or modified, from 02-CONTEXT "Proposed plan shape" / "Existing Code Insights" and the 02-RESEARCH test map + Wave 0 list)
**Analogs found:** 33 / 46 (the rest have no analog and use RESEARCH / `_discuss/` patterns)

Path shorthand: `S/` = `shared/src`, `pkg` = `kotlin/com/markxailabs/markora`. All analog paths were checked with `git ls-files` (all tracked; no mirrors).
New shared production code goes in a new `jvmCommon` source set (JVM + Android; it does not exist yet, see `shared/build.gradle.kts:42-67`) unless it is pure Kotlin (commonMain).

## File Classification

| New/Modified File | Role | Data Flow | Closest Analog | Match |
|---|---|---|---|---|
| `S/jvmCommon/.../vault/VaultStore.kt` (merges ImportCopier + DropImport) | service | file-I/O | `androidApp/src/main/pkg/ImportCopier.kt` + `desktopApp/src/jvmMain/pkg/desktop/DropImport.kt` | exact |
| `S/jvmCommon/.../vault/DownloadJob.kt` (Range, If-Match, resume) | service | streaming / file-I/O | `DropImport.kt:40-58` (temp + fsync + atomic move) | role-match |
| `S/jvmCommon/.../vault/VaultVerify.kt` (SHA read-back, Ogg CRC/EOS, duration) | utility | file-I/O | `ImportCopier.kt:74-81` (`sha256Of`) + `desktopApp/.../player/OggOpusReader.kt:176` (`crc`) | exact |
| `S/jvmCommon/.../importer/AudioSniffer.kt` | utility | transform | `OggOpusReader.kt` header parsing (`le32`/`le64`, :182-186) | partial |
| `S/jvmCommon/.../importer/Importer.kt` (unified manual import) | service | file-I/O | `ImportCopier.kt:33-47` (`importStatus`) + `MainActivity.kt:33-49` | exact |
| `S/commonMain/.../db/*` (Room entities, DAOs, `MarkoraDatabase`, triggers, counts) | model | CRUD | `S/commonMain/pkg/spike/SpikeDatabase.kt` | exact |
| `S/jvmCommon/.../plaud/PlaudMcpClient.kt` | service | request-response (JSON + SSE) | `tools/plaud-probe/probe.py:102-121, 440-460` | role-match (Python ref, port) |
| `S/jvmCommon/.../plaud/PlaudTokenManager.kt` | service | request-response | `probe.py:426-437` (`refresh`) | role-match |
| `S/jvmCommon/.../auth/OAuthPkceFlow.kt` (DCR, PKCE, loopback) | service | request-response | `probe.py:85-87, 344-425` | role-match |
| `S/jvmCommon/.../net/HttpGuard.kt` (no DELETE/trash, bearer audience) | middleware | request-response | `probe.py:289-312` (`add_unredirected_header`, error classify) | partial |
| `S/jvmCommon/.../sync/SyncReconcile.kt`, `SyncGuard.kt` | service | batch | none | none |
| `S/jvmCommon/.../settings/KeyTestClient.kt` | service | request-response | `probe.py:289-312` (status-only verdicts) | partial |
| `S/commonMain/.../SecretStore.kt` (expect/interface) | config | - | `SpikeDatabase.kt:42-45` (expect object) | partial |
| `desktopApp/src/jvmMain/.../KeychainSecretStore.kt` (JNA) | provider | request-response | none | none |
| `androidApp/src/main/.../KeystoreSecretStore.kt` | provider | file-I/O | `ConsentMarker.kt` (fixed app-id dir) | partial |
| `S/jvmCommon/.../drive/DriveClient.kt`, `DriveInbox.kt` | service | request-response / batch | none (Ktor) | none |
| `S/commonMain/.../ui/Library*.kt`, `AdaptiveShell.kt`, `SyncBanner.kt`, `Settings*.kt` | component | event-driven | `S/commonMain/pkg/App.kt` + `ConsentScreen.kt` | role-match |
| `S/commonMain/pkg/App.kt` (modify: shell instead of status text) | component | event-driven | itself | - |
| `desktopApp/src/jvmMain/pkg/desktop/Main.kt` (modify: drop → Importer, Cmd+O) | controller | event-driven | itself :27-60 | - |
| `androidApp/src/main/pkg/MainActivity.kt` (modify: SEND_MULTIPLE → Importer) | controller | event-driven | itself :33-56 | - |
| `androidApp/src/main/AndroidManifest.xml` (SEND_MULTIPLE, dataExtractionRules, FGS, PlaybackService) | config | - | itself :7-27 | - |
| `androidApp/src/main/res/xml/data_extraction_rules.xml` | config | - | none | none |
| `androidApp/src/main/.../PlaybackService.kt` (Media3) | service | streaming | none | none |
| `desktopApp/src/jvmMain/.../player/AudioToolboxPlayer.kt` (FFM/JNA) | service | streaming | `desktopApp/.../player/OpusPlayer.kt` (Closeable player API) | role-match |
| `ImportCopier.kt`, `DropImport.kt` (delete after merge) | - | - | - | - |
| `S/commonMain/pkg/spike/SpikeDatabase.kt` (move to test-only) | test | - | - | - |
| `tools/plaud-probe/` + ci.yml step :73-74 (delete, 02-07) | - | - | - | - |
| `scripts/no-delete-scan.sh` | utility (gate) | batch | `scripts/app-name-scan.sh` | exact |
| `scripts/test_no_delete_scan.py` | test | batch | `scripts/test_privacy_scan.py` | exact |
| `scripts/schema-freeze-check.sh` | utility (gate) | batch | `scripts/app-name-scan.sh` | role-match |
| `build.gradle.kts` (root: `noDeleteScan` Exec) | config | - | itself :13-24 | exact |
| `shared/build.gradle.kts` (jvmCommon, Ktor, room3 plugin + `shared/schemas/`, ktor-client-mock, adaptive) | config | - | itself | - |
| `gradle/libs.versions.toml` | config | - | itself | - |
| `.github/workflows/ci.yml` (`desktop-macos` job, no-delete self-test, schema check `fetch-depth: 0`) | config | - | itself :22-81 | exact |
| `tools/make-audio-fixtures.sh`, `fixtures/audio/` + `SHA256SUMS` | utility | file-I/O | `OpusPlayerTest.kt:30-35` (ffmpeg via `Tools.run`) | partial |
| `S/jvmTest/pkg/fakes/FakePlaud.kt`, `FakeS3.kt`, `FakeDrive.kt` (Ktor MockEngine) | test | request-response | none | none |
| `S/jvmTest/pkg/vault/{DownloadJob,VaultCrash,VaultVerify}Test.kt` | test | file-I/O | `desktopApp/src/jvmTest/pkg/desktop/DropImportTest.kt` + `androidApp/src/test/pkg/ImportCopierTest.kt` | exact |
| `S/jvmTest/pkg/importer/{AudioSniffer,Importer}Test.kt` | test | file-I/O | `DropImportTest.kt` | exact |
| `S/jvmTest/pkg/db/{NoDeleteTrigger,CountsDao,Migration}Test.kt` | test | CRUD | `S/jvmTest/pkg/spike/TrigramJvmTest.kt` + `S/commonTest/pkg/spike/TrigramChecks.kt` | exact |
| `S/jvmTest/pkg/{auth,plaud,sync,net,settings,privacy,drive}/*Test.kt` | test | request-response | `tools/plaud-probe/test_probe.py` (cases to port) | role-match |
| `S/jvmTest/pkg/ui/{SyncBanner,Library,AdaptiveShell}UiTest.kt` | test | event-driven | `S/jvmTest/pkg/ConsentScreenTest.kt` | exact |
| `desktopApp/src/jvmTest/.../player/AudioToolboxPlayerTest.kt`, `KeychainSecretStoreTest.kt` | test | streaming | `desktopApp/src/jvmTest/pkg/desktop/player/OpusPlayerTest.kt` | role-match |
| `androidApp/src/test/.../{ManifestContract,BackupRules}Test.kt` | test | file-I/O (XML parse) | `ImportCopierTest.kt` (JUnit4 + TemporaryFolder) | partial |
| `androidApp/src/androidTest/.../{PlaybackService,KeystoreSecretStore}Test.kt` | test | device | `androidApp/src/androidTest/pkg/spike/AnthropicSdkSpikeTest.kt` | role-match |

## Pattern Assignments

### `vault/VaultStore.kt` (service, file-I/O) — merge target

**Analogs:** `androidApp/src/main/pkg/ImportCopier.kt`, `desktopApp/src/jvmMain/pkg/desktop/DropImport.kt` (DropImport.kt:13-14 explicitly says "Merge into one when Phase 2 adds that source set").

**Core: temp file → hash while streaming → fsync → atomic move to `<sha256>.<ext>`** (DropImport.kt:40-58):
```kotlin
fun importFile(src: Path, importDir: Path): Imported {
    Files.createDirectories(importDir)
    val md = MessageDigest.getInstance("SHA-256")
    val tmp = Files.createTempFile(importDir, "import-", ".part")
    try {
        val bytes = Files.newInputStream(src).use { DigestInputStream(it, md).use { d -> Files.copy(d, tmp, StandardCopyOption.REPLACE_EXISTING) } }
        FileChannel.open(tmp, StandardOpenOption.WRITE).use { it.force(true) }
        val sha = md.digest().toHexString()
        val target = importDir.resolve("$sha.${safeExt(src.fileName?.toString())}")
        val intact = Files.isRegularFile(target) && Files.size(target) == bytes && sha256Of(target) == sha
        if (!intact) Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE)
        return Imported(target, bytes, sha, Files.probeContentType(src) ?: "unknown")
    } finally {
        Files.deleteIfExists(tmp) // no-op after a successful move
    }
}
```
Use the `InputStream` variant for Android/content:// (ImportCopier.kt:55-72, `out.fd.sync()` at :61). Keep `safeExt` (ImportCopier.kt:13-19) and the WR-04 `isShareableScheme` gate (:26).

**No-delete conflict (planner must handle):** the `.part` cleanup (`tmp.delete()` ImportCopier.kt:70, `Files.deleteIfExists(tmp)` DropImport.kt:56) is a delete verb. `no-delete-scan.sh` needs a named allowlist entry for the vault temp-file cleanup only (and the stale-entry check from RESEARCH Wave 0), or the vault keeps partials for resume and never deletes (D-07 prefers keeping partials).

### `vault/VaultVerify.kt` (utility, file-I/O)
**Hash read-back** (ImportCopier.kt:74-81):
```kotlin
private fun sha256Of(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { s ->
        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    }
    return md.digest().toHexString()
}
```
**Ogg CRC/EOS + duration:** reuse `OggOpusReader` (desktopApp/.../player/OggOpusReader.kt:17 class, `pages`, `truncated`, `lastGranule`, `preSkip`; `crc()` :176). It lives in `desktopApp`; move it into `jvmCommon` so Android verify can use it (OpusPlayer stays desktop).

### `vault/DownloadJob.kt` (service, streaming)
Same commit order as VaultStore (`.part` → fsync → verify → move → mark safe). Resume = append to the `.part` with `Range: bytes=<len>-` + `If-Match`. Ktor; no analog for HTTP streaming. Error-classify pattern from probe.py:300-309 (5xx/429 → retry, 4xx → blocked; 403 on presigned → refetch URL, not counted).

### `importer/Importer.kt` (service, file-I/O)
**Outcome mapping + structured-concurrency rule** (ImportCopier.kt:33-47):
```kotlin
suspend fun importStatus(mime: String, ok: (String) -> Unit, fail: (String) -> Unit,
    copy: suspend () -> Pair<String?, Imported>): String = try {
    val (name, r) = copy()
    ok("IMPORT_OK mime=$mime bytes=${r.bytes} sha256=${r.sha256}")
    ...
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    fail("IMPORT_FAIL ${e.javaClass.simpleName}")
    "Import failed (${e.javaClass.simpleName})."
}
```
Log lines carry mime/bytes/sha only, never the display name (C-03). Display name is untrusted and used only for ext + title (MainActivity.kt:51-56).

### `db/*` (model, CRUD) — Room 3
**Analog:** `S/commonMain/pkg/spike/SpikeDatabase.kt` (whole file, 45 lines).
```kotlin
@Entity
@Fts5(tokenizer = FtsOptions.TOKENIZER_TRIGRAM)
data class SpikeSegmentFts(@PrimaryKey @ColumnInfo(name = "rowid") val rowId: Long, val text: String)

@Database(entities = [SpikeSegmentFts::class], version = 1, exportSchema = false)
@ConstructedBy(SpikeDatabaseConstructor::class)
abstract class SpikeDatabase : RoomDatabase() { abstract fun dao(): SpikeDao }

@Suppress("KotlinNoActualForExpect")
expect object SpikeDatabaseConstructor : RoomDatabaseConstructor<SpikeDatabase> {
    override fun initialize(): SpikeDatabase
}
```
Change for Phase 2: `exportSchema = true` + room3 Gradle plugin + `shared/schemas/` (shared/build.gradle.kts:77-82 currently says "No Room Gradle plugin"). KSP per target stays (`kspJvm`, `kspAndroid`, :79-82). No-delete triggers: create in a `RoomDatabase.Callback`/migration and re-assert after migration (D-15). No `@Delete` DAO methods.

### `plaud/PlaudMcpClient.kt` (service, JSON + SSE)
**Port of** probe.py:102-121 (reply parser) and :440-460 (call headers):
```python
if content_type.split(";")[0].strip().lower() == "text/event-stream":
    for line in body.splitlines() + [""]:
        if line.startswith("data:"): data.append(line[6:] if line[5:6] == " " else line[5:])
        elif not line.strip() and data: msgs.append(json.loads("\n".join(data))); data = []
...
h = {"Accept": "application/json, text/event-stream"}
if self.proto:   h["MCP-Protocol-Version"] = self.proto
if self.session: h["Mcp-Session-Id"] = self.session
```
Match by `id`; `error` → typed error (RpcError). JSON cap (probe `JSON_CAP`, RESEARCH: 16 MiB). Read-only tool enum.

### `plaud/PlaudTokenManager.kt`
**Port of** probe.py:426-437: refresh grant with `client_id` + `resource`; the old RT is never sent again. Add single-flight `Mutex` and persist-new-before-use (D-02, T-14). `FakePlaud` must implement replay detection so the test can go red (RESEARCH pitfall 6).

### `auth/OAuthPkceFlow.kt`
PKCE S256 from probe.py:81-87 (`b64url`, `pkce_challenge`); DCR `register` :344; `authorize` loopback :352-411 (`is_loopback` :205). Check `state` before `error`.

### `net/HttpGuard.kt`
probe.py:296-297 sends the bearer via `add_unredirected_header` (never follows a redirect with it). Kotlin: one client factory that refuses `DELETE` and Drive trash/`files.update(trashed)`, and attaches the bearer only for the pinned host. Logging rule: `e::class.simpleName` + status only (ImportCopier.kt:45).

### UI components (`Library*`, `AdaptiveShell`, `SyncBanner`, `Settings*`)
**Analog:** `S/commonMain/pkg/App.kt` + `ConsentScreen.kt` — state hoisted as params (`App(consentAccepted, onAccept, status)`), name from `AppConfig.APP_NAME` (generated, shared/build.gradle.kts:17-31). Never a literal product name (app-name-scan). Every state = word + icon (measured-interface rule).

### `desktopApp/.../Main.kt` (modify)
Drop path already exists (Main.kt:37-49): consent gate `canDrop`, `DragData.FilesList.readFiles()`, `withContext(Dispatchers.IO)`. Replace `importDropped(uri, dir.resolve("import"))` with the shared `Importer`. Data dir from `ConsentMarker.dataDir()` (ConsentMarker.kt:13-14: fixed `com.markxailabs.markora`, never APP_NAME).

### `androidApp/.../MainActivity.kt` (modify)
Keep the `AndroidViewModel` owning the job (MainActivity.kt:29-49, survives fold/unfold, WR-05). Add `ACTION_SEND_MULTIPLE` and a batch cap; keep the `content://` gate.

### `AndroidManifest.xml` (modify)
Existing share filter (:20-25) — add a sibling `SEND_MULTIPLE` filter with `audio/*`; add `android:dataExtractionRules="@xml/data_extraction_rules"` next to `allowBackup="false"` (:8); no `android:process`.

### `KeychainSecretStore` / `KeystoreSecretStore`
No analog. Service/alias name = frozen app id `com.markxailabs.markora` (same rule as ConsentMarker.kt:9,14). Android file in `noBackupFilesDir`.

### `player/AudioToolboxPlayer.kt`
Mirror `OpusPlayer`'s shape: `Closeable`, `decodeAll()` stats (`samples`, `seconds`, `truncated`), seek — so tests can be written like OpusPlayerTest.kt:49-58.

## Shared Patterns

### Gate script (exit 0 clean / 1 hit / 2 error) — `no-delete-scan.sh`, `schema-freeze-check.sh`
**Source:** `scripts/app-name-scan.sh:1-24`
```bash
set -uo pipefail
cd "$(dirname "$0")/.." || { echo "APP-NAME-SCAN: error cd"; exit 2; }
git grep --untracked -n -F -e "$value" -- shared androidApp desktopApp '*.kts' ':!gradle.properties'
rc=$?
case $rc in
  0) echo "APP-NAME-SCAN: FAIL ..."; exit 1 ;;
  1) echo "APP-NAME-SCAN: clean"; exit 0 ;;
  *) echo "APP-NAME-SCAN: error $rc"; exit 2 ;;
esac
```
Pitfall P2 (comment :4): `git grep` exits 0 on a match.

### Wiring a gate into `check`
**Source:** `build.gradle.kts:13-24`
```kotlin
val appNameScan = tasks.register<Exec>("appNameScan") {
    workingDir = layout.projectDirectory.asFile
    commandLine("bash", "scripts/app-name-scan.sh")
}
tasks.named("check") { dependsOn(appNameScan, licenceHeaderScan) }
```

### Python red/green self-test of a scan
**Source:** `scripts/test_privacy_scan.py:1-60` — throwaway git repos under `tempfile.mkdtemp()` with `atexit` cleanup, isolated `ENV` (`GIT_CONFIG_NOSYSTEM`, `GIT_CONFIG_GLOBAL=os.devnull`, `GIT_CEILING_DIRECTORIES`), planted values assembled from pieces at run time so the test file never trips the scan itself (:4, :19-34). Run as `python3 -I`.

### CI job shape
**Source:** `.github/workflows/ci.yml:49-58` — SHA-pinned actions with tag comment, `timeout-minutes`, temurin 21, `gradle/actions/setup-gradle`. New `desktop-macos` job copies this with `runs-on: macos-latest` and `REQUIRE_MACOS_AUDIO=1 ./gradlew :desktopApp:jvmTest`; self-tests go in the `secrets` job (:40-47). Delete the plaud-probe step (:73-74) in the same commit as `tools/plaud-probe/`.

### Shared test body on JVM + device
**Source:** `S/commonTest/pkg/spike/TrigramChecks.kt:14-32` (abstract `newDb()`, `withDb { }` with `runTest` + `finally close`) and `S/jvmTest/pkg/spike/TrigramJvmTest.kt:6-11`:
```kotlin
class TrigramJvmTest : TrigramChecks() {
    override fun newDb(): SpikeDatabase =
        Room.inMemoryDatabaseBuilder<SpikeDatabase> { SpikeDatabaseConstructor.initialize() }
            .setDriver(BundledSQLiteDriver())
            .build()
}
```
Remember: commonTest reaches Android only via `androidDeviceTest` (RESEARCH pitfall 2).

### Vault/import tests
**Source:** `desktopApp/src/jvmTest/pkg/desktop/DropImportTest.kt:13-57` — temp dir per test, FIPS "abc" vector with `// pragma: allowlist secret` (:13), asserts "no temp file left behind" via `listDirectoryEntries()` (:33), torn + same-size-wrong existing file replaced (:47-57), safeExt table (:60-72). Port these cases into `VaultVerifyTest` before deleting the twin tests.

### Compose UI tests
**Source:** `S/jvmTest/pkg/ConsentScreenTest.kt:10-33` — `@OptIn(ExperimentalTestApi::class)`, `androidx.compose.ui.test.v2.runComposeUiTest`, `setContent { ... }`, `onNodeWithText(..).assertExists()/performClick()`, `waitForIdle()`.

### Audio fixtures from ffmpeg
**Source:** `OpusPlayerTest.kt:30-35` (`Tools.run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", ...)`). CI already installs ffmpeg with libopus (ci.yml:62-65); the macOS job needs `brew install ffmpeg` if fixtures are generated at test time.

### Privacy / logging
Log class name + status only, never message/URL/body/display name (ImportCopier.kt:40-46, MainActivity.kt:40). Evidence via `tools/evidence.sh <file> "<claim>" -- <cmd>` (exits 3 on a secret pattern).

## No Analog Found

| File | Role | Data Flow | Reason |
|---|---|---|---|
| `fakes/FakePlaud.kt`, `FakeS3.kt`, `FakeDrive.kt` | test | request-response | No Ktor client or MockEngine use yet (ktor-client-okhttp is test-only in the catalog) |
| `sync/SyncReconcile.kt`, `SyncGuard.kt` | service | batch | No sync logic exists; use D-03..D-06 |
| `drive/DriveClient.kt`, `DriveInbox.kt` | service | request-response | No Drive code; built to the 02-06 spike result |
| `KeychainSecretStore.kt` (JNA) | provider | - | No JNA/FFM code yet |
| `KeystoreSecretStore.kt` | provider | - | No Keystore code yet |
| `PlaybackService.kt` (Media3) | service | streaming | No Android playback yet |
| `res/xml/data_extraction_rules.xml` | config | - | No res/xml dir yet |
| WorkManager / FGS download worker | service | batch | None |

## Metadata

**Analog search scope:** `shared/`, `androidApp/`, `desktopApp/` (excluding vendored `org/concentus`, `sonic`), `scripts/`, `tools/`, `.github/workflows/`, root Gradle files
**Files scanned:** 22 read in full or in part
**Pattern extraction date:** 2026-12-05
