package com.markxailabs.markora.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** D-16: every way out of the Mac app stores an open correction. No window: what Main.kt decides, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class QuitTest {
    private fun TestScope.app(on: TestDispatcher = StandardTestDispatcher(testScheduler)) = CoroutineScope(SupervisorJob() + on)

    @Test
    fun quitFlushesFirst() = runTest {
        val app = app()
        val seen = mutableListOf<String>()
        fun mark(what: String) { seen += "$what, app ${if (app.isActive) "running" else "cancelled"}" }
        quit(
            flush = {
                mark("flush")
                delay(200)
                mark("stored")
            },
            app, AtomicBoolean(), exit = { mark("exit") },
        )
        advanceUntilIdle()
        assertEquals(listOf("flush, app running", "stored, app running", "exit, app cancelled"), seen)
    }

    @Test
    fun quitNeverHangs() = runTest {
        val hanging = mapOf<String, suspend () -> Unit>(
            "waits for ever" to { awaitCancellation() },
            "cannot even be cancelled" to { withContext(NonCancellable) { awaitCancellation() } },
        )
        for ((name, flush) in hanging) {
            val app = app()
            var exits = 0
            quit(flush, app, AtomicBoolean()) { exits++ }
            advanceTimeBy(2_999)
            runCurrent()
            assertEquals(0, exits, "$name: a slow save gets its 3 seconds")
            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, exits, name)
            assertFalse(app.isActive, name)
        }

        val throwing = mapOf<String, suspend () -> Unit>(
            "throws" to { error("disk full") },
            "is cancelled" to { throw CancellationException("gone") },
        )
        for ((name, flush) in throwing) {
            val app = app()
            val start = currentTime
            var exits = 0
            quit(flush, app, AtomicBoolean()) { exits++ }
            runCurrent()
            assertEquals(1, exits, "$name: nothing is left to wait for")
            assertEquals(start, currentTime, name)
            assertFalse(app.isActive, name)
        }
    }

    /** The tray's Quit and Cmd+Q while the first one still saves. */
    @Test
    fun quitTwiceExitsOnce() = runTest {
        val app = app()
        val once = AtomicBoolean()
        var flushes = 0
        val exits = mutableListOf<String>()
        fun quitBy(who: String) = quit(flush = { flushes++; delay(200) }, app, once) { exits += who }
        quitBy("tray")
        runCurrent()
        quitBy("Cmd+Q")
        advanceUntilIdle()
        quitBy("Dock")
        advanceUntilIdle()
        assertEquals(listOf("tray"), exits)
        assertEquals(1, flushes)
    }

    @Test
    fun hidingTheWindowSaves() = runTest {
        val saves = mapOf<String, suspend () -> Unit>("stores" to {}, "hangs" to { awaitCancellation() }, "throws" to { error("disk full") })
        for ((name, save) in saves) {
            val app = app(UnconfinedTestDispatcher(testScheduler))
            val seen = mutableListOf<String>()
            closeWindow(flush = { seen += "flush"; save() }, app, hide = { seen += "hide" }, exit = { seen += "exit" })
            advanceUntilIdle()
            assertEquals(listOf("flush", "hide"), seen, name)
            assertTrue(app.isActive, "$name: the app goes on in the tray (D-04)")
        }

        val seen = mutableListOf<String>()
        closeWindow(flush = null, app(), hide = { seen += "hide" }, exit = { seen += "exit" })
        advanceUntilIdle()
        assertEquals(listOf("exit"), seen, "before consent there is no graph, so nothing to save")
    }
}
