package com.markxailabs.markora.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.SeededTranscript
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.transcript.findAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createFile
import kotlin.io.path.createSymbolicLinkPointingTo
import kotlin.io.path.createTempDirectory
import kotlin.io.path.fileSize
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A transcript opened by its file (03-38). It opens what it is given and never a vault's database (T-03-38-1). */
@OptIn(ExperimentalTestApi::class)
class TranscriptFileTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun end() = scope.cancel()

    private fun Path.names() = listDirectoryEntries().map { it.name }.sorted()

    /** All that the device suite does with it, in its order. */
    @Test
    fun opensAFileByPath() {
        val dir = createTempDirectory("perf")
        val file = dir.resolve("vault.db")
        openVaultDatabase(file).let { db ->
            runBlocking { SeededTranscript.writeTo(db) }
            db.close()
        }
        val lines = SeededTranscript.lines()
        val hour29 = 29 * 3_600_000L
        TranscriptFile(file, scope).use { t ->
            runSkikoComposeUiTest(Size(400f, 900f), Density(1f)) {
                setContent { t.Screen() }
                go { t.ready() }
                assertEquals(0, count(hasText(lines[0].text)), "nothing before it is opened")
                go { t.open() }
                assertEquals(1, count(hasText(lines[0].text)))

                go { t.goTo(hour29) }
                onRoot().performTouchInput { click(center) }
                val at = go { t.marked(hour29) }
                val marked = lines.single { it.startMs == at }
                fun isMarked() = count(hasText(marked.text) and hasStateDescription("Current line")) == 1
                assertTrue(at in hour29..hour29 + 60_000 && isMarked(), "the tapped line, on that screen")

                go { t.playAt(at + 1_000) }
                assertTrue(isMarked(), "a tick inside the line")
                go { t.playAt(marked.endMs + 300) }
                assertTrue(count(hasText(lines[marked.idx + 1].text) and hasStateDescription("Current line")) == 1, "the line after it")

                val places = findAll(lines.map { it.text }, "table", wholeWords = false).size
                assertEquals(places, go { t.find("table") })
                assertEquals(1, count(hasText("1 of $places")))
                t.endFind()
                waitForIdle()
                assertEquals(0, count(hasText("1 of $places")))

                go { t.goTo(0) }
                assertEquals(1, count(hasText(lines[0].text)))
                go { t.scroll(dpPerSecond = 6_000, forMs = 500) }
                assertEquals(0, count(hasText(lines[0].text)), "3,000 dp further down")
            }
        }
        assertTrue(scope.isActive, "the scope is the caller's")
        assertEquals(listOf("vault.db"), dir.names() - "vault.db.lck", "closed; the empty lock file is Room's, and it leaves it")
        assertEquals(60_000, TranscriptFile.measureAudio(SyntheticOgg.write(dir, 60_000)))
    }

    private fun ComposeUiTest.count(what: SemanticsMatcher) = onAllNodes(what).fetchSemanticsNodes().size

    /** The suite waits in a coroutine; here the frames only come while the test asks for them. */
    private fun <T> ComposeUiTest.go(act: suspend () -> T): T {
        val done = scope.async { act() }
        waitUntil(timeoutMillis = 20_000) { done.isCompleted }
        return runBlocking { done.await() }
    }

    @Test
    fun refusesAMissingFile() {
        val dir = createTempDirectory("perf")
        val refused = assertFailsWith<IllegalArgumentException> { TranscriptFile(dir.resolve("vault.db"), scope) }
        assertTrue("not there" in refused.message!!, refused.message)
        assertEquals(emptyList(), dir.names(), "SQLite would have made one")
    }

    /** Whatever of a vault stands beside it, and also where only a link leads there. */
    @Test
    fun refusesAVaultFolder() {
        for (part in listOf("prefs.properties", "audio", "vault")) {
            val vault = createTempDirectory("vault-folder")
            val file = vault.resolve("vault.db").createFile() // an empty file is an empty database: opened, it would be filled
            if (part == "prefs.properties") vault.resolve(part).writeText("") else vault.resolve(part).createDirectory()
            val link = createTempDirectory("perf").resolve("vault.db").createSymbolicLinkPointingTo(file)
            for (path in listOf(file, link)) {
                val refused = assertFailsWith<IllegalArgumentException>("$part, $path") { TranscriptFile(path, scope) }
                assertTrue(part in refused.message!! && vault.name !in refused.message!!, refused.message)
            }
            assertEquals(listOf(part, "vault.db").sorted(), vault.names(), "no side file, so it was never opened")
            assertEquals(0, file.fileSize())
        }
    }
}
