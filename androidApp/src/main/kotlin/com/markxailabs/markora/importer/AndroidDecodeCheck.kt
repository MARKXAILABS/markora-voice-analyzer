package com.markxailabs.markora.importer

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.markxailabs.markora.core.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HEAD_US = 2_000_000L // decode the first 2 s
private const val TAIL_US = 1_000_000L // and the last second
private const val DEQUEUE_US = 10_000L
private const val WINDOW_DEADLINE_NS = 10_000_000_000L // a codec that stops answering is a failure, not a hang

/**
 * The Android test-decode (C-11, D-16, T-09, T-02-09-1): headless MediaExtractor + MediaCodec, no ExoPlayer.
 * Selects the first `audio/` track, decodes its first 2 s and, after a seek, its last second. Any exception or
 * a window with no decoded output is [DecodeCheckResult.Unplayable]; the codec and extractor are always released.
 * Logs the ext and the outcome only, never the path.
 */
class AndroidDecodeCheck : AudioDecodeCheck {
    /**
     * The track MIME the last check decoded ("audio/opus" vs "audio/vorbis" inside Ogg), null when none was
     * selected. Read by the device suite to prove codec routing, as `DesktopPlayer.decodePath` is on the Mac.
     */
    @Volatile
    var lastMime: String? = null
        private set

    /** Which reader the last check ended on: "platform" (MediaExtractor) or "media3" (ExoPlayer's extractors). */
    @Volatile
    var lastRoute: String? = null
        private set

    override suspend fun check(path: String, ext: String): DecodeCheckResult = withContext(Dispatchers.IO) {
        val result = decode(path)
        val outcome = when (result) {
            is DecodeCheckResult.Playable -> "PLAYABLE"
            is DecodeCheckResult.Unplayable -> result.reason.uppercase().replace(' ', '_')
        }
        AppLog.event("decodecheck", "ext" to ext, "outcome" to outcome)
        result
    }

    private fun decode(path: String): DecodeCheckResult {
        lastMime = null
        lastRoute = "platform"
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return DecodeCheckResult.Unplayable("no audio track")
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            lastMime = mime
            extractor.selectTrack(track)
            val decoder = try {
                MediaCodec.createDecoderByType(mime).also { codec = it }.apply {
                    configure(format, null, null, 0)
                    start()
                }
            } catch (e: Exception) {
                return DecodeCheckResult.Unplayable("unsupported codec")
            }
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else -1L
            if (decodeWindow(extractor, decoder, HEAD_US) == 0) return DecodeCheckResult.Unplayable("decode failed")
            if (durationUs > TAIL_US) {
                decoder.flush()
                extractor.seekTo(durationUs - TAIL_US, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                if (decodeWindow(extractor, decoder, Long.MAX_VALUE) == 0) return DecodeCheckResult.Unplayable("decode failed")
            }
            return DecodeCheckResult.Playable(if (durationUs > 0) durationUs / 1000 else null)
        } catch (e: Exception) { // IOException from a container it cannot open, IllegalStateException/CodecException
            return DecodeCheckResult.Unplayable("decode failed")
        } finally {
            codec?.let { runCatching { it.stop() }; it.release() }
            extractor.release()
        }
    }

    /**
     * Feeds samples up to [untilUs] (then end-of-stream) and drains the output; returns how many output buffers
     * carried decoded audio.
     */
    private fun decodeWindow(extractor: MediaExtractor, codec: MediaCodec, untilUs: Long): Int {
        val info = MediaCodec.BufferInfo()
        val deadline = System.nanoTime() + WINDOW_DEADLINE_NS
        var inputDone = false
        var outputs = 0
        while (System.nanoTime() < deadline) {
            if (!inputDone) {
                val i = codec.dequeueInputBuffer(DEQUEUE_US)
                if (i >= 0) {
                    val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0 || extractor.sampleTime > untilUs) {
                        codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, DEQUEUE_US)
            if (o >= 0) {
                if (info.size > 0) outputs++
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return outputs
            }
        }
        return outputs
    }
}
