package com.markxailabs.markora

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

class MainActivity : ComponentActivity() {
    private var accepted by mutableStateOf(false)
    private var status by mutableStateOf("")

    /** A share that arrived before consent; nothing is read from it until onAccept (LEGAL-01). */
    private var pendingShare: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val marker = File(filesDir, "consent-v$CONSENT_VERSION")
        accepted = marker.exists() // decided before the first composition (C-03)
        if (!accepted) Log.i(TAG, "CONSENT_SHOWN v$CONSENT_VERSION")

        // A recreation (fold/unfold, rotation) re-delivers the same intent: import it only once.
        status = savedInstanceState?.getString(KEY_STATUS).orEmpty()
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
                status = status,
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
        status = "Importing…"
        lifecycleScope.launch {
            status = try {
                val (name, r) = withContext(Dispatchers.IO) {
                    val name = displayName(uri)
                    val input = contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
                    name to input.use { copyAndHash(it, File(filesDir, "import"), safeExt(name)) }
                }
                // C-03: mime, bytes and sha256 only; never the display name (recording titles).
                Log.i(TAG, "IMPORT_OK mime=$mime bytes=${r.bytes} sha256=${r.sha256}")
                "Imported ${name ?: "(unnamed file)"}\n${r.bytes} bytes\nSHA-256 ${r.sha256}"
            } catch (e: Exception) {
                Log.w(TAG, "IMPORT_FAIL ${e.javaClass.simpleName}")
                "Import failed (${e.javaClass.simpleName})."
            }
        }
    }

    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    /** Untrusted: used only for [safeExt] and the on-screen status. */
    private fun displayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }

    private companion object {
        const val TAG = "markora"
        const val KEY_HANDLED = "shareHandled"
        const val KEY_STATUS = "status"

        // ponytail: an odd sender-supplied type is logged as "unknown" rather than escaped.
        val MIME = Regex("[A-Za-z0-9.+_-]{1,50}/[A-Za-z0-9.+*_-]{1,50}")
    }
}
