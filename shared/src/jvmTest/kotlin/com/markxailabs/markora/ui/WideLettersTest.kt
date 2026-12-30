package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The wide run of the screen tests is only worth something if every text is wide in it, and as wide on any system. */
@OptIn(ExperimentalTestApi::class)
class WideLettersTest {
    /** The system's own font differs from machine to machine; two families of one machine stand for that here. */
    @Test
    fun asWideInAnyFont() {
        for (family in listOf(FontFamily.Default, FontFamily.Monospace)) runSkikoComposeUiTest(Size(900f, 400f), Density(1f, 2f)) {
            setContent { AppTheme(darkTheme = false) { WideLetters(family = family) { Text(WIDE_WORD, style = MaterialTheme.typography.headlineSmall) } } }
            assertEquals(WIDE_EM * 44, layouts().single().multiParagraph.intrinsics.maxIntrinsicWidth, 1f, "$family") // 22 sp at a text size of 2.0
        }
    }

    @Test
    fun reachesWhatComponentsReadThemselves() = runSkikoComposeUiTest(Size(900f, 900f), Density(1f)) {
        setContent {
            AppTheme(darkTheme = false) {
                WideLetters {
                    Column(Modifier.size(900.dp)) {
                        QuietButton({}, "button")
                        QuietFilterChip(true, {}, "chip")
                        DropdownMenu(true, {}) { DropdownMenuItem({ Text("menu") }, {}) }
                    }
                    ConfirmDialog("title", "body", "safe", "confirm", {}, {})
                }
            }
        }
        waitForIdle()
        val shown = layouts().associateBy { it.layoutInput.text.text }
        assertEquals(setOf("button", "chip", "menu", "title", "body", "safe", "confirm"), shown.keys)
        for ((text, layout) in shown) {
            val style = layout.layoutInput.style
            assertTrue(style.letterSpacing.isEm && style.fontFamily == FontFamily.Default, "'$text' is not wide: $style")
        }
    }

    @Test
    fun saysWhichLettersFailed() {
        val e = assertFailsWith<AssertionError> { inBothLetters { wide -> assertTrue(!wide, "too wide") } }
        assertEquals("in wide letters: too wide", e.message)
    }

    private fun ComposeUiTest.layouts(): List<TextLayoutResult> =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().map { node ->
            mutableListOf<TextLayoutResult>().also { node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(it) }.single()
        }
}
