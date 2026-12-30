package io.github.abooodbah.leanslides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** What the page may ask, and what is ignored. */
class ReaderCommandTest {
    private fun parse(json: String) = ReaderCommand.parse(json)

    @Test
    fun theCommandsTheAppAnswers() {
        assertEquals(ReaderCommand.Ready, parse("{\"type\":\"ready\"}"))
        assertEquals(ReaderCommand.Open, parse("{\"type\":\"open\"}"))
        assertEquals(ReaderCommand.Reload, parse("{\"type\":\"reload\"}"))
        assertEquals(ReaderCommand.OpenInEditor, parse("{\"type\":\"openInEditor\"}"))
        assertEquals(ReaderCommand.Link("https://example.com/"), parse("{\"type\":\"link\",\"href\":\"https://example.com/\"}"))
        assertEquals(ReaderCommand.SetTheme("dim"), parse("{\"type\":\"setTheme\",\"theme\":\"dim\"}"))
        assertEquals(ReaderCommand.SetLanguage("zh-CN"), parse("{\"type\":\"setLanguage\",\"language\":\"zh-CN\"}"))
        assertEquals(ReaderCommand.Present(true), parse("{\"type\":\"present\",\"on\":true}"))
        assertEquals(ReaderCommand.Present(false), parse("{\"type\":\"present\",\"on\":false}"))
        assertEquals(ReaderCommand.Rendered(3, 0, 41), parse("{\"type\":\"rendered\",\"tab\":1,\"generation\":3,\"slide\":0,\"ms\":41}"))
        assertEquals(ReaderCommand.RenderFailed(3), parse("{\"type\":\"renderFailed\",\"generation\":3}"))
        assertEquals(ReaderCommand.Back(true), parse("{\"type\":\"androidBack\",\"open\":true}"))
        assertEquals(ReaderCommand.Back(false), parse("{\"type\":\"androidBack\",\"open\":false}"))
    }

    @Test
    fun theDesktopsSettingNames() {
        assertEquals(setOf("system", "light", "dark", "dim", "dusk"), ReaderCommand.THEMES)
        assertEquals(setOf("auto", "en", "zh-CN", "ja", "ru"), ReaderCommand.LANGUAGES)
    }

    @Test
    fun forgettingAllPlacesIsHeard() {
        assertNotNull(parse("{\"type\":\"clearPlaces\"}"))
    }

    @Test
    fun anythingElseIsIgnored() {
        for (ignored in listOf(
            "",
            "not json",
            "[]",
            "{}",
            "{\"type\":\"selectTab\",\"tab\":2}",
            "{\"type\":\"openRecent\",\"path\":\"C:\\\\x.pptx\"}",
            "{\"type\":\"link\"}",
            "{\"type\":\"link\",\"href\":\"\"}",
            "{\"type\":\"link\",\"href\":\"" + "a".repeat(8193) + "\"}",
            "{\"type\":\"setTheme\",\"theme\":\"neon\"}",
            "{\"type\":\"setLanguage\",\"language\":\"fr\"}",
            "{\"type\":\"setLanguage\",\"language\":\"zh-TW\"}",
            "{\"type\":\"present\",\"on\":\"true\"}",
            "{\"type\":\"present\"}",
            "{\"type\":\"androidBack\",\"open\":1}",
            "{\"type\":\"ready\",\"pad\":\"" + "a".repeat(64 * 1024) + "\"}",
        )) {
            assertNull(ignored.take(80), parse(ignored))
        }
    }

    @Test
    fun theLongestLinkIsKept() {
        val href = "https://example.com/" + "a".repeat(8192 - 20)
        assertEquals(ReaderCommand.Link(href), parse("{\"type\":\"link\",\"href\":\"$href\"}"))
    }
}
