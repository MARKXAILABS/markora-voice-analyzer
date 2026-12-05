package com.markxailabs.markora.desktop

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.secrets.SecretKey
import com.markxailabs.markora.secrets.SecretRead
import com.markxailabs.markora.secrets.SecretStore
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** A Keychain call returned [status] (an OSStatus). The message carries the number only, never a value or key. */
class KeychainException(val status: Int) : Exception("Keychain status $status")

/**
 * The Mac [SecretStore] (C-09, D-26, T-05): generic-password items in the login Keychain through Security.framework
 * via JNA. Service [service] (`com.markxailabs.markora` packaged, `.dev` unpackaged: [DesktopPlatform.defaultService]),
 * account = [SecretKey.name]. Values are UTF-8 bytes; they are never logged (errors log the OSStatus only).
 * Locked or interaction-not-allowed reads are [SecretRead.Unavailable]; not found is [SecretRead.Missing].
 */
class KeychainSecretStore(private val service: String) : SecretStore {

    override suspend fun get(key: SecretKey): SecretRead = withContext(Dispatchers.IO) {
        CfScope().use { cf ->
            val query = cf.dict(
                k.secClass to k.genericPassword,
                k.service to cf.str(service),
                k.account to cf.str(key.name),
                k.matchLimit to k.matchLimitOne,
                k.returnData to k.cfTrue,
            )
            val out = PointerByReference()
            when (val status = SEC.SecItemCopyMatching(query, out)) {
                OK -> {
                    val data = out.value ?: return@withContext SecretRead.Corrupt
                    val bytes = try {
                        val len = CF.CFDataGetLength(data)
                        if (len == 0L) ByteArray(0) else CF.CFDataGetBytePtr(data).getByteArray(0, len.toInt())
                    } finally {
                        CF.CFRelease(data)
                    }
                    try {
                        SecretRead.Present(Secret(utf8(bytes)))
                    } catch (_: CharacterCodingException) {
                        SecretRead.Corrupt
                    } finally {
                        bytes.fill(0)
                    }
                }
                ITEM_NOT_FOUND -> SecretRead.Missing
                else -> {
                    AppLog.event("keychain", "op" to "get", "status" to status)
                    SecretRead.Unavailable // locked, interaction not allowed, denied: the item may exist
                }
            }
        }
    }

    override suspend fun put(key: SecretKey, value: String) = withContext(Dispatchers.IO) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        try {
            CfScope().use { cf ->
                val data = cf.data(bytes)
                val add = cf.dict(
                    k.secClass to k.genericPassword,
                    k.service to cf.str(service),
                    k.account to cf.str(key.name),
                    k.valueData to data,
                )
                var status = SEC.SecItemAdd(add, null)
                if (status == DUPLICATE_ITEM) {
                    val match = cf.dict(k.secClass to k.genericPassword, k.service to cf.str(service), k.account to cf.str(key.name))
                    status = SEC.SecItemUpdate(match, cf.dict(k.valueData to data))
                }
                check("put", status)
            }
        } finally {
            bytes.fill(0)
        }
    }

    override suspend fun remove(key: SecretKey) = withContext(Dispatchers.IO) {
        CfScope().use { cf ->
            val match = cf.dict(k.secClass to k.genericPassword, k.service to cf.str(service), k.account to cf.str(key.name))
            val status = SEC.SecItemDelete(match)
            if (status != ITEM_NOT_FOUND) check("remove", status)
        }
    }

    private fun check(op: String, status: Int) {
        if (status == OK) return
        AppLog.event("keychain", "op" to op, "status" to status)
        throw KeychainException(status)
    }

    private fun utf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()

    /** CoreFoundation objects created for one call, released together (CF "Create rule"). */
    private class CfScope : AutoCloseable {
        private val owned = ArrayList<Pointer>()

        private fun own(p: Pointer?): Pointer = (p ?: throw KeychainException(CF_ALLOC_FAILED)).also { owned += it }

        fun str(s: String): Pointer = own(CF.CFStringCreateWithCString(null, s.toByteArray(Charsets.UTF_8) + 0.toByte(), UTF8))

        fun data(b: ByteArray): Pointer = own(CF.CFDataCreate(null, b, b.size.toLong()))

        fun dict(vararg pairs: Pair<Pointer, Pointer>): Pointer = own(
            CF.CFDictionaryCreate(
                null,
                Array(pairs.size) { pairs[it].first },
                Array(pairs.size) { pairs[it].second },
                pairs.size.toLong(),
                k.keyCallBacks,
                k.valueCallBacks,
            ),
        )

        override fun close() {
            for (p in owned.asReversed()) CF.CFRelease(p)
        }
    }

    @Suppress("FunctionName")
    private interface Security : Library {
        fun SecItemCopyMatching(query: Pointer, result: PointerByReference): Int
        fun SecItemAdd(attributes: Pointer, result: PointerByReference?): Int
        fun SecItemUpdate(query: Pointer, attributesToUpdate: Pointer): Int
        fun SecItemDelete(query: Pointer): Int
    }

    @Suppress("FunctionName")
    private interface CoreFoundation : Library {
        fun CFStringCreateWithCString(alloc: Pointer?, cStr: ByteArray, encoding: Int): Pointer?
        fun CFDataCreate(alloc: Pointer?, bytes: ByteArray, length: Long): Pointer?
        fun CFDataGetLength(data: Pointer): Long
        fun CFDataGetBytePtr(data: Pointer): Pointer
        fun CFDictionaryCreate(
            alloc: Pointer?,
            keys: Array<Pointer>,
            values: Array<Pointer>,
            count: Long,
            keyCallBacks: Pointer,
            valueCallBacks: Pointer,
        ): Pointer?
        fun CFRelease(ref: Pointer)
    }

    /** The framework's exported constants: CFStringRef / CFBooleanRef globals, and the callback struct addresses. */
    private class Constants {
        private val sec = NativeLibrary.getInstance(SECURITY_PATH)
        private val cf = NativeLibrary.getInstance(CF_PATH)
        private fun secRef(name: String): Pointer = sec.getGlobalVariableAddress(name).getPointer(0)

        val secClass = secRef("kSecClass")
        val genericPassword = secRef("kSecClassGenericPassword")
        val service = secRef("kSecAttrService")
        val account = secRef("kSecAttrAccount")
        val valueData = secRef("kSecValueData")
        val returnData = secRef("kSecReturnData")
        val matchLimit = secRef("kSecMatchLimit")
        val matchLimitOne = secRef("kSecMatchLimitOne")
        val cfTrue: Pointer = cf.getGlobalVariableAddress("kCFBooleanTrue").getPointer(0)
        val keyCallBacks: Pointer = cf.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks")
        val valueCallBacks: Pointer = cf.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks")
    }

    private companion object {
        const val SECURITY_PATH = "/System/Library/Frameworks/Security.framework/Security"
        const val CF_PATH = "/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation"
        val SEC: Security by lazy { Native.load(SECURITY_PATH, Security::class.java) }
        val CF: CoreFoundation by lazy { Native.load(CF_PATH, CoreFoundation::class.java) }
        val k: Constants by lazy { Constants() }

        const val OK = 0
        const val ITEM_NOT_FOUND = -25300 // errSecItemNotFound
        const val DUPLICATE_ITEM = -25299 // errSecDuplicateItem
        const val CF_ALLOC_FAILED = -108 // memFullErr: a CF create returned NULL
        const val UTF8 = 0x08000100 // kCFStringEncodingUTF8
    }
}
