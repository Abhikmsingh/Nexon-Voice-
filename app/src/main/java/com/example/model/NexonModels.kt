package com.example.model

import androidx.annotation.StringRes
import com.example.ui.theme.ThemeMode

data class WebSource(
    val title: String,
    val url: String,
    val domain: String
)

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
    val sources: List<WebSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val usedLiveWeb: Boolean = false,
    val isVoiceNote: Boolean = false,
    val voiceDurationSeconds: Int = 0
)

enum class AssistantStatus {
    IDLE,
    LISTENING,
    SEARCHING_WEB,
    THINKING,
    SPEAKING,
    ERROR
}

enum class VoiceLanguage(val localeTag: String) {
    AUTO(""),
    ENGLISH_US("en-US"),
    ENGLISH_IN("en-IN"),
    HINDI("hi-IN")
}

enum class VoiceInputMode {
    LIVE_SPEECH,
    GEMINI_AUDIO
}

data class AvailableVoice(
    val id: String,
    val displayName: String,
    val localeTag: String
)

enum class QuickPromptIcon {
    NEWS,
    TECH,
    MARKETS,
    SCIENCE,
    SPORTS
}

data class QuickPrompt(
    @StringRes val labelRes: Int,
    @StringRes val queryRes: Int,
    val icon: QuickPromptIcon
)

data class NexonSettings(
    val autoSpeak: Boolean = true,
    val handsFreeFollowUp: Boolean = false,
    val webGroundingEnabled: Boolean = true,
    val speechRate: Float = 1.05f,
    val speechPitch: Float = 1.0f,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val voiceLanguage: VoiceLanguage = VoiceLanguage.AUTO,
    val voiceInputMode: VoiceInputMode = VoiceInputMode.LIVE_SPEECH,
    val selectedVoiceId: String = ""
)

data class NexonUiState(
    val messages: List<ChatMessage> = emptyList(),
    val status: AssistantStatus = AssistantStatus.IDLE,
    val partialTranscript: String = "",
    val audioLevel: Float = 0f,
    val speakingMessageId: String? = null,
    val isSpeechRecognitionAvailable: Boolean = true,
    val isRecordingAudio: Boolean = false,
    val recordingDurationSeconds: Int = 0,
    val availableVoices: List<AvailableVoice> = emptyList(),
    val errorMessage: String? = null,
    val lastFailedPrompt: String? = null,
    val settings: NexonSettings = NexonSettings()
)
