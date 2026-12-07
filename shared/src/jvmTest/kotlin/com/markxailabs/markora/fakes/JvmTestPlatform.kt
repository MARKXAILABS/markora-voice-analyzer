package com.markxailabs.markora.fakes

import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AlertNotifier
import com.markxailabs.markora.app.AppAlert
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.drive.DriveAuth
import com.markxailabs.markora.plaud.PlaudConstants
import com.markxailabs.markora.plaud.PlaudGrant
import com.markxailabs.markora.plaud.PlaudOAuth
import com.markxailabs.markora.player.Player
import com.markxailabs.markora.secrets.SecretKey
import androidx.window.core.layout.computeWindowSizeClass
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.createTempDirectory

/**
 * The JVM test host (C-15, 02-08): temp dirs, an in-memory SecretStore pre-seeded with a PLAUD_GRANT whose
 * access token is [FakePlaud]'s bearer, FakePlayer, FakeDecodeCheck, FakeAuthBrowser and a recording
 * AlertNotifier. Pass `grant = false` for a never-connected install.
 */
class JvmTestPlatform(
    net: FakeNet,
    bearer: String,
    nowMs: Long,
    grant: Boolean = true,
    override val driveAuth: DriveAuth? = null,
    /** What the host's folder chooser returns (the Mac's "Choose watched folder…"); null = no chooser. */
    chosenFolder: Path? = null,
) : PlatformServices {
    override val folderChooser: (() -> Path?)? = chosenFolder?.let { dir -> { dir } }
    override val dataDir: Path = createTempDirectory("markora-data")
    override val noBackupDir: Path = createTempDirectory("markora-nobackup")
    override val secretStore = InMemorySecretStore()
    override val decodeCheck = FakeDecodeCheck()
    override val authBrowser = FakeAuthBrowser { net.plaud.approve(it) }
    override val isPackagedMac = false

    val players = CopyOnWriteArrayList<FakePlayer>()
    override fun newPlayer(): Player = FakePlayer().also { players += it }

    /** "notify:KIND:count" / "clear:KIND", in order. */
    val alerts = CopyOnWriteArrayList<String>()
    override val alertNotifier = object : AlertNotifier {
        override fun notify(alert: AppAlert) {
            alerts += "notify:${alert.kind}:${alert.count}"
        }

        override fun clear(kind: AlertKind) {
            alerts += "clear:$kind"
        }
    }

    init {
        if (grant) {
            val g = PlaudGrant(
                clientId = "client-test",
                redirectUri = PlaudConstants.ANDROID_REDIRECT,
                accessToken = bearer,
                refreshToken = "rt_jvm_test_platform", // pragma: allowlist secret gitleaks:allow (synthetic)
                expiresAtMs = nowMs + 3_600_000,
                externalUserId = net.plaud.userId,
            )
            runBlocking { secretStore.put(SecretKey.PLAUD_GRANT, PlaudOAuth.json.encodeToString(PlaudGrant.serializer(), g)) }
        }
    }
}

/** An injected window (C-13): the shell's breakpoints read only this, so tests render any width. */
fun adaptiveInfo(widthDp: Int, heightDp: Int) = androidx.compose.material3.adaptive.WindowAdaptiveInfo(
    // The same V2 breakpoint set (600 / 840 / 1200 / 1600) AdaptiveShell's default currentWindowAdaptiveInfoV2() uses.
    androidx.window.core.layout.WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp.toFloat(), heightDp.toFloat()),
    androidx.compose.material3.adaptive.Posture(),
)
