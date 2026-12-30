package com.markxailabs.markora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

/**
 * Runs a screen test in this system's letters, then once more in letters as wide as the widest system font we may meet, so
 * a text that only fits here is found here and not on the Linux runner.
 *
 * How a new test uses it: `fun x() = inBothLetters { wide -> … setContent { AppTheme(dark) { WideLetters(wide) { Screen() } } } … }`,
 * with every check as it is, at the widths and text sizes that the UI-SPEC gives for that surface.
 */
fun inBothLetters(check: (wide: Boolean) -> Unit) {
    check(false)
    try {
        check(true)
    } catch (e: AssertionError) {
        throw AssertionError("in wide letters: ${e.message}", e)
    }
}

/** Dark or not, for a test over both themes: a theme changes no width, so the wide run needs one of them only. */
fun themesFor(wide: Boolean): List<Boolean> = if (wide) listOf(false) else listOf(false, true)

/**
 * Every text style of the theme with the space after each letter that makes [WIDE_WORD] [WIDE_EM] wide at weight 600, and
 * the samples of [WIDE_REGULAR] at least as wide as there at weight 400 ([oneSpace]: the space of weight 600 there too).
 * That holds whatever font [family] is on this system: a narrow font gets much space, one that wide by itself gets none.
 *
 * It stands inside [AppTheme], and reaches what a button, a chip, a dialog or a menu reads from the theme by itself. The
 * family is named, because without a name Compose tells a test the layout of a narrower font than the one it draws.
 *
 * ponytail: the space goes by the weight of the style. A text that makes a style of weight 400 bold by itself is 3 % short
 * of Verdana Bold; give such a text a style of its own if that ever matters.
 */
@Composable
fun WideLetters(on: Boolean = true, family: FontFamily = FontFamily.Default, oneSpace: Boolean = false, content: @Composable () -> Unit) {
    if (!on) return content()
    val measurer = rememberTextMeasurer()
    fun spacing(weight: FontWeight, samples: Map<String, Float>): TextUnit = samples.maxOf { (sample, target) ->
        val drawn = measurer.measure(sample, AppTypography.headlineSmall.copy(fontFamily = family, fontWeight = weight), softWrap = false)
        val em = with(drawn.layoutInput) { with(density) { style.fontSize.toPx() } }
        (target - drawn.multiParagraph.intrinsics.maxIntrinsicWidth / em) / sample.length
    }.coerceAtLeast(0f).em
    val bold = remember(measurer, family) { spacing(FontWeight.SemiBold, mapOf(WIDE_WORD to WIDE_EM)) }
    val plain = if (oneSpace) bold else remember(measurer, family) { spacing(FontWeight.Normal, WIDE_REGULAR) }
    fun TextStyle.wide() = copy(fontFamily = family, letterSpacing = if ((fontWeight ?: FontWeight.Normal) >= FontWeight.SemiBold) bold else plain)
    val typography = with(AppTypography) {
        Typography(
            displayLarge.wide(), displayMedium.wide(), displaySmall.wide(), headlineLarge.wide(), headlineMedium.wide(),
            headlineSmall.wide(), titleLarge.wide(), titleMedium.wide(), titleSmall.wide(), bodyLarge.wide(), bodyMedium.wide(),
            bodySmall.wide(), labelLarge.wide(), labelMedium.wide(), labelSmall.wide(),
        )
    }
    MaterialTheme(MaterialTheme.colorScheme, typography = typography, content = content)
}

const val WIDE_WORD = "Recording"

/** A little more than the widest font measured: Verdana at weight 600 is 5.7 em, and breaks this word as the Linux runner did. */
const val WIDE_EM = 5.85f

/**
 * Verdana at weight 400, a word and a time: its digits are wider still than its letters. The space of weight 600 would make
 * a text of weight 400 about 14 % wider than Verdana's, and no font is that wide.
 */
val WIDE_REGULAR = mapOf(WIDE_WORD to 5.0f, "10:00:00" to 4.73f)
