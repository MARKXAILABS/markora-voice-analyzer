package com.markxailabs.markora.drive

import android.app.Activity
import androidx.activity.result.ActivityResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/** P1-WR-08: waiting for Google's consent or Picker screen always ends, and what was picked is never lost. */
class DriveResolutionTest {
    private val ok = ActivityResult(Activity.RESULT_OK, null)

    private fun reasonOf(timeout: Duration, whileOpen: suspend () -> Unit): String = runBlocking {
        withTimeout(5_000) {
            try {
                AndroidDriveAuth.awaitReply(timeout, whileOpen)
                "answered"
            } catch (e: DriveAuthError) {
                e.reason
            }
        }
    }

    @Test
    fun theAnswerEndsTheWait() = runBlocking {
        assertSame(ok, withTimeout(5_000) { AndroidDriveAuth.awaitReply(1.minutes) { assertTrue(AndroidDriveAuth.deliver(ok)) } })
        assertFalse("nothing waits any more", AndroidDriveAuth.deliver(ok))
    }

    @Test
    fun aScreenThatNeverAnswersEndsByItself() {
        assertEquals("timed-out", reasonOf(50.milliseconds) { })
        assertFalse("an answer after that is a late one", AndroidDriveAuth.deliver(ok))
    }

    @Test
    fun theAppSwipedAwayEndsTheWait() {
        assertEquals("cancelled", reasonOf(1.minutes) { assertTrue(AndroidDriveAuth.abandon()) })
        assertFalse(AndroidDriveAuth.abandon())
    }

    @Test
    fun aSecondScreenEndsTheFirstWait() = runBlocking {
        supervisorScope {
            val first = async(start = CoroutineStart.UNDISPATCHED) { AndroidDriveAuth.awaitReply(1.minutes) { } }
            val second = async(start = CoroutineStart.UNDISPATCHED) { AndroidDriveAuth.awaitReply(1.minutes) { } }
            withTimeout(5_000) { first.join() }
            assertTrue(first.isCancelled)
            assertTrue(AndroidDriveAuth.deliver(ok))
            assertSame(ok, second.await())
        }
    }

    /** After a process death the picks go through the inbox's own pick path, with no second Picker. */
    @Test
    fun latePicksAreHandedOverWithoutAskingAgain() = runBlocking {
        val google = object : DriveAuth {
            override val state = MutableStateFlow(DriveAuthState.Connected)
            override suspend fun connect() = fail("no screen may open")
            override suspend fun bearer() = "token"
            override suspend fun disconnect() = fail("not asked for")
            override suspend fun pick(allowMultiple: Boolean, allowFolders: Boolean, mimeTypes: List<String>): List<String> =
                throw AssertionError("a second Picker opened")
        }
        val late = alreadyPicked(google, listOf("a", "b"))
        assertEquals(listOf("a", "b"), late.pick(allowMultiple = true, allowFolders = false, mimeTypes = emptyList()))
        assertEquals("the files are fetched with the real grant", "token", late.bearer())
    }
}
