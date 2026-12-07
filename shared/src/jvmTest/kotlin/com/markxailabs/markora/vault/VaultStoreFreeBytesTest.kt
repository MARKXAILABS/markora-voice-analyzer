package com.markxailabs.markora.vault

import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertTrue

/** The real D-07 pre-flight (fakes override it elsewhere): usable bytes of the vault's volume, never a throw. */
class VaultStoreFreeBytesTest {
    @Test
    fun freeBytesIsTheVolumesUsableSpace() {
        val dir = createTempDirectory("vault-free")
        try {
            val free = VaultStore(dir).freeBytes()
            val volume = dir.toFile().usableSpace
            assertTrue(free > 0 && kotlin.math.abs(free - volume) < 256L * 1024 * 1024, "freeBytes=$free volume=$volume")
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
