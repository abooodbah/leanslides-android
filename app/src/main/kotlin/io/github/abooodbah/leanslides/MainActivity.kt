package io.github.abooodbah.leanslides

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.FrameLayout
import android.widget.TextView
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.math.roundToInt

/**
 * Shows one presentation in the desktop reader page. Files arrive through
 * VIEW and SEND intents or the Open buttons; the app reads them with the
 * grant that came with them and never writes to them. The desktop core
 * (libleanslides.so) reads every file; the page only ever receives the
 * core's JSON and pictures, through the deck addresses the desktop host
 * answers (docs/HOST.md).
 *
 * Without a file the reader page shows its own empty state, with the same
 * top bar and buttons as for a presentation, so the empty and error screens
 * look like the other Lean apps'. Opening a file while the page is still
 * loading works as before: the file is sent once the page connects.
 */
class MainActivity : Activity() {
    // Milliseconds from creation to each step of the first presentation, for
    // scripts/measure.sh. Each step is logged once per activity.
    private val createdAt = SystemClock.uptimeMillis()
    private val phases = HashSet<String>()

    private fun phase(name: String) {
        if (phases.add(name)) Log.i(TIMING, "phase $name ${SystemClock.uptimeMillis() - createdAt} ms")
    }

    private sealed interface Shown {
        data object Empty : Shown

        /** [first] is slide number [slide] with its model, for as long as that is the slide on screen. */
        class Presentation(
            val name: String,
            val tab: Int,
            val generation: Int,
            val deck: Deck,
            val index: String,
            val places: Places.Keys?,
            var slide: Int,
            var first: String?,
            /** Whether the slide on screen has been remembered, or is not to be until another one is. */
            var remembered: Boolean,
        ) : Shown

        /**
         * [report] gives the core's report, which the page translates, or the
         * app's own, written in the interface language each time it is sent.
         */
        class Fallback(val name: String, val tab: Int, val generation: Int, val report: (Resources) -> String) : Shown
    }

    private lateinit var root: FrameLayout
    private lateinit var prefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    private var webView: WebView? = null
    private var port: WebMessagePort? = null
    private var readerReady = false
    private var source: Uri? = null

    @Volatile private var shown: Shown = Shown.Empty
    private var generation = 0
    private var tab = 0
    private var loads = 0
    private var loading = false
    private var awaitingFirstRender = true
    private var theme = "system"
    private var language = "auto"
    private var presenting = false

    /** reader.html with the app's two files added, read once. */
    private var pageHtml: ByteArray? = null

    /** The app's own strings in the interface language. Read on the worker too. */
    @Volatile private lateinit var strings: Resources

    /** Every request the WebView made that was refused. Read by the instrumented tests. */
    internal val blockedRequests = CopyOnWriteArrayList<String>()

    /** Every deck address the WebView asked for. Read by the instrumented tests. */
    internal val deckRequests = CopyOnWriteArrayList<String>()

    internal val webViewForTest: WebView? get() = webView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        theme = prefs.getString(KEY_THEME, "system")?.takeIf { it in ReaderCommand.THEMES } ?: "system"
        language = InterfaceLanguage.settingName(prefs.getString(KEY_LANGUAGE, null))
        strings = localized()

        root = FrameLayout(this)
        setContentView(root)
        layOutEdgeToEdge()
        applyBarColors()

        val restored = savedInstanceState?.getString(STATE_URI)?.let(Uri::parse)
        val uri = restored ?: uriFrom(intent)
        // No file: the page starts anyway and shows its empty state. An old
        // WebView gets the plain message instead (startReader).
        if (uri != null) open(uri) else startReader()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        uriFrom(intent)?.let { open(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        source?.let { outState.putString(STATE_URI, it.toString()) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // The page follows the system's light and dark through its own media
        // query; only the bars are set here.
        applyBarColors()
    }

    /** The last moment Android promises before it may end the app. */
    override fun onPause() {
        super.onPause()
        main.removeCallbacks(savePlaces)
        Places.save(this)
    }

    override fun onDestroy() {
        worker.shutdownNow()
        // Messages the page sent just before this can still be queued on the
        // main thread. Dropping the port first makes them no-ops instead of
        // answers on a closed port, which throws.
        readerReady = false
        port?.close()
        port = null
        webView?.destroy()
        (shown as? Shown.Presentation)?.deck?.close()
        super.onDestroy()
    }

    @Deprecated("Activity result API from the platform; AndroidX is not used.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == REQUEST_OPEN && resultCode == RESULT_OK && uri != null) open(uri)
    }

    // Opening presentations

    private fun uriFrom(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        else -> null
    }

    /** Shows the file at [uri]; [again] when it is the one on screen, read once more. */
    private fun open(uri: Uri, again: Boolean = false) {
        source = uri
        val load = ++loads
        val next = ++generation
        if (!again) tab = next
        val tab = tab
        // Read again, the file stays where it is on the page.
        val here = if (again) (shown as? Shown.Presentation)?.slide else null
        loading = true
        // Reading starts before the page does: making the WebView keeps this
        // thread busy for longer than reading most files takes.
        worker.execute {
            val result = load(uri, tab, next, here)
            main.post {
                if (load != loads || isDestroyed) {
                    (result as? Shown.Presentation)?.deck?.close()
                    return@post
                }
                loading = false
                val previous = shown
                shown = result
                if (readerReady) sendCurrentView()
                // The page asks only for the new generation's addresses now;
                // a request still running on the old deck finishes first.
                if (previous is Shown.Presentation && previous !== result) previous.deck.close()
            }
        }
        // Without a page there is nothing to show the file in.
        if (!startReader()) loads++
    }

    private fun load(uri: Uri, tab: Int, generation: Int, here: Int?): Shown {
        val name = displayName(uri)
        val bytes = try {
            // Only content URIs carry a grant from the sending app. Paths and
            // other schemes would read with this app's own access instead.
            if (uri.scheme != "content") throw SecurityException("not a content URI")
            val size = queryLong(uri, OpenableColumns.SIZE) ?: -1
            val input = contentResolver.openInputStream(uri) ?: throw IOException("no stream")
            input.use { PresentationReader.readLimited(it, PresentationReader.MAX_BYTES, size) }
        } catch (error: PresentationReader.TooLargeException) {
            val size = queryLong(uri, OpenableColumns.SIZE) ?: 0
            return failed(name, tab, generation, HostMessages.CODE_TOO_LARGE, R.string.too_large, size)
        } catch (error: OutOfMemoryError) {
            return failed(name, tab, generation, HostMessages.CODE_OUT_OF_MEMORY, R.string.out_of_memory, 0)
        } catch (error: Exception) {
            // FileNotFoundException, SecurityException and other provider failures.
            return failed(name, tab, generation, HostMessages.CODE_READ_FAILED, R.string.cannot_read, 0)
        }
        val started = SystemClock.uptimeMillis()
        val opened = try {
            Deck.open(bytes)
        } catch (error: OutOfMemoryError) {
            null
        } ?: return failed(name, tab, generation, HostMessages.CODE_OUT_OF_MEMORY, R.string.out_of_memory, bytes.size.toLong())
        Log.i(TIMING, "core opened ${bytes.size} bytes in ${SystemClock.uptimeMillis() - started} ms")
        val report = String(opened.report, Charsets.UTF_8)
        val deck = opened.deck
        if (deck == null) return Shown.Fallback(name, tab, generation) { report }
        val keys = deck.placeKeys(name)
        val slide = here ?: keys?.let { Places.get(this, it) } ?: 0
        return Shown.Presentation(name, tab, generation, deck, report, keys, slide, deck.firstSlide(slide), remembered = here != null)
    }

    private fun failed(name: String, tab: Int, generation: Int, code: String, message: Int, sourceBytes: Long): Shown =
        Shown.Fallback(name, tab, generation) { strings ->
            HostMessages.failureReport(code, strings.getString(message), sourceBytes)
        }

    private fun displayName(uri: Uri): String {
        val queried = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getString(index) else null
            }
        } catch (error: Exception) {
            null
        }
        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: strings.getString(R.string.untitled)
    }

    private fun queryLong(uri: Uri, column: String): Long? = try {
        contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(column)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else null
        }
    } catch (error: Exception) {
        null
    }

    // Screens

    /** Puts the reader page on screen. False when this WebView cannot show it. */
    private fun startReader(): Boolean {
        if (webView != null) return true
        val provider = try {
            WebView.getCurrentWebViewPackage()?.versionName
        } catch (error: RuntimeException) {
            null
        }
        if (!WebViewSupport.isSupported(provider)) {
            showMessage(
                strings.getString(
                    R.string.webview_needed,
                    WebViewSupport.MINIMUM_MAJOR,
                    provider?.takeIf { it.isNotBlank() } ?: strings.getString(R.string.webview_none),
                ),
            )
            return false
        }
        return try {
            createWebView()
            phase("webview created")
            true
        } catch (error: RuntimeException) {
            // Thrown when the WebView provider is missing or being updated.
            showMessage(strings.getString(R.string.webview_needed, WebViewSupport.MINIMUM_MAJOR, strings.getString(R.string.webview_none)))
            false
        }
    }

    private fun showMessage(message: String) {
        root.removeAllViews()
        val padding = (24 * resources.displayMetrics.density).roundToInt()
        root.addView(
            TextView(this).apply {
                id = R.id.message
                text = message
                gravity = Gravity.CENTER
                textSize = 18f
                setTextColor(getColor(R.color.ink))
                setPadding(padding, padding, padding, padding)
            },
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT),
        )
        reportDrawnSoon()
    }

    // The reader page

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() {
        if (isDebuggable()) WebView.setWebContentsDebuggingEnabled(true)
        val view = WebView(this)
        view.setBackgroundColor(Color.TRANSPARENT)
        with(view.settings) {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            databaseEnabled = false
            setGeolocationEnabled(false)
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = false
            mediaPlaybackRequiresUserGesture = true
            // Network loads stay blocked (the app has no INTERNET permission);
            // every request is answered or refused in shouldInterceptRequest.
            // The page zooms the slide itself.
            builtInZoomControls = false
            setSupportZoom(false)
            // The system font size applies to the reader's own text.
            textZoom = (resources.configuration.fontScale * 100).roundToInt()
        }
        view.webViewClient = ReaderClient()
        if (isDebuggable()) view.webChromeClient = ConsoleLog
        root.removeAllViews()
        root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        webView = view
        readerReady = false
        // The page is told the phone's language; a language chosen in the
        // settings comes in the host message, so "System" stays the phone's.
        view.loadUrl(ReaderAssets.pageUrl(systemLanguage(), opening = loading || shown != Shown.Empty))
    }

    private inner class ReaderClient : WebViewClient() {
        // Runs on a WebView thread.
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url.toString()
            if (request.method != "GET") return refuse(url)
            if (ReaderAssets.isDeckUrl(url)) return serveDeck(url)
            if (url == ReaderAssets.CONNECT_URL) {
                // The page asks for its port while it is still loading, so
                // the presentation can be in the first picture it draws.
                main.post { if (view === webView && !readerReady) connect(view) }
                return answer("text/plain; charset=utf-8", ByteArray(0))
            }
            val asset = ReaderAssets.route(url) ?: return refuse(url)
            return try {
                val body = if (asset.assetPath == "${ReaderAssets.READER_ROOT}/${ReaderAssets.PAGE_PATH}") {
                    page()
                } else {
                    assets.open(asset.assetPath).use { it.readBytes() }
                }
                answer(asset.contentType, body)
            } catch (error: IOException) {
                refuse(url)
            }
        }

        // Links are handled by the page, which posts them. Anything that
        // still tries to navigate is refused.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        // Once more if the page has not answered on its first port: a port
        // sent before the WebView had switched to this page is lost.
        override fun onPageFinished(view: WebView, url: String) {
            if (view !== webView || !url.startsWith(ReaderAssets.PAGE_URL)) return
            phase("page loaded")
            if (!readerReady) connect(view)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Without this the whole app would close. Start a new page; it
            // asks for the presentation again when it is ready.
            if (view === webView) {
                root.removeView(view)
                webView = null
                port = null
                readerReady = false
                view.destroy()
                createWebView()
            }
            return true
        }
    }

    @Synchronized
    private fun page(): ByteArray =
        pageHtml ?: ReaderAssets.page(assets.open("${ReaderAssets.READER_ROOT}/${ReaderAssets.PAGE_PATH}").use { it.readBytes() }
            .toString(Charsets.UTF_8)).toByteArray(Charsets.UTF_8).also { pageHtml = it }

    private fun serveDeck(url: String): WebResourceResponse {
        deckRequests += url
        val current = shown as? Shown.Presentation ?: return refuse(url)
        val served = try {
            current.deck.serve(url, current.tab, current.generation)
        } catch (closed: IllegalStateException) {
            null // Replaced by a newer presentation while this was asked.
        } catch (error: OutOfMemoryError) {
            null
        } ?: return refuse(url)
        return answer(served.contentType, served.body)
    }

    /** 200 with the desktop host's headers. */
    private fun answer(contentType: String, body: ByteArray): WebResourceResponse {
        val mime = contentType.substringBefore(';').trim()
        val charset = contentType.substringAfter("charset=", "").trim().takeIf { it.isNotEmpty() }
        return WebResourceResponse(mime, charset, 200, "OK", HEADERS, ByteArrayInputStream(body))
    }

    /** The desktop host answers every refused request with 404. */
    private fun refuse(url: String): WebResourceResponse {
        blockedRequests += url
        return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", HEADERS, ByteArrayInputStream(ByteArray(0)))
    }

    /** Gives the page a port to talk to the app on, in place of any before it. */
    internal fun connect(view: WebView) {
        val (mine, theirs) = view.createWebMessageChannel()
        mine.setWebMessageCallback(
            object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(from: WebMessagePort, message: WebMessage) {
                    if (from === port) message.data?.let(::handleReaderMessage)
                }
            },
            main,
        )
        port = mine
        view.postWebMessage(WebMessage("leanslides-port", arrayOf(theirs)), Uri.parse(ReaderAssets.ORIGIN))
    }

    private fun send(message: String) {
        if (!readerReady) return
        try {
            port?.postMessage(WebMessage(message))
        } catch (closed: IllegalStateException) {
            // The page went away; the replacement page asks again when ready.
            readerReady = false
        }
    }

    private fun handleReaderMessage(message: String) {
        when (val command = ReaderCommand.parse(message) ?: return) {
            ReaderCommand.Ready -> {
                readerReady = true
                presenting = false
                setBackToPage(false)
                phase("reader ready")
                sendHost()
                send(HostMessages.theme(theme))
                sendCurrentView()
            }
            ReaderCommand.Open -> pickPresentation()
            ReaderCommand.Reload -> source?.let { open(it, again = true) }
            ReaderCommand.OpenInEditor -> openInAnotherApp()
            is ReaderCommand.SetTheme -> {
                theme = command.theme
                prefs.edit().putString(KEY_THEME, theme).apply()
                applyBarColors()
            }
            is ReaderCommand.SetLanguage -> {
                // The page has already switched; the app's own strings follow,
                // and a failure on screen is sent again in the new language.
                language = command.language
                prefs.edit().putString(KEY_LANGUAGE, language).apply()
                strings = localized()
                sendHost()
                if (shown is Shown.Fallback) sendCurrentView()
            }
            ReaderCommand.ClearPlaces -> clearPlaces()
            is ReaderCommand.Link -> followLink(command.href)
            is ReaderCommand.Present -> setPresenting(command.on)
            is ReaderCommand.Rendered -> {
                phase("rendered")
                Log.i(TIMING, "rendered slide ${command.slide} in ${command.ms} ms")
                if (awaitingFirstRender && command.generation == generation) reportDrawn()
                remember(command.generation, command.slide)
            }
            is ReaderCommand.RenderFailed -> if (awaitingFirstRender) reportDrawn()
            is ReaderCommand.Back -> setBackToPage(command.open)
        }
    }

    // Reading positions (docs/SPEC.md, section 9)

    private val savePlaces = Runnable {
        try {
            worker.execute { Places.save(this) }
        } catch (stopped: RejectedExecutionException) {
            // Closed meanwhile; onPause has saved.
        }
    }

    private fun remember(generation: Int, slide: Int) {
        val current = shown as? Shown.Presentation ?: return
        if (current.generation != generation || slide < 0) return
        // The slide a file opens on counts once, so a presentation that is
        // only looked at is the newest too and not the next to be dropped.
        if (current.remembered && slide == current.slide) return
        current.remembered = true
        if (slide != current.slide) current.first = null
        current.slide = slide
        val keys = current.places ?: return
        if (!Places.set(this, keys, slide)) return
        // Soon, for an app that is ended without a pause; at most once per
        // SAVE_MS while a reader pages on.
        main.removeCallbacks(savePlaces)
        main.postDelayed(savePlaces, SAVE_MS)
    }

    private fun clearPlaces() {
        main.removeCallbacks(savePlaces)
        if (Places.clear(this)) {
            send(HostMessages.placesCleared())
        } else {
            send(HostMessages.status(PLACES_NOT_CLEARED, "error"))
        }
    }

    private fun sendHost() {
        send(HostMessages.host(versionName(), strings.getString(R.string.open_in_another_app), language))
    }

    private fun sendCurrentView() {
        when (val current = shown) {
            Shown.Empty -> if (!loading) {
                send(HostMessages.empty())
                if (awaitingFirstRender) reportDrawn()
            }
            is Shown.Presentation -> {
                phase("presentation sent")
                send(HostMessages.document(current.tab, current.generation, current.name, current.index, current.slide, current.first))
            }
            is Shown.Fallback -> {
                send(HostMessages.fallback(current.tab, current.generation, current.name, current.report(strings)))
                if (awaitingFirstRender) reportDrawn()
            }
        }
    }

    private fun reportDrawn() {
        val view = webView ?: return
        awaitingFirstRender = false
        // Fires once the page's new content is ready to be drawn on screen.
        view.postVisualStateCallback(
            0,
            object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    phase("drawn")
                    fullyDrawn()
                }
            },
        )
    }

    private fun reportDrawnSoon() {
        awaitingFirstRender = false
        root.post { fullyDrawn() }
    }

    private fun fullyDrawn() {
        try {
            reportFullyDrawn()
        } catch (error: SecurityException) {
            // Some older builds required a permission for this call.
        }
    }

    // Commands from the page

    private fun pickPresentation() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, PICKER_TYPES)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(pick, REQUEST_OPEN)
        } catch (error: ActivityNotFoundException) {
            send(HostMessages.status(strings.getString(R.string.no_file_picker), "error"))
        }
    }

    /** Offers the same file to every other app that opens it, never to LeanSlides itself. */
    private fun openInAnotherApp() {
        val uri = source ?: return
        val type = try {
            contentResolver.getType(uri)
        } catch (error: Exception) {
            null
        } ?: PICKER_TYPES[0]
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(view, null)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java)))
        try {
            startActivity(chooser)
        } catch (error: RuntimeException) {
            // ActivityNotFoundException, or a SecurityException when this app
            // may not pass the grant on.
            send(HostMessages.status(strings.getString(R.string.no_other_app), "warning"))
        }
    }

    /** The desktop's rule for links (core::NormalizeExternalLink), then the system's handler. */
    private fun followLink(href: String) {
        val link = Deck.normalizeLink(href)
        if (link == null) {
            send(HostMessages.status(LINKS_REFUSED, "warning"))
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (error: ActivityNotFoundException) {
            send(HostMessages.status(strings.getString(R.string.no_app_for_link), "warning"))
        }
    }

    // Presenting: the slide alone, with the system bars hidden. The page
    // draws the show; the host only frees the whole screen for it.
    @Suppress("DEPRECATION")
    private fun setPresenting(on: Boolean) {
        presenting = on
        // A show is in landscape; afterwards the phone turns as it likes again.
        requestedOrientation = if (on) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController ?: return
            if (on) {
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsets.Type.systemBars())
            } else {
                controller.show(WindowInsets.Type.systemBars())
            }
        } else {
            window.decorView.systemUiVisibility = if (on) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            } else {
                0
            }
        }
    }

    // Back closes what the page has open (the link dialog, the menu, the
    // settings), then ends a show, as Esc does on the desktop. The page says
    // when something is open; only then does the app take back, so that
    // otherwise Android's own back leaves the app (with its preview on
    // Android 13 and later, where onBackPressed is not called).
    private var backToPage = false
    private var backCallback: Any? = null

    private fun setBackToPage(open: Boolean) {
        backToPage = open
        if (Build.VERSION.SDK_INT < 33) return
        val dispatcher = onBackInvokedDispatcher
        val registered = backCallback as OnBackInvokedCallback?
        if (open && registered == null) {
            val callback = OnBackInvokedCallback { backInPage() }
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            backCallback = callback
        } else if (!open && registered != null) {
            dispatcher.unregisterOnBackInvokedCallback(registered)
            backCallback = null
        }
    }

    private fun backInPage() {
        val view = webView ?: return
        view.evaluateJavascript("window.LeanSlidesAndroid && window.LeanSlidesAndroid.back()") { handled ->
            // The page had nothing left to close after all; end a show the
            // app still thinks is on.
            if (handled != "true" && presenting && !isDestroyed) {
                setPresenting(false)
                send(HostMessages.presenting(false))
            }
        }
    }

    // Android 12 and earlier call this, never the callback above.
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Back before Android 13; later versions use the callback in setBackToPage.")
    override fun onBackPressed() {
        if (backToPage && webView != null) backInPage() else leave()
    }

    private fun leave() {
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    // Language

    /** The language Android picks for the app: "en", "zh-CN", "ja" or "ru". */
    private fun systemLanguage(): String = resources.getString(R.string.interface_language)

    /** Resources for the app's own strings in the chosen language, or the phone's. */
    private fun localized(): Resources {
        if (language == "auto") return resources
        val config = Configuration(resources.configuration)
        config.setLocale(Locale.forLanguageTag(language))
        return createConfigurationContext(config).resources
    }

    // Window

    @Suppress("DEPRECATION")
    private fun layOutEdgeToEdge() {
        if (Build.VERSION.SDK_INT < 30) return
        // Android 15 and later always draw behind the bars; doing the same from
        // Android 11 keeps one code path for insets and the keyboard.
        window.setDecorFitsSystemWindows(false)
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsets.CONSUMED
        }
    }

    private fun isNight(): Boolean =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    @Suppress("DEPRECATION")
    private fun applyBarColors() {
        val colors = Themes.colors(theme, isNight())
        val dark = colors.dark
        val surface = colors.surface
        root.setBackgroundColor(surface)
        window.statusBarColor = surface
        window.navigationBarColor = surface
        if (Build.VERSION.SDK_INT >= 30) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else light, light)
        } else {
            val light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val flags = window.decorView.systemUiVisibility
            window.decorView.systemUiVisibility = if (dark) flags and light.inv() else flags or light
        }
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (error: Exception) {
        ""
    }

    private fun isDebuggable() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private object ConsoleLog : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            Log.d("LeanSlidesPage", "${message.messageLevel()} ${message.message()} (${message.lineNumber()})")
            return true
        }
    }

    private companion object {
        const val PREFERENCES = "reader"
        const val TIMING = "LeanSlidesTiming"
        const val KEY_THEME = "theme"
        const val KEY_LANGUAGE = "language"
        const val STATE_URI = "presentation"
        const val REQUEST_OPEN = 1

        /** The desktop host's words when a link is refused (src/windows/App.cpp, HandleLink). */
        const val LINKS_REFUSED = "LeanSlides opens web and email links only."

        /** The desktop host's words (src/windows/App.cpp, ClearPlaces). */
        const val PLACES_NOT_CLEARED = "LeanSlides could not delete its reading positions file."

        /** How long after a slide change its place is written while the app stays on screen. */
        const val SAVE_MS = 400L

        /** The desktop host's headers on every answer. */
        val HEADERS = mapOf("X-Content-Type-Options" to "nosniff", "Cache-Control" to "no-store")

        /**
         * The six PowerPoint Open XML types, the legacy .ppt and OpenDocument
         * types (which get the desktop's plain message), and generic binary
         * data, which Gmail, Drive and browsers can give a presentation.
         */
        val PICKER_TYPES = arrayOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.openxmlformats-officedocument.presentationml.template",
            "application/vnd.ms-powerpoint.presentation.macroEnabled.12",
            "application/vnd.ms-powerpoint.slideshow.macroEnabled.12",
            "application/vnd.ms-powerpoint.template.macroEnabled.12",
            "application/vnd.ms-powerpoint.presentation.macroenabled.12",
            "application/vnd.ms-powerpoint.slideshow.macroenabled.12",
            "application/vnd.ms-powerpoint.template.macroenabled.12",
            "application/vnd.ms-powerpoint",
            "application/vnd.oasis.opendocument.presentation",
            "application/octet-stream",
        )
    }
}
