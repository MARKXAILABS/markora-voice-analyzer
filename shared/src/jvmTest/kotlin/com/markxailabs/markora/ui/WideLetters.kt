package com.markxailabs.markora.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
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
 * Every text style of the theme with the space after each letter that makes [WIDE_WORD] [WIDE_EM] wide in the Heading,
 * whatever font [family] is on this system: a narrow font gets much of it, a wide one little. It stands inside [AppTheme],
 * and reaches what a button, a chip, a dialog or a menu reads from the theme by itself. The family is named, because
 * without a name Compose tells a test the layout of a narrower font than the one it draws.
 */
@Composable
fun WideLetters(on: Boolean = true, family: FontFamily = FontFamily.Default, content: @Composable () -> Unit) {
    if (!on) return content()
    val measurer = rememberTextMeasurer()
    val spacing = remember(measurer, family) {
        val word = measurer.measure(WIDE_WORD, AppTypography.headlineSmall.copy(fontFamily = family), softWrap = false)
        val em = with(word.layoutInput) { with(density) { style.fontSize.toPx() } }
        ((WIDE_EM - word.multiParagraph.intrinsics.maxIntrinsicWidth / em) / WIDE_WORD.length).coerceAtLeast(0f).em
    }
    fun TextStyle.wide() = copy(fontFamily = family, letterSpacing = spacing)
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
