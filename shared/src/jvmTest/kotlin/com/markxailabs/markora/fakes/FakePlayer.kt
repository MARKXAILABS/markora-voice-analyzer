package com.markxailabs.markora.fakes

import com.markxailabs.markora.player.Player
import com.markxailabs.markora.player.PlayerState
import com.markxailabs.markora.player.PlayerStatus
import kotlinx.coroutines.flow.MutableStateFlow

/** C-15 test double: records every call in order and lets the test drive [state] directly. */
class FakePlayer(initial: PlayerState = PlayerState(PlayerStatus.IDLE, 0, null, 1.0f, null)) : Player {
    override val state = MutableStateFlow(initial)

    /** Written by the screen's thread and by the app's scope (`LibraryController.goTo`), read by the test's thread meanwhile. */
    val calls = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** Every loaded path, in order (02-08: the shell must hand the hash-named vault file over). */
    val loads = java.util.concurrent.CopyOnWriteArrayList<String>()

    override suspend fun load(path: String, durationHintMs: Long?) {
        loads += path
        calls += "load($durationHintMs)"
    }
    override fun play() { calls += "play" }
    override fun pause() { calls += "pause" }
    override fun seekTo(ms: Long) { calls += "seekTo($ms)" }
    override fun skipBy(deltaMs: Long) { calls += "skipBy($deltaMs)" }
    override fun setSpeed(speed: Float) { calls += "setSpeed($speed)" }
    override fun setSkipSilence(on: Boolean) { calls += "setSkipSilence($on)" }
    override fun close() { calls += "close" }
}
