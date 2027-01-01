package com.markxailabs.markora.ui

import com.markxailabs.markora.sync.SyncFailure
import com.markxailabs.markora.app.LibraryController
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
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.drive.DRIVE_FILE_SCOPE
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeDrive
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.ui.alerts.ALERT_BANNER_TAG
import com.markxailabs.markora.ui.alerts.alertCopy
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.unit.Density
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.NoKeyNote
import com.markxailabs.markora.app.backlogOf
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
            kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
    }

    /** [host] lets a test present the JVM platform as a Mac, with a lockable store or a Drive grant (C-02). */
    private fun world(
        recordings: Int,
        clock: TestClock = TestClock(),
        net: FakeNet? = null,
        host: (JvmTestPlatform) -> PlatformServices = { it },
    ): World {
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        // Uploads unfinished: the jobs wait on Plaud, so no audio is fetched and every row stays a plain Plaud row.
        repeat(recordings) { plaud.recordings += FakePlaud.Rec("f$it", "Recording $it", 1_763_000_000_000L + it, 4_000L, downloadAvailable = false) }
        val n = net ?: FakeNet(plaud, s3)
        val platform = JvmTestPlatform(n, TOKEN, clock.now)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return World(platform, AppGraph(host(platform), n.engine, scope, clock), scope, n, clock)
    }

    /** A SecretStore whose reads answer Unavailable while [locked] (a locked Mac keychain, D-26). */
    private class LockableStore(private val inner: SecretStore) : SecretStore by inner {
        @Volatile var locked = false
        override suspend fun get(key: SecretKey): SecretRead = if (locked) SecretRead.Unavailable else inner.get(key)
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
        Expect(AppAlert(AlertKind.TOOL_MISSING), "Plaud changed its tools", "An app update is needed.", listOf("Show sync details"), true),
        Expect(AppAlert(AlertKind.ZERO_LIST, 10), "Plaud returned 0 recordings", "You have 10 recordings from Plaud here, so nothing was changed.", listOf("Sync now"), true),
        Expect(AppAlert(AlertKind.DROP_LIST, 4), "4 recordings missing from Plaud's list", "Nothing was changed and no audio was removed.", listOf("Sync now", "Show sync details"), true),
        Expect(AppAlert(AlertKind.MISMATCH, 11, 10), "Plaud lists 11 recordings, 10 here", "Some recordings haven't arrived yet.", listOf("Sync now", "Show sync details"), false),
        Expect(AppAlert(AlertKind.INCOMPLETE, 2), "Sync stopped on page 2", "nothing was marked missing. It retries in 30 minutes.", listOf("Sync now"), false),
        Expect(AppAlert(AlertKind.STORAGE_FULL, 3), "Storage full: 3 downloads paused", "partial downloads are kept.", emptyList(), true),
        Expect(AppAlert(AlertKind.DOWNLOADS_NEED_ATTENTION, 2), "2 recordings need attention", "They aren't safe on this device yet.", listOf("Show affected recordings"), true),
        Expect(AppAlert(AlertKind.KEYCHAIN_LOCKED), "Keychain locked", "Unlock your Mac's keychain to sync and to test keys.", emptyList(), true),
        Expect(AppAlert(AlertKind.DRIVE_ACCESS_REMOVED), "Google Drive access removed", "Drive imports are paused. Reconnect Google Drive to resume.", listOf("Reconnect Google Drive"), true),
        Expect(AppAlert(AlertKind.KEY_REFUSED), "Deepgram refused your key", "Transcripts are on hold. Check the key in Settings, or add a new one.", listOf("Open Settings"), true),
        Expect(AppAlert(AlertKind.NO_CREDIT), "Your Deepgram credit is used up", "Transcripts are on hold. Add credit at Deepgram, then try again.", listOf("Try now"), true),
        Expect(AppAlert(AlertKind.NO_KEY, noKey = NoKeyNote.NEW_ONES_GO), "Add your Deepgram key to transcribe", "new ones are transcribed by themselves", listOf("Open Settings"), false),
        Expect(AppAlert(AlertKind.TRANSCRIPTS_FAILED, 4), "4 transcripts failed", "The recordings themselves are safe. Open one to see why.", listOf("Show affected recordings"), true),
        Expect(backlog(List(20) { 35L } + 140L), "21 recordings aren't transcribed.", "About 14 hours, about US$4.40", listOf("Transcribe all…", "Not now"), false),
    )

    /** The question about recordings of these lengths in minutes; null: not known. */
    private fun backlog(minutes: List<Long?>): AppAlert {
        val b = backlogOf(minutes.mapIndexed { i, m -> "r$i" to m?.let { it * 60_000 } })
        return AppAlert(AlertKind.BACKLOG, b.ids.size, backlog = b)
    }

    private val noKeyBodies = mapOf(
        NoKeyNote.NEW_ONES_GO to "Recordings are kept safe. After you save a key, new ones are transcribed by themselves, and the app asks first about any already here.",
        NoKeyNote.IMPORTS_GO to "Recordings are kept safe. After you save a key, files you add with Import are transcribed by themselves. The ones already here wait until you ask.",
        NoKeyNote.ON_HOLD to "Transcripts are on hold. They continue when a key is saved.",
        NoKeyNote.NEW_ONES_WAIT to "New recordings are kept safe and are transcribed after a key is saved.",
        NoKeyNote.IMPORTS_AND_FOLDER_GO to "Recordings are kept safe. After you save a key, files you add with Import or put in the watched folder are transcribed by themselves. The ones already here wait until you ask.",
    )

    private fun ComposeUiTest.banner(alerts: List<AppAlert>, widthDp: Int = 1000, wired: Boolean = true, alertState: MutableState<List<AppAlert>>? = null, compact: Boolean = widthDp < 600, wide: Boolean = false) {
        val state = alertState ?: mutableStateOf(alerts)
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters(wide) {
                    Box(Modifier.requiredSize(widthDp.dp, 900.dp)) {
                        AlertBanners(state.value, { if (wired) ({}) else null }, compact = compact)
                    }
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

    /** E25: what the banner says without a key follows what will happen, and the rest of it never changes. */
    @Test
    fun noKeyBodies() = runComposeUiTest {
        assertEquals(NoKeyNote.entries.toSet(), noKeyBodies.keys)
        val current = mutableStateOf(emptyList<AppAlert>())
        banner(emptyList(), alertState = current)
        for ((note, body) in noKeyBodies) {
            current.value = listOf(AppAlert(AlertKind.NO_KEY, noKey = note))
            waitForIdle()
            onNode(hasText(body) and inBanner).assertExists("$note")
            onNode(hasText("Add your Deepgram key to transcribe") and inBanner).assertExists("$note")
            onNode(hasTestTag(glyphTag(Glyphs.Info)) and inBanner, useUnmergedTree = true).assertExists("$note: nothing has failed")
        }
    }

    /** E23, E27: one and many, lengths under an hour, and a length that is not known. Nothing is guessed. */
    @Test
    fun countsAndLengths() = runComposeUiTest {
        val current = mutableStateOf(emptyList<AppAlert>())
        banner(emptyList(), alertState = current)
        val said = listOf(
            AppAlert(AlertKind.TRANSCRIPTS_FAILED, 1) to listOf("1 transcript failed", "The recordings themselves are safe. Open one to see why."),
            backlog(listOf(42)) to listOf("1 recording isn't transcribed.", "About 42 minutes, about US$0.22"),
            backlog(listOf(1)) to listOf("1 recording isn't transcribed.", "About 1 minute, about US$0.01"),
            backlog(listOf(30, 30)) to listOf("2 recordings aren't transcribed.", "About 1 hour, about US$0.31"),
            backlog(listOf(30, null)) to listOf("2 recordings aren't transcribed.", "About 30 minutes, about US$0.16"),
            backlog(listOf(null)) to listOf("1 recording isn't transcribed.", "Its length isn't known, so the cost can't be estimated."),
            backlog(listOf(null, null)) to listOf("2 recordings aren't transcribed.", "Their lengths aren't known, so the cost can't be estimated."),
        )
        for ((alert, texts) in said) {
            current.value = listOf(alert)
            waitForIdle()
            for (t in texts) onNode(hasText(t) and inBanner).assertExists(t)
        }
    }

    /** E23 to E27, overflow: the new kinds stand behind Phase 2's and under the same cap. */
    @Test
    fun twoAtMost() = runComposeUiTest {
        fun of(kind: AlertKind) = contract.single { it.alert.kind == kind }
        val alerts = listOf(of(AlertKind.DOWNLOADS_NEED_ATTENTION), of(AlertKind.NO_CREDIT), of(AlertKind.TRANSCRIPTS_FAILED), of(AlertKind.BACKLOG))
        banner(alerts.map { it.alert })
        assertEquals(2, banners().fetchSemanticsNodes().size)
        for ((i, e) in alerts.withIndex()) onNode(hasText(e.headline) and inBanner).run { if (i < 2) assertExists() else assertDoesNotExist() }
        onNodeWithTag(MORE_ALERTS_TAG).assertTextEquals("2 more alerts").performClick()
        assertEquals(4, banners().fetchSemanticsNodes().size)
    }

    /**
     * M-05 (E23, E25, E26, E27, long text): on the Fold's cover, and in the list pane of its inner screen, which is narrower,
     * every text of the new banners is laid out whole, wraps between words only and lies inside the banner, buttons included.
     */
    @Test
    fun bannersAt360() = inBothLetters { wide -> runComposeUiTest {
        val kinds = setOf(AlertKind.KEY_REFUSED, AlertKind.NO_CREDIT, AlertKind.TRANSCRIPTS_FAILED, AlertKind.BACKLOG)
        val alerts = contract.map { it.alert }.filter { it.kind in kinds } + backlog(listOf(null, null)) + noKeyBodies.keys.map { AppAlert(AlertKind.NO_KEY, noKey = it) }
        val current = mutableStateOf(alerts.first())
        val width = mutableStateOf(360)
        val scale = mutableStateOf(1f)
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters(wide) {
                    CompositionLocalProvider(LocalDensity provides Density(1f, scale.value)) {
                        Box(Modifier.requiredSize(width.value.dp, 700.dp)) { AlertBanners(listOf(current.value), { {} }, compact = true) }
                    }
                }
            }
        }
        for (w in listOf(360, 334)) for (s in listOf(1f, 1.3f)) for (a in alerts) {
            width.value = w
            scale.value = s
            current.value = a
            waitForIdle()
            val what = "$w dp, scale $s, ${a.kind} ${a.noKey ?: ""}"
            val copy = alertCopy(a)
            val banner = banners().onFirst().fetchSemanticsNode().boundsInRoot
            assertTrue(banner.width <= w, "$what: the banner is ${banner.width} wide")
            val body = onNode(hasText(copy.body) and inBanner).fetchSemanticsNode().boundsInRoot
            for (text in listOf(copy.headline, copy.body) + copy.actions.map { it.label }) {
                val node = onNode(hasText(text) and inBanner and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                val box = node.fetchSemanticsNode().boundsInRoot
                assertTrue(box.left >= banner.left && box.right <= banner.right && box.top >= banner.top && box.bottom <= banner.bottom, "$what: '$text' leaves the banner")
                val layout = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
                val l = layout.single()
                assertFalse(l.didOverflowHeight, "$what: '$text' is cut")
                assertEquals(text.length, l.getLineEnd(l.lineCount - 1, visibleEnd = true), "$what: '$text' is cut")
                for (i in 0 until l.lineCount) assertTrue(l.getLineRight(i) <= l.size.width + 0.5f, "$what: '$text' is wider than its place")
                for (i in 0 until l.lineCount - 1) assertTrue(text[l.getLineEnd(i) - 1] == ' ', "$what: '$text' breaks inside a word")
            }
            val buttons = copy.actions.map { onNode(hasText(it.label) and hasClickAction() and inBanner).fetchSemanticsNode().boundsInRoot }
            for (b in buttons) assertTrue(b.top >= body.bottom && b.left >= banner.left && b.right <= banner.right && b.bottom <= banner.bottom, "$what: a button is not whole under the body")
            for ((i, b) in buttons.withIndex()) for (c in buttons.drop(i + 1)) assertFalse(b.overlaps(c), "$what: two buttons overlap")
        }
    } }

    /**
     * UI-SPEC S-4: a button's border is its resting sign that it can be pressed, so it must stand out from the banner it
     * lies on: at least 3:1, on every action-needed banner, in both themes. Measured on the drawn pixels.
     */
    @Test
    fun actionNeededBorder() = runComposeUiTest {
        val dark = mutableStateOf(false)
        val current = mutableStateOf(contract.first())
        setContent {
            AppTheme(darkTheme = dark.value) {
                Box(Modifier.requiredSize(1000.dp, 700.dp)) { AlertBanners(listOf(current.value.alert), { {} }) }
            }
        }
        val misses = mutableListOf<String>()
        var measured = 0
        for (isDark in listOf(false, true)) for (e in contract) for (label in e.actions) {
            dark.value = isDark
            current.value = e
            waitForIdle()
            val scheme = if (isDark) DarkColors else LightColors
            val ground = if (e.warning) scheme.errorContainer else scheme.surfaceContainerHighest
            val px = onNode(hasText(label) and hasClickAction() and inBanner).captureToImage().toPixelMap()
            assertEquals(ground, px[0, 0], "${e.alert.kind}: the corner outside the button's outline shows the banner")
            // Down the middle from the top: the first pixel that is not the banner's ground is the border.
            val border = (0 until px.height).map { px[px.width / 2, it] }.first { it != ground }
            val (hi, lo) = listOf(border.luminance(), ground.luminance()).sortedDescending()
            val ratio = (hi + 0.05) / (lo + 0.05)
            if (ratio < 3.0) misses += "${if (isDark) "dark" else "light"} ${e.alert.kind} \"$label\": %.2f:1".format(ratio)
            if (!e.warning) assertEquals(scheme.outline, border, "${e.alert.kind}: every other banner keeps the outline colour")
            measured++
        }
        assertEquals(2 * contract.sumOf { it.actions.size }, measured)
        assertTrue(misses.isEmpty(), misses.joinToString("\n"))
    }

    /** D-26, T-17: a locked Mac keychain is its own lasting banner, never "missing", with no act (unlocking is outside the app). */
    @Test
    fun keychainLockedBanner() = runComposeUiTest {
        banner(listOf(AppAlert(AlertKind.KEYCHAIN_LOCKED)))
        assertEquals(1, banners().fetchSemanticsNodes().size)
        onNode(hasText("Keychain locked") and inBanner).assertExists()
        onNode(hasText("Unlock your Mac's keychain to sync and to test keys.") and inBanner).assertExists()
        onNode(hasTestTag(glyphTag(Glyphs.Warning)) and inBanner, useUnmergedTree = true).assertExists()
        assertEquals(0, onAllNodes(hasClickAction() and inBanner).fetchSemanticsNodes().size, "no action")
        onNode(hasText("missing", substring = true, ignoreCase = true) and inBanner).assertDoesNotExist()
    }

    /**
     * D-19 through the real app: a connected Mac Drive grant whose refresh comes back without drive.file (the user
     * unticked the box) → LoopbackDriveAuth NeedsReconnect → LibraryController DRIVE_ACCESS_REMOVED → the banner with
     * "Reconnect Google Drive"; tapping it runs the browser sign-in again and the banner goes away.
     */
    @Test
    fun driveAccessRemovedBanner() = runComposeUiTest {
        val clock = TestClock()
        val s3 = FakeS3()
        val drive = FakeDrive()
        val net = FakeNet(FakePlaud(bearer = TOKEN, s3Host = s3.host), s3, drive)
        var driveAuth: LoopbackDriveAuth? = null
        val w = world(recordings = 0, clock = clock, net = net) { base ->
            val auth = LoopbackDriveAuth(
                FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { drive.approve(it) },
                base.secretStore, HttpClients(net.engine), drive.clientId, drive.clientSecret, clock,
            ).also { driveAuth = it }
            object : PlatformServices by base {
                override val driveAuth: DriveAuth = auth
                override val isMac = true
            }
        }
        try {
            val auth = driveAuth!!
            runBlocking { auth.connect() }
            assertEquals(DriveAuthState.Connected, auth.state.value)
            assertTrue(w.graph.driveClient != null, "a Drive client exists when the platform has DriveAuth")
            drive.grantedScope = "openid" // the drive.file box unticked on Google's side
            clock.now += 2 * 3_600_000L
            runCatching { runBlocking { auth.bearer() } }
            assertEquals(DriveAuthState.NeedsReconnect, auth.state.value)
            shell(w)

            waitForText("Google Drive access removed")
            onNode(hasText("Drive imports are paused.", substring = true) and inBanner).assertExists()
            assertEquals(1, w.graph.library.alerts.value.count { it.kind == AlertKind.DRIVE_ACCESS_REMOVED }, "one alert per kind")

            drive.grantedScope = DRIVE_FILE_SCOPE
            onNode(hasText("Reconnect Google Drive") and hasClickAction() and inBanner).performClick()
            waitForText("Google Drive access removed", present = false)
            assertEquals(DriveAuthState.Connected, auth.state.value)
        } finally {
            w.close()
        }
    }

    /**
     * AppGraph's SecretStore health decorator: a read answering Unavailable on a Mac raises KEYCHAIN_LOCKED (and the
     * banner), the next Present read clears it; on a non-Mac platform the same reads never raise it.
     */
    @Test
    fun secretsHealthFlag() = runComposeUiTest {
        var store: LockableStore? = null
        val mac = world(recordings = 0) { base ->
            val s = LockableStore(base.secretStore).also { store = it }
            object : PlatformServices by base {
                override val secretStore: SecretStore = s
                override val isMac = true
            }
        }
        var other: LockableStore? = null
        val android = world(recordings = 0) { base ->
            val s = LockableStore(base.secretStore).also { other = it }
            object : PlatformServices by base {
                override val secretStore: SecretStore = s
            }
        }
        try {
            store!!.locked = true
            other!!.locked = true
            runBlocking { mac.graph.wake(WakeReason.APP_OPEN) }
            runBlocking { android.graph.wake(WakeReason.APP_OPEN) }
            assertTrue(mac.graph.secretsUnavailable.value)
            shell(mac)
            waitForText("Keychain locked")
            assertTrue(mac.graph.library.alerts.value.any { it.kind == AlertKind.KEYCHAIN_LOCKED })

            store!!.locked = false
            runBlocking { mac.graph.wake(WakeReason.SYNC_NOW) }
            waitForText("Keychain locked", present = false)
            assertFalse(mac.graph.secretsUnavailable.value)

            assertTrue(android.graph.secretsUnavailable.value, "the flag itself is platform-neutral")
            waitForIdle()
            assertTrue(android.graph.library.alerts.value.none { it.kind == AlertKind.KEYCHAIN_LOCKED }, "never raised off the Mac")
        } finally {
            mac.close()
            android.close()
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
            assertTrue(w.net.log.any { it.body.contains("list_files") })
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
    fun compactActionsStackUnderBody() = inBothLetters { wide -> runComposeUiTest {
        val drop = contract.single { it.alert.kind == AlertKind.DROP_LIST }
        banner(listOf(drop.alert), widthDp = 400, wide = wide)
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
    } }

    /** WINDOWS #35: a missing Plaud tool raises its own banner, and INCOMPLETE stays quiet beside it. */
    @Test
    fun toolMissingHasItsOwnBanner() {
        val failure = SyncFailure("TOOL_MISSING", 1)
        assertEquals(listOf(AppAlert(AlertKind.TOOL_MISSING)), LibraryController.syncAlerts(null, failure, inLibrary = 0))
    }

    /**
     * WINDOWS #36 (02-11 Mac run): on an expanded window the banner sits in the narrow list pane; its actions must
     * stack under the body by the banner's OWN width, not the window's size class, or the body is squeezed into a
     * sliver that breaks words mid-word.
     */
    @Test
    fun narrowPaneStacksActionsOnExpandedWindow() = inBothLetters { wide -> runComposeUiTest {
        val alert = AppAlert(AlertKind.API_CHANGED)
        val copy = alertCopy(alert)
        assertTrue(copy.actions.isNotEmpty(), "the API_CHANGED banner has an action under test")
        banner(listOf(alert), widthDp = 360, compact = false, wide = wide)
        val body = onNode(hasText(copy.body) and inBanner).fetchSemanticsNode().boundsInRoot
        assertTrue(body.width >= 200f * density.density, "the body is squeezed to ${body.width / density.density} dp")
        for (a in copy.actions) {
            val button = onNode(hasText(a.label) and hasClickAction() and inBanner).fetchSemanticsNode().boundsInRoot
            assertTrue(button.top >= body.bottom, "${a.label} is beside the body in a 360 dp pane")
        }
    } }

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
