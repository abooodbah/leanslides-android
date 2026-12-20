package io.github.abooodbah.leanslides

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks the text of every file in the repository. The app was made from
 * another Lean app's skeleton, so a name left over from it must fail here.
 * Unit tests run in app/, so the repository is the parent folder.
 */
class RepositoryTextTest {
    private val root = File("..").canonicalFile

    private val textFiles: List<File> by lazy {
        val skipped = setOf(".git", ".gradle", "build", ".cxx", ".idea", "node_modules")
        root.walkTopDown()
            .onEnter { it.name !in skipped }
            .filter { it.isFile && it.extension.lowercase() !in BINARY }
            .toList()
    }

    private fun relative(file: File) = file.relativeTo(root).invariantSeparatorsPath

    // The skeleton's name, assembled so this file does not hold it.
    private val skeletonName = Regex("lean" + "doc", RegexOption.IGNORE_CASE)

    /**
     * Files that may name the skeleton app: the record of where files came
     * from, the plan, and the scripts, pages and release notes that measure
     * this app against it. Nothing under app/ may name it.
     */
    private val mayNameSkeleton = setOf(
        "docs/ORIGIN.md",
        "docs/SPEC.md",
        "PROGRESS.md",
        "README.md",
        "CHANGELOG.md",
        "docs/releases/v0.1.0.md",
        "docs/releases/v0.2.0.md",
        "scripts/measure.sh",
        "scripts/build-comparison.sh",
        ".github/workflows/ci.yml",
    )

    /** Desktop files copied unchanged, listed with their sums in third_party/. */
    private val copiedFromDesktop: Set<String> by lazy {
        File(root, "third_party/desktop-files.sha256").takeIf { it.isFile }?.readLines().orEmpty()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.substringAfter("  ") }
            .toSet()
    }

    @Test
    fun nothingStillCarriesTheSkeletonsName() {
        val found = textFiles
            .filter { relative(it) !in mayNameSkeleton && relative(it) !in copiedFromDesktop }
            .filter { skeletonName.containsMatchIn(it.readText()) || skeletonName.containsMatchIn(relative(it)) }
            .map(::relative)
        assertEquals(emptyList<String>(), found)
    }

    /**
     * The notes beside miniz and pugixml say which library they are built
     * into. They are this app's own files, not desktop copies, so a core
     * update must neither replace nor delete them.
     */
    @Test
    fun theVendorNotesNameThisAppsLibrary() {
        val cmake = File(root, "app/src/main/cpp/CMakeLists.txt").readText()
        val library = Regex("""add_library\((\w+) SHARED""").find(cmake)!!.groupValues[1]
        assertEquals("leanslides", library)
        val notes = listOf("miniz", "pugixml").map { "app/src/main/cpp/third_party/$it/README.md" }
        for (path in notes) {
            val text = File(root, path).readText()
            assertTrue("$path names the `$library` library", text.contains("into `$library`"))
            assertFalse("$path is this app's own file", path in copiedFromDesktop)
        }
        val update = File(root, "scripts/update-core.sh").readText()
        assertFalse("update-core.sh copies a vendor README", Regex("""third_party/\w+/README\.md:""").containsMatchIn(update))
        assertFalse("update-core.sh deletes the vendor READMEs", Regex("""rm -rf[^\n]*cpp/third_party""").containsMatchIn(update))
    }

    @Test
    fun nothingCreditsAToolAsAuthor() {
        // Assembled from parts, so this file does not match itself.
        val patterns = listOf(
            "Co-" + "Authored-By",
            "Claude" + "-Session",
            "claude" + "\\.ai",
            "claude" + "\\.com",
            "anth" + "ropic",
            "Generated (with|by) " + "Cl" + "aude",
        ).map { Regex(it, RegexOption.IGNORE_CASE) }
        val found = textFiles
            .filter { file -> patterns.any { it.containsMatchIn(file.readText()) } }
            .map(::relative)
        assertEquals(emptyList<String>(), found)
    }

    companion object {
        val BINARY = setOf(
            "png", "jpg", "jpeg", "gif", "bmp", "webp", "ico", "jar", "woff2", "woff", "ttf",
            "pptx", "pptm", "ppsx", "ppsm", "potx", "potm", "ppt", "odp", "docx", "zip", "bin",
            "apk", "aab", "so", "keystore", "jks",
        )
    }
}
