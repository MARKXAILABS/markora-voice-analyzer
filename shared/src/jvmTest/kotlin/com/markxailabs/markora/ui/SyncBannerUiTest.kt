package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.TextLayoutResult
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.ui.alerts.AlertBanners
import com.markxailabs.markora.ui.alerts.MORE_ALERTS_TAG
import com.markxailabs.markora.ui.settings.SYNC_DETAILS_TAG
import com.markxailabs.markora.ui.settings.glyphTag
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The lasting sync alerts on screen (UI-SPEC E5, C-13), driven through the real app: AppGraph → SyncEngine /
 * PlaudTokenManager → sync_state or the auth-loss notifier path → LibraryController.alerts → AdaptiveShell banners.
 * No alert state is set by hand.
 */
@OptIn(ExperimentalTestApi::class)
class SyncBannerUiTest {
    private class World(val platform: JvmTestPlatform, val graph: AppGraph, val scope: CoroutineScope, val net: FakeNet, val clock: TestClock) {
        fun close() {
            scope.cancel()
            graph.db.close()
        }
    }

    private fun world(recordings: Int): World {
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        // Uploads unfinished: the jobs wait on Plaud, so no audio is fetched and every row stays a plain Plaud row.
        repeat(recordings) { plaud.recordings += FakePlaud.Rec("f$it", "Recording $it", 1_763_000_000_000L + it, 4_000L, downloadAvailable = false) }
        val net = FakeNet(plaud, s3)
        val platform = JvmTestPlatform(net, TOKEN, clock.now)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return World(platform, AppGraph(platform, net.engine, scope, clock), scope, net, clock)
    }

    private fun ComposeUiTest.shell(w: World, widthDp: Int = 1000) = setContent {
        AppTheme(darkTheme = false) {
            Box(Modifier.requiredSize(widthDp.dp, 800.dp)) {
                AdaptiveShell(w.graph.library, w.graph.settings, w.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(widthDp, 800))
            }
        }
    }

    private val inBanner = hasAnyAncestor(hasTestTag(ALERT_BANNER_TAG))

    private fun ComposeUiTest.banners(): SemanticsNodeInteractionCollection = onAllNodesWithTag(ALERT_BANNER_TAG)

    private fun ComposeUiTest.waitForText(text: String, present: Boolean = true) =
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText(text, substring = true) and inBanner).fetchSemanticsNodes().isNotEmpty() == present }

    /**
     * Tracer (T-07, E5-error): a complete zero list with 10 recordings known raises the ZERO banner naming "10" and
     * its "Sync now" act; a second zero list keeps exactly that one banner; a normal list clears it.
     */
    @Test
    fun zeroBannerNamesCountAndAction() = runComposeUiTest {
        val w = world(recordings = 10)
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            // rows is stateIn(scope, Eagerly): it settles just after wake() returns.
            waitUntil(timeoutMillis = 5_000) { w.graph.library.rows.value.size == 10 }
            assertEquals(10, w.graph.library.rows.value.size)
            val listed = w.net.plaud.recordings.toList()
            w.net.plaud.recordings.clear()
            runBlocking { w.graph.wake(WakeReason.SYNC_NOW) }
            shell(w)

            waitForText("Plaud returned 0 recordings")
            onNode(hasText("You have 10 recordings from Plaud here", substring = true) and inBanner).assertExists()
            onNode(hasText("Sync now") and hasClickAction() and inBanner).assertExists()
            assertEquals(1, banners().fetchSemanticsNodes().size)
            assertEquals(10, w.graph.library.rows.value.size, "the zero list removed rows from the library")

            runBlocking { w.graph.wake(WakeReason.SYNC_NOW) } // Plaud still returns nothing
            waitForIdle()
            assertEquals(1, banners().fetchSemanticsNodes().size, "the banner was duplicated or dropped")
            onNode(hasText("Plaud returned 0 recordings") and inBanner).assertExists()

            w.net.plaud.recordings += listed
            runBlocking { w.graph.wake(WakeReason.SYNC_NOW) }
            waitForText("Plaud returned 0 recordings", present = false)
            assertEquals(0, banners().fetchSemanticsNodes().size)
        } finally {
            w.close()
        }
    }

    /**
     * Auth loss is never silent (T-17, 02-20 handover): the refresh token is refused through the real
     * PlaudTokenManager → SettingsController's notifier path raises NEEDS_RECONNECT → the banner shows with
     * "Reconnect Plaud"; tapping it reconnects through the browser and the banner goes away.
     */
    @Test
    fun authLossBannerFromNotifier() = runComposeUiTest {
        val w = world(recordings = 1)
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            w.net.plaud.auth.clients["client-test"] = listOf(PlaudConstants.ANDROID_REDIRECT) // the seeded DCR client
            w.clock.now += 2 * 3_600_000L // the access token runs out; FakePlaud refuses the seeded refresh token
            runBlocking { w.graph.wake(WakeReason.TIMER) }
            assertEquals(PlaudAuthState.NeedsReconnect, w.graph.plaudAuth.state.value)
            shell(w)

            waitForText("Plaud sign-in expired")
            onNode(hasText("Recordings already here are safe.", substring = true) and inBanner).assertExists()
            assertEquals("notify:NEEDS_RECONNECT:null", w.platform.alerts.first())
            assertEquals(1, w.graph.library.alerts.value.count { it.kind == AlertKind.NEEDS_RECONNECT }, "one alert per kind")

            onNode(hasText("Reconnect Plaud") and hasClickAction() and inBanner).performClick()
            waitForText("Plaud sign-in expired", present = false)
            waitUntil(timeoutMillis = 5_000) { w.graph.plaudAuth.state.value is PlaudAuthState.Connected }
        } finally {
            w.close()
        }
    }

    /** One expected banner, typed from the UI-SPEC Copywriting Contract (not read back from the code under test). */
    private data class Expect(val alert: AppAlert, val headline: String, val bodyPart: String, val actions: List<String>, val warning: Boolean)

    private val contract = listOf(
        Expect(AppAlert(AlertKind.NEEDS_RECONNECT), "Plaud sign-in expired", "won't arrive until you reconnect", listOf("Reconnect Plaud"), true),
        Expect(AppAlert(AlertKind.DIFFERENT_ACCOUNT), "Different Plaud account", "Sync is paused. Reconnect with that account.", listOf("Reconnect Plaud"), true),
        Expect(AppAlert(AlertKind.API_CHANGED), "Plaud's API changed", "An app update is needed.", listOf("Show sync details"), true),
        Expect(AppAlert(AlertKind.ZERO_LIST, 10), "Plaud returned 0 recordings", "You have 10 recordings from Plaud here, so nothing was changed.", listOf("Sync now"), true),
        Expect(AppAlert(AlertKind.DROP_LIST, 4), "4 recordings missing from Plaud's list", "Nothing was changed and no audio was removed.", listOf("Sync now", "Show sync details"), true),
        Expect(AppAlert(AlertKind.MISMATCH, 11, 10), "Plaud lists 11 recordings, 10 here", "Some recordings haven't arrived yet.", listOf("Sync now", "Show sync details"), false),
        Expect(AppAlert(AlertKind.INCOMPLETE, 2), "Sync stopped on page 2", "nothing was marked missing. It retries in 30 minutes.", listOf("Sync now"), false),
        Expect(AppAlert(AlertKind.STORAGE_FULL, 3), "Storage full: 3 downloads paused", "partial downloads are kept.", emptyList(), true),
        Expect(AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, 2), "2 recordings need attention", "They aren't safe on this device yet.", listOf("Show affected recordings"), true),
    )

    private fun ComposeUiTest.banner(alerts: List<AppAlert>, widthDp: Int = 1000, wired: Boolean = true, alertState: MutableState<List<AppAlert>>? = null) {
        val state = alertState ?: mutableStateOf(alerts)
        setContent {
            AppTheme(darkTheme = false) {
                Box(Modifier.requiredSize(widthDp.dp, 900.dp)) {
                    AlertBanners(state.value, { if (wired) ({}) else null }, compact = widthDp < 600)
                }
            }
        }
    }

    /** E5-error: every AlertKind maps to exactly one banner with its fixed headline (the word), body, glyph and acts. */
    @Test
    fun everyOutcomeHasOneBanner() = runComposeUiTest {
        assertEquals(AlertKind.entries.toSet(), contract.map { it.alert.kind }.toSet(), "a kind has no expected banner")
        val current = mutableStateOf(listOf(contract.first().alert))
        banner(emptyList(), alertState = current)
        for (e in contract) {
            current.value = listOf(e.alert)
            waitForIdle()
            assertEquals(1, banners().fetchSemanticsNodes().size, "${e.alert.kind}: banner count")
            onNode(hasText(e.headline) and inBanner).assertExists()
            onNode(hasText(e.bodyPart, substring = true) and inBanner).assertExists()
            val glyph = if (e.warning) Glyphs.Warning else Glyphs.Info
            onNode(hasTestTag(glyphTag(glyph)) and inBanner, useUnmergedTree = true).assertExists()
            val buttons = onAllNodes(hasClickAction() and inBanner).fetchSemanticsNodes()
                .map { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } }
            assertEquals(e.actions, buttons, "${e.alert.kind}: actions")
        }
    }

    /** C-13: an act the host has not wired yet (e.g. the Needs attention filter before 02-13) is never drawn. */
    @Test
    fun unwiredActHidden() = runComposeUiTest {
        banner(listOf(AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, 2)), wired = false)
        onNode(hasText("2 recordings need attention") and inBanner).assertExists()
        assertEquals(0, onAllNodes(hasClickAction() and inBanner).fetchSemanticsNodes().size)
    }

    /** E5-overflow: four alerts show two banners and "2 more alerts"; the row expands to all four. */
    @Test
    fun maxTwoThenMore() = runComposeUiTest {
        banner(contract.take(4).map { it.alert })
        assertEquals(2, banners().fetchSemanticsNodes().size)
        onNode(hasText(contract[0].headline) and inBanner).assertExists()
        onNode(hasText(contract[1].headline) and inBanner).assertExists()
        onNode(hasText(contract[2].headline) and inBanner).assertDoesNotExist()
        onNodeWithTag(MORE_ALERTS_TAG).assertTextEquals("2 more alerts").performClick()
        assertEquals(4, banners().fetchSemanticsNodes().size)
        onNode(hasText(contract[3].headline) and inBanner).assertExists()
        onNodeWithTag(MORE_ALERTS_TAG).assertDoesNotExist()
    }

    /**
     * T-02-10-5, D-28: Plaud answers the list with a tool error whose raw text carries SENTINEL_KEY. The real path
     * turns it into API_CHANGED; the banner shows only the fixed copy and the sentinel is nowhere on screen, in the
     * alert state or in any log line.
     */
    @Test
    fun noRawBody() = runComposeUiTest {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        val w = world(recordings = 2)
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            w.net.plaud.listToolError = "BAD_REQUEST"
            runBlocking { w.graph.wake(WakeReason.SYNC_NOW) }
            shell(w)

            waitForText("Plaud's API changed")
            assertEquals(listOf(AlertKind.API_CHANGED), w.graph.library.alerts.value.map { it.kind }, "INCOMPLETE stays quiet beside API changed")
            val tree = onRoot(useUnmergedTree = true).printToString(maxDepth = Int.MAX_VALUE)
            assertTrue(tree.contains("Plaud's API changed"))
            assertFalse(tree.contains(SENTINEL_KEY), "the provider's raw text reached the screen")
            assertFalse(w.graph.library.alerts.value.toString().contains(SENTINEL_KEY))
            assertTrue(w.net.log.any { it.body.contains("list_recordings") })
            assertTrue(lines.none { it.contains(SENTINEL_KEY) }, "the provider's raw text reached a log line")
            assertEquals(2, w.graph.library.rows.value.size, "the failed list removed rows")
        } finally {
            AppLog.sink = previous
            w.close()
        }
    }

    /**
     * E5-long-text (backstop): at 400 dp the actions stack under the body and no action label is cut. The rendered
     * capture stays out of git (C-01); this asserts the layout facts it would show.
     */
    @Test
    fun compactActionsStackUnderBody() = runComposeUiTest {
        val drop = contract.single { it.alert.kind == AlertKind.DROP_LIST }
        banner(listOf(drop.alert), widthDp = 400)
        val body = onNode(hasText(drop.bodyPart, substring = true) and inBanner).fetchSemanticsNode().boundsInRoot
        for (label in drop.actions) {
            val button = onNode(hasText(label) and hasClickAction() and inBanner)
            assertTrue(button.fetchSemanticsNode().boundsInRoot.top >= body.bottom, "$label is not under the body on compact")
            val layout = mutableListOf<TextLayoutResult>()
            onNode(hasText(label) and inBanner, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            // Every character laid out on one line, none ellipsized, nothing clipped vertically. (hasVisualOverflow is
            // not used: for loose width constraints the paragraph is laid out at the max width, so it reads true.)
            val l = layout.single()
            assertEquals(1, l.lineCount, "$label wraps at 400 dp")
            assertEquals(label.length, l.getLineEnd(0, visibleEnd = true), "$label is cut at 400 dp")
            assertFalse(l.isLineEllipsized(0) || l.didOverflowHeight, "$label is truncated at 400 dp")
        }
        val bannerBounds = banners().onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue(bannerBounds.width <= 400f * density.density + 0.5f, "the banner overflows 400 dp")
    }

    /**
     * UI E7: Plaud reports 11 while 10 arrive → the MISMATCH banner names both; "Show sync details" opens Settings,
     * whose Sync details show the five counts as numerals and the outcome word, all from DB queries.
     */
    @Test
    fun syncDetailsFromBanner() = runComposeUiTest {
        val w = world(recordings = 10)
        try {
            w.net.plaud.reportedTotal = 11
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            shell(w)
            waitForText("Plaud lists 11 recordings, 10 here")
            onNode(hasText("Show sync details") and hasClickAction() and inBanner).performClick()
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag(SYNC_DETAILS_TAG).fetchSemanticsNodes().isNotEmpty() }
            onNode(hasText("Plaud lists 11 · In library 10 · Safe 0 · No longer listed 0 · Duplicates hidden 0")).assertExists()
            onNode(hasText("Last outcome: Count mismatch")).assertExists()
            onNode(hasText("Last complete list: ", substring = true)).assertExists()
        } finally {
            w.close()
        }
    }

    private companion object {
        const val TOKEN = "at_banner_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
