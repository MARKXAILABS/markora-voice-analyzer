package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.transcribe.gzip
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Modes `report` and `rebuild` on a made-up library in the app's own schema. The pass list itself is [ProofReportTest]'s. */
class RunReportTest {
    private val dir = Files.createTempDirectory("run-report")

    /** 40 s of a book, 20 s of talk, the same 40 s again, and a quiet stretch. The book begins 100 s into its source. */
    private val table = listOf("LAYOUT book 0 40000 100000", "LAYOUT talk 40000 60000 0", "LAYOUT book 60000 100000 100000", "LAYOUT quiet 100000 110000 0") +
        (0 until 6).map { "LAYOUT quiet_line ${101_000 + it * 1_000} ${101_500 + it * 1_000} 0" } + listOf("SPEECH 0 100000")

    private val noKey = object : SecretStore {
        override suspend fun get(key: SecretKey): SecretRead = SecretRead.Missing
        override suspend fun put(key: SecretKey, value: String) = error("nothing is stored")
        override suspend fun remove(key: SecretKey) = error("nothing is stored")
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    /** One answer of Deepgram: a word of 900 ms in each second of [talk], by the speaker that it has there. */
    private fun answer(seconds: Int, talk: (Int) -> Int?): String {
        val words = (0 until seconds).mapNotNull { s -> talk(s)?.let { """{"word":"$WORD","start":$s,"end":$s.9,"confidence":1,"speaker":$it}""" } }
        val each = words.joinToString(",") { """{"words":[$it]}""" }
        return hex(gzip("""{"metadata":{"duration":$seconds},"results":{"utterances":[$each],"channels":[{"alternatives":[{"words":[${words.joinToString(",")}]}]}]}}""".encodeToByteArray()))
    }

    /**
     * Two parts, which meet at 60 s: the first hears 0 and 1 in turns of 10 s, the second the same two and [stranger] in place of 1. Between 12 and
     * 19 s no word is heard. The first part was cut by the kill once and sent again.
     */
    private fun run(name: String, stranger: Boolean = false, killed: Boolean = true): Path {
        val folder = dir.resolve(name)
        Files.createDirectories(folder)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            runBlocking { AppGraph.create(DesktopPlatform(dataDir = folder, secretStore = noKey, driveClientId = ""), scope).transcripts.facts("none") } // makes the tables
        } finally {
            scope.cancel()
        }
        // The overlap of 20 s lets the app carry its speakers over: 0 and 1 talk in it, and the stranger only afterwards.
        val first = answer(60) { if (it in 12..18) null else it / 10 % 2 }
        val second = answer(70) { s -> if (s >= 60) 0 else (s / 10 % 2).let { if (stranger && it == 1 && s >= 20) 2 else it } }
        sql(
            folder,
            """PRAGMA foreign_keys = OFF;
               INSERT INTO recording(id, sourceKind, sourceKey, title, recordedAtMs, discoveredAtMs) VALUES('rec', 'IMPORT', 'k', '$TITLE', 1, 1);
               INSERT INTO transcript VALUES('aa-1', 'rec', 'sha', 'dev', 'DEEPGRAM', 'nova-3', 'multi', 'p', 1000, NULL, NULL);
               INSERT INTO transcript_chunk VALUES('aa-1', 0, '[{"role":"CORE","srcStartMs":0,"srcEndMs":60000}]', 60000, 'k0', NULL);
               INSERT INTO transcript_chunk VALUES('aa-1', 1, '[{"role":"OVERLAP","srcStartMs":40000,"srcEndMs":60000},{"role":"CORE","srcStartMs":60000,"srcEndMs":110000}]', 70000, 'k1', NULL);
               INSERT INTO provider_request(id, recordingId, deviceId, provider, payloadKey, state, uploadMs, httpStatus, startedAtMs, endedAtMs, responseGz) VALUES
                 ('q0', 'rec', 'dev', 'DEEPGRAM', 'k0', 'LOST', 60000, NULL, $DAY, NULL, NULL),
                 ('q1', 'rec', 'dev', 'DEEPGRAM', 'k0', 'DONE', 60000, 200, $DAY, $DAY + 5000, x'$first'),
                 ('q2', 'rec', 'dev', 'DEEPGRAM', 'k1', 'DONE', 70000, 200, $DAY, $DAY + 7500, x'$second');
               INSERT INTO job(id, kind, dedupeKey, state, attempt, nextRunAtMs, progressDone, progressTotal, createdAtMs, updatedAtMs)
                 VALUES('j', 'TRANSCRIBE', 'aa-1', 'DONE', 1, 0, 2, 2, 1, 1);
               UPDATE transcript SET completedAtMs = 91000, activeHlc = '1' WHERE id = 'aa-1';""",
        )
        if (killed) Files.writeString(folder.resolve("killed.txt"), "1 of 2\n")
        return folder
    }

    private fun rebuilt(from: Path, name: String = "${from.fileName}-again"): Path = dir.resolve(name).also {
        val (code, said) = printedBy { runBlocking { rebuild(from, it) } }
        assertEquals(0 to "PROOF rebuild: COMPLETED", code to said.first(), "$said")
    }

    private val logged = mutableListOf<Pair<List<LedgerRow>, LocalDate>>()

    private fun report(folder: Path, again: Path? = null, rows: List<String> = table): Pair<Int, List<String>> = printedBy {
        report("r1", folder, rows, again, SpendLedger(dir.resolve("spend.jsonl"))) { r, since ->
            logged += r to since
            ProofRequests(r.size, r.count { !it.answered }, LogCount.Read(r.count { it.answered }, r.count { !it.answered }, 0))
        }
    }.also { (_, said) -> assertTrue(said.none { WORD in it || TITLE in it || dir.toString() in it || Regex("\\b(q[012]|k[01]|aa-1|dev)\\b").containsMatchIn(it) }, "$said") }

    private infix fun List<String>.has(line: String) = assertTrue("PROOF $line" in this, "$line: $this")

    /** The numbers come from the rows: parts, times, kill, requests, lines; and the block holds what the plan asks for beside them. */
    @Test
    fun readsARun() {
        val run = rebuilt(run("made"))
        val (code, said) = report(run)
        assertEquals(0, code, "a check that fails is an answer, no error: $said")
        said has "parts_done: 2/2"
        said has "slowest_part_s: 7.500"
        said has "wall_s: 90.000"
        said has "last_word_gap_ms: -9900"
        said has "times_go_back: 0"
        said has "same_voice_pct: 100.00"
        said has "quiet_lines: 6/6"
        said has "forced_kills: 1"
        said has "requests: 2 submissions: 3 no_answer: 1 absent: 1"
        said has "checks_failed: last_word_gap_ms,longest_gap_over_speech_ms"
        said has "passed: no"
        said has "speaker_clause: met"
        // 190 s of sound went out, the part that was sent twice counted twice.
        assertTrue(said.any { it.startsWith("SPEND r1: expected_usd=0.0") }, "$said")
        assertEquals(listOf("q0" to false, "q1" to true, "q2" to true), logged.single().first.map { it.tag to it.answered })
        assertEquals(LocalDate.of(2027, 1, 1), logged.single().second)
        assertEquals(0 to true, report(run("whole", killed = false).let(::rebuilt)).let { (c, s) -> c to ("PROOF forced_kills: 0" in s) })
    }

    /** Every stretch of speech over 2 s without a line, the longest first, with the place in its source. */
    @Test
    fun namesTheGaps() {
        val (_, said) = report(rebuilt(run("gaps")))
        said has "gaps_over_2s: 1 total_ms: 7100"
        said has "gap_1: at_ms=11900 len_ms=7100 source=book source_s=111"
        said has "longest_gap_over_speech_ms: 7100"

        val layout = proofLayout(table)!!
        fun line(from: Long, to: Long) = SpokenLine(from, to, "a")
        // In any order, and not past the last line; 2,000 ms are allowed.
        assertEquals(
            listOf(50_001L to 60_000L, 0L to 3_000L),
            gapsOverSpeech(listOf(line(60_000, 70_000), line(3_000, 30_000), line(5_000, 48_000), line(50_000, 50_001)), layout),
        )
    }

    /** Part by part: what the first and the last time of the repeated stretch have in common. */
    @Test
    fun comparesTheVoicesPartByPart() {
        val (_, said) = report(rebuilt(run("same")))
        said has "voices_from_0_s: part=1 repeat_part=2 same_pct=100.00 compared_s=29 voices=2 repeat_voices=2"
        assertEquals(1, said.count { it.startsWith("PROOF voices_from_") })
        // The repeat is cut where a part ends in either of its two places.
        val lines = (0L until 100).map { SpokenLine(it * 1000, it * 1000 + 1000, if (it in 70..79) "x" else "a") }
        val (_, cut) = printedBy { sayVoices(lines, Repeat(0, 60_000, 40_000), listOf(30_000, 70_000, 110_000)) }
        assertEquals(
            listOf(
                "PROOF voices_from_0_s: part=1 repeat_part=2 same_pct=100.00 compared_s=10 voices=1 repeat_voices=1",
                "PROOF voices_from_10_s: part=1 repeat_part=3 same_pct=50.00 compared_s=20 voices=1 repeat_voices=2",
                "PROOF voices_from_30_s: part=2 repeat_part=3 same_pct=100.00 compared_s=10 voices=1 repeat_voices=1",
            ),
            cut,
        )
    }

    /** `not_guaranteed` is only said after the stored answers were put together again and say the same. */
    @Test
    fun theSpeakerClauseNeedsARebuild() {
        val run = rebuilt(run("bad", stranger = true))
        val (_, said) = report(run)
        assertTrue(said.any { it.startsWith("PROOF checks_failed: ") && "same_voice_pct" in it }, "$said")
        said has "speaker_clause: open"

        val (_, after) = report(run, rebuilt(run, "bad-2"))
        after has "rebuilt_lines: equal"
        after has "speaker_clause: not_guaranteed"
        // A rebuild that says something else points at the code.
        val (_, other) = report(run, rebuilt(run("good"), "good-2"))
        other has "rebuilt_lines: different"
        other has "rebuilt_same_voice_pct: 100.00"
        other has "speaker_clause: open"
    }

    /** The run that is rebuilt stays as it is, nothing is written over, and no answer is asked for. */
    @Test
    fun rebuildsOnACopy() {
        val from = rebuilt(run("source"))
        fun rows(of: Path, what: String) = readOnly(of.resolve("vault.db"), what)
        val dump = "SELECT id, completedAtMs, activeHlc FROM transcript UNION ALL SELECT id, state, startedAtMs FROM provider_request"
        val before = rows(from, dump)
        val to = rebuilt(from, "target")
        assertEquals(before, rows(from, dump))
        val lines = "SELECT startMs, endMs, dense_rank() OVER (ORDER BY speakerId) FROM transcript_segment WHERE transcriptId = $FINISHED_RUN ORDER BY idx"
        assertEquals(rows(from, lines), rows(to, lines))
        assertTrue(rows(to, lines).size > 100)
        assertEquals(rows(from, "SELECT COUNT(*) FROM provider_request"), rows(to, "SELECT COUNT(*) FROM provider_request"))
        assertEquals(1, forcedKills(to), "so that the copy can be judged as the run can")

        assertEquals(1 to listOf("PROOF rebuild: there_already"), printedBy { runBlocking { rebuild(from, to) } })
        val none = dir.resolve("none")
        assertEquals(1 to listOf("PROOF transcript: none"), printedBy { runBlocking { rebuild(dir.resolve("nowhere"), none) } })
        assertFalse(Files.exists(none), "nothing is made for it")
    }

    /** The key's log had more than the 500 entries of mode `usage` when thirty hours were to be judged. It is read to its end, or not at all. */
    @Test
    fun readsALongLog() {
        var asked = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { x ->
                val page = Regex("[?&]page=(\\d+)").find(x.requestURI.toString())?.groupValues?.get(1)?.toInt()
                if (page != null) asked++
                val some = if (page == 60) listOf("tag-1") else List(10) { "other" }
                val entries = some.mapIndexed { i, tag -> """{"request_id":"e-$page-$i","response":{"code":200,"details":{"tags":["$tag"]}}}""" }
                val text = (if (page == null) """{"projects":[{"project_id":"p-1"}]}""" else """{"limit":10,"requests":$entries}""").encodeToByteArray()
                x.sendResponseHeaders(200, text.size.toLong())
                x.responseBody.write(text)
                x.close()
            }
            start()
        }
        try {
            fun count(pages: Int) = countRequests(listOf(LedgerRow("tag-1", true)), LocalDate.of(2027, 1, 1), Secret("not-a-real-key"), UsageLookup(URI("http://127.0.0.1:${server.address.port}"), pages)) // pragma: allowlist secret (synthetic)
            assertEquals(true, count(LOG_PAGES).equal)
            assertEquals(61, asked)
            assertFailsWith<IOException> { count(60) }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun whatCannotBeJudgedIsNot() {
        val run = rebuilt(run("no"))
        assertEquals(1 to listOf("PROOF layout: unusable"), report(run, rows = table.dropLast(1)))
        assertEquals(1 to listOf("PROOF layout: of_another_recording"), report(run, rows = table.map { it.replace("110000", "112000") }))
        assertEquals(1 to listOf("PROOF transcript: none"), report(dir.resolve("nowhere")))
        assertTrue(logged.isEmpty(), "and nobody is asked about it")
    }

    @Test
    fun modesTakeTheirArguments() {
        assertTrue(fits("report", listOf("long30", "f.layout")) && fits("report", listOf("long30", "f.layout", "again")) && fits("rebuild", listOf("long30")))
        for ((mode, rest) in listOf(
            "report" to listOf("long30"), "report" to listOf("../x", "f.layout"), "report" to listOf("a", "f", "material"), "report" to listOf("a", "f", "b", "c"),
            "rebuild" to emptyList(), "rebuild" to listOf("material"), "rebuild" to listOf("a/b"), "rebuild" to listOf("a", "b"),
        )) assertFalse(fits(mode, rest), "$mode $rest")
    }

    private companion object {
        const val WORD = "zebra"
        const val TITLE = "Private title"
        const val DAY = 1_798_770_000_000 // 2027-01-01T02:20Z
    }
}
