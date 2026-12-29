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
 * Modes: `key` (the operator types the key; no agent runs this), `key-check`, `transcribe <file> [language]`, `real-short`, `status`.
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

private fun say(key: String, value: Any?) = println("PROOF $key: $value")

private suspend fun proof(args: List<String>): Int {
    val run = args.getOrNull(0)
    val rest = args.drop(2)
    val mode = args.getOrNull(1)
    val fits = when (mode) {
        "key", "key-check", "real-short", "status" -> rest.isEmpty()
        "transcribe" -> rest.size in 1..2 && LANGUAGE.matches(rest.getOrElse(1) { MULTI })
        else -> false
    }
    if (!isRunName(run) || !fits) {
        System.err.println("usage: tools/proof/run.sh <run> key|key-check|real-short|status, or <run> transcribe <file> [language]")
        return 2
    }
    return when (mode) {
        "key" -> keyWord(enterKey(platformFor(run).secretStore, hiddenLine(), ::testKey))
        "key-check" -> keyWord(checkKey(platformFor(run).secretStore, ::testKey))
        "transcribe" -> transcribe(run!!, Paths.get(rest[0]), rest.getOrElse(1) { MULTI })
        "real-short" -> realShort(run!!)
        else -> status(platformFor(run).dataDir)
    }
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
    ledger: SpendLedger = SpendLedger(proofRoot().resolve("spend.jsonl")),
): Int {
    if (!Files.isRegularFile(file)) {
        say("file", "none")
        return 1
    }
    Files.createDirectories(platform.dataDir)
    val gate = ledger.gate(run)
    val refused = AtomicBoolean() // set on the lane's thread, read on this one
    val graph = AppGraph.create(
        platform, CoroutineScope(SupervisorJob() + Dispatchers.Default),
        partGate = PartGate { ms -> gate.mayStart(ms).also { if (!it) refused.set(true) } },
    )
    val recording = when (val o = graph.importer.import(listOf(ImportSource({ Files.newInputStream(file) }, "proof"))).outcomes.single()) {
        is ImportOutcome.Imported -> o.recordingId
        is ImportOutcome.AlreadyInLibrary -> o.recordingId
        else -> {
            say("import", o::class.simpleName)
            return 1
        }
    }
    val transcript = when (val r = graph.transcripts.request(recording, language)) {
        is RequestResult.Queued -> r.transcriptId
        is RequestResult.KeptResult -> r.transcriptId.also { say("kept_result", "yes") } // nothing is sent
        else -> {
            say("request", r::class.simpleName)
            return 1
        }
    }
    val facts = finish(graph::wakeTranscribe, { checkNotNull(graph.transcripts.facts(transcript)) { "no such run" } }, refused::get)
    print(facts)
    if (refused.get()) say("stopped_by", "spend_ledger")
    println("SPEND $run: expected_usd=${usd(facts.expectedMicroUsd)} ledger_usd=${ledger.spentMicroUsd()?.let(::usd) ?: "unreadable"} stop_usd=$RUNAWAY_STOP_USD")
    return if (facts.state == "DONE") 0 else 1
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
    f.wallMs?.let { say("wall_s", BigDecimal.valueOf(it, 3).toPlainString()) }
    say("error", f.error ?: "none")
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

/** The shortest recording from Plaud of 2 to 10 minutes whose stored file is Ogg and is in the vault, or null. */
internal fun shortestSafePlaudOgg(vaultDb: Path): VaultAudio? {
    val row = readOnly(
        vaultDb,
        """SELECT b.sha256, r.durationMs FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
           WHERE r.sourceKind = 'PLAUD' AND b.ext = 'ogg' AND b.localLostAtMs IS NULL AND r.durationMs BETWEEN 120000 AND 600000
           ORDER BY r.durationMs LIMIT 1""",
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
