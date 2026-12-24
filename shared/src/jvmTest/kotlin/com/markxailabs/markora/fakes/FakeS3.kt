package com.markxailabs.markora.fakes

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.toByteReadChannel
import kotlinx.coroutines.CompletableDeferred
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.security.MessageDigest

/**
 * Fake S3 presigned GET (C-15). 02-01: serves fixture bytes with a plain-MD5 ETag and Content-Length, and
 * refuses (400) any request carrying an Authorization header. 02-04: `Range: bytes=<n>-` → 206 +
 * `Content-Range` (416 past the end), `If-Match` checked against the current ETag (412), and fault knobs:
 * [expire403] (next N requests 403, as an expired presigned URL), [truncateNextAt] (one-shot: the body
 * stops after N bytes while the headers declare the full length, as a dropped connection), [flipByteAt]
 * (every response flips that byte; the ETag stays the original's), [wrongContentLength] (declared length),
 * [fail500] (next N requests 500), [ifMatchFails] (next N conditional requests 412, as a changed object),
 * [ignoreRange] (answer a Range request with 200 and the whole object), [multipartEtag] (a `-N` ETag),
 * [hold] (requests wait for it, as a slow download), [refuse412] (next N requests 412, conditional or not),
 * [omitContentLength] (a 200 declares no length), [contentRangeOverride] (one-shot: the next 206 carries this
 * `Content-Range`, or none when it returns null), [breakNextAt] (one-shot: the connection is reset after N bytes of
 * the body, an IOException on the client's side, once [breakWhen] holds), [refuseConnections] (next N requests fail with no answer at all).
 */
class FakeS3(val host: String = "markora-test.s3.ap-southeast-1.amazonaws.com") {
    val objects = mutableMapOf<String, ByteArray>()
    var authorizationSeen = 0
        private set

    @Volatile var expire403 = 0
    @Volatile var truncateNextAt: Int? = null
    @Volatile var flipByteAt: Int? = null
    @Volatile var wrongContentLength: Long? = null
    @Volatile var fail500 = 0
    @Volatile var ifMatchFails = 0
    @Volatile var ignoreRange = false
    @Volatile var multipartEtag = false
    @Volatile var hold: CompletableDeferred<Unit>? = null
    @Volatile var refuse412 = 0
    @Volatile var omitContentLength = false
    @Volatile var contentRangeOverride: (() -> String?)? = null
    @Volatile var breakNextAt: Int? = null
    @Volatile var breakWhen: () -> Boolean = { true }
    @Volatile var refuseConnections = 0

    fun put(path: String, bytes: ByteArray) {
        objects[path] = bytes
    }

    fun etagOf(bytes: ByteArray): String {
        val md5 = MessageDigest.getInstance("MD5").digest(bytes).toHexString()
        return if (multipartEtag) "\"$md5-2\"" else "\"$md5\""
    }

    suspend fun handle(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        hold?.await()
        if (refuseConnections > 0) { refuseConnections--; throw IOException("connection refused") }
        if (r.headers.keys.any { it.equals(HttpHeaders.Authorization, ignoreCase = true) }) {
            authorizationSeen++
            return respond("", HttpStatusCode.BadRequest)
        }
        if (r.method != "GET" || !r.query.contains("X-Amz-Signature=")) return respond("", HttpStatusCode.Forbidden)
        if (expire403 > 0) { expire403--; return respond("", HttpStatusCode.Forbidden) }
        if (fail500 > 0) { fail500--; return respond("", HttpStatusCode.InternalServerError) }
        if (refuse412 > 0) { refuse412--; return respond("", HttpStatusCode.PreconditionFailed) }
        val original = objects[r.path] ?: return respond("", HttpStatusCode.NotFound)
        val etag = etagOf(original)
        val served = flipByteAt?.let { at -> original.copyOf().also { it[at] = (it[at].toInt() xor 0x01).toByte() } } ?: original

        val ifMatch = header(r, HttpHeaders.IfMatch)
        if (ifMatch != null && (ifMatchFails > 0 || ifMatch != etag)) {
            if (ifMatchFails > 0) ifMatchFails--
            return respond("", HttpStatusCode.PreconditionFailed)
        }
        val from = header(r, HttpHeaders.Range)?.let { RANGE.matchEntire(it)?.groupValues?.get(1)?.toInt() }
        if (from != null && !ignoreRange) {
            if (from >= served.size) {
                return respond("", HttpStatusCode.RequestedRangeNotSatisfiable, headersOf(HttpHeaders.ContentRange, "bytes */${served.size}"))
            }
            val part = served.copyOfRange(from, served.size)
            val override = contentRangeOverride
            contentRangeOverride = null
            val range = if (override != null) override() else "bytes $from-${served.size - 1}/${served.size}"
            return respond(
                body(part),
                HttpStatusCode.PartialContent,
                headersOf(
                    HttpHeaders.ContentLength to listOf((wrongContentLength ?: part.size.toLong()).toString()),
                    HttpHeaders.ContentRange to listOfNotNull(range),
                    HttpHeaders.ETag to listOf(etag),
                    HttpHeaders.ContentType to listOf("audio/ogg"),
                ),
            )
        }
        respond(
            body(served),
            HttpStatusCode.OK,
            headersOf(
                HttpHeaders.ContentLength to if (omitContentLength) emptyList() else listOf((wrongContentLength ?: served.size.toLong()).toString()),
                HttpHeaders.ETag to listOf(etag),
                HttpHeaders.ContentType to listOf("audio/ogg"),
            ),
        )
    }

    private fun body(bytes: ByteArray): ByteReadChannel {
        val at = breakNextAt ?: return ByteReadChannel(cut(bytes))
        breakNextAt = null
        return brokenBody(bytes, at, breakWhen)
    }

    private fun cut(body: ByteArray): ByteArray {
        val at = truncateNextAt ?: return body
        truncateNextAt = null
        return body.copyOf(minOf(at, body.size))
    }

    private fun header(r: FakeNet.Request, name: String): String? =
        r.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.singleOrNull()

    private companion object {
        val RANGE = Regex("""bytes=(\d+)-""")
    }
}

/**
 * A response body that delivers its first [at] bytes and then fails, as a connection reset while streaming does. The
 * HTTP client drops what it still has buffered when that happens, so a test that needs all [at] bytes to have arrived
 * holds the reset back with [ready] (for at most 5 s).
 */
fun brokenBody(bytes: ByteArray, at: Int, ready: () -> Boolean): ByteReadChannel {
    val reset = object : InputStream() {
        override fun read(): Int {
            repeat(1_000) { if (!ready()) Thread.sleep(5) }
            throw IOException("connection reset")
        }
    }
    return SequenceInputStream(ByteArrayInputStream(bytes, 0, at), reset).toByteReadChannel()
}
