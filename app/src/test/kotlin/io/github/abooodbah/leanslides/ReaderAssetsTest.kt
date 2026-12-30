package io.github.abooodbah.leanslides

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reader page's files and the desktop host's address rules. */
class ReaderAssetsTest {
    private val assets = File("src/main/assets")
    private val origin = ReaderAssets.ORIGIN

    @Test
    fun everyReaderFileIsServedWithItsType() {
        val reader = File(assets, ReaderAssets.READER_ROOT)
        val files = reader.walkTopDown().filter { it.isFile }.toList()
        assertTrue("the reader files are missing", files.size >= 9)
        for (file in files) {
            val path = file.relativeTo(reader).invariantSeparatorsPath
            val asset = ReaderAssets.route("$origin/$path")
            assertNotNull(path, asset)
            assertEquals(path, "${ReaderAssets.READER_ROOT}/$path", asset!!.assetPath)
            assertTrue(path, File(assets, asset.assetPath).isFile)
        }
    }

    @Test
    fun typesAreTheDesktopHostsTypes() {
        fun type(path: String) = ReaderAssets.route("$origin/$path")?.contentType
        assertEquals("text/html; charset=utf-8", type("reader.html"))
        assertEquals("text/css; charset=utf-8", type("reader.css"))
        assertEquals("text/javascript; charset=utf-8", type("reader.js"))
        assertEquals("application/json", type("presets.json"))
        assertEquals("font/woff2", type("fonts/ibm-plex-sans-latin-400-normal.woff2"))
        assertEquals("image/png", type("icon.png"))
        assertNull(type("THIRD_PARTY_NOTICES.md"))
        assertNull(type("reader"))
        assertNull(type(".js"))
    }

    @Test
    fun theAppsOwnTwoFilesComeFromItsOwnFolder() {
        assertEquals("android/android-host.js", ReaderAssets.route("$origin/android-host.js")!!.assetPath)
        assertEquals("android/android.css", ReaderAssets.route("$origin/android.css")!!.assetPath)
        assertTrue(File(assets, "android/android-host.js").isFile)
        // The top bar's icons are files of the page's own origin: its policy allows no data addresses.
        for (icon in listOf("android-open-elsewhere", "android-notes", "android-present", "android-previous-page")) {
            val route = ReaderAssets.route("$origin/$icon.svg")!!
            assertEquals("android/$icon.svg", route.assetPath)
            assertEquals("image/svg+xml", route.contentType)
            assertTrue("$icon.svg is in the assets", File(assets, route.assetPath).isFile)
        }
        assertTrue(File(assets, "android/android.css").isFile)
        // The folder itself is not a page address.
        assertEquals("reader/android/android-host.js", ReaderAssets.route("$origin/android/android-host.js")!!.assetPath)
        assertTrue(!File(assets, "reader/android/android-host.js").exists())
    }

    @Test
    fun theDesktopsPathRule() {
        assertEquals("reader.js", ReaderAssets.assetPath("$origin/reader.js?x=1#y"))
        assertEquals("fonts/a.woff2", ReaderAssets.assetPath("$origin/fonts/a.woff2"))
        for (refused in listOf(
            "$origin/",
            "$origin",
            "$origin/deck/1/1/index.json",
            "$origin/../reader.js",
            "$origin/fonts/../reader.js",
            "$origin/./reader.js",
            "$origin/fonts//a.woff2",
            "$origin/fonts/",
            "$origin/%2e%2e/x.js",
            "$origin/reader.js%00.png",
            "$origin/a b.js",
            "$origin/a\\b.js",
            "$origin/" + "a".repeat(512) + ".js",
            "https://app.leanslides.invalid.example.com/reader.js",
            "http://app.leanslides.invalid/reader.js",
            "https://example.com/reader.js",
            "file:///android_asset/reader/reader.js",
        )) {
            assertNull(refused, ReaderAssets.assetPath(refused))
            assertNull(refused, ReaderAssets.route(refused))
        }
        // The desktop counts the whole address against 512 characters.
        val longest = "$origin/" + "a".repeat(512 - origin.length - 4) + ".js"
        assertEquals(512, longest.length)
        assertNotNull(ReaderAssets.assetPath(longest))
        assertNull(ReaderAssets.assetPath(longest.replace(".js", "a.js")))
    }

    @Test
    fun deckAddressesAreTheCoresNotTheAssets() {
        assertTrue(ReaderAssets.isDeckUrl("$origin/deck/1/1/index.json"))
        assertTrue(!ReaderAssets.isDeckUrl("$origin/decks/1/1/index.json"))
        assertTrue(!ReaderAssets.isDeckUrl("https://example.com/deck/1/1/index.json"))
    }

    @Test
    fun theHostScriptRunsBeforeTheReaderAndTheStylesheetFollowsItsOwn() {
        val desktop = File(assets, "reader/reader.html").readText()
        val page = ReaderAssets.page(desktop)
        val host = page.indexOf("<script src=\"/android-host.js\"></script>")
        val firstScript = page.indexOf("<script src=\"/i18n.js\"")
        val reader = page.indexOf("<script src=\"/reader.js\"")
        assertTrue("the host script is missing", host > 0)
        assertTrue("the host script must come before every reader script", host < firstScript && host < reader)
        assertEquals("the host script must not be deferred", -1, page.indexOf("android-host.js\" defer"))
        val css = page.indexOf("href=\"/reader.css\"")
        val ours = page.indexOf("href=\"/android.css\"")
        assertTrue("the app's stylesheet must come after reader.css", css in 1 until ours)
        assertEquals(1, Regex("android-host\\.js").findAll(page).count())
        // Nothing else of the desktop's page changes.
        assertEquals(
            desktop,
            page.replace("\n    <link rel=\"stylesheet\" href=\"/android.css\" />", "")
                .replace("<script src=\"/android-host.js\"></script>\n    ", ""),
        )
    }

    @Test(expected = IllegalStateException::class)
    fun aChangedDesktopPageStopsTheBuildsTests() {
        ReaderAssets.page("<html><script src=\"/reader.js\"></script></html>")
    }

    @Test
    fun thePageAddressCarriesTheLanguage() {
        assertEquals("https://app.leanslides.invalid/reader.html?lang=zh-CN", ReaderAssets.pageUrl("zh-CN", opening = false))
        assertEquals("https://app.leanslides.invalid/reader.html?lang=ja&opening=1", ReaderAssets.pageUrl("ja", opening = true))
        assertEquals("reader.html", ReaderAssets.assetPath(ReaderAssets.pageUrl("ja", opening = true)))
    }
}
