package com.markxailabs.markora.jobs

import com.markxailabs.markora.db.JobEntity
import com.markxailabs.markora.db.RecordingEntity
import com.markxailabs.markora.db.VaultDatabase
import com.markxailabs.markora.db.openVaultDatabase
import com.markxailabs.markora.fakes.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * C-05 leases (P5-WR-07): one job is never run by two runners at once. A runner keeps its lease for as long as its
 * handler runs, one that lost it cannot write the job's result, and of two that claim together exactly one wins.
 */
class JobRunnerTest {
    private val clock = TestClock()
    private val db: VaultDatabase = openVaultDatabase(createTempDirectory("jobs").resolve("vault.db"))
    private val dao = db.jobDao()

    @AfterTest fun close() = db.close()

    private suspend fun enqueue(id: String): JobEntity {
        db.recordingDao().insertIgnore(
            RecordingEntity(
                id = id, sourceKind = "PLAUD", sourceAccountId = null, sourceKey = id, title = "Fixture", userTitle = null,
                userTitleHlc = null, recordedAtMs = 1, durationMs = 1_000, audioVariant = "AUDIO", audioSha256 = null,
                duplicateOfId = null, folderId = null, folderHlc = null, sourceUpdatedAtMs = null, sourceSchemaVersion = null,
                sourceMetaJson = null, plaudContentTypes = null, missedListCount = 0, remoteGoneAtMs = null, discoveredAtMs = 1,
            ),
        )
        dao.enqueue(KIND, id, clock.now)
        return job(id)
    }

    private suspend fun job(id: String): JobEntity = assertNotNull(dao.byDedupe(KIND, id))

    private fun runner(owner: String, handler: JobHandler) = JobRunner(db, mapOf(JobKind.DOWNLOAD_AUDIO to handler), clock, owner)

    /**
     * A download longer than the 5-minute lease. The virtual clock runs the 60 s renewals; between them [clock] moves
     * 200 s at a time, so the handler ends 10 minutes in. Without renewal the second runner would take the job.
     */
    @Test
    fun aLongRunKeepsItsLease() = runTest {
        enqueue("a")
        val claimedAt = clock.now
        val stolen = CopyOnWriteArrayList<String>()
        val second = runner("second") { stolen += it.dedupeKey; JobOutcome.Done("second") }
        runner("first") {
            assertEquals(claimedAt + LEASE_MS, job("a").leaseUntilMs)
            repeat(3) {
                clock.now += 200_000
                var polls = 0
                while (job("a").leaseUntilMs != clock.now + LEASE_MS) {
                    assertTrue(++polls < 600, "the lease was not renewed within 10 minutes")
                    delay(1_000)
                }
                second.runDue()
            }
            JobOutcome.Done("first")
        }.runDue()
        assertEquals(emptyList(), stolen, "a second runner ran a job that was still running")
        assertEquals(listOf("DONE", "first", null, null), job("a").let { listOf(it.state, it.resultRef, it.leaseOwner, it.leaseUntilMs) })
    }

    /** The first runner stalls past its lease, a second one takes the job and ends it; the first one's late result is dropped. */
    @Test
    fun aStaleRunnersResultIsDropped() = runBlocking {
        enqueue("a")
        val second = runner("second") { JobOutcome.Done("second") }
        var ended: JobEntity? = null
        runner("first") {
            clock.now += LEASE_MS + 1
            second.runDue()
            ended = job("a")
            clock.now += 1
            JobOutcome.Failed(JobErrorKind.VERIFY_FAILED)
        }.runDue()
        assertEquals("DONE" to "second", ended!!.let { it.state to it.resultRef }, "control: the second runner took the expired lease")
        assertEquals(ended, job("a"), "the stale runner wrote the job's row")
    }

    /** The same rule in the queries: only the lease holder can renew or end a run. */
    @Test
    fun onlyTheHolderRenewsAndFinishes() = runBlocking {
        val a = enqueue("a")
        assertEquals(1, dao.claim(a.id, "holder", clock.now, clock.now + LEASE_MS))
        val held = job("a")
        suspend fun finish(owner: String) =
            dao.finish(a.id, owner, "FAILED", 1, clock.now, JobErrorKind.NETWORK.name, null, null, clock.now + 1)
        assertEquals(0, dao.renewLease(a.id, "stale", clock.now + 2 * LEASE_MS))
        assertEquals(0, finish("stale"))
        assertEquals(0, dao.claim(a.id, "stale", clock.now + LEASE_MS, clock.now + 2 * LEASE_MS), "the lease's last millisecond is the holder's")
        assertEquals(held, job("a"))

        assertEquals(1, dao.renewLease(a.id, "holder", clock.now + 2 * LEASE_MS))
        assertEquals(clock.now + 2 * LEASE_MS, job("a").leaseUntilMs)
        assertEquals(1, finish("holder"))
        assertEquals(0, dao.renewLease(a.id, "holder", clock.now + 3 * LEASE_MS), "a finished run has no lease to renew")
        assertEquals("FAILED", job("a").state)
    }

    /** Four runners reach for each job at the same moment: exactly one gets it. */
    @Test
    fun parallelClaimsHaveOneWinner() = runBlocking {
        repeat(25) { n ->
            val id = enqueue("job$n").id
            val start = CyclicBarrier(RUNNERS)
            val won = coroutineScope {
                (1..RUNNERS).map { r -> async(Dispatchers.IO) { start.await(); dao.claim(id, "r$r", clock.now, clock.now + LEASE_MS) } }.awaitAll()
            }
            assertEquals(1, won.sum(), "claims that won: $won")
            assertEquals("r${won.indexOf(1) + 1}", dao.get(id)?.leaseOwner, "the row names the winner")
        }
    }

    /** Whole runners in parallel (an app and a worker): every job runs once. */
    @Test
    fun parallelRunnersRunEachJobOnce() = runBlocking {
        val ids = (10..29).map { "job$it" }.onEach { enqueue(it) }
        val ran = CopyOnWriteArrayList<String>()
        coroutineScope {
            (1..RUNNERS).map { r -> async(Dispatchers.IO) { runner("r$r") { ran += it.dedupeKey; JobOutcome.Done("r$r") }.runDue() } }.awaitAll()
        }
        assertEquals(ids, ran.sorted())
        assertEquals(setOf("DONE"), ids.map { job(it).state }.toSet())
    }

    private companion object {
        val KIND = JobKind.DOWNLOAD_AUDIO.name
        const val LEASE_MS = 300_000L // C-05
        const val RUNNERS = 4
    }
}
