package com.markxailabs.markora.core

import java.security.MessageDigest
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Row ids (C-03, D-09). Frozen natural keys: `plaud:<externalUserId>/<file_id>`, `file:<sha256>`,
 * `drive:<driveFileId>`, `plaud-folder:<externalUserId>/<folderId>`, `plaud-account:<externalUserId>`.
 */
@OptIn(ExperimentalUuidApi::class)
object Ids {
    /** RFC 9562 UUIDv8 from the first 16 bytes of SHA-256(UTF-8 [key]): version 8, variant 10, lowercase. */
    fun fromNaturalKey(key: String): String {
        val b = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)).copyOf(16)
        b[6] = ((b[6].toInt() and 0x0f) or 0x80).toByte()
        b[8] = ((b[8].toInt() and 0x3f) or 0x80).toByte()
        return Uuid.fromByteArray(b).toString()
    }

    fun newV7(): String = Uuid.generateV7().toString()
}
