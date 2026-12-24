package com.markxailabs.markora.app

import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.library.DurationBand
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortDir
import com.markxailabs.markora.library.SortKey
import com.markxailabs.markora.library.StateFilter
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Properties

/** The only keys LocalPrefs holds (C-02). Never a secret; consent lives in ConsentMarker. */
enum class PrefKey { DEVICE_ID, SORT_KEY, SORT_DIR, FILTERS, PLAYBACK_SPEED, CALENDAR_OPEN, WATCHED_FOLDER_PATH }

/**
 * Per-device settings outside the DB (C-02): one `prefs.properties` in `dataDir`, rewritten whole with
 * `Files.writeString` (no move or delete verb). Not synced. [deviceId] (UUIDv7) is created once; it feeds HLCs.
 */
// ponytail: one synchronized file rewrite per change; fine for a handful of keys written on user action.
class LocalPrefs(dataDir: Path) {
    private val file: Path = dataDir.resolve("prefs.properties")
    private val props = Properties().apply {
        if (Files.isRegularFile(file)) load(StringReader(Files.readString(file)))
    }

    @Synchronized
    operator fun get(key: PrefKey): String? = props.getProperty(key.name)

    @Synchronized
    operator fun set(key: PrefKey, value: String) {
        props.setProperty(key.name, value)
        Files.createDirectories(file.parent)
        Files.writeString(file, StringWriter().also { props.store(it, null) }.toString()) // no-delete-allow: prefs-write
    }

    val deviceId: String = synchronized(this) { get(PrefKey.DEVICE_ID) ?: Ids.newV7().also { set(PrefKey.DEVICE_ID, it) } }

    /**
     * The library's sort and filters (D-24), kept per device: `SORT_KEY`, `SORT_DIR` as enum names and `FILTERS` as
     * compact JSON. A value this build does not know (a renamed enum, a corrupt file) falls back to the default.
     */
    var libraryQuery: LibraryQuery
        get() {
            val sort = enumOr(get(PrefKey.SORT_KEY), SortKey.RECORDED)
            val dir = enumOr(get(PrefKey.SORT_DIR), SortDir.DESC)
            val f = get(PrefKey.FILTERS)?.let {
                try {
                    JSON.decodeFromString(Filters.serializer(), it)
                } catch (e: SerializationException) {
                    null
                } catch (e: IllegalArgumentException) {
                    null
                }
            } ?: Filters()
            return LibraryQuery(sort, dir, f.sources, f.states, f.durations, f.folder, f.dayEpoch)
        }
        set(q) {
            set(PrefKey.SORT_KEY, q.sort.name)
            set(PrefKey.SORT_DIR, q.dir.name)
            set(PrefKey.FILTERS, JSON.encodeToString(Filters.serializer(), Filters(q.sources, q.states, q.durations, q.folder, q.dayEpoch)))
        }

    /** The last playback speed (UI-SPEC assumption 12, D-22 range 0.75–2.0); anything else reads as 1.0. */
    var playbackSpeed: Float
        get() = get(PrefKey.PLAYBACK_SPEED)?.toFloatOrNull()?.takeIf { it in 0.75f..2.0f } ?: 1.0f
        set(v) = set(PrefKey.PLAYBACK_SPEED, v.toString())

    /** The inline calendar's expanded state (UI-SPEC Library list pane item 4: "the collapsed state persists per device"). */
    var calendarOpen: Boolean
        get() = get(PrefKey.CALENDAR_OPEN) == "true"
        set(v) = set(PrefKey.CALENDAR_OPEN, v.toString())

    /**
     * DRIVE-BUILD: FALLBACK (C-14): the Mac's watched Drive-for-desktop folder, chosen in Settings; null until then.
     * A local path on this device only; never logged and never shown beyond its last segment.
     */
    var watchedFolder: Path?
        get() = get(PrefKey.WATCHED_FOLDER_PATH)?.let { runCatching { Paths.get(it) }.getOrNull() }
        set(v) {
            if (v != null) set(PrefKey.WATCHED_FOLDER_PATH, v.toString())
        }

    @Serializable
    private data class Filters(
        val sources: Set<SourceKind> = emptySet(),
        val states: Set<StateFilter> = emptySet(),
        val durations: Set<DurationBand> = emptySet(),
        val folder: FolderFilter = FolderFilter.All,
        val dayEpoch: Long? = null,
    )

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }

        inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: fallback
    }
}
