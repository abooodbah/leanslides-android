package io.github.abooodbah.leanslides

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Takes the screenshots for a design review: the main screen, the thumbnail
 * sheet, the settings, the empty screen, an error screen, and Chinese,
 * Japanese and Russian at 320 dp. It runs only when scripts/design-shots.sh gives it the
 * argument designShots (the name to put before each file), and it works on
 * any build of the app: a state a build does not have is left out.
 */
@RunWith(AndroidJUnit4::class)
class DesignShots {
    private lateinit var label: String
    private val directory get() = File(Reader.context.filesDir, "shots").apply { mkdirs() }

    @Before
    fun start() {
        val given = InstrumentationRegistry.getArguments().getString("designShots")
        assumeTrue("only for scripts/design-shots.sh", given != null)
        label = given!!
        Reader.assumeReader()
        Reader.quietFullScreenNotice()
        Reader.context.getSharedPreferences("reader", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun shoot(name: String) {
        SystemClock.sleep(1_200)
        val bitmap = Reader.instrumentation.uiAutomation.takeScreenshot() ?: return
        File(directory, "$label-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun has(scenario: ActivityScenario<MainActivity>, selector: String) = Reader.count(scenario, selector) > 0

    private fun tapIf(scenario: ActivityScenario<MainActivity>, selector: String): Boolean {
        if (!has(scenario, selector)) return false
        Reader.js(scenario, "document.querySelector(${org.json.JSONObject.quote(selector)}).click()")
        return true
    }

    private val narrow get() = InstrumentationRegistry.getArguments().getString("narrow") == "yes"

    /** Chinese, Japanese and Russian on a screen that is 320 dp wide (scripts/design-shots.sh sets the density). */
    @Test
    fun theNarrowScreens() {
        assumeTrue("only on the 320 dp run", narrow)
        for (language in listOf("zh-CN", "ja", "ru")) {
            Reader.open(Reader.GARDEN).use { scenario ->
                Reader.waitForDeck(scenario)
                Page.setLanguage(scenario, language)
                shoot("$language-320-main")
                if (tapIf(scenario, "#slidesButton")) {
                    Reader.waitFor(scenario, "!document.getElementById('slidesSheet').hidden")
                    Reader.waitFor(scenario, "document.querySelectorAll('#thumbList [data-drawn=yes]').length === 5")
                    shoot("$language-320-sheet")
                    tapIf(scenario, "#slidesSheet .android-sheet-close")
                }
                tapIf(scenario, "#settingsButton")
                Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
                Reader.js(scenario, "document.getElementById('settingsPanel').scrollTo(0, 100000)")
                shoot("$language-320-settings-end")
            }
            Reader.context.getSharedPreferences("reader", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun theScreens() {
        assumeTrue("the wide run", !narrow)
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.waitFor(scenario, "document.getElementById('stage').dataset.zoom === 'fit'")
            shoot("main")
            if (tapIf(scenario, "#slidesButton")) {
                Reader.waitFor(scenario, "!document.getElementById('slidesSheet').hidden")
                Reader.waitFor(scenario, "document.querySelectorAll('#thumbList [data-drawn=yes]').length === 5")
                shoot("sheet")
                tapIf(scenario, "#slidesSheet .android-sheet-close")
                Reader.waitFor(scenario, "document.getElementById('slidesSheet').hidden")
            }
            tapIf(scenario, "#notesButton")
            Reader.waitFor(scenario, "!document.getElementById('notesPanel').hidden")
            shoot("notes")
            tapIf(scenario, "#notesButton")
            tapIf(scenario, "#settingsButton")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            shoot("settings")
            Reader.js(scenario, "document.getElementById('settingsPanel').scrollTo(0, 100000)")
            shoot("settings-end")
            tapIf(scenario, "#settingsClose")
            Reader.waitFor(scenario, "document.getElementById('settingsPanel').hidden")
            Reader.js(
                scenario,
                "(function(){var i=document.getElementById('findInput');i.value='the';i.dispatchEvent(new Event('input',{bubbles:true}))})()",
            )
            Reader.waitFor(scenario, "document.getElementById('findCount').textContent !== ''")
            shoot("find")
            Reader.js(scenario, "document.getElementById('findInput').dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}))")
        }
        // Left on slide 4 and opened again.
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            repeat(3) { tapIf(scenario, "#androidNext") }
            Reader.waitFor(scenario, "document.querySelector('#stage [data-rendered-slide=\"3\"]')")
            SystemClock.sleep(500)
        }
        Reader.reopen(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            shoot("reopened")
        }
        Reader.open("android/damaged/truncated.pptx").use { scenario ->
            Reader.waitForFallback(scenario)
            shoot("error")
        }
        // The empty screen: the app started without a file.
        val launch = Reader.context.packageManager.getLaunchIntentForPackage(Reader.context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ActivityScenario.launch<MainActivity>(launch).use { scenario ->
            SystemClock.sleep(4_000)
            scenario.onActivity { }
            shoot("empty")
        }
    }
}
