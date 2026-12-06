package com.markxailabs.markora.plaud

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.FolderEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.StaticPlaudAuth
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.ALL_SENTINELS
import com.markxailabs.markora.privacy.SENTINEL_AT
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.privacy.SENTINEL_NAME
import com.markxailabs.markora.privacy.SENTINEL_TITLE
import com.markxailabs.markora.privacy.SENTINEL_URL_SIG
import com.markxailabs.markora.sync.SyncEngine
import com.markxailabs.markora.sync.SyncOutcome
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.lang.reflect.Modifier
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The hand-written MCP client against FakePlaud (D-03, C-06, T-02-10-2/3): SSE and JSON replies, session and
 * protocol headers, every kind of API drift as ApiChanged (never "0 recordings"), the 16 MiB cap, tool errors, the
 * read-only tool enum, and the Plaud folder mirror (D-23, C-07).
 */
class PlaudMcpClientTest {
    private inner class World {
        val dir = createTempDirectory("mcp")
        val clock = TestClock()
        val s3 = FakeS3()
        val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        val net = FakeNet(plaud, s3)
        val client = PlaudMcpClient(HttpClients(net.engine), StaticPlaudAuth(TOKEN))
        val db: VaultDatabase = openVaultDatabase(dir.resolve("vault.db"))
        val sync = SyncEngine(db, client, clock)
        val accountId = Ids.fromNaturalKey("plaud-account:u1")

        fun recs(vararg ids: String) = ids.map { FakePlaud.Rec(it, "$SENTINEL_TITLE $it", 1_763_000_000_000L, 4_000L, downloadAvailable = false) }

        fun id(fileId: String) = Ids.fromNaturalKey("plaud:u1/$fileId")

        fun mcp() = net.log.filter { it.host == FakePlaud.HOST && it.path == "/mcp" }

        fun header(r: FakeNet.Request, name: String) = r.headers.entries.firstOrNull { it.key.equals(name, true) }?.value?.singleOrNull()

        suspend fun recordingCount() = db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM recording") { it.step(); it.getLong(0) } }
    }

    private fun world(block: suspend World.() -> Unit) = runBlocking {
        val w = World()
        try {
            w.block()
        } finally {
            w.db.close()
        }
    }

    /** D-03: initialize and tools/call answered as SSE (comment line, a notification first, multi-line data) parse. */
    @Test
    fun sseReply() = world {
        plaud.sse = true
        plaud.recordings += recs("f1", "f2")
        assertEquals("u1", client.account().externalUserId)
        val page = client.listPage(null)
        assertEquals(listOf("f1", "f2"), page.items.map { it.fileId })
        assertNull(page.nextCursor)
        assertTrue(mcp().size >= 4)
        assertEquals(SyncOutcome.OK, sync.syncOnce(), "a whole sync over SSE")
        assertEquals(2L, recordingCount())
    }

    /** C-06: the Mcp-Session-Id from initialize is sent on every later call, and only after initialize. */
    @Test
    fun sessionIdEchoed() = world {
        plaud.recordings += recs("f1")
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        val calls = mcp()
        assertTrue(calls.first().body.contains("\"initialize\""))
        assertNull(header(calls.first(), "Mcp-Session-Id"), "initialize must not carry a session")
        for (r in calls.drop(1)) assertEquals("sess-7f1c", header(r, "Mcp-Session-Id"), r.body.take(60))
    }

    /** C-06: MCP-Protocol-Version is sent on every call after initialize (the version the server answered). */
    @Test
    fun protocolHeader() = world {
        plaud.recordings += recs("f1")
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        val calls = mcp()
        assertNull(header(calls.first(), "MCP-Protocol-Version"))
        for (r in calls.drop(1)) assertEquals(PlaudConstants.MCP_PROTOCOL, header(r, "MCP-Protocol-Version"))
        for (r in calls) assertEquals("application/json, text/event-stream", header(r, "Accept"))
    }

    /** D-03: a schema_version major jump is ApiChanged; through sync it is a visible API_CHANGED, never "0 recordings". */
    @Test
    fun schemaJump() = world {
        plaud.recordings += recs("f1")
        plaud.schemaVersion = "2.0"
        client.account()
        val e = assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }
        assertEquals("schema_version", e.code)
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind)
        assertEquals(0L, recordingCount())
        plaud.schemaVersion = "1.4"
        assertEquals(SyncOutcome.OK, sync.syncOnce(), "a minor bump is understood")
    }

    /** D-03, T-02-10-2: an item without file_id is ApiChanged and writes zero rows (the whole page is refused). */
    @Test
    fun missingField() = world {
        plaud.recordings += recs("f1", "f2")
        plaud.dropItemField = "file_id"
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        assertEquals(0L, recordingCount())
        assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind)
        plaud.dropItemField = "created_at_ms"
        client.account()
        assertEquals("missing:created_at_ms", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
        plaud.dropItemField = "duration_ms" // optional: still fine
        assertEquals(2, client.listPage(null).items.size)
    }

    /** T-02-10-3: a 17 MiB reply is ApiChanged; streamed, the client stops near the cap; declared, it reads nothing. */
    @Test
    fun oversized() = world {
        client.account()
        // Streamed (no Content-Length): 64 MiB, because the engine's channels buffer a few MiB ahead of the reader
        // (measured ~3.5 MiB), so a stream only slightly over the cap would finish whether or not the client stops.
        // A bounded client stops the producer near cap + buffers; an unbounded one drains all 64 MiB.
        plaud.oversizeBytes = 64 * 1024 * 1024
        assertEquals("reply-too-large", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
        val produced = plaud.oversizeWritten.get()
        assertTrue(produced < PlaudConstants.JSON_CAP_BYTES + 8L * 1024 * 1024, "the client kept reading past the cap: $produced bytes")
        plaud.oversizeBytes = 17 * 1024 * 1024
        plaud.oversizeDeclared = true
        assertEquals("reply-too-large", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
        plaud.oversizeBytes = null
        plaud.recordings += recs("f1")
        assertEquals(1, client.listPage(null).items.size, "the client still works after refusing a reply")
    }

    /** C-06: isError + RATE_LIMITED → RateLimited (not an API change). */
    @Test
    fun toolErrorRateLimited() = world {
        client.account()
        plaud.listToolError = "RATE_LIMITED"
        assertFailsWith<PlaudError.RateLimited> { client.listPage(null) }
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        assertEquals("RATE_LIMITED", db.syncStateDao().get(accountId)?.lastErrorKind)
    }

    /** C-06: any other tool error → ApiChanged carrying the code word only (never the raw message). */
    @Test
    fun toolErrorOther() = world {
        client.account()
        plaud.listToolError = "BAD_REQUEST"
        val e = assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }
        assertEquals("tool-error-BAD_REQUEST", e.code)
        assertTrue(FakePlaud.SENTINEL_KEY !in e.toString(), "the raw tool message reached the exception")
        plaud.listToolError = "lower case & <junk>"
        assertEquals("tool-error-unknown", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
    }

    /**
     * WINDOWS #35 (02-11 Mac run): an API_CHANGED sync names WHICH check failed (the code word) and logs the reply's
     * SHAPE (field names + value types) so live drift can be replayed; never a value, title, id or URL (C-08).
     */
    @Test
    fun apiChangedLogsReasonAndShape() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.recordings += recs("f1", "f2")
            plaud.dropItemField = "created_at_ms"
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertTrue(lines.any { it == "sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=missing:created_at_ms" }, lines.joinToString("\n"))
            val shape = lines.singleOrNull { it.startsWith("FACT PLAUD list_recordings shape: ") }
            assertNotNull(shape, lines.joinToString("\n"))
            assertTrue("recordings:[2x{" in shape && "file_id:str" in shape && "duration_ms:int" in shape && "schema_version:str" in shape, shape)
            assertTrue("created_at_ms" !in shape, shape)

            lines.clear()
            plaud.dropItemField = null
            plaud.listToolError = "BAD_REQUEST"
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertTrue(lines.any { it.endsWith("error=API_CHANGED page=1 reason=tool-error-BAD_REQUEST") }, lines.joinToString("\n"))
            assertNotNull(lines.singleOrNull { it.startsWith("FACT PLAUD list_recordings shape: ") && "error:{code:str,message:str}" in it }, lines.joinToString("\n"))

            for (l in lines) {
                for (secret in listOf(SENTINEL_TITLE, FakePlaud.SENTINEL_KEY, "BAD_REQUEST upstream", "https://", TOKEN)) {
                    assertTrue(secret !in l, "a value reached the log: $l")
                }
            }
        } finally {
            AppLog.sink = previous
        }
    }

    /**
     * WINDOWS #35 fixture replay (debug plaud-list-tool-error): the live list_recordings refusal was
     * `{content:[1x{text,type}],isError:true}` with NO structuredContent (the MCP SDK's generic tool-error path).
     * The reason word says "no code" (`unknown` stays for a malformed code), the kind stays API_CHANGED, the shape
     * names `isError`, and the reply's text is logged on ONE line, redacted and cut to 200 chars: no e-mail, URL,
     * 4+-digit run, 16+-char id-like token or sentinel survives (the recorded C-08 exception, isError replies only).
     */
    @Test
    fun codelessToolErrorReplay() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.listToolErrorText = "MCP error -32602: Invalid arguments for tool list_recordings:\n  limit must be <= 50;\n" +
                "  user ops@example.com account 40417321 file $SENTINEL_KEY title $SENTINEL_TITLE token $SENTINEL_AT\n" +
                "  see https://${FakePlaud.HOST}/x?$SENTINEL_URL_SIG\n" + "pad ".repeat(80)
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind, "the kind and banner stay until the live text proves a client-side cause")
            val all = lines.joinToString("\n")
            assertTrue(lines.any { it == "sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=tool-error-nocode" }, all)
            assertNotNull(lines.singleOrNull { it == "FACT PLAUD list_recordings shape: {content:[1x{text:str,type:str}],isError:bool}" }, all)
            val prefix = "FACT PLAUD list_recordings error_text: "
            val text = assertNotNull(lines.singleOrNull { it.startsWith(prefix) }, all).removePrefix(prefix)
            val expected = "MCP error -<n>: Invalid arguments for tool list_recordings: limit must be <= 50; " +
                "user <email> account <n> file <id> title <id> token <id> see <url> pad"
            assertTrue(text.startsWith(expected), text)
            assertTrue(text.length <= 200 && '\n' !in text, "not one line of at most 200 chars: ${text.length}")
            for (l in lines) {
                for (secret in ALL_SENTINELS + listOf("@", "example.com", "https://", "40417321", "32602", TOKEN)) {
                    assertTrue(secret !in l, "a value reached the log: $l")
                }
            }
        } finally {
            AppLog.sink = previous
        }
    }

    /** WINDOWS #35 guard: the shape names camelCase fields but still prints `?` for any key with a digit (an id used as a key). */
    @Test
    fun shapeKeys() {
        val reply = buildJsonObject {
            put("isError", true)
            put("next_cursor", "c")
            putJsonObject("structuredContent") { put("f1a2b3", 1); put("a9", 2) }
        }
        assertEquals("{isError:bool,next_cursor:str,structuredContent:{?:int,?:int}}", PlaudMcpClient.shape(reply))
    }

    /**
     * WINDOWS #35 (live, 2026-12-06: "Tool list_recordings not found"): initialize logs Plaud's tool NAMES, and a
     * PlaudTool missing from that list fails as TOOL_MISSING naming the tool, before any call to it; never a guessed
     * substitute and never the generic API_CHANGED. Descriptions are never logged.
     */
    @Test
    fun toolsListLoggedAndMissingToolGated() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.recordings += recs("f1")
            plaud.toolNames = listOf("list_files", "get_current_user", "get_recording")
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertTrue("FACT PLAUD tools: get_current_user,get_recording,list_files" in lines, lines.joinToString("\n"))
            assertTrue("sync outcome=INCOMPLETE error=TOOL_MISSING page=1 reason=tool-missing:list_recordings" in lines, lines.joinToString("\n"))
            assertEquals("TOOL_MISSING", db.syncStateDao().get(accountId)?.lastErrorKind)
            assertTrue(mcp().none { "\"list_recordings\"" in it.body }, "the missing tool was called anyway")
            assertEquals(0L, recordingCount())
            assertTrue(lines.none { FakePlaud.SENTINEL_KEY in it }, "a tool description reached the log")

            plaud.toolNames = FakePlaud.PHASE1_TOOLS
            assertEquals(SyncOutcome.OK, sync.syncOnce(), "the tool is back: sync works again")
        } finally {
            AppLog.sink = previous
        }
    }

    /** WINDOWS #35: one FACT line per tool with its input/output schema SHAPE; never a description or a stray value. */
    @Test
    fun toolSchemasLoggedAsShape() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            client.account()
            val all = lines.joinToString("\n")
            assertTrue(
                "FACT PLAUD tool list_recordings: in={cursor:string,limit!:integer} " +
                    "out={next_cursor:string|null,recordings!:[{content_types:[string(AUDIO|SUMMARY|?)],file_id!:string}],schema_version:string}" in lines,
                all,
            )
            assertTrue("FACT PLAUD tool get_current_user: in={} out=none" in lines, all)
            assertEquals(FakePlaud.PHASE1_TOOLS.size, lines.count { it.startsWith("FACT PLAUD tool ") }, all)
            assertTrue(lines.none { FakePlaud.SENTINEL_KEY in it }, "a description or value reached the log")
        } finally {
            AppLog.sink = previous
        }
    }

    /**
     * WINDOWS #35 probe (JSON replies): when list_recordings is gone but list_files is offered, the client probes ONCE
     * per process: list_files with four argument sets, then get_file, get_note and get_transcript on the first file_id,
     * each reply logged as a SHAPE. The sync itself still ends TOOL_MISSING. No id, title, URL path or value.
     */
    @Test
    fun reshapedServerProbeLogsShapesOnce() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.toolNames = FakePlaud.RESHAPED_TOOLS
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            val all = lines.joinToString("\n")
            assertTrue("sync outcome=INCOMPLETE error=TOOL_MISSING page=1 reason=tool-missing:list_recordings" in lines, all)
            val listShape = "isError=false sc=none content=[text json={files:[1x{duration:int,file_id:str,name:str}],total:int} url_hosts=[]]"
            for (args in listOf("{page=1,page_size=3}", "{}", "{page_size=3}", "{page=1}")) {
                assertTrue("FACT PLAUD probe list_files args=$args: $listShape" in lines, all)
            }
            assertTrue("FACT PLAUD probe id: from json" in lines, all)
            assertTrue("FACT PLAUD probe get_file args={file_id=<id>}: isError=false sc=none content=[text json={audio_url:str,file_id:str} url_hosts=[audio.example-s3.test]]" in lines, all)
            assertTrue("FACT PLAUD probe get_note args={file_id=<id>}: isError=false sc=none content=[text json={next_cursor:null,notes:[1x{markdown:str,note_index:int,title:str}]} url_hosts=[]]" in lines, all)
            assertTrue("FACT PLAUD probe get_transcript args={file_id=<id>}: isError=false sc=none content=[text json={segments:[1x{speaker:str,start_ms:int,text:str}]} url_hosts=[]]" in lines, all)

            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertEquals(4, lines.count { it.startsWith("FACT PLAUD probe list_files") }, "probed more than once")

            for (l in lines) for (bad in listOf(FakePlaud.SENTINEL_KEY, "fid_probe_77", "/a/", "4000", "https://")) assertTrue(bad !in l, "leak in: $l")
        } finally {
            AppLog.sink = previous
        }
    }

    /**
     * The live 2026-12-06 case: list_files refuses `page` with a multi-line error. The refusal's text is logged redacted
     * (lines kept as " / "), the argument sets without `page` succeed with free text, labels that repeat are named, the
     * id comes from a "File ID:" label, and the per-id tools run on it.
     */
    @Test
    fun reshapedServerProbeRefusalAndFreeText() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.toolNames = FakePlaud.RESHAPED_TOOLS
            plaud.filesAsJson = false
            plaud.listFilesRefusesPage = true
            sync.syncOnce()
            val all = lines.joinToString("\n")
            assertTrue("FACT PLAUD probe list_files args={page=1,page_size=3}: isError=true sc=none content=[text lines=3 url_hosts=[] labels=[]]" in lines, all)
            assertTrue(
                "FACT PLAUD probe list_files args={page=1,page_size=3} error_text: Invalid arguments for tool list_files: / page: unexpected <id> / contact <email> ref <n>" in lines,
                all,
            )
            assertTrue("FACT PLAUD probe list_files args={}: isError=false sc=none content=[text lines=6 url_hosts=[web.example-plaud.test] labels=[File ID,Title]]" in lines, all)
            assertTrue(lines.any { it.startsWith("FACT PLAUD probe list_files args={page_size=3}: isError=false") }, all)
            assertTrue(lines.any { it.startsWith("FACT PLAUD probe list_files args={page=1}: isError=true") }, all)
            assertTrue("FACT PLAUD probe id: from text-label" in lines, all)
            assertTrue(lines.any { it.startsWith("FACT PLAUD probe get_file args={file_id=<id>}: isError=false") }, all)
            assertTrue(lines.any { it.startsWith("FACT PLAUD probe get_transcript args={file_id=<id>}: isError=false") }, all)
            for (l in lines) for (bad in listOf(FakePlaud.SENTINEL_KEY, "fid_probe_77", "fid_probe_88", "ops@", "12345678", "/files/", "Meeting")) {
                assertTrue(bad !in l, "leak in: $l")
            }
        } finally {
            AppLog.sink = previous
        }
    }

    /** A server without `tools/list` is not blocked: the names read "unavailable" and calls proceed ungated. */
    @Test
    fun toolsListUnsupportedDoesNotBlock() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.recordings += recs("f1")
            plaud.toolNames = null
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            assertTrue("FACT PLAUD tools: unavailable" in lines, lines.joinToString("\n"))
        } finally {
            AppLog.sink = previous
        }
    }

    /**
     * D-14 layer 1: the client takes only the PlaudTool enum (no String tool name anywhere in its API), and every tool
     * the fake ever saw named is one of the four read-only enum names.
     */
    @Test
    fun readOnlyEnum() = world {
        plaud.recordings += FakePlaud.Rec("f1", "t", 1, 4_000L)
        s3.put("/audio/f1.ogg", ByteArray(4))
        client.account()
        client.listPage(null)
        client.resolveDownload("f1")
        client.listFolders()
        plaud.toolNames = FakePlaud.RESHAPED_TOOLS // the WINDOWS #35 probe exercises LIST_FILES and GET_FILE
        val probing = PlaudMcpClient(HttpClients(net.engine), StaticPlaudAuth(TOKEN))
        probing.account()
        assertFailsWith<PlaudError.ToolMissing> { probing.listPage(null) }
        val named = mcp().mapNotNull { Regex("\"name\":\"([a-z_]+)\"").find(it.body)?.takeIf { _ -> it.body.contains("tools/call") }?.groupValues?.get(1) }.toSet()
        assertEquals(PlaudTool.entries.map { it.wireName }.toSet(), named)
        for (t in PlaudTool.entries) assertTrue(t.wireName.startsWith("get_") || t.wireName.startsWith("list_"), "${t.wireName} is not a read tool")

        val cls = PlaudMcpClient::class.java
        val api = cls.declaredMethods.filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(setOf("account", "listPage", "resolveDownload", "listFolders"), api)
        val callers = cls.declaredMethods.filter { it.name.startsWith("callTool") }
        assertTrue(callers.isNotEmpty())
        for (m in callers) assertEquals(PlaudTool::class.java, m.parameterTypes.first(), "callTool takes the enum")
    }

    /**
     * D-23, C-07: list_folder's two folders become two PLAUD folder rows under their plaud-folder ids; recordings in
     * them get that folder; a recording the user moved keeps the user's folder; a recording Plaud unfiles is unfiled.
     * The FOLDER shape fact names fields only, never a folder name.
     */
    @Test
    fun folderMirror() = world {
        val lines = CopyOnWriteArrayList<String>()
        val previous = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            plaud.recordings += recs("f1", "f2", "f3", "f4")
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            // The user moves f2 into a local folder (a user move carries an HLC).
            db.folderDao().insertIgnore(FolderEntity("local-1", "LOCAL", null, null, "Mine", "hlc-a", 1, null, null))
            db.useWriterConnection { t ->
                t.usePrepared("UPDATE recording SET folderId = 'local-1', folderHlc = 'hlc-b' WHERE id = '${id("f2")}'") { it.step() }
            }
            plaud.folders += FakePlaud.Folder("P1", "$SENTINEL_NAME work", listOf("f1", "f2"))
            plaud.folders += FakePlaud.Folder("P2", "$SENTINEL_NAME home", listOf("f3"))
            // C-01: the fact is the FIRST item's field names; sync 1 had no folders, so its first item was a file.
            assertEquals(listOf("FACT FOLDER list_folder_shape: file_id,type"), lines.filter { it.startsWith("FACT FOLDER") })
            lines.clear()

            assertEquals(SyncOutcome.OK, sync.syncOnce())
            assertEquals(listOf("FACT FOLDER list_folder_shape: id,name,type"), lines.filter { it.startsWith("FACT FOLDER") })

            val p1 = Ids.fromNaturalKey("plaud-folder:u1/P1")
            val p2 = Ids.fromNaturalKey("plaud-folder:u1/P2")
            val plaudFolders = db.folderDao().all().filter { it.sourceKind == "PLAUD" }
            assertEquals(setOf(p1, p2), plaudFolders.map { it.id }.toSet())
            assertEquals("$SENTINEL_NAME work", assertNotNull(db.folderDao().byPlaudKey(accountId, "P1")).name)
            assertEquals(p1, db.recordingDao().getById(id("f1"))?.folderId)
            assertEquals("local-1", db.recordingDao().getById(id("f2"))?.folderId, "a user's move always wins")
            assertEquals(p2, db.recordingDao().getById(id("f3"))?.folderId)
            assertNull(db.recordingDao().getById(id("f4"))?.folderId)
            assertNull(db.syncStateDao().get(accountId)?.lastErrorKind)

            // Plaud renames P1 and moves f1 to P2; f3 leaves every folder.
            plaud.folders.clear()
            plaud.folders += FakePlaud.Folder("P1", "$SENTINEL_NAME office", listOf("f2"))
            plaud.folders += FakePlaud.Folder("P2", "$SENTINEL_NAME home", listOf("f1"))
            assertEquals(SyncOutcome.OK, sync.syncOnce())
            assertEquals("$SENTINEL_NAME office", db.folderDao().byPlaudKey(accountId, "P1")?.name)
            assertEquals(p2, db.recordingDao().getById(id("f1"))?.folderId)
            assertEquals("local-1", db.recordingDao().getById(id("f2"))?.folderId)
            assertNull(db.recordingDao().getById(id("f3"))?.folderId, "Plaud unfiled f3")

            val names = Regex("^FACT FOLDER list_folder_shape: [a-z_]+(,[a-z_]+)*$")
            assertTrue(lines.filter { it.startsWith("FACT FOLDER") }.all { names.matches(it) }, "a FOLDER fact carried more than field names")
            assertTrue(lines.none { it.contains(SENTINEL_NAME) || it.contains(SENTINEL_TITLE) }, "a folder name or title reached the log")
        } finally {
            AppLog.sink = previous
        }
    }

    /** C-07: a list_folder failure never fails the recordings sync; it records API_CHANGED (visible) and changes no folder. */
    @Test
    fun folderMirrorFailureNonFatal() = world {
        plaud.recordings += recs("f1", "f2")
        plaud.folders += FakePlaud.Folder("P1", "$SENTINEL_NAME work", listOf("f1"))
        plaud.folderToolError = "INTERNAL"

        assertEquals(SyncOutcome.OK, sync.syncOnce())

        assertEquals(2L, recordingCount())
        val state = assertNotNull(db.syncStateDao().get(accountId))
        assertEquals("OK", state.lastOutcome)
        assertEquals("API_CHANGED", state.lastErrorKind)
        assertEquals(emptyList(), db.folderDao().all())
        assertNull(db.recordingDao().getById(id("f1"))?.folderId)

        plaud.folderToolError = null
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        assertNull(db.syncStateDao().get(accountId)?.lastErrorKind, "the next good sync clears it")
        assertEquals(Ids.fromNaturalKey("plaud-folder:u1/P1"), db.recordingDao().getById(id("f1"))?.folderId)
    }

    private companion object {
        const val TOKEN = "at_mcp_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
