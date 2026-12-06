package com.markxailabs.markora.plaud

/**
 * The Plaud ingest seam (D-11, C-06): the MCP client implements it; a v4 fallback would too (no v4 code,
 * no stub). Errors are [PlaudError]; their messages never carry a URL, token, title or id.
 */
interface PlaudSource {
    suspend fun account(): PlaudAccount

    /**
     * One list page; [cursor] is an opaque source token, null = first page. For `list_files` it is the page number and
     * [PlaudPage.nextCursor] is null only on a page shorter than the echoed page_size (C-06, C-07).
     */
    suspend fun listPage(cursor: String?): PlaudPage

    /** A fresh presigned URL for [fileId]'s audio. The URL is held in memory only: never persisted or logged. */
    suspend fun resolveDownload(fileId: String): PlaudDownload
}

data class PlaudAccount(val externalUserId: String, val region: String?)

data class PlaudPage(val items: List<PlaudItem>, val nextCursor: String?, val meta: PlaudListMeta)

/**
 * Raw `schema_version`, `coverage` and `sources` of a page when a source reports them (stored per sync, D-06;
 * `list_files` reports none, so all three are null). [totalCount] is the list's own `total` when Plaud reports one
 * (optional; the MISMATCH check runs only then, C-07). [pageSize] is the page_size the source echoed (C-06), the
 * size the end of the list is judged against; null when a source gives none.
 */
data class PlaudListMeta(
    val schemaVersion: String?,
    val coverageJson: String?,
    val sourcesJson: String?,
    val totalCount: Int? = null,
    val pageSize: Int? = null,
)

/** One listed recording. [metaJson] is the raw item with every `download_url` and `presigned_url` removed. */
data class PlaudItem(
    val fileId: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long?,
    val durationMs: Long?,
    val contentTypes: List<String>,
    val metaJson: String,
) {
    override fun toString(): String = "PlaudItem(****)" // ids and titles never reach logs (T-12)
}

/**
 * [variant] is `AUDIO`; [available] false = Plaud has not finished the upload. [durationRaw] is `get_file`'s
 * `duration` as sent, unit unknown (WINDOWS #41): verify accepts either unit.
 */
data class PlaudDownload(
    val url: String,
    val expiresAtMs: Long?,
    val variant: String,
    val available: Boolean,
    val durationRaw: Long? = null,
) {
    override fun toString(): String = "PlaudDownload(variant=$variant, available=$available)" // never the URL
}

/** Typed Plaud failures. Messages are fixed words or field NAMES, never values. */
sealed class PlaudError(message: String) : Exception(message) {
    class NeedsReconnect : PlaudError("plaud: needs reconnect")
    class DifferentAccount : PlaudError("plaud: different account")
    class ApiChanged(val code: String) : PlaudError("plaud: api changed ($code)")
    /** Plaud's `tools/list` lacks a tool this client calls (WINDOWS #35); [tool] is our own enum's wire name. */
    class ToolMissing(val tool: String) : PlaudError("plaud: tool missing ($tool)")
    /** No cause attached: an engine exception's message can carry a URL (T-12). */
    class Network : PlaudError("plaud: network")
    class RateLimited(val retryAfterMs: Long?) : PlaudError("plaud: rate limited")
    class NotReady : PlaudError("plaud: not ready")
}
