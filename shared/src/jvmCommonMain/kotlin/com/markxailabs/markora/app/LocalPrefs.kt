package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortDir
import com.markxailabs.markora.library.SortKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.Properties

/** The only keys LocalPrefs holds (C-02). Never a secret; consent lives in ConsentMarker. */
enum class PrefKey {
    DEVICE_ID, SORT_KEY, SORT_DIR, FILTERS, PLAYBACK_SPEED, SKIP_SILENCE, TRANSCRIBE_NEW, CALENDAR_OPEN, WATCHED_FOLDER_PATH,
    KEY_SINCE, SWITCH_ON_SINCE, HELD_IDS, PUT_OFF_IDS, KEY_REMOVED,
}

/**
 * Per-device settings outside the DB (C-02): one `prefs.properties` in `dataDir`, rewritten whole with
 * `Files.writeString` (no move or delete verb). Not synced. [deviceId] (UUIDv7) is created once; it feeds HLCs.
 * A write that fails is logged and never thrown (the setters run in click handlers): the value lasts for this run, and
 * the next write that succeeds stores it too (P3-WR-19).
 */
// ponytail: one synchronized file rewrite per change; fine for a handful of keys written on user action.
class LocalPrefs(dataDir: Path) {
    private val file: Path = dataDir.resolve("prefs.properties")
    private val props = Properties().apply {
        // Decoded leniently: a file cut off inside a letter must not stop the app from starting.
        if (Files.isRegularFile(file)) load(StringReader(Files.readAllBytes(file).decodeToString()))
    }

    @Synchronized
    operator fun get(key: PrefKey): String? = props.getProperty(key.name)

    operator fun set(key: PrefKey, value: String) {
        store(key, value)
    }

    /** Null takes the key out. False when the file could not be written. */
    @Synchronized
    private fun store(key: PrefKey, value: String?): Boolean {
        if (value == null) props.remove(key.name) else props.setProperty(key.name, value)
        return try {
            Files.createDirectories(file.parent)
            val text = StringWriter().also { props.store(it, null) }.toString()
            // Over the old bytes, never emptied first: a full disk or a kill leaves the old settings, not none. Blank lines
            // cover what is left of a longer file. ponytail: not atomic; a temp file and a move need a C-02/C-16 change.
            val left = if (Files.exists(file)) Files.size(file) - text.toByteArray().size else 0
            val whole = text + "\n".repeat(left.coerceAtLeast(0).toInt())
            Files.writeString(file, whole, StandardOpenOption.CREATE, StandardOpenOption.WRITE) // no-delete-allow: prefs-write
            true
        } catch (e: IOException) {
            AppLog.event("prefs", "write" to "FAILED", "error" to e::class.simpleName)
            false
        }
    }

    val deviceId: String = synchronized(this) { get(PrefKey.DEVICE_ID) ?: Ids.newV7().also { set(PrefKey.DEVICE_ID, it) } }

    /**
     * The library's sort and filters (D-24), kept per device: `SORT_KEY`, `SORT_DIR` as enum names and `FILTERS` as
     * compact JSON. A sort key this build does not know and a corrupt file fall back to the default; an unknown name
     * among the filters is dropped and the others stay.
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
            return LibraryQuery(
                sort, dir, known(f.sources), known(f.states), known(f.durations), f.folder, f.dayEpoch, known(f.transcripts),
            )
        }
        set(q) {
            set(PrefKey.SORT_KEY, q.sort.name)
            set(PrefKey.SORT_DIR, q.dir.name)
            val f = Filters(names(q.sources), names(q.states), names(q.durations), q.folder, q.dayEpoch, names(q.transcripts))
            set(PrefKey.FILTERS, JSON.encodeToString(Filters.serializer(), f))
        }

    /** The last playback speed (UI-SPEC assumption 12, D-22 range 0.75–2.0); anything else reads as 1.0. */
    var playbackSpeed: Float
        get() = get(PrefKey.PLAYBACK_SPEED)?.toFloatOrNull()?.takeIf { it in 0.75f..2.0f } ?: 1.0f
        set(v) = set(PrefKey.PLAYBACK_SPEED, v.toString())

    /** "Skip silence" (D-18), off on a fresh install; anything but true reads as off (T-03-33-1). */
    var skipSilence: Boolean
        get() = get(PrefKey.SKIP_SILENCE) == "true"
        set(v) = set(PrefKey.SKIP_SILENCE, v.toString())

    /** "Transcribe new recordings" (D-04) as the user chose it; null: never chosen, then [transcribesNew] says what goes. */
    var transcribeNew: Boolean?
        get() = get(PrefKey.TRANSCRIBE_NEW)?.toBooleanStrictOrNull()
        set(v) {
            if (v != null) set(PrefKey.TRANSCRIBE_NEW, v.toString())
        }

    /** On on the Mac and off on Android until the user chooses, so two devices do not both pay for one recording. */
    fun transcribesNew(isMac: Boolean): Boolean = transcribeNew ?: isMac

    /** Since when a Deepgram key is saved, and since when [transcribesNew] says yes; null while it is not so (D-05, `AutoTranscribe`). */
    var keySinceMs: Long?
        get() = get(PrefKey.KEY_SINCE)?.toLongOrNull()
        set(v) {
            if (v == null && keySinceMs != null) store(PrefKey.KEY_REMOVED, "true")
            store(PrefKey.KEY_SINCE, v?.toString())
        }

    /** A Deepgram key is or was saved on this device: without one now, it was removed (03 UI-SPEC "No key"). */
    val hadKey: Boolean get() = keySinceMs != null || get(PrefKey.KEY_REMOVED) == "true"

    var switchOnSinceMs: Long?
        get() = get(PrefKey.SWITCH_ON_SINCE)?.toLongOrNull()
        set(v) {
            store(PrefKey.SWITCH_ON_SINCE, v?.toString())
        }

    /** The recordings that the flood guard held back (D-05). */
    val heldIds: Set<String> get() = ids(PrefKey.HELD_IDS)

    /** [ids] become the [heldIds]. False when that is not on the disk, and so would not outlast this run. */
    fun hold(ids: Set<String>): Boolean = store(PrefKey.HELD_IDS, ids.joinToString("\n"))

    /** The recordings that the user put off with "Not now" (D-05). */
    var putOffIds: Set<String>
        get() = ids(PrefKey.PUT_OFF_IDS)
        set(v) = set(PrefKey.PUT_OFF_IDS, v.joinToString("\n"))

    private fun ids(key: PrefKey): Set<String> = get(key).orEmpty().split("\n").filter { it.isNotEmpty() }.toSet()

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

    /** The choices by name, read as text: one name this build does not know is dropped alone ([known]), not the whole file. */
    @Serializable
    private data class Filters(
        val sources: Set<String> = emptySet(),
        val states: Set<String> = emptySet(),
        val durations: Set<String> = emptySet(),
        val folder: FolderFilter = FolderFilter.All,
        val dayEpoch: Long? = null,
        val transcripts: Set<String> = emptySet(),
    )

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true }

        inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: fallback

        inline fun <reified E : Enum<E>> known(names: Set<String>): Set<E> = enumValues<E>().filter { it.name in names }.toSet()

        fun names(chosen: Set<Enum<*>>): Set<String> = chosen.map { it.name }.toSet()
    }
}
