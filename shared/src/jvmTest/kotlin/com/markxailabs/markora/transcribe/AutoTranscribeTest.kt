package com.markxailabs.markora.transcribe

import androidx.room3.useReaderConnection
import com.markxailabs.markora.app.AlertKind
import com.markxailabs.markora.app.AppGraph
import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.app.PlatformServices
import com.markxailabs.markora.app.WakeReason
import com.markxailabs.markora.audio.mp3Frames
import com.markxailabs.markora.db.AudioBlobEntity
import com.markxailabs.markora.db.SourceAccountEntity
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.FakeDecodeCheck
import com.markxailabs.markora.fakes.FakeDeepgram
import com.markxailabs.markora.fakes.FakeDeepgram.Act
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.JvmTestPlatform
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.importer.ImportOutcome
import com.markxailabs.markora.importer.ImportSource
import com.markxailabs.markora.importer.Importer
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.privacy.SENTINEL_KEY
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.settings.Provider
import com.markxailabs.markora.ui.settings.KeyStatusKind
import com.markxailabs.markora.vault.VaultStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * D-04, D-05, T-13: only what arrived after the switch was on and a key was saved goes to Deepgram by itself. Every number is
 * counted at the fake, against the ledger's rows ([RunWorld.Launch.assertRequests]).
 */
class AutoTranscribeTest {
    /** The rule alone, over several lives of an app: [RunWorld] with the preferences and the two conditions in the test's hands. */
    private class Rule(var key: KeyPresence = KeyPresence.None, private val isMac: Boolean = true) {
        val world = RunWorld()
        val clock = world.clock
        val prefsFolder = createTempDirectory("auto-prefs")
        private var seed = 0

        fun launch(check: suspend Launch.() -> Unit) = world.launch { Launch(this).check() }

        inner class Launch(val app: RunWorld.Launch) {
            val db = app.db
            val prefs = LocalPrefs(prefsFolder)
            val auto = rule(app.requests::request)

            fun rule(request: suspend (String, String, Boolean) -> RequestResult) =
                AutoTranscribe(db, clock, RunWorld.DEVICE, prefs, isMac, { key }, request)

            /** A recording is listed [at] a time, and was made then, or at [recordedAt]. Its audio is not here yet. */
            suspend fun list(
                id: String, at: Long = clock.now, kind: SourceKind = SourceKind.PLAUD, listedMs: Long? = null, recordedAt: Long = at, account: String? = null,
            ) {
                db.recordingDao().insertIgnore(
                    RunWorld.recording(id, sha = null)
                        .copy(sourceKind = kind.name, sourceAccountId = account, recordedAtMs = recordedAt, discoveredAtMs = at, durationMs = listedMs),
                )
            }

            /**
             * Its audio is safe: [lengthMs] and [sizeBytes] are what the vault's row says, the file is one part for Deepgram. An
             * MP3 truly plays [mp3Ms]; no other file is measured.
             */
            suspend fun download(id: String, lengthMs: Long? = MINUTE, sizeBytes: Long? = null, ext: String = "ogg", mp3Ms: Long = MINUTE) {
                val n = ++seed
                val audio = when (ext) {
                    "ogg" -> FakeDeepgram.plaudLike(n, bytes = 100_000)
                    "mp3" -> mp3Frames((mp3Ms / 36).toInt() + n) // other bytes for each [n]
                    else -> Files.readAllBytes(Paths.get(System.getProperty("markora.fixtures")).resolve("s16.wav")) + n.toByte()
                }
                val sha = MessageDigest.getInstance("SHA-256").digest(audio).toHexString()
                db.audioBlobDao().insertIgnore(
                    AudioBlobEntity(sha, "md5", sizeBytes ?: audio.size.toLong(), ext, "audio/$ext", lengthMs, "PLAYABLE", 1, "TEST", null, null, null),
                )
                val file = app.import(audio) // brings the file into the vault; its own row is out of the way as a duplicate
                assertEquals(1, db.recordingDao().setDuplicateOf(file, id))
                assertEquals(1, db.recordingDao().setAudio(id, sha))
                assertEquals(ext, db.audioBlobDao().get(sha)?.ext, "control: the vault's row")
            }

            suspend fun arrive(
                id: String, at: Long = clock.now, kind: SourceKind = SourceKind.PLAUD, lengthMs: Long? = MINUTE, sizeBytes: Long? = null, ext: String = "ogg",
            ) {
                list(id, at, kind)
                download(id, lengthMs, sizeBytes, ext)
            }

            /** Which recordings have a run, in the order of their asking. */
            suspend fun asked(): List<String> = db.useReaderConnection { c ->
                c.usePrepared("SELECT recordingId FROM transcript ORDER BY rowid") { buildList { while (it.step()) add(it.getText(0)) } }
            }

            /** 21 recordings of an operator who has had the app for a while. */
            suspend fun oldLibrary() = repeat(21) { arrive("old$it") }

            /** The transcription lane works off all that is due; then exactly [n] requests have reached Deepgram since the test began. */
            suspend fun assertSent(n: Int, why: String = "") {
                app.runner.runDue()
                app.assertRequests(n, why)
            }

            suspend fun runs(): Int = number("SELECT COUNT(*) FROM transcript")
            suspend fun number(sql: String): Int = db.number(sql)
        }
    }

    /** Both conditions hold since a second, and nothing has arrived. */
    private fun ready(isMac: Boolean = true, check: suspend Rule.Launch.(Rule) -> Unit) = with(Rule(PRESENT, isMac)) {
        launch {
            auto.pass()
            clock.now += 1_000
            check(this@with)
        }
    }

    @Test
    fun oldOnesWait() = with(Rule()) {
        launch {
            oldLibrary()
            auto.pass()
            clock.now += 1_000
            key = PRESENT
            prefs.transcribeNew = true
            repeat(3) {
                auto.pass()
                assertSent(0, "pass $it")
                clock.now += DAY
            }
            assertEquals((0..20).map { "old$it" }.toSet(), auto.backlog().toSet())
        }
    }

    @Test
    fun oneYesSendsAll() = with(Rule(PRESENT)) {
        launch {
            oldLibrary()
            auto.pass()
            val asked = auto.backlog()
            assertEquals(21, asked.size)
            repeat(2) {
                auto.send(asked)
                assertSent(21, "call $it")
            }
            assertEquals(21 to 21, runs() to number("SELECT COUNT(DISTINCT recordingId) FROM transcript"), "one run for each")
            assertEquals(emptyList(), auto.backlog())
            auto.pass()
            assertSent(21)
        }
    }

    /** The banner of 03-34 may offer a part of the backlog: what it did not name stays. */
    @Test
    fun aYesSendsOnlyWhatItNames() = with(Rule(PRESENT)) {
        launch {
            oldLibrary()
            auto.pass()
            auto.send(listOf("old3", "old7", "gone"))
            assertSent(2)
            assertEquals(19, auto.backlog().size)
        }
    }

    @Test
    fun newOneGoes() = ready {
        list("new")
        auto.pass()
        assertSent(0, "its audio is not here yet")
        download("new")
        repeat(2) { auto.pass() }
        assertSent(1)
        assertEquals(1, runs())
        assertEquals(1, number("SELECT COUNT(*) FROM job WHERE state = 'DONE' AND resultRef = 'auto'"), "a finished run keeps its mark")
    }

    @Test
    fun discoveredExactlyThen() = with(Rule(PRESENT)) {
        launch {
            auto.pass()
            arrive("same")
            clock.now += 1
            arrive("later")
            auto.pass()
            assertSent(1)
            assertEquals(listOf("same"), auto.backlog())
        }
    }

    /**
     * MO-CR-02, D-05 as amended: what was recorded before the key was saved or the switch was on is old, however late a sync finds it.
     * An import is judged by its arrival alone. The time of a Drive file is known when it lies before its arrival.
     */
    @Test
    fun recordedBeforeBothMomentsWaits() = with(Rule(PRESENT)) {
        launch {
            prefs.transcribeNew = false
            auto.pass() // the key
            val key = clock.now
            clock.now += HOUR
            prefs.transcribeNew = true
            auto.pass() // the switch
            val on = clock.now
            clock.now += 3 * DAY
            db.sourceAccountDao().insertIgnore(SourceAccountEntity("second", "PLAUD", "ext", null, clock.now, null))
            suspend fun found(id: String, kind: SourceKind, recordedAt: Long, account: String? = null) {
                list(id, clock.now, kind, recordedAt = recordedAt, account = account)
                download(id)
                clock.now += 1_000
            }
            found("plaud, a year ago", SourceKind.PLAUD, key - 365 * DAY)
            found("plaud, between the two", SourceKind.PLAUD, key + 1)
            found("plaud, exactly then", SourceKind.PLAUD, on)
            found("plaud, since", SourceKind.PLAUD, on + 1)
            found("plaud 2, a year ago", SourceKind.PLAUD, key - 365 * DAY, account = "second")
            found("plaud 2, since", SourceKind.PLAUD, on + 1, account = "second")
            found("drive, a year ago", SourceKind.DRIVE, key - 365 * DAY)
            found("drive, since", SourceKind.DRIVE, on + 1)
            found("drive, nobody knows", SourceKind.DRIVE, clock.now)
            found("import", SourceKind.IMPORT, key - 365 * DAY)
            auto.pass()
            assertEquals(listOf("plaud, since", "plaud 2, since", "drive, since", "import"), asked())
            assertEquals(
                listOf("plaud, a year ago", "plaud, between the two", "plaud, exactly then", "plaud 2, a year ago", "drive, a year ago", "drive, nobody knows"),
                auto.backlog(),
            )
            assertSent(4)
        }
    }

    /** What was here before stays old, also when it was found under a clock that ran ahead and was put right since. */
    @Test
    fun aClockThatRanAheadMakesNothingNew() = with(Rule(PRESENT)) {
        launch {
            repeat(3) { arrive("ahead$it", at = clock.now + 2 * HOUR) }
            repeat(3) {
                auto.pass()
                assertSent(0, "pass $it")
                clock.now += HOUR
            }
            assertEquals(3, auto.backlog().size)
            arrive("new")
            auto.pass()
            assertSent(1)
        }
    }

    @Test
    fun duplicateNever() = ready { rule ->
        arrive("first")
        val sha = assertNotNull(db.recordingDao().getById("first")).audioSha256
        db.recordingDao().insertIgnore(RunWorld.recording("copy", sha, duplicateOf = "first").copy(discoveredAtMs = rule.clock.now))
        auto.pass()
        assertSent(1)
        assertEquals(1 to emptyList<String>(), runs() to auto.backlog()) // hidden in the library, so it is not in the question either
    }

    @Test
    fun foldDefaultSendsNothing() = ready(isMac = false) { rule ->
        arrive("plaud")
        arrive("drive", kind = SourceKind.DRIVE)
        repeat(2) {
            auto.pass()
            assertSent(0)
            rule.clock.now += DAY
        }
        assertEquals(listOf("drive", "plaud"), auto.backlog().sorted())
    }

    @Test
    fun importAlwaysHere() = ready(isMac = false) {
        prefs.transcribeNew = false
        arrive("plaud")
        arrive("file", kind = SourceKind.IMPORT)
        auto.pass()
        assertSent(1)
        assertEquals(listOf("plaud"), auto.backlog())
    }

    @Test
    fun momentIsKept() = ready { rule ->
        suspend fun step() {
            auto.pass()
            rule.clock.now += 1_000
        }
        prefs.transcribeNew = false
        step()
        arrive("switch was off")
        rule.clock.now += 1_000
        prefs.transcribeNew = true
        step()
        assertSent(0)
        arrive("a")
        step()
        assertSent(1)

        rule.key = KeyPresence.None
        step()
        arrive("no key")
        arrive("no key, a file", kind = SourceKind.IMPORT)
        rule.clock.now += 1_000
        rule.key = PRESENT
        step()
        assertSent(1)
        arrive("b")
        step()
        assertSent(2)
        assertEquals(listOf("no key", "no key, a file", "switch was off"), auto.backlog().sorted())
    }

    @Test
    fun oldImportWaits() {
        for (on in listOf(true, false)) with(Rule()) {
            launch {
                prefs.transcribeNew = on
                auto.pass()
                arrive("file", kind = SourceKind.IMPORT)
                clock.now += 1_000
                key = PRESENT
                repeat(2) {
                    auto.pass()
                    assertSent(0, "switch $on")
                    clock.now += DAY
                }
                assertEquals(listOf("file"), auto.backlog())
                auto.send(listOf("file"))
                assertSent(1, "a tap")
            }
        }
    }

    @Test
    fun guardAt36Hours() {
        ready { rule ->
            arrive("a", lengthMs = 30 * HOUR)
            auto.pass()
            assertSent(1, "a single long one goes")
            arrive("b", lengthMs = 6 * HOUR)
            auto.pass()
            assertSent(2, "36 hours exactly")
            arrive("c")
            auto.pass()
            assertSent(2, "one minute more")
            assertEquals(listOf("c"), auto.backlog())

            rule.clock.now += DAY - 1
            arrive("d")
            auto.pass()
            assertSent(2, "a moment before the day is over")
            rule.clock.now += 1
            arrive("e")
            auto.pass()
            assertSent(3, "24 hours later what arrives then goes")
            assertEquals(listOf("c", "d"), auto.backlog().sorted())
        }
        ready { rule ->
            arrive("a", lengthMs = 36 * HOUR)
            auto.pass()
            assertSent(1)
            val then = rule.clock.now
            rule.clock.now -= 2 * DAY
            arrive("b", at = then + 1)
            auto.pass()
            assertSent(1, "a clock set back does not open it")
            assertEquals(listOf("b"), auto.backlog())
        }
        ready {
            arrive("mine", lengthMs = 36 * HOUR)
            app.requests.request("mine", "multi")
            arrive("a", lengthMs = 36 * HOUR)
            auto.pass()
            assertSent(2, "what the user started does not count")
        }
    }

    /** The rest is looked at too: a long one that does not fit does not hold back a short one behind it. */
    @Test
    fun aShortOneBehindALongOneGoes() = ready {
        arrive("a", at = 2_000_000_000_001, lengthMs = 20 * HOUR)
        arrive("b", at = 2_000_000_000_002, lengthMs = 20 * HOUR)
        arrive("c", at = 2_000_000_000_003, lengthMs = 16 * HOUR)
        auto.pass()
        assertSent(2)
        assertEquals(listOf("b"), auto.backlog())
    }

    @Test
    fun heldStaysHeld() = with(Rule(PRESENT)) {
        launch {
            auto.pass()
            clock.now += 1_000
            repeat(80) { arrive("n$it", lengthMs = HALF_HOUR) }
            auto.pass()
            assertSent(72)
            assertEquals(8, auto.backlog().size)
            clock.now += 25 * HOUR
            auto.pass()
            assertSent(72, "a day later")
        }
        launch {
            auto.pass()
            assertSent(72, "after a restart")
            arrive("next", lengthMs = HALF_HOUR)
            auto.pass()
            assertSent(73)
            val held = auto.backlog()
            assertEquals(8, held.size)
            auto.send(held)
            assertSent(81)
            assertEquals(emptyList(), auto.backlog())
        }
    }

    /** The app dies between the first run and the second: what does not fit is on the disk already, so a day later only the second goes. */
    @Test
    fun heldBeforeAnythingIsQueued() = with(Rule(PRESENT)) {
        launch {
            auto.pass()
            clock.now += 1_000
            repeat(3) { arrive("n$it", at = clock.now + it, lengthMs = 18 * HOUR) }
            val dying = rule { id, language, auto -> if (id == "n0") app.requests.request(id, language, auto) else error("the app dies") }
            assertFailsWith<IllegalStateException> { dying.pass() }
            assertSent(1)
            clock.now += 25 * HOUR
        }
        launch {
            auto.pass()
            assertSent(2)
            assertEquals(listOf("n2"), auto.backlog())
        }
    }

    /** A hold that is not on the disk would be gone after a restart, and what it held would go: so nothing goes before it is. */
    @Test
    fun noPlaceToHoldNothingGoes() = ready { rule ->
        val file = rule.prefsFolder.resolve("prefs.properties").toFile()
        arrive("a", lengthMs = 36 * HOUR)
        arrive("b", at = rule.clock.now + 1)
        file.setReadOnly()
        repeat(2) {
            auto.pass()
            assertSent(0, "pass $it")
        }
        file.setWritable(true)
        auto.pass()
        assertSent(1)
        assertEquals(setOf("b"), LocalPrefs(rule.prefsFolder).heldIds)
    }

    @Test
    fun anyRunIsLeftAlone() = with(Rule(PRESENT)) {
        val four = setOf("rejected", "charged?", "complete", "by hand")
        launch {
            auto.pass()
            clock.now += 1_000
            suspend fun ended(id: String, state: String, error: String?) = assertEquals(
                state to error,
                assertNotNull(app.rowsOfJob(id)),
                id,
            )
            world.deepgram.next(Act.Answer(400))
            arrive("rejected")
            auto.pass()
            assertSent(1)
            ended("rejected", "FAILED", "REJECTED_AUDIO")

            world.deepgram.next(Act.Drop, Act.Drop)
            arrive("charged?")
            auto.pass()
            repeat(3) { app.pass() }
            assertSent(3)
            ended("charged?", "BLOCKED", "MAYBE_CHARGED")

            arrive("complete")
            auto.pass()
            assertSent(4)
            ended("complete", "DONE", null)

            world.deepgram.next(Act.Answer(400))
            arrive("by hand")
            app.requests.request("by hand", "hi")
            assertSent(5)
            ended("by hand", "FAILED", "REJECTED_AUDIO")
        }
        launch {
            clock.now += 1_000
            auto.pass()
            app.pass()
            assertSent(5, "a second start")
            arrive("a download")
            auto.pass()
            app.pass()
            assertSent(6, "one more, and it is not one of the four")
            arrive("an import", kind = SourceKind.IMPORT)
            auto.pass()
            app.pass()
            assertSent(7)
            assertEquals(emptyList(), auto.backlog())
            assertEquals(4, number("SELECT COUNT(*) FROM transcript WHERE recordingId IN (${four.joinToString { "'$it'" }})"))
        }
    }

    private suspend fun RunWorld.Launch.rowsOfJob(recording: String): Pair<String, String?>? = db.useReaderConnection { c ->
        c.usePrepared("SELECT state, errorKind FROM job WHERE kind = 'TRANSCRIBE' AND recordingId = '$recording'") {
            if (it.step()) it.getText(0) to (if (it.isNull(1)) null else it.getText(1)) else null
        }
    }

    @Test
    fun unknownLengthIsBounded() {
        ready {
            repeat(100) {
                list("n$it")
                download("n$it", lengthMs = null, sizeBytes = 13_200_000)
            }
            auto.pass()
            assertSent(9)
            assertEquals(91, auto.backlog().size)
        }
        ready {
            repeat(6) {
                list("vault$it")
                download("vault$it", lengthMs = HOUR, sizeBytes = 13_200_000)
                list("list$it", listedMs = HOUR)
                download("list$it", lengthMs = null, sizeBytes = 13_200_000)
            }
            auto.pass()
            assertSent(12, "a known length is used before the size")
        }
    }

    /** D-03, D-05: the question names only what a yes would send. */
    @Test
    fun whatCanNeverGoIsNotAsked() = with(Rule(PRESENT)) {
        launch {
            arrive("opus", at = clock.now - 5, lengthMs = 10 * HOUR, sizeBytes = 3_000_000_000)
            arrive("90 minutes", at = clock.now - 4, lengthMs = 90 * MINUTE, ext = "wav")
            arrive("too long", at = clock.now - 3, lengthMs = 90 * MINUTE + 1, ext = "wav")
            arrive("too large", at = clock.now - 2, lengthMs = HOUR, sizeBytes = 2_000_000_001, ext = "wav")
            list("not measured", at = clock.now - 1, listedMs = 100 * MINUTE)
            download("not measured", lengthMs = null, ext = "mp3")
            auto.pass()
            val three = listOf("opus", "90 minutes", "not measured")
            assertEquals(three, auto.backlog())
            auto.send(auto.backlog())
            repeat(3) {
                auto.pass()
                assertEquals(three, asked(), "pass $it")
                assertEquals(emptyList(), auto.backlog(), "pass $it")
                clock.now += DAY
            }
        }
    }

    /** What is never sent costs nothing: it takes no hour of the guard, and is not held behind it. Its card has to say why. */
    @Test
    fun refusedFileTakesNothingOfTheGuard() = ready { rule ->
        for ((id, hours, ext) in listOf(Triple("wav1", 40, "wav"), Triple("opus", 36, "ogg"), Triple("wav2", 40, "wav"))) {
            arrive(id, lengthMs = hours * HOUR, ext = ext)
            auto.pass()
            assertEquals(emptySet(), prefs.heldIds, "after $id")
            rule.clock.now += 1_000
        }
        assertEquals(listOf("wav1", "opus", "wav2"), asked())
        assertSent(1)
        for (id in listOf("wav1", "wav2")) assertEquals("FAILED" to "TOO_LONG", app.rowsOfJob(id), id)
        assertEquals("DONE" to null, app.rowsOfJob("opus"))

        arrive("one hour more", lengthMs = HOUR)
        auto.pass()
        assertSent(1, "the 36 hours are used")
        assertEquals(listOf("one hour more"), auto.backlog())

        arrive("held by an older build", lengthMs = 40 * HOUR, ext = "wav")
        prefs.hold(prefs.heldIds + "held by an older build")
        auto.pass()
        assertSent(1)
        assertEquals("FAILED" to "TOO_LONG", app.rowsOfJob("held by an older build"))
        assertEquals(listOf("one hour more"), auto.backlog())
    }

    /**
     * The operator's limit for money: of everything that can be sent each hour counts as it always did, whatever its kind is and
     * however its length is known. Without the files that can never go this is the sum of the builds before; with them it is the same.
     */
    @Test
    fun guardCountsEveryKindAsBefore() {
        for (refusedToo in listOf(false, true)) ready { rule ->
            val t = rule.clock.now
            arrive("opus, measured", at = t, lengthMs = HOUR)
            arrive("opus over both limits", at = t + 1, lengthMs = 10 * HOUR, sizeBytes = 3_000_000_000)
            list("opus, listed", at = t + 2, listedMs = 2 * HOUR)
            download("opus, listed", lengthMs = null)
            list("opus, by its size", at = t + 3)
            download("opus, by its size", lengthMs = null, sizeBytes = 3 * HOUR)
            arrive("wav at both limits", at = t + 4, lengthMs = 90 * MINUTE, sizeBytes = 2_000_000_000, ext = "wav")
            list("mp3, listed", at = t + 5, listedMs = 2 * HOUR)
            download("mp3, listed", lengthMs = null, ext = "mp3")
            list("mp3, by its size", at = t + 6)
            download("mp3, by its size", lengthMs = null, sizeBytes = HOUR, ext = "mp3")
            if (refusedToo) {
                arrive("wav, too long", at = t - 1, lengthMs = 30 * HOUR, ext = "wav")
                arrive("wav, too large", at = t + 3, lengthMs = 80 * MINUTE, sizeBytes = 2_000_000_001, ext = "wav")
                list("mp3, too large, listed", at = t + 7, listedMs = 20 * HOUR)
                download("mp3, too large, listed", lengthMs = null, sizeBytes = 2_000_000_001, ext = "mp3")
            }
            // 20.5 hours are queued, so 15.5 are left: in the pass that queued them, and in the next one, which counts their rows.
            arrive("1 ms too much", at = t + 8, lengthMs = 15 * HOUR + HALF_HOUR + 1)
            auto.pass()
            val why = "with files that can never go: $refusedToo"
            assertEquals(if (refusedToo) 10 else 7, runs(), why)
            assertEquals(listOf("1 ms too much"), auto.backlog(), why)
            arrive("1 ms too much again", at = t + 9, lengthMs = 15 * HOUR + HALF_HOUR + 1)
            auto.pass()
            assertEquals(listOf("1 ms too much", "1 ms too much again"), auto.backlog(), why)
            arrive("just enough", at = t + 10, lengthMs = 15 * HOUR + HALF_HOUR)
            auto.pass()
            assertEquals("just enough", asked().last(), why)
            arrive("nothing is left", at = t + 11, lengthMs = 1)
            auto.pass()
            assertEquals(listOf("1 ms too much", "1 ms too much again", "nothing is left"), auto.backlog(), why)
        }
    }

    /** A length that nobody knows counts until the lane has opened the file. Was it too long, its hours are free again. */
    @Test
    fun hoursOfAFileThatWasTooLongAreGivenBack() = ready { rule ->
        list("mp3", listedMs = 30 * HOUR)
        download("mp3", lengthMs = null, ext = "mp3", mp3Ms = 91 * MINUTE)
        auto.pass()
        rule.clock.now += 1_000
        arrive("before", lengthMs = 36 * HOUR)
        auto.pass()
        assertEquals(listOf("before"), auto.backlog(), "nobody has opened it")
        assertSent(0)
        assertEquals("FAILED" to "TOO_LONG", app.rowsOfJob("mp3"))
        arrive("after", at = rule.clock.now + 1, lengthMs = 36 * HOUR)
        auto.pass()
        assertSent(1)
        assertEquals(listOf("before"), auto.backlog(), "what is held waits for the user as ever")
    }

    @Test
    fun firstStartObservesBoth() = with(Rule(PRESENT)) {
        launch {
            oldLibrary()
            auto.pass()
            assertSent(0, "the first start")
            clock.now += 1_000
            arrive("new")
            auto.pass()
            assertSent(1)
        }
    }

    @Test
    fun keptAnswerIsUsed() = ready {
        arrive("a", lengthMs = 30 * HOUR)
        app.requests.request("a", "multi")
        assertSent(1)
        list("same audio") // not marked as a duplicate, so it is a recording of its own
        assertEquals(1, db.recordingDao().setAudio("same audio", assertNotNull(db.recordingDao().getById("a")?.audioSha256)))
        auto.pass()
        assertSent(1, "the paid answer is used")
        assertNotNull(app.runs.currentRun("same audio"), "it has its transcript")
        arrive("b", lengthMs = 36 * HOUR)
        auto.pass()
        assertSent(2, "a free one does not count for the guard")
        list("same audio again")
        assertEquals(1, db.recordingDao().setAudio("same audio again", assertNotNull(db.recordingDao().getById("a")?.audioSha256)))
        auto.pass()
        assertSent(2, "nor does a full guard hold it")
        assertNotNull(app.runs.currentRun("same audio again"), "it has its transcript")
    }

    @Test
    fun twoPassesAtOnce() = ready { rule ->
        arrive("before", lengthMs = 35 * HOUR + HALF_HOUR)
        auto.pass()
        assertSent(1)
        list("first", at = rule.clock.now)
        list("second", at = rule.clock.now + 1)
        val asking = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        val slow = rule { id, language, auto ->
            asking.complete(Unit)
            goOn.await()
            app.requests.request(id, language, auto)
        }
        coroutineScope {
            download("second", HALF_HOUR)
            val one = launch(Dispatchers.Default) { slow.pass() }
            withTimeout(5_000) { asking.await() }
            download("first", HALF_HOUR)
            val two = launch(Dispatchers.Default) { slow.pass() }
            withTimeoutOrNull(500) { two.join() } // without a lock it would now have judged, too, and wait in its own request
            goOn.complete(Unit)
            one.join()
            two.join()
        }
        assertSent(2)
        assertEquals(setOf("first") to listOf("first"), prefs.heldIds to auto.backlog())
    }

    /** The user taps Transcribe, in another language, after the pass has judged and before it has queued: one transcript, one charge. */
    @Test
    fun aTapInBetweenWins() = ready {
        arrive("a")
        rule { id, language, auto ->
            app.requests.request(id, "hi")
            app.requests.request(id, language, auto)
        }.pass()
        assertSent(1)
        assertEquals("hi", app.runs.currentRun("a")?.language)
    }

    // ---- The same through the app

    /** Reads answer Unavailable while [locked], as a Keychain does before the first unlock. */
    private class LockingStore(private val inner: SecretStore) : SecretStore by inner {
        @Volatile var locked = false
        override suspend fun get(key: SecretKey): SecretRead = if (locked) SecretRead.Unavailable else inner.get(key)
    }

    /** An app as on the Mac, with Plaud, S3 and Deepgram behind one engine. The clock moves a second in each [step]. */
    private class App {
        val clock = TestClock()
        val deepgram = FakeDeepgram()
        private val s3 = FakeS3()
        private val plaud = FakePlaud(bearer = TOKEN, s3Host = s3.host)
        private val net = FakeNet(plaud, s3)
        private val base = JvmTestPlatform(net, TOKEN, clock.now)
        val store = LockingStore(base.secretStore)
        private val platform = object : PlatformServices by base {
            override val isMac = true
            override val secretStore = store
        }
        private val engine = MockEngine { req ->
            when {
                req.url.host != "api.deepgram.com" -> net.engine.config.requestHandlers.single()(req)
                req.url.encodedPath == "/v1/projects" -> respond("{}") // the free test of a key
                else -> deepgram.engine.config.requestHandlers.single()(req)
            }
        }
        private var seed = 0
        private var scope: CoroutineScope? = null
        private var running: AppGraph? = null
        val graph: AppGraph get() = checkNotNull(running) { "the app is not running" }
        val folder = platform.dataDir

        fun start() {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            running = AppGraph(platform, engine, scope!!, clock)
        }

        suspend fun stop() {
            val graph = running ?: return
            scope!!.coroutineContext[Job]!!.cancelAndJoin() // a live query must not meet a closed database
            graph.db.close()
            running = null
        }

        fun file(): ByteArray = FakeDeepgram.plaudLike(++seed, bytes = 100_000)

        /** A safe recording that nobody looked at: what an earlier build, or a life of the app that ended just then, leaves. */
        suspend fun leaveBehind() {
            check(running == null)
            val db = openVaultDatabase(folder.resolve("vault.db"))
            val ogg = file()
            coroutineScope {
                val importer = Importer(VaultStore(folder, clock), db, FakeDecodeCheck(), clock, this)
                assertIs<ImportOutcome.Imported>(importer.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture"))).outcomes.single())
            }
            db.close()
        }

        /** Plaud lists one recording more, made just now or at [recordedAt], and a sync brings it. */
        suspend fun sync(recordedAt: Long = clock.now) {
            val id = "f${++seed}"
            s3.put("/audio/$id.ogg", file())
            plaud.recordings += FakePlaud.Rec(id, "Fixture", recordedAt, 2_000L) // the length of [file]
            graph.wakeAndWait(WakeReason.SYNC_NOW)
            assertEquals(1, graph.db.number("SELECT COUNT(*) FROM recording WHERE sourceKey = '$id' AND audioSha256 IS NOT NULL"), "control: it is safe")
        }

        /** The library's own Import. The notice comes when all is done, and nothing wakes the app. */
        suspend fun import() {
            val ogg = file()
            graph.library.import(listOf(ImportSource({ ogg.inputStream() }, "Fixture")))
            withTimeout(5_000) { graph.library.importResults.first() }
        }

        /** [n] runs are there at once, and each becomes one request. */
        suspend fun assertSent(n: Int, why: String = "") {
            assertEquals(n, graph.db.number("SELECT COUNT(*) FROM transcript"), "runs. $why")
            RunWorld.eventually("the lane's end. $why") { graph.db.number("SELECT COUNT(*) FROM transcript WHERE completedAtMs IS NULL") == 0 }
            assertEquals(n, deepgram.requests, "requests at Deepgram. $why")
        }

        suspend fun step(act: suspend () -> Unit) {
            clock.now += 1_000
            act()
        }
    }

    private fun app(key: Boolean = true, check: suspend App.() -> Unit) = runBlocking(Dispatchers.Default) {
        val app = App()
        try {
            if (key) app.store.put(SecretKey.DEEPGRAM_KEY, SENTINEL_KEY)
            app.check()
        } finally {
            app.stop()
        }
    }

    @Test
    fun theGraphCallsTheRule() = app {
        leaveBehind()
        step {
            start()
            graph.wakeAndWait(WakeReason.APP_OPEN)
        }
        assertSent(0, "the start")
        step { sync() }
        assertSent(1, "a download")
        step { import() }
        assertSent(2, "an import")
        stop()
        step { leaveBehind() }
        step {
            start()
            graph.wakeAndWait(WakeReason.APP_OPEN)
        }
        assertSent(3, "the next start")
    }

    /** Key and switch are changed through Settings alone. The moments are the times of the acts, not of the next pass. */
    @Test
    fun settingsCallTheRule() = app(key = false) {
        leaveBehind()
        step {
            start()
            graph.wakeAndWait(WakeReason.APP_OPEN)
        }
        step {
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            RunWorld.eventually("the key works") { graph.settings.state.value.keys.any { it.status.kind == KeyStatusKind.WORKS } }
        }
        assertSent(0, "a key for what is here already")
        step { import() }
        assertSent(1, "a file after the key")

        suspend fun switch(on: Boolean) {
            graph.settings.actions.onTranscribeNew(on)
            RunWorld.eventually("the switch is $on") { graph.settings.state.value.transcribesNew == on && (graph.prefs.switchOnSinceMs != null) == on }
        }
        step { switch(false) }
        step { sync() }
        assertSent(1, "the switch is off")
        step { switch(true) }
        assertSent(1, "on again")
        step { sync() }
        assertSent(2, "what comes after it")

        step {
            graph.settings.removeKey(Provider.DEEPGRAM)
            RunWorld.eventually("the key is gone for the rule too") { graph.prefs.keySinceMs == null }
        }
    }

    /** MO-CR-02: first the key, then Plaud with its old recordings. None of them goes, and the question names all of them with their hours. */
    @Test
    fun aKeyBeforePlaudSendsNothingOld() = app(key = false) {
        start()
        graph.wakeAndWait(WakeReason.APP_OPEN)
        step {
            graph.settings.saveKey(Provider.DEEPGRAM, SENTINEL_KEY)
            RunWorld.eventually("the key works") { graph.settings.state.value.keys.any { it.status.kind == KeyStatusKind.WORKS } }
        }
        step { sync(recordedAt = clock.now - 365 * DAY) }
        step { sync(recordedAt = clock.now - DAY) }
        assertSent(0, "recorded before the key")
        assertEquals(2, graph.autoTranscribe.backlog().size)
        val asked = { graph.library.alerts.value.singleOrNull { it.kind == AlertKind.BACKLOG }?.backlog }
        RunWorld.eventually("the question") { asked()?.ids?.size == 2 }
        val ms = graph.db.number("SELECT SUM(durationMs) FROM audio_blob")
        assertEquals(ms.toLong() to ms.toLong(), asked()!!.audioMs to asked()!!.uploadMs, "its hours and what would be charged")
        step { sync() }
        assertSent(1, "recorded after it")
    }

    @Test
    fun lockedStoreChangesNothing() {
        app {
            start()
            graph.wakeAndWait(WakeReason.APP_OPEN)
            stop()
            store.locked = true
            step {
                start()
                graph.wakeAndWait(WakeReason.APP_OPEN)
            }
            step { import() }
            assertEquals(1 to 0, graph.db.number("SELECT COUNT(*) FROM transcript") to deepgram.requests, "it waits for the store")
            store.locked = false
            clock.now += JobRunner.MAX_BACKOFF_MS
            step { graph.wakeAndWait(WakeReason.APP_OPEN) }
            assertSent(1)
        }
        app {
            store.locked = true
            start()
            graph.wakeAndWait(WakeReason.APP_OPEN)
            step { import() }
            assertNull(graph.prefs.keySinceMs, "no answer is no key")
            assertSent(0)
            store.locked = false
            step { import() } // now the store has answered
            assertSent(0)
            step { import() }
            assertSent(1)
        }
    }

    /**
     * The files of Phase 1 are taken over at a start, in batches that a crash may cut short. They have been here all the time,
     * so none of them is new, however late that happens.
     */
    @Test
    fun filesOfPhase1AreOld() = app {
        start()
        graph.wakeAndWait(WakeReason.APP_OPEN)
        stop()
        val import = Files.createDirectories(folder.resolve("import"))
        repeat(3) {
            val left = Files.write(import.resolve("phase1-$it.ogg"), file())
            Files.setLastModifiedTime(left, FileTime.fromMillis(clock.now - DAY))
        }
        step {
            start()
            graph.wakeAndWait(WakeReason.APP_OPEN)
        }
        step { import() }
        assertEquals(4, graph.db.number("SELECT COUNT(*) FROM recording"), "control: they are in the library")
        assertSent(1, "the import only")
    }

    private companion object {
        val PRESENT = KeyPresence.Present("")
        const val TOKEN = "fixture-token"
        const val MINUTE = 60_000L
        const val HALF_HOUR = 30 * MINUTE
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR

        suspend fun VaultDatabase.number(sql: String): Int = useReaderConnection { c -> c.usePrepared(sql) { it.step(); it.getInt(0) } }
    }
}
