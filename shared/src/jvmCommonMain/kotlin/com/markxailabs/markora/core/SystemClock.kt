package com.markxailabs.markora.core

/** The production clock; `AppGraph.create` defaults to it (C-02). */
object SystemClock : Clock {
    override fun nowMs(): Long = System.currentTimeMillis()
}
