package com.markxailabs.markora.drive

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * D-19 / C-14 pure mapping of Play services authorization results (JVM, no device): the background `bearer()`
 * state and the Picker's ids. The Activity-driven connect / pick wiring is proven on the Fold in 02-18.
 */
class AndroidDriveAuthTest {
    private val other = "https://www.googleapis.com/auth/userinfo.email"

    @Test fun grantedConnected() =
        assertEquals(DriveAuthState.Connected, driveStateFor(listOf(other, DRIVE_FILE_SCOPE), hasResolution = false))

    @Test fun scopeUnticked() {
        assertEquals(DriveAuthState.NeedsReconnect, driveStateFor(listOf(other), hasResolution = false))
        assertEquals(DriveAuthState.NeedsReconnect, driveStateFor(emptyList(), hasResolution = false))
        // A look-alike is not drive.file.
        assertEquals(DriveAuthState.NeedsReconnect, driveStateFor(listOf("$DRIVE_FILE_SCOPE.readonly"), hasResolution = false))
    }

    /** The background path never launches a resolution: a pending one means the user must reconnect. */
    @Test fun needsResolution() {
        assertEquals(DriveAuthState.NeedsReconnect, driveStateFor(listOf(DRIVE_FILE_SCOPE), hasResolution = true))
        assertEquals(DriveAuthState.NeedsReconnect, driveStateFor(emptyList(), hasResolution = true))
    }

    @Test fun pickedIdsParsed() {
        assertEquals(listOf("a", "b"), pickedIds(mapOf("picked_file_ids" to "a,b")::get))
        assertEquals(emptyList<String>(), pickedIds(emptyMap<String, String>()::get))
        assertEquals(emptyList<String>(), pickedIds(mapOf("picked_file_ids" to "")::get))
        // Only Drive-id-shaped values survive; they go into URLs later.
        assertEquals(listOf("1AbC_d-9", "x"), pickedIds(mapOf("picked_file_ids" to " 1AbC_d-9 ,../etc, x,")::get))
    }
}
