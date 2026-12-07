package com.markxailabs.markora.importer

import org.junit.Assert.assertEquals
import org.junit.Test

/** D-17 / T-02-14-1..3: which URIs the share sheet and SAF may hand the importer, and how many at once. */
class AndroidImportTest {
    private val refuse = UriVerdict.Refuse(RefuseReason.OWN_APP_URI)

    private fun classify(scheme: String?, authority: String?, provider: String? = null) =
        AndroidImport.classify(scheme, authority, OWN, provider)

    @Test fun contentOk() = assertEquals(UriVerdict.Accept, classify("content", "com.android.providers.media.documents"))

    @Test fun fileRefused() = assertEquals(refuse, classify("file", null))

    @Test fun httpRefused() {
        assertEquals(refuse, classify("http", "example.com"))
        assertEquals(refuse, classify("https", "example.com"))
    }

    @Test fun nullAuthorityRefused() = assertEquals(refuse, classify("content", null))

    /** The resolver matches the scheme exactly, so any other spelling is not a content URI. */
    @Test fun otherSchemeSpellingsRefused() {
        for (s in listOf("CONTENT", "android.resource", "", null)) assertEquals("scheme $s", refuse, classify(s, "com.example.files"))
    }

    @Test fun ownFileProviderRefused() = assertEquals(refuse, classify("content", "$OWN.fileprovider"))

    @Test fun ownStartupProviderRefused() = assertEquals(refuse, classify("content", "$OWN.androidx-startup", provider = OWN))

    /** An authority that does not look like ours but resolves to a provider this app ships. */
    @Test fun ownProviderByPackage() = assertEquals(refuse, classify("content", "media.cache", provider = OWN))

    @Test fun foreignProviderOk() {
        assertEquals(UriVerdict.Accept, classify("content", "com.google.android.apps.docs.storage", provider = "com.google.android.apps.docs"))
        // Package visibility (Android 11+) can hide another app's provider: unresolved is not ours.
        assertEquals(UriVerdict.Accept, classify("content", "com.example.files", provider = null))
    }

    @Test fun sendSingle() = assertEquals(Capped(listOf("u1"), 0), AndroidImport.streamUris(SEND, "u1", null))

    @Test fun sendWithoutStreamIsEmpty() = assertEquals(Capped(emptyList<String>(), 0), AndroidImport.streamUris<String>(SEND, null, null))

    @Test fun sendMultiple() =
        assertEquals(Capped(listOf("u1", "u2", "u3"), 0), AndroidImport.streamUris(SEND_MULTIPLE, null, listOf("u1", null, "u2", "u3")))

    @Test fun capAt50() {
        val uris = List(60) { "u$it" }
        val capped = AndroidImport.streamUris(SEND_MULTIPLE, null, uris)
        assertEquals(uris.take(50), capped.kept)
        assertEquals(10, capped.overflow)
        assertEquals(Capped(List(50) { "p$it" }, 0), AndroidImport.cap(List(50) { "p$it" }))
    }

    @Test fun otherActionEmpty() {
        assertEquals(Capped(emptyList<String>(), 0), AndroidImport.streamUris("android.intent.action.VIEW", "u1", listOf("u2")))
        assertEquals(Capped(emptyList<String>(), 0), AndroidImport.streamUris(null, "u1", listOf("u2")))
    }

    private companion object {
        const val OWN = "com.markxailabs.markora"
        const val SEND = "android.intent.action.SEND"
        const val SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
    }
}
