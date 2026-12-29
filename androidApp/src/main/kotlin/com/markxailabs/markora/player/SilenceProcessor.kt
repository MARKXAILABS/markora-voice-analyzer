package com.markxailabs.markora.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * Skip silence on Android (D-18): [SilenceRule], the rule the Mac plays by, inside Media3's audio pipeline. Media3's
 * own processor cannot turn a pause of a second into 300 ms.
 *
 * Playback thread only, as every audio processor. Samples the rule has not decided yet wait here, under a second of them.
 */
@OptIn(UnstableApi::class) // audio processors are Media3 "unstable" API; pinned to 1.11.1.
internal class SilenceProcessor : BaseAudioProcessor() {
    /** Takes effect at the next flush, which the sink does after every toggle. */
    var enabled = false

    private var rule: SilenceRule? = null
    private var held = ShortArray(0)
    private var heldFrames = 0
    private var tailDue = false

    /** A gap the ear has not reached: [frames] left out after [at] frames of this stream were given on. */
    private class Gap(val at: Long, var frames: Long)

    private val gaps = ArrayDeque<Gap>()
    private var given = 0L

    private var skipped = 0L
    private var skippedBefore = 0L // of it, in the streams before this one
    private var measured = false
    private var lost = false

    /**
     * Frames left out of the sound that was heard up to the last [heardUntil], in all streams. It must not start again
     * with a stream: the sink tells the screen of a gap only when this rises above its highest value.
     */
    val skippedFrames get() = if (lost) 0 else skipped

    /**
     * The first [heardUs] of this stream's output were heard; returns that less what [skippedFrames] counts of the streams
     * before it, so that the two add up to the place in this one. A gap counts when it is heard and not when it is made:
     * the sink works up to 750 ms ahead of the ear, and the shown position would jump that much too early.
     */
    fun heardUntil(heardUs: Long): Long {
        if (!measured) skippedBefore = skipped
        measured = true
        lost = false
        val rate = inputAudioFormat.sampleRate
        val frames = heardUs * rate / C.MICROS_PER_SECOND
        while (gaps.isNotEmpty() && gaps.first().at <= frames) skipped += gaps.removeFirst().frames
        return heardUs - skippedBefore * C.MICROS_PER_SECOND / rate
    }

    /** Anything but 16-bit samples passes by untouched: playback goes on without skipping, it does not fail. */
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.sampleRate > 0) inputAudioFormat else AudioFormat.NOT_SET

    override fun isActive() = super.isActive() && enabled

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val frames = inputBuffer.remaining() / inputAudioFormat.bytesPerFrame
        if (frames == 0) return
        val pcm = ShortArray(frames * channels)
        inputBuffer.asShortBuffer().get(pcm)
        inputBuffer.position(inputBuffer.limit())
        val size = (heldFrames + frames) * channels
        if (held.size < size) held = held.copyOf(size)
        pcm.copyInto(held, heldFrames * channels)
        heldFrames += frames
        give(checkNotNull(rule) { "flush comes first" }.feed(pcm, frames))
    }

    /** What the end of the stream decides comes out in [getOutput]: the buffer given before may still be half unread. */
    override fun onQueueEndOfStream() {
        tailDue = heldFrames > 0
    }

    override fun getOutput(): ByteBuffer {
        if (tailDue && !hasPendingOutput()) {
            tailDue = false
            give(checkNotNull(rule).finish())
        }
        return super.getOutput()
    }

    override fun isEnded() = super.isEnded() && !tailDue

    private fun give(kept: Kept) {
        val channels = inputAudioFormat.channelCount
        val playing = kept.ranges.sumOf { if (it.play) it.until - it.from else 0 }.toInt()
        val out = if (playing > 0) replaceOutputBuffer(playing * inputAudioFormat.bytesPerFrame) else null
        var at = 0
        for (range in kept.ranges) {
            val frames = (range.until - range.from).toInt()
            if (range.play) {
                for (i in at * channels until (at + frames) * channels) out?.putShort(held[i])
                given += frames
            } else if (gaps.lastOrNull()?.at == given) {
                gaps.last().frames += frames // a long pause is dropped as it goes
            } else {
                gaps += Gap(given, frames.toLong())
            }
            at += frames
        }
        out?.flip()
        held.copyInto(held, 0, at * channels, heldFrames * channels)
        heldFrames -= at
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        rule = if (isActive) SilenceRule(inputAudioFormat.sampleRate, inputAudioFormat.channelCount) else null
        heldFrames = 0
        tailDue = false
        gaps.clear()
        given = 0
        // The sink flushes at a toggle while the old stream is still heard, and goes on with its count. If this stream was
        // never measured, the count fits neither: none until the next one is. A position too low for that moment is better
        // than one too high, because the renderer never lets the position go back.
        lost = !measured
        measured = false
    }

    override fun onReset() {
        enabled = false
        skipped = 0
        held = ShortArray(0)
        onFlush(StreamMetadata.DEFAULT)
    }
}

/**
 * What the player's sink sends its samples through: [SilenceProcessor], then Media3's own speed changer.
 *
 * The sink asks [getMediaDuration] for the audio heard so far and then [getSkippedOutputFrameCount], and adds the two up
 * to the position. It leaves the first question out while an old stream is still heard after a toggle. Read from Media3
 * 1.11.1, which this app is pinned to; the device suite `SkipSilenceTest` proves the position with the real sink.
 */
@OptIn(UnstableApi::class)
internal class SkipSilenceChain : AudioProcessorChain {
    private val silence = SilenceProcessor()
    private val sonic = SonicAudioProcessor()

    override fun getAudioProcessors(): Array<AudioProcessor> = arrayOf(silence, sonic)

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(playbackParameters.speed)
        sonic.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
        silence.enabled = skipSilenceEnabled
        return skipSilenceEnabled
    }

    override fun getMediaDuration(playoutDuration: Long): Long =
        silence.heardUntil(if (sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration)

    override fun getSkippedOutputFrameCount(): Long = silence.skippedFrames
}
