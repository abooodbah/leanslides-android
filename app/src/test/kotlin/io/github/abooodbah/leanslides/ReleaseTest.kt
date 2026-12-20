package io.github.abooodbah.leanslides

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The version, its release notes and changelog entry, the workflows that
 * build the release files and the Play bundle, and the written steps for
 * tagging. Unit tests run in app/, so the repository is the parent folder.
 */
class ReleaseTest {
    private val root = File("..").canonicalFile
    private fun text(path: String): String {
        val file = File(root, path)
        assertTrue("$path is missing", file.isFile)
        return file.readText()
    }

    private val version: String by lazy {
        Regex("""versionName = "([^"]+)"""").find(text("app/build.gradle.kts"))!!.groupValues[1]
    }

    @Test
    fun theVersionIsARelease() {
        assertEquals("0.2.0", version)
        assertEquals("2", Regex("""versionCode = (\d+)""").find(text("app/build.gradle.kts"))!!.groupValues[1])
    }

    @Test
    fun theReleaseNotesStartWithWhatAPersonCanDo() {
        val notes = text("docs/releases/v$version.md")
        val title = notes.lineSequence().first()
        assertTrue(title, title.startsWith("# LeanSlides for Android $version: "))
        // The title says what the app is for, in everyday words.
        assertTrue(title, Regex("present|read", RegexOption.IGNORE_CASE) in title)
        assertTrue(title, Regex("phone", RegexOption.IGNORE_CASE) in title)
    }

    @Test
    fun theChangelogHasTheVersionWithTheSameText() {
        val changelog = text("CHANGELOG.md")
        assertTrue(Regex("""^## \[$version] - \d{4}-\d{2}-\d{2}$""", RegexOption.MULTILINE) in changelog)
        // The release notes are the changelog entry under its own title.
        val notes = text("docs/releases/v$version.md").lines().drop(1).joinToString("\n").trim()
        val entry = changelog.substringAfter("## [$version]").substringAfter("\n").substringBefore("\n## [").trim()
        assertEquals(notes, entry)
    }

    @Test
    fun theReleaseWorkflowsAreThereAndAskForATag() {
        val files = text(".github/workflows/release.yml")
        assertTrue(files.startsWith("name: Release files\n"))
        val bundle = text(".github/workflows/play-bundle.yml")
        assertTrue(bundle.startsWith("name: Play bundle\n"))
        for (workflow in listOf(files, bundle)) {
            assertTrue(Regex("""on:\s+workflow_dispatch:\s+inputs:\s+tag:""") in workflow)
            assertTrue("checks out the tag", "ref: \${{ inputs.tag }}" in workflow)
            assertTrue("removes the key", Regex("rm -f keystore.properties") in workflow)
        }
        // No key or password is ever written into the repository.
        assertTrue("secrets.RELEASE_KEYSTORE_BASE64" in files)
        assertTrue("secrets.UPLOAD_KEYSTORE_BASE64" in bundle)
    }

    @Test
    fun progressGivesTheExactTagAndReleaseCommands() {
        val progress = text("PROGRESS.md")
        assertTrue("git tag -a v$version" in progress)
        assertTrue("git push origin v$version" in progress)
        assertTrue("gh release create v$version" in progress)
        assertTrue("--notes-file docs/releases/v$version.md" in progress)
        assertTrue("release.yml" in progress && "play-bundle.yml" in progress)
    }
}
