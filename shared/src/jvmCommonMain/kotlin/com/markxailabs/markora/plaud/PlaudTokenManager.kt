package com.markxailabs.markora.plaud

import com.markxailabs.markora.core.AppLog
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException

/**
 * The production [PlaudAuth] (C-06, D-02, T-06, T-14, T-17): the grant lives in ONE SecretStore entry,
 * mirrored in memory. Every read and write of the grant happens under one [Mutex], so a refresh is
 * single-flight: a waiter re-reads the grant after the lock and uses a token another caller already
 * rotated instead of presenting a spent refresh token (which Plaud treats as a replay and revokes the
 * whole grant). A rotated grant is persisted BEFORE its access token is returned. Auth loss is never
 * silent: `invalid_grant`, or a 401 to a token just issued, moves [state] to NeedsReconnect.
 */
// ponytail: one Mutex per manager and one manager per process (T-14: Android single process, Mac single instance).
class PlaudTokenManager(
    private val http: HttpClients,
    private val store: SecretStore,
    private val clock: Clock,
) : PlaudAuth {
    private val mutex = Mutex()
    private var grant: PlaudGrant? = null
    private var loggedScope: String? = null
    private val _state = MutableStateFlow<PlaudAuthState>(PlaudAuthState.Disconnected)
    override val state: StateFlow<PlaudAuthState> = _state.asStateFlow()

    /** The current access token; refreshed first when it has under a minute left. */
    override suspend fun bearer(): String = mutex.withLock {
        val g = usable(grant ?: read())
        logScope(g)
        if (g.expiresAtMs - clock.nowMs() < PROACTIVE_REFRESH_MS) refreshLocked(g) else g.accessToken
    }

    /**
     * WINDOWS #35: the GRANTED scope (the token reply's `scope`; not a secret), sorted, at first use and on change,
     * so a reshaped Plaud MCP can be told from a client granted fewer scopes. Words outside the scope charset drop.
     */
    private fun logScope(g: PlaudGrant) {
        val scope = g.scope?.split(' ')?.filter { SCOPE_WORD.matches(it) }?.sorted()?.joinToString(" ") ?: "not returned"
        if (scope != loggedScope) AppLog.fact("PLAUD token scope", scope)
        loggedScope = scope
    }

    /** After a 401 carrying [stale]: one refresh, unless another caller already rotated past [stale]. */
    override suspend fun refreshAfter401(stale: String): String = mutex.withLock {
        val g = usable(read()) // re-read under the lock (check-after-acquire)
        if (g.accessToken != stale) g.accessToken else refreshLocked(g)
    }

    /**
     * `/token` still renews the grant but Plaud's API takes none of its tokens, so every sync would fail with nothing on
     * screen (T-17). The stored grant is kept, so a restart tries it once more. A sign-in finished meanwhile stands.
     */
    override suspend fun refusedAfterRefresh(fresh: String) = mutex.withLock {
        if (grant?.accessToken != fresh) return@withLock
        _state.value = PlaudAuthState.NeedsReconnect
        AppLog.event("plaud.auth", "outcome" to "NEEDS_RECONNECT")
    }

    /**
     * Best-effort `/revoke` (a public client may be refused, Q-1: status logged, failure swallowed), then
     * the grant is removed and [state] is Disconnected. Recordings, the DB and the vault are never touched.
     */
    suspend fun disconnect() = mutex.withLock {
        val g = grant ?: (store.get(SecretKey.PLAUD_GRANT) as? SecretRead.Present)
            ?.let { PlaudOAuth.decode(PlaudGrant.serializer(), it.value.reveal()) }
        if (g != null) revoke(g)
        store.remove(SecretKey.PLAUD_GRANT)
        grant = null
        _state.value = PlaudAuthState.Disconnected
        AppLog.event("plaud.auth", "outcome" to "DISCONNECTED")
    }

    /** Stores a freshly issued grant (PlaudOAuth): persisted BEFORE anything can use it. */
    internal suspend fun install(next: PlaudGrant) = mutex.withLock {
        store.put(SecretKey.PLAUD_GRANT, PlaudOAuth.json.encodeToString(PlaudGrant.serializer(), next))
        grant = next
        _state.value = PlaudAuthState.Connected(next.externalUserId)
    }

    /**
     * Plaud refused [clientId] itself (`invalid_client`), so no token of its grant can be refreshed again. The grant is
     * kept with no client id: [PlaudOAuth.connect] then registers a new client, and a restart reads a lost sign-in.
     */
    internal suspend fun clientRefused(clientId: String) = mutex.withLock {
        val g = grant ?: (store.get(SecretKey.PLAUD_GRANT) as? SecretRead.Present)
            ?.let { PlaudOAuth.decode(PlaudGrant.serializer(), it.value.reveal()) }
        if (g?.clientId == clientId) dropClient(g)
    }

    /** Called with the lock held. */
    private suspend fun dropClient(g: PlaudGrant) {
        val next = g.copy(clientId = "")
        try {
            store.put(SecretKey.PLAUD_GRANT, PlaudOAuth.json.encodeToString(PlaudGrant.serializer(), next))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // a locked store: the next refusal tries again
            AppLog.event("plaud.auth", "client" to "KEPT", "error" to e::class.simpleName)
        }
        grant = next
        _state.value = PlaudAuthState.NeedsReconnect
    }

    private fun usable(g: PlaudGrant): PlaudGrant {
        if (_state.value == PlaudAuthState.NeedsReconnect) throw PlaudError.NeedsReconnect()
        return g
    }

    /**
     * Called with the lock held. Plaud spends the old refresh token when it answers, so once the request is out the
     * new pair must reach the store even when the caller is cancelled (the Android worker's 9 minutes, Quit): the
     * HTTP client's timeouts bound the wait.
     */
    private suspend fun refreshLocked(g: PlaudGrant): String = withContext(NonCancellable) { rotate(g) }

    private suspend fun rotate(g: PlaudGrant): String {
        val form = listOf(
            "grant_type" to "refresh_token",
            "refresh_token" to g.refreshToken,
            "client_id" to g.clientId,
            "resource" to PlaudConstants.RESOURCE,
        )
        val reply = try {
            postToken(http, form)
        } catch (e: IOException) {
            // No status: the server may have rotated and the reply was lost. The old refresh token is the only
            // credential held, and Plaud's reuse window returns the same new pair for it: retry ONCE with it.
            AppLog.event("plaud.auth", "refresh" to "RETRY_SAME_TOKEN", "error" to e::class.simpleName)
            try {
                postToken(http, form)
            } catch (e2: IOException) {
                AppLog.event("plaud.auth", "refresh" to "NETWORK", "error" to e2::class.simpleName)
                throw PlaudError.Network()
            }
        }
        when (reply) {
            is TokenReply.Issued -> {
                val next = g.copy(
                    accessToken = reply.accessToken,
                    refreshToken = reply.refreshToken ?: g.refreshToken,
                    expiresAtMs = expiresAt(clock, reply.expiresInSec),
                    scope = reply.scope ?: g.scope,
                )
                // Persist BEFORE use (D-02). If this throws, nothing uses the new token and the next refresh
                // presents the old one: inside the reuse window that recovers, outside it is invalid_grant →
                // NeedsReconnect. Either way the loss is visible, never silent (T-17).
                store.put(SecretKey.PLAUD_GRANT, PlaudOAuth.json.encodeToString(PlaudGrant.serializer(), next))
                grant = next
                _state.value = PlaudAuthState.Connected(next.externalUserId)
                AppLog.event("plaud.auth", "refresh" to "ROTATED")
                return next.accessToken
            }
            is TokenReply.Refused -> {
                if (reply.error == "invalid_grant" || reply.error == "invalid_client") {
                    if (reply.error == "invalid_client") dropClient(g)
                    _state.value = PlaudAuthState.NeedsReconnect
                    AppLog.event("plaud.auth", "outcome" to "NEEDS_RECONNECT")
                    throw PlaudError.NeedsReconnect()
                }
                AppLog.event("plaud.auth", "refresh" to "REFUSED")
                throw PlaudError.ApiChanged("token-refused")
            }
            is TokenReply.RateLimited -> {
                AppLog.event("plaud.auth", "refresh" to "RATE_LIMITED")
                throw PlaudError.RateLimited(reply.retryAfterMs) // nothing rotated: the stored grant stands
            }
            is TokenReply.Failed -> {
                AppLog.event("plaud.auth", "refresh" to "HTTP", "status" to reply.status)
                throw reply.toError("token")
            }
        }
    }

    private suspend fun revoke(g: PlaudGrant) {
        try {
            val resp = http.client(Audience.PLAUD_AUTH).submitForm(
                PlaudConstants.BASE + PlaudConstants.PATH_REVOKE,
                Parameters.build {
                    append("token", g.refreshToken)
                    append("token_type_hint", "refresh_token")
                    append("client_id", g.clientId)
                },
            )
            AppLog.event("plaud.auth", "revoke" to resp.status.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.event("plaud.auth", "revoke" to "FAILED", "error" to e::class.simpleName)
        }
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
        if (g == null || g.clientId.isEmpty()) {
            // A grant we cannot read, or whose client Plaud refused, is a lost grant: say so (T-17).
            _state.value = PlaudAuthState.NeedsReconnect
            AppLog.event("plaud.auth", "outcome" to "NEEDS_RECONNECT")
            throw PlaudError.NeedsReconnect()
        }
        grant = g
        if (_state.value == PlaudAuthState.Disconnected) _state.value = PlaudAuthState.Connected(g.externalUserId)
        return g
    }

    private companion object {
        const val PROACTIVE_REFRESH_MS = 60_000L
        val SCOPE_WORD = Regex("[A-Za-z0-9:_./-]{1,64}")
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
