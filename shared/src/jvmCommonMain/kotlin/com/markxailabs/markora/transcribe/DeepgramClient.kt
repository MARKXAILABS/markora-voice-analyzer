package com.markxailabs.markora.transcribe

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.plaud.retryAfterMs
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.settings.ProviderKeys
import com.markxailabs.markora.settings.SaveResult
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import java.io.IOException

/** How one upload ended (#c-06-http). Whether it may be charged is not known here: that is the ledger's SENT mark. */
sealed interface ListenResult {
    /** A 2xx with its whole body. Not a data class: the bytes are transcript text and must not print. */
    class Answer(val status: Int, val bytes: ByteArray) : ListenResult {
        override fun toString() = "Answer(status=$status, size=${bytes.size})"
    }

    /** Any other status. Its body is never read: a provider can echo the key or the request in it (D-20). */
    data class Http(val status: Int, val retryAfterMs: Long?) : ListenResult

    /** A 2xx whose body passes the limit. It was paid, and sending again would give the same. */
    data object TooLarge : ListenResult

    /** No whole answer arrived: no connection, a timeout, a drop, or a failed SENT mark. */
    data object Broken : ListenResult

    /** No key, or one that cannot be an HTTP header. Nothing was sent. */
    data object NoKey : ListenResult

    /**
     * No word about the stored key, so it is tried again soon and nothing is held: the key store is locked or unreachable, which is
     * never reported as "no key", and nothing was sent; or a 401 or 403 was for a key that another one has replaced since (D-06).
     */
    data object KeyUnreadable : ListenResult
}

/**
 * One upload to Deepgram, one [ListenResult] (D-06, D-20, T-03). It never sends again: every retry is the ledger's
 * decision. The address is a constant and the request goes through [Audience.DEEPGRAM_LISTEN], the only way to a socket.
 * One log line for each call, with status, size and error class only (#c-15-privacy).
 */
class DeepgramClient(
    private val http: HttpClients,
    private val keys: ProviderKeys,
    private val maxAnswerBytes: Long = MAX_ANSWER_BYTES,
) {
    /** The protocol of the last answer, `HTTP/1.1` or `HTTP/2.0`; null until one came. For [RunFacts] only: it is in no log and no row. */
    @Volatile
    var httpVersion: String? = null
        private set

    /**
     * Why nothing can be sent now, [ListenResult.NoKey] or [ListenResult.KeyUnreadable], or null when there is a key. Asked before
     * a row is opened: without a key there is no request to account for (#c-06-http).
     */
    suspend fun keyProblem(): ListenResult? {
        val key = keys.read(Provider.DEEPGRAM) ?: return noKey()
        return if (ProviderKeys.check(key.reveal()) == SaveResult.SAVED) null else ListenResult.NoKey
    }

    private suspend fun noKey(): ListenResult =
        if (keys.last4(Provider.DEEPGRAM) == KeyPresence.StorageUnavailable) ListenResult.KeyUnreadable else ListenResult.NoKey

    /**
     * [query] is the stored parameter string of the run; [tag] goes into the address only. [markSent] is called once,
     * before the last block of [body] can leave, in the engine's coroutine and not the caller's; when it throws, the upload stays
     * incomplete and the result is [ListenResult.Broken].
     */
    suspend fun listen(query: String, tag: String, body: UploadBody, markSent: suspend () -> Unit): ListenResult {
        var error: String? = null
        val result = try {
            send(query, tag, body, markSent)
        } catch (e: IOException) {
            error = e::class.simpleName
            ListenResult.Broken
        } catch (e: IllegalArgumentException) {
            // The key cannot be an HTTP header, so nothing was sent. The message can hold the whole key: class name only.
            error = e::class.simpleName
            ListenResult.NoKey
        }
        AppLog.event(
            "stt.client",
            "result" to result::class.simpleName,
            "status" to ((result as? ListenResult.Answer)?.status ?: (result as? ListenResult.Http)?.status),
            "bytes" to (result as? ListenResult.Answer)?.bytes?.size,
            "error" to error,
        )
        return result
    }

    private suspend fun send(query: String, tag: String, body: UploadBody, markSent: suspend () -> Unit): ListenResult {
        val key = keys.read(Provider.DEEPGRAM) ?: return noKey()
        return http.client(Audience.DEEPGRAM_LISTEN).preparePost("$LISTEN_URL?$query") {
            parameter("tag", tag)
            header(HttpHeaders.Authorization, "Token ${key.reveal()}")
            setBody(HeldUpload(body, markSent))
        }.execute { resp ->
            val status = resp.status.value
            httpVersion = resp.version.toString()
            // The user saved another key while this was on its way, and that act ends every hold: a hold for the old key would outlast it.
            if (status == 401 || status == 403) keys.read(Provider.DEEPGRAM)?.let { if (it.reveal() != key.reveal()) return@execute ListenResult.KeyUnreadable }
            if (status !in 200..299) return@execute ListenResult.Http(status, retryAfterMs(resp.headers[HttpHeaders.RetryAfter]))
            val channel = resp.bodyAsChannel()
            val bytes = channel.readBuffer(maxAnswerBytes + 1).readByteArray() // one byte over the limit is enough to know
            if (bytes.size > maxAnswerBytes) return@execute ListenResult.TooLarge
            // Ktor returns what it has when the connection breaks: half an answer must never be stored as a paid, whole one.
            channel.closedCause?.let { throw it as? IOException ?: IOException("answer cut: ${it::class.simpleName}") }
            ListenResult.Answer(status, bytes)
        }
    }

    companion object {
        const val LISTEN_URL = "https://api.deepgram.com/v1/listen"

        /** One hour of speech is about 4 MB of JSON (03-RESEARCH.md), so this is far above any real answer. */
        const val MAX_ANSWER_BYTES = 256L * 1024 * 1024
    }
}
