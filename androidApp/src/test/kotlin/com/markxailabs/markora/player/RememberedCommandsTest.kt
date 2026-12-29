package com.markxailabs.markora.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** A choice made while the player's controller still connects (a cold start takes a second or more) is not lost. */
class RememberedCommandsTest {
    /** What the service got. As in [AndroidPlayer], a command sent before there is a controller goes nowhere. */
    private val got = mutableListOf<Any>()
    private var hasController = false
    private val commands = RememberedCommands(sendSpeed = { if (hasController) got += it })

    private fun connect() {
        hasController = true
        commands.onConnected()
    }

    @Test
    fun speedBeforeConnectIsApplied() {
        commands.setSpeed(1.5f)
        assertEquals(emptyList<Any>(), got)
        connect()
        assertEquals(listOf<Any>(1.5f), got)
    }

    @Test
    fun lastChoiceWins() {
        commands.setSpeed(1.5f)
        commands.setSpeed(2f)
        connect()
        assertEquals(listOf<Any>(2f), got)
        commands.setSpeed(1f)
        assertEquals("once connected, a choice goes straight through", listOf<Any>(2f, 1f), got)
    }

    @Test
    fun reconnectAppliesAgain() {
        connect()
        commands.setSpeed(1.25f)
        got.clear()
        connect()
        assertEquals(listOf<Any>(1.25f), got)
    }

    /** After a fold a new controller joins a session that already plays at its own speed. */
    @Test
    fun noChoiceLeavesTheSessionAlone() {
        connect()
        assertEquals(emptyList<Any>(), got)
    }
}
