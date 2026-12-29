package com.markxailabs.markora.transcript

/** What Deepgram is asked for (C-06, D-14). Pairs are sorted by key, then value: the query is part of the payload key. */
object SttParams {
    /** C2, the winner of the Phase 1 comparison: mixed Hindi and English. Pinned by a test to its evidence file. */
    const val DEFAULT_QUERY = "diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true" +
        "&model=nova-3&punctuate=true&smart_format=true&utterances=true"

    /** The query for a Deepgram language code. Hints only mean something with `multi`, so one language sends none. */
    fun query(language: String): String =
        if (language == "multi") DEFAULT_QUERY
        else DEFAULT_QUERY.split('&').filterNot { it.startsWith("language_hint=") }.joinToString("&")
            .replace("language=multi", "language=$language")
}
