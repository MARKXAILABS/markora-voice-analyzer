package com.markxailabs.markora.importer

import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device suite (02-12): [sanitiseTitle] must load and behave on Android's ICU regex engine exactly as on the JVM
 * (SanitiseTitleSpacesTest). A JVM-only pattern flag here crashed the app process on the Fold.
 */
@RunWith(AndroidJUnit4::class)
class SanitiseTitleDeviceTest {
    @Test
    fun nbspAndIdeographicSpaceCollapse() {
        assertEquals("Team sync notes", sanitiseTitle("Team sync　notes.m4a"))
        assertEquals("a b", sanitiseTitle("a   　 b"))
    }

    @Test
    fun everyWhiteSpaceCodePointCollapsesAndNothingElseDoes() {
        var spaces = 0
        for (cp in 0..0x10FFFF) {
            if (cp in 0xD800..0xDFFF || !UCharacter.hasBinaryProperty(cp, UProperty.WHITE_SPACE)) continue
            spaces++
            val expected = if (Character.isISOControl(cp) && !Character.isWhitespace(cp)) "ab" else "a b"
            assertEquals("U+%04X".format(cp), expected, sanitiseTitle("a${String(Character.toChars(cp))}b"))
        }
        assertEquals("Unicode White_Space size", 25, spaces)
        assertEquals("a​b", sanitiseTitle("a​b"))
        assertEquals("a‍b", sanitiseTitle("a‍b"))
    }
}
