package com.markxailabs.markora.net

import com.markxailabs.markora.plaud.PlaudTool
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.pluginOrNull
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * C-08 / D-14 layer 2: the one HTTP factory refuses, BEFORE anything reaches the engine, every DELETE, a
 * Drive trash path or `trashed` body, a foreign host, plain http, and IP-literal / loopback S3 hosts; a
 * presigned S3 request never carries Authorization; the Plaud tool enum has only the five read-only names Plaud's
 * live tools/list offers; no main source set builds an HttpClient anywhere but net/HttpClients.kt.
 *
 * D-20: audio leaves through one door only. `DEEPGRAM_LISTEN` lets through a POST to api.deepgram.com/v1/listen with
 * the model-improvement opt-out and a streamed body, and nothing else.
 */
class HttpGuardTest {
    private val sent = CopyOnWriteArrayList<String>()
    private val engine = MockEngine { req ->
        sent += "${req.method.value} ${req.url.host}${req.url.encodedPath} auth=${req.headers[HttpHeaders.Authorization] != null}"
        respond("{}", HttpStatusCode.OK)
    }
    private val http = HttpClients(engine)

    /** With [reason], the refusal must be that one: a listen request has several walls, and each case tests its own. */
    private fun refused(a: Audience, url: String, reason: String? = null, block: HttpRequestBuilder.() -> Unit = {}) = runBlocking {
        val before = sent.size
        val e = assertFailsWith<HttpGuardViolation>("$a $url must be refused") { http.client(a).request(url, block) }
        assertFalse(e.message.orEmpty().contains(url), "the violation message must not carry the URL (T-12)")
        assertEquals(before, sent.size, "a refused request reached the engine: ${sent.drop(before)}")
        if (reason != null) assertEquals("http guard: $reason", e.message, "refused, but by another rule")
    }

    private fun allowed(a: Audience, url: String, block: HttpRequestBuilder.() -> Unit = {}) = runBlocking {
        val before = sent.size
        assertEquals(HttpStatusCode.OK, http.client(a).request(url, block).status)
        assertEquals(before + 1, sent.size)
    }

    @Test
    fun deleteIsRefusedForEveryAudience() {
        for ((a, url, shape) in VALID) {
            refused(a, url, "delete") { shape(); method = HttpMethod.Delete }
            allowed(a, url, shape) // the same request with its own method goes through: the method is what was refused
        }
    }

    @Test
    fun driveTrashIsRefused() {
        refused(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v3/files/x/trash") { method = HttpMethod.Post }
        refused(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v2/files/x/trash/") { method = HttpMethod.Post }
        refused(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v3/files/x") {
            method = HttpMethod.Patch
            setBody(TextContent("""{"trashed": true}""", ContentType.Application.Json))
        }
        refused(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v3/files/x") {
            method = HttpMethod.Patch
            setBody(ByteArrayContent("""{"trashed":true}""".encodeToByteArray(), ContentType.Application.Json))
        }
        refused(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v3/files/x") {
            method = HttpMethod.Patch
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("trashed", true) }) // serialized by ContentNegotiation before Send
        }
        allowed(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v3/files?q=x") // a plain list is fine
    }

    @Test
    fun foreignHostsAndPlainHttpAreRefused() {
        for ((a, _, shape) in VALID) {
            refused(a, "https://evil.example.com/x", "host-not-allowed-for-$a", shape)
            refused(a, "https://mcp.plaud.ai.evil.example.com/x", "host-not-allowed-for-$a", shape)
        }
        refused(Audience.S3_DOWNLOAD, "https://www.googleapis.com/x") // an allowed host of ANOTHER audience
        refused(Audience.PLAUD_MCP, "https://api.anthropic.com/x")
        for ((a, url, shape) in VALID) refused(a, url.replace("https://", "http://"), "not-https", shape)
    }

    @Test
    fun ipLiteralAndLoopbackS3HostsAreRefused() {
        for (url in listOf(
            "https://127.0.0.1/a.ogg?X-Amz-Signature=x",
            "https://10.0.0.1/a.ogg?X-Amz-Signature=x",
            "https://[::1]/a.ogg?X-Amz-Signature=x",
            "https://localhost/a.ogg?X-Amz-Signature=x",
            "http://bucket.s3.amazonaws.com/a.ogg",
        )) refused(Audience.S3_DOWNLOAD, url)
        allowed(Audience.S3_DOWNLOAD, "https://bucket.s3.ap-southeast-1.amazonaws.com/a.ogg?X-Amz-Signature=x")
        allowed(Audience.S3_DOWNLOAD, "https://bucket.s3-accelerate.amazonaws.com/a.ogg?X-Amz-Signature=x") // live get_file host form (02-22)
    }

    @Test
    fun presignedS3RequestNeverCarriesAuthorization() {
        refused(Audience.S3_DOWNLOAD, "https://bucket.s3.amazonaws.com/a.ogg") {
            header(HttpHeaders.Authorization, "Bearer at_guard_fixture") // pragma: allowlist secret (synthetic)
        }
        runBlocking { http.client(Audience.S3_DOWNLOAD).get("https://bucket.s3.amazonaws.com/a.ogg") }
        assertTrue(sent.none { it.contains("auth=true") }, "a bearer reached the engine: $sent")
    }

    @Test
    fun plaudToolEnumIsReadOnly() {
        assertEquals(
            // Exactly the five read tools Plaud's reshaped server offers (D-14 amendment 2026-12-06, closes WINDOWS #39).
            listOf("get_current_user", "list_files", "get_file", "get_note", "get_transcript"),
            PlaudTool.entries.map { it.wireName },
        )
    }

    @Test
    fun onlyHttpClientsBuildsAnHttpClient() {
        val root = Paths.get(System.getProperty("markora.fixtures")).parent.parent.toFile()
        val p = ProcessBuilder(
            "git", "grep", "--untracked", "-l", "-F", "HttpClient(", "--",
            ":(glob)shared/src/*Main*/**", "androidApp/src/main", ":(glob)desktopApp/src/*Main*/**",
        ).directory(root).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().lines().filter { it.isNotBlank() }
        assertEquals(0, p.waitFor(), "git grep failed: $out")
        assertEquals(listOf("shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/net/HttpClients.kt"), out)
    }

    @Test
    fun listenAllowsTheExactRequest() {
        allowed(Audience.DEEPGRAM_LISTEN, LISTEN, STREAMED_POST)
        assertTrue(sent.single().startsWith("POST api.deepgram.com/v1/listen "), "another request reached the engine: $sent")
        allowed(Audience.DEEPGRAM_LISTEN, "https://api.deepgram.com/v1/listen?language=multi&mip_opt_out=true&model=nova-3&tag=t", STREAMED_POST)
        // Deepgram answers after up to 10 minutes (D-20): this client alone waits longer than OkHttp's 10 s.
        for (a in Audience.entries) {
            val timeouts = http.client(a).pluginOrNull(HttpTimeout)
            if (a == Audience.DEEPGRAM_LISTEN) assertNotNull(timeouts) else assertNull(timeouts, "$a must keep the engine's own timeouts")
        }
    }

    @Test
    fun listenRefusesOtherHosts() {
        for (host in listOf("api.anthropic.com", "api.deepgram.com.evil.example.com", "xapi.deepgram.com", "deepgram.com", "127.0.0.1", "[::1]")) {
            refused(Audience.DEEPGRAM_LISTEN, LISTEN.replace("api.deepgram.com", host), "host-not-allowed-for-DEEPGRAM_LISTEN", STREAMED_POST)
        }
    }

    @Test
    fun listenRefusesOtherMethods() {
        for (m in listOf(HttpMethod.Get, HttpMethod.Put)) {
            refused(Audience.DEEPGRAM_LISTEN, LISTEN, "listen-shape") { STREAMED_POST(); method = m }
        }
    }

    @Test
    fun listenRefusesOtherPaths() {
        for (path in listOf("/v1/listen/", "/v1/speak", "/v1/auth/token", "/v1/Listen", "/v2/listen", "/")) {
            refused(Audience.DEEPGRAM_LISTEN, LISTEN.replace("/v1/listen", path), "listen-shape", STREAMED_POST)
        }
    }

    @Test
    fun listenNeedsTheOptOut() {
        for (query in listOf(
            "", "?model=nova-3", "?mip_opt_out=false", "?mip_opt_out", "?mip_opt_out=",
            "?tag=mip_opt_out=true", "?tag=mip_opt_out%3Dtrue", "?x_mip_opt_out=true",
            "?mip_opt_out=true&mip_opt_out=false", // which of the two Deepgram would follow is not documented
        )) refused(Audience.DEEPGRAM_LISTEN, "https://api.deepgram.com/v1/listen$query", "listen-shape", STREAMED_POST)
    }

    /** OkHttp sends a byte-array body again by itself (T-03), so such a request is never let out. */
    @Test
    fun listenRefusesByteArrayBody() {
        refused(Audience.DEEPGRAM_LISTEN, LISTEN, "listen-shape") {
            method = HttpMethod.Post
            setBody(ByteArrayContent(ByteArray(8)))
        }
        refused(Audience.DEEPGRAM_LISTEN, LISTEN, "listen-shape") {
            method = HttpMethod.Post
            setBody(ByteArray(8)) // Ktor turns it into a byte-array content before Send
        }
    }

    /** A new audience without a valid request here would be skipped by every loop above. */
    @Test
    fun everyAudienceHasAValidRequest() {
        assertEquals(Audience.entries.toSet(), VALID.map { it.audience }.toSet())
        for ((a, url, shape) in VALID) allowed(a, url, shape)
    }

    /** The key test's audience is a separate one: the rules for audio neither loosen nor tighten it. */
    @Test
    fun keyTestUnchanged() {
        for (url in listOf("https://api.deepgram.com/v1/projects", "https://api.anthropic.com/v1/models")) {
            allowed(Audience.PROVIDER_TEST, url)
            allowed(Audience.PROVIDER_TEST, url) { method = HttpMethod.Post; setBody(ByteArrayContent(ByteArray(8))) }
            refused(Audience.PROVIDER_TEST, url, "delete") { method = HttpMethod.Delete }
            refused(Audience.PROVIDER_TEST, url.replace("https://", "http://"), "not-https")
        }
        for (host in listOf("api.deepgram.com.evil.example.com", "mcp.plaud.ai", "www.googleapis.com", "127.0.0.1")) {
            refused(Audience.PROVIDER_TEST, "https://$host/v1/projects", "host-not-allowed-for-PROVIDER_TEST")
        }
    }

    /** One request its audience must let through: the URL and what else it needs to be valid (none = a plain GET). */
    private data class Valid(val audience: Audience, val url: String, val shape: HttpRequestBuilder.() -> Unit = {})

    private companion object {
        const val LISTEN = "https://api.deepgram.com/v1/listen?mip_opt_out=true"

        val STREAMED_POST: HttpRequestBuilder.() -> Unit = {
            method = HttpMethod.Post
            setBody(object : OutgoingContent.WriteChannelContent() {
                override suspend fun writeTo(channel: ByteWriteChannel) = channel.writeFully(ByteArray(8))
            })
        }

        val VALID = listOf(
            Valid(Audience.PLAUD_AUTH, "https://mcp.plaud.ai/token"),
            Valid(Audience.PLAUD_MCP, "https://mcp.plaud.ai/mcp"),
            Valid(Audience.S3_DOWNLOAD, "https://bucket.s3.amazonaws.com/a.ogg?X-Amz-Signature=x"),
            Valid(Audience.PROVIDER_TEST, "https://api.deepgram.com/v1/projects"),
            Valid(Audience.PROVIDER_TEST, "https://api.anthropic.com/v1/models"),
            Valid(Audience.DEEPGRAM_LISTEN, LISTEN, STREAMED_POST),
            Valid(Audience.GOOGLE_AUTH, "https://oauth2.googleapis.com/token"),
            Valid(Audience.GOOGLE_AUTH, "https://accounts.google.com/o/oauth2/v2/auth"),
            Valid(Audience.GOOGLE_DRIVE, "https://www.googleapis.com/drive/v3/files"),
        )
    }
}
