package com.markxailabs.markora

import java.io.File
import java.io.InputStream

// RED stub: signatures only, wrong values (replaced in GREEN).
data class Imported(val file: File, val bytes: Long, val sha256: String)

fun safeExt(displayName: String?): String = ""

fun copyAndHash(input: InputStream, importDir: File, ext: String): Imported = Imported(File(importDir, ext), -1, "")
