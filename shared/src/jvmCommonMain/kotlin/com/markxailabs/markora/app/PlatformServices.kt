package com.markxailabs.markora.app

import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.importer.AudioDecodeCheck
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.secrets.SecretStore
import java.nio.file.Path

/**
 * What each host plugs into the shared graph (C-02, D-29): Android in 02-12, the Mac in 02-11, the JVM test
 * platform in tests. Engines (ExoPlayer, AudioToolbox, Keychain, Keystore) stay behind these members.
 */
interface PlatformServices {
    /** Android `filesDir`; Mac `~/Library/Application Support/com.markxailabs.markora` (D-12). */
    val dataDir: Path
    val noBackupDir: Path
    val secretStore: SecretStore
    fun newPlayer(): Player
    val decodeCheck: AudioDecodeCheck
    val authBrowser: AuthBrowser
    val alertNotifier: AlertNotifier

    /** False on Android. */
    val isPackagedMac: Boolean
}
