package io.github.aedev.flow.data.shorts.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream

class ShortsReelLogFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "neuro/shorts_log.jsonl") }

    private fun view(id: String) = ShortsReelLine(at = 1L, event = ShortsReelEvent.VIEW, id = id, lane = "RELATED", loops = 0)

    private fun export(log: ShortsReelLogFile): List<String> {
        val out = ByteArrayOutputStream()
        assertTrue(log.export(out))
        return GZIPInputStream(ByteArrayInputStream(out.toByteArray())).bufferedReader().readLines()
    }

    @Test
    fun `each reel is one line, exported in order`() {
        val log = ShortsReelLogFile(file)
        log.append(view("a"))
        log.append(view("b"))

        val lines = export(log)

        assertEquals(2, lines.size)
        assertEquals("""{"at":1,"event":"VIEW","id":"a","lane":"RELATED","loops":0}""", lines.first())
    }

    @Test
    fun `an empty log exports nothing`() {
        val log = ShortsReelLogFile(file)

        assertTrue(log.isEmpty())
        assertFalse(log.export(ByteArrayOutputStream()))
    }

    @Test
    fun `a full log drops its older half and keeps the newest line`() {
        val log = ShortsReelLogFile(file, maxBytes = 1_000L)
        repeat(100) { log.append(view("reel$it")) }

        val lines = export(log)

        assertTrue(file.length() < 1_200L)
        assertTrue(lines.last().contains("reel99"))
        assertFalse(lines.any { it.contains("\"reel0\"") })
    }

    @Test
    fun `clearing removes the file`() {
        val log = ShortsReelLogFile(file)
        log.append(view("a"))

        log.clear()

        assertFalse(file.exists())
        assertTrue(log.isEmpty())
    }
}
