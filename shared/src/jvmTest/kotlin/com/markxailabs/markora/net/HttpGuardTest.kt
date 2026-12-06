package com.markxailabs.markora.net

import com.markxailabs.markora.plaud.PlaudTool
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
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
import io.ktor.http.content.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * C-08 / D-14 layer 2: the one HTTP factory refuses, BEFORE anything reaches the engine, every DELETE, a
 * Drive trash path or `trashed` body, a foreign host, plain http, and IP-literal / loopback S3 hosts; a
 * presigned S3 request never carries Authorization; the Plaud tool enum has only the four read-only names;
 * no main source set builds an HttpClient anywhere but net/HttpClients.kt.
 */
class HttpGuardTest {
    private val sent = CopyOnWriteArrayList<String>()
    private val engine = MockEngine { req ->
        sent += "${req.method.value} ${req.url.host}${req.url.encodedPath} auth=${req.headers[HttpHeaders.Authorization] != null}"
        respond("{}", HttpStatusCode.OK)
    }
    private val http = HttpClients(engine)

    private fun refused(a: Audience, url: String, block: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {}) = runBlocking {
        val before = sent.size
        val e = assertFailsWith<HttpGuardViolation>("$a $url must be refused") { http.client(a).request(url, block) }
        assertFalse(e.message.orEmpty().contains(url), "the violation message must not carry the URL (T-12)")
        assertEquals(before, sent.size, "a refused request reached the engine: ${sent.drop(before)}")
    }

    private fun allowed(a: Audience, url: String, block: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {}) = runBlocking {
        val before = sent.size
        assertEquals(HttpStatusCode.OK, http.client(a).request(url, block).status)
        assertEquals(before + 1, sent.size)
    }

    @Test
    fun deleteIsRefusedForEveryAudience() {
        for ((a, url) in VALID) {
            refused(a, url) { method = HttpMethod.Delete }
            allowed(a, url) // the same URL with GET goes through: the method is what was refused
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
        for ((a, _) in VALID) {
            refused(a, "https://evil.example.com/x")
            refused(a, "https://mcp.plaud.ai.evil.example.com/x")
        }
        refused(Audience.S3_DOWNLOAD, "https://www.googleapis.com/x") // an allowed host of ANOTHER audience
        refused(Audience.PLAUD_MCP, "https://api.anthropic.com/x")
        for ((a, url) in VALID) refused(a, url.replace("https://", "http://"))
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
            // + list_files/get_file: WINDOWS #35 reshaped-server probe only (deviation WINDOWS #39); still read tools.
            listOf("get_current_user", "list_recordings", "get_recording", "list_folder", "list_files", "get_file", "get_note", "get_transcript"),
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

    private companion object {
        val VALID = listOf(
            Audience.PLAUD_AUTH to "https://mcp.plaud.ai/token",
            Audience.PLAUD_MCP to "https://mcp.plaud.ai/mcp",
            Audience.S3_DOWNLOAD to "https://bucket.s3.amazonaws.com/a.ogg?X-Amz-Signature=x",
            Audience.PROVIDER_TEST to "https://api.deepgram.com/v1/projects",
            Audience.PROVIDER_TEST to "https://api.anthropic.com/v1/models",
            Audience.GOOGLE_AUTH to "https://oauth2.googleapis.com/token",
            Audience.GOOGLE_AUTH to "https://accounts.google.com/o/oauth2/v2/auth",
            Audience.GOOGLE_DRIVE to "https://www.googleapis.com/drive/v3/files",
        )
    }
}
