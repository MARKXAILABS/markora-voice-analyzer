package com.markxailabs.markora.plaud

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlaudAuth
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import io.ktor.http.Url
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * D-02 token lifecycle on fakes (T-06, T-14, T-17): single-flight rotating refresh, persist-before-use,
 * same-token retry after a lost reply, visible auth loss, 429 keeps the grant, disconnect touches nothing
 * else, and no token, code, verifier or state ever reaches a log line or an exception string.
 */
class PlaudTokenManagerTest {
    /** Records every write into the same ordered timeline FakePlaud writes `token-issued`/`mcp-used` to. */
    private class RecordingStore(private val inner: SecretStore, private val events: MutableList<String>) : SecretStore {
        override suspend fun get(key: SecretKey): SecretRead = inner.get(key)
        override suspend fun put(key: SecretKey, value: String) {
            events += "put:$key:$value"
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
        val plaud = FakePlaud(s3Host = s3.host).also { it.auth.nowMs = clock::nowMs }
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val store = RecordingStore(InMemorySecretStore(), plaud.auth.events)
        val tokens = PlaudTokenManager(http, store, clock)
        val browser = FakeAuthBrowser { plaud.approve(it) }

        suspend fun connect() = assertEquals(PlaudConnectResult.Connected, PlaudOAuth(http, store, browser, tokens, clock).connect())

        fun calls(path: String) = net.log.filter { it.host == FakePlaud.HOST && it.path == path }

        fun refreshCalls() = calls("/token").filter { parseQueryString(it.body)["grant_type"] == "refresh_token" }

        suspend fun rawGrant(): String = assertIs<SecretRead.Present>(store.get(SecretKey.PLAUD_GRANT)).value.reveal()

        suspend fun grant(): PlaudGrant = Json.decodeFromString(PlaudGrant.serializer(), rawGrant())
    }

    private fun capturingLog(block: suspend (lines: List<String>) -> Unit) = runBlocking<Unit> {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            block(lines)
        } finally {
            AppLog.sink = saved
        }
    }

    /**
     * WINDOWS #35: the granted scope (the token reply's `scope`, not a secret) is logged at the first token use and
     * again only when it changes, so "Plaud reshaped its MCP" can be told from "this client got fewer scopes".
     */
    @Test
    fun grantedScopeLogged() = capturingLog { lines ->
        val w = World()
        w.connect()
        w.tokens.bearer()
        w.tokens.bearer()
        assertEquals(listOf("FACT PLAUD token scope: file-audio file-notes file-sources files-all"), lines.filter { "token scope" in it })
        w.plaud.auth.grantedScope = "files-all"
        w.tokens.refreshAfter401(w.grant().accessToken)
        w.tokens.bearer()
        assertEquals("FACT PLAUD token scope: files-all", lines.last { "token scope" in it })
        val grant = w.grant()
        assertTrue(lines.none { grant.accessToken in it || grant.refreshToken in it }, "a token reached the log")
    }

    @Test
    fun singleFlight() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val stale = w.grant().accessToken
        w.plaud.auth.refreshDelayMs = 300 // without the mutex the ten refreshes would overlap and revoke the grant

        val got = coroutineScope {
            List(10) { async(Dispatchers.Default) { w.tokens.refreshAfter401(stale) } }.awaitAll()
        }

        assertEquals(1, w.refreshCalls().size, "ten callers, one /token")
        assertEquals(1, got.toSet().size, "all ten get the same new token")
        assertNotEquals(stale, got.first())
        assertEquals(got.first(), w.grant().accessToken)
        assertEquals(0, w.plaud.auth.replayDetections)
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)
    }

    @Test
    fun persistBeforeUse() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val ev = w.plaud.auth.events

        // Reactive: the MCP client's single 401 retry goes through refreshAfter401 (C-06 key link).
        val at1 = w.grant().accessToken
        w.plaud.auth.expireAccess(at1)
        assertEquals("u1", PlaudMcpClient(w.http, w.tokens).account().externalUserId)
        val at2 = w.grant().accessToken
        assertNotEquals(at1, at2)
        assertEquals(1, w.refreshCalls().size)
        val issued2 = ev.indexOf("token-issued:$at2")
        val put2 = ev.indexOfFirst { it.startsWith("put:PLAUD_GRANT:") && at2 in it }
        val used2 = ev.indexOf("mcp-used:$at2")
        assertTrue(issued2 in 0 until put2 && put2 < used2, "issued → persisted → used, got $issued2/$put2/$used2")

        // Proactive: under a minute left → bearer() rotates, persisting before it returns.
        w.clock.now = w.grant().expiresAtMs - 59_000
        val marker = ev.size
        val at3 = w.tokens.bearer()
        assertNotEquals(at2, at3)
        assertEquals(2, w.refreshCalls().size)
        val put3 = ev.indexOfFirst { it.startsWith("put:PLAUD_GRANT:") && at3 in it }
        assertTrue(put3 >= marker && ev.indexOf("token-issued:$at3") < put3)
        assertTrue(ev.drop(marker).none { it.startsWith("mcp-used:") })
        assertEquals(at3, w.grant().accessToken)

        // More than a minute left → no refresh.
        w.clock.now = w.grant().expiresAtMs - 61_000
        assertEquals(at3, w.tokens.bearer())
        assertEquals(2, w.refreshCalls().size)
    }

    @Test
    fun replayGoesRed() = runBlocking<Unit> {
        // 1. Two managers on one store (each with its own mutex = the mutex bypassed): overlapping refreshes of
        //    one grant revoke the whole family. The fake CAN fail, so singleFlight's green means something.
        val w = World()
        w.connect()
        val stale = w.grant().accessToken
        val second = PlaudTokenManager(w.http, w.store, w.clock)
        w.plaud.auth.refreshDelayMs = 300
        val outcomes = coroutineScope {
            listOf(w.tokens, second).map { m -> async(Dispatchers.Default) { runCatching { m.refreshAfter401(stale) } } }.awaitAll()
        }
        assertEquals(2, w.refreshCalls().size)
        assertTrue(outcomes.all { it.exceptionOrNull() is PlaudError.NeedsReconnect }, "both lose the grant")
        assertTrue(w.plaud.auth.replayDetections >= 1)
        assertEquals(PlaudAuthState.NeedsReconnect, w.tokens.state.value)
        assertEquals(PlaudAuthState.NeedsReconnect, second.state.value)

        // 2. A superseded refresh token presented outside the reuse window is a replay: the family dies.
        val v = World()
        v.connect()
        val g1 = v.grant()
        v.tokens.refreshAfter401(g1.accessToken)
        v.clock.now += FakePlaudAuth.REUSE_WINDOW_MS + 1_000
        val replay = postToken(
            v.http,
            listOf(
                "grant_type" to "refresh_token",
                "refresh_token" to g1.refreshToken,
                "client_id" to g1.clientId,
                "resource" to PlaudConstants.RESOURCE,
            ),
        )
        assertEquals("invalid_grant", assertIs<TokenReply.Refused>(replay).error)
        assertFailsWith<PlaudError.NeedsReconnect> { v.tokens.refreshAfter401(v.grant().accessToken) }
        assertEquals(PlaudAuthState.NeedsReconnect, v.tokens.state.value)
    }

    @Test
    fun ambiguousRetrySameToken() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val g1 = w.grant()
        w.plaud.auth.dropRefreshResponses = 1 // the server rotates, the reply is lost

        val at = w.tokens.refreshAfter401(g1.accessToken)

        val sent = w.refreshCalls().map { parseQueryString(it.body)["refresh_token"] }
        assertEquals(listOf(g1.refreshToken, g1.refreshToken), sent, "the retry sends the SAME refresh token")
        assertEquals(1, w.plaud.auth.reuseAccepted)
        assertEquals(0, w.plaud.auth.replayDetections)
        val g2 = w.grant()
        assertEquals(at, g2.accessToken)
        assertNotEquals(g1.refreshToken, g2.refreshToken)
        // The chain is intact: the next rotation starts from the recovered token.
        assertNotEquals(at, w.tokens.refreshAfter401(at))
        assertEquals(0, w.plaud.auth.replayDetections)

        // Both attempts lost → Network; the stored grant is untouched and nothing claims success.
        val v = World()
        v.connect()
        val before = v.rawGrant()
        v.plaud.auth.dropRefreshResponses = 2
        assertFailsWith<PlaudError.Network> { v.tokens.refreshAfter401(v.grant().accessToken) }
        assertEquals(2, v.refreshCalls().size, "exactly one retry")
        assertEquals(before, v.rawGrant())
        assertIs<PlaudAuthState.Connected>(v.tokens.state.value)
    }

    /**
     * P3-WR-04: the caller is cancelled (the Android worker's 9 minutes) after Plaud rotated and before the reply is
     * stored. The new pair is kept, so the next refresh is not a replay that costs the user the sign-in.
     */
    @Test
    fun cancelledRefreshKeepsTheRotatedToken() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val g1 = w.grant()
        val reply = CompletableDeferred<Unit>()
        w.plaud.auth.holdRefreshReply = reply
        val worker = async(Dispatchers.Default) { w.tokens.refreshAfter401(g1.accessToken) }
        withTimeout(5_000) { while (w.plaud.auth.events.count { it.startsWith("token-issued:") } < 2) delay(5) }

        worker.cancel()
        reply.complete(Unit)
        worker.join()
        assertTrue(worker.isCancelled, "control: the caller really was cancelled")
        w.plaud.auth.holdRefreshReply = null

        assertNotEquals(g1.refreshToken, w.grant().refreshToken, "the rotated refresh token is stored")
        w.clock.now += FakePlaudAuth.REUSE_WINDOW_MS + 1_000
        w.tokens.refreshAfter401(w.grant().accessToken)
        assertEquals(0, w.plaud.auth.replayDetections)
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)
    }

    @Test
    fun invalidGrant() = capturingLog { lines ->
        val w = World()
        w.connect()
        val g = w.grant()
        w.plaud.auth.revokeAllFamilies()

        assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.refreshAfter401(g.accessToken) }
        assertEquals(PlaudAuthState.NeedsReconnect, w.tokens.state.value)
        assertTrue(lines.any { it == "plaud.auth outcome=NEEDS_RECONNECT" }, "auth loss is logged, never silent")
        assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.bearer() }
        assertFailsWith<PlaudError.NeedsReconnect> { PlaudMcpClient(w.http, w.tokens).account() }
        assertEquals(1, w.refreshCalls().size, "NeedsReconnect does not keep hammering /token")
        assertEquals(g.clientId, w.grant().clientId, "the grant stays so a reconnect reuses the client")

        // Reconnect clears it.
        w.connect()
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)
        assertEquals("u1", PlaudMcpClient(w.http, w.tokens).account().externalUserId)
        assertEquals(1, w.calls("/register").size)
    }

    /**
     * P3-WR-05: Plaud drops this install's registration. "Reconnect Plaud" must not offer the refused client id again:
     * it registers a new one and works, whether a refresh or the sign-in itself was refused.
     */
    @Test
    fun reconnectRegistersANewClientWhenPlaudDroppedTheOldOne() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val first = w.grant().clientId
        w.plaud.auth.clients.clear()
        assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.refreshAfter401(w.grant().accessToken) }
        assertEquals(PlaudAuthState.NeedsReconnect, w.tokens.state.value)


        w.connect()
        val second = w.grant().clientId
        assertNotEquals(first, second)
        assertEquals(2, w.calls("/register").size)
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)

        // Dropped between the browser and the code exchange: that sign-in fails, the next one registers again.
        val dropped = FakeAuthBrowser { url -> w.plaud.approve(url).also { w.plaud.auth.clients.clear() } }
        assertEquals(
            PlaudConnectResult.Rejected(RejectReason.EXCHANGE_REFUSED),
            PlaudOAuth(w.http, w.store, dropped, w.tokens, w.clock).connect(),
        )
        w.connect()
        assertEquals(3, w.calls("/register").size)
        assertNotEquals(second, w.grant().clientId)

        // An expired sign-in is not a refused client: the registration is kept (D-01, one client per install).
        w.plaud.auth.revokeAllFamilies()
        assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.refreshAfter401(w.grant().accessToken) }
        w.connect()
        assertEquals(3, w.calls("/register").size)
    }

    /** P3-WR-05: after a restart the refused client still reads as a lost sign-in, and Plaud is not asked with it. */
    @Test
    fun aDroppedClientStaysALostSignInAfterARestart() = runBlocking<Unit> {
        val w = World()
        w.connect()
        w.plaud.auth.clients.clear()
        assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.refreshAfter401(w.grant().accessToken) }
        val calls = w.net.log.size
        val restarted = PlaudTokenManager(w.http, w.store, w.clock)
        assertFailsWith<PlaudError.NeedsReconnect> { restarted.bearer() }
        assertEquals(PlaudAuthState.NeedsReconnect, restarted.state.value)
        assertEquals(calls, w.net.log.size)
    }

    /** P5-WR-09: a refused fresh token ends the sign-in only while it is the current one, and never costs the stored grant. */
    @Test
    fun aRefusedFreshTokenEndsOnlyItsOwnSignIn() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val old = w.tokens.bearer()
        w.connect() // the user signed in again while the call was out
        w.tokens.refusedAfterRefresh(old)
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)

        val stored = w.rawGrant()
        w.tokens.refusedAfterRefresh(w.tokens.bearer())
        assertEquals(PlaudAuthState.NeedsReconnect, w.tokens.state.value)
        assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.bearer() }
        assertEquals(stored, w.rawGrant())
        assertEquals(w.grant().accessToken, PlaudTokenManager(w.http, w.store, w.clock).bearer(), "a restart tries it once more")
    }

    @Test
    fun rateLimited() = runBlocking<Unit> {
        val w = World()
        w.connect()
        val before = w.rawGrant()
        val at = w.grant().accessToken

        w.plaud.auth.nextTokenStatus = 429
        val e = assertFailsWith<PlaudError.RateLimited> { w.tokens.refreshAfter401(at) }
        assertEquals(7_000L, e.retryAfterMs)
        assertEquals(before, w.rawGrant(), "429: nothing rotated, the stored grant stands")
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)

        w.plaud.auth.nextTokenStatus = 503
        assertFailsWith<PlaudError.Network> { w.tokens.refreshAfter401(at) }
        assertEquals(before, w.rawGrant())

        // The kept refresh token still works afterwards.
        assertNotEquals(at, w.tokens.refreshAfter401(at))
        assertEquals(0, w.plaud.auth.replayDetections)
    }

    @Test
    fun disconnect() = capturingLog { lines ->
        val w = World()
        val db = openVaultDatabase(createTempDirectory("tokens").resolve("vault.db"))
        try {
            w.plaud.recordings += FakePlaud.Rec("f1", "Fixture recording one", 1_763_990_000_000L, 5_006L)
            w.connect()
            assertEquals(SyncOutcome.OK, SyncEngine(db, PlaudMcpClient(w.http, w.tokens), w.clock).syncOnce())
            assertEquals(1, db.count("recording"))
            val g = w.grant()

            w.tokens.disconnect()

            val form = parseQueryString(w.calls("/revoke").single().body)
            assertEquals(g.refreshToken, form["token"])
            assertEquals("refresh_token", form["token_type_hint"])
            assertEquals(g.clientId, form["client_id"])
            assertTrue(lines.any { it == "plaud.auth revoke=401" }, "the refused revoke is logged by status only")
            assertEquals(SecretRead.Missing, w.store.get(SecretKey.PLAUD_GRANT))
            assertEquals(PlaudAuthState.Disconnected, w.tokens.state.value)
            assertEquals(1, db.count("recording"), "disconnect never touches a recording")
            assertFailsWith<PlaudError.NeedsReconnect> { w.tokens.bearer() }
        } finally {
            db.close()
        }
    }

    @Test
    fun noTokenInLogs() = capturingLog { lines ->
        val thrown = mutableListOf<Throwable>()
        suspend fun attempt(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: PlaudError) {
                thrown += e
            }
        }
        val w = World()
        val forged = FakeAuthBrowser { w.plaud.approve(it) + ("state" to "forged-state") }
        assertIs<PlaudConnectResult.Rejected>(PlaudOAuth(w.http, w.store, forged, w.tokens, w.clock).connect())
        w.connect()
        val mcp = PlaudMcpClient(w.http, w.tokens)
        w.plaud.auth.expireAccess(w.grant().accessToken)
        mcp.account() // 401 → refresh → retry
        w.plaud.auth.dropRefreshResponses = 1
        w.tokens.refreshAfter401(w.grant().accessToken) // lost reply → same-token retry
        w.plaud.auth.nextTokenStatus = 429
        attempt { w.tokens.refreshAfter401(w.grant().accessToken) }
        w.plaud.auth.nextTokenStatus = 503
        attempt { w.tokens.refreshAfter401(w.grant().accessToken) }
        w.plaud.auth.dropRefreshResponses = 2
        attempt { w.tokens.refreshAfter401(w.grant().accessToken) } // both lost → Network
        w.clock.now += FakePlaudAuth.REUSE_WINDOW_MS + 1_000
        attempt { w.tokens.refreshAfter401(w.grant().accessToken) } // superseded token → invalid_grant
        attempt { w.tokens.bearer() }
        attempt { mcp.account() }
        w.tokens.disconnect()

        val secrets = buildSet {
            addAll(w.plaud.auth.issued) // every access token, refresh token and code
            for (url in w.browser.opened + forged.opened) {
                val q = Url(url).parameters
                add(q["state"]!!)
                add(q["code_challenge"]!!)
            }
            for (r in w.calls("/token")) parseQueryString(r.body).let { f -> f["code_verifier"]?.let(::add); f["code"]?.let(::add) }
        }
        assertTrue(secrets.any { FakePlaudAuth.SENTINEL_AT in it } && secrets.any { FakePlaudAuth.SENTINEL_RT in it })
        assertTrue(secrets.size >= 10, "the sweep must have minted real tokens: ${secrets.size}")
        assertTrue(thrown.size >= 5 && lines.size >= 10, "the sweep must have exercised failures: ${thrown.size}/${lines.size}")
        assertTrue(thrown.any { it is PlaudError.NeedsReconnect } && thrown.any { it is PlaudError.Network })

        val surfaces = lines + thrown.map { it.stackTraceToString() } +
            listOf(w.tokens.state.value.toString(), w.store.get(SecretKey.PLAUD_GRANT).toString())
        for (s in secrets) {
            val hit = surfaces.firstOrNull { s in it }
            assertEquals(null, hit?.let { "a secret leaked into: ${it.take(40)}…" })
        }
        assertTrue(surfaces.none { FakePlaudAuth.SENTINEL_AT in it || FakePlaudAuth.SENTINEL_RT in it || "code_SENTINEL" in it })
    }

    private suspend fun VaultDatabase.count(table: String): Int =
        useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM $table") { st -> st.step(); st.getLong(0).toInt() } }
}
