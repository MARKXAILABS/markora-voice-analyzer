package com.markxailabs.markora.plaud

import kotlinx.coroutines.flow.StateFlow

/**
 * Bearer source for the Plaud MCP audience (C-06). Production: `PlaudTokenManager` (02-03); tests:
 * `StaticPlaudAuth`. A token is only ever sent to `mcp.plaud.ai` (the HTTP factory enforces the host).
 */
interface PlaudAuth {
    suspend fun bearer(): String

    /** Called once after a 401 carrying [stale]; returns a fresh token or throws `PlaudError.NeedsReconnect`. */
    suspend fun refreshAfter401(stale: String): String

    /** Plaud answered 401 to [fresh] too, the token [refreshAfter401] had just returned: the sign-in is lost. */
    suspend fun refusedAfterRefresh(fresh: String) = Unit

    val state: StateFlow<PlaudAuthState>
}

sealed interface PlaudAuthState {
    data object Disconnected : PlaudAuthState
    data class Connected(val externalUserId: String?) : PlaudAuthState
    data object NeedsReconnect : PlaudAuthState
}
