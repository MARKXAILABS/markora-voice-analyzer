package com.markxailabs.markora.sync

import androidx.room3.withWriteTransaction
import androidx.sqlite.SQLiteException
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceAccountEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SyncStateEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.plaud.PlaudError
import com.markxailabs.markora.plaud.PlaudListMeta
import com.markxailabs.markora.plaud.PlaudPage
import com.markxailabs.markora.plaud.PlaudSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.atomic.AtomicReference

/** C-07 / D-06 `sync_state.lastOutcome` values. */
enum class SyncOutcome { OK, ZERO_ALERT, EMPTY_UNCONFIRMED, DROP_ALERT, MISMATCH, INCOMPLETE }

/**
 * Why the last attempt stopped before a complete list, held in memory: [page] is the page that failed (1 = before
 * or at the first page). The kind is persisted as `lastErrorKind`; the page is not a v1 column, so after a restart it
 * is unknown until the next attempt (which the app-open wake makes at once).
 */
data class SyncFailure(val errorKind: String, val page: Int)

/**
 * One Plaud sync (C-07, D-05, D-06): bind the account (a different Plaud account stops before any write), list
 * page by page (never stopping at a known item), and after EACH page upsert its items and enqueue a DOWNLOAD_AUDIO
 * job for every not-safe recording. No cursor is stored: a crash restarts at page 1. Only a complete list (the source
 * gave no next page: for `list_files`, a page shorter than its echoed page_size) is authoritative: then [SyncGuards] decides, in one transaction with the
 * `sync_state` write, whether the miss counters move. An interrupted list writes INCOMPLETE and marks nothing.
 * Single-flight: a call made while one runs joins it and gets the same outcome (one list pass).
 */
class SyncEngine(
    private val db: VaultDatabase,
    private val plaud: PlaudSource,
    private val clock: Clock,
    private val maxPages: Int = PlaudConstants.MAX_LIST_PAGES,
) {
    private val running = AtomicReference<CompletableDeferred<SyncOutcome>?>(null)
    private val _lastFailure = MutableStateFlow<SyncFailure?>(null)

    /** The last attempt's failure, null after a complete list (in memory; see [SyncFailure]). */
    val lastFailure: StateFlow<SyncFailure?> = _lastFailure.asStateFlow()

    /** The page [run] is on, for [storageFailed] (single-flight: only one run writes it). */
    @Volatile private var atPage = 1

    suspend fun syncOnce(): SyncOutcome {
        val mine = CompletableDeferred<SyncOutcome>()
        while (true) {
            running.get()?.let { return it.await() }
            if (running.compareAndSet(null, mine)) break
        }
        try {
            val outcome = try {
                run()
            } catch (e: SQLiteException) {
                storageFailed()
            }
            return outcome.also { mine.complete(it) }
        } catch (t: Throwable) {
            mine.completeExceptionally(t)
            throw t
        } finally {
            running.set(null)
        }
    }

    private suspend fun run(): SyncOutcome {
        atPage = 1
        val accounts = db.sourceAccountDao()
        val account = try {
            plaud.account()
        } catch (e: PlaudError) {
            // No account id yet: the failure lands on the connected Plaud account(s), if any, so it is visible.
            return fail(accounts.activeByKind(SourceKind.PLAUD.name).map { it.id }, e, page = 1)
        }
        val now = clock.nowMs()
        val other = accounts.activeByKind(SourceKind.PLAUD.name).firstOrNull { it.externalUserId != account.externalUserId }
        if (other != null) {
            // T-02-10-4: another account's recordings are never mixed in; nothing is listed or written.
            writeState(other.id) { it.copy(lastErrorKind = DIFFERENT_ACCOUNT) }
            _lastFailure.value = SyncFailure(DIFFERENT_ACCOUNT, 0)
            AppLog.event("sync", "outcome" to SyncOutcome.INCOMPLETE.name, "error" to DIFFERENT_ACCOUNT)
            return SyncOutcome.INCOMPLETE
        }
        val accountId = Ids.fromNaturalKey("plaud-account:${account.externalUserId}")
        accounts.insertIgnore(
            SourceAccountEntity(accountId, SourceKind.PLAUD.name, account.externalUserId, account.region, now, null),
        )
        val known = db.recordingDao().knownPlaudIds(accountId).toSet() // before any page lands
        writeState(accountId) { it.copy(lastStartedAtMs = now) }

        var cursor: String? = null
        var pages = 0
        var received = 0
        val seen = LinkedHashSet<String>()
        var firstMeta: PlaudListMeta? = null
        var lastMeta: PlaudListMeta? = null
        try {
            do {
                atPage = pages + 1
                val page = plaud.listPage(cursor)
                savePage(accountId, account.externalUserId, page)
                received += page.items.size
                val before = seen.size
                page.items.mapTo(seen) { it.fileId } // ids dedupe across pages (C-07)
                if (firstMeta == null) firstMeta = page.meta
                lastMeta = page.meta
                // C-07 paging guards (an interrupted list: INCOMPLETE, no guard runs, no row marked). They throw before
                // `pages` counts this page, so the failure names the page that tripped them.
                val more = page.nextCursor != null
                if (more && page.items.isNotEmpty() && seen.size == before) throw PlaudError.ApiChanged("page-repeat")
                if (more && page.nextCursor == cursor) throw PlaudError.ApiChanged("cursor-repeat")
                if (more && pages + 1 >= maxPages) throw PlaudError.ApiChanged("page-cap")
                pages++
                cursor = page.nextCursor
            } while (cursor != null)
        } catch (e: PlaudError) {
            return fail(listOf(accountId), e, page = pages + 1)
        }

        val meta = checkNotNull(lastMeta) // the loop ran at least once
        val remoteCount = firstMeta?.totalCount ?: meta.totalCount
        val prior = db.syncStateDao().get(accountId)
        val firstSync = (prior?.maxRemoteCount ?: 0) == 0
        val decision = SyncGuards.evaluate(known, seen, firstSync, remoteCount)
        val outcome = when (decision) {
            is GuardDecision.ZeroAlert -> SyncOutcome.ZERO_ALERT
            GuardDecision.EmptyUnconfirmed -> SyncOutcome.EMPTY_UNCONFIRMED
            is GuardDecision.DropAlert -> SyncOutcome.DROP_ALERT
            is GuardDecision.Apply -> if (decision.mismatch) SyncOutcome.MISMATCH else SyncOutcome.OK
        }
        val missing = when (decision) {
            is GuardDecision.DropAlert -> decision.wouldGo
            is GuardDecision.Apply -> decision.unseen.size
            else -> 0
        }
        val listed = remoteCount ?: seen.size
        val done = clock.nowMs()
        db.withWriteTransaction {
            if (decision is GuardDecision.Apply) {
                val recordings = db.recordingDao()
                if (decision.seen.isNotEmpty()) recordings.markSeen(accountId, decision.seen.toList())
                if (decision.unseen.isNotEmpty()) recordings.markMissed(accountId, decision.unseen.toList(), done)
            }
            writeState(accountId) {
                it.copy(
                    lastCompletedAtMs = done,
                    lastOutcome = outcome.name,
                    lastRemoteCount = listed,
                    maxRemoteCount = maxOf(it.maxRemoteCount ?: 0, listed),
                    lastListMetaJson = metaJson(meta, seen.size, missing),
                    lastErrorKind = null,
                )
            }
        }
        _lastFailure.value = null
        // C-01 FACT producers: counts and key NAMES only, never a value, id or title.
        AppLog.fact("O-2 list_total", seen.size.toString())
        AppLog.fact("PAGE limit_accepted", firstMeta?.pageSize?.toString() ?: "unreported") // the page_size page 1 echoed
        AppLog.fact("O-2 coverage", coverageKeys(meta))
        AppLog.event(
            "sync", "outcome" to outcome.name, "seen" to seen.size, "missing" to missing, "pages" to pages,
            "duplicates" to (received - seen.size),
        )
        return outcome
    }

    /** An interrupted list (C-07): INCOMPLETE and the error kind; no guard runs and no row is marked. */
    private suspend fun fail(accountIds: List<String>, e: PlaudError, page: Int): SyncOutcome {
        val kind = errorKind(e)
        for (id in accountIds) writeState(id) { it.copy(lastOutcome = SyncOutcome.INCOMPLETE.name, lastErrorKind = kind) }
        _lastFailure.value = SyncFailure(kind, page)
        // The ApiChanged code word names the failed check (a field name or a sanitized tool error code), never a value.
        val reason = when (e) {
            is PlaudError.ApiChanged -> e.code
            is PlaudError.ToolMissing -> "tool-missing:${e.tool}"
            else -> null
        }
        val fields = listOfNotNull("outcome" to SyncOutcome.INCOMPLETE.name, "error" to kind, "page" to page, reason?.let { "reason" to it })
        AppLog.event("sync", *fields.toTypedArray())
        return SyncOutcome.INCOMPLETE
    }

    /**
     * The database refused a read or a write (a full or failing disk). The failed transaction rolled back, so nothing
     * is half-applied. The same disk may refuse the `sync_state` row too: [lastFailure] then carries STORAGE alone.
     */
    private suspend fun storageFailed(): SyncOutcome {
        _lastFailure.value = SyncFailure(STORAGE, atPage)
        val stored = try {
            for (a in db.sourceAccountDao().activeByKind(SourceKind.PLAUD.name)) {
                writeState(a.id) { it.copy(lastOutcome = SyncOutcome.INCOMPLETE.name, lastErrorKind = STORAGE) }
            }
            true
        } catch (e: SQLiteException) {
            false
        }
        AppLog.event("sync", "outcome" to SyncOutcome.INCOMPLETE.name, "error" to STORAGE, "page" to atPage, "stored" to stored)
        return SyncOutcome.INCOMPLETE
    }

    /** One transaction per page: upsert Plaud fields (user fields never), then enqueue every not-safe recording (one that failed verification waits [VERIFY_RETRY_MS]). */
    private suspend fun savePage(accountId: String, externalUserId: String, page: PlaudPage) {
        val now = clock.nowMs()
        val recordings = db.recordingDao()
        db.withWriteTransaction {
            for (item in page.items) {
                val id = Ids.fromNaturalKey("plaud:$externalUserId/${item.fileId}")
                val types = item.contentTypes.joinToString(",").ifEmpty { null }
                val variant = when {
                    "AUDIO" in item.contentTypes -> "AUDIO"
                    "AUDIO_TRANSCODED" in item.contentTypes -> "AUDIO_TRANSCODED"
                    else -> null
                }
                recordings.insertIgnore(
                    RecordingEntity(
                        id = id, sourceKind = SourceKind.PLAUD.name, sourceAccountId = accountId, sourceKey = item.fileId,
                        title = item.title, userTitle = null, userTitleHlc = null, recordedAtMs = item.createdAtMs,
                        durationMs = item.durationMs, audioVariant = variant, audioSha256 = null, duplicateOfId = null,
                        folderId = null, folderHlc = null, sourceUpdatedAtMs = item.updatedAtMs,
                        sourceSchemaVersion = page.meta.schemaVersion, sourceMetaJson = item.metaJson,
                        plaudContentTypes = types, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = now,
                    ),
                )
                recordings.upsertPlaudFields(
                    id, item.title, item.createdAtMs, item.durationMs, item.updatedAtMs,
                    page.meta.schemaVersion, item.metaJson, types, variant,
                )
            }
            // ponytail: re-enqueues the account's whole not-safe set per page (idempotent, insert IGNORE);
            // fine at personal scale, narrow to the page's ids if lists ever reach thousands of rows.
            val heldBack = db.jobDao().verifyFailedSince(JobKind.DOWNLOAD_AUDIO.name, now - VERIFY_RETRY_MS).toSet()
            for (id in recordings.notSafeIds(accountId)) if (id !in heldBack) db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, now)
        }
    }

    private suspend fun writeState(accountId: String, change: (SyncStateEntity) -> SyncStateEntity) {
        val dao = db.syncStateDao()
        val current = dao.get(accountId) ?: SyncStateEntity(accountId, null, null, null, null, null, null, null)
        dao.upsert(change(current))
    }

    private fun errorKind(e: PlaudError): String = when (e) {
        is PlaudError.NeedsReconnect -> "AUTH"
        is PlaudError.DifferentAccount -> DIFFERENT_ACCOUNT
        is PlaudError.ApiChanged -> "API_CHANGED"
        is PlaudError.ToolMissing -> TOOL_MISSING
        is PlaudError.Network, is PlaudError.NotReady -> "NETWORK"
        is PlaudError.RateLimited -> "RATE_LIMITED"
    }

    companion object {
        const val DIFFERENT_ACCOUNT = "DIFFERENT_ACCOUNT"
        const val TOOL_MISSING = "TOOL_MISSING"
        const val STORAGE = "STORAGE"

        /** D-07: a sync re-queues a download that failed verification only this long after it failed. */
        const val VERIFY_RETRY_MS = 24 * 3_600_000L

        /**
         * `FACT O-2 coverage` (C-01): the key names of the list's `coverage` and `sources` (an object's keys, or the
         * keys of an array's objects), sorted and comma-joined; primitive values are never read. "none" when empty.
         */
        fun coverageKeys(meta: PlaudListMeta): String {
            fun keys(el: JsonElement): List<String> = when (el) {
                is JsonObject -> el.keys.toList()
                is JsonArray -> el.flatMap { (it as? JsonObject)?.keys ?: emptySet() }
                else -> emptyList()
            }
            val names = listOfNotNull(meta.coverageJson, meta.sourcesJson).flatMap { keys(Json.parseToJsonElement(it)) }
            return names.distinct().sorted().joinToString(",").ifEmpty { "none" }
        }

        /**
         * `lastListMetaJson` (D-06): the raw `schema_version`, `coverage` and `sources` for the O-2 explanation, plus
         * the app's own `seen` (items in the list) and `missing` (known recordings the list lacked) counts.
         */
        fun metaJson(meta: PlaudListMeta, seen: Int, missing: Int): String = JsonObject(
            buildMap {
                meta.schemaVersion?.let { put("schema_version", JsonPrimitive(it)) }
                meta.coverageJson?.let { put("coverage", Json.parseToJsonElement(it)) }
                meta.sourcesJson?.let { put("sources", Json.parseToJsonElement(it)) }
                put("seen", JsonPrimitive(seen))
                put("missing", JsonPrimitive(missing))
            },
        ).toString()
    }
}
