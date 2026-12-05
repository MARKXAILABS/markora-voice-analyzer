package com.markxailabs.markora.fakes

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import java.security.MessageDigest

/**
 * Fake S3 presigned GET (C-15, 02-01 scope): serves fixture bytes with a plain-MD5 ETag and Content-Length,
 * and refuses (400) any request carrying an Authorization header. 02-04 adds Range and faults.
 */
class FakeS3(val host: String = "markora-test.s3.ap-southeast-1.amazonaws.com") {
    val objects = mutableMapOf<String, ByteArray>()
    var authorizationSeen = 0
        private set

    fun put(path: String, bytes: ByteArray) {
        objects[path] = bytes
    }

    fun handle(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        if (r.headers.keys.any { it.equals(HttpHeaders.Authorization, ignoreCase = true) }) {
            authorizationSeen++
            return respond("", HttpStatusCode.BadRequest)
        }
        if (r.method != "GET" || !r.query.contains("X-Amz-Signature=")) return respond("", HttpStatusCode.Forbidden)
        val bytes = objects[r.path] ?: return respond("", HttpStatusCode.NotFound)
        val md5 = MessageDigest.getInstance("MD5").digest(bytes).toHexString()
        respond(
            ByteReadChannel(bytes),
            HttpStatusCode.OK,
            headersOf(
                HttpHeaders.ContentLength to listOf(bytes.size.toString()),
                HttpHeaders.ETag to listOf("\"$md5\""),
                HttpHeaders.ContentType to listOf("audio/ogg"),
            ),
        )
    }
}
