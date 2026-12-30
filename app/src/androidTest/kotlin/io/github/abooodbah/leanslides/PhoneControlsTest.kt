package io.github.abooodbah.leanslides

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The phone's own controls (docs/SPEC.md section 4): the buttons in the two
 * top rows, previous and next buttons, Find's match buttons, pinch and double
 * tap, landscape for a show, rotation, and back.
 */
@RunWith(AndroidJUnit4::class)
class PhoneControlsTest {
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

    private fun visible(scenario: ActivityScenario<MainActivity>, id: String): Boolean =
        Reader.js(
            scenario,
            "(function(){var e=document.getElementById('$id');if(!e)return false;" +
                "var r=e.getBoundingClientRect();return r.width>0&&r.height>0&&getComputedStyle(e).visibility!=='hidden'})()",
        ) == true

    /** Taps a top-bar button as a finger does, and waits for the page to take the tap. */
    private fun press(scenario: ActivityScenario<MainActivity>, id: String) {
        Reader.js(scenario, "document.getElementById('$id').click()")
    }

    private fun name(scenario: ActivityScenario<MainActivity>, id: String): String =
        Reader.js(
            scenario,
            "(function(){var e=document.getElementById('$id');return (e.getAttribute('aria-label')||e.textContent||'').trim()})()",
        ) as String

    @Test
    fun onAPhoneTheTopBarIsTwoRowsOfButtons() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertFalse("the three-dot menu is gone", visible(scenario, "androidMenuButton"))
            assertEquals(0, Reader.count(scenario, "#androidMenu, #androidMenuButton"))
            // The first row, as in the document reader: the name, the theme's dot, Settings, Open in another app, Open.
            val first = listOf("fileName", "themeButton", "settingsButton", "editorButton", "openButton")
            for (id in first) assertTrue("$id is on the first row", visible(scenario, id))
            val rowOne = first.map { Page.shownBox(scenario, "#$it") }
            assertTrue("the first row is one row: ${rowOne.map { it.centreY }}", rowOne.all { Math.abs(it.centreY - rowOne[0].centreY) < 4 })
            assertTrue("the name comes first, then the buttons from left to right", rowOne.zipWithNext().all { (a, b) -> a.left <= b.left })
            // The second row: Find takes what is left, then Notes, Copy and Present.
            val second = listOf("findInput", "notesButton", "androidCopyButton", "presentButton")
            for (id in second) assertTrue("$id is on the second row", visible(scenario, id))
            val rowTwo = second.map { Page.shownBox(scenario, "#$it") }
            assertTrue("the second row is one row: ${rowTwo.map { it.centreY }}", rowTwo.all { Math.abs(it.centreY - rowTwo[0].centreY) < 4 })
            assertTrue("the second row is under the first", rowTwo[0].top >= rowOne.maxOf { it.bottom })
            assertTrue("Find is widest", rowTwo[0].width > 2 * rowTwo.drop(1).maxOf { it.width })
            for (id in listOf("zoomValue", "zoomIn", "zoomOut")) assertFalse("$id stays off a phone", visible(scenario, id))
            // Same sizes, gaps and padding as the document reader 0.4.0.
            assertEquals("6px", Page.style(scenario, ".topbar", "padding-top"))
            assertEquals("12px", Page.style(scenario, ".topbar", "padding-left"))
            assertEquals("6px", Page.style(scenario, ".topbar", "row-gap"))
            assertEquals("4px", Page.style(scenario, ".phone-actions", "gap"))
            assertEquals("4px", Page.style(scenario, ".toolbar", "gap"))
            for (id in listOf("themeButton", "settingsButton", "editorButton", "notesButton", "androidCopyButton", "presentButton")) {
                val box = Page.shownBox(scenario, "#$id")
                assertEquals("$id is 40 px wide", 40.0, box.width, 0.5)
                assertEquals("$id is 40 px high", 40.0, box.height, 0.5)
            }
            assertEquals("the theme shows its dot only", "none", Page.style(scenario, "#themeLabel", "display"))
            for (id in listOf("editorButton", "openButton")) {
                val border = Page.style(scenario, "#$id", "border-top-width").removeSuffix("px").toDouble()
                assertTrue("$id has a 1 px border (drawn in whole device pixels): $border", border in 0.5..1.0)
            }
            assertEquals("[]", Page.badControls(scenario, "#chrome", 40))
        }
    }

    @Test
    fun everyTopBarButtonKeepsItsNameInEveryLanguage() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            val expected = mapOf(
                "en" to mapOf("notesButton" to "Notes", "presentButton" to "Present", "androidCopyButton" to "Copy the slide's text",
                    "settingsButton" to "Settings", "editorButton" to "Open in another app", "openButton" to "Open"),
                "zh-CN" to mapOf("notesButton" to "备注", "presentButton" to "放映", "androidCopyButton" to "复制幻灯片文本",
                    "settingsButton" to "设置", "openButton" to "打开"),
                "ja" to mapOf("notesButton" to "ノート", "presentButton" to "スライドショー", "androidCopyButton" to "スライドのテキストをコピー",
                    "settingsButton" to "設定", "openButton" to "開く"),
                "ru" to mapOf("notesButton" to "Заметки", "presentButton" to "Показ", "androidCopyButton" to "Скопировать текст слайда",
                    "settingsButton" to "Настройки", "openButton" to "Открыть"),
            )
            for ((language, names) in expected) {
                Page.setLanguage(scenario, language)
                for ((id, text) in names) {
                    Reader.waitFor(scenario, "(document.getElementById('$id').getAttribute('aria-label')||document.getElementById('$id').textContent).trim() === ${org.json.JSONObject.quote(text)}")
                }
                assertTrue("a name for the theme button in $language", name(scenario, "themeButton").isNotEmpty())
            }
            Page.setLanguage(scenario, "en")
        }
    }

    @Test
    fun notesShowsAPressedStateWhileTheNotesAreOpen() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("false", Reader.js(scenario, "document.getElementById('notesButton').getAttribute('aria-pressed')"))
            Reader.tap(scenario, "#notesButton")
            Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
            assertEquals("true", Reader.js(scenario, "document.getElementById('notesButton').getAttribute('aria-pressed')"))
            val tokens = Page.resolved(scenario, "background-color", "var(--surface-muted)")
            assertEquals("a pressed button has the muted surface", tokens, Page.style(scenario, "#notesButton", "background-color"))
            Reader.tap(scenario, "#notesButton")
            Reader.waitFor(scenario, "document.getElementById('notesPanel').hidden")
            assertEquals("false", Reader.js(scenario, "document.getElementById('notesButton').getAttribute('aria-pressed')"))
        }
    }

    @Test
    fun theButtonsDriveTheReadersOwnActions() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.tap(scenario, "#notesButton")
            Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
            Reader.tap(scenario, "#settingsButton")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            Reader.tap(scenario, "#settingsClose")
            Reader.waitFor(scenario, "document.getElementById('settingsPanel').hidden")
            // The theme button cycles the theme, as the desktop's does.
            val before = Reader.js(scenario, "document.getElementById('themeSwatch').dataset.swatch")
            Reader.tap(scenario, "#themeButton")
            Reader.waitFor(scenario, "document.getElementById('themeSwatch').dataset.swatch !== ${org.json.JSONObject.quote(before as String)}")
            // Copying needs the person's own tap, as a finger gives it.
            Reader.tap(scenario, "#androidCopyButton")
            Reader.waitFor(scenario, "document.getElementById('statusToast').textContent === 'Slide text copied.'")
            var copied: String? = null
            scenario.onActivity { copied = it.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString() }
            assertEquals("Maple Street community garden\nSpring planting plan and budget", copied)
            Reader.tap(scenario, "#presentButton")
            Reader.waitFor(scenario, "document.documentElement.hasAttribute('data-presenting')")
        }
    }

    @Test
    fun theOpenButtonAsksTheSystemPicker() {
        val asked = CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                asked += intent
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        Reader.instrumentation.addMonitor(monitor)
        try {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Reader.tap(scenario, "#openButton")
                val deadline = SystemClock.uptimeMillis() + 10_000
                while (asked.isEmpty() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
                assertEquals(1, asked.size)
            }
        } finally {
            Reader.instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun theOtherAppButtonOffersTheFileToOtherApps() {
        val offered = CopyOnWriteArrayList<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                offered += intent
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        Reader.instrumentation.addMonitor(monitor)
        try {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Reader.tap(scenario, "#editorButton")
                val deadline = SystemClock.uptimeMillis() + 10_000
                while (offered.isEmpty() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
                assertEquals(1, offered.size)
            }
        } finally {
            Reader.instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun findWithTextKeepsItsMatchButtonsInViewAndTheIconButtonsGiveWay() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "!document.getElementById('findInput').disabled")
            for (dp in listOf(411, 320)) {
                Page.narrow(scenario, dp)
                for (id in listOf("notesButton", "androidCopyButton", "presentButton")) assertTrue("$id at $dp dp", visible(scenario, id))
                Reader.js(
                    scenario,
                    "(function(){var i=document.getElementById('findInput');i.value='the';i.dispatchEvent(new Event('input',{bubbles:true}))})()",
                )
                Reader.waitFor(scenario, "/^1 of [0-9]+$/.test(document.getElementById('findCount').textContent)")
                val width = Page.width(scenario)
                for (id in listOf("findInput", "findCount", "androidFindPrevious", "androidFindNext")) {
                    val box = Page.box(scenario, "#$id")
                    assertTrue("$id is drawn at $dp dp with text in Find", box != null)
                    assertTrue("$id is inside the page at $dp dp: $box", box!!.left >= 0 && box.right <= width + 0.5)
                }
                val count = Page.shownBox(scenario, "#findCount")
                val next = Page.shownBox(scenario, "#androidFindNext")
                val previous = Page.shownBox(scenario, "#androidFindPrevious")
                assertFalse("the count and the match buttons do not overlap", count.overlaps(next) || count.overlaps(previous) || previous.overlaps(next))
                assertTrue("the match buttons are 40 px or more: $previous $next",
                    previous.width >= 39.5 && next.width >= 39.5 && previous.height >= 39.5 && next.height >= 39.5)
                val fieldBox = Page.shownBox(scenario, ".search-field")
                assertFalse("the match buttons are beside the field, not inside it", previous.overlaps(fieldBox) || next.overlaps(fieldBox))
                for (id in listOf("notesButton", "androidCopyButton", "presentButton")) {
                    assertFalse("$id gives way while Find has text at $dp dp", visible(scenario, id))
                }
                // Clearing Find, by the reader's own Escape, brings them back.
                Reader.js(scenario, "document.getElementById('findInput').dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true,cancelable:true}))")
                Reader.waitFor(scenario, "document.getElementById('findInput').value === ''")
                for (id in listOf("notesButton", "androidCopyButton", "presentButton")) {
                    Reader.waitFor(scenario, "document.getElementById('$id').getBoundingClientRect().width > 0")
                }
            }
        }
    }

    @Test
    fun previousAndNextButtonsMoveBetweenSlides() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertTrue(visible(scenario, "androidNext"))
            assertTrue(visible(scenario, "androidPrevious"))
            assertEquals("Next slide", Reader.js(scenario, "document.getElementById('androidNext').getAttribute('aria-label')"))
            Reader.js(scenario, "document.getElementById('androidNext').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 5'")
            Reader.js(scenario, "document.getElementById('androidNext').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 3 of 5'")
            Reader.js(scenario, "document.getElementById('androidPrevious').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 5'")
        }
    }

    @Test
    fun findHasNextAndPreviousMatchButtons() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "!document.getElementById('findInput').disabled")
            // "the" is on slides 1 (notes), 2 (notes), 3 and later.
            Reader.js(
                scenario,
                "(function(){var i=document.getElementById('findInput');i.value='the';" +
                    "i.dispatchEvent(new Event('input',{bubbles:true}))})()",
            )
            Reader.waitFor(scenario, "/^1 of [0-9]+$/.test(document.getElementById('findCount').textContent)")
            assertTrue(visible(scenario, "androidFindNext"))
            assertEquals("Next match", Reader.js(scenario, "document.getElementById('androidFindNext').getAttribute('aria-label')"))
            Reader.js(scenario, "document.getElementById('androidFindNext').click()")
            Reader.waitFor(scenario, "/^2 of [0-9]+$/.test(document.getElementById('findCount').textContent)")
            Reader.js(scenario, "document.getElementById('androidFindPrevious').click()")
            Reader.waitFor(scenario, "/^1 of [0-9]+$/.test(document.getElementById('findCount').textContent)")
        }
    }

    @Test
    fun pinchZoomsAndADoubleTapFitsAgain() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('stage').dataset.zoom === 'fit'")
            val width = "document.querySelector('#stage .slide-frame').getBoundingClientRect().width"
            val fitted = (Reader.js(scenario, width) as Number).toDouble()
            // Two fingers moving apart over the slide.
            Reader.js(
                scenario,
                "(function(){var s=document.getElementById('stage'),r=s.getBoundingClientRect(),y=r.top+r.height/2,c=r.left+r.width/2;" +
                    "function t(id,x){return new Touch({identifier:id,target:s,clientX:x,clientY:y})}" +
                    "function fire(type,a,b){var list=[t(1,c-a),t(2,c+b)];s.dispatchEvent(new TouchEvent(type,{touches:type==='touchend'?[]:list,changedTouches:list,bubbles:true,cancelable:true}))}" +
                    "fire('touchstart',20,20);for(var d=30;d<=120;d+=10)fire('touchmove',d,d);fire('touchend',120,120)})()",
            )
            Reader.waitFor(scenario, "document.getElementById('stage').dataset.zoom !== 'fit'")
            Reader.waitFor(scenario, "$width > ${fitted * 1.2}")
            // While zoomed, a swipe moves the slide, not to the next slide.
            Reader.swipe(scenario, toNext = true)
            SystemClock.sleep(600)
            assertEquals("Slide 1 of 5", Reader.text(scenario, "#slideCounter"))
            // A double tap fits it again.
            Reader.js(
                scenario,
                "(function(){var s=document.getElementById('stage'),r=s.getBoundingClientRect(),y=r.top+r.height/2,x=r.left+r.width/2;" +
                    "function tap(){var t=[new Touch({identifier:3,target:s,clientX:x,clientY:y})];" +
                    "s.dispatchEvent(new TouchEvent('touchstart',{touches:t,changedTouches:t,bubbles:true,cancelable:true}));" +
                    "s.dispatchEvent(new TouchEvent('touchend',{touches:[],changedTouches:t,bubbles:true,cancelable:true}))}" +
                    "tap();tap()})()",
            )
            Reader.waitFor(scenario, "document.getElementById('stage').dataset.zoom === 'fit'")
        }
    }

    @Test
    fun aShowTurnsThePhoneToLandscapeUntilItEnds() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            press(scenario, "presentButton")
            Reader.waitFor(scenario, "document.documentElement.hasAttribute('data-presenting')")
            scenario.onActivity { assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, it.requestedOrientation) }
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "!document.documentElement.hasAttribute('data-presenting')")
            scenario.onActivity { assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, it.requestedOrientation) }
        }
    }

    @Test
    fun turningThePhoneKeepsTheSlide() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('androidNext').click()")
            Reader.js(scenario, "document.getElementById('androidNext').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 3 of 5'")
            val before = Reader.activity(scenario)
            val portraitWidth = (Reader.js(scenario, "window.innerWidth") as Number).toInt()
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            Reader.waitFor(scenario, "window.innerWidth > $portraitWidth")
            assertSame("the activity handles the turn itself", before, Reader.activity(scenario))
            assertEquals("Slide 3 of 5", Reader.text(scenario, "#slideCounter"))
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    @Test
    fun backClosesTheSettingsAndTheSlidesSheetBeforeLeaving() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            press(scenario, "settingsButton")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "document.getElementById('settingsPanel').hidden")
            scenario.onActivity { assertFalse(it.isFinishing) }
            Reader.tap(scenario, "#slidesButton")
            Reader.waitFor(scenario, "!document.getElementById('slidesSheet').hidden")
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }
}
