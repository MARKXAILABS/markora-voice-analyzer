package com.markxailabs.markora.privacy

import com.markxailabs.markora.db.DriveInboxItemEntity
import com.markxailabs.markora.db.FolderEntity
import com.markxailabs.markora.db.LibraryRow
import com.markxailabs.markora.db.ProviderRequestEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEditEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptLineRow
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.transcript.Line
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.Utterance
import com.markxailabs.markora.transcript.Word
import com.markxailabs.markora.transcript.WordBorder
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.ui.settings.WatchedFolderRow
import com.markxailabs.markora.vault.VaultState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * P4-WR-04 / T-12: a row or UI state that ends up in a log line or an exception message carries no title, folder
 * name, source metadata or Drive file id. Every text field is planted with a sentinel.
 */
class ToStringPrivacyTest {
    private val folder = FolderEntity("id-1", "LOCAL", null, S, S, null, 1, null, null)
    private val recording = RecordingEntity(
        id = "id-1", sourceKind = "PLAUD", sourceAccountId = null, sourceKey = S, title = S, userTitle = S, userTitleHlc = null,
        recordedAtMs = 1, durationMs = 2, audioVariant = null, audioSha256 = null, duplicateOfId = null, folderId = "id-2",
        folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null, sourceMetaJson = """{"name":"$S"}""",
        plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 3,
    )
    private val row = LibraryRow(
        id = "id-1", title = S, userTitle = S, recordedAtMs = 1, durationMs = 2, sourceKind = "PLAUD", folderId = "id-2",
        remoteGoneAtMs = null, addedAtMs = 3, audioSha256 = null, ext = null, blobDurationMs = null, localLostAtMs = null,
        decodeStatus = null, verifiedAtMs = null, jobState = "FAILED", jobPhase = null, jobErrorKind = "NETWORK",
        progressDone = null, progressTotal = null, transcriptJobState = "RUNNING", transcriptPartsDone = 13, transcriptPartsTotal = 33,
    )
    private val shown = RecordingRowModel(
        "id-1", S, recordedAtMs = 1, durationMs = 2, SourceKind.PLAUD, VaultState.SAFE, progressPct = null, remoteGone = false,
        folderId = "id-2", transcriptState = TranscriptState.TRANSCRIBING, transcriptPct = 39,
    )

    @Test
    fun noTypeThatHoldsUserTextPrintsIt() {
        val drive = DriveInboxItemEntity(S, null, null, 1, "id-1", "IMPORTED", null, 1)
        for (v in listOf(folder, recording, row, shown, drive, LibraryUiState(emptyList(), selectedId = "id-1", title = S), WatchedFolderRow(S))) {
            val text = v.toString()
            assertTrue(S !in text, "${v::class.simpleName} prints user text")
            assertTrue(v::class.simpleName!! in text, "still says what it is")
            if (v !is WatchedFolderRow) assertTrue("id-1" in text, "${v::class.simpleName} still names its row")
        }
        assertTrue("transcriptJobState=RUNNING" in row.toString(), "the transcript's state is no user text: it shows")
        assertTrue("transcriptState=TRANSCRIBING, transcriptPct=39" in shown.toString())
    }

    @Test
    fun equalityStillSeesTheHiddenText() {
        assertEquals(row, row.copy())
        assertNotEquals(row, row.copy(title = "other"))
        assertNotEquals(folder, folder.copy(name = "other"))
        assertNotEquals(WatchedFolderRow(S), WatchedFolderRow("other"))
    }

    /**
     * D-20: what a transcript holds stays out of every log line: words, names, edits, the raw answer (as text and as a list
     * of bytes), the provider's request id, the payload key and the parameters of the run. Ids, times and counts may show.
     */
    @Test
    fun transcriptTypesPrintNoContent() {
        val words = SENTINEL_TEXT.encodeToByteArray()
        val answer = SENTINEL_ANSWER.encodeToByteArray()
        val word = Word(1, 2, SENTINEL_TEXT, speaker = 0)
        val types = listOf(
            TranscriptEntity(
                id = "id-1", recordingId = "id-2", audioSha256 = "ab", deviceId = "device-1", provider = "deepgram", model = "nova-3",
                language = "multi", params = SENTINEL_PARAMS, createdAtMs = 1,
            ),
            TranscriptChunkEntity("id-1", idx = 0, spans = "[]", uploadMs = 1, payloadKey = SENTINEL_KEY, stitch = SENTINEL_SPEAKER),
            ProviderRequestEntity(
                id = "id-1", recordingId = "id-2", deviceId = "device-1", provider = "deepgram", payloadKey = SENTINEL_KEY,
                state = "DONE", uploadMs = 1, providerRequestId = SENTINEL_REQUEST_ID, startedAtMs = 1, responseGz = answer,
            ),
            SpeakerEntity("id-1", "id-2", ordinal = 1, name = SENTINEL_SPEAKER),
            TranscriptSegmentEntity(
                id = 71, transcriptId = "id-1", idx = 0, startMs = 1, endMs = 2, speakerId = "id-3", text = SENTINEL_TEXT, words = words,
                machineText = SENTINEL_TEXT, machineWords = words,
            ),
            TranscriptEditEntity("id-1", "id-2", 1, 2, SENTINEL_TEXT, SENTINEL_EDIT, batchId = "id-4", hlc = "1"),
            TranscriptLineRow(71, idx = 0, startMs = 1, endMs = 2, speakerId = "id-3", text = SENTINEL_TEXT, edited = true),
            Line(1, 2, speaker = 0, SENTINEL_TEXT, listOf(WordBorder(0, 4, 1, 2))),
            word,
            Utterance(listOf(word)),
        )
        val hidden = ALL_SENTINELS + listOf(words, answer).map { it.joinToString() }
        for (v in types) {
            val name = v::class.simpleName!!
            val text = v.toString()
            assertEquals(emptyList(), hidden.filter { it in text }, "$name prints what it holds")
            assertTrue(text.startsWith("$name("), "$name still says what it is")
            when (v) {
                is TranscriptSegmentEntity, is TranscriptLineRow -> assertTrue("id=71" in text, "$name still names its row")
                is Line, is Word, is Utterance -> Unit
                else -> assertTrue("id-1" in text, "$name still names its row")
            }
        }
    }

    private companion object {
        const val S = SENTINEL_TITLE
    }
}
