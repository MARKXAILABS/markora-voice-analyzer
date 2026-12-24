package com.markxailabs.markora.plaud

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * Hand-written MCP client over streamable HTTP (D-03, C-06): JSON-RPC 2.0 POSTs to `/mcp`, replies in
 * `application/json` or `text/event-stream`, `Mcp-Session-Id` echoed, `MCP-Protocol-Version` after
 * initialize, one retry after a 401 through [PlaudAuth.refreshAfter401]. Initialize runs once per sync
 * (each [account] call, which `syncOnce` makes first), lazily before a job's first call, and when a session expired.
 * A missing required field, an oversized or unparsable reply → ApiChanged:
 * never "0 recordings".
 */
class PlaudMcpClient(private val http: HttpClients, private val auth: PlaudAuth) : PlaudSource {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex() // one MCP call in flight per account
    private var session: String? = null
    private var protocol: String? = null
    private var initialized = false
    private var tools: Set<String>? = null // Plaud's tools/list names; null = not offered, so calls go ungated
    private var nextId = 0L
    private var notReadyShapeLogged = false

    override suspend fun account(): PlaudAccount = mutex.withLock {
        initialize()
        val sc = callTool(PlaudTool.GET_CURRENT_USER, buildJsonObject { })
        parsing(PlaudTool.GET_CURRENT_USER, sc) { PlaudAccount(externalUserId = sc.req("id"), region = sc.opt("region")) }
    }

    /** `list_files{page, page_size}` (C-06): the cursor is our own page number; page 1 when null. */
    override suspend fun listPage(cursor: String?): PlaudPage = mutex.withLock {
        if (!initialized) initialize()
        // Our own token, never a value from Plaud.
        val page = if (cursor == null) 1 else requireNotNull(cursor.toIntOrNull()?.takeIf { it >= 1 }) { "list cursor" }
        val sc = callTool(PlaudTool.LIST_FILES, buildJsonObject {
            put("page", page)
            put("page_size", PlaudConstants.LIST_PAGE_SIZE)
        })
        parsing(PlaudTool.LIST_FILES, sc) { parseFiles(sc, page) }
    }

    /**
     * C-06 `list_files`. Reply: `data` (array of objects, else `data-item`), `page` (equal to the request, else
     * `page-echo`), `page_size` (integer ≥ 1, else `type:page_size`) all required; more items than the echoed
     * page_size → `page-overflow`. Items, in this order: `id` (non-blank string), `name` (key required; null or blank →
     * [UNTITLED]), `created_at` and `start_at` ([timeMs]), `duration` (non-negative integer, never stored until its
     * unit is settled, WINDOWS #41); missing → `missing:`, wrong type → `type:`, unknown time format → `format:`, never a
     * default. The recording time is the earlier of `start_at` and `created_at` (D-10 amendment). The list ends only on
     * a page shorter than the ECHOED page_size (C-07). Page 1 writes the C-01 `time_format` fact BEFORE any check (so a
     * refused format still leaves its signature) and the `page1` counts after a clean parse: signatures and counts only.
     */
    private fun parseFiles(sc: JsonObject, page: Int): PlaudPage {
        if (page == 1) {
            val first = (sc["data"] as? JsonArray)?.firstOrNull() as? JsonObject
            AppLog.fact("PLAUD list_files time_format", "created_at=${rawSignature(first, "created_at")} start_at=${rawSignature(first, "start_at")}")
        }
        val data = sc.present("data") as? JsonArray ?: throw PlaudError.ApiChanged("type:data")
        if ((sc.present("page") as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull != page.toLong()) {
            throw PlaudError.ApiChanged("page-echo")
        }
        val pageSize = (sc.present("page_size") as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?.takeIf { it in 1..Int.MAX_VALUE }?.toInt() ?: throw PlaudError.ApiChanged("type:page_size")
        if (data.size > pageSize) throw PlaudError.ApiChanged("page-overflow")
        var team = 0
        val spans = ArrayList<Triple<Long, Long, Long>>(data.size) // start, created, duration: page-1 counts only
        val items = data.map { el ->
            val o = el as? JsonObject ?: throw PlaudError.ApiChanged("data-item")
            val fileId = (o.present("id") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
                ?: throw PlaudError.ApiChanged("type:id")
            val title = when (val n = o.present("name")) {
                is JsonNull -> UNTITLED
                is JsonPrimitive -> if (n.isString) n.content.ifBlank { UNTITLED } else throw PlaudError.ApiChanged("type:name")
                else -> throw PlaudError.ApiChanged("type:name")
            }
            val created = o.timeMs("created_at")
            val start = o.timeMs("start_at")
            val duration = (o.present("duration") as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 }
                ?: throw PlaudError.ApiChanged("type:duration")
            if ((o["is_team_file"] as? JsonPrimitive)?.booleanOrNull == true) team++
            spans += Triple(start, created, duration)
            PlaudItem(
                fileId = fileId,
                title = title,
                createdAtMs = minOf(start, created),
                updatedAtMs = null,
                durationMs = null,
                contentTypes = emptyList(),
                metaJson = stripDownloadUrls(o).toString(),
            )
        }
        if (page == 1) AppLog.fact("PLAUD list_files page1", page1Counts(spans, team))
        return PlaudPage(
            items = items,
            nextCursor = if (data.size < pageSize) null else (page + 1).toString(),
            meta = PlaudListMeta(null, null, null, sc.optCount("total"), pageSize),
        )
    }

    private fun JsonObject.present(key: String): JsonElement = this[key] ?: throw PlaudError.ApiChanged("missing:$key")

    /**
     * A required time (C-06): a JSON string holding an ISO-8601 instant with `Z` or an offset (fractions allowed), or
     * all digits: 13 = epoch ms, 10 = epoch s. Anything else, a zone-less local time included, is `format:` (never
     * guessed as local or UTC); a non-string is `type:`.
     */
    private fun JsonObject.timeMs(key: String): Long {
        val raw = (present(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw PlaudError.ApiChanged("type:$key")
        if (raw.isNotEmpty() && raw.all { it in '0'..'9' }) {
            return when (raw.length) {
                13 -> raw.toLong()
                10 -> raw.toLong() * 1000
                else -> throw PlaudError.ApiChanged("format:$key")
            }
        }
        return try {
            OffsetDateTime.parse(raw).toInstant().toEpochMilli()
        } catch (e: DateTimeParseException) {
            throw PlaudError.ApiChanged("format:$key")
        } catch (e: ArithmeticException) { // an instant past the epoch-ms range
            throw PlaudError.ApiChanged("format:$key")
        }
    }

    override suspend fun resolveDownload(fileId: String): PlaudDownload = mutex.withLock {
        if (!initialized) initialize()
        val sc = callTool(PlaudTool.GET_FILE, buildJsonObject { put("file_id", fileId) })
        val download = parsing(PlaudTool.GET_FILE, sc) { parseFile(sc, fileId) }
        if (!download.available && !notReadyShapeLogged) { // the first not-ready reply's shape, once per client (C-01)
            notReadyShapeLogged = true
            logShape(PlaudTool.GET_FILE, sc)
        }
        download
    }

    /**
     * C-06 `get_file`: `id` must echo the requested id (bytes are never stored under another recording); `presigned_url`
     * absent → `missing:`, JSON null or `""` → not ready (D-07 WaitRemote), a non-empty string → available, anything else
     * → `type:`; optional `duration` is a non-negative integer (unit unknown, WINDOWS #41). No expiry field: an S3 403
     * re-resolves through `get_file`. `note_list`, `source_list` and the rest are not read in Phase 2.
     */
    private fun parseFile(sc: JsonObject, fileId: String): PlaudDownload {
        if (sc.req("id") != fileId) throw PlaudError.ApiChanged("id-echo")
        val url = when (val p = sc["presigned_url"] ?: throw PlaudError.ApiChanged("missing:presigned_url")) {
            is JsonNull -> ""
            is JsonPrimitive -> p.takeIf { it.isString }?.content ?: throw PlaudError.ApiChanged("type:presigned_url")
            else -> throw PlaudError.ApiChanged("type:presigned_url")
        }
        return PlaudDownload(url, expiresAtMs = null, variant = "AUDIO", available = url.isNotEmpty(), durationRaw = sc.optNonNegative("duration"))
    }

    private suspend fun initialize() {
        session = null
        protocol = null
        initialized = false
        tools = null
        val result = rpc("initialize", buildJsonObject {
            put("protocolVersion", PlaudConstants.MCP_PROTOCOL)
            putJsonObject("capabilities") { }
            putJsonObject("clientInfo") {
                put("name", AppConfig.APP_NAME)
                put("version", "2")
            }
        }) ?: throw PlaudError.ApiChanged("initialize")
        protocol = result.opt("protocolVersion") ?: PlaudConstants.MCP_PROTOCOL
        rpc("notifications/initialized", null, notify = true)
        initialized = true
        tools = listTools()
        AppLog.fact("PLAUD tools", tools?.sorted()?.joinToString(",") ?: "unavailable")
    }

    /**
     * `tools/list` names (WINDOWS #35), every page (at most [MAX_TOOL_PAGES]); names only, never descriptions. A server
     * that refuses the method or answers off-shape gives null (no gating) rather than blocking sync.
     */
    private suspend fun listTools(): Set<String>? = try {
        val names = HashSet<String>()
        var cursor: String? = null
        var pages = 0
        do {
            val result = rpc("tools/list", cursor?.let { c -> buildJsonObject { put("cursor", c) } })
                ?: throw PlaudError.ApiChanged("tools-list")
            val list = result["tools"] as? JsonArray ?: throw PlaudError.ApiChanged("missing:tools")
            for (t in list) {
                val o = t as? JsonObject ?: continue
                val name = o.opt("name")?.takeIf { TOOL_NAME.matches(it) } ?: continue
                names += name
                // WINDOWS #35: each tool's contract as a shape (names, types, `!` required, enum words), never descriptions.
                val out = o["outputSchema"]?.let { schemaShape(it) } ?: "none"
                AppLog.fact("PLAUD tool $name", "in=${schemaShape(o["inputSchema"])} out=$out".take(SCHEMA_LINE_MAX))
            }
            cursor = result.opt("nextCursor")?.takeIf { it.isNotEmpty() }
        } while (cursor != null && ++pages < MAX_TOOL_PAGES)
        names
    } catch (e: PlaudError.ApiChanged) {
        null
    }

    /**
     * `tools/call`; returns `structuredContent`. `isError` maps RATE_LIMITED → RateLimited, else ApiChanged
     * `tool-error-<code>`: `nocode` when the reply has no `structuredContent.error.code` (the MCP SDK's generic
     * text-only path, WINDOWS #35), `unknown` when the code is malformed. The reply's text is logged redacted.
     */
    private suspend fun callTool(tool: PlaudTool, args: JsonObject): JsonObject {
        val result = callToolRaw(tool, args)
        val sc = result["structuredContent"] as? JsonObject
        if ((result["isError"] as? JsonPrimitive)?.booleanOrNull == true) {
            val raw = (sc?.get("error") as? JsonObject)?.opt("code")
            val code = if (raw == null) "nocode" else raw.takeIf { CODE.matches(it) } ?: "unknown"
            if (code == "RATE_LIMITED") throw PlaudError.RateLimited(null)
            logShape(tool, result)
            val text = (result["content"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.takeIf { o -> o.opt("type") == "text" }?.opt("text") }
            AppLog.fact("PLAUD ${tool.wireName} error_text", redactToolText(text.joinToString(" ")))
            throw PlaudError.ApiChanged("tool-error-$code")
        }
        return sc ?: run {
            logShape(tool, result)
            throw PlaudError.ApiChanged("missing:structuredContent")
        }
    }

    /**
     * One [callOnce]. A 404 to a request that carried a session id means the server has dropped that session (MCP
     * streamable HTTP): a new one is started and the call repeated, once.
     */
    private suspend fun callToolRaw(tool: PlaudTool, args: JsonObject): JsonObject = try {
        callOnce(tool, args)
    } catch (e: PlaudError.ApiChanged) {
        if (e.code != "http-404" || session == null) throw e
        AppLog.event("plaud.mcp", "session" to "EXPIRED")
        initialize()
        callOnce(tool, args)
    }

    /** One gated `tools/call`, the whole `result` (content, isError, structuredContent) unparsed. */
    private suspend fun callOnce(tool: PlaudTool, args: JsonObject): JsonObject {
        tools?.let { if (tool.wireName !in it) throw PlaudError.ToolMissing(tool.wireName) }
        return rpc("tools/call", buildJsonObject {
            put("name", tool.wireName)
            put("arguments", args)
        }) ?: throw PlaudError.ApiChanged("tools-call")
    }

    /** A reply a check refused: log its [shape] once (WINDOWS #35) so live drift can be replayed as a fixture. */
    private inline fun <T> parsing(tool: PlaudTool, sc: JsonObject, block: () -> T): T = try {
        block()
    } catch (e: PlaudError.ApiChanged) {
        logShape(tool, sc)
        throw e
    }

    private fun logShape(tool: PlaudTool, el: JsonElement) = AppLog.fact("PLAUD ${tool.wireName} shape", shape(el))

    /** One JSON-RPC exchange; null for a notification. */
    private suspend fun rpc(method: String, params: JsonObject?, notify: Boolean = false): JsonObject? {
        val id = if (notify) null else ++nextId
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            if (id != null) put("id", id)
            put("method", method)
            if (params != null) put("params", params)
        }.toString()
        var token = auth.bearer()
        var reply = post(body, token)
        if (reply.status == HttpStatusCode.Unauthorized.value) {
            token = auth.refreshAfter401(token)
            reply = post(body, token)
            if (reply.status == HttpStatusCode.Unauthorized.value) {
                auth.refusedAfterRefresh(token)
                throw PlaudError.NeedsReconnect()
            }
        }
        when {
            reply.status == HttpStatusCode.TooManyRequests.value -> throw PlaudError.RateLimited(reply.retryAfterMs)
            reply.status >= 500 -> throw PlaudError.Network()
            reply.status !in 200..299 -> throw PlaudError.ApiChanged("http-${reply.status}")
        }
        reply.session?.let { session = it }
        if (id == null) return null
        return try {
            parseReply(reply.contentType, reply.body.decodeToString(), id)
        } catch (e: SerializationException) {
            throw PlaudError.ApiChanged("parse")
        } catch (e: IllegalArgumentException) {
            throw PlaudError.ApiChanged("parse")
        }
    }

    private class Reply(val status: Int, val contentType: String, val session: String?, val retryAfterMs: Long?, val body: ByteArray)

    private suspend fun post(body: String, token: String): Reply = try {
        http.client(Audience.PLAUD_MCP).preparePost(PlaudConstants.BASE + PlaudConstants.PATH_MCP) {
            header(HttpHeaders.Accept, "application/json, text/event-stream")
            header(HttpHeaders.Authorization, "Bearer $token")
            protocol?.let { header("MCP-Protocol-Version", it) }
            session?.let { header("Mcp-Session-Id", it) }
            setBody(TextContent(body, ContentType.Application.Json))
        }.execute { resp ->
            // T-02-10-3: a declared length over the cap fails before reading; otherwise at most cap + 1 bytes are read.
            val declared = resp.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (declared != null && declared > PlaudConstants.JSON_CAP_BYTES) throw PlaudError.ApiChanged("reply-too-large")
            val bytes = resp.bodyAsChannel().readRemaining(PlaudConstants.JSON_CAP_BYTES + 1L).readByteArray()
            if (bytes.size > PlaudConstants.JSON_CAP_BYTES) throw PlaudError.ApiChanged("reply-too-large")
            Reply(
                status = resp.status.value,
                contentType = resp.headers[HttpHeaders.ContentType].orEmpty(),
                session = resp.headers["Mcp-Session-Id"],
                retryAfterMs = resp.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.times(1000),
                body = bytes,
            )
        }
    } catch (e: IOException) {
        throw PlaudError.Network()
    }

    /** Port of probe.py `parse_mcp_reply`: SSE `data:` lines framed by blank lines, or one JSON document. */
    private fun parseReply(contentType: String, body: String, id: Long): JsonObject {
        val messages: List<JsonElement> =
            if (contentType.substringBefore(';').trim().equals("text/event-stream", ignoreCase = true)) {
                val out = ArrayList<JsonElement>()
                val data = ArrayList<String>()
                for (line in body.lines() + "") {
                    if (line.startsWith("data:")) {
                        data += if (line.getOrNull(5) == ' ') line.substring(6) else line.substring(5)
                    } else if (line.isBlank() && data.isNotEmpty()) {
                        out += json.parseToJsonElement(data.joinToString("\n"))
                        data.clear()
                    }
                }
                out
            } else {
                when (val doc = json.parseToJsonElement(body)) {
                    is JsonArray -> doc
                    else -> listOf(doc)
                }
            }
        for (m in messages) {
            val o = m as? JsonObject ?: continue
            if ((o["id"] as? JsonPrimitive)?.longOrNull != id) continue
            if (o["error"] != null && o["error"] !is JsonNull) throw PlaudError.ApiChanged("rpc-error")
            return o["result"] as? JsonObject ?: throw PlaudError.ApiChanged("missing:result")
        }
        throw PlaudError.ApiChanged("no-response")
    }

    internal companion object {
        const val UNTITLED = "Untitled recording"
        val CODE = Regex("[A-Z0-9_]{1,40}")
        val TOOL_NAME = Regex("[a-z][a-z0-9_]{0,63}")
        const val MAX_TOOL_PAGES = 10
        const val SCHEMA_LINE_MAX = 4000

        private val PROP = Regex("[A-Za-z_$][A-Za-z0-9_$-]{0,63}")
        private val ENUM_WORD = Regex("[A-Za-z0-9_.:-]{1,40}")

        /**
         * A JSON Schema's shape (WINDOWS #35): `{name!:type,...}` with `!` for required, `[item]` for arrays, `a|b` for a
         * type list or anyOf/oneOf, `type(A|B)` for enum words (anything else in an enum prints `?`). Descriptions,
         * defaults, examples and bounds are never read.
         */
        fun schemaShape(el: JsonElement?, depth: Int = 0): String {
            val o = el as? JsonObject ?: return "?"
            if (depth > 8) return "..."
            (o["anyOf"] ?: o["oneOf"])?.let { alts -> return (alts as? JsonArray).orEmpty().joinToString("|") { schemaShape(it, depth + 1) } }
            if (o["\$ref"] != null) return "ref"
            val type = when (val t = o["type"]) {
                is JsonArray -> t.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString("|")
                is JsonPrimitive -> t.contentOrNull
                else -> null
            } ?: if (o["properties"] != null) "object" else "any"
            (o["enum"] as? JsonArray)?.let { e ->
                return "$type(" + e.take(30).joinToString("|") { (it as? JsonPrimitive)?.contentOrNull?.takeIf(ENUM_WORD::matches) ?: "?" } + ")"
            }
            return when (type) {
                "object" -> {
                    val required = (o["required"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
                    (o["properties"] as? JsonObject).orEmpty().entries.sortedBy { it.key }.joinToString(",", "{", "}") { (k, v) ->
                        (if (PROP.matches(k)) k else "?") + (if (k in required) "!" else "") + ":" + schemaShape(v, depth + 1)
                    }
                }
                "array" -> "[" + schemaShape(o["items"], depth + 1) + "]"
                else -> type
            }
        }

        // ponytail: camelCase prints (`isError`); no digits allowed, so an id used as a map key prints `?`, and so does
        // a real digit-bearing field name.
        val KEY = Regex("[a-z][a-zA-Z_]{0,39}")

        private val WS = Regex("\\s+")
        private val REDACTIONS = listOf(
            Regex("[A-Za-z][A-Za-z0-9+.-]*://\\S+") to "<url>",
            Regex("[^\\s@]+@[^\\s@]+") to "<email>",
            Regex("[A-Za-z0-9_-]{16,}") to "<id>",
            Regex("\\d{4,}") to "<n>",
        )

        /**
         * The one C-08 exception (WINDOWS #35): an `isError` reply's text, for the log. Collapsed to one line, then URLs,
         * e-mails, 16+-char id-like tokens and 4+-digit runs replaced, and only THEN cut to 200 chars (a cut first could
         * leave part of an id). The client never puts a title into a tool call; a title Plaud's own message quoted would
         * not be caught (no generic rule can tell one), so this stays a local stderr diagnostic, never persisted.
         */
        fun redactToolText(s: String): String {
            val flat = s.replace(WS, " ").trim()
            return REDACTIONS.fold(flat) { acc, (re, mark) -> acc.replace(re, mark) }.take(200)
        }

        /**
         * A reply's SHAPE (C-08): sorted field names and value types only (`str`, `int`, `num`, `bool`, `null`);
         * an array prints its size and its first element's shape. No value is ever read into the string.
         */
        fun shape(el: JsonElement?, depth: Int = 0): String = when {
            el == null || el is JsonNull -> "null"
            depth > 6 -> "..."
            el is JsonObject -> el.entries.sortedBy { it.key }
                .joinToString(",", "{", "}") { (k, v) -> (if (KEY.matches(k)) k else "?") + ":" + shape(v, depth + 1) }
            el is JsonArray -> "[${el.size}x${el.firstOrNull()?.let { shape(it, depth + 1) }.orEmpty()}]"
            (el as JsonPrimitive).isString -> "str"
            el.booleanOrNull != null -> "bool"
            el.longOrNull != null -> "int"
            else -> "num"
        }

        /**
         * C-01 value signature: each ASCII digit → `9`, each ASCII letter except `T` and `Z` → `a`, each non-ASCII char →
         * `?`, every other char kept, cut to 40 chars. It shows a format, never a value.
         */
        fun signature(raw: String): String = raw.map { c ->
            when {
                c in '0'..'9' -> '9'
                c == 'T' || c == 'Z' -> c
                c in 'a'..'z' || c in 'A'..'Z' -> 'a'
                c.code > 127 -> '?'
                else -> c
            }
        }.joinToString("").take(40)

        /** The [signature] of one item's raw primitive, `none` when there is no item or no value. */
        private fun rawSignature(item: JsonObject?, key: String): String {
            val p = item?.get(key) as? JsonPrimitive
            return if (p == null || p is JsonNull) "none" else signature(p.content)
        }

        /**
         * C-01 `PLAUD list_files page1` counts over (start, created, duration): the start/created ordering, and how many
         * spans `created − start` lie within `max(2000 ms, 1 %)` of `duration × 1000` (unit s) or of `duration` (unit ms).
         */
        private fun page1Counts(spans: List<Triple<Long, Long, Long>>, team: Int): String {
            fun near(span: Long, expected: Double) = Math.abs(span - expected) <= maxOf(2000.0, expected / 100)
            val before = spans.count { (s, c, _) -> s < c }
            val equal = spans.count { (s, c, _) -> s == c }
            val asS = spans.count { (s, c, d) -> near(c - s, d * 1000.0) }
            val asMs = spans.count { (s, c, d) -> near(c - s, d.toDouble()) }
            return "items=${spans.size} team_files=$team start_before_created=$before start_equals_created=$equal " +
                "start_after_created=${spans.size - before - equal} span_is_s=$asS span_is_ms=$asMs"
        }

        fun JsonObject.opt(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        fun JsonObject.req(key: String): String = opt(key) ?: throw PlaudError.ApiChanged("missing:$key")

        fun JsonObject.optLong(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

        fun JsonObject.reqLong(key: String): Long = optLong(key) ?: throw PlaudError.ApiChanged("missing:$key")

        /** An optional non-negative integer: absent or null → null; a string, a fraction or a negative → ApiChanged. */
        fun JsonObject.optNonNegative(key: String): Long? {
            val p = this[key] ?: return null
            if (p is JsonNull) return null
            val n = (p as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            if (n == null || n < 0) throw PlaudError.ApiChanged("type:$key")
            return n
        }

        /** An optional count: [optNonNegative] that also fits an Int. */
        fun JsonObject.optCount(key: String): Int? = optNonNegative(key)?.let {
            if (it > Int.MAX_VALUE) throw PlaudError.ApiChanged("type:$key")
            it.toInt()
        }

        /** Removes every `download_url` and `presigned_url` key at any depth (T-02-01-1: a presigned URL is never persisted). */
        fun stripDownloadUrls(el: JsonElement): JsonElement = when (el) {
            is JsonObject -> JsonObject(el.filterKeys { it != "download_url" && it != "presigned_url" }.mapValues { stripDownloadUrls(it.value) })
            is JsonArray -> JsonArray(el.map { stripDownloadUrls(it) })
            else -> el
        }
    }
}
