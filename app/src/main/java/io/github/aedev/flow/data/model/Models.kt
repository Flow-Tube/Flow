package io.github.aedev.flow.data.model

import kotlinx.serialization.Serializable

@Serializable
data class VideoCollaborator(
    val name: String,
    val channelId: String = "",
    val thumbnailUrl: String = "",
    val subscriberCountText: String = "",
)

data class Video(
    val id: String,
    val title: String,
    val channelName: String,
    val channelId: String,
    val thumbnailUrl: String,
    val duration: Int, // in seconds
    val viewCount: Long,
    val likeCount: Long = 0,
    val uploadDate: String,
    // When it was published. Pass 0 when nothing says: the default would read as an upload made just now.
    val timestamp: Long = System.currentTimeMillis(),
    // True only when [timestamp] is a real publish time (RSS); list responses carry only "3 weeks ago".
    val timestampIsExact: Boolean = false,
    val description: String = "",
    val channelThumbnailUrl: String = "",
    val tags: List<String> = emptyList(),
    // YouTube's category, such as "Music"; kept out of [tags] so it never reads as a creator keyword.
    val category: String? = null,
    val isMusic: Boolean = false,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
    val isUpcoming: Boolean = false,
    // An upcoming row that is a scheduled live stream rather than a premiere.
    val isScheduledLive: Boolean = false,
    // YouTube's own label, so it arrives translated; null on an ordinary video.
    val membersOnlyText: String? = null,
    val commentCountText: String = "",
    val channelThumbnailUrls: List<String> = emptyList(),
    val collaborators: List<VideoCollaborator> = emptyList(),
    val isVerifiedChannel: Boolean = false,
    // YouTube's own pills on a search result — "4K", "CC", "New" — already localised.
    val badges: List<String> = emptyList(),
    // The sentence from the description or transcript that matched the query, on search results only.
    val snippet: String = "",
    val snippetHighlights: List<IntRange> = emptyList(),
    // Transient: when this video was added to the playlist currently being viewed. Not persisted
    // on the video row — populated only by playlist-scoped queries.
    val addedAtInPlaylist: Long? = null,
    // "@Name" or "/@Name" as YouTube sends it, in memory only. Nullable because LocalDataManager still
    // reads videos through Gson, which skips Kotlin defaults and would leave a non-null field null.
    val channelHandle: String? = null,
)

data class Channel(
    val id: String,
    val name: String,
    val thumbnailUrl: String,
    val subscriberCount: Long,
    val description: String = "",
    val isSubscribed: Boolean = false,
    val isMusic: Boolean = false,
    val handle: String = "",
    val videoCount: Int = 0,
    val isVerified: Boolean = false,
    // Full channel URL for navigation
    val url: String = "",
)

data class Playlist(
    val id: String,
    val name: String,
    val thumbnailUrl: String,
    val videoCount: Int,
    val description: String = "",
    val videos: List<Video> = emptyList(),
    val isLocal: Boolean = true,
    val isCourse: Boolean = false,
    /** The channel that made it, when the listing names one. */
    val ownerId: String? = null,
)

data class Comment(
    val id: String,
    val author: String,
    val authorThumbnail: String,
    val text: String,
    val likeCount: Int,
    val publishedTime: String,
    val replies: List<Comment> = emptyList(),
    val replyCount: Int = 0,
    val isPinned: Boolean = false,
    val continuationToken: String? = null,
    val authorChannelId: String = "",
    val richText: RichText? = null,
    val likeCountText: String = "",
    val pinnedByText: String? = null,
    val isHearted: Boolean = false,
    val heartedByText: String? = null,
    val isVerified: Boolean = false,
    val isCreator: Boolean = false,
    val isArtist: Boolean = false,
    val image: CommentImage? = null,
    /** Where YouTube's Timed list shows this comment, when it came from that list. */
    val timedAtMs: Long? = null,
    /** The video creator's avatar YouTube sends with a heart. */
    val creatorHeartThumbnail: String? = null,
    /** Set when the creator answered somewhere in this comment's replies. */
    val creatorReplyThumbnail: String? = null,
    val creatorReplyName: String? = null,
    /** The opaque tokens a signed-in viewer sends to like or unlike this comment; null when read signed out. */
    val likeAction: String? = null,
    val unlikeAction: String? = null,
    val isLiked: Boolean = false,
    /** What a signed-in reply to this comment is sent with; null when read signed out. */
    val replyParams: String? = null,
    /** The tokens the video's creator hearts or unhearts this comment with; null for everyone else. */
    val heartAction: String? = null,
    val unheartAction: String? = null,
    /** What YouTube's menu on this comment lets the signed-in viewer do, such as pin or delete. */
    val menuActions: List<CommentMenuAction> = emptyList(),
    /** Written by the signed-in viewer. */
    val isOwn: Boolean = false,
    /** A page of [replies] is on its way. In memory only. */
    val isLoadingReplies: Boolean = false,
)

/** What a [CommentMenuAction] does to the comment, so the list can show it at once. */
enum class CommentMenuKind {
    PIN,
    UNPIN,
    DELETE,
    HIDE_AUTHOR,
    EDIT,
    OTHER,
}

/** One entry of YouTube's menu on a comment, in YouTube's words, with the question it asks first if any. */
data class CommentMenuAction(
    val label: String,
    val kind: CommentMenuKind,
    val action: String,
    val confirm: CommentMenuConfirm? = null,
    /** On [CommentMenuKind.EDIT] only: the text as written, and whether it is a reply. [action] is what the edit is sent with. */
    val edit: CommentEditText? = null,
)

data class CommentEditText(
    val text: String,
    val isReply: Boolean,
)

data class CommentMenuConfirm(
    val title: String?,
    val message: String?,
    val confirmLabel: String?,
)

/** A GIF or picture attached to a comment, with the size YouTube gives for it. */
data class CommentImage(
    val url: String,
    val width: Int,
    val height: Int,
)

enum class SearchFilter {
    ALL,
    VIDEOS,
    CHANNELS,
    PLAYLISTS,
}
