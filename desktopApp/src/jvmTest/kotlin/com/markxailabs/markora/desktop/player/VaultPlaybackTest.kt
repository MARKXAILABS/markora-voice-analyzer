package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.vault.CommitResult
import com.markxailabs.markora.vault.Expectation
import com.markxailabs.markora.vault.VaultStore
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The tracer's last layer: what the vault stores, the Mac player decodes to the end (D-32, C-04). */
class VaultPlaybackTest {
    @Test
    fun vaultCommittedOpusDecodesToTheEnd() = runBlocking {
        val fixture = Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg")
        val vault = VaultStore(createTempDirectory("vault-playback"))
        val staging = vault.stagingFile("t1")
        Files.copy(fixture, staging)

        val result = vault.commit(staging, Expectation(Files.size(fixture), null, null, SourceKind.IMPORT))
        val committed = assertIs<CommitResult.Committed>(result)
        val path = vault.pathFor(committed.sha256, committed.ext)
        assertFalse(Files.isWritable(path), "committed vault file must be read-only")

        val granuleSeconds = OggOpusReader(path).use { r ->
            assertFalse(r.truncated)
            (r.lastGranule - r.startGranule - r.preSkip) / OpusDecoder.RATE.toDouble()
        }
        OpusDecoder(path).use { p ->
            val stats = p.decodeAll()
            assertFalse(stats.truncated)
            assertTrue(stats.samples > 0)
            assertTrue(abs(stats.seconds - granuleSeconds) <= 0.020, "decoded ${stats.seconds} s vs granule $granuleSeconds s")
        }
    }
}
