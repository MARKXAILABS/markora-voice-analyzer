package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.audio.OggOpusWriter
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.SttPrice
import java.io.IOException
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** What the app holds back until the request is marked as sent (#c-06-http). */
internal const val HELD_BYTES = 65_536

/** Spike S-2: one line per case that was carried out, in the run's folder. The tags are how [usage] finds the cases again. */
internal const val CASES = "billing-cases.txt"

/** How a request breaks. */
internal enum class Break {
    /** Half of the upload, then the connection is closed. */
    CUT,

    /** The whole upload, then the connection is closed at once: the answer is lost. */
    DROPPED,

    /** Everything but the last 64 KB, then silence. */
    STALLED,
    ;

    val word = name.lowercase()
}

/** A connection: [io] is what is spoken over, [tcp] is what is closed. The same without TLS. */
internal class Wire(val tcp: Socket, val io: Socket = tcp)

/** TLS to [host], whose certificate has to carry that name. */
internal fun tlsWire(host: String, port: Int, tls: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory): Wire {
    val tcp = Socket()
    try {
        tcp.connect(InetSocketAddress(host, port), CONNECT_MS)
        tcp.soTimeout = CONNECT_MS // for the handshake
        val io = tls.createSocket(tcp, host, port, true) as SSLSocket
        // An SSLSocket does not compare the name by itself, and the key goes out next.
        io.sslParameters = io.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        io.startHandshake()
        return Wire(tcp, io)
    } catch (e: Exception) {
        tcp.close()
        throw e
    }
}

private const val CONNECT_MS = 60_000

/** What left, and for a stalled upload what came back: a status, `closed` or `nothing`. */
internal class Sent(val bytes: Int, val seen: String? = null)

/**
 * Sends one request to Deepgram and breaks it on purpose. It writes the request itself, because the app's client is built never to
 * do these things. The test source set is the only place for it (T-03-08-2): nothing that ships can call it.
 *
 * ponytail: a write has no time limit of its own; TCP gives up on a dead connection by itself.
 */
internal class BillingProbe(private val connect: () -> Wire = { tlsWire(HOST, 443) }, private val stallMs: Long = 60_000) {
    /** An [IOException] means that the request did not get as far as [kind] says, so it is no case. */
    fun send(kind: Break, key: Secret, tag: String, body: ByteArray): Sent {
        val upTo = when (kind) {
            Break.CUT -> body.size / 2
            Break.DROPPED -> body.size
            Break.STALLED -> maxOf(0, body.size - HELD_BYTES)
        }
        val wire = connect()
        // Only the TCP socket is closed: no TLS goodbye, as when the app is killed. What was written before still arrives.
        wire.tcp.use { tcp ->
            val out = wire.io.getOutputStream()
            out.write(
                listOf(
                    "POST /v1/listen?${SttParams.DEFAULT_QUERY}&tag=$tag HTTP/1.1", "Host: $HOST", "Authorization: Token ${key.reveal()}",
                    "Content-Type: audio/ogg", "Content-Length: ${body.size}", "Connection: close", "", "",
                ).joinToString("\r\n").encodeToByteArray(),
            )
            out.write(body, 0, upTo)
            out.flush()
            val seen = if (kind == Break.STALLED) answer(wire.io) else null
            // Linux resets a connection that is closed with unread bytes (a TLS session ticket), and the end of the body would be lost.
            if (kind != Break.STALLED) tcp.getInputStream().run { skip(available().toLong()) }
            return Sent(upTo, seen)
        }
    }

    /** Reads up to the status and never further: an error body can quote the request. */
    private fun answer(io: Socket): String {
        val end = System.nanoTime() + stallMs * 1_000_000
        val line = StringBuilder()
        try {
            while (true) {
                STATUS.matchEntire(line)?.let { return it.groupValues[1] }
                val left = (end - System.nanoTime()) / 1_000_000
                if (left <= 0) return "nothing"
                io.soTimeout = left.toInt()
                val next = io.getInputStream().read()
                if (next < 0 || line.length > 12) return "closed"
                line.append(next.toChar())
            }
        } catch (_: SocketTimeoutException) {
            return "nothing"
        } catch (_: IOException) {
            return "closed"
        }
    }

    private companion object {
        const val HOST = "api.deepgram.com"
        val STATUS = Regex("HTTP/1\\.[01] (\\d{3})")
    }
}

/** The audio of [audio] as the app uploads it, one part and one stream (D-03), and its length in ms. */
internal fun uploadOf(audio: Path): Pair<ByteArray, Long> = OggOpusReader(audio).use { ogg ->
    val samples = ogg.lastGranule - ogg.startGranule - ogg.preSkip
    OggOpusWriter(ogg).rebuild(listOf(Span(SpanRole.CORE, 0, (samples + 47) / 48))) to samples / 48
}

internal class Case(val kind: Break, val number: Int, val tag: String, val microUsd: Long, val day: LocalDate)

private val CASE_LINE = Regex("(cut|dropped|stalled) (\\d{1,6}) ([A-Za-z0-9_-]+) (\\d{1,12}) (\\d{4}-\\d{2}-\\d{2})")

internal fun madeCases(folder: Path): List<Case> {
    val file = folder.resolve(CASES)
    if (!Files.exists(file)) return emptyList()
    return Files.readAllLines(file).map {
        val (kind, number, tag, price, day) = (CASE_LINE.matchEntire(it) ?: throw IOException("the list of cases")).destructured
        Case(Break.valueOf(kind.uppercase()), number.toInt(), tag, price.toLong(), LocalDate.parse(day))
    }
}

/**
 * Mode `billing`: two cases of each of [kinds]; the numbers go on from the cases in [folder]. The full price of a case is in the
 * ledger before its connection is opened, and a broken connection or the ledger's no ends the mode.
 */
internal fun billing(run: String, body: ByteArray, uploadMs: Long, kinds: List<Break>, key: Secret, folder: Path, ledger: SpendLedger, probe: BillingProbe): Int {
    Files.createDirectories(folder)
    val price = SttPrice.microUsd(uploadMs, "multi")
    var reserved = 0L
    var good = true
    for (kind in kinds + kinds) {
        val number = 1 + madeCases(folder).count { it.kind == kind }
        val name = "${run}_${kind.word}_$number"
        if (!ledger.reserve(run, uploadMs, price)) {
            say("stopped_by", "spend_ledger")
            good = false
            break
        }
        reserved += price
        val tag = "proof-$run-${kind.word}-$number-${UUID.randomUUID()}"
        try {
            val sent = probe.send(kind, key, tag, body)
            Files.writeString(folder.resolve(CASES), "${kind.word} $number $tag $price ${LocalDate.now(ZoneOffset.UTC)}\n", CREATE, APPEND)
            say("${name}_sent", "${sent.bytes}/${body.size}")
            sent.seen?.let { say("${name}_seen", it) }
        } catch (e: IOException) {
            say("${name}_failed", e::class.simpleName) // the message can hold an address
            good = false
            break
        }
    }
    saySpend(run, reserved, ledger)
    return if (good) 0 else 1
}

/**
 * Whether broken requests of one kind cost money, from the amounts in Deepgram's log; null is an entry that is missing or has no
 * amount. One amount above 0 means yes; a missing one is never read as free; no needs every one of them with 0.
 */
internal fun billed(usd: List<BigDecimal?>): String = when {
    usd.any { it != null && it.signum() > 0 } -> "yes"
    usd.isEmpty() || null in usd -> "unknown"
    else -> "no"
}
