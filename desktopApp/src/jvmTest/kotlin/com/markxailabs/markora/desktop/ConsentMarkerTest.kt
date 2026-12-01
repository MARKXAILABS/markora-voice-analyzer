package com.markxailabs.markora.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConsentMarkerTest {
    private fun tempDir(): Path = Files.createTempDirectory("consent-test")

    @Test
    fun absentDataDirIsNotAccepted() {
        val dir = tempDir().resolve("never-created")
        assertFalse(ConsentMarker.isAccepted(dir))
        assertFalse(Files.exists(dir), "isAccepted must not create the data dir")
    }

    @Test
    fun acceptCreatesDirAndV1Marker() {
        val dir = tempDir().resolve("nested/data")
        ConsentMarker.accept(dir)
        assertTrue(Files.isRegularFile(dir.resolve("consent-v1")))
        assertTrue(ConsentMarker.isAccepted(dir))
    }

    @Test
    fun otherVersionsDoNotCountAsAccepted() {
        for (other in listOf("consent-v0", "consent-v2")) {
            val dir = tempDir()
            Files.createFile(dir.resolve(other))
            assertFalse(ConsentMarker.isAccepted(dir), "$other alone must not count as v1 acceptance")
        }
    }

    @Test
    fun concurrentAcceptsBothReturnAndLeaveOneMarker() {
        val dir = tempDir().resolve("race")
        val start = CountDownLatch(1)
        val errors = ConcurrentLinkedQueue<Throwable>()
        val threads = List(2) {
            thread {
                start.await()
                try {
                    ConsentMarker.accept(dir)
                } catch (t: Throwable) {
                    errors += t
                }
            }
        }
        start.countDown()
        threads.forEach { it.join() }

        assertTrue(errors.isEmpty(), "accept() threw: $errors")
        assertEquals(listOf("consent-v1"), dir.listDirectoryEntries().map { it.name })
    }
}
