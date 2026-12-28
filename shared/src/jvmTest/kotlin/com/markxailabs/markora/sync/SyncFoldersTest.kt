package com.markxailabs.markora.sync

import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.FolderEntity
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
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The folder mirror is retired (D-23 amendment 2026-12-06, C-07, WINDOWS #40): a sync calls no folder tool, writes
 * no folder row and no recording folder, cannot fail on a server without a folder tool, and leaves a PLAUD folder row
 * written by the 02-10 mirror (and the recording filed in it) exactly as it was.
 */
class SyncFoldersTest {
    private inner class World {
        val dir: Path = createTempDirectory("folders")
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host).apply {
            recordings += (1..3).map { FakePlaud.Rec("f$it", "Recording f$it", 1_763_000_000_000L + it, 4_000L, downloadAvailable = false) }
        }
        val net = FakeNet(plaud, s3)
        val source = PlaudMcpClient(HttpClients(net.engine), StaticPlaudAuth(TOKEN))
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val sync = SyncEngine(db, source, clock)
        val accountId = Ids.fromNaturalKey("plaud-account:u1")
        val lines = CopyOnWriteArrayList<String>()

        fun id(fileId: String) = Ids.fromNaturalKey("plaud:u1/$fileId")

        suspend fun exec(sql: String) = db.useWriterConnection { t -> t.usePrepared(sql) { it.step() } }
    }

    private fun world(block: suspend World.() -> Unit) = runBlocking {
        val w = World()
        val previous = AppLog.sink
        AppLog.sink = { w.lines += it }
        try {
            w.block()
        } finally {
            AppLog.sink = previous
            w.db.close()
        }
    }

    @Test
    fun syncWritesNoFolder() = world {
        assertEquals(SyncOutcome.OK, sync.syncOnce())

        assertTrue(net.log.filter { it.path.endsWith("/mcp") }.none { it.body.contains("\"list_folder\"") }, "a folder tool was called")
        assertEquals(emptyList(), db.folderDao().all(), "a sync wrote a folder row")
        for (f in listOf("f1", "f2", "f3")) {
            val r = db.recordingDao().getById(id(f))!!
            assertNull(r.folderId, "$f was filed by sync")
            assertNull(r.folderHlc)
        }
        assertTrue(lines.none { it.startsWith("FACT FOLDER") }, "a folder FACT line was written")
    }

    @Test
    fun missingFolderToolIsNotAnError() = world {
        plaud.toolNames = plaud.toolNames!!.filter { it != "list_folder" }

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        assertNull(db.syncStateDao().get(accountId)?.lastErrorKind, "the missing folder tool was recorded as an error")
        assertTrue(lines.none { it.contains("tool-missing") }, "a line reports a missing tool")
    }

    @Test
    fun legacyPlaudFolderKept() = world {
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        val folderId = Ids.fromNaturalKey("plaud-folder:u1/pf1")
        val legacy = FolderEntity(
            id = folderId, sourceKind = "PLAUD", sourceAccountId = accountId, sourceKey = "pf1", name = "Legacy folder",
            nameHlc = null, createdAtMs = clock.nowMs(), deletedAtMs = null, deletedHlc = null,
        )
        db.folderDao().insertIgnore(legacy)
        // Filed exactly as the 02-10 mirror did it: folderId only, folderHlc stays null.
        exec("UPDATE recording SET folderId = '$folderId' WHERE id = '${id("f1")}'")
        clock.now += 1_000

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        assertEquals(legacy, db.folderDao().byId(folderId), "the legacy PLAUD folder row changed")
        val f1 = db.recordingDao().getById(id("f1"))!!
        assertEquals(folderId, f1.folderId, "sync unfiled the recording from its legacy folder")
        assertNull(f1.folderHlc)
    }

    private companion object {
        const val TOKEN = "at_folders_sync_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
