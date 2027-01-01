package com.markxailabs.markora.privacy

import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.ui.library.ImportNotice
import com.markxailabs.markora.vault.VaultState
import com.markxailabs.markora.transcribe.DeepgramAnswer
import com.markxailabs.markora.transcribe.DeepgramClient
import com.markxailabs.markora.transcribe.ListenResult
import com.markxailabs.markora.transcribe.UploadBody
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.transcript.EditResult
import com.markxailabs.markora.ui.transcript.TranscriptUi
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.Source
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.StaticPlaudAuth
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.jobs.JobKind
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.PlaudMcpClient
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.KeyTestClient
import com.markxailabs.markora.settings.KeyTestResult
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.statusKind
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import com.markxailabs.markora.ui.settings.AccountRow
import com.markxailabs.markora.ui.settings.AccountState
import com.markxailabs.markora.ui.settings.KeyStatus
import com.markxailabs.markora.ui.settings.ProviderKeyRow
import com.markxailabs.markora.ui.settings.SettingsUiState
import com.markxailabs.markora.vault.DownloadJob
import com.markxailabs.markora.vault.VaultStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * T-12 / D-28 / C-08: sentinel key, token, title and presigned-URL values planted through the fakes appear
 * in no AppLog line, no thrown exception's toString, no result/outcome/UI-state toString, and (URL, key)
 * not in the DB file bytes. Scope: the key test, 02-01's single happy sync + download path and (02-20)
 * [fullGraphSweep] over the whole assembled app; the S3 fault paths' log hygiene in depth is 02-04's
 * `DownloadJobTest.errorPathsLogNoUrl`.
 */
class PrivacyLogTest {
    private val logged = CopyOnWriteArrayList<String>()
    private val surfaces = CopyOnWriteArrayList<String>() // toString of every result, outcome, state and throwable
    private val savedSink = AppLog.sink

    @BeforeTest fun captureLogs() { AppLog.sink = { logged += it } }

    @AfterTest fun restoreLogs() { AppLog.sink = savedSink }

    private fun assertClean(what: String, lines: List<String>, sentinels: List<String> = ALL_SENTINELS) {
        for (s in sentinels) {
            val hits = lines.filter { s in it }
            assertEquals(emptyList(), hits, "$what carries $s")
        }
    }

    /** Runs [block], recording any throwable's toString as a surface before rethrowing it. */
    private fun <T> recorded(block: suspend () -> T): T = try {
        runBlocking { block() }
    } catch (t: Throwable) {
        surfaces += t.toString()
        generateSequence(t.cause) { it.cause }.forEach { surfaces += it.toString() }
        throw t
    }

    @Test
    fun keysNeverLogged() {
        val keys = ProviderKeys(InMemorySecretStore())
        val echo = """{"error":{"message":"invalid x-api-key $SENTINEL_KEY"},"key":"$SENTINEL_KEY"}"""
        val rows = mutableListOf<ProviderKeyRow>()
        for (p in Provider.entries) {
            surfaces += recorded { keys.save(p, "  $SENTINEL_KEY  ") }.toString()
            val presence = recorded { keys.last4(p) }
            surfaces += presence.toString()
            for (status in listOf(HttpStatusCode.OK, HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden)) {
                val tester = KeyTestClient(HttpClients(MockEngine { respond(echo, status) }))
                val result = recorded { tester.test(p, keys.read(p)!!) }
                surfaces += result.toString()
                rows += ProviderKeyRow(p, (presence as KeyPresence.Present).last4, KeyStatus(result.statusKind, 1L))
            }
            surfaces += recorded { keys.read(p) }.toString()
        }
        surfaces += SettingsUiState(AccountRow(AccountState.CONNECTED), rows, isMac = true, nowMs = 2L).toString()
        surfaces += Secret(SENTINEL_KEY).toString()

        assertEquals(Provider.entries.size * 3, logged.count { it.startsWith("KEY_TEST ") }, "one line per test")
        assertClean("a log line", logged)
        assertClean("a result/state toString", surfaces)
        assertTrue(surfaces.any { "c0de" in it }, "the last 4 is the only part of the key a surface shows")
    }

    /**
     * P3-CR-02 / P4-CR-02: a key with an invisible character that is already stored. The production engine refuses
     * the header while building the request (nothing is sent), with a message that holds the whole x-api-key value.
     */
    @Test
    fun storedKeyWithInvisibleCharacterNeverEscapes() {
        val store = InMemorySecretStore()
        val tester = KeyTestClient(HttpClients(OkHttp.create()))
        for (p in listOf(Provider.ANTHROPIC, Provider.DEEPGRAM)) { // Anthropic first: its message is the one with the key
            runBlocking { store.put(p.secretKey, SENTINEL_KEY + "\u200B") }
            val result = runCatching { recorded { tester.test(p, ProviderKeys(store).read(p)!!) } }
            assertClean("$p: a throwable's toString", surfaces)
            assertEquals(KeyTestResult.REJECTED, result.getOrNull(), "$p")
        }
        assertEquals(Provider.entries.size, logged.count { it.startsWith("KEY_TEST ") }, "one line per test")
        assertClean("a log line", logged)
    }

    private class World(val dir: Path, val outcome: SyncOutcome)

    /** 02-01's single happy path, every planted value a sentinel: bearer, title, presigned-URL signature. */
    private fun syncAndDownload(): World {
        val dir = createTempDirectory("privacy")
        val clock = TestClock()
        val bytes = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("opus.ogg"))
        val s3 = FakeS3().apply { put("/audio/f1.ogg", bytes) }
        val plaud = FakePlaud(bearer = SENTINEL_AT, s3Host = s3.host)
        plaud.recordings += FakePlaud.Rec("f1", SENTINEL_TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val http = HttpClients(net.engine)
        val source = PlaudMcpClient(http, StaticPlaudAuth(SENTINEL_AT))
        val db = openVaultDatabase(dir.resolve("vault.db"))
        try {
            val runner = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to DownloadJob(db, VaultStore(dir), source, http, clock)), clock)
            val outcome = recorded { SyncEngine(db, source, clock).syncOnce() }
            recorded { runner.runDue() }
            assertTrue(net.log.any { "X-Amz-Signature=SENTINEL" in "${it.path}?${it.query}" }, "the sentinel URL was really fetched")
            assertEquals(1, recorded { db.recordingDao().safeRecordingIds() }.size, "the download completed")
            return World(dir, outcome)
        } finally {
            db.close()
        }
    }

    @Test
    fun downloadPathsClean() {
        val w = syncAndDownload()
        assertEquals(SyncOutcome.OK, w.outcome)
        surfaces += w.outcome.toString()
        assertTrue(logged.isNotEmpty(), "the sync and download log something")
        assertClean("a log line", logged)
        assertClean("an outcome/throwable toString", surfaces)
    }

    /**
     * T-12 over the assembled app (02-20): the whole AppGraph on the JVM test platform — connect through the
     * browser, sync, a download whose first S3 GET is a 403, an import of a file named [SENTINEL_NAME], a key
     * save + test with [SENTINEL_KEY], disconnect — leaves no sentinel in a log line, a throwable's toString,
     * any controller state's toString, the DB bytes (bar the title, which is legitimate data), the prefs file
     * or any other file under the data dirs except vault audio.
     */
    @Test
    fun fullGraphSweep() {
        val clock = TestClock()
        val fixtures = Paths.get(System.getProperty("markora.fixtures"))
        val s3 = FakeS3().apply {
            put("/audio/f1.ogg", Files.readAllBytes(fixtures.resolve("opus.ogg")))
            expire403 = 1
        }
        val plaud = FakePlaud(bearer = null, s3Host = s3.host) // only tokens minted by the OAuth flow work
        plaud.recordings += FakePlaud.Rec("f1", SENTINEL_TITLE, 1_763_990_000_000L, 5_006L)
        val net = FakeNet(plaud, s3)
        val platform = JvmTestPlatform(net, bearer = "unused", nowMs = clock.now, grant = false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(platform, net.engine, scope, clock)
        val notices = CopyOnWriteArrayList<ImportNotice>()
        scope.launch { graph.library.importResults.collect { notices += it } }
        try {
            graph.settings.connectPlaud()
            eventually("connected") { graph.plaudAuth.state.value is PlaudAuthState.Connected }
            recorded { graph.wake(WakeReason.SYNC_NOW) }
            eventually("Plaud recording safe") { graph.library.rows.value.any { it.vaultState == VaultState.SAFE } }
            assertEquals(0, s3.expire403, "the 403 was served")
            assertTrue(net.log.any { "X-Amz-Signature=SENTINEL" in "${it.path}?${it.query}" }, "the sentinel URL was fetched")

            graph.library.import(listOf(ImportSource({ Files.newInputStream(fixtures.resolve("cbr.mp3")) }, SENTINEL_NAME)))
            eventually("import notice") { notices.isNotEmpty() }
            assertEquals(1, notices.single().imported)

            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            eventually("key tested") {
                graph.settings.state.value.keys.first { it.provider == Provider.DEEPGRAM }.status.atMs != null
            }

            graph.settings.disconnectPlaud()
            eventually("disconnected") { graph.plaudAuth.state.value == PlaudAuthState.Disconnected }
            assertEquals(1, net.log.count { it.path == "/revoke" })
            eventually("settings row") { graph.settings.state.value.plaud.state == AccountState.NOT_CONNECTED }

            val lib = graph.library
            surfaces += listOf(
                lib.rows.value, lib.alerts.value, lib.syncing.value, lib.lastSyncedAtMs.value, lib.selected.value,
                lib.empty.value, lib.plaudRegion.value, graph.settings.state.value, notices.toList(),
                lib.visible.value, lib.query.value, lib.folders.value,
            ).map { it.toString() }
            assertEquals(2, lib.rows.value.size, "the Plaud recording and the import")
        } finally {
            scope.cancel()
            kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }

        // The import's title is its sanitised name stem: legitimate in the DB, a file name anywhere else.
        val nameStem = SENTINEL_NAME.substringBeforeLast('.')
        val strict = ALL_SENTINELS + nameStem + "code_SENTINEL"
        assertTrue(logged.isNotEmpty(), "the run logs something")
        assertClean("a log line", logged, strict)
        assertClean("a throwable/state toString", surfaces, strict)

        val dbFiles = platform.dataDir.listDirectoryEntries("vault.db*")
        val dbBytes = dbFiles.joinToString("\n") { String(Files.readAllBytes(it), Charsets.ISO_8859_1) }
        assertTrue(SENTINEL_TITLE in dbBytes, "control: the scan reads real rows")
        assertClean("the DB bytes", listOf(dbBytes), strict - SENTINEL_TITLE - nameStem + "X-Amz-Signature")

        val prefs = platform.dataDir.resolve("prefs.properties")
        assertTrue(Files.exists(prefs), "control: prefs were written")
        val others = listOf(platform.dataDir, platform.noBackupDir).flatMap { root ->
            Files.walk(root).use { paths ->
                paths.filter { Files.isRegularFile(it) }
                    .filter { "/vault/audio/" !in it.toString().replace('\\', '/') && !it.fileName.toString().startsWith("vault.db") }
                    .toList()
            }
        }
        assertTrue(prefs in others)
        for (f in others) assertClean("data file ${root(platform, f)}", listOf(String(Files.readAllBytes(f), Charsets.ISO_8859_1)), strict)
    }

    /**
     * T-17, D-20 over the assembled app (03-23): what is said, who says it, what the user types and what Deepgram answers, in
     * English and in Hindi, through a day of transcribing. Every state is looked at as it changes, not only at the end.
     */
    @Test
    fun transcriptionSweep() {
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = SENTINEL_AT, s3Host = s3.host)
        val net = FakeNet(plaud, s3)
        val deepgram = FakeDeepgram()
        val engine = MockEngine { req ->
            when {
                req.url.host != "api.deepgram.com" -> net.engine.config.requestHandlers.single()(req)
                req.url.encodedPath == "/v1/projects" -> respond("{}") // the free test of a key
                else -> deepgram.engine.config.requestHandlers.single()(req)
            }
        }
        val platform = JvmTestPlatform(net, bearer = SENTINEL_AT, nowMs = clock.now)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val graph = AppGraph(object : PlatformServices by platform { override val isMac = true }, engine, scope, clock) // a Mac transcribes new ones from the start
        val lib = graph.library
        val transcript = graph.transcript
        val acts = transcript.actions
        val notices = CopyOnWriteArrayList<String>()
        val ids = CopyOnWriteArrayList<String>()
        val malformed = """{"results":"$SENTINEL_ANSWER $SENTINEL_ANSWER_HI","request_id":"$SENTINEL_REQUEST_ID"}""".encodeToByteArray()

        fun file(seed: Int) = FakeDeepgram.plaudLike(seed, bytes = 100_000) // two seconds
        fun id(seen: Set<String>) = lib.rows.value.first { it.id !in seen }.id
        /** The clock goes past every wait of a job, and the lane works off what is due. */
        fun later() { clock.now += 3_600_000; recorded { graph.wakeTranscribe() } }
        fun runs(recording: String) = runBlocking { graph.db.transcriptDao().observeRuns(recording).first() }
        fun lines() = (transcript.ui.value as? TranscriptUi.Loaded)?.lines.orEmpty()
        fun texts() = lines().joinToString(" ") { it.text }
        /** An import, which is transcribed by itself, and how that ended for it. */
        fun import(seed: Int, state: TranscriptState, vararg meets: Act): String {
            val seen = lib.rows.value.map { it.id }.toSet()
            deepgram.next(*meets)
            lib.import(listOf(ImportSource({ file(seed).inputStream() }, SENTINEL_NAME)))
            eventually("import $seed") { lib.rows.value.size > seen.size }
            val recording = id(seen).also { ids += it }
            lib.select(recording)
            eventually("import $seed is $state") { lib.rows.value.first { it.id == recording }.transcriptState == state }
            eventually("the card of import $seed") { transcript.card.value != null }
            return recording
        }

        val live = listOf(
            transcript.ui, transcript.card, acts.drafts, acts.naming, acts.find, acts.canUndo, transcript.currentLine,
            lib.rows, lib.visible, lib.alerts, lib.selected, lib.empty, graph.settings.state,
        )
        for (state in live) scope.launch { state.collect { surfaces += it.toString() } }
        scope.launch { lib.importResults.collect { surfaces += it.toString() } }
        scope.launch { acts.notices.collect { notices += it.message; surfaces += it.toString() } }
        try {
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            eventually("key tested") { graph.settings.state.value.keys.first { it.provider == Provider.DEEPGRAM }.status.atMs != null }
            clock.now += 1_000 // only what comes after the key goes by itself

            // By itself, the answer is lost, and it goes out once more.
            s3.put("/audio/f1.ogg", file(1))
            plaud.recordings += FakePlaud.Rec("f1", SENTINEL_TITLE, 1_763_990_000_000L, 2_000L)
            deepgram.next(Act.Drop, Act.Answer(body = spoken(SENTINEL_REQUEST_ID)))
            recorded { graph.wakeAndWait(WakeReason.SYNC_NOW) }
            val first = id(emptySet()).also { ids += it }
            lib.select(first)
            eventually("the lost answer") { deepgram.requests == 1 && logged.any { it.startsWith("stt.part") } }
            later()
            eventually("the text") { SENTINEL_TEXT in texts() && SENTINEL_TEXT_HI in texts() }
            assertEquals(2, deepgram.requests, "sent again, once")

            // An edit, one that is saved because the app is left, and one that is refused.
            acts.onEdit!!(lines()[0], null)
            eventually("the editor") { acts.drafts.value.isNotEmpty() }
            acts.onDraft(lines()[0].id, "Well $SENTINEL_EDIT $SENTINEL_TEXT", 3)
            acts.onSaveDraft()
            eventually("the edit") { SENTINEL_EDIT in texts() && acts.drafts.value.isEmpty() }
            acts.onEdit!!(lines()[1], null)
            eventually("the second editor") { acts.drafts.value.isNotEmpty() }
            acts.onDraft(lines()[1].id, "$SENTINEL_EDIT_HI $SENTINEL_TEXT_HI", 2)
            recorded { transcript.flushDraft() }
            eventually("the draft of an app that is left") { SENTINEL_EDIT_HI in texts() }
            for (text in listOf(SENTINEL_EDIT, SENTINEL_EDIT_HI)) {
                val refused = recorded { transcript.saveLine(-1, text) }
                surfaces += refused.toString()
                assertEquals(EditResult.Refused, refused)
            }

            // A draft that the database refuses is kept in a file of its own (03-44), and only until it is stored.
            val kept = listOf("drafts.properties", "drafts.copy.properties").map(platform.dataDir::resolve)
            transcript.stampWith { error("a full disk") }
            acts.onEdit!!(lines()[0], null)
            eventually("the third editor") { acts.drafts.value.isNotEmpty() }
            acts.onDraft(lines()[0].id, "Well $SENTINEL_EDIT $SENTINEL_TEXT again $SENTINEL_EDIT_HI", 3)
            recorded { transcript.flushDraft() }
            assertTrue(acts.drafts.value.values.single().failed, "control: it was refused")
            for (f in kept) for (text in listOf(SENTINEL_EDIT, SENTINEL_EDIT_HI)) assertTrue(text in Files.readString(f), "control: ${f.fileName} keeps it")
            surfaces += graph.prefs.keptDrafts().also { assertEquals(1, it.size) }.toString()
            for (f in Files.list(platform.dataDir).use { it.toList() }.filter { it.toString().endsWith(".properties") } - kept.toSet()) {
                assertClean("data file ${root(platform, f)}", listOf(Files.readString(f)))
            }
            transcript.stampWith(graph::nextHlc)
            recorded { transcript.flushDraft() }
            eventually("the third edit") { "again" in texts() && acts.drafts.value.isEmpty() }
            for (f in kept) assertClean("${root(platform, f)} after it was stored", listOf(Files.readString(f)))

            // Find and replace, and its undo.
            for ((query, by) in listOf(SENTINEL_TEXT to "$SENTINEL_EDIT two", SENTINEL_TEXT_HI to "$SENTINEL_EDIT_HI दो")) {
                acts.onFind!!()
                acts.onFindText(query)
                acts.onReplaceText(by)
                eventually("the count") { acts.find.value?.found?.let { it.query == query && it.matches.isNotEmpty() } == true }
                acts.onReplace(true)
                eventually("the replacing") { by in texts() && query !in texts() }
                eventually("its undo is there") { acts.canUndo.value }
                acts.onUndo(null)
                eventually("the undo") { query in texts() }
            }
            acts.onCloseFind()

            // Names, and a second run that takes the edits with it. Two seconds are too few to know a voice again, so its people are new.
            val speakers = (transcript.ui.value as TranscriptUi.Loaded).speakers.map { it.id }
            assertEquals(2, speakers.size)
            for ((speaker, name) in speakers zip listOf(SENTINEL_SPEAKER, SENTINEL_SPEAKER_HI)) {
                acts.onRenameSpeaker!!(speaker)
                eventually("the question for a name") { acts.naming.value?.id == speaker }
                surfaces += recorded { acts.onSaveName(speaker, name) }.toString()
                acts.onRenameSpeaker!!(speaker)
                eventually("the name in the question") { acts.naming.value?.name == name }
                acts.onEndNaming()
            }
            deepgram.next(Act.Answer(body = spoken(SENTINEL_REQUEST_ID_HI)))
            acts.onTranscribe!!(first, "hi")
            eventually("the second run") { runs(first).size == 2 && runs(first).all { it.completedAtMs != null } }
            eventually("the news of it") { notices.any { it.startsWith("Transcript updated") } }
            assertTrue(SENTINEL_EDIT in texts() && SENTINEL_EDIT_HI in texts(), "the edits came along")
            acts.onUndo(null) // the last act was an undo, so this brings the replacing back
            eventually("the undo after it") { "$SENTINEL_EDIT_HI दो" in texts() }

            // Refused audio, an answer that is none, and last a bad key, which holds all that comes after it.
            val said = """{"err_msg":"$SENTINEL_ANSWER $SENTINEL_ANSWER_HI","request_id":"$SENTINEL_REQUEST_ID"}""".encodeToByteArray()
            import(2, TranscriptState.FAILED, Act.Answer(400, said))
            import(3, TranscriptState.FAILED, Act.Answer(200, malformed))
            import(4, TranscriptState.ON_HOLD, Act.Answer(401, said))
            assertEquals(6, deepgram.requests)

            for (run in lib.rows.value.flatMap { runs(it.id) }) { ids += run.transcriptId; surfaces += run.toString() }
            runBlocking {
                surfaces += graph.db.transcriptDao().edits(first).also { assertTrue(it.isNotEmpty()) }.toString()
                surfaces += graph.db.transcriptDao().speakers(first).also { all -> assertTrue(all.map { it.name }.containsAll(listOf(SENTINEL_SPEAKER, SENTINEL_SPEAKER_HI))) }.toString()
            }
        } finally {
            scope.cancel()
            runBlocking { scope.coroutineContext[Job]?.join() } // a live query must not meet a closed database
            graph.db.close()
        }
        // Control: what the third import threw inside its job quotes the answer, so a log line with a message would have been caught.
        val thrown = assertFailsWith<IllegalArgumentException> { DeepgramAnswer.parse(malformed) }
        assertTrue(SENTINEL_ANSWER in "$thrown" && SENTINEL_ANSWER_HI in "$thrown", "$thrown")
        surfaces += platform.alerts

        val strict = ALL_SENTINELS + SENTINEL_NAME.substringBeforeLast('.')
        assertClean("a log line", logged, strict + ids)
        assertClean("a state, a result or a throwable", surfaces, strict)
        assertTrue(surfaces.size > 100 && ids.size == 9, "control: ${surfaces.size} surfaces, ${ids.size} recordings and runs")

        // What may be said is said.
        for ((tag, fields) in mapOf(
            "stt.client" to listOf("result=Http", "status=400", "status=401", "status=200", "bytes="),
            "stt.part" to listOf("part=1", "result=", "seconds=2", "bytes=", "wallMs="),
            "stt.lines" to listOf("parts=1", "lines=2", "words=", "speakers=2"),
            "transcript.edit" to listOf("act=", "outcome=Done", "outcome=Refused", "lines="),
        )) for (field in fields) assertTrue(logged.any { it.startsWith("$tag ") && field in it }, "$tag says $field: ${logged.filter { it.startsWith(tag) }}")

        // Beside the database, which is the place for it, no file holds any of it.
        val files = listOf(platform.dataDir, platform.noBackupDir).flatMap { root ->
            Files.walk(root).use { all -> all.filter { Files.isRegularFile(it) && !it.fileName.toString().startsWith("vault.db") }.toList() }
        }
        assertTrue(files.any { it.fileName.toString() == "prefs.properties" }, "control: files were written")
        for (f in files) assertClean("data file ${root(platform, f)}", listOf(String(Files.readAllBytes(f), Charsets.UTF_8)), strict)

        // Control: each of them would have been caught, in a log line as in a state.
        for (sentinel in strict + ids) {
            AppLog.event("planted", "field" to "before $sentinel after")
            assertFailsWith<AssertionError>("a log line with $sentinel") { assertClean("a log line", logged, listOf(sentinel)) }
            logged.removeAt(logged.lastIndex)
        }
    }

    /** What Deepgram heard in two seconds: two people, both languages. */
    private fun spoken(requestId: String) = """
        {"metadata":{"request_id":"$requestId","duration":2.0},"results":{"utterances":[
         {"words":[{"word":"well","punctuated_word":"Well","start":0.1,"end":0.3,"speaker":0},{"word":"x","punctuated_word":"$SENTINEL_TEXT","start":0.4,"end":0.8,"speaker":0}]},
         {"words":[{"word":"y","punctuated_word":"$SENTINEL_TEXT_HI","start":1.0,"end":1.4,"speaker":1},{"word":"yes","punctuated_word":"yes.","start":1.5,"end":1.8,"speaker":1}]}]}}
    """.trimIndent().encodeToByteArray()

    /** An answer that notes when somebody asks for what is in it. */
    private class Watched(text: String) : ByteReadChannel {
        private val inner = ByteReadChannel(text)
        @Volatile var read = false
            private set
        override val closedCause get() = inner.closedCause
        override val isClosedForRead get() = inner.isClosedForRead

        @InternalAPI
        override val readBuffer: Source get() = inner.readBuffer.also { read = true }
        override suspend fun awaitContent(min: Int): Boolean = inner.awaitContent(min).also { read = true }
        override fun cancel(cause: Throwable?) = inner.cancel(cause)
    }

    /** D-20, #c-06-http: a provider can echo the request or the key in an error, so nobody looks at what it says. */
    @Test
    fun providerErrorBodyNeverRead() {
        val keys = ProviderKeys(InMemorySecretStore().also { runBlocking { it.put(Provider.DEEPGRAM.secretKey, SENTINEL_KEY) } })
        val upload = UploadBody(3, ContentType.Audio.OGG) { byteArrayOf(1, 2, 3).inputStream() }
        fun ask(status: Int): Pair<ListenResult, Watched> {
            val body = Watched("""{"err_msg":"$SENTINEL_ANSWER $SENTINEL_ANSWER_HI $SENTINEL_KEY","request_id":"$SENTINEL_REQUEST_ID"}""")
            val client = DeepgramClient(HttpClients(MockEngine { respond(body, HttpStatusCode.fromValue(status)) }), keys)
            return recorded { client.listen("${SttParams.query("multi")}&$SENTINEL_PARAMS", "tag", upload) {} } to body
        }
        for (status in listOf(400, 401, 402, 403, 404, 408, 413, 422, 429, 500, 503, 504)) {
            val (result, body) = ask(status)
            surfaces += result.toString()
            assertEquals(ListenResult.Http(status, null), result)
            assertTrue(!body.read, "$status: the body was read")
            assertTrue(logged.any { it.startsWith("stt.client ") && "status=$status" in it }, "$status is in the log")
        }
        assertTrue(ask(200).second.read, "control: an answer is read")
        assertClean("a log line", logged)
        assertClean("a result or a throwable", surfaces)
    }

    private fun root(p: JvmTestPlatform, f: Path) = p.dataDir.relativize(f).toString().takeIf { f.startsWith(p.dataDir) } ?: "nobackup"

    private fun eventually(what: String, check: () -> Boolean) = runBlocking {
        withTimeoutOrNull(10_000) { while (!check()) delay(10) } ?: throw AssertionError("timed out waiting for: $what")
    }

    @Test
    fun dbHoldsNoUrlOrKey() {
        val w = syncAndDownload()
        runBlocking { ProviderKeys(InMemorySecretStore()).save(Provider.DEEPGRAM, SENTINEL_KEY) }
        val files = w.dir.listDirectoryEntries("vault.db*")
        assertTrue(files.isNotEmpty())
        val bytes = files.joinToString("\n") { String(Files.readAllBytes(it), Charsets.ISO_8859_1) }
        assertTrue(SENTINEL_TITLE in bytes, "control: the scan reads real rows (the title legitimately lives in the DB)")
        for (bad in listOf(SENTINEL_URL_SIG, "X-Amz-Signature", SENTINEL_KEY, SENTINEL_AT)) {
            assertTrue(bad !in bytes, "the DB file bytes carry $bad")
        }
    }
}
