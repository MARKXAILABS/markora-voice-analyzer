package com.markxailabs.markora.player

import android.media.MediaCodecList
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.markxailabs.markora.MainActivity
import com.markxailabs.markora.assertScreenOnAndUnlocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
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

    /** ALAC is optional on Android (02-12 contract): with no app-visible decoder the player must say so, not play silence. */
    private val alacDecoder = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .any { !it.isEncoder && it.supportedTypes.any { t -> t.equals("audio/alac", ignoreCase = true) } }

    /** Copies a fixture asset (test APK) into the app's cache, where the same-process service can open it. */
    private fun fixture(name: String): File = File(target.cacheDir, "playback-$name").also { out ->
        instrumentation.context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
    }

    @Test
    fun everyPositiveFixtureLoadsSeeksAndPlaysToTheEnd() = runBlocking {
        for ((name, mime, lengthMs) in EXPECTED) {
            val player = AndroidPlayer(target)
            try {
                withTimeout(15_000) { player.load(fixture(name).path, null) }
                val loaded = player.state.value
                if (name == "alac.m4a" && !alacDecoder) {
                    println("PLAYBACK $name branch=no-decoder state=$loaded")
                    assertEquals("$name with no ALAC decoder", PlayerStatus.ERROR, loaded.status)
                    assertEquals(PlayerError.UNSUPPORTED_FORMAT, loaded.error)
                    player.play()
                    delay(600)
                    assertEquals("$name play() keeps the error, never silence", PlayerStatus.ERROR, player.state.value.status)
                    continue
                }
                assertEquals("$name status", PlayerStatus.PAUSED, loaded.status)
                val duration = loaded.durationMs ?: error("$name: no duration")
                assertTrue("$name duration $duration want $lengthMs", abs(duration - lengthMs) <= 100)
                assertEquals("$name codec route", mime, player.trackMime)
                println("PLAYBACK $name mime=${player.trackMime} durationMs=$duration")

                for (t in SEEK_FRACTIONS.map { (it * lengthMs).toLong() }) {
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

    /** 02-12: a load never inherits "play" from the item before it (the desktop player stops first, too). */
    @Test
    fun loadAfterAnEndedItemLandsPaused() = runBlocking {
        val player = AndroidPlayer(target)
        try {
            withTimeout(15_000) { player.load(fixture("cbr.mp3").path, null) }
            player.seekTo(4_500)
            player.play()
            withTimeout(5_000) { player.state.first { it.status == PlayerStatus.ENDED } }

            withTimeout(15_000) { player.load(fixture("aac.m4a").path, null) }
            assertEquals(PlayerStatus.PAUSED, player.state.value.status)
            delay(600)
            val later = player.state.value
            assertEquals(PlayerStatus.PAUSED, later.status)
            assertTrue("did not advance: ${later.positionMs}", later.positionMs <= 100)
        } finally {
            player.close()
        }
    }

    /** P1-WR-03: the recording before a missing one stops, and the play() after the load does not erase the error. */
    @Test
    fun loadingAMissingFileStopsTheOneBeforeItAndKeepsTheError() = runBlocking {
        val player = AndroidPlayer(target)
        try {
            withTimeout(15_000) { player.load(fixture("cbr.mp3").path, null) }
            player.play()
            withTimeout(5_000) { player.state.first { it.status == PlayerStatus.PLAYING } }

            withTimeout(15_000) { player.load(File(target.cacheDir, "no-such-recording.mp3").path, null) }
            player.play()
            delay(600)
            assertEquals(PlayerStatus.ERROR, player.state.value.status)
            assertEquals(PlayerError.FILE_MISSING, player.state.value.error)

            withTimeout(15_000) { player.load(fixture("aac.m4a").path, null) }
            assertEquals("the next load clears it", PlayerStatus.PAUSED, player.state.value.status)
        } finally {
            player.close()
        }
    }

    /** P1-WR-03: from the moment of the switch until the new item is ready, nothing reads PLAYING. */
    @Test
    fun switchingWhilePlayingNeverShowsTheOldOnePlaying() = runBlocking {
        val player = AndroidPlayer(target)
        try {
            withTimeout(15_000) { player.load(fixture("cbr.mp3").path, null) }
            player.play()
            withTimeout(5_000) { player.state.first { it.status == PlayerStatus.PLAYING } }

            val next = fixture("plaud-shape.ogg").path
            val seen = Collections.synchronizedList(mutableListOf<PlayerStatus>())
            val loading = launch(Dispatchers.Default) { player.load(next, null) }
            withTimeout(5_000) { player.state.first { it.status == PlayerStatus.LOADING } }
            val watch = launch(Dispatchers.Default) { player.state.collect { seen += it.status } }
            withTimeout(15_000) { loading.join() }
            watch.cancelAndJoin()
            assertTrue("states during the switch: $seen", PlayerStatus.PLAYING !in seen)
            assertEquals(PlayerStatus.PAUSED, player.state.value.status)
        } finally {
            player.close()
        }
    }

    @Test
    fun survivesActivityRecreation() = runBlocking {
        assertScreenOnAndUnlocked(target)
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
        /** 10 %, 30 %, 50 %, 70 % and 90 % of each fixture: 500 ms … 4.5 s on a 5 s file, as before. */
        val SEEK_FRACTIONS = listOf(0.1, 0.3, 0.5, 0.7, 0.9)

        /**
         * The 9 C-15 positives, the sample MIME ExoPlayer must select for each, and the true length in ms
         * (ffprobe; ALAC and the WAVs are 2 s for C-15's 100 KB cap, as in AndroidDecodeCheckTest).
         */
        val EXPECTED = listOf(
            Triple("aac.m4a", "audio/mp4a-latm", 5_000),
            Triple("alac.m4a", "audio/alac", 2_000),
            Triple("cbr.mp3", "audio/mpeg", 5_000),
            Triple("vbr-id3.mp3", "audio/mpeg", 5_000),
            Triple("s16.wav", "audio/raw", 2_000),
            Triple("f32.wav", "audio/raw", 2_000),
            Triple("opus.ogg", "audio/opus", 5_000),
            Triple("opus.opus", "audio/opus", 5_000),
            Triple("vorbis.ogg", "audio/vorbis", 5_000),
            // 02-12: Plaud's layout, an Opus stream grouped with a non-audio one (tools/make-plaud-shape-fixture.sh).
            Triple("plaud-shape.ogg", "audio/opus", 2_000),
        )
    }
}
