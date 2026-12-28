package com.markxailabs.markora.drive

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** P1-WR-07: the user's "Disconnect Google Drive" outlives a failed revoke, a running import and a restart. */
class DriveConnectionTest {
    /** The stored flag: it outlives the process, the connection does not. */
    private var stored = false
    private fun appStart() = DriveConnection({ stored }, { stored = it })

    @Test
    fun aDisconnectWhoseRevokeFailedOfflineSurvivesARestart() {
        val first = appStart().apply { granted() }
        assertThrows(IOException::class.java) { runBlocking { first.disconnect { throw IOException("offline") } } }
        assertEquals(DriveAuthState.Disconnected, first.state.value)

        val next = appStart()
        assertTrue(next.disconnectedByUser)
        assertFalse("Google still has the grant; it must not count", next.silent(DriveAuthState.Connected))
        assertEquals(DriveAuthState.Disconnected, next.state.value)
    }

    @Test
    fun anImportRunningDuringTheDisconnectCannotUndoIt() = runBlocking {
        val c = appStart().apply { granted() }
        c.disconnect { assertFalse(c.silent(DriveAuthState.Connected)) }
        assertFalse(c.silent(DriveAuthState.Connected))
        assertEquals(DriveAuthState.Disconnected, c.state.value)
    }

    @Test
    fun onlyANewGrantFromTheUserConnectsAgain() = runBlocking {
        val c = appStart()
        c.disconnect { }
        c.refused() // reconnected, but the drive.file box was unticked
        assertTrue(c.disconnectedByUser)
        c.granted()
        assertFalse(c.disconnectedByUser)
        assertTrue(appStart().silent(DriveAuthState.Connected))
        assertEquals(DriveAuthState.Connected, c.state.value)
    }

    /** Never connected reads "not connected", not "reconnect"; a lost grant reads "reconnect". */
    @Test
    fun aSilentAnswerThatNeedsTheUser() {
        val c = appStart()
        assertTrue(c.silent(DriveAuthState.NeedsReconnect))
        assertEquals(DriveAuthState.Disconnected, c.state.value)
        c.silent(DriveAuthState.Connected)
        c.silent(DriveAuthState.NeedsReconnect)
        assertEquals(DriveAuthState.NeedsReconnect, c.state.value)
    }

    @Test
    fun revokedIsLoggedOnlyWhenTheRevokeRan() = runBlocking {
        val revoked = mutableListOf<String>()
        assertEquals("LOCAL_ONLY", revokeGrant<String>(null) { revoked += it })
        assertEquals(emptyList<String>(), revoked)
        assertEquals("REVOKED", revokeGrant("account") { revoked += it })
        assertEquals(listOf("account"), revoked)
    }
}
