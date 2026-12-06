package com.example.viewmodel

import android.app.Application
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.NexonAiRepository
import com.example.data.NexonSettingsRepository
import com.example.model.AssistantStatus
import com.example.model.ChatMessage
import com.example.model.NexonUiState
import com.example.model.VoiceInputMode
import com.example.model.VoiceLanguage
import com.example.ui.theme.ThemeMode
import com.example.voice.NexonVoiceController
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "NexonViewModel"

class NexonViewModel(application: Application) : AndroidViewModel(application) {

    private val aiRepository = NexonAiRepository()
    private val settingsRepository = NexonSettingsRepository(application)
    private val conversationHistory = mutableListOf<Content>()
    private var activeGenerationJob: Job? = null

    private val _uiState = MutableStateFlow(NexonUiState())
    val uiState: StateFlow<NexonUiState> = _uiState.asStateFlow()

    private var hasMicPermission = false
    private var lastSubmittedViaVoice = false
    private var pendingForceAudioCapture = false

    private val voiceController = NexonVoiceController(
        context = application,
        onListeningChanged = { listening ->
            _uiState.update { state ->
                val nextStatus = when {
                    listening -> AssistantStatus.LISTENING
                    state.status == AssistantStatus.LISTENING -> AssistantStatus.IDLE
                    else -> state.status
                }
                state.copy(
                    status = nextStatus,
                    partialTranscript = if (listening) "" else state.partialTranscript
                )
            }
        },
        onPartialTranscript = { partial ->
            _uiState.update { it.copy(partialTranscript = partial) }
        },
        onFinalTranscript = { transcript ->
            _uiState.update { it.copy(partialTranscript = "") }
            lastSubmittedViaVoice = true
            sendPrompt(transcript)
        },
        onAudioLevelChanged = { level ->
            _uiState.update { it.copy(audioLevel = level) }
        },
        onSpeechError = { errorCode ->
            val app = getApplication<Application>()
            val shouldFallbackToGeminiAudio = errorCode == SpeechRecognizer.ERROR_CLIENT ||
                errorCode == SpeechRecognizer.ERROR_SERVER ||
                errorCode == SpeechRecognizer.ERROR_AUDIO ||
                errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY

            if (shouldFallbackToGeminiAudio && hasMicPermission) {
                Log.w(TAG, "Live SpeechRecognizer failed (code=$errorCode); falling back to Gemini AI Audio recording.")
                setVoiceInputMode(VoiceInputMode.GEMINI_AUDIO)
                startGeminiAudioRecording()
                return@NexonVoiceController
            }

            val message = when (errorCode) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> app.getString(R.string.speech_no_match)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> app.getString(R.string.permission_mic_denied)
                else -> app.getString(R.string.speech_no_match)
            }
            _uiState.update { state ->
                state.copy(
                    status = if (state.status == AssistantStatus.LISTENING) AssistantStatus.IDLE else state.status,
                    partialTranscript = "",
                    audioLevel = 0f,
                    errorMessage = message
                )
            }
        },
        onRecordingStateChanged = { isRecording, durationSec ->
            _uiState.update { state ->
                state.copy(
                    isRecordingAudio = isRecording,
                    recordingDurationSeconds = durationSec,
                    status = if (isRecording) AssistantStatus.LISTENING else state.status
                )
            }
        },
        onAudioRecordingCaptured = { audioBytes, durationSeconds ->
            lastSubmittedViaVoice = true
            sendVoiceAudio(audioBytes = audioBytes, durationSeconds = durationSeconds)
        },
        onAudioRecordingFailed = { tooShort ->
            val app = getApplication<Application>()
            val msg = if (tooShort) {
                app.getString(R.string.voice_recording_too_short)
            } else {
                app.getString(R.string.voice_recording_failed)
            }
            _uiState.update { state ->
                state.copy(
                    isRecordingAudio = false,
                    recordingDurationSeconds = 0,
                    status = if (state.status == AssistantStatus.LISTENING) AssistantStatus.IDLE else state.status,
                    audioLevel = 0f,
                    errorMessage = msg
                )
            }
        },
        onSpeakingStateChanged = { messageId, isSpeaking ->
            _uiState.update { state ->
                val nextStatus = when {
                    isSpeaking -> AssistantStatus.SPEAKING
                    state.status == AssistantStatus.SPEAKING -> AssistantStatus.IDLE
                    else -> state.status
                }
                state.copy(
                    speakingMessageId = if (isSpeaking) messageId else null,
                    status = nextStatus
                )
            }
        },
        onReplySpeechCompleted = { completedId ->
            if (completedId == "__voice_preview__") return@NexonVoiceController
            val settings = _uiState.value.settings
            if (settings.handsFreeFollowUp &&
                lastSubmittedViaVoice &&
                hasMicPermission &&
                _uiState.value.status == AssistantStatus.IDLE
            ) {
                startVoiceInput()
            }
        },
        onVoicesLoaded = { voices ->
            _uiState.update { it.copy(availableVoices = voices) }
        }
    )

    init {
        _uiState.update {
            it.copy(isSpeechRecognitionAvailable = voiceController.isRecognitionAvailable)
        }

        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                voiceController.updateVoiceParams(
                    rate = settings.speechRate,
                    pitch = settings.speechPitch,
                    language = settings.voiceLanguage,
                    selectedVoiceId = settings.selectedVoiceId
                )
                _uiState.update { it.copy(settings = settings) }
            }
        }
    }

    fun isSpeechAvailable(): Boolean = voiceController.isRecognitionAvailable

    fun onMicPermissionResult(granted: Boolean) {
        hasMicPermission = granted
        if (granted) {
            if (pendingForceAudioCapture) {
                pendingForceAudioCapture = false
                startGeminiAudioRecording()
            } else {
                startVoiceInput()
            }
        } else {
            pendingForceAudioCapture = false
            val msg = getApplication<Application>().getString(R.string.permission_mic_denied)
            _uiState.update { it.copy(errorMessage = msg) }
        }
    }

    fun startVoiceInput() {
        hasMicPermission = true
        clearError()
        activeGenerationJob?.cancel()
        val useDirectAudio = _uiState.value.settings.voiceInputMode == VoiceInputMode.GEMINI_AUDIO ||
            !voiceController.isRecognitionAvailable
        if (useDirectAudio) {
            voiceController.startAudioRecording()
        } else {
            voiceController.startListening()
        }
    }

    private fun startGeminiAudioRecording() {
        hasMicPermission = true
        clearError()
        activeGenerationJob?.cancel()
        voiceController.startAudioRecording()
    }

    fun finishVoiceInput() {
        if (_uiState.value.isRecordingAudio) {
            voiceController.stopAudioRecording()
        } else {
            voiceController.stopListening()
        }
    }

    fun cancelVoiceInput() {
        if (_uiState.value.isRecordingAudio) {
            voiceController.cancelAudioRecording()
        } else {
            voiceController.cancelListening()
        }
    }

    fun onOrbClicked(hasAudioPermission: Boolean, requestPermission: () -> Unit) {
        val state = _uiState.value
        when (state.status) {
            AssistantStatus.LISTENING -> finishVoiceInput()
            AssistantStatus.SPEAKING -> {
                voiceController.stopSpeaking()
                if (hasAudioPermission) {
                    startVoiceInput()
                }
            }
            AssistantStatus.SEARCHING_WEB, AssistantStatus.THINKING -> {
                activeGenerationJob?.cancel()
                _uiState.update { current ->
                    current.copy(
                        status = AssistantStatus.IDLE,
                        messages = current.messages.map { msg ->
                            if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                        }.filterNot { it.text.isBlank() && !it.isUser }
                    )
                }
            }
            AssistantStatus.IDLE, AssistantStatus.ERROR -> {
                if (hasAudioPermission) {
                    startVoiceInput()
                } else {
                    pendingForceAudioCapture = false
                    requestPermission()
                }
            }
        }
    }

    fun sendTextPrompt(prompt: String) {
        lastSubmittedViaVoice = false
        sendPrompt(prompt)
    }

    fun sendQuickPrompt(prompt: String) {
        lastSubmittedViaVoice = false
        sendPrompt(prompt)
    }

    private fun sendVoiceAudio(audioBytes: ByteArray, durationSeconds: Int) {
        voiceController.stopSpeaking()
        activeGenerationJob?.cancel()

        val settings = _uiState.value.settings
        val app = getApplication<Application>()
        val voiceLabel = app.getString(R.string.voice_message_label)
        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = voiceLabel,
            isVoiceNote = true,
            voiceDurationSeconds = durationSeconds
        )
        val assistantMessageId = UUID.randomUUID().toString()
        val placeholderReply = ChatMessage(
            id = assistantMessageId,
            isUser = false,
            text = "",
            isStreaming = true,
            usedLiveWeb = settings.webGroundingEnabled
        )

        _uiState.update { state ->
            state.copy(
                messages = state.messages + userMessage + placeholderReply,
                status = if (settings.webGroundingEnabled) {
                    AssistantStatus.SEARCHING_WEB
                } else {
                    AssistantStatus.THINKING
                },
                errorMessage = null,
                lastFailedPrompt = null
            )
        }

        val historySnapshot = conversationHistory.toList()

        activeGenerationJob = viewModelScope.launch {
            try {
                val result = aiRepository.streamAudioReply(
                    history = historySnapshot,
                    audioBytes = audioBytes,
                    mimeType = "audio/mp4",
                    voiceLanguage = settings.voiceLanguage,
                    useLiveWeb = settings.webGroundingEnabled
                ) { partial ->
                    _uiState.update { state ->
                        state.copy(
                            status = if (partial.fullText.isEmpty() && settings.webGroundingEnabled) {
                                AssistantStatus.SEARCHING_WEB
                            } else {
                                AssistantStatus.THINKING
                            },
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        text = partial.fullText,
                                        sources = partial.sources,
                                        searchQueries = partial.searchQueries,
                                        usedLiveWeb = partial.usedLiveWeb || settings.webGroundingEnabled,
                                        isStreaming = true
                                    )
                                } else {
                                    msg
                                }
                            }
                        )
                    }
                }

                if (result.fullText.isNotBlank()) {
                    conversationHistory.add(content("user") { text("[Spoken voice message]") })
                    conversationHistory.add(content("model") { text(result.fullText) })

                    _uiState.update { state ->
                        state.copy(
                            status = AssistantStatus.IDLE,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        text = result.fullText,
                                        sources = result.sources,
                                        searchQueries = result.searchQueries,
                                        usedLiveWeb = result.usedLiveWeb,
                                        isStreaming = false
                                    )
                                } else {
                                    msg
                                }
                            }
                        )
                    }

                    if (_uiState.value.settings.autoSpeak) {
                        voiceController.speak(assistantMessageId, result.fullText)
                    }
                } else {
                    val emptyMsg = app.getString(R.string.error_empty_response)
                    handleGenerationFailure(assistantMessageId, null, emptyMsg)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Nexon audio query timed out after fallback", e)
                handleGenerationFailure(
                    assistantMessageId,
                    null,
                    app.getString(R.string.error_timeout)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Nexon Gemini audio generation failed", e)
                val errorText = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: app.getString(R.string.error_empty_response)
                handleGenerationFailure(assistantMessageId, null, errorText)
            }
        }
    }

    private fun sendPrompt(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        voiceController.stopSpeaking()
        voiceController.cancelListening()
        voiceController.cancelAudioRecording()
        activeGenerationJob?.cancel()

        val settings = _uiState.value.settings
        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt
        )
        val assistantMessageId = UUID.randomUUID().toString()
        val placeholderReply = ChatMessage(
            id = assistantMessageId,
            isUser = false,
            text = "",
            isStreaming = true,
            usedLiveWeb = settings.webGroundingEnabled
        )

        _uiState.update { state ->
            state.copy(
                messages = state.messages + userMessage + placeholderReply,
                status = if (settings.webGroundingEnabled) {
                    AssistantStatus.SEARCHING_WEB
                } else {
                    AssistantStatus.THINKING
                },
                errorMessage = null,
                lastFailedPrompt = null
            )
        }

        val historySnapshot = conversationHistory.toList()

        activeGenerationJob = viewModelScope.launch {
            try {
                val result = aiRepository.streamReply(
                    history = historySnapshot,
                    userPrompt = prompt,
                    useLiveWeb = settings.webGroundingEnabled
                ) { partial ->
                    _uiState.update { state ->
                        state.copy(
                            status = if (partial.fullText.isEmpty() && settings.webGroundingEnabled) {
                                AssistantStatus.SEARCHING_WEB
                            } else {
                                AssistantStatus.THINKING
                            },
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        text = partial.fullText,
                                        sources = partial.sources,
                                        searchQueries = partial.searchQueries,
                                        usedLiveWeb = partial.usedLiveWeb || settings.webGroundingEnabled,
                                        isStreaming = true
                                    )
                                } else {
                                    msg
                                }
                            }
                        )
                    }
                }

                if (result.fullText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(prompt) })
                    conversationHistory.add(content("model") { text(result.fullText) })

                    _uiState.update { state ->
                        state.copy(
                            status = AssistantStatus.IDLE,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        text = result.fullText,
                                        sources = result.sources,
                                        searchQueries = result.searchQueries,
                                        usedLiveWeb = result.usedLiveWeb,
                                        isStreaming = false
                                    )
                                } else {
                                    msg
                                }
                            }
                        )
                    }

                    if (_uiState.value.settings.autoSpeak) {
                        voiceController.speak(assistantMessageId, result.fullText)
                    }
                } else {
                    val emptyMsg = getApplication<Application>().getString(R.string.error_empty_response)
                    handleGenerationFailure(assistantMessageId, prompt, emptyMsg)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Nexon live query timed out after fallback", e)
                val timeoutMsg = getApplication<Application>().getString(R.string.error_timeout)
                handleGenerationFailure(assistantMessageId, prompt, timeoutMsg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Nexon AI generation failed", e)
                val errorText = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: getApplication<Application>().getString(R.string.error_empty_response)
                handleGenerationFailure(assistantMessageId, prompt, errorText)
            }
        }
    }

    private fun handleGenerationFailure(
        placeholderId: String,
        failedPrompt: String?,
        errorMessage: String
    ) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.filterNot { it.id == placeholderId },
                status = AssistantStatus.ERROR,
                errorMessage = errorMessage,
                lastFailedPrompt = failedPrompt
            )
        }
    }

    fun retryLastPrompt() {
        val prompt = _uiState.value.lastFailedPrompt ?: return
        sendPrompt(prompt)
    }

    fun clearError() {
        _uiState.update { state ->
            state.copy(
                errorMessage = null,
                status = if (state.status == AssistantStatus.ERROR) AssistantStatus.IDLE else state.status
            )
        }
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        if (_uiState.value.speakingMessageId == message.id) {
            voiceController.stopSpeaking()
        } else {
            lastSubmittedViaVoice = false
            voiceController.speak(message.id, message.text)
        }
    }

    fun stopSpeaking() {
        voiceController.stopSpeaking()
    }

    fun testVoice() {
        val app = getApplication<Application>()
        val sample = if (_uiState.value.settings.voiceLanguage == VoiceLanguage.HINDI) {
            app.getString(R.string.voice_test_sample_hi)
        } else {
            app.getString(R.string.voice_test_sample_en)
        }
        voiceController.previewVoice(sample)
    }

    fun toggleAutoSpeak() {
        setAutoSpeak(!_uiState.value.settings.autoSpeak)
    }

    fun cycleVoiceLanguage() {
        val all = VoiceLanguage.entries
        val currentIdx = all.indexOf(_uiState.value.settings.voiceLanguage)
        val next = all[(currentIdx + 1) % all.size]
        setVoiceLanguage(next)
    }

    fun toggleVoiceInputMode() {
        val next = if (_uiState.value.settings.voiceInputMode == VoiceInputMode.LIVE_SPEECH) {
            VoiceInputMode.GEMINI_AUDIO
        } else {
            VoiceInputMode.LIVE_SPEECH
        }
        setVoiceInputMode(next)
    }

    fun clearConversation() {
        activeGenerationJob?.cancel()
        voiceController.stopSpeaking()
        voiceController.cancelListening()
        voiceController.cancelAudioRecording()
        conversationHistory.clear()
        _uiState.update { state ->
            state.copy(
                messages = emptyList(),
                status = AssistantStatus.IDLE,
                partialTranscript = "",
                isRecordingAudio = false,
                recordingDurationSeconds = 0,
                errorMessage = null,
                lastFailedPrompt = null
            )
        }
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoSpeak(enabled) }
        if (!enabled) voiceController.stopSpeaking()
    }

    fun setHandsFreeFollowUp(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHandsFreeFollowUp(enabled) }
    }

    fun setWebGroundingEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setWebGroundingEnabled(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { settingsRepository.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { settingsRepository.setSpeechPitch(pitch) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setVoiceLanguage(language: VoiceLanguage) {
        viewModelScope.launch { settingsRepository.setVoiceLanguage(language) }
    }

    fun setVoiceInputMode(mode: VoiceInputMode) {
        viewModelScope.launch { settingsRepository.setVoiceInputMode(mode) }
    }

    fun setSelectedVoiceId(voiceId: String) {
        viewModelScope.launch { settingsRepository.setSelectedVoiceId(voiceId) }
    }

    override fun onCleared() {
        super.onCleared()
        activeGenerationJob?.cancel()
        voiceController.release()
    }
}
