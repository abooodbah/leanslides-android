package io.github.abooodbah.leanslides

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Reads the source manifest. The merged manifest of the release APK is checked
 * again in CI with aapt2, because a library could add permissions there.
 */
class ManifestTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private val manifest: Element by lazy {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        factory.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml")).documentElement
    }

    private fun elements(name: String): List<Element> {
        val nodes = manifest.getElementsByTagName(name)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun Element.attr(name: String): String = getAttributeNS(android, name)

    private fun Element.children(name: String): List<Element> {
        val nodes = getElementsByTagName(name)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun actions(filter: Element) = filter.children("action").map { it.attr("name") }

    private fun data(filter: Element, name: String) =
        filter.children("data").map { it.attr(name) }.filter { it.isNotEmpty() }

    @Test
    fun requestsNoPermissions() {
        val requested = elements("uses-permission") + elements("uses-permission-sdk-23")
        assertEquals(emptyList<String>(), requested.map { it.attr("name") })
    }

    @Test
    fun opensEveryPowerPointTypeFromOtherApps() {
        val view = elements("intent-filter").filter { "android.intent.action.VIEW" in actions(it) }
        val types = view.flatMap { data(it, "mimeType") }
        // Intent filters compare MIME types exactly. Apps send the macro
        // types both as registered (macroEnabled) and in lower case.
        for (type in PRESENTATION_TYPES + PRESENTATION_TYPES.map { it.lowercase() }) {
            assertTrue("VIEW filters accept $type: $types", type in types)
        }
        // A filter with a MIME type and no scheme also matches file: URIs,
        // which the app could not read without storage permission.
        for (filter in view) {
            assertEquals("every VIEW filter names its scheme", listOf("content"), data(filter, "scheme"))
        }
        // A legacy .ppt or an .odp opened another way gets the desktop's
        // plain message, but the app does not offer itself for them.
        assertTrue("legacy .ppt is not claimed", "application/vnd.ms-powerpoint" !in types)
        assertTrue(".odp is not claimed", "application/vnd.oasis.opendocument.presentation" !in types)
    }

    @Test
    fun genericBinaryDataIsMatchedByName() {
        val view = elements("intent-filter").filter { "android.intent.action.VIEW" in actions(it) }
        val byName = view.filter { "application/octet-stream" in data(it, "mimeType") }
        assertEquals("one VIEW filter matches generic data by name", 1, byName.size)
        val filter = byName.single()
        assertTrue("ZIP data too", "application/zip" in data(filter, "mimeType"))
        val patterns = data(filter, "pathPattern")
        for (extension in EXTENSIONS) {
            // pathPattern is not greedy, so each number of dots before the
            // extension needs its own pattern.
            for (pattern in listOf(".*\\\\.$extension", ".*\\\\..*\\\\.$extension", ".*\\\\..*\\\\..*\\\\.$extension")) {
                assertTrue("$pattern in $patterns", pattern in patterns)
            }
        }
    }

    @Test
    fun sharedPresentationsOpenHere() {
        val send = elements("intent-filter").filter { "android.intent.action.SEND" in actions(it) }
        val types = send.flatMap { data(it, "mimeType") }
        for (type in PRESENTATION_TYPES) assertTrue("SEND filters accept $type: $types", type in types)
    }

    @Test
    fun webViewSendsNothing() {
        val meta = elements("meta-data").associate { it.attr("name") to it.attr("value") }
        assertEquals("true", meta["android.webkit.WebView.MetricsOptOut"])
        assertEquals("false", meta["android.webkit.WebView.EnableSafeBrowsing"])
    }

    @Test
    fun noBackupOfTheReadersSettings() {
        val application = elements("application").single()
        assertEquals("false", application.attr("allowBackup"))
    }

    companion object {
        val PRESENTATION_TYPES = listOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.openxmlformats-officedocument.presentationml.template",
            "application/vnd.ms-powerpoint.presentation.macroEnabled.12",
            "application/vnd.ms-powerpoint.slideshow.macroEnabled.12",
            "application/vnd.ms-powerpoint.template.macroEnabled.12",
        )

        val EXTENSIONS = listOf("pptx", "ppsx", "potx", "pptm", "ppsm", "potm")
    }
}
