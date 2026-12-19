package io.github.abooodbah.leanslides

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Google Play text in store/ and fastlane/, the README and the site:
 * Play's length limits, the copies kept equal, the writing rules, and the
 * claims that must match what the app does. Unit tests run in app/, so the
 * repository is the parent folder.
 */
class StoreTextTest {
    private val root = File("..").canonicalFile
    private fun text(path: String): String {
        val file = File(root, path)
        assertTrue("$path is missing", file.isFile)
        return file.readText()
    }

    private val fastlane = "fastlane/metadata/android/en-US"

    @Test
    fun theListingFitsGooglePlaysLimits() {
        val title = text("$fastlane/title.txt").trim()
        assertTrue("title is ${title.length} characters", title.length in 1..30)
        val short = text("store/short-description.txt").trim()
        assertTrue("short description is ${short.length} characters", short.length in 1..80)
        assertTrue("short description is one line", '\n' !in short)
        val full = text("store/full-description.txt").trim()
        assertTrue("full description is ${full.length} characters", full.length in 1..4000)
        val changelog = text("$fastlane/changelogs/1.txt").trim()
        assertTrue("changelog for version code 1 is ${changelog.length} characters", changelog.length in 1..500)
    }

    @Test
    fun fastlaneHoldsTheSameTextAndGraphicsAsStore() {
        assertEquals(text("store/short-description.txt"), text("$fastlane/short_description.txt"))
        assertEquals(text("store/full-description.txt"), text("$fastlane/full_description.txt"))
        assertEquals("LeanSlides", text("$fastlane/title.txt").trim())
        val pairs = mapOf(
            "store/icon-512.png" to "$fastlane/images/icon.png",
            "store/feature-graphic.png" to "$fastlane/images/featureGraphic.png",
            "store/screenshots/light.png" to "$fastlane/images/phoneScreenshots/1.png",
            "store/screenshots/dark.png" to "$fastlane/images/phoneScreenshots/2.png",
            "store/screenshots/rtl.png" to "$fastlane/images/phoneScreenshots/3.png",
        )
        for ((store, copy) in pairs) {
            val a = File(root, store)
            val b = File(root, copy)
            assertTrue("$store is missing", a.isFile)
            assertTrue("$copy is missing", b.isFile)
            assertTrue("$copy differs from $store", a.readBytes().contentEquals(b.readBytes()))
        }
    }

    @Test
    fun theChangelogIsForTheVersionCodeTheAppHas() {
        val gradle = text("app/build.gradle.kts")
        val code = Regex("""versionCode = (\d+)""").find(gradle)!!.groupValues[1]
        assertTrue(File(root, "$fastlane/changelogs/$code.txt").isFile)
    }

    @Test
    fun theDescriptionNamesEveryKindOfFileTheAppOpens() {
        val full = text("store/full-description.txt")
        for (extension in listOf(".pptx", ".ppsx", ".potx", ".pptm", ".ppsm", ".potm")) {
            assertTrue("full description does not name $extension", extension in full)
        }
    }

    @Test
    fun thePrivacyClaimsMatchTheApp() {
        val manifest = text("app/src/main/AndroidManifest.xml")
        assertTrue("uses-permission" !in manifest)
        for (path in listOf("store/full-description.txt", "store/data-safety.md")) {
            val body = text(path).replace(Regex("\\s+"), " ")
            assertTrue("$path must say there is no internet permission", Regex("no internet permission", RegexOption.IGNORE_CASE) in body)
            assertTrue("$path must say macros never run", Regex("never runs? macros|macros are never run", RegexOption.IGNORE_CASE) in body)
        }
        val safety = text("store/data-safety.md")
        assertTrue(Regex("""\| Does your app collect or share any of the required user data types\? \| No \|""") in safety)
        val rating = text("store/content-rating.md")
        assertTrue(Regex("""\| Can users interact or exchange content with each other\? \| No \|""") in rating)
    }

    @Test
    fun theClosedTestPlanCoversGooglesRule() {
        val plan = text("store/closed-test.md").replace(Regex("\\s+"), " ")
        assertTrue("12 testers" in plan)
        assertTrue("14 days" in plan)
        assertTrue(".pptm" in plan)
    }

    @Test
    fun theReadmeGivesMeasuredNumbersWithTheirRuns() {
        val readme = text("README.md")
        assertTrue("README needs a link to the CI run the numbers come from",
            Regex("""https://github\.com/abooodbah/leanslides-android/actions/runs/\d+""") in readme)
        assertTrue("README must say the numbers come from an emulator", Regex("emulator", RegexOption.IGNORE_CASE) in readme)
        assertTrue("README must compare with the skeleton app at 0.4.0", Regex("Lean" + "Doc Android 0\\.4\\.0") in readme)
    }

    @Test
    fun theReadmeOffersTheReleaseAndTheClosedTest() {
        // Merged only once v0.1.0 exists on GitHub.
        val readme = text("README.md")
        assertTrue("https://github.com/abooodbah/leanslides-android/releases" in readme)
        assertTrue("https://play.google.com/apps/testing/io.github.abooodbah.leanslides" in readme)
        assertTrue("gh attestation verify" in readme)
    }

    @Test
    fun storeTextFollowsTheWritingRules() {
        // Assembled from parts, so this file does not contain what it bans.
        val banned = listOf(
            "blazing" + " fast", "ultra" + "-lightweight", "light" + "ning fast", "best" + "-in-class",
            "revolu" + "tionary", "seam" + "less", "power" + "ful", "completely" + " secure", "lorem" + " ipsum",
        )
        val files = listOf("README.md") +
            File(root, "store").walkTopDown().filter { it.isFile && it.extension in setOf("md", "txt") }
                .map { it.relativeTo(root).invariantSeparatorsPath } +
            File(root, fastlane).walkTopDown().filter { it.isFile && it.extension == "txt" }
                .map { it.relativeTo(root).invariantSeparatorsPath }
        val problems = mutableListOf<String>()
        for (path in files) {
            val body = text(path)
            if ('\u2014' in body) problems += "$path has an em dash"
            for (phrase in banned) if (body.contains(phrase, ignoreCase = true)) problems += "$path says \"$phrase\""
            if (Regex("\\bsecure\\b", RegexOption.IGNORE_CASE) in body) problems += "$path says \"secure\""
        }
        assertEquals(emptyList<String>(), problems)
    }
}
