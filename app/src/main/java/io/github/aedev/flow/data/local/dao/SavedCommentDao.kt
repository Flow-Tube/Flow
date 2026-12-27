package io.github.aedev.flow.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import io.github.aedev.flow.data.local.entity.SavedCommentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedCommentDao {
    @Query("SELECT * FROM saved_comments WHERE targetId = :targetId ORDER BY savedAt DESC")
    fun observeFor(targetId: String): Flow<List<SavedCommentEntity>>

    @Query("SELECT * FROM saved_comments ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<SavedCommentEntity>>

    @Query("SELECT COUNT(*) FROM saved_comments")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM saved_comments ORDER BY savedAt DESC")
    suspend fun getAll(): List<SavedCommentEntity>

    @Query("SELECT COUNT(*) FROM saved_comments")
    suspend fun count(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM saved_comments WHERE id = :id)")
    suspend fun exists(id: String): Boolean

    @Upsert
    suspend fun upsert(comment: SavedCommentEntity)

    @Upsert
    suspend fun upsertAll(comments: List<SavedCommentEntity>)

    @Query("DELETE FROM saved_comments WHERE id = :id")
    suspend fun deleteById(id: String)
}
