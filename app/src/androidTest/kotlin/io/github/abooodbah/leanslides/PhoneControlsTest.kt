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
 * The phone's own controls (docs/SPEC.md section 4): the menu, previous and
 * next buttons, Find's match buttons, pinch and double tap, landscape for a
 * show, rotation, and back.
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

    private fun menu(scenario: ActivityScenario<MainActivity>, action: String) {
        Reader.js(scenario, "document.getElementById('androidMenuButton').click()")
        Reader.waitFor(scenario, "!document.getElementById('androidMenu').hidden")
        Reader.js(scenario, "document.querySelector('#androidMenu [data-action=$action]').click()")
        Reader.waitFor(scenario, "document.getElementById('androidMenu').hidden")
    }

    @Test
    fun onAPhoneTheToolbarIsAMenu() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertTrue(visible(scenario, "androidMenuButton"))
            assertTrue("the file name stays on a phone", visible(scenario, "fileName"))
            for (id in listOf("notesButton", "presentButton", "settingsButton", "editorButton", "openButton", "zoomValue")) {
                assertFalse("$id is in the menu instead", visible(scenario, id))
            }
            assertTrue(visible(scenario, "findInput"))
            Reader.js(scenario, "document.getElementById('androidMenuButton').click()")
            Reader.waitFor(scenario, "!document.getElementById('androidMenu').hidden")
            val items = Reader.js(
                scenario,
                "Array.from(document.querySelectorAll('#androidMenu [role=menuitem]')).map(function(b){return b.textContent}).join('|')",
            )
            assertEquals("Notes|Present|Copy the slide's text|Open in another app|Open|Settings", items)
            // A tap outside closes it.
            Reader.js(scenario, "document.getElementById('stage').dispatchEvent(new PointerEvent('pointerdown',{bubbles:true}))")
            Reader.waitFor(scenario, "document.getElementById('androidMenu').hidden")
        }
    }

    @Test
    fun theMenuDrivesTheReadersOwnButtons() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            menu(scenario, "notes")
            Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
            menu(scenario, "settings")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            Reader.js(scenario, "document.getElementById('settingsClose').click()")
            Reader.waitFor(scenario, "!document.getElementById('findInput').disabled")
            // Copying needs the person's own tap, as a finger gives it.
            Reader.js(scenario, "document.getElementById('androidMenuButton').click()")
            Reader.waitFor(scenario, "!document.getElementById('androidMenu').hidden")
            Reader.tap(scenario, "#androidMenu [data-action=copy]")
            Reader.waitFor(scenario, "document.getElementById('statusToast').textContent === 'Slide text copied.'")
            var copied: String? = null
            scenario.onActivity { copied = it.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString() }
            assertEquals("Maple Street community garden\nSpring planting plan and budget", copied)
            menu(scenario, "present")
            Reader.waitFor(scenario, "document.documentElement.hasAttribute('data-presenting')")
        }
    }

    @Test
    fun theMenuOpensTheFileInAnotherApp() {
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
                menu(scenario, "editor")
                val deadline = SystemClock.uptimeMillis() + 10_000
                while (offered.isEmpty() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
                assertEquals(1, offered.size)
            }
        } finally {
            Reader.instrumentation.removeMonitor(monitor)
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
            menu(scenario, "present")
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
    fun backClosesTheSettingsBeforeLeaving() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            menu(scenario, "settings")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "document.getElementById('settingsPanel').hidden")
            scenario.onActivity { assertFalse(it.isFinishing) }
            Reader.js(scenario, "document.getElementById('androidMenuButton').click()")
            Reader.waitFor(scenario, "!document.getElementById('androidMenu').hidden")
            Reader.readyForInput(scenario)
            Reader.instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            Reader.waitFor(scenario, "document.getElementById('androidMenu').hidden")
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }
}
