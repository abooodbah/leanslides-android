package io.github.abooodbah.leanslides

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The file size limit, the WebView version check, languages and theme colours. */
class SmallRulesTest {
    @Test
    fun aFileAtTheLimitIsRead() {
        val bytes = ByteArray(1000) { it.toByte() }
        assertArrayEquals(bytes, PresentationReader.readLimited(ByteArrayInputStream(bytes), limit = 1000))
        assertArrayEquals(bytes, PresentationReader.readLimited(ByteArrayInputStream(bytes), limit = 1000, sizeHint = 1000))
        assertEquals(64L * 1024 * 1024, PresentationReader.MAX_BYTES)
    }

    @Test(expected = PresentationReader.TooLargeException::class)
    fun oneByteMoreIsRefused() {
        PresentationReader.readLimited(ByteArrayInputStream(ByteArray(1001)), limit = 1000)
    }

    @Test(expected = PresentationReader.TooLargeException::class)
    fun aDeclaredSizeOverTheLimitIsRefusedBeforeReading() {
        PresentationReader.readLimited(object : InputStream() {
            override fun read(): Int = throw AssertionError("read")
        }, limit = 1000, sizeHint = 1001)
    }

    @Test
    fun anEndlessStreamStopsJustPastTheLimit() {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                served += len
                return len
            }
        }
        try {
            PresentationReader.readLimited(endless, limit = 1_000_000)
            throw AssertionError("an endless stream was accepted")
        } catch (expected: PresentationReader.TooLargeException) {
        }
        assertTrue("read $served bytes", served <= 1_000_000 + 64 * 1024)
    }

    @Test
    fun webViewVersions() {
        assertEquals(124, WebViewSupport.majorVersion("124.0.6367.82"))
        assertEquals(69, WebViewSupport.majorVersion("69.0.3497.100"))
        assertNull(WebViewSupport.majorVersion(null))
        assertNull(WebViewSupport.majorVersion("beta"))
        assertTrue(WebViewSupport.isSupported("88.0.4324.93"))
        assertFalse(WebViewSupport.isSupported("87.0.4280.141"))
        assertFalse(WebViewSupport.isSupported(null))
    }

    @Test
    fun languages() {
        assertEquals("auto", InterfaceLanguage.settingName(null))
        assertEquals("auto", InterfaceLanguage.settingName("fr"))
        assertEquals("ja", InterfaceLanguage.settingName("ja"))
        assertEquals("zh-CN", InterfaceLanguage.resolve("auto", "zh-CN"))
        assertEquals("en", InterfaceLanguage.resolve("auto", "fr"))
        assertEquals("ja", InterfaceLanguage.resolve("ja", "zh-CN"))
        assertEquals("en", InterfaceLanguage.resolve("en", "ja"))
        assertEquals("ru", InterfaceLanguage.settingName("ru"))
        assertEquals("ru", InterfaceLanguage.resolve("auto", "ru"))
    }

    @Test
    fun themeSurfacesMatchTheReader() {
        assertEquals(0xFFFFFFFF.toInt(), Themes.colors("light", true).surface)
        assertEquals(0xFF1A1917.toInt(), Themes.colors("dark", false).surface)
        assertEquals(0xFF25282C.toInt(), Themes.colors("dim", false).surface)
        assertEquals(0xFF29241E.toInt(), Themes.colors("dusk", false).surface)
        assertTrue(Themes.colors("system", true).dark)
        assertFalse(Themes.colors("system", false).dark)
        val css = java.io.File("src/main/assets/reader/reader.css").readText().lowercase()
        for (color in listOf("--neutral-0: #ffffff", "--neutral-900: #1a1917", "--surface: #25282c", "--surface: #29241e")) {
            assertTrue(color, css.contains(color))
        }
    }
}
