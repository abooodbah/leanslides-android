package io.github.abooodbah.leanslides

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every committed test file, opened through the app's own native library,
 * must give byte for byte what the desktop core v0.2.0 gives (golden/, made
 * by scripts/make-goldens.sh). The text is written exactly as
 * native-tests/GoldenWriter.cpp writes it.
 */
@RunWith(AndroidJUnit4::class)
class CoreOutputTest {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private fun files(folder: String): List<String> {
        val names = assets.list(folder).orEmpty()
        if (names.isEmpty()) return listOf(folder)
        return names.flatMap { files("$folder/$it") }
    }

    @Test
    fun everyCommittedFileAnswersAsTheDesktopCoreDoes() {
        val fixtures = files("fixtures").map { it.removePrefix("fixtures/") }.sorted()
        val goldens = files("golden").map { it.removePrefix("golden/").removeSuffix(".txt") }.sorted()
        assertEquals("one golden per test file", fixtures, goldens)
        assertTrue("the test APK holds the test files: $fixtures", fixtures.size >= 30)

        val different = mutableListOf<String>()
        for (name in fixtures) {
            val bytes = assets.open("fixtures/$name").use { it.readBytes() }
            val expected = assets.open("golden/$name.txt").use { it.readBytes() }
            val actual = describe(bytes)
            if (!actual.contentEquals(expected)) different += "$name: ${firstDifference(expected, actual)}"
        }
        if (different.isNotEmpty()) fail("${different.size} of ${fixtures.size} differ:\n" + different.joinToString("\n"))
    }

    private fun firstDifference(expected: ByteArray, actual: ByteArray): String {
        val a = expected.toString(Charsets.UTF_8).lines()
        val b = actual.toString(Charsets.UTF_8).lines()
        val line = (0 until maxOf(a.size, b.size)).first { a.getOrNull(it) != b.getOrNull(it) }
        return "line ${line + 1}\n  expected ${a.getOrNull(line)?.take(300)}\n  actual   ${b.getOrNull(line)?.take(300)}"
    }

    companion object {
        fun describe(bytes: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            fun write(text: String) = out.write(text.toByteArray(Charsets.UTF_8))
            val opened = Deck.open(bytes)
            write("index ")
            out.write(opened.report)
            write("\n")
            val deck = opened.deck ?: return out.toByteArray()
            deck.use {
                val media = mutableListOf<ByteArray>()
                for (index in 0 until deck.slideCount) {
                    val slide = deck.slide(index)
                    if (slide.json != null) {
                        write("slide $index ")
                        out.write(slide.json)
                        write("\n")
                        collectMedia(slide.json, media)
                    } else {
                        write("slide $index error ${slide.errorCode}\n")
                    }
                }
                write("details ")
                out.write(deck.details() ?: ByteArray(0))
                write("\n")
                for (id in media) {
                    write("media ")
                    out.write(id)
                    val picture = deck.media(id)
                    if (picture == null) {
                        write(" refused\n")
                    } else {
                        val crc = CRC32().apply { update(picture.bytes) }.value
                        write(" ${picture.contentType} ${picture.bytes.size} ${"%08x".format(crc)}\n")
                    }
                }
            }
            return out.toByteArray()
        }

        // As GoldenWriter's CollectMedia: every "media":"..." value in order,
        // escapes decoded, each id once.
        private fun collectMedia(json: ByteArray, ids: MutableList<ByteArray>) {
            val key = "\"media\":\"".toByteArray()
            var at = indexOf(json, key, 0)
            while (at >= 0) {
                val id = ByteArrayOutputStream()
                var index = at + key.size
                while (index < json.size && json[index] != '"'.code.toByte()) {
                    var character = json[index]
                    if (character == '\\'.code.toByte() && index + 1 < json.size) {
                        index += 1
                        val escape = json[index]
                        if (escape == 'u'.code.toByte() && index + 4 < json.size) {
                            character = String(json, index + 1, 4, Charsets.US_ASCII).toInt(16).toByte()
                            index += 4
                        } else {
                            character = escape
                        }
                    }
                    id.write(character.toInt())
                    index += 1
                }
                val bytes = id.toByteArray()
                if (ids.none { it.contentEquals(bytes) }) ids += bytes
                at = indexOf(json, key, at + 1)
            }
        }

        private fun indexOf(data: ByteArray, key: ByteArray, from: Int): Int {
            outer@ for (start in from..data.size - key.size) {
                for (offset in key.indices) if (data[start + offset] != key[offset]) continue@outer
                return start
            }
            return -1
        }
    }
}
