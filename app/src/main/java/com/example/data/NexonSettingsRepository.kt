package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.NexonSettings
import com.example.model.VoiceInputMode
import com.example.model.VoiceLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.nexonDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nexon_voice_settings"
)

class NexonSettingsRepository(private val context: Context) {

    private object Keys {
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val HANDS_FREE = booleanPreferencesKey("hands_free_follow_up")
        val WEB_GROUNDING = booleanPreferencesKey("web_grounding_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VOICE_LANGUAGE = stringPreferencesKey("voice_language")
        val VOICE_INPUT_MODE = stringPreferencesKey("voice_input_mode")
        val SELECTED_VOICE_ID = stringPreferencesKey("selected_voice_id")
    }

    val settingsFlow: Flow<NexonSettings> = context.nexonDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val themeName = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
            val themeMode = runCatching { ThemeMode.valueOf(themeName) }
                .getOrDefault(ThemeMode.DARK)

            val langName = prefs[Keys.VOICE_LANGUAGE] ?: VoiceLanguage.AUTO.name
            val voiceLanguage = runCatching { VoiceLanguage.valueOf(langName) }
                .getOrDefault(VoiceLanguage.AUTO)

            val inputModeName = prefs[Keys.VOICE_INPUT_MODE] ?: VoiceInputMode.LIVE_SPEECH.name
            val voiceInputMode = runCatching { VoiceInputMode.valueOf(inputModeName) }
                .getOrDefault(VoiceInputMode.LIVE_SPEECH)

            NexonSettings(
                autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
                handsFreeFollowUp = prefs[Keys.HANDS_FREE] ?: false,
                webGroundingEnabled = prefs[Keys.WEB_GROUNDING] ?: true,
                speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.05f).coerceIn(0.75f, 1.75f),
                speechPitch = (prefs[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.8f, 1.25f),
                themeMode = themeMode,
                voiceLanguage = voiceLanguage,
                voiceInputMode = voiceInputMode,
                selectedVoiceId = prefs[Keys.SELECTED_VOICE_ID].orEmpty()
            )
        }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.nexonDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setHandsFreeFollowUp(enabled: Boolean) {
        context.nexonDataStore.edit { it[Keys.HANDS_FREE] = enabled }
    }

    suspend fun setWebGroundingEnabled(enabled: Boolean) {
        context.nexonDataStore.edit { it[Keys.WEB_GROUNDING] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.nexonDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.75f, 1.75f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.nexonDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.8f, 1.25f) }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.nexonDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setVoiceLanguage(language: VoiceLanguage) {
        context.nexonDataStore.edit { it[Keys.VOICE_LANGUAGE] = language.name }
    }

    suspend fun setVoiceInputMode(mode: VoiceInputMode) {
        context.nexonDataStore.edit { it[Keys.VOICE_INPUT_MODE] = mode.name }
    }

    suspend fun setSelectedVoiceId(voiceId: String) {
        context.nexonDataStore.edit { it[Keys.SELECTED_VOICE_ID] = voiceId }
    }
}
