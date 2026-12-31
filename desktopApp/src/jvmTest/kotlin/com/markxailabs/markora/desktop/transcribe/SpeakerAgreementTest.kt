package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** S-3 (D-08): how the two runs are compared, and that keep or drop follows from the printed numbers alone. */
class SpeakerAgreementTest {
    private val hour = 3_600_000L
    private val repeat = Repeat(originalMs = 0, repeatMs = 2 * hour, lengthMs = hour)

    private fun line(startMs: Long, endMs: Long, who: String?) = SpokenLine(startMs, endMs, who)

    /** The same lines two hours later, each said by [who] of the one who said it first. */
    private fun again(lines: List<SpokenLine>, shiftMs: Long = 0, who: (String?) -> String? = { it }) =
        lines.map { line(it.startMs + 2 * hour + shiftMs, it.endMs + 2 * hour + shiftMs, who(it.speaker)) }

    @Test
    fun agreement() {
        // a talks for 60 s, b for 30 s, c for 10 s, with silence between them.
        val first = listOf(line(0, 60_000, "a"), line(100_000, 130_000, "b"), line(1_000_000, 1_010_000, "c"))
        val between = listOf(line(hour, 2 * hour, "x"))
        fun compare(second: List<SpokenLine>, original: List<SpokenLine> = first) = agreement(original + between + second, repeat)

        assertEquals("100.00", compare(again(first)).percent.toString())
        assertEquals(100_000, compare(again(first)).comparedMs, "silence is not counted, and the hour between is not looked at")
        assertEquals("70.00", compare(again(first) { if (it == "b") "new" else it }).percent.toString(), "b's share")
        assertEquals("30.00", compare(again(first) { when (it) { "a" -> "c"; "c" -> "a"; else -> it } }).percent.toString(), "two swapped")
        assertEquals("60.00", compare(again(first) { if (it == "a") it else null }).percent.toString(), "without a label it is nobody's")
        val unknown = listOf(line(0, 60_000, null))
        assertEquals("0.00", compare(again(unknown), unknown).percent.toString(), "nor is it the same nobody")

        // Where only one of the two hours has a line there is nothing to compare.
        assertEquals("100.00" to 40_000L, compare(again(first).drop(1)).let { it.percent.toString() to it.comparedMs })
        assertEquals("100.00", compare(again(first, shiftMs = 150)).percent.toString(), "borders move from answer to answer")
        assertNull(compare(emptyList()).percent, "nothing to compare is not 0 and not 100")

        // Two people at once, and lines of one person that lie over each other.
        val both = listOf(line(0, 60_000, "a"), line(30_000, 90_000, "b"), line(40_000, 50_000, "b"))
        assertEquals("100.00", compare(again(both), both).percent.toString())
        assertEquals("100.00" to 130_000L, compare(again(both), both.reversed()).let { it.percent.toString() to it.comparedMs }, "in any order")
        // A line over the border of the hour counts only inside it.
        val over = listOf(line(hour - 10_000, hour + 50_000, "a"))
        assertEquals("100.00" to 10_000L, compare(again(over), over).let { it.percent.toString() to it.comparedMs })
        // Never rounded up over the bar: 94.999% is not 95.
        val long = listOf(line(0, 94_999, "a"), line(94_999, 100_000, "b"))
        assertEquals("94.99", compare(again(long) { if (it == "b") "new" else it }, long).percent.toString())
    }

    @Test
    fun theLayoutNamesTheRepeat() {
        val rows = listOf("LAYOUT hour1 0 3600000 0", "LAYOUT hour2 3600000 7200000 0", "LAYOUT hour1 7200000 10800000 0")
        assertEquals(repeat, repeatIn(rows))
        assertNull(repeatIn(rows.dropLast(1)), "nothing is repeated")
        for (bad in listOf("LAYOUT hour1 0 3600000", "LAYOUT hour1 0 x 0", "", "hour1 0 1 0")) assertNull(repeatIn(rows + bad), "'$bad'")
    }

    private fun printed(act: () -> Int): Pair<Int, List<String>> {
        val out = ByteArrayOutputStream()
        val saved = System.out
        System.setOut(PrintStream(out, true))
        val code = try { act() } finally { System.setOut(saved) }
        return code to out.toString().trim().lines()
    }

    private fun run(percent: String?, spans: Int) = VoiceRun("4/4", 254_100, 9, 12_340, false, spans, 3_000_000, percent?.let(::BigDecimal))

    @Test
    fun keepOrDropFollowsTheNumbers() {
        fun go(overlap: VoiceRun?, samples: VoiceRun?): Pair<Int, List<String>> =
            printed { runBlocking { speakers("s3") { name, voiceSamples -> if (name == "s3-samples" && voiceSamples) samples else if (name == "s3-overlap" && !voiceSamples) overlap else error(name) } } }

        val (code, said) = go(run("90.10", 0), run("97.35", 14))
        assertEquals(0, code)
        assertEquals(
            listOf(
                "PROOF s3_overlap_parts_done: 4/4", "PROOF s3_overlap_slowest_part_s: 254.100", "PROOF s3_overlap_speakers: 9",
                "PROOF s3_overlap_longest_gap_s: 12.340", "PROOF s3_overlap_times_go_back: no", "PROOF s3_overlap_sample_spans: 0",
                "PROOF s3_overlap_compared_s: 3000.000", "PROOF s3_overlap_same_voice_pct: 90.10",
            ),
            said.take(8),
        )
        assertEquals(listOf("PROOF s3_samples_sample_spans: 14", "PROOF s3_samples_compared_s: 3000.000", "PROOF s3_samples_same_voice_pct: 97.35", "PROOF samples: keep"), said.takeLast(4))

        for ((overlap, samples, verdict) in listOf(
            Triple("94.99", "95.00", "keep"), Triple("80.00", "94.99", "drop"), Triple("97.00", "97.00", "drop"), Triple("98.00", "96.00", "drop"),
            Triple("96.00", "100.00", "keep"),
        )) assertEquals(0 to "PROOF samples: $verdict", go(run(overlap, 0), run(samples, 3)).let { it.first to it.second.last() }, "$overlap, $samples")

        // Two runs that were the same, or a number that is not there: no verdict.
        for ((overlap, samples) in listOf(run("90.00", 0) to run("97.00", 0), run("90.00", 2) to run("97.00", 2), run(null, 0) to run("97.00", 3), run("90.00", 0) to run(null, 3))) {
            assertEquals(1 to "PROOF samples: not_compared", go(overlap, samples).let { it.first to it.second.last() })
        }
        // A run that did not end stops the mode before the next one is paid for.
        val (failed, half) = go(null, run("97.00", 3))
        assertEquals(1 to "PROOF s3-overlap compared: no", failed to half.last())
        assertTrue(half.none { "samples:" in it })
        assertEquals(1, go(run("90.00", 0), null).first)
    }

    @Test
    fun readFromTheRowsOfTheRun() {
        val folder = Files.createTempDirectory("voices")
        sqlite(
            folder.resolve("vault.db"),
            """
            CREATE TABLE transcript(id, createdAtMs, completedAtMs); INSERT INTO transcript VALUES('old', 1, 2), ('t', 3, 4), ('open', 5, NULL);
            CREATE TABLE transcript_segment(transcriptId, idx, startMs, endMs, speakerId);
            INSERT INTO transcript_segment VALUES('t', 0, 0, 60000, 'a'), ('t', 1, 61000, 91000, 'b'), ('t', 2, 7200000, 7260000, 'a'), ('t', 3, 7261000, 7291000, 'c'), ('old', 0, 0, 9000000, 'z');
            CREATE TABLE transcript_chunk(transcriptId, idx, spans);
            INSERT INTO transcript_chunk VALUES('t', 0, '[{"role":"CORE","srcStartMs":0,"srcEndMs":9}]'),
              ('t', 1, '[{"role":"SAMPLE","srcStartMs":0,"srcEndMs":9},{"role":"SAMPLE","srcStartMs":9,"srcEndMs":18},{"role":"CORE","srcStartMs":0,"srcEndMs":9}]');
            CREATE TABLE provider_request(state, startedAtMs, endedAtMs); INSERT INTO provider_request VALUES('DONE', 1000, 255000), ('DONE', 2000, 3000), ('FAILED', 0, 900000);
            """.trimIndent(),
        )
        val read = readVoices(folder, repeat, "2/2")
        assertEquals(VoiceRun("2/2", 254_000, 3, 7_200_000 - 91_000, false, 2, 90_000, BigDecimal("66.66")), read)
        sqlite(folder.resolve("vault.db"), "INSERT INTO transcript_segment VALUES('t', 4, 7000000, 7100000, 'a');")
        assertTrue(readVoices(folder, repeat, "2/2").timesGoBack)
    }

    /** The whole way of the mode without a key: the ledger is asked for the first run, nothing is sent, and the second is not started. */
    @Test
    fun withoutAKeyTheSecondRunIsNotStarted() {
        val dir = Files.createTempDirectory("voice-runs")
        val audio = Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg")
        val ledger = SpendLedger(dir.resolve("spend.jsonl"))
        val noKey = object : SecretStore {
            override suspend fun get(key: SecretKey) = SecretRead.Missing
            override suspend fun put(key: SecretKey, value: String) = error("nothing is stored here")
            override suspend fun remove(key: SecretKey) = Unit
        }
        val (code, said) = printed {
            runBlocking {
                speakers("s3") { name, voiceSamples ->
                    hear(name, audio, repeat, voiceSamples, DesktopPlatform(dataDir = dir.resolve(name), secretStore = noKey, driveClientId = ""), ledger)
                }
            }
        }
        assertEquals(1, code)
        assertEquals(listOf("PROOF s3-overlap state: BLOCKED", "PROOF s3-overlap error: AUTH", "PROOF s3-overlap compared: no"), said.takeLast(3))
        assertTrue(said.first().startsWith("SPEND s3-overlap: expected_usd=0.000174 "), "$said")
        assertTrue(Files.exists(dir.resolve("s3-overlap").resolve("vault.db")) && Files.notExists(dir.resolve("s3-samples")))
        assertEquals(1, Files.readAllLines(dir.resolve("spend.jsonl")).size)
    }

    private fun sqlite(db: Path, sql: String) {
        val p = ProcessBuilder("sqlite3", db.toString(), sql).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertEquals(0, p.waitFor(), out)
    }

    @Test
    fun theModeTakesTwoFiles() {
        assertTrue(fits("speakers", listOf("f.ogg", "f.layout")))
        for (rest in listOf(emptyList(), listOf("f.ogg"), listOf("a", "b", "c"))) assertFalse(fits("speakers", rest), "$rest")
    }
}
