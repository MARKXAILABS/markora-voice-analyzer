package com.markxailabs.markora.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import com.markxailabs.markora.vault.VaultState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every path of a vector, in draw order: the glyph's silhouette as data. */
internal fun ImageVector.pathNodes(): List<List<PathNode>> {
    fun walk(g: VectorGroup): List<List<PathNode>> = g.flatMap {
        when (it) {
            is VectorGroup -> walk(it)
            is VectorPath -> listOf(it.pathData)
        }
    }
    return walk(root)
}

@OptIn(ExperimentalTestApi::class)
class VaultStateBadgeUiTest {
    private val words = mapOf(
        VaultState.SAFE to "Safe",
        VaultState.WAITING to "Waiting",
        VaultState.WAITING_FOR_PLAUD to "Waiting for Plaud",
        VaultState.DOWNLOADING to "Downloading 42%",
        VaultState.PAUSED to "Paused",
        VaultState.VERIFYING to "Verifying",
        VaultState.NEEDS_ATTENTION to "Needs attention",
        VaultState.DAMAGED to "Damaged",
        VaultState.MISSING to "Missing",
        VaultState.CANT_PLAY_HERE to "Can't play here",
    )

    private fun everyWordRenders(dark: Boolean) = runComposeUiTest {
        assertEquals(VaultState.entries.toSet(), words.keys)
        setContent {
            AppTheme(darkTheme = dark) {
                Column { VaultState.entries.forEach { VaultStateBadge(it, progressPct = 42) } }
            }
        }
        for (word in words.values) {
            onNodeWithText(word).assertExists()
            onNodeWithContentDescription(word).assertExists()
        }
    }

    @Test fun everyStateShowsItsWordLight() = everyWordRenders(dark = false)

    @Test fun everyStateShowsItsWordDark() = everyWordRenders(dark = true)

    @Test fun downloadingWithoutSizeSaysDownloading() = runComposeUiTest {
        setContent { AppTheme(darkTheme = false) { VaultStateBadge(VaultState.DOWNLOADING, progressPct = null) } }
        onNodeWithText("Downloading").assertExists()
    }

    @Test fun progressOnlyChangesTheDownloadingWord() {
        for (s in VaultState.entries) {
            if (s != VaultState.DOWNLOADING) assertEquals(vaultStateWord(s, null), vaultStateWord(s, 42))
        }
    }

    @Test fun tenStatesHaveTenSilhouettes() {
        val shapes = VaultState.entries.map { it.glyph.pathNodes() }
        assertTrue(shapes.all { it.isNotEmpty() && it.all { p -> p.isNotEmpty() } }, "a glyph has no path data")
        assertEquals(10, shapes.toSet().size, "two states share a silhouette")
    }
}
