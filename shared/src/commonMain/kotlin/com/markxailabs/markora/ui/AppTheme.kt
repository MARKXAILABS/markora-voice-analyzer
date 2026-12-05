package com.markxailabs.markora.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The one theme every screen draws from (UI-SPEC Design System, Color, Typography, Spacing; D-24).
 * Fixed schemes, no dynamic colour, so the Fold and the Mac render the same tokens. Light and dark
 * follow the system.
 */
@Composable
fun AppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}

// UI-SPEC Color table: M3 baseline accent, neutral surfaces. Light inverts the container ramp so panels
// rise toward white; dark keeps M3's forward = brighter.
val LightColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    secondaryContainer = Color(0xFFE8DEF8),
    onSecondaryContainer = Color(0xFF1D192B),
    background = Color(0xFFEFEEF2),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFEFEEF2),
    onSurface = Color(0xFF1C1B1F),
    onSurfaceVariant = Color(0xFF47464F),
    surfaceContainerLowest = Color(0xFFF3F2F5),
    surfaceContainerLow = Color(0xFFF7F6F9),
    surfaceContainer = Color(0xFFFAFAFC),
    surfaceContainerHigh = Color(0xFFFDFDFE),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE3E2E7),
    surfaceBright = Color(0xFFFFFFFF),
    outline = Color(0xFF77757E),
    outlineVariant = Color(0xFFC8C6CE),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

val DarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    secondaryContainer = Color(0xFF4A4458),
    onSecondaryContainer = Color(0xFFE8DEF8),
    background = Color(0xFF131316),
    onBackground = Color(0xFFE5E4E8),
    surface = Color(0xFF131316),
    onSurface = Color(0xFFE5E4E8),
    onSurfaceVariant = Color(0xFFC8C6CE),
    surfaceContainerLowest = Color(0xFF0E0E11),
    surfaceContainerLow = Color(0xFF1C1C20),
    surfaceContainer = Color(0xFF232327),
    surfaceContainerHigh = Color(0xFF2C2C31),
    surfaceContainerHighest = Color(0xFF37373C),
    surfaceDim = Color(0xFF131316),
    surfaceBright = Color(0xFF37373C),
    outline = Color(0xFF918F98),
    outlineVariant = Color(0xFF47464F),
    error = Color(0xFFF2B8B5),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

// Exactly four sizes (16/14/12/22 sp) and two weights (400/600) cover all fifteen M3 slots (UI-SPEC Typography).
private val Heading = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
private val Body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal)
private val Label = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal)
private val Caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal)

val AppTypography = Typography(
    displayLarge = Heading,
    displayMedium = Heading,
    displaySmall = Heading,
    headlineLarge = Heading,
    headlineMedium = Heading,
    headlineSmall = Heading,
    titleLarge = Heading,
    titleMedium = Body.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Label.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Body,
    bodyMedium = Label,
    bodySmall = Caption,
    labelLarge = Label.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = Caption,
    labelSmall = Caption,
)

/** Tabular figures for numerals that change in place; merge onto a role: `typography.bodyMedium.merge(TabularNumbers)`. */
val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

/** UI-SPEC Spacing Scale (dp). */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
    val xxxl = 64.dp
}
