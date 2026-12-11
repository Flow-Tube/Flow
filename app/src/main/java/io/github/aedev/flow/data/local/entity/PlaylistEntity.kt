package io.github.aedev.flow.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["syncId"])],
)
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val thumbnailUrl: String,
    val isPrivate: Boolean,
    val createdAt: Long,
    val videoCount: Int = 0, // Denormalized count for performance
    val isMusic: Boolean = false,
    val isUserCreated: Boolean = true,
    val syncId: String? = null,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    /** A cover the viewer chose: a song's image URL, or an image file on this device. Null draws [thumbnailUrl]. */
    val customCover: String? = null,
)

/** The cover to draw: the chosen one, else the first entry's thumbnail the library keeps up to date. */
val PlaylistEntity.coverUrl: String get() = customCover?.takeIf(String::isNotBlank) ?: thumbnailUrl
