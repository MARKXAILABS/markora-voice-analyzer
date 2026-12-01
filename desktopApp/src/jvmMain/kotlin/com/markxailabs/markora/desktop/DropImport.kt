package com.markxailabs.markora.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** RED stubs (01-08 Task 3). */
data class Imported(val file: Path, val bytes: Long, val sha256: String, val mime: String)

fun pathFromDropUri(uri: String): Path = Paths.get(uri)

fun safeExt(displayName: String?): String = "bin"

fun importFile(src: Path, importDir: Path): Imported {
    Files.createDirectories(importDir)
    val dst = importDir.resolve(src.fileName.toString())
    Files.copy(src, dst)
    return Imported(dst, Files.size(dst), "", "unknown")
}
