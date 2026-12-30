package io.github.abooodbah.leanslides

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What the page may reach. Every request goes through the app
 * (shouldInterceptRequest): the reader's own files and the current deck's
 * addresses are answered as the desktop host answers them, and everything
 * else gets 404 without leaving the phone.
 */
@RunWith(AndroidJUnit4::class)
class SafetyTest {
    @Before
    fun needsTheReader() = Reader.assumeReader()

    private val origin = ReaderAssets.ORIGIN

    @Test
    fun theDesktopsNetworkDeckReachesNothingOutsideTheApp() {
        // network.pptm links pictures, media and objects on remote and local
        // hosts and has a macro project. Every slide is drawn; nothing is fetched.
        Reader.open(Reader.NETWORK, "application/vnd.ms-powerpoint.presentation.macroEnabled.12").use { scenario ->
            Reader.waitForDeck(scenario)
            val count = Reader.js(scenario, "Number(document.documentElement.dataset.slides)") as Number
            for (slide in 2..count.toInt()) {
                Reader.js(scenario, "document.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true}))")
                Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent.indexOf('Slide $slide of') === 0")
            }
            Reader.waitFor(scenario, "document.documentElement.dataset.renderState === 'ready'")
            Thread.sleep(1500)
            val activity = Reader.activity(scenario)
            val outside = activity.blockedRequests.filter { !it.startsWith("$origin/") }
            assertEquals("requests that left the page's origin", emptyList<String>(), outside)
            assertTrue("the reader says the macros never run", Reader.text(scenario, "#notice").orEmpty().contains("macro", ignoreCase = true))
        }
    }

    @Test
    fun deckAddressesAnswerAsTheDesktopHostDoes() {
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            val deck = Reader.js(scenario, "(function(){var d=document.querySelector('#stage .slide');return 1})()")
            assertEquals(1, (deck as Number).toInt())
            val base = HostMessages.deckUrl(1, 1)
            // The page sees the type without its charset: WebView keeps the
            // charset apart (WebResourceResponse's encoding) and decodes with it.
            assertEquals("200|application/json|nosniff|no-store", Reader.fetch(scenario, "${base}index.json"))
            assertEquals("200|application/json|nosniff|no-store", Reader.fetch(scenario, "${base}slide/2.json"))
            assertEquals("200|application/json|nosniff|no-store", Reader.fetch(scenario, "${base}details.json"))
            assertEquals("200|image/png|nosniff|no-store", Reader.fetch(scenario, "${base}media?id=ppt%2Fmedia%2Fimage1.png"))
            for (refused in listOf(
                "${base}slide/3.json", // past the end
                "${base}slide/01.json",
                "${base}media?id=ppt%2Fslides%2Fslide1.xml", // not a picture
                "$origin/deck/1/2/index.json", // another generation
                "$origin/deck/2/1/index.json", // another tab
                "$origin/deck/1/1/../index.json",
            )) {
                assertEquals(refused, "404", Reader.fetch(scenario, refused).substringBefore('|'))
            }
            assertEquals("a POST", "404", Reader.fetch(scenario, "${base}index.json", "POST").substringBefore('|'))
        }
    }

    @Test
    fun onlyTheReadersOwnFilesAreServed() {
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("200", Reader.fetch(scenario, "$origin/reader.js").substringBefore('|'))
            assertEquals("200", Reader.fetch(scenario, "$origin/fonts/ibm-plex-sans-latin-400-normal.woff2").substringBefore('|'))
            // An address with a NUL in it is never served. On API 34 the
            // page's fetch fails outright rather than getting 404.
            val nul = Reader.fetch(scenario, "$origin/reader.js%00.png")
            assertTrue(nul, nul == "error" || nul.startsWith("404|"))
            for (refused in listOf(
                "$origin/%2e%2e/AndroidManifest.xml",
                "$origin/README.md",
                "$origin/fonts/",
                "$origin/android/android-host.js",
            )) {
                assertEquals(refused, "404", Reader.fetch(scenario, refused).substringBefore('|'))
            }
            // Another origin is refused by the app too; the page's own policy
            // (connect-src 'self') stops it even earlier.
            assertEquals("error", Reader.fetch(scenario, "https://example.com/"))
        }
    }

    @Test
    fun anOlderDecksAddressesStopAnsweringWhenAnotherOpens() {
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            // What Android does when Open with reaches the app while it is on top.
            var launched: android.content.Intent? = null
            scenario.onActivity {
                launched = it.intent
                Reader.instrumentation.callActivityOnNewIntent(it, Reader.viewIntent(FixtureProvider.uri(Reader.GARDEN)))
            }
            Reader.waitFor(scenario, "document.getElementById('fileName').textContent === 'community-garden-plan.pptx'")
            Reader.waitForDeck(scenario)
            assertEquals("404", Reader.fetch(scenario, "${HostMessages.deckUrl(1, 1)}index.json").substringBefore('|'))
            assertEquals("200", Reader.fetch(scenario, "${HostMessages.deckUrl(2, 2)}index.json").substringBefore('|'))
            // ActivityScenario follows the activity by its intent; give the
            // launch intent back so the scenario can close it.
            scenario.onActivity { it.intent = launched }
        }
    }
}
