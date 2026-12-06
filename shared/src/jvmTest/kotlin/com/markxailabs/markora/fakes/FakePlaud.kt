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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fake Plaud MCP server (C-15). 02-01: initialize + session id, `get_current_user`, paged
 * `list_recordings` with `schema_version`/`coverage`/`sources`, `get_recording` with a presigned URL whose
 * query carries `X-Amz-Signature=SENTINEL`. JSON replies only; every call must carry a valid bearer (the
 * static [bearer], or an access token this fake issued whose family is not revoked) and, after
 * initialize, the session id. List items also carry a nested `download_url` so a missing strip shows.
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

    /** 02-10: every `list_recordings` call waits this long first (concurrency probes). */
    @Volatile var listDelayMs = 0L

    /** 02-10: a `list_recordings` call for this cursor drops the connection (a sync interrupted mid-list). */
    @Volatile var failListAtCursor: String? = null

    /**
     * 02-10: `list_recordings` answers `isError: true` with this `structuredContent.error.code` and a raw message
     * that carries [SENTINEL_KEY], so any path that shows or logs provider text is caught.
     */
    @Volatile var listToolError: String? = null

    /**
     * WINDOWS #35 fixture: `list_recordings` answers the live refusal's shape, `isError: true` with ONE text `content`
     * item carrying this text and NO `structuredContent` (the MCP SDK's generic tool-error path).
     */
    @Volatile var listToolErrorText: String? = null

    /** 02-10: every JSON-RPC reply goes out as `text/event-stream`: a comment, a notification, then the reply split over data lines. */
    @Volatile var sse = false

    /** 02-10 drift knobs: the `schema_version` sent, and one field removed from every listed item. */
    @Volatile var schemaVersion = "1"
    @Volatile var dropItemField: String? = null

    /** 02-10: `list_recordings` answers with this many bytes, streamed with no Content-Length ([oversizeDeclared]: with one). */
    @Volatile var oversizeBytes: Int? = null
    @Volatile var oversizeDeclared = false

    /** Bytes of an oversized reply actually produced: the client must stop reading near the cap. */
    val oversizeWritten = java.util.concurrent.atomic.AtomicLong()

    /** 02-10: Plaud folders for `list_folder` (top level: folders and unfiled files; a folder's children: its files). */
    class Folder(val id: String, val name: String, val fileIds: List<String>)
    val folders = mutableListOf<Folder>()

    /** 02-10: `list_folder` answers `isError: true` with this code. */
    @Volatile var folderToolError: String? = null

    /** list_files refuses any call carrying `page` with a multi-line text error (the live 2026-12-06 refusal). */
    @Volatile var listFilesRefusesPage = false

    /** list_files / get_file reply text: a JSON document (true) or free text (false). */
    @Volatile var filesAsJson = true

    private fun textReply(text: String) = buildJsonObject {
        put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
    }

    /** `tools/list` names (default: the live list phase 1 saw, G1-ingest 2026-12-02); null = method not supported. */
    @Volatile var toolNames: List<String>? = PHASE1_TOOLS
    private val session = "sess-7f1c"

    fun presignedUrl(fileId: String) =
        "https://$s3Host/audio/$fileId.ogg?X-Amz-Algorithm=AWS4-HMAC-SHA256&X-Amz-Expires=3600&X-Amz-Signature=SENTINEL"

    suspend fun handle(scope: MockRequestHandleScope, r: FakeNet.Request): HttpResponseData = with(scope) {
        if (r.method == "POST") when (r.path) {
            "/register" -> return auth.register(this, r)
            "/token" -> return auth.token(this, r)
            "/revoke" -> return auth.revoke(this, r)
        }
        if (r.method != "POST" || r.path != "/mcp") return respond("", HttpStatusCode.NotFound)
        val presented = r.headers[HttpHeaders.Authorization]?.singleOrNull()?.removePrefix("Bearer ")
        if (presented == null || (presented != bearer && !auth.accessValid(presented))) {
            return respond("", HttpStatusCode.Unauthorized)
        }
        auth.events += "mcp-used:$presented"
        val msg = Json.parseToJsonElement(r.body).jsonObject
        val method = msg["method"]!!.jsonPrimitive.content
        if (method != "initialize" && r.headers["Mcp-Session-Id"]?.singleOrNull() != session) {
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
                            put("inputSchema", if (n == "list_recordings") LIST_INPUT_SCHEMA else buildJsonObject { put("type", "object") })
                            if (n == "list_recordings") put("outputSchema", LIST_OUTPUT_SCHEMA)
                        })
                    })
                }
            }
            "tools/call" -> {
                val params = msg["params"]!!.jsonObject
                if (params["name"]!!.jsonPrimitive.content == "list_recordings") {
                    oversizeBytes?.let { return oversized(it) }
                    if (listDelayMs > 0) delay(listDelayMs)
                    val cursor = params["arguments"]?.jsonObject?.get("cursor")?.jsonPrimitive?.content
                    if (cursor != null && cursor == failListAtCursor) throw IOException("connection reset")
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
            "list_recordings" -> {
                listToolErrorText?.let { text ->
                    return buildJsonObject {
                        put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
                        put("isError", true)
                    }
                }
                listToolError?.let { code ->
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
                val limit = args["limit"]!!.jsonPrimitive.int.coerceAtMost(pageSize)
                val start = args["cursor"]?.jsonPrimitive?.content?.toInt() ?: 0
                val page = recordings.drop(start).take(limit)
                val next = start + page.size
                buildJsonObject {
                    put("schema_version", schemaVersion)
                    put("recordings", buildJsonArray {
                        for (rec in page) add(buildJsonObject {
                            put("file_id", rec.fileId)
                            put("name", rec.name)
                            put("created_at_ms", rec.createdAtMs)
                            put("updated_at_ms", rec.createdAtMs + 1000)
                            put("duration_ms", rec.durationMs)
                            putJsonArray("content_types") { add(JsonPrimitive("AUDIO")); add(JsonPrimitive("SUMMARY")) }
                            putJsonObject("extra") { put("download_url", presignedUrl(rec.fileId)) }
                        }.let { item -> dropItemField?.let { JsonObject(item - it) } ?: item })
                    })
                    if (next < recordings.size) put("next_cursor", next.toString())
                    reportedTotal?.let { put("total", it) }
                    putJsonObject("coverage") { put("complete", next >= recordings.size) }
                    putJsonArray("sources") { add(JsonPrimitive("note")) }
                }
            }
            "list_folder" -> {
                folderToolError?.let { code ->
                    return buildJsonObject {
                        put("isError", true)
                        putJsonObject("structuredContent") { putJsonObject("error") { put("code", code) } }
                    }
                }
                val folderId = args["folder_id"]?.jsonPrimitive?.content
                buildJsonObject {
                    put("items", buildJsonArray {
                        if (folderId == null) {
                            for (f in folders) add(buildJsonObject { put("id", f.id); put("name", f.name); put("type", "folder") })
                            val filed = folders.flatMap { it.fileIds }.toSet()
                            for (r in recordings) if (r.fileId !in filed) add(buildJsonObject { put("file_id", r.fileId); put("type", "file") })
                        } else {
                            for (fileId in folders.first { it.id == folderId }.fileIds) {
                                add(buildJsonObject { put("file_id", fileId); put("type", "file") })
                            }
                        }
                    })
                }
            }
            "get_recording" -> {
                val fileId = args["file_id"]!!.jsonPrimitive.content
                val rec = recordings.first { it.fileId == fileId }
                buildJsonObject {
                    putJsonObject("metadata") {
                        put("file_id", rec.fileId)
                        put("duration_ms", rec.durationMs)
                    }
                    putJsonArray("contents") {
                        add(buildJsonObject { put("content_type", "SUMMARY") })
                        add(buildJsonObject {
                            put("content_type", "AUDIO")
                            put("download_available", rec.downloadAvailable)
                            if (rec.downloadAvailable) put("download_url", presignedUrl(rec.fileId))
                            put("download_expires_at", "2026-12-05T13:00:00Z")
                        })
                    }
                }
            }
            // The reshaped server seen live on 2026-12-06 (WINDOWS #35): text content only, no structuredContent.
            "list_files" -> {
                if (listFilesRefusesPage && "page" in args) return buildJsonObject {
                    put("isError", true)
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", "Invalid arguments for tool list_files:\n  page: unexpected $SENTINEL_KEY\ncontact ops${"@"}example.test ref 12345678")
                        })
                    })
                }
                return textReply(
                    if (filesAsJson) """{"files":[{"file_id":"fid_probe_77","name":"$SENTINEL_KEY title","duration":4000}],"total":1}"""
                    else "Files (2):\nFile ID: fid_probe_77\nTitle: $SENTINEL_KEY title\nFile ID: fid_probe_88\nTitle: Meeting: other\nmore at https://web.example-plaud.test/files/fid_probe_77",
                )
            }
            "get_note" -> return textReply("""{"notes":[{"note_index":0,"title":"$SENTINEL_KEY","markdown":"x"}],"next_cursor":null}""")
            "get_transcript" -> return textReply("""{"segments":[{"speaker":"A","text":"$SENTINEL_KEY","start_ms":1}]}""")
            "get_file" -> return textReply(
                if (filesAsJson) """{"file_id":"${args["file_id"]!!.jsonPrimitive.content}","audio_url":"https://audio.example-s3.test/a/fid_probe_77.ogg?sig=$SENTINEL_KEY"}"""
                else "Audio: https://audio.example-s3.test/a/fid_probe_77.ogg?sig=$SENTINEL_KEY",
            )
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
        /** A JSON Schema with descriptions, a default and an enum: only names, types, `!` required and enum words log. */
        val LIST_INPUT_SCHEMA: JsonObject = Json.parseToJsonElement(
            """{"type":"object","properties":{"limit":{"type":"integer","minimum":1,"maximum":20,"default":20,"description":"page $SENTINEL_KEY"},""" +
                """"cursor":{"type":"string"}},"required":["limit"]}""",
        ).jsonObject
        val LIST_OUTPUT_SCHEMA: JsonObject = Json.parseToJsonElement(
            """{"type":"object","properties":{"schema_version":{"type":"string"},"next_cursor":{"type":["string","null"]},""" +
                """"recordings":{"type":"array","items":{"type":"object","required":["file_id"],"properties":{"file_id":{"type":"string"},""" +
                """"content_types":{"type":"array","items":{"type":"string","enum":["AUDIO","SUMMARY","bad value $SENTINEL_KEY"]}}}}}},""" +
                """"required":["recordings"]}""",
        ).jsonObject

        /** The tool set Plaud's MCP offered on 2026-12-06 (WINDOWS #35, live FACT PLAUD tools). */
        val RESHAPED_TOOLS = listOf("get_current_user", "get_file", "get_note", "get_transcript", "list_files")

        val PHASE1_TOOLS = listOf(
            "batch_read", "get_changes", "get_current_user", "get_file", "get_node", "get_note", "get_recording",
            "get_recording_status", "get_transcript", "get_workflow", "list_files", "list_folder", "list_recordings",
            "read_content", "search_files", "search_recordings",
        )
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
            if (f["resource"] != PlaudConstants.RESOURCE) return oauthError("invalid_target")
            if (s256(f["code_verifier"].orEmpty()) != code.challenge) return oauthError("invalid_grant")
            Family(code.clientId).also { mint(it); families += it }
        }
        return tokens(fam)
    }

    private suspend fun MockRequestHandleScope.refreshGrant(f: Parameters): HttpResponseData {
        val rt = f["refresh_token"] ?: return oauthError("invalid_request")
        val fam = families.firstOrNull { it.rt == rt || it.prevRt == rt } ?: return oauthError("invalid_grant")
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
