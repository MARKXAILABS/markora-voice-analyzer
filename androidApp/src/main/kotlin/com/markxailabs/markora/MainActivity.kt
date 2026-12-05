package com.markxailabs.markora

import android.Manifest
import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.auth.CustomTabsAuthBrowser
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConnectResult
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import kotlin.time.Duration.Companion.minutes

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
    private val app get() = application as MainApplication
    private var accepted by mutableStateOf(false)

    /** Set when this activity went to the background while a Custom Tabs sign-in was waiting for its redirect. */
    private var pausedWhileSigningIn = false

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Log.i(TAG, "NOTIFICATIONS granted=$granted")
    }
    private val imports: ImportViewModel by viewModels()
    private var status: String
        get() = imports.status
        set(v) { imports.status = v }

    /** A share that arrived before consent; nothing is read from it until onAccept (LEGAL-01). */
    private var pendingShare: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val marker = File(filesDir, "consent-v$CONSENT_VERSION")
        accepted = marker.exists() // decided before the first composition (C-03)
        // Only a fresh launch can carry an unhandled redirect; a recreated activity's intent was already handled.
        if (savedInstanceState == null && handleOAuthCallback(intent)) {
            if (!isTaskRoot) {
                // The redirect started a second copy above the sign-in tab: go back to the first one (CLEAR_TOP
                // closes the tab above it) and leave. That copy asks for notifications (EXTRA_AFTER_SIGN_IN).
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(EXTRA_AFTER_SIGN_IN, true),
                )
                finish()
                return
            }
            askForNotificationsOnceConnected()
        }
        enableEdgeToEdge()
        if (!accepted) Log.i(TAG, "CONSENT_SHOWN v$CONSENT_VERSION")

        // A recreation (fold/unfold, rotation) re-delivers the same intent: import it only once.
        // The ViewModel keeps the live status across a recreation; the saved copy only matters after
        // process death, when an import that was running can no longer finish.
        if (status.isEmpty()) {
            val saved = savedInstanceState?.getString(KEY_STATUS).orEmpty()
            status = if (saved == IMPORTING) "Import interrupted: share the file again." else saved
        }
        if (savedInstanceState?.getBoolean(KEY_HANDLED) != true) pendingShare = intent.takeIf(::isShare)
        if (accepted) {
            importPending()
            wake()
        }

        setContent {
            WindowFact()
            App(
                consentAccepted = accepted,
                onAccept = {
                    marker.createNewFile()
                    accepted = true
                    importPending()
                    wake()
                },
                // C-13: the graph is read only here, behind the consent gate (D-26).
                content = { app.graph.let { g -> AdaptiveShell(g.library, g.settings, newPlayer = g.platform::newPlayer) } },
            )
        }
    }

    private fun wake() {
        app.appScope.launch { app.graph.wake(WakeReason.APP_OPEN) }
    }

    override fun onPause() {
        super.onPause()
        pausedWhileSigningIn = CustomTabsAuthBrowser.isWaiting
    }

    override fun onResume() {
        super.onResume()
        // Back from the sign-in tab with no redirect (onNewIntent runs before onResume): end that sign-in now.
        if (pausedWhileSigningIn && CustomTabsAuthBrowser.abandon()) AppLog.event("auth.customtabs", "outcome" to "ABANDONED")
        pausedWhileSigningIn = false
    }

    /**
     * D-01 redirect `com.markxailabs.markora:/oauth/callback`. The path is checked here because a host-less
     * filter ignores path attributes; any app can fire the scheme, so PlaudOAuth checks `state` (single use,
     * 10 minutes, constant time) before anything else (T-02-12-1). A waiting sign-in gets the query; otherwise the
     * process died while the tab was in front and the stored pending entry completes it here. Returns true for
     * any redirect-shaped intent, handled or ignored.
     */
    private fun handleOAuthCallback(intent: Intent?): Boolean {
        val data = intent?.data ?: return false
        if (intent.action != Intent.ACTION_VIEW || data.scheme != CALLBACK_SCHEME || data.path != CALLBACK_PATH) return false
        if (!accepted) return true // no sign-in can be pending before consent; nothing is read
        val params = data.queryParameterNames.associateWith { data.getQueryParameter(it).orEmpty() }
        if (CustomTabsAuthBrowser.deliver(params)) {
            AppLog.event("auth.customtabs", "callback" to "DELIVERED")
        } else {
            AppLog.event("auth.customtabs", "callback" to "AFTER_PROCESS_DEATH")
            app.appScope.launch {
                val outcome = try {
                    when (val r = app.graph.plaudOAuth.handleCallback(params)) {
                        PlaudConnectResult.Connected -> "CONNECTED"
                        is PlaudConnectResult.Rejected -> r.reason.name
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "FAILED " + e::class.simpleName
                }
                AppLog.event("auth.customtabs", "connect" to outcome)
            }
        }
        return true
    }

    /** T-17: right after a successful connect, ask for POST_NOTIFICATIONS (Android 13+) when not granted. */
    private fun askForNotificationsOnceConnected() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        lifecycleScope.launch {
            withTimeoutOrNull(2.minutes) { app.graph.plaudAuth.state.first { it is PlaudAuthState.Connected } } ?: return@launch
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Neither is kept as the activity's intent, so a recreation never replays it.
        if (handleOAuthCallback(intent) || intent.getBooleanExtra(EXTRA_AFTER_SIGN_IN, false)) {
            askForNotificationsOnceConnected()
            return
        }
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
        const val CALLBACK_SCHEME = "com.markxailabs.markora"
        const val CALLBACK_PATH = "/oauth/callback"
        const val EXTRA_AFTER_SIGN_IN = "afterSignIn"

        // ponytail: an odd sender-supplied type is logged as "unknown" rather than escaped.
        val MIME = Regex("[A-Za-z0-9.+_-]{1,50}/[A-Za-z0-9.+*_-]{1,50}")
    }
}

/** M3 width classes: the same 600 dp line the shell splits into two panes at (D-25). */
internal fun windowClass(widthDp: Int): String = when {
    widthDp < 600 -> "compact"
    widthDp < 840 -> "medium"
    else -> "expanded"
}

/**
 * C-01 `FACT WINDOW cover|inner`: on create and on each configuration change (a fold or unfold reflows without a
 * recreate, D-25). A reported hinge means the inner (foldable) screen; none means the cover screen.
 */
@Composable
private fun WindowFact() {
    val config = LocalConfiguration.current
    val inner = currentWindowAdaptiveInfo().windowPosture.hingeList.isNotEmpty()
    LaunchedEffect(config.screenWidthDp, config.screenHeightDp, inner) {
        val w = config.screenWidthDp
        AppLog.fact(if (inner) "WINDOW inner" else "WINDOW cover", "widthDp=$w heightDp=${config.screenHeightDp} class=${windowClass(w)}")
    }
}
