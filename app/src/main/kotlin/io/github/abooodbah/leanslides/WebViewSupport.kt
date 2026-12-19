package io.github.abooodbah.leanslides

/**
 * The reader page uses CSS `inset` (WebView 87), `:where()` (88) and
 * `replaceChildren()` (86). Older WebView builds cannot show it, so the app
 * shows a plain message instead.
 */
object WebViewSupport {
    const val MINIMUM_MAJOR = 88

    /** The major version in a WebView versionName such as "124.0.6367.82", or null. */
    fun majorVersion(versionName: String?): Int? =
        versionName?.trim()?.substringBefore('.')?.toIntOrNull()

    fun isSupported(versionName: String?): Boolean {
        val major = majorVersion(versionName) ?: return false
        return major >= MINIMUM_MAJOR
    }
}
