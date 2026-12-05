package com.markxailabs.markora.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.fakes.adaptiveInfo
import com.markxailabs.markora.ui.AppTheme
import com.markxailabs.markora.ui.detail.STATUS_CARD_TAG
import com.markxailabs.markora.ui.shell.AdaptiveShell
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SYNC-01/UI-02 tracer (D-29, D-25): the whole app on the JVM test platform behind one hand-built AppGraph —
 * wake → sync → download → the row reads Safe → detail → Play hands the hash-named vault file to the player.
 */
@OptIn(ExperimentalTestApi::class)
class AppGraphE2ETest {
    private val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    private class World(val platform: JvmTestPlatform, val graph: AppGraph, val scope: CoroutineScope, val net: FakeNet)

    private fun world(grant: Boolean = true): World {
        val clock = TestClock()
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val platform = JvmTestPlatform(net, TOKEN, clock.now, grant)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return World(platform, AppGraph(platform, net.engine, scope, clock), scope, net)
    }

    private fun World.close() {
        scope.cancel()
        graph.db.close()
    }

    @Test
    fun wakeToPlay() = runComposeUiTest {
        val w = world()
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            setContent {
                AppTheme(darkTheme = false) {
                    Box(Modifier.requiredSize(1000.dp, 800.dp)) {
                        AdaptiveShell(w.graph.library, w.graph.settings, w.graph.platform::newPlayer, windowAdaptiveInfo = adaptiveInfo(1000, 800))
                    }
                }
            }
            val row = hasClickAction() and hasContentDescription(TITLE, substring = true)
            waitUntil(timeoutMillis = 5_000) { onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(VaultState.SAFE, w.graph.library.rows.value.single().vaultState)
            onNode(row).assert(hasContentDescription(", Safe", substring = true))
            onNode(row).assert(hasText(TITLE))
            onNodeWithContentDescription("Safe").assertExists() // the badge's own glyph + word node

            onNode(row).performClick()
            onNodeWithContentDescription("Play").assertExists()
            onNodeWithTag(STATUS_CARD_TAG).assertDoesNotExist()
            onNodeWithContentDescription("Play").performClick()

            val player = w.platform.players.single()
            waitUntil(timeoutMillis = 5_000) { player.loads.isNotEmpty() }
            assertEquals(listOf(w.platform.dataDir.resolve("vault/audio/$sha.ogg").toString()), player.loads)
            waitUntil(timeoutMillis = 5_000) { "play" in player.calls }
            // D-10: the hint is the verified file's duration, not Plaud's listed one.
            val verifiedMs = runBlocking { w.graph.db.audioBlobDao().get(sha)?.durationMs }
            assertEquals(listOf("load($verifiedMs)", "play"), player.calls.take(2))
        } finally {
            w.close()
        }
    }

    /** Wakes coalesce (T-02-08-3): two at once never run sync twice in parallel, and every wake is served. */
    @Test
    fun concurrentWakesCoalesce() {
        val w = world()
        try {
            runBlocking {
                val a = w.scope.async { w.graph.wake(WakeReason.APP_OPEN) }
                val b = w.scope.async { w.graph.wake(WakeReason.SYNC_NOW) }
                a.await()
                b.await()
            }
            assertEquals(1, w.graph.library.rows.value.size)
            assertEquals(VaultState.SAFE, w.graph.library.rows.value.single().vaultState)
            val initializes = w.net.log.count { it.body.contains("\"initialize\"") }
            assertTrue(initializes in 1..2, "sync ran $initializes times for 2 wakes")
        } finally {
            w.close()
        }
    }

    /** No grant (never connected): wake does the startup work and the jobs, and never calls Plaud. */
    @Test
    fun wakeWithoutGrantNeverCallsPlaud() {
        val w = world(grant = false)
        try {
            runBlocking { w.graph.wake(WakeReason.APP_OPEN) }
            assertEquals(0, w.net.log.size)
            assertEquals(emptyList(), w.graph.library.rows.value)
        } finally {
            w.close()
        }
    }

    /** LocalPrefs (C-02): the device id is created once and survives a new instance; no secret is ever in it. */
    @Test
    fun prefsKeepTheDeviceId() {
        val w = world()
        try {
            val id = w.graph.prefs.deviceId
            assertEquals(id, LocalPrefs(w.platform.dataDir).deviceId)
            w.graph.prefs[PrefKey.PLAYBACK_SPEED] = "1.5"
            assertEquals("1.5", LocalPrefs(w.platform.dataDir)[PrefKey.PLAYBACK_SPEED])
            val text = Files.readString(w.platform.dataDir.resolve("prefs.properties"))
            assertTrue(TOKEN !in text && "rt_" !in text, "prefs must never hold a secret")
        } finally {
            w.close()
        }
    }

    private companion object {
        const val TITLE = "Fixture recording one"
        const val TOKEN = "at_graph_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
