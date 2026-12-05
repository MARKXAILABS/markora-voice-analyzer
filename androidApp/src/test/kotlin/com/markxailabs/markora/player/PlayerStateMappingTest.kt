package com.markxailabs.markora.player

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player.STATE_BUFFERING
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Player.STATE_READY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The pure state/error mapping and clamps behind AndroidPlayer (02-09). Plain JVM: no Android classes load. */
class PlayerStateMappingTest {

    @Test
    fun playbackStatesMapToSharedStatuses() {
        assertEquals(PlayerStatus.LOADING to null, mapExoState(STATE_BUFFERING, false, null))
        assertEquals(PlayerStatus.PLAYING to null, mapExoState(STATE_READY, true, null))
        assertEquals(PlayerStatus.PAUSED to null, mapExoState(STATE_READY, false, null))
        assertEquals(PlayerStatus.ENDED to null, mapExoState(STATE_ENDED, false, null))
        assertEquals(PlayerStatus.ENDED to null, mapExoState(STATE_ENDED, true, null))
        assertEquals(PlayerStatus.IDLE to null, mapExoState(STATE_IDLE, false, null))
    }

    @Test
    fun unsupportedContainerAndCodecAreUnsupportedFormat() {
        for (code in listOf(
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        )) {
            assertEquals("code $code", PlayerStatus.ERROR to PlayerError.UNSUPPORTED_FORMAT, mapExoState(STATE_IDLE, false, code))
        }
    }

    @Test
    fun fileNotFoundIsFileMissing() {
        assertEquals(
            PlayerStatus.ERROR to PlayerError.FILE_MISSING,
            mapExoState(STATE_IDLE, false, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND),
        )
    }

    @Test
    fun audioTrackFailuresAreOutputUnavailableAndTheRestDecodeFailed() {
        for (code in listOf(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)) {
            assertEquals(PlayerStatus.ERROR to PlayerError.OUTPUT_UNAVAILABLE, mapExoState(STATE_IDLE, false, code))
        }
        for (code in listOf(
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_UNSPECIFIED,
        )) {
            assertEquals("code $code", PlayerStatus.ERROR to PlayerError.DECODE_FAILED, mapExoState(STATE_IDLE, false, code))
        }
    }

    @Test
    fun anErrorWinsOverAnyPlaybackState() {
        val code = PlaybackException.ERROR_CODE_DECODING_FAILED
        assertEquals(PlayerStatus.ERROR to PlayerError.DECODE_FAILED, mapExoState(STATE_READY, true, code))
    }

    @Test
    fun speedOutsideTheRangeThrowsAndPresetsPass() {
        for (bad in listOf(2.5f, 0.5f, 0f, -1f, Float.NaN)) {
            assertThrows("speed $bad", IllegalArgumentException::class.java) { clampSpeed(bad) }
        }
        for (s in SPEED_PRESETS) assertEquals(s, clampSpeed(s))
    }

    @Test
    fun skipStaysInsideTheRecording() {
        assertEquals(0L, clampSkip(5_000, -SKIP_MS, 60_000))
        assertEquals(60_000L, clampSkip(50_000, SKIP_MS, 60_000))
        assertEquals(35_000L, clampSkip(20_000, SKIP_MS, 60_000))
        assertEquals(5_000L, clampSkip(20_000, -SKIP_MS, 60_000))
        assertEquals(0L, clampSkip(0, -SKIP_MS, 60_000))
        assertEquals(70_000L, clampSkip(55_000, SKIP_MS, null)) // duration unknown: only the lower bound applies
        assertEquals(0L, clampSkip(3_000, -SKIP_MS, null))
    }
}
