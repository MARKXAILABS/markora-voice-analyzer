package com.markxailabs.markora.player

/** Source frames [from] until [until] (exclusive), counted from the first frame fed: to [play] or to drop. */
data class FrameRange(val from: Long, val until: Long, val play: Boolean)

/** What a [SilenceRule] has decided: [ranges] in order, each starting where the one before it ended. */
class Kept(val ranges: List<FrameRange>)

/**
 * Skip silence (D-18, #c-11-player), the one rule for both hosts: a pause of [MIN_SILENCE_MS] or more is shortened to
 * [KEEP_MS]; a shorter one is untouched. A frame is quiet when no channel is further from zero than [LEVEL].
 *
 * What stays of a pause is its first 150 ms and its last 150 ms, not one piece: the word before it may fade out
 * below the level and the word after it may start below it, and neither is cut at its edge.
 *
 * For playback only: stored audio is never changed, and audio sent to a provider never passes through here (D-09).
 *
 * The caller holds the samples. After any [feed] fewer than [MIN_SILENCE_MS] of frames are undecided, whatever the
 * audio: the first 150 ms of a pause play at once, and a long pause is dropped as it goes.
 */
class SilenceRule(sampleRate: Int, private val channels: Int) {
    private val minPause = sampleRate.toLong() * MIN_SILENCE_MS / 1000
    private val head = sampleRate.toLong() * KEEP_MS / 1000 / 2
    private val tail = sampleRate.toLong() * KEEP_MS / 1000 - head
    private var fed = 0L
    private var decided = 0L
    private var quiet = 0L // length of the pause that reaches up to the frame fed last

    init {
        require(sampleRate > 0 && channels > 0) { "sampleRate and channels must be positive" }
    }

    /** Takes the first [frames] frames of interleaved 16-bit [pcm]. */
    fun feed(pcm: ShortArray, frames: Int): Kept {
        require(frames >= 0 && frames <= pcm.size / channels) { "more frames than samples" }
        val out = ArrayList<FrameRange>()
        for (f in 0 until frames) {
            if (isQuiet(pcm, f * channels)) {
                quiet++
            } else {
                dropPause(out)
                quiet = 0
            }
            fed++
        }
        dropPause(out)
        if (quiet < minPause) decide(out, fed - (quiet - head).coerceAtLeast(0), play = true)
        return Kept(out)
    }

    /** The end of the audio ends the pause before it: decides every frame still held. */
    fun finish(): Kept {
        val out = ArrayList<FrameRange>()
        decide(out, fed, play = true)
        return Kept(out)
    }

    /** Drops the middle of the pause that ends at [fed], as far as it is known, once it is long enough. */
    private fun dropPause(out: MutableList<FrameRange>) {
        if (quiet < minPause) return
        decide(out, fed - quiet + head, play = true)
        decide(out, fed - tail, play = false)
    }

    private fun decide(out: MutableList<FrameRange>, until: Long, play: Boolean) {
        if (until <= decided) return
        out += FrameRange(decided, until, play)
        decided = until
    }

    private fun isQuiet(pcm: ShortArray, at: Int): Boolean {
        for (c in at until at + channels) if (pcm[c].toInt() !in -LEVEL..LEVEL) return false
        return true
    }

    companion object {
        const val MIN_SILENCE_MS = 1_000
        const val KEEP_MS = 300
        const val LEVEL = 512
    }
}
