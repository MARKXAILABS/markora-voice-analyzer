package com.markxailabs.markora.plaud

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * The whole Plaud grant: ONE SecretStore entry `PLAUD_GRANT` (C-06, D-02). Never printed: [toString] is
 * masked, and the JSON only ever goes to [SecretStore.put].
 */
@Serializable
data class PlaudGrant(
    val clientId: String,
    val redirectUri: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val scope: String? = null,
    val externalUserId: String? = null,
) {
    override fun toString(): String = "PlaudGrant(****)"
}

/** One in-flight sign-in, saved as `OAUTH_PENDING_PLAUD` before the browser opens; consumed once (C-06). */
@Serializable
data class PendingAuth(
    val state: String,
    val verifier: String,
    val clientId: String,
    val redirectUri: String,
    val createdAtMs: Long,
) {
    override fun toString(): String = "PendingAuth(****)"
}

sealed interface PlaudConnectResult {
    data object Connected : PlaudConnectResult
    data class Rejected(val reason: RejectReason) : PlaudConnectResult
}

/** Why a callback never became a grant. A name only: never the `error` value, code or state. */
enum class RejectReason { UNSOLICITED, STATE_MISMATCH, EXPIRED, AUTH_DENIED, NO_CODE, EXCHANGE_REFUSED }

/**
 * Plaud sign-in (D-01, C-06): one public DCR client per install, PKCE S256, a 32-byte `state`, and a
 * pending entry that survives Android killing the process while the browser is in front (02-12 calls
 * [handleCallback] directly from the callback activity). Transport and server failures throw [PlaudError];
 * a callback that must not become a grant returns [PlaudConnectResult.Rejected] without a `/token` call.
 */
class PlaudOAuth(
    private val http: HttpClients,
    private val store: SecretStore,
    private val browser: AuthBrowser,
    private val tokens: PlaudTokenManager,
    private val clock: Clock,
    private val random: SecureRandom = SecureRandom(),
) {
    suspend fun connect(): PlaudConnectResult {
        val previous = storedGrant()
        return browser.begin(previous?.redirectUri).use { session ->
            val redirect = session.redirectUri
            // A client is bound to its exact redirect: a busy Mac port means a fresh registration (D-01). So does a client
            // Plaud has refused, which the token manager stores as "" (P3-WR-05).
            val clientId = previous?.takeIf { it.redirectUri == redirect }?.clientId?.ifEmpty { null } ?: register(redirect)
            val verifier = b64url(random.bytes(VERIFIER_BYTES))
            val state = b64url(random.bytes(STATE_BYTES))
            store.put(
                SecretKey.OAUTH_PENDING_PLAUD,
                json.encodeToString(PendingAuth.serializer(), PendingAuth(state, verifier, clientId, redirect, clock.nowMs())),
            )
            handleCallback(session.open(authorizeUrl(clientId, redirect, s256(verifier), state)))
        }
    }

    /**
     * Validates one callback (WR-07, RFC 8252): the pending entry is removed first (single use, every
     * outcome); `state` is compared in constant time BEFORE `error` or `code` is read; a pending entry
     * older than `PENDING_TTL_MS` is refused. Only then is the code exchanged.
     */
    suspend fun handleCallback(params: Map<String, String>): PlaudConnectResult {
        val read = store.get(SecretKey.OAUTH_PENDING_PLAUD)
        if (read is SecretRead.Unavailable) throw PlaudError.Network()
        val pending = (read as? SecretRead.Present)?.let { decode(PendingAuth.serializer(), it.value.reveal()) }
        if (read !is SecretRead.Missing) store.remove(SecretKey.OAUTH_PENDING_PLAUD)
        if (pending == null) return reject(RejectReason.UNSOLICITED)
        val got = params["state"]
        if (got == null || !MessageDigest.isEqual(got.toByteArray(), pending.state.toByteArray())) {
            return reject(RejectReason.STATE_MISMATCH)
        }
        if (clock.nowMs() - pending.createdAtMs > PlaudConstants.PENDING_TTL_MS) return reject(RejectReason.EXPIRED)
        if (params.containsKey("error")) return reject(RejectReason.AUTH_DENIED)
        val code = params["code"]?.takeIf { it.isNotEmpty() } ?: return reject(RejectReason.NO_CODE)
        val reply = try {
            postToken(
                http,
                listOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to pending.redirectUri,
                    "client_id" to pending.clientId,
                    "code_verifier" to pending.verifier,
                    "resource" to PlaudConstants.RESOURCE,
                ),
            )
        } catch (e: IOException) {
            // No retry: an authorization code is single use.
            AppLog.event("plaud.auth", "connect" to "NETWORK", "error" to e::class.simpleName)
            throw PlaudError.Network()
        }
        val issued = when (reply) {
            is TokenReply.Issued -> reply
            is TokenReply.Refused -> {
                if (reply.error == "invalid_client") tokens.clientRefused(pending.clientId)
                return reject(RejectReason.EXCHANGE_REFUSED)
            }
            is TokenReply.RateLimited -> throw PlaudError.RateLimited(reply.retryAfterMs)
            is TokenReply.Failed -> throw reply.toError("token")
        }
        val refresh = issued.refreshToken ?: throw PlaudError.ApiChanged("missing:refresh_token")
        tokens.install(
            PlaudGrant(
                clientId = pending.clientId,
                redirectUri = pending.redirectUri,
                accessToken = issued.accessToken,
                refreshToken = refresh,
                expiresAtMs = expiresAt(clock, issued.expiresInSec),
                scope = issued.scope,
            ),
        )
        AppLog.event("plaud.auth", "connect" to "CONNECTED")
        return PlaudConnectResult.Connected
    }

    private fun reject(reason: RejectReason): PlaudConnectResult {
        AppLog.event("plaud.auth", "connect" to reason.name)
        return PlaudConnectResult.Rejected(reason)
    }

    private suspend fun storedGrant(): PlaudGrant? =
        (store.get(SecretKey.PLAUD_GRANT) as? SecretRead.Present)?.let { decode(PlaudGrant.serializer(), it.value.reveal()) }

    /** RFC 7591 registration of a public client (C-06 body). */
    private suspend fun register(redirect: String): String {
        val body = buildJsonObject {
            put("client_name", AppConfig.APP_NAME)
            putJsonArray("redirect_uris") { add(redirect) }
            put("token_endpoint_auth_method", "none")
            putJsonArray("grant_types") {
                add("authorization_code")
                add("refresh_token")
            }
            putJsonArray("response_types") { add("code") }
        }.toString()
        val (status, text, retryAfter) = try {
            val resp = http.client(Audience.PLAUD_AUTH).post(PlaudConstants.BASE + PlaudConstants.PATH_REGISTER) {
                setBody(TextContent(body, ContentType.Application.Json))
            }
            Triple(resp.status.value, resp.bodyAsText(), resp.headers[HttpHeaders.RetryAfter])
        } catch (e: IOException) {
            AppLog.event("plaud.auth", "register" to "NETWORK", "error" to e::class.simpleName)
            throw PlaudError.Network()
        }
        AppLog.event("plaud.auth", "register" to status)
        when {
            status == 429 -> throw PlaudError.RateLimited(retryAfterMs(retryAfter))
            status !in 200..299 -> throw TokenReply.Failed(status).toError("register")
        }
        val doc = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null // SerializationException quotes its input: never rethrown with it
        }
        return (doc?.get("client_id") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
            ?: throw PlaudError.ApiChanged("missing:client_id")
    }

    private fun authorizeUrl(clientId: String, redirect: String, challenge: String, state: String): String =
        URLBuilder(PlaudConstants.BASE + PlaudConstants.PATH_AUTHORIZE).apply {
            parameters.append("response_type", "code")
            parameters.append("client_id", clientId)
            parameters.append("redirect_uri", redirect)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
            parameters.append("state", state)
            parameters.append("scope", PlaudConstants.SCOPES)
            parameters.append("resource", PlaudConstants.RESOURCE)
        }.buildString()

    internal companion object {
        /** 48 bytes → a 64-char base64url verifier (RFC 7636 allows 43–128). */
        const val VERIFIER_BYTES = 48
        const val STATE_BYTES = 32

        val json = Json { ignoreUnknownKeys = true }

        /** RFC 7636 S256: base64url(SHA-256(ASCII(verifier))), no padding. */
        fun s256(verifier: String): String =
            b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

        fun b64url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private fun SecureRandom.bytes(n: Int): ByteArray = ByteArray(n).also { nextBytes(it) }

        /** Null for an entry that does not parse; the exception (which quotes its input) is dropped. */
        fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, text: String): T? = try {
            json.decodeFromString(serializer, text)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
