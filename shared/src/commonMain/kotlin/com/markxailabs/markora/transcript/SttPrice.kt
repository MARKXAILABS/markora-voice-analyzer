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
}
