package com.markxailabs.markora.desktop

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** D-01 / T-02-11-1: the Mac loopback sign-in listener, driven over real sockets on 127.0.0.1. */
class LoopbackAuthBrowserTest {
    private val http = HttpClient.newHttpClient()

    private suspend fun get(url: String): HttpResponse<String> = withContext(Dispatchers.IO) {
        http.send(HttpRequest.newBuilder(URI(url)).GET().build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun portOf(redirect: String) = URI(redirect).port

    @Test
    fun callbackReturnsParams() = runBlocking<Unit> {
        var opened: String? = null
        LoopbackAuthBrowser(openUrl = { opened = it }).begin(null).use { s ->
            assertTrue(Regex("http://127\\.0\\.0\\.1:[0-9]+/callback").matches(s.redirectUri), s.redirectUri)
            val params = async(Dispatchers.IO) { s.open("https://auth.invalid/authorize?x=1") }
            withTimeout(5_000) { while (opened == null) delay(10) }
            assertEquals("https://auth.invalid/authorize?x=1", opened)
            assertEquals(200, get(s.redirectUri + "?code=c&state=s").statusCode())
            assertEquals(mapOf("code" to "c", "state" to "s"), withTimeout(5_000) { params.await() })
        }
    }

    @Test
    fun bindsLoopbackOnly() = runBlocking<Unit> {
        LoopbackAuthBrowser(openUrl = {}).begin(null).use { s ->
            val bound = (s as LoopbackAuthBrowser.Session).boundAddress
            assertEquals("127.0.0.1", bound.address.hostAddress)
            // Where this host has a non-loopback IPv4 address, the same port must refuse a connection on it.
            val lan = NetworkInterface.networkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address }
            if (lan != null) {
                assertFailsWith<IOException> { Socket().use { it.connect(InetSocketAddress(lan, bound.port), 1_000) } }
            }
        }
    }

    @Test
    fun preferredPortReused() = runBlocking<Unit> {
        val browser = LoopbackAuthBrowser(openUrl = {})
        val first = browser.begin(null).use { it.redirectUri }
        browser.begin(first).use { assertEquals(first, it.redirectUri) }
    }

    @Test
    fun busyPortNewRedirect() = runBlocking<Unit> {
        ServerSocket(0, 50, LoopbackAuthBrowser.LOOPBACK).use { holder ->
            val preferred = "http://127.0.0.1:${holder.localPort}/callback"
            LoopbackAuthBrowser(openUrl = {}).begin(preferred).use { s ->
                assertNotEquals(preferred, s.redirectUri)
                assertNotEquals(holder.localPort, portOf(s.redirectUri))
                assertTrue(Regex("http://127\\.0\\.0\\.1:[0-9]+/callback").matches(s.redirectUri))
            }
        }
    }

    @Test
    fun foreignRedirectIsNotReused() {
        assertEquals(0, LoopbackAuthBrowser.preferredPort("com.markxailabs.markora:/oauth/callback"))
        assertEquals(0, LoopbackAuthBrowser.preferredPort("http://localhost:4567/callback"))
        assertEquals(0, LoopbackAuthBrowser.preferredPort("http://127.0.0.1:4567/other"))
        assertEquals(0, LoopbackAuthBrowser.preferredPort("http://127.0.0.1:80/callback"))
        assertEquals(0, LoopbackAuthBrowser.preferredPort(null))
        assertEquals(4567, LoopbackAuthBrowser.preferredPort("http://127.0.0.1:4567/callback"))
    }

    @Test
    fun pageEchoesNothing() = runBlocking<Unit> {
        LoopbackAuthBrowser(openUrl = {}).begin(null).use { s ->
            val code = "code-7f3a19" // pragma: allowlist secret (test marker, not a credential)
            val state = "state-91bd42" // pragma: allowlist secret (test marker, not a credential)
            val r = get(s.redirectUri + "?code=$code&state=$state&error_description=desc-55e0")
            assertEquals(200, r.statusCode())
            assertEquals(LoopbackAuthBrowser.PAGE, r.body())
            for (v in listOf(code, state, "desc-55e0", "code=", "state=")) assertFalse(v in r.body(), "page echoes $v")
            assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("text/plain"))
            assertEquals("no-store", r.headers().firstValue("Cache-Control").orElse(""))
        }
    }

    @Test
    fun otherPathIgnored() = runBlocking<Unit> {
        LoopbackAuthBrowser(openUrl = {}).begin(null).use { s ->
            val base = s.redirectUri.removeSuffix("/callback")
            assertEquals(404, get("$base/favicon.ico").statusCode())
            assertEquals(404, get("$base/callback/x?code=no").statusCode())
            val params = async(Dispatchers.IO) { s.open("https://auth.invalid/a") }
            assertEquals(200, get(s.redirectUri + "?code=later&state=s2").statusCode())
            assertEquals(mapOf("code" to "later", "state" to "s2"), withTimeout(5_000) { params.await() })
        }
    }

    @Test
    fun onlyTheFirstCallbackCounts() = runBlocking<Unit> {
        LoopbackAuthBrowser(openUrl = {}).begin(null).use { s ->
            assertEquals(200, get(s.redirectUri + "?code=first&state=a").statusCode())
            assertEquals(200, get(s.redirectUri + "?code=second&state=b").statusCode())
            assertEquals(mapOf("code" to "first", "state" to "a"), withTimeout(5_000) { s.open("https://auth.invalid/a") })
        }
    }

    /** P2-WR-03: a reloaded old tab or a stray request must not use up the one answer the sign-in waits for. */
    @Test
    fun callbackWithoutTheRightStateIsIgnored() = runBlocking<Unit> {
        val opened = CompletableDeferred<Unit>()
        LoopbackAuthBrowser(openUrl = { opened.complete(Unit) }).begin(null).use { s ->
            val params = async(Dispatchers.IO) { s.open("https://auth.invalid/a?client_id=c&state=right%2D1&scope=x") }
            withTimeout(5_000) { opened.await() }
            for (query in listOf("", "?code=old", "?code=old&state=", "?code=old&state=old", "?error=access_denied&state=right-12")) {
                val r = get(s.redirectUri + query)
                assertEquals(400, r.statusCode(), "stray callback '$query'")
                assertEquals("Bad request", r.body())
            }
            assertFalse(params.isCompleted, "a stray callback ended the sign-in")
            assertEquals(200, get(s.redirectUri + "?code=real&state=right-1").statusCode())
            assertEquals(mapOf("code" to "real", "state" to "right-1"), withTimeout(5_000) { params.await() })
        }
    }

    /** P2-WR-03: the listener is up before the browser opens (client registration runs in between). */
    @Test
    fun strayCallbackBeforeTheBrowserOpensIsIgnored() = runBlocking<Unit> {
        val opened = CompletableDeferred<Unit>()
        LoopbackAuthBrowser(openUrl = { opened.complete(Unit) }).begin(null).use { s ->
            get(s.redirectUri + "?code=old&state=old")
            val params = async(Dispatchers.IO) { s.open("https://auth.invalid/a?state=right-1") }
            withTimeout(5_000) { opened.await() }
            assertEquals(200, get(s.redirectUri + "?code=real&state=right-1").statusCode())
            assertEquals(mapOf("code" to "real", "state" to "right-1"), withTimeout(5_000) { params.await() })
        }
    }

    /** P2-WR-04: a port scanner that connects and never finishes its request must not hold up the browser. */
    @Test
    fun halfSentRequestDoesNotBlockTheCallback() = runBlocking<Unit> {
        val s = LoopbackAuthBrowser(openUrl = {}).begin(null)
        Socket(LoopbackAuthBrowser.LOOPBACK, portOf(s.redirectUri)).use { stuck ->
            stuck.getOutputStream().apply { write('G'.code); flush() }
            delay(200) // the server is now reading the unfinished request line
            val request = HttpRequest.newBuilder(URI(s.redirectUri + "?code=c&state=s")).timeout(Duration.ofSeconds(5)).GET().build()
            val reply = withContext(Dispatchers.IO) { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            assertEquals(200, reply.statusCode())
            assertEquals(mapOf("code" to "c", "state" to "s"), withTimeout(5_000) { s.open("https://auth.invalid/a?state=s") })
            s.close()
            stuck.soTimeout = 5_000
            assertEquals(-1, stuck.getInputStream().read(), "close() must drop the unfinished connection too")
        }
    }

    @Test
    fun openTimesOut() = runBlocking<Unit> {
        LoopbackAuthBrowser(openUrl = {}, timeoutMs = 200).begin(null).use { s ->
            assertFailsWith<IOException> { s.open("https://auth.invalid/a") }
        }
    }

    @Test
    fun closeReleasesPort() = runBlocking<Unit> {
        val s = LoopbackAuthBrowser(openUrl = {}).begin(null)
        val port = portOf(s.redirectUri)
        s.close()
        assertFailsWith<ConnectException> { Socket().use { it.connect(InetSocketAddress(LoopbackAuthBrowser.LOOPBACK, port), 1_000) } }
        ServerSocket(port, 50, LoopbackAuthBrowser.LOOPBACK).close() // the port is free again
    }
}
