package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.transcript.SttParams
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.KeyStore
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ServerSocketFactory
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spike S-2: requests that break on purpose, and their cost in Deepgram's log. Everything here talks to 127.0.0.1. */
class BillingProbeTest {
    private val dir: Path = Files.createTempDirectory("billing-probe")
    private val ledgerFile = dir.resolve("spend.jsonl")
    private val ledger = SpendLedger(ledgerFile)
    private val body = Random(8).nextBytes(300_001)
    private val key = Secret(FAKE_KEY)
    private val open = ArrayList<AutoCloseable>()

    @AfterTest
    fun closeAll() = open.forEach { it.close() }

    /** A server that reads one request per connection to its end and counts what came. [answer] goes out when only the held block is missing. */
    private inner class Server(sockets: ServerSocketFactory = ServerSocketFactory.getDefault(), private val answer: String? = null, private val hangUp: Boolean = false) {
        inner class Request(val head: String, val body: ByteArray, val openMs: Long)

        private val requests = LinkedBlockingQueue<Request>()
        private val socket: ServerSocket = sockets.createServerSocket(0, 50, LOCAL).also { open += it }
        val port get() = socket.localPort

        init {
            thread(isDaemon = true) {
                while (true) {
                    val s = try { socket.accept() } catch (_: IOException) { break }
                    thread(isDaemon = true) { s.use(::serve) }
                }
            }
        }

        private fun serve(s: Socket) {
            val started = System.nanoTime()
            val head = StringBuilder()
            val got = ByteArrayOutputStream()
            try {
                while (!head.endsWith("\r\n\r\n")) head.append(s.inputStream.read().also { if (it < 0) return }.toChar())
                val stallAt = Regex("Content-Length: (\\d+)").find(head)!!.groupValues[1].toInt() - HELD_BYTES
                val buffer = ByteArray(8_192)
                while (true) {
                    val n = s.inputStream.read(buffer)
                    if (n < 0) break
                    got.write(buffer, 0, n)
                    if (got.size() == stallAt && hangUp) break
                    if (got.size() == stallAt && answer != null) s.outputStream.write(answer.encodeToByteArray())
                }
            } catch (_: IOException) {
                // A connection that is dropped without a goodbye ends like this over TLS.
            }
            requests += Request(head.toString(), got.toByteArray(), (System.nanoTime() - started) / 1_000_000)
        }

        fun plain() = Wire(Socket("127.0.0.1", port))

        /** The next request, once its connection is over. */
        fun next(): Request = assertNotNull(requests.poll(20, TimeUnit.SECONDS), "no request")
        fun noMore() = assertNull(requests.poll(300, TimeUnit.MILLISECONDS))
    }

    /** Runs [act] and gives its result with everything it wrote, to either stream. */
    private fun <T> printed(act: () -> T): Pair<T, List<String>> {
        val out = ByteArrayOutputStream()
        val saved = System.out to System.err
        val print = PrintStream(out, true)
        System.setOut(print)
        System.setErr(print)
        val result = try { act() } finally { System.setOut(saved.first); System.setErr(saved.second) }
        return result to out.toString().trim().lines()
    }

    private fun lines(): Int = if (Files.exists(ledgerFile)) Files.readAllLines(ledgerFile).size else 0

    // ---- The three ways to break

    @Test
    fun cutAtHalfNeverSendsTheRest() {
        val server = Server()
        assertEquals(150_000, BillingProbe(server::plain).send(Break.CUT, key, "tag-1", body).bytes)
        val seen = server.next()
        assertContentEquals(body.copyOf(150_000), seen.body)
        assertEquals(
            listOf(
                "POST /v1/listen?${SttParams.DEFAULT_QUERY}&tag=tag-1 HTTP/1.1", "Host: api.deepgram.com", "Authorization: Token $FAKE_KEY",
                "Content-Type: audio/ogg", "Content-Length: 300001", "Connection: close",
            ),
            seen.head.trim().split("\r\n"),
        )
        server.noMore()
    }

    @Test
    fun dropAfterBodySendsAllOnce() {
        val server = Server()
        assertEquals(300_001, BillingProbe(server::plain).send(Break.DROPPED, key, "tag-1", body).bytes)
        val seen = server.next()
        assertContentEquals(body, seen.body)
        server.noMore()
    }

    @Test
    fun stallHoldsTheLastBlock() {
        val quiet = Server()
        val sent = BillingProbe(quiet::plain, stallMs = 700).send(Break.STALLED, key, "tag-1", body)
        assertEquals("nothing", sent.seen)
        val seen = quiet.next()
        assertContentEquals(body.copyOf(300_001 - 65_536), seen.body, "the last 64 KB never leave")
        assertTrue(seen.openMs >= 650, "held open for ${seen.openMs} ms")
        quiet.noMore()

        // What Deepgram does about it is the question, so an answer or a closed connection ends the wait.
        val timesOut = Server(answer = "HTTP/1.1 408 Request Timeout\r\n\r\n")
        assertEquals("408", BillingProbe(timesOut::plain, stallMs = 15_000).send(Break.STALLED, key, "tag-2", body).seen)
        assertEquals(300_001 - 65_536, timesOut.next().body.size)
        val hangsUp = Server(hangUp = true)
        assertEquals("closed", BillingProbe(hangsUp::plain, stallMs = 15_000).send(Break.STALLED, key, "tag-3", body).seen)
    }

    /** The way to Deepgram is TLS, and the key goes over it: the whole body arrives there too, and only at a server with the right name. */
    @Test
    fun tlsSendsAllAndChecksTheName() {
        val store = dir.resolve("server.p12")
        val keytool = ProcessBuilder(
            Paths.get(System.getProperty("java.home"), "bin", "keytool").toString(), "-genkeypair", "-alias", "s", "-keyalg", "EC", "-dname", "CN=localhost",
            "-ext", "san=dns:localhost", "-validity", "2", "-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", STORE_WORD,
        ).redirectErrorStream(true).start()
        val said = keytool.inputStream.bufferedReader().readText()
        assertEquals(0, keytool.waitFor(), said)
        val keys = KeyStore.getInstance("PKCS12").apply { Files.newInputStream(store).use { load(it, STORE_WORD.toCharArray()) } }
        val context = SSLContext.getInstance("TLS").apply {
            init(
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, STORE_WORD.toCharArray()) }.keyManagers,
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }.trustManagers, null,
            )
        }
        val server = Server(context.serverSocketFactory)
        val big = Random(9).nextBytes(2_400_000)
        assertEquals(big.size, BillingProbe({ tlsWire("localhost", server.port, context.socketFactory) }).send(Break.DROPPED, key, "tag-1", big).bytes)
        assertContentEquals(big, server.next().body)

        assertFailsWith<IOException>("the certificate is for another name") { tlsWire("127.0.0.1", server.port, context.socketFactory) }
        assertFailsWith<IOException>("nobody vouches for the certificate") { tlsWire("localhost", server.port) }
    }

    // ---- The six cases and the money

    @Test
    fun spendIsReservedFirst() {
        val server = Server()
        val linesAtConnect = ArrayList<Int>()
        val probe = BillingProbe({ linesAtConnect += lines(); server.plain() }, stallMs = 50)
        val (code, said) = printed { billing("s2", body, 600_000, Break.entries, key, dir, ledger, probe) }
        assertEquals(0, code, "$said")
        assertEquals(listOf(1, 2, 3, 4, 5, 6), linesAtConnect, "each case has its line before its connection")
        assertEquals(6 * 52_000L, ledger.spentMicroUsd(), "ten minutes each, at the full price also where half is sent")
        assertEquals("SPEND s2: expected_usd=0.312000 ledger_usd=0.312000 stop_usd=60", said.last())
        assertEquals(
            listOf("cut_1: 150000/300001", "dropped_1: 300001/300001", "stalled_1: 234465/300001", "cut_2: 150000/300001", "dropped_2: 300001/300001", "stalled_2: 234465/300001"),
            said.filter { "_sent" in it }.map { it.removePrefix("PROOF s2_").replace("_sent", "") },
        )
        val tags = List(6) { Regex("tag=([A-Za-z0-9_-]+) ").find(server.next().head)!!.groupValues[1] }
        assertEquals(tags.toSet(), madeCases(dir).map { it.tag }.toSet())
        assertEquals(6, tags.toSet().size)

        // Two more of one kind go on with the numbers.
        printed { billing("s2", body, 600_000, listOf(Break.CUT), key, dir, ledger, probe) }
        assertEquals(listOf(1, 2, 3, 4), madeCases(dir).filter { it.kind == Break.CUT }.map { it.number })

        // No connection: its line stays, nothing is called a case, and the rest is not tried.
        val offline = Files.createDirectories(dir.resolve("offline"))
        val before = lines()
        val (failed, why) = printed { billing("s2", body, 600_000, Break.entries, key, offline, ledger, BillingProbe({ throw ConnectException("api.deepgram.com") })) }
        assertEquals(1, failed)
        assertEquals("PROOF s2_cut_1_failed: ConnectException", why.first())
        assertEquals(before + 1, lines())
        assertEquals(emptyList(), madeCases(offline))

        // The stop: no line, no connection.
        assertTrue(ledger.reserve("before", 60_000, 60_000_000 - ledger.spentMicroUsd()!! - 51_999))
        val connects = linesAtConnect.size
        val (stopped, last) = printed { billing("s2", body, 600_000, Break.entries, key, dir, ledger, probe) }
        assertEquals(1, stopped)
        assertTrue("PROOF stopped_by: spend_ledger" in last, "$last")
        assertEquals(connects, linesAtConnect.size)
    }

    // ---- Deepgram's log

    /** One entry in the shape of Deepgram's documentation (reference/manage/requests/list, read 2026-12-30). */
    private fun entry(id: String, tags: String, usd: String?, code: String? = "200", path: String = "/v1/listen?model=nova-3") =
        """{"request_id":"$id","project_uuid":"$PROJECT","created":"2024-01-15T09:48:20.000Z","path":"$path","api_key_id":"k-1","response":{"code":${code ?: "null"},""" +
            """"completed":"2024-01-15T09:48:21.000Z","deployment":"hosted:us","details":{"channels":1,"config":{},"duration":30.0,"features":[],"method":"sync",""" +
            """"models":["m \"é\\"],"tags":$tags,"tier":"base","total_audio":30${if (usd == null) "" else ""","usd":$usd"""}},"token_details":[]},"callback":null}"""

    private fun page(vararg entries: String) = """{"page":0,"limit":1000,"requests":[${entries.joinToString()}]}"""

    @Test
    fun usdByTag() {
        val read = logEntries(
            page(
                entry(id(1), """["other","t-list"]""", "0.0520"),
                entry(id(2), "\"t-words, t-more\"", "0"),
                entry(id(3), "[]", "1.5e-3", path = "/v1/listen?model=nova-3&tag=t-path&language=multi"),
                entry(id(4), """["t-noamount"]""", null, code = null),
                """{"request_id":"${id(5)}","path":"/v1/listen?tag=t-pending","response":null,"callback":null}""",
            ),
        )
        fun of(tag: String) = read.filter { tag in it.tags }.map { "${it.code} ${it.usd?.toPlainString()}" }
        assertEquals(listOf("200 0.0520"), of("t-list"))
        assertEquals(listOf("200 0"), of("t-words"))
        assertEquals(listOf("200 0.0015"), of("t-path"))
        assertEquals(listOf("null null"), of("t-noamount"))
        assertEquals(listOf("null null"), of("t-pending"))
        assertEquals(emptyList(), of("t-missing"))
        for (bad in listOf("", "<html>", "{\"requests\":[", page() + "x", "[]", "{}")) assertFailsWith<IOException>(bad) { logEntries(bad) }

        // Through the mode: a case that is not in the log is absent, never 0, and an amount that is only on the entry's own page is found there.
        cases("cut_1", "cut_2", "dropped_1", "dropped_2", "stalled_1", "stalled_2")
        val log = Log(
            page(
                entry(id(1), """["cut_1"]""", "0", code = "422"), entry(id(2), """["cut_2"]""", "0.052"), entry(id(3), """["dropped_1"]""", "0"),
                entry(id(4), """["stalled_1"]""", null), entry(id(5), """["stalled_2"]""", "0", code = "402"), entry(id(6), """["not-ours"]""", "9"),
            ),
            single = mapOf(id(4) to """{"request":${entry(id(4), """["stalled_1"]""", "0.01")}}"""),
        )
        val (code, said) = printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }
        assertEquals(0, code)
        assertEquals(
            listOf(
                "PROOF usage_log: read", "PROOF log_entries: 6", "PROOF log_amounts: 6",
                "PROOF log_entry_fields: api_key_id,callback,created,other,path,project_uuid,response",
                "PROOF log_response_fields: code,completed,deployment,details,token_details",
                "PROOF log_detail_fields: channels,config,duration,features,method,models,tags,tier,total_audio,usd",
                "PROOF s2_cut_1: status=422 usd=0", "PROOF s2_cut_2: status=200 usd=0.052",
                "PROOF s2_dropped_1: status=200 usd=0", "PROOF s2_dropped_2: status=absent usd=absent",
                // 402: Deepgram turned the request away for want of credit, so its 0 says nothing about a broken upload.
                "PROOF s2_stalled_1: status=200 usd=0.01", "PROOF s2_stalled_2: status=402 usd=absent",
                "PROOF cut_upload_billed: yes", "PROOF dropped_after_body_billed: unknown",
                "SPEND s2: expected_usd=0.312000 ledger_usd=0 stop_usd=60",
            ).map { it.replace("ledger_usd=0 ", "ledger_usd=0.000000 ") },
            said,
        )
        assertTrue(log.asked.first() == "/v1/projects" && log.asked[1].startsWith("/v1/projects/$PROJECT/requests?start=2026-12-28&page=0"), "${log.asked}")
        assertTrue(log.asked.none { "limit" in it }, "Deepgram refused limit=1000 as out of range on 2026-12-31, so none is sent: ${log.asked}")
    }

    /** The rule of the plan, which its gate works out again: one paid entry means yes, a missing one unknown, no needs them all with 0. */
    @Test
    fun wordFollowsFromTheEntries() {
        fun word(vararg usd: String?) = billed(usd.map { it?.toBigDecimal() })
        assertEquals("yes", word("0", "0.052"))
        assertEquals("yes", word(null, "0.000001"))
        assertEquals("unknown", word("0", null))
        assertEquals("unknown", word(null, null))
        assertEquals("unknown", word(), "no case at all")
        assertEquals("no", word("0", "0.00"))
    }

    /** T-03-08-1: neither tool prints the key or an id, whatever Deepgram or the network does. */
    @Test
    fun keyNeverPrinted() {
        val everything = ArrayList<String>()
        fun note(act: () -> Int): Pair<Int, List<String>> = printed(act).also { everything += it.second }

        val server = Server()
        assertEquals(0, note { billing("s2", body, 600_000, Break.entries, key, dir, ledger, BillingProbe(server::plain, stallMs = 50)) }.first)
        val cases = madeCases(dir)
        note { billing("s2", body, 600_000, Break.entries, key, dir, ledger, BillingProbe({ throw IOException("Token $FAKE_KEY") })) }

        val whole = page(*cases.mapIndexed { i, c -> entry(id(i), "[\"${c.tag}\"]", "0.052") }.toTypedArray())
        assertEquals(0, note { usage("s2", key, dir, UsageLookup(Log(whole).base), ledger) }.first)

        // A key without the right to read the log: said once, nothing more is asked for, and both words are unknown.
        for (refused in listOf("projects", "requests")) {
            val (code, said) = note { usage("s2", key, dir, UsageLookup(Log(whole, refuse = refused to 403).base), ledger) }
            assertEquals(0, code)
            assertEquals("PROOF usage_log: unreadable", said.first())
            assertEquals(6, said.count { it.endsWith(": status=unreadable usd=absent") })
            assertTrue("PROOF cut_upload_billed: unknown" in said && "PROOF dropped_after_body_billed: unknown" in said)
        }
        // Anything else is no result at all.
        assertEquals(1 to listOf("PROOF usage_log: failed", "PROOF usage_status: 500"), note { usage("s2", key, dir, UsageLookup(Log(whole, refuse = "requests" to 500).base), ledger) })
        assertEquals(1 to listOf("PROOF usage_log: failed", "PROOF error: IOException"), note { usage("s2", key, dir, UsageLookup(Log("{\"id\":\"$PROJECT\"").base), ledger) })
        val closed = URI("http://127.0.0.1:${ServerSocket(0, 50, LOCAL).use { it.localPort }}")
        assertEquals(1 to listOf("PROOF usage_log: failed", "PROOF error: ConnectException"), note { usage("s2", key, dir, UsageLookup(closed), ledger) })
        assertEquals(1 to listOf("PROOF cases: none"), note { usage("s2", key, dir.resolve("no-such-run"), UsageLookup(closed), ledger) })

        val text = everything.joinToString("\n")
        assertTrue(everything.size > 30)
        for (secret in listOf(FAKE_KEY, "Token", PROJECT, "request_id") + cases.map { it.tag } + (0..9).map(::id)) assertFalse(secret in text, secret)
        assertFalse(FAKE_KEY in Files.readString(dir.resolve(CASES)) + Files.readString(ledgerFile), "nor is it written down")
    }

    /** The last lines of mode `usage` after a read that Deepgram refuses at [log], without the two that say that it failed. */
    private fun placeOf(log: Log, status: Int = 400): List<String> {
        val (code, said) = printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }
        assertEquals(1, code)
        assertEquals(listOf("PROOF usage_log: failed", "PROOF usage_status: $status"), said.take(2))
        return said.drop(2)
    }

    private fun entries(from: Int, count: Int) = page(*Array(count) { entry(id(from + it), """["not-ours"]""", "0.01") })

    /** A refused read says which of the three calls it was, so that nobody has to guess the cause. */
    @Test
    fun refusedReadNamesItsPlace() {
        cases("cut_1")
        assertEquals(listOf("PROOF usage_call: projects", "PROOF usage_error: other"), placeOf(Log(page(), refuse = "projects" to 400)))
        assertEquals(listOf("PROOF usage_call: list", "PROOF usage_page: 0", "PROOF usage_error: other"), placeOf(Log(page(), refuse = "requests" to 400)))
        assertEquals(listOf("PROOF usage_call: list", "PROOF usage_page: 1", "PROOF usage_error: other"), placeOf(Log(entries(0, 1_000), later = emptyList())))
    }

    /** An amount that could not be read is not one that is missing: it ends the mode, and no word follows from it. */
    @Test
    fun refusedEntryIsNoResult() {
        cases("cut_1")
        val listed = page(entry(id(1), """["cut_1"]""", null))
        assertEquals(listOf("PROOF usage_call: one", "PROOF usage_error: other"), placeOf(Log(listed, refuse = "request" to 400)))
    }

    /** Of an error's body only a word of a fixed shape is printed: never its message, an id, a tag or a key. */
    @Test
    fun errorCodeHasAFixedShape() {
        cases("cut_1")
        val keyShaped = "a1b2".repeat(10)
        fun word(body: String): String? {
            val said = placeOf(Log(page(), refuse = "requests" to 400, error = body))
            for (secret in listOf(FAKE_KEY, keyShaped, PROJECT, id(1), "cut_1", "because")) assertFalse(secret in said.joinToString(), secret)
            return said.lastOrNull()
        }
        val rest = """"request_id":"${id(1)}","details":"$keyShaped cut_1""""
        assertEquals("PROOF usage_error: INVALID_QUERY_PARAMETER", word("""{"err_code":"INVALID_QUERY_PARAMETER","err_msg":"because $FAKE_KEY",$rest}"""))
        assertEquals("PROOF usage_error: Bad_Request1", word("""{"category":"Bad_Request1","message":"because $PROJECT",$rest}"""))
        for (bad in listOf("because", FAKE_KEY, PROJECT, keyShaped, "X".repeat(41), "", "INVALID\\nPROOF")) {
            assertEquals("PROOF usage_error: other", word("""{"err_code":"$bad $FAKE_KEY",$rest}"""), bad)
            if (bad != "because") assertEquals("PROOF usage_error: other", word("""{"category":"$bad",$rest}"""), bad)
        }
        for (body in listOf("because $FAKE_KEY", "[]", "{$rest}", "{\"err_code\":7}", "{\"err_code\":")) assertEquals("PROOF usage_error: other", word(body), body)
    }

    /** The two words about what is wrong come from our own lists, never from the body that they are looked for in. */
    private fun wordsOf(error: String, call: String = "requests"): List<String> {
        val keyShaped = "a1b2".repeat(10)
        val log = Log(page(entry(id(1), """["cut_1"]""", null)), refuse = call to 400, error = error.replace("@", "$FAKE_KEY $keyShaped $PROJECT ${id(1)} cut_1 sentence"))
        val said = placeOf(log)
        for (secret in listOf(FAKE_KEY, keyShaped, PROJECT, id(1), "cut_1", "sentence")) assertFalse(secret in said.joinToString(), secret)
        return said.takeLast(2).map { it.removePrefix("PROOF usage_") }
    }

    @Test
    fun refusedReadNamesTheParameter() {
        cases("cut_1")
        fun param(error: String) = wordsOf("$error required @").first()
        assertEquals("param: end", param("""{"err_code":"INVALID_QUERY_PARAMETER","err_msg":"field `end` is"}"""))
        assertEquals("param: start", param("""{"category":"C","message":"a query","details":"START is"}"""))
        assertEquals("param: limit", param("the 'limit' is"))
        assertEquals("param: page", param("""{"message":"\"page\" is"}"""))
        for (none in listOf("nothing", "started, append, page_size, unlimited", "`start` and `end`", "start=1&limit=2&page=0")) assertEquals("param: other", param(none), none)
        assertEquals("param: end", wordsOf("`end` is required @", call = "request").first(), "on an entry's own page too")
    }

    @Test
    fun refusedReadNamesTheReason() {
        cases("cut_1")
        fun reason(error: String) = wordsOf("`limit` $error @").last()
        for (text in listOf("missing", "is Required")) assertEquals("reason: required", reason(text), text)
        for (text in listOf("cannot parse", "error parsing", "failed to deserialize", "invalid type", "Invalid format", "invalid date")) assertEquals("reason: format", reason(text), text)
        for (text in listOf("out of range", "the maximum", "the minimum", "exceeds", "too large", "must be less than 5", "greater", "between 1 and 5")) {
            assertEquals("reason: range", reason(text), text)
        }
        for (text in listOf("is odd", "arranged", "failed to deserialize: missing")) assertEquals("reason: other", reason(text), text)
    }

    /** Deepgram may refuse a page past the end, so a page that is not full is the last one that is asked for. */
    @Test
    fun shortPageIsTheLast() {
        cases("cut_1")
        val log = Log(page(entry(id(1), """["cut_1"]""", "0.052")), later = emptyList())
        val (_, said) = printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }
        assertEquals(1, log.asked.count { "/requests?" in it }, "${log.asked}")
        assertTrue("PROOF s2_cut_1: status=200 usd=0.052" in said, "$said")
    }

    @Test
    fun fullPageAsksForOneMore() {
        cases("cut_1")
        val log = Log(entries(0, 1_000), later = listOf(page(entry(id(1_000), """["cut_1"]""", "0.052"))))
        val (_, said) = printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }
        assertEquals(2, log.asked.count { "/requests?" in it }, "${log.asked}")
        assertTrue("PROOF log_entries: 1001" in said && "PROOF s2_cut_1: status=200 usd=0.052" in said, "$said")
    }

    /** [count] entries of others from number [from] on, in a page whose answer says that it holds [limit], or does not say it. */
    private fun sized(limit: Int?, from: Int, count: Int) =
        entries(from, count).replace("\"limit\":1000,", if (limit == null) "" else "\"limit\":$limit,")

    /** How much a page holds is in the answer; Deepgram's own default is 10. */
    @Test
    fun pageSizeComesFromTheAnswer() {
        cases("cut_1")
        fun asked(vararg pages: String): Pair<Int, List<String>> {
            val log = Log(pages.first(), later = pages.drop(1))
            val said = printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }.second
            return log.asked.count { "/requests?" in it } to said.filter { "log_entries" in it }
        }
        assertEquals(3 to listOf("PROOF log_entries: 5"), asked(sized(2, 0, 2), sized(2, 2, 2), sized(2, 4, 1)))
        assertEquals(2 to listOf("PROOF log_entries: 10"), asked(sized(null, 0, 10), sized(null, 10, 0)), "a full page of the default size")
        assertEquals(1 to listOf("PROOF log_entries: 9"), asked(sized(null, 0, 9)))
    }

    /** A list that was cut short would turn a paid request into an absent one, so a log without an end is no result. */
    @Test
    fun logWithoutAnEndIsNoResult() {
        cases("cut_1")
        for ((name, pages) in listOf("always new" to List(60) { sized(1, it, 1) }, "always the same" to List(60) { sized(1, 0, 1) })) {
            val log = Log(pages.first(), later = pages.drop(1))
            assertEquals(1 to listOf("PROOF usage_log: failed", "PROOF error: IOException"), printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }, name)
            assertEquals(50, log.asked.count { "/requests?" in it }, name)
        }
    }

    /** The two lines that tell a log without amounts from a reader that does not find them. [details] is what the own page of `cut_2` holds. */
    private fun shapeOf(details: String?): List<String> {
        val own = if (details == null) """{"request":{"request_id":"${id(1)}","response":null}}""" else """{"request":{"request_id":"${id(1)}","response":{"code":200,"details":$details}}}"""
        val log = Log(page(entry(id(0), """["not-ours"]""", "0.01"), entry(id(1), """["cut_2"]""", null)), single = mapOf(id(1) to own))
        val (code, said) = printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }
        assertEquals(0, code)
        return said.filter { "log_amounts" in it || "log_detail" in it }.map { it.removePrefix("PROOF ") }
    }

    @Test
    fun readSaysWhetherTheLogHasAmounts() {
        cases("cut_1", "cut_2") // the first one is not in the log
        assertEquals(listOf("log_amounts: 1", "log_detail_fields: method,tags,usd_total"), shapeOf("""{"usd_total":0.05,"tags":["cut_2"],"method":"sync"}"""))
        assertEquals(listOf("log_amounts: 2", "log_detail_fields: usd"), shapeOf("""{"usd":0}"""))
        assertEquals(listOf("log_amounts: 1", "log_detail_fields: usd"), shapeOf("""{"usd":"0.05"}"""), "an amount in another form is seen by its name")
        for (nothing in listOf(null, "{}", "[]", "7")) assertEquals(listOf("log_amounts: 1", "log_detail_fields: none"), shapeOf(nothing), "$nothing")
    }

    /** Names only, and only names with the shape of a field: a value, a tag, an id or a key can stand on either side of the colon. */
    @Test
    fun detailFieldsAreNamesOnly() {
        cases("cut_1", "cut_2")
        val keyShaped = "a1b2".repeat(10)
        val secrets = listOf(FAKE_KEY, keyShaped, PROJECT, id(1), "cut_2", "sentence")
        val said = shapeOf(secrets.joinToString(",", """{"method":"$FAKE_KEY $keyShaped","models":["cut_2","$PROJECT"],"config":{"inside":"sentence"},""", "}") { """"$it x":"${id(1)}"""" })
        assertEquals("log_detail_fields: config,method,models,other", said.lastOrNull())
        for (secret in secrets + "inside") assertFalse(secret in said.joinToString(), secret)
        for (name in listOf(keyShaped, "cut_2", "Usd", "x".repeat(31), "", "a b", "usd\\nPROOF")) assertEquals("log_detail_fields: other", shapeOf("{\"$name\":1}").last(), name)
        val many = ('a'..'z').map { "$it" } + ('a'..'z').map { "z_$it" }
        assertEquals("log_detail_fields: " + many.sorted().take(30).joinToString(","), shapeOf(many.reversed().joinToString(",", "{", "}") { "\"$it\":1" }).last())
    }

    private fun fieldLines(log: Log): List<String> =
        printed { usage("s2", key, dir, UsageLookup(log.base), ledger) }.second.filter { "_fields: " in it }.map { it.removePrefix("PROOF log_") }

    /** A refused request may have no details, so the names come from one that Deepgram answered with 200: a case, or else any entry. */
    @Test
    fun fieldNamesComeFromARequestThatWorked() {
        cases("cut_1", "dropped_1")
        val refused = entry(id(1), """["cut_1"]""", null, code = "422")
        val foreign = entry(id(2), """["not-ours"]""", null)
        val worked = entry(id(3), """["dropped_1"]""", null)
        val workedPage = """{"request_id":"${id(3)}","cost_total":1,"response":{"code":200,"price":{"inside":1},"details":{"method":"sync"}}}"""
        fun own(three: String) = mapOf(
            id(1) to """{"request":{"request_id":"${id(1)}","refused":1,"response":null}}""",
            id(2) to """{"request":{"request_id":"${id(2)}","foreign":1,"response":{"code":200}}}""",
            id(3) to three,
        )
        val expected = listOf("entry_fields: cost_total,other,response", "response_fields: code,details,price", "detail_fields: method")
        assertEquals(expected, fieldLines(Log(page(refused, foreign, worked), own("""{"request":$workedPage}"""))))
        assertEquals(expected, fieldLines(Log(page(refused, foreign, worked), own(workedPage))), "a page that does not wrap its entry")
        assertEquals(
            listOf("entry_fields: foreign,other,response", "response_fields: code", "detail_fields: none"), fieldLines(Log(page(refused, foreign), own(workedPage))), "no case has 200",
        )
        assertEquals(listOf("entry_fields: none", "response_fields: none", "detail_fields: none"), fieldLines(Log(page(refused), own(workedPage))), "nothing has 200")
    }

    /** The same rule for the names on all three levels, and `request_id` is a word that no output holds ([keyNeverPrinted]). */
    @Test
    fun namesOnEveryLevelAreNamesOnly() {
        cases("cut_1")
        val keyShaped = "a1b2".repeat(10)
        val secrets = listOf(FAKE_KEY, keyShaped, PROJECT, id(1), "cut_1", "/v1/listen", "sentence")
        val bad = secrets.joinToString(",") { """"$it":"$it"""" }
        val own = """{"request":{"request_id":"${id(1)}","path":"/v1/listen?tag=cut_1",$bad,"response":{"code":200,"message":"sentence $keyShaped",$bad,"details":{"usd":null,$bad}}}}"""
        val said = printed { usage("s2", key, dir, UsageLookup(Log(page(entry(id(1), """["cut_1"]""", null)), mapOf(id(1) to own)).base), ledger) }.second
        // "sentence" has the shape of a field's name, so it is printed as one; everything else is not.
        assertEquals(
            listOf("PROOF log_entry_fields: other,path,response,sentence", "PROOF log_response_fields: code,details,message,other,sentence", "PROOF log_detail_fields: other,sentence,usd"),
            said.filter { "_fields: " in it },
        )
        val text = said.joinToString("\n").replace("s2_cut_1", "")
        for (secret in secrets - "sentence" + "request_id") assertFalse(secret in text, secret)
    }

    // ---- S-4 and the command line

    /** D-07: a run over 420 s, a 504 or a lost answer means 30-minute cores. */
    @Test
    fun coreLengthFollowsTheKillRule() {
        fun go(vararg runs: SpeedRun?): Pair<Int, List<String>> {
            val left = ArrayDeque(runs.toList())
            return printed { runBlocking { speed("s4") { left.removeFirst() } } }
        }
        fun run(wallMs: Long, status: Int = 200, lost: Boolean = false) = SpeedRun(wallMs, status, lost, 3_600_520, 3_600_500, 10_495, 2)
        val (code, said) = go(run(287_400), run(420_000), run(300_000))
        assertEquals(0, code)
        assertEquals(
            listOf(
                "PROOF s4a wall_s: 287.400", "PROOF s4a status: 200 lost=no", "PROOF s4a sent_ms: 3600520", "PROOF s4a reported_ms: 3600500",
                "PROOF s4a words: 10495", "PROOF s4a speakers: 2",
            ),
            said.take(6),
        )
        assertEquals(listOf("PROOF slowest_s: 420.000", "PROOF core_ms: 3300000"), said.takeLast(2))
        for (bad in listOf(run(420_001), run(1_000, status = 504), run(1_000, lost = true), run(1_000, status = 0, lost = true))) {
            assertEquals("PROOF core_ms: 1800000", go(run(1_000), bad, run(1_000)).second.last(), "$bad")
        }
        // A run that measured nothing ends the mode: no core length, and nothing more is sent.
        val (failed, half) = go(run(1_000), null, run(1_000))
        assertEquals(1, failed)
        assertEquals("PROOF s4b measured: no", half.last())
        assertTrue(half.none { "core_ms" in it || "s4c" in it })
    }

    /** The whole way of mode `speed` without a key: each run has a folder of its own, asks the ledger, and nothing is sent. */
    @Test
    fun speedRunsStandAlone() {
        val audio = Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg")
        val asked = CopyOnWriteArrayList<String>()
        val (code, said) = printed {
            runBlocking { speed("s4") { name -> asked += name; measure(name, audio, keylessPlatform(dir.resolve(name)), ledger) } }
        }
        assertEquals(1, code)
        assertEquals(listOf("s4a"), asked, "without a key the first run measures nothing, and the others are not started")
        assertTrue("PROOF s4a state: BLOCKED" in said && "PROOF s4a error: AUTH" in said, "$said")
        assertTrue(Files.exists(dir.resolve("s4a").resolve("vault.db")))
        assertEquals(1, lines())

        // What the rows of a run say about a lost answer and a timeout, whatever its last status is.
        val folder = Files.createDirectories(dir.resolve("rows"))
        val rows = { sql: String -> assertEquals(0, ProcessBuilder("sqlite3", folder.resolve("vault.db").toString(), sql).start().waitFor()) }
        rows("CREATE TABLE provider_request(state, httpStatus); INSERT INTO provider_request VALUES('DONE', 200);")
        assertEquals(false to false, lostOrTimedOut(folder))
        rows("INSERT INTO provider_request VALUES('LOST', NULL);")
        assertEquals(true to false, lostOrTimedOut(folder))
        rows("INSERT INTO provider_request VALUES('FAILED', 504);")
        assertEquals(true to true, lostOrTimedOut(folder))
    }

    @Test
    fun modesTakeTheirArguments() {
        for ((mode, rest) in listOf("billing" to listOf("f.ogg"), "billing" to listOf("f.ogg", "dropped"), "usage" to emptyList(), "speed" to listOf("f.ogg"))) {
            assertTrue(fits(mode, rest), "$mode $rest")
        }
        for ((mode, rest) in listOf(
            "billing" to emptyList(), "billing" to listOf("f.ogg", "other"), "billing" to listOf("f.ogg", "cut", "x"), "usage" to listOf("x"),
            "speed" to emptyList(), "speed" to listOf("f.ogg", "hi"), "other" to emptyList(), null to emptyList(),
        )) assertFalse(fits(mode, rest), "$mode $rest")
    }

    /** What the probe sends is what the app sends: the audio stream alone, rebuilt, never Plaud's second stream (D-03). */
    @Test
    fun uploadIsTheAppsOwnShape() {
        val source = Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg")
        val (upload, ms) = uploadOf(source)
        assertEquals(2_002, ms)
        assertEquals("OggS", upload.decodeToString(0, 4))
        assertTrue("PLAUD.AI" in Files.readAllBytes(source).toString(Charsets.ISO_8859_1), "control: the source has the second stream")
        assertFalse("PLAUD.AI" in upload.toString(Charsets.ISO_8859_1))
    }

    private fun keylessPlatform(folder: Path) = DesktopPlatform(
        dataDir = folder,
        secretStore = object : SecretStore {
            override suspend fun get(key: SecretKey) = SecretRead.Missing
            override suspend fun put(key: SecretKey, value: String) = error("nothing is stored here")
            override suspend fun remove(key: SecretKey) = Unit
        },
        driveClientId = "",
    )

    private fun cases(vararg names: String) = Files.writeString(
        dir.resolve(CASES),
        names.joinToString("") { n -> n.split('_').let { (kind, number) -> "$kind $number $n 52000 2026-12-29\n" } },
    )

    /**
     * Deepgram's management API with one project and one page of its log. With [later] there are more pages, and a page after the last one
     * is answered with 400; without it such a page is empty. [error] is the body of every refusal: it quotes the key and the project,
     * as a provider's error may.
     */
    private inner class Log(
        page: String,
        single: Map<String, String> = emptyMap(),
        refuse: Pair<String, Int>? = null,
        later: List<String>? = null,
        error: String = "$FAKE_KEY $PROJECT",
    ) {
        val asked = CopyOnWriteArrayList<String>()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { x ->
                asked += x.requestURI.toString()
                val path = x.requestURI.path
                val number = Regex("[?&]page=(\\d+)").find(x.requestURI.toString())?.groupValues?.get(1)?.toInt() ?: 0
                val (kind, text) = when {
                    path == "/v1/projects" -> "projects" to """{"projects":[{"project_id":"$PROJECT","name":"p"}]}"""
                    path == "/v1/projects/$PROJECT/requests" -> "requests" to if (number == 0) page else if (later == null) page() else later.getOrNull(number - 1)
                    else -> "request" to single[path.substringAfterLast('/')].orEmpty()
                }
                val status = when {
                    x.requestMethod != "GET" || x.requestHeaders.getFirst("Authorization") != "Token $FAKE_KEY" -> 400
                    refuse?.first == kind -> refuse.second
                    text == null -> 400
                    text.isEmpty() -> 404
                    else -> 200
                }
                val bytes = (if (status == 200) text!! else error).encodeToByteArray()
                x.sendResponseHeaders(status, bytes.size.toLong())
                x.responseBody.write(bytes)
                x.close()
            }
            start()
        }
        val base = URI("http://127.0.0.1:${server.address.port}")

        init {
            open += AutoCloseable { server.stop(0) }
        }
    }

    private companion object {
        /**
         * Where every server here listens. Without an address a server listens on all of them, and macOS then also gives out a port on which
         * another program (a Gradle daemon) listens on 127.0.0.1 alone: that program gets the connection, and the server never hears of it.
         */
        val LOCAL: InetAddress = InetAddress.getByName("127.0.0.1")
        const val FAKE_KEY = "not-a-real-key-0123456789" // pragma: allowlist secret (synthetic)
        const val STORE_WORD = "only-for-this-test" // pragma: allowlist secret (synthetic)
        const val PROJECT = "11111111-2222-3333-4444-555555555555"
        fun id(n: Int) = "aaaaaaaa-0000-0000-0000-00000000000$n"
    }
}
