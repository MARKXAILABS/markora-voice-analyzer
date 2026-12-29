package com.markxailabs.markora.app

import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.AudioBlobEntity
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
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.ui.library.rowSummary
import com.markxailabs.markora.ui.shell.SystemDateText
import com.markxailabs.markora.ui.transcript.TranscriptUi
import com.markxailabs.markora.vault.VaultState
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
        private val platform = JvmTestPlatform(net, "unused", clock.now, grant = false)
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

    private fun recording(recordedAtMs: Long) = RecordingEntity(
        id = "r1", sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "f1", title = "Fixture", userTitle = null,
        userTitleHlc = null, recordedAtMs = recordedAtMs, durationMs = 1_000, audioVariant = "AUDIO", audioSha256 = null,
        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = recordedAtMs,
    )
}
