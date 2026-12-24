package com.markxailabs.markora.auth

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** P1-WR-12: how a waiting Plaud sign-in ends: by its redirect, by the user coming back, by a newer one, by time. */
class CustomTabsAuthBrowserTest {
    private val answer = mapOf("code" to "c", "state" to "s")

    /** One sign-in whose tab does [whileOpen]; closed afterwards, as PlaudOAuth does. */
    private fun signIn(timeoutMs: Long = 60_000, whileOpen: suspend (String) -> Unit): Map<String, String> = runBlocking {
        withTimeout(5_000) { CustomTabsAuthBrowser(timeoutMs, whileOpen).begin(null).use { it.open("https://example.com/authorize") } }
    }

    private fun failure(timeoutMs: Long = 60_000, whileOpen: suspend (String) -> Unit): String? =
        assertThrows(IOException::class.java) { signIn(timeoutMs, whileOpen) }.message

    @Test
    fun theRedirectCompletesTheWaitingSignInOnce() {
        val got = signIn {
            assertTrue(CustomTabsAuthBrowser.isWaiting)
            assertTrue(CustomTabsAuthBrowser.deliver(answer))
            assertFalse("a replayed redirect finds nothing waiting", CustomTabsAuthBrowser.deliver(answer))
        }
        assertEquals(answer, got)
        assertFalse(CustomTabsAuthBrowser.isWaiting)
    }

    /** After a process death nothing waits: the activity completes the stored sign-in itself. */
    @Test
    fun aRedirectWithNothingWaitingIsNotTaken() {
        assertFalse(CustomTabsAuthBrowser.isWaiting)
        assertFalse(CustomTabsAuthBrowser.deliver(answer))
        assertFalse(CustomTabsAuthBrowser.abandon())
    }

    @Test
    fun comingBackWithoutARedirectEndsTheSignIn() {
        assertEquals("sign-in abandoned", failure { assertTrue(CustomTabsAuthBrowser.abandon()) })
        assertFalse("the late redirect is for the stored sign-in", CustomTabsAuthBrowser.deliver(answer))
    }

    @Test
    fun aRedirectThatNeverComesEndsByTime() {
        assertEquals("sign-in timed out", failure(timeoutMs = 50) { })
        assertFalse(CustomTabsAuthBrowser.isWaiting)
    }

    @Test
    fun aTabThatCannotOpenLeavesNothingWaiting() {
        assertEquals("no browser installed", failure { throw IOException("no browser installed") })
        assertFalse(CustomTabsAuthBrowser.isWaiting)
    }

    @Test
    fun aNewSignInReplacesTheOldOneAndKeepsItsRedirect() = runBlocking {
        supervisorScope {
            val browser = CustomTabsAuthBrowser(60_000) { }
            val old = async(start = CoroutineStart.UNDISPATCHED) { browser.begin(null).use { it.open("https://example.com/1") } }
            val new = async(start = CoroutineStart.UNDISPATCHED) { browser.begin(null).use { it.open("https://example.com/2") } }
            withTimeout(5_000) { old.join() }
            assertTrue(runCatching { old.await() }.exceptionOrNull() is IOException)
            assertTrue("closing the old one must not drop the new one", CustomTabsAuthBrowser.deliver(answer))
            assertEquals(answer, withTimeout(5_000) { new.await() })
        }
    }
}
