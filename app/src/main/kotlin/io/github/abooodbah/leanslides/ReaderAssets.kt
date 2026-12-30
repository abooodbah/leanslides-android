package io.github.abooodbah.leanslides

/**
 * The reader page is served from the app's assets under the desktop's origin,
 * https://app.leanslides.invalid (.invalid can never resolve), with the
 * desktop host's rules (src/windows/App.cpp, AssetPath and AssetContentType):
 * only plain paths of letters, digits, '.', '_', '-' and '/', without empty,
 * "." or ".." segments, at most 512 characters, and only known file types.
 * Deck addresses (/deck/...) are answered by the core (Deck.serve). Every
 * other request, local or remote, gets 404.
 */
object ReaderAssets {
    const val ORIGIN = "https://app.leanslides.invalid"
    const val PAGE_PATH = "reader.html"
    const val PAGE_URL = "$ORIGIN/$PAGE_PATH"
    const val DECK_PREFIX = "$ORIGIN/deck/"

    /** What android-host.js fetches to get its message port (MainActivity.connect). */
    const val CONNECT_URL = "$ORIGIN/android-connect"

    /** The desktop's reader files, copied unchanged by scripts/update-core.sh. */
    const val READER_ROOT = "reader"

    /** The app's own files, which the page gets in addition (see [page]): the host script, the stylesheet and three icons. */
    private val androidFiles = mapOf(
        "android-host.js" to "android/android-host.js",
        "android.css" to "android/android.css",
        "android-open-elsewhere.svg" to "android/android-open-elsewhere.svg",
        "android-previous-page.svg" to "android/android-previous-page.svg",
        "android-notes.svg" to "android/android-notes.svg",
        "android-present.svg" to "android/android-present.svg",
    )

    private val types = listOf(
        ".html" to "text/html; charset=utf-8",
        ".css" to "text/css; charset=utf-8",
        ".js" to "text/javascript; charset=utf-8",
        ".mjs" to "text/javascript; charset=utf-8",
        ".json" to "application/json",
        ".woff2" to "font/woff2",
        ".woff" to "font/woff",
        ".ttf" to "font/ttf",
        ".svg" to "image/svg+xml",
        ".png" to "image/png",
    )

    data class Asset(val assetPath: String, val contentType: String)

    /**
     * The page in [language] ("en", "zh-CN", "ja" or "ru"), which android-host.js
     * reads. [opening] says that a file is on its way, so that the page does
     * not draw its empty screen first.
     */
    fun pageUrl(language: String, opening: Boolean): String = "$PAGE_URL?lang=$language" + if (opening) "&opening=1" else ""

    fun isDeckUrl(url: String): Boolean = url.startsWith(DECK_PREFIX)

    /** The asset for [url], or null when the request gets 404. */
    fun route(url: String): Asset? {
        val path = assetPath(url) ?: return null
        val type = types.firstOrNull { (suffix, _) -> path.length > suffix.length && path.endsWith(suffix) }
            ?.second ?: return null
        val file = androidFiles[path] ?: "$READER_ROOT/$path"
        return Asset(file, type)
    }

    /** The desktop's AssetPath: the path below the origin, or null. */
    fun assetPath(url: String): String? {
        if (url.length > 512 || !url.startsWith("$ORIGIN/")) return null
        val path = url.substring(ORIGIN.length + 1).substringBefore('?').substringBefore('#')
        if (path.isEmpty() || path.startsWith("deck/")) return null
        if (!path.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' || it == '/' }) {
            return null
        }
        if (path.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return path
    }

    /**
     * reader.html as served: the desktop's file with the app's stylesheet
     * after reader.css and android-host.js before the first script. The host
     * script must run before reader.js, which takes window.chrome.webview
     * when it starts.
     */
    fun page(desktopHtml: String): String {
        val css = "<link rel=\"stylesheet\" href=\"/reader.css\" />"
        val script = "<script src=\"/i18n.js\" defer></script>"
        check(desktopHtml.contains(css) && desktopHtml.contains(script)) { "reader.html changed shape" }
        return desktopHtml
            .replaceFirst(css, "$css\n    <link rel=\"stylesheet\" href=\"/android.css\" />")
            .replaceFirst(script, "<script src=\"/android-host.js\"></script>\n    $script")
    }
}
