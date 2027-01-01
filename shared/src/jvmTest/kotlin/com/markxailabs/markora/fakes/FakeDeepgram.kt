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
import kotlin.random.Random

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

    /** One word that [person] says, in the time of the recording. */
    class Said(val startMs: Long, val endMs: Long, val person: Int, val text: String)

    /**
     * What is said in the recording, by start; null = the short answer of [Act.Answer]. With it an answer holds what the packets of
     * the upload hold (see [hear]), so the recording must be a [SyntheticOgg] file, and a wrong cut shows as a wrong word.
     */
    @Volatile var said: List<Said>? = null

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
                    act.status == 200 -> (lastGranule(end) / 48_000.0).let { seconds ->
                        said?.let { hear(it, end, seconds, number, times = upload.sha256.hashCode()) } ?: answer(seconds, firstLabel = number % 2)
                    }
                    else -> ByteArray(0)
                }
                val headers = act.retryAfter?.let { headersOf(HttpHeaders.RetryAfter, it) } ?: headersOf()
                respond(content, HttpStatusCode.fromValue(act.status), headers)
            }
        }
    }

    /** Runs the upload, counts it, and gives its last bytes, or all of them when [said] is needed. An Exception in it is a broken connection, as in the real engine; an Error is a kill. */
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
        val keep = if (said == null) LONGEST_PAGE else Int.MAX_VALUE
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
            end = (end + buffer.copyOf(n)).let { it.copyOfRange(maxOf(0, it.size - keep), it.size) }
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

    /** A stretch of the upload whose packets follow each other in the recording. */
    private class Run(val uploadMs: Long, val sourceMs: Long, var ms: Long = 0)

    private fun runsOf(ogg: ByteArray): List<Run> {
        val runs = ArrayList<Run>()
        val page = ByteBuffer.wrap(ogg).order(ByteOrder.LITTLE_ENDIAN)
        var at = 0
        var uploadMs = 0L
        while (at < ogg.size) {
            val lacing = ogg[at + 26].toInt() and 0xFF
            var body = at + 27 + lacing
            val sound = page.getLong(at + 6) != 0L // not one of the two header pages
            for (i in 0 until lacing) {
                val size = ogg[at + 27 + i].toInt() and 0xFF
                check(size < 255) { "only short packets are read here" }
                if (sound) {
                    val packet = ogg.copyOfRange(body, body + size)
                    val ms = SyntheticOgg.frameOf(packet) / 48L
                    val sourceMs = SyntheticOgg.numberOf(packet) * ms
                    if (runs.lastOrNull()?.let { it.sourceMs + it.ms } != sourceMs) runs += Run(uploadMs, sourceMs)
                    runs.last().ms += ms
                    uploadMs += ms
                }
                body += size
            }
            at = body
        }
        return runs
    }

    /**
     * The words of [said] whose middle is in the upload [ogg]. As with the real one, no two answers agree: the people have other
     * numbers in each request, and all times of an answer are off by up to 150 ms, those of a word by up to 20 ms more, in the
     * order they were said. The same upload is always heard at the same times ([times]). A pause of 800 ms ends an utterance.
     */
    private fun hear(said: List<Said>, ogg: ByteArray, seconds: Double, number: Int, times: Int): ByteArray {
        val labels = (0..(said.maxOfOrNull { it.person } ?: 0)).shuffled(Random(number))
        val random = Random(times)
        val off = random.nextLong(-150, 151)
        val json = StringBuilder("""{"metadata":{"duration":$seconds},"results":{"utterances":[""")
        var latest = 0L
        var lastEnd = -1L
        for (run in runsOf(ogg)) for (word in said) {
            if ((word.startMs + word.endMs) / 2 !in run.sourceMs until run.sourceMs + run.ms) continue
            fun heard(ms: Long) = ms.coerceIn(run.sourceMs, run.sourceMs + run.ms) - run.sourceMs + run.uploadMs + off + random.nextLong(-20, 21)
            val start = maxOf(latest, heard(word.startMs))
            val end = maxOf(start, heard(word.endMs))
            json.append(if (lastEnd < 0) """{"words":[""" else if (start - lastEnd >= 800) """]},{"words":[""" else ",")
            json.append("""{"word":"${word.text}","start":${start / 1000.0},"end":${end / 1000.0},"speaker":${labels[word.person]}}""")
            latest = start
            lastEnd = maxOf(lastEnd, end)
        }
        return json.append(if (lastEnd < 0) "]}}" else "]}]}}").toString().encodeToByteArray()
    }

    companion object {
        private const val LONGEST_PAGE = 65_307

        /**
         * Talk of [durationMs] in turns of 4 to 6 s: words of 150 to 450 ms, each a text of its own, pauses under 120 ms, and up to
         * 1 s between two turns, but in every second hour no more than between two words, so that no part finds a gap to cut in. [who] says whose turn begins at a moment, given its number too; null = nobody's.
         */
        fun talk(durationMs: Long, seed: Int = 1, who: (startMs: Long, turn: Int) -> Int?): List<Said> = buildList {
            val random = Random(seed)
            var at = 0L
            var turn = 0
            while (true) {
                val person = who(at, turn++)
                val end = at + random.nextLong(4_000, 6_001)
                while (at < end) {
                    val word = at + random.nextLong(150, 451)
                    if (word > durationMs) return@buildList
                    if (person != null) add(Said(at, word, person, "w$size"))
                    at = word + random.nextLong(120)
                }
                if (at / 3_600_000 % 2 == 0L) at += random.nextLong(1_000)
            }
        }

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
