package io.github.aedev.flow.ui.screens.settings.taste

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import java.util.Base64

/**
 * A group's id as a settings page carries it. The id is a topic key, which may hold the characters
 * a page address is split at, so it travels encoded.
 */
internal object InterestGroupRef {
    fun encode(id: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(id.toByteArray(Charsets.UTF_8))

    fun decode(ref: String): String? = runCatching { String(Base64.getUrlDecoder().decode(ref), Charsets.UTF_8) }.getOrNull()
}

/**
 * The group a page opened as [id] shows now. A group is named after its strongest topic, so
 * removing that topic renames it: the page then follows the group that kept most of the topics it
 * was [showing]. None when nothing of it is left.
 */
internal fun interestGroup(
    groups: List<TasteGroup>,
    id: String?,
    showing: List<String>,
): TasteGroup? {
    groups.firstOrNull { it.id == id }?.let { return it }
    val shown = showing.toSet()
    return groups
        .map { group -> group to group.members.count { it.id in shown } }
        .filter { (_, kept) -> kept > 0 }
        .maxByOrNull { (_, kept) -> kept }
        ?.first
}

/** A group's name as the lists show it, under its pick when it has one. */
@Composable
internal fun TasteGroup.title(): String = pick?.let { stringResource(R.string.taste_group_under_pick, it, label) } ?: label
