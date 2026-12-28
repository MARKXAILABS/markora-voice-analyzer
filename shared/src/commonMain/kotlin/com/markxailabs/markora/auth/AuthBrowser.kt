package com.markxailabs.markora.auth

/**
 * The platform sign-in browser seam (D-01, C-06). Android: Custom Tabs + the reverse-DNS redirect
 * `PlaudConstants.ANDROID_REDIRECT` (02-12). Mac: the system browser + a loopback listener bound to
 * `127.0.0.1` only (02-11). Never a WebView, never an App Link, never loopback on Android.
 */
interface AuthBrowser {
    /**
     * Prepares one sign-in. [preferredRedirect] is the redirect the stored client was registered with
     * (the Mac tries to bind that port again); when the session cannot honour it, it returns a different
     * [AuthSession.redirectUri] and the caller registers a fresh client.
     */
    suspend fun begin(preferredRedirect: String?): AuthSession
}

interface AuthSession : AutoCloseable {
    /** The exact redirect this session receives on; it goes into DCR, the authorize URL and the token form. */
    val redirectUri: String

    /** Opens [authorizeUrl] in the system browser and returns the callback's query parameters. */
    suspend fun open(authorizeUrl: String): Map<String, String>
}
