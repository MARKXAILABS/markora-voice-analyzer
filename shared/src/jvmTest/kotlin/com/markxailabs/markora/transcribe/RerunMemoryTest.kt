package com.markxailabs.markora.transcribe

import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEditEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.Line
import com.markxailabs.markora.transcript.PackedWords
import com.markxailabs.markora.transcript.diffToEdits
import com.markxailabs.markora.transcript.planNext
import com.markxailabs.markora.transcript.spansJson
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * D-12: a new run takes the corrections of 30 hours along, and for that every line of it is in memory at once. This is the heap
 * that the end of such a run needs, in steps. A phone gives an app 256 MB on most large devices; 64 MB of that are for the screen
 * and the rest. Both numbers are assumptions, and a phone's runtime counts objects a little differently than this one.
 */
class RerunMemoryTest {
    private val dir = createTempDirectory("rerun-memory")

    /**
     * The output of the child in the smallest heap in which it comes to its end. Only a lack of memory leads to the next step. That
     * is an OutOfMemoryError, or the end of the whole process: the SQLite library fills an array that it was not given, and the
     * machine's report then counts the error that nobody saw.
     */
    private fun smallest(corrected: Boolean): Pair<Int, String> {
        for (mb in HEAPS_MB) {
            val log = dir.resolve("heap-$corrected-$mb.txt").toFile() // not a pipe: reading one would wait for a process that hangs
            val report = dir.resolve("crash-$corrected-$mb.txt").toFile()
            val process = ProcessBuilder(
                Paths.get(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx${mb}m", "-XX:+UseSerialGC", "-XX:ErrorFile=$report", "-Djava.awt.headless=true",
                "-Dapple.awt.UIElement=true", "-cp", System.getProperty("java.class.path"), SecondRun::class.java.name, "$corrected",
            ).redirectErrorStream(true).redirectOutput(log).start()
            val ended = process.waitFor(120, TimeUnit.SECONDS)
            if (!ended) process.destroyForcibly().waitFor()
            val out = log.readText()
            assertTrue(ended, "no end within 120 s in $mb MB: $out")
            val thrown = "OutOfMemoryError" in out
            if (process.exitValue() != 0 && (thrown || report.exists() && Regex("OutOfMemoryError java_heap_errors=[1-9]").containsMatchIn(report.readText()))) {
                val reached = out.lines().lastOrNull { it.startsWith("at the end of") } ?: "before the end of first"
                println("corrected=$corrected: $mb MB are too few, $reached, ${if (thrown) "OutOfMemoryError" else "the process ended inside the SQLite library"}")
                continue
            }
            assertEquals(0, process.exitValue(), out)
            return mb to out
        }
        fail("corrected=$corrected: no heap up to ${HEAPS_MB.last()} MB is enough")
    }

    @Test
    fun secondRunWithCorrectionsInMemory() {
        val (mb, out) = smallest(corrected = true)
        val (without, _) = smallest(corrected = false)
        fun number(name: String) = Regex("^$name: (\\d+)$", RegexOption.MULTILINE).find(out)?.groupValues?.get(1)?.toInt() ?: fail("no $name: $out")
        val numbers = listOf("words", "lines", "edits").associateWith(::number)
        for ((name, n) in numbers) println("PROOF rerun_$name: $n") // before the checks, so a red run says its numbers too
        println("PROOF rerun_fits_mb: $mb")
        println("PROOF rerun_without_edits_fits_mb: $without")
        println("PROOF rerun_limit_mb: $LIMIT_MB")
        assertTrue(numbers.getValue("words") >= 300_000 && number("replaced") >= 5_000, "not the recording that was asked for: $out")
        assertEquals(number("replaced") + SINGLE, numbers.getValue("edits"), "one row for each line")
        assertEquals(listOf(number("replaced"), 0, SINGLE), listOf(number("replaced_again"), number("left"), number("single_again")), "the second run reads otherwise")
        assertTrue(mb <= LIMIT_MB, "it needs $mb MB, a phone has $LIMIT_MB for it")
    }

    internal companion object {
        val HEAPS_MB = listOf(32, 64, 96, 128, 160, 192, 256)
        const val LIMIT_MB = 192
        const val SINGLE = 300
    }
}

/** [RerunMemoryTest] in a process of its own: two runs over the same 33 answers, and between them the corrections. */
internal object SecondRun {
    private const val PARTS = 33

    /** More than the 40 words of a turn, so each of these words has a line of its own. */
    private const val EVERY = 60

    @JvmStatic
    fun main(args: Array<String>) {
        val corrected = args.single().toBoolean()
        val world = RunWorld()
        val gz = gzip(ManyAnswers.answer { if (it % EVERY == 7) "anabel" else "word$it" })
        world.launch {
            db.recordingDao().insertIgnore(RunWorld.recording("r", null))
            repeat(PARTS) { i ->
                ledger.open("q$i", "r", "part$i", 1, null)
                ledger.markSent("q$i")
                ledger.markDone("q$i", gz, 200)
            }
            var hlc: String? = null
            fun stamp() = Hlc.next(hlc, world.clock.now, RunWorld.DEVICE).also { hlc = it }
            suspend fun run(id: String) {
                runs.insertRun(TranscriptEntity(id, "r", "sha", RunWorld.DEVICE, "deepgram", "nova-3", "multi", id, 1))
                repeat(PARTS) { i ->
                    val spans = planNext(i, i * CORE_MS, 40 * CORE_MS, CORE_MS, emptyList())
                    runs.insertPart(TranscriptChunkEntity(id, i, spansJson(spans), spans.sumOf { it.srcEndMs - it.srcStartMs }, "part$i"))
                }
                check(Assembler(db, ledger, world.clock) { stamp() }.assemble(id) == AssembleResult.COMPLETED)
                println("at the end of $id")
            }
            run("first")
            if (corrected) {
                // As the app stores them: a replacement is one act, each single correction another.
                val act = stamp()
                var replaced = 0
                var single = 0
                for (line in runs.lines("first")) {
                    val text = if ("Anabel" in line.text) {
                        replaced++
                        line.text.replace("Anabel", "Annabelle")
                    } else if (single < RerunMemoryTest.SINGLE) {
                        single++
                        "Mended " + line.text.substringAfter(' ')
                    } else {
                        continue
                    }
                    val machine = Line(line.startMs, line.endMs, null, line.text, PackedWords.decode(checkNotNull(runs.words(line.id))))
                    val (batch, at) = if ("Annabelle" in text) "all" to act else "one-$single" to stamp()
                    runs.insertEdits(diffToEdits(machine, text).mapIndexed { i, it -> TranscriptEditEntity("${line.id}-$i", "r", it.startMs, it.endMs, it.beforeText, it.afterText, batch, at) })
                }
                println("replaced: $replaced")
            }
            println("edits: ${runs.edits("r").size}")
            run("second")
            check(runs.currentRun("r")?.id == "second")
            var words = 0
            val counts = IntArray(4)
            for (line in runs.lines("second")) {
                words += checkNotNull(runs.words(line.id)).size / 16
                counts[0]++
                if ("Annabelle" in line.text) counts[1]++
                if ("Anabel" in line.text) counts[2]++
                if (line.text.startsWith("Mended ")) counts[3]++
            }
            println("words: $words\nlines: ${counts[0]}\nreplaced_again: ${counts[1]}\nleft: ${counts[2]}\nsingle_again: ${counts[3]}")
        }
    }
}
