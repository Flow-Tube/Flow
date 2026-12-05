package io.github.aedev.flow.data.video.downloader.collection

import android.content.Context
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.dao.DownloadCollectionDao
import io.github.aedev.flow.data.local.dao.PlaylistDao
import io.github.aedev.flow.data.local.entity.CollectionItemState
import io.github.aedev.flow.data.local.entity.DownloadCollectionEntity
import io.github.aedev.flow.data.local.entity.DownloadCollectionKind
import io.github.aedev.flow.data.music.model.toMusicTrack
import io.github.aedev.flow.data.profile.ActiveProfile
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * With "Download new items in downloaded playlists" on, downloads what joins a playlist the user downloaded and keeps
 * out what they left out, as "Download N new videos" does. Playlists are written from many places (save sheets, sync,
 * imports, refreshes), so this watches their rows rather than each writer.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class PlaylistDownloadFollower
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @ApplicationScope private val scope: CoroutineScope,
        private val preferences: PlayerPreferences,
        // Lazy, so app start builds none of the download graph while the option is off.
        private val collectionDao: Lazy<DownloadCollectionDao>,
        private val playlistDao: Lazy<PlaylistDao>,
        private val queuer: Lazy<BackgroundDownloadQueuer>,
        private val collections: Lazy<DownloadedCollections>,
    ) {
        private val started = mutableSetOf<String>()

        fun install() {
            scope.launch {
                preferences.autoDownloadPlaylistAdditions
                    // Distinct before the debounce: a batch that starts and ends inside it still has to be forgotten.
                    .flatMapLatest { on -> if (on) snapshots().distinctUntilChanged().debounce(SETTLE_MS) else emptyFlow() }
                    .collect(::queueAdditions)
            }
        }

        private fun snapshots(): Flow<Snapshot> =
            collectionDao
                .get()
                .observeCollections()
                .map(::followed)
                .distinctUntilChanged()
                .flatMapLatest { followed ->
                    if (followed.isEmpty()) {
                        emptyFlow()
                    } else {
                        val ids = followed.mapTo(HashSet()) { it.playlistId }
                        combine(listings(ids), running(ids)) { listed, running -> Snapshot(followed, listed, running) }
                    }
                }

        private fun followed(collections: List<DownloadCollectionEntity>): List<Followed> =
            CollectionOwners
                .shown(collections.filter { it.kind in FOLLOWED_KINDS }, ActiveProfile.get(context)) { it }
                .map { Followed(storedId = it.id, playlistId = CollectionOwners.playlistId(it.id)) }

        private fun listings(ids: Set<String>): Flow<Map<String, List<String>>> =
            playlistDao
                .get()
                .observeVideoRefsOf(ids.toList())
                .map { refs -> refs.groupBy({ it.playlistId }, { it.videoId }) }
                .distinctUntilChanged()

        /** The followed playlists with a download batch still running, which change only when one starts or ends. */
        private fun running(ids: Set<String>): Flow<Set<String>> =
            queuer
                .get()
                .batches
                .map { batches -> batches.filterValues { !it.isFinished }.keys intersect ids }
                .distinctUntilChanged()

        private suspend fun queueAdditions(snapshot: Snapshot) {
            forgetFinishedBatches()
            snapshot.followed
                .filter { it.playlistId !in snapshot.running }
                .forEach { queueAdditions(it, snapshot.listed[it.playlistId].orEmpty()) }
        }

        private suspend fun queueAdditions(
            followed: Followed,
            listedIds: List<String>,
        ) {
            val members = collectionDao.get().itemsOf(followed.storedId)
            val memberIds = members.mapTo(HashSet()) { it.videoId }
            if (PlaylistAdditions.newIds(listedIds, memberIds).isEmpty()) return
            val collection = collectionDao.get().getCollection(followed.storedId) ?: return
            val videos =
                playlistDao
                    .get()
                    .getVideosForPlaylist(followed.playlistId)
                    .first()
                    .map { it.toDomain() }
                    // Its page lists videos only; songs saved for later belong to the music library.
                    .filterNot { followed.playlistId == PlaylistRepository.WATCH_LATER_ID && it.isMusic }
            if (PlaylistAdditions.newIds(videos.map { it.id }, memberIds).isEmpty()) return
            val spec = collection.toSpec()
            if (collection.kind == DownloadCollectionKind.MUSIC_PLAYLIST) {
                queuer.get().queueCollectionSongs(spec, videos.map { it.toMusicTrack() }, complete = false)
            } else {
                val excluded = members.filter { it.state == CollectionItemState.EXCLUDED }.mapTo(HashSet()) { it.videoId }
                queuer.get().queueCollection(
                    spec,
                    videos,
                    complete = false,
                    picked = videos.mapTo(HashSet()) { it.id } - excluded,
                    quality = collections.get().additionQualityOf(followed.storedId),
                )
            }
            started += followed.playlistId
        }

        /** A batch this started has no page waiting for its result, which would otherwise show the next time the page opens. */
        private fun forgetFinishedBatches() {
            val batches = queuer.get().batches.value
            val finished = started.filter { batches[it]?.isFinished != false }
            finished.forEach(queuer.get()::clearBatch)
            started -= finished.toSet()
        }

        /** The spec the collection was first downloaded with, so it keeps its stored id and its folder. */
        private fun DownloadCollectionEntity.toSpec(): CollectionSpec {
            val playlistId = CollectionOwners.playlistId(id)
            return CollectionSpec(
                id = playlistId,
                kind = kind,
                title = title,
                author = author.takeIf(String::isNotBlank),
                authorId = authorId,
                thumbnailUrl = thumbnailUrl.takeIf(String::isNotBlank),
                ownPlaylist = id != playlistId || kind == DownloadCollectionKind.LOCAL_PLAYLIST,
            )
        }

        private data class Followed(
            val storedId: String,
            val playlistId: String,
        )

        private data class Snapshot(
            val followed: List<Followed>,
            val listed: Map<String, List<String>>,
            val running: Set<String>,
        )

        private companion object {
            const val SETTLE_MS = 2_000L
            val FOLLOWED_KINDS =
                setOf(DownloadCollectionKind.LOCAL_PLAYLIST, DownloadCollectionKind.MUSIC_PLAYLIST, DownloadCollectionKind.VIDEO_PLAYLIST)
        }
    }
