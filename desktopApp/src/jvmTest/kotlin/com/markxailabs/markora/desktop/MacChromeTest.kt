package com.markxailabs.markora.desktop

import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.importer.RefuseReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/** UI-SPEC "Mac specifics", D-04, D-17, T-14: the pure parts of the Mac chrome. */
class MacChromeTest {
    @Test
    fun trayNormal() {
        val normal = listOf(
            TrayEntry("Open App X", TrayAction.OpenWindow),
            TrayEntry("Sync Now", TrayAction.SyncNow),
            TrayEntry("Quit App X", TrayAction.Quit),
        )
        assertEquals(normal, trayMenu("App X", emptySet()))
        assertEquals(normal, trayMenu("App X", setOf(AlertKind.ZERO_LIST, AlertKind.STORAGE_FULL))) // only auth loss changes it
    }

    @Test
    fun trayAuthLoss() {
        val menu = trayMenu("App X", setOf(AlertKind.NEEDS_RECONNECT, AlertKind.DROP_LIST))
        assertEquals(TrayEntry("Plaud sign-in expired. Reconnect…", TrayAction.OpenSettings), menu.first())
        assertEquals(listOf(TrayEntry("Sync Now", TrayAction.SyncNow), TrayEntry("Quit App X", TrayAction.Quit)), menu.drop(1))
    }

    @Test
    fun singleInstance() {
        val dir = Files.createTempDirectory("instance").resolve("not-yet")
        val first = assertNotNull(SingleInstance.acquire(dir))
        assertNull(SingleInstance.acquire(dir), "second acquire in this process")
        assertEquals(3, probe(dir), "a second process got the lock") // T-14 is about another process
        first.close()
        assertEquals(0, probe(dir), "the lock was not released")
        assertNotNull(SingleInstance.acquire(dir)).close()
    }

    /** Runs [SingleInstanceProbe] in a fresh JVM on this test classpath; its exit code says whether it got the lock. */
    private fun probe(dir: Path): Int {
        val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
        val p = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), SingleInstanceProbe::class.java.name, dir.toString())
            .inheritIO().start()
        check(p.waitFor(60, TimeUnit.SECONDS)) { "probe hung" }
        return p.exitValue()
    }

    @Test
    fun droppedPathsOnly() {
        val root = Files.createTempDirectory("drop")
        val file = root.resolve("Meeting notes.m4a").also { it.writeText("abc") }
        val folder = Files.createDirectory(root.resolve("folder.mp3"))
        val link = Files.createSymbolicLink(root.resolve("link.mp3"), file)
        val sources = importSourcesFor(
            listOf(file.toUri().toString(), folder.toUri().toString(), link.toUri().toString(), "https://example.invalid/a.mp3", "not a uri"),
        )
        assertEquals(1, sources.size)
        val s = sources.single()
        assertEquals("Meeting notes.m4a", s.displayName) // the name only, never a path
        assertEquals(3L, s.sizeBytes)
        assertEquals("abc", s.open().use { String(it.readBytes()) })
        assertTrue(Files.exists(file), "the source is copied, never moved")
    }

    /** P2-WR-05: every dropped item is either a source or a refusal the notice can count; none vanishes. */
    @Test
    fun skippedDropsAreRefusals() {
        val root = Files.createTempDirectory("drop")
        val file = root.resolve("a.m4a").also { it.writeText("abc") }
        val folder = Files.createDirectory(root.resolve("folder.mp3"))
        val link = Files.createSymbolicLink(root.resolve("link.mp3"), file)
        val folderLink = Files.createSymbolicLink(root.resolve("folder-link"), folder)
        val gone = root.resolve("gone.mp3")
        fun batch(vararg paths: Path) = importBatchFor(paths.map { it.toUri().toString() })

        assertEquals(listOf(RefuseReason.NOT_AUDIO), batch(folder).second)
        for (p in listOf(link, folderLink, gone)) assertEquals(listOf(RefuseReason.OWN_APP_URI), batch(p).second, p.fileName.toString())
        assertEquals(List(2) { RefuseReason.OWN_APP_URI }, importBatchFor(listOf("https://example.invalid/a.mp3", "not a uri")).second)

        val (sources, refused) = batch(folder, file, link, file, gone)
        assertEquals(listOf<String?>("a.m4a", "a.m4a"), sources.map { it.displayName })
        assertEquals(listOf(RefuseReason.NOT_AUDIO, RefuseReason.OWN_APP_URI, RefuseReason.OWN_APP_URI), refused)
        assertEquals(emptyList<RefuseReason>(), batch(file).second)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun timerWakes() = runTest {
        val calls = mutableListOf<Pair<Long, WakeReason>>()
        backgroundScope.syncTicker(30.minutes) { calls += testScheduler.currentTime to it }
        advanceTimeBy(30.minutes - 1.milliseconds)
        runCurrent()
        assertEquals(emptyList(), calls)
        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(listOf(1_800_000L to WakeReason.TIMER), calls)
        advanceTimeBy(30.minutes)
        runCurrent()
        assertEquals(listOf(1_800_000L to WakeReason.TIMER, 3_600_000L to WakeReason.TIMER), calls)
    }
}

/** Child-JVM probe for [MacChromeTest.singleInstance]: exit 0 when it got the lock, 3 when another holder has it. */
object SingleInstanceProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val lock = SingleInstance.acquire(Paths.get(args[0]))
        lock?.close()
        exitProcess(if (lock == null) 3 else 0)
    }
}
