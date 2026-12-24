package com.markxailabs.markora.secrets

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.KeyStoreException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey as JceKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The Android [SecretStore] actual (C-09, D-26, T-05, T-16): one AES-256-GCM Keystore key under [alias]; every
 * entry lives in ONE file `noBackupFilesDir/<fileName>`, a JSON map of `SecretKey.name` → base64(12-byte IV ‖
 * ciphertext), with the entry name bound as AAD so two entries' ciphertexts cannot be swapped. The file is
 * replaced only through [AtomicFile] (`startWrite`/`finishWrite`); removing an entry rewrites the map without it.
 *
 * Reads: no file or no entry → Missing; an unreadable map, an entry that fails to decrypt, or an entry whose
 * Keystore key is gone → Corrupt; a Keystore that cannot be opened → Unavailable. [alias] and [fileName] are
 * parameters only so device tests run on their own key and file, never the production ones.
 */
class KeystoreSecretStore(
    context: Context,
    private val alias: String = ALIAS,
    fileName: String = FILE_NAME,
) : SecretStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, fileName))

    // ponytail: one in-process lock; T-14 keeps the app to one process, so no file lock is needed.
    private val lock = Mutex()

    override suspend fun get(key: SecretKey): SecretRead = io {
        val map = when (val m = readMap()) {
            MapRead.Absent -> return@io SecretRead.Missing
            MapRead.Unreadable -> return@io SecretRead.Corrupt
            is MapRead.Ok -> m.map
        }
        val blob = map.optString(key.name, "").ifEmpty { return@io SecretRead.Missing }
        val keystore = openKeystore() ?: return@io SecretRead.Unavailable
        val secretKey = try {
            keystore.getKey(alias, null) as? JceKey
        } catch (e: GeneralSecurityException) {
            null // an unrecoverable key reads like a missing one: the entry can never be decrypted
        } ?: return@io SecretRead.Corrupt
        decrypt(secretKey, key, blob)?.let { SecretRead.Present(Secret(it)) } ?: SecretRead.Corrupt
    }

    override suspend fun put(key: SecretKey, value: String) = io {
        val keystore = openKeystore() ?: throw IOException("Android Keystore unavailable")
        val secretKey = keystore.getKey(alias, null) as? JceKey ?: generateKey()
        // An unreadable map holds nothing that can be read back, so a write starts a fresh one.
        val map = (readMap() as? MapRead.Ok)?.map ?: JSONObject()
        map.put(key.name, encrypt(secretKey, key, value))
        writeMap(map)
    }

    override suspend fun remove(key: SecretKey) = io {
        val map = (readMap() as? MapRead.Ok)?.map ?: return@io
        if (map.remove(key.name) != null) writeMap(map)
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private sealed interface MapRead {
        data object Absent : MapRead
        data object Unreadable : MapRead
        class Ok(val map: JSONObject) : MapRead
    }

    private fun readMap(): MapRead {
        val bytes = try {
            file.readFully()
        } catch (e: FileNotFoundException) {
            return MapRead.Absent
        }
        return try {
            MapRead.Ok(JSONObject(String(bytes, Charsets.UTF_8)))
        } catch (e: JSONException) {
            MapRead.Unreadable
        }
    }

    private fun writeMap(map: JSONObject) {
        val out = file.startWrite() // no-delete-allow: secretstore-write
        try {
            out.write(map.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    private fun openKeystore(): KeyStore? = try {
        KeyStore.getInstance(PROVIDER).apply { load(null) }
    } catch (e: KeyStoreException) {
        null
    } catch (e: IOException) {
        null
    } catch (e: GeneralSecurityException) {
        null
    }

    private fun generateKey(): JceKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
        init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(KEY_BITS)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true) // the Keystore draws a fresh random IV for every write
                .build(),
        )
        generateKey()
    }

    private fun encrypt(secretKey: JceKey, key: SecretKey, value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "unexpected GCM IV length ${iv.size}" }
        cipher.updateAAD(key.name.toByteArray(Charsets.UTF_8))
        val ct = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }

    /** Null on any failure (bad base64, short blob, wrong AAD, flipped byte): the caller reads Corrupt. */
    private fun decrypt(secretKey: JceKey, key: SecretKey, blob: String): String? = try {
        val bytes = Base64.decode(blob, Base64.NO_WRAP)
        if (bytes.size <= IV_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.updateAAD(key.name.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: GeneralSecurityException) {
        null
    }

    companion object {
        /** C-09: the production key and file. Renaming either is a migration. */
        const val ALIAS = "com.markxailabs.markora.secretstore.v1"
        const val FILE_NAME = "secretstore.v1"

        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}
