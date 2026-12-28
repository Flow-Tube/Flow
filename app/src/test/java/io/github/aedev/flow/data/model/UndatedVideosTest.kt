package io.github.aedev.flow.data.model

import com.google.common.truth.Truth.assertWithMessage
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentTargetKind
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.toVideo
import io.github.aedev.flow.data.notes.Note
import io.github.aedev.flow.data.notes.NoteKind
import io.github.aedev.flow.ui.linkedVideo
import io.github.aedev.flow.ui.screens.home.toResumeVideo
import io.github.aedev.flow.ui.screens.notes.toVideo
import io.github.aedev.flow.ui.screens.player.state.blankVideo
import io.github.aedev.flow.ui.screens.savedcomments.toVideo
import org.junit.Test

/** What nothing knows the upload date of says so, or saving it stores the moment it was saved, watched or liked. */
class UndatedVideosTest {
    private val watched = VideoHistoryEntry("a", 1L, 2L, timestamp = 1_700_000_000_000L, title = "A", thumbnailUrl = "")

    @Test
    fun `a video without a known upload date carries none`() {
        val videos =
            mapOf(
                "history" to watched.toVideo(),
                "continue watching" to watched.toResumeVideo(),
                "liked" to LikedVideoInfo("a", "A", "", "Channel", likedAt = 1_700_000_000_000L).toVideo(),
                "link" to linkedVideo("a"),
                "player" to blankVideo("a", cached = null),
                "song" to MusicTrack("a", "A", "Artist", "", 10).toVideo(),
                "note" to Note("a", NoteKind.Video, "text", updatedAt = 1_700_000_000_000L).toVideo(),
                "saved comment" to SavedCommentTarget("a", SavedCommentTargetKind.Video).toVideo(),
            )

        videos.forEach { (source, video) -> assertWithMessage(source).that(video.timestamp).isEqualTo(0L) }
    }
}
