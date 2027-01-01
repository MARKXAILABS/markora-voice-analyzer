package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.secrets.Secret
import java.io.IOException
import java.math.BigDecimal
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.time.Duration
import java.time.LocalDate

/** One request in Deepgram's log. Not a data class: its id and tags must not print. [usd] is null when the log names no amount; [fields] are the names in the entry, in its response and in the details. */
internal class LogEntry(val id: String, val tags: Set<String>, val code: Int?, val usd: BigDecimal?, val fields: List<Set<String>>)

/** Deepgram answered [call] (`projects`, `list` or `one`) with [status] instead of its log. [page] is the page of the list, [code] see [errorCode], [param] and [reason] see [onlyOne]. */
internal class LogRefused(val status: Int, val call: String, val page: Int?, val code: String, val param: String, val reason: String) : IOException("status $status")

private const val OTHER = "other"
private val PARAMS = listOf("start", "end", "limit", "page").associateWith { Regex("\\b$it\\b", RegexOption.IGNORE_CASE) }
private val REASONS = mapOf(
    "required" to "missing|required",
    "format" to "parse|parsing|deserialize|invalid type|invalid format|invalid date",
    "range" to "range|maximum|minimum|exceed|too large|must be less|greater|between",
).mapValues { Regex("\\b(${it.value})", RegexOption.IGNORE_CASE) }

/** Our own word for the one pattern that [body] matches, or `other` when none or several do. The body itself never gets out. */
private fun onlyOne(words: Map<String, Regex>, body: String): String = words.filterValues { it.containsMatchIn(body) }.keys.singleOrNull() ?: OTHER

/**
 * The code in the body of an error, or `other`. Nothing else of the body may be printed: it can quote an id, a tag or the key. A code
 * has a fixed shape, and a run of 16 hex digits is taken for a piece of a key or an id.
 */
private fun errorCode(body: String): String {
    val error = try { Json(body).document() as? Map<*, *> } catch (_: IOException) { null }
    return ((error?.get("err_code") ?: error?.get("category")) as? String)?.takeIf(CODE::matches) ?: OTHER
}

private val CODE = Regex("(?!.*[0-9a-fA-F]{16})[A-Za-z0-9_]{1,40}")

/** The entries of one page of `GET /v1/projects/{id}/requests`. Anything that is not such a page is an [IOException]. */
internal fun logEntries(page: String): List<LogEntry> = list(Json(page).document(), "requests").map(::entry)

private fun list(json: Any?, field: String): List<*> = (json as? Map<*, *>)?.get(field) as? List<*> ?: throw IOException("no $field")

/** Deepgram's documentation shows the tags as a list on one page and as one string on another. The tag is in the path as well. */
private fun entry(json: Any?): LogEntry {
    val e = json as? Map<*, *> ?: throw IOException("no entry")
    val response = e["response"] as? Map<*, *>
    val details = response?.get("details") as? Map<*, *>
    val tags = when (val t = details?.get("tags")) {
        is List<*> -> t.filterIsInstance<String>()
        is String -> t.split(',', ' ')
        else -> emptyList()
    }
    return LogEntry(
        id = e["request_id"] as? String ?: "",
        tags = tags.toSet() + Regex("[?&]tag=([^&]+)").findAll(e["path"] as? String ?: "").map { it.groupValues[1] },
        code = ((response?.get("code") ?: e["code"]) as? BigDecimal)?.toInt(),
        usd = details?.get("usd") as? BigDecimal,
        fields = listOf(e, response, details).map { it?.keys.orEmpty().filterIsInstance<String>().toSet() },
    )
}

/** The names of [fields] in one line. One that has not the shape of a field's name could be a tag, an id or a key, and the word `request_id` stays out of every output. */
private fun fieldNames(fields: Set<String>): String =
    fields.map { if (FIELD.matches(it) && it != "request_id") it else OTHER }.distinct().sorted().take(30).joinToString(",").ifEmpty { "none" }

private val FIELD = Regex("[a-z_]{1,30}")

/**
 * Reads the cost of requests from Deepgram's management API, with the key that is there and no stronger one (T-03-08-3). It only
 * ever asks with GET. Ids stay in here (T-03-08-1).
 */
internal class UsageLookup(private val base: URI = URI("https://api.deepgram.com")) {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(60)).build() // follows no redirect

    /** Every entry of the key's projects since [from]. */
    fun since(from: LocalDate, key: Secret): List<LogEntry> = read(from, key) { it.usd == null }

    /**
     * How many entries since [from] carry each of [tags]; a tag that the log does not hold is not in the answer. An entry without any tag
     * is opened, or a second request of a part could go unseen.
     */
    fun tagged(tags: Set<String>, from: LocalDate, key: Secret): Map<String, Int> {
        val entries = read(from, key) { it.tags.isEmpty() }
        if (entries.any { it.id.isEmpty() }) throw IOException("an entry without an id") // several of them would count as one
        return tags.associateWith { tag -> entries.count { tag in it.tags } }.filterValues { it > 0 }
    }

    /** All pages of the log. The entries that [opened] picks are read from their own page, which takes a request each. */
    private fun read(from: LocalDate, key: Secret, opened: (LogEntry) -> Boolean): List<LogEntry> = list(Json(get("/v1/projects", key, "projects")).document(), "projects").flatMap { project ->
        val id = (project as? Map<*, *>)?.get("project_id") as? String
        if (id == null || !ID.matches(id)) throw IOException("no project")
        val found = LinkedHashMap<String, LogEntry>()
        var page = 0
        while (true) {
            if (page == MAX_PAGES) throw IOException("more pages than expected") // never a list that is cut short
            val answer = get("/v1/projects/$id/requests?start=$from&page=$page", key, "list", page++)
            val entries = logEntries(answer)
            entries.forEach { found.putIfAbsent(it.id, it) }
            // A page that is not full is the last one: Deepgram may refuse the page after it. The answer says how much a page holds.
            val full = ((Json(answer).document() as? Map<*, *>)?.get("limit") as? BigDecimal)?.toInt() ?: DEFAULT_LIMIT
            if (entries.size < full) break
        }
        found.values.map { if (opened(it)) ownPage(id, it, key) else it }
    }

    /** The list may leave the amount or the tags out; the request's own page has them (docs/using-logs-usage). */
    private fun ownPage(project: String, listed: LogEntry, key: Secret): LogEntry {
        if (!ID.matches(listed.id)) return listed
        val json = Json(get("/v1/projects/$project/requests/${listed.id}", key, "one")).document() as? Map<*, *>
        val own = entry(json?.get("request") ?: json)
        return LogEntry(listed.id, listed.tags + own.tags, own.code ?: listed.code, own.usd, own.fields)
    }

    private fun get(path: String, key: Secret, call: String, page: Int? = null): String {
        val request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(60)).header("Authorization", "Token ${key.reveal()}").build()
        val answer = http.send(request, HttpResponse.BodyHandlers.ofString())
        val body = answer.body()
        if (answer.statusCode() != 200) throw LogRefused(answer.statusCode(), call, page, errorCode(body), onlyOne(PARAMS, body), onlyOne(REASONS, body))
        return body
    }

    private companion object {
        val ID = Regex("[A-Za-z0-9-]+")
        const val DEFAULT_LIMIT = 10 // Deepgram's own. Asking for its documented most, 1000, is refused as out of range.
        const val MAX_PAGES = 50
    }
}

/** Statuses with which Deepgram turns a request away unread. Their 0 says nothing about what a broken upload costs. */
private val TURNED_AWAY = setOf(401, 402, 403, 429)

/**
 * Mode `usage`: one line for each case of the run and the two words that follow from them ([billed]). A key that may not read the log
 * gives `unknown`; any other failure gives no result. The log can lag, so a missing entry is `absent`.
 */
internal fun usage(run: String, key: Secret, folder: Path, lookup: UsageLookup, ledger: SpendLedger): Int {
    val cases = madeCases(folder)
    if (cases.isEmpty()) {
        say("cases", "none")
        return 1
    }
    val log = try {
        lookup.since(cases.minOf { it.day }.minusDays(1), key)
    } catch (e: IOException) {
        val refused = e as? LogRefused
        if (refused?.status != 403) {
            say("usage_log", "failed")
            if (refused != null) say("usage_status", refused.status) else say("error", e::class.simpleName)
            // Only a 4xx is about what was asked. A 5xx is Deepgram's own trouble, whatever the call.
            if (refused != null && refused.status in 400..499) {
                say("usage_call", refused.call)
                refused.page?.let { say("usage_page", it) }
                say("usage_error", refused.code)
                // Without these two lines the body named nothing that is known here. The first call has no parameter.
                if (refused.call != "projects" && (refused.param != OTHER || refused.reason != OTHER)) {
                    say("usage_param", refused.param)
                    say("usage_reason", refused.reason)
                }
            }
            return 1
        }
        null
    }
    say("usage_log", if (log == null) "unreadable" else "read")
    val found = cases.map { case -> log?.firstOrNull { case.tag in it.tags } }
    if (log != null) {
        say("log_entries", log.size)
        // No amount anywhere is a log that shows none. The names tell it from an amount that this reader does not know to look for.
        say("log_amounts", log.count { it.usd != null })
        // A refused request may have no details at all, so the names come from one that was answered with 200.
        val worked = found.firstOrNull { it?.code == 200 } ?: log.firstOrNull { it.code == 200 }
        listOf("entry", "response", "detail").forEachIndexed { i, level -> say("log_${level}_fields", fieldNames(worked?.fields?.get(i).orEmpty())) }
    }
    val amounts = cases.zip(found) { case, entry ->
        val usd = entry?.usd?.takeUnless { it.signum() == 0 && entry.code in TURNED_AWAY }
        val status = if (log == null) "unreadable" else if (entry == null) "absent" else entry.code ?: "pending"
        say("${run}_${case.kind.word}_${case.number}", "status=$status usd=${usd?.toPlainString() ?: "absent"}")
        case.kind to usd
    }
    say("cut_upload_billed", billed(amounts.filter { it.first == Break.CUT }.map { it.second }))
    say("dropped_after_body_billed", billed(amounts.filter { it.first == Break.DROPPED }.map { it.second }))
    saySpend(run, cases.sumOf { it.microUsd }, ledger)
    return 0
}

/**
 * One JSON document as Map, List, String, BigDecimal, Boolean and null.
 *
 * ponytail: the JSON library is not on this module's compile classpath, and a new line in its build file is a change of
 * dependencies. Use `kotlinx.serialization.json` here when it comes.
 */
internal class Json(private val text: String) {
    private var at = 0

    fun document(): Any? = value().also { if (next() != null) bad() }

    /** The next character that is no space, not taken. */
    private fun next(): Char? {
        while (at < text.length && text[at].isWhitespace()) at++
        return text.getOrNull(at)
    }

    private fun take(c: Char) = if (next() == c) at++ else bad()

    private fun value(): Any? = when (next()) {
        '{' -> items('}') { string().also { take(':') } to value() }.toMap()
        '[' -> items(']') { value() }
        '"' -> string()
        else -> {
            val word = WORD.matchAt(text, at)?.value ?: bad()
            at += word.length
            when (word) {
                "true" -> true
                "false" -> false
                "null" -> null
                else -> BigDecimal(word)
            }
        }
    }

    private fun <T> items(end: Char, item: () -> T): List<T> {
        at++
        val out = ArrayList<T>()
        if (next() == end) return out.also { at++ }
        while (true) {
            out += item()
            if (next() == end) return out.also { at++ }
            take(',')
        }
    }

    private fun string(): String {
        next()
        val raw = STRING.matchAt(text, at)?.value ?: bad()
        at += raw.length
        return ESCAPE.replace(raw.substring(1, raw.length - 1)) {
            val c = it.value[1]
            when (c) {
                'u' -> it.value.substring(2).toInt(16).toChar()
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'b' -> '\b'
                'f' -> '\u000c'
                else -> c
            }.toString()
        }
    }

    private fun bad(): Nothing = throw IOException("not JSON") // never a piece of the text

    private companion object {
        val WORD = Regex("""true|false|null|-?\d+(\.\d+)?([eE][+-]?\d{1,3})?""")
        val STRING = Regex(""""[^"\\]*+(?:\\(?:u[0-9a-fA-F]{4}|["\\/bfnrt])[^"\\]*+)*+"""")
        val ESCAPE = Regex("""\\(?:u[0-9a-fA-F]{4}|.)""")
    }
}
