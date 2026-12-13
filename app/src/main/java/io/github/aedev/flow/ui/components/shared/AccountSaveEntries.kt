package io.github.aedev.flow.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.AccountSaveChoices

/** The account's YouTube playlists as rows of a Save sheet, Watch later aside: the sheet shows that as its own row. */
@Composable
fun accountSaveEntries(
    account: AccountSaveChoices,
    choices: List<AccountPlaylistChoice>,
): List<CollectionSheetEntry> =
    choices
        .filterNot { it.id == AccountSaveChoices.WATCH_LATER_ID }
        .map { choice ->
            CollectionSheetEntry(
                id = choice.id,
                name = choice.title,
                supporting =
                    choice.privacy
                        ?.let(account::privacyLabel)
                        ?.let { stringResource(it) }
                        .orEmpty(),
                thumbnailUrl = choice.thumbnailUrl,
                isSaved = choice.containsVideo,
            )
        }
