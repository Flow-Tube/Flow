package io.github.aedev.flow.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A comment the user kept on this device. It holds everything its row shows, so it still reads the same
 * once YouTube no longer lists the comment, and everything needed to open what it was written under.
 */
@Entity(tableName = "saved_comments", indices = [Index("targetId")])
data class SavedCommentEntity(
    @PrimaryKey val id: String,
    val text: String,
    val authorName: String,
    val authorChannelId: String,
    val authorAvatarUrl: String,
    val likeCountText: String,
    /** YouTube's own words for the age when it was saved, such as "2 years ago (edited)". */
    val publishedText: String,
    /** About when that was, so the age keeps growing; null when the words could not be read. */
    val publishedAt: Long? = null,
    val imageUrl: String? = null,
    val imageWidth: Int? = null,
    val imageHeight: Int? = null,
    val targetId: String,
    val targetKind: String,
    val targetTitle: String,
    val targetChannelName: String,
    val targetChannelId: String,
    val targetThumbnailUrl: String,
    val targetDurationSeconds: Int,
    val savedAt: Long,
)
