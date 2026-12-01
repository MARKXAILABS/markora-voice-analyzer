package com.markxailabs.markora.desktop

import com.markxailabs.markora.CONSENT_VERSION
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Versioned consent acknowledgement on the desktop (C-03). The data dir never derives from APP_NAME (C-02). */
object ConsentMarker {
    private val markerName = "consent-v$CONSENT_VERSION"

    fun dataDir(): Path =
        Paths.get(System.getProperty("user.home"), "Library", "Application Support", "com.markxailabs.markora")

    fun isAccepted(dir: Path): Boolean = Files.exists(dir.resolve(markerName))

    /** Call only from onAccept. Idempotent and safe when two callers race. */
    fun accept(dir: Path) {
        Files.createDirectories(dir)
        try {
            Files.createFile(dir.resolve(markerName))
        } catch (_: FileAlreadyExistsException) {
            // already accepted: nothing to do
        }
    }
}
