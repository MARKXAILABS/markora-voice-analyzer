package com.markxailabs.markora.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.SettingsController
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.SettingsScreen
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * P5-WR-11: the provider-key rows as the user sees them, with the real [SettingsController] behind the screen (SettingsUiTest
 * draws rows its own helper builds, so it cannot notice the controller showing "No key" for a locked keychain).
 */
@OptIn(ExperimentalTestApi::class)
class SettingsKeysUiTest {
    private class LockableStore(private val inner: SecretStore = InMemorySecretStore()) : SecretStore by inner {
        @Volatile var locked = false
        override suspend fun get(key: SecretKey): SecretRead = if (locked) SecretRead.Unavailable else inner.get(key)
    }

    /** [locked]: a Deepgram key is stored, and the keychain is locked before the controller first reads it. */
    private class World(locked: Boolean) {
        val store = LockableStore().also { s ->
            if (locked) runBlocking { s.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY) }
            s.locked = locked
        }
        val unavailable = MutableStateFlow(locked)
        val tested = CopyOnWriteArrayList<String>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val clock = TestClock()
        private val s3 = FakeS3()
        private val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        val graph = AppGraph(JvmTestPlatform(net, "unused", clock.now, grant = false), net.engine, scope, clock)
        val settings = SettingsController(
            ProviderKeys(store),
            KeyTestClient(HttpClients(MockEngine { req ->
                tested += req.headers["Authorization"].orEmpty()
                respond("""{"projects":[]}""", HttpStatusCode.OK)
            })),
            graph.plaudOAuth, graph.plaudAuth, graph.library, graph.platform.alertNotifier, scope, clock, secretsUnavailable = unavailable,
        )
        fun kind(p: Provider) = settings.state.value.keys.first { it.provider == p }.status.kind
    }

    private fun settingsTest(locked: Boolean = false, block: ComposeUiTest.(World) -> Unit) = runComposeUiTest {
        val w = World(locked)
        try {
            setContent {
                AppTheme(darkTheme = false) {
                    val state by w.settings.state.collectAsState()
                    SettingsScreen(state, w.settings.actions)
                }
            }
            block(w)
        } finally {
            w.scope.cancel()
            kotlinx.coroutines.runBlocking { w.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            w.graph.db.close()
        }
    }

    private fun ComposeUiTest.waitForCount(text: String, n: Int) = try {
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().size == n }
    } catch (e: Throwable) {
        throw AssertionError("want $n x \"$text\", have ${onAllNodesWithText(text).fetchSemanticsNodes().size}", e)
    }

    /** Add → tested → removed, by the buttons: each row state is the controller's own reading of the store. */
    @Test
    fun aKeyIsSavedTestedAndRemoved() = settingsTest { w ->
        waitForCount("No key", 2)
        onAllNodesWithText("Add key")[0].performClick()
        onNode(hasSetTextAction()).performTextInput(SENTINEL_KEY)
        onNodeWithText("Save and test key").performClick()
        waitForCount("Works", 1)
        assertEquals(KeyStatusKind.WORKS, w.kind(Provider.DEEPGRAM))
        assertEquals(listOf("Token $SENTINEL_KEY"), w.tested.toList())
        onNodeWithText("•••• ${SENTINEL_KEY.takeLast(4)}").assertExists()
        waitForCount("No key", 1) // the other provider is untouched

        onNodeWithText("Remove key").performClick()
        onAllNodesWithText("Remove key")[1].performClick() // the dialog's own button
        waitForCount("No key", 2)
        waitForCount("Add key", 2)
        onNode(hasText("••••", substring = true)).assertDoesNotExist()
        assertEquals(KeyStatusKind.NO_KEY, w.kind(Provider.DEEPGRAM))
        assertEquals(SecretRead.Missing, runBlocking { w.store.get(SecretKey.DEEPGRAM_KEY) }, "the key is still in the store")
    }

    /** D-26: a locked keychain is never "No key", at the start or later, and the stored key shows again once it unlocks. */
    @Test
    fun aLockedKeychainIsNeverShownAsNoKey() = settingsTest(locked = true) { w ->
        waitForCount("Keychain locked", 2)
        for (absent in listOf("No key", "Add key", "Test key", "Remove key")) waitForCount(absent, 0)
        w.store.locked = false
        w.unavailable.value = false
        waitForCount("Keychain locked", 0)
        onNodeWithText("•••• ${SENTINEL_KEY.takeLast(4)}").assertExists()
        waitForCount("No key", 1) // Anthropic really has none
        w.store.locked = true
        onNodeWithText("Test key").performClick()
        waitForCount("Keychain locked", 1)
        waitForCount("No key", 1)
        assertEquals(emptyList(), w.tested.toList(), "nothing was sent while the key could not be read")
    }
}
