package com.markxailabs.markora.transcribe

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.audio.OggOpusWriter
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.core.Clock
import com.markxailabs.markora.core.Ids
import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.TranscriptChunkEntity
import com.markxailabs.markora.db.TranscriptEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.jobs.JobErrorKind
import com.markxailabs.markora.jobs.JobHandler
import com.markxailabs.markora.jobs.JobOutcome
import com.markxailabs.markora.jobs.JobRunner
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.spansJson
import com.markxailabs.markora.vault.VaultStore
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * Carries out one run (D-01, D-03): the vault file is rebuilt, sent once, its raw answer stored, and only then read into
 * lines. Every step is a row, so a later pass goes on where this one ended and pays for nothing twice.
 *
 * What follows an answer is the outcome table of #c-06-http ([settle]), which has a row for every status. Whether a part may go
 * out again is asked of the [Ledger] in every pass, never of the job's attempts (D-06).
 *
 * One part of any length so far, and a 504 is treated as a lost answer: planning it again, shorter, comes with 03-11.
 */
class TranscribeJob(
    private val db: VaultDatabase,
    private val vault: VaultStore,
    private val client: DeepgramClient,
    private val ledger: Ledger,
    private val assembler: Assembler,
    private val clock: Clock,
    private val partGate: PartGate,
) : JobHandler {
    override suspend fun run(job: JobEntity): JobOutcome = try {
        advance(job)
    } catch (e: EndNotWritten) {
        // The first time it costs no attempt; a disk that never takes it must end the job (#c-05-ledger).
        JobOutcome.Retry(JobErrorKind.NETWORK, countsAsAttempt = e.stillNot, local = true)
    }

    private suspend fun advance(job: JobEntity): JobOutcome {
        val runs = db.transcriptDao()
        val run = checkNotNull(runs.get(job.dedupeKey)) { "a job without its run" }
        if (run.completedAtMs != null) return JobOutcome.Done(run.id)
        db.jobDao().setProgress(job.id, 0, 1, clock.nowMs())
        val part = try {
            runs.parts(run.id).firstOrNull()
                ?: wholeRecording(run).also { ledger.write(RunWrite.PART) { runs.insertPart(it) } }
        } catch (e: IOException) {
            return unusable(e)
        }
        when (val next = ledger.decide(part.payloadKey)) {
            is SendDecision.UseAnswer -> {}
            is SendDecision.Send -> send(run, part, next.resubmitOfId)?.let { return it }
            SendDecision.Wait -> return later()
            is SendDecision.AskUser -> return JobOutcome.Blocked(JobErrorKind.MAYBE_CHARGED)
            is SendDecision.GiveUp -> return JobOutcome.Failed(next.errorKind)
        }
        if (assembler.assemble(run.id) == AssembleResult.UNREADABLE) return JobOutcome.Failed(JobErrorKind.API_CHANGED)
        db.jobDao().setProgress(job.id, 1, 1, clock.nowMs())
        return JobOutcome.Done(run.id)
    }

    /**
     * The plan of the only part. [TranscriptChunkEntity.uploadMs] is the length in whole ms, rounded down like the vault's;
     * the span is rounded up, or a last packet that starts within the cut-off part of a millisecond would not be sent.
     */
    private suspend fun wholeRecording(run: TranscriptEntity): TranscriptChunkEntity {
        val samples = withOgg(run) { it.lastGranule - it.startGranule - it.preSkip }.coerceAtLeast(0)
        val spans = listOf(Span(SpanRole.CORE, 0, (samples + SAMPLES_PER_MS - 1) / SAMPLES_PER_MS))
        return TranscriptChunkEntity(run.id, 0, spansJson(spans), samples / SAMPLES_PER_MS, payloadKey(run.audioSha256, spans, run.params))
    }

    private suspend fun <T> withOgg(run: TranscriptEntity, read: (OggOpusReader) -> T): T = withContext(Dispatchers.IO) {
        val ext = db.audioBlobDao().get(run.audioSha256)?.ext ?: throw IOException("no such audio")
        OggOpusReader(vault.pathFor(run.audioSha256, ext)).use(read)
    }

    /** The same file fails the same way every time, so this is final. */
    private fun unusable(e: IOException): JobOutcome {
        AppLog.event("stt.part", "state" to "UNUSABLE_AUDIO", "error" to e::class.simpleName)
        return JobOutcome.Failed(JobErrorKind.VERIFY_FAILED)
    }

    /** Null when the answer is stored; otherwise how the job's pass ends (#c-06-http). */
    private suspend fun send(run: TranscriptEntity, part: TranscriptChunkEntity, resubmitOfId: String?): JobOutcome? {
        val keyProblem = client.keyProblem()
        // Before the gate: a locked keychain is looked at again every 30 s, and the proof runner's gate writes down money each time.
        if (keyProblem == ListenResult.KeyUnreadable) return LOCKED
        if (!partGate.mayStart(part.uploadMs)) return later()
        if (keyProblem != null) return JobOutcome.Blocked(JobErrorKind.AUTH)
        val ogg = try {
            val spans = Json.decodeFromString<List<Span>>(part.spans)
            withOgg(run) { OggOpusWriter(it).rebuild(spans) }
        } catch (e: IOException) {
            return unusable(e)
        }
        val id = Ids.newV7()
        // No: another job with this audio was faster. The next pass asks the ledger again.
        if (!ledger.open(id, run.recordingId, part.payloadKey, part.uploadMs, resubmitOfId)) return later()
        val startedAt = clock.nowMs()
        val result = try {
            client.listen(run.params, id, UploadBody(ogg.size.toLong(), OGG) { ogg.inputStream() }) {
                ledger.markSent(id, SttPrice.microUsd(part.uploadMs, run.language))
            }
        } catch (e: Exception) { // stopped, or refused by the guard: the request is over, so its row must not look alive
            withContext(NonCancellable) {
                try {
                    ledger.markBroken(id)
                } catch (_: EndNotWritten) {
                    // Kept for the next decision; what stopped the job is what it reports.
                }
            }
            throw e
        }
        // An answer that is here is paid for: closing the app now must not keep it from being stored.
        val outcome = withContext(NonCancellable) { settle(id, result) }
        AppLog.event(
            "stt.part", "part" to part.idx + 1, "result" to result::class.simpleName, "seconds" to part.uploadMs / 1000,
            "bytes" to ogg.size, "wallMs" to clock.nowMs() - startedAt,
        )
        return outcome
    }

    /**
     * Writes the end of a request to its row, then says what the job does: the outcome table of #c-06-http, whose `else` takes
     * every status without a row of its own. How often such a part may go out again is counted by the [Ledger].
     */
    private suspend fun settle(id: String, result: ListenResult): JobOutcome? = when (result) {
        is ListenResult.Answer ->
            if (result.status == 200) {
                ledger.markDone(id, gzip(result.bytes), result.status)
                null
            } else {
                refused(id, result.status, JobErrorKind.API_CHANGED)
            }
        ListenResult.TooLarge -> refused(id, 200, JobErrorKind.API_CHANGED)
        is ListenResult.Http -> when (result.status) {
            429 -> {
                val wait = (result.retryAfterMs ?: JobRunner.BASE_BACKOFF_MS).coerceIn(JobRunner.BASE_BACKOFF_MS, JobRunner.MAX_BACKOFF_MS)
                refused(id, result.status, JobErrorKind.HTTP_4XX, JobOutcome.RateLimited(clock.nowMs() + wait))
            }
            408, 422 -> refused(id, result.status, JobErrorKind.HTTP_4XX, JobOutcome.Retry(JobErrorKind.HTTP_4XX))
            401, 403 -> refused(id, result.status, JobErrorKind.AUTH, JobOutcome.Blocked(JobErrorKind.AUTH))
            402 -> refused(id, result.status, JobErrorKind.NO_CREDIT, JobOutcome.Blocked(JobErrorKind.NO_CREDIT))
            400, 413, 415 -> refused(id, result.status, JobErrorKind.REJECTED_AUDIO)
            // As a lost answer: Deepgram may have done the work. The next pass asks the ledger whether it may go out again.
            504 -> refused(id, result.status, JobErrorKind.HTTP_5XX, JobOutcome.Retry(JobErrorKind.HTTP_5XX, countsAsAttempt = false))
            else -> (Ledger.unnamed(result.status) ?: JobErrorKind.HTTP_4XX).let { refused(id, result.status, it, JobOutcome.Retry(it)) }
        }
        // A lost answer costs no attempt: its re-send is bounded by the rows, not by the backoff.
        ListenResult.Broken -> JobOutcome.Retry(JobErrorKind.NETWORK, countsAsAttempt = !ledger.markBroken(id))
        // The key went away after the look in [send]: the row is open by now, so it is ended.
        ListenResult.NoKey -> refused(id, null, JobErrorKind.AUTH, JobOutcome.Blocked(JobErrorKind.AUTH))
        ListenResult.KeyUnreadable -> refused(id, null, JobErrorKind.NETWORK, LOCKED)
    }

    private suspend fun refused(id: String, status: Int?, error: JobErrorKind, outcome: JobOutcome = JobOutcome.Failed(error)): JobOutcome {
        ledger.markFailed(id, status, error)
        return outcome
    }

    private fun later() = JobOutcome.WaitRemote(clock.nowMs() + WAIT_MS)

    private companion object {
        const val SAMPLES_PER_MS = 48
        const val WAIT_MS = 30_000L
        val OGG = ContentType("audio", "ogg")

        /** The key store cannot be read now: this device's trouble, never "no key" (D-26). */
        val LOCKED = JobOutcome.Retry(JobErrorKind.NETWORK, countsAsAttempt = false, local = true)
    }
}
