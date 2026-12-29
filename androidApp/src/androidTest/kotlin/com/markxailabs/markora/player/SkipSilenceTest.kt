package com.markxailabs.markora.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Device suite (T-14, run on the Fold in 03-24): the real sink, session and controller with skip silence. Where the sound
 * is follows from the clock: it plays without a gap, so the time since it began says which sound is heard.
 *
 * The audio is made here, in the app's cache; it never comes near the vault.
 */
@RunWith(AndroidJUnit4::class)
class SkipSilenceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target = instrumentation.targetContext

    /** Tones of [TONE_MS] with [PAUSES_MS] between them, soft: the phone's owner may be next to it. */
    private val audio: File by lazy {
        val pcm = ByteBuffer.allocate(2 * PER_MS * (TONE_MS * (PAUSES_MS.size + 1) + PAUSES_MS.sum())).order(ByteOrder.LITTLE_ENDIAN)
        for (tone in 0..PAUSES_MS.size) {
            for (i in 0 until TONE_MS * PER_MS) pcm.putShort((1_500 * sin(2 * PI * 440 * i / HZ)).toInt().toShort())
            if (tone < PAUSES_MS.size) repeat(PAUSES_MS[tone] * PER_MS) { pcm.putShort(0) }
        }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + pcm.capacity()).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(HZ).putInt(HZ * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(pcm.capacity())
        File(target.cacheDir, "skip-silence.wav").apply { writeBytes(header.array() + pcm.array()) }
    }

    private fun startInFile(tone: Int) = tone * TONE_MS + PAUSES_MS.take(tone).sum()

    /** When a tone is heard at 1x, if the pauses before number [firstSkipped] are played whole. */
    private fun startHeard(tone: Int, firstSkipped: Int) =
        tone * TONE_MS + PAUSES_MS.take(tone).withIndex().sumOf { (i, ms) -> if (i < firstSkipped) ms else SilenceRule.KEEP_MS }

    private class Shown(val atMs: Long, val state: PlayerState)

    /**
     * Plays [audio] to its end and checks every position the screen got while a tone was heard. The first [SETTLE_MS] of a
     * tone are left out: the sink tells the screen of a gap 100 ms after it is heard, which at 2x is after the tone began.
     */
    private fun positionHolds(speed: Double, firstSkipped: Int, whilePlaying: suspend (AndroidPlayer) -> Unit = {}) = runBlocking {
        val player = AndroidPlayer(target)
        try {
            player.setSpeed(speed.toFloat())
            player.setSkipSilence(firstSkipped == 0)
            withTimeout(15_000) { player.load(audio.path, null) }
            val shown = Collections.synchronizedList(mutableListOf<Shown>())
            val watch = launch(Dispatchers.Default) { player.state.collect { shown += Shown(SystemClock.elapsedRealtime(), it) } }
            player.play()
            whilePlaying(player)
            withTimeout(60_000) { player.state.first { it.status == PlayerStatus.ENDED } }
            val endedAt = SystemClock.elapsedRealtime()
            watch.cancelAndJoin()

            val playing = shown.toList().filter { it.state.status == PlayerStatus.PLAYING }
            val begins = playing.filter { it.state.positionMs in 300..1_300 }.map { it.atMs - it.state.positionMs / speed }.sorted()
            assertTrue("no position during the first tone", begins.isNotEmpty())
            val beganAt = begins[begins.size / 2]

            for (tone in 1..PAUSES_MS.size) {
                val from = beganAt + startHeard(tone, firstSkipped) / speed
                val during = playing.filter { it.atMs - from in SETTLE_MS..TONE_MS / speed - 50 }
                assertTrue("${speed}x, tone $tone: no position while it was heard", during.isNotEmpty())
                for (s in during) {
                    val heard = startInFile(tone) + (s.atMs - from) * speed
                    println("SKIP speed=$speed tone=$tone off_ms=${(s.state.positionMs - heard).toInt()}")
                    assertTrue("${speed}x, tone $tone: shown ${s.state.positionMs}, heard $heard", abs(s.state.positionMs - heard) <= 150)
                }
            }
            val want = (startHeard(PAUSES_MS.size, firstSkipped) + TONE_MS) / speed
            assertTrue("${speed}x: ended after ${endedAt - beganAt} ms, want $want", abs(endedAt - beganAt - want) <= 700)
        } finally {
            player.setSkipSilence(false) // the service keeps both for whatever plays next
            player.setSpeed(1f)
            player.pause()
            player.close()
        }
    }

    @Test
    fun clicksAfterPausesAt1x() = positionHolds(1.0, firstSkipped = 0)

    @Test
    fun clicksAfterPausesAt2x() = positionHolds(2.0, firstSkipped = 0)

    /** The first pause is played whole; the setting goes on during the second tone, and holds from the pause after it. */
    @Test
    fun toggleWhilePlaying() = positionHolds(1.0,firstSkipped = 1) { player ->
        withTimeout(20_000) { player.state.first { it.positionMs >= startInFile(1) + 50 } }
        player.setSkipSilence(true)
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    /** The service itself: our own screen gets the command, a controller under another name does not. */
    @Test
    fun onlyOurOwnControllerIsOfferedTheCommand() {
        fun offered(context: Context): Boolean? {
            val future = onMain {
                MediaController.Builder(context, SessionToken(target, ComponentName(target, PlaybackService::class.java)))
                    .setApplicationLooper(Looper.getMainLooper())
                    .buildAsync()
            }
            val controller = runCatching { future.get(15, TimeUnit.SECONDS) }.getOrNull()
            return onMain { controller?.isSessionCommandAvailable(COMMAND) }.also { onMain { MediaController.releaseFuture(future) } }
        }
        assertEquals(true, offered(target))
        val asOther = offered(instrumentation.context) // the test's own package; Media3 may also refuse it outright
        println("SKIP other_package=${if (asOther == null) "refused" else "joined"}")
        assertTrue("offered to another package", asOther != true)
    }

    /** The two answers of the callback, for controllers that Media3 would let in. */
    @OptIn(UnstableApi::class)
    @Test
    fun aForeignControllerHasNoSuchCommand() {
        val player = onMain { ExoPlayer.Builder(target).build() }
        val session = onMain { MediaSession.Builder(target, player).setId("skip-silence-test").build() }
        try {
            val callback = SkipSilenceCallback(player, target.packageName)
            fun controller(name: String, verified: Boolean) =
                ControllerInfo.createTestOnlyControllerInfo(name, Process.myPid(), Process.myUid(), 1, 1, true, Bundle.EMPTY, verified)

            fun offered(c: ControllerInfo) = onMain { callback.onConnectAsync(session, c).get().availableSessionCommands.contains(COMMAND) }
            fun send(c: ControllerInfo) = onMain { callback.onCustomCommand(session, c, COMMAND, skipSilenceArgs(true)).get().resultCode }

            for (other in listOf(controller("other.app", true), controller(target.packageName, false))) {
                assertFalse(offered(other))
                assertEquals(SessionResult.RESULT_ERROR_PERMISSION_DENIED, send(other))
                assertFalse(onMain { player.skipSilenceEnabled })
            }
            val own = controller(target.packageName, true)
            assertTrue(offered(own))
            assertEquals(SessionResult.RESULT_SUCCESS, send(own))
            assertTrue(onMain { player.skipSilenceEnabled })
        } finally {
            onMain {
                session.release()
                player.release()
            }
        }
    }

    private companion object {
        const val HZ = 16_000
        const val PER_MS = HZ / 1_000
        const val TONE_MS = 1_500
        const val SETTLE_MS = 150.0
        val PAUSES_MS = listOf(1_000, 1_500, 2_250, 3_000)
        val COMMAND = SessionCommand(SKIP_SILENCE, Bundle.EMPTY)
    }
}
