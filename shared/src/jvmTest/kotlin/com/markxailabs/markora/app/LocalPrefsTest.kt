package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.StateFilter
import com.markxailabs.markora.library.TranscriptFilter
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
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

    // ---- a write that stops (T-13, D-04) ------------------------------------------------------------------------

    private val copy = dir.resolve("prefs.copy.properties")

    /** Null: there is no such file. */
    private fun bytesOf(path: Path): ByteArray? = if (Files.isRegularFile(path)) Files.readAllBytes(path) else null

    private fun put(files: Map<Path, ByteArray?>) = files.forEach { (path, bytes) -> if (bytes == null) Files.deleteIfExists(path) else Files.write(path, bytes) }

    private fun both() = listOf(file, copy).associateWith(::bytesOf)

    private fun settings() = LocalPrefs(dir).let { prefs -> PrefKey.entries.associateWith { prefs[it] } }

    /** The stops of a change from [start], where the files that are written before the one that stops are whole, and those after it untouched. */
    private fun inOrder(order: List<Path>, before: Map<Path, ByteArray?>, after: Map<Path, ByteArray?>) = order.filter { !before[it].contentEquals(after[it]) }.flatMap { stops ->
        torn(before[stops], after[stops]).map { bytes ->
            order.associateWith { if (it == stops) bytes else if (order.indexOf(it) < order.indexOf(stops)) after[it] else before[it] }
        }
    }

    private fun torn(old: ByteArray?, new: ByteArray?): List<ByteArray> {
        val (o, n) = (old ?: ByteArray(0)) to (new ?: ByteArray(0))
        return (0..n.size).map { n.copyOf(it) + o.drop(it) }
    }

    /** A directory in the place of the copy: a class that writes the copy first ends there and leaves `prefs.properties` as it was. */
    private fun orderFrom(before: Map<Path, ByteArray?>, change: (LocalPrefs) -> Unit): List<Path> {
        put(before)
        Files.deleteIfExists(copy)
        Files.createDirectory(copy)
        change(LocalPrefs(dir))
        val copyFirst = bytesOf(file).contentEquals(before[file])
        Files.delete(copy)
        return if (copyFirst) listOf(copy, file) else listOf(file, copy)
    }

    /**
     * T-13: wherever a change of a setting stops, "do not transcribe new recordings" still says so, no recording becomes a new one,
     * and every setting is the one from before the change or the one from after it.
     */
    @Test
    fun aStoppedWriteNeverTurnsSendingOn() {
        val bad = mutableListOf<String>()
        for (on in listOf(false, true)) {
            put(mapOf(file to null, copy to null))
            LocalPrefs(dir).apply {
                transcribeNew = on
                keySinceMs = 1_764_000_000_000
                if (on) switchOnSinceMs = 1_764_000_000_000
                hold(setOf("0198-held-1", "0198-held-2"))
                putOffIds = setOf("0198-off-1", "0198-off-2")
                watchedFolder = Paths.get("/Volumes/Recorder/Inbox")
                this[PrefKey.FILTERS] = "f".repeat(60)
            }
            val whole = both()
            val values = Properties().apply { load(StringReader(assertNotNull(whole[file]).decodeToString())) }
            val older = StringWriter().also { values.store(it, null) }.toString().toByteArray()
            val starts = mapOf(
                "two whole files" to whole,
                "one file of an older build" to mapOf(file to older, copy to null),
                "a copy that is cut" to mapOf(file to whole[file], copy to (whole[copy] ?: older).let { it.copyOf(it.size / 2) }),
            )
            for ((name, before) in starts) for (to in listOf("l".repeat(160), "s")) {
                val change = { prefs: LocalPrefs -> prefs[PrefKey.FILTERS] = to }
                val order = orderFrom(before, change)
                put(before)
                val old = settings()
                change(LocalPrefs(dir))
                val after = both()
                val new = settings()
                assertEquals(to, new[PrefKey.FILTERS], "control: the change is there")

                val stops = if (before !== whole) {
                    inOrder(order, before, after)
                } else { // whichever comes first, the other one is as it was or as it will be
                    inOrder(listOf(file, copy), before, after) + inOrder(listOf(copy, file), before, after)
                }
                var (sends, earlier, mixed) = listOf(0, 0, 0)
                for (stop in stops) {
                    put(stop)
                    val now = settings()
                    val prefs = LocalPrefs(dir)
                    if (!on && prefs.transcribesNew(isMac = true)) sends++
                    if (listOf(prefs.keySinceMs, prefs.switchOnSinceMs).any { it != null && it < 1_764_000_000_000 }) earlier++
                    if (PrefKey.entries.any { now[it] != old[it] && now[it] != new[it] }) mixed++
                }
                assertTrue(stops.size > 300, "control: ${stops.size} stops")
                if (sends + earlier + mixed > 0) {
                    bad += "switch ${if (on) "on" else "off"}, $name, to ${to.length} letters, ${stops.size} stops: " +
                        "$sends read as on, $earlier have an earlier time, $mixed have a setting that is neither the old nor the new one"
                }
            }
        }
        assertEquals(emptyList(), bad, bad.joinToString("\n"))
    }

    /** The one file that is whole is the only place where the settings are. It is not touched until the other one is whole too. */
    @Test
    fun theOnlyWholeCopyIsNotWrittenFirst() {
        fun start() {
            LocalPrefs(dir).apply {
                transcribeNew = false
                keySinceMs = 1_764_000_000_000
            }
        }
        fun refused(what: String, whole: ByteArray?, prefs: LocalPrefs) {
            assertEquals(false, prefs.hold(setOf("b")), "$what: it counts as stored")
            assertContentEquals(whole, bytesOf(copy), "$what: the only whole copy was written first")
        }
        start()
        val whole = assertNotNull(bytesOf(copy), "there is no copy")
        Files.write(file, bytesOf(file)!!.let { it.copyOf(it.size / 2) })
        file.toFile().setWritable(false)
        refused("cut and locked", whole, LocalPrefs(dir))
        assertEquals(false, LocalPrefs(dir).transcribeNew, "read from the copy")
        file.toFile().setWritable(true)
        assertTrue(LocalPrefs(dir).hold(setOf("c")))
        for (one in listOf(file, copy)) {
            val (bytes, other) = bytesOf(one) to if (one == file) copy else file
            for (beside in listOf(null, ByteArray(0))) { // not there, or only just created
                put(mapOf(other to beside))
                assertEquals(listOf<Any?>(false, setOf("c")), LocalPrefs(dir).let { listOf(it.transcribeNew, it.heldIds) }, "${one.fileName} beside ${beside?.size} bytes")
            }
            put(mapOf(file to bytes, copy to bytes))
        }

        // The same in one life: which of the two is the good one changes with every write, also with one that ends half way.
        val prefs = LocalPrefs(dir)
        file.toFile().setWritable(false)
        assertEquals(false, prefs.hold(setOf("a")))
        val first = assertNotNull(bytesOf(copy))
        assertTrue("HELD_IDS=a\n" in first.decodeToString(), "control: the first change reached the copy")
        refused("in one life", first, prefs)
        file.toFile().setWritable(true)
        assertTrue(prefs.hold(setOf("d")))
        assertEquals(setOf("d"), LocalPrefs(dir).heldIds)
    }

    /** What the app before this one wrote: one file, its date in the first line, and blank lines over what was longer once. */
    @Test
    fun aFileOfAnOlderBuildIsRead() {
        val values = Properties().apply {
            setProperty("DEVICE_ID", "0198-old")
            setProperty("TRANSCRIBE_NEW", "false")
            setProperty("HELD_IDS", "a\nb=c")
            setProperty("WATCHED_FOLDER_PATH", "/x/कमरा")
        }
        Files.writeString(file, StringWriter().also { values.store(it, null) }.toString() + "\n".repeat(40))
        fun all() = LocalPrefs(dir).let { listOf(it.deviceId, it.transcribeNew, it.heldIds, it.watchedFolder) }
        val old = listOf<Any?>("0198-old", false, setOf("a", "b=c"), Paths.get("/x/कमरा"))
        assertEquals(old, all())
        LocalPrefs(dir).skipSilence = true
        for (one in listOf(file, copy)) {
            val now = both()
            put(mapOf((if (one == file) copy else file) to null))
            assertEquals(old, all(), "${one.fileName} alone")
            assertEquals(true, LocalPrefs(dir).skipSilence)
            put(now)
        }
    }

    /** D-16: what a person typed is kept beside the settings and never with them, and only for as long as it is needed. */
    @Test
    fun keptDraftsSurviveARestart() {
        val kept = listOf("drafts.properties", "drafts.copy.properties").map(dir::resolve)
        fun keep(prefs: LocalPrefs, of: String, text: String?) = prefs.keepDraft(of) { text?.let { KeptDraft(7, it, "कमरा है") } }
        LocalPrefs(dir).transcribeNew = false
        val settings = both()
        assertTrue(keep(LocalPrefs(dir), "r1", null))
        assertTrue(LocalPrefs(dir).keptDrafts().isEmpty() && kept.none(Files::exists), "nothing to keep, nothing written")

        val first = KeptDraft(41, "she said \"मेरा कमरा\"\nx = y \\u09", "she said नहीं")
        val second = KeptDraft(42, "  #!=: two", "")
        with(LocalPrefs(dir)) {
            assertTrue(keepDraft("r1") { was -> assertEquals(null, was); first })
            assertTrue(keepDraft("r2") { second })
            assertTrue(keepDraft("r1") { was -> assertEquals(first, was); was })
        }
        assertEquals(mapOf("r1" to first, "r2" to second), LocalPrefs(dir).keptDrafts())
        for (one in kept) assertTrue("कमरा" in Files.readString(one), "${one.fileName} holds them")
        val (times, bytes) = kept.map { Files.getLastModifiedTime(it) } to kept.map { Files.readAllBytes(it) }
        kept.forEach { it.toFile().setWritable(false) }
        assertTrue(LocalPrefs(dir).keepDraft("r1") { it }, "an act that changes nothing writes nothing")
        assertEquals(times, kept.map { Files.getLastModifiedTime(it) })

        // No room for it: said by its class alone, and the same act tries again.
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val prefs = LocalPrefs(dir)
            assertEquals(false, keep(prefs, "r1", "तीन three"))
            assertEquals(false, keep(prefs, "r1", "तीन three"), "once more")
            assertEquals(2, lines.size)
            assertTrue(lines.all { Regex("prefs write=FAILED error=\\w+").matches(it) }, "$lines")
            for ((one, was) in kept zip bytes) assertContentEquals(was, Files.readAllBytes(one))
            kept.forEach { it.toFile().setWritable(true) }
            assertTrue(keep(prefs, "r1", "तीन three"))
        } finally {
            AppLog.sink = saved
        }
        for (one in kept) assertTrue("तीन three" in Files.readString(one), "${one.fileName} holds it")
        assertEquals(listOf("तीन three", second.text), LocalPrefs(dir).keptDrafts().let { all -> listOf("r1", "r2").map { all[it]?.text } })

        with(LocalPrefs(dir)) { for (of in listOf("r1", "r2")) assertTrue(keep(this, of, null)) }
        assertEquals(emptyMap(), LocalPrefs(dir).keptDrafts())
        for (one in kept) assertTrue(listOf("three", "two", "r1", "r2", "कमरा").none { it in Files.readString(one) }, "${one.fileName} holds something of them")

        // Damaged from outside, or not to be read at all: there is none, and the app starts.
        for (damage in listOf("r1=no json\n", "r1={\"lineId\":1}\n", "r1=\\u09\n", "r1")) {
            for (one in kept) Files.writeString(one, damage)
            assertEquals(emptyMap(), LocalPrefs(dir).keptDrafts(), damage)
        }
        for ((path, was) in settings) assertContentEquals(was, bytesOf(path), "a kept text touched ${path.fileName}")
    }

    /** A file cut inside a letter still opens: the app starts, with every line that is whole. */
    @Test
    fun aCutOffFileStillOpens() {
        val id = LocalPrefs(dir).deviceId
        Files.write(file, "DEVICE_ID=$id\nWATCHED_FOLDER_PATH=/x/क".toByteArray().dropLast(1).toByteArray())
        assertEquals(id, LocalPrefs(dir).deviceId)
    }
}
