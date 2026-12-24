package com.markxailabs.markora.drive

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeDrive
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.privacy.SENTINEL_AT
import com.markxailabs.markora.privacy.SENTINEL_RT
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import io.ktor.http.Url
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The Mac Drive sign-in on FakeDrive (D-18, D-19, C-14, T-02-15-1/3/4): PKCE + state, drive.file re-checked on
 * every token reply, single-flight refresh, visible auth loss, Picker parameters and ids, revoke on disconnect,
 * and no token ever reaching a log line or an exception string.
 */
class LoopbackDriveAuthTest {
    private class RecordingStore(private val inner: SecretStore, private val events: MutableList<String>) : SecretStore {
        var onPut: (SecretKey) -> Unit = {}
        override suspend fun get(key: SecretKey): SecretRead = inner.get(key)
        override suspend fun put(key: SecretKey, value: String) {
            onPut(key)
            events += "put:$key"
            inner.put(key, value)
        }
        override suspend fun remove(key: SecretKey) {
            events += "remove:$key"
            inner.remove(key)
        }
    }

    private class World {
        val clock = TestClock()
        val s3 = FakeS3()
        val drive = FakeDrive()
        val net = FakeNet(FakePlaud(s3Host = s3.host), s3, drive)
        val http = HttpClients(net.engine)
        val store = RecordingStore(InMemorySecretStore(), drive.events)
        var tamper: (Map<String, String>) -> Map<String, String> = { it }
        val browser = FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { tamper(drive.approve(it)) }
        val auth = LoopbackDriveAuth(browser, store, http, drive.clientId, drive.clientSecret, clock)

        fun tokenCalls(grant: String) =
            net.log.filter { it.host == FakeDrive.AUTH_HOST && it.path == "/token" && parseQueryString(it.body)["grant_type"] == grant }

        suspend fun rawGrant(): SecretRead = store.get(SecretKey.DRIVE_GRANT)
    }

    @Test
    fun connectPkce() = runBlocking<Unit> {
        val w = World()
        var stateAtPut: DriveAuthState? = null
        w.store.onPut = { if (it == SecretKey.DRIVE_GRANT) stateAtPut = w.auth.state.value }
        w.auth.connect()

        val url = Url(w.browser.opened.single())
        assertEquals("accounts.google.com", url.host)
        assertEquals("https", url.protocol.name)
        val p = url.parameters
        assertEquals(DRIVE_FILE_SCOPE, p["scope"])
        assertEquals("S256", p["code_challenge_method"])
        assertEquals("offline", p["access_type"])
        assertEquals("consent", p["prompt"])
        assertEquals("code", p["response_type"])
        assertEquals(w.drive.clientId, p["client_id"])
        assertEquals(w.browser.redirect, p["redirect_uri"])
        val state = p["state"]!!
        assertTrue(state.length >= 43, "state is 32 random bytes")

        val form = parseQueryString(w.tokenCalls("authorization_code").single().body)
        assertEquals(p["code_challenge"], PlaudOAuth.s256(form["code_verifier"]!!))
        assertEquals(w.drive.clientSecret, form["client_secret"])
        assertEquals(w.browser.redirect, form["redirect_uri"])

        assertEquals(DriveAuthState.Disconnected, stateAtPut, "DRIVE_GRANT saved before the state turns Connected")
        assertEquals(DriveAuthState.Connected, w.auth.state.value)
        assertIs<SecretRead.Present>(w.rawGrant())

        w.auth.connect()
        assertNotEquals(state, Url(w.browser.opened.last()).parameters["state"], "a fresh state per sign-in")
        assertEquals(2, w.browser.closed, "every loopback session is closed")
    }

    @Test
    fun wrongStateRejected() = runBlocking<Unit> {
        val w = World()
        w.tamper = { it + ("state" to "forged") }
        val e = assertFailsWith<DriveAuthError> { w.auth.connect() }
        assertEquals("state-mismatch", e.reason)
        assertTrue(w.tokenCalls("authorization_code").isEmpty(), "no code exchange on a forged callback")
        assertEquals(SecretRead.Missing, w.rawGrant())
        assertEquals(DriveAuthState.Disconnected, w.auth.state.value)
    }

    @Test
    fun scopeMissing() = runBlocking<Unit> {
        val w = World()
        w.drive.grantedScope = "openid email"
        val e = assertFailsWith<DriveAuthError> { w.auth.connect() }
        assertEquals("scope-missing", e.reason)
        assertEquals(DriveAuthState.NeedsReconnect, w.auth.state.value)
        assertEquals(SecretRead.Missing, w.rawGrant(), "nothing saved without drive.file")

        // The same re-check on a refresh: the user unticked the box after connecting (D-19).
        val v = World()
        v.auth.connect()
        v.drive.grantedScope = "openid"
        v.clock.now += 3_600_000
        assertFailsWith<DriveAuthError> { v.auth.bearer() }
        assertEquals(DriveAuthState.NeedsReconnect, v.auth.state.value)
    }

    @Test
    fun refreshSingleFlight() = runBlocking<Unit> {
        val w = World()
        w.auth.connect()
        w.clock.now += 3_600_000 - 30_000 // under a minute left
        w.drive.tokenDelayMs = 100
        val tokens = List(2) { async(Dispatchers.Default) { w.auth.bearer() } }.awaitAll()
        assertEquals(1, w.tokenCalls("refresh_token").size, "two concurrent bearer() calls → one refresh")
        assertEquals(tokens[0], tokens[1])
        val saved = LoopbackDriveAuth.decode(assertIs<SecretRead.Present>(w.rawGrant()).value.reveal())!!
        assertEquals(tokens[0], saved.accessToken, "the refreshed token was persisted before use")
        assertEquals(DriveAuthState.Connected, w.auth.state.value)
    }

    @Test
    fun invalidGrant() = runBlocking<Unit> {
        val w = World()
        w.auth.connect()
        val before = assertIs<SecretRead.Present>(w.rawGrant()).value.reveal()
        w.clock.now += 3_600_000
        w.drive.refreshError = "invalid_grant"
        assertFailsWith<DriveAuthError> { w.auth.bearer() }
        assertEquals(DriveAuthState.NeedsReconnect, w.auth.state.value)
        assertEquals(before, assertIs<SecretRead.Present>(w.rawGrant()).value.reveal(), "the entry is left as is")
        assertFailsWith<DriveAuthError> { w.auth.bearer() }
        assertEquals(1, w.tokenCalls("refresh_token").size, "NeedsReconnect does not keep hammering /token")
    }

    @Test
    fun pickParams() = runBlocking<Unit> {
        val w = World()
        w.drive.pickedIds = listOf("a", "b")
        val ids = w.auth.pick(allowMultiple = true, allowFolders = true, mimeTypes = listOf("audio/mpeg", "audio/ogg"))
        assertEquals(listOf("a", "b"), ids)
        val p = Url(w.browser.opened.single()).parameters
        assertEquals("true", p["trigger_onepick"])
        assertEquals("true", p["allow_multiple"])
        assertEquals("true", p["allow_folder_selection"])
        assertEquals("audio/mpeg,audio/ogg", p["mimetypes"])
        assertEquals(DRIVE_FILE_SCOPE, p["scope"])
        assertEquals("consent", p["prompt"])
        assertEquals(DriveAuthState.Connected, w.auth.state.value, "the Picker round trip also yields the grant")

        val single = w.auth.pick(allowMultiple = false, allowFolders = false, mimeTypes = emptyList())
        assertEquals(listOf("a", "b"), single)
        val q = Url(w.browser.opened.last()).parameters
        assertEquals(null, q["allow_multiple"])
        assertEquals(null, q["allow_folder_selection"])
        assertEquals(null, q["mimetypes"])

        w.drive.pickedIds = listOf("ok", "bad/../id")
        assertFailsWith<IllegalArgumentException> { w.auth.pick(true, false, emptyList()) }
    }

    @Test
    fun disconnectRevokes() = runBlocking<Unit> {
        val w = World()
        w.auth.connect()
        val refresh = LoopbackDriveAuth.decode(assertIs<SecretRead.Present>(w.rawGrant()).value.reveal())!!.refreshToken
        w.auth.disconnect()
        val revoke = w.net.log.single { it.path == "/revoke" }
        assertEquals("POST", revoke.method)
        assertEquals(FakeDrive.AUTH_HOST, revoke.host)
        assertEquals(refresh, parseQueryString(revoke.body)["token"])
        assertTrue(w.drive.events.indexOf("revoke") < w.drive.events.indexOf("remove:DRIVE_GRANT"), "revoke, then remove")
        assertEquals(SecretRead.Missing, w.rawGrant())
        assertEquals(DriveAuthState.Disconnected, w.auth.state.value)
    }

    @Test
    fun restoreReadsGrant() = runBlocking<Unit> {
        val w = World()
        w.auth.connect()
        val again = LoopbackDriveAuth(w.browser, w.store, w.http, w.drive.clientId, w.drive.clientSecret, w.clock)
        assertEquals(DriveAuthState.Disconnected, again.state.value)
        again.restore()
        assertEquals(DriveAuthState.Connected, again.state.value)

        val locked = object : SecretStore by InMemorySecretStore() {
            override suspend fun get(key: SecretKey): SecretRead = SecretRead.Unavailable
        }
        val l = LoopbackDriveAuth(w.browser, locked, w.http, w.drive.clientId, w.drive.clientSecret, w.clock)
        l.restore()
        assertEquals(DriveAuthState.Unavailable, l.state.value, "a locked keychain never reads as not connected")
        assertTrue(w.net.log.none { it.path == "/token" && parseQueryString(it.body)["grant_type"] == "refresh_token" }, "restore is offline")
    }

    /** P3-WR-17: a restore cancelled while it waits for the Keychain stays cancelled; its caller must not carry on. */
    @Test
    fun cancelledRestoreStaysCancelled() = runBlocking<Unit> {
        val w = World()
        val reading = CompletableDeferred<Unit>()
        val slow = object : SecretStore by InMemorySecretStore() {
            override suspend fun get(key: SecretKey): SecretRead {
                reading.complete(Unit)
                awaitCancellation()
            }
        }
        val auth = LoopbackDriveAuth(w.browser, slow, w.http, w.drive.clientId, w.drive.clientSecret, w.clock)
        var carriedOn = false
        val job = launch {
            auth.restore()
            carriedOn = true
        }
        reading.await()
        job.cancelAndJoin()
        assertFalse(carriedOn)
    }

    @Test
    fun noTokenInLogs() = runBlocking<Unit> {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        val errors = mutableListOf<String>()
        try {
            val w = World()
            w.drive.issueAccess = { "$SENTINEL_AT$it" }
            w.drive.issueRefresh = { "$SENTINEL_RT$it" }
            w.drive.pickedIds = listOf("f1")
            w.auth.connect()
            w.auth.pick(true, true, listOf("audio/mpeg"))
            w.clock.now += 3_600_000
            w.auth.bearer()
            w.tamper = { it + ("state" to "forged") }
            runCatching { w.auth.connect() }.exceptionOrNull()?.let { errors += it.toString() }
            w.tamper = { it }
            w.clock.now += 3_600_000
            w.drive.refreshError = "invalid_grant"
            runCatching { w.auth.bearer() }.exceptionOrNull()?.let { errors += it.toString() }
            errors += w.auth.state.value.toString()
            errors += LoopbackDriveAuth.decode(assertIs<SecretRead.Present>(w.rawGrant()).value.reveal()).toString()
            w.auth.disconnect()
            val codes = w.browser.callbacks.mapNotNull { it["code"] } + w.browser.callbacks.mapNotNull { it["state"] }
            val all = lines + errors
            assertTrue(lines.isNotEmpty())
            for (s in listOf(SENTINEL_AT, SENTINEL_RT, w.drive.clientSecret) + codes) {
                assertTrue(all.none { it.contains(s) }, "a token, code, state or client secret reached a log or exception")
            }
        } finally {
            AppLog.sink = saved
        }
    }
}
