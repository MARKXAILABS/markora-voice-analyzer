package com.markxailabs.markora.desktop.transcribe

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.desktop.DesktopPlatform
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.transcribe.gzip
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The app's answers, where the Phase 1 harness looks for its own (D-21). The frozen folder of Phase 1 is never written to. */
class HarnessFilesTest {
    private val dir = Files.createTempDirectory("harness-files").toRealPath()
    private val frozen = folder("frozen")

    /** A golden folder with two clips, whose sound is made up. */
    private fun folder(name: String): Path {
        val folder = Files.createDirectories(dir.resolve(name))
        Files.createDirectories(folder.resolve("audio"))
        Files.createDirectories(folder.resolve("cache"))
        for (clip in listOf("X-1", "X-2")) Files.writeString(folder.resolve("audio/$clip.wav"), "sound of $clip")
        Files.writeString(
            folder.resolve("golden.json"),
            """{"basis":"made up","clips":[{"id":"X-1","file":"audio/X-1.wav","speakers":2},{"id":"X-2","file":"audio/X-2.wav","source":{"a":[1.5,null]}}],"long":{"file":"audio/L.wav"}}""",
        )
        return folder
    }

    private fun sha256(file: Path) = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)).joinToString("") { "%02x".format(it) }

    private fun everything(folder: Path) = Files.walk(folder).use { all -> all.sorted().map { "$it ${if (Files.isRegularFile(it)) sha256(it) else ""}" }.toList() }

    @Test
    fun cacheNameMatchesHarness() {
        val copy = folder("copy")
        val files = HarnessFiles(copy, frozen)
        assertEquals(listOf("X-1.wav", "X-2.wav"), files.clips.map { it.fileName.toString() }, "the clips that are scored, not the long file")
        val answer = ByteArray(5_000) { (it * 7).toByte() } // not even text: nobody may read it on the way
        assertFalse(files.has(files.clips[0]))
        files.write(files.clips[0], answer)
        val written = copy.resolve("cache").resolve(sha256(files.clips[0])).resolve("C2-aead370e403f.json")
        assertContentEquals(answer, Files.readAllBytes(written))
        assertTrue(files.has(files.clips[0]) && !files.has(files.clips[1]))

        files.write(files.clips[0], answer) // a run that was started again
        assertFailsWith<FileAlreadyExistsException>("never over another answer") { files.write(files.clips[0], ByteArray(3)) }
        assertContentEquals(answer, Files.readAllBytes(written))
    }

    @Test
    fun refusesTheFrozenFolder() {
        val before = everything(frozen)
        val link = Files.createSymbolicLink(dir.resolve("link"), frozen)
        val inside = folder("frozen/inside")
        val cacheOnly = folder("cache-only").also { Files.delete(it.resolve("cache")) }
        Files.createSymbolicLink(cacheOnly.resolve("cache"), frozen.resolve("cache"))
        val oneClip = folder("one-clip")
        val sha = sha256(oneClip.resolve("audio/X-1.wav"))
        Files.createSymbolicLink(oneClip.resolve("cache").resolve(sha), Files.createDirectories(dir.resolve("elsewhere")))
        for (target in listOf(frozen, frozen.resolve("../frozen"), link, inside, dir, cacheOnly)) {
            assertFailsWith<IllegalArgumentException>(dir.relativize(target).toString()) { HarnessFiles(target, frozen) }
        }
        val files = HarnessFiles(oneClip, frozen)
        assertFailsWith<IllegalArgumentException> { files.write(files.clips[0], ByteArray(3)) }
        assertTrue(Files.list(dir.resolve("elsewhere")).use { it.findAny().isEmpty })
        assertEquals(before, everything(frozen).filterNot { "/inside" in it })

        // The folder that nobody has to name.
        val original = Paths.get(System.getProperty("user.home"), "${AppConfig.APP_NAME}Golden")
        assertEquals(original, FROZEN_GOLDEN)
        assertFailsWith<IllegalArgumentException> { HarnessFiles(original) }
    }

    /** `golden.json` names the files. One that lies outside the copy is not one of its clips. */
    @Test
    fun aClipLiesInTheCopy() {
        Files.writeString(dir.resolve("private.wav"), "somebody else's")
        for (file in listOf("../private.wav", dir.resolve("private.wav").toString())) {
            val copy = folder("names").also { Files.writeString(it.resolve("golden.json"), """{"clips":[{"id":"X-1","file":"$file"}]}""") }
            assertFailsWith<IllegalArgumentException>(file) { HarnessFiles(copy, frozen) }
        }
        val copy = folder("names").also { Files.writeString(it.resolve("golden.json"), """{"clips":[{"id":"X-1","file":"audio/none.wav"}]}""") }
        assertFailsWith<IOException> { HarnessFiles(copy, frozen) }
    }

    /** From the row of the request into the copy, byte for byte. */
    @Test
    fun theStoredAnswerIsTheOneWritten() {
        val run = dir.resolve("run")
        val answers = listOf("{ \"old\" : 1}", "{\"new\":  \"क phone\"}\n").map { it.encodeToByteArray() }
        fun hex(b: ByteArray) = gzip(b).joinToString("") { "%02x".format(it) }
        sql(
            run,
            """CREATE TABLE recording(id TEXT, audioSha256 TEXT); CREATE TABLE provider_request(recordingId TEXT, httpStatus INTEGER, responseGz BLOB);
               INSERT INTO recording VALUES('r1', '${"a".repeat(64)}'), ('r2', '${"b".repeat(64)}'), ('r3', '${"c".repeat(64)}');
               INSERT INTO provider_request VALUES('r1', 200, x'${hex(answers[0])}'), ('r1', 200, x'${hex(answers[1])}'), ('r1', 500, NULL), ('r3', NULL, NULL);""",
        )
        assertContentEquals(answers[1], storedAnswer(run, "a".repeat(64)))
        assertEquals(null, storedAnswer(run, "b".repeat(64)))
        assertEquals(null, storedAnswer(run, "c".repeat(64)))
        assertFailsWith<IllegalArgumentException> { storedAnswer(run, "x' OR 1") }
    }

    private val noKey = object : SecretStore {
        override suspend fun get(key: SecretKey): SecretRead = SecretRead.Missing
        override suspend fun put(key: SecretKey, value: String) = error("nothing is stored")
        override suspend fun remove(key: SecretKey) = error("nothing is stored")
    }

    private fun golden(copy: Path, run: String) = printedBy {
        runBlocking { golden(run, copy, DesktopPlatform(dataDir = dir.resolve(run), secretStore = noKey, driveClientId = ""), SpendLedger(dir.resolve("spend.jsonl")), frozen) }
    }

    /** The mode without a key: nothing can be sent, and it says so for the first clip and stops. */
    @Test
    fun goldenStopsAtTheFirstClipWithoutAnAnswer() {
        val copy = folder("golden-copy")
        for (clip in listOf("X-1", "X-2")) Files.copy(Paths.get(System.getProperty("markora.fixtures"), "plaud-shape.ogg"), copy.resolve("audio/$clip.wav"), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        val (code, said) = golden(copy, "g1")
        assertEquals(1, code)
        assertTrue("PROOF clip_1: state=BLOCKED status=none" in said && said.none { "clip_2" in it }, "$said")
        assertTrue("PROOF golden_answers: 0" in said && said.any { it.startsWith("SPEND g1: ") }, "$said")
        assertTrue(said.none { "X-1" in it || dir.toString() in it }, "no name of a file")
    }

    /** An old answer in the copy would be scored as the app's. */
    @Test
    fun anOldAnswerInTheCopyStopsTheRun() {
        val copy = folder("used-copy")
        HarnessFiles(copy, frozen).let { it.write(it.clips[1], ByteArray(3)) }
        assertEquals(1 to listOf("PROOF golden: answers_there_already"), golden(copy, "g2"))
        assertFalse(Files.exists(dir.resolve("g2")), "nothing was begun")
        assertEquals(1 to listOf("PROOF golden: refused"), golden(frozen, "g3"))
    }
}
