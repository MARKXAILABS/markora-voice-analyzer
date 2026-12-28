package com.markxailabs.markora.desktop

import java.net.URI
import java.nio.file.Path
import java.nio.file.Paths

// The Phase-1 hash-named copy (importFile/safeExt) is gone (D-12, D-32): imports go through the shared Importer,
// and the copies it left under <dataDir>/import are adopted by AppGraph start (02-08), never deleted.

/** Compose Desktop's `DragData.FilesList.readFiles()` yields URI strings (C7); only `file:` is accepted. */
fun pathFromDropUri(uri: String): Path {
    val u = URI(uri)
    require(u.scheme.equals("file", ignoreCase = true)) { "not a file URI" }
    return Paths.get(u)
}
