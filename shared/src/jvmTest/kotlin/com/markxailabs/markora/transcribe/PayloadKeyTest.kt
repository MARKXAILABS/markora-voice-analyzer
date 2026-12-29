package com.markxailabs.markora.transcribe

import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.spansJson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-02, C-04: the payload key says whether audio is already paid for. It is stored, so its value for the same audio,
 * spans and settings never changes. The two pinned keys are contract values, worked out outside this code.
 */
class PayloadKeyTest {
    private val sha = "ab".repeat(32)
    private val whole = listOf(Span(SpanRole.CORE, 0, 2_520_000))
    private val part = listOf(
        Span(SpanRole.SAMPLE, 60_000, 75_000),
        Span(SpanRole.OVERLAP, 3_180_000, 3_300_000),
        Span(SpanRole.CORE, 3_300_000, 6_600_000),
    )

    @Test
    fun pinnedVectors() {
        assertEquals("""[{"role":"CORE","srcStartMs":0,"srcEndMs":2520000}]""", spansJson(whole))
        assertEquals(
            "9f051055adbeed4736b86c8cbdfee68c3997d7e17a8dfb2d2b10bfab6990174a", // pragma: allowlist secret gitleaks:allow
            payloadKey(sha, whole, SttParams.DEFAULT_QUERY),
        )
        assertEquals(
            "2875f6ddaa67ad5f070b31890a182c5d258cc1d241ab56a281944558cd2e1501", // pragma: allowlist secret gitleaks:allow
            payloadKey(sha, part, SttParams.DEFAULT_QUERY),
        )
    }

    @Test
    fun tagNeverInTheKey() {
        for (language in listOf("multi", "hi", "en")) {
            val params = SttParams.query(language)
            assertTrue(params.split('&').none { it.startsWith("tag=") }, "$language: params hold no tag")
            val key = payloadKey(sha, whole, params)
            assertEquals(key, payloadKey(sha, whole, "$params&tag=one"), language)
            assertEquals(key, payloadKey(sha, whole, params.replace("&utterances", "&tag=two&utterances")), language)
        }
        // Everything else that is sent does change the key.
        val keys = listOf(
            payloadKey(sha, whole, SttParams.query("multi")),
            payloadKey(sha, whole, SttParams.query("hi")),
            payloadKey(sha, part, SttParams.query("multi")),
            payloadKey("cd".repeat(32), whole, SttParams.query("multi")),
        )
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test
    fun defaultQueryIsC2() {
        val root: Path = Paths.get(System.getProperty("markora.fixtures")).parent.parent
        val verdict = Files.readAllLines(root.resolve(".planning/phases/01-proof-gates-and-scaffold/evidence/G2-stt.md")).first()
        assertEquals(verdict.substringAfter('(').substringBefore(')'), SttParams.DEFAULT_QUERY)
        assertEquals(SttParams.DEFAULT_QUERY, SttParams.query("multi"))
        assertEquals(
            "diarize_model=v2&language=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true",
            SttParams.query("hi"),
        )
        for (q in listOf(SttParams.query("multi"), SttParams.query("hi"))) assertEquals(q.split('&').sorted(), q.split('&'))
    }
}
