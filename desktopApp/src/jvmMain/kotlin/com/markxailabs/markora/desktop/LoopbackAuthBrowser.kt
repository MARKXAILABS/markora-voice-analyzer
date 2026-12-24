package com.markxailabs.markora.desktop

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.auth.AuthSession
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.plaud.PlaudConstants
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * The Mac sign-in browser (D-01, C-06, T-02-11-1): the system browser plus a JDK `HttpServer` bound to
 * 127.0.0.1 only. The redirect is `http://127.0.0.1:<port>/callback`; the port of the previous redirect is
 * reused when it is free, otherwise the OS picks one and the caller registers a fresh client. The page it
 * answers with is fixed text: it never echoes the code, the state or any other parameter. Only a callback with
 * the `state` of the opened URL ends the wait; any other gets a 400 (the caller still checks `state` itself).
 */
class LoopbackAuthBrowser(
    private val openUrl: (String) -> Unit,
    private val timeoutMs: Long = PlaudConstants.PENDING_TTL_MS,
) : AuthBrowser {

    override suspend fun begin(preferredRedirect: String?): AuthSession = withContext(Dispatchers.IO) {
        val port = preferredPort(preferredRedirect)
        val server = try {
            HttpServer.create(InetSocketAddress(LOOPBACK, port), 0)
        } catch (e: BindException) {
            if (port == 0) throw e
            HttpServer.create(InetSocketAddress(LOOPBACK, 0), 0) // preferred port busy: a new redirect
        }
        Session(server)
    }

    internal inner class Session(private val server: HttpServer) : AuthSession {
        private val callback = MutableStateFlow<Map<String, String>?>(null)

        /** The `state` of the URL being opened; null until [open] (or when that URL has none): then any callback fits. */
        @Volatile private var expectedState: String? = null

        // Without an executor one half-sent request holds the server's only thread and the browser is never answered.
        // ponytail: one thread per open local connection, no cap; the listener lives for one sign-in at most.
        private val pool = Executors.newCachedThreadPool { Thread(it, "auth-loopback").apply { isDaemon = true } }

        /** The socket address the listener is bound to (always 127.0.0.1). */
        internal val boundAddress: InetSocketAddress get() = server.address

        override val redirectUri: String = "http://127.0.0.1:${server.address.port}$CALLBACK"

        init {
            server.executor = pool
            server.createContext("/") { ex -> ex.use { handle(it) } }
            server.start()
        }

        private fun handle(ex: HttpExchange) {
            if (ex.requestMethod != "GET" || ex.requestURI.rawPath != CALLBACK) return reply(ex, 404, "Not found")
            val params = parseQuery(ex.requestURI.rawQuery)
            if (!fits(params)) return reply(ex, 400, "Bad request")
            // The first fitting callback stays; one that came in before open() and does not fit is replaced.
            val before = callback.getAndUpdate { if (it != null && fits(it)) it else params }
            if (before == null || !fits(before)) AppLog.event("auth.loopback", "callback" to "received")
            reply(ex, 200, PAGE)
        }

        private fun fits(params: Map<String, String>): Boolean {
            val expected = expectedState ?: return true
            return MessageDigest.isEqual(params["state"].orEmpty().toByteArray(), expected.toByteArray())
        }

        override suspend fun open(authorizeUrl: String): Map<String, String> {
            // Not URI(): its exception message would quote the URL, state included.
            expectedState = parseQuery(authorizeUrl.substringAfter('?', ""))["state"]
            withContext(Dispatchers.IO) { openUrl(authorizeUrl) }
            // The pending sign-in expires after PENDING_TTL_MS anyway (C-06); a closed tab must not hold the listener forever.
            return withTimeoutOrNull(timeoutMs) { callback.filterNotNull().first(::fits) } ?: throw IOException("sign-in timed out")
        }

        override fun close() {
            server.stop(0)
            pool.shutdownNow()
        }
    }

    internal companion object {
        const val CALLBACK = "/callback"
        val LOOPBACK: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        val PAGE = "You can close this tab and return to ${AppConfig.APP_NAME}."

        /** The port of a redirect this class issued (`http://127.0.0.1:<port>/callback`), else 0 (any free port). */
        fun preferredPort(redirect: String?): Int {
            val u = redirect?.let { runCatching { URI(it) }.getOrNull() } ?: return 0
            val ours = u.scheme == "http" && u.host == "127.0.0.1" && u.path == CALLBACK && u.port in 1024..65535
            return if (ours) u.port else 0
        }

        /** Query parameters, percent-decoded; the first value of a repeated name wins. */
        fun parseQuery(raw: String?): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for (part in raw.orEmpty().split('&')) {
                if (part.isEmpty()) continue
                val name = URLDecoder.decode(part.substringBefore('='), Charsets.UTF_8)
                val value = URLDecoder.decode(part.substringAfter('=', ""), Charsets.UTF_8)
                out.putIfAbsent(name, value)
            }
            return out
        }

        private fun reply(ex: HttpExchange, status: Int, text: String) {
            val body = text.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.apply {
                add("Content-Type", "text/plain; charset=utf-8")
                add("Cache-Control", "no-store")
                add("Referrer-Policy", "no-referrer")
            }
            ex.sendResponseHeaders(status, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
    }
}
