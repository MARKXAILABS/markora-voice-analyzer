package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** Runs, their parts, speakers, lines and edits (D-11). A list query never selects the word blobs. */
@Dao
interface TranscriptDao {
    @Insert
    suspend fun insertRun(run: TranscriptEntity)

    @Insert
    suspend fun insertPart(part: TranscriptChunkEntity)

    @Insert
    suspend fun insertSpeakers(speakers: List<SpeakerEntity>)

    @Insert
    suspend fun insertLines(lines: List<TranscriptSegmentEntity>)

    @Insert
    suspend fun insertEdits(edits: List<TranscriptEditEntity>)

    /** Ends a run, once, and makes it current. Runs in the transaction that writes its lines: whole or absent (T-12). */
    @Query("UPDATE transcript SET completedAtMs = :nowMs, activeHlc = :activeHlc WHERE id = :id AND completedAtMs IS NULL")
    suspend fun complete(id: String, nowMs: Long, activeHlc: String): Int

    /** The greatest stamp in any of the eight HLC columns, those of the library (v1) and of the transcripts; null when there is none. */
    @Query(
        """SELECT MAX(hlc) FROM (
             SELECT MAX(userTitleHlc) AS hlc FROM recording UNION ALL SELECT MAX(folderHlc) FROM recording
             UNION ALL SELECT MAX(nameHlc) FROM folder UNION ALL SELECT MAX(deletedHlc) FROM folder
             UNION ALL SELECT MAX(activeHlc) FROM transcript UNION ALL SELECT MAX(nameHlc) FROM speaker
             UNION ALL SELECT MAX(hlc) FROM transcript_edit UNION ALL SELECT MAX(revokedHlc) FROM transcript_edit)""",
    )
    suspend fun greatestHlc(): String?

    @Query("SELECT * FROM transcript WHERE id = :id")
    suspend fun get(id: String): TranscriptEntity?

    @Query(
        """SELECT * FROM transcript WHERE recordingId = :recordingId AND completedAtMs IS NOT NULL
           ORDER BY activeHlc DESC LIMIT 1""",
    )
    suspend fun currentRun(recordingId: String): TranscriptEntity?

    /** Which run [currentRun] would give, and whether one is on its way: always one row, again after every change of a run or a job. */
    @Query(
        """SELECT (SELECT id FROM transcript WHERE recordingId = :recordingId AND completedAtMs IS NOT NULL
             ORDER BY activeHlc DESC LIMIT 1) AS runId,
           EXISTS (SELECT 1 FROM job WHERE recordingId = :recordingId AND kind = 'TRANSCRIBE'
             AND state IN ('QUEUED', 'RUNNING', 'WAITING_REMOTE')) AS onItsWay""",
    )
    fun observeCurrentRun(recordingId: String): Flow<CurrentRun>

    /** The run a device already has for the same audio of a recording and the same settings, completed or not. */
    @Query(
        """SELECT * FROM transcript WHERE recordingId = :recordingId AND deviceId = :deviceId
           AND audioSha256 = :audioSha256 AND params = :params ORDER BY rowid LIMIT 1""",
    )
    suspend fun sameRun(recordingId: String, deviceId: String, audioSha256: String, params: String): TranscriptEntity?

    @Query("SELECT * FROM transcript_chunk WHERE transcriptId = :transcriptId ORDER BY idx")
    suspend fun parts(transcriptId: String): List<TranscriptChunkEntity>

    @Query("SELECT * FROM speaker WHERE recordingId = :recordingId ORDER BY ordinal, id")
    suspend fun speakers(recordingId: String): List<SpeakerEntity>

    @Query(
        """SELECT id, idx, startMs, endMs, speakerId, text, machineText IS NOT NULL AS edited
           FROM transcript_segment WHERE transcriptId = :transcriptId ORDER BY idx""",
    )
    suspend fun lines(transcriptId: String): List<TranscriptLineRow>

    /** The packed words of one line. */
    @Query("SELECT words FROM transcript_segment WHERE id = :lineId")
    suspend fun words(lineId: Long): ByteArray?

    /** Every edit of a recording, revoked ones too, in the order they apply. */
    @Query("SELECT * FROM transcript_edit WHERE recordingId = :recordingId ORDER BY hlc, startMs, id")
    suspend fun edits(recordingId: String): List<TranscriptEditEntity>
}

data class CurrentRun(val runId: String?, val onItsWay: Boolean)

/** One line for a list: no word blobs. */
data class TranscriptLineRow(
    val id: Long,
    val idx: Int,
    val startMs: Long,
    val endMs: Long,
    val speakerId: String?,
    val text: String,
    val edited: Boolean,
) {
    override fun toString() =
        "TranscriptLineRow(id=$id, idx=$idx, startMs=$startMs, endMs=$endMs, speakerId=$speakerId, chars=${text.length}, edited=$edited)"
}
