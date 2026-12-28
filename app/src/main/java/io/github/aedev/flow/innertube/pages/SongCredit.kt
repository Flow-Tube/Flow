package io.github.aedev.flow.innertube.pages

import kotlinx.serialization.json.JsonObject

/** One line of a song's credits: a [role] in the app's language, and everyone credited with it. */
data class SongCredit(
    val role: String,
    val names: List<String>,
)

/** A song's credits, from the dialog YouTube Music opens for them. Music videos have none. */
internal fun songCredits(response: JsonObject): List<SongCredit> =
    response["onResponseReceivedActions"]
        .arrayOrNull()
        .orEmpty()
        .flatMap { action ->
            action
                .objectOrNull()
                ?.get("openPopupAction")
                .objectOrNull()
                ?.get("popup")
                .objectOrNull()
                ?.get("dismissableDialogRenderer")
                .objectOrNull()
                ?.get("sections")
                .arrayOrNull()
                .orEmpty()
        }.mapNotNull { section ->
            val credit = section.objectOrNull()?.get("dismissableDialogContentSectionRenderer").objectOrNull()
            val role = credit?.get("title").youtubeText() ?: return@mapNotNull null
            val names =
                credit
                    ?.get("subtitle")
                    .youtubeText()
                    .orEmpty()
                    .lines()
                    .map(String::trim)
                    .filter(String::isNotEmpty)
            SongCredit(role, names).takeIf { names.isNotEmpty() }
        }
