package com.markxailabs.markora.vault

import kotlin.test.Test
import kotlin.test.assertEquals

class VaultStateTest {
    private val sha = "a".repeat(64)

    private fun derive(
        sha: String? = null,
        lost: Long? = null,
        decode: String? = null,
        job: String? = null,
        phase: String? = null,
        kind: String? = null,
    ) = deriveVaultState(sha, lost, decode, job, phase, kind)

    @Test fun runningDownloadIsDownloading() = assertEquals(VaultState.DOWNLOADING, derive(job = "RUNNING", phase = "DOWNLOADING"))

    @Test fun runningResolvingOrNoPhaseIsDownloading() {
        assertEquals(VaultState.DOWNLOADING, derive(job = "RUNNING", phase = "RESOLVING"))
        assertEquals(VaultState.DOWNLOADING, derive(job = "RUNNING"))
    }

    @Test fun runningVerifyOrCommitIsVerifying() {
        assertEquals(VaultState.VERIFYING, derive(job = "RUNNING", phase = "VERIFYING"))
        assertEquals(VaultState.VERIFYING, derive(job = "RUNNING", phase = "COMMITTING"))
    }

    @Test fun verifyFailedIsDamaged() = assertEquals(VaultState.DAMAGED, derive(job = "FAILED", kind = "VERIFY_FAILED"))

    @Test fun damagedOutranksMissing() =
        assertEquals(VaultState.DAMAGED, derive(sha = sha, lost = 1L, job = "FAILED", kind = "VERIFY_FAILED"))

    @Test fun storedButLostIsMissing() = assertEquals(VaultState.MISSING, derive(sha = sha, lost = 1L))

    @Test fun missingOutranksRequeuedJob() = assertEquals(VaultState.MISSING, derive(sha = sha, lost = 1L, job = "QUEUED"))

    @Test fun storedUnplayableIsCantPlayHere() =
        assertEquals(VaultState.CANT_PLAY_HERE, derive(sha = sha, decode = "UNPLAYABLE_HERE"))

    @Test fun storedNoJobIsSafe() {
        assertEquals(VaultState.SAFE, derive(sha = sha))
        assertEquals(VaultState.SAFE, derive(sha = sha, decode = "PLAYABLE", job = "DONE"))
    }

    /** P4-WR-01: the audio came back another way (imported again, or by a twin); its old job stays as it ended. */
    @Test fun storedAndPresentIsSafeWhateverItsOldJobSays() {
        for (job in listOf("FAILED", "BLOCKED", "QUEUED", "RUNNING", "WAITING_REMOTE")) {
            assertEquals(VaultState.SAFE, derive(sha = sha, job = job, kind = "VERIFY_FAILED"), "job=$job")
            assertEquals(VaultState.CANT_PLAY_HERE, derive(sha = sha, decode = "UNPLAYABLE_HERE", job = job), "job=$job")
        }
        assertEquals(VaultState.SAFE, derive(sha = sha, job = "FAILED", kind = "NETWORK"))
    }

    @Test fun waitingRemoteIsWaitingForPlaud() = assertEquals(VaultState.WAITING_FOR_PLAUD, derive(job = "WAITING_REMOTE"))

    @Test fun blockedIsPaused() = assertEquals(VaultState.PAUSED, derive(job = "BLOCKED", kind = "DISK_FULL"))

    @Test fun otherFailuresNeedAttention() {
        for (k in listOf("NETWORK", "HTTP_4XX", "HTTP_5XX", "URL_EXPIRED", "AUTH", "API_CHANGED", null)) {
            assertEquals(VaultState.NEEDS_ATTENTION, derive(job = "FAILED", kind = k), "kind=$k")
        }
    }

    @Test fun queuedOrNothingIsWaiting() {
        assertEquals(VaultState.WAITING, derive(job = "QUEUED"))
        assertEquals(VaultState.WAITING, derive())
        assertEquals(VaultState.WAITING, derive(job = "DONE"))
    }

    @Test fun unplayableButNotStoredIsWaiting() =
        assertEquals(VaultState.WAITING, derive(decode = "UNPLAYABLE_HERE"))
}
