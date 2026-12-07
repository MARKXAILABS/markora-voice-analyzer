package com.markxailabs.markora.fakes

import com.markxailabs.markora.importer.AudioDecodeCheck
import com.markxailabs.markora.importer.DecodeCheckResult
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

/**
 * C-15 test double for the platform decode check. [rules] is keyed by the SHA-256 of the checked bytes (one
 * fixture) or by the sniffed ext (a whole format); the hash wins. Anything unmatched gets [default].
 * [calls] records each checked ext, so a test can prove a refused file never reached the decoder.
 */
class FakeDecodeCheck(
    private val rules: Map<String, DecodeCheckResult> = emptyMap(),
    private val default: DecodeCheckResult = DecodeCheckResult.Playable(5_000),
) : AudioDecodeCheck {
    val calls = CopyOnWriteArrayList<String>()

    override suspend fun check(path: String, ext: String): DecodeCheckResult {
        calls += ext
        val sha = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Paths.get(path))).toHexString()
        return rules[sha] ?: rules[ext] ?: default
    }
}
