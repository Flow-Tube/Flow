package io.github.aedev.flow.data.account

import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton

/** Changes to Flow's own Watch later, made on the signed-in account's too. */
@Singleton
class AccountWatchLater
    @Inject
    constructor(
        @ApplicationScope scope: CoroutineScope,
        accountPlaylists: Optional<AccountPlaylists>,
    ) : AccountSavedList(scope, accountPlaylists.orElse(null), "WL")
