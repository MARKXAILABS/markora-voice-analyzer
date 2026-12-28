package com.markxailabs.markora.work

import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.vault.VaultState
import com.markxailabs.markora.vault.VaultState.DOWNLOADING
import com.markxailabs.markora.vault.VaultState.MISSING
import com.markxailabs.markora.vault.VaultState.NEEDS_ATTENTION
import com.markxailabs.markora.vault.VaultState.PAUSED
import com.markxailabs.markora.vault.VaultState.SAFE
import com.markxailabs.markora.vault.VaultState.WAITING
import com.markxailabs.markora.vault.VaultState.WAITING_FOR_PLAUD
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.count
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** P1-WR-01 / C-05: when the one-time background run is asked for (WorkManager itself needs a device). */
class DownloadsAppearTest {
    private fun signals(vararg lists: List<VaultState>) = runBlocking {
        WakeWorker.downloadsAppear(
            lists.map { states ->
                states.mapIndexed { i, s -> RecordingRowModel("r$i", "", 0, null, SourceKind.PLAUD, s, null, false, null) }
            }.asFlow(),
        ).count()
    }

    @Test
    fun enqueuedDownloadsAskForOneRunHoweverManyTheyAre() =
        assertEquals(1, signals(emptyList(), listOf(WAITING), listOf(WAITING, WAITING), listOf(DOWNLOADING, WAITING), listOf(SAFE, SAFE)))

    @Test
    fun aLaterDownloadAsksAgain() =
        assertEquals(2, signals(listOf(WAITING), listOf(SAFE), listOf(SAFE, WAITING)))

    @Test
    fun nothingToDownloadAsksForNothing() =
        assertEquals(0, signals(emptyList(), listOf(SAFE, NEEDS_ATTENTION, MISSING, PAUSED, WAITING_FOR_PLAUD)))
}
