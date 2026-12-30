package io.github.abooodbah.leanslides

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The host's messages keep the desktop host's shapes. */
class HostMessagesTest {
    @Test
    fun theHostMessage() {
        val host = JSONObject(HostMessages.host("0.1.0", "Open in another app", "ja"))
        assertEquals("host", host.getString("type"))
        assertEquals("android", host.getString("platform"))
        assertEquals("0.1.0", host.getString("version"))
        assertEquals("Open in another app", host.getJSONObject("editor").getString("label"))
        assertFalse(host.getBoolean("tabs"))
        assertEquals("ja", host.getString("language"))
    }

    @Test
    fun aDocumentCarriesTheCoresIndexAsItIs() {
        val index = "{\"slideCount\":3,\"title\":\"Q\\u00e9\",\"x\":1.2500}"
        val message = HostMessages.document(4, 7, "a \"b\".pptx", index)
        assertTrue("the index is passed through byte for byte", message.endsWith(",\"index\":$index}"))
        val json = JSONObject(message)
        assertEquals("document", json.getString("type"))
        assertEquals(4, json.getInt("tab"))
        assertEquals(7, json.getInt("generation"))
        assertEquals("a \"b\".pptx", json.getString("fileName"))
        assertEquals("https://app.leanslides.invalid/deck/4/7/", json.getString("deckUrl"))
        assertEquals("", json.getString("displayPath"))
    }

    @Test
    fun aDocumentSaysWhichSlideItOpensOnAndBringsThatSlide() {
        val first = "{\"slide\":4,\"model\":{\"w\":720.50}}"
        val message = HostMessages.document(1, 1, "a.pptx", "{}", place = 4, first = first)
        val json = JSONObject(message)
        assertEquals(4, json.getInt("place"))
        assertTrue("the slide is passed through byte for byte", message.contains(",\"first\":$first,"))
        val plain = JSONObject(HostMessages.document(1, 1, "a.pptx", "{}"))
        assertFalse("nothing is said about the first slide of a new file", plain.has("place") || plain.has("first"))
    }

    @Test
    fun aFallbackCarriesTheReport() {
        val report = HostMessages.failureReport(HostMessages.CODE_TOO_LARGE, "Too big </script>", 70_000_000)
        val json = JSONObject(HostMessages.fallback(2, 2, "big.pptx", report))
        assertEquals("fallback", json.getString("type"))
        assertEquals(2, json.getInt("generation"))
        val parsed = json.getJSONObject("report")
        assertFalse(parsed.getBoolean("ok"))
        assertEquals("android-too-large", parsed.getString("errorCode"))
        assertEquals("Too big </script>", parsed.getString("errorMessage"))
        assertEquals("not-a-presentation", parsed.getString("kind"))
        assertEquals(70_000_000L, parsed.getLong("sourceBytes"))
    }

    @Test
    fun theSmallMessages() {
        assertEquals("{\"type\":\"theme\",\"theme\":\"dusk\"}", HostMessages.theme("dusk"))
        assertEquals("{\"type\":\"empty\",\"recent\":[]}", HostMessages.empty())
        assertEquals("{\"type\":\"presenting\",\"on\":true}", HostMessages.presenting(true))
        val status = JSONObject(HostMessages.status("a\nb", "warning"))
        assertEquals("a\nb", status.getString("message"))
        assertEquals("warning", status.getString("tone"))
    }

    @Test
    fun theAppsCodesAreNotTheCoresCodes() {
        for (code in listOf(HostMessages.CODE_TOO_LARGE, HostMessages.CODE_OUT_OF_MEMORY, HostMessages.CODE_READ_FAILED)) {
            assertTrue(code, code.startsWith("android-"))
        }
    }
}
