package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.ui.settings.SETTINGS_COLUMN_TAG
import com.markxailabs.markora.ui.settings.glyph
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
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
import com.markxailabs.markora.settings.KeyTestResult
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
import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.app.SettingsController
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.ui.settings.DRIVE_ROW_TAG
import com.markxailabs.markora.ui.settings.DriveRowState
import com.markxailabs.markora.ui.settings.WatchedFolderRow
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.markxailabs.markora.ui.settings.TRANSCRIBE_SWITCH_TAG
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** E7 Settings states (UI-SPEC Layout › Settings, Copywriting › Settings and keys, Glyph Table). */
@OptIn(ExperimentalTestApi::class)
class SettingsUiTest {
    private companion object {
        const val SWITCH_LABEL = "Transcribe new recordings on this device"
    }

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

    private fun ComposeUiTest.show(ui: SettingsUiState, actions: SettingsActions = SettingsActions(), width: Dp? = null) = setContent {
        AppTheme(darkTheme = false) {
            if (width == null) SettingsScreen(ui, actions) else Box(Modifier.requiredSize(width, 900.dp).testTag("window")) { SettingsScreen(ui, actions) }
        }
    }

    private fun ComposeUiTest.glyphShown(g: androidx.compose.ui.graphics.vector.ImageVector) =
        assertTrue(onAllNodesWithTag(glyphTag(g), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(), "glyph ${g.name} not rendered")

    private fun keyRow(p: Provider, kind: KeyStatusKind, atMs: Long? = clock.now - 120_000) =
        ProviderKeyRow(p, if (kind == KeyStatusKind.NO_KEY || kind == KeyStatusKind.STORAGE_LOCKED) null else "c0de", KeyStatus(kind, atMs))

    @Test
    fun emptyStates() = runComposeUiTest {
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.NO_KEY, null), keyRow(Provider.ANTHROPIC, KeyStatusKind.NO_KEY, null), plaud = AccountRow(AccountState.NOT_CONNECTED)))
        assertEquals(2, onAllNodesWithText("Add key").fetchSemanticsNodes().size)
        assertEquals(2, onAllNodesWithText("No key").fetchSemanticsNodes().size)
        onNodeWithText("Connect Plaud").assertExists()
        onNodeWithText("Plaud not connected").assertExists()
        glyphShown(Glyphs.KeyOff)
        glyphShown(Glyphs.LinkOff)
        for (absent in listOf("Test key", "Replace key", "Remove key", "Reconnect Plaud", "Disconnect Plaud", "••••")) {
            onNode(hasText(absent, substring = true)).assertDoesNotExist()
        }
    }

    @Test
    fun limitedKey() = runComposeUiTest {
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.LIMITED), keyRow(Provider.ANTHROPIC, KeyStatusKind.WORKS)))
        onNodeWithText("Limited key").assertExists()
        onNodeWithContentDescription("Limited key · tested 2 min ago").assertExists()
        glyphShown(Glyphs.Rule)
        onNodeWithTag(glyphTag(Glyphs.Info), useUnmergedTree = true).assertDoesNotExist()
        assertTrue(Glyphs.Rule.pathNodes() != Glyphs.Info.pathNodes(), "Limited key must not share the info silhouette")
        // Every key status that draws a glyph has its own silhouette (UI-SPEC Glyph Table).
        val shapes = KeyStatusKind.entries.mapNotNull { it.glyph?.pathNodes() }
        assertEquals(7, shapes.size)
        assertEquals(7, shapes.toSet().size, "two key states share a silhouette")
    }

    @Test
    fun rejectedAndUnreachable() = runComposeUiTest {
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.REJECTED), keyRow(Provider.ANTHROPIC, KeyStatusKind.UNREACHABLE)))
        onNodeWithText("Rejected").assertExists()
        glyphShown(Glyphs.Cancel)
        onNodeWithText("Can't reach Anthropic").assertExists()
        glyphShown(Glyphs.CloudOff)
        assertEquals(2, onAllNodesWithText(" · tested 2 min ago").fetchSemanticsNodes().size)
        assertEquals(2, onAllNodesWithText("Test key").fetchSemanticsNodes().size, "a failed key can be tested again")
    }

    @Test
    fun storageLocked() = runComposeUiTest {
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.STORAGE_LOCKED, null), keyRow(Provider.ANTHROPIC, KeyStatusKind.STORAGE_LOCKED, null)))
        assertEquals(2, onAllNodesWithText("Keychain locked").fetchSemanticsNodes().size)
        glyphShown(Glyphs.Lock)
        onNodeWithText("No key").assertDoesNotExist()
        onNodeWithText("Add key").assertDoesNotExist()
        onNodeWithTag(glyphTag(Glyphs.KeyOff), useUnmergedTree = true).assertDoesNotExist()
        // The store's Unavailable read is what produces this row, never "no key".
        val keys = ProviderKeys(object : com.markxailabs.markora.secrets.SecretStore {
            override suspend fun get(key: com.markxailabs.markora.secrets.SecretKey) = com.markxailabs.markora.secrets.SecretRead.Unavailable
            override suspend fun put(key: com.markxailabs.markora.secrets.SecretKey, value: String) = Unit
            override suspend fun remove(key: com.markxailabs.markora.secrets.SecretKey) = Unit
        })
        assertEquals(KeyStatusKind.STORAGE_LOCKED, runBlocking { row(keys, Provider.DEEPGRAM) }.status.kind)
    }

    @Test
    fun columnMaxWidth() = runComposeUiTest {
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS), keyRow(Provider.ANTHROPIC, KeyStatusKind.NO_KEY, null)), width = 1280.dp)
        val wide = onNodeWithTag(SETTINGS_COLUMN_TAG).getUnclippedBoundsInRoot()
        assertEquals(640.dp, wide.right - wide.left, "the column caps at 640 dp in a 1280 dp window")
        val window = onNodeWithTag("window").getUnclippedBoundsInRoot()
        assertEquals(1280.dp, window.right - window.left)
        assertEquals(320.dp, wide.left - window.left, "and is centred")
    }

    @Test
    fun longEmailEllipsizesAt400dp() = runComposeUiTest {
        val email = "a${"x".repeat(80)}@example.com"
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS), plaud = AccountRow(AccountState.CONNECTED, email, "ap-southeast-1")), width = 400.dp)
        val column = onNodeWithTag(SETTINGS_COLUMN_TAG).getUnclippedBoundsInRoot()
        assertEquals(400.dp, column.right - column.left)
        val node = onNode(hasText(email, substring = true), useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertTrue(layouts.single().isLineEllipsized(0), "the long e-mail must ellipsize on one line")
        assertEquals(1, layouts.single().lineCount)
        onNodeWithText("Connected").assertExists()
    }

    @Test
    fun removeAsksFirst() = runComposeUiTest {
        val removed = mutableListOf<Provider>()
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)), SettingsActions(onRemoveKey = { removed += it }))
        onNodeWithText("Remove key").performClick()
        onNodeWithText("Remove Deepgram key?").assertExists()
        onNodeWithText("Keep key").performClick()
        onNodeWithText("Remove Deepgram key?").assertDoesNotExist()
        assertEquals(emptyList(), removed)
        onNodeWithText("Remove key").performClick()
        onAllNodesWithText("Remove key").fetchSemanticsNodes().also { assertEquals(2, it.size) }
        onAllNodesWithText("Remove key")[1].performClick()
        assertEquals(listOf(Provider.DEEPGRAM), removed)
    }

    @Test
    fun keyEntryInlineErrors() = runComposeUiTest {
        val saved = mutableListOf<String>()
        show(state(keyRow(Provider.ANTHROPIC, KeyStatusKind.NO_KEY, null)), SettingsActions(onSaveKey = { _, raw -> saved += raw }))
        onNodeWithText("Add key").performClick()
        onNodeWithText("Stored only in your macOS Keychain. Never in the database or backups.").assertExists()
        onNodeWithText("Save and test key").performClick()
        onNodeWithText("Paste a key first.").assertExists()
        onNode(hasSetTextAction()).performTextInput("sk ant split")
        onNodeWithText("Save and test key").performClick()
        onNodeWithText("Paste the key on its own, with no spaces or line breaks.").assertExists()
        assertEquals(emptyList(), saved, "nothing is handed on until the key passes the save rule")
        onNodeWithText("Don't add key").performClick()
        onNodeWithText("Anthropic API key").assertDoesNotExist()
    }

    /** WINDOWS #4: each finished test names its cause with the UI-SPEC line; 429 and 5xx are distinct. */
    @Test
    fun testLineNamesTheCause() = runComposeUiTest {
        val cases = mapOf(
            KeyTestResult.REJECTED to "Deepgram rejected this key. Check it was copied in full, or create a new one.",
            KeyTestResult.LIMITED to "This key works, with limited permissions.",
            KeyTestResult.UNREACHABLE to "Couldn't reach Deepgram. Check your connection and try again.",
            KeyTestResult.RATE_LIMITED to "Deepgram is rate-limiting this key. Try again in a minute.",
            KeyTestResult.PROVIDER_ERROR to "Deepgram had a problem. Try again later.",
        )
        var ui by mutableStateOf(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)))
        setContent { AppTheme(darkTheme = false) { SettingsScreen(ui, SettingsActions()) } }
        for (line in cases.values) onNodeWithText(line).assertDoesNotExist() // Works: the word alone
        for ((result, line) in cases) {
            val row = ProviderKeyRow(Provider.DEEPGRAM, "c0de", KeyStatus(result.statusKind, clock.now - 60_000, result))
            ui = state(row)
            waitForIdle()
            onNodeWithText(line).assertExists()
            for (other in cases.values - line) onNodeWithText(other).assertDoesNotExist()
        }
    }

    // ---- Google Drive row (02-15: D-18, D-19, C-14, UI-SPEC Settings item 2 + "Disconnect Google Drive") ----

    private val inDrive = hasAnyAncestor(hasTestTag(DRIVE_ROW_TAG))

    private fun ComposeUiTest.driveGlyph(g: androidx.compose.ui.graphics.vector.ImageVector) =
        onNode(hasTestTag(glyphTag(g)) and inDrive, useUnmergedTree = true).assertExists()

    @Test
    fun driveNotConfigured() = runComposeUiTest {
        // No client id in this build (C-14), and a platform without DriveAuth, both read as not configured.
        assertEquals(DriveRowState.NOT_CONFIGURED, SettingsController.driveRowState(null))
        assertEquals(DriveRowState.NOT_CONFIGURED, SettingsController.driveRowState(DriveAuthState.NotConfigured))
        assertEquals(DriveRowState.NOT_CONNECTED, SettingsController.driveRowState(DriveAuthState.Disconnected))
        assertEquals(DriveRowState.CONNECTED, SettingsController.driveRowState(DriveAuthState.Connected))
        assertEquals(DriveRowState.NEEDS_RECONNECT, SettingsController.driveRowState(DriveAuthState.NeedsReconnect))
        assertEquals(DriveRowState.STORAGE_LOCKED, SettingsController.driveRowState(DriveAuthState.Unavailable))

        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)).copy(drive = DriveRowState.NOT_CONFIGURED))
        onNode(hasText("Drive not configured for this build") and inDrive).assertExists()
        driveGlyph(Glyphs.CloudOff)
        assertEquals(0, onAllNodes(hasClickAction() and inDrive).fetchSemanticsNodes().size, "no button")
    }

    @Test
    fun driveConnect() = runComposeUiTest {
        var taps = 0
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)).copy(drive = DriveRowState.NOT_CONNECTED), SettingsActions(onConnectDrive = { taps++ }))
        onNode(hasText("Google Drive not connected") and inDrive).assertExists()
        driveGlyph(Glyphs.LinkOff)
        onNode(hasText("Disconnect Drive") and inDrive).assertDoesNotExist()
        onNode(hasText("Connect Google Drive") and hasClickAction() and inDrive).performClick()
        assertEquals(1, taps)
    }

    @Test
    fun driveConnected() = runComposeUiTest {
        var disconnects = 0
        show(
            state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS), plaud = AccountRow(AccountState.NOT_CONNECTED)).copy(drive = DriveRowState.CONNECTED),
            SettingsActions(onDisconnectDrive = { disconnects++ }),
        )
        driveGlyph(Glyphs.Link)
        onNode(hasText("Connected") and inDrive).assertExists()
        onNode(hasText("Connect Google Drive") and inDrive).assertDoesNotExist()

        onNode(hasText("Disconnect Drive") and hasClickAction() and inDrive).performClick()
        onNodeWithText("Disconnect Google Drive?").assertExists()
        onNodeWithText("Drive imports stop. Files already imported stay. Nothing in your Drive is changed.").assertExists()
        waitForIdle()
        onNodeWithText("Keep Drive connected").assertIsFocused()
        onNodeWithText("Keep Drive connected").performClick()
        onNodeWithText("Disconnect Google Drive?").assertDoesNotExist()
        assertEquals(0, disconnects, "the first tap only asks")

        onNode(hasText("Disconnect Drive") and hasClickAction() and inDrive).performClick()
        onAllNodesWithText("Disconnect Drive").let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        assertEquals(1, disconnects)
    }

    @Test
    fun driveReconnect() = runComposeUiTest {
        var reconnects = 0
        show(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)).copy(drive = DriveRowState.NEEDS_RECONNECT), SettingsActions(onReconnectDrive = { reconnects++ }))
        onNode(hasText("Google Drive access removed") and inDrive).assertExists()
        driveGlyph(Glyphs.Warning)
        onNode(hasText("Reconnect Google Drive") and hasClickAction() and inDrive).performClick()
        assertEquals(1, reconnects)
        onNode(hasText("Connect Google Drive") and inDrive).assertDoesNotExist()
    }

    @Test
    fun macBackgroundNote() = runComposeUiTest {
        val note = "Closing the window keeps ${AppConfig.APP_NAME} syncing from the menu bar. Quit stops syncing; Plaud keeps your audio until the next sync."
        var ui by mutableStateOf(state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)))
        setContent { AppTheme(darkTheme = false) { SettingsScreen(ui, SettingsActions()) } }
        onNodeWithText(note).assertExists()
        ui = ui.copy(isMac = false)
        waitForIdle()
        onNodeWithText(note).assertDoesNotExist()
        onNodeWithText("Syncs every 30 minutes in the background.").assertExists()
    }

    /** [check] with the screen 360 dp wide, in both letters, at text sizes 1.0 and 1.3, in both themes. */
    private fun transcription(ui: SettingsUiState, actions: SettingsActions = SettingsActions(), check: ComposeUiTest.(change: (SettingsUiState) -> Unit, dark: Boolean) -> Unit) =
        inBothLetters { wide ->
            for (dark in themesFor(wide)) for (text in listOf(1f, 1.3f)) runComposeUiTest {
                var shown by mutableStateOf(ui)
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f, text)) {
                        AppTheme(dark) { WideLetters(wide) { Box(Modifier.requiredSize(360.dp, 2_000.dp)) { SettingsScreen(shown, actions) } } }
                    }
                }
                check({ shown = it; waitForIdle() }, dark)
            }
        }

    /** UI-SPEC Surface 9: one row, and all of it is the switch. */
    @Test
    fun wholeRowIsTheSwitch() {
        val asked = mutableListOf<Boolean>()
        val off = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS))
        transcription(off, SettingsActions(onTranscribeNew = { asked += it })) { change, dark ->
            asked.clear()
            val row = onNode(isToggleable(), useUnmergedTree = true) // one node: the switch in it is no second target
            assertEquals(Role.Switch, row.fetchSemanticsNode().config[SemanticsProperties.Role])
            onNode(isToggleable() and hasText(SWITCH_LABEL)).assertIsOff()
            val box = row.getUnclippedBoundsInRoot()
            assertEquals(296.dp, box.right - box.left, "the whole width of the card")
            assertTrue(box.bottom - box.top >= 48.dp, "${box.bottom - box.top} high")
            val label = onNodeWithText(SWITCH_LABEL, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val switch = onNodeWithTag(TRANSCRIBE_SWITCH_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue(label.left == box.left && label.right <= switch.left && switch.right == box.right, "words, then the switch at the end")
            assertTrue(label.top >= box.top && label.bottom <= box.bottom && switch.top >= box.top && switch.bottom <= box.bottom, "both in the row")
            fun top(title: String) = onNodeWithText(title).getUnclippedBoundsInRoot().top
            assertTrue(top("Provider keys") < top("Transcription") && top("Transcription") < top("Background"))

            // On is a filled track with a check in its thumb, off an empty one without: shape and lightness, never `primary`.
            val colors = if (dark) DarkColors else LightColors
            val ground = colors.surfaceContainerHighest
            fun drawn() = onNodeWithTag(TRANSCRIBE_SWITCH_TAG, useUnmergedTree = true).captureToImage().toPixelMap()
            fun PixelMap.all() = buildList { for (y in 0 until height) for (x in 0 until width) add(this@all[x, y]) }
            infix fun Color.near(c: Color) = maxOf(abs(red - c.red), abs(green - c.green), abs(blue - c.blue)) < 2.5f / 255 // a layer rounds
            fun contrast(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)
            // Before the clicks below: a row that has the focus is tinted as a whole.
            change(off.copy(transcribesNew = true))
            onNode(isToggleable()).assertIsOn()
            drawn().let { on ->
                assertEquals(52 to 32, on.width to on.height)
                assertTrue(on[10, 16] near colors.onSurface, "the track: ${on[10, 16]}")
                assertTrue(on[36, 6] near colors.surface, "the thumb: ${on[36, 6]}")
                val inThumb = (28..43).flatMap { x -> (8..23).map { y -> on[x, y] } }
                val check = inThumb.count { contrast(it, colors.surface) >= 3 } // its strokes are thin: few pixels have the full colour
                assertTrue(check in 10..120 && inThumb.any { it near colors.onSurface }, "a check in the thumb: $check px")
                assertTrue(on.all().none { it near colors.primary })
                assertTrue(contrast(on[10, 16], ground) >= 3 && contrast(on[36, 6], on[10, 16]) >= 3, "in grey, too")
            }
            change(off)
            drawn().let { px ->
                assertTrue(px[36, 16] near ground, "no track: ${px[36, 16]}")
                assertTrue(px[26, 0] near colors.outline, "its border: ${px[26, 0]}")
                assertTrue((12..20).all { x -> (12..20).all { y -> px[x, y] near colors.outline } }, "the thumb, without a check")
                assertTrue(px.all().none { it near colors.primary })
                assertTrue(contrast(px[26, 0], ground) >= 3 && contrast(px[16, 16], ground) >= 3, "in grey, too")
            }

            row.performTouchInput { click(centerLeft + Offset(4f, 0f)) }
            row.performTouchInput { click(centerRight - Offset(4f, 0f)) }
            assertEquals(listOf(true, true), asked, "it asks for the other state, and shows what the app says")
            change(off.copy(transcribesNew = true))
            asked.clear()
            row.performTouchInput { click(centerLeft + Offset(4f, 0f)) }
            assertEquals(listOf(false), asked)
        }
    }

    @Test
    fun helperText() {
        val helper = "New recordings go to Deepgram as soon as their audio is safe. Older ones wait until you ask. Turn this on for one device only: " +
            "each device pays for its own transcripts. Files you add with Import are sent to Deepgram, on your account, even when this is off."
        val withKey = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS), keyRow(Provider.ANTHROPIC, KeyStatusKind.NO_KEY, null))
        val without = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.NO_KEY, null), keyRow(Provider.ANTHROPIC, KeyStatusKind.WORKS))
        val locked = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.STORAGE_LOCKED))
        transcription(withKey) { change, _ ->
            for (on in listOf(true, false)) for ((ui, line) in listOf(withKey to helper, without to "$helper Starts once a Deepgram key is saved.", locked to helper)) {
                change(ui.copy(transcribesNew = on))
                val node = onNodeWithText(line)
                val layouts = mutableListOf<TextLayoutResult>()
                node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                assertFalse(layouts.single().hasVisualOverflow, "every line is there")
                val row = onNode(isToggleable()).getUnclippedBoundsInRoot()
                val box = node.getUnclippedBoundsInRoot()
                assertTrue(box.top >= row.bottom && box.left == row.left && box.right <= row.right, "under the row, at its width")
            }
        }
    }

    /** ED-WR-02, UI-SPEC: a switch that could not be stored has this sentence in place of the helper, whatever the key is, and in full ink. */
    @Test
    fun unsavedSwitch() {
        val withKey = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS))
        val without = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.NO_KEY, null))
        transcription(withKey) { change, dark ->
            for (on in listOf(true, false)) for (ui in listOf(withKey, without)) {
                change(ui.copy(transcribesNew = on, transcribesNewUnsaved = true))
                val node = onNodeWithText("Couldn't save this yet. If the app closes now, it turns ${if (on) "off" else "on"} again.")
                val layouts = mutableListOf<TextLayoutResult>()
                node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                assertFalse(layouts.single().hasVisualOverflow, "every line is there")
                assertEquals((if (dark) DarkColors else LightColors).onSurface, layouts.single().layoutInput.style.color)
                val row = onNode(isToggleable()).getUnclippedBoundsInRoot()
                val box = node.getUnclippedBoundsInRoot()
                assertTrue(box.top >= row.bottom && box.left == row.left && box.right <= row.right, "under the row, at its width")
                onNodeWithText("New recordings go to Deepgram", substring = true).assertDoesNotExist()
                onNodeWithText("Starts once a Deepgram key is saved.", substring = true).assertDoesNotExist()
            }
        }
    }

    /** D-04: the files of a watched folder go like those of Import, also with the switch off, so the text names them where there is such a row. */
    @Test
    fun helperNamesTheWatchedFolder() {
        val start = "New recordings go to Deepgram as soon as their audio is safe. Older ones wait until you ask. Turn this on for one device only: " +
            "each device pays for its own transcripts. "
        val folder = start + "Files you add with Import or put in the watched folder are sent to Deepgram, on your account, even when this is off."
        val none = start + "Files you add with Import are sent to Deepgram, on your account, even when this is off."
        val withKey = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS))
        val without = state(keyRow(Provider.DEEPGRAM, KeyStatusKind.NO_KEY, null))
        val rows = listOf(WatchedFolderRow("Plaud exports") to folder, WatchedFolderRow(null) to folder, null to none)
        transcription(withKey) { change, _ ->
            for ((row, line) in rows) for ((ui, end) in listOf(withKey to "", without to " Starts once a Deepgram key is saved.")) {
                change(ui.copy(watchedFolder = row))
                val node = onNodeWithText(line + end)
                val layouts = mutableListOf<TextLayoutResult>()
                node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                assertFalse(layouts.single().hasVisualOverflow, "every line is there")
                val switch = onNode(isToggleable()).getUnclippedBoundsInRoot()
                val box = node.getUnclippedBoundsInRoot()
                assertTrue(box.top >= switch.bottom && box.left == switch.left && box.right <= switch.right, "under the row, at its width")
            }
        }
    }

    /** DRIVE-BUILD: FALLBACK (raw/drive-spike.md; UI-SPEC Settings item 2, D-18, D-28). */
    @Test
    fun driveInboxLine() = runComposeUiTest {
        val readOnly = "Files are only read. Nothing in your Drive is changed."
        var imports = 0
        var chooses = 0
        var ui by mutableStateOf(
            state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)).copy(drive = DriveRowState.CONNECTED, watchedFolder = WatchedFolderRow("Plaud exports")),
        )
        setContent {
            AppTheme(darkTheme = false) {
                SettingsScreen(ui, SettingsActions(onImportFromDrive = { imports++ }, onChooseWatchedFolder = { chooses++ }))
            }
        }
        onNode(hasText(readOnly) and inDrive).assertExists()
        onNode(hasText("Import from Drive") and hasClickAction() and inDrive).performClick()
        assertEquals(1, imports)
        onNode(hasText("Watched folder: Plaud exports") and inDrive).assertExists()
        onNode(hasText("Choose watched folder…") and hasClickAction() and inDrive).performClick()
        assertEquals(1, chooses)

        // The Mac before a folder is chosen: only the chooser.
        ui = ui.copy(watchedFolder = WatchedFolderRow(null))
        waitForIdle()
        onNode(hasText("Watched folder:", substring = true) and inDrive).assertDoesNotExist()
        onNode(hasText("Choose watched folder…") and hasClickAction() and inDrive).assertExists()

        // Android: the Picker and the promise, no watched folder.
        ui = ui.copy(isMac = false, watchedFolder = null)
        waitForIdle()
        onNode(hasText("Choose watched folder…") and inDrive).assertDoesNotExist()
        onNode(hasText("Import from Drive") and hasClickAction() and inDrive).assertExists()
        onNode(hasText(readOnly) and inDrive).assertExists()

        // Without a grant the Picker is not offered; the promise still holds.
        ui = ui.copy(drive = DriveRowState.NOT_CONNECTED)
        waitForIdle()
        onNode(hasText("Import from Drive") and inDrive).assertDoesNotExist()
        onNode(hasText(readOnly) and inDrive).assertExists()
    }

    /** 02-VERIFICATION gap 2: a Drive or watched-folder file that did not come in is said in words, as counts only. */
    @Test
    fun driveFilesNotImportedAreShown() = runComposeUiTest {
        var ui by mutableStateOf(
            state(keyRow(Provider.DEEPGRAM, KeyStatusKind.WORKS)).copy(drive = DriveRowState.CONNECTED, driveRefused = 2, driveWaiting = 1),
        )
        setContent { AppTheme(darkTheme = false) { SettingsScreen(ui, SettingsActions()) } }
        fun shows(line: String) {
            waitForIdle()
            onNode(hasText(line) and inDrive).assertExists()
        }
        shows("2 files couldn't be imported · 1 waiting to retry")
        ui = ui.copy(driveRefused = 1, driveWaiting = 0)
        shows("1 file couldn't be imported")
        ui = ui.copy(driveRefused = 0, driveWaiting = 1)
        shows("1 file waiting to retry")
        ui = ui.copy(driveWaiting = 3)
        shows("3 files waiting to retry")

        ui = ui.copy(driveWaiting = 0)
        waitForIdle()
        onNode(hasText("couldn't be imported", substring = true) and inDrive).assertDoesNotExist()
        onNode(hasText("waiting to retry", substring = true) and inDrive).assertDoesNotExist()
    }
}
