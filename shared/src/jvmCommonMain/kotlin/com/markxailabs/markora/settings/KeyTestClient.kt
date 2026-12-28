package com.markxailabs.markora.settings

import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.net.Audience
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.secrets.Secret
import com.markxailabs.markora.ui.settings.KeyStatusKind
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.http.HttpHeaders
import java.io.IOException

/** The Settings status a finished test shows (UI-SPEC "Key status words"). */
val KeyTestResult.statusKind: KeyStatusKind
    get() = when (this) {
        KeyTestResult.WORKS -> KeyStatusKind.WORKS
        KeyTestResult.LIMITED -> KeyStatusKind.LIMITED
        KeyTestResult.REJECTED -> KeyStatusKind.REJECTED
        KeyTestResult.UNREACHABLE, KeyTestResult.RATE_LIMITED, KeyTestResult.PROVIDER_ERROR -> KeyStatusKind.UNREACHABLE
    }

/**
 * The one-tap key test (D-27, T-18): a free metadata GET per provider, so a test can never spend money.
 * The URLs are constants, there is no URL or path parameter, and the request goes through the
 * PROVIDER_TEST audience (host allowlist, C-08). Classification reads the status line only: the response
 * body is never read, because some providers echo part of the key in error bodies (D-28). Logs carry the
 * provider, status and result, never the key or a body.
 */
class KeyTestClient(private val http: HttpClients) {
    suspend fun test(p: Provider, key: Secret): KeyTestResult {
        val status = try {
            // Streaming execute: the block reads the status and returns; the body is released unread.
            http.client(Audience.PROVIDER_TEST).prepareGet(urlOf(p)) {
                when (p) {
                    Provider.DEEPGRAM -> header(HttpHeaders.Authorization, "Token ${key.reveal()}")
                    Provider.ANTHROPIC -> {
                        header("x-api-key", key.reveal())
                        header("anthropic-version", ANTHROPIC_VERSION)
                    }
                }
            }.execute { it.status.value }
        } catch (e: IOException) {
            AppLog.event("KEY_TEST", "provider" to p, "result" to KeyTestResult.UNREACHABLE, "error" to e::class.simpleName)
            return KeyTestResult.UNREACHABLE
        } catch (e: IllegalArgumentException) {
            // The key cannot be an HTTP header, so nothing was sent. The message can hold the whole key: class name only.
            AppLog.event("KEY_TEST", "provider" to p, "result" to KeyTestResult.REJECTED, "error" to e::class.simpleName)
            return KeyTestResult.REJECTED
        }
        val result = classify(p, status)
        AppLog.event("KEY_TEST", "provider" to p, "status" to status, "result" to result)
        return result
    }

    companion object {
        const val DEEPGRAM_URL = "https://api.deepgram.com/v1/projects"
        const val ANTHROPIC_URL = "https://api.anthropic.com/v1/models"
        const val ANTHROPIC_VERSION = "2023-06-01"

        private fun urlOf(p: Provider) = when (p) {
            Provider.DEEPGRAM -> DEEPGRAM_URL
            Provider.ANTHROPIC -> ANTHROPIC_URL
        }

        /** Status only (D-27): a Deepgram 403 is a scoped key that can still transcribe (Q-7). */
        internal fun classify(p: Provider, status: Int): KeyTestResult = when {
            status in 200..299 -> KeyTestResult.WORKS
            status == 403 && p == Provider.DEEPGRAM -> KeyTestResult.LIMITED
            status == 429 -> KeyTestResult.RATE_LIMITED
            status in 400..499 -> KeyTestResult.REJECTED
            status >= 500 -> KeyTestResult.PROVIDER_ERROR
            // 3xx: redirects are never followed (C-08); a captive portal or proxy reads as no connection.
            else -> KeyTestResult.UNREACHABLE
        }
    }
}
