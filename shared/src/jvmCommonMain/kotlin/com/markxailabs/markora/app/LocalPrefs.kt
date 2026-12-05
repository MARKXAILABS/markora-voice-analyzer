package com.markxailabs.markora.app

import com.markxailabs.markora.core.Ids
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/** The only keys LocalPrefs holds (C-02). Never a secret; consent lives in ConsentMarker. */
enum class PrefKey { DEVICE_ID, SORT_KEY, SORT_DIR, FILTERS, PLAYBACK_SPEED }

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
        Files.writeString(file, StringWriter().also { props.store(it, null) }.toString())
    }

    val deviceId: String = synchronized(this) { get(PrefKey.DEVICE_ID) ?: Ids.newV7().also { set(PrefKey.DEVICE_ID, it) } }
}
