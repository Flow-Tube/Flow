package io.github.aedev.flow.data.video.downloader.work

import io.github.aedev.flow.data.video.downloader.request.DownloadSubtitle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A joined, tagged and checked file waiting in staging to be copied into its folder. Its parts are
 * gone by then, so a copy that fails is retried from this file alone rather than downloaded again.
 */
@Serializable
internal data class ReadyOutput(
    val extension: String,
    val quality: String,
    val swappedTrack: String? = null,
    val savedQuality: String? = null,
    val wantedQuality: String? = null,
    val loudnessGainDb: Float? = null,
    val subtitlesChecked: Boolean = false,
    val embeddedSubtitle: DownloadSubtitle? = null,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun read(file: File): ReadyOutput? = runCatching { json.decodeFromString(serializer(), file.readText()) }.getOrNull()

        fun temporaryFile(file: File) = File("${file.path}.tmp")

        fun write(
            file: File,
            ready: ReadyOutput,
        ) {
            val temporary = temporaryFile(file)
            try {
                FileOutputStream(temporary).use { output ->
                    output.write(json.encodeToString(serializer(), ready).toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
        }
    }
}
