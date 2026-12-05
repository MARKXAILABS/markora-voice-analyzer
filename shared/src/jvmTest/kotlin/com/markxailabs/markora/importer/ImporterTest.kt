package com.markxailabs.markora.importer

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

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
        assertEquals(5_000L, rec.durationMs, "duration from the decode check")
        val stored = vault.pathFor(digest, "mp3")
        assertEquals(listOf(stored), audioFiles())
        assertContentEquals(before.bytes, Files.readAllBytes(stored))
        assertEquals(emptyList(), stagingFiles(), "no staging part left")
        assertEquals(listOf("mp3"), decode.calls)
        assertUntouched(src, before)
    }
}
