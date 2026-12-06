package com.markxailabs.markora.core

/**
 * The one log seam (C-08, T-12). Field values: enum names, counts, sizes, durations, HTTP status, exception
 * class simple name, a 12-hex `sha256=` prefix. Never tokens, keys, presigned URLs, titles, file names,
 * Plaud/Drive ids, e-mails, raw provider bodies or exception messages. Hosts install their sink (02-11,
 * 02-12); tests install a capturing one. One recorded exception (WINDOWS #35): a Plaud `isError` tool reply's
 * text, redacted and cut to 200 chars by `PlaudMcpClient.redactToolText` (`FACT PLAUD <tool> error_text`).
 */
object AppLog {
    @Volatile
    var sink: (String) -> Unit = { System.err.println(it) }

    fun event(tag: String, vararg fields: Pair<String, Any?>) {
        sink(buildString {
            append(tag)
            for ((k, v) in fields) append(' ').append(k).append('=').append(v)
        })
    }

    /**
     * One measured fact for the evidence gates (C-01): the line `FACT <name>: <value>`. [value] follows the
     * field rules above (counts, enum words, key or field NAMES only); captured from the host's sink, never typed.
     */
    fun fact(name: String, value: String) {
        sink("FACT $name: $value")
    }
}
