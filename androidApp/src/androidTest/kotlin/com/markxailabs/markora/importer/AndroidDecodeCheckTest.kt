package com.markxailabs.markora.importer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * Device suite (02-09, run on the Fold in 02-12): AndroidDecodeCheck over every C-15 fixture. Positives are
 * Playable at 5 s ± 100 ms through the codec ExoPlayer would use (Opus and Vorbis inside Ogg proven
 * separately); negatives never crash, and each outcome is printed as `DECODECHECK <name> <outcome>`.
 */
@RunWith(AndroidJUnit4::class)
class AndroidDecodeCheckTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val check = AndroidDecodeCheck()

    /** Copies a fixture asset (test APK) to a staging-like `.part` name: the ext argument is the only type hint. */
    private fun staged(name: String): File = File(instrumentation.targetContext.cacheDir, "decodecheck-$name.part").also { out ->
        instrumentation.context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
    }

    private fun run(name: String): DecodeCheckResult = runBlocking {
        check.check(staged(name).path, name.substringAfterLast('.')).also { println("DECODECHECK $name $it mime=${check.lastMime}") }
    }

    @Test
    fun positivesArePlayableAtFiveSecondsThroughTheirOwnCodec() {
        for ((name, mime) in POSITIVES) {
            val result = run(name)
            assertTrue("$name: $result", result is DecodeCheckResult.Playable)
            val ms = (result as DecodeCheckResult.Playable).durationMs ?: error("$name: no duration")
            assertTrue("$name duration $ms", abs(ms - 5_000) <= 100)
            assertEquals("$name codec route", mime, check.lastMime)
        }
    }

    @Test
    fun notAudioIsUnplayable() {
        for (name in listOf("text.mp3", "empty.mp3")) {
            assertTrue("$name", run(name) is DecodeCheckResult.Unplayable)
        }
    }

    /** The sniffer refuses these before any decode; here the call only has to return, never crash. */
    @Test
    fun otherNegativesReturnWithoutCrashing() {
        for (name in listOf("truncated.mp3", "native.flac", "mp3-in.wav", "adts.aac")) run(name)
    }

    private companion object {
        val POSITIVES = listOf(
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
