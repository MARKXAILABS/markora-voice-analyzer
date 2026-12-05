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

    /** D-06: a list that would mark 4 of 10 as missing (> max(3, 20 %)) changes nothing and records DROP_ALERT. */
    @Test
    fun dropAboveThreshold() = world {
        seedSafe(10)
        val before = snapshot()
        plaud.recordings.retainAll { it.fileId in recs(6).map { r -> r.fileId } }

        assertEquals(SyncOutcome.DROP_ALERT, sync.syncOnce())

        assertEquals(before, snapshot(), "a drop list changed a row, a job, a blob or a vault file")
        val state = assertNotNull(db.syncStateDao().get(accountId))
        assertTrue(state.lastListMetaJson!!.contains("\"missing\":4"), "the would-go count is kept for the banner")
        for (r in recs(10)) assertEquals(0, db.recordingDao().getById(id(r.fileId))!!.missedListCount)
    }

    /** D-06: exactly the limit (3 of 10) is applied: three first misses, nothing marked gone, audio untouched. */
    @Test
    fun dropAtThreshold() = world {
        seedSafe(10)
        val blobs = rows("audio_blob")
        plaud.recordings.retainAll { it.fileId in recs(7).map { r -> r.fileId } }

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        for (r in recs(10)) {
            val rec = db.recordingDao().getById(id(r.fileId))!!
            assertEquals(if (r.fileId in recs(7).map { it.fileId }) 0 else 1, rec.missedListCount, r.fileId)
            assertNull(rec.remoteGoneAtMs, "one miss never marks a recording gone")
        }
        assertEquals(blobs, rows("audio_blob"))
        assertEquals(10, db.recordingDao().safeRecordingIds().size)
    }

    /** D-06 two-miss rule: gone only after a second complete list without it; reappearing resets both fields. */
    @Test
    fun twoMissRule() = world {
        seedSafe(5)
        val f1 = id("f1")
        val f1Rec = plaud.recordings.first { it.fileId == "f1" }
        plaud.recordings.remove(f1Rec)

        assertEquals(SyncOutcome.OK, sync.syncOnce())
        db.recordingDao().getById(f1)!!.let {
            assertEquals(1, it.missedListCount)
            assertNull(it.remoteGoneAtMs, "first miss: not gone")
        }

        clock.now += 60_000
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        db.recordingDao().getById(f1)!!.let {
            assertEquals(2, it.missedListCount)
            assertEquals(clock.now, it.remoteGoneAtMs, "second miss: no longer listed")
            assertNotNull(it.audioSha256, "audio is kept")
        }
        assertTrue(f1 in db.recordingDao().safeRecordingIds(), "a gone recording stays safe and in the vault")
        assertEquals(listOf("f2", "f3", "f4", "f5"), db.recordingDao().knownPlaudIds(accountId))

        plaud.recordings.add(0, f1Rec)
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        db.recordingDao().getById(f1)!!.let {
            assertEquals(0, it.missedListCount, "reappearing resets the miss counter")
            assertNull(it.remoteGoneAtMs, "reappearing clears no longer listed")
        }
    }

    /** D-06: the first-ever complete list returning zero is EMPTY_UNCONFIRMED (not an alert, not OK); no row. */
    @Test
    fun emptyFirstSync() = world {
        assertEquals(SyncOutcome.EMPTY_UNCONFIRMED, sync.syncOnce())
        assertEquals("EMPTY_UNCONFIRMED", outcome())
        assertEquals(emptyList(), rows("recording"))
        assertEquals(SyncOutcome.EMPTY_UNCONFIRMED, sync.syncOnce(), "still unconfirmed while Plaud has listed nothing")
        plaud.recordings += recs(1)
        assertEquals(SyncOutcome.OK, sync.syncOnce())
    }

    /**
     * SC-1/SYNC-05 (verifier gap, 02-VERIFICATION): a first list with no items while Plaud's own total says 5 is not a
     * confirmed-empty account. It must raise the lasting MISMATCH alert, never "No recordings in your Plaud account".
     */
    @Test
    fun emptyFirstSyncWithRemoteTotalIsMismatch() = world {
        plaud.reportedTotal = 5
        assertEquals(SyncOutcome.MISMATCH, sync.syncOnce())
        val state = assertNotNull(db.syncStateDao().get(accountId))
        assertEquals("MISMATCH", state.lastOutcome)
        assertEquals(5, state.lastRemoteCount)
        assertEquals(emptyList(), rows("recording"))
    }

    /** C-07: Plaud's own total (11) differs from the items returned (9): MISMATCH, and the list is still applied. */
    @Test
    fun mismatch() = world {
        seedSafe(10)
        plaud.recordings.removeAll { it.fileId == "f10" }
        plaud.reportedTotal = 11

        assertEquals(SyncOutcome.MISMATCH, sync.syncOnce())

        val state = assertNotNull(db.syncStateDao().get(accountId))
        assertEquals("MISMATCH", state.lastOutcome)
        assertEquals(11, state.lastRemoteCount, "Plaud's total is what Sync details shows")
        assertEquals(11, state.maxRemoteCount)
        assertEquals(1, db.recordingDao().getById(id("f10"))!!.missedListCount, "the list was applied beside the alert")
        assertEquals(0, db.recordingDao().getById(id("f1"))!!.missedListCount)

        plaud.reportedTotal = 9
        assertEquals(SyncOutcome.OK, sync.syncOnce(), "equal counts: no mismatch")
    }

    /** D-01, T-02-10-4: a different Plaud account blocks sync before any write; nothing is listed. */
    @Test
    fun differentAccount() = world {
        seedSafe(3)
        val before = snapshot()
        val accountsBefore = rows("source_account")
        val other = FakePlaud(bearer = TOKEN, s3Host = s3.host, userId = "u2").apply { recordings += recs(5, from = 20) }
        val otherNet = FakeNet(other, s3)
        val otherSync = SyncEngine(db, PlaudMcpClient(HttpClients(otherNet.engine), StaticPlaudAuth(TOKEN, "u2")), clock)

        assertEquals(SyncOutcome.INCOMPLETE, otherSync.syncOnce())

        assertEquals("DIFFERENT_ACCOUNT", db.syncStateDao().get(accountId)?.lastErrorKind)
        assertEquals(before, snapshot(), "a row was written for the other account")
        assertEquals(accountsBefore, rows("source_account"), "the other account was bound")
        assertNull(db.syncStateDao().get(Ids.fromNaturalKey("plaud-account:u2")))
        assertEquals(0, otherNet.log.count { it.body.contains("list_recordings") }, "the other account was listed")
        assertEquals(SyncFailure("DIFFERENT_ACCOUNT", 0), otherSync.lastFailure.value)
    }

    /** D-06, D-14: across zero, drop, miss, gone, mismatch and reappear lists, no audio byte or blob row changes. */
    @Test
    fun audioNeverTouched() = world {
        seedSafe(10)
        val vault = vaultFiles()
        val blobs = rows("audio_blob")
        val shas = recs(10).associate { it.fileId to db.recordingDao().getById(id(it.fileId))!!.audioSha256 }
        val all = plaud.recordings.toList()
        suspend fun check(step: String) {
            assertEquals(vault, vaultFiles(), "vault changed after $step")
            assertEquals(blobs, rows("audio_blob"), "audio_blob changed after $step")
            for ((f, sha) in shas) assertEquals(sha, db.recordingDao().getById(id(f))!!.audioSha256, "$f audio after $step")
            assertEquals(10, rows("recording").size, "a row disappeared after $step")
        }
        fun list(vararg keep: Int) {
            plaud.recordings.clear()
            plaud.recordings += all.filter { r -> keep.any { "f$it" == r.fileId } }
        }
        list(); assertEquals(SyncOutcome.ZERO_ALERT, sync.syncOnce()); check("zero")
        list(1, 2, 3, 4, 5); assertEquals(SyncOutcome.DROP_ALERT, sync.syncOnce()); check("drop")
        list(1, 2, 3, 4, 5, 6, 7, 8); assertEquals(SyncOutcome.OK, sync.syncOnce()); check("first miss")
        assertEquals(SyncOutcome.OK, sync.syncOnce()); check("second miss (gone)")
        assertEquals((1..8).map { "f$it" }.sorted(), db.recordingDao().knownPlaudIds(accountId), "f9 and f10 are no longer listed")
        plaud.reportedTotal = 12
        assertEquals(SyncOutcome.MISMATCH, sync.syncOnce()); check("mismatch")
        plaud.reportedTotal = null
        list(1, 2, 3, 4, 5, 6, 7, 8, 9, 10); assertEquals(SyncOutcome.OK, sync.syncOnce()); check("reappear")
        assertEquals(10, db.recordingDao().knownPlaudIds(accountId).size, "every recording is listed again")
    }

    private companion object {
        const val TOKEN = "at_guard_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
