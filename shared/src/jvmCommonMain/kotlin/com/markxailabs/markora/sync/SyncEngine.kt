package com.markxailabs.markora.sync

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceAccountEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SyncStateEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.plaud.PlaudError
import com.markxailabs.markora.plaud.PlaudPage
import com.markxailabs.markora.plaud.PlaudSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json

/** C-07 outcomes this plan produces; 02-10 adds the guard outcomes. */
enum class SyncOutcome { OK, INCOMPLETE }

/**
 * One Plaud sync (C-07 first bullet, D-05): bind the account, list page by page (never stopping at a known
 * item), and after EACH page upsert its items and enqueue a DOWNLOAD_AUDIO job for every not-safe recording.
 * No cursor is stored: a crash restarts at page 1. Only a complete list (last page without `next_cursor`)
 * writes the completion fields. Single-flight through one Mutex.
 */
class SyncEngine(
    private val db: VaultDatabase,
    private val plaud: PlaudSource,
    private val clock: Clock,
) {
    private val mutex = Mutex()

    suspend fun syncOnce(): SyncOutcome = mutex.withLock {
        val account = try {
            plaud.account()
        } catch (e: PlaudError) {
            AppLog.event("sync", "outcome" to SyncOutcome.INCOMPLETE.name, "error" to errorKind(e))
            return@withLock SyncOutcome.INCOMPLETE
        }
        val now = clock.nowMs()
        val accounts = db.sourceAccountDao()
        val other = accounts.activeByKind(SourceKind.PLAUD.name).firstOrNull { it.externalUserId != account.externalUserId }
        if (other != null) {
            writeState(other.id) { it.copy(lastErrorKind = "DIFFERENT_ACCOUNT") }
            AppLog.event("sync", "outcome" to SyncOutcome.INCOMPLETE.name, "error" to "DIFFERENT_ACCOUNT")
            return@withLock SyncOutcome.INCOMPLETE
        }
        val accountId = Ids.fromNaturalKey("plaud-account:${account.externalUserId}")
        accounts.insertIgnore(
            SourceAccountEntity(accountId, SourceKind.PLAUD.name, account.externalUserId, account.region, now, null),
        )
        writeState(accountId) { it.copy(lastStartedAtMs = now) }

        var cursor: String? = null
        var seen = 0
        var meta: PlaudPage? = null
        try {
            do {
                val page = plaud.listPage(cursor)
                savePage(accountId, account.externalUserId, page)
                seen += page.items.size
                meta = page
                if (page.nextCursor != null && page.nextCursor == cursor) throw PlaudError.ApiChanged("cursor-repeat")
                cursor = page.nextCursor
            } while (cursor != null)
        } catch (e: PlaudError) {
            writeState(accountId) { it.copy(lastErrorKind = errorKind(e)) }
            AppLog.event("sync", "outcome" to SyncOutcome.INCOMPLETE.name, "error" to errorKind(e), "seen" to seen)
            return@withLock SyncOutcome.INCOMPLETE
        }

        val listMeta = checkNotNull(meta).meta // the loop ran at least once
        val metaJson = JsonObject(
            buildMap {
                put("schema_version", JsonPrimitive(listMeta.schemaVersion))
                listMeta.coverageJson?.let { put("coverage", Json.parseToJsonElement(it)) }
                listMeta.sourcesJson?.let { put("sources", Json.parseToJsonElement(it)) }
            },
        ).toString()
        val done = clock.nowMs()
        writeState(accountId) {
            it.copy(
                lastCompletedAtMs = done,
                lastOutcome = SyncOutcome.OK.name,
                lastRemoteCount = seen,
                maxRemoteCount = maxOf(it.maxRemoteCount ?: 0, seen),
                lastListMetaJson = metaJson,
                lastErrorKind = null,
            )
        }
        AppLog.event("sync", "outcome" to SyncOutcome.OK.name, "seen" to seen)
        SyncOutcome.OK
    }

    /** One transaction per page: upsert Plaud fields (user fields never), then enqueue every not-safe recording. */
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
            for (id in recordings.notSafeIds(accountId)) db.jobDao().enqueue(JobKind.DOWNLOAD_AUDIO.name, id, now)
        }
    }

    private suspend fun writeState(accountId: String, change: (SyncStateEntity) -> SyncStateEntity) {
        val dao = db.syncStateDao()
        val current = dao.get(accountId) ?: SyncStateEntity(accountId, null, null, null, null, null, null, null)
        dao.upsert(change(current))
    }

    private fun errorKind(e: PlaudError): String = when (e) {
        is PlaudError.NeedsReconnect -> "AUTH"
        is PlaudError.DifferentAccount -> "DIFFERENT_ACCOUNT"
        is PlaudError.ApiChanged -> "API_CHANGED"
        is PlaudError.Network, is PlaudError.NotReady -> "NETWORK"
        is PlaudError.RateLimited -> "RATE_LIMITED"
    }
}
