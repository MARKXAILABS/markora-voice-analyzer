package com.markxailabs.markora.player

import androidx.media3.session.SessionResult
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Who may switch skip silence (T-03-10-1). Any app on the phone may join a media session, and Media3 passes on the
 * package name it claims, with a second value that says whether the system confirmed it.
 */
class SkipSilenceCommandTest {
    private val own = "own.app"

    @Test
    fun foreignPackageGetsNoCommand() {
        assertEquals(emptyList<String>(), offeredCommands("other.app", nameVerified = true, own))
        assertEquals(emptyList<String>(), offeredCommands("own.app.fake", nameVerified = true, own))
    }

    /** Asked for again when the command comes: a controller can send one it was never offered. */
    @Test
    fun foreignCommandRefused() =
        assertEquals(SessionResult.RESULT_ERROR_PERMISSION_DENIED, commandResult("other.app", nameVerified = true, own, SKIP_SILENCE))

    @Test
    fun ownPackageAccepted() {
        assertEquals(listOf(SKIP_SILENCE), offeredCommands(own, nameVerified = true, own))
        assertEquals(SessionResult.RESULT_SUCCESS, commandResult(own, nameVerified = true, own, SKIP_SILENCE))
    }

    @Test
    fun unverifiedNameRefused() {
        assertEquals(emptyList<String>(), offeredCommands(own, nameVerified = false, own))
        assertEquals(SessionResult.RESULT_ERROR_PERMISSION_DENIED, commandResult(own, nameVerified = false, own, SKIP_SILENCE))
    }

    @Test
    fun anyOtherCommandIsUnknown() =
        assertEquals(SessionResult.RESULT_ERROR_NOT_SUPPORTED, commandResult(own, nameVerified = true, own, "something_else"))
}
