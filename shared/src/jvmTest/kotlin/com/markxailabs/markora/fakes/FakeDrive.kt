package com.markxailabs.markora.fakes

import com.markxailabs.markora.drive.DRIVE_FILE_SCOPE
import com.markxailabs.markora.plaud.PlaudOAuth
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fake Google (C-15, 02-15). `accounts.google.com` is never fetched: [approve] plays the consent page and the
 * Picker for `FakeAuthBrowser`, binding a one-use code to the PKCE challenge and redirect. `oauth2.googleapis.com`
 * `/token` (code + refresh; Google-style: a refresh reply carries no new refresh token) and `/revoke`.
 * `www.googleapis.com/drive/v3/files`: list (`q` by name+folder mime, or `'<id>' in parents`; paging through
 * `pageToken`), get (metadata or `alt=media`) and create; every Drive call needs a live bearer. Knobs:
 * [grantedScope] (what the token reply says was granted), [refreshError] (an RFC 6749 error for refreshes),
 * [pageSize] (caps the page), [pickedIds] (the Picker's `picked_file_ids`), [tokenDelayMs] (widens races),
 * [issueAccess]/[issueRefresh] (token values, e.g. sentinels), [mediaFailures] (one-shot 500s on media). [events] records `token:<grant>` and `revoke`.
 */
class FakeDrive(
    val clientId: String = "fake-client.apps.googleusercontent.com",
    val clientSecret: String = "fake-desktop-client-value", // pragma: allowlist secret gitleaks:allow
) {
    /**
     * [listedMd5] and [listedSize] override the `md5Checksum` and `size` Drive reports (a corrupted or swapped file, 02-17).
     * [createdTime] is sent as it stands, and only to a request that asks for it.
     */
    class FakeFile(
        val id: String,
        val name: String,
        val mimeType: String,
        val parents: List<String>,
        val bytes: ByteArray?,
        val listedMd5: String? = null,
        val listedSize: Int? = null,
        val createdTime: String? = null,
    ) {
        val md5: String? get() = listedMd5 ?: bytes?.let { MessageDigest.getInstance("MD5").digest(it).toHexString() }
    }

    private class Pending(val challenge: String, val redirect: String)

    @Volatile var grantedScope: String = DRIVE_FILE_SCOPE
    @Volatile var refreshError: String? = null
    @Volatile var pageSize: Int? = null
    @Volatile var pickedIds: List<String> = emptyList()
    @Volatile var tokenDelayMs = 0L
    @Volatile var accessTtlSec = 3600L

    /** Media (`alt=media`) requests left to fail with a 500 before serving again (02-17 network fault). */
    val mediaFailures = AtomicInteger()

    /** P5-WR-10, one-shot: the next media body breaks (the connection is reset) after N bytes. */
    @Volatile var mediaBreakAt: Int? = null

    /** P5-WR-10, one-shot: the next media body just ends after N bytes, although its headers declare the whole size. */
    @Volatile var mediaCutAt: Int? = null

    /** P5-WR-10: media requests wait for it before their first byte (an app killed while it fetches). */
    @Volatile var mediaHold: CompletableDeferred<Unit>? = null

    /** P5-WR-10: metadata requests left to fail with a 500 before serving again. */
    val metaFailures = AtomicInteger()
    var issueAccess: (Int) -> String = { "at_drive_$it" }
    var issueRefresh: (Int) -> String = { "rt_drive_$it" }

    val files = ConcurrentHashMap<String, FakeFile>()
    val events = CopyOnWriteArrayList<String>()
    val revoked = CopyOnWriteArrayList<String>()
    private val codes = ConcurrentHashMap<String, Pending>()
    private val liveAccess = ConcurrentHashMap.newKeySet<String>()
    private val liveRefresh = ConcurrentHashMap.newKeySet<String>()
    private val seq = AtomicInteger()

    fun addFile(
        id: String,
        name: String,
        parents: List<String>,
        bytes: ByteArray?,
        mimeType: String = "audio/mpeg",
        listedMd5: String? = null,
        listedSize: Int? = null,
        createdTime: String? = null,
    ): FakeFile = FakeFile(id, name, mimeType, parents, bytes, listedMd5, listedSize, createdTime).also { files[id] = it }

    /** Google's consent page (and the Picker when `trigger_onepick=true`): returns the redirect's query. */
    fun approve(authorizeUrl: String): Map<String, String> {
        val u = Url(authorizeUrl)
        check(u.host == ACCOUNTS_HOST && u.encodedPath == "/o/oauth2/v2/auth") { "unexpected authorize endpoint" }
        val p = u.parameters
        check(p["client_id"] == clientId && p["response_type"] == "code" && p["code_challenge_method"] == "S256")
        val code = "code_drive_${seq.incrementAndGet()}"
        codes[code] = Pending(p["code_challenge"]!!, p["redirect_uri"]!!)
        val out = mutableMapOf("state" to p["state"].orEmpty(), "code" to code, "scope" to grantedScope)
        if (p["trigger_onepick"] == "true") out["picked_file_ids"] = pickedIds.joinToString(",")
        return out
    }

    suspend fun handle(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        when (r.host) {
            AUTH_HOST -> when (r.path) {
                "/token" -> token(r)
                "/revoke" -> {
                    val t = parseQueryString(r.body)["token"].orEmpty()
                    events += "revoke"
                    revoked += t
                    liveRefresh.remove(t)
                    respond("", HttpStatusCode.OK)
                }
                else -> respond("", HttpStatusCode.NotFound)
            }
            API_HOST -> api(r)
            else -> respond("", HttpStatusCode.NotFound)
        }
    }

    private suspend fun MockRequestHandleScope.token(r: FakeNet.Request): HttpResponseData {
        if (tokenDelayMs > 0) delay(tokenDelayMs)
        val f = parseQueryString(r.body)
        val grant = f["grant_type"].orEmpty()
        events += "token:$grant"
        if (r.method != "POST" || f["client_id"] != clientId || f["client_secret"] != clientSecret) return error("invalid_client", 401)
        return when (grant) {
            "authorization_code" -> {
                val pending = codes.remove(f["code"].orEmpty()) ?: return error("invalid_grant")
                if (f["redirect_uri"] != pending.redirect) return error("invalid_grant")
                if (PlaudOAuth.s256(f["code_verifier"].orEmpty()) != pending.challenge) return error("invalid_grant")
                val n = seq.incrementAndGet()
                val at = issueAccess(n).also { liveAccess += it }
                val rt = issueRefresh(n).also { liveRefresh += it }
                json(tokenJson(at, rt))
            }
            "refresh_token" -> {
                refreshError?.let { return error(it) }
                if (f["refresh_token"] !in liveRefresh) return error("invalid_grant")
                val at = issueAccess(seq.incrementAndGet()).also { liveAccess += it }
                json(tokenJson(at, null))
            }
            else -> error("unsupported_grant_type")
        }
    }

    private fun tokenJson(at: String, rt: String?) = buildJsonObject {
        put("access_token", at)
        put("expires_in", accessTtlSec)
        if (rt != null) put("refresh_token", rt)
        put("scope", grantedScope)
        put("token_type", "Bearer")
    }.toString()

    private suspend fun MockRequestHandleScope.api(r: FakeNet.Request): HttpResponseData {
        val auth = r.headers.entries.firstOrNull { it.key.equals(HttpHeaders.Authorization, true) }?.value?.singleOrNull()
        if (auth == null || auth.removePrefix("Bearer ") !in liveAccess) return respond("", HttpStatusCode.Unauthorized)
        val q = parseQueryString(r.query)
        return when {
            r.method == "GET" && r.path == FILES_PATH -> list(q)
            r.method == "POST" && r.path == FILES_PATH -> {
                val body = PlaudOAuth.json.parseToJsonElement(r.body) as JsonObject
                fun s(k: String) = (body[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val f = addFile("fold${seq.incrementAndGet()}", s("name"), listOf("root"), null, s("mimeType"))
                json(meta(f, q).toString())
            }
            r.method == "GET" && r.path.startsWith("$FILES_PATH/") -> {
                val f = files[r.path.removePrefix("$FILES_PATH/")] ?: return respond("", HttpStatusCode.NotFound)
                if (q["alt"] == "media") {
                    if (mediaFailures.getAndUpdate { maxOf(0, it - 1) } > 0) return respond("", HttpStatusCode.InternalServerError)
                    val bytes = f.bytes ?: return respond("", HttpStatusCode.Forbidden)
                    mediaHold?.await()
                    val body = mediaBreakAt?.let { at -> brokenBody(bytes, at) { true } } ?: ByteReadChannel(bytes.copyOf(mediaCutAt ?: bytes.size))
                    mediaBreakAt = null
                    mediaCutAt = null
                    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, bytes.size.toString()))
                } else {
                    if (metaFailures.getAndUpdate { maxOf(0, it - 1) } > 0) return respond("", HttpStatusCode.InternalServerError)
                    json(meta(f, q).toString())
                }
            }
            else -> respond("", HttpStatusCode.MethodNotAllowed)
        }
    }

    private fun MockRequestHandleScope.list(q: io.ktor.http.Parameters): HttpResponseData {
        val query = q["q"].orEmpty()
        val byParent = PARENT_Q.matchEntire(query)?.groupValues?.get(1)
        val byName = NAME_Q.matchEntire(query)
        val all = files.values.sortedBy { it.id }.filter { f ->
            when {
                byParent != null -> byParent in f.parents
                byName != null -> f.name == byName.groupValues[1].replace("\\'", "'") && f.mimeType == byName.groupValues[2]
                else -> true
            }
        }
        val size = minOf(q["pageSize"]?.toIntOrNull() ?: 100, pageSize ?: Int.MAX_VALUE)
        val from = q["pageToken"]?.toInt() ?: 0
        val page = all.drop(from).take(size)
        val next = (from + size).takeIf { it < all.size }
        return json(
            buildJsonObject {
                put("files", buildJsonArray { page.forEach { add(meta(it, q)) } })
                if (next != null) put("nextPageToken", next.toString())
            }.toString(),
        )
    }

    private fun meta(f: FakeFile, q: io.ktor.http.Parameters) = buildJsonObject {
        f.createdTime?.takeIf { "createdTime" in q["fields"].orEmpty() }?.let { put("createdTime", it) }
        put("id", f.id)
        put("name", f.name)
        put("mimeType", f.mimeType)
        f.md5?.let { put("md5Checksum", it) }
        f.bytes?.let { put("size", (f.listedSize ?: it.size).toString()) }
    }

    private fun MockRequestHandleScope.json(text: String, status: Int = 200) =
        respond(text, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.error(code: String, status: Int = 400) = json("""{"error":"$code"}""", status)

    companion object {
        const val ACCOUNTS_HOST = "accounts.google.com"
        const val AUTH_HOST = "oauth2.googleapis.com"
        const val API_HOST = "www.googleapis.com"
        const val FILES_PATH = "/drive/v3/files"
        private val PARENT_Q = Regex("""'([A-Za-z0-9_-]+)' in parents and trashed = false""")
        private val NAME_Q = Regex("""name = '((?:[^'\\]|\\.)*)' and mimeType = '([^']+)' and trashed = false""")
    }
}
