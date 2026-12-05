package com.markxailabs.markora.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.statusKind
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SettingsActions
import com.markxailabs.markora.ui.settings.SettingsScreen
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.ui.settings.glyphTag
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** E7 Settings states (UI-SPEC Layout › Settings, Copywriting › Settings and keys, Glyph Table). */
@OptIn(ExperimentalTestApi::class)
class SettingsUiTest {
    private val clock = TestClock()

    private fun state(vararg rows: ProviderKeyRow, plaud: AccountRow = AccountRow(AccountState.CONNECTED), nowMs: Long = clock.now) =
        SettingsUiState(plaud = plaud, keys = rows.toList(), isMac = true, nowMs = nowMs)

    /** What 02-08's controller does: a row from the store's presence, never from the key itself. */
    private suspend fun row(keys: ProviderKeys, p: Provider, tested: KeyStatus = KeyStatus(KeyStatusKind.NOT_TESTED)) =
        when (val presence = keys.last4(p)) {
            is KeyPresence.Present -> ProviderKeyRow(p, presence.last4, tested)
            KeyPresence.None -> ProviderKeyRow(p, null, KeyStatus(KeyStatusKind.NO_KEY))
            KeyPresence.StorageUnavailable -> ProviderKeyRow(p, null, KeyStatus(KeyStatusKind.STORAGE_LOCKED))
        }

    /** Every semantics property value on every root (dialogs are separate roots), unmerged. */
    private fun ComposeUiTest.semanticsDump(): String {
        fun walk(n: SemanticsNode): List<String> = n.config.map { "${it.key.name}=${it.value}" } + n.children.flatMap(::walk)
        return onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap(::walk).joinToString("\n")
    }

    @Test
    fun enterTestShowStatus() = runComposeUiTest {
        val keys = ProviderKeys(InMemorySecretStore())
        val auth = CopyOnWriteArrayList<String>()
        val tester = KeyTestClient(HttpClients(MockEngine { req ->
            auth += req.headers["Authorization"].orEmpty()
            respond("""{"projects":[]}""", HttpStatusCode.OK)
        }))
        var saved: Pair<Provider, String>? = null
        var ui by mutableStateOf(runBlocking { state(row(keys, Provider.DEEPGRAM), row(keys, Provider.ANTHROPIC)) })
        setContent {
            AppTheme(darkTheme = false) { SettingsScreen(ui, SettingsActions(onSaveKey = { p, raw -> saved = p to raw })) }
        }

        // Enter: Add key → paste → Save and test key.
        onAllNodesWithText("Add key")[0].performClick()
        onNodeWithText("Deepgram API key").assertExists()
        onNode(hasSetTextAction()).performTextInput("  $SENTINEL_KEY\n")
        onNodeWithText("Save and test key").performClick()
        val (p, raw) = saved!!
        assertEquals(Provider.DEEPGRAM, p)

        // → SecretStore, then Testing… while the test runs.
        runBlocking { keys.save(p, raw) }
        ui = runBlocking { state(row(keys, p, KeyStatus(KeyStatusKind.TESTING)), row(keys, Provider.ANTHROPIC)) }
        waitForIdle()
        onNodeWithText("•••• c0de").assertExists()
        onNodeWithText("Testing…").assertExists()
        onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate), useUnmergedTree = true).assertExists()

        // → Test key with the stored key → Works + check_circle + time.
        val result = runBlocking { tester.test(p, keys.read(p)!!) }
        assertEquals(listOf("Token $SENTINEL_KEY"), auth, "the trimmed stored key is what was tested")
        ui = runBlocking {
            state(row(keys, p, KeyStatus(result.statusKind, atMs = clock.now)), row(keys, Provider.ANTHROPIC), nowMs = clock.now + 120_000)
        }
        waitForIdle()
        onNodeWithText("Works").assertExists()
        onNodeWithText(" · tested 2 min ago").assertExists()
        onNodeWithTag(glyphTag(Glyphs.CheckCircle), useUnmergedTree = true).assertExists()
        onNodeWithText("•••• c0de").assertExists()

        val dump = semanticsDump()
        assertTrue("•••• c0de" in dump && "Works" in dump, "the dump reads the rendered tree")
        assertFalse(SENTINEL_KEY in dump, "the full key is in the semantics tree")
        assertFalse(SENTINEL_KEY in ui.toString(), "the full key is in the UI state")
    }
}
