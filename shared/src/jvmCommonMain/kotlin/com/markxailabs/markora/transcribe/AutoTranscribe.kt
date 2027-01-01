package com.markxailabs.markora.transcribe

import com.markxailabs.markora.app.LocalPrefs
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.db.SourceKind
import com.markxailabs.markora.db.UntranscribedRow
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.settings.KeyPresence
import com.markxailabs.markora.transcript.SttParams
import com.markxailabs.markora.transcript.wholeFileLimit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Which recordings go to Deepgram by themselves (D-04, D-05, T-13), and nothing else spends without a tap. It decides from rows
 * and from four values in [prefs]: since when a Deepgram key is saved, since when the switch is on, what the guard held back and
 * what the user put off.
 *
 * A recording that has any run of this device, in any state, is neither new nor backlog: what was refused, held or finished is
 * the user's business. Of the others, new is what was recorded and discovered later than both moments: a library that is connected
 * after the key was saved is old, however late it arrives. An import is new when it arrived later than the key's moment alone: the
 * user handed it over, and it exists on this device only, so it asks neither its age nor the switch. Everything else waits for the
 * user's yes.
 */
class AutoTranscribe(
    private val db: VaultDatabase,
    private val clock: Clock,
    private val deviceId: String,
    private val prefs: LocalPrefs,
    private val isMac: Boolean,
    private val key: suspend () -> KeyPresence,
    /** [TranscribeRequests.request]: a paid answer is used again, and the lane is started but not waited for. */
    private val request: suspend (recordingId: String, language: String, auto: Boolean) -> RequestResult,
) {
    /** Around a whole pass: two at once would each count the hours that are left before the other one's runs are there. */
    private val lock = Mutex()

    /**
     * The one entry: observe the two conditions, judge every recording without a run in the order of discovery, queue. What does
     * not fit into the guard is on the disk as held before the first run is queued, so an app that ends in between forgets
     * nothing. Without that place on the disk nothing is queued.
     *
     * A file that can never go is queued past the guard, also one that an older build held: it costs nothing, and its run is
     * what lets its card say why.
     */
    suspend fun pass() = lock.withLock {
        observe()
        val held = prefs.heldIds
        val (refused, sendable) = untranscribed().partition { neverGoes(it.ext, it.sizeBytes, it.durationMs) }
        val new = sendable.filter { it.id !in held && isNew(it) }
        val free = refused.filter { it.id in held || isNew(it) }
        if (new.isEmpty() && free.isEmpty()) return@withLock
        var leftMs = GUARD_MS - autoQueuedMs()
        val (go, wait) = new.partition { r ->
            val costsMs = if (db.transcriptDao().isPaid(deviceId, r.audioSha256, SttParams.query(LANGUAGE))) 0 else r.lengthMs
            (costsMs <= leftMs).also { fits -> if (fits) leftMs -= costsMs }
        }
        if (!prefs.hold(held + wait.map { it.id })) return@withLock
        for (r in go + free) request(r.id, LANGUAGE, true)
        AppLog.event("transcribe.auto", "queued" to go.size + free.size, "held" to wait.size)
    }

    /**
     * What waits for the user's yes: every safe recording without a run that is old or held, in the order of discovery. What can
     * never go is left out as far as the rows can tell; a length that the vault does not know, and an `ogg` file without Opus in
     * it, show only when the job opens the file.
     */
    suspend fun backlog(): List<String> {
        val held = prefs.heldIds
        return untranscribed().filter { (it.id in held || !isNew(it)) && !neverGoes(it.ext, it.sizeBytes, it.durationMs) }.map { it.id }
    }

    /**
     * The user's yes to exactly these [ids] of the [backlog]. One that has got a run since is left alone, so a second yes sends
     * nothing. They leave the held list last: an app that ends in between asks again and loses nothing.
     */
    suspend fun send(ids: Collection<String>) = lock.withLock {
        val open = untranscribed().map { it.id }.toSet()
        val asked = ids.filter { it in open }
        for (id in asked) request(id, LANGUAGE, false)
        prefs.hold(prefs.heldIds - asked.toSet())
    }

    private suspend fun untranscribed(): List<UntranscribedRow> = db.recordingDao().untranscribed(deviceId)

    /** The job's own rule (#c-08-requests), asked of a row. [vaultMs] is never the listed length: the job does not use that one. */
    private fun neverGoes(ext: String, sizeBytes: Long, vaultMs: Long?): Boolean = ext != "ogg" && wholeFileLimit(sizeBytes, vaultMs) != null

    /** What the guard has given out: all that the app queued by itself in the last day, but for what was or will be refused. */
    private suspend fun autoQueuedMs(): Long = db.jobDao().autoQueued(deviceId, clock.nowMs() - GUARD_WINDOW_MS)
        .filter { it.errorKind != JobErrorKind.TOO_LONG.name && !neverGoes(it.ext, it.sizeBytes, it.durationMs) }
        .sumOf { it.lengthMs }

    private fun isNew(r: UntranscribedRow): Boolean {
        val key = prefs.keySinceMs ?: return false
        if (r.sourceKind == SourceKind.IMPORT.name) return r.discoveredAtMs > key
        val both = maxOf(key, prefs.switchOnSinceMs ?: return false)
        // Where the creation time of a Drive file is not known, its arrival stands in its place: that says nothing, so it waits.
        if (r.sourceKind == SourceKind.DRIVE.name && r.recordedAtMs >= r.discoveredAtMs) return false
        return minOf(r.discoveredAtMs, r.recordedAtMs) > both
    }

    /** A condition that holds and has no time gets one; one that no longer holds loses it. A locked store is no answer (D-26). */
    private suspend fun observe() {
        when (key()) {
            is KeyPresence.Present -> if (prefs.keySinceMs == null) prefs.keySinceMs = now()
            KeyPresence.None -> if (prefs.keySinceMs != null) prefs.keySinceMs = null
            KeyPresence.StorageUnavailable -> Unit
        }
        val on = prefs.transcribesNew(isMac)
        if (on && prefs.switchOnSinceMs == null) prefs.switchOnSinceMs = now()
        if (!on && prefs.switchOnSinceMs != null) prefs.switchOnSinceMs = null
    }

    /** Never before what is here already: a clock that ran ahead and was put right would make a whole library new. */
    private suspend fun now(): Long = maxOf(clock.nowMs(), db.recordingDao().latestDiscovery() ?: 0)

    private companion object {
        /** D-05, about US$11.23. A single 30-hour recording fits. */
        const val GUARD_MS = 36 * 3_600_000L
        const val GUARD_WINDOW_MS = 24 * 3_600_000L

        /** Hindi, English and both mixed (D-02). */
        const val LANGUAGE = "multi"
    }
}
