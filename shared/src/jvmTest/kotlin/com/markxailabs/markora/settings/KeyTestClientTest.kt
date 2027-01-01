package com.markxailabs.markora.settings

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.fakes.LocalDeepgram
import com.markxailabs.markora.fakes.LocalDeepgram.Reply
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.net.HttpGuardViolation
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.ui.settings.KeyStatusKind
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * D-27 / T-18 / D-28: a key test is exactly one free metadata GET (method, host and path pinned, no query,
 * no body), classified by status alone; a body that echoes the key never reaches the result or a log line.
 */
class KeyTestClientTest {
    private data class Seen(val method: String, val host: String, val path: String, val query: String, val body: String, val headers: Map<String, List<String>>)

    private val seen = CopyOnWriteArrayList<Seen>()
    private val logged = CopyOnWriteArrayList<String>()
    private val savedSink = AppLog.sink
    private val key = Secret(SENTINEL_KEY)

    @BeforeTest fun captureLogs() { AppLog.sink = { logged += it } }

    @AfterTest fun restoreLogs() { AppLog.sink = savedSink }

    private fun client(status: HttpStatusCode, body: String = "{}") = KeyTestClient(HttpClients(MockEngine { req ->
        seen += Seen(
            req.method.value, req.url.host, req.url.encodedPath, req.url.encodedQuery,
            req.body.toByteArray().decodeToString(), req.headers.entries().associate { (k, v) -> k to v },
        )
        respond(body, status)
    }))

    private fun throwing(e: Exception) = KeyTestClient(HttpClients(MockEngine { throw e }))

    private fun test(c: KeyTestClient, p: Provider) = runBlocking { c.test(p, key) }

    @Test
    fun pinnedDeepgram() {
        assertEquals(KeyTestResult.WORKS, test(client(HttpStatusCode.OK), Provider.DEEPGRAM))
        val r = seen.single()
        assertEquals("GET", r.method)
        assertEquals("api.deepgram.com", r.host)
        assertEquals("/v1/projects", r.path)
        assertEquals("", r.query)
        assertEquals("", r.body)
        assertEquals(listOf("Token $SENTINEL_KEY"), r.headers["Authorization"])
        assertEquals(null, r.headers["x-api-key"])
    }

    @Test
    fun pinnedAnthropic() {
        assertEquals(KeyTestResult.WORKS, test(client(HttpStatusCode.OK), Provider.ANTHROPIC))
        val r = seen.single()
        assertEquals("GET", r.method)
        assertEquals("api.anthropic.com", r.host)
        assertEquals("/v1/models", r.path)
        assertEquals("", r.query)
        assertEquals("", r.body)
        assertEquals(listOf(SENTINEL_KEY), r.headers["x-api-key"])
        assertEquals(listOf("2023-06-01"), r.headers["anthropic-version"])
        assertEquals(null, r.headers["Authorization"])
    }

    @Test
    fun deepgram403Limited() {
        assertEquals(KeyTestResult.LIMITED, test(client(HttpStatusCode.Forbidden), Provider.DEEPGRAM))
    }

    @Test
    fun anthropic403Rejected() {
        assertEquals(KeyTestResult.REJECTED, test(client(HttpStatusCode.Forbidden), Provider.ANTHROPIC))
    }

    @Test
    fun statusClassification() {
        for (p in Provider.entries) {
            assertEquals(KeyTestResult.REJECTED, test(client(HttpStatusCode.Unauthorized), p), "$p 401")
            assertEquals(KeyTestResult.REJECTED, test(client(HttpStatusCode.NotFound), p), "$p 404")
            // WINDOWS #4 (02-08): 429 and 5xx are told apart for the Settings line; the status word stays "Can't reach".
            assertEquals(KeyTestResult.RATE_LIMITED, test(client(HttpStatusCode.TooManyRequests), p), "$p 429")
            assertEquals(KeyTestResult.PROVIDER_ERROR, test(client(HttpStatusCode.InternalServerError), p), "$p 500")
            assertEquals(KeyTestResult.PROVIDER_ERROR, test(client(HttpStatusCode.ServiceUnavailable), p), "$p 503")
            for (r in listOf(KeyTestResult.UNREACHABLE, KeyTestResult.RATE_LIMITED, KeyTestResult.PROVIDER_ERROR)) {
                assertEquals(KeyStatusKind.UNREACHABLE, r.statusKind, "$r status word")
            }
            assertEquals(KeyTestResult.UNREACHABLE, test(client(HttpStatusCode.Found), p), "$p 302 (redirects never followed)")
            assertEquals(KeyTestResult.UNREACHABLE, test(throwing(IOException("net down")), p), "$p IOException")
        }
    }

    /** T-03-27-1, on the real engine: behind a mocked 302 there is nobody who could follow it. The key reaches the provider's address only. */
    @Test
    fun redirectIsNotFollowed() = LocalDeepgram().use { server ->
        val client = KeyTestClient(HttpClients(server.engine))
        for ((p, path) in listOf(Provider.DEEPGRAM to "/v1/projects", Provider.ANTHROPIC to "/v1/models")) {
            for (status in listOf(302, 307, 308)) for (to in listOf("/elsewhere", "https://elsewhere.example/keys")) {
                server.requests.clear()
                logged.clear()
                server.answer(Reply(status = status, location = to), Reply())
                val result = test(client, p)
                val hasKey = server.requests.map { r -> r.path to r.headers.values.any { SENTINEL_KEY in it } }
                assertEquals(listOf(path to true), hasKey, "$p $status to $to: who was asked, and with the key")
                assertEquals(KeyTestResult.UNREACHABLE, result)
                assertTrue("status=$status" in logged.single(), "$logged")
            }
        }
    }

    @Test
    fun bodyEchoIgnored() {
        val echo = """{"err_msg":"Invalid credentials: $SENTINEL_KEY","key":"$SENTINEL_KEY"}"""
        val results = listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden, HttpStatusCode.OK).flatMap { s ->
            Provider.entries.map { p -> test(client(s, echo), p) }
        }
        assertEquals(KeyTestResult.REJECTED, results.first())
        assertTrue(logged.isNotEmpty(), "every test logs one line")
        for (line in logged) {
            assertFalse(SENTINEL_KEY in line, "log line carries the key: $line")
            assertFalse("err_msg" in line || "credentials" in line, "log line carries the body: $line")
            assertTrue(line.startsWith("KEY_TEST provider="), "unexpected log shape: $line")
        }
        for (r in results) assertFalse(SENTINEL_KEY in r.toString())
        assertFalse(SENTINEL_KEY in key.toString(), "Secret must mask itself")
    }

    /** P3-CR-02 / P4-CR-02: only printable ASCII can be an HTTP header, so only that is ever stored. */
    @Test
    fun saveRuleRefusesInvisibleCharacters() {
        for (bad in listOf('\u200B', '\u00A0', '\u201C', '\u00E9', '\u0007', '\u007F')) {
            val name = "U+%04X".format(bad.code)
            assertEquals(SaveResult.MALFORMED, ProviderKeys.check("ab${bad}cd"), "$name inside")
        }
        // Trailing: trim() takes real whitespace (U+00A0 too); an invisible character it leaves is refused.
        assertEquals(SaveResult.MALFORMED, ProviderKeys.check("abcd\u200B"))
        assertEquals(SaveResult.SAVED, ProviderKeys.check(" !abc-_.~ "))
    }

    @Test
    fun noOtherHost() {
        // KeyTestClient takes no URL: its only dependency is the factory, and its URLs are constants.
        assertEquals(listOf(HttpClients::class.java), KeyTestClient::class.java.constructors.single().parameterTypes.toList())
        assertEquals(setOf("api.deepgram.com", "api.anthropic.com"), setOf(KeyTestClient.DEEPGRAM_URL, KeyTestClient.ANTHROPIC_URL).map { io.ktor.http.Url(it).host }.toSet())
        // The audience it uses refuses every other host before the engine sees the request.
        val http = HttpClients(MockEngine { req -> seen += Seen(req.method.value, req.url.host, "", "", "", emptyMap()); respond("{}") })
        for (url in listOf("https://api.deepgram.com.evil.example/v1/projects", "https://evil.example/v1/models", "http://api.deepgram.com/v1/projects")) {
            assertFailsWith<HttpGuardViolation>(url) { runBlocking { http.client(Audience.PROVIDER_TEST).get(url) } }
        }
        assertEquals(0, seen.size, "a refused request reached the engine")
    }
}
