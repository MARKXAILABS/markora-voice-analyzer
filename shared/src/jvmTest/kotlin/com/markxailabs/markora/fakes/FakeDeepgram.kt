package com.markxailabs.markora.fakes

import com.markxailabs.markora.audio.OggOpusReader
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.close
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/** The process is gone. An Error, so neither the job nor the runner catches it. */
class Killed(at: String) : Error("killed: $at")

/**
 * Deepgram behind a MockEngine, for everything that counts requests across restarts. It reads the upload as a stream, so a
 * break, a kill and the SENT mark meet a body that is only partly out. That needs a body well above the 1 MB that Ktor
 * buffers: use [plaudLike], about 4 MB.
 *
 * [requests] is what #c-05-ledger calls a request: an upload whose bytes reached the Content-Length. One that broke earlier
 * is only in [uploads]. (`LocalDeepgram` counts every POST; it judges the real engine.)
 *
 * What every test that uses it keeps to: a recording is under 30 minutes long unless the case names its length, so that its
 * run is one part, also once 03-11 cuts longer ones and runs these cases again.
 */
class FakeDeepgram {
    class Upload(val query: String, val length: Long, val contentType: String) {
        @Volatile var bytes = 0L
            internal set
        val complete: Boolean get() = bytes == length

        /** Of all bytes that arrived; written before the answer goes out. */
        @Volatile var sha256 = ""
            internal set
    }

    sealed interface Act {
        /** [body] null = two speakers and two words over the whole length that was sent. [before] holds the answer back. */
        class Answer(val status: Int = 200, val body: ByteArray? = null, val retryAfter: String? = null, val before: suspend () -> Unit = {}) : Act

        /** Takes the whole upload and never answers. */
        data object Drop : Act

        /** The connection breaks when this much of the upload has arrived. */
        class Break(val afterBytes: Long = 1_000_000) : Act

        /** The app dies when the whole upload is out. */
        data object Kill : Act
    }

    val uploads = CopyOnWriteArrayList<Upload>()
    val requests: Int get() = uploads.count { it.complete }
    private val script = ConcurrentLinkedQueue<Act>()

    /** What the next uploads meet, in order. After the last one every upload is answered well. */
    fun next(vararg acts: Act) {
        script += acts
    }

    val engine = MockEngine { req ->
        val body = req.body
        if (req.url.encodedPath != "/v1/listen" || body !is OutgoingContent.WriteChannelContent) return@MockEngine respond("", HttpStatusCode.NotFound)
        val upload = Upload(req.url.encodedQuery, body.contentLength ?: -1, "${body.contentType}")
        uploads += upload
        val number = uploads.size
        val act = script.poll() ?: Act.Answer()
        val end = receive(body, upload, limit = (act as? Act.Break)?.afterBytes)
        when (act) {
            is Act.Break -> throw IOException("connection reset")
            Act.Drop -> throw IOException("connection closed without an answer")
            Act.Kill -> throw Killed("after the whole upload")
            is Act.Answer -> {
                act.before()
                val content = when {
                    act.body != null -> act.body
                    act.status == 200 -> answer(seconds = lastGranule(end) / 48_000.0, firstLabel = number % 2)
                    else -> ByteArray(0)
                }
                val headers = act.retryAfter?.let { headersOf(HttpHeaders.RetryAfter, it) } ?: headersOf()
                respond(content, HttpStatusCode.fromValue(act.status), headers)
            }
        }
    }

    /** Runs the upload, counts it, and gives its last bytes. An Exception in it is a broken connection, as in the real engine; an Error is a kill. */
    private suspend fun receive(body: OutgoingContent.WriteChannelContent, upload: Upload, limit: Long?): ByteArray = coroutineScope {
        val wire = ByteChannel()
        val writer = async {
            try {
                body.writeTo(wire)
                wire.flushAndClose()
                null
            } catch (e: Throwable) {
                wire.close(e)
                e
            }
        }
        var end = ByteArray(0)
        val sha = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65_536)
        while (limit == null || upload.bytes < limit) {
            val n = try {
                wire.readAvailable(buffer, 0, buffer.size)
            } catch (_: Throwable) {
                break // the writer says why
            }
            if (n < 0) break
            sha.update(buffer, 0, n)
            upload.bytes += n
            end = (end + buffer.copyOf(n)).let { it.copyOfRange(maxOf(0, it.size - LONGEST_PAGE), it.size) }
        }
        upload.sha256 = sha.digest().toHexString()
        if (limit != null) {
            writer.cancel()
            wire.cancel(IOException("connection reset"))
        }
        when (val failure = if (limit != null) null else writer.await()) {
            null -> end
            is Error -> throw failure
            else -> throw IOException("the upload broke: ${failure::class.simpleName}")
        }
    }

    /** The samples in the file that ends with [end]: what its last page says. */
    private fun lastGranule(end: ByteArray): Long {
        val at = end.size - 14 downTo 0
        val page = at.firstOrNull { String(end, it, 4, Charsets.ISO_8859_1) == "OggS" } ?: return 0
        return ByteBuffer.wrap(end).order(ByteOrder.LITTLE_ENDIAN).getLong(page + 6)
    }

    /** The same two people get other numbers on the next request, as Deepgram's do. */
    private fun answer(seconds: Double, firstLabel: Int): ByteArray = """
        {"metadata":{"duration":$seconds},"results":{"utterances":[{"words":[
         {"word":"hello","punctuated_word":"Hello","start":0.1,"end":0.4,"speaker":$firstLabel},
         {"word":"there","punctuated_word":"there.","start":0.5,"end":0.9,"speaker":${1 - firstLabel}}]}]}}
    """.trimIndent().encodeToByteArray()

    companion object {
        private const val LONGEST_PAGE = 65_307

        /** An Ogg/Opus file of [bytes] or a little more; each [seed] gives other audio. 4 MB are about 70 seconds. */
        fun plaudLike(seed: Int = 1, bytes: Int = 4 * 1024 * 1024): ByteArray {
            val out = ByteArrayOutputStream(bytes + LONGEST_PAGE)
            var seq = 0
            fun page(type: Int, granule: Long, packets: List<ByteArray>) {
                val lacing = packets.flatMap { p -> List(p.size / 255) { 255 } + p.size % 255 }
                val page = ByteBuffer.allocate(27 + lacing.size + packets.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN)
                    .put("OggS".encodeToByteArray()).put(0).put(type.toByte()).putLong(granule).putInt(seed).putInt(seq++).putInt(0).put(lacing.size.toByte())
                lacing.forEach { page.put(it.toByte()) }
                packets.forEach { page.put(it) }
                page.putInt(22, OggOpusReader.crc(0, page.array()))
                out.write(page.array())
            }
            val head = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
                .put("OpusHead".encodeToByteArray()).put(1).put(1).putShort(0).putInt(16_000).putShort(0).put(0)
            page(0x02, 0, listOf(head.array()))
            page(0, 0, listOf("OpusTags".encodeToByteArray() + ByteArray(8)))
            val packet = ByteArray(1_200) { (it * seed).toByte() }.also { it[0] = 0x08 } // one frame of 20 ms
            var granule = 0L
            while (out.size() < bytes) {
                granule += PACKETS * 960L
                page(if (out.size() + PACKETS * packet.size >= bytes) 0x04 else 0, granule, List(PACKETS) { packet })
            }
            return out.toByteArray()
        }

        private const val PACKETS = 50
    }
}
