package com.markxailabs.markora.work

import androidx.work.ExistingWorkPolicy
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.transcript.TranscriptState.FAILED
import com.markxailabs.markora.transcript.TranscriptState.ON_HOLD
import com.markxailabs.markora.transcript.TranscriptState.QUEUED
import com.markxailabs.markora.transcript.TranscriptState.TRANSCRIBED
import com.markxailabs.markora.transcript.TranscriptState.TRANSCRIBING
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
import kotlinx.coroutines.flow.toList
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

    /** The runs asked for, by the name WorkManager knows each under: one with a name already taken is dropped. */
    private fun runs(vararg lists: List<Pair<VaultState, TranscriptState?>>) = runBlocking {
        WakeWorker.downloadsAppear(
            lists.map { states ->
                states.mapIndexed { i, (v, t) ->
                    RecordingRowModel("r$i", "", 0, null, SourceKind.PLAUD, v, null, false, null, transcriptState = t)
                }
            }.asFlow(),
        ).toList()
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

    @Test
    fun transcriptsAppearAskForOneRun() {
        val one = runs(
            listOf(SAFE to null),
            listOf(SAFE to QUEUED),
            listOf(SAFE to QUEUED, SAFE to QUEUED),
            listOf(SAFE to TRANSCRIBING, SAFE to QUEUED),
            listOf(SAFE to TRANSCRIBED, SAFE to TRANSCRIBED),
        )
        assertEquals(1, one.size)
        assertEquals(2, runs(listOf(SAFE to QUEUED), listOf(SAFE to TRANSCRIBED), listOf(SAFE to QUEUED)).size)
    }

    @Test
    fun nothingToTranscribeAsksForNothing() =
        assertEquals(emptyList<Any>(), runs(listOf(SAFE to null, SAFE to ON_HOLD, SAFE to FAILED, SAFE to TRANSCRIBED)))

    /** Under one name the second would be dropped: the run for the downloads is still going when the transcript appears. */
    @Test
    fun eachKindAsksForItself() {
        val both = runs(listOf(DOWNLOADING to null, SAFE to null), listOf(DOWNLOADING to null, SAFE to QUEUED))
        assertEquals(2, both.size)
        assertEquals("two different runs", 2, both.toSet().size)
    }

    /**
     * D-01: leave at 10:00, back at 10:05, a part starts at 10:06, leave at 10:07. WorkManager by its documented rule: while a run
     * of one name is not over, KEEP drops the next one and REPLACE ends it for the next one.
     */
    @Test
    fun everyLeaveIsHeldForNineMinutes() = runBlocking {
        val held = HashMap<String, Int>() // by name, until when
        suspend fun leave(at: Int, outstanding: Boolean = true) = WakeWorker.appLeft({ outstanding }) { name, policy ->
            if (policy == ExistingWorkPolicy.REPLACE || at >= (held[name] ?: 0)) held[name] = at + 9
        }
        runs(listOf(DOWNLOADING to null), listOf(SAFE to QUEUED)).forEach { held[it] = 9 } // those of this transcript are still going
        leave(at = 0, outstanding = false)
        assertEquals("nothing to wait for, nothing asked", 2, held.size)

        for (at in listOf(1, 7, 30)) {
            leave(at)
            assertEquals("left at minute $at", at + 9, held.values.max())
        }
    }
}
