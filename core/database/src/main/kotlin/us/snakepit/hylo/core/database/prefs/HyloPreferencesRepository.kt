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
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import us.snakepit.hylo.core.protocol.HyloJson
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

enum class AppExperienceMode {
    CLASSIC,
    BOT_FIRST,
}

enum class ChatStyle {
    STANDARD,
    BUBBLES,
}

@Serializable
data class ChatDisplayOverrides(
    val showToolCalls: Boolean? = null,
    val showThinking: Boolean? = null,
    val foldFinishedTurns: Boolean? = null,
    val showLinkPreviews: Boolean? = null,
    val showMemoryUpdates: Boolean? = null,
) {
    val hasAnyOverride: Boolean
        get() = showToolCalls != null ||
            showThinking != null ||
            foldFinishedTurns != null ||
            showLinkPreviews != null ||
            showMemoryUpdates != null
}

data class EffectiveChatDisplaySettings(
    val showToolCalls: Boolean = true,
    val showThinking: Boolean = true,
    val foldFinishedTurns: Boolean = true,
    val showLinkPreviews: Boolean = true,
    val showMemoryUpdates: Boolean = false,
    val hasCustomOverrides: Boolean = false,
)

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteSource: PaletteSourceMode = PaletteSourceMode.AGENT_SEED,
    val amoledDark: Boolean = false,
    val calmerMotion: Boolean = false,
    val linkPreviewsEnabled: Boolean = true,
    val cronNotificationsEnabled: Boolean = true,
    val appMode: AppExperienceMode = AppExperienceMode.CLASSIC,
    val chatStyle: ChatStyle = ChatStyle.STANDARD,
    val dismissKeyboardOnSend: Boolean = true,
    val showWorkspaceLocationInHeader: Boolean = true,
    val streamReplies: Boolean = true,
    val defaultShowToolCalls: Boolean = true,
    val defaultShowThinking: Boolean = true,
    val defaultFoldFinishedTurns: Boolean = true,
    val defaultShowMemoryUpdates: Boolean = false,
    val openLinksInApp: Boolean = true,
    val showRoomActivityEmoji: Boolean = true,
    val chatDisplayOverrides: Map<String, ChatDisplayOverrides> = emptyMap(),
) {
    fun resolveChatDisplay(sessionKey: String?): EffectiveChatDisplaySettings {
        val ov = sessionKey?.let { chatDisplayOverrides[it] }
        return EffectiveChatDisplaySettings(
            showToolCalls = ov?.showToolCalls ?: defaultShowToolCalls,
            showThinking = ov?.showThinking ?: defaultShowThinking,
            foldFinishedTurns = ov?.foldFinishedTurns ?: defaultFoldFinishedTurns,
            showLinkPreviews = ov?.showLinkPreviews ?: linkPreviewsEnabled,
            showMemoryUpdates = ov?.showMemoryUpdates ?: defaultShowMemoryUpdates,
            hasCustomOverrides = ov?.hasAnyOverride == true,
        )
    }
}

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
            val appMode = prefs[KEY_APP_MODE]
                ?.let { raw -> AppExperienceMode.entries.firstOrNull { it.name == raw } }
                ?: AppExperienceMode.CLASSIC
            val chatStyle = prefs[KEY_CHAT_STYLE]
                ?.let { raw -> ChatStyle.entries.firstOrNull { it.name == raw } }
                ?: ChatStyle.STANDARD
            val dismissKeyboardOnSend = prefs[KEY_DISMISS_KEYBOARD_ON_SEND] ?: true
            val showWorkspaceLocationInHeader = prefs[KEY_SHOW_WORKSPACE_LOCATION_HEADER] ?: true
            val streamReplies = prefs[KEY_STREAM_REPLIES] ?: true
            val defaultShowToolCalls = prefs[KEY_DEFAULT_SHOW_TOOL_CALLS] ?: true
            val defaultShowThinking = prefs[KEY_DEFAULT_SHOW_THINKING] ?: true
            val defaultFoldFinishedTurns = prefs[KEY_DEFAULT_FOLD_FINISHED_TURNS] ?: true
            val defaultShowMemoryUpdates = prefs[KEY_DEFAULT_SHOW_MEMORY_UPDATES] ?: false
            val openLinksInApp = prefs[KEY_OPEN_LINKS_IN_APP] ?: true
            val showRoomActivityEmoji = prefs[KEY_SHOW_ROOM_ACTIVITY_EMOJI] ?: true
            val chatDisplayOverrides = decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON])

            UserPreferences(
                themeMode = themeMode,
                paletteSource = paletteSource,
                amoledDark = amoledDark,
                calmerMotion = calmerMotion,
                linkPreviewsEnabled = linkPreviewsEnabled,
                cronNotificationsEnabled = cronNotificationsEnabled,
                appMode = appMode,
                chatStyle = chatStyle,
                dismissKeyboardOnSend = dismissKeyboardOnSend,
                showWorkspaceLocationInHeader = showWorkspaceLocationInHeader,
                streamReplies = streamReplies,
                defaultShowToolCalls = defaultShowToolCalls,
                defaultShowThinking = defaultShowThinking,
                defaultFoldFinishedTurns = defaultFoldFinishedTurns,
                defaultShowMemoryUpdates = defaultShowMemoryUpdates,
                openLinksInApp = openLinksInApp,
                showRoomActivityEmoji = showRoomActivityEmoji,
                chatDisplayOverrides = chatDisplayOverrides,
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

    suspend fun setAppMode(mode: AppExperienceMode) {
        dataStore.edit { prefs ->
            prefs[KEY_APP_MODE] = mode.name
        }
    }

    suspend fun setChatStyle(style: ChatStyle) {
        dataStore.edit { prefs ->
            prefs[KEY_CHAT_STYLE] = style.name
        }
    }

    suspend fun setDismissKeyboardOnSend(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DISMISS_KEYBOARD_ON_SEND] = enabled
        }
    }

    suspend fun setShowWorkspaceLocationInHeader(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_WORKSPACE_LOCATION_HEADER] = enabled
        }
    }

    suspend fun setStreamReplies(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_STREAM_REPLIES] = enabled
        }
    }

    suspend fun setDefaultShowToolCalls(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHOW_TOOL_CALLS] = enabled
        }
    }

    suspend fun setDefaultShowThinking(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHOW_THINKING] = enabled
        }
    }

    suspend fun setDefaultFoldFinishedTurns(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_FOLD_FINISHED_TURNS] = enabled
        }
    }

    suspend fun setDefaultShowMemoryUpdates(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHOW_MEMORY_UPDATES] = enabled
        }
    }

    suspend fun setOpenLinksInApp(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_OPEN_LINKS_IN_APP] = enabled
        }
    }

    suspend fun setShowRoomActivityEmoji(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_ROOM_ACTIVITY_EMOJI] = enabled
        }
    }

    suspend fun setChatDisplayOverrides(sessionKey: String, overrides: ChatDisplayOverrides) {
        if (sessionKey.isBlank()) return
        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON]))
            updated.remove(sessionKey)
            if (overrides.hasAnyOverride) {
                updated[sessionKey] = overrides
            }
            while (updated.size > MAX_CHAT_DISPLAY_OVERRIDE_ENTRIES) {
                val oldestKey = updated.keys.firstOrNull() ?: break
                updated.remove(oldestKey)
            }
            if (updated.isEmpty()) {
                prefs.remove(KEY_CHAT_DISPLAY_OVERRIDES_JSON)
            } else {
                prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON] = encodeOverrides(updated)
            }
        }
    }

    suspend fun clearChatDisplayOverrides(sessionKey: String) {
        if (sessionKey.isBlank()) return
        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON]))
            if (updated.remove(sessionKey) != null) {
                if (updated.isEmpty()) {
                    prefs.remove(KEY_CHAT_DISPLAY_OVERRIDES_JSON)
                } else {
                    prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON] = encodeOverrides(updated)
                }
            }
        }
    }

    companion object {
        private const val MAX_CHAT_DISPLAY_OVERRIDE_ENTRIES = 200
        private val OVERRIDES_SERIALIZER = MapSerializer(
            String.serializer(),
            ChatDisplayOverrides.serializer(),
        )

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_PALETTE_SOURCE = stringPreferencesKey("palette_source")
        private val KEY_AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        private val KEY_CALMER_MOTION = booleanPreferencesKey("calmer_motion")
        private val KEY_LINK_PREVIEWS_ENABLED = booleanPreferencesKey("link_previews_enabled")
        private val KEY_CRON_NOTIFICATIONS_ENABLED = booleanPreferencesKey("cron_notifications_enabled")
        private val KEY_APP_MODE = stringPreferencesKey("app_mode")
        private val KEY_CHAT_STYLE = stringPreferencesKey("chat_style")
        private val KEY_DISMISS_KEYBOARD_ON_SEND = booleanPreferencesKey("dismiss_keyboard_on_send")
        private val KEY_SHOW_WORKSPACE_LOCATION_HEADER = booleanPreferencesKey("show_workspace_location_header")
        private val KEY_STREAM_REPLIES = booleanPreferencesKey("stream_replies")
        private val KEY_DEFAULT_SHOW_TOOL_CALLS = booleanPreferencesKey("default_show_tool_calls")
        private val KEY_DEFAULT_SHOW_THINKING = booleanPreferencesKey("default_show_thinking")
        private val KEY_DEFAULT_FOLD_FINISHED_TURNS = booleanPreferencesKey("default_fold_finished_turns")
        private val KEY_DEFAULT_SHOW_MEMORY_UPDATES = booleanPreferencesKey("default_show_memory_updates")
        private val KEY_OPEN_LINKS_IN_APP = booleanPreferencesKey("open_links_in_app")
        private val KEY_SHOW_ROOM_ACTIVITY_EMOJI = booleanPreferencesKey("show_room_activity_emoji")
        private val KEY_CHAT_DISPLAY_OVERRIDES_JSON = stringPreferencesKey("chat_display_overrides_json")

        private fun decodeOverrides(raw: String?): Map<String, ChatDisplayOverrides> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                HyloJson.decodeFromString(OVERRIDES_SERIALIZER, raw)
            }.getOrDefault(emptyMap())
        }

        private fun encodeOverrides(map: Map<String, ChatDisplayOverrides>): String =
            HyloJson.encodeToString(OVERRIDES_SERIALIZER, map)
    }
}
