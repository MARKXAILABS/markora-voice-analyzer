package com.markxailabs.markora.fakes

import com.markxailabs.markora.auth.AuthBrowser
import com.markxailabs.markora.auth.AuthSession
import com.markxailabs.markora.plaud.PlaudConstants
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The browser seam for tests (C-15): [respond] plays the user + Plaud's consent page, receiving the authorize
 * URL and returning the callback query parameters (usually `FakePlaud::approve`, possibly tampered with).
 * [redirect] is what the session offers; set a different one to model a busy Mac loopback port.
 */
class FakeAuthBrowser(
    var redirect: String = PlaudConstants.ANDROID_REDIRECT,
    private val respond: suspend (authorizeUrl: String) -> Map<String, String>,
) : AuthBrowser {
    val preferred = CopyOnWriteArrayList<String?>()
    val opened = CopyOnWriteArrayList<String>()
    val callbacks = CopyOnWriteArrayList<Map<String, String>>()

    @Volatile var closed = 0

    override suspend fun begin(preferredRedirect: String?): AuthSession {
        preferred += preferredRedirect
        val uri = redirect
        return object : AuthSession {
            override val redirectUri = uri

            override suspend fun open(authorizeUrl: String): Map<String, String> {
                opened += authorizeUrl
                return respond(authorizeUrl).also { callbacks += it }
            }

            override fun close() {
                closed++
            }
        }
    }
}
