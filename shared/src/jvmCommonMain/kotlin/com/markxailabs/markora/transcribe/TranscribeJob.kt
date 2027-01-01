package com.markxailabs.markora.transcribe

import com.markxailabs.markora.audio.OggOpusReader
import com.markxailabs.markora.audio.OggOpusWriter
import com.markxailabs.markora.audio.mp3LengthMs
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
import com.markxailabs.markora.transcript.CORE_MS
import com.markxailabs.markora.transcript.Span
import com.markxailabs.markora.transcript.SpanRole
import com.markxailabs.markora.transcript.SttPrice
import com.markxailabs.markora.transcript.UNKNOWN_LENGTH_MS
import com.markxailabs.markora.transcript.halved
import com.markxailabs.markora.transcript.partsTotal
import com.markxailabs.markora.transcript.planNext
import com.markxailabs.markora.transcript.spansJson
import com.markxailabs.markora.transcript.wholeFileLimit
import com.markxailabs.markora.vault.VaultStore
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Carries out one run (D-01, D-03, D-07), part by part: a stretch of the vault file is planned, rebuilt and sent once, its raw
 * answer stored, and only then comes the next. When all are answered they are read into lines. Every step is a row, so a
 * later pass goes on where this one ended and pays for nothing twice.
 *
 * What follows an answer is the outcome table of #c-06-http ([settle]), which has a row for every status. Whether a part may go
 * out again is asked of the [Ledger] in every pass, never of the job's attempts (D-06). A part that took Deepgram too long
 * (504) goes out again with half of its own new audio, and the parts after it follow on from there.
 *
 * Only Ogg/Opus can be cut here. Every other recording goes up as the vault file is, in one part; one that is too long or too
 * large for that is refused before it has a plan (D-03).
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
    override suspend fun run(job: JobEntity): JobOutcome {
        val run = checkNotNull(db.transcriptDao().get(job.dedupeKey)) { "a job without its run" }
        if (run.completedAtMs != null) return JobOutcome.Done(run.id)
        val pass = Pass(job, run)
        val outcome = try {
            pass.advance()
        } catch (e: EndNotWritten) {
            // The first time it costs no attempt; a disk that never takes it must end the job (#c-05-ledger).
            JobOutcome.Retry(JobErrorKind.NETWORK, countsAsAttempt = e.stillNot, local = true)
        } catch (e: UnusableAudio) { // the same file fails the same way every time, so this is final
            AppLog.event("stt.part", "state" to "UNUSABLE_AUDIO", "error" to e.cause::class.simpleName)
            JobOutcome.Failed(JobErrorKind.VERIFY_FAILED)
        } finally {
            pass.audio?.close()
        }
        return if (pass.finishedAPart && outcome is JobOutcome.Retry) outcome.copy(madeProgress = true) else outcome
    }

    private class UnusableAudio(override val cause: IOException) : Exception()

    /** One pass of the job over one run. */
    private class Pass(val job: JobEntity, val run: TranscriptEntity) {
        /** Open from the first moment it is needed: a pass that only waits does not read hours of audio. */
        var audio: Audio? = null
        var finishedAPart = false
    }

    private suspend fun Pass.advance(): JobOutcome {
        val runs = db.transcriptDao()
        while (true) {
            val parts = runs.parts(run.id)
            if (parts.isEmpty() && openAudio().tooLong) return JobOutcome.Failed(JobErrorKind.TOO_LONG)
            val unpaid = parts.firstOrNull { ledger.decide(it.payloadKey) !is SendDecision.UseAnswer }
            val part = unpaid ?: partAfter(parts)?.also {
                ledger.write(RunWrite.PART) { runs.insertPart(it) }
                showProgress()
            } ?: break
            when (val next = ledger.decide(part.payloadKey)) {
                is SendDecision.UseAnswer -> {} // a run with the same audio has paid for it (D-02)
                is SendDecision.Send -> {
                    send(part, next.resubmitOfId)?.let { return it }
                    finishedAPart = true
                }
                is SendDecision.Replanned -> takeOver(part, next.payloadKey)
                SendDecision.Wait -> return later()
                is SendDecision.AskUser -> return JobOutcome.Blocked(JobErrorKind.MAYBE_CHARGED)
                is SendDecision.GiveUp -> return JobOutcome.Failed(next.errorKind)
            }
        }
        showProgress()
        if (assembler.assemble(run.id, openAudio().wholeMs) == AssembleResult.UNREADABLE) return JobOutcome.Failed(JobErrorKind.API_CHANGED)
        return JobOutcome.Done(run.id)
    }

    /** The parts that are answered, of all there will be, those without a plan included. */
    private suspend fun Pass.showProgress() {
        val parts = db.transcriptDao().parts(run.id)
        val answered = parts.count { ledger.decide(it.payloadKey) is SendDecision.UseAnswer }
        db.jobDao().setProgress(job.id, answered.toLong(), parts.size + partsAfter(parts).toLong(), clock.nowMs())
    }

    private suspend fun Pass.partsAfter(parts: List<TranscriptChunkEntity>): Int {
        val audio = openAudio()
        return when {
            audio.ogg == null -> if (parts.isEmpty()) 1 else 0
            parts.isNotEmpty() && endOf(parts) >= audio.lengthMs -> 0
            else -> partsTotal(endOf(parts), audio.lengthMs, CORE_MS)
        }
    }

    /** Where the plan ends so far. */
    private fun endOf(parts: List<TranscriptChunkEntity>): Long = parts.lastOrNull()?.let { spansOf(it).last().srcEndMs } ?: 0

    /**
     * The plan of the next part, or null when [parts] reach the end. [TranscriptChunkEntity.uploadMs] counts the recording's
     * length in whole ms, rounded down like the vault's; the last span is rounded up, or a last packet that starts within the
     * cut-off part of a millisecond would not be sent.
     */
    private suspend fun Pass.partAfter(parts: List<TranscriptChunkEntity>): TranscriptChunkEntity? {
        if (partsAfter(parts) == 0) return null
        val audio = openAudio()
        if (audio.ogg == null) return part(run, 0, listOf(Span(SpanRole.CORE, 0, audio.lengthMs))).copy(uploadMs = audio.uploadMs)
        val spans = planNext(parts.size, endOf(parts), audio.lengthMs, CORE_MS, emptyList())
        val planned = part(run, parts.size, spans)
        val core = spans.last()
        if (core.srcEndMs < audio.lengthMs) return planned
        return part(run, parts.size, spans.dropLast(1) + core.copy(srcEndMs = audio.endMs)).copy(uploadMs = planned.uploadMs)
    }

    private fun part(run: TranscriptEntity, idx: Int, spans: List<Span>) = TranscriptChunkEntity(
        run.id, idx, spansJson(spans), spans.sumOf { it.srcEndMs - it.srcStartMs }, payloadKey(run.audioSha256, spans, run.params),
    )

    private fun spansOf(part: TranscriptChunkEntity): List<Span> = Json.decodeFromString(part.spans)

    /** Another run with this audio planned the part again, shorter: this one goes on with the same plan, so with the same answers. */
    private suspend fun Pass.takeOver(part: TranscriptChunkEntity, payloadKey: String) {
        val runs = db.transcriptDao()
        val plan = checkNotNull(runs.partWithKey(payloadKey)) { "a request for a part that no run has" }
        ledger.write(RunWrite.PART) {
            check(runs.replanPart(run.id, part.idx, part.payloadKey, plan.spans, plan.uploadMs, plan.payloadKey) == 1) { "the part has another plan" }
        }
        showProgress()
    }

    /**
     * The vault file of a run. [ogg] is null when it is not Ogg/Opus. Then [storedMs] is the length in the vault's row, which a header
     * or a decoder may have said, and [countedMs] the one that was counted in the file just now (#c-04-spans).
     */
    private class Audio(
        val path: Path, val type: ContentType, val ogg: OggOpusReader?, storedMs: Long?, private val countedMs: Long?, sizeBytes: Long,
    ) : Closeable {
        private val samples = ogg?.let { (it.lastGranule - it.startGranule - it.preSkip).coerceAtLeast(0) }

        /** Where the plan ends. Of a whole file it is the stored length, right or wrong: another one would be another payload key. */
        val lengthMs: Long = samples?.div(SAMPLES_PER_MS) ?: storedMs ?: countedMs ?: UNKNOWN_LENGTH_MS

        /** How much goes up and is paid. */
        val uploadMs: Long = if (ogg == null) countedMs ?: lengthMs else lengthMs

        /** What [Assembler.assemble] asks of a file that goes up whole. */
        val wholeMs: Long? = if (ogg == null) countedMs ?: 0 else null

        /** It can only go up whole, and it is more than that allows (D-03), by its real length or by the one that the user was shown. */
        val tooLong = ogg == null && wholeFileLimit(sizeBytes, maxOf(lengthMs, uploadMs)) != null

        /** [lengthMs] rounded up. */
        val endMs: Long = samples?.let { (it + SAMPLES_PER_MS - 1) / SAMPLES_PER_MS } ?: lengthMs

        /** More than nine tenths are missing: what would be sent and paid is filling (#c-04-spans). */
        val almostEmpty = ogg != null && ogg.heldSamples * 10 < checkNotNull(samples)

        fun body(spans: List<Span>): UploadBody =
            if (ogg == null) UploadBody(Files.size(path), type) { Files.newInputStream(path) }
            else OggOpusWriter(ogg).rebuild(spans).let { bytes -> UploadBody(bytes.size.toLong(), OGG) { bytes.inputStream() } }

        override fun close() = ogg?.close() ?: Unit
    }

    private suspend fun Pass.openAudio(): Audio = audio ?: readAudio {
        val blob = db.audioBlobDao().get(run.audioSha256) ?: throw IOException("no such audio")
        val path = vault.pathFor(run.audioSha256, blob.ext)
        val ogg = try {
            if (blob.ext == "ogg") OggOpusReader(path) else null
        } catch (_: OggOpusReader.NotOpus) {
            null
        }
        // One that is over the size is not read through for a length that changes nothing.
        val countedMs = if (blob.ext == "mp3" && wholeFileLimit(blob.sizeBytes, null) == null) mp3LengthMs(path) else null
        Audio(path, ContentType.parse(blob.mime), ogg, blob.durationMs?.takeIf { it > 0 }, countedMs, blob.sizeBytes)
    }.also {
        audio = it
        if (it.almostEmpty) throw UnusableAudio(IOException("more than nine tenths of the audio are missing"))
    }

    private suspend fun <T> readAudio(read: suspend () -> T): T = try {
        withContext(Dispatchers.IO) { read() }
    } catch (e: IOException) {
        throw UnusableAudio(e)
    }

    /** Null when the answer is stored; otherwise how the job's pass ends (#c-06-http). */
    private suspend fun Pass.send(planned: TranscriptChunkEntity, resubmitOfId: String?): JobOutcome? {
        val keyProblem = client.keyProblem()
        // Before the gate: a locked keychain is looked at again every 30 s, and the proof runner's gate writes down money each time.
        if (keyProblem == ListenResult.KeyUnreadable) return LOCKED
        // After a timeout the same upload would most likely time out again. What cannot be cut goes out as it is.
        val timeout = resubmitOfId?.takeIf { ledger.timedOut(it, planned.payloadKey) && openAudio().ogg != null }
        val shorter = timeout?.let { halved(spansOf(planned)) }
        val part = shorter?.let { part(run, planned.idx, it) } ?: planned
        if (!partGate.mayStart(part.uploadMs)) return later()
        if (keyProblem != null) return JobOutcome.Blocked(JobErrorKind.AUTH)
        val audio = openAudio()
        val body = readAudio { audio.body(spansOf(part)) }
        val id = Ids.newV7()
        val opened = if (shorter == null) ledger.open(id, run.recordingId, part.payloadKey, part.uploadMs, resubmitOfId)
        else ledger.replanAndOpen(id, run.recordingId, planned, shorter, part.payloadKey, checkNotNull(timeout))
        // No: another job with this audio was faster. The next pass asks the ledger again.
        if (!opened) return later()
        val startedAt = clock.nowMs()
        val result = try {
            showProgress() // a new plan has more parts, and a killed app may not have come to say so
            client.listen(run.params, id, body) { ledger.markSent(id, SttPrice.microUsd(part.uploadMs, run.language)) }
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
            "bytes" to body.length, "wallMs" to clock.nowMs() - startedAt,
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
