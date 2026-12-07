package com.markxailabs.markora.player

import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.markxailabs.markora.audio.OggDemux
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

/**
 * The file this player and the decode check read for [file] (02-12). A grouped Ogg file (Plaud's: Opus plus a
 * non-audio stream) is copied page for page to [out] with only its Opus stream ([OggDemux.opusOnly]): Android's
 * Ogg readers ignore the serial number and would feed the other stream to the Opus decoder. Any other file is
 * [file] itself, untouched. The original is never modified.
 */
internal fun decodableFile(file: File, out: File): File {
    out.parentFile?.mkdirs()
    val part = File(out.path + ".part")
    if (!OggDemux.opusOnly(file.toPath(), part.toPath())) return file
    if (!part.renameTo(out)) throw IOException("could not move the demuxed copy into place") // no-delete-allow: playback-copy-move
    return out
}

/**
 * The one owner of Android playback (D-20, T-10): an ExoPlayer inside a MediaSessionService, so a fold/unfold
 * (an Activity recreation) never stops audio. The UI never touches this player; [AndroidPlayer] reaches it
 * through a MediaController. The session exposes transport controls only (T-02-09-2).
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, playerExtractors()))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .build()
        session = MediaSession.Builder(this, player).build()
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
