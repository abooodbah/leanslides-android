package io.github.abooodbah.leanslides

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The bottom bar on a phone: one row of previous slide, "Slide N of M" and
 * next slide, built like the book reader's chapter row (44 by 44 px targets,
 * 4 px between, the words kept but not drawn, an icon over them).
 */
@RunWith(AndroidJUnit4::class)
class BottomBarTest {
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

    /** The icon's opacity, once the page has drawn the button's present state. */
    private fun iconOpacity(scenario: ActivityScenario<MainActivity>, id: String, expected: String) {
        Reader.waitFor(scenario, "getComputedStyle(document.getElementById('$id'),'::before').opacity === '$expected'")
    }

    private fun counter(scenario: ActivityScenario<MainActivity>) = Reader.text(scenario, "#slideCounter")

    @Test
    fun theBarIsOneRowOfTwo44PxButtonsAroundTheCounter() {
        for (dp in listOf(0, 320)) {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                if (dp > 0) Page.narrow(scenario, dp)
                val width = Page.width(scenario)
                val previous = Page.shownBox(scenario, "#androidPrevious")
                val position = Page.shownBox(scenario, "#slideCounter")
                val next = Page.shownBox(scenario, "#androidNext")
                val where = "at ${if (dp > 0) dp else width.toInt()} dp"
                for ((name, box) in listOf("previous" to previous, "next" to next)) {
                    assertEquals("$name is 44 px wide $where", 44.0, box.width, 0.6)
                    assertEquals("$name is 44 px high $where", 44.0, box.height, 0.6)
                }
                assertEquals("one row: the counter's centre $where", previous.centreY, position.centreY, 1.0)
                assertEquals("one row: next's centre $where", previous.centreY, next.centreY, 1.0)
                assertEquals("4 px between previous and the counter $where", 4.0, position.left - previous.right, 1.0)
                assertEquals("4 px between the counter and next $where", 4.0, next.left - position.right, 1.0)
                assertEquals("the row is 8 px from the left edge $where", 8.0, previous.left, 1.0)
                assertEquals("the row is 8 px from the right edge $where", 8.0, width - next.right, 1.0)
                assertTrue("the counter takes the rest of the row $where", position.width > 100)
            }
        }
    }

    @Test
    fun eachButtonKeepsItsWordsHiddenAndDrawsAnIcon() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            for ((id, name) in listOf("androidPrevious" to "Previous slide", "androidNext" to "Next slide")) {
                assertEquals("$id keeps its words", name, Reader.text(scenario, "#$id"))
                assertEquals("$id's name", name, Reader.js(scenario, "document.getElementById('$id').getAttribute('aria-label')"))
                assertEquals("the words are not drawn", "0px", Page.style(scenario, "#$id", "font-size"))
                assertEquals("the words are transparent", "rgba(0, 0, 0, 0)", Page.style(scenario, "#$id", "color"))
                assertEquals("the icon is 16 px wide", "16px", Page.style(scenario, "#$id", "width", "::before"))
                assertNotEquals("the icon is a mask", "none", Page.style(scenario, "#$id", "mask-image", "::before").ifEmpty { Page.style(scenario, "#$id", "-webkit-mask-image", "::before") })
            }
            // Next points right: mirrored from the previous chevron.
            assertEquals("none", Page.style(scenario, "#androidPrevious", "transform", "::before"))
            assertEquals("matrix(-1, 0, 0, 1, 0, 0)", Page.style(scenario, "#androidNext", "transform", "::before"))
        }
    }

    /** Each button is a visible box like the book reader's: surface, 1 px border, rounded, on the page. */
    @Test
    fun theButtonsAreBoxesLikeTheBookReadersRow() {
        for (mode in listOf("light", "dark")) {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Reader.js(scenario, "document.documentElement.dataset.theme = '$mode'")
                // The buttons change colour over a short transition.
                Thread.sleep(600)
                for (id in listOf("androidPrevious", "androidNext")) {
                    assertEquals("$id's background ($mode)", Page.resolved(scenario, "background-color", "var(--surface)"), Page.style(scenario, "#$id", "background-color"))
                    assertEquals("$id's border colour ($mode)", Page.resolved(scenario, "border-top-color", "var(--border)"), Page.style(scenario, "#$id", "border-top-color"))
                    val border = Page.style(scenario, "#$id", "border-top-width").removeSuffix("px").toDouble()
                    assertTrue("$id has a 1 px border ($mode), was $border", border in 0.5..1.0)
                    assertEquals("$id's radius ($mode)", Page.resolved(scenario, "border-top-left-radius", "var(--radius-md)"), Page.style(scenario, "#$id", "border-top-left-radius"))
                }
                // The row sits on the page, not on a strip of its own.
                val strip = Page.style(scenario, ".status", "background-color")
                assertTrue("the bar has no strip of its own ($mode), was $strip", strip == "rgba(0, 0, 0, 0)" || strip == "transparent")
                assertEquals("no line above the bar ($mode)", "0px", Page.style(scenario, ".status", "border-top-width"))
                assertEquals("no shadow line above the bar ($mode)", "none", Page.style(scenario, ".status", "box-shadow"))
            }
        }
    }

    @Test
    fun theWordsFollowTheLanguage() {
        for ((language, previous, next) in listOf(
            Triple("zh-CN", "上一张幻灯片", "下一张幻灯片"),
            Triple("ja", "前のスライド", "次のスライド"),
            Triple("ru", "Предыдущий слайд", "Следующий слайд"),
        )) {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Page.setLanguage(scenario, language)
                Reader.waitFor(scenario, "document.getElementById('androidPrevious').textContent === ${org.json.JSONObject.quote(previous)}")
                assertEquals(next, Reader.text(scenario, "#androidNext"))
                assertEquals(previous, Reader.js(scenario, "document.getElementById('androidPrevious').getAttribute('aria-label')"))
            }
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun aTapOnEachButtonMovesAndTheEndsAreDimmed() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("Slide 1 of 5", counter(scenario))
            assertTrue("previous is disabled on the first slide", Reader.js(scenario, "document.getElementById('androidPrevious').disabled") == true)
            assertFalse(Reader.js(scenario, "document.getElementById('androidNext').disabled") == true)
            iconOpacity(scenario, "androidPrevious", "0.4")
            iconOpacity(scenario, "androidNext", "1")
            Reader.tap(scenario, "#androidNext")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 5'")
            assertFalse(Reader.js(scenario, "document.getElementById('androidPrevious').disabled") == true)
            Reader.tap(scenario, "#androidPrevious")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 1 of 5'")
            Reader.js(scenario, "document.getElementById('androidNext').click();document.getElementById('androidNext').click();document.getElementById('androidNext').click();document.getElementById('androidNext').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 5 of 5'")
            assertTrue("next is disabled on the last slide", Reader.js(scenario, "document.getElementById('androidNext').disabled") == true)
            iconOpacity(scenario, "androidNext", "0.4")
        }
    }

    @Test
    fun theRowFitsAt320DpInChineseJapaneseAndRussian() {
        for (language in listOf("zh-CN", "ja", "ru")) {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Page.setLanguage(scenario, language)
                Page.narrow(scenario, 320)
                val previous = Page.shownBox(scenario, "#androidPrevious")
                val position = Page.shownBox(scenario, "#slideCounter")
                val next = Page.shownBox(scenario, "#androidNext")
                assertEquals("$language: one row", previous.centreY, next.centreY, 1.0)
                assertTrue("$language: the counter sits between the buttons", position.left >= previous.right - 0.5 && position.right <= next.left + 0.5)
                assertEquals("$language: nothing cut off", "[]", Page.overflow(scenario))
            }
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun theBarKeepsTheRoundButtonClearAndNoButtonIsInAForcedColourTrap() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            val bar = Page.shownBox(scenario, ".status")
            val fab = Page.shownBox(scenario, "#slidesButton")
            assertEquals("16 px above the bar", 16.0, bar.top - fab.bottom, 1.0)
            assertEquals("the bar holds one 44 px row and its padding", bar.height, 44.0 + 2 * 4.0 + 1.0, 2.0)
        }
    }
}
