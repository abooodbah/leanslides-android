package io.github.abooodbah.leanslides

import java.io.Closeable
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * One open presentation in the desktop core. Calls may come from several
 * threads (the WebView asks for slides and pictures in parallel); the core
 * locks itself, and the lock here only keeps [close] from freeing the deck
 * while a call is inside it. A call after [close] throws IllegalStateException.
 */
class Deck private constructor(private var handle: Long) : Closeable {
    private val lock = ReentrantReadWriteLock()

    /** What [open] gives: [report] is the index JSON, or the failure report when [deck] is null. */
    class Opened(val deck: Deck?, val report: ByteArray)

    class Slide(val json: ByteArray?, val errorCode: String?)

    class Picture(val bytes: ByteArray, val contentType: String)

    /** A deck address answered: status 200 with [body] of [contentType]. */
    class Served(val body: ByteArray, val contentType: String)

    val slideCount: Int get() = withHandle { NativeCore.slideCount(it) }

    fun slide(index: Int): Slide = withHandle {
        val error = arrayOfNulls<ByteArray>(1)
        val json = NativeCore.slide(it, index, error)
        if (json != null) Slide(json, null) else Slide(null, error[0]?.toString(Charsets.UTF_8) ?: "read-failed")
    }

    internal fun placeKeys(name: String): Places.Keys? = withHandle { handle ->
        NativeCore.placeKeys(handle, name.toByteArray(Charsets.UTF_8))?.let(Places::Keys)
    }

    /** The slide to open on with its model, as the page takes it in the document message. */
    fun firstSlide(place: Int): String? = withHandle { NativeCore.firstSlide(it, place)?.toString(Charsets.UTF_8) }

    fun details(): ByteArray? = withHandle { NativeCore.details(it) }

    fun media(id: String): Picture? = media(id.toByteArray(Charsets.UTF_8))

    /** The id as the slide JSON names it, in UTF-8. */
    fun media(id: ByteArray): Picture? = withHandle {
        val type = arrayOfNulls<ByteArray>(1)
        val bytes = NativeCore.media(it, id, type)
        val contentType = type[0]
        if (bytes == null || contentType == null) null else Picture(bytes, contentType.toString(Charsets.UTF_8))
    }

    /**
     * The answer to a deck address of the reader page, as the desktop host
     * gives it, or null for 404 (see LeanSlidesJni.cpp, Serve).
     */
    fun serve(url: String, tab: Int, generation: Int): Served? = withHandle {
        val type = arrayOfNulls<ByteArray>(1)
        val body = NativeCore.serve(it, url.toByteArray(Charsets.UTF_8), tab, generation, type)
        val contentType = type[0]
        if (body == null || contentType == null) null else Served(body, contentType.toString(Charsets.UTF_8))
    }

    override fun close() {
        lock.write {
            if (handle != 0L) {
                NativeCore.close(handle)
                handle = 0L
            }
        }
    }

    private inline fun <T> withHandle(block: (Long) -> T): T = lock.read {
        check(handle != 0L) { "the deck is closed" }
        block(handle)
    }

    companion object {
        fun open(bytes: ByteArray): Opened {
            val report = arrayOfNulls<ByteArray>(1)
            val handle = NativeCore.open(bytes, report)
            return Opened(if (handle != 0L) Deck(handle) else null, report[0] ?: ByteArray(0))
        }

        /** The desktop's rule for links a slide may open; null when it must not open. */
        fun normalizeLink(href: String): String? =
            NativeCore.normalizeLink(href.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)
    }
}
