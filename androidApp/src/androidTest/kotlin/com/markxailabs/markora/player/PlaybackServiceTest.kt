package com.markxailabs.markora.player

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.markxailabs.markora.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Device suite (02-09, run on the Fold in 02-12): AndroidPlayer → MediaController → PlaybackService's ExoPlayer
 * on every positive C-15 fixture, codec routing per codec (Opus and Vorbis inside Ogg proven separately), and
 * playback surviving an Activity recreation (D-20, T-02-09-3). Runs on the instrumentation thread; the player
 * hops to main itself.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    /** Copies a fixture asset (test APK) into the app's cache, where the same-process service can open it. */
    private fun fixture(name: String): File = File(target.cacheDir, "playback-$name").also { out ->
        instrumentation.context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
    }

    @Test
    fun everyPositiveFixtureLoadsSeeksAndPlaysToTheEnd() = runBlocking {
        for ((name, mime) in EXPECTED_MIME) {
            val player = AndroidPlayer(target)
            try {
                withTimeout(15_000) { player.load(fixture(name).path, null) }
                val loaded = player.state.value
                assertEquals("$name status", PlayerStatus.PAUSED, loaded.status)
                val duration = loaded.durationMs ?: error("$name: no duration")
                assertTrue("$name duration $duration", abs(duration - 5_000) <= 100)
                assertEquals("$name codec route", mime, player.trackMime)
                println("PLAYBACK $name mime=${player.trackMime} durationMs=$duration")

                for (t in SEEKS) {
                    player.seekTo(t)
                    delay(400) // let the session report the settled position, not only the controller's mask
                    val s = withTimeout(5_000) { player.state.first { it.status != PlayerStatus.LOADING } }
                    assertEquals("$name after seek $t", PlayerStatus.PAUSED, s.status)
                    assertTrue("$name seek $t landed at ${s.positionMs}", abs(s.positionMs - t) <= 100)
                }

                // From the last seek, decoding has to run through to the real end of the file.
                player.play()
                val end = withTimeout(5_000) { player.state.first { it.status == PlayerStatus.ENDED || it.status == PlayerStatus.ERROR } }
                assertEquals("$name end ${end.error}", PlayerStatus.ENDED, end.status)
            } finally {
                player.close()
            }
        }
    }

    @Test
    fun survivesActivityRecreation() = runBlocking {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val first = AndroidPlayer(target)
            withTimeout(15_000) { first.load(fixture("opus.ogg").path, null) }
            first.setSpeed(0.75f) // 6.7 s of audio: room for the recreation and the measurement below
            first.play()
            withTimeout(5_000) { first.state.first { it.status == PlayerStatus.PLAYING } }

            scenario.recreate() // what a fold/unfold does to the Activity
            first.close() // the composition that held it went with the old Activity

            val second = AndroidPlayer(target) // the new composition's player joins the same session
            try {
                val joined = withTimeout(5_000) { second.state.first { it.status == PlayerStatus.PLAYING } }
                delay(800)
                val later = second.state.value
                assertEquals(PlayerStatus.PLAYING, later.status)
                assertTrue(
                    "position advanced ${joined.positionMs} -> ${later.positionMs}",
                    later.positionMs >= joined.positionMs + 400,
                )
                println("PLAYBACK recreation joined=${joined.positionMs} later=${later.positionMs}")
            } finally {
                second.pause()
                second.close()
            }
        }
    }

    private companion object {
        val SEEKS = listOf(500L, 1_500L, 2_500L, 3_500L, 4_500L)

        /** The 9 C-15 positives and the sample MIME ExoPlayer must select for each. */
        val EXPECTED_MIME = listOf(
            "aac.m4a" to "audio/mp4a-latm",
            "alac.m4a" to "audio/alac",
            "cbr.mp3" to "audio/mpeg",
            "vbr-id3.mp3" to "audio/mpeg",
            "s16.wav" to "audio/raw",
            "f32.wav" to "audio/raw",
            "opus.ogg" to "audio/opus",
            "opus.opus" to "audio/opus",
            "vorbis.ogg" to "audio/vorbis",
        )
    }
}
