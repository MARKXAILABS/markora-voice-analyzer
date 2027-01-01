package com.markxailabs.markora.db

import androidx.room3.PooledConnection
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * #c-05-ledger "Committed means on the disk": a paid answer, a "sent" mark and a correction outlive a power cut. Room opens its
 * connections one by one when they are needed and sets each of them up by itself, so every one of them is asked.
 */
class CommittedOnDiskTest {
    private suspend fun PooledConnection.pragma(name: String): Long = usePrepared("PRAGMA $name") { it.step(); it.getLong(0) }

    /** `synchronous` 2 is FULL: the log is synced at each commit. `fullfsync` 1: on a Mac the drive's own cache is emptied too. */
    private suspend fun PooledConnection.setting() = "synchronous ${pragma("synchronous")}, fullfsync ${pragma("fullfsync")}"

    private fun db(first: suspend (VaultDatabase) -> Unit, check: suspend (VaultDatabase) -> Unit) = runBlocking(Dispatchers.Default) {
        val db = openVaultDatabase(createTempDirectory("on-disk").resolve("vault.db"))
        try {
            first(db)
            check(db)
        } finally {
            db.close()
        }
    }

    private suspend fun write(db: VaultDatabase) = db.folderDao().insertUser("folder", "Work", "1", 1)

    @Test
    fun theWriterSyncsEachCommit() {
        // The writer is the first connection of all, or the second one, after a reader has opened the file.
        val orders = mapOf<String, suspend (VaultDatabase) -> Unit>("write first" to { }, "read first" to { it.folderDao().byId("folder") })
        for ((order, first) in orders) db(first) { db ->
            assertEquals(WANT, db.useWriterConnection { it.setting() }, "$order, before the first write")
            write(db)
            assertEquals(WANT, db.useWriterConnection { it.setting() }, "$order, after a write")
            assertEquals("wal", db.useWriterConnection { c -> c.usePrepared("PRAGMA journal_mode") { it.step(); it.getText(0) } }, "control: readers still do not wait")
        }
    }

    @Test
    fun soDoesEveryOtherConnectionOfThePool() = db(::write) { db ->
        val all = 4 // Room's own number of readers
        val open = AtomicInteger()
        val everyone = CompletableDeferred<Unit>()
        val settings = withTimeout(10_000) {
            List(all) {
                async {
                    db.useReaderConnection { c ->
                        if (open.incrementAndGet() == all) everyone.complete(Unit)
                        everyone.await() // each holds a connection of its own
                        c.setting()
                    }
                }
            }.awaitAll()
        }
        assertEquals(List(all) { WANT }, settings)
    }

    private companion object {
        const val WANT = "synchronous 2, fullfsync 1"
    }
}
