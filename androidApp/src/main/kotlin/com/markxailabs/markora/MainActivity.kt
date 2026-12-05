package com.markxailabs.markora

import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

private const val TAG = "markora"
private const val IMPORTING = "Importing…"

/**
 * Owns the import job and its status (WR-05). A fold/unfold or rotation recreates the activity but
 * keeps this ViewModel, so the copy is not cancelled mid-way and its result still reaches the screen.
 */
class ImportViewModel(app: Application) : AndroidViewModel(app) {
    var status by mutableStateOf("")

    fun start(uri: Uri, mime: String) {
        val ctx = getApplication<Application>()
        status = IMPORTING
        viewModelScope.launch {
            status = importStatus(mime, ok = { Log.i(TAG, it) }, fail = { Log.w(TAG, it) }) {
                withContext(Dispatchers.IO) {
                    val name = displayName(ctx.contentResolver, uri)
                    val input = ctx.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
                    name to input.use { copyAndHash(it, File(ctx.filesDir, "import"), safeExt(name)) }
                }
            }
        }
    }
}

/** Untrusted: used only for [safeExt] and the on-screen status. */
private fun displayName(resolver: ContentResolver, uri: Uri): String? =
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
    }

class MainActivity : ComponentActivity() {
    private var accepted by mutableStateOf(false)
    private val imports: ImportViewModel by viewModels()
    private var status: String
        get() = imports.status
        set(v) { imports.status = v }

    /** A share that arrived before consent; nothing is read from it until onAccept (LEGAL-01). */
    private var pendingShare: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val marker = File(filesDir, "consent-v$CONSENT_VERSION")
        accepted = marker.exists() // decided before the first composition (C-03)
        if (!accepted) Log.i(TAG, "CONSENT_SHOWN v$CONSENT_VERSION")

        // A recreation (fold/unfold, rotation) re-delivers the same intent: import it only once.
        // The ViewModel keeps the live status across a recreation; the saved copy only matters after
        // process death, when an import that was running can no longer finish.
        if (status.isEmpty()) {
            val saved = savedInstanceState?.getString(KEY_STATUS).orEmpty()
            status = if (saved == IMPORTING) "Import interrupted: share the file again." else saved
        }
        if (savedInstanceState?.getBoolean(KEY_HANDLED) != true) pendingShare = intent.takeIf(::isShare)
        if (accepted) importPending()

        setContent {
            App(
                consentAccepted = accepted,
                onAccept = {
                    marker.createNewFile()
                    accepted = true
                    importPending()
                },
                content = {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(AppConfig.APP_NAME, style = MaterialTheme.typography.headlineMedium)
                        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodyMedium)
                    }
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!isShare(intent)) return
        pendingShare = intent
        if (accepted) importPending()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_HANDLED, pendingShare == null)
        outState.putString(KEY_STATUS, status)
    }

    private fun isShare(intent: Intent) = intent.action == Intent.ACTION_SEND

    private fun importPending() {
        val share = pendingShare ?: return
        pendingShare = null
        val uri = streamUri(share) ?: run {
            status = "Nothing to import: the share had no file."
            return
        }
        if (!isShareableScheme(uri.scheme)) {
            Log.w(TAG, "IMPORT_REFUSED non-content URI")
            status = "Not imported: only shared files (content://) are accepted."
            return
        }
        val mime = (share.type ?: contentResolver.getType(uri))?.takeIf { MIME.matches(it) } ?: "unknown"
        imports.start(uri, mime)
    }

    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private companion object {
        const val KEY_HANDLED = "shareHandled"
        const val KEY_STATUS = "status"

        // ponytail: an odd sender-supplied type is logged as "unknown" rather than escaped.
        val MIME = Regex("[A-Za-z0-9.+_-]{1,50}/[A-Za-z0-9.+*_-]{1,50}")
    }
}
