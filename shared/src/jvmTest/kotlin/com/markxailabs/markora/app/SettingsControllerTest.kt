package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.transcribe.RequestResult
import com.markxailabs.markora.transcribe.TranscribeRequests
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.transcript.CardState
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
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

    /** The controller's first look at the store has read "no key" and not written it yet when a save is refused: the refusal stays. */
    @Test
    fun firstReadDoesNotHideARefusal() = world {
        val time = StandardTestDispatcher()
        val virtual = CoroutineScope(SupervisorJob() + time)
        val write = CompletableDeferred<Unit>()
        var read = false
        val slow = object : SecretStore by store {
            override suspend fun get(key: SecretKey): SecretRead = store.get(key).also {
                read = true
                write.await()
            }
        }
        store.refuse = true
        try {
            val settings = settingsOn(virtual, ProviderKeys(slow))
            time.scheduler.runCurrent()
            assertTrue(read, "control")
            settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            time.scheduler.runCurrent()
            write.complete(Unit)
            time.scheduler.runCurrent()
            assertEquals(KeyStatusKind.STORAGE_LOCKED, settings.deepgram())
        } finally {
            virtual.cancel()
        }
    }

    /** Whichever of the coroutines that the controller starts with begins last, and so after the refused save: the refusal stays. */
    @Test
    fun noOrderOfTheStartHidesARefusal() = world {
        store.refuse = true
        val wrong = mutableListOf<String>()
        var last = 0
        do {
            val time = StandardTestDispatcher()
            val held = mutableListOf<Runnable>()
            var building = true
            val virtual = CoroutineScope(
                SupervisorJob() + object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        if (building) held += block else time.dispatch(context, block)
                    }
                },
            )
            try {
                val settings = settingsOn(virtual, graph.providerKeys)
                building = false
                assertTrue(held.size > 1, "control")
                val late = held.removeAt(last)
                held.forEach { time.dispatch(EmptyCoroutineContext, it) }
                settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
                time.scheduler.runCurrent()
                time.dispatch(EmptyCoroutineContext, late)
                time.scheduler.runCurrent()
                if (settings.deepgram() != KeyStatusKind.STORAGE_LOCKED) wrong += "number $last begins last: ${settings.deepgram()}"
            } finally {
                virtual.cancel()
            }
        } while (++last <= held.size)
        assertEquals(emptyList<String>(), wrong)
    }

    /**
     * ED-WR-02: a full disk refuses the user's no to sending. It holds in this run, and is on the disk by itself once there is room.
     * So is everything else that was refused: the old time would make recordings new ones, and the old folder would be watched.
     */
    @Test
    fun aRefusedNoIsStoredByItself() = world {
        val dir = Files.createTempDirectory("markora-prefs")
        val files = listOf("prefs.properties", "prefs.copy.properties").map { dir.resolve(it).toFile() }
        LocalPrefs(dir).apply {
            transcribeNew = true
            switchOnSinceMs = 1_764_000_000_000
            watchedFolder = Paths.get("/Volumes/Recorder/Old")
        }
        fun restarted() = LocalPrefs(dir).let { listOf(it.transcribesNew(isMac = true), it.switchOnSinceMs, it.watchedFolder?.fileName?.toString()) }
        val before = listOf<Any?>(true, 1_764_000_000_000, "Old")
        val prefs = LocalPrefs(dir)
        val time = StandardTestDispatcher()
        val virtual = CoroutineScope(SupervisorJob() + time)
        try {
            val settings = SettingsController(
                graph.providerKeys, graph.keyTester, graph.plaudOAuth, graph.plaudAuth, graph.library, graph.platform.alertNotifier,
                virtual, graph.clock, isMac = true, prefs = prefs, folderChooser = { Paths.get("/Volumes/Recorder/New") },
                judge = { if (!prefs.transcribesNew(isMac = true)) prefs.switchOnSinceMs = null },
            )
            time.scheduler.runCurrent()
            assertTrue(files.all { it.setWritable(false) })
            settings.setTranscribeNew(false)
            settings.chooseWatchedFolder()
            time.scheduler.advanceTimeBy(10 * 60_000)
            assertEquals(false, settings.state.value.transcribesNew, "it holds in this run")
            assertEquals(before, restarted(), "control: nothing could be written")

            assertTrue(files.all { it.setWritable(true) })
            time.scheduler.advanceTimeBy(60_000)
            assertEquals(listOf<Any?>(false, null, "New"), restarted(), "a minute after there is room again")
        } finally {
            virtual.cancel()
        }
    }

    private fun World.settingsOn(scope: CoroutineScope, keys: ProviderKeys) =
        SettingsController(keys, graph.keyTester, graph.plaudOAuth, graph.plaudAuth, graph.library, graph.platform.alertNotifier, scope, graph.clock)

    private fun SettingsController.deepgram() = state.value.keys.first { it.provider == Provider.DEEPGRAM }.status.kind

    /** An app as on the Mac without a key, whose providers answer a key's free test with [keyTest] and a recording as [FakeDeepgram] does. */
    private class Keys {
        val clock = TestClock()
        val deepgram = FakeDeepgram()

        /** Null: there is no connection. */
        @Volatile var keyTest: HttpStatusCode? = HttpStatusCode.OK

        /** One key whose free test is answered with this instead, and only once it is there. */
        @Volatile var late: Pair<String, CompletableDeferred<HttpStatusCode>>? = null
        private val s3 = FakeS3()
        private val net = FakeNet(FakePlaud(s3Host = s3.host), s3)
        private val platform = object : PlatformServices by JvmTestPlatform(net, "unused", clock.now, grant = false) {
            override val isMac = true
        }
        private val engine = MockEngine { req ->
            if (req.url.encodedPath == "/v1/listen") deepgram.engine.config.requestHandlers.single()(req)
            else respond("{}", late?.takeIf { (key, _) -> req.headers[HttpHeaders.Authorization] == "Token $key" }?.second?.await() ?: keyTest ?: throw IOException("no connection"))
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, engine, scope, clock)
        private var seed = 0

        suspend fun import(): String {
            val ogg = FakeDeepgram.plaudLike(++seed, bytes = 100_000)
            return assertIs<ImportOutcome.Imported>(graph.importer.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture"))).outcomes.single()).recordingId
        }

        /** A run that the user asked for while there was no key. */
        suspend fun held(): String {
            val run = assertIs<RequestResult.Queued>(graph.transcripts.request(import(), "multi")).transcriptId
            graph.wakeTranscribe()
            eventually("it is held") { job(run) == "BLOCKED" to "AUTH" }
            return run
        }

        suspend fun job(run: String) = graph.db.jobDao().byDedupe(JobKind.TRANSCRIBE.name, run)!!.let { it.state to it.errorKind }

        suspend fun awaitStatus(p: Provider, kind: KeyStatusKind) =
            eventually("$p is $kind") { graph.settings.state.value.keys.first { it.provider == p }.status.kind == kind }

        suspend fun eventually(what: String, check: suspend () -> Boolean) {
            withTimeoutOrNull(5_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
        }
    }

    private fun keys(check: suspend Keys.() -> Unit) = runBlocking(Dispatchers.Default) {
        val w = Keys()
        try {
            w.check()
        } finally {
            w.scope.coroutineContext[Job]!!.cancelAndJoin()
            w.graph.db.close()
        }
    }

    /** D-06: a hold for the key ends when a key is saved or tested, and only a key that Deepgram takes ends it. */
    @Test
    fun savedKeyStartsHeldRuns() {
        for (good in listOf(HttpStatusCode.OK to KeyStatusKind.WORKS, HttpStatusCode.Forbidden to KeyStatusKind.LIMITED)) keys {
            val run = held()
            keyTest = HttpStatusCode.Unauthorized
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            awaitStatus(Provider.DEEPGRAM, KeyStatusKind.REJECTED)
            graph.wakeTranscribe()
            assertEquals(("BLOCKED" to "AUTH") to 0, job(run) to deepgram.requests, "a refused key starts nothing")

            keyTest = good.first
            graph.settings.testKey(Provider.DEEPGRAM)
            awaitStatus(Provider.DEEPGRAM, good.second)
            eventually("the test of a stored key starts it") { job(run).first == "DONE" }
            assertEquals(1, deepgram.requests)
        }
        keys {
            val run = held()
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            eventually("the saved key starts it") { job(run).first == "DONE" }
            assertEquals(1, deepgram.requests)
        }
    }

    /** MO-WR-03, D-06: a hold for the key ends when one is saved, also when its free test could not say whether it works. */
    @Test
    fun aSavedKeyThatCouldNotBeTestedStartsHeldRuns() {
        for (answer in listOf(null, HttpStatusCode.TooManyRequests, HttpStatusCode.ServiceUnavailable)) keys {
            val run = held()
            keyTest = answer
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            awaitStatus(Provider.DEEPGRAM, KeyStatusKind.UNREACHABLE)
            eventually("$answer: the saved key starts it, not ${job(run)}") { job(run).first == "DONE" }
            assertEquals(1, deepgram.requests)
        }
    }

    /** What Deepgram refused with the stored key is not sent again with it before a test says that it works. */
    @Test
    fun aTestWithoutAnAnswerFreesNothing() = keys {
        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.WORKS)
        deepgram.next(FakeDeepgram.Act.Answer(401))
        val run = assertIs<RequestResult.Queued>(graph.transcripts.request(import(), "multi")).transcriptId
        eventually("it is held") { job(run) == "BLOCKED" to "AUTH" }
        keyTest = null
        graph.settings.testKey(Provider.DEEPGRAM)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.UNREACHABLE)
        graph.wakeTranscribe()
        assertEquals(("BLOCKED" to "AUTH") to 1, job(run) to deepgram.requests)
    }

    /** MO-WR-03: the 401 of an upload that began with the old key comes after the new one was tested. It is no word about that one. */
    @Test
    fun aRefusalOfTheOldKeyHoldsNothing() = keys {
        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.WORKS)
        val answer = CompletableDeferred<Unit>()
        deepgram.next(FakeDeepgram.Act.Answer(401) { answer.await() })
        val run = assertIs<RequestResult.Queued>(graph.transcripts.request(import(), "multi")).transcriptId
        eventually("the whole upload is out") { deepgram.requests == 1 }
        graph.settings.saveKey(Provider.DEEPGRAM, other)
        eventually("the new key works") {
            graph.settings.state.value.keys.first { it.provider == Provider.DEEPGRAM }.let { it.last4 == other.takeLast(4) && it.status.kind == KeyStatusKind.WORKS }
        }
        answer.complete(Unit)
        eventually("the pass is over") { job(run).first != "RUNNING" }
        assertEquals("QUEUED" to "NETWORK", job(run), "it is not held")
        clock.now += 30_000
        graph.wakeTranscribe()
        eventually("it went out with the new key") { job(run).first == "DONE" }
        assertEquals(2, deepgram.requests)
    }

    private val other = SENTINEL_KEY.reversed()

    private suspend fun SettingsController.stays(kind: KeyStatusKind) = repeat(40) {
        assertEquals(kind, deepgram())
        delay(10)
    }

    /** ED-WR-04: a key test speaks only about the key that is stored now. Here it is removed before the answer. */
    @Test
    fun aTestOfARemovedKeySaysNothing() = keys {
        val answer = CompletableDeferred<HttpStatusCode>()
        late = SENTINEL_KEY to answer
        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.TESTING)
        graph.settings.removeKey(Provider.DEEPGRAM)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.NO_KEY)
        answer.complete(HttpStatusCode.OK)
        graph.settings.stays(KeyStatusKind.NO_KEY)
    }

    /** Here another one is stored before the answer: its own verdict stays, and the old key's yes frees nothing that is held. */
    @Test
    fun aTestOfAReplacedKeySaysNothing() {
        for ((first, second, shown) in listOf(
            Triple(HttpStatusCode.OK, HttpStatusCode.Unauthorized, KeyStatusKind.REJECTED),
            Triple(HttpStatusCode.Unauthorized, HttpStatusCode.OK, KeyStatusKind.WORKS),
        )) keys {
            val run = if (shown == KeyStatusKind.REJECTED) held() else null
            val answer = CompletableDeferred<HttpStatusCode>()
            late = SENTINEL_KEY to answer
            keyTest = second
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            awaitStatus(Provider.DEEPGRAM, KeyStatusKind.TESTING)
            graph.settings.saveKey(Provider.DEEPGRAM, other)
            awaitStatus(Provider.DEEPGRAM, shown)
            answer.complete(first)
            graph.settings.stays(shown)
            if (run != null) assertEquals(("BLOCKED" to "AUTH") to 0, job(run) to deepgram.requests, "nothing goes out with the refused one")
        }
    }

    /** Here it is replaced between the test's look at the key and its first word on the row, which must not stay "Testing…" either. */
    @Test
    fun aKeyReplacedAsItsTestBeginsHasItsOwnVerdict() = keys {
        val store = graph.platform.secretStore
        val next = AtomicReference<CompletableDeferred<Unit>?>(null)
        val slow = object : SecretStore by store {
            override suspend fun get(key: SecretKey): SecretRead = store.get(key).also { next.getAndSet(null)?.await() }
        }
        val settings = SettingsController(
            ProviderKeys(slow), graph.keyTester, graph.plaudOAuth, graph.plaudAuth, graph.library, graph.platform.alertNotifier, scope, graph.clock,
        )
        settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        eventually("control: it works") { settings.deepgram() == KeyStatusKind.WORKS }
        late = SENTINEL_KEY to CompletableDeferred(HttpStatusCode.OK)
        keyTest = HttpStatusCode.Unauthorized
        val read = CompletableDeferred<Unit>()
        next.set(read)
        settings.testKey(Provider.DEEPGRAM)
        eventually("the test has read the key") { next.get() == null }
        settings.saveKey(Provider.DEEPGRAM, other)
        delay(200) // long enough for the new key's own test, if nothing makes it wait
        read.complete(Unit)
        delay(200)
        eventually("the new key's verdict, not ${settings.deepgram()}") { settings.deepgram() == KeyStatusKind.REJECTED }
        settings.stays(KeyStatusKind.REJECTED)
    }

    @Test
    fun otherProvidersDoNothing() = keys {
        val run = held()
        graph.settings.saveKey(Provider.ANTHROPIC, SENTINEL_KEY)
        awaitStatus(Provider.ANTHROPIC, KeyStatusKind.WORKS)
        graph.settings.testKey(Provider.ANTHROPIC)
        graph.wakeTranscribe()
        assertEquals(("BLOCKED" to "AUTH") to 0, job(run) to deepgram.requests)
        assertEquals(null, graph.prefs.keySinceMs, "it is no key of Deepgram's")

        // Nor does it speak for a Deepgram key that is stored and was refused: with one there, a lifted hold would be a request.
        keyTest = HttpStatusCode.Unauthorized
        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        graph.settings.testKey(Provider.ANTHROPIC)
        for (p in listOf(Provider.DEEPGRAM, Provider.ANTHROPIC)) awaitStatus(p, KeyStatusKind.REJECTED)
        keyTest = HttpStatusCode.OK
        graph.settings.testKey(Provider.ANTHROPIC)
        awaitStatus(Provider.ANTHROPIC, KeyStatusKind.WORKS)
        graph.wakeTranscribe()
        assertEquals(("BLOCKED" to "AUTH") to 0, job(run) to deepgram.requests)
    }

    /** The switch says what begins by itself. What is on its way goes on, and what is there stays. */
    @Test
    fun switchOffKeepsRuns() = keys {
        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.WORKS)
        val done = import()
        val finished = assertIs<RequestResult.Queued>(graph.transcripts.request(done, "multi")).transcriptId
        eventually("the first transcript") { job(finished).first == "DONE" }
        val waiting = assertIs<RequestResult.Queued>(TranscribeRequests(graph.db, graph.clock, graph.prefs.deviceId).request(import(), "multi")).transcriptId

        graph.settings.actions.onTranscribeNew(false)
        eventually("the switch is off") { !graph.settings.state.value.transcribesNew && graph.prefs.switchOnSinceMs == null }
        assertEquals("QUEUED" to null, job(waiting))
        assertEquals(finished, graph.db.transcriptDao().currentRun(done)?.id, "the transcript is there")
        graph.wakeTranscribe()
        eventually("the one that waited") { job(waiting).first == "DONE" }
        assertEquals(2, deepgram.requests)
    }

    /** The card of an open recording speaks of this device's switch, and turns with it while it is open. */
    @Test
    fun theCardFollowsTheSwitch() = keys {
        graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
        awaitStatus(Provider.DEEPGRAM, KeyStatusKind.WORKS)
        graph.db.recordingDao().insertIgnore(
            graph.db.recordingDao().getById(import())!!.copy(id = "p", sourceKind = "PLAUD", sourceKey = "p"),
        )
        graph.transcript.open("p")
        suspend fun card(what: String, check: (CardState?) -> Boolean) = eventually("$what, not ${graph.transcript.card.value}") { check(graph.transcript.card.value?.state) }
        card("on, as at first on a Mac") { it is CardState.NotTranscribed }
        graph.settings.actions.onTranscribeNew(false)
        card("off") { it is CardState.NotHere }
        graph.settings.actions.onTranscribeNew(true)
        card("on") { it is CardState.NotTranscribed }
        assertEquals(true, LocalPrefs(graph.platform.dataDir).transcribeNew, "and it is kept")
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
