package com.markxailabs.markora.fakes

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One MockEngine routing by host to the fakes (C-15: Plaud, S3, and the two Google hosts → [FakeDrive]) and recording every request: method, host, path,
 * headers and body text. Hosts with no fake answer 404.
 */
class FakeNet(val plaud: FakePlaud, val s3: FakeS3, val drive: FakeDrive = FakeDrive()) {
    data class Request(
        val method: String,
        val host: String,
        val path: String,
        val query: String,
        val headers: Map<String, List<String>>,
        val body: String,
    )

    val log = CopyOnWriteArrayList<Request>()

    val engine = MockEngine { req ->
        val body = req.body.toByteArray().decodeToString()
        val r = Request(
            method = req.method.value,
            host = req.url.host,
            path = req.url.encodedPath,
            query = req.url.encodedQuery,
            headers = req.headers.entries().associate { (k, v) -> k to v } +
                req.body.headers.entries().associate { (k, v) -> k to v },
            body = body,
        )
        log += r
        when (req.url.host) {
            FakePlaud.HOST -> plaud.handle(this, r)
            s3.host -> s3.handle(this, r)
            FakeDrive.AUTH_HOST, FakeDrive.API_HOST -> drive.handle(this, r)
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
}
