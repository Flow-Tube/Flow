package io.github.aedev.flow.data.comments

import io.github.aedev.flow.data.local.dao.SavedCommentDao
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.innertube.YouTube
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Comments kept on this device. YouTube is never told, so nothing here needs an account. */
@Singleton
class SavedCommentsRepository
    @Inject
    constructor(
        private val dao: SavedCommentDao,
    ) {
        /** The comments saved under one video, Short or post, newest save first. */
        fun observeFor(targetId: String): Flow<List<SavedComment>> =
            dao.observeFor(targetId).map { rows -> rows.map { it.toSavedComment() } }

        /** Newest save first. */
        fun observeAll(): Flow<List<SavedComment>> = dao.observeAll().map { rows -> rows.map { it.toSavedComment() } }

        fun observeCount(): Flow<Int> = dao.observeCount()

        suspend fun delete(id: String) = dao.deleteById(id)

        /** Puts a deleted comment back as it was, in its old place. */
        suspend fun restore(comment: SavedComment) = dao.upsert(comment.toEntity())

        /** Saves [comment], or forgets it when it is saved already. True when it is the first one ever kept. */
        suspend fun toggle(
            comment: Comment,
            target: SavedCommentTarget,
        ): Boolean {
            if (dao.exists(comment.id)) {
                dao.deleteById(comment.id)
                return false
            }
            val first = dao.count() == 0
            dao.upsert(comment.toSavedComment(target, YouTube.locale.hl, System.currentTimeMillis()).toEntity())
            return first
        }
    }
