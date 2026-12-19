package io.github.abooodbah.leanslides

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Reads a presentation into memory. The desktop core accepts 512 MiB; on a
 * phone the file and the core's parts share one app heap, so the limit here
 * is 64 MiB.
 */
object PresentationReader {
    const val MAX_BYTES = 64L * 1024 * 1024

    class TooLargeException : Exception("larger than ${MAX_BYTES / (1024 * 1024)} MB")

    /**
     * Reads all of [input]. Stops one byte past [limit] instead of reading the
     * rest, so a huge stream with no declared size costs at most the limit.
     */
    fun readLimited(input: InputStream, limit: Long = MAX_BYTES, sizeHint: Long = -1): ByteArray {
        if (sizeHint > limit) throw TooLargeException()
        val initial = if (sizeHint in 0..limit) sizeHint.toInt() else 64 * 1024
        val out = ByteArrayOutputStream(maxOf(initial, 32))
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw TooLargeException()
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
