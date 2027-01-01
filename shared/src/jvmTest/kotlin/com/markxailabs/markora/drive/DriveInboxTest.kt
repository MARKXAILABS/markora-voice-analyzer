package com.markxailabs.markora.drive

import androidx.room3.useReaderConnection
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.DriveInboxState
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeDrive
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.AudioDecodeCheck
import com.markxailabs.markora.importer.DecodeCheckResult
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.importer.RefuseReason
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_NAME
import com.markxailabs.markora.vault.VaultStore
import io.ktor.http.Url
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The shared Drive inbox (02-17 Task 1; C-03 ledger, C-04 verify, C-11 importer, C-14 algorithm; D-09, D-18): a
 * Drive file id → ledger row → the real importer with Drive's MD5 as the vault expectation → a vault recording,
 * on FakeDrive, a real VaultStore and a real Room database. Every test also proves the Drive traffic it caused
 * was GETs plus at most the one folder create (T-02-17-2).
 */
class DriveInboxTest {
    private val fixtures: Path = Paths.get(System.getProperty("markora.fixtures"))
    private fun fixture(name: String): ByteArray = Files.readAllBytes(fixtures.resolve(name))

    /** A well-formed md5Checksum that matches none of the fixtures (a corrupted or swapped Drive file). */
    private val WRONG_MD5 = "e".repeat(32)

    /** Records the ledger state of the file under decode, so a test can see FETCHING while the bytes are staged. */
    private class StateProbe : AudioDecodeCheck {
        var probe: (suspend () -> String?)? = null
        val seen = CopyOnWriteArrayList<String?>()
        override suspend fun check(path: String, ext: String): DecodeCheckResult {
            probe?.let { seen += it() }
            return DecodeCheckResult.Playable(5_000)
        }
    }

    private class World(root: Path) {
        val clock = TestClock()
        val s3 = FakeS3()
        val drive = FakeDrive()
        val net = FakeNet(FakePlaud(s3Host = s3.host), s3, drive)
        val http = HttpClients(net.engine)
        val browser = FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { drive.approve(it) }
        val auth = LoopbackDriveAuth(
            browser,
            InMemorySecretStore(),
            http,
            drive.clientId,
            drive.clientSecret,
            clock,
        )
        val client = DriveClient(http, auth)
        val dataDir: Path = root.resolve("data")
        val vault = VaultStore(dataDir, clock)
        val db = openVaultDatabase(root.resolve("vault.db"))
        val decode = StateProbe()
        val appScope = CoroutineScope(SupervisorJob())
        val importer = Importer(vault, db, decode, clock, appScope)
        val dao = db.driveInboxDao()
        val inbox = DriveInbox(client, importer, dao, clock)

        fun api() = net.log.filter { it.host == FakeDrive.API_HOST }
        fun media() = api().filter { it.method == "GET" && parseQueryString(it.query)["alt"] == "media" }
        fun quarantined(): List<Path> = dataDir.resolve("vault/quarantine").let { if (it.exists()) it.listDirectoryEntries() else emptyList() }
        suspend fun recordings(): Long = db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM recording") { it.step(); it.getLong(0) } }
        suspend fun run(vararg ids: String) = inbox.importFiles(ids.map { client.getMeta(it) })
    }

    private fun world(block: suspend World.() -> Unit) = runBlocking {
        val w = World(createTempDirectory("drive-inbox"))
        try {
            w.auth.connect()
            w.block()
            assertOnlyGetsAndOneCreate(w)
        } finally {
            w.appScope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin()
            w.db.close()
        }
    }

    private fun assertOnlyGetsAndOneCreate(w: World) {
        val api = w.api()
        val posts = api.filter { it.method == "POST" }
        assertTrue(api.all { it.method == "GET" || it.method == "POST" }, "only GETs and the folder create: ${api.map { it.method }}")
        assertTrue(posts.size <= 1, "at most one folder create")
        posts.forEach {
            assertEquals(FakeDrive.FILES_PATH, it.path)
            assertTrue(it.body.contains("\"mimeType\":\"${DriveClient.FOLDER_MIME}\""), "the only POST creates a folder")
        }
        assertTrue(api.none { it.path.endsWith("/trash") || it.body.contains("trashed") })
    }

    @Test
    fun importOneId() = world {
        val bytes = fixture("opus.ogg")
        drive.addFile("drv1", "Meeting notes.ogg", listOf("inbox1"), bytes, "audio/ogg")
        decode.probe = { dao.byId("drv1")?.state }

        // A first sighting is NEW.
        dao.upsertSeen("drv0", "00000000000000000000000000000000", 1, clock.nowMs())
        assertEquals(DriveInboxState.NEW.name, dao.byId("drv0")?.state)

        val r = run("drv1")
        assertEquals(InboxRunResult(1, 0, 0, 0), r)
        assertEquals(listOf<String?>(DriveInboxState.FETCHING.name), decode.seen, "FETCHING while the bytes are staged")
        val row = assertNotNull(dao.byId("drv1"))
        val expectedId = Ids.fromNaturalKey("drive:drv1")
        assertEquals(DriveInboxState.IMPORTED.name, row.state)
        assertEquals(expectedId, row.recordingId)
        assertEquals(drive.files["drv1"]!!.md5, row.md5)
        assertEquals(bytes.size.toLong(), row.sizeBytes)
        val rec = assertNotNull(db.recordingDao().getById(expectedId))
        assertEquals(SourceKind.DRIVE.name, rec.sourceKind)
        assertEquals("drv1", rec.sourceKey)
        assertEquals("Meeting notes", rec.title, "title from the sanitised Drive name")
        val sha = assertNotNull(rec.audioSha256, "safe: the recording holds its audio")
        val blob = assertNotNull(db.audioBlobDao().get(sha))
        assertNull(blob.localLostAtMs)
        assertEquals(drive.files["drv1"]!!.md5, blob.md5)
        assertTrue(blob.verifyMethod.split('+').contains("ETAG"), "Drive's md5Checksum was checked: ${blob.verifyMethod}")
        assertTrue(Files.exists(vault.pathFor(sha, blob.ext)))
        assertEquals(1, media().size)
    }

    /**
     * MO-CR-02, D-05: a file was recorded when it was created in Drive, whether the folder's list, the Picker or a later try brings it.
     * Where Drive does not say when, its arrival stands there, and that is no time before it arrived: it waits for a yes.
     */
    @Test
    fun recordedWhenItWasCreatedInDrive() = world {
        drive.addFile("listed", "a.ogg", listOf("inbox1"), fixture("opus.ogg"), "audio/ogg", createdTime = "2024-03-05T06:07:08.090Z")
        drive.addFile("picked", "b.mp3", listOf("anywhere"), fixture("cbr.mp3"), createdTime = "2024-03-05T11:37:08+05:30")
        drive.addFile("silent", "c.mp3", listOf("anywhere"), fixture("vbr-id3.mp3"))
        drive.addFile("odd", "d.wav", listOf("anywhere"), fixture("s16.wav"), "audio/wav", createdTime = "yesterday")
        assertEquals(InboxRunResult(1, 0, 0, 0), inbox.importFiles(client.listChildren("inbox1")))
        drive.pickedIds = listOf("picked", "silent", "odd")
        assertEquals(InboxRunResult(3, 0, 0, 0), inbox.importPicked(auth))
        val seen = listOf("listed", "picked", "silent", "odd").map { assertNotNull(db.recordingDao().getById(Ids.fromNaturalKey("drive:$it"))) }
        assertEquals(listOf(1_709_618_828_090, 1_709_618_828_000, clock.now, clock.now), seen.map { it.recordedAtMs })
        assertEquals(List(4) { clock.now }, seen.map { it.discoveredAtMs }, "here since now")
    }

    @Test
    fun md5Mismatch() = world {
        drive.addFile("bad1", "a.mp3", listOf("inbox1"), fixture("cbr.mp3"), listedMd5 = WRONG_MD5)
        val r = run("bad1")
        assertEquals(InboxRunResult(0, 1, 0, 0), r)
        val row = assertNotNull(dao.byId("bad1"))
        assertEquals(DriveInboxState.REJECTED.name, row.state)
        assertEquals(DriveInbox.MD5_MISMATCH, row.reason)
        assertNull(row.recordingId)
        assertEquals(0, recordings(), "no recording for bytes that fail Drive's MD5")
        assertEquals(1, quarantined().size, "the bad copy is quarantined, not discarded")
        assertTrue(dataDir.resolve("vault/audio").let { !it.exists() || it.listDirectoryEntries().isEmpty() })
    }

    @Test
    fun noReimport() = world {
        drive.addFile("drv1", "a.mp3", listOf("inbox1"), fixture("cbr.mp3"))
        drive.addFile("bad1", "b.mp3", listOf("inbox1"), fixture("vbr-id3.mp3"), listedMd5 = WRONG_MD5)
        run("drv1", "bad1")
        assertEquals(2, media().size)
        val again = run("drv1", "bad1")
        assertEquals(InboxRunResult(0, 0, 0, 2), again)
        assertEquals(2, media().size, "an IMPORTED or REJECTED row with the same MD5 is never downloaded again")
        assertEquals(1, recordings())
    }

    @Test
    fun md5ChangedRetries() = world {
        drive.addFile("drv1", "a.ogg", listOf("inbox1"), fixture("opus.ogg"), "audio/ogg")
        run("drv1")
        val first = assertNotNull(dao.byId("drv1")?.recordingId)
        val firstSha = db.recordingDao().getById(first)?.audioSha256

        // The user replaced the file's content in Drive: same id, new md5Checksum.
        drive.addFile("drv1", "a.ogg", listOf("inbox1"), fixture("cbr.mp3"))
        val meta = client.getMeta("drv1")
        dao.upsertSeen("drv1", meta.md5Checksum, meta.size, clock.nowMs())
        assertEquals(DriveInboxState.NEW.name, dao.byId("drv1")?.state, "a changed MD5 goes back to NEW")

        assertEquals(InboxRunResult(1, 0, 0, 0), inbox.importFiles(listOf(meta)))
        val row = assertNotNull(dao.byId("drv1"))
        assertEquals(DriveInboxState.IMPORTED.name, row.state)
        assertEquals(meta.md5Checksum, row.md5)
        val second = assertNotNull(row.recordingId)
        assertNotEquals(first, second, "different hashes are never merged (D-09)")
        assertEquals(2, recordings())
        assertEquals(firstSha, db.recordingDao().getById(first)?.audioSha256, "the first version keeps its audio")
        assertEquals(SourceKind.DRIVE.name, db.recordingDao().getById(second)?.sourceKind)
        assertEquals(2, media().size)
    }

    @Test
    fun googleNativeSkipped() = world {
        drive.addFile("doc1", "Plan", listOf("inbox1"), null, "application/vnd.google-apps.document")
        drive.addFile("fold1", "Sub", listOf("inbox1"), null, DriveClient.FOLDER_MIME)
        val r = run("doc1", "fold1")
        assertEquals(InboxRunResult(0, 2, 0, 0), r)
        for (id in listOf("doc1", "fold1")) {
            val row = assertNotNull(dao.byId(id))
            assertEquals(DriveInboxState.REJECTED.name, row.state)
            assertEquals(RefuseReason.NOT_AUDIO.name, row.reason)
        }
        assertEquals(0, media().size, "Google-native files are never downloaded")
        assertEquals(0, recordings())
    }

    @Test
    fun sameAudioAsImport() = world {
        val bytes = fixture("cbr.mp3")
        val shared = importer.import(listOf(ImportSource({ bytes.inputStream() }, "shared.mp3"))).outcomes.single()
        val existing = assertIs<ImportOutcome.Imported>(shared).recordingId
        drive.addFile("drv1", "same.mp3", listOf("inbox1"), bytes)
        assertEquals(InboxRunResult(1, 0, 0, 0), run("drv1"))
        val row = assertNotNull(dao.byId("drv1"))
        assertEquals(DriveInboxState.IMPORTED.name, row.state)
        assertEquals(existing, row.recordingId, "the ledger points at the recording already holding these bytes")
        assertEquals(1, recordings(), "no new row for audio already in the library (D-09)")
        assertNull(db.recordingDao().getById(Ids.fromNaturalKey("drive:drv1")))
    }

    @Test
    fun networkErrorNeedsAttention() = world {
        drive.addFile("drv1", "a.mp3", listOf("inbox1"), fixture("cbr.mp3"))
        drive.mediaFailures.set(1)
        assertEquals(InboxRunResult(0, 0, 1, 0), run("drv1"))
        val row = assertNotNull(dao.byId("drv1"))
        assertEquals(DriveInboxState.NEEDS_ATTENTION.name, row.state)
        assertEquals(DriveInbox.NETWORK, row.reason)
        assertEquals(0, recordings())

        assertEquals(InboxRunResult(1, 0, 0, 0), run("drv1"), "the next run imports it")
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("drv1")?.state)
        assertNull(dao.byId("drv1")?.reason)
        assertEquals(1, recordings())
    }

    @Test
    fun onlyGetsAndOneCreate() = world {
        // Every path the inbox can take, plus the folder find-or-create twice.
        val inboxName = "${AppConfig.APP_NAME} Inbox"
        val folder = client.findOrCreateAppFolder(inboxName)
        assertEquals(folder.id, client.findOrCreateAppFolder(inboxName).id)
        drive.addFile("ok1", "a.mp3", listOf(folder.id), fixture("cbr.mp3"))
        drive.addFile("bad1", "b.mp3", listOf(folder.id), fixture("vbr-id3.mp3"), listedMd5 = WRONG_MD5)
        drive.addFile("doc1", "c", listOf(folder.id), null, "application/vnd.google-apps.document")
        drive.addFile("txt1", "d.mp3", listOf(folder.id), fixture("text.mp3"))
        drive.addFile("net1", "e.ogg", listOf(folder.id), fixture("opus.ogg"), "audio/ogg")
        drive.mediaFailures.set(1) // the first media request (bad1: the listing is sorted by id) fails once
        inbox.importFiles(client.listChildren(folder.id))
        inbox.importFiles(client.listChildren(folder.id))
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("ok1")?.state)
        assertEquals(DriveInboxState.REJECTED.name, dao.byId("txt1")?.state)
        assertEquals(RefuseReason.NOT_AUDIO.name, dao.byId("txt1")?.reason)
        assertEquals(1, api().count { it.method == "POST" })
        assertOnlyGetsAndOneCreate(this)
    }

    @Test
    fun noNamesInLogs() = world {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            drive.addFile("secretId123", SENTINEL_NAME, listOf("inbox1"), fixture("cbr.mp3"))
            drive.addFile("secretId456", SENTINEL_NAME, listOf("inbox1"), fixture("vbr-id3.mp3"), listedMd5 = WRONG_MD5)
            drive.mediaFailures.set(1)
            val files = client.listChildren("inbox1")
            val results = listOf(inbox.importFiles(files), inbox.importFiles(files), inbox.importFiles(files))
            val all = lines + files.map { it.toString() } + results.map { it.toString() } +
                listOfNotNull(dao.byId("secretId123"), dao.byId("secretId456")).map { it.reason.toString() }
            assertTrue(lines.any { it.startsWith("drive.inbox") })
            assertTrue(all.none { it.contains(SENTINEL_NAME) || it.contains("NAME_SENTINEL") }, "a Drive name was logged")
            assertTrue(all.none { it.contains("secretId123") || it.contains("secretId456") }, "a Drive id was logged")
        } finally {
            AppLog.sink = saved
        }
    }

    // ---- DRIVE-BUILD: FALLBACK (raw/drive-spike.md; D-18, C-14) ----

    @Test
    fun pickerImport() = world {
        drive.addFile("pk1", "Picked one.ogg", listOf("anywhere"), fixture("opus.ogg"), "audio/ogg")
        drive.addFile("pk2", "Picked two.mp3", listOf("anywhere"), fixture("cbr.mp3"))
        drive.pickedIds = listOf("pk1", "pk2")
        drive.mediaFailures.set(1) // pk1's media fails once
        val opened = browser.opened.size

        assertEquals(InboxRunResult(1, 0, 1, 0), inbox.importPicked(auth))
        assertEquals(opened + 1, browser.opened.size, "one Picker round trip")
        val p = Url(browser.opened.last()).parameters
        assertEquals("true", p["trigger_onepick"])
        assertEquals("true", p["allow_multiple"])
        assertNull(p["allow_folder_selection"], "files only: a picked folder grants nothing to import")
        assertTrue(p["mimetypes"].orEmpty().split(',').containsAll(listOf("audio/mpeg", "audio/mp4", "audio/ogg", "audio/wav")))
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("pk2")?.state)
        assertEquals(Ids.fromNaturalKey("drive:pk2"), dao.byId("pk2")?.recordingId)
        assertEquals(DriveInboxState.NEEDS_ATTENTION.name, dao.byId("pk1")?.state)

        // A picked file is never listed again, so the wake retries it from the ledger without a second pick.
        assertEquals(InboxRunResult(1, 0, 0, 0), inbox.retryPending())
        assertEquals(opened + 1, browser.opened.size, "the retry opens no browser")
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("pk1")?.state)
        assertEquals(SourceKind.DRIVE.name, db.recordingDao().getById(Ids.fromNaturalKey("drive:pk1"))?.sourceKind)
        assertEquals(2, recordings())
        assertEquals(InboxRunResult(0, 0, 0, 0), inbox.retryPending(), "nothing left to retry")

        // The user closes the Picker without choosing: nothing is asked of Drive's API.
        drive.pickedIds = emptyList()
        val calls = api().size
        assertEquals(InboxRunResult(0, 0, 0, 0), inbox.importPicked(auth))
        assertEquals(calls, api().size)
        assertEquals(3, media().size)
    }

    /**
     * P3-WR-14: the app dies while the first picked file is being imported. Every picked file is already in the ledger,
     * so the next wake brings them all in; a wake during the pick leaves the pick's files to the pick.
     */
    @Test
    fun pickInterruptedMidwayIsFinishedByTheNextWake() = world {
        val picked = listOf("pk1" to "opus.ogg", "pk2" to "cbr.mp3", "pk3" to "s16.wav")
        for ((id, f) in picked) drive.addFile(id, f, listOf("anywhere"), fixture(f))
        drive.pickedIds = picked.map { it.first }
        val importing = CompletableDeferred<Unit>()
        decode.probe = { importing.complete(Unit); awaitCancellation() } // the first file never gets past the decoder
        coroutineScope {
            val pick = launch(Dispatchers.Default) { inbox.importPicked(auth) }
            withTimeout(5_000) { importing.await() }
            assertEquals(listOf("pk1", "pk2", "pk3"), dao.pendingDriveIds(), "every picked file is known from the start")
            assertEquals(InboxRunResult(0, 0, 0, 0), withTimeout(5_000) { inbox.retryPending() }, "a wake during the pick")
            assertEquals(1, media().size, "no file is fetched twice at once")
            pick.cancelAndJoin() // the app is gone
        }
        decode.probe = null

        assertEquals(InboxRunResult(3, 0, 0, 0), inbox.retryPending())
        assertEquals(3, recordings())
    }

    /** P3-WR-14: a pick whose details cannot be read now is NEEDS_ATTENTION; picking an imported file again never undoes it. */
    @Test
    fun pickWithoutMetadataNeedsAttention() = world {
        drive.addFile("pk1", "a.mp3", listOf("anywhere"), fixture("cbr.mp3"))
        drive.pickedIds = listOf("pk1", "gone1")
        assertEquals(InboxRunResult(1, 0, 1, 0), inbox.importPicked(auth))
        assertEquals(DriveInboxState.NEEDS_ATTENTION.name to DriveInbox.NETWORK, dao.byId("gone1")!!.let { it.state to it.reason })

        drive.files.remove("pk1")
        drive.pickedIds = listOf("pk1")
        assertEquals(InboxRunResult(0, 0, 1, 0), inbox.importPicked(auth))
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("pk1")?.state)
    }

    /**
     * P3-WR-15: a picked file is never listed again, so a mismatch that was only a bad transfer (pk1), or a file replaced
     * between Drive's metadata and its download (pk2), must not be final: the next wake downloads it once more. A file
     * that is wrong twice (bad1) stays rejected and is not downloaded again.
     */
    @Test
    fun checksumMismatchOfAPickedFileIsTriedOnceMore() = world {
        val good = fixture("cbr.mp3")
        val damaged = good.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        drive.addFile("pk1", "a.mp3", listOf("anywhere"), damaged, listedMd5 = md5(good))
        val old = fixture("opus.ogg")
        drive.addFile("pk2", "b.wav", listOf("anywhere"), fixture("s16.wav"), listedMd5 = md5(old), listedSize = old.size)
        drive.addFile("bad1", "c.mp3", listOf("anywhere"), fixture("vbr-id3.mp3"), listedMd5 = WRONG_MD5)
        drive.pickedIds = listOf("pk1", "pk2", "bad1")
        assertEquals(InboxRunResult(0, 3, 0, 0), inbox.importPicked(auth))
        assertEquals(DriveInbox.MD5_MISMATCH, dao.byId("pk1")?.reason, "control")
        assertEquals("SIZE_MISMATCH", dao.byId("pk2")?.reason, "control")

        drive.addFile("pk1", "a.mp3", listOf("anywhere"), good)
        drive.addFile("pk2", "b.wav", listOf("anywhere"), fixture("s16.wav"))
        assertEquals(InboxRunResult(2, 1, 0, 0), inbox.retryPending())
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("pk1")?.state)
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("pk2")?.state)
        assertEquals(DriveInboxState.REJECTED.name, dao.byId("bad1")?.state)

        assertEquals(6, media().size)
        assertEquals(InboxRunResult(0, 0, 0, 0), inbox.retryPending(), "wrong twice is final")
        assertEquals(6, media().size, "no third download")
        assertEquals(3, quarantined().size, "one kept copy per damaged file, the retry's identical one adds none")
    }

    // ---- P5-WR-10: a picked file is never listed again, so no interruption may settle or lose it ----

    private suspend fun World.pick(id: String, file: String) {
        drive.addFile(id, file, listOf("anywhere"), fixture(file))
        drive.pickedIds = listOf(id)
    }

    private suspend fun World.assertNothingLeftBehind() {
        assertEquals(0, recordings())
        assertEquals(emptyList(), quarantined(), "an interrupted copy is not evidence of a bad file")
        assertEquals(emptyList(), dataDir.resolve("vault/staging").listDirectoryEntries(), "no half copy takes up space")
    }

    private suspend fun World.assertNextWakeImports(id: String, file: String) {
        assertEquals(InboxRunResult(1, 0, 0, 0), inbox.retryPending())
        val row = assertNotNull(dao.byId(id))
        assertEquals(DriveInboxState.IMPORTED.name to null, row.state to row.reason)
        assertEquals(sha256(fixture(file)), db.recordingDao().getById(row.recordingId!!)?.audioSha256, "the whole file")
        assertEquals(InboxRunResult(0, 0, 0, 0), inbox.retryPending(), "settled")
    }

    @Test
    fun aDownloadThatBreaksMidBodyIsRetried() = world {
        pick("pk1", "cbr.mp3")
        drive.mediaBreakAt = fixture("cbr.mp3").size / 2
        assertEquals(InboxRunResult(0, 0, 1, 0), inbox.importPicked(auth))
        assertEquals(DriveInboxState.NEEDS_ATTENTION.name to DriveInbox.NETWORK, dao.byId("pk1")!!.let { it.state to it.reason })
        assertNothingLeftBehind()
        assertNextWakeImports("pk1", "cbr.mp3")
    }

    /**
     * A body that ends early with no error is a broken download, not a verdict on the file: a dropped connection
     * reads as a clean end of stream through Ktor's stream adapter (02-VERIFICATION gap 1). It is never refused,
     * whatever the half file looks like to the decoder, and it is tried again until it arrives whole.
     */
    @Test
    fun aDownloadThatEndsEarlyIsRetried() = world {
        pick("pk1", "cbr.mp3")
        drive.mediaCutAt = fixture("cbr.mp3").size / 2
        assertEquals(InboxRunResult(0, 0, 1, 0), inbox.importPicked(auth))
        assertEquals(DriveInboxState.NEEDS_ATTENTION.name to DriveInbox.NETWORK, dao.byId("pk1")!!.let { it.state to it.reason })
        assertEquals(0, recordings(), "half a file is never a recording")
        assertNothingLeftBehind()
        assertNextWakeImports("pk1", "cbr.mp3")
    }

    /** The same with nothing received at all, twice in a row: still a broken download, never a final refusal. */
    @Test
    fun aDownloadThatEndsAtZeroBytesTwiceIsStillRetried() = world {
        pick("pk1", "cbr.mp3")
        repeat(2) {
            drive.mediaCutAt = 0
            inbox.retryPending()
            if (it == 0) inbox.importPicked(auth)
            assertEquals(DriveInboxState.NEEDS_ATTENTION.name to DriveInbox.NETWORK, dao.byId("pk1")!!.let { r -> r.state to r.reason })
        }
        assertNextWakeImports("pk1", "cbr.mp3")
    }

    /** Killed while the file is being fetched: the row stays FETCHING, and the restarted app fetches it again. */
    @Test
    fun aPickKilledWhileFetchingIsRetried() = world {
        pick("pk1", "cbr.mp3")
        drive.mediaHold = CompletableDeferred()
        coroutineScope {
            val pick = launch(Dispatchers.Default) { inbox.importPicked(auth) }
            withTimeout(5_000) { while (media().isEmpty()) delay(5) }
            pick.cancelAndJoin()
        }
        assertEquals(DriveInboxState.FETCHING.name, dao.byId("pk1")?.state)
        assertEquals(0, recordings())
        drive.mediaHold = null
        val restarted = DriveInbox(client, importer, dao, clock)
        assertEquals(InboxRunResult(1, 0, 0, 0), restarted.retryPending())
        assertEquals(DriveInboxState.IMPORTED.name, dao.byId("pk1")?.state)
        assertEquals(1, recordings())
    }

    /** Drive fails on the file's details, twice: the pick waits, and nothing is downloaded until they can be read. */
    @Test
    fun aPickWhoseMetadataFailsIsRetried() = world {
        pick("pk1", "cbr.mp3")
        drive.metaFailures.set(2)
        assertEquals(InboxRunResult(0, 0, 1, 0), inbox.importPicked(auth))
        assertEquals(DriveInboxState.NEEDS_ATTENTION.name to DriveInbox.NETWORK, dao.byId("pk1")!!.let { it.state to it.reason })
        assertEquals(InboxRunResult(0, 0, 1, 0), inbox.retryPending())
        assertEquals(0, media().size)
        assertNextWakeImports("pk1", "cbr.mp3")
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHexString()

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).toHexString()

    @Test
    fun watchedLocalFolder() = world {
        val dir = createTempDirectory("watched")
        val settledAt = clock.nowMs() - 120_000
        fun put(rel: String, bytes: ByteArray, mtimeMs: Long): Path = dir.resolve(rel).also {
            Files.createDirectories(it.parent)
            Files.write(it, bytes)
            Files.setLastModifiedTime(it, FileTime.fromMillis(mtimeMs))
        }
        val settledBytes = fixture("cbr.mp3")
        val settled = put("Recordings/settled.mp3", settledBytes, settledAt)
        put("fresh.ogg", fixture("opus.ogg"), clock.nowMs() - 10_000) // modified 10 s ago: Drive for desktop may still be writing it
        Files.createSymbolicLink(dir.resolve("link.mp3"), settled) // a symlink is never followed
        put(".tmp.drivedownload/partial.mp3", fixture("vbr-id3.mp3"), settledAt) // Drive for desktop's hidden staging

        assertEquals(InboxRunResult(1, 0, 0, 0), inbox.scanLocalFolder(dir))
        val material = "Recordings/settled.mp3|${settledBytes.size}|$settledAt"
        val key = "local:" + MessageDigest.getInstance("SHA-256").digest(material.toByteArray()).toHexString()
        val row = assertNotNull(dao.byId(key), "ledger key local:<sha256(relativePath|size|mtimeMs)>")
        assertEquals(DriveInboxState.IMPORTED.name, row.state)
        val sha = MessageDigest.getInstance("SHA-256").digest(settledBytes).toHexString()
        assertEquals(Ids.fromNaturalKey("file:$sha"), row.recordingId, "imported with ImportOrigin.Local")
        val rec = assertNotNull(db.recordingDao().getById(row.recordingId!!))
        assertEquals(SourceKind.IMPORT.name, rec.sourceKind)
        assertEquals("settled", rec.title)
        assertEquals(1, recordings())

        assertEquals(InboxRunResult(0, 0, 0, 1), inbox.scanLocalFolder(dir), "a second scan imports nothing")
        assertEquals(1, recordings())

        clock.now += 60_000 // the fresh file has now been still for 70 s
        assertEquals(InboxRunResult(1, 0, 0, 1), inbox.scanLocalFolder(dir))
        assertEquals(2, recordings())
        assertTrue(Files.exists(settled), "the source is copied, never moved")
        assertEquals(0, api().count { it.path.startsWith(FakeDrive.FILES_PATH) }, "a local folder scan asks Drive for nothing")
    }
}
