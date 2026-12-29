package com.markxailabs.markora.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

/**
 * Hybrid logical clock stamps for user-editable fields (C-03, D-15):
 * `<wallMs, 15 digits>-<counter, 4 lowercase hex>-<deviceId>`; lexicographic order = causal order.
 */
object Hlc {
    fun next(prev: String?, nowMs: Long, deviceId: String): String {
        var wall = nowMs
        var counter = 0
        if (prev != null) {
            val parts = prev.split('-', limit = 3)
            require(parts.size == 3 && parts[0].length == 15 && parts[1].length == 4) { "malformed HLC" }
            val prevWall = parts[0].toLong()
            if (prevWall >= nowMs) {
                wall = prevWall
                counter = parts[1].toInt(16) + 1
                if (counter > 0xffff) { wall += 1; counter = 0 } // 65,536 stamps in one ms: borrow the next ms
            }
        }
        return String.format(Locale.ROOT, "%015d-%04x-%s", wall, counter, deviceId)
    }
}

/**
 * The stamps of one process, each greater than the one before. The first waits for [greatestStored], so a stamp made after a
 * restart sorts after everything stored, also when the clock was set back (#c-07-lane). When that cannot be read, [next]
 * throws, nothing is stamped, and the next call reads it again.
 */
class HlcStamps(private val clock: Clock, private val deviceId: String, private val greatestStored: suspend () -> String?) {
    private val mutex = Mutex()
    private var seeded = false
    private var last: String? = null

    suspend fun next(): String = mutex.withLock {
        if (!seeded) last = greatestStored()
        seeded = true
        Hlc.next(last, clock.nowMs(), deviceId).also { last = it }
    }
}
