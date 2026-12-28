package com.markxailabs.markora.desktop.player

import com.markxailabs.markora.importer.AudioDecodeCheck
import com.markxailabs.markora.importer.DecodeCheckResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Paths

/**
 * The Mac import decode check (C-11, D-16, D-21, T-09): the same decoder choice as [DesktopPlayer] (OpusHead →
 * Concentus, everything else → AudioToolbox), routed by the sniffed [ext] because the staging file is named
 * `.part`. Decodes the first second, seeks to 50 % and decodes one buffer. Any `LinkageError` (no
 * AudioToolbox: a non-macOS JVM) is `Unplayable("decoder unavailable")`, never a crash. Never logs the path.
 */
class DesktopDecodeCheck : AudioDecodeCheck {
    override suspend fun check(path: String, ext: String): DecodeCheckResult = withContext(Dispatchers.IO) {
        try {
            openDecoder(Paths.get(path), ext).use { d ->
                if (d.totalFrames <= 0) return@use DecodeCheckResult.Unplayable("no audio")
                var frames = 0L
                while (frames < d.sampleRate) frames += (d.read() ?: break).size / d.channels
                if (frames == 0L) return@use DecodeCheckResult.Unplayable("no audio")
                d.seekToFrame(d.totalFrames / 2)
                if (d.read() == null) return@use DecodeCheckResult.Unplayable("seek failed")
                DecodeCheckResult.Playable(d.durationMs)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LinkageError) {
            DecodeCheckResult.Unplayable("decoder unavailable")
        } catch (e: Exception) { // DecodeException (OSStatus), IOException, malformed Ogg
            DecodeCheckResult.Unplayable("decode failed")
        }
    }
}
