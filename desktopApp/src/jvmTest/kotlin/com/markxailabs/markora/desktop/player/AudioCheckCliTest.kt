package com.markxailabs.markora.desktop.player

import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** P2-WR-06 / T-12: the audioCheck CLI in its own JVM (it exits the process) never prints the path it was given. */
class AudioCheckCliTest {
    private val dir = Files.createTempDirectory("audiocheck").also { it.toFile().deleteOnExit() }

    /** Exit code and everything printed (stdout, then stderr). */
    private fun run(name: String): Pair<Int, String> {
        val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString()
        val p = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
            "com.markxailabs.markora.desktop.player.AudioCheckKt", dir.resolve(name).toString())
            .redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to out
    }

    @Test
    fun aMissingOggPrintsItsLineAndNoPath() {
        val (code, out) = run("Call with Example Person.ogg")
        assertFalse("Example Person" in out || dir.toString() in out, "the output names the file")
        assertTrue(out.lines().any { it.startsWith("AUDIOCHECK ext=ogg path=n/a ") && it.endsWith("ok=false") }, "no AUDIOCHECK line")
        assertEquals(1, code)
    }

    @Test
    fun aNameWithADotIsNotAnExtension() {
        val (_, out) = run("Call with Dr. Example Person")
        assertFalse("example person" in out.lowercase(), "the output names the file")
        assertTrue(out.lines().any { it.startsWith("AUDIOCHECK ext=other ") }, "no AUDIOCHECK line")
    }
}
