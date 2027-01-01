package com.markxailabs.markora.db

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.db.ProviderRequestState.DONE
import com.markxailabs.markora.db.ProviderRequestState.FAILED
import com.markxailabs.markora.db.ProviderRequestState.LOST
import com.markxailabs.markora.db.ProviderRequestState.SENT
import com.markxailabs.markora.fakes.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull

/**
 * T-06: what the two money triggers refuse and what they let through, on the shipped path (`openVaultDatabase`). A live
 * row goes in through `ProviderRequestDao.open` and reaches its state through the DAO's own statements. Only the restore
 * cases write rows in a final state, with SQL of their own: no code of the app can do that.
 *
 * In a name, "linked" means that the new row names an earlier one in `resubmitOfId`; "re-planned" means a new payload key.
 */
class ProviderRequestTriggerTest {

    // One case per row of the "Trigger behaviour" table (03-RESEARCH.md, Pattern 4).

    @Test fun unlinkedAfterLostRefused() = vault {
        lost("x0", PART)
        refused(ALREADY_SENT) { open("x1", PART) }
    }

    @Test fun autoResendAccepted() = vault {
        lost("x0", PART)
        open("x1", PART, names = "x0")
    }

    @Test fun secondResendWithoutTapRefused() = vault {
        lost("x0", PART)
        lost("x1", PART, names = "x0")
        refused(SENT_AGAIN) { open("x2", PART, names = "x1") }
    }

    @Test fun afterTapAccepted() = vault {
        lost("x0", PART)
        lost("x1", PART, names = "x0")
        tap("x1")
        open("x2", PART, names = "x1")
    }

    @Test fun autoAfterTappedLostRefused() = vault {
        lost("x0", PART)
        lost("x1", PART, names = "x0")
        tap("x1")
        lost("x2", PART, names = "x1")
        refused(SENT_AGAIN) { open("x3", PART, names = "x2") }
    }

    @Test fun unlinkedAfterBrokenResendRefused() = vault {
        lost("x0", PART)
        broken("x1", PART, names = "x0")
        refused { open("x2", PART) }
    }

    @Test fun status504SameKeyUnlinkedRefused() = vault {
        failed("x0", PART, 504)
        refused(SENT_AGAIN) { open("x1", PART) }
    }

    @Test fun status504ReplannedAccepted() = vault {
        failed("x0", PART, 504)
        open("x1", SHORTER, names = "x0")
    }

    @Test fun twice504NamingSecondRefused() = vault {
        failed("x0", PART, 504)
        failed("x1", SHORTER, 504, names = "x0")
        refused(SENT_AGAIN) { open("x2", SHORTEST, names = "x1") }
    }

    /**
     * A limit, not a wish: a new key without a link tells the database nothing about the part. The handler closes it: it
     * re-plans the part and inserts the row that names the 504 row in one transaction, so the link always exists (the
     * handler test of 03-06 owns that). 03-CONTRACTS.md #c-03-triggers lists what else the two triggers do not bound.
     */
    @Test fun twice504UnlinkedAccepted() = vault {
        failed("x0", PART, 504)
        failed("x1", SHORTER, 504, names = "x0")
        open("x2", SHORTEST)
    }

    @Test fun retryAfter503Accepted() = vault {
        failed("x0", PART, 503)
        open("x1", PART)
    }

    @Test fun otherDeviceAccepted() = vault {
        lost("x0", PART)
        open("y0", PART, device = "device-2")
    }

    // One case per row of the second table there.

    @Test fun agreedAfterLost504Accepted() = vault {
        lost("x0", PART)
        failed("x1", PART, 504, names = "x0")
        tap("x1")
        open("x2", PART, names = "x1")
    }

    @Test fun thirdAfter504Refused() {
        for ((second, third) in listOf(PART to PART, SHORTER to SHORTEST)) vault {
            failed("x0", PART, 504)
            failed("x1", second, 504, names = "x0")
            refused(SENT_AGAIN) { open("x2", third, names = "x0") }
        }
    }

    @Test fun thirdAfterLost504Refused() = vault {
        lost("x0", PART)
        failed("x1", PART, 504, names = "x0")
        refused(SENT_AGAIN) { open("x2", PART, names = "x0") }
    }

    @Test fun oneTapOneSend() = vault {
        lost("x0", PART)
        lost("x1", PART, names = "x0")
        tap("x1")
        failed("x2", PART, 504, names = "x1")
        refused(SENT_AGAIN) { open("x3", PART, names = "x1") }
    }

    @Test fun retryAfterBrokenResendAccepted() = vault {
        lost("x0", PART)
        broken("x1", PART, names = "x0")
        open("x2", PART, names = "x0")
    }

    // States, writers, consent.

    @Test fun uploadingSentDoneBlockNewRow() {
        val reach = mapOf<String, suspend Vault.() -> Unit>(
            "UPLOADING" to { open("x0", PART) },
            "SENT" to { sent("x0", PART) },
            "DONE" to { done("x0", PART) },
        )
        for ((state, step) in reach) vault {
            step()
            assertEquals(state, requests.get("x0")?.state)
            refused(ALREADY_SENT) { open("x1", PART) }
        }
    }

    /** Once with two coroutines on one handle, once with a handle each, as two processes would have. */
    @Test fun twoWritersOneRow() = vault {
        val second = openVaultDatabase(file)
        try {
            assertEquals(0, second.rows(), "the second handle is open before the race")
            for (round in 1..40) {
                val writers = listOf(db, if (round % 2 == 0) second else db)
                val results = coroutineScope {
                    writers.mapIndexed { i, on ->
                        async(Dispatchers.IO) { runCatching { open("w$round-$i", "part-w$round", on = on) } }
                    }.awaitAll()
                }
                val refusals = results.mapNotNull { it.exceptionOrNull() }
                assertEquals(1, refusals.size, "round $round: exactly one of the two must be refused")
                assertContains(refusals.single().message.orEmpty(), ALREADY_SENT)
                assertEquals(round, db.rows())
            }
        } finally {
            second.close()
        }
    }

    @Test fun consentDoesNotCarryOver() = vault {
        lost("x0", PART)
        lost("x1", PART, names = "x0")
        tap("x1")
        lost("x2", PART, names = "x1")
        refused(SENT_AGAIN) { open("x3", PART, names = "x2") }
        tap("x2")
        open("x3", PART, names = "x2")
    }

    // Finished history goes back in, and still counts.

    /** x0 was lost, x1 was sent again naming it, then the late answer of x0 arrived. */
    private suspend fun Vault.lateAnswer(resend: ProviderRequestState) = listOf(
        row("x0", PART, DONE, names = null),
        row("x1", PART, resend, names = "x0"),
    ).onEach { restore(it) }

    @Test fun restoredLateAnswerAccepted() {
        for (resend in listOf(LOST, DONE, FAILED)) vault {
            val given = lateAnswer(resend)
            assertEquals(2, db.rows())
            for (row in given) assertEquals(columns(row), columns(assertNotNull(requests.get(row.id))), "x1 $resend, row ${row.id}")
        }
    }

    @Test fun liveSendAfterRestoreRefused() {
        for (resend in listOf(LOST, DONE, FAILED)) for (names in listOf(null, "x0")) vault {
            lateAnswer(resend)
            refused { open("x2", PART, names = names) }
        }
    }

    // The three conditions of `no_auto_resend_twice`, each in a history where only that one can refuse.

    /** As a live send the row is refused; in the same history, arriving in any other state, it goes in. */
    private fun onlyALiveSendIsJudged(key: String, names: String?, history: suspend Vault.() -> Unit) {
        vault {
            history()
            refused(SENT_AGAIN) { open("new", key, names = names) }
        }
        for (state in listOf(SENT, DONE, FAILED, LOST)) vault {
            history()
            restore(row("new", key, state, names))
            assertEquals(state.name, requests.get("new")?.state)
        }
    }

    @Test fun resendOfAResend() = onlyALiveSendIsJudged(PART, names = "x1") {
        lost("x0", PART)
        lost("x1", PART, names = "x0")
    }

    /**
     * Never drop this case and never join it with another one. With [secondChildOfOneRow] it is the only one that sees a
     * missing bracket around the three conditions, and the text of a trigger can not be corrected once it has shipped.
     */
    @Test fun unlinkedBesideATimeout() {
        onlyALiveSendIsJudged(PART, names = null) { failed("x0", PART, 504) }
        onlyALiveSendIsJudged(SHORTER, names = null) {
            failed("x0", PART, 504)
            broken("x1", SHORTER, names = "x0")
        }
    }

    /**
     * Never drop this case and never join it with another one. With [unlinkedBesideATimeout] it is the only one that sees
     * a missing bracket around the three conditions, and the text of a trigger can not be corrected once it has shipped.
     */
    @Test fun secondChildOfOneRow() = onlyALiveSendIsJudged(SHORTEST, names = "x0") {
        failed("x0", PART, 504)
        failed("x1", SHORTER, 504, names = "x0")
    }

    /** A fresh vault with one recording. */
    private fun vault(block: suspend Vault.() -> Unit) = runBlocking {
        val file = createTempDirectory("request-triggers").resolve("vault.db")
        val vault = Vault(file, openVaultDatabase(file))
        try {
            vault.db.recordingDao().insertIgnore(recording())
            vault.block()
        } finally {
            vault.db.close()
        }
    }

    private class Vault(val file: Path, val db: VaultDatabase) {
        val clock = TestClock()
        val requests = db.providerRequestDao()

        suspend fun open(id: String, key: String, names: String? = null, device: String = DEVICE, on: VaultDatabase = db) {
            on.providerRequestDao().open(id, RECORDING, device, "deepgram", key, uploadMs = 9_000, resubmitOfId = names, nowMs = clock.now)
            assertEquals("UPLOADING", on.providerRequestDao().get(id)?.state)
        }

        suspend fun sent(id: String, key: String, names: String? = null) {
            open(id, key, names)
            assertEquals(1, requests.markSent(id, clock.now))
        }

        suspend fun lost(id: String, key: String, names: String? = null) {
            sent(id, key, names)
            assertEquals(1, requests.markLost(id, clock.now))
        }

        suspend fun done(id: String, key: String) {
            sent(id, key)
            assertEquals(1, requests.markDone(id, ANSWER, null, 200, clock.now))
        }

        /** The whole upload arrived and the provider answered with an error. */
        suspend fun failed(id: String, key: String, status: Int, names: String? = null) {
            sent(id, key, names)
            assertEquals(1, requests.markFailed(id, status, "HTTP_5XX", clock.now))
        }

        /** The upload broke before its last block. */
        suspend fun broken(id: String, key: String, names: String? = null) {
            open(id, key, names)
            assertEquals(1, requests.markFailed(id, null, "NETWORK", clock.now))
        }

        suspend fun tap(id: String) = assertEquals(1, requests.agree(id, clock.now))

        /** Exactly one row fewer than asked for: the refusal names its guard and leaves nothing behind. */
        suspend fun refused(message: String = "no-double-submit: ", send: suspend () -> Unit) {
            val before = db.rows()
            val refusal = assertFails("the database must refuse this send") { send() }
            assertContains(refusal.message.orEmpty(), message)
            assertEquals(before, db.rows())
        }

        /** What Phase 5 will do: a row goes in as it once ended. */
        suspend fun restore(row: ProviderRequestEntity) {
            val values = columns(row)
            db.useWriterConnection { c ->
                c.usePrepared("INSERT INTO provider_request ($COLUMNS) VALUES (${values.joinToString { "?" }})") { st ->
                    values.forEachIndexed { i, value ->
                        when (value) {
                            null -> st.bindNull(i + 1)
                            is String -> st.bindText(i + 1, value)
                            is Long -> st.bindLong(i + 1, value)
                            is List<*> -> st.bindBlob(i + 1, value.map { it as Byte }.toByteArray())
                            else -> error("no binding for ${value::class}")
                        }
                    }
                    st.step()
                }
            }
        }
    }

    private companion object {
        const val RECORDING = "r"
        const val DEVICE = "device-1"
        const val PART = "part-1"
        const val SHORTER = "part-1-shorter"
        const val SHORTEST = "part-1-shortest"
        const val ALREADY_SENT = "no-double-submit: this audio was already sent"
        const val SENT_AGAIN = "no-double-submit: this part was already sent again"
        val ANSWER = byteArrayOf(31, -117, 8, 0, 42)

        const val COLUMNS = "id, recordingId, deviceId, provider, payloadKey, state, resubmitOfId, agreedAtMs, uploadMs, costMicroUsd, " +
            "providerRequestId, httpStatus, errorKind, startedAtMs, sentAtMs, endedAtMs, responseGz"

        /** In the order of [COLUMNS]; the answer as a list, so that two rows compare by content. */
        fun columns(row: ProviderRequestEntity): List<Any?> = with(row) {
            listOf(
                id, recordingId, deviceId, provider, payloadKey, state, resubmitOfId, agreedAtMs, uploadMs, costMicroUsd,
                providerRequestId, httpStatus?.toLong(), errorKind, startedAtMs, sentAtMs, endedAtMs, responseGz?.toList(),
            )
        }

        /** A row as it is found in a backup: every column that its state fills in is filled in. */
        fun row(id: String, key: String, state: ProviderRequestState, names: String?) = ProviderRequestEntity(
            id = id, recordingId = RECORDING, deviceId = DEVICE, provider = "deepgram", payloadKey = key, state = state.name,
            resubmitOfId = names, uploadMs = 9_000, costMicroUsd = 780, startedAtMs = 10, sentAtMs = 11,
            endedAtMs = if (state == SENT) null else 12,
            providerRequestId = if (state == DONE) "answer-of-$id" else null,
            httpStatus = when (state) { DONE -> 200; FAILED -> 503; else -> null },
            errorKind = if (state == FAILED) "HTTP_5XX" else null,
            responseGz = if (state == DONE) ANSWER else null,
        )

        suspend fun VaultDatabase.rows(): Int = useReaderConnection { c ->
            c.usePrepared("SELECT COUNT(*) FROM provider_request") { st -> st.step(); st.getLong(0).toInt() }
        }

        fun recording() = RecordingEntity(
            id = RECORDING, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = "r", title = "Fixture", userTitle = null,
            userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
            duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
            sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
        )
    }
}
