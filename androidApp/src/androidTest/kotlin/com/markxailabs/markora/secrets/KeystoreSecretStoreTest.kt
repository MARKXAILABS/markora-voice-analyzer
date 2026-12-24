package com.markxailabs.markora.secrets

import android.util.AtomicFile
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

/**
 * Device suite (02-12, run on the Fold with `am instrument`, never `connectedDebugAndroidTest`): the Keystore
 * SecretStore on a test alias and a test file, both removed after each case. The production key
 * (`com.markxailabs.markora.secretstore.v1`) and file (`secretstore.v1`) are never opened for writing; the last
 * case proves their bytes, mtime and existence are unchanged.
 */
@RunWith(AndroidJUnit4::class)
class KeystoreSecretStoreTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = KeystoreSecretStore(ctx, TEST_ALIAS, TEST_FILE)
    private val testFile = File(ctx.noBackupFilesDir, TEST_FILE)
    private val prodFile = File(ctx.noBackupFilesDir, KeystoreSecretStore.FILE_NAME)

    private var prodBytes: ByteArray? = null
    private var prodMtime = 0L
    private var prodAlias = false

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Before
    fun snapshotProduction() {
        prodBytes = prodFile.takeIf { it.isFile }?.readBytes()
        prodMtime = prodFile.lastModified()
        prodAlias = keystore().containsAlias(KeystoreSecretStore.ALIAS)
    }

    @After
    fun removeTestKeyAndFile() {
        keystore().deleteEntry(TEST_ALIAS)
        AtomicFile(testFile).delete()
    }

    private fun read(key: SecretKey) = runBlocking { store.get(key) }

    private fun map() = JSONObject(testFile.readText())

    @Test
    fun roundTrip() = runBlocking {
        assertEquals(SecretRead.Missing, store.get(SecretKey.PLAUD_GRANT))
        store.put(SecretKey.PLAUD_GRANT, "first value")
        store.put(SecretKey.DEEPGRAM_KEY, "dg value ✓ हिन्दी")
        assertEquals("first value", (store.get(SecretKey.PLAUD_GRANT) as SecretRead.Present).value.reveal())
        store.put(SecretKey.PLAUD_GRANT, "second value")
        assertEquals("second value", (store.get(SecretKey.PLAUD_GRANT) as SecretRead.Present).value.reveal())
        assertEquals("dg value ✓ हिन्दी", (store.get(SecretKey.DEEPGRAM_KEY) as SecretRead.Present).value.reveal())
        assertEquals(SecretRead.Missing, store.get(SecretKey.ANTHROPIC_KEY))
        store.remove(SecretKey.PLAUD_GRANT)
        assertEquals(SecretRead.Missing, store.get(SecretKey.PLAUD_GRANT))
        assertEquals("dg value ✓ हिन्दी", (store.get(SecretKey.DEEPGRAM_KEY) as SecretRead.Present).value.reveal())
        // A fresh instance on the same alias and file reads what the first one wrote.
        val again = KeystoreSecretStore(ctx, TEST_ALIAS, TEST_FILE)
        assertEquals("dg value ✓ हिन्दी", (again.get(SecretKey.DEEPGRAM_KEY) as SecretRead.Present).value.reveal())
    }

    @Test
    fun corruptFileReadsCorrupt() {
        runBlocking { store.put(SecretKey.DEEPGRAM_KEY, "a key value") }
        val m = map()
        val bytes = Base64.decode(m.getString(SecretKey.DEEPGRAM_KEY.name), Base64.NO_WRAP)
        bytes[12 + 3] = (bytes[12 + 3].toInt() xor 0x01).toByte() // one ciphertext byte, past the 12-byte IV
        m.put(SecretKey.DEEPGRAM_KEY.name, Base64.encodeToString(bytes, Base64.NO_WRAP))
        testFile.writeText(m.toString())
        assertEquals(SecretRead.Corrupt, read(SecretKey.DEEPGRAM_KEY))

        testFile.writeText("not json {")
        assertEquals(SecretRead.Corrupt, read(SecretKey.DEEPGRAM_KEY))
        assertEquals(SecretRead.Corrupt, read(SecretKey.PLAUD_GRANT))
    }

    /** C-09: a missing Keystore key with an existing file reads Corrupt, never Missing. */
    @Test
    fun missingKeystoreKeyReadsCorrupt() {
        runBlocking { store.put(SecretKey.ANTHROPIC_KEY, "a key value") }
        keystore().deleteEntry(TEST_ALIAS)
        assertEquals(SecretRead.Corrupt, read(SecretKey.ANTHROPIC_KEY))
    }

    @Test
    fun aadBinding() {
        runBlocking {
            store.put(SecretKey.DEEPGRAM_KEY, "deepgram value")
            store.put(SecretKey.ANTHROPIC_KEY, "anthropic value")
        }
        val m = map()
        val dg = m.getString(SecretKey.DEEPGRAM_KEY.name)
        m.put(SecretKey.DEEPGRAM_KEY.name, m.getString(SecretKey.ANTHROPIC_KEY.name))
        m.put(SecretKey.ANTHROPIC_KEY.name, dg)
        testFile.writeText(m.toString())
        assertEquals(SecretRead.Corrupt, read(SecretKey.DEEPGRAM_KEY))
        assertEquals(SecretRead.Corrupt, read(SecretKey.ANTHROPIC_KEY))
    }

    @Test
    fun fileInNoBackupDir() {
        runBlocking { store.put(SecretKey.PLAUD_GRANT, "plain-marker-value") }
        assertTrue("store file in noBackupFilesDir", testFile.isFile)
        assertEquals(ctx.noBackupFilesDir.canonicalPath, testFile.parentFile!!.canonicalPath)
        assertFalse("no copy in filesDir", File(ctx.filesDir, TEST_FILE).exists())
        assertFalse("plaintext on disk", testFile.readText().contains("plain-marker-value"))
        assertEquals(setOf(SecretKey.PLAUD_GRANT.name), map().keys().asSequence().toSet())
    }

    @Test
    fun productionFileUntouched() {
        runBlocking {
            for (k in SecretKey.entries) store.put(k, "value-$k")
            for (k in SecretKey.entries) store.get(k)
            for (k in SecretKey.entries) store.remove(k)
        }
        assertEquals("production file existence", prodBytes != null, prodFile.isFile)
        prodBytes?.let { assertArrayEquals("production file bytes", it, prodFile.readBytes()) }
        assertEquals("production file mtime", prodMtime, prodFile.lastModified())
        assertEquals("production alias existence", prodAlias, keystore().containsAlias(KeystoreSecretStore.ALIAS))
    }

    private companion object {
        const val TEST_ALIAS = "com.markxailabs.markora.secretstore.test"
        const val TEST_FILE = "secretstore.test"
    }
}
