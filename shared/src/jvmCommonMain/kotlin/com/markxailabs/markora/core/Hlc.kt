package com.markxailabs.markora.core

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
