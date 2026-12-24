package com.markxailabs.markora.vault

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.fakes.TestClock
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-13 / C-04 verification: every check is shown to pass on good bytes and to fail on exactly the damage it
 * exists for (flipped byte, truncation, wrong size, wrong ETag, duration off), for Opus and for Vorbis Ogg.
 * The `ported_*` cases carry the Phase-1 DropImportTest / ImportCopierTest guarantees onto the vault.
 */
class VaultVerifyTest {
    private val fixtures: Path = Paths.get(System.getProperty("markora.fixtures"))
    private val opus: ByteArray = Files.readAllBytes(fixtures.resolve("opus.ogg"))
    private val vorbis: ByteArray = Files.readAllBytes(fixtures.resolve("vorbis.ogg"))
    private val plaudShape: ByteArray = Files.readAllBytes(fixtures.resolve("plaud-shape.ogg"))
    private val dir: Path = createTempDirectory("verify")

    private fun file(bytes: ByteArray, name: String = "x.part"): Path = dir.resolve(name).also { it.writeBytes(bytes) }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHexString()
    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b).toHexString()
    private fun flip(b: ByteArray, at: Int) = b.copyOf().also { it[at] = (it[at].toInt() xor 0x01).toByte() }

    private fun plaud(b: ByteArray, size: Long? = b.size.toLong(), etag: String? = null, api: Long? = OPUS_MS) =
        Expectation(size, etag, api, SourceKind.PLAUD, sha(b))

    private fun ok(r: VerifyResult): VerifyResult.Ok = assertIs<VerifyResult.Ok>(r, "expected a pass, got $r")
    private fun fail(r: VerifyResult, reason: RejectReason) = assertEquals(VerifyResult.Fail(reason), r)

    @Test
    fun opusPasses() {
        val r = ok(VaultVerify.verify(file(opus), plaud(opus)))
        assertEquals("SHA+LEN+OGGCRC+DUR", r.verifyMethod)
        assertEquals(sha(opus), r.sha256)
        assertEquals(md5(opus), r.md5)
        assertEquals(opus.size.toLong(), r.sizeBytes)
        assertEquals("ogg", r.ext)
        val measured = requireNotNull(r.durationMs)
        assertTrue(kotlin.math.abs(measured - OPUS_MS) <= 30, "measured $measured ms for the 5 s sweep")
        assertNull(r.verifyWarning)
    }

    @Test
    fun opusWithPlainEtagAddsEtag() {
        val r = ok(VaultVerify.verify(file(opus), plaud(opus, etag = "\"${md5(opus)}\"")))
        assertEquals("SHA+LEN+ETAG+OGGCRC+DUR", r.verifyMethod)
    }

    /** P5-WR-12: Plaud's real layout, the Opus stream grouped with a non-audio one, passes every check like a plain file. */
    @Test
    fun plaudShapedFilePasses() {
        val r = ok(VaultVerify.verify(file(plaudShape), plaud(plaudShape, etag = "\"${md5(plaudShape)}\"", api = PLAUD_SHAPE_MS)))
        assertEquals("SHA+LEN+ETAG+OGGCRC+DUR", r.verifyMethod)
        assertEquals("ogg", r.ext)
        assertEquals(PLAUD_SHAPE_MS, r.durationMs, "the length of the Opus stream")
        assertNull(r.verifyWarning)
    }

    /**
     * The same file cut at every page boundary. With the size Plaud declared, every cut is refused. Without it (an
     * import), a cut that lost audio is refused; only the cut of the last page, which is not audio, may pass.
     */
    @Test
    fun plaudShapedFileMissingItsEndIsRefused() {
        val boundaries = pageOffsets(plaudShape)
        assertEquals(15, boundaries.size, "fixture shape")
        for (at in boundaries.drop(1)) {
            val cut = plaudShape.copyOf(at)
            fail(VaultVerify.verify(file(cut), plaud(cut, size = plaudShape.size.toLong(), api = null)), RejectReason.SIZE_MISMATCH)
            if (at != boundaries.last()) fail(VaultVerify.verify(file(cut), plaud(cut, api = null)), RejectReason.OGG_NO_EOS)
        }
        val audioWhole = file(plaudShape.copyOf(boundaries.last()))
        OggOpusReader(audioWhole).use { cut ->
            OggOpusReader(fixtures.resolve("plaud-shape.ogg")).use { whole ->
                assertEquals(whole.packets().map { sha(it.data) }.toList(), cut.packets().map { sha(it.data) }.toList(), "the last page holds no audio")
            }
        }
    }

    /** A flipped byte in either stream is caught: the page checksums cover the non-audio pages too. */
    @Test
    fun plaudShapedFileFlippedByteFails() {
        for (page in pageOffsets(plaudShape)) {
            val bad = flip(plaudShape, page + 40) // inside every page's body
            fail(VaultVerify.verify(file(bad), plaud(bad, api = null)), RejectReason.OGG_CRC)
        }
    }

    private fun pageOffsets(b: ByteArray): List<Int> {
        val out = ArrayList<Int>()
        var pos = 0
        while (pos < b.size) {
            out += pos
            val segments = b[pos + 26].toInt() and 0xff
            pos += 27 + segments + (0 until segments).sumOf { b[pos + 27 + it].toInt() and 0xff }
        }
        return out
    }

    @Test
    fun vorbisOggPasses() {
        val r = ok(VaultVerify.verify(file(vorbis), Expectation(vorbis.size.toLong(), null, null, SourceKind.IMPORT, sha(vorbis))))
        assertEquals("SHA+LEN+OGGCRC", r.verifyMethod)
        assertNull(r.durationMs, "no OpusHead: duration comes from the importer's decode check (C-11)")
        assertEquals(OggOpusReader.scanPages(dir.resolve("x.part")).firstPacketMagic?.substring(1, 7), "vorbis")
    }

    @Test
    fun vorbisFlippedByteFails() {
        val bad = flip(vorbis, vorbis.size / 2)
        fail(VaultVerify.verify(file(bad), Expectation(null, null, null, SourceKind.IMPORT, sha(bad))), RejectReason.OGG_CRC)
    }

    @Test
    fun opusFlippedByteFails() {
        val bad = flip(opus, opus.size / 2)
        // The stream hash is of the received (damaged) bytes and no ETag is known: only the Ogg CRC can catch it.
        fail(VaultVerify.verify(file(bad), plaud(bad)), RejectReason.OGG_CRC)
    }

    @Test
    fun truncatedMidPageFails() {
        val cut = opus.copyOf(opus.size * 7 / 10)
        fail(VaultVerify.verify(file(cut), plaud(cut, api = null)), RejectReason.OGG_CRC)
    }

    @Test
    fun truncatedAtPageBoundaryHasNoEos() {
        val boundary = OggOpusReader(file(opus, "full.ogg")).use { r -> r.pages[r.pages.size / 2].offset.toInt() }
        val cut = opus.copyOf(boundary)
        val scan = OggOpusReader.scanPages(file(cut))
        assertEquals(0, scan.crcFailures, "every remaining page is whole")
        fail(VaultVerify.verify(file(cut), plaud(cut, api = null)), RejectReason.OGG_NO_EOS)
    }

    @Test
    fun trailingGarbageFails() {
        val bad = opus + "not a page".encodeToByteArray()
        fail(VaultVerify.verify(file(bad), plaud(bad, api = null)), RejectReason.OGG_CRC)
    }

    @Test
    fun wrongExpectedSizeFails() {
        fail(VaultVerify.verify(file(opus), plaud(opus, size = opus.size + 1L)), RejectReason.SIZE_MISMATCH)
        fail(VaultVerify.verify(file(opus), plaud(opus, size = opus.size - 1L)), RejectReason.SIZE_MISMATCH)
    }

    @Test
    fun streamHashMismatchFails() {
        val e = Expectation(null, null, null, SourceKind.PLAUD, sha(flip(opus, 100)))
        fail(VaultVerify.verify(file(opus), e), RejectReason.HASH_MISMATCH)
    }

    @Test
    fun plainEtagMismatchFails() {
        fail(VaultVerify.verify(file(opus), plaud(opus, etag = "\"${md5(vorbis)}\"")), RejectReason.ETAG_MISMATCH)
    }

    @Test
    fun multipartEtagPassesWithWarning() {
        val r = ok(VaultVerify.verify(file(opus), plaud(opus, etag = "\"${md5(vorbis)}-3\"")))
        assertEquals("etag-multipart", r.verifyWarning)
        assertEquals("SHA+LEN+OGGCRC+DUR", r.verifyMethod, "a multipart ETag is not an MD5 check")
    }

    @Test
    fun durationTolerance() {
        fail(VaultVerify.verify(file(opus), plaud(opus, api = OPUS_MS + 1_200)), RejectReason.DURATION_MISMATCH)
        fail(VaultVerify.verify(file(opus), plaud(opus, api = OPUS_MS - 1_200)), RejectReason.DURATION_MISMATCH)
        assertEquals("SHA+LEN+OGGCRC+DUR", ok(VaultVerify.verify(file(opus), plaud(opus, api = OPUS_MS + 400))).verifyMethod)
        assertEquals("SHA+LEN+OGGCRC+DUR", ok(VaultVerify.verify(file(opus), plaud(opus, api = OPUS_MS - 400))).verifyMethod)
    }

    /**
     * D-13 amendment 2026-12-06 (WINDOWS #41): Plaud's `get_file` `duration` has no documented unit, so verify accepts a
     * measured duration matching it as ms OR as s (C-04 `durationUnit`), and refuses one matching neither.
     */
    @Test
    fun durationUnitDecides() {
        assertEquals(DurationUnit.MS, VaultVerify.durationUnit(5_006, 5_006))
        assertEquals(DurationUnit.S, VaultVerify.durationUnit(5, 5_006))
        assertEquals(DurationUnit.BOTH, VaultVerify.durationUnit(1, 600))
        assertEquals(DurationUnit.NEITHER, VaultVerify.durationUnit(50_000, 5_006))
        assertEquals(DurationUnit.NEITHER, VaultVerify.durationUnit(Long.MAX_VALUE, 5_006)) // no overflow

        val measured = requireNotNull(ok(VaultVerify.verify(file(opus), plaud(opus, api = null))).durationMs)
        fun raw(r: Long) = Expectation(opus.size.toLong(), null, null, SourceKind.PLAUD, sha(opus), apiDurationRaw = r)
        assertEquals("SHA+LEN+OGGCRC+DUR", ok(VaultVerify.verify(file(opus), raw(Math.round(measured / 1000.0)))).verifyMethod)
        fail(VaultVerify.verify(file(opus), raw(50_000)), RejectReason.DURATION_MISMATCH)
    }

    @Test
    fun emptyAndNonAudioFail() {
        fail(VaultVerify.verify(file(ByteArray(0)), Expectation(null, null, null, SourceKind.IMPORT, null)), RejectReason.EMPTY)
        val text = Files.readAllBytes(fixtures.resolve("text.mp3"))
        fail(VaultVerify.verify(file(text), Expectation(null, null, null, SourceKind.IMPORT, null)), RejectReason.UNSUPPORTED_FORMAT)
    }

    /** C-04/C-11: a non-Ogg file is stored under the ext the magic-byte sniff names (02-06 closes the Ogg-only stub). */
    @Test
    fun nonOggStoredBySniff() {
        val mp3 = Files.readAllBytes(fixtures.resolve("cbr.mp3"))
        val r = ok(VaultVerify.verify(file(mp3), Expectation(mp3.size.toLong(), null, null, SourceKind.IMPORT, sha(mp3))))
        assertEquals("mp3", r.ext)
        assertEquals("audio/mpeg", r.mime)
        assertEquals("SHA+LEN", r.verifyMethod)
        assertNull(r.durationMs, "the importer's decode check supplies a non-Ogg duration")
        fail(VaultVerify.verify(file(mp3), Expectation(mp3.size.toLong() + 1, null, null, SourceKind.IMPORT, sha(mp3))), RejectReason.SIZE_MISMATCH)
        fail(VaultVerify.verify(file(mp3), Expectation(null, null, null, SourceKind.IMPORT, sha(opus))), RejectReason.HASH_MISMATCH)
        for ((name, ext) in listOf("aac.m4a" to "m4a", "s16.wav" to "wav", "f32.wav" to "wav", "vbr-id3.mp3" to "mp3")) {
            val b = Files.readAllBytes(fixtures.resolve(name))
            assertEquals(ext, ok(VaultVerify.verify(file(b), Expectation(null, null, null, SourceKind.IMPORT, sha(b)))).ext, name)
        }
        val flac = Files.readAllBytes(fixtures.resolve("native.flac"))
        fail(VaultVerify.verify(file(flac), Expectation(null, null, null, SourceKind.IMPORT, null)), RejectReason.UNSUPPORTED_FORMAT)
    }

    // ---- ported from desktopApp DropImportTest and androidApp ImportCopierTest (both twins of one rule set) ----

    private fun vault() = VaultStore(dir.resolve("data"), TestClock())

    private fun commitCopy(v: VaultStore, id: String, bytes: ByteArray): CommitResult = runBlocking {
        val staging = v.stagingFile(id)
        staging.writeBytes(bytes)
        v.commit(staging, Expectation(bytes.size.toLong(), null, null, SourceKind.IMPORT, sha(bytes)))
    }

    /** importAbcIsNamedByItsSha256 / copyOfAbcIsNamedByItsSha256: named by its hash, same bytes, nothing left over. */
    private fun hashNamesContent() {
        val v = vault()
        val r = assertIs<CommitResult.Committed>(commitCopy(v, "a", opus))
        assertEquals(sha(opus), r.sha256)
        assertEquals(opus.size.toLong(), r.sizeBytes)
        val target = v.pathFor(sha(opus), "ogg")
        assertContentEquals(opus, target.readBytes())
        assertEquals(listOf(target), dir.resolve("data/vault/audio").listDirectoryEntries())
        assertEquals(emptyList(), dir.resolve("data/vault/staging").listDirectoryEntries(), "no temp file left behind")
    }

    /** sameContentTwiceLeavesOneFile / identicalContentTwiceLeavesOneFile (D-09: identical bytes stored once). */
    private fun identicalBytesStoredOnce() {
        val v = vault()
        val a = assertIs<CommitResult.Committed>(commitCopy(v, "a", opus))
        val b = assertIs<CommitResult.Committed>(commitCopy(v, "b", opus))
        assertEquals(a.sha256, b.sha256)
        assertEquals(1, dir.resolve("data/vault/audio").listDirectoryEntries().size)
        assertEquals(emptyList(), dir.resolve("data/vault/staging").listDirectoryEntries())
    }

    /** corruptExistingCopyIsReplaced: torn (short) and same-size wrong copies are replaced only via quarantine. */
    private fun corruptExistingReplacedOnlyThroughQuarantine() {
        for (stale in listOf(opus.copyOf(opus.size / 2), flip(opus, opus.size / 3))) {
            val root = createTempDirectory("ported")
            val v = VaultStore(root, TestClock())
            val target = v.pathFor(sha(opus), "ogg")
            Files.createDirectories(target.parent)
            target.writeBytes(stale)
            val staging = v.stagingFile("a").also { it.writeBytes(opus) }
            assertIs<CommitResult.Committed>(runBlocking {
                v.commit(staging, Expectation(opus.size.toLong(), null, null, SourceKind.IMPORT, sha(opus)))
            })
            assertContentEquals(opus, target.readBytes())
            val quarantined = root.resolve("vault/quarantine").listDirectoryEntries()
            assertEquals(1, quarantined.size, "the damaged copy is kept in quarantine, not overwritten or deleted")
            assertContentEquals(stale, quarantined.single().readBytes())
            assertTrue(quarantined.single().fileName.toString().endsWith("-${target.fileName}"))
        }
    }

    @Test fun ported_DropImportTest_importAbcIsNamedByItsSha256() = hashNamesContent()

    @Test fun ported_ImportCopierTest_copyOfAbcIsNamedByItsSha256() = hashNamesContent()

    @Test fun ported_DropImportTest_sameContentTwiceLeavesOneFile() = identicalBytesStoredOnce()

    @Test fun ported_ImportCopierTest_identicalContentTwiceLeavesOneFile() = identicalBytesStoredOnce()

    @Test fun ported_DropImportTest_corruptExistingCopyIsReplaced() = corruptExistingReplacedOnlyThroughQuarantine()

    @Test fun ported_ImportCopierTest_corruptExistingCopyIsReplaced() = corruptExistingReplacedOnlyThroughQuarantine()

    private companion object {
        const val PLAUD_SHAPE_MS = 2_002L // the Opus stream's last granule, 96120 / 48, pre-skip 0
        const val OPUS_MS = 5_006L // ffprobe: 5.0065 s (5 s sweep + Opus pre-skip/end trimming)
    }
}
