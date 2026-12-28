package com.markxailabs.markora

/**
 * Share-target gate (WR-04): only `content://` is read. `ContentResolver.openInputStream` opens
 * `file://` (and `android.resource://`) inside this app's own process with its permissions, so
 * another app could otherwise make this app copy its own private files. Exact match, as the resolver uses.
 * [com.markxailabs.markora.importer.AndroidImport.classify] calls it for its scheme check.
 */
fun isShareableScheme(scheme: String?): Boolean = scheme == "content"
