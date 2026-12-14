package com.findme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.findme.ui.theme.AppFont
import com.findme.ui.theme.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.findMeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "findme_app_settings",
    produceMigrations = { context ->
        listOf(SharedPreferencesMigration(context, "FindMeLegacySettings"))
    }
)

data class StoredAppPreferences(
    val appFont: AppFont = AppFont.OPEN_SANS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val sortOrder: SortOrder = SortOrder.NEWEST_FIRST,
    val notificationsEnabled: Boolean = true,
    val messageNotificationsEnabled: Boolean = true,
    val hideLastSeen: Boolean = false,
    val autoDeleteMessages: Boolean = true,
    val userFullName: String = "Анастасия Зотова",
    val userNickname: String = "nz_vitro",
    val userEmail: String = "nz.vitro@gmail.com",
    val avatarByEmail: Map<String, AvatarPreset> = emptyMap(),
    val customPhotoByItemId: Map<String, String> = emptyMap(),
    val lastSyncMillis: Long = 0L
) {
    fun isCacheStale(nowMillis: Long, maxAgeMillis: Long = CACHE_MAX_AGE_MILLIS): Boolean {
        if (lastSyncMillis <= 0L) return true
        return (nowMillis - lastSyncMillis) > maxAgeMillis
    }

    companion object {
        const val CACHE_MAX_AGE_MILLIS: Long = 60_000L
    }
}

@Singleton
class UserPreferencesManager @Inject constructor(
    @ApplicationContext context: Context
) {
    private val dataStore = context.applicationContext.findMeDataStore

    private val fontKey = stringPreferencesKey("app_font")
    private val themeKey = stringPreferencesKey("theme_mode")
    private val sortKey = stringPreferencesKey("sort_order")
    private val notifKey = booleanPreferencesKey("notifications_enabled")
    private val msgNotifKey = booleanPreferencesKey("message_notifications_enabled")
    private val hideSeenKey = booleanPreferencesKey("hide_last_seen")
    private val autoDeleteKey = booleanPreferencesKey("auto_delete_messages")
    private val userNameKey = stringPreferencesKey("user_full_name")
    private val userNickKey = stringPreferencesKey("user_nickname")
    private val userEmailKey = stringPreferencesKey("user_email")
    private val lastSyncKey = longPreferencesKey("last_sync_timestamp_millis")

    private fun avatarKeyForEmail(email: String) =
        stringPreferencesKey("user_avatar_preset_${email.trim().lowercase()}")

    private fun customPhotoKeyForItem(itemId: String) =
        stringPreferencesKey("item_custom_photo_$itemId")

    val preferencesFlow: Flow<StoredAppPreferences> = dataStore.data.map { prefs ->
        val font = prefs[fontKey]?.let {
            runCatching { AppFont.valueOf(it) }.getOrNull()
        } ?: AppFont.OPEN_SANS

        val theme = prefs[themeKey]?.let {
            runCatching { ThemeMode.valueOf(it) }.getOrNull()
        } ?: ThemeMode.SYSTEM

        val sort = prefs[sortKey]?.let {
            runCatching { SortOrder.valueOf(it) }.getOrNull()
        } ?: SortOrder.NEWEST_FIRST

        val savedAvatars = mutableMapOf<String, AvatarPreset>()
        val savedItemPhotos = mutableMapOf<String, String>()
        for ((key, value) in prefs.asMap()) {
            if (key.name.startsWith("user_avatar_preset_") && value is String) {
                val emailKey = key.name.removePrefix("user_avatar_preset_")
                runCatching { AvatarPreset.valueOf(value) }.getOrNull()?.let { preset ->
                    savedAvatars[emailKey] = preset
                }
            } else if (key.name.startsWith("item_custom_photo_") && value is String && value.isNotBlank()) {
                val itemIdKey = key.name.removePrefix("item_custom_photo_")
                savedItemPhotos[itemIdKey] = value
            }
        }

        StoredAppPreferences(
            appFont = font,
            themeMode = theme,
            sortOrder = sort,
            notificationsEnabled = prefs[notifKey] ?: true,
            messageNotificationsEnabled = prefs[msgNotifKey] ?: true,
            hideLastSeen = prefs[hideSeenKey] ?: false,
            autoDeleteMessages = prefs[autoDeleteKey] ?: true,
            userFullName = prefs[userNameKey] ?: "Анастасия Зотова",
            userNickname = prefs[userNickKey] ?: "nz_vitro",
            userEmail = prefs[userEmailKey] ?: "nz.vitro@gmail.com",
            avatarByEmail = savedAvatars,
            customPhotoByItemId = savedItemPhotos,
            lastSyncMillis = prefs[lastSyncKey] ?: 0L
        )
    }

    suspend fun setUserAvatarPreset(email: String, preset: AvatarPreset) {
        dataStore.edit { prefs ->
            prefs[avatarKeyForEmail(email)] = preset.name
        }
    }

    suspend fun setItemCustomPhotoPath(itemId: String, filePath: String?) {
        val key = customPhotoKeyForItem(itemId)
        dataStore.edit { prefs ->
            if (filePath.isNullOrBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = filePath
            }
        }
    }

    suspend fun setAppFont(font: AppFont) {
        dataStore.edit { prefs ->
            prefs[fontKey] = font.name
        }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[themeKey] = themeMode.name
        }
    }

    suspend fun setSortOrder(sortOrder: SortOrder) {
        dataStore.edit { prefs ->
            prefs[sortKey] = sortOrder.name
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[notifKey] = enabled
        }
    }

    suspend fun setMessageNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[msgNotifKey] = enabled
        }
    }

    suspend fun setHideLastSeen(hide: Boolean) {
        dataStore.edit { prefs ->
            prefs[hideSeenKey] = hide
        }
    }

    suspend fun setAutoDeleteMessages(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[autoDeleteKey] = enabled
        }
    }

    suspend fun saveUserProfile(fullName: String, nickname: String, email: String) {
        dataStore.edit { prefs ->
            prefs[userNameKey] = fullName
            prefs[userNickKey] = nickname
            prefs[userEmailKey] = email
        }
    }

    suspend fun updateLastSyncTimestamp(timestampMillis: Long) {
        dataStore.edit { prefs ->
            prefs[lastSyncKey] = timestampMillis
        }
    }
}