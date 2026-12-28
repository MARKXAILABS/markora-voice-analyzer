package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.fakes.FakeAuthBrowser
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
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Settings key acts (C-13, D-26, D-27) over a secret store that can lock or refuse a write. */
class SettingsControllerTest {
    /** [refuse]: writes and removes throw, as a Keychain or Keystore that denies them does. [locked]: reads answer Unavailable. */
    private class RefusingStore(private val inner: SecretStore) : SecretStore {
        @Volatile var refuse = false
        @Volatile var locked = false
        override suspend fun get(key: SecretKey): SecretRead = if (locked) SecretRead.Unavailable else inner.get(key)
        override suspend fun put(key: SecretKey, value: String) = if (refuse) throw IOException("refused $value") else inner.put(key, value)
        override suspend fun remove(key: SecretKey) = if (refuse) throw IOException("refused") else inner.remove(key)
    }

    private class World {
        private val clock = TestClock()
        private val s3 = FakeS3()
        private val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        private val base = JvmTestPlatform(net, "unused", clock.now, grant = false)
        val store = RefusingStore(base.secretStore)
        private val platform = object : PlatformServices by base {
            override val secretStore = store
        }

        /** What left a launch uncaught: on Android each of these is a crash. */
        val escaped = CopyOnWriteArrayList<Throwable>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> escaped += e })
        val graph = AppGraph(platform, net.engine, scope, clock)
        fun row(): ProviderKeyRow = graph.settings.state.value.keys.first { it.provider == Provider.DEEPGRAM }
    }

    private fun world(block: World.() -> Unit) {
        val w = World()
        try {
            w.block()
        } finally {
            w.scope.cancel()
            kotlinx.coroutines.runBlocking { w.scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            w.graph.db.close()
        }
    }

    private fun eventually(what: String, check: () -> Boolean) = runBlocking {
        withTimeoutOrNull(5_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
    }

    /** P3-WR-09: a key the store refuses to save or remove shows on its row; nothing escapes and the key is never logged. */
    @Test
    fun refusedSaveAndRemoveShowOnTheRow() = world {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            store.refuse = true
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            eventually("the refused save shows") { row().status.kind == KeyStatusKind.STORAGE_LOCKED }
            assertEquals(null, row().last4, "no key was stored")

            store.refuse = false
            runBlocking { store.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY) }
            store.refuse = true
            graph.settings.testKey(Provider.DEEPGRAM) // the stored key is read, so the row leaves "locked"
            eventually("control: the row moved on") { row().status.kind !in setOf(KeyStatusKind.STORAGE_LOCKED, KeyStatusKind.TESTING) }
            graph.settings.removeKey(Provider.DEEPGRAM)
            eventually("the refused remove shows") { row().status.kind == KeyStatusKind.STORAGE_LOCKED }
            assertTrue(runBlocking { store.get(SecretKey.DEEPGRAM_KEY) } is SecretRead.Present)

            assertEquals(emptyList<Throwable>(), escaped)
            assertTrue(lines.none { SENTINEL_KEY in it }, "the key reached the log")
        } finally {
            AppLog.sink = saved
        }
    }

    /**
     * A locked row has no buttons (UI-SPEC), so it must not stay locked: it is read again 30 s after a refused write
     * whose store still answers reads, and as soon as a store that was locked answers anyone (here a wake).
     */
    @Test
    fun aLockedRowComesBack() = world {
        val time = StandardTestDispatcher()
        val virtual = CoroutineScope(SupervisorJob() + time)
        val unavailable = MutableStateFlow(false)
        val settings = SettingsController(
            graph.providerKeys, graph.keyTester, graph.plaudOAuth, graph.plaudAuth, graph.library, graph.platform.alertNotifier,
            virtual, graph.clock, secretsUnavailable = unavailable,
        )
        fun kind() = settings.state.value.keys.first { it.provider == Provider.DEEPGRAM }.status.kind
        try {
            time.scheduler.runCurrent()
            assertEquals(KeyStatusKind.NO_KEY, kind(), "control")
            store.refuse = true
            settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            time.scheduler.advanceTimeBy(29_000)
            assertEquals(KeyStatusKind.STORAGE_LOCKED, kind())
            time.scheduler.advanceTimeBy(2_000)
            assertEquals(KeyStatusKind.NO_KEY, kind(), "\"Add key\" is offered again")

            store.locked = true
            unavailable.value = true
            settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            time.scheduler.advanceTimeBy(60_000)
            assertEquals(KeyStatusKind.STORAGE_LOCKED, kind(), "still locked")
            store.locked = false
            unavailable.value = false
            time.scheduler.runCurrent()
            assertEquals(KeyStatusKind.NO_KEY, kind())
        } finally {
            virtual.cancel()
        }
    }

    /** 02-VERIFICATION gap 2: a picked Drive file that is refused, and one that could not be fetched yet, reach Settings. */
    @Test
    fun driveFilesNotImportedAreCounted() {
        val clock = TestClock()
        val s3 = FakeS3()
        val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        val auth = LoopbackDriveAuth(
            FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { net.drive.approve(it) },
            InMemorySecretStore(), HttpClients(net.engine), net.drive.clientId, net.drive.clientSecret, clock,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(JvmTestPlatform(net, "unused", clock.now, grant = false, driveAuth = auth), net.engine, scope, clock)
        fun counts() = graph.settings.state.value.let { it.driveRefused to it.driveWaiting }
        try {
            runBlocking { auth.connect() }
            assertEquals(0 to 0, counts(), "control: nothing picked yet")
            net.drive.addFile("doc1", "Notes", listOf("anywhere"), ByteArray(0), "application/vnd.google-apps.document")
            net.drive.pickedIds = listOf("doc1", "gone1") // gone1: Drive does not answer for it, so it waits
            graph.settings.importFromDrive()
            eventually("control: the ledger settled") {
                runBlocking { listOf("doc1", "gone1").map { graph.db.driveInboxDao().byId(it)?.state } } == listOf("REJECTED", "NEEDS_ATTENTION")
            }
            eventually("Settings carries one refused and one waiting") { counts() == 1 to 1 }
        } finally {
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
            graph.db.close()
        }
    }
}
