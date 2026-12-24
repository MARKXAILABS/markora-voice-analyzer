package com.markxailabs.markora.drive

import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

/** The whole Mac Drive grant: ONE SecretStore entry `DRIVE_GRANT` (C-09, D-19). Never printed. */
@Serializable
internal data class DriveGrant(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val scope: String,
) {
    override fun toString(): String = "DriveGrant(****)"
}

/**
 * The Mac [DriveAuth] (D-18, D-19, C-14): a "Desktop app" OAuth client, the system browser and the 02-11
 * loopback listener ([AuthBrowser]), PKCE S256 and a fresh 32-byte `state` per sign-in. The pending
 * verifier/state live only in this call: the Mac process survives the browser round trip, so no pending entry
 * is stored. Every token response is scope-checked: without drive.file the state is NeedsReconnect and nothing
 * is saved. The grant is read and written under one [Mutex]: refresh is single-flight, and a refreshed grant is
 * persisted BEFORE its access token is used. `invalid_grant` → NeedsReconnect; only [disconnect] removes the
 * entry. [clientSecret] is a Desktop-app secret (not confidential per RFC 8252) baked in at build time, never
 * committed (C-14).
 */
// ponytail: one Mutex per instance and one instance per process (Mac single instance, T-14).
class LoopbackDriveAuth(
    private val browser: AuthBrowser,
    private val store: SecretStore,
    private val http: HttpClients,
    private val clientId: String,
    private val clientSecret: String,
    private val clock: Clock,
    private val random: SecureRandom = SecureRandom(),
) : DriveAuth {
    private val mutex = Mutex()
    private var grant: DriveGrant? = null
    private val _state = MutableStateFlow<DriveAuthState>(DriveAuthState.Disconnected)
    override val state: StateFlow<DriveAuthState> = _state.asStateFlow()

    override suspend fun restore() {
        try {
            mutex.withLock { load() }
        } catch (e: DriveAuthError) {
            // [state] already says why: not connected, locked or needing a reconnect.
        }
    }

    override suspend fun connect() {
        authorize(emptyList())
    }

    override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>): List<String> {
        val extra = buildList {
            add("trigger_onepick" to "true")
            if (allowMultiple) add("allow_multiple" to "true")
            if (allowFolders) add("allow_folder_selection" to "true")
            if (mimeTypes.isNotEmpty()) add("mimetypes" to mimeTypes.joinToString(","))
        }
        val params = authorize(extra)
        val ids = params["picked_file_ids"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        ids.forEach { requireDriveId(it) }
        AppLog.event("drive.auth", "pick" to "OK", "count" to ids.size)
        return ids
    }

    override suspend fun bearer(): String = mutex.withLock {
        val g = grant ?: load()
        if (_state.value == DriveAuthState.NeedsReconnect) throw DriveAuthError("needs-reconnect")
        if (g.expiresAtMs - clock.nowMs() < PROACTIVE_REFRESH_MS) refreshLocked(g) else g.accessToken
    }

    override suspend fun disconnect() = mutex.withLock {
        val g = grant ?: (store.get(SecretKey.DRIVE_GRANT) as? SecretRead.Present)?.let { decode(it.value.reveal()) }
        if (g != null) revoke(g.refreshToken)
        store.remove(SecretKey.DRIVE_GRANT)
        grant = null
        _state.value = DriveAuthState.Disconnected
        AppLog.event("drive.auth", "outcome" to "DISCONNECTED")
    }

    /** One browser round trip (sign-in or Picker); returns the validated callback parameters. */
    private suspend fun authorize(extra: List<Pair<String, String>>): Map<String, String> =
        browser.begin(null).use { session ->
            val redirect = session.redirectUri
            val verifier = PlaudOAuth.b64url(random.bytes(VERIFIER_BYTES))
            val expected = PlaudOAuth.b64url(random.bytes(STATE_BYTES))
            val params = session.open(authorizeUrl(redirect, PlaudOAuth.s256(verifier), expected, extra))
            // state first, in constant time, before `error` or `code` is read (RFC 8252).
            val got = params["state"]
            if (got == null || !MessageDigest.isEqual(got.toByteArray(), expected.toByteArray())) fail("connect", "state-mismatch")
            if (params.containsKey("error")) fail("connect", "denied")
            val code = params["code"]?.takeIf { it.isNotEmpty() } ?: fail("connect", "no-code")
            val reply = postToken(
                listOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "code_verifier" to verifier,
                    "redirect_uri" to redirect,
                    "client_id" to clientId,
                    "client_secret" to clientSecret,
                ),
            )
            val issued = when (reply) {
                is Reply.Issued -> reply
                is Reply.Refused -> fail("connect", "exchange-refused")
                is Reply.Failed -> fail("connect", "token-http-${reply.status}")
            }
            mutex.withLock {
                if (!hasDriveFile(issued.scope)) {
                    _state.value = DriveAuthState.NeedsReconnect
                    fail("connect", "scope-missing")
                }
                // A Picker round trip may omit a new refresh token; the stored one stays valid then.
                val refresh = issued.refreshToken ?: grant?.refreshToken ?: fail("connect", "missing-refresh-token")
                val next = DriveGrant(issued.accessToken, refresh, expiresAt(issued.expiresInSec), issued.scope!!)
                store.put(SecretKey.DRIVE_GRANT, PlaudOAuth.json.encodeToString(DriveGrant.serializer(), next))
                grant = next
                _state.value = DriveAuthState.Connected
            }
            AppLog.event("drive.auth", "connect" to "CONNECTED")
            params
        }

    /** Loads DRIVE_GRANT into memory and sets [state] from it. Called with the lock held. */
    private suspend fun load(): DriveGrant {
        val g = when (val r = store.get(SecretKey.DRIVE_GRANT)) {
            is SecretRead.Present -> decode(r.value.reveal())
            SecretRead.Missing -> {
                grant = null
                _state.value = DriveAuthState.Disconnected
                throw DriveAuthError("not-connected")
            }
            SecretRead.Unavailable -> {
                _state.value = DriveAuthState.Unavailable // locked keychain: never "not connected" (D-26)
                throw DriveAuthError("store-unavailable")
            }
            SecretRead.Corrupt -> null
        }
        if (g == null || !hasDriveFile(g.scope)) {
            _state.value = DriveAuthState.NeedsReconnect // a grant we cannot use is a lost grant: say so (T-17)
            AppLog.event("drive.auth", "outcome" to "NEEDS_RECONNECT")
            throw DriveAuthError("needs-reconnect")
        }
        grant = g
        if (_state.value != DriveAuthState.NeedsReconnect) _state.value = DriveAuthState.Connected
        return g
    }

    /** Called with the lock held. */
    private suspend fun refreshLocked(g: DriveGrant): String {
        val reply = postToken(
            listOf(
                "grant_type" to "refresh_token",
                "refresh_token" to g.refreshToken,
                "client_id" to clientId,
                "client_secret" to clientSecret,
            ),
        )
        when (reply) {
            is Reply.Issued -> {
                if (!hasDriveFile(reply.scope)) {
                    _state.value = DriveAuthState.NeedsReconnect // the drive.file box was unticked (D-19)
                    fail("refresh", "scope-missing")
                }
                val next = g.copy(
                    accessToken = reply.accessToken,
                    refreshToken = reply.refreshToken ?: g.refreshToken,
                    expiresAtMs = expiresAt(reply.expiresInSec),
                    scope = reply.scope!!,
                )
                store.put(SecretKey.DRIVE_GRANT, PlaudOAuth.json.encodeToString(DriveGrant.serializer(), next)) // before use
                grant = next
                _state.value = DriveAuthState.Connected
                AppLog.event("drive.auth", "refresh" to "OK")
                return next.accessToken
            }
            is Reply.Refused -> {
                if (reply.error == "invalid_grant") {
                    _state.value = DriveAuthState.NeedsReconnect // the entry stays; only disconnect removes it
                    fail("refresh", "needs-reconnect")
                }
                fail("refresh", "refused")
            }
            is Reply.Failed -> fail("refresh", "token-http-${reply.status}")
        }
    }

    private suspend fun revoke(refreshToken: String) {
        try {
            val resp = http.client(Audience.GOOGLE_AUTH).submitForm(REVOKE_URL, Parameters.build { append("token", refreshToken) })
            AppLog.event("drive.auth", "revoke" to resp.status.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.event("drive.auth", "revoke" to "FAILED", "error" to e::class.simpleName)
        }
    }

    private suspend fun postToken(form: List<Pair<String, String>>): Reply {
        val resp = try {
            http.client(Audience.GOOGLE_AUTH).submitForm(TOKEN_URL, Parameters.build { for ((k, v) in form) append(k, v) })
        } catch (e: IOException) {
            AppLog.event("drive.auth", "token" to "NETWORK", "error" to e::class.simpleName)
            throw DriveAuthError("network")
        }
        val status = resp.status.value
        val doc = try {
            PlaudOAuth.json.parseToJsonElement(resp.bodyAsText()) as? JsonObject
        } catch (e: IllegalArgumentException) {
            null // SerializationException quotes its input (the tokens): never rethrown
        }
        fun str(k: String) = (doc?.get(k) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
        AppLog.event("drive.auth", "token" to status)
        return when {
            status in 200..299 -> Reply.Issued(
                accessToken = str("access_token") ?: throw DriveAuthError("missing-access-token"),
                refreshToken = str("refresh_token"),
                expiresInSec = (doc?.get("expires_in") as? JsonPrimitive)?.longOrNull,
                scope = str("scope"),
            )
            status in 400..499 -> str("error")?.takeIf { OAUTH_ERROR.matches(it) }?.let { Reply.Refused(it) } ?: Reply.Failed(status)
            else -> Reply.Failed(status)
        }
    }

    private fun authorizeUrl(redirect: String, challenge: String, state: String, extra: List<Pair<String, String>>): String =
        URLBuilder(AUTHORIZE_URL).apply {
            parameters.append("client_id", clientId)
            parameters.append("redirect_uri", redirect)
            parameters.append("response_type", "code")
            parameters.append("scope", DRIVE_FILE_SCOPE)
            parameters.append("code_challenge", challenge)
            parameters.append("code_challenge_method", "S256")
            parameters.append("state", state)
            parameters.append("access_type", "offline")
            parameters.append("prompt", "consent")
            for ((k, v) in extra) parameters.append(k, v)
        }.buildString()

    private fun expiresAt(expiresInSec: Long?): Long = expiresInSec?.let { clock.nowMs() + it * 1000 } ?: clock.nowMs()

    private fun fail(step: String, reason: String): Nothing {
        AppLog.event("drive.auth", step to reason)
        throw DriveAuthError(reason)
    }

    /** Plain classes (no data-class toString): the tokens never print. */
    private sealed interface Reply {
        class Issued(val accessToken: String, val refreshToken: String?, val expiresInSec: Long?, val scope: String?) : Reply
        class Refused(val error: String) : Reply
        class Failed(val status: Int) : Reply
    }

    internal companion object {
        const val AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth"
        const val TOKEN_URL = "https://oauth2.googleapis.com/token"
        const val REVOKE_URL = "https://oauth2.googleapis.com/revoke"
        const val PROACTIVE_REFRESH_MS = 60_000L
        const val VERIFIER_BYTES = 48
        const val STATE_BYTES = 32
        private val OAUTH_ERROR = Regex("[a-z_]{1,40}")

        /** Space-separated granted scopes (RFC 6749 §5.1); absent counts as missing. */
        fun hasDriveFile(scope: String?): Boolean = scope?.split(' ')?.contains(DRIVE_FILE_SCOPE) == true

        fun decode(text: String): DriveGrant? = PlaudOAuth.decode(DriveGrant.serializer(), text)

        private fun SecureRandom.bytes(n: Int): ByteArray = ByteArray(n).also { nextBytes(it) }
    }
}
