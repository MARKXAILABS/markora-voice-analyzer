package com.markxailabs.markora

import android.Manifest
import android.content.res.Configuration
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.util.Consumer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowMetricsCalculator
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.auth.CustomTabsAuthBrowser
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.drive.AndroidDriveAuth
import com.markxailabs.markora.drive.DriveResolutionHost
import com.markxailabs.markora.importer.AndroidImport
import com.markxailabs.markora.importer.Capped
import com.markxailabs.markora.importer.RefuseReason
import com.markxailabs.markora.plaud.PlaudAuthState
import com.markxailabs.markora.plaud.PlaudConnectResult
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.ui.shell.AdaptiveShell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes

private const val TAG = "markora"

class MainActivity : ComponentActivity(), DriveResolutionHost {
    private val app get() = application as MainApplication
    private var accepted by mutableStateOf(false)

    /** Set when this activity went to the background while a Custom Tabs sign-in was waiting for its redirect. */
    private var pausedWhileSigningIn = false

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Log.i(TAG, "NOTIFICATIONS granted=$granted")
    }

    /**
     * The toolbar Import button (C-13): the SAF picker, several files, audio only. It lists the Google Drive documents
     * provider with no OAuth (D-18 fallback leg). The grants are transient, so the picked files are opened at once.
     */
    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importUris(AndroidImport.cap(uris))
    }

    /**
     * Google's consent / Picker screen for a Drive authorization (D-19, C-14). Registered here so a recreated
     * activity still receives the reply; it goes straight back to the waiting [AndroidDriveAuth] call. With none
     * waiting (the process died behind the screen) the files picked there are imported from here (P1-WR-08).
     */
    private val driveResolution = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        driveScreenOpen = false
        if (AndroidDriveAuth.deliver(result)) return@registerForActivityResult
        AppLog.event("drive.auth", "resolution" to "NOT_WAITING")
        val data = result.data
        if (!accepted || data == null) return@registerForActivityResult // the graph is never built before consent (D-26)
        app.appScope.launch {
            val auth = app.graph.platform.driveAuth as? AndroidDriveAuth
            app.graph.driveInbox?.let { auth?.importLate(data, it) }
        }
    }

    /** Google's screen is open above this activity, or was when it was recreated. */
    private var driveScreenOpen = false

    override fun launchDriveResolution(request: IntentSenderRequest) {
        driveResolution.launch(request)
        driveScreenOpen = true
    }

    /** Swiped away from Recents with Google's screen open: no result will come, though playback may keep the process. */
    override fun onDestroy() {
        if (isFinishing && driveScreenOpen && AndroidDriveAuth.abandon()) AppLog.event("drive.auth", "resolution" to "ABANDONED")
        super.onDestroy()
    }

    private val heldShare = HeldShare<Intent>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        driveScreenOpen = savedInstanceState?.getBoolean(KEY_DRIVE_SCREEN) == true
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

        // A recreation re-delivers the same intent: import it only once. The import itself runs in the app scope,
        // so a recreation never cuts it short; its result is the library's import snackbar (02-08).
        if (savedInstanceState?.getBoolean(KEY_HANDLED) != true) intent.takeIf(::isShare)?.let(heldShare::hold)
        if (accepted) {
            importPending()
            wake()
        }

        setContent {
            WindowFact(this)
            App(
                consentAccepted = accepted,
                onAccept = {
                    marker.createNewFile()
                    accepted = true
                    importPending()
                    wake()
                },
                // C-13: the graph is read only here, behind the consent gate (D-26).
                content = {
                    app.graph.let { g ->
                        AdaptiveShell(g.library, g.settings, newPlayer = g.platform::newPlayer, onImportRequest = { pickFiles.launch(PICK_TYPES) })
                    }
                },
            )
        }
    }

    private fun wake() {
        app.appScope.launch { app.graph.wake(WakeReason.APP_OPEN) }
    }

    /**
     * Every return to the screen, also to an app that was never closed (D-01). `super` first: it tells the gate that the app is on
     * the screen. At a cold start [wake] may have asked the gate before that, and this asks it again.
     */
    override fun onStart() {
        super.onStart()
        if (accepted) app.appScope.launch { app.graph.backOnScreen() }
    }

    override fun onPause() {
        super.onPause()
        pausedWhileSigningIn = CustomTabsAuthBrowser.isWaiting
        saveDraftOnPause(accepted, app.appScope) { app.graph.transcript.flushDraft() } // not onStop: the process may end before it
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
        when (redirectOf(intent.action, data.scheme, data.path, accepted)) {
            Redirect.NOT_OURS -> return false
            Redirect.BEFORE_CONSENT -> return true
            Redirect.SIGN_IN -> Unit
        }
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
        val granted = { checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
        if (!mayAskForNotifications(accepted, Build.VERSION.SDK_INT, granted)) return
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
        heldShare.hold(intent)
        importPending()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_HANDLED, heldShare.isEmpty)
        outState.putBoolean(KEY_DRIVE_SCREEN, driveScreenOpen)
    }

    private fun isShare(intent: Intent) = intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE

    /** One shared file or several (D-17) → the shared importer; nothing happens before consent ([HeldShare]). */
    private fun importPending() {
        val share = heldShare.take(accepted) ?: return
        val multiple = share.action == Intent.ACTION_SEND_MULTIPLE
        importUris(AndroidImport.streamUris(share.action, if (multiple) null else share.stream(), if (multiple) share.streams() else null))
    }

    /**
     * Off the main thread (the provider queries), in the app scope: leaving the screen never cuts a copy short, and
     * every file is opened first, while the grant is live (C-11, P1-WR-05). Files past the batch cap are refused,
     * not dropped (T-02-14-3); refusals and results come back as one import snackbar.
     */
    private fun importUris(uris: Capped<Uri>) {
        val ctx = applicationContext
        app.appScope.launch(Dispatchers.IO) {
            val (sources, refused) = AndroidImport.sourcesFor(ctx, uris.kept)
            app.graph.library.import(sources, refused + List(uris.overflow) { RefuseReason.TOO_LARGE })
        }
    }

    // A sender can put anything under EXTRA_STREAM: a wrong type reads as no stream, never a crash.
    private fun Intent.stream(): Uri? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        }
    }.getOrNull()

    private fun Intent.streams(): List<Uri?>? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
        }
    }.getOrNull()

    private companion object {
        const val KEY_HANDLED = "shareHandled"
        const val KEY_DRIVE_SCREEN = "driveScreenOpen"
        const val EXTRA_AFTER_SIGN_IN = "afterSignIn"

        /** The same types the share filters take (AndroidManifest.xml); the importer sniffs the bytes anyway (D-16). */
        val PICK_TYPES = arrayOf("audio/*", "application/ogg")
    }
}

/**
 * Leaving the app is leaving the line (D-16): an open correction is stored in the app's [scope], which outlives the activity.
 * Before consent [flush], and the graph it would build, is never touched (D-26).
 */
internal fun saveDraftOnPause(accepted: Boolean, scope: CoroutineScope, flush: suspend () -> Unit) {
    if (accepted) scope.launch { flush() }
}

/** A share waits here until consent, and is taken once; nothing is read from it before (LEGAL-01, D-17). */
internal class HeldShare<T : Any> {
    private var held: T? = null
    val isEmpty: Boolean get() = held == null

    /** A newer share replaces one still waiting. */
    fun hold(share: T) {
        held = share
    }

    fun take(accepted: Boolean): T? = if (accepted) held.also { held = null } else null
}

/** What an incoming intent is to the Plaud sign-in (T-02-12-1). */
internal enum class Redirect {
    NOT_OURS,

    /** Redirect-shaped, but no sign-in can be pending before consent: nothing is read from it (LEGAL-01). */
    BEFORE_CONSENT,

    /** For the waiting sign-in, or, after a process death, the stored pending one. `state` is checked there. */
    SIGN_IN,
}

/** Every part must match exactly: a host-less filter ignores path attributes, and any app can send the scheme. */
internal fun redirectOf(action: String?, scheme: String?, path: String?, accepted: Boolean): Redirect = when {
    action != Intent.ACTION_VIEW || "$scheme:$path" != PlaudConstants.ANDROID_REDIRECT -> Redirect.NOT_OURS
    !accepted -> Redirect.BEFORE_CONSENT
    else -> Redirect.SIGN_IN
}

/**
 * Whether a redirect may start the notification prompt, which waits on the graph's Plaud state. Any app or web page
 * can send that redirect, so before consent the answer is no: the graph is not built yet (D-26, LEGAL-01).
 */
internal fun mayAskForNotifications(accepted: Boolean, sdk: Int, granted: () -> Boolean): Boolean =
    accepted && sdk >= Build.VERSION_CODES.TIRAMISU && !granted()

/** M3 width classes: the same 600 dp line the shell splits into two panes at (D-25). */
internal fun windowClass(widthDp: Int): String = when {
    widthDp < 600 -> "compact"
    widthDp < 840 -> "medium"
    else -> "expanded"
}

/**
 * C-01 `FACT WINDOW cover|inner`, on create and on each fold or unfold (which reflows without a recreate, D-25). A
 * folding feature in WindowManager's layout report means the inner screen; none means the cover screen. The size
 * is the window's metrics in dp, what the shell's width class is computed from, read on create and on each
 * configuration change. [WindowFactPairing] logs a report only with the resize that belongs to it (02-12: the
 * report leads the resize, which logged `inner 360x840` and `cover 752x835` on the Fold).
 */
@Composable
private fun WindowFact(activity: ComponentActivity) {
    LaunchedEffect(activity) {
        val pairing = WindowFactPairing { label, w, h -> AppLog.fact("WINDOW $label", "widthDp=$w heightDp=$h class=${windowClass(w)}") }
        fun measure() {
            val bounds = WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(activity).bounds
            val density = activity.resources.displayMetrics.density
            pairing.size((bounds.width() / density).roundToInt(), (bounds.height() / density).roundToInt())
        }
        val onConfig = Consumer<Configuration> { measure() }
        measure()
        activity.addOnConfigurationChangedListener(onConfig)
        try {
            WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { layout ->
                pairing.report(inner = layout.displayFeatures.any { it is FoldingFeature })
            }
        } finally {
            activity.removeOnConfigurationChangedListener(onConfig)
        }
    }
}
