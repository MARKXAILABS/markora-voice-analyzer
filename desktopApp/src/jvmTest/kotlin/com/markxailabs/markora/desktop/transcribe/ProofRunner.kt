package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.core.AppLog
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
import com.markxailabs.markora.transcribe.PartGate
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.RunFacts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * The proof runner (#c-13-runner): an operator tool that drives the real app graph against Deepgram, started by
 * `tools/proof/run.sh <run> <mode> [args]`. Never part of `check`. It works in its own folder, counts every request in
 * [SpendLedger] before it is sent, and prints numbers and fixed words only: no path, title, hash, id or text.
 *
 * Modes: `key` (the operator types the key; no agent runs this), `key-check`, `transcribe <file> [language]`, `real-short`, `status`,
 * `billing <file> [cut|dropped|stalled]` and `usage` (S-2: [billing], [usage]), `speed <file>` (S-4: [speed]),
 * `speakers <file> <layout>` (S-3: [speakers]).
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
    "speed" -> rest.size == 1
    "speakers" -> rest.size == 2
    else -> false
}

private suspend fun proof(args: List<String>): Int {
    val run = args.getOrNull(0)
    val rest = args.drop(2)
    val mode = args.getOrNull(1)
    if (!isRunName(run) || !fits(mode, rest)) {
        System.err.println(
            "usage: tools/proof/run.sh <run> key|key-check|real-short|status|usage, or <run> transcribe <file> [language], " +
                "or <run> billing <file> [cut|dropped|stalled], or <run> speed <file>, " +
                "or <run> speakers <file> <layout>",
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
        "speakers" -> {
            val repeat = repeatIn(Files.readAllLines(Paths.get(rest[1])))
            if (repeat == null) { // before anything is paid for
                say("layout", "no_repeat")
                return 1
            }
            speakers(run!!) { name, voiceSamples -> hear(name, Paths.get(rest[0]), repeat, voiceSamples, platformFor(name), ledger()) }
        }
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
): Int {
    val (facts, refused) = drive(run, file, language, platform, ledger) ?: return 1
    print(facts)
    if (refused) say("stopped_by", "spend_ledger")
    saySpend(run, facts.expectedMicroUsd, ledger)
    return if (facts.state == "DONE") 0 else 1
}

/** One run of the app, up to its end: its numbers, and whether the ledger said no. Null, and a line that says why, when it could not begin. */
private suspend fun drive(
    run: String, file: Path, language: String, platform: DesktopPlatform, ledger: SpendLedger, voiceSamples: Boolean = false,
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
        val counted = PartGate { ms -> gate.mayStart(ms).also { if (!it) refused.set(true) } }
        val graph = AppGraph.create(platform, scope, partGate = counted, voiceSamples = voiceSamples)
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

// ---- S-3: does a voice keep its number after two hours, with voice samples and without (D-08)

/** What one run made of the repeated hour. [sampleSpans] is counted in its stored plans, so it says which way the run went. */
internal data class VoiceRun(
    val partsDone: String, val slowestPartMs: Long, val speakers: Int, val longestGapMs: Long, val timesGoBack: Boolean, val sampleSpans: Int,
    val comparedMs: Long, val sameVoicePct: BigDecimal?,
)

/** The kill rule of D-08: kept only from this share on, and only when it beats the overlap alone. */
private val ENOUGH_PCT = BigDecimal("95.0")

/**
 * Mode `speakers`: the recording twice, one after the other, as [run]`-overlap` and as [run]`-samples`, each in a folder of its own.
 * Started again, a run that is done is read and not sent. [one] gives null for a run without a transcript; then the rest is not sent.
 * The verdict comes from the numbers as they are printed, and there is none when both runs were sent the same way.
 */
internal suspend fun speakers(run: String, one: suspend (name: String, voiceSamples: Boolean) -> VoiceRun?): Int {
    val (overlap, samples) = listOf("$run-overlap" to false, "$run-samples" to true).map { (name, voiceSamples) ->
        val r = one(name, voiceSamples)
        if (r == null) {
            say("$name compared", "no")
            return 1
        }
        val key = name.replace('-', '_')
        say("${key}_parts_done", r.partsDone)
        say("${key}_slowest_part_s", seconds(r.slowestPartMs))
        say("${key}_speakers", r.speakers)
        say("${key}_longest_gap_s", seconds(r.longestGapMs))
        say("${key}_times_go_back", if (r.timesGoBack) "yes" else "no")
        say("${key}_sample_spans", r.sampleSpans)
        say("${key}_compared_s", seconds(r.comparedMs))
        say("${key}_same_voice_pct", r.sameVoicePct ?: "none")
        r
    }
    val (o, s) = overlap.sameVoicePct to samples.sameVoicePct
    if (o == null || s == null || overlap.sampleSpans != 0 || samples.sampleSpans == 0) {
        say("samples", "not_compared")
        return 1
    }
    say("samples", if (s >= ENOUGH_PCT && s > o) "keep" else "drop")
    return 0
}

/** One of the two runs, through the app. Null, and lines that say why, when it has no transcript. */
internal suspend fun hear(name: String, file: Path, repeat: Repeat, voiceSamples: Boolean, platform: DesktopPlatform, ledger: SpendLedger): VoiceRun? {
    val (facts, _) = drive(name, file, MULTI, platform, ledger, voiceSamples) ?: return null
    saySpend(name, facts.expectedMicroUsd, ledger)
    if (facts.state != "DONE") {
        say("$name state", facts.state)
        say("$name error", facts.error ?: "none")
        return null
    }
    return readVoices(platform.dataDir, repeat, "${facts.partsDone}/${facts.partsTotal}")
}

/** The numbers of a run that is done, from the rows in its own [folder]. No text is read. */
internal fun readVoices(folder: Path, repeat: Repeat, partsDone: String): VoiceRun {
    val db = folder.resolve("vault.db")
    val run = "(SELECT id FROM transcript WHERE completedAtMs IS NOT NULL ORDER BY createdAtMs DESC LIMIT 1)"
    val lines = readOnly(db, "SELECT startMs, endMs, COALESCE(speakerId, '') FROM transcript_segment WHERE transcriptId = $run ORDER BY idx").map {
        val (start, end, who) = it.split('|')
        SpokenLine(start.toLong(), end.toLong(), who.ifEmpty { null })
    }
    var heardUntil = 0L
    var gap = 0L
    for (line in lines) {
        gap = maxOf(gap, line.startMs - heardUntil)
        heardUntil = maxOf(heardUntil, line.endMs)
    }
    val same = agreement(lines, repeat)
    return VoiceRun(
        partsDone,
        slowestPartMs = readOnly(db, "SELECT COALESCE(MAX(endedAtMs - startedAtMs), 0) FROM provider_request WHERE state = 'DONE'").single().toLong(),
        speakers = lines.mapNotNull { it.speaker }.distinct().size,
        longestGapMs = gap,
        timesGoBack = lines.zipWithNext().any { (a, b) -> b.startMs < a.startMs },
        sampleSpans = readOnly(db, "SELECT spans FROM transcript_chunk WHERE transcriptId = $run").sumOf { SAMPLE_SPAN.findAll(it).count() },
        comparedMs = same.comparedMs,
        sameVoicePct = same.percent,
    )
}

private val SAMPLE_SPAN = Regex("\"role\":\"SAMPLE\"")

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
private fun readOnly(db: Path, sql: String): List<String> {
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
