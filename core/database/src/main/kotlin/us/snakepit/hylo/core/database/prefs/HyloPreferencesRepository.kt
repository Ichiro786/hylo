package us.snakepit.hylo.core.database.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class PaletteSourceMode {
    AGENT_SEED,
    DYNAMIC_WALLPAPER,
    HYLO_SIGNATURE,
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteSource: PaletteSourceMode = PaletteSourceMode.AGENT_SEED,
    val amoledDark: Boolean = false,
    val calmerMotion: Boolean = false,
    val linkPreviewsEnabled: Boolean = true,
    val cronNotificationsEnabled: Boolean = true,
)

@Singleton
class HyloPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val themeMode = prefs[KEY_THEME_MODE]
                ?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
                ?: ThemeMode.SYSTEM
            val paletteSource = prefs[KEY_PALETTE_SOURCE]
                ?.let { raw -> PaletteSourceMode.entries.firstOrNull { it.name == raw } }
                ?: PaletteSourceMode.AGENT_SEED
            val amoledDark = prefs[KEY_AMOLED_DARK] ?: false
            val calmerMotion = prefs[KEY_CALMER_MOTION] ?: false
            val linkPreviewsEnabled = prefs[KEY_LINK_PREVIEWS_ENABLED] ?: true
            val cronNotificationsEnabled = prefs[KEY_CRON_NOTIFICATIONS_ENABLED] ?: true

            UserPreferences(
                themeMode = themeMode,
                paletteSource = paletteSource,
                amoledDark = amoledDark,
                calmerMotion = calmerMotion,
                linkPreviewsEnabled = linkPreviewsEnabled,
                cronNotificationsEnabled = cronNotificationsEnabled,
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setPaletteSource(source: PaletteSourceMode) {
        dataStore.edit { prefs ->
            prefs[KEY_PALETTE_SOURCE] = source.name
        }
    }

    suspend fun setAmoledDark(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AMOLED_DARK] = enabled
        }
    }

    suspend fun setCalmerMotion(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CALMER_MOTION] = enabled
        }
    }

    suspend fun setLinkPreviewsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_LINK_PREVIEWS_ENABLED] = enabled
        }
    }

    suspend fun setCronNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CRON_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_PALETTE_SOURCE = stringPreferencesKey("palette_source")
        private val KEY_AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        private val KEY_CALMER_MOTION = booleanPreferencesKey("calmer_motion")
        private val KEY_LINK_PREVIEWS_ENABLED = booleanPreferencesKey("link_previews_enabled")
        private val KEY_CRON_NOTIFICATIONS_ENABLED = booleanPreferencesKey("cron_notifications_enabled")
    }
}
