package io.github.abooodbah.leanslides

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun launch(): ActivityScenario<MainActivity> {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertNotNull("the app has a launcher entry", launch)
        return ActivityScenario.launch<MainActivity>(launch!!)
    }

    private fun shown(scenario: ActivityScenario<MainActivity>, selector: String): Boolean =
        Reader.js(
            scenario,
            "(function(){var e=document.querySelector('$selector');if(!e)return false;var r=e.getBoundingClientRect();return r.width>0&&r.height>0})()",
        ) == true

    @Test
    fun launcherStartsTheApp() {
        launch().use { scenario ->
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test
    fun theEmptyScreenIsTheReadersOwnPageWithItsOpenButtons() {
        Reader.assumeReader()
        launch().use { scenario ->
            Reader.waitFor(scenario, "!document.getElementById('statePane').hidden && document.getElementById('statePane').dataset.state === 'empty'")
            assertEquals("Open presentation", Reader.text(scenario, "#stateOpenButton"))
            assertEquals("Open", Reader.text(scenario, "#openButton"))
            assertTrue(shown(scenario, "#stateOpenButton"))
            assertTrue(shown(scenario, "#openButton"))
            assertTrue(shown(scenario, "#settingsButton"))
            assertFalse("no slides button without a presentation", shown(scenario, "#slidesButton"))
            assertFalse("Find waits for a presentation", shown(scenario, "#findInput"))
            val id = context.resources.getIdentifier("open", "id", context.packageName)
            assertEquals("the native empty screen is gone", 0, id)
        }
    }

    @Test
    fun theEmptyScreenSaysWhatIsNeededWhenTheWebViewIsTooOld() {
        assumeTrue("this WebView is new enough", Reader.webViewMajor < WebViewSupport.MINIMUM_MAJOR)
        launch().use { scenario ->
            scenario.onActivity { activity ->
                val message = activity.findViewById<TextView>(R.id.message)
                assertNotNull(message)
                assertTrue(message.text.toString().contains("WebView ${WebViewSupport.MINIMUM_MAJOR}"))
            }
        }
    }

    @Test
    fun theOpenButtonsAskTheSystemPickerForPresentations() {
        Reader.assumeReader()
        // Answers the picker request at once, so no system picker appears.
        val asked = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                synchronized(asked) { asked += intent }
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            launch().use { scenario ->
                Reader.waitFor(scenario, "!document.getElementById('statePane').hidden && document.documentElement.dataset.platform === 'android'")
                for (button in listOf("stateOpenButton", "openButton")) {
                    synchronized(asked) { asked.clear() }
                    Reader.waitFor(
                        scenario,
                        "(function(){var e=document.getElementById('$button');var r=e.getBoundingClientRect();" +
                            "return r.width>0&&document.elementFromPoint(r.left+r.width/2,r.top+r.height/2)===e})()",
                    )
                    Reader.js(scenario, "document.getElementById('$button').click()")
                    instrumentation.waitForIdleSync()
                    val deadline = android.os.SystemClock.uptimeMillis() + 10_000
                    while (synchronized(asked) { asked.isEmpty() } && android.os.SystemClock.uptimeMillis() < deadline) {
                        android.os.SystemClock.sleep(100)
                    }
                    val picker = synchronized(asked) { asked.toList() }
                    assertEquals("the picker was asked once by $button", 1, picker.size)
                    assertTrue(picker[0].hasCategory(Intent.CATEGORY_OPENABLE))
                    val types = picker[0].getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty().toList()
                    for (type in PRESENTATION_TYPES) assertTrue("$type in $types", type in types)
                    // Gmail, Drive and browsers can label a presentation as
                    // generic binary data; the core reads the content, not the name.
                    assertTrue("octet-stream in $types", "application/octet-stream" in types)
                }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun aFileFromAnotherAppStillOpensWhenTheReaderIsNotYetCreated() {
        Reader.assumeReader()
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("Slide 1 of 3", Reader.text(scenario, "#slideCounter"))
        }
    }

    @Test
    fun aFileIsDrawnWithoutTheEmptyScreenBeforeIt() {
        Reader.assumeReader()
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            // The page was told a file was coming, and is visible again.
            assertEquals(true, Reader.js(scenario, "location.search.indexOf('opening=1') > 0"))
            assertEquals("visible", Page.style(scenario, "#stage", "visibility"))
            assertEquals(false, Reader.js(scenario, "document.documentElement.hasAttribute('data-opening')"))
        }
        launch().use { scenario ->
            Reader.waitFor(scenario, "document.documentElement.dataset.platform === 'android'")
            assertEquals(false, Reader.js(scenario, "location.search.indexOf('opening') > 0"))
            assertEquals("visible", Page.style(scenario, "#statePane", "visibility"))
        }
    }

    @Test
    fun aFileThatTakesLongToArriveLeavesTheOpenButtonInReach() {
        Reader.assumeReader()
        Reader.open("${Reader.SMOKE}-slow").use { scenario ->
            Reader.waitFor(scenario, "document.getElementById('readerPane') && !document.documentElement.hasAttribute('data-opening')")
            assertEquals("the file is still on its way", true, Reader.js(scenario, "document.getElementById('readerPane').hidden"))
            assertEquals("visible", Page.style(scenario, "#openButton", "visibility"))
            Reader.waitForDeck(scenario)
            assertEquals("smoke.pptx", Reader.text(scenario, "#fileName"))
        }
    }

    @Test
    fun theAppAndThePageStillHearEachOtherAfterASecondPort() {
        Reader.assumeReader()
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            scenario.onActivity { it.connect(it.webViewForTest!!) }
            Reader.waitFor(scenario, "document.documentElement.dataset.renderState === 'ready'")
            // The app refuses this link and says so on the page: one message
            // each way, on the new port.
            val deadline = android.os.SystemClock.uptimeMillis() + 10_000
            while (Reader.js(scenario, "document.getElementById('statusToast').hidden") == true &&
                android.os.SystemClock.uptimeMillis() < deadline
            ) {
                Reader.js(scenario, "window.chrome.webview.postMessage(JSON.stringify({type:'link',href:'javascript:alert(1)'}))")
                android.os.SystemClock.sleep(200)
            }
            assertTrue(Reader.text(scenario, "#statusToast").orEmpty().contains("web and email links only"))
        }
    }

    @Test
    fun aSecondFileStartsOnItsOwnSlideAndAFileReadAgainKeepsItsSlide() {
        Reader.assumeReader()
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('androidNext').click()")
            Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === 'Slide 2 of 3'")
            Reader.js(scenario, "window.chrome.webview.postMessage(JSON.stringify({type:'reload'}))")
            val deadline = android.os.SystemClock.uptimeMillis() + 10_000
            while (Reader.activity(scenario).deckRequests.none { "/deck/1/2/" in it } && android.os.SystemClock.uptimeMillis() < deadline) {
                android.os.SystemClock.sleep(100)
            }
            assertTrue("read again", Reader.activity(scenario).deckRequests.any { "/deck/1/2/" in it })
            Reader.waitForDeck(scenario)
            assertEquals("Slide 2 of 3", Reader.text(scenario, "#slideCounter"))
            val intent = Reader.viewIntent(FixtureProvider.uri(Reader.GARDEN))
            var launched: Intent? = null
            scenario.onActivity {
                launched = it.intent
                instrumentation.callActivityOnNewIntent(it, intent)
            }
            Reader.waitFor(scenario, "document.getElementById('fileName').textContent === 'community-garden-plan.pptx'")
            assertEquals("Slide 1 of 5", Reader.text(scenario, "#slideCounter"))
            scenario.onActivity { it.intent = launched }
        }
    }

    @Test
    fun aFileSentToARunningEmptyAppReplacesTheEmptyScreen() {
        Reader.assumeReader()
        launch().use { scenario ->
            Reader.waitFor(scenario, "!document.getElementById('statePane').hidden && document.documentElement.dataset.platform === 'android'")
            val intent = Reader.viewIntent(FixtureProvider.uri(Reader.SMOKE))
            var launched: Intent? = null
            // What the system does when a file is sent to the app that is open.
            scenario.onActivity {
                launched = it.intent
                instrumentation.callActivityOnNewIntent(it, intent)
            }
            Reader.waitForDeck(scenario)
            assertEquals("smoke.pptx", Reader.text(scenario, "#fileName"))
            // ActivityScenario follows the activity by its intent; give the
            // launch intent back so the scenario can close it.
            scenario.onActivity { it.intent = launched }
        }
    }

    @Test
    fun presentationsFromAnotherAppOpenHere() {
        for (type in PRESENTATION_TYPES + PRESENTATION_TYPES.map { it.lowercase() }) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("content://example.files/deck"), type)
            assertTrue("$type resolves to LeanSlides", resolvesHere(view))
        }
    }

    @Test
    fun genericBinaryDataWithAPresentationNameOpensHere() {
        for (name in listOf("deck.pptx", "deck.final.ppsx", "a.b.c.potm", "Quarterly review.pptx")) {
            for (type in listOf("application/octet-stream", "application/zip")) {
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse("content://example.files/downloads/$name"), type)
                assertTrue("$name as $type resolves to LeanSlides", resolvesHere(view))
            }
        }
        val other = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://example.files/downloads/archive.zip"), "application/zip")
        assertFalse("a plain ZIP file is not claimed", resolvesHere(other))
    }

    @Test
    fun installedAppHoldsNoPermissions() {
        val info = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertEquals(emptyList<String>(), info.requestedPermissions?.toList().orEmpty())
    }

    private fun resolvesHere(intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.packageName == context.packageName }

    companion object {
        val PRESENTATION_TYPES = listOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.openxmlformats-officedocument.presentationml.template",
            "application/vnd.ms-powerpoint.presentation.macroEnabled.12",
            "application/vnd.ms-powerpoint.slideshow.macroEnabled.12",
            "application/vnd.ms-powerpoint.template.macroEnabled.12",
        )
    }
}
