package com.markxailabs.markora.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** P1-WR-02: every Plaud recording is demuxed to one shared file, so two quick loads must not write it together. */
class PlaybackCopyTest {
    @get:Rule val tmp = TemporaryFolder()

    /** One Ogg page (the demuxer reads no CRC): [body] at most 255 bytes. */
    private fun page(serial: Int, bos: Boolean, body: ByteArray): ByteArray {
        val h = ByteArray(28)
        "OggS".toByteArray().copyInto(h)
        h[5] = if (bos) 2 else 0
        h[14] = serial.toByte()
        h[26] = 1
        h[27] = body.size.toByte()
        return h + body
    }

    /** A Plaud-shaped file whose Opus pages are all filled with [mark], and the demuxed copy it should give. */
    private fun recording(name: String, mark: Byte, pages: Int): Pair<File, ByteArray> {
        val head = page(1, true, "OpusHead".toByteArray())
        val data = page(1, false, ByteArray(250) { mark })
        val file = tmp.newFile(name)
        file.outputStream().buffered().use { o ->
            o.write(page(2, true, "PLAUD.AI".toByteArray()))
            o.write(head)
            repeat(pages) { o.write(data) }
        }
        return file to head + ByteArray(data.size * pages) { data[it % data.size] }
    }

    @Test
    fun aSecondLoadWhileTheFirstIsCopyingGetsItsOwnAudio() = runBlocking {
        val (a, _) = recording("a.ogg", 0x0a, pages = 200_000) // about 55 MB: still copying when the second tap comes
        val (b, wantB) = recording("b.ogg", 0x0b, pages = 20)
        val out = File(tmp.root, "playback/current.ogg")
        val first = async(Dispatchers.IO) { playbackFile(a, out) }
        while (File(out.path + ".part").length() == 0L) yield()

        val second = async(Dispatchers.IO) { playbackFile(b, out) }
        first.cancelAndJoin() // LibraryController.play cancels the previous load
        val got = second.await()

        assertEquals("the second recording plays from its own copy", out, got)
        assertTrue("the copy is ${got.length()} bytes, want ${wantB.size}", got.length() == wantB.size.toLong())
        assertArrayEquals(wantB, got.readBytes())
    }
}
