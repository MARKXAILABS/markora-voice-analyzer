package com.markxailabs.markora.vault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Device suite (02-12): the D-07 disk pre-flight must answer on Android. `Files.getFileStore` throws
 * SecurityException there, which failed every wake on the Fold right before the downloads ran.
 */
@RunWith(AndroidJUnit4::class)
class VaultStoreDeviceTest {
    @Test
    fun freeBytesAnswersOnAndroid() {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "vaultstore-device-test")
        try {
            val free = VaultStore(dir.toPath()).freeBytes()
            assertTrue("freeBytes=$free", free > 0)
        } finally {
            dir.deleteRecursively()
        }
    }
}
