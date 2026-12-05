package com.markxailabs.markora

import android.app.Activity
import android.app.Application
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.auth.CustomTabsAuthBrowser
import com.markxailabs.markora.drive.AndroidDriveAuth
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.importer.AndroidDecodeCheck
import com.markxailabs.markora.importer.AudioDecodeCheck
import com.markxailabs.markora.player.AndroidPlayer
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.secrets.KeystoreSecretStore
import com.markxailabs.markora.secrets.SecretStore
import java.nio.file.Path

/**
 * The Android [PlatformServices] actual (C-02, D-12, D-26): the vault and DB under `filesDir`, secrets in the
 * Keystore-backed file in `noBackupFilesDir`, playback through the media session service, sign-in in Custom Tabs
 * launched from [activityRef] (the activity the Application last saw come forward), Drive authorization through
 * Play services (no Google token stored by us).
 */
class AndroidPlatform(private val app: Application, activityRef: () -> Activity?) : PlatformServices {
    override val dataDir: Path = app.filesDir.toPath()
    override val noBackupDir: Path = app.noBackupFilesDir.toPath()
    override val secretStore: SecretStore = KeystoreSecretStore(app)
    override val decodeCheck: AudioDecodeCheck = AndroidDecodeCheck()
    override val authBrowser: AuthBrowser = CustomTabsAuthBrowser(activityRef)
    override val alertNotifier = AndroidAlertNotifier(app)
    override val isPackagedMac: Boolean = false

    /** D-19: Play services AuthorizationClient; Google's screens open from the foreground MainActivity. */
    override val driveAuth: DriveAuth = AndroidDriveAuth(app, activityRef)

    override fun newPlayer(): Player = AndroidPlayer(app)
}
