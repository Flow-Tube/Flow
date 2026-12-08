package io.github.aedev.flow.discord

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.discordDataStore: DataStore<Preferences> by safePreferencesDataStore(
    name = "discord_presence",
    scope = StoreScope.PROFILE_PRIVATE,
)

class DiscordPreferences(
    private val dataStore: DataStore<Preferences>,
) {
    constructor(context: Context) : this(context.applicationContext.discordDataStore)

    val enabled: Flow<Boolean> =
        dataStore.data.map { preferences ->
            preferences[ENABLED] ?: false
        }

    val linkedAccountLabel: Flow<String?> =
        dataStore.data.map { preferences ->
            preferences[LINKED_ACCOUNT_LABEL]?.takeIf(String::isNotBlank)
        }

    val customization: Flow<DiscordCustomization> = dataStore.data.map { it.customization() }

    /** Applies [transform] to the stored value inside one edit, so quick changes in a row never undo each other. */
    suspend fun updateCustomization(transform: (DiscordCustomization) -> DiscordCustomization) {
        dataStore.edit { preferences ->
            val value = transform(preferences.customization())
            preferences[ACTIVITY_TYPE] = value.activityType.name
            preferences[NAME] = value.name
            preferences[DETAILS] = value.details
            preferences[STATE] = value.state
            preferences[IMAGE_TEXT] = value.imageText
            preferences[BUTTON1_ENABLED] = value.button1.enabled
            preferences[BUTTON1_LABEL] = value.button1.label
            preferences[BUTTON1_URL] = value.button1.url
            preferences[BUTTON2_ENABLED] = value.button2.enabled
            preferences[BUTTON2_LABEL] = value.button2.label
            preferences[BUTTON2_URL] = value.button2.url
        }
    }

    private fun Preferences.customization() =
        DiscordCustomization(
            activityType =
                this[ACTIVITY_TYPE]
                    ?.let { stored -> DiscordActivityChoice.entries.firstOrNull { it.name == stored } }
                    ?: DiscordActivityChoice.AUTO,
            name = this[NAME].orEmpty(),
            details = this[DETAILS].orEmpty(),
            state = this[STATE].orEmpty(),
            imageText = this[IMAGE_TEXT].orEmpty(),
            button1 = button(BUTTON1_ENABLED, BUTTON1_LABEL, BUTTON1_URL),
            button2 = button(BUTTON2_ENABLED, BUTTON2_LABEL, BUTTON2_URL),
        )

    private fun Preferences.button(
        enabled: Preferences.Key<Boolean>,
        label: Preferences.Key<String>,
        url: Preferences.Key<String>,
    ) = DiscordButtonSetting(enabled = this[enabled] ?: false, label = this[label].orEmpty(), url = this[url].orEmpty())

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { preferences -> preferences[ENABLED] = enabled }
    }

    suspend fun setLinkedAccountLabel(label: String?) {
        dataStore.edit { preferences ->
            val normalized = label?.trim()?.takeIf(String::isNotBlank)
            if (normalized == null) {
                preferences.remove(LINKED_ACCOUNT_LABEL)
            } else {
                preferences[LINKED_ACCOUNT_LABEL] = normalized
            }
        }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val LINKED_ACCOUNT_LABEL = stringPreferencesKey("linked_account_label")
        val ACTIVITY_TYPE = stringPreferencesKey("activity_type")
        val NAME = stringPreferencesKey("name_template")
        val DETAILS = stringPreferencesKey("details_template")
        val STATE = stringPreferencesKey("state_template")
        val IMAGE_TEXT = stringPreferencesKey("image_text_template")
        val BUTTON1_ENABLED = booleanPreferencesKey("button1_enabled")
        val BUTTON1_LABEL = stringPreferencesKey("button1_label")
        val BUTTON1_URL = stringPreferencesKey("button1_url")
        val BUTTON2_ENABLED = booleanPreferencesKey("button2_enabled")
        val BUTTON2_LABEL = stringPreferencesKey("button2_label")
        val BUTTON2_URL = stringPreferencesKey("button2_url")
    }
}
