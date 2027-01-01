package com.markxailabs.markora.player

import kotlinx.coroutines.flow.StateFlow

/**
 * The one playback interface over both engines (C-10, D-20..D-22, T-10). Frozen for Phase 3: members may be
 * ADDED with defaults, never changed. Mac: `DesktopPlayer` (02-05); Android: the Media3 engine (02-09).
 */
interface Player : AutoCloseable {
    val state: StateFlow<PlayerState>
    suspend fun load(path: String, durationHintMs: Long?)
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun skipBy(deltaMs: Long)

    /** One of the 0.75×–2× range (D-22); anything outside throws IllegalArgumentException. */
    fun setSpeed(speed: Float)

    /** Shortens long pauses while playing, by [SilenceRule] (D-18). Off at first; like the speed it outlives a [load]. */
    fun setSkipSilence(on: Boolean) {}
}

data class PlayerState(
    val status: PlayerStatus,
    val positionMs: Long,
    val durationMs: Long?,
    val speed: Float,
    val error: PlayerError?,
)

enum class PlayerStatus { IDLE, LOADING, READY, PLAYING, PAUSED, ENDED, ERROR }

enum class PlayerError { UNSUPPORTED_FORMAT, FILE_MISSING, DECODE_FAILED, OUTPUT_UNAVAILABLE }

val SPEED_PRESETS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

const val SKIP_MS: Long = 15_000
