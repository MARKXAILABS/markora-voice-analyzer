package com.markxailabs.markora.auth

import android.app.Activity
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import com.markxailabs.markora.plaud.PlaudConstants
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference

/**
 * The Android sign-in browser (D-01, C-06, T-02-12-1): Custom Tabs plus the reverse-DNS redirect
 * [PlaudConstants.ANDROID_REDIRECT]. Never a WebView, never loopback, never an App Link. MainActivity receives
 * the redirect and hands its query to [deliver]; when no session is waiting (the process died while the tab was in
 * front) it returns false and the activity calls `PlaudOAuth.handleCallback` itself.
 */
class CustomTabsAuthBrowser internal constructor(
    private val timeoutMs: Long,
    private val openTab: suspend (url: String) -> Unit,
) : AuthBrowser {
    constructor(activityRef: () -> Activity?) : this(PlaudConstants.PENDING_TTL_MS, { url -> openCustomTab(activityRef, url) })

    override suspend fun begin(preferredRedirect: String?): AuthSession = Session()

    private inner class Session : AuthSession {
        private val result = CompletableDeferred<Map<String, String>>()

        override val redirectUri: String = PlaudConstants.ANDROID_REDIRECT

        override suspend fun open(authorizeUrl: String): Map<String, String> {
            waiting.getAndSet(result)?.completeExceptionally(IOException("sign-in replaced"))
            openTab(authorizeUrl)
            // The pending sign-in expires after PENDING_TTL_MS anyway (C-06); never wait longer than it lives.
            return withTimeoutOrNull(timeoutMs) { result.await() } ?: throw IOException("sign-in timed out")
        }

        override fun close() {
            waiting.compareAndSet(result, null)
        }
    }

    companion object {
        private suspend fun openCustomTab(activityRef: () -> Activity?, url: String) {
            val activity = activityRef() ?: throw IOException("no activity to open the sign-in from")
            try {
                withContext(Dispatchers.Main) { CustomTabsIntent.Builder().build().launchUrl(activity, Uri.parse(url)) }
            } catch (e: ActivityNotFoundException) {
                throw IOException("no browser installed")
            }
        }

        private val waiting = AtomicReference<CompletableDeferred<Map<String, String>>?>(null)

        /** True while a sign-in tab is open and its redirect has not arrived. */
        val isWaiting: Boolean get() = waiting.get() != null

        /** Completes the waiting sign-in with the redirect's query; false when nothing is waiting (process death). */
        fun deliver(params: Map<String, String>): Boolean = waiting.getAndSet(null)?.complete(params) == true

        /**
         * The user came back without a redirect (Back or closed the tab): the sign-in ends now with an IOException,
         * so "Connect Plaud" works again at once instead of after [PlaudConstants.PENDING_TTL_MS]. The pending entry
         * stays stored, so a redirect that still arrives later is completed through `PlaudOAuth.handleCallback`.
         */
        fun abandon(): Boolean = waiting.getAndSet(null)?.completeExceptionally(IOException("sign-in abandoned")) == true
    }
}
