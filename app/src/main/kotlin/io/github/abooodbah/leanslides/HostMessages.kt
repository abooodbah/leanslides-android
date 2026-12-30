package io.github.abooodbah.leanslides

import org.json.JSONObject

/**
 * Messages to the reader page, in the desktop host's shapes (docs/HOST.md and
 * src/windows/App.cpp). The core's JSON (the index and failure reports) is
 * passed through as its own bytes, never parsed and written again.
 */
object HostMessages {
    // The app's own failure codes. The reader does not know them and would say
    // "not a presentation"; android-host.js shows the report's errorMessage.
    const val CODE_TOO_LARGE = "android-too-large"
    const val CODE_OUT_OF_MEMORY = "android-out-of-memory"
    const val CODE_READ_FAILED = "android-read-failed"

    private fun q(value: String): String = JSONObject.quote(value)

    fun host(version: String, editorLabel: String, language: String): String =
        "{\"type\":\"host\",\"platform\":\"android\",\"version\":${q(version)}," +
            "\"editor\":{\"kind\":\"android\",\"label\":${q(editorLabel)}},\"tabs\":false," +
            "\"language\":${q(language)}}"

    fun theme(theme: String): String = "{\"type\":\"theme\",\"theme\":${q(theme)}}"

    fun empty(): String = "{\"type\":\"empty\",\"recent\":[]}"

    fun placesCleared(): String = "{\"type\":\"placesCleared\"}"

    fun status(message: String, tone: String): String =
        "{\"type\":\"status\",\"message\":${q(message)},\"tone\":${q(tone)}}"

    fun presenting(on: Boolean): String = "{\"type\":\"presenting\",\"on\":$on}"

    // The phone has one presentation at a time and no tabs, but the reader keeps
    // the slide and zoom of each tab number it has seen. So every file opened
    // is a new tab to it, and a file that is read again keeps its number.

    fun deckUrl(tab: Int, generation: Int): String = "${ReaderAssets.DECK_PREFIX}$tab/$generation/"

    /**
     * [place] is the slide the file was left on, from 0. [first] is that slide
     * as the core gives it (Deck.firstSlide), so the page need not ask for it.
     */
    fun document(tab: Int, generation: Int, fileName: String, index: String, place: Int = 0, first: String? = null): String =
        "{\"type\":\"document\",\"tab\":$tab,\"generation\":$generation,\"fileName\":${q(fileName)}," +
            "\"displayPath\":\"\",\"deckUrl\":${q(deckUrl(tab, generation))}," +
            (if (place > 0) "\"place\":$place," else "") +
            (if (first != null) "\"first\":$first," else "") +
            "\"index\":$index}"

    fun fallback(tab: Int, generation: Int, fileName: String, report: String): String =
        "{\"type\":\"fallback\",\"tab\":$tab,\"generation\":$generation,\"fileName\":${q(fileName)}," +
            "\"displayPath\":\"\",\"report\":$report}"

    /** A failure report in the core's shape (core::FailureJson) for the app's own refusals. */
    fun failureReport(code: String, message: String, sourceBytes: Long): String =
        "{\"ok\":false,\"errorCode\":${q(code)},\"errorMessage\":${q(message)}," +
            "\"kind\":\"not-a-presentation\",\"sourceBytes\":$sourceBytes}"
}
