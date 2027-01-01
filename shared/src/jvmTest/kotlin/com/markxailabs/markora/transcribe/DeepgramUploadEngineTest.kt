package com.markxailabs.markora.transcribe

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.LocalDeepgram
import com.markxailabs.markora.fakes.LocalDeepgram.Reply
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.ProviderKeys
import io.ktor.http.ContentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * T-03 and T-04 on the real OkHttp engine against [LocalDeepgram]: one call to [DeepgramClient.listen] is one request,
 * whatever the network does, and while the ledger row is not SENT the server cannot hold the whole file.
 * Bodies are 4 MB: Ktor buffers up to 1 MB, so a smaller one would hide what leaves when.
 */
class DeepgramUploadEngineTest {
    private val server = LocalDeepgram()
    private val store = InMemorySecretStore()
    private val sent = AtomicInteger()
    private val logged = CopyOnWriteArrayList<String>()
    private val savedSink = AppLog.sink

    @BeforeTest fun setUp() {
        AppLog.sink = { logged += it }
        runBlocking { store.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY) }
    }

    @AfterTest fun tearDown() {
        AppLog.sink = savedSink
        server.close()
    }

    private fun client(secrets: SecretStore = store, maxAnswerBytes: Long = MB) =
        DeepgramClient(HttpClients(server.engine), ProviderKeys(secrets), maxAnswerBytes)

    private fun listen(
        client: DeepgramClient = client(),
        bytes: ByteArray = AUDIO,
        length: Int = bytes.size,
        markSent: suspend () -> Unit = {},
    ): ListenResult = runBlocking {
        client.listen(QUERY, TAG, UploadBody(length.toLong(), OGG) { bytes.inputStream() }) {
            sent.incrementAndGet()
            markSent()
        }
    }

    /** What the server holds once its count stands still. On a slow machine this may be too low, never too high. */
    private suspend fun held(): Long = withTimeout(60_000) {
        var last = -1L
        while (true) {
            val now = server.requests.lastOrNull()?.bytes ?: 0
            if (now > MB && now == last) break
            last = now
            delay(300)
        }
        last
    }

    /** T-03: OkHttp alone gives up after 10 s. This is the one case that waits. */
    @Test
    fun waitsFifteenSeconds() {
        server.answer(Reply(body = "{\"ok\":1}".encodeToByteArray(), delayMs = 15_000))
        val r = assertIs<ListenResult.Answer>(listen())
        assertEquals(200, r.status)
        assertContentEquals("{\"ok\":1}".encodeToByteArray(), r.bytes)
        assertFalse("ok" in r.toString(), "an answer must not print its text")
        val seen = server.requests.single()
        assertEquals("POST /v1/listen?$QUERY&tag=$TAG", "${seen.method} ${seen.path}?${seen.query}")
        assertEquals("Token $SENTINEL_KEY", seen.headers["authorization"])
        assertEquals("audio/ogg", seen.headers["content-type"])
        assertEquals(AUDIO.size.toLong(), seen.contentLength)
        assertEquals(sha256(AUDIO), seen.sha256, "the audio arrived changed")
        assertEquals(1, sent.get())
    }

    /** On a fresh connection and on one that already served a request: OkHttp treats the second as worth another try. */
    @Test
    fun dropAfterBodyIsOneRequest() {
        server.answer(Reply(dropAfterBody = true))
        assertEquals(ListenResult.Broken, listen())
        assertEquals(1, server.requests.size, "fresh connection")

        val client = client()
        server.answer(Reply(), Reply(dropAfterBody = true))
        assertIs<ListenResult.Answer>(listen(client))
        assertEquals(ListenResult.Broken, listen(client))
        assertEquals(3, server.requests.size, "a connection used before")
        assertTrue(server.requests.all { it.complete })
        assertEquals(3, sent.get())
    }

    @Test
    fun status408IsOneRequest() {
        server.answer(Reply(status = 408))
        assertEquals(ListenResult.Http(408, null), listen())
        assertEquals(1, server.requests.size)
        assertEquals(1, sent.get())
    }

    @Test
    fun status503IsOneRequest() {
        server.answer(Reply(status = 503, retryAfter = "0")) // the one form of 503 that OkHttp repeats
        assertEquals(ListenResult.Http(503, 0), listen())
        assertEquals(1, server.requests.size)
        assertEquals(1, sent.get())
        server.answer(Reply(status = 429, retryAfter = "7"))
        assertEquals(ListenResult.Http(429, 7_000), listen())
        assertEquals(2, server.requests.size)
    }

    /** T-03-27-1: a proxy or a captive portal answers with a 3xx. Neither the audio nor the key goes where it points. */
    @Test
    fun redirectIsNotFollowed() {
        for (status in listOf(302, 307, 308)) {
            server.requests.clear()
            server.answer(Reply(status = status, location = "/elsewhere"), Reply())
            val r = listen()
            assertEquals(listOf("POST /v1/listen"), server.requests.map { "${it.method} ${it.path}" }, "$status")
            assertEquals(ListenResult.Http(status, null), r)
        }
        assertEquals(3, sent.get())
    }

    /** T-04: UPLOADING means Deepgram never had the whole file. */
    @Test
    fun sentBeforeLastBlock() {
        var atSent = -1L
        assertIs<ListenResult.Answer>(listen { atSent = held() })
        assertTrue(atSent in MB..AUDIO.size - LAST_BLOCK, "the server held $atSent of ${AUDIO.size} bytes before SENT was stored")
        assertEquals(1, sent.get())
        assertTrue(server.requests.single().complete)
    }

    /** A file shorter than the last block waits as a whole. */
    @Test
    fun shortBodyWaitsForSent() {
        var atSent = -1L
        val short = AUDIO.copyOf(1_000)
        assertIs<ListenResult.Answer>(listen(bytes = short) { delay(300); atSent = server.requests.lastOrNull()?.bytes ?: 0 })
        assertEquals(0, atSent)
        assertEquals(sha256(short), server.requests.single().sha256)
    }

    /** An IllegalArgumentException is thrown too: it must not be taken for a bad key. */
    @Test
    fun markSentFailureLeavesBodyIncomplete() {
        for (failure in listOf(IllegalStateException("db closed"), IllegalArgumentException("db closed"), java.io.IOException("disk full"))) {
            server.requests.clear()
            assertEquals(ListenResult.Broken, listen { held(); throw failure }, "$failure")
            val seen = server.requests.single()
            assertTrue(seen.uploadEnded.await(60, TimeUnit.SECONDS), "the server still waits for the upload")
            assertFalse(seen.complete)
            assertTrue(seen.bytes <= AUDIO.size - LAST_BLOCK, "${seen.bytes} bytes arrived")
        }
    }

    /** A file that is shorter than announced breaks while the row is still UPLOADING, so it costs nothing. */
    @Test
    fun shortFileBreaksBeforeSent() {
        assertEquals(ListenResult.Broken, listen(length = AUDIO.size + 1))
        assertEquals(0, sent.get())
        assertTrue(server.requests.none { it.complete })
    }

    @Test
    fun keyResultsAreTyped() {
        fun reads(r: SecretRead) = object : SecretStore by store {
            override suspend fun get(key: SecretKey) = r
        }
        assertEquals(ListenResult.NoKey, listen(client(InMemorySecretStore())))
        assertEquals(ListenResult.NoKey, listen(client(reads(SecretRead.Corrupt))))
        assertEquals(ListenResult.KeyUnreadable, listen(client(reads(SecretRead.Unavailable))))
        assertEquals(0, server.requests.size)
        assertEquals(0, sent.get())
    }

    /** It was paid, and sending again would give the same answer: so never [ListenResult.Broken]. */
    @Test
    fun tooLargeIsItsOwnResult() {
        server.answer(Reply(body = ByteArray(MB.toInt() + 1)))
        assertEquals(ListenResult.TooLarge, listen())
        assertEquals(1, server.requests.size)
        server.answer(Reply(body = ByteArray(MB.toInt())))
        assertEquals(MB.toInt(), assertIs<ListenResult.Answer>(listen()).bytes.size, "exactly the limit is an answer")
    }

    /** Half an answer stored as a whole one would never be asked for again. */
    @Test
    fun cutAnswerIsBroken() {
        server.answer(Reply(body = ByteArray(500_000), cutAnswer = true))
        assertEquals(ListenResult.Broken, listen())
        assertEquals(1, server.requests.size)
    }

    /** The first is refused by Ktor's header check, the second by OkHttp's; both messages can hold the whole key. */
    @Test
    fun badKeyCharactersNeverLogged() {
        for (bad in listOf("$SENTINEL_KEY\nx", "$SENTINEL_KEY\u200B")) {
            runBlocking { store.put(SecretKey.DEEPGRAM_KEY, bad) }
            val r = listen() // an exception that left the client would fail the test here
            assertEquals(ListenResult.NoKey, r, "a key that cannot be sent is no key")
            assertFalse(SENTINEL_KEY in r.toString())
        }
        assertEquals(0, server.requests.size)
        assertEquals(0, sent.get())
        assertNotNull(logged.find { "IllegalHeaderValueException" in it || "IllegalArgumentException" in it }, "the class name is logged: $logged")
        runBlocking { store.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY) }
        server.answer(Reply(status = 401, body = "bad key $SENTINEL_KEY".encodeToByteArray()), Reply(dropAfterBody = true), Reply())
        repeat(3) { listen() }
        assertEquals(5, logged.size, "one line for each call: $logged")
        for (word in listOf(SENTINEL_KEY, TAG, "api.deepgram.com", "mip_opt_out", "bad key")) {
            assertTrue(logged.none { word in it }, "a log line holds $word: $logged")
        }
    }

    private companion object {
        const val MB = 1L shl 20
        const val LAST_BLOCK = 65_536
        const val QUERY = "language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3"
        const val TAG = "0193-tag"
        val OGG = ContentType.parse("audio/ogg")
        val AUDIO = ByteArray(4 * MB.toInt()) { (it xor (it shr 9)).toByte() }

        fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    }
}
