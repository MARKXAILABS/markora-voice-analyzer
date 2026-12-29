package com.markxailabs.markora.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.ui.Glyphs
import com.markxailabs.markora.ui.QuietButton
import com.markxailabs.markora.ui.QuietTextButton
import com.markxailabs.markora.ui.Space
import com.markxailabs.markora.ui.settings.glyphTag

/** The acts a banner can offer (UI-SPEC "Alert banners"); a banner draws only the ones its host wires. */
enum class AlertAction(val label: String) {
    RECONNECT_PLAUD("Reconnect Plaud"),
    SYNC_NOW("Sync now"),
    SHOW_SYNC_DETAILS("Show sync details"),
    SHOW_AFFECTED("Show affected recordings"),
    RECONNECT_DRIVE("Reconnect Google Drive"),
}

/** One banner's fixed copy. [actionNeeded] picks `errorContainer` + `warning`, else `surfaceContainerHighest` + `info`. */
data class AlertCopy(val headline: String, val body: String, val actions: List<AlertAction>, val actionNeeded: Boolean)

/** Below this banner width the actions go under the body: glyph + paddings (~88 dp), a readable body, two buttons. */
private val STACK_BELOW = 600.dp

private fun recordings(n: Int) = if (n == 1) "1 recording" else "$n recordings"

/**
 * UI-SPEC Copywriting Contract › Alert banners: exactly one fixed banner per [AlertKind], naming the count and the
 * action. Built only from the kind and its numbers, so no provider or server text can ever reach a banner (D-28,
 * T-02-10-5). A count the app does not know renders as "?" rather than a guess.
 */
fun alertCopy(alert: AppAlert): AlertCopy {
    val n = alert.count?.toString() ?: "?"
    return when (alert.kind) {
        AlertKind.NEEDS_RECONNECT -> AlertCopy(
            "Plaud sign-in expired",
            "New recordings won't arrive until you reconnect. Recordings already here are safe.",
            listOf(AlertAction.RECONNECT_PLAUD), actionNeeded = true,
        )
        // ponytail: no masked e-mail exists (C-06 get_current_user has id + region only, WINDOWS #10).
        AlertKind.DIFFERENT_ACCOUNT -> AlertCopy(
            "Different Plaud account",
            "This library belongs to another Plaud account. Sync is paused. Reconnect with that account.",
            listOf(AlertAction.RECONNECT_PLAUD), actionNeeded = true,
        )
        AlertKind.API_CHANGED -> AlertCopy(
            "Plaud's API changed",
            "Sync is paused so nothing is miscounted. Recordings already here are safe. An app update is needed.",
            listOf(AlertAction.SHOW_SYNC_DETAILS), actionNeeded = true,
        )
        // WINDOWS #35: copy from the coordinating session, pending the operator's UI-SPEC approval (WINDOWS #37).
        AlertKind.TOOL_MISSING -> AlertCopy(
            "Plaud changed its tools",
            "Sync is paused so nothing is miscounted. Recordings already here are safe. An app update is needed.",
            listOf(AlertAction.SHOW_SYNC_DETAILS), actionNeeded = true,
        )
        AlertKind.ZERO_LIST -> AlertCopy(
            "Plaud returned 0 recordings",
            "You have ${alert.count?.let(::recordings) ?: "? recordings"} from Plaud here, so nothing was changed. " +
                "Check you're signed in to the same Plaud account, then sync again.",
            listOf(AlertAction.SYNC_NOW), actionNeeded = true,
        )
        AlertKind.DROP_LIST -> AlertCopy(
            "${alert.count?.let(::recordings) ?: "? recordings"} missing from Plaud's list",
            "Nothing was changed and no audio was removed. This is often a temporary Plaud problem. " +
                "Sync again later; if it stays, compare with the Plaud app.",
            listOf(AlertAction.SYNC_NOW, AlertAction.SHOW_SYNC_DETAILS), actionNeeded = true,
        )
        AlertKind.MISMATCH -> AlertCopy(
            "Plaud lists ${alert.count?.let(::recordings) ?: "? recordings"}, ${alert.secondary ?: "?"} here",
            "Some recordings haven't arrived yet. Sync again; if the numbers still differ, open Sync details.",
            listOf(AlertAction.SYNC_NOW, AlertAction.SHOW_SYNC_DETAILS), actionNeeded = false,
        )
        AlertKind.INCOMPLETE -> AlertCopy(
            "Sync stopped on page $n",
            "The list didn't finish, so nothing was marked missing. It retries in 30 minutes.",
            listOf(AlertAction.SYNC_NOW), actionNeeded = false,
        )
        AlertKind.STORAGE_FULL -> AlertCopy(
            "Storage full: $n ${if (alert.count == 1) "download" else "downloads"} paused",
            "Free up space on this device. Downloads resume on their own, and partial downloads are kept.",
            emptyList(), actionNeeded = true,
        )
        AlertKind.DOWNLOADS_NEED_ATTENTION -> AlertCopy(
            if (alert.count == 1) "1 recording needs attention" else "$n recordings need attention",
            "They aren't safe on this device yet.",
            listOf(AlertAction.SHOW_AFFECTED), actionNeeded = true,
        )
        // Unlocking happens outside the app: no act, and never worded as "missing" (D-26).
        AlertKind.KEYCHAIN_LOCKED -> AlertCopy(
            "Keychain locked",
            "Unlock your Mac's keychain to sync and to test keys.",
            emptyList(), actionNeeded = true,
        )
        AlertKind.DRIVE_ACCESS_REMOVED -> AlertCopy(
            "Google Drive access removed",
            "Drive imports are paused. Reconnect Google Drive to resume.",
            listOf(AlertAction.RECONNECT_DRIVE), actionNeeded = true,
        )
    }
}

const val ALERT_BANNER_TAG = "alert-banner"
const val MORE_ALERTS_TAG = "more-alerts"

/** At most this many banners show before the "{n} more alerts" row (UI-SPEC E5-overflow). */
const val MAX_VISIBLE_ALERTS = 2

/**
 * The library's lasting alerts (UI-SPEC Library list pane item 2, C-13): one Surface banner per alert, at most
 * [MAX_VISIBLE_ALERTS], then a "{n} more alerts" row that expands to all and back. No dismiss "×": a banner stays until its
 * condition clears. [actionFor] returns the act behind an [AlertAction], or null to hide that button (an act the
 * host has not wired yet is never drawn). On [compact] widths the actions stack under the body (E5-long-text).
 */
@Composable
fun AlertBanners(
    alerts: List<AppAlert>,
    actionFor: (AlertAction) -> (() -> Unit)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (alerts.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    val shown = if (expanded) alerts else alerts.take(MAX_VISIBLE_ALERTS)
    Column(modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        for (a in shown) AlertBanner(alertCopy(a), actionFor, compact)
        val hidden = alerts.size - shown.size
        if (hidden > 0) {
            QuietTextButton(
                onClick = { expanded = true },
                label = if (hidden == 1) "1 more alert" else "$hidden more alerts",
                modifier = Modifier.testTag(MORE_ALERTS_TAG),
            )
        } else if (alerts.size > MAX_VISIBLE_ALERTS) {
            QuietTextButton(onClick = { expanded = false }, label = "Show fewer alerts")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertBanner(copy: AlertCopy, actionFor: (AlertAction) -> (() -> Unit)?, compact: Boolean) {
    val c = MaterialTheme.colorScheme
    val glyph = if (copy.actionNeeded) Glyphs.Warning else Glyphs.Info
    val acts = copy.actions.mapNotNull { a -> actionFor(a)?.let { a to it } }
    // S-4: dark `outline` is only 2.86:1 on `errorContainer`; the banner's own ink is 7.17:1 (12.77:1 light).
    val border = if (copy.actionNeeded) c.onErrorContainer else c.outline
    Surface(
        Modifier.fillMaxWidth().testTag(ALERT_BANNER_TAG),
        color = if (copy.actionNeeded) c.errorContainer else c.surfaceContainerHighest,
        contentColor = if (copy.actionNeeded) c.onErrorContainer else c.onSurface,
        shape = MaterialTheme.shapes.medium,
    ) {
        // Stack by the banner's OWN width, not the window class: on an expanded window it sits in the narrow list
        // pane, where trailing actions squeezed the body into a sliver that broke words mid-word (WINDOWS #36).
        BoxWithConstraints {
            val stacked = compact || maxWidth < STACK_BELOW
            Row(Modifier.padding(Space.md), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                Icon(
                    glyph,
                    contentDescription = null,
                    tint = if (copy.actionNeeded) c.error else c.onSurfaceVariant,
                    modifier = Modifier.size(24.dp).testTag(glyphTag(glyph)),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Text(copy.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(copy.body, style = MaterialTheme.typography.bodyLarge)
                    if (stacked && acts.isNotEmpty()) BannerActions(acts, border, Modifier.padding(top = Space.xs))
                }
                if (!stacked && acts.isNotEmpty()) BannerActions(acts, border, Modifier.align(Alignment.CenterVertically))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BannerActions(acts: List<Pair<AlertAction, () -> Unit>>, border: Color, modifier: Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        for ((a, act) in acts) QuietButton(onClick = act, label = a.label, borderColor = border)
    }
}
