package io.github.abooodbah.leanslides

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** The JNI layer: handles, threads, links, and files the core must refuse. */
@RunWith(AndroidJUnit4::class)
class DeckTest {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private fun fixture(name: String) = assets.open("fixtures/$name").use { it.readBytes() }

    private val smoke = "desktop/tests/hosts/fixtures/smoke.pptx"

    @Test
    fun opensADeckAndReadsItsSlides() {
        val opened = Deck.open(fixture(smoke))
        val deck = opened.deck!!
        deck.use {
            val index = JSONObject(opened.report.toString(Charsets.UTF_8))
            assertEquals(true, index.getBoolean("ok"))
            assertEquals(3, deck.slideCount)
            assertEquals(3, index.getInt("slideCount"))
            assertEquals(1, JSONObject(deck.slide(1).json!!.toString(Charsets.UTF_8)).getInt("index"))
            assertNotNull(deck.details())
            val picture = deck.media("ppt/media/image1.png")
            assertEquals("image/png", picture?.contentType)
        }
    }

    @Test
    fun aSlidePastTheEndIsRefusedWithACode() {
        Deck.open(fixture(smoke)).deck!!.use { deck ->
            for (index in listOf(3, -1, Int.MAX_VALUE)) {
                val slide = deck.slide(index)
                assertNull(slide.json)
                assertTrue("slide $index has a code", !slide.errorCode.isNullOrEmpty())
            }
            assertNull(deck.media("ppt/slides/slide1.xml"))
            assertNull(deck.media("../../etc/hosts"))
        }
    }

    @Test
    fun aFileThatIsNotAPresentationGetsTheCoresReport() {
        for ((name, code) in listOf(
            "android/kinds/text-named.pptx" to "not-a-zip",
            "android/damaged/empty.pptx" to "not-a-zip",
            "android/damaged/zip-bomb.pptx" to "compression-ratio",
            "android/damaged/doctype.pptx" to "xml-doctype",
        )) {
            val opened = Deck.open(fixture(name))
            assertNull(name, opened.deck)
            val report = JSONObject(opened.report.toString(Charsets.UTF_8))
            assertEquals(name, false, report.getBoolean("ok"))
            assertEquals(name, code, report.getString("errorCode"))
        }
    }

    @Test
    fun aClosedDeckRefusesCallsAndClosesTwiceSafely() {
        val deck = Deck.open(fixture(smoke)).deck!!
        deck.close()
        deck.close()
        try {
            deck.slide(0)
            fail("a closed deck answered")
        } catch (expected: IllegalStateException) {
        }
    }

    @Test
    fun slidesAskedFromManyThreadsAreTheSameAsOneByOne() {
        val bytes = fixture("android/features/long-300-slides.pptx")
        Deck.open(bytes).deck!!.use { deck ->
            val count = deck.slideCount
            assertEquals(300, count)
            val inOrder = (0 until count).map { deck.slide(it).json!! }
            val pool = Executors.newFixedThreadPool(6)
            try {
                val parallel = pool.invokeAll((0 until count).reversed().map { index ->
                    Callable { index to deck.slide(index).json!! }
                }).map { it.get() }.sortedBy { it.first }
                for ((index, json) in parallel) assertArrayEquals("slide $index", inOrder[index], json)
            } finally {
                pool.shutdown()
            }
        }
    }

    @Test
    fun closingWhileOtherThreadsReadNeverCrashes() {
        val bytes = fixture("android/features/long-300-slides.pptx")
        repeat(5) {
            val deck = Deck.open(bytes).deck!!
            val pool = Executors.newFixedThreadPool(4)
            val reads = (0 until 4).map { worker ->
                pool.submit {
                    try {
                        for (index in worker until 300 step 4) deck.slide(index)
                    } catch (closed: IllegalStateException) {
                    }
                }
            }
            Thread.sleep(5)
            deck.close()
            reads.forEach { it.get() }
            pool.shutdown()
        }
    }

    @Test
    fun linksFollowTheDesktopRule() {
        assertEquals("https://example.com/a", Deck.normalizeLink("HTTPS://example.com/a"))
        assertNull(Deck.normalizeLink("javascript:alert(1)"))
        assertNull(Deck.normalizeLink("file:///sdcard/a.pptx"))
        assertNull(Deck.normalizeLink("intent://scan/#Intent;scheme=zxing;end"))
        val mail = Deck.normalizeLink("mailto:a@example.com?subject=Hi&attach=/etc/hosts")
        assertEquals("mailto:a@example.com?subject=Hi", mail)
    }

    @Test
    fun damagedCopiesOfEveryFileNeverCrash() {
        // The full damaged-file run is native-tests/DamagedFiles.cpp with
        // sanitizers on CI's host; this runs a share of it through JNI on
        // the phone's own build.
        val names = listOf(
            smoke,
            "desktop/tests/hosts/fixtures/network.pptm",
            "android/features/objects.pptx",
            "android/features/arabic.pptx",
            "android/kinds/deck.pptm",
            "android/kinds/legacy.ppt",
        )
        var random = 0x2545F4914F6CDD1DL
        var opened = 0
        for (name in names) {
            val bytes = fixture(name)
            val copies = (1..24).map { bytes.copyOf(bytes.size * it / 25) } +
                (1..48).map {
                    random = random xor (random shl 13) xor (random ushr 7) xor (random shl 17)
                    bytes.copyOf().also { copy ->
                        val at = ((random ushr 1) % copy.size).toInt()
                        copy[at] = (copy[at].toInt() xor (1 + (random ushr 40).toInt() % 255)).toByte()
                    }
                }
            for (copy in copies) {
                val result = Deck.open(copy)
                assertTrue(result.report.isNotEmpty())
                result.deck?.use { deck ->
                    opened += 1
                    for (index in 0 until deck.slideCount) deck.slide(index)
                    deck.details()
                }
            }
        }
        assertTrue("some damaged copies still open: $opened", opened > 0)
    }
}
