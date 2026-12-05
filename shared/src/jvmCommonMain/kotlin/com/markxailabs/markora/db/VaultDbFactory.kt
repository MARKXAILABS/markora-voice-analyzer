package com.markxailabs.markora.db

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

/**
 * Opens the vault database at [file] on the bundled SQLite (same build on Android and macOS, P1 D-24).
 * No destructive fallback, ever (C-03): a missing migration fails loudly instead of dropping data.
 */
fun openVaultDatabase(file: Path): VaultDatabase =
    Room.databaseBuilder<VaultDatabase>(file.toString()) { VaultDatabaseConstructor.initialize() }
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
