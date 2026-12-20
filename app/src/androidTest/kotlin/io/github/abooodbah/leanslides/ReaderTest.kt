package io.github.abooodbah.leanslides

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The reader page on the phone: opening, slides, thumbnails, notes, links. */
@RunWith(AndroidJUnit4::class)
class ReaderTest {
    @Before
    fun needsTheReader() = Reader.assumeReader()

    @Test
    fun aSmallDeckShowsItsFirstSlideAndThumbnails() {
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("smoke.pptx", Reader.text(scenario, "#fileName"))
            assertEquals("Slide 1 of 3", Reader.text(scenario, "#slideCounter"))
            // The thumbnail pane is added to the page with the sheet, on the first open.
            Reader.tap(scenario, "#slidesButton")
            Reader.waitFor(scenario, "!document.getElementById('slidesSheet').hidden")
            assertEquals(3, Reader.count(scenario, "#thumbList > li"))
            Reader.tap(scenario, "#slidesSheet .android-sheet-close")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            assertTrue(Reader.text(scenario, "#stage").orEmpty().contains("LeanSlides smoke test"))
        }
    }

    @Test
    fun aSwipeTurnsToTheNextSlideAndBack() {
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.swipe(scenario, toNext = true)
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 3'")
            Reader.swipe(scenario, toNext = false)
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 1 of 3'")
        }
    }

    @Test
    fun thumbnailsAreInTheSlidesSheetAndATapGoesToTheSlide() {
        Reader.open(Reader.LONG).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("the strip under the slide is gone", false, Page.shown(scenario, "#thumbs"))
            Reader.tap(scenario, "#slidesButton")
            Reader.waitFor(scenario, "!document.getElementById('slidesSheet').hidden")
            assertEquals(300, Reader.count(scenario, "#thumbList > li"))
            Reader.waitFor(scenario, "document.querySelector('#thumbList > li:nth-child(5) .slide')")
            Reader.tap(scenario, "#thumbList > li:nth-child(5) button")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 5 of 300'")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
        }
    }

    @Test
    fun notesShowUnderTheSlide() {
        Reader.open("android/features/arabic.pptx").use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('notesButton').click()")
            Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
            assertTrue(Reader.text(scenario, "#notesText").orEmpty().any { it in '\u0600'..'\u06FF' })
        }
    }

    @Test
    fun everyPowerPointKindOpens() {
        for (kind in listOf("pptx", "ppsx", "potx", "pptm", "ppsm", "potm")) {
            Reader.open("android/kinds/deck.$kind", "application/octet-stream").use { scenario ->
                Reader.waitForDeck(scenario)
                assertEquals(kind, "deck.$kind", Reader.text(scenario, "#fileName"))
            }
        }
    }

    @Test
    fun filesTheReaderDoesNotShowGetTheDesktopsMessages() {
        val expected = mapOf(
            "android/kinds/legacy.ppt" to "PowerPoint 97",
            "android/kinds/encrypted.pptx" to "password",
            "desktop/tests/hosts/fixtures/fallback.odp" to "OpenDocument",
            "android/kinds/text-named.pptx" to "not a presentation",
            "android/damaged/zip-bomb.pptx" to "expands far more",
        )
        for ((name, words) in expected) {
            Reader.open(name, "application/octet-stream").use { scenario ->
                Reader.waitForFallback(scenario)
                val shown = (Reader.text(scenario, "#stateEyebrow") + " " + Reader.text(scenario, "#stateMessage"))
                assertTrue("$name: $shown", shown.contains(words, ignoreCase = true))
            }
        }
    }

    @Test
    fun aFileLargerThanTheLimitIsNotReadToTheEnd() {
        for (name in listOf("huge.pptx", "huge.pptx-nosize")) {
            Reader.open(name).use { scenario ->
                Reader.waitForFallback(scenario)
                assertTrue(Reader.text(scenario, "#stateMessage").orEmpty().contains("64 MB"))
                // Stopped at the limit, not read to the end (65 MiB).
                assertTrue(Reader.written(name) <= PresentationReader.MAX_BYTES + 2 * 64 * 1024)
            }
        }
    }

    @Test
    fun aDownloadCutShortGetsTheCoresMessage() {
        Reader.open("${Reader.SMOKE}-cut").use { scenario ->
            Reader.waitForFallback(scenario)
            assertEquals("smoke.pptx", Reader.text(scenario, "#stateTitle"))
        }
    }

    @Test
    fun aLinkOpensOnlyAfterTheReaderAsksAndOnlyAsTheDesktopRuleAllows() {
        val opened = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        // Catches what the app starts, and stops it starting.
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW || intent.component?.packageName == Reader.context.packageName) return null
                opened += intent
                return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
        }
        Reader.instrumentation.addMonitor(monitor)
        try {
            Reader.open("android/features/objects.pptx").use { scenario ->
                Reader.waitForDeck(scenario)
                val links = Reader.js(scenario, "Array.from(document.querySelectorAll('#stage .slide-link')).map(function(a){return a.dataset.href}).join(' ')") as String
                val step = Reader.js(scenario, "document.getElementById('slideCounter').textContent") as String
                // Find the slide with the links.
                var tries = 0
                var found = links
                while (!found.contains("mailto:") && tries < 12) {
                    Reader.js(scenario, "document.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight',bubbles:true}))")
                    Thread.sleep(400)
                    found = Reader.js(scenario, "Array.from(document.querySelectorAll('#stage .slide-link')).map(function(a){return a.dataset.href}).join(' ')") as String
                    tries++
                }
                assertTrue("a slide has a mail link ($step): $found", found.contains("mailto:"))
                Reader.js(scenario, "Array.from(document.querySelectorAll('#stage .slide-link')).filter(function(a){return a.dataset.href.indexOf('mailto:')===0})[0].click()")
                Reader.waitFor(scenario, "!document.getElementById('linkDialog').hidden")
                assertEquals("nothing opens before the reader asks", 0, opened.size)
                Reader.js(scenario, "document.getElementById('linkOpen').click()")
                val deadline = System.currentTimeMillis() + 10_000
                while (opened.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(100)
                assertEquals(1, opened.size)
                // The desktop rule drops attach= before the mail app sees it.
                assertEquals("mailto:someone@example.com?subject=Slides", opened[0].dataString)
                assertTrue(opened[0].hasCategory(Intent.CATEGORY_BROWSABLE))

                // A link the desktop rule refuses never leaves the app.
                Reader.js(scenario, "window.chrome.webview.postMessage(JSON.stringify({type:'link',href:'javascript:alert(1)'}))")
                Reader.waitFor(scenario, "!document.getElementById('statusToast').hidden")
                assertTrue(Reader.text(scenario, "#statusToast").orEmpty().contains("web and email links only"))
                assertEquals(1, opened.size)
            }
        } finally {
            Reader.instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun theMailLinkLosesItsAttachmentOnTheWayOut() {
        assertEquals("mailto:a@example.com?subject=Hi", Deck.normalizeLink("mailto:a@example.com?subject=Hi&attach=/etc/hosts"))
        assertNull(Deck.normalizeLink("file:///sdcard/Download/a.pptx"))
        assertNotNull(Deck.normalizeLink("https://example.com/"))
    }
}
