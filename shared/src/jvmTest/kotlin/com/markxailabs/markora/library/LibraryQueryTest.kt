package com.markxailabs.markora.library

import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.app.PrefKey
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.LIBRARY_ROWS
import com.markxailabs.markora.db.LibraryRow
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.TranscriptSegmentEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.vault.VaultState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.io.path.createTempDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** D-24 and the three UI-02 probe edges (adjacency, empty, ordering) on the pure engine; then the query that feeds it. */
class LibraryQueryTest {
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val london = ZoneId.of("Europe/London")

    private fun ms(zone: ZoneId, y: Int, mo: Int, d: Int, h: Int = 12, mi: Int = 0, s: Int = 0, milli: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi, s, milli * 1_000_000).atZone(zone).toInstant().toEpochMilli()

    /** "Now" is 1 Dec 2026, 15:00 in Kolkata unless a test says otherwise. */
    private fun engine(zone: ZoneId = kolkata, now: Long = ms(zone, 2026, 12, 1, 15)) = LibraryEngine({ now }, zone, Locale.UK)

    private fun row(
        id: String,
        at: Long,
        dur: Long? = 60_000,
        title: String = "Recording $id",
        source: SourceKind = SourceKind.PLAUD,
        state: VaultState = VaultState.SAFE,
        folder: String? = null,
        added: Long = at,
    ) = RecordingRowModel(id, title, at, dur, source, state, null, remoteGone = false, folderId = folder, addedAtMs = added)

    private fun ids(rows: List<RecordingRowModel>) = rows.map { it.id }

    private val base = ms(kolkata, 2026, 11, 20)
    private val sample = listOf(
        row("a", base + 3_000, dur = 10 * 60_000, title = "banana", added = base + 10),
        row("b", base + 1_000, dur = null, title = "Apple", added = base + 30),
        row("c", base + 2_000, dur = 2 * 60_000, title = "cherry", added = base + 20),
    )

    @Test
    fun defaultSort() {
        val q = LibraryQuery()
        assertEquals(SortKey.RECORDED, q.sort)
        assertEquals(SortDir.DESC, q.dir)
        assertEquals(listOf("a", "c", "b"), ids(engine().apply(sample, emptySet(), q)))
    }

    @Test
    fun eachSortKey() {
        val e = engine()
        fun order(k: SortKey, d: SortDir) = ids(e.apply(sample, emptySet(), LibraryQuery(sort = k, dir = d)))
        assertEquals(listOf("a", "c", "b"), order(SortKey.RECORDED, SortDir.DESC))
        assertEquals(listOf("b", "c", "a"), order(SortKey.RECORDED, SortDir.ASC))
        assertEquals(listOf("b", "c", "a"), order(SortKey.ADDED, SortDir.DESC))
        assertEquals(listOf("a", "c", "b"), order(SortKey.ADDED, SortDir.ASC))
        // Null durations last in both directions.
        assertEquals(listOf("a", "c", "b"), order(SortKey.DURATION, SortDir.DESC))
        assertEquals(listOf("c", "a", "b"), order(SortKey.DURATION, SortDir.ASC))
        // Locale collation: "Apple" sorts with the a's, not before every lowercase title.
        assertEquals(listOf("b", "a", "c"), order(SortKey.TITLE, SortDir.ASC))
        assertEquals(listOf("c", "a", "b"), order(SortKey.TITLE, SortDir.DESC))
    }

    @Test
    fun tiesById() {
        val at = base
        val tied = listOf("m", "c", "x", "a", "q").map { row(it, at, dur = 5_000, title = "Same", added = at) }
        val e = engine()
        for (k in SortKey.entries) {
            for (d in SortDir.entries) {
                val orders = (1..3).map { seed -> ids(e.apply(tied.shuffled(Random(seed)), emptySet(), LibraryQuery(sort = k, dir = d))) }
                assertEquals(listOf("a", "c", "m", "q", "x"), orders[0], "$k $d: ties order by id ascending")
                assertEquals(1, orders.distinct().size, "$k $d: identical across shuffled inputs")
            }
        }
    }

    @Test
    fun sameInstantSeparate() {
        val at = ms(kolkata, 2026, 11, 20, 9)
        val groups = engine().view(listOf(row("r2", at), row("r1", at)), emptySet(), LibraryQuery()).groups!!
        assertEquals(1, groups.size)
        assertEquals(listOf("r1", "r2"), ids(groups.single().rows), "two rows, never merged")
        assertEquals("Fri 20 Nov 2026 · 2 recordings", groups.single().header)
    }

    @Test
    fun midnightAdjacency() {
        val late = ms(kolkata, 2026, 11, 20, 23, 59, 59, 999)
        val early = ms(kolkata, 2026, 11, 21, 0, 0, 0, 0)
        assertEquals(1L, early - late)
        val groups = engine().view(listOf(row("late", late), row("early", early)), emptySet(), LibraryQuery()).groups!!
        assertEquals(listOf("Sat 21 Nov 2026", "Fri 20 Nov 2026"), groups.map { it.label })
        assertEquals(listOf(listOf("early"), listOf("late")), groups.map { ids(it.rows) })
    }

    @Test
    fun dstDay() {
        // Europe/London springs forward at 01:00 on 29 Mar 2026: the day has 23 hours and is still one group.
        val rows = listOf(row("d1", ms(london, 2026, 3, 29, 0, 30)), row("d2", ms(london, 2026, 3, 29, 3, 0)), row("d3", ms(london, 2026, 3, 29, 23, 59)))
        val groups = engine(london, now = ms(london, 2026, 12, 1)).view(rows, emptySet(), LibraryQuery()).groups!!
        assertEquals(1, groups.size)
        assertEquals("Sun 29 Mar 2026 · 3 recordings", groups.single().header)
        // And the autumn change (25 Oct 2026, 25 hours): one group too.
        val fall = listOf(row("f1", ms(london, 2026, 10, 25, 0, 30)), row("f2", ms(london, 2026, 10, 25, 23, 30)))
        assertEquals(1, engine(london, now = ms(london, 2026, 12, 1)).view(fall, emptySet(), LibraryQuery()).groups!!.size)
    }

    @Test
    fun emptyInput() {
        val v = engine().view(emptyList(), emptySet(), LibraryQuery())
        assertEquals(emptyList(), v.groups)
        assertTrue(v.isEmpty)
        assertFalse(v.isFilteredEmpty)
        assertFalse(v.isFolderEmpty)
    }

    @Test
    fun filteredEmpty() {
        val v = engine().view(sample, emptySet(), LibraryQuery(sources = setOf(SourceKind.DRIVE)))
        assertTrue(v.rows.isEmpty())
        assertTrue(v.isFilteredEmpty)
        assertFalse(v.isEmpty)
        assertFalse(v.isFolderEmpty)
        assertEquals(emptyList(), v.groups)
    }

    @Test
    fun folderEmpty() {
        val v = engine().view(sample, emptySet(), LibraryQuery(folder = FolderFilter.Id("f-empty")))
        assertTrue(v.isFolderEmpty)
        assertFalse(v.isFilteredEmpty)
        // A folder with rows that a chip hides is filtered-empty, not folder-empty.
        val rows = sample + row("in", base, folder = "f1", source = SourceKind.IMPORT)
        val w = engine().view(rows, emptySet(), LibraryQuery(folder = FolderFilter.Id("f1"), sources = setOf(SourceKind.PLAUD)))
        assertTrue(w.isFilteredEmpty)
        assertFalse(w.isFolderEmpty)
    }

    @Test
    fun singleRow() {
        val groups = engine().view(listOf(row("one", ms(kolkata, 2026, 11, 2))), emptySet(), LibraryQuery()).groups!!
        assertEquals(1, groups.size)
        assertEquals(1, groups.single().count)
        assertEquals("Mon 2 Nov 2026 · 1 recording", groups.single().header)
    }

    @Test
    fun manyRows() {
        val rows = (0 until 7).map { row("m$it", ms(kolkata, 2026, 11, 2, 8 + it)) }
        val g = engine().view(rows, emptySet(), LibraryQuery()).groups!!.single()
        assertEquals("Mon 2 Nov 2026 · 7 recordings", g.header)
        assertEquals((6 downTo 0).map { "m$it" }, ids(g.rows))
    }

    @Test
    fun todayYesterday() {
        val e = engine() // now = 1 Dec 2026 15:00 Kolkata
        val rows = listOf(
            row("t", ms(kolkata, 2026, 12, 1, 0, 0)),
            row("y", ms(kolkata, 2026, 11, 30, 23, 59, 59, 999)),
            row("o", ms(kolkata, 2026, 11, 29, 10)),
        )
        val labels = e.view(rows, emptySet(), LibraryQuery()).groups!!.map { it.header }
        assertEquals(listOf("Today · 1 recording", "Yesterday · 1 recording", "Sun 29 Nov 2026 · 1 recording"), labels)
        assertEquals(LocalDate.of(2026, 12, 1), e.today())
    }

    @Test
    fun flatForDurationAndTitle() {
        val e = engine()
        assertNull(e.view(sample, emptySet(), LibraryQuery(sort = SortKey.DURATION)).groups)
        assertNull(e.view(sample, emptySet(), LibraryQuery(sort = SortKey.TITLE, dir = SortDir.ASC)).groups)
        // "Date added" groups by the day each row was added.
        val added = listOf(row("x", ms(kolkata, 2026, 1, 5), added = ms(kolkata, 2026, 11, 28)))
        assertEquals("Sat 28 Nov 2026", e.view(added, emptySet(), LibraryQuery(sort = SortKey.ADDED)).groups!!.single().label)
    }

    @Test
    fun filters() {
        val e = engine()
        val min = 60_000L
        val rows = listOf(
            row("p", base, source = SourceKind.PLAUD, state = VaultState.SAFE, dur = 5 * min - 1),
            row("i", base, source = SourceKind.IMPORT, state = VaultState.CANT_PLAY_HERE, dur = 5 * min),
            row("d", base, source = SourceKind.DRIVE, state = VaultState.DOWNLOADING, dur = 30 * min, folder = "f1"),
            row("w", base, state = VaultState.WAITING, dur = 120 * min, folder = "gone"),
            row("n", base, state = VaultState.NEEDS_ATTENTION, dur = 120 * min - 1),
            row("x", base, state = VaultState.DAMAGED, dur = null),
            row("m", base, state = VaultState.MISSING, dur = 30 * min - 1),
        )
        fun f(q: LibraryQuery) = ids(e.apply(rows, setOf("gone"), q)).sorted()
        assertEquals(listOf("i"), f(LibraryQuery(sources = setOf(SourceKind.IMPORT))))
        assertEquals(listOf("d", "i"), f(LibraryQuery(sources = setOf(SourceKind.IMPORT, SourceKind.DRIVE))))
        // Vault state words: Safe (incl. Can't play here), Not yet safe, Needs attention (incl. damaged and missing).
        assertEquals(listOf("i", "p"), f(LibraryQuery(states = setOf(StateFilter.SAFE))))
        assertEquals(listOf("d", "w"), f(LibraryQuery(states = setOf(StateFilter.NOT_YET_SAFE))))
        assertEquals(listOf("m", "n", "x"), f(LibraryQuery(states = setOf(StateFilter.NEEDS_ATTENTION))))
        // Duration bands, inclusive lower bounds; unknown durations match no band.
        assertEquals(listOf("p"), f(LibraryQuery(durations = setOf(DurationBand.UNDER_5_MIN))))
        assertEquals(listOf("i", "m"), f(LibraryQuery(durations = setOf(DurationBand.FROM_5_TO_30_MIN))))
        assertEquals(listOf("d", "n"), f(LibraryQuery(durations = setOf(DurationBand.FROM_30_MIN_TO_2_H))))
        assertEquals(listOf("w"), f(LibraryQuery(durations = setOf(DurationBand.OVER_2_H))))
        // Folders: All, Unfiled (no folder or a soft-deleted one), one folder; a deleted folder's view is empty.
        assertEquals(rows.map { it.id }.sorted(), f(LibraryQuery(folder = FolderFilter.All)))
        assertEquals(listOf("i", "m", "n", "p", "w", "x"), f(LibraryQuery(folder = FolderFilter.Unfiled)))
        assertEquals(listOf("d"), f(LibraryQuery(folder = FolderFilter.Id("f1"))))
        assertEquals(emptyList(), f(LibraryQuery(folder = FolderFilter.Id("gone"))))
        // Combined: AND across groups, OR within one.
        assertEquals(listOf("d"), f(LibraryQuery(sources = setOf(SourceKind.DRIVE, SourceKind.IMPORT), states = setOf(StateFilter.NOT_YET_SAFE))))
        assertEquals(3, LibraryQuery(sources = setOf(SourceKind.DRIVE, SourceKind.IMPORT), dayEpoch = 1).activeCount)
    }

    /** D-19: four chips over the transcript's state. A recording without a badge yet (null) fits none of them. */
    @Test
    fun fourTranscriptChips() {
        assertEquals(
            listOf("Not transcribed", "Transcript in progress", "Transcript failed", "Transcribed"),
            TranscriptFilter.entries.map(::transcriptLabel),
        )
        val e = engine()
        val rows = TranscriptState.entries.map { row(it.name, base).copy(transcriptState = it) } + row("no badge", base)
        fun f(vararg t: TranscriptFilter) = ids(e.apply(rows, emptySet(), LibraryQuery(transcripts = t.toSet()))).toSet()
        assertEquals(setOf("NOT_TRANSCRIBED"), f(TranscriptFilter.NOT_TRANSCRIBED))
        assertEquals(setOf("QUEUED", "TRANSCRIBING", "ON_HOLD"), f(TranscriptFilter.IN_PROGRESS))
        assertEquals(setOf("FAILED"), f(TranscriptFilter.FAILED))
        assertEquals(setOf("TRANSCRIBED", "NO_SPEECH"), f(TranscriptFilter.TRANSCRIBED))
        // None, several, or all four can be chosen; only "none" shows the recording without a badge.
        assertEquals(ids(rows).toSet(), f())
        assertEquals(setOf("FAILED", "NOT_TRANSCRIBED"), f(TranscriptFilter.FAILED, TranscriptFilter.NOT_TRANSCRIBED))
        assertEquals(ids(rows).toSet() - "no badge", f(*TranscriptFilter.entries.toTypedArray()))
        // It counts as a filter, narrows together with the other groups, and "Clear filters" clears it.
        val q = LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED, TranscriptFilter.IN_PROGRESS), sources = setOf(SourceKind.PLAUD))
        assertEquals(3, q.activeCount)
        assertEquals(LibraryQuery(), q.cleared())
        assertTrue(e.view(rows, emptySet(), q.copy(sources = setOf(SourceKind.DRIVE))).isFilteredEmpty)
        assertTrue(e.view(listOf(row("no badge", base)), emptySet(), LibraryQuery(transcripts = setOf(TranscriptFilter.FAILED))).isFilteredEmpty)
    }

    @Test
    fun dayFilterInLocalZone() {
        val late = ms(kolkata, 2026, 11, 20, 23, 59, 59, 999)
        val early = ms(kolkata, 2026, 11, 21, 0, 0)
        val rows = listOf(row("late", late), row("early", early))
        val day = LocalDate.of(2026, 11, 20).toEpochDay()
        assertEquals(listOf("late"), ids(engine().apply(rows, emptySet(), LibraryQuery(dayEpoch = day))))
        // Same instants, UTC: 23:59:59.999 IST is 18:29:59.999 UTC, so both are 20 Nov there.
        assertEquals(listOf("early", "late"), ids(engine(ZoneId.of("UTC")).apply(rows, emptySet(), LibraryQuery(dayEpoch = day))))
    }

    @Test
    fun countsByDay() {
        val e = engine()
        val d1 = ms(kolkata, 2026, 11, 20, 9)
        val rows = (0 until 120).map { row("c$it", d1 + it, state = if (it % 2 == 0) VaultState.SAFE else VaultState.WAITING) } +
            row("other", ms(kolkata, 2026, 11, 21, 0, 0))
        val counts = e.countsByDay(rows)
        assertEquals(120, counts[LocalDate.of(2026, 11, 20).toEpochDay()], "unsafe rows count too")
        assertEquals(1, counts[LocalDate.of(2026, 11, 21).toEpochDay()])
        assertEquals("99+", countLabel(100))
        assertEquals("99", countLabel(99))
        assertEquals("1", countLabel(1))

        val grid = e.monthGrid(java.time.YearMonth.of(2026, 11), counts, LocalDate.of(2026, 11, 21).toEpochDay())
        assertEquals("November 2026", grid.title)
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), grid.weekdayInitials, "UK weeks start on Monday")
        assertEquals(6, grid.cells.takeWhile { it == null }.size, "1 Nov 2026 is a Sunday")
        val cells = grid.cells.filterNotNull()
        assertEquals(30, cells.size)
        assertEquals(120, cells.single { it.dayOfMonth == 20 }.count)
        assertTrue(cells.single { it.dayOfMonth == 21 }.isSelected)
        assertEquals(0, cells.single { it.dayOfMonth == 22 }.count)
        assertEquals(listOf(1), e.monthGrid(java.time.YearMonth.of(2026, 12), counts, null).cells.filterNotNull().filter { it.isToday }.map { it.dayOfMonth })
        // A US locale starts the week on Sunday.
        val us = LibraryEngine({ d1 }, kolkata, Locale.US).monthGrid(java.time.YearMonth.of(2026, 11), counts, null)
        assertEquals("S", us.weekdayInitials.first())
        assertEquals(0, us.cells.takeWhile { it == null }.size)
    }

    @Test
    fun prefsRoundTrip() {
        val dir = createTempDirectory("prefs")
        val q = LibraryQuery(
            sort = SortKey.DURATION, dir = SortDir.ASC, sources = setOf(SourceKind.IMPORT, SourceKind.DRIVE),
            states = setOf(StateFilter.NEEDS_ATTENTION), durations = setOf(DurationBand.OVER_2_H),
            folder = FolderFilter.Id("f-1"), dayEpoch = 20_000,
        )
        LocalPrefs(dir).libraryQuery = q
        assertEquals(q, LocalPrefs(dir).libraryQuery, "a new process reads the same choice")
        LocalPrefs(dir).libraryQuery = LibraryQuery(folder = FolderFilter.Unfiled)
        assertEquals(LibraryQuery(folder = FolderFilter.Unfiled), LocalPrefs(dir).libraryQuery)

        // Unknown values fall back to the defaults instead of failing.
        val fresh = createTempDirectory("prefs-bad")
        assertEquals(LibraryQuery(), LocalPrefs(fresh).libraryQuery, "nothing stored: defaults")
        LocalPrefs(fresh).apply {
            set(PrefKey.SORT_KEY, "LOUDNESS")
            set(PrefKey.SORT_DIR, "SIDEWAYS")
            set(PrefKey.FILTERS, "{\"sources\":[\"FAX\"]}")
        }
        assertEquals(LibraryQuery(), LocalPrefs(fresh).libraryQuery)
        LocalPrefs(fresh)[PrefKey.FILTERS] = "not json"
        assertEquals(LibraryQuery(), LocalPrefs(fresh).libraryQuery)

        // Playback speed (UI-SPEC assumption 12): persisted, out-of-range reads as 1.0.
        LocalPrefs(fresh).playbackSpeed = 1.5f
        assertEquals(1.5f, LocalPrefs(fresh).playbackSpeed)
        LocalPrefs(fresh)[PrefKey.PLAYBACK_SPEED] = "9"
        assertEquals(1.0f, LocalPrefs(fresh).playbackSpeed)
    }

    /** The library's one query on a real Room file (D-19, UI-03). */
    private fun vault(block: suspend VaultDatabase.() -> Unit) = runBlocking {
        val db = openVaultDatabase(createTempDirectory("library-rows").resolve("vault.db"))
        try {
            db.block()
        } finally {
            db.close()
        }
    }

    private suspend fun VaultDatabase.sql(statement: String) = useWriterConnection { c -> c.usePrepared(statement) { it.step() } }

    private suspend fun VaultDatabase.libraryRows() = recordingDao().observeLibraryRows().first()

    private suspend fun VaultDatabase.recording(id: String) = recordingDao().insertIgnore(
        RecordingEntity(
            id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
            userTitleHlc = null, recordedAtMs = 1, durationMs = 9_000, audioVariant = "AUDIO", audioSha256 = null,
            duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
            sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
        ),
    )

    private suspend fun VaultDatabase.run(id: String, recordingId: String = "r") = transcriptDao().insertRun(
        TranscriptEntity(
            id = id, recordingId = recordingId, audioSha256 = "ab".repeat(32), deviceId = "device-1", provider = "deepgram",
            model = "nova-3", language = "multi", params = "language=multi", createdAtMs = 1,
        ),
    )

    private suspend fun VaultDatabase.job(
        id: String, run: String, state: String, at: Long, done: Long? = null, total: Long? = null, error: String? = null, recordingId: String = "r",
    ) =
        jobDao().insertIgnore(
            JobEntity(
                id = id, kind = "TRANSCRIBE", recordingId = recordingId, dedupeKey = run, state = state, phase = null, attempt = 0, nextRunAtMs = at,
                leaseOwner = null, leaseUntilMs = null, progressDone = done, progressTotal = total, remoteRef = null, resultRef = null,
                errorKind = error, errorDetail = null, createdAtMs = at, updatedAtMs = at,
            ),
        )

    private suspend fun VaultDatabase.line(run: String) = transcriptDao().insertLines(
        listOf(TranscriptSegmentEntity(transcriptId = run, idx = 0, startMs = 0, endMs = 1, speakerId = null, text = "one", words = ByteArray(16))),
    )

    @Test
    fun twoRunsOneRow() = vault {
        assertEquals(emptyList(), libraryRows(), "an empty library")
        recording("r")
        recording("other")
        jobDao().enqueue("DOWNLOAD_AUDIO", "r", nowMs = 50) // newer than both runs, and no concern of theirs
        jobDao().byDedupe("DOWNLOAD_AUDIO", "r")!!.let { jobDao().setProgress(it.id, 7, 9, 50) }
        for (id in listOf("a", "b")) run(id)
        line("a")
        transcriptDao().complete("a", 10, activeHlc = "1")
        job("j1", "a", "DONE", at = 10, done = 1, total = 1)
        job("j2", "b", "RUNNING", at = 20, done = 13, total = 33)

        suspend fun r(): LibraryRow {
            val rows = libraryRows()
            assertEquals(listOf("other", "r"), rows.map { it.id }.sorted(), "two runs and three jobs are still one row")
            rows.single { it.id == "other" }.let {
                assertEquals(listOf(null, null, null, false, false), listOf(it.jobState, it.transcriptJobState, it.transcriptPartsTotal, it.hasCurrentRun, it.currentRunHasWords))
            }
            return rows.single { it.id == "r" }
        }
        r().let {
            assertEquals(listOf<Any?>("QUEUED", 7L, 9L), listOf(it.jobState, it.progressDone, it.progressTotal), "the download keeps its own columns")
            assertEquals(listOf<Any?>("RUNNING", null, 13L, 33L), listOf(it.transcriptJobState, it.transcriptErrorKind, it.transcriptPartsDone, it.transcriptPartsTotal))
            assertEquals(true to true, it.hasCurrentRun to it.currentRunHasWords, "the finished run is there while the next one works")
        }
        assertEquals(r(), r(), "read twice, the same")

        // The next run ends without a word: it is the current one now, and the words of the older run are not its own.
        transcriptDao().complete("b", 30, activeHlc = "2")
        assertEquals("b", transcriptDao().currentRun("r")?.id)
        r().let { assertEquals(true to false, it.hasCurrentRun to it.currentRunHasWords) }
        transcriptDao().makeCurrent("a", activeHlc = "3")
        r().let { assertEquals(true to true, it.hasCurrentRun to it.currentRunHasWords, "the kept run was chosen again") }

        assertEquals(1, recordingDao().setDuplicateOf("r", "other"))
        assertEquals(listOf("other"), libraryRows().map { it.id }, "a duplicate stays hidden, its runs too")
    }

    @Test
    fun sameMillisecondIsStable() {
        val jobs = listOf(Triple("j1", "a", "FAILED"), Triple("j3", "b", "RUNNING"), Triple("j2", "c", "BLOCKED"))
        for (order in listOf(jobs, jobs.reversed())) vault {
            recording("r")
            for ((id, run, state) in order) {
                run(run)
                job(id, run, state, at = 20, error = if (state == "RUNNING") null else "AUTH")
            }
            repeat(3) { libraryRows().single().let { assertEquals("RUNNING" to null, it.transcriptJobState to it.transcriptErrorKind) } }

            run("d")
            job("j0", "d", "QUEUED", at = 21)
            assertEquals("QUEUED", libraryRows().single().transcriptJobState, "the time of creation comes before the id")
        }
    }

    /** #c-10-screen, "Which run speaks": asking again wakes up the old job, which is older than the one that failed after it. */
    @Test
    fun theRunAtWorkSpeaks() = vault {
        recording("r")
        val jobs = jobDao()
        suspend fun says() = libraryRows().single().let { listOf<Any?>(it.transcriptJobState, it.transcriptErrorKind, it.transcriptPartsDone) }
        run("hindi")
        job("j1", "hindi", "FAILED", at = 10, error = "NETWORK")
        run("mixed")
        job("j2", "mixed", "FAILED", at = 20, error = "HTTP_4XX")
        assertEquals(listOf<Any?>("FAILED", "HTTP_4XX", null), says())

        assertEquals(1, jobs.retryTranscript("hindi", 30))
        assertEquals(listOf<Any?>("QUEUED", null, null), says())
        assertEquals(1, jobs.claim("j1", "me", 40, 99))
        jobs.setProgress("j1", 4, 33, 41)
        assertEquals(listOf<Any?>("RUNNING", null, 4L), says())
        assertEquals(1, jobs.finish("j1", "me", "FAILED", 1, 42, "NETWORK", null, null, 42))
        assertEquals(listOf<Any?>("FAILED", "NETWORK", 4L), says(), "what happened last, and not what was asked for last")

        // Two at work: they do not take turns with every step of their progress.
        run("tamil")
        job("j0", "tamil", "QUEUED", at = 50, done = 1)
        assertEquals(1, jobs.retryTranscript("hindi", 60))
        assertEquals(1, jobs.claim("j1", "me", 61, 99))
        for (step in 5L..8L) {
            jobs.setProgress("j1", step, 33, 60 + step)
            assertEquals(listOf<Any?>("QUEUED", null, 1L), says(), "the one that was inserted last")
        }
    }

    /** One question, asked in two places: for three runs of one recording, each in every state, with equal times and with others. */
    @Test
    fun rowAndCardAgree() = vault {
        val states = listOf("QUEUED", "RUNNING", "WAITING_REMOTE", "BLOCKED", "FAILED", "DONE")
        val atWork = states.take(3)
        val expected = mutableMapOf<String, Long>()
        for (a in states) for (b in states) for (c in states) for (times in listOf(listOf(5L, 5L, 5L), listOf(5L, 6L, 7L), listOf(7L, 6L, 5L), listOf(5L, 7L, 7L))) {
            val r = "$a $b $c $times"
            recording(r)
            val runs = listOf(a, b, c)
            for ((i, state) in runs.withIndex()) {
                run("$r-$i", r)
                job("${9 - i} $r", "$r-$i", state, at = times[i], done = i.toLong(), recordingId = r)
            }
            expected[r] = ((0..2).lastOrNull { runs[it] in atWork } ?: (0..2).last { times[it] == times.max() }).toLong()
        }
        val rows = libraryRows().associate { it.id to it.transcriptPartsDone }
        val cards = expected.keys.associateWith { transcriptDao().observeRuns(it).first().first().partsDone }
        for ((place, says) in mapOf("the row" to rows, "the card" to cards)) {
            val wrong = expected.filter { (r, run) -> says[r] != run }
            assertEquals(0, wrong.size, "$place names another run in so many of ${expected.size}: ${wrong.entries.firstOrNull()}")
        }
    }

    /** #c-02-schema: an answer and the word times of 30 hours are megabytes, and this query runs on every change. */
    @Test
    fun rowQueryNeverReadsBlobs() {
        for (blob in listOf("responseGz", "words", "machineWords")) {
            assertFalse(Regex("\\b$blob\\b", RegexOption.IGNORE_CASE).containsMatchIn(LIBRARY_ROWS), "the library query names $blob")
        }
        assertFalse('*' in LIBRARY_ROWS, "and it takes no column it does not name")
        assertTrue("transcript_segment" in LIBRARY_ROWS && "TRANSCRIBE" in LIBRARY_ROWS, "this is the text that was meant")
    }

    @Test
    fun tenThousandRows() = vault {
        val each = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 10000)"
        sql(
            """INSERT INTO recording (id, sourceKind, sourceKey, title, recordedAtMs, missedListCount, discoveredAtMs)
               $each SELECT 'r' || i, 'PLAUD', 'k' || i, 'Fixture', i, 0, i FROM n""",
        )
        sql(
            """INSERT INTO transcript (id, recordingId, audioSha256, deviceId, provider, model, language, params, createdAtMs, completedAtMs, activeHlc)
               $each SELECT 't' || i, 'r' || i, 'ab', 'device-1', 'deepgram', 'nova-3', 'multi', 'language=multi', i, i, 'h' || i FROM n""",
        )
        sql(
            """INSERT INTO job (id, kind, recordingId, dedupeKey, state, attempt, nextRunAtMs, createdAtMs, updatedAtMs)
               $each SELECT 'j' || i, 'TRANSCRIBE', 'r' || i, 't' || i, 'DONE', 0, i, i, i FROM n""",
        )
        sql(
            """INSERT INTO transcript_segment (transcriptId, idx, startMs, endMs, text, words)
               $each SELECT 't' || i, 0, 0, 1, 'one', x'00' FROM n WHERE i % 2 = 0""",
        )

        val plan = useReaderConnection { c ->
            c.usePrepared("EXPLAIN QUERY PLAN $LIBRARY_ROWS") { st ->
                val detail = st.getColumnNames().indexOf("detail")
                buildList { while (st.step()) add(st.getText(detail)) }
            }
        }
        assertEquals(emptyList(), plan.filter { it.startsWith("SCAN") }, "a table is read whole: $plan")
        for (index in listOf("index_job_recordingId", "index_transcript_recordingId", "index_transcript_segment_transcriptId_idx")) {
            assertTrue(plan.any { it.startsWith("SEARCH") && index in it }, "$index is not used: $plan")
        }

        val rows = libraryRows()
        assertEquals(10_000, rows.size)
        assertEquals(setOf("DONE" to true), rows.map { it.transcriptJobState to it.hasCurrentRun }.toSet())
        assertEquals(5_000, rows.count { it.currentRunHasWords })
    }
}
