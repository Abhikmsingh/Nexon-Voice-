package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.model.AvailableVoice
import com.example.model.VoiceLanguage
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.min

private const val TAG = "NexonVoiceController"
private const val MAX_RECORDING_SECONDS = 90
private const val AMPLITUDE_POLL_INTERVAL_MS = 85L

class NexonVoiceController(
    context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onPartialTranscript: (String) -> Unit,
    private val onFinalTranscript: (String) -> Unit,
    private val onAudioLevelChanged: (Float) -> Unit,
    private val onSpeechError: (Int) -> Unit,
    private val onRecordingStateChanged: (isRecording: Boolean, durationSeconds: Int) -> Unit,
    private val onAudioRecordingCaptured: (audioBytes: ByteArray, durationSeconds: Int) -> Unit,
    private val onAudioRecordingFailed: (tooShort: Boolean) -> Unit,
    private val onSpeakingStateChanged: (messageId: String?, isSpeaking: Boolean) -> Unit,
    private val onReplySpeechCompleted: (messageId: String) -> Unit,
    private val onVoicesLoaded: (List<AvailableVoice>) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var mediaRecorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartTimeMs: Long = 0L

    private var isTtsReady = false
    private var isCurrentlyListening = false
    private var isCurrentlyRecording = false
    private var activeSpeechRate = 1.05f
    private var activeSpeechPitch = 1.0f
    private var activeLanguage = VoiceLanguage.AUTO
    private var activeVoiceId = ""
    private var activeSpeakingMessageId: String? = null
    private var lastUtteranceId: String? = null
    private var installedVoicesById: Map<String, Voice> = emptyMap()

    val isRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    private val recordingPollRunnable = object : Runnable {
        override fun run() {
            if (!isCurrentlyRecording) return
            val elapsedSeconds = ((System.currentTimeMillis() - recordingStartTimeMs) / 1000L).toInt()
            onRecordingStateChanged(true, elapsedSeconds)

            val amp = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            // Normalize 16-bit PCM amplitude (0..32767) smoothly to 0.08..1.0 for orb pulses.
            val normalized = (amp / 14000f).coerceIn(0.08f, 1f)
            onAudioLevelChanged(normalized)

            if (elapsedSeconds >= MAX_RECORDING_SECONDS) {
                stopAudioRecording()
            } else {
                mainHandler.postDelayed(this, AMPLITUDE_POLL_INTERVAL_MS)
            }
        }
    }

    init {
        initTextToSpeech()
    }

    private fun initTextToSpeech() {
        textToSpeech = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = textToSpeech
                engine?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                applyTtsLanguageAndVoice(engine, resolveTargetLocale(activeLanguage), activeVoiceId)
                engine?.setSpeechRate(activeSpeechRate)
                engine?.setPitch(activeSpeechPitch)
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val msgId = activeSpeakingMessageId
                        mainHandler.post {
                            onSpeakingStateChanged(msgId, true)
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == lastUtteranceId) {
                            val completedId = activeSpeakingMessageId
                            activeSpeakingMessageId = null
                            lastUtteranceId = null
                            mainHandler.post {
                                onSpeakingStateChanged(null, false)
                                if (completedId != null) {
                                    onReplySpeechCompleted(completedId)
                                }
                            }
                        }
                    }

                    @Deprecated("Deprecated in Android API")
                    override fun onError(utteranceId: String?) {
                        activeSpeakingMessageId = null
                        lastUtteranceId = null
                        mainHandler.post {
                            onSpeakingStateChanged(null, false)
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        Log.w(TAG, "TTS error code: $errorCode")
                        activeSpeakingMessageId = null
                        lastUtteranceId = null
                        mainHandler.post {
                            onSpeakingStateChanged(null, false)
                        }
                    }
                })
                isTtsReady = true
                loadAvailableVoices(engine)
            } else {
                Log.w(TAG, "TextToSpeech initialization failed with status=$status")
            }
        }
    }

    private fun loadAvailableVoices(engine: TextToSpeech?) {
        val rawVoices = runCatching { engine?.voices.orEmpty() }.getOrDefault(emptySet())
        val filtered = rawVoices
            .filter { voice ->
                !voice.isNetworkConnectionRequired &&
                    (voice.locale.language == "en" || voice.locale.language == "hi")
            }
            .sortedWith(
                compareByDescending<Voice> { it.quality }
                    .thenBy { it.locale.toLanguageTag() }
                    .thenBy { it.name }
            )
            .take(10)

        installedVoicesById = filtered.associateBy { it.name }

        val uiVoices = filtered.mapIndexed { index, voice ->
            val langLabel = when (voice.locale.toLanguageTag().lowercase()) {
                "hi-in" -> "Hindi"
                "en-in" -> "English (IN)"
                "en-us" -> "English (US)"
                "en-gb" -> "English (UK)"
                else -> voice.locale.displayLanguage.replaceFirstChar { it.uppercase() }
            }
            val qualityBadge = if (voice.quality >= Voice.QUALITY_HIGH) "HD" else ""
            val suffix = listOf(langLabel, qualityBadge).filter { it.isNotEmpty() }.joinToString(" · ")
            AvailableVoice(
                id = voice.name,
                displayName = "Voice ${index + 1} ($suffix)",
                localeTag = voice.locale.toLanguageTag()
            )
        }

        mainHandler.post {
            onVoicesLoaded(uiVoices)
        }
    }

    fun updateVoiceParams(
        rate: Float,
        pitch: Float,
        language: VoiceLanguage,
        selectedVoiceId: String
    ) {
        activeSpeechRate = rate.coerceIn(0.75f, 1.75f)
        activeSpeechPitch = pitch.coerceIn(0.8f, 1.25f)
        activeLanguage = language
        activeVoiceId = selectedVoiceId
        textToSpeech?.let { engine ->
            engine.setSpeechRate(activeSpeechRate)
            engine.setPitch(activeSpeechPitch)
            applyTtsLanguageAndVoice(engine, resolveTargetLocale(language), selectedVoiceId)
        }
    }

    private fun resolveTargetLocale(language: VoiceLanguage): Locale {
        return when (language) {
            VoiceLanguage.AUTO -> Locale.getDefault()
            VoiceLanguage.ENGLISH_US -> Locale.US
            VoiceLanguage.ENGLISH_IN -> Locale.forLanguageTag("en-IN")
            VoiceLanguage.HINDI -> Locale.forLanguageTag("hi-IN")
        }
    }

    private fun applyTtsLanguageAndVoice(
        engine: TextToSpeech?,
        targetLocale: Locale,
        preferredVoiceId: String
    ) {
        if (engine == null) return
        val preferredVoice = preferredVoiceId.takeIf { it.isNotBlank() }?.let { installedVoicesById[it] }
        if (preferredVoice != null &&
            (activeLanguage == VoiceLanguage.AUTO || preferredVoice.locale.language == targetLocale.language)
        ) {
            val result = runCatching { engine.setVoice(preferredVoice) }.getOrDefault(TextToSpeech.ERROR)
            if (result == TextToSpeech.SUCCESS) return
        }

        val localeResult = engine.setLanguage(targetLocale)
        if (localeResult == TextToSpeech.LANG_MISSING_DATA ||
            localeResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            engine.setLanguage(Locale.US)
        }
    }

    fun startListening() {
        mainHandler.post {
            stopSpeaking()
            cancelAudioRecordingInternal()
            if (!isRecognitionAvailable) {
                onSpeechError(SpeechRecognizer.ERROR_CLIENT)
                return@post
            }

            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(recognitionListener)
                }
            }

            val localeTag = resolveTargetLocale(activeLanguage).toLanguageTag()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }

            try {
                isCurrentlyListening = true
                onListeningChanged(true)
                onPartialTranscript("")
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start speech recognition", e)
                isCurrentlyListening = false
                onListeningChanged(false)
                onAudioLevelChanged(0f)
                onSpeechError(SpeechRecognizer.ERROR_CLIENT)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            if (isCurrentlyListening) {
                try {
                    speechRecognizer?.stopListening()
                } catch (e: Exception) {
                    Log.w(TAG, "Error stopping speech recognizer", e)
                }
            }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            isCurrentlyListening = false
            onListeningChanged(false)
            onAudioLevelChanged(0f)
            try {
                speechRecognizer?.cancel()
            } catch (e: Exception) {
                Log.w(TAG, "Error cancelling speech recognizer", e)
            }
        }
    }

    fun startAudioRecording() {
        mainHandler.post {
            stopSpeaking()
            if (isCurrentlyListening) {
                isCurrentlyListening = false
                runCatching { speechRecognizer?.cancel() }
            }
            cancelAudioRecordingInternal()

            val outputFile = File(appContext.cacheDir, "nexon_voice_input.m4a")
            if (outputFile.exists()) {
                outputFile.delete()
            }

            try {
                val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(appContext)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }

                recorder.apply {
                    setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioChannels(1)
                    setAudioSamplingRate(16_000)
                    setAudioEncodingBitRate(64_000)
                    setOutputFile(outputFile.absolutePath)
                    prepare()
                    start()
                }

                mediaRecorder = recorder
                recordingFile = outputFile
                recordingStartTimeMs = System.currentTimeMillis()
                isCurrentlyRecording = true
                onListeningChanged(true)
                onRecordingStateChanged(true, 0)
                mainHandler.postDelayed(recordingPollRunnable, AMPLITUDE_POLL_INTERVAL_MS)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start MediaRecorder for Gemini AI audio", e)
                cancelAudioRecordingInternal()
                onListeningChanged(false)
                onAudioRecordingFailed(false)
            }
        }
    }

    fun stopAudioRecording() {
        mainHandler.post {
            if (!isCurrentlyRecording) return@post
            mainHandler.removeCallbacks(recordingPollRunnable)
            val elapsedMs = System.currentTimeMillis() - recordingStartTimeMs
            val elapsedSec = min(MAX_RECORDING_SECONDS, ((elapsedMs + 500L) / 1000L).toInt().coerceAtLeast(1))
            val targetFile = recordingFile

            isCurrentlyRecording = false
            onAudioLevelChanged(0f)
            onRecordingStateChanged(false, 0)
            onListeningChanged(false)

            val stopSucceeded = try {
                mediaRecorder?.stop()
                true
            } catch (e: Exception) {
                Log.w(TAG, "MediaRecorder stop failed (likely too short)", e)
                false
            } finally {
                runCatching { mediaRecorder?.reset() }
                runCatching { mediaRecorder?.release() }
                mediaRecorder = null
            }

            if (!stopSucceeded || elapsedMs < 450L || targetFile == null || !targetFile.exists()) {
                targetFile?.delete()
                recordingFile = null
                onAudioRecordingFailed(true)
                return@post
            }

            val bytes = runCatching { targetFile.readBytes() }.getOrNull()
            targetFile.delete()
            recordingFile = null

            if (bytes != null && bytes.size > 512) {
                onAudioRecordingCaptured(bytes, elapsedSec)
            } else {
                onAudioRecordingFailed(true)
            }
        }
    }

    fun cancelAudioRecording() {
        mainHandler.post {
            val wasRecording = isCurrentlyRecording
            cancelAudioRecordingInternal()
            if (wasRecording) {
                onAudioLevelChanged(0f)
                onRecordingStateChanged(false, 0)
                onListeningChanged(false)
            }
        }
    }

    private fun cancelAudioRecordingInternal() {
        mainHandler.removeCallbacks(recordingPollRunnable)
        isCurrentlyRecording = false
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        recordingFile?.delete()
        recordingFile = null
    }

    fun speak(messageId: String, rawText: String) {
        mainHandler.post {
            if (!isTtsReady) return@post
            val cleaned = sanitizeForSpeech(rawText)
            if (cleaned.isBlank()) return@post

            val engine = textToSpeech ?: return@post
            engine.stop()

            // Dynamically switch to Hindi TTS if the response contains Devanagari script.
            val targetLocale = if (containsDevanagari(cleaned)) {
                Locale.forLanguageTag("hi-IN")
            } else {
                resolveTargetLocale(activeLanguage)
            }
            applyTtsLanguageAndVoice(engine, targetLocale, activeVoiceId)

            activeSpeakingMessageId = messageId
            engine.setSpeechRate(activeSpeechRate)
            engine.setPitch(activeSpeechPitch)

            val chunks = chunkSpeechText(cleaned)
            val batchPrefix = UUID.randomUUID().toString()
            lastUtteranceId = "${batchPrefix}_${chunks.lastIndex}"

            chunks.forEachIndexed { index, chunk ->
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val utteranceId = "${batchPrefix}_$index"
                engine.speak(chunk, queueMode, null, utteranceId)
            }
        }
    }

    fun previewVoice(sampleText: String) {
        speak(messageId = "__voice_preview__", rawText = sampleText)
    }

    fun stopSpeaking() {
        mainHandler.post {
            activeSpeakingMessageId = null
            lastUtteranceId = null
            textToSpeech?.stop()
            onSpeakingStateChanged(null, false)
        }
    }

    fun release() {
        mainHandler.post {
            cancelAudioRecordingInternal()
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing speech recognizer", e)
            }
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
                textToSpeech = null
            } catch (e: Exception) {
                Log.w(TAG, "Error shutting down TTS", e)
            }
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            isCurrentlyListening = true
            onListeningChanged(true)
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize typical Android RMS dB (-2..12) to 0..1 for reactive orb visuals.
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onAudioLevelChanged(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            onAudioLevelChanged(0f)
        }

        override fun onError(error: Int) {
            isCurrentlyListening = false
            onListeningChanged(false)
            onAudioLevelChanged(0f)
            onSpeechError(error)
        }

        override fun onResults(results: Bundle?) {
            isCurrentlyListening = false
            onListeningChanged(false)
            onAudioLevelChanged(0f)
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val transcript = matches?.firstOrNull()?.trim().orEmpty()
            if (transcript.isNotBlank()) {
                onFinalTranscript(transcript)
            } else {
                onSpeechError(SpeechRecognizer.ERROR_NO_MATCH)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
                onPartialTranscript(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun containsDevanagari(text: String): Boolean {
        return text.any { ch -> ch in '\u0900'..'\u097F' }
    }

    private fun sanitizeForSpeech(input: String): String {
        return input
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*_`~#>]"), "")
            .replace(Regex("(?m)^\\s*[-•]\\s+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun chunkSpeechText(text: String, maxChunkSize: Int = 1800): List<String> {
        if (text.length <= maxChunkSize) return listOf(text)
        val result = mutableListOf<String>()
        var remaining = text
        while (remaining.length > maxChunkSize) {
            val splitAt = remaining.lastIndexOf(". ", maxChunkSize)
                .takeIf { it > maxChunkSize / 2 }
                ?: remaining.lastIndexOf("। ", maxChunkSize).takeIf { it > maxChunkSize / 2 }
                ?: remaining.lastIndexOf(' ', maxChunkSize).takeIf { it > 0 }
                ?: maxChunkSize
            result.add(remaining.substring(0, splitAt + 1).trim())
            remaining = remaining.substring(splitAt + 1).trim()
        }
        if (remaining.isNotBlank()) {
            result.add(remaining)
        }
        return result
    }
}
