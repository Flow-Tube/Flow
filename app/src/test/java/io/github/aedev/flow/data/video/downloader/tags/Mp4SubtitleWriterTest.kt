package io.github.aedev.flow.data.video.downloader.tags

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.SeekableMuxerOutput
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.video.downloader.subtitle.DownloadCaptionCue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
class Mp4SubtitleWriterTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `adding timed text keeps the original media bytes and front index`() {
        val file = folder.newFile("download.mp4")
        muxAudio(file)
        val original = file.readBytes()
        val originalMedia = Mp4Boxes.children(original, 0, original.size).first { it.type == "mdat" }

        Mp4SubtitleWriter().write(file, "en-US", listOf(DownloadCaptionCue(200_000L, 800_000L, "Hello العربية")))

        val output = file.readBytes()
        val boxes = Mp4Boxes.children(output, 0, output.size)
        val moov = boxes.single { it.type == "moov" }
        val media = boxes.first { it.type == "mdat" }
        val tracks = Mp4Boxes.children(output, moov.payloadStart.toInt(), moov.end.toInt()).filter { it.type == "trak" }
        assertThat(tracks).hasSize(2)
        assertThat(Mp4Boxes.slice(output, tracks.last()).toString(Charsets.ISO_8859_1)).contains("tx3g")
        assertThat(Mp4Boxes.slice(output, tracks.last()).toString(Charsets.ISO_8859_1)).contains("co64")
        assertThat(moov.start).isLessThan(media.start)
        assertThat(media).isEqualTo(originalMedia)
        assertThat(Mp4Boxes.slice(output, media)).isEqualTo(Mp4Boxes.slice(original, originalMedia))
        val subtitleData = Mp4Boxes.childPayload(output, boxes.last { it.type == "mdat" })
        assertThat(subtitleData.toString(Charsets.UTF_8)).contains("Hello العربية")
        assertThat(subtitleData.takeLast(2)).containsExactly(0.toByte(), 0.toByte())
    }

    private fun muxAudio(file: File) {
        file.outputStream().use { stream ->
            val muxer = Mp4Muxer.Builder(SeekableMuxerOutput.of(stream)).setAttemptStreamableOutputEnabled(true).build()
            val audio =
                muxer.addTrack(
                    Format
                        .Builder()
                        .setSampleMimeType(MimeTypes.AUDIO_AAC)
                        .setSampleRate(44_100)
                        .setChannelCount(2)
                        .setInitializationData(listOf(byteArrayOf(0x12, 0x10)))
                        .build(),
                )
            repeat(50) { index ->
                val sample = ByteArray(32) { (it + index).toByte() }
                muxer.writeSampleData(audio, ByteBuffer.wrap(sample), BufferInfo(index * 23_220L, sample.size, C.BUFFER_FLAG_KEY_FRAME))
            }
            muxer.close()
        }
    }
}
