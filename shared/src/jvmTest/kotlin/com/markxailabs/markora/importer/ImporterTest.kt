package com.markxailabs.markora.importer

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.audio.mp3Frames
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.vault.CommitStep
import com.markxailabs.markora.vault.VaultStore
import com.markxailabs.markora.core.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** C-11 / D-09 / D-16 / D-17 importer rules on the committed fixtures, a real vault and a real Room database. */
class ImporterTest {
    private val fixtures: Path = Paths.get(System.getProperty("markora.fixtures"))
    private val dir: Path = createTempDirectory("importer")
    private val dataDir: Path = dir.resolve("data")
    private val clock = TestClock()
    private val vault = VaultStore(dataDir, clock)
    private val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
    private val decode = FakeDecodeCheck()
    private val appScope = CoroutineScope(SupervisorJob())
    private val importer = Importer(vault, db, decode, clock, appScope)

    @AfterTest
    fun close() = db.close()

    private fun fixture(name: String): Path = fixtures.resolve(name)
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHexString()
    private fun source(p: Path, name: String? = p.fileName.toString()) = ImportSource({ Files.newInputStream(p) }, name)
    private fun count(table: String): Long =
        runBlocking { db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM $table") { it.step(); it.getLong(0) } } }
    private fun audioFiles(): List<Path> = dataDir.resolve("vault/audio").let { if (it.exists()) it.listDirectoryEntries() else emptyList() }
    private fun stagingFiles(): List<Path> = dataDir.resolve("vault/staging").let { if (it.exists()) it.listDirectoryEntries() else emptyList() }

    /** Bytes, size and mtime of a source before an import, to prove the copy never touched it (D-17). */
    private class Snapshot(p: Path) {
        val bytes: ByteArray = Files.readAllBytes(p)
        val mtime = Files.getLastModifiedTime(p)
    }

    private fun assertUntouched(p: Path, before: Snapshot) {
        assertContentEquals(before.bytes, Files.readAllBytes(p), "source bytes changed")
        assertEquals(before.bytes.size.toLong(), Files.size(p), "source size changed")
        assertEquals(before.mtime, Files.getLastModifiedTime(p), "source mtime changed")
    }

    @Test
    fun importOneFile() = runBlocking {
        val src = fixture("cbr.mp3")
        val before = Snapshot(src)
        val digest = sha(before.bytes)

        val r = importer.import(listOf(source(src)))

        val id = assertIs<ImportOutcome.Imported>(r.outcomes.single()).recordingId
        assertEquals(Ids.fromNaturalKey("file:$digest"), id)
        val rec = requireNotNull(db.recordingDao().getById(id))
        assertEquals(SourceKind.IMPORT.name, rec.sourceKind)
        assertNull(rec.folderId, "an import lands in Unfiled")
        assertEquals(digest, rec.sourceKey)
        assertEquals(digest, rec.audioSha256)
        val blob = requireNotNull(db.audioBlobDao().get(digest))
        assertNull(blob.localLostAtMs)
        assertEquals(listOf(id), db.recordingDao().safeRecordingIds(), "derived-safe (T-03)")
        assertEquals("mp3", blob.ext)
        assertEquals("PLAYABLE", blob.decodeStatus)
        assertEquals(5_064L to 5_064L, rec.durationMs to blob.durationMs, "its 211 frames of 24 ms, the silent first one included (#c-04-spans); the decode check says 5,000")
        val stored = vault.pathFor(digest, "mp3")
        assertEquals(listOf(stored), audioFiles())
        assertContentEquals(before.bytes, Files.readAllBytes(stored))
        assertEquals(emptyList(), stagingFiles(), "no staging part left")
        assertEquals(listOf("mp3"), decode.calls)
        assertUntouched(src, before)
    }

    /**
     * MO-WR-01: two MP3s one after the other, as recorders make them. The header of the first counts only its own half, and a decoder
     * believes it. Every other format keeps what the decoder says.
     */
    @Test
    fun anMp3IsAsLongAsItsFrames() = runBlocking {
        val half = mp3Frames(3_334)
        val decoder = FakeDecodeCheck(mapOf("mp3" to DecodeCheckResult.Playable(120_033), "wav" to DecodeCheckResult.Playable(120_033)))
        val importer = Importer(vault, db, decoder, clock, appScope)
        suspend fun lengths(src: ImportSource): Pair<Long?, Long?> {
            val id = assertIs<ImportOutcome.Imported>(importer.import(listOf(src)).outcomes.single()).recordingId
            val rec = requireNotNull(db.recordingDao().getById(id))
            return rec.durationMs to requireNotNull(db.audioBlobDao().get(rec.audioSha256!!)).durationMs
        }
        assertEquals<Pair<Long?, Long?>>(240_048L to 240_048L, lengths(ImportSource({ (half + half).inputStream() }, "joined.mp3")))
        assertEquals<Pair<Long?, Long?>>(120_033L to 120_033L, lengths(source(fixture("s16.wav"))))
    }

    @Test
    fun alreadyInLibrary() = runBlocking {
        val src = fixture("cbr.mp3")
        val first = assertIs<ImportOutcome.Imported>(importer.import(listOf(source(src))).outcomes.single()).recordingId
        clock.now += 60_000
        val again = importer.import(listOf(source(src, "renamed copy.mp3"))).outcomes.single()
        assertEquals(ImportOutcome.AlreadyInLibrary(first), again)
        assertEquals(1L, count("recording"))
        assertEquals(1L, count("audio_blob"))
        assertEquals(1, audioFiles().size)
        assertEquals(emptyList(), stagingFiles())
        assertEquals("cbr", db.recordingDao().getById(first)?.title, "the first import's title stays")
    }

    /** D-13 + UI-SPEC "Import the original file again": re-importing the bytes of a lost blob makes it safe again. */
    @Test
    fun reimportRestoresLostBlob() = runBlocking {
        val src = fixture("s16.wav")
        val id = assertIs<ImportOutcome.Imported>(importer.import(listOf(source(src))).outcomes.single()).recordingId
        val digest = sha(Files.readAllBytes(src))
        val stored = vault.pathFor(digest, "wav")
        Files.move(stored, dir.resolve("lost.wav")) // the file is really gone from the vault
        assertEquals(1, vault.startupCheck(db), "the app notices the missing file by itself")
        assertEquals(emptyList(), db.recordingDao().safeRecordingIds())
        assertEquals(ImportOutcome.AlreadyInLibrary(id), importer.import(listOf(source(src))).outcomes.single())
        assertEquals(listOf(id), db.recordingDao().safeRecordingIds())
        assertEquals(listOf(stored), audioFiles())
        assertContentEquals(Files.readAllBytes(src), Files.readAllBytes(stored), "Safe means the bytes are back in the vault")
        assertEquals(0, vault.startupCheck(db), "and the next start agrees")
        assertEquals(1L, count("recording"))
    }

    /** P5-WR-08: the app dying at any commit step leaves no row or a safe one, never a false Safe; importing again works. */
    @Test
    fun crashAtEveryCommitStepIsRecoverable() = runBlocking {
        for (step in CommitStep.entries) {
            val root = createTempDirectory("importer-crash")
            val crashDb = openVaultDatabase(root.resolve("vault.db"))
            try {
                val src = fixture("cbr.mp3")
                val digest = sha(Files.readAllBytes(src))
                val data = root.resolve("data")
                val dying = VaultStore(data, clock) { if (it == step) throw Crash() } // an Error: nothing may catch it
                assertFailsWith<Crash>("$step") { Importer(dying, crashDb, decode, clock, appScope).import(listOf(source(src))) }
                assertEquals(emptyList(), crashDb.recordingDao().safeRecordingIds(), "$step: nothing is Safe before the commit")
                assertNull(crashDb.recordingDao().getById(Ids.fromNaturalKey("file:$digest")), "$step: no half-made row")

                val healthy = VaultStore(data, clock)
                val again = Importer(healthy, crashDb, decode, clock, appScope).import(listOf(source(src))).outcomes.single()
                val id = assertIs<ImportOutcome.Imported>(again, "$step").recordingId
                assertEquals(listOf(id), crashDb.recordingDao().safeRecordingIds(), "$step")
                val stored = healthy.pathFor(digest, "mp3")
                assertEquals(listOf(stored), data.resolve("vault/audio").listDirectoryEntries(), "$step: one copy")
                assertContentEquals(Files.readAllBytes(src), Files.readAllBytes(stored), "$step")
            } finally {
                crashDb.close()
            }
        }
    }

    private class Crash : Error("simulated kill")

    @Test
    fun refusals() = runBlocking {
        val truncated = fixture("truncated.mp3")
        val decodeRefuses = FakeDecodeCheck(mapOf(sha(Files.readAllBytes(truncated)) to DecodeCheckResult.Unplayable("decode failed")))
        val imp = Importer(vault, db, decodeRefuses, clock, appScope)
        fun reasonOf(name: String) = runBlocking { assertIs<ImportOutcome.Refused>(imp.import(listOf(source(fixture(name)))).outcomes.single()).reason }

        assertEquals(RefuseReason.NOT_AUDIO, reasonOf("text.mp3"))
        for (name in listOf("native.flac", "adts.aac", "mp3-in.wav")) assertEquals(RefuseReason.UNSUPPORTED_FORMAT, reasonOf(name), name)
        assertEquals(RefuseReason.EMPTY, reasonOf("empty.mp3"))
        assertEquals(emptyList(), decodeRefuses.calls, "nothing the sniff refused reached the decoder")
        assertEquals(RefuseReason.DECODE_FAILED, reasonOf("truncated.mp3"))

        // Over 2 GiB by the provider's size: refused without opening the stream.
        var opened = 0
        val huge = ImportSource({ opened++; Files.newInputStream(fixture("cbr.mp3")) }, "huge.mp3", sizeBytes = Importer.MAX_FILE_BYTES + 1)
        assertEquals(ImportOutcome.Refused(RefuseReason.TOO_LARGE), imp.import(listOf(huge)).outcomes.single())
        assertEquals(0, opened)

        // A size that lies: the copy itself stops at the cap.
        val capped = Importer(vault, db, decodeRefuses, clock, appScope, maxFileBytes = 10_000)
        assertEquals(ImportOutcome.Refused(RefuseReason.TOO_LARGE), capped.import(listOf(source(fixture("cbr.mp3")))).outcomes.single())

        // The disk refuses the staging write: "Not enough storage".
        val fullVault = object : VaultStore(dataDir, clock) {
            override fun openStaging(id: String, append: Boolean): OutputStream {
                val real = super.openStaging(id, append)
                return object : OutputStream() {
                    override fun write(b: Int) = throw IOException("No space left on device")
                    override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("No space left on device")
                    override fun close() = real.close()
                }
            }
        }
        val full = Importer(fullVault, db, decodeRefuses, clock, appScope)
        assertEquals(ImportOutcome.Refused(RefuseReason.TOO_LARGE), full.import(listOf(source(fixture("cbr.mp3")))).outcomes.single())

        // Batch of 51: the 51st is refused TOO_LARGE and never opened.
        var opened51 = false
        val batch = List(50) { source(fixture("text.mp3")) } + ImportSource({ opened51 = true; Files.newInputStream(fixture("cbr.mp3")) }, "51.mp3")
        val outcomes = imp.import(batch).outcomes
        assertEquals(51, outcomes.size)
        assertEquals(List(50) { ImportOutcome.Refused(RefuseReason.NOT_AUDIO) }, outcomes.take(50))
        assertEquals(ImportOutcome.Refused(RefuseReason.TOO_LARGE), outcomes[50])
        assertFalse(opened51)

        assertEquals(0L, count("recording"), "a refusal leaves no row")
        assertEquals(0L, count("audio_blob"))
        assertEquals(emptyList(), audioFiles(), "a refusal leaves no vault file")
        assertEquals(emptyList(), stagingFiles(), "every staging part discarded")
        assertEquals("Not a supported audio format (m4a, mp3, wav, ogg, opus).", RefuseReason.NOT_AUDIO.copy)
        assertEquals(RefuseReason.NOT_AUDIO.copy, RefuseReason.UNSUPPORTED_FORMAT.copy, "UI-SPEC has one format line")
        for (r in RefuseReason.entries) assertTrue(r.copy.isNotBlank() && '\n' !in r.copy, "$r has one line of copy")
    }

    /** P3-WR-08: a disk or database error on one file is that file's refusal; the rest of the batch still imports. */
    @Test
    fun errorOnOneFileNeverDropsTheRestOfTheBatch() = runBlocking {
        val lines = CopyOnWriteArrayList<String>()
        val old = AppLog.sink
        AppLog.sink = { lines += it }
        var commits = 0
        val failing = VaultStore(dataDir, clock) { if (it == CommitStep.FSYNC_FILE && ++commits == 2) throw IOException("disk $SENTINEL_NAME") }
        val imp = Importer(failing, db, decode, clock, appScope)
        try {
            db.useWriterConnection { c ->
                c.usePrepared(
                    """CREATE TRIGGER record_fails BEFORE INSERT ON recording WHEN NEW.title = 'vbr-id3'
                       BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END""",
                ) { it.step() }
            }
            val r = imp.import(listOf("cbr.mp3", "s16.wav", "vbr-id3.mp3", "opus.ogg").map { source(fixture(it)) })
            assertIs<ImportOutcome.Imported>(r.outcomes[0])
            assertEquals(ImportOutcome.Refused(RefuseReason.TOO_LARGE), r.outcomes[1], "fsync failed: the disk")
            assertEquals(ImportOutcome.Refused(RefuseReason.GRANT_LOST), r.outcomes[2], "the database write failed")
            assertIs<ImportOutcome.Imported>(r.outcomes[3])
            assertEquals(4, r.outcomes.size)
            assertEquals(2L, count("recording"), "a failed file leaves no row")
            assertEquals(emptyList(), stagingFiles())
            assertFalse(lines.any { SENTINEL_NAME in it }, "an exception message reached the log")

            db.useWriterConnection { c -> c.usePrepared("DROP TRIGGER record_fails") { it.step() } }
            val again = imp.import(listOf("s16.wav", "vbr-id3.mp3").map { source(fixture(it)) }).outcomes
            assertTrue(again.all { it is ImportOutcome.Imported }, "sharing the files again imports them: $again")
        } finally {
            AppLog.sink = old
        }
    }

    /** 02-12: ALAC on a device with no ALAC decoder is refused with its own line, and the source is untouched. */
    @Test
    fun alacWithNoDecoderIsRefusedWithItsOwnLineAndTheSourceUntouched() = runBlocking {
        val src = fixture("alac.m4a")
        val before = sha(Files.readAllBytes(src))
        val noAlac = FakeDecodeCheck(mapOf(before to DecodeCheckResult.NoDecoder("audio/alac")))
        val imp = Importer(vault, db, noAlac, clock, appScope)
        assertEquals(ImportOutcome.Refused(RefuseReason.ALAC_NOT_ON_DEVICE), imp.import(listOf(source(src))).outcomes.single())
        assertEquals("Apple Lossless (ALAC) can't play on this phone. Import it on the Mac instead.", RefuseReason.ALAC_NOT_ON_DEVICE.copy)
        assertTrue(Files.isRegularFile(src), "the source is never moved or deleted")
        assertEquals(before, sha(Files.readAllBytes(src)), "the source bytes are untouched")
        assertEquals(0L, count("recording"), "a refusal leaves no row")
        assertEquals(emptyList(), audioFiles(), "a refusal leaves no vault file")
        assertEquals(emptyList(), stagingFiles(), "the staging part is discarded")
    }

    @Test
    fun hostileNames() = runBlocking {
        val lines = CopyOnWriteArrayList<String>()
        val old = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val cases = listOf(
                "../../x.mp3" to "cbr.mp3",
                "a\u0000b.mp3" to "vbr-id3.mp3",
                "\u202Eevil.mp3" to "s16.wav",
                "../$SENTINEL_NAME" to "f32.wav",
            )
            val sources = cases.map { (name, f) -> source(fixture(f), name) }
            val outcomes = importer.import(sources).outcomes
            val titles = outcomes.map { db.recordingDao().getById(assertIs<ImportOutcome.Imported>(it).recordingId)?.title }
            assertEquals(listOf("x", "ab", "evil", SENTINEL_NAME.removeSuffix(".mp3")), titles)

            for ((_, f) in cases) {
                val bytes = Files.readAllBytes(fixture(f))
                val ext = (AudioSniffer.sniff(fixture(f)) as Sniffed.Audio).ext
                assertContentEquals(bytes, Files.readAllBytes(vault.pathFor(sha(bytes), ext)), "lands at audio/<sha>.<ext>")
            }
            val hex = Regex("[0-9a-f]{64}\\.(ogg|mp3|m4a|wav)")
            assertTrue(audioFiles().all { hex.matches(it.fileName.toString()) }, "vault names are hashes only: ${audioFiles().map { it.fileName }}")
            Files.walk(dir).use { w -> assertTrue(w.noneMatch { "evil" in it.toString() || SENTINEL_NAME in it.toString() }, "a name reached the disk") }

            val logged = lines.joinToString("\n")
            assertTrue(lines.isNotEmpty())
            for (raw in cases.map { it.first } + listOf("evil", "x.mp3", "ab.mp3", "NAME_SENTINEL")) assertFalse(raw in logged, "log carries a display name")
            assertFalse(SENTINEL_NAME in sources.toString() + outcomes.toString(), "toString carries a display name")
        } finally {
            AppLog.sink = old
        }
        assertEquals("Imported recording", sanitiseTitle(null))
        assertEquals("Imported recording", sanitiseTitle(" .mp3 "))
        assertEquals("Imported recording", sanitiseTitle("\u0007\u2066\u2069"))
        assertEquals("Meeting v1.2 notes", sanitiseTitle("C:\\Users\\me\\Meeting   v1.2\tnotes"))
        assertEquals("मीटिंग नोट्स", sanitiseTitle("मीटिंग नोट्स.m4a"), "Devanagari (with its joiners) survives")
        assertEquals(120, sanitiseTitle("a".repeat(500)).length)
    }

    @Test
    fun interrupted() = runBlocking {
        val src = fixture("cbr.mp3")
        val dying = ImportSource({ FailingStream(Files.newInputStream(src), failAfter = 10_000) }, "cut.mp3")
        assertEquals(ImportOutcome.Refused(RefuseReason.GRANT_LOST), importer.import(listOf(dying)).outcomes.single())
        val revoked = ImportSource({ throw SecurityException("grant revoked") }, "revoked.mp3")
        assertEquals(ImportOutcome.Refused(RefuseReason.GRANT_LOST), importer.import(listOf(revoked)).outcomes.single())
        assertEquals(0L, count("recording"))
        assertEquals(0L, count("audio_blob"))
        assertEquals(emptyList(), audioFiles())
        assertEquals(emptyList(), stagingFiles(), "the staging part is discarded")
        assertEquals("The import was interrupted. Share the file again.", RefuseReason.GRANT_LOST.copy)
    }

    /** Reads normally until [failAfter] bytes, then throws like a revoked content:// grant. */
    private class FailingStream(private val inner: InputStream, private val failAfter: Int) : InputStream() {
        private var n = 0
        override fun read(): Int = if (n >= failAfter) throw IOException("stream closed") else inner.read().also { if (it >= 0) n++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (n >= failAfter) throw IOException("stream closed")
            return inner.read(b, off, minOf(len, failAfter - n)).also { if (it > 0) n += it }
        }
        override fun close() = inner.close()
    }

    /**
     * P3-WR-18: only a copy no row refers to and no running import is writing is discarded. Everything else in staging
     * keeps its bytes: a download's partial, a v7 id that a recording or a job holds, and a file that is not an id.
     */
    @Test
    fun onlyAbandonedCopiesAreDiscarded() = runBlocking<Unit> {
        val rec = requireNotNull(
            assertIs<ImportOutcome.Imported>(importer.import(listOf(source(fixture("s16.wav")))).outcomes.single()).recordingId
                .let { db.recordingDao().getById(it) },
        )
        assertEquals(0, importer.discardAbandonedCopies(), "nothing left behind")
        fun leave(id: String) = vault.stagingFile(id).also { Files.write(it, byteArrayOf(1, 2, 3)) }
        val held = Ids.newV7().also { db.recordingDao().insertIgnore(rec.copy(id = it, sourceKey = "held", audioSha256 = null)) }
        val queued = Ids.newV7().also {
            db.recordingDao().insertIgnore(rec.copy(id = "r-$it", sourceKey = "queued", audioSha256 = null))
            db.useWriterConnection { c ->
                c.usePrepared(
                    """INSERT INTO job (id, kind, recordingId, dedupeKey, state, attempt, nextRunAtMs, createdAtMs, updatedAtMs)
                       VALUES ('j1', 'DOWNLOAD_AUDIO', 'r-$it', '$it', 'QUEUED', 0, 0, 0, 0)""",
                ) { st -> st.step() }
            }
        }
        val kept = listOf(leave(held), leave(queued), leave(Ids.fromNaturalKey("plaud:u1/f1")), leave("notes"))
        val abandoned = leave(Ids.newV7())

        val decoding = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val slow = object : AudioDecodeCheck {
            override suspend fun check(path: String, ext: String): DecodeCheckResult {
                decoding.countDown()
                gate.await(5, TimeUnit.SECONDS)
                return decode.check(path, ext)
            }
        }
        val busy = Importer(vault, db, slow, clock, appScope)
        val running = appScope.async { busy.import(listOf(source(fixture("cbr.mp3")))) }
        assertTrue(decoding.await(5, TimeUnit.SECONDS), "control: the import's copy is in staging")

        assertEquals(1, busy.discardAbandonedCopies())
        assertFalse(abandoned.exists())
        for (f in kept) assertContentEquals(byteArrayOf(1, 2, 3), Files.readAllBytes(f), f.fileName.toString())
        gate.countDown()
        assertIs<ImportOutcome.Imported>(running.await().outcomes.single(), "the running import was cut short")
    }

    @Test
    fun concurrentSameBytes() = runBlocking {
        val src = fixture("vbr-id3.mp3")
        val bothCopying = CountDownLatch(2)
        fun gated() = ImportSource({
            val inner = Files.newInputStream(src)
            object : InputStream() {
                private var first = true
                private fun gate() {
                    if (first) { first = false; bothCopying.countDown(); bothCopying.await(10, TimeUnit.SECONDS) }
                }
                override fun read(): Int { gate(); return inner.read() }
                override fun read(b: ByteArray, off: Int, len: Int): Int { gate(); return inner.read(b, off, len) }
                override fun close() = inner.close()
            }
        }, "same.mp3")
        val a = async(Dispatchers.IO) { importer.import(listOf(gated())).outcomes.single() }
        val b = async(Dispatchers.IO) { importer.import(listOf(gated())).outcomes.single() }
        val outcomes = listOf(a.await(), b.await())
        assertEquals(0L, bothCopying.count, "both copies were in flight together")
        val id = Ids.fromNaturalKey("file:${sha(Files.readAllBytes(src))}")
        assertEquals(setOf(ImportOutcome.Imported(id), ImportOutcome.AlreadyInLibrary(id)), outcomes.toSet())
        assertEquals(1L, count("audio_blob"))
        assertEquals(1L, count("recording"))
        assertEquals(1, audioFiles().size)
        assertEquals(emptyList(), stagingFiles())
    }

    @Test
    fun adoptLegacy() = runBlocking {
        val legacy = Files.createDirectories(dataDir.resolve("import"))
        val names = listOf("opus.ogg", "aac.m4a")
        val copies = names.map { n ->
            val bytes = Files.readAllBytes(fixture(n))
            Files.write(legacy.resolve("${sha(bytes)}.${n.substringAfterLast('.')}"), bytes)
        }
        Files.write(legacy.resolve("import-123.part"), byteArrayOf(1, 2, 3)) // a Phase-1 temp partial: skipped
        val before = copies.map { Snapshot(it) }

        val r = importer.adoptLegacyImports(legacy)

        assertEquals(2, r.outcomes.size)
        assertTrue(r.outcomes.all { it is ImportOutcome.Imported }, "${r.outcomes}")
        assertEquals(2L, count("recording"))
        copies.zip(before).forEach { (p, s) -> assertUntouched(p, s) }
        assertTrue(Files.exists(legacy.resolve("import-123.part")))
        assertEquals(setOf("ogg", "m4a"), audioFiles().map { it.fileName.toString().substringAfterLast('.') }.toSet())
        assertEquals(List(2) { "Imported recording" }, r.outcomes.map { db.recordingDao().getById((it as ImportOutcome.Imported).recordingId)?.title })
        // Running it again changes nothing.
        assertTrue(importer.adoptLegacyImports(legacy).outcomes.all { it is ImportOutcome.AlreadyInLibrary })
        assertEquals(2L, count("recording"))
        assertEquals(ImportBatchResult(emptyList()), importer.adoptLegacyImports(dataDir.resolve("no-such-dir")))
    }

    @Test
    fun copyNotMove() = runBlocking {
        val truncated = fixture("truncated.mp3")
        val imp = Importer(vault, db, FakeDecodeCheck(mapOf(sha(Files.readAllBytes(truncated)) to DecodeCheckResult.Unplayable("decode failed"))), clock, appScope)
        // Work on copies in a temp folder, so a failure here can never touch the committed fixtures.
        val srcDir = Files.createDirectories(dir.resolve("user-files"))
        val all = listOf("cbr.mp3", "cbr.mp3", "opus.opus", "text.mp3", "native.flac", "empty.mp3", "truncated.mp3")
        val sources = all.mapIndexed { i, n -> Files.copy(fixture(n), srcDir.resolve("$i-$n")) }
        val before = sources.map { Snapshot(it) }
        val outcomes = imp.import(sources.map { source(it) }).outcomes
        assertEquals(
            listOf(ImportOutcome.Imported::class, ImportOutcome.AlreadyInLibrary::class, ImportOutcome.Imported::class) +
                List(4) { ImportOutcome.Refused::class },
            outcomes.map { it::class },
        )
        sources.zip(before).forEach { (p, s) -> assertUntouched(p, s) }
        assertEquals(sources.size, srcDir.listDirectoryEntries().size, "nothing added to or removed from the user's folder")
    }

    private companion object {
        /** C-08 sentinel; same literal as 02-07's `privacy/Sentinels.kt`, which supersedes this copy. */
        const val SENTINEL_NAME = "NAME_SENTINEL_e2.mp3" // pragma: allowlist secret gitleaks:allow
    }
}
