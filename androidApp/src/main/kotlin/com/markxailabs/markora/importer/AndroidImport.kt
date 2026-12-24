package com.markxailabs.markora.importer

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.markxailabs.markora.isShareableScheme
import java.io.IOException
import java.io.InputStream

/** What the share sheet or the SAF picker handed us may be read (D-17). */
sealed interface UriVerdict {
    data object Accept : UriVerdict

    data class Refuse(val reason: RefuseReason) : UriVerdict
}

/** At most [Importer.MAX_BATCH] items kept, in order; [overflow] counts the rest (C-11, T-02-14-3). */
data class Capped<T>(val kept: List<T>, val overflow: Int)

/**
 * Android's way into the one importer (C-11, D-17): share intents and SAF results become [ImportSource]s. Only
 * `content://` URIs that another app serves are read. `file://` would be opened with this app's own permissions,
 * and a URI from one of this app's own providers would copy its private files (the confused deputy, T-02-14-1),
 * so both are refused with the own-provider line. The display name only ever becomes [ImportSource.displayName],
 * which the importer sanitises into a title; it is never logged and never part of a path.
 */
object AndroidImport {
    fun classify(scheme: String?, authority: String?, ownPackage: String, providerPackage: String?): UriVerdict {
        val provider = providerAuthority(authority)
        return if (isShareableScheme(scheme) && provider != null && !provider.startsWith(ownPackage) && providerPackage != ownPackage) {
            UriVerdict.Accept
        } else {
            UriVerdict.Refuse(RefuseReason.OWN_APP_URI)
        }
    }

    /**
     * The authority Android looks the provider up by: `content://<user id>@<authority>` reaches the same provider, so a
     * raw comparison would let this app's own through (P1-WR-06). Cut at the last `@`, as `ContentProvider` does.
     */
    internal fun providerAuthority(authority: String?): String? = authority?.substringAfterLast('@')

    /** The streams an intent carries: SEND has one, SEND_MULTIPLE a list; any other action has none. */
    fun <T> streamUris(action: String?, single: T?, multiple: List<T?>?): Capped<T> = cap(
        when (action) {
            Intent.ACTION_SEND -> listOfNotNull(single)
            Intent.ACTION_SEND_MULTIPLE -> multiple.orEmpty().filterNotNull()
            else -> emptyList()
        },
    )

    fun <T> cap(all: List<T>): Capped<T> = Capped(all.take(Importer.MAX_BATCH), (all.size - Importer.MAX_BATCH).coerceAtLeast(0))

    /**
     * One [ImportSource] per accepted URI, in order, and one reason per refused one. Queries the provider (name and
     * size) and opens every file ([source]), so call it off the main thread, at once, while the grant is live.
     */
    fun sourcesFor(context: Context, uris: List<Uri>): Pair<List<ImportSource>, List<RefuseReason>> {
        val resolver = context.contentResolver
        val sources = mutableListOf<ImportSource>()
        val refused = mutableListOf<RefuseReason>()
        for (uri in uris) {
            val authority = providerAuthority(uri.authority)
            val provider = authority?.let { runCatching { context.packageManager.resolveContentProvider(it, 0)?.packageName }.getOrNull() }
            when (val verdict = classify(uri.scheme, authority, context.packageName, provider)) {
                UriVerdict.Accept -> {
                    val (name, size) = describe(resolver, uri)
                    sources += source(name, size) { resolver.openInputStream(uri) ?: throw IOException() }
                }
                is UriVerdict.Refuse -> refused += verdict.reason
            }
        }
        return sources to refused
    }

    /**
     * Opens the file now, not when the importer reaches it (one file at a time, minutes later in a big batch): the read
     * grant ends when the user leaves the screen, an open stream does not (P1-WR-05). A failed open is kept for the
     * importer, which reports that file as GRANT_LOST. It opens and closes every source except one listed over its size
     * cap, so that one is not opened here either. At most [Importer.MAX_BATCH] streams are open at once.
     */
    internal fun source(name: String?, size: Long?, open: () -> InputStream): ImportSource {
        if (size != null && size > Importer.MAX_FILE_BYTES) return ImportSource(open, name, size)
        val stream = runCatching(open)
        return ImportSource({ stream.getOrThrow() }, name, size)
    }

    /** DISPLAY_NAME and SIZE, each null when the provider leaves it out or refuses the query. */
    private fun describe(resolver: ContentResolver, uri: Uri): Pair<String?, Long?> = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null to null
            val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val s = c.getColumnIndex(OpenableColumns.SIZE)
            (if (n >= 0 && !c.isNull(n)) c.getString(n) else null) to (if (s >= 0 && !c.isNull(s)) c.getLong(s) else null)
        }
    }.getOrNull() ?: (null to null)
}
