package io.github.aedev.flow.data.shorts.log

import kotlinx.serialization.json.Json
import java.io.File
import java.io.OutputStream
import java.util.zip.GZIPOutputStream

/** The Shorts log on disk, one JSON object per line. Over [maxBytes] the older half goes. Not thread-safe. */
internal class ShortsReelLogFile(
    private val file: File,
    private val maxBytes: Long = MAX_BYTES,
) {
    fun append(line: ShortsReelLine) {
        file.parentFile?.mkdirs()
        if (file.length() > maxBytes) {
            val lines = file.readLines()
            file.writeText(lines.drop(lines.size / 2).joinToString("\n", postfix = "\n"))
        }
        file.appendText(json.encodeToString(line) + "\n")
    }

    fun isEmpty(): Boolean = file.length() == 0L

    /** Writes the log, gzipped, to [output]; false when there is none. */
    fun export(output: OutputStream): Boolean {
        if (isEmpty()) return false
        GZIPOutputStream(output).use { out -> file.inputStream().use { it.copyTo(out) } }
        return true
    }

    fun clear() {
        file.delete()
    }

    private companion object {
        const val MAX_BYTES = 2L * 1024L * 1024L
        val json = Json { explicitNulls = false }
    }
}
