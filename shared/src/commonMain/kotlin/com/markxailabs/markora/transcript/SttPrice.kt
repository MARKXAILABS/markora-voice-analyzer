package com.markxailabs.markora.transcript

/**
 * The only place with a transcription rate (D-05, #c-08-requests), in millionths of a US dollar per minute of uploaded audio.
 * Deepgram Nova-3, pre-recorded, pay as you go, as its pricing page showed them on 2026-12-28. A price made from them is
 * always shown as "about": what Deepgram charges is what counts.
 */
object SttPrice {
    /** `language=multi`: several languages in one recording. */
    const val MULTI_MICRO_USD_PER_MIN = 5_200L

    /** One named language. */
    const val ONE_LANGUAGE_MICRO_USD_PER_MIN = 4_300L

    /** What [uploadMs] of audio costs, rounded half up. [language] is a Deepgram code or `multi`. */
    fun microUsd(uploadMs: Long, language: String): Long {
        val rate = if (language == "multi") MULTI_MICRO_USD_PER_MIN else ONE_LANGUAGE_MICRO_USD_PER_MIN
        return (uploadMs * rate + 30_000) / 60_000
    }

    /** What is sent for a recording: its length, and the overlap once more for each part after the first. */
    fun uploadMsOf(durationMs: Long, coreMs: Long = CORE_MS): Long = durationMs + (partsTotal(0, durationMs, coreMs) - 1) * OVERLAP_MS

    /**
     * "about US$0.22": to the cent below a dollar, to ten cents from there on, and never less than a cent, because it is never
     * free. Adds nothing to [uploadMs]: a recording goes in through [uploadMsOf].
     */
    fun aboutUsd(uploadMs: Long, language: String): String {
        val micro = microUsd(uploadMs, language)
        val cents = ((micro + 5_000) / 10_000).coerceAtLeast(1)
        val shown = if (cents < 100) cents else (micro + 50_000) / 100_000 * 10
        return "about US$${shown / 100}.${(shown % 100).toString().padStart(2, '0')}"
    }

    /** What a whole recording costs, or null when its length is not known: no price is shown rather than a guess. */
    fun aboutUsdOf(durationMs: Long?, language: String): String? = durationMs?.takeIf { it > 0 }?.let { aboutUsd(uploadMsOf(it), language) }
}
