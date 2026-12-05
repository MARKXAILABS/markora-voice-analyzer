package com.markxailabs.markora.desktop.drive

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.core.SystemClock
import com.markxailabs.markora.desktop.DriveBuildConfig
import com.markxailabs.markora.desktop.KeychainSecretStore
import com.markxailabs.markora.desktop.LoopbackAuthBrowser
import com.markxailabs.markora.drive.DriveAuthError
import com.markxailabs.markora.drive.DriveClient
import com.markxailabs.markora.drive.DriveError
import com.markxailabs.markora.drive.LoopbackDriveAuth
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.SecretKey
import kotlinx.coroutines.runBlocking
import java.awt.Desktop
import java.io.OutputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * The D-18 visibility spike (02-15 Task 3): an operator tool, run with the operator's own Google account through
 * `scripts/gw :desktopApp:driveSpike`. It decides what 02-17 builds:
 * - (a) does a file uploaded on drive.google.com into the app-created "<APP_NAME> Inbox" folder show up under drive.file?
 * - (b) only when (a) is NOT-VISIBLE: does picking an existing folder in the Picker expose its current AND future children?
 * - (c) is a file picked in the Picker downloadable with Drive's MD5 matching ours?
 * Prompts go to stderr. Stdout and `~/<APP_NAME>-private/phase2/drive-spike.txt` get ONLY the four result lines: no names,
 * ids or tokens. The downloaded bytes are hashed and discarded, never written to disk. The grant lives in the Keychain
 * service `com.markxailabs.markora.spike` (never the app's own) and is removed at exit. Any failure ends with exit 1 and
 * no result file, so a half-run can never be recorded as an outcome.
 */
private const val SPIKE_SERVICE = "com.markxailabs.markora.spike"
private val AUDIO_MIMES = listOf("audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/wav", "audio/x-wav", "audio/ogg", "audio/opus")

fun main() {
    exitProcess(runBlocking { runSpike() })
}

private fun say(text: String) = System.err.println(text)

private fun waitForEnter(prompt: String) {
    say(prompt)
    say("Press Enter here when done.")
    readlnOrNull()
}

private suspend fun runSpike(): Int {
    if (DriveBuildConfig.CLIENT_ID.isEmpty() || DriveBuildConfig.CLIENT_SECRET.isEmpty()) {
        say("No Drive client in this build. Put markora.drive.clientId and markora.drive.clientSecret in ~/.gradle/gradle.properties (C-14), then run again.")
        return 2
    }
    val store = KeychainSecretStore(SPIKE_SERVICE)
    val http = HttpClients.create()
    val auth = LoopbackDriveAuth(
        LoopbackAuthBrowser({ Desktop.getDesktop().browse(URI(it)) }),
        store, http, DriveBuildConfig.CLIENT_ID, DriveBuildConfig.CLIENT_SECRET, SystemClock,
    )
    val client = DriveClient(http, auth)
    val inboxName = "${AppConfig.APP_NAME} Inbox"
    val lines: List<String>? = try {
        say("Step (a), 1 of 3. Your browser opens Google sign-in. Sign in with your own account and allow the access it asks for.")
        auth.connect()
        val inbox = client.findOrCreateAppFolder(inboxName)
        waitForEnter("In drive.google.com, open My Drive → the folder \"$inboxName\" and upload ONE audio file into it (New → File upload). Wait until the upload finishes.")
        val a = if (client.listChildren(inbox.id).isNotEmpty()) "VISIBLE" else "NOT-VISIBLE"
        say("(a) done.")

        val b = if (a == "VISIBLE") {
            "UNTESTED"
        } else {
            say("Step (b), 2 of 3. First, in drive.google.com make (or choose) a folder that already holds an audio file you uploaded there.")
            say("Then the browser opens the Google Picker: pick THAT FOLDER (one folder).")
            val folder = auth.pick(allowMultiple = false, allowFolders = true, mimeTypes = emptyList()).singleOrNull()
                ?: throw DriveAuthError("pick-one-folder")
            val before = client.listChildren(folder)
            waitForEnter("Now upload ONE more audio file into that same folder on drive.google.com. Wait until the upload finishes.")
            val after = client.listChildren(folder)
            say("(b) done.")
            if (before.isNotEmpty() && after.size > before.size) "CHILDREN-VISIBLE" else "NOT-VISIBLE"
        }

        say("Step (c), 3 of 3. The browser opens the Google Picker: pick ONE audio file.")
        val fileId = auth.pick(allowMultiple = false, allowFolders = false, mimeTypes = AUDIO_MIMES).singleOrNull()
            ?: throw DriveAuthError("pick-one-file")
        val meta = client.getMeta(fileId)
        val c = try {
            val got = client.download(fileId, OutputStream.nullOutputStream())
            if (meta.md5Checksum != null && got.md5Hex.equals(meta.md5Checksum, ignoreCase = true)) "READABLE" else "NOT-READABLE"
        } catch (e: DriveError) {
            "NOT-READABLE"
        }
        say("(c) done.")

        val build = when {
            a == "VISIBLE" -> "INBOX"
            b == "CHILDREN-VISIBLE" -> "PICKED-FOLDER"
            else -> "FALLBACK"
        }
        listOf("SPIKE-D18 a: $a", "SPIKE-D18 b: $b", "SPIKE-D18 c: $c", "DRIVE-BUILD: $build")
    } catch (e: DriveAuthError) {
        say("Spike stopped: ${e.reason}. Nothing was recorded; run it again.")
        null
    } catch (e: DriveError) {
        say("Spike stopped: ${e.message}. Nothing was recorded; run it again.")
        null
    } catch (e: java.io.IOException) {
        say("Spike stopped: ${e::class.simpleName}. Nothing was recorded; run it again.")
        null
    } finally {
        // The spike's own grant only (its own Keychain service); the app's DRIVE_GRANT is never touched.
        runCatching { store.remove(SecretKey.DRIVE_GRANT) }
    }
    if (lines == null) return 1

    // C-01's private directory, outside the repo; the operator's Terminal and the agent shell share it ($TMPDIR differs).
    val out: Path = Path.of(System.getProperty("user.home"), "${AppConfig.APP_NAME}-private", "phase2", "drive-spike.txt")
    Files.createDirectories(out.parent)
    Files.writeString(out, lines.joinToString("\n", postfix = "\n"))
    lines.forEach(::println)
    say("Result written to ~/${AppConfig.APP_NAME}-private/phase2/drive-spike.txt. Reply \"spike done\".")
    return 0
}
