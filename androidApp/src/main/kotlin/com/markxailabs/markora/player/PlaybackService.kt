package com.markxailabs.markora.player

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.markxailabs.markora.audio.OggDemux
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException

/**
 * The extractors the player reads containers with. The decode check falls back to the same set (02-12), so a
 * file it passes is a file this player can read.
 */
@OptIn(UnstableApi::class) // Mp3Extractor flags are Media3 "unstable" API; pinned to 1.11.1.
internal fun playerExtractors(): DefaultExtractorsFactory =
    // RESEARCH pitfall 11: without index seeking a VBR MP3 with no TOC seeks approximately.
    DefaultExtractorsFactory().setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING)

/** What [decodableFile]'s copy is called until it is whole; a copy that failed is left under this name. */
internal const val PART = ".part"

/**
 * The file this player and the decode check read for [file] (02-12). A grouped Ogg file (Plaud's: Opus plus a
 * non-audio stream) is copied page for page to [out] with only its Opus stream ([OggDemux.opusOnly]): Android's
 * Ogg readers ignore the serial number and would feed the other stream to the Opus decoder. Any other file is
 * [file] itself, untouched. The original is never modified.
 */
internal fun decodableFile(file: File, out: File): File {
    out.parentFile?.mkdirs()
    val part = File(out.path + PART)
    if (!OggDemux.opusOnly(file.toPath(), part.toPath())) return file
    if (!part.renameTo(out)) throw IOException("could not move the demuxed copy into place") // no-delete-allow: playback-copy-move
    return out
}

/** Every load in the process copies to the same file, whichever [AndroidPlayer] it came from. */
private val playbackCopyLock = Mutex()

/**
 * [decodableFile] for the player, one copy at a time: two at once would write the same `.part` file. Cancelling a
 * load interrupts its copy (which ends at its next read or write), so the next load does not wait for all of it.
 * A failed copy plays the original, whose error the player then reports.
 */
internal suspend fun playbackFile(file: File, out: File): File = playbackCopyLock.withLock {
    runInterruptible(Dispatchers.IO) { runCatching { decodableFile(file, out) }.getOrDefault(file) }
}

/**
 * Speech that gives way to other audio, and pauses when its headphones disconnect: a private meeting must not go on
 * aloud on the speaker (P1-WR-10). ExoPlayer leaves the second one off unless told.
 */
internal fun ExoPlayer.Builder.forRecordings(): ExoPlayer.Builder = setAudioAttributes(
    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
    /* handleAudioFocus = */ true,
).setHandleAudioBecomingNoisy(true)

/** The session command that switches skip silence, and the name of its one argument. */
internal const val SKIP_SILENCE = "skip_silence"
private const val ARG_ON = "on"

internal fun skipSilenceArgs(on: Boolean) = Bundle().apply { putBoolean(ARG_ON, on) }

/**
 * What a controller is offered beyond the usual transport controls (T-03-10-1): something for the app's own screen
 * only. [packageName] is what the controller claims; [nameVerified] says whether the system confirmed it.
 */
internal fun offeredCommands(packageName: String, nameVerified: Boolean, ownPackage: String): List<String> =
    if (nameVerified && packageName == ownPackage) listOf(SKIP_SILENCE) else emptyList()

/** The [SessionResult] code for a custom command, which is only carried out on RESULT_SUCCESS. Asks the same again. */
internal fun commandResult(packageName: String, nameVerified: Boolean, ownPackage: String, action: String): Int {
    val offered = offeredCommands(packageName, nameVerified, ownPackage)
    return when {
        offered.isEmpty() -> SessionResult.RESULT_ERROR_PERMISSION_DENIED
        action !in offered -> SessionResult.RESULT_ERROR_NOT_SUPPORTED
        else -> SessionResult.RESULT_SUCCESS
    }
}

/** Media3's default answers, plus the one command of [offeredCommands]. */
@OptIn(UnstableApi::class)
internal class SkipSilenceCallback(private val player: ExoPlayer, private val ownPackage: String) : MediaSession.Callback {
    override fun onConnectAsync(session: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<ConnectionResult> {
        val result = ConnectionResult.AcceptedResultBuilder(session, controller)
        val offered = offeredCommands(controller.packageName, controller.isPackageNameVerified, ownPackage)
        if (offered.isNotEmpty()) {
            val commands = ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            offered.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
            result.setAvailableSessionCommands(commands.build())
        }
        return Futures.immediateFuture(result.build())
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        val code = commandResult(controller.packageName, controller.isPackageNameVerified, ownPackage, customCommand.customAction)
        if (code == SessionResult.RESULT_SUCCESS) player.skipSilenceEnabled = args.getBoolean(ARG_ON)
        return Futures.immediateFuture(SessionResult(code))
    }
}

/** Media3's renderers with one change: the audio sink skips silence by the app's own rule ([SkipSilenceChain], D-18). */
@OptIn(UnstableApi::class)
private class SkipSilenceRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParameters: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParameters)
            .setAudioProcessorChain(SkipSilenceChain())
            .build()
}

/**
 * The one owner of Android playback (D-20, T-10): an ExoPlayer inside a MediaSessionService, so a fold/unfold
 * (an Activity recreation) never stops audio. The UI never touches this player; [AndroidPlayer] reaches it
 * through a MediaController. The session exposes transport controls only (T-02-09-2), and to the app's own screen one
 * command more: skip silence (T-03-10-1).
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this, SkipSilenceRenderers(this))
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, playerExtractors()))
            .forRecordings()
            .build()
        session = MediaSession.Builder(this, player).setCallback(SkipSilenceCallback(player, packageName)).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
