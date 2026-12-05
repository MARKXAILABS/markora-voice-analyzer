package com.markxailabs.markora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

class ImportCopierTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun importDir() = File(tmp.root, "import")

    @Test fun copyOfAbcIsNamedByItsSha256() {
        val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" // pragma: allowlist secret (FIPS 180-2 published vector)
        val dir = importDir()
        val r = copyAndHash("abc".byteInputStream(), dir, "mp3")
        assertEquals(3L, r.bytes)
        assertEquals(abcSha, r.sha256)
        assertEquals(File(dir, "$abcSha.mp3"), r.file)
        assertEquals("abc", r.file.readText())
        assertEquals(listOf(r.file.name), dir.list()!!.toList()) // no temp file left behind
    }

    @Test fun identicalContentTwiceLeavesOneFile() {
        val dir = importDir()
        val a = copyAndHash("same bytes".byteInputStream(), dir, "opus")
        val b = copyAndHash("same bytes".byteInputStream(), dir, "opus")
        assertEquals(a.sha256, b.sha256)
        assertEquals(a.file, b.file)
        assertEquals(1, dir.list()!!.size)
    }

    @Test fun corruptExistingCopyIsReplaced() {
        val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" // pragma: allowlist secret (FIPS 180-2 published vector)
        for (stale in listOf("ab", "abd")) { // torn (short) and same-size wrong content
            val dir = File(tmp.newFolder(), "import").also { it.mkdirs() }
            File(dir, "$abcSha.mp3").writeText(stale)
            val r = copyAndHash("abc".byteInputStream(), dir, "mp3")
            assertEquals("abc", r.file.readText())
            assertEquals(listOf(r.file.name), dir.list()!!.toList())
        }
    }

    @Test fun safeExtLowercases() = assertEquals("mp3", safeExt("Meeting.MP3"))

    @Test fun safeExtKeepsShortExtension() = assertEquals("opus", safeExt("x.opus"))

    @Test fun safeExtRejectsTraversal() = assertEquals("bin", safeExt("../../etc"))

    @Test fun safeExtWithoutDotIsBin() = assertEquals("bin", safeExt("noext"))

    @Test fun safeExtRejectsSixPlusChars() = assertEquals("bin", safeExt("a.toolong"))

    @Test fun safeExtOfNullIsBin() = assertEquals("bin", safeExt(null))

    @Test fun safeExtOfTrailingDotIsBin() = assertEquals("bin", safeExt("name."))

    @Test fun onlyContentSchemeIsShareable() {
        assertTrue(isShareableScheme("content"))
        for (s in listOf("file", "FILE", "android.resource", "http", "CONTENT", "", null)) {
            assertFalse("scheme $s must be refused", isShareableScheme(s))
        }
    }

    @Test fun importStatusReportsSuccessAndFailure() = runBlocking {
        val log = mutableListOf<String>()
        val r = Imported(File("x"), 3, "ab")
        val ok = importStatus("audio/mpeg", { log += "I $it" }, { log += "W $it" }) { "n.mp3" to r }
        assertEquals("Imported n.mp3\n3 bytes\nSHA-256 ab", ok)
        val bad = importStatus("audio/mpeg", { log += "I $it" }, { log += "W $it" }) { throw java.io.IOException() }
        assertEquals("Import failed (IOException).", bad)
        assertEquals(listOf("I IMPORT_OK mime=audio/mpeg bytes=3 sha256=ab", "W IMPORT_FAIL IOException"), log)
    }

    @Test fun cancelledImportIsRethrownNotLoggedAsFailure() = runBlocking {
        val log = mutableListOf<String>()
        var result: String? = null
        val job = launch { result = importStatus("audio/mpeg", { log += it }, { log += it }) { awaitCancellation() } }
        yield()
        job.cancelAndJoin()
        assertEquals(emptyList<String>(), log) // no false IMPORT_FAIL
        assertEquals(null, result)
    }

    @Test fun copyRefusesUnsafeExtension() {
        val thrown = runCatching { copyAndHash("x".byteInputStream(), importDir(), "../x") }.exceptionOrNull()
        assertTrue("expected IllegalArgumentException, got $thrown", thrown is IllegalArgumentException)
    }
}
