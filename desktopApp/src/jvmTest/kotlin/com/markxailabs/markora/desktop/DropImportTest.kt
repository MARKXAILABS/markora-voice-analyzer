package com.markxailabs.markora.desktop

import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The one Phase-1 helper left (D-12, D-32): the copy and extension cases left with their code (ported in 02-04/02-06). */
class DropImportTest {
    @Test
    fun dropUriDecodesToPath() = assertEquals(Paths.get("/tmp/a b.mp3"), pathFromDropUri("file:/tmp/a%20b.mp3"))

    @Test
    fun nonFileDropUriIsRejected() {
        assertFailsWith<IllegalArgumentException> { pathFromDropUri("https://example.com/a.mp3") }
    }
}
