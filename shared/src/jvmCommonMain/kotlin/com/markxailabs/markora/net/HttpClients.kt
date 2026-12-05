package com.markxailabs.markora.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLProtocol
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Who a request talks to (C-08). Each audience gets its own client and host allowlist. */
enum class Audience { PLAUD_AUTH, PLAUD_MCP, S3_DOWNLOAD, PROVIDER_TEST, GOOGLE_AUTH, GOOGLE_DRIVE }

/** Thrown before a request is sent. The message is a fixed reason word, never the URL (T-12). */
class HttpGuardViolation(reason: String) : IllegalStateException("http guard: $reason")

/**
 * The one HTTP client factory (C-08, D-14 layer 2). Production engine `OkHttp.create()`, tests `MockEngine`.
 * Every client: HTTPS only, its audience's host allowlist, no redirects (a bearer never follows one),
 * no DELETE, no Drive trash, JSON with unknown keys ignored, and no Ktor Logging plugin.
 */
class HttpClients(engine: HttpClientEngine) {
    private val clients: Map<Audience, HttpClient> = Audience.entries.associateWith { a ->
        HttpClient(engine) {
            expectSuccess = false
            followRedirects = false
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            install(guard(a))
        }
    }

    fun client(audience: Audience): HttpClient = clients.getValue(audience)

    private fun guard(a: Audience) = createClientPlugin("HttpGuard-$a") {
        on(Send) { request ->
            check(a, request)
            proceed(request)
        }
    }

    companion object {
        /**
         * The production factory for a host-side service built before the graph (the Mac Drive grant, 02-15): the
         * OkHttp engine stays inside :shared, as with `AppGraph.create` (C-02).
         */
        fun create(): HttpClients = HttpClients(OkHttp.create())

        private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        private val TRASHED = Regex("\"trashed\"")

        internal fun check(a: Audience, request: HttpRequestBuilder) {
            val url = request.url
            if (url.protocol != URLProtocol.HTTPS) throw HttpGuardViolation("not-https")
            if (request.method == HttpMethod.Delete) throw HttpGuardViolation("delete") // no-delete-allow: http-guard-delete
            val host = url.host.lowercase()
            val allowed = when (a) {
                Audience.PLAUD_AUTH, Audience.PLAUD_MCP -> host == "mcp.plaud.ai"
                Audience.S3_DOWNLOAD -> host.endsWith(".amazonaws.com") && !IPV4.matches(host) &&
                    !host.contains(':') && host != "localhost"
                Audience.PROVIDER_TEST -> host == "api.deepgram.com" || host == "api.anthropic.com"
                Audience.GOOGLE_AUTH -> host == "oauth2.googleapis.com" || host == "accounts.google.com"
                Audience.GOOGLE_DRIVE -> host == "www.googleapis.com"
            }
            if (!allowed) throw HttpGuardViolation("host-not-allowed-for-$a")
            if (a == Audience.S3_DOWNLOAD && request.headers.contains(HttpHeaders.Authorization)) {
                throw HttpGuardViolation("authorization-on-presigned-url")
            }
            if (a == Audience.GOOGLE_DRIVE) {
                if (url.encodedPath.trimEnd('/').endsWith("/trash")) throw HttpGuardViolation("drive-trash")
                // The body as sent (after ContentNegotiation). Any form that could set `trashed` is read; a
                // streamed JSON body cannot be read here, so it is refused rather than let through unchecked.
                val text = when (val body = request.body) {
                    is TextContent -> body.text
                    is OutgoingContent.ByteArrayContent -> body.bytes().decodeToString()
                    is OutgoingContent.NoContent -> ""
                    else -> if (body is OutgoingContent && body.contentType?.match(ContentType.Application.Json) == true) {
                        throw HttpGuardViolation("drive-body-uninspectable")
                    } else ""
                }
                if (TRASHED.containsMatchIn(text)) throw HttpGuardViolation("drive-trashed")
            }
        }
    }
}
