package com.markxailabs.markora.importer

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the whitespace collapse in [sanitiseTitle] to Unicode White_Space, exactly what the JVM's `(?U)\s` matched
 * before 02-12 replaced it (Android's ICU regex rejects `(?U)`; the device twin is SanitiseTitleDeviceTest).
 */
class SanitiseTitleSpacesTest {
    private val whiteSpace = Regex("(?U)\\s") // oracle only: the JVM's Unicode White_Space

    @Test
    fun nbspAndIdeographicSpaceCollapse() {
        assertEquals("Team sync notes", sanitiseTitle("Team sync　notes.m4a"))
        assertEquals("a b", sanitiseTitle("a   　 b"))
    }

    @Test
    fun everyWhiteSpaceCodePointCollapsesAndNothingElseDoes() {
        var spaces = 0
        for (cp in 0..0x10FFFF) {
            if (cp in 0xD800..0xDFFF) continue
            val s = String(Character.toChars(cp))
            if (!whiteSpace.matches(s)) continue
            spaces++
            val expected = if (Character.isISOControl(cp) && !Character.isWhitespace(cp)) "ab" else "a b" // U+0085 is dropped as a control
            assertEquals(expected, sanitiseTitle("a${s}b"), "U+%04X".format(cp))
        }
        assertEquals(25, spaces, "Unicode White_Space size")
        assertEquals("a​b", sanitiseTitle("a​b"), "zero-width space is not White_Space")
        assertEquals("a‍b", sanitiseTitle("a‍b"), "ZWJ stays")
    }
}
