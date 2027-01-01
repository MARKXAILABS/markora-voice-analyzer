package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.desktop.ConsentMarker
import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.desktop.KeychainSecretStore
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.SaveResult
import com.markxailabs.markora.settings.statusKind
import com.markxailabs.markora.transcribe.AssembleResult
import com.markxailabs.markora.transcribe.Assembler
import com.markxailabs.markora.transcribe.Ledger
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.RunFacts
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.partsTotal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * The proof runner (#c-13-runner): an operator tool that drives the real app graph against Deepgram, started by
 * `tools/proof/run.sh <run> <mode> [args]`. Never part of `check`. It works in its own folder, counts every request in
 * [SpendLedger] before it is sent, and prints numbers and fixed words only: no path, title, hash, id or text.
 *
 * Modes: `key` (the operator types the key; no agent runs this), `key-check`, `transcribe <file> [language]`, `real-short`, `status`,
 * `billing <file> [cut|dropped|stalled]` and `usage` (S-2: [billing], [usage]), `speed <file>` (S-4: [speed]), `golden <copy>` (D-21:
 * [golden]), `long <file> <layout>` (D-10: [long]), `report <judged run> <layout> [rebuilt run]` and `rebuild <other run>` (D-10: [report],
 * [rebuild]).
 */
fun main(args: Array<String>) {
    // Other log lines can hold a part of a recording's hash; these hold numbers and words (#c-15-privacy).
    AppLog.sink = { if (it.startsWith("stt.")) System.err.println(it) }
    // A message can hold a path or, from the key's header, the key: only ever the name of the class.
    Thread.setDefaultUncaughtExceptionHandler { _, e -> System.err.println("PROOF error: ${e::class.simpleName}") }
    val code = try {
        runBlocking { proof(args.toList()) }
    } catch (e: Throwable) {
        say("error", e::class.simpleName)
        1
    }
    exitProcess(code)
}

internal fun say(key: String, value: Any?) = println("PROOF $key: $value")

internal fun saySpend(run: String, expectedMicroUsd: Long, ledger: SpendLedger) =
    println("SPEND $run: expected_usd=${usd(expectedMicroUsd)} ledger_usd=${ledger.spentMicroUsd()?.let(::usd) ?: "unreadable"} stop_usd=$RUNAWAY_STOP_USD")

/** Whether [mode] exists and takes [rest]. */
internal fun fits(mode: String?, rest: List<String>): Boolean = when (mode) {
    "key", "key-check", "real-short", "status", "usage" -> rest.isEmpty()
    "transcribe" -> rest.size in 1..2 && LANGUAGE.matches(rest.getOrElse(1) { MULTI })
    "billing" -> rest.size == 1 || rest.size == 2 && Break.entries.any { it.word == rest[1] }
    "speed", "golden" -> rest.size == 1
    "long" -> rest.size == 2
    "report" -> rest.size in 2..3 && isRunName(rest[0]) && (rest.size == 2 || isRunName(rest[2]))
    "rebuild" -> rest.size == 1 && isRunName(rest[0])
    else -> false
}

private suspend fun proof(args: List<String>): Int {
    val run = args.getOrNull(0)
    val rest = args.drop(2)
    val mode = args.getOrNull(1)
    if (!isRunName(run) || !fits(mode, rest)) {
        System.err.println(
            "usage: tools/proof/run.sh <run> key|key-check|real-short|status|usage, or <run> transcribe <file> [language], " +
                "or <run> billing <file> [cut|dropped|stalled], or <run> speed <file>, or <run> golden <copy>, or <run> long <file> <layout>, " +
                "or <run> report <judged run> <layout> [rebuilt run], or <run> rebuild <other run>",
        )
        return 2
    }
    return when (mode) {
        "key" -> keyWord(enterKey(platformFor(run).secretStore, hiddenLine(), ::testKey))
        "key-check" -> keyWord(checkKey(platformFor(run).secretStore, ::testKey))
        "transcribe" -> transcribe(run!!, Paths.get(rest[0]), rest.getOrElse(1) { MULTI })
        "real-short" -> realShort(run!!)
        "billing" -> {
            val (body, ms) = uploadOf(Paths.get(rest[0]))
            if (ms !in 570_000L..630_000L) { // a wrong file would cost more, or be too short to stall
                say("file", "not_ten_minutes")
                return 1
            }
            val kinds = Break.entries.filter { rest.size == 1 || it.word == rest[1] }
            withKey(run) { billing(run!!, body, ms, kinds, it, platformFor(run).dataDir, ledger(), BillingProbe()) }
        }
        "usage" -> withKey(run) { usage(run!!, it, platformFor(run).dataDir, UsageLookup(), ledger()) }
        "speed" -> speed(run!!) { measure(it, Paths.get(rest[0]), platformFor(it), ledger()) }
        "golden" -> golden(run!!, Paths.get(rest[0]), platformFor(run), ledger())
        "long" -> long(run!!, Paths.get(rest[0]), Paths.get(rest[1]), platformFor(run), ledger())
        "report" -> {
            val table = Files.readAllLines(Paths.get(rest[1]))
            val again = rest.getOrNull(2)?.let { platformFor(it).dataDir }
            withKey(run) { key ->
                report(rest[0], platformFor(rest[0]).dataDir, table, again, ledger()) { rows, since ->
                    countRequests(rows, since, key, UsageLookup(maxPages = LOG_PAGES))
                }
            }
        }
        "rebuild" -> rebuild(platformFor(rest[0]).dataDir, platformFor(run).dataDir)
        else -> status(platformFor(run).dataDir)
    }
}

/** The one ledger of all runs. */
private fun ledger() = SpendLedger(proofRoot().resolve("spend.jsonl"))

/** Runs [act] with the stored key, or says why there is none. */
private suspend fun withKey(run: String?, act: (Secret) -> Int): Int {
    var code = 1
    val word = checkKey(platformFor(run).secretStore) { key ->
        code = act(key)
        ""
    }
    return if (word.isEmpty()) code else keyWord(word)
}

private const val MULTI = "multi"
private val LANGUAGE = Regex("[A-Za-z0-9-]{2,12}")

// ---- Where a run lives

/** Letters, digits, `_` and `-`: a name can never lead out of the proof folder, and it fits into a ledger line. */
internal val RUN_NAME = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,39}")

private fun isRunName(run: String?) = run != null && RUN_NAME.matches(run) && run != "material" // that folder holds the recordings of the proofs

/** `~/<APP_NAME>-private/phase3`. */
internal fun proofRoot(): Path = Paths.get(System.getProperty("user.home"), "${AppConfig.APP_NAME}-private", "phase3")

/**
 * The only place that builds a platform, because the default data folder of that class is the operator's own vault
 * (#c-14-real-vault). Refuses a missing or unusable name and a folder that leads elsewhere, before anything is made. No Drive.
 */
internal fun platformFor(run: String?, root: Path = proofRoot()): DesktopPlatform {
    require(isRunName(run)) { "not a run name" }
    val folder = root.resolve(run!!)
    require(!Files.isSymbolicLink(folder)) { "the run folder is a link" }
    return DesktopPlatform(dataDir = folder, secretStore = KeychainSecretStore("com.markxailabs.markora.proof"), driveClientId = "")
}

// ---- The key (D-20)

/** Null without a terminal: then nobody can type unseen, and nothing is read from a pipe. */
private fun hiddenLine(): (() -> CharArray?)? = System.console()?.let { console ->
    { console.readPassword("%s", "Paste the Deepgram key and press Return. Nothing is shown while you type: ") }
}

private suspend fun testKey(key: Secret): String = KeyTestClient(HttpClients.create()).test(Provider.DEEPGRAM, key).statusKind.name

/** Asks for the key, stores it and tests it for free. Only the word comes back. */
internal suspend fun enterKey(store: SecretStore, readHidden: (() -> CharArray?)?, test: suspend (Secret) -> String): String {
    if (readHidden == null) return "NO_TERMINAL"
    val saved = try {
        ProviderKeys(store).save(Provider.DEEPGRAM, String(readHidden() ?: CharArray(0)))
    } catch (_: Exception) {
        return STORAGE_LOCKED
    }
    return if (saved == SaveResult.SAVED) checkKey(store, test) else saved.name
}

/** The free test of the stored key. */
internal suspend fun checkKey(store: SecretStore, test: suspend (Secret) -> String): String = when (val read = store.get(SecretKey.DEEPGRAM_KEY)) {
    is SecretRead.Present -> test(read.value)
    SecretRead.Unavailable -> STORAGE_LOCKED
    SecretRead.Missing, SecretRead.Corrupt -> "MISSING"
}

private const val STORAGE_LOCKED = "STORAGE_LOCKED"

private fun keyWord(word: String): Int {
    say("key", word)
    return if (word == "WORKS") 0 else 1
}

// ---- One recording through the app

/** Imports [file] into the run's own library, transcribes it once and prints what came of it. 0 when it has its lines. */
internal suspend fun transcribe(
    run: String,
    file: Path,
    language: String,
    platform: DesktopPlatform = platformFor(run),
    ledger: SpendLedger = ledger(),
    beside: suspend () -> Unit = {},
): Int {
    val (facts, refused) = drive(run, file, language, platform, ledger, beside) ?: return 1
    print(facts)
    if (refused) say("stopped_by", "spend_ledger")
    saySpend(run, facts.expectedMicroUsd, ledger)
    return if (facts.state == "DONE") 0 else 1
}

/**
 * One run of the app, up to its end: its numbers, and whether the ledger said no. Null, and a line that says why, when it could not begin.
 * [beside] runs next to the lane and is stopped with it.
 */
private suspend fun drive(
    run: String, file: Path, language: String, platform: DesktopPlatform, ledger: SpendLedger, beside: suspend () -> Unit = {},
): Pair<RunFacts, Boolean>? {
    if (!Files.isRegularFile(file)) {
        say("file", "none")
        return null
    }
    Files.createDirectories(platform.dataDir)
    val gate = ledger.gate(run)
    val refused = AtomicBoolean() // set on the lane's thread, read on this one
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
        val graph = AppGraph.create(platform, scope, partGate = PartGate { ms -> gate.mayStart(ms).also { if (!it) refused.set(true) } })
        val recording = when (val o = graph.importer.import(listOf(ImportSource({ Files.newInputStream(file) }, "proof"))).outcomes.single()) {
            is ImportOutcome.Imported -> o.recordingId
            is ImportOutcome.AlreadyInLibrary -> o.recordingId
            else -> {
                say("import", o::class.simpleName)
                return null
            }
        }
        val transcript = when (val r = graph.transcripts.request(recording, language)) {
            is RequestResult.Queued -> r.transcriptId
            is RequestResult.KeptResult -> r.transcriptId.also { say("kept_result", "yes") } // nothing is sent
            else -> {
                say("request", r::class.simpleName)
                return null
            }
        }
        scope.launch { beside() }
        val facts = finish(graph::wakeTranscribe, { checkNotNull(graph.transcripts.facts(transcript)) { "no such run" } }, refused::get)
        return facts to refused.get()
    } finally {
        scope.cancel() // the lane's timer must not go on beside the next run of this process
    }
}

/**
 * Wakes the lane until the run is over. It has no timer of its own yet (03-07). A run that waits for longer than [patienceMs]
 * without working is left as it is: that is a request whose answer was lost with an earlier process, and nobody sends it again.
 *
 * [refused] turns true inside a pass, before that pass has written the job's state. So a refused run is over only when a read
 * that began after the no finds it not RUNNING, or when it stays RUNNING for [patienceMs]. With one part per run nothing is
 * under way then; parts that are sent side by side would need longer.
 */
internal suspend fun finish(
    wake: suspend () -> Unit,
    read: suspend () -> RunFacts,
    refused: () -> Boolean,
    patienceMs: Long = PATIENCE_MS,
): RunFacts {
    var waitingSince = System.nanoTime()
    while (true) {
        wake()
        val stopped = refused() // before the read
        val state = read().state
        if (state != "WAITING_REMOTE" && !stopped) waitingSince = System.nanoTime()
        val over = state in setOf("DONE", "FAILED", "BLOCKED") || stopped && state != "RUNNING" ||
            (System.nanoTime() - waitingSince) / 1_000_000 > patienceMs
        // RunFacts is several reads, and the run may have ended between two of them: what is printed is read after the end.
        if (over) return read()
        delay(1_000)
    }
}

private const val PATIENCE_MS = 90_000L

private fun print(f: RunFacts) {
    say("state", f.state)
    say("parts_done", "${f.partsDone}/${f.partsTotal}")
    say("status", f.httpStatus ?: "none")
    say("http_version", f.httpVersion ?: "none")
    say("sent_ms", f.uploadMs)
    f.reportedMs?.let {
        say("reported_ms", it)
        say("length_difference_ms", it - f.uploadMs)
    }
    say("words", f.words)
    say("speakers", f.speakers)
    f.wallMs?.let { say("wall_s", seconds(it)) }
    say("error", f.error ?: "none")
}

private fun seconds(ms: Long) = BigDecimal.valueOf(ms, 3).toPlainString()

// ---- S-4: how long one hour takes, three times (D-07)

/** What one run measured. [status] is 504 when any request of the run timed out, and 0 when none got an answer. */
internal data class SpeedRun(
    val wallMs: Long, val status: Int, val lost: Boolean, val sentMs: Long, val reportedMs: Long?, val words: Long, val speakers: Long,
) {
    /** The kill rule of D-07. The gate of the plan works it out again from the printed lines. */
    val tooSlow get() = wallMs > SLOW_MS || status != 200 || lost
}

private const val SLOW_MS = 420_000L

/**
 * Mode `speed`: three runs, one after the other, named [run] + `a`, `b` and `c`. Each has a folder of its own, so no paid answer serves
 * twice. Started again, a run that is done is read from its folder and not sent. [one] gives null for a run that measured
 * nothing; then the rest is not sent and there is no core length.
 */
internal suspend fun speed(run: String, one: suspend (String) -> SpeedRun?): Int {
    val runs = listOf("a", "b", "c").map { letter ->
        val name = run + letter
        val r = one(name)
        if (r == null) {
            say("$name measured", "no")
            return 1
        }
        say("$name wall_s", seconds(r.wallMs))
        say("$name status", "${r.status} lost=${if (r.lost) "yes" else "no"}")
        say("$name sent_ms", r.sentMs)
        say("$name reported_ms", r.reportedMs ?: "none")
        say("$name words", r.words)
        say("$name speakers", r.speakers)
        r
    }
    say("slowest_s", seconds(runs.maxOf { it.wallMs }))
    say("core_ms", if (runs.any { it.tooSlow }) 1_800_000 else 3_300_000)
    return 0
}

/** One of the three runs. Null when it says nothing about speed: the ledger's no, no key, no credit, a refused file. */
internal suspend fun measure(name: String, file: Path, platform: DesktopPlatform, ledger: SpendLedger): SpeedRun? {
    val started = System.nanoTime()
    val (facts, _) = drive(name, file, MULTI, platform, ledger) ?: return null
    val sinceStart = (System.nanoTime() - started) / 1_000_000
    saySpend(name, facts.expectedMicroUsd, ledger)
    val (lost, timedOut) = lostOrTimedOut(platform.dataDir)
    if (facts.state != "DONE" && !lost && !timedOut) {
        say("$name state", facts.state)
        say("$name error", facts.error ?: "none")
        return null
    }
    // A run without its lines has no time of its own.
    return SpeedRun(
        facts.wallMs ?: sinceStart, if (timedOut) 504 else facts.httpStatus ?: 0, lost, facts.uploadMs, facts.reportedMs, facts.words, facts.speakers,
    )
}

/** Whether a run lost an answer, and whether Deepgram ran into its own limit (504), also when the part was sent again since. */
internal fun lostOrTimedOut(folder: Path): Pair<Boolean, Boolean> {
    val (lost, timedOut) = readOnly(
        folder.resolve("vault.db"),
        "SELECT COALESCE(SUM(state = 'LOST'), 0), COALESCE(SUM(httpStatus = 504), 0) FROM provider_request",
    ).single().split('|')
    return (lost != "0") to (timedOut != "0")
}

// ---- D-21: the golden clips through the app

/**
 * Mode `golden`: the clips of the golden folder's [copy], one after the other through the app, and each answer into the copy's cache as
 * Deepgram sent it. Stops at the first clip without an answer. Started again, a clip that is done is not sent a second time. The score
 * is the harness's (03-22).
 */
internal suspend fun golden(run: String, copy: Path, platform: DesktopPlatform, ledger: SpendLedger, frozen: Path = FROZEN_GOLDEN): Int {
    val files = try {
        HarnessFiles(copy, frozen)
    } catch (_: IllegalArgumentException) {
        say("golden", "refused")
        return 1
    } catch (_: IOException) {
        say("golden", "unreadable")
        return 1
    }
    val library = platform.dataDir.resolve("vault.db")
    if (!Files.exists(library) && files.clips.any(files::has)) { // the harness would score an older answer as the app's
        say("golden", "answers_there_already")
        return 1
    }
    var answers = 0
    var microUsd = 0L
    for ((i, clip) in files.clips.withIndex()) {
        val (facts, _) = drive(run, clip, MULTI, platform, ledger) ?: break
        microUsd += facts.expectedMicroUsd
        say("clip_${i + 1}", "state=${facts.state} status=${facts.httpStatus ?: "none"}")
        files.write(clip, storedAnswer(platform.dataDir, sha256(clip)) ?: break)
        answers++
    }
    say("requests_sent", readOnly(library, "SELECT COUNT(*) FROM provider_request").firstOrNull() ?: 0)
    say("golden_answers", answers)
    saySpend(run, microUsd, ledger)
    return if (answers > 0 && answers == files.clips.size) 0 else 1
}

// ---- D-10: thirty hours

/** The length of a recording in Plaud's shape, as the app counts it. */
internal fun lengthOf(file: Path): Long = OggOpusReader(file).use { (it.lastGranule - it.startGranule - it.preSkip) / 48 }

/** What a recording of [ms] will take, before anything is sent: no part is sent twice in it. */
internal fun sayPlan(ms: Long) {
    say("material_ms", ms)
    say("parts_planned", partsTotal(0, ms, CORE_MS))
    say("expected_usd", usd(SttPrice.microUsd(SttPrice.uploadMsOf(ms), MULTI)))
}

/**
 * Mode `long`: [file] through the app, with one kill on the way ([killOnce]); `detach.py --restart-once` starts it again. [table] is the
 * builder's. It is not needed to transcribe, but a run that could not be judged by it costs as much as one that can.
 */
internal suspend fun long(run: String, file: Path, table: Path, platform: DesktopPlatform, ledger: SpendLedger): Int {
    val ms = try {
        lengthOf(file)
    } catch (_: IOException) {
        say("file", "unreadable")
        return 1
    }
    val layout = try { proofLayout(Files.readAllLines(table)) } catch (_: IOException) { null }
    if (layout == null || layout.lengthMs !in ms - 1_000..ms + 1_000) {
        say("layout", if (layout == null) "unusable" else "of_another_recording")
        return 1
    }
    sayPlan(ms)
    return transcribe(run, file, MULTI, platform, ledger) {
        while (!try { killOnce(platform.dataDir) } catch (_: IOException) { false }) delay(5_000) // a busy library is asked again
    }
}

// ---- D-10: what came of them (03-22)

/** 5,000 entries of the key's log. On the day of the 30 hours it had more than the 500 that are enough for mode `usage`. */
internal const val LOG_PAGES = 500

/** The run that is done, as a part of a query. */
internal const val FINISHED_RUN = "(SELECT id FROM transcript WHERE completedAtMs IS NOT NULL ORDER BY createdAtMs DESC, rowid DESC LIMIT 1)"

private fun linesIn(folder: Path): List<SpokenLine> = readOnly(
    folder.resolve("vault.db"), "SELECT startMs, endMs, COALESCE(speakerId, '') FROM transcript_segment WHERE transcriptId = $FINISHED_RUN ORDER BY idx",
).map { row -> row.split('|').let { (from, to, who) -> SpokenLine(from.toLong(), to.toLong(), who.ifEmpty { null }) } }

/**
 * Mode `report`: the pass list ([ProofReport]) over the run [judged] in [folder], and what stands beside it. It runs under a name of its
 * own, so the log of the judged run stays. A check that fails is an answer and no error. [again] is the folder of the same run after
 * [rebuild]: the speaker clause is called not guaranteed only when that one has the same lines and voices.
 */
internal fun report(
    judged: String, folder: Path, table: List<String>, again: Path?, ledger: SpendLedger, count: (List<LedgerRow>, LocalDate) -> ProofRequests,
): Int {
    val layout = proofLayout(table)
    val db = folder.resolve("vault.db")
    val about = readOnly(db, "SELECT completedAtMs - createdAtMs, language FROM transcript WHERE id = $FINISHED_RUN").firstOrNull()?.split('|')
    if (layout == null || about == null) {
        if (layout == null) say("layout", "unusable") else say("transcript", "none")
        return 1
    }
    val ends = readOnly(
        db,
        """SELECT json_extract(s.value, '$.srcEndMs') FROM transcript_chunk c, json_each(c.spans) s
           WHERE c.transcriptId = $FINISHED_RUN AND json_extract(s.value, '$.role') = 'CORE' ORDER BY c.idx""",
    ).map { it.toLong() }
    if (ends.last() !in layout.lengthMs - 1_000..layout.lengthMs + 1_000) {
        say("layout", "of_another_recording")
        return 1
    }
    val lines = linesIn(folder)
    say("wall_s", seconds(about[0].toLong()))
    sayGaps(gapsOverSpeech(lines, layout), table)
    sayVoices(lines, layout.repeat, ends)
    val clause = speakerClause(lines, again?.let(::linesIn), layout.repeat)
    val rows = readOnly(db, "SELECT id, httpStatus IS NOT NULL, startedAtMs, uploadMs FROM provider_request ORDER BY rowid").map { it.split('|') }
    saySpend(judged, rows.sumOf { SttPrice.microUsd(it[3].toLong(), about[1]) }, ledger) // every submission, as the ledger counts them
    // Last, because Deepgram's log takes minutes to read.
    val first = Instant.ofEpochMilli(rows.minOf { it[2].toLong() })
    val requests = count(rows.map { LedgerRow(it[0], it[1] == "1") }, LocalDate.ofInstant(first, ZoneOffset.UTC))
    val parts = readOnly(
        db,
        """SELECT r.id IS NOT NULL, COALESCE(r.endedAtMs - r.startedAtMs, 0) FROM transcript_chunk c
           LEFT JOIN provider_request r ON r.payloadKey = c.payloadKey AND r.state = 'DONE' WHERE c.transcriptId = $FINISHED_RUN ORDER BY c.idx""",
    ).map { row -> row.split('|').let { ProofPart(it[0] == "1", it[1].toLong()) } }
    val total = readOnly(db, "SELECT COALESCE(progressTotal, 0) FROM job WHERE kind = 'TRANSCRIBE' ORDER BY createdAtMs DESC, rowid DESC LIMIT 1")
    ProofReport(total.single().toInt(), parts, lines, layout, forcedKills(folder), requests).print()
    say("speaker_clause", clause)
    return 0
}

/** Each stretch of speech over [GAP_MS] without a line, from where to where, the longest first. As in the pass list, nothing after the last line. */
internal fun gapsOverSpeech(lines: List<SpokenLine>, layout: ProofLayout): List<Pair<Long, Long>> {
    val gaps = ArrayList<Pair<Long, Long>>()
    var at = 0L
    for (line in lines.sortedBy { it.startMs }) {
        if (line.startMs > at + GAP_MS) for ((a, b) in layout.speech) {
            val (from, to) = maxOf(a, at) to minOf(b, line.startMs)
            if (to - from > GAP_MS) gaps += from to to
        }
        at = maxOf(at, line.endMs)
    }
    return gaps.sortedByDescending { it.second - it.first }
}

private const val GAP_MS = 2_000L

/** How many [gaps], how long together, and where the first ones lie in their source, by the builder's [table]. */
private fun sayGaps(gaps: List<Pair<Long, Long>>, table: List<String>) {
    say("gaps_over_2s", "${gaps.size} total_ms: ${gaps.sumOf { it.second - it.first }}")
    val pieces = table.map { it.split(' ') }.filter { it[0] == "LAYOUT" && it[1] != "quiet_line" }
    for ((i, gap) in gaps.take(MOST_GAPS).withIndex()) {
        val (from, to) = gap
        val piece = pieces.first { from in it[2].toLong() until it[3].toLong() }
        say("gap_${i + 1}", "at_ms=$from len_ms=${to - from} source=${piece[1]} source_s=${(from - piece[2].toLong() + piece[4].toLong()) / 1_000}")
    }
}

private const val MOST_GAPS = 200

/** [agreement], but for each piece of the [repeat] that lies in one part at both of its places. [partEnds]: where the parts end. */
internal fun sayVoices(lines: List<SpokenLine>, repeat: Repeat, partEnds: List<Long>) {
    val inside = partEnds.flatMap { listOf(it - repeat.originalMs, it - repeat.repeatMs) }.filter { it in 1 until repeat.lengthMs }
    for ((from, to) in (inside + 0L + repeat.lengthMs).distinct().sorted().zipWithNext()) {
        val (first, later) = listOf(repeat.originalMs, repeat.repeatMs).map { it + from }
        fun part(at: Long) = partEnds.count { it <= at } + 1
        fun voices(at: Long) = lines.filter { it.startMs < at + to - from && it.endMs > at }.mapNotNull { it.speaker }.distinct().size
        val same = agreement(lines, Repeat(first, later, to - from))
        say(
            "voices_from_${from / 1_000}_s",
            "part=${part(first)} repeat_part=${part(later)} same_pct=${same.percent ?: "none"} compared_s=${same.comparedMs / 1_000} " +
                "voices=${voices(first)} repeat_voices=${voices(later)}",
        )
    }
}

/** `met`, `not_guaranteed`, or `open` while nothing shows that the code is not to blame. The bar is the pass list's. */
private fun speakerClause(lines: List<SpokenLine>, again: List<SpokenLine>?, repeat: Repeat): String {
    val same = agreement(lines, repeat).percent
    val equal = again != null && alike(lines) == alike(again)
    if (again != null) {
        say("rebuilt_lines", if (equal) "equal" else "different")
        say("rebuilt_same_voice_pct", agreement(again, repeat).percent ?: "none")
    }
    return if (same != null && same >= BigDecimal(95)) "met" else if (equal) "not_guaranteed" else "open"
}

/** The lines with their speakers numbered as they come, because each run gives its speakers new ids. */
private fun alike(lines: List<SpokenLine>): List<Triple<Long, Long, Int>> {
    val who = HashMap<String?, Int>()
    return lines.map { Triple(it.startMs, it.endMs, who.getOrPut(it.speaker) { who.size }) }
}

/**
 * Mode `rebuild`: copies the library of the run in [from] to [folder] and puts its stored answers together once more with the code of today.
 * No network, no key, no cost. Nothing is removed from the copy: the run there is no longer the current one, and a second one is put beside it.
 */
internal suspend fun rebuild(from: Path, folder: Path): Int {
    val db = folder.resolve("vault.db")
    val old = from.resolve("vault.db")
    val about = readOnly(old, "SELECT id, deviceId, completedAtMs FROM transcript WHERE id = $FINISHED_RUN").firstOrNull()?.split('|')
    if (about == null || Files.exists(db)) {
        if (about == null) say("transcript", "none") else say("rebuild", "there_already")
        return 1
    }
    val (run, device, completedAt) = about
    if (!Regex("[A-Za-z0-9-]+").matches(run)) throw IOException("unexpected row")
    Files.createDirectories(folder)
    readOnly(old, ".backup '$db'")
    if (forcedKills(from) > 0) Files.copy(from.resolve("killed.txt"), folder.resolve("killed.txt"))
    val made = ProcessBuilder(
        "sqlite3", "-batch", "-bail", db.toString(),
        """BEGIN;
           UPDATE transcript SET completedAtMs = NULL, activeHlc = NULL;
           INSERT INTO transcript(id, recordingId, audioSha256, deviceId, provider, model, language, params, createdAtMs)
             SELECT 'again-' || id, recordingId, audioSha256, deviceId, provider, model, language, params, createdAtMs FROM transcript WHERE id = '$run';
           INSERT INTO transcript_chunk(transcriptId, idx, spans, uploadMs, payloadKey)
             SELECT 'again-' || transcriptId, idx, spans, uploadMs, payloadKey FROM transcript_chunk WHERE transcriptId = '$run';
           COMMIT;""",
    ).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    if (made.waitFor() != 0) throw IOException("sqlite3")
    val then = Clock { completedAt.toLong() } // the copy keeps the time at which the run was done
    val library = openVaultDatabase(db)
    val result = Assembler(library, Ledger(library, then, device), then) { Hlc.next(null, then.nowMs(), device) }.assemble("again-$run")
    say("rebuild", result.name)
    return if (result == AssembleResult.COMPLETED) 0 else 1
}

// ---- One short recording from the operator's vault, copied out

private suspend fun realShort(run: String): Int {
    val folder = platformFor(run).dataDir
    val audio = shortestSafePlaudOgg(ConsentMarker.dataDir().resolve("vault.db"))
    if (audio == null) {
        say("real_short", "none")
        return 1
    }
    say("real_short_ms", audio.durationMs)
    Files.createDirectories(folder)
    val copy = folder.resolve("real-short.ogg")
    Files.copy(audio.file, copy, REPLACE_EXISTING)
    return transcribe(run, copy, MULTI)
}

internal data class VaultAudio(val file: Path, val durationMs: Long) {
    override fun toString() = "VaultAudio(durationMs=$durationMs)" // the file's name is the recording's hash
}

/**
 * The shortest recording from Plaud of 2 to 10 minutes whose stored file is Ogg and is in the vault, or null. The length is read as
 * the app reads it: the measured one of `audio_blob` first, because Plaud's own is never stored in `recording` (WINDOWS #41).
 */
internal fun shortestSafePlaudOgg(vaultDb: Path): VaultAudio? {
    val row = readOnly(
        vaultDb,
        """SELECT b.sha256, COALESCE(b.durationMs, r.durationMs) AS ms FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
           WHERE r.sourceKind = 'PLAUD' AND b.ext = 'ogg' AND b.localLostAtMs IS NULL
             AND COALESCE(b.durationMs, r.durationMs) BETWEEN 120000 AND 600000
           ORDER BY ms LIMIT 1""",
    ).firstOrNull() ?: return null
    val (sha, ms) = (Regex("([0-9a-f]{64})\\|(\\d+)").matchEntire(row) ?: throw IOException("unexpected row")).destructured
    return VaultAudio(vaultDb.resolveSibling("vault").resolve("audio").resolve("$sha.ogg"), ms.toLong())
}

/**
 * The rows of [sql], read by the `sqlite3` command with `mode=ro`, never through the app, whose newer schema would change the file.
 * Without a write-ahead log beside it nobody has the file open and it is read as unchanging: SQLite would otherwise have
 * to make that log, which `mode=ro` forbids.
 */
internal fun readOnly(db: Path, sql: String): List<String> {
    if (!Files.isRegularFile(db)) return emptyList()
    val atRest = if (Files.exists(db.resolveSibling("${db.fileName}-wal"))) "" else "&immutable=1"
    val p = ProcessBuilder("sqlite3", "-batch", "-noheader", "-list", "${db.toUri()}?mode=ro$atRest", sql)
        .redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val rows = p.inputStream.bufferedReader().readLines()
    if (p.waitFor() != 0) throw IOException("sqlite3")
    return rows
}

// ---- What became of a run

/** Reads the log that `detach.py` writes and the rows of the run. Makes nothing and needs no key. */
internal fun status(folder: Path): Int {
    if (!Files.isDirectory(folder)) {
        say("state", "none")
        return 0
    }
    // The log before the rows: a run that its log calls finished has written its state.
    val log = folder.resolve("run.log")
    val finished = if (Files.exists(log)) Files.readAllLines(log).lastOrNull()?.takeIf { it.startsWith(FINISHED) }?.removePrefix(FINISHED) ?: "not_yet" else null
    val job = readOnly(
        folder.resolve("vault.db"),
        """SELECT state, COALESCE(progressDone, 0) || '/' || COALESCE(progressTotal, 0) FROM job
           WHERE kind = 'TRANSCRIBE' ORDER BY createdAtMs DESC, rowid DESC LIMIT 1""",
    ).firstOrNull()?.split('|')
    say("state", job?.get(0) ?: "no_run")
    job?.let { say("parts_done", it[1]) }
    finished?.let { say("finished", it) }
    return 0
}

private const val FINISHED = "PROOF finished: "
