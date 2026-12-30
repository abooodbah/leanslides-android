package io.github.abooodbah.leanslides

/**
 * The interface language, as desktop LeanSlides names it: the setting
 * is "auto", "en", "zh-CN", "ja" or "ru"; English is the fallback. On Android,
 * "auto" is the language Android picks for the app from the phone's
 * languages (R.string.interface_language: values-zh-rCN covers zh-CN, zh-SG
 * and zh-Hans, values-ja covers ja, values-ru covers ru), so the page and the app's own strings
 * always agree.
 */
object InterfaceLanguage {
    val SETTINGS = listOf("auto", "en", "zh-CN", "ja", "ru")
    val LANGUAGES = listOf("en", "zh-CN", "ja", "ru")

    /** A saved name; anything else gives "auto". */
    fun settingName(name: String?): String = if (name in SETTINGS) name!! else "auto"

    /** The language the interface shows: the chosen one, or the phone's. */
    fun resolve(setting: String, systemLanguage: String): String {
        val chosen = if (setting == "auto") systemLanguage else setting
        return if (chosen in LANGUAGES) chosen else "en"
    }
}
