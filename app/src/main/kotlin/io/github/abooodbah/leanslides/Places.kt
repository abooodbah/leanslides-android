package io.github.abooodbah.leanslides

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException

/**
 * The slide each presentation was left on (docs/SPEC.md, section 9). The
 * rules and the text format are the desktop's (core/Places.h); this object
 * keeps the text in memory and on disk. The text holds hashes, slide numbers
 * and times, never a file name or anything from the slides.
 *
 * One for the whole process, because two of the app's windows can be open at
 * once. A file that is missing, damaged or cannot be written never stops a
 * presentation from opening; the place is then not kept.
 */
internal object Places {
    /** What a presentation is known by; see core::PlaceKeys. */
    class Keys(internal val text: ByteArray)

    private const val FILE = "places.txt"

    /** Held while the file is written or deleted. */
    private val disk = Any()

    private var text: ByteArray? = null
    private var unsaved = false

    /** Outside every backup, and gone when the app is uninstalled. */
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, FILE))

    private fun loaded(context: Context): ByteArray = text ?: run {
        val file = File(context.noBackupFilesDir, FILE)
        val read = try {
            if (file.length() > MAX_BYTES) ByteArray(0) else file(context).readFully()
        } catch (error: IOException) {
            ByteArray(0)
        }
        read.also { text = it }
    }

    /** The slide to open on, from 0. */
    @Synchronized
    fun get(context: Context, keys: Keys): Int = maxOf(0, NativeCore.placeGet(loaded(context), keys.text))

    /** Remembers the slide on screen. True when there is something to [save]. */
    @Synchronized
    fun set(context: Context, keys: Keys, slide: Int): Boolean {
        val next = NativeCore.placeSet(loaded(context), keys.text, slide, System.currentTimeMillis() / 1000) ?: return unsaved
        text = next
        unsaved = true
        return true
    }

    /**
     * Writes a new file and puts it in the old one's place. The next slide
     * does not wait for the disk: only the copy is taken under the lock.
     */
    fun save(context: Context) = synchronized(disk) {
        val bytes = synchronized(this) {
            if (!unsaved) return
            unsaved = false
            text ?: return
        }
        if (!write(context, bytes)) synchronized(this) { unsaved = true } // the next slide tries again
    }

    private fun write(context: Context, bytes: ByteArray): Boolean {
        val file = file(context)
        return try {
            val out = file.startWrite()
            try {
                out.write(bytes)
                file.finishWrite(out)
                true
            } catch (error: IOException) {
                file.failWrite(out)
                false
            }
        } catch (error: IOException) {
            false
        }
    }

    /** Forgets every place. False when the file could not be deleted. */
    fun clear(context: Context): Boolean = synchronized(disk) {
        synchronized(this) {
            text = ByteArray(0)
            unsaved = false
        }
        file(context).delete()
        !File(context.noBackupFilesDir, FILE).exists()
    }

    /** Forgets what was read into memory, so the next use reads the file again. For tests. */
    @Synchronized
    fun dropMemory() {
        text = null
        unsaved = false
    }

    /** core::kMaximumPlacesTextBytes. */
    private const val MAX_BYTES = 256 * 1024L
}
