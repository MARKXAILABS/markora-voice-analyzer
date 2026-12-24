package com.markxailabs.markora.app

import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.ui.library.ImportNotice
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

        fun close() {
            scope.cancel()
            real.cancel()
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

    private fun recording(recordedAtMs: Long) = RecordingEntity(
        id = "r1", sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "f1", title = "Fixture", userTitle = null,
        userTitleHlc = null, recordedAtMs = recordedAtMs, durationMs = 1_000, audioVariant = "AUDIO", audioSha256 = null,
        duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
        sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = recordedAtMs,
    )
}
