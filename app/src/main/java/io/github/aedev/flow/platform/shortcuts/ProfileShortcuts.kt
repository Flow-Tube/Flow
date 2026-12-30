package io.github.aedev.flow.platform.shortcuts

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.profile.ActiveProfile
import io.github.aedev.flow.data.profile.Profile
import io.github.aedev.flow.data.profile.ProfileRepository
import io.github.aedev.flow.data.profile.displayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The launcher shortcuts that open Flow in a profile: the icon's long-press menu, and those on the home screen (#2446). */
@Singleton
class ProfileShortcuts
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val profiles: ProfileRepository,
    ) {
        private val mutex = Mutex()
        private val isTv by lazy { context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }

        /** Whether this launcher takes new home screen shortcuts. */
        fun canPin(): Boolean = !isTv && ShortcutManagerCompat.isRequestPinShortcutSupported(context)

        /** Asks the launcher to put [profile] on the home screen; the launcher confirms it with the user. */
        suspend fun pin(profile: Profile) =
            withContext(Dispatchers.IO) {
                val entry = launcherEntry() ?: return@withContext
                val shortcut = ProfileShortcut(profile, profile.displayName(context))
                guarded { ShortcutManagerCompat.requestPinShortcut(context, info(shortcut, entry), null) }
            }

        /** Follows the profiles until cancelled, so a rename, a new look or a deletion reaches the launcher. */
        suspend fun keepCurrent() {
            if (isTv) return
            profiles.state
                .distinctUntilChangedBy { state -> state.profiles.map { listOf(it.id, it.name, it.colorKey, it.avatar) } }
                .collect { refresh() }
        }

        /**
         * Brings the launcher in line with the profiles. Also run after the app icon changes: every shortcut belongs
         * to a launcher entry, and Android disables those whose entry was turned off.
         */
        suspend fun refresh() {
            if (isTv) return
            mutex.withLock { withContext(Dispatchers.IO) { guarded { publish() } } }
        }

        private suspend fun publish() {
            val entry = launcherEntry() ?: return
            val changes =
                planProfileShortcuts(
                    state = profiles.state.first(),
                    runningId = ActiveProfile.get(context).id,
                    limit = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context),
                    pinned =
                        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).map {
                            PinnedShortcut(it.id, it.look(), it.isEnabled, it.activity == entry)
                        },
                    label = { it.displayName(context) },
                )
            val shown = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_DYNAMIC)
            val wanted = changes.menu.map { Triple(it.id, it.look, entry) }
            if (shown.sortedBy { it.rank }.map { Triple(it.id, it.look(), it.activity) } != wanted) {
                ShortcutManagerCompat.setDynamicShortcuts(
                    context,
                    changes.menu.mapIndexed { rank, shortcut -> info(shortcut, entry, rank) },
                )
            }
            if (changes.update.isNotEmpty()) ShortcutManagerCompat.updateShortcuts(context, changes.update.map { info(it, entry) })
            if (changes.enable.isNotEmpty()) ShortcutManagerCompat.enableShortcuts(context, changes.enable.map { info(it, entry) })
            if (changes.disable.isNotEmpty()) {
                ShortcutManagerCompat.disableShortcuts(context, changes.disable, context.getString(R.string.profiles_shortcut_deleted))
            }
        }

        private fun info(
            shortcut: ProfileShortcut,
            entry: ComponentName,
            rank: Int = 0,
        ): ShortcutInfoCompat =
            ShortcutInfoCompat
                .Builder(context, shortcut.id)
                .setActivity(entry)
                .setShortLabel(shortcut.label)
                .setIcon(profileShortcutIcon(context, shortcut))
                .setIntent(ProfileShortcutActivity.intent(context, shortcut.profile.id))
                .setRank(rank)
                .setExtras(PersistableBundle().apply { putString(EXTRA_LOOK, shortcut.look) })
                .build()

        private fun ShortcutInfoCompat.look(): String? = extras?.getString(EXTRA_LOOK)

        /** The icon alias the launcher shows now; the shortcuts hang under it. */
        private fun launcherEntry(): ComponentName? = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component

        // A launcher or a locked user can refuse any of these calls, and a shortcut is never worth a crash.
        private inline fun guarded(block: () -> Unit) {
            try {
                block()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "The launcher refused the profile shortcuts", e)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "The launcher refused the profile shortcuts", e)
            }
        }

        private companion object {
            const val TAG = "ProfileShortcuts"
            const val EXTRA_LOOK = "look"
        }
    }
