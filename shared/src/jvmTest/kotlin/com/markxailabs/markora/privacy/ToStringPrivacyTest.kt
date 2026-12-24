package com.markxailabs.markora.privacy

import com.markxailabs.markora.db.DriveInboxItemEntity
import com.markxailabs.markora.db.FolderEntity
import com.markxailabs.markora.db.LibraryRow
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.ui.library.LibraryUiState
import com.markxailabs.markora.ui.settings.WatchedFolderRow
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
        progressDone = null, progressTotal = null,
    )

    @Test
    fun noTypeThatHoldsUserTextPrintsIt() {
        val drive = DriveInboxItemEntity(S, null, null, 1, "id-1", "IMPORTED", null, 1)
        for (v in listOf(folder, recording, row, drive, LibraryUiState(emptyList(), selectedId = "id-1", title = S), WatchedFolderRow(S))) {
            val text = v.toString()
            assertTrue(S !in text, "${v::class.simpleName} prints user text")
            assertTrue(v::class.simpleName!! in text, "still says what it is")
            if (v !is WatchedFolderRow) assertTrue("id-1" in text, "${v::class.simpleName} still names its row")
        }
    }

    @Test
    fun equalityStillSeesTheHiddenText() {
        assertEquals(row, row.copy())
        assertNotEquals(row, row.copy(title = "other"))
        assertNotEquals(folder, folder.copy(name = "other"))
        assertNotEquals(WatchedFolderRow(S), WatchedFolderRow("other"))
    }

    private companion object {
        const val S = SENTINEL_TITLE
    }
}
