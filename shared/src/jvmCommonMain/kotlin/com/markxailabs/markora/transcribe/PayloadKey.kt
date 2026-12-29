package com.markxailabs.markora.transcribe

import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.spansJson
import java.security.MessageDigest

/**
 * The name of what is sent and paid for (D-02, C-04): the audio, the stretches of it and the settings, never the
 * uploaded bytes. It is stored, and a changed value makes paid audio look unpaid, so two test vectors pin it.
 * [params] is a query of `SttParams`. `tag` differs on every request and names nothing that is paid for: should one
 * be in [params], it does not count.
 */
fun payloadKey(audioSha256: String, spans: List<Span>, params: String): String {
    val settings = params.split('&').filterNot { it.startsWith("tag=") }.joinToString("&")
    return MessageDigest.getInstance("SHA-256")
        .digest("v1|$audioSha256|${spansJson(spans)}|deepgram|$settings".toByteArray()).toHexString()
}
