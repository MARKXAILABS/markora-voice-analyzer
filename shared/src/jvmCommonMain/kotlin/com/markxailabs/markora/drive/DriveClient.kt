package com.markxailabs.markora.drive

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudOAuth
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.content.TextContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * One Drive file's metadata. [createdAtMs] is null when Drive does not say it in a form that can be read. Plain toString: the name and
 * id are user data and never print (C-08).
 */
data class DriveFile(
    val id: String, val name: String, val mimeType: String, val md5Checksum: String?, val size: Long?, val createdAtMs: Long?,
) {
    override fun toString(): String = "DriveFile(****)"
}

class DownloadResult(val bytes: Long, val md5Hex: String)

/** A Drive call that did not succeed. The message is a fixed word plus the HTTP status, never an id or name. */
class DriveError(val status: Int?, reason: String) : IOException("drive: $reason${status?.let { " $it" } ?: ""}")

/**
 * Drive v3 REST over the GOOGLE_DRIVE audience (C-14, T-11): GET only (list, metadata, media), plus the ONE
 * Phase-2 write, [createAppFolder]. No update, move, trash or delete request exists here, and the HTTP guard
 * refuses DELETE, `/trash` and `trashed` bodies anyway (C-08). Every id is validated before it reaches a URL;
 * names and ids are never logged.
 */
class DriveClient(private val http: HttpClients, private val auth: DriveAuth) {
    private val client get() = http.client(Audience.GOOGLE_DRIVE)

    /** The app folder named [name] (under drive.file only app-created folders are visible), or null. */
    suspend fun findAppFolder(name: String): DriveFile? =
        list("name = '${escape(name)}' and mimeType = '$FOLDER_MIME' and trashed = false").firstOrNull()

    /** The ONE Drive write in Phase 2 (C-14): creates the app folder. */
    suspend fun createAppFolder(name: String): DriveFile {
        val body = buildJsonObject {
            put("name", name)
            put("mimeType", FOLDER_MIME)
        }.toString()
        val resp = client.post(FILES) {
            bearer()
            parameter("fields", META_FIELDS)
            setBody(TextContent(body, ContentType.Application.Json))
        }
        val file = parseFile(ok(resp, "create").asObject()) ?: throw DriveError(null, "create-unparsable")
        AppLog.event("drive.client", "create" to "FOLDER")
        return file
    }

    suspend fun findOrCreateAppFolder(name: String): DriveFile = findAppFolder(name) ?: createAppFolder(name)

    /** Every direct child of [folderId], following `nextPageToken`. */
    suspend fun listChildren(folderId: String): List<DriveFile> =
        list("'${requireDriveId(folderId)}' in parents and trashed = false")

    suspend fun getMeta(id: String): DriveFile {
        val resp = client.get("$FILES/${requireDriveId(id)}") {
            bearer()
            parameter("fields", META_FIELDS)
        }
        return parseFile(ok(resp, "meta").asObject()) ?: throw DriveError(null, "meta-unparsable")
    }

    /** Streams the file's bytes into [sink] (`alt=media`), hashing as it goes; the caller compares Drive's MD5. */
    suspend fun download(id: String, sink: OutputStream): DownloadResult = openMedia(id) { input ->
        val md5 = MessageDigest.getInstance("MD5")
        var total = 0L
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md5.update(buf, 0, n)
            sink.write(buf, 0, n)
            total += n
        }
        DownloadResult(total, md5.digest().toHexString())
    }

    /**
     * `files.get?alt=media` as a stream: [block] reads the body while the response is open (Ktor streams only
     * inside `execute`), on [Dispatchers.IO]. A non-2xx status throws [DriveError] before [block] runs. A body that
     * ends before [expectedSize] (Drive's listed size; the response's Content-Length when that is unknown) throws
     * `IOException` at the end of the stream: Ktor's adapter reports a dropped connection as a clean end of stream
     * (02-VERIFICATION gap 1), so the length is the only signal.
     */
    suspend fun <T> openMedia(id: String, expectedSize: Long? = null, block: suspend (InputStream) -> T): T {
        val url = "$FILES/${requireDriveId(id)}"
        val token = auth.bearer()
        return client.prepareGet(url) {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("alt", "media")
        }.execute { resp ->
            if (resp.status.value !in 200..299) {
                AppLog.event("drive.client", "download" to resp.status.value)
                throw DriveError(resp.status.value, "download")
            }
            val expected = expectedSize ?: resp.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            val result = withContext(Dispatchers.IO) { WholeBody(resp.bodyAsChannel().toInputStream(), expected).use { block(it) } }
            AppLog.event("drive.client", "download" to "OK")
            result
        }
    }

    private suspend fun list(q: String): List<DriveFile> {
        val out = mutableListOf<DriveFile>()
        var pageToken: String? = null
        var pages = 0
        do {
            val resp = client.get(FILES) {
                bearer()
                parameter("q", q)
                parameter("fields", LIST_FIELDS)
                parameter("spaces", "drive")
                parameter("pageSize", PAGE_SIZE)
                pageToken?.let { parameter("pageToken", it) }
            }
            val doc = ok(resp, "list").asObject()
            (doc?.get("files") as? JsonArray)?.forEach { el -> parseFile(el as? JsonObject)?.let { out += it } }
            pageToken = (doc?.get("nextPageToken") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
            if (++pages > MAX_PAGES) throw DriveError(null, "list-too-many-pages")
        } while (pageToken != null)
        AppLog.event("drive.client", "list" to "OK", "pages" to pages, "count" to out.size)
        return out
    }

    private suspend fun HttpRequestBuilder.bearer() {
        header(HttpHeaders.Authorization, "Bearer ${auth.bearer()}")
    }

    private suspend fun ok(resp: HttpResponse, what: String): String {
        val status = resp.status.value
        if (status !in 200..299) {
            AppLog.event("drive.client", what to status)
            throw DriveError(status, what)
        }
        return resp.bodyAsText()
    }

    private fun String.asObject(): JsonObject? = try {
        PlaudOAuth.json.parseToJsonElement(this) as? JsonObject
    } catch (e: IllegalArgumentException) {
        null // SerializationException quotes its input (names): never rethrown
    }

    private fun parseFile(o: JsonObject?): DriveFile? {
        fun str(k: String) = (o?.get(k) as? JsonPrimitive)?.contentOrNull
        val id = str("id")?.takeIf { DRIVE_ID.matches(it) } ?: return null
        val createdAtMs = try {
            str("createdTime")?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() } // RFC 3339
        } catch (_: DateTimeParseException) {
            null
        }
        return DriveFile(id, str("name").orEmpty(), str("mimeType").orEmpty(), str("md5Checksum"), str("size")?.toLongOrNull(), createdAtMs)
    }

    internal companion object {
        const val FILES = "https://www.googleapis.com/drive/v3/files"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        const val META_FIELDS = "id,name,mimeType,md5Checksum,size,createdTime"
        const val LIST_FIELDS = "files($META_FIELDS,parents),nextPageToken"
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 1000

        /** Drive query string literal (files.list `q`): backslash and single quote are escaped. */
        fun escape(s: String): String = s.replace("\\", "\\\\").replace("'", "\\'")
    }
}

private val DRIVE_ID = Regex("[A-Za-z0-9_-]+")

/** An id outside `[A-Za-z0-9_-]+` never reaches a URL or a `q` literal. The message never quotes it. */
fun requireDriveId(id: String): String {
    if (!DRIVE_ID.matches(id)) throw IllegalArgumentException("drive id invalid")
    return id
}

/** Throws at end of stream when fewer than [expected] bytes arrived; with no expected length it changes nothing. */
private class WholeBody(input: InputStream, private val expected: Long?) : java.io.FilterInputStream(input) {
    private var seen = 0L

    private fun count(n: Int): Int {
        if (n >= 0) seen += n else if (expected != null && seen < expected) throw java.io.IOException("body ended early")
        return n
    }

    override fun read(): Int = super.read().also { count(if (it < 0) -1 else 1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = count(super.read(b, off, len))
}
