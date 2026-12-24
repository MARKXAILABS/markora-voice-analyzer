package com.markxailabs.markora.fakes

import com.markxailabs.markora.plaud.PlaudConstants
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fake Plaud MCP server (C-15), modelling only the live server Plaud runs since 2026-12-06 (02-GAP-PLAUD-RESHAPE.md,
 * synthetic values). 02-01: initialize + session id, `get_current_user`. 02-23: `list_files{page, page_size}` replays the
 * live paged reply. 02-22: `get_file` replays the live reply shape with a presigned URL whose query carries
 * `X-Amz-Signature=SENTINEL`. JSON replies only; every call must carry a valid bearer (the static [bearer], or an access
 * token this fake issued whose family is not revoked) and, after initialize, the session id. List items also carry a
 * nested `extra.presigned_url` so a missing strip shows.
 * 02-03: the OAuth side — `/register` (DCR), [approve] (the user consenting in the browser), `/token`
 * (authorization_code with an S256 check; refresh_token with rotation), `/revoke`.
 */
class FakePlaud(
    private val bearer: String? = null,
    private val s3Host: String,
    val userId: String = "u1",
) {
    class Rec(
        val fileId: String,
        val name: String,
        val createdAtMs: Long,
        val durationMs: Long,
        val downloadAvailable: Boolean = true,
    )

    val recordings = mutableListOf<Rec>()
    var pageSize = 100

    /** 02-10: the list's own `total` (absent when null): a value other than the items returned is a MISMATCH. */
    @Volatile var reportedTotal: Int? = null

    /** 02-10: every `list_files` call waits this long first (concurrency probes). */
    @Volatile var listDelayMs = 0L

    /**
     * 02-10: `list_files` answers `isError: true` with this `structuredContent.error.code` and a raw message
     * that carries [SENTINEL_KEY], so any path that shows or logs provider text is caught.
     */
    @Volatile var listToolError: String? = null

    /**
     * WINDOWS #35 fixture: `list_files` answers the live refusal's shape, `isError: true` with ONE text `content`
     * item carrying this text and NO `structuredContent` (the MCP SDK's generic tool-error path).
     */
    @Volatile var listToolErrorText: String? = null

    /** 02-10: every JSON-RPC reply goes out as `text/event-stream`: a comment, a notification, then the reply split over data lines. */
    @Volatile var sse = false

    /** 02-10 drift knob: one field removed from every listed item. */
    @Volatile var dropItemField: String? = null

    /** 02-23: a `list_files` call for this page drops the connection (a sync interrupted mid-list). */
    @Volatile var failListAtPage: Int? = null

    /** 02-23: removes this key from every `list_files` reply (`data`, `page`, `page_size`). */
    @Volatile var dropReplyField: String? = null

    /** 02-23: every `list_files` page serves page 1's items while echoing the requested page (a list that never advances). */
    @Volatile var ignorePage = false

    /** 02-23: replaces one top-level `list_files` reply value (`page`, `page_size`, `data`). */
    @Volatile var replyFieldOverride: Pair<String, JsonElement>? = null

    /** 02-23: replaces one field on every `list_files` item. */
    @Volatile var itemFieldOverride: Pair<String, JsonElement>? = null

    /** 02-23: how `list_files` renders `created_at` and `start_at`. */
    enum class TimeFormat { ISO_Z, ISO_OFFSET, EPOCH_MS, EPOCH_S, NO_ZONE }

    @Volatile var timeFormat = TimeFormat.ISO_Z

    /** 02-23: `created_at` = `start_at` − 60 s (the recording time is then created_at, the earlier one). */
    @Volatile var createdBeforeStart = false

    /** 02-10: `list_files` answers with this many bytes, streamed with no Content-Length ([oversizeDeclared]: with one). */
    @Volatile var oversizeBytes: Int? = null
    @Volatile var oversizeDeclared = false

    /** Bytes of an oversized reply actually produced: the client must stop reading near the cap. */
    val oversizeWritten = java.util.concurrent.atomic.AtomicLong()

    /** 02-22: the unit `get_file` reports `duration` in: `"ms"` (default) or `"s"` (`round(durationMs / 1000)`). */
    @Volatile var durationUnit = "ms"

    /** 02-22: replaces `get_file`'s `duration` value (a number in neither unit, a string, a negative). */
    @Volatile var getFileDuration: JsonElement? = null

    /** 02-22: replaces `get_file`'s `presigned_url` value (`""`, a number). */
    @Volatile var presignedOverride: JsonElement? = null

    /** 02-22: removes this key from every `get_file` reply. */
    @Volatile var getFileDropField: String? = null

    /** 02-22: `get_file` answers with this `id` instead of the requested one. */
    @Volatile var getFileIdOverride: String? = null

    /** `tools/list` names (default: the five live tools of 2026-12-06); null = method not supported. */
    @Volatile var toolNames: List<String>? = RESHAPED_TOOLS
    @Volatile private var session = "sess-7f1c"

    /** The server forgets the session (the MCP spec's expiry): the old id answers 404, `initialize` hands out a new one. */
    fun expireSession() {
        expiredSessions += session
        session = "sess-${expiredSessions.size}"
    }

    /** Every later session is dead on arrival too: a 404 that initialising again does not cure. */
    @Volatile var refuseSessions = false
    private val expiredSessions = CopyOnWriteArrayList<String>()

    /** P5-WR-09: the next `/mcp` requests are answered with these statuses, in order, each with [mcpRetryAfter] as its `Retry-After`. */
    val mcpStatuses = ConcurrentLinkedQueue<Int>()
    @Volatile var mcpRetryAfter: String? = null

    fun presignedUrl(fileId: String) =
        "https://$s3Host/audio/$fileId.ogg?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=3600&X-Amz-Signature=SENTINEL"

    suspend fun handle(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        if (r.method == "POST") when (r.path) {
            "/register" -> return auth.register(this, r)
            "/token" -> return auth.token(this, r)
            "/revoke" -> return auth.revoke(this, r)
        }
        if (r.method != "POST" || r.path != "/mcp") return respond("", HttpStatusCode.NotFound)
        mcpStatuses.poll()?.let { status ->
            return respond("", HttpStatusCode.fromValue(status), mcpRetryAfter?.let { headersOf(HttpHeaders.RetryAfter, it) } ?: headersOf())
        }
        val presented = r.headers[HttpHeaders.Authorization]?.singleOrNull()?.removePrefix("Bearer ")
        if (presented == null || (presented != bearer && !auth.accessValid(presented))) {
            return respond("", HttpStatusCode.Unauthorized)
        }
        auth.events += "mcp-used:$presented"
        val msg = Json.parseToJsonElement(r.body).jsonObject
        val method = msg["method"]!!.jsonPrimitive.content
        val sent = r.headers["Mcp-Session-Id"]?.singleOrNull()
        if (method != "initialize" && (sent in expiredSessions || (refuseSessions && sent != null))) return respond("", HttpStatusCode.NotFound)
        if (method != "initialize" && sent != session) {
            return respond("", HttpStatusCode.BadRequest)
        }
        val id = msg["id"]
        if (id == null) return respond("", HttpStatusCode.Accepted) // notification
        val result: JsonElement = when (method) {
            "initialize" -> buildJsonObject {
                put("protocolVersion", "2025-06-18")
                putJsonObject("capabilities") { }
                putJsonObject("serverInfo") { put("name", "fake-plaud") }
            }
            "tools/list" -> {
                val names = toolNames ?: return respond(
                    """{"jsonrpc":"2.0","id":$id,"error":{"code":-32601,"message":"Method not found"}}""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), "Mcp-Session-Id" to listOf(session)),
                )
                buildJsonObject {
                    put("tools", buildJsonArray {
                        for (n in names) add(buildJsonObject {
                            put("name", n)
                            put("description", "desc $SENTINEL_KEY")
                            put("inputSchema", if (n == "list_files") LIST_INPUT_SCHEMA else buildJsonObject { put("type", "object") })
                        })
                    })
                }
            }
            "tools/call" -> {
                val params = msg["params"]!!.jsonObject
                val called = params["name"]!!.jsonPrimitive.content
                if (called == "list_files") {
                    oversizeBytes?.let { return oversized(it) }
                    if (listDelayMs > 0) delay(listDelayMs)
                    val page = params["arguments"]?.jsonObject?.get("page")?.jsonPrimitive?.int
                    if (page != null && page == failListAtPage) throw IOException("connection reset")
                }
                tool(params)
            }
            else -> return respond("", HttpStatusCode.BadRequest)
        }
        val reply = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        }
        if (sse) {
            val text = reply.toString()
            val cut = text.indexOf(',') + 1 // the reply split across two data lines, joined by the client with "\n"
            val body = ": keep-alive\n" +
                "event: message\ndata: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\",\"params\":{}}\n\n" +
                "event: message\ndata: ${text.substring(0, cut)}\ndata: ${text.substring(cut)}\n\n"
            return respond(
                body,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType to listOf("text/event-stream; charset=utf-8"), "Mcp-Session-Id" to listOf(session)),
            )
        }
        respond(
            reply.toString(),
            HttpStatusCode.OK,
            headersOf(HttpHeaders.ContentType to listOf("application/json"), "Mcp-Session-Id" to listOf(session)),
        )
    }

    private fun tool(params: JsonObject): JsonObject {
        val args = params["arguments"]?.jsonObject ?: JsonObject(emptyMap())
        val sc: JsonObject = when (params["name"]!!.jsonPrimitive.content) {
            "get_current_user" -> buildJsonObject {
                put("id", userId)
                put("region", "ap-southeast-1")
            }
            "list_files" -> {
                listError()?.let { return it }
                val page = args["page"]?.jsonPrimitive?.int ?: 1
                val requested = args["page_size"]?.jsonPrimitive?.int ?: pageSize
                if (requested < 10) return textError(ZOD_TOO_SMALL) // the live Zod refusal: text only, no structuredContent
                val size = minOf(requested, pageSize)
                val served = recordings.drop((if (ignorePage) 0 else page - 1) * size).take(size)
                buildJsonObject {
                    put("data", buildJsonArray { for (rec in served) add(listItem(rec)) })
                    put("page", page)
                    put("page_size", size)
                    put("type", "files")
                    reportedTotal?.let { put("total", it) }
                }.let { reply -> replyFieldOverride?.let { (k, v) -> JsonObject(reply + (k to v)) } ?: reply }
                    .let { reply -> dropReplyField?.let { JsonObject(reply - it) } ?: reply }
            }
            "get_file" -> {
                val fileId = args["file_id"]!!.jsonPrimitive.content
                val rec = recordings.first { it.fileId == fileId }
                buildJsonObject {
                    put("contributed_at", JsonNull)
                    put("created_at", Instant.ofEpochMilli(rec.createdAtMs + rec.durationMs).toString())
                    put("duration", getFileDuration ?: JsonPrimitive(if (durationUnit == "s") Math.round(rec.durationMs / 1000.0) else rec.durationMs))
                    put("id", getFileIdOverride ?: rec.fileId)
                    put("is_team_file", false)
                    put("name", rec.name)
                    put("note_list", JsonArray(emptyList()))
                    put("presigned_url", presignedOverride ?: if (rec.downloadAvailable) JsonPrimitive(presignedUrl(rec.fileId)) else JsonNull)
                    put("serial_number", JsonNull)
                    put("source_list", JsonArray(emptyList()))
                    put("start_at", Instant.ofEpochMilli(rec.createdAtMs).toString())
                }.let { reply -> getFileDropField?.let { JsonObject(reply - it) } ?: reply }
            }
            else -> return buildJsonObject {
                put("isError", true)
                putJsonObject("structuredContent") { putJsonObject("error") { put("code", "UNSUPPORTED") } }
            }
        }
        return buildJsonObject {
            put("content", JsonArray(emptyList()))
            put("structuredContent", sc)
            put("isError", false)
        }
    }

    /** The list tool's error knobs: [listToolErrorText] (text only, no structuredContent) or [listToolError] (a coded error). */
    private fun listError(): JsonObject? {
        listToolErrorText?.let { return textError(it) }
        val code = listToolError ?: return null
        return buildJsonObject {
            put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", "upstream said $SENTINEL_KEY") }) })
            put("isError", true)
            putJsonObject("structuredContent") {
                putJsonObject("error") {
                    put("code", code)
                    put("message", "rejected key $SENTINEL_KEY")
                }
            }
        }
    }

    /** The MCP SDK's generic tool-error path: `isError: true`, ONE text `content` item, NO `structuredContent`. */
    private fun textError(text: String) = buildJsonObject {
        put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
        put("isError", true)
    }

    /**
     * One `list_files` item in the live shape (C-15): `start_at` = [Rec.createdAtMs], `created_at` = start + duration
     * (start − 60 s with [createdBeforeStart]), both in [timeFormat]; `duration` in [durationUnit];
     * `extra.presigned_url` is a strip probe (the live list carries no URL).
     */
    private fun listItem(rec: Rec): JsonObject = buildJsonObject {
        put("contributed_at", JsonNull)
        put("created_at", renderTime(if (createdBeforeStart) rec.createdAtMs - 60_000L else rec.createdAtMs + rec.durationMs))
        put("duration", if (durationUnit == "s") Math.round(rec.durationMs / 1000.0) else rec.durationMs)
        put("id", rec.fileId)
        put("is_team_file", false)
        put("name", rec.name)
        put("serial_number", JsonNull)
        put("start_at", renderTime(rec.createdAtMs))
        putJsonObject("extra") { put("presigned_url", presignedUrl(rec.fileId)) }
    }.let { item -> itemFieldOverride?.let { (k, v) -> JsonObject(item + (k to v)) } ?: item }
        .let { item -> dropItemField?.let { JsonObject(item - it) } ?: item }

    /** A time as a JSON string in [timeFormat]: ISO with Z or +05:30, 13-digit epoch ms, 10-digit epoch s, or a zone-less local time. */
    fun renderTime(ms: Long): String = when (timeFormat) {
        TimeFormat.ISO_Z -> Instant.ofEpochMilli(ms).toString()
        TimeFormat.ISO_OFFSET -> DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofHoursMinutes(5, 30)))
        TimeFormat.EPOCH_MS -> ms.toString()
        TimeFormat.EPOCH_S -> (ms / 1000).toString()
        TimeFormat.NO_ZONE -> DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").format(Instant.ofEpochMilli(ms).atOffset(ZoneOffset.UTC))
    }

    private fun MockRequestHandleScope.oversized(n: Int): HttpResponseData {
        val chunk = ByteArray(64 * 1024) { ' '.code.toByte() }
        if (oversizeDeclared) {
            oversizeWritten.addAndGet(n.toLong())
            return respond(ByteArray(n) { 0x20 }, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.ContentLength to listOf(n.toString())))
        }
        val channel = io.ktor.utils.io.ByteChannel()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                var left = n
                while (left > 0) {
                    val k = minOf(left, chunk.size)
                    channel.writeFully(chunk, 0, k)
                    channel.flush()
                    oversizeWritten.addAndGet(k.toLong())
                    left -= k
                }
            } catch (e: Exception) {
                // the reader gave up: stop producing
            } finally {
                channel.flushAndClose()
            }
        }
        return respond(channel, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }

    /** The OAuth side (02-03); see [FakePlaudAuth]. */
    val auth = FakePlaudAuth()

    /** The user consenting in the browser: validates the authorize URL and returns the callback params. */
    fun approve(authorizeUrl: String): Map<String, String> = auth.approve(authorizeUrl)

    companion object {
        const val HOST = "mcp.plaud.ai"
        const val SENTINEL_KEY = com.markxailabs.markora.privacy.SENTINEL_KEY
        /**
         * The live `list_files` input schema (2026-12-06), with a description carrying [SENTINEL_KEY], a default and a
         * minimum: only names, types, `!` required and enum words log.
         */
        val LIST_INPUT_SCHEMA: JsonObject = Json.parseToJsonElement(
            """{"type":"object","properties":{"date_from":{"type":"string"},"date_to":{"type":"string"},""" +
                """"page":{"type":"integer","minimum":1,"default":1},""" +
                """"page_size":{"type":"integer","minimum":10,"default":20,"description":"page $SENTINEL_KEY"},""" +
                """"query":{"type":"string"},"scan_page":{"type":"integer"}}}""",
        ).jsonObject

        /** The live `list_files` refusal of a page_size below 10 (2026-12-06), replayed with synthetic wording. */
        const val ZOD_TOO_SMALL = "MCP error -32602: Invalid arguments for tool list_files: " +
            "[{\"code\":\"too_small\",\"minimum\":10,\"inclusive\":true,\"path\":[\"page_size\"]}]"

        /** The tool set Plaud's MCP offered on 2026-12-06 (WINDOWS #35, live FACT PLAUD tools). */
        val RESHAPED_TOOLS = listOf("get_current_user", "get_file", "get_note", "get_transcript", "list_files")
    }
}

/**
 * Fake Plaud authorization server (C-15, 02-03). Mirrors the server facts D-02 relies on (D-sync S8):
 * refresh tokens rotate; the immediately previous refresh token is accepted ONCE within
 * [REUSE_WINDOW_MS] and returns the same new pair (a lost response is recoverable); an older or
 * out-of-window refresh token is a replay, and two refreshes of one family in flight together are a
 * race: both revoke the whole family (400 `invalid_grant`). `/revoke` answers 401 because a public client
 * has no secret (Q-1). Every token it mints embeds [SENTINEL_AT]/[SENTINEL_RT], every code
 * `code_SENTINEL_`, so log assertions bite.
 */
class FakePlaudAuth {
    var nowMs: () -> Long = { System.currentTimeMillis() }

    /** Holds a refresh grant open this long, so a second refresh of the same family overlaps it. */
    @Volatile var refreshDelayMs = 0L

    /** The next N successful refresh replies are lost after the server committed them (IOException). */
    @Volatile var dropRefreshResponses = 0

    /** Refresh replies wait for it after the server committed the rotation (a slow reply). */
    @Volatile var holdRefreshReply: CompletableDeferred<Unit>? = null

    /** The next `/token` request is answered with this status (429 carries `Retry-After: 7`). One shot. */
    @Volatile var nextTokenStatus: Int? = null
    @Volatile var accessTtlSec: Long? = 3600

    /** The token reply's `scope` (null = omitted). */
    @Volatile var grantedScope: String? = PlaudConstants.SCOPES

    /** `token-issued:<at>` and `mcp-used:<at>` in order (persist-before-use proof). */
    val events = CopyOnWriteArrayList<String>()

    /** Every token and code this fake minted. */
    val issued = CopyOnWriteArrayList<String>()
    val clients = ConcurrentHashMap<String, List<String>>()
    @Volatile var replayDetections = 0
    @Volatile var reuseAccepted = 0

    private class Code(val clientId: String, val redirectUri: String, val challenge: String, var used: Boolean = false)

    private class Family(val clientId: String) {
        var revoked = false
        var at = ""
        var rt = ""
        var prevRt: String? = null
        var rotatedAtMs = 0L
        var reuseLeft = 0
        var inFlight = false
    }

    private val lock = Any()
    private val n = AtomicInteger()
    private val codes = ConcurrentHashMap<String, Code>()
    private val families = CopyOnWriteArrayList<Family>()
    private val expired = ConcurrentHashMap.newKeySet<String>()
    private val json = ContentType.Application.Json.toString()

    fun accessValid(token: String): Boolean = token !in expired && families.any { !it.revoked && it.at == token }

    /** The access token stops working (the server-side expiry the client only learns from a 401). */
    fun expireAccess(token: String) {
        expired += token
    }

    fun revokeAllFamilies() = synchronized(lock) { families.forEach { it.revoked = true } }

    fun register(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        val doc = Json.parseToJsonElement(r.body).jsonObject
        if (doc["token_endpoint_auth_method"]?.jsonPrimitive?.content != "none") return oauthError("invalid_client_metadata")
        val redirects = doc["redirect_uris"]!!.jsonArray.map { it.jsonPrimitive.content }
        val id = "client-${n.incrementAndGet()}"
        clients[id] = redirects
        respond(
            buildJsonObject {
                put("client_id", id)
                put("token_endpoint_auth_method", "none")
                put("redirect_uris", doc["redirect_uris"]!!)
            }.toString(),
            HttpStatusCode.Created,
            headersOf(HttpHeaders.ContentType, json),
        )
    }

    fun approve(authorizeUrl: String): Map<String, String> {
        val u = Url(authorizeUrl)
        check(u.protocol.name == "https" && u.host == FakePlaud.HOST && u.encodedPath == "/authorize") { "authorize endpoint" }
        val p = u.parameters
        val clientId = p["client_id"]!!
        val redirect = p["redirect_uri"]!!
        check(p["response_type"] == "code") { "response_type" }
        check(clients[clientId]?.contains(redirect) == true) { "redirect_uri not registered for this client" }
        check(p["code_challenge_method"] == "S256") { "code_challenge_method" }
        check(p["scope"] == PlaudConstants.SCOPES) { "scope" }
        check(p["resource"] == PlaudConstants.RESOURCE) { "resource" }
        val code = "code_SENTINEL_${n.incrementAndGet()}"
        codes[code] = Code(clientId, redirect, p["code_challenge"]!!)
        issued += code
        return mapOf("code" to code, "state" to p["state"]!!)
    }

    suspend fun token(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        nextTokenStatus?.let { status ->
            nextTokenStatus = null
            return respond(
                """{"error":"temporarily_unavailable"}""",
                HttpStatusCode.fromValue(status),
                headersOf(HttpHeaders.ContentType to listOf(json), HttpHeaders.RetryAfter to listOf("7")),
            )
        }
        val f = parseQueryString(r.body)
        when (f["grant_type"]) {
            "authorization_code" -> codeGrant(f)
            "refresh_token" -> refreshGrant(f)
            else -> oauthError("unsupported_grant_type")
        }
    }

    private fun MockRequestHandleScope.codeGrant(f: Parameters): HttpResponseData {
        val code = codes[f["code"]] ?: return oauthError("invalid_grant")
        val fam = synchronized(lock) {
            if (code.used) return oauthError("invalid_grant")
            code.used = true
            if (f["client_id"] != code.clientId || f["redirect_uri"] != code.redirectUri) return oauthError("invalid_grant")
            if (!clients.containsKey(code.clientId)) return oauthError("invalid_client") // dropped since the browser step
            if (f["resource"] != PlaudConstants.RESOURCE) return oauthError("invalid_target")
            if (s256(f["code_verifier"].orEmpty()) != code.challenge) return oauthError("invalid_grant")
            Family(code.clientId).also { mint(it); families += it }
        }
        return tokens(fam)
    }

    private suspend fun MockRequestHandleScope.refreshGrant(f: Parameters): HttpResponseData {
        val rt = f["refresh_token"] ?: return oauthError("invalid_request")
        val fam = families.firstOrNull { it.rt == rt || it.prevRt == rt } ?: return oauthError("invalid_grant")
        if (!clients.containsKey(fam.clientId)) return oauthError("invalid_client") // Plaud dropped the registration (P3-WR-05)
        if (f["client_id"] != fam.clientId) return oauthError("invalid_grant")
        if (f["resource"] != PlaudConstants.RESOURCE) return oauthError("invalid_target")
        synchronized(lock) {
            if (fam.revoked) return oauthError("invalid_grant")
            if (rt == fam.prevRt) {
                if (nowMs() - fam.rotatedAtMs <= REUSE_WINDOW_MS && fam.reuseLeft > 0) {
                    fam.reuseLeft--
                    reuseAccepted++
                    return deliver(fam)
                }
                fam.revoked = true // replay of a superseded token: the whole family dies
                replayDetections++
                return oauthError("invalid_grant")
            }
            if (fam.inFlight) {
                fam.revoked = true // two refreshes racing to commit: the whole family dies
                replayDetections++
                return oauthError("invalid_grant")
            }
            fam.inFlight = true
        }
        if (refreshDelayMs > 0) delay(refreshDelayMs)
        synchronized(lock) {
            fam.inFlight = false
            if (fam.revoked) return oauthError("invalid_grant")
            fam.prevRt = fam.rt
            fam.rotatedAtMs = nowMs()
            fam.reuseLeft = 1
            mint(fam)
        }
        holdRefreshReply?.await()
        return deliver(fam)
    }

    private fun MockRequestHandleScope.deliver(fam: Family): HttpResponseData {
        if (dropRefreshResponses > 0) {
            dropRefreshResponses--
            throw IOException("connection reset") // committed on the server; the client never sees the reply
        }
        return tokens(fam)
    }

    fun revoke(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData =
        scope.respond("""{"error":"invalid_client"}""", HttpStatusCode.Unauthorized, headersOf(HttpHeaders.ContentType, json))

    private fun mint(fam: Family) {
        val i = n.incrementAndGet()
        fam.at = "$SENTINEL_AT-$i"
        fam.rt = "$SENTINEL_RT-$i"
        issued += fam.at
        issued += fam.rt
        events += "token-issued:${fam.at}"
    }

    private fun MockRequestHandleScope.tokens(fam: Family): HttpResponseData = respond(
        buildJsonObject {
            put("access_token", fam.at)
            put("token_type", "Bearer")
            accessTtlSec?.let { put("expires_in", it) }
            put("refresh_token", fam.rt)
            grantedScope?.let { put("scope", it) }
        }.toString(),
        HttpStatusCode.OK,
        headersOf(HttpHeaders.ContentType, json),
    )

    private fun MockRequestHandleScope.oauthError(code: String): HttpResponseData =
        respond("""{"error":"$code"}""", HttpStatusCode.BadRequest, headersOf(HttpHeaders.ContentType, json))

    companion object {
        const val REUSE_WINDOW_MS = 5_000L

        // The same literals as JT/privacy/Sentinels.kt (C-08, arrives in 02-07); switch to those constants then.
        const val SENTINEL_RT = "rt_SENTINEL_9f3c" // pragma: allowlist secret gitleaks:allow (synthetic sentinel)
        const val SENTINEL_AT = "at_SENTINEL_51aa" // pragma: allowlist secret gitleaks:allow (synthetic sentinel)

        fun s256(verifier: String): String = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
    }
}
