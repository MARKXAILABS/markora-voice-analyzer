package com.markxailabs.markora.core

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IdsTest {
    @Test
    fun idsVector() {
        val id = Ids.fromNaturalKey("plaud:u1/f1")
        assertEquals("5ad55180-b646-8de1-86d8-3a4de931d64f", id) // pragma: allowlist secret
        val u = UUID.fromString(id)
        assertEquals(8, u.version())
        assertEquals(2, u.variant()) // IETF variant, bits 10
        assertEquals(id, id.lowercase())
    }

    @Test
    fun newV7ParsesAsVersion7() {
        val a = Ids.newV7()
        assertEquals(7, UUID.fromString(a).version())
        assertTrue(a != Ids.newV7())
    }

    @Test
    fun hlcOrdersCausally() {
        val a = Hlc.next(null, 1_000, "d1")
        assertEquals("000000000001000-0000-d1", a)
        val b = Hlc.next(a, 1_000, "d1") // same ms → counter
        val c = Hlc.next(b, 999, "d1") // clock went back → still after b
        val d = Hlc.next(c, 2_000, "d1")
        assertEquals(listOf(a, b, c, d), listOf(d, c, a, b).sorted())
        assertEquals("000000000001000-0002-d1", c)
    }
}
