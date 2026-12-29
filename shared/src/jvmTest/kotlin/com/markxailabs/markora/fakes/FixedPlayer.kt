package com.markxailabs.markora.fakes

import com.markxailabs.markora.player.PlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A player that stands still in [state], for a detail or a bar that is only looked at. */
fun fixed(state: PlayerState): StateFlow<PlayerState> = MutableStateFlow(state)
