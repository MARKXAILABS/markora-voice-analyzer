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
 * Playable at their true length ± 100 ms through the codec ExoPlayer would use (Opus and Vorbis inside Ogg proven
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
    fun positivesArePlayableAtTheirTrueLengthThroughTheirOwnCodec() {
        for ((name, mime, lengthMs) in POSITIVES) {
            val result = run(name)
            assertTrue("$name: $result", result is DecodeCheckResult.Playable)
            val ms = (result as DecodeCheckResult.Playable).durationMs ?: error("$name: no duration")
            assertTrue("$name duration $ms want $lengthMs", abs(ms - lengthMs) <= 100)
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
        // name, codec route, true length in ms (ffprobe; ALAC and the WAVs are 2 s to stay under C-15's 100 KB cap,
        // the same lengths DesktopPlatformTest checks).
        val POSITIVES = listOf(
            Triple("aac.m4a", "audio/mp4a-latm", 5_000),
            Triple("alac.m4a", "audio/alac", 2_000),
            Triple("cbr.mp3", "audio/mpeg", 5_000),
            Triple("vbr-id3.mp3", "audio/mpeg", 5_000),
            Triple("s16.wav", "audio/raw", 2_000),
            Triple("f32.wav", "audio/raw", 2_000),
            Triple("opus.ogg", "audio/opus", 5_000),
            Triple("opus.opus", "audio/opus", 5_000),
            Triple("vorbis.ogg", "audio/vorbis", 5_000),
        )
    }
}
