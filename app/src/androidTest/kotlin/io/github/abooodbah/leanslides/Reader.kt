package io.github.abooodbah.leanslides

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue

/** Helpers for driving the reader page from instrumented tests. */
object Reader {
    val instrumentation = InstrumentationRegistry.getInstrumentation()!!
    val context = instrumentation.targetContext!!

    const val PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    const val SMOKE = "desktop/tests/hosts/fixtures/smoke.pptx"
    const val NETWORK = "desktop/tests/hosts/fixtures/network.pptm"
    const val GARDEN = "desktop/docs/images/screenshot-source/community-garden-plan.pptx"
    const val LONG = "android/features/long-300-slides.pptx"

    fun viewIntent(uri: Uri, type: String = PPTX): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, type)
            .setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Opens a file as if for the first time: no test starts on a slide that another one left. */
    fun open(name: String, type: String = PPTX): ActivityScenario<MainActivity> {
        forgetPlaces()
        return reopen(name, type)
    }

    /** Opens a file with the places the app remembers. */
    fun reopen(name: String, type: String = PPTX): ActivityScenario<MainActivity> =
        ActivityScenario.launch(viewIntent(FixtureProvider.uri(name), type))

    fun forgetPlaces() {
        java.io.File(context.noBackupFilesDir, "places.txt").deleteRecursively()
        Places.dropMemory()
    }

    /** The WebView major version, or 0 when there is none. */
    val webViewMajor: Int
        get() = WebViewSupport.majorVersion(WebView.getCurrentWebViewPackage()?.versionName) ?: 0

    /** Skips a test of the reader page on a WebView too old to show it (API 26's image has 69). */
    fun assumeReader() = assumeTrue(
        "the reader page needs WebView ${WebViewSupport.MINIMUM_MAJOR}; this one is $webViewMajor",
        webViewMajor >= WebViewSupport.MINIMUM_MAJOR,
    )

    /**
     * The emulator shows a one-time "viewing full screen" notice the first
     * time an app hides the system bars; it covers the app and would take
     * the test's touches. Marks it as already seen.
     */
    fun quietFullScreenNotice() {
        instrumentation.uiAutomation
            .executeShellCommand("settings put secure immersive_mode_confirmations confirmed")
            .close()
    }

    fun activity(scenario: ActivityScenario<MainActivity>): MainActivity {
        var found: MainActivity? = null
        scenario.onActivity { found = it }
        return found!!
    }

    /** Runs [script] in the page and returns its result decoded from JSON. */
    fun js(scenario: ActivityScenario<MainActivity>, script: String): Any? {
        val latch = CountDownLatch(1)
        var result: String? = null
        scenario.onActivity { activity ->
            val view = activity.webViewForTest
            if (view == null) {
                latch.countDown()
            } else {
                view.evaluateJavascript(script) { value ->
                    result = value
                    latch.countDown()
                }
            }
        }
        if (!latch.await(20, TimeUnit.SECONDS)) fail("script timed out: $script")
        return result?.let { JSONTokener(it).nextValue() }?.takeIf { it != JSONObject.NULL }
    }

    fun waitFor(scenario: ActivityScenario<MainActivity>, condition: String, timeoutMs: Long = 30_000) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            // No reader page: say what the app shows instead, at once.
            var shownInstead: String? = null
            scenario.onActivity { activity ->
                if (activity.webViewForTest == null) {
                    shownInstead = activity.findViewById<android.widget.TextView?>(R.id.message)?.text?.toString()
                        ?: "the empty screen"
                }
            }
            shownInstead?.let { fail("no reader page while waiting for $condition; the app shows: $it") }
            if (js(scenario, "Boolean($condition)") == true) return
            SystemClock.sleep(100)
        }
        fail("timed out waiting for $condition; state: " + js(scenario, STATE) + "; windows: " + windows())
    }

    /** The window with input focus and the app that has it, for a failure message. */
    fun windows(): String {
        val out = instrumentation.uiAutomation.executeShellCommand("dumpsys window")
        val text = android.os.ParcelFileDescriptor.AutoCloseInputStream(out).bufferedReader().use { it.readText() }
        val focus = text.lines()
            .filter { "mCurrentFocus" in it || "mFocusedApp" in it || "mCurrentRotation" in it }
            .distinct()
            .joinToString(" | ") { it.trim() }
        // Which windows take touches where, top first.
        val input = instrumentation.uiAutomation.executeShellCommand("dumpsys input")
        val inputText = android.os.ParcelFileDescriptor.AutoCloseInputStream(input).bufferedReader().use { it.readText() }
        val touchable = inputText.lines()
            .filter { "name='" in it && "frame=" in it && "NOT_VISIBLE" !in it }
            .map { line ->
                val name = Regex("name='([^']*)'").find(line)?.groupValues?.get(1)
                val frame = Regex("frame=(\\[[^\\]]*\\]){2}").find(line)?.value
                val region = Regex("touchableRegion=(\\[[^\\]]*\\])+").find(line)?.value
                "$name $frame $region"
            }
            .distinct()
            .take(12)
            .joinToString(" | ")
        return "$focus || $touchable"
    }

    /**
     * Waits until the activity's window has input focus and no keyboard
     * covers it. The test injects input only into its own app's windows;
     * anything sent before then is dropped without an error, which made a
     * swipe or a key press vanish now and then.
     */
    fun readyForInput(scenario: ActivityScenario<MainActivity>) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                val keyboard = Build.VERSION.SDK_INT >= 30 &&
                    view.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
                if (keyboard) {
                    activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        .hideSoftInputFromWindow(view.windowToken, 0)
                }
                ready = activity.hasWindowFocus() && !keyboard
            }
            if (ready) return
            SystemClock.sleep(100)
        }
        fail("the app's window did not get input focus; windows: " + windows())
    }

    /** A deck on screen with its first slide drawn. */
    fun waitForDeck(scenario: ActivityScenario<MainActivity>, timeoutMs: Long = 45_000) =
        waitFor(scenario, "document.documentElement.dataset.renderState === 'ready' && " +
            "!document.getElementById('readerPane').hidden && document.querySelector('#stage .slide')", timeoutMs)

    /** The page shown instead of a deck. */
    fun waitForFallback(scenario: ActivityScenario<MainActivity>) =
        waitFor(scenario, "!document.getElementById('statePane').hidden && " +
            "document.getElementById('statePane').dataset.state === 'fallback'")

    fun text(scenario: ActivityScenario<MainActivity>, selector: String): String? =
        js(scenario, "(function(){var n=document.querySelector(${JSONObject.quote(selector)});return n?n.textContent:null})()")
            as? String

    fun count(scenario: ActivityScenario<MainActivity>, selector: String): Int =
        (js(scenario, "document.querySelectorAll(${JSONObject.quote(selector)}).length") as Number).toInt()

    /** A page fetch as the reader makes it: "status|content-type|nosniff|cache" or "error". */
    fun fetch(scenario: ActivityScenario<MainActivity>, url: String, method: String = "GET"): String {
        val key = "__fetch" + System.nanoTime()
        js(scenario, "window.$key = null; fetch(${JSONObject.quote(url)}, {method: ${JSONObject.quote(method)}})" +
            ".then(function(r){ window.$key = r.status + '|' + r.headers.get('content-type') + '|' + " +
            "r.headers.get('x-content-type-options') + '|' + r.headers.get('cache-control'); })" +
            ".catch(function(){ window.$key = 'error'; }); 0")
        waitFor(scenario, "window.$key !== null")
        return js(scenario, "window.$key") as String
    }

    /**
     * A finger swipe across the middle of the WebView, from right to left
     * when [toNext]. On the CI emulator an injected gesture now and then
     * never reaches the page at all (no touch event of any kind, with the
     * app's window focused and on top), so the page's own record of touch
     * events is checked and the gesture is sent again, up to three times,
     * only when the page saw nothing of it.
     */
    fun swipe(scenario: ActivityScenario<MainActivity>, toNext: Boolean) {
        val activity = activity(scenario)
        val view = activity.webViewForTest!!
        val location = IntArray(2)
        instrumentation.runOnMainSync { view.getLocationOnScreen(location) }
        val y = location[1] + view.height * 0.4f
        val left = location[0] + view.width * 0.2f
        val right = location[0] + view.width * 0.8f
        val (from, to) = if (toNext) right to left else left to right
        delivered(scenario, "swipe from $from,$y to $to,$y over a WebView at ${location[0]},${location[1]} " +
            "sized ${view.width}x${view.height}") {
            val down = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, down, down, from, y)
            for (step in 1..10) touch(MotionEvent.ACTION_MOVE, down, down + step * 12L, from + (to - from) * step / 10, y)
            touch(MotionEvent.ACTION_UP, down, down + 140, to, y)
        }
    }

    /**
     * Sends input with [send] until the page has seen it end (a touchend, a
     * touchcancel as a long press gives, or a keyup), at most three times. A test that expects nothing to change
     * after a gesture is then not passing on a gesture that never arrived.
     */
    fun delivered(scenario: ActivityScenario<MainActivity>, what: String, send: () -> Unit) {
        var last: String? = null
        repeat(3) {
            js(scenario, INPUT_LOG)
            readyForInput(scenario)
            try {
                send()
            } catch (e: AssertionError) {
                // A window of another app was over the point; try again.
                last = e.message
                SystemClock.sleep(1_000)
                return@repeat
            }
            val deadline = SystemClock.uptimeMillis() + 3_000
            while (SystemClock.uptimeMillis() < deadline) {
                if (js(scenario, "window.__inputLog.some(function(e){return /^(touchend|touchcancel|keyup) /.test(e)})") == true) return
                SystemClock.sleep(100)
            }
            last = "the page saw: " + js(scenario, "JSON.stringify(window.__inputLog)")
            SystemClock.sleep(1_000)
        }
        fail("$what did not reach the page; $last; windows: ${windows()}")
    }

    /**
     * A real tap on the element [selector] matches, as a finger gives it. The
     * page counts only such input as the person's own (a script's click()
     * may not write to the clipboard, for one).
     */
    fun tap(scenario: ActivityScenario<MainActivity>, selector: String) {
        waitUntilStill(scenario, selector)
        val box = js(
            scenario,
            "(function(){var r=document.querySelector(${JSONObject.quote(selector)}).getBoundingClientRect();" +
                "return [r.left+r.width/2, r.top+r.height/2]})()",
        ) as org.json.JSONArray
        tapAt(scenario, box.getDouble(0), box.getDouble(1), "tap on $selector")
    }

    /**
     * Waits until [selector] has stayed where it is for 200 ms. A tap that
     * lands while the page is still moving the button can be lost.
     */
    private fun waitUntilStill(scenario: ActivityScenario<MainActivity>, selector: String) {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var last = ""
        var since = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() < deadline) {
            val now = js(
                scenario,
                "(function(){var e=document.querySelector(${JSONObject.quote(selector)});if(!e)return '';var r=e.getBoundingClientRect();" +
                    "return [r.left,r.top,r.width,r.height].join(',')})()",
            ) as? String ?: ""
            if (now != last) {
                last = now
                since = SystemClock.uptimeMillis()
            } else if (now.isNotEmpty() && SystemClock.uptimeMillis() - since >= 200) {
                return
            }
            SystemClock.sleep(50)
        }
    }

    /** A real tap at the page point ([x], [y]) in CSS pixels. */
    fun tapAt(scenario: ActivityScenario<MainActivity>, x: Double, y: Double, what: String = "tap") {
        val ratio = (js(scenario, "window.devicePixelRatio") as Number).toDouble()
        val view = activity(scenario).webViewForTest!!
        val origin = IntArray(2)
        instrumentation.runOnMainSync { view.getLocationOnScreen(origin) }
        val screenX = origin[0] + (x * ratio).toFloat()
        val screenY = origin[1] + (y * ratio).toFloat()
        delivered(scenario, "$what at $screenX,$screenY") {
            val down = SystemClock.uptimeMillis()
            touch(MotionEvent.ACTION_DOWN, down, down, screenX, screenY)
            touch(MotionEvent.ACTION_UP, down, down + 60, screenX, screenY)
        }
    }

    private fun touch(action: Int, down: Long, time: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(down, time, action, x, y, 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        try {
            instrumentation.sendPointerSync(event)
        } catch (e: IllegalArgumentException) {
            throw AssertionError("touch at $x,$y did not reach the app; windows: " + windows(), e)
        } finally {
            event.recycle()
        }
    }

    /** Bytes the fixture provider delivered for its last stream of [path]. */
    fun written(path: String): Long {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            val bytes = context.contentResolver
                .call(FixtureProvider.uri(path), "written", path, null)?.getLong("bytes") ?: -1
            if (bytes >= 0) return bytes
            SystemClock.sleep(100)
        }
        fail("the fixture stream for $path did not finish")
        return -1
    }

    private const val STATE =
        "JSON.stringify({render: document.documentElement.dataset.renderState," +
            " state: (document.getElementById('statePane')||{dataset:{}}).dataset.state," +
            " eyebrow: (document.getElementById('stateEyebrow')||{}).textContent," +
            " title: (document.getElementById('stateTitle')||{}).textContent," +
            " message: (document.getElementById('stateMessage')||{}).textContent," +
            " readerHidden: (document.getElementById('readerPane')||{}).hidden," +
            " counter: (document.getElementById('slideCounter')||{}).textContent," +
            " input: window.__inputLog})"

    /** The page's record of the input it gets, cleared each time. */
    private const val INPUT_LOG =
        "if (window.__inputLog) { window.__inputLog.length = 0; } else { window.__inputLog = [];" +
            " ['touchstart','touchmove','touchend','touchcancel','keydown','keyup'].forEach(function(type){" +
            " document.addEventListener(type, function(e){ var t = (e.changedTouches || [])[0];" +
            " if (window.__inputLog.length < 40) window.__inputLog.push(type + ' ' + (e.target.id || e.target.className || e.target.tagName) +" +
            " (t ? ' ' + Math.round(t.clientX) + ',' + Math.round(t.clientY) + ' n' + e.touches.length : ' ' + e.key)); }, true); }); } 0"
}
