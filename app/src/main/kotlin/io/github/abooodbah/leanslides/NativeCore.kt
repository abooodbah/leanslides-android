package io.github.abooodbah.leanslides

/**
 * The native methods of libleanslides.so (app/src/main/cpp/jni). JSON and
 * strings cross as UTF-8 bytes. Only [Deck] calls these.
 */
internal object NativeCore {
    init {
        System.loadLibrary("leanslides")
    }

    /** Returns a handle, or 0. `report[0]` gets the index JSON or the failure report. */
    @JvmStatic external fun open(bytes: ByteArray, report: Array<ByteArray?>): Long

    @JvmStatic external fun slideCount(handle: Long): Int

    /** Returns the slide JSON, or null with `error[0]` set to the core's code. */
    @JvmStatic external fun slide(handle: Long, index: Int, error: Array<ByteArray?>): ByteArray?

    @JvmStatic external fun details(handle: Long): ByteArray?

    /** Returns the picture's bytes with `type[0]` set, or null when the core refuses. */
    @JvmStatic external fun media(handle: Long, id: ByteArray, type: Array<ByteArray?>): ByteArray?

    /** Answers a deck address for the deck shown as [tab]/[generation]; null is 404. */
    @JvmStatic external fun serve(handle: Long, url: ByteArray, tab: Int, generation: Int, type: Array<ByteArray?>): ByteArray?

    /** What the deck is known by when it is opened again; [name] is the file's name. */
    @JvmStatic external fun placeKeys(handle: Long, name: ByteArray): ByteArray?

    /** The slide [text] (places.txt) has for [keys], or -1. */
    @JvmStatic external fun placeGet(text: ByteArray, keys: ByteArray): Int

    /** [text] with [slide] for [keys], or null when nothing changes. */
    @JvmStatic external fun placeSet(text: ByteArray, keys: ByteArray, slide: Int, seconds: Long): ByteArray?

    /** The slide the deck opens on with its model, for the "document" message; null when it cannot be sent along. */
    @JvmStatic external fun firstSlide(handle: Long, place: Int): ByteArray?

    @JvmStatic external fun close(handle: Long)

    @JvmStatic external fun normalizeLink(href: ByteArray): ByteArray?
}
