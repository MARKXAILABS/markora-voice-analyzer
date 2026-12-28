package com.markxailabs.markora.desktop.player

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** ffmpeg/ffprobe as independent references for the player checks. Test-only since 02-05 (D-32): no shipping class shells out. */
object Tools {
    /** Runs a tool and returns its stdout bytes; stderr is folded into the failure message. */
    fun runBytes(vararg cmd: String): ByteArray {
        val p = try {
            ProcessBuilder(*cmd).redirectError(ProcessBuilder.Redirect.PIPE).start()
        } catch (e: IOException) {
            throw IllegalStateException("${cmd[0]} not found (install ffmpeg; CI installs it in 01-14)", e)
        }
        val err = StringBuilder()
        val errReader = Thread { err.append(p.errorStream.bufferedReader().readText()) }.apply { start() }
        val out = p.inputStream.readBytes()
        if (!p.waitFor(10, TimeUnit.MINUTES)) { p.destroyForcibly(); error("${cmd[0]} timed out") }
        errReader.join()
        check(p.exitValue() == 0) { "${cmd[0]} exited ${p.exitValue()}: ${err.toString().take(500)}" }
        return out
    }

    fun run(vararg cmd: String): String = String(runBytes(*cmd)).trim()

    fun ffprobeDuration(file: Path): Double =
        run("ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "default=nw=1:nk=1", file.toString()).toDouble()

    fun ffprobeInitialPadding(file: Path): Int =
        run("ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=initial_padding",
            "-of", "default=nw=1:nk=1", file.toString()).toInt()
}
