package io.github.aedev.flow.innertube.pages

import kotlinx.serialization.json.JsonElement

/** A station's filter ("Deep cuts", "2010s"): the station that plays it, named by YouTube itself. */
data class RadioFilter(
    val label: String,
    val playlistId: String,
    val params: String?,
    val selected: Boolean = false,
)

/** The filters above a radio's queue. Chips that do something else, such as Save, are left out. */
internal fun radioFilters(chipCloud: JsonElement?): List<RadioFilter> =
    chipCloud
        .objectOrNull()
        ?.get("chipCloudRenderer")
        .objectOrNull()
        ?.get("chips")
        .arrayOrNull()
        .orEmpty()
        .mapNotNull { element ->
            val chip = element.objectOrNull()?.get("chipCloudChipRenderer").objectOrNull()
            val station =
                chip
                    ?.get("navigationEndpoint")
                    .objectOrNull()
                    ?.get("queueUpdateCommand")
                    .objectOrNull()
                    ?.get("fetchContentsCommand")
                    .objectOrNull()
                    ?.get("watchEndpoint")
                    .objectOrNull()
            RadioFilter(
                label = chip?.get("text").youtubeText() ?: return@mapNotNull null,
                playlistId = station?.get("playlistId").stringOrNull() ?: return@mapNotNull null,
                params = station?.get("params").stringOrNull(),
                selected = chip?.get("isSelected").booleanOrNull() == true,
            )
        }
