package com.markxailabs.markora.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** Which of a recording's runs is the current one (#c-02-schema): the end of every statement that looks for it, so there is one answer. */
internal const val CURRENT_RUN = "completedAtMs IS NOT NULL ORDER BY activeHlc DESC LIMIT 1"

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

    @Query("SELECT * FROM transcript WHERE recordingId = :recordingId AND $CURRENT_RUN")
    suspend fun currentRun(recordingId: String): TranscriptEntity?

    /** Which run [currentRun] would give, and whether one is on its way: always one row, again after every change of a run or a job. */
    @Query(
        """SELECT (SELECT id FROM transcript WHERE recordingId = :recordingId AND $CURRENT_RUN) AS runId,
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

    /** The user chose a run that is there already. Its new stamp makes it the current one; nothing else of it changes (D-02). */
    @Query("UPDATE transcript SET activeHlc = :activeHlc WHERE id = :id AND completedAtMs IS NOT NULL")
    suspend fun makeCurrent(id: String, activeHlc: String): Int

    /**
     * Whether this device has the paid answers for this audio and these settings: a completed run of any recording with the
     * same audio, or one whose every part is answered though its lines are not there. A part that is not planned yet counts
     * as missing.
     */
    @Query(
        """SELECT EXISTS (SELECT 1 FROM transcript t WHERE t.deviceId = :deviceId AND t.audioSha256 = :audioSha256 AND t.params = :params
             AND (t.completedAtMs IS NOT NULL OR EXISTS (SELECT 1 FROM job j
               WHERE j.kind = 'TRANSCRIBE' AND j.dedupeKey = t.id AND j.progressTotal > 0 AND j.progressTotal = (
                 SELECT COUNT(*) FROM transcript_chunk c WHERE c.transcriptId = t.id AND EXISTS (SELECT 1 FROM provider_request p
                   WHERE p.deviceId = t.deviceId AND p.payloadKey = c.payloadKey AND p.state = 'DONE')))))""",
    )
    suspend fun isPaid(deviceId: String, audioSha256: String, params: String): Boolean

    /**
     * Every run of this device for a recording, the one that speaks for it first ([RUN_ORDER]), again after each change of a run, a
     * job, a part or a request (#c-10-screen). Only this device's runs have a job here. The insertion alone is not the order:
     * asking again wakes up the run that is there, and the one that failed after it would hide it. The newest request of a run is
     * the one inserted last, never by a clock.
     */
    @Query(
        """SELECT t.id AS transcriptId, t.language, t.completedAtMs, x.state AS jobState, x.errorKind AS jobErrorKind,
             x.errorDetail IS NOT NULL AS localFault, x.nextRunAtMs,
             COALESCE(x.progressDone, 0) AS partsDone, COALESCE(x.progressTotal, 0) AS partsTotal,
             (SELECT COUNT(*) FROM transcript_chunk c WHERE c.transcriptId = t.id) AS partsPlanned,
             (SELECT COALESCE(SUM(c.uploadMs), 0) FROM transcript_chunk c WHERE c.transcriptId = t.id) AS uploadMsPlanned,
             (SELECT c.spans FROM transcript_chunk c WHERE c.transcriptId = t.id ORDER BY c.idx DESC LIMIT 1) AS lastSpans,
             p.state AS requestState, p.httpStatus AS requestHttpStatus, p.resubmitOfId AS requestResubmitOfId, p.uploadMs AS requestUploadMs
           FROM transcript t
           JOIN job x ON x.kind = 'TRANSCRIBE' AND x.dedupeKey = t.id
           LEFT JOIN provider_request p ON p.rowid = (SELECT MAX(q.rowid) FROM provider_request q WHERE q.deviceId = t.deviceId
             AND q.payloadKey IN (SELECT c.payloadKey FROM transcript_chunk c WHERE c.transcriptId = t.id))
           WHERE t.recordingId = :recordingId ORDER BY $RUN_ORDER""",
    )
    fun observeRuns(recordingId: String): Flow<List<TranscriptRunRow>>

    @Query("SELECT * FROM transcript_chunk WHERE transcriptId = :transcriptId ORDER BY idx")
    suspend fun parts(transcriptId: String): List<TranscriptChunkEntity>

    /** Any run's part with this key: the key is made of the audio, the spans and the settings, so all of them are the same upload. */
    @Query("SELECT * FROM transcript_chunk WHERE payloadKey = :payloadKey LIMIT 1")
    suspend fun partWithKey(payloadKey: String): TranscriptChunkEntity?

    /** Gives a part another plan in its place, after a timeout: 1, or 0 when it no longer has the key [oldKey]. */
    @Query(
        """UPDATE transcript_chunk SET spans = :spans, uploadMs = :uploadMs, payloadKey = :payloadKey
           WHERE transcriptId = :transcriptId AND idx = :idx AND payloadKey = :oldKey""",
    )
    suspend fun replanPart(transcriptId: String, idx: Int, oldKey: String, spans: String, uploadMs: Long, payloadKey: String): Int

    /** How the part was joined, for later questions about it. Runs in the transaction that writes the lines. */
    @Query("UPDATE transcript_chunk SET stitch = :stitch WHERE transcriptId = :transcriptId AND idx = :idx")
    suspend fun setStitch(transcriptId: String, idx: Int, stitch: String): Int

    @Query("SELECT * FROM speaker WHERE recordingId = :recordingId ORDER BY ordinal, id")
    suspend fun speakers(recordingId: String): List<SpeakerEntity>

    @Query("SELECT * FROM speaker WHERE id = :id")
    suspend fun speaker(id: String): SpeakerEntity?

    /** 1, or 0 when nobody has this [id] or the name is this one already. Null: the speaker has only its number. */
    @Query("UPDATE speaker SET name = :name, nameHlc = :hlc WHERE id = :id AND name IS NOT :name")
    suspend fun rename(id: String, name: String?, hlc: String): Int

    /**
     * `edited` is whether the text is another one than the machine's (D-16). That a machine text is kept does not say so: it
     * stays for good once a line was changed, also after the change was taken back.
     */
    @Query(
        """SELECT id, idx, startMs, endMs, speakerId, text, machineText IS NOT NULL AND text IS NOT machineText AS edited
           FROM transcript_segment WHERE transcriptId = :transcriptId ORDER BY idx""",
    )
    suspend fun lines(transcriptId: String): List<TranscriptLineRow>

    /** The lines of a run with everything in them. */
    @Query("SELECT * FROM transcript_segment WHERE transcriptId = :transcriptId ORDER BY idx")
    suspend fun segments(transcriptId: String): List<TranscriptSegmentEntity>

    @Query("SELECT t.* FROM transcript t JOIN transcript_segment s ON s.transcriptId = t.id WHERE s.id = :lineId")
    suspend fun runOfLine(lineId: Long): TranscriptEntity?

    /** What a line shows. What the machine said is kept by the first change of each column, and by no later one (#c-03-triggers). */
    @Query(
        """UPDATE transcript_segment SET machineText = COALESCE(machineText, text), machineWords = COALESCE(machineWords, words),
             text = :text, words = :words WHERE id = :id""",
    )
    suspend fun rewrite(id: Long, text: String, words: ByteArray): Int

    /** Takes an edit out of force, once: 1, or 0 when it is so already. */
    @Query("UPDATE transcript_edit SET revokedHlc = :hlc WHERE id = :id AND revokedHlc IS NULL")
    suspend fun revoke(id: String, hlc: String): Int

    /**
     * Who speaks when in the current run, by start, or in the last one before it that heard anybody: a run without a voice must
     * not cost the recording its names. No text: the voices of a new run are compared with it, by time alone.
     */
    @Query(
        """SELECT speakerId, startMs, endMs FROM transcript_segment WHERE speakerId IS NOT NULL AND transcriptId = (
             SELECT id FROM transcript t WHERE recordingId = :recordingId
               AND EXISTS (SELECT 1 FROM transcript_segment s WHERE s.transcriptId = t.id AND s.speakerId IS NOT NULL) AND $CURRENT_RUN)
           ORDER BY idx""",
    )
    suspend fun talk(recordingId: String): List<TalkRow>

    /** How many of the user's speaker names a run shows. */
    @Query("SELECT COUNT(*) FROM speaker WHERE name IS NOT NULL AND id IN (SELECT speakerId FROM transcript_segment WHERE transcriptId = :transcriptId)")
    suspend fun namesIn(transcriptId: String): Int

    /** The packed words of one line. */
    @Query("SELECT words FROM transcript_segment WHERE id = :lineId")
    suspend fun words(lineId: Long): ByteArray?

    /** Every edit of a recording, revoked ones too, in the order they apply. */
    @Query("SELECT * FROM transcript_edit WHERE recordingId = :recordingId ORDER BY hlc, startMs, id")
    suspend fun edits(recordingId: String): List<TranscriptEditEntity>

    @Query("SELECT COUNT(*) FROM transcript_edit WHERE recordingId = :recordingId AND revokedHlc IS NULL")
    suspend fun editsInForce(recordingId: String): Int

    /** Whether there is an act on the text to take back. One that was taken back counts: taking it back is an act too. */
    @Query("SELECT EXISTS (SELECT 1 FROM transcript_edit WHERE recordingId = :recordingId)")
    fun observeChanged(recordingId: String): Flow<Boolean>
}

data class CurrentRun(val runId: String?, val onItsWay: Boolean)

data class TalkRow(val speakerId: String, val startMs: Long, val endMs: Long)

/**
 * What the transcript card and the badge know about one run (#c-10-screen, D-14): stored values, so nothing has to be guessed
 * from an error word.
 */
data class TranscriptRunRow(
    val transcriptId: String,
    val language: String,
    val completedAtMs: Long?,
    /** A `JobState` name. */
    val jobState: String,
    /** A `JobErrorKind` name. */
    val jobErrorKind: String?,
    /** This device failed, not the network and not Deepgram. */
    val localFault: Boolean,
    val nextRunAtMs: Long,
    val partsDone: Long,
    val partsTotal: Long,
    /** The parts that have their place in the cutting plan; the others were never sent. */
    val partsPlanned: Long,
    val uploadMsPlanned: Long,
    /** The spans of the last planned part: the plan goes on after them. */
    val lastSpans: String?,
    /** The newest request for a part of this run, by the order of insertion. A `ProviderRequestState` name. */
    val requestState: String?,
    val requestHttpStatus: Int?,
    /** Not null: it repeats this request. */
    val requestResubmitOfId: String?,
    val requestUploadMs: Long?,
)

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
