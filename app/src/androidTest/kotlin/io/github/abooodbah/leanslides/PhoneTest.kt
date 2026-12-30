package io.github.abooodbah.leanslides

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CopyOnWriteArrayList
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What a phone reader does with a deck: present, find, copy, hand it on, themes, languages, settings. */
@RunWith(AndroidJUnit4::class)
class PhoneTest {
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

    private fun barsVisible(scenario: ActivityScenario<MainActivity>): Boolean {
        var visible = true
        scenario.onActivity { activity ->
            val insets = activity.window.decorView.rootWindowInsets
            visible = if (Build.VERSION.SDK_INT >= 30) {
                insets.isVisible(WindowInsets.Type.statusBars())
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop > 0
            }
        }
        return visible
    }

    private fun waitForBars(scenario: ActivityScenario<MainActivity>, visible: Boolean) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (barsVisible(scenario) != visible && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
        assertEquals("system bars visible", visible, barsVisible(scenario))
    }

    @Test
    fun presentFillsTheScreenAndBackEndsTheShow() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            waitForBars(scenario, true)
            Reader.js(scenario, "document.getElementById('presentButton').click()")
            Reader.waitFor(scenario, "document.documentElement.hasAttribute('data-presenting')")
            waitForBars(scenario, false)
            // A tap moves the show on, as in PowerPoint.
            Reader.js(scenario, "document.getElementById('stage').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 5'")
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "!document.documentElement.hasAttribute('data-presenting')")
            waitForBars(scenario, true)
            scenario.onActivity { assertFalse("back ends the show, not the app", it.isFinishing) }
        }
    }

    @Test
    fun findGoesToTheSlideWithTheWord() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "!document.getElementById('findInput').disabled")
            Reader.js(
                scenario,
                "(function(){var i=document.getElementById('findInput');i.value='compost';" +
                    "i.dispatchEvent(new Event('input',{bubbles:true}))})()",
            )
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 4 of 5'")
            assertEquals("1 of 1", Reader.text(scenario, "#findCount"))
        }
    }

    /** As on the desktop, slide text is copied by selecting it; a long press selects. */
    @Test
    fun aLongPressSelectsSlideText() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            // The slide is first laid out at its own size and then fitted;
            // press only once the word is on screen.
            Reader.waitFor(
                scenario,
                "(function(){var s=Array.from(document.querySelectorAll('#stage .slide span'))" +
                    ".filter(function(s){return s.textContent.indexOf('community')>=0})[0];if(!s)return false;" +
                    "var r=s.getBoundingClientRect();return r.left>=0&&r.right<=document.documentElement.clientWidth&&" +
                    "r.top>=0&&r.bottom<=document.documentElement.clientHeight})()",
            )
            val box = Reader.js(
                scenario,
                "(function(){var r=Array.from(document.querySelectorAll('#stage .slide span'))" +
                    ".filter(function(s){return s.textContent.indexOf('community')>=0})[0].getBoundingClientRect();" +
                    "return [r.left+r.width/2, r.top+r.height/2, window.devicePixelRatio]})()",
            ) as JSONArray
            val view = Reader.activity(scenario).webViewForTest!!
            val origin = IntArray(2)
            Reader.instrumentation.runOnMainSync { view.getLocationOnScreen(origin) }
            val ratio = box.getDouble(2)
            val x = origin[0] + (box.getDouble(0) * ratio).toFloat()
            val y = origin[1] + (box.getDouble(1) * ratio).toFloat()
            Reader.delivered(scenario, "long press at $x,$y") {
                val down = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN, down, down, x, y)
                SystemClock.sleep(1200)
                touch(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), x, y)
            }
            Reader.waitFor(scenario, "window.getSelection().toString().trim().length > 0")
            val selected = Reader.js(scenario, "window.getSelection().toString()") as String
            assertTrue(selected, "Maple Street community garden".contains(selected.trim()))
        }
    }

    /** With a keyboard, Ctrl+Shift+C copies the slide's text, as on the desktop. */
    @Test
    fun theKeyboardCopiesTheSlidesText() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            // The slide text comes from details.json, which also turns Find on.
            Reader.waitFor(scenario, "!document.getElementById('findInput').disabled")
            scenario.onActivity { it.webViewForTest!!.requestFocus() }
            Reader.js(scenario, "document.getElementById('stage').focus()")
            val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
            Reader.delivered(scenario, "Ctrl+Shift+C") {
                val time = SystemClock.uptimeMillis()
                Reader.instrumentation.sendKeySync(KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_C, 0, meta))
                Reader.instrumentation.sendKeySync(KeyEvent(time, time + 20, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_C, 0, meta))
            }
            Reader.waitFor(scenario, "document.getElementById('statusToast').textContent === 'Slide text copied.'")
            var copied: String? = null
            scenario.onActivity {
                val clipboard = it.getSystemService(ClipboardManager::class.java)
                copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
            }
            assertEquals("Maple Street community garden\nSpring planting plan and budget", copied)
        }
    }

    @Test
    fun openInAnotherAppOffersTheSameFileToEveryOtherApp() {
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
                assertEquals("Open in another app", Reader.text(scenario, "#editorButton"))
                Reader.js(scenario, "document.getElementById('editorButton').click()")
                val deadline = SystemClock.uptimeMillis() + 10_000
                while (offered.isEmpty() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
                assertEquals(1, offered.size)
                @Suppress("DEPRECATION")
                val view = offered[0].getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                assertNotNull(view)
                assertEquals(Intent.ACTION_VIEW, view!!.action)
                assertEquals(FixtureProvider.uri(Reader.GARDEN), view.data)
                assertTrue("the grant goes with it", view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                @Suppress("DEPRECATION")
                val excluded = offered[0].getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS).orEmpty().toList()
                assertTrue("$excluded", ComponentName(Reader.context, MainActivity::class.java) in excluded)
            }
        } finally {
            Reader.instrumentation.removeMonitor(monitor)
        }
    }

    /** A file the reader does not show can still go to an app that does. */
    @Test
    fun aFileTheReaderDoesNotShowOffersAnotherApp() {
        Reader.open("android/kinds/legacy.ppt", "application/vnd.ms-powerpoint").use { scenario ->
            Reader.waitForFallback(scenario)
            Reader.waitFor(scenario, "!document.getElementById('stateEditorButton').hidden")
            assertEquals("Open in another app", Reader.text(scenario, "#stateEditorButton"))
        }
    }

    @Test
    fun aThemeColoursTheBarsAndIsKept() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('settingsButton').click()")
            Reader.js(scenario, "document.querySelector('input[name=settings-theme][value=dusk]').click()")
            Reader.waitFor(scenario, "document.documentElement.dataset.theme === 'dusk'")
            val dusk = Themes.colors("dusk", false).surface
            val deadline = SystemClock.uptimeMillis() + 5_000
            var bar = 0
            while (SystemClock.uptimeMillis() < deadline) {
                scenario.onActivity { @Suppress("DEPRECATION") run { bar = it.window.statusBarColor } }
                if (bar == dusk) break
                SystemClock.sleep(100)
            }
            assertEquals(dusk, bar)
            scenario.recreate()
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.documentElement.dataset.theme === 'dusk'")
        }
    }

    @Test
    fun aLanguageIsKeptAndSystemFollowsThePhone() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('settingsButton').click()")
            assertEquals("System", Reader.text(scenario, "input[name=settings-language][value=auto] + span"))
            Reader.js(scenario, "document.querySelector('input[name=settings-language][value=ja]').click()")
            Reader.waitFor(scenario, "document.getElementById('presentButton').textContent === 'スライドショー'")
            assertEquals("システム", Reader.text(scenario, "input[name=settings-language][value=auto] + span"))
            scenario.recreate()
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'スライド 1 / 5'")
            // "System" is the phone's language (English on the test emulator),
            // not the language the page was last shown in.
            Reader.js(scenario, "document.getElementById('settingsButton').click()")
            Reader.js(scenario, "document.querySelector('input[name=settings-language][value=auto]').click()")
            Reader.waitFor(scenario, "document.getElementById('presentButton').textContent === 'Present'")
            scenario.recreate()
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 1 of 5'")
        }
    }

    @Test
    fun russianIsNamedInItsOwnWordsAndSystemAgreesWithLanguage() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("Русский", Reader.text(scenario, "input[name=settings-language][value=ru] + span"))
            Page.setLanguage(scenario, "ru")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Слайд 1 из 5'")
            // "Язык" is masculine and "тема" is feminine.
            assertEquals("Системный", Reader.text(scenario, "input[name=settings-language][value=auto] + span"))
            assertEquals("Системная", Reader.text(scenario, "input[name=settings-theme][value=system] ~ [data-i18n]"))
            scenario.recreate()
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Слайд 1 из 5'")
        }
    }

    @Test
    fun theSettingsShowTheVersion() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('settingsButton').click()")
            val version = Reader.context.packageManager.getPackageInfo(Reader.context.packageName, 0).versionName
            Reader.waitFor(scenario, "document.getElementById('androidVersion') !== null")
            assertEquals("Version $version", Reader.text(scenario, "#androidVersion"))
            Reader.js(scenario, "document.querySelector('input[name=settings-language][value=zh-CN]').click()")
            Reader.waitFor(scenario, "document.getElementById('presentButton').textContent === '放映'")
            assertEquals("Version $version", Reader.text(scenario, "#androidVersion"))
        }
    }

    /**
     * At 320 dp, the narrowest phone width Android supports, no text in the
     * reader's own interface is cut off or pushed past the edge, in Chinese
     * and Japanese, whose words do not wrap at spaces, and in Russian, whose
     * words are long.
     */
    @Test
    fun nothingIsCutOffAt320DpInChineseJapaneseAndRussian() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            scenario.onActivity { activity ->
                val width = (320 * activity.resources.displayMetrics.density).toInt()
                activity.webViewForTest!!.layoutParams = FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.MATCH_PARENT)
            }
            Reader.waitFor(scenario, "document.documentElement.clientWidth === 320")
            for (language in listOf("zh-CN", "ja", "ru")) {
                Reader.js(scenario, "document.getElementById('settingsButton').click()")
                Reader.js(scenario, "document.querySelector('input[name=settings-language][value=$language]').click()")
                Reader.waitFor(scenario, "document.documentElement.lang === '$language'")
                assertEquals("$language, settings open", "[]", overflow(scenario))
                Reader.js(scenario, "document.getElementById('settingsClose').click()")
                Reader.js(scenario, "document.getElementById('notesButton').click()")
                Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
                assertEquals("$language, notes open", "[]", overflow(scenario))
                Reader.js(scenario, "document.getElementById('notesButton').click()")
            }
        }
    }

    /**
     * Elements of the interface (not the slide, and not the text kept for
     * screen readers only) whose text is clipped or that reach past the edges.
     */
    private fun overflow(scenario: ActivityScenario<MainActivity>): String =
        Reader.js(
            scenario,
            "JSON.stringify((function(){var out=[],W=document.documentElement.clientWidth;" +
                "document.querySelectorAll('body *').forEach(function(el){" +
                "if(el.closest('#stage, #thumbs, .visually-hidden'))return;var r=el.getBoundingClientRect();" +
                "if(!r.width||!r.height)return;var s=getComputedStyle(el);if(s.visibility==='hidden')return;" +
                "if(el.children.length===0&&el.textContent.trim()&&s.textOverflow!=='ellipsis'&&el.scrollWidth>el.clientWidth+1&&s.overflowX!=='visible')" +
                "out.push('clipped '+(el.id||el.className)+': '+el.textContent.trim().slice(0,30));" +
                "if(r.right>W+1||r.left<-1)out.push('outside '+(el.id||el.className||el.tagName)+' '+Math.round(r.left)+'..'+Math.round(r.right));" +
                "});return out})())",
        ) as String

    private fun touch(action: Int, down: Long, time: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(down, time, action, x, y, 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        try {
            Reader.instrumentation.sendPointerSync(event)
        } catch (e: IllegalArgumentException) {
            throw AssertionError("touch at $x,$y did not reach the app; windows: " + Reader.windows(), e)
        }
        event.recycle()
    }
}
