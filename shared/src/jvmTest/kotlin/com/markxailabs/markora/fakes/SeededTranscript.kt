package com.markxailabs.markora.fakes

import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SpeakerEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.WordBorder
import kotlin.random.Random

/**
 * A made-up transcript of 30 hours: 31,000 lines in English, Hindi and both mixed, by eight speakers, the same at every run.
 * Its lines are everyday words put in a random order. Nobody said them, and there is no name in them.
 *
 * Only for a database made for a test, never the app's own vault. The same data goes onto the Fold for its timing (03-24):
 * 03-38 writes it on the Mac into a database file of its own, and a screen that is only in the debug app opens that file.
 * That is why nothing here is a JVM-only type.
 */
object SeededTranscript {
    const val RECORDING_ID = "seeded-30-hours"
    const val RUN_ID = "seeded-run"
    const val LINES = 31_000
    const val DURATION_MS = 30 * 3_600_000L
    private const val SPEAKERS = 8

    private val ENGLISH = ("the a this that we they it is was will can should next last new small long early late week month morning table paper " +
        "number plan list door window water road garden team report meeting answer question before after with without about under " +
        "near start stop send write read open close move carry count check again slowly today tomorrow").split(' ')
    private val HINDI = ("यह वह हम वे है था होगा सकते चाहिए अगला पिछला नया छोटा लंबा जल्दी देर सप्ताह महीना सुबह मेज़ काग़ज़ संख्या योजना सूची दरवाज़ा " +
        "खिड़की पानी सड़क बग़ीचा रिपोर्ट बैठक उत्तर प्रश्न पहले बाद साथ बिना नीचे पास शुरू बंद भेजना लिखना पढ़ना खोलना गिनना फिर धीरे आज कल और लेकिन").split(' ')

    /** One line about every three and a half seconds, most of 3 to 14 words, one in a hundred of 60: the longest a line gets. */
    fun lines(): List<TranscriptSegmentEntity> {
        val random = Random(30)
        var speaker = 1
        return List(LINES) { i ->
            val startMs = i * DURATION_MS / LINES
            val endMs = (i + 1) * DURATION_MS / LINES - 200
            if (random.nextInt(5) < 2) speaker = 1 + random.nextInt(SPEAKERS)
            val from = when (i % 3) {
                0 -> ENGLISH
                1 -> HINDI
                else -> ENGLISH + HINDI
            }
            val words = List(if (random.nextInt(100) == 0) 60 else random.nextInt(3, 15)) { from.random(random) }
            var at = 0
            val borders = words.mapIndexed { n, word ->
                fun time(border: Int) = startMs + (endMs - startMs) * border / words.size
                WordBorder(at, at + word.length, time(n), time(n + 1)).also { at += word.length + 1 }
            }
            TranscriptSegmentEntity(
                transcriptId = RUN_ID, idx = i, startMs = startMs, endMs = endMs, speakerId = speakerId(speaker),
                text = words.joinToString(" "), words = PackedWords.encode(borders),
            )
        }
    }

    /** Writes the recording, its speakers and the completed run with all [lines] through the real DAOs. */
    suspend fun writeTo(db: VaultDatabase) {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = RECORDING_ID, sourceKind = "IMPORT", sourceAccountId = null, sourceKey = RECORDING_ID, title = "Thirty hours", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = DURATION_MS, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
            ),
        )
        val runs = db.transcriptDao()
        runs.insertSpeakers(List(SPEAKERS) { SpeakerEntity(speakerId(it + 1), RECORDING_ID, it + 1) })
        runs.insertRun(
            TranscriptEntity(
                id = RUN_ID, recordingId = RECORDING_ID, audioSha256 = "seeded", deviceId = "seeded-device", provider = "deepgram", model = "nova-3",
                language = "multi", params = "seeded", createdAtMs = 1,
            ),
        )
        runs.insertLines(lines())
        check(runs.complete(RUN_ID, nowMs = 2, activeHlc = "1") == 1)
    }

    private fun speakerId(ordinal: Int) = "$RECORDING_ID-s$ordinal"
}
