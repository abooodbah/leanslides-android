package io.github.abooodbah.leanslides

import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The round button at the bottom right, the sheet it opens with the slide
 * thumbnails, and the settings sheet (docs/SPEC.md section 4). Every size and
 * position is read from the page as a real rectangle.
 */
@RunWith(AndroidJUnit4::class)
class SlidesSheetTest {
    private val prefs get() = Reader.context.getSharedPreferences("reader", Context.MODE_PRIVATE)

    @Before
    fun start() {
        Reader.assumeReader()
        Reader.quietFullScreenNotice()
        prefs.edit().clear().commit()
    }

    @After
    fun forget() {
        prefs.edit().clear().commit()
    }

    private fun openSheet(scenario: ActivityScenario<MainActivity>) {
        Reader.tap(scenario, "#slidesButton")
        Reader.waitFor(scenario, "!document.getElementById('slidesSheet').hidden")
    }

    private fun sheetShown(scenario: ActivityScenario<MainActivity>) =
        Reader.js(scenario, "(function(){var e=document.getElementById('slidesSheet');return !!e&&!e.hidden})()") == true

    @Test
    fun theButtonIsA48PxRoundButtonSixteenPxFromTheRightAndAboveTheBar() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            for (dp in listOf(411, 360, 320)) {
                Page.narrow(scenario, dp)
                val button = Page.shownBox(scenario, "#slidesButton")
                assertEquals("width at $dp dp", 48.0, button.width, 0.5)
                assertEquals("height at $dp dp", 48.0, button.height, 0.5)
                assertEquals("16 px from the right edge at $dp dp", 16.0, Page.width(scenario) - button.right, 0.5)
                val bar = Page.shownBox(scenario, ".status")
                assertEquals("16 px above the bar at $dp dp", 16.0, bar.top - button.bottom, 0.5)
            }
        }
    }

    @Test
    fun theButtonLooksLikeLeanMarksInEveryTheme() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("50%", Page.style(scenario, "#slidesButton", "border-top-left-radius"))
            assertTrue("a 1 px border (drawn in whole device pixels)", Page.style(scenario, "#slidesButton", "border-top-width").removeSuffix("px").toDouble() in 0.5..1.0)
            assertEquals("solid", Page.style(scenario, "#slidesButton", "border-top-style"))
            assertTrue(Page.style(scenario, "#slidesButton", "box-shadow").contains("0px 2px 8px"))
            val icon = Reader.js(
                scenario,
                "(function(){var s=document.querySelector('#slidesButton svg');var p=s.querySelector('path');var c=getComputedStyle(s);" +
                    "return {w:s.getBoundingClientRect().width,h:s.getBoundingClientRect().height,d:p.getAttribute('d')," +
                    "stroke:c.strokeWidth,fill:c.fill,cap:c.strokeLinecap}})()",
            ) as JSONObject
            assertEquals(20.0, icon.getDouble("w"), 0.5)
            assertEquals(20.0, icon.getDouble("h"), 0.5)
            assertEquals("M2 4h12M2 8h12M2 12h8", icon.getString("d"))
            assertEquals("1.6px", icon.getString("stroke"))
            assertEquals("none", icon.getString("fill"))
            assertEquals("round", icon.getString("cap"))
            for (theme in listOf("light", "dark", "dim", "dusk", "system")) {
                Reader.js(scenario, "document.getElementById('settingsButton').click()")
                Reader.js(scenario, "document.querySelector('input[name=settings-theme][value=$theme]').click()")
                Reader.waitFor(scenario, "document.getElementById('themeSwatch').dataset.swatch === '$theme'")
                Reader.js(scenario, "document.getElementById('settingsClose').click()")
                assertEquals(theme, Page.resolved(scenario, "background-color", "var(--surface)"), Page.style(scenario, "#slidesButton", "background-color"))
                assertEquals(theme, Page.resolved(scenario, "color", "var(--text-primary)"), Page.style(scenario, "#slidesButton", "color"))
                assertEquals(theme, Page.resolved(scenario, "border-top-color", "var(--border)"), Page.style(scenario, "#slidesButton", "border-top-color"))
            }
        }
    }

    @Test
    fun theButtonKeepsItsCornerInARightToLeftLanguageAndFile() {
        Reader.open("android/features/arabic.pptx").use { scenario ->
            Reader.waitForDeck(scenario)
            val button = Page.shownBox(scenario, "#slidesButton")
            assertEquals(16.0, Page.width(scenario) - button.right, 0.5)
            assertTrue("bottom right, not bottom left", button.left > Page.width(scenario) / 2)
        }
    }

    @Test
    fun theButtonHasItsNameAndTheDialogAttributes() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            fun attr(name: String) = Reader.js(scenario, "document.getElementById('slidesButton').getAttribute('$name')")
            assertEquals("Slides", attr("aria-label"))
            assertEquals("dialog", attr("aria-haspopup"))
            assertEquals("false", attr("aria-expanded"))
            assertEquals("slidesSheet", attr("aria-controls"))
            for ((language, word) in listOf("zh-CN" to "幻灯片", "ru" to "Слайды", "ja" to "スライド")) {
                Page.setLanguage(scenario, language)
                Reader.waitFor(scenario, "document.getElementById('slidesButton').getAttribute('aria-label') === '$word'")
            }
            openSheet(scenario)
            assertEquals("true", attr("aria-expanded"))
            assertEquals("スライド", Reader.text(scenario, "#slidesSheetTitle"))
        }
    }

    @Test
    fun theButtonCoversNeitherTheFittedSlideNorTheLastLineOfTheNotes() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('stage').dataset.zoom === 'fit'")
            for (dp in listOf(411, 360, 320)) {
                Page.narrow(scenario, dp)
                val button = Page.shownBox(scenario, "#slidesButton")
                val slide = Page.shownBox(scenario, "#stage .slide-frame")
                assertFalse("the fitted slide at $dp dp: $slide, the button: $button", button.overlaps(slide))
            }
            // With the notes open, the last line scrolls clear of the button.
            Page.narrow(scenario, 411)
            Reader.tap(scenario, "#notesButton")
            Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
            val button = Page.shownBox(scenario, "#slidesButton")
            val slide = Page.shownBox(scenario, "#stage .slide-frame")
            assertFalse("the fitted slide with the notes open", button.overlaps(slide))
            Reader.js(scenario, "(function(){var n=document.getElementById('notesPanel');n.scrollTop=n.scrollHeight})()")
            val last = Reader.js(
                scenario,
                "(function(){var t=document.getElementById('notesText');var r=document.createRange();r.selectNodeContents(t);" +
                    "var rects=r.getClientRects();var l=rects[rects.length-1];return {l:l.left,t:l.top,r:l.right,b:l.bottom}})()",
            ) as JSONObject
            val line = Box(last.getDouble("l"), last.getDouble("t"), last.getDouble("r"), last.getDouble("b"))
            assertFalse("the last line of the notes $line, the button $button", button.overlaps(line))
        }
    }

    @Test
    fun aSlideTallerThanWideKeepsClearOfTheButton() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('stage').dataset.zoom === 'fit'")
            // The reader sizes the frame from its data-width and data-height; a
            // portrait page size stands in for a portrait deck.
            Reader.js(
                scenario,
                "(function(){var f=document.querySelector('#stage .slide-frame');f.dataset.width='540';f.dataset.height='960';" +
                    "window.dispatchEvent(new Event('resize'))})()",
            )
            Reader.waitFor(scenario, "document.documentElement.hasAttribute('data-tall-slide')")
            Reader.waitFor(
                scenario,
                "(function(){var r=document.querySelector('#stage .slide-frame').getBoundingClientRect();return r.height>r.width*1.5})()",
            )
            Thread.sleep(1_000)
            val button = Page.shownBox(scenario, "#slidesButton")
            val slide = Page.shownBox(scenario, "#stage .slide-frame")
            val where = "stage ${Page.box(scenario, "#stage")}, margin ${Page.style(scenario, "#stage", "margin-bottom")}, " +
                "bar ${Page.box(scenario, ".status")}"
            assertFalse("the tall slide $slide, the button $button, $where", button.overlaps(slide))
        }
    }

    @Test
    fun theButtonIsHiddenWithNothingToListWhileASheetOrTheSettingsAreOpenAndInAShow() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertTrue(Page.shown(scenario, "#slidesButton"))
            Reader.tap(scenario, "#settingsButton")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            assertFalse("hidden while the settings are open", Page.shown(scenario, "#slidesButton"))
            Reader.tap(scenario, "#settingsClose")
            Reader.waitFor(scenario, "document.getElementById('settingsPanel').hidden")
            assertTrue(Page.shown(scenario, "#slidesButton"))
            openSheet(scenario)
            assertFalse("hidden while the sheet is open", Page.shown(scenario, "#slidesButton"))
            Reader.tap(scenario, "#slidesSheet .android-sheet-close")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            Reader.tap(scenario, "#presentButton")
            Reader.waitFor(scenario, "document.documentElement.hasAttribute('data-presenting')")
            assertFalse("hidden in a show", Page.shown(scenario, "#slidesButton"))
        }
    }

    @Test
    fun theButtonIsNotThereWithoutAPresentation() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.documentElement.removeAttribute('data-has-document')")
            assertFalse(Page.shown(scenario, "#slidesButton"))
        }
    }

    /**
     * The sheet and the thumbnail pane in it stay out of the document until
     * the first tap on the round button. With them in the page the first
     * slide was drawn up to about 3 s later on the emulator in a third of the
     * starts, so they are added when they are first wanted.
     */
    @Test
    fun theStripIsGoneAndTheSheetAndNoThumbnailIsInThePageBeforeTheSheetFirstOpens() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Thread.sleep(1_500)
            assertEquals("the thumbnails are not under the slide", 0, Reader.count(scenario, ".reader > #thumbs"))
            assertEquals("the sheet is not in the page yet", 0, Reader.count(scenario, "#slidesSheet"))
            assertEquals("nor its dimmed layer", 0, Reader.count(scenario, ".android-scrim"))
            assertEquals("nor the thumbnail pane", 0, Reader.count(scenario, "#thumbs"))
            assertEquals("none drawn yet", 0, Reader.count(scenario, "#thumbList [data-drawn]"))
            assertEquals("the stage has the room the strip had", 0, Reader.count(scenario, ".android-strip"))
            assertTrue("the round button is there from the start", Page.shown(scenario, "#slidesButton"))
            openSheet(scenario)
            assertEquals("the thumbnail pane is in the sheet", 1, Reader.count(scenario, "#slidesSheet #thumbs"))
            Reader.waitFor(scenario, "document.querySelectorAll('#thumbList [data-drawn=yes]').length === 5")
            Reader.tap(scenario, "#slidesSheet .android-sheet-close")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            openSheet(scenario)
            assertEquals("one sheet after the second open", 1, Reader.count(scenario, "#slidesSheet"))
            assertEquals("one pane after the second open", 1, Reader.count(scenario, "#thumbs"))
        }
    }

    @Test
    fun theSheetHoldsTheThumbnailsInTwoColumnsWithTheCurrentOneMarkedAndInView() {
        Reader.open(Reader.LONG).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('androidNext').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 300'")
            for (dp in listOf(411, 320)) {
                Page.narrow(scenario, dp)
                openSheet(scenario)
                assertEquals("Slides", Reader.text(scenario, "#slidesSheetTitle")?.trim()?.lowercase()?.replaceFirstChar { it.uppercase() })
                val sheet = Page.shownBox(scenario, "#slidesSheet")
                assertEquals("the sheet reaches the bottom edge", Page.height(scenario), sheet.bottom, 0.5)
                assertEquals("and both sides", 0.0, sheet.left, 0.5)
                assertEquals(Page.width(scenario), sheet.right, 0.5)
                val lefts = Reader.js(
                    scenario,
                    "JSON.stringify(Array.from(document.querySelectorAll('#thumbList .thumb')).slice(0,6).map(function(e){var r=e.getBoundingClientRect();return [Math.round(r.left),Math.round(r.top),Math.round(r.right)]}))",
                ) as String
                val cells = org.json.JSONArray(lefts)
                val columns = (0 until cells.length()).map { cells.getJSONArray(it).getInt(0) }.distinct()
                assertEquals("two columns at $dp dp: $lefts", 2, columns.size)
                assertTrue("both columns inside the sheet at $dp dp: $lefts", (0 until cells.length()).all { cells.getJSONArray(it).getInt(2) <= Page.width(scenario) })
                val frame = Page.shownBox(scenario, "#thumbList .thumb-frame")
                assertTrue("a thumbnail is not cut at $dp dp", frame.right <= Page.width(scenario) && frame.width > 100)
                assertEquals("the current slide is marked", "1", Reader.js(scenario, "document.querySelector('#thumbList [aria-current=true]').dataset.slide"))
                val inView = Reader.js(
                    scenario,
                    "(function(){var c=document.querySelector('#thumbList [aria-current=true]').getBoundingClientRect();var t=document.getElementById('thumbs').getBoundingClientRect();return c.top>=t.top-1&&c.bottom<=t.bottom+1})()",
                )
                assertEquals("the current slide is in view at $dp dp", true, inView)
                Reader.tap(scenario, "#slidesSheet .android-sheet-close")
                Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            }
        }
    }

    @Test
    fun theCurrentSlideIsInViewWhenTheSheetOpensDeepInALongDeck() {
        Reader.open(Reader.LONG).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.dispatchEvent(new KeyboardEvent('keydown',{key:'End',bubbles:true,cancelable:true}))")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 300 of 300'")
            openSheet(scenario)
            Reader.waitFor(
                scenario,
                "(function(){var c=document.querySelector('#thumbList [aria-current=true]').getBoundingClientRect();var t=document.getElementById('thumbs').getBoundingClientRect();return c.top>=t.top-1&&c.bottom<=t.bottom+1})()",
            )
            Reader.waitFor(scenario, "document.querySelector('#thumbList [aria-current=true] .thumb-frame .slide')")
            val drawn = Reader.count(scenario, "#thumbList [data-drawn]")
            assertTrue("only the thumbnails near the view are drawn: $drawn", drawn in 1..40)
        }
    }

    @Test
    fun aTapOnAThumbnailGoesToThatSlideAndClosesTheSheet() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            openSheet(scenario)
            Reader.waitFor(scenario, "document.querySelector('#thumbList .thumb:nth-child(4) .slide')")
            Reader.tap(scenario, "#thumbList .thumb:nth-child(4) .thumb-button")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 4 of 5'")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            assertEquals("false", Reader.js(scenario, "document.getElementById('slidesButton').getAttribute('aria-expanded')"))
        }
    }

    @Test
    fun theCloseButtonAScrimTapAndBackCloseTheSheet() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            openSheet(scenario)
            Reader.tap(scenario, "#slidesSheet .android-sheet-close")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            openSheet(scenario)
            // A tap on the dimmed page above the sheet.
            val sheet = Page.shownBox(scenario, "#slidesSheet")
            Reader.tapAt(scenario, Page.width(scenario) / 2, sheet.top / 2, "tap on the dimmed page")
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            openSheet(scenario)
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            scenario.onActivity { assertFalse("back closed the sheet, not the app", it.isFinishing) }
        }
    }

    @Test
    fun everyControlInTheSheetHasANameAndAFortyFourPxTarget() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            openSheet(scenario)
            Reader.waitFor(scenario, "document.querySelector('#thumbList .thumb:nth-child(1) .slide')")
            val close = Page.shownBox(scenario, "#slidesSheet .android-sheet-close")
            assertTrue("the close button is 44 px or more: $close", close.width >= 43.5 && close.height >= 43.5)
            assertEquals("[]", Page.badControls(scenario, "#slidesSheet", 44))
            val sheetOnly = Reader.js(
                scenario,
                "JSON.stringify(Array.from(document.querySelectorAll('#thumbList .thumb-button')).filter(function(b){var r=b.getBoundingClientRect();return r.width&&r.height}).filter(function(b){var r=b.getBoundingClientRect();return Math.min(r.width,r.height)<43.5||!b.getAttribute('aria-label')}).map(function(b){return b.getAttribute('aria-label')}))",
            )
            assertEquals("[]", sheetOnly)
        }
    }

    @Test
    fun nothingIsCutOffAt320DpWithTheSheetOrTextInFindInChineseJapaneseAndRussian() {
        for (language in listOf("zh-CN", "ja", "ru")) {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Page.setLanguage(scenario, language)
                Page.narrow(scenario, 320)
                assertEquals("$language, the bar", "[]", Page.overflow(scenario))
                openSheet(scenario)
                assertEquals("$language, the sheet", "[]", Page.overflow(scenario))
                Reader.tap(scenario, "#slidesSheet .android-sheet-close")
                Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
                Reader.js(
                    scenario,
                    "(function(){var i=document.getElementById('findInput');i.value='the';i.dispatchEvent(new Event('input',{bubbles:true}))})()",
                )
                Reader.waitFor(scenario, "document.getElementById('findCount').textContent !== ''")
                assertEquals("$language, Find has text", "[]", Page.overflow(scenario))
            }
            prefs.edit().clear().commit()
        }
    }

    // The settings sheet: the document reader's rules.

    @Test
    fun theSettingsOpenAsABottomSheetWithAHandleAndFortyFourPxChoicesAndTheVersion() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.tap(scenario, "#settingsButton")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            val panel = Page.shownBox(scenario, "#settingsPanel")
            assertEquals("the settings reach the bottom edge", Page.height(scenario), panel.bottom, 0.5)
            assertEquals(0.0, panel.left, 0.5)
            assertEquals(Page.width(scenario), panel.right, 0.5)
            assertTrue("a sheet, not a side panel: ${panel.width} by ${panel.height}", panel.top > 100)
            assertEquals("32px", Page.style(scenario, "#settingsPanel", "width", "::before"))
            assertEquals("4px", Page.style(scenario, "#settingsPanel", "height", "::before"))
            assertEquals("16px", Page.style(scenario, "#settingsPanel", "border-top-left-radius"))
            val choices = Reader.js(
                scenario,
                "JSON.stringify(Array.from(document.querySelectorAll('#settingsPanel .settings-choice')).map(function(c){return Math.round(c.getBoundingClientRect().height)}))",
            ) as String
            assertTrue("every choice is 44 px or more: $choices", org.json.JSONArray(choices).let { a -> (0 until a.length()).all { a.getInt(it) >= 44 } })
            Reader.waitFor(scenario, "document.getElementById('androidVersion') !== null")
            assertTrue("the version is shown", Page.shown(scenario, "#androidVersion"))
            assertFalse("no keyboard shortcuts on a phone", Page.shown(scenario, "#shortcutList"))
            // The slide keeps its width behind the sheet.
            assertEquals("0px", Page.style(scenario, ".reader", "margin-right"))
        }
    }
}
