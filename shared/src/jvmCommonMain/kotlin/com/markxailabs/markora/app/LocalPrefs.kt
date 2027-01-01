package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.library.FolderFilter
import com.markxailabs.markora.library.LibraryQuery
import com.markxailabs.markora.library.SortDir
import com.markxailabs.markora.library.SortKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import java.util.zip.CRC32

/** The only keys LocalPrefs holds (C-02). Never a secret; consent lives in ConsentMarker. */
enum class PrefKey {
    DEVICE_ID, SORT_KEY, SORT_DIR, FILTERS, PLAYBACK_SPEED, SKIP_SILENCE, TRANSCRIBE_NEW, CALENDAR_OPEN, WATCHED_FOLDER_PATH,
    KEY_SINCE, SWITCH_ON_SINCE, HELD_IDS, PUT_OFF_IDS, KEY_REMOVED,
}

/**
 * A set of values in two files of the same content (#c-10-screen, T-13). The file that holds the good values is never written
 * first, so wherever a write stops, one of the two is whole: with the values from before the change, or with those after it.
 * The first line of each is `#` and a sum of what follows, which tells a whole file from one that a write stopped in. No move
 * and no delete verb (C-16). Not covered: a power cut that takes back what the system had not put on the disk yet.
 *
 * Not safe for two threads: the caller holds a lock. [needed]: an error while they are read goes to the caller; without it there
 * are no values then.
 */
private class TwoFiles(private val own: Path, private val copy: Path, needed: Boolean) {
    val values = Properties()

    /** Holds the good values: the file they were read from, later the one written last. */
    private var good: Path

    /** The last [write] did not reach both files. */
    var failed = false
        private set

    init {
        val first = runCatching { bytes(own) }
        val second = runCatching { bytes(copy) }.getOrNull()
        good = if (!isWhole(first.getOrNull()) && isWhole(second)) copy else own
        try {
            // Decoded leniently: a file cut off inside a letter must not stop the app from starting.
            (if (good == copy) second else first.getOrThrow())?.let { values.load(StringReader(it.decodeToString())) }
        } catch (e: Exception) {
            if (needed) throw e
            values.clear()
        }
    }

    /** What the next start would read. */
    fun onDisk(): Properties = TwoFiles(own, copy, needed = false).values

    /** False when the values are not in both files now. It is logged by its class alone. */
    fun write(): Boolean = put().also { failed = !it }

    private fun put(): Boolean = try {
        val text = StringWriter().also { values.store(it, null) }.toString().trimEnd('\n').toByteArray()
        for (file in if (good == own) listOf(copy, own) else listOf(own, copy)) {
            over(file, "#${sumOf(text)}\n".toByteArray() + text + NEW_LINE)
            good = file
        }
        true
    } catch (e: IOException) {
        AppLog.event("prefs", "write" to "FAILED", "error" to e::class.simpleName)
        false
    }

    /** Over the old bytes, never emptied first. Blank lines cover what is left of a longer file. */
    private fun over(file: Path, text: ByteArray) {
        Files.createDirectories(file.parent)
        val left = if (Files.exists(file)) Files.size(file) - text.size else 0
        val whole = text + ByteArray(left.coerceAtLeast(0).toInt()) { NEW_LINE }
        Files.write(file, whole, StandardOpenOption.CREATE, StandardOpenOption.WRITE) // no-delete-allow: prefs-write
    }

    private companion object {
        const val NEW_LINE = '\n'.code.toByte()
        val SUM_LINE = Regex("#[0-9a-f]{8}")

        fun bytes(file: Path): ByteArray? = if (Files.isRegularFile(file)) Files.readAllBytes(file) else null

        fun sumOf(bytes: ByteArray) = CRC32().apply { update(bytes) }.value.toString(16).padStart(8, '0')

        /** A file without a sum is one of an older build, and that is whole when its first line is. */
        fun isWhole(bytes: ByteArray?): Boolean {
            val line = bytes?.indexOf(NEW_LINE)?.takeIf { it >= 0 } ?: return false
            val sum = bytes.decodeToString(0, line).takeIf(SUM_LINE::matches) ?: return true
            return sum == "#" + sumOf(bytes.copyOfRange(line + 1, bytes.indexOfLast { it != NEW_LINE } + 1))
        }
    }
}

/** A correction that could not be stored: the line it is for, what the user typed, and what the line read then (D-16). */
@Serializable
data class KeptDraft(val lineId: Long, val text: String, val reads: String) {
    override fun toString() = "KeptDraft(lineId=$lineId, chars=${text.length})"
}

/**
 * Per-device settings outside the DB (C-02): `prefs.properties` in `dataDir` and its copy, see [TwoFiles]. Not synced.
 * [deviceId] (UUIDv7) is created once; it feeds HLCs. A write that stops or fails changes no setting on the disk but to its new
 * value (T-13). One that fails is logged and never thrown (the setters run in click handlers): the value lasts for this run,
 * and the next write that succeeds stores it too (P3-WR-19). Until then [refused] says so, and [storeAgain] is such a write.
 */
// ponytail: one synchronized rewrite of both files per change; fine for a handful of keys written on user action.
class LocalPrefs(dataDir: Path) {
    private val settings = TwoFiles(dataDir.resolve("prefs.properties"), dataDir.resolve("prefs.copy.properties"), needed = true)

    private val _refused = MutableStateFlow(0)

    /** How many writes of the settings were refused since the last one that was not; 0: the files hold what is in force. */
    val refused: StateFlow<Int> = _refused.asStateFlow()

    /** By recording, as JSON, in files of their own (T-12): no byte of a text can touch a setting. Also the lock for them. */
    private val drafts = TwoFiles(dataDir.resolve("drafts.properties"), dataDir.resolve("drafts.copy.properties"), needed = false)

    @Synchronized
    operator fun get(key: PrefKey): String? = settings.values.getProperty(key.name)

    operator fun set(key: PrefKey, value: String) {
        store(key, value)
    }

    /** Null takes the key out. False when it could not be written. */
    @Synchronized
    private fun store(key: PrefKey, value: String?): Boolean {
        if (value == null) settings.values.remove(key.name) else settings.values.setProperty(key.name, value)
        return storeAgain()
    }

    /** Writes every setting as it is now, and so also those that were [refused]. False when the files refuse once more. */
    @Synchronized
    fun storeAgain(): Boolean = settings.write().also { stored -> _refused.update { if (stored) 0 else it + 1 } }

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

    /** What [transcribesNew] would say after a restart: not the same while the user's choice is [refused]. */
    @Synchronized
    fun nextStartTranscribesNew(isMac: Boolean): Boolean = settings.onDisk().getProperty(PrefKey.TRANSCRIBE_NEW.name)?.toBooleanStrictOrNull() ?: isMac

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

    /** The corrections that could not be stored, by recording (D-16). One that cannot be read is none. */
    fun keptDrafts(): Map<String, KeptDraft> = synchronized(drafts) {
        drafts.values.stringPropertyNames().mapNotNull { of -> keptOf(drafts.values.getProperty(of))?.let { of to it } }.toMap()
    }

    /**
     * What is kept for a recording becomes what [now] makes of it; null takes it out. [now] is called inside the lock, so it must
     * not wait for anything. Nothing is written when the files hold that already. False when it is not in both of them.
     */
    fun keepDraft(recordingId: String, now: (KeptDraft?) -> KeptDraft?): Boolean = synchronized(drafts) {
        val was = drafts.values.getProperty(recordingId)
        val new = now(was?.let(::keptOf))?.let { JSON.encodeToString(KeptDraft.serializer(), it) }
        if (new == was && !drafts.failed) return true
        if (new == null) drafts.values.remove(recordingId) else drafts.values.setProperty(recordingId, new)
        drafts.write()
    }

    private fun keptOf(json: String): KeptDraft? = try {
        JSON.decodeFromString(KeptDraft.serializer(), json)
    } catch (e: IllegalArgumentException) { // also what the decoder throws; its message quotes the text
        null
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
