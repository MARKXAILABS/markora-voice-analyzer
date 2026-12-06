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
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Hand-written MCP client over streamable HTTP (D-03, C-06): JSON-RPC 2.0 POSTs to `/mcp`, replies in
 * `application/json` or `text/event-stream`, `Mcp-Session-Id` echoed, `MCP-Protocol-Version` after
 * initialize, one retry after a 401 through [PlaudAuth.refreshAfter401]. Initialize runs once per sync
 * (each [account] call, which `syncOnce` makes first) and lazily before a job's first call.
 * A missing required field, an unknown `schema_version` major, an oversized or unparsable reply → ApiChanged:
 * never "0 recordings".
 */
class PlaudMcpClient(private val http: HttpClients, private val auth: PlaudAuth) : PlaudSource {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex() // one MCP call in flight per account
    private var session: String? = null
    private var protocol: String? = null
    private var initialized = false
    private var probed = false // the WINDOWS #35 reshaped-server probe runs once per process
    private var tools: Set<String>? = null // Plaud's tools/list names; null = not offered, so calls go ungated
    private var nextId = 0L

    override suspend fun account(): PlaudAccount = mutex.withLock {
        initialize()
        val sc = callTool(PlaudTool.GET_CURRENT_USER, buildJsonObject { })
        parsing(PlaudTool.GET_CURRENT_USER, sc) { PlaudAccount(externalUserId = sc.req("id"), region = sc.opt("region")) }
    }

    override suspend fun listPage(cursor: String?): PlaudPage = mutex.withLock {
        if (!initialized) initialize()
        probeReshaped()
        val sc = callTool(PlaudTool.LIST_RECORDINGS, buildJsonObject {
            put("limit", PlaudConstants.LIST_PAGE_SIZE)
            if (cursor != null) put("cursor", cursor)
        })
        parsing(PlaudTool.LIST_RECORDINGS, sc) { parsePage(sc) }
    }

    private fun parsePage(sc: JsonObject): PlaudPage {
        val schema = sc.req("schema_version")
        if (schema.substringBefore('.') != PlaudConstants.SCHEMA_MAJOR) throw PlaudError.ApiChanged("schema_version")
        val recordings = sc["recordings"] as? JsonArray ?: throw PlaudError.ApiChanged("missing:recordings")
        val items = recordings.map { el ->
            val o = el as? JsonObject ?: throw PlaudError.ApiChanged("recordings-item")
            PlaudItem(
                fileId = o.req("file_id"),
                title = o.opt("name") ?: o.opt("title") ?: UNTITLED,
                createdAtMs = o.reqLong("created_at_ms"),
                updatedAtMs = o.optLong("updated_at_ms"),
                durationMs = o.optLong("duration_ms"),
                contentTypes = (o["content_types"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    ?: emptyList(),
                metaJson = stripDownloadUrls(o).toString(),
            )
        }
        return PlaudPage(
            items = items,
            nextCursor = sc.opt("next_cursor")?.takeIf { it.isNotEmpty() },
            meta = PlaudListMeta(schema, sc["coverage"]?.toString(), sc["sources"]?.toString(), sc.optCount("total")),
        )
    }

    override suspend fun resolveDownload(fileId: String): PlaudDownload = mutex.withLock {
        if (!initialized) initialize()
        val sc = callTool(PlaudTool.GET_RECORDING, buildJsonObject {
            put("file_id", fileId)
            put("include_downloads", true)
        })
        parsing(PlaudTool.GET_RECORDING, sc) { parseDownload(sc) }
    }

    private fun parseDownload(sc: JsonObject): PlaudDownload {
        val contents = sc["contents"] as? JsonArray ?: throw PlaudError.ApiChanged("missing:contents")
        val audio = contents.mapNotNull { it as? JsonObject }
            .filter { it.opt("content_type") in AUDIO_VARIANTS }
            .sortedBy { AUDIO_VARIANTS.indexOf(it.opt("content_type")) } // original before transcoded
        val ready = audio.firstOrNull { (it["download_available"] as? JsonPrimitive)?.booleanOrNull == true && it.opt("download_url") != null }
        if (ready == null) {
            return PlaudDownload("", null, audio.firstOrNull()?.opt("content_type") ?: "AUDIO", available = false)
        }
        return PlaudDownload(
            url = ready.req("download_url"),
            expiresAtMs = expiry(ready["download_expires_at"]),
            variant = ready.req("content_type"),
            available = true,
        )
    }

    override suspend fun listFolders(): List<PlaudFolder> = mutex.withLock {
        if (!initialized) initialize()
        val top = folderItems(null)
        // C-01 `FACT FOLDER list_folder_shape`: the first item's field NAMES only (no item, nothing measured).
        top.firstOrNull()?.let { AppLog.fact("FOLDER list_folder_shape", it.keys.sorted().joinToString(",")) }
        top.filter { it.req("type") == "folder" }.map { folder ->
            val id = folder.req("id")
            val files = folderItems(id).mapNotNull { child ->
                when (child.req("type")) {
                    "file" -> child.req("file_id")
                    "folder" -> null // ponytail: folders are flat (D-23); a sub-folder's recordings are not attributed to a folder
                    else -> throw PlaudError.ApiChanged("type")
                }
            }
            PlaudFolder(id, folder.req("name"), files)
        }
    }

    /** Every page of one `list_folder` level ([folderId] null = top). Any other item `type` than folder/file → ApiChanged. */
    private suspend fun folderItems(folderId: String?): List<JsonObject> {
        val out = ArrayList<JsonObject>()
        var cursor: String? = null
        do {
            val sc = callTool(PlaudTool.LIST_FOLDER, buildJsonObject {
                if (folderId != null) put("folder_id", folderId)
                if (cursor != null) put("cursor", cursor)
            })
            val items = sc["items"] as? JsonArray ?: throw PlaudError.ApiChanged("missing:items")
            for (el in items) {
                val o = el as? JsonObject ?: throw PlaudError.ApiChanged("items-item")
                if (o.req("type") !in FOLDER_TYPES) throw PlaudError.ApiChanged("type")
                out += o
            }
            val next = sc.opt("next_cursor")?.takeIf { it.isNotEmpty() }
            if (next != null && next == cursor) throw PlaudError.ApiChanged("cursor-repeat")
            cursor = next
        } while (cursor != null)
        return out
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

    /** One gated `tools/call`, the whole `result` (content, isError, structuredContent) unparsed. */
    private suspend fun callToolRaw(tool: PlaudTool, args: JsonObject): JsonObject {
        tools?.let { if (tool.wireName !in it) throw PlaudError.ToolMissing(tool.wireName) }
        return rpc("tools/call", buildJsonObject {
            put("name", tool.wireName)
            put("arguments", args)
        }) ?: throw PlaudError.ApiChanged("tools-call")
    }

    /**
     * WINDOWS #35 diagnostic, once per process and only on Plaud's reshaped server (list_recordings gone, list_files
     * offered). One batch, because each rebuild costs the operator a Keychain prompt: list_files with four argument
     * sets ([LIST_PROBES]), then get_file, get_note and get_transcript on the first file id any of them yielded. Each
     * reply is logged by [probeLog]. Never throws; the sync then fails TOOL_MISSING as before. No id, title, URL path
     * or value reaches the log (an id shows as `<id>`).
     */
    private suspend fun probeReshaped() {
        val t = tools ?: return
        if (probed || PlaudTool.LIST_RECORDINGS.wireName in t || PlaudTool.LIST_FILES.wireName !in t) return
        probed = true
        var id: Pair<String, String>? = null
        for (args in LIST_PROBES) {
            val reply = probeCall(PlaudTool.LIST_FILES, args, args.toString().replace(":", "=").replace("\"", "")) ?: continue
            if (id == null && (reply["isError"] as? JsonPrimitive)?.booleanOrNull != true) id = firstFileId(reply)
        }
        if (id == null) {
            AppLog.fact("PLAUD probe id", "none found (per-id tools skipped)")
            return
        }
        AppLog.fact("PLAUD probe id", "from ${id.second}")
        for (tool in listOf(PlaudTool.GET_FILE, PlaudTool.GET_NOTE, PlaudTool.GET_TRANSCRIPT)) {
            if (tool.wireName in t) probeCall(tool, buildJsonObject { put("file_id", id.first) }, "{file_id=<id>}")
        }
    }

    /** One probe call: `FACT PLAUD probe <tool> args=<shown>: <describeReply>`, plus the redacted text of a refusal. */
    private suspend fun probeCall(tool: PlaudTool, args: JsonObject, shown: String): JsonObject? = try {
        val reply = callToolRaw(tool, args)
        val tag = "PLAUD probe ${tool.wireName} args=$shown"
        AppLog.fact(tag, describeReply(reply))
        if ((reply["isError"] as? JsonPrimitive)?.booleanOrNull == true) {
            AppLog.fact("$tag error_text", redactToolText(texts(reply).joinToString("\n"), max = 600, keepLines = true))
        }
        reply
    } catch (e: PlaudError) {
        AppLog.fact("PLAUD probe ${tool.wireName} args=$shown", "error=" + ((e as? PlaudError.ApiChanged)?.code ?: e::class.simpleName))
        null
    }

    private fun texts(result: JsonObject): List<String> = (result["content"] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.takeIf { o -> o.opt("type") == "text" }?.opt("text") }

    /**
     * `isError`, the structuredContent [shape], and per content item: type, then JSON [shape], or for free text its
     * line count and the line-start `Label:` names that repeat (a one-off could be a title), then URL hosts only.
     */
    private fun describeReply(result: JsonObject): String {
        val isError = (result["isError"] as? JsonPrimitive)?.booleanOrNull == true
        val items = (result["content"] as? JsonArray).orEmpty().map { el ->
            val o = el as? JsonObject ?: return@map "?"
            val type = o.opt("type")?.takeIf { KEY.matches(it) } ?: "?"
            val text = o.opt("text") ?: return@map type
            val hosts = "url_hosts=[" + URL_HOST.findAll(text).map { it.groupValues[1].lowercase() }.distinct().take(5).joinToString(",") + "]"
            val doc = textJson(text)
            if (doc != null) return@map "$type json=${shape(doc)} $hosts"
            val labels = text.lines().mapNotNull { LABEL.find(it)?.groupValues?.get(1)?.trim() }
                .groupingBy { it }.eachCount().filterValues { it >= 2 }.keys.sorted()
            "$type lines=${text.lines().size} $hosts labels=[${labels.joinToString(",")}]"
        }
        return "isError=$isError sc=${result["structuredContent"]?.let { shape(it) } ?: "none"} content=[${items.joinToString("; ")}]"
    }

    private fun textJson(text: String): JsonElement? = try {
        json.parseToJsonElement(text).takeIf { it is JsonObject || it is JsonArray }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    /**
     * The first file id and where it came from: a `file_id` (else `id`) string in structuredContent or a JSON text item,
     * else a line-start "File ID:" label in free text. Held in memory, never logged.
     */
    private fun firstFileId(result: JsonObject): Pair<String, String>? {
        fun find(el: JsonElement?, key: String, depth: Int = 0): String? = when {
            depth > 6 -> null
            el is JsonObject -> el.opt(key) ?: el.values.firstNotNullOfOrNull { find(it, key, depth + 1) }
            el is JsonArray -> el.firstNotNullOfOrNull { find(it, key, depth + 1) }
            else -> null
        }
        val docs = listOfNotNull(result["structuredContent"]) +
            (result["content"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.opt("text")?.let(::textJson) }
        (docs.firstNotNullOfOrNull { find(it, "file_id") } ?: docs.firstNotNullOfOrNull { find(it, "id") })?.let { return it to "json" }
        return texts(result).firstNotNullOfOrNull { FILE_ID_LABEL.find(it)?.groupValues?.get(1) }?.let { it to "text-label" }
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
            if (reply.status == HttpStatusCode.Unauthorized.value) throw PlaudError.NeedsReconnect()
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
        val AUDIO_VARIANTS = listOf("AUDIO", "AUDIO_TRANSCODED")
        val FOLDER_TYPES = setOf("folder", "file")
        val CODE = Regex("[A-Z0-9_]{1,40}")
        val TOOL_NAME = Regex("[a-z][a-z0-9_]{0,63}")
        const val MAX_TOOL_PAGES = 10
        const val SCHEMA_LINE_MAX = 4000
        val URL_HOST = Regex("https?://([A-Za-z0-9.-]{1,253})")
        private val LABEL = Regex("^\\s*([A-Za-z][A-Za-z _]{0,29}):")
        private val FILE_ID_LABEL = Regex("(?im)^\\s*file[ _]?id\\s*[:=]\\s*[\"']?([A-Za-z0-9_-]{4,128})")

        /** list_files argument sets the probe tries (the live server refused `page=1,page_size=3`). */
        val LIST_PROBES: List<JsonObject> = listOf(
            buildJsonObject { put("page", 1); put("page_size", 3) },
            buildJsonObject { },
            buildJsonObject { put("page_size", 3) },
            buildJsonObject { put("page", 1) },
        )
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
        fun redactToolText(s: String, max: Int = 200, keepLines: Boolean = false): String {
            val flat = (if (keepLines) s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" / ") else s).replace(WS, " ").trim()
            return REDACTIONS.fold(flat) { acc, (re, mark) -> acc.replace(re, mark) }.take(max)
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

        fun JsonObject.opt(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

        fun JsonObject.req(key: String): String = opt(key) ?: throw PlaudError.ApiChanged("missing:$key")

        fun JsonObject.optLong(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

        fun JsonObject.reqLong(key: String): Long = optLong(key) ?: throw PlaudError.ApiChanged("missing:$key")

        /** An optional count: absent or null → null; present but not a non-negative integer → ApiChanged. */
        fun JsonObject.optCount(key: String): Int? {
            val p = this[key] ?: return null
            if (p is JsonNull) return null
            val n = (p as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            if (n == null || n < 0 || n > Int.MAX_VALUE) throw PlaudError.ApiChanged("type:$key")
            return n.toInt()
        }

        /** Epoch number (s or ms) or ISO-8601 → epoch ms; anything else → null (the URL is re-fetched per attempt anyway). */
        fun expiry(el: JsonElement?): Long? {
            val p = el as? JsonPrimitive ?: return null
            if (p is JsonNull) return null
            p.longOrNull?.let { return if (it < 100_000_000_000L) it * 1000 else it }
            return try {
                Instant.parse(p.content).toEpochMilli()
            } catch (e: DateTimeParseException) {
                null
            }
        }

        /** Removes every `download_url` key at any depth (T-02-01-1: the presigned URL is never persisted). */
        fun stripDownloadUrls(el: JsonElement): JsonElement = when (el) {
            is JsonObject -> JsonObject(el.filterKeys { it != "download_url" }.mapValues { stripDownloadUrls(it.value) })
            is JsonArray -> JsonArray(el.map { stripDownloadUrls(it) })
            else -> el
        }
    }
}
