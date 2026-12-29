package com.markxailabs.markora.transcribe

import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import java.io.DataInputStream
import java.io.InputStream

/** The audio of one part. [open] is called once and must give at least [length] bytes; its reads block. */
class UploadBody(val length: Long, val contentType: ContentType, val open: () -> InputStream)

/**
 * Streams [body] and keeps its last [HELD_BYTES] back until [markSent] returned (D-01, T-04). So a ledger row that still
 * says UPLOADING proves that Deepgram never had the whole file, and only then may it be sent again freely.
 *
 * It must stay a streamed content: OkHttp repeats a byte-array body by itself after a 408, a 503 or a dropped connection
 * (T-03), and each repeat is a paid request nobody asked for.
 */
internal class HeldUpload(private val body: UploadBody, private val markSent: suspend () -> Unit) : OutgoingContent.WriteChannelContent() {
    override val contentLength: Long get() = body.length
    override val contentType: ContentType get() = body.contentType

    override suspend fun writeTo(channel: ByteWriteChannel) {
        DataInputStream(body.open()).use { input ->
            val block = ByteArray(HELD_BYTES)
            val held = minOf(body.length, HELD_BYTES.toLong()).toInt()
            var ahead = body.length - held
            while (ahead > 0) {
                val n = minOf(ahead, HELD_BYTES.toLong()).toInt()
                input.readFully(block, 0, n)
                channel.writeFully(block, 0, n)
                ahead -= n
            }
            input.readFully(block, 0, held) // read first: a file that is too short breaks here, while the row is still UPLOADING
            channel.flush()
            markSent() // whatever it throws, the engine reports a broken upload (an IOException)
            channel.writeFully(block, 0, held)
        }
    }

    companion object {
        const val HELD_BYTES = 65_536
    }
}
