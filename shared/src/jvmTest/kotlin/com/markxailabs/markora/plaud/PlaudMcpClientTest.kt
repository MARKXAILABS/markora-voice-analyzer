package com.markxailabs.markora.plaud

import androidx.room3.useReaderConnection
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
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
 * protocol headers, every kind of API drift as ApiChanged (never "0 recordings"), the 16 MiB cap, tool errors and the
 * read-only tool enum.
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

    /**
     * P3-WR-11: the server forgets the session between two downloads (404, MCP streamable HTTP). The call starts a new
     * session once and is answered; a server that keeps answering 404 still ends as an API change, not a loop.
     */
    @Test
    fun expiredSessionStartsANewOne() = world {
        plaud.recordings += recs("f1", "f2")
        client.account()
        plaud.expireSession()
        assertEquals(false, client.resolveDownload("f1").available, "answered by the new session")
        assertEquals(false, client.resolveDownload("f2").available)
        fun initializes() = mcp().count { it.body.contains("\"initialize\"") }
        assertEquals(2, initializes(), "one new session, kept for the next call")

        plaud.refuseSessions = true
        assertEquals("http-404", assertFailsWith<PlaudError.ApiChanged> { client.resolveDownload("f1") }.code)
        assertEquals(3, initializes(), "tried once more, then given up")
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

    /**
     * D-03, T-02-10-2 (list_files since 2026-12-06): an item without `id` is ApiChanged and writes zero rows (the whole
     * page is refused); `start_at` and `duration` are required too; `serial_number` is not.
     */
    @Test
    fun missingField() = world {
        plaud.recordings += recs("f1", "f2")
        plaud.dropItemField = "id"
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        assertEquals(0L, recordingCount())
        assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind)
        client.account()
        assertEquals("missing:id", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
        plaud.dropItemField = "start_at"
        assertEquals("missing:start_at", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
        plaud.dropItemField = "duration"
        assertEquals("missing:duration", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
        plaud.dropItemField = "serial_number" // not required: still fine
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

    // ---- P5-WR-09: HTTP failures of /mcp itself (a tool error above is a 200) ----

    /** 429 is a wait, for as long as Plaud says when it says so in seconds; never an API change. */
    @Test
    fun http429IsRateLimited() = world {
        plaud.recordings += recs("f1")
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        for ((header, wait) in listOf("7" to 7_000L, null to null, "Wed, 21 Oct 2026 07:28:00 GMT" to null)) {
            plaud.mcpRetryAfter = header
            plaud.mcpStatuses += 429
            assertEquals(wait, assertFailsWith<PlaudError.RateLimited> { client.listPage(null) }.retryAfterMs, "Retry-After: $header")
        }
        plaud.mcpStatuses += 429
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        assertEquals("RATE_LIMITED", db.syncStateDao().get(accountId)?.lastErrorKind)
        assertEquals(SyncOutcome.OK, sync.syncOnce(), "the next sync works")
    }

    /** An outage is a network failure that a later sync gets over, not "Plaud's API changed". */
    @Test
    fun http5xxIsANetworkFailure() = world {
        plaud.recordings += recs("f1")
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        for (status in listOf(500, 502, 503, 504)) {
            plaud.mcpStatuses += status
            assertFailsWith<PlaudError.Network>("HTTP $status") { client.listPage(null) }
        }
        plaud.mcpStatuses += 503
        assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
        assertEquals("NETWORK", db.syncStateDao().get(accountId)?.lastErrorKind)
        assertEquals(SyncOutcome.OK, sync.syncOnce())
        assertNull(db.syncStateDao().get(accountId)?.lastErrorKind)
    }

    /** Any other refusal names its status, and with no session to renew (the first call) a 404 is not retried. */
    @Test
    fun otherHttpRefusalsNameTheStatus() = world {
        plaud.mcpStatuses += 404
        assertEquals("http-404", assertFailsWith<PlaudError.ApiChanged> { client.account() }.code)
        assertEquals(1, mcp().size)
        client.account()
        for (status in listOf(400, 403)) {
            val before = mcp().size
            plaud.mcpStatuses += status
            assertEquals("http-$status", assertFailsWith<PlaudError.ApiChanged> { client.listPage(null) }.code)
            assertEquals(before + 1, mcp().size, "HTTP $status is not retried")
        }
    }

    /** One 401 costs one refresh and is not seen; a second 401, to the fresh token, is a lost sign-in: no loop. */
    @Test
    fun aSecond401IsALostSignIn() = world {
        val refreshed = CopyOnWriteArrayList<String>()
        val auth = object : PlaudAuth by StaticPlaudAuth(TOKEN) {
            override suspend fun refreshAfter401(stale: String): String = TOKEN.also { refreshed += stale }
        }
        val client = PlaudMcpClient(HttpClients(net.engine), auth)
        plaud.mcpStatuses += 401
        client.account()
        assertEquals(1, refreshed.size)

        val before = mcp().size
        plaud.mcpStatuses += listOf(401, 401)
        assertFailsWith<PlaudError.NeedsReconnect> { client.listPage(null) }
        assertEquals(2, refreshed.size, "one refresh")
        assertEquals(before + 2, mcp().size, "the call and its one repeat")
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
            plaud.dropItemField = "start_at"
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertTrue(lines.any { it == "sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=missing:start_at" }, lines.joinToString("\n"))
            val shape = lines.singleOrNull { it.startsWith("FACT PLAUD list_files shape: ") }
            assertNotNull(shape, lines.joinToString("\n"))
            assertTrue("data:[2x{" in shape && "id:str" in shape && "duration:int" in shape && "created_at:str" in shape && "page_size:int" in shape, shape)
            assertTrue("start_at" !in shape, shape)

            lines.clear()
            plaud.dropItemField = null
            plaud.listToolError = "BAD_REQUEST"
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertTrue(lines.any { it.endsWith("error=API_CHANGED page=1 reason=tool-error-BAD_REQUEST") }, lines.joinToString("\n"))
            assertNotNull(lines.singleOrNull { it.startsWith("FACT PLAUD list_files shape: ") && "error:{code:str,message:str}" in it }, lines.joinToString("\n"))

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
     * WINDOWS #35 fixture replay (debug plaud-list-tool-error): Plaud's live tool refusals are
     * `{content:[1x{text,type}],isError:true}` with NO structuredContent (the MCP SDK's generic tool-error path); since
     * 2026-12-06 the replayed one is list_files' Zod `too_small` refusal of a page_size below 10 (synthetic values).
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
            plaud.listToolErrorText = "MCP error -32602: Invalid arguments for tool list_files:\n" +
                "  [{\"code\":\"too_small\",\"minimum\":10,\"inclusive\":true,\"path\":[\"page_size\"]}];\n" +
                "  user ops${"@"}example.test account 40417321 file $SENTINEL_KEY title $SENTINEL_TITLE token $SENTINEL_AT\n" +
                "  see https://${FakePlaud.HOST}/x?$SENTINEL_URL_SIG\n" + "pad ".repeat(80)
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertEquals("API_CHANGED", db.syncStateDao().get(accountId)?.lastErrorKind, "the kind and banner stay until the live text proves a client-side cause")
            val all = lines.joinToString("\n")
            assertTrue(lines.any { it == "sync outcome=INCOMPLETE error=API_CHANGED page=1 reason=tool-error-nocode" }, all)
            assertNotNull(lines.singleOrNull { it == "FACT PLAUD list_files shape: {content:[1x{text:str,type:str}],isError:bool}" }, all)
            val prefix = "FACT PLAUD list_files error_text: "
            val text = assertNotNull(lines.singleOrNull { it.startsWith(prefix) }, all).removePrefix(prefix)
            val expected = "MCP error -<n>: Invalid arguments for tool list_files: " +
                "[{\"code\":\"too_small\",\"minimum\":10,\"inclusive\":true,\"path\":[\"page_size\"]}]; " +
                "user <email> account <n> file <id> title <id> token <id> see <url> pad"
            assertTrue(text.startsWith(expected), text)
            assertTrue(text.length <= 200 && '\n' !in text, "not one line of at most 200 chars: ${text.length}")
            for (l in lines) {
                for (secret in ALL_SENTINELS + listOf("@", "example.test", "https://", "40417321", "32602", TOKEN)) {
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
            plaud.toolNames = FakePlaud.RESHAPED_TOOLS - "list_files"
            assertEquals(SyncOutcome.INCOMPLETE, sync.syncOnce())
            assertTrue("FACT PLAUD tools: get_current_user,get_file,get_note,get_transcript" in lines, lines.joinToString("\n"))
            assertTrue("sync outcome=INCOMPLETE error=TOOL_MISSING page=1 reason=tool-missing:list_files" in lines, lines.joinToString("\n"))
            assertEquals("TOOL_MISSING", db.syncStateDao().get(accountId)?.lastErrorKind)
            assertTrue(mcp().none { "\"list_files\"" in it.body }, "the missing tool was called anyway")
            assertEquals(0L, recordingCount())
            assertTrue(lines.none { FakePlaud.SENTINEL_KEY in it }, "a tool description reached the log")
            // The WINDOWS #35 probe is retired: no probe line, and no tool beyond the account call.
            assertTrue(lines.none { it.startsWith("FACT PLAUD probe") }, lines.joinToString("\n"))
            val called = mcp().filter { "tools/call" in it.body }.mapNotNull { Regex("\"name\":\"([a-z_]+)\"").find(it.body)?.groupValues?.get(1) }.toSet()
            assertEquals(setOf("get_current_user"), called, "a tool other than get_current_user was called")

            plaud.toolNames = FakePlaud.RESHAPED_TOOLS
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
                "FACT PLAUD tool list_files: in={date_from:string,date_to:string,page:integer,page_size:integer,query:string,scan_page:integer} out=none" in lines,
                all,
            )
            assertTrue("FACT PLAUD tool get_current_user: in={} out=none" in lines, all)
            assertEquals(FakePlaud.RESHAPED_TOOLS.size, lines.count { it.startsWith("FACT PLAUD tool ") }, all)
            assertTrue(lines.none { FakePlaud.SENTINEL_KEY in it }, "a description or value reached the log")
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
     * D-14 layer 1: the client takes only the PlaudTool enum (no String tool name anywhere in its API), every tool it
     * calls is a read-only enum tool, and it never calls get_note or get_transcript (D-14 amendment 2026-12-06). The
     * exact enum list is pinned by HttpGuardTest.
     */
    @Test
    fun readOnlyEnum() = world {
        plaud.recordings += FakePlaud.Rec("f1", "t", 1, 4_000L)
        s3.put("/audio/f1.ogg", ByteArray(4))
        client.account()
        client.listPage(null)
        client.resolveDownload("f1")
        val named = mcp().mapNotNull { Regex("\"name\":\"([a-z_]+)\"").find(it.body)?.takeIf { _ -> it.body.contains("tools/call") }?.groupValues?.get(1) }.toSet()
        assertTrue(named.isNotEmpty(), "control: tool calls were captured")
        assertTrue(PlaudTool.entries.map { it.wireName }.containsAll(named), "a tool outside the enum was called: $named")
        assertTrue("get_note" !in named && "get_transcript" !in named, "a content tool was called: $named")
        for (t in PlaudTool.entries) assertTrue(t.wireName.startsWith("get_") || t.wireName.startsWith("list_"), "${t.wireName} is not a read tool")

        val cls = PlaudMcpClient::class.java
        val api = cls.declaredMethods.filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }.map { it.name }.toSet()
        assertEquals(setOf("account", "listPage", "resolveDownload"), api)
        val callers = cls.declaredMethods.filter { it.name.startsWith("callTool") }
        assertTrue(callers.isNotEmpty())
        for (m in callers) assertEquals(PlaudTool::class.java, m.parameterTypes.first(), "callTool takes the enum")
    }

    private companion object {
        const val TOKEN = "at_mcp_fixture_0001" // pragma: allowlist secret gitleaks:allow (synthetic test bearer)
    }
}
