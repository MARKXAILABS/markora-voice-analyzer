package com.markxailabs.markora.desktop

import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DropImportTest {
    private val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" // pragma: allowlist secret (FIPS 180-2 published vector)

    @Test
    fun dropUriDecodesToPath() = assertEquals(Paths.get("/tmp/a b.mp3"), pathFromDropUri("file:/tmp/a%20b.mp3"))

    @Test
    fun nonFileDropUriIsRejected() {
        assertFailsWith<IllegalArgumentException> { pathFromDropUri("https://example.com/a.mp3") }
    }

    @Test
    fun importAbcIsNamedByItsSha256() {
        val root = Files.createTempDirectory("drop-test")
        val src = root.resolve("X.MP3").also { it.writeText("abc") }
        val dir = root.resolve("import")
        val r = importFile(src, dir)
        assertEquals(dir.resolve("$abcSha.mp3"), r.file)
        assertEquals(3L, r.bytes)
        assertEquals(abcSha, r.sha256)
        assertEquals("abc", r.file.readText())
        assertEquals(listOf(r.file), dir.listDirectoryEntries()) // no temp file left behind
    }

    @Test
    fun sameContentTwiceLeavesOneFile() {
        val root = Files.createTempDirectory("drop-test")
        val a = root.resolve("a.opus").also { it.writeText("same bytes") }
        val b = root.resolve("b.opus").also { it.writeText("same bytes") }
        val dir = root.resolve("import")
        assertEquals(importFile(a, dir).file, importFile(b, dir).file)
        assertEquals(1, dir.listDirectoryEntries().size)
    }

    @Test
    fun corruptExistingCopyIsReplaced() {
        for (stale in listOf("ab", "abd")) { // torn (short) and same-size wrong content
            val root = Files.createTempDirectory("drop-test")
            val src = root.resolve("x.mp3").also { it.writeText("abc") }
            val dir = Files.createDirectories(root.resolve("import"))
            dir.resolve("$abcSha.mp3").writeText(stale)
            val r = importFile(src, dir)
            assertEquals("abc", r.file.readText())
            assertEquals(listOf(r.file), dir.listDirectoryEntries())
        }
    }

    // safeExt rules identical to 01-06's ImportCopier
    @Test fun safeExtLowercases() = assertEquals("mp3", safeExt("Meeting.MP3"))

    @Test fun safeExtKeepsShortExtension() = assertEquals("opus", safeExt("x.opus"))

    @Test fun safeExtRejectsTraversal() = assertEquals("bin", safeExt("../../etc"))

    @Test fun safeExtWithoutDotIsBin() = assertEquals("bin", safeExt("noext"))

    @Test fun safeExtRejectsSixPlusChars() = assertEquals("bin", safeExt("a.toolong"))

    @Test fun safeExtOfNullIsBin() = assertEquals("bin", safeExt(null))

    @Test fun safeExtOfTrailingDotIsBin() = assertEquals("bin", safeExt("name."))
}
