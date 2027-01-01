package com.markxailabs.markora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The merged debug manifest (what the APK ships, library components included) holds the host's contracts:
 * the one Application class (C-02), the Plaud redirect filter (D-01), no activity recreation on fold (D-25), and
 * one process (T-14). Gradle passes the path as `markora.mergedManifest` after `processDebugMainManifest`.
 */
class ManifestContractTest {
    private val root: Element by lazy {
        val path = System.getProperty("markora.mergedManifest").orEmpty()
        val file = File(path)
        check(path.isNotEmpty() && file.isFile) { "merged manifest absent at $path" }
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.attr(name: String): String = getAttributeNS(ANDROID, name)

    private fun Element.children(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private val application get() = root.children("application").single()

    private val mainActivity: Element
        get() = application.children("activity").single { it.attr("name") == "$PKG.MainActivity" }

    @Test
    fun applicationClass() {
        assertEquals("$PKG.MainApplication", application.attr("name"))
    }

    @Test
    fun redirectFilter() {
        val match = mainActivity.children("intent-filter").filter { f ->
            f.children("action").any { it.attr("name") == "android.intent.action.VIEW" } &&
                f.children("category").map { it.attr("name") }.containsAll(
                    listOf("android.intent.category.DEFAULT", "android.intent.category.BROWSABLE"),
                ) &&
                f.children("data").any { it.attr("scheme") == "com.markxailabs.markora" }
        }
        assertEquals("one VIEW+DEFAULT+BROWSABLE filter for scheme com.markxailabs.markora", 1, match.size)
    }

    @Test
    fun configChanges() {
        val declared = mainActivity.attr("configChanges").split('|').toSet()
        for (c in listOf("screenSize", "smallestScreenSize", "screenLayout", "orientation", "density", "keyboardHidden")) {
            assertTrue("configChanges lacks $c: $declared", c in declared)
        }
    }

    @Test
    fun singleProcess() {
        val all = root.getElementsByTagName("*")
        val withProcess = (0 until all.length).map { all.item(it) as Element }
            .filter { it.hasAttributeNS(ANDROID, "process") }
            .map { "${it.tagName} ${it.attr("name")}" }
        assertEquals("components with android:process", emptyList<String>(), withProcess)
    }

    /** D-12, D-26, T-16: no Auto Backup, the extraction rules wired, and the vault kept on uninstall prompts. */
    @Test
    fun backupOff() {
        assertEquals("allowBackup", "false", application.attr("allowBackup"))
        assertEquals("dataExtractionRules", "@xml/data_extraction_rules", application.attr("dataExtractionRules"))
        assertEquals("hasFragileUserData", "true", application.attr("hasFragileUserData"))
    }

    /** T-17: auth loss can reach the user outside the app. */
    @Test
    fun notificationsPermission() {
        val perms = root.children("uses-permission").map { it.attr("name") }
        assertTrue("POST_NOTIFICATIONS not declared: $perms", "android.permission.POST_NOTIFICATIONS" in perms)
    }

    /** D-17: one file or several can be shared in, Ogg included; no filter takes every type. */
    @Test
    fun shareFilters() {
        val filters = mainActivity.children("intent-filter")
        for (action in listOf("android.intent.action.SEND", "android.intent.action.SEND_MULTIPLE")) {
            val match = filters.filter { f -> f.children("action").any { it.attr("name") == action } }
            assertEquals("one $action filter", 1, match.size)
            val f = match.single()
            assertTrue("$action lacks DEFAULT", f.children("category").any { it.attr("name") == "android.intent.category.DEFAULT" })
            assertEquals("$action mime types", setOf("audio/*", "application/ogg"), f.children("data").map { it.attr("mimeType") }.toSet())
        }
        val all = root.getElementsByTagName("data")
        val wildcard = (0 until all.length).map { all.item(it) as Element }.filter { it.attr("mimeType") == "*/*" }
        assertEquals("filters accepting */*", 0, wildcard.size)
    }

    /** T-03-38-1, T-03-38-2: the timing screen is the debug build's alone, and no other app can start it. */
    @Test
    fun perfScreenIsDebugOnly() {
        val screen = application.children("activity").filter { it.attr("name") == "$PKG.perf.TranscriptPerfActivity" }
        assertEquals("in the merged debug manifest", 1, screen.size)
        assertEquals("exported", "false", screen.single().attr("exported"))
        assertEquals("no filter, so nothing can find it", 0, screen.single().children("intent-filter").size)
        val main = File("src/main")
        assertTrue("the manifest is there, or nothing was searched", File(main, "AndroidManifest.xml").isFile)
        val named = main.walk().filter { it.isFile && "TranscriptPerfActivity" in it.readText() }.map { it.path }.toList()
        assertEquals("named in the sources of every build", emptyList<String>(), named)
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
        const val PKG = "com.markxailabs.markora"
    }
}
