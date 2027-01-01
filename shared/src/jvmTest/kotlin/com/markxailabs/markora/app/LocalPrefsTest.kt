package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.library.TranscriptFilter
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** P3-WR-19: what a full disk or a cut-off write may do to the per-device preferences (C-02). */
class LocalPrefsTest {
    private val dir = createTempDirectory("prefs-write")
    private val file = dir.resolve("prefs.properties")

    /** The setters run in click handlers: a write that fails is logged by class name, and the choice lasts for this run. */
    @Test
    fun aFailedWriteNeverReachesTheClick() {
        Files.createDirectories(file) // a directory in the file's place: every write to it is an IOException
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val prefs = LocalPrefs(dir)
            prefs.playbackSpeed = 1.5f
            assertEquals(1.5f, prefs.playbackSpeed)
            assertTrue(lines.isNotEmpty() && lines.all { it.startsWith("prefs write=FAILED error=") }, "$lines")
            assertTrue(lines.none { dir.toString() in it || "prefs.properties" in it }, "a path reached the log")
        } finally {
            AppLog.sink = saved
        }
    }

    /** The file is never emptied first (a kill or a full disk there lost the device id), and nothing old shows through. */
    @Test
    fun aRewriteNeverEmptiesTheFileFirst() {
        val prefs = LocalPrefs(dir)
        prefs[PrefKey.FILTERS] = "x".repeat(500)
        val long = Files.size(file)
        prefs[PrefKey.FILTERS] = "short"
        assertTrue(Files.size(file) >= long, "the file was truncated before it was written")
        prefs[PrefKey.SORT_KEY] = "TITLE"
        val again = LocalPrefs(dir)
        assertEquals(listOf("short", "TITLE", prefs.deviceId), listOf(again[PrefKey.FILTERS], again[PrefKey.SORT_KEY], again.deviceId))
        assertTrue("xx" !in Files.readString(file))
    }

    /** D-19: filters saved by the app before the Transcript group load whole, with no transcript choice; a new one lasts. */
    @Test
    fun oldFiltersStillLoad() {
        LocalPrefs(dir)[PrefKey.FILTERS] =
            """{"sources":["PLAUD"],"states":["NEEDS_ATTENTION"],"durations":["OVER_2_H"],"folder":{"type":"folder","id":"f1"},"dayEpoch":20000}"""
        val old = LibraryQuery(
            sources = setOf(SourceKind.PLAUD), states = setOf(StateFilter.NEEDS_ATTENTION), durations = setOf(DurationBand.OVER_2_H),
            folder = FolderFilter.Id("f1"), dayEpoch = 20_000,
        )
        assertEquals(old, LocalPrefs(dir).libraryQuery)
        assertEquals(emptySet(), LocalPrefs(dir).libraryQuery.transcripts)

        val new = old.copy(transcripts = setOf(TranscriptFilter.FAILED, TranscriptFilter.IN_PROGRESS))
        LocalPrefs(dir).libraryQuery = new
        assertEquals(new, LocalPrefs(dir).libraryQuery, "a restart keeps the transcript choice")
        LocalPrefs(dir).libraryQuery = new.cleared()
        assertEquals(LibraryQuery(folder = FolderFilter.Id("f1")), LocalPrefs(dir).libraryQuery)
    }

    /** T-03-30-1: a name this build does not know is dropped alone. Every other choice, the folder and the day stay. */
    @Test
    fun unknownNameKeepsTheRest() {
        LocalPrefs(dir)[PrefKey.FILTERS] =
            """{"sources":["FAX","DRIVE"],"states":["SAFE","LOST_IN_SPACE"],"durations":["OVER_2_H","A_WEEK"],""" +
                """"folder":{"type":"unfiled"},"dayEpoch":20001,"transcripts":["HALF_DONE","FAILED"]}"""
        assertEquals(
            LibraryQuery(
                sources = setOf(SourceKind.DRIVE), states = setOf(StateFilter.SAFE), durations = setOf(DurationBand.OVER_2_H),
                folder = FolderFilter.Unfiled, dayEpoch = 20_001, transcripts = setOf(TranscriptFilter.FAILED),
            ),
            LocalPrefs(dir).libraryQuery,
        )
    }

    /** D-18: off on a fresh install, and the choice lasts over a restart, both ways. */
    @Test
    fun skipSilenceIsRemembered() {
        assertEquals(false, LocalPrefs(dir).skipSilence)
        LocalPrefs(dir).skipSilence = true
        assertEquals(true, LocalPrefs(dir).skipSilence)
        LocalPrefs(dir).skipSilence = false
        assertEquals(false, LocalPrefs(dir).skipSilence)
    }

    /** D-04: on on the Mac and off on Android until the user chooses; the choice lasts and wins on both. A damaged value is no choice. */
    @Test
    fun transcribeNewDefaults() {
        fun both() = LocalPrefs(dir).let { listOf(it.transcribesNew(isMac = true), it.transcribesNew(isMac = false)) }
        assertEquals(null, LocalPrefs(dir).transcribeNew)
        assertEquals(listOf(true, false), both())
        for (choice in listOf(false, true)) {
            LocalPrefs(dir).transcribeNew = choice
            assertEquals(choice, LocalPrefs(dir).transcribeNew)
            assertEquals(listOf(choice, choice), both())
        }
        LocalPrefs(dir)[PrefKey.TRANSCRIBE_NEW] = "yes"
        assertEquals(listOf(true, false), both())
    }

    /** D-05: without them a restart would send what the guard held, or ask again about what the user put off. */
    @Test
    fun heldIdsSurviveARestart() {
        LocalPrefs(dir).skipSilence = true
        LocalPrefs(dir).transcribeNew = false
        fun all(p: LocalPrefs) = listOf(p.heldIds, p.putOffIds, p.keySinceMs, p.switchOnSinceMs)
        assertEquals(listOf<Any?>(emptySet<String>(), emptySet<String>(), null, null), all(LocalPrefs(dir)), "a file from an older build")

        val held = setOf("0198-a", "drive:1_x-Y", "a=b, c:\\d #!")
        with(LocalPrefs(dir)) {
            assertTrue(hold(held))
            putOffIds = setOf("p")
            keySinceMs = 1_764_000_000_000
            switchOnSinceMs = 1_764_000_000_001
        }
        assertEquals(listOf<Any?>(held, setOf("p"), 1_764_000_000_000, 1_764_000_000_001), all(LocalPrefs(dir)))
        assertEquals(listOf<Any?>(true, false), LocalPrefs(dir).let { listOf(it.skipSilence, it.transcribeNew) }, "every other choice")

        with(LocalPrefs(dir)) {
            hold(emptySet())
            keySinceMs = null
        }
        assertEquals(listOf<Any?>(emptySet<String>(), setOf("p"), null, 1_764_000_000_001), all(LocalPrefs(dir)), "and each can go")
    }

    /** T-03-33-1: from an old or damaged file, anything but true reads as off. */
    @Test
    fun unknownValueIsOff() {
        for (value in listOf("", "1", "on", "yes", "TRUE", "tru", "true!", "null")) {
            LocalPrefs(dir)[PrefKey.SKIP_SILENCE] = value
            assertEquals(false, LocalPrefs(dir).skipSilence, "'$value'")
        }
        LocalPrefs(dir)[PrefKey.SKIP_SILENCE] = "true" // the same key is the one that is read
        assertEquals(true, LocalPrefs(dir).skipSilence)
    }

    /** A file cut inside a letter still opens: the app starts, with every line that is whole. */
    @Test
    fun aCutOffFileStillOpens() {
        val id = LocalPrefs(dir).deviceId
        Files.write(file, "DEVICE_ID=$id\nWATCHED_FOLDER_PATH=/x/क".toByteArray().dropLast(1).toByteArray())
        assertEquals(id, LocalPrefs(dir).deviceId)
    }
}
