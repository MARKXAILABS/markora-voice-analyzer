package com.markxailabs.markora

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P1-WR-04: an external redirect must not reach the graph before consent (D-26, LEGAL-01). */
class ConsentGateTest {
    @Test
    fun aRedirectBeforeConsentDoesNotWaitOnTheGraph() = assertFalse(mayAskForNotifications(accepted = false, sdk = 33) { false })

    @Test
    fun afterConsentItAsksOnceOnAndroid13AndLater() {
        assertTrue(mayAskForNotifications(accepted = true, sdk = 33) { false })
        assertFalse(mayAskForNotifications(accepted = true, sdk = 33) { true })
        assertFalse(mayAskForNotifications(accepted = true, sdk = 32) { false })
    }
}
