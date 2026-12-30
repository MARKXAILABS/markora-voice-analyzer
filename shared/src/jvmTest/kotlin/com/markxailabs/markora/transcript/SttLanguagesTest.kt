package com.markxailabs.markora.transcript

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** D-14: what "Other language…" offers, and what is asked of Deepgram for each. */
class SttLanguagesTest {
    /** The base codes of Nova-3 as 03-RESEARCH.md pins them. It names no language that only Nova-2 has. */
    private val nova3 = (
        "ab ady af ak am ar as az be bg bn brx bs ca ckb cs cy da dav de dv el en es et eu fa fi fr fy gl gu ha he hi hr hu hy id is it " +
            "ja ka kab kbd kk kln kmr kn ko kok ks ky lg lt luo lv mhr mk ml mn mr ms ne nl no nr or pa pl ps pt ro ru rw sat sd si sk sl " +
            "sq sr sv sw ta te th tl tn tr ug uk ur uz ve vi yo zh-CN zh-TW zu"
        ).split(' ')

    @Test
    fun listIsPinned() {
        val all = SttLanguages.ALL
        assertEquals(100, all.size)
        assertEquals(100, all.distinctBy { it.code }.size)
        assertEquals(100, all.distinctBy { it.name }.size, "two languages with one name cannot be told apart")
        assertEquals(nova3.toSet(), all.map { it.code }.toSet(), "nothing outside the list: diarize_model=v2 is not proven for Nova-2")
        assertEquals(all.map { it.name }.sorted(), all.map { it.name }, "in the order a person looks for them")
        for (l in all) assertTrue(Regex("[A-Z][A-Za-z]+( [A-Z][a-z]+)?( \\([A-Z][a-z]+\\))?").matches(l.name), "${l.code} is named in English: ${l.name}")

        // A wrong name would pay for a transcript in the wrong language, so the names are held against another source, the JDK's.
        val ours = mapOf(
            "bn" to "Bengali", "dv" to "Dhivehi", "kmr" to "Northern Kurdish", "lg" to "Luganda", "mhr" to "Eastern Mari", "nr" to "Southern Ndebele", "zh-CN" to "Chinese (Simplified)", "zh-TW" to "Chinese (Traditional)",
        )
        for (l in all) {
            val expected = ours[l.code] ?: Locale.forLanguageTag(l.code).getDisplayLanguage(Locale.ENGLISH)
            assertEquals(expected, l.name, l.code)
        }
    }

    @Test
    fun hintOnlyWithMulti() {
        assertEquals(
            "diarize_model=v2&language=multi&language_hint=en&language_hint=hi&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true",
            SttParams.query("multi"),
        )
        for (l in SttLanguages.ALL) {
            assertEquals(
                "diarize_model=v2&language=${l.code}&mip_opt_out=true&model=nova-3&punctuate=true&smart_format=true&utterances=true",
                SttParams.query(l.code), l.name,
            )
        }
    }
}
