package com.markxailabs.markora

import com.markxailabs.markora.work.WakeWorker
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

/** P1-WR-12: the host's decisions at its trust boundary: the sign-in redirect, a share before consent, the worker. */
class HostGatesTest {
    private fun redirect(
        action: String? = "android.intent.action.VIEW",
        scheme: String? = "com.markxailabs.markora",
        path: String? = "/oauth/callback",
        accepted: Boolean = true,
    ) = redirectOf(action, scheme, path, accepted)

    @Test
    fun onlyTheExactRedirectReachesTheSignIn() {
        assertEquals(Redirect.SIGN_IN, redirect())
        for (action in listOf("android.intent.action.SEND", "android.intent.action.MAIN", null)) assertEquals("$action", Redirect.NOT_OURS, redirect(action = action))
        for (scheme in listOf("https", "COM.MARKXAILABS.MARKORA", "com.markxailabs.markora.dev", "", null)) {
            assertEquals("$scheme", Redirect.NOT_OURS, redirect(scheme = scheme))
        }
        for (path in listOf("/oauth/callback/", "/oauth/callback/x", "/oauth", "/", "", null)) assertEquals("$path", Redirect.NOT_OURS, redirect(path = path))
    }

    @Test
    fun aRedirectBeforeConsentIsSwallowedUnread() {
        assertEquals(Redirect.BEFORE_CONSENT, redirect(accepted = false))
        assertEquals("still not ours", Redirect.NOT_OURS, redirect(path = "/other", accepted = false))
    }

    @Test
    fun aShareWaitsForConsentAndIsTakenOnce() {
        val share = HeldShare<String>()
        assertTrue(share.isEmpty)
        assertNull(share.take(accepted = true))
        share.hold("first")
        assertNull(share.take(accepted = false))
        assertFalse("a recreated activity must read it again", share.isEmpty)
        share.hold("second")
        assertEquals("second", share.take(accepted = true))
        assertTrue(share.isEmpty)
        assertNull("never imported twice", share.take(accepted = true))
    }

    /** D-16: leaving the app is leaving the line. [coroutineScope] stands for the app's scope and waits for what was handed to it. */
    @Test
    fun aPauseSavesTheDraft() = runBlocking {
        var flushed = 0
        coroutineScope { saveDraftOnPause(accepted = false, this) { flushed++ } }
        assertEquals("before consent the graph is not asked for", 0, flushed)
        coroutineScope {
            saveDraftOnPause(accepted = true, this) { flushed++ }
            assertEquals("the pause does not wait for the disk", 0, flushed)
        }
        assertEquals(1, flushed)
    }

    @Test
    fun theWorkerTouchesNothingBeforeConsent() = runBlocking {
        var woken = 0
        WakeWorker.wakeIfConsented(accepted = false) { woken++ }
        assertEquals(0, woken)
        WakeWorker.wakeIfConsented(accepted = true) { woken++ }
        assertEquals(1, woken)
    }

    /** WorkManager stops a worker at about 10 minutes; a pass that outlasts the limit ends the wait, not the worker. */
    @Test
    fun theWorkerStopsWaitingAtItsLimit() = runBlocking {
        withTimeout(5_000) { WakeWorker.wakeIfConsented(accepted = true, limit = 50.milliseconds) { awaitCancellation() } }
    }
}
