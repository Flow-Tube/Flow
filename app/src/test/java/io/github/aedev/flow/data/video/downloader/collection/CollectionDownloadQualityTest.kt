package io.github.aedev.flow.data.video.downloader.collection

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.entity.DownloadEntity
import io.github.aedev.flow.data.local.entity.DownloadFileType
import io.github.aedev.flow.data.local.entity.DownloadItemEntity
import io.github.aedev.flow.data.local.entity.DownloadWithItems
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.video.DownloadBatchQuality
import io.github.aedev.flow.data.video.downloader.tags.DownloadKind
import org.junit.Test

class CollectionDownloadQualityTest {
    private fun member(
        id: String,
        vararg files: DownloadFileType,
        kind: DownloadKind = DownloadKind.VIDEO,
    ) = DownloadWithItems(
        download = DownloadEntity(videoId = id, title = id, uploader = "c", kind = kind),
        items =
            files.mapIndexed {
                index,
                type,
                ->
                DownloadItemEntity(videoId = id, fileType = type, fileName = "$id-$index", filePath = "/$id/$index")
            },
    )

    private fun video(
        id: String,
        isMusic: Boolean = false,
    ) = Video(
        id = id,
        title = id,
        channelName = "c",
        channelId = "UC",
        thumbnailUrl = "",
        duration = 60,
        viewCount = 0,
        uploadDate = "",
        isMusic = isMusic,
    )

    @Test
    fun `a playlist whose downloaded videos are all audio-only gets its new videos as audio`() {
        val members = listOf(member("a", DownloadFileType.AUDIO), member("b", DownloadFileType.AUDIO))

        assertThat(CollectionDownloadQuality.forAdditions(members)).isEqualTo(DownloadBatchQuality.AUDIO_ONLY)
    }

    @Test
    fun `one video file among them keeps new videos as video`() {
        val members = listOf(member("a", DownloadFileType.AUDIO), member("b", DownloadFileType.VIDEO, DownloadFileType.AUDIO))

        assertThat(CollectionDownloadQuality.forAdditions(members)).isEqualTo(DownloadBatchQuality.SAME_AS_DOWNLOADS)
    }

    @Test
    fun `songs and empty playlists say nothing about the kind`() {
        assertThat(CollectionDownloadQuality.forAdditions(emptyList())).isEqualTo(DownloadBatchQuality.SAME_AS_DOWNLOADS)
        assertThat(CollectionDownloadQuality.forAdditions(listOf(member("s", DownloadFileType.AUDIO, kind = DownloadKind.MUSIC))))
            .isEqualTo(DownloadBatchQuality.SAME_AS_DOWNLOADS)
        assertThat(
            CollectionDownloadQuality.forAdditions(
                listOf(member("s", DownloadFileType.AUDIO, kind = DownloadKind.MUSIC), member("v", DownloadFileType.VIDEO)),
            ),
        ).isEqualTo(DownloadBatchQuality.SAME_AS_DOWNLOADS)
    }

    @Test
    fun `the sheet opens on the last choice, or on the playlist's own kind for its new videos`() {
        assertThat(
            CollectionDownloadQuality.preselect(DownloadBatchQuality.Q_1080P, additions = null),
        ).isEqualTo(DownloadBatchQuality.Q_1080P)
        assertThat(
            CollectionDownloadQuality.preselect(DownloadBatchQuality.AUDIO_ONLY, additions = null),
        ).isEqualTo(DownloadBatchQuality.AUDIO_ONLY)
        assertThat(CollectionDownloadQuality.preselect(DownloadBatchQuality.Q_1080P, DownloadBatchQuality.AUDIO_ONLY))
            .isEqualTo(DownloadBatchQuality.AUDIO_ONLY)
        assertThat(CollectionDownloadQuality.preselect(DownloadBatchQuality.AUDIO_ONLY, DownloadBatchQuality.SAME_AS_DOWNLOADS))
            .isEqualTo(DownloadBatchQuality.SAME_AS_DOWNLOADS)
        assertThat(CollectionDownloadQuality.preselect(DownloadBatchQuality.Q_720P, DownloadBatchQuality.SAME_AS_DOWNLOADS))
            .isEqualTo(DownloadBatchQuality.Q_720P)
    }

    @Test
    fun `with ask every time off nothing asks, and a pick downloads at the download quality`() {
        assertThat(CollectionDownloadQuality.withoutAsking(askEveryTime = true, additions = null)).isNull()
        assertThat(CollectionDownloadQuality.withoutAsking(askEveryTime = true, additions = DownloadBatchQuality.AUDIO_ONLY)).isNull()
        assertThat(CollectionDownloadQuality.withoutAsking(askEveryTime = false, additions = null))
            .isEqualTo(DownloadBatchQuality.SAME_AS_DOWNLOADS)
        assertThat(CollectionDownloadQuality.withoutAsking(askEveryTime = false, additions = DownloadBatchQuality.AUDIO_ONLY))
            .isEqualTo(DownloadBatchQuality.AUDIO_ONLY)
    }

    @Test
    fun `each choice reaches the request, and songs stay songs`() {
        val audio = video("v").collectionDownloadRequest("pl", DownloadBatchQuality.AUDIO_ONLY)
        assertThat(audio.audioOnly).isTrue()
        assertThat(audio.targetHeight).isNull()
        assertThat(audio.collectionId).isEqualTo("pl")

        val same = video("v").collectionDownloadRequest("pl", DownloadBatchQuality.SAME_AS_DOWNLOADS)
        assertThat(same.audioOnly).isFalse()
        assertThat(same.targetHeight).isNull()

        assertThat(video("v").collectionDownloadRequest("pl", DownloadBatchQuality.BEST).targetHeight).isEqualTo(0)
        assertThat(video("v").collectionDownloadRequest("pl", DownloadBatchQuality.Q_480P).targetHeight).isEqualTo(480)

        val song = video("s", isMusic = true).collectionDownloadRequest("pl", DownloadBatchQuality.Q_1080P)
        assertThat(song.audioOnly).isTrue()
        assertThat(song.targetHeight).isNull()
        assertThat(song.tags.kind).isEqualTo(DownloadKind.MUSIC)
        assertThat(song.collectionId).isEqualTo("pl")
    }
}
