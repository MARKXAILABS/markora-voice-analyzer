package com.markxailabs.markora.plaud

/**
 * The Plaud ingest seam (D-11, C-06): the MCP client implements it; a v4 fallback would too (no v4 code,
 * no stub). Errors are [PlaudError]; their messages never carry a URL, token, title or id.
 */
interface PlaudSource {
    suspend fun account(): PlaudAccount

    /** One `list_recordings` page of `LIST_PAGE_SIZE`; [cursor] null = first page. */
    suspend fun listPage(cursor: String?): PlaudPage

    /** A fresh presigned URL for [fileId]'s audio. The URL is held in memory only: never persisted or logged. */
    suspend fun resolveDownload(fileId: String): PlaudDownload

    /**
     * Plaud's folders with the `file_id`s filed in each (D-23, via `list_folder`): the top level lists the folders,
     * then each folder's children. Folders are flat here; a sub-folder's recordings are not attributed.
     */
    suspend fun listFolders(): List<PlaudFolder>
}

/** One Plaud folder. [name] is user content: never logged (T-12). */
data class PlaudFolder(val id: String, val name: String, val fileIds: List<String>) {
    override fun toString(): String = "PlaudFolder(****, files=${fileIds.size})"
}

data class PlaudAccount(val externalUserId: String, val region: String?)

data class PlaudPage(val items: List<PlaudItem>, val nextCursor: String?, val meta: PlaudListMeta)

/**
 * Raw `schema_version`, `coverage` and `sources` of a page (stored per sync, D-06). [totalCount] is the list's
 * own `total` when Plaud reports one (optional; the MISMATCH check runs only then, C-07).
 */
data class PlaudListMeta(
    val schemaVersion: String,
    val coverageJson: String?,
    val sourcesJson: String?,
    val totalCount: Int? = null,
)

/** One listed recording. [metaJson] is the raw item with every `download_url` removed. */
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

/** [variant] is `AUDIO` or `AUDIO_TRANSCODED`; [available] false = Plaud has not finished the upload. */
data class PlaudDownload(val url: String, val expiresAtMs: Long?, val variant: String, val available: Boolean) {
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
