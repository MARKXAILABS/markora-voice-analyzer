package com.markxailabs.markora.desktop

import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AlertNotifier
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.auth.AuthBrowser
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
import java.net.URI
import java.nio.file.Path

/**
 * The Mac [PlatformServices] actual (C-02, D-12, D-26). [dataDir] is the one data root (ConsentMarker owns the
 * path). The store and the browser opener are parameters so tests inject a map-backed store and never reach the
 * Keychain; production uses the Keychain under [defaultService] and the system browser.
 */
class DesktopPlatform(
    override val dataDir: Path = ConsentMarker.dataDir(),
    override val secretStore: SecretStore = KeychainSecretStore(defaultService()),
    openUrl: (String) -> Unit = { Desktop.getDesktop().browse(URI(it)) },
) : PlatformServices {
    override val noBackupDir: Path = dataDir
    override val decodeCheck: AudioDecodeCheck = DesktopDecodeCheck()
    override val authBrowser: AuthBrowser = LoopbackAuthBrowser(openUrl)
    override val alertNotifier = MacAlertNotifier()
    override val isPackagedMac: Boolean = isPackaged()

    override fun newPlayer(): Player = DesktopPlayer()

    companion object {
        /** jpackage's launcher sets this property; `gradle run` and tests do not. */
        fun isPackaged(): Boolean = System.getProperty("jpackage.app-path") != null

        /** C-09: never derived from APP_NAME, so a rename keeps the user's secrets. */
        fun defaultService(): String = if (isPackaged()) "com.markxailabs.markora" else "com.markxailabs.markora.dev"
    }
}

/** The Mac's out-of-app alert channel: the tray reads [kinds] (UI-SPEC "Mac specifics"). */
class MacAlertNotifier : AlertNotifier {
    private val _kinds = MutableStateFlow<Set<AlertKind>>(emptySet())
    val kinds: StateFlow<Set<AlertKind>> = _kinds.asStateFlow()

    override fun notify(alert: AppAlert) = _kinds.update { it + alert.kind }

    override fun clear(kind: AlertKind) = _kinds.update { it - kind }
}
