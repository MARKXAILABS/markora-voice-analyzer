package com.markxailabs.markora.auth

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakePlaudAuth
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConnectResult
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.plaud.PlaudError
import com.markxailabs.markora.plaud.PlaudGrant
import com.markxailabs.markora.plaud.PlaudMcpClient
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.plaud.PlaudTokenManager
import com.markxailabs.markora.plaud.RejectReason
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import io.ktor.http.Url
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** D-01 / C-06 sign-in on fakes: DCR, PKCE S256, pending state, code exchange, first MCP call. */
class OAuthPkceFlowTest {
    private class World {
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(s3Host = s3.host).also { it.auth.nowMs = clock::nowMs }
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val store = InMemorySecretStore()
        val tokens = PlaudTokenManager(http, store, clock)

        fun oauth(browser: AuthBrowser) = PlaudOAuth(http, store, browser, tokens, clock)

        fun calls(path: String) = net.log.filter { it.host == FakePlaud.HOST && it.path == path }

        suspend fun grant(): PlaudGrant {
            val r = assertIs<SecretRead.Present>(store.get(SecretKey.PLAUD_GRANT))
            return Json.decodeFromString(PlaudGrant.serializer(), r.value.reveal())
        }
    }

    @Test
    fun connectHappyPath() = runBlocking {
        val w = World()
        val browser = FakeAuthBrowser { w.plaud.approve(it) }

        assertEquals(PlaudConnectResult.Connected, w.oauth(browser).connect())

        // One DCR: public client, APP_NAME, exactly the session redirect (C-06 body).
        val reg = Json.parseToJsonElement(w.calls("/register").single().body).jsonObject
        assertEquals("none", reg["token_endpoint_auth_method"]!!.jsonPrimitive.content)
        assertEquals(AppConfig.APP_NAME, reg["client_name"]!!.jsonPrimitive.content)
        assertEquals(listOf(PlaudConstants.ANDROID_REDIRECT), reg["redirect_uris"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("authorization_code", "refresh_token"), reg["grant_types"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("code"), reg["response_types"]!!.jsonArray.map { it.jsonPrimitive.content })
        val clientId = w.plaud.auth.clients.keys.single()

        // Authorize URL: S256 challenge, 32-byte state, scope + resource (RFC 8707).
        val q = Url(browser.opened.single()).parameters
        assertEquals("code", q["response_type"])
        assertEquals(clientId, q["client_id"])
        assertEquals(PlaudConstants.ANDROID_REDIRECT, q["redirect_uri"])
        assertEquals("S256", q["code_challenge_method"])
        assertEquals(PlaudConstants.SCOPES, q["scope"])
        assertEquals(PlaudConstants.RESOURCE, q["resource"])
        assertEquals(32, Base64.getUrlDecoder().decode(q["state"]!!).size)

        // One code exchange carrying the verifier that hashes to the challenge.
        val form = parseQueryString(w.calls("/token").single().body)
        assertEquals("authorization_code", form["grant_type"])
        assertEquals(browser.callbacks.single()["code"], form["code"])
        assertEquals(PlaudConstants.ANDROID_REDIRECT, form["redirect_uri"])
        assertEquals(clientId, form["client_id"])
        assertEquals(PlaudConstants.RESOURCE, form["resource"])
        val verifier = form["code_verifier"]!!
        assertEquals(64, verifier.length)
        assertEquals(q["code_challenge"], FakePlaudAuth.s256(verifier))

        // ONE stored grant; the pending entry is gone; the manager is Connected.
        val g = w.grant()
        assertEquals(clientId, g.clientId)
        assertEquals(PlaudConstants.ANDROID_REDIRECT, g.redirectUri)
        assertTrue(g.accessToken in w.plaud.auth.issued && g.refreshToken in w.plaud.auth.issued)
        assertEquals(w.clock.now + 3_600_000L, g.expiresAtMs)
        assertEquals(SecretRead.Missing, w.store.get(SecretKey.OAUTH_PENDING_PLAUD))
        assertIs<PlaudAuthState.Connected>(w.tokens.state.value)
        assertEquals(listOf<String?>(null), browser.preferred.toList())
        assertEquals(1, browser.closed)
        assertEquals("PlaudGrant(****)", g.toString())
    }

    @Test
    fun pkceVector() {
        // RFC 7636 Appendix B.
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk" // pragma: allowlist secret
        val challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM" // pragma: allowlist secret
        assertEquals(challenge, PlaudOAuth.s256(verifier))
        assertEquals(challenge, FakePlaudAuth.s256(verifier)) // the fake checks with the same function
    }

    @Test
    fun endToEnd() = runBlocking {
        val w = World()
        val mcp = PlaudMcpClient(w.http, w.tokens)
        assertFailsWith<PlaudError.NeedsReconnect> { mcp.account() } // no grant yet: no bearer
        assertEquals(0, w.calls("/mcp").size)

        assertEquals(PlaudConnectResult.Connected, w.oauth(FakeAuthBrowser { w.plaud.approve(it) }).connect())
        assertEquals("u1", mcp.account().externalUserId)

        val issued = w.grant().accessToken
        val bearers = w.calls("/mcp").map { it.headers["Authorization"]?.single() }
        assertTrue(bearers.isNotEmpty())
        assertEquals(List(bearers.size) { "Bearer $issued" }, bearers)
    }

    // ---- Task 2: callback hardening (WR-07, RFC 8252). Every rejection: zero /token, pending consumed. ----

    private suspend fun World.assertRejected(expected: RejectReason, result: PlaudConnectResult) {
        assertEquals(PlaudConnectResult.Rejected(expected), result)
        assertEquals(0, calls("/token").size, "a rejected callback must never reach /token")
        assertEquals(SecretRead.Missing, store.get(SecretKey.OAUTH_PENDING_PLAUD), "pending is single use")
        assertEquals(SecretRead.Missing, store.get(SecretKey.PLAUD_GRANT))
    }

    private fun sentState(browser: FakeAuthBrowser) = Url(browser.opened.last()).parameters["state"]!!

    @Test
    fun wrongState() = runBlocking {
        val w = World()
        val browser = FakeAuthBrowser { w.plaud.approve(it) + ("state" to "forged-state") }
        w.assertRejected(RejectReason.STATE_MISMATCH, w.oauth(browser).connect())
        // The genuine state cannot be replayed afterwards: the pending entry died with the forged callback.
        val genuine = mapOf("code" to browser.callbacks.single()["code"]!!, "state" to sentState(browser))
        w.assertRejected(RejectReason.UNSOLICITED, w.oauth(browser).handleCallback(genuine))
    }

    @Test
    fun unsolicitedCallback() = runBlocking {
        val w = World()
        val oauth = w.oauth(FakeAuthBrowser { error("no browser in this test") })
        w.assertRejected(RejectReason.UNSOLICITED, oauth.handleCallback(mapOf("code" to "code_x", "state" to "s")))
        w.assertRejected(RejectReason.UNSOLICITED, oauth.handleCallback(emptyMap()))
    }

    @Test
    fun expiredPending() = runBlocking {
        val w = World()
        val late = FakeAuthBrowser { url ->
            w.clock.now += PlaudConstants.PENDING_TTL_MS + 1 // 600_001 ms in the browser
            w.plaud.approve(url)
        }
        w.assertRejected(RejectReason.EXPIRED, w.oauth(late).connect())

        // Boundary: exactly 10 minutes is still accepted.
        val onTime = FakeAuthBrowser { url ->
            w.clock.now += PlaudConstants.PENDING_TTL_MS
            w.plaud.approve(url)
        }
        assertEquals(PlaudConnectResult.Connected, w.oauth(onTime).connect())
    }

    @Test
    fun pendingSingleUse() = runBlocking {
        val w = World()
        val browser = FakeAuthBrowser { w.plaud.approve(it) }
        val oauth = w.oauth(browser)
        assertEquals(PlaudConnectResult.Connected, oauth.connect())
        assertEquals(1, w.calls("/token").size)
        val grantBefore = w.grant().accessToken

        assertEquals(PlaudConnectResult.Rejected(RejectReason.UNSOLICITED), oauth.handleCallback(browser.callbacks.single()))
        assertEquals(1, w.calls("/token").size, "a replayed callback must not reach /token")
        assertEquals(grantBefore, w.grant().accessToken)
    }

    @Test
    fun errorBeforeStateIgnored() = runBlocking {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val w = World()
            val forged = FakeAuthBrowser { mapOf("error" to "access_denied", "state" to "forged-state") }
            w.assertRejected(RejectReason.STATE_MISMATCH, w.oauth(forged).connect())

            // Only after the state matches is `error` read; and only then is a missing code noticed.
            val denied = FakeAuthBrowser { url -> mapOf("error" to "access_denied", "state" to Url(url).parameters["state"]!!) }
            w.assertRejected(RejectReason.AUTH_DENIED, w.oauth(denied).connect())
            val noCode = FakeAuthBrowser { url -> mapOf("state" to Url(url).parameters["state"]!!) }
            w.assertRejected(RejectReason.NO_CODE, w.oauth(noCode).connect())

            assertTrue(lines.any { "connect=STATE_MISMATCH" in it } && lines.any { "connect=AUTH_DENIED" in it })
            assertTrue(lines.none { "access_denied" in it }, "the provider's error value is never logged")
        } finally {
            AppLog.sink = saved
        }
    }

    @Test
    fun busyLoopbackPortRegistersFreshClient() = runBlocking {
        val w = World()
        val portA = "http://127.0.0.1:50101/callback"
        val portB = "http://127.0.0.1:50102/callback"
        val browser = FakeAuthBrowser(redirect = portA) { w.plaud.approve(it) }
        val oauth = w.oauth(browser)

        assertEquals(PlaudConnectResult.Connected, oauth.connect())
        val first = w.grant()
        assertEquals(portA, first.redirectUri)
        assertEquals(1, w.calls("/register").size)

        // Reconnect on the same port: the stored client is reused, no new registration.
        assertEquals(PlaudConnectResult.Connected, oauth.connect())
        assertEquals(1, w.calls("/register").size)
        assertEquals(first.clientId, w.grant().clientId)

        // The registered port is busy: the session offers another redirect → exactly one fresh DCR.
        browser.redirect = portB
        assertEquals(PlaudConnectResult.Connected, oauth.connect())
        val reg = w.calls("/register")
        assertEquals(2, reg.size)
        assertEquals(listOf(portB), Json.parseToJsonElement(reg.last().body).jsonObject["redirect_uris"]!!.jsonArray.map { it.jsonPrimitive.content })
        val second = w.grant()
        assertTrue(second.clientId != first.clientId)
        assertEquals(portB, second.redirectUri)
        assertEquals(listOf(null, portA, portA), browser.preferred.toList())
        assertEquals(3, browser.closed)
    }
}
