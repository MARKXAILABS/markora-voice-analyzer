package com.markxailabs.markora.app

import com.markxailabs.markora.core.AppLog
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

    /** A file cut inside a letter still opens: the app starts, with every line that is whole. */
    @Test
    fun aCutOffFileStillOpens() {
        val id = LocalPrefs(dir).deviceId
        Files.write(file, "DEVICE_ID=$id\nWATCHED_FOLDER_PATH=/x/क".toByteArray().dropLast(1).toByteArray())
        assertEquals(id, LocalPrefs(dir).deviceId)
    }
}
