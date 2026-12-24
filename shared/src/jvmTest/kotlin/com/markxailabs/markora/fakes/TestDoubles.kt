package com.markxailabs.markora.fakes

import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.plaud.PlaudAuth
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

/** A fixed bearer (C-15); 02-03's PlaudTokenManager is the production PlaudAuth. */
class StaticPlaudAuth(private val token: String, externalUserId: String? = "u1") : PlaudAuth {
    override suspend fun bearer(): String = token
    override suspend fun refreshAfter401(stale: String): String = token
    override val state: StateFlow<PlaudAuthState> = MutableStateFlow(PlaudAuthState.Connected(externalUserId))
}

class InMemorySecretStore : SecretStore {
    private val map = ConcurrentHashMap<SecretKey, String>()
    override suspend fun get(key: SecretKey): SecretRead = map[key]?.let { SecretRead.Present(Secret(it)) } ?: SecretRead.Missing
    override suspend fun put(key: SecretKey, value: String) {
        map[key] = value
    }
    override suspend fun remove(key: SecretKey) {
        map.remove(key)
    }
}

class TestClock(@Volatile var now: Long = 1_764_000_000_000L) : Clock {
    override fun nowMs(): Long = now
}
