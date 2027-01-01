package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.net.InetSocketAddress
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What [printed] writes to stdout while it runs, line by line, beside what it returns. */
internal fun <T> printedBy(act: () -> T): Pair<T, List<String>> {
    val out = ByteArrayOutputStream()
    val saved = System.out
    System.setOut(PrintStream(out, true))
    val result = try { act() } finally { System.setOut(saved) }
    return result to out.toString().trim().lines()
}

/** Runs [sql] on a made-up library of a run. It waits for its turn: an app that made the tables may be at its last write still (CI run 53152646857). */
internal fun sql(folder: Path, sql: String) {
    Files.createDirectories(folder)
    val p = ProcessBuilder("sqlite3", "-cmd", ".timeout 10000", folder.resolve("vault.db").toString(), sql).redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText()
    assertEquals(0, p.waitFor(), out)
}

/** A process that ends itself as the runner does. */
internal object KillsItself {
    @JvmStatic
    fun main(args: Array<String>) {
        killThisProcess()
        println("still here")
    }
}

/**
 * The pass list of the 30-hour proof (D-10), on made-up runs: one that passes, and for each line of the list one that misses it by the
 * smallest amount that counts. Written before the real run, so that its result cannot shape it.
 */
class ProofReportTest {
    private val dir = Files.createTempDirectory("proof-report")
    private val open = ArrayList<AutoCloseable>()

    @AfterTest
    fun close() = open.forEach { it.close() }

    // ---- The made-up run: 100 s of a book, the same again, a quiet minute with six lines in it, and 40 s of talk. A line is 100 ms long.

    private fun line(startMs: Long, speaker: String = "a", lengthMs: Long = 100) = SpokenLine(startMs, startMs + lengthMs, speaker)

    /** The speakers take turns of 10 s, and the repeat has the same ones at the same places. */
    private val good: List<SpokenLine> = (0L until 200_000 step 100).map { line(it, if (it / 10_000 % 2 == 0L) "a" else "b") } +
        QUIET.map { line(it + 500, "c", 800) } + (260_000L until 300_000 step 100).map { line(it) }

    private val table = listOf("LAYOUT book 0 100000 0", "LAYOUT book 100000 200000 0", "LAYOUT quiet 200000 260000 0") +
        QUIET.map { "LAYOUT quiet_line $it ${it + 2_000} 0" } + listOf("LAYOUT talk 260000 300000 0", "SPEECH 0 200000", "SPEECH 260000 300000")

    private val parts = List(33) { ProofPart(done = true, tookMs = 80_000L + it) }

    /** 34 rows: every part was sent once, and one again after the kill. The log does not hold the request that the kill cut. */
    private val counted = ProofRequests(submissions = 34, noAnswer = 1, log = LogCount.Read(entries = 33, absent = 1, answeredAbsent = 0))

    private fun report(
        parts: List<ProofPart> = this.parts,
        lines: List<SpokenLine> = good,
        kills: Int = 1,
        requests: ProofRequests = counted,
        table: List<String> = this.table,
    ): List<String> {
        val (passed, said) = printedBy { ProofReport(33, parts, lines, assertNotNull(proofLayout(table)), kills, requests).print() }
        assertTrue("PROOF passed: ${if (passed) "yes" else "no"}" in said, "what it returns is what it says")
        assertEquals(said.size, said.distinct().size)
        return said
    }

    private fun fails(check: String, number: String, said: List<String>) {
        assertTrue("PROOF $check: $number" in said, "$check: $said")
        assertTrue("PROOF checks_failed: $check" in said, "only $check fails: $said")
        assertTrue("PROOF passed: no" in said)
    }

    private fun passes(said: List<String>) {
        assertTrue("PROOF checks_failed: none" in said && "PROOF passed: yes" in said, "$said")
    }

    @Test
    fun passes() {
        val said = report()
        assertEquals(
            listOf(
                "PROOF parts_done: 33/33", "PROOF slowest_part_s: 80.032", "PROOF last_word_gap_ms: 0", "PROOF times_go_back: 0",
                "PROOF longest_gap_over_speech_ms: 0", "PROOF same_voice_pct: 100.00", "PROOF quiet_lines: 6/6", "PROOF forced_kills: 1",
                "PROOF requests_source: usage_log", "PROOF requests: 33 submissions: 34 no_answer: 1 absent: 1", "PROOF checks_failed: none",
            ),
            said.filterNot { it.startsWith("PROOF cannot_prove: ") || it.startsWith("PROOF passed: ") || it.startsWith("PROOF longest_gap_at_ms: ") },
        )
        passes(said)
        assertEquals("PROOF passed: yes", said.last())
    }

    @Test
    fun partMissing() {
        fails("parts_done", "32/33", report(parts.dropLast(1)))
        fails("parts_done", "32/33", report(parts.dropLast(1) + ProofPart(false, 1_000)))
    }

    @Test
    fun slowPart() {
        fails("slowest_part_s", "600.000", report(parts.drop(1) + ProofPart(true, 600_000)))
        passes(report(parts.drop(1) + ProofPart(true, 599_999)))
    }

    @Test
    fun endsEarly() {
        fails("last_word_gap_ms", "5100", report(lines = good.dropLast(51)))
        passes(report(lines = good.dropLast(50)))
        // Words long after the last speech are as wrong as words that are missing.
        fails("last_word_gap_ms", "-5100", report(lines = good + line(305_000)))
    }

    @Test
    fun timeGoesBack() {
        val swapped = good.toMutableList().apply { add(700, removeAt(701)) }
        fails("times_go_back", "1", report(lines = swapped))
        // A line that ends before it starts goes back as well.
        fails("times_go_back", "1", report(lines = good.toMutableList().apply { add(700, SpokenLine(good[700].startMs, good[700].startMs - 1, "a")) }))
    }

    @Test
    fun gapOverSpeech() {
        fun without(from: Long, ms: Long) = good.filterNot { it.startMs in from until from + ms }
        val said = report(lines = without(270_000, 2_100))
        fails("longest_gap_over_speech_ms", "2100", said)
        assertTrue("PROOF longest_gap_at_ms: 270000" in said, "where to listen: $said")
        passes(report(lines = without(270_000, 2_000)))
        fails("longest_gap_over_speech_ms", "2100", report(lines = without(260_000, 2_100)))
        // Speech that was lost at the very beginning is a gap too.
        fails("longest_gap_over_speech_ms", "3000", report(lines = without(0, 3_000)))
        // The same gap where nobody speaks is none: a gap of 4 s over 1.9 s of silence.
        val pause = table.map { if (it == "SPEECH 260000 300000") "SPEECH 260000 271000" else it } + "SPEECH 272900 300000"
        passes(report(lines = without(270_000, 4_000), table = pause))
    }

    @Test
    fun agreementTooLow() {
        fun other(n: Int) = good.mapIndexed { i, l -> if (i in 1_300 until 1_300 + n) SpokenLine(l.startMs, l.endMs, "x") else l }
        fails("same_voice_pct", "94.90", report(lines = other(51)))
        passes(report(lines = other(50)))
        // Nothing to compare is not agreement. The gap is there as well.
        val none = report(lines = good.filterNot { it.startMs in 100_000 until 200_000 })
        assertTrue("PROOF same_voice_pct: none" in none && none.any { it.startsWith("PROOF checks_failed: ") && "same_voice_pct" in it }, "$none")
    }

    @Test
    fun quietLineMissing() {
        fails("quiet_lines", "5/6", report(lines = good.filterNot { it.startMs == QUIET[3] + 500 }))
        // A line beside the quiet one is another one.
        fails("quiet_lines", "5/6", report(lines = good.map { if (it.startMs == QUIET[3] + 500) line(QUIET[3] + 2_000) else it }))
    }

    @Test
    fun aKillMissingOrTooMany() {
        fails("forced_kills", "0", report(kills = 0))
        fails("forced_kills", "2", report(kills = 2))
    }

    @Test
    fun requestTooMany() {
        val one = ProofRequests(34, 1, LogCount.Read(entries = 35, absent = 0, answeredAbsent = 0))
        fails("requests", "35 submissions: 34 no_answer: 1 absent: 0", report(requests = one))
        // Two entries under one tag, while the cut request is absent: the two numbers alone would look right.
        val twice = ProofRequests(34, 1, LogCount.Read(entries = 34, absent = 1, answeredAbsent = 0))
        fails("requests", "34 submissions: 34 no_answer: 1 absent: 1", report(requests = twice))
    }

    @Test
    fun answeredRowMissing() {
        val missing = ProofRequests(34, 1, LogCount.Read(entries = 33, absent = 1, answeredAbsent = 1))
        fails("requests", "33 submissions: 34 no_answer: 1 absent: 1", report(requests = missing))
        val both = ProofRequests(34, 1, LogCount.Read(entries = 32, absent = 2, answeredAbsent = 1))
        fails("requests", "32 submissions: 34 no_answer: 1 absent: 2", report(requests = both))
        // Without an answer a row may be there or not.
        passes(report(requests = ProofRequests(34, 1, LogCount.Read(entries = 34, absent = 0, answeredAbsent = 0))))
        passes(report(requests = counted))
    }

    @Test
    fun logUnreadable() {
        val said = report(requests = ProofRequests(34, 1, LogCount.Unreadable("status_403")))
        val at = said.indexOf("PROOF requests_source: unreadable")
        assertEquals(listOf("PROOF requests: unknown submissions: 34 no_answer: 1 absent: unknown", "PROOF requests_reason: status_403"), said.subList(at + 1, at + 3))
        passes(said)
        assertEquals(LIMITS.size + 1, said.count { it.startsWith("PROOF cannot_prove: ") })
        assertTrue(said.any { Regex("PROOF cannot_prove: .*request.*").matches(it) }, "$said")
        assertFalse(report().any { it.startsWith("PROOF requests_reason") || Regex("PROOF cannot_prove: .*request.*").matches(it) })
    }

    @Test
    fun printsWhatItCannotProve() {
        for (said in listOf(report(), report(kills = 0), report(lines = emptyList(), parts = emptyList()))) {
            val limits = said.filter { it.startsWith("PROOF cannot_prove: ") }
            assertEquals(LIMITS.size, limits.size, "$said")
            LIMITS.forEach { word -> assertEquals(1, limits.count { word in it }, word) }
        }
    }

    @Test
    fun failedChecksAreNamed() {
        val all = "parts_done,slowest_part_s,last_word_gap_ms,times_go_back,longest_gap_over_speech_ms,same_voice_pct,quiet_lines,forced_kills,requests"
        val bad = report(
            parts.drop(2) + ProofPart(true, 700_000), listOf(line(50_000), line(40_000)), 0,
            ProofRequests(34, 0, LogCount.Read(35, 0, 0)),
        )
        assertTrue("PROOF checks_failed: $all" in bad, "$bad")
        assertTrue("PROOF checks_failed: slowest_part_s,quiet_lines,requests" in report(
            parts.drop(1) + ProofPart(true, 700_000), good.filterNot { it.startMs in 200_000 until 260_000 },
            requests = ProofRequests(34, 1, LogCount.Read(35, 0, 0)),
        ))
        assertTrue("PROOF checks_failed: none" in report())
        // A run without a line has not met the limit on gaps.
        val silent = report(lines = emptyList()).single { it.startsWith("PROOF checks_failed: ") }
        assertTrue("longest_gap_over_speech_ms" in silent && "last_word_gap_ms" in silent, silent)
    }

    /** A table that the builder did not write says nothing about a recording. */
    @Test
    fun aStrangeTableIsRefused() {
        val layout = assertNotNull(proofLayout(table))
        assertEquals(Repeat(0, 100_000, 100_000), layout.repeat)
        assertEquals(listOf(0L to 200_000L, 260_000L to 300_000L), layout.speech)
        assertEquals(300_000, layout.lengthMs)
        for (row in listOf("SPEECH 5", "SPEECH 9 5", "LAYOUT book x 5 0", "", "SPEACH 0 5")) assertNull(proofLayout(table + row), row)
        assertNull(proofLayout(table.filterNot { it.startsWith("SPEECH") }), "without speech no gap could be found")
        assertNull(proofLayout(table.filterNot { "quiet_line $QUIET_3 " in it }), "five quiet lines")
        assertNull(proofLayout(table - "LAYOUT book 100000 200000 0"), "no repeat")
    }

    // ---- The one kill

    private fun progress(folder: Path, done: Int, total: Int, state: String) = sql(
        folder,
        """CREATE TABLE IF NOT EXISTS job(kind TEXT, createdAtMs INTEGER, progressDone INTEGER, progressTotal INTEGER);
           CREATE TABLE IF NOT EXISTS provider_request(state TEXT); DELETE FROM job; DELETE FROM provider_request;
           INSERT INTO job VALUES('TRANSCRIBE', 1, $done, $total), ('DOWNLOAD_AUDIO', 2, 9, 9); INSERT INTO provider_request VALUES('DONE'), ('$state');""",
    )

    @Test
    fun killsOnlyOnce() {
        var kills = 0
        fun look(folder: Path) = killOnce(folder) {
            assertTrue(Files.exists(folder.resolve("killed.txt")), "the marker is there before the kill")
            kills++
        }
        val run = dir.resolve("run")
        assertFalse(look(run), "no library yet")
        for ((done, total, state) in listOf(Triple(0, 0, "SENT"), Triple(0, 33, "SENT"), Triple(10, 33, "SENT"), Triple(11, 34, "SENT"), Triple(11, 33, "DONE"), Triple(11, 33, "LOST"))) {
            progress(run, done, total, state)
            assertFalse(look(run), "$done of $total, $state")
        }
        assertEquals(0 to 0, kills to forcedKills(run))
        progress(run, 11, 33, "SENT")
        assertTrue(look(run))
        assertEquals(1 to 1, kills to forcedKills(run))
        for (state in listOf("SENT", "UPLOADING")) {
            progress(run, 20, 33, state)
            assertTrue(look(run), "nothing is left to watch for")
        }
        assertEquals(1 to 1, kills to forcedKills(run))

        val uploading = dir.resolve("uploading")
        progress(uploading, 11, 33, "UPLOADING")
        assertTrue(look(uploading))
        assertEquals(2, kills)
    }

    /** SIGKILL and nothing softer: no shutdown hook runs and no `finally`. */
    @Test
    fun theKillIsASigkill() {
        val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
        val p = ProcessBuilder(java, "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path"), KillsItself::class.java.name)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start() // Java repeats JAVA_TOOL_OPTIONS there
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        assertEquals(128 + 9, p.exitValue())
        assertEquals("", p.inputStream.bufferedReader().readText().trim())
    }

    // ---- Requests, counted at Deepgram

    private val rows = (1..3).map { LedgerRow("tag-$it", answered = it != 3) }

    private fun entry(id: String, tag: String?, path: String = "/v1/listen") =
        """{"request_id":"$id","path":"$path","response":{"code":200,"details":{"tags":${tag?.let { "[\"$it\"]" } ?: "null"}}}}"""

    private fun count(log: Log, of: List<LedgerRow> = rows) = countRequests(of, LocalDate.of(2027, 1, 2), Secret(FAKE_KEY), UsageLookup(log.base))

    private fun numbers(r: ProofRequests) = with(r.log as LogCount.Read) { listOf(r.submissions, r.noAnswer, entries, absent, answeredAbsent) }

    @Test
    fun requestsAreCountedByTheirTag() {
        val full = (1..10).map { entry("other-$it", "someone-else-$it") }
        val log = Log(listOf(full, listOf(entry("a", "tag-1"), entry("b", "tag-2"))))
        assertEquals(listOf(3, 1, 2, 1, 0), numbers(count(log)), "two of the run, on the second page, and the one without an answer is absent")
        assertTrue(log.asked.none { "/requests/" in it }, "no entry's own page is opened when the list has the tags")
        assertTrue(log.asked.none { "limit=" in it } && log.asked.any { "start=2027-01-01" in it }, "${log.asked}")

        assertEquals(listOf(3, 1, 3, 1, 0), numbers(count(Log(listOf(listOf(entry("a", "tag-1"), entry("b", "tag-2"), entry("c", "tag-2")))))), "two under one tag")
        assertEquals(listOf(3, 1, 1, 2, 1), numbers(count(Log(listOf(listOf(entry("a", "tag-1")))))), "an answered one is missing")
        // While the log is read a new entry pushes an old one on to the next page: it is the same one.
        assertEquals(listOf(3, 1, 2, 1, 0), numbers(count(Log(listOf(full.drop(1) + entry("a", "tag-1"), listOf(entry("a", "tag-1"), entry("b", "tag-2")))))))
        // The tag may stand in the path only.
        assertEquals(listOf(3, 1, 2, 1, 0), numbers(count(Log(listOf(listOf(entry("a", null, "/v1/listen?tag=tag-1&x=1"), entry("b", "tag-2")))))))
    }

    /** An entry whose tag the list leaves out is asked for, or a second request of a part would not be seen. */
    @Test
    fun anEntryWithoutATagIsLookedUp() {
        val log = Log(listOf(listOf(entry("a", "tag-1"), entry("b", "tag-2"), entry("c", null), entry("d", null))), mapOf("c" to entry("c", "tag-2"), "d" to entry("d", null)))
        assertEquals(listOf(3, 1, 3, 1, 0), numbers(count(log)))
        assertEquals(listOf("c", "d"), log.asked.filter { "/requests/" in it }.map { it.substringAfterLast('/') })
    }

    @Test
    fun aLogThatCannotBeReadGivesNoNumber() {
        assertEquals("status_403", (count(Log(emptyList(), status = 403)).log as LogCount.Unreadable).reason)
        assertFailsWith<IOException> { count(Log(emptyList(), status = 500)) }
        assertFailsWith<IOException>("one without an id could be any") { count(Log(listOf(listOf(entry("", "tag-1"), entry("", "tag-1"))))) }
        assertFailsWith<IllegalArgumentException>("one tag for two rows") { count(Log(listOf(emptyList())), rows + rows) }
    }

    /** Deepgram's management API. Every full page has ten entries. */
    private inner class Log(pages: List<List<String>>, single: Map<String, String> = emptyMap(), status: Int = 200) {
        val asked = CopyOnWriteArrayList<String>()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { x ->
                asked += x.requestURI.toString()
                val page = Regex("[?&]page=(\\d+)").find(x.requestURI.toString())?.groupValues?.get(1)?.toInt() ?: 0
                val path = x.requestURI.path
                val text = when {
                    path == "/v1/projects" -> """{"projects":[{"project_id":"p-1"}]}"""
                    path.endsWith("/requests") -> """{"page":$page,"limit":10,"requests":${pages.getOrElse(page) { emptyList() }}}"""
                    else -> """{"request":${single.getValue(path.substringAfterLast('/'))}}"""
                }.encodeToByteArray()
                x.sendResponseHeaders(if (path == "/v1/projects") 200 else status, text.size.toLong())
                x.responseBody.write(text)
                x.close()
            }
            start()
        }
        val base = URI("http://127.0.0.1:${server.address.port}")

        init {
            open += AutoCloseable { server.stop(0) }
        }
    }

    // ---- Mode `long`

    private val noKey = object : SecretStore {
        override suspend fun get(key: SecretKey): SecretRead = SecretRead.Missing
        override suspend fun put(key: SecretKey, value: String) = error("nothing is stored")
        override suspend fun remove(key: SecretKey) = error("nothing is stored")
    }

    private fun long(rows: List<String>, file: Path = dir.resolve("made.ogg")): Triple<Int, List<String>, Path> {
        if (!Files.exists(file)) Files.copy(Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg"), file)
        val layout = Files.write(Files.createTempFile(dir, "made", ".layout"), rows)
        val run = Files.createTempDirectory(dir, "long")
        val (code, said) = printedBy {
            runBlocking { long("l", file, layout, DesktopPlatform(dataDir = run, secretStore = noKey, driveClientId = ""), SpendLedger(dir.resolve("spend.jsonl"))) }
        }
        assertTrue(said.none { "made" in it || dir.toString() in it }, "no name of a file")
        return Triple(code, said, run)
    }

    private fun tableOf(ms: Long) = listOf("LAYOUT book 0 ${ms - 20} 0", "LAYOUT book ${ms - 20} ${ms - 10} 0") +
        (1..6).map { "LAYOUT quiet_line ${ms - 9 + it} ${ms - 8 + it} 0" } + listOf("LAYOUT talk ${ms - 10} $ms 0", "SPEECH 0 $ms")

    /** What is planned is said before anything is sent, and a table of another recording stops it before anything is made. */
    @Test
    fun longSaysWhatItWillCost() {
        val ms = lengthOf(Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg"))
        val (code, said, _) = long(tableOf(ms))
        assertEquals(1, code, "without a key it cannot end well")
        assertEquals(listOf("PROOF material_ms: $ms", "PROOF parts_planned: 1"), said.take(2))
        assertTrue(Regex("PROOF expected_usd: \\d+\\.\\d+").matches(said[2]), said[2])
        assertTrue("PROOF state: BLOCKED" in said, "$said")

        for (rows in listOf(tableOf(ms + 1_001), listOf("LAYOUT book 0 $ms 0"), emptyList())) {
            val (no, why, run) = long(rows)
            assertEquals(1, no)
            assertTrue(why.last().startsWith("PROOF layout: "), "$why")
            assertTrue(Files.list(run).use { it.findAny().isEmpty }, "nothing was begun")
        }
        assertEquals(listOf("PROOF file: unreadable"), long(tableOf(ms), Files.writeString(dir.resolve("made.txt"), "no audio")).second)
    }

    /** The numbers of the plan for thirty hours. */
    @Test
    fun thirtyHoursAreThirtyThreeParts() {
        val (_, said) = printedBy { sayPlan(108_000_000) }
        assertEquals(listOf("PROOF material_ms: 108000000", "PROOF parts_planned: 33", "PROOF expected_usd: 9.692800"), said)
    }

    @Test
    fun longAndGoldenTakeTheirArguments() {
        assertTrue(fits("long", listOf("f.ogg", "f.layout")) && fits("golden", listOf("folder")))
        for ((mode, rest) in listOf("long" to listOf("f.ogg"), "long" to listOf("a", "b", "c"), "golden" to emptyList(), "golden" to listOf("a", "b"))) assertFalse(fits(mode, rest), "$mode $rest")
    }

    private companion object {
        const val FAKE_KEY = "not-a-real-key-0123456789" // pragma: allowlist secret (synthetic)
        val QUIET = (0L until 6).map { 205_000 + it * 9_000 }
        val QUIET_3 = QUIET[3]
        val LIMITS = listOf("microphone", "overlapping", "Hinglish", "file layout", "Fold")
    }
}
