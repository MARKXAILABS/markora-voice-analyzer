package com.markxailabs.markora.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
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
        assertTrue(getters.size >= 49, "only ${getters.size} glyphs")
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

    /**
     * A button's sides are Material's own wherever its label fits beside them, and they give way before the label takes a
     * second row, down to 8 dp. Where that saves nothing they stay as they were.
     */
    @Test fun quietButtonSidesGiveWayToItsLabel() = runComposeUiTest {
        val label = "Back to current line"
        val room = mutableStateOf(1000.dp)
        val glyph = mutableStateOf<ImageVector?>(null)
        setContent { AppTheme(darkTheme = false) { Box(Modifier.requiredWidth(room.value)) { QuietButton({}, label, glyph.value) } } }
        fun box() = onNode(hasClickAction()).getUnclippedBoundsInRoot()
        fun text() = onNodeWithText(label, useUnmergedTree = true)
        fun sides(): List<Dp> = text().getUnclippedBoundsInRoot().let { listOf(it.left - box().left, box().right - it.right) }
        fun rows() = text().getUnclippedBoundsInRoot().let { ((it.bottom - it.top) / 20.dp).roundToInt() } // as drawn; a test is told another font's layout
        fun assertSides(expected: List<Dp>, what: String) =
            expected.zip(sides()).forEach { (e, s) -> assertEquals(e.value, s.value, 1f, "$what: the sides are ${sides()}") }
        for (icon in listOf(0.dp to null, 26.dp to Glyphs.Check)) { // an icon of 18 dp and its gap of 8
            glyph.value = icon.second
            room.value = 1000.dp
            waitForIdle()
            assertSides(listOf(24.dp + icon.first, 24.dp), "room enough")
            val natural = box().right - box().left
            for (less in listOf(0, 10, 20, 32)) {
                room.value = natural - less.dp
                waitForIdle()
                assertEquals(1, rows(), "$less dp less")
                assertSides(listOf(24.dp - (less / 2).dp + icon.first, 24.dp - (less / 2).dp), "$less dp less")
            }
            room.value = natural - 36.dp
            waitForIdle()
            assertEquals(2, rows(), "no side can save it")
            assertTrue(sides()[0] >= 23.dp + icon.first && sides()[1] >= 23.dp, "so it keeps them: ${sides()}")
        }
    }

    /** UI-SPEC S-3, M-03: with `reserveCheck` nothing beside the chip moves when it is switched, whatever its label. */
    @Test fun reserveCheckKeepsTheWidth() = runComposeUiTest {
        val labels = listOf("Skip silence", "Whole words", "Transcript in progress", "W")
        val on = mutableStateOf(false)
        val reserve = mutableStateOf(true)
        setContent {
            AppTheme(darkTheme = false) {
                Column { for (l in labels) QuietFilterChip(on.value, { on.value = !on.value }, l, reserveCheck = reserve.value) }
            }
        }
        fun bounds() = labels.map { onNodeWithText(it).getUnclippedBoundsInRoot() }.also { waitForIdle() }
        val off = bounds()
        onNodeWithText("Skip silence").performClick()
        waitForIdle()
        assertTrue(on.value)
        assertEquals(off, bounds(), "switching on moved an edge")
        for (l in labels) assertEquals(1, onAllNodesWithText(l, useUnmergedTree = true).fetchSemanticsNodes().size, "$l is said once")
        // Without it the chip grows by its check, so the comparison above is a real one.
        reserve.value = false
        waitForIdle()
        val grown = bounds()
        on.value = false
        waitForIdle()
        for ((a, b) in grown.zip(bounds())) assertTrue(a.right > b.right, "$a vs $b")
    }

    /** UI-SPEC S-3, M-04: chosen = check + weight 600. The 1 dp outline is there in both states and there is never a fill. */
    @Test fun quietFilterChipHasNoFill() {
        for ((t, s) in themes) for (reserve in listOf(false, true)) for (on in listOf(false, true)) runComposeUiTest {
            val what = "$t reserveCheck=$reserve selected=$on"
            setContent {
                AppTheme(darkTheme = t == "dark") {
                    Box(Modifier.background(s.surface).testTag("ground")) { QuietFilterChip(on, {}, "Whole words", reserveCheck = reserve) }
                }
            }
            val chip = onNodeWithText("Whole words")
            if (on) chip.assertIsSelected() else chip.assertIsNotSelected()
            val text = onNodeWithText("Whole words", useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val style = layouts.single().layoutInput.style
            assertEquals(if (on) FontWeight.SemiBold else FontWeight.Normal, style.fontWeight, what)
            assertTrue(contrast(style.color, s.surface) >= 4.5, "$what: label")

            val px = onNodeWithTag("ground").captureToImage().toPixelMap()
            val column = (0 until px.height).map { px[px.width / 2, it] }
            val top = column.indexOfFirst { it != s.surface }
            assertEquals(s.outline, column[top], "$what: border")
            assertEquals(s.surface, column[top + 1], "$what: 1 dp wide, no fill under it")
            assertEquals(s.outline, column.last { it != s.surface }, "$what: border below")
            // Left of the words: the check when chosen, the bare ground otherwise.
            val textLeft = text.getUnclippedBoundsInRoot().left.value.toInt()
            val inner = (top + 2 until px.height - top - 2).flatMap { y -> (4 until textLeft - 1).map { x -> px[x, y] } }
            assertEquals(on, inner.any { it != s.surface }, "$what: check drawn")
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
