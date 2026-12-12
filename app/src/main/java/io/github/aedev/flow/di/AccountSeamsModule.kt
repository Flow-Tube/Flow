package io.github.aedev.flow.di

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.innertube.RequestSigner
import io.github.aedev.flow.ui.components.library.AccountLibraryEntry
import io.github.aedev.flow.ui.components.profiles.ProfileSheetEntry
import io.github.aedev.flow.ui.components.shared.CommentAccount

/** Hooks a build with sign-in fills. Every other build binds none of them, and each caller treats that as absent. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AccountSeamsModule {
    @BindsOptionalOf
    abstract fun requestSigner(): RequestSigner

    @BindsOptionalOf
    abstract fun profileSheetEntry(): ProfileSheetEntry

    @BindsOptionalOf
    abstract fun accountFeeds(): AccountFeeds

    @BindsOptionalOf
    abstract fun accountActions(): AccountActions

    @BindsOptionalOf
    abstract fun accountLibraryEntry(): AccountLibraryEntry

    @BindsOptionalOf
    abstract fun accountPlaylists(): AccountPlaylists

    @BindsOptionalOf
    abstract fun commentAccount(): CommentAccount
}
