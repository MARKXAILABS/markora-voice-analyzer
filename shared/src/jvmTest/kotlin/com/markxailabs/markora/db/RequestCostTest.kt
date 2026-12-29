package com.markxailabs.markora.db

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.fakes.TestClock
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** D-02, D-11: what a recording cost is a sum over stored rows, whatever happened to its parts. */
class RequestCostTest {
    private val clock = TestClock()
    private val db: VaultDatabase = openVaultDatabase(createTempDirectory("request-cost").resolve("vault.db"))
    private val runs = db.transcriptDao()
    private val requests = db.providerRequestDao()

    @AfterTest fun close() = db.close()

    /** One recording with one run of one part; two of them hold the same audio, so they share payload keys. */
    private suspend fun recordingWithPart(id: String, payloadKey: String) {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
            ),
        )
        runs.insertRun(
            TranscriptEntity(
                id = "run-$id", recordingId = id, audioSha256 = "ab".repeat(32), deviceId = DEVICE, provider = "deepgram",
                model = "nova-3", language = "multi", params = "language=multi", createdAtMs = clock.now,
            ),
        )
        runs.insertPart(TranscriptChunkEntity("run-$id", idx = 0, spans = "[]", uploadMs = 9_000, payloadKey = payloadKey))
    }

    private suspend fun add(id: String, recordingId: String, payloadKey: String, resubmitOfId: String?) = requests.insert(
        ProviderRequestEntity(
            id = id, recordingId = recordingId, deviceId = DEVICE, provider = "deepgram", payloadKey = payloadKey,
            state = ProviderRequestState.UPLOADING.name, resubmitOfId = resubmitOfId, uploadMs = 9_000, startedAtMs = clock.now,
        ),
    )

    /** One whole upload for recording A, estimated at 150,000 micro-US$. The estimate is SQL until the ledger writes it. */
    private suspend fun send(id: String, payloadKey: String, resubmitOfId: String?) {
        add(id, "A", payloadKey, resubmitOfId)
        assertEquals(1, requests.markSent(id, clock.now))
        sql("UPDATE provider_request SET costMicroUsd = 150000 WHERE id = '$id'")
    }

    private suspend fun sql(statement: String) = db.useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

    private suspend fun long(sql: String): Long = db.useReaderConnection { t ->
        t.usePrepared(sql) { st -> st.step(); st.getLong(0) }
    }

    private suspend fun cost(recordingId: String) =
        long("SELECT COALESCE(SUM(costMicroUsd), 0) FROM provider_request WHERE recordingId = '$recordingId'")

    /** The way through the payload key (request, part, run, recording). It cannot tell the two recordings apart. */
    private suspend fun costByKey(recordingId: String) = long(
        """SELECT COALESCE(SUM(q.costMicroUsd), 0) FROM provider_request q
           JOIN transcript_chunk p ON p.payloadKey = q.payloadKey
           JOIN transcript t ON t.id = p.transcriptId WHERE t.recordingId = '$recordingId'""",
    )

    @Test
    fun rePlannedPartCostsItsOwnRecording() = runBlocking {
        recordingWithPart("A", FIRST)
        send("1", FIRST, resubmitOfId = null)
        assertEquals(1, requests.markFailed("1", 504, "HTTP_5XX", clock.now))
        // Planned again: the part's row changes in place, as the re-plan transaction will do it.
        sql("UPDATE transcript_chunk SET payloadKey = '$SECOND' WHERE transcriptId = 'run-A'")
        send("2", SECOND, resubmitOfId = "1")
        assertEquals(1, requests.markLost("2", clock.now))
        assertEquals(1, requests.agree("2", clock.now))
        send("3", SECOND, resubmitOfId = "2")
        assertEquals(1, requests.markDone("3", ANSWER, null, 200, clock.now))

        recordingWithPart("B", SECOND)
        assertContentEquals(ANSWER, requests.answer(DEVICE, SECOND), "B uses the kept answer and sends nothing")

        assertEquals(mapOf("A" to 450_000L, "B" to 0L), listOf("A", "B").associateWith { cost(it) })
        assertEquals(
            mapOf("A" to 300_000L, "B" to 300_000L), listOf("A", "B").associateWith { costByKey(it) },
            "control: this history is one that the payload key gets wrong",
        )
    }

    @Test
    fun requestNamesARealRecording() = runBlocking {
        recordingWithPart("A", FIRST)
        val refusal = assertFails { add("1", "nobody", FIRST, resubmitOfId = null) }
        assertContains(refusal.message.orEmpty(), "FOREIGN KEY", message = "refused for another reason")
        assertEquals(0, long("SELECT COUNT(*) FROM provider_request"))

        add("1", "A", FIRST, resubmitOfId = null)
        assertEquals("A", requests.get("1")?.recordingId, "control: the same row with a real recording goes in")
    }

    private companion object {
        const val DEVICE = "device-1"
        const val FIRST = "payload-key-1" // pragma: allowlist secret
        const val SECOND = "payload-key-2" // pragma: allowlist secret
        val ANSWER = byteArrayOf(31, -117, 8, 0, 42)
    }
}
