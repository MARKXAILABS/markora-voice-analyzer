package com.markxailabs.markora.library

import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.ui.library.RecordingRowModel
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** UI-SPEC Filters › Sort by. RECORDED is the default; ADDED is `recording.discoveredAtMs` for every source (C-03). */
enum class SortKey { RECORDED, ADDED, DURATION, TITLE }

/** DESC = newest / longest first / Z–A; ASC = oldest / shortest first / A–Z. */
enum class SortDir { DESC, ASC }

/** UI-SPEC vault state chips: three disjoint classes over the derived state (D-13). */
enum class StateFilter { SAFE, NOT_YET_SAFE, NEEDS_ATTENTION }

/**
 * UI-SPEC transcript chips (03 D-19). IN_PROGRESS is queued, transcribing or on hold; TRANSCRIBED includes "No speech
 * found". A recording whose transcript state is not known yet (no badge) belongs to none.
 */
enum class TranscriptFilter { NOT_TRANSCRIBED, IN_PROGRESS, FAILED, TRANSCRIBED }

/** UI-SPEC duration chips; each lower bound is inclusive (5 min is "5–30 min", 2 h is "Over 2 h"). */
enum class DurationBand { UNDER_5_MIN, FROM_5_TO_30_MIN, FROM_30_MIN_TO_2_H, OVER_2_H }

/** The current view (D-23 smart views are filters): All recordings, Unfiled, or one folder. */
@Serializable
sealed interface FolderFilter {
    @Serializable @SerialName("all")
    data object All : FolderFilter

    @Serializable @SerialName("unfiled")
    data object Unfiled : FolderFilter

    @Serializable @SerialName("folder")
    data class Id(val id: String) : FolderFilter
}

/**
 * One sort + filter choice (D-24), applied in memory over the one Room Flow by `LibraryEngine`. Persisted per
 * device by `LocalPrefs.libraryQuery` (never synced). [dayEpoch] is a local calendar day (`LocalDate.toEpochDay`).
 */
@Serializable
data class LibraryQuery(
    val sort: SortKey = SortKey.RECORDED,
    val dir: SortDir = SortDir.DESC,
    val sources: Set<SourceKind> = emptySet(),
    val states: Set<StateFilter> = emptySet(),
    val durations: Set<DurationBand> = emptySet(),
    val folder: FolderFilter = FolderFilter.All,
    val dayEpoch: Long? = null,
    val transcripts: Set<TranscriptFilter> = emptySet(),
) {
    /** "Filters · {n}": one per active chip (each source, state, transcript, duration and the day). The folder is the view, not a chip. */
    val activeCount: Int get() = sources.size + states.size + transcripts.size + durations.size + (if (dayEpoch != null) 1 else 0)

    /** Date sorts group by local day; duration and title sorts are a flat list (UI-SPEC Timeline list). */
    val groupsByDay: Boolean get() = sort == SortKey.RECORDED || sort == SortKey.ADDED

    /** "Clear filters": every chip off; sort, direction and the current view stay. */
    fun cleared(): LibraryQuery =
        copy(sources = emptySet(), states = emptySet(), durations = emptySet(), dayEpoch = null, transcripts = emptySet())
}

/** One sticky day header and its rows. [label] is "Today", "Yesterday" or "Mon 1 Dec 2026". */
data class DayGroup(val label: String, val count: Int, val rows: List<RecordingRowModel>) {
    /** "Today · 3 recordings" (UI-SPEC Timeline list, E1-zero-one-many). */
    val header: String get() = "$label · ${recordingsLabel(count)}"
}

/** What the list pane shows for one query: the rows in order, day groups for date sorts, and which empty state applies. */
data class LibraryView(
    val rows: List<RecordingRowModel>,
    /** Null for duration and title sorts (flat list). */
    val groups: List<DayGroup>?,
    /** The library itself has no rows. */
    val isEmpty: Boolean,
    /** Rows exist, the chosen folder has none (and no chip removed them): "This folder is empty". */
    val isFolderEmpty: Boolean,
    /** Rows exist, the chips exclude every one: "No recordings match these filters". */
    val isFilteredEmpty: Boolean,
)

/** One month of the calendar (UI-SPEC Calendar month grid); locale work is done by `LibraryEngine.monthGrid`. */
data class MonthGrid(val title: String, val weekdayInitials: List<String>, val cells: List<DayCell?>)

/** A day of the month grid; null cells pad the first week to the locale's first day of the week. */
data class DayCell(val dayOfMonth: Int, val dayEpoch: Long, val count: Int, val isToday: Boolean, val isSelected: Boolean)

/** The outcome of creating or renaming a folder (D-23); the dialog maps each refusal to its inline copy. */
sealed interface FolderResult {
    data class Ok(val id: String) : FolderResult
    data object EmptyName : FolderResult
    data object DuplicateName : FolderResult
    /** A Plaud folder (sync owns it, UI-SPEC assumption 8) or one that no longer exists. */
    data object NotEditable : FolderResult
    /** The write was refused. The name is free and still to be saved, so the dialog stays. */
    data object NotSaved : FolderResult
}

/** The undo token of a folder delete: which folder, and how many recordings now show as Unfiled. */
data class FolderDeleted(val folderId: String, val recordings: Int)

/** UI-SPEC "Delete folder" snackbar. */
fun folderDeletedMessage(d: FolderDeleted): String = "Folder deleted. ${recordingsLabel(d.recordings)} moved to Unfiled."

/** "1 recording" / "{n} recordings" (UI-SPEC Copywriting plurals). */
fun recordingsLabel(n: Int): String = if (n == 1) "1 recording" else "$n recordings"

/** A calendar count: "99+" above 99 (E2-overflow). Here, not in the JVM engine, because the grid composable draws it. */
fun countLabel(n: Int): String = if (n > 99) "99+" else n.toString()

/** UI-SPEC copy for each choice. */
fun sortLabel(k: SortKey): String = when (k) {
    SortKey.RECORDED -> "Date recorded"
    SortKey.ADDED -> "Date added"
    SortKey.DURATION -> "Duration"
    SortKey.TITLE -> "Title"
}

fun dirLabel(k: SortKey, d: SortDir): String = when (k) {
    SortKey.RECORDED, SortKey.ADDED -> if (d == SortDir.DESC) "Newest first" else "Oldest first"
    SortKey.DURATION -> if (d == SortDir.DESC) "Longest first" else "Shortest first"
    SortKey.TITLE -> if (d == SortDir.ASC) "A–Z" else "Z–A"
}

/** The direction a sort key starts in: newest / longest first, but titles A–Z. */
fun defaultDir(k: SortKey): SortDir = if (k == SortKey.TITLE) SortDir.ASC else SortDir.DESC

fun stateLabel(s: StateFilter): String = when (s) {
    StateFilter.SAFE -> "Safe"
    StateFilter.NOT_YET_SAFE -> "Not yet safe"
    StateFilter.NEEDS_ATTENTION -> "Needs attention"
}

/** Each label names the transcript: the active chip ("Transcript failed ×") stands without its group title. */
fun transcriptLabel(t: TranscriptFilter): String = when (t) {
    TranscriptFilter.NOT_TRANSCRIBED -> "Not transcribed"
    TranscriptFilter.IN_PROGRESS -> "Transcript in progress"
    TranscriptFilter.FAILED -> "Transcript failed"
    TranscriptFilter.TRANSCRIBED -> "Transcribed"
}

fun durationLabel(b: DurationBand): String = when (b) {
    DurationBand.UNDER_5_MIN -> "Under 5 min"
    DurationBand.FROM_5_TO_30_MIN -> "5–30 min"
    DurationBand.FROM_30_MIN_TO_2_H -> "30 min–2 h"
    DurationBand.OVER_2_H -> "Over 2 h"
}
