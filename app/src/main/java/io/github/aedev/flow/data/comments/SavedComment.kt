package io.github.aedev.flow.data.comments

import io.github.aedev.flow.data.local.entity.SavedCommentEntity
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentImage
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.renderer.CommunityPost
import io.github.aedev.flow.utils.formatYouTubeRelativeTime
import io.github.aedev.flow.utils.relativedate.RelativeUploadDateParser

enum class SavedCommentTargetKind {
    Video,
    Short,
    Post,
}

/** What a saved comment was written under. */
data class SavedCommentTarget(
    val id: String,
    val kind: SavedCommentTargetKind,
    val title: String = "",
    val channelName: String = "",
    val channelId: String = "",
    val thumbnailUrl: String = "",
    val durationSeconds: Int = 0,
)

data class SavedComment(
    val id: String,
    val text: String,
    val authorName: String,
    val authorChannelId: String,
    val authorAvatarUrl: String,
    val likeCountText: String,
    val publishedText: String,
    val publishedAt: Long?,
    val image: CommentImage?,
    val target: SavedCommentTarget,
    val savedAt: Long,
)

fun Video.toSavedCommentTarget(kind: SavedCommentTargetKind = SavedCommentTargetKind.Video): SavedCommentTarget =
    SavedCommentTarget(
        id = id,
        kind = kind,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = duration,
    )

/** A post has no title, so its first line stands in for one, and its author's picture for a thumbnail. */
fun CommunityPost.toSavedCommentTarget(): SavedCommentTarget =
    SavedCommentTarget(
        id = id,
        kind = SavedCommentTargetKind.Post,
        title =
            text
                .lineSequence()
                .firstOrNull(String::isNotBlank)
                .orEmpty()
                .trim()
                .take(POST_TITLE_LIMIT),
        channelName = authorName,
        channelId = authorChannelId.orEmpty(),
        thumbnailUrl = authorAvatarUrl,
    )

private const val POST_TITLE_LIMIT = 120

private val editedMark = Regex("""\s*\((?:edited)\)\s*$""", RegexOption.IGNORE_CASE)

/** [language] is the one YouTube wrote the comment's age in. */
internal fun Comment.toSavedComment(
    target: SavedCommentTarget,
    language: String?,
    nowMs: Long,
): SavedComment =
    SavedComment(
        id = id,
        text = text,
        authorName = author,
        authorChannelId = authorChannelId,
        authorAvatarUrl = authorThumbnail,
        likeCountText = likeCountText.ifBlank { likeCount.takeIf { it > 0 }?.toString().orEmpty() },
        publishedText = publishedTime,
        publishedAt = RelativeUploadDateParser.parse(publishedTime.replace(editedMark, ""), language, nowMs),
        image = image,
        target = target,
        savedAt = nowMs,
    )

/** The comment as a row of its own: no replies to open, and an age that has moved on since it was saved. */
fun SavedComment.toComment(nowMs: Long = System.currentTimeMillis()): Comment =
    Comment(
        id = id,
        author = authorName,
        authorThumbnail = authorAvatarUrl,
        text = text,
        likeCount = 0,
        likeCountText = likeCountText,
        publishedTime =
            publishedAt?.let { at ->
                formatYouTubeRelativeTime(at, nowMs) + editedMark.find(publishedText)?.value.orEmpty()
            } ?: publishedText,
        authorChannelId = authorChannelId,
        image = image,
    )

internal fun SavedComment.toEntity(): SavedCommentEntity =
    SavedCommentEntity(
        id = id,
        text = text,
        authorName = authorName,
        authorChannelId = authorChannelId,
        authorAvatarUrl = authorAvatarUrl,
        likeCountText = likeCountText,
        publishedText = publishedText,
        publishedAt = publishedAt,
        imageUrl = image?.url,
        imageWidth = image?.width,
        imageHeight = image?.height,
        targetId = target.id,
        targetKind = target.kind.name,
        targetTitle = target.title,
        targetChannelName = target.channelName,
        targetChannelId = target.channelId,
        targetThumbnailUrl = target.thumbnailUrl,
        targetDurationSeconds = target.durationSeconds,
        savedAt = savedAt,
    )

internal fun SavedCommentEntity.toSavedComment(): SavedComment =
    SavedComment(
        id = id,
        text = text,
        authorName = authorName,
        authorChannelId = authorChannelId,
        authorAvatarUrl = authorAvatarUrl,
        likeCountText = likeCountText,
        publishedText = publishedText,
        publishedAt = publishedAt,
        image = imageUrl?.let { CommentImage(it, imageWidth ?: 0, imageHeight ?: 0) },
        target =
            SavedCommentTarget(
                id = targetId,
                kind = SavedCommentTargetKind.entries.firstOrNull { it.name == targetKind } ?: SavedCommentTargetKind.Video,
                title = targetTitle,
                channelName = targetChannelName,
                channelId = targetChannelId,
                thumbnailUrl = targetThumbnailUrl,
                durationSeconds = targetDurationSeconds,
            ),
        savedAt = savedAt,
    )
