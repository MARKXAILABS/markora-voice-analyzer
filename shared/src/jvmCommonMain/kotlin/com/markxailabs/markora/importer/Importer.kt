package com.markxailabs.markora.importer

import androidx.room3.withWriteTransaction
import com.markxailabs.markora.audio.mp3LengthMs
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.transcript.wholeFileLimit
import com.markxailabs.markora.vault.CommitResult
import com.markxailabs.markora.vault.CommitStep
import com.markxailabs.markora.vault.Expectation
import com.markxailabs.markora.vault.RejectReason
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * One file handed to the app (share sheet, SAF, drag-drop, Cmd+O, Drive inbox). [open] is called once, while
 * the grant is live; the stream is only read. [displayName] is untrusted: it becomes a sanitised title and
 * nothing else (never a path, never a log field). [sizeBytes] is what the provider reports (SAF
 * `OpenableColumns.SIZE`, `Files.size`), if anything: over the cap refuses without opening; the copy enforces
 * the cap again, so a lying size changes nothing.
 */
class ImportSource(
    val open: () -> InputStream,
    val displayName: String?,
    val sizeBytes: Long? = null,
    val origin: ImportOrigin = ImportOrigin.Local,
    /** Since when this app has had the file, for one it took over from Phase 1; null = it arrives now. */
    val hereSinceMs: Long? = null,
) {
    override fun toString() = "ImportSource(****)" // never the display name (C-08)
}

/**
 * Where the bytes came from (C-11, 02-17). [Local]: a file the user handed over (share, SAF, drag-drop, Cmd+O).
 * [Drive]: a Drive file the inbox fetched; its [md5] (Drive's `md5Checksum`) and [sizeBytes] are checked in the
 * vault verify pass, and the recording is `sourceKind = DRIVE` with id `drive:<fileId>` (D-09). It was recorded at [createdAtMs],
 * when it was created in Drive (D-05); null = Drive did not say.
 */
sealed interface ImportOrigin {
    data object Local : ImportOrigin

    data class Drive(val fileId: String, val md5: String?, val sizeBytes: Long?, val createdAtMs: Long?) : ImportOrigin {
        override fun toString() = "Drive(****)" // the id is user data (C-08)
    }
}

sealed interface ImportOutcome {
    data class Imported(val recordingId: String) : ImportOutcome
    data class AlreadyInLibrary(val recordingId: String) : ImportOutcome

    /** [vaultReason] is set when the vault verify pass rejected the staged copy (e.g. ETAG_MISMATCH = Drive MD5). */
    data class Refused(val reason: RefuseReason, val vaultReason: RejectReason? = null) : ImportOutcome
}

/** One outcome per source, in source order. */
data class ImportBatchResult(val outcomes: List<ImportOutcome>)

/**
 * Why a file was not imported, each with its one line of copy (UI-SPEC Copywriting Contract, "Refused files").
 * The source file is untouched in every case.
 */
enum class RefuseReason(val copy: String) {
    /** Text, zero-length-after-sniff garbage, anything the sniff does not recognise. */
    NOT_AUDIO(FORMAT_LINE),

    /** Recognised audio the vault does not store (FLAC, ADTS AAC, MP3-in-WAV, other Ogg codecs). */
    UNSUPPORTED_FORMAT(FORMAT_LINE),

    /** The platform decoder could not play it, or the staged copy failed verification. */
    DECODE_FAILED("The file is damaged and can't be played."),
    EMPTY("The file is empty."),

    /** Over 2 GiB, past the 50-file batch cap, or the disk refused the staging write. */
    TOO_LARGE("Not enough storage to import this file."),

    /** A URI from this app's own providers (D-17); the Android entry point (02-14) decides it. */
    OWN_APP_URI("This file can't be imported from here."),

    /** Apple Lossless on a device with no app-visible ALAC decoder (02-12; the Mac plays it). */
    ALAC_NOT_ON_DEVICE("Apple Lossless (ALAC) can't play on this phone. Import it on the Mac instead."),

    /** The source stream failed mid-copy (grant revoked, device unplugged): share again (D-17). */
    GRANT_LOST("The import was interrupted. Share the file again."),
}

private const val FORMAT_LINE = "Not a supported audio format (m4a, mp3, wav, ogg, opus)."
private const val DEFAULT_TITLE = "Imported recording"
private const val ALAC_MIME = "audio/alac"
private const val MAX_TITLE = 120
private val BIDI_CONTROLS = (0x202A..0x202E) + (0x2066..0x2069) + listOf(0x200E, 0x200F, 0x061C)
private val NAME_EXT = Regex("[A-Za-z0-9]{1,5}")
// Unicode White_Space spelled out: Android's ICU regex rejects `(?U)`, and `\s` means ASCII on the JVM but Unicode on ICU.
private val SPACES = Regex("[\\t\\n\\u000B\\f\\r\\u0085\\p{Z}]+")

/**
 * A display name made safe to show (C-11): control characters (NUL included) and bidi controls removed (tabs
 * and newlines become spaces), any path before the last `/` or `\` dropped, whitespace collapsed, a short
 * trailing extension stripped, at most 120 code points; nothing left → "Imported recording". The result is
 * only ever a title. Zero-width joiners stay: Devanagari needs them.
 */
fun sanitiseTitle(displayName: String?): String {
    if (displayName == null) return DEFAULT_TITLE
    val clean = buildString {
        displayName.codePoints().forEach { cp ->
            when {
                Character.isWhitespace(cp) -> append(' ') // tab, newline: a word break, not a join
                Character.isISOControl(cp) || cp in BIDI_CONTROLS -> Unit
                else -> appendCodePoint(cp)
            }
        }
    }
    var name = clean.substringAfterLast('/').substringAfterLast('\\').replace(SPACES, " ").trim()
    val dot = name.lastIndexOf('.')
    if (dot >= 0 && NAME_EXT.matches(name.substring(dot + 1))) name = name.substring(0, dot)
    name = name.replace(SPACES, " ").trim()
    if (name.codePointCount(0, name.length) > MAX_TITLE) name = name.substring(0, name.offsetByCodePoints(0, MAX_TITLE)).trim()
    return name.ifEmpty { DEFAULT_TITLE }
}

/**
 * The one importer (C-11, D-09, D-16, D-17): copy (never move) into `staging/<v7>.part` while hashing, sniff the
 * magic bytes, test-decode, [VaultStore.commit] (`source = IMPORT`), then one Room transaction. Identical bytes
 * already in the library are reported, not duplicated. Runs in the app [scope], so a caller that goes away does
 * not cut an import short.
 */
class Importer(
    private val vault: VaultStore,
    private val db: VaultDatabase,
    private val decodeCheck: AudioDecodeCheck,
    private val clock: Clock,
    private val scope: CoroutineScope,
    /** 2 GiB (C-11); a parameter only so a test can prove the streaming cap without writing 2 GiB. */
    private val maxFileBytes: Long = MAX_FILE_BYTES,
    /** Called at the end of each [import] that brought in a recording, whoever asked for it (D-05). It must not throw. */
    private val onImported: suspend () -> Unit = {},
) {
    /** Files past the first [MAX_BATCH] are refused TOO_LARGE without being opened (C-11, T-02-06-2). */
    suspend fun import(sources: List<ImportSource>): ImportBatchResult =
        scope.async(Dispatchers.IO) {
            ImportBatchResult(sources.mapIndexed { i, src -> if (i < MAX_BATCH) importOne(src) else refuse(RefuseReason.TOO_LARGE, 0) })
                .also { batch -> if (batch.outcomes.any { it is ImportOutcome.Imported }) onImported() }
        }.await()

    /**
     * D-12 "adopted, not deleted": every Phase-1 copy in [dir] (`<dataDir>/import/<sha256>.<ext>`) is imported
     * by copy; the legacy files stay exactly where they are. Phase-1 temp partials (`*.part`) are skipped. Safe
     * to run again: already-adopted files read AlreadyInLibrary. Phase-1 names are hashes, so titles are the
     * default. They were discovered when Phase 1 wrote them, so one that is adopted late is not sent to Deepgram as new (D-05).
     */
    suspend fun adoptLegacyImports(dir: Path): ImportBatchResult {
        if (!Files.isDirectory(dir)) return ImportBatchResult(emptyList())
        val files = Files.list(dir).use { s -> s.filter { Files.isRegularFile(it) && !it.fileName.toString().endsWith(".part") }.sorted().toList() }
        val outcomes = files.chunked(MAX_BATCH).flatMap { chunk ->
            import(
                chunk.map { f ->
                    ImportSource({ Files.newInputStream(f, StandardOpenOption.READ) }, null, Files.size(f), hereSinceMs = Files.getLastModifiedTime(f).toMillis())
                },
            ).outcomes
        }
        AppLog.event("import.legacy", "files" to files.size, "imported" to outcomes.count { it is ImportOutcome.Imported })
        return ImportBatchResult(outcomes)
    }

    /**
     * Discards the import copies a killed app left in staging: nothing refers to them and an import never resumes, so
     * each only takes up space (its source was only read and is still where the user has it). Only a file named by a
     * v7 id is an import's: a download's partial carries its recording's id (v8, [Ids.fromNaturalKey]) and resumes. An
     * id any recording or job holds, and an import running now, is left alone. Returns how many were discarded.
     */
    suspend fun discardAbandonedCopies(): Int = withContext(Dispatchers.IO) {
        var discarded = 0
        // Listed before [copying] is read: an import adds its id before its file exists.
        for (id in vault.stagingIds()) {
            if (!IMPORT_ID.matches(id) || id in copying) continue
            if (db.recordingDao().getById(id) != null || db.jobDao().byDedupe(JobKind.DOWNLOAD_AUDIO.name, id) != null) continue
            vault.discardStaging(id)
            discarded++
        }
        if (discarded > 0) AppLog.event("import.staging", "discarded" to discarded)
        discarded
    }

    /** The staging ids of the imports running now. */
    private val copying: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private sealed interface Copied {
        data class Done(val bytes: Long, val sha256: String) : Copied
        data class Refused(val outcome: ImportOutcome.Refused) : Copied
    }

    /**
     * Streams the source into `staging/<id>.part` (CREATE_NEW) while hashing it. A failure to open or read the
     * source is GRANT_LOST; a failure to write is the disk (TOO_LARGE, "Not enough storage"); more than
     * [maxFileBytes] stops the copy (TOO_LARGE).
     */
    private suspend fun copyToStaging(src: ImportSource, id: String): Copied {
        val sha = MessageDigest.getInstance("SHA-256")
        var bytes = 0L
        val input = try {
            src.open()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Copied.Refused(refuse(RefuseReason.GRANT_LOST, 0, e))
        }
        try {
            try {
                vault.openStaging(id, append = false).use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = try {
                            input.read(buf)
                        } catch (e: IOException) {
                            return Copied.Refused(refuse(RefuseReason.GRANT_LOST, bytes, e))
                        }
                        if (n < 0) break
                        bytes += n
                        if (bytes > maxFileBytes) return Copied.Refused(refuse(RefuseReason.TOO_LARGE, bytes))
                        sha.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            } catch (e: IOException) {
                return Copied.Refused(refuse(RefuseReason.TOO_LARGE, bytes, e)) // the staging write: disk full or failing
            }
        } finally {
            runCatching { input.close() } // a source that fails to close after a full read changes nothing
        }
        return Copied.Done(bytes, sha.digest().toHexString())
    }

    private suspend fun importOne(src: ImportSource): ImportOutcome {
        if (src.sizeBytes != null && src.sizeBytes > maxFileBytes) return refuse(RefuseReason.TOO_LARGE, src.sizeBytes)
        val id = Ids.newV7()
        copying += id
        try {
            val (bytes, digest) = when (val c = copyToStaging(src, id)) {
                is Copied.Refused -> return c.outcome
                is Copied.Done -> c
            }
            if (bytes == 0L) return refuse(RefuseReason.EMPTY, bytes)
            val staging = vault.stagingFile(id)
            val audio = when (val s = AudioSniffer.sniff(staging)) {
                null -> return refuse(RefuseReason.NOT_AUDIO, bytes)
                is Sniffed.Unsupported -> return refuse(RefuseReason.UNSUPPORTED_FORMAT, bytes)
                is Sniffed.Audio -> s
            }
            val playable = when (val d = decodeCheck.check(staging.toString(), audio.ext)) {
                is DecodeCheckResult.Unplayable -> return refuse(RefuseReason.DECODE_FAILED, bytes)
                // ponytail: only ALAC gets its own line; Android's CDD requires decoders for every other stored codec.
                is DecodeCheckResult.NoDecoder ->
                    return refuse(if (d.codec == ALAC_MIME) RefuseReason.ALAC_NOT_ON_DEVICE else RefuseReason.DECODE_FAILED, bytes)
                is DecodeCheckResult.Playable -> d
            }
            val origin = src.origin
            val expect = when (origin) {
                ImportOrigin.Local -> Expectation(bytes, null, null, SourceKind.IMPORT, digest)
                // Drive's md5Checksum rides the ETag check (a plain 32-hex value must equal the MD5, C-04).
                is ImportOrigin.Drive -> Expectation(origin.sizeBytes ?: bytes, origin.md5, null, SourceKind.DRIVE, digest)
            }
            // The header of an MP3 may say anything, and a decoder repeats it, so its frames are counted (#c-04-spans). Not those of one that
            // is too large ever to be sent. Before the commit, which moves the file.
            val countedMs = if (audio.ext == "mp3" && wholeFileLimit(bytes, null) == null) mp3LengthMs(staging) else null
            val committed = when (val r = vault.commit(staging, expect)) {
                is CommitResult.Rejected -> {
                    if (origin is ImportOrigin.Drive) vault.quarantine(staging, r.reason) // C-04: the bad copy is kept, not discarded
                    return refuse(r.reason.toRefuse(), bytes, vaultReason = r.reason)
                }
                is CommitResult.Committed -> r
            }
            val outcome = record(committed, countedMs ?: playable.durationMs, sanitiseTitle(src.displayName), src)
            AppLog.event("import", "outcome" to outcome::class.simpleName, "bytes" to bytes, "sha256" to committed.sha256.take(12))
            return outcome
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Any other failure (fsync, the move, SQLite) is this file's outcome alone: thrown, it would drop the rest of
            // the batch and crash the Android app. No recording row was written, so importing the file again is safe.
            return refuse(if (e is IOException) RefuseReason.TOO_LARGE else RefuseReason.GRANT_LOST, src.sizeBytes ?: 0, e)
        } finally {
            // A no-op once committed (the commit moved or discarded it); a disk that refuses it must not replace the outcome.
            runCatching { vault.discardStaging(id) }
            copying -= id
        }
    }

    /**
     * Step (5) of the commit (C-04): one transaction. The blob row is IGNOREd when the bytes are already stored;
     * then a recording already holding them wins (D-09, AlreadyInLibrary), else the IMPORT recording is
     * inserted, Unfiled, safe at once. Its id is `file:<sha>`, so a racing second import of the same bytes
     * hits the primary key and reads AlreadyInLibrary too.
     */
    private suspend fun record(c: CommitResult.Committed, decodedMs: Long?, title: String, src: ImportSource): ImportOutcome {
        val recId = when (val origin = src.origin) {
            ImportOrigin.Local -> Ids.fromNaturalKey("file:${c.sha256}")
            is ImportOrigin.Drive -> Ids.fromNaturalKey("drive:${origin.fileId}")
        }
        val now = clock.nowMs()
        return db.withWriteTransaction {
            val blobs = db.audioBlobDao()
            val recordings = db.recordingDao()
            val blobIsNew = blobs.insertIgnore(
                AudioBlobEntity(
                    sha256 = c.sha256,
                    md5 = c.md5,
                    sizeBytes = c.sizeBytes,
                    ext = c.ext,
                    mime = c.mime,
                    durationMs = c.durationMs ?: decodedMs,
                    decodeStatus = "PLAYABLE",
                    verifiedAtMs = now,
                    verifyMethod = c.verifyMethod,
                    verifyWarning = c.verifyWarning,
                    firstRecordingId = recId,
                    localLostAtMs = null,
                ),
            ) != -1L
            blobs.markRestored(c.sha256, now) // a lost file came back byte-identical (D-13)
            val holder = if (blobIsNew) null else holderOf(c.sha256)
            val outcome = if (holder != null) {
                ImportOutcome.AlreadyInLibrary(holder)
            } else {
                insertRecording(recId, c, decodedMs, title, now, src)
            }
            vault.step(CommitStep.DB_COMMIT)
            outcome
        }
    }

    /**
     * Inserts the recording under [recId]; a row already there with these bytes reads AlreadyInLibrary (a racing
     * second import). A Drive file whose bytes changed in Drive (new `md5Checksum`) finds `drive:<fileId>` held by
     * the earlier version: different hashes are never merged (D-09) and a recording's audio never changes
     * (C-03 trigger), so the new version becomes its own recording, keyed by its content (`file:<sha256>`), with
     * `sourceKind = DRIVE`. Nothing is silently dropped.
     */
    private suspend fun insertRecording(
        recId: String,
        c: CommitResult.Committed,
        decodedMs: Long?,
        title: String,
        now: Long,
        src: ImportSource,
    ): ImportOutcome {
        val recordings = db.recordingDao()
        if (recordings.insertIgnore(importRecording(recId, c, decodedMs, title, now, src)) != -1L) return ImportOutcome.Imported(recId)
        if (src.origin is ImportOrigin.Local ||recordings.getById(recId)?.audioSha256 == c.sha256) return ImportOutcome.AlreadyInLibrary(recId)
        val versionId = Ids.fromNaturalKey("file:${c.sha256}") // ponytail: Phase 8 decides cross-device identity of changed Drive files
        val inserted = recordings.insertIgnore(importRecording(versionId, c, decodedMs, title, now, src)) != -1L
        return if (inserted) ImportOutcome.Imported(versionId) else ImportOutcome.AlreadyInLibrary(versionId)
    }

    /** The blob's first recording when it really holds these bytes (C-11), else the earliest one that does. */
    private suspend fun holderOf(sha256: String): String? {
        val first = db.audioBlobDao().get(sha256)?.firstRecordingId
        if (first != null && db.recordingDao().getById(first)?.audioSha256 == sha256) return first
        return db.recordingDao().firstByAudio(sha256)?.id
    }

    private fun importRecording(id: String, c: CommitResult.Committed, decodedMs: Long?, title: String, now: Long, src: ImportSource) =
        RecordingEntity(
            id = id,
            sourceKind = if (src.origin is ImportOrigin.Drive) SourceKind.DRIVE.name else SourceKind.IMPORT.name,
            sourceAccountId = null,
            sourceKey = (src.origin as? ImportOrigin.Drive)?.fileId ?: c.sha256,
            title = title,
            userTitle = null,
            userTitleHlc = null,
            recordedAtMs = (src.origin as? ImportOrigin.Drive)?.createdAtMs ?: now,
            durationMs = decodedMs ?: c.durationMs,
            audioVariant = null,
            audioSha256 = c.sha256,
            duplicateOfId = null,
            folderId = null, // Unfiled
            folderHlc = null,
            sourceUpdatedAtMs = null,
            sourceSchemaVersion = null,
            sourceMetaJson = null,
            plaudContentTypes = null,
            missedListCount = 0,
            remoteGoneAtMs = null,
            discoveredAtMs = minOf(now, src.hereSinceMs ?: now),
        )

    /** Logs the reason word, the byte count and at most the exception's class name (C-08), never a name or message. */
    private fun refuse(reason: RefuseReason, bytes: Long, e: Exception? = null, vaultReason: RejectReason? = null): ImportOutcome.Refused {
        AppLog.event(
            "import", "outcome" to "Refused", "reason" to reason.name, "bytes" to bytes,
            "error" to e?.javaClass?.simpleName, "vault" to vaultReason?.name,
        )
        return ImportOutcome.Refused(reason, vaultReason)
    }

    private fun RejectReason.toRefuse(): RefuseReason = when (this) {
        RejectReason.EMPTY -> RefuseReason.EMPTY
        RejectReason.UNSUPPORTED_FORMAT -> RefuseReason.UNSUPPORTED_FORMAT
        else -> RefuseReason.DECODE_FAILED // verify failed on the staged copy: it is damaged
    }

    companion object {
        /** [Ids.newV7]: what an import names its staging copy. */
        private val IMPORT_ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

        const val MAX_BATCH = 50
        const val MAX_FILE_BYTES: Long = 2L shl 30
    }
}
