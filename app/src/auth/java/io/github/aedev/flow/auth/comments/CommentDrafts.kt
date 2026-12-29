package io.github.aedev.flow.auth.comments

import javax.inject.Inject
import javax.inject.Singleton

/** Comments started and not sent, by what they are for, so closing the comments or changing video loses none this run. */
@Singleton
class CommentDrafts
    @Inject
    constructor() {
        private val drafts =
            object : LinkedHashMap<String, String>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > KEPT
            }

        operator fun get(key: String): String? = synchronized(drafts) { drafts[key] }

        operator fun set(
            key: String,
            text: String,
        ) {
            synchronized(drafts) {
                drafts.remove(key)
                if (text.isNotBlank()) drafts[key] = text
            }
        }

        private companion object {
            const val KEPT = 30
        }
    }
