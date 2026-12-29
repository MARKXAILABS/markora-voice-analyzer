package com.markxailabs.markora.library

import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.transcript.TranscriptState
import com.markxailabs.markora.ui.library.RecordingRowModel
import com.markxailabs.markora.vault.VaultState
import java.text.Collator
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * The library's sort, filter, day grouping, day counts and month grid (D-24), pure over the row list the one Room
 * Flow emits. Zone, locale and clock are injected so tests pin midnight, DST and "Today". The zone is asked for each
 * time: the user may travel while the app stays open.
 * ponytail: everything runs in memory per emission; fine to ~10k recordings, push filters into SQL above that.
 */
class LibraryEngine(
    private val clock: Clock,
    val zone: () -> ZoneId = ZoneId::systemDefault,
    private val locale: Locale = Locale.getDefault(),
) {
    constructor(clock: Clock, zone: ZoneId, locale: Locale = Locale.getDefault()) : this(clock, { zone }, locale)
    private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)
    private val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
    private val collator = Collator.getInstance(locale)

    fun today(): LocalDate = day(clock.nowMs())

    fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone()).toLocalDate()

    /** Filter, then sort; equal keys order by id ascending in both directions, so the order is total (UI-02 ordering). */
    fun apply(rows: List<RecordingRowModel>, deletedFolderIds: Set<String>, q: LibraryQuery): List<RecordingRowModel> =
        rows.filter { matches(it, deletedFolderIds, q) }.sortedWith(comparator(q.sort, q.dir))

    /** [apply] plus the day groups (date sorts) and which empty state the list pane shows. */
    fun view(rows: List<RecordingRowModel>, deletedFolderIds: Set<String>, q: LibraryQuery): LibraryView {
        val out = apply(rows, deletedFolderIds, q)
        val folderEmpty = out.isEmpty() && rows.isNotEmpty() && q.folder != FolderFilter.All &&
            rows.none { inFolder(it, deletedFolderIds, q.folder) }
        return LibraryView(
            rows = out,
            groups = if (q.groupsByDay) groupByDay(out, today(), q.sort) else null,
            isEmpty = rows.isEmpty(),
            isFolderEmpty = folderEmpty,
            isFilteredEmpty = out.isEmpty() && rows.isNotEmpty() && !folderEmpty,
        )
    }

    /**
     * Consecutive rows on one local day form one group, in the order given (so call it on sorted rows). Two rows at
     * one instant stay two rows; 23:59:59.999 and 00:00 land in their own days; a DST day is one day (UI-02 adjacency).
     */
    fun groupByDay(rows: List<RecordingRowModel>, today: LocalDate, key: SortKey = SortKey.RECORDED): List<DayGroup> {
        val groups = mutableListOf<DayGroup>()
        var current: LocalDate? = null
        var bucket = mutableListOf<RecordingRowModel>()
        fun flush() {
            val d = current ?: return
            groups += DayGroup(dayLabel(d, today), bucket.size, bucket)
        }
        for (r in rows) {
            val d = day(if (key == SortKey.ADDED) r.addedAtMs else r.recordedAtMs)
            if (d != current) {
                flush()
                current = d
                bucket = mutableListOf()
            }
            bucket += r
        }
        flush()
        return groups
    }

    /** Recordings per local day of recording (epoch day → count); every row counts, safe or not (E2-partial). */
    fun countsByDay(rows: List<RecordingRowModel>): Map<Long, Int> =
        rows.groupingBy { day(it.recordedAtMs).toEpochDay() }.eachCount()

    /** The month grid: locale month name and first day of the week, leading blanks, today and the selected day marked. */
    fun monthGrid(month: YearMonth, counts: Map<Long, Int>, selectedEpoch: Long?): MonthGrid {
        val first = WeekFields.of(locale).firstDayOfWeek
        val weekdays = (0L until 7L).map { first.plus(it) }
        val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
        val today = today().toEpochDay()
        val days = (1..month.lengthOfMonth()).map { dom ->
            val epoch = month.atDay(dom).toEpochDay()
            DayCell(dom, epoch, counts[epoch] ?: 0, isToday = epoch == today, isSelected = epoch == selectedEpoch)
        }
        return MonthGrid(
            title = monthFormat.format(month),
            weekdayInitials = weekdays.map { it.initial() },
            cells = List(lead) { null } + days,
        )
    }

    private fun DayOfWeek.initial(): String = getDisplayName(TextStyle.NARROW_STANDALONE, locale)

    private fun dayLabel(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> dayFormat.format(d)
    }

    private fun matches(r: RecordingRowModel, deleted: Set<String>, q: LibraryQuery): Boolean =
        (q.sources.isEmpty() || r.source in q.sources) &&
            (q.states.isEmpty() || stateOf(r.vaultState) in q.states) &&
            // No badge yet (null) fits no chip, like an unknown duration below.
            (q.transcripts.isEmpty() || r.transcriptState?.let(::transcriptOf) in q.transcripts) &&
            (q.durations.isEmpty() || r.durationMs?.let(::bandOf) in q.durations) &&
            inFolder(r, deleted, q.folder) &&
            (q.dayEpoch == null || day(r.recordedAtMs).toEpochDay() == q.dayEpoch)

    /** A row whose folder is soft-deleted shows as Unfiled (D-23): it keeps its folderId so Undo restores it. */
    private fun inFolder(r: RecordingRowModel, deleted: Set<String>, f: FolderFilter): Boolean = when (f) {
        FolderFilter.All -> true
        FolderFilter.Unfiled -> r.folderId == null || r.folderId in deleted
        is FolderFilter.Id -> r.folderId == f.id && f.id !in deleted
    }

    private fun comparator(key: SortKey, dir: SortDir): Comparator<RecordingRowModel> {
        val byKey: Comparator<RecordingRowModel> = when (key) {
            SortKey.RECORDED -> compareBy { it.recordedAtMs }
            SortKey.ADDED -> compareBy { it.addedAtMs }
            SortKey.TITLE -> Comparator { a, b -> collator.compare(a.title, b.title) }
            // Unknown durations sort last in both directions.
            SortKey.DURATION -> Comparator { a, b ->
                val x = a.durationMs
                val y = b.durationMs
                when {
                    x == null && y == null -> 0
                    x == null -> 1
                    y == null -> -1
                    dir == SortDir.DESC -> y.compareTo(x)
                    else -> x.compareTo(y)
                }
            }
        }
        val directed = if (dir == SortDir.DESC && key != SortKey.DURATION) byKey.reversed() else byKey
        return directed.thenBy { it.id }
    }

    companion object {
        private const val MIN = 60_000L

        fun bandOf(durationMs: Long): DurationBand = when {
            durationMs < 5 * MIN -> DurationBand.UNDER_5_MIN
            durationMs < 30 * MIN -> DurationBand.FROM_5_TO_30_MIN
            durationMs < 120 * MIN -> DurationBand.FROM_30_MIN_TO_2_H
            else -> DurationBand.OVER_2_H
        }

        /** The same three classes as the banners: Needs attention = needs attention, damaged or missing (D-13). */
        fun stateOf(s: VaultState): StateFilter = when (s) {
            VaultState.SAFE, VaultState.CANT_PLAY_HERE -> StateFilter.SAFE
            VaultState.NEEDS_ATTENTION, VaultState.DAMAGED, VaultState.MISSING -> StateFilter.NEEDS_ATTENTION
            else -> StateFilter.NOT_YET_SAFE
        }

        /** The four transcript chips (03 D-19). No `else`: a new state must be given its chip here. */
        fun transcriptOf(s: TranscriptState): TranscriptFilter = when (s) {
            TranscriptState.NOT_TRANSCRIBED -> TranscriptFilter.NOT_TRANSCRIBED
            TranscriptState.QUEUED, TranscriptState.TRANSCRIBING, TranscriptState.ON_HOLD -> TranscriptFilter.IN_PROGRESS
            TranscriptState.FAILED -> TranscriptFilter.FAILED
            TranscriptState.TRANSCRIBED, TranscriptState.NO_SPEECH -> TranscriptFilter.TRANSCRIBED
        }
    }
}
