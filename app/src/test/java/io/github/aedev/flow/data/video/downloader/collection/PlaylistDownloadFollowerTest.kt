package io.github.aedev.flow.data.video.downloader.collection

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.dao.DownloadCollectionDao
import io.github.aedev.flow.data.local.dao.PlaylistDao
import io.github.aedev.flow.data.local.entity.CollectionItemState
import io.github.aedev.flow.data.local.entity.DownloadCollectionEntity
import io.github.aedev.flow.data.local.entity.DownloadCollectionItemEntity
import io.github.aedev.flow.data.local.entity.DownloadCollectionKind
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.local.entity.VideoEntity
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.profile.ActiveProfile
import io.github.aedev.flow.data.profile.RunningProfile
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.data.video.DownloadBatch
import io.github.aedev.flow.data.video.DownloadBatchQuality
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDownloadFollowerTest {
    private val enabled = MutableStateFlow(true)
    private val collections = MutableStateFlow<List<DownloadCollectionEntity>>(emptyList())
    private val refs = MutableStateFlow<List<PlaylistVideoCrossRef>>(emptyList())
    private val items = mutableMapOf<String, List<DownloadCollectionItemEntity>>()
    private val batchState = MutableStateFlow<Map<String, DownloadBatch>>(emptyMap())
    private val musicIds = mutableSetOf<String>()

    private val preferences: PlayerPreferences = mockk { every { autoDownloadPlaylistAdditions } returns enabled }
    private val collectionDao: DownloadCollectionDao =
        mockk {
            every { observeCollections() } returns collections
            coEvery { itemsOf(any()) } answers { items[firstArg()].orEmpty() }
            coEvery { getCollection(any()) } answers { collections.value.firstOrNull { it.id == firstArg<String>() } }
        }
    private val playlistDao: PlaylistDao =
        mockk {
            every { observeVideoRefsOf(any()) } returns refs
            every { getVideosForPlaylist(any()) } answers {
                val playlistId = firstArg<String>()
                flowOf(refs.value.filter { it.playlistId == playlistId }.map { VideoEntity.fromDomain(video(it.videoId)) })
            }
        }
    private val queuer: BackgroundDownloadQueuer = mockk(relaxed = true) { every { batches } returns batchState }
    private var additionQuality = DownloadBatchQuality.SAME_AS_DOWNLOADS
    private val downloadedCollections: DownloadedCollections = mockk { coEvery { additionQualityOf(any()) } answers { additionQuality } }

    @Before
    fun setUp() {
        mockkObject(ActiveProfile)
        running(RunningProfile(id = "d", isDefault = true))
    }

    @After
    fun tearDown() = unmockkAll()

    private fun running(profile: RunningProfile) = every { ActiveProfile.get(any()) } returns profile

    private fun TestScope.start() {
        PlaylistDownloadFollower(
            context = mockk<Context>(relaxed = true),
            scope = backgroundScope,
            preferences = preferences,
            collectionDao = { collectionDao },
            playlistDao = { playlistDao },
            queuer = { queuer },
            collections = { downloadedCollections },
        ).install()
        settle()
    }

    private fun TestScope.settle() {
        advanceTimeBy(SETTLE_PLUS_MS)
        runCurrent()
    }

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "c",
            channelId = "UC",
            thumbnailUrl = "",
            duration = 60,
            viewCount = 0,
            uploadDate = "",
            isMusic = id in musicIds,
        )

    private fun downloaded(
        storedId: String,
        kind: DownloadCollectionKind,
        vararg members: Pair<String, CollectionItemState>,
    ) {
        collections.value += DownloadCollectionEntity(id = storedId, kind = kind, title = "Mix", folderName = storedId)
        items[storedId] =
            members.mapIndexed { position, (videoId, state) ->
                DownloadCollectionItemEntity(collectionId = storedId, videoId = videoId, position = position, state = state)
            }
    }

    private fun list(
        playlistId: String,
        vararg videoIds: String,
    ) {
        refs.value = refs.value.filterNot { it.playlistId == playlistId } +
            videoIds.mapIndexed { position, id -> PlaylistVideoCrossRef(playlistId, id, position.toLong()) }
    }

    private fun neverQueued() {
        verify(exactly = 0) { queuer.queueCollection(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { queuer.queueCollectionSongs(any(), any(), any()) }
    }

    @Test
    fun `nothing is watched or queued while the option is off`() =
        runTest {
            enabled.value = false
            downloaded("pl1", DownloadCollectionKind.LOCAL_PLAYLIST, "a" to CollectionItemState.WANTED)
            list("pl1", "a", "new")

            start()

            neverQueued()
            verify(exactly = 0) { collectionDao.observeCollections() }
        }

    @Test
    fun `videos added to a downloaded playlist are queued once with what was left out kept out`() =
        runTest {
            downloaded(
                "pl1",
                DownloadCollectionKind.LOCAL_PLAYLIST,
                "a" to CollectionItemState.WANTED,
                "left_out" to CollectionItemState.EXCLUDED,
            )
            list("pl1", "a", "left_out")
            start()
            neverQueued()

            list("pl1", "a", "left_out", "b")
            advanceTimeBy(500)
            list("pl1", "a", "left_out", "b", "c")
            settle()

            val spec = slot<CollectionSpec>()
            val videos = slot<List<Video>>()
            val picked = slot<Set<String>>()
            verify(exactly = 1) {
                queuer.queueCollection(capture(spec), capture(videos), false, capture(picked), DownloadBatchQuality.SAME_AS_DOWNLOADS)
            }
            assertThat(spec.captured.id).isEqualTo("pl1")
            assertThat(spec.captured.ownPlaylist).isTrue()
            assertThat(videos.captured.map { it.id }).containsExactly("a", "left_out", "b", "c").inOrder()
            assertThat(picked.captured).containsExactly("a", "b", "c")
        }

    @Test
    fun `videos added to a playlist downloaded as audio are queued as audio`() =
        runTest {
            downloaded("pl1", DownloadCollectionKind.LOCAL_PLAYLIST, "a" to CollectionItemState.WANTED)
            additionQuality = DownloadBatchQuality.AUDIO_ONLY
            list("pl1", "a")
            start()

            list("pl1", "a", "b")
            settle()

            verify(exactly = 1) { queuer.queueCollection(any(), any(), false, any(), DownloadBatchQuality.AUDIO_ONLY) }
        }

    @Test
    fun `an item the user left out is not queued when it is listed again`() =
        runTest {
            downloaded(
                "pl1",
                DownloadCollectionKind.LOCAL_PLAYLIST,
                "a" to CollectionItemState.WANTED,
                "left_out" to CollectionItemState.EXCLUDED,
            )
            list("pl1", "a")
            start()

            list("pl1", "left_out", "a")
            settle()

            neverQueued()
        }

    @Test
    fun `a running download of the playlist defers the new item until it finishes`() =
        runTest {
            downloaded("pl1", DownloadCollectionKind.LOCAL_PLAYLIST, "a" to CollectionItemState.WANTED)
            list("pl1", "a")
            batchState.value = mapOf("pl1" to DownloadBatch("pl1", total = 3, processed = 1))
            start()

            list("pl1", "a", "b")
            settle()
            neverQueued()

            batchState.value = mapOf("pl1" to DownloadBatch("pl1", total = 3, processed = 3))
            settle()

            val picked = slot<Set<String>>()
            verify(exactly = 1) { queuer.queueCollection(any(), any(), false, capture(picked), any()) }
            assertThat(picked.captured).containsExactly("a", "b")
        }

    @Test
    fun `another profile's own playlist is ignored`() =
        runTest {
            running(RunningProfile(id = "7f3c", isDefault = false))
            downloaded("9a1b:pl1", DownloadCollectionKind.LOCAL_PLAYLIST, "a" to CollectionItemState.WANTED)
            list("pl1", "a", "b")

            start()

            neverQueued()
            verify(exactly = 0) { playlistDao.observeVideoRefsOf(any()) }
        }

    @Test
    fun `songs added to this profile's own music playlist are queued into the same collection`() =
        runTest {
            running(RunningProfile(id = "7f3c", isDefault = false))
            musicIds += setOf("s1", "s2")
            downloaded("7f3c:pl1", DownloadCollectionKind.MUSIC_PLAYLIST, "s1" to CollectionItemState.WANTED)
            list("pl1", "s1")
            start()

            list("pl1", "s1", "s2")
            settle()

            val spec = slot<CollectionSpec>()
            val tracks = slot<List<MusicTrack>>()
            verify(exactly = 1) { queuer.queueCollectionSongs(capture(spec), capture(tracks), false) }
            assertThat(spec.captured.id).isEqualTo("pl1")
            assertThat(spec.captured.ownPlaylist).isTrue()
            assertThat(spec.captured.kind).isEqualTo(DownloadCollectionKind.MUSIC_PLAYLIST)
            assertThat(tracks.captured.map { it.videoId }).containsExactly("s1", "s2").inOrder()
        }

    private companion object {
        const val SETTLE_PLUS_MS = 2_500L
    }
}
