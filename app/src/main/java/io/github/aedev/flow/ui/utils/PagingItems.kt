package io.github.aedev.flow.ui.utils

import androidx.paging.compose.LazyPagingItems

/**
 * [LazyPagingItems.peek], or null past the end. A lazy grid can ask for keys with the count it last
 * composed after the paged list has already shrunk (#2541).
 */
fun <T : Any> LazyPagingItems<T>.peekOrNull(index: Int): T? = if (index in 0 until itemCount) peek(index) else null
