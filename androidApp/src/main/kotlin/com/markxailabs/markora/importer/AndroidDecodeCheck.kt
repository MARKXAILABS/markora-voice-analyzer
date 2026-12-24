package com.markxailabs.markora.importer

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.inspector.MediaExtractorCompat
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.player.PART
import com.markxailabs.markora.player.decodableFile
import com.markxailabs.markora.player.playerExtractors
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HEAD_US = 2_000_000L // decode the first 2 s
private const val TAIL_US = 1_000_000L // and the last second
private const val DEQUEUE_US = 10_000L
private const val WINDOW_DEADLINE_NS = 10_000_000_000L // a codec that stops answering is a failure, not a hang

/**
 * The Android test-decode (C-11, D-16, T-09, T-02-09-1): headless MediaExtractor + MediaCodec, no player.
 * Selects the first `audio/` track, decodes its first 2 s and, after a seek, its last second. Any exception while
 * decoding, or a window with no decoded output, is [DecodeCheckResult.Unplayable]; the codec and extractor are always released.
 * When the platform extractor names the track `audio/unknown` (ALAC-in-MP4 on the Fold, 02-12), the same decode
 * runs again over ExoPlayer's own extractors ([playerExtractors]), the reader playback uses; that second reader
 * still has to produce decoded audio, so it is never a pass. Logs the ext, route and outcome only, never the path.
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
            is DecodeCheckResult.NoDecoder -> "NO_DECODER"
        }
        AppLog.event("decodecheck", "ext" to ext, "route" to lastRoute, "outcome" to outcome)
        result
    }

    /** Decodes what the player would read: a grouped Ogg file's Opus stream ([decodableFile], 02-12), else [path]. */
    private fun decode(path: String): DecodeCheckResult {
        val copy = File(System.getProperty("java.io.tmpdir"), "decodecheck-${UUID.randomUUID()}.ogg")
        return withDecodable(File(path), copy) { file ->
            lastMime = null
            lastRoute = "platform"
            decodeWith(PlatformSamples(), file.path)?.let { return@withDecodable it }
            lastRoute = "media3"
            decodeWith(Media3Samples(), file.path) ?: DecodeCheckResult.Unplayable("unsupported codec")
        }
    }

    /** Null only when [extractor] could not name the audio codec (`audio/unknown`): the caller may try another reader. */
    private fun decodeWith(extractor: Samples, path: String): DecodeCheckResult? {
        lastMime = null
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return DecodeCheckResult.Unplayable("no audio track")
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            lastMime = mime
            if (mime == UNKNOWN_MIME) return null
            if (!hasDecoder(mime)) return DecodeCheckResult.NoDecoder(mime) // optional codec (ALAC) absent here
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
                extractor.seekToPreviousSync(durationUs - TAIL_US)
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
    private fun decodeWindow(extractor: Samples, codec: MediaCodec, untilUs: Long): Int {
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

/**
 * [read] on what the player would read for [file] ([decodableFile]); the temp copy, whole or cut short, is gone
 * afterwards. A copy that fails (a full phone) throws its IOException, which the importer reports as "Not enough
 * storage": the file itself may be fine, and the user must not be told it is damaged (P1-WR-09).
 */
internal fun withDecodable(file: File, copy: File, read: (File) -> DecodeCheckResult): DecodeCheckResult {
    try {
        val target = try {
            decodableFile(file, copy)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            return DecodeCheckResult.Unplayable("unreadable")
        }
        return read(target)
    } finally {
        for (temp in listOf(copy, File(copy.path + PART))) temp.delete() // no-delete-allow: decodecheck-temp-delete
    }
}

private const val UNKNOWN_MIME = "audio/unknown"

/** Whether this device offers apps any decoder for [mime]: the list ExoPlayer and createDecoderByType choose from. */
private fun hasDecoder(mime: String): Boolean = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    .any { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, ignoreCase = true) } }

/** The extractor calls the check makes, served by either reader; both are released by [release]. */
private interface Samples {
    fun setDataSource(path: String)
    val trackCount: Int
    fun getTrackFormat(index: Int): MediaFormat
    fun selectTrack(index: Int)
    fun readSampleData(buffer: ByteBuffer, offset: Int): Int
    val sampleTime: Long
    fun advance(): Boolean
    fun seekToPreviousSync(timeUs: Long)
    fun release()
}

private class PlatformSamples : Samples {
    private val e = MediaExtractor()
    override fun setDataSource(path: String) = e.setDataSource(path)
    override val trackCount get() = e.trackCount
    override fun getTrackFormat(index: Int): MediaFormat = e.getTrackFormat(index)
    override fun selectTrack(index: Int) = e.selectTrack(index)
    override fun readSampleData(buffer: ByteBuffer, offset: Int) = e.readSampleData(buffer, offset)
    override val sampleTime get() = e.sampleTime
    override fun advance() = e.advance()
    override fun seekToPreviousSync(timeUs: Long) = e.seekTo(timeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    override fun release() = e.release()
}

/** ExoPlayer's extractors over a plain file: the same container reading the player does (MediaExtractor-shaped API). */
@OptIn(UnstableApi::class) // MediaExtractorCompat is Media3 "unstable" API; pinned to 1.11.1.
private class Media3Samples : Samples {
    private val e = MediaExtractorCompat(playerExtractors(), FileDataSource.Factory())
    override fun setDataSource(path: String) = e.setDataSource(Uri.fromFile(File(path)), 0L)
    override val trackCount get() = e.trackCount
    override fun getTrackFormat(index: Int): MediaFormat = e.getTrackFormat(index)
    override fun selectTrack(index: Int) = e.selectTrack(index)
    override fun readSampleData(buffer: ByteBuffer, offset: Int) = e.readSampleData(buffer, offset)
    override val sampleTime get() = e.sampleTime
    override fun advance() = e.advance()
    override fun seekToPreviousSync(timeUs: Long) = e.seekTo(timeUs, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
    override fun release() = e.release()
}
