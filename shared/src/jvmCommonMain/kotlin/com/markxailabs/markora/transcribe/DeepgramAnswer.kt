package com.markxailabs.markora.transcribe

import com.markxailabs.markora.transcript.Utterance
import com.markxailabs.markora.transcript.Word
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the app reads from one answer of Deepgram. Times are ms of the uploaded file. */
class DeepgramAnswer(val durationMs: Long, val utterances: List<Utterance>) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Throws an [IllegalArgumentException] (a `SerializationException` is one) when [bytes] are not such an answer. Its
         * message can quote the transcript, so only its class name may be logged. Unknown keys are ignored and a word
         * without a speaker has none, but an answer that names words outside its utterances is refused: the lines are made
         * from the utterances, and it would pass for a recording without speech.
         */
        fun parse(bytes: ByteArray): DeepgramAnswer {
            val raw = json.decodeFromString<Raw>(bytes.decodeToString())
            val utterances = raw.results.utterances.map { u ->
                Utterance(u.words.map { Word(ms(it.start), ms(it.end), it.punctuated ?: it.word, it.speaker) })
            }
            val anyWord = raw.results.channels.any { c -> c.alternatives.any { it.words.isNotEmpty() } }
            require(!anyWord || utterances.any { it.words.isNotEmpty() }) { "words without utterances" }
            return DeepgramAnswer(ms(raw.metadata.duration), utterances)
        }

        private fun ms(seconds: Double): Long = Math.round(seconds * 1000)
    }

    // Plain classes: their text must not print (#c-15-privacy).
    @Serializable
    private class Raw(val metadata: Metadata, val results: Results)

    @Serializable
    private class Metadata(val duration: Double)

    @Serializable
    private class Results(val utterances: List<RawUtterance>, val channels: List<Channel> = emptyList())

    @Serializable
    private class RawUtterance(val words: List<RawWord>)

    @Serializable
    private class Channel(val alternatives: List<Alternative> = emptyList())

    @Serializable
    private class Alternative(val words: List<RawWord> = emptyList())

    @Serializable
    private class RawWord(
        val word: String,
        val start: Double,
        val end: Double,
        @SerialName("punctuated_word") val punctuated: String? = null,
        val speaker: Int? = null,
    )
}
