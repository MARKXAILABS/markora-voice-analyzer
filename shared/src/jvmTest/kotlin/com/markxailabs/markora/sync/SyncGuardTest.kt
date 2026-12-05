package com.markxailabs.markora.sync

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.StaticPlaudAuth
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudMcpClient
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * SYNC-05 guards on fakes (C-07, D-06, T-07): a zero or shrunken complete list never deletes, hides or demotes a
 * recording or its audio; a recording is "no longer listed" only after two complete lists without it.
 */
class SyncGuardTest {
    private inner class World(user: String = "u1") {
        val dir: Path = createTempDirectory("guards")
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host, userId = user)
        val net = FakeNet(plaud, s3)
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val sync = SyncEngine(db, PlaudMcpClient(HttpClients(net.engine), StaticPlaudAuth(TOKEN, user)), clock)
        val accountId = Ids.fromNaturalKey("plaud-account:$user")

        fun recs(n: Int, from: Int = 1) = (from until from + n).map {
            FakePlaud.Rec("f$it", "Recording $it", 1_763_000_000_000L + it * 60_000L, 30_000L + it)
        }

        fun id(fileId: String) = Ids.fromNaturalKey("plaud:u1/$fileId")

        /** [n] Plaud recordings listed once, then made safe at the DB level with a distinct blob and vault file each. */
        suspend fun seedSafe(n: Int) {
            plaud.recordings += recs(n)
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            val audio = dir.resolve("vault/audio").createDirectories()
            for (r in plaud.recordings) {
                val sha = MessageDigest.getInstance("SHA-256").digest(r.fileId.toByteArray()).toHexString()
                db.audioBlobDao().insertIgnore(
                    AudioBlobEntity(sha, "0".repeat(32), 1_000, "ogg", "audio/ogg", r.durationMs, "UNCHECKED", clock.now, "SHA+LEN", null, id(r.fileId), null),
                )
                assertEquals(1, db.recordingDao().setAudio(id(r.fileId), sha))
                Files.write(audio.resolve("$sha.ogg"), "audio ${r.fileId}".toByteArray())
            }
            assertEquals(n, db.recordingDao().safeRecordingIds().size)
        }

        suspend fun rows(table: String): List<List<String?>> = db.useReaderConnection { c ->
            c.usePrepared("SELECT * FROM $table ORDER BY 1") { st ->
                buildList {
                    while (st.step()) add((0 until st.getColumnCount()).map { if (st.isNull(it)) null else st.getText(it) })
                }
            }
        }

        /** Every vault file's name and bytes: the audio a guard must never touch. */
        fun vaultFiles(): Map<String, List<Byte>> {
            val audio = dir.resolve("vault/audio")
            if (!Files.isDirectory(audio)) return emptyMap()
            return audio.listDirectoryEntries().associate { it.name to Files.readAllBytes(it).toList() }
        }

        suspend fun snapshot() = Snapshot(rows("recording"), rows("job"), rows("audio_blob"), vaultFiles())

        suspend fun outcome() = db.syncStateDao().get(accountId)?.lastOutcome
    }

    private data class Snapshot(
        val recordings: List<List<String?>>,
        val jobs: List<List<String?>>,
        val blobs: List<List<String?>>,
        val vault: Map<String, List<Byte>>,
    )

    private fun world(user: String = "u1", block: suspend World.() -> Unit) = runBlocking {
        val w = World(user)
        try {
            w.block()
        } finally {
            w.db.close()
        }
    }

    /** Tracer (T-07): an outage that returns nothing changes no row, enqueues nothing and records ZERO_ALERT. */
    @Test
    fun zeroListChangesNothing() = world {
        seedSafe(10)
        val before = snapshot()
        plaud.recordings.clear() // a complete list (no next_cursor) with zero items

        assertEquals(SyncOutcome.ZERO_ALERT, sync.syncOnce())

        val after = snapshot()
        assertEquals(before.recordings, after.recordings, "a recording row changed")
        assertEquals(before.jobs, after.jobs, "a job was enqueued or changed")
        assertEquals(before.blobs, after.blobs, "an audio_blob row changed")
        assertEquals(before.vault, after.vault, "a vault file changed")
        assertEquals(10, before.vault.size)
        for (r in recs(10)) {
            val rec = assertNotNull(db.recordingDao().getById(id(r.fileId)))
            assertNull(rec.remoteGoneAtMs)
            assertEquals(0, rec.missedListCount)
        }
        assertEquals(10, db.recordingDao().safeRecordingIds().size)
        val state = assertNotNull(db.syncStateDao().get(accountId))
        assertEquals("ZERO_ALERT", state.lastOutcome)
        assertNull(state.lastErrorKind)
        assertTrue(state.lastListMetaJson!!.contains("\"seen\":0"))
    }

    private companion object {
        const val TOKEN = "at_guard_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
