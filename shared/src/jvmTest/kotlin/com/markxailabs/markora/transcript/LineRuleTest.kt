package com.markxailabs.markora.transcript

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** C-09, D-11: how Deepgram's words become the lines that are stored and shown. Its words are not clean (03-RESEARCH, pitfall 8). */
class LineRuleTest {
    private fun word(text: String, startMs: Long = 0, endMs: Long = startMs + 100, speaker: Int? = 0) = Word(startMs, endMs, text, speaker)

    private fun lines(vararg utterances: List<Word>): List<Line> = linesOf(utterances.map(::Utterance))

    /** [n] words, 100 ms each; those at the 1-based places in [ends] end a sentence. */
    private fun run(n: Int, vararg ends: Int, mark: String = "."): List<Word> =
        (1..n).map { word("w$it" + if (it in ends) mark else "", it * 100L) }

    private fun sizes(vararg utterances: List<Word>): List<Int> = lines(*utterances).map { it.words.size }

    @Test
    fun mixedSpeakersSplit() {
        val mixed = listOf(word("Shall", 0), word("we?", 100), word("Yes.", 200, speaker = 1), word("Good.", 300))
        val got = lines(mixed, listOf(word("Then", 400), word("go.", 500)))
        assertEquals(listOf("Shall we?", "Yes.", "Good.", "Then go."), got.map { it.text })
        assertEquals(listOf<Int?>(0, 1, 0, 0), got.map { it.speaker })
        assertEquals(listOf(0L to 200L, 200L to 300L, 300L to 400L, 400L to 600L), got.map { it.startMs to it.endMs })
    }

    @Test
    fun longLineSplitsAtSentence() {
        assertEquals(listOf(60), sizes(run(60, 20)), "60 words stay together")
        assertEquals(listOf(60, 1), sizes(run(61)), "no sentence end: cut at 60")
        assertEquals(listOf(45, 55), sizes(run(100, 20, 45)), "the last sentence end within 60 words")
        assertEquals(listOf(60, 10), sizes(run(70, 60, 61)), "a sentence end at word 60 counts")
        assertEquals(listOf(60, 10), sizes(run(70, 61)), "one at word 61 does not")
        assertEquals(listOf(60, 60, 10), sizes(run(130)))
        for (mark in listOf("?", "!", "…", "।", "॥", ".\"", "।”", "?)")) {
            assertEquals(listOf(30, 40), sizes(run(70, 30, mark = mark)), "sentence end $mark")
        }
        val long = run(100, 45)
        assertEquals(long.joinToString(" ") { it.text }, lines(long).joinToString(" ") { it.text }, "no word is lost")
    }

    @Test
    fun backwardStartsClamped() {
        val got = lines(
            listOf(word("a", 1000, 1300), word("b", 900, 950), word("c", 1200, 1100)),
            listOf(word("d", 800, 1500)),
            listOf(word("e", 950, 1600)),
        )
        assertEquals(listOf(1000L to 1300L, 1000L to 1500L, 1000L to 1600L), got.map { it.startMs to it.endMs })
        assertEquals(listOf(1000L to 1300L, 1000L to 1000L, 1200L to 1200L), got[0].words.map { it.startMs to it.endMs })
        assertEquals(listOf(1000L to 1500L), got[1].words.map { it.startMs to it.endMs })

        // Two people at once: the second line keeps its own times, although the first one ends later.
        val both = lines(listOf(word("long", 0), word("talk", 9_000)), listOf(word("aside", 4_000, speaker = 1)))
        assertEquals(listOf(0L to 9_100L, 4_000L to 4_100L), both.map { it.startMs to it.endMs })
        assertEquals(listOf(0L), lines(listOf(word("early", -50, 40))).map { it.startMs }, "never before the recording")
    }

    @Test
    fun emptyAndZeroLengthWords() {
        val got = lines(
            listOf(word("a", 100), word("", 150, speaker = 1), word("b", 200, 200), word("  ", 250)),
            listOf(word("", 300)),
            emptyList(),
        )
        assertEquals(listOf("a b"), got.map { it.text }, "a word without text leaves no gap, no line and no split")
        assertEquals(listOf(100L to 200L, 200L to 200L), got[0].words.map { it.startMs to it.endMs }, "a word without length stays")
        assertEquals(emptyList(), lines())
    }

    @Test
    fun equalTimesKeepOrder() {
        val got = lines(
            listOf(word("one", 500), word("two", 500), word("three", 500)),
            listOf(word("four", 500, speaker = 1)),
            listOf(word("five", 500)),
        )
        assertEquals(listOf("one two three", "four", "five"), got.map { it.text })
        assertEquals(listOf(500L, 500L, 500L), got.map { it.startMs })
    }

    /** Three of the offered languages write their words without spaces (03-RESEARCH, pitfall 12). The borders are the same either way. */
    @Test
    fun noSpaceLanguages() {
        assertEquals(listOf("zh-CN", "zh-TW", "ja", "th"), SttLanguages.ALL.map { it.code }.filterNot(SttLanguages::joinsWithSpace))
        assertTrue(SttLanguages.joinsWithSpace("multi"))
        val words = listOf(word("今天", 0), word("天气", 100), word("好。", 200))
        for (code in listOf("zh-CN", "zh-TW", "ja", "th", "hi", "en", "ko")) {
            val joins = SttLanguages.joinsWithSpace(code)
            val got = linesOf(listOf(Utterance(words)), joins).single()
            assertEquals(if (joins) "今天 天气 好。" else "今天天气好。", got.text, code)
            assertEquals(words.map { it.text }, got.words.map { got.text.substring(it.charStart, it.charEnd) }, code)
            assertEquals(listOf(got), linesOf(sequenceOf(Utterance(words)), joins).toList(), code)
        }
        assertEquals("今天 天气 好。", lines(words).single().text, "a caller that says nothing gets spaces")
    }

    @Test
    fun missingSpeaker() {
        assertEquals(listOf<Int?>(null), lines(listOf(word("a", speaker = null), word("b", speaker = null))).map { it.speaker })
        val got = lines(listOf(word("a"), word("b", speaker = null), word("c")))
        assertEquals(listOf(0, null, 0), got.map { it.speaker }, "no label is never guessed to be a neighbour's")
        assertEquals(listOf("a", "b", "c"), got.map { it.text })
    }

    @Test
    fun packedWordsRoundTrip() {
        // Matras and a nukta as separate code points, a decomposed é, an emoji of several UTF-16 units.
        val said = listOf("ज़रूरी", "कि", "फ़ोन", "cafe\u0301", "👩🏽‍💻", "ok।")
        val got = lines(said.mapIndexed { i, s -> word(s, i * 1000L, i * 1000L + 700) })
        assertEquals(listOf(said.joinToString(" ")), got.map { it.text }, "stored as it came, never normalised")

        val bytes = PackedWords.encode(got[0].words)
        val back = PackedWords.decode(bytes)
        assertEquals(got[0].words, back)
        assertEquals(said, back.map { got[0].text.substring(it.charStart, it.charEnd) })
        assertEquals(said.indices.map { it * 1000L to it * 1000L + 700 }, back.map { it.startMs to it.endMs })

        // The stored form (C-02): four little-endian Int32 per word.
        val raw = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        val second = said[0].length + 1
        assertEquals(said.size * 16, bytes.size)
        assertEquals(listOf(second, second + said[1].length, 1000, 1700), (4..7).map { raw[it] })
    }

    @Test
    fun packedWordsRefuseWhatDoesNotFit() {
        val long = WordBorder(0, 1, 108_000_000, 108_000_100) // hour 30
        assertEquals(listOf(long), PackedWords.decode(PackedWords.encode(listOf(long))))
        assertFailsWith<IllegalArgumentException> { PackedWords.encode(listOf(WordBorder(0, 1, 0, Int.MAX_VALUE + 1L))) }
        assertFailsWith<IllegalArgumentException> { PackedWords.decode(ByteArray(17)) }
    }

    @Test
    fun noTypePrintsItsText() {
        val said = Word(1200, 1300, "sentinel", 3)
        val line = Line(1200, 1300, 3, "sentinel", listOf(WordBorder(0, 8, 1200, 1300)))
        for (v in listOf(said, Utterance(listOf(said)), line)) {
            assertTrue("sentinel" !in v.toString(), "${v::class.simpleName} prints text")
            assertTrue(v::class.simpleName!! in v.toString() && "1200" in v.toString(), "it still says what and when")
        }
    }
}
