package io.github.abooodbah.leanslides

/**
 * The reader's surface colour for each theme (reader.css at v0.2.0: the
 * --surface of :root, [data-theme="dark"], "dim" and "dusk"), so the system
 * bars meet the page without a seam.
 */
object Themes {
    class Colors(val surface: Int, val dark: Boolean)

    private const val LIGHT = 0xFFFFFFFF.toInt()
    private const val DARK = 0xFF1A1917.toInt()
    private const val DIM = 0xFF25282C.toInt()
    private const val DUSK = 0xFF29241E.toInt()

    fun colors(theme: String, systemNight: Boolean): Colors = when (theme) {
        "light" -> Colors(LIGHT, false)
        "dark" -> Colors(DARK, true)
        "dim" -> Colors(DIM, true)
        "dusk" -> Colors(DUSK, true)
        else -> if (systemNight) Colors(DARK, true) else Colors(LIGHT, false)
    }
}
