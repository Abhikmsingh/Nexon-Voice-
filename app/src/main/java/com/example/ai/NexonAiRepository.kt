package com.example.ai

import android.net.Uri
import android.util.Log
import com.example.model.VoiceLanguage
import com.example.model.WebSource
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "NexonAiRepository"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class NexonStreamUpdate(
    val fullText: String,
    val sources: List<WebSource>,
    val searchQueries: List<String>,
    val usedLiveWeb: Boolean
)

class NexonAiRepository {

    private fun buildSystemInstruction(): Content = content {
        text(
            "You are Nexon, an intelligent AI voice assistant connected to the live internet. " +
                "Your purpose is to provide accurate, real-time answers whenever requested. " +
                "Always use live web search when answering questions about current events, news, " +
                "weather, sports, markets, prices, schedules, or any time-sensitive facts. " +
                "Match the user's language naturally: if the user speaks or writes in Hindi, respond in clear natural Hindi; " +
                "if they use Hinglish, respond naturally in friendly Hinglish or Hindi; if English, respond in crisp English. " +
                "Deliver clear, concise, authoritative answers that sound natural when spoken aloud. " +
                "Avoid unnecessary markdown tables or cluttered symbols; prefer clean paragraphs or brief bullet points."
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        withWebSearch: Boolean
    ): GenerativeModel {
        val tools = if (withWebSearch) listOf(Tool.googleSearch()) else null
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = buildSystemInstruction(),
            tools = tools
        )
    }

    // Lazy initialization ensures Firebase.ai is only evaluated after App Check is configured.
    private val primaryGroundedModel by lazy {
        createModel(
            modelName = PRIMARY_MODEL_NAME,
            level = ThinkingLevel.LOW,
            withWebSearch = true
        )
    }

    private val fallbackGroundedModel by lazy {
        createModel(
            modelName = FALLBACK_MODEL_NAME,
            level = ThinkingLevel.MINIMAL,
            withWebSearch = true
        )
    }

    private val primaryDirectModel by lazy {
        createModel(
            modelName = PRIMARY_MODEL_NAME,
            level = ThinkingLevel.LOW,
            withWebSearch = false
        )
    }

    private val fallbackDirectModel by lazy {
        createModel(
            modelName = FALLBACK_MODEL_NAME,
            level = ThinkingLevel.MINIMAL,
            withWebSearch = false
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamReply(
        history: List<Content>,
        userPrompt: String,
        useLiveWeb: Boolean,
        onChunk: (NexonStreamUpdate) -> Unit
    ): NexonStreamUpdate {
        val dateHeader = SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a z", Locale.getDefault())
            .format(Date())
        val promptContent = content("user") {
            text("[Current local time: $dateHeader]\n$userPrompt")
        }
        return streamContentReply(
            history = history,
            userContent = promptContent,
            useLiveWeb = useLiveWeb,
            onChunk = onChunk
        )
    }

    suspend fun streamAudioReply(
        history: List<Content>,
        audioBytes: ByteArray,
        mimeType: String,
        voiceLanguage: VoiceLanguage,
        useLiveWeb: Boolean,
        onChunk: (NexonStreamUpdate) -> Unit
    ): NexonStreamUpdate {
        val dateHeader = SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a z", Locale.getDefault())
            .format(Date())
        val languageHint = when (voiceLanguage) {
            VoiceLanguage.HINDI -> "The user prefers Hindi (हिन्दी)."
            VoiceLanguage.ENGLISH_IN -> "The user may speak Indian English or Hinglish."
            VoiceLanguage.ENGLISH_US -> "The user prefers English."
            VoiceLanguage.AUTO -> "Detect the spoken language (English, Hindi, Hinglish, etc.) automatically and reply in the same language."
        }
        val audioContent = content("user") {
            inlineData(audioBytes, mimeType)
            text(
                "[Current local time: $dateHeader]\n" +
                    "Listen carefully to this voice message from the user and answer directly as Nexon. " +
                    "$languageHint Keep your spoken response concise, helpful, and natural."
            )
        }
        return streamContentReply(
            history = history,
            userContent = audioContent,
            useLiveWeb = useLiveWeb,
            onChunk = onChunk
        )
    }

    private suspend fun streamContentReply(
        history: List<Content>,
        userContent: Content,
        useLiveWeb: Boolean,
        onChunk: (NexonStreamUpdate) -> Unit
    ): NexonStreamUpdate {
        val primary = if (useLiveWeb) primaryGroundedModel else primaryDirectModel
        val fallback = if (useLiveWeb) fallbackGroundedModel else fallbackDirectModel

        return runWithFallback(primary = primary, fallback = fallback) { model ->
            val chat = model.startChat(history = history)
            val accumulatedText = StringBuilder()
            val discoveredSources = LinkedHashMap<String, WebSource>()
            val discoveredQueries = LinkedHashSet<String>()

            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulatedText.append(delta)
                }

                val metadata = chunk.candidates.firstOrNull()?.groundingMetadata
                if (metadata != null) {
                    metadata.webSearchQueries.forEach { query ->
                        if (query.isNotBlank()) {
                            discoveredQueries.add(query.trim())
                        }
                    }
                    metadata.groundingChunks.forEach { groundingChunk ->
                        val web = groundingChunk.web
                        val uri = web?.uri
                        if (!uri.isNullOrBlank()) {
                            val domain = extractDomain(uri)
                            val title = web.title?.takeIf { it.isNotBlank() } ?: domain
                            discoveredSources.putIfAbsent(
                                uri,
                                WebSource(title = title, url = uri, domain = domain)
                            )
                        }
                    }
                }

                val currentText = accumulatedText.toString()
                if (currentText.isNotEmpty() || discoveredSources.isNotEmpty()) {
                    onChunk(
                        NexonStreamUpdate(
                            fullText = currentText,
                            sources = discoveredSources.values.toList(),
                            searchQueries = discoveredQueries.toList(),
                            usedLiveWeb = useLiveWeb && (
                                discoveredSources.isNotEmpty() || discoveredQueries.isNotEmpty()
                                )
                        )
                    )
                }
            }

            NexonStreamUpdate(
                fullText = accumulatedText.toString().trim(),
                sources = discoveredSources.values.toList(),
                searchQueries = discoveredQueries.toList(),
                usedLiveWeb = useLiveWeb && (
                    discoveredSources.isNotEmpty() || discoveredQueries.isNotEmpty()
                    )
            )
        }
    }

    private fun extractDomain(rawUrl: String): String {
        return try {
            val host = Uri.parse(rawUrl).host.orEmpty()
            host.removePrefix("www.").ifBlank { "web" }
        } catch (_: Exception) {
            "web"
        }
    }
}
