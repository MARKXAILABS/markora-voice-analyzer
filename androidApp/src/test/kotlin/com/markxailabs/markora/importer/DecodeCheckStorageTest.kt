package com.markxailabs.markora.importer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * P1-WR-09: a temp copy the phone has no room for is a storage failure, never "The file is damaged", and nothing of it
 * stays behind. The importer reads an IOException from the check as TOO_LARGE ("Not enough storage").
 */
class DecodeCheckStorageTest {
    @get:Rule val tmp = TemporaryFolder()

    /** One Ogg page (the demuxer reads no CRC): [body] at most 255 bytes. */
    private fun page(serial: Int, bos: Boolean, body: String): ByteArray {
        val h = ByteArray(28)
        "OggS".toByteArray().copyInto(h)
        h[5] = if (bos) 2 else 0
        h[14] = serial.toByte()
        h[26] = 1
        h[27] = body.length.toByte()
        return h + body.toByteArray()
    }

    /** Plaud's layout: the check has to write a demuxed copy before it can decode anything. */
    private fun plaudShaped(): File = tmp.newFile("staged.part").apply {
        writeBytes(page(2, true, "PLAUD.AI") + page(1, true, "OpusHead") + page(1, false, "audio"))
    }

    @Test
    fun aCopyThatCannotBeWrittenIsNotADamagedFile() {
        val file = plaudShaped()
        val before = System.getProperty("java.io.tmpdir")
        System.setProperty("java.io.tmpdir", File(file, "cache").path) // below a regular file: every write there fails
        try {
            assertThrows(IOException::class.java) { runBlocking { AndroidDecodeCheck().check(file.path, "ogg") } }
        } finally {
            System.setProperty("java.io.tmpdir", before)
        }
    }

    @Test
    fun aFailedCopyLeavesNoPartialBehind() {
        val copy = File(tmp.newFolder("cache"), "decodecheck-1.ogg")
        File(copy, "in-the-way").mkdirs() // the copy is written in full, then cannot take its name
        assertThrows(IOException::class.java) { withDecodable(plaudShaped(), copy) { throw AssertionError("nothing to read") } }
        assertEquals(listOf(copy.name), copy.parentFile!!.list()!!.toList())
    }

    @Test
    fun theOriginalStaysAndTheCopyGoesAfterADecode() {
        val file = plaudShaped()
        val copy = File(tmp.newFolder("cache"), "decodecheck-2.ogg")
        withDecodable(file, copy) { read ->
            assertEquals(copy, read)
            assertTrue(read.isFile)
            DecodeCheckResult.Playable(null)
        }
        assertEquals(emptyList<String>(), copy.parentFile!!.list()!!.toList())
        assertTrue(file.isFile)
    }

    /** A file that needs no copy is read where it is, and is never what the clean-up removes. */
    @Test
    fun aFileReadInPlaceIsNeverRemoved() {
        val file = tmp.newFile("staged-mp3.part").apply { writeText("not a grouped Ogg") }
        withDecodable(file, File(tmp.newFolder("cache"), "decodecheck-3.ogg")) { read ->
            assertEquals(file, read)
            DecodeCheckResult.Unplayable("decode failed")
        }
        assertTrue(file.isFile)
    }
}
