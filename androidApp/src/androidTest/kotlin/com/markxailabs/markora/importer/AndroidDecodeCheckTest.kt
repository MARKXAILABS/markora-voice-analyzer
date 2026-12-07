package com.markxailabs.markora.importer

import android.media.MediaCodecList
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

    /** ALAC is optional on Android: the oracle for which ALAC branch this device must take (02-12 contract). */
    private val alacDecoder = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .any { !it.isEncoder && it.supportedTypes.any { t -> t.equals("audio/alac", ignoreCase = true) } }

    /** Copies a fixture asset (test APK) to a staging-like `.part` name: the ext argument is the only type hint. */
    private fun staged(name: String): File = File(instrumentation.targetContext.cacheDir, "decodecheck-$name.part").also { out ->
        instrumentation.context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
    }

    private fun run(name: String): DecodeCheckResult = runBlocking {
        check.check(staged(name).path, name.substringAfterLast('.'))
            .also { println("DECODECHECK $name $it mime=${check.lastMime} route=${check.lastRoute}") }
    }

    @Test
    fun positivesArePlayableAtTheirTrueLengthThroughTheirOwnCodec() {
        for ((name, mime, lengthMs) in POSITIVES) {
            val result = run(name)
            if (name == "alac.m4a" && !alacDecoder) {
                assertEquals("$name on a device with no ALAC decoder", DecodeCheckResult.NoDecoder("audio/alac"), result)
                continue
            }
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

    /**
     * 02-12: the Fold's platform MediaExtractor reports ALAC-in-MP4 as `audio/unknown`; the check then reads it
     * through ExoPlayer's own extractors, the route the player takes. ALAC is Playable exactly when the device
     * exposes an `audio/alac` decoder; otherwise it is [DecodeCheckResult.NoDecoder], which the importer refuses
     * with its own line. Both branches assert; the device decides which one runs (the Fold: no decoder).
     */
    @Test
    fun alacFollowsTheDevicesDecoder() {
        val result = run("alac.m4a")
        println("DECODECHECK alac branch=${if (alacDecoder) "decoder" else "no-decoder"}")
        if (alacDecoder) assertTrue("alac.m4a: $result", result is DecodeCheckResult.Playable)
        else assertEquals(DecodeCheckResult.NoDecoder("audio/alac"), result)
        assertEquals("audio/alac", check.lastMime)
        assertEquals("media3", check.lastRoute)
    }

    /**
     * The fallback is a second reader, never a pass: an ALAC file whose decoder config is zeroed (frame length,
     * bit depth, channels, sample rate) is tried by both routes and never Playable: Unplayable where a decoder
     * exists, NoDecoder where none does; the importer refuses either (NEEDS_ATTENTION, never a Safe row).
     */
    @Test
    fun aFileNeitherRouteCanDecodeIsStillUnplayable() {
        val bytes = instrumentation.context.assets.open("alac.m4a").use { it.readBytes() }
        val box = byteArrayOf(0, 0, 0, 0x24, 'a'.code.toByte(), 'l'.code.toByte(), 'a'.code.toByte(), 'c'.code.toByte())
        val at = (0..bytes.size - box.size).single { i -> box.indices.all { bytes[i + it] == box[it] } }
        val config = at + 12 // box header (8) + version/flags (4): ALACSpecificConfig, 24 bytes
        for (i in listOf(0, 1, 2, 3, 5, 9, 20, 21, 22, 23)) bytes[config + i] = 0
        val bad = File(instrumentation.targetContext.cacheDir, "decodecheck-bad-alac.part").apply { writeBytes(bytes) }
        val result = runBlocking { check.check(bad.path, "m4a") }
        println("DECODECHECK bad-alac $result mime=${check.lastMime} route=${check.lastRoute}")
        if (alacDecoder) assertTrue("bad-alac: $result", result is DecodeCheckResult.Unplayable)
        else assertEquals("bad-alac: $result", DecodeCheckResult.NoDecoder("audio/alac"), result)
        assertEquals("both routes tried", "media3", check.lastRoute)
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
            // 02-12: Plaud's layout, an Opus stream grouped with a non-audio one (tools/make-plaud-shape-fixture.sh).
            Triple("plaud-shape.ogg", "audio/opus", 2_000),
        )
    }
}
