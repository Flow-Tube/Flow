package io.github.aedev.flow.platform.shortcuts

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dagger.Lazy
import io.github.aedev.flow.MainActivity
import io.github.aedev.flow.applock.AppLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** The profile a shortcut asked for, until the open app has switched to it. */
object ProfileShortcutRequest {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending.asStateFlow()

    internal fun ask(profileId: String) {
        _pending.value = profileId
    }

    fun consume(profileId: String) {
        _pending.compareAndSet(profileId, null)
    }
}

/** Opens the profile a shortcut asks for once Flow is unlocked, and keeps the launcher's shortcuts current. */
internal fun ComponentActivity.followProfileShortcuts(
    shortcuts: Lazy<ProfileShortcuts>,
    appLock: AppLock,
    switchTo: (String) -> Unit,
) {
    lifecycleScope.launch {
        ProfileShortcutRequest.pending.filterNotNull().collect { profileId ->
            appLock.awaitUnlocked()
            ProfileShortcutRequest.consume(profileId)
            switchTo(profileId)
        }
    }
    lifecycleScope.launch {
        delay(PUBLISH_DELAY_MS)
        shortcuts.get().keepCurrent()
    }
}

/** Shortcuts are read by the launcher, not by this start, so they wait until the first screen is up. */
private const val PUBLISH_DELAY_MS = 3_000L

/**
 * Where a profile shortcut lands: it notes the profile and opens Flow, showing nothing itself. Not exported, and
 * separate from MainActivity, which is: another app could otherwise switch profiles by sending an intent.
 */
class ProfileShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_PROFILE_ID)?.let(ProfileShortcutRequest::ask)
        startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private const val EXTRA_PROFILE_ID = "io.github.aedev.flow.extra.SHORTCUT_PROFILE_ID"

        internal fun intent(
            context: Context,
            profileId: String,
        ): Intent =
            Intent(context, ProfileShortcutActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(EXTRA_PROFILE_ID, profileId)
    }
}
