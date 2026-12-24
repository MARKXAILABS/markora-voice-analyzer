package com.markxailabs.markora.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.FolderResult
import com.markxailabs.markora.ui.library.FolderPane
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** P4-WR-03: no double click, race or Undo leaves two live folders with one name. */
@OptIn(ExperimentalTestApi::class)
class FolderNamesUiTest {
    private fun withGraph(block: suspend (AppGraph) -> Unit) = runBlocking<Unit> {
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val clock = TestClock()
        val graph = AppGraph(JvmTestPlatform(net, TOKEN, clock.now, grant = false), net.engine, scope, clock)
        try {
            block(graph)
        } finally {
            scope.cancel()
            kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    private suspend fun AppGraph.liveNames() = db.folderDao().all().filter { it.deletedAtMs == null }.map { it.name }.sorted()

    @Test
    fun aDoubleClickOnCreateAsksOnce() = runComposeUiTest {
        val asked = mutableListOf<String>()
        val answer = CompletableDeferred<FolderResult>()
        setContent {
            AppTheme(darkTheme = false) {
                FolderPane(
                    emptyList(), FolderFilter.All, {},
                    onAdd = {
                        asked += it
                        if (asked.size == 1) answer.await() else FolderResult.Ok("new")
                    },
                    onRename = { _, _ -> FolderResult.NotEditable }, onDelete = {},
                )
            }
        }
        onNodeWithText("Add folder").performClick()
        onNode(hasSetTextAction()).performTextInput("Work")
        val create = onNode(hasText("Create folder") and hasClickAction())
        create.performClick()
        create.performClick()
        waitForIdle()
        assertEquals(listOf("Work"), asked, "the second click started a second create")
        answer.complete(FolderResult.DuplicateName)
        waitForIdle()
        onNodeWithText("A folder with this name already exists.").assertExists()
        create.performClick() // an answered dialog acts again
        waitForIdle()
        assertEquals(2, asked.size)
        onNodeWithText("New folder").assertDoesNotExist()
    }

    /** The check and the insert are one transaction: of any number of creates at once, one wins and the rest insert nothing. */
    @Test
    fun simultaneousCreatesLeaveOneFolder() = withGraph { g ->
        val dao = g.db.folderDao()
        for (round in 1..10) {
            val rows = (1..8).map { i -> g.scopeAsync { dao.insertUser("$round-$i", if (i % 2 == 0) "Work $round" else "WORK $round", "h$i", 1) } }.awaitAll()
            assertEquals(1, rows.count { it != -1L }, "round $round: $rows")
        }
        assertEquals(10, g.liveNames().size)
    }

    private fun AppGraph.scopeAsync(block: suspend () -> Long) = CoroutineScope(Dispatchers.Default).async { block() }

    /** Undo always brings the folder back; when its name was taken meanwhile it comes back under a free one. */
    @Test
    fun undoNeverMakesASecondFolderOfTheSameName() = withGraph { g ->
        val lib = g.library
        val old = assertIs<FolderResult.Ok>(lib.createFolder("Work")).id
        val token = assertNotNull(lib.deleteFolder(old))
        assertIs<FolderResult.Ok>(lib.createFolder("work"))
        assertIs<FolderResult.Ok>(lib.createFolder("Work (2)"))
        val deleted = assertNotNull(g.db.folderDao().byId(old))
        lib.undoDeleteFolder(token)
        assertEquals(listOf("Work (2)", "Work (3)", "work"), g.liveNames())
        val back = assertNotNull(g.db.folderDao().byId(old))
        assertEquals("Work (3)", back.name)
        assertEquals(deleted.deletedHlc, back.nameHlc, "the new name is stamped later than the old one")
        assertEquals(null, back.deletedHlc)

        // No clash: the name and its stamp stay as they were.
        val before = assertNotNull(g.db.folderDao().byId(old))
        lib.undoDeleteFolder(assertNotNull(lib.deleteFolder(old)))
        assertEquals(before, g.db.folderDao().byId(old))
        lib.undoDeleteFolder(token) // a live folder: nothing to undo
        assertEquals(before, g.db.folderDao().byId(old))
    }

    @Test
    fun aRenameOntoALiveNameChangesNothing() = withGraph { g ->
        val dao = g.db.folderDao()
        dao.insertUser("a", "Work", "h1", 1)
        dao.insertUser("b", "Home", "h2", 1)
        assertEquals(0, dao.rename("b", "wORK", "h3"))
        assertEquals(listOf("Home", "Work"), g.liveNames())
        assertEquals(1, dao.rename("a", "WORK", "h4"), "a folder may change the case of its own name")
        dao.softDelete("a", 2, "h5")
        assertEquals(1, dao.rename("b", "Work", "h6"), "a deleted folder's name is free")
    }

    private companion object {
        const val TOKEN = "at_folder_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
