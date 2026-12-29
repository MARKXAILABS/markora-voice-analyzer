package com.markxailabs.markora.db

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Schema v2 (D-11, D-13): six tables beside v1's seven, none of which changes. The same conventions: TEXT ids are
 * UUIDv7, enums are stored by `name`, every FK is indexed and RESTRICT. Every time is original audio time in ms unless
 * the name says otherwise. Frozen once `2.json` is on main. Types that hold words, names or answers print neither (T-17).
 */

/** One run. The current run of a recording is its completed one with the greatest [activeHlc]. */
@Entity(
    tableName = "transcript",
    indices = [Index(value = ["recordingId"]), Index(value = ["audioSha256"])],
    foreignKeys = [
        ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class TranscriptEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val audioSha256: String,
    val deviceId: String,
    val provider: String,
    val model: String,
    val language: String,
    /** The canonical query: sorted, without `tag` (D-02). From Phase 4 on it holds the user's key terms, so it is not printed. */
    val params: String,
    val createdAtMs: Long,
    val completedAtMs: Long? = null,
    val activeHlc: String? = null,
) {
    override fun toString() = "TranscriptEntity(id=$id, recordingId=$recordingId, deviceId=$deviceId, provider=$provider, model=$model, " +
        "language=$language, createdAtMs=$createdAtMs, completedAtMs=$completedAtMs, activeHlc=$activeHlc)"
}

/** One part of a run's cutting plan, saved before the part is sent (D-07). */
@Entity(
    tableName = "transcript_chunk",
    primaryKeys = ["transcriptId", "idx"],
    indices = [Index(value = ["payloadKey"])],
    foreignKeys = [
        ForeignKey(TranscriptEntity::class, ["id"], ["transcriptId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class TranscriptChunkEntity(
    val transcriptId: String,
    val idx: Int,
    /** JSON list of role, start and end; it builds the upload, maps its times back and names the payload. */
    val spans: String,
    val uploadMs: Long,
    val payloadKey: String,
    /** JSON: the seam with the part before, and label to speaker with the evidence. */
    val stitch: String? = null,
) {
    override fun toString() = "TranscriptChunkEntity(transcriptId=$transcriptId, idx=$idx, uploadMs=$uploadMs, stitched=${stitch != null})"
}

/** The money ledger (D-01): one row per submission, never reused. [state] is a [ProviderRequestState] name. */
@Entity(
    tableName = "provider_request",
    indices = [Index(value = ["recordingId"]), Index(value = ["payloadKey"]), Index(value = ["resubmitOfId"])],
    foreignKeys = [
        ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(ProviderRequestEntity::class, ["id"], ["resubmitOfId"], onDelete = ForeignKey.RESTRICT),
    ],
)
class ProviderRequestEntity(
    @PrimaryKey val id: String,
    /**
     * The recording whose job sent this: its cost is the sum over the rows that name it. [payloadKey] cannot say it, because
     * a part that is planned again gets a new key and a duplicate shares it.
     */
    val recordingId: String,
    val deviceId: String,
    val provider: String,
    val payloadKey: String,
    val state: String,
    /** The submission this one repeats: the bound on automatic re-sends is read from it (D-06). */
    val resubmitOfId: String? = null,
    /** The user's yes to one more send, set once on the row it answers. */
    val agreedAtMs: Long? = null,
    val uploadMs: Long,
    val costMicroUsd: Long? = null,
    val providerRequestId: String? = null,
    val httpStatus: Int? = null,
    val errorKind: String? = null,
    val startedAtMs: Long,
    val sentAtMs: Long? = null,
    val endedAtMs: Long? = null,
    /** The provider's exact answer, gzipped (D-13). No list query selects it. */
    val responseGz: ByteArray? = null,
) {
    override fun toString() = "ProviderRequestEntity(id=$id, state=$state, resubmitOfId=$resubmitOfId, agreedAtMs=$agreedAtMs, " +
        "uploadMs=$uploadMs, httpStatus=$httpStatus, errorKind=$errorKind, startedAtMs=$startedAtMs, sentAtMs=$sentAtMs, " +
        "endedAtMs=$endedAtMs, answerBytes=${responseGz?.size})"
}

/** A person in one recording, across its runs. [ordinal] is not unique: two devices may both have a "Speaker 2". */
@Entity(
    tableName = "speaker",
    indices = [Index(value = ["recordingId"])],
    foreignKeys = [
        ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class SpeakerEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val ordinal: Int,
    val name: String? = null,
    val nameHlc: String? = null,
) {
    override fun toString() = "SpeakerEntity(id=$id, recordingId=$recordingId, ordinal=$ordinal, named=${name != null})"
}

/** One line. [words] packs four little-endian Int32 per word: start and end character in [text], start and end ms. */
@Entity(
    tableName = "transcript_segment",
    indices = [Index(value = ["transcriptId", "idx"], unique = true), Index(value = ["speakerId"])],
    foreignKeys = [
        ForeignKey(TranscriptEntity::class, ["id"], ["transcriptId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(SpeakerEntity::class, ["id"], ["speakerId"], onDelete = ForeignKey.RESTRICT),
    ],
)
class TranscriptSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transcriptId: String,
    val idx: Int,
    val startMs: Long,
    val endMs: Long,
    val speakerId: String?,
    val text: String,
    val words: ByteArray,
    /** What the provider wrote, kept from the first edit on. */
    val machineText: String? = null,
    val machineWords: ByteArray? = null,
) {
    override fun toString() = "TranscriptSegmentEntity(id=$id, transcriptId=$transcriptId, idx=$idx, startMs=$startMs, endMs=$endMs, " +
        "speakerId=$speakerId, chars=${text.length}, words=${words.size / 16}, edited=${machineText != null})"
}

/** A correction by the user, tied to audio time and to the recording, so it outlives a run (D-12). */
@Entity(
    tableName = "transcript_edit",
    indices = [Index(value = ["recordingId"])],
    foreignKeys = [
        ForeignKey(RecordingEntity::class, ["id"], ["recordingId"], onDelete = ForeignKey.RESTRICT),
    ],
)
data class TranscriptEditEntity(
    @PrimaryKey val id: String,
    val recordingId: String,
    val startMs: Long,
    val endMs: Long,
    val beforeText: String,
    val afterText: String,
    val batchId: String,
    val hlc: String,
    val revokedHlc: String? = null,
) {
    override fun toString() = "TranscriptEditEntity(id=$id, recordingId=$recordingId, startMs=$startMs, endMs=$endMs, " +
        "batchId=$batchId, revoked=${revokedHlc != null})"
}
