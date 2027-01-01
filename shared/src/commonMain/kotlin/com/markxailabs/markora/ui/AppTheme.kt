package com.markxailabs.markora.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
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
    ) {
        // 48 dp collars stay on for the Mac too (UI-SPEC Spacing); stated here so no screen drops it.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 48.dp, content = content)
    }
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

internal const val STATE_BADGE_TAG = "state-badge"

/**
 * Every state mark (UI-SPEC S-1): glyph + word at rest, never hue alone (D-13, T-03); [ink] and [tint] only reinforce.
 * The word is also the merged node's description, so tests and screen readers read the state, never a colour.
 */
@Composable
internal fun StateBadge(glyph: ImageVector, word: String, ink: Color, tint: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.testTag(STATE_BADGE_TAG).semantics(mergeDescendants = true) { contentDescription = word },
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(glyph, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(word, color = ink, style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
    }
}

/**
 * Every L3 act (UI-SPEC Emphasis Map): outlined, `onSurface` ink (`error` when destructive), never the M3
 * default `primary` ink. The 1 dp `outline` border is its resting affordance channel (3:1 on every surface). On an
 * `errorContainer` ground `outline` falls below that in the dark theme: pass `onErrorContainer` as [borderColor] (S-4).
 * Where the label does not fit on one row beside [contentPadding], its sides give way first, down to [LEAST_SIDE].
 */
@Composable
fun QuietButton(
    onClick: () -> Unit,
    label: String,
    glyph: ImageVector? = null,
    destructive: Boolean = false,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    borderColor: Color = MaterialTheme.colorScheme.outline,
) {
    val c = MaterialTheme.colorScheme
    val direction = LocalLayoutDirection.current
    val start = contentPadding.calculateStartPadding(direction)
    val end = contentPadding.calculateEndPadding(direction)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (destructive) c.error else c.onSurface),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = PaddingValues(
            minOf(start, LEAST_SIDE), contentPadding.calculateTopPadding(), minOf(end, LEAST_SIDE), contentPadding.calculateBottomPadding(),
        ),
    ) {
        Row(
            Modifier.sidesGiveWay((start - LEAST_SIDE).coerceAtLeast(0.dp), (end - LEAST_SIDE).coerceAtLeast(0.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyph != null) {
                Icon(glyph, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            }
            Text(label)
        }
    }
}

/** What stays free at each side of a label that needs the room: at the height of its letters a round end takes 4 dp. */
private val LEAST_SIDE = Space.sm

/**
 * Free sides of [start] and [end] around a label, for as long as it stands on one row with them. They give way to a label
 * that is saved by it. One that takes more rows in any case keeps them, but for a word that would break.
 */
private fun Modifier.sidesGiveWay(start: Dp, end: Dp) = layout { label, constraints ->
    val room = constraints.maxWidth
    val row = label.maxIntrinsicWidth(Constraints.Infinity)
    val needed = if (row <= room) row else label.minIntrinsicWidth(Constraints.Infinity)
    val full = start.roundToPx() + end.roundToPx()
    val sides = (room - needed).coerceIn(0, full)
    val placed = label.measure(constraints.offset(horizontal = -sides))
    layout(placed.width + sides, placed.height) { placed.placeRelative(if (full == 0) 0 else sides * start.roundToPx() / full, 0) }
}

/**
 * Every on/off chip (UI-SPEC S-3): chosen = check + weight 600, a 1 dp `outline` in both states, never a tonal fill.
 * [reserveCheck] keeps the check's room and the 600 width while the chip is off, for places where nothing beside it may
 * move. Its sides are narrower then, because such a chip shares its row with others: 4 dp before the check, whose glyph has
 * 3 dp of its own, 4 dp after it and 8 dp behind the label. The filter groups leave it out: there the chips wrap anyway.
 */
@Composable
fun QuietFilterChip(selected: Boolean, onClick: () -> Unit, label: String, reserveCheck: Boolean = false, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Box {
                // Never drawn and never read out: it only holds the width the label has at weight 600.
                if (reserveCheck) Text(label, Modifier.drawWithContent {}.clearAndSetSemantics {}, fontWeight = FontWeight.SemiBold)
                Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        },
        modifier = modifier,
        leadingIcon = if (selected || reserveCheck) {
            { Box(Modifier.size(FilterChipDefaults.IconSize)) { if (selected) Icon(Glyphs.Check, contentDescription = null) } }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            labelColor = c.onSurface,
            selectedContainerColor = Color.Transparent,
            selectedLabelColor = c.onSurface,
            selectedLeadingIconColor = c.onSurface,
        ),
        horizontalArrangement = if (reserveCheck) Arrangement.spacedBy(Space.xs) else FilterChipDefaults.horizontalArrangement(),
        // Material leaves nothing above and below: at text size 2.0 a letter like p would stand on the border.
        contentPadding = PaddingValues(start = if (reserveCheck) Space.xs else Space.sm, top = Space.xs, end = Space.sm, bottom = Space.xs),
        // Material lifts a chosen chip on hover; with no fill its shadow would show through as one.
        elevation = null,
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected, borderColor = c.outline, selectedBorderColor = c.outline, selectedBorderWidth = 1.dp,
        ),
    )
}

/**
 * Dialog actions only: `onSurface` ink (`error` for a destructive confirm). A button whose words can change while the dialog is
 * open names all of them in [labels] and is always as wide as the widest, so the one beside it stays where it is.
 */
@Composable
fun QuietTextButton(
    onClick: () -> Unit,
    label: String,
    destructive: Boolean = false,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    labels: List<String> = emptyList(),
) {
    val c = MaterialTheme.colorScheme
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = if (destructive) c.error else c.onSurface),
    ) { RoomFor(labels, alignment = Alignment.Center) { Text(label) } }
}

/** Every snackbar (UI-SPEC S-6): its act is in `inverseOnSurface`, not in `inversePrimary`, at the weight 600 of every button. */
@Composable
fun QuietSnackbarHost(state: SnackbarHostState) = SnackbarHost(state) { Snackbar(it, actionColor = MaterialTheme.colorScheme.inverseOnSurface) }

/** [content] in a place that has room for each of [texts], so that nothing around it moves when its words or their weight change. */
@Composable
fun RoomFor(
    texts: List<String>,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    alignment: Alignment = Alignment.TopStart,
    content: @Composable () -> Unit,
) {
    Box(modifier, contentAlignment = alignment) {
        for (t in texts) Text(t, Modifier.drawWithContent {}.clearAndSetSemantics {}, fontWeight = fontWeight) // never drawn, never read out
        content()
    }
}

/**
 * Every destructive confirm (UI-SPEC "Destructive and reversible confirmations"): [safeLabel] is the dismiss act
 * and takes keyboard focus when the dialog opens ("default focus first"), so Enter or Space right after opening
 * never destroys; [confirmLabel] carries `error` ink when [destructive]. A tap outside or Esc is the safe act.
 * [content] stands below the [body], for a choice that is part of the question; [confirmLabels] as in [QuietTextButton].
 */
@Composable
fun ConfirmDialog(
    title: String,
    body: String?,
    safeLabel: String,
    confirmLabel: String,
    onSafe: () -> Unit,
    onConfirm: () -> Unit,
    destructive: Boolean = true,
    confirmLabels: List<String> = emptyList(),
    content: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onSafe,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                body?.let { Text(it) }
                content?.invoke()
            }
        },
        dismissButton = {
            val focus = remember { FocusRequester() }
            QuietTextButton(onClick = onSafe, label = safeLabel, modifier = Modifier.focusRequester(focus))
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = { QuietTextButton(onClick = onConfirm, label = confirmLabel, destructive = destructive, labels = confirmLabels) },
    )
}

/**
 * ACTIVE language (UI-SPEC State Languages): hover adds a 1 dp `outline` boundary, keyboard focus a 2 dp
 * `primary` ring. The state-layer wash is the M3 indication on the same [interactionSource] (every M3
 * clickable component already draws it), so this modifier adds only the boundary and never a second wash.
 */
@Composable
fun Modifier.activeLanguage(interactionSource: InteractionSource, shape: Shape = RectangleShape): Modifier {
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val c = MaterialTheme.colorScheme
    return when {
        focused -> border(2.dp, c.primary, shape)
        hovered -> border(1.dp, c.outline, shape)
        else -> this
    }
}

/** SELECTED language: a 2 dp `primary` rail on the start edge. Pair with weight 600 (and a check where one exists). */
@Composable
fun Modifier.selectedRail(): Modifier = startRail(2.dp)

/**
 * CURRENT language: the line being played has a 4 dp `primary` rail on its start edge, and the state description
 * "Current line". Nothing else: it is drawn, so it takes no room and no letter gets heavier (M-03). For that line only.
 */
@Composable
fun Modifier.currentLineRail(): Modifier = startRail(4.dp)

@Composable
private fun Modifier.startRail(width: Dp): Modifier {
    val rail = MaterialTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val w = width.toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
        drawRect(rail, topLeft = Offset(x, 0f), size = Size(w, size.height))
    }
}
