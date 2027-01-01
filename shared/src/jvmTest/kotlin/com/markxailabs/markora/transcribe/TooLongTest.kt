package com.markxailabs.markora.transcribe

import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.audio.mp3Frames
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.SyntheticOgg
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.partsTotal
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/** D-03, T-08: what is too long or too large for its format is refused before the first plan row, so before any charge. */
class TooLongTest {
    private val wav = Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("s16.wav"))

    /** Imports [file]; the vault's row says [lengthMs] and [sizeBytes], whatever the file really is. */
    private suspend fun RunWorld.Launch.import(file: ByteArray, ext: String, mime: String, lengthMs: Long?, sizeBytes: Long = file.size.toLong()): String {
        val sha = MessageDigest.getInstance("SHA-256").digest(file).toHexString()
        db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, "md5", sizeBytes, ext, mime, lengthMs, "PLAYABLE", 1, "TEST", null, null, null))
        return import(file).also { id ->
            val stored = db.audioBlobDao().get(db.recordingDao().getById(id)!!.audioSha256!!)!!
            assertEquals(Triple(ext, lengthMs, sizeBytes), Triple(stored.ext, stored.durationMs, stored.sizeBytes), "control: the vault's row")
        }
    }

    private fun silence(ms: Long) = Act.Answer(body = """{"metadata":{"duration":${ms / 1000.0}},"results":{"utterances":[]}}""".encodeToByteArray())

    private suspend fun RunWorld.Launch.assertRefused(run: String, why: String) {
        assertRequests(0, why)
        assertEquals("FAILED" to "TOO_LONG", state(run), why)
        assertEquals(0, rows().size, why)
        assertEquals(0, runs.parts(run).size, "$why: nothing was planned")
    }

    private suspend fun RunWorld.Launch.assertSentWhole(run: String, lengthMs: Long) {
        assertRequests(1)
        assertEquals("DONE" to null, state(run))
        assertEquals(listOf(Span(SpanRole.CORE, 0, lengthMs)), Json.decodeFromString(runs.parts(run).single().spans))
    }

    @Test
    fun ninetyMinutesExactlyGoes() = with(RunWorld()) {
        deepgram.next(silence(5_400_000))
        launch {
            val run = request(import(wav, "wav", "audio/wav", 5_400_000))
            pass()
            assertSentWhole(run, 5_400_000)
        }
    }

    @Test
    fun oneMsMoreIsRefused() = with(RunWorld()) {
        launch {
            val run = request(import(wav, "wav", "audio/wav", 5_400_001))
            pass()
            assertRefused(run, "90 minutes and 1 ms")
        }
    }

    @Test
    fun overTwoGigabytesIsRefused() {
        with(RunWorld()) {
            launch {
                val run = request(import(wav, "wav", "audio/wav", 3_600_000, sizeBytes = 2_000_000_001))
                pass()
                assertRefused(run, "one byte more than 2 GB")
            }
        }
        with(RunWorld()) {
            deepgram.next(silence(3_600_000))
            launch {
                val run = request(import(wav, "wav", "audio/wav", 3_600_000, sizeBytes = 2_000_000_000))
                pass()
                assertSentWhole(run, 3_600_000)
            }
        }
    }

    @Test
    fun opusOfAnyLengthGoes() = with(RunWorld()) {
        val long = 4 * 3_600_000L
        val ogg = Files.readAllBytes(SyntheticOgg.write(createTempDirectory("too-long"), long))
        launch {
            val run = request(import(ogg, "ogg", "audio/ogg", long, sizeBytes = 3_000_000_000))
            pass()
            assertRequests(partsTotal(0, long, CORE_MS))
            assertEquals("DONE" to null, state(run))
        }
    }

    /** The frames are 36 ms each. */
    @Test
    fun unknownLengthMp3IsMeasured() {
        with(RunWorld()) {
            launch {
                val run = request(import(mp3Frames(91 * 60_000 / 36 + 1), "mp3", "audio/mpeg", lengthMs = null))
                pass()
                assertRefused(run, "91 minutes")
            }
        }
        with(RunWorld()) {
            deepgram.next(silence(600_012))
            launch {
                val run = request(import(mp3Frames(10 * 60_000 / 36 + 1), "mp3", "audio/mpeg", lengthMs = null))
                pass()
                assertSentWhole(run, 600_012)
                assertEquals(600_012, runs.parts(run).single().uploadMs, "and so its price")
            }
        }
    }

    /** Nor later: the automatic rule and the question about old recordings leave it alone, however often they look. */
    @Test
    fun refusalLeavesNoRequest() = with(RunWorld()) {
        val prefs = LocalPrefs(createTempDirectory("too-long-prefs"))
        launch {
            val rule = AutoTranscribe(db, clock, RunWorld.DEVICE, prefs, isMac = true, { KeyPresence.Present("") }, requests::request)
            rule.pass() // from now on what arrives is new
            clock.now += 1_000
            val recording = import(wav, "wav", "audio/wav", 5_400_001)
            assertEquals(listOf(recording), db.recordingDao().untranscribed(RunWorld.DEVICE).map { it.id }, "control: the rule can see it")
            rule.pass()
            pass()
            val run = runs.observeRuns(recording).first().single().transcriptId
            assertRefused(run, "sent by the app itself")
            repeat(3) {
                rule.pass()
                pass()
            }
            assertRefused(run, "later passes")
            assertEquals(1, runs.observeRuns(recording).first().size, "one run")
            assertEquals(emptyList(), rule.backlog())
        }
    }
}
