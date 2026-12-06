package com.markxailabs.markora.desktop

import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.importer.DecodeCheckResult
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.isRegularFile
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * C-02 / C-11 for the Mac host's platform. The graph cases inject a map-backed store, so they run on any JVM
 * (the ubuntu `build` job too); the decode cases need AudioToolbox and are macOS-only (T-19).
 */
class DesktopPlatformTest {
    private class MapStore : SecretStore {
        val values = ConcurrentHashMap<SecretKey, String>()
        val reads = ConcurrentHashMap.newKeySet<SecretKey>()
        override suspend fun get(key: SecretKey): SecretRead {
            reads += key
            return values[key]?.let { SecretRead.Present(Secret(it)) } ?: SecretRead.Missing
        }
        override suspend fun put(key: SecretKey, value: String) { values[key] = value }
        override suspend fun remove(key: SecretKey) { values.remove(key) }
    }

    private fun platform(dir: Path, store: SecretStore = MapStore()) =
        DesktopPlatform(dataDir = dir, secretStore = store, openUrl = { error("no browser in tests") })

    private fun <T> withGraph(dir: Path, store: MapStore, block: suspend (AppGraph) -> T): T {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            return runBlocking { block(AppGraph.create(platform(dir, store), scope)) }
        } finally {
            scope.cancel()
        }
    }

    /** C-14, D-19: the Mac host is a Mac; no client id → NotConfigured (row "Drive not configured"), an id → LoopbackDriveAuth. */
    @Test
    fun driveWiring() {
        val dir = Files.createTempDirectory("mac-drive")
        val none = DesktopPlatform(dataDir = dir, secretStore = MapStore(), openUrl = { error("no browser in tests") }, driveClientId = "", driveClientSecret = "")
        assertTrue(none.isMac)
        assertEquals(DriveAuthState.NotConfigured, none.driveAuth.state.value)
        val store = MapStore()
        val some = DesktopPlatform(dataDir = dir, secretStore = store, openUrl = { error("no browser in tests") }, driveClientId = "id.apps.googleusercontent.com", driveClientSecret = "x")
        assertIs<LoopbackDriveAuth>(some.driveAuth)
        assertEquals(DriveAuthState.Disconnected, some.driveAuth.state.value)
        runBlocking { some.driveAuth.restore() }
        assertTrue(SecretKey.DRIVE_GRANT in store.reads, "restore reads the Keychain entry DRIVE_GRANT only")
        assertEquals(DriveAuthState.Disconnected, some.driveAuth.state.value)
    }

    @Test
    fun graphStartsDisconnected() {
        val store = MapStore()
        val dir = Files.createTempDirectory("mac-platform")
        withGraph(dir, store) { g ->
            g.wake(WakeReason.APP_OPEN)
            assertEquals(PlaudAuthState.Disconnected, g.plaudAuth.state.value)
            assertTrue(g.library.rows.value.isEmpty())
            assertTrue(SecretKey.PLAUD_GRANT in store.reads, "wake must look for a grant") // and found none: no sync ran
            assertTrue(store.values.isEmpty(), "nothing was stored")
            assertEquals(false, g.platform.isPackagedMac) // the test JVM is not a jpackage launcher
        }
    }

    @Test
    fun filesStayInDataDir() {
        val real = ConsentMarker.dataDir()
        fun snapshot() = if (Files.isDirectory(real)) Files.list(real).use { it.count() } to Files.getLastModifiedTime(real) else null
        val before = snapshot()
        val parent = Files.createTempDirectory("mac-platform-root")
        val dir = Files.createDirectory(parent.resolve("data"))
        withGraph(dir, MapStore()) { g ->
            g.wake(WakeReason.APP_OPEN)
            assertEquals(dir, g.platform.dataDir)
            assertEquals(dir, g.platform.noBackupDir)
        }
        val made = Files.walk(parent).use { s -> s.filter { it.isRegularFile() }.toList() }
        assertTrue(made.any { it.fileName.toString() == "vault.db" }, "the graph opened its DB")
        assertTrue(made.all { it.startsWith(dir) }, "a file was created outside the data dir")
        assertEquals(before, snapshot(), "the real data dir changed")
    }

    /** The importer hands over a staging file named `.part` plus the sniffed ext (C-11); so do these cases. */
    private fun staged(bytes: ByteArray): Path = Files.createTempDirectory("staging").resolve("${Random.nextLong().toULong()}.part").also {
        Files.write(it, bytes)
    }

    @Test
    fun decodeCheckPositives() = runBlocking<Unit> {
        requireMacOs()
        val fixtures = Paths.get(System.getProperty("markora.fixtures"))
        // name → (sniffed ext, true length). ALAC and the two WAVs are 2 s to stay under C-15's 100 KB cap (ffprobe).
        val positives = mapOf(
            "aac.m4a" to ("m4a" to 5_000), "alac.m4a" to ("m4a" to 2_000), "cbr.mp3" to ("mp3" to 5_000),
            "vbr-id3.mp3" to ("mp3" to 5_000), "s16.wav" to ("wav" to 2_000), "f32.wav" to ("wav" to 2_000),
            "opus.ogg" to ("ogg" to 5_000), "opus.opus" to ("ogg" to 5_000), "vorbis.ogg" to ("ogg" to 5_000),
        )
        val check = platform(Files.createTempDirectory("mac-platform")).decodeCheck
        for ((name, want) in positives) {
            val (ext, lengthMs) = want
            val r = check.check(staged(Files.readAllBytes(fixtures.resolve(name))).toString(), ext)
            val ms = assertIs<DecodeCheckResult.Playable>(r, name).durationMs
            assertTrue(ms != null && kotlin.math.abs(ms - lengthMs) <= 150, "$name durationMs=$ms want=$lengthMs")
        }
    }

    @Test
    fun decodeCheckGarbage() = runBlocking<Unit> {
        requireMacOs()
        val check = platform(Files.createTempDirectory("mac-platform")).decodeCheck
        for (ext in listOf("m4a", "mp3", "wav", "ogg")) {
            val r = check.check(staged(Random(7).nextBytes(64 * 1024)).toString(), ext)
            assertIs<DecodeCheckResult.Unplayable>(r, ext)
        }
        assertIs<DecodeCheckResult.Unplayable>(check.check(staged(ByteArray(0)).toString(), "m4a"))
    }

    /** Runs [block] with a capturing AppLog sink and returns every captured line; the saved sink is restored. */
    private fun captureLog(block: () -> Unit): List<String> {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            block()
        } finally {
            AppLog.sink = saved
        }
        return lines
    }

    /** Runs the chooser once with injected lambdas; asserts the one value-free log line and no URL in any line. */
    private fun chooser(installed: Boolean, run: (List<String>) -> Int, expectLine: String): Pair<List<List<String>>, List<String>> {
        val runs = mutableListOf<List<String>>()
        val fallbacks = mutableListOf<String>()
        val lines = captureLog {
            openInChromeFirst(URL, { installed }, { runs += it; run(it) }, { fallbacks += it })
        }
        assertEquals(listOf(expectLine), lines.filter { it.startsWith("auth.browser") })
        assertTrue(lines.none { URL in it || "sentinel-5b2d9e" in it }, "the URL leaked into a log line: $lines")
        return runs to fallbacks
    }

    @Test
    fun chromeFirstOpensChrome() {
        val (runs, fallbacks) = chooser(true, { 0 }, "auth.browser opened=chrome")
        assertEquals(listOf(listOf("open", "-a", "Google Chrome", URL)), runs)
        assertTrue(fallbacks.isEmpty(), "the default browser must not open when Chrome did")
    }

    @Test
    fun chromeFirstAbsentUsesDefault() {
        val (runs, fallbacks) = chooser(false, { error("run must not be called") }, "auth.browser opened=default")
        assertTrue(runs.isEmpty(), "open must not run when Chrome is absent")
        assertEquals(listOf(URL), fallbacks)
    }

    @Test
    fun chromeFirstNonZeroExitUsesDefault() {
        val (_, fallbacks) = chooser(true, { 1 }, "auth.browser opened=default")
        assertEquals(listOf(URL), fallbacks)
    }

    @Test
    fun chromeFirstLaunchThrowsUsesDefault() {
        val (_, fallbacks) = chooser(true, { throw java.io.IOException("boom") }, "auth.browser opened=default")
        assertEquals(listOf(URL), fallbacks)
    }

    @Test
    fun chromeFirstDetectsBundle() {
        val root = Files.createTempDirectory("apps")
        assertFalse(chromeAppInstalled(listOf(root)))
        Files.createDirectory(root.resolve("Google Chrome.app"))
        assertTrue(chromeAppInstalled(listOf(root)))
    }

    @Test
    fun chromeFirstRunIsBounded() {
        assertEquals(0, runBounded(listOf("true"), 5_000))
        assertTrue(runBounded(listOf("false"), 5_000) != 0)
        val t0 = System.nanoTime()
        assertEquals(-1, runBounded(listOf("sleep", "30"), timeoutMs = 300))
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 10_000, "the bounded wait did not return in time")
    }

    private companion object {
        const val URL = "https://auth.invalid/authorize?x=sentinel-5b2d9e"
    }
}
