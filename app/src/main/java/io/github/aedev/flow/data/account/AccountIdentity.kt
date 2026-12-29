package io.github.aedev.flow.data.account

import kotlinx.coroutines.flow.Flow

/** Who the viewer is on YouTube, so a build with sign-in can treat the viewer's own channel and videos as theirs. */
interface AccountIdentity {
    /** The `UC…` id of the channel the viewer acts as; null when signed out or the account has no channel. */
    val ownChannelId: Flow<String?>
}
