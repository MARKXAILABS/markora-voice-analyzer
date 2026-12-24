package com.markxailabs.markora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppThemeTest {
    private val themes = mapOf("light" to LightColors, "dark" to DarkColors)

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun ColorScheme.grounds() = mapOf(
        "surface" to surface,
        "background" to background,
        "surfaceContainerLowest" to surfaceContainerLowest,
        "surfaceContainerLow" to surfaceContainerLow,
        "surfaceContainer" to surfaceContainer,
        "surfaceContainerHigh" to surfaceContainerHigh,
        "surfaceContainerHighest" to surfaceContainerHighest,
    )

    @Test fun readTextMeets4point5OnEverySurface() {
        val misses = themes.flatMap { (t, s) ->
            listOf("onSurface" to s.onSurface, "onSurfaceVariant" to s.onSurfaceVariant).flatMap { (ink, c) ->
                s.grounds().mapNotNull { (g, bg) -> contrast(c, bg).takeIf { it < 4.5 }?.let { "$t $ink on $g = $it" } }
            }
        }
        assertTrue(misses.isEmpty(), misses.joinToString("\n"))
    }

    @Test fun glyphTintsAndBoundariesMeet3OnEverySurface() {
        val misses = themes.flatMap { (t, s) ->
            listOf("primary" to s.primary, "error" to s.error, "outline" to s.outline, "onSurfaceVariant" to s.onSurfaceVariant)
                .flatMap { (ink, c) ->
                    s.grounds().mapNotNull { (g, bg) -> contrast(c, bg).takeIf { it < 3.0 }?.let { "$t $ink on $g = $it" } }
                }
        }
        assertTrue(misses.isEmpty(), misses.joinToString("\n"))
    }

    @Test fun fourSizesTwoWeightsCoverAllFifteenSlots() {
        val t = AppTypography
        val slots = listOf(
            t.displayLarge, t.displayMedium, t.displaySmall, t.headlineLarge, t.headlineMedium, t.headlineSmall,
            t.titleLarge, t.titleMedium, t.titleSmall, t.bodyLarge, t.bodyMedium, t.bodySmall,
            t.labelLarge, t.labelMedium, t.labelSmall,
        )
        assertEquals(15, slots.size)
        assertEquals(setOf(12.sp, 14.sp, 16.sp, 22.sp), slots.map { it.fontSize }.toSet())
        assertEquals(setOf(FontWeight.Normal, FontWeight.SemiBold), slots.map { it.fontWeight }.toSet())
    }

    @Test fun everyGlyphHasItsOwnPathData() {
        val getters = Glyphs::class.java.declaredMethods
            .filter { it.parameterCount == 0 && it.returnType == ImageVector::class.java && it.name.startsWith("get") }
        assertTrue(getters.size >= 39, "only ${getters.size} glyphs")
        val shapes = getters.associate { it.name to (it.invoke(Glyphs) as ImageVector).pathNodes() }
        assertTrue(shapes.values.all { it.isNotEmpty() }, "a glyph has no paths")
        val dupes = shapes.entries.groupBy({ it.value }, { it.key }).values.filter { it.size > 1 }
        assertTrue(dupes.isEmpty(), "glyphs share path data: $dupes")
    }

    private fun inkOf(label: String, dark: Boolean, destructive: Boolean, text: Boolean): Color {
        var ink = Color.Unspecified
        runComposeUiTest {
            setContent {
                AppTheme(darkTheme = dark) {
                    if (text) QuietTextButton({}, label, destructive = destructive)
                    else QuietButton({}, label, glyph = Glyphs.FileOpen, destructive = destructive)
                }
            }
            // The laid-out text's style carries the resolved ink (Text resolves LocalContentColor into it).
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            ink = layouts.single().layoutInput.style.color
        }
        return ink
    }

    @Test fun quietButtonsDrawOnSurfaceInk() {
        for ((t, s) in themes) {
            val dark = t == "dark"
            assertEquals(s.onSurface, inkOf("Import", dark, destructive = false, text = false), "$t QuietButton")
            assertEquals(s.error, inkOf("Remove key", dark, destructive = true, text = false), "$t destructive QuietButton")
            assertEquals(s.onSurface, inkOf("Cancel", dark, destructive = false, text = true), "$t QuietTextButton")
            assertEquals(s.error, inkOf("Remove", dark, destructive = true, text = true), "$t destructive QuietTextButton")
        }
    }

    @Test fun focusDrawsTwoDpPrimaryRingAndRestDrawsNone() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) {
                val src = remember { MutableInteractionSource() }
                Column {
                    Box(
                        Modifier.size(40.dp).testTag("cell").background(LightColors.surface)
                            .activeLanguage(src).focusable(interactionSource = src),
                    )
                    val rest = remember { MutableInteractionSource() }
                    Box(
                        Modifier.size(40.dp).testTag("rest").background(LightColors.surface)
                            .activeLanguage(rest).focusable(interactionSource = rest),
                    )
                }
            }
        }
        onNodeWithTag("cell").requestFocus()
        waitForIdle()
        val focused = onNodeWithTag("cell").captureToImage().toPixelMap()
        assertEquals(LightColors.primary, focused[0, focused.height / 2], "focus ring at the edge")
        assertEquals(LightColors.surface, focused[focused.width / 2, focused.height / 2], "no fill inside")
        val rest = onNodeWithTag("rest").captureToImage().toPixelMap()
        assertEquals(LightColors.surface, rest[0, rest.height / 2], "no boundary at rest")
    }

    @Test fun selectedRailIsPrimaryOnTheStartEdge() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = true) {
                Box(Modifier.size(40.dp).testTag("row").background(DarkColors.surface).selectedRail())
            }
        }
        val px = onNodeWithTag("row").captureToImage().toPixelMap()
        assertEquals(DarkColors.primary, px[0, px.height / 2])
        assertEquals(DarkColors.surface, px[px.width - 1, px.height / 2])
    }
}
