package io.github.abooodbah.leanslides

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A presentation reopens on the slide it was left on (docs/SPEC.md, section
 * 9). The rules themselves are the desktop's and are checked by
 * native-tests/desktop/PlacesTests.cpp; these tests check the app around them.
 */
@RunWith(AndroidJUnit4::class)
class PlacesTest {
    private val file get() = File(Reader.context.noBackupFilesDir, "places.txt")

    @Before
    fun startWithNoPlaces() {
        Reader.assumeReader()
        forget()
    }

    @After
    fun leaveNoPlaces() = forget()

    private fun forget() {
        file.deleteRecursively()
        Places.dropMemory()
    }

    private fun next(scenario: ActivityScenario<MainActivity>, counter: String) {
        Reader.js(scenario, "document.getElementById('androidNext').click()")
        Reader.waitFor(scenario, "document.getElementById('slideCounter').textContent === '$counter'")
        // The page tells the app once the slide is drawn.
        val slide = counter.split(' ')[1].toInt() - 1
        Reader.waitFor(scenario, "document.querySelector('#stage [data-rendered-slide=\"$slide\"]')")
        SystemClock.sleep(200)
    }

    private fun leaveOnSlideThree(name: String = Reader.GARDEN) {
        Reader.open(name).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("Slide 1 of 5", Reader.text(scenario, "#slideCounter"))
            next(scenario, "Slide 2 of 5")
            next(scenario, "Slide 3 of 5")
        }
        Places.dropMemory() // as a new process
    }

    private fun opensOn(expected: String, name: String = Reader.GARDEN) {
        Reader.open(name).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals(expected, Reader.text(scenario, "#slideCounter"))
        }
        Places.dropMemory()
    }

    @Test
    fun aPresentationReopensOnTheSlideItWasLeftOn() {
        leaveOnSlideThree()
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("Slide 3 of 5", Reader.text(scenario, "#slideCounter"))
            assertEquals("2", Reader.js(scenario, "document.querySelector('#stage [data-rendered-slide]').dataset.renderedSlide"))
            assertFalse(
                "slide 1 is not asked for, so it was not drawn first",
                Reader.activity(scenario).deckRequests.any { it.endsWith("/slide/0.json") },
            )
        }
    }

    @Test
    fun theFileHoldsHashesAndNumbersOnly() {
        leaveOnSlideThree()
        val lines = file.readText()
        assertTrue(lines, Regex("[0-9a-f]{16}\t[0-9a-f]{16}\t2\t[0-9]+\n").matches(lines))
        assertEquals("nothing half-written is left", listOf("places.txt"), file.parentFile!!.list()!!.filter { it.startsWith("places") })
    }

    @Test
    fun aPresentationThatNeverLeftItsFirstSlideIsNotRecorded() {
        opensOn("Slide 1 of 5")
        assertFalse(file.exists())
    }

    @Test
    fun aPlaceIsWrittenWhileTheAppIsStillOnScreen() {
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            next(scenario, "Slide 2 of 5")
            val deadline = SystemClock.uptimeMillis() + 5_000
            while (!file.exists() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
            assertTrue("written without a pause, for an app that is ended by force", file.exists())
        }
    }

    @Test
    fun theSameFileUnderAnotherNameAndAddressKeepsItsPlace() {
        leaveOnSlideThree()
        opensOn("Slide 3 of 5", "${Reader.GARDEN}-renamed")
    }

    @Test
    fun anEditedFileOpensOnTheSameSlideNumber() {
        leaveOnSlideThree()
        opensOn("Slide 3 of 5", "${Reader.GARDEN}-edited")
    }

    @Test
    fun anotherFileStartsAtItsFirstSlide() {
        leaveOnSlideThree()
        opensOn("Slide 1 of 3", Reader.SMOKE)
    }

    @Test
    fun aPlacePastTheEndOpensTheLastSlide() {
        leaveOnSlideThree()
        file.writeText(file.readText().replace("\t2\t", "\t900\t"))
        opensOn("Slide 5 of 5")
    }

    @Test
    fun aDamagedOrUnusableFileNeverStopsAPresentation() {
        file.writeBytes(ByteArray(5000) { (it * 7).toByte() })
        opensOn("Slide 1 of 5")
        file.deleteRecursively()
        // A folder in the file's place: it can be neither read nor written.
        File(file, "full").mkdirs()
        Places.dropMemory()
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            next(scenario, "Slide 2 of 5")
        }
    }

    @Test
    fun theSettingsForgetAllPlaces() {
        leaveOnSlideThree()
        Reader.open(Reader.GARDEN).use { scenario ->
            Reader.waitForDeck(scenario)
            Reader.js(scenario, "document.getElementById('settingsButton').click()")
            Reader.waitFor(scenario, "!document.getElementById('settingsPanel').hidden")
            assertTrue(Page.shown(scenario, "#clearPlaces"))
            Reader.js(scenario, "document.getElementById('clearPlaces').click()")
            Reader.waitFor(scenario, "!document.getElementById('statusToast').hidden")
            assertEquals("LeanSlides forgot all reading positions.", Reader.text(scenario, "#statusToast"))
            assertFalse(file.exists())
        }
        assertFalse("leaving does not write the place again", file.exists())
        opensOn("Slide 1 of 5")
    }

    @Test
    fun theSettingsSpeakOfAPhoneNotAComputer() {
        val expected = mapOf("en" to "on this phone only", "zh-CN" to "只保存在这部手机上", "ja" to "このスマートフォンだけ")
        Reader.open(Reader.SMOKE).use { scenario ->
            Reader.waitForDeck(scenario)
            for ((language, words) in expected) {
                if (language != "en") Page.setLanguage(scenario, language)
                val note = Reader.text(scenario, "#settingsPlacesNote").orEmpty()
                assertTrue("$language: $note", note.contains(words))
            }
            Reader.js(scenario, "document.querySelector('input[name=settings-language][value=auto]').click()")
            Reader.waitFor(scenario, "document.documentElement.lang === 'en'")
        }
    }
}
