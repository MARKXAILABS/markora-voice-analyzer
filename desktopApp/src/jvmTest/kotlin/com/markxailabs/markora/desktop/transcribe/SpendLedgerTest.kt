package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.desktop.ConsentMarker
import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.RunFacts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One of the two programs of `twoWritersOneLedger`: asks for US$0.02 as often as it is told to, and says how often it got a yes. */
internal object LedgerWriter {
    @JvmStatic
    fun main(args: Array<String>) {
        val (file, run, times) = args
        println("ready")
        readln()
        println((1..times.toInt()).count { SpendLedger(Paths.get(file)).reserve(run, 60_000, 20_000) })
    }
}

/** The money stop of the proof runner and its separation from the operator's vault (D-10, #c-13-runner, #c-14-real-vault). */
class SpendLedgerTest {
    private val dir = Files.createTempDirectory("spend-ledger")
    private val file = dir.resolve("phase3").resolve("spend.jsonl")
    private val ledger = SpendLedger(file)

    private fun lines(): List<String> = if (Files.exists(file)) Files.readAllLines(file) else emptyList()

    /** [microUsd] counted as spent by one earlier line. */
    private fun spent(microUsd: Long) = assertTrue(ledger.reserve("before", 60_000, microUsd))

    @Test
    fun refusesPastStop() {
        spent(59_990_000)
        assertFalse(ledger.reserve("next", 60_000, 20_000), "US$60.01")
        assertEquals(1, lines().size, "a refused request leaves no line")
        assertTrue(ledger.reserve("next", 60_000, 10_000), "exactly US$60.00")
        assertEquals(60_000_000, ledger.spentMicroUsd())
        assertFalse(ledger.reserve("next", 60_000, 1))
        assertFalse(ledger.reserve("next", 60_000, Long.MAX_VALUE), "no overflow back below the stop")
        assertFalse(ledger.reserve("next", 60_000, -1_000_000), "nothing gives money back")
        assertEquals(2, lines().size)
    }

    /** From the length of an upload to the decision, as the lane asks. A price that is lost on the way would never stop. */
    @Test
    fun stopCountsFromUploadLength() = runBlocking {
        val gate = ledger.gate("hours")
        val allowed = (1..200).count { gate.mayStart(3_600_000) }
        assertEquals(192, allowed, "192 hours at US$0.312 are US$59.904, and one more is US$60.216")
        assertEquals(59_904_000, ledger.spentMicroUsd())
        assertTrue(gate.mayStart(1_107_692), "US$0.096 is what is left")
        assertFalse(gate.mayStart(2_002), "two seconds cost US$0.000174, which is not nothing")
        assertEquals(193, lines().size)
    }

    @Test
    fun lineBeforeRequest() = runBlocking {
        assertTrue(ledger.gate("killed").mayStart(90_000))
        assertEquals(listOf("""{"run":"killed","minutes":1.500,"expected_usd":0.007800}"""), lines(), "written when the gate says yes")
        // The run dies here. Whoever comes next counts its line.
        assertEquals(7_800, SpendLedger(file).spentMicroUsd())
        assertTrue(SpendLedger(file).reserve("next", 60_000))
        assertEquals(13_000, SpendLedger(file).spentMicroUsd())
    }

    @Test
    fun corruptLineStops() = runBlocking {
        spent(5_000)
        val good = Files.readString(file)
        for (bad in listOf(
            "not a line\n", "\n", "{}\n",
            good.trimEnd(), // cut before its end
            good.dropLast(5) + "\n",
            good.replace("0.005000", "0.00500"),
            good.replace("0.005000", "-0.005000"),
            good.replace("0.005000", "0.005000 "),
            good.replace("0.005000", "99999999999999999999.000000"),
        )) {
            Files.writeString(file, good + bad)
            assertNull(ledger.spentMicroUsd(), bad)
            assertFalse(ledger.gate("next").mayStart(1_000), bad)
            assertEquals(good + bad, Files.readString(file), "a refusal writes nothing")
        }
        Files.writeString(file, good)
        assertTrue(ledger.gate("next").mayStart(1_000), "control: the same ledger without the bad line")
    }

    /** Two programs, then two threads of one program: the lock of the file alone does not cover both. */
    @Test
    fun twoWritersOneLedger() {
        spent(59_980_000)
        assertEquals(listOf(0, 1), twoPrograms(times = 1).sorted(), "one is allowed, one refused")
        assertEquals(60_000_000, ledger.spentMicroUsd(), "every line is whole")
        assertEquals(2, lines().size)

        // Many turns, so that two of them meet: room for 100 of the 400.
        Files.writeString(file, "")
        spent(58_000_000)
        assertEquals(100, twoPrograms(times = 200).sum())
        assertEquals(60_000_000, ledger.spentMicroUsd())
        assertEquals(101, lines().size)

        val shared = SpendLedger(dir.resolve("threads.jsonl"))
        val go = CountDownLatch(1)
        val yes = AtomicInteger()
        val threads = (1..8).map {
            thread {
                go.await()
                repeat(20) { if (shared.reserve("t", 60_000, 1_000_000)) yes.incrementAndGet() }
            }
        }
        go.countDown()
        threads.forEach { it.join() }
        assertEquals(60, yes.get())
        assertEquals(60_000_000, shared.spentMicroUsd())
    }

    /** Two programs that start to ask at the same moment, and how often each got a yes. */
    private fun twoPrograms(times: Int): List<Int> {
        val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
        val writers = listOf("one", "two").map { run ->
            ProcessBuilder(
                java, "-cp", System.getProperty("java.class.path"), LedgerWriter::class.java.name, file.toString(), run, "$times",
            ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        }
        val out = writers.map { it.inputStream.bufferedReader() }
        out.forEach { assertEquals("ready", it.readLine()) }
        writers.forEach { it.outputStream.apply { write('\n'.code); flush() } }
        return out.map { it.readLine().toInt() }.also { writers.forEach { p -> assertTrue(p.waitFor(60, TimeUnit.SECONDS)) } }
    }

    @Test
    fun ownDataFolderOnly() {
        val home = Paths.get(System.getProperty("user.home"))
        val proofs = home.resolve("${AppConfig.APP_NAME}-private").resolve("phase3")
        assertEquals(proofs, proofRoot())
        val run = "own-folder-case"
        val platform = platformFor(run)
        assertEquals(proofs.resolve(run), platform.dataDir)
        val vault = ConsentMarker.dataDir()
        assertFalse(vault.startsWith(platform.dataDir) || platform.dataDir.startsWith(vault), "the operator's own vault")
        assertEquals(DriveAuthState.NotConfigured, platform.driveAuth.state.value, "a proof has no Drive")
        assertFalse(Files.exists(platform.dataDir), "building it makes nothing")

        // A folder of the right name that leads somewhere else is refused too.
        val root = Files.createDirectories(dir.resolve("proofs"))
        val elsewhere = Files.createDirectories(dir.resolve("elsewhere"))
        Files.createSymbolicLink(root.resolve("linked"), elsewhere)
        assertFailsWith<IllegalArgumentException> { platformFor("linked", root) }
        assertEquals(root.resolve("plain"), platformFor("plain", root).dataDir)
    }

    @Test
    fun missingRunNameRefused() {
        val root = dir.resolve("none-yet")
        for (name in listOf(null, "", " ", ".", "..", "a/b", "../a", "a..b", "/a", "a\\b", "-a", "a b", "a\n", "material")) {
            assertFailsWith<IllegalArgumentException>("$name") { platformFor(name, root) }
        }
        assertFalse(Files.exists(root), "refused before any folder is made")
        for (name in listOf("s2", "long30", "real-short", "run_1")) assertEquals(root.resolve(name), platformFor(name, root).dataDir)
    }

    /** D-20: without a terminal nothing is asked, stored or tested; with one, the word is all that comes back. */
    @Test
    fun keyModeSaysOneWord() = runBlocking {
        val store = MapStore()
        var tested = 0
        val works: suspend (Secret) -> String = { tested++; "WORKS" }
        assertEquals("NO_TERMINAL", enterKey(store, null, works))
        assertEquals("EMPTY", enterKey(store, { null }, works))
        assertEquals("EMPTY", enterKey(store, { "  ".toCharArray() }, works))
        assertEquals("MALFORMED", enterKey(store, { "two words".toCharArray() }, works))
        assertEquals("MISSING", checkKey(store, works))
        assertEquals(0, tested + store.values.size)

        assertEquals("WORKS", enterKey(store, { " $FAKE_KEY\n".toCharArray() }, works))
        assertEquals(mapOf(SecretKey.DEEPGRAM_KEY to FAKE_KEY), store.values)
        assertEquals("WORKS", checkKey(store, works))
        assertEquals("STORAGE_LOCKED", checkKey(object : SecretStore by store {
            override suspend fun get(key: SecretKey) = SecretRead.Unavailable
        }, works))
        assertEquals("STORAGE_LOCKED", enterKey(object : SecretStore by store {
            override suspend fun put(key: SecretKey, value: String) = error("locked")
        }, { FAKE_KEY.toCharArray() }, works))
    }

    private fun printed(act: () -> Int): Pair<Int, List<String>> {
        val out = ByteArrayOutputStream()
        val saved = System.out
        System.setOut(PrintStream(out, true))
        val code = try { act() } finally { System.setOut(saved) }
        return code to out.toString().trim().lines()
    }

    /** The whole way of mode `transcribe` without a key, so nothing can be sent: the lane asks the ledger, and no line of it names the file. */
    @Test
    fun aRunAsksTheLedgerFirst() {
        val audio = dir.resolve("Call with Example Person.ogg")
        Files.copy(Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg"), audio)
        fun go(run: String) = printed {
            val platform = DesktopPlatform(dataDir = dir.resolve(run), secretStore = MapStore(), driveClientId = "")
            runBlocking { transcribe(run, audio, "multi", platform, ledger) }
        }
        assertEquals(0 to listOf("PROOF state: none"), printed { status(dir.resolve("silent")) })
        assertFalse(Files.exists(dir.resolve("silent")), "status makes nothing")

        assertEquals(
            1 to listOf(
                "PROOF state: BLOCKED", "PROOF parts_done: 0/1", "PROOF status: none", "PROOF http_version: none", "PROOF sent_ms: 2002",
                "PROOF words: 0", "PROOF speakers: 0", "PROOF error: AUTH", "SPEND silent: expected_usd=0.000174 ledger_usd=0.000174 stop_usd=60",
            ),
            go("silent"),
        )
        assertEquals(1, lines().size)
        val log = dir.resolve("silent").resolve("run.log")
        for ((last, word) in listOf("PROOF state: BLOCKED" to "not_yet", "PROOF finished: no" to "no")) {
            Files.writeString(log, "PROOF restart_option: none\n$last\n")
            assertEquals(
                0 to listOf("PROOF state: BLOCKED", "PROOF parts_done: 0/1", "PROOF finished: $word"), printed { status(dir.resolve("silent")) },
            )
        }

        spent(60_000_000 - 174 - 100)
        val (stopped, said) = go("too-much")
        assertEquals(1, stopped)
        assertTrue("PROOF state: WAITING_REMOTE" in said && "PROOF stopped_by: spend_ledger" in said, "$said")
        assertEquals("SPEND too-much: expected_usd=0.000174 ledger_usd=59.999900 stop_usd=60", said.last())
        assertEquals(2, lines().size, "the refused run left no line")
    }

    /**
     * CI run 52606903128: the ledger has said no, but the pass that asked has not written the job's state yet. The pass is
     * held at that point here, on the real lane; the runner may end only with the state that comes after it.
     */
    @Test
    fun aRefusedRunWaitsForItsState() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val asked = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val platform = DesktopPlatform(dataDir = Files.createDirectories(dir.resolve("held")), secretStore = MapStore(), driveClientId = "")
        val graph = AppGraph.create(platform, scope, partGate = PartGate { asked.complete(Unit); release.await(); false })
        val audio = Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg")
        val source = ImportSource({ Files.newInputStream(audio) }, "proof")
        val recording = (graph.importer.import(listOf(source)).outcomes.single() as ImportOutcome.Imported).recordingId
        val run = (graph.transcripts.request(recording, "multi") as RequestResult.Queued).transcriptId
        asked.await()
        val read = suspend { graph.transcripts.facts(run)!! }
        assertEquals("RUNNING", read().state, "control: refused, and the state is not written")

        val held = withTimeout(30_000) { finish(graph::wakeTranscribe, read, asked::isCompleted, patienceMs = 1_500) }
        assertEquals("RUNNING", held.state, "a state that never settles is given up, and named as it is")
        launch { delay(1_500); release.complete(Unit) }
        assertEquals("WAITING_REMOTE" to "REMOTE_NOT_READY", finish(graph::wakeTranscribe, read, asked::isCompleted).let { it.state to it.error })
        scope.cancel()
    }

    /** The same race one step earlier (the no falls after the read), and an end that falls between two reads of one [RunFacts]. */
    @Test
    fun factsAreReadAfterTheEnd() = runBlocking {
        fun facts(state: String, wallMs: Long? = null) = RunFacts(state, 0, 1, 2_002, null, 0, 0, wallMs, 174, null, null, null)
        var refused = false
        val states = ArrayDeque(listOf("QUEUED", "RUNNING", "WAITING_REMOTE"))
        val stopped = finish({}, { facts(states.removeFirstOrNull() ?: "WAITING_REMOTE").also { refused = true } }, { refused })
        assertEquals("WAITING_REMOTE", stopped.state)

        var reads = 0
        assertEquals(5, finish({}, { facts("DONE", if (reads++ == 0) null else 5) }, { false }).wallMs, "a run that is done has its time")
    }

    /** `status` beside a run that ends: a log that says finished never stands beside a state from before the end. The log is a pipe, to end it in between. */
    @Test
    fun statusReadsTheStateAfterTheLog() {
        val folder = Files.createDirectories(dir.resolve("ending"))
        val db = folder.resolve("vault.db")
        sqlite(db, "CREATE TABLE job(kind, state, progressDone, progressTotal, createdAtMs); INSERT INTO job VALUES('TRANSCRIBE', 'RUNNING', 0, 1, 1);")
        val log = folder.resolve("run.log")
        assertEquals(0, ProcessBuilder("mkfifo", log.toString()).start().waitFor())
        val run = thread(isDaemon = true) {
            Files.newOutputStream(log).use { // opens when `status` opens the log
                sqlite(db, "UPDATE job SET state = 'DONE', progressDone = 1;")
                it.write("PROOF finished: yes\n".encodeToByteArray())
            }
        }
        assertEquals(0 to listOf("PROOF state: DONE", "PROOF parts_done: 1/1", "PROOF finished: yes"), printed { status(folder) })
        run.join()
    }

    /** T-03-05-4: `sqlite3` with `mode=ro`, whether the app has the file open or closed it, and nothing beside it changes. */
    @Test
    fun realShortReadsTheVaultOnly() {
        val vault = Files.createDirectories(dir.resolve("Application Support"))
        val db = vault.resolve("vault.db")
        assertNull(shortestSafePlaudOgg(db), "no vault")
        fun sha(c: Char) = c.toString().repeat(64)
        fun row(c: Char, kind: String, ext: String, ms: Long?, lost: String = "NULL", blobMs: Long? = null) =
            "INSERT INTO recording VALUES('$kind', $ms, '${sha(c)}'); INSERT INTO audio_blob VALUES('${sha(c)}', '$ext', $blobMs, $lost);"
        sqlite(
            db,
            "PRAGMA journal_mode=WAL; CREATE TABLE recording(sourceKind, durationMs, audioSha256); CREATE TABLE audio_blob(sha256, ext, durationMs, localLostAtMs);" +
                row('a', "PLAUD", "ogg", 119_999) + row('b', "PLAUD", "mp3", 130_000) + row('c', "PLAUD", "ogg", 140_000, "1") +
                row('d', "FILE", "ogg", 150_000) + row('e', "PLAUD", "ogg", 600_001),
        )
        assertNull(shortestSafePlaudOgg(db), "none fits")
        sqlite(db, row('1', "PLAUD", "ogg", 400_000) + row('2', "PLAUD", "ogg", 200_000))
        val before = Files.readAllBytes(db)
        assertEquals(VaultAudio(vault.resolve("vault/audio/${sha('2')}.ogg"), 200_000), shortestSafePlaudOgg(db))
        assertContentEquals(before, Files.readAllBytes(db))

        // After the app has quit there is no write-ahead log beside the file, and none may be made.
        val quit = Files.createDirectories(dir.resolve("quit")).resolve("vault.db")
        sqlite(db, "VACUUM INTO '$quit'; ")
        sqlite(quit, "PRAGMA journal_mode=WAL;")
        for (side in listOf("vault.db-wal", "vault.db-shm")) Files.deleteIfExists(quit.resolveSibling(side))
        assertEquals(200_000, shortestSafePlaudOgg(quit)?.durationMs)
        assertEquals(listOf("vault.db"), Files.list(quit.parent).use { l -> l.map { it.fileName.toString() }.toList() })

        // A recording from Plaud has its length in audio_blob only (WINDOWS #41); the app reads that one first.
        fun found() = shortestSafePlaudOgg(db)?.let { it.file.fileName.toString().first() to it.durationMs }
        sqlite(db, row('3', "PLAUD", "ogg", null, blobMs = 180_000))
        assertEquals('3' to 180_000L, found(), "the length of the blob alone")
        sqlite(db, row('4', "PLAUD", "ogg", null, blobMs = 119_999) + row('5', "PLAUD", "ogg", null, blobMs = 600_001) + row('6', "PLAUD", "ogg", null))
        assertEquals('3' to 180_000L, found(), "a blob out of range, and no length at all")
        sqlite(db, row('7', "PLAUD", "ogg", 130_000, blobMs = 700_000) + row('8', "PLAUD", "ogg", 125_000, blobMs = 300_000))
        assertEquals('3' to 180_000L, found(), "the length of the blob wins in the filter and in the order")
        sqlite(db, row('9', "PLAUD", "ogg", 700_000, blobMs = 170_000))
        assertEquals('9' to 170_000L, found(), "the length of the blob wins in the answer")
        sqlite(db, row('f', "PLAUD", "ogg", 160_000))
        assertEquals('f' to 160_000L, found(), "the length of the recording alone")
    }

    private fun sqlite(db: Path, sql: String) {
        val p = ProcessBuilder("sqlite3", db.toString(), sql).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertEquals(0, p.waitFor(), out)
    }

    private class MapStore : SecretStore {
        val values = HashMap<SecretKey, String>()
        override suspend fun get(key: SecretKey): SecretRead = values[key]?.let { SecretRead.Present(Secret(it)) } ?: SecretRead.Missing
        override suspend fun put(key: SecretKey, value: String) { values[key] = value }
        override suspend fun remove(key: SecretKey) { values.remove(key) }
    }

    private companion object {
        const val FAKE_KEY = "not-a-real-key-0123456789" // pragma: allowlist secret (synthetic)
    }
}
