package com.markxailabs.markora.desktop

import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.RefuseReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration

/** What a tray menu item does (UI-SPEC "Mac specifics"). */
enum class TrayAction { OpenWindow, OpenSettings, SyncNow, Quit }

data class TrayEntry(val label: String, val action: TrayAction)

/**
 * The tray menu (D-04, UI-SPEC E8): "Open {APP_NAME}", "Sync Now", "Quit {APP_NAME}"; on Plaud auth loss the first
 * item becomes "Plaud sign-in expired. Reconnect…", which opens Settings.
 */
fun trayMenu(appName: String, alerts: Set<AlertKind>): List<TrayEntry> = listOf(
    if (AlertKind.NEEDS_RECONNECT in alerts) {
        TrayEntry("Plaud sign-in expired. Reconnect…", TrayAction.OpenSettings)
    } else {
        TrayEntry("Open $appName", TrayAction.OpenWindow)
    },
    TrayEntry("Sync Now", TrayAction.SyncNow),
    TrayEntry("Quit $appName", TrayAction.Quit),
)

/**
 * One process per vault (T-14, D-30): an OS file lock on `<dataDir>/instance.lock`, taken before the graph is
 * built. The OS drops it when the process dies, so a crash never leaves the app locked out.
 */
object SingleInstance {
    // POSIX record locks belong to the process: closing ANY channel on the file drops them all. So a second
    // acquire in this JVM must never open (and close) the file; it is answered from this set instead.
    private val heldHere = ConcurrentHashMap.newKeySet<Path>()

    /** The held lock (close to release), or null when another holder (this process or another) has it. */
    fun acquire(dir: Path): AutoCloseable? {
        Files.createDirectories(dir)
        val file = dir.resolve("instance.lock").toAbsolutePath().normalize()
        if (!heldHere.add(file)) return null
        val channel = try {
            FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        } catch (e: Exception) {
            heldHere.remove(file)
            throw e
        }
        val lock = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (lock == null) { // another process holds it
            channel.close()
            heldHere.remove(file)
            return null
        }
        return AutoCloseable {
            lock.release()
            channel.close()
            heldHere.remove(file)
        }
    }
}

/**
 * Dropped or picked URIs → import sources (D-17, T-02-11-4): regular files only, symlinks and directories are
 * skipped (`NOFOLLOW_LINKS` on the check and on the open), non-file URIs too. The display name is the file name,
 * never a path; the bytes are copied by the importer, the source is never moved. The second list has one reason per
 * skipped item, for `LibraryController.import(sources, refused)`, so the notice counts it (P2-WR-05): a folder is not
 * an audio format; a symlink, a missing file or a non-file URI can't be imported from here (as on Android).
 */
fun importBatchFor(uris: List<String>): Pair<List<ImportSource>, List<RefuseReason>> {
    val sources = mutableListOf<ImportSource>()
    val refused = mutableListOf<RefuseReason>()
    for (uri in uris) {
        val p = runCatching { pathFromDropUri(uri) }.getOrNull()
        when {
            p != null && Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) -> sources += ImportSource(
                open = { Files.newInputStream(p, LinkOption.NOFOLLOW_LINKS) },
                displayName = p.fileName?.toString(),
                sizeBytes = runCatching { Files.size(p) }.getOrNull(),
            )
            p != null && Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS) -> refused += RefuseReason.NOT_AUDIO
            else -> refused += RefuseReason.OWN_APP_URI
        }
    }
    return sources to refused
}

/** The sources alone: the skipped items are lost, so a caller that tells the user takes [importBatchFor]. */
fun importSourcesFor(uris: List<String>): List<ImportSource> = importBatchFor(uris).first

/** D-04: wakes the graph every [interval] with [WakeReason.TIMER] until the scope ends (window hidden or not). */
fun CoroutineScope.syncTicker(interval: Duration, wake: suspend (WakeReason) -> Unit): Job = launch {
    while (isActive) {
        delay(interval)
        wake(WakeReason.TIMER)
    }
}
