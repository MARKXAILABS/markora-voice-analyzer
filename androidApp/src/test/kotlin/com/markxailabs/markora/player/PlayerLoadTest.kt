package com.markxailabs.markora.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import java.util.Collections
import androidx.media3.common.Player as ExoPlayerApi

/** P1-WR-03: a new load stops the recording before it, and its error outlives the play() that follows. */
class PlayerLoadTest {
    @get:Rule val tmp = TemporaryFolder()

    private val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** A controller that only records what it is told. */
    private val controller = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayerApi::class.java)) { _, m, _ ->
        calls += m.name
        null
    } as ExoPlayerApi

    private val stopped = listOf("pause", "stop", "clearMediaItems")
    private val previous = PlayerState(PlayerStatus.PLAYING, 42_000, 60_000, 1.5f, null)
    private val missing = PlayerState(PlayerStatus.ERROR, 0, 5_000, 1.0f, PlayerError.FILE_MISSING)

    @Test
    fun aMissingFileStillStopsTheRecordingBeforeIt() = runBlocking {
        assertNull(switchTo(controller, File(tmp.root, "gone.ogg"), File(tmp.root, "copy.ogg")))
        assertEquals(stopped, calls)
    }

    @Test
    fun switchingStopsTheRecordingBeforeIt() = runBlocking {
        val next = tmp.newFile("next.mp3")
        assertEquals(next, switchTo(controller, next, File(tmp.root, "copy.ogg")))
        assertEquals(stopped, calls)
    }

    @Test
    fun aLoadIsShownInsteadOfWhatTheControllerStillReports() {
        val loading = PlayerState(PlayerStatus.LOADING, 0, 5_000, 1.0f, null)
        assertEquals(loading.copy(speed = 1.5f), shownState(loading, previous))
        assertEquals(missing.copy(speed = 1.5f), shownState(missing, previous))
        assertEquals("no load under way", previous, shownState(null, previous))
    }

    @Test
    fun playDoesNothingUntilTheLoadedItemIsThere() {
        assertFalse(mayPlay(missing, missing))
        assertFalse(mayPlay(PlayerState(PlayerStatus.LOADING, 0, null, 1f, null), previous))
        assertFalse("an item that failed to play", mayPlay(null, missing.copy(error = PlayerError.UNSUPPORTED_FORMAT)))
        assertTrue(mayPlay(null, previous.copy(status = PlayerStatus.PAUSED)))
        assertTrue(mayPlay(null, previous.copy(status = PlayerStatus.ENDED)))
    }
}
