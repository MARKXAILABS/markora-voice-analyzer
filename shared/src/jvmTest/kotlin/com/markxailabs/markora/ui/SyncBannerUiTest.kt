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

    private companion object {
        const val TOKEN = "at_banner_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
