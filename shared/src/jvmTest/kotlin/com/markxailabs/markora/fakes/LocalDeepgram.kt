package com.markxailabs.markora.fakes

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * A server on 127.0.0.1 behind the REAL OkHttp engine (T-03, T-04): a MockEngine has no timeouts, no connection pool and
 * no retry of its own, and those are what is judged here. The app still asks for https://api.deepgram.com, so its guard
 * runs as always; an application interceptor, which sits above OkHttp's retry logic, turns the address into this server.
 *
 * It counts every POST that reaches it, complete or not (#c-05-ledger). HTTP/1.1 only.
 */
class LocalDeepgram : AutoCloseable {
    /** One scripted answer. A 503 is only repeated by OkHttp when `Retry-After` is 0, so a test of that sends the header. */
    class Reply(
        val status: Int = 200,
        val body: ByteArray = "{}".encodeToByteArray(),
        val delayMs: Long = 0,
        val retryAfter: String? = null,
        /** Where a 3xx points to. A path alone leads back here from every layer that could follow it; another host only from above [engine]. */
        val location: String? = null,
        /** Takes the whole upload, then closes the connection without a status line. */
        val dropAfterBody: Boolean = false,
        /** Announces the whole [body], sends half of it and closes the connection. */
        val cutAnswer: Boolean = false,
    )

    class Request(val method: String, val path: String, val query: String, val headers: Map<String, String>, val contentLength: Long) {
        /** Bytes of the body this server holds right now. */
        @Volatile var bytes = 0L
            internal set

        /** SHA-256 of what arrived, once the upload ended. */
        @Volatile var sha256: String? = null
            internal set

        /** Down when the upload ended, completely or not. */
        val uploadEnded = CountDownLatch(1)
        val complete: Boolean get() = bytes == contentLength
    }

    val requests = CopyOnWriteArrayList<Request>()
    private val script = ConcurrentLinkedQueue<Reply>()

    private val threads = Executors.newCachedThreadPool { Thread(it, "local-deepgram").apply { isDaemon = true } }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { it.use(::handle) }
        start()
    }

    val engine: HttpClientEngine = OkHttp.create {
        addInterceptor { chain ->
            val here = chain.request().url.newBuilder().scheme("http").host("127.0.0.1").port(server.address.port).build()
            chain.proceed(chain.request().newBuilder().url(here).build())
        }
    }

    /** The next requests get these answers in order; the last one stays. */
    fun answer(vararg replies: Reply) {
        script.clear()
        script += replies
    }

    private fun handle(x: HttpExchange) {
        val request = Request(
            method = x.requestMethod,
            path = x.requestURI.rawPath,
            query = x.requestURI.rawQuery.orEmpty(),
            headers = x.requestHeaders.entries.associate { (k, v) -> k.lowercase() to v.joinToString() },
            contentLength = x.requestHeaders.getFirst("Content-Length")?.toLong() ?: if (x.requestMethod == "GET") 0 else -1,
        )
        requests += request
        val reply = synchronized(script) { if (script.size > 1) script.poll() else script.peek() } ?: Reply()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = x.requestBody.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
                request.bytes += n
            }
            request.sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: IOException) {
            return // the client went away in the middle of its upload
        } finally {
            request.uploadEnded.countDown()
        }
        if (!request.complete || reply.dropAfterBody) return
        if (reply.delayMs > 0) Thread.sleep(reply.delayMs)
        reply.retryAfter?.let { x.responseHeaders.add("Retry-After", it) }
        reply.location?.let { x.responseHeaders.add("Location", it) }
        x.sendResponseHeaders(reply.status, if (reply.body.isEmpty()) -1 else reply.body.size.toLong())
        x.responseBody.write(reply.body, 0, if (reply.cutAnswer) reply.body.size / 2 else reply.body.size)
        x.responseBody.flush()
    }

    private fun HttpExchange.use(block: (HttpExchange) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    override fun close() {
        engine.close()
        server.stop(0)
        threads.shutdownNow()
    }
}
