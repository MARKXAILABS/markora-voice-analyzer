package com.markxailabs.markora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * D-26, T-16: nothing leaves the phone through Android 12+ cloud backup or device-to-device transfer. Both sections
 * of the data extraction rules exclude every domain and include nothing (with no `<include>`, Android takes
 * "everything except the excludes", so excluding every domain leaves nothing). A cloned install would also carry
 * this device's id and HLC node into Phase 8 sync; the designed restore path is Drive (Phase 5).
 */
class BackupRulesTest {
    private val root: Element by lazy {
        val file = File("src/main/res/xml/data_extraction_rules.xml")
        check(file.isFile) { "data extraction rules absent at ${file.absolutePath}" }
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
    }

    private fun section(tag: String): Element {
        val nodes = root.getElementsByTagName(tag)
        assertEquals("exactly one <$tag>", 1, nodes.length)
        return nodes.item(0) as Element
    }

    private fun excludedDomains(tag: String): Set<String> {
        val nodes = section(tag).getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .filter { it.getAttribute("path") == "." }
            .map { it.getAttribute("domain") }
            .toSet()
    }

    private fun assertAllExcluded(tag: String) {
        val missing = DOMAINS - excludedDomains(tag)
        assertTrue("<$tag> does not exclude (path \".\") $missing", missing.isEmpty())
    }

    @Test
    fun everyDomainExcludedCloud() = assertAllExcluded("cloud-backup")

    @Test
    fun everyDomainExcludedTransfer() = assertAllExcluded("device-transfer")

    @Test
    fun noInclude() {
        assertEquals("<include> elements", 0, root.getElementsByTagName("include").length)
    }

    private companion object {
        val DOMAINS = setOf(
            "root", "file", "database", "sharedpref", "external",
            "device_root", "device_file", "device_database", "device_sharedpref",
        )
    }
}
