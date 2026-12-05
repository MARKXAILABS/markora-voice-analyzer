package com.markxailabs.markora.spike

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrigramDeviceTest : TrigramChecks() {
    // Context-free in-memory overload (Room.android.kt); same bundled driver as the JVM runner.
    override fun newDb(): SpikeDatabase =
        Room.inMemoryDatabaseBuilder<SpikeDatabase> { SpikeDatabaseConstructor.initialize() }
            .setDriver(BundledSQLiteDriver())
            .build()
}
