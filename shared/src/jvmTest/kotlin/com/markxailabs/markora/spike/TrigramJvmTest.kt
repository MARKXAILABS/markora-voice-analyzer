package com.markxailabs.markora.spike

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

class TrigramJvmTest : TrigramChecks() {
    override fun newDb(): SpikeDatabase =
        Room.inMemoryDatabaseBuilder<SpikeDatabase> { SpikeDatabaseConstructor.initialize() }
            .setDriver(BundledSQLiteDriver())
            .build()
}
