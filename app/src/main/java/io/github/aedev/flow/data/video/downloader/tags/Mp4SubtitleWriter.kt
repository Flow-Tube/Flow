package io.github.aedev.flow.data.video.downloader.tags

import io.github.aedev.flow.data.video.downloader.subtitle.DownloadCaptionCue
import org.mp4parser.Box
import org.mp4parser.boxes.iso14496.part12.ChunkOffset64BitBox
import org.mp4parser.boxes.iso14496.part12.MovieBox
import org.mp4parser.boxes.iso14496.part12.MovieHeaderBox
import org.mp4parser.boxes.iso14496.part12.TrackBox
import org.mp4parser.muxer.Movie
import org.mp4parser.muxer.builder.DefaultMp4Builder
import org.mp4parser.muxer.tracks.TextTrackImpl
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.util.Locale
import java.util.MissingResourceException
import javax.inject.Inject

class Mp4SubtitleWriter
    @Inject
    constructor() {
        internal fun write(
            file: File,
            languageTag: String,
            cues: List<DownloadCaptionCue>,
        ) {
            Mp4MoovFile.rewrite(file) { moov, headerSize, mediaOffset ->
                val children = Mp4Boxes.children(moov, headerSize, moov.size)
                val header = children.singleOrNull { it.type == "mvhd" } ?: throw IOException("No movie header")
                run {
                    val movieHeader = MovieHeaderBox().apply { _parseDetails(ByteBuffer.wrap(Mp4Boxes.childPayload(moov, header))) }
                    val durationMs = movieHeader.duration * 1_000L / movieHeader.timescale
                    val track = timedText(languageTag, cues, durationMs)
                    track.trackMetaData.trackId = movieHeader.nextTrackId
                    val (trackBox, mediaBox) = buildTrack(track, movieHeader.timescale, mediaOffset)
                    movieHeader.nextTrackId++
                    val updated = ByteArrayOutputStream(moov.size + trackBox.size.toInt())
                    for (child in children) {
                        if (child == header) {
                            movieHeader.getBox(Channels.newChannel(updated))
                        } else {
                            updated.write(moov, child.start.toInt(), child.size.toInt())
                        }
                    }
                    trackBox.getBox(Channels.newChannel(updated))
                    Mp4MoovFile.Update(IlstAtoms.box(IlstAtoms.type("moov"), updated.toByteArray()), mediaBox.bytes())
                }
            }
        }

        private fun timedText(
            languageTag: String,
            cues: List<DownloadCaptionCue>,
            durationMs: Long,
        ): TextTrackImpl {
            val track = TimedTextTrack()
            var previousEndMs = 0L
            for (cue in cues) {
                val startMs = (cue.startUs / MICROS_PER_MILLISECOND).coerceAtLeast(previousEndMs)
                val endMs = (cue.endUs / MICROS_PER_MILLISECOND).coerceAtMost(durationMs)
                if (endMs <= startMs) continue
                if (cue.text.toByteArray().size > MAX_SAMPLE_TEXT_BYTES) throw IOException("Timed text sample is too large")
                track.subs += TextTrackImpl.Line(startMs, endMs, cue.text)
                previousEndMs = endMs
            }
            if (track.subs.isEmpty()) throw IOException("No timed text samples")
            // Media3's TX3G parser holds each cue until the next sample replaces it.
            if (previousEndMs < durationMs) track.subs += TextTrackImpl.Line(previousEndMs, durationMs, "")
            track.trackMetaData.language = mp4Language(languageTag)
            return track
        }

        private fun buildTrack(
            track: TextTrackImpl,
            movieTimescale: Long,
            mediaOffset: Long,
        ): Pair<TrackBox, Box> {
            val movie = Movie().apply { addTrack(track) }
            val file = DefaultMp4Builder().apply { setFragmenter { longArrayOf(1L) } }.build(movie)
            val trackBox =
                file
                    .getBoxes(MovieBox::class.java)
                    .single()
                    .getBoxes(TrackBox::class.java)
                    .single()
            val media = file.boxes.single { it.type == "mdat" }
            val mediaStart = file.boxes.takeWhile { it !== media }.sumOf { it.size }
            val samples = trackBox.sampleTableBox
            val offsets = samples.chunkOffsetBox
            val wideOffsets =
                ChunkOffset64BitBox().apply {
                    chunkOffsets = offsets.chunkOffsets.map { it - mediaStart + mediaOffset }.toLongArray()
                }
            samples.boxes = samples.boxes.map { if (it === offsets) wideOffsets else it }
            trackBox.trackHeaderBox.duration = track.duration * movieTimescale / track.trackMetaData.timescale
            return trackBox to media
        }

        private fun Box.bytes(): ByteArray = ByteArrayOutputStream(size.toInt()).also { getBox(Channels.newChannel(it)) }.toByteArray()

        private fun mp4Language(tag: String): String =
            try {
                Locale.forLanguageTag(tag).getISO3Language().takeIf { it.length == 3 && it.all { c -> c in 'a'..'z' } } ?: "und"
            } catch (_: MissingResourceException) {
                "und"
            }

        private class TimedTextTrack : TextTrackImpl() {
            private val durations by lazy { super.getSampleDurations() }

            override fun getSampleDurations(): LongArray = durations
        }

        private companion object {
            const val MICROS_PER_MILLISECOND = 1_000L
            const val MAX_SAMPLE_TEXT_BYTES = 65_535
        }
    }
