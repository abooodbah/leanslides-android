package io.github.abooodbah.leanslides

import org.json.JSONException
import org.json.JSONObject

/**
 * What the reader page asks of the host (docs/HOST.md). Anything else, and
 * anything malformed, is ignored. The desktop's tab, recent-file and editor
 * choices have no meaning on the phone and are ignored too.
 */
sealed interface ReaderCommand {
    data object Ready : ReaderCommand
    data object Open : ReaderCommand
    data object Reload : ReaderCommand
    data object OpenInEditor : ReaderCommand
    data object ClearPlaces : ReaderCommand
    data class Link(val href: String) : ReaderCommand
    data class SetTheme(val theme: String) : ReaderCommand
    data class SetLanguage(val language: String) : ReaderCommand
    data class Present(val on: Boolean) : ReaderCommand
    data class Rendered(val generation: Int, val slide: Int, val ms: Long) : ReaderCommand
    data class RenderFailed(val generation: Int) : ReaderCommand

    /** Android only (android-host.js): whether back should go to the page. */
    data class Back(val open: Boolean) : ReaderCommand

    companion object {
        val THEMES = setOf("system", "light", "dark", "dim", "dusk")
        val LANGUAGES = setOf("auto", "en", "zh-CN", "ja", "ru")

        fun parse(message: String): ReaderCommand? {
            if (message.length > 64 * 1024) return null
            val data = try {
                JSONObject(message)
            } catch (error: JSONException) {
                return null
            }
            return when (data.optString("type")) {
                "ready" -> Ready
                "open" -> Open
                "reload" -> Reload
                "openInEditor" -> OpenInEditor
                "clearPlaces" -> ClearPlaces
                "link" -> data.optString("href").takeIf { it.isNotEmpty() && it.length <= 8192 }?.let(::Link)
                "setTheme" -> data.optString("theme").takeIf { it in THEMES }?.let(::SetTheme)
                "setLanguage" -> data.optString("language").takeIf { it in LANGUAGES }?.let(::SetLanguage)
                "present" -> (data.opt("on") as? Boolean)?.let(::Present)
                "rendered" -> Rendered(data.optInt("generation", -1), data.optInt("slide", -1), data.optLong("ms", -1))
                "renderFailed" -> RenderFailed(data.optInt("generation", -1))
                "androidBack" -> (data.opt("open") as? Boolean)?.let(::Back)
                else -> null
            }
        }
    }
}
