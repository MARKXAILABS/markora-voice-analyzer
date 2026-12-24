package com.markxailabs.markora.desktop

import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AlertNotifier
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.drive.DriveAuthError
import com.markxailabs.markora.drive.DriveAuthState
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.desktop.player.DesktopDecodeCheck
import com.markxailabs.markora.desktop.player.DesktopPlayer
import com.markxailabs.markora.importer.AudioDecodeCheck
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.secrets.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.TimeUnit

/**
 * The Mac [PlatformServices] actual (C-02, D-12, D-26). [dataDir] is the one data root (ConsentMarker owns the
 * path). The store and the browser opener are parameters so tests inject a map-backed store and never reach the
 * Keychain; production uses the Keychain under [defaultService] and Chrome first, else the system browser ([openInChromeFirst]). Drive (D-19, C-14): the
 * "Desktop app" OAuth client baked in at build time ([DriveBuildConfig], generated under build/, never committed);
 * an empty id means this build has no Drive and the row reads "Drive not configured for this build".
 */
class DesktopPlatform(
    override val dataDir: Path = ConsentMarker.dataDir(),
    override val secretStore: SecretStore = KeychainSecretStore(defaultService()),
    openUrl: (String) -> Unit = { openInChromeFirst(it) },
    driveClientId: String = DriveBuildConfig.CLIENT_ID,
    driveClientSecret: String = DriveBuildConfig.CLIENT_SECRET,
) : PlatformServices {
    override val noBackupDir: Path = dataDir
    override val decodeCheck: AudioDecodeCheck = DesktopDecodeCheck()
    override val authBrowser: AuthBrowser = LoopbackAuthBrowser(openUrl)
    override val alertNotifier = MacAlertNotifier()
    override val isPackagedMac: Boolean = isPackaged()
    override val isMac: Boolean = true
    override val driveAuth: DriveAuth = if (driveClientId.isEmpty()) {
        NotConfiguredDriveAuth
    } else {
        LoopbackDriveAuth(authBrowser, secretStore, HttpClients.create(), driveClientId, driveClientSecret, SystemClock)
    }

    override fun newPlayer(): Player = DesktopPlayer()

    /** "Choose watched folder…" (DRIVE-BUILD: FALLBACK): the native macOS dialog in folder mode; modal, on the UI thread. */
    override val folderChooser: (() -> Path?) = ::chooseFolder

    private fun chooseFolder(): Path? {
        System.setProperty(FOLDER_DIALOG, "true")
        try {
            val dialog = FileDialog(null as Frame?, "Choose watched folder…", FileDialog.LOAD)
            dialog.isVisible = true // returns once the user picks or cancels
            val name = dialog.file ?: return null
            return Paths.get(dialog.directory ?: return null, name)
        } finally {
            System.setProperty(FOLDER_DIALOG, "false") // File › Import… keeps picking files
        }
    }

    companion object {
        /** Apple's AWT switch that turns FileDialog into a folder picker (read when the dialog opens). */
        private const val FOLDER_DIALOG = "apple.awt.fileDialogForDirectories"

        /** jpackage's launcher sets this property; `gradle run` and tests do not. */
        fun isPackaged(): Boolean = System.getProperty("jpackage.app-path") != null

        /** C-09: never derived from APP_NAME, so a rename keeps the user's secrets. */
        fun defaultService(): String = if (isPackaged()) "com.markxailabs.markora" else "com.markxailabs.markora.dev"
    }
}

private const val CHROME_APP = "Google Chrome"

/** The longest a hung `open` may hold an auth flow before it is killed and the default browser opens. */
internal const val OPEN_TIMEOUT_MS = 10_000L

/** True when a `Google Chrome.app` bundle sits in any of [roots] (no process, so it cannot hang). */
internal fun chromeAppInstalled(
    roots: List<Path> = listOf(Paths.get("/Applications"), Paths.get(System.getProperty("user.home"), "Applications")),
): Boolean = roots.any { Files.isDirectory(it.resolve("$CHROME_APP.app")) }

/** Runs [argv] (no shell), discards its output, and returns the exit code, or -1 after killing it at [timeoutMs]. */
internal fun runBounded(argv: List<String>, timeoutMs: Long = OPEN_TIMEOUT_MS): Int {
    val p = ProcessBuilder(argv).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    if (p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) return p.exitValue()
    p.destroyForcibly()
    return -1
}

// ponytail: Chrome first (operator, 2026-12-07, WINDOWS #43), looked up in /Applications and ~/Applications only; a user-facing browser setting is a public-launch item.
internal fun openInChromeFirst(
    url: String,
    chromeInstalled: () -> Boolean = { chromeAppInstalled() },
    run: (List<String>) -> Int = { runBounded(it) },
    fallback: (String) -> Unit = { Desktop.getDesktop().browse(URI(it)) },
) {
    val chrome = try {
        chromeInstalled() && run(listOf("open", "-a", CHROME_APP, url)) == 0
    } catch (_: Exception) {
        false
    }
    if (!chrome) fallback(url)
    // C-08: one fixed word; never the URL (OAuth state, PKCE challenge), argv or an exception message.
    AppLog.event("auth.browser", "opened" to if (chrome) "chrome" else "default")
}

/** A build without a Drive client id (C-14): the state says so and every act refuses with a fixed word. */
internal object NotConfiguredDriveAuth : DriveAuth {
    override val state: StateFlow<DriveAuthState> = MutableStateFlow(DriveAuthState.NotConfigured)
    override suspend fun connect() = throw DriveAuthError("not-configured")
    override suspend fun bearer(): String = throw DriveAuthError("not-configured")
    override suspend fun disconnect() = Unit
    override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>): List<String> =
        throw DriveAuthError("not-configured")
}

/** The Mac's out-of-app alert channel: the tray reads [kinds] (UI-SPEC "Mac specifics"). */
class MacAlertNotifier : AlertNotifier {
    private val _kinds = MutableStateFlow<Set<AlertKind>>(emptySet())
    val kinds: StateFlow<Set<AlertKind>> = _kinds.asStateFlow()

    override fun notify(alert: AppAlert) = _kinds.update { it + alert.kind }

    override fun clear(kind: AlertKind) = _kinds.update { it - kind }
}
