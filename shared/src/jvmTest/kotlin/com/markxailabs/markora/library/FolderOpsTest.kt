package com.markxailabs.markora.library

import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.core.Hlc
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.FolderEntity
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-10 / D-23 on the assembled graph over the real DB (no-delete triggers on): flat USER folders with HLC-stamped
 * names, an undoable soft delete that never touches a recording's audio, a user's move and title that sync never
 * overwrites, and DAOs with no destructive form.
 */
class FolderOpsTest {
    private val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))

    private inner class World(grant: Boolean) {
        val clock = TestClock()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host).apply {
            recordings += FakePlaud.Rec("f1", "Plaud title one", 1_763_990_000_000L, 5_006L)
            // Not uploaded yet: a second row with no audio (one fixture file; equal bytes would make it a duplicate).
            recordings += FakePlaud.Rec("f2", "Plaud title two", 1_763_990_100_000L, 5_006L, downloadAvailable = false)
        }
        val net = FakeNet(plaud, s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant)
        val graph = AppGraph(platform, net.engine, scope, clock)
        val lib = graph.library
        val db = graph.db
        val f1 = Ids.fromNaturalKey("plaud:u1/f1")
        val f2 = Ids.fromNaturalKey("plaud:u1/f2")

        fun plaudFolderId(key: String) = Ids.fromNaturalKey("plaud-folder:u1/$key")

        /** The `tools/call` requests sent to Plaud so far (any tool). */
        fun toolCalls() = net.log.count { it.path == "/mcp" && it.body.contains("\"tools/call\"") }

        suspend fun folder(id: String): FolderEntity = assertNotNull(db.folderDao().byId(id))

        suspend fun sync() {
            clock.now += 1_000
            graph.wake(WakeReason.SYNC_NOW)
        }

        /** Every vault file's bytes plus every audio_blob row, to prove a folder act never writes either. */
        suspend fun audioSnapshot(): Pair<Map<Path, List<Byte>>, String> {
            val root = platform.dataDir.resolve("vault")
            val files = if (Files.exists(root)) {
                Files.walk(root).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associateWith { Files.readAllBytes(it).toList() }
            } else {
                emptyMap()
            }
            val blobs = db.recordingDao().safeRecordingIds().map { id -> db.audioBlobDao().get(db.recordingDao().getById(id)!!.audioSha256!!).toString() }
            return files to blobs.joinToString("\n")
        }

        /** Waits for the library Flow to reflect a write. */
        suspend fun until(what: String, check: () -> Boolean) {
            withTimeoutOrNull(10_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
        }
    }

    private fun world(grant: Boolean = true, block: suspend World.() -> Unit) = runBlocking {
        val w = World(grant)
        try {
            if (grant) w.graph.wake(WakeReason.APP_OPEN)
            w.block()
        } finally {
            w.scope.cancel()
            kotlinx.coroutines.runBlocking { w.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            w.db.close()
        }
    }

    @Test
    fun createUserFolder() = world(grant = false) {
        val r = lib.createFolder("  Work  ")
        assertTrue(r is FolderResult.Ok, "created: $r")
        val f = folder(r.id)
        assertEquals("USER", f.sourceKind)
        assertEquals("Work", f.name, "the name is trimmed")
        assertEquals('7', r.id[14], "a UUIDv7 id: ${r.id}")
        val hlc = assertNotNull(f.nameHlc)
        assertTrue(Regex("^\\d{15}-[0-9a-f]{4}-${graph.prefs.deviceId}$").matches(hlc), "an HLC from this device: $hlc")
        assertNull(f.sourceAccountId)
        assertNull(f.deletedAtMs)
        // Duplicates among live USER folders are refused, ignoring case; empty names too.
        assertEquals(FolderResult.DuplicateName, lib.createFolder("work"))
        assertEquals(FolderResult.EmptyName, lib.createFolder("   "))
        // A soft-deleted folder's name is free again.
        assertNotNull(lib.deleteFolder(r.id))
        assertTrue(lib.createFolder("Work") is FolderResult.Ok)
    }

    @Test
    fun renameUser() = world(grant = false) {
        val a = lib.createFolder("Alpha") as FolderResult.Ok
        val b = lib.createFolder("Beta") as FolderResult.Ok
        val before = folder(a.id).nameHlc!!
        clock.now += 5
        assertEquals(FolderResult.Ok(a.id), lib.renameFolder(a.id, "Projects"))
        val after = folder(a.id)
        assertEquals("Projects", after.name)
        assertTrue(after.nameHlc!! > before, "a newer HLC: $before -> ${after.nameHlc}")
        assertEquals(FolderResult.EmptyName, lib.renameFolder(a.id, " "))
        assertEquals(FolderResult.DuplicateName, lib.renameFolder(a.id, "beta"))
        assertEquals("Projects", folder(a.id).name, "a refused rename changes nothing")
        assertEquals(FolderResult.Ok(b.id), lib.renameFolder(b.id, "Beta"), "its own name is no duplicate")
        assertEquals(FolderResult.NotEditable, lib.renameFolder("no-such-folder", "x"))
    }

    @Test
    fun renamePlaudRefused() = world {
        val id = plaudFolderId("pf1")
        // A legacy 02-10 mirror row (sync no longer writes folders, D-23 amendment 2026-12-06), f1 filed in it.
        db.folderDao().insertIgnore(FolderEntity(id, "PLAUD", Ids.fromNaturalKey("plaud-account:u1"), "pf1", "From Plaud", null, clock.now, null, null))
        db.recordingDao().moveToFolder(f1, id, Hlc.next(null, clock.now, graph.prefs.deviceId))
        assertEquals("PLAUD", folder(id).sourceKind, "a legacy 02-10 mirror row")
        assertEquals(FolderResult.NotEditable, lib.renameFolder(id, "Mine now"))
        assertEquals("From Plaud", folder(id).name)
        assertNull(lib.deleteFolder(id), "a Plaud folder cannot be deleted locally")
        assertNull(folder(id).deletedAtMs)
        until("the drawer lists it with its count") { lib.folders.value.any { it.id == id && it.count == 1 && it.sourceKind == "PLAUD" } }
    }

    @Test
    fun softDeleteAndUndo() = world {
        until("f1 safe") { lib.rows.value.any { it.id == f1 && it.vaultState == VaultState.SAFE } }
        val id = (lib.createFolder("Trip") as FolderResult.Ok).id
        lib.moveRecording(f1, id)
        val before = audioSnapshot()
        assertTrue(before.first.isNotEmpty() && before.second.isNotEmpty(), "control: the snapshot reads real audio")

        // Subscribed before the delete: the flow has no replay, like the snackbar collector.
        val notice = scope.async(start = CoroutineStart.UNDISPATCHED) { lib.folderDeletes.first() }
        val token = assertNotNull(lib.deleteFolder(id))
        assertEquals(FolderDeleted(id, 1), token)
        assertEquals(token, withTimeout(5_000) { notice.await() }, "the Undo snackbar gets the token")
        val deleted = folder(id)
        assertNotNull(deleted.deletedAtMs)
        assertNotNull(deleted.deletedHlc)
        assertEquals(id, db.recordingDao().getById(f1)!!.folderId, "the recording keeps its folderId for Undo")
        assertEquals(folderDeletedMessage(token), "Folder deleted. 1 recording moved to Unfiled.")

        lib.setQuery(LibraryQuery(folder = FolderFilter.Unfiled))
        until("f1 shows as Unfiled") { lib.visible.value.rows.map { it.id }.toSet() == setOf(f1, f2) }
        until("the drawer drops it") { lib.folders.value.none { it.id == id } }
        assertEquals(before.first.keys, audioSnapshot().first.keys)
        for ((p, b) in before.first) assertContentEquals(b, audioSnapshot().first.getValue(p), "audio bytes unchanged: $p")
        assertEquals(before.second, audioSnapshot().second, "audio_blob rows unchanged")

        lib.undoDeleteFolder(token)
        val back = folder(id)
        assertNull(back.deletedAtMs)
        assertNull(back.deletedHlc)
        until("f1 leaves Unfiled") { lib.visible.value.rows.map { it.id } == listOf(f2) }
        lib.setQuery(LibraryQuery(folder = FolderFilter.Id(id)))
        until("f1 is back in its folder") { lib.visible.value.rows.map { it.id } == listOf(f1) }
        assertEquals(before, audioSnapshot(), "audio files and audio_blob rows byte-identical throughout")
    }

    /** UI-02, D-23: a user's move into a folder, and back to Unfiled, survives every sync (sync writes no folder). */
    @Test
    fun userMoveSurvivesSync() = world {
        val mine = (lib.createFolder("Mine") as FolderResult.Ok).id
        lib.moveRecording(f1, mine)
        val moved = db.recordingDao().getById(f1)!!
        assertEquals(mine, moved.folderId)
        assertTrue(Regex("^\\d{15}-[0-9a-f]{4}-${graph.prefs.deviceId}$").matches(moved.folderHlc!!))

        val calls = toolCalls()
        sync()
        assertTrue(toolCalls() > calls, "control: the sync ran")
        assertEquals(mine, db.recordingDao().getById(f1)!!.folderId, "the user's move survives sync")
        assertNull(db.recordingDao().getById(f2)!!.folderId, "sync filed an untouched recording")

        // Moving to Unfiled is a move too: it survives sync as well.
        lib.moveRecording(f1, null)
        sync()
        assertNull(db.recordingDao().getById(f1)!!.folderId)
    }

    @Test
    fun renameRecording() = world {
        lib.renameRecording(f1, "  My own title ")
        val r = db.recordingDao().getById(f1)!!
        assertEquals("My own title", r.userTitle)
        assertTrue(Regex("^\\d{15}-[0-9a-f]{4}-${graph.prefs.deviceId}$").matches(r.userTitleHlc!!))
        until("the row shows it") { lib.rows.value.any { it.id == f1 && it.title == "My own title" && it.userTitled } }

        plaud.recordings[0] = FakePlaud.Rec("f1", "Renamed in Plaud", 1_763_990_000_000L, 5_006L)
        sync()
        val synced = db.recordingDao().getById(f1)!!
        assertEquals("Renamed in Plaud", synced.title, "sync updates Plaud's title")
        assertEquals("My own title", synced.userTitle, "and never the user's")
        until("the user's title still shows") { lib.rows.value.single { it.id == f1 }.title == "My own title" }

        val stamped = synced.userTitleHlc!!
        clock.now += 5
        lib.useOriginalTitle(f1)
        val cleared = db.recordingDao().getById(f1)!!
        assertNull(cleared.userTitle)
        assertTrue(cleared.userTitleHlc!! > stamped, "the clear is stamped newer")
        until("Plaud's title shows") { lib.rows.value.single { it.id == f1 }.let { it.title == "Renamed in Plaud" && !it.userTitled } }
        // An empty title means the original one.
        lib.renameRecording(f1, "x")
        lib.renameRecording(f1, "   ")
        assertNull(db.recordingDao().getById(f1)!!.userTitle)
    }

    @Test
    fun noDestructiveDao() {
        val root = Paths.get(System.getProperty("markora.fixtures")).parent.parent
        for (name in listOf("FolderDao.kt", "RecordingDao.kt")) {
            val src = Files.readString(root.resolve("shared/src/commonMain/kotlin/com/markxailabs/markora/db/$name"))
            assertTrue(src.contains("@Query"), "control: read the real $name")
            assertTrue(!Regex("@Delete([^A-Za-z]|$)").containsMatchIn(src), "$name has no @Delete")
            assertTrue(!src.contains("DELETE FROM", ignoreCase = true), "$name has no DELETE FROM")
        }
    }

    private companion object {
        const val TOKEN = "at_folders_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
