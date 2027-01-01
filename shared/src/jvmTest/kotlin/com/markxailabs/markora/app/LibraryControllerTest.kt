package com.markxailabs.markora.app

import androidx.room3.testing.MigrationTestHelper
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.VaultDatabaseConstructor
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.ui.library.LibraryEmpty
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import kotlin.io.path.createTempDirectory
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceAccountEntity
import com.markxailabs.markora.db.SyncStateEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlayer
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.library.FolderDeleted
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortKey
import com.markxailabs.markora.library.TranscriptFilter
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.transcribe.AutoTranscribe
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.ui.library.rowSummary
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the library's state holder does while the app stays open: the day changes, a database read fails. Virtual time. */
class LibraryControllerTest {
    private class World {
        val clock = TestClock()
        private val s3 = FakeS3()
        private val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        val platform = JvmTestPlatform(net, "unused", clock.now, grant = false)
        private val real = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, net.engine, real, clock)
        val db = graph.db

        /** What left a launch uncaught: on Android each of these is a crash. */
        val escaped = CopyOnWriteArrayList<Throwable>()
        val time = StandardTestDispatcher()
        val scope = CoroutineScope(SupervisorJob() + time + CoroutineExceptionHandler { _, e -> escaped += e })
        val importJob = SupervisorJob()
        private val importer = Importer(graph.vault, db, platform.decodeCheck, clock, CoroutineScope(importJob + Dispatchers.Default))
        val library by lazy { LibraryController(db, graph.vault, importer, scope, clock, {}, prefs = graph.prefs, hlc = { "" }) }

        /** Runs what is due now until [check] holds (the database answers in real time). */
        fun eventually(what: String, check: () -> Boolean) {
            repeat(500) {
                time.scheduler.runCurrent()
                if (check()) return
                Thread.sleep(10)
            }
            throw AssertionError("timed out waiting for: $what")
        }

        suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

        /**
         * The library with the question about old recordings, as [AppGraph] builds it: what is asked for is queued, and no lane is
         * there to send it. A second one on the same folder is the app after a restart. [isMac]: the device has a watched folder.
         */
        fun asking(isMac: Boolean = false, tryHeldAgain: suspend () -> Unit = {}): LibraryController {
            val prefs = LocalPrefs(platform.dataDir)
            val rule = AutoTranscribe(db, clock, prefs.deviceId, prefs, isMac = true, { KEY }, TranscribeRequests(db, clock, prefs.deviceId)::request)
            return LibraryController(
                db, graph.vault, importer, scope, clock, {}, prefs = prefs, hlc = { "" }, autoTranscribe = rule, tryHeldAgain = tryHeldAgain, isMac = isMac,
            )
        }

        /** A recording that was listed [at]; [minutes] null: its length is not known. Its audio is not here yet. */
        suspend fun listed(id: String, minutes: Long? = 35, at: Long = clock.now, kind: SourceKind = SourceKind.PLAUD) {
            val r = RecordingEntity(
                id = id, sourceKind = kind.name, sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = at, durationMs = minutes?.let { it * 60_000 }, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = at,
            )
            db.recordingDao().insertIgnore(r)
        }

        /** The audio of a listed recording is safe here. [minutes] is the file's own length; null: not known, so the listed one counts. */
        suspend fun becomesSafe(id: String, ext: String = "ogg", minutes: Long? = null, sizeBytes: Long = 9) {
            val sha = id.padStart(64, '0')
            db.audioBlobDao().insertIgnore(
                AudioBlobEntity(sha, sha.takeLast(32), sizeBytes, ext, "audio/$ext", minutes?.let { it * 60_000 }, "PLAYABLE", clock.now, "SHA", null, id, null),
            )
            db.recordingDao().setAudio(id, sha)
        }

        /** A safe recording whose transcript was asked for here; its job has come to [state], and Deepgram has answered [httpStatus]. */
        suspend fun transcript(id: String, state: String, error: String?, httpStatus: Int? = null, finishedBefore: Boolean = false) {
            listed(id)
            becomesSafe(id)
            val device = graph.prefs.deviceId
            fun run(name: String, params: String) = TranscriptEntity(
                id = name, recordingId = id, audioSha256 = id.padStart(64, '0'), deviceId = device, provider = "deepgram",
                model = "nova-3", language = "multi", params = params, createdAtMs = clock.now,
            )
            if (finishedBefore) {
                db.transcriptDao().insertRun(run("before-$id", "language=en"))
                db.transcriptDao().complete("before-$id", clock.now, activeHlc = "1")
            }
            db.transcriptDao().insertRun(run("run-$id", "language=multi"))
            db.jobDao().enqueueTranscript("run-$id", id, clock.now)
            if (httpStatus != null) {
                db.transcriptDao().insertPart(TranscriptChunkEntity("run-$id", 0, "[]", 1, "part-$id"))
                db.providerRequestDao().open("request-$id", id, device, "deepgram", "part-$id", 1, null, clock.now)
                db.providerRequestDao().markSent("request-$id", clock.now)
                db.providerRequestDao().markFailed("request-$id", httpStatus, "AUTH", clock.now)
            }
            sql("UPDATE job SET state = '$state', errorKind = ${error?.let { "'$it'" }} WHERE dedupeKey = 'run-$id'")
        }

        /** The ids of the recordings that have a run, in the order of their asking. */
        fun asked(): List<String> = runBlocking {
            db.useWriterConnection { c -> c.usePrepared("SELECT recordingId FROM transcript ORDER BY rowid") { st -> buildList { while (st.step()) add(st.getText(0)) } } }
        }

        fun close() {
            scope.cancel()
            real.cancel()
            kotlinx.coroutines.runBlocking { real.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            db.close()
        }
    }

    private fun world(block: World.() -> Unit) {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        val w = World()
        try {
            w.block()
        } finally {
            w.close()
            TimeZone.setDefault(zone)
        }
    }

    /** P3-WR-21: with the app left open and no new recording, "Today" becomes "Yesterday" at midnight, and a new zone regroups. */
    @Test
    fun theDayGroupsFollowMidnightAndTheTimeZone() = world {
        clock.now = Instant.parse("2026-12-01T18:29:00Z").toEpochMilli() // 23:59 in Kolkata
        runBlocking { db.recordingDao().insertIgnore(recording(Instant.parse("2026-12-01T17:00:00Z").toEpochMilli())) } // 22:30
        fun labels() = library.visible.value.groups?.map { it.label }
        eventually("control: recorded today") { labels() == listOf("Today") }

        clock.now += 60_000
        time.scheduler.advanceTimeBy(61_000)
        assertEquals(listOf("Yesterday"), labels(), "midnight")

        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London")) // still 1 December there
        time.scheduler.advanceTimeBy(61_000)
        assertEquals(listOf("Today"), labels(), "a new time zone")
    }

    /** The import landed, then the title read fails: the notice still comes, names the file, and nothing escapes. */
    @Test
    fun anImportIsReportedWhenTheTitleCannotBeRead() = world {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val notices = CopyOnWriteArrayList<ImportNotice>()
            scope.launch { library.importResults.collect { notices += it } }
            val bytes = Files.readAllBytes(Path.of(System.getProperty("markora.fixtures"), "cbr.mp3"))
            library.import(listOf(ImportSource({ bytes.inputStream() }, "Standup.mp3", bytes.size.toLong())))
            time.scheduler.runCurrent() // the importer runs on its own threads; its result waits for the next runCurrent
            runBlocking { importJob.children.toList().forEach { it.join() } }
            // Only the whole-row read breaks: the list's own query does not use this column.
            runBlocking { db.useWriterConnection { c -> c.usePrepared("ALTER TABLE recording DROP COLUMN sourceMetaJson") { it.step() } } }
            eventually("the notice or a crash") { notices.isNotEmpty() || escaped.isNotEmpty() }

            assertEquals(emptyList<Throwable>(), escaped)
            val n = notices.single()
            assertEquals(listOf(1, 1, 0), listOf(n.total, n.imported, n.refused.size))
            assertEquals("Standup", n.title)
            assertTrue(lines.none { "Standup" in it }, "a title reached the log")
        } finally {
            AppLog.sink = saved
        }
    }

    private val v1File = createTempDirectory("library-v1").resolve("vault.db")

    @get:Rule
    val v1 = MigrationTestHelper(
        schemaDirectoryPath = Path.of(System.getProperty("markora.fixtures")).parent.parent.resolve("shared/schemas"),
        databasePath = v1File,
        driver = BundledSQLiteDriver(),
        databaseClass = VaultDatabase::class,
        databaseFactory = { VaultDatabaseConstructor.initialize() },
    )

    /**
     * ST-WR-03 (C-07): the new version cannot upgrade the library at its first start, as on a full disk. Nothing leaves a
     * coroutine (on the phone that ends the app), and the library does not say that it is empty. The start's other news still
     * come. It is read again on the next wake: then the rows are there, and so is every later change.
     */
    @Test
    fun aLibraryThatCannotBeUpgradedIsNotEmpty() {
        runBlocking { v1.createDatabase(1) }.use { c ->
            c.execSQL("INSERT INTO recording (id, sourceKind, sourceKey, title, recordedAtMs, discoveredAtMs) VALUES ('r1', 'IMPORT', 'r1', 'Fixture', 2, 3)")
            c.execSQL("CREATE VIEW transcript AS SELECT 1 AS recordingId") // the upgrade wants a table and its index here, so it is refused and rolled back
        }
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        val drive = object : DriveAuth { // with Drive, Settings reads the database too
            override val state = MutableStateFlow<DriveAuthState>(DriveAuthState.Connected)
            override suspend fun connect() = Unit
            override suspend fun bearer() = "drive-token"
            override suspend fun disconnect() = Unit
            override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>) = emptyList<String>()
        }
        val platform = JvmTestPlatform(net, "unused", clock.now, grant = false, driveAuth = drive)
        val file = platform.dataDir.resolve("vault.db")
        Files.copy(v1File, file)
        val escaped = CopyOnWriteArrayList<Throwable>()
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> escaped += e })
        val graph = AppGraph(platform, net.engine, scope, clock)
        val library = graph.library
        fun soon(what: String, check: () -> Boolean) {
            repeat(500) { if (check()) return else Thread.sleep(10) }
            throw AssertionError("timed out waiting for: $what; empty says ${library.empty.value}, ${library.rows.value.size} rows, escaped ${escaped.map { it::class.simpleName }}")
        }
        try {
            runBlocking { graph.wake(WakeReason.APP_OPEN) }
            soon("it is not called empty") { library.empty.value != LibraryEmpty.NO_RECORDINGS }
            runBlocking { graph.wake(WakeReason.TIMER) } // it fails again
            Thread.sleep(200)
            assertEquals(emptyList(), escaped.map { it::class.simpleName }, "an exception that nobody catches ends the phone app")
            assertTrue(library.empty.value != LibraryEmpty.NO_RECORDINGS && library.rows.value.isEmpty())
            graph.settings.setTranscribeNew(!graph.settings.state.value.transcribesNew)
            soon("the settings go on") { graph.settings.state.value.transcribesNew == graph.prefs.transcribeNew }
            library.raiseAlert(AppAlert(AlertKind.NEEDS_RECONNECT))
            soon("and the banners") { library.alerts.value.any { it.kind == AlertKind.NEEDS_RECONNECT } }
            assertTrue(lines.none { "Fixture" in it || file.toString() in it }, "a title or a path reached the log: $lines")

            BundledSQLiteDriver().open(file.toString()).use { c ->
                c.execSQL("PRAGMA busy_timeout = 5000") // the app may be at its own attempt just now
                c.execSQL("DROP VIEW transcript") // there is space again
            }
            runBlocking { graph.wake(WakeReason.TIMER) }
            soon("the recording is there without a restart") { library.rows.value.map { it.id } == listOf("r1") }
            runBlocking { graph.db.recordingDao().setUserTitle("r1", "Mine", "1") }
            soon("and a later change reaches it too") { library.rows.value.single().title == "Mine" }
            assertEquals(emptyList(), escaped.map { it::class.simpleName })
        } finally {
            AppLog.sink = saved
            scope.cancel()
            runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    /**
     * P4-WR-01's other half: a download paused by a full disk leaves its job behind when the audio arrives another way
     * (imported again, or a twin's download), and nothing requeues that job. The alert counts what still waits for space.
     */
    @Test
    fun storageFullCountsOnlyDownloadsThatStillWait() = world {
        fun storage() = library.alerts.value.filter { it.kind == AlertKind.STORAGE_FULL }
        fun shown() = library.rows.value.singleOrNull()?.vaultState
        runBlocking {
            db.recordingDao().insertIgnore(recording(clock.now))
            db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, "r1", clock.now)
            sql("UPDATE job SET state = 'BLOCKED', errorKind = 'DISK_FULL'")
        }
        eventually("control: paused for space") { storage() == listOf(AppAlert(AlertKind.STORAGE_FULL, 1)) }

        val sha = "a".repeat(64)
        runBlocking {
            db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, "b".repeat(32), 9, "ogg", "audio/ogg", 1_000, "PLAYABLE", clock.now, "SHA", null, "r1", null))
            db.recordingDao().setAudio("r1", sha)
        }
        eventually("the recording is Safe") { shown() == VaultState.SAFE }
        eventually("nothing waits for space") { storage().isEmpty() }

        runBlocking { db.audioBlobDao().markLost(sha, clock.now) } // the file is gone: its download waits for space again
        eventually("paused again") { shown() == VaultState.MISSING && storage() == listOf(AppAlert(AlertKind.STORAGE_FULL, 1)) }
    }

    /**
     * The database refuses writes (a full disk): each thing the user can ask for changes nothing, raises the storage alert
     * and escapes to nobody (on Android an escaped one is a crash). The alert leaves with the next write that works.
     */
    @Test
    fun aRefusedWriteIsShownAndNeverFatal() = world {
        fun storage() = library.alerts.value.filter { it.kind == AlertKind.STORAGE_FULL }
        lateinit var folder: String
        lateinit var deleted: FolderDeleted
        runBlocking {
            db.recordingDao().insertIgnore(recording(clock.now))
            db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, "r1", clock.now)
            sql("UPDATE job SET state = 'FAILED', errorKind = 'NETWORK'")
            folder = (library.createFolder("Work") as FolderResult.Ok).id
            deleted = library.deleteFolder((library.createFolder("Old") as FolderResult.Ok).id)!!
            for (t in listOf("job", "folder", "recording")) for (op in listOf("INSERT", "UPDATE")) {
                sql("CREATE TRIGGER full_${t}_$op BEFORE $op ON $t BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
            }
        }
        suspend fun state() = listOf(db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, "r1"), db.recordingDao().getById("r1"), db.folderDao().byId(folder), db.folderDao().byId(deleted.folderId))
        val before = runBlocking { state() }
        val results = CopyOnWriteArrayList<Any?>()
        val asks = listOf<Pair<String, suspend () -> Any?>>(
            "retry download" to { library.retryDownload("r1") },
            "create folder" to { library.createFolder("Home") },
            "rename folder" to { library.renameFolder(folder, "Office") },
            "delete folder" to { library.deleteFolder(folder) },
            "undo delete" to { library.undoDeleteFolder(deleted) },
            "move recording" to { library.moveRecording("r1", folder) },
            "rename recording" to { library.renameRecording("r1", "Mine") },
            "original title" to { library.useOriginalTitle("r1") },
        )
        for ((what, ask) in asks) {
            results.clear()
            scope.launch { results += ask() }
            eventually("$what: answered or crashed") { results.isNotEmpty() || escaped.isNotEmpty() }
            eventually("$what: shown or crashed") { storage() == listOf(AppAlert(AlertKind.STORAGE_FULL, 0)) || escaped.isNotEmpty() }
            assertEquals(emptyList<Throwable>(), escaped, what)
            assertTrue(results.single() !is FolderResult.Ok && results.single() !is FolderDeleted, "$what claimed to work")
            assertEquals(before, runBlocking { state() }, what)

            scope.launch { library.createFolder("  ") } // refused by itself: proves nothing about the database
            time.scheduler.runCurrent()
            assertEquals(1, storage().size, what)

            runBlocking { sql("DROP TRIGGER full_folder_INSERT") } // space again: the next write clears the alert
            scope.launch { library.createFolder("after $what") }
            eventually("$what: the alert left") { storage().isEmpty() }
            runBlocking { sql("CREATE TRIGGER full_folder_INSERT BEFORE INSERT ON folder BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END") }
        }

        // The user asks for nothing more: a sync that completed after the refusal says the database works again.
        runBlocking {
            db.sourceAccountDao().insertIgnore(SourceAccountEntity("acc", "PLAUD", "ext", null, 1, null))
            db.syncStateDao().upsert(SyncStateEntity("acc", 1, clock.now, "OK", 1, 1, null, null))
        }
        eventually("control: the sync is known") { library.lastSyncedAtMs.value == clock.now }
        clock.now += 1_000
        library.retryDownload("r1")
        eventually("refused after that sync") { storage().isNotEmpty() }
        clock.now += 1_000
        runBlocking { db.syncStateDao().upsert(SyncStateEntity("acc", 1, clock.now, "OK", 1, 1, null, null)) }
        eventually("the next sync ends the alert") { storage().isEmpty() }
    }

    /** The recording r1 with its audio here, known to the library. */
    private fun World.safeRecording() {
        val sha = "a".repeat(64)
        runBlocking {
            db.recordingDao().insertIgnore(recording(clock.now))
            db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, "b".repeat(32), 9, "ogg", "audio/ogg", 90_000, "PLAYABLE", clock.now, "SHA", null, "r1", null))
            db.recordingDao().setAudio("r1", sha)
        }
        eventually("the recording is Safe") { library.rows.value.singleOrNull()?.vaultState == VaultState.SAFE }
    }

    private fun FakePlayer.at(status: PlayerStatus, positionMs: Long = 0, error: PlayerError? = null) {
        state.value = PlayerState(status, positionMs, 90_000, 1.0f, error)
    }

    /** D-15: a place in a recording that is not loaded: load, wait for the engine, move. No sound. */
    @Test
    fun goToNotLoaded() = world {
        safeRecording()
        val player = FakePlayer()
        player.at(PlayerStatus.LOADING)
        library.goTo("r1", player, 65_000)
        assertEquals("r1", library.loadedId.value)
        eventually("the load") { player.loads.size == 1 }
        assertEquals(listOf("load(90000)"), player.calls, "a move while the engine still loads is lost")

        library.goTo("r1", player, 70_000) // tapped again while it loads: the later place wins, and there is still one load
        time.scheduler.runCurrent()
        player.at(PlayerStatus.READY)
        time.scheduler.runCurrent()
        assertEquals(listOf("load(90000)", "seekTo(70000)"), player.calls)

        // The engine of a new window (a fold) has nothing loaded, whatever the one before it had.
        val next = FakePlayer()
        next.at(PlayerStatus.READY)
        library.goTo("r1", next, 5_000)
        eventually("the move in the new engine") { next.calls == listOf("load(90000)", "seekTo(5000)") }
        assertEquals(2, player.calls.size)
    }

    /**
     * PL-CR-02: the next window's player joins what the service still plays, once it reports something. Not when the user has
     * started something else there first, and not in the name of a file that was gone.
     */
    @Test
    fun aNewPlayerJoinsOnlyWhatIsStillThere() = world {
        safeRecording()
        fun settle() = repeat(3) { time.scheduler.runCurrent() }
        val before = FakePlayer()
        library.attach(before)
        library.play("r1", before)
        eventually("the load") { "play" in before.calls }

        val next = FakePlayer()
        library.attach(next)
        settle()
        assertEquals(null, library.loadedId.value, "a player that reports nothing has nothing loaded")
        next.at(PlayerStatus.PAUSED, 40_000)
        settle()
        assertEquals("r1", library.loadedId.value)
        library.goTo("r1", next, 65_000)
        settle()
        assertEquals(listOf("seekTo(65000)"), next.calls, "it is loaded: a move loads nothing")

        runBlocking { listed("b2"); becomesSafe("b2") }
        eventually("the second recording") { library.rows.value.count { it.vaultState == VaultState.SAFE } == 2 }
        val third = FakePlayer()
        library.attach(third)
        library.play("b2", third)
        eventually("the load of the other one") { "play" in third.calls }
        third.at(PlayerStatus.PLAYING, 500)
        settle()
        assertEquals("b2", library.loadedId.value)

        val fourth = FakePlayer()
        fourth.at(PlayerStatus.ERROR, error = PlayerError.FILE_MISSING)
        library.attach(fourth)
        library.play("b2", fourth)
        eventually("the file is gone") { library.rows.value.any { it.vaultState == VaultState.MISSING } }
        settle()
        val fifth = FakePlayer()
        library.attach(fifth)
        fifth.at(PlayerStatus.PAUSED, 1_000)
        settle()
        assertEquals(null, library.loadedId.value, "whatever this is, it is not the recording whose file was gone")
    }

    @Test
    fun goToPaused() = world {
        safeRecording()
        val player = FakePlayer()
        library.goTo("r1", player, 0)
        eventually("loaded") { player.calls.size == 2 }
        player.calls.clear()
        player.at(PlayerStatus.PAUSED, 1_000)
        library.goTo("r1", player, 65_000)
        time.scheduler.runCurrent()
        assertEquals(listOf("seekTo(65000)"), player.calls, "loaded already: it only moves, and stays paused")
        assertEquals(PlayerStatus.PAUSED, player.state.value.status)

        library.goTo("r1", player, 3_000, play = true) // only a caller that says so starts sound
        time.scheduler.runCurrent()
        assertEquals(listOf("seekTo(65000)", "seekTo(3000)", "play"), player.calls)
    }

    @Test
    fun goToPlaying() = world {
        safeRecording()
        val player = FakePlayer()
        player.at(PlayerStatus.LOADING)
        library.play("r1", player)
        eventually("the load") { player.loads.size == 1 }
        library.goTo("r1", player, 30_000) // a tap between Play and the first sound takes neither away
        time.scheduler.runCurrent()
        player.at(PlayerStatus.READY)
        time.scheduler.runCurrent()
        assertEquals(setOf("load(90000)", "play", "seekTo(30000)"), player.calls.toSet())
        assertEquals(3, player.calls.size)

        player.calls.clear()
        player.at(PlayerStatus.PLAYING, 31_000)
        library.goTo("r1", player, 65_000)
        time.scheduler.runCurrent()
        assertEquals(listOf("seekTo(65000)"), player.calls, "it moves and nothing else: what plays keeps playing")
        assertEquals(PlayerStatus.PLAYING, player.state.value.status)
    }

    /** P4-WR-02 for a move: the file went after the last check, so the recording is marked lost and nothing moves. */
    @Test
    fun goToMissingFile() = world {
        safeRecording()
        val player = FakePlayer()
        player.at(PlayerStatus.ERROR, error = PlayerError.FILE_MISSING)
        library.goTo("r1", player, 65_000)
        eventually("marked lost") { library.rows.value.single().vaultState == VaultState.MISSING }
        time.scheduler.runCurrent()
        assertEquals(listOf("load(90000)"), player.calls)

        library.goTo("nobody", player, 1_000) // no such recording: nothing is loaded in its name
        time.scheduler.runCurrent()
        assertEquals(1, player.calls.size)
        assertEquals("r1", library.loadedId.value)
    }

    /** What Play always did: load, start, one FACT line once the sound has moved past 0. */
    @Test
    fun playStillStartsSound() = world {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            safeRecording()
            val player = FakePlayer()
            fun facts() = lines.filter { "PLAY" in it }
            library.play("r1", player)
            assertEquals("r1", library.loadedId.value)
            eventually("play") { "play" in player.calls }
            assertEquals(listOf("load(90000)", "play"), player.calls)
            player.at(PlayerStatus.PLAYING)
            time.scheduler.runCurrent()
            assertEquals(emptyList(), facts(), "position 0 is not yet playing")
            player.at(PlayerStatus.PLAYING, 250)
            time.scheduler.runCurrent()
            player.at(PlayerStatus.PLAYING, 500)
            time.scheduler.runCurrent()
            assertEquals(listOf("FACT PLAY started: source=PLAUD ext=ogg"), facts())

            library.play("r1", player) // "Retry playback" loads again
            eventually("the second load") { player.calls.count { it == "play" } == 2 }
            assertEquals(2, player.loads.size)
        } finally {
            AppLog.sink = saved
        }
    }

    /** D-19: what a screen reader hears of a row: the audio's word first and unchanged, then the transcript's. */
    @Test
    fun rowSaysTheTranscriptWord() = world {
        fun row() = library.rows.value.single()
        fun said() = rowSummary(row(), SystemDateText)
        runBlocking { db.recordingDao().insertIgnore(recording(clock.now)) }
        eventually("the recording") { library.rows.value.size == 1 }
        assertNull(row().transcriptState, "its audio is not here and it has no run: no word")
        assertTrue(said().endsWith(", 1 s, Waiting"), said())

        safeRecording()
        assertTrue(said().endsWith(", 1 min, Safe, Not transcribed"), said())
        assertEquals(said().removeSuffix(", Not transcribed"), rowSummary(row().copy(transcriptState = null), SystemDateText), "without a state it is as before")

        runBlocking {
            db.transcriptDao().insertRun(
                TranscriptEntity(
                    id = "t", recordingId = "r1", audioSha256 = "a".repeat(64), deviceId = "device-1", provider = "deepgram",
                    model = "nova-3", language = "multi", params = "language=multi", createdAtMs = clock.now,
                ),
            )
            db.jobDao().enqueueTranscript("t", "r1", clock.now)
        }
        eventually("queued") { said().endsWith(", Safe, Transcript queued") }
        runBlocking { sql("UPDATE job SET state = 'RUNNING', progressDone = 13, progressTotal = 33") }
        eventually("at work") { said().endsWith(", Safe, Transcribing 39%") }
        assertNull(row().progressPct, "the parts of the transcript are no download")
        runBlocking { sql("UPDATE job SET state = 'BLOCKED', errorKind = 'AUTH'") }
        eventually("held") { said().endsWith(", Safe, Transcript on hold") }
        assertNull(row().transcriptPct)

        runBlocking {
            db.transcriptDao().complete("t", clock.now, activeHlc = "1")
            sql("UPDATE job SET state = 'DONE', errorKind = NULL")
        }
        eventually("ended without a word") { said().endsWith(", Safe, No speech found") }
        runBlocking {
            db.transcriptDao().insertLines(
                listOf(TranscriptSegmentEntity(transcriptId = "t", idx = 0, startMs = 0, endMs = 1, speakerId = null, text = "one", words = ByteArray(16))),
            )
        }
        eventually("ended with words") { said().endsWith(", Safe, Transcribed") }

        runBlocking { db.audioBlobDao().markLost("a".repeat(64), clock.now) }
        eventually("the audio is lost, its transcript is not") { said().endsWith(", Missing, Transcribed") }
    }

    /** One selection for the detail and its transcript. */
    @Test
    fun selectingOpensTheTranscript() = world {
        val t = TranscriptController(db, scope, TranscribeRequests(db, clock, "device-1")) { _, _, _ -> }
        val lib = LibraryController(
            db, graph.vault, Importer(graph.vault, db, FakeDecodeCheck(), clock, scope), scope, clock, {}, prefs = graph.prefs, hlc = { "" }, transcript = t,
        )
        lib.select("r1")
        assertEquals(TranscriptUi.Loading, t.ui.value)
        eventually("opened") { t.ui.value == TranscriptUi.Empty }
        assertEquals(t, lib.transcript)
        assertEquals(graph.transcript, graph.library.transcript, "the app hands its own to its library")
    }

    private fun LibraryController.kinds() = alerts.value.map { it.kind }
    private fun LibraryController.alert(kind: AlertKind) = alerts.value.singleOrNull { it.kind == kind }
    private fun LibraryController.noKey() = alert(AlertKind.NO_KEY)?.noKey

    /** Surface 7: behind every banner of Phase 2, in the order of the UI-SPEC, and one banner for one cause. */
    @Test
    fun orderAfterPhaseTwo() = world {
        val library = asking()
        runBlocking {
            listed("waiting")
            db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, "waiting", clock.now)
            sql("UPDATE job SET state = 'FAILED', errorKind = 'NETWORK'")
            listed("old")
            becomesSafe("old")
            transcript("failed", "FAILED", "HTTP_5XX")
            repeat(2) { transcript("credit$it", "BLOCKED", "NO_CREDIT") }
            transcript("refused0", "BLOCKED", "AUTH", httpStatus = 401)
            transcript("refused1", "BLOCKED", "AUTH")
        }
        library.raiseAlert(AppAlert(AlertKind.NEEDS_RECONNECT))
        val before = listOf(AlertKind.NEEDS_RECONNECT, AlertKind.DOWNLOADS_NEED_ATTENTION)

        library.judged(KEY, transcribesNew = true)
        val withKey = before + listOf(AlertKind.KEY_REFUSED, AlertKind.NO_CREDIT, AlertKind.TRANSCRIPTS_FAILED, AlertKind.BACKLOG)
        eventually("with a key: $withKey") { library.kinds() == withKey }

        library.judged(KeyPresence.None, transcribesNew = true)
        val without = before + listOf(AlertKind.NO_CREDIT, AlertKind.NO_KEY, AlertKind.TRANSCRIPTS_FAILED)
        eventually("without one: $without") { library.kinds() == without }

        // D-26: a locked store is no answer, so nothing is said about the key and nothing is asked that needs one.
        library.judged(KeyPresence.StorageUnavailable, transcribesNew = true)
        eventually("locked") { library.kinds() == before + listOf(AlertKind.NO_CREDIT, AlertKind.TRANSCRIPTS_FAILED) }
    }

    /** D-19: Android's notification ids are the ordinals, and a notification of an older version may still be on the screen. */
    @Test
    fun ordinalsUnchanged() {
        val old = mapOf(
            AlertKind.ZERO_LIST to 0, AlertKind.DROP_LIST to 1, AlertKind.MISMATCH to 2, AlertKind.INCOMPLETE to 3,
            AlertKind.NEEDS_RECONNECT to 4, AlertKind.DIFFERENT_ACCOUNT to 5, AlertKind.API_CHANGED to 6, AlertKind.STORAGE_FULL to 7,
            AlertKind.DOWNLOADS_NEED_ATTENTION to 8, AlertKind.KEYCHAIN_LOCKED to 9, AlertKind.DRIVE_ACCESS_REMOVED to 10, AlertKind.TOOL_MISSING to 11,
        )
        assertEquals(old, old.mapValues { it.key.ordinal })
        assertEquals(17, AlertKind.entries.size)
    }

    /** E27: the number is that of the rows behind the filter, and the banner is there while one of them has something to tap. */
    @Test
    fun failedCountEqualsFilter() = world {
        val library = asking()
        runBlocking {
            transcript("server", "FAILED", "HTTP_5XX")
            transcript("audio", "FAILED", "REJECTED_AUDIO")
            transcript("lost", "BLOCKED", "MAYBE_CHARGED")
            transcript("update", "FAILED", "API_CHANGED")
            transcript("again", "FAILED", "HTTP_5XX", finishedBefore = true) // its older transcript is there to read
            transcript("held", "BLOCKED", "NO_CREDIT")
        }
        eventually("4 failed") { library.alert(AlertKind.TRANSCRIPTS_FAILED) == AppAlert(AlertKind.TRANSCRIPTS_FAILED, 4) }
        library.setQuery(LibraryQuery(sources = setOf(SourceKind.IMPORT), folder = FolderFilter.Unfiled, sort = SortKey.TITLE))
        library.showFailed()
        assertEquals(LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED), sort = SortKey.TITLE), library.query.value)
        eventually("the filter shows them") { library.visible.value.rows.map { it.id }.toSet() == setOf("server", "audio", "lost", "update") }

        runBlocking { sql("UPDATE job SET state = 'FAILED', errorKind = 'API_CHANGED' WHERE dedupeKey NOT IN ('run-again', 'run-held')") }
        eventually("nothing to do about any of them") { library.alert(AlertKind.TRANSCRIPTS_FAILED) == null }
        assertEquals(4, library.visible.value.rows.size, "their rows still say it")
    }

    /** P-4: no try can help a file that is too long, so it gives no reason for the banner; beside one that does it is counted. */
    @Test
    fun tooLongAloneNoBanner() = world {
        val library = asking()
        runBlocking {
            transcript("long", "FAILED", "TOO_LONG")
            transcript("held", "BLOCKED", "NO_CREDIT")
        }
        eventually("its row says failed") { library.visible.value.rows.any { it.id == "long" && it.transcriptState == TranscriptState.FAILED } }
        eventually("control: the banners are up to date") { library.alert(AlertKind.NO_CREDIT) != null }
        assertEquals(null, library.alert(AlertKind.TRANSCRIPTS_FAILED))

        runBlocking { transcript("server", "FAILED", "HTTP_5XX") }
        eventually("both are counted") { library.alert(AlertKind.TRANSCRIPTS_FAILED) == AppAlert(AlertKind.TRANSCRIPTS_FAILED, 2) }
    }

    /** D-05, D-20: asked on a device that transcribes new ones by itself, and only once there is a key. */
    @Test
    fun backlogOnlyWithSwitchOn() = world {
        val library = asking()
        runBlocking {
            repeat(20) { listed("old$it") }
            listed("long", minutes = 140)
            repeat(20) { becomesSafe("old$it") }
            becomesSafe("long")
        }
        fun backlog() = library.alert(AlertKind.BACKLOG)?.backlog
        library.judged(KEY, transcribesNew = false)
        eventually("control: all are known") { library.rows.value.count { it.vaultState == VaultState.SAFE } == 21 }
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertNull(backlog(), "the switch is off")

        library.judged(KEY, transcribesNew = true)
        eventually("the switch is on") { backlog()?.ids?.size == 21 }
        val b = backlog()!!
        assertEquals(21, library.alert(AlertKind.BACKLOG)?.count)
        assertEquals(listOf(840 * 60_000L, 844 * 60_000L), listOf(b.audioMs, b.uploadMs), "what it lasts and what is sent: two seams of two minutes")
        assertEquals(0, b.unknown)

        library.judged(KeyPresence.None, transcribesNew = true)
        eventually("no key") { backlog() == null && library.noKey() == NoKeyNote.NEW_ONES_GO }
        library.judged(KEY, transcribesNew = true)
        eventually("the key is back") { backlog() == b }
        library.judged(KEY, transcribesNew = false)
        eventually("off again") { backlog() == null }
        assertEquals(emptyList(), asked(), "nothing was sent by asking")
    }

    /** D-03, D-05: the question counts what a yes would send. A length that only the list knows is a price for Ogg/Opus alone. */
    @Test
    fun backlogLeavesOutWhatCannotGo() {
        fun LibraryController.backlog() = alert(AlertKind.BACKLOG)?.backlog
        world {
            val library = asking()
            runBlocking {
                listed("opus", minutes = 41)
                listed("opus, listed", minutes = 35)
                listed("wav", minutes = 120)
                listed("mp3", minutes = 50)
                becomesSafe("opus", minutes = 40)
                becomesSafe("opus, listed")
                becomesSafe("wav", ext = "wav", minutes = 120)
                becomesSafe("mp3", ext = "mp3")
            }
            eventually("control: all are known") { library.rows.value.count { it.vaultState == VaultState.SAFE } == 4 }
            library.judged(KEY, transcribesNew = true)
            eventually("the question") { library.backlog() != null }
            val b = library.backlog()!!
            assertEquals(Backlog(listOf("mp3", "opus", "opus, listed"), 75 * 60_000L, 75 * 60_000L, 1), b.copy(ids = b.ids.sorted()))
        }
        world {
            val library = asking()
            runBlocking {
                listed("wav", minutes = 120)
                becomesSafe("wav", ext = "wav", minutes = 120)
            }
            library.judged(KEY, transcribesNew = true)
            eventually("control: it is known") { library.rows.value.any { it.vaultState == VaultState.SAFE } }
            repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
            assertNull(library.backlog(), "only one that can never go")
        }
    }

    /** E23 partial: "Not now" answers for the recordings that were counted, by name, and for no others. */
    @Test
    fun notNowAnswersForThese() = world {
        LocalPrefs(platform.dataDir).apply {
            keySinceMs = clock.now
            switchOnSinceMs = clock.now
        }
        var library = asking()
        fun backlog() = library.alert(AlertKind.BACKLOG)?.backlog
        runBlocking {
            repeat(21) { listed("old$it") } // one sync pass: one time of discovery
            repeat(5) { becomesSafe("old$it") }
        }
        library.judged(KEY, transcribesNew = true)
        eventually("5 are here") { backlog()?.ids == (0..4).map { "old$it" } }
        library.notNow(backlog()!!)
        eventually("put off") { backlog() == null }

        library = asking()
        library.judged(KEY, transcribesNew = true)
        eventually("control: the app knows its rows again") { library.rows.value.size == 21 }
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertNull(backlog(), "after a restart")

        runBlocking { (5..20).forEach { becomesSafe("old$it") } }
        eventually("the other 16 ask") { backlog()?.ids?.toSet() == (5..20).map { "old$it" }.toSet() }
        library.notNow(backlog()!!)
        eventually("put off too") { backlog() == null }

        // Found after the two moments, so new, until the guard holds it back: then it waits for the user like an old one.
        runBlocking {
            listed("held", at = clock.now + 1)
            becomesSafe("held")
        }
        eventually("control: it is here") { library.rows.value.count { it.vaultState == VaultState.SAFE } == 22 }
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertNull(backlog(), "a new one goes by itself")
        LocalPrefs(platform.dataDir).hold(setOf("held"))
        library = asking()
        library.judged(KEY, transcribesNew = true)
        eventually("the guard held it") { backlog()?.ids == listOf("held") }
        assertEquals(emptyList(), asked())
    }

    /** T-03-34-1: a yes is for the recordings that the question named, however many have come since, and for each of them once. */
    @Test
    fun aYesSendsWhatWasNamed() = world {
        val library = asking()
        fun backlog() = library.alert(AlertKind.BACKLOG)?.backlog
        runBlocking {
            repeat(21) { listed("old$it", minutes = if (it < 3) null else 35) }
            repeat(5) { becomesSafe("old$it") }
        }
        library.judged(KEY, transcribesNew = true)
        eventually("5 are here") { backlog()?.ids?.size == 5 }
        val named = backlog()!!
        assertEquals(listOf(70 * 60_000L, 3L), listOf(named.audioMs, named.unknown.toLong()), "3 of them have no length")
        runBlocking { (5..20).forEach { becomesSafe("old$it") } }
        eventually("all 21 are here") { backlog()?.ids?.size == 21 }

        repeat(2) { library.transcribeAll(named) }
        eventually("the rest is asked about") { backlog()?.ids?.size == 16 && asked().size == 5 }
        assertEquals(named.ids, asked(), "one run for each of the five")
        repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        assertEquals(5, asked().size)
        assertEquals(emptyList<Throwable>(), escaped)
    }

    /** A yes that the database refuses is shown and ends nothing, and the question comes back. */
    @Test
    fun aRefusedYesAsksAgain() = world {
        val library = asking()
        runBlocking {
            listed("old")
            becomesSafe("old")
            sql("CREATE TRIGGER full BEFORE INSERT ON transcript BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
        }
        library.judged(KEY, transcribesNew = true)
        eventually("asked") { library.alert(AlertKind.BACKLOG) != null }
        library.transcribeAll(library.alert(AlertKind.BACKLOG)!!.backlog!!)
        eventually("refused, and asked again") { library.alert(AlertKind.STORAGE_FULL) != null && library.alert(AlertKind.BACKLOG) != null }
        assertEquals(emptyList<Throwable>(), escaped)
        assertEquals(emptyList(), asked())
    }

    /** E25: what is said without a key follows what the app will do, the switch and the key's past included. */
    @Test
    fun noKeyNotes() = world {
        val library = asking()
        fun without(on: Boolean) = library.judged(KeyPresence.None, transcribesNew = on)
        fun settle() = repeat(20) { time.scheduler.runCurrent(); Thread.sleep(5) }
        runBlocking {
            listed("old")
            becomesSafe("old")
        }
        eventually("control: its row") { library.rows.value.any { it.vaultState == VaultState.SAFE } }
        settle()
        assertNull(library.noKey(), "before the key was looked for")
        without(on = false)
        settle()
        assertNull(library.noKey(), "off, never a key, and nothing that would go by itself")
        runBlocking { listed("mine", kind = SourceKind.IMPORT) }
        settle()
        assertNull(library.noKey(), "its audio is not here")
        runBlocking { becomesSafe("mine") }
        eventually("an import waits") { library.noKey() == NoKeyNote.IMPORTS_GO }
        without(on = true)
        eventually("on, never a key") { library.noKey() == NoKeyNote.NEW_ONES_GO }

        // A key was saved, and is removed again.
        LocalPrefs(platform.dataDir).apply {
            keySinceMs = clock.now
            keySinceMs = null
        }
        val later = asking()
        later.judged(KeyPresence.None, transcribesNew = true)
        eventually("removed, on") { later.noKey() == NoKeyNote.NEW_ONES_WAIT }
        later.judged(KeyPresence.None, transcribesNew = false)
        eventually("removed, off, nothing waits") { later.noKey() == null }
        runBlocking { transcript("waits", "BLOCKED", "AUTH", finishedBefore = true) } // a second transcript of it waits
        eventually("removed, off, one waits") { later.noKey() == NoKeyNote.ON_HOLD }
        later.judged(KeyPresence.None, transcribesNew = true)
        settle()
        assertEquals(NoKeyNote.ON_HOLD, later.noKey(), "removed, on, one waits")

        // A key that is saved and not proved yet: the run goes on once it works, and nothing says that it was refused.
        later.judged(KEY, transcribesNew = true)
        settle()
        assertEquals(listOf(true, false), listOf(AlertKind.NO_KEY, AlertKind.KEY_REFUSED).map { it in later.kinds() })
    }

    /** E25 on the Mac: with the switch off, what goes by itself after a key is saved is the watched folder too. */
    @Test
    fun noKeyNamesTheWatchedFolder() {
        for ((isMac, note) in listOf(true to NoKeyNote.IMPORTS_AND_FOLDER_GO, false to NoKeyNote.IMPORTS_GO)) world {
            val library = asking(isMac)
            runBlocking {
                listed("mine", kind = SourceKind.IMPORT)
                becomesSafe("mine")
            }
            library.judged(KeyPresence.None, transcribesNew = false)
            eventually("the banner") { library.noKey() != null }
            assertEquals(note, library.noKey(), "on the Mac: $isMac")
        }
    }

    /** E26: "Try now" twice while the first one is at work is one try. */
    @Test
    fun tryNowOnce() = world {
        var tries = 0
        val gate = CompletableDeferred<Unit>()
        val library = asking(tryHeldAgain = { tries++; gate.await() })
        repeat(2) {
            library.tryNow()
            time.scheduler.runCurrent()
        }
        assertEquals(1, tries)
        gate.complete(Unit)
        time.scheduler.runCurrent()
        library.tryNow()
        time.scheduler.runCurrent()
        assertEquals(2, tries, "a later one is a new try")
    }

    /**
     * T-03-34-3: each of the five in the real app, and the platform is told of none. What the library knows of the key, the switch
     * and the old recordings comes from the graph here.
     */
    @Test
    fun noNewNotification() = world {
        val app = graph.library
        fun sees(what: String, check: () -> Boolean) = eventually("$what, not ${app.alerts.value}", check)
        val seen = mutableSetOf<AlertKind>()
        runBlocking {
            graph.wake(WakeReason.APP_OPEN)
            listed("old")
            becomesSafe("old")
        }
        graph.settings.setTranscribeNew(true)
        sees("no key") { app.noKey() == NoKeyNote.NEW_ONES_GO }
        seen += app.kinds()

        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        sees("the question") { app.kinds() == listOf(AlertKind.BACKLOG) }
        runBlocking {
            transcript("failed", "FAILED", "HTTP_5XX")
            transcript("credit", "BLOCKED", "NO_CREDIT")
            transcript("refused", "BLOCKED", "AUTH", httpStatus = 403)
        }
        sees("the others") { app.kinds() == listOf(AlertKind.KEY_REFUSED, AlertKind.NO_CREDIT, AlertKind.TRANSCRIPTS_FAILED, AlertKind.BACKLOG) }
        seen += app.kinds()
        assertEquals(AlertKind.entries.drop(12).toSet(), seen, "each of the five was raised")

        graph.settings.removeKey(Provider.DEEPGRAM)
        sees("the removed key") { app.noKey() == NoKeyNote.ON_HOLD && app.alert(AlertKind.BACKLOG) == null }
        assertEquals(emptyList(), platform.alerts.toList())
    }

    private fun recording(recordedAtMs: Long) = RecordingEntity(
        id = "r1", sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "f1", title = "Fixture", userTitle = null,
        userTitleHlc = null, recordedAtMs = recordedAtMs, durationMs = 1_000, audioVariant = "AUDIO", audioSha256 = null,
        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = recordedAtMs,
    )

    private companion object {
        val KEY = KeyPresence.Present("c0de")
    }
}
