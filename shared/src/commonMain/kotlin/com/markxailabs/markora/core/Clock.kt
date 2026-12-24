package com.markxailabs.markora.core

/** Wall clock in epoch milliseconds (C-02). Production: `SystemClock`; tests: `TestClock`. */
fun interface Clock {
    fun nowMs(): Long
}
