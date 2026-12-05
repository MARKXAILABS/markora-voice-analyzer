package com.markxailabs.markora.plaud

import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * The production [PlaudAuth] (C-06, D-02): the grant lives in ONE SecretStore entry, mirrored in memory.
 * Every read and write of the grant happens under one [Mutex] (one manager per process, T-14).
 */
class PlaudTokenManager(
    private val http: HttpClients,
    private val store: SecretStore,
    private val clock: Clock,
) : PlaudAuth {
    private val mutex = Mutex()
    private var grant: PlaudGrant? = null
    private val _state = MutableStateFlow<PlaudAuthState>(PlaudAuthState.Disconnected)
    override val state: StateFlow<PlaudAuthState> = _state.asStateFlow()

    override suspend fun bearer(): String = mutex.withLock {
        if (_state.value == PlaudAuthState.NeedsReconnect) throw PlaudError.NeedsReconnect()
        (grant ?: read()).accessToken
    }

    // ponytail: first pass (02-03 Task 1); the single-flight rotating refresh lands in Task 3.
    override suspend fun refreshAfter401(stale: String): String = throw PlaudError.NeedsReconnect()

    /** Stores a freshly issued grant (PlaudOAuth): persisted BEFORE anything can use it. */
    internal suspend fun install(next: PlaudGrant) = mutex.withLock {
        store.put(SecretKey.PLAUD_GRANT, PlaudOAuth.json.encodeToString(PlaudGrant.serializer(), next))
        grant = next
        _state.value = PlaudAuthState.Connected(next.externalUserId)
    }

    /** Loads PLAUD_GRANT into memory. Missing → Disconnected; Unavailable (locked) → Network, state kept. */
    private suspend fun read(): PlaudGrant {
        val g = when (val r = store.get(SecretKey.PLAUD_GRANT)) {
            is SecretRead.Present -> PlaudOAuth.decode(PlaudGrant.serializer(), r.value.reveal())
            SecretRead.Missing -> {
                grant = null
                _state.value = PlaudAuthState.Disconnected
                throw PlaudError.NeedsReconnect()
            }
            SecretRead.Unavailable -> throw PlaudError.Network()
            SecretRead.Corrupt -> null
        }
        if (g == null) {
            _state.value = PlaudAuthState.NeedsReconnect // a grant we cannot read is a lost grant: say so (T-17)
            throw PlaudError.NeedsReconnect()
        }
        grant = g
        if (_state.value !is PlaudAuthState.Connected) _state.value = PlaudAuthState.Connected(g.externalUserId)
        return g
    }
}

/** One `/token` reply, classified. Plain classes (no data-class toString): the tokens never print. */
internal sealed interface TokenReply {
    class Issued(val accessToken: String, val refreshToken: String?, val expiresInSec: Long?, val scope: String?) : TokenReply

    /** A 4xx with an RFC 6749 error code (a fixed vocabulary word, checked against [OAUTH_ERROR]). */
    class Refused(val error: String) : TokenReply
    class RateLimited(val retryAfterMs: Long?) : TokenReply
    class Failed(val status: Int) : TokenReply {
        fun toError(what: String): PlaudError =
            if (status >= 500) PlaudError.Network() else PlaudError.ApiChanged("$what-http-$status")
    }
}

private val OAUTH_ERROR = Regex("[a-z_]{1,40}")

/** POSTs one form to `/token` on the PLAUD_AUTH audience. Throws IOException when no status arrived. */
internal suspend fun postToken(http: HttpClients, form: List<Pair<String, String>>): TokenReply {
    val resp = http.client(Audience.PLAUD_AUTH).submitForm(
        PlaudConstants.BASE + PlaudConstants.PATH_TOKEN,
        Parameters.build { for ((k, v) in form) append(k, v) },
    )
    val status = resp.status.value
    if (status == 429) return TokenReply.RateLimited(retryAfterMs(resp.headers[HttpHeaders.RetryAfter]))
    val doc = try {
        PlaudOAuth.json.parseToJsonElement(resp.bodyAsText()) as? JsonObject
    } catch (e: IllegalArgumentException) {
        null // SerializationException quotes its input (the tokens): never rethrown
    }
    fun str(k: String) = (doc?.get(k) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    if (status in 200..299) {
        return TokenReply.Issued(
            accessToken = str("access_token") ?: throw PlaudError.ApiChanged("missing:access_token"),
            refreshToken = str("refresh_token"),
            expiresInSec = (doc?.get("expires_in") as? JsonPrimitive)?.longOrNull,
            scope = str("scope"),
        )
    }
    if (status in 400..499) str("error")?.takeIf { OAUTH_ERROR.matches(it) }?.let { return TokenReply.Refused(it) }
    return TokenReply.Failed(status)
}

internal fun retryAfterMs(header: String?): Long? = header?.trim()?.toLongOrNull()?.times(1000)

/** No `expires_in` → no proactive refresh; the MCP client's 401 retry refreshes instead. */
internal fun expiresAt(clock: Clock, expiresInSec: Long?): Long =
    expiresInSec?.let { clock.nowMs() + it * 1000 } ?: Long.MAX_VALUE
