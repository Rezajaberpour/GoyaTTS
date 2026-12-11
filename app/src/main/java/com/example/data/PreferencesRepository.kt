package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AccessibilitySettings
import com.example.model.AiProviderRoute
import com.example.model.ThemePreference
import com.example.model.TtsEngineMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.goyaPreferencesStore: DataStore<Preferences> by preferencesDataStore(
    name = "goya_voice_prefs"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val AUTO_READING_AID = booleanPreferencesKey("auto_reading_aid")
        val AUTO_SPEAK_CLIPBOARD = booleanPreferencesKey("auto_speak_clipboard")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val SELECTED_VOICE = stringPreferencesKey("selected_voice")
        val TINY_AVA_VOICE = stringPreferencesKey("tiny_ava_voice")
        val SELECTED_STYLE = stringPreferencesKey("selected_style")
        val ENGINE_MODE = stringPreferencesKey("engine_mode")
        val AI_PROVIDER_ROUTE = stringPreferencesKey("ai_provider_route")
        val PERPLEXITY_MODEL_ID = stringPreferencesKey("perplexity_model_id")
        val TOKEN_SAVER_MODE = booleanPreferencesKey("token_saver_mode")
    }

    val settingsFlow: Flow<AccessibilitySettings> = context.goyaPreferencesStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_PREFERENCE] ?: ThemePreference.SYSTEM.name
        val engineName = prefs[Keys.ENGINE_MODE] ?: TtsEngineMode.AUTO_HYBRID.name
        val routeName = prefs[Keys.AI_PROVIDER_ROUTE] ?: AiProviderRoute.AUTO_SMART.name
        AccessibilitySettings(
            fontScale = prefs[Keys.FONT_SCALE] ?: 1.0f,
            highContrast = prefs[Keys.HIGH_CONTRAST] ?: false,
            themePreference = ThemePreference.entries.firstOrNull { it.name == themeName }
                ?: ThemePreference.SYSTEM,
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            autoReadingAid = prefs[Keys.AUTO_READING_AID] ?: true,
            autoSpeakClipboard = prefs[Keys.AUTO_SPEAK_CLIPBOARD] ?: false,
            hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            selectedVoiceId = prefs[Keys.SELECTED_VOICE] ?: "Sulafat",
            tinyAvaVoiceId = prefs[Keys.TINY_AVA_VOICE] ?: "parisa",
            selectedStyleId = prefs[Keys.SELECTED_STYLE] ?: "clear_accessible",
            engineMode = TtsEngineMode.entries.firstOrNull { it.name == engineName }
                ?: TtsEngineMode.AUTO_HYBRID,
            aiProviderRoute = AiProviderRoute.entries.firstOrNull { it.name == routeName }
                ?: AiProviderRoute.AUTO_SMART,
            perplexityModelId = prefs[Keys.PERPLEXITY_MODEL_ID] ?: "sonar",
            tokenSaverMode = prefs[Keys.TOKEN_SAVER_MODE] ?: true
        )
    }

    suspend fun setFontScale(scale: Float) {
        context.goyaPreferencesStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.9f, 1.6f) }
    }

    suspend fun setHighContrast(enabled: Boolean) {
        context.goyaPreferencesStore.edit { it[Keys.HIGH_CONTRAST] = enabled }
    }

    suspend fun setThemePreference(preference: ThemePreference) {
        context.goyaPreferencesStore.edit { it[Keys.THEME_PREFERENCE] = preference.name }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.goyaPreferencesStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setAutoReadingAid(enabled: Boolean) {
        context.goyaPreferencesStore.edit { it[Keys.AUTO_READING_AID] = enabled }
    }

    suspend fun setAutoSpeakClipboard(enabled: Boolean) {
        context.goyaPreferencesStore.edit { it[Keys.AUTO_SPEAK_CLIPBOARD] = enabled }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        context.goyaPreferencesStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setSelectedVoice(voiceId: String) {
        context.goyaPreferencesStore.edit { it[Keys.SELECTED_VOICE] = voiceId }
    }

    suspend fun setTinyAvaVoice(voiceId: String) {
        context.goyaPreferencesStore.edit { it[Keys.TINY_AVA_VOICE] = voiceId }
    }

    suspend fun setSelectedStyle(styleId: String) {
        context.goyaPreferencesStore.edit { it[Keys.SELECTED_STYLE] = styleId }
    }

    suspend fun setEngineMode(mode: TtsEngineMode) {
        context.goyaPreferencesStore.edit { it[Keys.ENGINE_MODE] = mode.name }
    }

    suspend fun setAiProviderRoute(route: AiProviderRoute) {
        context.goyaPreferencesStore.edit { it[Keys.AI_PROVIDER_ROUTE] = route.name }
    }

    suspend fun setPerplexityModelId(modelId: String) {
        context.goyaPreferencesStore.edit { it[Keys.PERPLEXITY_MODEL_ID] = modelId }
    }

    suspend fun setTokenSaverMode(enabled: Boolean) {
        context.goyaPreferencesStore.edit { it[Keys.TOKEN_SAVER_MODE] = enabled }
    }
}
