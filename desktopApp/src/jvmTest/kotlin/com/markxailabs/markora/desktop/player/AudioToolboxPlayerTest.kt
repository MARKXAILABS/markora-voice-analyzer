package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.desktop.requireMacOs
import com.markxailabs.markora.player.PlayerError
import com.markxailabs.markora.player.PlayerStatus
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.io.path.createTempFile
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * D-21 S-AT on macOS (T-19: fails, never skips, under REQUIRE_MACOS_AUDIO=1). Each positive non-Opus fixture
 * (C-15: a 200 Hz→2.2 kHz sweep, 5 s at 48 kHz; the WAV and ALAC ones 2 s at 8 kHz to fit the size cap)
 * decodes to the end through AudioToolbox and seeks to 0/25/50/75/95 %: every seek's audio is placed in the
 * file's own full decode by cross-correlation and must land exactly (Vorbis: within 20 ms, D-21 M2).
 */
class AudioToolboxPlayerTest {
    private fun fx(name: String): Path = Paths.get(System.getProperty("markora.fixtures")).resolve(name)

    private fun decodesAndSeeks(name: String, rate: Int, channels: Int, durationMs: Long, maxSeekErrMs: Double = 0.0) {
        requireMacOs()
        val r = AudioCheck.run(fx(name))
        assertEquals(DecodePath.AUDIOTOOLBOX, r.path, "$name decode path")
        assertEquals(rate, r.sampleRate, "$name rate")
        assertEquals(channels, r.channels, "$name channels")
        assertTrue(abs(r.durationMs - durationMs) <= 60, "$name header ${r.durationMs} ms vs $durationMs ms")
        assertTrue(abs(r.decodedMs - durationMs) <= 60, "$name decoded ${r.decodedMs} ms vs $durationMs ms")
        assertEquals(AudioCheck.FRACTIONS.size, r.seekErrMs.size)
        r.seekErrMs.forEachIndexed { i, e ->
            assertNotNull(e, "$name seek to ${r.targets[i]}: no confident match in the full decode")
            assertTrue(e <= maxSeekErrMs, "$name seek to frame ${r.targets[i]} landed $e ms off (max $maxSeekErrMs)")
        }
        assertTrue(r.maxSeekMs < 300.0, "$name seek + read took ${r.maxSeekMs} ms")
        assertTrue(r.ok)
    }

    @Test fun s16WavDecodesAndSeeksExactly() = decodesAndSeeks("s16.wav", 8000, 1, 2000)

    @Test fun f32WavDecodesAndSeeksExactly() = decodesAndSeeks("f32.wav", 8000, 1, 2000)

    @Test fun cbrMp3DecodesAndSeeksExactly() = decodesAndSeeks("cbr.mp3", 48000, 1, 5000)

    @Test fun vbrId3Mp3DecodesAndSeeksExactly() = decodesAndSeeks("vbr-id3.mp3", 48000, 1, 5000)

    @Test fun aacM4aDecodesAndSeeksExactly() = decodesAndSeeks("aac.m4a", 48000, 1, 5000)

    @Test fun alacM4aDecodesAndSeeksExactly() = decodesAndSeeks("alac.m4a", 8000, 1, 2000)

    @Test fun vorbisOggDecodesAndSeeksWithin20ms() = decodesAndSeeks("vorbis.ogg", 48000, 2, 5000, maxSeekErrMs = 20.0)

    /** 02-CHECKER-ISSUES Opus/Vorbis warning: Ogg/Vorbis must take the AudioToolbox path, never Concentus. */
    @Test
    fun oggVorbisRoutesToAudioToolboxAndDecodesEverySample() = runBlocking<Unit> {
        requireMacOs()
        val f = fx("vorbis.ogg")
        assertEquals(DecodePath.AUDIOTOOLBOX, decodePathFor(f))
        openDecoder(f).use { d ->
            assertIs<AudioToolboxDecoder>(d)
            assertEquals(2, d.channels) // the 02-01 Vorbis fixture is stereo; the Opus ones are mono
            assertEquals(48000, d.sampleRate)
            assertEquals(240_000L, d.totalFrames)
            assertEquals(240_000L, decodedFrames(d))
        }
        DesktopPlayer(outputFactory = ::CountingOutput).use { p ->
            p.load(f.toString(), null)
            assertEquals(PlayerStatus.READY, p.state.value.status)
            assertEquals(DecodePath.AUDIOTOOLBOX, p.decodePath)
            assertEquals(5000L, p.state.value.durationMs)
        }
    }

    /** Routing reads the codec inside the Ogg container, never the name: Vorbis bytes named `.opus` stay on AudioToolbox. */
    @Test
    fun vorbisBytesNamedOpusRouteByCodecNotName() {
        requireMacOs()
        val renamed = createTempDirectory("route").resolve("vorbis-named.opus")
        Files.copy(fx("vorbis.ogg"), renamed)
        assertEquals(DecodePath.AUDIOTOOLBOX, decodePathFor(renamed))
        openDecoder(renamed).use { d ->
            assertIs<AudioToolboxDecoder>(d)
            assertEquals(240_000L, decodedFrames(d))
        }
    }

    /** T-02-05-1: bytes AudioToolbox cannot parse raise DecodeException (an OSStatus), and the player shows DECODE_FAILED. */
    @Test
    fun nonAudioIsDecodeFailed() = runBlocking<Unit> {
        requireMacOs()
        val e = assertFailsWith<DecodeException> { AudioToolboxDecoder(fx("text.mp3")) }
        assertTrue(e.status != 0)
        assertTrue("text.mp3" !in (e.message ?: ""), "no path in the message")
        DesktopPlayer(outputFactory = ::CountingOutput).use { p ->
            p.load(fx("text.mp3").toString(), null)
            assertEquals(PlayerStatus.ERROR, p.state.value.status)
            assertEquals(PlayerError.DECODE_FAILED, p.state.value.error)
        }
    }

    /** P4-WR-02: a sound file in a data format this Mac path cannot play is not "damaged": the detail says "Can't play here". */
    @Test
    fun aValidFileInAnUnplayableFormatIsUnsupported() = runBlocking<Unit> {
        requireMacOs()
        val frames = 800
        val pcm = ByteArray(frames * 3 * 2) // silence, three channels
        val head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(3).putInt(8000).putInt(8000 * 6).putShort(6).putShort(16)
            .put("data".toByteArray()).putInt(pcm.size)
        val wav = createTempFile("three-channels", ".wav")
        Files.write(wav, head.array() + pcm)
        DesktopPlayer(outputFactory = ::CountingOutput).use { p ->
            p.load(wav.toString(), null)
            assertEquals(PlayerStatus.ERROR, p.state.value.status)
            assertEquals(PlayerError.UNSUPPORTED_FORMAT, p.state.value.error)
        }
    }

    private fun decodedFrames(d: PcmDecoder): Long {
        var n = 0L
        while (true) n += (d.read() ?: break).size / d.channels
        return n
    }
}
